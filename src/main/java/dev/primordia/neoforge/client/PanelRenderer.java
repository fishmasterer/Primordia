package dev.primordia.neoforge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import dev.primordia.core.voyage.ship.Places;
import dev.primordia.core.voyage.ship.RideRules;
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
 * station how hard the engines push. The screen is where {@code tools/art/make_ship_rooms.py} has it in the model.
 */
final class PanelRenderer implements BlockEntityRenderer<Interiors.PanelBlockEntity> {
    /** The size of a screen, 128 of these to a block. */
    private static final int WIDE = 120, HIGH = 72;
    private static final int TEXT = 0xFFE8F4F0, FAINT = 0xFF7F97A0, TEAL = 0xFF6AE8D8, ORANGE = 0xFFE8A23C, RED = 0xFFE0503C, LINE = 0xFF2C4650, DARK = 0xFF11161C;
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

    @Override
    public int getViewDistance() {
        return 16;
    }

    @Override
    public void render(Interiors.PanelBlockEntity be, float partial, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        if (be.getBlockState().is(Interiors.LARDER.get())) {
            larder(be, pose, buffers);
            return;
        }
        VoyagePayloads.Ride r = RideClient.now();
        RideRules.Place at = r == null ? null : RideClient.place(partial);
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

    /** The Sick bay's station, a medical monitor: a heart trace running across in green, the health of whoever looks, and the rule. */
    private void medic(Screen s) {
        var me = net.minecraft.client.Minecraft.getInstance().player;
        int green = 0xFF5FD38A;
        s.text(Component.literal("\u271A"), 8, 4, RED, 0, 1); // the cross
        s.text(ui("medic"), 18, 5, TEXT, 0, 1);
        s.box(6, 15, WIDE - 6, 16, LINE);
        float share = me == null ? 1 : me.getHealth() / Math.max(1, me.getMaxHealth());
        // The trace: flat, then a beat, every so often; a weaker heart beats faster and lower.
        long now = net.minecraft.Util.getMillis();
        int beat = share < 0.3f ? 22 : 34, mid = 31;
        float head = (now / 25 % WIDE);
        for (int x = 8; x < WIDE - 8; x++) {
            int k = Math.floorMod(x - (int) head, beat);
            float y = mid - (k == 3 ? 3 : k == 4 ? -9 * Math.max(0.4f, share) : k == 5 ? 5 : k == 7 ? -2 : 0);
            float age = Math.floorMod((int) head - x, WIDE) / (float) WIDE; // newest brightest
            int a = (int) (255 * (1 - age * 0.85f));
            s.box(x, y, x + 1, y + 1, a << 24 | (share < 0.3f ? RED : green) & 0xFFFFFF);
        }
        float left = 48; // where the rate may begin: past the health, however long
        if (me != null) {
            s.text(Component.literal("\u2665"), 8, 44, share < 0.3f ? RED : green, 0, 1);
            Component health = Component.literal(Math.round(me.getHealth()) + " / " + Math.round(me.getMaxHealth()));
            s.text(health, 18, 44, TEXT, 0, 1);
            left = 18 + font.width(health) + 4;
        }
        s.fit(Component.translatable("primordia.ui.voyage.panel.medic.rate", dev.primordia.core.voyage.ship.SickBay.EVERY_SECONDS), WIDE - 8, 45, green, 1, WIDE - 8 - left);
        s.fit(Component.translatable("primordia.ui.voyage.panel.medic.rest", dev.primordia.core.voyage.ship.SickBay.UNHURT_SECONDS), 8, 56, FAINT, 0, WIDE - 16);
        s.fit(Component.translatable("primordia.ui.voyage.panel.medic.quiet", dev.primordia.core.voyage.ship.SickBay.QUIET_SECONDS), 8, 64, FAINT, 0, WIDE - 16);
    }

    /** The Lab's bench: a strand of DNA turning, and what the room does for surveys. */
    private void lab(Screen s) {
        int green = 0xFF5FD38A;
        s.text(ui("lab"), 8, 5, TEXT, 0, 1);
        s.box(6, 15, WIDE - 6, 16, LINE);
        double turn = net.minecraft.Util.getMillis() / 600.0;
        for (int i = 0; i < 26; i++) { // two strands round each other, with rungs between
            float y = 19 + i * 2;
            float a = (float) Math.sin(turn + i * 0.45), b = -a;
            float x0 = 22 + a * 10, x1 = 22 + b * 10;
            if (i % 3 == 0) s.box(Math.min(x0, x1), y, Math.max(x0, x1), y + 0.6f, LINE);
            s.over(x0 - 1, y - 1, x0 + 1, y + 1, Math.cos(turn + i * 0.45) > 0 ? TEAL : 0xFF2E7A72);
            s.over(x1 - 1, y - 1, x1 + 1, y + 1, Math.cos(turn + i * 0.45) < 0 ? green : 0xFF2E6A48);
        }
        int x = 42;
        s.text(Component.literal("+" + Math.round(dev.primordia.core.voyage.SurveyRules.LAB_MORE * 100) + "%"), x, 21, green, 0, 1.6f);
        s.fit(Component.translatable("primordia.ui.voyage.panel.lab.more", Math.round(dev.primordia.core.voyage.SurveyRules.LAB_MORE * 100)), x, 36, TEXT, 0, WIDE - x - 6);
        s.fit(ui("lab.while"), x, 45, FAINT, 0, WIDE - x - 6);
        s.box(x, 54, WIDE - 6, 55, LINE);
        s.fit(ui("lab.study"), x, 59, TEAL, 0, WIDE - x - 6);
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

    /** The Engine room's board: three dials, for the drive's spool, the energy and the hull, and how fast systems come back. */
    private void board(Screen s, VoyagePayloads.Ride r) {
        s.text(ui("board"), 8, 4, ORANGE, 0, 1);
        s.box(6, 14, WIDE - 6, 15, ORANGE & 0x80FFFFFF);
        dial(s, 22, 40, "warp", r.warping(), TEAL);
        dial(s, 60, 40, "energy", r.tank(), ORANGE);
        dial(s, 98, 40, "hull", r.hull(), r.hull() < 0.3 ? RED : TEAL);
        s.fit(Component.translatable("primordia.ui.voyage.panel.board.mends", dev.primordia.core.voyage.ship.RoomKind.ENGINE_ROOM_MENDS), WIDE / 2f, 61, FAINT, 0.5f, WIDE - 16);
    }

    /** A gauge: an arc of ticks from left to right, lit up to its share, with a needle. */
    private void dial(Screen s, float cx, float cy, String name, double share, int colour) {
        float r = 14;
        double v = Mth.clamp(share, 0, 1);
        for (int i = 0; i <= 20; i++) {
            double a = Math.PI + Math.PI * i / 20;
            float x = cx + (float) Math.cos(a) * r, y = cy + (float) Math.sin(a) * r;
            s.box(x - 0.8f, y - 0.8f, x + 0.8f, y + 0.8f, i / 20.0 <= v ? colour : LINE);
        }
        double a = Math.PI + Math.PI * v;
        for (int k = 0; k < 10; k++) {
            float x = cx + (float) Math.cos(a) * k, y = cy + (float) Math.sin(a) * k;
            s.over(x - 0.5f, y - 0.5f, x + 0.5f, y + 0.5f, TEXT);
        }
        s.over(cx - 1.5f, cy - 1.5f, cx + 1.5f, cy + 1.5f, TEXT);
        s.text(ui(name), cx, cy + 4, FAINT, 0.5f, 0.6f);
        s.text(Component.literal(Math.round(v * 100) + "%"), cx, cy - 9, TEXT, 0.5f, 0.6f);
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
