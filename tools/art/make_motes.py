"""The mod's own particles (neoforge/Motes.java): 8 by 8 pixels each, with the list of pictures each kind picks from.
Run from the project's root: python3 tools/art/make_motes.py"""
import json, os
from PIL import Image

PALETTE = dict(w='ffffff', W='d9e6ee', c='bfe3ee', C='7fb8d0', b='3f7fb5', N='8d6a45', M='5a4130', K='3b3644', s='b4aea4', S='7e7970',
               g='e2e2e2', G='bdbdbd', h='9a9a9a')
# kind: its pictures, rows split by a slash. Grey ones are coloured in the game.
MOTES = {
    'dust': ['......../..GG..../.GggG.../GgwwgGG./GggwwggG/.GGggGG./...GG.../........', '......../....GG../..GGggG./.GgwwggG/.GgggwG./..GGgG../....G.../........',
             '......../......../...GG.../..GgwG../.GgwggG./..GggG../...G..../........'],
    'silt': ['......../..GG..../.GhhG.../.hhhhG../GhhGhhG./.hhhhh../...hh.../........', '......../......../...Gh.../..GhhG../.hhGhhG./..hhhh../........'],
    'snow_puff': ['......../...w..../.w.W.w../..wWw.../.w.W.w../...w..../......../........', '......../......../...w..../..wWw.../...w..../......../......../........'],
    'mud': ['......../......../..NM..../..NNM.../...MM.../......../......../........', '......../......../......../...NM.../...M..../......../......../........'],
    'grit': ['......../......../...sS.../...SSK../....K.../......../......../........', '......../......../......../...sK.../......../......../......../........'],
    'drip': ['......../...c..../..cw..../..cCc.../.cwCCc../..CCb.../......../........'],
}
OUT = 'src/main/resources/assets/primordia'

os.makedirs(f'{OUT}/textures/particle', exist_ok=True)
os.makedirs(f'{OUT}/particles', exist_ok=True)
for kind, pictures in MOTES.items():
    for i, rows in enumerate(pictures):
        im = Image.new('RGBA', (8, 8))
        for y, row in enumerate(rows.split('/')):
            for x, c in enumerate(row):
                if c != '.':
                    im.putpixel((x, y), tuple(int(PALETTE[c][k:k + 2], 16) for k in (0, 2, 4)) + (255,))
        im.save(f'{OUT}/textures/particle/{kind}_{i}.png')
    with open(f'{OUT}/particles/{kind}.json', 'w') as f:
        json.dump({'textures': [f'primordia:{kind}_{i}' for i in range(len(pictures))]}, f, indent=2)
        f.write('\n')
