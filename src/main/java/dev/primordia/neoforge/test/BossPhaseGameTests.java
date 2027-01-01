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

    /** An apex's health and stagger bars say whose they are, so that a client draws its own bar with the stagger under it. */
    @GameTest(template = "floor", batch = "apexBar", timeoutTicks = 100)
    public static void anApexsBarsNameItsBody(GameTestHelper helper) {
        var a = BossStuckGameTests.Arena.make(helper);
        ServerPlayer near = a.player(7, 0, 7);
        CreatureEntity boss = design(a, ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "apex/swamp.json"));
        helper.succeedWhen(() -> {
            var bars = boss.bossBars();
            helper.assertTrue(bars.size() == 2 && bars.stream().allMatch(b -> b.getPlayers().contains(near)), "Both bars show");
            String mark = bars.get(1).getName().getStyle().getInsertion();
            helper.assertTrue("mire".equals(dev.primordia.core.look.BossBarLook.body(bars.get(0).getName().getStyle().getInsertion())), "The health bar names its body");
            helper.assertTrue(dev.primordia.core.look.BossBarLook.staggers(mark, bars.get(0).getId()), "The stagger bar names its health bar: " + mark);
        });
    }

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
    public static void oldRimesHerdRunsThenItDoes(GameTestHelper helper) {
        signs(helper, ApexDesigns.BRUMAL, 5, Kind.HERD, Kind.CHARGE);
    }

    @GameTest(template = "floor", batch = "signStillwarden", timeoutTicks = 600)
    public static void theStillwardenGoesDarkThenStabsTwice(GameTestHelper helper) {
        signs(helper, ApexDesigns.HUSH, 4, Kind.BLACKOUT, Kind.STILTS, Kind.STILTS);
    }

    @GameTest(template = "floor", batch = "signCinderback", timeoutTicks = 600)
    public static void cinderbackErupts(GameTestHelper helper) {
        signs(helper, ApexDesigns.SCALD, 5, Kind.ERUPT);
    }

    /** When, in ticks from its strike on, this one is first hurt by {@code k}, or -1. */
    private static final class HurtBy {
        private final long[] at;
        private long struck = -1;
        private boolean over;

        HurtBy(GameTestHelper helper, CreatureEntity boss, Kind k, LivingEntity... foes) {
            at = new long[foes.length];
            java.util.Arrays.fill(at, -1);
            float[] health = new float[foes.length];
            for (int i = 0; i < foes.length; i++) health[i] = foes[i].getHealth();
            helper.onEachTick(() -> {
                boolean on = boss.combatKind() == k && boss.combatPhase() == Phase.STRIKE;
                if (on && struck < 0) struck = helper.getTick();
                if (struck >= 0 && !on) {
                    // The last blow lands as the strike ends.
                    if (!over) for (int i = 0; i < foes.length; i++) if (at[i] < 0 && foes[i].getHealth() < health[i]) at[i] = helper.getTick() - struck;
                    over = true;
                }
                for (int i = 0; i < foes.length; i++) {
                    if (on && at[i] < 0 && foes[i].getHealth() < health[i]) at[i] = helper.getTick() - struck;
                    if (struck < 0) health[i] = foes[i].getHealth();
                }
            });
        }

        @Override public String toString() { return "struck at " + struck + ", over " + over + ", hurt after " + java.util.Arrays.toString(at); }
    }

    /** One that stands still where it is put, and counts as in the fight. */
    private static CreatureEntity stands(BossStuckGameTests.Arena a, ServerPlayer p, CreatureEntity boss, double x, double z) {
        CreatureEntity c = BossBrainGameTests.ally(a, p, x, z);
        c.setOnGround(true);
        c.setTarget(boss);
        return c;
    }

    /** Falls and can be pushed, but does nothing by itself. */
    private static void loose(CreatureEntity c) {
        c.goalSelector.removeAllGoals(g -> true);
        c.targetSelector.removeAllGoals(g -> true);
        c.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0);
        c.setNoAi(false);
    }

    @GameTest(template = "floor", batch = "wardenLegs", timeoutTicks = 600)
    public static void theStillwardensLegsComeDownThreeTimes(GameTestHelper helper) {
        var a = BossStuckGameTests.Arena.make(helper);
        CreatureEntity boss = only(a, helper, ApexDesigns.HUSH, Kind.LANTERN, Kind.DUST_STEP);
        CreatureEntity foe = stands(a, a.player(0, 0, 20), boss, 0, 4);
        BossBrainGameTests.hit(boss, foe, 5);
        List<Long> hits = new ArrayList<>();
        float[] health = {foe.getHealth()};
        helper.onEachTick(() -> {
            if (boss.combatKind() == Kind.STILTS && foe.getHealth() < health[0] && hits.size() < ApexMoves.STILT_STABS) hits.add(helper.getTick());
            health[0] = foe.getHealth();
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(hits.size() == ApexMoves.STILT_STABS, "Legs down at " + hits + ", last " + boss.brain().lastMove());
            helper.assertTrue(hits.get(2) - hits.get(0) == 2 * ApexMoves.STILT_GAP_TICKS, "Legs down at " + hits);
            a.done(boss, foe);
        });
    }

    @GameTest(template = "floor", batch = "wardenLight", timeoutTicks = 600)
    public static void aStoneStopsTheStillwardensLight(GameTestHelper helper) {
        var a = BossStuckGameTests.Arena.make(helper);
        CreatureEntity boss = only(a, helper, ApexDesigns.HUSH, Kind.STILTS, Kind.DUST_STEP);
        ServerPlayer p = a.player(0, 0, 20);
        CreatureEntity ahead = stands(a, p, boss, 0, 6), hidden = stands(a, p, boss, 5, 6), behind = stands(a, p, boss, 0, -5);
        a.fill(3, 0, 3, 4, 2, 5, net.minecraft.world.level.block.Blocks.STONE);
        BossBrainGameTests.hit(boss, ahead, 5);
        var w = new HurtBy(helper, boss, Kind.LANTERN, ahead, hidden, behind);
        helper.succeedWhen(() -> {
            helper.assertTrue(w.over && w.at[0] >= 0, "The light: " + w + ", last " + boss.brain().lastMove());
            helper.assertTrue(w.at[1] < 0 && w.at[2] < 0, "It touched someone behind a stone or behind it: " + w);
            helper.assertTrue(ahead.getRemainingFireTicks() > 0, "It doesn't burn");
            a.done(boss, ahead, hidden, behind);
        });
    }

    @GameTest(template = "floor", batch = "wardenStep", timeoutTicks = 600)
    public static void theStillwardenFloatsToWhereItsTargetWas(GameTestHelper helper) {
        var a = BossStuckGameTests.Arena.make(helper);
        CreatureEntity boss = only(a, helper, ApexDesigns.HUSH, Kind.STILTS, Kind.LANTERN);
        CreatureEntity foe = stands(a, a.player(0, 0, 20), boss, 0, 9);
        BossBrainGameTests.hit(boss, foe, 5);
        double floor = boss.getY();
        double[] top = {0};
        helper.onEachTick(() -> top[0] = Math.max(top[0], boss.getY() - floor));
        var w = new HurtBy(helper, boss, Kind.DUST_STEP, foe);
        helper.succeedWhen(() -> {
            helper.assertTrue(w.over && w.at[0] > ApexMoves.STEP_TICKS / 2, "The step: " + w + ", last " + boss.brain().lastMove() + ", " + a.where(boss));
            helper.assertTrue(top[0] > 2.5 && boss.distanceTo(foe) < 4 && Math.abs(boss.getY() - floor) < 0.5, "Up " + top[0] + ", down at " + a.where(boss));
            a.done(boss, foe);
        });
    }

    @GameTest(template = "floor", batch = "undertowWave", timeoutTicks = 600)
    public static void undertowsWaveRollsOutAhead(GameTestHelper helper) {
        var a = BossStuckGameTests.Arena.make(helper);
        CreatureEntity boss = only(a, helper, ApexDesigns.SELKE, Kind.DEATH_ROLL, Kind.CHARGE);
        ServerPlayer p = a.player(0, 0, 20);
        CreatureEntity near = stands(a, p, boss, 0, 3), far = stands(a, p, boss, 0, 9), behind = stands(a, p, boss, 0, -5);
        BossBrainGameTests.hit(boss, near, 5);
        var w = new HurtBy(helper, boss, Kind.TAIL_WAVE, near, far, behind);
        helper.succeedWhen(() -> {
            helper.assertTrue(w.over && w.at[0] >= 0 && w.at[1] - w.at[0] >= 8, "The wave: " + w + ", last " + boss.brain().lastMove());
            helper.assertTrue(w.at[2] < 0, "It rolled backwards: " + w);
            a.done(boss, near, far, behind);
        });
    }

    @GameTest(template = "floor", batch = "undertowRoll", timeoutTicks = 600)
    public static void aPackBreaksUndertowsRoll(GameTestHelper helper) {
        var a = BossStuckGameTests.Arena.make(helper);
        CreatureEntity boss = only(a, helper, ApexDesigns.SELKE, Kind.TAIL_WAVE, Kind.CHARGE);
        ServerPlayer p = a.player(0, 0, 20);
        CreatureEntity foe = BossBrainGameTests.ally(a, p, 0, 2), friend = BossBrainGameTests.ally(a, p, 0, -3);
        BossBrainGameTests.hit(boss, foe, 5);
        int[] held = {0};
        helper.onEachTick(() -> {
            if (boss.combatKind() != Kind.DEATH_ROLL || boss.combatPhase() != Phase.STRIKE || !foe.isPinned()) return;
            if (++held[0] >= 5) BossBrainGameTests.hit(boss, friend, 200);
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(held[0] >= 5 && boss.combatPhase() == Phase.STUNNED, "Held for " + held[0] + ", " + boss.combatPhase() + ", last " + boss.brain().lastMove());
            helper.assertTrue(held[0] < ApexMoves.ROLL_TICKS - 5, "It let go by itself");
            a.done(boss, foe, friend);
        });
    }

    @GameTest(template = "floor", batch = "cinderRocks", timeoutTicks = 600)
    public static void rocksLandOnWhoeverStandsStill(GameTestHelper helper) {
        var a = BossStuckGameTests.Arena.make(helper);
        CreatureEntity boss = only(a, helper, ApexDesigns.SCALD, Kind.LAVA_TRAIL, Kind.SHELL_DROP);
        CreatureEntity foe = stands(a, a.player(0, 0, 20), boss, 0, 12);
        BossBrainGameTests.hit(boss, foe, 5);
        float full = foe.getHealth();
        helper.succeedWhen(() -> {
            helper.assertTrue(foe.getHealth() < full, "Nothing yet, " + boss.brain().lastMove());
            helper.assertTrue(boss.distanceTo(foe) > 8 && boss.brain().lastMove() == Kind.EMBERS && foe.getRemainingFireTicks() > 0, "It was no rock: " + boss.brain().lastMove());
            helper.assertTrue(a.level().getBlockState(foe.blockPosition()).isAir(), "It leaves no fire");
            a.done(boss, foe);
        });
    }

    @GameTest(template = "floor", batch = "cinderLine", timeoutTicks = 600)
    public static void cinderbacksLineStaysHotBehindIt(GameTestHelper helper) {
        var a = BossStuckGameTests.Arena.make(helper);
        CreatureEntity boss = only(a, helper, ApexDesigns.SCALD, Kind.EMBERS, Kind.SHELL_DROP);
        ServerPlayer p = a.player(0, 0, 20);
        CreatureEntity foe = stands(a, p, boss, 0, 7);
        BossBrainGameTests.hit(boss, foe, 5);
        CreatureEntity[] late = {null};
        float[] full = {0};
        double start = boss.getZ();
        helper.onEachTick(() -> {
            // Someone steps onto the line once it has gone by.
            if (late[0] != null || boss.combatKind() != Kind.LAVA_TRAIL || boss.combatPhase() != Phase.RECOVERY) return;
            late[0] = stands(a, p, boss, 0, 1);
            full[0] = late[0].getHealth();
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(late[0] != null, "It hasn't walked its line, last " + boss.brain().lastMove() + ", " + a.where(boss));
            helper.assertTrue(boss.getZ() - start > 3 && late[0].getHealth() < full[0] && late[0].getRemainingFireTicks() > 0, "The line is cold: " + late[0].getHealth() + " of " + full[0] + ", " + a.where(boss));
            a.done(boss, foe, late[0]);
        });
    }

    @GameTest(template = "floor", batch = "cinderRings", timeoutTicks = 600)
    public static void standingBetweenTheRingsOfFireIsSafe(GameTestHelper helper) {
        var a = BossStuckGameTests.Arena.make(helper);
        CreatureEntity boss = only(a, helper, ApexDesigns.SCALD, Kind.EMBERS, Kind.SHELL_DROP, Kind.LAVA_TRAIL);
        ServerPlayer p = a.player(0, 0, 20);
        CreatureEntity in = stands(a, p, boss, 0, 3), between = stands(a, p, boss, 0, 5), out = stands(a, p, boss, 0, 7);
        worn(boss, in, 0.2);
        var w = new HurtBy(helper, boss, Kind.ERUPT, in, between, out);
        helper.succeedWhen(() -> {
            helper.assertTrue(w.over && w.at[0] >= 0 && w.at[2] - w.at[0] >= ApexMoves.ERUPT_GAP_TICKS - 1, "The rings: " + w + ", last " + boss.brain().lastMove());
            helper.assertTrue(w.at[1] < 0, "There was no gap: " + w);
            a.done(boss, in, between, out);
        });
    }

    @GameTest(template = "floor", batch = "rimePlough", timeoutTicks = 600)
    public static void oldRimePushesSnowAheadOfIt(GameTestHelper helper) {
        var a = BossStuckGameTests.Arena.make(helper);
        CreatureEntity boss = only(a, helper, ApexDesigns.BRUMAL, Kind.BLAST, Kind.HEAVY_STOMP);
        ServerPlayer p = a.player(0, 0, 20);
        CreatureEntity foe = stands(a, p, boss, 0, 4), aside = stands(a, p, boss, 5, 4);
        BossBrainGameTests.hit(boss, foe, 5);
        loose(foe);
        double start = foe.getZ();
        double[] far = {0};
        helper.onEachTick(() -> { if (boss.combatKind() == Kind.PLOUGH) far[0] = Math.max(far[0], foe.getZ() - start); });
        var w = new HurtBy(helper, boss, Kind.PLOUGH, foe, aside);
        helper.succeedWhen(() -> {
            helper.assertTrue(w.over && w.at[0] >= 0 && w.at[1] < 0, "The snow: " + w + ", last " + boss.brain().lastMove());
            helper.assertTrue(far[0] > 3, "It carried them " + far[0]);
            a.done(boss, foe, aside);
        });
    }

    @GameTest(template = "floor", batch = "rimeBreath", timeoutTicks = 600)
    public static void oldRimesBreathSlowsMoreAndMore(GameTestHelper helper) {
        var a = BossStuckGameTests.Arena.make(helper);
        CreatureEntity boss = only(a, helper, ApexDesigns.BRUMAL, Kind.PLOUGH, Kind.HEAVY_STOMP);
        CreatureEntity foe = stands(a, a.player(0, 0, 20), boss, 0, 4);
        BossBrainGameTests.hit(boss, foe, 5);
        int[] most = {-1}, steps = {0};
        helper.onEachTick(() -> {
            var slow = foe.getEffect(net.minecraft.world.effect.MobEffects.MOVEMENT_SLOWDOWN);
            if (boss.combatKind() != Kind.BLAST || slow == null || slow.getAmplifier() <= most[0]) return;
            most[0] = slow.getAmplifier();
            steps[0]++;
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(steps[0] == ApexMoves.CHILL_MOST && most[0] == ApexMoves.CHILL_MOST - 1, "Slowed " + steps[0] + " times, to " + most[0] + ", last " + boss.brain().lastMove());
            a.done(boss, foe);
        });
    }

    @GameTest(template = "floor", batch = "rimeStomp", timeoutTicks = 600)
    public static void anEarlyJumpClearsOldRimesStompAndALateOneDoesNot(GameTestHelper helper) {
        var a = BossStuckGameTests.Arena.make(helper);
        CreatureEntity boss = only(a, helper, ApexDesigns.BRUMAL, Kind.PLOUGH, Kind.BLAST);
        ServerPlayer p = a.player(0, 0, 20);
        CreatureEntity early = stands(a, p, boss, 0, 4), late = stands(a, p, boss, 0, -4);
        BossBrainGameTests.hit(boss, early, 5);
        loose(late);
        boolean[] off = {false};
        int[] told = {0};
        helper.onEachTick(() -> {
            if (boss.combatKind() != Kind.HEAVY_STOMP) return;
            if (boss.combatPhase() == Phase.TELL) {
                // In the air as it lands, whichever tick that is.
                if (++told[0] >= MoveRules.duration(Kind.HEAVY_STOMP, Phase.TELL, MoveRules.Tempo.BOSS, false) - 3) lift(early);
            } else if (boss.combatPhase() == Phase.STRIKE && !off[0]) {
                lift(late);
                off[0] = true;
            }
        });
        var w = new HurtBy(helper, boss, Kind.HEAVY_STOMP, early, late);
        helper.succeedWhen(() -> {
            helper.assertTrue(w.over && w.at[1] >= 0 && w.at[0] < 0, "The stomp: " + w + ", last " + boss.brain().lastMove());
            a.done(boss, early, late);
        });
    }

    private static void lift(LivingEntity e) {
        e.setOnGround(false);
        e.setPos(e.getX(), e.getY() + (e.getY() % 1 < 0.05 ? 0.6 : 0), e.getZ());
        e.setDeltaMovement(0, 0.3, 0);
    }

    @GameTest(template = "floor", batch = "rimeHerd", timeoutTicks = 600)
    public static void theHerdRunsPastWhoeverStandsBetweenItsLanes(GameTestHelper helper) {
        var a = BossStuckGameTests.Arena.make(helper);
        CreatureEntity boss = only(a, helper, ApexDesigns.BRUMAL, Kind.PLOUGH, Kind.BLAST, Kind.HEAVY_STOMP);
        ServerPlayer p = a.player(0, 0, 20);
        CreatureEntity foe = stands(a, p, boss, 0, 8), between = stands(a, p, boss, 2.25, 8), beside = stands(a, p, boss, 4.5, 8);
        worn(boss, foe, 0.2);
        var w = new HurtBy(helper, boss, Kind.HERD, foe, between, beside);
        helper.succeedWhen(() -> {
            helper.assertTrue(w.over && w.at[0] >= 5 && w.at[2] >= 5, "The herd: " + w + ", last " + boss.brain().lastMove());
            helper.assertTrue(w.at[1] < 0, "There was no gap: " + w);
            a.done(boss, foe, between, beside);
        });
    }

    @GameTest(template = "floor", batch = "signUndertow", timeoutTicks = 600)
    public static void undertowPullsThenBites(GameTestHelper helper) {
        signs(helper, ApexDesigns.SELKE, 5, Kind.PULL, Kind.SNAP);
    }

    @GameTest(template = "floor", batch = "signHighwing", timeoutTicks = 600)
    public static void highwingDivesThreeTimes(GameTestHelper helper) {
        signs(helper, ApexDesigns.LOFT, 8, Kind.CHARGE, Kind.CHARGE, Kind.CHARGE);
    }

    @GameTest(template = "floor", batch = "signGloamjaw", timeoutTicks = 600)
    public static void gloamjawHangsItsLightsThenStrikes(GameTestHelper helper) {
        signs(helper, ApexDesigns.VERDANCE, 5, Kind.FALSE_LIGHTS, Kind.HOOD);
    }

    @GameTest(template = "floor", batch = "signKeeper", timeoutTicks = 700)
    public static void theKeeperFightsAsThreeOthersDo(GameTestHelper helper) {
        signs(helper, ApexDesigns.KILN, 4, Kind.REFORGE, Kind.EMBERS, Kind.STILTS, Kind.HEAVY_STOMP);
    }

    @GameTest(template = "floor", batch = "signTyrant", timeoutTicks = 600)
    public static void theTyrantDigsASinkholeThenSnapsAndStings(GameTestHelper helper) {
        signs(helper, ApexDesigns.DESERT, 3, Kind.SINKHOLE, Kind.CLAMP, Kind.STING);
    }

    /** A floor it can dig in, with a slab of rock laid in it from {@code x0} on. */
    private static void sandy(BossStuckGameTests.Arena a, int x0) {
        a.fill(-14, -1, -14, 14, -1, 14, net.minecraft.world.level.block.Blocks.SAND);
        if (x0 < 14) a.fill(x0, -1, -14, 14, -1, 14, net.minecraft.world.level.block.Blocks.SANDSTONE);
    }

    @GameTest(template = "floor", batch = "tyrantSting", timeoutTicks = 600)
    public static void theTyrantsStingSticksWhenItMisses(GameTestHelper helper) {
        var a = BossStuckGameTests.Arena.make(helper);
        CreatureEntity boss = only(a, helper, ApexDesigns.DESERT, Kind.CLAMP, Kind.SAND_SWIM, Kind.SAND_SCYTHE, Kind.GORE_SWEEP);
        CreatureEntity foe = stands(a, a.player(0, 0, 20), boss, 0, 2);
        BossBrainGameTests.hit(boss, foe, 5);
        float full = foe.getHealth();
        boolean[] seen = {false, false};
        int[] hung = {0};
        helper.onEachTick(() -> {
            if (boss.combatKind() != Kind.STING) return;
            // Out from under it once it has stopped following.
            if (boss.combatPhase() == Phase.STRIKE && !seen[0] && ++hung[0] > ApexMoves.STING_HANGS - ApexMoves.STING_LOCKS) {
                seen[0] = true;
                foe.moveTo(foe.getX() + 2.5, foe.getY(), foe.getZ());
            }
            seen[1] |= boss.combatPhase() == Phase.STUNNED;
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(seen[1], "Not stuck yet, last move " + boss.brain().lastMove() + ", " + a.where(boss));
            if (foe.getHealth() < full) helper.fail("It was hit all the same");
            a.done(boss, foe);
        });
    }

    @GameTest(template = "floor", batch = "tyrantStingFollows", timeoutTicks = 600)
    public static void theTyrantsStingFollowsWhoeverStepsAsideTooSoon(GameTestHelper helper) {
        var a = BossStuckGameTests.Arena.make(helper);
        CreatureEntity boss = only(a, helper, ApexDesigns.DESERT, Kind.CLAMP, Kind.SAND_SWIM, Kind.SAND_SCYTHE, Kind.GORE_SWEEP);
        CreatureEntity foe = stands(a, a.player(0, 0, 20), boss, 0, 2);
        BossBrainGameTests.hit(boss, foe, 5);
        var w = new HurtBy(helper, boss, Kind.STING, foe);
        boolean[] stepped = {false};
        helper.onEachTick(() -> {
            if (boss.combatKind() != Kind.STING || boss.combatPhase() != Phase.STRIKE || stepped[0]) return;
            stepped[0] = true;
            foe.moveTo(foe.getX() + 1.5, foe.getY(), foe.getZ()); // as it starts to hang, which used to be enough
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(w.over, "No sting yet, last move " + boss.brain().lastMove() + ", " + a.where(boss));
            if (w.at[0] < 0) helper.fail("It lost them: " + w + ", " + a.where(boss));
            a.done(boss, foe);
        });
    }

    @GameTest(template = "floor", batch = "tyrantBody", timeoutTicks = 300)
    public static void nobodyStandsInsideTheTyrant(GameTestHelper helper) {
        var a = BossStuckGameTests.Arena.make(helper);
        CreatureEntity boss = design(a, ApexDesigns.DESERT);
        boss.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0);
        ServerPlayer p = a.player(0, 0, 20);
        CreatureEntity middle = stands(a, p, boss, 0.3, 0.2), end = stands(a, p, boss, 0.2, 1.5);
        for (var c : List.of(middle, end)) loose(c);
        double[] began = {boss.bodyGap(middle), boss.bodyGap(end)};
        helper.assertTrue(began[0] < -0.2 && began[1] < -0.2, "They began outside it: " + began[0] + " and " + began[1]);
        helper.runAfterDelay(60, () -> {
            if (boss.bodyGap(middle) < -0.15 || boss.bodyGap(end) < -0.15) helper.fail("Still inside it: " + boss.bodyGap(middle) + " and " + boss.bodyGap(end) + ", " + a.where(boss));
            a.done(boss, middle, end);
        });
    }

    @GameTest(template = "floor", batch = "tyrantScythe", timeoutTicks = 600)
    public static void theTyrantsWaveOfSandReachesWhoeverKeepsAway(GameTestHelper helper) {
        var a = BossStuckGameTests.Arena.make(helper);
        CreatureEntity boss = only(a, helper, ApexDesigns.DESERT, Kind.STING, Kind.CLAMP, Kind.SAND_SWIM, Kind.GORE_SWEEP);
        ServerPlayer p = a.player(0, 0, 20);
        CreatureEntity near = stands(a, p, boss, 0, 9), behind = stands(a, p, boss, 0, -6);
        BossBrainGameTests.hit(boss, near, 5);
        var w = new HurtBy(helper, boss, Kind.SAND_SCYTHE, near, behind);
        helper.succeedWhen(() -> {
            helper.assertTrue(w.over, "No wave yet, last move " + boss.brain().lastMove() + ", " + a.where(boss));
            if (w.at[0] < 0 || w.at[1] >= 0) helper.fail("Nine blocks in front and not behind it: " + w + ", " + a.where(boss));
            a.done(boss, near, behind);
        });
    }

    @GameTest(template = "floor", batch = "tyrantClamp", timeoutTicks = 600)
    public static void theTyrantsSecondSnapIsTheRealOne(GameTestHelper helper) {
        var a = BossStuckGameTests.Arena.make(helper);
        CreatureEntity boss = only(a, helper, ApexDesigns.DESERT, Kind.STING, Kind.SAND_SWIM, Kind.SAND_SCYTHE, Kind.GORE_SWEEP);
        CreatureEntity foe = stands(a, a.player(0, 0, 20), boss, 0, 1.8);
        BossBrainGameTests.hit(boss, foe, 5);
        List<Long> at = new ArrayList<>();
        List<Float> lost = new ArrayList<>();
        float[] health = {foe.getHealth()};
        boolean[] over = {false};
        helper.onEachTick(() -> {
            if (boss.combatKind() == Kind.CLAMP && boss.combatPhase() != Phase.TELL && !over[0] && foe.getHealth() < health[0]) {
                at.add(helper.getTick());
                lost.add(health[0] - foe.getHealth());
            }
            over[0] |= boss.combatKind() == Kind.CLAMP && boss.combatPhase() == Phase.RECOVERY;
            health[0] = foe.getHealth();
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(over[0], "No clamp yet, last move " + boss.brain().lastMove() + ", " + a.where(boss));
            if (at.size() != 2 || at.get(1) - at.get(0) != ApexMoves.CLAMP_GAP_TICKS || lost.get(1) < 1.5 * lost.get(0)) helper.fail("Snaps at " + at + " for " + lost);
            a.done(boss, foe);
        });
    }

    @GameTest(template = "floor", batch = "tyrantSwim", timeoutTicks = 600)
    public static void theTyrantComesUpUnderWhoeverStandsOnSand(GameTestHelper helper) {
        var a = BossStuckGameTests.Arena.make(helper);
        sandy(a, 14);
        CreatureEntity boss = only(a, helper, ApexDesigns.DESERT);
        CreatureEntity foe = stands(a, a.player(0, 0, 20), boss, 0, 8);
        BossBrainGameTests.hit(boss, foe, 5);
        var w = new HurtBy(helper, boss, Kind.SAND_SWIM, foe);
        boolean[] gone = {false};
        helper.onEachTick(() -> gone[0] |= boss.isInvisible());
        helper.succeedWhen(() -> {
            helper.assertTrue(w.over, "No swim yet, last move " + boss.brain().lastMove() + ", " + a.where(boss));
            if (w.at[0] < 0 || !gone[0] || boss.isInvisible()) helper.fail("Under and up again below it: " + w + ", out of sight " + gone[0] + ", " + a.where(boss));
            a.done(boss, foe);
        });
    }

    @GameTest(template = "floor", batch = "tyrantRock", timeoutTicks = 600)
    public static void rockIsSafeFromTheTyrant(GameTestHelper helper) {
        var a = BossStuckGameTests.Arena.make(helper);
        sandy(a, 4);
        CreatureEntity boss = only(a, helper, ApexDesigns.DESERT);
        CreatureEntity foe = stands(a, a.player(0, 0, 20), boss, 8, 0);
        BossBrainGameTests.hit(boss, foe, 5);
        var w = new HurtBy(helper, boss, Kind.SAND_SWIM, foe);
        helper.succeedWhen(() -> {
            helper.assertTrue(w.over, "No swim yet, last move " + boss.brain().lastMove() + ", " + a.where(boss));
            if (w.at[0] >= 0 || boss.distanceTo(foe) < 3) helper.fail("It came through rock: " + w + ", " + a.where(boss));
            a.done(boss, foe);
        });
    }

    @GameTest(template = "floor", batch = "tyrantSink", timeoutTicks = 600)
    public static void theSinkholeTakesWhoeverStandsOnSand(GameTestHelper helper) {
        var a = BossStuckGameTests.Arena.make(helper);
        sandy(a, 3);
        CreatureEntity boss = design(a, ApexDesigns.DESERT);
        boss.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0);
        ServerPlayer p = a.player(0, 0, 20);
        CreatureEntity sand = stands(a, p, boss, -1, 7), rock = stands(a, p, boss, 5, 5);
        for (var c : List.of(sand, rock)) {
            loose(c);
            c.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(1); // its roar comes first, and leaves them where they are
        }
        worn(boss, sand, 0.2);
        double[] from = {0, 0};
        helper.onEachTick(() -> {
            if (boss.combatPhase() != Phase.TELL || boss.combatKind() != Kind.SINKHOLE) return;
            from[0] = sand.distanceTo(boss);
            from[1] = rock.distanceTo(boss);
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(from[0] > 0 && boss.combatPhase() == Phase.TELL && boss.combatKind() == Kind.CLAMP, "Last move " + boss.brain().lastMove() + ", " + a.where(boss));
            if (from[0] - sand.distanceTo(boss) < 2.5 || Math.abs(from[1] - rock.distanceTo(boss)) > 0.5)
                helper.fail("On sand " + (from[0] - sand.distanceTo(boss)) + " nearer and on rock " + (from[1] - rock.distanceTo(boss)));
            a.done(boss, sand, rock);
        });
    }

    @GameTest(template = "floor", batch = "signHart", timeoutTicks = 600)
    public static void theHartGrowsSaplingsThenSendsRootsAndTosses(GameTestHelper helper) {
        signs(helper, ApexDesigns.FOREST, 3, Kind.OLD_GROWTH, Kind.ROOT_ROWS, Kind.TOSS);
    }

    @GameTest(template = "floor", batch = "hartToss", timeoutTicks = 600)
    public static void theHartThrowsWhoeverStandsBeforeIt(GameTestHelper helper) {
        var a = BossStuckGameTests.Arena.make(helper);
        CreatureEntity boss = only(a, helper, ApexDesigns.FOREST, Kind.ROOT_ROWS, Kind.LEAF_FALL);
        ServerPlayer p = a.player(0, 0, 20);
        CreatureEntity foe = stands(a, p, boss, 0, 1.8), behind = stands(a, p, boss, 0, -9);
        loose(foe);
        BossBrainGameTests.hit(boss, foe, 5);
        double ground = foe.getY();
        double[] top = {ground};
        float[] health = {0, 0};
        int[] told = {0};
        helper.onEachTick(() -> {
            if (boss.combatKind() == Kind.TOSS && boss.combatPhase() == Phase.TELL && ++told[0] == MoveRules.duration(Kind.TOSS, Phase.TELL, MoveRules.Tempo.BOSS, false) - 2) { // its aim is set
                health[0] = foe.getHealth();
                health[1] = behind.getHealth();
                behind.moveTo(boss.position().add(0, 0, -2));
            }
            if (health[0] > 0) top[0] = Math.max(top[0], foe.getY());
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(top[0] - ground > 1.5, "Not thrown yet, last move " + boss.brain().lastMove() + ", " + (top[0] - ground) + " up, " + a.where(boss));
            if (foe.getHealth() >= health[0] || behind.getHealth() < health[1]) helper.fail("In front " + health[0] + " to " + foe.getHealth() + ", behind " + health[1] + " to " + behind.getHealth());
            a.done(boss, foe, behind);
        });
    }

    @GameTest(template = "floor", batch = "hartRoots", timeoutTicks = 600)
    public static void eachRowOfRootsHasAGap(GameTestHelper helper) {
        var a = BossStuckGameTests.Arena.make(helper);
        CreatureEntity boss = only(a, helper, ApexDesigns.FOREST, Kind.TOSS, Kind.LEAF_FALL);
        ServerPlayer p = a.player(0, 0, 20);
        double z = boss.getBbWidth() / 2 + ApexMoves.ROW_FIRST + ApexMoves.ROW_APART;
        CreatureEntity[] foes = new CreatureEntity[7];
        for (int i = 0; i < foes.length; i++) foes[i] = stands(a, p, boss, (i - 3) * 1.2, z);
        BossBrainGameTests.hit(boss, foes[3], 5);
        var w = new HurtBy(helper, boss, Kind.ROOT_ROWS, foes);
        helper.succeedWhen(() -> {
            helper.assertTrue(w.over, "No roots yet, last move " + boss.brain().lastMove() + ", " + a.where(boss));
            long hit = java.util.Arrays.stream(w.at).filter(t -> t >= 0).count();
            if (hit < 3 || hit > 6) helper.fail(hit + " of 7 hit: " + w);
            for (var f : foes) f.discard();
            a.done(boss);
        });
    }

    @GameTest(template = "floor", batch = "hartTrunk", timeoutTicks = 600)
    public static void aTrunkStopsTheRoots(GameTestHelper helper) {
        var a = BossStuckGameTests.Arena.make(helper);
        CreatureEntity boss = only(a, helper, ApexDesigns.FOREST, Kind.TOSS, Kind.LEAF_FALL);
        a.fill(-3, 0, 4, 3, 2, 4, net.minecraft.world.level.block.Blocks.OAK_LOG);
        ServerPlayer p = a.player(0, 0, 20);
        CreatureEntity foe = stands(a, p, boss, 0, 6.2), beside = stands(a, p, boss, -1.5, 6.2), other = stands(a, p, boss, 1.5, 6.2);
        BossBrainGameTests.hit(boss, foe, 5);
        var w = new HurtBy(helper, boss, Kind.ROOT_ROWS, foe, beside, other);
        helper.succeedWhen(() -> {
            helper.assertTrue(w.over, "No roots yet, last move " + boss.brain().lastMove() + ", " + a.where(boss));
            if (java.util.Arrays.stream(w.at).anyMatch(t -> t >= 0)) helper.fail("Hit through the trunk: " + w);
            a.done(boss, foe, beside, other);
        });
    }

    @GameTest(template = "floor", batch = "hartLeaves", timeoutTicks = 600)
    public static void thereAreNoLeavesUnderItsChin(GameTestHelper helper) {
        var a = BossStuckGameTests.Arena.make(helper);
        CreatureEntity boss = only(a, helper, ApexDesigns.FOREST, Kind.TOSS, Kind.ROOT_ROWS);
        ServerPlayer p = a.player(0, 0, 20);
        CreatureEntity near = stands(a, p, boss, 0, boss.getBbWidth() / 2 + 0.6), far = stands(a, p, boss, 0, -5);
        BossBrainGameTests.hit(boss, near, 5);
        var w = new HurtBy(helper, boss, Kind.LEAF_FALL, near, far);
        helper.succeedWhen(() -> {
            helper.assertTrue(w.over, "No leaves yet, last move " + boss.brain().lastMove() + ", " + a.where(boss));
            if (w.at[0] >= 0 || w.at[1] < 0) helper.fail("Near is safe and far is cut: " + w);
            a.done(boss, near, far);
        });
    }

    @GameTest(template = "floor", batch = "hartSaplings", timeoutTicks = 600)
    public static void saplingsHealTheHartUntilTheyArePulledUp(GameTestHelper helper) {
        var a = BossStuckGameTests.Arena.make(helper);
        CreatureEntity boss = design(a, ApexDesigns.FOREST);
        boss.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0);
        ServerPlayer p = a.player(0, 0, 20);
        CreatureEntity foe = stands(a, p, boss, 0, 9);
        foe.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(1);
        worn(boss, foe, 0.2);
        int[] step = {0};
        float[] health = {0};
        long[] at = {0};
        helper.onEachTick(() -> {
            var up = boss.brain().kit().saplings();
            if (step[0] == 0 && up.size() == ApexMoves.SAPLINGS) {
                step[0] = 1;
                at[0] = helper.getTick();
                health[0] = boss.getHealth();
                for (var s : up) helper.assertTrue(a.level().getBlockState(s).isAir(), "No block is laid");
            } else if (step[0] == 1 && helper.getTick() == at[0] + 45) {
                helper.assertTrue(boss.getHealth() > health[0] + boss.getMaxHealth() * 0.02, "It heals: " + health[0] + " to " + boss.getHealth());
                net.neoforged.neoforge.common.CommonHooks.onLeftClickBlock(p, up.get(0), net.minecraft.core.Direction.UP, net.minecraft.network.protocol.game.ServerboundPlayerActionPacket.Action.START_DESTROY_BLOCK);
                helper.assertTrue(boss.brain().kit().saplings().size() == 2, "One hit pulls it up");
                foe.moveTo(up.get(1).getBottomCenter());
                step[0] = 2;
            } else if (step[0] == 2 && helper.getTick() == at[0] + 48) {
                helper.assertTrue(up.size() == 1, "Trodden down: " + up);
                step[0] = 3;
            } else if (step[0] == 3 && up.isEmpty()) {
                helper.assertTrue(helper.getTick() - at[0] >= ApexMoves.SAPLING_TICKS - 2, "The last stands its time: " + (helper.getTick() - at[0]));
                step[0] = 4;
            }
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(step[0] == 4, "At step " + step[0] + ", last move " + boss.brain().lastMove() + ", " + a.where(boss));
            a.done(boss, foe);
        });
    }

    @GameTest(template = "floor", batch = "signMire", timeoutTicks = 600)
    public static void theMiremotherCroaksThenLeapsAndReaches(GameTestHelper helper) {
        signs(helper, ApexDesigns.SWAMP, 3, Kind.CROAK, Kind.FLOP, Kind.TONGUE);
    }

    @GameTest(template = "floor", batch = "mireTongue", timeoutTicks = 600)
    public static void theMiremothersTongueDrawsIn(GameTestHelper helper) {
        var a = BossStuckGameTests.Arena.make(helper);
        CreatureEntity boss = only(a, helper, ApexDesigns.SWAMP, Kind.FLOP, Kind.BUBBLES);
        CreatureEntity foe = stands(a, a.player(0, 0, 20), boss, 0, 6);
        loose(foe);
        BossBrainGameTests.hit(boss, foe, 5);
        float full = foe.getHealth();
        double[] near = {99};
        helper.onEachTick(() -> { if (boss.combatKind() == Kind.TONGUE) near[0] = Math.min(near[0], foe.distanceTo(boss)); });
        helper.succeedWhen(() -> {
            helper.assertTrue(boss.combatKind() == Kind.TONGUE && boss.combatPhase() == Phase.RECOVERY, "No tongue yet, last move " + boss.brain().lastMove() + ", " + a.where(boss));
            if (near[0] > 2.6 || foe.getHealth() >= full) helper.fail("Drawn to " + near[0] + " blocks, " + full + " to " + foe.getHealth());
            a.done(boss, foe);
        });
    }

    @GameTest(template = "floor", batch = "mireLetGo", timeoutTicks = 600)
    public static void aBlowMakesTheTongueLetGo(GameTestHelper helper) {
        var a = BossStuckGameTests.Arena.make(helper);
        CreatureEntity boss = only(a, helper, ApexDesigns.SWAMP, Kind.FLOP, Kind.BUBBLES);
        ServerPlayer p = a.player(0, 0, 20);
        CreatureEntity foe = stands(a, p, boss, 0, 6), friend = stands(a, p, boss, 0, -9);
        loose(foe);
        BossBrainGameTests.hit(boss, foe, 5);
        boolean[] seen = {false, false};
        int[] on = {0};
        helper.onEachTick(() -> {
            if (boss.combatKind() == Kind.TONGUE && boss.combatPhase() == Phase.STRIKE && ++on[0] == 4) {
                seen[0] = true;
                BossBrainGameTests.hit(boss, friend, boss.getMaxHealth() * 0.12f);
            }
            seen[1] |= seen[0] && boss.combatPhase() == Phase.STUNNED;
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(seen[1], "Held on: " + seen[0] + ", last move " + boss.brain().lastMove() + ", " + a.where(boss));
            helper.assertTrue(foe.distanceTo(boss) > 3, "Let go on the way: " + foe.distanceTo(boss));
            a.done(boss, foe, friend);
        });
    }

    /** Whoever she fights goes through her water as over land, and no longer once she is gone; another apex gives nobody that. */
    @GameTest(template = "floor", batch = "mireWade", timeoutTicks = 600)
    public static void thoseTheMiremotherFightsWade(GameTestHelper helper) {
        var a = BossStuckGameTests.Arena.make(helper);
        CreatureEntity boss = only(a, helper, ApexDesigns.SWAMP, Kind.TONGUE, Kind.FLOP, Kind.BUBBLES);
        CreatureEntity foe = stands(a, a.player(0, 0, 20), boss, 0, 8);
        var water = net.minecraft.world.entity.ai.attributes.Attributes.WATER_MOVEMENT_EFFICIENCY;
        double before = foe.getAttributeValue(water);
        helper.assertTrue(!dev.primordia.neoforge.entity.Wading.wades(foe), "It wades before the fight");
        BossBrainGameTests.hit(boss, foe, 5);
        int[] gone = {-1};
        helper.onEachTick(() -> {
            if (gone[0] < 0 && dev.primordia.neoforge.entity.Wading.wades(foe)) {
                helper.assertTrue(foe.getAttributeValue(water) >= 1, "It wades, and is no quicker in the water");
                boss.discard();
                gone[0] = 0;
            } else if (gone[0] >= 0) gone[0]++;
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(gone[0] > ApexMoves.WADE_TICKS + 12, "She is not long gone yet: " + gone[0]);
            helper.assertTrue(!dev.primordia.neoforge.entity.Wading.wades(foe) && foe.getAttributeValue(water) == before, "It wades on without her");
            a.done(foe);
        });
    }

    @GameTest(template = "floor", batch = "mireFlop", timeoutTicks = 600)
    public static void theMiremotherLandsWhereItsShadowIs(GameTestHelper helper) {
        var a = BossStuckGameTests.Arena.make(helper);
        CreatureEntity boss = only(a, helper, ApexDesigns.SWAMP, Kind.TONGUE, Kind.BUBBLES);
        ServerPlayer p = a.player(0, 0, 20);
        CreatureEntity foe = stands(a, p, boss, 0, 8), muddied = stands(a, p, boss, 4, 8);
        BossBrainGameTests.hit(boss, foe, 5);
        var w = new HurtBy(helper, boss, Kind.FLOP, foe, muddied);
        double ground = boss.getY();
        double[] top = {0};
        helper.onEachTick(() -> top[0] = Math.max(top[0], boss.getY() - ground));
        helper.succeedWhen(() -> {
            helper.assertTrue(w.over, "No leap yet, last move " + boss.brain().lastMove() + ", " + a.where(boss));
            if (w.at[0] < ApexMoves.FLOP_TICKS - 2 || w.at[1] >= 0 || top[0] < 3.5 || !muddied.hasEffect(net.minecraft.world.effect.MobEffects.MOVEMENT_SLOWDOWN))
                helper.fail("Landed on one and splashed the other: " + w + ", " + top[0] + " up, " + a.where(boss));
            a.done(boss, foe, muddied);
        });
    }

    @GameTest(template = "floor", batch = "mireBubbles", timeoutTicks = 600)
    public static void bubblesDriftAfterYouUnlessYouBurstThem(GameTestHelper helper) {
        var a = BossStuckGameTests.Arena.make(helper);
        CreatureEntity boss = only(a, helper, ApexDesigns.SWAMP, Kind.TONGUE, Kind.FLOP);
        CreatureEntity foe = stands(a, a.player(0, 0, 20), boss, 0, 9);
        BossBrainGameTests.hit(boss, foe, 5);
        float full = foe.getHealth();
        int[] step = {0};
        helper.onEachTick(() -> {
            int n = boss.brain().kit().bubbles();
            if (step[0] == 0 && n == ApexMoves.BUBBLE_COUNT) {
                step[0] = 1;
                helper.assertTrue(foe.getHealth() == full, "None has come near yet");
            } else if (step[0] == 1 && foe.getHealth() < full) {
                helper.assertTrue(n < ApexMoves.BUBBLE_COUNT, "The one that hurt has burst");
                step[0] = 2;
            }
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(step[0] == 2, "At step " + step[0] + ", last move " + boss.brain().lastMove() + ", " + a.where(boss));
            a.done(boss, foe);
        });
    }

    @GameTest(template = "floor", batch = "mirePop", timeoutTicks = 600)
    public static void aBlowBurstsABubbleHarmlessly(GameTestHelper helper) {
        var a = BossStuckGameTests.Arena.make(helper);
        CreatureEntity boss = only(a, helper, ApexDesigns.SWAMP, Kind.TONGUE, Kind.FLOP);
        CreatureEntity foe = stands(a, a.player(0, 0, 20), boss, 0, 9);
        BossBrainGameTests.hit(boss, foe, 5);
        faces(foe, boss, true);
        float full = foe.getHealth();
        boolean[] seen = {false};
        helper.onEachTick(() -> {
            seen[0] |= boss.brain().kit().bubbles() > 0;
            faces(foe, boss, true);
            foe.swinging = true;
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(seen[0] && boss.brain().kit().bubbles() == 0, "Bubbles " + boss.brain().kit().bubbles() + ", last move " + boss.brain().lastMove() + ", " + a.where(boss));
            if (foe.getHealth() < full) helper.fail("They hurt all the same");
            a.done(boss, foe);
        });
    }

    @GameTest(template = "floor", batch = "mireCroak", timeoutTicks = 600)
    public static void aDryMoundIsSafeFromTheCroaks(GameTestHelper helper) {
        var a = BossStuckGameTests.Arena.make(helper);
        CreatureEntity boss = design(a, ApexDesigns.SWAMP);
        boss.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0);
        a.fill(5, 0, -1, 7, 0, 1, net.minecraft.world.level.block.Blocks.PACKED_MUD);
        ServerPlayer p = a.player(0, 0, 20);
        CreatureEntity close = stands(a, p, boss, 0, 3), far = stands(a, p, boss, 0, -9), dry = stands(a, p, boss, 6, 0);
        dry.moveTo(dry.position().add(0, 1, 0));
        worn(boss, close, 0.2);
        var w = new HurtBy(helper, boss, Kind.CROAK, close, far, dry);
        helper.succeedWhen(() -> {
            helper.assertTrue(w.over, "No croak yet, last move " + boss.brain().lastMove() + ", " + a.where(boss));
            if (w.at[0] < 0 || w.at[1] <= w.at[0] || w.at[2] >= 0) helper.fail("The near one first, the far one last, the dry one never: " + w);
            a.done(boss, close, far, dry);
        });
    }

    /** Its riptide draws whoever is in its line to its mouth and bites them; one beside the line stays where it is. */
    @GameTest(template = "floor", batch = "elderRip", timeoutTicks = 600)
    public static void theEldersRiptideDrawsDownItsLine(GameTestHelper helper) {
        var a = BossStuckGameTests.Arena.make(helper);
        CreatureEntity boss = only(a, helper, ApexDesigns.REEF, Kind.CROWN_DIVE, Kind.TIDE_RING, Kind.CHARGE);
        ServerPlayer p = a.player(0, 0, 20);
        CreatureEntity foe = stands(a, p, boss, 0, 9), beside = stands(a, p, boss, 6, 6);
        loose(foe);
        loose(beside);
        BossBrainGameTests.hit(boss, foe, 5);
        float full = foe.getHealth();
        Vec3 was = beside.position();
        double[] near = {99};
        helper.onEachTick(() -> { if (boss.combatKind() == Kind.RIPTIDE) near[0] = Math.min(near[0], foe.distanceTo(boss)); });
        helper.succeedWhen(() -> {
            helper.assertTrue(boss.combatKind() == Kind.RIPTIDE && boss.combatPhase() == Phase.RECOVERY, "No riptide yet, last move " + boss.brain().lastMove() + ", " + a.where(boss));
            if (near[0] > 4 || foe.getHealth() >= full || beside.position().distanceTo(was) > 1) helper.fail("Drawn to " + near[0] + " blocks, " + full + " to " + foe.getHealth() + ", the other moved " + beside.position().distanceTo(was));
            a.done(boss, foe, beside);
        });
    }

    /** Its dive comes down where its target was when it set off. */
    @GameTest(template = "floor", batch = "elderDive", timeoutTicks = 600)
    public static void theElderDivesOnWhereItsTargetWas(GameTestHelper helper) {
        var a = BossStuckGameTests.Arena.make(helper);
        CreatureEntity boss = only(a, helper, ApexDesigns.REEF, Kind.RIPTIDE, Kind.TIDE_RING, Kind.CHARGE);
        ServerPlayer p = a.player(0, 0, 20);
        CreatureEntity foe = stands(a, p, boss, 0, 8), far = stands(a, p, boss, 7, 8);
        BossBrainGameTests.hit(boss, foe, 5);
        var w = new HurtBy(helper, boss, Kind.CROWN_DIVE, foe, far);
        helper.succeedWhen(() -> {
            helper.assertTrue(w.over, "No dive yet, last move " + boss.brain().lastMove() + ", " + a.where(boss));
            if (w.at[0] < ApexMoves.DIVE_TICKS - 2 || w.at[1] >= 0 || boss.distanceTo(foe) > 2.5) helper.fail("Landed on one and not the other: " + w + ", " + boss.distanceTo(foe) + " off, " + a.where(boss));
            a.done(boss, foe, far);
        });
    }

    /** Its rings run out at its own depth: the near one is struck first, the far one last, and whoever is over them never. */
    @GameTest(template = "floor", batch = "elderRing", timeoutTicks = 600)
    public static void theEldersRingsPassUnderWhoeverIsOverThem(GameTestHelper helper) {
        var a = BossStuckGameTests.Arena.make(helper);
        CreatureEntity boss = only(a, helper, ApexDesigns.REEF, Kind.RIPTIDE, Kind.CROWN_DIVE, Kind.CHARGE);
        ServerPlayer p = a.player(0, 0, 20);
        CreatureEntity close = stands(a, p, boss, 0, 4), far = stands(a, p, boss, 0, -10), over = stands(a, p, boss, 6, 0);
        over.setNoGravity(true);
        over.moveTo(over.position().add(0, 5, 0));
        BossBrainGameTests.hit(boss, close, 5);
        var w = new HurtBy(helper, boss, Kind.TIDE_RING, close, far, over);
        helper.succeedWhen(() -> {
            helper.assertTrue(w.over, "No rings yet, last move " + boss.brain().lastMove() + ", " + a.where(boss));
            if (w.at[0] < 0 || w.at[1] <= w.at[0] || w.at[2] >= 0) helper.fail("The near one first, the far one last, the one over them never: " + w);
            a.done(boss, close, far, over);
        });
    }

    @GameTest(template = "floor", batch = "reapMow", timeoutTicks = 600)
    public static void goldenreapCutsOneSideThenTheOther(GameTestHelper helper) {
        var a = BossStuckGameTests.Arena.make(helper);
        CreatureEntity boss = only(a, helper, ApexDesigns.PLAINS, Kind.HUSK, Kind.SCYTHE);
        ServerPlayer p = a.player(0, 0, 20);
        CreatureEntity foe = stands(a, p, boss, 0, 1.7), left = stands(a, p, boss, 2.4, 1.6), right = stands(a, p, boss, -2.4, 1.6);
        BossBrainGameTests.hit(boss, foe, 5);
        var w = new HurtBy(helper, boss, Kind.MOW, foe, left, right);
        helper.succeedWhen(() -> {
            helper.assertTrue(w.over, "Not mown yet, last move " + boss.brain().lastMove() + ", " + a.where(boss));
            if (w.at[0] < 0 || w.at[1] < 0 || w.at[2] < 0 || Math.abs(w.at[1] - w.at[2]) < ApexMoves.CUT_EVERY_TICKS - 1) helper.fail("One side, then the other: " + w);
            a.done(boss, foe, left, right);
        });
    }

    @GameTest(template = "floor", batch = "reapHop", timeoutTicks = 600)
    public static void goldenreapHopsOverAndCutsBehind(GameTestHelper helper) {
        var a = BossStuckGameTests.Arena.make(helper);
        CreatureEntity boss = only(a, helper, ApexDesigns.PLAINS, Kind.MOW, Kind.SCYTHE);
        CreatureEntity foe = stands(a, a.player(0, 0, 20), boss, 0, 6);
        BossBrainGameTests.hit(boss, foe, 5);
        var w = new HurtBy(helper, boss, Kind.HUSK, foe);
        helper.succeedWhen(() -> {
            helper.assertTrue(w.over, "No hop yet, last move " + boss.brain().lastMove() + ", " + a.where(boss));
            if (w.at[0] < ApexMoves.HOP_TICKS || boss.getZ() < foe.getZ() + 1) helper.fail("Landed behind and then cut: " + w + ", " + a.where(boss));
            a.done(boss, foe);
        });
    }

    /** Its finisher, with one that stands still or one that doesn't. */
    private static void stillness(GameTestHelper helper, boolean moves) {
        var a = BossStuckGameTests.Arena.make(helper);
        CreatureEntity boss = design(a, ApexDesigns.PLAINS);
        boss.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0);
        CreatureEntity foe = stands(a, a.player(0, 0, 20), boss, 0, 7);
        worn(boss, foe, 0.2);
        var w = new HurtBy(helper, boss, Kind.STILLNESS, foe);
        int[] on = {0};
        boolean[] open = {false};
        helper.onEachTick(() -> {
            if (boss.combatKind() != Kind.STILLNESS) return;
            if (moves && boss.combatPhase() == Phase.STRIKE && ++on[0] == 20) foe.moveTo(foe.getX() + 1, foe.getY(), foe.getZ());
            open[0] |= boss.combatPhase() == Phase.STUNNED;
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(w.over, "Not still yet, last move " + boss.brain().lastMove() + ", " + a.where(boss));
            if (moves ? w.at[0] < 0 || open[0] : w.at[0] >= 0 || !open[0]) helper.fail(w + ", left open " + open[0]);
            a.done(boss, foe);
        });
    }

    @GameTest(template = "floor", batch = "reapMoved", timeoutTicks = 600)
    public static void goldenreapStrikesTheFirstToMove(GameTestHelper helper) { stillness(helper, true); }

    @GameTest(template = "floor", batch = "reapStill", timeoutTicks = 600)
    public static void goldenreapIsOpenIfNobodyMoves(GameTestHelper helper) { stillness(helper, false); }

    @GameTest(template = "floor", batch = "sunSwat", timeoutTicks = 600)
    public static void theSovereignsSecondPawThrows(GameTestHelper helper) {
        var a = BossStuckGameTests.Arena.make(helper);
        CreatureEntity boss = only(a, helper, ApexDesigns.SAVANNA, Kind.PRIDE, Kind.GRASS_FIRE, Kind.CRUNCH);
        CreatureEntity foe = stands(a, a.player(0, 0, 20), boss, 0, 1.8);
        loose(foe);
        foe.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(0);
        BossBrainGameTests.hit(boss, foe, 5);
        var w = new HurtBy(helper, boss, Kind.SWAT, foe);
        double[] far = {0};
        helper.onEachTick(() -> { if (w.struck >= 0) far[0] = Math.max(far[0], foe.distanceTo(boss)); });
        helper.succeedWhen(() -> {
            helper.assertTrue(w.over && far[0] > 4, "Not thrown yet, " + far[0] + " away, last move " + boss.brain().lastMove() + ", " + w);
            a.done(boss, foe);
        });
    }

    @GameTest(template = "floor", batch = "sunPride", timeoutTicks = 600)
    public static void theSovereignLeapsAtWhoeverIsAlone(GameTestHelper helper) {
        var a = BossStuckGameTests.Arena.make(helper);
        CreatureEntity boss = only(a, helper, ApexDesigns.SAVANNA, Kind.SWAT, Kind.GRASS_FIRE);
        ServerPlayer p = a.player(0, 0, 20);
        CreatureEntity foe = stands(a, p, boss, 0, 7), friend = stands(a, p, boss, 2, 7), alone = stands(a, p, boss, -7, 3);
        BossBrainGameTests.hit(boss, foe, 5);
        var w = new HurtBy(helper, boss, Kind.PRIDE, foe, friend, alone);
        helper.succeedWhen(() -> {
            helper.assertTrue(w.over, "No leap yet, last move " + boss.brain().lastMove() + ", " + a.where(boss));
            if (w.at[0] >= 0 || w.at[1] >= 0 || w.at[2] < 0) helper.fail("Only the one on its own: " + w + ", " + a.where(boss));
            a.done(boss, foe, friend, alone);
        });
    }

    @GameTest(template = "floor", batch = "sunFire", timeoutTicks = 700)
    public static void theSovereignRunsAFireRoundItsTarget(GameTestHelper helper) {
        var a = BossStuckGameTests.Arena.make(helper);
        CreatureEntity boss = only(a, helper, ApexDesigns.SAVANNA, Kind.SWAT, Kind.PRIDE);
        ServerPlayer p = a.player(0, 0, 20);
        double r = 6 + boss.getBbWidth() / 2;
        CreatureEntity foe = stands(a, p, boss, 0, r), left = stands(a, p, boss, r, r), right = stands(a, p, boss, -r, r);
        BossBrainGameTests.hit(boss, foe, 5);
        var w = new HurtBy(helper, boss, Kind.GRASS_FIRE, foe, left, right);
        helper.succeedWhen(() -> {
            helper.assertTrue(w.over, "No fire yet, last move " + boss.brain().lastMove() + ", " + a.where(boss));
            if (w.at[0] >= 0 || w.at[1] < 0 && w.at[2] < 0) helper.fail("Burns who stands on the ring and not inside it: " + w + ", " + a.where(boss));
            a.done(boss, foe, left, right);
        });
    }

    @GameTest(template = "floor", batch = "sunNoon", timeoutTicks = 700)
    public static void theSovereignBlazesAndThenLeaps(GameTestHelper helper) {
        var a = BossStuckGameTests.Arena.make(helper);
        CreatureEntity boss = design(a, ApexDesigns.SAVANNA);
        boss.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0);
        CreatureEntity foe = stands(a, a.player(0, 0, 20), boss, 0, 7);
        worn(boss, foe, 0.2);
        boolean[] blazed = {false};
        helper.succeedWhen(() -> {
            blazed[0] |= boss.combatKind() == Kind.HIGH_NOON && boss.combatPhase() == Phase.TELL;
            helper.assertTrue(blazed[0] && boss.combatKind() == Kind.PRIDE && boss.combatPhase() == Phase.STRIKE, "Not yet, last move " + boss.brain().lastMove());
            a.done(boss, foe);
        });
    }

    @GameTest(template = "floor", batch = "sunLooks", timeoutTicks = 100)
    public static void onlyWhoLooksAtTheBlazeIsDazzled(GameTestHelper helper) {
        var a = BossStuckGameTests.Arena.make(helper);
        ServerPlayer p = a.player(0, 0, 6);
        Vec3 blaze = p.getEyePosition().add(0, 0, -6);
        p.setYRot(180); p.setYHeadRot(180); p.setXRot(0);
        helper.assertTrue(dev.primordia.neoforge.entity.ApexKit.dazzles(a.level(), p, blaze), "Looking straight at it");
        p.setYRot(0); p.setYHeadRot(0);
        helper.assertFalse(dev.primordia.neoforge.entity.ApexKit.dazzles(a.level(), p, blaze), "Looking away");
        p.setYRot(180); p.setYHeadRot(180);
        var wall = net.minecraft.core.BlockPos.containing(blaze.add(0, 0, 3));
        a.level().setBlockAndUpdate(wall, net.minecraft.world.level.block.Blocks.STONE.defaultBlockState());
        boolean shaded = !dev.primordia.neoforge.entity.ApexKit.dazzles(a.level(), p, blaze);
        a.level().setBlockAndUpdate(wall, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
        helper.assertTrue(shaded, "In the shade of a stone");
        a.done();
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "wreckDoor", timeoutTicks = 600)
    public static void theWreckbacksClawIsADoor(GameTestHelper helper) {
        var a = BossStuckGameTests.Arena.make(helper);
        CreatureEntity boss = only(a, helper, ApexDesigns.COAST, Kind.ANCHOR, Kind.BROADSIDE, Kind.PIN);
        ServerPlayer p = a.player(0, 0, 20);
        CreatureEntity foe = stands(a, p, boss, 0, 3), beside = stands(a, p, boss, 3, 0);
        BossBrainGameTests.hit(boss, foe, 5);
        int[] on = {0};
        double[] took = {-1, -1};
        helper.onEachTick(() -> {
            if (boss.combatKind() != Kind.DOOR_SHUT || boss.combatPhase() != Phase.STRIKE) return;
            on[0]++;
            if (on[0] == 4) took[0] = blow(boss, foe, 20);
            if (on[0] == 16) took[1] = blow(boss, beside, 20);
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(took[1] >= 0, "Not shut yet, last move " + boss.brain().lastMove() + ", " + a.where(boss));
            if (took[0] != 0 || took[1] <= 0) helper.fail("From the front " + took[0] + ", from its side " + took[1]);
            a.done(boss, foe, beside);
        });
    }

    @GameTest(template = "floor", batch = "wreckAnchor", timeoutTicks = 600)
    public static void theWreckbacksAnchorMissesWhoeverStepsInside(GameTestHelper helper) {
        var a = BossStuckGameTests.Arena.make(helper);
        CreatureEntity boss = only(a, helper, ApexDesigns.COAST, Kind.DOOR_SHUT, Kind.BROADSIDE, Kind.PIN, Kind.SNAP);
        ServerPlayer p = a.player(0, 0, 20);
        double body = boss.getBbWidth() / 2;
        CreatureEntity foe = stands(a, p, boss, 0, body + 4), inside = stands(a, p, boss, 0.8, body + 0.8), behind = stands(a, p, boss, 0, -body - 4);
        BossBrainGameTests.hit(boss, foe, 5);
        var w = new HurtBy(helper, boss, Kind.ANCHOR, foe, inside, behind);
        helper.succeedWhen(() -> {
            helper.assertTrue(w.over, "No swing yet, last move " + boss.brain().lastMove() + ", " + a.where(boss));
            if (w.at[0] < 0 || w.at[1] >= 0 || w.at[2] >= 0) helper.fail("Only the one it reaches: " + w + ", " + a.where(boss));
            a.done(boss, foe, inside, behind);
        });
    }

    @GameTest(template = "floor", batch = "wreckBarrel", timeoutTicks = 600)
    public static void aBarrelHitBackStunsTheWreckback(GameTestHelper helper) {
        var a = BossStuckGameTests.Arena.make(helper);
        CreatureEntity boss = only(a, helper, ApexDesigns.COAST, Kind.ANCHOR, Kind.DOOR_SHUT);
        CreatureEntity foe = stands(a, a.player(0, 0, 20), boss, 0, 9);
        BossBrainGameTests.hit(boss, foe, 5);
        float full = foe.getHealth();
        float[] health = {0};
        helper.onEachTick(() -> {
            faces(foe, boss, true);
            boolean rolls = boss.brain().kit().barrels() > 0;
            if (rolls && health[0] == 0) health[0] = boss.getHealth();
            foe.swinging = rolls;
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(health[0] > 0 && boss.combatPhase() == Phase.STUNNED, "Not stunned, last move " + boss.brain().lastMove() + ", " + a.where(boss));
            if (boss.getHealth() >= health[0] || foe.getHealth() < full) helper.fail("It hurts the boss and not who hit it: " + health[0] + " to " + boss.getHealth() + ", " + foe.getHealth() + " of " + full);
            a.done(boss, foe);
        });
    }

    /** Its finisher, with one that stands between it and its shell or one that doesn't. */
    private static void abandons(GameTestHelper helper, boolean stops) {
        var a = BossStuckGameTests.Arena.make(helper);
        CreatureEntity boss = design(a, ApexDesigns.COAST);
        boss.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0);
        CreatureEntity foe = stands(a, a.player(0, 0, 20), boss, 0, 7);
        worn(boss, foe, 0.2);
        boolean[] seen = {false, false, false};
        helper.onEachTick(() -> {
            Vec3 shell = boss.brain().kit().shell();
            if (boss.combatPhase() == Phase.STUNNED) seen[1] |= shell != null;
            if (boss.combatKind() != Kind.HOMEWARD || shell == null) return;
            seen[0] = true;
            if (stops) {
                Vec3 way = shell.subtract(boss.position()).multiply(1, 0, 1).normalize().scale(boss.getBbWidth() / 2 + 0.6);
                foe.moveTo(boss.getX() + way.x, boss.getY(), boss.getZ() + way.z);
            } else foe.moveTo(boss.getX() + 12, boss.getY(), boss.getZ());
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(seen[0] && (stops ? seen[1] : boss.brain().kit().shell() == null), "Not yet, last move " + boss.brain().lastMove() + ", " + boss.combatPhase() + ", " + a.where(boss));
            if (!stops && seen[1]) helper.fail("Nobody was in its way");
            a.done(boss, foe);
        });
    }

    @GameTest(template = "floor", batch = "wreckHome", timeoutTicks = 700)
    public static void theWreckbackLeavesItsShellAndComesBack(GameTestHelper helper) { abandons(helper, false); }

    @GameTest(template = "floor", batch = "wreckStopped", timeoutTicks = 700)
    public static void whoeverStandsInItsWayKeepsTheWreckbackOut(GameTestHelper helper) { abandons(helper, true); }

    @GameTest(template = "floor", batch = "screeRoll", timeoutTicks = 600)
    public static void theScreebackRollsOverYouTwice(GameTestHelper helper) {
        var a = BossStuckGameTests.Arena.make(helper);
        CreatureEntity boss = only(a, helper, ApexDesigns.HILLS, Kind.SLATES, Kind.DIG, Kind.CRUNCH, Kind.SNAP, Kind.TAIL_SLAM);
        CreatureEntity foe = stands(a, a.player(0, 0, 20), boss, 0, 7);
        BossBrainGameTests.hit(boss, foe, 5);
        float[] health = {foe.getHealth()};
        List<Long> hits = new ArrayList<>();
        boolean[] ball = {false};
        helper.onEachTick(() -> {
            if (boss.combatKind() == Kind.ROLL_UP && boss.combatPhase() == Phase.STRIKE) {
                ball[0] |= boss.isInvisible();
                if (foe.getHealth() < health[0]) hits.add(helper.getTick());
            }
            health[0] = foe.getHealth();
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(hits.size() == 2 && ball[0] && !boss.isInvisible(), "Rolled over at " + hits + ", a ball " + ball[0] + ", last move " + boss.brain().lastMove() + ", " + a.where(boss));
            a.done(boss, foe);
        });
    }

    @GameTest(template = "floor", batch = "screeCracks", timeoutTicks = 600)
    public static void aBoulderCracksTheScreeback(GameTestHelper helper) {
        var a = BossStuckGameTests.Arena.make(helper);
        CreatureEntity boss = only(a, helper, ApexDesigns.HILLS, Kind.SLATES, Kind.DIG, Kind.CRUNCH, Kind.SNAP, Kind.TAIL_SLAM);
        CreatureEntity foe = stands(a, a.player(0, 0, 20), boss, 0, 9);
        BossBrainGameTests.hit(boss, foe, 5);
        float full = foe.getHealth();
        boolean[] up = {false};
        helper.onEachTick(() -> {
            if (up[0] || boss.combatKind() != Kind.ROLL_UP) return;
            up[0] = true;
            a.fill(-1, 0, 6, 1, 2, 6, net.minecraft.world.level.block.Blocks.ANDESITE);
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(up[0] && boss.combatPhase() == Phase.STUNNED, "Not cracked, last move " + boss.brain().lastMove() + ", " + boss.combatPhase() + ", " + a.where(boss));
            if (boss.isInvisible() || foe.getHealth() < full) helper.fail("It lies there to be seen, and nobody is hurt behind the boulder");
            a.done(boss, foe);
        });
    }

    @GameTest(template = "floor", batch = "screeSlates", timeoutTicks = 600)
    public static void theScreebacksSlatesLeaveItsBackSoft(GameTestHelper helper) {
        var a = BossStuckGameTests.Arena.make(helper);
        CreatureEntity boss = only(a, helper, ApexDesigns.HILLS, Kind.ROLL_UP, Kind.DIG, Kind.CRUNCH, Kind.SNAP, Kind.TAIL_SLAM);
        ServerPlayer p = a.player(0, 0, 20);
        CreatureEntity foe = stands(a, p, boss, 0, 6), behind = stands(a, p, boss, 0, -3);
        BossBrainGameTests.hit(boss, foe, 5);
        var w = new HurtBy(helper, boss, Kind.SLATES, foe);
        double[] took = {-1, -1};
        helper.onEachTick(() -> {
            if (took[0] < 0 && boss.combatKind() == Kind.SLATES && boss.combatPhase() == Phase.TELL) took[0] = blow(boss, behind, 20);
            if (w.over && took[1] < 0 && boss.combatPhase() == Phase.NONE) {
                boss.invulnerableTime = 0;
                took[1] = blow(boss, behind, 20);
            }
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(took[1] >= 0, "Not yet, last move " + boss.brain().lastMove() + ", " + a.where(boss));
            if (w.at[0] < 0 || took[1] < took[0] * 1.4) helper.fail("One meets the foe, and its back is soft after it: " + w + ", took " + took[0] + " then " + took[1]);
            a.done(boss, foe, behind);
        });
    }

    @GameTest(template = "floor", batch = "screeSlide", timeoutTicks = 600)
    public static void aBoulderStopsTheLandslide(GameTestHelper helper) {
        var a = BossStuckGameTests.Arena.make(helper);
        CreatureEntity boss = design(a, ApexDesigns.HILLS);
        boss.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0);
        ServerPlayer p = a.player(0, 0, 20);
        CreatureEntity foe = stands(a, p, boss, 0, -6), covered = stands(a, p, boss, 0, 7);
        a.fill(-1, 0, 5, 1, 2, 5, net.minecraft.world.level.block.Blocks.ANDESITE);
        worn(boss, foe, 0.2);
        var w = new HurtBy(helper, boss, Kind.LANDSLIDE, foe, covered);
        helper.succeedWhen(() -> {
            helper.assertTrue(w.over, "Not yet, last move " + boss.brain().lastMove() + ", " + a.where(boss));
            if (w.at[0] < 0 || w.at[1] >= 0) helper.fail("Only the one in the open: " + w);
            a.done(boss, foe, covered);
        });
    }

    /** Turned with its head towards {@code at}, or away from it. */
    private static void faces(CreatureEntity c, CreatureEntity at, boolean towards) {
        float yaw = (float) MoveRules.yawToward(at.getX() - c.getX(), at.getZ() - c.getZ()) + (towards ? 0 : 180);
        c.setYRot(yaw);
        c.setYBodyRot(yaw);
        c.setYHeadRot(yaw);
    }

    @GameTest(template = "floor", batch = "gloamLure", timeoutTicks = 600)
    public static void gloamjawsLightDrawsInOnlyWhoeverLooks(GameTestHelper helper) {
        var a = BossStuckGameTests.Arena.make(helper);
        CreatureEntity boss = only(a, helper, ApexDesigns.VERDANCE, Kind.SPORES, Kind.HOOD);
        ServerPlayer p = a.player(0, 0, 20);
        CreatureEntity looks = stands(a, p, boss, -2, 7), turned = stands(a, p, boss, 2, 7);
        for (var c : List.of(looks, turned)) {
            loose(c);
            c.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(0);
        }
        BossBrainGameTests.hit(boss, looks, 5);
        double[] from = {0, 0};
        helper.onEachTick(() -> {
            faces(looks, boss, true);
            faces(turned, boss, false);
            if (boss.combatPhase() != Phase.TELL || boss.combatKind() != Kind.LURE) return;
            from[0] = looks.distanceTo(boss);
            from[1] = turned.distanceTo(boss);
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(boss.brain().lastMove() == Kind.LURE && boss.combatPhase() == Phase.RECOVERY, "Last move " + boss.brain().lastMove() + ", " + a.where(boss));
            if (from[0] - looks.distanceTo(boss) < 2.5 || Math.abs(from[1] - turned.distanceTo(boss)) > 0.5)
                helper.fail("The one looking came " + (from[0] - looks.distanceTo(boss)) + " and the other " + (from[1] - turned.distanceTo(boss)));
            a.done(boss, looks, turned);
        });
    }

    @GameTest(template = "floor", batch = "gloamCaps", timeoutTicks = 600)
    public static void gloamjawsCapsBurstUnderAFoot(GameTestHelper helper) {
        var a = BossStuckGameTests.Arena.make(helper);
        CreatureEntity boss = only(a, helper, ApexDesigns.VERDANCE, Kind.LURE, Kind.HOOD);
        CreatureEntity foe = stands(a, a.player(0, 0, 20), boss, 0, 9);
        BossBrainGameTests.hit(boss, foe, 5);
        long[] spat = {-1};
        float full = foe.getHealth();
        helper.onEachTick(() -> {
            if (spat[0] < 0 && boss.combatKind() == Kind.SPORES && boss.combatPhase() == Phase.RECOVERY) spat[0] = helper.getTick();
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(foe.getHealth() < full, "No cap has burst, last move " + boss.brain().lastMove());
            long after = helper.getTick() - spat[0];
            if (spat[0] < 0 || after < dev.primordia.core.companion.ApexMoves.CAP_FLIES_TICKS + dev.primordia.core.companion.ApexMoves.CAP_ARMS_TICKS - 2) helper.fail("It burst after only " + after);
            a.done(boss, foe);
        });
    }

    @GameTest(template = "floor", batch = "gloamHood", timeoutTicks = 600)
    public static void gloamjawStrikesFarAndNarrow(GameTestHelper helper) {
        var a = BossStuckGameTests.Arena.make(helper);
        CreatureEntity boss = only(a, helper, ApexDesigns.VERDANCE, Kind.LURE, Kind.SPORES);
        ServerPlayer p = a.player(0, 0, 20);
        CreatureEntity ahead = stands(a, p, boss, 0, 5), aside = stands(a, p, boss, 2.6, 4);
        BossBrainGameTests.hit(boss, ahead, 5);
        float full = aside.getHealth();
        helper.succeedWhen(() -> {
            helper.assertTrue(boss.brain().lastMove() == Kind.HOOD && boss.combatPhase() == Phase.RECOVERY, "No strike yet, last move " + boss.brain().lastMove() + ", " + a.where(boss));
            if (ahead.getHealth() >= 1000 || aside.getHealth() < full) helper.fail("Straight ahead and not aside: " + ahead.getHealth() + ", " + aside.getHealth());
            a.done(boss, ahead, aside);
        });
    }

    @GameTest(template = "floor", batch = "gloamFound", timeoutTicks = 600)
    public static void aHitFindsGloamjawUnderItsOwnLight(GameTestHelper helper) {
        var a = BossStuckGameTests.Arena.make(helper);
        CreatureEntity boss = design(a, ApexDesigns.VERDANCE);
        CreatureEntity foe = stands(a, a.player(0, 0, 20), boss, 0, 5);
        worn(boss, foe, 0.2);
        boolean[] hit = {false};
        helper.onEachTick(() -> {
            if (hit[0] || boss.combatKind() != Kind.FALSE_LIGHTS || boss.combatPhase() != Phase.STRIKE || !boss.isInvisible()) return;
            hit[0] = true;
            BossBrainGameTests.hit(boss, foe, 5);
            helper.assertTrue(!boss.isInvisible() && boss.combatPhase() == Phase.STUNNED, "It stays hidden: " + boss.combatPhase());
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(hit[0] && boss.combatPhase() == Phase.NONE, "Last move " + boss.brain().lastMove() + ", " + a.where(boss));
            helper.assertTrue(boss.brain().lastMove() == Kind.FALSE_LIGHTS, "It struck all the same");
            a.done(boss, foe);
        });
    }

    @GameTest(template = "floor", batch = "wingGale", timeoutTicks = 600)
    public static void highwingsGustsThrowBackWhoeverIsInTheOpen(GameTestHelper helper) {
        var a = BossStuckGameTests.Arena.make(helper);
        a.fill(3, 0, 3, 5, 3, 3, net.minecraft.world.level.block.Blocks.STONE);
        CreatureEntity boss = only(a, helper, ApexDesigns.LOFT, Kind.FEATHERS, Kind.CHARGE);
        ServerPlayer p = a.player(0, 0, 20);
        CreatureEntity open = stands(a, p, boss, 0, 4), behind = stands(a, p, boss, 4.5, 4.7);
        loose(open);
        loose(behind);
        open.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(0);
        BossBrainGameTests.hit(boss, open, 5);
        var w = new HurtBy(helper, boss, Kind.GALE, open, behind);
        double[] from = {0};
        helper.onEachTick(() -> {
            if (boss.combatKind() == Kind.GALE && boss.combatPhase() == Phase.TELL) from[0] = open.distanceTo(boss);
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(w.over && boss.combatPhase() == Phase.RECOVERY, "No gale yet, last move " + boss.brain().lastMove() + ", " + a.where(boss));
            helper.assertTrue(open.distanceTo(boss) - from[0] > 4, "Thrown " + (open.distanceTo(boss) - from[0]) + " so far");
            if (w.at[0] < 0 || w.at[1] >= 0) helper.fail("Only the one in the open: " + w);
            a.done(boss, open, behind);
        });
    }

    @GameTest(template = "floor", batch = "wingFeathers", timeoutTicks = 600)
    public static void highwingsFeathersCutGoingAndComing(GameTestHelper helper) {
        var a = BossStuckGameTests.Arena.make(helper);
        CreatureEntity boss = only(a, helper, ApexDesigns.LOFT, Kind.GALE, Kind.CHARGE);
        CreatureEntity foe = stands(a, a.player(0, 0, 20), boss, 0, 7);
        BossBrainGameTests.hit(boss, foe, 5);
        List<Long> hits = new ArrayList<>();
        float[] health = {foe.getHealth()};
        boolean[] over = {false};
        helper.onEachTick(() -> {
            if (boss.combatKind() == Kind.FEATHERS && boss.combatPhase() != Phase.TELL && !over[0] && foe.getHealth() < health[0]) hits.add(helper.getTick());
            over[0] |= boss.combatKind() == Kind.FEATHERS && boss.combatPhase() == Phase.RECOVERY;
            health[0] = foe.getHealth();
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(over[0], "No feathers yet, last move " + boss.brain().lastMove() + ", " + a.where(boss));
            if (hits.size() != 2) helper.fail("Cut at " + hits);
            a.done(boss, foe);
        });
    }

    @GameTest(template = "floor", batch = "keeperBeat", timeoutTicks = 600)
    public static void theKeeperHammersToASteadyBeat(GameTestHelper helper) {
        var a = BossStuckGameTests.Arena.make(helper);
        CreatureEntity boss = only(a, helper, ApexDesigns.KILN, Kind.FORGE_LINE, Kind.QUENCH);
        CreatureEntity foe = stands(a, a.player(0, 0, 20), boss, 0, 1.8);
        BossBrainGameTests.hit(boss, foe, 5);
        List<Long> hits = new ArrayList<>();
        float[] health = {foe.getHealth()};
        boolean[] over = {false};
        helper.onEachTick(() -> {
            if (boss.combatKind() == Kind.HAMMERS && boss.combatPhase() != Phase.TELL && !over[0] && foe.getHealth() < health[0]) hits.add(helper.getTick());
            over[0] |= boss.combatKind() == Kind.HAMMERS && boss.combatPhase() == Phase.RECOVERY;
            health[0] = foe.getHealth();
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(over[0], "No hammers yet, last move " + boss.brain().lastMove() + ", " + a.where(boss));
            int beat = dev.primordia.core.companion.ApexMoves.BEAT_TICKS;
            if (hits.size() != 3 || hits.get(1) - hits.get(0) != beat || hits.get(2) - hits.get(1) != beat) helper.fail("Blows at " + hits);
            a.done(boss, foe);
        });
    }

    @GameTest(template = "floor", batch = "keeperCrack", timeoutTicks = 600)
    public static void theKeepersCrackBendsAfterItsTarget(GameTestHelper helper) {
        var a = BossStuckGameTests.Arena.make(helper);
        CreatureEntity boss = only(a, helper, ApexDesigns.KILN, Kind.HAMMERS, Kind.QUENCH);
        ServerPlayer p = a.player(0, 0, 20);
        CreatureEntity foe = stands(a, p, boss, 0, 9), straight = stands(a, p, boss, 0, 11);
        BossBrainGameTests.hit(boss, foe, 5);
        boolean[] moved = {false};
        helper.onEachTick(() -> {
            if (moved[0] || boss.combatKind() != Kind.FORGE_LINE || boss.combatPhase() != Phase.STRIKE) return;
            moved[0] = true;
            foe.moveTo(foe.getX() + 3, foe.getY(), foe.getZ()); // off the first line, before it bends
        });
        var w = new HurtBy(helper, boss, Kind.FORGE_LINE, foe, straight);
        helper.succeedWhen(() -> {
            helper.assertTrue(w.over, "No fire yet, last move " + boss.brain().lastMove() + ", " + a.where(boss));
            if (w.at[0] < 0 || w.at[1] >= 0) helper.fail("After its target, and past the one straight ahead: " + w);
            a.done(boss, foe, straight);
        });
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
        boss.coop().struck(one, 25); // the rest of a real part, without staggering it
        helper.assertTrue(boss.coop().fought(one) && boss.getMaxHealth() == 500, "One player changes nothing");
        BossBrainGameTests.hit(boss, two, 5);
        helper.assertTrue(boss.getMaxHealth() == 500, "Nor does one stray blow of a passer-by: " + boss.getMaxHealth());
        boss.addStagger(boss.staggerCapacity() * 0.4);
        double stagger = boss.staggerFill(), share = boss.getHealth() / 500;
        boss.coop().struck(two, 24);
        BossBrainGameTests.hit(boss, two, 5);
        helper.assertTrue(near(boss.getMaxHealth(), 900, 0.1), "Two make it 80% tougher: " + boss.getMaxHealth());
        helper.assertTrue(near(boss.getHealth() / boss.getMaxHealth(), share, 0.05), "Its share of health stays: " + share + ", " + boss.getHealth());
        helper.assertTrue(near(boss.staggerFill(), stagger, 0.06), "And of stagger: " + stagger + ", " + boss.staggerFill());
        double took = BossBrainGameTests.hit(boss, one, 5);
        boss.coop().struck(three, 45); // 5% of what it has now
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
        for (ServerPlayer p : List.of(one, two)) boss.coop().struck(p, boss.getMaxHealth());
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
        helper.onEachTick(() -> boss.spendMoves(Kind.TAIL_WAVE, Kind.DEATH_ROLL)); // all it has left is its jaws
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

    /** The apex of a deep land comes on after whoever walks back from its claws. */
    @GameTest(template = "floor", batch = "comesOnDeep", timeoutTicks = 400)
    public static void aDeepLandsApexComesOnAsItWindsUp(GameTestHelper helper) { comesOn(helper, dev.primordia.core.crown.Crown.Step.DEEP); }

    /** The apex of a home land stands where it is, so a walk backwards still clears it. */
    @GameTest(template = "floor", batch = "comesOnHome", timeoutTicks = 400)
    public static void aHomeLandsApexStandsAsItWindsUp(GameTestHelper helper) { comesOn(helper, dev.primordia.core.crown.Crown.Step.HOME); }

    private static void comesOn(GameTestHelper helper, dev.primordia.core.crown.Crown.Step step) {
        var a = BossStuckGameTests.Arena.make(helper);
        CreatureEntity boss = only(a, helper, ApexDesigns.JUNGLE);
        boss.temperForTest(step.temper);
        CreatureEntity foe = BossBrainGameTests.ally(a, a.player(0, 0, 20), 0, 4);
        BossBrainGameTests.hit(boss, foe, 5);
        boss.setTarget(foe);
        net.minecraft.world.phys.Vec3 from = boss.position();
        double[] gap = {boss.distanceTo(foe), 0, foe.getZ(), 0};
        boolean[] seen = {true, false};
        boss.tellForTest(Kind.RAKE); // before it makes a move of its own
        helper.onEachTick(() -> {
            if (boss.combatPhase() == Phase.TELL && boss.combatKind() == Kind.RAKE && !seen[1]) {
                gap[2] += dev.primordia.core.companion.BossPhases.WALK; // walks straight back from it
                foe.moveTo(foe.getX(), foe.getY(), gap[2]);
                gap[1] = boss.distanceTo(foe);
                gap[3] = boss.position().subtract(from).horizontalDistance();
            } else seen[1] = true;
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(seen[1], "Its wind-up isn't over");
            double came = gap[3];
            String how = step + " came " + came + ", from " + gap[0] + " apart to " + gap[1];
            if (step.temper.comesOn() == 0) helper.assertTrue(came < 0.1 && gap[1] > gap[0] + 2.5, "It should stand, and be walked away from: " + how);
            else helper.assertTrue(came > 2.5 && gap[1] < gap[0] + 0.5, "It should keep up with a walk backwards: " + how);
            a.done(boss, foe);
        });
    }
}
