package dev.primordia.neoforge.test;

import dev.primordia.core.companion.EvadeRules;
import dev.primordia.core.companion.EvadeRules.Step;
import dev.primordia.core.companion.MoveRules;
import dev.primordia.core.companion.MoveRules.Kind;
import dev.primordia.core.companion.MoveRules.Phase;
import dev.primordia.core.companion.MoveRules.Tempo;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.GenomeEdits;
import dev.primordia.core.journal.InstinctPrompts.Prompt;
import dev.primordia.core.progress.StageGoals.Rank;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.data.PartDataLoader;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.entity.NestBlock;
import dev.primordia.neoforge.entity.Presets;
import dev.primordia.neoforge.form.Evade;
import dev.primordia.neoforge.form.Forms;
import dev.primordia.neoforge.network.EvadePayload;
import dev.primordia.neoforge.progress.ApexDesigns;
import dev.primordia.neoforge.progress.Prompts;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.PlayLevelSoundEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.function.Consumer;

/** The player's side of a fight: wind-ups you can read, the glint before a strike, and Evade. */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class DefenceGameTests {
    private DefenceGameTests() {}

    private static CreatureEntity creature(GameTestHelper helper, String preset, double z) {
        CreatureEntity c = helper.spawn(Primordia.CREATURE.get(), new BlockPos(3, 1, 0));
        c.setGenome(Presets.ALL.get(preset).apply(UUID.randomUUID()));
        c.moveTo(helper.absoluteVec(new Vec3(3.5, 1, z)));
        return c;
    }

    /** A pack creature that stands still to be struck at. */
    private static CreatureEntity bait(GameTestHelper helper, double z) {
        CreatureEntity c = creature(helper, "starter", z);
        c.tame(TestPlayers.mock(helper));
        c.setNoAi(true);
        return c;
    }

    /**
     * Follows {@code c} from its first tell until that tell ends, then checks when its head glinted, the colour, and how
     * long the tell was.
     */
    private static void followTell(GameTestHelper helper, CreatureEntity c, Kind expected, Tempo tempo) {
        int[] told = {-1}, struck = {-1}, glint = {-1};
        SoundEvent[] heard = new SoundEvent[1];
        Consumer<PlayLevelSoundEvent.AtPosition> ear = e -> {
            SoundEvent s = e.getSound() == null ? null : e.getSound().value();
            if ((s != PrimordiaSounds.GLINT.get() && s != PrimordiaSounds.GLINT_RED.get()) || e.getLevel() != c.level()
                    || e.getPosition().distanceToSqr(c.position()) > 1) return;
            if (glint[0] < 0) {
                glint[0] = (int) helper.getTick();
                heard[0] = s;
            }
        };
        NeoForge.EVENT_BUS.addListener(PlayLevelSoundEvent.AtPosition.class, ear);
        helper.onEachTick(() -> {
            if (told[0] < 0 && c.combatPhase() == Phase.TELL) told[0] = (int) helper.getTick();
            else if (told[0] >= 0 && struck[0] < 0 && c.combatPhase() != Phase.TELL) struck[0] = (int) helper.getTick();
            if (struck[0] < 0) return;
            NeoForge.EVENT_BUS.unregister(ear);
            Kind k = c.combatKind();
            c.discard();
            helper.assertTrue(expected == null || k == expected, "It made a " + k);
            int tell = MoveRules.duration(k, Phase.TELL, tempo, false), lock = MoveRules.aimLock(k.weight, tempo);
            helper.assertTrue(Math.abs(struck[0] - told[0] - tell) <= 1, "Its " + k + " wound up for " + (struck[0] - told[0]) + " ticks, not " + tell);
            helper.assertTrue(glint[0] >= 0, "Its head never glinted");
            helper.assertTrue(Math.abs(struck[0] - glint[0] - lock) <= 1, "It glinted " + (struck[0] - glint[0]) + " ticks before the strike, not " + lock);
            helper.assertTrue(heard[0] == (MoveRules.shape(k).blockable() ? PrimordiaSounds.GLINT : PrimordiaSounds.GLINT_RED).get(), "The wrong glint for a " + k);
            helper.succeed();
        });
    }

    @GameTest(template = "floor", batch = "glints", timeoutTicks = 300)
    public static void aWildBiteGlintsWhite(GameTestHelper helper) {
        CreatureGameTests.clearArena(helper);
        CreatureEntity c = creature(helper, "hexapod", 5.5);
        c.setTarget(bait(helper, 4));
        followTell(helper, c, null, Tempo.WILD);
    }

    /** Its target was in reach and is now two blocks off, middle to middle: it used to stand there for good. */
    @GameTest(template = "floor", batch = "laststep", timeoutTicks = 200)
    public static void aWideCreatureTakesTheLastStep(GameTestHelper helper) {
        CreatureEntity c = creature(helper, "hexapod", 5.5), bait = bait(helper, 4);
        c.setTarget(bait);
        helper.runAfterDelay(1, () -> {
            c.moveTo(helper.absoluteVec(new Vec3(3.5, 2, 5.5)));
            bait.moveTo(helper.absoluteVec(new Vec3(3.5, 2, 3.5)));
            helper.assertFalse(c.isWithinMeleeAttackRange(bait), "Setup: just out of reach");
            helper.succeedWhen(() -> {
                helper.assertTrue(c.isWindingUp(), "It never strikes, at " + helper.relativeVec(c.position()));
                c.discard();
            });
        });
    }

    @GameTest(template = "floor", batch = "glintsred", timeoutTicks = 400)
    public static void anApexChargeWindsUpLongerAndGlintsRed(GameTestHelper helper) {
        CreatureGameTests.clearArena(helper);
        CreatureEntity apex = creature(helper, "hexapod", 0.5);
        apex.setGenome(ApexDesigns.badlands(helper.getLevel()));
        apex.setRank(Rank.APEX);
        apex.setNoAi(true); // no walking up to bite while the charge recharges
        helper.onEachTick(() -> apex.spendMoves(Kind.FURROW, Kind.DUST_KICK)); // only the charge is left to it
        apex.setTarget(bait(helper, 6.5));
        followTell(helper, apex, Kind.CHARGE, Tempo.BOSS);
    }

    // ---- Evade ----------------------------------------------------------------------------------------------

    /** Mock players shrug off every hit for their first three seconds, as vanilla's do after joining. */
    private static final int SETTLED = 65;

    /** A player as a creature with {@code parts}, facing +z from the arena's middle, ready to be hit. */
    private static ServerPlayer defender(GameTestHelper helper, String... parts) {
        CreatureGameTests.clearArena(helper);
        ServerPlayer p = TestPlayers.mock(helper);
        p.setGameMode(GameType.SURVIVAL);
        p.moveTo(helper.absoluteVec(new Vec3(3.5, 1, 3.5)));
        NestBlock.hatch(p);
        wear(p, parts);
        p.setYRot(0);
        p.setXRot(0);
        p.setOnGround(true);
        return p;
    }

    private static void wear(ServerPlayer p, String... parts) {
        Genome g = Presets.ALL.get("starter").apply(p.getUUID());
        g = g.withParts(List.of());
        for (String id : parts) g = GenomeEdits.addPart(g, PartDataLoader.INSTANCE.get(id).orElseThrow());
        Forms.set(p, Optional.of(g));
        Evade.resetForTest(p);
    }

    /** A wild creature that stands still {@code dz} blocks from the player's front (behind, if negative), as tall as they are. */
    private static CreatureEntity attacker(GameTestHelper helper, ServerPlayer p, double dz) {
        CreatureEntity c = creature(helper, "hexapod", 3.5 + dz);
        c.setNoAi(true);
        c.setTarget(p);
        resize(p, c, 1);
        return c;
    }

    /** Sizes the player so the creature is {@code times} their height. */
    private static void resize(ServerPlayer p, CreatureEntity c, double times) {
        var scale = p.getAttribute(Attributes.SCALE);
        scale.removeModifiers();
        scale.setBaseValue(c.getBbHeight() / 1.8 / times);
    }

    /** What share of a {@code kind} hit from {@code c} the player takes, compared with one they don't defend against. */
    private static double share(ServerPlayer p, CreatureEntity c, Kind kind) {
        double landed = hit(p, c, kind);
        Evade.release(p);
        return landed / hit(p, c, kind);
    }

    private static double hit(ServerPlayer p, CreatureEntity c, Kind kind) {
        p.setHealth(p.getMaxHealth());
        p.invulnerableTime = 0;
        c.strikeForTest(kind);
        p.hurt(p.damageSources().mobAttack(c), 3);
        return p.getMaxHealth() - p.getHealth();
    }

    /** Holds the key until it is too late to parry, then runs {@code then}. */
    private static void braced(GameTestHelper helper, ServerPlayer p, Runnable then) {
        Evade.resetForTest(p);
        helper.assertTrue(Evade.hold(p), "Holding the key should brace");
        after(helper, EvadeRules.PARRY_TICKS + 2, then);
    }

    private record Later(long tick, Runnable run) {}

    /**
     * {@code helper.runAfterDelay} that may be used from inside another one. Vanilla walks a map while it runs them, and
     * adding to it then can crash the server. The first call of a test must come from the test method itself.
     */
    private static void after(GameTestHelper helper, int ticks, Runnable run) {
        List<Later> queue = LATER.computeIfAbsent(helper, h -> {
            List<Later> q = new ArrayList<>();
            h.onEachTick(() -> {
                for (Later l : List.copyOf(q)) {
                    if (l.tick() > h.getTick()) continue;
                    q.remove(l);
                    l.run().run();
                }
            });
            return q;
        });
        queue.add(new Later(helper.getTick() + ticks, run));
    }

    private static final Map<GameTestHelper, List<Later>> LATER = new WeakHashMap<>(); // memory-only: running tests

    /** They learn Evading as they go, which makes the next one cheaper. */
    private static double learnt(ServerPlayer p) {
        return dev.primordia.core.skill.SkillRules.evade(dev.primordia.neoforge.skill.BodySkills.value(p, dev.primordia.core.skill.Skill.EVADING));
    }

    private static void near(GameTestHelper helper, double got, double want, String what) {
        helper.assertTrue(Math.abs(got - want) < 0.02, what + ": expected " + want + ", got " + got);
    }

    @GameTest(template = "floor", batch = "evade", timeoutTicks = 200)
    public static void aBraceStopsLightHitsAndHalvesHeavyOnes(GameTestHelper helper) {
        ServerPlayer p = defender(helper);
        CreatureEntity c = attacker(helper, p, 2);
        after(helper, SETTLED, () -> braced(helper, p, () -> {
            double full = Evade.stamina(p);
            near(helper, share(p, c, Kind.SNAP), 0, "A braced bite");
            near(helper, full - Evade.stamina(p), EvadeRules.BRACE_LIGHT * learnt(p), "What it costs");
            braced(helper, p, () -> {
                near(helper, share(p, c, Kind.CRUNCH), 0.5, "A braced crunch");
                near(helper, full - Evade.stamina(p), EvadeRules.BRACE_HEAVY * learnt(p), "What it costs");
                braced(helper, p, () -> {
                    near(helper, share(p, c, Kind.STOMP), 1, "A stomp at a brace");
                    near(helper, full - Evade.stamina(p), 0, "What it costs");
                    helper.succeed();
                });
            });
        }));
    }

    @GameTest(template = "floor", batch = "evade", timeoutTicks = 200)
    public static void armourStopsHeavyHitsAndAShellGuardsTheBack(GameTestHelper helper) {
        ServerPlayer p = defender(helper, "primordia:leg_armored");
        CreatureEntity front = attacker(helper, p, 2);
        after(helper, SETTLED, () -> braced(helper, p, () -> {
            near(helper, share(p, front, Kind.CRUNCH), 0, "A crunch at armoured legs");
            CreatureEntity behind = attacker(helper, p, -2);
            braced(helper, p, () -> {
                near(helper, share(p, behind, Kind.SNAP), 1, "A bite from behind");
                wear(p, "primordia:torso_shell");
                resize(p, behind, 1);
                braced(helper, p, () -> {
                    double full = Evade.stamina(p);
                    near(helper, share(p, behind, Kind.CRUNCH), 0, "A crunch at a shell from behind");
                    near(helper, full - Evade.stamina(p), EvadeRules.BRACE_HEAVY * EvadeRules.PLATED_COST * learnt(p), "What it costs");
                    helper.succeed();
                });
            });
        }));
    }

    @GameTest(template = "floor", batch = "evade", timeoutTicks = 200)
    public static void aMuchBiggerCreatureHitsAStepHarder(GameTestHelper helper) {
        ServerPlayer p = defender(helper);
        CreatureEntity c = attacker(helper, p, 2);
        resize(p, c, 2.5);
        after(helper, SETTLED, () -> braced(helper, p, () -> {
            near(helper, share(p, c, Kind.SNAP), 0.5, "A giant's bite");
            braced(helper, p, () -> {
                near(helper, share(p, c, Kind.CRUNCH), 1, "A giant's crunch");
                helper.succeed();
            });
        }));
    }

    @GameTest(template = "floor", batch = "evade", timeoutTicks = 200)
    public static void aParryStopsAnyWhiteHitAndLeavesItOpen(GameTestHelper helper) {
        ServerPlayer p = defender(helper, "primordia:horn_single");
        CreatureEntity c = attacker(helper, p, 2);
        c.setRank(Rank.ALPHA);
        resize(p, c, 1);
        after(helper, SETTLED, () -> {
            Evade.resetForTest(p);
            Evade.drainForTest(p, 40);
            double bar = c.staggerFill();
            Evade.hold(p);
            near(helper, hit(p, c, Kind.CRUNCH), 0, "A parried crunch");
            near(helper, Evade.stamina(p), 40 + EvadeRules.PARRY_STAMINA, "Stamina after it");
            near(helper, c.staggerFill() - bar, EvadeRules.PARRY_STAGGER, "The stagger it adds");
            helper.assertTrue(c.getDeltaMovement().z > 0.2, "Horns throw it back, got " + c.getDeltaMovement());
            helper.assertTrue(c.isParriedForTest(), "It should rest longer");
            // A red move is still red.
            near(helper, share(p, c, Kind.CHARGE), 1, "A charge at a parry");
            // Timing help: a hold 9 ticks old is too late without it, and in time with 4 ticks of it.
            Evade.resetForTest(p);
            Evade.handle(p, new EvadePayload(EvadePayload.HOLD, 0, 0, 4));
            after(helper, 9, () -> {
                double before = Evade.stamina(p);
                near(helper, hit(p, c, Kind.CRUNCH), 0, "A late parry with timing help");
                helper.assertTrue(Evade.stamina(p) >= before, "A parry costs nothing");
                helper.succeed();
            });
        });
    }

    @GameTest(template = "floor", batch = "evade", timeoutTicks = 200)
    public static void aParriedCreatureRestsLonger(GameTestHelper helper) {
        ServerPlayer p = defender(helper);
        CreatureEntity c = attacker(helper, p, 2);
        after(helper, SETTLED, () -> {
            Evade.resetForTest(p);
            Evade.hold(p);
            hit(p, c, Kind.SNAP);
            c.parried(EvadeRules.PARRY_REST_TICKS); // a second parry of the same move adds nothing
            c.strikeDoneForTest();
        });
        int[] open = {0};
        helper.onEachTick(() -> {
            if (c.combatPhase() == Phase.RECOVERY) open[0]++;
            else if (open[0] > 0 && c.combatPhase() == Phase.NONE) {
                int want = MoveRules.Weight.LIGHT.recovery + EvadeRules.PARRY_REST_TICKS;
                helper.assertTrue(Math.abs(open[0] - want) <= 1, "It rested " + open[0] + " ticks, not " + want);
                helper.succeed();
            }
        });
    }

    @GameTest(template = "floor", batch = "evade", timeoutTicks = 200)
    public static void drummingOnTheKeyDoesNotParry(GameTestHelper helper) {
        ServerPlayer p = defender(helper);
        CreatureEntity c = attacker(helper, p, 2);
        after(helper, SETTLED, () -> {
            Evade.resetForTest(p);
            Evade.hold(p);
            Evade.release(p);
            after(helper, 3, () -> {
                double before = Evade.stamina(p);
                Evade.hold(p);
                hit(p, c, Kind.SNAP);
                near(helper, before - Evade.stamina(p), EvadeRules.BRACE_LIGHT, "The second hold is a plain brace, and costs");
                // A tap that became a sidestep doesn't count.
                Evade.resetForTest(p);
                Evade.handle(p, new EvadePayload(EvadePayload.HOLD, 0, 0, 0));
                Evade.handle(p, new EvadePayload(EvadePayload.STEP, 1, 0, 0));
                after(helper, Step.SIDESTEP.untouchable + 1, () -> {
                    double left = Evade.stamina(p);
                    Evade.hold(p);
                    hit(p, c, Kind.SNAP);
                    helper.assertTrue(Evade.stamina(p) > left, "Straight after a sidestep a hold can parry");
                    helper.succeed();
                });
            });
        });
    }

    @GameTest(template = "floor", batch = "evade", timeoutTicks = 200)
    public static void outOfStaminaTheBraceBreaks(GameTestHelper helper) {
        ServerPlayer p = defender(helper);
        CreatureEntity c = attacker(helper, p, 2);
        after(helper, SETTLED, () -> braced(helper, p, () -> {
            Evade.drainForTest(p, 5);
            near(helper, share(p, c, Kind.SNAP), 0.5, "A bite that breaks the brace");
            helper.assertTrue(Evade.isWinded(p) && !Evade.isBracing(p), "It should leave them Winded");
            helper.assertFalse(Evade.hold(p), "No brace while Winded");
            helper.assertFalse(Evade.step(p, 1, 0), "No sidestep while Winded");
            long now = helper.getLevel().getGameTime();
            for (int i = 1; i <= 40; i++) Evade.tick(p, now + i);
            double max = EvadeRules.maxStamina(p.getScale()), want = 20 * EvadeRules.refillPerTick(p.getScale());
            near(helper, Evade.stamina(p), Math.min(max, want), "Stamina two seconds later");
            helper.succeed();
        }));
    }

    @GameTest(template = "floor", batch = "evade", timeoutTicks = 200)
    public static void aSidestepGoesWhereYouMoveAndHitsPassThrough(GameTestHelper helper) {
        ServerPlayer p = defender(helper), rival = TestPlayers.mock(helper);
        CreatureEntity c = attacker(helper, p, 2);
        after(helper, SETTLED, () -> {
            Evade.resetForTest(p);
            helper.assertTrue(hit(p, c, Kind.SNAP) > 0, "The bite should hurt to begin with");
            double before = Evade.stamina(p);
            helper.assertTrue(Evade.step(p, 1, 0), "It should sidestep");
            near(helper, before - Evade.stamina(p), EvadeRules.stepCost(Step.SIDESTEP, p.getScale(), false) * learnt(p), "What it costs");
            helper.assertTrue(p.getDeltaMovement().x > 0.4 && Math.abs(p.getDeltaMovement().z) < 1e-6, "Sideways, got " + p.getDeltaMovement());
            near(helper, hit(p, c, Kind.CHARGE), 0, "A charge through a sidestep");
            p.invulnerableTime = 0;
            p.setHealth(p.getMaxHealth());
            p.hurt(p.damageSources().playerAttack(rival), 3);
            near(helper, p.getMaxHealth() - p.getHealth(), 0, "Another player's hit through it");
            after(helper, EvadeRules.Step.SIDESTEP.untouchable + 1, () -> {
                helper.assertTrue(hit(p, c, Kind.SNAP) > 0, "It is over after 6 ticks");
                Evade.step(p, 0, 0);
                helper.assertTrue(p.getDeltaMovement().z < -0.4, "Standing still it goes backwards, got " + p.getDeltaMovement());
                p.setOnGround(false);
                Evade.resetForTest(p);
                helper.assertFalse(Evade.step(p, 1, 0), "Not in the air without wings");
                helper.succeed();
            });
        });
    }

    /** The push a sidestep gives really carries a body that far. */
    @GameTest(template = "floor", batch = "evade", timeoutTicks = 100)
    public static void aSidestepIsThreeBlocks(GameTestHelper helper) {
        CreatureGameTests.clearArena(helper);
        var husk = helper.spawn(EntityType.HUSK, new BlockPos(1, 1, 3));
        husk.removeAllGoals(g -> true);
        after(helper, 10, () -> {
            Vec3 from = husk.position();
            husk.setDeltaMovement(EvadeRules.stepSpeed(Step.SIDESTEP.blocks, Step.SIDESTEP.lift, true), Step.SIDESTEP.lift, 0);
            after(helper, 25, () -> {
                double far = husk.getX() - from.x;
                helper.assertTrue(Math.abs(far - 3) < 0.4, "It went " + far + " blocks");
                helper.succeed();
            });
        });
    }

    @GameTest(template = "floor", batch = "evade", timeoutTicks = 200)
    public static void partsChangeEvade(GameTestHelper helper) {
        ServerPlayer p = defender(helper);
        record Row(String part, Step step, String does) {}
        for (Row r : List.of(new Row("leg_fast", Step.DASH, ""), new Row("leg_jumper", Step.HOP, ""), new Row("leg_stout", Step.HEAVY, "sturdy"),
                new Row("leg_armored", Step.HEAVY, "armoured sturdy"), new Row("warp_gland", Step.BLINK, ""), new Row("body_plates", Step.SIDESTEP, "armoured plated"),
                new Row("torso_shell", Step.SIDESTEP, "armoured plated rear"), new Row("detail_horns", Step.SIDESTEP, "horned"), new Row("mammoth_horn", Step.SIDESTEP, "horned"),
                new Row("mouth_tusks", Step.SIDESTEP, "horned"), new Row("detail_quills", Step.SIDESTEP, "spiky"), new Row("spikes_back", Step.SIDESTEP, "spiky"),
                new Row("tail_blade", Step.SIDESTEP, ""), new Row("brow_ridges", Step.SIDESTEP, ""), new Row("wing_feather", Step.SIDESTEP, "winged"))) {
            wear(p, "primordia:" + r.part());
            var b = Evade.build(p);
            String does = ((b.armoured() ? "armoured " : "") + (b.plated() ? "plated " : "") + (b.rear() ? "rear " : "") + (b.sturdy() ? "sturdy " : "")
                    + (b.horned() ? "horned " : "") + (b.spiky() ? "spiky " : "") + (b.winged() ? "winged " : "")).trim();
            helper.assertTrue(b.step() == r.step() && does.equals(r.does()), r.part() + " gives " + b.step() + " and '" + does + "'");
        }
        wear(p, "primordia:wing_feather");
        p.setOnGround(false);
        helper.assertTrue(Evade.step(p, 1, 0), "Wings sidestep in the air");
        wear(p, "primordia:warp_gland");
        p.setOnGround(true);
        dev.primordia.neoforge.claim.Claims.toggleBypass(p); // a town founded by a test next door may own the ground it lands on
        Vec3 from = p.position();
        helper.assertTrue(Evade.step(p, 1, 0) && p.getX() > from.x + 1, "A Warp Gland blinks the way you move, from " + from + " to " + p.position());
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "evade", timeoutTicks = 200)
    public static void hopsClearSweepsAndSpikesBiteBack(GameTestHelper helper) {
        ServerPlayer p = defender(helper, "primordia:leg_jumper");
        CreatureEntity c = attacker(helper, p, 2);
        after(helper, SETTLED, () -> {
            Evade.resetForTest(p);
            helper.assertTrue(Evade.step(p, 1, 0) && p.getDeltaMovement().y > 0.5, "Jumper legs hop high");
            p.setOnGround(false);
            after(helper, Step.HOP.untouchable + 2, () -> {
                near(helper, hit(p, c, Kind.STOMP), 0, "A stomp under a hop");
                near(helper, hit(p, c, Kind.GORE_SWEEP), 0, "A sweep under a hop");
                helper.assertTrue(hit(p, c, Kind.SNAP) > 0, "A bite still reaches");
                wear(p, "primordia:detail_quills");
                resize(p, c, 1);
                p.setOnGround(true);
                braced(helper, p, () -> {
                    float before = c.getHealth();
                    c.invulnerableTime = 0;
                    hit(p, c, Kind.SNAP);
                    helper.assertTrue(c.getHealth() < before, "Quills hurt a braced bite's biter");
                    helper.succeed();
                });
            });
        });
    }

    /** Other mobs' blows and arrows are light hits to a brace; they are never parried, and explosions go through. */
    @GameTest(template = "floor", batch = "evade", timeoutTicks = 200)
    public static void aBraceStopsOtherMobsToo(GameTestHelper helper) {
        ServerPlayer p = defender(helper);
        CreatureEntity c = attacker(helper, p, 2);
        var husk = helper.spawn(EntityType.HUSK, new BlockPos(3, 1, 5));
        husk.setNoAi(true);
        var arrow = new net.minecraft.world.entity.projectile.Arrow(EntityType.ARROW, helper.getLevel());
        arrow.setPos(p.position().add(0, 1, 1));
        after(helper, SETTLED, () -> {
            resize(p, c, 1);
            var src = p.damageSources();
            Evade.resetForTest(p);
            Evade.hold(p);
            double full = Evade.stamina(p);
            near(helper, lost(p, src.mobAttack(husk)), 0, "A husk's blow");
            near(helper, full - Evade.stamina(p), EvadeRules.BRACE_LIGHT * learnt(p), "What it costs, with no parry");
            near(helper, lost(p, src.arrow(arrow, husk)), 0, "An arrow");
            near(helper, full - Evade.stamina(p), 2 * EvadeRules.BRACE_LIGHT, "What both cost");
            helper.assertTrue(lost(p, src.explosion(husk, husk)) > 0, "An explosion goes through");
            p.setYRot(180);
            helper.assertTrue(lost(p, src.mobAttack(husk)) > 0, "A blow from behind goes through");
            helper.succeed();
        });
    }

    private static double lost(ServerPlayer p, net.minecraft.world.damagesource.DamageSource source) {
        p.setHealth(p.getMaxHealth());
        p.invulnerableTime = 0;
        p.hurt(source, 3);
        return p.getMaxHealth() - p.getHealth();
    }

    @GameTest(template = "floor", batch = "evade", timeoutTicks = 200)
    public static void sturdyLegsAreNotPushedAndBracingIsSlow(GameTestHelper helper) {
        ServerPlayer p = defender(helper);
        CreatureEntity c = attacker(helper, p, 2);
        after(helper, SETTLED, () -> {
            double walk = p.getAttributeValue(Attributes.MOVEMENT_SPEED);
            braced(helper, p, () -> {
                near(helper, p.getAttributeValue(Attributes.MOVEMENT_SPEED) / walk, EvadeRules.BRACE_WALK, "Walking speed while bracing");
                p.setDeltaMovement(Vec3.ZERO);
                hit(p, c, Kind.SNAP);
                helper.assertTrue(p.getDeltaMovement().z < -0.01, "A braced hit pushes a little, got " + p.getDeltaMovement());
                Evade.release(p);
                near(helper, p.getAttributeValue(Attributes.MOVEMENT_SPEED) / walk, 1, "And after it");
                wear(p, "primordia:leg_stout");
                resize(p, c, 1);
                braced(helper, p, () -> {
                    p.setDeltaMovement(Vec3.ZERO);
                    hit(p, c, Kind.CRUNCH);
                    helper.assertTrue(p.getDeltaMovement().horizontalDistance() < 0.01, "Stout legs stand, got " + p.getDeltaMovement());
                    helper.succeed();
                });
            });
        });
    }

    @GameTest(template = "floor", batch = "evade", timeoutTicks = 200)
    public static void aWindUpTeachesEvade(GameTestHelper helper) {
        ServerPlayer p = defender(helper);
        CreatureEntity c = attacker(helper, p, 2);
        after(helper, SETTLED, () -> {
            Evade.resetForTest(p);
            helper.assertFalse(Prompts.retired(p, Prompt.SIDESTEP) || Prompts.retired(p, Prompt.PARRY), "Nothing learned yet");
            Evade.step(p, 1, 0);
            hit(p, c, Kind.SNAP);
            helper.assertTrue(Prompts.retired(p, Prompt.SIDESTEP), "Sidestepping a hit is learned by doing it");
            Evade.resetForTest(p);
            Evade.hold(p);
            hit(p, c, Kind.SNAP);
            helper.assertTrue(Prompts.retired(p, Prompt.PARRY) && !Prompts.retired(p, Prompt.BRACE), "And a parry, not yet a brace");
            helper.succeed();
        });
    }
}
