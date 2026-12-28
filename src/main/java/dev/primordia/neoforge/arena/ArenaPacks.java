package dev.primordia.neoforge.arena;

import dev.primordia.core.companion.Order;
import dev.primordia.core.crown.ArenaRules;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.field.FieldGuard;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * The companions a player brings to an arena. None of them ever leaves the world: each waits unseen where it stood, and one
 * just like it fights in its place. So whatever becomes of the arena, even a crash, the real one is still there, and is
 * itself again as soon as its chunk loads. Back home it is as hurt as the one that fought.
 */
public final class ArenaPacks {
    private ArenaPacks() {}

    /** What the one that fought brings back. */
    private record Back(float health, long[] bond) {}

    private static final class State {
        /** The companions another stands in for now. */
        final Set<UUID> away = new HashSet<>();
        /** What came of those whose chunk hadn't loaded when the fight was over. */
        final Map<UUID, Back> back = new HashMap<>();
    }

    private static final ServerScoped<State> state = ServerScoped.of(State::new); // memory-only: with the server gone every companion is simply itself again

    /** The companions a player could bring now, the nearest first. */
    public static List<CreatureEntity> near(ServerPlayer p) {
        List<CreatureEntity> out = new ArrayList<>(p.serverLevel().getEntitiesOfClass(CreatureEntity.class, p.getBoundingBox().inflate(ArenaRules.PACK_NEAR),
                c -> mayCome(p, c)));
        out.sort(Comparator.comparingDouble(p::distanceToSqr));
        return out;
    }

    static boolean mayCome(ServerPlayer p, CreatureEntity c) {
        return c.isAlive() && p.getUUID().equals(c.getOwnerUUID()) && c.travelsWithOwner() && !c.isDowned() && !c.isBaby() && !c.arenaCopy()
                && c.level() == p.level() && c.distanceTo(p) <= ArenaRules.PACK_NEAR && !state.get().away.contains(c.getUUID());
    }

    /** Puts one in the arena in place of a companion, which goes out of sight. False if it couldn't be made, and nothing has changed. */
    static boolean send(ServerPlayer p, ArenaLevel to, CreatureEntity c, Vec3 at, float turn) {
        c.ejectPassengers();
        c.stopRiding();
        if (c.isLeashed()) c.dropLeash(true, true);
        CompoundTag tag = new CompoundTag();
        c.saveWithoutId(tag);
        for (String own : List.of(Entity.UUID_TAG, Entity.PASSENGERS_TAG, "Motion", "leash")) tag.remove(own);
        CreatureEntity copy = Primordia.CREATURE.get().create(to);
        if (copy == null) return false;
        copy.load(tag);
        copy.standFor(c.getUUID(), p.getUUID());
        // Its things stay with the real one, so they can't be there twice.
        copy.pouch.clearContent();
        copy.bags.clearContent();
        copy.setTarget(null);
        copy.setOrder(Order.FOLLOW);
        copy.clearFire();
        copy.moveTo(at.x, at.y, at.z, turn, 0);
        copy.setYHeadRot(turn);
        copy.setYBodyRot(turn);
        if (!to.place(copy)) return false;
        state.get().away.add(c.getUUID());
        c.setAway(true);
        return true;
    }

    /** Those standing in for a player's companions in the arena now. */
    static List<CreatureEntity> here(ServerPlayer p, ServerLevel arena) {
        List<CreatureEntity> out = new ArrayList<>();
        for (Entity e : arena.getAllEntities()) if (e instanceof CreatureEntity c && c.arenaCopy() && c.isAlive() && p.getUUID().equals(c.getOwnerUUID())) out.add(c);
        return out;
    }

    /** One lay downed too long, or something made an end of it: it is out of the fight, and the real one comes to at home. */
    public static void fell(CreatureEntity copy) {
        if (copy.isRemoved()) return;
        state.get().back.put(copy.knownAs(), new Back(ArenaRules.FELL, copy.bond.saveTimes()));
        if (copy.getOwner() instanceof ServerPlayer p) {
            takeThings(p, copy);
            Notify.bar(p, Notify.Tone.NOTE, "progress.arena.companion_fell", copy.getName().getString());
        }
        if (copy.level() instanceof ServerLevel level) level.sendParticles(ParticleTypes.POOF, copy.getX(), copy.getY(0.5), copy.getZ(), 20, 0.4, 0.4, 0.4, 0.03);
        copy.ejectPassengers();
        copy.discard();
    }

    /**
     * A player's fight is over, whether they stand in the arena still or not: those that fought go, and the real ones are themselves again.
     *
     * @param brought the companions they brought
     */
    static void home(ServerPlayer p, ServerLevel arena, List<UUID> brought) {
        State s = state.get();
        for (CreatureEntity copy : here(p, arena)) {
            takeThings(p, copy);
            float health = copy.isDowned() ? ArenaRules.FELL : copy.getHealth() / Math.max(1, copy.getMaxHealth());
            s.back.put(copy.knownAs(), new Back(health, copy.bond.saveTimes()));
            copy.ejectPassengers();
            copy.discard();
        }
        for (UUID id : brought) {
            s.away.remove(id);
            for (ServerLevel level : p.server.getAllLevels()) if (level.getEntity(id) instanceof CreatureEntity c) wake(c);
        }
    }

    /** What it was given in the arena is its owner's. */
    private static void takeThings(ServerPlayer p, CreatureEntity copy) {
        if (p.containerMenu != p.inventoryMenu) p.closeContainer(); // or a last click would put something in it
        for (SimpleContainer from : List.of(copy.pouch, copy.bags)) for (var stack : from.removeAllItems()) FieldGuard.giveBack(p, stack);
    }

    private static void wake(CreatureEntity c) {
        Back b = state.get().back.remove(c.getUUID());
        if (b != null) c.backFromArena(b.health, b.bond);
        c.setAway(false);
    }

    /** A creature comes into a world: one another still stands in for stays out of sight, and one whose fight ended while its chunk was away hears of it. */
    static void joined(CreatureEntity c) {
        State s = state.get();
        if (s.away.contains(c.getUUID())) c.setAway(true);
        else if (s.back.containsKey(c.getUUID())) wake(c);
    }
}
