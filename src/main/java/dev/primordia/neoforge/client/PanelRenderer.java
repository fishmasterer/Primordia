package dev.primordia.neoforge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import dev.primordia.core.voyage.ship.LarderShelf;
import dev.primordia.core.voyage.ship.Places;
import dev.primordia.core.voyage.ship.RideRules;
import dev.primordia.core.voyage.ship.ShipBoards;
import dev.primordia.neoforge.voyage.Interiors;
import dev.primordia.neoforge.voyage.VoyagePayloads;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import org.joml.Matrix4f;

import java.util.List;

/**
 * What the dashboards in a ship's rooms show, from what this client knows of the ship's flight ({@link RideClient}): its
 * speed, height, heading, hull and energy at the helm; beside it a map of the land and the ships round it; and at the engine
 * station how hard the engines push. The wall screens and the rooms' stations show what the server tells of the ship ({@link ShipBoards}).
 * The screen is where {@code tools/art/make_ship_rooms.py} has it in the model.
 */
final class PanelRenderer implements BlockEntityRenderer<Interiors.PanelBlockEntity> {
    /** The size of a screen, 128 of these to a block. */
    private static final int WIDE = 120, HIGH = 72;
    /** The Ship Display's is a square this wide, so that its words are large. */
    private static final int SQUARE = 64;
    private static final int TEXT = 0xFFE8F4F0, FAINT = 0xFF7F97A0, TEAL = 0xFF6AE8D8, ORANGE = 0xFFE8A23C, RED = 0xFFE0503C, GREEN = 0xFF5FD38A, LINE = 0xFF2C4650, DARK = 0xFF11161C;
    /** Squares of the map to a side, their size on the screen, and the blocks each one stands for. */
    private static final int MAP = 21, DOT = 3, BLOCKS = 12;
    /** How far out the gunner's sight reaches, in blocks. */
    private static final double SIGHT = 160;

    private final Font font;

    PanelRenderer(BlockEntityRendererProvider.Context c) {
        this(c.getFont());
    }

    private PanelRenderer(Font font) {
        this.font = font;
    }

    /** One screen of a cockpit's dash: the helm's, with {@code which} 1 the engines', or with 2 the places round the ship. The pose is at its top left corner, a pixel to one. */
    static void dash(Font font, int which, VoyagePayloads.Ride r, RideRules.Place at, double speed, double thrust, PoseStack pose, MultiBufferSource buffers) {
        PanelRenderer p = new PanelRenderer(font);
        Screen s = p.new Screen(pose, buffers);
        s.box(0, 0, WIDE, HIGH, DARK);
        pose.translate(0, 0, 0.4f);
        if (which == 0) p.helm(s, r, at, speed);
        else if (which == 1) p.engines(s, r, thrust);
        else p.places(s, r, at);
    }

    /** The Ship Display, its top left corner at the pose, a pixel to one. */
    static void display(Font font, @org.jetbrains.annotations.Nullable VoyagePayloads.Ride r, @org.jetbrains.annotations.Nullable RideRules.Place at, ShipBoards b, PoseStack pose, MultiBufferSource buffers) {
        PanelRenderer p = new PanelRenderer(font);
        p.display(p.new Screen(pose, buffers), r, at, b);
    }

    @Override
    public int getViewDistance() {
        return 16;
    }

    @Override
    public void render(Interiors.PanelBlockEntity be, float partial, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        if (be.getBlockState().is(Interiors.LARDER.get())) {
            larder(be, pose, buffers);
            LivedIn.meal(be, pose, buffers);
            return;
        }
        VoyagePayloads.Ride r = RideClient.now();
        RideRules.Place at = r == null ? null : RideClient.place(partial);
        if (be.getBlockState().getBlock() instanceof Interiors.WallBlock) {
            wall(be, r, pose, buffers);
            return;
        }
        if (be.getBlockState().is(Interiors.DISPLAY.get())) {
            pose.pushPose();
            pose.translate(0.5, 0.5, 0.5);
            pose.mulPose(Axis.YP.rotationDegrees(-be.getBlockState().getValue(Interiors.PanelBlock.FACING).toYRot()));
            pose.translate(0, 0, 0.5 + 1.1 / 16);
            pose.scale(14 / 16f / SQUARE, -14 / 16f / SQUARE, 14 / 16f / SQUARE);
            pose.translate(-SQUARE / 2f, -SQUARE / 2f, 0);
            display(new Screen(pose, buffers), r, at, RideClient.boards());
            pose.popPose();
            return;
        }
        boolean medic = be.getBlockState().is(Interiors.MEDIC.get()), lab = be.getBlockState().is(Interiors.STUDY_BENCH.get()),
                table = be.getBlockState().is(Interiors.CHART_TABLE.get()); // these show parked too
        if (at == null && !medic && !lab && !table) return;
        pose.pushPose();
        pose.translate(0.5, 0, 0.5);
        pose.mulPose(Axis.YP.rotationDegrees(180 - be.getBlockState().getValue(Interiors.PanelBlock.FACING).toYRot()));
        if (table) { // the chart lies flat on the table's top, its head to the back
            pose.translate(0, 14 / 16f + 0.003f, -HIGH / 2f / 136f); // in the middle of the top
            pose.mulPose(Axis.XP.rotationDegrees(90));
            pose.scale(1 / 136f, 1 / 136f, -1 / 136f);
        } else {
            pose.translate(0, 11 / 16f, -2 / 16f);
            pose.mulPose(Axis.XP.rotationDegrees(-22.5f));
            pose.translate(0, 9 / 16f, 0.003f);
            pose.scale(1 / 128f, -1 / 128f, 1 / 128f);
        }
        pose.translate(-WIDE / 2f, 0, 0);
        Screen s = new Screen(pose, buffers);
        if (medic) medic(s);
        else if (lab) lab(s);
        else if (table) table(s, r);
        else if (be.getBlockState().is(Interiors.HELM.get())) helm(s, r, at, RideClient.speed());
        else if (be.getBlockState().is(Interiors.DASH.get())) map(s, r, at);
        else if (be.getBlockState().is(Interiors.GUN_DESK.get())) guns(s, r, at);
        else if (be.getBlockState().is(Interiors.ENGINE_BOARD.get())) board(s, r);
        else engines(s, r, RideClient.thrust());
        pose.popPose();
    }

