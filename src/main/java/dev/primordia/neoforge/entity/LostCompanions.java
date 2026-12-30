package dev.primordia.neoforge.entity;

import dev.primordia.core.companion.Abilities;
import dev.primordia.core.companion.CompanionRules;
import dev.primordia.core.companion.WingRules;
import dev.primordia.core.dwell.Dwelling;
import dev.primordia.core.ownership.Owner;
import dev.primordia.neoforge.form.Wings;
import dev.primordia.neoforge.ownership.OwnershipData;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.nest.CreatureStorage;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Companions that fall behind their owner. Two kinds of trip leave them no ground to catch up on, and after either they join
 * their owner again and are never sent to the Nest for it (30 Dec 2026: "they can't teleport so they just end up going back to
 * the nest"):
 * <ul>
 * <li><b>Over water</b>, swimming or in a boat, they are put in the water beside their owner.
 * <li><b>In a glide</b> winged ones fly along, and the others stay on the ground they are on. They aren't put under their owner on the
 * way: that landed them in trees, and they were hurt falling out. Once their owner has been down for a moment they join them.
 * </ul>
 * Whoever is on such a trip is marked on the player ({@link #TRIP}), so it holds through a restart; so is one who died, whose
 * companions come to where they respawn from any world. Those whose chunk has unloaded meanwhile are fetched by the roster.
 * <p>
 * Left behind in any other way (a mount, a ship; Dec 2026: "befriended creatures should go back to the nest if they ever get lost
 * because the player is too fast"), a companion waits a moment and then goes into its owner's Nest storage, where the Creatures card
 * at any of their Nests can take it out again. It goes at once if its chunk has stopped ticking, before the world unloads it and it
 * is stranded out there. With no Nest or no room in storage, or saddlebags still full, it comes to its owner instead.
 * <p>
 * Never one that is downed, held, fighting, riding or ridden, leashed or still (no AI), one whose owner is offline,
 * dead or in another world (portals, Nest travel and boarding carry the pack themselves), or one inside a ship.
 */
public final class LostCompanions {
    private LostCompanions() {}

    /** How often companions are checked, ticks. */
    static final int STEP = 20;

    /** Saved on a player who left companions behind on a trip, until those are with them: {@link #TRAVELLED} or {@link #DIED}. */
    static final String TRIP = "PrimordiaLeftPack";
    static final byte TRAVELLED = 1, DIED = 2;
    /** For how long after a glide companions don't teleport to their owner by themselves, ticks. */
    private static final int AFTER_GLIDE = CompanionRules.SETTLED * STEP;

    /** How long each companion has been lost so far, ticks. */
    private static final ServerScoped<Map<UUID, Integer>> lostFor = ServerScoped.of(HashMap::new); // memory-only: a few seconds of being lost, counted again after a restart
    /** A player on a trip who is down again: for how many checks in a row, and whom to leave where they are (tied up, or in a seat). */
    private static final class Down {
        int checks;
        final Set<UUID> leaves = new HashSet<>();
    }

    private static final ServerScoped<Map<UUID, Down>> downFor = ServerScoped.perPlayer(() -> new HashMap<>()); // memory-only: seconds since landing, counted again after a restart

    public static void register() {
        WorldClock.every(STEP, LostCompanions::pass);
    }

    // ---- trips ---------------------------------------------------------------------------------------------------

    /** Whether a player is in the air on wings of any kind. */
    private static boolean aloft(ServerPlayer p) { return Wings.isGliding(p) || p.isFallFlying(); }

    /** Whether a player swims, or rides something that does, with no ground under them. */
    static boolean atSea(ServerPlayer p) {
        var e = p.getRootVehicle();
        return !e.onGround() && (e.isInWater() || e != p && e.level().getFluidState(e.blockPosition().below()).is(FluidTags.WATER));
    }

    /** Whether a companion doesn't teleport to its owner now: they are in the air or barely down, or it still keeps up with them in the water. */
    static boolean holdsBack(CreatureEntity c) {
        return c.getOwner() instanceof ServerPlayer p && p.level() == c.level()
                && (aloft(p) || Wings.flewLately(p, AFTER_GLIDE) || atSea(p) && c.distanceTo(p) < CompanionRules.BEHIND);
    }

    /** A player died and is back: every companion that follows them comes, wherever it is. */
    static void diedAway(ServerPlayer p) {
        p.getPersistentData().putByte(TRIP, DIED);
        downFor.get().remove(p.getUUID());
    }

    /** Whether a companion of this player that is far off is only waiting for them to be down. */
    static boolean onTrip(ServerPlayer p) { return p.getPersistentData().getByte(TRIP) != 0; }

    /** Companions keep out of, and aren't fetched from, a ship's inside and borrowed ground. */
    private static boolean shut(ServerLevel level) {
        return dev.primordia.neoforge.voyage.Interiors.is(level) || dev.primordia.neoforge.arena.ArenaLevel.borrowed(level)
                || level instanceof dev.primordia.neoforge.civ.field.FieldLevel;
    }

    /** One check of a player's trip: it begins, goes on, or is over and the ones left behind join them. */
    private static void trip(ServerPlayer p) {
        if (!p.isAlive() || p.isSpectator() || shut(p.serverLevel())) return;
        boolean sea = atSea(p);
        if ((aloft(p) || sea) && !onTrip(p)) p.getPersistentData().putByte(TRIP, TRAVELLED);
        if (!onTrip(p)) return;
        if (aloft(p) || !sea && !p.getRootVehicle().onGround() && !p.onClimbable()) {
            downFor.get().remove(p.getUUID());
            return;
        }
        Down down = downFor.get().computeIfAbsent(p.getUUID(), id -> new Down());
        if (++down.checks < CompanionRules.SETTLED) return;
        if (gather(p, down) == 0 && !sea || down.checks >= CompanionRules.GIVES_UP + 10 && !sea) { // time to fetch the last ones and send them home
            p.getPersistentData().remove(TRIP);
            downFor.get().remove(p.getUUID());
        }
    }

    /** Brings the ones left behind to a player who is down again. Returns how many are still to come. */
    private static int gather(ServerPlayer p, Down down) {
        boolean died = p.getPersistentData().getByte(TRIP) == DIED;
        int left = 0;
        Set<UUID> seen = new HashSet<>();
        for (ServerLevel level : p.server.getAllLevels()) {
            List<CreatureEntity> all = new ArrayList<>();
            for (CreatureEntity c : level.getEntities(EntityTypeTest.forClass(CreatureEntity.class), c -> c.isAlive() && c.isOwnedBy(p) && c.travelsWithOwner())) all.add(c);
            for (CreatureEntity c : all) {
                seen.add(c.getUUID());
                if (level != p.level() && !died || shut(level)) continue;
                if (level == p.level() && c.distanceTo(p) <= CompanionRules.BEHIND) continue;
                if (tied(c) || !died && !mayBeLost(c, p)) continue;
                if (c.elements().waits() && (atSea(p) || !c.elements().canStay(Dwelling.LAND))) continue;
                if (!join(c, p, down.checks)) left++;
            }
        }
        for (var e : OwnershipData.get(p.server).roster().byOwner(Owner.player(p.getUUID()))) {
            if (seen.contains(e.entity()) || down.leaves.contains(e.entity()) || !CompanionRecall.travels(e.data())) continue;
            ServerLevel level = CompanionRecall.levelOf(p.server, e.dimension());
            if (level == null || level != p.level() && !died || shut(level)) continue;
            CompanionRecall.fetch(p, e, level);
            left++;
        }
        return left;
    }

    /** One whose chunk was loaded for it: it joins its owner if they are still down. If not, it waits where it is for the next time. */
    static void fetched(CreatureEntity c, ServerPlayer p) {
        Down down = downFor.get().get(p.getUUID());
        if (down == null || !onTrip(p) || down.checks < CompanionRules.SETTLED || !p.isAlive() || shut(p.serverLevel())) return;
        if (tied(c) || !c.travelsWithOwner()) down.leaves.add(c.getUUID());
        else join(c, p, down.checks);
    }

    /** Whether something holds it where it is, so it isn't lost at all. */
    private static boolean tied(CreatureEntity c) {
        return c.isLeashed() || c.holdAt() != null || c.isPassenger() || c.isVehicle() || c.isNoAi();
    }

    /** One left behind joins its owner, if there is a place for it. One that finds none for a minute goes home to the Nest. */
    private static boolean join(CreatureEntity c, ServerPlayer p, int down) {
        Vec3 at = place(c, p, down >= CompanionRules.ANY_SPOT);
        if (at == null) return down >= CompanionRules.GIVES_UP && !c.isDowned() && goHome(c, p);
        if (c.isDowned() && p.getPersistentData().getByte(TRIP) == DIED) c.revive(p);
        put(c, p, at);
        return true;
    }

    /** Where a companion can be beside its owner: on open ground, in the water with them, or under the tree they stand on; {@code any}: wherever it fits. */
    @Nullable
    private static Vec3 place(CreatureEntity c, ServerPlayer p, boolean any) {
        ServerLevel level = p.serverLevel();
        BlockPos by = p.blockPosition();
        boolean land = c.elements().canStay(Dwelling.LAND), sea = atSea(p);
        BlockPos at = land ? Unstick.landing(level, c, by, 1) : null;
        if (at == null && (sea || !land)) {
            Vec3 swims = Unstick.swimming(level, c, by, 1);
            if (swims != null) return swims;
        }
        if (at == null && land && !sea) {
            BlockPos under = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, by);
            if (under.getY() < by.getY()) at = Unstick.landing(level, c, under, 0);
            if (at == null && any) at = Unstick.landing(level, c, by, 0, false, Integer.MAX_VALUE);
        }
        return at == null ? null : Vec3.atBottomCenterOf(at);
    }

    private static void put(CreatureEntity c, ServerPlayer p, Vec3 at) {
        c.setTarget(null);
        c.getNavigation().stop();
        c.fallDistance = 0;
        c.teleportTo(p.serverLevel(), at.x, at.y, at.z, Set.of(), c.getYRot(), c.getXRot());
    }

    /** Puts a companion in the water beside its owner. */
    static void swimBeside(CreatureEntity c, ServerPlayer p) {
        Vec3 at = Unstick.swimming(p.serverLevel(), c, p.blockPosition(), 2);
        if (at != null) put(c, p, at);
    }

    /** A winged one that fell behind a gliding owner is in the air beside them again, if there is room. */
    private static void flyBeside(CreatureEntity c, ServerPlayer p) {
        double[] off = WingRules.beside(p.getYRot(), c.getId() & 3);
        Vec3 at = p.position().add(off[0], off[1], off[2]);
        if (p.serverLevel().noCollision(c, c.getBoundingBox().move(at.subtract(c.position())))) put(c, p, at);
    }

    // ---- each second ---------------------------------------------------------------------------------------------

    /** One check of every loaded companion and every player on a trip; sends home the ones that have lost their owner. */
    public static int pass(MinecraftServer server) {
        for (ServerPlayer p : List.copyOf(server.getPlayerList().getPlayers())) trip(p);
        Map<UUID, Integer> was = lostFor.get();
        Map<UUID, Integer> now = new HashMap<>();
        List<CreatureEntity> home = new ArrayList<>(), fly = new ArrayList<>();
        for (ServerLevel level : server.getAllLevels()) {
            if (shut(level)) continue;
            for (CreatureEntity c : level.getEntities(EntityTypeTest.forClass(CreatureEntity.class), c -> c.isAlive() && c.travelsWithOwner())) {
                ServerPlayer p = c.getOwnerUUID() == null ? null : server.getPlayerList().getPlayer(c.getOwnerUUID());
                if (!mayBeLost(c, p)) continue;
                double d = c.distanceTo(p);
                if (onTrip(p)) {
                    if (d > CompanionRules.BEHIND && Wings.isGliding(p) && c.has(Abilities.GLIDE)) fly.add(c);
                    continue;
                }
                if (d <= CompanionRules.LOST_FROM) continue;
                int t = was.getOrDefault(c.getUUID(), 0) + STEP;
                if (CompanionRules.goesHome(d, t, level.isPositionEntityTicking(c.blockPosition()))) home.add(c);
                else now.put(c.getUUID(), t);
            }
        }
        for (CreatureEntity c : fly) flyBeside(c, server.getPlayerList().getPlayer(c.getOwnerUUID()));
        was.clear();
        was.putAll(now);
        int n = 0;
        for (CreatureEntity c : home) if (goHome(c, server.getPlayerList().getPlayer(c.getOwnerUUID()))) n++;
        return n;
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
        downFor.get().clear();
    }
}
