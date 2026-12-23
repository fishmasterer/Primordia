package dev.primordia.neoforge.voyage;

import dev.primordia.core.faction.DeedTuning;
import dev.primordia.core.faction.Memory;
import dev.primordia.core.faction.Relation;
import dev.primordia.core.faction.Stance;
import dev.primordia.core.galaxy.EmpireGen;
import dev.primordia.core.galaxy.EmpireLand;
import dev.primordia.core.galaxy.Galaxy;
import dev.primordia.core.galaxy.Star;
import dev.primordia.core.money.MoneyRules;
import dev.primordia.core.voyage.Deals;
import dev.primordia.core.voyage.Empire;
import dev.primordia.core.voyage.EmpireDeeds;
import dev.primordia.core.voyage.EmpireRules;
import dev.primordia.core.voyage.talk.Calls;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.money.Money;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.core.civ.Town;
import dev.primordia.neoforge.civ.TownSavedData;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntArrayTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.Optional;
import java.util.UUID;

/**
 * The deals of the comm screen (brief H, after Spore's comm actions): gifts of credits, an alliance asked for and
 * rolled once a day, a star bought by an offer once a pact's bar is full, peace bought with an offer, and an empire
 * that sues for peace with a sum of its own. The numbers are {@link Deals}'.
 */
final class EmpireDeals {
    private EmpireDeals() {}

    /** An empire's wealth tier, from the stars it holds. */
    static int tier(MinecraftServer server, String empireId, Empire e) {
        return Deals.tier(EmpireLand.of(EmpireRealms.land(server), empireId).size(), e.core());
    }

    private static boolean askedToday(MinecraftServer server, String key) {
        return EmpireRealms.Data.get(server).offers.getOrDefault(key, -1L) == WorldClock.day(server);
    }

    private static void markToday(MinecraftServer server, String key) {
        EmpireRealms.Data d = EmpireRealms.Data.get(server);
        d.offers.put(key, WorldClock.day(server));
        d.setDirty();
    }

    // ---- gifts ------------------------------------------------------------------------------------------------

    /** A gift of credits, small, fair or generous ({@code size} 0 to 2), from the purse. */
    static boolean gift(ServerPlayer p, UUID town, String empireId, Empire e, int size) {
        MinecraftServer server = p.server;
        if (size < 0 || size >= Deals.GIFTS.length) return false;
        if (!EmpireRules.takesGifts(e, Empires.relation(server, town, empireId).stance())) {
            Notify.bar(p, Notify.Tone.DANGER, "voyage.empire.no_gifts", e.name());
            return false;
        }
        int sum = Deals.prices(tier(server, empireId, e)).gift(size);
        if (!Money.pay(p, sum, MoneyRules.EMPIRE_GIFT)) {
            Notify.bar(p, Notify.Tone.NOTE, "voyage.empire.no_money", Money.text(sum));
            return false;
        }
        int before = Empires.relation(server, town, empireId).meter();
        Standing.feel(server, town, empireId, EmpireDeeds.GIFT, Deals.GIFT_SIZE[size], p);
        int moved = Empires.relation(server, town, empireId).meter() - before;
        if (moved == 0) Notify.bar(p, Notify.Tone.NOTE, "voyage.empire.gift_shrug", e.name());
        else Notify.bar(p, Notify.Tone.NEWS, "voyage.deal.gift_money", e.name(), Money.text(sum), moved);
        return true;
    }

    /** How many more gifts of each size would still be taken to heart. */
    static int[] giftsLeft(MinecraftServer server, UUID town, String empireId, Empire e) {
        DeedTuning row = Standing.row(EmpireDeeds.GIFT, e);
        Memory had = Standing.bond(server, town, empireId).memories.get(EmpireDeeds.GIFT);
        double room = row.max() - (had == null ? 0 : had.value());
        int[] out = new int[Deals.GIFTS.length];
        for (int i = 0; i < out.length; i++) out[i] = Deals.giftsLeft(room, row.worth(Deals.GIFT_SIZE[i]));
        return out;
    }

    // ---- alliance ---------------------------------------------------------------------------------------------

