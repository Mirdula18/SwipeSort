using System;
using System.Collections.Generic;
using System.Globalization;
using System.IO;
using System.IO.Compression;
using System.Linq;
using System.Text;
using System.Text.RegularExpressions;
using System.Windows.Media.Imaging;
using System.Xml.Linq;

namespace SwipeSortDesktop
{
    /** A quick, readable view of a document (built off the screen's thread). */
    class DocModel
    {
        /** Paragraphs / slide texts, shown as a formatted document. */
        public readonly List<DocBlock> Blocks = new List<DocBlock>();
        /** First page / slide picture saved inside the file, if any. */
        public BitmapSource Picture;
        /** When set, shown as plain text in a fixed-width font instead (spreadsheets, zip lists). */
        public string PlainText;
    }

    class DocBlock
    {
        public string Text;
        /** 0 normal, 1 heading, 2 slide / document title */
        public int Style;
    }

    /**
     * Word, Excel and PowerPoint files (.docx .xlsx .pptx) are zip packages of XML. Reading the text
     * straight out of them takes milliseconds - much faster than starting Office's own previewer,
     * which doesn't work inside other apps anyway. Zip files get a list of what's inside.
     */
    static class OfficeReader
    {
        const int MaxBlocks = 1500;
        const int MaxRows = 200;
        const int MaxCols = 20;
        const long MaxXmlBytes = 40L * 1024 * 1024;

        static readonly HashSet<string> Word = new HashSet<string>(StringComparer.OrdinalIgnoreCase) { ".docx", ".docm", ".dotx", ".dotm" };
        static readonly HashSet<string> Excel = new HashSet<string>(StringComparer.OrdinalIgnoreCase) { ".xlsx", ".xlsm", ".xltx", ".xltm" };
        static readonly HashSet<string> PowerPoint = new HashSet<string>(StringComparer.OrdinalIgnoreCase) { ".pptx", ".pptm", ".ppsx", ".ppsm", ".potx" };

        static readonly XNamespace W = "http://schemas.openxmlformats.org/wordprocessingml/2006/main";
        static readonly XNamespace A = "http://schemas.openxmlformats.org/drawingml/2006/main";
        static readonly XNamespace S = "http://schemas.openxmlformats.org/spreadsheetml/2006/main";
        static readonly XNamespace R = "http://schemas.openxmlformats.org/officeDocument/2006/relationships";
        static readonly XNamespace PR = "http://schemas.openxmlformats.org/package/2006/relationships";

        public static bool CanRead(string ext)
        {
            return Word.Contains(ext) || Excel.Contains(ext) || PowerPoint.Contains(ext) ||
                   string.Equals(ext, ".zip", StringComparison.OrdinalIgnoreCase);
        }

        public static DocModel Read(string path)
        {
            string ext = Path.GetExtension(path);
            using (var fs = new FileStream(path, FileMode.Open, FileAccess.Read, FileShare.ReadWrite | FileShare.Delete))
            using (var zip = new ZipArchive(fs, ZipArchiveMode.Read))
            {
                if (Word.Contains(ext)) return ReadWord(zip);
                if (Excel.Contains(ext)) return ReadExcel(zip);
                if (PowerPoint.Contains(ext)) return ReadPowerPoint(zip);
                return ReadZip(zip);
            }
        }

        static XDocument LoadXml(ZipArchive zip, string name)
        {
            ZipArchiveEntry e = zip.GetEntry(name);
            if (e == null || e.Length > MaxXmlBytes) return null;
            using (Stream s = e.Open()) return XDocument.Load(s);
        }

        static BitmapSource Thumbnail(ZipArchive zip)
        {
            foreach (string name in new[] { "docProps/thumbnail.jpeg", "docProps/thumbnail.jpg", "docProps/thumbnail.png" })
            {
                ZipArchiveEntry e = zip.GetEntry(name);
                if (e == null) continue;
                try
                {
                    var ms = new MemoryStream();
                    using (Stream s = e.Open()) s.CopyTo(ms);
                    ms.Position = 0;
                    var img = new BitmapImage();
                    img.BeginInit();
                    img.CacheOption = BitmapCacheOption.OnLoad;
                    img.StreamSource = ms;
                    img.EndInit();
                    img.Freeze();
                    return img;
                }
                catch (Exception)
                {
                }
            }
            return null;
        }

        // ---- Word ---------------------------------------------------------------------------

