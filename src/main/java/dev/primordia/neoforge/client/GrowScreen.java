package dev.primordia.neoforge.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.primordia.core.galaxy.deep.ChartGlow;
import dev.primordia.core.galaxy.deep.MapBodies;
import dev.primordia.core.galaxy.deep.Pen;
import dev.primordia.core.voyage.FoodWeb;
import dev.primordia.core.voyage.ship.ChartShots;
import dev.primordia.core.voyage.ship.GrowBeds;
import dev.primordia.core.voyage.ship.Rooms;
import dev.primordia.core.voyage.ship.Side;
import dev.primordia.neoforge.client.ui.Fine;
import dev.primordia.neoforge.client.ui.FinePress;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.voyage.RoomView;
import dev.primordia.neoforge.voyage.VoyagePayloads;
import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;
import org.joml.Matrix4f;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;

/**
 * The Greenhouse's beds: the room with its lamps down, what is aboard to plant in a bow over the bed that is picked, the plant itself
 * standing there as a shadow already, and beside it the world that wants it (docs/ship-interiors.md).
 */
public class GrowScreen extends LitScreen {
    private static final int LIGHT = 0x73F2B0;
    private static final long MOVES = 250;
    /** Plants shown to each side of the one that is picked. */
    private static final int BOW = 2;
    /** Names over beds are told from those over plants by this. */
    private static final int BED = 1000;

    private record Bed(BlockPos at, GrowBeds.Bed in, ItemStack item, double grown) {
        boolean empty() { return item.isEmpty(); }

        boolean ripe() { return !empty() && grown >= 1; }
    }

    /** @param size null for a crop no world asks for */
    private record Seed(String id, ItemStack item, int n, String species, @Nullable FoodWeb.Size size) {}

    private record World(String id, String name, MapBodies.Looks looks, Set<FoodWeb.Size> wants, Set<String> grows, List<ItemStack> life) {
        boolean wants(Seed s) { return s.size != null && wants.contains(s.size) && !grows.contains(s.species); }
    }

    private List<Bed> beds = List.of();
    private List<Seed> hold = List.of();
    private List<World> worlds = List.of();
    private int bed, seed;
    /** Which plant was in the middle of the bow before, and since when it moves. */
    private double from;
    private long since;

    public GrowScreen(CompoundTag t) {
        super(tr("title"), t.getCompound("Table"), ChartShots.LAB, 0.5);
        read(t);
        bed = Math.clamp(t.getInt("Used"), 0, Math.max(0, beds.size() - 1));
    }

    private static String tr(String key, Object... args) {
        return Tidepool.tr("voyage.grow." + key, args);
    }

    private static String key(FoodWeb.Size s) {
        return s.name().toLowerCase(Locale.ROOT);
    }

    /** The server said how things stand: something was planted or picked. */
    void refresh(CompoundTag t) {
        String was = seed() == null ? "" : seed().id;
        boolean empty = !beds.isEmpty() && beds.get(bed).empty();
        read(t);
        bed = Math.clamp(bed, 0, Math.max(0, beds.size() - 1));
        for (int i = 0; i < hold.size(); i++) if (hold.get(i).id.equals(was)) seed = i;
        from = seed;
        // Planted: on to the next bed that is free.
        if (empty && !beds.isEmpty() && !beds.get(bed).empty()) for (int i = 1; i < beds.size(); i++) {
            int next = (bed + i) % beds.size();
            if (!beds.get(next).empty()) continue;
            bed = next;
            break;
        }
        rebuildWidgets();
    }

    private static ItemStack item(String id) {
        ResourceLocation at = ResourceLocation.tryParse(id);
        return at == null ? ItemStack.EMPTY : new ItemStack(BuiltInRegistries.ITEM.get(at));
    }

    /** What to draw for a kind that grows on a world: a tree is known by its wood. */
    private static ItemStack species(String id) {
        ResourceLocation at = ResourceLocation.tryParse(id);
        if (at == null) return ItemStack.EMPTY;
        ItemStack own = new ItemStack(BuiltInRegistries.BLOCK.get(at));
        if (own.isEmpty()) own = item(id + "_sapling");
        return own.isEmpty() ? item(id + "_propagule") : own;
    }