    /**
     * Asks for an alliance: refused outright below the floor, then one roll a day. Returns the act the speaker
     * answers ({@code ally} when made, {@code ally_no} when they say no), or empty when it can't be asked.
     */
    static Optional<String> ally(ServerPlayer p, UUID town, String empireId, Empire e) {
        MinecraftServer server = p.server;
        Relation r = Empires.relation(server, town, empireId);
        String key = Empires.key(town, empireId) + "|ally";
        if (r.stance() != Stance.NEUTRAL) { Notify.bar(p, Notify.Tone.NOTE, "voyage.empire.ask.not_now", e.name(), r.meter()); return Optional.empty(); }
        if (r.meter() < Deals.ALLY_FLOOR) { Notify.bar(p, Notify.Tone.NOTE, "voyage.empire.ask.not_friendly", e.name(), r.meter()); return Optional.empty(); }
        if (askedToday(server, key)) { Notify.bar(p, Notify.Tone.NOTE, "voyage.deal.asked_today", e.name()); return Optional.empty(); }
        markToday(server, key);
        Boolean forced = rolled.get().get();
        if (!(forced != null ? forced : Deals.allyYes(r.meter(), seed(town, empireId, WorldClock.day(server))))) {
            Notify.bar(p, Notify.Tone.NOTE, "voyage.deal.ally_no", e.name());
            return Optional.of("ally_no");
        }
        Optional<String> refusal = Empires.ask(server, town, empireId, EmpireRules.Ask.ALLY, p, true);
        if (refusal.isPresent()) { Notify.bar(p, Notify.Tone.NOTE, "voyage.empire.ask." + refusal.get(), e.name(), r.meter()); return Optional.empty(); }
        return Optional.of("ally");
    }

    /** A test's answer to the alliance roll, in place of the dice; null to roll. */
    private static final dev.primordia.neoforge.util.ServerScoped<java.util.concurrent.atomic.AtomicReference<Boolean>> rolled =
            dev.primordia.neoforge.util.ServerScoped.of(java.util.concurrent.atomic.AtomicReference::new); // memory-only: tests

    static void forTestsRoll(Boolean yes) {
        rolled.get().set(yes);
    }

    static long seed(UUID town, String empireId, long n) {
        return Deals.seed(town.toString(), empireId, n);
    }

    // ---- peace ------------------------------------------------------------------------------------------------

    /** The five sums peace may be offered for, worked from the player's rank. */
    static int[] peaceOffers(ServerPlayer p, String empireId, Empire e) {
        int worth = Deals.warWorth(tier(p.server, empireId, e), Deeds.rank(p));
        int[] out = new int[Deals.PEACE_OFFERS.length];
        for (int i = 0; i < out.length; i++) out[i] = (int) Math.round(worth * Deals.PEACE_OFFERS[i] / 10.0) * 10;
        return out;
    }

    /**
     * Offers peace for one of the five sums ({@code index}). The sum is paid whether or not it is taken. Returns the
     * act the speaker answers, or empty when it couldn't be offered.
     */
    static Optional<String> peace(ServerPlayer p, UUID town, String empireId, Empire e, int index) {
        MinecraftServer server = p.server;
        Relation r = Empires.relation(server, town, empireId);
        int[] offers = peaceOffers(p, empireId, e);
        if (index < 0 || index >= offers.length) index = 0;
        if (r.stance() != Stance.WAR) { Notify.bar(p, Notify.Tone.NOTE, "voyage.empire.ask.not_now", e.name(), r.meter()); return Optional.empty(); }
        if (Empires.changedToday(server, r)) { Notify.bar(p, Notify.Tone.NOTE, "voyage.empire.ask.too_soon", e.name(), r.meter()); return Optional.empty(); }
        int sum = offers[index];
        if (sum > 0 && !Money.pay(p, sum, MoneyRules.PEACE)) { Notify.bar(p, Notify.Tone.NOTE, "voyage.empire.no_money", Money.text(sum)); return Optional.empty(); }
        int beaten = Empires.Data.get(server).beaten(town, empireId);
        int price = Deals.warPrice(Deals.warWorth(tier(server, empireId, e), Deeds.rank(p)), beaten, seed(town, empireId, r.stanceSince()));
        Deals.PeaceAnswer answer = Deals.peaceAnswer(sum, price, index == offers.length - 1, r.meter());
        if (answer.peace) {
            Optional<String> refusal = Empires.ask(server, town, empireId, EmpireRules.Ask.PEACE, p, true);
            if (refusal.isPresent()) {
                if (sum > 0) Money.earn(p, sum, MoneyRules.PEACE); // nothing was agreed, so nothing is kept
                Notify.bar(p, Notify.Tone.NOTE, "voyage.empire.ask." + refusal.get(), e.name(), r.meter());
                return Optional.empty();
            }
            // The slate is wiped; what is left is the war, and how they were paid for the peace.
            Standing.feel(server, town, empireId, answer == Deals.PeaceAnswer.HONOURED ? EmpireDeeds.GOOD_OFFER : EmpireDeeds.BAD_OFFER, 1, p);
        } else if (answer == Deals.PeaceAnswer.INSULTED) Standing.feel(server, town, empireId, EmpireDeeds.BAD_OFFER, 1, p);
        Notify.bar(p, answer.peace ? Notify.Tone.NEWS : Notify.Tone.NOTE, "voyage.deal.peace." + answer.name().toLowerCase(java.util.Locale.ROOT), e.name(), Money.text(sum));
        return Optional.of("peace_" + answer.name().toLowerCase(java.util.Locale.ROOT));
    }