        static DocModel ReadWord(ZipArchive zip)
        {
            var m = new DocModel { Picture = Thumbnail(zip) };
            XDocument x = LoadXml(zip, "word/document.xml");
            XElement body = x == null || x.Root == null ? null : x.Root.Element(W + "body");
            if (body == null) throw new InvalidDataException("No text found in this document.");
            foreach (XElement el in body.Elements())
            {
                if (el.Name == W + "p")
                {
                    string text = ParagraphText(el);
                    if (text.Trim().Length == 0) continue;
                    m.Blocks.Add(new DocBlock { Text = text, Style = ParagraphStyle(el) });
                }
                else if (el.Name == W + "tbl")
                {
                    foreach (XElement row in el.Descendants(W + "tr"))
                    {
                        var cells = row.Elements(W + "tc")
                            .Select(tc => string.Join(" ", tc.Descendants(W + "p").Select(ParagraphText)).Trim());
                        string line = string.Join("   |   ", cells);
                        if (line.Trim('|', ' ').Length > 0) m.Blocks.Add(new DocBlock { Text = line });
                    }
                }
                if (m.Blocks.Count >= MaxBlocks) break;
            }
            if (m.Blocks.Count == 0) m.Blocks.Add(new DocBlock { Text = "(This document has no text — it may contain only pictures.)" });
            return m;
        }

        static string ParagraphText(XElement p)
        {
            var sb = new StringBuilder();
            foreach (XElement n in p.Descendants())
            {
                if (n.Name == W + "t") sb.Append(n.Value);
                else if (n.Name == W + "tab") sb.Append('\t');
                else if (n.Name == W + "br" || n.Name == W + "cr") sb.Append('\n');
            }
            return sb.ToString();
        }

        static int ParagraphStyle(XElement p)
        {
            XElement pPr = p.Element(W + "pPr");
            XElement style = pPr == null ? null : pPr.Element(W + "pStyle");
            XAttribute val = style == null ? null : style.Attribute(W + "val");
            if (val == null) return 0;
            string v = val.Value;
            if (v.StartsWith("Title", StringComparison.OrdinalIgnoreCase)) return 2;
            if (v.StartsWith("Heading", StringComparison.OrdinalIgnoreCase) || v.StartsWith("Subtitle", StringComparison.OrdinalIgnoreCase)) return 1;
            return 0;
        }

        // ---- PowerPoint ---------------------------------------------------------------------

        static DocModel ReadPowerPoint(ZipArchive zip)
        {
            var m = new DocModel { Picture = Thumbnail(zip) };
            var slides = zip.Entries
                .Select(e => new { Entry = e, Match = Regex.Match(e.FullName, @"^ppt/slides/slide(\d+)\.xml$") })
                .Where(s => s.Match.Success)
                .OrderBy(s => int.Parse(s.Match.Groups[1].Value, CultureInfo.InvariantCulture))
                .ToList();
            foreach (var s in slides)
            {
                m.Blocks.Add(new DocBlock { Text = "Slide " + s.Match.Groups[1].Value, Style = 2 });
                XDocument x;
                using (Stream st = s.Entry.Open()) x = XDocument.Load(st);
                bool first = true;
                foreach (XElement p in x.Descendants(A + "p"))
                {
                    string text = string.Concat(p.Descendants(A + "t").Select(t => t.Value));
                    if (text.Trim().Length == 0) continue;
                    m.Blocks.Add(new DocBlock { Text = text, Style = first ? 1 : 0 });
                    first = false;
                }
                if (first) m.Blocks.Add(new DocBlock { Text = "(no text on this slide)" });
                if (m.Blocks.Count >= MaxBlocks) break;
            }
            if (slides.Count == 0) throw new InvalidDataException("No slides found.");
            return m;
        }

        // ---- Excel --------------------------------------------------------------------------