    private void read(CompoundTag t) {
        List<Bed> now = new ArrayList<>();
        for (net.minecraft.nbt.Tag x : t.getList("Beds", net.minecraft.nbt.Tag.TAG_COMPOUND)) {
            CompoundTag b = (CompoundTag) x;
            BlockPos at = BlockPos.of(b.getLong("At"));
            GrowBeds.Bed in = new GrowBeds.Bed(new Rooms.Spot(at.getX(), at.getY(), at.getZ()), Side.values()[Math.clamp(b.getByte("Wall"), 0, 3)], b.getBoolean("Shifted"));
            now.add(new Bed(at, in, b.contains("Item") ? item(b.getString("Item")) : ItemStack.EMPTY, b.getDouble("Grown")));
        }
        beds = now;
        List<World> all = new ArrayList<>();
        for (net.minecraft.nbt.Tag x : t.getList("Worlds", net.minecraft.nbt.Tag.TAG_COMPOUND)) {
            CompoundTag w = (CompoundTag) x;
            // Faces come once, when it opens.
            MapBodies.Looks looks = w.contains("Face") ? ball(w.getCompound("Face")) : worlds.stream().filter(o -> o.id.equals(w.getString("Id"))).map(World::looks).findFirst().orElse(null);
            if (looks == null) continue;
            Set<FoodWeb.Size> wants = new HashSet<>();
            for (int i : w.getIntArray("Wants")) if (i >= 0 && i < FoodWeb.Size.values().length) wants.add(FoodWeb.Size.values()[i]);
            Set<String> grows = new HashSet<>();
            List<ItemStack> life = new ArrayList<>();
            for (net.minecraft.nbt.Tag g : w.getList("Grows", net.minecraft.nbt.Tag.TAG_STRING)) {
                grows.add(g.getAsString());
                if (life.size() < PLACES.length && species(g.getAsString()) instanceof ItemStack st && !st.isEmpty()) life.add(st);
            }
            all.add(new World(w.getString("Id"), w.getString("Name"), looks, wants, grows, life));
        }
        worlds = all;
        List<String> order = hold.stream().map(Seed::id).toList();
        List<Seed> has = new ArrayList<>();
        for (net.minecraft.nbt.Tag x : t.getList("Hold", net.minecraft.nbt.Tag.TAG_COMPOUND)) {
            CompoundTag h = (CompoundTag) x;
            ItemStack st = item(h.getString("Item"));
            if (!st.isEmpty()) has.add(new Seed(h.getString("Item"), st, h.getInt("N"), h.getString("Species"), h.contains("Species") ? FoodWeb.Size.values()[Math.clamp(h.getInt("Size"), 0, 2)] : null));
        }
        // Those a world wants come first as it opens; after that all stay where they are.
        has.sort(Comparator.<Seed>comparingInt(s -> order.contains(s.id) ? order.indexOf(s.id) : order.size()).thenComparing(s -> world(s) == null));
        hold = has;
        seed = Math.clamp(seed, 0, Math.max(0, hold.size() - 1));
    }

    @Nullable
    private World world(@Nullable Seed s) {
        return s == null ? null : worlds.stream().filter(w -> w.wants(s)).findFirst().orElse(null);
    }

    @Nullable
    private Seed seed() {
        return hold.isEmpty() ? null : hold.get(seed);
    }

    private boolean planting() {
        return !beds.isEmpty() && beds.get(bed).empty() && !hold.isEmpty();
    }

    private void pickBed(int i) {
        bed = i;
        Tidepool.click();
        rebuildWidgets();
    }

    private void pickSeed(int i) {
        from = slide();
        since = Util.getMillis();
        seed = i;
        Tidepool.click();
        rebuildWidgets();
    }

    @Override
    void step(int by) {
        if (planting()) {
            if (hold.size() > 1) pickSeed(Math.floorMod(seed + by, hold.size()));
        } else if (beds.size() > 1) pickBed(Math.floorMod(bed + by, beds.size()));
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        int by = key == org.lwjgl.glfw.GLFW.GLFW_KEY_DOWN ? 1 : key == org.lwjgl.glfw.GLFW.GLFW_KEY_UP ? -1 : 0;
        if (by == 0 || beds.size() < 2) return super.keyPressed(key, scan, mods);
        pickBed(Math.floorMod(bed + by, beds.size()));
        return true;
    }

