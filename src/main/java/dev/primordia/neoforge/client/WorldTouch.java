package dev.primordia.neoforge.client;

import dev.primordia.core.nest.FriendCall;
import dev.primordia.core.phone.PhoneWire.Phase;
import dev.primordia.core.phone.TouchWords;
import dev.primordia.neoforge.Primordia;
import net.minecraft.Util;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ProjectileWeaponItem;
import net.minecraft.world.item.TridentItem;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderGuiLayerEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import javax.annotation.Nullable;

/**
 * A finger on the world itself, as in Bedrock's touch controls (docs/phone.md): a tap hits a creature and uses or places on anything else under it, and a finger
 * held still does what there is to do with a creature, eats or draws what is in the hand, or breaks the block there. The game acts on what the player looks at,
 * so for as long as it takes the player is taken to look where the finger is; the view itself doesn't turn.
 */
@EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT)
public final class WorldTouch {
    private WorldTouch() {}

    /** How long a finger rests before it holds, in milliseconds. */
    private static final long HOLD = 250;
    /** How much longer it rests in Creative before the first block goes, as one touch breaks a block there. */
    private static final long CREATIVE = 500;

    /** How far away a thing is still pointed at, in blocks: as far as a whistle shows a crew where to go. */
    private static final double FAR = 64;

    /** From the picture back into the world, seen from the camera. */
    static final Matrix4f back = new Matrix4f();
    private static Vec3 eye = Vec3.ZERO;
    private static boolean known;

    private static boolean down, picking, tapping;
    /** Whether the phone did the waiting itself; it is then also told how a block's breaking goes. */
    private static boolean waited, tells;
    private static float x, y;
    private static long since;
    /** Whether this finger has done what it came for, and rests on for nothing. */
    private static boolean done;
    /** The key that is held for the finger, or null. */
    @Nullable private static KeyMapping held;
    /** The block the held finger breaks and what it was, and what the phone was told of it last. */
    @Nullable private static BlockPos digs;
    @Nullable private static BlockState was;
    private static double told;

    @SubscribeEvent
    static void lens(RenderLevelStageEvent e) {
        if (e.getStage() != RenderLevelStageEvent.Stage.AFTER_SKY || !PhoneBridge.connected()) return;
        back.set(e.getProjectionMatrix()).mul(e.getModelViewMatrix()).invert();
        eye = e.getCamera().getPosition();
        known = true;
    }

    static void finger(Phase phase, float px, float py, boolean rested) {
        x = px;
        y = py;
        int tile = TidePoolHud.touched, answer = FriendPopUp.touched;
        switch (phase) {
            case DOWN -> {
                stop();
                // A Spawnling's two parts to choose from lie over the world.
                TidePoolHud.touched = TidePoolHud.tileAt(px, py);
                FriendPopUp.touched = FriendCall.at(FriendPopUp.places(), px, py); // and so do a new friend's two buttons
                if (TidePoolHud.touched >= 0 || FriendPopUp.touched >= 0) return;
                down = true;
                waited = rested;
                tells |= rested;
                since = Util.getMillis();
            }
            case MOVE -> {
                if (tile >= 0 && TidePoolHud.tileAt(px, py) != tile) TidePoolHud.touched = -1; // slid off it: nothing is chosen
                if (answer >= 0 && FriendCall.at(FriendPopUp.places(), px, py) != answer) FriendPopUp.touched = FriendCall.NONE;
            }
            case UP -> {
                boolean tap = down && held == null && !done && !waited && Util.getMillis() - since < HOLD + 100; // one that rested and did nothing yet is no tap
                stop();
                if (tile >= 0) {
                    if (TidePoolHud.tileAt(px, py) == tile) TidePoolHud.take(tile);
                } else if (answer >= 0) {
                    if (FriendCall.at(FriendPopUp.places(), px, py) == answer) FriendPopUp.press(Minecraft.getInstance(), answer);
                } else if (tap) tap();
            }
            case CANCEL -> stop();
        }
    }

    /** Lets go of whatever the finger held. */
    static void stop() {
        down = false;
        done = false;
        TidePoolHud.touched = -1;
        FriendPopUp.touched = FriendCall.NONE;
        if (held != null) held.setDown(false);
        held = null;
        digs = null;
        tell(0);
    }

