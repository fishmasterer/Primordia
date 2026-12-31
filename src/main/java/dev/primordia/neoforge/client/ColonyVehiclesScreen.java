package dev.primordia.neoforge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.primordia.core.civ.vehicle.FrameStats;
import dev.primordia.core.civ.vehicle.VehicleDesign;
import dev.primordia.core.civ.vehicle.VehicleMesh;
import dev.primordia.core.tribe.CampShots;
import dev.primordia.neoforge.client.ui.Fine;
import dev.primordia.neoforge.client.ui.FinePress;
import dev.primordia.neoforge.client.ui.Tidepool;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/**
 * The vehicles of a colony (docs/colonies.md, "Vehicles"): the player's own designs stand side by side before its Outpost block, to be built by
 * its Works, or those that are there already, to be sent for spice or minerals.
 */
public final class ColonyVehiclesScreen extends ColonyPlaceScreen {
    private enum Show { HAULERS, WAR, ALL, HERE }

    /** As many stand there at once, so far apart; and how wide and tall one is drawn at most, in blocks. */
    private static final int STANDS = 3;
    private static final double APART = 5.2, WIDEST = 4.4, TALLEST = 3.4, PAD = 0.12;
    /** How far they are turned from facing the viewer, in degrees. */
    private static final float TURNED = 60;

    /** A design, or a vehicle that is there. */
    private record Row(String id, CompoundTag of, boolean here, @Nullable VehicleDesign looks, Size size) {
        String name() { return of.getString("Name"); }

        boolean hauls() { return of.getInt("Brings") > 0; }

        boolean armed() { return of.getBoolean("Armed"); }
    }

    /** How much smaller one is drawn, and how high it is then. */
    private record Size(float scale, double tall) {}

    private Show show;
    private String picked = "";
    private List<Row> rows = List.of();

    private ColonyVehiclesScreen(CompoundTag data) {
        super(Component.literal(tr("tab_vehicles")), data);
        show = Show.ALL;
        for (Show s : List.of(Show.HAULERS, Show.WAR)) if (!rows(s).isEmpty()) {
            show = s;
            break;
        }
    }

    static void open(CompoundTag data) { Minecraft.getInstance().setScreen(new ColonyVehiclesScreen(data)); }

    private CompoundTag cars() { return data.getCompound("Vehicles"); }

    private List<Row> rows(Show which) {
        List<Row> out = new ArrayList<>();
        boolean here = which == Show.HERE;
        for (Tag x : cars().getList(here ? "Here" : "Designs", Tag.TAG_COMPOUND)) {
            CompoundTag t = (CompoundTag) x;
            if (which == Show.HAULERS && t.getInt("Brings") == 0 || which == Show.WAR && !t.getBoolean("Armed")) continue;
            String code = t.getString("Design");
            // One that is out of sight looks like the design of its name.
            if (code.isEmpty()) for (Tag d : cars().getList("Designs", Tag.TAG_COMPOUND)) if (((CompoundTag) d).getString("Name").equals(t.getString("Name"))) code = ((CompoundTag) d).getString("Design");
            VehicleDesign d = VehicleDesign.decode(code).orElse(null);
            out.add(new Row(t.getUUID("Id").toString(), t, here, d, d == null ? new Size(1, 1) : size(d)));
        }
        return out;
    }

    private static Size size(VehicleDesign d) {
        double wide, deep, tall, size = FrameStats.size(d);
        if (d.frame() != null) {
            FrameStats.Box box = FrameStats.box(d.frame().layout());
            double[] l = FrameStats.length(d.frame().layout());
            wide = box.wide();
            tall = box.tall();
            deep = 2 * Math.max(Math.abs(l[0]), Math.abs(l[1]));
        } else {
            wide = deep = tall = 1;
            for (VehicleMesh.Piece p : VehicleMesh.pieces(d, 0, false, 0)) {
                wide = Math.max(wide, 2 * size * (Math.abs(p.x()) + p.hx()));
                deep = Math.max(deep, 2 * size * (Math.abs(p.z()) + p.hz()));
                tall = Math.max(tall, size * (p.y() + p.hy()));
            }
        }
        double turn = Math.toRadians(TURNED), across = deep * Math.sin(turn) + wide * Math.cos(turn), less = Math.min(1, Math.min(WIDEST / across, TALLEST / tall));
        return new Size((float) (size * less), tall * less);
    }

