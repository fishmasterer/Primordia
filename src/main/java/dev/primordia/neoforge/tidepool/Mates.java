package dev.primordia.neoforge.tidepool;

import dev.primordia.neoforge.util.Notify;

import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.Paint;
import dev.primordia.core.tidepool.TidePoolRules;
import dev.primordia.neoforge.form.Forms;
import dev.primordia.neoforge.data.Evolution;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Finding a mate, as in the cell stage of the original game. A Spawnling with enough DNA calls (its call key, V);
 * a mate that looks like it appears a short swim away, glowing, and waits. Swimming up to it, or to a teammate's
 * Spawnling, opens the Swim Editor, and the next save hatches the new body from an egg. Nothing can go wrong:
 * the mate can't be hurt or chased, and a lost mate (logging out, a restart) is simply called again.
 * B reopens the editor only while a met mate is unused (0.16.1).
 */
public final class Mates {
    private Mates() {}

    /** Player → their waiting mate's entity id. Not saved: a mate lost to a restart is called again. */
    private static final dev.primordia.neoforge.util.ServerScoped<Map<UUID, UUID>> waiting = dev.primordia.neoforge.util.ServerScoped.perPlayer(() -> new HashMap<>()); // memory-only: a mate lost to a restart is called again
    /** Players who have met a mate and may save one new body. */
    private static final dev.primordia.neoforge.util.ServerScoped<Set<UUID>> met = dev.primordia.neoforge.util.ServerScoped.perPlayer(() -> new HashSet<>()); // memory-only: a cache; the met flag itself is saved in the player's data

    public static boolean waiting(ServerPlayer p) { return waiting.get().containsKey(p.getUUID()); }
    public static boolean met(ServerPlayer p) {
        // A met mate survives logging out or a restart, so a found mate is never lost (kept in the player's own NBT).
        if (!met.get().contains(p.getUUID()) && p.getPersistentData().getBoolean(MET_TAG)) met.get().add(p.getUUID());
        return met.get().contains(p.getUUID());
    }

    /** Player NBT flag: a mate was met and not yet used. */
    static final String MET_TAG = "primordia_mate_met";

    private static void setMet(ServerPlayer p, boolean v) {
        if (v) { met.get().add(p.getUUID()); p.getPersistentData().putBoolean(MET_TAG, true); }
        else { met.get().remove(p.getUUID()); p.getPersistentData().remove(MET_TAG); }
    }

    /** For game tests: makes this the player's waiting mate, as a call would. */
    public static void waitFor(ServerPlayer p, MicroSwimmer mate) {
        waiting.get().put(p.getUUID(), mate.getUUID());
    }

    /** For game tests and ops: lets this player save a new body without finding a mate. */
    public static void markMet(ServerPlayer p) { setMet(p, true); }

    /** The call key. False (with a message) when the call can't be made. */
    public static boolean call(ServerPlayer p) {
        if (!TidePool.isSpawnling(p)) return false;
        dev.primordia.neoforge.progress.Prompts.meet(p, "tidepool_dangers");
        if (met(p)) {
            TidePool.openSwimEditor(p); // the mate is found: the call key reopens the Swim Editor
            return false;
        }
        if (waiting(p)) {
            p.displayClientMessage(Notify.text("tidepool.mates.mate_waiting_for_follow"), true);
            return false;
        }
        int dna = Evolution.get(p).dna();
        if (!TidePoolRules.canCallMate(dna, false, false)) {
            p.displayClientMessage(Notify.text("tidepool.mates.need_dna_call_mate", TidePoolRules.MATE_CALL_DNA, dna), true);
            return false;
        }
        if (!TidePool.inWater(p)) {
            p.displayClientMessage(Notify.text("tidepool.mates.call_from_water"), true);
            return false;
        }
        ServerLevel level = p.serverLevel();
        Vec3 at = spot(p);
        Genome body = Forms.genome(p).orElse(null);
        if (body == null) return false;
        MicroSwimmer mate = MicroSwimmer.createMate(level, at, dev.primordia.core.genome.GenomeEdits.withPaint(body, partner(body.paint())), p);
        level.addFreshEntity(mate);
        waiting.get().put(p.getUUID(), mate.getUUID());
        dev.primordia.neoforge.voice.Voices.say(p, dev.primordia.core.voice.Voice.Utterance.CALL);
        Notify.bar(p, Notify.Tone.NEWS, "tidepool.mates.mate_answers_call_swim");
        return true;
    }