    @SubscribeEvent
    static void tick(ClientTickEvent.Pre e) {
        Minecraft mc = Minecraft.getInstance();
        if (!down) return;
        if (mc.player == null || mc.screen != null) {
            stop();
            return;
        }
        if (held == mc.options.keyUse && !mc.player.isUsingItem()) { // eaten up: the next bite, or enough
            held.setDown(false);
            held = null;
            if (!uses(mc.player)) done = true;
        }
        long rests = Util.getMillis() - since - (waited ? 0 : HOLD);
        if (done || held != null || rests < 0 || !known) return;
        HitResult on = under(mc);
        Entity who = on instanceof EntityHitResult h ? h.getEntity() : null;
        boolean alive = alive(who);
        if (alive && interact(mc, (EntityHitResult) on)) {
            done = true;
            return;
        }
        // An item to point with, wherever it points, and on open air anything else that does something.
        boolean points = points(mc.player), open = on == null || on.getType() == HitResult.Type.MISS;
        if ((points || open && !uses(mc.player)) && sends(mc) || points) {
            done = true;
            return;
        }
        if (uses(mc.player)) {
            use(mc);
            return;
        }
        if (alive && (!(who instanceof Enemy) || friend(who, mc.player))) { // a hold is for being kind: only a monster is hit by it
            done = true;
            return;
        }
        if (rests < CREATIVE && mc.player.isCreative() && on instanceof BlockHitResult && on.getType() == HitResult.Type.BLOCK) {
            tell(rests / (double) CREATIVE);
            return;
        }
        held = mc.options.keyAttack;
        held.setDown(true);
        mc.gameRenderer.pick(1);
        aim(mc);
        // The first blow is a click of its own, as with a mouse: a block's breaking goes on from it.
        mc.startAttack();
    }

    /** Somebody, and no stand for armour. */
    private static boolean alive(@Nullable Entity who) { return who instanceof LivingEntity && !(who instanceof ArmorStand); }

    /** Does what there is to do with somebody: feed, trade, ride, greet, stroke. False if this game knows of nothing. */
    private static boolean interact(Minecraft mc, EntityHitResult on) {
        boolean[] any = {false};
        acting(mc.player, () -> {
            for (InteractionHand h : InteractionHand.values()) {
                var r = mc.gameMode.interactAt(mc.player, on.getEntity(), on, h);
                if (!r.consumesAction()) r = mc.gameMode.interact(mc.player, on.getEntity(), h);
                if (!r.consumesAction()) continue;
                if (r.shouldSwing()) mc.player.swing(h);
                any[0] = true;
                return;
            }
        });
        return any[0];
    }

    /** Whether what is in the hand is there to point at things, near and far, and not to hit them. */
    private static boolean points(LocalPlayer p) {
        var i = p.getMainHandItem().getItem();
        return i instanceof dev.primordia.neoforge.progress.BoneWhistleItem || i instanceof dev.primordia.neoforge.voyage.PlanetLife.SurveyLensItem;
    }

    /** Uses what is in the main hand towards the finger, once, and no block there. False if it does nothing. */
    private static boolean sends(Minecraft mc) {
        if (mc.player.getMainHandItem().isEmpty() || mc.player.isHandsBusy()) return false;
        boolean[] any = {false};
        acting(mc.player, () -> {
            var r = mc.gameMode.useItem(mc.player, InteractionHand.MAIN_HAND);
            any[0] = r.consumesAction();
            if (r.shouldSwing()) mc.player.swing(InteractionHand.MAIN_HAND);
        });
        return any[0];
    }

    /** Eats or draws what is in the hand, whatever lies under the finger: the game's own use would open a door there first. */
    private static void use(Minecraft mc) {
        InteractionHand hand = mc.player.getMainHandItem().isEmpty() ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
        acting(mc.player, () -> mc.gameMode.useItem(mc.player, hand));
        if (!mc.player.isUsingItem()) {
            done = true;
            return;
        }
        held = mc.options.keyUse;
        held.setDown(true);
    }