    @Override
    Optional<ChartShots.Look> from(Set<Rooms.Spot> floor) {
        return ChartShots.beds(floor, beds.stream().map(Bed::in).toList());
    }

    @Override
    protected void init() {
        super.init();
        if (beds.isEmpty()) return;
        Bed b = beds.get(bed);
        Seed s = seed();
        String kind = b.empty() && s != null ? s.id : "";
        if (kind.isEmpty() && !b.ripe()) return;
        FinePress go = addRenderableWidget(FinePress.gold(tr(kind.isEmpty() ? "pick" : "plant"), () -> PacketDistributor.sendToServer(new VoyagePayloads.GrowIt(b.at, kind))));
        go.at(w - EDGE - go.wide(), w < NARROW ? factsY() - 4 : factsY() + 31);
    }

    // ---- the picture ------------------------------------------------------------------------------------------------------

    /** The middle of the bow of plants, between the one before and the one picked. */
    private double slide() {
        double k = Math.min(1, (Util.getMillis() - since) / (double) MOVES);
        return from + (seed - from) * k * k * (3 - 2 * k);
    }

    /** How far to the right of the middle a bed is, as it is looked at. */
    private double right(ChartShots.Look l, Bed b) {
        double[] m = b.in.middle();
        return (m[2] - l.of()[2]) * l.ahead()[0] - (m[0] - l.of()[0]) * l.ahead()[1];
    }

    /** Where one plant hangs over the picked bed. */
    private double[] bow(ChartShots.Look l, int i) {
        double t = i - slide();
        return hang(l, cam, -0.97, Math.clamp(right(l, beds.get(bed)), -0.9, 0.55) + 0.32 * t, 0.98 - 0.04 * t * t);
    }

    private boolean inBow(int i) {
        return Math.abs(i - slide()) < BOW + 0.5;
    }

    /** Stands plants at a place with the wall to their north, as {@link BedPlants} has them. */
    private void plants(PoseStack pose, double[] at, boolean shadow, float lit, MultiBufferSource.BufferSource buffers, Runnable draws) {
        buffers.endBatch();
        RenderSystem.enableCull(); // a sunflower has its face and its back in one place
        if (shadow) RenderSystem.setShaderColor(0.12f, 0.46f, 0.42f, 1);
        else RenderSystem.setShaderColor(lit, lit, lit, 1);
        pose.pushPose();
        try {
            pose.translate(at[0], at[1], at[2]);
            pose.mulPose(Axis.YP.rotationDegrees(180 - RoomView.way(beds.get(bed).in.wall()).toYRot()));
            draws.run();
            buffers.endBatch();
        } finally {
            pose.popPose();
            RenderSystem.setShaderColor(1, 1, 1, 1);
            RenderSystem.disableCull();
        }
    }

    @Override
    void room(PoseStack pose, MultiBufferSource.BufferSource buffers, Matrix4f view, ChartShots.Look l) {
        if (beds.isEmpty()) return;
        Seed s = seed();
        if (planting() && s != null)
            plants(pose, hang(l, cam, 0.05, right(l, beds.get(bed)), 0), true, 1, buffers, () -> BedPlants.bed(pose, buffers, s.item, 1, LightTexture.FULL_BRIGHT));
        // The plate on the picked bed's front.
        brush.begin(view);
        brush.ink(Pen.Ink.SOLID, true);
        double[] at = hang(l, cam, -0.42, right(l, beds.get(bed)), 5.45 / 16 - ChartShots.SOIL);
        boolean along = l.ahead()[0] == 0;
        ChartGlow.cube(brush, at[0], at[1], at[2], along ? 0.25 : 0.01, 0.065, along ? 0.01 : 0.25, GOLD);
        brush.rest();
    }

    /** Where the world hangs that wants something, and how large it is. */
    private double[] ballAt(ChartShots.Look l) {
        return hang(l, cam, -1.75, 1.28, 0.42 + 0.01 * Math.sin(seconds() * 0.8));
    }

    private static final double BALL = 0.27;

