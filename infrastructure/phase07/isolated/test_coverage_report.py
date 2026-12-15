"""Coverage line enumeration must contain real positive source lines, including unexecuted branches."""
import pathlib
import tempfile
import unittest
from coverage import executable_lines


class CoverageReportTest(unittest.TestCase):
    def test_nested_and_unexecuted_code_is_enumerated_without_synthetic_line_zero(self):
        with tempfile.TemporaryDirectory() as temporary:
            path=pathlib.Path(temporary)/'fixture.py'
            path.write_text('def operation(value):\n    if value:\n        return 1\n    return 2\n\n# comment\noperation(True)\n')
            lines=executable_lines(path)
            self.assertEqual(lines,[1,2,3,4,7])
            self.assertEqual(len(lines),len(set(lines)))


if __name__=='__main__':
    unittest.main()
