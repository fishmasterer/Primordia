#!/usr/bin/env python3
"""Makes sure the groups of in-game tests ran every test between them, and that each one passed.

    check_game_tests.py <groups> <tests regex, or ''> <report>...    fails with what is wrong
    check_game_tests.py --times <report>...                          prints src/test/resources/game-test-seconds.txt anew

A report is what TestReport.java writes at the end of a group's run, with the classes that run loaded beside it.
"""
import re
import sys
from collections import Counter, defaultdict
from pathlib import Path

CLIENT = 'dev.primordia.neoforge.client.'  # plan_tests.py counts on the test server not loading these
SOURCES = Path('src/main/java')


class Report:
    def __init__(self, path):
        self.head, self.listed, self.passed, self.failed, self.ms = {}, Counter(), Counter(), Counter(), defaultdict(int)
        for line in Path(path).read_text(encoding='utf8').splitlines():
            kind, _, rest = line.partition(' ')
            if kind in ('only', 'group'):
                self.head[kind] = rest
            elif kind == 'listed':
                self.listed[rest] += 1
            elif kind in ('passed', 'failed'):
                test, ms = rest.rsplit(' ', 1)
                getattr(self, kind)[test] += 1
                self.ms[test.rsplit(' ', 1)[0]] += int(ms)
            else:
                raise ValueError(f'{path}: not a line of a report: {line}')
        classes = Path(str(path) + '.classes')
        self.classes = classes.read_text(encoding='utf8', errors='replace').splitlines() if classes.exists() else []


def written():
    """How many in-game tests the source has."""
    return sum(len(re.findall(r'^\s*@GameTest\b(?!Holder|Generator)', p.read_text(encoding='utf8'), re.M)) for p in SOURCES.rglob('*.java'))


def problems(groups, only, reports, in_source):
    out = []
    if sorted(r.head.get('group') for r in reports) != sorted(f'{i}/{groups}' for i in range(1, groups + 1)):
        out.append(f'There should be a report from each of {groups} groups, but these came: {[r.head.get("group") for r in reports]}')
    if not reports:
        return out
    listed, passed = reports[0].listed, Counter()
    for r in reports:
        name = f'Group {r.head.get("group")}'
        if r.head.get('only') != only:
            out.append(f'{name} was told to run "{r.head.get("only")}", not "{only}"')
        if r.listed != listed:
            out.append(f'{name} saw other tests than the first group did')
        out += [f'{name}: {t} failed' for t in r.failed]
        if not r.classes:
            out.append(f'{name} left no list of the classes it loaded')
        out += [f'{name} loaded {c.split()[0]}: plan_tests.py takes it that client code never runs on the test server' for c in r.classes if c.startswith(CLIENT)]
        passed += r.passed
    if not listed:
        out.append('No test was listed')
    if not only and sum(listed.values()) != in_source:
        out.append(f'The source has {in_source} in-game tests, but the game listed {sum(listed.values())}')
    out += [f'{t} never passed' for t in listed - passed]
    out += [f'{t} ran more than once' for t in passed - listed]
    return out


def main():
    if sys.argv[1] == '--times':
        ms = defaultdict(int)
        for r in map(Report, sys.argv[2:]):
            for batch, t in r.ms.items():
                ms[batch] += t
        old = Path('src/test/resources/game-test-seconds.txt').read_text(encoding='utf8').splitlines()
        print('\n'.join([l for l in old if l.startswith('#')] + [f'{b} {t / 1000:.0f}' for b, t in sorted(ms.items(), key=lambda x: -x[1]) if t >= 2000]))
        return
    groups, only, reports = int(sys.argv[1]), sys.argv[2], [Report(p) for p in sys.argv[3:]]
    for r in reports:
        print(f'Group {r.head.get("group")}: {sum(r.passed.values())} passed, {sum(r.failed.values())} failed, {sum(r.ms.values()) / 60000:.1f} min')
    for p in sys.argv[3:]:
        if Path(p + '.stuck').exists():
            print(f'::warning::{Path(p).name}: every test was done, but the server got stuck closing and was ended. Its threads are in {Path(p).name}.stuck.')
    wrong = problems(groups, only, reports, written())
    if wrong:
        print('\n'.join('::error::' + w for w in wrong[:50]))
        sys.exit(1)
    print(f'All {sum(reports[0].listed.values())} in-game tests passed, each in one group.')


if __name__ == '__main__':
    main()
