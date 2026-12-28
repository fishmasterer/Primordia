package dev.primordia.neoforge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.primordia.core.galaxy.Star;
import dev.primordia.core.galaxy.deep.ChartGlow;
import dev.primordia.core.galaxy.deep.MapBodies;
import dev.primordia.core.galaxy.deep.Pen;
import dev.primordia.core.voyage.EmpireJob;
import dev.primordia.core.voyage.Hull;
import dev.primordia.core.voyage.ShipMesh;
import dev.primordia.core.voyage.Spice;
import dev.primordia.core.voyage.ship.ChartShots;
import dev.primordia.core.voyage.ship.ShipLayout;
import dev.primordia.neoforge.client.ui.Fine;
import dev.primordia.neoforge.client.ui.FinePress;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.voyage.Crates;
import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import org.joml.Matrix4f;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;

/**
 * Where to next: the lamps of the Chart room go down and the galaxy hangs over its table, with every place that has a job or prices for the
 * reader over it, and their ship on its way to the one they choose (docs/ship-interiors.md). It only reads: the helm sets the course.
 */
public class ChartTableScreen extends LitScreen {
    /** The disc is the same for everyone and takes a while to make, so it is kept. */
    @Nullable private static CompletableFuture<ChartGlow.Disc> disc;
    /** How long a world takes from one place in the light to the next, in milliseconds, and how high the ship's way bows. */
    private static final long MOVES = 700;
    private static final double BOW = 0.5;

    /** A place on the chart: how it looks, what is to be done there, and what was seen there. */
    private static final class Place {
        String id, name;
        int star, jumps;
        @Nullable MapBodies.Looks looks;
        @Nullable CompoundTag face, line;
        Star.Kind kind;
        final List<CompoundTag> jobs = new ArrayList<>();
        final List<CreatureEntity> life = new ArrayList<>();
        final List<Boolean> known = new ArrayList<>();
        /** Where it goes in the light, where it comes from, and since when; null while it isn't shown. */
        @Nullable ChartShots.Slot to, from;
        long since;

        Place(CompoundTag t) {
            id = t.getString("Id");
            name = id.equals(dev.primordia.core.voyage.PlanetRules.HOME) ? tr("home") : t.getString("Name");
            star = t.contains("Star") ? t.getInt("Star") : -1;
            jumps = t.getInt("Jumps");
            kind = Star.Kind.byId(t.getString("Kind"));
            face = t.contains("Face") ? t.getCompound("Face") : null;
            looks = t.contains("Kind") ? null : ball(face == null ? new CompoundTag() : face);
            line = t.contains("Line") ? t.getCompound("Line") : null;
            for (net.minecraft.nbt.Tag j : t.getList("Jobs", net.minecraft.nbt.Tag.TAG_COMPOUND)) jobs.add((CompoundTag) j);
            for (net.minecraft.nbt.Tag b : t.getList("Life", net.minecraft.nbt.Tag.TAG_COMPOUND)) {
                CreatureEntity c = body((CompoundTag) b);
                if (c == null) continue;
                life.add(c);
                known.add(((CompoundTag) b).getBoolean("Known"));
            }
        }

        void go(@Nullable ChartShots.Slot slot) {
            if (java.util.Objects.equals(slot, to)) return;
            // One that wasn't there comes up out of the disc.
            from = slot == null ? null : to == null ? new ChartShots.Slot(slot.on() * 0.6, slot.right() * 0.6, 0, 0.01) : now();
            to = slot;
            since = Util.getMillis();
        }

        ChartShots.Slot now() {
            double k = Math.min(1, (Util.getMillis() - since) / (double) MOVES);
            return from.toward(to, k * k * (3 - 2 * k));
        }

        /** Whether there is something to carry there or to buy. */
        boolean cargo() {
            return line != null || jobs.stream().anyMatch(j -> EmpireJob.Kind.byId(j.getString("Kind")).filter(k -> k == EmpireJob.Kind.DELIVER || k == EmpireJob.Kind.BRING || k == EmpireJob.Kind.ROUND).isPresent());
        }
    }

    private final CompoundTag chart;
    private final List<Place> places = new ArrayList<>();
    private final Place here;
    private final ShipLayout ship;
    private int chosen;
    private List<Integer> beside = List.of();
    /** Which of the chosen place's jobs is told. */
    private int job;

