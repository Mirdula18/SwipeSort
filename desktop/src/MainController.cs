using System;
using System.Collections.Generic;
using System.Diagnostics;
using System.Globalization;
using System.IO;
using System.Linq;
using System.Text;
using System.Threading.Tasks;
using System.Windows;
using System.Windows.Controls;
using System.Windows.Forms.Integration;
using System.Windows.Input;
using System.Windows.Interop;
using System.Windows.Media;
using System.Windows.Media.Animation;
using System.Windows.Media.Imaging;
using System.Windows.Threading;
using Microsoft.VisualBasic.FileIO;

namespace SwipeSortDesktop
{
    enum TypeFilter { All, Photos, Videos, Audio, Documents, Other }
    enum SortOrder { Newest, Oldest, Largest, Name, Random }

    class UndoEntry
    {
        public FileEntry File;
        public char Action;   // 'K' keep, 'D' delete, 'M' move
    }

    /** The main window: one file at a time; keep, delete, move; undo; review and apply. */
    class MainController
    {
        public readonly Window Window;

        // Screen parts (from MainWindow.xaml).
        readonly Button openButton, reviewButton, menuButton, playButton, muteButton, fallbackOpen, messageButton;
        readonly Button deleteButton, undoButton, skipButton, moveButton, keepButton, openFileButton;
        readonly TextBlock folderText, leftText, audioIcon, timeText, fallbackText, loadingText;
        readonly TextBlock messageTitle, messageBody, stampText, nameText, detailText, counterText;
        readonly CheckBox subfoldersCheck;
        readonly ComboBox typeCombo, orderCombo, monthCombo;
        readonly Grid stage, mediaPanel;
        readonly Image imageView, fallbackImage;
        readonly MediaElement media;
        readonly Slider seekSlider;
        readonly TextBox textView;
        readonly Border docArea, stamp;
        readonly StackPanel fallbackPanel, messagePanel;
        readonly System.Windows.Forms.Panel docPanel;
        readonly TranslateTransform shift = new TranslateTransform();

        readonly Store store = new Store();
        readonly PreviewHost preview = new PreviewHost();
        readonly ImageCache images = new ImageCache();
        readonly DispatcherTimer mediaTimer;

        string root;
        List<FileEntry> all = new List<FileEntry>();
        List<string> folders = new List<string>();
        List<FileEntry> deck = new List<FileEntry>();
        readonly List<UndoEntry> undo = new List<UndoEntry>();
        FileEntry current;
        bool busy, scanning, suppressEvents, updatingSlider, muted;
        int showToken;
        int sessionKept, sessionDeleted, sessionMoved;
        readonly int randomSeed = Environment.TickCount;
        Action messageAction;

        public MainController()
        {
            Window = (Window)Xaml.Load("MainWindow.xaml");
            openButton = Find<Button>("OpenButton");
            reviewButton = Find<Button>("ReviewButton");
            menuButton = Find<Button>("MenuButton");
            playButton = Find<Button>("PlayButton");
            muteButton = Find<Button>("MuteButton");
            fallbackOpen = Find<Button>("FallbackOpen");
            messageButton = Find<Button>("MessageButton");
            deleteButton = Find<Button>("DeleteButton");
            undoButton = Find<Button>("UndoButton");
            skipButton = Find<Button>("SkipButton");
            moveButton = Find<Button>("MoveButton");
            keepButton = Find<Button>("KeepButton");
            openFileButton = Find<Button>("OpenFileButton");
            folderText = Find<TextBlock>("FolderText");
            leftText = Find<TextBlock>("LeftText");
            audioIcon = Find<TextBlock>("AudioIcon");
            timeText = Find<TextBlock>("TimeText");
            fallbackText = Find<TextBlock>("FallbackText");
            loadingText = Find<TextBlock>("LoadingText");
            messageTitle = Find<TextBlock>("MessageTitle");
            messageBody = Find<TextBlock>("MessageBody");
            stampText = Find<TextBlock>("StampText");
            nameText = Find<TextBlock>("NameText");
            detailText = Find<TextBlock>("DetailText");
            counterText = Find<TextBlock>("CounterText");
            subfoldersCheck = Find<CheckBox>("SubfoldersCheck");
            typeCombo = Find<ComboBox>("TypeCombo");
            orderCombo = Find<ComboBox>("OrderCombo");
            monthCombo = Find<ComboBox>("MonthCombo");
            stage = Find<Grid>("Stage");
            mediaPanel = Find<Grid>("MediaPanel");
            imageView = Find<Image>("ImageView");
            fallbackImage = Find<Image>("FallbackImage");
            media = Find<MediaElement>("Media");
            seekSlider = Find<Slider>("SeekSlider");
            textView = Find<TextBox>("TextView");
            docArea = Find<Border>("DocArea");
            stamp = Find<Border>("Stamp");
            fallbackPanel = Find<StackPanel>("FallbackPanel");
            messagePanel = Find<StackPanel>("MessagePanel");

            Window.Icon = Xaml.AppIcon();
            stage.RenderTransform = shift;

            // Windows' own previewers draw into this (a classic Windows panel inside the WPF window).
            docPanel = new System.Windows.Forms.Panel { BackColor = System.Drawing.Color.FromArgb(21, 21, 27) };
            docPanel.Resize += (s, e) => preview.Resize(docPanel);
            docArea.Child = new WindowsFormsHost { Child = docPanel };

            mediaTimer = new DispatcherTimer { Interval = TimeSpan.FromMilliseconds(250) };
            mediaTimer.Tick += (s, e) => UpdateMediaPosition();

            FillCombo(typeCombo, "All files", "Photos", "Videos", "Audio", "Documents", "Other");
            FillCombo(orderCombo, "Newest first", "Oldest first", "Largest first", "Name A–Z", "Random");
            suppressEvents = true;
            typeCombo.SelectedIndex = Clamp(store.GetInt("type", 0), 0, 5);
            orderCombo.SelectedIndex = Clamp(store.GetInt("order", 0), 0, 4);
            subfoldersCheck.IsChecked = store.Get("subfolders", "0") == "1";
            suppressEvents = false;

            WireEvents();
            UpdateButtons();

            string last = store.Get("lastFolder", "");
            if (last.Length > 0 && Directory.Exists(last))
                Window.Loaded += (s, e) => Scan(last);
            else
                ShowWelcome();
        }

