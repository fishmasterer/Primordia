package dev.primordia.neoforge.client;

import com.mojang.blaze3d.platform.NativeImage;
import dev.primordia.core.civ.rival.AtlasLand;
import dev.primordia.core.civ.rival.AtlasPainter;
import dev.primordia.core.civ.rival.AtlasView;
import dev.primordia.neoforge.client.ui.CityBar;
import dev.primordia.neoforge.client.ui.Theme;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.client.ui.TidepoolButton;
import dev.primordia.neoforge.network.OpenAtlasPayload;
import dev.primordia.core.civ.hero.Duty;
import dev.primordia.neoforge.network.HeroActionPayload;
import dev.primordia.neoforge.network.WarMapPayload;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FastColor;
import net.neoforged.neoforge.network.PacketDistributor;

import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * The Atlas: a painted map of the town's world, north up. Land the town's members have explored is drawn in colour
 * ({@link AtlasPainter}), the rest is blank paper; drag to move, scroll to zoom. It shows everything and orders
 * nothing. Rumoured cities are rings with a name; met ones a picture by size, edged by their mood; click one for its
 * card, where every number has its reason beside it.
 */
public class AtlasScreen extends Screen {
    private static final Theme T = Theme.CIV;
    private static final int W = 400, H = 226, CARD_W = 134, KEY_W = 124, TAB_W = 34;
    private static final int GOLD = 0xFFC9A227, WAR = 0xFFB03A3A, ALLIED = 0xFF3E8E4E, NEUTRAL = 0xFF6B6B6B, INK = AtlasPainter.INK,
            CREAM = AtlasPainter.CREAM, PALE = 0xFFB9AC8C, RUMOUR = 0xFF6E604A;
    /** The closest zoom, blocks to a pixel, and how much one step of the wheel changes it. */
    private static final double CLOSEST = 1.5, STEP = 1.35;
    private static final ResourceLocation PAINTED = ResourceLocation.fromNamespaceAndPath(dev.primordia.neoforge.Primordia.MODID, "atlas_painted");

    private OpenAtlasPayload atlas;
    private int selected = -1;
    private boolean trade, key, war;
    /** A plan being pinned: choosing its place, then writing it at (pinX, pinZ). */
    private boolean placing, writing;
    private int pinX, pinZ;
    /** The captain a place is chosen for instead of a plan. {@code waiting} is one for whom the map is on its way. */
    @Nullable private UUID captain;
    @Nullable private static UUID waiting;
    private EditBox plan;
    private TidepoolButton pinIt, notNow;
    private String draft = "";
    /** The rows of the war list as they were drawn: where each is on the map, the plan its cross takes down (-1: none), and the captain it asks for a duty. */
    private record Row(Tidepool.Rect at, int x, int z, int unpin, @Nullable UUID hero) {
        Row(Tidepool.Rect at, int x, int z, int unpin) {
            this(at, x, z, unpin, null);
        }
    }
    private final List<Row> rows = new ArrayList<>();
    private int scroll, contentH, cardScroll, cardH;
    /** What is on show; fitted to the marks when the Atlas opens. */
    private double scale, viewX, viewZ, widest;
    private boolean dirty = true;
    private DynamicTexture painted;
    /** Where a press on the map began, and whether it has become a drag. */
    private boolean pressed, dragged;
    private double pressX, pressY;
    /** Writes to the chosen city: gifts, words and tribute, once you have met it. */
    private TidepoolButton write;
    /** Plans a raid on the chosen city at dawn. */
    private TidepoolButton raid;

    public AtlasScreen(OpenAtlasPayload atlas) {
        super(Component.literal("Atlas"));
        this.atlas = atlas;
        fit();
        if (atlas.onWar()) war(true);
    }

