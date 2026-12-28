package dev.primordia.neoforge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.primordia.core.galaxy.deep.ChartGlow;
import dev.primordia.core.galaxy.deep.MapBodies;
import dev.primordia.core.galaxy.deep.Pen;
import dev.primordia.core.progress.Diet;
import dev.primordia.core.voyage.ship.ChartShots;
import dev.primordia.neoforge.client.ui.Fine;
import dev.primordia.neoforge.client.ui.FinePress;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.data.PartDataLoader;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.voyage.Labs;
import dev.primordia.neoforge.voyage.VoyagePayloads;
import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;
import org.joml.Matrix4f;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The Lab's bench at work: its lamps down, the creatures lifted aboard stand in the room, light goes round the one picked, and over the
 * bench hangs the world it is from with everything that lives there (docs/ship-interiors.md).
 */
public class StudyScreen extends LitScreen {
    /** Teal, as the bench's own light. */
    private static final int LIGHT = 0x73FFE0;
    private static final long MOVES = 450;

    private record Aboard(String species, String name, String world, boolean studied, CreatureEntity body) {
        boolean wild() { return !species.isEmpty(); }
    }

    private record World(String id, String name, CompoundTag face, MapBodies.Looks looks, int found, int of, List<CreatureEntity> life, List<Boolean> known) {}

    private List<Aboard> aboard = List.of();
    private final Map<String, World> worlds = new HashMap<>();
    /** Bodies already made, so that hearing from the server again changes nothing in the picture. */
    private final Map<String, CreatureEntity> bodies0 = new HashMap<>();
    private int chosen;
    /** The species under study, and when it is done, by this computer's clock. */
    private String studying = "";
    private long done;
    /** How many seconds a study takes aboard this ship, and whether it needs somebody at the bench. */
    private int takes = Labs.STUDY_SECONDS;
    private boolean recorder;
    /** Where the light round the picked one comes from, and since when it moves. */
    @Nullable private double[] ringFrom;
    private long ringSince;
    private List<double[]> stands = List.of();

    public StudyScreen(CompoundTag t) {
        super(tr("title"), t.getCompound("Table"), ChartShots.LAB, 0.42);
        read(t);
    }

    private static String tr(String key, Object... args) {
        return Tidepool.tr("voyage.study." + key, args);
    }

    /** The server said how things stand: a study began, ended or was left. */
    void refresh(CompoundTag t) {
        String was = chosen() == null ? "" : key(chosen());
        read(t);
        for (int i = 0; i < aboard.size(); i++) if (key(aboard.get(i)).equals(was)) chosen = i;
        rebuildWidgets();
    }

    private static String key(Aboard a) {
        return a.species + "|" + a.name;
    }

    @Nullable
    private CreatureEntity known(CompoundTag t) {
        String id = t.getCompound("Body").toString();
        CreatureEntity c = bodies0.get(id);
        if (c == null && (c = body(t)) != null) bodies0.put(id, c);
        return c;
    }

    private void read(CompoundTag t) {
        List<Aboard> now = new ArrayList<>();
        List<String> order = aboard.stream().map(StudyScreen::key).toList();
        for (net.minecraft.nbt.Tag x : t.getList("Aboard", net.minecraft.nbt.Tag.TAG_COMPOUND)) {
            CompoundTag a = (CompoundTag) x;
            CreatureEntity c = known(a);
            if (c != null) now.add(new Aboard(a.getString("Species"), a.getString("Name"), a.getString("World"), a.getBoolean("Studied"), c));
        }
        // Those already standing there stay where they are: the one just studied doesn't jump.
        now.sort(java.util.Comparator.comparingInt(a -> order.contains(key(a)) ? order.indexOf(key(a)) : order.size()));
        aboard = now;
        chosen = Math.clamp(chosen, 0, Math.max(0, aboard.size() - 1));
        worlds.clear();
        for (net.minecraft.nbt.Tag x : t.getList("Worlds", net.minecraft.nbt.Tag.TAG_COMPOUND)) {
            CompoundTag w = (CompoundTag) x;
            List<CreatureEntity> life = new ArrayList<>();
            List<Boolean> known = new ArrayList<>();
            for (net.minecraft.nbt.Tag b : w.getList("Life", net.minecraft.nbt.Tag.TAG_COMPOUND)) {
                CreatureEntity c = known((CompoundTag) b);
                if (c == null) continue;
                life.add(c);
                known.add(((CompoundTag) b).getBoolean("Known"));
            }
            CompoundTag face = w.getCompound("Face");
            worlds.put(w.getString("Id"), new World(w.getString("Id"), w.getString("Name"), face, ball(face), w.getInt("Found"), w.getInt("Of"), life, known));
        }
        studying = t.getString("Studying");
        done = Util.getMillis() + t.getLong("Left") * 50;
        takes = Math.max(1, t.getInt("Seconds"));
        recorder = t.getBoolean("Recorder");
    }