    /** The world the picked plant is for, else the first that wants any. */
    @Nullable
    private World shown() {
        World w = planting() ? world(seed()) : null;
        return w != null ? w : worlds.isEmpty() ? null : worlds.getFirst();
    }

    @Override
    void light(Pen pen, Matrix4f view, ChartShots.Look l, double k) {
        if (planting()) {
            pen.ink(Pen.Ink.SOLID, true);
            for (int i = 0; i < hold.size(); i++) if (inBow(i)) {
                double[] q = bow(l, i);
                for (int j = 0; j < 14; j++) {
                    double t = j * Math.PI / 7;
                    ChartGlow.cube(pen, q[0] + 0.12 * Math.cos(t), q[1] - 0.01, q[2] + 0.12 * Math.sin(t), 0.013, 0.004, 0.013, i == seed ? GOLD & 0xFFFFFF : LIGHT);
                }
            }
        }
        World w = shown();
        if (w == null) return;
        double[] c = ballAt(l);
        pen.glow(c[0], c[1], c[2], BALL * 2.8 * k, LIGHT, 0.3 * k);
        globe(pen, w.id, w.looks, null, null, c, BALL * k, lamp(l), true);
        pen.ink(Pen.Ink.SOLID, true);
        for (int i = 0; i < 40; i++) {
            double t = i * Math.PI / 20 + seconds() * 0.12;
            ChartGlow.cube(pen, c[0] + Math.cos(t) * 0.5, c[1] + 0.1 * Math.sin(t), c[2] + Math.sin(t) * 0.5, 0.0045, 0.003, 0.0045, LIGHT);
        }
    }

    /** Where plants stand on the ball, in its own size: to the right, and toward the wall. The first is for the one that is missing. */
    private static final double[][] PLACES = {{0.05, -0.35}, {0.5, 0.1}, {-0.5, -0.2}, {-0.25, 0.35}, {0.25, 0.5}, {-0.65, 0.25}};

    @Override
    void solids(PoseStack pose, MultiBufferSource.BufferSource buffers, ChartShots.Look l) {
        if (planting()) for (int i = 0; i < hold.size(); i++) if (inBow(i)) {
            ItemStack st = hold.get(i).item;
            boolean on = i == seed;
            plants(pose, bow(l, i), false, on ? 1 : 0.8f, buffers, () -> BedPlants.plant(pose, buffers, st, 0, 0, (on ? 0.4 : 0.3) / BedPlants.high(st), 1, LightTexture.FULL_BRIGHT, 0));
        }
        World w = shown();
        if (w == null) return;
        Seed s = seed();
        for (int i = 0; i <= w.life.size() && i < PLACES.length; i++) {
            boolean missing = i == 0;
            if (missing && (!planting() || s == null || !w.wants(s))) continue;
            ItemStack st = missing ? s.item : w.life.get(i - 1);
            double x = PLACES[i][0] * BALL, z = PLACES[i][1] * BALL, y = Math.sqrt(BALL * BALL - x * x - z * z) - 0.012;
            double[] c = ballAt(l);
            Vec3 at = new Vec3(c[0] + l.ahead()[0] * z - l.ahead()[1] * x, c[1] + y, c[2] + l.ahead()[1] * z + l.ahead()[0] * x);
            plants(pose, new double[]{at.x, at.y, at.z}, missing, 1, buffers, () -> BedPlants.plant(pose, buffers, st, 0, 0, (missing ? 0.26 : 0.19) / BedPlants.high(st), 1, LightTexture.FULL_BRIGHT, 0));
        }
    }

    // ---- the words --------------------------------------------------------------------------------------------------------

    private String stands(Bed b) {
        return b.empty() ? tr("empty") : tr(GrowBeds.left(b.grown), GrowBeds.HARVEST);
    }