        T Find<T>(string name) where T : class
        {
            var o = Window.FindName(name) as T;
            if (o == null) throw new InvalidOperationException("Missing screen part " + name);
            return o;
        }

        static int Clamp(int v, int lo, int hi) { return Math.Max(lo, Math.Min(hi, v)); }

        static void FillCombo(ComboBox c, params string[] labels)
        {
            c.Items.Clear();
            foreach (string l in labels) c.Items.Add(new ComboBoxItem { Content = l });
        }

        void WireEvents()
        {
            Window.PreviewKeyDown += OnKey;
            Window.Closing += (s, e) =>
            {
                preview.Unload();
                StopMedia();
            };
            // Clicking anywhere in the app (outside a document preview) takes the keyboard back.
            Window.PreviewMouseDown += (s, e) => TakeKeyboardBack();
            Window.Activated += (s, e) => TakeKeyboardBack();

            openButton.Click += (s, e) => OpenFolder();
            reviewButton.Click += (s, e) => OpenReview();
            menuButton.Click += (s, e) => ShowMenu();
            deleteButton.Click += (s, e) => Act('D', null);
            keepButton.Click += (s, e) => Act('K', null);
            moveButton.Click += (s, e) => OpenMovePicker();
            undoButton.Click += (s, e) => Undo();
            skipButton.Click += (s, e) => Skip();
            openFileButton.Click += (s, e) => OpenExternally();
            fallbackOpen.Click += (s, e) => OpenExternally();
            messageButton.Click += (s, e) =>
            {
                if (messageAction != null) messageAction();
            };
            playButton.Click += (s, e) => TogglePlay();
            muteButton.Click += (s, e) => ToggleMute();

            subfoldersCheck.Click += (s, e) =>
            {
                store.Set("subfolders", subfoldersCheck.IsChecked == true ? "1" : "0");
                if (root != null) Scan(root);
            };
            typeCombo.SelectionChanged += (s, e) =>
            {
                if (suppressEvents) return;
                store.Set("type", typeCombo.SelectedIndex.ToString(CultureInfo.InvariantCulture));
                RebuildMonthCombo();
                RebuildDeck(null);
                FocusApp();
            };
            orderCombo.SelectionChanged += (s, e) =>
            {
                if (suppressEvents) return;
                store.Set("order", orderCombo.SelectedIndex.ToString(CultureInfo.InvariantCulture));
                RebuildDeck(null);
                FocusApp();
            };
            monthCombo.SelectionChanged += (s, e) =>
            {
                if (suppressEvents) return;
                RebuildDeck(null);
                FocusApp();
            };

            media.MediaOpened += (s, e) =>
            {
                if (media.NaturalDuration.HasTimeSpan)
                {
                    updatingSlider = true;
                    seekSlider.Maximum = Math.Max(0.1, media.NaturalDuration.TimeSpan.TotalSeconds);
                    updatingSlider = false;
                }
                UpdateMediaPosition();
            };
            media.MediaEnded += (s, e) =>
            {
                media.Pause();
                media.Position = TimeSpan.Zero;
                playButton.Content = "▶";
                UpdateMediaPosition();
            };
            media.MediaFailed += (s, e) =>
            {
                FileEntry f = current;
                StopMedia();
                mediaPanel.Visibility = Visibility.Collapsed;
                if (f != null) ShowDocOrFallback(f, showToken, "Windows can't play this file inside the app.");
            };
            seekSlider.ValueChanged += (s, e) =>
            {
                if (!updatingSlider) media.Position = TimeSpan.FromSeconds(seekSlider.Value);
            };
        }

