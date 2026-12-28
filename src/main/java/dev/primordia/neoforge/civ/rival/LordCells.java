package dev.primordia.neoforge.civ.rival;

import dev.primordia.core.civ.CityDress;
import dev.primordia.core.civ.CityGrid;
import dev.primordia.core.civ.CitySize;
import dev.primordia.core.civ.CityWards;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.roam.CaptiveLord;
import dev.primordia.neoforge.civ.war.LordCaptives;
import dev.primordia.neoforge.civ.war.Roamers;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.network.CityTalkPayload;
import dev.primordia.neoforge.species.SpeciesRegistry;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * The leaders a town holds ({@link LordCaptives}), in the cells of a jail (docs/city-folk.md): that of the first of its cities to have one.
 * They are talked to through the bars, and ransomed or let go there, at its jailer, or at a jailer of their own side.
 */
final class LordCells {
    private LordCells() {}

    /** The role of one in a cell, before the id of the city they lead. */
    static final String CELL = "cell:";

    /** Where a prisoner stands in each cell of a city's jail, if it has one. */
    private static List<BlockPos> cells(MinecraftServer server, RivalCity c) {
        CitySize stands = RivalCityWorld.builtSize(RivalCityData.get(server).shown(c.id())).orElse(CitySize.VILLAGE);
        if (!c.placed() || c.castle() || stands == CitySize.VILLAGE) return List.of();
        CitySize size = CityLooks.old(c, stands);
        for (CityGrid.Ward w : CityGrid.WARDS) {
            List<int[]> in = CityWards.cells(CityLooks.look(server, c, CityDress.pieceOf(w)), size, w, CityPlanning.shown(server, c.id()));
            if (!in.isEmpty()) return in.stream().map(o -> new BlockPos(c.x() + o[0], c.y() + o[1], c.z() + o[2])).toList();
        }
        return List.of();
    }

    /** Those in this city's cells now. */
    private static List<CaptiveLord> in(MinecraftServer server, RivalCity c) {
        UUID holder = RivalCities.holder(server, c.id()).orElse(null);
        if (holder == null) return List.of();
        List<CaptiveLord> held = LordCaptives.held(server, holder);
        if (held.isEmpty()) return List.of();
        RivalCityData data = RivalCityData.get(server);
        boolean here = data.citiesOf(holder).stream().sorted().filter(id -> data.get(id).filter(x -> !cells(server, x).isEmpty()).isPresent()).findFirst().filter(c.id()::equals).isPresent();
        return here ? held : List.of();
    }

    static void show(ServerLevel level, RivalCity c, List<UUID> list) {
        MinecraftServer server = level.getServer();
        List<CaptiveLord> in = in(server, c);
        Set<UUID> there = new HashSet<>();
        Set<BlockPos> taken = new HashSet<>();
        for (UUID id : List.copyOf(list)) {
            if (!(RivalCityWorld.find(server, id) instanceof CreatureEntity e)) continue;
            UUID of = of(e).orElse(null);
            if (of == null) continue;
            if (in.stream().noneMatch(x -> x.city().equals(of)) || !there.add(of)) RivalCityWorld.send(server, c.id(), e);
            else if (e.hasRestriction()) taken.add(e.getRestrictCenter());
        }
        if (there.size() >= in.size()) return;
        List<BlockPos> free = new ArrayList<>(cells(server, c));
        free.removeAll(taken);
        for (CaptiveLord x : in) {
            if (there.contains(x.city())) continue;
            if (free.isEmpty()) return;
            BlockPos at = free.removeFirst();
            CreatureEntity e = RivalCityWorld.spawn(level, c, CELL + x.city(), at);
            if (e == null) return;
            dev.primordia.neoforge.civ.war.Clans.home(server, x.city()).flatMap(o -> SpeciesRegistry.get(server).find(o.species())).ifPresent(s -> e.setGenome(s.body()));
            Roamers.dress(server, x.city(), e);
            e.setCustomName(Roamers.leader(server, x.city()));
            e.setCustomNameVisible(true);
            e.restrictTo(at, 1);
        }
    }

    private static Optional<UUID> of(Entity e) {
        String role = e.getPersistentData().getString(RivalCityWorld.TAG_ROLE);
        return role.startsWith(CELL) ? Optional.of(UUID.fromString(role.substring(CELL.length()))) : Optional.empty();
    }

    // ---- the talk --------------------------------------------------------------------------------------------------------

    /** Whom a jailer of this city can settle about with a town: all it holds where the city is the town's, else those of the city's own side. */
    static List<CaptiveLord> settles(MinecraftServer server, RivalCity c, Town t) {
        return RivalCities.holder(server, c.id()).filter(t.id()::equals).isPresent() ? LordCaptives.held(server, t.id()) : WarTalk.theirs(server, c, t);
    }

    /** A prisoner's own page. */
    static void use(ServerPlayer p, Entity e) {
        page(p, e, "civ.cell.said");
    }

    private static void page(ServerPlayer p, Entity e, String said) {
        UUID of = of(e).orElse(null);
        RivalCity c = RivalCityWorld.cityOf(e).flatMap(id -> RivalCityData.get(p.server).get(id)).orElse(null);
        CaptiveLord held = of == null ? null : LordCaptives.of(p.server, of).orElse(null);
        if (c == null || held == null || e.distanceTo(p) > CityTalk.REACH || RivalCityWorld.shut(p, c.id())) return;
        if (e instanceof CreatureEntity body) body.getLookControl().setLookAt(p);
        Town t = RivalCities.townOf(p.server, p.getUUID()).filter(x -> x.id().equals(held.holder())).orElse(null);
        CityTalk.folk(p, c, e, Roamers.leader(p.server, of), Notify.text(t == null ? "civ.cell.said.other" : said), List.of(), t == null ? List.<CityTalkPayload.Action>of() : WarTalk.captives(p, t, List.of(held)), Optional.empty());
    }

    /** A button of a prisoner's page. False when this is nobody in a cell. */
    static boolean act(ServerPlayer p, Entity e, String action) {
        UUID of = of(e).orElse(null);
        if (of == null) return false;
        CaptiveLord held = LordCaptives.of(p.server, of).orElse(null);
        Town t = held == null ? null : RivalCities.townOf(p.server, p.getUUID()).filter(x -> x.id().equals(held.holder())).orElse(null);
        if (t == null || RivalCityWorld.cityOf(e).filter(c -> !RivalCityWorld.shut(p, c)).isEmpty()) return true;
        Component who = Roamers.leader(p.server, of);
        if (WarTalk.settle(p, t, action, List.of(held)).isEmpty()) return true;
        RivalCityWorld.cityOf(e).flatMap(id -> RivalCityData.get(p.server).get(id)).ifPresent(c -> {
            CityTalk.folk(p, c, e, who, Notify.text("civ.cell.said.free"), List.of(), List.of(), Optional.empty());
            if (e.level() instanceof ServerLevel && e instanceof CreatureEntity body) RivalCityWorld.send(p.server, c.id(), body);
        });
        return true;
    }
}