    /** A wall screen is twice as wide as its block, and drawn by the left one of its two. */
    @Override
    public net.minecraft.world.phys.AABB getRenderBoundingBox(Interiors.PanelBlockEntity be) {
        var box = new net.minecraft.world.phys.AABB(be.getBlockPos());
        return be.getBlockState().getBlock() instanceof Interiors.WallBlock || be.getBlockState().is(Interiors.LARDER.get()) ? box.inflate(1) : box; // a Larder draws the pot on the stove too
    }

    private void wall(Interiors.PanelBlockEntity be, VoyagePayloads.Ride r, PoseStack pose, MultiBufferSource buffers) {
        var state = be.getBlockState();
        var what = state.getValue(Interiors.WallBlock.DETAIL);
        var out = state.getValue(Interiors.PanelBlock.FACING);
        if (!what.live() || be.getLevel() == null) return; // the wall had one before a refit
        var right = be.getLevel().getBlockState(be.getBlockPos().relative(out.getCounterClockWise()));
        if (!(right.getBlock() instanceof Interiors.WallBlock) || right.getValue(Interiors.WallBlock.DETAIL) != what || right.getValue(Interiors.PanelBlock.FACING) != out) return;
        pose.pushPose();
        pose.translate(0.5, 0.5, 0.5);
        pose.mulPose(Axis.YP.rotationDegrees(-out.toYRot()));
        pose.translate(0.5, 0, 0.5 + 1.1 / 16);
        pose.scale(1 / 70f, -1 / 70f, 1 / 70f);
        pose.translate(-WIDE / 2f, -HIGH / 2f, 0);
        Screen s = new Screen(pose, buffers);
        s.box(0, 0, WIDE, HIGH, DARK);
        pose.translate(0, 0, 0.4f);
        ShipBoards b = RideClient.boards();
        switch (what) {
            case OUTSIDE -> outside(s, b, r);
            case CARGO -> cargo(s, b.cargo());
            case JOURNEY -> journey(s, b);
            default -> {}
        }
        pose.popPose();
    }

    /**
     * By the bay door, to be read from across the room: the ship over the ground, on it or among the stars; the name of the place;
     * where it is bound; and its hull and energy.
     */
    private void display(Screen s, VoyagePayloads.Ride r, RideRules.Place at, ShipBoards b) {
        int w = SQUARE;
        s.box(0, 0, w, w, DARK);
        s.pose.translate(0, 0, 0.4f);
        if (r == null || at == null) {
            s.text(ui("lost.0"), w / 2f, 22, ORANGE, 0.5f, 1);
            s.fit(ui("lost.1"), w / 2f, 34, FAINT, 0.5f, w - 6);
            return;
        }
        boolean deep = r.is(VoyagePayloads.Ride.SPACE), down = r.is(VoyagePayloads.Ride.GROUND) || r.is(VoyagePayloads.Ride.DOCKED);
        int foot = 25; // of the picture
        long now = net.minecraft.Util.getMillis();
        if (deep) for (int i = 0; i < 22; i++) {
            float x = Math.floorMod(i * 37 - now / 90 * (1 + i % 3), w * 10L) / 10f;
            s.box(x, 2 + i * 53 % 22, x + 1, 3 + i * 53 % 22, i % 4 == 0 ? TEXT : FAINT);
        } else {
            for (int y = 1; y < foot; y += 3) s.box(1, y, w - 1, Math.min(foot, y + 3), shade(r.sky(), 0.45 + 0.4 * y / foot));
            s.box(1, foot - 4, w - 1, foot, shade(r.fog(), 0.3));
        }
        float bob = down ? 0 : (float) Math.sin(now / 700.0);
        ship(s, w / 2f, (down ? foot - 5 : 11) + bob, !down);
        s.box(1, foot, w - 1, foot + 1, LINE);
        s.fit(place(r), w / 2f, 29, TEXT, 0.5f, w - 6);
        s.fit(bound(r, at, b), w / 2f, 39, r.warping() > 0 || b.bound() ? ORANGE : TEAL, 0.5f, w - 6);
        gauge(s, "hull", r.hull(), 50, r.hull() < 0.3 ? RED : TEAL);
        gauge(s, "energy", r.tank(), 57, r.tank() < 0.15 ? RED : ORANGE);
    }

