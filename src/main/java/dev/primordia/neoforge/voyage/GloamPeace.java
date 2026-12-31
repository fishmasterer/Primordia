package dev.primordia.neoforge.voyage;

import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.TownRoles;
import dev.primordia.core.faction.Relation;
import dev.primordia.core.faction.Side;
import dev.primordia.core.faction.Stance;
import dev.primordia.core.voyage.Deals;
import dev.primordia.core.voyage.Empire;
import dev.primordia.core.voyage.EmpireDeeds;
import dev.primordia.core.voyage.EmpireRules;
import dev.primordia.core.voyage.Spice;
import dev.primordia.core.voyage.SpiceRules;
import dev.primordia.core.voyage.fight.PeaceRules;
import dev.primordia.core.voyage.fight.StopRules;
import dev.primordia.core.voyage.ship.ShipLayout;
import dev.primordia.core.voyage.ship.Yards;
import dev.primordia.neoforge.civ.Roles;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.faction.Relations;
import dev.primordia.neoforge.money.Money;
import dev.primordia.core.money.MoneyRules;
import dev.primordia.neoforge.network.Net;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.UUID;

/**
 * War or peace with the Gloam in the game ({@link PeaceRules}): the price a town has worked down to, what a peace does to its allies and to
 * every other empire, and how it ends. The Gloam are hailed from anywhere, as the place {@link #PLACE}; the screen is
 * {@code client/WarPeaceScreen}. The lots given and the day a peace ended are kept in the empires' marks.
 */
public final class GloamPeace {
    private GloamPeace() {}

    /** The place a hail of the Gloam names, wherever the player is: {@code EnvoyAct(PLACE, "open", "")}. */
    public static final String PLACE = "the_gloam";

    private static final String LOTS = "gloam_lots", ENDED = "gloam_ended";

    private static Optional<String> gloam() {
        return Empires.core().map(Map.Entry::getKey);
    }

    private static long marked(MinecraftServer server, String what, UUID town, long none) {
        return gloam().map(id -> EmpireRealms.Data.get(server).marks.getOrDefault(Talks.mark(what, town, id), none)).orElse(none);
    }

    /** Whether this town is at peace with the Gloam. Looking makes nobody meet them: until they do, it is war. */
    static boolean at(MinecraftServer server, UUID town) {
        String id = gloam().orElse(null);
        if (id == null) return false;
        Side a = Side.town(town), b = Empire.side(id);
        return Relations.ledger(server).known(a, b) && Relations.get(server, a, b).stance() != Stance.WAR;
    }

    /** Whether this town's allies keep their ships at home now. */
    static boolean grounded(MinecraftServer server, UUID town) {
        return PeaceRules.grounded(at(server, town), marked(server, ENDED, town, -1), WorldClock.day(server));
    }

    /** The lots of spice given to them since the last peace. */
    static long lots(MinecraftServer server, UUID town) {
        return marked(server, LOTS, town, 0);
    }

    static int price(MinecraftServer server, UUID town) {
        return Deals.gloamPeace(lots(server, town));
    }

    /** A town at war with them gave them a lot of spice. Returns what peace costs now, or empty when it was as low as it goes. */
    static Optional<Integer> gave(MinecraftServer server, UUID town, String empireId) {
        if (!PeaceRules.cheaper(lots(server, town))) return Optional.empty();
        EmpireRealms.Data d = EmpireRealms.Data.get(server);
        d.marks.merge(Talks.mark(LOTS, town, empireId), 1L, Long::sum);
        d.setDirty();
        return Optional.of(price(server, town));
    }

    // ---- making it and ending it ------------------------------------------------------------------------------

    /** One of a town's leaders buys peace, from its fund or their own purse. */
    static boolean make(ServerPlayer p, UUID town, String id, Empire e) {
        MinecraftServer server = p.server;
        Relation r = Empires.relation(server, town, id);
        Optional<String> no = EmpireRules.refusal(EmpireRules.Ask.PEACE, r.stance(), dev.primordia.core.faction.RelationRules.MAX, Empires.changedToday(server, r));
        if (no.isPresent()) { Notify.bar(p, Notify.Tone.NOTE, "voyage.empire.ask." + no.get(), e.name(), r.meter()); return false; }
        int price = price(server, town);
        var payer = Money.payer(p, town, price);
        if (!Money.payForTown(p, town, price, MoneyRules.PEACE)) { Notify.bar(p, Notify.Tone.NOTE, "voyage.empire.no_money", Money.text(price)); return false; }
        if (Empires.ask(server, town, id, EmpireRules.Ask.PEACE, p, true).isEmpty()) return true;
        EmpireDeals.refund(p, town, price, payer, MoneyRules.PEACE); // nothing was agreed, so nothing is kept
        return false;
    }

