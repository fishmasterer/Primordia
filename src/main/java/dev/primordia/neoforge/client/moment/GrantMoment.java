package dev.primordia.neoforge.client.moment;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.primordia.core.anim.DeathMotion;
import dev.primordia.core.anim.FightPose;
import dev.primordia.core.anim.GrantPoses;
import dev.primordia.core.fx.FxPen;
import dev.primordia.core.fx.GrantFx;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.moment.Ease;
import dev.primordia.core.moment.GrantBeats;
import dev.primordia.core.moment.Opening;
import dev.primordia.core.moment.View;
import dev.primordia.core.tribe.ApexMove;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.client.ApexMoveClient;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.network.GrantPayload;
import dev.primordia.neoforge.remains.RemainsEntity;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * An apex's own move becomes the player's ({@link GrantBeats}, docs/apex-moves.md). The apex that is seen is this client's own body, so it
 * bows or lies wherever the scene wants it; the real one and everybody who has no part in it are left out until it is over.
 */
@EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT)
public final class GrantMoment implements Moment {
    private static final int FIRST_ID = -7_910_000;
    private static final double ALONE = 64;
    private static final ItemStack[] THINGS = {new ItemStack(Items.COD), new ItemStack(Items.APPLE), new ItemStack(Items.SWEET_BERRIES), new ItemStack(Items.SALMON), new ItemStack(Items.MELON_SLICE)};

    private static GrantMoment now;
    /** Whether the spirit is being drawn, which is otherwise left out. */
    private static boolean raising;

    private final ClientLevel level;
    private final ApexMove move;
    private final boolean friend, mine;
    private final GrantBeats.Stage stage;
    private final GrantBeats.Colours light;
    private final List<Integer> cast;
    private final double[][] marks;
    /** Where the one stands whom this client watches: its own player, or else the first of them. */
    private final double[] mark;
    /** Where the apex is until the power lands: x and z on the stage, and its yaw from it. */
    private final double[] lies;
    private final double from;
    private final CreatureEntity apex, spirit;
    private final List<CreatureEntity> foes = new ArrayList<>();
    private SoundInstance piece;
    private double seconds;

    private GrantMoment(ClientLevel level, ApexMove move, GrantPayload m, int me, double from) {
        this.level = level;
        this.move = move;
        this.from = from;
        friend = move.helpful;
        cast = m.cast();
        marks = GrantBeats.marks(cast.size());
        mine = cast.contains(me);
        mark = marks[Math.max(0, cast.indexOf(me))];
        light = GrantBeats.colours(move.body, friend);
        double size = dev.primordia.core.progress.StageGoals.Rank.APEX.scale;
        stage = new GrantBeats.Stage(m.x(), m.y(), m.z(), m.yaw(), GrantBeats.grown(move.body, size));
        apex = body(m.apex(), size, 0);
        lies = friend ? new double[3] : GrantBeats.lies(move.body);
        place(apex, stage.at(lies[0], 0, lies[1]), stage.yaw() + lies[2]);
        spirit = friend ? null : body(m.apex(), size * 1.2, 1);
        double[] b = GrantBeats.beside(move.body, friend);
        if (spirit != null) {
            place(spirit, stage.at(mark[0] + b[0], 0, mark[1] + b[1]), stage.yaw() + b[2]);
            if (spirit.getY() < stage.y()) { // a spirit doesn't go down into a hollow, where it would be missed
                spirit.setPos(spirit.getX(), stage.y(), spirit.getZ());
                spirit.yo = spirit.yOld = stage.y();
            }
        }
        for (int i = 0; i < GrantFx.foes(move.body, friend) && !m.foes().isEmpty(); i++) foes.add(body(m.foes().get(i % m.foes().size()), 1, 2 + i));
        foes();
    }