    @Nullable
    private Aboard chosen() {
        return aboard.isEmpty() ? null : aboard.get(chosen);
    }

    /** The first of those in the picture: they stand there as many as there are places. */
    private int first() {
        return stands.isEmpty() ? 0 : chosen / stands.size() * stands.size();
    }

    private void choose(int i) {
        if (i != chosen && !stands.isEmpty()) {
            ringFrom = i / stands.size() == chosen / stands.size() ? ring() : null;
            ringSince = Util.getMillis();
        }
        chosen = i;
        Tidepool.click();
        rebuildWidgets();
    }

    @Override
    void step(int by) {
        if (aboard.size() > 1) choose(Math.floorMod(chosen + by, aboard.size()));
    }

    private boolean studying(Aboard a) {
        return a.wild() && a.species.equals(studying);
    }

    private int left() {
        return (int) Math.max(1, Math.ceil((done - Util.getMillis()) / 1000.0));
    }

    @Override
    protected void init() {
        super.init();
        look.ifPresent(l -> stands = piece == null ? List.of() : ChartShots.stands(floor, piece, l, ChartShots.STANDING));
        Aboard a = chosen();
        if (a == null || !a.wild() || a.studied || studying(a)) return;
        FinePress go = addRenderableWidget(FinePress.gold(tr("begin"), () -> PacketDistributor.sendToServer(new VoyagePayloads.StudyIt(a.species))));
        go.at(w - EDGE - go.wide(), w < NARROW ? factsY() - 4 : factsY() + 31);
    }

    // ---- the picture ------------------------------------------------------------------------------------------------------

    /** How high one is drawn: as high as it is, unless it is too large for the room. */
    private static double high(ChartShots.Look l, CreatureEntity c) {
        double tall = Math.max(0.3, c.getBbHeight()), wide = Math.max(c.getBbWidth(), c.genome().map(g -> g.spineLength() * c.getScale()).orElse(1.0));
        return tall * Math.min(1, Math.min(1.15 * l.size() / tall, 1.35 * l.size() / Math.max(0.1, wide)));
    }

    /** Where the light round the picked one is, on its way there; null when it stands nowhere. */
    @Nullable
    private double[] ring() {
        int at = chosen - first();
        if (at >= stands.size()) return null;
        double[] to = stands.get(at);
        double k = Math.min(1, (Util.getMillis() - ringSince) / (double) MOVES);
        k = k * k * (3 - 2 * k);
        if (ringFrom == null) return to;
        return new double[]{ringFrom[0] + (to[0] - ringFrom[0]) * k, ringFrom[1] + (to[1] - ringFrom[1]) * k, ringFrom[2] + (to[2] - ringFrom[2]) * k};
    }

    private double[] here(double[] at) {
        return new double[]{at[0] - cam.x, at[1] - cam.y, at[2] - cam.z};
    }

