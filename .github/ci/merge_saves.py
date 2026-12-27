#!/usr/bin/env python3
"""Puts the sample saves each group of in-game tests wrote together into one release folder of the save corpus.

    merge_saves.py <save corpus folder> <group's folder>...

Each group's folder holds <version>/ as SaveCorpusWriter's parts() leaves it. Of each file the fullest copy is kept, by the
writer's own rule: the biggest that isn't over MAX_BYTES. A group has fewer tests than a whole run, so its fullest copy can lack
fields that another copy has: those that add fields (a group keeps them as <file>~<n>) go in <version>-more, then <version>-more-2
and so on, which the save tests read like any other folder. The chunk files, which no test writes, come from the release before.
Prints the version. Files and fields the release before had and this one lacks are warnings: SaveGameTests decides if they matter.
"""
import re
import shutil
import sys
from pathlib import Path

MAX_BYTES = 24 * 1024  # as in SaveCorpusWriter


def version_key(name):
    return [int(n) for n in name.split('.')]


def fields(text):
    """The names of the fields in a printed save. Quoted keys are ids, not fields."""
    return set(re.findall(r'^ *([A-Za-z_]\w*): ', text, re.M))


def copies(groups):
    """{'world/primordia_x': [the fullest copy, then each that adds fields to those before it]}"""
    found = {}
    for group in groups:
        for line in (group / 'sizes.txt').read_text(encoding='utf8').splitlines():
            name, size = line.rsplit(' ', 1)
            size = int(size)
            found.setdefault(name.split('~')[0], []).append(((1, size) if size <= MAX_BYTES else (0, -size), group / (name + '.snbt')))
    out = {}
    for name, all_copies in found.items():
        left = [(f, fields(f.read_text(encoding='utf8'))) for _, f in sorted(all_copies, key=lambda c: c[0], reverse=True)]
        first, seen = left.pop(0)
        out[name] = [first]
        while left:
            best = max(left, key=lambda c: len(c[1] - seen))
            if not best[1] - seen:
                break
            out[name].append(best[0])
            seen = seen | best[1]
            left.remove(best)
    return out


def join_player(files):
    """Each file is a compound of one attachment, printed as {newline ... newline}: together, one compound of them all."""
    bodies = []
    for f in files:
        m = re.fullmatch(r'\{\n(.*)\n\}\n', f.read_text(encoding='utf8'), re.S)
        if not m:
            raise ValueError(f'{f} is not a printed compound')
        bodies.append(m[1])
    return '{\n' + ',\n'.join(bodies) + '\n}\n'


def merge(corpus, parts):
    groups = [v for p in parts for v in sorted(p.iterdir()) if v.is_dir()]
    versions = {g.name for g in groups}
    if len(groups) != len(parts) or len(versions) != 1:
        raise ValueError(f'Each group should have written one version, the same one: {[str(g) for g in groups]}')
    version = versions.pop()
    chosen = copies(groups)
    earlier = sorted((d.name for d in corpus.iterdir() if re.fullmatch(r'\d+(\.\d+)+', d.name) and version_key(d.name) < version_key(version)), key=version_key)
    for old in [corpus / version, *corpus.glob(version + '-more*')]:
        if old.exists():
            shutil.rmtree(old)
    for layer in range(max(len(c) for c in chosen.values())):
        out = corpus / (version + ['', '-more'][layer > 0] + (f'-{layer}' if layer > 1 else ''))
        here = {name: c[layer] for name, c in sorted(chosen.items()) if len(c) > layer}
        for name, file in here.items():
            if not name.startswith('player/'):
                to = out / (name + '.snbt')
                to.parent.mkdir(parents=True, exist_ok=True)
                shutil.copyfile(file, to)
        player = [f for name, f in here.items() if name.startswith('player/')]
        if player:
            out.mkdir(parents=True, exist_ok=True)
            (out / 'player.snbt').write_text(join_player(player), encoding='utf8')
    missing = []
    if earlier:
        chunks = corpus / earlier[-1] / 'chunks'
        if chunks.is_dir():
            shutil.copytree(chunks, corpus / version / 'chunks')
        before, now = release(corpus, earlier[-1]), release(corpus, version)
        for name in sorted(before):
            if name not in now:
                missing.append(name)
            elif before[name] - now[name]:
                missing.append(f'{name}: ' + ', '.join(sorted(before[name] - now[name])))
    return version, missing


def release(corpus, version):
    """{file: the fields it has}, over the release's folder and its -more ones"""
    out = {}
    for d in [corpus / version, *corpus.glob(version + '-more*')]:
        for f in d.rglob('*.snbt'):
            out.setdefault(f.relative_to(d).as_posix(), set()).update(fields(f.read_text(encoding='utf8')))
    return out


def main():
    version, missing = merge(Path(sys.argv[1]), [Path(p) for p in sys.argv[2:]])
    for m in missing:
        print(f'::warning::The sample saves lack {m} (the release before had it)', file=sys.stderr)
    print(version)


if __name__ == '__main__':
    main()