    /** Where a ship is bound, or else how it goes. */
    static Component bound(VoyagePayloads.Ride r, RideRules.Place at, ShipBoards b) {
        if (r.warping() > 0) return Component.translatable("primordia.ui.voyage.panel.warps", (int) Math.round(r.warping() * 100));
        if (b.bound()) return Component.translatable("primordia.ui.voyage.panel.bound", b.course().isEmpty() ? ui("uncharted") : Component.literal(b.course()));
        if (r.is(VoyagePayloads.Ride.DOCKED)) return ui("docked");
        if (r.is(VoyagePayloads.Ride.GROUND)) return ui("landed");
        return r.is(VoyagePayloads.Ride.SPACE) ? ui("drifts") : Component.translatable("primordia.ui.voyage.panel.flies", ui("heading." + Math.floorMod(Math.round(at.yaw() / 45) + 4, 8)));
    }

    private void gauge(Screen s, String name, double share, int y, int colour) {
        s.text(ui(name), 3, y, TEXT, 0, 0.7f);
        s.box(29, y, SQUARE - 3, y + 5, LINE);
        s.over(29, y, 29 + (float) Mth.clamp(share, 0, 1) * (SQUARE - 32), y + 5, colour);
    }

    /** A ship from its side with its nose to the right, its foot at y, or its middle where it flies. */
    private static void ship(Screen s, float x, float y, boolean flies) {
        if (flies) y += 4;
        s.over(x - 9, y - 6, x + 8, y - 2, TEXT);
        s.over(x + 8, y - 5, x + 11, y - 2, TEXT);
        s.over(x + 2, y - 8, x + 7, y - 6, TEAL);
        s.over(x - 10, y - 10, x - 6, y - 6, ORANGE);
        if (flies) s.over(x - 13, y - 5, x - 9, y - 3, ORANGE);
        else for (float leg : new float[]{-6, 5}) s.over(x + leg, y - 2, x + leg + 1.5f, y + 1, FAINT);
    }

    private static int shade(int rgb, double by) {
        return 0xFF000000 | (int) ((rgb >> 16 & 255) * by) << 16 | (int) ((rgb >> 8 & 255) * by) << 8 | (int) ((rgb & 255) * by);
    }

    private void head(Screen s, Component title, int colour, Component right) {
        s.fit(title, 8, 5, colour, 0, right == null ? WIDE - 16 : WIDE - 56);
        if (right != null) s.fit(right, WIDE - 8, 5, FAINT, 1, 36);
        s.box(6, 15, WIDE - 6, 16, LINE);
    }

    private static Component world(String name) {
        return name.isEmpty() ? ui("home") : Component.literal(name);
    }

    /** By the bay door: the world outside, what of it gets at the body of whoever looks, and what would keep that off. */
    private void outside(Screen s, ShipBoards b, VoyagePayloads.Ride r) {
        head(s, b.space() ? ui("outside.space") : Component.translatable("primordia.ui.voyage.panel.outside", world(b.world())), TEAL, null);
        int sky = r == null ? 0x8FB4D8 : r.sky();
        if (b.space()) for (int i = 0; i < 24; i++) s.box(8 + i * 37 % 34, 20 + i * 53 % 34, 9 + i * 37 % 34, 21 + i * 53 % 34, 0xFFB8C8D8);
        else ball(s, 25, 38, 16, sky);
        int x = 48, y = 20;
        var gets = b.dangers().stream().filter(d -> !d.kept()).toList();
        for (ShipBoards.Danger d : b.dangers()) {
            if (y > 40) break;
            s.fit(Component.translatable("primordia.ui.voyage.hazard." + d.hazard()), x, y, d.kept() ? GREEN : RED, 0, 30);
            s.fit(ui(d.kept() ? "outside.kept" : "outside.gets"), WIDE - 8, y, FAINT, 1, 32);
            y += 10;
        }
        if (b.dangers().isEmpty()) s.fit(ui("outside.safe"), x, y, GREEN, 0, WIDE - x - 8);
        if (r != null && !b.space()) {
            long hour = Math.floorMod(r.time(), 24000L);
            Component light = ui(hour < 12000 ? "outside.day" : hour < 13800 ? "outside.dusk" : hour < 22200 ? "outside.night" : "outside.dawn");
            s.fit(r.thunder() > 0.2f ? ui("outside.storm") : r.rain() > 0.2f ? Component.translatable("primordia.ui.voyage.panel.outside.wet", light) : light, x, 48, TEXT, 0, WIDE - x - 8);
        }
        if (b.space()) s.fit(ui("outside.land"), 8, 60, FAINT, 0, WIDE - 16);
        else if (!gets.isEmpty()) {
            s.box(6, 58, WIDE - 6, 69, 0xFF3A2420);
            s.fit(ui("outside.need." + gets.getFirst().hazard()), 9, 60, ORANGE, 0, WIDE - 18);
        }
    }

