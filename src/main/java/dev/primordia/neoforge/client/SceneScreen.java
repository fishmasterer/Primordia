package dev.primordia.neoforge.client;

import dev.primordia.core.genome.Genome;
import dev.primordia.core.tribe.CampShots;
import dev.primordia.core.tribe.TribeUpgrades;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.HallDoors;
import dev.primordia.neoforge.client.ui.Fine;
import dev.primordia.neoforge.client.ui.FinePress;
import dev.primordia.neoforge.client.ui.Theme;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.network.OpenTotemPayload;
import dev.primordia.neoforge.network.TotemActionPayload;
import dev.primordia.neoforge.network.TotemTabsPayload;
import dev.primordia.neoforge.network.TotemTabsPayload.Worker;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * What the Totem's screens share (docs/tribe-screens.md): the real place seen through {@link CampView}, a name over whoever and whatever is in it,
 * a row of words, two lines about what is chosen with its buttons at their end, and for some pages a shelf. A tribe's pages are
 * {@link CampScreen}'s, a town's {@link TownLifeScreen}'s.
 */
abstract class SceneScreen extends Screen implements CampView.Shown {
    static final int EDGE = 9, STEP = Fine.FRAME + 5, WHITE = 0xFFFFFAEA, SOFT = 0xFFCDBF9F, GOLD = 0xFFF0C766, GOOD = 0xFF8FD08A, BAD = 0xFFF09A7C;

    OpenTotemPayload totem;
    /** The size of the window, in fine pixels. */
    double w, h;
    /** How far right the two lines of facts may run before the buttons at their end. */
    final double[] room = new double[2];

    SceneScreen(Component title, OpenTotemPayload totem) {
        super(title);
        this.totem = totem;
    }

    static TotemTabsPayload tabs() { return TotemScreen.tabs; }

    void send(int action, String text) { PacketDistributor.sendToServer(new TotemActionPayload(totem.pos(), action, text)); }

    /** What the server says now. */
    void told(OpenTotemPayload msg) {
        totem = msg;
        rebuildWidgets();
    }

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

    double[] foot() { return bottom(totem.pos()); }

    static double[] bottom(BlockPos p) { return new double[]{p.getX() + 0.5, p.getY(), p.getZ() + 0.5}; }

    /** The tribe's people that this game can see, by id, looked up once a tick. */
    private Map<UUID, CreatureEntity> bodies = Map.of();
    private long looked = -1;

    Map<UUID, CreatureEntity> bodies() {
        if (minecraft == null || minecraft.level == null) return Map.of();
        if (looked == minecraft.level.getGameTime()) return bodies;
        looked = minecraft.level.getGameTime();
        Set<UUID> ids = new HashSet<>();
        for (Worker k : tabs().workers()) ids.add(k.id());
        Map<UUID, CreatureEntity> out = new HashMap<>();
        for (Entity e : minecraft.level.entitiesForRendering()) if (e instanceof CreatureEntity c && ids.contains(c.getUUID()) && c.genome().isPresent()) out.put(c.getUUID(), c);
        return bodies = out;
    }

    /** How large a body is, in blocks. */
    static double size(CreatureEntity c) { return Math.max(c.getBbHeight(), c.genome().map(g -> g.spineLength() * c.getScale()).orElse(0.0)); }

    // ---- who stands in the picture ---------------------------------------------------------------------------------------

