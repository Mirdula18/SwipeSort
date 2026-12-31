"""Tests for the parts of SwipeSort for Linux that touch files. Run from linux/:

    python3 -m unittest discover -s tests
"""

import os
import sys
import tempfile
import time
import unittest
import zipfile

sys.path.insert(0, os.path.join(os.path.dirname(__file__), ".."))

from swipesort import applier, docs
from swipesort.dialogs import validate_folder_name
from swipesort.files import Kind, classify, matches_type, ordered, scan
from swipesort.store import QueueItem, Store


def touch(path, data=b"x", mtime=None):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "wb") as f:
        f.write(data)
    if mtime is not None:
        os.utime(path, (mtime, mtime))
    return path


class FakeOps:
    """Records what Apply asked for; [no_trash] paths behave like a USB stick without a Trash."""

    def __init__(self, no_trash=(), fail_trash=()):
        self.no_trash, self.fail_trash = set(no_trash), set(fail_trash)
        self.trashed, self.deleted = [], []

    def move(self, src, dest):
        os.rename(src, dest)

    def trash(self, path):
        if path in self.no_trash:
            raise applier.TrashUnsupported("no trash here")
        if path in self.fail_trash:
            raise OSError("permission denied")
        self.trashed.append(path)
        os.remove(path)

    def delete_for_good(self, path):
        self.deleted.append(path)
        os.remove(path)