    @Nullable
    private Row row() { return rows.stream().filter(r -> r.id().equals(picked)).findFirst().orElse(null); }

    /** How many of this name are there. */
    private int built(Row r) { return (int) cars().getList("Here", Tag.TAG_COMPOUND).stream().filter(x -> ((CompoundTag) x).getString("Name").equals(r.name())).count(); }

    private int count(String is) { return (int) rows(Show.HERE).stream().filter(r -> is.equals("war") ? r.armed() : r.hauls()).count(); }

    // ---- what can be done -------------------------------------------------------------------------------------------------

    private boolean free() { return minecraft.player.getAbilities().instabuild; }

    /** Why this design can't be built now, or an empty text. */
    private String stops(Row r) {
        CompoundTag v = cars();
        if (!v.getBoolean("Works")) return tr("vehicles_works");
        if (!v.getBoolean("May")) return tr("vehicles_may");
        if (!v.getString("Building").isEmpty()) return tr("vehicles_building", v.getString("Building"));
        if (free()) return "";
        for (Tag x : r.of().getList("Cost", Tag.TAG_COMPOUND)) {
            CompoundTag c = (CompoundTag) x;
            if (c.getInt("Have") < c.getInt("N")) return tr("vehicles_lacks", c.getInt("N") - c.getInt("Have"), c.getString("Item"));
        }
        return v.getInt("Money") < r.of().getInt("Price") ? tr("vehicles_lacks", Tidepool.number(r.of().getInt("Price") - v.getInt("Money")), Tidepool.tr("money.name")) : "";
    }

    private boolean minerals(Row r) { return r.of().getString("Job").equals("MINERALS"); }

    /** Whether the gold button does something for it. */
    private boolean can(@Nullable Row r) { return r != null && (r.here() ? r.hauls() && (minerals(r) || cars().getBoolean("Mineral")) : stops(r).isEmpty()); }

    private void act() {
        Row r = row();
        if (can(r)) send(r.here() ? "haul" : "build", r.id());
    }

    // ---- the page ---------------------------------------------------------------------------------------------------------

    private void read() {
        rows = rows(show);
        if (row() == null) picked = rows.isEmpty() ? "" : rows.get(0).id();
    }

    @Override
    List<String> ids() { return rows.stream().map(Row::id).toList(); }

    @Override
    String chosen() { return picked; }

    @Override
    void press(String id) {
        if (id.equals(picked)) act(); // a second click does what the gold button does
        else {
            picked = id;
            Tidepool.click();
            rebuildWidgets();
        }
    }

    @Override
    void step(int by) {
        if (rows.isEmpty()) return;
        picked = rows.get(Math.floorMod(ids().indexOf(picked) + by, rows.size())).id();
        rebuildWidgets();
    }

    @Override
    double wordsY() { return h - 76; }

    private double stripY() { return h - 61; }

    @Override
    double shadeY() { return wordsY() - 14; }

    @Override
    void buttons() {
        read();
        FinePress leave = leaves();
        addRenderableWidget(leave).at(w - EDGE - leave.wide(), wordsY());
        List<FinePress> pages = new ArrayList<>();
        for (Show s : Show.values()) {
            String key = "vehicles_show_" + s.name().toLowerCase(java.util.Locale.ROOT);
            pages.add(FinePress.word(s == Show.HERE ? tr(key, cars().getList("Here", Tag.TAG_COMPOUND).size()) : tr(key), () -> {
                show = s;
                picked = "";
                rebuildWidgets();
            }).on(() -> show == s));
        }
        words(pages, w - EDGE - leave.wide() - 12);
        Row r = row();
        FinePress gold = FinePress.gold(tr(show != Show.HERE ? "vehicles_build" : r != null && minerals(r) ? "vehicles_to_spice" : "vehicles_to_minerals"), this::act);
        gold.active = can(r);
        end(1, tip(gold, Component.literal(show != Show.HERE ? tr("vehicles_pays") : r != null && r.hauls() && !can(r) ? tr("vehicles_no_minerals") : tr("vehicles_haul_tip"))));
    }

    // ---- the picture ------------------------------------------------------------------------------------------------------

    /** Those who stand there now, with the chosen one among them. */
    private List<Row> shown() {
        int from = Math.clamp(ids().indexOf(picked) - 1, 0, Math.max(0, rows.size() - STANDS));
        return rows.subList(from, Math.min(rows.size(), from + STANDS));
    }

