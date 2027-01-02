# Tidepool UI kit

Every Primordia screen and HUD element draws through one kit: shared fonts, icons, medallions, slots and gauges,
with one skin (a `Theme`) per stage, the way Spore gives each stage its own interface. The HUD and anything without a skin of its own use the
ornate sea-stone and gold. The rules come from the "Interface style"
section of the art style guide (https://claude.ai/artifact/CGWmU4X4CBh652VyS1fwkV).

| Piece | Where |
| --- | --- |
| Palette, layout constants, drawing helpers | `client/ui/Tidepool.java` |
| Stage kits: sprite family plus colours | `client/ui/Theme.java` |
| Buttons (normal, primary, part palette rows with a DNA cost) | `client/ui/TidepoolButton.java` |
| Live creature portrait in a GUI rectangle | `client/ui/CreaturePortrait.java` |
| Sprites (GUI atlas, `primordia:tidepool/<name>`) | `assets/primordia/textures/gui/sprites/tidepool/` |
| Sprite generators (run from the repo root) | `tools/art/make_ui.py` (calls `make_ui_ornate.py`, `make_ui_kits.py`, `make_ui_nest.py`, `make_ui_contexts.py`) |
| Fonts | `assets/primordia/font/{title,body}.json`, made by `tools/art/make_title_font.py` and `make_body_font.py` |

The apex moves' pictures (`move_*`), the mob powers' (`power_*`) and the skull and garland (`trophy_*`) are made by `python3 tools/art/make_apex_moves.py`.

Regenerate sprites with `python3 tools/art/make_ui.py`. Never edit the PNGs by hand: change the script and run it.

## The thin style

Small, fine pieces with no panel behind them, for what lies over the world: the battle screen (docs/battlefields.md) uses it. `client/ui/Fine` draws it:
bars 3, 4 or 9 dots high in five colours, round face medals (`FaceStills`, each drawn once and kept), outlined text, and any sprite of `tidepool/fine/`.
Its art has two dots to a GUI pixel. Lay things out by `Fine.w` and `Fine.h`, not the GUI's size: at an odd GUI scale its unit is a little smaller, so that each dot
covers whole pixels of the screen. The sprites are made by `python3 tools/art/make_ui_fine.py`.

## Apex health bars

Each apex has a boss bar of its own, by its body (`client/BossBars`): a frame as high as Minecraft's bar with small end pieces, and its stagger as a gold line
under it, not a second bar. Two marks show where its next phases begin. While it is staggered the line flickers and the name says so.

- Pictures: `textures/gui/boss/<body>.png`, made by `python3 tools/art/make_boss_bars.py [sheet.png]`, two dots to a GUI pixel. A new apex needs an entry in `KINDS`
  and `ENDS` there and one in `core/look/BossBarLook` (its name's colour and the edge of its fill); `coreTests` fails without them.
- The server sends plain boss bars. Their names carry a mark in the text's insertion (`BossBarLook.health`, `BossBarLook.stagger`), so there is no packet for it. All other
  boss bars are Minecraft's.
- **Keep it slim** (Sky, 30 Dec 2026): no higher than it is, and nothing of it over text. What hangs from the top goes under `Hud.bossBottom()`.
- `./gradlew runClient -Pshots=bossbars` takes pictures of all of them, by twos, and at GUI scales 5 and 3.

## The Civilization display

- **The corner** at the bottom left (`client/CivCorner`, sent by `hud/PartyHud` once a second when it changes): your party's troops of the most it has room for (or how many are fit, when some
  are hurt), the days its food lasts and its morale, by the Party screen's own rules. It is faint while the party is too far off to fight beside you. On your town's land its money stands there too, and with
  no party the corner is your town's. The words beside your face shorten to make room. In a window with no room it is the last row of your companions.
- **News that waits** (`core/text/Keeps` says which messages): wars, sieges, losses, peace and offers become small pictures down the right edge under the goals after their pop-up, red-rimmed for bad news.
  The Journal's key then opens its News page, and reading it clears them. New messages of that kind need a line in `Keeps`.
- **The row under the inventory** (`client/ShortcutRow`): Party, Skills, Journal, Atlas, Town and Heroes. Away from the Hall the town's sheet is only to read.

## Rules

- Everything sits on whole GUI pixels. Text uses Primordia's fonts at 1x: set `this.font = Tidepool.font()` at the
  top of `init()` (the rounded body face becomes the default, so widgets and `drawString` use it), and draw titles and
  headings with `Tidepool.title("…")`, the chunky title face. Test at 427x240 (GUI scale 2 on the smallest
  window) and 960x540.
- Screens draw a centred frame: `Tidepool.frame(width, height, w, h)` caps it at 400x230. Bigger GUI spaces get more
  margin, not wider screens.
- Override `renderBackground` to call `Tidepool.scrim(g, width, height)` instead of the vanilla blur.
- Use the `Theme` of the menu's stage (`Theme.forStage(stage)`, or the stage constant) and draw panels, cards, buttons, bars, title plates, headings and tooltips
  through it. Text colours come from the theme (`text`, `muted`, `head`, `dna`, `cardText`, `cardMuted`, `title`).
- All visible text comes from the lang file: `Tidepool.tr("nest.evolve")` reads `primordia.ui.nest.evolve` from
  `assets/primordia/lang/en_us.json`, with `%s` arguments. Part names use `part.<namespace>.<path>` when present.
- Never put text on a busy texture. Card and button faces in every skin are flat for that reason.
- Other colours come from `Tidepool` constants only. Stats always use their own colour: `HEALTH`, `SPEED`, `ATTACK`,
  `ARMOUR`, `SENSES`, `JUMP`. DNA amounts use `DNA` (with `glowText` for big numbers). Headings use `SAND`.
- One primary (gold) button per screen: `TidepoolButton.of("Save", b -> save(), x, y, 80).primary()`.
- HUD text has a shadow; text on panels does not.
- 3D content (portraits, items) draws at z 150 or so. Anything that must sit over it (the medallion rim, tooltips)
  is drawn at a higher z by the kit already.

## Building a screen

```java
public class MyScreen extends Screen {
    @Override
    public void renderBackground(GuiGraphics g, int mx, int my, float pt) {
        Tidepool.scrim(g, width, height);
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        super.render(g, mx, my, pt);                       // scrim, then widgets
        Tidepool.Rect f = Tidepool.frame(width, height, 320, 200);
        Tidepool.panel(g, f);
        // A title banner over the top edge.
        int bw = font.width("Journal") + 80;
        Tidepool.banner(g, f.cx() - bw / 2, f.y() - 5, bw, 22);
        Tidepool.glowText(g, font, "Journal", f.cx() - font.width("Journal") / 2, f.y() + 2, Tidepool.GILT, Tidepool.GILT_SHADOW);
        // Sections: a heading with a gilded rule.
        Tidepool.heading(g, font, "Species", f.x() + 10, f.y() + 30);
        Tidepool.divider(g, f.x() + 60, f.y() + 33, f.w() - 70);
        // Cards for list rows; cardSelected for the chosen one.
        Tidepool.cardSelected(g, f.x() + 10, f.y() + 44, 120, 26);
        // A creature on a floor disc.
        CreaturePortrait.draw(g, genome, x0, y0, x1, y1, -35, 12, true, FaceInput.NONE);
        // Tooltips last.
        if (hovering) Tidepool.tooltip(g, font, List.of("Grazer", "+2 health", "-1 speed"), mx, my, width, height);
    }
}
```

If widgets must draw over your panel, do not call `super.render` after the panel (it would draw the scrim again);
render them yourself: `for (var r : renderables) r.render(g, mx, my, pt);` (see `TeamScreen`).

## Themes and fonts

| Theme | Used by | Look |
| --- | --- | --- |
| `STONE` | HUD, fallback | sea-stone, gilded trim, rivets |
| `CREATURE` | Tide Pool and Creature stages: status card, body editor, specimen and hatch screens, the journal | sea-slate, gold hairline, teal plate |
| `TRIBE` | Tribe stage: Totem, team screen, the journal | smoked wood, lighter carved-wood cards, painted teal and red band, ochre plate |
| `CIV` | Civilization stage: Town Hall, towns, offers, Atlas, the journal | dressed sandstone, cream cards, brass rule, navy plate |
| `WORKSHOP` | the paint card of the Vehicle Workshop's editor (`make_ui_workshop.py`); the rest of it is thin | nailed oak boards, parchment buttons |
| `VOYAGE` | the Shipyard; Voyage stage: colonies, hails | blueprint glass, cyan dashed rule, sky plate |
| `NEST`, `NEST_EMBER`, `NEST_NIGHT` | the Nest's tabs; button faces for Evolve, and for quiet buttons on the dark panel | woven straw rim round a night-blue hollow, eggshell cards, straw gold selection |
| `TITLE` | main menu (`PrimordiaTitleScreen`) | cream cards, dark brown rim, maroon text, gold Singleplayer |

HUD plates follow the stage (`Tidepool.hudPanel(g, skin, ...)`): `pool` in the tide pool, the stone `hud_panel` for
the creature stage, `camp` (laced hide) for a tribe and `town` (timber and iron) once it is a town.
`Tidepool.hudAlert` lays an ember rim over a plate during a raid. Made by `tools/art/make_ui_contexts.py`.

```java
private static final Theme T = Theme.CREATURE;

@Override protected void init() {
    this.font = Tidepool.font();
    addRenderableWidget(TidepoolButton.tide(Component.literal("Close"), b -> onClose()).bounds(x, y, 60, 16).theme(T).build());
}

@Override public void render(GuiGraphics g, int mx, int my, float pt) {
    super.render(g, mx, my, pt);
    Tidepool.Rect f = Tidepool.frame(width, height, 340, 200);
    T.panel(g, f);
    T.titlePlate(g, font, "Journal", f.cx(), f.y() + 4);   // plate straddles the top edge
    T.heading(g, font, "Species met", f.x() + 12, f.y() + 24, 120); // title face plus a hairline
    T.card(g, f.x() + 12, f.y() + 36, 120, 26);
    g.drawString(font, "Plains grazer", f.x() + 18, f.y() + 41, T.cardText(), false);
    T.bar(g, f.x() + 12, f.y() + 70, 100, 0.6, 0xFF4FA25E);
    if (hovering) T.tooltip(g, font, List.of("Plains grazer", "+ likes dancing"), mx, my, width, height);
}
```

The title face's caps are 9px tall and sit 2px above the body face's 7px caps, on the same baseline, so a heading
drawn at the same `y` as body text lines up.

The four stage kits share one frame grammar (`tools/art/make_ui_kits.py`): a 1 px outline and 2 px cut corners, a
top-left bevel, flat faces, the stage motif once along the panel's top edge, the same gold primary button in every
kit, and a gold ring (brass on the light civ kit) for hover and selection. Sprites for a skin are `<prefix>_panel`, `_card`, `_card_selected`,
`_button`, `_button_hover`, `_button_primary`, `_button_primary_hover`, `_button_disabled`, `_tab`, `_tab_selected`
and `_plate`.

## Glass, the galaxy map's own look

A blueprint frame is too heavy over a sky, so the galaxy map uses `Glass`: dark glass the sky shows through, a hairline
frame with gold corners, a picture of what is picked, facts as label and value, and flat buttons with one gold one among
them. It has no sprites. `Glass.panel`, `Glass.button`, `Glass.rule`, `Glass.pips` and `Glass.Column`, which lays out facts
in a window that scrolls and never cuts through a line. Use it only on screens that are mostly sky.

## Helpers

| Call | Draws |
| --- | --- |
| `panel`, `card`, `cardSelected`, `hudPanel` | Nine-slice frames: main panel (min 16x16, rivets in corners), raised card, gilt-edged card, quiet HUD plate |
| `banner(x, y, w, h)` | Title plate with scroll ends (min 34x18) |
| `divider(x, y, w)` | Gilded rule with a centre gem |
| `heading`, `glowText`, `right`, `centred`, `fit`, `number` | Text helpers (`fit` adds an ellipsis, `number` adds thousands separators) |
| `icon(name)` | 9x9 icons: `health speed attack armour senses jump dna complexity parts level diet_plant diet_meat diet_omni order_follow order_stay order_hunt lock downed miss miss_empty heart_social materials coin`, and the five faces `face_furious face_upset face_calm face_pleased face_delighted` (`core/social/Feeling`) |
| `CityBar.free`, `held`, `relation` | A city's one bar, and the face and word for how it feels (`docs/city-bars.md`) |
| `glyph(name)`, `glyphLarge(name)` | 16x16 icons at 16 or 32 px: `ability_lunge ability_roar ability_dash ability_style display_call display_dance display_flare display_glow stance_combat stance_social nest_evolve nest_call nest_food nest_home team pack rapport` |
| `gem("dna" / "sand" / "coral")` | 7x7 cut gem bullet |
| `bar(x, y, w, frac, colour[, delta])` | Compact 5 px bar for 9 px rows; `delta` shows a green or red sliver for a live change |
| `gauge(x, y, w, frac, colour, ticks)` | Ornate 7 px bar with gilded caps and tick marks |
| `gauge(x, y, w, eased, colour, ticks)` | The same gauge drawn from an animated value (see "Animated bars" below) |
| `chip(font, x, y, text, colour)` | Rounded tag, returns its width |
| `medallion(x, y, downed)` + `medallionRim(...)` | 24x24 round portrait frame; draw contents at (x+4, y+4, 16x16) between the two |
| `levelBadge(font, x, y, level, frac)` | 24x24 badge with a clockwise DNA ring |
| `slot(font, x, y, glyph, key, cooldown, usable, tint)` | 22x22 carved ability slot with clockwise cooldown sweep, stance glow when ready, lock when unusable |
| `sweep`, `ring` | Clockwise cooldown sweep over a square; progress ring |
| `tooltip(font, lines, mx, my, w, h)` | First line in sand; lines starting with + or - in green or red |

## The thin style

For screens that look at a creature or at the world, not at a page. No panels: outlined text, thin bone frames and thin
bars over the scene, drawn at two dots per GUI pixel. The pack column and the Creatures screen use it.

- `Fine.open(g)` scales the drawing so that every dot is whole. Lay out by `Fine.from(width)`, never by GUI pixels: at an
  odd GUI scale the thin units are smaller. The smallest window is 320x240 of them.
- `Fine`: `say`, bars, `frame` and `framed` (square faces), `plaque`, `pips`, `rule`, `icon`. `FaceStills` draws the faces.
- `Fine.key` is a key of the keyboard, `rim` the bone line round a picture, and `shade` a darker edge for words to stand on.
- `FinePress` is the button: `plaque` for the one likeliest thing to do, `word` for the rest.
- The sprites are made by `tools/art/make_ui_fine.py`; change that, not the pictures.
- One page, one row of words at most. A word may change what is on the page, never open another set of tabs.
- `./gradlew runClient -Pshots=creatures` takes pictures of both at the usual size, half a splitscreen and the smallest.

## HUD layout (see `client/Hud.java`)

- Top left: the pack from `HudStatePayload`, in the thin style (face, name, order icon, thin health bar; red and a
  pulsing countdown when downed; faint when far). No free places: the Creatures screen shows those.
- Under it, near your tribe: its size and food. For a town, only the three stores (food, materials, credits), each an icon and an
  amount; nothing else about a town goes on the HUD. A raid or an order adds a plate while it lasts.
- Over the hotbar: the DNA strand (`Fine.strand`), lit as far as the next level is reached. What was just gained shines
  first, and a new level lights all of it once. Left of the hotbar: your own face, your level and the DNA to spend (moves
  left when the offhand slot shows).
- Right of the hotbar: the stance (V) in a ring, then a thin square for each ability you have, with its key under it, or for
  each of the four displays (moves right for the offhand slot or the hotbar attack indicator). An ability your body lacks
  isn't there. The one a wish asks for beats in gold. What doesn't fit goes in a second row above.
- Down the right edge: the stage's goal with a thin line, then the next chore, each with its count in gold. They go under
  effect icons and toasts, and step aside for a befriending, a performance and any open screen.
- Over the hotbar for a moment: an instinct prompt, its key drawn as a key.
- Over the hotbar: your own body, which is your health, hunger, armour and air (`docs/body-bar.md`). With it off, Minecraft's own, and a diet icon beside the hunger bar
  (survival only).
- Over your body, only while a planet's hazard is reaching you or wearing off (`client/HazardHud.java`): ten marks of
  what it takes from your body (breath, water, inner fire, shell, sight), how it feels for a moment beside them, and from
  halfway the seconds left. The hazard also closes in from the edge of the screen (`hazardEdges` in the client config).
  The rules are in `core/voyage/HazardSense.java`, the art in `tools/art/make_hazards.py`.
- Top centre while a wild creature makes up its mind about you, under any boss bars: the two of you, live, with its mood ([Befriending](befriending.md)).

### The top middle

One thing at a time has the top middle of the screen, and the rest wait with all of their time left. `core/moment/Turn` has the order: a staged scene, an open
screen, a song, a befriending, a large title, the recap of a stage, the card after a scene, the founding card, a ship's keys, a fight with a red bar, an empire's call. `client/Turns` knows who wants it. Anything new that
shows there gets a place in `Turn`, asks `Turns.may` before it draws or counts its time, and starts at `Hud.cardTop()`.

- **Boss bars and dangers never wait.** They have the top, and what has its turn goes under them.
- While there is a card or a ship's keys to read, news, a new level and a new friend's Swap wait too. On a screen narrower than 640 GUI pixels the pack
  and the goals also step aside for a card.
- **A talk that somebody else begins** (`Turns.talk`) waits until the player has closed what they have open, and a line says who waits. The answer to a
  press in a talk, on the map or in the party's screen opens at once.
- **An empire's call** comes last: it waits for a siege, a raid or a boss too. The goals of the space stage also step aside for those and for a scene.
- **Large words** (a title and the line under it) are Minecraft's own while they fit. Otherwise `client/Titles` draws them: the line under in several, and all
  of it smaller or higher, over the chat and left of the pop-ups (`core/text/TitleFit`).
- **The recap of a stage** waits while they fly a ship under a sky, so that a launch is seen.
- Words over the hotbar (a prompt, what a mood means) go above the action bar's line (`Hud.overLine`).
- Founding a tribe or a town puts the social stance away, as in that stance any wild creature near by begins a befriending.
- Naming a new friend waits up to a minute for a scene, a fight or a screen to be over.

## Vanilla menus (and other mods' menus)

`client/MenuSkin.java` carries the title screen's look into every other menu without replacing any screen. Vanilla
widget sprites are redrawn under `assets/minecraft/textures/gui` (buttons, sliders, text fields, tabs, scroll bars,
list rules), and the mixins in `dev.primordia.neoforge.mixin` give default-coloured labels maroon or ink lettering
and each screen's main action ("Done", "Back to Game", "Play Selected World") a gold face. Each kind of screen has
its own backdrop and header: settings get the tribe camp and a centred gold tab, lists (worlds, servers, packs,
languages) get the planet, a panel on the left and a teal tab, and in-game menus get the dimmed game, a compact panel
and the Star Core crest. Art comes from `tools/art/make_title_screen.py`; `-Pshots=menus` screenshots them.

## Animated bars

Every HUD bar that shows a changing value draws through `HudAnim` (client) and `core.anim.Eased`, so they all move the
same way: a gain shows as a pale segment out to the new value and the bar fills into it; a loss drops the bar at once
and leaves a reddish trail that holds for 0.4 s, then drains; a milestone (a level, a finished goal) glows for 0.7 s.

```java
Eased hp = HudAnim.of("hp:" + entityId, health / maxHealth);   // a stable id per bar
HudAnim.fill(g, x, y, w, h, hp, colour);                        // plain fill, or Tidepool.gauge(..., hp, ...)
HudAnim.flash("dna");                                           // milestone glow
HudAnim.reset("dna");                                           // next value snaps (a new level starts empty)
```

Anything drawn over the whole view, such as the dark edge under a roof at night, goes through `core.anim.Ebb` as well: a
bar may drop at once, but an edge that did would blink out, so it fades.

## Pop-ups (toasts)

Send them with `Notify.Toast`, `Notify.event` or `Notify.alert`, never as vanilla toasts. Each is a few words and a small
round picture on a soft shade with no edges (`client/ui/PopUp`), which fades in and out in its place:

| Rank (`core/text/Notice`) | From | Where | Stays |
|---|---|---|---|
| News | `Notify.event`: the message alone, without the group's name | right edge, under the goals | from 4 s |
| Find | `Notify.Toast` | right edge, under the goals | from 6 s |
| New level | the group `evolution_level` | over the DNA strand | from 6 s |
| Danger | `Notify.alert`, `.alert()`, a battle's own news | top middle, one at a time | from 9 s |

The picture is who or what it is about: a face, a part or an item in the ring faces have everywhere, with horns for an enemy. A danger that counts down
has a thin bar that empties. Longer words
stay longer. At most three stand on the right (`core/text/PopUps`); a find takes the place of news, and the rest show as "2 more in your Journal". One of a
group that still shows is replaced in place with a count. Nothing but danger shows, or runs out, during a battle, a befriending, a song, a staged scene or
under an open screen. Minecraft's recipe and advancement pop-ups come the same way; its tutorial hints and other mods' pop-ups stay as they are.

```java
Notify.Toast.of("parts_found").title("progress.toast.parts_found").detail(name).icon(item).part(partId).send(player);
Notify.event(owner, "pack", creature.genome(), "entity.creature_entity.has_grown_up", name);   // its face is in the ring
Notify.Toast.of("alert.raid").title(…).icon(totem).about(raiders).arrives(ticks).alert().send(chief); // with a bar that empties
```

Without a body, a part or an icon there is no picture, only the words. A new level never has one.

## Status over a creature's head

Anything that can stop a creature working sets a reason on its `StatusBoard` (`core/companion/StatusBoard.java`)
through `CreatureEntity.setStatus` / `clearStatus`. Only the most urgent reason syncs, and `HutStakePreview` draws it
over the creature: an icon (the item a builder needs, food for a hungry tribe), a red `!` for blocking reasons or an
amber one for pending ones, and the words up close. Today's reasons: `NEEDS_ITEM` (builders), `CANT_REACH` (set by
`Unstick` while it rests after giving up), `HUNGRY` (set at the tribe's dusk meal). Add a new reason to the enum with
its priority and a `primordia.status.<reason>` lang key; never draw a second marker of your own.

## The look-at label

`client/LookCard`, in the thin style: over the head of the creature the crosshair rests on stand its name, a thin health line and one line of what
matters most (what it is to you or what it is doing, and its Might). More lines come only for what can't wait: why it isn't working, how you and your
pack compare with a boss, what wins a rival over. Shift (sneak on a controller) opens the rest beside it; a hint says so until the player has done it
once (`lookMoreKnown` in the client config). The name is teal for your own, warm red for an alpha, apex, giant or an enemy, gold for a tribe's or a city's.
Mod blocks get their name, and a Nest its level, residents and food (`network/LookNest`). `core/anim/LabelSpot` keeps it whole on the screen and off the
crosshair, and `core/anim/LookFocus` fades it. A creature with a label shows no name tag, and the label
gives way to the picture of a befriending. Over an apex whose bar is up it shows for 4 seconds of looking, once, and after that only with Shift
(`core/anim/FirstLook`): the bar has its name and health, and nobody needs to be told at every look that they are outmatched. `./gradlew runClient -Pshots=hud` takes pictures.

## Tooltips

Write item tooltips with `util/Tooltips`: `headline` (gold, what this stack is), `summary` (grey, what it does, one or
two lines), `more` / `moreItem` (only with Shift held), then `done()`, which adds "Hold Shift for more" when something
was held back. Lines wrap at 42 characters. Keep the summary short enough that most players never need Shift.

## Idle voices

Creatures' own idle calls go through `Voices.chatter`, which lets at most three call within 16 blocks in four seconds
(`core/voice/Crowd.java`). Calls with a reason (a tribe's talk, a celebration, pain, a roar) use `Voices.say` and
always play.

## Round 2 polish

- **Runs of updates glide.** `Eased` times gains that come within 3 s of each other and moves the bar at the run's
  speed, so a hut going up or a synced timer glides instead of stepping. Nothing to do at call sites.
- **Previews.** `HudAnim.preview(...)` pulses the part of a bar an action would add (the rapport bar while you hold
  the food a creature wants). Use `Eased.pulse(now)` for any other "this is what you'd get" hint, so they all pulse
  together.
- **The look card asks the server.** `LookQueryPayload` (client → server, rate-limited) returns tribe, owner name and
  job for the creature being looked at. Add new server-only facts there, not to synced entity data.
- **Sizes settle.** `core/anim/Settle` grows a card at once and shrinks it only after half a second.
- **Narration.** The look-at label and new pop-ups are read by the vanilla narrator through `core/text/Narration`, which
  skips repeats and bursts.

## The Journal

`client/JournalScreen` is a full screen, not a panel, and nothing in it opens a second menu.

- **Picture:** `client/JournalScene` puts what is picked into an `EditorStage` scene. Only one stage may be open at a time, as
  its textures have fixed names, so it closes the old one first.
- **Words:** one row along the bottom, You, Species, Parts, Guide, Story, Town, Rulers and Space (`Word`). Town, Rulers and Space show only once
  there is something in them. A word with several kinds of things on its shelf switches between them with small words above it.
- **Shelf:** one row of tiles. Left and Right move along it.
- **Groups:** what there is to say about the picked thing stands beside the picture, never on a sheet over it. At the top left
  one big line with its bar (the goal, the bond, the standing), a line or two under it, then small groups (`JournalGroup`) down
  the left and right. A group shows its first `brief` lines and a ">" when there is more; pressing its heading opens all of it in
  the same column, and the wheel or Page Up and Down move it. New things to say are a group or a line in one, with the most
  useful first; the screen drops lines from the longest group when a window is short. In a small window the groups are a row of
  words with one open.
- **Guide:** a lesson is acted out with short captions. Read it all brings its words, one paragraph at a time. A lesson with no
  scene is read straight away.
- **Search:** typing anywhere looks through every page. Esc goes back.
- **Your past** (the Story's first tile, `headPast` and `drawCord`): each finished stage is a round face on one cord, ringed in its path's colour and gold when it
  is looked at, with the player now at the end. The picture is where that life was lived (the sea floor, a Nest, a camp, a town), with the body it had. Beside it stands
  everything the stage gave, by whether it stays, works now, is over or is to come (`core/lineage/YourPast`; the rules of each gift are in their own classes).
- **Pictures:** `./gradlew runClient -Pshots=journal` (`JournalShots`) goes through every kind of page, some with a group open, at three sizes, then
  clicks about at random and logs what throws.

## The hall of the bargaining table

`client/editor/Hall` is a lamplit room with a table and two bodies sat at it, drawn on an `EditorStage` behind `client/BargainScreen` and `client/CityOfferScreen`.
`lay` puts things on the table, and `offers` piles of coins in place of the scales; the balance tips the scales and moves the ruler. Words lie straight on the picture, with one short list open at most.