        // =================================================================================
        // Keyboard
        // =================================================================================

        void OnKey(object sender, KeyEventArgs e)
        {
            // Typing in a text box, or choosing in an open drop-down list: leave the keys alone.
            var tb = e.OriginalSource as TextBox;
            if (tb != null && !tb.IsReadOnly) return;
            if (typeCombo.IsDropDownOpen || orderCombo.IsDropDownOpen || monthCombo.IsDropDownOpen) return;

            Key key = e.Key == Key.System ? e.SystemKey : e.Key;
            bool ctrl = (Keyboard.Modifiers & ModifierKeys.Control) != 0;
            switch (key)
            {
                case Key.Left:
                case Key.A:
                    Act('D', null);
                    break;
                case Key.Right:
                case Key.D:
                    Act('K', null);
                    break;
                case Key.Up:
                case Key.W:
                    OpenMovePicker();
                    break;
                case Key.Down:
                case Key.S:
                    Skip();
                    break;
                case Key.Z:
                case Key.Back:
                    Undo();
                    break;
                case Key.Space:
                    TogglePlay();
                    break;
                case Key.M:
                    ToggleMute();
                    break;
                case Key.Enter:
                    OpenExternally();
                    break;
                case Key.R:
                    OpenReview();
                    break;
                case Key.O:
                    if (!ctrl) return;
                    OpenFolder();
                    break;
                case Key.F5:
                    if (root != null) Scan(root);
                    break;
                case Key.F1:
                    ShowShortcuts();
                    break;
                default:
                    return;
            }
            e.Handled = true;
        }

        void FocusApp()
        {
            Window.Focus();
            Keyboard.Focus(Window);
        }

        /** A document preview (another program) may have taken the keyboard: give it back to the app. */
        void TakeKeyboardBack()
        {
            if (!preview.IsOpen) return;
            IntPtr hwnd = new WindowInteropHelper(Window).Handle;
            if (hwnd != IntPtr.Zero) Win32.SetFocus(hwnd);
            FocusApp();
        }

        // =================================================================================
        // Folder
        // =================================================================================

        void OpenFolder()
        {
            string path = FolderPicker.Pick(Window, "Choose a folder to clean up", root);
            if (path != null) Scan(path);
        }

        async void Scan(string folder)
        {
            root = folder;
            store.Set("lastFolder", folder);
            folderText.Text = folder;
            folderText.ToolTip = folder;
            Window.Title = "SwipeSort — " + Path.GetFileName(folder.TrimEnd('\\'));
            scanning = true;
            ClearViewer();
            current = null;
            undo.Clear();
            ShowMessage("Reading the folder…", "", null, null);
            UpdateButtons();

            bool recursive = subfoldersCheck.IsChecked == true;
            ScanResult result;
            try
            {
                result = await Task.Run(() => Scanner.Scan(folder, recursive));
            }
            catch (Exception ex)
            {
                scanning = false;
                ShowMessage("Can't read this folder", ex.Message, "Choose another folder", OpenFolder);
                return;
            }
            if (!string.Equals(root, folder, StringComparison.OrdinalIgnoreCase)) return; // another folder was opened meanwhile

            all = result.Files;
            folders = result.Folders;
            scanning = false;
            Log.Write("Opened " + folder + ": " + all.Count + " files, " + folders.Count + " subfolders");
            RebuildMonthCombo();
            RebuildDeck(null);
        }

        // =================================================================================
        // The stack of files
        // =================================================================================

        TypeFilter CurrentType { get { return (TypeFilter)Math.Max(0, typeCombo.SelectedIndex); } }
        SortOrder CurrentOrder { get { return (SortOrder)Math.Max(0, orderCombo.SelectedIndex); } }

        string CurrentMonth
        {
            get
            {
                var item = monthCombo.SelectedItem as ComboBoxItem;
                return item == null ? null : item.Tag as string;
            }
        }

        bool MatchesType(FileEntry f)
        {
            switch (CurrentType)
            {
                case TypeFilter.Photos: return f.Kind == Kind.Image;
                case TypeFilter.Videos: return f.Kind == Kind.Video;
                case TypeFilter.Audio: return f.Kind == Kind.Audio;
                case TypeFilter.Documents: return f.Kind == Kind.Document || f.Kind == Kind.Text;
                case TypeFilter.Other: return f.Kind == Kind.Other;
                default: return true;
            }
        }

        bool IsWaiting(FileEntry f)
        {
            return !store.IsKept(f.Path) && !store.IsQueued(f.Path);
        }

