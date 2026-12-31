package dev.primordia.neoforge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.tribe.CampShots;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.client.ui.Fine;
import dev.primordia.neoforge.client.ui.FinePress;
import dev.primordia.neoforge.client.ui.Theme;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.entity.CreatureEntity;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.model.data.ModelData;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * What the screens that are a real place share (docs/tribe-screens.md, docs/nest.md): the place seen through {@link CampView}, a name over
 * whoever and whatever is in it, two lines about what is chosen with its buttons at their end, and for some pages a shelf. The Totem's
 * and the town's are {@link SceneScreen}s, the Nest's {@link NestSceneScreen}s.
 */
abstract class PlaceScreen extends Screen implements CampView.Shown, Busy {
    static final int EDGE = 9, STEP = Fine.FRAME + 5, WHITE = 0xFFFFFAEA, SOFT = 0xFFCDBF9F, GOLD = 0xFFF0C766, GOOD = 0xFF8FD08A, BAD = 0xFFF09A7C;

    /** The size of the window, in fine pixels. */
    double w, h;
    /** How far right the two lines of facts may run before the buttons at their end. */
    final double[] room = new double[2];

    PlaceScreen(Component title) { super(title); }

    // ---- what a page has -------------------------------------------------------------------------------------------------

    /** How many places the page's shelf has. */
    abstract int tiles();

    /** The ids that can be stepped through on this page, in order. */
    abstract List<String> ids();

    abstract String chosen();

    /** A click on a name in the picture or a place on the shelf. */
    abstract void press(String id);

    /** On to the next one with the wheel, or back. */
    abstract void step(int by);

    /** Moves the view and stands everybody in it. Once a tick. */
    abstract void gather();

    abstract void draw(Fine f, float pt, @Nullable String hot);

    abstract void buttons();

    // ---- where things are ------------------------------------------------------------------------------------------------

    /** What the view is laid out from: the Totem, or the Nest. */
    abstract BlockPos place();

    /** Everybody the screen is about. */
    abstract Set<UUID> people();

    double[] foot() { return bottom(place()); }

    static double[] bottom(BlockPos p) { return new double[]{p.getX() + 0.5, p.getY(), p.getZ() + 0.5}; }

    /** The people that this game can see, by id, looked up once a tick. */
    private Map<UUID, CreatureEntity> bodies = Map.of();
    private long looked = -1;

    Map<UUID, CreatureEntity> bodies() {
        if (minecraft == null || minecraft.level == null) return Map.of();
        if (looked == minecraft.level.getGameTime()) return bodies;
        looked = minecraft.level.getGameTime();
        Set<UUID> ids = people();
        Map<UUID, CreatureEntity> out = new HashMap<>();
        for (Entity e : minecraft.level.entitiesForRendering()) if (e instanceof CreatureEntity c && ids.contains(c.getUUID()) && c.genome().isPresent()) out.put(c.getUUID(), c);
        return bodies = out;
    }

    /** How large a body is, in blocks. */
    static double size(CreatureEntity c) { return Math.max(c.getBbHeight(), c.genome().map(g -> g.spineLength() * c.getScale()).orElse(0.0)); }

    // ---- who stands in the picture ---------------------------------------------------------------------------------------

    /** Somebody who stands in the picture, how tall and how long they are in blocks, and their body. */
    record Standing(String id, Vec3 feet, double tall, double wide, CreatureEntity who) {}

    List<Standing> standing = List.of();

    /** Bodies made only for the picture, by who they are. They are in no world's list and have ids no other has. */
    private static final Map<String, CreatureEntity> MADE = new HashMap<>();
    private static int made;

    /** A body for somebody whom this game can't see where they are, or null without a design. */
    @Nullable
    CreatureEntity made(String who, @Nullable Genome design) {
        MADE.values().removeIf(q -> q.level() != minecraft.level);
        if (design == null) return null;
        CreatureEntity c = MADE.get(who);
        if (c != null && c.genome().filter(q -> q == design || q.equals(design)).isPresent()) return c;
        c = Primordia.CREATURE.get().create(minecraft.level);
        if (c == null) return null;
        c.setGenome(design);
        c.setId(-7100 - made++ % 1000);
        c.setPos(place().getX(), place().getY(), place().getZ());
        MADE.put(who, c);
        return c;
    }

