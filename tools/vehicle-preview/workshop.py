"""Mockup of the Vehicle Workshop screen, put together from the mod's own GUI sprites and fonts with the vehicle drawn
by render.py, laid out as VehicleWorkshopScreen lays it out (GUI scale 3).

  python3 workshop.py OUT_PREFIX pieces.txt VEHICLE_TEXTURES VANILLA_TEXTURES ASSETS_DIR marks.txt

Writes OUT_PREFIX-parts.png and OUT_PREFIX-looks.png, one per tab. marks.txt is VehicleMeshExport's "marks" output.
"""
import json
import sys

import numpy as np
from PIL import Image

import render

out, pieces, render.VT, render.VANILLA, ASSETS, MARKS = sys.argv[1:7]
SC = 3
SPR = f'{ASSETS}/textures/gui/sprites/tidepool'


def sprite(name):
    im = Image.open(f'{SPR}/{name}.png').convert('RGBA')
    meta = json.load(open(f'{SPR}/{name}.png.mcmeta'))['gui']['scaling']
    b = meta['border']
    if isinstance(b, int):
        b = {'left': b, 'top': b, 'right': b, 'bottom': b}
    return im, b


def nine(canvas, name, x, y, w, h):
    im, b = sprite(name)
    W, H = im.size
    l, t, r, bt = b['left'], b['top'], b['right'], b['bottom']
    xs = [(0, l, x, l), (l, W - r, x + l, w - l - r), (W - r, W, x + w - r, r)]
    ys = [(0, t, y, t), (t, H - bt, y + t, h - t - bt), (H - bt, H, y + h - bt, bt)]
    for sx0, sx1, dx, dw in xs:
        for sy0, sy1, dy, dh in ys:
            if dw <= 0 or dh <= 0:
                continue
            part = im.crop((sx0, sy0, sx1, sy1)).resize((dw * SC, dh * SC), Image.NEAREST)
            canvas.alpha_composite(part, (dx * SC, dy * SC))


class Font:
    def __init__(self, name):
        d = json.load(open(f'{ASSETS}/font/{name}.json'))
        p = [p for p in d['providers'] if p['type'] == 'bitmap'][0]
        self.img = Image.open(f'{ASSETS}/textures/font/{name}.png').convert('RGBA')
        self.rows = p['chars']
        self.cw = self.img.width // 16
        self.ch = self.img.height // len(self.rows)
        self.h, self.ascent = p['height'], p['ascent']
        self.glyphs = {}
        a = np.array(self.img)[..., 3]
        for r, row in enumerate(self.rows):
            for c, chr_ in enumerate(row):
                cell = a[r * self.ch:(r + 1) * self.ch, c * self.cw:(c + 1) * self.cw]
                cols = np.where(cell.max(0) > 0)[0]
                w = (cols.max() + 1) if len(cols) else 0
                self.glyphs[chr_] = (c * self.cw, r * self.ch, w)

    def width(self, s):
        return sum(3 if ch == ' ' else self.glyphs.get(ch, (0, 0, 5))[2] + 1 for ch in s)

    def draw(self, canvas, s, x, y, colour):
        rgb = ((colour >> 16) & 255, (colour >> 8) & 255, colour & 255)
        for ch in s:
            if ch == ' ':
                x += 3
                continue
            g = self.glyphs.get(ch)
            if g is None:
                x += 6
                continue
            gx, gy, w = g
            m = self.img.crop((gx, gy, gx + w, gy + self.ch)).split()[3]
            m = m.resize((w * SC, self.ch * SC), Image.NEAREST)
            col = Image.new('RGBA', m.size, (*rgb, 255))
            canvas.paste(col, (x * SC, (y - (self.ascent - 7)) * SC), m)
            x += w + 1
        return x


def fit(font, s, w):
    if font.width(s) <= w:
        return s
    while s and font.width(s + '…') > w:
        s = s[:-1]
    return s + '…'


# Theme.CAMP colours.
TEXT, MUTED, HEAD, TITLE, CARD_TEXT, CARD_MUTED, RULE = 0x2E1C10, 0x6B4A2E, 0x7A2E1E, 0xF6E2B8, 0x2E1C10, 0x6B4A2E, 0x7A2E1E
GOOD, BAD = 0x3E8E4E, 0xB03A3A

