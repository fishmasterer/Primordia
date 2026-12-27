package dev.primordia.neoforge.voyage;

import dev.primordia.core.voyage.Planet;
import dev.primordia.core.voyage.SurveyRules;
import dev.primordia.core.voyage.ship.FindShelf;
import dev.primordia.core.voyage.ship.Rooms;
import dev.primordia.core.voyage.ship.Side;
import dev.primordia.core.voyage.ship.Trophies;
import dev.primordia.core.voyage.Empire;
import dev.primordia.core.faction.Stance;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.core.voyage.ShipRecord;
import dev.primordia.neoforge.faction.Relations;
import dev.primordia.neoforge.network.Net;
import dev.primordia.neoforge.util.ServerScoped;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.voyage.space.Globes;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Tells each player inside a ship what stands on its shelf of finds ({@link FindShelf}): once a second at most, and only when it has
 * changed. The worlds are those the ship's owner has landed on, which the game has always kept, so an old save's shelf is full at once.
 */
public final class Shelves {
    private Shelves() {}

    private record Told(int plot, FindShelf shelf, Trophies trophies) {}

    private static final ServerScoped<Map<UUID, Told>> told = ServerScoped.perPlayer(HashMap::new); // memory-only: told again

    static void register() {
        WorldClock.everyPlayer(20, p -> {
            int plot = Interiors.is(p.level()) ? Interiors.plotOf(p) : 0;
            Optional<ShipRecord> ship = plot <= 0 ? Optional.empty() : Interiors.record(p.server, plot);
            if (ship.isEmpty()) {
                if (told.get().remove(p.getUUID()) != null) {
                    Net.send(p, new VoyagePayloads.Shelf(0, FindShelf.EMPTY));
                    Net.send(p, new VoyagePayloads.Trophies(0, Trophies.NONE));
                }
                return;
            }
            Told now = new Told(plot, of(p.server, ship.get().owner(), plot), trophies(p.server, ship.get().owner(), plot)), was = told.get().put(p.getUUID(), now);
            boolean fresh = was == null || was.plot != plot;
            if (fresh || !was.shelf.equals(now.shelf)) Net.send(p, new VoyagePayloads.Shelf(plot, now.shelf));
            if (fresh || !was.trophies.equals(now.trophies)) Net.send(p, new VoyagePayloads.Trophies(plot, now.trophies));
        });
    }

    /** The shelf of a ship. A globe that is still being painted comes with a later telling. */
    public static FindShelf of(MinecraftServer server, UUID owner, int plot) {
        List<FindShelf.World> worlds = new ArrayList<>();
        ServerPlayer at = server.getPlayerList().getPlayer(owner);
        Globes.small(server, FindShelf.HOME, at).ifPresent(paint -> worlds.add(new FindShelf.World(FindShelf.HOME, "", paint)));
        for (String id : landed(server, owner)) {
            Optional<Planet> planet = Planets.get(id);
            if (planet.isPresent()) Globes.small(server, id, at).ifPresent(paint -> worlds.add(new FindShelf.World(id, planet.get().name(), paint)));
        }
        return new FindShelf(FindShelf.niches(new RoomView(Interiors.level(server), Rooms.corner(plot)), Interiors.shellOf(server, plot).all(Rooms.Piece.WALL), worlds.size()), worlds);
    }

    /** The pennants of the empires the owner's town is allied with, and the plates of the ships the owner beat. */
    public static Trophies trophies(MinecraftServer server, UUID owner, int plot) {
        List<Trophies.Thing> pennants = new ArrayList<>();
        RivalCities.townOf(server, owner).ifPresent(town -> new java.util.TreeMap<>(EmpireRealms.everyone(server)).forEach((id, e) -> {
            if (Relations.ledger(server).stance(dev.primordia.core.faction.Side.town(town.id()), Empire.side(id)) == Stance.ALLIED) pennants.add(new Trophies.Thing(true, e.name(), e.colour() & 0xFFFFFF, 0));
        }));
        List<Trophies.Thing> plates = Voyage.Data.get(server).beaten(owner);
        if (pennants.isEmpty() && plates.isEmpty()) return Trophies.NONE;
        return Trophies.of(new RoomView(Interiors.level(server), Rooms.corner(plot)), Interiors.shellOf(server, plot).all(Rooms.Piece.WALL), pennants, plates);
    }

    /** A player brought a ship down: its plate goes up in theirs. */
    static void beat(ServerPlayer by, ShipEntity ship, String empire) {
        Empire of = EmpireRealms.everyone(by.server).get(empire);
        Voyage.Data.get(by.server).addBeaten(by.getUUID(), new Trophies.Thing(false, ship.design().name(), of == null ? PIRATES : of.colour() & 0xFFFFFF, (int) WorldClock.day(by.server)));
    }

    /** The stud on a Corsair's plate. */
    private static final int PIRATES = 0x9A2A24;

    /** Which globe of a niche that opens to a side is looked at, or -1 for none. */
    public static int slot(Side side, BlockHitResult hit) {
        if (hit.getDirection() != RoomView.way(side)) return -1;
        Vec3 at = hit.getLocation().subtract(Vec3.atLowerCornerOf(hit.getBlockPos()));
        // Left as one looks at the wall is to the right of the way it looks.
        Direction left = hit.getDirection().getClockWise();
        double across = left.getAxis() == Direction.Axis.X ? at.x : at.z;
        return FindShelf.slot(left.getAxisDirection() == Direction.AxisDirection.POSITIVE ? 1 - across : across, at.y);
    }

    /** Whether a player used a globe: their client opens the Journal, and what they hold isn't put on the wall as well. */
    static boolean used(ServerPlayer p, BlockHitResult hit) {
        Told t = told.get().get(p.getUUID());
        if (t == null) return false;
        Rooms.Corner c = Rooms.corner(t.plot);
        for (int i = 0; i < t.shelf.niches().size(); i++) {
            FindShelf.Niche n = t.shelf.niches().get(i);
            if (!hit.getBlockPos().equals(new BlockPos(c.x() + n.at().x(), c.y() + n.at().y(), c.z() + n.at().z()))) continue;
            int slot = slot(n.side(), hit);
            return slot >= 0 && i * FindShelf.EACH + slot < t.shelf.worlds().size();
        }
        return false;
    }

    /** Writes a landing down, as standing on that world does. */
    public static void forTestsLanded(MinecraftServer server, UUID player, String planet) {
        Voyage.Data.get(server).addFirst(player, planet, SurveyRules.LANDED);
    }

    /** The worlds a player has landed on, in the order they were reached: the newest, where there are more than a shelf holds beside home. */
    static List<String> landed(MinecraftServer server, UUID player) {
        Voyage.Data d = Voyage.Data.get(server);
        List<String> all = d.planetsOf(player).stream().filter(id -> d.firsts(player, id).contains(SurveyRules.LANDED)).toList();
        return all.subList(Math.max(0, all.size() - (FindShelf.MOST - 1)), all.size());
    }

    /** For tests: the plates a player has, as they come back from a save. */
    public static List<Trophies.Thing> forTestsSavedPlates(MinecraftServer server, UUID player) {
        return Voyage.Data.load(Voyage.Data.get(server).save(new net.minecraft.nbt.CompoundTag(), server.registryAccess()), server.registryAccess()).beaten(player);
    }

    /** For tests: as if a player had brought that ship down for that empire's fleet, or a Corsair with none. */
    public static void forTestsBeat(ServerPlayer by, ShipEntity ship, String empire) {
        beat(by, ship, empire);
    }
}