    public ChartTableScreen(CompoundTag chart) {
        super(tr("title"), chart.getCompound("Table"), ChartShots.CHART, 0.58);
        this.chart = chart;
        CompoundTag table = chart.getCompound("Table");
        here = new Place(table.getCompound("Here"));
        for (net.minecraft.nbt.Tag t : table.getList("Places", net.minecraft.nbt.Tag.TAG_COMPOUND)) places.add(new Place((CompoundTag) t));
        ship = ShipLayout.decode(chart.getString("Design")).orElseGet(() -> ShipLayout.starter(Hull.DART));
        if (disc == null || disc.isCompletedExceptionally()) disc = CompletableFuture.supplyAsync(ChartGlow::disc, Util.backgroundExecutor());
        // The first that is somewhere else than here.
        for (int i = places.size() - 1; i >= 0; i--) if (!places.get(i).id.equals(here.id)) chosen = i;
        here.go(ChartShots.HERE);
        lay();
    }

    private static String tr(String key, Object... args) {
        return Tidepool.tr("voyage.table." + key, args);
    }

    private void lay() {
        beside = ChartShots.beside(places.size(), chosen, beside);
        for (int i = 0; i < places.size(); i++) {
            int slot = beside.indexOf(i);
            places.get(i).go(i == chosen ? ChartShots.CHOSEN : slot >= 0 && !places.get(i).id.equals(here.id) ? ChartShots.OTHERS.get(slot) : null);
        }
    }

    @Nullable
    private Place chosen() {
        return places.isEmpty() ? null : places.get(chosen);
    }

    private void choose(int i) {
        if (i == chosen && places.get(i).jobs.size() > 1) job = (job + 1) % places.get(i).jobs.size();
        else job = 0;
        chosen = i;
        lay();
        Tidepool.click();
    }

    @Override
    void step(int by) {
        if (places.size() > 1) choose(Math.floorMod(chosen + by, places.size()));
    }

    @Override
    protected void init() {
        super.init();
        FinePress map = addRenderableWidget(FinePress.gold(tr("map"), () -> {
            GalaxyMapScreen to = new GalaxyMapScreen(chart);
            Place p = chosen();
            minecraft.setScreen(to);
            if (p != null) to.showPlace(p.star, p.id);
        }));
        map.at(w - EDGE - map.wide(), w < NARROW ? factsY() - 4 : factsY() + 31);
    }

    // ---- the picture ------------------------------------------------------------------------------------------------------

    private double[] at(ChartShots.Look l, Place p) {
        ChartShots.Slot s = p.now();
        double bob = Math.sin(seconds() * 0.9 + (p.id.hashCode() & 7)) * 0.012;
        return hang(l, cam, s.on(), s.right(), s.up() + bob);
    }

    private List<Place> shown() {
        List<Place> out = new ArrayList<>(places.stream().filter(p -> p.to != null).toList());
        if (out.stream().noneMatch(p -> p.id.equals(here.id) && p.to == ChartShots.CHOSEN)) out.add(here);
        return out;
    }

    /** Where the ship is on its way and where it goes, from the eye; null when it goes nowhere. */
    @Nullable
    private double[][] way(ChartShots.Look l) {
        Place p = chosen();
        if (p == null || p.id.equals(here.id)) return null;
        ChartShots.Slot s = p.now();
        double[] a = at(l, here), b = hang(l, cam, s.on(), s.right() - s.r() * 1.15, s.up());
        return new double[][]{a, b};
    }

    @Override
    void light(Pen pen, Matrix4f view, ChartShots.Look l, double k) {
        double size = l.size() * (0.3 + 0.7 * k);
        double[] c = hang(l, cam, 0, 0, 0), lamp = lamp(l), a = l.ahead();
        pen.glow(c[0], c[1] + 0.3 * size, c[2], 3.2 * size, 0x2A4AA0, 0.5 * k);
        ChartGlow.Disc d = disc != null && disc.isDone() && !disc.isCompletedExceptionally() ? disc.join() : null;
        Matrix4f lies = new Matrix4f(view).translate((float) c[0], (float) c[1], (float) c[2]).rotate((float) Math.toRadians(5), (float) -a[1], 0, (float) a[0])
                .rotateY((float) (seconds() / 90)).scale((float) size);
        if (d != null) {
            brush.rest();
            brush.begin(lies);
            ChartGlow.stars(pen, d);
            brush.rest();
            brush.begin(view);
        }
        for (Place p : shown()) {
            double[] at = at(l, p);
            double r = p.now().r() * l.size() * k;
            globe(pen, p.id, p.looks, p.face, p.kind, at, r, lamp, p.to == ChartShots.CHOSEN);
            pen.ink(Pen.Ink.SOLID, true);
            if (p.to != ChartShots.CHOSEN) ChartGlow.beam(pen, at[0], c[1] + 0.05, at[1] - r - 0.05, at[2], l.size());
        }
        double[][] way = way(l);
        if (way != null) {
            pen.ink(Pen.Ink.SOLID, true);
            double gone = gone();
            for (int i = 3; i < 60; i++) {
                double[] q = ChartShots.way(way[0], way[1], i / 60.0, BOW * l.size());
                boolean behind = i / 60.0 < gone;
                double r = (behind ? 0.013 : 0.009) * l.size();
                ChartGlow.cube(pen, q[0], q[1], q[2], r, r, r, behind ? 0xFFDB6B : 0xF2B857);
            }
        }
        if (d != null) {
            brush.rest();
            brush.begin(lies);
            ChartGlow.milk(pen, d, 0.8 * k);
            brush.rest();
            brush.begin(view);
        }
        pen.glow(c[0], c[1] + 0.06, c[2], 0.6 * size, 0xFFDB9E, 0.4 * k);
    }