    /** What lies under the finger. */
    @Nullable
    private static HitResult under(Minecraft mc) {
        HitResult before = mc.hitResult;
        Entity who = mc.crosshairPickEntity;
        HitResult[] found = {null};
        turned(mc.player, towards(mc.player), () -> {
            picking = true;
            mc.gameRenderer.pick(1);
            picking = false;
            found[0] = mc.hitResult;
        });
        mc.hitResult = before;
        mc.crosshairPickEntity = who;
        return found[0];
    }

    /** Notes the block that a held finger works on now. */
    private static void aim(Minecraft mc) {
        digs = held == mc.options.keyAttack && mc.hitResult instanceof BlockHitResult h && h.getType() == HitResult.Type.BLOCK ? h.getBlockPos().immutable() : null;
        was = digs == null ? null : mc.level.getBlockState(digs);
    }

    /** After the tick's own digging: how far it is, or that the block is gone. */
    @SubscribeEvent
    static void dug(ClientTickEvent.Post e) {
        Minecraft mc = Minecraft.getInstance();
        if (held == null || mc.level == null || mc.gameMode == null) return;
        boolean gone = digs != null && !mc.level.getBlockState(digs).is(was.getBlock());
        tell(gone ? 1 : mc.gameMode.isDestroying() ? Math.min(0.99, mc.gameMode.destroyProgress) : 0);
        aim(mc);
    }

    private static void tell(double share) {
        share = Math.round(share * 100) / 100.0;
        if (!tells || share == told) return;
        told = share;
        PhoneBridge.dig(share);
    }

    /** A new phone: what the last one could do is forgotten. */
    static void greet() {
        stop();
        tells = false;
        told = 0;
    }

    /** With the taps of Bedrock what counts is under the finger, so the cross in the middle goes, but not where something is still aimed by it. */
    @SubscribeEvent
    static void crosshair(RenderGuiLayerEvent.Pre e) {
        if (e.getName().equals(VanillaGuiLayers.CROSSHAIR) && PhoneBridge.connected() && Touch.scheme == TouchWords.Scheme.TAP && !aims(Minecraft.getInstance())) e.setCanceled(true);
    }

    /** A power from one of the phone's buttons goes where the player looks: the cross shows while its key is down and this long after, in milliseconds. */
    private static final long CROSS = 1000;
    private static long crossUntil;

    @SubscribeEvent
    static void powers(ClientTickEvent.Post e) {
        if (!PhoneBridge.connected()) return;
        boolean any = PlayerFormClient.HEAVY.isDown() || PlayerFormClient.STYLE_ABILITY.isDown() || held == null && Minecraft.getInstance().options.keyAttack.isDown();
        for (KeyMapping k : PlayerFormClient.ABILITY) any |= k.isDown();
        if (any) crossUntil = Util.getMillis() + CROSS;
    }

    private static boolean aims(Minecraft mc) {
        if (mc.player == null || Util.getMillis() < crossUntil || !PhoneBridge.afoot() || ShotClient.on() || HandsClient.on() || BattleHud.on()) return true;
        for (InteractionHand h : InteractionHand.values()) {
            var i = mc.player.getItemInHand(h).getItem();
            // Let go, a bow or a trident shoots where the player looks; and a building's ghost stands where the cross is.
            if (i instanceof ProjectileWeaponItem || i instanceof TridentItem || i instanceof dev.primordia.neoforge.tribe.HutStakeItem
                    || i instanceof dev.primordia.neoforge.work.BuildingPlansItem || i instanceof dev.primordia.neoforge.civ.TownBlueprintItem) return true;
        }
        return false;
    }

    /** Whether what is in the hand is something that is held to use it, and can be used now: food for the hungry, a bow with an arrow, a shield. */
    private static boolean uses(LocalPlayer p) {
        ItemStack i = p.getMainHandItem().isEmpty() ? p.getOffhandItem() : p.getMainHandItem();
        if (i.isEmpty() || i.getUseDuration(p) <= 0) return false;
        var food = i.getFoodProperties(p);
        if (food != null) return p.canEat(food.canAlwaysEat());
        return !(i.getItem() instanceof ProjectileWeaponItem) || CrossbowItem.isCharged(i) || !p.getProjectile(i).isEmpty();
    }

