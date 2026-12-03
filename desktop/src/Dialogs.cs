using System;
using System.Collections.Generic;
using System.Diagnostics;
using System.IO;
using System.Linq;
using System.Windows;
using System.Windows.Controls;
using System.Windows.Input;

namespace SwipeSortDesktop
{
    /** A row in the folder list (plain object, so long lists stay fast). */
    class FolderChoice
    {
        public string Path;
        public string Label;
        public override string ToString() { return Label; }
    }

    /** "Move to folder": pick an existing subfolder, a recent one, a new one, or browse. */
    class MovePicker
    {
        readonly Window w;
        readonly TextBox searchBox, newNameBox;
        readonly ListBox folderList;
        readonly TextBlock errorText;
        readonly string root;
        readonly List<string> folders;
        readonly List<string> recent;
        readonly string currentFolder;

        public string Result;

        public MovePicker(Window owner, string root, List<string> folders, List<string> recent, string currentFolder)
        {
            this.root = root;
            this.folders = folders;
            this.recent = recent;
            this.currentFolder = currentFolder;

            w = (Window)Xaml.Load("MovePicker.xaml");
            w.Owner = owner;
            w.Icon = owner.Icon;
            searchBox = (TextBox)w.FindName("SearchBox");
            newNameBox = (TextBox)w.FindName("NewNameBox");
            folderList = (ListBox)w.FindName("FolderList");
            errorText = (TextBlock)w.FindName("ErrorText");

            searchBox.TextChanged += (s, e) => Fill();
            searchBox.PreviewKeyDown += OnSearchKey;
            folderList.MouseDoubleClick += (s, e) => PickSelected();
            folderList.PreviewKeyDown += (s, e) =>
            {
                if (e.Key == Key.Enter) { PickSelected(); e.Handled = true; }
            };
            ((Button)w.FindName("CreateButton")).Click += (s, e) => Create();
            newNameBox.PreviewKeyDown += (s, e) =>
            {
                if (e.Key == Key.Enter) { Create(); e.Handled = true; }
            };
            ((Button)w.FindName("BrowseButton")).Click += (s, e) => Browse();
            ((Button)w.FindName("CancelButton")).Click += (s, e) => w.Close();
            w.Loaded += (s, e) => searchBox.Focus();
            Fill();
        }

        public string ShowDialog()
        {
            w.ShowDialog();
            return Result;
        }

        bool IsCurrent(string path)
        {
            return string.Equals(path.TrimEnd('\\'), currentFolder.TrimEnd('\\'), StringComparison.OrdinalIgnoreCase);
        }

        void Fill()
        {
            string q = searchBox.Text.Trim();
            var items = new List<FolderChoice>();
            var seen = new HashSet<string>(StringComparer.OrdinalIgnoreCase);
            foreach (string r in recent)
            {
                if (IsCurrent(r) || !Matches(r, q)) continue;
                items.Add(new FolderChoice { Path = r, Label = "★  " + Fmt.Relative(r, root) });
                seen.Add(r);
            }
            if (!IsCurrent(root) && Matches(root, q) && !seen.Contains(root))
                items.Add(new FolderChoice { Path = root, Label = "(the opened folder itself)" });
            foreach (string f in folders)
            {
                if (seen.Contains(f) || IsCurrent(f) || !Matches(f, q)) continue;
                items.Add(new FolderChoice { Path = f, Label = Fmt.Relative(f, root) });
            }
            folderList.ItemsSource = items;
            if (items.Count > 0) folderList.SelectedIndex = 0;
        }

        bool Matches(string path, string q)
        {
            return q.Length == 0 || Fmt.Relative(path, root).IndexOf(q, StringComparison.OrdinalIgnoreCase) >= 0;
        }

        void OnSearchKey(object sender, KeyEventArgs e)
        {
            int n = folderList.Items.Count;
            if (e.Key == Key.Down && n > 0)
            {
                folderList.SelectedIndex = Math.Min(n - 1, folderList.SelectedIndex + 1);
                folderList.ScrollIntoView(folderList.SelectedItem);
                e.Handled = true;
            }
            else if (e.Key == Key.Up && n > 0)
            {
                folderList.SelectedIndex = Math.Max(0, folderList.SelectedIndex - 1);
                folderList.ScrollIntoView(folderList.SelectedItem);
                e.Handled = true;
            }
            else if (e.Key == Key.Enter)
            {
                PickSelected();
                e.Handled = true;
            }
        }

        void PickSelected()
        {
            var choice = folderList.SelectedItem as FolderChoice;
            if (choice == null) return;
            Result = choice.Path;
            w.Close();
        }

