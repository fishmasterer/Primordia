package dev.primordia.core;

import dev.primordia.core.wild.events.EventCreatureRules;
import dev.primordia.core.wild.events.EventLedger;
import dev.primordia.core.wild.events.HerdWeatherRules;
import dev.primordia.core.wild.events.StarfallRules;
import dev.primordia.core.wild.events.WildEvent;
import dev.primordia.core.wild.events.WildEventKind;
import dev.primordia.core.wild.events.WildEvents;
import dev.primordia.core.wild.spawn.Niche;
import dev.primordia.core.wild.spawn.SpawnPoint;
import dev.primordia.core.wild.spawn.TimeOfDay;
import dev.primordia.core.wild.spawn.Weather;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

import static dev.primordia.core.CoreTests.check;

/** Wild events (brief L): the director's rules, the ledger, Starfall's keep-outs and the event creatures. Run from CoreTests. */
final class WildEventTests {
    private WildEventTests() {}

    static final Niche.Where SKY = new Niche.Where(true, null, null, null, null, List.of(), List.of(), null, 0, false);

    static WildEvent event(WildEventKind kind, double chance, int cooldown, Set<TimeOfDay> times, Set<Weather> weather) {
        return new WildEvent(kind, 1, chance, 60, cooldown, times, weather, SKY, Set.of("creature"), Map.of());
    }

    static WildEvents.Situation fine(TimeOfDay time, Weather weather) {
        return new WildEvents.Situation(time, weather, null, true, false, false, Integer.MAX_VALUE, null);
    }

    static SpawnPoint point(boolean sky) {
        return new SpawnPoint(Niche.Context.LAND, 70, 4, sky, 0, false, s -> true, s -> false, s -> false);
    }

