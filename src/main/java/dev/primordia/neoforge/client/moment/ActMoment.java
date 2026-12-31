package dev.primordia.neoforge.client.moment;

import dev.primordia.core.anim.ActPoses;
import dev.primordia.core.anim.FightPose;
import dev.primordia.core.civ.act.GrandAct;
import dev.primordia.core.civ.rival.RoadParties;
import dev.primordia.core.civ.vehicle.VehicleLooks;
import dev.primordia.core.clock.WorldCalendar;
import dev.primordia.core.fx.ActFx;
import dev.primordia.core.fx.FxPen;
import dev.primordia.core.fx.LightPen;
import dev.primordia.core.moment.ActBeats;
import dev.primordia.core.moment.Ease;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.PrimordiaClientConfig;
import dev.primordia.neoforge.PrimordiaConfig;
import dev.primordia.neoforge.civ.vehicle.VehicleEntity;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.network.ActPayload;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Shows the grand acts ({@link ActBeats}, docs/grand-acts.md) where the server says there are any ({@link ActPayload}): the call, the strike and
 * the sign. It is all this client's own and only looked at, and everyone keeps the controls.
 */
@EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT)
public final class ActMoment {
    private ActMoment() {}

    private static final int WAGON_ID = -7_960_000, WAGONS = 5;
    /** Ticks a wagon stands in the street afterwards, at most. */
    private static final int STANDS = 1200;
    /** How near a stone lands that is felt, in blocks, and how far the view is knocked, in degrees. */
    private static final double FELT = 24, KNOCK = 0.3;

    private static final List<Shown> shown = new ArrayList<>();
    private static final List<Wagon> wagons = new ArrayList<>();
    private static ClientLevel world;
    private static double knock;
    private static int nextWagon;
    private static boolean hushed;

    /** A vehicle whose hull is hard: from when, until when, when anyone last told of it, and the plate that turned a blow. */
    private static final class Hull {
        double from, until, hitAt = -99;
        long told;
        int hit = -1;
    }

    private static final Map<Integer, Hull> hulls = new HashMap<>();
    /** Whoever holds themselves otherwise for a moment, and is let go again. */
    private static final Set<CreatureEntity> staged = new HashSet<>();

    private static final class Shown {
        final ActPayload m;
        final GrandAct act;
        final double from;
        final Map<Long, Double> tops = new HashMap<>();
        /** Where the player stood as it began. What happens at one gate is shown at the one nearest to there, and stays at it. */
        final Vec3 me = Minecraft.getInstance().player.position();
        double[][] spots;
        /** How far each dove has flown off, and what is here of the city's own guards. */
        final double[] flown = new double[ActFx.ON_ROOFS + ActFx.ON_SQUARE];
        final boolean[] scared = new boolean[flown.length];
        final List<CreatureEntity> guards = new ArrayList<>();
        VehicleEntity cart;
        long told;
        double before;
        boolean settled;

        Shown(ActPayload m, GrandAct act, double from, long now) {
            this.m = m;
            this.act = act;
            this.from = from;
            told = now;
            before = now / 20.0 - from;
            spots(m);
        }

        void spots(ActPayload m) { spots = m.spots().stream().map(s -> java.util.Arrays.stream(s).asDoubleStream().toArray()).toArray(double[][]::new);
            if (act != GrandAct.STONEFALL) ActFx.nearest(spots, me.x - m.x(), me.z - m.z());
        }

        double at(float partial) { return (world.getGameTime() + partial) / 20.0 - from; }

        double untold(float partial) { return (world.getGameTime() + partial - told) / 20.0; }

        double stays(float partial) {
            double k = ActBeats.stays(act, at(partial), untold(partial));
            // Of two on one city the older gives way a little.
            for (Shown o : shown) if (o != this && o.from > from && o.city() && city() && o.m.x() == m.x() && o.m.z() == m.z()) k = Math.min(k, 0.5);
            return k;
        }

        boolean city() { return m.what() != ActPayload.CALL; }

