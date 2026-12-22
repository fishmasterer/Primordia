package dev.primordia.neoforge.voyage;

import dev.primordia.core.faction.Relation;
import dev.primordia.core.voyage.Empire;
import dev.primordia.core.voyage.ShipRecord;
import dev.primordia.core.voyage.ship.Maker;
import dev.primordia.core.voyage.ship.Makers;
import dev.primordia.core.voyage.ship.ModuleVariant;
import dev.primordia.core.voyage.ship.Modules;
import dev.primordia.core.voyage.ship.ShipCost;
import dev.primordia.core.voyage.ship.ShipLayout;
import dev.primordia.core.voyage.ship.Yards;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Items;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * An empire's Shipyard, on the hail screen at a star it holds: licences for the modules of its maker's line, and a few
 * finished ships ({@link Yards}). Both are paid for in emeralds. A licence is a find like any other, so the flight check
 * asks for it; the module still costs its items at the pad.
 */
public final class EmpireYards {
    private EmpireYards() {}

    static String maker(Empire e) {
        return Makers.of(e.trait());
    }

    static List<ShipLayout> offers(MinecraftServer server, String empireId, Empire e) {
        return Yards.offers(server.overworld().getSeed(), empireId, maker(e), e.colour());
    }

    /** Why the whole yard is shut to a player's town here, or empty. */
    private static Optional<String> shut(ServerPlayer p, UUID town, String place, String empireId, Empire e) {
        if (!EmpireHails.holds(p.server, place, empireId)) return Optional.of("yard_elsewhere");
        Relation r = Empires.relation(p.server, town, empireId);
        return Makers.get(maker(e)).map(m -> m.refusal(r.stance(), r.meter())).orElse(Optional.of("not_now"));
    }

    private static Optional<String> licence(ServerPlayer p, String id, Set<String> found, int emeralds) {
        ModuleVariant v = Modules.get(id).orElseThrow();
        if (found.contains(v.unlock())) return Optional.of("yard_had");
        if (!Yards.rank(id).isEmpty() && !found.contains(Yards.rank(id))) return Optional.of("yard_rank");
        return emeralds < Yards.licencePrice(v) ? Optional.of("no_emeralds") : Optional.empty();
    }

    private static Optional<String> ship(ServerPlayer p, ShipLayout l, Set<String> found, int emeralds) {
        if (!found.containsAll(Yards.ranks(l))) return Optional.of("yard_rank");
        if (!Hangars.room(p)) return Optional.of("yard_hangar");
        return emeralds < Yards.shipPrice(l) ? Optional.of("no_emeralds") : Optional.empty();
    }

    /** Buys a licence ({@code arg} is the module) or a ship (its place in the list). */
    static boolean act(ServerPlayer p, UUID town, String place, String empireId, Empire e, String act, String arg) {
        Optional<String> no = shut(p, town, place, empireId, e);
        Set<String> found = Voyage.found(p);
        int emeralds = Empires.count(p, Items.EMERALD);
        if (act.equals("licence")) {
            if (!Makers.line(maker(e)).contains(arg)) return false;
            if (no.isEmpty()) no = licence(p, arg, found, emeralds);
            if (refused(p, e, no)) return false;
            ModuleVariant v = Modules.get(arg).orElseThrow();
            Empires.take(p, Items.EMERALD, Yards.licencePrice(v));
            Voyage.Data.get(p.server).addDrive(p.getUUID(), v.unlock());
            Notify.chat(p, Notify.Tone.NEWS, "voyage.yard.licence", v.name());
            return true;
        }
        List<ShipLayout> offers = offers(p.server, empireId, e);
        int i = EmpireHails.index(arg);
        if (i < 0 || i >= offers.size()) return false;
        ShipLayout l = offers.get(i);
        if (no.isEmpty()) no = ship(p, l, found, emeralds);
        if (refused(p, e, no)) return false;
        Empires.take(p, Items.EMERALD, Yards.shipPrice(l));
        ShipRecord r = ShipRecord.fresh(p.getUUID(), l);
        // It owes all it is made of, so taking it apart gives nothing: what was paid for is the ship.
        Hangars.arrive(p, r.withEnergy(r.stats().tank()).withOwed(ShipCost.of(l)));
        for (String find : Yards.licences(l)) Voyage.Data.get(p.server).addDrive(p.getUUID(), find);
        p.getInventory().placeItemBackInInventory(ShipPlans.of(l, e.name()));
        Notify.chat(p, Notify.Tone.NEWS, "voyage.yard.ship", l.name());
        return true;
    }

    private static boolean refused(ServerPlayer p, Empire e, Optional<String> no) {
        no.ifPresent(code -> Notify.bar(p, Notify.Tone.NOTE, "voyage.hail.no." + code, e.name()));
        return no.isPresent();
    }

    /** The yard for the hail screen: its maker, why it is shut if it is, and what it sells at what price. */
    static CompoundTag screen(ServerPlayer p, UUID town, String place, String empireId, Empire e) {
        Set<String> found = Voyage.found(p);
        int emeralds = Empires.count(p, Items.EMERALD);
        CompoundTag t = goods(maker(e), offers(p.server, empireId, e), id -> licence(p, id, found, emeralds).orElse(""), l -> ship(p, l, found, emeralds).orElse(""));
        t.putString("Shut", shut(p, town, place, empireId, e).orElse(""));
        return t;
    }

    static CompoundTag goods(String maker, List<ShipLayout> offers, java.util.function.Function<String, String> licence, java.util.function.Function<ShipLayout, String> ship) {
        CompoundTag t = new CompoundTag();
        t.putString("Maker", maker);
        ListTag modules = new ListTag(), ships = new ListTag();
        if (Makers.get(maker).map(Maker::sold).orElse(false)) {
            for (String id : Makers.line(maker)) {
                CompoundTag m = new CompoundTag();
                m.putString("Id", id);
                m.putInt("Price", Yards.licencePrice(Modules.get(id).orElseThrow()));
                m.putString("No", licence.apply(id));
                modules.add(m);
            }
            for (ShipLayout l : offers) {
                CompoundTag s = new CompoundTag();
                s.putString("Design", l.encode());
                s.putInt("Price", Yards.shipPrice(l));
                s.putString("No", ship.apply(l));
                ships.add(s);
            }
        }
        t.put("Modules", modules);
        t.put("Ships", ships);
        return t;
    }
}