        /** Month list: "All dates" + every month that still has files of the chosen type. */
        void RebuildMonthCombo()
        {
            string selected = CurrentMonth;
            suppressEvents = true;
            monthCombo.Items.Clear();
            var waiting = all.Where(f => IsWaiting(f) && MatchesType(f)).ToList();
            monthCombo.Items.Add(new ComboBoxItem { Content = "All dates (" + Fmt.Count(waiting.Count) + ")", Tag = null });
            int index = 0;
            foreach (var g in waiting.GroupBy(f => f.MonthKey).OrderByDescending(g => g.Key))
            {
                DateTime d = DateTime.ParseExact(g.Key + "-01", "yyyy-MM-dd", CultureInfo.InvariantCulture);
                monthCombo.Items.Add(new ComboBoxItem
                {
                    Content = d.ToString("MMMM yyyy", CultureInfo.CurrentCulture) + "  (" + Fmt.Count(g.Count()) + ")",
                    Tag = g.Key,
                });
                if (g.Key == selected) index = monthCombo.Items.Count - 1;
            }
            monthCombo.SelectedIndex = index;
            suppressEvents = false;
        }

        /** Rebuilds the stack from the filters. [keepOnTop] stays the current file if it is still waiting. */
        void RebuildDeck(FileEntry keepOnTop)
        {
            if (root == null || scanning) return;
            string month = CurrentMonth;
            IEnumerable<FileEntry> q = all.Where(f => IsWaiting(f) && MatchesType(f) && (month == null || f.MonthKey == month));
            switch (CurrentOrder)
            {
                case SortOrder.Oldest: q = q.OrderBy(f => f.Modified); break;
                case SortOrder.Largest: q = q.OrderByDescending(f => f.Size); break;
                case SortOrder.Name: q = q.OrderBy(f => f.Path, StringComparer.CurrentCultureIgnoreCase); break;
                case SortOrder.Random: q = q.OrderBy(f => (f.Path.GetHashCode() ^ randomSeed) * 16777619); break;
                default: q = q.OrderByDescending(f => f.Modified); break;
            }
            deck = q.ToList();
            if (keepOnTop != null)
            {
                int i = deck.IndexOf(keepOnTop);
                if (i > 0)
                {
                    deck.RemoveAt(i);
                    deck.Insert(0, keepOnTop);
                }
            }
            ShowCurrent();
        }

        /** Keep (K), delete (D) or move (M, to [target]) the current file. Only queued; nothing changes yet. */
        void Act(char action, string target)
        {
            if (busy || current == null) return;
            FileEntry file = current;
            if (action == 'K')
            {
                store.AddKept(file.Path);
                sessionKept++;
            }
            else
            {
                store.AddQueue(new QueueItem { Path = file.Path, IsDelete = action == 'D', Target = target, Size = file.Size });
                if (action == 'D') sessionDeleted++;
                else sessionMoved++;
            }
            undo.Add(new UndoEntry { File = file, Action = action });
            deck.Remove(file);
            AnimateOut(action, ShowCurrent);
        }

        void Undo()
        {
            if (busy || undo.Count == 0) return;
            UndoEntry u = undo[undo.Count - 1];
            undo.RemoveAt(undo.Count - 1);
            if (u.Action == 'K')
            {
                store.RemoveKept(u.File.Path);
                sessionKept--;
            }
            else
            {
                store.RemoveQueue(u.File.Path);
                if (u.Action == 'D') sessionDeleted--;
                else sessionMoved--;
            }
            deck.Remove(u.File);
            deck.Insert(0, u.File);
            ShowCurrent();
        }

        /** Not now: puts the file at the end of the stack. */
        void Skip()
        {
            if (busy || deck.Count < 2) return;
            FileEntry f = deck[0];
            deck.RemoveAt(0);
            deck.Add(f);
            ShowCurrent();
        }

        void AnimateOut(char action, Action done)
        {
            busy = true;
            docArea.Visibility = Visibility.Collapsed;   // the document preview can't slide; hide it first
            preview.Unload();
            if (media.Source != null) media.Pause();

            string label;
            Brush brush;
            double w = Math.Max(400, stage.ActualWidth), h = Math.Max(300, stage.ActualHeight);
            DependencyProperty prop = TranslateTransform.XProperty;
            double to;
            if (action == 'K') { label = "KEEP"; brush = (Brush)Window.FindResource("KeepBrush"); to = w * 1.1; }
            else if (action == 'D') { label = "DELETE"; brush = (Brush)Window.FindResource("DeleteBrush"); to = -w * 1.1; }
            else { label = "MOVE"; brush = (Brush)Window.FindResource("MoveBrush"); to = -h * 1.1; prop = TranslateTransform.YProperty; }

            stampText.Text = label;
            stampText.Foreground = brush;
            stamp.BorderBrush = brush;
            stamp.Visibility = Visibility.Visible;

            var anim = new DoubleAnimation(0, to, new Duration(TimeSpan.FromMilliseconds(190)))
            {
                BeginTime = TimeSpan.FromMilliseconds(70),
                EasingFunction = new QuadraticEase { EasingMode = EasingMode.EaseIn },
            };
            anim.Completed += (s, e) =>
            {
                shift.BeginAnimation(TranslateTransform.XProperty, null);
                shift.BeginAnimation(TranslateTransform.YProperty, null);
                shift.X = 0;
                shift.Y = 0;
                stamp.Visibility = Visibility.Collapsed;
                busy = false;
                done();
            };
            shift.BeginAnimation(prop, anim);
        }