    private Vec3 stand(int i, int of) { return floor(CampShots.spot(yard.middle(), yard.dir(), 0, (i - (of - 1) / 2.0) * APART)); }

    @Override
    void gather() {
        double half = APART + WIDEST / 2 + 0.3;
        ground(half);
        CampShots.Shot shot = yard.shot(half, aspect());
        CampView.to(shot);
        cast(new ArrayList<>(), new ArrayList<>(), others(), shot.eye());
        CampView.more(this::vehicles);
    }

    private void vehicles(PoseStack pose, Vec3 cam, MultiBufferSource.BufferSource buffers) {
        if (minecraft == null || minecraft.level == null || yard == null) return;
        List<Row> now = shown();
        double t = Util.getMillis() / 50.0;
        for (int i = 0; i < now.size(); i++) {
            int light = begin(pose, cam, stand(i, now.size()));
            block(pose, buffers, light, Blocks.DEEPSLATE_TILES.defaultBlockState(), -WIDEST / 2, 0, -1.7, WIDEST, PAD, 3.4);
            VehicleDesign d = now.get(i).looks();
            if (d != null) {
                float scale = now.get(i).size().scale();
                pose.pushPose();
                pose.translate(0, PAD, 0);
                pose.mulPose(Axis.YP.rotationDegrees(TURNED));
                pose.scale(scale, scale, scale);
                if (d.frame() != null) VehicleRenderer.drawFrame(d.frame().layout(), pose, buffers, light, OverlayTexture.NO_OVERLAY);
                else VehicleRenderer.drawAll(d, VehicleMesh.pieces(d, t, false, 0), pose, buffers, light, OverlayTexture.NO_OVERLAY, t);
                pose.popPose();
            }
            pose.popPose();
        }
    }

    // ---- the words --------------------------------------------------------------------------------------------------------

    @Override
    void draw(Fine f, float pt, @Nullable String hot) {
        CompoundTag v = cars();
        title(f, tr("vehicles_title", planet()), false);
        String building = v.getString("Building");
        line(f, building.isEmpty() ? tr("vehicles_from") : tr("vehicles_building", building), EDGE, titleY() + 15, half(), building.isEmpty() ? SOFT : GOOD);
        Row r = row();
        List<Row> now = shown();
        for (int i = 0; i < now.size(); i++) {
            Row x = now.get(i);
            Vec3 at = stand(i, now.size());
            boolean on = x.id().equals(picked);
            int n = x.here() ? 0 : built(x);
            String under = x.here() ? tr(x.of().getBoolean("Down") ? "vehicles_down" : x.hauls() ? minerals(x) ? "vehicles_on_minerals" : "vehicles_on_spice" : x.armed() ? "vehicles_on_guard" : "vehicles_idle")
                    : n > 0 && !on ? tr("vehicles_built", n) : price(x);
            tag(at.add(0, x.size().tall() + PAD + 0.4, 0), x.name(), on ? GOLD : WHITE, under, x.of().getBoolean("Down") ? BAD : x.here() || n > 0 && !on ? GOOD : SOFT, on, x.id());
            thing(at.add(0, x.size().tall() / 2, 0), WIDEST * 0.9, x.id());
        }
        if (show == Show.HERE) hauled(f);
        else if (r != null) {
            stored(f, r);
            strip(f, r);
        }
        if (r == null) {
            facts(f, tr(show == Show.HERE ? "vehicles_none" : v.getList("Designs", Tag.TAG_COMPOUND).isEmpty() ? "vehicles_no_designs" : show == Show.WAR ? "vehicles_no_war" : "vehicles_no_haulers"), WHITE,
                    show == Show.HERE ? tr("vehicles_stays", planet()) : tr("vehicles_workshop"), SOFT);
            return;
        }
        String does = r.here() && r.hauls() ? tr(minerals(r) ? "vehicles_brings_minerals" : "vehicles_brings_spice", r.of().getInt("Brings"))
                : r.hauls() ? tr(r.armed() ? "vehicles_does_both" : "vehicles_does_haul", r.of().getInt("Brings")) : tr(r.armed() ? "vehicles_does_war" : "vehicles_does_none");
        String name = Tidepool.fit(font, r.name(), (int) (w * 0.35)), stops = r.here() ? "" : stops(r);
        f.say(Component.literal(name), EDGE, factsY(), GOLD, 0);
        double x = EDGE + font.width(name) + 5;
        line(f, does, x, factsY(), room[0] - x, WHITE);
        line(f, !stops.isEmpty() ? stops : tr(r.here() ? "vehicles_stays" : "vehicles_stays_dawn", planet()), EDGE, factsY() + 13, room[1] - EDGE, stops.isEmpty() ? SOFT : BAD);
    }