    /** In the hold: what there is most of, and how much room is left. */
    private void cargo(Screen s, LarderShelf hold) {
        head(s, ui("cargo"), TEXT, Component.translatable("primordia.ui.voyage.panel.slots", hold.used(), hold.slots()));
        if (hold.rows().isEmpty()) s.text(ui("cargo.empty"), WIDE / 2f, 32, FAINT, 0.5f, 1);
        for (int i = 0; i < hold.rows().size(); i++) {
            float x = 20 + i * 27;
            var id = net.minecraft.resources.ResourceLocation.tryParse(hold.rows().get(i).item());
            if (id != null) s.item(new net.minecraft.world.item.ItemStack(net.minecraft.core.registries.BuiltInRegistries.ITEM.get(id)), x, 30, 18);
            s.text(Component.literal(String.valueOf(hold.rows().get(i).count())), x, 43, TEXT, 0.5f, 1);
        }
        bar(s, "larder.full", hold.full(), 60, hold.full() >= 1 ? RED : ORANGE);
    }

    /** In the Quarters: how long the ship has been lived in, and the last worlds it was at. */
    private void journey(Screen s, ShipBoards b) {
        head(s, Component.translatable("primordia.ui.voyage.panel.journey", b.days()), TEXT, null);
        for (int i = 0; i < b.journey().size(); i++) {
            float x = 23 + i * 37;
            if (i > 0) s.box(x - 25, 35, x - 12, 36, LINE);
            ball(s, x, 35, 11, b.journey().get(i).sky());
            s.fit(world(b.journey().get(i).world()), x, 50, i == b.journey().size() - 1 ? TEAL : TEXT, 0.5f, 34);
        }
        s.fit(ui(b.space() ? "journey.away" : "journey.here"), 8, 62, FAINT, 0, WIDE - 16);
    }

    /** A world as a ball of its sky's colour, lit from the upper left. */
    private void ball(Screen s, float cx, float cy, int radius, int rgb) {
        for (int y = -radius; y < radius; y += 2) for (int x = -radius; x < radius; x += 2) {
            double dx = (x + 1) / (double) radius, dy = (y + 1) / (double) radius, in = dx * dx + dy * dy;
            if (in > 1) continue;
            double light = Math.round(Mth.clamp(-0.55 * dx - 0.45 * dy + 0.75 * Math.sqrt(1 - in), 0.12, 1) * 6) / 6.0;
            int c = 0xFF000000 | (int) ((rgb >> 16 & 255) * light) << 16 | (int) ((rgb >> 8 & 255) * light) << 8 | (int) ((rgb & 255) * light);
            s.box(cx + x, cy + y, cx + x + 2, cy + y + 2, c);
        }
    }

    private void helm(Screen s, VoyagePayloads.Ride r, RideRules.Place at, double speed) {
        // The compass: a strip that runs past a mark in the middle.
        int heading = Math.floorMod(Math.round(at.yaw()) + 180, 360);
        for (int d = -45; d <= 45; d++) {
            int a = Math.floorMod(heading + d, 360);
            if (a % 15 != 0) continue;
            int x = WIDE / 2 + d;
            s.box(x, a % 90 == 0 ? 11 : 13, x + 1, 16, a % 90 == 0 ? TEAL : FAINT);
            if (a % 90 == 0) s.text(ui("way." + a / 90), x, 3, TEAL, 0.5f, 1);
        }
        // Where on the strip the places round the ship lie.
        for (Places.Poi p : RideClient.places(r.dim())) {
            double off = Places.off(at.x(), at.z(), at.yaw(), p);
            if (Math.abs(off) <= 45) s.over(WIDE / 2f + (float) off - 1, 8, WIDE / 2f + (float) off + 1, 10, p.kind().mine ? TEAL : ORANGE);
        }
        s.box(WIDE / 2 - 1, 16, WIDE / 2 + 2, 18, ORANGE);
        s.box(6, 18, WIDE - 6, 19, LINE);
        s.text(ui("speed"), 8, 22, FAINT, 0, 0.75f);
        s.text(Component.literal(String.valueOf(Math.round(speed))), 8, 29, TEXT, 0, 1.2f);
        boolean deep = r.is(VoyagePayloads.Ride.SPACE);
        s.text(ui(deep ? "place" : "height"), WIDE - 8, 22, FAINT, 1, 0.75f);
        if (deep) s.fit(place(r), WIDE - 8, 30, TEXT, 1, 60);
        else s.text(Component.literal(String.valueOf((int) Math.floor(at.y()))), WIDE - 8, 29, TEXT, 1, 1.2f);
        s.fit(Component.translatable("primordia.ui.voyage.panel.at", (int) Math.floor(at.x()), (int) Math.floor(at.y()), (int) Math.floor(at.z())), WIDE / 2f, 42, TEAL, 0.5f, WIDE - 16);
        bar(s, "hull", r.hull(), 53, r.hull() < 0.3 ? RED : TEAL);
        bar(s, "energy", r.tank(), 62, ORANGE);
    }

    private void bar(Screen s, String name, double share, int y, int colour) {
        s.text(ui(name), 8, y, FAINT, 0, 0.75f);
        s.box(44, y + 1, WIDE - 8, y + 5, LINE);
        s.over(44, y + 1, 44 + (float) (Mth.clamp(share, 0, 1) * (WIDE - 52)), y + 5, colour);
    }

