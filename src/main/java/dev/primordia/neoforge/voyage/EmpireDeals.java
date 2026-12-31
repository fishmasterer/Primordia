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
import dev.primordia.core.voyage.StarBars;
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
public final class EmpireDeals {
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

    private static String gloamLots(UUID town, String empireId) {
        return Talks.mark("gloam_lots", town, empireId);
    }

    /** The lots of spice a town has given the Gloam in this war. */
    static long lotsGiven(MinecraftServer server, UUID town, String empireId) {
        return EmpireRealms.Data.get(server).marks.getOrDefault(gloamLots(town, empireId), 0L);
    }

    /** A lot was given to the Gloam at war. Returns what peace costs now, or empty when it was as low as it goes. */
    static Optional<Integer> gloamLot(MinecraftServer server, UUID town, String empireId) {
        long had = lotsGiven(server, town, empireId);
        if (Deals.gloamPeace(had) <= Deals.GLOAM_LEAST) return Optional.empty();
        EmpireRealms.Data d = EmpireRealms.Data.get(server);
        d.marks.put(gloamLots(town, empireId), had + 1);
        d.setDirty();
        return Optional.of(Deals.gloamPeace(had + 1));
    }

    /** The five sums peace may be offered for, at the highest rank of the town's members who are on. The Gloam have one price. */
    static int[] peaceOffers(ServerPlayer p, UUID town, String empireId, Empire e) {
        if (e.core()) return new int[]{Deals.gloamPeace(lotsGiven(p.server, town, empireId))};
        int rank = Deeds.topRank(p.server, town, q -> true);
        int[] out = new int[Deals.PEACE_OFFERS.length];
        for (int i = 0; i < out.length; i++) out[i] = Deals.peaceOffer(i, rank);
        return out;
    }

    /** What an empire would take for peace today, and call it a fair price. */
    static int peacePrice(MinecraftServer server, UUID town, String empireId) {
        Relation r = Empires.relation(server, town, empireId);
        long days = Math.max(0, (WorldClock.now(server) - r.stanceSince()) / 24000);
        int own = (int) EmpireRealms.townStars(server).values().stream().filter(town::equals).count(), theirs = EmpireLand.of(EmpireRealms.land(server), empireId).size();
        return Deals.peacePrice(days, own, theirs, StarWars.taken(server, town, empireId), r.meter(), Deeds.topRank(server, town, q -> true));
    }

    /**
     * Offers peace for one of the five sums ({@code index}). The sum is paid whether or not it is taken. Returns the
     * act the speaker answers, or empty when it couldn't be offered.
     */
    static Optional<String> peace(ServerPlayer p, UUID town, String empireId, Empire e, int index) {
        MinecraftServer server = p.server;
        Relation r = Empires.relation(server, town, empireId);
        int[] offers = peaceOffers(p, town, empireId, e);
        if (index < 0 || index >= offers.length) index = 0;
        if (r.stance() != Stance.WAR) { Notify.bar(p, Notify.Tone.NOTE, "voyage.empire.ask.not_now", e.name(), r.meter()); return Optional.empty(); }
        if (Empires.changedToday(server, r)) { Notify.bar(p, Notify.Tone.NOTE, "voyage.empire.ask.too_soon", e.name(), r.meter()); return Optional.empty(); }
        int sum = offers[index];
        // The Gloam's price is a town's to pay, so the fund may.
        var payer = e.core() ? Money.payer(p, town, sum) : Optional.<dev.primordia.core.money.Bank.Payer>empty();
        if (sum > 0 && !(e.core() ? Money.payForTown(p, town, sum, MoneyRules.PEACE) : Money.pay(p, sum, MoneyRules.PEACE))) { Notify.bar(p, Notify.Tone.NOTE, "voyage.empire.no_money", Money.text(sum)); return Optional.empty(); }
        int rank = Deeds.topRank(server, town, q -> true);
        Deals.PeaceAnswer answer = e.core() ? Deals.PeaceAnswer.HONOURED : Deals.peaceAnswer(sum, peacePrice(server, town, empireId), index == offers.length - 1, rank);
        if (answer.peace) {
            Optional<String> refusal = Empires.ask(server, town, empireId, EmpireRules.Ask.PEACE, p, true);
            if (refusal.isPresent()) {
                if (sum > 0) refund(p, town, sum, payer, MoneyRules.PEACE); // nothing was agreed, so nothing is kept
                Notify.bar(p, Notify.Tone.NOTE, "voyage.empire.ask." + refusal.get(), e.name(), r.meter());
                return Optional.empty();
            }
            if (EmpireRealms.Data.get(server).marks.remove(gloamLots(town, empireId)) != null) EmpireRealms.Data.get(server).setDirty();
            // The slate is wiped; what is left is the war, and how they were paid for the peace.
            Standing.feel(server, town, empireId, answer == Deals.PeaceAnswer.HONOURED ? EmpireDeeds.GOOD_OFFER : EmpireDeeds.BAD_OFFER, 1, p);
        } else Standing.feel(server, town, empireId, EmpireDeeds.BAD_OFFER, 1, p);
        Notify.bar(p, answer.peace ? Notify.Tone.NEWS : Notify.Tone.NOTE, "voyage.deal.peace." + answer.name().toLowerCase(java.util.Locale.ROOT), e.name(), Money.text(sum));
        return Optional.of("peace_" + answer.name().toLowerCase(java.util.Locale.ROOT));
    }

