package dev.primordia.neoforge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.primordia.core.battle.Shape;
import dev.primordia.core.civ.war.Troop;
import dev.primordia.core.field.FieldCommand;
import dev.primordia.core.field.GroupMood;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.field.FieldLevel;
import dev.primordia.neoforge.client.ui.Fine;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.network.FieldGroupsPayload;
import dev.primordia.neoforge.network.FieldOrderPayload;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.RenderGuiLayerEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Leading your groups in a battle, with the orders key held (docs/battlefields.md). You still walk and look round; the numbers
 * pick groups, the mouse sends them somewhere or at somebody, the wheel changes their shape and a few letters give the other
 * orders. Tapped, the key calls everyone to you. Let go, and every key is Minecraft's again.
 */
@EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT)
public final class BattleOrdersClient {
    private BattleOrdersClient() {}

    /** Ticks: a shorter press is a tap, and how long F is held to have them leave the field. */
    private static final int TAP = 6, RETREAT = 20;
    /** Blocks a drag has to be before it draws a line. */
    private static final double DRAWN = 2.5;
    /** The letters that give orders, which do nothing else meanwhile. */
    private static final Set<Integer> LETTERS = Set.of(GLFW.GLFW_KEY_Q, GLFW.GLFW_KEY_E, GLFW.GLFW_KEY_R, GLFW.GLFW_KEY_F, GLFW.GLFW_KEY_C, GLFW.GLFW_KEY_G, GLFW.GLFW_KEY_B);

    private static List<FieldGroupsPayload.Row> groups = List.of();
    /** Which sorts of troop the next order is for, a bit each. */
    private static int picked = FieldCommand.ALL;
    /** The numbers pressed since the key went down: the first picks anew, the rest add. */
    private static boolean picking, used, down;
    private static int heldFor, backFor = -1;
    /** Where a drag began, and which mouse buttons were pressed as orders, so that letting go of them is one too. */
    @Nullable private static Vec3 from;
    private static boolean leftDown, rightDown;
    /** Whether an enemy is looked at, for the word beside the right button. */
    private static boolean foe;

    private record Mark(double x, double y, double z, boolean fits) {}

    private static List<Mark> marks = List.of();

    private static List<FieldGroupsPayload.Foe> foes = List.of(), friends = List.of();
    private static int plan = -1;
    /** Whether the orders key has done something while a wheel or map was open, so that it isn't a tap once that closes. */
    private static boolean opened;
    /** Set while pictures are taken, which hold the key down without a hand on it. */
    static boolean pictures;

    static void accept(FieldGroupsPayload msg) {
        groups = msg.groups();
        foes = msg.foes();
        friends = msg.friends();
        plan = msg.plan();
    }

    static List<FieldGroupsPayload.Row> groups() {
        return groups;
    }

    static List<FieldGroupsPayload.Foe> foes() {
        return foes;
    }

    /** The groups of friends on the player's side, who are not theirs to order. */
    static List<FieldGroupsPayload.Foe> friends() {
        return friends;
    }

    /** Which of {@link FieldCommand#PLANS} the captains were given, or -1. */
    static int plan() {
        return plan;
    }

    static int picked() {
        return picked;
    }

    /** The next orders are for these sorts of troop alone. */
    static void pickOnly(int bits) {
        picked = bits;
        picking = false;
    }

    /** Whether the player leads groups in a battle now, so that the orders key means them. */
    static boolean on() {
        Minecraft mc = Minecraft.getInstance();
        return !groups.isEmpty() && mc.player != null && mc.level != null && (FieldLevel.is(mc.level.dimension()) || BattleHud.siege());
    }

    /** Whether the cards and the map are up. */
    static boolean showsOrders() { return held() && heldFor > TAP; }

    private static boolean held() {
        return down && on();
    }