    /** What is round the ship, with its nose up: land where there is any known, and the ships near it. */
    private void map(Screen s, VoyagePayloads.Ride r, RideRules.Place at) {
        double yaw = at.yaw() * Mth.DEG_TO_RAD, ax = -Math.sin(yaw), az = Math.cos(yaw); // ahead; to its right is (-az, ax)
        int left = 4, top = 4, size = MAP * DOT;
        boolean deep = r.is(VoyagePayloads.Ride.SPACE);
        for (int k = 0; k < MAP; k++) for (int i = 0; i < MAP; i++) {
            int side = (i - MAP / 2) * BLOCKS, on = (MAP / 2 - k) * BLOCKS;
            int rgb = deep ? -1 : RideOutside.groundAt(at.x() + ax * on - az * side, at.z() + az * on + ax * side);
            s.box(left + i * DOT, top + k * DOT, left + (i + 1) * DOT, top + (k + 1) * DOT, rgb < 0 ? (i + k) % 2 == 0 ? DARK : 0xFF141B22 : 0xFF000000 | rgb >> 1 & 0x7F7F7F | (rgb >> 2 & 0x3F3F3F));
        }
        float mx = left + size / 2f, my = top + size / 2f;
        for (RideRules.Place o : RideOutside.near()) {
            double dx = o.x() - at.x(), dz = o.z() - at.z(), on = (dx * ax + dz * az) / BLOCKS * DOT, side = (-dx * az + dz * ax) / BLOCKS * DOT;
            if (Math.max(Math.abs(on), Math.abs(side)) > size / 2f - 3) continue;
            s.over(mx + (float) side - 1.5f, my - (float) on - 1.5f, mx + (float) side + 1.5f, my - (float) on + 1.5f, ORANGE);
        }
        List<Places.Poi> places = RideClient.places(r.dim());
        for (Places.Poi p : places) {
            double dx = p.x() - at.x(), dz = p.z() - at.z(), on = (dx * ax + dz * az) / BLOCKS * DOT, side = (-dx * az + dz * ax) / BLOCKS * DOT;
            double in = Math.min(1, (size / 2.0 - 3) / Math.max(1e-3, Math.max(Math.abs(on), Math.abs(side)))); // at the edge, the way to it
            s.over(mx + (float) (side * in) - 1.5f, my - (float) (on * in) - 1.5f, mx + (float) (side * in) + 1.5f, my - (float) (on * in) + 1.5f, p.kind().mine ? TEAL : 0xFFF0D060);
        }
        s.over(mx - 1, my - 4, mx + 1, my + 3, TEXT);
        s.over(mx - 3, my, mx + 3, my + 1.5f, TEXT);
        int x = left + size + 6;
        s.text(ui("place"), x, 6, FAINT, 0, 0.75f);
        s.fit(place(r), x, 14, TEXT, 0, WIDE - x - 4);
        s.text(ui("height"), x, 25, FAINT, 0, 0.75f);
        s.text(Component.literal(String.valueOf((int) Math.floor(at.y()))), x, 33, TEXT, 0, 1);
        if (r.is(VoyagePayloads.Ride.DOCKED)) s.fit(ui("docked"), x, 58, TEAL, 0, WIDE - x - 4);
        else if (r.is(VoyagePayloads.Ride.GROUND)) s.fit(ui("landed"), x, 58, TEAL, 0, WIDE - x - 4);
        else if (!places.isEmpty()) {
            Places.Poi p = places.get(0);
            s.fit(name(p), x, 47, p.kind().mine ? TEAL : 0xFFF0D060, 0, WIDE - x - 4);
            way(s, p, at, WIDE - 6, 57, WIDE - x - 6);
        }
    }

    /** The places round the ship, the nearest first: which way each lies, what it is and how far off. */
    private void places(Screen s, VoyagePayloads.Ride r, RideRules.Place at) {
        s.text(ui("nearby"), 8, 5, TEXT, 0, 1);
        s.fit(place(r), WIDE - 8, 6, FAINT, 1, 56);
        s.box(6, 15, WIDE - 6, 16, LINE);
        List<Places.Poi> all = RideClient.places(r.dim());
        for (int i = 0; i < Math.min(5, all.size()); i++) {
            Places.Poi p = all.get(i);
            int y = 19 + i * 10, colour = p.kind().mine ? TEAL : p.kind() == Places.Kind.SPACE ? TEXT : 0xFFF0D060;
            s.fit(name(p), 8, y, colour, 0, 66);
            way(s, p, at, WIDE - 7, y, 42);
        }
        if (all.size() < 4 && !r.is(VoyagePayloads.Ride.SPACE)) {
            s.fit(ui("scan.0"), 8, 53, FAINT, 0, WIDE - 16);
            s.fit(ui("scan.1"), 8, 61, FAINT, 0, WIDE - 16);
        }
    }

    private static Component name(Places.Poi p) {
        return p.name().isEmpty() ? ui("poi." + p.kind().name().toLowerCase(java.util.Locale.ROOT)) : Component.literal(p.name());
    }