        // =================================================================================
        // Showing one file
        // =================================================================================

        void ClearViewer()
        {
            preview.Unload();
            StopMedia();
            imageView.Source = null;
            textView.Text = "";
            fallbackImage.Source = null;
            foreach (UIElement e in new UIElement[] { imageView, mediaPanel, textView, docArea, fallbackPanel, loadingText, messagePanel })
                e.Visibility = Visibility.Collapsed;
        }

        async void ShowCurrent()
        {
            int token = ++showToken;
            ClearViewer();
            current = deck.Count > 0 ? deck[0] : null;
            UpdateInfo();
            UpdateButtons();
            if (current == null)
            {
                ShowEmptyState();
                return;
            }

            // Start decoding the next photos now, so they appear instantly.
            images.KeepOnly(deck.Take(4).Where(x => x.Kind == Kind.Image).Select(x => x.Path));

            FileEntry f = current;
            switch (f.Kind)
            {
                case Kind.Image:
                    loadingText.Text = "Loading…";
                    loadingText.Visibility = Visibility.Visible;
                    BitmapSource bmp = null;
                    try
                    {
                        bmp = await images.Get(f.Path);
                    }
                    catch (Exception ex)
                    {
                        Log.Write("Image decode failed for " + f.Path + ": " + ex.Message);
                    }
                    if (token != showToken) return;
                    loadingText.Visibility = Visibility.Collapsed;
                    if (bmp != null)
                    {
                        imageView.Source = bmp;
                        imageView.Visibility = Visibility.Visible;
                    }
                    else
                    {
                        ShowDocOrFallback(f, token, "This picture can't be shown here.");
                    }
                    break;

                case Kind.Video:
                case Kind.Audio:
                    ShowMedia(f);
                    break;

                case Kind.Text:
                    loadingText.Text = "Loading…";
                    loadingText.Visibility = Visibility.Visible;
                    string text = await Task.Run(() => ReadText(f.Path));
                    if (token != showToken) return;
                    loadingText.Visibility = Visibility.Collapsed;
                    textView.Text = text;
                    textView.ScrollToHome();
                    textView.Visibility = Visibility.Visible;
                    break;

                default:
                    ShowDocOrFallback(f, token, null);
                    break;
            }
        }

        /** PDF, Word, Excel... through Windows' own previewer; otherwise a big icon and "Open". */
        void ShowDocOrFallback(FileEntry f, int token, string reason)
        {
            if (PreviewHost.FindHandler(f.Ext) == null)
            {
                ShowFallback(f, reason);
                return;
            }
            loadingText.Text = "Loading preview…";
            loadingText.Visibility = Visibility.Visible;
            // Let "Loading preview…" appear before the (sometimes slow) previewer starts.
            Window.Dispatcher.BeginInvoke(DispatcherPriority.Background, new Action(() =>
            {
                if (token != showToken) return;
                docArea.Visibility = Visibility.Visible;
                Window.UpdateLayout();
                bool ok = preview.Open(f.Path, docPanel);
                if (token != showToken)
                {
                    preview.Unload();
                    return;
                }
                loadingText.Visibility = Visibility.Collapsed;
                if (ok)
                {
                    TakeKeyboardBack();
                }
                else
                {
                    docArea.Visibility = Visibility.Collapsed;
                    ShowFallback(f, reason ?? "The preview for this file didn't load.");
                }
            }));
        }

        void ShowFallback(FileEntry f, string reason)
        {
            loadingText.Visibility = Visibility.Collapsed;
            fallbackImage.Source = ShellThumb.Get(f.Path, 256);
            fallbackText.Text = (reason ?? "No preview for " + (f.Ext.Length > 0 ? f.Ext.ToUpperInvariant().TrimStart('.') : "these") + " files.") +
                                "\nPress Enter to open it in its own app.";
            fallbackPanel.Visibility = Visibility.Visible;
        }

        static string ReadText(string path)
        {
            try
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
            catch (Exception ex)
            {
                return "Could not read this file: " + ex.Message;
            }
        }

        void ShowMedia(FileEntry f)
        {
            mediaPanel.Visibility = Visibility.Visible;
            audioIcon.Visibility = f.Kind == Kind.Audio ? Visibility.Visible : Visibility.Collapsed;
            updatingSlider = true;
            seekSlider.Value = 0;
            seekSlider.Maximum = 1;
            updatingSlider = false;
            media.IsMuted = muted;
            media.Source = FileUri(f.Path);
            media.Play();
            playButton.Content = "⏸";
            mediaTimer.Start();
        }