    /** Gives a sum back to whichever paid it: the town fund, or else this player's purse. */
    private static void refund(ServerPlayer p, UUID town, int sum, Optional<dev.primordia.core.money.Bank.Payer> payer, String reason) {
        if (payer.equals(Optional.of(dev.primordia.core.money.Bank.Payer.FUND))) Money.earnFund(p.server, town, sum, reason);
        else Money.earn(p, sum, reason);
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

    /** The shortest route each pact sold along since the last dawn, in jumps. */
    private static final dev.primordia.neoforge.util.ServerScoped<java.util.Map<String, Double>> routes =
            dev.primordia.neoforge.util.ServerScoped.of(java.util.HashMap::new); // memory-only: read at the next dawn; a restart between counts that day as one with no route

    /** The same of the day before, for the star's card: what a route added last. */
    private static final dev.primordia.neoforge.util.ServerScoped<java.util.Map<String, Double>> ran =
            dev.primordia.neoforge.util.ServerScoped.of(java.util.HashMap::new); // memory-only: only told on the map

    /** The route a pact sold along today, or if none has yet, yesterday. */
    static java.util.OptionalDouble route(MinecraftServer server, UUID town, String empireId) {
        String key = Empires.key(town, empireId);
        Double jumps = routes.get().getOrDefault(key, ran.get().get(key));
        return jumps == null ? java.util.OptionalDouble.empty() : java.util.OptionalDouble.of(jumps);
    }

    static void register() {
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener((dev.primordia.api.event.SpiceRouteEvent e) -> {
            MinecraftServer server = e.getServer();
            Star from = star(server, e.getPlanet()), to = star(server, e.getPost());
            if (from != null && to != null) Empires.postEmpire(server, e.getPost()).ifPresent(id ->
                    routes.get().merge(Empires.key(e.getTown(), id), from.distance(to) / dev.primordia.core.galaxy.DriveRange.of(1), Math::min));
        });
    }

    @javax.annotation.Nullable
    private static Star star(MinecraftServer server, String planet) {
        return Landings.star(server, planet).or(() -> Planets.get(planet).map(p -> Galaxies.galaxy(server).role(p.starRole()))).orElse(null);
    }

    /** Adds to a pact's bar while Trade is open; when it fills, the empire calls to say a star is for sale. */
    static void trade(MinecraftServer server, UUID town, String empireId, double by) {
        EmpireRealms.Data d = EmpireRealms.Data.get(server);
        String key = Empires.key(town, empireId);
        Integer was = d.pacts.get(key);
        Relation r = Empires.relation(server, town, empireId);
        int full = (int) (Deals.BAR_FULL * 100);
        if (was == null || was >= full || StarBars.trade(r.stance(), r.meter(), true) != StarBars.Door.OPEN) return;
        int now = (int) Math.min(full, was + Math.round(by * 100));
        d.pacts.put(key, now);
        d.setDirty();
        if (now >= full) Talks.callTown(server, town, empireId, Calls.Kind.SALE, "", 0);
    }

    /** How many stars a town holds. */
    static int stars(MinecraftServer server, UUID town) {
        return (int) EmpireRealms.townStars(server).values().stream().filter(town::equals).count();
    }

    /** Spice sold by hand to an empire: so many lots a day fill its pact's bar. */
    static void sold(ServerPlayer p, UUID town, String empireId, Empire e, String spice, int lots) {
        MinecraftServer server = p.server;
        if (!EmpireHails.pact(server, town, empireId)) return;
        EmpireRealms.Data d = EmpireRealms.Data.get(server);
        String key = Talks.mark("lots", town, empireId);
        // The day and the lots of it in one number: a day of lots is far fewer than a thousand.
        long today = WorldClock.day(server), kept = d.marks.getOrDefault(key, -1L);
        int had = kept / 1000 == today && kept >= 0 ? (int) (kept % 1000) : 0, count = Math.min(lots, StarBars.LOTS_A_DAY - had);
        if (count <= 0) return;
        boolean first = kept < 0;
        d.marks.put(key, today * 1000 + had + count);
        d.setDirty();
        int was = d.pacts.getOrDefault(Empires.key(town, empireId), 0);
        trade(server, town, empireId, count * StarBars.lot(spice.equals(e.craves()), Empires.relation(server, town, empireId).meter(), stars(server, town)));
        // The first lot sold under a pact says what it did, and what goes on without the seller.
        int now = d.pacts.getOrDefault(Empires.key(town, empireId), 0);
        if (first && now > was) Notify.chat(p, Notify.Tone.HINT, "voyage.star.first_lot", e.name(), Math.max(1, Math.round((now - was) / 100f)));
    }

    /** A mission done for an empire fills both of its bars. */
    static void mission(MinecraftServer server, UUID town, String empireId) {
        trade(server, town, empireId, StarBars.mission(Empires.relation(server, town, empireId).meter(), stars(server, town)));
        StarInfluence.mission(server, town, empireId);
    }

    /** What {@link #fill} did. */
    enum Fill { NO_PACT, FULL, FILLED }

    /** Fills a pact's bar at once (Spore's Cash Infusion), and the empire calls to say a star is for sale. */
    static Fill fill(MinecraftServer server, UUID town, String empireId) {
        EmpireRealms.Data d = EmpireRealms.Data.get(server);
        Integer had = d.pacts.get(Empires.key(town, empireId));
        if (had == null) return Fill.NO_PACT;
        if (had >= Deals.BAR_FULL * 100) return Fill.FULL;
        d.pacts.put(Empires.key(town, empireId), (int) (Deals.BAR_FULL * 100));
        d.setDirty();
        Talks.callTown(server, town, empireId, Calls.Kind.SALE, "", 0);
        return Fill.FILLED;
    }

    /**
     * A dawn: every pact of a town with someone on fills its bar by the day's best route and remembers the day's trade;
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
            Double route = routes.get().get(x.getKey());
            trade(server, town, empireId, StarBars.dawn(route == null ? java.util.OptionalDouble.empty() : java.util.OptionalDouble.of(route), jumps(server, empireId)));
            Standing.feel(server, town, empireId, EmpireDeeds.TRADE_DONE, 1, null);
        }
        ran.get().clear();
        ran.get().putAll(routes.get());
        routes.get().clear();
        d.setDirty();
        demands(server);
        purses(server);
    }

    /** A star's worth on the screen. */
    static int starWorth(MinecraftServer server, String empireId, Empire e, Star s) {
        return Deals.starWorth(tier(server, empireId, e), s.planets().size(), 0);
    }

    /** The five sums a star may be offered for. */
    static int[] starOffers() {
        return Deals.STAR_OFFERS.clone();
    }

    /**
     * An offer for a star ({@code index} of the five), once its pact's bar is full: sold, or refused and the bar
     * goes back to half. Money is only taken on a sale. Returns the act the speaker answers, or empty.
     */
    static Optional<String> star(ServerPlayer p, UUID town, String empireId, Empire e, Star s, int index) {
        MinecraftServer server = p.server;
        EmpireRealms.Data d = EmpireRealms.Data.get(server);
        String key = Empires.key(town, empireId), asked = key + "|star|" + s.address();
        int[] offers = starOffers();
        if (index < 0 || index >= offers.length) return Optional.empty();
        if (askedToday(server, asked)) { Notify.bar(p, Notify.Tone.NOTE, "voyage.deal.asked_today", e.name()); return Optional.empty(); }
        int sum = offers[index];
        if (Money.payer(p, town, sum).isEmpty()) { Notify.bar(p, Notify.Tone.NOTE, "voyage.empire.no_money", Money.text(sum)); return Optional.empty(); }
        int price = Deals.starPrice(starWorth(server, empireId, e, s), Deals.seed(empireId, "star", s.address()));
        Deals.StarAnswer answer = Deals.starAnswer(sum, price, index == offers.length - 1);
        // A sale is paid first: if the money can't be taken, nothing is spent, not even the bar.
        if (answer.sold && !Money.payForTown(p, town, sum, MoneyRules.STAR)) { Notify.bar(p, Notify.Tone.NOTE, "voyage.empire.no_money", Money.text(sum)); return Optional.empty(); }
        markToday(server, asked);
        d.pacts.put(key, answer.sold ? 0 : StarBars.AFTER_REFUSAL * 100); // a sale spends the bar, and any refusal sets it back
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
        if (r.stance() == Stance.WAR) t.put("PeaceOffers", new IntArrayTag(peaceOffers(p, town, empireId, e)));
        t.putBoolean("GloamPeace", e.core() && r.stance() == Stance.WAR);
        t.putInt("Spend", Money.reach(p, town)); // the purse, or the town fund for a star
        t.putInt("PactsHeld", pactsHeld(server, town));
        t.putInt("PactCap", Deals.pactCap(Deeds.rank(p)));
        EmpireHails.forSaleHere(server, place, empireId).ifPresent(s -> {
            t.put("StarOffers", new IntArrayTag(starOffers()));
            t.putInt("StarWorth", starWorth(server, empireId, e, s));
            t.putBoolean("StarAsked", askedToday(server, Empires.key(town, empireId) + "|star|" + s.address()));
        });
    }

    /** Every pact a town holds, with any empire. */
    static int pactsHeld(MinecraftServer server, UUID town) {
        String prefix = town + "|";
        return (int) EmpireRealms.Data.get(server).pacts.keySet().stream().filter(k -> k.startsWith(prefix)).count();
    }

    // ---- tribute (brief H2, section 6) ------------------------------------------------------------------------

    private static String tribute(UUID town, String empireId) { return Talks.mark("tribute", town, empireId); }

    private static String tributeSum(UUID town, String empireId) { return Talks.mark("tribute_sum", town, empireId); }

    /**
     * A war-minded empire demands tribute, in place of a plain warning: a call with the sum, and {@link Deals#TRIBUTE_DAYS}
     * days to answer, counted only on days someone of the town is on. Returns false for a temperament that only warns.
     */
    static boolean demand(MinecraftServer server, UUID town, String empireId, Empire e) {
        return demand(server, town, empireId, e, false);
    }

    static boolean demand(MinecraftServer server, UUID town, String empireId, Empire e, boolean anyTemperament) {
        if (!anyTemperament && !dev.primordia.core.voyage.Temperament.of(e.trait()).demands()) return false;
        EmpireRealms.Data d = EmpireRealms.Data.get(server);
        if (d.marks.containsKey(tribute(town, empireId))) return true; // one stands already: its days are not renewed
        int sum = Deals.tribute(tier(server, empireId, e));
        d.marks.put(tribute(town, empireId), (long) Deals.TRIBUTE_DAYS);
        d.marks.put(tributeSum(town, empireId), (long) sum);
        d.setDirty();
        Talks.callTown(server, town, empireId, Calls.Kind.DEMAND, String.valueOf(sum), 0);
        return true;
    }

    /** The sum an open demand asks, or 0 for none. */
    static int tributeOpen(MinecraftServer server, UUID town, String empireId) {
        EmpireRealms.Data d = EmpireRealms.Data.get(server);
        return d.marks.containsKey(tribute(town, empireId)) ? (int) (long) d.marks.getOrDefault(tributeSum(town, empireId), 0L) : 0;
    }

    /** Days left on an open demand. */
    static int tributeDays(MinecraftServer server, UUID town, String empireId) {
        return (int) (long) EmpireRealms.Data.get(server).marks.getOrDefault(tribute(town, empireId), 0L);
    }

    private static void closeDemand(MinecraftServer server, UUID town, String empireId) {
        EmpireRealms.Data d = EmpireRealms.Data.get(server);
        d.marks.remove(tribute(town, empireId));
        d.marks.remove(tributeSum(town, empireId));
        for (ServerPlayer q : EmpireHails.online(server, town))
            Talks.waiting(server, q.getUUID()).removeIf(c -> c.kind() == Calls.Kind.DEMAND && c.empire().equals(empireId));
        d.setDirty();
    }

    /** The town's leader pays the demand, from the purse or the town fund. */
    static boolean payTribute(ServerPlayer p, Town town, String empireId) {
        int sum = tributeOpen(p.server, town.id(), empireId);
        if (sum <= 0 || !dev.primordia.neoforge.civ.Roles.check(p, town, dev.primordia.core.civ.TownRoles.Act.LEAD)) return false;
        if (!Money.payForTown(p, town.id(), sum, MoneyRules.TRIBUTE)) { Notify.bar(p, Notify.Tone.NOTE, "voyage.empire.no_money", Money.text(sum)); return false; }
        closeDemand(p.server, town.id(), empireId);
        Standing.feel(p.server, town.id(), empireId, EmpireDeeds.TRIBUTE_PAID, 1, p);
        return true;
    }

    /** The town's leader refuses the demand. */
    static boolean refuseTribute(ServerPlayer p, Town town, String empireId) {
        if (tributeOpen(p.server, town.id(), empireId) <= 0 || !dev.primordia.neoforge.civ.Roles.check(p, town, dev.primordia.core.civ.TownRoles.Act.LEAD)) return false;
        withhold(p.server, town.id(), empireId, p);
        return true;
    }

    /**
     * Tribute withheld, refused or let run out: remembered, and it counts as their warning, so the empire's next
     * turn may declare war from the next day if the town is under its line (brief I decides that, not this).
     */
    private static void withhold(MinecraftServer server, UUID town, String empireId, @javax.annotation.Nullable ServerPlayer by) {
        closeDemand(server, town, empireId);
        EmpireRealms.Data d = EmpireRealms.Data.get(server);
        d.marks.putIfAbsent(Talks.mark("warn", town, empireId), WorldClock.day(server));
        Standing.feel(server, town, empireId, EmpireDeeds.TRIBUTE_WITHHELD, 1, by);
        if (by == null) Empires.tell(server, town, Notify.Tone.DANGER, "voyage.deal.tribute.lapsed", Empires.get(empireId).map(Empire::name).orElse(""));
    }

    /** Peace ends any demand of the war that was: the next war may bring a fresh one. */
    static void peace(MinecraftServer server, UUID town, String empireId) {
        EmpireRealms.Data d = EmpireRealms.Data.get(server);
        if (d.marks.remove(tribute(town, empireId)) != null | d.marks.remove(tributeSum(town, empireId)) != null) d.setDirty();
    }

    /** A dawn: each open demand loses a day if someone of its town is on, and is withheld when none are left. */
    static void demands(MinecraftServer server) {
        EmpireRealms.Data d = EmpireRealms.Data.get(server);
        for (String key : java.util.List.copyOf(d.marks.keySet())) {
            if (!key.startsWith("tribute|")) continue;
            String[] parts = key.split("\\|", 3);
            if (parts.length < 3) continue;
            UUID town;
            try { town = UUID.fromString(parts[1]); } catch (IllegalArgumentException ex) { continue; }
            int left = Deals.tributeLeft((int) (long) d.marks.get(key), !EmpireHails.online(server, town).isEmpty());
            if (left > 0) d.marks.put(key, (long) left);
            else withhold(server, town, parts[2], null);
        }
        d.setDirty();
    }

    // ---- an empire's gift of money (decomp check, item 1) -----------------------------------------------------

    private static String purse(UUID town, String empireId) { return Talks.mark("purse", town, empireId); }

    private static String purseSum(UUID town, String empireId) { return Talks.mark("purse_sum", town, empireId); }

    private static final dev.primordia.neoforge.util.ServerScoped<java.util.concurrent.atomic.AtomicReference<Boolean>> purseRolled =
            dev.primordia.neoforge.util.ServerScoped.of(() -> new java.util.concurrent.atomic.AtomicReference<>(null)); // memory-only: a test's forced roll

    static void forTestsPurseRoll(MinecraftServer server, Boolean yes) {
        purseRolled.get().set(yes);
    }

    /**
     * A dawn: an empire that likes a town with someone on may offer it money, at most once in
     * {@link Deals#PURSE_DAYS}. The offer waits on the screen for {@link Deals#PURSE_WAITS} days played.
     */
    static void purses(MinecraftServer server) {
        pursesRunOut(server);
        EmpireRealms.Data d = EmpireRealms.Data.get(server);
        long today = WorldClock.day(server);
        for (Town t : TownSavedData.get(server).all()) {
            if (EmpireHails.online(server, t.id()).isEmpty()) continue;
            for (var x : EmpireRealms.everyone(server).entrySet()) {
                String id = x.getKey();
                Empire e = x.getValue();
                if (e.core() || d.marks.containsKey(purseSum(t.id(), id))) continue;
                if (!dev.primordia.neoforge.faction.Relations.ledger(server).known(dev.primordia.core.faction.Side.town(t.id()), Empire.side(id))) continue;
                Long last = d.marks.get(purse(t.id(), id));
                if (last != null && today - last < Deals.PURSE_DAYS) continue;
                Relation r = Empires.relation(server, t.id(), id);
                var quirk = EmpireMinds.means(server, id).quirk();
                double chance = Deals.purseChance(quirk == dev.primordia.core.voyage.mind.Quirk.GENEROUS, r.meter(), r.stance() == Stance.WAR);
                Boolean forced = purseRolled.get().get();
                boolean yes = forced != null ? forced && chance > 0 : Deals.roll(Deals.seed(t.id().toString(), id + "|purse", today)) < chance;
                if (!yes) continue;
                int sum = Deals.purse(tier(server, id, e), quirk.gifts);
                d.marks.put(purse(t.id(), id), today);
                d.marks.put(purseSum(t.id(), id), (long) sum);
                d.marks.put(purseLeft(t.id(), id), (long) Deals.PURSE_WAITS);
                Talks.callTown(server, t.id(), id, Calls.Kind.PURSE, String.valueOf(sum), 0);
            }
        }
        d.setDirty();
    }

    /** The sum an empire offers the town, or 0 for none. */
    static int purseOpen(MinecraftServer server, UUID town, String empireId) {
        return (int) (long) EmpireRealms.Data.get(server).marks.getOrDefault(purseSum(town, empireId), 0L);
    }

    /** Taken by the leader, the money goes to the town fund and the empire remembers it kindly. */
    static boolean answerPurse(ServerPlayer p, Town town, String empireId, boolean take) {
        EmpireRealms.Data d = EmpireRealms.Data.get(p.server);
        int sum = purseOpen(p.server, town.id(), empireId);
        if (sum <= 0 || !dev.primordia.neoforge.civ.Roles.check(p, town, dev.primordia.core.civ.TownRoles.Act.LEAD)) return false;
        closePurse(p.server, town.id(), empireId);
        if (take) {
            Money.earnFund(p.server, town.id(), sum, MoneyRules.EMPIRE_GIFT);
            Standing.feel(p.server, town.id(), empireId, EmpireDeeds.GIFT_ACCEPTED, 1, p);
        }
        return true;
    }

    /** An offer of money ends: its marks and calls go. */
    private static void closePurse(MinecraftServer server, UUID town, String empireId) {
        EmpireRealms.Data d = EmpireRealms.Data.get(server);
        d.marks.remove(purseSum(town, empireId));
        d.marks.remove(purseLeft(town, empireId));
        for (ServerPlayer q : EmpireHails.online(server, town))
            Talks.waiting(server, q.getUUID()).removeIf(c -> c.kind() == Calls.Kind.PURSE && c.empire().equals(empireId));
        d.setDirty();
    }

    private static String purseLeft(UUID town, String empireId) { return Talks.mark("purse_left", town, empireId); }

    /**
     * A dawn for open offers of money: each loses a day if someone of its town is on, and is taken back when
     * none are left, when the two are at war, or when the town is gone.
     */
    private static void pursesRunOut(MinecraftServer server) {
        EmpireRealms.Data d = EmpireRealms.Data.get(server);
        for (String key : java.util.List.copyOf(d.marks.keySet())) {
            if (!key.startsWith("purse_sum|")) continue;
            String[] parts = key.split("\\|", 3);
            if (parts.length < 3) continue;
            UUID town;
            try { town = UUID.fromString(parts[1]); } catch (IllegalArgumentException ex) { continue; }
            String id = parts[2];
            boolean gone = TownSavedData.get(server).get(town).isEmpty();
            if (gone || Empires.relation(server, town, id).stance() == Stance.WAR) { closePurse(server, town, id); continue; }
            int left = Deals.tributeLeft((int) (long) d.marks.getOrDefault(purseLeft(town, id), (long) Deals.PURSE_WAITS), !EmpireHails.online(server, town).isEmpty());
            if (left > 0) d.marks.put(purseLeft(town, id), (long) left);
            else closePurse(server, town, id);
        }
        d.setDirty();
    }

    /** Tests: an offer of money set down for any town id, real or not. */
    static void forTestsPurse(MinecraftServer server, UUID town, String empireId, int sum) {
        EmpireRealms.Data d = EmpireRealms.Data.get(server);
        d.marks.put(purseSum(town, empireId), (long) sum);
        d.marks.put(purseLeft(town, empireId), (long) Deals.PURSE_WAITS);
        d.setDirty();
    }

    // ---- an ally's strike (brief H2, section 7) ---------------------------------------------------------------

    /** A post an ally could strike: the star, whose it is, the price, and whether a raid is on there already. */
    record Target(int star, String empire, int price, boolean busy) {}

    /**
     * Up to {@link Deals#STRIKE_TARGETS} stars an ally could strike for the town, nearest the ally's home first: posts of
     * empires neither of them is allied with. Never a star with any town's colony or home on it, so no attack is
     * ever bought on players.
     */
    static java.util.List<Target> strikeTargets(MinecraftServer server, UUID town, String allyId) {
        Galaxy g = Galaxies.galaxy(server);
        EmpireGen.Realm realm = EmpireRealms.realms(server).get(allyId);
        if (realm == null) return java.util.List.of();
        Star home = g.star(realm.home()).orElse(null);
        if (home == null) return java.util.List.of();
        java.util.Set<Integer> players = new java.util.TreeSet<>(EmpireRealms.townStars(server).keySet());
        EmpireRealms.colonies(server, (star, t) -> players.add(star));
        var ledger = dev.primordia.neoforge.faction.Relations.ledger(server);
        java.util.Set<Integer> busy = new java.util.TreeSet<>();
        EmpireRealms.Data.get(server).raids.forEach(r -> busy.add(r.star()));
        java.util.Map<String, Integer> postsAt = new java.util.HashMap<>();
        Empires.owners(server).forEach((planet, owner) -> postStar(g, planet).ifPresent(a -> postsAt.merge(a + "|" + owner, 1, Integer::sum)));
        java.util.List<Target> out = new java.util.ArrayList<>();
        EmpireRealms.land(server).entrySet().stream()
                .filter(x -> !x.getValue().equals(allyId) && !x.getValue().startsWith(EmpireLand.TOWN) && !players.contains(x.getKey()))
                .filter(x -> Empires.get(x.getValue()).filter(v -> !v.core()).isPresent())
                .filter(x -> ledger.get(dev.primordia.core.faction.Side.town(town), Empire.side(x.getValue())).stance() != Stance.ALLIED)
                .filter(x -> ledger.get(Empire.side(allyId), Empire.side(x.getValue())).stance() != Stance.ALLIED)
                .filter(x -> g.star(x.getKey()).isPresent())
                .sorted(java.util.Comparator.comparingDouble((java.util.Map.Entry<Integer, String> x) -> home.distance(g.star(x.getKey()).orElseThrow())).thenComparingInt(java.util.Map.Entry::getKey))
                .limit(Deals.STRIKE_TARGETS)
                .forEach(x -> {
                    String victim = x.getValue();
                    int price = Deals.strikeAfter(Deals.strikePrice(EmpireMinds.means(server, victim).arms(), postsAt.getOrDefault(x.getKey() + "|" + victim, 0)),
                            EmpireRealms.Data.get(server).strikeFails.getOrDefault(Empires.key(town, allyId), 0));
                    out.add(new Target(x.getKey(), victim, price, busy.contains(x.getKey())));
                });
        return out;
    }

    /** The star a post's planet is at: a fixed planet by its star's role, a star's own planet by its id. */
    private static java.util.OptionalInt postStar(Galaxy g, String planet) {
        java.util.OptionalInt own = dev.primordia.core.galaxy.PlanetId.ofDimension(planet).map(dev.primordia.core.galaxy.StarPlanets::star).orElse(java.util.OptionalInt.empty());
        if (own.isPresent()) return own;
        var fixed = Planets.get(planet).filter(pl -> pl.starRole() != Star.Role.NONE);
        return fixed.isPresent() ? java.util.OptionalInt.of(g.role(fixed.get().starRole()).address()) : java.util.OptionalInt.empty();
    }

    /** A raid is settled: if a town paid for it, the ally's next costs more for a failure, and its first price again for a win. */
    static void struck(MinecraftServer server, String raider, String star, boolean won) {
        EmpireRealms.Data d = EmpireRealms.Data.get(server);
        String payer = d.paidStrikes.remove(raider + "|" + star.substring(dev.primordia.core.galaxy.EmpireLand.STAR.length()));
        if (payer == null) return;
        if (won) d.strikeFails.remove(payer);
        else d.strikeFails.merge(payer, 1, Integer::sum);
        d.setDirty();
    }

    /** How many of an ally's strikes have failed a town, once it has paid for the raid under way at a star if {@code paid}. */
    public static int forTestsFails(MinecraftServer server, UUID town, String allyId, int star, boolean paid) {
        EmpireRealms.Data d = EmpireRealms.Data.get(server);
        if (paid) d.paidStrikes.put(allyId + "|" + star, Empires.key(town, allyId));
        return d.strikeFails.getOrDefault(Empires.key(town, allyId), 0);
    }

    /**
     * The leader pays an ally to strike one of the targets, once a day: the ally raids it, as its own turn would. A
     * post already under raid, or one the ally can't raid, is refused before anything is paid; should the raid still
     * fail, the price goes back to whichever paid it, the town fund or the purse.
     */
    static Optional<String> strike(ServerPlayer p, UUID town, String allyId, Empire ally, int index) {
        MinecraftServer server = p.server;
        Town t = TownSavedData.get(server).get(town).orElse(null);
        if (t == null || !dev.primordia.neoforge.civ.Roles.check(p, t, dev.primordia.core.civ.TownRoles.Act.LEAD)) return Optional.empty();
        if (Empires.relation(server, town, allyId).stance() != Stance.ALLIED) return Optional.empty();
        String asked = Empires.key(town, allyId) + "|strike";
        if (askedToday(server, asked)) { Notify.bar(p, Notify.Tone.NOTE, "voyage.deal.strike.asked", ally.name()); return Optional.empty(); }
        java.util.List<Target> targets = strikeTargets(server, town, allyId);
        if (index < 0 || index >= targets.size()) return Optional.empty();
        Target target = targets.get(index);
        if (target.busy() || !EmpireMinds.raidable(server, allyId, target.star())) { Notify.bar(p, Notify.Tone.NOTE, "voyage.deal.strike.busy"); return Optional.empty(); }
        var payer = Money.payer(p, town, target.price());
        if (payer.isEmpty()) { Notify.bar(p, Notify.Tone.NOTE, "voyage.empire.no_money", Money.text(target.price())); return Optional.empty(); }
        if (!Money.payForTown(p, town, target.price(), MoneyRules.STRIKE)) return Optional.empty();
        if (!EmpireMinds.raid(server, allyId, target.star())) {
            refund(p, town, target.price(), payer, MoneyRules.STRIKE);
            return Optional.empty();
        }
        markToday(server, asked);
        EmpireRealms.Data.get(server).paidStrikes.put(allyId + "|" + target.star(), Empires.key(town, allyId));
        // The victim knows who paid: a lighter grudge than raiding it yourself.
        if (dev.primordia.neoforge.faction.Relations.ledger(server).known(dev.primordia.core.faction.Side.town(town), Empire.side(target.empire())))
            Standing.feel(server, town, target.empire(), EmpireDeeds.RAIDED, Deals.STRIKE_PAID_GRUDGE, p);
        String star = Galaxies.galaxy(server).star(target.star()).map(Star::name).orElse("");
        Notify.chat(p, Notify.Tone.NEWS, "voyage.deal.strike.made", ally.name(), Empires.get(target.empire()).map(Empire::name).orElse(""), star);
        return Optional.of("strike");
    }

    /** What the deals' second part adds to the hail screen. */
    static void screenDemands(CompoundTag t, ServerPlayer p, UUID town, String empireId) {
        MinecraftServer server = p.server;
        int tribute = tributeOpen(server, town, empireId);
        if (tribute > 0) {
            t.putInt("Tribute", tribute);
            t.putInt("TributeDays", tributeDays(server, town, empireId));
        }
        int purse = purseOpen(server, town, empireId);
        if (purse > 0) t.putInt("Purse", purse);
        if (Empires.relation(server, town, empireId).stance() == Stance.ALLIED) {
            net.minecraft.nbt.ListTag list = new net.minecraft.nbt.ListTag();
            Galaxy g = Galaxies.galaxy(server);
            for (Target x : strikeTargets(server, town, empireId)) {
                CompoundTag row = new CompoundTag();
                row.putString("Star", g.star(x.star()).map(Star::name).orElse(""));
                row.putString("Empire", Empires.get(x.empire()).map(Empire::name).orElse(""));
                row.putInt("Price", x.price());
                row.putBoolean("Busy", x.busy());
                list.add(row);
            }
            t.put("Strikes", list);
            t.putBoolean("StrikeAsked", askedToday(server, Empires.key(town, empireId) + "|strike"));
        }
    }
}