    /** What it takes most of. */
    @Nullable
    private static CompoundTag most(Row r) {
        return r.of().getList("Cost", Tag.TAG_COMPOUND).stream().map(x -> (CompoundTag) x).max(java.util.Comparator.comparingInt(c -> c.getInt("N"))).orElse(null);
    }

    private static String price(Row r) {
        CompoundTag c = most(r);
        return c == null ? Tidepool.number(r.of().getInt("Price")) + " " + Tidepool.tr("money.name") : c.getInt("N") + " " + c.getString("Item");
    }

    /** In the upper right corner: how much there is of what the chosen design takes most of. */
    private void stored(Fine f, Row r) {
        CompoundTag c = most(r);
        if (c == null) return;
        title(f, tr("vehicles_stored", c.getString("Item"), c.getInt("Have")), true);
        say(f, tr(narrow() ? "vehicles_stored_short" : "vehicles_stored_in"), w - EDGE, titleY() + 15, true, SOFT, () -> List.of(tr("vehicles_pays")));
    }

    /** The same corner, for those that are there: what they bring in all, and what they hold off. */
    private void hauled(Fine f) {
        CompoundTag v = cars();
        Supplier<List<String>> why = () -> List.of(tr("vehicles_most", v.getInt("SpiceMost")), tr("vehicles_vents", v.getInt("Vents")));
        title(f, tr("vehicles_haul", v.getInt("Spice"), v.getInt("Minerals")), true);
        say(f, tr("vehicles_haul_most", v.getInt("SpiceMost")), w - EDGE, titleY() + 15, true, SOFT, why);
        if (v.getInt("Defends") > 0) say(f, tr("defence", v.getInt("Defends")), w - EDGE, titleY() + 28, true, GOOD, () -> List.of(tr("vehicles_defend")));
    }

    /** What changes if the chosen design is built: before and after. */
    private void strip(Fine f, Row r) {
        boolean war = r.armed() && !(show == Show.HAULERS && r.hauls());
        double x = EDGE + 6, until = w - EDGE - 6, y = stripY();
        f.box(EDGE, y - 1, w - 2 * EDGE, 14, 0x902F231C);
        int n = count(war ? "war" : "hauler");
        if (war || r.hauls()) x = change(f, tr(war ? narrow() ? "vehicles_count_war_short" : "vehicles_count_war" : narrow() ? "vehicles_count_hauler_short" : "vehicles_count_hauler"), n, n + 1, GOOD, x, y + 2, until);
        if (free()) return;
        for (Tag t : r.of().getList("Cost", Tag.TAG_COMPOUND)) {
            CompoundTag c = (CompoundTag) t;
            x = change(f, c.getString("Item"), c.getInt("Have"), c.getInt("Have") - c.getInt("N"), BAD, x, y + 2, until);
        }
        change(f, Tidepool.tr("money.name"), cars().getInt("Money"), cars().getInt("Money") - r.of().getInt("Price"), BAD, x, y + 2, until);
    }

    /** One number before and after, if there is still room for it. What there is too little of says so in place of a number below 0. */
    private double change(Fine f, String what, int from, int to, int colour, double x, double y, double until) {
        String a = Tidepool.number(from), b = to < 0 ? tr("vehicles_short", Tidepool.number(-to)) : Tidepool.number(to);
        double wide = font.width(what) + 5 + font.width(a) + 14 + font.width(b);
        if (x + wide > until || from == to) return x;
        f.say(Component.literal(what), x, y, SOFT, 0);
        x += font.width(what) + 5;
        f.say(Component.literal(a), x, y, WHITE, 0);
        x += font.width(a) + 7;
        f.tip(x, y + 4, 0, 3, GOLD);
        x += 7;
        f.say(Component.literal(b), x, y, colour, 0);
        return x + font.width(b) + 13;
    }
}
