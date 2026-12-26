#!/usr/bin/env python3
"""Tests of the two scripts beside this one: python3 .github/ci/test_ci.py, from the project folder."""
import tempfile
import unittest
from pathlib import Path

import check_game_tests as check
import plan_tests as plan

J = 'src/main/java/dev/primordia/'


class Plan(unittest.TestCase):
    def picked(self, *files):
        with tempfile.TemporaryDirectory() as d:
            for name, text in {
                J + 'neoforge/test/AGameTests.java': 'class AGameTests { @GameTest(template = "floor")\n public static void oneThing(GameTestHelper h) {}\n@GameTest\npublic static void another(GameTestHelper h) {} }',
                J + 'neoforge/test/BGameTests.java': 'class BGameTests { @GameTest(batch = "b") public static void third(GameTestHelper h) {} }',
                J + 'neoforge/test/CGameTests.java': 'class CGameTests { @GameTest(batch = "c") public static void uses(GameTestHelper h) { BGameTests.help(); } }',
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

    def test_everything_otherwise(self):
        for f in (J + 'core/civ/Town.java', J + 'neoforge/civ/Town.java', J + 'neoforge/test/TestPlayers.java', J + 'neoforge/test/BGameTests.java', J + 'neoforge/test/GoneGameTests.java',
                  'gradle.properties', 'build.gradle', '.github/workflows/tests.yml', 'src/main/resources/data/primordia/jobs/a.json', 'src/main/resources/assets/primordia/lang/en_us.json',
                  'src/main/resources/primordia.mixins.json', 'src/test/resources/save-corpus/0.39.0/world/a.snbt', 'a new file'):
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


if __name__ == '__main__':
    unittest.main()