    static void run() {
        WildEvent lurker = event(WildEventKind.NIGHT_LURKER, 0.15, 1, Set.of(TimeOfDay.NIGHT), Set.of());
        WildEvent starfall = event(WildEventKind.STARFALL, 0.06, 1, Set.of(TimeOfDay.NIGHT), Set.of(Weather.CLEAR));

        // ---- checks -------------------------------------------------------------------------------------------
        check("wild events: a night event passes at night", WildEvents.blocked(lurker, fine(TimeOfDay.NIGHT, Weather.CLEAR)) == null);
        check("wild events: not by day", WildEvents.blocked(lurker, fine(TimeOfDay.DAY, Weather.CLEAR)) != null);
        check("wild events: not where there is no day", WildEvents.blocked(lurker, fine(null, Weather.CLEAR)) != null);
        check("wild events: Starfall wants a clear sky", WildEvents.blocked(starfall, fine(TimeOfDay.NIGHT, Weather.RAIN)) != null
                && WildEvents.blocked(starfall, fine(TimeOfDay.NIGHT, Weather.THUNDER)) != null);
        check("wild events: the sky test is a niche's", WildEvents.whereBlocked(SKY, point(false)) != null && WildEvents.whereBlocked(SKY, point(true)) == null);
        check("wild events: never inside a claim", WildEvents.blocked(lurker,
                new WildEvents.Situation(TimeOfDay.NIGHT, Weather.CLEAR, null, true, false, true, Integer.MAX_VALUE, null)) != null);
        check("wild events: the Lurker never beside a Nest", WildEvents.blocked(lurker,
                new WildEvents.Situation(TimeOfDay.NIGHT, Weather.CLEAR, null, true, false, false, 47, null)) != null
                && WildEvents.blocked(lurker, new WildEvents.Situation(TimeOfDay.NIGHT, Weather.CLEAR, null, true, false, false, 48, null)) == null);
        check("wild events: never beside a fight or raid", WildEvents.blocked(lurker,
                new WildEvents.Situation(TimeOfDay.NIGHT, Weather.CLEAR, null, true, true, false, Integer.MAX_VALUE, null)) != null);
        check("wild events: never for an area of idle players", WildEvents.blocked(lurker,
                new WildEvents.Situation(TimeOfDay.NIGHT, Weather.CLEAR, null, false, false, false, Integer.MAX_VALUE, null)) != null);
        check("wild events: the kind's own terrain test counts", WildEvents.blocked(lurker,
                new WildEvents.Situation(TimeOfDay.NIGHT, Weather.CLEAR, null, true, false, false, Integer.MAX_VALUE, "no deep water")) != null);
        WildEvent tidemaw = new WildEvent(WildEventKind.TIDEMAW, 1, 0.1, 60, 1, Set.of(), Set.of(), Niche.Where.ANY, Set.of("creature"), Map.of("dusk_factor", 2.0));
        check("wild events: the Tidemaw comes twice as often at dusk", WildEvents.chanceNow(tidemaw, TimeOfDay.DUSK) == 0.2
                && WildEvents.chanceNow(tidemaw, TimeOfDay.DAY) == 0.1);
        check("wild events: a lead-in is 10 s, a quarter longer when relaxed", WildEvents.leadIn(false) == 200 && WildEvents.leadIn(true) == 250);

        // ---- areas --------------------------------------------------------------------------------------------
        check("wild events: an area is 8 by 8 chunks", WildEvents.area(0, 0) == WildEvents.area(127, 127)
                && WildEvents.area(0, 0) != WildEvents.area(128, 0) && WildEvents.area(-1, 0) != WildEvents.area(0, 0));
        long a = WildEvents.area(-300, 5000);
        check("wild events: an area key reads back", WildEvents.parse(WildEvents.key(a)) == a);

        // ---- rolls: seeded, no rerolls --------------------------------------------------------------------------
        check("wild events: the same check rolls the same", WildEvents.rolls(42, a, WildEventKind.STARFALL, 7, 0.5)
                == WildEvents.rolls(42, a, WildEventKind.STARFALL, 7, 0.5));
        int hits = 0;
        for (int i = 0; i < 10000; i++) if (WildEvents.rolls(42, a, WildEventKind.NIGHT_LURKER, i, 0.15)) hits++;
        check("wild events: a 15% check passes about 15% of the time (" + hits + ")", hits > 1300 && hits < 1700);

        // ---- the ledger: one per area at a time, one of each kind a day, over 10,000 checks ---------------------
        WildEvent visitors = event(WildEventKind.VISITORS, 1, 3, Set.of(), Set.of());
        List<WildEvent> all = List.of(lurker, starfall, visitors, tidemaw);
        EventLedger ledger = EventLedger.EMPTY;
        Random rng = new Random(5);
        long[] areas = {WildEvents.pack(0, 0), WildEvents.pack(1, 0), WildEvents.pack(0, -3)};
        Map<String, Set<Long>> perDay = new HashMap<>();
        Map<String, Long> lastVisit = new HashMap<>();
        boolean twoAtOnce = false, twiceADay = false, visitorsTooSoon = false;
        for (int i = 0; i < 10000; i++) {
            long day = i / 100;
            long area = areas[rng.nextInt(areas.length)];
            WildEvent e = all.get(rng.nextInt(all.size()));
            if (rng.nextInt(3) == 0 && ledger.busy(area)) ledger = ledger.ended(area);
            if (ledger.refusal(area, e, day) != null) continue;
            if (ledger.busy(area)) twoAtOnce = true;
            String k = area + "|" + e.kind();
            if (!perDay.computeIfAbsent(k, x -> new HashSet<>()).add(day)) twiceADay = true;
            if (e.kind() == WildEventKind.VISITORS) {
                Long last = lastVisit.put(WildEvents.key(area), day);
                if (last != null && day - last < 3) visitorsTooSoon = true;
            }
            ledger = ledger.started(new EventLedger.Running(area, e.kind(), "minecraft:overworld", 0, 64, 0, i, i + 50, List.of()), day);
        }
        check("wild events: never two events in one area at once", !twoAtOnce);
        check("wild events: never one kind twice a day in an area", !twiceADay);
        check("wild events: the Visitors at most every 3 days in an area", !visitorsTooSoon);

        // ---- cooldowns and restarts ---------------------------------------------------------------------------
        UUID hunter = new UUID(1, 2);
        EventLedger l = EventLedger.EMPTY.started(new EventLedger.Running(a, WildEventKind.NIGHT_LURKER, "minecraft:overworld", 1, 2, 3, 100, 200, List.of(hunter)), 4)
                .withShard(new EventLedger.Shard("minecraft:overworld", 5, 64, 5, 1000));
        check("wild events: a restart lists what to send off", l.leftovers().equals(List.of(hunter)));
        EventLedger after = l.restarted();
        check("wild events: a restart ends what was on", !after.busy(a));
        check("wild events: a restart keeps the cooldown", after.refusal(a, lurker, 4) != null && after.refusal(a, lurker, 5) == null);
        check("wild events: a restart keeps the shards", after.shardAt("minecraft:overworld", 5, 64, 5).isPresent());
        check("wild events: a shard expires after ten minutes", after.expired(1000 + StarfallRules.SHARD_LIFE_TICKS - 1, StarfallRules.SHARD_LIFE_TICKS).isEmpty()
                && after.expired(1000 + StarfallRules.SHARD_LIFE_TICKS, StarfallRules.SHARD_LIFE_TICKS).size() == 1);
        check("wild events: a broken shard is forgotten", after.withoutShard("minecraft:overworld", 5, 64, 5).shards().isEmpty());
        check("wild events: old cooldowns are pruned", after.pruned(30, 3).lastDay().isEmpty() && after.pruned(5, 3).lastDay().size() == 1);

        // ---- Starfall: every landing obeys every keep-out on a random map ----------------------------------------
        Random map = new Random(11);
        boolean[][] claimed = new boolean[200][200], placed = new boolean[200][200];
        List<int[]> sites = List.of(new int[]{100, 100}, new int[]{60, 140});
        for (int i = 0; i < 25; i++) {
            int cx = map.nextInt(200), cz = map.nextInt(200);
            for (int x = cx; x < Math.min(200, cx + 16); x++) for (int z = cz; z < Math.min(200, cz + 16); z++) claimed[x][z] = true;
        }
        for (int i = 0; i < 400; i++) placed[map.nextInt(200)][map.nextInt(200)] = true;
        StarfallRules.Ground ground = new StarfallRules.Ground() {
            boolean off(int x, int z) { return x < 0 || z < 0 || x >= 200 || z >= 200; }
            public boolean claimed(int x, int z) { return !off(x, z) && claimed[x][z]; }
            public boolean nearSite(int x, int z, int r) {
                for (int[] s : sites) if ((s[0] - x) * (s[0] - x) + (s[1] - z) * (s[1] - z) <= r * r) return true;
                return false;
            }
            public boolean nearPlaced(int x, int z, int r) {
                for (int dx = -r; dx <= r; dx++) for (int dz = -r; dz <= r; dz++)
                    if (!off(x + dx, z + dz) && placed[x + dx][z + dz]) return true;
                return false;
            }
        };
        boolean obeys = true, counts = true, inTime = true, within = true;
        int landed = 0;
        for (int i = 0; i < 300; i++) {
            int cx = 50 + map.nextInt(100), cz = 50 + map.nextInt(100);
            var plan = StarfallRules.plan(map, cx, cz, 90 * 20, ground);
            counts &= plan.streaks().size() >= StarfallRules.MIN_STREAKS && plan.streaks().size() <= StarfallRules.MAX_STREAKS
                    && plan.landings().size() <= StarfallRules.MAX_LANDINGS;
            for (var s : plan.streaks()) inTime &= s.at() >= 0 && s.at() + StarfallRules.RING_TICKS < 90 * 20;
            for (var s : plan.landings()) {
                landed++;
                obeys &= !ground.claimed(s.x(), s.z()) && !ground.nearSite(s.x(), s.z(), StarfallRules.SITE_KEEP_OUT)
                        && !ground.nearPlaced(s.x(), s.z(), StarfallRules.PLACED_KEEP_OUT);
                within &= Math.hypot(s.x() - cx, s.z() - cz) <= StarfallRules.MAX_RADIUS + 1;
            }
        }
        check("starfall: no star lands in a claim, by a Nest or beside a placed block", obeys);
        check("starfall: 12 to 20 streaks, at most 6 land", counts);
        check("starfall: every ring shows before the shower ends", inTime);
        check("starfall: landings stay within 48 blocks of the centre", within);
        check("starfall: most showers do land some stars (" + landed + ")", landed > 300);
        StarfallRules.Ground everywhereClaimed = new StarfallRules.Ground() {
            public boolean claimed(int x, int z) { return true; }
            public boolean nearSite(int x, int z, int r) { return false; }
            public boolean nearPlaced(int x, int z, int r) { return false; }
        };
        check("starfall: over claimed land nothing comes down", StarfallRules.plan(new Random(1), 0, 0, 1800, everywhereClaimed).landings().isEmpty());
        check("starfall: 6 damage within 2.5 blocks", StarfallRules.damageAt(2.5) == 6 && StarfallRules.damageAt(2.6) == 0);

        // ---- the creatures ------------------------------------------------------------------------------------
        check("lurker: 1.3 times the median player", Math.abs(EventCreatureRules.lurkerMight(java.util.List.of(10.0), EventCreatureRules.MIGHT_FACTOR) - 13) < 1e-9);
        check("lurker: one strong player doesn't set it", Math.abs(EventCreatureRules.lurkerMight(java.util.List.of(4.0, 100.0, 6.0), 1.0) - 6) < 1e-9);
        check("lurker: even count takes the middle two", Math.abs(EventCreatureRules.lurkerMight(java.util.List.of(4.0, 8.0), 1.0) - 6) < 1e-9);
        check("lurker: no one to hunt, its body's might stands", EventCreatureRules.lurkerMight(java.util.List.of(), 1.3) == 1.3);
        check("hunt: a listed stage may be hunted", EventCreatureRules.mayHunt(true, false));
        check("hunt: another stage is left alone", !EventCreatureRules.mayHunt(false, false));
        check("hunt: anyone who struck it first may be", EventCreatureRules.mayHunt(false, true));
        for (var b : EventCreatureRules.Bystander.values()) {
            boolean away = EventCreatureRules.mayHurt(b, false), near = EventCreatureRules.mayHurt(b, true);
            switch (b) {
                case PLAYER, WILD, EVENT -> check("hurt: " + b + " always", away && near);
                case OWNED -> check("hurt: owned only with its owner near", !away && near);
                case MEMBER -> check("hurt: villagers and members never", !away && !near);
            }
        }
        check("lurker: scaled to its target, never weaker than its body", EventCreatureRules.strengthFactor(13, 6.5) == 2
                && EventCreatureRules.strengthFactor(3, 6) == 1 && EventCreatureRules.strengthFactor(1000, 1) == 8);
        check("lurker: a torch-lit spot or a fire holds it off", EventCreatureRules.heldOff(10, false) && EventCreatureRules.heldOff(0, true)
                && !EventCreatureRules.heldOff(9, false));
        check("tidemaw: wants water 12 deep and 16 wide", EventCreatureRules.deepEnough(12, 16) && !EventCreatureRules.deepEnough(11, 30)
                && !EventCreatureRules.deepEnough(20, 15));
        check("tidemaw: a tenth of a hit while its head is under", EventCreatureRules.takes(true, 10) == 1 && EventCreatureRules.takes(false, 10) == 10);
        check("tidemaw: reaches 5 blocks inland", EventCreatureRules.inReach(5) && !EventCreatureRules.inReach(5.5));
        check("visitors: lift a grown wild creature", EventCreatureRules.mayLift(true, false, false, false, false, false));
        check("visitors: never a young one, an alpha, a boss, a pack or Nest creature, a tribe member or a player",
                !EventCreatureRules.mayLift(false, false, false, false, false, false) && !EventCreatureRules.mayLift(true, true, false, false, false, false)
                        && !EventCreatureRules.mayLift(true, false, true, false, false, false) && !EventCreatureRules.mayLift(true, false, false, true, false, false)
                        && !EventCreatureRules.mayLift(true, false, false, false, true, false) && !EventCreatureRules.mayLift(true, false, false, false, false, true));
        check("event creatures: as much tougher for each player after the first as a boss", EventCreatureRules.toughness(1) == 0
                && Math.abs(EventCreatureRules.toughness(3) - 2 * dev.primordia.core.companion.BossPhases.PLAYER_ADDS) < 1e-9);

        // ---- Downpour -------------------------------------------------------------------------------------------
        check("downpour: herds under the sky seek cover in rain or under falling stars", HerdWeatherRules.wantsCover(true, true, false)
                && HerdWeatherRules.wantsCover(false, true, true) && !HerdWeatherRules.wantsCover(true, false, false) && !HerdWeatherRules.wantsCover(false, true, false));

        spore();
    }