        static Uri FileUri(string path)
        {
            // UriBuilder escapes characters like '#' that would otherwise break the path.
            return new UriBuilder { Scheme = Uri.UriSchemeFile, Host = "", Path = path }.Uri;
        }

        void StopMedia()
        {
            mediaTimer.Stop();
            if (media.Source != null)
            {
                media.Stop();
                media.Close();
                media.Source = null;   // lets go of the file
            }
        }

        void TogglePlay()
        {
            if (media.Source == null || mediaPanel.Visibility != Visibility.Visible) return;
            if ((string)playButton.Content == "⏸")
            {
                media.Pause();
                playButton.Content = "▶";
            }
            else
            {
                media.Play();
                playButton.Content = "⏸";
            }
        }

        void ToggleMute()
        {
            muted = !muted;
            media.IsMuted = muted;
            muteButton.Content = muted ? "🔇" : "🔊";
        }

        void UpdateMediaPosition()
        {
            if (media.Source == null) return;
            TimeSpan pos = media.Position;
            TimeSpan total = media.NaturalDuration.HasTimeSpan ? media.NaturalDuration.TimeSpan : TimeSpan.Zero;
            updatingSlider = true;
            seekSlider.Value = Math.Min(seekSlider.Maximum, pos.TotalSeconds);
            updatingSlider = false;
            timeText.Text = Fmt.Time(pos) + " / " + Fmt.Time(total);
        }

        void OpenExternally()
        {
            if (current == null) return;
            if (media.Source != null && (string)playButton.Content == "⏸") TogglePlay();
            try
            {
                Process.Start(new ProcessStartInfo(current.Path) { UseShellExecute = true });
            }
            catch (Exception ex)
            {
                MessageBox.Show(Window, "Windows could not open this file:\n" + ex.Message, "SwipeSort");
            }
        }

        // =================================================================================
        // Texts on screen
        // =================================================================================

        void UpdateInfo()
        {
            if (current == null)
            {
                nameText.Text = "";
                detailText.Text = "";
                counterText.Text = "";
                return;
            }
            FileEntry f = current;
            nameText.Text = f.Name;
            detailText.Text = FileTypes.Label(f.Kind) + "  ·  " + Fmt.Size(f.Size) + "  ·  " +
                              f.Modified.ToString("d MMM yyyy, HH:mm", CultureInfo.CurrentCulture) + "  ·  " +
                              Fmt.Relative(f.Folder, root);
            counterText.Text = f.Kind == Kind.Document || f.Kind == Kind.Other
                ? "If the keys stop working, click this bar"
                : "";
        }

        void UpdateButtons()
        {
            bool has = current != null && !scanning;
            deleteButton.IsEnabled = has;
            keepButton.IsEnabled = has;
            moveButton.IsEnabled = has;
            openFileButton.IsEnabled = has;
            skipButton.IsEnabled = has && deck.Count > 1;
            undoButton.IsEnabled = undo.Count > 0 && !scanning;
            leftText.Text = root == null || scanning ? "" : Fmt.Count(deck.Count) + " left";
            reviewButton.Content = "Review (" + Fmt.Count(store.Queue.Count) + ")";
        }

        void ShowMessage(string title, string body, string button, Action action)
        {
            ClearViewer();
            messageTitle.Text = title;
            messageBody.Text = body;
            messageBody.Visibility = string.IsNullOrEmpty(body) ? Visibility.Collapsed : Visibility.Visible;
            messageButton.Content = button;
            messageButton.Visibility = button == null ? Visibility.Collapsed : Visibility.Visible;
            messageAction = action;
            messagePanel.Visibility = Visibility.Visible;
        }

        const string Shortcuts =
            "A or ←   Delete (goes to the Recycle Bin after Apply)\n" +
            "D or →   Keep (never shown again)\n" +
            "W or ↑   Move to a folder\n" +
            "S or ↓   Skip for now\n" +
            "Z or Backspace   Undo\n" +
            "Space   Play / pause      M   Mute\n" +
            "Enter   Open in its own app\n" +
            "R   Review & apply      Ctrl+O   Open folder      F5   Re-read folder";

        void ShowWelcome()
        {
            ShowMessage("Pick a folder to start",
                "SwipeSort shows the files of a folder one at a time.\n" +
                "Nothing is deleted or moved until you open Review and press Apply.\n\n" + Shortcuts,
                "📂  Open folder", OpenFolder);
        }

