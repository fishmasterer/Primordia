package dev.primordia.core;

import dev.primordia.core.civ.TownBuilding;
import dev.primordia.core.civ.influence.InfluenceRules;
import dev.primordia.core.civ.influence.InfluenceRules.Extras;
import dev.primordia.core.civ.influence.InfluenceRules.Kind;
import dev.primordia.core.civ.influence.InfluenceRules.Visit;
import dev.primordia.core.civ.rival.CityStanding;
import dev.primordia.core.civ.rival.HeldKind;
import dev.primordia.core.civ.rival.LoyaltySource;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.rival.RivalCityRules;
import dev.primordia.core.civ.rival.RivalTrait;
import dev.primordia.core.social.Display;

import java.util.List;
import java.util.UUID;

/** Dependency-free checks for the Influence route (civilization-win-routes.md section 3). Run with {@code ./gradlew influenceTests}. */
public final class InfluenceTests {
    private static int passed, failed;

    public static void main(String[] args) {
        renown();
        landmarks();
        visitors();
        festivals();
        song();
        grandFestival();
        games();
        fair();
        teamGames();
        rivalGames();
        kindred();
        System.out.println("Influence tests: " + passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    static RivalCity city(int level, RivalTrait trait) {
        var s = RivalCityRules.start(level);
        return new RivalCity(UUID.randomUUID(), "Testholm", UUID.randomUUID(), 0, trait, "minecraft:overworld", 400, 64, 0, level, level,
                s.citizens(), s.buildings(), s.stock(), 0, 0, 0, -1, List.of(), "minecraft:wheat", 0, 0, true);
    }

    static void renown() {
        var none = InfluenceRules.town(List.of(), 0, 0, 0);
        check("a bare town has no Renown", none.total() == 0);
        var t = InfluenceRules.town(List.of(TownBuilding.HOUSE, TownBuilding.GRANARY, TownBuilding.TEMPLE), 1, 1, 0);
        // landmark 10, districts Hearth + Temple 8, buildings 3, level 3, cheer 2
        check("Renown adds landmarks, districts, buildings, level and cheer: " + t.total(), t.total() == 26 && t.landmarks() == 1 && t.districts() == 2);
        check("each part has a ledger line", t.lines().size() == 6 && t.lines().get(0).equals("Your town's pull 26"));
        check("Kindred cities add their Renown", InfluenceRules.town(List.of(), 0, 0, 30).total() == 30);
        check("Renown never shows below zero", InfluenceRules.town(List.of(TownBuilding.BARRACKS), 0, -5, 0).total() == 0);
        var village = InfluenceRules.city(city(1, RivalTrait.BUILDER));
        var stone = InfluenceRules.city(city(4, RivalTrait.BUILDER));
        check("a stone city outshines a village", stone.total() > village.total() && stone.landmarks() == 1 && village.landmarks() == 0);
    }

    static void landmarks() {
        check("full pull to 256 blocks", InfluenceRules.falloff(100) == 1 && InfluenceRules.falloff(256) == 1);
        check("falling to nothing at 768", InfluenceRules.falloff(768) == 0 && Math.abs(InfluenceRules.falloff(512) - 0.5) < 1e-9);
        check("one landmark pulls +6 a day nearby", InfluenceRules.landmarkPull(1, 200, false) == 6);
        check("two landmarks +12", InfluenceRules.landmarkPull(2, 200, false) == 12);
        check("a third landmark does nothing", InfluenceRules.landmarkPull(3, 200, false) == 12 && InfluenceRules.landmarkPull(9, 200, false) == 12);
        check("half strength midway", InfluenceRules.landmarkPull(1, 512, false) == 3);
        check("outshone halves the pull", InfluenceRules.landmarkPull(2, 200, true) == 6 && InfluenceRules.outshine(10, true) == 5);
        check("out of range at 768", !InfluenceRules.inRange(768) && InfluenceRules.inRange(767));
        check("pushback -3, a Kindred city resists at double strength", InfluenceRules.pushback(false) == -3 && InfluenceRules.pushback(true) == -1);
    }

    static void visitors() {
        for (long d = 0; d < 50; d++) {
            int n = InfluenceRules.visitors(42, d);
            if (n < 1 || n > 3) { check("1 to 3 visitors a day", false); return; }
        }
        check("1 to 3 visitors a day", true);
        check("the same city sends the same number on a day", InfluenceRules.visitors(7, 3) == InfluenceRules.visitors(7, 3));
        check("eat, see a landmark, unhurt: impressed, +2", new Visit(true, true, false, false).value() == 2);
        check("a liked greeting doubles it", new Visit(true, true, false, true).value() == 4);
        check("nowhere to eat: nothing, and it says why", new Visit(false, true, false, true).value() == 0
                && new Visit(false, true, false, true).why().contains("Granary"));
        check("no landmark: nothing", new Visit(true, false, false, false).value() == 0 && new Visit(true, false, false, false).why().contains("Temple"));
        check("hurt: nothing", new Visit(true, true, true, true).value() == 0 && new Visit(true, true, true, true).why().contains("hurt"));
        check("greetings follow the species' taste", InfluenceRules.greets(List.of(Display.DANCE, Display.GLOW), Display.GLOW)
                && !InfluenceRules.greets(List.of(Display.DANCE, Display.GLOW), Display.CALL));
        // The visitor tag goes through the shared hook as a liked-or-resisted gain.
        check("a Hermit halves a visitor's value", RivalTrait.HERMIT.multiplier(LoyaltySource.VISITOR, false) == 0.5);
    }

    static void festivals() {
        check("festivals start at dusk", InfluenceRules.dusk(12000) && InfluenceRules.dusk(24000 * 5 + 11500) && !InfluenceRules.dusk(6000) && !InfluenceRules.dusk(18000));
        check("variety: past the third food, +1 each up to +4", InfluenceRules.variety(3) == 0 && InfluenceRules.variety(5) == 2 && InfluenceRules.variety(12) == 4);
        check("extras +2 each", new Extras(true, true, true).value() == 6 && new Extras(false, true, false).value() == 2);
        check("a flat festival gives only the base +10", InfluenceRules.value(Kind.SONG, 0, new Extras(false, false, false), 0, false) == 10);
        int best = InfluenceRules.value(Kind.SONG, 3, new Extras(true, true, true), 7, true);
        check("the best Song is about +30 for a guest of honour: " + best, best >= 28 && best <= 34);
        check("a Feast counts variety double", InfluenceRules.value(Kind.FEAST, 0, new Extras(false, false, false), 7, false) == 18);
        check("a Call adds +2 to a Song only", InfluenceRules.value(Kind.SONG, 0, new Extras(false, false, false), 0, true) == 12
                && InfluenceRules.value(Kind.FEAST, 0, new Extras(false, false, false), 0, true) == 10);
        check("other cities in range get half", InfluenceRules.share(30, true) == 30 && InfluenceRules.share(30, false) == 15);
        check("Feast stars come from variety", InfluenceRules.feastStars(3) == 0 && InfluenceRules.feastStars(4) == 1
                && InfluenceRules.feastStars(6) == 2 && InfluenceRules.feastStars(7) == 3);
        check("a Devout city likes Songs", RivalTrait.DEVOUT.multiplier(LoyaltySource.SONG, false) == 1.5);
        check("a Builder resists a less renowned town's Song", RivalTrait.BUILDER.multiplier(LoyaltySource.SONG, true) == 0.5
                && RivalTrait.BUILDER.multiplier(LoyaltySource.FEAST, true) == 1.5);
    }

    static void song() {
        check("about three minutes of asks", InfluenceRules.ASKS * InfluenceRules.ASK_TICKS + InfluenceRules.LEAD_TICKS >= 20 * 170
                && InfluenceRules.ASKS * InfluenceRules.ASK_TICKS + InfluenceRules.LEAD_TICKS <= 20 * 200);
        check("display parts make the timing more forgiving", InfluenceRules.window(0) < InfluenceRules.window(2)
                && InfluenceRules.window(2) < InfluenceRules.window(4) && InfluenceRules.window(50) == InfluenceRules.WINDOW_MAX);
        check("every window closes before the next ask", InfluenceRules.WINDOW_MAX < InfluenceRules.ASK_TICKS);
        var asks = InfluenceRules.asks(5, List.of(Display.GLOW, Display.FLARE), 400);
        long liked = asks.stream().filter(d -> d == Display.GLOW || d == Display.FLARE).count();
        check("guests' liked displays are asked most: " + liked, liked > 400 * 0.7 && asks.size() == 400);
        check("with no guests any display is asked", InfluenceRules.asks(5, List.of(), 200).stream().distinct().count() == 4);
        check("the same seed asks the same", InfluenceRules.asks(9, List.of(Display.CALL), 12).equals(InfluenceRules.asks(9, List.of(Display.CALL), 12)));
        check("stars by asks answered", InfluenceRules.songStars(5, 12) == 0 && InfluenceRules.songStars(6, 12) == 1
                && InfluenceRules.songStars(9, 12) == 2 && InfluenceRules.songStars(11, 12) == 3 && InfluenceRules.songStars(0, 0) == 0);
    }

    static void games() {
        check("the Games are a festival kind", Kind.valueOf("GAMES").displayName.equals("Games"));
        check("three bouts, each stronger", InfluenceRules.BOUTS == 3
                && InfluenceRules.champion(0).health() < InfluenceRules.champion(1).health()
                && InfluenceRules.champion(1).health() < InfluenceRules.champion(2).health()
                && InfluenceRules.champion(0).damage() < InfluenceRules.champion(2).damage());
        check("a bout past the last is the champion", InfluenceRules.champion(7).equals(InfluenceRules.champion(2)));
        check("a fighter yields at 30% health", InfluenceRules.yields(10, 4, 20) && !InfluenceRules.yields(10, 3.9, 20));
        check("a timed-out bout goes on points", InfluenceRules.hostWinsOnPoints(12, 20, 10, 20)
                && !InfluenceRules.hostWinsOnPoints(10, 20, 10, 20) && !InfluenceRules.hostWinsOnPoints(8, 20, 12, 20));
        check("stars are bouts won, 0 to 3", InfluenceRules.gamesStars(0) == 0 && InfluenceRules.gamesStars(2) == 2 && InfluenceRules.gamesStars(5) == 3);
        check("a Games night is valued like the others", InfluenceRules.value(Kind.GAMES, 3, new Extras(false, false, false), 0, true) == 22);
    }

    static void fair() {
        var everyday = java.util.Map.of("minecraft:bone_meal", 8, "minecraft:arrow", 16);
        var wants = List.of("minecraft:iron_ingot", "minecraft:glass");
        var lots = InfluenceRules.fairLots(42, wants, everyday, InfluenceRules.FAIR_BUYERS);
        check("six buyers", lots.size() == 6);
        check("the same seed, the same buyers", lots.equals(InfluenceRules.fairLots(42, wants, everyday, 6)));
        check("a wanted good is half a market lot", lots.stream().filter(l -> l.wanted()).allMatch(l ->
                l.count() == dev.primordia.core.civ.rival.MarketRules.lotSize(l.item()) / 2 && wants.contains(l.item())));
        check("an everyday good comes in its usual count", lots.stream().filter(l -> !l.wanted()).allMatch(l -> everyday.get(l.item()) == l.count()));
        int wanted = 0;
        for (long seed = 0; seed < 200; seed++)
            for (var l : InfluenceRules.fairLots(seed, wants, everyday, 6)) if (l.wanted()) wanted++;
        check("most buyers are after the board's wants (" + wanted + " of 1200)", wanted > 600 && wanted < 850);
        check("no wants: everyday goods only", InfluenceRules.fairLots(1, List.of(), everyday, 6).stream().noneMatch(l -> l.wanted()));
        check("a want pays more", new InfluenceRules.Lot("x", 1, true).pay() > new InfluenceRules.Lot("x", 1, false).pay());
        check("stars as a Song", InfluenceRules.fairStars(6, 6) == 3 && InfluenceRules.fairStars(3, 6) == 1 && InfluenceRules.fairStars(2, 6) == 0);
    }

    static void rivalGames() {
        check("rival games: stake held to 0..1000", InfluenceRules.stake(1500) == 1000 && InfluenceRules.stake(-3) == 0 && InfluenceRules.stake(7) == 7);
        check("rival games: both pay the stake or neither", InfluenceRules.stakePaid(10, 10, 30) == 10 && InfluenceRules.stakePaid(10, 9, 30) == 0
                && InfluenceRules.stakePaid(10, 30, 9) == 0);
        double w = InfluenceRules.wear(0, 7, 20);
        check("rival games: blows wear a fighter down", Math.abs(w - 0.35) < 1e-9 && !InfluenceRules.wornOut(w));
        check("rival games: at 70% worn they yield", InfluenceRules.wornOut(InfluenceRules.wear(w, 7, 20)) && !InfluenceRules.wornOut(0.69));
        check("rival games: a spar, a race, a display round", InfluenceRules.event(0) == InfluenceRules.Event.SPAR
                && InfluenceRules.event(1) == InfluenceRules.Event.RACE && InfluenceRules.event(2) == InfluenceRules.Event.DISPLAY);
        check("race: posts north, east, south, west, then north again", InfluenceRules.racePost(0)[1] < 0 && InfluenceRules.racePost(1)[0] > 0
                && InfluenceRules.racePost(2)[1] > 0 && InfluenceRules.racePost(3)[0] < 0 && InfluenceRules.racePost(4)[1] < 0 && InfluenceRules.raceFinish() == 5);
        check("race: a post is touched close by, not from the stage", InfluenceRules.touches(0, 1, -InfluenceRules.RACE_RADIUS + 1)
                && !InfluenceRules.touches(0, 0, 0) && !InfluenceRules.touches(1, 0, -InfluenceRules.RACE_RADIUS));
        check("events on time: the best does best, then the total, then the home crowd",
                InfluenceRules.hostWinsEvent(new int[] {3, 0}, new int[] {2, 2}) && !InfluenceRules.hostWinsEvent(new int[] {2, 1}, new int[] {2, 2})
                        && InfluenceRules.hostWinsEvent(new int[] {1}, new int[] {1}));
        check("display round: six calls, five seconds each", InfluenceRules.displayAsks(7).size() == 6 && InfluenceRules.displayAsk(0) == 0
                && InfluenceRules.displayAsk(599) == 5 && InfluenceRules.displayAsk(600) == -1);
        check("display round: a weak display answers late calls too late", InfluenceRules.inWindow(50, 0) && !InfluenceRules.inWindow(70, 0)
                && InfluenceRules.inWindow(90, 2) && !InfluenceRules.inWindow(700, 4));
        check("rival games: best of the bouts", InfluenceRules.rivalWinner(2, 1) == 1 && InfluenceRules.rivalWinner(1, 2) == -1
                && InfluenceRules.rivalWinner(1, 1) == 0);
    }

    static void teamGames() {
        check("a lost bout with 4 blows landed is a good loss", InfluenceRules.goodLoss(4) && !InfluenceRules.goodLoss(3));
        check("stars: 3 wins 3, 2 wins and a good loss 2, three good losses 1", InfluenceRules.gamesStars(3, 0) == 3
                && InfluenceRules.gamesStars(2, 1) == 2 && InfluenceRules.gamesStars(0, 3) == 1 && InfluenceRules.gamesStars(0, 1) == 0);
        check("one against one alone, two against two with company", InfluenceRules.sideSize(1) == 1 && InfluenceRules.sideSize(4) == 2);
        check("entrants take turns", InfluenceRules.boutFighters(3, 0).equals(List.of(0, 1)) && InfluenceRules.boutFighters(3, 1).equals(List.of(2, 0))
                && InfluenceRules.boutFighters(1, 2).equals(List.of(0)) && InfluenceRules.boutFighters(0, 0).isEmpty());
        check("a side wins on total health left", InfluenceRules.sideWinsOnPoints(new double[] {0.5, 0.6}, new double[] {0.9, 0.1})
                && !InfluenceRules.sideWinsOnPoints(new double[] {0.5}, new double[] {0.5}));
    }

    static void grandFestival() {
        check("no envoy below 75 or before two honours", !InfluenceRules.envoy(74, 2) && !InfluenceRules.envoy(90, 1) && InfluenceRules.envoy(75, 2));
        check("the only guest and two stars: it joins", InfluenceRules.grandWin(true, 1, 2));
        check("two guests, one star or no envoy: it doesn't", !InfluenceRules.grandWin(true, 2, 3) && !InfluenceRules.grandWin(true, 1, 1)
                && !InfluenceRules.grandWin(false, 1, 3));
        // A festival's tag wins a Kindred city through the shared hook.
        RivalCity c = city(1, RivalTrait.DEVOUT);
        CityStanding s = CityStanding.fresh(c.id(), UUID.randomUUID(), 0).withBar(dev.primordia.core.civ.rival.Bar.SWAY, 90);
        var a = RivalCityRules.addLoyalty(s, c, 10, LoyaltySource.SONG, false, 0, false, true, 3);
        check("a Song past 100 joins as Kindred", a.joined() && a.standing().held().orElseThrow().kind() == HeldKind.KINDRED && a.delta() == 10);
        var m = RivalCityRules.addLoyalty(s, c, 6, LoyaltySource.MONUMENT, false, 0, false, true, 3);
        check("landmark pull fills Influence and does nothing for an idle trade route", m.standing().lastGainDay() == 0 && m.delta() == 6);
    }

    static void kindred() {
        check("a migrant every 2 online days", !InfluenceRules.migrantDue(5, 4, 0) && InfluenceRules.migrantDue(6, 4, 0));
        check("up to 6 migrants", !InfluenceRules.migrantDue(100, 0, 6) && InfluenceRules.migrantDue(100, 0, 5));
        var kindred = RivalCityRules.tribute(HeldKind.KINDRED, 3, 10, 0);
        var partner = RivalCityRules.tribute(HeldKind.PARTNER, 3, 10, 0);
        var occupied = RivalCityRules.tribute(HeldKind.OCCUPIED, 3, 10, 0);
        long k = kindred.values().stream().mapToLong(Long::longValue).sum();
        check("Kindred pays the lowest tribute of the three", k < partner.values().stream().mapToLong(Long::longValue).sum()
                && k < occupied.values().stream().mapToLong(Long::longValue).sum());
        CityStanding held = CityStanding.fresh(UUID.randomUUID(), UUID.randomUUID(), 0).withLoyalty(80)
                .withHeld(java.util.Optional.of(new CityStanding.Held(HeldKind.KINDRED, 0, true, true)));
        var after = RivalCityRules.onlineDay(held, 5, false, false);
        check("a Kindred city needs no garrison: no upkeep loss", after.loyalty() == 80 && after.holds());
    }

    static void check(String name, boolean ok) {
        if (ok) passed++;
        else {
            failed++;
            System.out.println("FAIL: " + name);
        }
    }
}
