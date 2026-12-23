package dev.primordia.neoforge.voyage;

import dev.primordia.core.faction.Relation;
import dev.primordia.core.faction.Stance;
import dev.primordia.core.money.MoneyRules;
import dev.primordia.core.voyage.Empire;
import dev.primordia.core.voyage.HomeStar;
import dev.primordia.core.voyage.ShipPart;
import dev.primordia.core.voyage.ShipRecord;
import dev.primordia.core.voyage.ShipRules;
import dev.primordia.core.voyage.ship.Maker;
import dev.primordia.core.voyage.ship.Makers;
import dev.primordia.core.voyage.ship.ModuleVariant;
import dev.primordia.core.voyage.ship.Modules;
import dev.primordia.core.voyage.ship.ShipCost;
import dev.primordia.core.voyage.ship.ShipLayout;
import dev.primordia.core.voyage.ship.Yards;
import dev.primordia.neoforge.money.Money;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * An empire's Shipyard, on the hail screen at a star it holds: licences for the modules of its maker's line, and a few
 * finished ships ({@link Yards}). Both are paid for from the player's own purse. A licence is a find like any other, so the flight check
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

    private static Optional<String> licence(ServerPlayer p, String id, Set<String> found, int money) {
        ModuleVariant v = Modules.get(id).orElseThrow();
        if (found.contains(v.unlock())) return Optional.of("yard_had");
        if (!Yards.rank(id).isEmpty() && !found.contains(Yards.rank(id))) return Optional.of("yard_rank");
        return money < Yards.licencePrice(v) ? Optional.of("no_money") : Optional.empty();
    }

    /** Why a tool's licence can't be bought here, or empty. A tool asks for less standing than the maker's modules do. */
    private static Optional<String> tool(ServerPlayer p, UUID town, String place, String empireId, ShipPart t, Set<String> found, int money) {
        if (ShipRules.available(t, found)) return Optional.of("yard_had");
        if (!EmpireHails.holds(p.server, place, empireId)) return Optional.of("yard_elsewhere");
        Relation r = Empires.relation(p.server, town, empireId);
        if (r.stance() == Stance.WAR) return Optional.of("not_now");
        if (r.meter() < Yards.TOOL_STANDING) return Optional.of("yard_standing");
        return money < Yards.TOOL_LICENCE ? Optional.of("no_money") : Optional.empty();
    }

    private static Optional<String> ship(ServerPlayer p, ShipLayout l, Set<String> found, int money) {
        if (!found.containsAll(Yards.ranks(l))) return Optional.of("yard_rank");
        if (!Hangars.room(p)) return Optional.of("yard_hangar");
        return money < Yards.shipPrice(l) ? Optional.of("no_money") : Optional.empty();
    }

    /** Buys a licence ({@code arg} is the module) or a ship (its place in the list). */
    static boolean act(ServerPlayer p, UUID town, String place, String empireId, Empire e, String act, String arg) {
        Optional<String> no = shut(p, town, place, empireId, e);
        Set<String> found = Voyage.found(p);
        int money = Money.balance(p);
        Optional<ShipPart> tool = ShipPart.byId(arg).filter(Yards.tools(e.trait())::contains);
        if (act.equals("licence") && tool.isPresent()) {
            if (refused(p, e, tool(p, town, place, empireId, tool.get(), found, money)) || !Money.pay(p, Yards.TOOL_LICENCE, MoneyRules.LICENCE)) return false;
            Voyage.Data.get(p.server).addDrive(p.getUUID(), ShipRules.licence(tool.get()));
            Notify.chat(p, Notify.Tone.NEWS, "voyage.yard.licence", tool.get().title);
            return true;
        }
        if (act.equals("licence")) {
            if (!Makers.line(maker(e)).contains(arg)) return false;
            if (no.isEmpty()) no = licence(p, arg, found, money);
            if (refused(p, e, no)) return false;
            ModuleVariant v = Modules.get(arg).orElseThrow();
            if (!Money.pay(p, Yards.licencePrice(v), MoneyRules.LICENCE)) return false;
            Voyage.Data.get(p.server).addDrive(p.getUUID(), v.unlock());
            Notify.chat(p, Notify.Tone.NEWS, "voyage.yard.licence", v.name());
            return true;
        }
        List<ShipLayout> offers = offers(p.server, empireId, e);
        int i = EmpireHails.index(arg);
        if (i < 0 || i >= offers.size()) return false;
        ShipLayout l = offers.get(i);
        if (no.isEmpty()) no = ship(p, l, found, money);
        if (refused(p, e, no)) return false;
        if (!Money.pay(p, Yards.shipPrice(l), MoneyRules.SHIP)) return false;
        ShipRecord r = ShipRecord.fresh(p.getUUID(), l);
        // It owes all it is made of, so taking it apart gives nothing: what was paid for is the ship.
        Hangars.arrive(p, r.withEnergy(r.stats().tank()).withOwed(ShipCost.of(l)));
        for (String find : Yards.licences(l)) Voyage.Data.get(p.server).addDrive(p.getUUID(), find);
        p.getInventory().placeItemBackInInventory(ShipPlans.of(l, e.name()));
        Notify.chat(p, Notify.Tone.NEWS, "voyage.yard.ship", l.name());
        return true;
    }

    /** The player's own hurt ship at this empire's post, if the post would mend it for pay: allies mend for nothing. */
    private static Optional<ShipEntity> hurt(ServerPlayer p, String empireId) {
        return Jumps.body(p).filter(s -> s.level() == p.level() && s.getHealth() < s.getMaxHealth() && !s.paidMending() && !ShipTools.atDock(p.serverLevel(), s)
                && ShipTools.postAt(p.serverLevel(), s).filter(empireId::equals).isPresent());
    }

    private static int price(ShipEntity s) {
        return Yards.mendPrice(s.design(), 1 - (s.crippled() ? 0 : s.getHealth() / s.getMaxHealth()));
    }

    /** Pays for the ship at the post to be mended, all of it. */
    static boolean mend(ServerPlayer p, String empireId, Empire e) {
        Optional<ShipEntity> s = hurt(p, empireId);
        Optional<dev.primordia.core.civ.Town> town = Voyage.town(p);
        if (s.isEmpty() || town.isEmpty() || !dev.primordia.core.voyage.EmpireRules.trades(Empires.relation(p.server, town.get().id(), empireId).stance())) return false;
        if (refused(p, e, Money.balance(p) < price(s.get()) ? Optional.of("no_money") : Optional.empty()) || !Money.pay(p, price(s.get()), MoneyRules.MEND)) return false;
        s.get().paidMending(true);
        Notify.chat(p, Notify.Tone.NEWS, "voyage.yard.mending", s.get().design().name());
        return true;
    }

    /** The items a Far drive is built from. */
    static Map<String, Integer> farDrive() {
        return Modules.get(ShipPart.FAR_DRIVE.id).orElseThrow().cost();
    }

    /** Sells the items a Far drive is built from, at a Trade Post of the home star: a pilot's way to the next stars with no colony, once each. */
    static boolean driveParts(ServerPlayer p, UUID town, String place, Empire e) {
        if (!Climates.homeStar(place) || !HomeStar.sellsParts(Voyage.found(p))) return false;
        if (refused(p, e, !Empires.trades(p.server, town, place) ? Optional.of("not_now") : Money.balance(p) < HomeStar.FAR_DRIVE_PARTS ? Optional.of("no_money") : Optional.empty())
                || !Money.pay(p, HomeStar.FAR_DRIVE_PARTS, MoneyRules.SHIP)) return false;
        Voyage.Data.get(p.server).addDrive(p.getUUID(), HomeStar.PARTS_FIND);
        farDrive().forEach((id, n) -> Empires.give(p, BuiltInRegistries.ITEM.get(ResourceLocation.parse(id)), n));
        Notify.chat(p, Notify.Tone.NEWS, "voyage.yard.drive_parts");
        return true;
    }

    /**
     * The player's own ship at this empire's post with a tank that isn't full, if the post sells energy: one that trades
     * with the town and doesn't fill it free (allies and friends do that by themselves, {@link ShipTools#atPort}).
     */
    private static Optional<ShipEntity> thirsty(ServerPlayer p, String empireId) {
        Optional<dev.primordia.core.civ.Town> town = Voyage.town(p);
        if (town.isEmpty()) return Optional.empty();
        var stance = Empires.relation(p.server, town.get().id(), empireId).stance();
        return Jumps.body(p).filter(s -> s.level() == p.level() && ShipTools.postAt(p.serverLevel(), s).filter(empireId::equals).isPresent()
                && ShipTools.record(s).map(r -> r.hundredths() < r.full()).orElse(false) && !ShipTools.atPort(p.serverLevel(), s)
                && dev.primordia.core.voyage.ship.StarTravel.refill(false, stance == Stance.ALLIED, dev.primordia.core.voyage.EmpireRules.trades(stance))
                == dev.primordia.core.voyage.ship.StarTravel.Refill.PAID);
    }

    private static int refillPrice(ShipEntity s) {
        return ShipTools.record(s).map(r -> dev.primordia.core.voyage.ship.StarTravel.refillPrice(r.design().shipClass(), r.hundredths(), r.full())).orElse(0);
    }

    /** Pays for the ship at the post to have its tank filled, priced by how empty it is (Spore's energy refill). */
    static boolean refill(ServerPlayer p, String empireId, Empire e) {
        Optional<ShipEntity> s = thirsty(p, empireId);
        if (s.isEmpty()) return false;
        int price = refillPrice(s.get());
        if (refused(p, e, Money.balance(p) < price ? Optional.of("no_money") : Optional.empty()) || !Money.pay(p, price, MoneyRules.REFILL)) return false;
        ShipTools.record(s.get()).ifPresent(r -> ShipTools.setEnergy(s.get(), r.full()));
        Notify.chat(p, Notify.Tone.NEWS, "voyage.yard.refilled", s.get().design().name());
        return true;
    }

    private static boolean refused(ServerPlayer p, Empire e, Optional<String> no) {
        no.ifPresent(code -> Notify.bar(p, Notify.Tone.NOTE, "voyage.hail.no." + code, e.name()));
        return no.isPresent();
    }

    /** The yard for the hail screen: its maker, why it is shut if it is, and what it sells at what price. */
    static CompoundTag screen(ServerPlayer p, UUID town, String place, String empireId, Empire e) {
        Set<String> found = Voyage.found(p);
        int money = Money.balance(p);
        CompoundTag t = goods(maker(e), offers(p.server, empireId, e), id -> licence(p, id, found, money).orElse(""), l -> ship(p, l, found, money).orElse(""));
        t.putString("Shut", shut(p, town, place, empireId, e).orElse(""));
        hurt(p, empireId).ifPresent(s -> {
            CompoundTag m = new CompoundTag();
            m.putInt("Price", price(s));
            m.putString("No", money < price(s) ? "no_money" : "");
            t.put("Mend", m);
        });
        if (Climates.homeStar(place) && HomeStar.sellsParts(found)) {
            CompoundTag m = new CompoundTag();
            m.putInt("Price", HomeStar.FAR_DRIVE_PARTS);
            m.putString("No", !Empires.trades(p.server, town, place) ? "not_now" : money < HomeStar.FAR_DRIVE_PARTS ? "no_money" : "");
            t.put("DriveParts", m);
        }
        thirsty(p, empireId).ifPresent(s -> {
            CompoundTag m = new CompoundTag();
            m.putInt("Price", refillPrice(s));
            m.putString("No", money < refillPrice(s) ? "no_money" : "");
            t.put("Refill", m);
        });
        t.put("Tools", tools(e.trait(), part -> tool(p, town, place, empireId, part, found, money).orElse("")));
        return t;
    }

    static ListTag tools(String temperament, java.util.function.Function<ShipPart, String> no) {
        ListTag out = new ListTag();
        for (ShipPart part : Yards.tools(temperament)) {
            CompoundTag t = new CompoundTag();
            t.putString("Id", part.id);
            t.putInt("Price", Yards.TOOL_LICENCE);
            t.putString("No", no.apply(part));
            out.add(t);
        }
        return out;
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
