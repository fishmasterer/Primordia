package dev.primordia.neoforge.voyage;

import dev.primordia.core.civ.Town;
import dev.primordia.core.galaxy.Star;
import dev.primordia.core.voyage.Empire;
import dev.primordia.core.voyage.Ledger;
import dev.primordia.core.voyage.Outpost;
import dev.primordia.core.voyage.Spice;
import dev.primordia.neoforge.clock.WorldClock;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * The Chart room's Ledger and Job slate on the server ({@link Ledger}). A line is written when a player opens a post's
 * screen at the post, or a colony's at the colony, and at no other time; it is read only at a Chart table, where the
 * Job slate also lists the jobs the towns of everyone aboard hold. Nothing here buys, sells, collects or sets a route.
 */
public final class Ledgers {
    private Ledgers() {}

    /** The most lines the Job slate sends, however many towns are aboard. */
    static final int SLATE_ROWS = 64;

    public static Ledger of(ServerPlayer p) {
        return Voyage.Data.get(p.server).ledgers.getOrDefault(p.getUUID(), Ledger.EMPTY);
    }

    private static void seen(ServerPlayer p, Ledger.Line line) {
        Voyage.Data d = Voyage.Data.get(p.server);
        d.ledgers.put(p.getUUID(), of(p).seen(line));
        d.setDirty();
    }

    /** A post's screen opened there: what it buys, what it sells, what it holds, today. */
    static void post(ServerPlayer p, UUID town, String place) {
        Map<String, Integer> buys = new LinkedHashMap<>();
        for (Spice s : Spice.values()) if (Empires.wants(p.server, place).contains(s)) buys.put(s.id, Empires.pays(p.server, town, place, s));
        String name = place.startsWith(Galaxies.STAR) ? EmpireRealms.starOf(p.server, place).map(Star::name).orElse(place) : Climates.name(place);
        String empire = Empires.postEmpire(p.server, place).flatMap(Empires::get).map(Empire::name).orElse("");
        Spice sells = Empires.nativeSpice(p.server, place).orElse(null);
        seen(p, new Ledger.Line("post:" + place, empire.isEmpty() ? name : name + " (" + empire + ")", WorldClock.day(p.server), false, buys,
                sells == null ? "" : sells.id, sells == null ? 0 : Empires.asks(p.server, town, place).orElse(0), sells == null ? 0 : Empires.stockLeft(p.server, town, place)));
    }

    /** A colony's screen opened there: the spice it makes and how much is stored. */
    static void colony(ServerPlayer p, Outpost o) {
        Spice s = Climates.spice(p.server, o.planet()).orElse(null);
        seen(p, new Ledger.Line("colony:" + o.key(), Climates.name(o.planet()), WorldClock.day(p.server), true, Map.of(),
                s == null ? "" : s.id, 0, s == null ? 0 : Empires.stored(p.server, o.town(), o.key())));
    }

    // ---- the Chart table ---------------------------------------------------------------------------------------

    /** The Ledger as the chart table shows it, newest first, with how many days ago each line was written. */
    static ListTag rows(ServerPlayer p) {
        long today = WorldClock.day(p.server);
        ListTag out = new ListTag();
        for (Ledger.Line l : of(p).lines()) {
            CompoundTag t = new CompoundTag();
            t.putString("Name", l.name());
            t.putLong("Ago", Ledger.ago(today, l));
            t.putBoolean("Colony", l.colony());
            CompoundTag buys = new CompoundTag();
            l.buys().forEach(buys::putInt);
            t.put("Buys", buys);
            t.putString("Sells", l.sells());
            t.putInt("Price", l.price());
            t.putInt("Stock", l.stock());
            out.add(t);
        }
        return out;
    }

    /** The Job slate: the open jobs of the towns of everyone aboard, each with who gave it. */
    static ListTag slate(ServerPlayer p, ShipEntity ship) {
        Set<Town> towns = new LinkedHashSet<>();
        Voyage.town(p).ifPresent(towns::add);
        for (Entity e : ship.getPassengers()) if (e instanceof ServerPlayer sp) Voyage.town(sp).ifPresent(towns::add);
        int plot = Interiors.plotOf(p);
        if (plot > 0) for (ServerPlayer sp : p.server.getPlayerList().getPlayers()) if (Interiors.plotOf(sp) == plot) Voyage.town(sp).ifPresent(towns::add);
        ListTag out = new ListTag();
        UUID own = Voyage.town(p).map(Town::id).orElse(null);
        Set<UUID> done = new LinkedHashSet<>();
        for (Town town : towns) {
            if (!done.add(town.id())) continue;
            for (String giver : EmpireRealms.realms(p.server).keySet()) {
                for (Tag t : Jobs.peek(p, town.id(), giver, town.id().equals(own))) {
                    if (out.size() >= SLATE_ROWS) return out;
                    CompoundTag row = (CompoundTag) t;
                    row.putString("Giver", Empires.get(giver).map(Empire::name).orElse(giver));
                    row.putString("Town", town.name());
                    out.add(row);
                }
            }
        }
        return out;
    }

    // ---- saving -----------------------------------------------------------------------------------------------

    static CompoundTag write(Ledger l) {
        CompoundTag t = new CompoundTag();
        ListTag lines = new ListTag();
        for (Ledger.Line x : l.lines()) {
            CompoundTag e = new CompoundTag();
            e.putString("Place", x.place());
            e.putString("Name", x.name());
            e.putLong("Day", x.day());
            e.putBoolean("Colony", x.colony());
            CompoundTag buys = new CompoundTag();
            x.buys().forEach(buys::putInt);
            e.put("Buys", buys);
            e.putString("Sells", x.sells());
            e.putInt("Price", x.price());
            e.putInt("Stock", x.stock());
            lines.add(e);
        }
        t.put("Lines", lines);
        return t;
    }

    static Ledger read(CompoundTag t) {
        java.util.List<Ledger.Line> lines = new java.util.ArrayList<>();
        for (Tag x : t.getList("Lines", Tag.TAG_COMPOUND)) {
            CompoundTag e = (CompoundTag) x;
            if (e.getString("Place").isEmpty()) continue;
            Map<String, Integer> buys = new LinkedHashMap<>();
            CompoundTag b = e.getCompound("Buys");
            for (String k : b.getAllKeys()) buys.put(k, b.getInt(k));
            lines.add(new Ledger.Line(e.getString("Place"), e.getString("Name"), e.getLong("Day"), e.getBoolean("Colony"), buys, e.getString("Sells"), e.getInt("Price"), e.getInt("Stock")));
        }
        return new Ledger(lines);
    }

    // ---- for tests --------------------------------------------------------------------------------------------

    public static void forTestsForget(ServerPlayer p) {
        Voyage.Data.get(p.server).ledgers.remove(p.getUUID());
    }
}