        void ShowEmptyState()
        {
            if (root == null)
            {
                ShowWelcome();
                return;
            }
            int waitingAnyFilter = all.Count(IsWaiting);
            string queued = store.Queue.Count > 0 ? "Review & apply (" + Fmt.Count(store.Queue.Count) + ")" : null;
            if (all.Count == 0)
            {
                ShowMessage("This folder has no files",
                    subfoldersCheck.IsChecked == true ? "" : "Tip: tick \"Include subfolders\" to also go through the folders inside it.",
                    "Choose another folder", OpenFolder);
            }
            else if (waitingAnyFilter > 0 && (CurrentType != TypeFilter.All || CurrentMonth != null))
            {
                ShowMessage("Nothing left for this filter",
                    Fmt.Count(waitingAnyFilter) + " other files in this folder are still waiting.",
                    "Show everything", () =>
                    {
                        suppressEvents = true;
                        typeCombo.SelectedIndex = 0;
                        suppressEvents = false;
                        store.Set("type", "0");
                        RebuildMonthCombo();
                        monthCombo.SelectedIndex = 0;
                    });
            }
            else
            {
                ShowMessage("All caught up 🎉",
                    "This session: kept " + Fmt.Count(sessionKept) + " · to delete " + Fmt.Count(sessionDeleted) +
                    " · to move " + Fmt.Count(sessionMoved) +
                    (queued != null ? "\nThe queued files are still untouched until you apply." : ""),
                    queued, queued != null ? new Action(OpenReview) : null);
            }
        }

        // =================================================================================
        // Move, review, apply
        // =================================================================================

        void OpenMovePicker()
        {
            if (busy || current == null || scanning) return;
            if (media.Source != null && (string)playButton.Content == "⏸") TogglePlay();
            docArea.Visibility = Visibility.Collapsed;   // the picker window must not be hidden behind it
            var picker = new MovePicker(Window, root, folders, store.RecentFolders, current.Folder);
            string target = picker.ShowDialog();
            FocusApp();
            if (target == null)
            {
                if (preview.IsOpen) docArea.Visibility = Visibility.Visible;
                return;
            }
            store.AddRecentFolder(target);
            Act('M', target);
        }

        void OpenReview()
        {
            if (busy || scanning) return;
            docArea.Visibility = Visibility.Collapsed;
            var review = new ReviewWindow(Window, store, root);
            review.ShowDialog();
            FocusApp();
            if (review.ApplyRequested)
            {
                ApplyQueue();
            }
            else if (review.Changed)
            {
                RebuildMonthCombo();
                RebuildDeck(current);
            }
            else
            {
                if (preview.IsOpen) docArea.Visibility = Visibility.Visible;
                UpdateButtons();
            }
        }

        static bool CanRecycle(string path)
        {
            try
            {
                string driveRoot = Path.GetPathRoot(path);
                if (string.IsNullOrEmpty(driveRoot) || driveRoot.StartsWith(@"\\")) return false;
                return new DriveInfo(driveRoot).DriveType == DriveType.Fixed;
            }
            catch (Exception)
            {
                return false;
            }
        }

        static string FreeName(string folder, string fileName)
        {
            string dest = Path.Combine(folder, fileName);
            if (!File.Exists(dest)) return dest;
            string stem = Path.GetFileNameWithoutExtension(fileName), ext = Path.GetExtension(fileName);
            for (int i = 2; ; i++)
            {
                dest = Path.Combine(folder, stem + " (" + i + ")" + ext);
                if (!File.Exists(dest)) return dest;
            }
        }