class Base(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory()
        self.dir = self.tmp.name
        self.data = os.path.join(self.dir, "data")
        self.root = os.path.join(self.dir, "photos")
        os.makedirs(self.root)

    def tearDown(self):
        self.tmp.cleanup()

    def store(self):
        return Store(self.data)


class FilesTest(Base):
    def test_classify(self):
        self.assertIs(classify(".JPG"), Kind.IMAGE)
        self.assertIs(classify(".mov"), Kind.VIDEO)
        self.assertIs(classify(".ts"), Kind.VIDEO)
        self.assertIs(classify(".flac"), Kind.AUDIO)
        self.assertIs(classify(".py"), Kind.TEXT)
        self.assertIs(classify(".docx"), Kind.DOCUMENT)
        self.assertIs(classify(".xyz"), Kind.OTHER)

    def test_scan_skips_hidden_and_symlinks_and_respects_recursive(self):
        a = touch(os.path.join(self.root, "a.jpg"))
        touch(os.path.join(self.root, ".hidden.jpg"))
        b = touch(os.path.join(self.root, "sub", "b.jpg"))
        touch(os.path.join(self.root, ".git", "c.txt"))
        os.symlink(a, os.path.join(self.root, "link.jpg"))

        flat = scan(self.root, recursive=False)
        self.assertEqual([f.path for f in flat.files], [a])
        self.assertEqual(flat.folders, [os.path.join(self.root, "sub")])

        deep = scan(self.root, recursive=True)
        self.assertEqual(sorted(f.path for f in deep.files), sorted([a, b]))

    def test_order_and_type(self):
        old = touch(os.path.join(self.root, "old.jpg"), b"1", mtime=1_000_000)
        new = touch(os.path.join(self.root, "new.mp4"), b"123", mtime=2_000_000)
        files = scan(self.root, False).files
        self.assertEqual([f.path for f in ordered(files, 0, 1)], [new, old])
        self.assertEqual([f.path for f in ordered(files, 1, 1)], [old, new])
        self.assertEqual([f.path for f in ordered(files, 2, 1)], [new, old])
        self.assertEqual(ordered(files, 4, 7), ordered(files, 4, 7))  # random order is repeatable
        self.assertEqual([f.path for f in files if matches_type(f, 1)], [old])
        self.assertEqual([f.path for f in files if matches_type(f, 2)], [new])


class StoreTest(Base):
    def test_kept_and_queue_survive_restart(self):
        s = self.store()
        s.add_kept("/a/kept.jpg")
        s.add_kept("/a/line\nbreak.jpg")  # Linux file names may contain new lines
        s.add_queue(QueueItem("/a/del.jpg", True, 10))
        s.add_queue(QueueItem("/a/mv.jpg", False, 5, "/a/Album"))
        s.add_queue(QueueItem("/a/del.jpg", False, 10, "/b"))  # re-queuing replaces the old entry

        s2 = self.store()
        self.assertTrue(s2.is_kept("/a/kept.jpg"))
        self.assertTrue(s2.is_kept("/a/line\nbreak.jpg"))
        self.assertEqual([(q.path, q.is_delete, q.target) for q in s2.queue],
                         [("/a/mv.jpg", False, "/a/Album"), ("/a/del.jpg", False, "/b")])

    def test_odd_file_names_are_saved(self):
        s = self.store()
        odd = "/a/" + b"caf\xe9.jpg".decode("utf-8", "surrogateescape")  # not valid UTF-8 on disk
        s.add_kept(odd)
        s.add_queue(QueueItem(odd, True, 1))
        s2 = self.store()
        self.assertTrue(s2.is_kept(odd))
        self.assertTrue(s2.is_queued(odd))

    def test_cut_off_kept_line_is_ignored(self):
        s = self.store()
        s.add_kept("/a/ok.jpg")
        with open(s.kept_file, "a") as f:
            f.write('"/a/cut-off')
        self.assertEqual(self.store().kept, {"/a/ok.jpg"})

    def test_reset_kept_under_folder_only(self):
        s = self.store()
        s.add_kept("/a/x.jpg")
        s.add_kept("/a/sub/y.jpg")
        s.add_kept("/ab/z.jpg")
        self.assertEqual(s.remove_kept_under("/a"), 2)
        self.assertEqual(self.store().kept, {"/ab/z.jpg"})

    def test_recent_folders(self):
        s = self.store()
        for p in ["/1", "/2", "/3", "/4", "/5", "/6", "/2"]:
            s.add_recent_folder(p)
        self.assertEqual(self.store().recent_folders, ["/2", "/6", "/5", "/4", "/3"])


class ApplyTest(Base):
    def test_moves_then_trash(self):
        s = self.store()
        mv = touch(os.path.join(self.root, "a.jpg"))
        clash = touch(os.path.join(self.root, "Album", "a.jpg"))
        dl = touch(os.path.join(self.root, "b.jpg"), b"12345")
        s.add_queue(QueueItem(mv, False, 1, os.path.join(self.root, "Album")))
        s.add_queue(QueueItem(dl, True, 5))
        ops = FakeOps()

        r = applier.apply_queue(s, ops)

        self.assertEqual((r.moved, r.deleted, r.freed, r.failed), (1, 1, 5, []))
        moved_to = os.path.join(self.root, "Album", "a (2).jpg")  # never overwrites
        self.assertTrue(os.path.exists(moved_to))
        self.assertTrue(os.path.exists(clash))
        self.assertTrue(s.is_kept(moved_to))
        self.assertEqual(ops.trashed, [dl])
        self.assertEqual(self.store().queue, [])

    def test_new_folder_is_created(self):
        s = self.store()
        mv = touch(os.path.join(self.root, "a.jpg"))
        target = os.path.join(self.root, "Brand new")
        s.add_queue(QueueItem(mv, False, 1, target))
        applier.apply_queue(s, FakeOps())
        self.assertTrue(os.path.exists(os.path.join(target, "a.jpg")))

    def test_no_trash_is_never_deleted_without_asking(self):
        s = self.store()
        usb = touch(os.path.join(self.root, "usb.jpg"), b"123")
        s.add_queue(QueueItem(usb, True, 3))
        ops = FakeOps(no_trash=[usb])

        r = applier.apply_queue(s, ops)

        self.assertTrue(os.path.exists(usb))  # untouched
        self.assertEqual([q.path for q in r.no_trash], [usb])
        self.assertTrue(self.store().is_queued(usb))  # still queued
        self.assertEqual(ops.deleted, [])

        # Only after the user said "Delete for good":
        applier.delete_for_good(s, ops, r.no_trash, r)
        self.assertFalse(os.path.exists(usb))
        self.assertEqual((r.deleted, r.permanent, r.freed), (1, 1, 3))
        self.assertFalse(self.store().is_queued(usb))

    def test_failures_are_reported_and_leave_the_queue(self):
        s = self.store()
        gone = os.path.join(self.root, "gone.jpg")
        locked = touch(os.path.join(self.root, "locked.jpg"))
        here = touch(os.path.join(self.root, "here.jpg"))
        s.add_queue(QueueItem(gone, True, 1))
        s.add_queue(QueueItem(locked, True, 1))
        s.add_queue(QueueItem(here, False, 1, self.root))  # already in that folder

        r = applier.apply_queue(s, FakeOps(fail_trash=[locked]))

        self.assertEqual(r.deleted, 0)
        self.assertEqual(len(r.failed), 3)
        self.assertTrue(os.path.exists(locked))
        self.assertTrue(os.path.exists(here))
        self.assertEqual(self.store().queue, [])

    def test_real_gio_trash_and_move(self):
        """The real operations, inside a temporary folder on the home drive (which has a Trash)."""
        try:
            ops = applier.GioFileOps()
        except ImportError:
            self.skipTest("GTK not available")
        home_tmp = tempfile.mkdtemp(prefix=".swipesort-test-", dir=os.path.expanduser("~"))
        try:
            f = touch(os.path.join(home_tmp, f"trash-me-{time.time_ns()}.txt"))
            ops.trash(f)
            self.assertFalse(os.path.exists(f))
            trashed = os.path.expanduser("~/.local/share/Trash/files/" + os.path.basename(f))
            self.assertTrue(os.path.exists(trashed), "the file should be in the Trash")
            os.remove(trashed)
            info = os.path.expanduser("~/.local/share/Trash/info/" + os.path.basename(f) + ".trashinfo")
            if os.path.exists(info):
                os.remove(info)

            src = touch(os.path.join(home_tmp, "m.txt"))
            dest = touch(os.path.join(home_tmp, "d", "m.txt"))
            with self.assertRaises(ops.GLib.Error):
                ops.move(src, dest)  # never overwrites
            ops.move(src, os.path.join(home_tmp, "d", "m (2).txt"))
            self.assertTrue(os.path.exists(os.path.join(home_tmp, "d", "m (2).txt")))
        finally:
            import shutil
            shutil.rmtree(home_tmp, ignore_errors=True)


class DocsTest(Base):
    def test_docx_pptx_xlsx_zip(self):
        w = "http://schemas.openxmlformats.org/wordprocessingml/2006/main"
        docx = os.path.join(self.root, "a.docx")
        with zipfile.ZipFile(docx, "w") as z:
            z.writestr("word/document.xml",
                       f'<w:document xmlns:w="{w}"><w:body><w:p><w:r><w:t>Hello</w:t></w:r>'
                       f'<w:r><w:t> world</w:t></w:r></w:p><w:p><w:r><w:t>Line 2</w:t></w:r></w:p>'
                       f'</w:body></w:document>')
        self.assertEqual(docs.read(docx, ".docx").text, "Hello world\nLine 2")

        a = "http://schemas.openxmlformats.org/drawingml/2006/main"
        pptx = os.path.join(self.root, "a.pptx")
        with zipfile.ZipFile(pptx, "w") as z:
            for n in (2, 10, 1):
                z.writestr(f"ppt/slides/slide{n}.xml",
                           f'<p:sld xmlns:p="p" xmlns:a="{a}"><a:p><a:r><a:t>S{n}</a:t></a:r></a:p></p:sld>')
        text = docs.read(pptx, ".pptx").text
        self.assertLess(text.index("S1"), text.index("S2"))
        self.assertLess(text.index("S2"), text.index("S10"))

        s = "http://schemas.openxmlformats.org/spreadsheetml/2006/main"
        xlsx = os.path.join(self.root, "a.xlsx")
        with zipfile.ZipFile(xlsx, "w") as z:
            z.writestr("xl/sharedStrings.xml", f'<sst xmlns="{s}"><si><t>Name</t></si><si><t>Ann</t></si></sst>')
            z.writestr("xl/worksheets/sheet1.xml",
                       f'<worksheet xmlns="{s}"><sheetData>'
                       f'<row r="1"><c r="A1" t="s"><v>0</v></c><c r="C1"><v>42</v></c></row>'
                       f'<row r="2"><c r="B2" t="s"><v>1</v></c></row>'
                       f'</sheetData></worksheet>')
        self.assertEqual(docs.read(xlsx, ".xlsx").rows, [["Name", "", "42"], ["", "Ann"]])

        zp = os.path.join(self.root, "a.zip")
        with zipfile.ZipFile(zp, "w") as z:
            z.writestr("inside.txt", "hi")
        self.assertIn("inside.txt", docs.read(zp, ".zip").text)

    def test_broken_file_gives_a_message(self):
        bad = touch(os.path.join(self.root, "bad.docx"), b"not a zip")
        self.assertIn("Can't read", docs.read(bad, ".docx").note)


class FolderNameTest(unittest.TestCase):
    def test_rules(self):
        self.assertIsNone(validate_folder_name("  Holidays 2026 "))
        self.assertIsNotNone(validate_folder_name(""))
        self.assertIsNotNone(validate_folder_name("a/b"))
        self.assertIsNotNone(validate_folder_name(".hidden"))
        self.assertIsNotNone(validate_folder_name("x" * 101))


if __name__ == "__main__":
    unittest.main()
