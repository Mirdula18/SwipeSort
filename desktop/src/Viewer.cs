using System;
using System.Collections.Generic;
using System.IO;
using System.Linq;
using System.Text;
using System.Threading.Tasks;
using System.Windows;
using System.Windows.Controls;
using System.Windows.Documents;
using System.Windows.Forms.Integration;
using System.Windows.Input;
using System.Windows.Interop;
using System.Windows.Media;
using System.Windows.Media.Imaging;
using System.Windows.Threading;

namespace SwipeSortDesktop
{
    enum ShowMode { Image, Media, Text, Office, Preview, Fallback }

    /** One place a Windows previewer (PDF...) can draw into. There are three: current and the next two. */
    class DocSlot
    {
        public WindowsFormsHost Host;
        public System.Windows.Forms.Panel Panel;
        public readonly PreviewHost Preview = new PreviewHost();   // used only on the preview thread
        public string Path;
        public Task<bool> Ready;
    }

    /**
     * Shows one file on the card, and gets the next few ready in the background:
     *   photos, text, Word / Excel / PowerPoint and icons: read on background threads and kept in memory;
     *   PDF and other previewers: the next one is opened in a second, hidden preview area;
     *   videos and music: the next one is opened in a second, hidden player.
     * So when you press a key, the next file is usually already there.
     */
    class Viewer
    {
        const int LookAhead = 6;

        readonly Window window;
        readonly Image imageView, fallbackImage;
        readonly Grid mediaPanel, docArea;
        readonly MediaElement mediaA, mediaB;
        readonly TextBlock audioIcon, timeText, fallbackText, loadingText;
        readonly Button playButton, muteButton;
        readonly Slider seekSlider;
        readonly TextBox textView;
        readonly FlowDocumentScrollViewer docView;
        readonly StackPanel fallbackPanel;

        readonly DocSlot[] slots = new DocSlot[3];   // the current preview + the next two
        readonly StaWorker previewWorker = new StaWorker("Previews");
        readonly StaWorker thumbWorker = new StaWorker("Thumbnails");
        readonly Dictionary<string, Task<object>> cache = new Dictionary<string, Task<object>>(StringComparer.OrdinalIgnoreCase);
        readonly DispatcherTimer mediaTimer;

        MediaElement active, spare;
        string spareMediaPath;
        DocSlot currentSlot;
        bool updatingSlider, muted, playing;
        int token;
        FileEntry shown;
        readonly System.Diagnostics.Stopwatch clock = new System.Diagnostics.Stopwatch();

        /** Writes to the log when a file took noticeably long to appear. */
        void Shown(FileEntry f, string how)
        {
            long ms = clock.ElapsedMilliseconds;
            if (ms > 250) Log.Write("Slow (" + ms + " ms, " + how + "): " + f.Name);
        }

        public Viewer(Window window)
        {
            this.window = window;
            imageView = Find<Image>("ImageView");
            fallbackImage = Find<Image>("FallbackImage");
            mediaPanel = Find<Grid>("MediaPanel");
            docArea = Find<Grid>("DocArea");
            mediaA = Find<MediaElement>("MediaA");
            mediaB = Find<MediaElement>("MediaB");
            audioIcon = Find<TextBlock>("AudioIcon");
            timeText = Find<TextBlock>("TimeText");
            fallbackText = Find<TextBlock>("FallbackText");
            loadingText = Find<TextBlock>("LoadingText");
            playButton = Find<Button>("PlayButton");
            muteButton = Find<Button>("MuteButton");
            seekSlider = Find<Slider>("SeekSlider");
            textView = Find<TextBox>("TextView");
            docView = Find<FlowDocumentScrollViewer>("DocView");
            fallbackPanel = Find<StackPanel>("FallbackPanel");

            active = mediaA;
            spare = mediaB;

            for (int i = 0; i < slots.Length; i++)
            {
                var slot = new DocSlot();
                slot.Panel = new System.Windows.Forms.Panel { BackColor = System.Drawing.Color.FromArgb(21, 21, 27) };
                slot.Host = new WindowsFormsHost { Child = slot.Panel, Visibility = Visibility.Hidden };
                docArea.Children.Add(slot.Host);
                slots[i] = slot;
            }

            // Both preview areas always get the size of the card, even the hidden one.
            docArea.SizeChanged += (s, e) =>
            {
                foreach (DocSlot slot in slots) ResizeSlot(slot);
            };

            mediaTimer = new DispatcherTimer { Interval = TimeSpan.FromMilliseconds(250) };
            mediaTimer.Tick += (s, e) => UpdateMediaPosition();
            foreach (MediaElement m in new[] { mediaA, mediaB })
            {
                m.MediaOpened += OnMediaOpened;
                m.MediaEnded += OnMediaEnded;
                m.MediaFailed += OnMediaFailed;
            }
            seekSlider.ValueChanged += (s, e) =>
            {
                if (!updatingSlider && active.Source != null) active.Position = TimeSpan.FromSeconds(seekSlider.Value);
            };
            playButton.Click += (s, e) => TogglePlay();
            muteButton.Click += (s, e) => ToggleMute();
        }