    /** The body somebody is shown with whose own isn't known: the words count them, so somebody has to stand there. */
    @Nullable
    static Genome standIn(List<Genome> known) {
        return known.isEmpty() ? ClientForms.self().map(f -> f.genome).orElse(null) : known.getFirst();
    }

    static void stand(List<CampView.Stands> cast, List<Standing> now, String id, CreatureEntity c, Vec3 feet, double[] to, float scale) {
        cast.add(new CampView.Stands(c, feet, (float) CampShots.facing(new double[]{feet.x, feet.y, feet.z}, to), scale));
        double by = scale / Math.max(0.1f, c.getScale() * c.getAgeScale());
        now.add(new Standing(id, feet, Math.max(c.getBbHeight() * by, 0.6), size(c) * by, c));
    }

    /** Shows them, with the real ones in {@code without} left out, and nobody walking through the picture right before the viewer. */
    void cast(List<CampView.Stands> cast, List<Standing> now, Set<Integer> without, double[] eye) {
        Vec3 from = new Vec3(eye[0], eye[1], eye[2]);
        for (Entity e : minecraft.level.entitiesForRendering()) if (e instanceof CreatureEntity && e.getBoundingBox().inflate(2.5).contains(from)) without.add(e.getId());
        standing = now;
        CampView.cast(cast, without);
    }

    // ---- the buttons -----------------------------------------------------------------------------------------------------

    double wordsY() { return h - 57; }

    /** Whether what is chosen is described beside the shelf, and not over the words in a narrow window. */
    boolean roomy() { return tiles() == 0 || w - EDGE - shelfEnd() >= 300; }

    /** How far apart the places of the shelf are. */
    double tileStep() { return STEP; }

    private double shelfEnd() { return EDGE + Math.min(tiles(), fits()) * tileStep() + 8; }

    /** The first place shown of a shelf that is longer than the window: the chosen one stays near the middle. */
    int first() {
        List<String> all = ids();
        return Math.max(0, Math.min(all.size() - fits(), all.indexOf(chosen()) - fits() / 2));
    }

    int fits() { return Math.max(1, (int) ((w - 2 * EDGE + 5) / tileStep())); }

    double factsX() { return roomy() && tiles() > 0 ? shelfEnd() : EDGE; }

    double factsY() { return roomy() ? h - 40 : h - 88; }

    /** Where the words along the bottom begin. */
    double low() { return Math.min(wordsY(), factsY()); }

    /** Where the shade behind the words along the bottom begins. */
    double shadeY() { return factsY() - 34; }

    @Override
    protected void init() {
        this.font = Tidepool.font();
        w = Fine.from(width);
        h = Fine.from(height);
        room[0] = room[1] = w - EDGE;
        buttons();
        gather();
    }

    /** The row of words that turn the pages, closer together in a narrow window. */
    void words(List<FinePress> row, double until) {
        double x = EDGE, gap = Math.min(13, (until - EDGE - row.stream().mapToInt(FinePress::wide).sum()) / Math.max(1, row.size() - 1));
        for (FinePress b : row) x += addRenderableWidget(b).at(x, wordsY()).wide() + gap;
    }

    /** Puts buttons at the end of a line of facts, the last one furthest right. */
    void end(int line, List<FinePress> all) {
        double x = room[line];
        for (int i = all.size() - 1; i >= 0; i--) {
            FinePress b = addRenderableWidget(all.get(i));
            x -= b.wide();
            b.at(x, factsY() + line * 14 - (b.bone() ? 3 : 0));
            x -= 9;
        }
        room[line] = x;
    }

    void end(int line, FinePress... all) { end(line, List.of(all)); }

    static FinePress tip(FinePress b, Component text) {
        b.setTooltip(Tooltip.create(text));
        return b;
    }

    // ---- the mouse and the keys ------------------------------------------------------------------------------------------

