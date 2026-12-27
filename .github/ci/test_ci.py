#!/usr/bin/env python3
"""Tests of the two scripts beside this one: python3 .github/ci/test_ci.py, from the project folder."""
import tempfile
import unittest
from pathlib import Path

import check_game_tests as check
import merge_saves
import plan_tests as plan

J = 'src/main/java/dev/primordia/'


class Plan(unittest.TestCase):
    def picked(self, *files):
        with tempfile.TemporaryDirectory() as d:
            for name, text in {
                J + 'neoforge/test/AGameTests.java': 'class AGameTests { @GameTest(template = "floor")\n public static void oneThing(GameTestHelper h) {}\n@GameTest\npublic static void another(GameTestHelper h) {} }',
                J + 'neoforge/test/BGameTests.java': 'class BGameTests { @GameTest(batch = "b") public static void third(GameTestHelper h) {} }',
                J + 'neoforge/test/CGameTests.java': 'class CGameTests { @GameTest(batch = "c") public static void uses(GameTestHelper h) { BGameTests.help(); } }',
                J + 'neoforge/test/SaveGameTests.java': 'class SaveGameTests { @GameTest public static void saves(GameTestHelper h) { SaveCorpus.root(); } }',
                J + 'neoforge/test/TestPlayers.java': 'class TestPlayers {}',
            }.items():
                p = Path(d) / name
                p.parent.mkdir(parents=True, exist_ok=True)
                p.write_text(text)
            return plan.plan(files, Path(d))[1]

    def test_nothing_the_server_runs(self):
        self.assertEqual([], self.picked('src/main/resources/assets/primordia/parts/a/a.png', J + 'neoforge/client/HutScreen.java', 'src/test/java/dev/primordia/core/CivTests.java', 'docs/glossary.md'))

    def test_one_test_class(self):
        self.assertEqual(['oneThing', 'another'], self.picked(J + 'neoforge/test/AGameTests.java', J + 'neoforge/client/HutScreen.java'))

    def test_sample_saves(self):
        self.assertEqual(['saves'], self.picked('src/test/resources/save-corpus/0.39.0/world/a.snbt'))

    def test_everything_otherwise(self):
        for f in (J + 'core/civ/Town.java', J + 'neoforge/civ/Town.java', J + 'neoforge/test/TestPlayers.java', J + 'neoforge/test/BGameTests.java', J + 'neoforge/test/GoneGameTests.java',
                  'gradle.properties', 'build.gradle', '.github/workflows/tests.yml', 'src/main/resources/data/primordia/jobs/a.json', 'src/main/resources/assets/primordia/lang/en_us.json',
                  'src/main/resources/primordia.mixins.json', 'src/test/resources/game-test-seconds.txt', 'a new file'):
            self.assertIsNone(self.picked(f), f)
            self.assertIsNone(self.picked(J + 'neoforge/test/AGameTests.java', f), f)


class Check(unittest.TestCase):
    def report(self, group, passed, failed=(), listed=('a one', 'a two', 'b three'), only='', classes='java.lang.Object source: x'):
        with tempfile.TemporaryDirectory() as d:
            p = Path(d) / 'r.txt'
            p.write_text('\n'.join([f'only {only}', f'group {group}'] + [f'listed {t}' for t in listed] + [f'passed {t} 10' for t in passed] + [f'failed {t} 10' for t in failed]))
            if classes:
                Path(d, 'r.txt.classes').write_text(classes)
            return check.Report(p)

    def wrong(self, *reports, only='', in_source=3):
        return ' '.join(check.problems(2, only, list(reports), in_source))

    def test_all_passed(self):
        self.assertEqual('', self.wrong(self.report('1/2', ['a one', 'a two']), self.report('2/2', ['b three'])))

    def test_what_must_not_pass(self):
        one, two = self.report('1/2', ['a one', 'a two']), self.report('2/2', ['b three'])
        self.assertIn('each of 2 groups', self.wrong())
        self.assertIn('each of 2 groups', self.wrong(one))
        self.assertIn('b three never passed', self.wrong(one))
        self.assertIn('each of 2 groups', self.wrong(one, two, two))
        self.assertIn('b three failed', self.wrong(one, self.report('2/2', [], ['b three'])))
        self.assertIn('b three never passed', self.wrong(one, self.report('2/2', [])))
        self.assertIn('ran more than once', self.wrong(one, self.report('2/2', ['b three', 'a one'])))
        self.assertIn('other tests', self.wrong(one, self.report('2/2', ['b three'], listed=['b three'])))
        self.assertIn('was told to run', self.wrong(one, two, only='^(three)$'))
        self.assertIn('source has 4', self.wrong(one, two, in_source=4))
        self.assertIn('no list of the classes', self.wrong(one, self.report('2/2', ['b three'], classes='')))
        self.assertIn('client code', self.wrong(one, self.report('2/2', ['b three'], classes='dev.primordia.neoforge.client.HutScreen source: x')))