        T Find<T>(string name) where T : class
        {
            var o = window.FindName(name) as T;
            if (o == null) throw new InvalidOperationException("Missing screen part " + name);
            return o;
        }

        public bool PreviewShown
        {
            get { return currentSlot != null && currentSlot.Host.Visibility == Visibility.Visible; }
        }

        static ShowMode ModeOf(FileEntry f)
        {
            switch (f.Kind)
            {
                case Kind.Image: return ShowMode.Image;
                case Kind.Video:
                case Kind.Audio: return ShowMode.Media;
                case Kind.Text: return ShowMode.Text;
            }
            if (OfficeReader.CanRead(f.Ext)) return ShowMode.Office;
            if (PreviewHost.HasUsableHandler(f.Ext)) return ShowMode.Preview;
            return ShowMode.Fallback;
        }

        // =================================================================================
        // Background loading
        // =================================================================================

        /** Photos, text, Office files and icons: loaded once, on a background thread, then kept. */
        Task<object> Content(FileEntry f, ShowMode mode)
        {
            string path = f.Path;
            string key = mode == ShowMode.Fallback ? "icon:" + path : path;
            Task<object> t;
            if (cache.TryGetValue(key, out t)) return t;
            switch (mode)
            {
                case ShowMode.Image: t = Task.Run(() => (object)ImageDecoder.Load(path)); break;
                case ShowMode.Text: t = Task.Run(() => (object)ReadText(path)); break;
                case ShowMode.Office: t = Task.Run(() => (object)OfficeReader.Read(path)); break;
                default: t = thumbWorker.Run(() => (object)ShellThumb.Get(path, 256)); break;
            }
            cache[key] = t;
            return t;
        }

        /** Gets the next files ready while you look at [current]. */
        public void Prefetch(FileEntry current, IEnumerable<FileEntry> upcoming)
        {
            var keep = new HashSet<string>(StringComparer.OrdinalIgnoreCase);
            if (current != null)
            {
                keep.Add(current.Path);
                keep.Add("icon:" + current.Path);
            }
            int docsQueued = 0;
            bool mediaQueued = false;
            var upcomingDocs = new HashSet<string>(upcoming.Take(LookAhead).Where(x => ModeOf(x) == ShowMode.Preview).Take(slots.Length - 1).Select(x => x.Path), StringComparer.OrdinalIgnoreCase);
            foreach (FileEntry f in upcoming.Take(LookAhead))
            {
                ShowMode mode = ModeOf(f);
                switch (mode)
                {
                    case ShowMode.Preview:
                        if (docsQueued < slots.Length - 1) PreloadDoc(f.Path, upcomingDocs);
                        docsQueued++;
                        break;
                    case ShowMode.Media:
                        if (!mediaQueued) PreloadMedia(f.Path);
                        mediaQueued = true;
                        break;
                    default:
                        keep.Add(mode == ShowMode.Fallback ? "icon:" + f.Path : f.Path);
                        Content(f, mode);
                        break;
                }
            }
            foreach (string k in cache.Keys.Where(k => !keep.Contains(k)).ToList()) cache.Remove(k);
        }

        DocSlot SlotFor(string path)
        {
            return slots.FirstOrDefault(s => s.Path != null && string.Equals(s.Path, path, StringComparison.OrdinalIgnoreCase));
        }

        /** The card's size in screen pixels (a hidden preview area doesn't always know its own size). */
        RECT AreaRect()
        {
            double sx = 1, sy = 1;
            PresentationSource src = PresentationSource.FromVisual(window);
            if (src != null && src.CompositionTarget != null)
            {
                sx = src.CompositionTarget.TransformToDevice.M11;
                sy = src.CompositionTarget.TransformToDevice.M22;
            }
            return new RECT { Left = 0, Top = 0, Right = (int)Math.Round(docArea.ActualWidth * sx), Bottom = (int)Math.Round(docArea.ActualHeight * sy) };
        }