    /** What peace with the Gloam does, once it is made: every other empire a town has met thinks less of it, and its allies' ships go home. */
    static void made(MinecraftServer server, UUID town, String id) {
        EmpireRealms.Data d = EmpireRealms.Data.get(server);
        d.marks.remove(Talks.mark(LOTS, town, id)); // the next peace is worked down afresh
        d.marks.remove(Talks.mark(ENDED, town, id));
        d.setDirty();
        for (Side s : List.copyOf(Relations.ledger(server).relationsOf(Side.town(town)).keySet()))
            if (s.is(Empire.SIDE) && !s.equals(Empire.side(id))) Standing.feel(server, town, Empire.idOf(s), EmpireDeeds.GLOAM_PEACE);
        Empires.tell(server, town, Notify.Tone.NEWS, allies(server, town).isEmpty() ? "voyage.peace.made" : "voyage.peace.made_allies");
    }

    /** Whether the other empires still hold this peace against the town, so the memory doesn't fade. */
    static boolean held(MinecraftServer server, UUID town, String empireId) {
        return at(server, town) && gloam().filter(empireId::equals).isEmpty();
    }

    /** The peace is over: the allies' ships come back with the next dawn. */
    static void ended(MinecraftServer server, UUID town, String id) {
        EmpireRealms.Data d = EmpireRealms.Data.get(server);
        d.marks.put(Talks.mark(ENDED, town, id), WorldClock.day(server));
        d.setDirty();
        if (!allies(server, town).isEmpty()) Empires.tell(server, town, Notify.Tone.NOTE, "voyage.peace.allies_back");
    }

    /** A player hit one of the Gloam's ships: a peace ends there, whatever day it was made. */
    static void struck(ServerPlayer by, UUID town, String empireId) {
        MinecraftServer server = by.server;
        if (gloam().filter(empireId::equals).isEmpty() || !at(server, town)) return;
        Side a = Side.town(town), b = Empire.side(empireId);
        Standing.feel(server, town, empireId, EmpireDeeds.DECLARED_WAR, 1, by);
        Relations.restore(server, a, b, Relations.get(server, a, b).withStance(Stance.WAR, Math.max(1, WorldClock.now(server))));
        EmpireHails.war(server, town, empireId);
        Empires.tell(server, town, Notify.Tone.DANGER, "voyage.peace.broken", by.getGameProfile().getName());
        VoyageMoments.broken(server, town);
        ended(server, town, empireId);
    }

    /** The empires allied with a town, but for the Gloam. */
    private static List<String> allies(MinecraftServer server, UUID town) {
        List<String> out = new ArrayList<>();
        Relations.ledger(server).relationsOf(Side.town(town)).forEach((s, r) -> {
            if (s.is(Empire.SIDE) && r.stance() == Stance.ALLIED && Empires.get(Empire.idOf(s)).filter(e -> !e.core()).isPresent()) out.add(Empire.idOf(s));
        });
        java.util.Collections.sort(out);
        return out;
    }

    /** The allies that would send a ship if there were no peace: all but those that were told no twice. */
    static List<String> willing(MinecraftServer server, UUID town) {
        return allies(server, town).stream().filter(id -> !StarInfluence.snubbed(server, town, id)).toList();
    }

    /** The empires that would send a ship each if a pilot of this town left for the Kiln now ({@link StopRules#ALLIES} at most): none at peace. */
    static List<String> fleet(MinecraftServer server, UUID town) {
        List<String> all = willing(server, town);
        return grounded(server, town) ? List.of() : all.subList(0, Math.min(StopRules.ALLIES, all.size()));
    }

    // ---- the hail ---------------------------------------------------------------------------------------------

    /** What a player does on the screen: {@code open}, {@code peace}, {@code war}, or {@code gift} for one lot from the hold. */
    static boolean act(ServerPlayer p, String act) {
        Town town = Voyage.town(p).orElse(null);
        var core = Empires.core().orElse(null);
        if (core == null) return false;
        if (town == null) { Notify.bar(p, Notify.Tone.NOTE, "voyage.empire.no_town"); return false; }
        if (!PlanetLife.tools(p)) { Notify.bar(p, Notify.Tone.NOTE, "voyage.life.no_tools"); return false; }
        String id = core.getKey();
        Empire e = core.getValue();
        EmpireHails.meet(p, town.id(), id, e, EmpireDeeds.SPOKE);
        boolean done = switch (act) {
            case "peace" -> Roles.check(p, town, TownRoles.Act.LEAD) && make(p, town.id(), id, e);
            case "war" -> Roles.check(p, town, TownRoles.Act.LEAD) && end(p, town.id(), id, e);
            case "gift" -> spare(p).filter(s -> Empires.giftSpice(p, town.id(), id, e, s)).isPresent();
            default -> act.equals("open");
        };
        CompoundTag t = new CompoundTag();
        t.put("Gloam", screen(p, town));
        Net.send(p, new VoyagePayloads.Envoy(t));
        return done;
    }

    private static boolean end(ServerPlayer p, UUID town, String id, Empire e) {
        Optional<String> no = Empires.ask(p.server, town, id, EmpireRules.Ask.WAR, p);
        no.ifPresent(why -> Notify.bar(p, Notify.Tone.NOTE, "voyage.empire.ask." + why, e.name(), Empires.relation(p.server, town, id).meter()));
        return no.isEmpty();
    }