    /** How far the ship is on its way, 0 to 1: it flies there again and again. */
    private double gone() {
        double t = seconds() % 9 / 9;
        return 0.16 + 0.64 * Math.min(1, t * 1.25);
    }

    @Override
    void solids(PoseStack pose, MultiBufferSource.BufferSource buffers, ChartShots.Look l) {
        double[] a = l.ahead();
        for (Place p : shown()) {
            double[] at = at(l, p);
            double r = p.now().r() * l.size();
            if (p.cargo() && p.to != ChartShots.CHOSEN) // before it, down to its right
                block(pose, buffers, Crates.CRATE.get().defaultBlockState(), new double[]{at[0] + (-a[0] - a[1]) * r * 0.9, at[1] - r * 0.75, at[2] + (-a[1] + a[0]) * r * 0.9}, r * 0.8, (float) (seconds() * 24 % 360));
        }
        double[][] way = way(l);
        if (way != null) {
            double gone = gone();
            double[] q = ChartShots.way(way[0], way[1], gone, BOW * l.size()), next = ChartShots.way(way[0], way[1], gone + 0.05, BOW * l.size());
            double x = next[0] - q[0], y = next[1] - q[1], z = next[2] - q[2], flat = Math.hypot(x, z);
            ShipMesh.Frame f = ShipMesh.model(ship).frame();
            float size = (float) (0.5 * l.size() / (2 * Math.max(f.hl(), f.hw())));
            pose.pushPose();
            pose.translate(q[0], q[1], q[2]);
            pose.mulPose(Axis.YP.rotation((float) Math.atan2(x, z)));
            pose.mulPose(Axis.XP.rotation((float) -Math.atan2(y, flat)));
            pose.mulPose(Axis.ZP.rotationDegrees(-24)); // it leans, so that it is seen from above
            pose.scale(size, size, size);
            pose.translate(0, -f.high() / 2, 0);
            ShipClient.ShipRenderer.draw(ship, pose, buffers, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, ship.trimPaint());
            pose.popPose();
        }
        // Those a survey is after stand on their world, the ones not found yet as shadows.
        Place p = chosen();
        if (p == null || p.life.isEmpty()) return;
        double[] at = at(l, p);
        double r = p.now().r() * l.size();
        int n = p.life.size();
        for (int i = 0; i < n; i++) {
            double side = (i - (n - 1) / 2.0) * Math.min(0.27, 1.1 / n) * l.size(), near = 0.12 * l.size(), up = Math.sqrt(Math.max(0, r * r - side * side - near * near)) - 0.012;
            double[] feet = {at[0] - a[0] * near - a[1] * side, at[1] + up, at[2] - a[1] * near + a[0] * side};
            creature(pose, buffers, p.life.get(i), feet, 0.2 * l.size(), facing(feet), p.known.get(i));
        }
    }

