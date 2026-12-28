package dev.primordia.neoforge.entity;

import dev.primordia.core.companion.CompanionRules;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.nest.CreatureStorage;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.entity.EntityTypeTest;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Companions that lose their owner go home to the Nest (Dec 2026: "befriended creatures should go back to the nest if
 * they ever get lost because the player is too fast"). A companion that travels with its owner but is left far behind
 * in the same world, by a flight, a mount or a ship it had no ground to catch up on, waits a moment and then goes into
 * its owner's Nest storage, where the Creatures card at any of their Nests can take it out again. It goes at once if
 * its chunk has stopped ticking, before the world unloads it and it is stranded out there. With no Nest or no room in
 * storage, or saddlebags still full, it comes to its owner instead, as the Bone Whistle's call back would.
 * <p>
 * Never one that is downed, held, fighting, riding or ridden, leashed or still (no AI), one whose owner is offline,
 * dead or in another world (portals, Nest travel and boarding carry the pack themselves), or one inside a ship.
 */
public final class LostCompanions {
    private LostCompanions() {}

    /** How often companions are checked, ticks. */
    static final int STEP = 20;

    /** How long each companion has been lost so far, ticks. */
    private static final ServerScoped<Map<UUID, Integer>> lostFor = ServerScoped.of(HashMap::new); // memory-only: a few seconds of being lost, counted again after a restart

    public static void register() {
        WorldClock.every(STEP, LostCompanions::pass);
    }

    /** One check of every loaded companion; sends home the ones that have lost their owner. */
    public static int pass(MinecraftServer server) {
        Map<UUID, Integer> was = lostFor.get();
        Map<UUID, Integer> now = new HashMap<>();
        List<CreatureEntity> home = new ArrayList<>();
        for (ServerLevel level : server.getAllLevels()) {
            if (dev.primordia.neoforge.voyage.Interiors.is(level) || dev.primordia.neoforge.arena.ArenaLevel.borrowed(level)) continue;
            for (CreatureEntity c : level.getEntities(EntityTypeTest.forClass(CreatureEntity.class), c -> c.isAlive() && c.travelsWithOwner())) {
                ServerPlayer p = c.getOwnerUUID() == null ? null : server.getPlayerList().getPlayer(c.getOwnerUUID());
                if (!mayBeLost(c, p)) continue;
                if (dev.primordia.neoforge.form.Wings.flewLately(p, AFTER_GLIDE)) { // on their own wings, it keeps up below them
                    if (Math.hypot(c.getX() - p.getX(), c.getZ() - p.getZ()) > BELOW_FROM) bringBelow(c, p);
                    continue;
                }
                double d = c.distanceTo(p);
                if (d <= CompanionRules.LOST_FROM) continue;
                int t = was.getOrDefault(c.getUUID(), 0) + STEP;
                if (CompanionRules.goesHome(d, t, level.isPositionEntityTicking(c.blockPosition()))) home.add(c);
                else now.put(c.getUUID(), t);
            }
        }
        was.clear();
        was.putAll(now);
        int n = 0;
        for (CreatureEntity c : home) if (goHome(c, server.getPlayerList().getPlayer(c.getOwnerUUID()))) n++;
        return n;
    }

    /** How far off, blocks, a companion on foot is brought under its gliding owner, and how long after they land that goes on, ticks. */
    static final double BELOW_FROM = 20;
    static final int AFTER_GLIDE = 60;

    /** Puts a companion on open ground under its owner, who is far above it. Over the sea or treetops it waits for better ground. */
    private static void bringBelow(CreatureEntity c, ServerPlayer p) {
        ServerLevel level = p.serverLevel();
        var under = level.getHeightmapPos(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, p.blockPosition());
        if (level.dimensionType().hasCeiling() || under.getY() > p.getY() + 1) under = p.blockPosition();
        var at = Unstick.landing(level, c, under, 1);
        if (at == null) return;
        c.getNavigation().stop();
        c.fallDistance = 0;
        c.teleportTo(level, at.getX() + 0.5, at.getY(), at.getZ() + 0.5, Set.of(), c.getYRot(), c.getXRot());
    }

    /** Whether this companion can be lost now at all (see the class notes). */
    public static boolean mayBeLost(CreatureEntity c, @Nullable ServerPlayer p) {
        return p != null && p.isAlive() && !p.isSpectator() && p.level() == c.level()
                && !c.isDowned() && c.holdAt() == null && c.getTarget() == null && !c.isPassenger() && !c.isVehicle()
                && !c.isLeashed() && !c.isNoAi();
    }

    /**
     * Sends a lost companion into its owner's Nest storage, or else brings it to them. True if it moved; false if it
     * found nowhere to go this time (it tries again on the next check).
     */
    public static boolean goHome(CreatureEntity c, ServerPlayer p) {
        ServerLevel level = (ServerLevel) c.level();
        String name = c.getName().getString();
        double x = c.getX(), y = c.getY() + c.getBbHeight() / 2, z = c.getZ();
        if (Nests.hasRoom(p) && !c.bagsHoldItems()) {
            if (!CreatureStorage.store(p, c, false)) return false;
            level.sendParticles(ParticleTypes.POOF, x, y, z, 20, 0.4, 0.4, 0.4, 0.03);
            level.playSound(null, net.minecraft.core.BlockPos.containing(x, y, z), SoundEvents.FOX_TELEPORT, SoundSource.NEUTRAL, 0.7f, 0.8f);
            Notify.event(p, "pack", "entity.lost_companions.went_home", name);
            return true;
        }
        var at = Unstick.landing(p.serverLevel(), c, p.blockPosition(), 1, false, Integer.MAX_VALUE);
        if (at == null) return false; // nowhere it fits by them yet (they are still in the air): try again soon
        c.setTarget(null);
        c.getNavigation().stop();
        c.fallDistance = 0;
        c.teleportTo(p.serverLevel(), at.getX() + 0.5, at.getY(), at.getZ() + 0.5, Set.of(), c.getYRot(), c.getXRot());
        Notify.bar(p, Notify.Tone.NOTE, "entity.lost_companions.found_you", name);
        return true;
    }

    /** For tests: forgets how long each companion has been lost. */
    public static void reset() {
        lostFor.get().clear();
    }
}
