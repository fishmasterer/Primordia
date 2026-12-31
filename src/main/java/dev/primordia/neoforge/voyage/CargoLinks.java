package dev.primordia.neoforge.voyage;

import dev.primordia.core.voyage.CargoLink;
import dev.primordia.core.voyage.ColonyRules;
import dev.primordia.core.voyage.Outpost;
import dev.primordia.neoforge.civ.TownTrade;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.work.Building;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Cargo links between a town's colonies and its home, in the world (rules in {@link CargoLink}): barrels within
 * {@link ColonyRules#HOME_CHESTS} blocks of the Outpost block send, chests there take what comes.
 */
final class CargoLinks {
    private CargoLinks() {}

    static CargoLink of(MinecraftServer server, Outpost o) {
        return Voyage.Data.get(server).cargo(o.town(), o.key());
    }

    /** A colony's name where a town may have two on one planet. */
    static String name(Outpost o) {
        return Climates.name(o.planet()) + (o.number() > 1 ? " " + o.number() : "");
    }

    /** While the colony is loaded: its barrels are packed for the next dawn, and what came is put in its chests. */
    static void tick(ServerLevel level, Outpost o) {
        tick(level, o.town(), o.key(), Outposts.pos(o), CargoLink.hold(o));
    }

    /** The same for the barrels by a town's Launch Pad, which send to the one colony chosen. */
    static void homeTick(MinecraftServer server) {
        Voyage.Data d = Voyage.Data.get(server);
        for (UUID town : d.allOutposts().stream().map(Outpost::town).distinct().toList()) {
            if (d.cargo(town, CargoLink.HOME).empty()) continue;
            d.pad(town).ifPresent(site -> {
                ServerLevel home = Outposts.level(server, site.dim());
                if (home != null && home.isLoaded(site.pos())) tick(home, town, CargoLink.HOME, site.pos(), CargoLink.LOAD * homeLoads(server, town));
            });
        }
    }

    private static int homeLoads(MinecraftServer server, UUID town) {
        return CargoLink.homeLoads(dev.primordia.neoforge.civ.TownSavedData.get(server).get(town).map(t -> RivalCities.held(server, t)).orElse(0));
    }

    /** Whether home sends to a colony at all: then the barrels there are for that, and what comes home goes in the chests. */
    static boolean homeSends(MinecraftServer server, UUID town) {
        return Voyage.Data.get(server).cargo(town, CargoLink.HOME).linked();
    }

    /** Has home send to this colony, or to none if it did. */
    static boolean fromHome(MinecraftServer server, Outpost o, boolean on) {
        Voyage.Data d = Voyage.Data.get(server);
        CargoLink link = d.cargo(o.town(), CargoLink.HOME);
        if (d.pad(o.town()).isEmpty() || on == link.to().equals(o.key())) return false;
        d.putCargo(o.town(), CargoLink.HOME, link.withTo(on ? o.key() : ""));
        return true;
    }

    /** A dawn at the colony home sends to: a shipment sets out and is here. */
    static void homeDawn(MinecraftServer server, Outpost o) {
        Voyage.Data d = Voyage.Data.get(server);
        CargoLink link = d.cargo(o.town(), CargoLink.HOME);
        if (!link.to().equals(o.key()) || link.out().isEmpty()) return;
        CargoLink.Sent sent = link.send(homeLoads(server, o.town()), CargoLink.ARRIVALS - CargoLink.count(of(server, o).in()));
        if (sent.lots() == 0) return;
        d.putCargo(o.town(), CargoLink.HOME, sent.left());
        d.putCargo(o.town(), o.key(), of(server, o).arrive(sent.items()));
        Outposts.town(server, o).ifPresent(t -> Notify.chatAll(server, RivalCities.members(server, t), Notify.Tone.NEWS,
                "voyage.outpost.cargo_from_home", CargoLink.count(sent.items()), name(o)));
    }

    private static void tick(ServerLevel level, UUID town, String key, net.minecraft.core.BlockPos at, int hold) {
        CargoLink was = Voyage.Data.get(level.getServer()).cargo(town, key), link = was;
        if (link.empty()) return;
        List<Container> all = Building.containers(level, at, ColonyRules.HOME_CHESTS);
        if (link.linked()) {
            int room = hold - CargoLink.count(link.out());
            for (Container c : all) {
                if (!(c instanceof BarrelBlockEntity)) continue;
                for (int i = 0; i < c.getContainerSize() && room > 0; i++) {
                    ItemStack s = c.getItem(i);
                    if (!goes(s)) continue;
                    int n = Math.min(room, s.getCount());
                    link = link.pack(BuiltInRegistries.ITEM.getKey(s.getItem()).toString(), n);
                    s.shrink(n);
                    c.setChanged();
                    room -= n;
                }
            }
        }
        List<Container> chests = all.stream().filter(c -> !(c instanceof BarrelBlockEntity)).toList();
        for (var e : link.in().entrySet())
            for (int left = e.getValue(); left > 0; ) {
                int n = Math.min(left, CargoLink.LOAD);
                if (!TownTrade.put(chests, e.getKey(), n)) break;
                link = link.unload(e.getKey(), n);
                left -= n;
            }
        if (!link.equals(was)) Voyage.Data.get(level.getServer()).putCargo(town, key, link);
    }

    /**
     * Whether an item can be packed. It is kept by its kind alone, so one that is worn, named, enchanted or filled stays in
     * the barrel. Spice stays too: a route of its own sells it, and what is carried off by hand goes in a ship.
     */
    static boolean goes(ItemStack s) {
        return !s.isEmpty() && s.getComponentsPatch().isEmpty() && Empires.spiceOf(s).isEmpty();
    }

    /** Sends one dawn's cargo, with room for so many lots on the route. Returns the lots it took. */
    static int dawn(MinecraftServer server, Outpost o, int lots) {
        Voyage.Data d = Voyage.Data.get(server);
        CargoLink link = of(server, o);
        if (!link.linked() || link.out().isEmpty()) return 0;
        boolean home = link.to().equals(CargoLink.HOME);
        Outpost to = home ? null : d.outposts(o.town()).get(link.to());
        if (!home && to == null) return 0;
        int held = CargoLink.count(home ? d.depot(o.town()) : of(server, to).in());
        CargoLink.Sent sent = link.send(lots, (home ? Outposts.DEPOT_CAP : CargoLink.ARRIVALS) - held);
        if (sent.lots() == 0) return 0;
        d.putCargo(o.town(), o.key(), sent.left());
        if (home) sent.items().forEach((item, n) -> d.addDepot(o.town(), item, n));
        else d.putCargo(o.town(), to.key(), of(server, to).arrive(sent.items()));
        Outposts.town(server, o).ifPresent(t -> Notify.chatAll(server, RivalCities.members(server, t), Notify.Tone.NEWS,
                home ? "voyage.outpost.cargo_home" : "voyage.outpost.cargo_sent", name(o), CargoLink.count(sent.items()), home ? "" : name(to)));
        return sent.lots();
    }

    /** Points a colony's link at another of its town's colonies, home, or nowhere for "". False for anywhere else. */
    static boolean link(MinecraftServer server, Outpost o, String to) {
        Voyage.Data d = Voyage.Data.get(server);
        if (!to.isEmpty() && !to.equals(CargoLink.HOME) && (to.equals(o.key()) || !d.outposts(o.town()).containsKey(to))) return false;
        d.putCargo(o.town(), o.key(), of(server, o).withTo(to));
        return true;
    }

    /** A colony is gone: what its link held goes to the town's pad, and links to it are taken up. */
    static void gone(Voyage.Data d, UUID town, String key) {
        CargoLink link = d.cargo(town, key);
        link.out().forEach((item, n) -> d.addDepot(town, item, n));
        link.in().forEach((item, n) -> d.addDepot(town, item, n));
        d.putCargo(town, key, CargoLink.NONE);
        for (String other : List.copyOf(d.outposts(town).keySet()))
            if (d.cargo(town, other).to().equals(key)) d.putCargo(town, other, d.cargo(town, other).withTo(""));
        CargoLink home = d.cargo(town, CargoLink.HOME);
        if (!home.to().equals(key)) return;
        home.out().forEach((item, n) -> d.addDepot(town, item, n));
        home.in().forEach((item, n) -> d.addDepot(town, item, n));
        d.putCargo(town, CargoLink.HOME, CargoLink.NONE);
    }

    /** What the Send goods page shows. */
    static CompoundTag screen(MinecraftServer server, Outpost o) {
        CargoLink link = of(server, o);
        CompoundTag t = new CompoundTag();
        t.putString("To", link.to());
        t.putInt("Packed", CargoLink.count(link.out()));
        t.putInt("Hold", CargoLink.hold(o));
        t.putInt("Arrived", CargoLink.count(link.in()));
        ListTag places = new ListTag(), from = new ListTag();
        for (Outpost q : Voyage.Data.get(server).outposts(o.town()).values()) {
            if (q.key().equals(o.key())) continue;
            CompoundTag e = new CompoundTag();
            e.putString("Key", q.key());
            e.putString("Name", name(q));
            e.putString("World", GiftedWorlds.of(server, q.planet()).map(w -> w.id).orElse(""));
            places.add(e);
            if (of(server, q).to().equals(o.key())) from.add(StringTag.valueOf(name(q)));
        }
        t.putString("World", GiftedWorlds.of(server, o.planet()).map(w -> w.id).orElse(""));
        t.put("Places", places);
        CargoLink home = Voyage.Data.get(server).cargo(o.town(), CargoLink.HOME);
        t.putBoolean("FromHome", home.to().equals(o.key()));
        t.putInt("HomePacked", CargoLink.count(home.out()));
        t.putInt("HomeHold", CargoLink.LOAD * homeLoads(server, o.town()));
        t.put("From", from);
        return t;
    }

    // ---- saving ---------------------------------------------------------------------------------------------------

    static CompoundTag write(Map<String, CargoLink> all) {
        CompoundTag t = new CompoundTag();
        all.forEach((k, link) -> {
            CompoundTag e = new CompoundTag();
            e.putString("To", link.to());
            e.put("Out", items(link.out()));
            e.put("In", items(link.in()));
            t.put(k, e);
        });
        return t;
    }

    static void read(CompoundTag t, Map<String, CargoLink> into) {
        for (String k : t.getAllKeys()) {
            CompoundTag e = t.getCompound(k);
            into.put(k, new CargoLink(e.getString("To"), items(e.getCompound("Out")), items(e.getCompound("In"))));
        }
    }

    private static CompoundTag items(Map<String, Integer> m) {
        CompoundTag t = new CompoundTag();
        m.forEach(t::putInt);
        return t;
    }

    private static Map<String, Integer> items(CompoundTag t) {
        Map<String, Integer> m = new java.util.LinkedHashMap<>();
        for (String k : t.getAllKeys()) m.put(k, t.getInt(k));
        return m;
    }
}
