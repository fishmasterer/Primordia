package dev.primordia.neoforge.voyage;

import dev.primordia.core.voyage.Hazard;
import dev.primordia.core.voyage.Planet;
import dev.primordia.core.voyage.SurveyRules;
import dev.primordia.core.voyage.ship.PowerSystem;
import dev.primordia.core.voyage.ship.RoomKind;
import dev.primordia.core.voyage.ship.ShipBoards;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.form.Forms;
import dev.primordia.neoforge.network.Net;
import dev.primordia.neoforge.util.ServerScoped;
import dev.primordia.neoforge.voyage.space.Deep;
import dev.primordia.neoforge.worldgen.PlanetLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Tells each player inside a ship what its room screens show ({@link ShipBoards}): only those inside, once a second at most and only
 * when it has changed from what they were last shown. It also notes the worlds the ship has been at.
 */
public final class Boards {
    private Boards() {}

    /** What each player was shown last, and the species of the world their ship is at, which take a while to work out. */
    private static final ServerScoped<Map<UUID, ShipBoards>> shown = ServerScoped.perPlayer(HashMap::new); // memory-only: shown again
    private static final ServerScoped<Map<String, Map<String, String>>> life = ServerScoped.of(HashMap::new); // memory-only: worked out again

    static void register() {
        WorldClock.everyPlayer(20, p -> {
            if (p.getVehicle() instanceof ShipEntity s) ShipTools.record(s).filter(r -> r.plot() > 0).ifPresent(r -> note(s, r.plot()));
            int plot = Interiors.is(p.level()) ? Interiors.plotOf(p) : 0;
            ShipEntity ship = plot <= 0 ? null : Interiors.body(p.server, plot).orElse(null);
            if (ship == null) {
                // Someone who went over to a prize, which has no screens of ours, isn't left with their own ship's.
                if (shown.get().remove(p.getUUID()) != null) Net.send(p, new VoyagePayloads.Boards(ShipBoards.EMPTY));
                return;
            }
            note(ship, plot);
            ShipBoards now = of(p, ship, plot);
            if (!now.equals(shown.get().put(p.getUUID(), now))) Net.send(p, new VoyagePayloads.Boards(now));
        });
        WorldClock.every(1200, server -> life.get().clear()); // a sickness may have taken a species
    }

    /** Brings one player's screens up to date at once, for a view that opens on them. */
    static void now(ServerPlayer p, ShipEntity ship, int plot) {
        ShipBoards now = of(p, ship, plot);
        shown.get().put(p.getUUID(), now);
        Net.send(p, new VoyagePayloads.Boards(now));
    }

    /** Writes down the world a ship is at, once for each time it gets there. */
    private static void note(ShipEntity ship, int plot) {
        if (Deep.is(ship.level())) return;
        Voyage.Data d = Voyage.Data.get(ship.getServer());
        ServerLevel in = (ServerLevel) ship.level();
        int sky = in instanceof PlanetLevel planet ? dev.primordia.core.galaxy.PlanetSky.of(planet.recipe()).sky() : in.getBiome(BlockPos.containing(ship.position())).value().getSkyColor();
        if (d.rooms(plot).arrived(Interiors.placeOf(ship), sky, day(ship))) d.setDirty();
    }

    private static int day(ShipEntity ship) {
        return (int) (ship.getServer().overworld().getDayTime() / 24000);
    }

    /** What the screens show a player inside a ship. */
    public static ShipBoards of(ServerPlayer p, ShipEntity ship, int plot) {
        Optional<Planet> planet = Planets.at(ship.level());
        boolean space = Deep.is(ship.level());
        List<ShipBoards.Danger> dangers = new ArrayList<>();
        Set<String> body = Forms.abilities(p);
        Set<Hazard> worn = Planets.worn(p);
        if (space) dangers.add(new ShipBoards.Danger(Hazard.NO_AIR.id, false));
        else planet.ifPresent(x -> x.hazardList().forEach(h -> dangers.add(new ShipBoards.Danger(h.id, h.resist(body, worn) >= 1))));

        List<net.minecraft.world.item.ItemStack> hold = new ArrayList<>();
        for (int i = 0; i < Math.min(ship.itemSlots(), ship.bay().getContainerSize()); i++) hold.add(ship.bay().getItem(i));

        int found = 0, all = 0;
        List<String> names = new ArrayList<>();
        if (ship.stats().has(RoomKind.LAB) && planet.isPresent()) {
            String dim = ship.level().dimension().location().toString();
            Map<String, String> species = life.get().computeIfAbsent(dim, k -> {
                Map<String, String> out = new java.util.LinkedHashMap<>();
                PlanetLife.species((ServerLevel) ship.level(), planet.get()).forEach(g -> out.put(g.id().toString(), g.name()));
                return out;
            });
            Set<String> firsts = Planets.entryAt(ship.level()).map(e -> PlanetLife.firsts(p, e.getKey())).orElse(Set.of());
            all = species.size();
            for (var e : species.entrySet()) if (firsts.contains(SurveyRules.SPECIES + e.getKey())) {
                found++;
                names.add(e.getValue());
            }
        }

        List<ShipBoards.Health> crew = new ArrayList<>();
        if (ship.stats().has(RoomKind.SICK_BAY)) {
            List<LivingEntity> aboard = new ArrayList<>(p.serverLevel().getEntitiesOfClass(LivingEntity.class, Interiors.bounds(plot),
                    c -> !c.isSpectator() && !Interiors.mate(c) && !(c instanceof net.minecraft.world.entity.monster.Enemy) && !(c instanceof net.minecraft.world.entity.decoration.ArmorStand)));
            ship.getPassengers().forEach(e -> {
                if (e instanceof Player r && !r.isSpectator()) aboard.add(r);
            });
            for (LivingEntity e : aboard) crew.add(new ShipBoards.Health(e.getName().getString(), Math.round(100 * e.getHealth() / Math.max(1, e.getMaxHealth()))));
        }

        boolean engines = ship.stats().has(RoomKind.ENGINE_ROOM);
        List<Integer> knocked = new ArrayList<>();
        for (PowerSystem s : PowerSystem.values()) knocked.add(ship.knocked(s));
        RoomStore kept = Voyage.Data.get(p.server).rooms(plot);
        Optional<String> to = dev.primordia.neoforge.voyage.space.Warps.bound(ship).or(() -> Deep.bound(ship, ship.getControllingPassenger() instanceof ServerPlayer pilot ? pilot : p));
        return new ShipBoards(Interiors.placeOf(ship), space, dangers, LarderShown.shelf(hold), kept.journey(), Math.max(1, day(ship) - kept.since() + 1), found, all, names, crew, knocked,
                engines ? ShipBoards.plan(ship.design()) : List.of(), to.isPresent(), to.orElse(""));
    }
}