    /** The 13:10 section: all nine of Spore's kinds under the director. */
    static void spore() {
        // ---- every kind has a driver ------------------------------------------------------------------------------
        check("kinds: the tribe's three run on their own clock", WildEventKind.FOOD_THIEF.driver() == WildEventKind.Driver.TRIBE && WildEventKind.TRIBE_RAID.driver() == WildEventKind.Driver.TRIBE
                && WildEventKind.NIGHT_PROWLERS.driver() == WildEventKind.Driver.TRIBE);
        check("kinds: summoned help is a player's moment", WildEventKind.SUMMON_HELP.driver() == WildEventKind.Driver.PLAYER);
        check("kinds: storm and attack are rolled per area", WildEventKind.RAIN_STORM.driver() == WildEventKind.Driver.AREA
                && WildEventKind.CREATURE_ATTACK.driver() == WildEventKind.Driver.AREA);
        for (WildEventKind k : WildEventKind.values()) check("kinds: " + k.id() + " reads back", WildEventKind.byId(k.id()).orElse(null) == k);

        // ---- a player's own key ------------------------------------------------------------------------------------
        UUID a = UUID.randomUUID();
        long me = WildEvents.personal(a);
        check("personal: never a real area", WildEvents.isPersonal(me) && !WildEvents.isPersonal(WildEvents.area(29_999_999, -29_999_999))
                && !WildEvents.isPersonal(WildEvents.area(-29_999_999, 29_999_999)));
        check("personal: one key per player", me == WildEvents.personal(a));
        WildEvent summon = new WildEvent(WildEventKind.SUMMON_HELP, 1, 1.0, 60, 1, Set.of(), Set.of(), Niche.Where.ANY, Set.of("creature"), Map.of());
        EventLedger l = EventLedger.EMPTY.happened(me, WildEventKind.SUMMON_HELP, 5);
        check("summon: once a day", l.refusal(me, summon, 5) != null && l.refusal(me, summon, 6) == null && !l.busy(me));
        check("summon: one player's help leaves another's", l.refusal(WildEvents.personal(UUID.randomUUID()), summon, 5) == null);

        // ---- the Visitors' catch -----------------------------------------------------------------------------------
        EventLedger t = EventLedger.EMPTY;
        for (int i = 0; i < EventLedger.TAKEN_KEPT + 5; i++) t = t.withTaken(new EventLedger.Taken("sp" + i, "Kin " + i, null, i, "minecraft:overworld", 0, 0));
        check("taken: kept to the last 64, oldest gone first", t.taken().size() == EventLedger.TAKEN_KEPT && t.taken().get(0).species().equals("sp5")
                && t.taken().get(EventLedger.TAKEN_KEPT - 1).species().equals("sp" + (EventLedger.TAKEN_KEPT + 4)));
        check("taken: survives the other changes", t.happened(me, WildEventKind.SUMMON_HELP, 1).restarted().taken().size() == EventLedger.TAKEN_KEPT);
        var near = new EventCreatureRules.Candidate<>("near", 5.0, false);
        var kin = new EventCreatureRules.Candidate<>("kin", 30.0, true);
        var kin2 = new EventCreatureRules.Candidate<>("kin2", 20.0, true);
        check("visitors: a pack mate's wild kin first, however far", "kin2".equals(EventCreatureRules.visitorsPick(List.of(near, kin, kin2))));
        check("visitors: with no kin about, the nearest", "near".equals(EventCreatureRules.visitorsPick(List.of(near,
                new EventCreatureRules.Candidate<>("far", 9.0, false)))));
        check("visitors: no one, no visit", EventCreatureRules.visitorsPick(List.<EventCreatureRules.Candidate<String>>of()) == null);

        // ---- the creature attack -----------------------------------------------------------------------------------
        boolean inRange = true;
        for (int players = 1; players <= 6; players++) for (double roll = 0; roll < 1; roll += 0.1) {
            int n = EventCreatureRules.attackPack(players, roll);
            inRange &= n >= 2 && n <= 4;
        }
        check("attack: two to four hunters", inRange);
        check("attack: a lone player on a low roll meets two", EventCreatureRules.attackPack(1, 0.1) == 2);
        check("attack: a group on a high roll meets four", EventCreatureRules.attackPack(3, 0.9) == 4);
        check("attack: a weak player with strong friends near gets hunters built for them alone",
                Math.abs(EventCreatureRules.attackMight(4, List.of(4.0, 40.0, 40.0)) - 4 * EventCreatureRules.ATTACK_MIGHT_SHARE) < 1e-9);
        check("attack: a strong player among weaker ones meets the group's median",
                Math.abs(EventCreatureRules.attackMight(40, List.of(40.0, 10.0, 10.0)) - 10 * EventCreatureRules.ATTACK_MIGHT_SHARE) < 1e-9);
        check("attack: strong players far off add no hunters (only those near the prey count)", EventCreatureRules.attackPack(1, 0.1) == 2
                && EventCreatureRules.attackMight(4, List.of(4.0)) == 4 * EventCreatureRules.ATTACK_MIGHT_SHARE);
        check("attack: a pincer, half from each side", EventCreatureRules.firstSide(2) == 1 && EventCreatureRules.firstSide(3) == 2 && EventCreatureRules.firstSide(4) == 2);

        // ---- summoned help -------------------------------------------------------------------------------------------
        check("summon: under a third of health with a foe on you", EventCreatureRules.inTrouble(6, 20, true));
        check("summon: not without a foe, nor at a third or more", !EventCreatureRules.inTrouble(6, 20, false) && !EventCreatureRules.inTrouble(7, 20, true));
        check("summon: the species with most near comes", "b".equals(EventCreatureRules.summonSpecies(Map.of("a", 1, "b", 3, "c", 2))));
        check("summon: a tie goes to the lower id", "a".equals(EventCreatureRules.summonSpecies(Map.of("b", 2, "a", 2))));
        check("summon: no Allied herd, no help", EventCreatureRules.summonSpecies(Map.of()) == null);

        // ---- the sea monster out at sea -------------------------------------------------------------------------------
        check("deep: far from any shore over deep water", EventCreatureRules.offshore(-1, 20) && EventCreatureRules.offshore(24, 12));
        check("deep: not near a shore, nor over shallows", !EventCreatureRules.offshore(10, 30) && !EventCreatureRules.offshore(-1, 8));

        // ---- the rain storm --------------------------------------------------------------------------------------------
        check("storm: auto brings rain in single player only", dev.primordia.core.wild.events.RainStormRules.controlsWeather(
                dev.primordia.core.wild.events.RainStormRules.Setting.AUTO, false)
                && !dev.primordia.core.wild.events.RainStormRules.controlsWeather(dev.primordia.core.wild.events.RainStormRules.Setting.AUTO, true));
        check("storm: on and off are what they say", dev.primordia.core.wild.events.RainStormRules.controlsWeather(dev.primordia.core.wild.events.RainStormRules.Setting.ON, true)
                && !dev.primordia.core.wild.events.RainStormRules.controlsWeather(dev.primordia.core.wild.events.RainStormRules.Setting.OFF, false));
        check("storm: without the weather it waits for real rain", !dev.primordia.core.wild.events.RainStormRules.mayStart(false, false)
                && dev.primordia.core.wild.events.RainStormRules.mayStart(false, true) && dev.primordia.core.wild.events.RainStormRules.mayStart(true, false));
        check("storm: clears only rain it brought", dev.primordia.core.wild.events.RainStormRules.clearsAtEnd(true, true)
                && !dev.primordia.core.wild.events.RainStormRules.clearsAtEnd(false, true) && !dev.primordia.core.wild.events.RainStormRules.clearsAtEnd(true, false));

        // ---- the tribe's nights, unchanged under the director ----------------------------------------------------------
        boolean same = true;
        for (int pop = 0; pop < 25; pop++) for (int fires = 0; fires < 6; fires++) for (int roll = 0; roll < 100; roll++) {
            same &= dev.primordia.core.tribe.NightRules.prowlers(pop, fires, roll) == dev.primordia.core.tribe.NightRules.prowlers(pop, fires, roll, dev.primordia.core.tribe.NightRules.CHANCE);
            same &= dev.primordia.core.tribe.NightRules.firesHeld(pop, fires, roll) == dev.primordia.core.tribe.NightRules.firesHeld(pop, fires, roll, dev.primordia.core.tribe.NightRules.CHANCE);
        }
        check("prowlers: the file's 0.6 rolls as before", same && (int) Math.round(0.6 * 100) == dev.primordia.core.tribe.NightRules.CHANCE);
        boolean raids = true;
        for (double r = 0; r < 1; r += 0.01) for (double scale : new double[]{0.5, 1, 2})
            raids &= dev.primordia.core.tribe.RivalRaidRules.rolls(r, scale) == dev.primordia.core.tribe.RivalRaidRules.rolls(r, scale, 0.35);
        check("tribe raid: the file's 0.35 is the rules' own", raids && dev.primordia.core.tribe.RivalRaidRules.NIGHTLY_CHANCE == 0.35);
    }
}
