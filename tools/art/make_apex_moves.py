"""The apexes' own moves as 16 by 16 pictures (core/tribe/ApexMove), and what stands for an apex on the Trophies page: a skull or a garland.
Run from the repo root: python3 tools/art/make_apex_moves.py"""
from PIL import Image

OUT = "src/main/resources/assets/primordia/textures/gui/sprites/tidepool/"
COLOURS = {"A": "9A5A34", "B": "2E7A84", "G": "5FA83C", "I": "5A7078", "L": "9FB4B8", "N": "46D8E0", "O": "E0A070", "P": "F08CA0", "R": "D83A3A", "S": "7C8288", "T": "C8602E", "U": "8A3A22", "W": "FFFFFF", "X": "2A1713", "e": "FFE24A", "o": "F5821E", "p": "C85A78", "s": "4A4E58", "w": "F3E3BC", "y": "FFD23A"}
COLOURS.update({"1": "2A1713", "2": "F1E6CC", "3": "CDB78F", "4": "8A7258", "5": "3F7A32", "6": "6FB84A", "7": "F08CA0", "8": "FFE07A", "9": "C8443A"})
MOVES = {
    "long_tongue": [
        "................",
        "...........XX...",
        "..........XRGX..",
        ".........XRRRRX.",
        "........PPRWRRX.",
        ".......PPpXRRRX.",
        "XXXX..PPp..XXX..",
        "XGGGXPPp........",
        "XXXXPPp.........",
        "XppPPp..........",
        "XGGGX...........",
        ".XXX............",
    ],
    "tongue_lash": [
        "................",
        ".XXX............",
        "XGGGX.....y..y..",
        "XXwwPPP....PPp.y",
        "XppPPPPPPPPPPPp.",
        "XwwXpppppppPPPpy",
        "XGGGX......ppp..",
        ".XXX......y..y..",
        "............y...",
        "................",
        "................",
        "................",
    ],
    "ram": [
        "XXXXXXXXXXXXXXXX",
        "XTTUTTTTTTUTTTTX",
        "XTTTXXXXXXXTUTTX",
        "XUTXX.....XXTTTX",
        "XTTX.......XTTUX",
        "XTXX..w..w.XTTTX",
        "XTX..ww..wwXTTTX",
        "XTX..wUUUUwXUTTX",
        "XUX...UeUe.XTTTX",
        "XTX...UUUU.XTTUX",
        "XTX..o.UU.oXTTTX",
        "XXX.o.o..o.XXXXX",
    ],
    "furrow": [
        "................",
        "..T..........T..",
        ".TUT..w..w..TUT.",
        "..U..ww..ww..U..",
        "T....wwXXww....T",
        "UT....wXXw....TU",
        ".U.T..TooT..T.U.",
        "..TUT.UooU.TUT..",
        "...U.T.oo.T.U...",
        "....TUTyyTUT....",
        ".....U.yy.U.....",
        "................",
    ],
    "slates": [
        "XXXXXXX...XXXX..",
        "XSSsSSX..XSOSX..",
        "XSOOSSX..XOOOX..",
        "XSOyOsX...XXXX..",
        "XsSOOSX.y.......",
        "XXXXXXX...XXXXX.",
        "..y...XXXXXSOSSX",
        ".XXXX.XSOSXOyOSX",
        ".XOSX.XOyOXSOOsX",
        ".XSOX.XSOsXSSSSX",
        ".XXXX.XXXXXXXXX.",
        "................",
    ],
    "roll": [
        "......XXXXX.....",
        "....XXSSsSSXX...",
        "...XSSyXsSSyXX..",
        "..XsSXXSSSXXSSX.",
        "..XSSSsyyyXSSsX.",
        ".XXyXSyyyyyXyXX.",
        ".XSSXSyyyyySXSX.",
        "..XSsXyyyyXSSX..",
        "o.XSSSXXXSSSsX..",
        ".o.XXyXSSsXyX...",
        "oo...XXSSSXX.o..",
        "..o.o..XXX.o...o",
    ],
    "anchor": [
        ".......LL.......",
        "......L..L......",
        ".......LL.......",
        "....AAAIIAAA....",
        ".......II.......",
        ".......II.......",
        "..A....II....A..",
        ".AAI...II...IAA.",
        "A.II...II...II.A",
        "...II..II..II...",
        "....IIIIIIII....",
        "......IIII......",
    ],
    "shell": [
        "N......NN......N",
        ".N...XXXXXX...N.",
        "...XXBBNBBBXX...",
        "..XBBXBBBBXBBX..",
        ".XBNBBXBBXBBNBX.",
        ".XBBBBBXXBBBBBX.",
        ".XXXXXXXXXXXXXX.",
        ".XeXXwwwwwwXXeX.",
        "..XXwXXwwXXwXX..",
        "N..XXXXXXXXXX..N",
        ".N............N.",
        "....N..NN..N....",
    ],
}
TROPHIES = {
    "trophy_skull": [
        "1..............1",
        "31............13",
        "231..111111..132",
        "123112222221132.",
        ".12222222222321.",
        "..122222222231..",
        "..121122221131..",
        "..121192291131..",
        "..122112211231..",
        "...1222112231...",
        "...1322222231...",
        "....12222231....",
        "....12121231....",
        "....12121231....",
        ".....111111.....",
        "................",
    ],
    "trophy_garland": [
        "......1771......",
        "....11787711....",
        "...1661771561..",
        "..1651.11.1561..",
        ".1781......1881.",
        ".17871....18871.",
        ".1771......1771.",
        ".161........161.",
        ".1651......1561.",
        ".1781......1871.",
        ".17771....17871.",
        "..1711....1171..",
        "..165611116561..",
        "...1177877711...",
        ".....178871.....",
        "......1111......",
    ],
}


def draw(name, rows):
    im = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    top = (16 - len(rows)) // 2
    for y, row in enumerate(rows):
        for x, c in enumerate(row[:16]):
            if c != ".":
                h = COLOURS[c]
                im.putpixel((x, y + top), (int(h[:2], 16), int(h[2:4], 16), int(h[4:], 16), 255))
    im.save(OUT + name + ".png")


for n, r in MOVES.items():
    draw("move_" + n, r)
for n, r in TROPHIES.items():
    draw(n, r)