    static void open(OpenAtlasPayload msg) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof AtlasScreen s) {
            s.atlas = msg;
            if (s.selected >= msg.cities().size()) s.selected = -1;
            s.dirty = true;
            if (msg.onWar()) s.war(true);
        } else mc.setScreen(new AtlasScreen(msg));
        if (waiting != null && mc.screen instanceof AtlasScreen s) s.placeFor(waiting);
        waiting = null;
    }

    /** Opens the war map to choose a spot for a captain to guard. */
    static void openPlacing(UUID hero) {
        waiting = hero;
        PacketDistributor.sendToServer(new WarMapPayload(WarMapPayload.AGAIN, 0, 0, ""));
    }

    /** The next click on the map is where a captain is to stand guard. */
    void placeFor(UUID hero) {
        captain = hero;
        placing = true;
        selected = -1;
        key = false;
    }

    private Tidepool.Rect frame() {
        return Tidepool.frame(width, height, W, H);
    }

    private static final int MAP_W = W - 16, MAP_H = H - 30;

    private Tidepool.Rect map() {
        Tidepool.Rect f = frame();
        return new Tidepool.Rect(f.x() + 8, f.y() + 22, Math.min(MAP_W, f.w() - 16), Math.min(MAP_H, f.h() - 30));
    }

    /** The chosen city's card, over the map's right side. */
    private Tidepool.Rect card() {
        Tidepool.Rect m = map();
        return new Tidepool.Rect(m.right() - CARD_W - 4, m.y() + 4, CARD_W, m.h() - 8);
    }

    private Tidepool.Rect keyCard() {
        Tidepool.Rect m = map();
        return new Tidepool.Rect(m.right() - KEY_W - 4, m.y() + 4, KEY_W, m.h() - 8);
    }

    private boolean picked() {
        return selected >= 0 && selected < atlas.cities().size();
    }

    /** The map's right edge that nothing covers. */
    private int clearRight() {
        return picked() || war && !key ? card().x() : key ? keyCard().x() : map().right();
    }

    /** Shows every city, town and the Hall; your own spot doesn't stretch it. */
    private void fit() {
        double x0 = atlas.hallX() - 200, x1 = atlas.hallX() + 200, z0 = atlas.hallZ() - 160, z1 = atlas.hallZ() + 160;
        List<int[]> at = new ArrayList<>();
        for (var c : atlas.cities()) at.add(new int[]{c.x(), c.z()});
        for (var t : atlas.towns()) at.add(new int[]{t.x(), t.z()});
        for (int[] p : at) {
            x0 = Math.min(x0, p[0]);
            x1 = Math.max(x1, p[0]);
            z0 = Math.min(z0, p[1]);
            z1 = Math.max(z1, p[1]);
        }
        scale = Math.max(CLOSEST, Math.max((x1 - x0) / (MAP_W - 70), (z1 - z0) / (MAP_H - 50)));
        widest = scale * 1.6; // room for a card beside everything
        viewX = (x0 + x1) / 2;
        viewZ = (z0 + z1) / 2;
    }

    /** Turns the War page on or off, and moves the map clear of its list. */
    private void war(boolean on) {
        if (war == on) return;
        war = on;
        key = placing = writing = false;
        cardScroll = 0;
        fit();
        if (on) {
            scale = widest;
            viewX += (CARD_W + 4) / 2.0 * scale;
        }
        dirty = true;
    }

    private AtlasPainter.View view() {
        Tidepool.Rect m = map();
        return new AtlasPainter.View(m.w(), m.h(), scale, viewX, viewZ);
    }

    private int sx(int x) { return map().x() + view().px(x); }

    private int sy(int z) { return map().y() + view().py(z); }

    /** Zooms, keeping the spot under (mx, my) where it is. */
    private void zoom(double by, double mx, double my) {
        Tidepool.Rect m = map();
        AtlasPainter.View v = view();
        double next = Math.max(CLOSEST, Math.min(widest, scale * by));
        double bx = v.bx(mx - m.x()), bz = v.bz(my - m.y());
        viewX = bx - (mx - m.x() - m.w() / 2.0) * next;
        viewZ = bz - (my - m.y() - m.h() / 2.0) * next;
        scale = next;
        keepNear();
    }

    /** The view never leaves the town's part of the world behind. */
    private void keepNear() {
        double r = atlas.radius();
        viewX = Math.max(atlas.hallX() - r, Math.min(atlas.hallX() + r, viewX));
        viewZ = Math.max(atlas.hallZ() - r, Math.min(atlas.hallZ() + r, viewZ));
        dirty = true;
    }

    @Override
    protected void init() {
        this.font = Tidepool.font();
        Tidepool.Rect s = card();
        write = addRenderableWidget(TidepoolButton.of(Tidepool.tr("atlas.write"), b -> {
            if (!picked()) return;
            var c = atlas.cities().get(selected);
            net.neoforged.neoforge.network.PacketDistributor.sendToServer(new dev.primordia.neoforge.network.CityTalkActionPayload(
                    dev.primordia.neoforge.civ.rival.CityTalk.LETTER, dev.primordia.neoforge.civ.rival.CityTalk.to(c.x(), c.z())));
        }, s.x() + 6, s.bottom() - 24, s.w() - 12).theme(T));
        write.visible = false;
        raid = addRenderableWidget(TidepoolButton.of(Tidepool.tr("atlas.raid"), b -> {
            if (!picked()) return;
            var c = atlas.cities().get(selected);
            net.neoforged.neoforge.network.PacketDistributor.sendToServer(new dev.primordia.neoforge.network.CityTalkActionPayload(
                    dev.primordia.neoforge.civ.rival.CityTalk.LETTER, dev.primordia.neoforge.civ.rival.CityTalk.raid(c.x(), c.z())));
        }, s.x() + 6, s.bottom() - 44, s.w() - 12).theme(T));
        raid.visible = false;
        plan = addRenderableWidget(new EditBox(font, s.x() + 6, s.y() + 34, s.w() - 12, 14, Component.literal(Tidepool.tr("atlas.war.plan"))));
        plan.setMaxLength(dev.primordia.core.civ.rival.WarMap.TEXT);
        plan.setHint(Component.literal(Tidepool.tr("atlas.war.hint")));
        plan.setValue(draft);
        plan.setResponder(t -> draft = t);
        pinIt = addRenderableWidget(TidepoolButton.of(Tidepool.tr("atlas.war.pin"), b -> pin(), s.x() + 6, s.y() + 54, 58).theme(T));
        notNow = addRenderableWidget(TidepoolButton.of(Tidepool.tr("atlas.war.cancel"), b -> writing(false), s.x() + 68, s.y() + 54, 58).theme(T));
        writing(writing);
        dirty = true;
    }

    private void writing(boolean on) {
        writing = on;
        plan.visible = plan.active = pinIt.visible = pinIt.active = notNow.visible = notNow.active = on;
        plan.setFocused(on);
        setFocused(on ? plan : null);
        if (!on) plan.setValue("");
    }

    private void pin() {
        if (plan.getValue().isBlank()) return;
        PacketDistributor.sendToServer(new WarMapPayload(WarMapPayload.PIN, pinX, pinZ, plan.getValue()));
        writing(false);
    }

    @Override
    public boolean keyPressed(int code, int scan, int mods) {
        if (writing && (code == org.lwjgl.glfw.GLFW.GLFW_KEY_ENTER || code == org.lwjgl.glfw.GLFW.GLFW_KEY_KP_ENTER)) {
            pin();
            return true;
        }
        if (code == org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE && (writing || placing)) {
            placing = false;
            captain = null;
            writing(false);
            return true;
        }
        return super.keyPressed(code, scan, mods);
    }

    @Override
    public void removed() {
        if (painted != null) Minecraft.getInstance().getTextureManager().release(PAINTED);
        painted = null;
        super.removed();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        Tidepool.scrim(g, width, height);
    }

    // ---- painting ---------------------------------------------------------------------------------------------

    /** Paints the map again if the view or the news changed since the last frame. */
    private void repaint() {
        Tidepool.Rect m = map();
        NativeImage image = painted == null ? null : painted.getPixels();
        if (image == null || image.getWidth() != m.w() || image.getHeight() != m.h()) {
            painted = new DynamicTexture(m.w(), m.h(), false);
            Minecraft.getInstance().getTextureManager().register(PAINTED, painted);
            image = painted.getPixels();
            dirty = true;
        }
        if (!dirty) return;
        dirty = false;
        List<AtlasPainter.Way> ways = new ArrayList<>();
        for (var r : atlas.roads()) ways.add(new AtlasPainter.Way(r.xs(), r.zs(), r.paved(), r.red()));
        int[] px = AtlasPainter.paint(view(), atlas.land(), atlas.realms(), ways, marks());
        for (int i = 0; i < px.length; i++) image.setPixelRGBA(i % m.w(), i / m.w(), FastColor.ABGR32.fromArgb32(px[i]));
        painted.upload();
    }

    private static boolean castle(OpenAtlasPayload.TribeMark t) {
        return t.kind().equals(dev.primordia.core.civ.rival.AtlasView.CASTLE);
    }

    /** Every picture on the map, the ones that matter most last, so they lie on top. */
    private List<AtlasPainter.Mark> marks() {
        List<AtlasPainter.Mark> out = new ArrayList<>();
        if (!war) lesser(out);
        for (var t : atlas.towns()) out.add(new AtlasPainter.Mark("hall", t.x(), t.z(), 0, stance(t.stance())));
        for (var t : atlas.tribes()) if (castle(t)) out.add(new AtlasPainter.Mark("castle", t.x(), t.z(), t.colour(), CREAM));
        for (var c : atlas.cities()) {
            if (!c.met()) out.add(new AtlasPainter.Mark("rumour", c.x(), c.z(), onPaper(c.colour()), CREAM));
            else out.add(new AtlasPainter.Mark(picture(c.size()), c.x(), c.z(), c.colour(), edge(c)));
        }
        out.add(new AtlasPainter.Mark("hall", atlas.hallX(), atlas.hallZ(), 0, CREAM));
        if (!war) for (var w : atlas.wrecks()) {
            int[] at = wreckAt(w);
            out.add(new AtlasPainter.Mark("wreck", at[0], at[1], 0xB0703C, CREAM));
        }
        if (war) {
            for (var d : atlas.war().due()) out.add(new AtlasPainter.Mark("due", d.x() + (int) (9 * scale), d.z() - (int) (7 * scale), WAR, CREAM));
            for (var f : atlas.war().members()) out.add(new AtlasPainter.Mark("member", f.x(), f.z(), ALLIED, CREAM));
            for (var b : bands()) out.add(new AtlasPainter.Mark("band", b.x(), b.z(), PartyKit.NAVY, CREAM));
            for (var p : atlas.war().pins()) out.add(new AtlasPainter.Mark("pin", p.x(), p.z(), GOLD, CREAM));
        }
        return out;
    }

    /** The parties that heroes lead; a player's own is where the player is. */
    private List<OpenAtlasPayload.Band> bands() {
        return war ? atlas.war().bands().stream().filter(b -> !b.task().isEmpty()).toList() : List.of();
    }

    /** Where a wreck's wheel stands: beside the Hall where it lies so near home that the Hall's picture would be under it. */
    private int[] wreckAt(OpenAtlasPayload.Wreck w) {
        int near = (int) (11 * scale), dx = w.x() - atlas.hallX(), dz = w.z() - atlas.hallZ();
        if (Math.abs(dx) >= near || Math.abs(dz) >= near) return new int[]{w.x(), w.z()};
        return new int[]{atlas.hallX() + (dx < 0 ? -near : near), w.z()};
    }

    /** What the War page leaves out. */
    private void lesser(List<AtlasPainter.Mark> out) {
        for (var n : atlas.nodes()) out.add(new AtlasPainter.Mark("node", n.x(), n.z(), 0, CREAM));
        for (var p : atlas.posts()) out.add(new AtlasPainter.Mark("post", p.x(), p.z(), p.daysLeft() > 0 ? 0xE6BC3C : 0x9A9A92, CREAM));
        for (var r : atlas.roads()) if (r.stopped()) out.add(new AtlasPainter.Mark("stop", r.stopX(), r.stopZ(), WAR, CREAM));
        for (var w : atlas.springs()) out.add(new AtlasPainter.Mark(w.cave().isEmpty() ? "spring" : "spring_" + w.cave(), w.x(), w.z(),
                switch (w.state()) { case "yours" -> 0x58B068; case "free" -> 0xBFE6E8; case "eyed" -> 0xE0B030; default -> 0xC84848; }, CREAM));
        for (var t : atlas.tribes()) if (!castle(t)) out.add(new AtlasPainter.Mark("tent", t.x(), t.z(), t.colour(), tribeEdge(t.kind())));
    }

    private static String picture(String size) {
        return size.equals("city") || size.equals("town") ? size : "village";
    }

    /** Held cities wear their path's colour (docs/glossary.md), joined and chartered ones gold; the rest their mood's. */
    private static int edge(OpenAtlasPayload.City c) {
        if (c.held().isEmpty()) return dev.primordia.core.social.Reputation.band(c.relation()).colour;
        var path = dev.primordia.core.civ.rival.HeldKind.byId(c.held()).map(dev.primordia.core.lineage.Path::of).orElse(dev.primordia.core.lineage.Path.NONE);
        return path.hasIcon() ? path.colour : GOLD;
    }

    /** A city's colour, darkened if it is too pale to show on blank paper. */
    private static int onPaper(int c) {
        int light = ((c >> 16 & 255) * 3 + (c >> 8 & 255) * 6 + (c & 255)) / 10;
        if (light <= 150) return c & 0xFFFFFF;
        return (c >> 16 & 255) * 140 / light << 16 | (c >> 8 & 255) * 140 / light << 8 | (c & 255) * 140 / light;
    }

    private static int stance(String stance) {
        return switch (stance) { case "war" -> WAR; case "allied" -> ALLIED; default -> NEUTRAL; };
    }

    private int ring(OpenAtlasPayload.City c) {
        return Math.max(7, (int) Math.round(c.ring() / 2.0 / scale));
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        renderBackground(g, mouseX, mouseY, partialTick);
        Tidepool.Rect f = frame(), m = map();
        write.visible = !trade && !writing && picked() && atlas.cities().get(selected).met() && atlas.cities().get(selected).held().isEmpty();
        raid.visible = write.visible;
        T.panel(g, f);
        T.titlePlate(g, font, Tidepool.tr("atlas.title", atlas.town()), f.cx(), f.y() + 4);
        tabs(g, mouseX, mouseY);
        if (trade) {
            renderTrade(g, mouseX, mouseY);
            return;
        }
        repaint();
        g.fill(m.x() - 1, m.y() - 1, m.right() + 1, m.bottom() + 1, INK);
        g.blit(PAINTED, m.x(), m.y(), 0, 0, m.w(), m.h(), m.w(), m.h());
        g.enableScissor(m.x(), m.y(), m.right(), m.bottom());
        for (int i = 0; i < atlas.cities().size(); i++) {
            var c = atlas.cities().get(i);
            if (!c.met()) ring(g, sx(c.x()), sy(c.z()), ring(c), 0xFF000000 | onPaper(c.colour()), true);
            if (i == selected) {
                int r = c.met() ? 12 : ring(c) + 2;
                ring(g, sx(c.x()), sy(c.z()), r, 0xFFFFFFFF, false);
                ring(g, sx(c.x()), sy(c.z()), r + 1, INK, false);
            }
        }
        names(g, m);
        you(g, m);
        compass(g, m);
        g.disableScissor();
        if (writing) renderPlan(g, card());
        else if (picked()) renderCard(g, card());
        else if (key) renderKey(g, keyCard());
        else if (war) renderWar(g, card(), mouseX, mouseY);
        for (int i = 0; i < tools(); i++) {
            Tidepool.Rect b = tool(i);
            boolean on = b.contains(mouseX, mouseY) || i == 2 && key && !picked() || i == 3 && placing;
            g.fill(b.x(), b.y(), b.right(), b.bottom(), INK);
            g.fill(b.x() + 1, b.y() + 1, b.right() - 1, b.bottom() - 1, on ? GOLD : 0xFFF3E3B8);
            String s = TOOLS[i];
            g.drawString(font, s, b.cx() - font.width(s) / 2, b.y() + 3, INK, false);
        }
        write.render(g, mouseX, mouseY, partialTick);
        raid.render(g, mouseX, mouseY, partialTick);
        for (var w : List.of(plan, pinIt, notNow)) w.render(g, mouseX, mouseY, partialTick);
        if (!dragged) tooltip(g, m, mouseX, mouseY);
    }

    private static final String[] TOOLS = {"+", "-", "?", "!"};

    /** The War page has one more: pin a plan. */
    private int tools() { return war ? 4 : 3; }

    /** Zoom in, zoom out and the key, down the map's clear right edge. */
    private Tidepool.Rect tool(int i) {
        return new Tidepool.Rect(clearRight() - 17, map().bottom() - 2 - (tools() - i) * 15, 13, 13);
    }

    /** Names in ink with a paper edge, so they read on any land; each finds a row clear of the others and of the small marks. */
    private void names(GuiGraphics g, Tidepool.Rect m) {
        List<int[]> taken = new ArrayList<>();
        if (!war) {
            for (var t : atlas.tribes()) taken.add(box(t.x(), t.z(), 4));
            for (var w : atlas.springs()) taken.add(box(w.x(), w.z(), 4));
        }
        for (var c : atlas.cities()) taken.add(box(c.x(), c.z(), 5));
        taken.add(box(atlas.hallX(), atlas.hallZ(), 6));
        name(g, m, taken, atlas.town(), atlas.hallX(), atlas.hallZ(), 7, T.cardHead());
        if (picked()) {
            var c = atlas.cities().get(selected);
            name(g, m, taken, c.name(), c.x(), c.z(), 14, INK);
        }
        for (int i = 0; i < atlas.cities().size(); i++) {
            var c = atlas.cities().get(i);
            if (i != selected) name(g, m, taken, c.name(), c.x(), c.z(), c.met() ? 7 : ring(c) + 1, c.met() ? INK : RUMOUR);
        }
        for (var t : atlas.towns()) name(g, m, taken, t.name(), t.x(), t.z(), 7, stance(t.stance()));
        if (!war) return;
        for (var p : atlas.war().pins()) name(g, m, taken, font.plainSubstrByWidth(p.text(), 90), p.x(), p.z(), 5, T.cardHead());
        for (var f : atlas.war().members()) name(g, m, taken, f.name(), f.x(), f.z(), 5, ALLIED);
        for (var b : bands()) name(g, m, taken, b.name(), b.x(), b.z(), 5, PartyKit.NAVY);
    }

    private int[] box(int x, int z, int r) {
        return new int[]{sx(x) - r, sy(z) - r, sx(x) + r + 1, sy(z) + r + 1};
    }

    private void name(GuiGraphics g, Tidepool.Rect m, List<int[]> taken, String name, int bx, int bz, int off, int colour) {
        int x = sx(bx), y = sy(bz), right = clearRight();
        if (x < m.x() - 8 || x > right + 4 || y < m.y() - 8 || y > m.bottom() + 8) return;
        int w = font.width(name), lh = font.lineHeight;
        int lx = Math.max(m.x() + 3, Math.min(x - w / 2, right - 3 - w));
        int ly = y + off;
        for (int at : new int[]{y + off, y - off - lh, y + off + lh, y - off - 2 * lh}) {
            boolean clear = at >= m.y() + 2 && at + lh <= m.bottom() - 1;
            for (int[] r : taken) if (lx < r[2] && lx + w > r[0] && at < r[3] && at + lh > r[1]) { clear = false; break; }
            if (clear) { ly = at; break; }
        }
        taken.add(new int[]{lx, ly, lx + w, ly + lh});
        halo(g, name, lx, ly, colour);
    }

    private void halo(GuiGraphics g, String s, int x, int y, int colour) {
        for (int dy = -1; dy <= 1; dy++) for (int dx = -1; dx <= 1; dx++) if (dx != 0 || dy != 0) g.drawString(font, s, x + dx, y + dy, CREAM, false);
        g.drawString(font, s, x, y, colour, false);
    }

    /** You: a red arrow the way you face, held at the edge when you are off the map. */
    private void you(GuiGraphics g, Tidepool.Rect m) {
        int x = Math.max(m.x() + 6, Math.min(clearRight() - 6, sx(atlas.youX()))), y = Math.max(m.y() + 6, Math.min(m.bottom() - 6, sy(atlas.youZ())));
        double a = Math.toRadians(atlas.youYaw() + 90), c = Math.cos(a), s = Math.sin(a);
        for (int pass = 0; pass < 2; pass++)
            for (int j = -7; j <= 7; j++)
                for (int i = -7; i <= 7; i++) {
                    double along = i * c + j * s, side = Math.abs(-i * s + j * c), grow = pass == 0 ? 1.3 : 0;
                    // A dart: a point ahead, two tails behind, a notch between them.
                    if (along <= 5 + grow && along >= -4 - grow && side <= (5 - along) * 0.42 + grow && !(along < -1.5 - grow && side < (-1.5 - along) * 0.9 - grow))
                        g.fill(x + i, y + j, x + i + 1, y + j + 1, pass == 0 ? 0xFFFFFFFF : 0xFFD83030);
                }
    }

    private void compass(GuiGraphics g, Tidepool.Rect m) {
        int x = m.x() + 13, y = m.y() + 25;
        for (int k = 0; k < 9; k++) {
            g.fill(x - k / 3, y - 9 + k, x + k / 3 + 1, y - 8 + k, WAR);
            g.fill(x - (2 - k / 3), y + k, x + 3 - k / 3, y + k + 1, T.cardMuted());
        }
        String n = Tidepool.tr("atlas.north");
        halo(g, n, x - font.width(n) / 2 + 1, y - 19, INK);
        int blocks = 50;
        for (int q : new int[]{100, 200, 400, 1000, 2000}) if (blocks / scale < 28) blocks = q;
        int len = (int) Math.round(blocks / scale), bx = m.x() + 8, by = m.bottom() - 9;
        g.fill(bx - 1, by - 1, bx + len + 1, by + 3, INK);
        g.fill(bx, by, bx + len / 2, by + 2, CREAM);
        g.fill(bx + len / 2, by, bx + len, by + 2, WAR);
        halo(g, Tidepool.tr("atlas.blocks", blocks), bx, by - 12, INK);
    }

    private static void ring(GuiGraphics g, int cx, int cy, int r, int colour, boolean dashed) {
        int steps = Math.max(24, r * 6);
        for (int i = 0; i < steps; i++) {
            if (dashed && i * 24 / steps % 2 == 1) continue;
            double a = i * Math.PI * 2 / steps;
            int x = cx + (int) Math.round(Math.cos(a) * r), y = cy + (int) Math.round(Math.sin(a) * r);
            g.fill(x, y, x + 1, y + 1, colour);
        }
    }

    // ---- what is under the pointer ------------------------------------------------------------------------------

    /** The city under a spot on the screen, or -1. */
    private int cityAt(double mx, double my) {
        int best = -1;
        double bestD = 1;
        for (int i = 0; i < atlas.cities().size(); i++) {
            var c = atlas.cities().get(i);
            double d = Math.hypot(mx - sx(c.x()), my - sy(c.z())) / (c.met() ? 9 : ring(c) + 1);
            if (d <= bestD) { best = i; bestD = d; }
        }
        return best;
    }

    /** Whether a spot is bare map: inside it, and not under a card or a tool. */
    private boolean onMap(double mx, double my) {
        if (!map().contains(mx, my) || mx >= clearRight()) return false;
        for (int i = 0; i < tools(); i++) if (tool(i).contains(mx, my)) return false;
        return true;
    }

    private boolean over(int x, int z, int r, int mouseX, int mouseY) {
        return Math.abs(mouseX - sx(x)) <= r && Math.abs(mouseY - sy(z)) <= r;
    }

    private void tooltip(GuiGraphics g, Tidepool.Rect m, int mouseX, int mouseY) {
        List<String> tip = new ArrayList<>();
        if (picked() && faceAt != null && faceAt.contains(mouseX, mouseY)) tip.addAll(atlas.cities().get(selected).feeling());
        else if (picked() && barAt != null && barAt.contains(mouseX, mouseY)) tip.addAll(atlas.cities().get(selected).progress());
        for (int i = 0; i < 2; i++) if (tool(i).contains(mouseX, mouseY)) tip.add(Tidepool.tr(i == 0 ? "atlas.zoom_in" : "atlas.zoom_out"));
        if (tool(2).contains(mouseX, mouseY)) tip.add(Tidepool.tr("atlas.key"));
        if (war && tool(3).contains(mouseX, mouseY)) tip.add(Tidepool.tr("atlas.war.pin_tool"));
        if (placing && onMap(mouseX, mouseY)) {
            T.tooltip(g, font, List.of(Tidepool.tr(captain == null ? "atlas.war.place" : "atlas.war.guard")), mouseX, mouseY, width, height);
            return;
        }
        if (war && tip.isEmpty() && onMap(mouseX, mouseY)) {
            for (var p : atlas.war().pins()) if (over(p.x(), p.z(), 4, mouseX, mouseY)) tip(tip, p.text(), p.x(), p.z(), Tidepool.tr("atlas.war.by", p.by()));
            for (var f : atlas.war().members()) if (over(f.x(), f.z(), 4, mouseX, mouseY)) tip(tip, f.name(), f.x(), f.z(), "");
            for (var b : bands()) if (over(b.x(), b.z(), 5, mouseX, mouseY)) tip(tip, b.name(), b.x(), b.z(), band(b));
        }
        if (tip.isEmpty() && onMap(mouseX, mouseY)) {
            int city = cityAt(mouseX, mouseY);
            if (city >= 0) {
                if (city == selected) return;
                var c = atlas.cities().get(city);
                tip.add(c.name() + (c.met() ? ", " + c.size() : " (rumoured)"));
                if (c.met() && c.held().isEmpty()) tip.add(Tidepool.bandName(c.relation()) + ". " + AtlasView.leading(c.bars()));
                else if (c.met()) tip.add(Tidepool.bandName(c.relation()) + ". Loyalty " + c.loyalty() + " of 100, "
                        + dev.primordia.core.civ.rival.HeldKind.byId(c.held()).map(k -> k.displayName).orElse(c.held()));
                tip.add(Tidepool.tr("atlas.click"));
            } else small(tip, mouseX, mouseY);
        }
        if (!tip.isEmpty()) T.tooltip(g, font, tip, mouseX, mouseY, width, height);
    }

    private void small(List<String> tip, int mouseX, int mouseY) {
        if (!war) for (var w : atlas.wrecks()) {
            int[] at = wreckAt(w);
            if (over(at[0], at[1], 5, mouseX, mouseY)) { tip(tip, Tidepool.tr("atlas.wreck", w.name()), w.x(), w.z(), w.line()); return; }
        }
        if (over(atlas.hallX(), atlas.hallZ(), 6, mouseX, mouseY)) {
            tip.add(Tidepool.tr("atlas.at", atlas.town(), atlas.hallX(), atlas.hallZ()));
            tip.addAll(atlas.sheet());
            return;
        }
        for (var t : atlas.towns()) if (over(t.x(), t.z(), 6, mouseX, mouseY)) {
            tip(tip, t.name(), t.x(), t.z(), Tidepool.tr("atlas.town." + (t.stance().equals("war") || t.stance().equals("allied") ? t.stance() : "neutral")));
            return;
        }
        for (var t : atlas.tribes()) if (castle(t) && over(t.x(), t.z(), 6, mouseX, mouseY)) { tip(tip, t.name(), t.x(), t.z(), t.line()); return; }
        if (war) return;
        for (var t : atlas.tribes()) if (over(t.x(), t.z(), 4, mouseX, mouseY)) { tip(tip, t.name(), t.x(), t.z(), t.line()); return; }
        for (var w : atlas.springs()) if (over(w.x(), w.z(), 4, mouseX, mouseY)) { tip(tip, w.name(), w.x(), w.z(), w.line()); return; }
        for (var p : atlas.posts()) if (over(p.x(), p.z(), 4, mouseX, mouseY)) {
            tip(tip, Tidepool.tr("atlas.post", p.kind()), p.x(), p.z(), p.daysLeft() > 0 ? Tidepool.tr("atlas.post.line", p.yield(), p.daysLeft()) : Tidepool.tr("atlas.post.faded"));
            return;
        }
        for (var n : atlas.nodes()) if (over(n.x(), n.z(), 3, mouseX, mouseY)) { tip(tip, n.kind(), n.x(), n.z(), ""); return; }
    }

    private void tip(List<String> tip, String name, int x, int z, String line) {
        tip.add(Tidepool.tr("atlas.at", name, x, z));
        if (!line.isEmpty()) for (var l : font.getSplitter().splitLines(line, 200, Style.EMPTY)) tip.add(l.getString());
    }

    // ---- the cards over the map ---------------------------------------------------------------------------------

    /** A picture from the map on a card, its middle on (cx, cy), {@code size} pixels to one. */
    private static void picture(GuiGraphics g, String icon, int cx, int cy, int size, int colour, int edge) {
        int w = AtlasPainter.iconWidth(icon) + 2, h = AtlasPainter.iconHeight(icon) + 2;
        int[] px = new int[w * h];
        AtlasPainter.stamp(px, w, h, icon, w / 2, h / 2, colour, edge);
        int x0 = cx - w * size / 2, y0 = cy - h * size / 2;
        for (int i = 0; i < px.length; i++)
            if (px[i] != 0) g.fill(x0 + i % w * size, y0 + i / w * size, x0 + (i % w + 1) * size, y0 + (i / w + 1) * size, px[i]);
    }

    /** Where the open card's face and bar were drawn, for their tooltips. */
    private Tidepool.Rect faceAt, barAt;

    private void renderCard(GuiGraphics g, Tidepool.Rect s) {
        faceAt = barAt = null;
        var c = atlas.cities().get(selected);
        T.card(g, s.x(), s.y(), s.w(), s.h());
        int x = s.x() + 6, y = s.y() + 6, w = s.w() - 14, tx = x + 38;
        if (c.met()) picture(g, picture(c.size()), x + 16, y + 13, 2, c.colour(), edge(c));
        else picture(g, "rumour", x + 16, y + 13, 2, onPaper(c.colour()), CREAM);
        g.drawString(font, Tidepool.title(c.name()), tx, y, T.cardHead(), false);
        int dx = c.x() - atlas.hallX(), dz = c.z() - atlas.hallZ();
        wrap(g, Tidepool.tr("atlas.where", c.met() ? cap(c.size()) : Tidepool.tr("atlas.rumoured"), (int) Math.round(Math.hypot(dx, dz)), AtlasView.direction(dx, dz)),
                tx, y + 11, s.right() - 6 - tx, T.cardMuted());
        y += 42;
        if (c.met()) {
            // A face for how it feels and one bar for how far you are; the numbers and reasons are their tooltips.
            CityBar.relation(g, font, x, y, c.relation());
            faceAt = new Tidepool.Rect(x, y - 2, w, 12);
            y += 13;
            g.drawString(font, c.held().isEmpty() ? CityBar.label(c.bars()) : Tidepool.tr("city.bar.loyalty"), x, y, T.cardText(), false);
            if (c.held().isEmpty()) CityBar.free(g, T, x, y + 10, w, c.bars(), c.loyaltyCap());
            else CityBar.held(g, T, x, y + 10, w, c.loyalty(), CityBar.path(c.held()));
            barAt = new Tidepool.Rect(x, y - 1, w, 17);
            y += 19;
        }
        g.fill(x, y, x + w, y + 1, T.rule());
        y += 3;
        int bottom = s.bottom() - (write.visible ? 47 : 6), top = y, room = bottom - top;
        cardScroll = Math.max(0, Math.min(cardScroll, Math.max(0, cardH - room)));
        g.enableScissor(s.x(), top, s.right(), bottom);
        y -= cardScroll;
        for (String line : c.card())
            y = line.startsWith("  ") ? wrap(g, line.substring(2), x + 5, y, w - 5, T.cardMuted()) : wrap(g, line, x, y, w, T.cardText());
        g.disableScissor();
        cardH = y + cardScroll - top;
        if (cardH > room) {
            int bar = Math.max(10, room * room / cardH), at = top + (room - bar) * cardScroll / (cardH - room);
            g.fill(s.right() - 6, top, s.right() - 4, bottom, 0x20000000);
            g.fill(s.right() - 6, at, s.right() - 4, at + bar, 0x90000000);
        }
    }

    /** The War page's list: what is due, the plans, and the civilizations. A row shows its place on the map when clicked. */
    private void renderWar(GuiGraphics g, Tidepool.Rect s, int mouseX, int mouseY) {
        T.card(g, s.x(), s.y(), s.w(), s.h());
        rows.clear();
        int x = s.x() + 6, w = s.w() - 14, top = s.y() + 5, bottom = s.bottom() - 6, room = bottom - top;
        cardScroll = Math.max(0, Math.min(cardScroll, Math.max(0, cardH - room)));
        int y = top - cardScroll;
        g.enableScissor(s.x(), top, s.right(), bottom);
        var in = atlas.war();
        T.heading(g, font, Tidepool.tr("atlas.war.due"), x, y, w);
        y += 13;
        if (in.due().isEmpty()) y = wrap(g, Tidepool.tr("atlas.war.due.none"), x, y, w, T.cardMuted());
        for (var d : in.due()) {
            int at = y;
            y = wrap(g, d.line(), x, y, w, WAR);
            rows.add(new Row(new Tidepool.Rect(x, at, w, y - at), d.x(), d.z(), -1));
        }
        y += 5;
        T.heading(g, font, Tidepool.tr("atlas.war.parties"), x, y, w);
        y += 13;
        if (in.bands().isEmpty()) y = wrap(g, Tidepool.tr("atlas.war.parties.none"), x, y, w, T.cardMuted());
        for (var b : in.bands()) {
            int at = y;
            y = wrap(g, b.name(), x, y, w, T.cardHead());
            y = wrap(g, band(b), x + 5, y, w - 5, T.cardText());
            rows.add(new Row(new Tidepool.Rect(x, at, w, y - at), b.x(), b.z(), -1, b.yours() ? b.hero() : null));
        }
        y += 5;
        T.heading(g, font, Tidepool.tr("atlas.war.plans"), x, y, w);
        y += 13;
        if (in.pins().isEmpty()) y = wrap(g, Tidepool.tr("atlas.war.plans.none"), x, y, w, T.cardMuted());
        for (var p : in.pins()) {
            int at = y;
            y = wrap(g, p.text(), x, y, w - 12, T.cardText());
            y = wrap(g, Tidepool.tr("atlas.war.by", p.by()), x + 5, y, w - 17, T.cardMuted());
            rows.add(new Row(new Tidepool.Rect(x, at, w - 12, y - at), p.x(), p.z(), -1));
            if (!p.yours()) continue;
            Tidepool.Rect cross = new Tidepool.Rect(x + w - 10, at - 1, 10, 10);
            boolean on = cross.contains(mouseX, mouseY) && mouseY < bottom;
            g.drawString(font, "x", cross.x() + 2, cross.y() + 1, on ? WAR : T.cardMuted(), false);
            rows.add(new Row(cross, p.x(), p.z(), p.id()));
        }
        y += 5;
        T.heading(g, font, Tidepool.tr("atlas.war.civilizations"), x, y, w);
        y += 13;
        if (in.nations().isEmpty()) y = wrap(g, Tidepool.tr("atlas.war.civilizations.none"), x, y, w, T.cardMuted());
        for (var n : in.nations()) {
            int at = y;
            g.fill(x, y, x + 8, y + 8, INK);
            g.fill(x + 1, y + 1, x + 7, y + 7, 0xFF000000 | n.colour());
            g.drawString(font, n.name(), x + 12, y, T.cardHead(), false);
            y += 11;
            for (String line : n.lines()) y = wrap(g, line, x + 5, y, w - 5, T.cardText());
            rows.add(new Row(new Tidepool.Rect(x, at, w, y - at), n.x(), n.z(), -1));
            y += 4;
        }
        g.disableScissor();
        cardH = y + cardScroll - top;
        if (cardH > room) {
            int bar = Math.max(10, room * room / cardH), at = top + (room - bar) * cardScroll / (cardH - room);
            g.fill(s.right() - 6, top, s.right() - 4, bottom, 0x20000000);
            g.fill(s.right() - 6, at, s.right() - 4, at + bar, 0x90000000);
        }
    }

    /** How many a party has, and what its captain does. */
    private static String band(OpenAtlasPayload.Band b) {
        String many = Tidepool.tr("atlas.war.troops", b.troops());
        return b.task().isEmpty() ? many : many + ". " + Tidepool.tr("hero.task." + b.task()) + (b.yours() ? ". " + Tidepool.tr("atlas.war.duty") : "");
    }

    /** The slip a plan is written on. */
    private void renderPlan(GuiGraphics g, Tidepool.Rect s) {
        T.card(g, s.x(), s.y(), s.w(), 80);
        T.heading(g, font, Tidepool.tr("atlas.war.plan"), s.x() + 6, s.y() + 5, s.w() - 12);
        g.drawString(font, Tidepool.tr("atlas.war.where", pinX, pinZ), s.x() + 6, s.y() + 20, T.cardMuted(), false);
    }

    /** A click on the war list: takes a plan down, or shows a row's place. */
    private void row(double mx, double my) {
        Tidepool.Rect s = card();
        if (my < s.y() + 5 || my > s.bottom() - 6) return;
        for (Row r : rows) if (r.at().contains(mx, my)) {
            if (r.hero() != null) HeroPickScreen.ask(r.hero());
            else if (r.unpin() >= 0) PacketDistributor.sendToServer(new WarMapPayload(WarMapPayload.UNPIN, r.unpin(), 0, ""));
            else {
                scale = Math.min(scale, 4);
                viewX = r.x() + (CARD_W + 4) / 2.0 * scale;
                viewZ = r.z();
                keepNear();
            }
            return;
        }
    }

    private static String cap(String s) {
        return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    private void renderKey(GuiGraphics g, Tidepool.Rect s) {
        T.card(g, s.x(), s.y(), s.w(), s.h());
        int x = s.x() + 6, y = s.y() + 5, w = s.w() - 12;
        T.heading(g, font, Tidepool.tr("atlas.key"), x, y, w);
        long met = atlas.cities().stream().filter(OpenAtlasPayload.City::met).count(), held = atlas.cities().stream().filter(c -> !c.held().isEmpty()).count();
        g.drawString(font, Tidepool.tr("atlas.key.sum", met, atlas.cities().size(), held), x, y + 12, T.cardMuted(), false);
        y += 31;
        int blue = 0x4C7FB8;
        y = keyRow(g, "hall", 0, CREAM, "hall", x, y);
        y = keyRow(g, "city", blue, dev.primordia.core.lineage.Path.PEACEFUL.colour, "held", x, y);
        g.drawString(font, Tidepool.tr("atlas.key.held2"), x + 22, y - 12, T.cardText(), false);
        y += 6;
        y = keyRow(g, "town", blue, dev.primordia.core.social.Reputation.Band.HOSTILE.colour, "free", x, y);
        g.drawString(font, Tidepool.tr("atlas.key.free2"), x + 22, y - 12, T.cardText(), false);
        y += 6;
        y = keyRow(g, "rumour", RUMOUR, CREAM, "rumour", x, y);
        if (atlas.tribes().stream().anyMatch(AtlasScreen::castle)) y = keyRow(g, "castle", 0xC84848, CREAM, "castle", x, y);
        if (war) {
            y = keyRow(g, "due", WAR, CREAM, "due", x, y);
            y = keyRow(g, "pin", GOLD, CREAM, "pin", x, y);
            y = keyRow(g, "member", ALLIED, CREAM, "member", x, y);
            y = keyRow(g, "band", PartyKit.NAVY, CREAM, "band", x, y);
        } else y = lesserKey(g, x, y);
        g.fill(x + 1, y - 4, x + 17, y + 4, 0xFF38608C);
        g.fill(x + 2, y - 3, x + 16, y + 3, 0xFFA9B890);
        g.drawString(font, Tidepool.tr("atlas.key.border"), x + 22, y - 4, T.cardText(), false);
    }

    private int lesserKey(GuiGraphics g, int x, int y) {
        y = keyRow(g, "tent", 0x3FA79A, GOLD, "tribe", x, y);
        y = keyRow(g, "spring_open", 0xBFE6E8, CREAM, "spring", x, y);
        g.drawString(font, Tidepool.tr("atlas.key.spring2"), x + 22, y - 12, T.cardText(), false);
        y += 5;
        y = keyRow(g, "post", 0xE6BC3C, CREAM, "post", x, y);
        return keyRow(g, "node", 0, CREAM, "node", x, y);
    }

    private int keyRow(GuiGraphics g, String icon, int colour, int edge, String text, int x, int y) {
        picture(g, icon, x + 9, y, 1, colour, edge);
        g.drawString(font, Tidepool.tr("atlas.key." + text), x + 22, y - 4, T.cardText(), false);
        return y + 16;
    }

    /** The Map, Trade and War tabs at the frame's top right. */
    private Tidepool.Rect tab(int i) {
        Tidepool.Rect f = frame();
        return new Tidepool.Rect(f.right() - 8 - (3 - i) * (TAB_W + 2), f.y() + 6, TAB_W, 13);
    }

    private void tabs(GuiGraphics g, int mouseX, int mouseY) {
        String[] names = {Tidepool.tr("atlas.tab.map"), Tidepool.tr("atlas.tab.trade"), Tidepool.tr("atlas.tab.war")};
        for (int i = 0; i < 3; i++) {
            Tidepool.Rect r = tab(i);
            boolean on = i == (trade ? 1 : war ? 2 : 0);
            g.fill(r.x(), r.y(), r.right(), r.bottom(), on ? GOLD : r.contains(mouseX, mouseY) ? 0xFF8A7A5A : 0xFF5A4A36);
            g.fill(r.x() + 1, r.y() + 1, r.right() - 1, r.bottom() - 1, on ? 0xFFF3E3B8 : 0xFF3A2E20);
            g.drawString(font, names[i], r.cx() - font.width(names[i]) / 2, r.y() + 3, on ? INK : 0xFFE8D8B0, false);
        }
    }

    private Tidepool.Rect page() {
        Tidepool.Rect f = frame();
        return new Tidepool.Rect(f.x() + 8, f.y() + 24, f.w() - 16, f.h() - 32);
    }

    /** Every met city's trade with your town, open routes first: the route, how to raise it, what to deliver. */
    private void renderTrade(GuiGraphics g, int mouseX, int mouseY) {
        Tidepool.Rect r = page();
        T.card(g, r.x(), r.y(), r.w(), r.h());
        int x = r.x() + 8, w = r.w() - 16, y = r.y() + 6 - scroll;
        g.enableScissor(r.x() + 2, r.y() + 2, r.right() - 2, r.bottom() - 2);
        T.heading(g, font, "Trade routes", x, y, w);
        y += 14;
        y = wrap(g, "Open a route at a city's market keeper (use it to talk). Then hand that keeper crates of one item: each crate "
                + "raises your relation and fills its Trade bar. A road or a rail all the way to the city lets you deliver more a day.", x, y, w, T.cardMuted());
        if (atlas.routes().isEmpty()) y = wrap(g, "You haven't met a rival city yet. Rings on the map are rumours of where they are.", x, y + 6, w, T.cardText());
        for (var route : atlas.routes()) {
            y += 8;
            g.drawString(font, route.city(), x, y, INK, false);
            String state = route.open() ? "route open" : "no route";
            g.drawString(font, state, x + w - font.width(state), y, route.open() ? ALLIED : T.cardMuted(), false);
            y += 10;
            g.fill(x, y, x + w, y + 1, 0x40000000);
            y += 3;
            for (String line : route.lines())
                y = line.startsWith("  ") ? wrap(g, line.substring(2), x + 8, y, w - 8, T.cardMuted()) : wrap(g, line, x, y, w, T.cardText());
        }
        g.disableScissor();
        contentH = y + scroll - r.y() + 6;
        if (contentH > r.h()) {
            int bar = Math.max(12, r.h() * r.h() / contentH), top = r.y() + (r.h() - bar) * scroll / Math.max(1, contentH - r.h());
            g.fill(r.right() - 4, top, r.right() - 2, top + bar, 0x80000000);
        }
    }

    private int wrap(GuiGraphics g, String text, int x, int y, int w, int colour) {
        for (var line : font.split(Component.literal(text), w)) {
            g.drawString(font, line, x, y, colour, false);
            y += 10;
        }
        return y;
    }

    /** A rival camp's edge shows its mood; a tribe's whose it is (won camps are gold, like your own). */
    private static int tribeEdge(String kind) {
        return switch (kind) {
            case dev.primordia.core.civ.rival.AtlasView.TRIBE_YOURS, dev.primordia.core.civ.rival.AtlasView.TRIBE_WON -> GOLD;
            case "friendly" -> ALLIED;
            case "wary" -> PALE;
            case "hostile" -> WAR;
            default -> NEUTRAL;
        };
    }

    // ---- the mouse ----------------------------------------------------------------------------------------------

    @Override
    public boolean mouseScrolled(double mx, double my, double sx, double sy) {
        if (trade) {
            scroll = (int) Math.max(0, Math.min(Math.max(0, contentH - page().h()), scroll - sy * 20));
            return true;
        }
        if ((picked() || war && !key && !writing) && card().contains(mx, my)) {
            cardScroll = (int) Math.max(0, cardScroll - sy * 20);
            return true;
        }
        if (onMap(mx, my) && sy != 0) {
            zoom(Math.pow(STEP, -sy), mx, my);
            return true;
        }
        return super.mouseScrolled(mx, my, sx, sy);
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        for (int i = 0; i < 3; i++)
            if (tab(i).contains(mx, my)) {
                trade = i == 1;
                scroll = 0;
                writing(false);
                if (i != 1) selected = -1;
                war(i == 2);
                if (war) PacketDistributor.sendToServer(new WarMapPayload(WarMapPayload.LOOK, 0, 0, ""));
                return true;
            }
        if (trade || button != 0) return super.mouseClicked(mx, my, button);
        for (int i = 0; i < tools(); i++)
            if (tool(i).contains(mx, my)) {
                writing(false);
                captain = null;
                if (i == 3) placing = !placing;
                else if (i == 2) {
                    key = picked() || !key;
                    selected = -1;
                } else {
                    Tidepool.Rect m = map();
                    zoom(i == 0 ? 1 / STEP : STEP, (m.x() + clearRight()) / 2.0, m.y() + m.h() / 2.0);
                }
                return true;
            }
        if (war && !picked() && !key && !writing && card().contains(mx, my)) {
            row(mx, my);
            return true;
        }
        if (onMap(mx, my)) {
            pressed = true;
            dragged = false;
            pressX = mx;
            pressY = my;
            return true;
        }
        return super.mouseClicked(mx, my, button);
    }

    @Override
    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        if (!pressed) return super.mouseDragged(mx, my, button, dx, dy);
        if (!dragged && Math.hypot(mx - pressX, my - pressY) > 3) {
            dragged = true;
            dx = mx - pressX;
            dy = my - pressY;
        }
        if (dragged) {
            viewX -= dx * scale;
            viewZ -= dy * scale;
            keepNear();
        }
        return true;
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        if (!pressed) return super.mouseReleased(mx, my, button);
        if (!dragged && placing) {
            Tidepool.Rect m = map();
            pinX = (int) Math.round(view().bx(pressX - m.x()));
            pinZ = (int) Math.round(view().bz(pressY - m.y()));
            placing = false;
            selected = -1;
            key = false;
            if (captain == null) writing(true);
            else {
                PacketDistributor.sendToServer(new HeroActionPayload(HeroActionPayload.Action.DUTY, captain, Duty.guard(pinX, pinZ).asked()));
                PacketDistributor.sendToServer(new WarMapPayload(WarMapPayload.AGAIN, 0, 0, ""));
                captain = null;
            }
        } else if (!dragged) {
            writing(false);
            for (var b : bands()) if (b.yours() && over(b.x(), b.z(), 5, (int) pressX, (int) pressY)) {
                HeroPickScreen.ask(b.hero());
                pressed = false;
                return true;
            }
            pick(cityAt(pressX, pressY));
        }
        pressed = dragged = false;
        return true;
    }

    /** Opens a city's card, and moves the map if the card would cover the city. */
    private void pick(int city) {
        selected = city;
        cardScroll = 0;
        if (city < 0) return;
        int over = sx(atlas.cities().get(city).x()) - (clearRight() - 40);
        if (over > 0) {
            viewX += over * scale;
            dirty = true;
        }
    }

    /** For the release pictures ({@code CivShots}): the closest met city's card, zoomed in on it; or the key. */
    void show(boolean card) {
        key = !card;
        selected = -1;
        if (!card) return;
        for (int i = 0; i < atlas.cities().size(); i++) if (atlas.cities().get(i).met()) {
            viewX = atlas.cities().get(i).x();
            viewZ = atlas.cities().get(i).z();
            scale = Math.min(scale, 3);
            dirty = true;
            pick(i);
            return;
        }
    }
}
