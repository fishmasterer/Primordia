package dev.primordia.neoforge.civ;

import dev.primordia.core.civ.CityPlan;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.TownBuilding;
import dev.primordia.core.civ.TownDraft;
import dev.primordia.core.civ.TownGardens;
import dev.primordia.core.civ.TownRoles;
import dev.primordia.core.civ.TownStreets;
import dev.primordia.core.civ.WardPlan;
import dev.primordia.core.sim.Resource;
import dev.primordia.core.ownership.Owner;
import dev.primordia.neoforge.money.Money;
import dev.primordia.neoforge.save.WorldCodecs;
import dev.primordia.neoforge.tribe.TribeSavedData;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import dev.primordia.neoforge.work.WorkData;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * What a town's wards are for ({@link WardPlan}), and the citizens who fill those left to them. They start on one building at a
 * time, pay from the stockpile and the town's fund, and save up when it would cut into the reserve. A draft that is being built
 * goes first.
 */
public final class TownWards {
    private TownWards() {}

    /** The citizens start nothing of their own while this many plans are open. */
    private static final int AT_ONCE = 2;
    /** How long they leave a ward alone that nothing can be put up in. */
    private static final int RETRY = 1200;

    /** Why a ward can't be filled just now, and when they look again. */
    private record Blocked(Component why, long until) {}

    private static final ServerScoped<Map<UUID, Map<CityPlan.Plot, Blocked>>> BLOCKED = ServerScoped.of(HashMap::new); // memory-only: they look again a minute later anyway

    /** What keeps the citizens from filling a ward, for the planner. */
    static Optional<Component> blocked(UUID town, CityPlan.Plot ward) {
        return Optional.ofNullable(BLOCKED.get().getOrDefault(town, Map.of()).get(ward)).map(Blocked::why);
    }

    public static WardPlan of(MinecraftServer server, UUID town) {
        return TownDrafts.Data.get(server).get().wards().getOrDefault(town, WardPlan.NONE);
    }

    /** Public for tests. */
    public static void set(MinecraftServer server, UUID town, WardPlan w) {
        if (w.equals(TownDrafts.Data.get(server).get().wards().get(town))) return;
        BLOCKED.get().remove(town);
        TownDrafts.Data.get(server).update(k -> new TownDrafts.Kept(k.towns(), w.equals(WardPlan.NONE) ? WorldCodecs.without(k.wards(), town) : WorldCodecs.with(k.wards(), town, w)));
    }

    /** Changes a town's wards: {@code paint purpose fill plot}, {@code clear plot}, {@code reserve n}
     * or {@code own on|off}. Returns what to tell the player, or null. */
    static Component change(ServerPlayer p, Town t, String[] a) {
        if (!Roles.may(p.server, t, p.getUUID(), TownRoles.Act.BUILD)) return Notify.text("civ.planner.no.not_you");
        WardPlan w = of(p.server, t.id());
        switch (a[0]) {
            case "paint" -> {
                Optional<WardPlan.Purpose> purpose = WardPlan.Purpose.byId(a[1]);
                if (purpose.isEmpty()) break;
                CityPlan.Plot plot = Planner.plot(a, 3);
                boolean fill = a[2].equals("fill");
                Optional<WardPlan.Ward> was = w.at(plot).filter(x -> x.purpose() == purpose.get());
                if (was.isEmpty()) WardLife.unsign(p.server, t, w, plot);
                w = w.with(plot, was.map(x -> x.fill(fill)).orElse(new WardPlan.Ward(purpose.get(), fill)));
            }
            case "clear" -> {
                WardLife.unsign(p.server, t, w, Planner.plot(a, 1));
                w = w.with(Planner.plot(a, 1), null);
            }
            case "own" -> w = w.own(a[1].equals("on"));
            case "reserve" -> w = w.reserve(Integer.parseInt(a[1]));
            default -> {}
        }
        set(p.server, t.id(), w);
        return null;
    }

    /** Somebody took a building away from a ward the citizens fill: they leave the ward alone, or they would put it straight back. */
    static void handsOff(MinecraftServer server, UUID town, CityPlan.Plot plot) {
        WardPlan w = of(server, town);
        w.at(plot).filter(WardPlan.Ward::fill).ifPresent(x -> set(server, town, w.with(plot, x.fill(false))));
        // One that is painted for nothing they might choose for homes again.
        if (w.own() && w.at(plot).isEmpty() && WardPlan.key(plot).filter(TownGardens::homes).isPresent()
                && TownSavedData.get(server).get(town).filter(t -> t.level() >= WardPlan.OWN_LEVEL).isPresent())
            set(server, town, w.with(plot, new WardPlan.Ward(WardPlan.Purpose.HOMES, false)));
    }

    static int citizens(MinecraftServer server, UUID town) {
        return TribeSavedData.get(server).get(town).map(dev.primordia.core.tribe.Tribe::population).orElse(0);
    }