    /** The spice of the hold that is worth least and there is a whole lot of. */
    private static Optional<Spice> spare(ServerPlayer p) {
        ShipEntity hold = Cargo.shipOf(p).orElse(null);
        if (hold == null) return Optional.empty();
        return java.util.Arrays.stream(Spice.values()).filter(s -> Cargo.count(hold, Empires.item(s)) >= SpiceRules.LOT).min(java.util.Comparator.comparingInt(s -> s.base));
    }

    /** What the screen shows. {@code Ships} are the first allies' and theirs, each a {@code Design} and a {@code Colour}. */
    static CompoundTag screen(ServerPlayer p, Town town) {
        MinecraftServer server = p.server;
        CompoundTag t = new CompoundTag();
        String id = gloam().orElseThrow();
        Relation r = Empires.relation(server, town.id(), id);
        long lots = lots(server, town.id());
        List<String> allies = allies(server, town.id());
        t.putBoolean("Peace", r.stance() != Stance.WAR);
        t.putInt("Price", Deals.gloamPeace(lots));
        t.putBoolean("Cheaper", PeaceRules.cheaper(lots));
        t.putBoolean("Today", Empires.changedToday(server, r));
        t.putBoolean("Lead", TownRoles.may(Roles.rank(server, town, p.getUUID()), TownRoles.Act.LEAD));
        t.putInt("Reach", Money.reach(p, town.id()));
        boolean fund = Money.spends(p, town.id());
        t.putBoolean("Fund", fund);
        t.putInt("Money", fund ? Money.fund(server, town.id()) : Money.balance(p));
        t.putInt("Allies", Math.min(StopRules.ALLIES, willing(server, town.id()).size()));
        t.putInt("Wait", StopRules.rise(1));
        t.putInt("Cost", (int) Math.round(dev.primordia.core.faction.DeedKind.of(EmpireDeeds.GLOAM_PEACE).fallback().base()));
        t.putString("Spare", spare(p).map(s -> s.id).orElse(""));
        ListTag ours = new ListTag(), theirs = new ListTag();
        for (String a : allies.subList(0, Math.min(2, allies.size())))
            Empires.get(a).ifPresent(e -> ours.add(ship(EmpireYards.offers(server, a, e).get(0), e.colour())));
        for (int i = 0; i < 3; i++) theirs.add(ship(Yards.gloam(new Random(i)), Empires.get(id).map(Empire::colour).orElse(0)));
        t.put("Ours", ours);
        t.put("Theirs", theirs);
        mine(p).ifPresent(s -> t.putString("Mine", s.encode()));
        return t;
    }

    /** The same with no world open, for pictures. */
    public static CompoundTag devScreen(boolean peace) {
        CompoundTag t = new CompoundTag();
        t.putBoolean("Peace", peace);
        t.putInt("Price", Deals.GLOAM_PEACE);
        t.putBoolean("Cheaper", true);
        t.putBoolean("Lead", true);
        t.putInt("Reach", 66_300);
        t.putBoolean("Fund", true);
        t.putInt("Money", 66_300);
        t.putInt("Allies", 2);
        t.putInt("Wait", StopRules.rise(1));
        t.putInt("Cost", -20);
        t.putString("Spare", Spice.values()[0].id);
        ListTag ours = new ListTag(), theirs = new ListTag();
        ours.add(ship(Yards.offers(1, "a", "exchange", 0x3FB8A8).get(0), 0x3FB8A8));
        ours.add(ship(Yards.offers(2, "b", "choir", 0x9A6AE0).get(0), 0x9A6AE0));
        for (int i = 0; i < 3; i++) theirs.add(ship(Yards.gloam(new Random(i)), 0xC02840));
        t.put("Ours", ours);
        t.put("Theirs", theirs);
        t.putString("Mine", Yards.offers(3, "c", "exchange", 0xE0A030).get(0).encode());
        return t;
    }

    private static Optional<ShipLayout> mine(ServerPlayer p) {
        return Cargo.shipOf(p).map(ShipEntity::design);
    }

    private static Tag ship(ShipLayout design, int colour) {
        CompoundTag t = new CompoundTag();
        t.putString("Design", design.encode());
        t.putInt("Colour", colour);
        return t;
    }

    // ---- for tests --------------------------------------------------------------------------------------------

    public static boolean forTestsAt(MinecraftServer server, UUID town) { return at(server, town); }

    public static int forTestsPrice(MinecraftServer server, UUID town) { return price(server, town); }

    public static void forTestsStruck(ServerPlayer by, UUID town) { struck(by, town, gloam().orElseThrow()); }

    public static CompoundTag forTestsScreen(ServerPlayer p) { return screen(p, Voyage.town(p).orElseThrow()); }

    /** A peace made or ended a day ago, so it can be changed again. */
    public static void forTestsAgeStance(MinecraftServer server, UUID town) {
        String id = gloam().orElseThrow();
        Side a = Side.town(town), b = Empire.side(id);
        Relation r = Relations.get(server, a, b);
        Relations.restore(server, a, b, r.withStance(r.stance(), 0));
        EmpireRealms.Data.get(server).marks.computeIfPresent(Talks.mark(ENDED, town, id), (k, v) -> v - 1);
    }
}
