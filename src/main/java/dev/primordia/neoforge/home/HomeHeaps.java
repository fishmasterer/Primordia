package dev.primordia.neoforge.home;

import dev.primordia.core.genome.Genome;
import dev.primordia.core.home.HomeFindShapes;
import dev.primordia.core.home.HomeFinds;
import dev.primordia.core.home.HomeFinds.Kind;
import dev.primordia.core.progress.CreatureGoals;
import dev.primordia.core.progress.StageGoals;
import dev.primordia.core.social.Reputation;
import dev.primordia.core.wild.HerdNestRules;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.faction.Relations;
import dev.primordia.neoforge.progress.LoopGoals;
import dev.primordia.neoforge.progress.Progression;
import dev.primordia.neoforge.progress.WildSpawns;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * The giant's bone heap: a giant of the biome's own species sleeps by a mound of bones, put in the world when a player
 * comes within 64 blocks and taken out with none within 96, never saved. Every 20 to 30 seconds it stirs and looks
 * about for 3; moving near it then wakes it, and so does walking upright, running, landing or a blow. Three bones
 * taken while it sleeps pay 120 DNA; felling it pays its own 150 and a sample. A player gets one of the two.
 */
final class HomeHeaps {
    private HomeHeaps() {}

    /** Where each player stood and how far they had fallen at the last look, to tell moving and landing. */
    private static final ServerScoped<Map<UUID, double[]>> last = ServerScoped.perPlayer(HashMap::new); // memory-only: half a second old

    static String species(Genome g) {
        return g.id().toString();
    }

    static Genome body(ServerLevel level, HomeFindsWorld.Placed f) {
        return WildSpawns.designForSlot(level, f.centre(), f.seed() ^ 0x6769616E74L, HerdNestRules.speciesIndex(f.x(), f.z(), WildSpawns.SPECIES_PER_BIOME), false);
    }

    /** A player within 64 blocks of a heap: a giant sleeps there, if one is due. */
    static void near(ServerPlayer p, ServerLevel level, HomeFindsWorld.Placed f, double d) {
        if (d > HomeFinds.GIANT_IN || HomeFindWork.live().containsKey(f.key())) return;
        long fell = HomeFindWork.data(p.server).get().find(f.key()).fell();
        if (!HomeFinds.sleeps(fell, WorldClock.day(p.server))) return;
        sleepHere(level, f);
    }

    @Nullable
    static HomeFindWork.Encounter sleepHere(ServerLevel level, HomeFindsWorld.Placed f) {
        int[] at = HomeFindShapes.giant(f.turn());
        BlockPos bed = HomeFindWork.ground(level, f.x() + at[0], f.z() + at[1]);
        if (!level.isLoaded(bed)) return null;
        HomeFindWork.Encounter e = new HomeFindWork.Encounter(f.key(), Kind.BONE_HEAP, level, f.centre());
        HomeFindWork.remember(e);
        CreatureEntity g = Primordia.CREATURE.get().create(level);
        if (g == null) {
            HomeFindWork.ended(e);
            return null;
        }
        g.setGenome(body(level, f));
        int[] head = HomeFindShapes.head(f.turn());
        float yaw = (float) Math.toDegrees(Math.atan2(-(head[0] - at[0]), head[1] - at[1]));
        g.moveTo(bed.getX() + 0.5, bed.getY(), bed.getZ() + 0.5, yaw, 0);
        g.finalizeSpawn(level, level.getCurrentDifficultyAt(bed), MobSpawnType.EVENT, null);
        g.setRank(StageGoals.Rank.GIANT);
        g.setNoAi(true);
        e.own(g);
        e.bed = bed;
        e.nextStir = HomeFinds.nextStir(level.getGameTime(), level.random.nextLong());
        level.addFreshEntity(g);
        return e;
    }

    @Nullable
    static CreatureEntity giant(HomeFindWork.Encounter e) {
        return e.guards.isEmpty() ? null : e.guards.getFirst();
    }

    static boolean allied(ServerPlayer p, String species) {
        return LoopGoals.bond(p, species) != CreatureGoals.Bond.NONE || Relations.band(p, species) == Reputation.Band.ALLIED;
    }

    static void tick(HomeFindWork.Encounter e) {
        ServerLevel level = e.level;
        CreatureEntity g = giant(e);
        if (g == null || !g.isAlive() || g.isRemoved()) {
            HomeFindWork.ended(e);
            return;
        }
        if (level.getNearestPlayer(g, HomeFinds.GIANT_OUT) == null) {
            HomeFindWork.ended(e);
            return;
        }
        long now = level.getGameTime();
        Vec3 head = g.position().add(g.getLookAngle().scale(g.getBbWidth() * 0.6));
        if (!e.awake) {
            if (now >= e.nextStir) {
                e.stirredAt = now;
                e.nextStir = HomeFinds.nextStir(now + HomeFinds.LOOK, level.random.nextLong());
                level.playSound(null, g.blockPosition(), PrimordiaSounds.GIANT_STEP.get(), SoundSource.HOSTILE, 1.0f, 0.4f);
            }
            boolean looking = HomeFinds.looking(e.stirredAt, now);
            String species = g.genome().map(HomeHeaps::species).orElse("");
            for (ServerPlayer p : level.players()) {
                if (p.isSpectator() || p.isCreative()) continue;
                double d = p.position().distanceTo(head);
                double[] was = last.get().put(p.getUUID(), new double[]{p.getX(), p.getZ(), p.fallDistance});
                if (d > HomeFinds.LET_GO) continue;
                boolean moving = was != null && Math.hypot(p.getX() - was[0], p.getZ() - was[1]) > 0.2;
                boolean landed = was != null && was[2] > 2 && p.onGround();
                var s = new HomeFinds.Stealth(moving, p.isShiftKeyDown(), p.isSprinting(), landed, false, HomeFindWork.stealthy(p), allied(p, species));
                if (HomeFinds.wakes(s, looking, d)) {
                    wake(e, g, p);
                    return;
                }
            }
            return;
        }
        // Awake: it fights as any giant, lets go 48 blocks from the heap, and sleeps again after two minutes of calm.
        BlockPos c = e.centre;
        if (g.getTarget() != null && g.getTarget().distanceToSqr(c.getX(), c.getY(), c.getZ()) > HomeFinds.LET_GO * HomeFinds.LET_GO) g.setTarget(null);
        if (g.getTarget() == null) {
            if (e.calmSince < 0) e.calmSince = now;
            if (e.bed != null && g.distanceToSqr(Vec3.atBottomCenterOf(e.bed)) > 4) g.getNavigation().moveTo(e.bed.getX() + 0.5, e.bed.getY(), e.bed.getZ() + 0.5, 0.8);
            if (now - e.calmSince >= HomeFinds.SLEEPS_AGAIN) sleep(e, g);
        } else e.calmSince = -1;
    }