    private static void tap() {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        if (p == null || mc.gameMode == null || !known) return;
        tapping = true;
        float[] way = towards(p);
        tapping = false;
        acting(p, way, () -> {
            picking = true;
            mc.gameRenderer.pick(1);
            picking = false;
            EntityHitResult foe = PlantBlows.behind(mc.hitResult);
            if (foe != null) mc.hitResult = foe;
            if (mc.hitResult instanceof BlockHitResult h) mc.hitResult = through(p, p.getEyePosition(1), p.getViewVector(1), p.blockInteractionRange(), h);
            if (mc.hitResult instanceof EntityHitResult h && mine(h.getEntity(), p) && !points(p)) {
                HitResult past = past(p);
                if (past != null) mc.hitResult = past;
            }
            Entity who = mc.hitResult instanceof EntityHitResult h ? h.getEntity() : null;
            if (!alive(who)) mc.startUseItem();
            else if (points(p)) interact(mc, (EntityHitResult) mc.hitResult);
            else if (!friend(who, p)) mc.startAttack();
        });
        mc.gameRenderer.pick(1);
    }

    /** One of the player's own pack. */
    private static boolean mine(Entity who, LocalPlayer me) { return who instanceof dev.primordia.neoforge.entity.CreatureEntity c && c.isOwnedBy(me); }

    /** A tap does nothing to one of your own pack, so it is meant for somebody, a chest or a door behind it. Null if nothing such is there. */
    @Nullable
    private static HitResult past(LocalPlayer p) {
        Vec3 from = p.getEyePosition(1), way = p.getViewVector(1);
        HitResult block = p.pick(p.blockInteractionRange(), 1, false);
        double reach = p.entityInteractionRange(), to = block.getType() == HitResult.Type.MISS ? reach : Math.min(reach, block.getLocation().distanceTo(from));
        var other = ProjectileUtil.getEntityHitResult(p, from, from.add(way.scale(to)), p.getBoundingBox().expandTowards(way.scale(to)).inflate(1),
                e -> e.isPickable() && !e.isSpectator() && !mine(e, p) && e.getRootVehicle() != p.getRootVehicle(), to * to);
        if (other != null) return other;
        if (!(block instanceof BlockHitResult b)) return null;
        b = through(p, from, way, p.blockInteractionRange(), b);
        return b.getType() == HitResult.Type.BLOCK && answers(p, b.getBlockPos()) ? b : null;
    }

    /** Whether a finger never hurts them: your own, your team's, anybody's pet, and the kin of a tribe or town. */
    static boolean friend(Entity who, LocalPlayer me) {
        return who.isAlliedTo(me) || who instanceof Player && ClientState.teammates.mates().stream().anyMatch(m -> m.entityId() == who.getId()) || who instanceof net.minecraft.world.entity.OwnableEntity o && o.getOwnerUUID() != null
                || who instanceof dev.primordia.neoforge.entity.CreatureEntity c && (c.belonging() == dev.primordia.core.tribe.Belonging.KIN || BattleHud.ours(c));
    }

    /** The end of the game's own look at what is ahead: while a finger holds, it looks again, along the finger. */
    public static void picked(float partial) {
        Minecraft mc = Minecraft.getInstance();
        if (picking || held == null || mc.player == null || !known) return;
        turned(mc.player, towards(mc.player), () -> {
            picking = true;
            mc.gameRenderer.pick(partial);
            picking = false;
        });
    }