    /** The server says so. A player who turned staged moments off is told in words. */
    public static void told(GrantPayload m) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || m.move() < 0 || m.move() >= ApexMove.values().length || m.cast().isEmpty()) return;
        ApexMove move = ApexMove.values()[m.move()];
        if (!GrantBeats.known(move.body)) return;
        boolean whole = MomentPlayer.length() == Opening.Length.FULL;
        if (MomentPlayer.length() != Opening.Length.OFF) {
            MomentPlayer.stop(); // a level gained by the same win gives way to this
            double from = whole ? 0 : GrantBeats.SHORT_FROM;
            GrantMoment g = new GrantMoment(mc.level, move, m, mc.player.getId(), from);
            now = g;
            if (MomentPlayer.play(g, from)) {
                g.sounds(mc, whole);
                return;
            }
            g.ended();
        }
        if (m.cast().contains(mc.player.getId())) mc.gui.setOverlayMessage(Component.translatable("primordia.ui.grant.learnt", ApexMoveClient.name(move)), false);
    }

    private void sounds(Minecraft mc, boolean whole) {
        if (!whole) return;
        String name = "grant." + move.body + (friend ? ".friend" : ".beaten");
        SoundEvent s = net.minecraft.core.registries.BuiltInRegistries.SOUND_EVENT.get(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(Primordia.MODID, name));
        if (s == null) return;
        piece = new SimpleSoundInstance(s.getLocation(), SoundSource.PLAYERS, 1, 1, RandomSource.create(), false, 0, SoundInstance.Attenuation.NONE, 0, 0, 0, true);
        mc.getSoundManager().play(piece);
    }

    // ---- the bodies -------------------------------------------------------------------------------------------------------

    private CreatureEntity body(Genome g, double size, int i) {
        CreatureEntity c = Primordia.CREATURE.get().create(level);
        c.setNoAi(true);
        c.setGenome(g);
        if (i < 2) c.setRank(dev.primordia.core.progress.StageGoals.Rank.APEX);
        c.getAttribute(Attributes.SCALE).setBaseValue(size);
        c.setNoGravity(true);
        c.noPhysics = true;
        c.noCulling = true;
        c.setSilent(true);
        c.setInvulnerable(true);
        c.setId(FIRST_ID - i);
        c.setUUID(UUID.randomUUID());
        level.addEntity(c);
        return c;
    }

    private static void turn(net.minecraft.world.entity.LivingEntity e, double yaw) {
        e.setYRot((float) yaw);
        e.yRotO = e.yBodyRot = e.yBodyRotO = e.yHeadRot = e.yHeadRotO = (float) yaw;
    }

    private void place(CreatureEntity c, double[] at, double yaw) {
        c.moveTo(at[0], ground(at), at[2], (float) yaw, 0);
        c.xo = c.xOld = c.getX();
        c.yo = c.yOld = c.getY();
        c.zo = c.zOld = c.getZ();
        turn(c, yaw);
    }

    /** The height of the ground there, if it is near the stage's own. */
    private double ground(double[] at) {
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int up = 2; up >= -2; up--) {
            p.set(Math.floor(at[0]), stage.y() + up, Math.floor(at[2]));
            if (level.getBlockState(p).getCollisionShape(level, p).isEmpty() && !level.getBlockState(p.move(0, -1, 0)).getCollisionShape(level, p).isEmpty()) return stage.y() + up;
        }
        return stage.y();
    }

    private void foes() {
        for (int i = 0; i < foes.size(); i++) {
            double[] f = GrantFx.foe(move.body, i, seconds), at = stage.at(mark[0] + f[0], f[1], mark[1] + f[2]);
            CreatureEntity c = foes.get(i);
            c.setPos(at[0], at[1], at[2]);
            turn(c, stage.yaw() + f[3]);
        }
    }

    @Override
    public void tick(double t) {
        seconds = t;
        apex.setOnGround(true); // or its legs hang as in a fall
        if (spirit != null) spirit.setOnGround(true);
        if (friend) {
            apex.staged(GrantPoses.apex(move.body, t));
            if (t >= GrantBeats.LANDS && t < GrantBeats.LANDS + 0.06) {
                double[] b = GrantBeats.beside(move.body, true);
                place(apex, stage.at(mark[0] + b[0], 0, mark[1] + b[1]), stage.yaw() + b[2]);
            }
        } else {
            // It lies as it fell, and the last of its colour goes with its light.
            int lands = DeathMotion.lands(move.body, true), all = DeathMotion.ticks(move.body, true);
            apex.deathTime = lands + (int) Math.round((all - lands) * Ease.soft(0.6, GrantBeats.LANDS - 0.4, t));
            spirit.staged(GrantPoses.spirit(move.body, t));
            for (int i = 0; i < foes.size(); i++) foes.get(i).staged(GrantPoses.thrown(GrantFx.foe(move.body, i, t)[4]));
        }
        for (int i = 0; i < cast.size() && i < marks.length; i++) {
            Player p = player(i);
            if (p == null) continue;
            double yaw = stage.facing(marks[i], new double[]{0, 0});
            if (t >= GrantBeats.LANDS) yaw = stage.yaw() + GrantBeats.beside(move.body, friend)[3];
            turn(p, yaw);
            p.setXRot(0);
        }
        if (t >= GrantBeats.LANDS && t < GrantBeats.LANDS + 0.06 && from > 0) Minecraft.getInstance().player.playSound(PrimordiaSounds.REWARD_CHIME.get(), 0.8f, 0.8f);
    }

    /** One of those it is given to, while they still stand on their mark: whoever skipped it has gone on. */
    private Player player(int i) {
        if (!(level.getEntity(cast.get(i)) instanceof Player p)) return null;
        double[] at = stage.at(marks[i][0], 0, marks[i][1]);
        return Math.hypot(p.getX() - at[0], p.getZ() - at[2]) < 1.2 ? p : null;
    }

    @SubscribeEvent
    public static void after(ClientTickEvent.Post e) {
        if (now != null) now.foes(); // after the level's own tick, so that they glide from where they were
    }

    /** What a player's body is made to do now, or null. */
    public static FightPose pose(Player p) {
        if (now == null) return null;
        int i = now.cast.indexOf(p.getId());
        return i < 0 || now.player(i) == null ? null : GrantPoses.player(now.move.body, now.friend, now.seconds);
    }

    /** Whether nothing of a player shows: rolled up in a ball, or with no part in this. */
    public static boolean hides(Player p) {
        if (now == null || p.level() != now.level) return false;
        int i = now.cast.indexOf(p.getId());
        return i < 0 ? p.distanceToSqr(now.stage.x(), now.stage.y(), now.stage.z()) < ALONE * ALONE : now.player(i) != null && GrantFx.rolled(now.move.body, now.friend, at(partial()));
    }

    /** Whether something else is left out of the picture. */
    public static boolean leavesOut(Entity e) {
        if (now == null || e.level() != now.level || raising) return false;
        double t = now.seconds;
        if (e == now.apex) return !now.friend && t >= GrantBeats.LANDS;
        if (e == now.spirit) return true;
        if (now.foes.contains(e)) return t < GrantBeats.LANDS;
        return (e instanceof CreatureEntity || e instanceof RemainsEntity) && e.distanceToSqr(now.stage.x(), now.stage.y(), now.stage.z()) < ALONE * ALONE;
    }

    /** Whether this body is only of a scene, with no name over it and no death of its own. */
    public static boolean actor(Entity e) { return now != null && (e == now.apex || e == now.spirit || now.foes.contains(e)); }

    // ---- the view ---------------------------------------------------------------------------------------------------------

    @Override
    public double length() { return GrantBeats.LENGTH; }

    @Override
    public View view(double t, float partial) { return GrantBeats.view(stage, friend, mark, cast.size(), t, from); }

    @Override
    public boolean holds() { return true; }

    @Override
    public boolean alive() { return Minecraft.getInstance().level == level; }

    @Override
    public boolean canSkip(double t) { return t < GrantBeats.CARD; }

    @Override
    public void skip() { MomentPlayer.stop(); }

    @Override
    public boolean hintAtOnce() { return true; }

    @Override
    public void ended() {
        if (now == this) now = null;
        if (piece != null) Minecraft.getInstance().getSoundManager().stop(piece);
        for (Entity e : foes) gone(e);
        gone(apex);
        if (spirit != null) gone(spirit);
        var me = Minecraft.getInstance().player;
        if (me != null && me.level() == level) turn(me, stage.yaw());
    }

    private void gone(Entity e) { level.removeEntity(e.getId(), Entity.RemovalReason.DISCARDED); }

    /** Which second of one plays now, or -1. For films of it. */
    public static double playing() { return now == null ? -1 : now.seconds; }

    private static float partial() { return Minecraft.getInstance().getTimer().getGameTimeDeltaPartialTick(false); }

    private static double at(float partial) { return now.seconds + partial / 20; }

    public static boolean on() { return now != null; }

    // ---- what is drawn ------------------------------------------------------------------------------------------------------

    /** Rock, plates and the rest, drawn with whatever the apexes' own moves are drawn with. */
    public static void props(FxPen pen, Vec3 cam, float partial) {
        if (now != null) GrantFx.draw(pen, now.stage, new double[]{cam.x, cam.y, cam.z}, now.mark, now.move.body, now.friend, at(partial));
    }

    public static int light() { return now == null ? LightTexture.FULL_BRIGHT : LevelRenderer.getLightColor(now.level, BlockPos.containing(now.stage.x(), now.stage.y() + 1, now.stage.z())); }

    @SubscribeEvent
    public static void draw(RenderLevelStageEvent e) {
        if (now == null || now.level != Minecraft.getInstance().level) return;
        float pt = e.getPartialTick().getGameTimeDeltaPartialTick(false);
        if (e.getStage() == RenderLevelStageEvent.Stage.AFTER_ENTITIES) now.things(e.getCamera().getPosition(), pt);
        if (e.getStage() == RenderLevelStageEvent.Stage.AFTER_PARTICLES) now.lights(e, at(pt), pt);
    }

    private void things(Vec3 cam, float pt) {
        if (move != ApexMove.LONG_TONGUE) return;
        Minecraft mc = Minecraft.getInstance();
        var buffers = mc.renderBuffers().bufferSource();
        for (int i = 0; i < GrantFx.THINGS; i++) {
            double[] q = GrantFx.thing(i, at(pt));
            if (q == null) continue;
            double[] p = stage.at(mark[0] + q[0], q[1], mark[1] + q[2]);
            PoseStack s = new PoseStack();
            s.translate(p[0] - cam.x, p[1] - cam.y, p[2] - cam.z);
            s.mulPose(com.mojang.math.Axis.YP.rotationDegrees((float) (-stage.yaw() + 25 * Math.sin(at(pt) * 3 + i))));
            s.mulPose(com.mojang.math.Axis.ZP.rotationDegrees(i * 17 - 34));
            s.scale(1.7f, 1.7f, 1.7f);
            mc.getItemRenderer().renderStatic(THINGS[i], ItemDisplayContext.GROUND, light(), OverlayTexture.NO_OVERLAY, s, buffers, level, i);
        }
        buffers.endBatch();
    }

    private static double hash(int i, int k) {
        double v = Math.sin(i * 91.7 + k * 47.3) * 24634.6345;
        return v - Math.floor(v);
    }

    private Vec3 spot(double x, double y, double z, Vec3 cam) {
        double[] p = stage.at(x, y, z);
        return new Vec3(p[0] - cam.x, p[1] - cam.y, p[2] - cam.z);
    }

    private void lights(RenderLevelStageEvent e, double t, float pt) {
        Vec3 cam = e.getCamera().getPosition();
        var buffers = Minecraft.getInstance().renderBuffers().bufferSource();
        double end = 1 - Ease.soft(8.9, 9.7, t), big = stage.grown();
        GrantLight.night(buffers, GrantLight.mix(0, light.cold(), friend ? 0.1 : 0.16), GrantBeats.dim(move.body, friend, t) * Ease.soft(from, from + 0.6, t));
        if (spirit != null && t >= GrantBeats.LANDS) spirit(buffers, cam, t, pt, end);
        GrantLight.begin(buffers, e.getCamera());
        if (t < GrantBeats.LANDS) {
            Vec3 heart = friend ? spot(0, 1.9, 1.5, cam) : spot(lies[0] + 0.1, 1.1, lies[1] + 0.6, cam);
            double wakes = Ease.soft(0.7, GrantBeats.FLOWS, t), goes = 1 - 0.75 * Ease.soft(GrantBeats.LANDS - 1.2, GrantBeats.LANDS, t);
            GrantLight.glow(heart, (friend ? 2.4 : 1.9) * big * (0.7 + 0.3 * wakes), light.mid(), 0.42 * wakes * goes);
            GrantLight.glow(heart, 0.9 * big, light.hot(), 0.35 * wakes * goes);
            for (int i = 0; i < 46; i++) rises(i, friend ? 0 : lies[0] + 0.1, 0.2, 1.9, t, wakes, cam);
            for (int c = 0; c < cast.size() && c < marks.length; c++) flows(c, heart, t, cam);
        } else blow(t, end, cam);
        GrantLight.end();
    }

    /** Sparks that float up about the apex. */
    private void rises(int i, double x, double y, double wide, double t, double k, Vec3 cam) {
        double life = 1.6 + 1.4 * hash(i, 1), u = (t / life + hash(i, 2)) % 1, an = 6.283 * hash(i, 3), r = wide * Math.sqrt(hash(i, 4));
        Vec3 p = spot(x + Math.cos(an) * r + 0.12 * Math.sin(t * 2 + i), y + u * 3.2, lies[1] + Math.sin(an) * r + 0.6, cam);
        GrantLight.spark(p, (0.05 + 0.07 * hash(i, 5)) * stage.grown(), light.hot(), i % 3 == 0 ? light.cold() : light.mid(), k * Math.sin(Math.PI * u) * 0.9);
    }

    /** Its light goes over to one of them: thin at first, then a river that winds round itself, and it gathers in them. */
    private void flows(int c, Vec3 heart, double t, Vec3 cam) {
        Vec3 into = spot(marks[c][0], 0, marks[c][1], cam).add(0, 0.95, 0);
        double full = Ease.soft(GrantBeats.FLOWS + 0.7, GrantBeats.LANDS - 0.1, t), beat = 1 + 0.08 * Math.sin(t * 11);
        for (int i = 0; i < 190; i++) {
            double takes = 1.05 + 0.35 * hash(i, 6), sets = GrantBeats.FLOWS + Math.pow(hash(i, 7), 0.75) * (GrantBeats.LANDS - GrantBeats.FLOWS - 1.1), u = (t - sets) / takes;
            if (u <= 0 || u >= 1) continue;
            double go = u * u * (3 - 2 * u), an = 6.283 * hash(i, 8) + go * 7, w = 0.75 * (1 - go) * (1 - go) + 0.13;
            Vec3 p = heart.lerp(into, go).add(Math.cos(an) * w, Math.sin(an) * w * 0.8 + (friend ? 0.8 : 1.5) * Math.sin(Math.PI * go), Math.sin(an * 1.3) * w * 0.7);
            GrantLight.spark(p, (0.06 + 0.09 * hash(i, 9)) * (1 + 0.5 * Math.sin(Math.PI * u)), light.hot(), i % 4 == 0 ? light.cold() : light.mid(), 0.42 * Math.min(1, 6 * Math.min(u, 1 - u)));
        }
        GrantLight.glow(into, (0.8 + 1.7 * full) * beat, light.mid(), 0.62 * full);
        GrantLight.glow(into, (0.35 + 0.7 * full) * beat, light.hot(), 0.6 * full);
        Vec3 feet = into.add(0, -0.88, 0);
        GrantLight.ring(feet, 1.5 * full + 0.4 * Math.sin(t * 2.2), 1.2, 0.5, light.mid(), 0.5 * full);
        double last = Ease.in(GrantBeats.LANDS - 0.7, GrantBeats.LANDS, t);
        GrantLight.pillar(feet, 0.9 * last, 7, light.mid(), 0.55 * last);
    }

    /** The power lands: rings run out over the ground, light stands up from them, and sparks fly. */
    private void blow(double t, double end, Vec3 cam) {
        double s = t - GrantBeats.LANDS;
        for (int c = 0; c < cast.size() && c < marks.length; c++) {
            Vec3 feet = spot(marks[c][0], 0, marks[c][1], cam).add(0, 0.07, 0);
            if (move == ApexMove.ANCHOR && marks[c] == mark) feet = spot(mark[0] + GrantFx.DROPS[0], 0, mark[1] + GrantFx.DROPS[2], cam).add(0, 0.07, 0);
            for (int i = 0; i < 4; i++) {
                double u = (s - i * 0.32) / 1.7;
                if (u > 0 && u < 1) GrantLight.ring(feet, 0.4 + 11 * Ease.out(0, 1, u), 0.5 + 1.4 * u, 0.9 * (1 - u), i % 2 == 0 ? light.mid() : light.cold(), 0.85 * (1 - u) * (1 - u * u));
            }
            GrantLight.ring(feet, 2.5 + 0.1 * Math.sin(t * 3), 0.8, 0.45, light.mid(), 0.5 * Ease.soft(0.3, 0.9, s) * end);
            GrantLight.pillar(feet, 1.5, 9, light.mid(), 0.5 * (1 - Ease.out(0, 0.9, s)));
            GrantLight.glow(feet.add(0, 0.9, 0), 3.4, light.mid(), 0.6 * (1 - Ease.out(0, 0.8, s)) + 0.1 * end);
            for (int i = 0; i < 110; i++) {
                double life = 0.8 + 1.6 * hash(i, 1), u = s / life, an = 6.283 * hash(i, 2), out = (1.2 + 4.2 * hash(i, 3)) * Ease.out(0, 1, u);
                if (u < 1) GrantLight.spark(feet.add(Math.cos(an) * out, 0.3 + (2.4 + 2.6 * hash(i, 4)) * u - 2.1 * u * u * hash(i, 5), Math.sin(an) * out), 0.06 + 0.09 * hash(i, 6), light.hot(), light.mid(), (1 - u) * 0.95);
            }
        }
        double x = mark[0], z = mark[1];
        for (int i = 0; i < 60; i++) { // some hang in the air to the end
            double life = 2 + 1.5 * hash(i, 11), u = (t / life + hash(i, 12)) % 1;
            Vec3 p = spot(x + 11 * hash(i, 13) - 4.5, 0.2 + u * 3.6, z - 6 + 9 * hash(i, 14), cam);
            GrantLight.spark(p, 0.05 + 0.07 * hash(i, 15), light.hot(), light.mid(), Math.sin(Math.PI * u) * Ease.soft(0.3, 1.2, s) * end * 0.8);
        }
        if (move == ApexMove.SLATES) for (int i = -5; i < 9; i++) GrantLight.glow(spot(x + i, 2.6 + Math.sin(i * 0.8) * 1.5, z - 4.9, cam), 1.1, light.mid(), 0.3 * end * Ease.soft(0, 0.5, s));
        switch (move) { // what the props themselves give off
            case FELL -> GrantLight.glow(spot(x - 0.8, 0.5, z - 1.1, cam), 0.9, light.hot(), 0.5 * end * Ease.soft(1.9, 2.4, s));
            case PRIDE_CALL -> {
                GrantLight.glow(spot(x - 0.1, 1.45, z - 2.1, cam), 4.2, light.mid(), 0.5 * end * Ease.soft(0, 0.4, s));
                GrantLight.glow(spot(x - 0.1, 1.45, z - 2.1, cam), 2.1, light.hot(), 0.4 * end * Ease.soft(0, 0.4, s));
            }
            case GRASS_FIRE -> { for (int i = 0; i < 7; i++) GrantLight.glow(spot(x + 1.5 + 0.8 * i, 0.5, z + 0.5 - 0.1 * i, cam), 1.7, light.mid(), 0.34 * end * Ease.soft(0.1 + 0.08 * i, 0.4 + 0.08 * i, s) * (1 - 0.6 * Ease.soft(1, 3, s))); }
            case CLAMP -> GrantLight.glow(spot(x - 0.15, 2.6, z + 0.35, cam), 1.4, light.hot(), 0.5 * end * Ease.soft(0.6, 0.9, s));
            case STING -> GrantLight.glow(spot(x + 2.35, 0.8, z + 1.05, cam), 2, 0x9CF04A, 0.6 * end * Ease.soft(0.15, 0.25, s) * (1 - 0.7 * Ease.soft(0.6, 2, s)));
            case VINE -> { for (int i = 0; i < 8; i++) GrantLight.glow(spot(x - 2.35, 0.9 + 0.8 * i, z - 1.4, cam), 0.6, 0xFFB0D8, 0.4 * end * Ease.soft(0.7 + 0.12 * (7 - i), 1 + 0.12 * (7 - i), s)); }
            case SNUFF -> GrantLight.glow(spot(x, 0.8, z, cam), 1.5, light.cold(), 0.35 * end * Ease.soft(0.8, 1.6, s));
            case BUBBLE -> GrantLight.glow(spot(x, 1.6, z, cam), 2.9, light.mid(), 0.3 * end * Ease.soft(0, 0.5, s));
            case GRASP -> GrantLight.glow(spot(x - 2.7, 1.3, z - 1.5, cam), 2.6, light.mid(), 0.42 * end * Ease.soft(0, 0.5, s));
            case BONE_HANDS -> { for (int i = 0; i < 3; i++) GrantLight.glow(spot(x + (i == 0 ? 2.2 : i == 1 ? 4.7 : -2.5), 1.1, z + 0.3, cam), 1.8, light.mid(), 0.42 * end * Ease.soft(0.1 + 0.15 * i, 0.4 + 0.15 * i, s)); }
            default -> {}
        }
        if (move == ApexMove.RAM) GrantLight.glow(spot(x, 1.4, z - 6, cam), 3, light.hot(), 0.4 * end);
        if (move == ApexMove.LONG_TONGUE) for (int i = 0; i < GrantFx.THINGS; i++) {
            double[] q = GrantFx.thing(i, t);
            if (q != null) GrantLight.glow(spot(x + q[0], q[1] + 0.2, z + q[2], cam), 0.7, light.mid(), 0.3);
        }
    }

    private void spirit(net.minecraft.client.renderer.MultiBufferSource.BufferSource buffers, Vec3 cam, double t, float pt, double end) {
        double s = t - GrantBeats.LANDS, k = Ease.soft(0, 0.5, s) * end, up = -1.6 * (1 - Ease.out(0, 0.7, s)) + 0.25 + 0.06 * Math.sin(t * 2);
        if (k < 0.02) return;
        GrantLight.Spirit body = new GrantLight.Spirit(light.hot(), light.cold(), k, spirit.getY() - cam.y);
        PoseStack p = new PoseStack();
        p.translate(spirit.getX() - cam.x, spirit.getY() + up - cam.y, spirit.getZ() - cam.z);
        raising = true;
        try {
            Minecraft.getInstance().getEntityRenderDispatcher().getRenderer(spirit).render(spirit, spirit.getYRot(), pt, p, body, LightTexture.FULL_BRIGHT);
        } finally {
            raising = false;
        }
        body.draw(buffers);
    }

    // ---- the card -----------------------------------------------------------------------------------------------------------

    @Override
    public void overlay(GuiGraphics g, double t) {
        double k = Ease.soft(GrantBeats.CARD, GrantBeats.CARD + 0.35, t) * (1 - Ease.soft(GrantBeats.LENGTH - 0.45, GrantBeats.LENGTH - 0.1, t));
        if (!mine || k < 0.03) return;
        var font = Minecraft.getInstance().font;
        int w = g.guiWidth(), h = g.guiHeight(), bar = (int) Math.round(h * 0.105);
        Component name = Tidepool.title(ApexMoveClient.name(move));
        String kick = Tidepool.tr(friend ? "grant.befriended" : "grant.defeated"), line = ApexMoveClient.does(move), foot = ApexMoveClient.when();
        int wide = Math.min(w - 48, Math.max(font.width(name), Math.max(font.width(line), font.width(foot))) + 62), x = (w - wide) / 2, high = 48;
        int y = h - bar - high - 6 + (int) Math.round(8 * (1 - Ease.out(GrantBeats.CARD, GrantBeats.CARD + 0.35, t)));
        MomentCard.back(g, x, y, wide, high, k, light.card());
        int alpha = Math.max(5, (int) (255 * k)) << 24;
        g.setColor(1, 1, 1, (float) k);
        com.mojang.blaze3d.systems.RenderSystem.enableBlend();
        Tidepool.glyphLarge(g, ApexMoveClient.glyph(move), x, y + 8);
        g.setColor(1, 1, 1, 1);
        int tx = x + 42, room = wide - 44;
        g.drawString(font, kick, tx, y + 5, alpha | light.card());
        g.drawString(font, name, tx, y + 15, alpha | 0xFFE9C4);
        g.drawString(font, Tidepool.fit(font, line, room), tx, y + 27, alpha | 0xF1EBDD);
        g.drawString(font, Tidepool.fit(font, foot, room), tx, y + 37, alpha | 0xC9B79A);
    }
}
