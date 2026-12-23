package dev.primordia.neoforge.test;

import dev.primordia.core.claim.Claimant;
import dev.primordia.core.claim.ChunkRef;
import dev.primordia.core.galaxy.PlanetCharacter;
import dev.primordia.core.galaxy.PlanetCharacter.Ecology;
import dev.primordia.core.galaxy.PlanetCharacter.Grade;
import dev.primordia.core.galaxy.PlanetFamily;
import dev.primordia.core.galaxy.PlanetGarden;
import dev.primordia.core.galaxy.PlanetId;
import dev.primordia.core.galaxy.PlanetRecipe;
import dev.primordia.core.voyage.SurveyRules;
import dev.primordia.core.wild.GiantLoop;
import dev.primordia.core.wild.PlanetNatives;
import dev.primordia.core.wild.spawn.Niche;
import dev.primordia.core.wild.spawn.SpawnerRules;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.claim.Claims;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.progress.WildSpawns;
import dev.primordia.neoforge.voyage.PlanetGiants;
import dev.primordia.neoforge.voyage.PlanetLife;
import dev.primordia.neoforge.voyage.Planets;
import dev.primordia.neoforge.wild.FoodChains;
import dev.primordia.neoforge.wild.spawn.HerdRhythmGoal;
import dev.primordia.neoforge.wild.spawn.WildMark;
import dev.primordia.neoforge.wild.spawn.WildSpawner;
import dev.primordia.neoforge.worldgen.PlanetLevel;
import dev.primordia.neoforge.worldgen.RuntimePlanets;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoublePlantBlock;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Life in grades, the odd ecologies and the roaming giant on made planets (planets brief P7). */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class PlanetLifeGameTests {
    private PlanetLifeGameTests() {}

    /** As in RuntimePlanetGameTests: a planet closes on other threads while test ticks race on. */
    private static final int PATIENCE = 60000;

    private static PlanetRecipe recipe(String look, String star, Grade grade, boolean giant, Ecology ecology) {
        PlanetRecipe bare = RuntimePlanetGameTests.look(look, star, 5, new PlanetRecipe.Life(PlanetFamily.MYCEL.id, 3, false, 0, 0));
        PlanetRecipe r = bare.withLife(bare.life().at(PlanetNatives.homes(bare)));
        r = r.withCharacter(PlanetCharacter.none(r.life()).withLife(grade, giant, ecology));
        if (ecology == Ecology.GARDEN) r = PlanetGarden.grow(r);
        return r.withLife(r.life().with(PlanetNatives.of(r).size()));
    }

    private static PlanetLevel make(GameTestHelper helper, PlanetRecipe recipe) {
        var level = RuntimePlanets.make(helper.getLevel().getServer(), recipe);
        helper.assertTrue(level instanceof PlanetLevel, "The planet is made");
        return (PlanetLevel) level;
    }

    private static void closed(GameTestHelper helper, PlanetId id) {
        helper.assertTrue(!RuntimePlanets.isOpen(id) && !RuntimePlanets.isFiling(id), "Waiting for the planet to close");
    }

    private static ServerPlayer at(GameTestHelper helper, PlanetLevel level, double x, double z) {
        ServerPlayer p = TestPlayers.mock(helper);
        p.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
        level.getChunk((int) Math.floor(x) >> 4, (int) Math.floor(z) >> 4);
        p.teleportTo(level, x, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, (int) Math.floor(x), (int) Math.floor(z)) + 1, z, 0, 0);
        return p;
    }

    /** The test server keeps next to nothing round a player running, and its ticks race on while chunks load: the ground is loaded and held awake. */
    private static void hold(PlanetLevel level, double x, double z, int chunks, boolean on) {
        int cx = (int) Math.floor(x) >> 4, cz = (int) Math.floor(z) >> 4;
        for (int i = cx - chunks; i <= cx + chunks; i++) for (int j = cz - chunks; j <= cz + chunks; j++) {
            if (on) level.getChunk(i, j);
            level.setChunkForced(i, j, on);
        }
    }

    /** What spawns on a poor, a rich and each odd planet is what its table says, and the lens counts just that. */
    @GameTest(template = "floor", batch = "planet_life_tables", timeoutTicks = PATIENCE)
    public static void gradesAndEcologiesSpawnWhatTheirTableSays(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        List<PlanetId> made = new ArrayList<>();
        record Kind(String look, Grade grade, Ecology ecology) {}
        for (Kind k : List.of(new Kind("Glow woods", Grade.POOR, Ecology.PLAIN), new Kind("Glow woods", Grade.RICH, Ecology.PLAIN), new Kind("Glow woods", Grade.FAIR, Ecology.SWARM),
                new Kind("Glow woods", Grade.FAIR, Ecology.GARDEN), new Kind("Glow woods", Grade.FAIR, Ecology.NIGHT), new Kind("Palm isles", Grade.FAIR, Ecology.SEA))) {
            PlanetRecipe r = recipe(k.look, "table-" + k.grade.id() + "-" + k.ecology.id(), k.grade, false, k.ecology);
            PlanetLevel level = make(helper, r);
            made.add(r.id());
            helper.assertTrue(PlanetNatives.ecology(r) == k.ecology, "Its ground holds a " + k);
            Set<String> table = new HashSet<>();
            for (var n : PlanetNatives.of(r)) table.add(WildSpawns.designForNative(r, n).id().toString());
            Set<String> lens = new HashSet<>(PlanetLife.species(level, Planets.at(level).orElseThrow()).stream().map(g -> g.id().toString()).toList());
            helper.assertTrue(lens.equals(table) && lens.size() == r.life().species(), k + ": the lens counts the table's: " + lens + " and " + table);
            Set<String> found = RuntimePlanetGameTests.spawned(level);
            helper.assertTrue(table.containsAll(found) && found.isEmpty() == (k.ecology == Ecology.GARDEN), k + ": what spawns is on its table: " + found);
            WildSpawns.designFor(level, new BlockPos(0, 80, 0), 7); // a nest or a creature summoned without a design, even where nothing lives
            if (k.ecology == Ecology.GARDEN) bushes(helper, level);
        }
        made.forEach(id -> RuntimePlanets.drop(server, id));
        helper.startSequence().thenWaitUntil(() -> made.forEach(id -> closed(helper, id))).thenSucceed();
    }

    /** A planet landed on while its grade, giant and ecology were saved but did nothing keeps the life it was played with. */
    @GameTest(template = "floor", batch = "planet_life_tables")
    public static void aPlanetFromBeforeGradesKeepsItsLife(GameTestHelper helper) {
        for (var odd : List.of(recipe("Glow woods", "kept-garden", Grade.FAIR, false, Ecology.GARDEN), recipe("Glow woods", "kept-poor", Grade.POOR, true, Ecology.PLAIN))) {
            var planets = new net.minecraft.nbt.ListTag();
            planets.add(dev.primordia.neoforge.worldgen.PlanetRecipes.CODEC.encodeStart(net.minecraft.nbt.NbtOps.INSTANCE, odd).getOrThrow());
            var file = new net.minecraft.nbt.CompoundTag();
            file.putInt("DataVersion", 3);
            file.put("planets", planets);
            var up = dev.primordia.neoforge.save.Versioned.upgrade(file, dev.primordia.neoforge.save.SaveFormats.RUNTIME_PLANETS).getList("planets", net.minecraft.nbt.Tag.TAG_COMPOUND);
            PlanetRecipe now = dev.primordia.neoforge.worldgen.PlanetRecipes.CODEC.parse(net.minecraft.nbt.NbtOps.INSTANCE, up.get(0)).getOrThrow();
            var before = PlanetNatives.of(odd.seed(), odd.gravity(), odd.life().homes());
            helper.assertTrue(!PlanetNatives.of(odd).equals(before) && PlanetNatives.of(now).equals(before), "The species it always had: " + PlanetNatives.of(now) + ", not " + PlanetNatives.of(odd));
            helper.assertTrue(PlanetNatives.giant(now).isEmpty() && now.script().equals(odd.script()) && now.character().day().equals(odd.character().day()), "No giant, and nothing else is different");
        }
        helper.succeed();
    }

    /** The garden's bushes are two blocks high and stand whole. */
    private static void bushes(GameTestHelper helper, PlanetLevel level) {
        int low = 0, high = 0, flowers = 0;
        for (int cx = -5; cx < 5; cx++) for (int cz = -5; cz < 5; cz++) {
            var chunk = level.getChunk(cx, cz);
            for (int x = 0; x < 16; x++) for (int z = 0; z < 16; z++) for (int y = 0, top = chunk.getHeight(Heightmap.Types.WORLD_SURFACE, x, z); y < 3; y++) {
                var s = chunk.getBlockState(new BlockPos(chunk.getPos().getMinBlockX() + x, top - y, chunk.getPos().getMinBlockZ() + z));
                if (s.is(Blocks.PITCHER_PLANT)) {
                    if (s.getValue(DoublePlantBlock.HALF) == DoubleBlockHalf.LOWER) low++;
                    else high++;
                }
                if (s.is(Blocks.ORANGE_TULIP)) flowers++;
            }
        }
        helper.assertTrue(low > 0 && low == high && flowers > 0, "Both garden plants grow, whole: " + flowers + " flowers, " + low + " and " + high + " halves of bushes");
    }

    /** One planet holds half as many again as one area, wherever its players are. */
    @GameTest(template = "floor", batch = "planet_life_cap", timeoutTicks = PATIENCE)
    public static void aPlanetHoldsOnlySoMany(GameTestHelper helper) {
        PlanetLevel level = make(helper, recipe("Glow woods", "cap", Grade.RICH, false, Ecology.PLAIN));
        ServerPlayer a = at(helper, level, 8, 8), b = at(helper, level, 408, 8);
        hold(level, 8, 8, 4, true);
        hold(level, 408, 8, 4, true);
        int most = (int) Math.round(SpawnerRules.Config.DEFAULT.hardLimit() * SpawnerRules.PLANET_LIMIT * WildSpawner.config().density());
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(level.isPositionEntityTicking(a.blockPosition()) && level.isPositionEntityTicking(b.blockPosition()), "Waiting for the ground"))
                .thenExecute(() -> {
                    int far = 0;
                    var did = new java.util.EnumMap<WildSpawner.Result, Integer>(WildSpawner.Result.class);
                    for (int i = 0; i < 4000; i++) {
                        did.merge(WildSpawner.pass(level, i % 2 == 0 ? a : b, 0x9E3779B97F4A7C15L * i), 1, Integer::sum);
                        helper.assertTrue(WildSpawner.wildOn(level) <= most, "Never over " + most + ": " + WildSpawner.wildOn(level));
                    }
                    for (var c : level.getEntities(Primordia.CREATURE.get(), c -> c.wildMark() != null && c.distanceTo(b) < 128)) far++;
                    helper.assertTrue(WildSpawner.wildOn(level) > 8, "But there are some: " + WildSpawner.wildOn(level) + ", " + far + " of them by the second player, " + did);
                    hold(level, 8, 8, 4, false);
                    hold(level, 408, 8, 4, false);
                    RuntimePlanets.drop(level.getServer(), level.recipe().id());
                })
                .thenWaitUntil(() -> closed(helper, level.recipe().id())).thenSucceed();
    }

    /** What lives by night digs in for the day, and a scavenger comes to a kill. */
    @GameTest(template = "floor", batch = "planet_life_habits", timeoutTicks = PATIENCE)
    public static void burrowersDigInAndScavengersFollowKills(GameTestHelper helper) {
        PlanetRecipe dark = recipe("Glow woods", "night", Grade.FAIR, false, Ecology.NIGHT), rich = recipe("Glow woods", "kills", Grade.RICH, false, Ecology.PLAIN);
        PlanetLevel night = make(helper, dark), day = make(helper, rich);
        ServerPlayer a = at(helper, night, 8, 8), b = at(helper, day, -24, -24); // well off: a scavenger stops to sniff whoever is near, while the smell of the kill fades
        b.setGameMode(net.minecraft.world.level.GameType.CREATIVE); // by night a meat eater goes for whoever stands beside it, and lets the kill be
        hold(night, 8, 8, 2, true);
        hold(day, 8, 8, 2, true);
        CreatureEntity[] who = new CreatureEntity[3];
        helper.startSequence()
                .thenWaitUntil(() -> {
                    // The kill lies a chunk away, and its smell lasts 600 ticks: that ground has to be there before it, not only the ground underfoot.
                    helper.assertTrue(night.isPositionEntityTicking(a.blockPosition()), "Waiting for the ground");
                    for (int x = -8; x <= 40; x += 16) for (int z = -8; z <= 24; z += 16) helper.assertTrue(day.isPositionEntityTicking(new BlockPos(x, 64, z)), "Waiting for the ground round the kill");
                })
                .thenExecute(() -> {
                    long dayHerd = 70001, nightHerd = 70002;
                    HerdRhythmGoal.TEST_DAY_TIME.get().put(dayHerd, 6000L);
                    HerdRhythmGoal.TEST_DAY_TIME.get().put(nightHerd, 18000L);
                    var n = PlanetNatives.of(dark).get(0);
                    who[0] = put(night, dark, n, dayHerd, Niche.Rhythm.NOCTURNAL, 8, 12);
                    who[1] = put(night, dark, n, nightHerd, Niche.Rhythm.NOCTURNAL, 12, 8);
                    helper.assertTrue(who[0].genome().orElseThrow().paint().pattern().equals("calm_glow_spots"), "It has lights in its coat");
                    var scavenger = PlanetNatives.of(rich).stream().filter(x -> x.role() == PlanetNatives.Role.SCAVENGER).findFirst().orElseThrow();
                    who[2] = put(day, rich, scavenger, 70003, Niche.Rhythm.RESTLESS, 8, 8);
                    helper.assertTrue(FoodChains.scavenger(who[2]), "It scavenges");
                    FoodChains.starve(who[2]);
                    helper.assertFalse(FoodChains.hungry(who[2]), "And never hunts");
                    CreatureEntity kill = put(day, rich, PlanetNatives.of(rich).get(0), 70004, Niche.Rhythm.RESTLESS, 24, 8);
                    FoodChains.smell(kill);
                    kill.discard();
                })
                .thenWaitUntil(() -> helper.assertTrue(who[0].isRemoved(), "By day it digs in"))
                .thenExecute(() -> helper.assertTrue(who[1].isAlive(), "By night it stays out"))
                .thenWaitUntil(() -> helper.assertTrue(Math.hypot(who[2].getX() - 24.5, who[2].getZ() - 8.5) < 5, "The scavenger comes to the kill: " + who[2] + ", " + who[2].getTarget() + ", " + who[2].tickCount + ", " + HerdRhythmGoal.of(who[2]).map(HerdRhythmGoal::describe)))
                .thenExecute(() -> {
                    hold(night, 8, 8, 2, false);
                    hold(day, 8, 8, 2, false);
                    RuntimePlanets.drop(night.getServer(), dark.id());
                    RuntimePlanets.drop(night.getServer(), rich.id());
                })
                .thenWaitUntil(() -> {
                    closed(helper, dark.id());
                    closed(helper, rich.id());
                }).thenSucceed();
    }

    private static CreatureEntity put(PlanetLevel level, PlanetRecipe r, PlanetNatives.Native who, long herd, Niche.Rhythm rhythm, int x, int z) {
        CreatureEntity c = Primordia.CREATURE.get().create(level);
        c.setGenome(WildSpawns.designForNative(r, who));
        c.setWildMark(new WildMark(herd, who.id(), Niche.Context.LAND, level.getGameTime(), rhythm));
        c.moveTo(x + 0.5, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z), z + 0.5, 0, 0);
        level.addFreshEntity(c);
        return c;
    }

    /** The giant is found where its loop says, by anybody; fed, it carries whoever fed it; hurt, it fights; killed, it is gone for ten dawns. */
    @GameTest(template = "floor", batch = "planet_life_giant", timeoutTicks = PATIENCE)
    public static void theGiantIsFoundFedAndRidden(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        PlanetRecipe r = recipe("Glow woods", "giant", Grade.FAIR, true, Ecology.PLAIN);
        PlanetLevel level = make(helper, r);
        String id = r.id().dimension();
        PlanetGiants.forTestsFell(level, -1);
        GiantLoop loop = PlanetGiants.loop(level);
        GiantLoop.Spot spot = loop.at(loop.along(level.getGameTime()) + 20);
        ServerPlayer a = at(helper, level, spot.x() + 10, spot.z() + 10), b = at(helper, level, spot.x() - 10, spot.z() - 10);
        hold(level, spot.x(), spot.z(), 4, true);
        for (ServerPlayer p : List.of(a, b)) {
            PlanetLife.forTestsForget(server, p.getUUID(), id);
            p.setInvulnerable(true);
        }
        CreatureEntity[] giant = new CreatureEntity[1];
        long[] since = new long[1];
        helper.startSequence()
                .thenWaitUntil(() -> {
                    List<? extends CreatureEntity> all = level.getEntities(Primordia.CREATURE.get(), CreatureEntity::roams);
                    helper.assertTrue(all.size() == 1, "One giant comes into view: " + all.size());
                    giant[0] = all.get(0);
                })
                .thenExecute(() -> {
                    CreatureEntity c = giant[0];
                    double off = Math.abs(loop.ahead(loop.nearest(c.getX(), c.getZ()), loop.along(level.getGameTime())));
                    helper.assertTrue(c.isGiant() && off < 16 && loop.from(c.getX(), c.getZ()) < 8, "It is where its loop says, within " + off);
                    helper.assertTrue(c.genome().orElseThrow().id().equals(WildSpawns.designForNative(r, PlanetNatives.giant(r).orElseThrow()).id()), "It is one of the planet's own");
                    helper.assertFalse(c.shouldBeSaved(), "It is never saved");
                    PlanetLife.survey(a, c);
                    helper.assertTrue(PlanetLife.firsts(a, id).contains(SurveyRules.GIANT) && !PlanetLife.firsts(b, id).contains(SurveyRules.GIANT), "Surveying it is a first for each");
                    PlanetGiants.forTestsUse(a, c, ItemStack.EMPTY);
                    helper.assertFalse(a.isPassenger(), "It carries nobody it doesn't know");
                    ItemStack beef = new ItemStack(Items.BEEF), apples = new ItemStack(Items.APPLE, 2);
                    PlanetGiants.forTestsUse(a, c, beef);
                    helper.assertTrue(beef.getCount() == 1 && !PlanetGiants.knows(level, a), "It eats no meat");
                    PlanetGiants.forTestsUse(a, c, apples);
                    helper.assertTrue(apples.getCount() == 1 && PlanetGiants.knows(level, a) && !PlanetGiants.knows(level, b), "Fed, it knows that team");
                    PlanetGiants.forTestsUse(b, c, apples);
                    PlanetGiants.forTestsUse(a, c, ItemStack.EMPTY);
                    PlanetGiants.forTestsUse(b, c, ItemStack.EMPTY);
                    helper.assertTrue(a.getVehicle() == c && b.getVehicle() == c, "Friends ride together");
                    since[0] = level.getGameTime();
                })
                .thenWaitUntil(() -> helper.assertTrue(level.getGameTime() - since[0] > 400, "Riding"))
                .thenExecute(() -> {
                    CreatureEntity c = giant[0];
                    // Held up by the ground it is only helped along once 24 behind, and that is looked at every five seconds.
                    double off = Math.abs(loop.ahead(loop.nearest(c.getX(), c.getZ()), loop.along(level.getGameTime())));
                    helper.assertTrue(c.isAlive() && a.getVehicle() == c && b.getVehicle() == c && off < 32, "Twenty seconds on it still carries them, " + off + " off its time");
                    // Somebody claims ground on its way.
                    GiantLoop.Spot on = loop.at(loop.along(level.getGameTime()) + 300);
                    ChunkRef chunk = ChunkRef.ofBlock(id, (int) Math.floor(on.x()), (int) Math.floor(on.z()));
                    Claimant owner = Claimant.player(a.getUUID());
                    Claims.claim(server, chunk, owner, 1000, null);
                    PlanetGiants.forTestsLookAgain(level);
                    GiantLoop round = PlanetGiants.loop(level);
                    helper.assertTrue(round.from(chunk.x() * 16 + 8, chunk.z() * 16 + 8) > 12, "It goes round a claim");
                    Claims.releaseAll(server, owner);
                    PlanetGiants.forTestsLookAgain(level);
                    a.setInvulnerable(false);
                    c.setTarget(a);
                })
                .thenWaitUntil(() -> helper.assertTrue(giant[0].getPassengers().isEmpty() && !a.isPassenger(), "Angry, it throws them off: " + giant[0].getTarget() + giant[0].tickCount + a + level.players() + level.isPositionEntityTicking(giant[0].blockPosition()) + level.getDifficulty()))
                .thenExecute(() -> {
                    giant[0].hurt(level.damageSources().genericKill(), 100000);
                    helper.assertFalse(PlanetGiants.walks(level), "Killed, it is gone");
                    PlanetGiants.forTestsFell(level, WorldClock.day(server) - GiantLoop.DAWNS);
                    helper.assertTrue(PlanetGiants.walks(level) || WorldClock.day(server) < GiantLoop.DAWNS, "And back after ten dawns");
                    PlanetGiants.forTestsFell(level, -1);
                    PlanetLife.forTestsForget(server, a.getUUID(), id);
                    hold(level, spot.x(), spot.z(), 4, false);
                    RuntimePlanets.drop(server, r.id());
                })
                .thenWaitUntil(() -> closed(helper, r.id())).thenSucceed();
    }

    /** Over buttes and gullies it still keeps its time, up what is in its way and down again unhurt. */
    @GameTest(template = "floor", batch = "planet_life_rough", timeoutTicks = PATIENCE)
    public static void theGiantKeepsItsTimeOverRoughGround(GameTestHelper helper) {
        PlanetRecipe r = recipe("Banded buttes", "rough", Grade.FAIR, true, Ecology.PLAIN);
        PlanetLevel level = make(helper, r);
        PlanetGiants.forTestsFell(level, -1);
        GiantLoop loop = PlanetGiants.loop(level);
        GiantLoop.Spot mid = loop.at(loop.along(level.getGameTime()) + 50);
        hold(level, mid.x(), mid.z(), 7, true);
        ServerPlayer p = at(helper, level, mid.x(), mid.z());
        p.setInvulnerable(true);
        CreatureEntity[] giant = new CreatureEntity[1];
        double[] from = new double[3];
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue((giant[0] = PlanetGiants.forTestsAppear(level)) != null && giant[0].tickCount > 1, "Waiting for the giant"))
                .thenExecute(() -> {
                    from[0] = loop.nearest(giant[0].getX(), giant[0].getZ());
                    from[1] = level.getGameTime();
                    from[2] = giant[0].getHealth();
                })
                .thenWaitUntil(() -> helper.assertTrue(level.getGameTime() - from[1] > 1200, "Walking"))
                .thenExecute(() -> {
                    CreatureEntity c = giant[0];
                    double now = loop.nearest(c.getX(), c.getZ()), off = Math.abs(loop.ahead(now, loop.along(level.getGameTime()))), on = loop.ahead(from[0], now);
                    helper.assertTrue(c.isAlive() && on > 40 && off < 32 && loop.from(c.getX(), c.getZ()) < 12 && c.getHealth() >= from[2],
                            "A minute on it has walked " + on + " blocks, is " + off + " off its time and " + loop.from(c.getX(), c.getZ()) + " off its line, at " + c.getHealth() + " health");
                    hold(level, mid.x(), mid.z(), 7, false);
                    RuntimePlanets.drop(level.getServer(), r.id());
                })
                .thenWaitUntil(() -> closed(helper, r.id())).thenSucceed();
    }

    /** Its tracks are pressed into the ground where the loop goes, and nothing else about the ground is different. */
    @GameTest(template = "floor", batch = "planet_life_tracks", timeoutTicks = PATIENCE)
    public static void theGiantLeavesTracks(GameTestHelper helper) {
        PlanetRecipe with = recipe("Glow woods", "tracks", Grade.FAIR, true, Ecology.PLAIN), without = recipe("Glow woods", "no-tracks", Grade.FAIR, false, Ecology.PLAIN);
        PlanetLevel a = make(helper, with), b = make(helper, without);
        GiantLoop loop = GiantLoop.of(with);
        int prints = 0, strays = 0;
        for (int k = 0; k < 6; k++) {
            GiantLoop.Spot s = loop.at(loop.length() * k / 6);
            int cx = (int) Math.floor(s.x()) >> 4, cz = (int) Math.floor(s.z()) >> 4;
            Set<Long> trodden = new HashSet<>();
            for (int[] p : GiantLoop.tracks(with, cx, cz)) trodden.add(BlockPos.asLong(p[0], 0, p[1]));
            a.getChunk(cx, cz);
            b.getChunk(cx, cz);
            for (int x = cx * 16; x < cx * 16 + 16; x++) for (int z = cz * 16; z < cz * 16 + 16; z++) {
                BlockPos top = b.getHeightmapPos(Heightmap.Types.OCEAN_FLOOR, new BlockPos(x, 0, z)).below();
                if (a.getBlockState(top).equals(b.getBlockState(top))) continue;
                if (trodden.contains(BlockPos.asLong(x, 0, z))) prints++;
                else strays++;
            }
        }
        helper.assertTrue(prints > 12 && strays == 0, "Its prints show and only they: " + prints + " blocks, and " + strays + " elsewhere");
        RuntimePlanets.drop(a.getServer(), with.id());
        RuntimePlanets.drop(a.getServer(), without.id());
        helper.startSequence().thenWaitUntil(() -> {
            closed(helper, with.id());
            closed(helper, without.id());
        }).thenSucceed();
    }
}
