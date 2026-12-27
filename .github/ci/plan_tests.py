#!/usr/bin/env python3
"""Says which in-game tests a change needs: every one, only some, or none.

    plan_tests.py <base commit>     what changed since then decides
    plan_tests.py                   every test (the daily run, a run by hand)

Every test runs unless each changed file is on this short list, where nothing else can be affected:
  * pictures and models (ASSETS): the headless test server never opens them;
  * client code: the test server never loads a class of it, which check_game_tests.py makes sure of on every run;
  * plain tests (src/test/java) and documents, which have their own job or none;
  * an in-game test class no other class uses: only its own tests run;
  * the sample saves (SAVES): only the test classes that read them run.
Anything unknown means every test. Picking tests by which classes a change touches was tried on 36 past failures and
missed 15 of them, so it isn't done.

A change of version, so a release, also has the groups write its sample saves (merge_saves.py); so does a change to the
code that writes them, to try it.

Prints `groups` (a JSON list, empty for no in-game tests), `of` (how many) `tests` (a regex, empty for all)
and `saves` (true or false), for $GITHUB_OUTPUT.
"""
import json
import re
import subprocess
import sys
from pathlib import Path

GROUPS = 6
JAVA = 'src/main/java/'
CLIENT = JAVA + 'dev/primordia/neoforge/client/'
TESTS = JAVA + 'dev/primordia/neoforge/test/'
SAVES = 'src/test/resources/save-corpus/'
WRITES_SAVES = (TESTS + 'SaveCorpusWriter.java', '.github/ci/merge_saves.py')
ASSETS = tuple('src/main/resources/assets/primordia/' + d + '/' for d in ('textures', 'models', 'blockstates', 'parts', 'font'))
IGNORED = ('docs/', 'tools/')
WORD = re.compile(r'\b[A-Z]\w*')


def changed(base):
    # No rename detection: a moved file counts as one gone and one new.
    out = subprocess.run(['git', 'diff', '--no-renames', '--name-only', '-z', base + '...HEAD'], check=True, capture_output=True, text=True).stdout
    return [f for f in out.split('\0') if f]


def test_names(text):
    """The tests of a class, or None if they can't all be read from its text."""
    names = re.findall(r'@GameTest\b[^;{]*?\bvoid\s+(\w+)\s*\(', text)
    return names if names and len(names) == len(re.findall(r'@GameTest\b', text)) and '@GameTestGenerator' not in text else None


def plan(files, root=Path('.')):
    """(why, None for every test or the list of names to run)"""
    sources = {p.relative_to(root).as_posix(): p.read_text(encoding='utf8') for p in (root / JAVA).rglob('*.java')}
    words = {f: set(WORD.findall(t)) for f, t in sources.items()}

    def users(file):
        name = Path(file).stem
        return [f for f, w in words.items() if f != file and name in w]

    only = []
    for file in files:
        if file.startswith(IGNORED) or file.endswith('.md') or file.startswith(ASSETS + (CLIENT, 'src/test/java/')):
            continue
        if file.startswith(SAVES):
            readers = [test_names(sources[f]) for f, w in words.items() if 'SaveCorpus' in w and re.search(r'@GameTest\b', sources[f])]
            if readers and all(readers):
                only += [n for names in readers for n in names]
                continue
        if file.startswith(TESTS) and file in sources:
            names = test_names(sources[file])
            if names and not users(file):
                only += names
                continue
        return f'{file} changed', None
    return 'nothing else can be affected', list(dict.fromkeys(only))


def new_version(base):
    diff = subprocess.run(['git', 'diff', base + '...HEAD', '--', 'gradle.properties'], check=True, capture_output=True, text=True).stdout
    return re.search(r'^\+mod_version=', diff, re.M) is not None


def main():
    files = changed(sys.argv[1]) if len(sys.argv) > 1 else None
    why, only = plan(files) if files is not None else ('a full run was asked for', None)
    saves = files is not None and only is None and (new_version(sys.argv[1]) or any(f in WRITES_SAVES for f in files))
    if only is None:
        groups, tests = GROUPS, ''
        print(f'Every in-game test runs: {why}.', file=sys.stderr)
    elif only:
        groups, tests = 1, '^(' + '|'.join(sorted({n.lower() for n in only})) + ')$'
        print(f'{len(only)} in-game tests run, {why}.', file=sys.stderr)
    else:
        groups, tests = 0, ''
        print(f'No in-game test runs: {why}.', file=sys.stderr)
    print('groups=' + json.dumps(list(range(1, groups + 1))))
    print(f'of={groups}')
    print('tests=' + tests)
    print('saves=' + str(saves).lower())


if __name__ == '__main__':
    main()
