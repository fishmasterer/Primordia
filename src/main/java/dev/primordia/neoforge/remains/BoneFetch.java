package dev.primordia.neoforge.remains;

import dev.primordia.core.remains.FetchTrip;
import dev.primordia.neoforge.arena.ArenaLevel;
import dev.primordia.neoforge.civ.field.FieldLevel;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.entity.CompanionRecall;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.remains.OldBones.Bones;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import dev.primordia.neoforge.voyage.Interiors;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;

import javax.annotation.Nullable;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * A companion sent to its owner's old bones ({@code docs/old-bones.md}). It never carries the things: they stay in the owner's own list
 * until it is back, so a trip that is broken off loses nothing. While it is gone it waits unseen beside its owner
 * ({@link CreatureEntity#setAway}), so no chunk has to be held for it.
 */
public final class BoneFetch {
    private BoneFetch() {}

    private static final int STEP = 20;
    /** How near a companion has to be to be sent, blocks. */
    private static final double HEARS = 32;
    /** For how many seconds it is seen running off, and how far that way it heads. */
    private static final int RUNS = 3;
    private static final double HEADS = 18;
    /** One that can't be found for so many seconds is given up. */
    private static final int MISSING = 10;

    private static final class Trip {
        final UUID companion, bones;
        final String name;
        int left, gone, missing;

        Trip(CreatureEntity c, Bones b, int left) {
            companion = c.getUUID();
            bones = b.id();
            name = c.getName().getString();
            this.left = left;
        }
    }

    private static final ServerScoped<Map<UUID, Trip>> TRIPS = ServerScoped.of(HashMap::new); // memory-only: a broken trip loses nothing, and the companion is simply itself again

    static void register() {
        WorldClock.everyPlayer(STEP, BoneFetch::pass);
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedOutEvent e) -> { if (e.getEntity() instanceof ServerPlayer p) stop(p); });
    }

    /** Whether one of this player's companions is gone for their things. */
    public static boolean out(ServerPlayer p) { return TRIPS.get().containsKey(p.getUUID()); }

    /** Whether the player has a companion that goes with them, wherever it is just now. */
    static boolean has(ServerPlayer p) {
        return dev.primordia.neoforge.ownership.OwnershipData.get(p.server).roster().byOwner(dev.primordia.core.ownership.Owner.player(p.getUUID())).stream()
                .anyMatch(e -> CompanionRecall.travels(e.data()));
    }

    /** Sends the nearest free companion to the nearest bones, or to the last ones if all lie in other worlds. */
    public static boolean send(ServerPlayer p) {
        if (!p.isAlive() || p.isSpectator()) return false;
        if (OldBones.of(p).isEmpty()) return say(p, "remains.bones.fetch.none");
        Trip on = TRIPS.get().get(p.getUUID());
        if (on != null) return say(p, "remains.bones.fetch.out", on.name);
        CreatureEntity c = shut(p) ? null : p.serverLevel().getEntitiesOfClass(CreatureEntity.class, p.getBoundingBox().inflate(HEARS), o -> free(o, p)).stream()
                .min(Comparator.comparingDouble(o -> o.distanceToSqr(p))).orElse(null);
        if (c == null) return say(p, "remains.bones.fetch.nobody");
        Bones near = OldBones.nearest(p), b = near != null ? near : OldBones.of(p).getLast();
        TRIPS.get().put(p.getUUID(), new Trip(c, b, near != null ? FetchTrip.seconds(b.place().distanceTo(p.position())) : FetchTrip.ANOTHER_WORLD));
        c.hold(ahead(c, near != null ? b.place().subtract(c.position()) : p.getLookAngle()));
        c.playAmbientSound();
        Notify.bar(p, Notify.Tone.NEWS, "remains.bones.fetch.off", c.getName());
        return true;
    }

    private static boolean say(ServerPlayer p, String key, Object... args) {
        Notify.bar(p, Notify.Tone.NOTE, key, args);
        return false;
    }

    private static boolean free(CreatureEntity c, ServerPlayer p) {
        return c.isAlive() && c.isOwnedBy(p) && c.travelsWithOwner() && !c.isDowned() && c.getTarget() == null
                && !c.isPassenger() && !c.isVehicle() && !c.isLeashed() && !c.isNoAi() && !c.arenaCopy();
    }

    /** Places no companion comes to: the trip waits until its owner is out again. */
    private static boolean shut(ServerPlayer p) {
        ServerLevel level = p.serverLevel();
        return Interiors.is(level) || ArenaLevel.borrowed(level) || level instanceof FieldLevel;
    }

    /** The ground some way off, for it to be seen running there. */
    private static BlockPos ahead(CreatureEntity c, Vec3 way) {
        Vec3 flat = new Vec3(way.x, 0, way.z);
        Vec3 to = c.position().add(flat.normalize().scale(Math.min(HEADS, flat.length() + 1)));
        Vec3 ground = c.level().isLoaded(BlockPos.containing(to)) ? OldBones.settle((ServerLevel) c.level(), to.add(0, 4, 0)) : null;
        return ground == null ? c.blockPosition() : BlockPos.containing(ground);
    }

    /** One second of a player's trip. Also called by tests. */
    public static void pass(ServerPlayer p) {
        Trip t = TRIPS.get().get(p.getUUID());
        if (t == null || !p.isAlive() || shut(p)) return;
        CreatureEntity c = find(p, t);
        if (c == null || !c.isAlive() || !c.isOwnedBy(p)) {
            if (++t.missing < MISSING) return;
            TRIPS.get().remove(p.getUUID());
            say(p, "remains.bones.fetch.lost");
            return;
        }
        t.missing = 0;
        t.gone++;
        t.left--;
        if (!c.away()) {
            if (c.isDowned()) { // it was brought down before it got off
                TRIPS.get().remove(p.getUUID());
                c.hold(null);
                say(p, "remains.bones.fetch.lost");
                return;
            }
            if (t.gone < RUNS) return;
            c.hold(null);
            puff(c);
            c.setAway(true);
        }
        c = follow(c, p);
        boolean dug = OldBones.find(p, t.bones).isEmpty(); // their owner was there first
        if (t.left > 0 && !dug || c.level() != p.level()) return;
        TRIPS.get().remove(p.getUUID());
        CompanionRecall.bring(c, p.serverLevel(), p.blockPosition());
        c.setAway(false);
        puff(c);
        c.playAmbientSound();
        if (OldBones.giveBack(p, t.bones)) Notify.bar(p, Notify.Tone.NEWS, "remains.bones.fetch.brought", c.getName());
        else say(p, "remains.bones.fetch.empty", c.getName());
    }

    @Nullable
    private static CreatureEntity find(ServerPlayer p, Trip t) {
        for (ServerLevel level : p.server.getAllLevels()) if (level.getEntity(t.companion) instanceof CreatureEntity c) return c;
        return null;
    }

    /** Keeps the unseen one by its owner, in whatever world they are. */
    private static CreatureEntity follow(CreatureEntity c, ServerPlayer p) {
        c.fallDistance = 0;
        boolean same = c.level() == p.level();
        if (same && (c.distanceToSqr(p) < 16 * 16 || !p.onGround() && c.distanceToSqr(p) < 48 * 48)) return c;
        if (!c.teleportTo(p.serverLevel(), p.getX(), p.getY(), p.getZ(), Set.of(), c.getYRot(), c.getXRot())) return c;
        if (same || !(p.serverLevel().getEntity(c.getUUID()) instanceof CreatureEntity there)) return c;
        there.setAway(true);
        return there;
    }

    private static void puff(CreatureEntity c) {
        if (!(c.level() instanceof ServerLevel level)) return;
        level.sendParticles(ParticleTypes.POOF, c.getX(), c.getY() + c.getBbHeight() / 2, c.getZ(), 16, 0.4, 0.3, 0.4, 0.03);
        level.playSound(null, c.blockPosition(), SoundEvents.GRASS_STEP, SoundSource.NEUTRAL, 1, 0.8f);
    }

    /** Its owner leaves the game: the companion is itself again beside them, and the things stay in the bones. */
    public static void stop(ServerPlayer p) {
        Trip t = TRIPS.get().remove(p.getUUID());
        if (t == null || !(find(p, t) instanceof CreatureEntity c)) return;
        c.hold(null);
        if (c.away() && c.level() == p.level()) CompanionRecall.bring(c, p.serverLevel(), p.blockPosition());
        c.setAway(false);
    }
}