    /** Whether an empire that has lost {@code beaten} parties to a town sues for peace now. */
    static boolean sues(UUID town, String empireId, Empire e, int beaten, MinecraftServer server) {
        return Deals.sues(sue(server, empireId, e), beaten, seed(town, empireId, beaten));
    }

    static Deals.Sue sue(MinecraftServer server, String empireId, Empire e) {
        return Deals.sue(tier(server, empireId, e), e.temperament().fights(), Deals.seed(empireId, "sue", 0));
    }

    /** It sues: every pilot of the town on is called with its sum, and the town answers on the call. */
    static void offerToSue(MinecraftServer server, UUID town, String empireId, Empire e, String planet) {
        int sum = sue(server, empireId, e).sum();
        Talks.callTown(server, town, empireId, Calls.Kind.SUE, sum + "|" + planet, 0);
        Empires.tell(server, town, Notify.Tone.NEWS, "voyage.deal.sues", e.name(), Money.text(sum));
    }

    // ---- a pact's bar, and buying a star ----------------------------------------------------------------------

    /** How far apart the town's home and the empire's home are, in first-drive jumps. */
    static double jumps(MinecraftServer server, String empireId) {
        Galaxy g = Galaxies.galaxy(server);
        EmpireGen.Realm realm = EmpireRealms.realms(server).get(empireId);
        Star home = g.home(), theirs = realm == null ? null : g.star(realm.home()).orElse(null);
        if (theirs == null) return 0;
        return home.distance(theirs) / dev.primordia.core.galaxy.DriveRange.of(1);
    }

    /** A pact's bar, 0 to 100. */
    static int bar(MinecraftServer server, UUID town, String empireId) {
        return EmpireRealms.Data.get(server).pacts.getOrDefault(Empires.key(town, empireId), 0) / 100;
    }

    /**
     * A dawn: every pact of a town with someone on fills its bar by the route's day and remembers the day's trade;
     * when a bar fills, the empire calls to say a star is for sale. Old asks are forgotten.
     */
    static void dawn(MinecraftServer server) {
        EmpireRealms.Data d = EmpireRealms.Data.get(server);
        long today = WorldClock.day(server);
        // A Frenzy's rest counts only days the town played: a day nobody of it was on puts its end back a day.
        for (var x : d.offers.entrySet())
            if (x.getKey().endsWith(ShipPowers.FRENZY_KEY)) {
                try {
                    if (EmpireHails.online(server, UUID.fromString(x.getKey().substring(0, x.getKey().indexOf('|')))).isEmpty()) x.setValue(x.getValue() + 1);
                } catch (IllegalArgumentException | StringIndexOutOfBoundsException ignored) { }
            }
        d.offers.values().removeIf(day -> day < today);
        for (var x : java.util.List.copyOf(d.pacts.entrySet())) {
            int bar = x.getKey().indexOf('|');
            if (bar < 0) continue;
            UUID town;
            try { town = UUID.fromString(x.getKey().substring(0, bar)); } catch (IllegalArgumentException ex) { continue; }
            String empireId = x.getKey().substring(bar + 1);
            Empire e = Empires.get(empireId).orElse(null);
            Town t = TownSavedData.get(server).get(town).orElse(null);
            if (e == null || t == null || EmpireHails.online(server, town).isEmpty()) continue; // the anti-grind contract
            int was = x.getValue(), now = (int) Math.min(Deals.BAR_FULL * 100, was + Math.round(Deals.barRate(jumps(server, empireId)) * 100));
            d.pacts.put(x.getKey(), now);
            Standing.feel(server, town, empireId, EmpireDeeds.TRADE_DONE, 1, null);
            if (was < Deals.BAR_FULL * 100 && now >= Deals.BAR_FULL * 100)
                Talks.callTown(server, town, empireId, Calls.Kind.SALE, "", 0);
        }
        d.setDirty();
    }

    /** A star's worth on the screen. */
    static int starWorth(MinecraftServer server, String empireId, Empire e, Star s) {
        return Deals.starWorth(tier(server, empireId, e), s.planets().size(), 0);
    }

