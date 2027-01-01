package dev.primordia.neoforge.test;

import dev.primordia.core.civ.Scene;
import dev.primordia.core.civ.Scenes;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.mood.MoodState;
import dev.primordia.core.civ.mood.TownMood;
import dev.primordia.core.job.DayRoutine;
import dev.primordia.core.sim.Roles;
import dev.primordia.core.tribe.Tribe;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.Cheer;
import dev.primordia.neoforge.civ.Moods;
import dev.primordia.neoforge.civ.SceneStands;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.civ.TownScenes;
import dev.primordia.neoforge.civ.Towns;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.tribe.TribeDay;
import dev.primordia.neoforge.tribe.TribeSavedData;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

/** Scenes in towns (docs/scenes.md). What may be shown when is in {@code SceneTests}. */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class SceneGameTests {
    private SceneGameTests() {}

    private static final String TALK = "primordia:neighbours", BIRTH = "primordia:new_arrival";

    private record Place(ServerPlayer p, Tribe tribe, Town town, List<CreatureEntity> kin, BlockPos at, long was) {
        /** The day stands still at mid-morning. */
        void hold(GameTestHelper helper) {
            helper.getLevel().setDayTime(was - Math.floorMod(was, 24_000L) + 3_000);
        }

        void done(GameTestHelper helper) {
            helper.getLevel().setDayTime(was);
            TownGameTests.cleanUp(helper, tribe);
        }
    }

    private static Place place(GameTestHelper helper, String name) {
        ServerPlayer p = TestPlayers.mock(helper);
        Tribe tribe = TownGameTests.chief(helper, p);
        dev.primordia.neoforge.stage.Stages.completeCurrent(p);
        Town town = Towns.found(p, TownGameTests.hall(helper, p), name).orElseThrow();
        List<CreatureEntity> kin = MoodGameTests.citizens(helper, tribe, p, 4);
        kin.forEach(c -> c.setInvulnerable(true)); // the founding's fireworks go off beside them
        TownSavedData.get(p.server).putMood(town.id(), MoodState.of(60));
        BlockPos at = helper.absolutePos(new BlockPos(3, 1, 9)); // clear ground of the town's own
        for (BlockPos b : BlockPos.betweenClosed(at.offset(-4, 0, -3), at.offset(4, 3, 4))) helper.getLevel().setBlockAndUpdate(b, Blocks.AIR.defaultBlockState());
        for (BlockPos b : BlockPos.betweenClosed(at.offset(-4, -1, -3), at.offset(4, -1, 4))) helper.getLevel().setBlockAndUpdate(b, Blocks.STONE.defaultBlockState());
        Place out = new Place(p, tribe, town, kin, at, helper.getLevel().getDayTime());
        out.hold(helper);
        return out;
    }

    /** Plays a scene here with everyone out of work again: a town with nothing in store soon gives its idle citizens jobs. */
    private static boolean play(Place w, String id, BlockPos at) {
        TribeSavedData data = TribeSavedData.get(w.p.server);
        Tribe t = data.get(w.tribe.id()).orElseThrow();
        for (CreatureEntity c : w.kin) t = t.withRole(c.getUUID(), Roles.IDLE);
        data.put(t);
        return TownScenes.play(w.p.server, w.town.id(), id, at);
    }

    private static long held(Place w) {
        return w.kin.stream().filter(c -> TownScenes.holds(c.getUUID())).count();
    }

    /** Two free citizens walk to their places, act, and go back to their day. */
    @GameTest(template = "floor", batch = "scene_play", timeoutTicks = 700)
    public static void twoNeighboursTalkAndGoHome(GameTestHelper helper) {
        Place w = place(helper, "Scenehold");
        boolean[] seen = new boolean[2];
        helper.runAfterDelay(60, () -> {
            helper.assertTrue(play(w, TALK, w.at), "It is played");
            helper.assertTrue(held(w) == 2, "by two: " + held(w));
            helper.assertTrue(!play(w, TALK, w.at.offset(3, 0, 0)), "One in each area");
            seen[0] = true;
        });
        helper.onEachTick(() -> {
            w.hold(helper);
            var now = TownScenes.playing(w.town.id());
            if (!now.isEmpty() && now.get(0).begun()) seen[1] = true;
            // An actor who strolled too far off can miss the start, and the scene is given up: it is played again until it has been seen.
            if (now.isEmpty() && seen[0] && !seen[1]) play(w, TALK, w.at);
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(seen[0] && seen[1], "It hasn't begun");
            helper.assertTrue(TownScenes.playing(w.town.id()).isEmpty() && held(w) == 0, "It goes on");
            Tribe t = TribeSavedData.get(w.p.server).get(w.tribe.id()).orElseThrow();
            for (CreatureEntity c : w.kin) helper.assertTrue(TribeDay.doing(c, t) != DayRoutine.Doing.SCENE, "Back to their day");
            w.done(helper);
        });
    }

    /** What a scene is about is a small thing its actors stand beside, gone when they go, and what they do can be read. */
    @GameTest(template = "floor", batch = "scene_prop", timeoutTicks = 700)
    public static void theyMendABarrelTheyStandBeside(GameTestHelper helper) {
        Place w = place(helper, "Mendhold");
        boolean[] seen = new boolean[2];
        int[] inside = new int[1];
        java.util.function.Supplier<List<net.minecraft.world.entity.Display.BlockDisplay>> props = () -> helper.getLevel().getEntitiesOfClass(
                net.minecraft.world.entity.Display.BlockDisplay.class, new AABB(w.at).inflate(2), d -> d.saveWithoutId(new net.minecraft.nbt.CompoundTag()).getCompound("block_state").getString("Name").equals("minecraft:barrel"));
        helper.runAfterDelay(60, () -> seen[0] = play(w, "primordia:mending", w.at));
        helper.onEachTick(() -> {
            w.hold(helper);
            var now = TownScenes.playing(w.town.id());
            // An actor who strolled too far off can miss the start, and the scene is given up: it is played again until it has been seen.
            if (now.isEmpty() && seen[0] && !seen[1]) play(w, "primordia:mending", w.at);
            if (now.isEmpty() || !now.get(0).begun()) return;
            var shown = props.get();
            helper.assertTrue(shown.size() == 1, "One barrel: " + shown.size());
            float wide = shown.get(0).saveWithoutId(new net.minecraft.nbt.CompoundTag()).getCompound("transformation").getList("scale", net.minecraft.nbt.Tag.TAG_FLOAT).getFloat(0);
            helper.assertTrue(Math.abs(wide - Scenes.PROP) < 1e-3, "and a small one: " + wide);
            boolean in = false;
            for (CreatureEntity c : w.kin) if (TownScenes.holds(c.getUUID())) {
                in |= Math.hypot(c.getX() - w.at.getX() - 0.5, c.getZ() - w.at.getZ() - 0.5) < (Scenes.PROP + c.getBbWidth()) / 2 - 0.1;
                seen[1] |= dev.primordia.neoforge.job.Activities.of(c.getUUID()).task().equals("scene.mending");
            }
            inside[0] = in ? inside[0] + 1 : 0; // somebody passing may shove one into it for a moment
            helper.assertTrue(inside[0] < 20, "Nobody stands in it");
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(seen[0], "It was refused, or hasn't begun");
            helper.assertTrue(seen[1], "What they do can't be read");
            helper.assertTrue(TownScenes.playing(w.town.id()).isEmpty() && props.get().isEmpty(), "It goes on");
            w.done(helper);
            helper.succeed();
        });
    }

    /** Whoever is pushed to the far side of a scene's barrel walks round it to their place, not through it. */
    @GameTest(template = "floor", batch = "scene_round", timeoutTicks = 700)
    public static void theyWalkRoundTheBarrel(GameTestHelper helper) {
        Place w = place(helper, "Roundhold");
        CreatureEntity[] pushed = new CreatureEntity[1];
        int[] since = new int[1], inside = new int[1];
        StringBuilder path = new StringBuilder(); // told when it fails: where they went, from the barrel's middle
        Vec3 middle = new Vec3(w.at.getX() + 0.5, w.at.getY(), w.at.getZ() + 0.5);
        boolean[] played = new boolean[1];
        helper.runAfterDelay(60, () -> helper.assertTrue(played[0] = play(w, "primordia:mending", w.at), "It is played"));
        helper.onEachTick(() -> {
            w.hold(helper);
            var now = TownScenes.playing(w.town.id());
            // An actor who strolled too far off can miss the start, and the scene is given up: it is played again until it has begun.
            if (now.isEmpty() && played[0] && pushed[0] == null) play(w, "primordia:mending", w.at);
            if (now.isEmpty() || !now.get(0).begun() || since[0] > 60) return;
            if (pushed[0] == null) {
                pushed[0] = w.kin.stream().filter(c -> TownScenes.holds(c.getUUID())).findFirst().orElseThrow();
                Vec3 off = pushed[0].position().subtract(middle), far = off.scale(2 / off.horizontalDistance()).yRot((float) Math.toRadians(150)); // beside the other one
                pushed[0].moveTo(middle.x + far.x, middle.y, middle.z + far.z);
                for (CreatureEntity c : w.kin) if (!TownScenes.holds(c.getUUID())) c.moveTo(middle.x, middle.y, middle.z - 4); // who isn't in it is out of the way
            }
            since[0]++;
            if (since[0] % 4 == 1) for (CreatureEntity c : w.kin)
                path.append(c == pushed[0] ? " [" : " ").append(String.format(java.util.Locale.ROOT, "%.1f/%.1f", c.getX() - middle.x, c.getZ() - middle.z)).append(c == pushed[0] ? "]" : "");
            if (Math.hypot(pushed[0].getX() - middle.x, pushed[0].getZ() - middle.z) < (Scenes.PROP + pushed[0].getBbWidth()) / 2 - 0.1) inside[0]++;
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(since[0] > 60, "It hasn't begun");
            helper.assertTrue(inside[0] <= 2, "They went through it for so many ticks: " + inside[0] + ", by" + path);
            w.done(helper);
        });
    }

    /** A protest calls its actors away at once; one who can't get to its place ends it after ten seconds. */
    @GameTest(template = "floor", batch = "scene_ends", timeoutTicks = 500)
    public static void aSceneEndsWhenItsActorsAreCalledOrStuck(GameTestHelper helper) {
        Place w = place(helper, "Endhold");
        var server = w.p.server;
        TownSavedData data = TownSavedData.get(server);
        boolean[] hold = {false};
        helper.onEachTick(() -> {
            helper.getLevel().setDayTime(w.was - Math.floorMod(w.was, 24_000L) + 7_000);
            // Held where they stand, away from any place in the scene: the help for the stuck (Unstick) would put them beside theirs within the ten seconds.
            if (hold[0]) for (CreatureEntity c : w.kin) c.moveTo(w.at.getX() + 0.5, w.at.getY(), w.at.getZ() - 5.5);
        });
        helper.runAfterDelay(60, () -> {
            helper.assertTrue(play(w, BIRTH, w.at) && held(w) == 4, "Everyone is in it: " + held(w));
            data.putMood(w.town.id(), new MoodState(30, 0, 4, TownMood.Civic.NONE, MoodState.Timed.NONE,
                    new MoodState.Unrest(MoodState.Kind.PROTEST, data.onlineDays(w.town.id()), 0, false, TownMood.Source.FOOD, -15), java.util.Optional.empty()));
            Moods.tick(server, w.town);
        });
        helper.runAfterDelay(75, () -> {
            helper.assertTrue(held(w) == 0 && TownScenes.playing(w.town.id()).isEmpty(), "A protest comes first: " + held(w));
            data.putMood(w.town.id(), MoodState.of(60));
            Moods.tick(server, w.town);
            for (CreatureEntity c : w.kin) c.setNoAi(true);
            hold[0] = true;
        });
        TownScenes.Playing[] stuck = new TownScenes.Playing[1]; // the town may begin another of its own meanwhile
        helper.runAfterDelay(90, () -> {
            helper.assertTrue(play(w, TALK, w.at) && held(w) == 2, "Another begins: " + held(w) + " " + w.kin.stream().map(c -> c.isAlive() + " " + c.isDowned() + " " + c.getTarget() + " " + TribeDay.doing(c, TribeSavedData.get(server).get(w.tribe.id()).orElseThrow())).toList());
            stuck[0] = TownScenes.playing(w.town.id()).get(0);
        });
        helper.runAfterDelay(210, () -> helper.assertTrue(TownScenes.playing(w.town.id()).contains(stuck[0]), "They try for ten seconds: " + held(w)));
        helper.runAfterDelay(90 + Scenes.GIVE_UP + 20, () -> {
            helper.assertTrue(!TownScenes.playing(w.town.id()).contains(stuck[0]), "and give up");
            w.done(helper);
            helper.succeed();
        });
    }

    /** A member who stands in a joyful circle for three seconds has joined it, and is given nothing to carry off. */
    @GameTest(template = "floor", batch = "scene_join", timeoutTicks = 900)
    public static void joiningACircleLeavesNothingOnTheGround(GameTestHelper helper) {
        Place w = place(helper, "Joinhold");
        w.p.moveTo(w.at.getX() + 0.5, w.at.getY(), w.at.getZ() + 0.5);
        int[] runs = {0};
        helper.onEachTick(() -> {
            w.hold(helper);
            if (helper.getTick() > 60 && runs[0] < 2 && TownScenes.playing(w.town.id()).isEmpty() && play(w, BIRTH, w.at)) runs[0]++;
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(runs[0] == 2 && TownScenes.playing(w.town.id()).isEmpty(), "Two scenes, one after the other: " + runs[0]);
            int cheer = helper.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(w.at).inflate(12), e -> e.getItem().is(Cheer.CHEER.get())).stream().mapToInt(e -> e.getItem().getCount()).sum();
            helper.assertTrue(cheer == 0, "Hearts to be seen, and nothing dropped: " + cheer);
            w.done(helper);
        });
    }

    /** A fire is out at once; two citizens leave their work to wet down what still glows. */
    @GameTest(template = "floor", batch = "scene_fire", timeoutTicks = 900)
    public static void twoCitizensPutOutAFire(GameTestHelper helper) {
        Place w = place(helper, "Firehold");
        w.p.moveTo(w.at.getX() + 0.5, w.at.getY(), w.at.getZ() - 1.5);
        boolean[] seen = new boolean[2];
        List<BlockPos> burned = List.of(w.at.above(1).south(3), w.at.above(1).south(3).east());
        helper.onEachTick(() -> {
            w.hold(helper);
            var now = TownScenes.playing(w.town.id());
            if (!now.isEmpty() && now.get(0).id.equals("primordia:bucket_line")) {
                seen[0] = true;
                seen[1] |= now.get(0).begun() && w.kin.stream().anyMatch(c -> c.tribeTool().equals("water_bucket"));
            }
        });
        helper.runAfterDelay(60, () -> {
            TownScenes.burned(helper.getLevel(), w.town.id(), burned);
            TownScenes.burned(helper.getLevel(), w.town.id(), burned);
            helper.assertTrue(TownScenes.forTestsEmbers(w.town.id()) == 2, "Embers are left, once: " + TownScenes.forTestsEmbers(w.town.id()));
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(seen[0] && seen[1], "Nobody has come yet " + TownScenes.forTestsEmbers(w.town.id()));
            helper.assertTrue(TownScenes.playing(w.town.id()).isEmpty() && TownScenes.forTestsEmbers(w.town.id()) == 0, "It still glows");
            helper.assertTrue(held(w) == 0 && w.kin.stream().noneMatch(c -> c.tribeTool().equals("water_bucket")), "They put the bucket down");
            w.done(helper);
        });
    }

    /** The shipped scenes: all of them sound, and one for everything a scene can go by. */
    @GameTest(template = "floor", batch = "scene_content")
    public static void everythingATownCanBeHasItsScene(GameTestHelper helper) {
        var all = TownScenes.REGISTRY.all();
        helper.assertTrue(all.size() >= 30, "At least thirty: " + all.size());
        Set<String> times = new HashSet<>(), specialities = new HashSet<>(), attitudes = new HashSet<>(), after = new HashSet<>();
        for (Scene s : all.values()) {
            times.add(s.when().time());
            specialities.add(s.when().speciality());
            attitudes.add(s.when().attitude());
            after.add(s.when().after());
        }
        helper.assertTrue(times.equals(Scene.TIMES), "Every hour: " + times);
        helper.assertTrue(specialities.equals(Scene.SPECIALITIES), "Every speciality: " + specialities);
        helper.assertTrue(attitudes.containsAll(Set.of("friendly", "hostile")), "Both attitudes: " + attitudes);
        helper.assertTrue(after.equals(Scene.AFTER), "Everything that can happen: " + new TreeSet<>(after));
        for (double mood : new double[] {5, 30, 55, 90})
            for (String time : List.of("dawn", "day", "dusk", "night")) {
                var m = new Scenes.Moment(mood, time, "any", "neutral", "neutral", Set.of(), Set.of(), true, 6);
                for (int i = 0; i < 50; i++) {
                    var id = Scenes.pick(all, m, List.of(), i / 50.0);
                    helper.assertTrue(id.isPresent() && all.get(id.get()).when().after().equals("none"), "Something at mood " + mood + ", " + time + ", and no protest: " + id);
                }
            }
        helper.succeed();
    }

    /** A stand is set by those who may build, on their own town's land, and is forgotten once broken. */
    @GameTest(template = "floor", batch = "scene_stand")
    public static void aStandKeepsItsSceneAndHour(GameTestHelper helper) {
        Place w = place(helper, "Standhold");
        ServerPlayer stranger = TestPlayers.mock(helper);
        var level = helper.getLevel();
        level.setBlockAndUpdate(w.at, SceneStands.SCENE_STAND.get().defaultBlockState());
        helper.assertTrue(!SceneStands.set(stranger, w.at, false) && SceneStands.at(level, w.at).isEmpty(), "Someone from elsewhere can't set it");
        helper.assertTrue(SceneStands.set(w.p, w.at, false), "The leader can");
        var first = SceneStands.at(level, w.at).orElseThrow();
        SceneStands.set(w.p, w.at, false);
        var second = SceneStands.at(level, w.at).orElseThrow();
        SceneStands.set(w.p, w.at, true);
        var later = SceneStands.at(level, w.at).orElseThrow();
        helper.assertTrue(!second.scene().equals(first.scene()) && second.time().equals("day") && later.scene().equals(second.scene()) && later.time().equals("dusk"), "The next scene, then the next hour: " + later);
        level.removeBlock(w.at, false);
        helper.assertTrue(SceneStands.at(level, w.at).isEmpty(), "Broken, it is forgotten");
        w.done(helper);
        helper.succeed();
    }
}
