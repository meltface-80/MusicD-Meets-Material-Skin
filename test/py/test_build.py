"""build.py's zip dates: Lyrion recompiles a template (index.html) only when its file's date changes, and its installer
dates each file from the zip, so a file whose contents changed must carry a new date, and an unchanged one the same."""
import datetime
import importlib.util
import os
import tempfile
import unittest
import zipfile

ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), "..", ".."))
spec = importlib.util.spec_from_file_location("build", os.path.join(ROOT, "build.py"))
build = importlib.util.module_from_spec(spec)
spec.loader.exec_module(build)


class Stamp(unittest.TestCase):
    def test_same_contents_same_date(self):
        self.assertEqual(build.stamp(b"<html>one</html>"), build.stamp(b"<html>one</html>"))

    def test_changed_contents_new_date(self):
        dates = {build.stamp(("<script src=\"v%d.js\"></script>" % i).encode()) for i in range(200)}
        self.assertEqual(len(dates), 200)

    def test_a_date_a_zip_can_hold_and_not_ahead(self):
        for i in range(500):
            d = build.stamp(str(i).encode())
            t = datetime.datetime(*d)
            self.assertGreaterEqual(t, datetime.datetime(2020, 1, 1))
            self.assertLess(t, datetime.datetime(2026, 7, 1))
            self.assertEqual(t.second % 2, 0)


class Zip(unittest.TestCase):
    def test_each_file_dated_by_its_contents(self):
        with tempfile.TemporaryDirectory() as tmp:
            path = os.path.join(tmp, "p.zip")
            build.build_zip(path)
            with zipfile.ZipFile(path) as z:
                infos = {i.filename: i for i in z.infolist()}
                index = infos["MaterialSkin/HTML/material/index.html"]
                self.assertEqual(index.date_time, build.stamp(z.read(index)))
                self.assertGreater(len({i.date_time for i in infos.values()}), len(infos) // 2)


if __name__ == "__main__":
    unittest.main()
