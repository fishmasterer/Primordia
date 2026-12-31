package dev.primordia.neoforge.test;

import dev.primordia.api.event.DeedEvent;
import dev.primordia.api.event.SpecimenEvent;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.TownDiplomacy;
import dev.primordia.core.civ.TownStyle;
import dev.primordia.core.claim.Claimant;
import dev.primordia.core.faction.Side;
import dev.primordia.core.tribe.Tribe;
import dev.primordia.core.voyage.BeltRules;
import dev.primordia.core.voyage.Hull;
import dev.primordia.core.voyage.ShipPart;
import dev.primordia.core.voyage.ship.ShipLayout;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.Diplomacy;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.civ.Towns;
import dev.primordia.neoforge.civ.war.TownWars;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.faction.Relations;
import dev.primordia.neoforge.nest.CreatureStorage;
import dev.primordia.neoforge.stage.Stages;
import dev.primordia.neoforge.voyage.ShipEntity;
import dev.primordia.neoforge.voyage.ShipTools;
import dev.primordia.neoforge.voyage.Specimens;
import dev.primordia.neoforge.voyage.UberTurrets;
import dev.primordia.neoforge.voyage.Outposts;
import dev.primordia.neoforge.voyage.Voyage;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

/** The ship's tool belt: energy, each tool, the crew's seats, the Lift beam, and what weapons may not hurt. */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class ShipToolsGameTests {
    private ShipToolsGameTests() {}

    /** A pilot of a town with a Launch Pad, at the helm of a ship over the arena, and everything to undo after. */
    static final class Rig {
        final GameTestHelper helper;
        final ServerLevel level;
        final ServerPlayer p;
        final Tribe tribe;
        final Town town;
        ShipEntity ship;
        final List<Entity> made = new ArrayList<>();

        Rig(GameTestHelper helper, ShipLayout design) {
            this.helper = helper;
            level = helper.getLevel();
            openAir();
            p = TestPlayers.mock(helper);
            tribe = TownGameTests.chief(helper, p);
            Stages.completeCurrent(p);
            town = Towns.found(p, TownGameTests.hall(helper, p), "Oakmere").orElseThrow();
            Stages.completeCurrent(p);
            Voyage.forTestsSetPad(level, town.id(), helper.absolutePos(new BlockPos(6, 1, 0)));
            ship = ShipTools.forTestsShip(p, level, helper.absolutePos(new BlockPos(3, 5, 3)), design);
            ship.setNoGravity(true);
            helper.assertTrue(p.startRiding(ship, true) && ship.getControllingPassenger() == p, "The owner takes the helm");
            ship.positionRider(p);
        }

        /** Takes away what an earlier test left hanging where the ship and its targets are, beyond the test's own floor: it would stop a shot. */
        private void openAir() {
            for (BlockPos b : BlockPos.betweenClosed(helper.absolutePos(new BlockPos(-4, 3, -4)), helper.absolutePos(new BlockPos(10, 16, 24)))) {
                if (level.getBlockState(b).isAir()) continue;
                level.removeBlockEntity(b); // first, so that nothing spills out of it
                level.setBlock(b, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 2 | 16);
            }
        }

        <T extends Mob> T spawn(EntityType<T> type, int x, int y, int z) {
            T e = helper.spawn(type, new BlockPos(x, y, z));
            e.setNoAi(true);
            made.add(e);
            return e;
        }

        void look(ServerPlayer who, Entity at) {
            ship.positionRider(who);
            who.lookAt(EntityAnchorArgument.Anchor.EYES, at.getBoundingBox().getCenter());
        }

        void press(ServerPlayer who, ShipPart part, boolean attack) {
            ShipTools.forTestsReady(ship);
            ShipTools.press(who, ship.design().belt().indexOf(part), attack);
        }

        /** Presses and lets go at once: one pulse of a held tool. */
        void tap(ServerPlayer who, ShipPart part, boolean attack) {
            press(who, part, attack);
            ShipTools.release(who);
        }

        int energy() {
            return ShipTools.energy(ship);
        }

        void energy(int hundredths) {
            var d = Voyage.Data.get(p.server);
            d.putShip(d.ship(p.getUUID()).orElseThrow().withHundredths(hundredths));
        }

        /** Takes the pilot and a ship like this one to a spot in another world. */
        void flyTo(ServerLevel to, BlockPos at) {
            ShipLayout design = ship.design();
            p.stopRiding();
            ship.discard();
            to.getChunk(at);
            p.teleportTo(to, at.getX() + 0.5, at.getY(), at.getZ() + 0.5, 0, 0);
            ship = ShipTools.forTestsShip(p, to, at, design);
            ship.setNoGravity(true);
            helper.assertTrue(p.startRiding(ship, true) && ship.getControllingPassenger() == p, "At the helm there");
        }

        void cleanUp() {
            p.stopRiding();
            if (p.level() != level) p.teleportTo(level, helper.absolutePos(BlockPos.ZERO).getX(), helper.absolutePos(BlockPos.ZERO).getY() + 2, helper.absolutePos(BlockPos.ZERO).getZ(), 0, 0);
            ship.discard();
            made.forEach(Entity::discard);
            Voyage.forTestsForget(p.server, town.id(), List.of(p.getUUID()));
            TownGameTests.cleanUp(helper, tribe);
        }
    }

    static ShipLayout dart(ShipPart... belt) {
        ShipLayout d = ShipLayout.starter(Hull.DART);
        for (ShipPart p : belt) d = d.with(p);
        return d;
    }

    @GameTest(template = "floor", batch = "ship_tools_energy", timeoutTicks = 100, skyAccess = true)
    public static void toolsDrainTheTankAndThePadFillsIt(GameTestHelper helper) {
        Rig r = new Rig(helper, dart(ShipPart.PULSE_CANNON, ShipPart.WARD_SHIELD));
        try {
            int full = r.energy();
            helper.assertTrue(full == r.ship.stats().tank() * BeltRules.UNIT, "A new ship is full: " + full);
            r.tap(r.p, ShipPart.PULSE_CANNON, true);
            int one = BeltRules.tool(ShipPart.PULSE_CANNON).energy();
            helper.assertTrue(r.energy() == full - one, "A pulse costs " + one + ": " + (full - r.energy()));
            ShipTools.press(r.p, 0, true);
            ShipTools.release(r.p);
            helper.assertTrue(r.energy() == full - one, "It is cooling down: no second pulse");
            r.tap(r.p, ShipPart.PULSE_CANNON, false);
            helper.assertTrue(r.energy() == full - one, "Use doesn't fire a weapon");
            r.energy(1);
            r.tap(r.p, ShipPart.PULSE_CANNON, true);
            helper.assertTrue(r.energy() == 1, "A dry tank fires nothing");

            // Off the pad it stays dry; on it the tank fills at once, for free.
            Voyage.forTestsSetPad(r.level, r.town.id(), helper.absolutePos(new BlockPos(60, 1, 0)));
            ShipTools.forTestsSecond(r.ship);
            helper.assertTrue(r.energy() <= 2, "Nothing but daylight fills it here: " + r.energy());
            Voyage.forTestsSetPad(r.level, r.town.id(), r.ship.blockPosition());
            ShipTools.forTestsSecond(r.ship);
            helper.assertTrue(r.energy() == full, "The pad fills it: " + r.energy());

            // The Ward shield's pool takes a hit, it drains the tank while it is up, and drops when the tank is dry.
            Voyage.forTestsSetPad(r.level, r.town.id(), helper.absolutePos(new BlockPos(60, 1, 0)));
            r.press(r.p, ShipPart.WARD_SHIELD, false);
            helper.assertTrue(r.ship.wardUp(), "Up");
            int up = r.energy();
            ShipTools.forTestsSecond(r.ship);
            helper.assertTrue(r.energy() < up, "It drains");
            float hull = r.ship.getHealth();
            r.ship.hurt(r.level.damageSources().generic(), 10f);
            helper.assertTrue(hull == r.ship.getHealth() && Math.abs(r.ship.shieldPool() - (r.ship.shieldMax() - 10f)) < 0.01f, "Its pool takes a hit: " + r.ship.shieldPool());
            r.press(r.p, ShipPart.WARD_SHIELD, false);
            helper.assertTrue(!r.ship.wardUp(), "Down again");
            r.press(r.p, ShipPart.WARD_SHIELD, false);
            r.energy(0);
            ShipTools.forTestsSecond(r.ship);
            helper.assertTrue(!r.ship.wardUp(), "A dry tank drops it");
        } finally {
            r.cleanUp();
        }
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "ship_tools_weapons", timeoutTicks = 100, skyAccess = true)
    public static void theCannonTheBeamAndTheBombHurtMonstersAndSpareTheGround(GameTestHelper helper) {
        Rig r = new Rig(helper, dart(ShipPart.PULSE_CANNON, ShipPart.BEAM, ShipPart.GROUND_BOMB));
        try {
            Mob husk = r.spawn(EntityType.HUSK, 1, 2, 1);
            for (ShipPart w : List.of(ShipPart.PULSE_CANNON, ShipPart.BEAM)) {
                husk.setHealth(husk.getMaxHealth());
                husk.invulnerableTime = 0;
                r.look(r.p, husk);
                r.tap(r.p, w, true);
                helper.assertTrue(husk.getHealth() < husk.getMaxHealth(), w.title + " hits what the pilot looks at");
            }
            husk.setHealth(husk.getMaxHealth());
            husk.invulnerableTime = 0;
            // The ground under the husk: broken only with the option, and never on claimed land (this is the town's).
            BlockPos ground = helper.absolutePos(new BlockPos(1, 1, 1));
            r.level.setBlockAndUpdate(ground, Blocks.DIRT.defaultBlockState());
            ShipTools.forTestsDetonate(r.p, r.ship, husk.position());
            helper.assertTrue(husk.getHealth() < husk.getMaxHealth(), "The bomb hurts it");
            helper.assertTrue(r.level.getBlockState(ground).is(Blocks.DIRT), "Blocks stay by default");
            ShipTools.forTestsBreakBlocks = true;
            ShipTools.forTestsDetonate(r.p, r.ship, husk.position());
            helper.assertTrue(r.level.getBlockState(ground).is(Blocks.DIRT), "And on claimed land even with the option on");
            dev.primordia.neoforge.claim.Claims.releaseAll(r.p.server, new Claimant(Claimant.SETTLEMENT, r.tribe.id()));
            ShipTools.forTestsDetonate(r.p, r.ship, husk.position());
            helper.assertTrue(!r.level.getBlockState(ground).is(Blocks.DIRT), "On free land the option lets it break them");
        } finally {
            ShipTools.forTestsBreakBlocks = null;
            r.cleanUp();
        }
        helper.succeed();
    }

    /** On the home world a ship's weapons are for monsters and Corsairs, its bombs break nothing, and it brings nobody to a siege. */
    @GameTest(template = "floor", batch = "ship_home_limits", timeoutTicks = 100, skyAccess = true)
    public static void aShipLeavesTheHomeWorldAlone(GameTestHelper helper) {
        Rig r = new Rig(helper, dart(ShipPart.PULSE_CANNON, ShipPart.GROUND_BOMB, ShipPart.LIFT_BEAM));
        try {
            Mob husk = r.spawn(EntityType.HUSK, 1, 2, 1), cow = r.spawn(EntityType.COW, 2, 2, 1);
            dev.primordia.neoforge.claim.Claims.releaseAll(r.p.server, new Claimant(Claimant.SETTLEMENT, r.tribe.id()));
            helper.assertTrue(ShipTools.mayHurt(r.p, r.ship, cow), "Anywhere else a wild animal may be hurt");
            dev.primordia.neoforge.voyage.HomeLimits.forTests = true;
            ShipTools.forTestsBreakBlocks = true;
            BlockPos ground = helper.absolutePos(new BlockPos(1, 1, 1));
            r.level.setBlockAndUpdate(ground, Blocks.DIRT.defaultBlockState());
            ShipTools.forTestsDetonate(r.p, r.ship, husk.position());
            helper.assertTrue(r.level.getBlockState(ground).is(Blocks.DIRT), "A bomb breaks nothing at home, whatever the server allows");
            helper.assertTrue(husk.getHealth() < husk.getMaxHealth() && cow.getHealth() == cow.getMaxHealth(), "It hurts the monster and not the cow");
            r.look(r.p, cow);
            r.tap(r.p, ShipPart.PULSE_CANNON, true);
            helper.assertTrue(cow.getHealth() == cow.getMaxHealth(), "Nor does the cannon");
            helper.assertTrue(!dev.primordia.neoforge.civ.war.Sieges.over(r.level, cow.position()), "No siege here");
            Specimens.forTestsStow(r.ship, r.spawn(EntityType.PIG, 3, 2, 3), "primordia:hush");
            r.press(r.p, ShipPart.LIFT_BEAM, true);
            helper.assertTrue(Specimens.aboard(r.ship).size() == 1, "Another planet's creature stays aboard over wild land at home");
            dev.primordia.neoforge.voyage.HomeLimits.forTests = false;
            r.press(r.p, ShipPart.LIFT_BEAM, true);
            helper.assertTrue(Specimens.aboard(r.ship).isEmpty(), "Elsewhere it goes down");
        } finally {
            dev.primordia.neoforge.voyage.HomeLimits.forTests = null;
            ShipTools.forTestsBreakBlocks = null;
            r.cleanUp();
        }
        helper.succeed();
    }

    /** Two of one gun fire as one: twice the damage for twice the energy. */
    @GameTest(template = "floor", batch = "ship_tools_weapons", timeoutTicks = 100, skyAccess = true)
    public static void aPairOfGunsHitsTwiceAsHard(GameTestHelper helper) {
        ShipLayout one = fitted(dart(), "longthorn_cannon_1"), two = fitted(one, "longthorn_cannon_1");
        float[] lost = new float[2];
        int[] paid = new int[2];
        for (int i = 0; i < 2; i++) {
            Rig r = new Rig(helper, i == 0 ? one : two);
            try {
                Mob ravager = r.spawn(EntityType.RAVAGER, 1, 2, 1);
                int before = ShipTools.energy(r.ship);
                r.look(r.p, ravager);
                r.tap(r.p, ShipPart.PULSE_CANNON, true);
                lost[i] = ravager.getMaxHealth() - ravager.getHealth();
                paid[i] = before - ShipTools.energy(r.ship);
                ravager.discard();
            } finally {
                r.cleanUp();
            }
        }
        helper.assertTrue(lost[0] > 0 && Math.abs(lost[1] - 2 * lost[0]) < 0.01, "Twice the damage: " + lost[0] + ", " + lost[1]);
        helper.assertTrue(paid[0] > 0 && paid[1] == 2 * paid[0], "For twice the energy: " + paid[0] + ", " + paid[1]);
        helper.succeed();
    }

    private static ShipLayout fitted(ShipLayout l, String id) {
        return l.place(dev.primordia.core.voyage.ship.Snap.best(l, id).orElseThrow());
    }

    /** A ship with a turret on its top, where nothing stands over it. */
    static ShipLayout withTurret(ShipLayout d) {
        java.util.List<ShipLayout.Placed> at = new java.util.ArrayList<>(dev.primordia.core.voyage.ship.Snap.points(d, "turret", 0, false));
        at.sort(java.util.Comparator.comparingInt(ShipLayout.Placed::y).reversed());
        for (ShipLayout.Placed q : at) {
            ShipLayout more = d.place(q);
            if (d.at(q.x(), q.y() + 1, q.z()).isEmpty() && dev.primordia.core.voyage.ship.FlightCheck.of(more, java.util.Set.of("rank3"), null, dev.primordia.core.voyage.ship.FlightCheck.Aboard.NOTHING)
                    .stream().noneMatch(i -> i.code() == dev.primordia.core.voyage.ship.FlightCheck.Code.BLOCKED)) return more;
        }
        throw new IllegalStateException("Nowhere for a turret");
    }

    /** A gun that is a module fires with its own damage, range and energy, and the ship's other guns wait out its reload. */
    @GameTest(template = "floor", batch = "ship_tools_gun", timeoutTicks = 200, skyAccess = true)
    public static void aGunModuleFiresWithItsOwnNumbers(GameTestHelper helper) {
        ShipLayout d = dart(ShipPart.BEAM);
        d = d.place(dev.primordia.core.voyage.ship.Snap.best(d, "longthorn_cannon_1").orElseThrow());
        Rig r = new Rig(helper, d);
        Voyage.forTestsSetPad(r.level, r.town.id(), helper.absolutePos(new BlockPos(80, 1, 0))); // away from the pad, which fills the tank
        try {
            var gun = d.tool(ShipPart.PULSE_CANNON);
            Mob husk = r.spawn(EntityType.HUSK, 3, 8, 3 + 44); // past the plain cannon's 40
            husk.setNoGravity(true);
            r.look(r.p, husk);
            int before = r.energy();
            r.tap(r.p, ShipPart.PULSE_CANNON, true);
            float took = husk.getMaxHealth() - husk.getHealth();
            helper.assertTrue(took > 0.8f * gun.damage() && took <= gun.damage() + 0.01f, "For its own damage, less the husk's hide: " + took);
            helper.assertTrue(r.energy() == before - gun.energy(), "At its own price");
            husk.setHealth(husk.getMaxHealth());
            husk.invulnerableTime = 0;
            husk.setPos(husk.position().add(r.ship.position().subtract(husk.position()).scale(0.8)));
            r.look(r.p, husk);
            ShipTools.press(r.p, r.ship.design().belt().indexOf(ShipPart.BEAM), true); // not r.press, which readies every tool
            ShipTools.release(r.p);
            helper.assertTrue(husk.getHealth() == husk.getMaxHealth(), "The Beam waits out the cannon's reload");
            r.tap(r.p, ShipPart.BEAM, true);
            helper.assertTrue(husk.getHealth() < husk.getMaxHealth(), "And then burns it");
        } finally {
            r.cleanUp();
        }
        helper.succeed();
    }

    /**
     * Turrets fire by themselves at the crew's mark, as one volley, while someone is at the helm; never at what nobody
     * marked, and never once the mark is old. The Particle beam reaches far past the Beam.
     */
    @GameTest(template = "floor", batch = "ship_tools_turret", timeoutTicks = 200, skyAccess = true)
    public static void turretsFireAtTheMarkAndTheParticleBeamReachesFar(GameTestHelper helper) {
        Rig r = new Rig(helper, withTurret(dart(ShipPart.PULSE_CANNON, ShipPart.PARTICLE_BEAM)));
        Voyage.forTestsSetPad(r.level, r.town.id(), helper.absolutePos(new BlockPos(80, 1, 0))); // away from the pad, which fills the tank
        try {
            helper.assertTrue(r.ship.design().modules().stream().anyMatch(dev.primordia.core.voyage.ShipMesh::turret), "The ship has a turret");
            Mob husk = r.spawn(EntityType.HUSK, 3, 8, 16);
            husk.setNoGravity(true);
            helper.assertTrue(!dev.primordia.neoforge.voyage.Turrets.forTestsVolley(r.ship) && husk.getHealth() == husk.getMaxHealth(), "Nothing marked, nothing fired at");

            r.look(r.p, husk);
            r.tap(r.p, ShipPart.PULSE_CANNON, true);
            helper.assertTrue(husk.getHealth() < husk.getMaxHealth(), "The cannon hits it, and so marks it");
            husk.setHealth(husk.getMaxHealth());
            husk.invulnerableTime = 0;
            int before = r.energy();
            helper.assertTrue(dev.primordia.neoforge.voyage.Turrets.forTestsVolley(r.ship), "The turret fires at the mark");
            float took = husk.getMaxHealth() - husk.getHealth();
            helper.assertTrue(took > 0.8f * dev.primordia.core.voyage.ship.Combat.volley(1) && took <= dev.primordia.core.voyage.ship.Combat.volley(1) + 0.01f, "For a turret's share, less the husk's hide: " + (husk.getMaxHealth() - husk.getHealth()));
            helper.assertTrue(r.energy() == before - dev.primordia.core.voyage.ship.Combat.TURRET_ENERGY, "And it is paid for");

            husk.setHealth(husk.getMaxHealth());
            husk.invulnerableTime = 0;
            r.p.stopRiding();
            helper.assertTrue(!dev.primordia.neoforge.voyage.Turrets.forTestsVolley(r.ship) && husk.getHealth() == husk.getMaxHealth(), "With nobody at the helm the turrets are still");
            helper.assertTrue(r.p.startRiding(r.ship, true), "Back at the helm");
            r.ship.positionRider(r.p);
            dev.primordia.neoforge.voyage.Turrets.forTestsForget(r.ship);
            helper.assertTrue(!dev.primordia.neoforge.voyage.Turrets.forTestsVolley(r.ship), "An old mark is let go");

            husk.discard(); // out of the line
            Mob far = r.spawn(EntityType.HUSK, 3, 8, 3 + 40);
            far.setNoGravity(true);
            r.look(r.p, far);
            before = r.energy();
            r.tap(r.p, ShipPart.PARTICLE_BEAM, true);
            helper.assertTrue(far.getHealth() < far.getMaxHealth(), "The particle beam strikes 40 blocks off, past the Beam's 14");
            helper.assertTrue(r.energy() == before - BeltRules.tool(ShipPart.PARTICLE_BEAM).energy(), "For its energy");
        } finally {
            r.cleanUp();
        }
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "ship_tools_seeker", timeoutTicks = 200, skyAccess = true)
    public static void aSeekerFliesToWhatItLockedAndABombFalls(GameTestHelper helper) {
        Rig r = new Rig(helper, dart(ShipPart.SEEKER, ShipPart.GROUND_BOMB));
        Mob husk = r.spawn(EntityType.HUSK, 1, 2, 1);
        husk.setNoAi(true);
        Voyage.forTestsSetPad(r.level, r.town.id(), helper.absolutePos(new BlockPos(60, 1, 0))); // away from the pad, which would fill the tank again
        r.ship.setPos(r.ship.getX(), r.ship.getY() + 10, r.ship.getZ()); // its launcher is wider out than the walls round the test
        int full = r.energy();
        r.look(r.p, husk);
        r.p.setXRot(-90); // straight up
        r.press(r.p, ShipPart.SEEKER, true);
        boolean free = r.energy() == full;
        r.look(r.p, husk);
        r.press(r.p, ShipPart.SEEKER, true);
        boolean locking = r.energy() == full;
        boolean[] paid = new boolean[1];
        helper.runAfterDelay(dev.primordia.core.voyage.ship.Combat.LOCK_TICKS + 15, () -> paid[0] = r.energy() <= full - BeltRules.tool(ShipPart.SEEKER).energy() + 2); // daylight may have given a hundredth back
        helper.runAfterDelay(dev.primordia.core.voyage.ship.Combat.LOCK_TICKS + 45, () -> {
            float afterSeeker = husk.getHealth();
            husk.setHealth(husk.getMaxHealth());
            husk.invulnerableTime = 0;
            r.ship.setPos(husk.getX(), husk.getY() + 4, husk.getZ());
            r.press(r.p, ShipPart.GROUND_BOMB, true);
            helper.runAfterDelay(30, () -> {
                float afterBomb = husk.getHealth(), max = husk.getMaxHealth();
                boolean gone = r.level.getEntitiesOfClass(ShipTools.ShotEntity.class, new AABB(r.ship.blockPosition()).inflate(30)).isEmpty();
                r.cleanUp();
                helper.assertTrue(free, "Nothing to lock costs nothing");
                helper.assertTrue(locking, "A lock costs nothing while it is held");
                helper.assertTrue(paid[0], "Held for two seconds, the launch is paid for");
                helper.assertTrue(afterSeeker < max, "The Seeker found it: " + afterSeeker);
                helper.assertTrue(afterBomb < max, "The bomb fell on it: " + afterBomb);
                helper.assertTrue(gone, "Both shots are spent");
                helper.succeed();
            });
        });
    }

    /**
     * Ship fighting parts: weapons of kinds against the Ward shield's pool, which refills after a quiet spell; hits that
     * knock a pip out of a system; and the Static lance, which harms nothing but stops a Corsair's engines for its cargo.
     */
    @GameTest(template = "floor", batch = "ship_tools_fight", timeoutTicks = 100, skyAccess = true)
    public static void shieldsTakeHitsByKindAndTheLanceStopsACorsair(GameTestHelper helper) {
        Rig r = new Rig(helper, dart(ShipPart.STATIC_LANCE, ShipPart.WARD_SHIELD));
        try {
            var C = dev.primordia.core.voyage.ship.Combat.class;
            r.press(r.p, ShipPart.WARD_SHIELD, false);
            helper.assertTrue(r.ship.wardUp() && r.ship.shieldPool() == r.ship.shieldMax() && r.ship.shieldMax() > 0, "Raised, its pool full: " + r.ship.shieldPool());
            float pool = r.ship.shieldPool(), hull = r.ship.getHealth();
            var shooter = r.level.damageSources().playerAttack(TestPlayers.mock(helper));
            r.ship.hurt(new dev.primordia.neoforge.voyage.ShipShot(shooter, ShipPart.BEAM), 4);
            float beam = pool - r.ship.shieldPool();
            r.ship.invulnerableTime = 0;
            r.ship.hurt(new dev.primordia.neoforge.voyage.ShipShot(shooter, ShipPart.PULSE_CANNON), 4);
            float pulse = pool - beam - r.ship.shieldPool();
            helper.assertTrue(beam > pulse && r.ship.getHealth() == hull, "Light drains the pool faster than pulses, and the hull is untouched: " + beam + " vs " + pulse);
            r.ship.invulnerableTime = 0;
            r.ship.hurt(new dev.primordia.neoforge.voyage.ShipShot(shooter, ShipPart.BEAM), r.ship.shieldMax() * 1.2f);
            helper.assertTrue(r.ship.shieldPool() == 0 && r.ship.getHealth() < hull, "A big hit empties it, and the rest reaches the hull");
            float empty = r.ship.shieldPool();
            ShipTools.forTestsSecond(r.ship);
            helper.assertTrue(r.ship.shieldPool() == empty, "Not while the fight is hot");
            r.ship.forTestsCalm();
            ShipTools.forTestsSecond(r.ship);
            helper.assertTrue(r.ship.shieldPool() > empty, "After a quiet spell it refills: " + r.ship.shieldPool());

            // A pip knocked out of the engines slows the ship until it mends. The big hit above may have knocked one out
            // already (a hull hit rolls for it), so start from none.
            r.ship.forTestsMendKnocks();
            double speed = r.ship.powered().speed();
            helper.assertTrue(r.ship.knock(dev.primordia.core.voyage.ship.PowerSystem.ENGINES) && r.ship.knocked(dev.primordia.core.voyage.ship.PowerSystem.ENGINES) == 1,
                    "A pip out of the engines");
            helper.assertTrue(r.ship.powered().speed() < speed, "It is slower: " + r.ship.powered().speed() + " from " + speed);
            r.ship.forTestsMendKnocks();
            helper.assertTrue(r.ship.powered().speed() == speed, "Mended, as fast as before");

            // The lance: a Corsair that can't be disabled (a colony raid's) gives up its cargo when its engines stop, unharmed.
            // One that can be is adrift instead, for terms (MakerGameTests.aStoppedShipGoesAdriftForTerms).
            var corsair = dev.primordia.neoforge.voyage.Voids.forTestsCorsair(r.level, helper.absolutePos(new BlockPos(3, 5, 9)));
            r.made.add(corsair);
            dev.primordia.neoforge.voyage.Voids.forTestsRaiding(corsair);
            float corsairHull = corsair.getHealth();
            int wanted = Math.max(1, corsair.powerWanted().engines());
            dev.primordia.neoforge.voyage.Voids.forTestsEmptyShield(corsair);
            for (int i = 0; i < 40 && !corsair.gaveUp(); i++) {
                corsair.invulnerableTime = 0;
                corsair.hurt(new dev.primordia.neoforge.voyage.ShipShot(r.level.damageSources().playerAttack(r.p), ShipPart.STATIC_LANCE), 1);
            }
            helper.assertTrue(corsair.getHealth() == corsairHull, "The lance harms no hull");
            helper.assertTrue(corsair.gaveUp(), "Its engines stopped, it gave up: " + corsair.knocked(dev.primordia.core.voyage.ship.PowerSystem.ENGINES) + " of " + wanted);
            var loot = r.level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, corsair.getBoundingBox().inflate(4));
            helper.assertTrue(!loot.isEmpty(), "And dropped its cargo");
            loot.forEach(Entity::discard);
            int full = r.energy();
            r.look(r.p, corsair);
            r.press(r.p, ShipPart.STATIC_LANCE, true);
            helper.assertTrue(r.energy() == full - BeltRules.tool(ShipPart.STATIC_LANCE).energy(), "A bolt is paid for");
        } finally {
            r.cleanUp();
        }
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "ship_tools_seats", timeoutTicks = 100, skyAccess = true)
    public static void theGunnerFiresAndTheOperatorWorksTheTools(GameTestHelper helper) {
        Rig r = new Rig(helper, dart(ShipPart.PULSE_CANNON, ShipPart.WARD_SHIELD).with(ShipPart.CABIN));
        try {
            ServerPlayer gunner = TestPlayers.mock(helper), operator = TestPlayers.mock(helper);
            dev.primordia.neoforge.entity.NestBlock.hatch(operator);
            helper.assertTrue(gunner.startRiding(r.ship, true) && operator.startRiding(r.ship, true), "Two more aboard");
            Mob husk = r.spawn(EntityType.HUSK, 1, 2, 1);
            r.look(gunner, husk);
            r.tap(gunner, ShipPart.PULSE_CANNON, true);
            helper.assertTrue(husk.getHealth() < husk.getMaxHealth(), "The gunner needs no stage to fire");
            r.press(gunner, ShipPart.WARD_SHIELD, false);
            helper.assertTrue(!r.ship.wardUp(), "But works no tool");
            r.press(operator, ShipPart.WARD_SHIELD, false);
            helper.assertTrue(!r.ship.wardUp(), "Nor does an operator without Voyage's tools");
            int before = r.energy();
            r.tap(operator, ShipPart.PULSE_CANNON, true);
            helper.assertTrue(r.energy() == before, "The operator fires nothing");
            Stages.markCompleted(operator, dev.primordia.core.stage.Stage.CIVILIZATION);
            r.press(operator, ShipPart.WARD_SHIELD, false);
            helper.assertTrue(r.ship.wardUp(), "With them, the operator raises the shield");
            r.press(r.p, ShipPart.WARD_SHIELD, false);
            helper.assertTrue(!r.ship.wardUp(), "And the pilot does everything");
            gunner.stopRiding();
            before = r.energy();
            r.tap(gunner, ShipPart.PULSE_CANNON, true);
            helper.assertTrue(r.energy() == before, "Off the ship, nothing");
            operator.stopRiding();
        } finally {
            r.cleanUp();
        }
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "ship_tools_lift", timeoutTicks = 200, skyAccess = true)
    public static void theLiftBeamPullsAPigAboardAndSetsItDown(GameTestHelper helper) {
        Rig r = new Rig(helper, dart(ShipPart.LIFT_BEAM));
        // No marks, so no Deep Bay stage power to make room for a second pig.
        dev.primordia.neoforge.voyage.Deeds.forTestsSettle(r.p, java.util.Collections.nCopies(4, dev.primordia.core.lineage.Path.NONE));
        Mob pig = r.spawn(EntityType.PIG, 3, 2, 3);
        pig.setNoAi(false);
        UUID id = pig.getUUID();
        List<String> heard = new ArrayList<>();
        Consumer<SpecimenEvent.Released> listen = e -> heard.add("released " + e.isWreck());
        Consumer<DeedEvent> deeds = e -> heard.add(e.getDeed() + " " + e.getSubject());
        NeoForge.EVENT_BUS.addListener(SpecimenEvent.Released.class, listen);
        NeoForge.EVENT_BUS.addListener(DeedEvent.class, deeds);
        r.press(r.p, ShipPart.LIFT_BEAM, false);
        helper.runAfterDelay(80, () -> {
            try {
                var d = Voyage.Data.get(r.p.server);
                helper.assertTrue(pig.isRemoved() && Specimens.aboard(r.ship).size() == 1, "Held, the beam brings it aboard");
                helper.assertTrue(r.ship.loadShown() == 3 && Specimens.aboard(r.ship).get(0).id().equals(id), "It takes three slots and is the same pig");
                helper.assertTrue(Voyage.forTestsReload(r.p.server).specimens(r.p.getUUID()).equals(d.specimens(r.p.getUUID())), "It survives a restart");
                // The bay: six slots left for items, and the last three are taken.
                for (int i = 0; i < 9; i++) r.ship.stow(new ItemStack(Items.IRON_PICKAXE));
                int n = 0;
                for (int i = 0; i < r.ship.bay().getContainerSize(); i++) if (!r.ship.bay().getItem(i).isEmpty()) n++;
                helper.assertTrue(n == 6, "Items keep to the other six: " + n);
                Mob second = r.spawn(EntityType.PIG, 3, 2, 3);
                helper.assertTrue(!Specimens.forTestsTake(r.p, r.ship, second) && second.isAlive(), "No room for another");
                second.discard();
                r.press(r.p, ShipPart.LIFT_BEAM, true);
                var back = r.level.getEntity(id);
                helper.assertTrue(back != null && back.isAlive() && Specimens.aboard(r.ship).isEmpty(), "Attack sets it down");
                r.made.add(back);
                helper.assertTrue(back.getY() < r.ship.getY() - 1, "On the ground under the ship");
                helper.assertTrue(heard.contains("released false") && heard.contains("creature_lifted minecraft:pig"), "Others hear of it: " + heard);
                helper.assertTrue(heard.stream().noneMatch(s -> s.startsWith("creature_settled")), "Home is no new planet");

                // The ship is beaten with a creature aboard: it stays in its pen.
                r.ship.bay().clearContent();
                helper.assertTrue(Specimens.forTestsTake(r.p, r.ship, back), "Aboard again");
                r.ship.hurt(r.level.damageSources().generic(), 1000f);
                helper.assertTrue(r.ship.crippled() && Specimens.aboard(r.ship).size() == 1, "A crippled ship keeps it");
                r.press(r.p, ShipPart.LIFT_BEAM, true);
                var out = r.level.getEntity(id);
                helper.assertTrue(out != null && out.isAlive() && d.specimens(r.p.getUUID()).isEmpty(), "And can still set it down");
                r.made.add(out);
            } finally {
                NeoForge.EVENT_BUS.unregister(listen);
                NeoForge.EVENT_BUS.unregister(deeds);
                r.level.getEntitiesOfClass(ItemEntity.class, new AABB(r.ship.blockPosition()).inflate(12)).forEach(Entity::discard);
                r.cleanUp();
            }
            helper.succeed();
        });
    }

    @GameTest(template = "floor", batch = "ship_tools_lift_rules", timeoutTicks = 100, skyAccess = true)
    public static void theLiftBeamLeavesWhatIsNotYours(GameTestHelper helper) {
        Rig r = new Rig(helper, dart(ShipPart.LIFT_BEAM).with(ShipPart.DEEP_HOLD));
        ServerPlayer q = TestPlayers.mock(helper);
        try {
            q.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
            q.moveTo(helper.absoluteVec(new net.minecraft.world.phys.Vec3(5, 2, 5)));
            helper.assertTrue(!Specimens.mayLift(r.p, r.ship, q), "Never a player");
            Mob wither = r.spawn(EntityType.WITHER, 1, 2, 5), husk = r.spawn(EntityType.HUSK, 1, 2, 1), citizen = r.spawn(EntityType.VILLAGER, 5, 2, 1);
            helper.assertTrue(!Specimens.mayLift(r.p, r.ship, wither) && !Specimens.mayLift(r.p, r.ship, husk), "Nor a boss or a monster");
            helper.assertTrue(!Specimens.mayLift(r.p, r.ship, citizen), "Villagers only by option");
            Specimens.forTestsVillagers = true;
            helper.assertTrue(Specimens.mayLift(r.p, r.ship, citizen), "With it on, they may be");
            Mob cow = r.spawn(EntityType.COW, 2, 2, 4);
            helper.assertTrue(Specimens.mayLift(r.p, r.ship, cow), "A cow on your own land");
            helper.assertTrue(!Specimens.mayLift(q, r.ship, cow), "But not on another town's");
            var wolf = r.spawn(EntityType.WOLF, 4, 2, 4);
            wolf.setOwnerUUID(q.getUUID());
            wolf.setTame(true, false);
            helper.assertTrue(!Specimens.mayLift(r.p, r.ship, wolf), "Another player's wolf stays");

            // Your own companion passes to Storage and back while the ship stands on the pad.
            CreatureEntity c = r.spawn(Primordia.CREATURE.get(), 3, 2, 2);
            c.setGenome(dev.primordia.neoforge.progress.ApexDesigns.load(r.level, dev.primordia.neoforge.progress.ApexDesigns.BADLANDS));
            c.setOwnerUUID(q.getUUID());
            c.setTame(true, false);
            helper.assertTrue(!Specimens.mayLift(r.p, r.ship, c), "Another player's companion stays");
            c.setOwnerUUID(r.p.getUUID());
            UUID id = c.getUUID();
            helper.assertTrue(Specimens.forTestsTake(r.p, r.ship, c), "Your own comes aboard");
            var storage = CreatureStorage.get(r.p.server);
            Voyage.forTestsSetPad(r.level, r.town.id(), helper.absolutePos(new BlockPos(60, 1, 0)));
            helper.assertTrue(!Specimens.move(r.p, id, false), "Not away from the pad");
            Voyage.forTestsSetPad(r.level, r.town.id(), r.ship.blockPosition());
            helper.assertTrue(Specimens.move(r.p, id, false) && storage.size(r.p.getUUID()) == 1 && Specimens.aboard(r.ship).isEmpty(), "Into Storage");
            helper.assertTrue(Specimens.move(r.p, id, true) && storage.size(r.p.getUUID()) == 0 && Specimens.aboard(r.ship).size() == 1, "And back aboard");
            helper.assertTrue(Specimens.forTestsTake(r.p, r.ship, cow) && !Specimens.move(r.p, cow.getUUID(), false), "A cow has no place in Storage");
        } finally {
            Specimens.forTestsVillagers = null;
            r.cleanUp();
        }
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "ship_tools_pvp", timeoutTicks = 100, skyAccess = true)
    public static void weaponsHurtAnotherTeamOnlyInAWarWithPvpOn(GameTestHelper helper) {
        Rig r = new Rig(helper, dart(ShipPart.PULSE_CANNON));
        var server = r.p.server;
        var towns = TownSavedData.get(server);
        ServerPlayer q = TestPlayers.mock(helper);
        q.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
        Town a = r.town, b = new Town(UUID.randomUUID(), q.getUUID(), "Rivalton", new Town.Hall(a.hall().dim(), a.hall().x() + 400, a.hall().y(), a.hall().z()),
                TownStyle.MARTIAL, 1, 0);
        towns.put(b);
        try {
            ShipEntity theirs = ShipTools.forTestsShip(q, r.level, helper.absolutePos(new BlockPos(1, 2, 1)), dart());
            theirs.setNoGravity(true);
            r.made.add(theirs);
            Mob wolf = r.spawn(EntityType.WOLF, 5, 2, 5);
            ((net.minecraft.world.entity.animal.Wolf) wolf).setOwnerUUID(q.getUUID());
            ((net.minecraft.world.entity.animal.Wolf) wolf).setTame(true, false);
            ShipTools.forTestsPvp = true;
            TownWars.forTestsSwitch = true;
            for (LivingEntity e : List.of(q, theirs, wolf)) helper.assertTrue(!ShipTools.mayHurt(r.p, r.ship, e), "At peace, not " + e.getType());
            float hull = theirs.getHealth();
            r.look(r.p, theirs);
            r.tap(r.p, ShipPart.PULSE_CANNON, true);
            helper.assertTrue(theirs.getHealth() == hull, "The pulse does nothing");

            Diplomacy.meet(server, a.id(), b.id());
            Diplomacy.setMode(r.p, TownDiplomacy.Mode.OPEN);
            Diplomacy.setMode(q, TownDiplomacy.Mode.OPEN);
            for (int i = 0; i < TownDiplomacy.MODE_DELAY_DAYS; i++) { towns.tickOnlineDay(a.id()); towns.tickOnlineDay(b.id()); }
            Diplomacy.forTestsRivalSince(server, a.id(), b.id(), WorldClock.day(server) - 1);
            helper.assertTrue(!TownWars.declareTribute(r.p, b.id()), "No war with a town that has no Launch Pad");
            Voyage.forTestsSetPad(r.level, b.id(), helper.absolutePos(new BlockPos(90, 1, 0)));
            helper.assertTrue(TownWars.declareTribute(r.p, b.id()), "War");
            for (LivingEntity e : List.of(q, theirs, wolf)) helper.assertTrue(ShipTools.mayHurt(r.p, r.ship, e), "At war, " + e.getType());
            var shot = new dev.primordia.neoforge.voyage.ShipShot(r.p.damageSources().playerAttack(r.p), ShipPart.PULSE_CANNON);
            theirs.invulnerableTime = 0;
            theirs.hurt(shot, 4);
            float lost = hull - theirs.getHealth(), want = (float) (4 * dev.primordia.core.voyage.ship.Combat.BETWEEN_PLAYERS * dev.primordia.core.voyage.ship.Combat.Kind.BALLISTIC.vsHull);
            helper.assertTrue(Math.abs(lost - want) < 0.01, "Players' ships hurt each other less: " + lost + " for " + want);
            theirs.setHealth(hull);
            theirs.invulnerableTime = 0;
            r.look(r.p, theirs);
            r.tap(r.p, ShipPart.PULSE_CANNON, true);
            helper.assertTrue(theirs.getHealth() < hull, "The pulse hits their ship");

            // An Uber Turret of the other town's: it warns this ship for two seconds, then takes a third of its hull at most.
            var colony = dev.primordia.core.voyage.Outpost.found(b.id(), "primordia:gametest-uber", "primordia:gametest-uber", 0, 100, 0, 0);
            Voyage.Data.get(server).putOutpost(colony);
            UberTurrets.forTestsPut(r.level, colony, helper.absolutePos(new BlockPos(3, 14, 3)));
            r.ship.setHealth(r.ship.getMaxHealth());
            r.ship.invulnerableTime = 0;
            for (int i = 0; i < 4; i++) helper.assertTrue(!UberTurrets.forTestsShoot(r.level, colony) && r.ship.getHealth() == r.ship.getMaxHealth(), "It only warns, look " + i);
            helper.assertTrue(UberTurrets.forTestsShoot(r.level, colony), "Then it fires");
            helper.assertTrue(r.ship.getHealth() < r.ship.getMaxHealth() && r.ship.getHealth() >= r.ship.getMaxHealth() * 0.65f - 0.01f, "For no more than 35% of the hull: " + r.ship.getHealth());
            for (int i = 0; i < 2; i++) helper.assertTrue(!UberTurrets.forTestsShoot(r.level, colony), "It warns again");
            BlockPos wall = r.ship.blockPosition().above(5);
            for (BlockPos w : BlockPos.betweenClosed(wall.offset(-4, 0, -4), wall.offset(4, 0, 4))) r.level.setBlockAndUpdate(w, Blocks.STONE.defaultBlockState());
            helper.assertTrue(!UberTurrets.forTestsShoot(r.level, colony), "Behind a wall it loses the shot");
            for (BlockPos w : BlockPos.betweenClosed(wall.offset(-4, 0, -4), wall.offset(4, 0, 4))) r.level.setBlockAndUpdate(w, Blocks.AIR.defaultBlockState());
            for (int i = 0; i < 4; i++) helper.assertTrue(!UberTurrets.forTestsShoot(r.level, colony), "And has to warn from the start");
            ShipTools.forTestsPvp = false;
            helper.assertTrue(!UberTurrets.forTestsShoot(r.level, colony), "With PvP off it never fires at them");
            ShipTools.forTestsPvp = true;
            r.level.setBlockAndUpdate(helper.absolutePos(new BlockPos(3, 14, 3)), Blocks.AIR.defaultBlockState());
            Outposts.forTestsForget(server, b.id());
            ShipTools.forTestsPvp = false;
            for (LivingEntity e : List.of(q, theirs, wolf)) helper.assertTrue(!ShipTools.mayHurt(r.p, r.ship, e), "With PvP off, not " + e.getType());
            ShipTools.forTestsPvp = true;
            helper.assertTrue(!ShipTools.mayHurt(r.p, r.ship, r.p), "Never your own side");
        } finally {
            ShipTools.forTestsPvp = null;
            TownWars.forTestsSwitch = null;
            TownWars.forTestsForget(server, a.id());
            for (Town t : List.of(a, b)) {
                Diplomacy.Data.get(server).forget(t.id());
                Relations.forget(server, Side.town(t.id()));
            }
            towns.remove(b.id());
            Voyage.forTestsForget(server, b.id(), List.of(q.getUUID()));
            r.cleanUp();
        }
        helper.succeed();
    }
}