class Saves(unittest.TestCase):
    def group(self, d, name, files, version='0.40.0'):
        g = Path(d) / name / version
        for f, (size, text) in files.items():
            p = g / (f + '.snbt')
            p.parent.mkdir(parents=True, exist_ok=True)
            p.write_text(text)
        (g / 'sizes.txt').write_text('\n'.join(f'{f} {size}' for f, (size, _) in files.items()))
        return g.parent

    def test_fullest_of_each(self):
        with tempfile.TemporaryDirectory() as d:
            corpus = Path(d) / 'corpus'
            for f in ('0.9.0/world/old.snbt', '0.39.1/chunks/c.snbt', '0.39.1/world/a.snbt', '0.39.1/world/gone.snbt', '0.39.1-hand-built/world/x.snbt', '0.41.0/world/later.snbt'):
                (corpus / f).parent.mkdir(parents=True, exist_ok=True)
                (corpus / f).write_text('{\n    f: 1\n}\n' if f == '0.39.1/world/a.snbt' else f)
            one = self.group(d, '1', {'world/a': (10, 'small'), 'world/big': (30000, 'huge'), 'world/two': (4, '{\n    kept: 1\n}\n'), 'player/p': (5, '{\n    "m:p": 1\n}\n'), 'creatures/wild': (9, 'w')})
            two = self.group(d, '2', {'world/a': (20, 'full'), 'world/big': (9, 'fits'), 'world/two~1': (3, '{\n    gone: 1\n}\n'), 'player/q': (5, '{\n    "m:q": {\n        x: 2\n    }\n}\n')})
            self.assertEqual(('0.40.0', ['world/a.snbt: f', 'world/gone.snbt']), merge_saves.merge(corpus, [one, two]))
            got = {f.relative_to(corpus / '0.40.0').as_posix(): f.read_text() for f in (corpus / '0.40.0').rglob('*.snbt')}
            self.assertEqual({'world/a.snbt': 'full', 'world/big.snbt': 'fits', 'world/two.snbt': '{\n    kept: 1\n}\n', 'creatures/wild.snbt': 'w', 'chunks/c.snbt': '0.39.1/chunks/c.snbt',
                              'player.snbt': '{\n    "m:p": 1,\n    "m:q": {\n        x: 2\n    }\n}\n'}, got)

            self.assertEqual(['world/two.snbt'], [f.relative_to(corpus / '0.40.0-more').as_posix() for f in (corpus / '0.40.0-more').rglob('*.snbt')])

    def test_a_folder_of_only_player_copies(self):
        with tempfile.TemporaryDirectory() as d:
            (Path(d) / 'corpus').mkdir()
            one = self.group(d, '1', {'world/a': (1, 'a'), 'player/p': (5, '{\n    "m:p": {\n        x: 2\n    }\n}\n'), 'player/p~1': (4, '{\n    "m:p": {\n        y: 2\n    }\n}\n')})
            merge_saves.merge(Path(d) / 'corpus', [one])
            self.assertIn('y: 2', (Path(d) / 'corpus/0.40.0-more/player.snbt').read_text())

    def test_groups_must_agree(self):
        with tempfile.TemporaryDirectory() as d:
            one, two = self.group(d, '1', {'world/a': (1, 'a')}), self.group(d, '2', {'world/a': (1, 'a')}, '0.41.0')
            with self.assertRaises(ValueError):
                merge_saves.merge(Path(d), [one, two])


if __name__ == '__main__':
    unittest.main()