    private record Spot(double x, double y, double w, double h, String id) {
        boolean has(double mx, double my) { return mx >= x && mx < x + w && my >= y && my < y + h; }
    }

    /** Somebody in the picture who can be clicked: the middle of them on the screen, and how far round it counts as them. */
    private record Body(double x, double y, double rx, double ry, String id, @Nullable CreatureEntity who) {
        /** How far the mouse is from their middle, 1 at the edge. */
        double off(double mx, double my) { return Math.hypot((mx - x) / rx, (my - y) / ry); }
    }

    private final List<Spot> pressable = new ArrayList<>();
    private final List<Body> people = new ArrayList<>();
    /** What the mouse was over when this frame was begun. */
    @Nullable private String hot;
    double mx, my;
    /** Where the mouse is taken to be in a picture, 0 to 1 each way, for {@link DevShots}; null for where it is. */
    @Nullable static double[] pointer;

    @Nullable
    String under() {
        for (Spot s : pressable) if (s.has(mx, my)) return s.id();
        return nearest() == null ? null : nearest().id();
    }

    /** Whoever the mouse is over; where they overlap, the one whose middle is nearest it. Nobody under the words along the bottom. */
    @Nullable
    private Body nearest() {
        Body best = null;
        if (my > low() - 3) return null;
        for (Body b : people) if (b.off(mx, my) <= 1 && (best == null || b.off(mx, my) < best.off(mx, my))) best = b;
        return best;
    }

    /** Who is pointed at, by their body or by their name. A name that stands for several is nobody's. */
    @Nullable
    private CreatureEntity pointed() {
        if (hot == null) return null;
        Body b = nearest();
        if (b != null && b.id().equals(hot)) return b.who();
        List<Body> named = people.stream().filter(q -> q.id().equals(hot)).toList();
        return named.stream().map(Body::who).distinct().count() == 1 ? named.get(0).who() : null; // or all of one kind of troop
    }

