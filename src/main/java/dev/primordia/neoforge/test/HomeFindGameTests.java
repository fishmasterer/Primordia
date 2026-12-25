package dev.primordia.neoforge.test;

import dev.primordia.core.home.HomeFindShapes;
import dev.primordia.core.home.HomeFinds;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.data.Evolution;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.entity.Presets;
import dev.primordia.neoforge.home.HomeFindWork;
import dev.primordia.neoforge.home.HomeFindsWorld;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.Optional;

/**
 * In-game checks for home finds (docs/home-finds.md). Finds are wider than a test floor, so these run in their own
 * batch and put each find down with the test command's placing.
 */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class HomeFindGameTests {
    private HomeFindGameTests() {}

    private static ServerPlayer evolved(GameTestHelper helper, double x, double z) {
        ServerPlayer p = TestPlayers.mock(helper);
        p.setGameMode(GameType.SURVIVAL);
        dev.primordia.neoforge.form.Forms.set(p, Optional.of(Presets.ALL.get("starter").apply(p.getUUID())));
        p.moveTo(helper.absoluteVec(new Vec3(x, 1, z)));
        return p;
    }

    private static List<HomeFindsWorld.At> works(HomeFindsWorld.Placed f, HomeFindShapes.Look look) {
        return HomeFindsWorld.works(f).stream().filter(a -> a.work().look() == look).toList();
    }

    /** A bone field's skull is shut until its four ribs are dug; its share is had once per player, and a second player has their own. */
    @GameTest(template = "floor", batch = "home_finds", timeoutTicks = 100)
    public static void eachPlayerHasTheirOwnShare(GameTestHelper helper) {
        HomeFindWork.forTestsReset(helper.getLevel().getServer());
        var f = HomeFindsWorld.placeForTest(helper.getLevel(), HomeFinds.Kind.BONE_FIELD, helper.absolutePos(new BlockPos(2, 1, 2)), 0);
        ServerPlayer one = evolved(helper, 2.5, 2.5), two = evolved(helper, 2.5, 3.5);
        BlockPos skull = works(f, HomeFindShapes.Look.SKULL).get(0).pos();
        List<HomeFindsWorld.At> ribs = works(f, HomeFindShapes.Look.RIB);
        helper.assertTrue(ribs.size() == HomeFinds.RIBS, "A bone field has " + HomeFinds.RIBS + " ribs, not " + ribs.size());

        int parts = Evolution.get(one).unlockedParts().size(), dna = Evolution.get(one).lifetimeDna();
        HomeFindWork.forTestsDig(one, skull);
        helper.assertTrue(Evolution.get(one).unlockedParts().size() == parts, "The skull gives nothing before the ribs are dug");
        for (var r : ribs) HomeFindWork.forTestsDig(one, r.pos());
        helper.assertTrue(Evolution.get(one).lifetimeDna() == dna + HomeFinds.RIBS * HomeFinds.RIB, "Each rib pays " + HomeFinds.RIB);
        for (var r : ribs) helper.assertTrue(!HomeFindsWorld.forTestsOpen(one, r.pos()), "A dug rib shows dug");

        int dnaBefore = Evolution.get(one).lifetimeDna();
        HomeFindWork.forTestsDig(one, skull);
        boolean got = Evolution.get(one).unlockedParts().size() > parts || Evolution.get(one).lifetimeDna() > dnaBefore;
        helper.assertTrue(got, "The skull gives a part, or DNA when there is nothing new");
        helper.assertTrue(!HomeFindsWorld.forTestsOpen(one, skull), "The skull shows dug to the one who dug it");

        int after = Evolution.get(one).lifetimeDna(), partsAfter = Evolution.get(one).unlockedParts().size();
        HomeFindWork.forTestsDig(one, skull);
        for (var r : ribs) HomeFindWork.forTestsDig(one, r.pos());
        helper.assertTrue(Evolution.get(one).lifetimeDna() == after && Evolution.get(one).unlockedParts().size() == partsAfter, "A share is had once");

        helper.assertTrue(HomeFindsWorld.forTestsOpen(two, skull), "A second player still has their own share of the skull");
        for (var r : ribs) helper.assertTrue(HomeFindsWorld.forTestsOpen(two, r.pos()), "A second player still has their own ribs");
        int twoDna = Evolution.get(two).lifetimeDna();
        HomeFindWork.forTestsDig(two, ribs.get(0).pos());
        helper.assertTrue(Evolution.get(two).lifetimeDna() == twoDna + HomeFinds.RIB, "The second player's rib pays them");
        HomeFindWork.forTestsReset(helper.getLevel().getServer());
        helper.succeed();
    }

    /** A find's guard that loads with no encounter behind it (the server stopped mid-fight) is not let back in. */
    @GameTest(template = "floor", batch = "home_finds")
    public static void strayGuardsDoNotLoad(GameTestHelper helper) {
        HomeFindWork.forTestsReset(helper.getLevel().getServer());
        CreatureEntity c = Primordia.CREATURE.get().create(helper.getLevel());
        c.moveTo(helper.absoluteVec(new Vec3(2.5, 1, 2.5)));
        c.getPersistentData().putString("PrimordiaHomeGuard", "test:bone_field@nowhere#0,0,0");
        helper.getLevel().addFreshEntity(c);
        helper.assertTrue(!c.isAddedToLevel(), "A stray guard is refused");
        CreatureEntity plain = Primordia.CREATURE.get().create(helper.getLevel());
        plain.moveTo(helper.absoluteVec(new Vec3(3.5, 1, 3.5)));
        helper.getLevel().addFreshEntity(plain);
        helper.assertTrue(plain.isAddedToLevel(), "A creature that guards nothing loads as ever");
        plain.discard();
        helper.succeed();
    }

    /** No Nest, Totem, Town Hall or Claim Post is founded within 48 blocks of a find. */
    @GameTest(template = "floor", batch = "home_finds")
    public static void noFoundingNearAFind(GameTestHelper helper) {
        HomeFindWork.forTestsReset(helper.getLevel().getServer());
        BlockPos at = helper.absolutePos(new BlockPos(2, 1, 2));
        var f = HomeFindsWorld.placeForTest(helper.getLevel(), HomeFinds.Kind.EMPTY_NEST, at, 0);
        int edge = f.kind().radius + HomeFinds.NO_FOUNDING;
        helper.assertTrue(HomeFindWork.forTestsRefusesFounding(helper.getLevel(), at.east(edge - 4)), "Founding just inside the edge is refused");
        helper.assertTrue(!HomeFindWork.forTestsRefusesFounding(helper.getLevel(), at.east(edge + 8)), "Founding past the edge is let be");
        HomeFindWork.forTestsReset(helper.getLevel().getServer());
        helper.succeed();
    }
}