        static DocModel ReadExcel(ZipArchive zip)
        {
            var shared = new List<string>();
            XDocument sst = LoadXml(zip, "xl/sharedStrings.xml");
            if (sst != null && sst.Root != null)
                foreach (XElement si in sst.Root.Elements(S + "si"))
                    shared.Add(string.Concat(si.Descendants(S + "t").Select(t => t.Value)));

            // Sheet names, in order, and the file of the first sheet.
            var names = new List<string>();
            string firstSheet = null;
            XDocument wb = LoadXml(zip, "xl/workbook.xml");
            XDocument rels = LoadXml(zip, "xl/_rels/workbook.xml.rels");
            if (wb != null && wb.Root != null)
            {
                foreach (XElement sh in wb.Root.Descendants(S + "sheet"))
                {
                    XAttribute n = sh.Attribute("name");
                    names.Add(n == null ? "Sheet" : n.Value);
                    if (firstSheet == null && rels != null && rels.Root != null)
                    {
                        XAttribute id = sh.Attribute(R + "id");
                        XElement rel = id == null ? null : rels.Root.Elements(PR + "Relationship")
                            .FirstOrDefault(r => (string)r.Attribute("Id") == id.Value);
                        if (rel != null)
                        {
                            string target = ((string)rel.Attribute("Target") ?? "").TrimStart('/');
                            firstSheet = target.StartsWith("xl/") ? target : "xl/" + target;
                        }
                    }
                }
            }
            if (firstSheet == null || zip.GetEntry(firstSheet) == null)
            {
                ZipArchiveEntry any = zip.Entries.FirstOrDefault(e => e.FullName.StartsWith("xl/worksheets/sheet") && e.FullName.EndsWith(".xml"));
                if (any == null) throw new InvalidDataException("No sheets found.");
                firstSheet = any.FullName;
            }

            XDocument sheet = LoadXml(zip, firstSheet);
            var rows = new List<string[]>();
            int usedCols = 0;
            bool moreRows = false;
            if (sheet != null && sheet.Root != null)
            {
                foreach (XElement row in sheet.Root.Descendants(S + "row"))
                {
                    if (rows.Count >= MaxRows) { moreRows = true; break; }
                    var cells = new string[MaxCols];
                    int next = 0;
                    foreach (XElement c in row.Elements(S + "c"))
                    {
                        int col = ColumnIndex((string)c.Attribute("r"), next);
                        next = col + 1;
                        if (col >= MaxCols) continue;
                        string value = CellText(c, shared);
                        cells[col] = value;
                        if (!string.IsNullOrEmpty(value)) usedCols = Math.Max(usedCols, col + 1);
                    }
                    rows.Add(cells);
                }
            }

            // Fixed-width table: columns padded to their content (max 24 characters).
            var widths = new int[usedCols];
            foreach (string[] r in rows)
                for (int i = 0; i < usedCols; i++)
                    widths[i] = Math.Min(24, Math.Max(widths[i], (r[i] ?? "").Length));
            var sb = new StringBuilder();
            sb.Append("Sheet: ").Append(names.Count > 0 ? names[0] : "1");
            if (names.Count > 1) sb.Append("   (1 of ").Append(names.Count).Append(" sheets: ").Append(string.Join(", ", names)).Append(")");
            sb.Append("\n\n");
            foreach (string[] r in rows)
            {
                var line = new StringBuilder();
                for (int i = 0; i < usedCols; i++)
                {
                    string v = (r[i] ?? "").Replace('\n', ' ');
                    if (v.Length > 24) v = v.Substring(0, 23) + "…";
                    line.Append(v.PadRight(widths[i] + 3));
                }
                sb.Append(line.ToString().TrimEnd()).Append('\n');
            }
            if (rows.Count == 0) sb.Append("(The first sheet is empty.)");
            if (moreRows) sb.Append("\n… more rows — press Enter to open the whole file in Excel.");
            return new DocModel { PlainText = sb.ToString() };
        }

        static int ColumnIndex(string reference, int fallback)
        {
            if (string.IsNullOrEmpty(reference)) return fallback;
            int col = 0, i = 0;
            while (i < reference.Length && char.IsLetter(reference[i]))
            {
                col = col * 26 + (char.ToUpperInvariant(reference[i]) - 'A' + 1);
                i++;
            }
            return i == 0 ? fallback : col - 1;
        }

        static string CellText(XElement c, List<string> shared)
        {
            string type = (string)c.Attribute("t");
            if (type == "inlineStr") return string.Concat(c.Descendants(S + "t").Select(t => t.Value));
            XElement v = c.Element(S + "v");
            if (v == null) return "";
            string raw = v.Value;
            if (type == "s")
            {
                int idx;
                return int.TryParse(raw, out idx) && idx >= 0 && idx < shared.Count ? shared[idx] : "";
            }
            if (type == "b") return raw == "1" ? "TRUE" : "FALSE";
            double d;
            if (type == null && double.TryParse(raw, NumberStyles.Float, CultureInfo.InvariantCulture, out d))
                return d.ToString("0.##########", CultureInfo.CurrentCulture);
            return raw;
        }

        // ---- Zip ----------------------------------------------------------------------------

        static DocModel ReadZip(ZipArchive zip)
        {
            var files = zip.Entries.Where(e => e.Name.Length > 0).ToList();
            var sb = new StringBuilder();
            sb.Append(files.Count).Append(" files inside, ").Append(Fmt.Size(files.Sum(e => e.Length))).Append(" unpacked\n\n");
            foreach (ZipArchiveEntry e in files.Take(500))
                sb.Append(Fmt.Size(e.Length).PadLeft(9)).Append("   ").Append(e.FullName).Append('\n');
            if (files.Count > 500) sb.Append("… and ").Append(files.Count - 500).Append(" more\n");
            return new DocModel { PlainText = sb.ToString() };
        }
    }
}
