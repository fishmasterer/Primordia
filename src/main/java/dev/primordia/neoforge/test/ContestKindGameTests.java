package dev.primordia.neoforge.test;

import dev.primordia.core.anim.Vec3;
import dev.primordia.core.arena.ColosseumPlan;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.TownBuilding;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.rival.RivalTrait;
import dev.primordia.core.civ.roam.Roamer;
import dev.primordia.core.contest.BodyClass;
import dev.primordia.core.contest.Championship;
import dev.primordia.core.contest.TrialRules;
import dev.primordia.core.contest.TrialRules.Answer;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.PartPlacement;
import dev.primordia.core.people.Contest;
import dev.primordia.core.people.WayOfLife;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.arena.ArenaLevel;
import dev.primordia.neoforge.arena.Scene;
import dev.primordia.neoforge.arena.Scenes;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.civ.Towns;
import dev.primordia.neoforge.civ.field.FieldTrip;
import dev.primordia.neoforge.civ.field.LordDuels;
import dev.primordia.neoforge.civ.field.LordMeetings;
import dev.primordia.neoforge.civ.rival.CityPeople;
import dev.primordia.neoforge.civ.rival.CityTalk;
import dev.primordia.neoforge.civ.rival.Civilizations;
import dev.primordia.neoforge.civ.rival.Colosseums;
import dev.primordia.neoforge.civ.rival.RivalActs;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.civ.rival.RivalCityData;
import dev.primordia.neoforge.civ.rival.RivalCityWorld;
import dev.primordia.neoforge.civ.war.Leaders;
import dev.primordia.neoforge.civ.war.LordSieges;
import dev.primordia.neoforge.civ.war.RealmWars;
import dev.primordia.neoforge.civ.war.Roamers;
import dev.primordia.neoforge.civ.war.TownSides;
import dev.primordia.neoforge.civ.war.WonOver;
import dev.primordia.neoforge.contest.Champions;
import dev.primordia.neoforge.contest.ColosseumFights;
import dev.primordia.neoforge.contest.Trials;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.entity.Presets;
import dev.primordia.neoforge.form.Forms;
import dev.primordia.neoforge.species.SpeciesRegistry;
import dev.primordia.neoforge.stage.Stages;
import dev.primordia.neoforge.voyage.Adventures;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/** What a people holds its championships at (docs/championships.md), what a champion has of them, and a lord who is challenged on the road (docs/roaming-parties.md). */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class ContestKindGameTests {
    private ContestKindGameTests() {}

    // ---- bodies and cities --------------------------------------------------------------------------------------------

    /** The starter's body on its legs, with this mouth and these parts more. */
    private static Genome body(String mouth, String... more) {
        Genome g = Presets.ALL.get("starter").apply(UUID.randomUUID());
        List<PartPlacement> parts = new ArrayList<>();
        for (PartPlacement p : g.parts()) parts.add(p.partId().equals("primordia:mouth_basic") ? new PartPlacement("primordia:" + mouth, p.seg(), p.angleDeg(), p.offset(), p.scale(), p.mirror()) : p);
        for (String id : more) parts.add(new PartPlacement("primordia:" + id, .5, 0, Vec3.ZERO, 1, id.startsWith("wing")));
        return g.withParts(parts);
    }

    static Genome of(WayOfLife way) {
        return switch (way) {
            case HERD -> body("mouth_grazer");
            case TANK -> body("mouth_grazer", "body_shell", "spikes_back", "back_ridge");
            case WING -> body("mouth_grazer", "wing_feather");
            case PACK -> body("mouth_gape", "back_ridge", "spikes_back");
            case STALKER -> body("mouth_crusher", "mycel_mantle");
            case SCAVENGER -> body("mouth_tube");
            default -> throw new IllegalArgumentException(way.id());
        };
    }

    /** A species that lives like this, of its own. */
    static UUID species(MinecraftServer server, WayOfLife way) {
        UUID id = UUID.randomUUID();
        SpeciesRegistry.get(server).player(UUID.randomUUID(), id, of(way), of(way), "Folk", "civilization");
        return id;
    }

    private record Held(RivalCity city, Colosseums.Arena arena, ServerPlayer p) {
        Championship open() { return ColosseumFights.open(p.server, city.id()).orElseThrow(); }

        void gone() {
            var level = p.server.overworld();
            RivalCityWorld.forget(p.server, city.id());
            ColosseumFights.forTestsShow(p.server);
            for (int x = -1; x <= arena.spot().width(); x++) for (int z = -1; z <= arena.spot().depth(); z++) for (int y = 1; y <= dev.primordia.core.civ.Colosseum.TOP; y++)
                level.setBlock(arena.at(x, y, z), Blocks.AIR.defaultBlockState(), 2);
        }
    }

    private static ServerPlayer survivor(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.survival(helper);
        TestPlayers.ready(p);
        Forms.set(p, Optional.of(Presets.ALL.get("starter").apply(UUID.randomUUID())));
        return p;
    }

    /** Cities built so far: when a test runs again its city stands elsewhere, as one that finds another's blocks on its ground is not laid. */
    private static int built;

    /** Somebody by the colosseum keeper of a city of this people, with a championship open. */
    private static Held held(GameTestHelper helper, ServerPlayer p, int offset, WayOfLife way) {
        RivalCity c = RivalCityGameTests.city(helper, offset + 10_000 * built++, species(p.server, way));
        helper.assertTrue(CityPeople.of(p.server, c).orElseThrow().way() == way, "They live as they should: " + CityPeople.of(p.server, c).orElseThrow().way());
        RivalCityWorld.lay(p.server.overworld(), c);
        c = RivalCityData.get(p.server).get(c.id()).orElseThrow();
        Colosseums.Arena a = Colosseums.buildNow(p.server.overworld(), c).orElseThrow();
        int[] by = a.spot().building().host();
        BlockPos at = a.at(by[0], 1, by[1]);
        p.teleportTo(at.getX() + .5, at.getY(), at.getZ() + .5);
        p.setHealth(p.getMaxHealth());
        ColosseumFights.openNow(p.server, c).orElseThrow();
        helper.assertTrue(ColosseumFights.forTestsReadsBack(p.server), "Its contest is kept with it");
        return new Held(c, a, p);
    }

    private static boolean there(ServerPlayer p) {
        if (!ColosseumFights.there(p)) {
            java.util.concurrent.locks.LockSupport.parkNanos(5_000_000); // a test server ticks faster than ground is made
            return false;
        }
        p.hasChangedDimension(); // a real client says so, and until then nothing can hurt them
        return true;
    }

    private static boolean home(ServerPlayer p) { return !ArenaLevel.colosseum(p.level()) && FieldTrip.of(p).isEmpty(); }

    private static int liked(MinecraftServer server, RivalCity c, Town t) { return RivalCityData.get(server).existing(c.id(), t.id()).map(x -> x.bar(dev.primordia.core.civ.rival.LoyaltySource.CHAMPIONSHIP.bar)).orElse(0); }

    private static void to(ServerPlayer p, net.minecraft.world.phys.Vec3 at) { p.teleportTo(at.x, at.y, at.z); }

    private static void blow(ServerPlayer by, CreatureEntity c, float amount) {
        c.invulnerableTime = 0;
        c.hurt(ColosseumGameTests.sure(by), amount);
    }

    private static void blow(CreatureEntity by, ServerPlayer p, float amount) {
        p.invulnerableTime = 0;
        p.hurt(by.damageSources().mobAttack(by), amount);
    }

    // ---- each people's contest ------------------------------------------------------------------------------------------

    /** A Herd holds the stand: seconds in the ring are points, whoever is out of it has none, and the side with more goes on. */
    @GameTest(template = "floor", batch = "contest_kind_stand", timeoutTicks = 6000)
    public static void aHerdsPeopleHoldTheStandAndTheRingScores(GameTestHelper helper) {
        ServerPlayer p = survivor(helper);
        Held h = held(helper, p, 90_000, WayOfLife.HERD);
        helper.assertTrue(h.open().contest() == Contest.STAND, "The stand: " + h.open().contest());
        helper.assertTrue(ColosseumFights.fight(p, h.city.id(), 0), "Entered");
        int[] on = {0, 0, 0}; // ticks of it, points when they stepped out, and some time after
        boolean[] done = {false};
        helper.onEachTick(() -> {
            if (done[0] || !there(p)) return;
            ColosseumFights.forTestsHurry(p);
            p.setHealth(p.getMaxHealth());
            if (ColosseumFights.waits(p) || ColosseumFights.foes(p).isEmpty()) return;
            Scene s = Scenes.of(p);
            on[0]++;
            for (CreatureEntity c : p.serverLevel().getEntitiesOfClass(CreatureEntity.class, p.getBoundingBox().inflate(100), c -> c.ringSide() != dev.primordia.core.contest.RingSide.NONE)) { // none of them gets to the ring, or is out of it
                var far = s.at(20, s.plan().floor(20, 0), 0);
                c.teleportTo(far.x, far.y, far.z);
                c.setHealth(c.getMaxHealth());
            }
            boolean in = on[0] <= 210 || on[0] > 330;
            to(p, s.at(in ? 0.5 : -16, s.plan().floor(in ? 0 : -16, 0), 0.5));
            int[] points = ColosseumFights.forTestsPoints(p);
            if (on[0] == 210) {
                helper.assertTrue(points[0] >= 9 && points[0] <= 11 && points[1] == 0, "A point for each second in the ring, and none for those who are out of it: " + points[0] + " " + points[1]);
                on[1] = points[0];
            }
            if (on[0] == 330) helper.assertTrue(points[0] <= on[1] + 1 && points[1] == 0, "None out of the ring: " + on[1] + " and then " + points[0]);
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(on[0] > 330 && ColosseumFights.waits(p) && ColosseumFights.round(p) == 1, "The most points go on after the time is up: round " + ColosseumFights.round(p));
            helper.assertTrue(on[0] >= TrialRules.ticks(Contest.STAND) / 2, "Not before the others could not catch up: " + on[0]);
            done[0] = true;
            Scenes.leaves(p);
            helper.assertTrue(home(p), "Home");
            h.gone();
        });
    }

    /** A Tank holds the long bout: nobody is out with three tenths of their health left, but with one. */
    @GameTest(template = "floor", batch = "contest_kind_long", timeoutTicks = 6000)
    public static void aTanksPeopleFightOnPastThreeTenths(GameTestHelper helper) {
        ServerPlayer p = survivor(helper);
        Held h = held(helper, p, 93_000, WayOfLife.TANK);
        helper.assertTrue(h.open().contest() == Contest.LONG_BOUT && TrialRules.ticks(Contest.LONG_BOUT) == 2 * TrialRules.ticks(Contest.FIGHT), "The long bout, twice as long: " + h.open().contest());
        helper.assertTrue(ColosseumFights.fight(p, h.city.id(), 0), "Entered");
        CreatureEntity[] foe = {null};
        int[] wait = {0};
        boolean[] done = {false};
        helper.onEachTick(() -> {
            if (done[0] || !there(p)) return;
            ColosseumFights.forTestsHurry(p);
            List<CreatureEntity> foes = ColosseumFights.foes(p);
            if (foes.isEmpty()) return;
            if (foe[0] == null) {
                foe[0] = foes.getFirst();
                foe[0].setHealth(foe[0].getMaxHealth() * .25f);
                blow(p, foe[0], .5f);
                helper.assertTrue(foe[0].getHealth() < foe[0].getMaxHealth() * .25f, "The blow counts: " + foe[0].getHealth());
                p.setHealth(p.getMaxHealth() * .25f);
                blow(foes.getLast(), p, .5f);
                helper.assertTrue(p.getHealth() < p.getMaxHealth() * .25f, "And on the player: " + p.getHealth());
                return;
            }
            p.setHealth(p.getMaxHealth());
            if (++wait[0] == 3) {
                helper.assertTrue(foes.contains(foe[0]), "With less than three tenths they fight on");
                foe[0].setHealth(foe[0].getMaxHealth() * .11f);
                blow(p, foe[0], foe[0].getMaxHealth() * .1f);
            }
            if (wait[0] == 6) {
                helper.assertTrue(!foes.contains(foe[0]), "Under one tenth they are out");
                done[0] = true;
            }
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(done[0], "Fought");
            Scenes.leaves(p);
            helper.assertTrue(home(p), "Home");
            h.gone();
        });
    }

    /** Whether the lid is on, by what the world has at the first spot the plan says it closes. */
    private static boolean lid(Scene s) {
        for (int x = -30; x <= 30; x++) for (int z = -25; z <= 25; z++) for (int y = 1; y <= ColosseumPlan.LIFTED; y++)
            if (s.plan().lifts(x, y, z)) return s.level().getBlockState(BlockPos.containing(s.at(x + .5, y, z + .5))).is(Blocks.BARRIER);
        throw new net.minecraft.gametest.framework.GameTestAssertException("It has a lid");
    }

    /**
     * A Wing's people hold the air course: the lid is off for each round and on again after it, nobody hurts anybody, and the others fly the gates.
     * The champion has a step to a part of theirs, once in ten days, the other cities of that side think better of the town, and a lord of such a people takes up their challenge.
     */
    @GameTest(template = "floor", batch = "contest_kind_air", timeoutTicks = 24_000)
    public static void aWingsPeopleRaceUnderAnOpenSky(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.survival(helper);
        var tribe = TownGameTests.chief(helper, p);
        Stages.completeCurrent(p);
        Town town = Towns.found(p, TownGameTests.hall(helper, p), "Racehold").orElseThrow();
        TestPlayers.ready(p);
        Forms.set(p, Optional.of(Presets.ALL.get("starter").apply(UUID.randomUUID())));
        Held h = held(helper, p, 96_000, WayOfLife.WING);
        MinecraftServer server = p.server;
        RivalCity kin = new RivalCity(UUID.randomUUID(), "Kinholm", h.city.species(), 0, RivalTrait.BUILDER, h.city.dim(), h.city.x() + 400, h.city.y(), h.city.z(), 1, 1, 4, List.of(TownBuilding.HOUSE),
                dev.primordia.core.sim.Stockpile.EMPTY, 0, -1, List.of("minecraft:sand"), "minecraft:wheat", 0, Long.MAX_VALUE, true);
        RivalCityData.get(server).put(kin);
        Civilizations.ensure(server, List.of(h.city, kin));
        helper.assertTrue(Civilizations.together(server, h.city.id(), kin.id()), "Two cities of one side");
        helper.assertTrue(h.open().contest() == Contest.AIR_COURSE, "The air course: " + h.open().contest());
        int thought = RivalCities.relation(server, kin, town), steps = Adventures.forTestsSteps(p);
        helper.assertTrue(ColosseumFights.fight(p, h.city.id(), 0), "Entered");
        int[] seen = {0, 0}, rounds = {1};
        Scene[] scene = {null};
        boolean[] done = {false};
        helper.onEachTick(() -> {
            if (done[0] || !there(p)) return;
            if (scene[0] == null) scene[0] = Scenes.of(p);
            if (ColosseumFights.waits(p)) {
                helper.assertTrue(!scene[0].lifted() && lid(scene[0]), "The lid is on again after the round");
                helper.assertTrue(ColosseumFights.fight(p, h.city.id(), 0), "On to the next: health " + p.getHealth() + ", downed " + Forms.isDowned(p) + ", colosseum " + Colosseums.of(server, h.city.id()).isPresent());
                rounds[0]++;
                return;
            }
            helper.assertTrue(scene[0].lifted() && !lid(scene[0]), "The lid is off while they race");
            ColosseumFights.forTestsHurry(p);
            List<CreatureEntity> foes = ColosseumFights.foes(p);
            if (foes.isEmpty()) return;
            if (seen[0]++ == 0) {
                blow(p, foes.getFirst(), 1000);
                blow(foes.getFirst(), p, 1000);
                helper.assertTrue(foes.getFirst().getHealth() == foes.getFirst().getMaxHealth() && p.getHealth() == p.getMaxHealth(), "Nobody is hurt in a race");
            }
            seen[1] = Math.max(seen[1], ColosseumFights.forTestsPassed(p));
            if (seen[1] >= 2) ColosseumFights.forTestsGate(p).ifPresent(g -> to(p, g)); // who is as quick as this is home before the others have begun
        });
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(rounds[0] == Championship.ROUNDS && !ColosseumFights.fought(p), "First in every round: " + rounds[0])).thenExecute(() -> {
            done[0] = true;
            try {
                helper.assertTrue(!scene[0].lifted(), "The lid is on again");
                helper.assertTrue(seen[1] >= 2, "The others fly the gates too: " + seen[1]);
                helper.assertTrue(Adventures.forTestsSteps(p) == steps + 1, "One step to a part of theirs: " + (Adventures.forTestsSteps(p) - steps));
                helper.assertTrue(RivalCities.relation(server, kin, town) == thought + 5, "The other city thinks better of the town: " + thought + " and then " + RivalCities.relation(server, kin, town));
                helper.assertTrue(liked(server, h.city, town) >= dev.primordia.core.contest.ColosseumRules.INFLUENCE / 2, "And the Influence as ever, or half of it where a greater city is near: " + liked(server, h.city, town));
                helper.assertTrue(Champions.is(server, p.getUUID(), WayOfLife.WING) && !Champions.is(server, p.getUUID(), WayOfLife.HERD), "A champion of theirs");
                Champions.forTestsWon(p, h.city, town);
                helper.assertTrue(Adventures.forTestsSteps(p) == steps + 1, "No second step within ten days");
            } finally {
                if (!home(p)) Scenes.leaves(p);
                h.gone();
                for (RivalCity c : List.of(h.city, kin)) {
                    RivalActs.Data.get(server).forget(c.id());
                    RivalCityData.get(server).forgetCity(c.id());
                }
                TownGameTests.cleanUp(helper, tribe);
            }
        }).thenSucceed();
    }

    /** A body of the heavy class. */
    private static Genome heavy() {
        String[] more = {"back_ridge", "spikes_back", "body_shell", "horns_ram", "horn_single", "brow_ridges"};
        for (int n = 1; n <= 6; n++) {
            Genome g = body("mouth_gape", java.util.stream.Stream.generate(() -> more).limit(n).flatMap(java.util.Arrays::stream).toArray(String[]::new));
            if (Trials.bodyClass(g) == BodyClass.HEAVY) return g;
        }
        throw new net.minecraft.gametest.framework.GameTestAssertException("No body is heavy");
    }

    /** What a blow takes of somebody's health, who is whole again after it. */
    private static float takes(net.minecraft.world.entity.LivingEntity e, Runnable blow) {
        e.setHealth(e.getMaxHealth());
        blow.run();
        float took = e.getMaxHealth() - e.getHealth();
        e.setHealth(e.getMaxHealth());
        return took;
    }

    private static boolean near(float a, double b) { return Math.abs(a - b) < .02; }

    /** A championship is held for the class of its host's people, which is saved with it and told. A player above it pays for that, and one below it doesn't. */
    @GameTest(template = "floor", batch = "contest_kind_class", timeoutTicks = 6000)
    public static void aHeavierBodyPaysInALighterChampionship(GameTestHelper helper) {
        ServerPlayer p = survivor(helper);
        var server = p.server;
        Held h = held(helper, p, 99_000, WayOfLife.PACK);
        BodyClass own = Trials.bodyClass(server, h.city);
        helper.assertTrue(own == BodyClass.LIGHT && ColosseumFights.forTestsKept(server, h.city.id()).equals(Optional.of(own)), "Settled when it opens: " + own + " " + ColosseumFights.forTestsKept(server, h.city.id()));
        ColosseumFights.forTestsKept(server, h.city.id(), Optional.empty());
        helper.assertTrue(ColosseumFights.forTestsReadsBack(server) && ColosseumFights.forTestsKept(server, h.city.id()).isEmpty() && h.open().held().equals(Optional.of(own)), "One from before there were classes has its host's");
        ColosseumFights.forTestsKept(server, h.city.id(), Optional.of(BodyClass.HEAVY));
        helper.assertTrue(ColosseumFights.forTestsReadsBack(server) && h.open().held().equals(Optional.of(BodyClass.HEAVY)), "It is kept as it was settled, whoever lives there later");
        helper.assertTrue(ColosseumFights.forTestsLine(p, h.city).contains(Trials.name(BodyClass.HEAVY).getString()), "And told: " + ColosseumFights.forTestsLine(p, h.city));
        helper.assertTrue(ColosseumFights.fight(p, h.city.id(), 0), "A light body may enter a heavy class");
        int[] at = {0};
        helper.startSequence().thenWaitUntil(() -> {
            if (there(p)) ColosseumFights.forTestsHurry(p);
            helper.assertTrue(ColosseumFights.there(p) && !ColosseumFights.foes(p).isEmpty(), "It begins");
        }).thenExecute(() -> {
            helper.assertTrue(ColosseumFights.forTestsAbove(p) == 0, "and pays nothing for it");
            ColosseumFights.forTestsCrash(p);
            Scenes.leaves(p);
            ColosseumFights.forTestsKept(server, h.city.id(), Optional.of(BodyClass.LIGHT));
            Forms.set(p, Optional.of(heavy()));
        }).thenWaitUntil(() -> {
            if (at[0] == 0 && home(p) && ColosseumFights.fight(p, h.city.id(), 0)) at[0] = 1;
            helper.assertTrue(at[0] == 1 && there(p), "A heavy body may enter a light one");
            ColosseumFights.forTestsHurry(p);
            helper.assertTrue(!ColosseumFights.foes(p).isEmpty(), "It begins again");
        }).thenExecute(() -> {
            helper.assertTrue(ColosseumFights.forTestsAbove(p) == 2, "Two classes above: " + ColosseumFights.forTestsAbove(p));
            CreatureEntity foe = ColosseumFights.foes(p).getFirst();
            float[] deals = new float[3], takes = new float[3];
            for (int above = 0; above <= 2; above++) {
                ColosseumFights.forTestsAbove(p, above);
                deals[above] = takes(foe, () -> blow(p, foe, 6));
                takes[above] = takes(p, () -> blow(foe, p, 4));
            }
            helper.assertTrue(deals[0] > 1 && near(deals[1], deals[0] * .85) && near(deals[2], deals[0] * .7), "Their blows do 15% less for each: " + java.util.Arrays.toString(deals));
            helper.assertTrue(takes[0] > 1 && near(takes[1], takes[0] * 1.15) && near(takes[2], takes[0] * 1.3), "And they take 15% more: " + java.util.Arrays.toString(takes));
            Scenes.leaves(p);
            helper.assertTrue(home(p), "Home");
            h.gone();
        }).thenSucceed();
    }

    /** Two of one grade have what their bodies give them: one of a pack strikes harder than one of a herd. And a herd that stands in the ring is hurt like anybody else. */
    @GameTest(template = "floor", batch = "contest_kind_body", timeoutTicks = 6000)
    public static void aFightersBodyShapesItsGradeInAContest(GameTestHelper helper) {
        ServerPlayer p = survivor(helper);
        Held h = held(helper, p, 102_000, WayOfLife.PACK);
        double[] attack = new double[2];
        int[] on = {0, 0}; // which of the two, and whether they were asked
        WayOfLife[] ways = {WayOfLife.PACK, WayOfLife.HERD};
        boolean[] done = {false};
        helper.onEachTick(() -> {
            if (done[0]) return;
            if (on[1] == 0) {
                if (!home(p)) return;
                var foe = new dev.primordia.core.contest.Fighter("Foe", "Nowhere", UUID.randomUUID(), TrialRules.LORD);
                String no = ColosseumFights.duel(p, new ColosseumFights.Duel(foe, of(ways[on[0]]), h.city.id(), Contest.STAND, () -> { }, how -> { }));
                helper.assertTrue(no.isEmpty(), "It comes to a fight: " + no);
                on[1] = 1;
                return;
            }
            if (!there(p)) return;
            ColosseumFights.forTestsHurry(p);
            List<CreatureEntity> foes = ColosseumFights.foes(p);
            if (foes.isEmpty()) return;
            CreatureEntity c = foes.getFirst();
            var is = TrialRules.shaped(Trials.build(of(ways[on[0]])), TrialRules.LORD);
            attack[on[0]] = c.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.ATTACK_DAMAGE);
            helper.assertTrue(near((float) attack[on[0]], is.attack()) && near(c.getMaxHealth(), is.health()) && near(c.getArmorValue(), Math.floor(is.armour())), "As the rules shape it: " + c.getMaxHealth() + " " + attack[on[0]] + " " + c.getArmorValue() + " and " + is);
            Scene s = Scenes.of(p);
            to(p, s.at(-10, s.plan().floor(-10, 0), 0.5));
            var in = s.at(0.5, s.plan().floor(0, 0), 0.5);
            var out = s.at(12.5, s.plan().floor(12, 0), 0.5);
            c.teleportTo(in.x, in.y, in.z);
            float inside = takes(c, () -> blow(p, c, 10));
            c.teleportTo(out.x, out.y, out.z);
            float outside = takes(c, () -> blow(p, c, 10));
            helper.assertTrue(inside > 1 && near(inside, outside), "The ring spares nobody, whatever they eat: " + inside + " " + outside);
            ColosseumFights.forTestsCrash(p);
            if (!home(p)) Scenes.leaves(p);
            on[0]++;
            on[1] = 0;
            done[0] = on[0] == 2;
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(done[0], "Both seen");
            helper.assertTrue(attack[0] > attack[1] * 1.1, "A pack's strikes harder: " + attack[0] + " " + attack[1]);
            h.gone();
        });
    }

    /** What each people holds: those whose own contest can't be held yet fight, and Scroungers hold their nearest neighbours'. */
    @GameTest(template = "floor", batch = "contest_kind_neighbour")
    public static void whoHasNoContestHoldsAnothers(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        var data = RivalCityData.get(server);
        List<RivalCity> made = new ArrayList<>();
        try {
            WayOfLife[] ways = {WayOfLife.SCAVENGER, WayOfLife.HERD, WayOfLife.TANK, WayOfLife.STALKER};
            for (int i = 0; i < ways.length; i++) {
                RivalCity c = new RivalCity(UUID.randomUUID(), "Town " + i, species(server, ways[i]), 0, RivalTrait.BUILDER, helper.getLevel().dimension().location().toString(), 400_000 + 500 * i, 64, 400_000, 1, 1, 4, List.of(TownBuilding.HOUSE),
                        dev.primordia.core.sim.Stockpile.EMPTY, 0, -1, List.of("minecraft:sand"), "minecraft:wheat", 0, Long.MAX_VALUE, true);
                helper.assertTrue(CityPeople.of(server, c).orElseThrow().way() == ways[i], ways[i] + " is " + CityPeople.of(server, c).orElseThrow().way());
                data.put(c);
                made.add(c);
            }
            helper.assertTrue(Trials.of(server, made.get(0)) == Contest.STAND, "Scroungers hold what the nearest people does: " + Trials.of(server, made.get(0)));
            helper.assertTrue(Trials.of(server, made.get(1)) == Contest.STAND && Trials.of(server, made.get(2)) == Contest.LONG_BOUT, "Others their own");
            helper.assertTrue(Trials.of(server, made.get(3)) == Contest.FIGHT, "There is no hunt yet: " + Trials.of(server, made.get(3)));
        } finally {
            made.forEach(c -> data.forgetCity(c.id()));
        }
        helper.succeed();
    }

    // ---- a lord on the road -----------------------------------------------------------------------------------------------

    /** A player who leads a town, out in the open, with a lord of a city of this people before them. */
    private static final class Road {
        final GarrisonGameTests.Place at;
        final RivalCity city;
        final Roamer lord;
        final Set<UUID> all;
        final GameTestHelper helper;

        Road(GameTestHelper helper, String name, WayOfLife way) {
            this.helper = helper;
            ServerPlayer p = TestPlayers.survival(helper);
            var tribe = TownGameTests.chief(helper, p);
            Stages.completeCurrent(p);
            at = new GarrisonGameTests.Place(p, tribe, Towns.found(p, TownGameTests.hall(helper, p), name).orElseThrow(), List.of());
            TestPlayers.ready(p);
            Forms.set(p, Optional.of(Presets.ALL.get("starter").apply(UUID.randomUUID())));
            city = GarrisonGameTests.foeholm(helper, at, 0, 4);
            SpeciesRegistry.get(p.server).player(UUID.randomUUID(), city.species(), of(way), of(way), "Foes", "civilization");
            all = Set.of(city.id(), at.town().id());
            p.setHealth(p.getMaxHealth());
            lord = Roamers.forTestsLord(p.server, city.id(), p.getX() + 4, p.getZ());
            Roamers.forTestsTick(p.server);
        }

        ServerPlayer p() { return at.p(); }

        Town town() { return at.town(); }

        MinecraftServer server() { return at.p().server; }

        Roamer now() { return Roamers.get(server(), lord.id()).orElseThrow(); }

        Optional<LordDuels.Offer> offer() { return LordDuels.offer(p(), now()); }

        int thinks() { return RivalCities.relation(server(), city, town()); }

        void thinks(int of) { RivalCities.addRelation(server(), city.id(), town().id(), of - thinks(), "test"); }

        int speaker() { return LordMeetings.forTestsSpeaker(p()).orElse(-1); }

        void challenge() {
            helper.assertTrue(LordMeetings.open(p(), now(), Roamers.bearer(lord.id()).orElseThrow()), "He speaks");
            CityTalk.act(p(), speaker(), "lord:duel");
            CityTalk.act(p(), speaker(), "lord:duel:yes!");
        }

        void gone() {
            if (ColosseumFights.fought(p())) ColosseumFights.forTestsCrash(p());
            if (!home(p())) Scenes.leaves(p());
            WonOver.forTestsForget(server());
            LordSieges.forTestsForget(server(), all);
            Roamers.forTestsForget(server(), all);
            Leaders.forTestsForget(server(), all);
            RealmWars.forTestsForget(server(), all);
            TownSides.forTestsForget(server(), all);
            GarrisonGameTests.unmeet(helper, at);
        }
    }

    /** Who says yes: whoever thinks no ill of the town, whoever is Martial, and always to a champion of their people. Never where a siege is, and nobody twice in five days. */
    @GameTest(template = "floor", batch = "meeting_duel_answer")
    public static void aLordAnswersAChallengeByTheRules(GameTestHelper helper) {
        Road r = new Road(helper, "Askhold", WayOfLife.HERD);
        var server = r.server();
        try {
            boolean martial = Leaders.of(server, r.city.id()).orElseThrow().trait() == RivalTrait.MARTIAL;
            r.thinks(0);
            var is = r.offer().orElseThrow();
            helper.assertTrue(is.how() == Contest.STAND && is.open() && is.answer() == (martial ? Answer.MARTIAL : Answer.WILL), "One who thinks no ill of the town will: " + is.answer() + " " + is.no());
            r.thinks(-10);
            is = r.offer().orElseThrow();
            helper.assertTrue(is.answer() == (martial ? Answer.MARTIAL : Answer.WONT) && is.open() == martial, "One who does won't, unless he is Martial: " + is.answer());
            if (!martial) {
                r.challenge();
                helper.assertTrue(!ColosseumFights.fought(r.p()) && WonOver.challenged(server, is.lord().id()) < 0 && r.thinks() == -10, "Asked all the same he stays where he is, and nothing is used up");
            }
            RivalCities.putProgress(server, r.city.id(), r.town().id(), "champion", "tank:" + r.p().getUUID(), 1);
            helper.assertTrue(r.offer().orElseThrow().answer() != Answer.CHAMPION, "A champion of others is nobody to him");
            RivalCities.putProgress(server, r.city.id(), r.town().id(), "champion", "herd:" + r.p().getUUID(), 1);
            helper.assertTrue(r.offer().orElseThrow().answer() == Answer.CHAMPION && r.offer().orElseThrow().open(), "A champion of his people is never turned down");
            WonOver.challenge(server, is.lord().id());
            helper.assertTrue(r.offer().orElseThrow().answer() == Answer.RESTS && !r.offer().orElseThrow().open(), "But not twice in five days");
            WonOver.forTestsForget(server);
            // Nothing of a siege is settled like this.
            Roamer was = r.now();
            Roamers.forTestsPut(server, was.with(new Roamer.Purpose(Roamer.Goal.BESIEGE, r.city.id(), was.x(), was.z(), 0)));
            helper.assertTrue(r.offer().orElseThrow().no().isPresent() && !r.offer().orElseThrow().open(), "Not one who lays siege");
            Roamers.forTestsPut(server, was);
            helper.assertTrue(r.offer().orElseThrow().open(), "Once he doesn't, he can be asked again");
            RivalCity near = new RivalCity(UUID.randomUUID(), "Foeholm", r.city.species(), 0, RivalTrait.BUILDER, r.city.dim(), r.p().getBlockX() + 40, r.p().getBlockY(), r.p().getBlockZ(), 1, 1, 4, List.of(TownBuilding.HOUSE),
                    dev.primordia.core.sim.Stockpile.EMPTY, 0, -1, List.of("minecraft:sand"), "minecraft:wheat", 0, Long.MAX_VALUE, true);
            RivalCityData.get(server).put(near);
            LordSieges.forTestsCamp(server, new LordSieges.Camp(near.id(), r.city.id(), List.of(), 1, 0, 0, 0));
            helper.assertTrue(r.offer().orElseThrow().no().isPresent(), "Nor anybody near a city under siege");
            Roamers.forTestsShow(server, was.id());
            r.challenge();
            helper.assertTrue(!ColosseumFights.fought(r.p()), "Asked all the same, nobody goes anywhere");
            LordSieges.forTestsForget(server, Set.of(near.id()));
            RivalCityData.get(server).forgetCity(near.id());
        } finally {
            r.gone();
        }
        helper.succeed();
    }

    /** Beaten at his own contest, a lord leaves the town's parties alone for three days, his city thinks better of the town, and he is easier to win over. */
    @GameTest(template = "floor", batch = "meeting_duel_win", timeoutTicks = 4000)
    public static void aBeatenLordStandsDown(GameTestHelper helper) {
        Road r = new Road(helper, "Duelhold", WayOfLife.HERD);
        var server = r.server();
        r.thinks(10);
        var lord = Leaders.of(server, r.city.id()).orElseThrow();
        int liked = liked(server, r.city, r.town());
        helper.assertTrue(!LordMeetings.leaves(server, r.p().getUUID(), r.now()), "Until then he leaves nobody alone");
        r.challenge();
        boolean[] done = {false}, one = {false};
        helper.onEachTick(() -> {
            if (done[0] || !there(r.p())) return;
            ColosseumFights.forTestsHurry(r.p());
            List<CreatureEntity> foes = ColosseumFights.foes(r.p());
            to(r.p(), Scenes.of(r.p()).at(0.5, Scenes.of(r.p()).plan().floor(0, 0), 0.5));
            if (foes.isEmpty()) return;
            one[0] |= foes.size() == 1 && foes.getFirst().getName().getString().equals(lord.name());
            blow(r.p(), foes.getFirst(), 10_000);
        });
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(one[0] && !ColosseumFights.fought(r.p()), "One against one, and decided")).thenExecute(() -> {
            done[0] = true;
            try {
                helper.assertTrue(r.thinks() == 15, "His city thinks better of the town: " + r.thinks());
                helper.assertTrue(liked(server, r.city, r.town()) == liked + 8, "And it has Influence there: " + liked(server, r.city, r.town()));
                helper.assertTrue(r.now().roster().size() == r.lord.roster().size() && Leaders.of(server, r.city.id()).orElseThrow().id().equals(lord.id()), "He lives, and so do his troops");
                helper.assertTrue(WonOver.spares(server, r.now(), r.town().id()) && !WonOver.spares(server, r.now(), UUID.randomUUID()), "He leaves this town alone");
                helper.assertTrue(LordMeetings.leaves(server, r.p().getUUID(), r.now()) && LordMeetings.forTestsSpeaker(r.p()).isEmpty(), "He doesn't come for them, and the meeting is over");
                helper.assertTrue(WonOver.forTestsReadsBack(server), "All of it is kept as written");
                helper.assertTrue(Champions.hasBeaten(server, r.p().getUUID(), lord.id()) && WonOver.offer(r.p(), r.now(), r.town()).orElseThrow().beaten(), "Easier to win over");
                helper.assertTrue(r.offer().orElseThrow().answer() == Answer.RESTS, "He rests now");
                WonOver.attacked(server, r.now(), r.town().id());
                helper.assertTrue(!WonOver.spares(server, r.now(), r.town().id()) && r.offer().orElseThrow().answer() == Answer.RESTS, "Attacked, he owes them nothing any more");
            } finally {
                r.gone();
            }
        }).thenSucceed();
    }

    /** Whoever loses to a lord has lost a little of what his city thinks of the town, and the talk goes on where it was. */
    @GameTest(template = "floor", batch = "meeting_duel_lose", timeoutTicks = 6000)
    public static void whoeverLosesToALordIsBackBeforeHim(GameTestHelper helper) {
        Road r = new Road(helper, "Losehold", WayOfLife.PACK);
        var server = r.server();
        r.thinks(10);
        float came = r.p().getMaxHealth() / 2;
        r.p().setHealth(came);
        r.challenge();
        boolean[] struck = {false};
        helper.onEachTick(() -> {
            if (struck[0] || !there(r.p())) return;
            ColosseumFights.forTestsHurry(r.p());
            List<CreatureEntity> foes = ColosseumFights.foes(r.p());
            if (foes.isEmpty()) return;
            struck[0] = true;
            blow(foes.getFirst(), r.p(), 1000);
        });
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(struck[0] && !ColosseumFights.fought(r.p()), "Lost")).thenExecute(() -> {
            helper.assertTrue(r.p().isAlive() && r.p().getHealth() <= came && r.thinks() == 7, "They live, no fitter than they came, and his city thinks a little less of them: " + r.p().getHealth() + " " + r.thinks());
            helper.assertTrue(!WonOver.spares(server, r.now(), r.town().id()) && WonOver.challenged(server, Leaders.of(server, r.city.id()).orElseThrow().id()) >= 0, "He owes them nothing, and rests");
            Scenes.leaves(r.p());
        }).thenWaitUntil(() -> {
            Roamers.forTestsShow(server, r.lord.id());
            helper.assertTrue(home(r.p()) && LordMeetings.forTestsSpeaker(r.p()).filter(id -> r.p().level().getEntity(id) == Roamers.bearer(r.lord.id()).orElse(null)).isPresent(), "And the talk goes on with him: " + LordMeetings.forTestsSpeaker(r.p()));
        }).thenExecute(() -> {
            try {
                CityTalk.act(r.p(), r.speaker(), "lord:about");
                CityTalk.act(r.p(), r.speaker(), "lord:duel:yes!");
                helper.assertTrue(!ColosseumFights.fought(r.p()) && LordMeetings.forTestsSpeaker(r.p()).isPresent(), "But there is no second try today");
            } finally {
                r.gone();
            }
        }).thenSucceed();
    }
}
