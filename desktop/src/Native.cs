using System;
using System.Collections.Generic;
using System.IO;
using System.Runtime.InteropServices;
using System.Runtime.InteropServices.ComTypes;
using System.Threading.Tasks;
using System.Windows;
using System.Windows.Interop;
using System.Windows.Media;
using System.Windows.Media.Imaging;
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

    class PreviewHost
    {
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

        /** The previewer registered for this file type on this PC, if any. */
        public static Guid? FindHandler(string ext)
        {
            if (string.IsNullOrEmpty(ext)) return null;
            Guid? found;
            if (cache.TryGetValue(ext, out found)) return found;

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
            cache[ext] = found;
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

        /** Shows [path] inside [host]. Returns false if there is no previewer or it failed. */
        public bool Open(string path, System.Windows.Forms.Control host)
        {
            string ext = Path.GetExtension(path);
            Guid? clsid = FindHandler(ext);
            if (clsid == null) return false;
            if (OpenWith(clsid.Value, path, host)) return true;
            Guid backup;
            if (Backups.TryGetValue(ext, out backup) && backup != clsid.Value)
            {
                Log.Write("Trying the Windows previewer for " + ext);
                return OpenWith(backup, path, host);
            }
            return false;
        }

        bool OpenWith(Guid clsid, string path, System.Windows.Forms.Control host)
        {
            Unload();
            object obj = Create(clsid);
            if (obj == null) return false;
            try
            {
                var withFile = obj as IInitializeWithFile;
                var withItem = obj as IInitializeWithItem;
                var withStream = obj as IInitializeWithStream;
                if (withFile != null)
                {
                    withFile.Initialize(path, STGM_READ);
                }
                else if (withItem != null)
                {
                    Guid iid = IID_IShellItem;
                    if (SHCreateItemFromParsingName(path, IntPtr.Zero, ref iid, out shellItem) != 0) throw new IOException("No shell item");
                    withItem.Initialize(shellItem, STGM_READ);
                }
                else if (withStream != null)
                {
                    // STGM_READ | STGM_SHARE_DENY_NONE: other programs can still use the file.
                    if (SHCreateStreamOnFileEx(path, 0x40, 0, false, IntPtr.Zero, out stream) != 0) throw new IOException("No stream");
                    withStream.Initialize(stream, STGM_READ);
                }
                else
                {
                    throw new NotSupportedException("Previewer can't be initialised");
                }

                preview = (IPreviewHandler)obj;
                handler = obj;
                RECT r = new RECT(host.ClientRectangle);
                preview.SetWindow(host.Handle, ref r);
                preview.DoPreview();
                return true;
            }
            catch (Exception ex)
            {
                Log.Write("Preview failed for " + path + ": " + ex.Message);
                handler = obj;
                Unload();
                return false;
            }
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

        public void Resize(System.Windows.Forms.Control host)
        {
            if (preview == null) return;
            try
            {
                RECT r = new RECT(host.ClientRectangle);
                preview.SetRect(ref r);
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

    static class Win32
    {
        [DllImport("user32.dll")]
        public static extern IntPtr SetFocus(IntPtr hwnd);
    }
}