SCREEN_W, SCREEN_H = 640, 300
W, H, LEFT, RIGHT, ROW = 560, 230, 160, 170, 17


def main():
    for tab in ('parts', 'looks'):
        screen(tab)


def screen(tab):
    body, title = Font('body'), Font('title')
    vs = render.load(pieces)
    v = vs['cargo-wagon']
    marks = [ln.split() for ln in open(MARKS) if ln.strip()]

    # The world behind: the wagon's own picture, darkened by the scrim.
    bg = render.render(v, W=SCREEN_W, H=SCREEN_H, S=1, fill=0.5).resize((SCREEN_W * SC, SCREEN_H * SC), Image.BILINEAR)
    c = Image.blend(bg, Image.new('RGB', bg.size, (10, 8, 6)), 0.55).convert('RGBA')

    fx, fy = (SCREEN_W - W) // 2, (SCREEN_H - H) // 2
    nine(c, 'camp_panel', fx, fy, W, H)
    t = 'Vehicle Workshop'
    tw = title.width(t)
    nine(c, 'camp_plate', fx + W // 2 - (tw + 24) // 2, fy + 4 - 7, tw + 24, 19)
    title.draw(c, t, fx + W // 2 - tw // 2, fy + 4 - 1, TITLE)

    top = fy + 24
    ch = H - 24 - 36
    nine(c, 'camp_card', fx + 8, top, LEFT, ch)
    px0, px1 = fx + 8 + LEFT + 6, fx + W - 8 - RIGHT - 6
    nine(c, 'camp_card', px0, top, px1 - px0, ch)
    rx = fx + W - 8 - RIGHT
    nine(c, 'camp_card', rx, top, RIGHT, ch)

    def button(x, y, w, label, h=15, primary=False, disabled=False):
        nine(c, 'camp_button_disabled' if disabled else 'camp_button_primary' if primary else 'camp_button', x, y, w, h)
        s = fit(body, label, w - 8)
        body.draw(c, s, x + w // 2 - body.width(s) // 2, y + (h - 8) // 2 + 1, CARD_MUTED if disabled else TITLE if primary else CARD_TEXT)

    def swatch(x, y, col):
        c.paste(Image.new('RGBA', (5 * SC, 7 * SC), ((col >> 16) & 255, (col >> 8) & 255, col & 255, 255)), (x * SC, y * SC))

    x, y, w = fx + 14, fy + 29, LEFT - 12
    half = (w - 4) // 2
    button(x, y, half, 'Parts', h=16, primary=tab == 'parts')
    button(x + half + 4, y, w - half - 4, 'Looks', h=16, primary=tab == 'looks')
    y += 20
    if tab == 'parts':
        button(x, y, w, 'Chassis: Wagon')
        y += 19
        for label in ['Under: Wheels', 'Front: empty', 'Deck 1: Cargo crate', 'Deck 2: Cargo crate', 'Sides: empty', 'Mast: empty', 'Rear: Spring engine']:
            button(x, y, w, label)
            y += ROW
    else:
        third = (w - 8) // 3
        button(x, y, third, 'Paint')
        button(x + third + 4, y, third, 'Accent')
        button(x + 2 * (third + 4), y, w - 2 * (third + 4), 'Crest on')
        swatch(x + third - 7, y + 4, v['paint'])
        swatch(x + 2 * third + 4 - 7, y + 4, v['accent'])
        y += 19
        for label, dis in [('Front: Lantern', False), ('Back: Bell', False), ('Left: (3 trims at most)', True), ('Right: (3 trims at most)', True), ('Top: Awning', False)]:
            button(x, y, w, label, disabled=dis)
            y += ROW

    # Middle: name plate, the turning vehicle with its markers, share code buttons.
    pw = px1 - px0
    c.paste(Image.new('RGBA', ((pw - 10) * SC, 14 * SC), (0, 0, 0, 255)), ((px0 + 5) * SC, (top + 5) * SC))
    c.paste(Image.new('RGBA', ((pw - 12) * SC, 12 * SC), (16, 16, 16, 255)), ((px0 + 6) * SC, (top + 6) * SC))
    body.draw(c, 'Cargo wagon', px0 + 9, top + 8, 0xE0E0E0)
    vx0, vy0, vx1, vy1 = px0 + 3, top + 22, px1 - 3, top + ch - 24
    sky = ((214, 186, 140), (196, 164, 116))
    proj = []
    pic = render.render(v, yaw=215, pitch=-24, W=(vx1 - vx0) * SC, H=(vy1 - vy0) * SC, S=1, ground=False, fill=0.82, sky=sky, proj=proj)
    c.paste(pic.convert('RGBA'), (vx0 * SC, vy0 * SC))
    for kind, letter, mx, my, mz in marks:
        if kind != ('mount' if tab == 'parts' else 'anchor'):
            continue
        px, py = proj[0](float(mx), float(my), float(mz))
        gx, gy = vx0 + int(round(px / SC)), vy0 + int(round(py / SC))
        if not (vx0 + 6 <= gx <= vx1 - 6 and vy0 <= gy <= vy1):
            continue
        c.paste(Image.new('RGBA', (11 * SC, 11 * SC), (0x2E, 0x1C, 0x10, 255)), ((gx - 5) * SC, (gy - 5) * SC))
        c.paste(Image.new('RGBA', (9 * SC, 9 * SC), (0xD9, 0xA4, 0x41, 255)), ((gx - 4) * SC, (gy - 4) * SC))
        body.draw(c, letter, gx + 1 - body.width(letter) // 2, gy - 3, 0x2E1C10)
    cw = (pw - 8 - 4) // 2
    button(px0 + 4, top + ch - 20, cw, 'Copy code', h=16)
    button(px0 + 4 + cw + 4, top + ch - 20, pw - 8 - cw - 4, 'Paste code', h=16)

    # Right: what the parts give and what it costs.
    x, y, tw = rx + 6, top + 4, RIGHT - 12

    def heading(s, y):
        title.draw(c, s, x, y - 2, HEAD)
        ww = title.width(s)
        if tw - ww - 5 > 0:
            c.paste(Image.new('RGBA', ((tw - ww - 5) * SC, 1 * SC), (0x7A, 0x2E, 0x1E, 255)), ((x + ww + 5) * SC, (y + 4) * SC))

    def line(s, y, col):
        cur = ''
        for wd in s.split(' '):
            nxt = (cur + ' ' + wd).strip()
            if body.width(nxt) > tw:
                body.draw(c, cur, x, y, col)
                y += 10
                cur = wd
            else:
                cur = nxt
        body.draw(c, cur, x, y, col)
        return y + 10

    if tab == 'parts':
        heading('What the parts give', y)
        y += 14
    else:
        heading('Looks are free', y)
        y += 14
        y = line('Paint, crest and trims never change a stat. Up to three trims, each on its own anchor.', y, CARD_MUTED)
        y += 2
    y = line('Speed 4 on roads, 2 off them', y, CARD_TEXT)
    y = line('Cargo 40 (45 slots)  Hull 40  Seats 4', y, CARD_TEXT)
    y = line('Parts 4/4. Builds in 4 min. Upkeep 1 wealth a day.', y, CARD_MUTED)
    y += 4
    heading('Cost (carry it here)', y)
    y += 14
    have = {'planks': 64, 'iron ingot': 12, 'stick': 9, 'chest': 4, 'redstone': 14, 'piston': 1, 'wool': 5, 'lantern': 1, 'gold ingot': 2}
    for n, item in [(24, 'planks'), (10, 'iron ingot'), (4, 'stick'), (4, 'chest'), (12, 'redstone'), (1, 'piston'), (3, 'wool'), (1, 'lantern'), (2, 'gold ingot')]:
        if y > top + ch - 10:
            break
        body.draw(c, f'{n} {item}  ({have[item]})', x, y, GOOD if have[item] >= n else BAD)
        y += 10

    by = fy + H - 28
    button(fx + 16, by, 104, 'From book (3)', h=20)
    body.draw(c, 'Copied. Paste it in chat or send it to a friend.' if tab == 'looks' else '', fx + 16 + 110, by + 6, TEXT)
    button(fx + W - 12 - 90 - 6 - 80, by, 80, 'Save design', h=20)
    button(fx + W - 12 - 90, by, 90, 'Build', h=20, primary=True)
    c.convert('RGB').save(f'{out}-{tab}.png')


if __name__ == '__main__':
    main()