    /** Looks at every town's wards once. */
    public static void tick(MinecraftServer server) {
        TownSavedData towns = TownSavedData.get(server);
        for (UUID id : List.copyOf(TownDrafts.Data.get(server).get().wards().keySet())) {
            Optional<Town> t = towns.get(id);
            if (t.isEmpty()) set(server, id, WardPlan.NONE);
            else WardLife.tick(server, t.get());
        }
        for (Town t : List.copyOf(towns.all())) {
            WardPlan w = of(server, t.id());
            if (chooses(t, w) || w.wards().values().stream().anyMatch(WardPlan.Ward::fill)) fill(server, t);
        }
    }

    /** Whether the citizens may start on an empty ward nobody painted. */
    private static boolean chooses(Town t, WardPlan w) {
        return w.own() && t.level() >= WardPlan.OWN_LEVEL && TownRefits.on();
    }

    private static void fill(MinecraftServer server, Town t) {
        TownDraft draft = TownDrafts.of(server, t.id());
        int rings = Towns.size(server, t).rings;
        if (draft.building() && draft.next(rings).isPresent()) return;
        if (WorkData.get(server).board().open(Owner.settlement(t.id())).size() >= AT_ONCE) return;
        ServerLevel level = TownDrafts.level(server, t);
        if (level == null) return;
        TownSavedData data = TownSavedData.get(server);
        WardPlan wards = of(server, t.id());
        long materials = data.ledger(t.id()).amount(Resource.MATERIALS) - wards.reserve();
        int money = Money.fund(server, t.id()) - wards.reserve() * WardPlan.MONEY, citizens = citizens(server, t.id());
        BlockPos hall = Towns.hallOf(t);
        Set<CityPlan.Plot> taken = new HashSet<>();
        for (TownDraft.Entry e : draft.entries()) taken.addAll(e.plots());
        Map<CityPlan.Plot, Blocked> blocked = BLOCKED.get().computeIfAbsent(t.id(), k -> new HashMap<>());
        long now = server.overworld().getGameTime();
        blocked.values().removeIf(b -> now >= b.until());
        for (CityPlan.Plot ward : blocked.keySet()) taken.addAll(ward.ward().orElseThrow());
        while (true) {
            Optional<TownDraft.Entry> next = wards.next(data.buildings(t.id()), taken, rings, citizens);
            CityPlan.Plot chosen = null;
            if (next.isEmpty()) { // no painted ward needs them: homes in an empty one, once there is plenty
                Set<CityPlan.Plot> used = new HashSet<>(taken);
                for (TownBuilding.Placed b : data.buildings(t.id())) used.addAll(b.plots());
                int more = wards.reserve() * (WardPlan.OWN_RESERVE - 1);
                if (!chooses(t, wards) || TownBuilding.HOUSE.materials + more > materials) return;
                Optional<CityPlan.Plot> k = wards.choose(used, rings, t.level());
                if (k.isEmpty()) return;
                chosen = k.get();
                next = Optional.of(new TownDraft.Entry(TownBuilding.HOUSE, chosen, false));
            }
            TownBuilding kind = next.get().kind();
            CityPlan.Plot p = next.get().plot();
            if (kind.materials > materials || kind.money() > 0 && kind.money() > money) return; // they save up, as the planner says
            BlockPos middle = new BlockPos(hall.getX() + p.minX() + CityPlan.PLOT / 2, hall.getY(), hall.getZ() + p.minZ() + CityPlan.PLOT / 2);
            Optional<Component> no = !level.hasChunkAt(middle) ? Optional.of(Notify.text("civ.draft.far"))
                    : !wild(level, middle) ? Optional.of(Notify.text("civ.draft.blocked", kind.displayName)) : TownBuildings.raise(server, level, t, next.get(), true);
            if (no.isEmpty()) {
                if (chosen != null) {
                    set(server, t.id(), wards.with(chosen, new WardPlan.Ward(WardPlan.Purpose.HOMES, true)));
                    ServerPlayer leader = server.getPlayerList().getPlayer(t.leader());
                    if (leader != null) Notify.event(leader, "town", "civ.town_wards.chosen", t.name());
                }
                return;
            }
            CityPlan.Plot ward = WardPlan.key(p).orElseThrow();
            blocked.put(ward, new Blocked(no.get(), now + RETRY));
            taken.addAll(ward.ward().orElseThrow()); // on to the next ward
        }
    }

    /** Whether the top of the land is as nature left it, or a field. A leader may build on a floor or a roof somebody laid; the citizens don't by themselves. */
    private static boolean wild(ServerLevel level, BlockPos at) {
        return TownStreetLayer.survey(level, at.getX(), at.getZ(), at.getY()).filter(c -> TownStreets.natural(c.id()) || c.id().equals("minecraft:farmland")).isPresent();
    }
}