    /** An arrow from the ship's nose with its right end here, and before it the blocks to go. */
    private void way(Screen s, Places.Poi p, RideRules.Place at, float right, float y, float wide) {
        s.arrow(right - 4, y + 3.5f, Places.off(at.x(), at.z(), at.yaw(), p));
        s.fit(Component.literal(Places.far(p.from(at.x(), at.y(), at.z()))), right - 11, y, TEXT, 1, wide - 11);
    }

    private void engines(Screen s, VoyagePayloads.Ride r, double thrust) {
        s.text(ui("engines"), 8, 6, TEXT, 0, 1);
        s.box(6, 17, WIDE - 6, 18, LINE);
        bar(s, "thrust", thrust, 24, r.is(VoyagePayloads.Ride.BOOST) ? ORANGE : TEAL);
        bar(s, "warp", r.warping(), 36, TEAL);
        bar(s, "hull", r.hull(), 48, r.hull() < 0.3 ? RED : TEAL);
        bar(s, "energy", r.tank(), 60, ORANGE);
    }

    /** The Sick bay's station: who aboard is hurt, the worst first. */
    private void medic(Screen s) {
        ShipBoards b = RideClient.boards();
        head(s, ui("medic"), GREEN, null);
        int y = 20;
        for (ShipBoards.Health h : b.crew()) {
            int colour = h.share() < 35 ? RED : h.share() < 100 ? ORANGE : GREEN;
            s.fit(Component.literal(h.name()), 8, y, TEXT, 0, 50);
            s.box(62, y + 2, WIDE - 8, y + 6, LINE);
            s.over(62, y + 2, 62 + (WIDE - 70) * Mth.clamp(h.share(), 0, 100) / 100f, y + 6, colour);
            y += 10;
        }
        s.fit(ui("medic.rest"), 8, 62, FAINT, 0, WIDE - 16);
    }

    /** The Lab's bench: which of the world's species are surveyed, and how many are still out there. */
    private void lab(Screen s) {
        ShipBoards b = RideClient.boards();
        if (b.species() == 0) {
            head(s, ui("lab"), GREEN, null);
            s.fit(ui(b.space() ? "lab.space" : "lab.none"), 8, 24, TEXT, 0, WIDE - 16);
            s.fit(ui("lab.study"), 8, 60, TEAL, 0, WIDE - 16);
            return;
        }
        head(s, Component.translatable("primordia.ui.voyage.panel.lab.life", world(b.world())), GREEN, Component.translatable("primordia.ui.voyage.panel.slots", b.found(), b.species()));
        float wide = Math.min(16, (WIDE - 16) / (float) b.species());
        for (int i = 0; i < b.species(); i++) s.box(8 + i * wide, 21, 8 + (i + 1) * wide - 2, 31, i < b.found() ? GREEN : LINE);
        int y = 36;
        for (String name : b.names()) {
            s.fit(Component.literal(name), 8, y, TEXT, 0, WIDE - 16);
            y += 10;
        }
        int left = b.species() - b.found();
        s.fit(left == 0 ? ui("lab.all") : Component.translatable("primordia.ui.voyage.panel.lab.left", left), 8, 60, left == 0 ? GREEN : ORANGE, 0, WIDE - 16);
    }

    /** The Chart room's table: a star chart with the ship at its middle, a compass rose, and where the ship is. */
    private void table(Screen s, VoyagePayloads.Ride r) {
        int gold = 0xFFC9A35A;
        s.box(0, 0, WIDE, HIGH, 0xFF0D1626);
        s.box(2, 2, WIDE - 2, 3, gold);
        s.box(2, HIGH - 3, WIDE - 2, HIGH - 2, gold);
        // The stars, the same each time, a little brighter and dimmer.
        java.util.Random sky = new java.util.Random(7);
        long now = net.minecraft.Util.getMillis();
        for (int i = 0; i < 70; i++) {
            float x = 4 + sky.nextFloat() * (WIDE - 8), y = 5 + sky.nextFloat() * (HIGH - 10);
            int a = 120 + (int) (100 * Math.abs(Math.sin(now / 900.0 + i)));
            s.over(x, y, x + (i % 9 == 0 ? 1.5f : 0.8f), y + (i % 9 == 0 ? 1.5f : 0.8f), a << 24 | 0xFFF2C8);
        }
        // Rings round the ship, as the map's reach rings are.
        float mx = WIDE / 2f, my = HIGH / 2f + 2;
        for (int ring = 10; ring <= 30; ring += 10)
            for (int deg = 0; deg < 360; deg += 10)
                s.box(mx + ring * Mth.cos(deg * Mth.DEG_TO_RAD) - 0.4f, my + ring * Mth.sin(deg * Mth.DEG_TO_RAD) - 0.4f, mx + ring * Mth.cos(deg * Mth.DEG_TO_RAD) + 0.4f, my + ring * Mth.sin(deg * Mth.DEG_TO_RAD) + 0.4f, 0xFF2C4A66);
        s.over(mx - 1.5f, my - 1.5f, mx + 1.5f, my + 1.5f, ORANGE);
        // The compass rose in a corner.
        float cx = WIDE - 16, cy = 18;
        s.box(cx - 0.5f, cy - 9, cx + 0.5f, cy + 9, gold);
        s.box(cx - 9, cy - 0.5f, cx + 9, cy + 0.5f, gold);
        s.text(Component.literal("N"), cx, cy - 16, gold, 0.5f, 0.6f);
        s.text(ui("table"), 8, 6, gold, 0, 1);
        s.fit(r == null ? ui("parked") : place(r), 8, 16, TEXT, 0, 64);
        s.fit(ui("table.use"), 8, HIGH - 16, TEAL, 0, WIDE / 2f);
        s.fit(ui("table.helm"), WIDE - 8, HIGH - 16, FAINT, 1, WIDE / 2f - 12);
    }

