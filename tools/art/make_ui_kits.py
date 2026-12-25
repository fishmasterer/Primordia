"""Stage kits for the Tidepool UI: one menu skin per stage, the way Spore gives each stage its own interface.

  creature  Tide Pool and Creature stages: sea-slate with a gold hairline (the HUD's ornate stone stays the HUD's)
  tribe     Tribe stage: smoked wood, carved lighter-wood cards, a painted teal and red band
  civ       Civilization stage: dressed sandstone, cream cards, a brass rule with studs, a navy plate
  voyage    Voyage (space) stage: blueprint glass with a cyan dashed rule
  workshop  the Vehicle Workshop's editor: nailed oak boards, parchment cards, a red cloth plate (make_ui_workshop.py)

All four share one frame grammar so a player always knows what they are looking at:
  - a 1 px outline of the kit's darkest colour and 2 px cut corners,
  - a 1 px bevel, light on the top and left, dark on the bottom and right,
  - flat faces (only a faint grain) so text never sits on a busy texture,
  - the stage motif used once, along the panel's top edge,
  - the same sand-gold primary button in every kit, and a gold (brass on light kits) ring for hover and selection.

Each kit writes <kit>_panel, _card, _card_selected, _plate, _button, _button_hover, _button_primary,
_button_primary_hover, _button_disabled, _tab and _tab_selected. Text colours that read on them are in
client/ui/Theme.java. Run by make_ui.py.
"""
from make_ui_ornate import save, noise, hexc, shade, mix
from make_ui_themes import build, edge_lit, flat_button

GOLD = (hexc("E9C46A"), hexc("F4DC9C"), hexc("B8913F"))  # face, light, dark: the one primary button, every kit

KITS = {
    # outline, panel face, bevel light, bevel dark, card face, card light, card dark, tab face,
    # ring (hover/selected), plate face, plate light, plate dark, motif
    "creature": dict(out="0B1316", face="1B2A30", lt="3E5C61", dk="13201F", card="26393F", clt="3E5C61", cdk="13201F",
                     tab="13201F", ring="E9C46A", plate="1B7F73", plt="5CE1CF", pdk="0E3E3A", motif="gold"),
    "tribe": dict(out="1A0E08", face="3E2614", lt="6B4A2B", dk="24150A", card="5E3D22", clt="8A6038", cdk="3A2414",
                  tab="24150A", ring="E9C46A", plate="A4472E", plt="C8644A", pdk="6E2A1A", motif="paint"),
    "civ": dict(out="2A2216", face="D8C8A2", lt="F3E6C6", dk="A8916A", card="F3E6C6", clt="FFFFFF", cdk="CFC2A2",
                tab="C4B28A", ring="B8913F", plate="2D4A7A", plt="4F6E9E", pdk="1A2E50", motif="brass"),
    "voyage": dict(out="06101E", face="0E2A4C", lt="2F5A8A", dk="081A30", card="173E6C", clt="3F6E9E", cdk="0E2A4C",
                   tab="081A30", ring="E9C46A", plate="2F7FAE", plt="6EC5E9", pdk="16365E", motif="dash"),
    "workshop": dict(out="3A2414", face="4A2F1A", lt="A47646", dk="2A190D", card="E6D2A4", clt="F7E7C0", cdk="B8A277",
                     tab="BFA670", ring="B8862F", plate="8E2F22", plt="B9523C", pdk="5E1C13", motif=None),
}


def grain(base, seed):
    """A flat face with a faint grain, periodic in 8 px so nine-slice tiling never shows a seam."""
    return lambda x, y: shade(base, 0.975 + noise(x % 8, y % 8, seed) * 0.05)


def motif_at(kind, x, y, w):
    """The stage motif in the panel's top border band (rows 3 to 5), or None. Periodic in 8 px."""
    if x < 4 or x > w - 5 or not 3 <= y <= 5:
        return None
    p = x % 8
    if kind == "gold":  # a gold hairline with a dot every 8 px
        if y == 4:
            return hexc("E9C46A") if p != 0 else hexc("F4DC9C")
        return hexc("B8913F") if p == 0 else None
    if kind == "paint":  # alternating teal and red triangles, points down
        col = hexc("36B3A4") if (x // 4) % 2 else hexc("A4472E")
        q = x % 4
        return col if (y == 3) or (y == 4 and 0 < q < 3) else None
    if kind == "brass":  # a brass rule with square studs
        if y == 4:
            return hexc("B8913F")
        return hexc("7A5A22") if p in (0, 1) else None
    if kind == "dash":  # a cyan drafting dash
        return hexc("5CE1CF") if y == 4 and p < 5 else None
    return None


def panel(k, w=32, h=32):
    out, face, lt, dk = hexc(k["out"]), hexc(k["face"]), hexc(k["lt"]), hexc(k["dk"])

    def border(x, y, d, cx, cy, w, h):
        if d == 0 or cx + cy <= 2:
            return out
        if d == 1:
            return lt if edge_lit(x, y, w, h, cx, cy) else dk
        return motif_at(k["motif"], x, y, w)
    return build(w, h, 2, border, grain(face, 11))


def card(k, selected=False, w=24, h=24):
    face, lt, dk = hexc(k["card"]), hexc(k["clt"]), hexc(k["cdk"])
    out = hexc(k["ring"]) if selected else hexc(k["out"])
    ring = shade(hexc(k["ring"]), 0.75) if selected else None
    return flat_button(w, h, face, lt, dk, out, ring=ring, tex=grain(face, 23))


def run():
    gface, glt, gdk = GOLD
    for name, k in KITS.items():
        out, ring = hexc(k["out"]), hexc(k["ring"])
        face, lt, dk = hexc(k["card"]), hexc(k["clt"]), hexc(k["cdk"])
        tab = hexc(k["tab"])
        save(panel(k), name + "_panel", 8)
        save(card(k), name + "_card", 4)
        save(card(k, selected=True), name + "_card_selected", 4)
        save(flat_button(24, 20, face, lt, dk, out), name + "_button", 4)
        save(flat_button(24, 20, face, lt, dk, ring, ring=mix(face, ring, 0.5)), name + "_button_hover", 4)
        save(flat_button(24, 20, gface, glt, gdk, out), name + "_button_primary", 4)
        save(flat_button(24, 20, mix(gface, hexc("FFFFFF"), 0.25), glt, gdk, out, ring=glt), name + "_button_primary_hover", 4)
        dis = mix(face, tab, 0.6)
        save(flat_button(24, 20, dis, dis, dis, mix(out, dis, 0.4)), name + "_button_disabled", 4)
        save(flat_button(24, 16, tab, mix(tab, hexc(k["lt"]), 0.5), tab, out), name + "_tab", 4)
        save(flat_button(24, 16, face, lt, dk, ring), name + "_tab_selected", 4)
        save(flat_button(48, 20, hexc(k["plate"]), hexc(k["plt"]), hexc(k["pdk"]), out), name + "_plate", (8, 5, 8, 5))
    import make_ui_workshop
    make_ui_workshop.run()


if __name__ == "__main__":
    run()
    print("kits written")
