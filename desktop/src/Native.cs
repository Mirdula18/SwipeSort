using System;
using System.Collections.Generic;
using System.IO;
using System.Runtime.InteropServices;
using System.Runtime.InteropServices.ComTypes;
using System.Threading;
using System.Threading.Tasks;
using System.Windows;
using System.Windows.Interop;
using System.Windows.Media;
using System.Windows.Media.Imaging;
using System.Windows.Threading;
using Microsoft.Win32;

namespace SwipeSortDesktop
{
    // =====================================================================================
    // Windows' own file previewers (the same ones Explorer's preview pane uses): PDF, Word,
    // Excel, PowerPoint, and anything else that has one installed on this PC.
    // =====================================================================================

    [StructLayout(LayoutKind.Sequential)]
    struct RECT
    {
        public int Left, Top, Right, Bottom;
        public RECT(System.Drawing.Rectangle r) { Left = r.Left; Top = r.Top; Right = r.Right; Bottom = r.Bottom; }
    }

    [StructLayout(LayoutKind.Sequential)]
    struct MSG
    {
        public IntPtr hwnd;
        public int message;
        public IntPtr wParam;
        public IntPtr lParam;
        public int time;
        public int ptX;
        public int ptY;
    }

    [ComImport, Guid("8895b1c6-b41f-4c1c-a562-0d564250836f"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
    interface IPreviewHandler
    {
        void SetWindow(IntPtr hwnd, ref RECT rect);
        void SetRect(ref RECT rect);
        void DoPreview();
        void Unload();
        void SetFocus();
        void QueryFocus(out IntPtr phwnd);
        [PreserveSig] int TranslateAccelerator(ref MSG pmsg);
    }

    [ComImport, Guid("b7d14566-0509-4cce-a71f-0a554233bd9b"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
    interface IInitializeWithFile
    {
        void Initialize([MarshalAs(UnmanagedType.LPWStr)] string pszFilePath, uint grfMode);
    }

    [ComImport, Guid("b824b49d-22ac-4161-ac8a-9916e8fa3f7f"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
    interface IInitializeWithStream
    {
        void Initialize(IStream pstream, uint grfMode);
    }

    [ComImport, Guid("7f73be3f-fb79-493c-a6c7-7ee14e245841"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
    interface IInitializeWithItem
    {
        void Initialize(IntPtr psi, uint grfMode);
    }

    [ComImport, Guid("fc4801a3-2ba9-11cf-a229-00aa003d7352"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
    interface IObjectWithSite
    {
        void SetSite([MarshalAs(UnmanagedType.IUnknown)] object pUnkSite);
        void GetSite(ref Guid riid, out IntPtr ppvSite);
    }

    [StructLayout(LayoutKind.Sequential)]
    struct PREVIEWHANDLERFRAMEINFO
    {
        public IntPtr haccel;
        public uint cAccelEntries;
    }

    [ComImport, Guid("fec87aaf-35f9-447a-adb7-20234491401a"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
    interface IPreviewHandlerFrame
    {
        [PreserveSig] int GetWindowContext(out PREVIEWHANDLERFRAMEINFO pinfo);
        [PreserveSig] int TranslateAccelerator(ref MSG pmsg);
    }

    /** What File Explorer hands to a previewer as its "frame". Some previewers (Office) want one. */
    [ComVisible(true), ClassInterface(ClassInterfaceType.None)]
    class PreviewFrame : IPreviewHandlerFrame
    {
        public int GetWindowContext(out PREVIEWHANDLERFRAMEINFO pinfo)
        {
            pinfo = new PREVIEWHANDLERFRAMEINFO();
            return 0;
        }

        public int TranslateAccelerator(ref MSG pmsg)
        {
            return 1; // S_FALSE: not handled
        }
    }

    class PreviewHost
    {
        static readonly PreviewFrame frame = new PreviewFrame();
        const string PreviewKey = "{8895b1c6-b41f-4c1c-a562-0d564250836f}";
        const uint STGM_READ = 0;
        const uint CLSCTX_INPROC_SERVER = 1;
        const uint CLSCTX_LOCAL_SERVER = 4;
        static readonly Guid IID_IUnknown = new Guid("00000000-0000-0000-C000-000000000046");
        static readonly Guid IID_IShellItem = new Guid("43826d1e-e718-42ee-bc55-a1e261c37bfe");
        static readonly Dictionary<string, Guid?> cache = new Dictionary<string, Guid?>(StringComparer.OrdinalIgnoreCase);

        [DllImport("ole32.dll")]
        static extern int CoCreateInstance(ref Guid clsid, IntPtr outer, uint ctx, ref Guid iid,
            [MarshalAs(UnmanagedType.IUnknown)] out object ppv);

        [DllImport("shlwapi.dll", CharSet = CharSet.Unicode)]
        static extern int SHCreateStreamOnFileEx(string pszFile, uint grfMode, uint dwAttributes, bool fCreate,
            IntPtr pstmTemplate, out IStream ppstm);

        [DllImport("shell32.dll", CharSet = CharSet.Unicode)]
        static extern int SHCreateItemFromParsingName(string path, IntPtr pbc, ref Guid riid, out IntPtr ppv);

        object handler;
        IPreviewHandler preview;
        IStream stream;
        IntPtr shellItem = IntPtr.Zero;

        public bool IsOpen { get { return preview != null; } }

        static readonly Dictionary<Guid, int> failures = new Dictionary<Guid, int>();
        static readonly HashSet<Guid> worked = new HashSet<Guid>();

        /** True if this file type has a previewer that hasn't kept failing in this app. */
        public static bool HasUsableHandler(string ext)
        {
            Guid? g = FindHandler(ext);
            if (g == null) return false;
            lock (failures)
            {
                int n;
                return worked.Contains(g.Value) || !failures.TryGetValue(g.Value, out n) || n < 2;
            }
        }

        static void Remember(Guid clsid, bool ok)
        {
            lock (failures)
            {
                if (ok) worked.Add(clsid);
                else
                {
                    int n;
                    failures.TryGetValue(clsid, out n);
                    failures[clsid] = n + 1;
                }
            }
        }

        /** The previewer registered for this file type on this PC, if any. */
        public static Guid? FindHandler(string ext)
        {
            if (string.IsNullOrEmpty(ext)) return null;
            Guid? found;
            lock (cache)
            {
                if (cache.TryGetValue(ext, out found)) return found;
            }

            var keys = new List<string>();
            keys.Add(ext + "\\shellex\\" + PreviewKey);
            string userProgId = ReadValue(Registry.CurrentUser,
                @"Software\Microsoft\Windows\CurrentVersion\Explorer\FileExts\" + ext + @"\UserChoice", "ProgId");
            if (userProgId != null) keys.Add(userProgId + "\\shellex\\" + PreviewKey);
            string progId = ReadValue(Registry.ClassesRoot, ext, null);
            if (progId != null) keys.Add(progId + "\\shellex\\" + PreviewKey);
            keys.Add("SystemFileAssociations\\" + ext + "\\shellex\\" + PreviewKey);
            string perceived = ReadValue(Registry.ClassesRoot, ext, "PerceivedType");
            if (perceived != null) keys.Add("SystemFileAssociations\\" + perceived + "\\shellex\\" + PreviewKey);

            found = null;
            foreach (string k in keys)
            {
                Guid g;
                string v = ReadValue(Registry.ClassesRoot, k, null);
                if (v != null && Guid.TryParse(v, out g))
                {
                    found = g;
                    break;
                }
            }
            lock (cache) cache[ext] = found;
            return found;
        }

        static string ReadValue(RegistryKey hive, string sub, string name)
        {
            try
            {
                using (RegistryKey k = hive.OpenSubKey(sub))
                {
                    return k == null ? null : k.GetValue(name) as string;
                }
            }
            catch (Exception)
            {
                return null;
            }
        }

        /** Previewers that come with Windows, tried when the installed one fails (e.g. Adobe's). */
        static readonly Dictionary<string, Guid> Backups = new Dictionary<string, Guid>(StringComparer.OrdinalIgnoreCase)
        {
            { ".pdf", new Guid("3A84F9C2-6164-485C-A7D9-4B27F8AC009E") },   // Microsoft PDF Previewer (Edge)
        };

        /**
         * Shows [path] inside the window [hwnd] (size [rect]). Returns false if there is no previewer
         * or it failed. Runs on the preview worker thread, never on the screen's thread.
         */
        public bool Open(string path, IntPtr hwnd, RECT rect)
        {
            string ext = Path.GetExtension(path);
            Guid? clsid = FindHandler(ext);
            if (clsid == null) return false;
            if (OpenWith(clsid.Value, path, hwnd, rect)) { Remember(clsid.Value, true); return true; }
            Guid backup;
            if (Backups.TryGetValue(ext, out backup) && backup != clsid.Value)
            {
                Log.Write("Trying the Windows previewer for " + ext);
                if (OpenWith(backup, path, hwnd, rect)) return true;
            }
            Remember(clsid.Value, false);
            return false;
        }

        enum InitMode { Stream, File, Item }

        /**
         * Previewers accept the file in up to three ways. Office's Word previewer, for example, only
         * takes a stream. Try each way the previewer offers (file path first: Adobe draws at the wrong size from a stream),
         * with a fresh previewer each time.
         */
        bool OpenWith(Guid clsid, string path, IntPtr hwnd, RECT rect)
        {
            string lastError = "no supported way to open the file";
            string step = "";
            foreach (InitMode mode in new[] { InitMode.File, InitMode.Stream, InitMode.Item })
            {
                Unload();
                object obj = Create(clsid);
                if (obj == null) return false;
                bool supported = (mode == InitMode.Stream && obj is IInitializeWithStream)
                                 || (mode == InitMode.File && obj is IInitializeWithFile)
                                 || (mode == InitMode.Item && obj is IInitializeWithItem);
                if (!supported)
                {
                    handler = obj;
                    Unload();
                    continue;
                }
                try
                {
                    var started = DateTime.Now;
                    step = "open file";
                    handler = obj;
                    if (mode == InitMode.Stream)
                    {
                        // STGM_READ | STGM_SHARE_DENY_NONE: other programs can still use the file.
                        if (SHCreateStreamOnFileEx(path, 0x40, 0, false, IntPtr.Zero, out stream) != 0) throw new IOException("No stream");
                        ((IInitializeWithStream)obj).Initialize(stream, STGM_READ);
                    }
                    else if (mode == InitMode.File)
                    {
                        ((IInitializeWithFile)obj).Initialize(path, STGM_READ);
                    }
                    else
                    {
                        Guid iid = IID_IShellItem;
                        if (SHCreateItemFromParsingName(path, IntPtr.Zero, ref iid, out shellItem) != 0) throw new IOException("No shell item");
                        ((IInitializeWithItem)obj).Initialize(shellItem, STGM_READ);
                    }
                    step = "site";
                    var withSite = obj as IObjectWithSite;
                    if (withSite != null) withSite.SetSite(frame);
                    step = "window";
                    preview = (IPreviewHandler)obj;
                    preview.SetWindow(hwnd, ref rect);
                    step = "show";
                    preview.DoPreview();
                    Log.Write("Preview ok (" + mode + ", " + (int)(DateTime.Now - started).TotalMilliseconds + " ms): " + Path.GetFileName(path));
                    return true;
                }
                catch (Exception ex)
                {
                    lastError = mode + " at " + step + ": 0x" + Marshal.GetHRForException(ex).ToString("X8") + " " + ex.Message;
                    Unload();
                }
            }
            Log.Write("Preview failed for " + path + " (" + lastError + ")");
            return false;
        }


        static object Create(Guid clsid)
        {
            Guid iid = IID_IUnknown;
            object obj;
            // Out of process first (like Explorer): a crashing previewer can't take the app down.
            if (CoCreateInstance(ref clsid, IntPtr.Zero, CLSCTX_LOCAL_SERVER, ref iid, out obj) == 0 && obj != null) return obj;
            if (CoCreateInstance(ref clsid, IntPtr.Zero, CLSCTX_INPROC_SERVER, ref iid, out obj) == 0 && obj != null) return obj;
            return null;
        }

        public void Resize(RECT rect)
        {
            if (preview == null) return;
            try
            {
                preview.SetRect(ref rect);
            }
            catch (Exception)
            {
            }
        }
        /** Closes the preview and releases the file. */
        public void Unload()
        {
            if (preview != null)
            {
                try { preview.Unload(); } catch (Exception) { }
            }
            preview = null;
            if (handler != null)
            {
                try { Marshal.FinalReleaseComObject(handler); } catch (Exception) { }
                handler = null;
            }
            if (stream != null)
            {
                try { Marshal.FinalReleaseComObject(stream); } catch (Exception) { }
                stream = null;
            }
            if (shellItem != IntPtr.Zero)
            {
                Marshal.Release(shellItem);
                shellItem = IntPtr.Zero;
            }
        }
    }

    // =====================================================================================
    // Explorer-style thumbnails / icons for any file.
    // =====================================================================================

    [StructLayout(LayoutKind.Sequential)]
    struct SIZE
    {
        public int cx, cy;
    }

    [ComImport, Guid("bcc18b79-ba16-442f-80c4-8a59c30c463b"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
    interface IShellItemImageFactory
    {
        [PreserveSig] int GetImage(SIZE size, int flags, out IntPtr phbm);
    }

    static class ShellThumb
    {
        [DllImport("shell32.dll", CharSet = CharSet.Unicode)]
        static extern int SHCreateItemFromParsingName(string path, IntPtr pbc, ref Guid riid,
            [MarshalAs(UnmanagedType.Interface)] out IShellItemImageFactory ppv);

        [DllImport("gdi32.dll")]
        static extern bool DeleteObject(IntPtr h);

        public static BitmapSource Get(string path, int size)
        {
            IShellItemImageFactory factory = null;
            try
            {
                Guid iid = typeof(IShellItemImageFactory).GUID;
                if (SHCreateItemFromParsingName(path, IntPtr.Zero, ref iid, out factory) != 0 || factory == null) return null;
                IntPtr hbmp;
                // SIIGBF_BIGGERSIZEOK: a larger cached thumbnail is fine.
                if (factory.GetImage(new SIZE { cx = size, cy = size }, 0x1, out hbmp) != 0) return null;
                try
                {
                    BitmapSource src = Imaging.CreateBitmapSourceFromHBitmap(hbmp, IntPtr.Zero, Int32Rect.Empty,
                        BitmapSizeOptions.FromEmptyOptions());
                    src.Freeze();
                    return src;
                }
                finally
                {
                    DeleteObject(hbmp);
                }
            }
            catch (Exception)
            {
                return null;
            }
            finally
            {
                if (factory != null) Marshal.ReleaseComObject(factory);
            }
        }
    }

    // =====================================================================================
    // The modern Windows "Select folder" dialog (with address bar, like File Explorer).
    // =====================================================================================

    [ComImport, Guid("43826d1e-e718-42ee-bc55-a1e261c37bfe"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
    interface IShellItem
    {
        void BindToHandler(IntPtr pbc, ref Guid bhid, ref Guid riid, out IntPtr ppv);
        void GetParent(out IShellItem ppsi);
        void GetDisplayName(uint sigdnName, [MarshalAs(UnmanagedType.LPWStr)] out string ppszName);
        void GetAttributes(uint sfgaoMask, out uint psfgaoAttribs);
        void Compare(IShellItem psi, uint hint, out int piOrder);
    }

    [ComImport, Guid("d57c7288-d4ad-4768-be02-9d969532d960"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
    interface IFileOpenDialog
    {
        [PreserveSig] int Show(IntPtr parent);
        void SetFileTypes(uint cFileTypes, IntPtr rgFilterSpec);
        void SetFileTypeIndex(uint iFileType);
        void GetFileTypeIndex(out uint piFileType);
        void Advise(IntPtr pfde, out uint pdwCookie);
        void Unadvise(uint dwCookie);
        void SetOptions(uint fos);
        void GetOptions(out uint pfos);
        void SetDefaultFolder(IShellItem psi);
        void SetFolder(IShellItem psi);
        void GetFolder(out IShellItem ppsi);
        void GetCurrentSelection(out IShellItem ppsi);
        void SetFileName([MarshalAs(UnmanagedType.LPWStr)] string pszName);
        void GetFileName([MarshalAs(UnmanagedType.LPWStr)] out string pszName);
        void SetTitle([MarshalAs(UnmanagedType.LPWStr)] string pszTitle);
        void SetOkButtonLabel([MarshalAs(UnmanagedType.LPWStr)] string pszText);
        void SetFileNameLabel([MarshalAs(UnmanagedType.LPWStr)] string pszLabel);
        void GetResult(out IShellItem ppsi);
        void AddPlace(IShellItem psi, int fdap);
        void SetDefaultExtension([MarshalAs(UnmanagedType.LPWStr)] string pszDefaultExtension);
        void Close(int hr);
        void SetClientGuid(ref Guid guid);
        void ClearClientData();
        void SetFilter(IntPtr pFilter);
        void GetResults(out IntPtr ppenum);
        void GetSelectedItems(out IntPtr ppsai);
    }

    [ComImport, Guid("DC1C5A9C-E88A-4dde-A5A1-60F82A20AEF7")]
    class FileOpenDialogRcw
    {
    }

    static class FolderPicker
    {
        [DllImport("shell32.dll", CharSet = CharSet.Unicode)]
        static extern int SHCreateItemFromParsingName(string path, IntPtr pbc, ref Guid riid,
            [MarshalAs(UnmanagedType.Interface)] out IShellItem ppv);

        const uint FOS_PICKFOLDERS = 0x20, FOS_FORCEFILESYSTEM = 0x40, FOS_PATHMUSTEXIST = 0x800;
        const uint SIGDN_FILESYSPATH = 0x80058000;

        /** Returns the chosen folder, or null if cancelled. */
        public static string Pick(Window owner, string title, string startFolder)
        {
            var dialog = (IFileOpenDialog)new FileOpenDialogRcw();
            try
            {
                uint options;
                dialog.GetOptions(out options);
                dialog.SetOptions(options | FOS_PICKFOLDERS | FOS_FORCEFILESYSTEM | FOS_PATHMUSTEXIST);
                dialog.SetTitle(title);
                if (!string.IsNullOrEmpty(startFolder) && Directory.Exists(startFolder))
                {
                    IShellItem start;
                    Guid iid = typeof(IShellItem).GUID;
                    if (SHCreateItemFromParsingName(startFolder, IntPtr.Zero, ref iid, out start) == 0 && start != null)
                        dialog.SetFolder(start);
                }
                IntPtr hwnd = owner == null ? IntPtr.Zero : new WindowInteropHelper(owner).Handle;
                if (dialog.Show(hwnd) != 0) return null;
                IShellItem result;
                dialog.GetResult(out result);
                string path;
                result.GetDisplayName(SIGDN_FILESYSPATH, out path);
                return path;
            }
            catch (Exception ex)
            {
                Log.Write("Folder dialog failed: " + ex.Message);
                return null;
            }
            finally
            {
                Marshal.ReleaseComObject(dialog);
            }
        }
    }

    // =====================================================================================
    // Photos: decoded off the UI thread, at screen size, turned the right way up (EXIF).
    // =====================================================================================

    static class ImageDecoder
    {
        public const int MaxSide = 2560;

        static FileStream OpenRead(string path)
        {
            return new FileStream(path, FileMode.Open, FileAccess.Read, FileShare.ReadWrite | FileShare.Delete);
        }

        public static BitmapSource Load(string path)
        {
            int width, height;
            ushort orientation = 1;
            using (FileStream fs = OpenRead(path))
            {
                BitmapFrame frame = BitmapFrame.Create(fs,
                    BitmapCreateOptions.DelayCreation | BitmapCreateOptions.IgnoreColorProfile, BitmapCacheOption.None);
                width = frame.PixelWidth;
                height = frame.PixelHeight;
                try
                {
                    var meta = frame.Metadata as BitmapMetadata;
                    if (meta != null)
                    {
                        object o = meta.GetQuery("System.Photo.Orientation");
                        if (o != null) orientation = Convert.ToUInt16(o);
                    }
                }
                catch (Exception)
                {
                }
            }

            var image = new BitmapImage();
            using (FileStream fs = OpenRead(path))
            {
                image.BeginInit();
                image.CacheOption = BitmapCacheOption.OnLoad;   // read fully, then let go of the file
                image.CreateOptions = BitmapCreateOptions.IgnoreColorProfile;
                image.StreamSource = fs;
                if (width > MaxSide || height > MaxSide)
                {
                    if (width >= height) image.DecodePixelWidth = MaxSide;
                    else image.DecodePixelHeight = MaxSide;
                }
                image.EndInit();
            }
            image.Freeze();

            Transform t = OrientationTransform(orientation);
            if (t == null) return image;
            var turned = new TransformedBitmap(image, t);
            turned.Freeze();
            return turned;
        }

        static Transform OrientationTransform(ushort o)
        {
            switch (o)
            {
                case 2: return new ScaleTransform(-1, 1);
                case 3: return new RotateTransform(180);
                case 4: return new ScaleTransform(1, -1);
                case 5: return Group(new RotateTransform(90), new ScaleTransform(-1, 1));
                case 6: return new RotateTransform(90);
                case 7: return Group(new RotateTransform(270), new ScaleTransform(-1, 1));
                case 8: return new RotateTransform(270);
                default: return null;
            }
        }

        static Transform Group(Transform a, Transform b)
        {
            var g = new TransformGroup();
            g.Children.Add(a);
            g.Children.Add(b);
            return g;
        }
    }

    /** Keeps the current and next few photos decoded, so the next card appears instantly. */
    class ImageCache
    {
        readonly Dictionary<string, Task<BitmapSource>> map =
            new Dictionary<string, Task<BitmapSource>>(StringComparer.OrdinalIgnoreCase);

        public Task<BitmapSource> Get(string path)
        {
            Task<BitmapSource> t;
            if (!map.TryGetValue(path, out t))
            {
                t = Task.Run(() => ImageDecoder.Load(path));
                map[path] = t;
            }
            return t;
        }

        /** Keeps only [paths] (current + upcoming) and starts decoding them. */
        public void KeepOnly(IEnumerable<string> paths)
        {
            var wanted = new HashSet<string>(paths, StringComparer.OrdinalIgnoreCase);
            var drop = new List<string>();
            foreach (string k in map.Keys)
                if (!wanted.Contains(k)) drop.Add(k);
            foreach (string k in drop) map.Remove(k);
            foreach (string p in wanted) Get(p);
        }

        public void Clear()
        {
            map.Clear();
        }
    }

    /**
     * A background thread that can host Windows previewers and thumbnails (they need a
     * "single-threaded apartment"). The screen never waits on it, so it never freezes.
     */
    class StaWorker
    {
        Dispatcher dispatcher;

        public StaWorker(string name)
        {
            // Same screen-scaling mode as the thread creating this one (the screen's thread). Without
            // it, Windows enlarges what previewers draw here (e.g. 125% too big, cut off).
            IntPtr dpiContext = Win32.CurrentDpiContext();
            var ready = new ManualResetEvent(false);
            var thread = new Thread(() =>
            {
                Win32.UseDpiContext(dpiContext);
                dispatcher = Dispatcher.CurrentDispatcher;
                ready.Set();
                Dispatcher.Run();
            });
            thread.Name = name;
            thread.IsBackground = true;
            thread.SetApartmentState(ApartmentState.STA);
            thread.Start();
            ready.WaitOne();
        }

        public Task<T> Run<T>(Func<T> work)
        {
            var tcs = new TaskCompletionSource<T>(TaskCreationOptions.RunContinuationsAsynchronously);
            dispatcher.BeginInvoke(new Action(() =>
            {
                try { tcs.SetResult(work()); }
                catch (Exception ex) { tcs.SetException(ex); }
            }));
            return tcs.Task;
        }

        public void Post(Action work)
        {
            dispatcher.BeginInvoke(new Action(() =>
            {
                try { work(); }
                catch (Exception ex) { Log.Write(dispatcher.Thread.Name + ": " + ex.Message); }
            }));
        }

        public void Stop()
        {
            dispatcher.BeginInvokeShutdown(DispatcherPriority.Normal);
        }
    }

    static class Win32
    {
        [DllImport("user32.dll")]
        static extern IntPtr GetThreadDpiAwarenessContext();

        [DllImport("user32.dll")]
        static extern IntPtr SetThreadDpiAwarenessContext(IntPtr context);

        /** The calling thread's screen-scaling mode (Windows 10 1607+; IntPtr.Zero on older Windows). */
        public static IntPtr CurrentDpiContext()
        {
            try { return GetThreadDpiAwarenessContext(); }
            catch (Exception) { return IntPtr.Zero; }
        }

        public static void UseDpiContext(IntPtr context)
        {
            if (context == IntPtr.Zero) return;
            try { SetThreadDpiAwarenessContext(context); }
            catch (Exception) { }
        }        [DllImport("user32.dll")]
        public static extern IntPtr SetFocus(IntPtr hwnd);
    }
}