    @Override
    void room(PoseStack pose, MultiBufferSource.BufferSource buffers, Matrix4f view, ChartShots.Look l) {
        for (int i = 0; i < stands.size() && first() + i < aboard.size(); i++) {
            CreatureEntity c = aboard.get(first() + i).body;
            double[] feet = here(stands.get(i));
            creature(pose, buffers, c, feet, high(l, c), facing(feet), first() + i == chosen ? 1f : 0.72f);
        }
        buffers.endBatch();
        double[] at = ring();
        Aboard a = chosen();
        if (at == null || a == null) return;
        at = here(at);
        brush.begin(view);
        double r = 0.68 * l.size(), top = Math.max(0.7, high(l, a.body) + 0.15);
        boolean on = studying(a);
        // One bright line goes up it: slowly over a whole study, else just now and then.
        double up = on ? 1 - Math.clamp((done - Util.getMillis()) / (takes * 1000.0), 0, 1) : 0.5 - 0.5 * Math.cos(seconds() * 0.9);
        double[] rows = {0.02, 0.2 * top, 0.45 * top, 0.72 * top, top}, lit = {0.3, 0.17, 0.09, 0.04};
        brush.ink(Pen.Ink.SOLID, true);
        for (int i = 0; i < 32; i++) {
            double t = i * Math.PI / 16;
            if (a.studied || !a.wild()) ChartGlow.cube(brush, at[0] + r * Math.cos(t), at[1] + 0.02, at[2] + r * Math.sin(t), 0.03, 0.01, 0.03, 0x6B8F86);
            else ChartGlow.cube(brush, at[0] + r * Math.cos(t), at[1] + 0.02, at[2] + r * Math.sin(t), 0.045, 0.012, 0.045, LIGHT);
        }
        if (!a.studied && a.wild()) {
            brush.ink(Pen.Ink.GLASS, true);
            for (int i = 0; i < 32; i++) {
                double t = i * Math.PI / 16, u = t + Math.PI / 16;
                for (int j = 0; j < lit.length; j++) wall(at, r, t, u, rows[j], rows[j + 1], (on ? 1.5 : 1) * lit[j]);
                wall(at, r, t, u, 0.04 + up * (top - 0.08), 0.07 + up * (top - 0.08), 0.8);
                if (on) wall(at, r, t, u, 0.04, 0.04 + up * (top - 0.08), 0.1);
            }
        }
        brush.rest();
    }

    private void wall(double[] at, double r, double t, double u, double y0, double y1, double k) {
        double x = at[0] + r * Math.cos(t), z = at[2] + r * Math.sin(t), x1 = at[0] + r * Math.cos(u), z1 = at[2] + r * Math.sin(u);
        brush.patch(new double[]{x, at[1] + y0, z}, new double[]{x1, at[1] + y0, z1}, new double[]{x1, at[1] + y1, z1}, new double[]{x, at[1] + y1, z}, (int) (Math.min(1, k) * 255) << 24 | LIGHT);
    }

    @Nullable
    private World world() {
        Aboard a = chosen();
        return a == null ? null : worlds.get(a.world);
    }

    @Override
    void light(Pen pen, Matrix4f view, ChartShots.Look l, double k) {
        World w = world();
        double s = l.size();
        double[] c = hang(l, cam, -0.3, 0, 0.62 + Math.sin(seconds() * 0.8) * 0.01);
        double[] bench = hang(l, cam, -0.4, 0, -0.45);
        pen.glow(bench[0], bench[1], bench[2], 1.5 * s, LIGHT, 0.22 * k);
        pen.glow(c[0], c[1], c[2], 1.15 * s * k, LIGHT, 0.3 * k);
        if (w == null) return;
        globe(pen, w.id, w.looks, null, null, c, 0.3 * s * k, lamp(l), true);
        pen.ink(Pen.Ink.SOLID, true);
        for (int i = 0; i < 48; i++) {
            double t = i * Math.PI / 24 + seconds() * 0.12;
            ChartGlow.cube(pen, c[0] + Math.cos(t) * 0.62 * s, c[1] + 0.12 * s * Math.sin(t), c[2] + Math.sin(t) * 0.62 * s, 0.006 * s, 0.003 * s, 0.006 * s, 0x66E6F2);
        }
        for (int i = 0; i < 26; i++) for (int j = 0; j < 6; j++) { // the light it hangs in, from the bench up
            double t = j * Math.PI / 3 + i * 0.2 + seconds() * 0.3, r = (0.04 + 0.012 * i) * s;
            double[] p = hang(l, cam, -0.3, 0, -0.37 + 0.03 * i);
            ChartGlow.cube(pen, p[0] + r * Math.cos(t), p[1], p[2] + r * Math.sin(t), 0.003 * s, 0.003 * s, 0.003 * s, 0x59CCE6);
        }
        for (int i = 0; i < w.life.size(); i++) {
            double[] q = row(l, i, w.life.size());
            for (int j = 0; j < 12; j++) {
                double t = j * Math.PI / 6;
                ChartGlow.cube(pen, q[0] + 0.1 * s * Math.cos(t), q[1] - 0.012 * s, q[2] + 0.1 * s * Math.sin(t), 0.012 * s, 0.004 * s, 0.012 * s, 0x66E6F2);
            }
        }
    }

