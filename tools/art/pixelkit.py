"""A tiny pixel-art kit for 9x9 and 16x16 icons: draw flat shapes per material, then shade and outline them by rule.

Each material is a ramp (outline, shadow, mid, light, highlight). After the shapes are down:
- a pixel whose upper or left neighbour is not the same material gets the light step (light from the top-left),
- a pixel whose lower or right neighbour is not the same material gets the shadow step,
- every clear pixel touching a filled one gets that material's outline (a dark of its own hue, never black),
  or one shared outline colour for UI sprites,
- hand-placed accents (highlights, eyes, seeds) go on last with `dot`.
Alpha is only 0 or 255.
"""
from PIL import Image


def hexc(s):
    s = s.lstrip("#")
    return (int(s[0:2], 16), int(s[2:4], 16), int(s[4:6], 16), 255)


class Mat:
    def __init__(self, outline, shadow, mid, light, highlight=None, flat=False):
        self.ramp = [hexc(c) for c in (outline, shadow, mid, light, highlight or light)]
        self.flat = flat  # flat materials keep the mid step (paint, glow)


class Icon:
    def __init__(self, size=16, outline=None):
        self.n = size
        self.m = [[None] * size for _ in range(size)]
        self.fixed = {}
        self.outline = hexc(outline) if outline else None

    # shapes ---------------------------------------------------------------------------------------------------------
    def px(self, x, y, mat):
        if 0 <= x < self.n and 0 <= y < self.n:
            self.m[y][x] = mat

    def rect(self, x0, y0, x1, y1, mat):
        for y in range(y0, y1 + 1):
            for x in range(x0, x1 + 1):
                self.px(x, y, mat)

    def ellipse(self, cx, cy, rx, ry, mat):
        for y in range(self.n):
            for x in range(self.n):
                if ((x + .5 - cx) / rx) ** 2 + ((y + .5 - cy) / ry) ** 2 <= 1:
                    self.px(x, y, mat)

    def poly(self, pts, mat):
        for y in range(self.n):
            for x in range(self.n):
                if _inside(x + .5, y + .5, pts):
                    self.px(x, y, mat)

    def line(self, x0, y0, x1, y1, mat, width=1):
        """A pixel line; width 2 doubles it to the lower right, the usual chunky tool haft."""
        dx, dy = abs(x1 - x0), abs(y1 - y0)
        sx, sy = (1 if x1 > x0 else -1), (1 if y1 > y0 else -1)
        err = dx - dy
        x, y = x0, y0
        while True:
            self.px(x, y, mat)
            if width >= 2:
                self.px(x + 1, y, mat) if dy >= dx else self.px(x, y + 1, mat)
            if (x, y) == (x1, y1):
                break
            e2 = 2 * err
            if e2 > -dy:
                err -= dy
                x += sx
            if e2 < dx:
                err += dx
                y += sy

    def rows(self, x0, y0, rows, mats):
        """Stamp a small hand-drawn grid; '.' leaves the pixel alone."""
        for j, r in enumerate(rows):
            for i, ch in enumerate(r):
                if ch != ".":
                    self.px(x0 + i, y0 + j, mats[ch])

    def dot(self, x, y, colour):
        self.fixed[(x, y)] = hexc(colour)

    def dots(self, pts, colour):
        for p in pts:
            self.dot(*p, colour)

    # render ---------------------------------------------------------------------------------------------------------
    def image(self):
        n, m = self.n, self.m
        img = Image.new("RGBA", (n, n), (0, 0, 0, 0))

        def at(x, y):
            return m[y][x] if 0 <= x < n and 0 <= y < n else None

        for y in range(n):
            for x in range(n):
                mat = m[y][x]
                if mat is None:
                    continue
                if mat.flat:
                    c = mat.ramp[2]
                elif at(x, y - 1) is not mat or at(x - 1, y) is not mat:
                    c = mat.ramp[3]
                    if at(x, y + 1) is not mat and at(x + 1, y) is not mat:
                        c = mat.ramp[2]
                elif at(x, y + 1) is not mat or at(x + 1, y) is not mat:
                    c = mat.ramp[1]
                else:
                    c = mat.ramp[2]
                img.putpixel((x, y), c)
        for y in range(n):
            for x in range(n):
                if m[y][x] is not None:
                    continue
                for dx, dy in ((0, 1), (1, 0), (0, -1), (-1, 0)):
                    nb = at(x + dx, y + dy)
                    if nb is not None:
                        img.putpixel((x, y), self.outline or nb.ramp[0])
                        break
        for (x, y), c in self.fixed.items():
            img.putpixel((x, y), c)
        return img


def _inside(x, y, pts):
    c = False
    j = len(pts) - 1
    for i in range(len(pts)):
        xi, yi = pts[i]
        xj, yj = pts[j]
        if (yi > y) != (yj > y) and x < (xj - xi) * (y - yi) / (yj - yi) + xi:
            c = not c
        j = i
    return c
