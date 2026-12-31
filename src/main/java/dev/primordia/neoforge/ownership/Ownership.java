package dev.primordia.neoforge.ownership;

import dev.primordia.core.ownership.Owner;
import dev.primordia.core.ownership.OwnershipRules;
import dev.primordia.core.ownership.Roster;
import dev.primordia.core.ownership.Settlement;
import dev.primordia.core.species.Species;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.form.Forms;
import dev.primordia.neoforge.species.SpeciesRegistry;
import dev.primordia.neoforge.team.Teams;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Shared ownership in the game: answers {@link OwnershipRules} questions from world data (the species registry,
 * settlements, teams), so they work with every owner offline, and keeps the {@link Roster} of owned creatures,
 * snapshotting each one when its chunk unloads.
 */
public final class Ownership {
    private Ownership() {}

    public static void register() {
        // Last, and told of the ones that were refused: a saved copy of a camp's guard is turned away as its chunk loads, and never leaves.
        NeoForge.EVENT_BUS.addListener(net.neoforged.bus.api.EventPriority.LOWEST, true, Ownership::joined);
        NeoForge.EVENT_BUS.addListener(Ownership::left);
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.server.ServerStartedEvent e) -> sweep(e.getServer()));
    }

    /** The rules' view of this server. */
    public static OwnershipRules.World world(MinecraftServer server) {
        return new OwnershipRules.World() {
            @Override
            public Set<UUID> speciesPlayers(UUID species) {
                return SpeciesRegistry.get(server).find(species).map(Species::owners).orElse(Set.of());
            }

            @Override
            public Optional<Settlement> settlement(UUID id) {
                return OwnershipData.get(server).settlement(id);
            }

            @Override
            public boolean playersAllied(UUID a, UUID b) {
                return Teams.allied(server, a, b);
            }
        };
    }

    /** Who owns a creature: its group owner if it has one, else the player who befriended it. */
    public static Optional<Owner> owner(CreatureEntity c) {
        if (c.groupOwner().isPresent()) return c.groupOwner();
        UUID p = c.getOwnerUUID();
        return c.isTame() && p != null ? Optional.of(Owner.player(p)) : Optional.empty();
    }

    /** May this player lead, feed, revive and edit the creature? Works for species and settlement members too. */
    public static boolean canCommand(Player player, CreatureEntity c) {
        if (c.isTame() && player.getUUID().equals(c.getOwnerUUID())) return true;
        MinecraftServer server = player.getServer();
        if (server == null || c.groupOwner().isEmpty()) return false;
        return OwnershipRules.canCommand(c.groupOwner().get(), player.getUUID(), world(server));
    }

    /** Same side through a shared species or settlement (team alliances are checked by {@link Teams}). */
    public static boolean allied(CreatureEntity c, Entity other) {
        MinecraftServer server = c.getServer();
        if (server == null) return false;
        Optional<Owner> mine = owner(c);
        if (mine.isEmpty() || !mine.get().isGroup()) return false;
        if (other instanceof CreatureEntity o) {
            Optional<Owner> theirs = owner(o);
            return theirs.isPresent() && OwnershipRules.allied(mine.get(), theirs.get(), world(server));
        }
        if (other instanceof Player p) return OwnershipRules.friendlyToPlayer(mine.get(), p.getUUID(), world(server));
        return false;
    }

    /** The player's species, if they have hatched one and it is in the registry. */
    public static Optional<UUID> speciesOf(ServerPlayer player) {
        return Forms.get(player).speciesId().filter(id -> SpeciesRegistry.get(player.server).find(id).isPresent());
    }

    /** Gives a creature to an owner. A player owner clears the group owner; group owners keep the leader. */
    public static void assign(CreatureEntity c, Owner owner) {
        if (owner.kind() == Owner.Kind.PLAYER) {
            c.setGroupOwner(null);
            c.setOwnerUUID(owner.id());
            c.setTame(true, true);
        } else {
            c.setGroupOwner(owner);
            if (!c.isTame()) c.setTame(true, true);
        }
        c.setPersistenceRequired();
        if (c.level() instanceof ServerLevel level) record(level, c, Roster.State.LOADED);
    }

    /** Founds a settlement for the player's species where they stand. */
    public static Optional<Settlement> found(ServerPlayer player, String name) {
        Optional<UUID> species = speciesOf(player);
        if (species.isEmpty()) return Optional.empty();
        OwnershipData d = OwnershipData.get(player.server);
        if (d.settlementNamed(name).isPresent()) return Optional.empty();
        var pos = player.blockPosition();
        Settlement s = new Settlement(UUID.randomUUID(), name, species.get(), Optional.of(player.getUUID()),
                player.level().dimension().location().toString(), pos.getX(), pos.getY(), pos.getZ());
        d.putSettlement(s);
        return Optional.of(s);
    }

    /** Every owned creature the player may lead, loaded or not. */
    public static List<Roster.Entry<CompoundTag>> controlledBy(ServerPlayer player) {
        var w = world(player.server);
        return OwnershipData.get(player.server).roster().all().stream()
                .filter(e -> OwnershipRules.canCommand(e.owner(), player.getUUID(), w)).toList();
    }

    // ---- roster upkeep -----------------------------------------------------------------------------------

    private static void joined(EntityJoinLevelEvent e) {
        if (!(e.getLevel() instanceof ServerLevel level) || !(e.getEntity() instanceof CreatureEntity c) || c.arenaCopy()) return;
        if (e.isCanceled()) refused(level.getServer(), c);
        else if (owner(c).isPresent()) record(level, c, Roster.State.LOADED);
    }

    /**
     * A creature the world would not take back: the folk of camps, cities and armies are made anew each time they show, and the copies saved
     * with their chunks are turned away. Such a one is nowhere, so its entry goes (the shared world, 31 Dec 2026: 7 more of one rival camp
     * every run). A player's own companion is never taken off here: its entry is how it is found and brought back.
     */
    private static void refused(MinecraftServer server, CreatureEntity c) {
        OwnershipData d = OwnershipData.get(server);
        if (d.roster().get(c.getUUID()).filter(en -> en.owner().kind() != Owner.Kind.PLAYER).isPresent()) d.removeMember(c.getUUID());
    }

    /**
     * As the server starts: every entry held for a rival tribe's camp is of a creature that is gone, or whose saved copy will be turned away
     * when its chunk loads, because a camp's folk are made anew whenever a player comes near. Entries of players, of their tribes and towns and
     * of anything else are left as they are. Returns how many went.
     */
    public static int sweep(MinecraftServer server) {
        OwnershipData d = OwnershipData.get(server);
        var rivals = dev.primordia.neoforge.tribe.RivalSavedData.get(server);
        var tribes = dev.primordia.neoforge.tribe.TribeSavedData.get(server);
        List<UUID> gone = d.roster().all().stream()
                .filter(en -> en.owner().kind() == Owner.Kind.SETTLEMENT && rivals.get(en.owner().id()).isPresent()
                        && d.settlement(en.owner().id()).isEmpty() && tribes.get(en.owner().id()).isEmpty())
                .map(Roster.Entry::entity).toList();
        gone.forEach(d::removeMember);
        return gone.size();
    }

    private static void left(EntityLeaveLevelEvent e) {
        if (!(e.getLevel() instanceof ServerLevel level) || !(e.getEntity() instanceof CreatureEntity c) || c.arenaCopy()) return;
        Entity.RemovalReason why = c.getRemovalReason();
        OwnershipData d = OwnershipData.get(level.getServer());
        if (owner(c).isEmpty()) return;
        if (why == null) { // its chunk sleeps: the game lets go of the creatures in it first, and gives the reason only afterwards, when nobody is told
            record(level, c, Roster.State.UNLOADED);
            return;
        }
        switch (why) {
            case KILLED, DISCARDED -> {
                d.removeMember(c.getUUID());
            }
            case UNLOADED_TO_CHUNK, UNLOADED_WITH_PLAYER -> record(level, c, Roster.State.UNLOADED);
            case CHANGED_DIMENSION -> { /* joins the new level next */ }
        }
    }

    /** Writes the creature's roster entry. Unloaded entries keep a full save so the creature can be rebuilt. */
    static void record(ServerLevel level, CreatureEntity c, Roster.State state) {
        Optional<Owner> owner = owner(c);
        if (owner.isEmpty()) return;
        OwnershipData d = OwnershipData.get(level.getServer());
        @Nullable CompoundTag data = null;
        if (state == Roster.State.UNLOADED) {
            CompoundTag t = new CompoundTag();
            if (c.save(t)) data = t;
        }
        d.putMember(new Roster.Entry<>(c.getUUID(), owner.get(), c.getName().getString(),
                level.dimension().location().toString(), c.getX(), c.getY(), c.getZ(), state, level.getGameTime(), data));
    }
}