    /** Where one of a world's species stands, in a bow under it. */
    private double[] row(ChartShots.Look l, int i, int n) {
        double t = i - (n - 1) / 2.0;
        return hang(l, cam, -0.6, t * Math.min(0.3, 1.8 / n), 0.04 + 0.17 * Math.pow(t / Math.max(1, (n - 1) / 2.0), 2));
    }

    @Override
    void solids(PoseStack pose, MultiBufferSource.BufferSource buffers, ChartShots.Look l) {
        World w = world();
        if (w == null) return;
        for (int i = 0; i < w.life.size(); i++) {
            CreatureEntity c = w.life.get(i);
            double[] q = row(l, i, w.life.size());
            double wide = c.genome().map(g -> g.spineLength() * c.getScale()).orElse(1.0) / Math.max(0.2, c.getBbHeight());
            creature(pose, buffers, c, q, Math.min(0.24, 0.32 / Math.max(0.1, wide)) * l.size(), facing(q), w.known.get(i));
        }
    }

    // ---- the words --------------------------------------------------------------------------------------------------------

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float pt) {
        mx = Fine.from(mouseX);
        my = Fine.from(mouseY);
        if (!studying.isEmpty() && Util.getMillis() > done + 5000) studying = ""; // the server says so sooner, unless it couldn't
        try (Fine f = Fine.open(g)) {
            g.fillGradient(0, 0, (int) Math.ceil(w), 60, 0x8A120B08, 0x00120B08);
            f.shade(0, factsY() - 30, w, h - factsY() + 30, 0xC8120B08, true);
            f.say(Tidepool.title(tr("title")), EDGE, 9, WHITE, 0);
            line(f, tr("how"), 24, SOFT);
            tags.clear();
            look.ifPresent(l -> {
                for (int i = 0; i < stands.size() && first() + i < aboard.size(); i++) {
                    Aboard a = aboard.get(first() + i);
                    double[] at = here(stands.get(i));
                    at[1] += high(l, a.body) + 0.1;
                    tag(f, first() + i, a.name, tr(studying(a) ? "now" : a.studied ? "studied" : a.wild() ? "new" : a.world.isEmpty() ? "stray_short" : "tame"), at, first() + i == chosen, a.studied ? GOOD : SOFT);
                }
            });
            facts(f);
        }
        for (var r : renderables) r.render(g, mouseX, mouseY, pt);
    }

    private void facts(Fine f) {
        Aboard a = chosen();
        if (a == null) return;
        double y = factsY();
        f.say(Component.literal(a.name), EDGE, y, GOLD, 0);
        if (aboard.size() > 1) f.say(Component.literal(tr("of", chosen + 1, aboard.size())), EDGE + font.width(a.name) + 8, y, SOFT, 0);
        World w = world();
        var genome = a.body.genome().orElse(null);
        if (w == null || genome == null) {
            line(f, tr("stray"), y + 13, WHITE);
            return;
        }
        line(f, tr(Diet.of(genome, PartDataLoader.INSTANCE).id(), w.name), y + 13, WHITE);
        if (studying(a)) line(f, tr(recorder ? "recorder" : "left", left()), y + 26, GOLD);
        else if (a.studied) {
            var taste = JournalScreen.taste(genome);
            line(f, tr("likes", taste.likes().stream().map(d -> d.displayName).collect(java.util.stream.Collectors.joining(", ")), JournalScreen.itemName(taste.food()), taste.dislike().displayName), y + 26, WHITE);
        } else line(f, a.wild() ? tr("tells", takes) : tr("owned"), y + 26, WHITE);
        line(f, tr("found", w.found, w.of, w.name), y + 39, SOFT);
    }

    // ---- what is pressed --------------------------------------------------------------------------------------------------

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        if (super.mouseClicked(x, y, button)) return true;
        if (button != 0 || look.isEmpty()) return false;
        mx = Fine.from(x);
        my = Fine.from(y);
        for (Tag t : tags) if (t.has(mx, my)) {
            choose(t.which());
            return true;
        }
        for (int i = 0; i < stands.size() && first() + i < aboard.size(); i++) {
            double[] at = stands.get(i);
            double high = high(look.get(), aboard.get(first() + i).body);
            var middle = new net.minecraft.world.phys.Vec3(at[0], at[1] + high / 2, at[2]);
            double[] on = CampView.on(middle);
            if (on == null || Math.hypot(mx - on[0] * w, my - on[1] * h) > Math.max(0.35, high / 2) * CampView.perBlock(middle) * h) continue;
            choose(first() + i);
            return true;
        }
        return false;
    }
}
