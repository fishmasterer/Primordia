#!/usr/bin/env python3
"""Puts the sample saves each group of in-game tests wrote together into one release folder of the save corpus.

    merge_saves.py <save corpus folder> <group's folder>...

Each group's folder holds <version>/ as SaveCorpusWriter's parts() leaves it. Of each file the fullest copy is kept, by the
writer's own rule: the biggest that isn't over MAX_BYTES. The chunk files, which no test writes, come from the release before.
Prints the version. What the release before had and this one lacks is a warning: SaveGameTests decides if it matters.
"""
import re
import shutil
import sys
from pathlib import Path

MAX_BYTES = 24 * 1024  # as in SaveCorpusWriter


def version_key(name):
    return [int(n) for n in name.split('.')]


def fullest(groups):
    """{'world/primordia_x': the file with the fullest copy}"""
    best = {}
    for group in groups:
        for line in (group / 'sizes.txt').read_text(encoding='utf8').splitlines():
            name, size = line.rsplit(' ', 1)
            size = int(size)
            rank = (1, size) if size <= MAX_BYTES else (0, -size)
            if name not in best or rank > best[name][0]:
                best[name] = (rank, group / (name + '.snbt'))
    return {name: file for name, (_, file) in best.items()}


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
    best = fullest(groups)
    earlier = sorted((d.name for d in corpus.iterdir() if re.fullmatch(r'\d+(\.\d+)+', d.name) and version_key(d.name) < version_key(version)), key=version_key)
    out = corpus / version
    if out.exists():
        shutil.rmtree(out)
    for name, file in best.items():
        if not name.startswith('player/'):
            to = out / (name + '.snbt')
            to.parent.mkdir(parents=True, exist_ok=True)
            shutil.copyfile(file, to)
    (out / 'player.snbt').write_text(join_player([best[n] for n in sorted(best) if n.startswith('player/')]), encoding='utf8')
    missing = []
    if earlier:
        last = corpus / earlier[-1]
        if (last / 'chunks').is_dir():
            shutil.copytree(last / 'chunks', out / 'chunks')
        missing = sorted(f.relative_to(last).as_posix() for f in last.rglob('*.snbt') if not (out / f.relative_to(last)).exists())
    return version, missing


def main():
    version, missing = merge(Path(sys.argv[1]), [Path(p) for p in sys.argv[2:]])
    for m in missing:
        print(f'::warning::The sample saves have no {m}, which the release before had', file=sys.stderr)
    print(version)


if __name__ == '__main__':
    main()
