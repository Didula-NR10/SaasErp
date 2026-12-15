#!/usr/bin/env python3
"""Record executed verifier lines using the standard library; no synthetic hits."""
import dis
import types
import pathlib
import runpy
import sys
import trace
import unittest
import xml.etree.ElementTree as ET

BASE = pathlib.Path(__file__).resolve().parent
ROOT = BASE.parents[2]


def executable_lines(source):
    code=compile(source.read_text(),str(source),'exec')
    def collect(block):
        for _, line in dis.findlinestarts(block):
            if line is not None and line > 0:
                yield line
        for value in block.co_consts:
            if isinstance(value,types.CodeType):
                yield from collect(value)
    return sorted(set(collect(code)))


def main():
    runner = trace.Trace(count=True, trace=False)
    suite = runner.runfunc(unittest.defaultTestLoader.discover, str(BASE), pattern='test_*.py')
    result = runner.runfunc(unittest.TextTestRunner(verbosity=2).run, suite)
    runner.runfunc(runpy.run_path, str(BASE/'check_memory_budget.py'), run_name='__main__')
    counts = runner.results().counts
    report = ET.Element('coverage', version='1')
    # Include unexecuted modules too, so a missing test cannot improve the result.
    for source in sorted(BASE.glob('*.py')):
        if source.name.startswith('test_') or source.name in ('check_memory_budget.py', 'coverage.py'):
            continue
        file = ET.SubElement(report, 'file', path=str(source.relative_to(ROOT)))
        for line in executable_lines(source):
            ET.SubElement(file, 'lineToCover', lineNumber=str(line), covered=str(counts.get((str(source), line), 0)>0).lower())
    destination = ROOT/'Backend/target/site/python/coverage.xml'
    destination.parent.mkdir(parents=True, exist_ok=True)
    ET.ElementTree(report).write(destination, encoding='utf-8', xml_declaration=True)
    return 0 if result.wasSuccessful() else 1


if __name__ == '__main__':
    sys.exit(main())