        /** Carries out the queue after one confirmation: moves first, then deletes to the Recycle Bin. */
        void ApplyQueue()
        {
            var items = store.Queue.ToList();
            if (items.Count == 0) return;
            var moves = items.Where(i => !i.IsDelete).ToList();
            var deletes = items.Where(i => i.IsDelete).ToList();
            bool permanentRisk = deletes.Any(i => !CanRecycle(i.Path));

            var msg = new StringBuilder();
            if (moves.Count > 0) msg.Append("Move " + Fmt.Count(moves.Count) + " file(s) into their new folders.\n");
            if (deletes.Count > 0)
                msg.Append("Send " + Fmt.Count(deletes.Count) + " file(s) to the Recycle Bin (frees about " +
                           Fmt.Size(deletes.Sum(i => i.Size)) + ").\n");
            msg.Append("\nYou can get deleted files back from the Recycle Bin.");
            if (permanentRisk)
                msg.Append("\n\nWarning: some files are on a USB stick, SD card or network drive. Those have no Recycle Bin — " +
                           "Windows will ask you before deleting them for good.");
            msg.Append("\n\nGo ahead?");
            if (MessageBox.Show(Window, msg.ToString(), "Apply changes", MessageBoxButton.YesNo, MessageBoxImage.Question,
                    MessageBoxResult.No) != MessageBoxResult.Yes)
            {
                UpdateButtons();
                if (preview.IsOpen) docArea.Visibility = Visibility.Visible;
                return;
            }

            // Let go of every file the app has open.
            ClearViewer();
            images.Clear();
            Window.Cursor = Cursors.Wait;

            int moved = 0, deleted = 0;
            long freed = 0;
            bool cancelled = false;
            var failed = new List<string>();
            var done = new HashSet<string>(StringComparer.OrdinalIgnoreCase);

            foreach (QueueItem m in moves)
            {
                try
                {
                    if (!File.Exists(m.Path)) throw new FileNotFoundException("The file is no longer there.");
                    Directory.CreateDirectory(m.Target);
                    string dest = FreeName(m.Target, Path.GetFileName(m.Path));
                    File.Move(m.Path, dest);
                    store.AddKept(dest);   // it has been sorted: don't show it again
                    moved++;
                    Log.Write("Moved " + m.Path + " -> " + dest);
                }
                catch (Exception ex)
                {
                    failed.Add(Path.GetFileName(m.Path) + " — " + ex.Message);
                }
                done.Add(m.Path);
                store.RemoveQueue(m.Path, false);
            }

            foreach (QueueItem d in deletes)
            {
                try
                {
                    if (!File.Exists(d.Path)) throw new FileNotFoundException("The file is no longer there.");
                    FileSystem.DeleteFile(d.Path,
                        CanRecycle(d.Path) ? UIOption.OnlyErrorDialogs : UIOption.AllDialogs,
                        RecycleOption.SendToRecycleBin);
                    deleted++;
                    freed += d.Size;
                    Log.Write("Recycled " + d.Path);
                }
                catch (OperationCanceledException)
                {
                    cancelled = true;   // the user said No in Windows' own dialog: stop, keep the rest queued
                    break;
                }
                catch (Exception ex)
                {
                    failed.Add(Path.GetFileName(d.Path) + " — " + ex.Message);
                }
                done.Add(d.Path);
                store.RemoveQueue(d.Path, false);
            }

            store.SaveQueue();
            all.RemoveAll(f => done.Contains(f.Path));
            undo.Clear();
            Window.Cursor = null;

            var result = new StringBuilder("Deleted " + Fmt.Count(deleted) + " · Moved " + Fmt.Count(moved) +
                                           " · Freed " + Fmt.Size(freed));
            if (cancelled) result.Append("\n\nStopped because you cancelled. The rest is still in the queue.");
            if (failed.Count > 0)
            {
                result.Append("\n\nThese could not be changed and were taken out of the queue:\n");
                result.Append(string.Join("\n", failed.Take(12)));
                if (failed.Count > 12) result.Append("\n…and " + (failed.Count - 12) + " more");
            }
            MessageBox.Show(Window, result.ToString(), "Done", MessageBoxButton.OK,
                failed.Count > 0 ? MessageBoxImage.Warning : MessageBoxImage.Information);

            // Re-read the folder so new folders and moved files are known.
            if (root != null) Scan(root);
        }

        // =================================================================================
        // ⋯ menu
        // =================================================================================

        void ShowMenu()
        {
            var menu = new ContextMenu();
            AddItem(menu, "Open folder…   (Ctrl+O)", OpenFolder);
            AddItem(menu, "Re-read folder   (F5)", () => { if (root != null) Scan(root); });
            AddItem(menu, "Show kept files again…", ResetKept);
            AddItem(menu, "Keyboard shortcuts   (F1)", ShowShortcuts);
            AddItem(menu, "Where SwipeSort saves its lists", () =>
                Process.Start(new ProcessStartInfo(Store.DataDir) { UseShellExecute = true }));
            AddItem(menu, "About / privacy", () => MessageBox.Show(Window,
                "SwipeSort for PC\n\nWorks fully offline. Nothing is sent anywhere.\n" +
                "Deleted files go to the Windows Recycle Bin.\n" +
                "Lists are saved in:\n" + Store.DataDir, "About SwipeSort"));
            menu.PlacementTarget = menuButton;
            menu.Placement = System.Windows.Controls.Primitives.PlacementMode.Bottom;
            menu.IsOpen = true;
        }

        static void AddItem(ContextMenu menu, string header, Action action)
        {
            var item = new MenuItem { Header = header };
            item.Click += (s, e) => action();
            menu.Items.Add(item);
        }

        void ShowShortcuts()
        {
            MessageBox.Show(Window, Shortcuts, "Keyboard shortcuts");
        }

        void ResetKept()
        {
            if (root == null) return;
            if (MessageBox.Show(Window,
                    "Every file you kept in this folder (and its subfolders) will be shown again.\nNo file is changed.",
                    "Show kept files again", MessageBoxButton.OKCancel) != MessageBoxResult.OK) return;
            int n = store.RemoveKeptUnder(root);
            undo.RemoveAll(u => u.Action == 'K');
            RebuildMonthCombo();
            RebuildDeck(current);
            MessageBox.Show(Window, Fmt.Count(n) + " file(s) will be shown again.", "SwipeSort");
        }
    }
}
