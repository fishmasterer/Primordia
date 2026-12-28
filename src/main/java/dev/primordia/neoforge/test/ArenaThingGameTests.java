package dev.primordia.neoforge.test;

import dev.primordia.core.arena.ArenaLand;
import dev.primordia.core.arena.ArenaPlan.Spot;
import dev.primordia.core.arena.ArenaThing;
import dev.primordia.core.arena.ArenaWorks;
import dev.primordia.core.arena.ThingBody;
import dev.primordia.core.arena.ThingRule;
import dev.primordia.core.arena.ThingRule.Touch;
import dev.primordia.core.crown.ArenaRules;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.arena.Arena;
import dev.primordia.neoforge.arena.ArenaLevel;
import dev.primordia.neoforge.arena.ArenaThings;
import dev.primordia.neoforge.arena.Arenas;
import dev.primordia.neoforge.entity.Presets;
import dev.primordia.neoforge.form.Forms;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Display;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.Map;
import java.util.Optional;

/** The things in the apexes' arenas at work in the world (docs/arenas.md). */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class ArenaThingGameTests {
    private ArenaThingGameTests() {}

    /** The ground is made on other threads while test ticks race on. */
    private static final int PATIENCE = 60000;

    private static void sees(GameTestHelper helper, ArenaLand land) {
        ServerPlayer p = TestPlayers.mock(helper);
        p.setGameMode(GameType.SURVIVAL);
        p.moveTo(Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(1, 2, 1))));
        p.setOnGround(true);
        Forms.set(p, Optional.of(Presets.ALL.get("starter").apply(p.getUUID())));
        ArenaThings things = new ArenaThings();
        helper.assertTrue(Arenas.begin(land, Map.of(p, List.of()), things) == Arenas.Answer.COMING, "They may go");
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(ArenaLevel.is(p.level()), "Brought to the arena")).thenExecute(p::hasChangedDimension).thenExecuteAfter(ArenaRules.READY + 5, () -> {
            Arena a = Arenas.forTestsArena(p);
            ArenaWorks w = things.works();
            List<ArenaThing> all = a.plan().things();
            for (int i = 0; i < all.size(); i++) {
                ArenaThing t = all.get(i);
                List<Spot> body = ThingBody.of(a.plan(), t);
                if (!t.ready(1)) {
                    helper.assertTrue(w.state(i) == ArenaWorks.State.SPENT, land + ": used up for one: " + t);
                    continue;
                }
                if (body.isEmpty() || ThingRule.of(t.kind()).by().isEmpty()) continue;
                Spot s = body.get(body.size() / 2);
                BlockPos at = a.at(s.x(), s.y(), s.z());
                for (int n = 0; n < ThingRule.of(t.kind()).hits(); n++) {
                    if (ThingRule.of(t.kind()).by().contains(Touch.USED)) things.used(a, p, at);
                    else things.struck(a, p, at);
                }
            }
            for (ArenaThing t : all) if (ThingRule.of(t.kind()).by().contains(Touch.SHAKEN)) things.slammed(a, Vec3.atCenterOf(a.at(t.x(), t.y(), t.z())), 1);
            for (ArenaThing t : all) if (ThingRule.of(t.kind()).by().contains(Touch.BURNT)) things.burned(a, Vec3.atCenterOf(a.at(t.x(), t.y(), t.z())));
            for (int i = 0; i < all.size(); i++) {
                var by = ThingRule.of(all.get(i).kind()).by();
                if (all.get(i).ready(1) && (by.contains(Touch.STRUCK) || by.contains(Touch.USED) || by.contains(Touch.SHAKEN) || by.contains(Touch.BURNT)))
                    helper.assertTrue(w.state(i) == ArenaWorks.State.WARNING, land + ": set off: " + all.get(i) + " " + w.state(i));
            }
        }).thenExecuteAfter(6, () -> {
            Arena a = Arenas.forTestsArena(p);
            boolean moves = a.plan().things().stream().anyMatch(t -> t.ready(1) && !List.of(ThingBody.Motion.STAY, ThingBody.Motion.TIP, ThingBody.Motion.CRUMBLE, ThingBody.Motion.SHUT).contains(ThingBody.motion(t.kind()))
                    && !ThingRule.of(t.kind()).by().equals(java.util.Set.of(Touch.RAMMED)));
            int shown = a.level().getEntitiesOfClass(Display.BlockDisplay.class, new AABB(a.at(0, 0, 0)).inflate(120)).size();
            helper.assertTrue(!moves || shown > 0, land + ": what moves is seen to: " + shown);
        }).thenExecuteAfter(1500, () -> {
            helper.assertTrue(ArenaLevel.is(p.level()), land + ": the arena ran without fault");
            Arena a = Arenas.forTestsArena(p);
            ArenaWorks w = things.works();
            List<ArenaThing> all = a.plan().things();
            for (int i = 0; i < all.size(); i++) {
                ThingRule r = ThingRule.of(all.get(i).kind());
                if (r.by().isEmpty() || !all.get(i).ready(1)) continue;
                helper.assertTrue(w.state(i) == ArenaWorks.State.READY || r.rest() == ThingRule.ONCE, land + ": back again, or used up for good: " + all.get(i) + " " + w.state(i));
                if (w.state(i) != ArenaWorks.State.READY) continue;
                for (Spot s : ThingBody.of(a.plan(), all.get(i))) {
                    String now = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(a.level().getBlockState(a.at(s.x(), s.y(), s.z())).getBlock()).getPath(), was = a.plan().block(s.x(), s.y(), s.z());
                    helper.assertTrue(was.split("\\[")[0].equals(now), land + ": put back as it was: " + all.get(i).kind() + " " + was + ", not " + now);
                }
            }
            Arenas.leave(p);
        }).thenWaitUntil(() -> helper.assertTrue(p.level() == helper.getLevel(), "Home again")).thenSucceed();
    }

    @GameTest(template = "floor", batch = "thingsGrove", timeoutTicks = PATIENCE)
    public static void thingsOfTheGrove(GameTestHelper h) { sees(h, ArenaLand.GROVE); }

    @GameTest(template = "floor", batch = "thingsLake", timeoutTicks = PATIENCE)
    public static void thingsOfTheLake(GameTestHelper h) { sees(h, ArenaLand.LAKE); }

    @GameTest(template = "floor", batch = "thingsCave", timeoutTicks = PATIENCE)
    public static void thingsOfTheCave(GameTestHelper h) { sees(h, ArenaLand.CAVE); }

    @GameTest(template = "floor", batch = "thingsShip", timeoutTicks = PATIENCE)
    public static void thingsOfTheShip(GameTestHelper h) { sees(h, ArenaLand.SHIP); }

    @GameTest(template = "floor", batch = "thingsMesa", timeoutTicks = PATIENCE)
    public static void thingsOfTheMesa(GameTestHelper h) { sees(h, ArenaLand.MESA); }

    @GameTest(template = "floor", batch = "thingsTemple", timeoutTicks = PATIENCE)
    public static void thingsOfTheTemple(GameTestHelper h) { sees(h, ArenaLand.TEMPLE); }

    @GameTest(template = "floor", batch = "thingsWood", timeoutTicks = PATIENCE)
    public static void thingsOfTheWood(GameTestHelper h) { sees(h, ArenaLand.WOOD); }

    @GameTest(template = "floor", batch = "thingsField", timeoutTicks = PATIENCE)
    public static void thingsOfTheField(GameTestHelper h) { sees(h, ArenaLand.FIELD); }

    @GameTest(template = "floor", batch = "thingsHollow", timeoutTicks = PATIENCE)
    public static void thingsOfTheHollow(GameTestHelper h) { sees(h, ArenaLand.HOLLOW); }

    @GameTest(template = "floor", batch = "thingsSavanna", timeoutTicks = PATIENCE)
    public static void thingsOfTheSavanna(GameTestHelper h) { sees(h, ArenaLand.SAVANNA); }

    @GameTest(template = "floor", batch = "thingsSlope", timeoutTicks = PATIENCE)
    public static void thingsOfTheSlope(GameTestHelper h) { sees(h, ArenaLand.SLOPE); }

    @GameTest(template = "floor", batch = "thingsCity", timeoutTicks = PATIENCE)
    public static void thingsOfTheCity(GameTestHelper h) { sees(h, ArenaLand.CITY); }
}