    /** Over what grows in a bed. */
    private double[] over(ChartShots.Look l, Bed b) {
        return hang(l, cam, 0, right(l, b), b.empty() ? 0.1 : (0.35 + 0.65 * b.grown) * Math.min(1.35, 0.7 * BedPlants.high(b.item)) + 0.08);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float pt) {
        mx = Fine.from(mouseX);
        my = Fine.from(mouseY);
        try (Fine f = Fine.open(g)) {
            g.fillGradient(0, 0, (int) Math.ceil(w), 60, 0x8A120B08, 0x00120B08);
            f.shade(0, factsY() - 30, w, h - factsY() + 30, 0xC8120B08, true);
            f.say(Tidepool.title(tr("title")), EDGE, 9, WHITE, 0);
            line(f, tr("how"), 24, SOFT);
            tags.clear();
            look.ifPresent(l -> names(f, l));
            facts(f);
        }
        for (var r : renderables) r.render(g, mouseX, mouseY, pt);
    }

    private void names(Fine f, ChartShots.Look l) {
        if (beds.isEmpty()) return;
        Seed s = seed();
        if (planting() && s != null) {
            World w = world(s);
            double[] at = bow(l, seed);
            at[1] += 0.44;
            tag(f, seed, s.item.getHoverName().getString(), w == null ? tr("n", s.n) : tr("for", w.name), at, true, SOFT);
        }
        for (int i = 0; i < beds.size(); i++) {
            Bed b = beds.get(i);
            if (i == bed && planting()) continue; // it says so over the bow
            tag(f, BED + i, b.empty() ? tr("empty") : b.item.getHoverName().getString(), b.empty() ? "" : stands(b), over(l, b), i == bed, b.ripe() ? GOOD : SOFT);
        }
        World w = shown();
        if (w == null) return;
        FoodWeb.Size want = planting() && s != null && w.wants(s) ? s.size : Arrays.stream(FoodWeb.Size.values()).filter(w.wants::contains).findFirst().orElse(FoodWeb.Size.SMALL);
        double[] at = ballAt(l);
        at[1] += BALL + 0.3;
        tag(f, -1, w.name, tr("needs_" + key(want)), at, false, SOFT);
    }

    private void facts(Fine f) {
        if (beds.isEmpty()) return;
        double y = factsY();
        Bed b = beds.get(bed);
        if (!b.empty()) {
            f.say(b.item.getHoverName(), EDGE, y, GOLD, 0);
            line(f, b.ripe() ? tr("ready", GrowBeds.HARVEST) : stands(b), y + 13, WHITE);
            if (!b.ripe()) line(f, tr("growing"), y + 26, SOFT);
            return;
        }
        Seed s = seed();
        if (s == null) {
            f.say(Component.literal(tr("nothing")), EDGE, y, GOLD, 0);
            line(f, tr("bring"), y + 13, WHITE);
            return;
        }
        World w = world(s);
        f.say(s.item.getHoverName(), EDGE, y, GOLD, 0);
        line(f, s.size == null ? tr("crop") : w == null ? tr(key(s.size) + "_any") : tr(key(s.size), w.name), y + 13, WHITE);
        line(f, tr("tells"), y + 26, WHITE);
        line(f, tr("have", s.n), y + 39, SOFT);
    }

    // ---- what is pressed --------------------------------------------------------------------------------------------------

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        if (super.mouseClicked(x, y, button)) return true;
        if (button != 0 || look.isEmpty()) return false;
        mx = Fine.from(x);
        my = Fine.from(y);
        ChartShots.Look l = look.get();
        if (planting()) for (int i = 0; i < hold.size(); i++) if (inBow(i)) {
            double[] at = bow(l, i);
            at[1] += 0.14;
            if (!near(at, 0.16)) continue;
            if (i != seed) pickSeed(i);
            return true;
        }
        for (Tag t : tags) if (t.which() >= BED && t.has(mx, my)) {
            pickBed(t.which() - BED);
            return true;
        }
        for (int i = 0; i < beds.size(); i++) if (near(hang(l, cam, 0, right(l, beds.get(i)), 0.05), 0.6)) {
            if (i != bed) pickBed(i);
            return true;
        }
        return false;
    }

    /** Whether the pointer is so near to a place from the eye. */
    private boolean near(double[] at, double blocks) {
        Vec3 v = new Vec3(at[0] + cam.x, at[1] + cam.y, at[2] + cam.z);
        double[] on = CampView.on(v);
        return on != null && Math.hypot(mx - on[0] * w, my - on[1] * h) < blocks * CampView.perBlock(v) * h;
    }
}