    /** The Engine room's board: the ship from above with its nose to the left, and in red whatever has power knocked out. */
    private void board(Screen s, VoyagePayloads.Ride r) {
        ShipBoards b = RideClient.boards();
        head(s, ui("board"), ORANGE, Component.literal(Math.round(r.hull() * 100) + "%"));
        // The words go at the top: the board's levers stand before the bottom of its screen.
        int along = 1, across = 1;
        for (ShipBoards.Block c : b.plan()) {
            along = Math.max(along, c.along() + 1);
            across = Math.max(across, c.across() + 1);
        }
        float size = Math.min(10, Math.min((WIDE - 16) / (float) along, 28 / (float) across));
        float left = WIDE / 2f - along * size / 2, top = 43 - across * size / 2, gap = Math.min(1, size / 5);
        for (ShipBoards.Block c : b.plan()) {
            boolean out = c.system() >= 0 && c.system() < b.knocked().size() && b.knocked().get(c.system()) > 0;
            float x = left + c.along() * size, y = top + c.across() * size;
            s.box(x, y, x + size - gap, y + size - gap, out ? RED : c.system() >= 0 ? TEAL : LINE);
        }
        var broken = b.out();
        s.fit(broken.map(k -> ui("board.out." + k.id())).orElseGet(() -> ui("board.fine")), 8, 18, broken.isPresent() ? RED : GREEN, 0, WIDE - 16);
    }

    /** The Larder's door: a smaller display set flat in it, with what the ship's food store holds. */
    private void larder(Interiors.PanelBlockEntity be, PoseStack pose, MultiBufferSource buffers) {
        dev.primordia.core.voyage.ship.LarderShelf shelf = RideClient.larder();
        if (shelf.slots() == 0) return; // not told yet
        pose.pushPose();
        pose.translate(0.5, 0, 0.5);
        pose.mulPose(Axis.YP.rotationDegrees(180 - be.getBlockState().getValue(Interiors.PanelBlock.FACING).toYRot()));
        pose.translate(0, 14 / 16f, 7 / 16f + 0.003f);
        pose.scale(1 / 160f, -1 / 160f, 1 / 160f);
        pose.translate(-WIDE / 2f, 0, 0);
        Screen s = new Screen(pose, buffers);
        s.box(0, 0, WIDE, HIGH, DARK);
        pose.translate(0, 0, 0.4f);
        s.text(ui("larder"), 8, 5, TEXT, 0, 1);
        s.text(Component.translatable("primordia.ui.voyage.panel.slots", shelf.used(), shelf.slots()), WIDE - 8, 6, FAINT, 1, 0.75f);
        s.box(6, 15, WIDE - 6, 16, LINE);
        if (shelf.rows().isEmpty()) s.text(ui("larder.empty"), 8, 20, FAINT, 0, 0.75f);
        for (int i = 0; i < shelf.rows().size(); i++) {
            var row = shelf.rows().get(i);
            net.minecraft.resources.ResourceLocation id = net.minecraft.resources.ResourceLocation.tryParse(row.item());
            Component name = id == null ? Component.literal(row.item()) : net.minecraft.core.registries.BuiltInRegistries.ITEM.get(id).getDescription();
            s.fit(name, 8, 19 + i * 10, i == 0 ? TEAL : TEXT, 0, WIDE - 40);
            s.text(Component.literal(String.valueOf(row.count())), WIDE - 8, 19 + i * 10, TEXT, 1, 1);
        }
        bar(s, "larder.full", shelf.full(), 62, ORANGE);
        pose.popPose();
    }