    /** The five sums a star may be offered for. */
    static int[] starOffers(MinecraftServer server, String empireId, Empire e, Star s) {
        int worth = starWorth(server, empireId, e, s);
        int[] out = new int[Deals.STAR_OFFERS.length];
        for (int i = 0; i < out.length; i++) out[i] = Deals.offer(worth, Deals.STAR_OFFERS[i]);
        return out;
    }

    /**
     * An offer for a star ({@code index} of the five), once its pact's bar is full: sold, or refused and the bar
     * goes back to empty. Money is only taken on a sale. Returns the act the speaker answers, or empty.
     */
    static Optional<String> star(ServerPlayer p, UUID town, String empireId, Empire e, Star s, int index) {
        MinecraftServer server = p.server;
        EmpireRealms.Data d = EmpireRealms.Data.get(server);
        String key = Empires.key(town, empireId), asked = key + "|star|" + s.address();
        int[] offers = starOffers(server, empireId, e, s);
        if (index < 0 || index >= offers.length) return Optional.empty();
        if (askedToday(server, asked)) { Notify.bar(p, Notify.Tone.NOTE, "voyage.deal.asked_today", e.name()); return Optional.empty(); }
        int sum = offers[index];
        if (Money.payer(p, town, sum).isEmpty()) { Notify.bar(p, Notify.Tone.NOTE, "voyage.empire.no_money", Money.text(sum)); return Optional.empty(); }
        int price = Deals.starPrice(starWorth(server, empireId, e, s), Deals.seed(empireId, "star", s.address()));
        Deals.StarAnswer answer = Deals.starAnswer(sum, price, index == offers.length - 1);
        // A sale is paid first: if the money can't be taken, nothing is spent, not even the bar.
        if (answer.sold && !Money.payForTown(p, town, sum, MoneyRules.STAR)) { Notify.bar(p, Notify.Tone.NOTE, "voyage.empire.no_money", Money.text(sum)); return Optional.empty(); }
        markToday(server, asked);
        d.pacts.put(key, 0); // a sale spends the bar, and any refusal sets it back
        d.setDirty();
        if (answer.sold) {
            EmpireHails.gain(server, town, empireId, s.address(), "bought");
            if (answer == Deals.StarAnswer.SOLD_GLADLY) Standing.feel(server, town, empireId, EmpireDeeds.GOOD_OFFER, 1, p);
        } else if (answer == Deals.StarAnswer.INSULTED) Standing.feel(server, town, empireId, EmpireDeeds.BAD_OFFER, 1, p);
        if (!answer.sold) Notify.bar(p, Notify.Tone.NOTE, "voyage.deal.star." + answer.name().toLowerCase(java.util.Locale.ROOT), e.name(), Money.text(sum));
        return Optional.of(answer.sold ? "star" : "star_" + answer.name().toLowerCase(java.util.Locale.ROOT));
    }

    // ---- the screen -------------------------------------------------------------------------------------------

    /** What the deals add to the hail screen: sums for every offer, how much room gifts have, the ally chance, the bar. */
    static void screen(CompoundTag t, ServerPlayer p, UUID town, String place, String empireId, Empire e) {
        MinecraftServer server = p.server;
        Relation r = Empires.relation(server, town, empireId);
        Deals.Prices prices = Deals.prices(tier(server, empireId, e));
        int[] gifts = new int[Deals.GIFTS.length];
        for (int i = 0; i < gifts.length; i++) gifts[i] = prices.gift(i);
        t.put("GiftMoney", new IntArrayTag(gifts));
        t.put("GiftLeft", new IntArrayTag(giftsLeft(server, town, empireId, e)));
        t.putString("AllyChance", Deals.allyWord(Deals.allyChance(r.meter())));
        t.putBoolean("AllyAsked", askedToday(server, Empires.key(town, empireId) + "|ally"));
        if (r.stance() == Stance.WAR) t.put("PeaceOffers", new IntArrayTag(peaceOffers(p, empireId, e)));
        t.putInt("Spend", Money.reach(p, town)); // the purse, or the town fund for a star
        t.putInt("PactsHeld", pactsHeld(server, town));
        t.putInt("PactCap", Deals.pactCap(Deeds.rank(p)));
        EmpireHails.forSaleHere(server, place, empireId).ifPresent(s -> {
            t.put("StarOffers", new IntArrayTag(starOffers(server, empireId, e, s)));
            t.putBoolean("StarAsked", askedToday(server, Empires.key(town, empireId) + "|star|" + s.address()));
        });
    }

    /** Every pact a town holds, with any empire. */
    static int pactsHeld(MinecraftServer server, UUID town) {
        String prefix = town + "|";
        return (int) EmpireRealms.Data.get(server).pacts.keySet().stream().filter(k -> k.startsWith(prefix)).count();
    }
}
