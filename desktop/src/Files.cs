using System;
using System.Collections.Generic;
using System.Globalization;
using System.IO;
using System.Linq;
using System.Text;

namespace SwipeSortDesktop
{
    enum Kind { Image, Video, Audio, Text, Document, Other }

    /** One file in the opened folder. */
    class FileEntry
    {
        public string Path;
        public string Name;
        public string Ext;
        public string Folder;
        public Kind Kind;
        public long Size;
        public DateTime Modified;

        public static FileEntry From(FileInfo fi)
        {
            string ext = fi.Extension.ToLowerInvariant();
            return new FileEntry
            {
                Path = fi.FullName,
                Name = fi.Name,
                Ext = ext,
                Folder = fi.DirectoryName,
                Kind = FileTypes.Classify(ext),
                Size = fi.Length,
                Modified = fi.LastWriteTime,
            };
        }

        public string MonthKey
        {
            get { return Modified.ToString("yyyy-MM", CultureInfo.InvariantCulture); }
        }
    }

    static class FileTypes
    {
        static readonly HashSet<string> Images = Set(".jpg .jpeg .jfif .png .gif .bmp .tif .tiff .ico .webp .heic .heif .avif .dng .jxr");
        static readonly HashSet<string> Videos = Set(".mp4 .m4v .mov .wmv .avi .mkv .webm .3gp .3g2 .mpg .mpeg .mts .m2ts .ts .flv");
        static readonly HashSet<string> Audio = Set(".mp3 .wav .wma .m4a .aac .flac .ogg .opus .amr .mid .midi");
        static readonly HashSet<string> Texts = Set(".txt .md .log .csv .tsv .json .xml .yml .yaml .ini .cfg .conf .html .htm .css .js .py .java .kt .kts .cs .c .cpp .h .hpp .bat .cmd .ps1 .sh .sql .srt .vtt .properties .gradle .toml .ipynb .r .rb .go .rs .swift .php .vue .tsx .jsx .scss .env .gitignore");
        static readonly HashSet<string> Docs = Set(".pdf .doc .docx .docm .dot .dotx .xls .xlsx .xlsm .ppt .pptx .pptm .pps .ppsx .rtf .odt .ods .odp .epub .xps .oxps .vsdx .msg .eml");

        static HashSet<string> Set(string list)
        {
            return new HashSet<string>(list.Split(' '), StringComparer.OrdinalIgnoreCase);
        }

        public static Kind Classify(string ext)
        {
            if (Images.Contains(ext)) return Kind.Image;
            if (Videos.Contains(ext)) return Kind.Video;
            if (Audio.Contains(ext)) return Kind.Audio;
            if (Texts.Contains(ext)) return Kind.Text;
            if (Docs.Contains(ext)) return Kind.Document;
            return Kind.Other;
        }

        public static string Label(Kind k)
        {
            switch (k)
            {
                case Kind.Image: return "Photo";
                case Kind.Video: return "Video";
                case Kind.Audio: return "Audio";
                case Kind.Text: return "Text";
                case Kind.Document: return "Document";
                default: return "File";
            }
        }
    }

    class ScanResult
    {
        public readonly List<FileEntry> Files = new List<FileEntry>();
        public readonly List<string> Folders = new List<string>();
    }

    static class Scanner
    {
        const int MaxFolders = 5000;
        const FileAttributes Skip = FileAttributes.Hidden | FileAttributes.System;

        /**
         * Files of [root] (and of all subfolders when [recursive]). The list of subfolders is
         * always collected, for the "Move to folder" picker. Folders that can't be read are skipped.
         */
        public static ScanResult Scan(string root, bool recursive)
        {
            var result = new ScanResult();
            var stack = new Stack<string>();
            stack.Push(root);
            while (stack.Count > 0)
            {
                string dir = stack.Pop();
                bool isRoot = string.Equals(dir, root, StringComparison.OrdinalIgnoreCase);
                if (!isRoot) result.Folders.Add(dir);

                if (isRoot || recursive)
                {
                    try
                    {
                        foreach (FileInfo fi in new DirectoryInfo(dir).EnumerateFiles())
                        {
                            if ((fi.Attributes & Skip) != 0) continue;
                            result.Files.Add(FileEntry.From(fi));
                        }
                    }
                    catch (Exception ex)
                    {
                        Log.Write("Could not read files of " + dir + ": " + ex.Message);
                    }
                }

                if (result.Folders.Count >= MaxFolders) continue;
                try
                {
                    foreach (DirectoryInfo di in new DirectoryInfo(dir).EnumerateDirectories())
                    {
                        if ((di.Attributes & (Skip | FileAttributes.ReparsePoint)) != 0) continue;
                        stack.Push(di.FullName);
                    }
                }
                catch (Exception)
                {
                }
            }
            result.Folders.Sort(StringComparer.OrdinalIgnoreCase);
            return result;
        }
    }