    @Override
    public void busy(Places to) {
        for (Spot s : pressable) to.fine(s.x(), s.y(), s.w(), s.h());
    }

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        if (super.mouseClicked(x, y, button)) return true;
        mx = Fine.from(x);
        my = Fine.from(y);
        String id = button == 0 ? under() : null;
        if (id == null) return false;
        press(id);
        return true;
    }

    @Override
    public boolean mouseScrolled(double x, double y, double dx, double dy) {
        if (dy == 0) return false;
        step(dy < 0 ? 1 : -1);
        return true;
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (super.keyPressed(key, scan, mods)) return true;
        if (!typing() && minecraft.options.keyInventory.matches(key, scan)) {
            onClose();
            return true;
        }
        return false;
    }

    /** Whether the keys go to a name being typed. */
    boolean typing() { return false; }

    // ---- drawing ---------------------------------------------------------------------------------------------------------

    @Override
    public boolean isPauseScreen() { return false; }

    /** Keeps the place in view behind a screen that lies over it. */
    static void behind(@Nullable Screen under) { if (under instanceof PlaceScreen p) p.gather(); }

    /** Struck while they look round, the player is back in their own eyes at once. */
    @Override
    public void tick() {
        if (minecraft.player == null || minecraft.player.hurtTime > 0 || !minecraft.player.isAlive()) onClose();
        else gather();
    }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float pt) {}

    /** The look of what the mouse over something says. */
    Theme theme() { return Theme.TRIBE; }

    @Nullable List<String> tip;
    private final List<Tag> tags = new ArrayList<>();

    /** A name over something in the world: where, up to two lines, and what a click on it chooses ("" for nothing). */
    private record Tag(double x, double y, String line, int colour, String under, int underColour, boolean chosen, String id, int pips, int five) {
        int high() { return under.isEmpty() ? 12 : 22; }
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float pt) {
        if (pointer != null) {
            mouseX = (int) (pointer[0] * width);
            mouseY = (int) (pointer[1] * height);
        }
        mx = Fine.from(mouseX);
        my = Fine.from(mouseY);
        tip = null;
        tags.clear();
        hot = getChildAt(mouseX, mouseY).isPresent() ? null : under();
        CampView.point(pointed());
        pressable.clear();
        people.clear();
        try (Fine f = Fine.open(g)) {
            g.fillGradient(0, 0, (int) Math.ceil(w), 60, 0x8A120B08, 0x00120B08);
            f.shade(0, shadeY(), w, h - shadeY(), 0xC8120B08, true);
            draw(f, pt, hot);
            drawTags(f);
        }
        for (var r : renderables) r.render(g, mouseX, mouseY, pt);
        if (tip != null) theme().tooltip(g, font, wrapped(tip, Math.min(240, width - 24)), mouseX, mouseY, width, height);
    }

    /** The lines of a tip, with those that are too long for it over several. The colour a line begins with stays its own. */
    private List<String> wrapped(List<String> lines, int room) {
        List<String> out = new ArrayList<>();
        for (String s : lines) {
            String colour = s.length() > 1 && s.charAt(0) == '\u00a7' ? s.substring(0, 2) : "";
            if (font.width(s) <= room) out.add(s);
            else for (var part : font.getSplitter().splitLines(s.substring(colour.length()), room, Style.EMPTY)) out.add(colour + part.getString().strip());
        }
        return out;
    }

    /** Where the page's name is: under a row of words at the top, if it has one. */
    double titleY() { return 9; }

    /** The name of the page, and where the lines under it start. */
    double head(Fine f, String title) {
        f.say(Tidepool.title(Tidepool.fitTitle(font, title, (int) (w * 0.6))), EDGE, titleY(), WHITE, 0);
        return titleY() + 15;
    }

    /** The most room the lines at the top of a side have. */
    double half() { return Math.min(230, w / 2 - EDGE - 6); }

    List<String> said(String text) {
        return font.getSplitter().splitLines(text, (int) half(), Style.EMPTY).stream().map(q -> q.getString().strip()).toList();
    }

    /** A line at the top, on the left or against the right edge, that says more about itself under the mouse. Where it ends. */
    double say(Fine f, String text, double x, double y, boolean right, int colour, Supplier<List<String>> more) {
        int wide = font.width(text);
        if (right) x -= wide;
        f.say(Component.literal(text), x, y, colour, 0);
        if (mx >= x && mx < x + wide && my >= y - 1 && my < y + 10) tip = more.get().stream().filter(s -> !s.isEmpty()).toList();
        return right ? x - 10 : x + wide + 10;
    }

    void title(Fine f, String text, boolean right) {
        f.say(Tidepool.title(Tidepool.fitTitle(font, text, (int) half())), right ? w - EDGE : EDGE, titleY(), WHITE, right ? 1 : 0);
    }

    /** A line that is cut off where it has no more room; the mouse over it says all of it. */
    void line(Fine f, String text, double x, double y, double room, int colour) {
        String fit = Tidepool.fit(font, text, (int) Math.max(20, room));
        f.say(Component.literal(fit), x, y, colour, 0);
        if (fit.equals(text) || mx < x || mx > x + room || my < y - 1 || my > y + 10) return;
        tip = font.getSplitter().splitLines(text, 200, Style.EMPTY).stream().map(q -> q.getString().strip()).toList();
    }

    /** The lines under the page's name have the whole of a narrow window. */
    double headRoom() { return w < 300 ? w - 2 * EDGE : w * 0.6; }

    double fact(Fine f, String icon, String text, double y, int colour) {
        f.icon(icon, EDGE, y);
        line(f, text, EDGE + 12, y, headRoom(), colour);
        return y + 12;
    }

    /** The two lines about what is chosen, as far as the buttons at their end. */
    void facts(Fine f, String first, int colour, String second, int under) {
        line(f, first, factsX(), factsY(), room[0] - factsX(), colour);
        line(f, second, factsX(), factsY() + 13, room[1] - factsX(), under);
    }

    /** Whether a name with its top left corner there would lie on the page's own words. */
    boolean words(double x, double y, double wide) { return y < titleY() + 29 && x < w * 0.5 || y < titleY() - 5; }

    /** The same for a page that has lines at the top on both sides. */
    boolean corners(double x, double y, double wide) { return y < titleY() + 15 + 4 * 13 && (x < Math.min(EDGE + 130, w * 0.3) || x + wide > w - Math.min(EDGE + 130, w * 0.3)) || y < titleY() + 10; }

    private void drawTags(Fine f) {
        tags.sort(Comparator.comparing((Tag t) -> !t.chosen()).thenComparing(Comparator.comparingDouble((Tag t) -> t.y()).reversed())); // the chosen one and then the lowest stay put, and others make way upward
        List<Spot> laid = new ArrayList<>();
        for (Tag t : tags) {
            double named = font.width(t.line()) + (t.pips() > 0 ? 19 : 0), tw = Math.max(named, font.width(t.under()) + (t.five() < 0 ? 0 : FIVE)) + 8, x = Math.clamp(t.x() - tw / 2, EDGE, Math.max(EDGE, w - EDGE - tw)), y = Math.min(t.y() - t.high(), Math.min(factsY() - 22, low() - 5) - t.high());
            for (int tries = 0; tries < 12; tries++) {
                double low = y;
                Spot over = null;
                for (Spot s : laid) if (x < s.x() + s.w() + 2 && s.x() < x + tw + 2 && low < s.y() + s.h() + 1 && s.y() < low + t.high() + 1) over = s;
                if (over == null) break;
                y = over.y() - t.high() - 2;
            }
            if (words(x, y, tw)) continue;
            Spot s = new Spot(x, y, tw, t.high(), t.id());
            laid.add(s);
            boolean hot = !t.id().isEmpty() && (s.has(mx, my) || t.id().equals(this.hot));
            f.box(x, y, tw, t.high(), hot ? 0xC0281A12 : 0x96160F0B);
            if (t.chosen()) f.box(x, y + t.high(), tw, 1, GOLD);
            f.say(Component.literal(t.line()), x + (tw - named) / 2, y + 2, hot ? GOLD : t.colour(), 0);
            if (t.pips() > 0) f.pips(Math.min(3, t.pips()), 3, Fine.GOLD, x + (tw - named) / 2 + named - 15, y + 3.5);
            if (t.five() >= 0) f.pips(t.five(), 5, t.five() > 2 ? Fine.YOU : Fine.GOLD, x + (tw - FIVE - font.width(t.under())) / 2, y + 13.5);
            if (!t.under().isEmpty()) f.say(Component.literal(t.under()), x + tw / 2 + (t.five() < 0 ? 0 : FIVE / 2.0), y + 12, t.underColour(), 0.5);
            if (!t.id().isEmpty()) pressable.add(s);
        }
    }

    /** A name over a spot in the world, if it is in sight. */
    void tag(Vec3 at, String line, int colour, String under, int underColour, boolean chosen, String id) { tag(at, line, colour, under, underColour, chosen, id, 0); }

    /** Where a spot of the picture is on the screen, 0 to 1 each way, or null when it is behind the viewer. */
    @Nullable
    double[] on(Vec3 spot) { return CampView.on(spot); }

    /** @param pips how good it is at the work that is chosen, shown after its name, or 0 */
    void tag(Vec3 at, String line, int colour, String under, int underColour, boolean chosen, String id, int pips) {
        double[] s = on(at);
        if (s == null) return;
        if (chosen) s[1] = Math.max(s[1], 62 / h); // what is chosen keeps its name, also with its top out of the picture
        if (s[0] < -0.02 || s[0] > 1.02 || s[1] < 0 || s[1] > 1) return;
        tags.add(new Tag(s[0] * w, s[1] * h, line, colour, under, underColour, chosen, id, pips, -1));
    }

    /** A name at a spot of the window, in fine pixels. */
    void tagAt(double x, double y, String line, int colour, String under, int underColour, boolean chosen, String id) {
        tagAt(x, y, line, colour, under, underColour, chosen, id, -1);
    }

    /** How wide five pips and the room after them are. */
    private static final int FIVE = 29;

    /** The same with {@code five} of five pips before its second line, or -1 for none. */
    void tagAt(double x, double y, String line, int colour, String under, int underColour, boolean chosen, String id, int five) {
        tags.add(new Tag(x, y, line, colour, under, underColour, chosen, id, 0, five));
    }

    /** Lets something that is no creature be clicked, such as a building. */
    void thing(Vec3 middle, double wide, String id) {
        double[] at = on(middle);
        double r = CampView.perBlock(middle) * h * wide / 2;
        if (at != null) people.add(new Body(at[0] * w, at[1] * h, r, r, id, null));
    }

    /** Lets whoever stands in the picture be clicked. */
    void body(Standing who, String id) { body(who.feet(), who.tall(), who.wide(), who.who(), id); }

    /** Lets somebody who walks about in the picture be clicked. They stop while the mouse is over them ({@link CampView#point}). */
    void body(CreatureEntity who, float pt, String id) { if (!CampView.hidden(who)) body(CampView.where(who, pt), Math.max(0.6, who.getBbHeight()), size(who), who, id); }

    /** The whole of them, whichever way they are turned, and some room round it. */
    private void body(Vec3 feet, double tall, double wide, CreatureEntity who, String id) {
        double[] low = on(feet), high = on(feet.add(0, tall, 0)), mid = on(feet.add(0, tall / 2, 0));
        if (low == null || high == null || mid == null) return;
        double block = CampView.perBlock(feet) * h, across = Math.max(tall, wide) * block;
        people.add(new Body(mid[0] * w, mid[1] * h, Math.max(8, across / 2) + ROUND, Math.max(8, Math.max((low[1] - high[1]) * h, across * 0.5) / 2) + ROUND, id, who));
    }

    /** The room round somebody that still counts as them, in fine pixels. */
    private static final double ROUND = 5;

    /** Lets a part of the screen be clicked, and says whether the mouse is over it. */
    boolean spot(double x, double y, double wide, double high, String id) {
        Spot s = new Spot(x, y, wide, high, id);
        pressable.add(s);
        return s.has(mx, my);
    }

    double tileX(int i) { return EDGE + (i - first()) * tileStep(); }

    /** One place on the shelf, if it is in the window. */
    boolean tile(Fine f, int i, boolean on, String id) {
        if (i < first() || i >= first() + fits()) return false;
        double x = tileX(i), y = h - 38;
        Spot s = new Spot(x - 1, y - 1, tileStep() - 2, Fine.FRAME + 3, id);
        f.box(x + 1, y + 1, Fine.FRAME - 2, Fine.FRAME - 2, 0xC02F231C);
        pressable.add(s);
        f.frame(on ? "on" : s.has(mx, my) ? "hot" : "", x, y);
        return true;
    }

    static void item(Fine f, ItemStack what, double x, double y) {
        f.g.pose().pushPose();
        f.g.pose().translate(x + 2.5, y + 2.5, 0);
        f.g.renderItem(what, 0, 0);
        f.g.pose().popPose();
    }

    /** A block with its lower left corner at the back there, as large as asked. */
    void block(PoseStack pose, MultiBufferSource buffers, int light, BlockState state, double x, double y, double z, double wide, double high, double deep) {
        pose.pushPose();
        pose.translate(x, y, z);
        pose.scale((float) wide, (float) high, (float) deep);
        minecraft.getBlockRenderer().renderSingleBlock(state, pose, buffers, light, OverlayTexture.NO_OVERLAY, ModelData.EMPTY, null);
        pose.popPose();
    }

    /**
     * Everybody who really is there, whom a line-up leaves out wherever they are: townspeople, guards and animals look like those in the line,
     * and whoever is in it would be there twice. Asked for at every look, and the smoke of fires is left out with them.
     */
    static Set<Integer> others() {
        CampView.withoutSmoke(true);
        Set<Integer> out = new HashSet<>();
        for (Entity e : net.minecraft.client.Minecraft.getInstance().level.entitiesForRendering()) if (e instanceof net.minecraft.world.entity.LivingEntity || e instanceof dev.primordia.neoforge.civ.vehicle.VehicleEntity) out.add(e.getId());
        return out;
    }
}