    // ---- keys -------------------------------------------------------------------------------------------------

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void before(ClientTickEvent.Pre e) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || !FieldLevel.is(mc.level.dimension()) && !BattleHud.siege()) groups = List.of();
        boolean now = on() && mc.screen == null && PlayerFormClient.ORDERS.isDown();
        if (now && !down) {
            heldFor = 0;
            picking = false;
            used = opened;
            opened = false;
        }
        if (!now && down) {
            if (on() && mc.screen == null && heldFor < TAP && !used) say(FieldOrderPayload.of(FieldCommand.Say.FOLLOW, FieldCommand.ALL));
            from = null;
            backFor = -1;
            marks = List.of();
        }
        down = now;
        if (on() && !BattleHud.siege() && mc.screen == null) while (DeepClient.MAP.consumeClick()) open(mc, new BattleMapScreen());
        if (!PlayerFormClient.ORDERS.isDown() && mc.screen == null) opened = false;
        if (!down || mc.screen != null) return;
        // A controller has no other keys to give orders with: there the button opens the wheel.
        if (++heldFor > TAP && !used && !byKey(mc)) {
            open(mc, new BattleWheelScreen(true));
            return;
        }
        if (backFor >= 0 && ++backFor >= RETREAT) {
            backFor = -1;
            give(FieldCommand.Say.RETREAT);
        }
        // What the letters and numbers mean at other times waits: nothing is dropped, opened or swapped.
        for (KeyMapping k : mc.options.keyMappings) if (taken(k.getKey().getValue()) && k != PlayerFormClient.ORDERS) {
            while (k.consumeClick()) { }
            k.setDown(false);
        }
        marks = heldFor > TAP || from != null ? marks(mc) : List.of();
        EntityHitResult who = who(mc, look(mc).getLocation());
        foe = who != null && !BattleHud.ours((CreatureEntity) who.getEntity());
    }

    private static void open(Minecraft mc, net.minecraft.client.gui.screens.Screen screen) {
        used = opened = true;
        from = null;
        backFor = -1;
        marks = List.of();
        mc.setScreen(screen);
    }

    /** Whether it is a key or a mouse button that holds the orders key down, and not a controller. */
    private static boolean byKey(Minecraft mc) {
        if (pictures) return true;
        var key = PlayerFormClient.ORDERS.getKey();
        long window = mc.getWindow().getWindow();
        return key.getType() == com.mojang.blaze3d.platform.InputConstants.Type.MOUSE ? GLFW.glfwGetMouseButton(window, key.getValue()) == GLFW.GLFW_PRESS
                : com.mojang.blaze3d.platform.InputConstants.isKeyDown(window, key.getValue());
    }

    private static boolean taken(int key) {
        return key == GLFW.GLFW_KEY_TAB || LETTERS.contains(key) || key >= GLFW.GLFW_KEY_0 && key <= GLFW.GLFW_KEY_9;
    }

    @SubscribeEvent
    public static void key(InputEvent.Key e) {
        if (!held() || Minecraft.getInstance().screen != null) return;
        int k = e.getKey();
        if (e.getAction() == GLFW.GLFW_PRESS && k == GLFW.GLFW_KEY_TAB) {
            open(Minecraft.getInstance(), new BattleWheelScreen(false));
            return;
        }
        if (e.getAction() == GLFW.GLFW_RELEASE && k == GLFW.GLFW_KEY_F && backFor >= 0) {
            backFor = -1;
            give(FieldCommand.Say.FALL_BACK);
        }
        if (e.getAction() != GLFW.GLFW_PRESS) return;
        if (k == GLFW.GLFW_KEY_F) {
            backFor = 0;
            used = true;
        } else press(k);
    }

    /** What a number or letter orders, but for F, which can be held. False for any other key. */
    static boolean press(int k) {
        if (k == GLFW.GLFW_KEY_0) pick(FieldCommand.ALL, true);
        else if (k > GLFW.GLFW_KEY_0 && k <= GLFW.GLFW_KEY_0 + FieldCommand.GROUPS) {
            int bit = 1 << k - GLFW.GLFW_KEY_1;
            if ((bit & here()) != 0) pick(bit, false);
        }
        switch (k) {
            case GLFW.GLFW_KEY_Q -> give(FieldCommand.Say.FOLLOW);
            case GLFW.GLFW_KEY_E -> give(FieldCommand.Say.CHARGE);
            case GLFW.GLFW_KEY_R -> give(FieldCommand.Say.HOLD);
            case GLFW.GLFW_KEY_C -> give(FieldCommand.Say.SHOTS);
            case GLFW.GLFW_KEY_G -> give(FieldCommand.Say.OWN_CALL);
            case GLFW.GLFW_KEY_B -> {
                if (BattleHud.sounds()) give(FieldCommand.Say.HORN);
            }
            default -> {
                return k >= GLFW.GLFW_KEY_0 && k <= GLFW.GLFW_KEY_9;
            }
        }
        return true;
    }

    private static void pick(int bits, boolean all) {
        picked = all || !picking ? bits : picked ^ bits;
        if (picked == 0) picked = bits;
        picking = !all;
        used = true;
        Tidepool.click();
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void mouse(InputEvent.MouseButton.Pre e) {
        Minecraft mc = Minecraft.getInstance();
        boolean left = e.getButton() == GLFW.GLFW_MOUSE_BUTTON_LEFT, right = e.getButton() == GLFW.GLFW_MOUSE_BUTTON_RIGHT;
        if (e.getButton() == GLFW.GLFW_MOUSE_BUTTON_MIDDLE && e.getAction() == GLFW.GLFW_PRESS && held() && mc.screen == null) {
            e.setCanceled(true);
            open(mc, new BattleWheelScreen(false));
            return;
        }
        if (!left && !right) return;
        if (e.getAction() == GLFW.GLFW_RELEASE) {
            if (left ? !leftDown : !rightDown) return;
            e.setCanceled(true);
            if (left) leftDown = false;
            else rightDown = false;
            if (left && from != null && held()) go(mc);
            from = null;
            return;
        }
        if (!held() || mc.screen != null) return;
        e.setCanceled(true);
        used = true;
        if (left) {
            leftDown = true;
            from = spot(mc);
        } else {
            rightDown = true;
            at(mc);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void scroll(InputEvent.MouseScrollingEvent e) {
        if (!held() || e.getScrollDeltaY() == 0) return;
        e.setCanceled(true);
        turn(e.getScrollDeltaY());
    }

    /** The next shape for those picked, or the one before. */
    static void turn(double scrolled) {
        FieldGroupsPayload.Row first = chosen().stream().findFirst().orElse(null);
        if (first == null) return;
        Shape to = FieldCommand.turn(first.shape(), scrolled > 0 ? -1 : 1);
        // Shown at once, so that a quick turn of the wheel goes on from there and not from what the server last said.
        groups = groups.stream().map(r -> has(picked, r) ? r.shaped(to) : r).toList();
        send(new FieldOrderPayload(FieldCommand.Say.SHAPE, picked, 0, 0, 0, 0, 0, to, -1));
    }

    // ---- orders -----------------------------------------------------------------------------------------------

    static boolean has(int bits, FieldGroupsPayload.Row r) {
        return (bits & 1 << r.sort().ordinal()) != 0;
    }

    private static int here() {
        int bits = 0;
        for (FieldGroupsPayload.Row r : groups) bits |= 1 << r.sort().ordinal();
        return bits;
    }

    /** The groups the next order is for. */
    static List<FieldGroupsPayload.Row> chosen() {
        return groups.stream().filter(r -> has(picked, r) && !r.broken() && r.count() > 0).toList();
    }

    static void give(FieldCommand.Say say) {
        send(FieldOrderPayload.of(say, picked));
    }

    static void send(FieldOrderPayload order) {
        used = true;
        say(order);
    }

    private static void say(FieldOrderPayload order) {
        PacketDistributor.sendToServer(order);
        Tidepool.click();
    }

    /** The ground the player looks at, or null for the sky and what is out of reach. */
    @Nullable
    private static Vec3 spot(Minecraft mc) {
        HitResult hit = look(mc);
        return hit.getType() == HitResult.Type.MISS ? null : hit.getLocation();
    }

    private static BlockHitResult look(Minecraft mc) {
        Vec3 eye = BattleView.eye(mc);
        return mc.level.clip(new ClipContext(eye, eye.add(mc.player.getLookAngle().scale(FieldCommand.REACH)), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, mc.player));
    }

    /** A place to stand, as a click or a drag tells it: the middle, which way to face, and how wide. */
    private record Line(double x, double z, double faceX, double faceZ, double width) {}

    @Nullable
    private static Line line(Minecraft mc) {
        Vec3 to = spot(mc), start = from == null ? to : from;
        if (start == null) return null;
        double yaw = Math.toRadians(mc.player.getYRot()), fx = -Math.sin(yaw), fz = Math.cos(yaw);
        double dx = to == null ? 0 : to.x - start.x, dz = to == null ? 0 : to.z - start.z, d = Math.hypot(dx, dz);
        if (from == null || d < DRAWN) return new Line(start.x, start.z, fx, fz, 0);
        double ax = -dz / d, az = dx / d; // across the line, on the side away from whoever draws it
        if (ax * fx + az * fz < 0) {
            ax = -ax;
            az = -az;
        }
        return new Line(start.x + dx / 2, start.z + dz / 2, ax, az, Mth.clamp(d, FieldCommand.NARROW, FieldCommand.WIDEST));
    }

    static void go(Minecraft mc) {
        Line l = line(mc);
        if (l != null) send(new FieldOrderPayload(FieldCommand.Say.GO, picked, l.x, l.z, (float) l.faceX, (float) l.faceZ, (float) l.width, Shape.LINE, -1));
    }

    /** The creature looked at, nearer than {@code end}, or null. */
    @Nullable
    private static EntityHitResult who(Minecraft mc, Vec3 end) {
        Vec3 eye = BattleView.eye(mc);
        return ProjectileUtil.getEntityHitResult(mc.level, mc.player, eye, end, new AABB(eye, end).inflate(1), e -> e instanceof CreatureEntity && e.isAlive(), 0.6f);
    }

    /** At whoever is looked at, or facing the ground there. Whether they are foes is for the server to say. */
    static void at(Minecraft mc) {
        BlockHitResult ground = look(mc);
        Vec3 end = ground.getLocation();
        EntityHitResult who = who(mc, end);
        if (who != null) {
            Entity t = who.getEntity();
            send(new FieldOrderPayload(FieldCommand.Say.ATTACK, picked, t.getX(), t.getZ(), 0, 0, 0, Shape.LINE, t.getId()));
        } else if (ground.getType() != HitResult.Type.MISS) send(new FieldOrderPayload(FieldCommand.Say.FACE, picked, end.x, end.z, 0, 0, 0, Shape.LINE, -1));
    }

    // ---- marks on the ground ----------------------------------------------------------------------------------

    /** Where each of those picked would stand if the button were let go now. */
    private static List<Mark> marks(Minecraft mc) {
        Line l = line(mc);
        List<FieldGroupsPayload.Row> who = chosen();
        if (l == null || who.isEmpty()) return List.of();
        List<FieldCommand.Spot> spots = FieldCommand.lay(who.stream().map(r -> new FieldCommand.Part(r.count(), r.body(), r.shape(), FieldCommand.behind(r.sort()))).toList(), l.x, l.z, l.faceX, l.faceZ, l.width);
        double near = from == null ? spot(mc).y : from.y;
        List<Mark> out = new ArrayList<>();
        for (int i = 0; i < who.size(); i++) for (double[] place : who.get(i).shape().places(who.get(i).count(), who.get(i).body(), who.get(i).deep(), spots.get(i).width())) {
            double[] at = FieldCommand.stand(spots.get(i), place, l.faceX, l.faceZ);
            out.add(mark(mc, at[0], at[1], near));
        }
        return out;
    }

    private static Mark mark(Minecraft mc, double x, double z, double near) {
        BlockPos.MutableBlockPos p = BlockPos.containing(x, near + 12, z).mutable();
        for (int i = 0; i < 28; i++, p.move(0, -1, 0)) {
            var state = mc.level.getBlockState(p);
            if (!state.getFluidState().isEmpty()) return new Mark(x, p.getY() + 0.9, z, mc.level.getFluidState(p.below()).isEmpty());
            var shape = state.getCollisionShape(mc.level, p);
            if (!shape.isEmpty()) return new Mark(x, p.getY() + shape.max(net.minecraft.core.Direction.Axis.Y), z, !state.is(net.minecraft.tags.BlockTags.LEAVES) && !state.is(net.minecraft.tags.BlockTags.LOGS));
        }
        return new Mark(x, near, z, false);
    }

    @SubscribeEvent
    public static void world(RenderLevelStageEvent e) {
        if (e.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES || CampView.picture() || marks.isEmpty()) return; // see HutStakePreview: survives Sodium
        Minecraft mc = Minecraft.getInstance();
        Vec3 cam = e.getCamera().getPosition();
        PoseStack pose = e.getPoseStack();
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        VertexConsumer lines = buffers.getBuffer(RenderType.lines());
        pose.pushPose();
        pose.translate(-cam.x, -cam.y, -cam.z);
        for (Mark m : marks)
            LevelRenderer.renderLineBox(pose, lines, m.x - 0.3, m.y + 0.02, m.z - 0.3, m.x + 0.3, m.y + (from == null ? 0.1 : 1.2), m.z + 0.3, m.fits ? 0.45f : 0.95f, m.fits ? 0.95f : 0.3f, m.fits ? 0.6f : 0.3f, from == null ? 0.5f : 1);
        pose.popPose();
        buffers.endBatch(RenderType.lines());
    }

    // ---- the screen -------------------------------------------------------------------------------------------

    /** The letters' orders, in the order they are listed, and those before the horn. */
    private static final List<String> KEYS = List.of("q", "e", "r", "f", "c", "g"), FORMING = List.of("q", "e", "r", "f", "c", "g", "b");
    private static final int WORDS = 0xFFFAEA, PICKED = 0xFFE29A, QUIET = 0xD0BD96, SHADE = 0x780E0806;
    /** Fine pixels between two orders in the list, and the width your own health takes at the bottom left ({@link BattleHud}). */
    private static final int LINE = 14, HEALTH = 136;

    @SubscribeEvent
    public static void hotbar(RenderGuiLayerEvent.Pre e) {
        if (!e.getName().equals(VanillaGuiLayers.HOTBAR)) return;
        if (!held()) {
            if (BattleHud.on() && !BattleHud.forming()) e.setCanceled(true); // before the horn defences are laid from it
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.options.hideGui) return;
        e.setCanceled(true);
        if (mc.screen != null) return; // the wheel and the map have what they need themselves
        try (Fine f = Fine.open(e.getGuiGraphics())) {
            Row row = Row.of(f.w, f.h, sorts().size(), false);
            aim(f, mc, keysTop(f, row), keys(f, row));
            int size = f.w < 400 ? 64 : 78;
            if (!BattleHud.siege()) { // a city has no map of its own
                FieldMapView.small(f, f.w - size - 8, 9, size);
                String key = DeepClient.MAP.getTranslatedKeyMessage().getString();
                double left = f.w - 7 - Fine.keyWide(key);
                f.key(key, left, size + 13, false);
                f.say(Component.literal(Tidepool.tr("battle.say.map")), left - 4, size + 14, 0xECDFBF, 1);
            }
            cards(f, row);
        }
    }

    /** Darkens the edges while the orders are up, under everything else of the battle's, so that their words read without a panel. */
    static void shade(Fine f) {
        if (Minecraft.getInstance().screen instanceof BattleWheelScreen) {
            f.box(0, 0, f.w, f.h, 0x470E0806);
            f.shade(0, f.h - 60, f.w, 60, 0x9E0E0806, true);
            return;
        }
        if (!held() || Minecraft.getInstance().screen != null) return;
        f.shade(0, 0, 120, f.h, SHADE, false);
        f.shade(0, f.h - 64, f.w, 64, SHADE, true);
    }

    /** The sorts of troop there are, in the order of their cards. */
    private static List<Troop.Group> sorts() {
        return groups.stream().map(FieldGroupsPayload.Row::sort).distinct().sorted().toList();
    }

    /**
     * Where the groups stand along the bottom, in fine pixels: the first one's middle, from one to the next, and how high.
     * {@code words}: whether there is room for what each is called and does. {@code brief}: no words at all, as under the map.
     */
    private record Row(double x, double y, int step, boolean words, boolean brief) {
        static Row of(double w, double h, int n, boolean brief) {
            int step = (int) Math.min(w < 400 ? 58 : 64, (w - 14) / Math.max(1, n));
            double x = Math.round((w - step * (n - 1)) / 2);
            // Over your own health where they would lie on it.
            double y = brief ? h - 19 : x - step / 2.0 < HEALTH ? h - 60 : h - 46;
            return new Row(x, y, step, !brief && step >= 50, brief);
        }

        double top() {
            return y - 20;
        }
    }

    /** Fine pixels the groups take at the bottom of the map's screen. */
    static final int BRIEF = 42;

    /** Picks the group whose place under the map is there. False if none is. */
    static boolean pickAt(double width, double height, double mouseX, double mouseY) {
        List<Troop.Group> sorts = sorts();
        Row row = Row.of(Fine.from(width), Fine.from(height), sorts.size(), true);
        int at = (int) Math.floor((Fine.from(mouseX) - row.x) / row.step + 0.5);
        if (Fine.from(mouseY) < row.top() || at < 0 || at >= sorts.size()) return false;
        pick(1 << sorts.get(at).ordinal(), false);
        return true;
    }

    /** Whether the groups under the map or the wheel lie where your own health is. */
    static boolean overHealth(Fine f) {
        if (Minecraft.getInstance().screen instanceof BattleWheelScreen) return true;
        if (!(Minecraft.getInstance().screen instanceof BattleMapScreen)) return false;
        Row row = Row.of(f.w, f.h, sorts().size(), true);
        return row.x - row.step / 2.0 < HEALTH;
    }

    /** The groups under the map. */
    static void brief(Fine f) {
        cards(f, Row.of(f.w, f.h, sorts().size(), true));
    }

    private static void cards(Fine f, Row row) {
        List<Troop.Group> sorts = sorts();
        long lit = sorts.stream().filter(s -> (picked & 1 << s.ordinal()) != 0).count();
        for (int i = 0; i < sorts.size(); i++) {
            boolean on = (picked & 1 << sorts.get(i).ordinal()) != 0;
            card(f, sorts.get(i), row.x + i * row.step, row.y - (on && lit < sorts.size() ? 3 : 0), row, on, row.words || on && lit == 1 && !row.brief);
        }
    }

    /** A group: its number, the pennant it carries on the field, how many stand, and what it is doing. */
    private static void card(Fine f, Troop.Group sort, double x, double y, Row row, boolean on, boolean words) {
        int count = 0, came = 0;
        FieldGroupsPayload.Row first = null;
        GroupMood mood = GroupMood.STEADY;
        for (FieldGroupsPayload.Row r : groups) if (r.sort() == sort) {
            count += r.count();
            came += r.came();
            if (r.broken() || r.count() == 0) continue;
            if (first == null) first = r;
            if (r.mood().ordinal() > mood.ordinal()) mood = r.mood();
        }
        boolean gone = first == null;
        int bar = row.words ? 34 : 26, ink = gone ? Fine.THEM_TEXT & 0xFFFFFF : on ? PICKED : WORDS;
        String number = String.valueOf(sort.ordinal() + 1);
        f.key(number, x - Fine.keyWide(number) / 2.0 - 0.5, y - 17, on);
        f.sprite(BattleHud.pennant(true, sort, gone ? GroupMood.RUNNING : mood), x - 15, y - 2, 19, 31);
        f.say(Tidepool.title(String.valueOf(count)), x - 2, y + 1, ink, 0);
        f.bar(4, x - bar / 2.0 - 0.5, y + 14, bar, Fine.US, count / (double) Math.max(1, came));
        if (!words) return;
        Font font = Tidepool.font();
        String does = gone ? Tidepool.tr("battle.broken") : first.told().map(k -> Tidepool.tr("battle.does." + k.name().toLowerCase(Locale.ROOT))).orElseGet(() -> Tidepool.tr("battle.does.captain"));
        int room = Math.max(54, row.step - 4);
        f.say(Component.literal(Tidepool.fit(font, Tidepool.tr("battle.group." + sort.name().toLowerCase(Locale.ROOT)), room)), x, y + 18, ink, 0.5);
        f.say(Component.literal(Tidepool.fit(font, does, room)), x, y + 28, gone ? Fine.THEM_TEXT & 0xFFFFFF : QUIET, 0.5);
    }

    private static List<String> letters() {
        return BattleHud.forming() ? FORMING : KEYS;
    }

    private static int keysHigh() {
        return letters().size() * LINE + 4 + Fine.KEY_H;
    }

    private static double keysTop(Fine f, Row row) {
        return Math.round(Math.min((f.h - 40 - keysHigh()) / 2 + 8, row.top() - keysHigh() - 4));
    }

    /** What each letter orders, down the left side. Returns where the last line ends. */
    private static double keys(Fine f, Row row) {
        double y = keysTop(f, row);
        for (String k : letters()) {
            f.key(Tidepool.tr("battle.key." + k), 6, y, k.equals("f") && backFor >= 0);
            String says = k.equals("c") && chosen().stream().anyMatch(FieldGroupsPayload.Row::holdsShots) ? "shoot" : k.equals("f") && backFor > TAP ? "leave" : k;
            f.say(Component.literal(Tidepool.tr("battle.say." + says)), 21, y + 1, WORDS, 0);
            y += LINE;
        }
        int wide = f.key(Tidepool.tr("battle.key.wheel"), 6, y + 4, false);
        f.say(Component.literal(Tidepool.tr("battle.say.wheel")), 11 + wide, y + 5, WORDS, 0);
        return 11 + wide + Tidepool.font().width(Tidepool.tr("battle.say.wheel"));
    }

    /** What the mouse would do now, just under the crosshair, and beside the list of orders where it reaches that far: from {@code top} on, its last line {@code left} wide. */
    private static void aim(Fine f, Minecraft mc, double top, double left) {
        FieldGroupsPayload.Row first = chosen().stream().findFirst().orElse(null);
        if (first == null) return;
        Font font = Tidepool.font();
        String[] marks = {"left", "right", "wheel"}, says = {Tidepool.tr(from == null ? "battle.say.left" : "battle.say.drag"), Tidepool.tr(foe ? "battle.say.right" : "battle.say.face"),
                Tidepool.tr("battle.say.shape_now", Tidepool.tr("battle.shape." + first.shape().name().toLowerCase(Locale.ROOT)))};
        int wide = 9 * 2;
        for (String s : says) wide += 12 + font.width(s);
        double y = Math.round(f.h / 2 + 27), last = top + keysHigh() - Fine.KEY_H;
        // Level with a longer line, it goes down to the last one, which is short.
        if (Math.abs(y - last) < LINE || y < last && y > top - LINE && f.w < 400) y = last;
        double x = Math.round(Math.max(f.w / 2 - wide / 2.0, y == last ? left + 8 : 0));
        for (int i = 0; i < says.length; i++) {
            f.sprite("mouse_" + marks[i], x, y, 18, 26);
            f.say(Component.literal(says[i]), x + 12, y + 1, WORDS, 0);
            x += 21 + font.width(says[i]);
        }
    }
}