    static void wake(HomeFindWork.Encounter e, CreatureEntity g, @Nullable ServerPlayer by) {
        if (e.awake) {
            if (by != null && !by.isCreative()) g.setTarget(by);
            return;
        }
        e.awake = true;
        e.calmSince = -1;
        g.setNoAi(false);
        if (by != null && !by.isCreative()) g.setTarget(by);
        e.level.playSound(null, g.blockPosition(), PrimordiaSounds.GIANT_STEP.get(), SoundSource.HOSTILE, 3.0f, 0.3f);
        for (ServerPlayer p : e.level.players())
            if (p.distanceToSqr(g) <= HomeFinds.GIANT_IN * HomeFinds.GIANT_IN) Notify.bar(p, Notify.Tone.DANGER, "home_finds.heap.wakes", g.getName().getString());
    }

    static void sleep(HomeFindWork.Encounter e, CreatureEntity g) {
        e.awake = false;
        g.setTarget(null);
        g.getNavigation().stop();
        if (e.bed != null) g.moveTo(e.bed.getX() + 0.5, e.bed.getY(), e.bed.getZ() + 0.5, g.getYRot(), 0);
        g.setNoAi(true);
        e.nextStir = HomeFinds.nextStir(e.level.getGameTime(), e.level.random.nextLong());
    }

    /** A blow wakes it, unless the one who struck is Allied with its species. */
    static void struck(HomeFindWork.Encounter e, ServerPlayer p) {
        CreatureEntity g = giant(e);
        if (g != null) wake(e, g, p);
    }

    /** Felled: another sleeps there ten dawns later. Its 150 DNA and sample are the giant's own ({@link HomeFindWork#giantPays}). */
    static void felled(HomeFindWork.Encounter e, CreatureEntity g, @Nullable ServerPlayer by) {
        long today = WorldClock.day(e.level.getServer());
        HomeFindWork.data(e.level.getServer()).update(b -> b.with(e.key, b.find(e.key).felled(today)));
        e.guards.remove(g);
        HomeFindWork.ended(e);
    }

    /** Taking a bone from the heap: only while the giant sleeps. Three pay the clean take, once. */
    static void take(ServerPlayer p, HomeFindsWorld.At a) {
        String key = a.find().key();
        HomeFindWork.Encounter e = HomeFindWork.live().get(key);
        if (e != null && e.awake) {
            Notify.bar(p, Notify.Tone.DANGER, "home_finds.heap.awake");
            return;
        }
        int bits = HomeFindWork.bits(p, key), bit = HomeFinds.spotBit(a.work().spot());
        if (HomeFinds.has(bits, bit)) {
            Notify.bar(p, Notify.Tone.NOTE, "home_finds.heap.had");
            return;
        }
        HomeFindWork.mark(p, key, bit);
        HomeFindWork.givePart(p, p.serverLevel(), a.pos(), key, false);
        int taken = HomeFinds.spots(bits | bit);
        if (taken >= HomeFinds.BONE_AT.length) {
            // The clean take pays only with a giant asleep by the heap, not in the days after one is felled.
            boolean asleep = e != null || HomeFinds.sleeps(HomeFindWork.data(p.server).get().find(key).fell(), WorldClock.day(p.server));
            int pay = asleep ? HomeFinds.heapPay(bits, false) : 0;
            if (pay > 0) {
                HomeFindWork.mark(p, key, HomeFinds.SETTLED_BIT);
                Progression.giveDna(p, pay, "took a heap's bones while its giant slept");
                Notify.bar(p, Notify.Tone.NEWS, "home_finds.heap.clean");
            }
        } else Notify.bar(p, Notify.Tone.HINT, "home_finds.heap.some", taken, HomeFinds.BONE_AT.length);
        p.serverLevel().playSound(null, a.pos(), net.minecraft.sounds.SoundEvents.BONE_BLOCK_HIT, SoundSource.BLOCKS, 0.6f, 0.8f);
    }

    /** Felling it pays once a player, and settles the heap for them: called as the giant's own pay is decided. */
    static boolean pays(ServerPlayer p, String key) {
        boolean pays = HomeFinds.heapPay(HomeFindWork.bits(p, key), true) > 0;
        HomeFindWork.mark(p, key, HomeFinds.SETTLED_BIT);
        return pays;
    }
}