        void ResizeSlot(DocSlot slot)
        {
            RECT r = AreaRect();
            if (r.Right <= 0 || r.Bottom <= 0) return;
            slot.Panel.Size = new System.Drawing.Size(r.Right, r.Bottom);
            if (slot.Path == null) return;
            PreviewHost p = slot.Preview;
            // Some previewers (Adobe) ignore a resize to the size they already have, even if they
            // measured themselves wrongly while hidden: nudge by one pixel, then set the real size.
            RECT nudge = r;
            nudge.Bottom -= 1;
            previewWorker.Post(() =>
            {
                p.Resize(nudge);
                p.Resize(r);
            });
        }

        void LoadSlot(DocSlot slot, string path)
        {
            slot.Path = path;
            slot.Host.Visibility = Visibility.Hidden;
            IntPtr hwnd = slot.Panel.Handle;
            RECT rect = AreaRect();
            if (rect.Right > 0 && rect.Bottom > 0) slot.Panel.Size = new System.Drawing.Size(rect.Right, rect.Bottom);
            PreviewHost p = slot.Preview;
            slot.Ready = previewWorker.Run(() => p.Open(path, hwnd, rect));
        }

        void PreloadDoc(string path, HashSet<string> keep)
        {
            if (SlotFor(path) != null) return;
            // A slot that isn't on screen and isn't holding another of the next files.
            DocSlot free = slots.FirstOrDefault(s => s != currentSlot && (s.Path == null || !keep.Contains(s.Path)));
            if (free != null) LoadSlot(free, path);
        }

        void PreloadMedia(string path)
        {
            if (string.Equals(spareMediaPath, path, StringComparison.OrdinalIgnoreCase)) return;
            Close(spare);
            spare.IsMuted = true;
            spare.Source = FileUri(path);
            spare.Pause();   // opens the file and gets the first picture ready, without playing
            spareMediaPath = path;
        }

        // =================================================================================
        // Showing
        // =================================================================================

        /** Hides everything and stops what is playing (previews stay loaded for a quick undo). */
        public void Clear()
        {
            token++;
            shown = null;
            mediaTimer.Stop();
            Close(active);
            playing = false;
            if (currentSlot != null) currentSlot.Host.Visibility = Visibility.Hidden;
            currentSlot = null;
            imageView.Source = null;
            textView.Text = "";
            docView.Document = null;
            fallbackImage.Source = null;
            foreach (UIElement e in new UIElement[] { imageView, mediaPanel, textView, docView, fallbackPanel, loadingText })
                e.Visibility = Visibility.Collapsed;
        }

        public async void Show(FileEntry f)
        {
            Clear();
            int my = token;
            shown = f;
            clock.Restart();
            ShowMode mode = ModeOf(f);
            switch (mode)
            {
                case ShowMode.Media:
                    ShowMedia(f);
                    return;
                case ShowMode.Preview:
                    ShowPreview(f, my);
                    return;
                case ShowMode.Fallback:
                    ShowFallback(f, my, null);
                    return;
            }

            Task<object> task = Content(f, mode);
            if (!task.IsCompleted)
            {
                loadingText.Text = "Loading…";
                loadingText.Visibility = Visibility.Visible;
            }
            object result = null;
            string problem = null;
            try
            {
                result = await task;
            }
            catch (Exception ex)
            {
                problem = ex is InvalidDataException ? ex.Message : null;
                Log.Write("Could not show " + f.Path + ": " + ex.Message);
                cache.Remove(f.Path);   // try again next time
            }
            if (my != token) return;
            loadingText.Visibility = Visibility.Collapsed;

            var bmp = result as BitmapSource;
            var text = result as string;
            var doc = result as DocModel;
            if (bmp != null)
            {
                imageView.Source = bmp;
                imageView.Visibility = Visibility.Visible;
                Shown(f, "photo");
            }
            else if (text != null)
            {
                ShowText(text);
            }
            else if (doc != null && doc.PlainText != null)
            {
                ShowText(doc.PlainText);
            }
            else if (doc != null)
            {
                docView.Document = BuildDocument(doc);
                docView.Visibility = Visibility.Visible;
                Shown(f, "document");
            }
            else
            {
                ShowFallback(f, my, problem ?? (mode == ShowMode.Image ? "This picture can't be shown here." : "This file can't be shown here."));
            }
        }

        void ShowText(string text)
        {
            textView.Text = text;
            textView.ScrollToHome();
            textView.Visibility = Visibility.Visible;
        }