    /** The gunner's sight: the ships near this one with its nose up, the nearest of them and how far off it is, and the hull. */
    private void guns(Screen s, VoyagePayloads.Ride r, RideRules.Place at) {
        s.text(ui("guns"), 8, 5, TEXT, 0, 1);
        s.box(6, 15, WIDE - 6, 16, LINE);
        double yaw = at.yaw() * Mth.DEG_TO_RAD, ax = -Math.sin(yaw), az = Math.cos(yaw);
        float mx = 32, my = 40, reach = 20;
        for (int ring = 10; ring <= 20; ring += 10)
            for (int deg = 0; deg < 360; deg += 15)
                s.box(mx + ring * Mth.cos(deg * Mth.DEG_TO_RAD) - 0.5f, my + ring * Mth.sin(deg * Mth.DEG_TO_RAD) - 0.5f, mx + ring * Mth.cos(deg * Mth.DEG_TO_RAD) + 0.5f, my + ring * Mth.sin(deg * Mth.DEG_TO_RAD) + 0.5f, LINE);
        s.box(mx - reach, my, mx + reach, my + 0.5f, LINE);
        s.box(mx, my - reach, mx + 0.5f, my + reach, LINE);
        double nearest = Double.MAX_VALUE;
        for (RideRules.Place o : RideOutside.near()) {
            double dx = o.x() - at.x(), dz = o.z() - at.z(), far = Math.sqrt(dx * dx + dz * dz + (o.y() - at.y()) * (o.y() - at.y()));
            nearest = Math.min(nearest, far);
            double on = (dx * ax + dz * az) / SIGHT * reach, side = (-dx * az + dz * ax) / SIGHT * reach;
            double in = Math.min(1, (reach - 1) / Math.max(1e-3, Math.max(Math.abs(on), Math.abs(side)))); // at the edge, the way to it
            s.over(mx + (float) (side * in) - 1.5f, my - (float) (on * in) - 1.5f, mx + (float) (side * in) + 1.5f, my - (float) (on * in) + 1.5f, ORANGE);
        }
        s.over(mx - 1, my - 4, mx + 1, my + 3, TEXT);
        s.over(mx - 3, my, mx + 3, my + 1.5f, TEXT);
        int x = 62;
        s.text(ui("range"), x, 20, FAINT, 0, 0.75f);
        if (nearest == Double.MAX_VALUE) s.fit(ui("clear"), x, 28, TEAL, 0, WIDE - x - 6);
        else s.text(Component.literal(String.valueOf(Math.round(nearest))), x, 27, nearest <= SIGHT ? ORANGE : TEXT, 0, 1.2f);
        s.text(ui("hull"), x, 46, FAINT, 0, 0.75f);
        s.box(x, 54, WIDE - 8, 58, LINE);
        s.over(x, 54, x + (float) (Mth.clamp(r.hull(), 0, 1) * (WIDE - 8 - x)), 58, r.hull() < 0.3 ? RED : TEAL);
    }

    private static Component place(VoyagePayloads.Ride r) {
        return !r.at().isEmpty() ? Component.literal(r.at()) : ui(r.is(VoyagePayloads.Ride.SPACE) ? "deep" : "home");
    }

    private static Component ui(String key) {
        return Component.translatable("primordia.ui.voyage.panel." + key);
    }

    /** Draws on a screen, whose top left corner is 0, 0. */
    private final class Screen {
        private final PoseStack pose;
        private final MultiBufferSource buffers;

        Screen(PoseStack pose, MultiBufferSource buffers) {
            this.pose = pose;
            this.buffers = buffers;
        }

        void box(float x0, float y0, float x1, float y1, int colour) {
            box(x0, y0, x1, y1, 0, colour);
        }

        /** A box over the others. */
        void over(float x0, float y0, float x1, float y1, int colour) {
            box(x0, y0, x1, y1, 0.3f, colour);
        }

        private void box(float x0, float y0, float x1, float y1, float z, int colour) {
            VertexConsumer b = buffers.getBuffer(RenderType.textBackground());
            Matrix4f m = pose.last().pose();
            b.addVertex(m, x0, y0, z).setColor(colour).setLight(LightTexture.FULL_BRIGHT);
            b.addVertex(m, x0, y1, z).setColor(colour).setLight(LightTexture.FULL_BRIGHT);
            b.addVertex(m, x1, y1, z).setColor(colour).setLight(LightTexture.FULL_BRIGHT);
            b.addVertex(m, x1, y0, z).setColor(colour).setLight(LightTexture.FULL_BRIGHT);
        }

        /** @param right 0 to begin at x, 1 to end there, and 0.5 for its middle */
        void text(Component t, float x, float y, int colour, float right, float size) {
            pose.pushPose();
            pose.translate(x - font.width(t) * size * right, y, 0.3f);
            pose.scale(size, size, 1);
            font.drawInBatch(t, 0, 0, colour, false, pose.last().pose(), buffers, Font.DisplayMode.NORMAL, 0, LightTexture.FULL_BRIGHT);
            pose.popPose();
        }

        /** An item round this middle, laid flat on the screen. */
        void item(net.minecraft.world.item.ItemStack st, float x, float y, float size) {
            pose.pushPose();
            pose.translate(x, y, 0.4f);
            pose.scale(size, -size, 0.02f * size);
            net.minecraft.client.Minecraft.getInstance().getItemRenderer().renderStatic(st, net.minecraft.world.item.ItemDisplayContext.GUI, LightTexture.FULL_BRIGHT,
                    net.minecraft.client.renderer.texture.OverlayTexture.NO_OVERLAY, pose, buffers, null, 0);
            pose.popPose();
        }

        /** An arrow round this middle, turned so far to the right from pointing up. */
        void arrow(float x, float y, double deg) {
            Component up = Component.literal("\u2191");
            pose.pushPose();
            pose.translate(x, y, 0.3f);
            pose.mulPose(Axis.ZP.rotationDegrees((float) deg));
            font.drawInBatch(up, -font.width(up) / 2f + 0.5f, -3.5f, TEXT, false, pose.last().pose(), buffers, Font.DisplayMode.NORMAL, 0, LightTexture.FULL_BRIGHT);
            pose.popPose();
        }

        /** The same, made smaller where it would be wider than this. */
        void fit(Component t, float x, float y, int colour, float right, float wide) {
            text(t, x, y, colour, right, Math.min(1, wide / Math.max(1, font.width(t))));
        }
    }
}