        ActFx.Place place(Vec3 less) {
            return new ActFx.Place(m.x() - less.x, m.y() - less.y, m.z() - less.z, m.far(), Mth.floor(m.x() * 31 + m.z()), spots, CityMoment.few(), Minecraft.getInstance().options.hideLightningFlash().get(), m.plain(), new ActFx.Tops() {
                @Override
                public double top(double dx, double dz) { return Shown.this.top(dx, dz); }

                @Override
                public double flies(int dove) { return flown[dove]; }
            });
        }

        /** How high what one looks down on is there. It is looked up once, so that a stone lands where it set out for though the house falls. */
        double top(double dx, double dz) {
            int x = Mth.floor(m.x() + dx), z = Mth.floor(m.z() + dz);
            return tops.computeIfAbsent(BlockPos.asLong(x, 0, z), k -> world.hasChunk(x >> 4, z >> 4) ? world.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z) - m.y() : Double.NaN);
        }
    }

    // ---- what the server says ---------------------------------------------------------------------------------------------------

    public static void told(ActPayload m) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || m.act() < 0 || m.act() >= GrandAct.values().length) return;
        here(mc);
        GrandAct act = GrandAct.values()[m.act()];
        long now = world.getGameTime();
        if (m.what() == ActPayload.HULL || m.what() == ActPayload.TURNED) {
            hull(m, now);
            return;
        }
        if (m.what() == ActPayload.CALL) {
            shown.removeIf(s -> !s.city() && s.m.who() == m.who());
            shown.add(new Shown(m, act, now / 20.0, now));
            return;
        }
        if (m.what() == ActPayload.SIGN) for (Shown s : shown) if (s.city() && s.act == act && s.m.x() == m.x() && s.m.z() == m.z()) {
            s.told = now;
            if (s.at(0) > ActBeats.STRIKE) s.spots(m);
            return;
        }
        if (m.what() == ActPayload.STRIKE) shown.removeIf(s -> s.city() && s.act == act && s.m.x() == m.x() && s.m.z() == m.z());
        shown.add(new Shown(m, act, m.what() == ActPayload.STRIKE ? now / 20.0 + m.delay() : now / 20.0 - ActBeats.LATER, now));
    }

    private static void hull(ActPayload m, long now) {
        Hull h = hulls.get(m.who());
        if (m.what() == ActPayload.TURNED) {
            if (h == null) return;
            h.hit = ActFx.plate(m.x(), m.z());
            h.hitAt = now / 20.0;
            return;
        }
        if (h == null || m.delay() >= 0) {
            hulls.put(m.who(), h = new Hull());
            h.from = now / 20.0 + (m.delay() >= 0 ? m.delay() : -ActBeats.LATER);
        }
        h.told = now;
        h.until = now / 20.0 + m.far();
    }

    private static void here(Minecraft mc) {
        if (mc.level == world) return;
        shown.clear();
        hulls.clear();
        staged.clear();
        wagons.clear();
        knock = 0;
        world = mc.level;
    }

    // ---- every tick ---------------------------------------------------------------------------------------------------------------

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post e) {
        Minecraft mc = Minecraft.getInstance();
        here(mc);
        if (world == null || mc.player == null || mc.isPaused()) return;
        knock *= 0.8;
        hulls(mc);
        wagons.removeIf(ActMoment::rolls);
        for (Shown s : List.copyOf(shown)) {
            double t = s.at(0);
            if (s.city()) strikes(mc, s, t);
            else calls(s, t);
            s.before = t;
        }
        shown.removeIf(s -> {
            boolean over = s.city() ? ActBeats.over(s.act, s.at(0), s.untold(0)) : s.at(0) > ActBeats.CALL;
            if (over) sendHome(s);
            return over;
        });
        poses(mc);
        hush(mc);
    }

    private static boolean comes(Shown s, double t, double second) { return s.before < second && t >= second; }

    private static void calls(Shown s, double t) {
        if (comes(s, t, ActBeats.REARS)) {
            BlockPos on = BlockPos.containing(s.m.x(), s.m.y() - 0.2, s.m.z());
            var ground = world.getBlockState(on);
            if (ground.getRenderShape() != RenderShape.INVISIBLE) for (int i = 0; i < 14; i++) {
                double a = i * 0.449;
                world.addParticle(new BlockParticleOption(ParticleTypes.BLOCK, ground), s.m.x() + Math.cos(a) * 0.8, s.m.y() + 0.1, s.m.z() + Math.sin(a) * 0.8, Math.cos(a) * 0.15, 0.1, Math.sin(a) * 0.15);
            }
        }
        if (comes(s, t, ActBeats.SOUNDS)) sound(switch (ActBeats.light(s.act)) {
            case INFLUENCE -> PrimordiaSounds.CITY_CALL_INFLUENCE.get();
            case TRADE -> PrimordiaSounds.CITY_CALL_TRADE.get();
            default -> PrimordiaSounds.WAR_HORN.get();
        }, s.m.x(), s.m.y() + 2, s.m.z(), 2.5f, 1);
    }

    private static void strikes(Minecraft mc, Shown s, double t) {
        ActPayload m = s.m;
        if (!s.settled && t > ActBeats.STRIKE) { // from now on the ground is as it is
            s.settled = true;
            s.tops.clear();
        }
        switch (s.act) {
            case STONEFALL -> {
                ActFx.Place p = s.place(Vec3.ZERO);
                for (int i = 0; i < ActBeats.STONES; i++) if (comes(s, t, ActBeats.lands(i))) {
                    double[] at = p.spot(i);
                    double x = m.x() + at[0], y = m.y() + p.top(at[0], at[1]), z = m.z() + at[1];
                    sound(SoundEvents.GENERIC_EXPLODE.value(), x, y, z, 5, 0.55f + 0.05f * (i % 6));
                    for (int j = 0; j < 5; j++) world.addAlwaysVisibleParticle(ParticleTypes.CAMPFIRE_COSY_SMOKE, true, x + 2 * (Math.random() - 0.5), y + 0.5, z + 2 * (Math.random() - 0.5), 0, 0.04, 0);
                    double far = mc.player.position().distanceTo(new Vec3(x, mc.player.getY(), z));
                    knock = Math.max(knock, 1 - far / FELT);
                }
                // Thin smoke over each building that fell, until the guards are back.
                if (t > 3 && s.untold(0) < ActBeats.GONE) for (int i = 0; i < s.spots.length; i++) if ((world.getGameTime() + i * 5L) % (CityMoment.few() ? 24 : 12) == 0) {
                    double[] at = s.spots[i];
                    world.addAlwaysVisibleParticle(ParticleTypes.CAMPFIRE_SIGNAL_SMOKE, true, m.x() + at[0] + 3 * (Math.random() - 0.5), m.y() + 1.5 + Math.clamp(s.top(at[0], at[1]), 0, 12), m.z() + at[1] + 3 * (Math.random() - 0.5), 0, 0.07, 0);
                }
            }
            case DARK_SKY -> {
                if (comes(s, t, 0.3)) sound(SoundEvents.LIGHTNING_BOLT_THUNDER, m.x(), m.y() + 20, m.z(), 8, 0.5f);
                double[] f = ActBeats.flashes(t);
                if (t < ActBeats.STRIKE && f != null && ActBeats.flashes(s.before) == null) sound(SoundEvents.LIGHTNING_BOLT_THUNDER, m.x(), m.y() + 20, m.z(), 8, 0.7f + 0.1f * (float) f[0]);
            }
            case GOLDEN_WEEK -> {
                if (comes(s, t, 0.4)) sound(PrimordiaSounds.CHEER.get(), m.x(), m.y() + 4, m.z(), 6, 1);
                if (comes(s, t, ActBeats.WAGONS) && s.spots.length > 0 && s.spots[0].length > 3) for (int i = 0; i < (CityMoment.few() ? 3 : WAGONS); i++) wagons.add(new Wagon(m, s.spots[0], i));
            }
            case BROKEN_GATES -> {
                boolean shakes = t > 0 && t < ActBeats.BURST, dusty = t > ActBeats.STRIKE && s.untold(0) < ActBeats.GONE && world.getGameTime() % 8 == 0;
                if (shakes || dusty) for (double[] g : s.spots) if (g.length > 3) for (int i = 0; i < (shakes ? 3 : 1); i++) {
                    double side = 5 * (Math.random() - 0.5);
                    world.addParticle(new BlockParticleOption(ParticleTypes.FALLING_DUST, Blocks.GRAVEL.defaultBlockState()), true, m.x() + g[0] + g[3] * side, m.y() + 4 + 2 * Math.random(), m.z() + g[1] + g[2] * side, 0, 0, 0);
                }
                if (comes(s, t, ActBeats.BURST) && s.spots.length > 0) {
                    double x = m.x() + s.spots[0][0], z = m.z() + s.spots[0][1];
                    sound(PrimordiaSounds.SIEGE_GATE.get(), x, m.y() + 2, z, 6, 0.6f);
                    sound(PrimordiaSounds.WAR_HORN.get(), m.x(), m.y() + 4, m.z(), 6, 0.8f);
                    knock = Math.max(knock, 1 - mc.player.position().distanceTo(new Vec3(x, mc.player.getY(), z)) / FELT);
                }
            }
            case GOOD_WORD -> { if (comes(s, t, 0.3)) sound(PrimordiaSounds.TOWN_BELL.get(), m.x(), m.y() + 4, m.z(), 4, 1.2f); }
            case DEAD_CALM -> { if (comes(s, t, 0.2)) sound(SoundEvents.BEACON_DEACTIVATE, m.x(), m.y() + 4, m.z(), 6, 0.6f); }
            case FAT_PURSE -> {
                for (int i = 0; i < 4; i++) if (comes(s, t, ActBeats.DROPS + i * ActBeats.NEXT) && s.spots.length > 0) {
                    sound(SoundEvents.CHAIN_PLACE, m.x() + s.spots[0][0], m.y() + 1, m.z() + s.spots[0][1], 3, 1.3f);
                    sound(SoundEvents.AMETHYST_BLOCK_CHIME, m.x() + s.spots[0][0], m.y() + 1, m.z() + s.spots[0][1], 3, 1 + 0.15f * i);
                }
                guards(s, t);
            }
            case QUIET_DAY -> {
                if (comes(s, t, 0)) sound(PrimordiaSounds.TOWN_BELL.get(), m.x(), m.y() + 4, m.z(), 4, 0.8f);
                ActFx.Place p = s.place(Vec3.ZERO);
                for (int i = 0; i < s.flown.length; i++) {
                    double[] at = ActFx.dove(p, i);
                    if (t > ActBeats.DOVES + 4 && mc.player.isSprinting() && mc.player.distanceToSqr(m.x() + at[0], m.y() + p.top(at[0], at[1]), m.z() + at[1]) < 20 && !s.scared[i]) {
                        s.scared[i] = true;
                        sound(SoundEvents.PHANTOM_FLAP, m.x() + at[0], m.y() + 1, m.z() + at[1], 0.6f, 1.8f);
                    }
                    if (s.scared[i]) s.flown[i] = Math.min(1, s.flown[i] + 0.02);
                }
            }
            default -> { }
        }
    }

    // ---- who is there ---------------------------------------------------------------------------------------------------------------

    private static final int GUARD_ID = -7_961_000;

    /** Three of a city's guards come out to a Fat Purse, sit down round it and count, with their war cart beside them. They are only looked at. */
    private static void guards(Shown s, double t) {
        if (t < ActBeats.GUARDS || s.m.people().isEmpty() || s.spots.length == 0 || s.spots[0].length < 4) return;
        double[] g = s.spots[0];
        double x = s.m.x() + g[0] + g[2] * ActFx.AT, z = s.m.z() + g[1] + g[3] * ActFx.AT;
        if (s.guards.isEmpty()) {
            if (!world.hasChunkAt(BlockPos.containing(x, s.m.y(), z)) || Double.isNaN(ground(x, s.m.y() + 1, z))) return;
            for (int i = 0; i < 3; i++) {
                double a = Math.atan2(-g[3], -g[2]) + (i - 1) * 1.5, gx = x + Math.cos(a) * 3.4, gz = z + Math.sin(a) * 3.4, y = ground(gx, s.m.y() + 1, gz);
                if (Double.isNaN(y)) continue;
                CreatureEntity c = Primordia.CREATURE.get().create(world);
                c.setNoAi(true);
                c.setGenome(s.m.people().get(0));
                CityMoment.still(c, GUARD_ID - nextWagon++ % 500);
                c.moveTo(gx, y, gz);
                CityMoment.turn(c, Math.toDegrees(Math.atan2(gx - x, z - gz)));
                world.addEntity(c);
                s.guards.add(c);
            }
            double cx = x + g[2] * 1 + g[3] * 6.5, cz = z + g[3] * 1 + g[2] * 6.5, y = ground(cx, s.m.y() + 1, cz);
            var design = RoadParties.design(RoadParties.Kind.RAID, s.m.rgb() < 0 ? 0x8A8078 : s.m.rgb());
            design = design.withLooks(design.looks().with(VehicleLooks.Anchor.LEFT, VehicleLooks.Trim.NONE).with(VehicleLooks.Anchor.RIGHT, VehicleLooks.Trim.NONE));
            if (!Double.isNaN(y)) s.cart = CityMoment.vehicle(world, design, new Vec3(cx, y, cz), Math.toDegrees(Math.atan2(-g[2], g[3])), GUARD_ID - nextWagon++ % 500);
        }
        boolean night = WorldCalendar.isNight(world.getDayTime());
        for (int i = 0; i < s.guards.size(); i++) {
            s.guards.get(i).setOnGround(true);
            s.guards.get(i).staged(ActPoses.counts(i, t - ActBeats.GUARDS, night));
        }
    }

    private static void sendHome(Shown s) {
        for (Entity e : s.guards) world.removeEntity(e.getId(), Entity.RemovalReason.DISCARDED);
        if (s.cart != null) world.removeEntity(s.cart.getId(), Entity.RemovalReason.DISCARDED);
    }

    /** The people in the streets lie down on a Quiet Day, and look up at a Good Word. Nobody who is fighting does. */
    private static void poses(Minecraft mc) {
        Set<CreatureEntity> now = new HashSet<>();
        int most = CityMoment.few() ? 20 : 60;
        for (Shown s : shown) {
            double t = s.at(0);
            if (!s.city() || s.act != GrandAct.QUIET_DAY && s.act != GrandAct.GOOD_WORD || t < 0 || t > 8) continue;
            for (Entity e : world.entitiesForRendering()) {
                if (now.size() >= most || !(e instanceof CreatureEntity c) || !c.isAlive() || c.isDowned() || c.isAggressive() || c.isPassenger() || CityMoment.actor(c) || GrantMoment.actor(c)) continue;
                double far = Math.hypot(c.getX() - s.m.x(), c.getZ() - s.m.z());
                if (far > Math.min(s.m.far(), 40) || Math.abs(c.getY() - s.m.y()) > 8) continue;
                now.add(c);
                c.staged(s.act == GrandAct.QUIET_DAY ? ActPoses.rests(t, t - ActBeats.WALKS - far / ActBeats.PACE) : ActPoses.hears(c.getId() & 63, t));
            }
        }
        for (CreatureEntity c : staged) if (!now.contains(c)) c.staged(null);
        staged.clear();
        staged.addAll(now);
    }

    /** Everything goes quiet for a moment for whoever is there. */
    private static void hush(Minecraft mc) {
        double loud = 1;
        for (Shown s : shown) if (s.city() && Math.hypot(mc.player.getX() - s.m.x(), mc.player.getZ() - s.m.z()) < s.m.far() + 16) loud = Math.min(loud, ActBeats.loud(s.act, s.at(0)));
        if (loud > 0.995 && !hushed) return;
        hushed = loud <= 0.995;
        mc.getSoundManager().updateSourceVolume(SoundSource.MASTER, mc.options.getSoundSourceVolume(SoundSource.MASTER) * (float) loud);
    }

    private static void hulls(Minecraft mc) {
        double now = world.getGameTime() / 20.0;
        hulls.entrySet().removeIf(e -> {
            Hull h = e.getValue();
            Entity v = world.getEntity(e.getKey());
            double t = now - h.from;
            if (v != null && t >= ActBeats.CLOSED && t < ActBeats.CLOSED + 0.05) sound(SoundEvents.ANVIL_LAND, v.getX(), v.getY(), v.getZ(), 1, 0.7f + 0.05f * (e.getKey() % 5));
            return v == null || now > h.until + 1 || now - h.told / 20.0 > ActBeats.GONE + 1 && t > ActBeats.LATER;
        });
    }

    private static void sound(SoundEvent what, double x, double y, double z, float volume, float pitch) { world.playLocalSound(x, y, z, what, SoundSource.BLOCKS, volume, pitch, false); }

    // ---- the wagons of a Golden Week -----------------------------------------------------------------------------------------------

    /** One of a line that rolls in at a gate, and is gone once nobody looks at it. */
    private static final class Wagon {
        final double[] gate;
        final double x, z, y;
        final int i, rgb;
        VehicleEntity v;
        double height;
        int age;

        Wagon(ActPayload m, double[] gate, int i) {
            this.gate = gate;
            this.i = i;
            x = m.x();
            y = height = m.y();
            z = m.z();
            rgb = m.rgb() < 0 ? 0xE9C46A : m.rgb();
        }
    }

    /** Rolls one on. True once it is gone. */
    private static boolean rolls(Wagon w) {
        Player me = Minecraft.getInstance().player;
        if (w.v != null) {
            Vec3 to = w.v.position().subtract(me.getEyePosition());
            if (w.age > STANDS || w.age > (ActBeats.IN - ActBeats.WAGONS) * 20 && (to.length() > 64 || to.normalize().dot(me.getLookAngle()) < 0.2)) {
                world.removeEntity(w.v.getId(), Entity.RemovalReason.DISCARDED);
                return true;
            }
        }
        double u = Ease.line(0, (ActBeats.IN - ActBeats.WAGONS) * 20, w.age++), out = 9 + w.i * 6 - 27 * u * (1.3 - 0.3 * u);
        double x = w.x + w.gate[0] + w.gate[2] * out, z = w.z + w.gate[1] + w.gate[3] * out;
        double ground = ground(x, w.height, z);
        if (Double.isNaN(ground)) { // a wall, a drop or a pond: it waits there
            if (w.v == null) return true;
            return false;
        }
        w.height = ground;
        float yaw = (float) Math.toDegrees(Math.atan2(w.gate[2], -w.gate[3]));
        if (w.v == null) w.v = CityMoment.vehicle(world, RoadParties.design(RoadParties.Kind.TRADE, w.rgb), new Vec3(x, ground, z), yaw, WAGON_ID - nextWagon++ % 64);
        else w.v.setPos(x, ground, z);
        return false;
    }

    /** What a wagon stands on there, near the height it was at, or NaN. */
    private static double ground(double x, double near, double z) {
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        int bx = Mth.floor(x), bz = Mth.floor(z), from = Mth.floor(near + 0.01);
        for (int up = 2; up >= -3; up--) {
            if (!world.getBlockState(p.set(bx, from + up, bz)).getCollisionShape(world, p).isEmpty() || !world.getBlockState(p.set(bx, from + up + 1, bz)).getCollisionShape(world, p).isEmpty()) continue;
            var shape = world.getBlockState(p.set(bx, from + up - 1, bz)).getCollisionShape(world, p);
            if (!shape.isEmpty()) return from + up - 1 + Math.min(1, shape.max(Direction.Axis.Y));
        }
        return Double.NaN;
    }

    // ---- what is drawn --------------------------------------------------------------------------------------------------------------

    /** How a player who calls holds their body, or null. Walking off ends it. */
    public static FightPose pose(Player p) {
        for (Shown s : shown) if (!s.city() && s.m.who() == p.getId() && p.distanceToSqr(s.m.x(), s.m.y(), s.m.z()) < 0.3) return ActPoses.call(s.at(0));
        return null;
    }

    /** Whether any act is shown, for whoever draws the solid things of all effects. */
    public static boolean on() { return !shown.isEmpty() || !hulls.isEmpty(); }

    /** The seconds since an act struck here, or -1. For pictures of it. */
    public static double playing(GrandAct act) {
        for (Shown s : shown) if (s.city() && s.act == act) return s.at(0);
        return -1;
    }

    /** Lays out the solid things. {@code light} takes how lit they are. */
    public static void props(FxPen pen, java.util.function.IntConsumer light, Vec3 cam, float partial) {
        for (Shown s : shown) if (s.city() && s.m.what() >= 0) {
            light.accept(LevelRenderer.getLightColor(world, BlockPos.containing(s.m.x(), s.m.y() + 6, s.m.z())));
            ActFx.solids(pen, s.act, s.place(cam), s.at(partial), s.stays(partial));
        }
    }

    @SubscribeEvent
    public static void draw(RenderLevelStageEvent e) {
        Minecraft mc = Minecraft.getInstance();
        if (!on() || mc.level != world || e.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) return;
        float pt = e.getPartialTick().getGameTimeDeltaPartialTick(false);
        Vec3 cam = e.getCamera().getPosition();
        var buffers = mc.renderBuffers().bufferSource();
        for (Shown s : shown) if (s.city()) {
            double wide = ActFx.cloudWide(s.m.far()), out = Math.hypot(cam.x - s.m.x(), cam.z - s.m.z());
            double near = 1 - Ease.soft(wide, wide + 40, out);
            if (cam.y < s.m.y() + ActFx.CLOUD) GrantLight.night(buffers, s.act == GrandAct.STONEFALL ? 0x5A1408 : s.act == GrandAct.DEAD_CALM ? 0x8A9298 : 0x0A0614, near * ActBeats.air(s.act, s.at(pt), s.stays(pt)));
        }
        GrantLight.begin(buffers, e.getCamera());
        for (Shown s : shown) {
            double t = s.at(pt);
            if (s.city()) ActFx.lights(LIGHT, s.act, s.place(cam), t, s.stays(pt));
            else ActFx.call(LIGHT, ActBeats.light(s.act), s.m.x() - cam.x, s.m.y() - cam.y, s.m.z() - cam.z, t);
        }
        hulls.forEach((id, h) -> {
            Entity v = world.getEntity(id);
            if (v == null) return;
            double now = (world.getGameTime() + pt) / 20.0;
            Vec3 at = v.getPosition(pt).add(0, v.getBbHeight() * 0.5, 0).subtract(cam);
            ActFx.hull(LIGHT, at.x, at.y, at.z, v.getViewYRot(pt), Math.max(2.2, v.getBbWidth() * 0.8), now - h.from, h.until - now, h.hit, now - h.hitAt, at.length() < 32);
        });
        GrantLight.end();
    }

    @SubscribeEvent
    public static void knocked(ViewportEvent.ComputeCameraAngles e) {
        if (knock < 0.02 || !PrimordiaConfig.get(PrimordiaClientConfig.SCREEN_SHAKE)) return;
        double hard = knock * KNOCK * Minecraft.getInstance().options.damageTiltStrength().get(), t = (world.getGameTime() + e.getPartialTick()) * 2.1;
        e.setPitch(e.getPitch() + (float) (hard * Math.sin(t)));
        e.setRoll(e.getRoll() + (float) (hard * Math.cos(t * 0.8)));
    }

    private static final LightPen LIGHT = new LightPen() {
        @Override
        public void glow(double x, double y, double z, double r, int rgb, double k) { GrantLight.glow(new Vec3(x, y, z), r, rgb, k); }

        @Override
        public void spark(double x, double y, double z, double size, int hot, int rgb, double k) { GrantLight.spark(new Vec3(x, y, z), size, hot, rgb, k); }

        @Override
        public void ring(double x, double y, double z, double r, double wide, double high, int rgb, double k) { GrantLight.ring(new Vec3(x, y, z), r, wide, high, rgb, k); }

        @Override
        public void beam(double ax, double ay, double az, double bx, double by, double bz, double wide, int rgb, double k, double far) { GrantLight.beam(new Vec3(ax, ay, az), new Vec3(bx, by, bz), wide, rgb, k, k * far); }

        @Override
        public void pixel(double x, double y, double z, double right, double up, double size, int rgb, double k) { GrantLight.pixel(new Vec3(x, y, z), right, up, size, rgb, k); }
    };
}