    /** A queued Delete or Move. Nothing happens to the file until Apply in the Review window. */
    class QueueItem
    {
        public string Path;
        public bool IsDelete;
        /** Destination folder for a move. */
        public string Target;
        public long Size;
    }

    /**
     * Everything the app remembers, in %LOCALAPPDATA%\SwipeSortDesktop:
     *   kept.txt     files you kept (never shown again)
     *   queue.txt    queued deletes and moves
     *   settings.txt last folder, filters, recent move folders
     */
    class Store
    {
        public static string DataDir
        {
            get
            {
                // SWIPESORT_DATA (testing only) points the app at a separate data folder.
                string dir = Environment.GetEnvironmentVariable("SWIPESORT_DATA");
                if (string.IsNullOrEmpty(dir))
                    dir = System.IO.Path.Combine(
                        Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData), "SwipeSortDesktop");
                Directory.CreateDirectory(dir);
                return dir;
            }
        }

        static readonly Encoding Utf8 = new UTF8Encoding(false);

        readonly string keptFile;
        readonly string queueFile;
        readonly string settingsFile;
        readonly HashSet<string> kept = new HashSet<string>(StringComparer.OrdinalIgnoreCase);
        readonly HashSet<string> queued = new HashSet<string>(StringComparer.OrdinalIgnoreCase);
        readonly Dictionary<string, string> settings = new Dictionary<string, string>();

        public readonly List<QueueItem> Queue = new List<QueueItem>();
        public readonly List<string> RecentFolders = new List<string>();

        public Store()
        {
            string dir = DataDir;
            keptFile = System.IO.Path.Combine(dir, "kept.txt");
            queueFile = System.IO.Path.Combine(dir, "queue.txt");
            settingsFile = System.IO.Path.Combine(dir, "settings.txt");
            Load();
        }

        void Load()
        {
            try
            {
                if (File.Exists(keptFile))
                    foreach (string line in File.ReadAllLines(keptFile, Utf8))
                        if (line.Length > 0) kept.Add(line);

                if (File.Exists(queueFile))
                    foreach (string line in File.ReadAllLines(queueFile, Utf8))
                    {
                        string[] p = line.Split('\t');
                        if (p.Length < 4 || queued.Contains(p[1])) continue;
                        long size;
                        long.TryParse(p[3], out size);
                        Queue.Add(new QueueItem { IsDelete = p[0] == "D", Path = p[1], Target = p[2].Length > 0 ? p[2] : null, Size = size });
                        queued.Add(p[1]);
                    }

                if (File.Exists(settingsFile))
                    foreach (string line in File.ReadAllLines(settingsFile, Utf8))
                    {
                        int i = line.IndexOf('=');
                        if (i > 0) settings[line.Substring(0, i)] = line.Substring(i + 1);
                    }
                string recent = Get("recent", "");
                foreach (string r in recent.Split('|'))
                    if (r.Length > 0) RecentFolders.Add(r);
            }
            catch (Exception ex)
            {
                Log.Write("Could not load saved data: " + ex.Message);
            }
        }

        // ---- Kept -------------------------------------------------------------------------

        public bool IsKept(string path) { return kept.Contains(path); }

        public void AddKept(string path)
        {
            if (kept.Add(path)) File.AppendAllText(keptFile, path + "\r\n", Utf8);
        }

        public void RemoveKept(string path)
        {
            if (kept.Remove(path)) SaveKept();
        }

