package dev.primordia.neoforge.test;

import dev.primordia.api.event.DeedEvent;
import dev.primordia.core.civ.Town;
import dev.primordia.core.galaxy.Star;
import dev.primordia.core.journal.JournalExtras;
import dev.primordia.core.lineage.Path;
import dev.primordia.core.progress.StageBadges;
import dev.primordia.core.stage.Stage;
import dev.primordia.core.voyage.Badges;
import dev.primordia.core.voyage.Hull;
import dev.primordia.core.voyage.Philosophy;
import dev.primordia.core.voyage.Ranks;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.Skyfall;
import dev.primordia.neoforge.civ.Towns;
import dev.primordia.neoforge.data.Evolution;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.form.Forms;
import dev.primordia.neoforge.money.Money;
import dev.primordia.neoforge.stage.Stages;
import dev.primordia.neoforge.voyage.Deeds;
import dev.primordia.neoforge.voyage.Empires;
import dev.primordia.neoforge.voyage.Galaxies;
import dev.primordia.neoforge.voyage.Jumps;
import dev.primordia.neoforge.voyage.ShipEntity;
import dev.primordia.neoforge.voyage.ShipTools;
import dev.primordia.neoforge.voyage.ShipPowers;
import dev.primordia.neoforge.voyage.Voids;
import dev.primordia.neoforge.voyage.Voyage;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/** Philosophies and their ship powers, badges and ranks (Galaxy phase 8), on the test world. */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class DeedGameTests {
    private DeedGameTests() {}

    private static final Path P = Path.PEACEFUL, M = Path.MIDDLE, A = Path.AGGRESSIVE;

    /** A town leader at the helm of their ship over their own pad, just into Voyage. {@link #close} tidies it away. */
    private static final class Pilot {
        final GameTestHelper helper;
        final ServerPlayer p;
        final ServerLevel level;
        final dev.primordia.core.tribe.Tribe tribe;
        final Town town;
        final BlockPos pad, core;
        final int x, z;
        final List<Entity> made = new ArrayList<>();

        Pilot(GameTestHelper helper, Path... paths) {
            this.helper = helper;
            p = TestPlayers.mock(helper);
            level = helper.getLevel();
            tribe = TownGameTests.chief(helper, p);
            Stages.completeCurrent(p);
            town = Towns.found(p, TownGameTests.hall(helper, p), "Oakmere").orElseThrow();
            pad = helper.absolutePos(new BlockPos(6, 21, 0)); // clear of the hall and the plots around: its deck hangs in the air
            x = pad.getX() + 400;
            z = pad.getZ();
            force(true);
            BlockPos ground = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, new BlockPos(x, 0, z)).below();
            core = Skyfall.forTestsLand(level, town.id(), ground);
            Skyfall.forTestsUse(p, core);
            helper.assertTrue(Deeds.philosophy(p).isEmpty(), "No philosophy before Voyage");
            helper.assertTrue(Voyage.forTestsPlacePad(p, level, pad).isEmpty(), "The pad goes down in town");
            helper.assertTrue(Stages.current(p).equals(Stage.VOYAGE) && Deeds.philosophy(p).isPresent(), "Entering Voyage settles a philosophy");
            p.getInventory().clearContent();
            TownGameTests.give(p, Hull.DART.cost);
            Voyage.forTestsUsePad(p, level, pad);
            p.startRiding(ship(), true);
            helper.assertTrue(ship().getControllingPassenger() == p, "At the helm");
            if (paths.length > 0) Deeds.forTestsSettle(p, List.of(paths));
        }

        private void force(boolean on) {
            for (int cx = (x - 8) >> 4; cx <= (x + 8) >> 4; cx++)
                for (int cz = (z - 8) >> 4; cz <= (z + 8) >> 4; cz++) {
                    level.setChunkForced(cx, cz, on);
                    if (on) level.getChunk(cx, cz);
                }
        }

        ShipEntity ship() {
            return Voyage.forTestsBody(p).orElseThrow();
        }

        /** Uses the power, which must work, cost no fuel and be spent for the day. */
        void use() {
            int fuel = Voyage.Data.get(p.server).ship(p.getUUID()).orElseThrow().fuel();
            helper.assertTrue(Deeds.page(p).ready() && ShipPowers.use(p), "The power works");
            helper.assertTrue(!Deeds.page(p).ready() && !ShipPowers.use(p), "Once a day");
            helper.assertTrue(Voyage.Data.get(p.server).ship(p.getUUID()).orElseThrow().fuel() == fuel, "It costs no fuel");
        }

        /** A power with nothing to act on is kept for later. */
        void keeps(String why) {
            helper.assertTrue(!ShipPowers.use(p) && Deeds.page(p).ready(), why);
        }

        <T extends Entity> T add(T e) {
            made.add(e);
            return e;
        }

        CreatureEntity creature(int dx) {
            CreatureEntity c = Primordia.CREATURE.get().create(level);
            c.setGenome(Forms.genome(p).orElseThrow());
            c.moveTo(pad.getX() + 0.5 + dx, pad.getY() + 1, pad.getZ() + 3.5);
            level.addFreshEntity(c);
            return add(c);
        }

        Mob zombie() {
            Mob m = EntityType.ZOMBIE.create(level);
            m.moveTo(pad.getX() - 2.5, pad.getY() + 1, pad.getZ() + 4.5);
            m.setPersistenceRequired();
            level.addFreshEntity(m);
            return add(m);
        }

        void close() {
            SaveCorpusWriter.snapshot(p.server); // no-op unless writing the save corpus
            ShipPowers.forTestsForget(p);
            made.forEach(Entity::discard);
            p.getInventory().clearContent();
            p.stopRiding();
            Voyage.forTestsBody(p).ifPresent(Entity::discard);
            Galaxies.forTestsForget(p.server, List.of(town.id(), p.getUUID()), -1);
            Deeds.forTestsForget(p.server, p.getUUID(), town.id());
            Empires.forTestsForget(p.server, town.id(), p.getUUID());
            level.setBlockAndUpdate(pad, Blocks.AIR.defaultBlockState());
            level.setBlockAndUpdate(core, Blocks.AIR.defaultBlockState());
            force(false);
            Voyage.forTestsForget(p.server, town.id(), List.of(p.getUUID()));
            TownGameTests.cleanUp(helper, tribe);
        }
    }

    /** One pilot, one test in one tick, always tidied. */
    private static void with(GameTestHelper helper, Consumer<Pilot> test, Path... paths) {
        Pilot t = new Pilot(helper, paths);
        try {
            test.accept(t);
            helper.succeed();
        } finally {
            t.close();
        }
    }

    // ---- ship powers -------------------------------------------------------------------------------------------

    @GameTest(template = "floor", batch = "voyage_deeds_1")
    public static void aBardCalmsEveryoneNear(GameTestHelper helper) {
        with(helper, t -> {
            helper.assertTrue(Deeds.philosophy(t.p).orElseThrow() == Philosophy.BARD, "Two middle, one of each other");
            Mob zombie = t.zombie();
            zombie.setTarget(t.p);
            helper.assertTrue(zombie.getTarget() == t.p, "It hunts them first");
            var corsair = t.add(Voids.forTestsCorsair(t.level, t.pad.above(12)));
            t.use();
            helper.assertTrue(zombie.getTarget() == null && ShipPowers.calm(zombie) && ShipPowers.calm(corsair), "Calm, Corsair and all");
            zombie.setTarget(t.p);
            helper.assertTrue(zombie.getTarget() == null, "It can't be made to hunt");
            var bystander = t.creature(-1);
            helper.assertTrue(!bystander.hurt(t.level.damageSources().mobAttack(zombie), 2), "Nor to hurt anyone");
            ShipPowers.forTestsEnd(t.p);
            zombie.setTarget(t.p);
            helper.assertTrue(zombie.getTarget() == t.p && bystander.hurt(t.level.damageSources().mobAttack(zombie), 2), "Until it wears off");
        }, M, P, M, A);
    }

    @GameTest(template = "floor", batch = "voyage_deeds_2")
    public static void aShepherdLiftsAPairOfEverySpecies(GameTestHelper helper) {
        with(helper, t -> {
            helper.assertTrue(Deeds.philosophy(t.p).orElseThrow() == Philosophy.SHEPHERD, "Two peaceful, one of each other");
            List<Mob> hens = new java.util.ArrayList<>();
            for (int i = 0; i < 3; i++) {
                var hen = t.add(EntityType.CHICKEN.create(t.level));
                hen.moveTo(t.pad.getX() + 1.5 + i, t.pad.getY() + 1, t.pad.getZ() + 3.5);
                t.level.addFreshEntity(hen);
                hens.add(hen);
            }
            Mob zombie = t.zombie();
            int before = dev.primordia.neoforge.voyage.Specimens.aboard(t.ship()).size();
            t.use();
            int lifted = dev.primordia.neoforge.voyage.Specimens.aboard(t.ship()).size() - before;
            helper.assertTrue(lifted == 2 && hens.stream().filter(Entity::isAlive).count() == 1, "A pair of the species, not the third: " + lifted + " in a bay of " + t.ship().stats().room());
            helper.assertTrue(ShipPowers.calm(zombie), "The monster is calmed beside it");
        }, P, M, P, A);
    }

    @GameTest(template = "floor", batch = "voyage_deeds_2")
    public static void aKnightCallsAnEscort(GameTestHelper helper) {
        with(helper, t -> {
            helper.assertTrue(Deeds.philosophy(t.p).orElseThrow() == Philosophy.KNIGHT, "Two aggressive, one of each other");
            t.use();
            var escorts = t.level.getEntitiesOfClass(dev.primordia.neoforge.voyage.EmpireShips.AllyShip.class, t.ship().getBoundingBox().inflate(24));
            helper.assertTrue(escorts.size() == 1, "One ship joins: " + escorts.size());
            escorts.forEach(t::add);
            helper.assertTrue(!escorts.get(0).shouldBeSaved(), "Never saved, so a restart can't leave it for good");
            ShipPowers.forTestsRested(t.p);
            t.keeps("One escort at a time");
        }, A, P, A, M);
    }

    @GameTest(template = "floor", batch = "voyage_deeds_2")
    public static void aDiplomatHoldsShipsStill(GameTestHelper helper) {
        with(helper, t -> {
            helper.assertTrue(Deeds.philosophy(t.p).orElseThrow() == Philosophy.DIPLOMAT, "Two peaceful, two middle");
            t.keeps("Nothing to hold");
            CreatureEntity raider = t.creature(-1);
            ShipPowers.forTestsEnlist(raider, "first");
            raider.setTarget(t.p);
            var corsair = t.add(Voids.forTestsCorsair(t.level, t.pad.above(12)));
            t.use();
            helper.assertTrue(ShipPowers.calm(raider) && ShipPowers.calm(corsair) && raider.getTarget() == null, "Held, Corsair and all");
            helper.assertTrue(raider.hasEffect(net.minecraft.world.effect.MobEffects.MOVEMENT_SLOWDOWN), "And still");
        }, P, M, P, M);
    }

    @GameTest(template = "floor", batch = "voyage_deeds_2")
    public static void aWardenHasAReturnTicket(GameTestHelper helper) {
        with(helper, t -> {
            helper.assertTrue(Deeds.philosophy(t.p).orElseThrow() == Philosophy.WARDEN, "Mostly peaceful");
            t.keeps("Home already");
            t.ship().teleportTo(t.x, 120, t.z);
            t.use();
            helper.assertTrue(atPad(t), "Over the pad: " + t.ship().position());
        }, P, P, P, M);
    }

    @GameTest(template = "floor", batch = "voyage_deeds_3")
    public static void aMerchantFillsAPact(GameTestHelper helper) {
        with(helper, t -> {
            var server = t.p.server;
            var realm = dev.primordia.neoforge.voyage.EmpireRealms.realms(server).values().stream().filter(r -> !r.empire().core()).findFirst().orElseThrow();
            t.keeps("No empire's star");
            dev.primordia.neoforge.voyage.Galaxies.forTestsOrbit(t.p, realm.home());
            t.keeps("No pact with the empire here");
            Empires.forTestsPactBar(server, t.town.id(), realm.id(), 0);
            t.use();
            helper.assertTrue(Empires.forTestsPactBar(server, t.town.id(), realm.id()) == 100, "The pact is ready");
            helper.assertTrue(Money.balance(t.p) == 0, "And no money changes hands");
            ShipPowers.forTestsRested(t.p);
            t.keeps("A pact that is ready can't be filled");
        }, M, M, M, M);
    }

    /** An ally's lesson stays through a save, and a philosophy settled by the old table is read by Spore's. */
    @GameTest(template = "floor", batch = "voyage_deeds_3")
    public static void aPhilosophyIsReadFromItsPaths(GameTestHelper helper) {
        with(helper, t -> {
            helper.assertTrue(Deeds.forTestsReload(t.p, "bard") == Philosophy.DIPLOMAT, "Two peaceful, two middle: a Bard before, a Diplomat now");
            helper.assertTrue(Deeds.forTestsTold(t.p, "bard").equals(List.of("bard", "")), "They are told what they were, once");
            helper.assertTrue(Deeds.forTestsTold(t.p, "diplomat").equals(List.of("", "")), "Nobody is told of no change");
            Deeds.forTestsTeach(t.p, Philosophy.ZEALOT);
            helper.assertTrue(Deeds.philosophy(t.p).orElseThrow() == Philosophy.ZEALOT && Deeds.page(t.p).paths().equals(List.of(P, M, P, M)), "Taught, with the same past");
            helper.assertTrue(Deeds.forTestsReload(t.p, null) == Philosophy.ZEALOT, "And it stays");
        }, P, M, P, M);
    }

    /** Somebody who was in Space before Civilization left a mark gets it from the paths settled then, once and without a day. */
    @GameTest(template = "floor", batch = "voyage_deeds_3")
    public static void anOldPilotGetsTheMissingMark(GameTestHelper helper) {
        with(helper, t -> {
            var d = dev.primordia.neoforge.data.Evolution.get(t.p); // as a pilot from before the stage left a mark: without its row
            dev.primordia.neoforge.data.Evolution.set(t.p, d.withStages(new dev.primordia.neoforge.stage.StageProgress(d.stages().completed(), d.stages().creature(),
                    d.stages().lineage().stream().filter(e -> !e.stage().equals(dev.primordia.core.stage.Stage.CIVILIZATION)).toList())));
            for (int i = 0; i < 2; i++) dev.primordia.neoforge.stage.Lineage.missed(t.p, List.of(P, M, P, M));
            var rows = dev.primordia.neoforge.stage.Lineage.rows(t.p).stream().filter(r -> r.stage().equals(dev.primordia.core.stage.Stage.CIVILIZATION)).toList();
            helper.assertTrue(rows.size() == 1 && rows.getFirst().mark() == dev.primordia.core.lineage.LineageRules.Mark.BROKER && rows.getFirst().day() < 0, "One mark, by trade: " + rows);
        }, P, M, P, M);
    }

    @GameTest(template = "floor", batch = "voyage_deeds_3")
    public static void aWandererHasNoPower(GameTestHelper helper) {
        with(helper, t -> {
            helper.assertTrue(Deeds.philosophy(t.p).orElseThrow() == Philosophy.WANDERER, "No marks make a Wanderer");
            t.ship().teleportTo(t.x, 120, t.z);
            t.keeps("No power, as in Spore");
        }, Path.NONE, Path.NONE, Path.NONE, Path.NONE);
    }


    @GameTest(template = "floor", batch = "voyage_deeds_4")
    public static void aScholarChartsTheStarsAround(GameTestHelper helper) {
        with(helper, t -> {
            int near = Star.Role.NEAR.ring;
            helper.assertTrue(!charted(t.p).contains(near), "The neighbour isn't charted yet");
            t.use();
            helper.assertTrue(charted(t.p).contains(near), "Now it is");
            helper.assertTrue(count(t.p, DeedEvent.STAR_CHARTED) == 0, "Only going there counts toward the badge");
            ShipPowers.forTestsRested(t.p);
            t.keeps("Nothing more in reach");
        }, M, A, M, A);
    }

    /** Spore's Gravitation Wave: an empire's post near comes down, and only what the empire built; it stands again the next day. */
    @GameTest(template = "floor", batch = "voyage_deeds_4", timeoutTicks = 200)
    public static void aScholarLevelsAnEmpirePost(GameTestHelper helper) {
        with(helper, t -> {
            var server = t.p.server;
            String planet = dev.primordia.neoforge.voyage.Empires.owners(server).keySet().iterator().next();
            BlockPos at = t.level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, BlockPos.containing(t.ship().getX() + 8, 0, t.ship().getZ()));
            dev.primordia.neoforge.voyage.Empires.forTestsPost(t.level, planet, at);
            try {
                dev.primordia.neoforge.voyage.Empires.wakePost(t.level, planet, at);
                helper.assertTrue(t.level.getBlockState(at).is(dev.primordia.neoforge.voyage.Empires.TRADE_POST.get()), "The post stands");
                BlockPos mine = at.offset(2, 1, 0);
                t.level.setBlockAndUpdate(mine, net.minecraft.world.level.block.Blocks.COBBLESTONE.defaultBlockState());
                t.use();
                helper.assertTrue(t.level.getBlockState(at).isAir() && t.level.getBlockState(at.offset(3, 1, 3)).isAir() && t.level.getBlockState(at.above(3)).isAir(), "The pavilion is levelled");
                helper.assertTrue(t.level.getBlockState(mine).is(net.minecraft.world.level.block.Blocks.COBBLESTONE), "A block a player placed stays");
                helper.assertTrue(t.level.getBlockState(at.below()).is(net.minecraft.world.level.block.Blocks.SMOOTH_STONE), "And the floor, which was the ground");
                helper.assertTrue(t.level.getEntitiesOfClass(CreatureEntity.class, new net.minecraft.world.phys.AABB(at).inflate(8), c -> c.getPersistentData().contains("PrimordiaEnvoy")).isEmpty(), "Its envoy goes");
                dev.primordia.neoforge.voyage.Empires.wakePost(t.level, planet, at);
                helper.assertTrue(t.level.getBlockState(at).isAir(), "Not back until tomorrow");
            } finally {
                dev.primordia.neoforge.voyage.Empires.forTestsUnlevel(server);
                dev.primordia.neoforge.voyage.Empires.forTestsRemovePost(t.level, planet, at);
                t.level.setBlockAndUpdate(at.offset(2, 1, 0), net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
            }
        }, M, A, M, A);
    }

    /** Spore's Fanatical Frenzy: the empire star the ship is at turns to the town; never an empire's home. */
    @GameTest(template = "floor", batch = "voyage_deeds_6")
    public static void aZealotTurnsAnEmpireStar(GameTestHelper helper) {
        with(helper, t -> {
            var server = t.p.server;
            var realm = dev.primordia.neoforge.voyage.EmpireRealms.realms(server).values().stream().filter(r -> !r.empire().core()).findFirst().orElseThrow();
            int star = dev.primordia.neoforge.voyage.EmpireRealms.forTestsBorderStar(server, realm.id());
            var land = dev.primordia.neoforge.voyage.EmpireRealms.forTestsLand(server);
            String had = land.get(star);
            try {
                dev.primordia.neoforge.voyage.Galaxies.forTestsOrbit(t.p, realm.home());
                t.keeps("An empire's home star won't turn");
                dev.primordia.neoforge.voyage.Galaxies.forTestsOrbit(t.p, star);
                t.use();
                helper.assertTrue(land.get(star).equals(dev.primordia.core.galaxy.EmpireLand.TOWN + t.town.id()), "The star turns to the town, not the player: " + land.get(star));
                land.put(star, had);
                ShipPowers.forTestsRested(t.p);
                t.keeps("Five days of play before the town's faith turns another");
            } finally {
                land.put(star, had);
                ShipPowers.forTestsForgetFrenzy(t.p.server, t.town.id());
            }
        }, A, P, A, P);
    }

    @GameTest(template = "floor", batch = "voyage_deeds_5")
    public static void aConquerorCallsRaiders(GameTestHelper helper) {
        with(helper, t -> {
            Mob zombie = t.zombie();
            double y = t.ship().getY();
            t.ship().setPos(t.ship().getX(), y + 150, t.ship().getZ());
            t.keeps("Too high to call anyone");
            t.ship().setPos(t.ship().getX(), y, t.ship().getZ());
            t.use();
            var raiders = ShipPowers.forTestsRaiders(t.p);
            helper.assertTrue(raiders.size() == Philosophy.RAIDERS, "Three come: " + raiders.size());
            ShipPowers.forTestsStep(t.p.server);
            helper.assertTrue(raiders.stream().allMatch(r -> r.getTarget() == zombie), "They fight the monster");
            raiders.get(0).setTarget(t.p);
            helper.assertTrue(raiders.get(0).getTarget() != t.p, "Never the pilot");
            ShipPowers.forTestsEnd(t.p);
            helper.assertTrue(raiders.stream().noneMatch(Entity::isAlive), "And leave when the minute is up");
        }, A, A, A, A);
    }

    @GameTest(template = "floor", batch = "voyage_deeds_6")
    public static void aZealotTurnsAWarParty(GameTestHelper helper) {
        with(helper, t -> {
            t.keeps("No party, no use");
            CreatureEntity one = t.creature(-1), two = t.creature(-3), far = t.creature(-12);
            ShipPowers.forTestsEnlist(one, "first");
            ShipPowers.forTestsEnlist(two, "first");
            ShipPowers.forTestsEnlist(far, "second");
            one.setTarget(t.p);
            far.setTarget(t.p);
            t.use();
            ShipPowers.forTestsStep(t.p.server);
            helper.assertTrue(one.getTarget() == far && two.getTarget() == far, "The nearest party fights the other one");
            helper.assertTrue(far.getTarget() == t.p, "Which hasn't changed sides");
            ShipPowers.forTestsEnd(t.p);
            one.setTarget(t.p);
            helper.assertTrue(one.getTarget() == t.p, "Then they remember whose side they were on");
        }, A, P, A, P);
    }

    // ---- stage powers (Spore parity D1) --------------------------------------------------------------------------

    /** Spore's Prime Specimen (Creature, predator): hull x1.5, and being crippled and mended at a dock go by the raised hull. */
    @GameTest(template = "floor", batch = "voyage_deeds_2")
    public static void primeSpecimenRaisesTheHull(GameTestHelper helper) {
        with(helper, t -> {
            helper.assertTrue(Deeds.holds(t.p, dev.primordia.core.voyage.StagePower.PRIME_SPECIMEN), "Aggressive as a Creature: Prime Specimen");
            ShipEntity ship = t.ship();
            float base = ship.stats().hull();
            ShipTools.forTestsSecond(ship);
            helper.assertTrue(Math.abs(ship.getMaxHealth() - base * 1.5f) < 0.01f, "Half as strong again: " + base + " to " + ship.getMaxHealth());
            ship.setHealth(ship.getMaxHealth());
            helper.assertTrue(ship.getHealth() > base, "And it can be filled to the raised hull");
            ship.kill(); // crippled, never destroyed
            helper.assertTrue(ship.crippled() && dev.primordia.core.voyage.ShipRules.stillCrippled(ship.getHealth() / ship.getMaxHealth()), "Crippled, by the raised hull");
            ship.setHealth((float) (base * dev.primordia.core.voyage.ShipRules.FIT) + 0.1f);
            helper.assertTrue(dev.primordia.core.voyage.ShipRules.stillCrippled(ship.getHealth() / ship.getMaxHealth()), "What would be fit without it is still crippled with it: a dock mends the whole raised hull");
        }, P, A, P, P);
    }

    /** First Strike (Tide Pool, aggressive) and Claws (Creature, aggressive): harder blows, never on a player. */
    @GameTest(template = "floor", batch = "voyage_deeds_2")
    public static void firstStrikeAndClawsHitHarder(GameTestHelper helper) {
        with(helper, t -> {
            t.p.stopRiding();
            Mob zombie = t.zombie();
            zombie.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH).setBaseValue(100);
            zombie.setHealth(100);
            zombie.hurt(t.level.damageSources().playerAttack(t.p), 4);
            float first = 100 - zombie.getHealth();
            zombie.invulnerableTime = 0;
            float had = zombie.getHealth();
            zombie.hurt(t.level.damageSources().playerAttack(t.p), 4);
            float second = had - zombie.getHealth();
            // A zombie's armour takes a little off each; the shares still show.
            helper.assertTrue(second > 4 + dev.primordia.core.voyage.StagePower.CLAWS_DAMAGE / 2, "Claws on foot: " + second);
            helper.assertTrue(first > second * 1.3, "The first blow does more: " + first + " then " + second);
        }, A, A, M, M);
    }

    /** Charge (Tide Pool, middle) and Mend (Tide Pool, peaceful) are one stage's two roads: each pilot has their own. */
    @GameTest(template = "floor", batch = "voyage_deeds_2", skyAccess = true)
    public static void mendPatchesAStillShip(GameTestHelper helper) {
        with(helper, t -> {
            helper.assertTrue(Deeds.holds(t.p, dev.primordia.core.voyage.StagePower.SOCIAL_SUAVE) && !Deeds.holds(t.p, dev.primordia.core.voyage.StagePower.GENTLE_GENERALIST), "Peaceful in the Tide Pool: Social Suave, with Mend");
            ShipEntity ship = t.ship();
            ship.setHealth(ship.getMaxHealth() / 2);
            ship.setDeltaMovement(net.minecraft.world.phys.Vec3.ZERO);
            float before = ship.getHealth();
            ShipTools.forTestsSecond(ship);
            helper.assertTrue(ship.getHealth() > before, "It mends while still: " + before + " to " + ship.getHealth());
            ship.forTestsHit();
            before = ship.getHealth();
            ShipTools.forTestsSecond(ship);
            helper.assertTrue(ship.getHealth() == before, "Not just after a hit");
            ship.kill(); // crippled, never destroyed
            helper.assertTrue(ship.crippled(), "Crippled");
            ship.forTestsUnhit();
            before = ship.getHealth();
            ShipTools.forTestsSecond(ship);
            helper.assertTrue(ship.getHealth() == before && ship.crippled(), "Never a crippled ship: only a dock mends that");
        }, P, M, M, M);
    }

    /** Home from far off in the same world, and from another planet, with the pilot still at the helm. */
    @GameTest(template = "floor", batch = "voyage_deeds_7", timeoutTicks = 200)
    public static void aWardenGoesHomeFromAnywhere(GameTestHelper helper) {
        Pilot t = new Pilot(helper, P, P, P, P);
        Runnable[] steps = {
                () -> {
                    helper.assertTrue(Deeds.philosophy(t.p).orElseThrow() == Philosophy.WARDEN, "All peaceful");
                    t.keeps("Home already");
                    t.ship().teleportTo(t.x, 120, t.z);
                    t.use();
                    helper.assertTrue(atPad(t), "Over the pad: " + t.ship().position());
                },
                () -> {
                    helper.assertTrue(t.p.getVehicle() == t.ship(), "Still at the helm");
                    // The test server has no planets of its own, so another world stands in: from there it is the free jump home,
                    // at a height an ordinary jump refuses.
                    ServerLevel nether = t.p.server.getLevel(net.minecraft.world.level.Level.NETHER);
                    BlockPos at = new BlockPos(t.pad.getX() / 8, 100, t.pad.getZ() / 8);
                    nether.setChunkForced(at.getX() >> 4, at.getZ() >> 4, true);
                    try {
                        t.p.stopRiding();
                        t.p.teleportTo(nether, at.getX() + 0.5, at.getY(), at.getZ() + 0.5, 0, 0);
                        t.ship().discard();
                        ShipEntity there = Voyage.forTestsBodyOrRemake(t.p, nether, at);
                        t.p.startRiding(there, true);
                        helper.assertTrue(there.level() == nether && there.getControllingPassenger() == t.p, "At the helm on another world");
                        ShipPowers.forTestsRested(t.p);
                        t.use();
                        helper.assertTrue(t.p.level() == t.level, "Home again");
                    } finally {
                        nether.setChunkForced(at.getX() >> 4, at.getZ() >> 4, false);
                    }
                },
                () -> {
                    Jumps.forTestsRemountNow(t.p.server);
                    helper.assertTrue(atPad(t) && t.p.getVehicle() == t.ship(), "Over the pad, at the helm");
                }
        };
        step(helper, t, steps, 0);
    }

    private static boolean atPad(Pilot t) {
        return t.ship().position().subtract(t.pad.getX(), 0, t.pad.getZ()).horizontalDistance() < 3;
    }

    /** Runs each step ten ticks after the last, and tidies up at the end or at the first that fails. */
    private static void step(GameTestHelper helper, Pilot t, Runnable[] steps, int i) {
        boolean more = false;
        try {
            steps[i].run();
            more = i + 1 < steps.length;
        } finally {
            if (!more) t.close();
        }
        if (more) helper.runAfterDelay(10, () -> step(helper, t, steps, i + 1));
        else helper.succeed();
    }

    private static List<Integer> charted(ServerPlayer p) {
        List<Integer> out = new ArrayList<>();
        Galaxies.forTestsStars(p).forEach((address, s) -> { if (s.charted()) out.add(address); });
        return out;
    }

    private static int count(ServerPlayer p, String badge) {
        return Deeds.page(p).counts().get(Badges.ALL.indexOf(Badges.get(badge).orElseThrow()));
    }

    // ---- badges and ranks --------------------------------------------------------------------------------------

    /** The badges before Voyage: what was done before them counts at once, a tier pays once, no rank comes of it, and feats are for the clean only. */
    @GameTest(template = "floor", batch = "voyage_deeds_8")
    public static void earlierStagesHaveBadges(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.survival(helper);
        try {
            Deeds.forTestsCatchUp(p);
            int dna = Evolution.get(p).dna(), points = Deeds.page(p).points();
            for (int i = 0; i < 4; i++) dev.primordia.neoforge.data.Journals.tally(p, JournalExtras.POOL_HUNTS);
            Deeds.forTestsCatchUp(p);
            helper.assertTrue(early(p, StageBadges.POOL_HUNTS) == 4 && Evolution.get(p).dna() == dna, "Four hunts, and nothing paid yet");
            dev.primordia.neoforge.data.Journals.tally(p, JournalExtras.POOL_HUNTS);
            for (int i = 0; i < 5; i++) dev.primordia.neoforge.data.Journals.tally(p, JournalExtras.FOSSILS);
            Deeds.forTestsCatchUp(p);
            helper.assertTrue(Evolution.get(p).dna() == dna, "Nobody is paid before they hatch");
            dev.primordia.neoforge.entity.NestBlock.hatch(p);
            dna = Evolution.get(p).dna();
            Deeds.forTestsCatchUp(p);
            int paid = dna + 2 * StageBadges.dna(1) + StageBadges.dna(2);
            helper.assertTrue(early(p, StageBadges.POOL_HUNTS) == 5 && Evolution.get(p).dna() == paid, "One tier of the first and two of the second pay: " + Evolution.get(p).dna() + " of " + paid);
            Deeds.forTestsCatchUp(p);
            helper.assertTrue(Evolution.get(p).dna() == paid && Deeds.page(p).points() == points && Deeds.rank(p) == 1, "Once, and with no rank");
            for (StageBadges.Feat f : StageBadges.Feat.values()) helper.assertTrue(!has(p, f), f + " isn't held yet");
            NeoForge.EVENT_BUS.post(new dev.primordia.api.event.PlayerProgressEvent.StageCompleted(p, Stage.CREATURE, Stage.TRIBE));
            helper.assertTrue(has(p, StageBadges.Feat.NEVER_FELL) && has(p, StageBadges.Feat.NO_KILLS) && !has(p, StageBadges.Feat.APEX_FRIEND), "A clean Creature stage has its two feats");
        } finally {
            Deeds.forTestsForget(p.server, p.getUUID(), p.getUUID());
        }
        helper.succeed();
    }

    private static int early(ServerPlayer p, String badge) {
        for (int i = 0; i < StageBadges.ALL.size(); i++) if (StageBadges.ALL.get(i).badge().id().equals(badge)) return Deeds.page(p).early().get(i);
        throw new IllegalArgumentException(badge);
    }

    private static boolean has(ServerPlayer p, StageBadges.Feat f) {
        return dev.primordia.neoforge.stage.Transitions.has(p, f.path());
    }

    /** A tier pays its DNA once, however often the deed is done again, and the points behind it raise the rank. */
    @GameTest(template = "floor", batch = "voyage_deeds_8")
    public static void aBadgeTierPaysOnce(GameTestHelper helper) {
        with(helper, t -> {
            ServerPlayer p = t.p;
            int dna = Evolution.get(p).dna(), first = Badges.get(DeedEvent.STAR_CHARTED).orElseThrow().tiers().get(0);
            helper.assertTrue(Deeds.rank(p) == 1 && Deeds.fleet(p) == 1, "Everyone starts at rank 1");
            for (int i = 1; i < first; i++) NeoForge.EVENT_BUS.post(new DeedEvent(p, DeedEvent.STAR_CHARTED, "s" + i));
            NeoForge.EVENT_BUS.post(new DeedEvent(p, DeedEvent.STAR_CHARTED, "s1"));
            helper.assertTrue(count(p, DeedEvent.STAR_CHARTED) == first - 1 && Evolution.get(p).dna() == dna, "The same star counts once, and nothing is paid yet");
            NeoForge.EVENT_BUS.post(new DeedEvent(p, DeedEvent.STAR_CHARTED, "last"));
            helper.assertTrue(Evolution.get(p).dna() == dna + Badges.dna(1), "Tier 1 pays");
            NeoForge.EVENT_BUS.post(new DeedEvent(p, DeedEvent.STAR_CHARTED, "one more"));
            Deeds.forTestsCatchUp(p);
            helper.assertTrue(Evolution.get(p).dna() == dna + Badges.dna(1), "And only once");

            // A deed that adds up, over two tiers in one go.
            var spice = Badges.get(DeedEvent.SPICE_SOLD).orElseThrow();
            NeoForge.EVENT_BUS.post(new DeedEvent(p, DeedEvent.SPICE_SOLD, "", spice.tiers().get(1)));
            helper.assertTrue(Evolution.get(p).dna() == dna + 2 * Badges.dna(1) + Badges.dna(2), "Both tiers pay");
            helper.assertTrue(Deeds.page(p).points() == 4 && Deeds.rank(p) == Ranks.rank(4) && Deeds.rank(p) == 2, "Four points: rank 2");

            // A Corsair brought down counts for its killer.
            var corsair = t.add(Voids.forTestsCorsair(t.level, t.pad.above(12)));
            corsair.hurt(t.level.damageSources().playerAttack(p), 10000);
            helper.assertTrue(count(p, DeedEvent.CORSAIR_BEATEN) == 1, "The Corsair counts");

            var saved = Deeds.forTestsSave(p.server);
            helper.assertTrue(Deeds.forTestsReload(p.server).equals(saved), "It survives a restart");
        }, P, P, M, M);
    }

    /** What the world already kept counts too, and an empire whose ways match starts out friendlier, once. */
    @GameTest(template = "floor", batch = "voyage_deeds_9")
    public static void keptDeedsCountAndEmpiresLean(GameTestHelper helper) {
        with(helper, t -> {
            var server = t.p.server;
            String hush = "primordia:hush";
            var starts = new java.util.HashMap<String, Integer>();
            for (String id : Empires.all().keySet()) starts.put(id, Empires.relation(server, t.town.id(), id).meter());
            Voyage.Data.get(server).putOutpost(dev.primordia.core.voyage.Outpost.found(t.town.id(), hush, hush, 0, 64, 0, 0));
            try {
                Deeds.forTestsCatchUp(t.p);
                helper.assertTrue(count(t.p, DeedEvent.COLONY_FOUNDED) == 1, "An outpost from before counts");
            } finally {
                Voyage.Data.get(server).forTestsRemoveOutpost(t.town.id(), hush);
            }
            int moved = 0;
            for (var e : Empires.all().entrySet()) {
                int start = starts.get(e.getKey());
                int by = dev.primordia.core.voyage.talk.TalkRules.fit(Philosophy.MERCHANT, e.getValue().trait(), e.getValue().temperament());
                Deeds.forTestsCatchUp(t.p);
                Deeds.forTestsCatchUp(t.p);
                int now = Empires.relation(server, t.town.id(), e.getKey()).meter();
                helper.assertTrue(now == Math.max(-100, Math.min(100, start + by)), e.getKey() + " went from " + start + " to " + now + " (fit " + by + ")");
                if (now != start) moved++;
            }
            helper.assertTrue(moved > 0, "Some empire takes to a Merchant");
        }, M, M, M, M);
    }

    /** A Nest on a planet: natives first, a little spice until the town has a colony there, and its Guard stands by the colony. */
    @GameTest(template = "floor", batch = "voyage_deeds_10")
    public static void aNestOnAPlanet(GameTestHelper helper) {
        with(helper, t -> {
            var server = t.p.server;
            // A made planet with life and a spice that grows on Barren ground.
            var recipe = RuntimePlanetGameTests.look("Fungal hollows", "nest", 5, new dev.primordia.core.galaxy.PlanetRecipe.Life(dev.primordia.core.galaxy.PlanetFamily.MYCEL.id, 3, false, 0, 0));
            for (int i = 1; dev.primordia.neoforge.voyage.Climates.spice(server, recipe.id().dimension()).orElseThrow() == dev.primordia.core.voyage.Spice.DUSTROOT; i++)
                recipe = RuntimePlanetGameTests.look("Fungal hollows", "nest" + i, 5, recipe.life());
            var made = recipe.id();
            var level = dev.primordia.neoforge.worldgen.RuntimePlanets.make(server, recipe);
            String id = made.dimension();
            var planet = dev.primordia.neoforge.voyage.Planets.at(level).orElseThrow();
            var at = net.minecraft.core.GlobalPos.of(level.dimension(), new BlockPos(10, 64, 0));
            var town = new java.util.ArrayList<dev.primordia.neoforge.nest.Resident>();
            for (String role : List.of(dev.primordia.core.sim.Roles.BUILDER, dev.primordia.core.sim.Roles.BUILDER, dev.primordia.core.sim.Roles.BUILDER, dev.primordia.core.sim.Roles.GUARD))
                town.add(new dev.primordia.neoforge.nest.Resident(java.util.UUID.randomUUID(), role, java.util.Optional.of(NestWorkGameTests.worker(t.p.getUUID())), role, true, role));
            var own = new dev.primordia.neoforge.nest.Resident(java.util.UUID.randomUUID(), "Native",
                    java.util.Optional.of(dev.primordia.neoforge.voyage.PlanetLife.species(level, planet).get(0)), "", false, "");
            dev.primordia.neoforge.nest.NestLedger.enter(server, at, new dev.primordia.neoforge.nest.NestLedger.Entry(t.p.getUUID(), 100, 3, "nest", town, 4, ""));
            var yard = dev.primordia.neoforge.nest.NestLedger.yard(server, at);
            var spice = Empires.item(dev.primordia.neoforge.voyage.Climates.spice(server, id).orElseThrow());
            Runnable dawn = () -> {
                yard.set(dev.primordia.core.nest.NestDawn.Land.UNSEEN, dev.primordia.core.nest.NestWork.mealDay(level.getDayTime()) - 1);
                dev.primordia.neoforge.nest.NestDawnPay.pass(server);
            };
            try {
                dev.primordia.neoforge.voyage.Climates.forTestsForget(server, id);
                helper.assertTrue(dev.primordia.neoforge.voyage.PlanetNests.barred(level, town.get(0)), "Imported, it can't work on a Barren planet");
                helper.assertFalse(dev.primordia.neoforge.voyage.PlanetNests.barred(level, own), "One of the planet's own can");
                helper.assertFalse(dev.primordia.neoforge.voyage.PlanetNests.barred(t.level, town.get(0)), "And at home anyone can");
                dev.primordia.neoforge.voyage.Climates.forTestsLevel(server, id, 1);
                helper.assertFalse(dev.primordia.neoforge.voyage.PlanetNests.barred(level, town.get(0)), "Sheltered, anyone can");

                dawn.run();
                int found = yard.store().countItem(spice);
                int kin = dev.primordia.core.voyage.SpiceRules.gathers(dev.primordia.neoforge.voyage.Climates.spice(server, id), dev.primordia.core.voyage.TerraRules.Stage.SHELTERED);
                helper.assertTrue(found == kin && kin == 3, "Its Builders find as much as a colony's kin by hand: " + found);
                var o = dev.primordia.core.voyage.Outpost.found(t.town.id(), id, planet.dimension(), 0, 64, 0, 0);
                Voyage.Data.get(server).putOutpost(o);
                dawn.run();
                helper.assertTrue(yard.store().countItem(spice) == found, "With a colony there, the colony gathers it");

                Empires.forTestsStored(server, o, 64);
                dev.primordia.neoforge.voyage.Climates.forTestsStrike(server, o, dev.primordia.core.voyage.Threats.Kind.RAID);
                dev.primordia.neoforge.voyage.ColonyThreats.forTestsLate(server, o); // nobody came
                helper.assertTrue(Empires.stored(server, t.town.id(), o.key()) == 63, "A fed Guard there halves the 2 a raid takes: " + Empires.stored(server, t.town.id(), o.key()));
            } finally {
                dev.primordia.neoforge.nest.NestLedger.forget(level, at.pos());
                Voyage.Data.get(server).forTestsRemoveOutpost(t.town.id(), id);
                dev.primordia.neoforge.voyage.Climates.forTestsForget(server, id);
                dev.primordia.neoforge.worldgen.RuntimePlanets.drop(server, made);
            }
        }, M, M, M, M);
    }
}