        void Create()
        {
            string error = FolderNames.Validate(newNameBox.Text);
            if (error != null)
            {
                errorText.Text = error;
                return;
            }
            string target = Path.Combine(root, newNameBox.Text.Trim());
            if (IsCurrent(target))
            {
                errorText.Text = "This file is already in that folder.";
                return;
            }
            // The folder is only created when you Apply (an existing one with that name is reused).
            Result = target;
            w.Close();
        }

        void Browse()
        {
            string path = FolderPicker.Pick(w, "Choose a folder to move the file to", root);
            if (path == null) return;
            if (IsCurrent(path))
            {
                errorText.Text = "This file is already in that folder.";
                return;
            }
            Result = path;
            w.Close();
        }
    }

    class QueueRow
    {
        public QueueItem Item;
        public string Label;
        public override string ToString() { return Label; }
    }

    /** Review: everything queued, take things out, then Apply. */
    class ReviewWindow
    {
        readonly Window w;
        readonly Store store;
        readonly string root;
        readonly ListBox deleteList, moveList;
        readonly TabControl tabs;
        readonly TabItem deleteTab, moveTab;
        readonly TextBlock summaryText;
        readonly Button applyButton;

        public bool ApplyRequested;
        public bool Changed;

        public ReviewWindow(Window owner, Store store, string root)
        {
            this.store = store;
            this.root = root;
            w = (Window)Xaml.Load("ReviewWindow.xaml");
            w.Owner = owner;
            w.Icon = owner.Icon;
            deleteList = (ListBox)w.FindName("DeleteList");
            moveList = (ListBox)w.FindName("MoveList");
            tabs = (TabControl)w.FindName("Tabs");
            deleteTab = (TabItem)w.FindName("DeleteTab");
            moveTab = (TabItem)w.FindName("MoveTab");
            summaryText = (TextBlock)w.FindName("SummaryText");
            applyButton = (Button)w.FindName("ApplyButton");

            ((Button)w.FindName("RemoveButton")).Click += (s, e) => RemoveSelected();
            ((Button)w.FindName("CloseButton")).Click += (s, e) => w.Close();
            applyButton.Click += (s, e) =>
            {
                ApplyRequested = true;
                w.Close();
            };
            w.PreviewKeyDown += (s, e) =>
            {
                if (e.Key == Key.Delete || e.Key == Key.Back) { RemoveSelected(); e.Handled = true; }
            };
            deleteList.MouseDoubleClick += (s, e) => OpenSelected(deleteList);
            moveList.MouseDoubleClick += (s, e) => OpenSelected(moveList);
            Fill();
            if (deleteList.Items.Count == 0 && moveList.Items.Count > 0) tabs.SelectedItem = moveTab;
        }

        public void ShowDialog()
        {
            w.ShowDialog();
        }

        void Fill()
        {
            var deletes = store.Queue.Where(q => q.IsDelete).ToList();
            var moves = store.Queue.Where(q => !q.IsDelete).OrderBy(q => q.Target, StringComparer.OrdinalIgnoreCase).ToList();
            deleteList.ItemsSource = deletes.Select(q => new QueueRow
            {
                Item = q,
                Label = Path.GetFileName(q.Path) + "      " + Fmt.Size(q.Size) + "      " + Fmt.Relative(Path.GetDirectoryName(q.Path), root),
            }).ToList();
            moveList.ItemsSource = moves.Select(q => new QueueRow
            {
                Item = q,
                Label = Path.GetFileName(q.Path) + "      →  " + Fmt.Relative(q.Target, root),
            }).ToList();

            long bytes = deletes.Sum(q => q.Size);
            deleteTab.Header = "Delete (" + Fmt.Count(deletes.Count) + ")";
            moveTab.Header = "Move (" + Fmt.Count(moves.Count) + ")";
            summaryText.Text = deletes.Count + moves.Count == 0
                ? "Nothing is queued."
                : Fmt.Count(deletes.Count) + " to delete (frees about " + Fmt.Size(bytes) + ") · " +
                  Fmt.Count(moves.Count) + " to move";
            applyButton.IsEnabled = deletes.Count + moves.Count > 0;
        }

        void RemoveSelected()
        {
            ListBox list = tabs.SelectedItem == moveTab ? moveList : deleteList;
            var rows = list.SelectedItems.Cast<QueueRow>().ToList();
            if (rows.Count == 0) return;
            foreach (QueueRow r in rows) store.RemoveQueue(r.Item.Path, false);
            store.SaveQueue();
            Changed = true;
            Fill();
        }

        static void OpenSelected(ListBox list)
        {
            var row = list.SelectedItem as QueueRow;
            if (row == null) return;
            try
            {
                Process.Start(new ProcessStartInfo(row.Item.Path) { UseShellExecute = true });
            }
            catch (Exception ex)
            {
                MessageBox.Show("Could not open the file: " + ex.Message, "SwipeSort");
            }
        }
    }
}
