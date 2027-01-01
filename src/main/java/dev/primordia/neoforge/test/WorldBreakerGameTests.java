package dev.primordia.neoforge.test;

import dev.primordia.neoforge.Primordia;
import dev.primordia.core.faction.Stance;
import dev.primordia.core.galaxy.Star;
import dev.primordia.core.galaxy.SystemLayout;
import dev.primordia.core.voyage.EmpireDeeds;
import dev.primordia.core.voyage.ShipPart;
import dev.primordia.neoforge.voyage.EmpireRealms;
import dev.primordia.neoforge.voyage.Galaxies;
import dev.primordia.neoforge.voyage.Landings;
import dev.primordia.neoforge.voyage.ShipTools;
import dev.primordia.neoforge.voyage.Standing;
import dev.primordia.neoforge.voyage.WorldBreaker;
import dev.primordia.neoforge.voyage.space.Deep;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.UUID;

/** The World breaker: what it refuses, what stops it, and what is left of a planet. */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class WorldBreakerGameTests {
    private WorldBreakerGameTests() {}

    private static void press(ShipToolsGameTests.Rig r, SystemLayout.Body b) {
        r.energy(300);
        r.ship.positionRider(r.p);
        r.p.lookAt(EntityAnchorArgument.Anchor.EYES, new Vec3(b.x(), b.y(), b.z()));
        r.press(r.p, ShipPart.WORLD_BREAKER, false);
    }

    /** From orbit a planet is broken after ten seconds, unless the ship is hit; then nothing of it can be reached and its neighbours are where they were. */
    @GameTest(template = "floor", batch = "world_breaker", timeoutTicks = 60000)
    public static void aPlanetIsBrokenFromOrbit(GameTestHelper helper) {
        ShipToolsGameTests.Rig r = new ShipToolsGameTests.Rig(helper, ShipToolsGameTests.dart(ShipPart.WORLD_BREAKER));
        MinecraftServer server = r.p.server;
        ServerLevel deep = Deep.level(server);
        // The towns of earlier tests keep their jobs, and a planet that one of those is about may not be broken.
        Star star = Galaxies.galaxy(server).stars().stream().filter(s -> s.role() == Star.Role.NONE && s.planets().size() >= 3 && !Galaxies.galaxy(server).gloam(s)
                && !EmpireRealms.forTestsLand(server).containsKey(s.address())
                && !WorldBreaker.forTestsRefusal(r.p, s, Deep.layout(server, s).bodies().stream().filter(b -> b.index() == 1).findFirst().orElseThrow().id()).equals(java.util.Optional.of("job"))).findFirst().orElseThrow();
        SystemLayout before = Deep.layout(server, star);
        SystemLayout.Body ball = before.bodies().stream().filter(b -> b.index() == 1).findFirst().orElseThrow();
        String planet = ball.id();
        UUID sleeper = UUID.randomUUID();
        BlockPos from = BlockPos.containing(ball.x() + ball.radius() + 60, ball.y(), ball.z());
        Runnable end = () -> {
            hold(deep, from, false);
            WorldBreaker.forTestsAsleep(server, sleeper, "");
            WorldBreaker.forTestsMend(server, star, planet);
            r.cleanUp();
        };
        var shared = r.ship.power();
        Runnable set = () -> {
            r.flyTo(deep, from);
            helper.assertTrue(WorldBreaker.forTestsRefusal(r.p, star, planet).isEmpty(), "An empty world may be: " + WorldBreaker.forTestsRefusal(r.p, star, planet));
            press(r, ball);
            helper.assertTrue(!ShipTools.forTestsHolding(r.ship), "Not without a charge");
            r.ship.bay().setItem(0, new ItemStack(WorldBreaker.CHARGE.get(), 2));
            WorldBreaker.forTestsAsleep(server, sleeper, planet);
            press(r, ball);
            helper.assertTrue(!ShipTools.forTestsHolding(r.ship) && WorldBreaker.forTestsRefusal(r.p, star, planet).equals(java.util.Optional.of("someone")), "Nor where a player sleeps logged out");
            WorldBreaker.forTestsAsleep(server, sleeper, "");
            press(r, ball);
            helper.assertTrue(ShipTools.forTestsHolding(r.ship), "It charges");
        };
        hold(deep, from, true);
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(deep.isPositionEntityTicking(from), "Waiting for space to load"))
                .thenExecute(guarded(end, set))
                .thenIdle(40)
                .thenExecute(guarded(end, () -> {
                    helper.assertTrue(ShipTools.forTestsHolding(r.ship), "Two seconds on it still does");
                    helper.assertTrue(r.ship.power().weapons() > 0 && r.ship.power().sum() == r.ship.power().weapons() && !ShipTools.shiftPower(r.p, 0, true), "With all the power: " + r.ship.power());
                    r.ship.setHealth(r.ship.getHealth() - 1);
                }))
                .thenIdle(5)
                .thenExecute(guarded(end, () -> {
                    helper.assertTrue(!ShipTools.forTestsHolding(r.ship) && !WorldBreaker.broken(server, planet) && r.ship.bay().getItem(0).getCount() == 2, "A hit stops it, and the charge is kept");
                    helper.assertTrue(r.ship.power().equals(shared), "And the power is shared as it was: " + r.ship.power());
                    press(r, ball);
                }))
                .thenIdle(dev.primordia.core.voyage.fight.WorldBreaking.CHARGE - 10)
                .thenExecute(guarded(end, () -> helper.assertTrue(!WorldBreaker.broken(server, planet), "Not before its ten seconds")))
                .thenIdle(15)
                .thenExecute(guarded(end, () -> {
                    helper.assertTrue(WorldBreaker.broken(server, planet) && r.ship.bay().getItem(0).getCount() == 1 && r.energy() < 300, "Then it is gone, for one charge");
                    SystemLayout now = Deep.layout(server, star);
                    helper.assertTrue(now.body(planet).isEmpty() && before.bodies().stream().filter(b -> !b.id().equals(planet)).toList().equals(now.bodies()) && now.belt().isPresent(), "Its neighbours haven't moved");
                    var no = Landings.forTestsOpen(server, dev.primordia.core.galaxy.StarPlanets.id(star.address(), 1));
                    helper.assertTrue(no.level() == null && no.refusal().equals("voyage.jump.broken"), "Nobody lands there again: " + no);
                    helper.assertTrue(WorldBreaker.forTestsSaved(WorldBreaker.forTestsSave(server)).equals(WorldBreaker.forTestsSave(server)) && WorldBreaker.forTestsSave(server).toString().contains(planet), "It is saved");
                    end.run();
                }))
                .thenSucceed();
    }

    private static void hold(ServerLevel deep, BlockPos at, boolean on) {
        for (int x = -2; x <= 2; x++) for (int z = -2; z <= 2; z++) deep.setChunkForced((at.getX() >> 4) + x, (at.getZ() >> 4) + z, on);
    }

    private static Runnable guarded(Runnable end, Runnable what) {
        return () -> {
            try {
                what.run();
            } catch (Throwable t) {
                end.run();
                throw t;
            }
        };
    }

    /** An empire's world is broken only at war and where nobody has built; then the star is nobody's and the empires hear. */
    @GameTest(template = "floor", batch = "world_breaker_war", timeoutTicks = 60000)
    public static void anEmpireLosesTheWorldItLivesOn(GameTestHelper helper) {
        StarWarGameTests.War w = new StarWarGameTests.War(helper, 6);
        Star star = Galaxies.galaxy(w.server).star(w.star).orElseThrow();
        String planet = w.id.dimension();
        try {
            w.stand(0, Stance.NEUTRAL);
            helper.assertTrue(WorldBreaker.forTestsRefusal(w.r.p, star, planet).equals(java.util.Optional.of("built")), "Kept from before anyone watched: it may hold somebody's work");
            WorldBreaker.forTestsWatch(w.server, planet);
            helper.assertTrue(WorldBreaker.forTestsRefusal(w.r.p, star, planet).equals(java.util.Optional.of("no_war")), "Not at peace: " + WorldBreaker.forTestsRefusal(w.r.p, star, planet));
            w.stand(-60, Stance.WAR);
            helper.assertTrue(WorldBreaker.forTestsRefusal(w.r.p, star, planet).isEmpty(), "At war: " + WorldBreaker.forTestsRefusal(w.r.p, star, planet));
            WorldBreaker.forTestsBreak(w.r.p, star, planet);
            helper.assertTrue(w.holder() == null, "Nobody holds the star: " + w.holder());
            helper.assertTrue(Standing.forTestsMemories(w.server, w.r.town.id(), w.empire).containsKey(EmpireDeeds.USED_GREAT_WEAPON), "They remember");
        } finally {
            WorldBreaker.forTestsMend(w.server, star, planet);
            w.end(0);
        }
        helper.succeed();
    }
}