    /**
     * A water spot a short swim away, 2 deep, with open water all the way to it, so the mate is never across a
     * sandbar or in the next pond; right beside the caller if the water is too small.
     */
    static Vec3 spot(ServerPlayer p) {
        ServerLevel level = p.serverLevel();
        var rng = p.getRandom();
        for (int i = 0; i < 24; i++) {
            double a = rng.nextDouble() * Math.PI * 2;
            int d = TidePoolRules.MATE_MIN + rng.nextInt(TidePoolRules.MATE_MAX - TidePoolRules.MATE_MIN + 1);
            BlockPos b = BlockPos.containing(p.getX() + Math.cos(a) * d, p.getY() + rng.nextInt(3) - 1, p.getZ() + Math.sin(a) * d);
            if (level.getFluidState(b).is(FluidTags.WATER) && level.getFluidState(b.above()).is(FluidTags.WATER)
                    && swimmable(level, p.position().add(0, p.getBbHeight() / 2, 0), Vec3.atCenterOf(b))) return Vec3.atCenterOf(b);
        }
        return p.position().add(p.getLookAngle().scale(2));
    }

    /** Whether every point on the straight line between two spots is water (checked every half block). */
    public static boolean swimmable(ServerLevel level, Vec3 from, Vec3 to) {
        double len = from.distanceTo(to);
        int n = Math.max(1, (int) Math.ceil(len / 0.5));
        for (int i = 0; i <= n; i++)
            if (!level.getFluidState(BlockPos.containing(from.lerp(to, i / (double) n))).is(FluidTags.WATER)) return false;
        return true;
    }

    /** The mate's colours: the same, with base and accent swapped, so the pair reads as a couple. */
    static Paint partner(Paint paint) {
        return new Paint(paint.accent(), paint.base(), paint.detail(), paint.pattern());
    }

    /** Every half second: a Spawnling that reaches its mate, or a teammate's Spawnling, meets it. */
    static void tick(ServerPlayer p) {
        if (p.tickCount % 10 == 0) checkMeet(p);
    }

    /** Meets the mate if this Spawnling is close enough to it or to a teammate's Spawnling. Public for game tests. */
    public static void checkMeet(ServerPlayer p) {
        UUID mateId = waiting.get().get(p.getUUID());
        if (mateId == null) return;
        var e = p.serverLevel().getEntity(mateId);
        if (!(e instanceof MicroSwimmer mate) || !mate.isAlive()) {
            waiting.get().remove(p.getUUID());
            return;
        }
        double meet = TidePoolRules.MATE_MEET * TidePoolRules.MATE_MEET;
        boolean reached = p.distanceToSqr(mate) < meet;
        if (!reached) {
            for (ServerPlayer o : p.serverLevel().players()) {
                if (o != p && TidePool.isSpawnling(o) && p.distanceToSqr(o) < meet && dev.primordia.neoforge.team.Teams.allied(p, o)) {
                    reached = true;
                    break;
                }
            }
        }
        if (reached) meet(p, mate);
    }

    static void meet(ServerPlayer p, MicroSwimmer mate) {
        ServerLevel level = p.serverLevel();
        level.sendParticles(ParticleTypes.HEART, mate.getX(), mate.getY() + 0.2, mate.getZ(), 5, 0.3, 0.2, 0.3, 0);
        level.playSound(null, mate.blockPosition(), PrimordiaSounds.TIDE_MATE.get(), SoundSource.PLAYERS, 1.0f, 1.5f);
        mate.discard();
        waiting.get().remove(p.getUUID());
        setMet(p, true);
        TidePool.openSwimEditor(p);
    }

    /** Whether this player may save a new body now. */
    public static boolean maySave(ServerPlayer p) {
        return met(p);
    }

    /** After a save: the mate is used up, and the new body hatches from an egg. */
    public static void hatched(ServerPlayer p) {
        setMet(p, false);
        ServerLevel level = p.serverLevel();
        level.sendParticles(new net.minecraft.core.particles.ItemParticleOption(ParticleTypes.ITEM, new net.minecraft.world.item.ItemStack(dev.primordia.neoforge.Primordia.CREATURE_EGG_ITEM.get())),
                p.getX(), p.getY() + 0.15, p.getZ(), 16, 0.15, 0.15, 0.15, 0.05);
        level.sendParticles(ParticleTypes.BUBBLE, p.getX(), p.getY() + 0.1, p.getZ(), 12, 0.2, 0.2, 0.2, 0.05);
        level.playSound(null, p.blockPosition(), PrimordiaSounds.EGG_HATCH.get(), SoundSource.PLAYERS, 1.0f, 1.4f);
        Notify.bar(p, Notify.Tone.NEWS, "tidepool.mates.hatched_from_egg_as");
    }

    /** A Spawnling that leaves the stage, logs out or dies drops its mate. */
    public static void forget(ServerPlayer p) {
        UUID mateId = waiting.get().remove(p.getUUID());
        if (mateId != null && p.serverLevel().getEntity(mateId) instanceof MicroSwimmer m) m.discard();
    }

    /** Whether a mate's owner still wants it. */
    static boolean wanted(UUID owner, UUID mate) {
        return mate.equals(waiting.get().get(owner));
    }
}
