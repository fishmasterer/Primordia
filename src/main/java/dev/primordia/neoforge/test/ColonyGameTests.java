package dev.primordia.neoforge.test;

import dev.primordia.neoforge.civ.rival.CityMoments;
import dev.primordia.neoforge.voyage.VoyageMoments;
import dev.primordia.core.voyage.TerraRules;
import dev.primordia.neoforge.voyage.ColonyGovernors;
import dev.primordia.neoforge.voyage.ColonyBuilds;
import dev.primordia.neoforge.voyage.ColonyDesk;
import dev.primordia.neoforge.nest.CreatureStorage;
import dev.primordia.neoforge.civ.hero.Heroes;
import dev.primordia.neoforge.civ.hero.Duties;
import dev.primordia.core.skill.Skill;
import dev.primordia.core.civ.hero.Duty;
import dev.primordia.core.galaxy.PlanetId;
import dev.primordia.core.galaxy.PlanetRecipe;
import dev.primordia.core.galaxy.TestPlanets;
import dev.primordia.core.voyage.Climate;
import dev.primordia.core.voyage.FoodWeb;
import dev.primordia.core.voyage.Outpost;
import dev.primordia.core.voyage.TerraRules.Stage;
import dev.primordia.core.voyage.Threats;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.save.SaveFormats;
import dev.primordia.neoforge.voyage.Climates;
import dev.primordia.neoforge.voyage.ColonyLessons;
import dev.primordia.neoforge.voyage.ColonyMoods;
import dev.primordia.neoforge.voyage.ColonyThreats;
import dev.primordia.neoforge.voyage.Empires;
import dev.primordia.neoforge.voyage.KitSpot;
import dev.primordia.neoforge.voyage.Outposts;
import dev.primordia.neoforge.voyage.TerraChunks;
import dev.primordia.neoforge.voyage.UberTurrets;
import dev.primordia.neoforge.voyage.Voids;
import dev.primordia.neoforge.voyage.Voyage;
import dev.primordia.neoforge.worldgen.PlanetLevel;
import dev.primordia.neoforge.worldgen.RuntimePlanets;
import net.minecraft.core.BlockPos;
import net.minecraft.core.QuartPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Colonies, climate and food webs on planets made for the test. Each test has a planet of its own and drops it. */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class ColonyGameTests {
    private ColonyGameTests() {}

    /** As in RuntimePlanetGameTests: a planet closes on other threads while test ticks race on. */
    private static final int PATIENCE = 60000;

    private static PlanetRecipe moon(String star, long seed) {
        return TestPlanets.moon(new PlanetId("gametest-" + star, 0), seed);
    }

    private static Outpost colony(MinecraftServer server, String planet, UUID town, int x, long founded) {
        Outpost o = Outpost.found(town, planet, planet, x, 100, 0, founded);
        Voyage.Data.get(server).putOutpost(o);
        return o;
    }

    /** Land that fills this many rows. */
    private static FoodWeb.Census rows(int n) {
        Map<FoodWeb.Size, List<FoodWeb.Count>> plants = new EnumMap<>(FoodWeb.Size.class);
        for (FoodWeb.Size s : FoodWeb.Size.values()) plants.put(s, kinds(s.name(), n, FoodWeb.GROWING));
        return new FoodWeb.Census(plants, kinds("grazer", 2 * n, FoodWeb.HERD), kinds("hunter", n, FoodWeb.HERD), 0, 0);
    }

    private static List<FoodWeb.Count> kinds(String name, int n, int each) {
        List<FoodWeb.Count> out = new ArrayList<>();
        for (int i = 0; i < n; i++) out.add(new FoodWeb.Count(name + i, name + i, each));
        return out;
    }

    static BlockState[] blocks(ServerLevel level, ChunkPos at) {
        LevelChunk chunk = level.getChunk(at.x, at.z);
        BlockState[] out = new BlockState[16 * 16 * level.getHeight()];
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        int i = 0;
        for (int y = level.getMinBuildHeight(); y < level.getMaxBuildHeight(); y++)
            for (int x = 0; x < 16; x++) for (int z = 0; z < 16; z++) out[i++] = chunk.getBlockState(pos.set(at.getMinBlockX() + x, y, at.getMinBlockZ() + z));
        return out;
    }

    static int differences(BlockState[] a, BlockState[] b) {
        int n = 0;
        for (int i = 0; i < a.length; i++) if (a[i] != b[i]) n++;
        return n;
    }

    private static int count(BlockState[] in, net.minecraft.world.level.block.Block what) {
        int n = 0;
        for (BlockState s : in) if (s.is(what)) n++;
        return n;
    }

    private static String biome(ServerLevel level, ChunkPos at) {
        return level.getChunk(at.x, at.z).getNoiseBiome(QuartPos.fromBlock(at.getMiddleBlockX()), QuartPos.fromBlock(100), QuartPos.fromBlock(at.getMiddleBlockZ()))
                .unwrapKey().orElseThrow().location().toString();
    }

    private static ChunkPos ventless(MinecraftServer server, String planet, int from) {
        for (int x = from; ; x++) {
            int cx = x;
            if (Climates.vents(server, planet).stream().noneMatch(v -> v[0] >> 4 == cx && v[1] >> 4 == 30)) return new ChunkPos(x, 30);
        }
    }

    private static void forget(MinecraftServer server, PlanetRecipe recipe, Outpost... colonies) {
        for (Outpost o : colonies) Outposts.forTestsForget(server, o.town());
        Climates.forTestsForget(server, recipe.id().dimension());
        RuntimePlanets.drop(server, recipe.id());
    }

    /**
     * Sky's playtest: an Outpost block broken in creative left its colony on the books, so the planet counted it and
     * refused a new kit ("no more colonies at its level"). Now the colony goes with its block.
     */
    @GameTest(template = "floor", batch = "colonies", timeoutTicks = 200)
    public static void aBrokenOutpostFreesItsPlace(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        PlanetRecipe recipe = moon("broken", 45);
        String id = recipe.id().dimension();
        ServerLevel level = RuntimePlanets.make(server, recipe);
        UUID town = UUID.randomUUID(), other = UUID.randomUUID();
        Outpost o = colony(server, id, town, 0, 1), kept = colony(server, id, other, 300, 1);
        try {
            BlockPos at = new BlockPos(o.x(), o.y(), o.z());
            level.setBlockAndUpdate(at, Outposts.OUTPOST.get().defaultBlockState());
            helper.assertTrue(Outposts.at(server, id, at).isPresent(), "The colony stands at its block");
            level.setBlockAndUpdate(at, Blocks.AIR.defaultBlockState()); // broken in creative
            helper.assertTrue(Voyage.Data.get(server).outposts(town).isEmpty(), "Its colony went with it");
            helper.assertTrue(Voyage.Data.get(server).outposts(other).size() == 1, "Another team's colony on the planet stays");
            helper.assertTrue(Voyage.Data.get(server).allOutposts().stream().filter(x -> x.dim().equals(id)).count() == 1,
                    "So the planet counts one colony, and has room for a new kit");
        } finally {
            forget(server, recipe, o, kept);
        }
        helper.succeed();
    }

    /** A hero governs a colony as they would a city: more spice, one place at a time, and free again when it is gone, whoever comes to stand there after. */
    @GameTest(template = "floor", batch = "colony_governor", timeoutTicks = 200)
    public static void aHeroGovernsAColony(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        var p = TestPlayers.mock(helper);
        TownGameTests.chief(helper, p);
        var town = HeroGameTests.town(helper, p, "Homeport");
        p.moveTo(town.hall().x() + 3, town.hall().y(), town.hall().z() + 3);
        PlanetRecipe recipe = moon("governed", 46);
        String id = recipe.id().dimension();
        RuntimePlanets.make(server, recipe);
        Outpost o = colony(server, id, town.id(), 0, 1), second = null;
        try {
            var heroes = new java.util.ArrayList<UUID>();
            for (int i = 0; i < 2; i++) {
                var c = HeroGameTests.companion(helper, p);
                c.moveTo(p.position());
                helper.assertTrue(Heroes.name(p, c), "A hero");
                Heroes.forTestsPut(server, Heroes.get(server, c.getUUID()).orElseThrow().withSkill(Skill.PROVIDING, 300));
                heroes.add(c.getUUID());
            }
            UUID place = ColonyGovernors.place(o), one = heroes.get(0), two = heroes.get(1);
            String there = Duty.of(Duty.Kind.GOVERN, place).asked();
            int before = Outposts.forTestsSpice(server, o);
            helper.assertTrue(before > 0, "It makes spice: " + before);
            helper.assertTrue(Duties.give(p, one, there), "They govern the colony");
            helper.assertTrue(Heroes.governorOf(server, town, place).orElseThrow().id().equals(one) && CreatureStorage.get(server).stored(p.getUUID(), one).isPresent(), "and are away there");
            helper.assertTrue(Outposts.forTestsSpice(server, o) == before + Math.max(1, (int) (before * 0.15)), "It makes more: " + before + " to " + Outposts.forTestsSpice(server, o));
            helper.assertTrue(ColonyDesk.screen(p, o).getCompound("Governor").getInt("Income") == 15, "Its screen says so");
            Heroes.forTestsStep(p);
            helper.assertTrue(Heroes.governorOf(server, town, place).isPresent(), "They stay");

            helper.assertTrue(Duties.give(p, two, there) && Heroes.governorOf(server, town, place).orElseThrow().id().equals(two)
                    && Heroes.get(server, one).orElseThrow().duty().equals(Duty.NONE), "Another takes over, and the first is free");
            Outposts.forTestsForget(server, town.id());
            helper.assertTrue(Heroes.get(server, two).orElseThrow().duty().equals(Duty.NONE), "The colony is gone, and they are free");
            second = colony(server, id, town.id(), 40, 1);
            helper.assertTrue(second.key().equals(o.key()) && !ColonyGovernors.place(second).equals(place) && Heroes.governorOf(server, town, ColonyGovernors.place(second)).isEmpty(), "A new one of the same number has nobody");
        } finally {
            forget(server, recipe, o);
        }
        helper.succeed();
    }

    /** A colony's mood: it starts in the middle, moves only while someone of its town is on, halves what it makes when Angry, and goes with the colony. */
    @GameTest(template = "floor", batch = "colony_mood", timeoutTicks = 200)
    public static void aColonyHasAMood(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        var p = TestPlayers.mock(helper);
        TownGameTests.chief(helper, p);
        var town = HeroGameTests.town(helper, p, "Moodport");
        PlanetRecipe recipe = moon("mood", 47);
        String id = recipe.id().dimension();
        RuntimePlanets.make(server, recipe);
        var plots = dev.primordia.core.civ.CityPlan.plots(dev.primordia.core.voyage.ColonyRules.RINGS);
        var hall = plots.stream().filter(x -> !x.neighbours(dev.primordia.core.voyage.ColonyRules.RINGS).isEmpty()).findFirst().orElseThrow();
        var works = hall.neighbours(dev.primordia.core.voyage.ColonyRules.RINGS).get(0);
        Outpost o = colony(server, id, town.id(), 0, 1), away = colony(server, id, UUID.randomUUID(), 300, 2);
        try {
            for (Outpost x : List.of(o, away)) {
                Outposts.add(server, x, new dev.primordia.core.civ.TownBuilding.Placed(dev.primordia.core.civ.TownBuilding.TEMPLE, hall, UUID.randomUUID(), true));
                Outposts.add(server, x, new dev.primordia.core.civ.TownBuilding.Placed(dev.primordia.core.civ.TownBuilding.WORKSHOP, works, UUID.randomUUID(), true));
            }
            o = Voyage.Data.get(server).outposts(town.id()).get(o.key());
            helper.assertTrue(ColonyMoods.of(server, o) == 50, "It starts in the middle");
            int content = Outposts.forTestsSpice(server, o);
            helper.assertTrue(content > 1, "It makes spice: " + content);
            for (int i = 0; i < 2; i++) for (Outpost x : List.of(o, away)) Outposts.forTestsDawn(server, x, 1);
            helper.assertTrue(ColonyMoods.of(server, o) == 49, "A Works beside its Hall sours it: " + ColonyMoods.of(server, o));
            CompoundTag screen = ColonyDesk.screen(p, o);
            helper.assertTrue(screen.getDouble("Mood") == 49 && screen.getDouble("MoodHeads") == 49 && screen.getList("MoodRows", Tag.TAG_COMPOUND).size() == 3, "Its screen says so and why");
            ColonyMoods.forTestsSet(server, o, 10);
            helper.assertTrue(Outposts.forTestsSpice(server, o) == Math.round(content / 2f), "Angry, it makes half: " + Outposts.forTestsSpice(server, o) + " of " + content);
            ColonyMoods.forTestsSet(server, away, 10);
            Outposts.forTestsDawn(server, away, 1);
            helper.assertTrue(ColonyMoods.of(server, away) == 10, "One whose town is away stays as it is");
            ColonyMoods.forTestsSet(server, o, 50);
            int own = Outposts.forTestsSpice(server, o);
            // Its star was just won by war: half for three days, or until four soldiers are posted there.
            long today = dev.primordia.neoforge.clock.WorldClock.day(server);
            dev.primordia.neoforge.voyage.StarWars.forTestsWon(server, town.id(), -1, today);
            helper.assertTrue(Outposts.forTestsSpice(server, o) == (own + 1) / 2 && ColonyDesk.screen(p, o).getInt("Unrest") == 3, "Newly won it makes half: " + Outposts.forTestsSpice(server, o) + " of " + own);
            var guards = new dev.primordia.core.civ.war.Roster(List.of(dev.primordia.core.civ.war.Squad.trained(UUID.randomUUID(), dev.primordia.core.civ.war.Squad.Rank.GUARD, java.util.Optional.empty(), 4,
                    town.id(), dev.primordia.core.claim.Claimant.team(town.id()))));
            dev.primordia.neoforge.civ.war.ColonyPosts.forTestsPut(server, o, guards, 0);
            helper.assertTrue(Outposts.forTestsSpice(server, o) == own && ColonyDesk.screen(p, o).getInt("Unrest") == 0, "With four soldiers there it makes all of it");
            dev.primordia.neoforge.civ.war.ColonyPosts.forTestsPut(server, o, dev.primordia.core.civ.war.Roster.NONE, 0);
            dev.primordia.neoforge.voyage.StarWars.forTestsWon(server, town.id(), -1, today - 3);
            helper.assertTrue(Outposts.forTestsSpice(server, o) == own, "And after three days it does anyway");
            ColonyMoods.forTestsOld(server, o, 80);
            helper.assertTrue(Outposts.forTestsSpice(server, o) == 80, "An old colony goes on as it was");
            Outposts.forTestsDawn(server, o, 1);
            helper.assertTrue(Outposts.forTestsSpice(server, o) == 80, "The first dawn only tells its town: " + Outposts.forTestsSpice(server, o));
            helper.assertTrue(ColonyDesk.screen(p, o).getInt("FallsTo") == own, "Its screen says where it is going");
            Outposts.forTestsDawn(server, o, 1);
            helper.assertTrue(Outposts.forTestsSpice(server, o) == 72, "and loses a tenth a dawn: " + Outposts.forTestsSpice(server, o));
            for (int i = 0; i < 10; i++) Outposts.forTestsDawn(server, o, 1);
            helper.assertTrue(Outposts.forTestsSpice(server, o) == own, "until it makes what others do: " + Outposts.forTestsSpice(server, o) + ", " + own);
            Outposts.forTestsForget(server, town.id());
            helper.assertTrue(ColonyMoods.of(server, o) == 50, "Its mood goes with it");
        } finally {
            forget(server, recipe, o, away);
        }
        helper.succeed();
    }

    /** What a colony asks of its founders is said once, when it first matters, and so is what came of it. */
    @GameTest(template = "floor", batch = "colony_lessons", timeoutTicks = 200)
    public static void aColonyTeachesAsItGrows(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        var p = TestPlayers.mock(helper);
        TownGameTests.chief(helper, p);
        var town = HeroGameTests.town(helper, p, "Lessonport");
        PlanetRecipe recipe = moon("lessons", 49);
        String id = recipe.id().dimension();
        RuntimePlanets.make(server, recipe);
        var rings = dev.primordia.core.voyage.ColonyRules.RINGS;
        var plots = dev.primordia.core.civ.CityPlan.plots(rings);
        var works = plots.stream().filter(x -> !x.neighbours(rings).isEmpty()).findFirst().orElseThrow();
        var beside = works.neighbours(rings).get(0);
        var towers = plots.stream().filter(x -> !x.equals(works) && !works.neighbours(rings).contains(x)).limit(2).toList();
        int[] vent = Climates.vents(server, id).get(0);
        Outpost o = Outpost.found(town.id(), id, id, vent[0], 100, vent[1], 1);
        Voyage.Data.get(server).putOutpost(o);
        var W = dev.primordia.core.civ.TownBuilding.WORKSHOP;
        try {
            java.util.function.Supplier<Outpost> now = () -> Voyage.Data.get(server).outposts(town.id()).get(o.key());
            java.util.function.BiPredicate<ColonyLessons.Lesson, Boolean> knows = (l, done) -> ColonyLessons.forTestsKnows(p, l, done);
            Outposts.add(server, o, new dev.primordia.core.civ.TownBuilding.Placed(W, works, UUID.randomUUID(), true));
            ColonyLessons.forTestsBuilt(server, now.get());
            helper.assertTrue(!knows.test(ColonyLessons.Lesson.HOUSES, true), "Nothing came of what they weren't told");
            ColonyLessons.forTestsPlanned(p, now.get(), W);
            helper.assertTrue(knows.test(ColonyLessons.Lesson.HOUSES, false) && !knows.test(ColonyLessons.Lesson.HOUSES, true), "A Workshop on a vent: put a House beside it");
            Outposts.add(server, now.get(), new dev.primordia.core.civ.TownBuilding.Placed(dev.primordia.core.civ.TownBuilding.HOUSE, beside, UUID.randomUUID(), true));
            ColonyLessons.forTestsBuilt(server, now.get());
            helper.assertTrue(knows.test(ColonyLessons.Lesson.HOUSES, true), "The House stands: they hear what it makes");

            ColonyLessons.forTestsSoldAgain(p, town.id(), 0);
            helper.assertTrue(!knows.test(ColonyLessons.Lesson.ROUTE, false), "Not for spice that post no longer buys");
            ColonyLessons.forTestsSoldAgain(p, town.id(), 100);
            helper.assertTrue(knows.test(ColonyLessons.Lesson.ROUTE, false), "Spice sold by hand again: a route can do it");

            Climates.forTestsCensus(server, now.get(), FoodWeb.Census.NONE);
            helper.assertTrue(!knows.test(ColonyLessons.Lesson.WORLD, false), "The first count is what was there");
            Climates.forTestsCensus(server, now.get(), rows(1));
            helper.assertTrue(knows.test(ColonyLessons.Lesson.WORLD, false), "A row filled: what Settled gives");

            Climates.forTestsStrike(server, now.get(), dev.primordia.core.voyage.Threats.Kind.RAID);
            if (ColonyThreats.forTestsWaiting(now.get())) ColonyThreats.forTestsLate(server, now.get());
            helper.assertTrue(knows.test(ColonyLessons.Lesson.QUIET, false) && !knows.test(ColonyLessons.Lesson.QUIET, true), "A raid is over: what would keep the colony safe");
            for (var x : towers) {
                helper.assertTrue(!knows.test(ColonyLessons.Lesson.QUIET, true), "One Watchtower isn't enough");
                Outposts.add(server, now.get(), new dev.primordia.core.civ.TownBuilding.Placed(dev.primordia.core.civ.TownBuilding.WATCHTOWER, x, UUID.randomUUID(), true));
                ColonyLessons.forTestsBuilt(server, now.get());
            }
            helper.assertTrue(knows.test(ColonyLessons.Lesson.QUIET, true), "Two are, and they hear it");
        } finally {
            forget(server, recipe, o);
        }
        helper.succeed();
    }

    /** The space stage's moments go to who is there and nobody else, once each, and only when what they are of is done. */
    @GameTest(template = "floor", batch = "voyage_moments", timeoutTicks = 200)
    public static void whoIsThereIsToldOfAMoment(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        PlanetRecipe recipe = moon("moments", 48);
        ServerLevel level = RuntimePlanets.make(server, recipe);
        String id = recipe.id().dimension();
        var p = TestPlayers.mock(helper);
        var stranger = TestPlayers.mock(helper);
        TownGameTests.chief(helper, p);
        var town = HeroGameTests.town(helper, p, "Momentum");
        Outpost o = colony(server, id, town.id(), 0, 1), theirs = colony(server, id, UUID.randomUUID(), 300, 2);
        try {
            Climates.forTestsSet(server, id, 50, 50, 1);
            helper.assertTrue(VoyageMoments.forTestsSent(p).isEmpty(), "Not to a member who is at home");
            p.teleportTo(level, 5, 100, 5, 0, 0);
            stranger.teleportTo(level, 5, 100, 5, 0, 0);
            Climates.forTestsSet(server, id, 50, 50, 3);
            var sent = VoyageMoments.forTestsSent(p);
            helper.assertTrue(Climates.stage(server, id) == TerraRules.Stage.LIVING && sent.size() == 1, "One, of a planet that is Living by then: " + sent);
            helper.assertTrue(sent.get(0).first() && sent.get(0).level() == 3 && sent.get(0).at().getX() == o.x(), "The town's first, at its own colony: " + sent);
            helper.assertTrue(CityMoments.forTestsOffered(p) && !CityMoments.forTestsOffered(stranger) && VoyageMoments.forTestsSent(stranger).isEmpty(), "Nobody outside the town");
            CityMoments.watches(p, true);
            helper.assertTrue(CityMoments.safe(p), "Nothing hurts one who watches");
            CityMoments.watches(p, false);
            Climates.forTestsSet(server, id, 50, 50, 3);
            helper.assertTrue(VoyageMoments.forTestsSent(p).size() == 1, "Once");
            helper.succeed();
        } finally {
            for (var q : List.of(p, stranger)) q.teleportTo(helper.getLevel(), q.getX(), 2, q.getZ(), 0, 0);
            forget(server, recipe, o, theirs);
        }
    }

    /**
     * Sky's playtest: a Claim Post could be planted anywhere on a planet and claimed an ore cave, and the Atlas
     * surveyed and mapped there too. They belong to the town's home world. And an empire's envoy is spoken to, not
     * befriended.
     */
    @GameTest(template = "floor", batch = "colonies", timeoutTicks = 200)
    public static void homeWorldToolsStayHome(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        PlanetRecipe recipe = moon("home-tools", 46);
        ServerLevel level = RuntimePlanets.make(server, recipe);
        net.minecraft.server.level.ServerPlayer p = TestPlayers.mock(helper);
        TownGameTests.chief(helper, p);
        dev.primordia.neoforge.stage.Stages.completeCurrent(p);
        var town = dev.primordia.neoforge.civ.Towns.found(p, TownGameTests.hall(helper, p), "Homebound").orElseThrow();
        String planet = recipe.id().dimension();
        Outpost own = colony(server, planet, town.id(), 0, 1), theirs = colony(server, planet, UUID.randomUUID(), 300, 1);
        try {
            var pins = dev.primordia.neoforge.voyage.Pins.all(p);
            helper.assertTrue(dev.primordia.core.galaxy.GlobePin.unpack(pins.getIntArray(planet)).size() == 1, "Their own outpost is pinned on the planet's globe, and no other town's");
            helper.assertTrue(dev.primordia.core.galaxy.GlobePin.unpack(pins.getIntArray(dev.primordia.core.galaxy.SystemLayout.HOME)).stream()
                    .anyMatch(k -> k.kind() == dev.primordia.core.galaxy.GlobePin.Kind.TOWN) || !town.hall().dim().equals("minecraft:overworld")
                    || Math.max(Math.abs(town.hall().x() - server.overworld().getSharedSpawnPos().getX()), Math.abs(town.hall().z() - server.overworld().getSharedSpawnPos().getZ())) > dev.primordia.core.galaxy.SystemLayout.HOME_HALF,
                    "Their town is pinned at home where the globe reaches it");
            BlockPos at = new BlockPos(8, 200, 8);
            for (BlockPos b : BlockPos.betweenClosed(at.offset(-4, -12, -4), at.offset(4, -1, 4))) level.setBlockAndUpdate(b, Blocks.IRON_ORE.defaultBlockState());
            level.setBlockAndUpdate(at, Blocks.AIR.defaultBlockState());
            int before = dev.primordia.neoforge.civ.TownSavedData.get(server).posts(town.id()).size();
            helper.assertTrue(dev.primordia.neoforge.civ.ClaimPosts.place(p, level, at).isEmpty(), "No Claim Post on a planet, even over ore");
            helper.assertTrue(dev.primordia.neoforge.civ.TownSavedData.get(server).posts(town.id()).size() == before, "And none was saved");
            p.teleportTo(level, at.getX() + 0.5, at.getY(), at.getZ() + 0.5, 0, 0);
            helper.assertTrue(dev.primordia.neoforge.civ.rival.Atlas.survey(p).isEmpty(), "The Atlas surveys nothing on a planet");
            helper.assertTrue(dev.primordia.neoforge.civ.rival.RivalCityData.get(server).nodes(town.id()).stream().noneMatch(n -> n.dim().equals(recipe.id().dimension())),
                    "And marks no node there");

            var envoy = Primordia.CREATURE.get().create(helper.getLevel());
            envoy.setGenome(NestWorkGameTests.worker(UUID.randomUUID()));
            envoy.getPersistentData().putString("PrimordiaEnvoy", recipe.id().dimension());
            var wild = Primordia.CREATURE.get().create(helper.getLevel());
            helper.assertTrue(dev.primordia.neoforge.social.ImpressEncounter.spokenTo(envoy) && !dev.primordia.neoforge.social.ImpressEncounter.spokenTo(wild),
                    "An envoy is spoken to; a wild creature can be befriended");
            helper.assertTrue(envoy.impress().greet(envoy, p) == dev.primordia.neoforge.social.ImpressEncounter.Opening.REFUSED, "Greeting an envoy starts no encounter");
        } finally {
            p.teleportTo(helper.getLevel(), p.getX(), 2, p.getZ(), 0, 0);
            forget(server, recipe, own, theirs);
        }
        helper.succeed();
    }

    /** A kit in the hand shows where its colony would stand and why it can't, and used on nothing near founds it right there. */
    @GameTest(template = "floor", batch = "colonies", timeoutTicks = 200)
    public static void aKitFoundsWhereItsLightStands(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        PlanetRecipe recipe = moon("kit-spot", 49);
        ServerLevel level = RuntimePlanets.make(server, recipe);
        net.minecraft.server.level.ServerPlayer p = TestPlayers.mock(helper);
        TownGameTests.chief(helper, p);
        dev.primordia.neoforge.stage.Stages.completeCurrent(p);
        var town = dev.primordia.neoforge.civ.Towns.found(p, TownGameTests.hall(helper, p), "Spotton").orElseThrow();
        dev.primordia.neoforge.stage.Stages.completeCurrent(p); // Civilization, which gives the tools of the next
        helper.assertTrue(KitSpot.word(p).isEmpty(), "At home there is nothing to say");
        BlockPos core = new BlockPos(8, 200, 8);
        try {
            for (BlockPos b : BlockPos.betweenClosed(core.offset(-12, -1, -12), core.offset(12, -1, 12))) level.setBlock(b, Blocks.DIRT.defaultBlockState(), 18);
            p.teleportTo(level, core.getX() + 0.5, core.getY(), core.getZ() + 0.5, 0, 0);
            BlockPos spot = KitSpot.of(p).orElseThrow();
            helper.assertTrue(spot.equals(core.offset(0, 0, 6)), "Looking ahead it is on the ground there: " + spot);
            var word = KitSpot.word(p).orElseThrow();
            helper.assertTrue(word.no().isEmpty() && word.first(), "It can stand there, and is the first: " + word);
            var vents = Climates.vents(server, recipe.id().dimension());
            helper.assertTrue(word.vents() == !vents.isEmpty() && word.vent() == dev.primordia.core.voyage.Vents.reaches(vents, spot.getX(), spot.getZ()), "It knows of the vents: " + word);
            for (int y = 0; y < 3; y++) level.setBlockAndUpdate(core.offset(0, y, 4), Blocks.STONE.defaultBlockState());
            helper.assertTrue(KitSpot.of(p).filter(b -> b.getX() == core.getX() && b.getZ() == core.getZ() + 3).isPresent(), "A block looked at takes it beside its face");
            for (int y = 0; y < 3; y++) level.setBlockAndUpdate(core.offset(0, y, 4), Blocks.AIR.defaultBlockState());
            var hand = net.minecraft.world.InteractionHand.MAIN_HAND;
            var kit = new net.minecraft.world.item.ItemStack(Outposts.KIT.get());
            p.setItemInHand(hand, kit);
            helper.assertTrue(kit.use(level, p, hand).getResult().consumesAction() && kit.isEmpty(), "Used, the kit is gone");
            helper.assertTrue(level.getBlockState(spot).is(Outposts.OUTPOST.get()) && Voyage.Data.get(server).outposts(town.id()).size() == 1, "and the colony stands where its light was");
            var second = new net.minecraft.world.item.ItemStack(Outposts.KIT.get());
            p.setItemInHand(hand, second);
            helper.assertTrue(!KitSpot.word(p).orElseThrow().no().isEmpty() && !KitSpot.word(p).orElseThrow().first(), "Beside it no other can stand");
            helper.assertTrue(!second.use(level, p, hand).getResult().consumesAction() && second.getCount() == 1, "and the kit is kept");
        } finally {
            Outposts.forTestsForget(server, town.id());
            forget(server, recipe);
        }
        helper.succeed();
    }

    /** The page of what to build names each kind's best plot, and its button has the colonists raise it exactly there, once it can be paid for. */
    @GameTest(template = "floor", batch = "colonies", timeoutTicks = 200)
    public static void aColonyBuildsFromItsPage(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        PlanetRecipe recipe = moon("builds", 47);
        String id = recipe.id().dimension();
        ServerLevel level = RuntimePlanets.make(server, recipe);
        net.minecraft.server.level.ServerPlayer p = TestPlayers.mock(helper);
        TownGameTests.chief(helper, p);
        dev.primordia.neoforge.stage.Stages.completeCurrent(p);
        var town = dev.primordia.neoforge.civ.Towns.found(p, TownGameTests.hall(helper, p), "Buildton").orElseThrow();
        var towns = dev.primordia.neoforge.civ.TownSavedData.get(server);
        BlockPos core = new BlockPos(8, 200, 8);
        Outpost o = Outpost.found(town.id(), id, id, core.getX(), core.getY(), core.getZ(), 1);
        Voyage.Data.get(server).putOutpost(o);
        try {
            for (BlockPos b : BlockPos.betweenClosed(core.offset(-32, -1, -32), core.offset(32, -1, 32))) level.setBlock(b, Blocks.DIRT.defaultBlockState(), 18);
            level.setBlockAndUpdate(core, Outposts.OUTPOST.get().defaultBlockState());
            p.teleportTo(level, core.getX() + 1.5, core.getY(), core.getZ() + 0.5, 0, 0);
            helper.assertTrue(!ColonyDesk.act(p, core, "raise", "watchtower"), "Nothing is built that can't be paid for");
            helper.assertTrue(Voyage.Data.get(server).outposts(town.id()).get(o.key()).buildings().isEmpty(), "nor planned");
            towns.putLedger(town.id(), towns.ledger(town.id()).takeIn(dev.primordia.core.sim.Resource.MATERIALS, 400, 0));
            dev.primordia.neoforge.money.Money.earn(p, 5000, dev.primordia.core.money.MoneyRules.BUILDING);
            var page = ColonyBuilds.forTests(p, o);
            var all = page.getList("Choices", net.minecraft.nbt.Tag.TAG_COMPOUND);
            helper.assertTrue(all.size() == ColonyBuilds.KINDS.size(), "Every kind is on the page");
            net.minecraft.nbt.CompoundTag tower = null;
            for (int i = 0; i < all.size(); i++) {
                helper.assertTrue(all.getCompound(i).contains("Origin"), "Flat ground has a plot for a " + all.getCompound(i).getString("Kind"));
                if (all.getCompound(i).getString("Kind").equals("watchtower")) tower = all.getCompound(i);
            }
            helper.assertTrue(tower.getBoolean("Affords") && tower.getInt("Defence") == page.getInt("Defence") + 1, "A Watchtower adds 1 defence: " + tower);
            helper.assertTrue(!ColonyDesk.act(p, core, "raise", "nothing"), "Only what is on the page can be built");
            helper.assertTrue(ColonyDesk.act(p, core, "raise", "watchtower"), "It is built from the page");
            Outpost now = Voyage.Data.get(server).outposts(town.id()).get(o.key());
            helper.assertTrue(now.buildings().size() == 1 && now.buildings().get(0).kind() == dev.primordia.core.civ.TownBuilding.WATCHTOWER, "One Watchtower is planned: " + now.buildings());
            var order = dev.primordia.neoforge.work.WorkData.get(server).board().get(now.buildings().get(0).order()).orElseThrow();
            BlockPos seen = BlockPos.of(tower.getLong("Origin"));
            helper.assertTrue(order.x() == seen.getX() && order.y() == seen.getY() && order.z() == seen.getZ() && order.turns() == tower.getInt("Turns"), "It goes where the page showed it: " + seen + " but " + order);
            FirstSpaceScene.build(p); // what the pictures of a colony are taken of
            FirstSpaceScene.build(p);
            helper.assertTrue(FirstSpaceScene.stands(p), "A colony for the pictures stands: " + Voyage.Data.get(server).outposts(town.id()).get(o.key()).buildings());
            Outposts.forTestsForget(server, town.id());
        } finally {
            forget(server, recipe, o);
        }
        helper.succeed();
    }

    /** An old colony's Works becomes a House for nothing, once for each it had, by the leader's word alone. */
    @GameTest(template = "floor", batch = "colonies", timeoutTicks = 200)
    public static void anOldColonySwapsAWorksForAHouse(GameTestHelper helper) {
        var H = dev.primordia.core.civ.TownBuilding.HOUSE;
        var W = dev.primordia.core.civ.TownBuilding.WORKSHOP;
        MinecraftServer server = helper.getLevel().getServer();
        PlanetRecipe recipe = moon("swap", 48);
        String id = recipe.id().dimension();
        ServerLevel level = RuntimePlanets.make(server, recipe);
        net.minecraft.server.level.ServerPlayer p = TestPlayers.mock(helper), other = TestPlayers.mock(helper);
        TownGameTests.chief(helper, p);
        dev.primordia.neoforge.stage.Stages.completeCurrent(p);
        var town = dev.primordia.neoforge.civ.Towns.found(p, TownGameTests.hall(helper, p), "Swapton").orElseThrow();
        var towns = dev.primordia.neoforge.civ.TownSavedData.get(server);
        BlockPos core = new BlockPos(8, 200, 8);
        Outpost o = Outpost.found(town.id(), id, id, core.getX(), core.getY(), core.getZ(), 1);
        Voyage.Data.get(server).putOutpost(o);
        try {
            for (BlockPos b : BlockPos.betweenClosed(core.offset(-32, -1, -32), core.offset(32, -1, 32))) level.setBlock(b, Blocks.DIRT.defaultBlockState(), 18);
            level.setBlockAndUpdate(core, Outposts.OUTPOST.get().defaultBlockState());
            for (var x : List.of(p, other)) x.teleportTo(level, core.getX() + 1.5, core.getY(), core.getZ() + 0.5, 0, 0);
            towns.putLedger(town.id(), towns.ledger(town.id()).takeIn(dev.primordia.core.sim.Resource.MATERIALS, 200, 0));
            dev.primordia.neoforge.money.Money.earn(p, 5000, dev.primordia.core.money.MoneyRules.BUILDING);
            BlockPos plot = core.offset(14, 0, 7);
            var order = Outposts.place(p, level, o, W, plot).orElseThrow();
            var bp = dev.primordia.neoforge.work.Blueprints.get(order.blueprint()).orElseThrow();
            for (var s : dev.primordia.neoforge.work.Building.steps(bp, order.turns())) if (!s.isAir())
                dev.primordia.neoforge.work.Building.stateOf(s.block()).ifPresent(b -> level.setBlock(dev.primordia.neoforge.work.Building.posOf(order, s), b, 18));
            Outposts.forTestsFinish(server, o);
            Outpost now = Voyage.Data.get(server).outposts(town.id()).get(o.key());
            var at = now.buildings().get(0).plot();
            String key = at.minX() + "," + at.minZ();
            helper.assertTrue(!ColonyDesk.act(p, core, "swap", key), "A new colony has no free swap");
            ColonyMoods.forTestsOld(server, now, 80);
            helper.assertTrue(!ColonyDesk.act(other, core, "swap", key), "It is the leader's to say");
            helper.assertTrue(!ColonyDesk.act(p, core, "swap", "0,0"), "and only of a Works");
            long materials = towns.ledger(town.id()).amount(dev.primordia.core.sim.Resource.MATERIALS), money = dev.primordia.neoforge.money.Money.balance(p);
            helper.assertTrue(ColonyDesk.act(p, core, "swap", key), "The leader swaps it");
            now = Voyage.Data.get(server).outposts(town.id()).get(o.key());
            helper.assertTrue(now.buildings().size() == 1 && now.buildings().get(0).kind() == H && !now.buildings().get(0).done() && now.buildings().get(0).plot().equals(at), "A House is planned on its plot: " + now.buildings());
            helper.assertTrue(towns.ledger(town.id()).amount(dev.primordia.core.sim.Resource.MATERIALS) == materials && dev.primordia.neoforge.money.Money.balance(p) == money, "for nothing");
            int left = 0;
            for (var s : dev.primordia.neoforge.work.Building.steps(bp, order.turns())) if (!s.isAir() && !level.getBlockState(dev.primordia.neoforge.work.Building.posOf(order, s)).isAir()) left++;
            helper.assertTrue(left == 0, "The Works is down: " + left + " blocks left");
            helper.assertTrue(dev.primordia.neoforge.work.WorkData.get(server).board().get(now.buildings().get(0).order()).filter(w -> w.status().open()).isPresent(), "and the colonists have the House to raise");
            helper.assertTrue(ColonyDesk.screen(p, now).getInt("Swaps") == 0, "It had one Works, so one swap");
            Outposts.forTestsForget(server, town.id());
        } finally {
            forget(server, recipe, o);
        }
        helper.succeed();
    }

    /** A House built by hand on a colony's plot counts as the colony's, takes one of its places, and can be copied for the next ones. */
    @GameTest(template = "floor", batch = "colonies", timeoutTicks = 200)
    public static void aHouseBuiltByHandCountsAtAColony(GameTestHelper helper) {
        var H = dev.primordia.core.civ.TownBuilding.HOUSE;
        var barracks = dev.primordia.core.civ.TownBuilding.BARRACKS;
        MinecraftServer server = helper.getLevel().getServer();
        PlanetRecipe recipe = moon("hand-built", 47);
        String id = recipe.id().dimension();
        ServerLevel level = RuntimePlanets.make(server, recipe);
        net.minecraft.server.level.ServerPlayer p = TestPlayers.mock(helper);
        TownGameTests.chief(helper, p);
        dev.primordia.neoforge.stage.Stages.completeCurrent(p);
        var town = dev.primordia.neoforge.civ.Towns.found(p, TownGameTests.hall(helper, p), "Farhand").orElseThrow();
        var towns = dev.primordia.neoforge.civ.TownSavedData.get(server);
        BlockPos core = new BlockPos(8, 200, 8);
        Outpost o = Outpost.found(town.id(), id, id, core.getX(), core.getY(), core.getZ(), 1);
        Voyage.Data.get(server).putOutpost(o);
        try {
            for (BlockPos b : BlockPos.betweenClosed(core.offset(-32, -1, -32), core.offset(32, -1, 32))) level.setBlock(b, Blocks.DIRT.defaultBlockState(), 18);
            level.setBlockAndUpdate(core, Outposts.OUTPOST.get().defaultBlockState());
            p.teleportTo(level, core.getX() + 1.5, core.getY(), core.getZ() + 0.5, 0, 0);
            BlockPos plot = core.offset(14, 0, 7);
            helper.assertTrue(dev.primordia.neoforge.civ.TownBuildings.plotAt(core, plot, dev.primordia.core.voyage.ColonyRules.RINGS).isPresent(), "It is a plot");
            for (BlockPos b : BlockPos.betweenClosed(plot.offset(-2, 0, -2), plot.offset(2, 3, 2)))
                if (Math.abs(b.getX() - plot.getX()) == 2 || Math.abs(b.getZ() - plot.getZ()) == 2 || b.getY() == plot.getY() + 3)
                    level.setBlockAndUpdate(b, Blocks.BRICKS.defaultBlockState());
            BlockPos foot = plot.offset(0, 0, 1), door = plot.offset(0, 0, -2);
            level.setBlockAndUpdate(foot, Blocks.RED_BED.defaultBlockState());
            level.setBlockAndUpdate(foot.north(), Blocks.RED_BED.defaultBlockState().setValue(net.minecraft.world.level.block.BedBlock.PART, net.minecraft.world.level.block.state.properties.BedPart.HEAD));
            var counted = dev.primordia.neoforge.civ.HandBuilts.Result.COUNTED;
            var refused = dev.primordia.neoforge.civ.HandBuilts.Result.REFUSED;
            var notHere = dev.primordia.neoforge.civ.HandBuilts.Result.NOT_HERE;
            helper.assertTrue(dev.primordia.neoforge.civ.HandBuilts.count(p, level, H, foot) == refused, "No door, no House");
            level.setBlockAndUpdate(door, Blocks.OAK_DOOR.defaultBlockState());
            level.setBlockAndUpdate(door.above(), Blocks.OAK_DOOR.defaultBlockState().setValue(net.minecraft.world.level.block.DoorBlock.HALF, net.minecraft.world.level.block.state.properties.DoubleBlockHalf.UPPER));
            level.setBlockAndUpdate(plot, Blocks.SMITHING_TABLE.defaultBlockState());
            helper.assertTrue(dev.primordia.neoforge.civ.HandBuilts.count(p, level, barracks, plot) == notHere, "A Barracks has no use at a colony, so its table is furniture");
            level.setBlockAndUpdate(plot, Blocks.RED_BED.defaultBlockState().setValue(net.minecraft.world.level.block.BedBlock.PART, net.minecraft.world.level.block.state.properties.BedPart.HEAD));

            // A full colony takes no more, by hand or not.
            var full = new ArrayList<dev.primordia.core.civ.TownBuilding.Placed>();
            var free = dev.primordia.neoforge.civ.TownBuildings.plotAt(core, plot, dev.primordia.core.voyage.ColonyRules.RINGS).orElseThrow();
            for (var q : free.neighbours(dev.primordia.core.voyage.ColonyRules.RINGS)) full.add(new dev.primordia.core.civ.TownBuilding.Placed(H, q, UUID.randomUUID(), true));
            while (full.size() < Stage.BARREN.buildings) full.add(full.get(0));
            Voyage.Data.get(server).putOutpost(o.withBuildings(full));
            helper.assertTrue(dev.primordia.neoforge.civ.HandBuilts.count(p, level, H, foot) == refused, "A Barren planet's colony has room for only so many");
            Voyage.Data.get(server).putOutpost(o);

            long materials = towns.ledger(town.id()).amount(dev.primordia.core.sim.Resource.MATERIALS);
            helper.assertTrue(dev.primordia.neoforge.civ.HandBuilts.count(p, level, H, foot) == counted, "With a door and room it counts");
            helper.assertTrue(towns.ledger(town.id()).amount(dev.primordia.core.sim.Resource.MATERIALS) == materials, "Its blocks are its materials");
            helper.assertTrue(towns.buildings(town.id()).isEmpty(), "It is the colony's, not the home town's");
            Outposts.forTestsTick(server);
            Outpost now = Voyage.Data.get(server).outposts(town.id()).get(o.key());
            helper.assertTrue(now.count(H) == 1, "And stands finished: " + now.buildings());
            helper.assertTrue(dev.primordia.neoforge.civ.HandBuilts.count(p, level, H, foot) == notHere, "A plot counts once");

            // Copied from the colony's plot, it is what the colonists raise next.
            p.teleportTo(level, plot.getX() + 0.5, plot.getY(), plot.getZ() + 0.5, 0, 0);
            var plan = dev.primordia.neoforge.civ.OwnPlans.copy(p, H);
            helper.assertTrue(plan.isPresent(), "A building on a colony's plot can be copied");
            towns.putLedger(town.id(), towns.ledger(town.id()).takeIn(dev.primordia.core.sim.Resource.MATERIALS, H.materials, 0));
            BlockPos next = core.offset(-14, 0, 7);
            var order = dev.primordia.neoforge.civ.TownBuildings.place(p, level, H, next);
            helper.assertTrue(order.isPresent() && order.get().blueprint().equals(plan.get().id()), "The next House is raised to it: " + order.map(w -> w.blueprint()));
            helper.assertTrue(dev.primordia.neoforge.tribe.TribeHuts.hutBlocks(order.get()).stream().allMatch(b -> Math.abs(b.getX() - next.getX()) <= 3 && Math.abs(b.getZ() - next.getZ()) <= 3),
                    "Inside its own plot");
            order.get().retire();
            dev.primordia.neoforge.civ.OwnPlans.drop(p, H);
        } finally {
            p.teleportTo(helper.getLevel(), p.getX(), 2, p.getZ(), 0, 0);
            forget(server, recipe, o);
        }
        helper.succeed();
    }

    /** What is put in a barrel by one colony's Outpost comes to the chest by another's at dawn, on the route's own lots; worn things and spice stay. */
    @GameTest(template = "floor", batch = "colonies", timeoutTicks = 200)
    public static void aCargoLinkCarriesABarrelToAnotherColony(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        PlanetRecipe recipe = moon("cargo", 48);
        String id = recipe.id().dimension();
        ServerLevel level = RuntimePlanets.make(server, recipe);
        Voyage.Data d = Voyage.Data.get(server);
        UUID town = UUID.randomUUID(), other = UUID.randomUUID();
        long day = dev.primordia.neoforge.clock.WorldClock.day(server);
        // The first is the oldest, so it is the one a Barren planet keeps awake.
        Outpost a = Outpost.found(town, id, id, 8, 200, 8, day), b = Outpost.found(town, id, id, 40, 200, 8, day + 1).withNumber(2), theirs = colony(server, id, other, 600, day + 1);
        d.putOutpost(a);
        d.putOutpost(b);
        try {
            BlockPos barrel = new BlockPos(10, 200, 8), chest = new BlockPos(42, 200, 8), back = new BlockPos(8, 200, 10);
            level.setBlockAndUpdate(barrel, Blocks.BARREL.defaultBlockState());
            level.setBlockAndUpdate(chest, Blocks.CHEST.defaultBlockState());
            level.setBlockAndUpdate(back, Blocks.CHEST.defaultBlockState());
            var from = (net.minecraft.world.Container) level.getBlockEntity(barrel);
            var to = (net.minecraft.world.Container) level.getBlockEntity(chest);
            var worn = new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.IRON_PICKAXE);
            worn.setDamageValue(5);
            from.setItem(0, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.COBBLESTONE, 60));
            from.setItem(1, worn);
            from.setItem(2, new net.minecraft.world.item.ItemStack(Empires.item(dev.primordia.core.voyage.Spice.values()[0]), 4));
            Outposts.forTestsTick(server);
            helper.assertTrue(from.countItem(net.minecraft.world.item.Items.COBBLESTONE) == 60, "Nothing is packed without a link");
            helper.assertTrue(!Outposts.forTestsLink(server, a, theirs.key() + "#9") && !Outposts.forTestsLink(server, a, a.key()), "No link to nowhere known, nor to itself");
            helper.assertTrue(Outposts.forTestsLink(server, a, b.key()), "Linked to the town's other colony");
            Outposts.forTestsTick(server);
            helper.assertTrue(from.countItem(net.minecraft.world.item.Items.COBBLESTONE) == 0 && !from.getItem(1).isEmpty() && from.getItem(2).getCount() == 4,
                    "The stone is packed; the worn pickaxe and the spice stay");

            Voyage.Data again = Voyage.forTestsReload(server);
            helper.assertTrue(again.cargo(town, a.key()).equals(d.cargo(town, a.key())) && again.cargo(town, a.key()).to().equals(b.key()), "The link and its load are saved");

            Outposts.forTestsDawn(server, a, 1);
            helper.assertTrue(d.outposts(town).get(a.key()).waiting() == 1, "Cargo filled both lots of the route, so the colony's own lot waits");
            Outposts.forTestsTick(server);
            helper.assertTrue(to.countItem(net.minecraft.world.item.Items.COBBLESTONE) == 32, "Two loads came: " + to.countItem(net.minecraft.world.item.Items.COBBLESTONE));

            helper.assertTrue(Outposts.forTestsLink(server, a, dev.primordia.core.voyage.CargoLink.HOME), "Pointed home");
            Outposts.forTestsDawn(server, a, 0);
            helper.assertTrue(d.depot(town).getOrDefault("minecraft:cobblestone", 0) == 28, "The rest went to the pad: " + d.depot(town));

            // Cargo took the whole route so far. With none packed, the colony's own goods go, and one of them is the planet's mineral.
            Outposts.forTestsDawn(server, a, 0);
            String mineral = "primordia:" + dev.primordia.core.galaxy.PlanetMinerals.of(recipe).orElseThrow().id;
            var goods = d.depot(town);
            helper.assertTrue(goods.getOrDefault(mineral, 0) == 1 && goods.getOrDefault("minecraft:raw_iron", 0) == 3, "Four goods, one of them " + mineral + ": " + goods);

            from.setItem(3, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.DIRT, 10));
            Outposts.forTestsTick(server);
            Outposts.forTestsLink(server, a, "");
            Outposts.forTestsTick(server);
            helper.assertTrue(((net.minecraft.world.Container) level.getBlockEntity(back)).countItem(net.minecraft.world.item.Items.DIRT) == 10, "Unlinked, what was packed is put in a chest there");

            // Home's own barrels, sending to one colony.
            BlockPos pad = helper.absolutePos(new BlockPos(3, 2, 3)), store = pad.east(2);
            helper.assertTrue(!Outposts.forTestsFromHome(server, b, true), "Nothing comes from a home with no Launch Pad");
            Outposts.forTestsPad(server, town, helper.getLevel(), pad);
            try {
                helper.getLevel().setBlockAndUpdate(store, Blocks.BARREL.defaultBlockState());
                var sends = (net.minecraft.world.Container) helper.getLevel().getBlockEntity(store);
                sends.setItem(0, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.BREAD, 40));
                Outposts.forTestsTick(server);
                helper.assertTrue(sends.countItem(net.minecraft.world.item.Items.BREAD) == 40, "Nothing is packed until a colony is chosen");
                helper.assertTrue(Outposts.forTestsFromHome(server, b, true) && !Outposts.forTestsFromHome(server, b, true), "Chosen, once");
                Outposts.forTestsTick(server);
                helper.assertTrue(sends.countItem(net.minecraft.world.item.Items.BREAD) == 8, "Two loads are packed: " + sends.countItem(net.minecraft.world.item.Items.BREAD));
                Outposts.forTestsDawn(server, a, 0);
                Outposts.forTestsTick(server);
                helper.assertTrue(to.countItem(net.minecraft.world.item.Items.BREAD) == 0, "Another colony's dawn brings nothing");
                Outposts.forTestsDawn(server, b, 0);
                Outposts.forTestsTick(server);
                helper.assertTrue(to.countItem(net.minecraft.world.item.Items.BREAD) == 32, "They came to its chest: " + to.countItem(net.minecraft.world.item.Items.BREAD));
                helper.assertTrue(Outposts.forTestsFromHome(server, b, false) && d.cargo(town, dev.primordia.core.voyage.CargoLink.HOME).to().isEmpty(), "Stopped");
            } finally {
                Outposts.forTestsPad(server, town, null, null);
                net.minecraft.world.Clearable.tryClear(helper.getLevel().getBlockEntity(store));
                helper.getLevel().setBlockAndUpdate(store, Blocks.AIR.defaultBlockState());
            }

            Outposts.forTestsLink(server, b, a.key());
            d.forTestsRemoveOutpost(town, a.key());
            helper.assertTrue(!d.cargo(town, b.key()).linked(), "A link to a colony that is gone is taken up");
        } finally {
            for (BlockPos x : List.of(new BlockPos(10, 200, 8), new BlockPos(42, 200, 8), new BlockPos(8, 200, 10))) {
                net.minecraft.world.Clearable.tryClear(level.getBlockEntity(x));
                level.setBlockAndUpdate(x, Blocks.AIR.defaultBlockState());
            }
            forget(server, recipe, b, theirs);
        }
        helper.succeed();
    }

    /** Devices and rows raise a planet from Barren to Living, its ground turning at each level; without the rows it slides back, and its own ground returns. */
    @GameTest(template = "floor", batch = "colonies", timeoutTicks = 200)
    public static void aPlanetIsRaisedToLivingAndSlidesBack(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        PlanetRecipe recipe = moon("climate", 41);
        String id = recipe.id().dimension();
        ServerLevel level = RuntimePlanets.make(server, recipe);
        Outpost o = colony(server, id, UUID.randomUUID(), 0, 0);
        try {
            ChunkPos at = ventless(server, id, 30);
            BlockState[] bare = blocks(level, at);
            String air = biome(level, at);
            helper.assertTrue(Climates.stage(server, id) == Stage.BARREN && Climates.climate(server, id).air() < 10, "An airless moon starts Barren: " + Climates.climate(server, id));
            for (Climate.Device d : new Climate.Device[]{Climate.Device.AIR_PUMP, Climate.Device.AIR_PUMP, Climate.Device.AIR_PUMP, Climate.Device.HEATER, Climate.Device.HEATER,
                    Climate.Device.WATER_PUMP, Climate.Device.WATER_PUMP})
                Climates.forTestsDevice(server, id, d);
            for (int i = 0; i < 2; i++) Climates.forTestsDawn(server, id, true);
            helper.assertTrue(Climates.stage(server, id) == Stage.BARREN, "Two dawns are not enough");

            List<String> airs = new ArrayList<>(List.of(air));
            int grass = -1;
            for (int want = 1; want <= 3; want++) {
                Climates.forTestsCensus(server, o, rows(want));
                for (int i = 0; i < 15 && Climates.stage(server, id).ordinal() < want; i++) Climates.forTestsDawn(server, id, true);
                helper.assertTrue(Climates.stage(server, id).ordinal() == want, "Row " + want + " and the devices bring T" + want + ": " + Climates.stage(server, id) + " " + Climates.climate(server, id));
                TerraChunks.forTestsTurn(level, at);
                BlockState[] now = blocks(level, at);
                String biome = biome(level, at);
                helper.assertTrue(!airs.contains(biome), "The air changes at T" + want + ": " + biome);
                airs.add(biome);
                int green = count(now, Blocks.GRASS_BLOCK);
                helper.assertTrue(want == 1 ? count(now, Blocks.COARSE_DIRT) > 80 && green == 0 : green > grass, "The ground changes at T" + want + ": " + green + " grass");
                grass = green;
            }
            helper.assertTrue(TerraChunks.nativeBiome(level, at.getMiddleBlockPosition(100)).unwrapKey().orElseThrow().location().toString().equals(air), "Its own species still know its first air");

            // Everyone away: nothing slips however long it is. Someone on: after three dawns it does, a level at a time.
            Climates.forTestsCensus(server, o, FoodWeb.Census.NONE);
            for (int i = 0; i < 40; i++) Climates.forTestsDawn(server, id, false);
            helper.assertTrue(Climates.stage(server, id) == Stage.LIVING, "It holds while everyone is away");
            for (int i = 0; i < 3; i++) Climates.forTestsDawn(server, id, true);
            helper.assertTrue(Climates.stage(server, id) == Stage.LIVING, "It holds for three dawns");
            int last = 3, steps = 0;
            for (int i = 0; i < 60; i++) {
                Climates.forTestsDawn(server, id, true);
                int now = Climates.stage(server, id).ordinal();
                helper.assertTrue(now <= last && last - now <= 1, "It falls a level at a time");
                if (now < last) steps++;
                last = now;
                if (last == 0) break;
            }
            helper.assertTrue(last == 0 && steps == 3, "It slides all the way back: T" + last);
            Climates.forTestsSet(server, id, 4, 25, 0);
            TerraChunks.forTestsTurn(level, at);
            helper.assertTrue(differences(bare, blocks(level, at)) == 0, "Its own ground is back: " + differences(bare, blocks(level, at)) + " blocks differ");
            helper.assertTrue(biome(level, at).equals(air), "And its air: " + biome(level, at));
            helper.assertTrue(Climates.forTestsDevices(server, id) == 7 && Voyage.Data.get(server).outposts(o.town()).containsKey(id), "Nothing built was lost");
        } finally {
            forget(server, recipe, o);
        }
        helper.succeed();
    }

    /**
     * Generated planets of every sort of ground can be made alive: nearly all of their open ground turns to soil and
     * grass, each region into a landscape of its own, and it all turns back.
     */
    @GameTest(template = "floor", batch = "colonies", timeoutTicks = PATIENCE)
    public static void generatedPlanetsComeAliveRegionByRegion(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        for (String look : List.of("Salt pans", "Glow woods", "Candy hills")) {
            PlanetRecipe recipe = RuntimePlanetGameTests.look(look, "alive-" + look.substring(0, 4).toLowerCase(java.util.Locale.ROOT), 5, PlanetRecipe.Life.NONE);
            String id = recipe.id().dimension();
            PlanetLevel level = (PlanetLevel) RuntimePlanets.make(server, recipe);
            try {
                var source = level.getChunkSource().getGenerator().getBiomeSource();
                // A chunk of each region, all of it one region.
                Map<Integer, ChunkPos> found = new java.util.HashMap<>();
                for (int x = -40; x <= 40 && found.size() < 3; x++) for (int z = -40; z <= 40; z++) {
                    int region = PlanetLevel.region(source, x * 4, z * 4);
                    boolean whole = true;
                    for (int i = 0; i < 16; i++) whole &= PlanetLevel.region(source, x * 4 + i % 4, z * 4 + i / 4) == region;
                    int cx = x, cz = z;
                    if (whole && Climates.vents(server, id).stream().noneMatch(v -> v[0] >> 4 == cx && v[1] >> 4 == cz)) found.putIfAbsent(region, new ChunkPos(x, z));
                }
                helper.assertTrue(found.size() == 3, look + " has three regions: " + found);
                Map<Integer, BlockState[]> bare = new java.util.HashMap<>();
                Map<Integer, String> airs = new java.util.HashMap<>();
                found.forEach((r, at) -> {
                    bare.put(r, blocks(level, at));
                    airs.put(r, biome(level, at));
                });
                Climates.forTestsLevel(server, id, 3);
                List<String> alive = new ArrayList<>();
                found.forEach((r, at) -> {
                    TerraChunks.forTestsTurn(level, at);
                    BlockState[] now = blocks(level, at);
                    int turned = differences(bare.get(r), now), green = count(now, Blocks.GRASS_BLOCK);
                    helper.assertTrue(green > 60 && turned > 120, look + ", region " + r + ": " + turned + " blocks turned, " + green + " to grass");
                    alive.add(biome(level, at));
                });
                helper.assertTrue(new java.util.HashSet<>(alive).size() == 3, "A living planet still has three regions: " + alive);
                Climates.forTestsLevel(server, id, 0);
                found.forEach((r, at) -> {
                    TerraChunks.forTestsTurn(level, at);
                    helper.assertTrue(differences(bare.get(r), blocks(level, at)) == 0 && biome(level, at).equals(airs.get(r)), look + ", region " + r + " is as it was");
                });
            } finally {
                forget(server, recipe);
            }
        }
        helper.succeed();
    }

    /** A turned chunk isn't one somebody used: a prune takes it and it turns the same again. One that was used is kept, and still knows its own ground. */
    @GameTest(template = "floor", batch = "colonies", timeoutTicks = PATIENCE)
    public static void turnedGroundSurvivesUnloadAndPrune(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        PlanetRecipe recipe = moon("turned", 42);
        PlanetId pid = recipe.id();
        String id = pid.dimension();
        ServerLevel level = RuntimePlanets.make(server, recipe);
        ChunkPos kept = ventless(server, id, 30), thrown = ventless(server, id, kept.x + 3);
        BlockState[] bareKept = blocks(level, kept), bareThrown = blocks(level, thrown);
        int[] vent = Climates.vents(server, id).get(0);
        ChunkPos ventAt = new ChunkPos(vent[0] >> 4, vent[1] >> 4);
        level.getChunk(ventAt.x, ventAt.z);
        TerraChunks.forTestsTurn(level, ventAt);
        helper.assertTrue(count(blocks(level, ventAt), TerraChunks.VENT.get()) == 1, "A spice vent stands at its spot");
        Climates.forTestsLevel(server, id, 3);
        TerraChunks.forTestsTurn(level, kept);
        TerraChunks.forTestsTurn(level, thrown);
        BlockState[] greenKept = blocks(level, kept), greenThrown = blocks(level, thrown);
        helper.assertTrue(differences(bareKept, greenKept) > 200 && differences(bareThrown, greenThrown) > 200, "Both chunks turned");
        BlockPos touch = new BlockPos(kept.getMinBlockX() + 8, 300, kept.getMinBlockZ() + 8);
        level.setBlockAndUpdate(touch, Blocks.STONE.defaultBlockState()); // somebody built here, and took it down again
        level.setBlockAndUpdate(touch, Blocks.AIR.defaultBlockState());
        helper.assertTrue(RuntimePlanets.prune(server, pid) == RuntimePlanets.Answer.STARTED, "The prune starts");
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(!RuntimePlanets.isOpen(pid) && !RuntimePlanets.isFiling(pid), "Waiting for the planet to close")).thenExecute(() -> {
            int[] did = RuntimePlanets.lastPrune(pid).orElseThrow();
            helper.assertTrue(did[0] == 1, "Turning a chunk or giving it a vent isn't using it: " + did[0] + " kept");
            ServerLevel again = RuntimePlanets.open(server, pid);
            helper.assertTrue(differences(greenKept, blocks(again, kept)) == 0, "The kept chunk was saved as it was");
            helper.assertTrue(biome(again, kept).equals("minecraft:flower_forest"), "Its air too: " + biome(again, kept));
            blocks(again, thrown);
            TerraChunks.forTestsTurn(again, thrown);
            helper.assertTrue(differences(greenThrown, blocks(again, thrown)) == 0, "The chunk made again turns the same: " + differences(greenThrown, blocks(again, thrown)) + " blocks differ");
            Climates.forTestsForget(server, id);
            TerraChunks.forTestsTurn(again, kept);
            helper.assertTrue(differences(bareKept, blocks(again, kept)) == 0, "The kept chunk still knows its own ground: " + differences(bareKept, blocks(again, kept)) + " blocks differ");
            forget(server, recipe);
        }).thenSucceed();
    }

    /** A planet's level sets how many colonies work, counting both teams', the oldest first. The rest sleep and lose nothing. */
    @GameTest(template = "floor", batch = "colonies", timeoutTicks = 200)
    public static void coloniesShareAPlanetAcrossTwoTeams(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        PlanetRecipe recipe = moon("shared", 43);
        String id = recipe.id().dimension();
        RuntimePlanets.make(server, recipe);
        UUID first = UUID.randomUUID(), second = UUID.randomUUID();
        Outpost a = colony(server, id, first, 0, 1), b = colony(server, id, second, 300, 2);
        Outpost c = Outpost.found(first, id, id, 600, 100, 0, 3).withNumber(2);
        Voyage.Data.get(server).putOutpost(c);
        try {
            helper.assertTrue(Voyage.Data.get(server).outposts(first).size() == 2, "One team can hold two colonies on a planet");
            boolean[][] want = {{true, false, false}, {true, false, false}, {true, true, false}, {true, true, true}};
            for (int l = 0; l <= 3; l++) {
                Climates.forTestsLevel(server, id, l);
                boolean[] now = {Climates.forTestsAwake(server, a), Climates.forTestsAwake(server, b), Climates.forTestsAwake(server, c)};
                helper.assertTrue(java.util.Arrays.equals(now, want[l]), "At T" + l + " these are awake: " + java.util.Arrays.toString(now));
            }
            Climates.forTestsLevel(server, id, 0);
            var V = Voyage.Data.get(server);
            V.putOutpost(b.worked(3, b.day()));
            Climates.forTestsDawn(server, id, true);
            int sentA = V.depot(first).values().stream().mapToInt(Integer::intValue).sum();
            int left = V.outposts(second).get(id).waiting() * dev.primordia.core.voyage.ColonyRules.LOT + V.depot(second).values().stream().mapToInt(Integer::intValue).sum();
            helper.assertTrue(sentA == dev.primordia.core.voyage.ColonyRules.LOT, "The colony that is awake sends its lot home: " + sentA);
            helper.assertTrue(left == 3 * dev.primordia.core.voyage.ColonyRules.LOT, "The one asleep makes nothing and keeps what it had: " + left);
        } finally {
            forget(server, recipe, a, b);
        }
        helper.succeed();
    }

    /** With a whole team away no threat comes, however long it is; and one nobody answers takes a quarter at most, once a day. */
    @GameTest(template = "floor", batch = "colonies", timeoutTicks = 200)
    public static void nothingHappensToAColonyWhileItsTeamIsAway(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        PlanetRecipe recipe = moon("away", 44);
        String id = recipe.id().dimension();
        RuntimePlanets.make(server, recipe);
        Outpost o = colony(server, id, UUID.randomUUID(), 0, -100);
        try {
            Empires.stored(server, o.town(), id);
            Empires.forTestsAgeStore(server, o.town(), id, 100);
            int full = Empires.stored(server, o.town(), id);
            helper.assertTrue(full == dev.primordia.core.voyage.SpiceRules.STORE, "A made planet grows spice and the colony gathers it: " + full);
            for (int i = 0; i < 60; i++) {
                Climates.forTestsDawn(server, id, false);
                Outpost now = Voyage.Data.get(server).outposts(o.town()).get(id);
                helper.assertTrue(now.threat() == o.threat() && !ColonyThreats.forTestsWaiting(now) && Empires.stored(server, o.town(), id) == full, "Dawn " + i + " brings nothing");
            }
            Climates.forTestsStrike(server, o, Threats.Kind.RAID);
            helper.assertTrue(Empires.stored(server, o.town(), id) == full - Math.max(1, full / 32) && !ColonyThreats.forTestsWaiting(o), "Unanswered, it takes a little of a new town's: " + Empires.stored(server, o.town(), id));
            helper.assertTrue(Voyage.Data.get(server).outposts(o.town()).get(id).threat() == dev.primordia.neoforge.clock.WorldClock.day(server), "And that was today's");
        } finally {
            forget(server, recipe, o);
        }
        helper.succeed();
    }

    /** An Uber Turret keeps a store whole with nobody there, and shoots raiders and enemies, but no empire's ship at peace with the town. */
    @GameTest(template = "floor", batch = "colonies_uber", timeoutTicks = 200, skyAccess = true)
    public static void anUberTurretGuardsItsColony(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        PlanetRecipe recipe = moon("uber", 45);
        String id = recipe.id().dimension();
        RuntimePlanets.make(server, recipe);
        Outpost o = colony(server, id, UUID.randomUUID(), 0, -100);
        // Its record says the test's own level, so the turret has loaded ground to stand on.
        BlockPos at = helper.absolutePos(new BlockPos(3, 3, 3));
        List<net.minecraft.world.entity.Entity> ships = new ArrayList<>();
        try {
            Empires.stored(server, o.town(), id);
            Empires.forTestsAgeStore(server, o.town(), id, 100);
            int full = Empires.stored(server, o.town(), id);
            UberTurrets.forTestsPut(level, o, at);
            Climates.forTestsStrike(server, o, Threats.Kind.RAID);
            helper.assertTrue(Empires.stored(server, o.town(), id) == full, "Raiders get nothing past it: " + Empires.stored(server, o.town(), id));
            helper.assertTrue(UberTurrets.forTestsReload(server, o).filter(at::equals).isPresent(), "It is there after a restart");

            var peaceful = Voids.forTestsEmpireShip(level, at.offset(4, 6, 0), "primordia:vashti", dev.primordia.core.voyage.fight.ShipKind.INTERCEPTOR);
            ships.add(peaceful);
            helper.assertTrue(!UberTurrets.forTestsShoot(level, o), "It leaves an empire's ship with no quarrel alone");
            var raider = Voids.forTestsShip(level, at.offset(8, 6, 0), dev.primordia.core.voyage.fight.ShipKind.FIGHTER);
            ships.add(raider);
            for (int i = 0; i < 20 && raider.isAlive(); i++) {
                raider.invulnerableTime = 0;
                helper.assertTrue(UberTurrets.forTestsShoot(level, o), "It fires at a raider");
            }
            helper.assertTrue(!raider.isAlive() && peaceful.isAlive(), "And brings it down");
            level.setBlockAndUpdate(at, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
        } finally {
            ships.forEach(net.minecraft.world.entity.Entity::discard);
            forget(server, recipe, o);
        }
        helper.assertTrue(!UberTurrets.forTestsHas(server, o), "Its record goes with the colony");
        helper.succeed();
    }

    /**
     * A planet saved before levels were one distance keeps its level once, and only once: a climate pushed down after
     * that stays down, and the level follows it.
     */
    @GameTest(template = "floor", batch = "colonies")
    public static void roundLevelsMoveAnOldPlanetAcrossOnce(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        String id = "primordia:galaxy/gametest-round/0";
        try {
            // At (59, 59) the old squares said T3; one distance says T2.
            Climates.forTestsOldRecord(server, id, 59, 59, 3);
            helper.assertTrue(Climates.climate(server, id).level() == 3 && Climates.stage(server, id) == Stage.LIVING, "The old Living planet stays Living: " + Climates.climate(server, id));
            helper.assertTrue(Climates.forTestsRoundAfterReload(server, id), "And is marked as moved across, through a restart");
            Climates.forTestsSet(server, id, 59, 59, 3);
            helper.assertTrue(Climates.climate(server, id).air() == 59 && Climates.climate(server, id).level() == 2, "Pushed back to the corner, it isn't raised again: " + Climates.climate(server, id));
            helper.assertTrue(Climates.stage(server, id) == Stage.SETTLED, "And the level follows it down: " + Climates.stage(server, id));
        } finally {
            Climates.forTestsForget(server, id);
        }
        helper.succeed();
    }

    /** An outpost's Emitters and its green land from before planets had a climate: the planet gets its level and keeps it. */
    @GameTest(template = "floor", batch = "colonies")
    public static void oldTerraformedLandKeepsItsLevel(GameTestHelper helper) throws Exception {
        CompoundTag old = SaveCorpus.read(SaveCorpus.root().resolve("0.27.0-colonies").resolve("world").resolve("primordia_voyage.snbt"));
        CompoundTag now = SaveFormats.VOYAGE.upgrade(2, old.copy());
        var planets = now.getList("Climates", Tag.TAG_COMPOUND);
        helper.assertTrue(planets.size() == 2, "One climate for each planet with an outpost: " + planets.size());
        CompoundTag hush = planets.getCompound(0), scald = planets.getCompound(1);
        helper.assertTrue(hush.getString("Planet").equals("primordia:hush") && hush.getInt("Level") == 3 && hush.getList("Devices", Tag.TAG_COMPOUND).size() == 3,
                "Two teams' land on one planet: the better stage and every Emitter: " + hush);
        helper.assertTrue(scald.getInt("Level") == 1 && scald.getList("Devices", Tag.TAG_COMPOUND).getCompound(0).getString("Kind").equals("emitter"), "Stirring land is Sheltered: " + scald);
        helper.assertTrue(now.getList("Outposts", Tag.TAG_COMPOUND).stream().noneMatch(t -> ((CompoundTag) t).contains("Terra")), "The outposts let go of it");
        Climate rooted = Climate.begin("primordia:hush", List.of("no_air"), 0).raisedTo(3).withRooted(3);
        for (int i = 0; i < 30; i++) rooted = rooted.dawn(List.of(), 0, 1, true);
        helper.assertTrue(rooted.level() == 3, "And no food web is asked of it");
        helper.succeed();
    }
}
