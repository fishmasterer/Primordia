package dev.primordia.neoforge.test;

import dev.primordia.core.anim.DeathMotion;
import dev.primordia.core.arena.ArenaLand;
import dev.primordia.core.arena.ArenaPlan.Spot;
import dev.primordia.core.arena.ArenaThing;
import dev.primordia.core.arena.ArenaThing.Kind;
import dev.primordia.core.arena.ArenaWorks;
import dev.primordia.core.arena.Gathering;
import dev.primordia.core.arena.ThingBody;
import dev.primordia.core.arena.ThingRule;
import dev.primordia.core.arena.ThingRule.Shape;
import dev.primordia.core.arena.ThingRule.Touch;
import dev.primordia.core.companion.MoveRules;
import dev.primordia.core.crown.ArenaRules;
import dev.primordia.core.progress.StageGoals;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.arena.Arena;
import dev.primordia.neoforge.arena.ArenaLevel;
import dev.primordia.neoforge.arena.ArenaThings;
import dev.primordia.neoforge.arena.Arenas;
import dev.primordia.neoforge.arena.Gates;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.entity.Presets;
import dev.primordia.neoforge.form.Forms;
import dev.primordia.neoforge.progress.ApexDesigns;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestSequence;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import javax.annotation.Nullable;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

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

    // ---- against the apex ----------------------------------------------------------------------------------------------

    /** One thing after another set off with the apex in it, and what each took. */
    private static final class Trial {
        final GameTestHelper helper;
        final ArenaLand land;
        final ServerPlayer p;
        final Arena a;
        final ArenaThings things;
        final CreatureEntity it;
        final Set<Kind> done = EnumSet.noneOf(Kind.class);
        final StringBuilder told = new StringBuilder();
        /** What the things had done when the one tried now had its turn: the apex may have set off one by itself. */
        double before;
        int i = -1, at, last;
        boolean dazed;
        @Nullable GameTestAssertException wrong;
        Vec3 way = Vec3.ZERO;

        Trial(GameTestHelper helper, ArenaLand land, ServerPlayer p) {
            this.helper = helper;
            this.land = land;
            this.p = p;
            a = Arenas.forTestsArena(p);
            things = (ArenaThings) a.handler();
            it = a.apex();
            p.hasChangedDimension();
        }

        /** What is worth a try: whatever hurts the apex or stops it, one of each. */
        private boolean next() {
            List<ArenaThing> list = things.works().things();
            for (i = 0; i < list.size(); i++) {
                ThingRule r = ThingRule.of(list.get(i).kind());
                if (things.works().state(i) == ArenaWorks.State.READY && r.shape() != Shape.NONE && r.apex() + r.daze() > 0 && done.add(list.get(i).kind())) {
                    at = 0;
                    dazed = false;
                    return true;
                }
            }
            return false;
        }

        /** Whether everything has been tried, or something went wrong. */
        boolean over() {
            try {
                return wrong != null || tick();
            } catch (GameTestAssertException e) { // whoever waits would only try again
                wrong = e;
                return true;
            }
        }

        private boolean tick() {
            if (last == a.time()) return false;
            last = a.time();
            helper.assertTrue(Arenas.phase(p).orElse(null) == Arena.Phase.FIGHT && it.isAlive(), land + ": the fight goes on: " + told);
            p.setHealth(p.getMaxHealth());
            if (i < 0 && !next()) {
                it.setHealth(it.getMaxHealth());
                before = a.thingsDid() / it.getMaxHealth();
                double most = a.hurtApex(0.9, p) / it.getMaxHealth();
                it.setHealth(it.getMaxHealth());
                helper.assertTrue(Math.abs(before + most - ArenaRules.THINGS_CAP) < 0.006 && a.hurtApex(0.1, p) == 0, land + ": all things together take no more than their share: " + most + " after " + before + ": " + told);
                return true;
            }
            ArenaThing t = things.works().things().get(i);
            ThingRule r = ThingRule.of(t.kind());
            boolean rams = r.shape() == Shape.WHO || r.by().equals(Set.of(Touch.RAMMED)) || r.by().equals(Set.of(Touch.RAMMED, Touch.WEIGHT));
            double turn = Math.toRadians(t.turn()), far = r.shape() == Shape.LINE ? 5 : 0;
            if (at++ == 0) {
                before = a.thingsDid() / it.getMaxHealth();
                it.setHealth(it.getMaxHealth());
                way = new Vec3(-Math.sin(turn), 0, Math.cos(turn));
                if (t.kind() == Kind.BARREL) far = r.warn() * 0.3;
            }
            if (rams && things.works().state(i) == ArenaWorks.State.READY) far = Math.max(0, t.reach() + it.getBbWidth() / 2 + 3 - at * 0.7);
            Vec3 stands = a.at(t.x() + 0.5, t.y(), t.z() + 0.5).add(way.scale(far));
            if (r.shape() == Shape.UNDER) stands = new Vec3(stands.x, a.at(0, a.plan().ground(t.x(), t.z()), 0).getY(), stands.z);
            if (r.shape() == Shape.DUG_IN) things.dug(a, true);
            if (things.works().state(i) != ArenaWorks.State.RESTING) {
                it.moveTo(stands.x, stands.y, stands.z, it.getYRot(), 0);
                it.setDeltaMovement(Vec3.ZERO);
                Vec3 off = stands.subtract(way.scale(far + 3));
                p.moveTo(off.x, off.y + 0.5, off.z, 0, 0);
            }
            if (at == 3 && !rams) {
                Touch how = r.by().contains(Touch.USED) ? Touch.USED : r.by().contains(Touch.STRUCK) ? Touch.STRUCK : r.by().contains(Touch.SHOT) ? Touch.SHOT : r.by().contains(Touch.SHAKEN) ? Touch.SHAKEN : null;
                if (how != null) for (int n = 0; n < r.hits(); n++) things.works().touch(how, i, p.getId(), things);
            }
            dazed |= it.combatPhase() == MoveRules.Phase.STUNNED;
            if (at < 25 + r.warn()) return false;
            double took = 1 - it.getHealth() / it.getMaxHealth(), owed = Math.min(r.apex() / 100, ArenaRules.THINGS_CAP - before);
            told.append(t.kind()).append(' ').append(Math.round(took * 1000) / 10.0).append(dazed ? "% dazed, " : "%, ");
            helper.assertTrue(things.works().state(i) != ArenaWorks.State.READY, land + ": it was set off: " + told);
            helper.assertTrue(Math.abs(took - owed) < 0.006, land + ": it took what it should, " + owed + ": " + told);
            helper.assertTrue(dazed || r.daze() + r.hold() == 0, land + ": and it dazed: " + told);
            things.dug(a, false);
            i = -1;
            return false;
        }
    }

    private static ServerPlayer goes(GameTestHelper helper, ArenaLand land) {
        ServerPlayer p = ElementsGameTests.wearing(helper, "gill_slits"); // at home in all of them
        p.setGameMode(GameType.SURVIVAL);
        p.moveTo(Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(1, 2, 1))));
        p.setOnGround(true);
        CreatureEntity apex = helper.spawn(Primordia.CREATURE.get(), new BlockPos(3, 2, 5));
        apex.setGenome(ApexDesigns.load(helper.getLevel(), net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "apex/" + land.design + ".json")));
        apex.setRank(StageGoals.Rank.APEX);
        apex.bossUnstick().setLair(helper.absolutePos(new BlockPos(3, 2, 5)));
        p.interactOn(apex, InteractionHand.MAIN_HAND);
        Gates.answer(p, new Gathering.Answer(Gathering.Act.READY, null));
        helper.assertTrue(Arenas.phase(p).isPresent(), land + ": they may go");
        return p;
    }

    /** Its apex falls: it dies its own death where it fell, and is there until that is over. Then they go home. */
    private static void dies(GameTestSequence test, GameTestHelper helper, ArenaLand land, ServerPlayer p) {
        CreatureEntity[] it = {null};
        int[] seen = {0};
        // The Wreckback may just be holding its door shut, which turns every blow from the front: strike until one lands.
        test.thenExecute(() -> it[0] = Arenas.forTestsArena(p).apex()).thenWaitUntil(() -> {
            p.setHealth(p.getMaxHealth());
            it[0].setHealth(1);
            it[0].invulnerableTime = 0;
            it[0].hurt(p.damageSources().genericKill(), 1000); // one it can't dodge: a player's own hit finds nothing in the middle of a dash
            helper.assertTrue(it[0].isDeadOrDying(), land + ": it falls");
        }).thenExecute(() -> {
            helper.assertTrue(DeathMotion.own(it[0].apexBody()), land + ": it has a death of its own: " + it[0].apexBody());
        }).thenWaitUntil(() -> {
            if (it[0].fallsDead()) seen[0] = Math.max(seen[0], it[0].deathTime);
            helper.assertTrue(it[0].isRemoved(), "Still dying");
        }).thenExecute(() -> {
            int whole = DeathMotion.ticks(it[0].apexBody(), true);
            helper.assertTrue(seen[0] == whole, land + ": it dies to the end of it: " + seen[0] + " of " + whole);
            helper.assertTrue(ArenaLevel.is(p.level()), land + ": and they are there to see it");
            Arenas.leaves(p);
        }).thenSucceed();
    }

    private static void fights(GameTestHelper helper, ArenaLand land) {
        ServerPlayer p = goes(helper, land);
        Trial[] trial = {null};
        dies(helper.startSequence().thenWaitUntil(() -> helper.assertTrue(ArenaLevel.is(p.level()) && Arenas.phase(p).orElse(null) == Arena.Phase.FIGHT, "The fight is on"))
                .thenExecuteAfter(ArenaRules.READY + 5, () -> trial[0] = new Trial(helper, land, p))
                .thenWaitUntil(() -> helper.assertTrue(trial[0].over(), "Still at it"))
                .thenExecute(() -> {
                    if (trial[0].wrong != null) throw trial[0].wrong;
                    System.out.println("Things against the apex of " + land + ": " + trial[0].told);
                }), helper, land, p);
    }

    @GameTest(template = "floor", batch = "apexInGrove", timeoutTicks = PATIENCE)
    public static void thingsOnTheApexOfTheGrove(GameTestHelper h) { fights(h, ArenaLand.GROVE); }

    @GameTest(template = "floor", batch = "apexInLake", timeoutTicks = PATIENCE)
    public static void thingsOnTheApexOfTheLake(GameTestHelper h) { fights(h, ArenaLand.LAKE); }

    @GameTest(template = "floor", batch = "apexInCave", timeoutTicks = PATIENCE)
    public static void thingsOnTheApexOfTheCave(GameTestHelper h) { fights(h, ArenaLand.CAVE); }

    @GameTest(template = "floor", batch = "apexInShip", timeoutTicks = PATIENCE)
    public static void thingsOnTheApexOfTheShip(GameTestHelper h) { fights(h, ArenaLand.SHIP); }

    @GameTest(template = "floor", batch = "apexInMesa", timeoutTicks = PATIENCE)
    public static void thingsOnTheApexOfTheMesa(GameTestHelper h) { fights(h, ArenaLand.MESA); }

    @GameTest(template = "floor", batch = "apexInTemple", timeoutTicks = PATIENCE)
    public static void thingsOnTheApexOfTheTemple(GameTestHelper h) { fights(h, ArenaLand.TEMPLE); }

    @GameTest(template = "floor", batch = "apexInWood", timeoutTicks = PATIENCE)
    public static void thingsOnTheApexOfTheWood(GameTestHelper h) { fights(h, ArenaLand.WOOD); }

    @GameTest(template = "floor", batch = "apexInField", timeoutTicks = PATIENCE)
    public static void thingsOnTheApexOfTheField(GameTestHelper h) { fights(h, ArenaLand.FIELD); }

    @GameTest(template = "floor", batch = "apexInHollow", timeoutTicks = PATIENCE)
    public static void thingsOnTheApexOfTheHollow(GameTestHelper h) { fights(h, ArenaLand.HOLLOW); }

    @GameTest(template = "floor", batch = "apexInSlope", timeoutTicks = PATIENCE)
    public static void thingsOnTheApexOfTheSlope(GameTestHelper h) { fights(h, ArenaLand.SLOPE); }

    @GameTest(template = "floor", batch = "apexInCity", timeoutTicks = PATIENCE)
    public static void thingsOnTheApexOfTheCity(GameTestHelper h) { fights(h, ArenaLand.CITY); }

    /** The Sovereign's own fire catches in the dry grass. */
    @GameTest(template = "floor", batch = "apexInSavanna", timeoutTicks = PATIENCE)
    public static void theSovereignSetsTheDryGrassAlight(GameTestHelper helper) {
        ServerPlayer p = goes(helper, ArenaLand.SAVANNA);
        dies(helper.startSequence().thenWaitUntil(() -> helper.assertTrue(ArenaLevel.is(p.level()) && Arenas.phase(p).orElse(null) == Arena.Phase.FIGHT, "The fight is on")).thenExecute(() -> {
            p.hasChangedDimension();
            p.getAttribute(Attributes.MAX_HEALTH).setBaseValue(1000); // from the first moment, or it may be beaten before the grass is tried
            p.setHealth(p.getMaxHealth());
        }).thenExecuteAfter(ArenaRules.READY + 5, () -> {}).thenWaitUntil(() -> {
            Arena a = Arenas.forTestsArena(p);
            helper.assertTrue(a != null && a.apex() != null, "The fight ended before the grass was alight");
            CreatureEntity it = a.apex();
            ArenaWorks w = ((ArenaThings) a.handler()).works();
            int grass = 0;
            while (w.things().get(grass).kind() != Kind.DRY_GRASS) grass++;
            ArenaThing t = w.things().get(grass);
            p.setHealth(p.getMaxHealth());
            it.setHealth(it.getMaxHealth());
            it.spendMoves(MoveRules.Kind.SWAT, MoveRules.Kind.PRIDE, MoveRules.Kind.CRUNCH);
            Vec3 middle = a.at(t.x() + 0.5, a.plan().ground(t.x(), t.z()), t.z() + 0.5);
            p.moveTo(middle.x, middle.y, middle.z);
            p.setOnGround(true);
            // Its leap can land in reach of them. Held here, they are never shoved clear, and it would only snap and shove until time is up.
            boolean stuck = it.distanceTo(p) < 4 && (it.brain().lastMove() == MoveRules.Kind.SNAP || it.brain().lastMove() == MoveRules.Kind.SHOVE);
            if (it.distanceTo(p) > 14 || stuck) it.moveTo(middle.x + 5, middle.y, middle.z);
            helper.assertTrue(w.state(grass) == ArenaWorks.State.ACTING, "Not alight yet, last move " + it.brain().lastMove());
        }), helper, ArenaLand.SAVANNA, p);
    }
}