        async void ShowPreview(FileEntry f, int my)
        {
            DocSlot slot = SlotFor(f.Path);
            if (slot == null)
            {
                slot = slots.FirstOrDefault(s => s.Path == null) ?? slots.FirstOrDefault(s => s != currentSlot) ?? slots[0];
                LoadSlot(slot, f.Path);
            }
            currentSlot = slot;
            if (!slot.Ready.IsCompleted)
            {
                loadingText.Text = "Loading preview…";
                loadingText.Visibility = Visibility.Visible;
            }
            bool ok = false;
            try
            {
                ok = await slot.Ready;
            }
            catch (Exception ex)
            {
                Log.Write("Preview error: " + ex.Message);
            }
            if (my != token || currentSlot != slot) return;
            loadingText.Visibility = Visibility.Collapsed;
            if (ok)
            {
                foreach (DocSlot other in slots)
                    if (other != slot) other.Host.Visibility = Visibility.Hidden;
                slot.Host.Visibility = Visibility.Visible;
                ResizeSlot(slot);
                Shown(f, "preview");
                TakeKeyboardBack();
            }
            else
            {
                slot.Path = null;
                currentSlot = null;
                ShowFallback(f, my, "The preview for this file didn't load.");
            }
        }

        async void ShowFallback(FileEntry f, int my, string reason)
        {
            loadingText.Visibility = Visibility.Collapsed;
            fallbackText.Text = (reason ?? "No preview for " + (f.Ext.Length > 0 ? f.Ext.ToUpperInvariant().TrimStart('.') : "these") + " files.") +
                                "\nPress Enter to open it in its own app.";
            fallbackImage.Source = null;
            fallbackPanel.Visibility = Visibility.Visible;
            BitmapSource icon = null;
            try
            {
                icon = await Content(f, ShowMode.Fallback) as BitmapSource;
            }
            catch (Exception)
            {
            }
            if (my == token) fallbackImage.Source = icon;
        }

        FlowDocument BuildDocument(DocModel m)
        {
            var fg = (Brush)window.FindResource("Fg");
            var accent = (Brush)window.FindResource("Accent");
            var doc = new FlowDocument
            {
                PagePadding = new Thickness(34, 26, 34, 34),
                FontFamily = new FontFamily("Segoe UI"),
                FontSize = 15,
                Foreground = fg,
                Background = (Brush)window.FindResource("CardBg"),
                ColumnWidth = 100000,
                TextAlignment = TextAlignment.Left,
            };
            if (m.Picture != null)
            {
                var img = new Image { Source = m.Picture, MaxHeight = 320, Stretch = Stretch.Uniform, HorizontalAlignment = HorizontalAlignment.Left };
                doc.Blocks.Add(new BlockUIContainer(img) { Margin = new Thickness(0, 0, 0, 18) });
            }
            foreach (DocBlock b in m.Blocks)
            {
                var p = new Paragraph(new Run(b.Text)) { Margin = new Thickness(0, 0, 0, 8) };
                if (b.Style == 1)
                {
                    p.FontSize = 19;
                    p.FontWeight = FontWeights.SemiBold;
                    p.Margin = new Thickness(0, 10, 0, 6);
                }
                else if (b.Style == 2)
                {
                    p.FontSize = 23;
                    p.FontWeight = FontWeights.Bold;
                    p.Foreground = accent;
                    p.Margin = new Thickness(0, 22, 0, 8);
                }
                doc.Blocks.Add(p);
            }
            return doc;
        }

        static string ReadText(string path)
        {
            using (var fs = new FileStream(path, FileMode.Open, FileAccess.Read, FileShare.ReadWrite | FileShare.Delete))
            using (var reader = new StreamReader(fs, Encoding.UTF8, true))
            {
                var buffer = new char[400000];
                int n = reader.ReadBlock(buffer, 0, buffer.Length);
                string s = new string(buffer, 0, n);
                if (!reader.EndOfStream) s += "\n\n… (the file is longer — press Enter to open all of it)";
                return s;
            }
        }

        // =================================================================================
        // Previews and the keyboard
        // =================================================================================

        /** Hides the document preview so something can be drawn over it (animation, dialogs). */
        public void HidePreview()
        {
            if (currentSlot != null) currentSlot.Host.Visibility = Visibility.Hidden;
        }

        public void RestorePreview()
        {
            DocSlot s = currentSlot;
            if (s != null && s.Ready != null && s.Ready.IsCompleted && !s.Ready.IsFaulted && s.Ready.Result)
                s.Host.Visibility = Visibility.Visible;
        }

        /** A previewer (another program) may have taken the keyboard: give it back to the app. */
        public void TakeKeyboardBack()
        {
            if (!PreviewShown) return;
            IntPtr hwnd = new WindowInteropHelper(window).Handle;
            if (hwnd != IntPtr.Zero) Win32.SetFocus(hwnd);
            window.Focus();
            Keyboard.Focus(window);
        }