    /** What a tap on grass or a flower is for: a Nest, a chest or a door that stands behind it, or else the plant itself. */
    private static BlockHitResult through(LocalPlayer p, Vec3 from, Vec3 way, double reach, BlockHitResult first) {
        if (first.getType() != HitResult.Type.BLOCK || p.isShiftKeyDown()) return first;
        BlockState plant = p.level().getBlockState(first.getBlockPos());
        if (!(plant.canBeReplaced() || plant.is(BlockTags.FLOWERS)) || !plant.getCollisionShape(p.level(), first.getBlockPos()).isEmpty()) return first;
        BlockHitResult behind = p.level().clip(new ClipContext(from, from.add(way.scale(reach)), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
        if (behind.getType() != HitResult.Type.BLOCK) return first;
        return answers(p, behind.getBlockPos()) ? behind : first;
    }

    /** Whether a block is there to be tapped: a Nest, a chest, a door, a bed. */
    private static boolean answers(LocalPlayer p, net.minecraft.core.BlockPos at) {
        BlockState there = p.level().getBlockState(at);
        return there.hasBlockEntity() || there.getMenuProvider(p.level(), at) != null || there.is(BlockTags.DOORS) || there.is(BlockTags.TRAPDOORS)
                || there.is(BlockTags.FENCE_GATES) || there.is(BlockTags.BEDS);
    }

    /** The turn and tilt with which the player's own eyes look at what is under the finger. From behind the player the camera sees past them, so what it sees comes first. */
    private static float[] towards(LocalPlayer p) {
        Vector3f far = back.transformProject(new Vector3f(x * 2 - 1, 1 - y * 2, 0.9f));
        Vec3 way = new Vec3(far.x, far.y, far.z).normalize(), from = p.getEyePosition(1);
        Vec3 to = way;
        if (eye.distanceToSqr(from) >= 0.25) {
            BlockHitResult first = p.level().clip(new ClipContext(eye, eye.add(way.scale(FAR)), ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, p));
            BlockHitResult block = tapping ? through(p, eye, way, p.blockInteractionRange() + eye.distanceTo(from), first) : first;
            Vec3 seen = block.getLocation();
            var who = under(p, seen, false);
            if (tapping && who != null && mine(who.getEntity(), p) && !points(p)) {
                var other = under(p, seen, true);
                if (other != null || block.getType() == HitResult.Type.BLOCK && answers(p, block.getBlockPos())) who = other;
            }
            to = (who != null ? who.getLocation() : seen).add(way.scale(0.01)).subtract(from).normalize();
        }
        return new float[] {(float) (Mth.atan2(to.z, to.x) * Mth.RAD_TO_DEG) - 90, (float) (-Math.asin(Mth.clamp(to.y, -1, 1)) * Mth.RAD_TO_DEG)};
    }

    /** Whom the camera sees before {@code seen}, the player's own pack too or not. */
    @Nullable
    private static EntityHitResult under(LocalPlayer p, Vec3 seen, boolean pastMine) {
        return ProjectileUtil.getEntityHitResult(p, eye, seen, new AABB(eye, seen).inflate(1),
                e -> e.isPickable() && !e.isSpectator() && e.getRootVehicle() != p.getRootVehicle() && !(pastMine && mine(e, p)), eye.distanceToSqr(seen));
    }

    /** Does something towards the finger that the server hears of. It is told of the turn too, as it looks along the player's eyes itself, and of the turn back. */
    private static void acting(LocalPlayer p, Runnable what) { acting(p, towards(p), what); }

    private static void acting(LocalPlayer p, float[] way, Runnable what) {
        turned(p, way, () -> {
            looks(p);
            what.run();
        });
        looks(p);
    }

    private static void looks(LocalPlayer p) {
        p.connection.send(new net.minecraft.network.protocol.game.ServerboundMovePlayerPacket.Rot(p.getYRot(), p.getXRot(), p.onGround()));
    }

    /** Does something as if the player looked that way, and turns them back. */
    private static void turned(LocalPlayer p, float[] way, Runnable what) {
        float yaw = p.getYRot(), pitch = p.getXRot(), yaw0 = p.yRotO, pitch0 = p.xRotO, head = p.yHeadRot, head0 = p.yHeadRotO;
        p.setYRot(way[0]);
        p.setXRot(way[1]);
        p.yRotO = p.yHeadRot = p.yHeadRotO = way[0];
        p.xRotO = way[1];
        try {
            what.run();
        } finally {
            p.setYRot(yaw);
            p.setXRot(pitch);
            p.yRotO = yaw0;
            p.xRotO = pitch0;
            p.yHeadRot = head;
            p.yHeadRotO = head0;
        }
    }
}