    // ---- the words --------------------------------------------------------------------------------------------------------

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float pt) {
        mx = Fine.from(mouseX);
        my = Fine.from(mouseY);
        try (Fine f = Fine.open(g)) {
            g.fillGradient(0, 0, (int) Math.ceil(w), 60, 0x8A120B08, 0x00120B08);
            f.shade(0, factsY() - 30, w, h - factsY() + 30, 0xC8120B08, true);
            f.say(Tidepool.title(tr("title")), EDGE, 9, WHITE, 0);
            line(f, tr(places.isEmpty() ? "none" : "how"), 24, SOFT);
            tags.clear();
            look.ifPresent(l -> names(f, l));
            facts(f);
        }
        for (var r : renderables) r.render(g, mouseX, mouseY, pt);
    }

    private void names(Fine f, ChartShots.Look l) {
        for (Place p : shown()) {
            double[] at = at(l, p);
            boolean on = p.to == ChartShots.CHOSEN, ours = p == here;
            at[1] += p.now().r() * l.size() + (on && !p.life.isEmpty() ? 0.26 * l.size() : 0.02);
            tag(f, ours ? -1 : places.indexOf(p), p.name, ours ? tr("here") : Tidepool.fit(font, about(p), 120), at, on, SOFT);
        }
    }

    /** What there is at a place, in a few words. */
    private String about(Place p) {
        if (p.jobs.size() > 1) return tr("jobs", p.jobs.size());
        if (p.jobs.size() == 1) return HailScreen.jobLine(p.jobs.get(0));
        return p.line == null ? "" : prices(p.line);
    }

    /** What a post bought and sold: the spice it paid the most for, and its own. */
    private static String prices(CompoundTag line) {
        CompoundTag buys = line.getCompound("Buys");
        String best = buys.getAllKeys().stream().max(java.util.Comparator.comparingInt(buys::getInt)).flatMap(Spice::byId)
                .map(s -> tr("buys", HailScreen.spiceName(s), Tidepool.number(buys.getInt(s.id)))).orElse("");
        String sells = Spice.byId(line.getString("Sells")).map(s -> line.getBoolean("Colony") ? tr("stored", line.getInt("Stock"), HailScreen.spiceName(s))
                : tr("sells", HailScreen.spiceName(s), Tidepool.number(line.getInt("Price")))).orElse("");
        return best.isEmpty() ? sells : sells.isEmpty() ? best : best + ". " + sells;
    }

    private void facts(Fine f) {
        Place p = chosen();
        if (p == null) return;
        double y = factsY();
        f.say(Component.literal(p.name), EDGE, y, GOLD, 0);
        if (places.size() > 1) f.say(Component.literal(tr("of", chosen + 1, places.size())), EDGE + font.width(p.name) + 8, y, SOFT, 0);
        y += 13;
        if (!p.jobs.isEmpty()) {
            CompoundTag j = p.jobs.get(Math.min(job, p.jobs.size() - 1));
            int need = j.getInt("Need"), have = Math.min(need, j.getInt("Have"));
            String said = tr("for", HailScreen.jobLine(j), j.getString("Giver"));
            line(f, need > 1 ? said + " " + tr("done", have, need) : said, y, WHITE);
            y += 13;
            String pays = tr("pays", Tidepool.money(j.getInt("Pay")));
            if (j.contains("Left")) pays += " " + (j.getInt("Left") == 1 ? tr("last_day") : tr("days", j.getInt("Left")));
            line(f, pays, y, j.contains("Left") && j.getInt("Left") == 1 ? BAD : WHITE);
            y += 13;
        }
        if (p.line != null) {
            long ago = p.line.getLong("Ago");
            line(f, prices(p.line) + ". " + (ago == 0 ? tr("today") : ago == 1 ? tr("yesterday") : tr("ago", ago)), y, SOFT);
            y += 13;
        }
        String far = p.jumps == 0 ? tr("near") : p.jumps == 1 ? tr("jump") : tr("jumps", p.jumps);
        line(f, p.jobs.size() > 1 ? far + " " + tr("more", p.jobs.size() - 1) : far, y, SOFT);
    }

    // ---- what is pressed --------------------------------------------------------------------------------------------------

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        if (super.mouseClicked(x, y, button)) return true;
        mx = Fine.from(x);
        my = Fine.from(y);
        if (button != 0) return false;
        for (LitScreen.Tag t : tags) if (t.which() >= 0 && t.has(mx, my)) {
            choose(t.which());
            return true;
        }
        if (look.isEmpty()) return false;
        for (Place p : shown()) {
            if (p == here) continue;
            double[] at = at(look.get(), p), on = CampView.on(new net.minecraft.world.phys.Vec3(at[0], at[1], at[2]).add(cam));
            if (on == null) continue;
            double r = p.now().r() * look.get().size() * CampView.perBlock(new net.minecraft.world.phys.Vec3(at[0], at[1], at[2]).add(cam)) * h;
            if (Math.hypot(mx - on[0] * w, my - on[1] * h) > r + 3) continue;
            choose(places.indexOf(p));
            return true;
        }
        return false;
    }
}
