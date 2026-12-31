package dev.primordia.neoforge.voyage;

import dev.primordia.api.event.DeedEvent;
import dev.primordia.core.civ.Town;
import dev.primordia.core.faction.Relation;
import dev.primordia.core.faction.Side;
import dev.primordia.core.faction.Stance;
import dev.primordia.core.galaxy.EmpireGen;
import dev.primordia.core.galaxy.EmpireLand;
import dev.primordia.core.galaxy.Galaxy;
import dev.primordia.core.galaxy.Star;
import dev.primordia.core.money.MoneyRules;
import dev.primordia.core.voyage.Empire;
import dev.primordia.core.voyage.EmpireDeeds;
import dev.primordia.core.voyage.EmpirePolitics;
import dev.primordia.core.voyage.EmpireRules;
import dev.primordia.core.voyage.Spice;
import dev.primordia.core.voyage.SpiceRules;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.data.GenomeCodecs;
import dev.primordia.neoforge.faction.Relations;
import dev.primordia.neoforge.money.Money;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.common.NeoForge;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * What a town can do with an empire beyond selling and stances: meet it, sign a trade pact, open an embassy, demand
 * tribute, gain a star and borrow a ship; and what each dawn does to all of that. The rules are in
 * {@link EmpireRules}; {@link Empires#act} checks where the player is and passes on what isn't a sale or a stance.
 */
public final class EmpireHails {
    private EmpireHails() {}

    static List<ServerPlayer> online(MinecraftServer server, UUID town) {
        Town t = TownSavedData.get(server).get(town).orElse(null);
        List<ServerPlayer> out = new ArrayList<>();
        if (t != null) for (UUID m : RivalCities.members(server, t)) if (server.getPlayerList().getPlayer(m) != null) out.add(server.getPlayerList().getPlayer(m));
        return out;
    }

    /** Tells the badges of something done by these players. */
    static void post(Iterable<ServerPlayer> by, String deed, String subject) {
        for (ServerPlayer p : by) NeoForge.EVENT_BUS.post(new DeedEvent(p, deed, subject));
    }

    // ---- meeting, and what they hear of you -------------------------------------------------------------------

    /**
     * A player speaks to an empire. The first of their town to do so makes contact, and is written down. The first
     * dealing in a day is remembered: {@code spoke} for a hail, {@code visit} for a landing at their post.
     */
    static void meet(ServerPlayer p, UUID town, String empireId, Empire e, String kind) {
        EmpireRealms.Data d = EmpireRealms.Data.get(p.server);
        Empires.relation(p.server, town, empireId);
        String key = Empires.key(town, empireId);
        if (!d.contacts.containsKey(key)) {
            var c = new EmpireRealms.Contact(p.getGameProfile().getName(), WorldClock.day(p.server));
            d.contacts.put(key, c);
            var first = d.contacts.putIfAbsent(empireId, c);
            if (first == null) Notify.toast(p, "voyage.toast.contact", Notify.text("voyage.empire.contact_first", e.name()));
            Empires.tell(p.server, town, Notify.Tone.NEWS, "voyage.empire.contact", c.player(), e.name());
            post(online(p.server, town), DeedEvent.EMPIRE_MET, empireId);
            if (!e.core()) FirstMeetings.how(p).ifPresent(heard -> {
                String won = EndingGifts.met(p, town) ? EmpireDeeds.UNION_ENDED : heard; // the first one ever makes more of a union
                Standing.feel(p.server, town, empireId, won, 1, null);
                VoyageMoments.greets(p, town, empireId, e, won);
            });
        }
        deal(p, town, empireId, kind);
    }

    /** Marks today's dealing as had, so a test's exact meter isn't moved by the day's first word. */
    public static void forTestsDealt(MinecraftServer server, UUID town, String empireId) {
        EmpireRealms.Data d = EmpireRealms.Data.get(server);
        d.dealt.put(Empires.key(town, empireId), WorldClock.day(server));
        d.setDirty();
    }

    /** A town had dealings with an empire: the first in a day is remembered. */
    private static void deal(ServerPlayer p, UUID town, String empireId, String kind) {
        EmpireRealms.Data d = EmpireRealms.Data.get(p.server);
        long today = WorldClock.day(p.server);
        Long before = d.dealt.put(Empires.key(town, empireId), today);
        d.setDirty();
        if (before != null && before == today) return;
        Standing.feel(p.server, town, empireId, kind, 1, p);
    }

    /**
     * A town did something the empires hear of ({@link EmpireDeeds}): every one it has met remembers it, each by
     * its own row for the kind.
     *
     * @param by the member who did it, or null
     */
    public static void deed(MinecraftServer server, UUID town, String deed, double size, @javax.annotation.Nullable ServerPlayer by) {
        for (String id : EmpireRealms.realms(server).keySet())
            if (Relations.ledger(server).known(Side.town(town), Empire.side(id))) Standing.feel(server, town, id, deed, size, by);
    }

    public static void deed(MinecraftServer server, UUID town, String deed) {
        deed(server, town, deed, 1, null);
    }

    // ---- what can be asked ------------------------------------------------------------------------------------

    static boolean pact(MinecraftServer server, UUID town, String empireId) {
        return EmpireRealms.Data.get(server).pacts.containsKey(Empires.key(town, empireId));
    }

    private static boolean home(MinecraftServer server, String empireId, Star s) {
        EmpireGen.Realm r = EmpireRealms.realms(server).get(empireId);
        return r != null && r.home() == s.address();
    }

    /** The star that could be bought at this place: one the empire holds. */
    private static Optional<Star> forSale(MinecraftServer server, String place, String empireId) {
        return EmpireRealms.starOf(server, place).filter(s -> empireId.equals(EmpireRealms.land(server).get(s.address())));
    }

    /** The star at this place the empire would sell: one it holds that isn't its home. */
    static Optional<Star> forSaleHere(MinecraftServer server, String place, String empireId) {
        return forSale(server, place, empireId).filter(s -> !home(server, empireId, s));
    }

    /** Whether an empire holds the star of this place, which is where its Shipyard is open. */
    static boolean holds(MinecraftServer server, String place, String empireId) {
        return forSale(server, place, empireId).isPresent();
    }

    /** Why each option is refused now, by the act that asks for it; "" for one that isn't. */
    private static Map<String, String> refusals(ServerPlayer p, UUID town, String place, String empireId, Empire e) {
        MinecraftServer server = p.server;
        EmpireRealms.Data d = EmpireRealms.Data.get(server);
        Relation r = Empires.relation(server, town, empireId);
        String key = Empires.key(town, empireId);
        int money = Money.reach(p, town); // the town's fund or their own purse
        Optional<Star> sale = forSale(server, place, empireId);
        Long asked = d.demands.get(key);
        return Map.of(
                "pact", EmpireRules.pactRefusal(e, r.stance(), r.meter(), d.pacts.containsKey(key))
                        .or(() -> dev.primordia.core.voyage.Deals.pactRoom(EmpireDeals.pactsHeld(server, town), Deeds.rank(p))).orElse(""),
                "embassy", EmpireRules.embassyRefusal(e, r.stance(), d.embassies.contains(key), Embassies.open(p), money).orElse(""),
                "demand", EmpireRules.demandRefusal(e, r.stance(), asked == null ? -1 : WorldClock.day(server) - asked).orElse(""),
                "star", starRefusal(server, town, empireId, e, r, sale, money),
                "ship", r.stance() != Stance.ALLIED ? "no_ally" : GloamPeace.grounded(server, town) ? "gloam_peace" : StarInfluence.snubbed(server, town, empireId) ? "snubbed" : d.shipLost.getOrDefault(p.getUUID() + "|" + empireId, -1L) == WorldClock.day(server) ? "ship_tomorrow" : "",
                "monolith", EmpireRules.monolithRefusal(e, r.stance(), money).orElse(""));
    }

    /** Why no offer can be made for the star here, or "": a pact whose bar is full, a star not their home, the purse for the least offer. */
    private static String starRefusal(MinecraftServer server, UUID town, String empireId, Empire e, Relation r, Optional<Star> sale, int money) {
        if (sale.isEmpty() || r.stance() == Stance.WAR || !pact(server, town, empireId)) return "not_offered";
        if (home(server, empireId, sale.get())) return "home_star";
        if (EmpireDeals.bar(server, town, empireId) < dev.primordia.core.voyage.Deals.BAR_FULL) return "bar_filling";
        return money < EmpireDeals.starOffers()[0] ? "no_money" : "";
    }

    /** Does one of the acts above, or hands in a job ({@code arg} is its place in the list). */
    static boolean act(ServerPlayer p, UUID town, String place, String empireId, Empire e, String act, String arg) {
        MinecraftServer server = p.server;
        if (act.equals("drop")) return !e.core() && JobDeeds.drop(p, town, empireId, index(arg));
        if (act.equals("job")) return !e.core() && Empires.relation(server, town, empireId).stance() != Stance.WAR && Jobs.handIn(p, town, empireId, index(arg));
        if (act.equals("mend")) return EmpireYards.mend(p, empireId, e);
        if (act.equals("charge")) return WorldBreaker.buy(p, town, empireId, e);
        if (act.equals("refill")) return EmpireYards.refill(p, empireId, e);
        if (act.equals("licence") || act.equals("buyship")) return EmpireYards.act(p, town, place, empireId, e, act, arg);
        Map<String, String> refusals = refusals(p, town, place, empireId, e);
        if (!refusals.containsKey(act)) return false;
        if (!refusals.get(act).isEmpty()) {
            Notify.bar(p, Notify.Tone.NOTE, "voyage.hail.no." + refusals.get(act), e.name());
            return false;
        }
        EmpireRealms.Data d = EmpireRealms.Data.get(server);
        String key = Empires.key(town, empireId);
        d.setDirty();
        switch (act) {
            case "pact" -> {
                d.pacts.put(key, 0);
                Empires.tell(server, town, Notify.Tone.NEWS, "voyage.hail.pact", e.name());
            }
            case "embassy" -> {
                if (!Money.payForTown(p, town, EmpireRules.EMBASSY_PRICE, MoneyRules.EMBASSY)) return false;
                Empires.give(p, Embassies.ITEM.get(), 1);
                Notify.chat(p, Notify.Tone.NEWS, "voyage.embassy.bought", dev.primordia.core.voyage.FriendlyTools.REACH, e.name());
            }
            case "demand" -> {
                d.demands.put(key, WorldClock.day(server));
                int allies = (int) Relations.ledger(server).relationsOf(Side.town(town)).entrySet().stream()
                        .filter(x -> x.getKey().is(Empire.SIDE) && x.getValue().stance() == Stance.ALLIED).count();
                int theirs = EmpireLand.of(EmpireRealms.land(server), empireId).size();
                int ours = (int) EmpireRealms.townStars(server).values().stream().filter(town::equals).count();
                boolean met = EmpireRules.givesIn(e, theirs, ours, allies, d.wins.getOrDefault(town.toString(), 0));
                Talks.flag(p, met);
                // They give in, or don't; either way they remember being asked, the more so for giving in.
                Standing.feel(server, town, empireId, EmpireDeeds.DEMANDED, met ? (double) EmpireRules.DEMAND_MET / EmpireRules.DEMAND_REFUSED : 1, p);
                if (dev.primordia.core.faction.Memories.pushedTooFar(Standing.bond(server, town, empireId).asked, WorldClock.day(server)))
                    Standing.feel(server, town, empireId, EmpireDeeds.PUSHED_TOO_FAR, 1, p);
                if (met) {
                    Spice s = Empires.tributeSpice(server, empireId);
                    Empires.give(p, Empires.item(s), EmpireRules.DEMAND_LOTS * SpiceRules.LOT);
                    Notify.chat(p, Notify.Tone.NEWS, "voyage.hail.demand_met", e.name(), EmpireRules.DEMAND_LOTS * SpiceRules.LOT, Component.translatable(Empires.item(s).getDescriptionId()));
                } else Notify.chat(p, Notify.Tone.DANGER, "voyage.hail.demand_refused", e.name());
            }
            case "star" -> {
                Star s = forSale(server, place, empireId).orElseThrow();
                Optional<String> said = EmpireDeals.star(p, town, empireId, e, s, index(arg));
                if (said.isEmpty()) return false;
                Talks.said(p, said.get());
                return true; // answered, sold or not
            }
            case "monolith" -> {
                if (!Money.payForTown(p, town, EmpireRules.MONOLITH_PRICE, MoneyRules.MONOLITH)) return false;
                Empires.give(p, Voyage.MONOLITH_ITEM.get(), 1);
                Notify.chat(p, Notify.Tone.NEWS, "voyage.hail.monolith", e.name());
            }
            default -> {
                if (d.lent.remove(p.getUUID() + "|" + empireId)) {
                    EmpireShips.sendHome(p, empireId);
                    Notify.chat(p, Notify.Tone.NOTE, "voyage.hail.ship_home", e.name());
                } else {
                    EmpireShips.lend(p, empireId, e);
                    Talks.flag(p, true);
                }
            }
        }
        return true;
    }

    static int index(String arg) {
        try {
            return Integer.parseInt(arg);
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    /** A star passes from an empire to a town: {@code how} is bought, given, ceded or won. */
    static void gain(MinecraftServer server, UUID town, String empireId, int star, String how) {
        EmpireRealms.give(server, star, town, how.equals("bought"));
        Empires.addNews(server, new EmpirePolitics.Event(EmpirePolitics.Kind.STAR_GIVEN, empireId, EmpireLand.TOWN + town, EmpireLand.STAR + star, WorldClock.day(server)));
        Empires.tell(server, town, Notify.Tone.NEWS, "voyage.hail.star_" + how, Empires.get(empireId).map(Empire::name).orElse("?"), Galaxies.galaxy(server).star(star).map(Star::name).orElse("?"));
        if (!how.equals("ceded") && !HqFights.winning(empireId)) VoyageMoments.starWon(server, town, empireId, star, how);
    }

    /**
     * An empire that has lost its third war party gives up a star: the one they fell at if it holds that, else its
     * nearest to there. Never its home, so an empire with nothing else cedes nothing.
     */
    static boolean cede(MinecraftServer server, UUID town, String empireId, String place) {
        EmpireGen.Realm realm = EmpireRealms.realms(server).get(empireId);
        Star at = EmpireRealms.starOf(server, place).orElse(null);
        if (realm == null || at == null) return false;
        Optional<Integer> star = EmpireLand.border(Galaxies.galaxy(server), EmpireRealms.land(server), realm, List.of(at.address()));
        star.ifPresent(s -> {
            gain(server, town, empireId, s, "ceded");
            VoyageMoments.ceded(server, town, empireId, List.of(s));
            Standing.feel(server, town, empireId, EmpireDeeds.TOOK_STAR);
        });
        return star.isPresent();
    }

    /** War was declared between a town and an empire: what they had agreed is over. */
    static void war(MinecraftServer server, UUID town, String empireId) {
        EmpireRealms.Data d = EmpireRealms.Data.get(server);
        String key = Empires.key(town, empireId);
        d.pacts.remove(key);
        d.embassies.remove(key);
        d.embassyAt.remove(key);
        d.setDirty();
        StarWars.afresh(server, town, empireId);
    }

    // ---- dawn -------------------------------------------------------------------------------------------------

    /** A dawn for every town: long allies give, but only while someone of the town is on. */
    static void dawn(MinecraftServer server, long day) {
        EmpireRealms.Data d = EmpireRealms.Data.get(server);
        Galaxy g = Galaxies.galaxy(server);
        for (Town t : TownSavedData.get(server).all()) {
            boolean on = !online(server, t.id()).isEmpty();
            for (var x : EmpireRealms.realms(server).entrySet()) {
                Side a = Side.town(t.id()), b = Empire.side(x.getKey());
                if (!Relations.ledger(server).known(a, b)) continue;
                Relation r = Relations.get(server, a, b);
                // An embassy's day and fading memories are Standing.dawn's.
                if (!on) continue;
                if (r.stance() == Stance.ALLIED) StarInfluence.dawn(server, t.id(), x.getValue());
                Homes.dawn(server, t.id(), x.getValue(), r);
            }
        }
        // A town that is gone holds nothing.
        dev.primordia.neoforge.voyage.people.PeopleStars.dawn(server);
        EmpireRealms.land(server).values().removeIf(h -> h.startsWith(EmpireLand.TOWN) && TownSavedData.get(server).get(UUID.fromString(h.substring(EmpireLand.TOWN.length()))).isEmpty());
        d.setDirty();
    }

    /** Once a second: the Gloam come for a pilot in orbit of a star by their border, once a day, while at war and until their town lights the Kiln. */
    static void second(ServerPlayer p) {
        Talks.second(p);
        EmpireShips.second(p);
        EmpireFleets.second(p);
        BountyHunts.second(p);
        Star at = Galaxies.orbiting(p).orElse(null);
        var gloam = Empires.core().orElse(null);
        Town town = Voyage.town(p).orElse(null);
        if (at == null || gloam == null || town == null || p.isCreative()) return;
        EmpireRealms.Data d = EmpireRealms.Data.get(p.server);
        long today = WorldClock.day(p.server);
        if (d.raided.getOrDefault(p.getUUID().toString(), -1L) == today || PlanetLife.kilnLit(p.server, town.id()) || !EmpireLand.bordersGloam(Galaxies.galaxy(p.server), at)
                || Empires.relation(p.server, town.id(), gloam.getKey()).stance() != Stance.WAR) return;
        d.raided.put(p.getUUID().toString(), today);
        d.setDirty();
        if (Voids.spawnCorsairs(p, EmpireRules.GLOAM_RAID, true) > 0) Notify.chat(p, Notify.Tone.DANGER, "voyage.empire.gloam_raid", gloam.getValue().name(), at.name());
    }

    // ---- the screen -------------------------------------------------------------------------------------------

    /** Adds what the hail screen shows beyond prices and stances. */
    static void screen(CompoundTag t, ServerPlayer p, UUID town, String place, String empireId, Empire e) {
        MinecraftServer server = p.server;
        EmpireRealms.Data d = EmpireRealms.Data.get(server);
        String key = Empires.key(town, empireId);
        t.put("About", EmpireRealms.describe(e, EmpireLand.of(EmpireRealms.land(server), empireId).size()));
        t.putString("Craves", e.craves());
        EmpireRealms.starOf(server, place).ifPresent(s -> t.putString("Star", s.name()));
        GenomeCodecs.GENOME.encodeStart(NbtOps.INSTANCE, EmpireRealms.body(server.overworld(), empireId)).result().ifPresent(g -> t.put("Body", g));
        d.firstContact(empireId).ifPresent(c -> {
            t.putString("MetBy", c.player());
            t.putLong("MetDay", c.day());
        });
        CompoundTag no = new CompoundTag();
        refusals(p, town, place, empireId, e).forEach(no::putString);
        t.put("No", no);
        if (d.pacts.containsKey(key)) t.putInt("Pact", EmpireDeals.bar(server, town, empireId)); // the bar toward a star, 0 to 100
        t.putBoolean("Embassy", d.embassies.contains(key));
        t.putBoolean("Ship", d.lent.contains(p.getUUID() + "|" + empireId));
        EmpireDeals.screen(t, p, town, place, empireId, e);
        if (!e.core()) {
            t.put("Jobs", Jobs.rows(p, town, empireId));
            t.put("Yard", EmpireYards.screen(p, town, place, empireId, e));
        }
        Talks.screen(t, p, town, place, empireId, e);
    }

    /** The hail screen with no world open, for pictures: the first generated empire of a temperament, or a written one by id. */
    public static CompoundTag devScreen(String who) {
        return devScreen(who, "wary", 46);
    }

    /** The same in a mood, at a standing. */
    public static CompoundTag devScreen(String who, String mood, int meter) {
        java.util.Map<String, Empire> all = new java.util.LinkedHashMap<>(Empires.all());
        Galaxy g = Galaxies.devGalaxy();
        Map<Integer, String> land = EmpireRealms.devLand(g, 42, all);
        String id = all.containsKey(who) ? who : all.entrySet().stream().filter(x -> x.getKey().startsWith(EmpireGen.ID) && x.getValue().trait().equals(who)).findFirst().orElseThrow().getKey();
        Empire e = all.get(id);
        List<Integer> stars = EmpireLand.of(land, id);
        Star at = g.star(stars.get(stars.size() - 1)).orElseThrow();
        CompoundTag t = new CompoundTag();
        t.putString("Planet", EmpireLand.STAR + at.address());
        t.putString("Empire", id);
        t.putString("Star", at.name());
        t.putInt("Meter", meter);
        t.putString("Stance", mood.equals("hostile") ? "WAR" : "NEUTRAL");
        CompoundTag talk = new CompoundTag();
        var feels = java.util.Arrays.stream(dev.primordia.core.voyage.talk.Mood.values()).filter(x -> x.id.equals(mood)).findFirst().orElse(dev.primordia.core.voyage.talk.Mood.WARY);
        Map<String, String> names = Map.of("empire", e.name(), "town", "Harbour", "player", "Steve", "spice", e.craves().isEmpty() ? "" : "{spice}", "star", at.name(), "other", "");
        talk.putString("Mood", feels.id);
        talk.putString("Line", dev.primordia.core.voyage.talk.TalkLines.pick(dev.primordia.core.voyage.talk.TalkLines.all(), dev.primordia.core.voyage.talk.Say.GREET,
                new dev.primordia.core.voyage.talk.TalkLines.Who(e.trait(), feels, mood.equals("hostile") ? "war" : "neutral", ""), 1, "", names).orElse(""));
        talk.putFloat("Pitch", 1f);
        talk.putLong("Today", 14);
        ListTag heard = new ListTag(), next = new ListTag();
        String[][] remembered = {{"gift", "8", "Steve", "0"}, {"spoke", "5", "Alex", "1"}, {"chart_star", "2", "Steve", "0"}};
        for (String[] h : remembered) {
            CompoundTag x = new CompoundTag();
            x.putString("What", h[0]);
            x.putDouble("Value", Double.parseDouble(h[1]));
            x.putLong("Day", 14);
            x.putString("By", h[2]);
            x.putBoolean("Fading", true);
            x.putBoolean("Capped", h[3].equals("1"));
            heard.add(x);
        }
        talk.putInt("Fit", 6);
        talk.putString("Philosophy", "merchant");
        talk.putString("Band", dev.primordia.core.voyage.talk.TalkRules.band(meter).name().toLowerCase(java.util.Locale.ROOT));
        for (var st : dev.primordia.core.voyage.talk.TalkRules.next(e, mood.equals("hostile") ? Stance.WAR : Stance.NEUTRAL, meter, true, 1)) {
            CompoundTag x = new CompoundTag();
            x.putString("Id", st.id());
            x.putInt("At", st.at());
            x.putInt("Away", st.away());
            next.add(x);
        }
        talk.put("Memories", heard);
        talk.put("Next", next);
        talk.putInt("GiftAny", EmpireRules.GIFT_LOT);
        talk.putInt("GiftCraved", EmpireRules.GIFT_CRAVED);
        t.put("Talk", talk);
        t.putBoolean("Trades", true);
        t.putBoolean("Gifts", true);
        t.putInt("Balance", 3_200);
        t.putInt("Fund", 10_500);
        t.putBoolean("Spends", true);
        t.putString("TownName", "Saltmere");
        ListTag rows = new ListTag();
        for (Spice s : Spice.values()) {
            CompoundTag r = new CompoundTag();
            r.putString("Spice", s.id);
            r.putInt("Pays", s.base + (s.id.equals(e.craves()) ? 200 : 0));
            r.putInt("Held", s.ordinal() * 5 % 13);
            r.putInt("Glut", s.ordinal() == 2 ? 3 : 0);
            rows.add(r);
        }
        t.put("Rows", rows);
        t.putString("Native", "moonsalt");
        t.putInt("Asks", 450);
        t.putInt("Stock", 4);
        t.putString("Craves", e.craves());
        t.put("About", EmpireRealms.describe(e, stars.size()));
        GenomeCodecs.GENOME.encodeStart(NbtOps.INSTANCE, EmpireRealms.devBody(e, id.hashCode())).result().ifPresent(b -> t.put("Body", b));
        t.putString("MetBy", "Steve");
        t.putLong("MetDay", 11);
        CompoundTag no = new CompoundTag(), asks = new CompoundTag();
        no.putString("star", "not_offered");
        no.putString("ship", "no_ally");
        asks.putString("ALLY", "too_cold");
        t.put("No", no);
        t.put("Asks?", asks);
        t.putInt("Pact", 40);
        t.put("StarOffers", new net.minecraft.nbt.IntArrayTag(EmpireDeals.starOffers()));
        t.putInt("StarWorth", dev.primordia.core.voyage.Deals.starWorth(2, 3, 0));
        t.put("GiftMoney", new net.minecraft.nbt.IntArrayTag(new int[]{dev.primordia.core.voyage.Deals.prices(2).gift(0), dev.primordia.core.voyage.Deals.prices(2).gift(1), dev.primordia.core.voyage.Deals.prices(2).gift(2)}));
        t.put("GiftLeft", new net.minecraft.nbt.IntArrayTag(new int[]{6, 2, 1}));
        t.putString("AllyChance", "even");
        t.putInt("PactsHeld", 1);
        t.putInt("PactCap", 2);
        t.putInt("Spend", 3_200);
        ListTag jobs = new ListTag();
        jobs.add(Jobs.row(new dev.primordia.core.voyage.EmpireJob(dev.primordia.core.voyage.EmpireJob.Kind.DELIVER, "emberpepper", 8, 2_000, 5), "", 5));
        jobs.add(Jobs.row(new dev.primordia.core.voyage.EmpireJob(dev.primordia.core.voyage.EmpireJob.Kind.CORSAIRS, "near", 3, Jobs.CORSAIR_JOB_PAY + 300, 6), g.role(Star.Role.NEAR).name(), 3));
        jobs.add(Jobs.row(new dev.primordia.core.voyage.EmpireJob(dev.primordia.core.voyage.EmpireJob.Kind.CONTACT, "primordia:lumen", 1, 1_000, 6), Empires.all().get("primordia:lumen").name(), 0));
        t.put("Jobs", jobs);
        String maker = EmpireYards.maker(e);
        CompoundTag yard = EmpireYards.goods(maker, dev.primordia.core.voyage.ship.Yards.offers(42, id, maker, e.colour()), m -> m.contains("light") ? "yard_had" : "",
                l -> l.shipClass() == dev.primordia.core.voyage.ship.ShipClass.B ? "yard_rank" : "");
        yard.putString("Shut", "");
        yard.put("Tools", EmpireYards.tools(e.trait(), part -> ""));
        t.put("Yard", yard);
        return t;
    }

    public static boolean forTestsHasPact(MinecraftServer server, UUID town, String empireId) {
        return pact(server, town, empireId);
    }

    /** A town has, or hasn't, a pact with an empire. */
    public static void forTestsPact(MinecraftServer server, UUID town, String empireId, boolean on) {
        EmpireRealms.Data d = EmpireRealms.Data.get(server);
        if (on) d.pacts.put(Empires.key(town, empireId), 0);
        else d.pacts.remove(Empires.key(town, empireId));
    }
}