        /** Lets go of every file (before files are moved or deleted). */
        public Task ReleaseAll()
        {
            Clear();
            Close(spare);
            spareMediaPath = null;
            cache.Clear();
            var tasks = new List<Task<bool>>();
            foreach (DocSlot s in slots)
            {
                s.Path = null;
                s.Ready = null;
                PreviewHost p = s.Preview;
                tasks.Add(previewWorker.Run(() =>
                {
                    p.Unload();
                    return true;
                }));
            }
            return Task.WhenAll(tasks);
        }

        public void Shutdown()
        {
            Clear();
            Close(spare);
            foreach (DocSlot s in slots)
            {
                PreviewHost p = s.Preview;
                previewWorker.Post(p.Unload);
            }
            previewWorker.Stop();
            thumbWorker.Stop();
        }

        // =================================================================================
        // Video and music
        // =================================================================================

        static Uri FileUri(string path)
        {
            // UriBuilder escapes characters like '#' that would otherwise break the path.
            return new UriBuilder { Scheme = Uri.UriSchemeFile, Host = "", Path = path }.Uri;
        }

        static void Close(MediaElement m)
        {
            if (m.Source == null) return;
            m.Stop();
            m.Close();
            m.Source = null;   // lets go of the file
        }

        void ShowMedia(FileEntry f)
        {
            mediaPanel.Visibility = Visibility.Visible;
            audioIcon.Visibility = f.Kind == Kind.Audio ? Visibility.Visible : Visibility.Collapsed;
            if (string.Equals(spareMediaPath, f.Path, StringComparison.OrdinalIgnoreCase))
            {
                // Already opened in the background: just swap the two players.
                MediaElement old = active;
                active = spare;
                spare = old;
                spareMediaPath = null;
            }
            else
            {
                active.Source = FileUri(f.Path);
            }
            spare.Visibility = Visibility.Hidden;
            active.Visibility = Visibility.Visible;
            active.IsMuted = muted;
            updatingSlider = true;
            seekSlider.Value = 0;
            seekSlider.Maximum = active.NaturalDuration.HasTimeSpan ? Math.Max(0.1, active.NaturalDuration.TimeSpan.TotalSeconds) : 1;
            updatingSlider = false;
            active.Play();
            playing = true;
            playButton.Content = "⏸";
            mediaTimer.Start();
        }

        void OnMediaOpened(object sender, RoutedEventArgs e)
        {
            if (sender != active || !active.NaturalDuration.HasTimeSpan) return;
            updatingSlider = true;
            seekSlider.Maximum = Math.Max(0.1, active.NaturalDuration.TimeSpan.TotalSeconds);
            updatingSlider = false;
            UpdateMediaPosition();
        }

        void OnMediaEnded(object sender, RoutedEventArgs e)
        {
            if (sender != active) return;
            active.Pause();
            active.Position = TimeSpan.Zero;
            playing = false;
            playButton.Content = "▶";
            UpdateMediaPosition();
        }

        void OnMediaFailed(object sender, ExceptionRoutedEventArgs e)
        {
            var m = (MediaElement)sender;
            if (m == spare)
            {
                spareMediaPath = null;
                Close(spare);
                return;
            }
            FileEntry f = shown;
            Close(active);
            mediaTimer.Stop();
            mediaPanel.Visibility = Visibility.Collapsed;
            if (f != null) ShowFallback(f, token, "Windows can't play this file inside the app.");
        }

        public void TogglePlay()
        {
            if (active.Source == null || mediaPanel.Visibility != Visibility.Visible) return;
            if (playing) PauseMedia();
            else
            {
                active.Play();
                playing = true;
                playButton.Content = "⏸";
            }
        }

        public void PauseMedia()
        {
            if (active.Source == null || !playing) return;
            active.Pause();
            playing = false;
            playButton.Content = "▶";
        }

        public void ToggleMute()
        {
            muted = !muted;
            active.IsMuted = muted;
            muteButton.Content = muted ? "🔇" : "🔊";
        }

        void UpdateMediaPosition()
        {
            if (active.Source == null) return;
            TimeSpan pos = active.Position;
            TimeSpan total = active.NaturalDuration.HasTimeSpan ? active.NaturalDuration.TimeSpan : TimeSpan.Zero;
            updatingSlider = true;
            seekSlider.Value = Math.Min(seekSlider.Maximum, pos.TotalSeconds);
            updatingSlider = false;
            timeText.Text = Fmt.Time(pos) + " / " + Fmt.Time(total);
        }
    }
}
