package dev.primordia.neoforge.test;

import dev.primordia.core.companion.ApexMoves;
import dev.primordia.core.companion.BossMoves;
import dev.primordia.core.companion.BossPhases;
import dev.primordia.core.companion.MoveRules;
import dev.primordia.core.companion.MoveRules.Kind;
import dev.primordia.core.companion.MoveRules.Phase;
import dev.primordia.core.progress.StageGoals.Rank;
import dev.primordia.core.wild.spawn.Niche;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.progress.ApexDesigns;
import dev.primordia.neoforge.wild.spawn.WildMark;
import dev.primordia.neoforge.form.EarthClod;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;

/** Boss phases, chains, signatures, an alpha's call and strength by players ({@code BossPhase}, {@code BossBrain}, {@code BossCoop}). */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class BossPhaseGameTests {
    private BossPhaseGameTests() {}

    /** Every move a boss makes, with how long its wind-up and the rest straight after it lasted (0: it went into the next). */
    private static final class Watch {
        static final class Made {
            Kind kind;
            BossMoves.Why why;
            int tell, rest;

            @Override
            public String toString() { return kind + "(" + why + " " + tell + "/" + rest + ")"; }
        }

        final CreatureEntity boss;
        final List<Made> made = new ArrayList<>();
        private int seen;

        Watch(GameTestHelper helper, CreatureEntity boss) {
            this.boss = boss;
            helper.onEachTick(this::tick);
        }

        private void tick() {
            Phase p = boss.combatPhase();
            if (boss.brain().made() > seen) {
                seen = boss.brain().made();
                Made m = new Made();
                m.kind = boss.combatKind();
                m.why = boss.brain().lastWhy();
                made.add(m);
            }
            if (!made.isEmpty()) {
                Made m = made.get(made.size() - 1);
                if (p == Phase.TELL) m.tell++;
                if (p == Phase.RECOVERY) m.rest++;
            }
        }

        /** The moves made so far that are over. */
        List<Made> over() { return boss.combatPhase() == Phase.NONE ? made : made.subList(0, Math.max(0, made.size() - 1)); }
    }

    private static CreatureEntity design(BossStuckGameTests.Arena a, ResourceLocation design) {
        CreatureEntity c = BossBrainGameTests.boss(a, Rank.APEX);
        c.setGenome(ApexDesigns.load(a.level(), design));
        c.getAttribute(Attributes.MAX_HEALTH).setBaseValue(1000);
        c.setHealth(1000);
        c.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(1);
        c.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0.2);
        return c;
    }

    private static void worn(CreatureEntity boss, LivingEntity by, double share) {
        boss.setHealth((float) (boss.getMaxHealth() * share));
        BossBrainGameTests.hit(boss, by, 5);
    }

    private static boolean near(double a, double b, double by) { return Math.abs(a - b) <= by; }

    @GameTest(template = "floor", batch = "phaseRoar", timeoutTicks = 200)
    public static void aGiantRoarsAsItsSecondPhaseStarts(GameTestHelper helper) {
        var a = BossStuckGameTests.Arena.make(helper);
        CreatureEntity boss = BossBrainGameTests.boss(a, Rank.GIANT);
        CreatureEntity foe = BossBrainGameTests.ally(a, a.player(7, 0, 7), 0, 4);
        foe.setNoAi(false);
        foe.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(0);
        foe.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0);
        worn(boss, foe, 0.52);
        var w = new Watch(helper, boss);
        double[] from = {0, 0};
        helper.runAfterDelay(2, () -> {
            helper.assertTrue(boss.phase().now() == 1 && w.made.stream().noneMatch(m -> m.kind == Kind.FURY), "Setup: not yet");
            worn(boss, foe, 0.45);
            boss.addStagger(boss.staggerCapacity() * 0.5);
        });
        helper.onEachTick(() -> {
            if (boss.combatKind() != Kind.FURY || boss.combatPhase() != Phase.TELL) return;
            from[0] = foe.distanceTo(boss);
            from[1] = boss.staggerFill();
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(boss.phase().now() == 2, "It never roared: " + w.made);
            helper.assertTrue(from[1] > 0.3 && boss.staggerFill() < 0.05, "Its stagger bar empties: " + from[1] + " to " + boss.staggerFill());
            var roar = w.made.stream().filter(m -> m.kind == Kind.FURY).findFirst().orElseThrow();
            helper.assertTrue(near(roar.tell, BossPhases.ROAR_TELL_TICKS, 1), "It warned for " + roar.tell);
            helper.assertTrue(near(foe.distanceTo(boss) - from[0], BossPhases.ROAR_PUSH, 1), "Thrown " + (foe.distanceTo(boss) - from[0]) + " blocks");
            a.done(boss, foe);
        });
    }

    @GameTest(template = "floor", batch = "phaseRings", timeoutTicks = 400)
    public static void aWornGiantStompsTwice(GameTestHelper helper) {
        var a = BossStuckGameTests.Arena.make(helper);
        CreatureEntity boss = BossBrainGameTests.boss(a, Rank.GIANT);
        CreatureEntity foe = BossBrainGameTests.ally(a, a.player(0, 0, 20), 0, 3);
        foe.setOnGround(true);
        worn(boss, foe, 0.45);
        List<Long> hits = new ArrayList<>();
        float[] health = {foe.getHealth()};
        helper.onEachTick(() -> {
            if (foe.getHealth() < health[0] && boss.combatKind() == Kind.STOMP) hits.add(helper.getTick());
            health[0] = foe.getHealth();
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(hits.size() >= 2, "Hit by " + hits.size() + " rings, last move " + boss.brain().lastMove());
            helper.assertTrue(hits.get(1) - hits.get(0) == BossPhases.SECOND_RING_TICKS, "Rings at " + hits);
            a.done(boss, foe);
        });
    }

    @GameTest(template = "floor", batch = "phaseEarth", timeoutTicks = 400)
    public static void aWornGiantThrowsEarthAtAShooter(GameTestHelper helper) {
        var a = BossStuckGameTests.Arena.make(helper);
        CreatureEntity boss = BossBrainGameTests.boss(a, Rank.GIANT);
        ServerPlayer p = a.player(0, 0, 20);
        CreatureEntity tank = BossBrainGameTests.ally(a, p, 0, 3), archer = BossBrainGameTests.ally(a, p, 14, 0);
        BossBrainGameTests.hit(boss, archer, 5);
        worn(boss, tank, 0.45);
        float full = archer.getHealth();
        helper.onEachTick(() -> {
            if (helper.getTick() % 20 != 0 || boss.phase().now() < 2) return;
            Arrow arrow = new Arrow(EntityType.ARROW, boss.level());
            arrow.setOwner(archer);
            arrow.setPos(archer.position());
            boss.invulnerableTime = 0;
            boss.hurt(boss.damageSources().arrow(arrow, archer), 3); // off its hide, mostly
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(boss.brain().lastMove() == Kind.EARTH || archer.getHealth() < full, "Last it made a " + boss.brain().lastMove());
            helper.assertTrue(archer.getHealth() < full, "The earth missed");
            helper.assertTrue(a.level().getBlockState(archer.blockPosition()).isAir(), "It leaves no block");
            a.done(boss, tank, archer);
        });
    }

    @GameTest(template = "floor", batch = "phaseChain", timeoutTicks = 600)
    public static void aWornApexChainsTwoMoves(GameTestHelper helper) {
        var a = BossStuckGameTests.Arena.make(helper);
        CreatureEntity boss = BossBrainGameTests.boss(a, Rank.APEX, "primordia:leg_stout", "primordia:mouth_tusks");
        CreatureEntity foe = BossBrainGameTests.ally(a, a.player(0, 0, 20), 0, 2);
        worn(boss, foe, 0.6);
        var w = new Watch(helper, boss);
        helper.succeedWhen(() -> {
            var made = w.over();
            helper.assertTrue(made.size() >= 8, "Still fighting: " + made);
            int chains = 0;
            for (int i = 0; i < made.size(); i++) {
                var m = made.get(i);
                helper.assertTrue(near(m.tell, MoveRules.duration(m.kind, Phase.TELL, MoveRules.Tempo.BOSS, false), 1), "A wind-up cut short: " + made);
                if (m.rest > 0) continue;
                helper.assertTrue(i + 1 < made.size() && made.get(i + 1).rest > 0, "At most two in a chain: " + made);
                var n = made.get(i + 1);
                helper.assertTrue(BossPhases.follows(m.kind, n.kind), "One red at most, and no repeats: " + made);
                helper.assertTrue(near(n.rest, 1.5 * Math.max(m.kind.weight.recovery, n.kind.weight.recovery), 1), "One longer rest at the end: " + made);
                chains++;
            }
            helper.assertTrue(chains >= 2, "It never chained: " + made);
            a.done(boss, foe);
        });
    }

    /** At a fifth of its health this apex makes its signature: these moves with their wind-ups, one rest, and not again soon. */
    private static void signs(GameTestHelper helper, ResourceLocation design, double away, Kind... moves) {
        var a = BossStuckGameTests.Arena.make(helper);
        CreatureEntity boss = design(a, design);
        CreatureEntity foe = BossBrainGameTests.ally(a, a.player(0, 0, 20), 0, away);
        foe.setOnGround(true);
        worn(boss, foe, 0.2);
        var w = new Watch(helper, boss);
        helper.succeedWhen(() -> {
            var signed = w.over().stream().filter(m -> m.why == BossMoves.Why.SIGNATURE).toList();
            helper.assertTrue(signed.size() >= moves.length && signed.get(moves.length - 1).rest > 0, "So far " + w.made + ", " + a.where(boss));
            for (int i = 0; i < moves.length; i++) {
                var m = signed.get(i);
                helper.assertTrue(m.kind == moves[i], "Out of order: " + signed);
                helper.assertTrue(near(m.tell, MoveRules.duration(m.kind, Phase.TELL, MoveRules.Tempo.BOSS, false), 1), "A wind-up cut short: " + signed);
                helper.assertTrue(near(m.rest, i == moves.length - 1 ? BossPhases.SIGNATURE_REST_TICKS : 0, 1), "One rest, at the end: " + signed);
            }
            a.done(boss, foe);
        });
    }

    @GameTest(template = "floor", batch = "signRavager", timeoutTicks = 600)
    public static void theRavagerChargesThreeTimes(GameTestHelper helper) {
        signs(helper, ApexDesigns.BADLANDS, 8, Kind.CHARGE, Kind.CHARGE, Kind.CHARGE);
    }

    @GameTest(template = "floor", batch = "ravagerDust", timeoutTicks = 600)
    public static void theRavagerChargesOutOfItsDust(GameTestHelper helper) {
        var a = BossStuckGameTests.Arena.make(helper);
        CreatureEntity boss = design(a, ApexDesigns.BADLANDS);
        boss.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0);
        CreatureEntity foe = BossBrainGameTests.ally(a, a.player(0, 0, 20), 0, 8);
        foe.setOnGround(true);
        helper.runAfterDelay(165, () -> BossBrainGameTests.hit(boss, foe, 5)); // once it could charge
        var w = new Watch(helper, boss);
        helper.succeedWhen(() -> {
            var made = w.over().stream().map(m -> m.kind).toList();
            int dust = made.indexOf(Kind.DUST_KICK);
            helper.assertTrue(dust >= 0 && made.size() > dust + 1, "So far " + made + ", " + a.where(boss));
            if (made.get(dust + 1) != Kind.CHARGE) helper.fail("No charge out of the dust: " + made);
            a.done(boss, foe);
        });
    }

    @GameTest(template = "floor", batch = "ravagerFurrow", timeoutTicks = 600)
    public static void theRavagersFurrowReachesFarAhead(GameTestHelper helper) {
        var a = BossStuckGameTests.Arena.make(helper);
        CreatureEntity boss = design(a, ApexDesigns.BADLANDS);
        boss.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0);
        CreatureEntity foe = BossBrainGameTests.ally(a, a.player(0, 0, 20), 0, 7), aside = BossBrainGameTests.ally(a, a.player(0, 0, 21), 4, 7);
        foe.setOnGround(true);
        BossBrainGameTests.hit(boss, foe, 5);
        float[] health = {0, 0};
        boolean[] hit = {false, false};
        helper.onEachTick(() -> {
            if (boss.combatKind() != Kind.FURROW) return;
            if (boss.combatPhase() == Phase.TELL) {
                health[0] = foe.getHealth();
                health[1] = aside.getHealth();
            } else {
                hit[0] |= foe.getHealth() < health[0];
                hit[1] |= aside.getHealth() < health[1];
            }
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(hit[0], "No furrow has landed, " + boss.brain().lastMove() + ", " + a.where(boss));
            helper.assertTrue(!hit[1], "It caught someone four blocks to the side");
            a.done(boss, foe, aside);
        });
    }

    @GameTest(template = "floor", batch = "signStalker", timeoutTicks = 600)
    public static void theStalkerFadesThenPouncesTwice(GameTestHelper helper) {
        signs(helper, ApexDesigns.JUNGLE, 7, Kind.FADE, Kind.POUNCE, Kind.POUNCE);
    }

    @GameTest(template = "floor", batch = "signColossus", timeoutTicks = 600)
    public static void theColossusSlamsTwiceInItsBlizzard(GameTestHelper helper) {
        signs(helper, ApexDesigns.SNOWY, 3, Kind.WHITEOUT, Kind.AVALANCHE, Kind.AVALANCHE);
    }

    @GameTest(template = "floor", batch = "stalkerFound", timeoutTicks = 600)
    public static void aHitFindsTheStalkerInTheLeaves(GameTestHelper helper) {
        var a = BossStuckGameTests.Arena.make(helper);
        CreatureEntity boss = design(a, ApexDesigns.JUNGLE);
        CreatureEntity foe = BossBrainGameTests.ally(a, a.player(0, 0, 20), 0, 7);
        worn(boss, foe, 0.2);
        boolean[] hit = {false};
        helper.onEachTick(() -> {
            if (hit[0] || boss.combatKind() != Kind.FADE || boss.combatPhase() != Phase.STRIKE || !boss.isInvisible()) return;
            hit[0] = true;
            BossBrainGameTests.hit(boss, foe, 5);
            helper.assertTrue(!boss.isInvisible() && boss.combatPhase() == Phase.STUNNED, "It stays hidden: " + boss.combatPhase());
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(hit[0] && boss.combatPhase() == Phase.NONE, "Last move " + boss.brain().lastMove() + ", " + a.where(boss));
            helper.assertTrue(boss.brain().lastMove() == Kind.FADE, "It pounced all the same");
            a.done(boss, foe);
        });
    }

    /** This apex, rooted to the spot, with {@code others} always recharging. */
    private static CreatureEntity only(BossStuckGameTests.Arena a, GameTestHelper helper, ResourceLocation design, Kind... others) {
        CreatureEntity boss = design(a, design);
        boss.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0);
        helper.onEachTick(() -> boss.spendMoves(others));
        return boss;
    }

    @GameTest(template = "floor", batch = "stalkerDrop", timeoutTicks = 600)
    public static void theStalkerDropsOnWhereItsTargetIs(GameTestHelper helper) {
        var a = BossStuckGameTests.Arena.make(helper);
        CreatureEntity boss = only(a, helper, ApexDesigns.JUNGLE);
        CreatureEntity foe = BossBrainGameTests.ally(a, a.player(0, 0, 20), 0, 9);
        BossBrainGameTests.hit(boss, foe, 5);
        float full = foe.getHealth();
        double floor = boss.getY();
        double[] top = {0};
        boolean[] gone = {false};
        helper.onEachTick(() -> {
            if (boss.combatKind() != Kind.DROP || boss.combatPhase() != Phase.STRIKE) return;
            top[0] = Math.max(top[0], boss.getY() - floor);
            gone[0] |= boss.isInvisible();
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(foe.getHealth() < full && boss.brain().lastMove() == Kind.DROP, "Last move " + boss.brain().lastMove() + ", up " + top[0] + ", " + a.where(boss));
            helper.assertTrue(top[0] > 5 && gone[0] && !boss.isInvisible(), "Up " + top[0] + ", out of sight " + gone[0]);
            helper.assertTrue(boss.distanceTo(foe) < 3 && Math.abs(boss.getY() - floor) < 0.5, "It came down at " + a.where(boss));
            a.done(boss, foe);
        });
    }

    @GameTest(template = "floor", batch = "stalkerRake", timeoutTicks = 600)
    public static void theStalkerRakesThreeTimesAndItsSnareHolds(GameTestHelper helper) {
        var a = BossStuckGameTests.Arena.make(helper);
        CreatureEntity boss = design(a, ApexDesigns.JUNGLE);
        CreatureEntity foe = BossBrainGameTests.ally(a, a.player(0, 0, 20), 0, 2);
        foe.setOnGround(true);
        BossBrainGameTests.hit(boss, foe, 5);
        List<Long> hits = new ArrayList<>();
        float[] health = {foe.getHealth()};
        boolean[] held = {false};
        helper.onEachTick(() -> {
            if (boss.combatKind() == Kind.RAKE && foe.getHealth() < health[0] && hits.size() < ApexMoves.RAKES) hits.add(helper.getTick());
            if (boss.combatKind() == Kind.SNARE && boss.combatPhase() == Phase.RECOVERY) held[0] |= foe.isPinned();
            health[0] = foe.getHealth();
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(hits.size() == ApexMoves.RAKES && held[0], "Slashes at " + hits + ", held " + held[0] + ", last " + boss.brain().lastMove());
            helper.assertTrue(hits.get(2) - hits.get(0) == 2 * ApexMoves.RAKE_GAP_TICKS, "Slashes at " + hits);
            a.done(boss, foe);
        });
    }

    @GameTest(template = "floor", batch = "colossusSnow", timeoutTicks = 600)
    public static void theColossusSnowReachesTheFarOneLater(GameTestHelper helper) {
        var a = BossStuckGameTests.Arena.make(helper);
        CreatureEntity boss = only(a, helper, ApexDesigns.SNOWY, Kind.HUG, Kind.BOULDER, Kind.DOUBLE_SWIPE);
        ServerPlayer p = a.player(0, 0, 20);
        CreatureEntity near = BossBrainGameTests.ally(a, p, 0, 2.5), far = BossBrainGameTests.ally(a, p, 0, -6);
        near.setOnGround(true);
        far.setOnGround(true);
        far.setTarget(boss);
        BossBrainGameTests.hit(boss, near, 5);
        long[] at = {0, 0};
        float[] health = {near.getHealth(), far.getHealth()};
        helper.onEachTick(() -> {
            if (boss.combatKind() == Kind.AVALANCHE) {
                if (at[0] == 0 && near.getHealth() < health[0]) at[0] = helper.getTick();
                if (at[1] == 0 && far.getHealth() < health[1]) at[1] = helper.getTick();
            }
            health[0] = near.getHealth();
            health[1] = far.getHealth();
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(at[0] > 0 && at[1] > 0, "Hit at " + at[0] + " and " + at[1] + ", last " + boss.brain().lastMove());
            helper.assertTrue(at[1] - at[0] >= 5, "It rolls: " + at[0] + ", " + at[1]);
            a.done(boss, near, far);
        });
    }

    @GameTest(template = "floor", batch = "colossusHug", timeoutTicks = 600)
    public static void aPackBreaksTheColossusHug(GameTestHelper helper) {
        var a = BossStuckGameTests.Arena.make(helper);
        CreatureEntity boss = only(a, helper, ApexDesigns.SNOWY, Kind.AVALANCHE, Kind.BOULDER, Kind.DOUBLE_SWIPE);
        ServerPlayer p = a.player(0, 0, 20);
        CreatureEntity foe = BossBrainGameTests.ally(a, p, 0, 2), friend = BossBrainGameTests.ally(a, p, 0, -3);
        BossBrainGameTests.hit(boss, foe, 5);
        int[] squeezed = {0};
        helper.onEachTick(() -> {
            if (boss.combatKind() != Kind.HUG || boss.combatPhase() != Phase.STRIKE || !foe.isPinned()) return;
            if (++squeezed[0] >= 5) BossBrainGameTests.hit(boss, friend, 200);
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(squeezed[0] >= 5 && boss.combatPhase() == Phase.STUNNED, "Held for " + squeezed[0] + ", " + boss.combatPhase() + ", last " + boss.brain().lastMove());
            helper.assertTrue(squeezed[0] < ApexMoves.HUG_TICKS - 5, "It let go by itself");
            a.done(boss, foe, friend);
        });
    }

    @GameTest(template = "floor", batch = "colossusIce", timeoutTicks = 600)
    public static void parriedIceStunsTheColossus(GameTestHelper helper) {
        var a = BossStuckGameTests.Arena.make(helper);
        CreatureEntity boss = only(a, helper, ApexDesigns.SNOWY);
        ServerPlayer p = a.player(0, 0, 20);
        CreatureEntity foe = BossBrainGameTests.ally(a, p, 0, 10);
        BossBrainGameTests.hit(boss, foe, 5);
        float[] health = {boss.getHealth()};
        boolean[] sent = {false};
        helper.onEachTick(() -> {
            if (sent[0]) return;
            for (EarthClod ice : a.level().getEntitiesOfClass(EarthClod.class, boss.getBoundingBox().inflate(16))) {
                if (ice.distanceTo(foe) > 5) continue;
                p.moveTo(ice.getX(), foe.getY(), ice.getZ());
                health[0] = boss.getHealth();
                ice.parried(p);
                sent[0] = true;
            }
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(sent[0] && boss.combatPhase() == Phase.STUNNED, "Sent back " + sent[0] + ", " + boss.combatPhase() + ", last " + boss.brain().lastMove());
            helper.assertTrue(boss.getHealth() < health[0], "It did no harm");
            helper.assertTrue(a.level().getBlockState(boss.blockPosition()).isAir(), "It leaves no block");
            a.done(boss, foe);
        });
    }

    @GameTest(template = "floor", batch = "ribwalkerReap", timeoutTicks = 600)
    public static void theRibwalkersReapPassesOverWhoeverIsClose(GameTestHelper helper) {
        var a = BossStuckGameTests.Arena.make(helper);
        CreatureEntity boss = only(a, helper, ApexDesigns.SOUL_SAND, Kind.GRASP, Kind.SHROUD);
        ServerPlayer p = a.player(0, 0, 20);
        CreatureEntity close = BossBrainGameTests.ally(a, p, 0, 1.5), far = BossBrainGameTests.ally(a, p, 0, 4);
        far.setTarget(boss);
        BossBrainGameTests.hit(boss, close, 5);
        boolean[] hit = {false, false, false};
        float[] health = {close.getHealth(), far.getHealth()};
        helper.onEachTick(() -> {
            if (boss.combatKind() == Kind.REAP && boss.combatPhase() == Phase.RECOVERY) {
                hit[0] |= close.getHealth() < health[0];
                hit[1] |= far.getHealth() < health[1];
                hit[2] = true;
            } else {
                health[0] = close.getHealth();
                health[1] = far.getHealth();
            }
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(hit[2], "No reap yet, " + boss.brain().lastMove());
            helper.assertTrue(hit[1] && !hit[0], "It caught the far one " + hit[1] + ", the close one " + hit[0]);
            a.done(boss, close, far);
        });
    }

    @GameTest(template = "floor", batch = "ribwalkerHands", timeoutTicks = 600)
    public static void handsComeUpUnderWhoeverStandsStill(GameTestHelper helper) {
        var a = BossStuckGameTests.Arena.make(helper);
        CreatureEntity boss = only(a, helper, ApexDesigns.SOUL_SAND, Kind.SHROUD);
        CreatureEntity foe = BossBrainGameTests.ally(a, a.player(0, 0, 20), 0, 12);
        BossBrainGameTests.hit(boss, foe, 5);
        float full = foe.getHealth();
        helper.succeedWhen(() -> {
            helper.assertTrue(foe.getHealth() < full, "Nothing yet, " + boss.brain().lastMove());
            helper.assertTrue(boss.distanceTo(foe) > 8 && boss.brain().lastMove() == Kind.GRASP, "It was no hand: " + boss.brain().lastMove());
            a.done(boss, foe);
        });
    }

    @GameTest(template = "floor", batch = "ribwalkerRags", timeoutTicks = 600)
    public static void shotsSlideOffTheShroudedRibwalker(GameTestHelper helper) {
        var a = BossStuckGameTests.Arena.make(helper);
        CreatureEntity boss = only(a, helper, ApexDesigns.SOUL_SAND);
        ServerPlayer p = a.player(0, 0, 20);
        CreatureEntity archer = BossBrainGameTests.ally(a, p, 13, 0);
        BossBrainGameTests.hit(boss, archer, 5);
        boolean[] off = {false};
        helper.onEachTick(() -> {
            if (helper.getTick() % 10 != 0) return;
            Arrow arrow = new Arrow(EntityType.ARROW, boss.level());
            arrow.setOwner(archer);
            arrow.setPos(archer.position());
            boss.invulnerableTime = 0;
            float before = boss.getHealth();
            boolean wrapped = boss.brain().lastMove() == Kind.SHROUD && boss.combatPhase() == Phase.NONE;
            boss.hurt(boss.damageSources().arrow(arrow, archer), 10);
            if (!wrapped) return;
            helper.assertTrue(boss.getHealth() == before, "A shot got through its rags");
            off[0] = true;
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(off[0], "Never wrapped, " + boss.brain().lastMove());
            a.done(boss, archer);
        });
    }

    @GameTest(template = "floor", batch = "signRibwalker", timeoutTicks = 600)
    public static void theRibwalkerHowlsThenGlidesTwice(GameTestHelper helper) {
        signs(helper, ApexDesigns.SOUL_SAND, 5, Kind.ROAR, Kind.POUNCE, Kind.POUNCE);
    }

    @GameTest(template = "floor", batch = "signOldRime", timeoutTicks = 600)
    public static void aPlanetsApexMakesItsHeaviestMoveTwice(GameTestHelper helper) {
        Kind heavy = BossPhases.heaviest(List.of(Kind.SNAP, Kind.STOMP, Kind.GORE_SWEEP));
        signs(helper, ResourceLocation.fromNamespaceAndPath("primordia", "apex/brumal.json"), 3, heavy, heavy);
    }

    @GameTest(template = "floor", batch = "signUndertow", timeoutTicks = 600)
    public static void undertowPullsThenBites(GameTestHelper helper) {
        signs(helper, ApexDesigns.SELKE, 5, Kind.PULL, Kind.SNAP);
    }

    @GameTest(template = "floor", batch = "signHighwing", timeoutTicks = 600)
    public static void highwingDivesThenRakes(GameTestHelper helper) {
        signs(helper, ApexDesigns.LOFT, 8, Kind.CHARGE, Kind.DOUBLE_SWIPE);
    }

    /** Both halves of a double swipe do harm, and as much as each other: the second doesn't come while the first still protects. */
    private static void swipesTwice(GameTestHelper helper, BossStuckGameTests.Arena a, CreatureEntity boss, CreatureEntity foe) {
        List<Float> hits = new ArrayList<>();
        float[] health = {foe.getHealth()};
        helper.onEachTick(() -> {
            float now = foe.getHealth();
            boolean swiping = boss.combatKind() == Kind.DOUBLE_SWIPE;
            if (swiping && boss.combatPhase() == Phase.TELL) hits.clear(); // each swipe on its own
            else if (swiping && now < health[0]) hits.add(health[0] - now);
            health[0] = now;
        });
        var w = new Watch(helper, boss);
        helper.succeedWhen(() -> {
            helper.assertTrue(w.over().stream().anyMatch(m -> m.kind == Kind.DOUBLE_SWIPE && m.rest > 0), "No double swipe yet: " + w.made);
            if (hits.size() != 2 || Math.abs(hits.get(0) - hits.get(1)) > 0.1) helper.fail("The swipes took " + hits + ", " + a.where(boss));
            a.done(boss, foe);
        });
    }

    @GameTest(template = "floor", batch = "swipeClaws", timeoutTicks = 400)
    public static void bothSwipesOfClawsLand(GameTestHelper helper) {
        var a = BossStuckGameTests.Arena.make(helper);
        CreatureEntity boss = BossBrainGameTests.boss(a, Rank.APEX, "primordia:arm_claw");
        var body = boss.genome().orElseThrow();
        boss.setGenome(body.withParts(body.parts().stream().filter(p -> p.partId().equals("primordia:arm_claw")).toList()));
        boss.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(1);
        boss.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0);
        CreatureEntity foe = BossBrainGameTests.ally(a, a.player(0, 0, 20), 0, 2);
        BossBrainGameTests.hit(boss, foe, 5);
        swipesTwice(helper, a, boss, foe);
    }

    @GameTest(template = "floor", batch = "swipeRake", timeoutTicks = 600)
    public static void bothSwipesOfHighwingsRakeLand(GameTestHelper helper) {
        var a = BossStuckGameTests.Arena.make(helper);
        CreatureEntity boss = design(a, ApexDesigns.LOFT);
        CreatureEntity foe = BossBrainGameTests.ally(a, a.player(0, 0, 20), 0, 8);
        foe.setOnGround(true);
        worn(boss, foe, 0.2);
        swipesTwice(helper, a, boss, foe);
    }

    @GameTest(template = "floor", batch = "pullFar", timeoutTicks = 400)
    public static void thePullDrawsIn(GameTestHelper helper) {
        var a = BossStuckGameTests.Arena.make(helper);
        CreatureEntity boss = design(a, ApexDesigns.SELKE);
        boss.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0);
        CreatureEntity foe = BossBrainGameTests.ally(a, a.player(8, 0, 8), 0, 7);
        foe.setNoAi(false);
        foe.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0);
        worn(boss, foe, 0.2);
        double[] from = {0}, health = {0};
        long[] at = {-1};
        helper.onEachTick(() -> {
            if (boss.combatKind() == Kind.PULL && boss.combatPhase() == Phase.TELL) {
                foe.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(0); // it kept its place through the roar
                from[0] = foe.distanceTo(boss);
                health[0] = foe.getHealth();
                at[0] = helper.getTick();
            }
            // The bite's wind-up is 14 ticks, and the pull is over by then.
            if (at[0] < 0 || helper.getTick() != at[0] + 13) return;
            double moved = from[0] - foe.distanceTo(boss);
            helper.assertTrue(near(moved, 4, 1), "Drawn in " + moved + " blocks from " + from[0]);
            helper.assertTrue(foe.getHealth() >= health[0], "The pull itself does no harm");
            a.done(boss, foe);
        });
    }

    @GameTest(template = "floor", batch = "diveOpen", timeoutTicks = 600)
    public static void highwingIsOpenAfterADive(GameTestHelper helper) {
        var a = BossStuckGameTests.Arena.make(helper);
        CreatureEntity boss = design(a, ApexDesigns.LOFT);
        boss.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0);
        CreatureEntity foe = BossBrainGameTests.ally(a, a.player(0, 0, 20), 0, 9);
        helper.runAfterDelay(165, () -> BossBrainGameTests.hit(boss, foe, 5)); // once it could charge
        var w = new Watch(helper, boss);
        int[] air = {0}, most = {0};
        double[] high = {0};
        float[] shot = {-1};
        helper.onEachTick(() -> {
            air[0] = boss.onGround() ? 0 : air[0] + 1;
            most[0] = Math.max(most[0], air[0]);
            high[0] = Math.max(high[0], boss.getY() - a.mid().getY());
            if (shot[0] >= 0 || boss.getY() - a.mid().getY() < 4) return;
            float before = boss.getHealth();
            boss.invulnerableTime = 0;
            Arrow arrow = new Arrow(EntityType.ARROW, boss.level());
            arrow.setOwner(foe);
            arrow.setPos(foe.position());
            boss.hurt(boss.damageSources().arrow(arrow, foe), 10);
            shot[0] = before - boss.getHealth();
            helper.assertTrue(shot[0] > 0 && shot[0] <= 5 && boss.combatPhase() != Phase.STUNNED, "A shot does half and doesn't bring it down: " + shot[0]);
        });
        helper.succeedWhen(() -> {
            var dive = w.over().stream().filter(m -> m.kind == Kind.CHARGE).findFirst();
            helper.assertTrue(dive.isPresent() && dive.get().rest > 0, "No dive yet: " + w.made);
            helper.assertTrue(high[0] > 4, "It left the ground: " + high[0]);
            helper.assertTrue(most[0] <= dev.primordia.core.companion.WaterAndAir.AIR_MAX_TICKS, "In the air for " + most[0]);
            helper.assertTrue(near(dive.get().rest, 40, 1), "It rested for " + dive.get().rest);
            helper.assertTrue(foe.getHealth() < 1000 && shot[0] > 0, "It landed on someone standing still, and was shot on the way");
            a.done(boss, foe);
        });
    }

    /** One surge from the middle of a pool this long towards someone in or past it. */
    private static void surges(GameTestHelper helper, int pool, double foeAt, int rest) {
        var a = BossStuckGameTests.Arena.make(helper);
        a.fill(-4, -3, -4, 4, -1, pool, net.minecraft.world.level.block.Blocks.WATER);
        CreatureEntity boss = design(a, ApexDesigns.SELKE);
        boss.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0);
        CreatureEntity foe = BossBrainGameTests.ally(a, a.player(0, 0, 21), 0, foeAt);
        Vec3 middle = boss.position().add(0, -1.5, 0);
        helper.runAfterDelay(165, () -> { // once it could charge; it may have climbed out meanwhile
            boss.moveTo(middle);
            BossBrainGameTests.hit(boss, foe, 5);
        });
        var w = new Watch(helper, boss);
        helper.onEachTick(() -> {
            if (boss.combatKind() == Kind.CHARGE && boss.combatPhase() == Phase.STRIKE) foe.moveTo(foe.getX() + 0.7, foe.getY(), foe.getZ()); // aside, so it misses
        });
        helper.succeedWhen(() -> {
            var surge = w.over().stream().filter(m -> m.kind == Kind.CHARGE).findFirst();
            helper.assertTrue(surge.isPresent() && surge.get().rest > 0, "No surge yet: " + w.made + " " + a.where(boss));
            helper.assertTrue(near(surge.get().rest, rest, 1), "It rested for " + surge.get().rest + ", in water " + boss.isInWater() + " " + a.where(boss));
            a.done(boss, foe);
        });
    }

    @GameTest(template = "floor", batch = "surgeShore", timeoutTicks = 600)
    public static void aSurgeOntoTheShoreBeachesUndertow(GameTestHelper helper) { surges(helper, 8, 9, 40); }

    @GameTest(template = "floor", batch = "surgeOpen", timeoutTicks = 600)
    public static void aSurgeInOpenWaterEndsInAnOrdinaryRest(GameTestHelper helper) { surges(helper, 23, 7, 24); }

    @GameTest(template = "floor", batch = "swimReach", timeoutTicks = 200)
    public static void aSwimmerIsInUndertowsReach(GameTestHelper helper) {
        var a = BossStuckGameTests.Arena.make(helper);
        // Water behind bars: no way there on foot or by leap.
        a.fill(5, 0, -3, 11, 7, 3, net.minecraft.world.level.block.Blocks.IRON_BARS);
        a.fill(6, 0, -2, 10, 6, 2, net.minecraft.world.level.block.Blocks.WATER);
        CreatureEntity boss = design(a, ApexDesigns.SELKE);
        boss.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0);
        CreatureEntity swimmer = BossBrainGameTests.ally(a, a.player(0, 0, 20), 8, 0);
        BossBrainGameTests.hit(boss, swimmer, 5);
        helper.onEachTick(() -> {
            if (swimmer.isInWater()) helper.assertFalse(boss.closedHide().closedTo(swimmer), "Shut out at " + helper.getTick());
        });
        helper.runAfterDelay(150, () -> {
            helper.assertTrue(swimmer.isInWater(), "Setup: in water");
            a.done(boss, swimmer);
        });
    }

    @GameTest(template = "floor", batch = "phaseCall", timeoutTicks = 200)
    public static void anAlphaCallsItsHerdOnce(GameTestHelper helper) {
        var a = BossStuckGameTests.Arena.make(helper);
        CreatureEntity alpha = BossBrainGameTests.boss(a, Rank.ALPHA), near = BossBrainGameTests.boss(a, Rank.NORMAL), far = BossBrainGameTests.boss(a, Rank.NORMAL);
        near.moveTo(alpha.position().add(9, 0, 0));
        far.moveTo(alpha.position().add(0, 0, -22));
        long now = a.level().getGameTime();
        for (var c : List.of(alpha, near, far)) c.setWildMark(new WildMark(4242, "test_grazers", Niche.Context.LAND, now));
        CreatureEntity foe = BossBrainGameTests.ally(a, a.player(0, 0, 20), 0, 2);
        worn(alpha, foe, 0.6);
        helper.runAfterDelay(20, () -> {
            helper.assertTrue(near.getTarget() != foe, "Not yet");
            worn(alpha, foe, 0.45);
        });
        helper.runAfterDelay(25, () -> {
            helper.assertTrue(near.getTarget() == foe, "The herd didn't come");
            helper.assertTrue(far.getTarget() != foe, "Too far to hear");
            near.setTarget(null);
        });
        helper.runAfterDelay(35, () -> {
            helper.assertTrue(near.getTarget() != foe, "Only once");
            helper.assertTrue(alpha.phase().now() == 1 && alpha.brain().lastWhy() != BossMoves.Why.PHASE, "An alpha has one phase");
            a.done(alpha, near, far, foe);
        });
    }

    @GameTest(template = "floor", batch = "phaseCoop", timeoutTicks = 200)
    public static void eachMorePlayerMakesABossTougher(GameTestHelper helper) {
        var a = BossStuckGameTests.Arena.make(helper);
        CreatureEntity boss = BossBrainGameTests.boss(a, Rank.APEX);
        boss.getAttribute(Attributes.MAX_HEALTH).setBaseValue(500);
        boss.setHealth(450);
        ServerPlayer one = a.player(3, 0, 0), two = a.player(-3, 0, 0), three = a.player(0, 0, 3);
        BossBrainGameTests.hit(boss, one, 5);
        helper.assertTrue(boss.getMaxHealth() == 500, "One player changes nothing");
        boss.addStagger(boss.staggerCapacity() * 0.4);
        double stagger = boss.staggerFill(), share = boss.getHealth() / 500;
        BossBrainGameTests.hit(boss, two, 5);
        BossBrainGameTests.hit(boss, two, 5);
        helper.assertTrue(near(boss.getMaxHealth(), 900, 0.1), "Two make it 80% tougher: " + boss.getMaxHealth());
        helper.assertTrue(near(boss.getHealth() / boss.getMaxHealth(), share, 0.05), "Its share of health stays: " + share + ", " + boss.getHealth());
        helper.assertTrue(near(boss.staggerFill(), stagger, 0.06), "And of stagger: " + stagger + ", " + boss.staggerFill());
        double took = BossBrainGameTests.hit(boss, one, 5);
        BossBrainGameTests.hit(boss, three, 5);
        helper.assertTrue(near(boss.getMaxHealth(), 1300, 0.1), "Three make it 1300, past vanilla's limit of 1024: " + boss.getMaxHealth());
        double less = BossBrainGameTests.hit(boss, one, 5);
        helper.assertTrue(near(less, took, 0.01), "So a hit still takes as much: " + took + ", " + less);
        double left = boss.getHealth() / boss.getMaxHealth();
        for (ServerPlayer p : List.of(one, two, three)) p.setHealth(0);
        helper.runAfterDelay(15, () -> {
            helper.assertTrue(boss.getMaxHealth() == 500, "The fight is over: " + boss.getMaxHealth());
            helper.assertTrue(boss.getHealth() / 500 > left - 0.01 && boss.getHealth() / 500 < left + 0.15, "Its share of health stays, and it starts to recover: " + left + ", " + boss.getHealth());
            a.done(boss);
        });
    }
    private static double blow(CreatureEntity boss, LivingEntity by, float amount) {
        float before = boss.getHealth();
        boss.hurt(by instanceof ServerPlayer p ? boss.damageSources().playerAttack(p) : boss.damageSources().mobAttack(by), amount);
        return before - boss.getHealth();
    }

    @GameTest(template = "floor", batch = "bossSides", timeoutTicks = 200)
    public static void friendsBlowsDontCancelOnABoss(GameTestHelper helper) {
        var a = BossStuckGameTests.Arena.make(helper);
        CreatureEntity boss = BossBrainGameTests.boss(a, Rank.APEX), wild = BossBrainGameTests.boss(a, Rank.NORMAL);
        ServerPlayer one = a.player(3, 0, 0), two = a.player(3, 0, 1);
        CreatureEntity pet = BossBrainGameTests.ally(a, two, 3, 2);
        // Both have fought it already, so its health doesn't grow in between.
        BossBrainGameTests.hit(boss, one, 5);
        BossBrainGameTests.hit(boss, two, 5);
        boss.invulnerableTime = 0;
        double first = blow(boss, one, 10), again = blow(boss, one, 10), friend = blow(boss, two, 10);
        helper.assertTrue(first > 0 && again == 0, "One player has to wait half a second: " + first + ", " + again);
        helper.assertTrue(friend > first * 0.5, "A friend's blow lands at the same moment: " + friend);
        helper.assertTrue(blow(boss, pet, 8) == 0 && blow(boss, two, 10) == 0 && blow(boss, one, 10) == 0, "But a pack shares its player's half second, and nobody's is lifted");
        helper.assertTrue(blow(wild, one, 10) > 0 && blow(wild, two, 10) == 0, "Anything else is hurt as it always was");
        helper.runAfterDelay(11, () -> {
            helper.assertTrue(blow(boss, one, 10) > 0 && blow(boss, two, 10) > 0, "Both can strike again");
            a.done(boss, wild, pet);
        });
    }

    @GameTest(template = "floor", batch = "bossLights", timeoutTicks = 800)
    public static void anApexWithOnlyJawsDoesNotOnlySnap(GameTestHelper helper) {
        var a = BossStuckGameTests.Arena.make(helper);
        CreatureEntity boss = design(a, ApexDesigns.SELKE);
        CreatureEntity foe = BossBrainGameTests.ally(a, a.player(0, 0, 20), 0, 3);
        BossBrainGameTests.hit(boss, foe, 5);
        var w = new Watch(helper, boss);
        helper.succeedWhen(() -> {
            var made = w.over();
            helper.assertTrue(made.size() >= 12, "Still fighting: " + made);
            int lights = 0;
            for (var m : made) {
                lights = m.kind.weight == MoveRules.Weight.LIGHT ? lights + 1 : 0;
                helper.assertTrue(lights <= BossMoves.LIGHTS, "Too many light moves running: " + made);
            }
            a.done(boss, foe);
        });
    }

    @GameTest(template = "floor", batch = "bossRoarPack", timeoutTicks = 200)
    public static void aBossRoarLeavesCompanionsABite(GameTestHelper helper) {
        var a = BossStuckGameTests.Arena.make(helper);
        CreatureEntity boss = BossBrainGameTests.boss(a, Rank.APEX), pet = BossBrainGameTests.ally(a, a.player(0, 0, 20), 0, 3);
        boss.setTarget(pet);
        boss.roarForTest();
        var weak = pet.getEffect(net.minecraft.world.effect.MobEffects.WEAKNESS);
        helper.assertTrue(weak != null && weak.getAmplifier() == 0, "Weakness I from a boss: " + weak);
        pet.removeAllEffects();
        CreatureEntity wild = BossBrainGameTests.boss(a, Rank.NORMAL);
        wild.setTarget(pet);
        wild.roarForTest();
        weak = pet.getEffect(net.minecraft.world.effect.MobEffects.WEAKNESS);
        helper.assertTrue(weak != null && weak.getAmplifier() == 1, "Weakness II from anything else, as before: " + weak);
        a.done(boss, wild, pet);
    }
}
