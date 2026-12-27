package dev.primordia.neoforge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.primordia.core.battle.Shape;
import dev.primordia.core.civ.war.Troop;
import dev.primordia.core.field.FieldCommand;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.field.FieldLevel;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.network.FieldGroupsPayload;
import dev.primordia.neoforge.network.FieldOrderPayload;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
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

    private record Mark(double x, double y, double z, boolean fits) {}

    private static List<Mark> marks = List.of();

    private static List<FieldGroupsPayload.Foe> foes = List.of();
    private static int plan = -1;
    /** Whether the orders key has done something while a wheel or map was open, so that it isn't a tap once that closes. */
    private static boolean opened;
    /** Set while pictures are taken, which hold the key down without a hand on it. */
    static boolean pictures;

    static void accept(FieldGroupsPayload msg) {
        groups = msg.groups();
        foes = msg.foes();
        plan = msg.plan();
    }

    static List<FieldGroupsPayload.Row> groups() {
        return groups;
    }

    static List<FieldGroupsPayload.Foe> foes() {
        return foes;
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
        return !groups.isEmpty() && mc.player != null && mc.level != null && FieldLevel.is(mc.level.dimension());
    }

    private static boolean held() {
        return down && on();
    }

    // ---- keys -------------------------------------------------------------------------------------------------

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void before(ClientTickEvent.Pre e) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || !FieldLevel.is(mc.level.dimension())) groups = List.of();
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
        if (on() && mc.screen == null) while (DeepClient.MAP.consumeClick()) open(mc, new BattleMapScreen());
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
                if (BattleHud.forming()) give(FieldCommand.Say.HORN);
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
        Vec3 eye = mc.player.getEyePosition();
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

    /** At whoever is looked at, or facing the ground there. Whether they are foes is for the server to say. */
    static void at(Minecraft mc) {
        Vec3 eye = mc.player.getEyePosition();
        BlockHitResult ground = look(mc);
        Vec3 end = ground.getLocation();
        EntityHitResult who = ProjectileUtil.getEntityHitResult(mc.level, mc.player, eye, end, new AABB(eye, end).inflate(1), e -> e instanceof CreatureEntity && e.isAlive(), 0.6f);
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
        if (e.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES || marks.isEmpty()) return; // see HutStakePreview: survives Sodium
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

    private static final int CARD_W = 52, CARD_H = 36, PICKED = 0xFFFFD65A, INK = 0xFFE0ECEF, QUIET = 0xFFB8CCD2;

    @SubscribeEvent
    public static void hotbar(RenderGuiLayerEvent.Pre e) {
        if (!e.getName().equals(VanillaGuiLayers.HOTBAR)) return;
        if (!held()) {
            if (BattleHud.on()) e.setCanceled(true);
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.options.hideGui) return;
        e.setCanceled(true);
        GuiGraphics g = e.getGuiGraphics();
        cards(g);
        hints(g, Tidepool.font());
        int size = Math.min(110, g.guiHeight() / 3);
        FieldMapView.draw(g, Tidepool.font(), g.guiWidth() - size - 6, g.guiHeight() / 2 - size / 2, size, false);
    }

    /** The sorts of troop there are, in the order of their cards. */
    private static List<Troop.Group> sorts() {
        return groups.stream().map(FieldGroupsPayload.Row::sort).distinct().sorted().toList();
    }

    /** Picks the group whose card is there. False if none is. */
    static boolean pickAt(GuiSize gui, double mouseX, double mouseY) {
        List<Troop.Group> sorts = sorts();
        int x = gui.width / 2 - sorts.size() * CARD_W / 2, y = gui.height - CARD_H - 2, at = (int) Math.floor((mouseX - x) / CARD_W);
        if (mouseY < y || at < 0 || at >= sorts.size()) return false;
        pick(1 << sorts.get(at).ordinal(), false);
        return true;
    }

    record GuiSize(int width, int height) {}

    /** Where the cards begin at the bottom of a screen {@code width} wide, or its right edge while there are none. */
    static int cardsFrom(int width) {
        return held() ? width / 2 - sorts().size() * CARD_W / 2 - 3 : width;
    }

    /** The groups along the bottom, in place of the hotbar. */
    static void cards(GuiGraphics g) {
        Font font = Tidepool.font();
        List<Troop.Group> sorts = sorts();
        int x = g.guiWidth() / 2 - sorts.size() * CARD_W / 2, y = g.guiHeight() - CARD_H - 2;
        Tidepool.hudPanel(g, x - 3, y - 3, sorts.size() * CARD_W + 6, CARD_H + 5);
        for (Troop.Group s : sorts) {
            card(g, font, s, x, y);
            x += CARD_W;
        }
    }

    private static void card(GuiGraphics g, Font font, Troop.Group sort, int x, int y) {
        int count = 0, came = 0, nerve = 0, broken = 0;
        FieldGroupsPayload.Row first = null;
        for (FieldGroupsPayload.Row r : groups) if (r.sort() == sort) {
            count += r.count();
            came += r.came();
            nerve += r.nerve() * r.came();
            if (r.broken() || r.count() == 0) broken += r.came();
            else if (first == null) first = r;
        }
        boolean on = (picked & 1 << sort.ordinal()) != 0;
        g.fill(x + 1, y + 1, x + CARD_W - 1, y + CARD_H - 1, on ? 0xFF2A4A55 : 0xC0101C22);
        if (on) g.renderOutline(x, y, CARD_W, CARD_H, PICKED);
        g.drawString(font, String.valueOf(sort.ordinal() + 1), x + 4, y + 3, on ? PICKED : QUIET, false);
        Tidepool.right(g, font, count + "/" + came, x + CARD_W - 4, y + 3, INK, false);
        g.drawString(font, Tidepool.fit(font, Tidepool.tr("battle.group." + sort.name().toLowerCase(Locale.ROOT)), CARD_W - 8), x + 4, y + 13, INK, false);
        String does = broken == came ? Tidepool.tr("battle.broken") : first.told().map(k -> Tidepool.tr("battle.does." + k.name().toLowerCase(Locale.ROOT))).orElseGet(() -> Tidepool.tr("battle.does.captain"));
        g.drawString(font, Tidepool.fit(font, does, CARD_W - 8), x + 4, y + 22, broken == came ? Tidepool.BAD_LIGHT : QUIET, false);
        double left = Mth.clamp(nerve / 100.0 / Math.max(1, came), 0, 1);
        g.fill(x + 4, y + CARD_H - 4, x + CARD_W - 4, y + CARD_H - 2, Tidepool.TRACK);
        g.fill(x + 4, y + CARD_H - 4, x + 4 + (int) Math.round((CARD_W - 8) * left), y + CARD_H - 2, left > 0.5 ? Tidepool.GOOD : left > 0.25 ? Tidepool.SAND : Tidepool.BAD);
    }

    /** What each key does, down the left side. */
    private static void hints(GuiGraphics g, Font font) {
        FieldGroupsPayload.Row first = chosen().stream().findFirst().orElse(null);
        String[] keys = {"left", "right", "scroll", "q", "e", "r", "f", "c", "g", "wheel", "map"};
        String[] caps = new String[keys.length], says = new String[keys.length];
        int cap = 0, w = 0;
        for (int i = 0; i < keys.length; i++) {
            caps[i] = keys[i].equals("map") ? DeepClient.MAP.getTranslatedKeyMessage().getString() : Tidepool.tr("battle.key." + keys[i]);
            says[i] = keys[i].equals("scroll") && first != null ? Tidepool.tr("battle.say.shape_now", Tidepool.tr("battle.shape." + first.shape().name().toLowerCase(Locale.ROOT)))
                    : keys[i].equals("c") && first != null && chosen().stream().anyMatch(FieldGroupsPayload.Row::holdsShots) ? Tidepool.tr("battle.say.shoot") : Tidepool.tr("battle.say." + keys[i]);
            cap = Math.max(cap, font.width(caps[i]));
            w = Math.max(w, font.width(says[i]));
        }
        int h = keys.length * 11 + 7, x = 4, y = g.guiHeight() / 2 - h / 2;
        Tidepool.hudPanel(g, x, y, cap + w + 18, h);
        for (int i = 0; i < keys.length; i++) {
            g.drawString(font, caps[i], x + 6, y + 5 + i * 11, PICKED, false);
            g.drawString(font, says[i], x + 11 + cap, y + 5 + i * 11, INK, false);
        }
    }
}
