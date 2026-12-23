package dev.primordia.neoforge.test;

import dev.primordia.core.galaxy.PlanetCharacter.WeatherKind;
import dev.primordia.core.galaxy.PlanetId;
import dev.primordia.core.galaxy.PlanetRecipe;
import dev.primordia.core.galaxy.PlanetSites;
import dev.primordia.core.galaxy.Site;
import dev.primordia.core.galaxy.SmallFinds;
import dev.primordia.core.galaxy.SmallFinds.Kind;
import dev.primordia.core.voyage.Bearings;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.voyage.PlanetCompass;
import dev.primordia.neoforge.voyage.PlanetLife;
import dev.primordia.neoforge.voyage.Planets;
import dev.primordia.neoforge.voyage.Underfoot;
import dev.primordia.neoforge.voyage.Voyage;
import dev.primordia.neoforge.worldgen.PlanetLevel;
import dev.primordia.neoforge.worldgen.RuntimePlanets;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/** Small finds on a real planet's ground: how many there are, that each player has their own, pods, and the compass. */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class UnderfootGameTests {
    private UnderfootGameTests() {}

    private static final int PATIENCE = 60000;
    /** Chunks each way from the first pad that are looked over. */
    private static final int LOOK = 7;

    @GameTest(template = "floor", batch = "underfoot", timeoutTicks = PATIENCE)
    public static void smallFindsLieUnderfootForEachPlayer(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        PlanetRecipe bare = RuntimePlanetGameTests.look("Glow woods", "underfoot", 5, PlanetRecipe.Life.NONE);
        Site site = PlanetSites.one(bare, Site.Kind.STONES).orElseThrow();
        PlanetRecipe recipe = bare.withSites(List.of(site));
        PlanetLevel level = (PlanetLevel) RuntimePlanets.make(server, recipe);
        String planet = recipe.id().dimension();
        SmallFinds.Deck deck = SmallFinds.of(recipe);
        Map<Kind, BlockPos> found = new EnumMap<>(Kind.class);
        int dealt = 0, lie = 0;
        for (int cx = -LOOK; cx <= LOOK; cx++) for (int cz = -LOOK; cz <= LOOK; cz++) {
            var kind = SmallFinds.in(deck, cx, cz);
            if (kind.isEmpty()) continue;
            dealt++;
            var there = Underfoot.forTestsLying(level, cx, cz);
            if (there.isEmpty()) continue;
            lie++;
            BlockPos pos = there.get().pos();
            helper.assertTrue(there.get().kind() == kind.get() && !level.getBlockState(pos.below()).isAir() && level.canSeeSky(pos), "A " + kind.get() + " on the ground at " + pos);
            helper.assertFalse(SmallFinds.keptClear(recipe, pos.getX(), pos.getZ()), "None on a pad or a find");
            found.putIfAbsent(kind.get(), pos);
        }
        helper.assertTrue(lie >= dealt * 0.6 && lie >= 40, "Most of those dealt find ground: " + lie + " of " + dealt);

        BlockPos geode = found.get(Kind.GEODE);
        helper.assertTrue(geode != null, "There is a geode among " + found.keySet());
        ServerPlayer a = TestPlayers.mock(helper), b = TestPlayers.mock(helper);
        for (ServerPlayer p : List.of(a, b)) {
            Underfoot.forTestsForget(server, p.getUUID());
            PlanetLife.forTestsForget(server, p.getUUID(), planet);
            p.teleportTo(level, geode.getX() + 0.5, geode.getY() + 1, geode.getZ() + 0.5, 0, 0);
        }
        var before = level.getBlockState(geode);
        helper.assertTrue(Underfoot.forTestsTake(a, geode) && !a.getInventory().isEmpty(), "The first player has what is in it");
        int had = a.getInventory().items.stream().mapToInt(net.minecraft.world.item.ItemStack::getCount).sum();
        helper.assertFalse(Underfoot.forTestsTake(a, geode), "Once");
        helper.assertTrue(had == a.getInventory().items.stream().mapToInt(net.minecraft.world.item.ItemStack::getCount).sum(), "And nothing more");
        helper.assertTrue(Underfoot.forTestsOpen(b, Kind.GEODE, geode) && Underfoot.forTestsTake(b, geode) && !b.getInventory().isEmpty(), "The second has their own");
        helper.assertTrue(level.getBlockState(geode).equals(before), "And no block changed");
        helper.assertTrue(PlanetLife.firsts(a, planet).contains(SmallFinds.FIRST + "geode"), "The kind is in the journal");
        var saved = Voyage.Data.get(server).save(new net.minecraft.nbt.CompoundTag(), server.registryAccess());
        helper.assertTrue(saved.getList("SmallTaken", 10).stream().anyMatch(t -> ((net.minecraft.nbt.CompoundTag) t).getUUID("Player").equals(a.getUUID())), "What was taken is saved");

        // A pod eases the meter, and rests.
        BlockPos pod = geode.above(4);
        level.setBlockAndUpdate(pod.below(), Blocks.STONE.defaultBlockState());
        level.setBlockAndUpdate(pod, Underfoot.block(Kind.POD));
        Planets.forTestsSetMeter(a, 0.7);
        Underfoot.forTestsTake(a, pod);
        helper.assertTrue(Math.abs(Planets.meter(a) - (0.7 - SmallFinds.POD_FILL)) < 1e-6, "A pod gives some of it back: " + Planets.meter(a));
        Planets.forTestsSetMeter(a, 0.7);
        helper.assertFalse(Underfoot.forTestsTake(a, pod), "Then it grows back");
        helper.assertTrue(Underfoot.forTestsOpen(b, Kind.POD, pod), "But it is whole for the other player");

        // A bloom is shut until it storms.
        dev.primordia.neoforge.worldgen.PlanetWeathers.forTestsHold(level, WeatherKind.CLEAR, 0, 0, 0);
        BlockPos bloom = pod.above(2);
        helper.assertFalse(Underfoot.forTestsOpen(a, Kind.BLOOM, bloom.east(32)), "A bloom is shut in fair weather");
        dev.primordia.neoforge.worldgen.PlanetWeathers.forTestsHold(level, WeatherKind.RAIN, bloom.getX() + 32, bloom.getZ(), 60);
        helper.assertTrue(Underfoot.forTestsOpen(a, Kind.BLOOM, bloom.east(32)), "And open in a storm");
        dev.primordia.neoforge.worldgen.PlanetWeathers.forTestsRelease(level);

        // The compass: nothing unknown far from the find, everything near after a pulse.
        a.teleportTo(level, 0.5, geode.getY() + 30, 0.5, 0, 0);
        long plain = unknown(PlanetCompass.forTestsMarks(a));
        helper.assertTrue(plain <= 1, "Only the next find shows by itself: " + plain);
        PlanetCompass.forTestsPulse(a);
        helper.assertTrue(unknown(PlanetCompass.forTestsMarks(a)) >= 8, "A pulse shows what is near: " + unknown(PlanetCompass.forTestsMarks(a)));
        a.teleportTo(level, site.x() + 60.5, geode.getY() + 30, site.z() + 0.5, 0, 0);
        helper.assertTrue(PlanetCompass.forTestsMarks(a).entries().stream().anyMatch(e -> e.mark() == Bearings.Mark.UNKNOWN.ordinal() && e.x() == site.x() && e.z() == site.z()), "The find not yet found is a question mark");

        for (ServerPlayer p : List.of(a, b)) {
            Underfoot.forTestsForget(server, p.getUUID());
            PlanetLife.forTestsForget(server, p.getUUID(), planet);
        }
        PlanetId id = recipe.id();
        RuntimePlanets.drop(server, id);
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(!RuntimePlanets.isOpen(id) && !RuntimePlanets.isFiling(id), "Waiting for the planet to close")).thenSucceed();
    }

    private static long unknown(PlanetCompass.Payload marks) {
        return marks.entries().stream().filter(e -> e.mark() == Bearings.Mark.UNKNOWN.ordinal()).count();
    }

    /** A hole dug in the ground holds a planet off; the ground over it doesn't. */
    @GameTest(template = "floor", timeoutTicks = 100)
    public static void aDugHoleShutsAPlanetOut(GameTestHelper helper) {
        BlockPos mid = new BlockPos(4, 3, 4);
        for (BlockPos p : BlockPos.betweenClosed(mid.offset(-2, -1, -2), mid.offset(2, 2, 2))) helper.setBlock(p, Blocks.STONE);
        helper.setBlock(mid, Blocks.AIR);
        helper.setBlock(mid.above(), Blocks.AIR);
        ServerPlayer p = TestPlayers.mock(helper);
        BlockPos in = helper.absolutePos(mid), on = helper.absolutePos(mid.above(3));
        p.teleportTo(helper.getLevel(), in.getX() + 0.5, in.getY(), in.getZ() + 0.5, 0, 0);
        helper.assertTrue(Planets.enclosed(p), "Shut in");
        p.teleportTo(helper.getLevel(), on.getX() + 0.5, on.getY(), on.getZ() + 0.5, 0, 0);
        helper.assertFalse(Planets.enclosed(p), "On top it is open");
        helper.succeed();
    }
}
