"""The mod's own particles (neoforge/Motes.java): 8 by 8 pixels each, with the list of pictures each kind picks from.
Run from the project's root: python3 tools/art/make_motes.py"""
import json, os
from PIL import Image

PALETTE = dict(y='ffe58a', Y='f0b93a', p='e79ac8', r='d8473a', R='8f2430', t='5fe0c8', T='2a9c8f', a='a8d26a', D='5d9440', k='1d1a24', e='efe6cf', E='cdbf9a', w='ffffff', W='d9e6ee', c='bfe3ee', C='7fb8d0', b='3f7fb5', N='8d6a45', M='5a4130', K='3b3644', s='b4aea4', S='7e7970',
               g='e2e2e2', G='bdbdbd', h='9a9a9a')
# kind: its pictures, rows split by a slash. Grey ones are coloured in the game.
MOTES = {
    'dust': ['......../..GG..../.GggG.../GgwwgGG./GggwwggG/.GGggGG./...GG.../........', '......../....GG../..GGggG./.GgwwggG/.GgggwG./..GGgG../....G.../........',
             '......../......../...GG.../..GgwG../.GgwggG./..GggG../...G..../........'],
    'silt': ['......../..GG..../.GhhG.../.hhhhG../GhhGhhG./.hhhhh../...hh.../........', '......../......../...Gh.../..GhhG../.hhGhhG./..hhhh../........'],
    'snow_puff': ['......../...w..../.w.W.w../..wWw.../.w.W.w../...w..../......../........', '......../......../...w..../..wWw.../...w..../......../......../........'],
    'mud': ['......../......../..NM..../..NNM.../...MM.../......../......../........', '......../......../......../...NM.../...M..../......../......../........'],
    'grit': ['......../......../...sS.../...SSK../....K.../......../......../........', '......../......../......../...sK.../......../......../......../........'],
    'bond': ['...yy.../..y..y../.y.pp.y./y.pwwp.y/y.pwwp.y/.y.pp.y./..y..y../...yy...'],
    'note': ['....gg../....gGg./....g.G./....g.../..Ggg.../.GggG.../.GGG..../........', '..gggggg/..gGGGGg/..g....g/..g....g/.Gg...Gg/Ggg..Ggg/GGG..GGG/........'],
    'angry': ['r..rr..r/.rr..rr./..R..R../r......r/r......r/..R..R../.rr..rr./r..rr..r'],
    'kin': ['.D....D./DD.DD.DD/D..aa..D/...aa.../..aaaa../.aa..aa./.a....a./........'],
    'hit': ['...y..../y..y..y./.y.w.y../..www.../yywwwyy./..www.../.y.w.y../y..y..y.', '......../...y..../..ywy.../.ywwwy../..ywy.../...y..../......../........'],
    'claw': ['.....w../....ww../...wW.w./..wW.ww./.wW.wW../.W.wW.w./..wW.w../..W.W...'],
    'charge': ['gg....../.gwg..g./..gwwgwg/ggwwwwwg/.gwwwwg./..gwwwgg/.g.ggg../........', '......../...gg.../.ggwwg../.gwwwwg./ggwwwgg./..ggwwg./....gg../........'],
    'breath': ['..ww..../.wWWw.../wWwwWw../WwWWwWw./.WwwWWwW/..WWwwW./...WWW../........', '......../...ww.../..wWWw../.wWwwWw./.WwWWwW./..WwwW../...WW.../........'],
    'drool': ['...c..../...c..../..cC..../..cC..../..wC..../.cwCC.../.cCCb.../..Cb....'],
    'fly': ['......../......../..W.W.../...k..../..k...../......../......../........', '......../......../......../..WkW.../...k..../......../......../........'],
    'sleep': ['..cccc../.c....c./c.ww...c/c.w....c/c......c/c.....Cc/.C...CC./..CCCC..'],
    'fur': ['.....g../..g.gG../..gGG.g./.gGGGg../gGGhG.../.GhG..../.h....../........', '......../......../...g..../..gG..../.gG.g.../..gG..../...h..../........'],
    'feather': ['......gg/....gGg./...gGGg./..gGhGg./.gGhGg../.hGg.../.Ghg..../h.......'],
    'scale': ['......../......../..ggG.../.gGGGh../.gGGhh../..Ghh.../...h..../........', '......../......../...g..../..gGG.../..GGh.../...h..../......../........'],
    'plate': ['......../...gg.../..gGGG../.gGGhhG./.GGhhh../..hhh.../......../........'],
    'dna': ['.t....t./..t..t../...tT.../...TT.../..T..t../.T....t./..T..t../...TT...', '..t..t../...tt.../...TT.../..T..T../..t..T../...tT.../...TT.../..T..t..'],
    'shell': ['......../..eeee../.eEEEEe./.eEeEEE./.EEEEEE./.E.EE.E./...E..../........', '......../......../...ee.../..eEEE../..EEE.../...E..../......../........'],
    'scent': ['......../..DD..../.D..D.../....D..D/...D..D./..D...D./...DDD../........', '......../....DD../...D..D./...D..../.D..D.../..DD.D../......../........'],
    'level': ['......../...yy.../..ywwy../.ywwwwy./.ywwwwy./..ywwy../...yy.../........'],
    'insect': ['......../......../..w.w.../...kk.../...k..../......../......../........', '......../......../......../..wkkw../...k..../......../......../........'],
    'firefly': ['......../......../...yy.../..ywwy../..ywwy../...yy.../......../........'],
    'ember': ['......../......../......../...yy.../...Yr.../......../......../........', '......../......../......../...Y..../......../......../......../........', '......../......../...y..../..yYr.../...r..../......../......../........'],
    'seed': ['..w.w.../.w.w.w../..www.../...w..../...w..../...N..../...N..../........', '...w.w../..w.w.w./...www../....w.../...w..../..N...../..N...../........'],
    'streak': ['......../......../......../.wwwww../......../......../......../........', '......../......../......../......../...wwww./......../......../........'],
    'bubble': ['......../..cccc../.cw...c./.c....c./.c....c./.c...Cc./..cccc../........'],
    'plankton': ['......../......../...c..../..cwc.../...c..../......../......../........', '......../......../......../...cc.../...c..../......../......../........'],
    'spore': ['......../......../...a..../..aDa.../...a..../......../......../........', '......../......../......../...aa.../...aD.../......../......../........'],
    'glowdust': ['......../......../...t..../..twt.../...t..../......../......../........'],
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