        /** "Reset kept files": everything kept inside [folder] will be shown again. */
        public int RemoveKeptUnder(string folder)
        {
            string prefix = folder.TrimEnd('\\') + "\\";
            int n = kept.RemoveWhere(p => p.StartsWith(prefix, StringComparison.OrdinalIgnoreCase));
            if (n > 0) SaveKept();
            return n;
        }

        void SaveKept()
        {
            File.WriteAllLines(keptFile, kept, Utf8);
        }

        // ---- Queue ------------------------------------------------------------------------

        public bool IsQueued(string path) { return queued.Contains(path); }

        public void AddQueue(QueueItem item)
        {
            RemoveQueue(item.Path, false);
            Queue.Add(item);
            queued.Add(item.Path);
            SaveQueue();
        }

        public void RemoveQueue(string path, bool save = true)
        {
            if (!queued.Remove(path)) return;
            Queue.RemoveAll(q => string.Equals(q.Path, path, StringComparison.OrdinalIgnoreCase));
            if (save) SaveQueue();
        }

        public void SaveQueue()
        {
            File.WriteAllLines(queueFile, Queue.Select(q =>
                (q.IsDelete ? "D" : "M") + "\t" + q.Path + "\t" + (q.Target ?? "") + "\t" +
                q.Size.ToString(CultureInfo.InvariantCulture)), Utf8);
        }

        // ---- Settings ---------------------------------------------------------------------

        public string Get(string key, string fallback)
        {
            string v;
            return settings.TryGetValue(key, out v) ? v : fallback;
        }

        public int GetInt(string key, int fallback)
        {
            int v;
            return int.TryParse(Get(key, ""), out v) ? v : fallback;
        }

        public void Set(string key, string value)
        {
            settings[key] = value ?? "";
            try
            {
                File.WriteAllLines(settingsFile, settings.Select(kv => kv.Key + "=" + kv.Value), Utf8);
            }
            catch (Exception ex)
            {
                Log.Write("Could not save settings: " + ex.Message);
            }
        }

        public void AddRecentFolder(string folder)
        {
            RecentFolders.RemoveAll(f => string.Equals(f, folder, StringComparison.OrdinalIgnoreCase));
            RecentFolders.Insert(0, folder);
            while (RecentFolders.Count > 6) RecentFolders.RemoveAt(RecentFolders.Count - 1);
            Set("recent", string.Join("|", RecentFolders));
        }
    }

    static class Fmt
    {
        public static string Size(long bytes)
        {
            string[] units = { "B", "KB", "MB", "GB", "TB" };
            double v = bytes;
            int u = 0;
            while (v >= 1024 && u < units.Length - 1)
            {
                v /= 1024;
                u++;
            }
            return (u == 0 ? v.ToString("0") : v.ToString(v < 10 ? "0.0" : "0")) + " " + units[u];
        }

        public static string Count(int n)
        {
            return n.ToString("N0");
        }

        public static string Time(TimeSpan t)
        {
            return t.TotalHours >= 1 ? t.ToString(@"h\:mm\:ss") : t.ToString(@"m\:ss");
        }

        /** Path shown relative to [root] when it is inside it. */
        public static string Relative(string path, string root)
        {
            if (root == null) return path;
            string prefix = root.TrimEnd('\\') + "\\";
            if (string.Equals(path, root.TrimEnd('\\'), StringComparison.OrdinalIgnoreCase)) return "(this folder)";
            return path.StartsWith(prefix, StringComparison.OrdinalIgnoreCase) ? path.Substring(prefix.Length) : path;
        }
    }

    /** Folder-name rules (same as the phone app). */
    static class FolderNames
    {
        public static string Validate(string raw)
        {
            string name = (raw ?? "").Trim();
            if (name.Length == 0) return "Type a name.";
            if (name.Length > 40) return "Use 40 characters or fewer.";
            if (name.StartsWith(".")) return "The name can't start with a dot.";
            if (name.EndsWith(".")) return "The name can't end with a dot.";
            foreach (char c in name)
                if ("/\\:*?\"<>|".IndexOf(c) >= 0 || char.IsControl(c))
                    return "These characters can't be used: / \\ : * ? \" < > |";
            return null;
        }
    }
}