    record Standing(String id, Vec3 feet, double tall) {}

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
        c.setPos(totem.pos().getX(), totem.pos().getY(), totem.pos().getZ());
        MADE.put(who, c);
        return c;
    }

    static void stand(List<CampView.Stands> cast, List<Standing> now, String id, CreatureEntity c, Vec3 feet, double[] to, float scale) {
        cast.add(new CampView.Stands(c, feet, (float) CampShots.facing(new double[]{feet.x, feet.y, feet.z}, to), scale));
        now.add(new Standing(id, feet, Math.max(c.getBbHeight() * scale / Math.max(0.1f, c.getScale() * c.getAgeScale()), 0.6)));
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
    private boolean roomy() { return tiles() == 0 || w - EDGE - shelfEnd() >= 300; }

    private double shelfEnd() { return EDGE + Math.min(tiles(), fits()) * STEP + 8; }

    /** The first place shown of a shelf that is longer than the window: the chosen one stays near the middle. */
    private int first() {
        List<String> all = ids();
        return Math.max(0, Math.min(all.size() - fits(), all.indexOf(chosen()) - fits() / 2));
    }

    private int fits() { return Math.max(1, (int) ((w - 2 * EDGE + 5) / STEP)); }

    double factsX() { return roomy() && tiles() > 0 ? shelfEnd() : EDGE; }

    double factsY() { return roomy() ? h - 40 : h - 88; }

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

    /** A town's row: its people, their work, the Totem, and the way back to the town's sheet. */
    void townWords(String on) {
        FinePress back = addRenderableWidget(FinePress.word(Tidepool.tr("town.back"), () -> TownTabs.go(HallDoors.OVERVIEW)));
        back.at(w - EDGE - back.wide(), wordsY());
        List<FinePress> row = new ArrayList<>();
        for (String page : List.of(HallDoors.CITIZENS, HallDoors.JOBS, HallDoors.TRIBE))
            row.add(FinePress.word(TownTabs.pageLabel(page), () -> TownLifeScreen.turn(totem, page)).on(() -> page.equals(on)));
        words(row, w - EDGE - back.wide() - 13);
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

    /** DNA for better kin. */
    FinePress training() {
        int cost = tabs().nextKinDna(), next = tabs().kinTier() + 1;
        FinePress b = FinePress.word(cost == TribeUpgrades.NEEDS_TOWN ? Tidepool.tr("tribe.kin_needs_town") : cost < 0 ? Tidepool.tr("tribe.kin_trained")
                : Tidepool.tr(next > TribeUpgrades.TRIBE_KIN_TIERS ? "tribe.train_citizens" : "tribe.train_kin", next, cost), () -> send(TotemActionPayload.UPGRADE, "kin"));
        b.active = cost >= 0 && ClientState.dna() >= cost;
        if (next <= TribeUpgrades.KIN_TRAINING_BONUS.length) {
            long more = Math.round((TribeUpgrades.KIN_TRAINING_BONUS[next - 1] - (next > 1 ? TribeUpgrades.KIN_TRAINING_BONUS[next - 2] : 0)) * 100);
            tip(b, TribeUpgrades.KinMark.of(next).map(m -> Component.translatable("primordia.ui.tribe.train_kin.tip_mark", more, Component.translatable("primordia.ui.tribe.kin_mark." + m.name().toLowerCase(Locale.ROOT))))
                    .orElseGet(() -> Component.translatable("primordia.ui.tribe.train_kin.tip", more)));
        }
        return b;
    }

    /** DNA for more skill at a job. */
    FinePress mastery(TotemTabsPayload.Role r) {
        int cost = r.nextMasteryDna();
        FinePress b = FinePress.word(cost == TribeUpgrades.NEEDS_TOWN ? Tidepool.tr("tribe.needs_town") : cost < 0 ? Tidepool.tr("tribe.mastered") : Tidepool.tr("tribe.master", cost),
                () -> send(TotemActionPayload.UPGRADE, "mastery:" + r.role()));
        b.active = cost >= 0 && ClientState.dna() >= cost;
        return cost < 0 ? b : tip(b, Component.translatable("primordia.ui.tribe.master.tip", Math.round(TribeUpgrades.MASTERY_SKILL * 100), cost, ClientState.dna()));
    }

    // ---- the mouse and the keys ------------------------------------------------------------------------------------------

    private record Spot(double x, double y, double w, double h, String id) {
        boolean has(double mx, double my) { return mx >= x && mx < x + w && my >= y && my < y + h; }
    }

    private final List<Spot> pressable = new ArrayList<>();
    double mx, my;

    @Nullable
    private String under() {
        for (Spot s : pressable) if (s.has(mx, my)) return s.id();
        return null;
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

    @Override
    public void removed() { if (!(minecraft.screen instanceof CampView.Shown)) CampView.end(); }

    /** Struck while they look round, the player is back in their own eyes at once. */
    @Override
    public void tick() {
        if (minecraft.player == null || minecraft.player.hurtTime > 0 || !minecraft.player.isAlive()) onClose();
        else gather();
    }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float pt) {}

    @Nullable List<String> tip;
    private final List<Tag> tags = new ArrayList<>();

    /** A name over something in the world: where, up to two lines, and what a click on it chooses ("" for nothing). */
    private record Tag(double x, double y, String line, int colour, String under, int underColour, boolean chosen, String id) {
        int high() { return under.isEmpty() ? 12 : 22; }
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float pt) {
        mx = Fine.from(mouseX);
        my = Fine.from(mouseY);
        tip = null;
        tags.clear();
        String hot = under();
        pressable.clear();
        try (Fine f = Fine.open(g)) {
            g.fillGradient(0, 0, (int) Math.ceil(w), 60, 0x8A120B08, 0x00120B08);
            f.shade(0, factsY() - 34, w, h - factsY() + 34, 0xC8120B08, true);
            draw(f, pt, hot);
            drawTags(f);
        }
        for (var r : renderables) r.render(g, mouseX, mouseY, pt);
        if (tip != null) Theme.TRIBE.tooltip(g, font, tip, mouseX, mouseY, width, height);
    }

    /** The name of the page, and where the lines under it start. */
    double head(Fine f, String title) {
        f.say(Tidepool.title(Tidepool.fitTitle(font, title, (int) (w * 0.6))), EDGE, 9, WHITE, 0);
        return 24;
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

    private void drawTags(Fine f) {
        tags.sort(Comparator.comparing((Tag t) -> !t.chosen()).thenComparing(Comparator.comparingDouble((Tag t) -> t.y()).reversed())); // the chosen one and then the lowest stay put, and others make way upward
        List<Spot> laid = new ArrayList<>();
        for (Tag t : tags) {
            double tw = Math.max(font.width(t.line()), font.width(t.under())) + 8, x = Math.clamp(t.x() - tw / 2, EDGE, Math.max(EDGE, w - EDGE - tw)), y = Math.min(t.y() - t.high(), factsY() - 22 - t.high());
            for (int tries = 0; tries < 12; tries++) {
                double low = y;
                Spot over = null;
                for (Spot s : laid) if (x < s.x() + s.w() + 2 && s.x() < x + tw + 2 && low < s.y() + s.h() + 1 && s.y() < low + t.high() + 1) over = s;
                if (over == null) break;
                y = over.y() - t.high() - 2;
            }
            if (y < 38 && x < w * 0.5 || y < 4) continue; // it would lie on the page's own lines
            Spot s = new Spot(x, y, tw, t.high(), t.id());
            laid.add(s);
            boolean hot = !t.id().isEmpty() && s.has(mx, my);
            f.box(x, y, tw, t.high(), hot ? 0xC0281A12 : 0x96160F0B);
            if (t.chosen()) f.box(x, y + t.high(), tw, 1, GOLD);
            f.say(Component.literal(t.line()), x + tw / 2, y + 2, hot ? GOLD : t.colour(), 0.5);
            if (!t.under().isEmpty()) f.say(Component.literal(t.under()), x + tw / 2, y + 12, t.underColour(), 0.5);
            if (!t.id().isEmpty()) pressable.add(s);
        }
    }

    /** A name over a spot in the world, if it is in sight. */
    void tag(Vec3 at, String line, int colour, String under, int underColour, boolean chosen, String id) {
        double[] s = CampView.on(at);
        if (s == null) return;
        if (chosen) s[1] = Math.max(s[1], 62 / h); // what is chosen keeps its name, also with its top out of the picture
        if (s[0] < -0.02 || s[0] > 1.02 || s[1] < 0 || s[1] > 1) return;
        tags.add(new Tag(s[0] * w, s[1] * h, line, colour, under, underColour, chosen, id));
    }

    /** Lets whoever stands in the picture be clicked. */
    void body(Standing who, String id) {
        double[] low = CampView.on(who.feet()), high = CampView.on(who.feet().add(0, who.tall(), 0));
        if (low == null || high == null) return;
        double tall = (low[1] - high[1]) * h, wide = Math.max(10, tall * 0.7);
        pressable.add(new Spot(low[0] * w - wide / 2, high[1] * h, wide, tall, id));
    }

    double tileX(int i) { return EDGE + (i - first()) * STEP; }

    /** One place on the shelf, if it is in the window. */
    boolean tile(Fine f, int i, boolean on, String id) {
        if (i < first() || i >= first() + fits()) return false;
        double x = tileX(i), y = h - 38;
        Spot s = new Spot(x - 1, y - 1, STEP - 2, Fine.FRAME + 3, id);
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

    /** A job on the shelf: its tool and how many are at it. */
    void jobTile(Fine f, int i, TotemTabsPayload.Role q, boolean on) {
        if (!tile(f, i, on, q.role())) return;
        double x = tileX(i), y = h - 38;
        item(f, new ItemStack(net.minecraft.core.registries.BuiltInRegistries.ITEM.get(net.minecraft.resources.ResourceLocation.parse(q.icon()))), x, y);
        if (!q.unlocked()) f.box(x + 1, y + 1, Fine.FRAME - 2, Fine.FRAME - 2, 0xA0140D0B);
        else f.say(Component.literal(String.valueOf(q.count())), x + Fine.FRAME / 2.0 + 0.5, y + 24, q.count() < q.target() ? GOLD : q.count() == 0 ? SOFT : WHITE, 0.5);
    }
}
