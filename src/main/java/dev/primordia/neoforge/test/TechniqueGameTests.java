package dev.primordia.neoforge.test;

import dev.primordia.core.civ.hero.Hero;
import dev.primordia.core.companion.ActiveAbility;
import dev.primordia.core.companion.CombatRules;
import dev.primordia.core.companion.HeavyMoves;
import dev.primordia.core.companion.MoveRules;
import dev.primordia.core.companion.MoveRules.Kind;
import dev.primordia.core.companion.MoveRules.Phase;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.GenomeEdits;
import dev.primordia.core.progress.StageGoals;
import dev.primordia.core.skill.Sheet;
import dev.primordia.core.skill.Skill;
import dev.primordia.core.skill.SkillRules;
import dev.primordia.core.skill.Talent;
import dev.primordia.core.skill.TechniqueRules;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.hero.Heroes;
import dev.primordia.neoforge.data.PartDataLoader;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.entity.Presets;
import dev.primordia.neoforge.entity.Stuns;
import dev.primordia.neoforge.form.ActiveAbilities;
import dev.primordia.neoforge.form.Evade;
import dev.primordia.neoforge.form.Forms;
import dev.primordia.neoforge.form.PlayerHeavy;
import dev.primordia.neoforge.form.WallCatches;
import dev.primordia.neoforge.skill.ClawTechniques;
import dev.primordia.neoforge.skill.Skills;
import dev.primordia.neoforge.skill.Talents;
import dev.primordia.neoforge.skill.Techniques;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.Optional;
import java.util.UUID;

/** What each technique does, and that nothing of it happens without it ({@link Techniques}, {@link ClawTechniques}, {@link PlayerHeavy}). */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class TechniqueGameTests {
    private TechniqueGameTests() {}

    private static final String CLUB = "detail_tail_club", TUSKS = "mouth_tusks", HORNS = "detail_horns";

    /** A body on legs that have no move of their own, as stout ones have. */
    private static Genome body(UUID of, String... parts) {
        Genome g = Presets.ALL.get("biped").apply(of);
        for (String part : parts) g = GenomeEdits.addPart(g, PartDataLoader.INSTANCE.get("primordia:" + part).orElseThrow());
        return g;
    }

    /** Somebody with these parts who has come all the way in Tail and horns, in the middle of the floor and facing south. */
    private static ServerPlayer somebody(GameTestHelper helper, String... parts) {
        ServerPlayer p = TestPlayers.mock(helper);
        Forms.set(p, Optional.of(body(p.getUUID(), parts)));
        TestPlayers.ready(p);
        PlayerHeavy.resetForTest(p);
        Skills.set(p.server, p.getUUID(), Skill.TAIL, Skill.TOP);
        put(helper, p, 4, 5);
        return p;
    }

    private static void put(GameTestHelper helper, LivingEntity e, double x, double z) {
        Vec3 at = helper.absoluteVec(new Vec3(x, 2, z));
        e.moveTo(at.x, at.y, at.z, 0, 0);
        e.setOnGround(true);
    }

    private static void learns(GameTestHelper helper, ServerPlayer p, Talent... what) {
        for (Talent t : what) helper.assertTrue(Talents.choose(p, t), "Open to them: " + t);
    }

    /** A cow that stands where it is put, {@code scale} times as big as they come. */
    private static Mob cow(GameTestHelper helper, double x, double z, double scale) {
        Mob e = helper.spawnWithNoFreeWill(EntityType.COW, new BlockPos(0, 1, 0));
        e.getAttribute(Attributes.MAX_HEALTH).setBaseValue(100);
        e.getAttribute(Attributes.SCALE).setBaseValue(scale);
        e.refreshDimensions();
        put(helper, e, x, z);
        fresh(e);
        return e;
    }

    private static void fresh(LivingEntity e) {
        e.setHealth(e.getMaxHealth());
        e.invulnerableTime = 0;
        e.removeAllEffects();
        e.setDeltaMovement(Vec3.ZERO);
    }

    /** One of the player's own, which stands where it is put. */
    private static CreatureEntity kin(GameTestHelper helper, ServerPlayer p, double x, double z) {
        CreatureEntity c = HeroGameTests.companion(helper, p);
        c.setNoAi(true);
        put(helper, c, x, z);
        return c;
    }

    private static CreatureEntity wild(GameTestHelper helper, double x, double z, double scale) {
        CreatureEntity c = helper.spawn(Primordia.CREATURE.get(), new BlockPos(0, 1, 0));
        c.setGenome(Presets.ALL.get("starter").apply(new UUID(7, 7)));
        c.setNoAi(true);
        c.getAttribute(Attributes.SCALE).setBaseValue(scale);
        c.refreshDimensions();
        put(helper, c, x, z);
        return c;
    }

    /** This one of the player's is a hero who has learnt these. */
    private static void hero(ServerPlayer p, CreatureEntity c, Talent... what) {
        Sheet s = Sheet.NONE;
        for (Talent t : what) s = s.with(t);
        Heroes.forTestsPut(p.server, Hero.named(c.getUUID(), p.getUUID(), Hero.Kind.COMPANION, "Ash").with(s));
    }

    private static void done(GameTestHelper helper, ServerPlayer p, CreatureEntity... own) {
        for (CreatureEntity c : own) {
            Heroes.dismiss(p.server, c.getUUID());
            c.discard();
        }
        helper.succeed();
    }

    /** Presses the key at {@code now} and sees the move through its wind-up. */
    private static void heavy(GameTestHelper helper, ServerPlayer p, long now) {
        helper.assertTrue(PlayerHeavy.use(p, now), "The move started");
        PlayerHeavy.tick(p, now + HeavyMoves.WINDUP_TICKS);
    }

    private static void again(GameTestHelper helper, ServerPlayer p, long now) {
        PlayerHeavy.resetForTest(p);
        heavy(helper, p, now);
    }

    private static boolean down(LivingEntity e) {
        if (e instanceof CreatureEntity c) return c.combatPhase() == Phase.STUNNED;
        var slow = e.getEffect(MobEffects.MOVEMENT_SLOWDOWN);
        return slow != null && slow.getAmplifier() == 9 && slow.getDuration() == TechniqueRules.TRIP_TICKS;
    }

    private static double pushed(LivingEntity e) { return e.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE); }

    private static boolean near(double a, double b) { return Math.abs(a - b) < 0.01; }

    // ---- points -----------------------------------------------------------------------------------------------------

    @GameTest(template = "floor", batch = "techniques")
    public static void pointsOfTheTailAddNoDamage(GameTestHelper helper) {
        ServerPlayer p = somebody(helper, CLUB);
        Mob back = cow(helper, 4, 3.2, 1);
        long now = helper.getLevel().getGameTime();
        Skills.set(p.server, p.getUUID(), Skill.TAIL, 0);
        again(helper, p, now);
        double none = 100 - back.getHealth(), made = p.getAttributeValue(Attributes.ATTACK_DAMAGE) * MoveRules.shape(Kind.TAIL_SLAM).damage() * (1 + SkillRules.PRACTISED);
        fresh(back);
        Skills.set(p.server, p.getUUID(), Skill.TAIL, 300);
        again(helper, p, now);
        helper.assertTrue(near(none, made) && near(100 - back.getHealth(), made), "What a practised tail does, at 0 and at 300: " + none + " and " + (100 - back.getHealth()) + ", not " + made);
        fresh(back);
        learns(helper, p, Talent.TRIP, Talent.SWEEP_AND_GORE, Talent.TURNING_CHARGE, Talent.PROP, Talent.SKID_SLAM, Talent.GROUND_SHAKE);
        again(helper, p, now);
        helper.assertTrue(near(100 - back.getHealth(), made), "And no technique changes it: " + (100 - back.getHealth()));
        helper.succeed();
    }

    /** What a player is told at login: that there is a technique to choose, until there is none. A talent that waits is not one. */
    @GameTest(template = "floor", batch = "techniques")
    public static void aTechniqueWaitsUntilItIsChosen(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Forms.set(p, Optional.of(body(p.getUUID())));
        TestPlayers.ready(p);
        Skills.set(p.server, p.getUUID(), Skill.RUNNING, 100);
        Skills.set(p.server, p.getUUID(), Skill.TAIL, 49);
        helper.assertFalse(Skills.techniqueWaits(p), "Nothing yet, for feet have talents");
        Skills.set(p.server, p.getUUID(), Skill.TAIL, 100);
        helper.assertTrue(Skills.techniqueWaits(p), "Two levels of them");
        learns(helper, p, Talent.TRIP);
        helper.assertTrue(Skills.techniqueWaits(p), "One is left");
        learns(helper, p, Talent.KIN_TRIP);
        helper.assertFalse(Skills.techniqueWaits(p), "None is left");
        helper.succeed();
    }

    // ---- trips ------------------------------------------------------------------------------------------------------

    @GameTest(template = "floor", batch = "techniques")
    public static void aSlamAndASweepTrip(GameTestHelper helper) {
        ServerPlayer p = somebody(helper, CLUB, TUSKS);
        Mob back = cow(helper, 3.5, 3.4, 0.5), front = cow(helper, 4, 6.5, 0.5);
        CreatureEntity creature = wild(helper, 4.6, 3.6, 0.5);
        creature.getAttribute(Attributes.MAX_HEALTH).setBaseValue(100);
        creature.setHealth(100);
        long now = helper.getLevel().getGameTime();
        again(helper, p, now);
        helper.assertTrue(back.getHealth() < 100 && creature.getHealth() < 100 && !down(back) && !down(creature), "A slam leaves them on their feet");
        fresh(back);
        fresh(creature);
        learns(helper, p, Talent.TRIP);
        again(helper, p, now);
        helper.assertTrue(down(back) && down(creature) && !down(front), "With Trip it takes those it hit off theirs: " + back.getEffect(MobEffects.MOVEMENT_SLOWDOWN) + ", " + creature.combatPhase());
        back.discard();
        creature.discard();
        again(helper, p, now);
        helper.assertTrue(front.getHealth() < 100 && down(front), "And so does a sweep");
        helper.succeed();
    }

    /** By size, as the rules say; a boss only has its stagger bar filled a little. */
    @GameTest(template = "floor", batch = "techniques")
    public static void aTripFellsNobodyBiggerAndNoBoss(GameTestHelper helper) {
        ServerPlayer p = somebody(helper, CLUB);
        double size = TechniqueRules.size(p.getBbWidth(), p.getBbHeight()), cow = TechniqueRules.size(0.9, 1.4);
        Mob just = cow(helper, 2, 3, Math.cbrt(size * TechniqueRules.AS_BIG * 0.98 / cow)), over = cow(helper, 6, 3, Math.cbrt(size * TechniqueRules.AS_BIG * 1.02 / cow));
        Techniques.trip(p, just);
        Techniques.trip(p, over);
        helper.assertTrue(down(just) && !down(over), "As big as they are, and no bigger");
        CreatureEntity giant = wild(helper, 4, 8, 0.2);
        giant.setRank(StageGoals.Rank.GIANT);
        giant.clearStaggerForTest();
        Techniques.trip(p, giant);
        helper.assertTrue(!down(giant) && near(giant.staggerFill(), TechniqueRules.TRIP_STAGGER_SHARE), "A giant however small only staggers: " + giant.combatPhase() + ", " + giant.staggerFill());
        giant.discard();
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "techniques")
    public static void kinAreTaughtToTripAndAHeroMayKnowHow(GameTestHelper helper) {
        ServerPlayer p = somebody(helper, CLUB);
        CreatureEntity c = kin(helper, p, 6, 6);
        Mob back = cow(helper, 6, 4.4, 0.5);
        c.setTarget(back);
        c.landForTest(Kind.TAIL_SLAM);
        helper.assertTrue(back.getHealth() < 100 && !down(back), "Its slam leaves them on their feet: " + back.getHealth());
        fresh(back);
        hero(p, c, Talent.TRIP);
        c.landForTest(Kind.TAIL_SLAM);
        helper.assertTrue(back.getHealth() < 100 && !down(back), "A hero without the part has no use for what they know");
        c.setGenome(body(c.getUUID(), CLUB));
        fresh(back);
        c.landForTest(Kind.TAIL_SLAM);
        helper.assertTrue(down(back), "One with it trips by themselves");
        Heroes.dismiss(p.server, c.getUUID());
        fresh(back);
        learns(helper, p, Talent.KIN_TRIP);
        c.landForTest(Kind.TAIL_SLAM);
        helper.assertTrue(down(back), "Anybody does who was taught to");
        fresh(back);
        put(helper, p, 6 + TechniqueRules.TAUGHT_NEAR + 1, 6);
        c.landForTest(Kind.TAIL_SLAM);
        helper.assertTrue(back.getHealth() < 100 && !down(back), "But only near their player");
        done(helper, p, c);
    }

    // ---- links ------------------------------------------------------------------------------------------------------

    @GameTest(template = "floor", batch = "techniques")
    public static void aSweepFollowsASlamOnce(GameTestHelper helper) {
        ServerPlayer p = somebody(helper, CLUB, TUSKS);
        Mob back = cow(helper, 4, 3.2, 1), front = cow(helper, 4, 6.8, 1);
        long now = helper.getLevel().getGameTime(), landed = now + HeavyMoves.WINDUP_TICKS, sweeps = landed + 1 + TechniqueRules.LINK_WINDUP_TICKS;
        again(helper, p, now);
        helper.assertTrue(back.getHealth() < 100 && !PlayerHeavy.use(p, landed + 1), "Nothing follows by itself");
        learns(helper, p, Talent.SWEEP_AND_GORE);
        fresh(back);
        again(helper, p, now);
        int left = PlayerHeavy.cooldownLeft(p);
        helper.assertTrue(left > 0 && PlayerHeavy.use(p, landed + 1) && PlayerHeavy.cooldownLeft(p) == left, "The sweep comes at once, and the key recharges as it did");
        PlayerHeavy.tick(p, sweeps - 1);
        helper.assertTrue(front.getHealth() == 100, "It can be seen coming");
        PlayerHeavy.tick(p, sweeps);
        helper.assertTrue(front.getHealth() < 100, "Then it lands");
        helper.assertTrue(!PlayerHeavy.use(p, sweeps + 1), "And no move comes twice");
        fresh(back);
        again(helper, p, now);
        helper.assertTrue(!PlayerHeavy.use(p, landed + TechniqueRules.LINK_TICKS + 1) && PlayerHeavy.use(p, landed + TechniqueRules.LINK_TICKS), "It has so long to follow and no longer");
        back.discard();
        PlayerHeavy.resetForTest(p);
        Forms.set(p, Optional.of(body(p.getUUID(), CLUB)));
        heavy(helper, p, now);
        helper.assertTrue(!PlayerHeavy.use(p, landed + 1), "Nothing follows a slam that hit nobody");
        helper.succeed();
    }

    /** Horns without tusks: the charge follows, along the way they look, and ends the chain though they know how to slam out of one. */
    @GameTest(template = "floor", batch = "techniques")
    public static void aChargeFollowsASlamWithoutTusks(GameTestHelper helper) {
        ServerPlayer p = somebody(helper, CLUB, HORNS);
        Mob back = cow(helper, 4, 3.2, 1);
        learns(helper, p, Talent.SWEEP_AND_GORE, Talent.SKID_SLAM);
        long now = helper.getLevel().getGameTime(), press = now + HeavyMoves.WINDUP_TICKS + 1, runs = press + TechniqueRules.LINK_WINDUP_TICKS;
        again(helper, p, now);
        p.setYRot(-90);
        helper.assertTrue(back.getHealth() < 100 && PlayerHeavy.use(p, press), "The charge follows");
        PlayerHeavy.tick(p, runs);
        PlayerHeavy.tick(p, runs + 1);
        helper.assertTrue(near(p.getDeltaMovement().x, MoveRules.CHARGE_RUN_SPEED), "It runs where they look: " + p.getDeltaMovement());
        helper.assertTrue(!PlayerHeavy.use(p, runs + 1), "And no second slam comes out of it");
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "techniques")
    public static void aSlamComesOutOfACharge(GameTestHelper helper) {
        ServerPlayer p = somebody(helper, CLUB, HORNS);
        long now = helper.getLevel().getGameTime(), runs = now + HeavyMoves.WINDUP_TICKS, slams = runs + 1 + TechniqueRules.LINK_WINDUP_TICKS;
        helper.assertTrue(PlayerHeavy.moveFor(p) == Kind.TAIL_SLAM, "A tail comes before horns");
        learns(helper, p, Talent.SKID_SLAM);
        helper.assertTrue(PlayerHeavy.moveFor(p) == Kind.CHARGE, "But not for one who slams out of a charge");
        Forms.set(p, Optional.of(GenomeEdits.addPart(body(p.getUUID(), CLUB, HORNS), PartDataLoader.INSTANCE.get("primordia:leg_stout").orElseThrow())));
        helper.assertTrue(PlayerHeavy.moveFor(p) == Kind.CHARGE, "Nor with legs that stomp");
        Forms.set(p, Optional.of(body(p.getUUID(), CLUB, HORNS)));
        again(helper, p, now);
        Mob ahead = cow(helper, 4, 7.2, 1), back = cow(helper, 4, 3.2, 1);
        PlayerHeavy.tick(p, runs + 1);
        helper.assertTrue(near(p.getDeltaMovement().z, MoveRules.CHARGE_RUN_SPEED) && ahead.getHealth() == 100, "Under way, and not there yet");
        p.setYRot(90);
        int left = PlayerHeavy.cooldownLeft(p);
        helper.assertTrue(PlayerHeavy.use(p, runs + 1) && p.getDeltaMovement().z < MoveRules.CHARGE_RUN_SPEED / 2 && PlayerHeavy.cooldownLeft(p) == left, "It skids: " + p.getDeltaMovement());
        PlayerHeavy.tick(p, slams);
        helper.assertTrue(ahead.getHealth() < 100 && back.getHealth() == 100, "And slams what was ahead: " + ahead.getHealth() + ", " + back.getHealth());
        helper.assertTrue(!PlayerHeavy.use(p, slams + 1), "Nothing more follows");

        ahead.discard();
        back.discard();
        p.setYRot(0);
        again(helper, p, now);
        for (long t = runs + 1; t <= runs + HeavyMoves.CHARGE_TICKS; t++) PlayerHeavy.tick(p, t);
        long ended = runs + HeavyMoves.CHARGE_TICKS;
        helper.assertTrue(!PlayerHeavy.use(p, ended + TechniqueRules.LINK_TICKS + 1) && PlayerHeavy.use(p, ended + TechniqueRules.LINK_TICKS), "For a moment after it ran past as well");
        helper.succeed();
    }

    // ---- twists on the moves ----------------------------------------------------------------------------------------

    @GameTest(template = "floor", batch = "techniques")
    public static void aChargeTurnsWhereTheyLook(GameTestHelper helper) {
        ServerPlayer p = somebody(helper, HORNS);
        long now = helper.getLevel().getGameTime(), runs = now + HeavyMoves.WINDUP_TICKS;
        again(helper, p, now);
        p.setYRot(-90);
        PlayerHeavy.tick(p, runs + 1);
        helper.assertTrue(near(p.getDeltaMovement().x, 0) && near(p.getDeltaMovement().z, MoveRules.CHARGE_RUN_SPEED), "Straight on, wherever they look: " + p.getDeltaMovement());
        learns(helper, p, Talent.TURNING_CHARGE);
        p.setYRot(0);
        again(helper, p, now);
        p.setYRot(-90);
        for (int i = 1; i <= 3; i++) PlayerHeavy.tick(p, runs + i);
        double turned = Math.toRadians(3 * TechniqueRules.CHARGE_TURN);
        helper.assertTrue(near(p.getDeltaMovement().x, Math.sin(turned) * MoveRules.CHARGE_RUN_SPEED) && near(p.getDeltaMovement().z, Math.cos(turned) * MoveRules.CHARGE_RUN_SPEED),
                "A little further round each tick: " + p.getDeltaMovement());
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "techniques")
    public static void theGroundShakesFurtherAndSlows(GameTestHelper helper) {
        ServerPlayer p = somebody(helper, CLUB);
        double edge = p.getBbWidth() / 2 + MoveRules.shape(Kind.TAIL_SLAM).reach() + 0.45;
        Mob close = cow(helper, 4, 3.2, 1), far = cow(helper, 4, 5 - edge - 1, 1), out = cow(helper, 4, 5 - edge - TechniqueRules.SHAKE_REACH - 0.3, 1);
        long now = helper.getLevel().getGameTime();
        again(helper, p, now);
        double hit = 100 - close.getHealth();
        helper.assertTrue(hit > 0 && far.getHealth() == 100, "Out of reach");
        fresh(close);
        learns(helper, p, Talent.GROUND_SHAKE);
        again(helper, p, now);
        var slow = far.getEffect(MobEffects.MOVEMENT_SLOWDOWN);
        helper.assertTrue(near(100 - close.getHealth(), hit) && near(100 - far.getHealth(), hit) && out.getHealth() == 100, "Further, and no harder: " + far.getHealth() + ", " + out.getHealth());
        helper.assertTrue(slow != null && slow.getAmplifier() < 9 && slow.getDuration() == TechniqueRules.SHAKE_SLOW_TICKS && !close.hasEffect(MobEffects.MOVEMENT_SLOWDOWN), "Only those it reached by that are slowed: " + slow);

        CreatureEntity c = kin(helper, p, 8, 5);
        close.discard();
        out.discard();
        put(helper, far, 8, 5 - c.getBbWidth() / 2 - MoveRules.shape(Kind.TAIL_SLAM).reach() - 0.45 - 1);
        fresh(far);
        c.setGenome(body(c.getUUID(), CLUB));
        put(helper, far, 8, 5 - c.getBbWidth() / 2 - MoveRules.shape(Kind.TAIL_SLAM).reach() - 0.45 - 1);
        c.setTarget(far);
        c.landForTest(Kind.TAIL_SLAM);
        helper.assertTrue(far.getHealth() == 100, "A companion's own reaches no further");
        hero(p, c, Talent.GROUND_SHAKE);
        c.landForTest(Kind.TAIL_SLAM);
        helper.assertTrue(far.getHealth() < 100, "A hero's who knows how does");
        done(helper, p, c);
    }

    // ---- bracing and standing firm ----------------------------------------------------------------------------------

    @GameTest(template = "floor", batch = "techniques")
    public static void aTailPropsABrace(GameTestHelper helper) {
        ServerPlayer p = somebody(helper, CLUB);
        double plain = pushed(p);
        helper.assertTrue(Evade.hold(p) && pushed(p) == plain, "A brace by itself");
        Evade.release(p);
        learns(helper, p, Talent.PROP);
        helper.assertTrue(pushed(p) == plain && Evade.hold(p) && near(pushed(p), plain + TechniqueRules.PROPPED), "Propped on the tail while they brace: " + pushed(p));
        Evade.release(p);
        helper.assertTrue(pushed(p) == plain, "And no longer");

        CreatureEntity c = kin(helper, p, 6, 6);
        c.setGenome(body(c.getUUID(), CLUB));
        double own = pushed(c);
        Techniques.stand(p);
        helper.assertTrue(pushed(c) == own, "It is nobody else's");
        hero(p, c, Talent.PROP);
        Techniques.stand(p);
        helper.assertTrue(near(pushed(c), own + TechniqueRules.PROPPED), "A hero who knows how always stands so: " + pushed(c));
        Heroes.dismiss(p.server, c.getUUID());
        Techniques.stand(p);
        helper.assertTrue(pushed(c) == own, "As long as they are one");
        done(helper, p, c);
    }

    @GameTest(template = "floor", batch = "techniques")
    public static void theyBraceTogether(GameTestHelper helper) {
        ServerPlayer p = somebody(helper, CLUB);
        CreatureEntity c = kin(helper, p, 5, 6);
        Mob by = cow(helper, 7, 6, 1);
        helper.assertTrue(Evade.hold(p), "They brace");
        double plain = struck(c, by);
        helper.assertTrue(plain > 0 && c.getDeltaMovement().horizontalDistance() > 0, "It is hurt and thrown as ever");
        learns(helper, p, Talent.BRACE_TOGETHER);
        double braced = struck(c, by);
        helper.assertTrue(Math.abs(braced / plain - TechniqueRules.BRACED_TAKES) < 0.03 && c.getDeltaMovement().horizontalDistance() == 0, "It takes less and stands: " + braced + " of " + plain + ", " + c.getDeltaMovement());
        Evade.release(p);
        helper.assertTrue(near(struck(c, by), plain), "Only while their player does");
        done(helper, p, c);
    }

    private static double struck(LivingEntity e, LivingEntity by) {
        fresh(e);
        e.hurt(e.damageSources().mobAttack(by), 4);
        return e.getMaxHealth() - e.getHealth();
    }

    /** Taught by the player or by a hero beside them, near them and nowhere else. */
    @GameTest(template = "floor", batch = "techniques")
    public static void theLineStandsFirm(GameTestHelper helper) {
        ServerPlayer p = somebody(helper, CLUB);
        CreatureEntity c = kin(helper, p, 6, 6), other = kin(helper, p, 2, 6);
        double plain = pushed(c);
        Techniques.stand(p);
        helper.assertTrue(pushed(c) == plain, "As they come");
        hero(p, other, Talent.FIRM_LINE);
        Techniques.stand(p);
        helper.assertTrue(near(pushed(c), plain + TechniqueRules.FIRM), "A hero taught them: " + pushed(c));
        Heroes.dismiss(p.server, other.getUUID());
        Techniques.stand(p);
        helper.assertTrue(pushed(c) == plain, "And is gone");
        learns(helper, p, Talent.FIRM_LINE);
        Techniques.stand(p);
        helper.assertTrue(near(pushed(c), plain + TechniqueRules.FIRM), "Their player did");
        put(helper, c, 4 + TechniqueRules.TAUGHT_NEAR + 1, 5);
        Techniques.stand(p);
        helper.assertTrue(pushed(c) == plain && near(pushed(other), plain + TechniqueRules.FIRM), "Not so far off");
        done(helper, p, c, other);
    }

    // ---- with the player's own moves --------------------------------------------------------------------------------

    @GameTest(template = "floor", batch = "techniques")
    public static void theyRunBesideACharge(GameTestHelper helper) {
        ServerPlayer p = somebody(helper, HORNS);
        CreatureEntity c = kin(helper, p, 7, 5);
        Mob met = cow(helper, 7, 6.2, 0.5);
        long now = helper.getLevel().getGameTime(), runs = now + HeavyMoves.WINDUP_TICKS;
        again(helper, p, now);
        PlayerHeavy.tick(p, runs + 1);
        helper.assertTrue(met.getHealth() == 100 && c.getDeltaMovement().z == 0, "They run alone");
        learns(helper, p, Talent.WEDGE);
        again(helper, p, now);
        PlayerHeavy.tick(p, runs + 1);
        double blow = c.getAttributeValue(Attributes.ATTACK_DAMAGE) * TechniqueRules.WEDGE_BLOW;
        helper.assertTrue(near(c.getDeltaMovement().z, MoveRules.CHARGE_RUN_SPEED), "It runs along: " + c.getDeltaMovement());
        helper.assertTrue(near(100 - met.getHealth(), blow) && down(met) && met.getLastHurtByMob() == c, "And runs down whom it meets: " + met.getHealth() + ", not " + (100 - blow));
        met.invulnerableTime = 0;
        for (int i = 2; i <= TechniqueRules.WEDGE_TICKS + 2; i++) PlayerHeavy.tick(p, runs + i);
        helper.assertTrue(near(100 - met.getHealth(), blow) && c.getDeltaMovement().z < MoveRules.CHARGE_RUN_SPEED / 2, "Once, and then it stops: " + met.getHealth() + ", " + c.getDeltaMovement());
        done(helper, p, c);
    }

    @GameTest(template = "floor", batch = "techniques")
    public static void theyStompWithASlam(GameTestHelper helper) {
        ServerPlayer p = somebody(helper, CLUB);
        CreatureEntity c = kin(helper, p, 4, 8), friend = kin(helper, p, 3, 8);
        Mob back = cow(helper, 4, 3.2, 1), beside = cow(helper, 5.5, 8, 1);
        friend.setOnGround(false);
        float whole = friend.getHealth();
        long now = helper.getLevel().getGameTime();
        again(helper, p, now);
        helper.assertTrue(back.getHealth() < 100 && beside.getHealth() == 100, "They slam alone");
        learns(helper, p, Talent.STOMP_WITH_ME);
        fresh(back);
        again(helper, p, now);
        double blow = c.getAttributeValue(Attributes.ATTACK_DAMAGE) * TechniqueRules.STOMP_BLOW;
        helper.assertTrue(near(100 - beside.getHealth(), blow) && beside.getLastHurtByMob() == c && friend.getHealth() == whole, "One who stands stomps, and hurts none of theirs: " + beside.getHealth() + ", not " + (100 - blow));
        fresh(beside);
        put(helper, back, 4, -3);
        again(helper, p, now);
        helper.assertTrue(beside.getHealth() == 100, "Not with a slam that hit nobody");
        done(helper, p, c, friend);
    }

    /** A hero's own charge turns after whom it is after; a companion's runs straight on. */
    @GameTest(template = "floor", batch = "techniques")
    public static void aHerosChargeTurns(GameTestHelper helper) {
        ServerPlayer p = somebody(helper, CLUB);
        CreatureEntity plain = kin(helper, p, 6, 2), c = kin(helper, p, 6, 2);
        Mob prey = cow(helper, 1, 2, 1); // west of them, and they begin southward
        for (CreatureEntity x : new CreatureEntity[]{plain, c}) {
            x.setGenome(body(x.getUUID(), HORNS));
            put(helper, x, 6, 2);
            x.setTarget(prey);
        }
        hero(p, c, Talent.TURNING_CHARGE);
        plain.chargeForTest(3);
        c.chargeForTest(3);
        double turned = Math.toRadians(3 * TechniqueRules.CHARGE_TURN);
        helper.assertTrue(near(plain.getDeltaMovement().x, 0) && plain.getDeltaMovement().z > 0, "Straight on: " + plain.getDeltaMovement());
        helper.assertTrue(near(c.getDeltaMovement().x / c.getDeltaMovement().z, -Math.tan(turned)), "It turns after them: " + c.getDeltaMovement());
        done(helper, p, plain, c);
    }

    // ---- Claws and jaws: theirs -------------------------------------------------------------------------------------

    private static final String FANGS = "mouth_fangs", CLAW = "arm_claw";

    /** Somebody with a biting mouth who has come all the way in Claws and jaws too, in the middle of the floor and facing south. */
    private static ServerPlayer hunter(GameTestHelper helper, String... parts) {
        ServerPlayer p = somebody(helper, java.util.stream.Stream.concat(java.util.stream.Stream.of(FANGS), java.util.Arrays.stream(parts)).toArray(String[]::new));
        Skills.set(p.server, p.getUUID(), Skill.CLAWS, Skill.TOP);
        Skills.set(p.server, p.getUUID(), Skill.RUNNING, Skill.TOP);
        return p;
    }

    /** A Lunge at whatever stands before them. */
    private static void lunge(GameTestHelper helper, ServerPlayer p) {
        ActiveAbilities.resetForTest(p);
        helper.assertTrue(ActiveAbilities.use(p, 0) && !ActiveAbilities.isLunging((net.minecraft.world.entity.player.Player) p), "They leap, and bite at once");
    }

    /** A plain bite; what was done to it before stays. */
    private static double bite(LivingEntity by, LivingEntity e) {
        e.setHealth(e.getMaxHealth());
        e.invulnerableTime = 0;
        e.hurt(by instanceof ServerPlayer p ? p.damageSources().playerAttack(p) : by.damageSources().mobAttack(by), 4);
        return e.getMaxHealth() - e.getHealth();
    }

    private static boolean held(LivingEntity e, int ticks) {
        var slow = e.getEffect(MobEffects.MOVEMENT_SLOWDOWN);
        return Stuns.held(e) && slow.getDuration() == ticks;
    }

    /** Just in front of them, in reach of a Lunge. */
    private static Mob ahead(GameTestHelper helper, ServerPlayer p, double scale) {
        Mob e = cow(helper, 1, 1, scale);
        before(helper, p, e);
        return e;
    }

    private static void before(GameTestHelper helper, ServerPlayer p, LivingEntity e) { put(helper, e, 4, 5 + (p.getBbWidth() + e.getBbWidth()) / 2 + 0.4); }

    @GameTest(template = "floor", batch = "techniques")
    public static void pointsOfClawsMakeTheirHeavyMovesComeSooner(GameTestHelper helper) {
        ServerPlayer p = hunter(helper, CLAW, CLAW);
        long now = helper.getLevel().getGameTime();
        Skills.set(p.server, p.getUUID(), Skill.CLAWS, 0);
        helper.assertTrue(PlayerHeavy.moveFor(p) == Kind.DOUBLE_SWIPE, "Claws swipe: " + PlayerHeavy.moveFor(p));
        again(helper, p, now);
        int none = PlayerHeavy.cooldownLeft(p);
        Skills.set(p.server, p.getUUID(), Skill.CLAWS, 300);
        again(helper, p, now);
        int top = PlayerHeavy.cooldownLeft(p);
        helper.assertTrue(none > 0 && Math.abs(top - none * SkillRules.rest(300)) <= 1, "Two thirds of the wait at 300: " + top + " of " + none);
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "techniques")
    public static void aLungeHoldsOnToASmallOne(GameTestHelper helper) {
        ServerPlayer p = hunter(helper);
        Mob prey = ahead(helper, p, 0.5);
        lunge(helper, p);
        helper.assertTrue(prey.getHealth() < 100 && !Stuns.held(prey) && ClawTechniques.holds(p) == null && prey.getDeltaMovement().z > 0.1, "A Lunge knocks it away: " + prey.getDeltaMovement());
        learns(helper, p, Talent.HOLD_ON);
        fresh(prey);
        lunge(helper, p);
        helper.assertTrue(held(prey, TechniqueRules.HOLD_TICKS) && ClawTechniques.holds(p) == prey && prey.getDeltaMovement().horizontalDistance() < 1e-6, "With Hold on it stays where it is: " + prey.getDeltaMovement());
        for (int i = 1; i < TechniqueRules.HOLD_TICKS; i++) Techniques.tick(p);
        helper.assertTrue(ClawTechniques.holds(p) == prey, "As long as that");
        Techniques.tick(p);
        helper.assertTrue(ClawTechniques.holds(p) == null, "And no longer");
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "techniques")
    public static void aBiggerOneCarriesThemAlong(GameTestHelper helper) {
        ServerPlayer p = hunter(helper);
        learns(helper, p, Talent.HOLD_ON);
        Mob big = ahead(helper, p, 2);
        lunge(helper, p);
        helper.assertTrue(ClawTechniques.holds(p) == big && !Stuns.held(big), "It goes where it likes");
        p.setDeltaMovement(Vec3.ZERO);
        Techniques.tick(p);
        helper.assertTrue(p.getDeltaMovement().equals(Vec3.ZERO), "Beside it they move as they like: " + p.getDeltaMovement());
        put(helper, big, 4, 5 + big.getBbWidth() / 2 + p.getBbWidth() / 2 + CombatRules.lungeHitRadius(p.getScale()) + 1);
        p.fallDistance = 3;
        Techniques.tick(p);
        helper.assertTrue(p.getDeltaMovement().z > 0.3 && ClawTechniques.holds(p) == big && p.fallDistance == 0, "When it goes they go with it: " + p.getDeltaMovement());
        p.setDeltaMovement(Vec3.ZERO);
        int z = (int) Math.floor(5 + p.getBbWidth() / 2 + 0.1);
        for (int x = 2; x < 7; x++) for (int y = 2; y < 6; y++) helper.setBlock(new BlockPos(x, y, z), net.minecraft.world.level.block.Blocks.STONE);
        Techniques.tick(p);
        helper.assertTrue(ClawTechniques.holds(p) == null && p.getDeltaMovement().equals(Vec3.ZERO), "But through no wall: " + p.getDeltaMovement());
        helper.succeed();
    }

    /** Each thing that ends a grip before its time. */
    @GameTest(template = "floor", batch = "techniques")
    public static void aGripLetsGo(GameTestHelper helper) {
        ServerPlayer p = hunter(helper);
        learns(helper, p, Talent.HOLD_ON);
        for (String what : new String[]{"sidestep", "far", "dead", "gone", "riding", "stays"}) {
            Evade.resetForTest(p);
            p.stopRiding();
            put(helper, p, 4, 5);
            Mob prey = ahead(helper, p, 0.5), seat = null;
            lunge(helper, p);
            helper.assertTrue(ClawTechniques.holds(p) == prey, "Held: " + what);
            switch (what) {
                case "sidestep" -> helper.assertTrue(Evade.step(p, 1, 0), "They step aside");
                case "far" -> put(helper, prey, 4, 5 + TechniqueRules.HOLD_LETS_GO + 2);
                case "dead" -> prey.kill();
                case "gone" -> prey.discard();
                case "riding" -> {
                    seat = cow(helper, 1, 1, 1);
                    p.startRiding(seat, true);
                }
                default -> {}
            }
            if (what.equals("sidestep")) helper.assertTrue(ClawTechniques.holds(p) == null && !Stuns.held(prey), "At once, and it is free too");
            Techniques.tick(p);
            helper.assertTrue(ClawTechniques.holds(p) == null != what.equals("stays"), "Whether it lets go: " + what);
            if (what.equals("far")) helper.assertTrue(!Stuns.held(prey), "and it runs");
            prey.discard();
            if (seat != null) {
                p.stopRiding();
                seat.discard();
            }
        }
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "techniques", timeoutTicks = 200)
    public static void aLungeFollowsASwipeOnce(GameTestHelper helper) { // once the world is old enough for a swipe of a while ago
        helper.runAfterDelay(TechniqueRules.LINK_TICKS_OLD_HUNTER + 2 * HeavyMoves.WINDUP_TICKS, () -> followsASwipe(helper));
    }

    private static void followsASwipe(GameTestHelper helper) {
        ServerPlayer p = hunter(helper, CLAW, CLAW);
        Mob front = ahead(helper, p, 1);
        long now = helper.getLevel().getGameTime(), before = now - HeavyMoves.WINDUP_TICKS;
        ActiveAbility key = ActiveAbility.LUNGE;
        lunge(helper, p);
        int left = ActiveAbilities.cooldownLeft(p, key);
        fresh(front);
        again(helper, p, before);
        helper.assertTrue(left > 0 && front.getHealth() < 100 && !ActiveAbilities.use(p, 0), "It waits as ever: " + left);
        learns(helper, p, Talent.RAKE);
        helper.assertTrue(ActiveAbilities.use(p, 0) && ActiveAbilities.cooldownLeft(p, key) == left, "Now it comes at once, and its own wait runs on: " + ActiveAbilities.cooldownLeft(p, key) + ", not " + left);
        helper.assertTrue(!ActiveAbilities.use(p, 0), "Once");
        PlayerHeavy.tick(p, now + MoveRules.SWIPE_GAP_TICKS);
        helper.assertTrue(!ActiveAbilities.use(p, 0), "And not again after the second of the two swipes");
        fresh(front);
        again(helper, p, before - TechniqueRules.LINK_TICKS - 1);
        helper.assertTrue(!ActiveAbilities.use(p, 0), "It has so long to follow");
        learns(helper, p, Talent.OLD_HUNTER);
        fresh(front);
        again(helper, p, before - TechniqueRules.LINK_TICKS_OLD_HUNTER);
        helper.assertTrue(ActiveAbilities.use(p, 0), "and for an old hunter longer");
        fresh(front);
        again(helper, p, before - TechniqueRules.LINK_TICKS_OLD_HUNTER - 1);
        helper.assertTrue(!ActiveAbilities.use(p, 0), "but not for ever");

        fresh(front);
        again(helper, p, before);
        front.discard();
        helper.assertTrue(ActiveAbilities.use(p, 0), "It follows though they got away");
        ActiveAbilities.tickLungeForTest(p, now + CombatRules.LUNGE_WINDOW_TICKS);
        helper.assertTrue(!ActiveAbilities.isLunging((net.minecraft.world.entity.player.Player) p) && ActiveAbilities.cooldownLeft(p, key) == left, "And a miss doesn't touch the wait either: " + ActiveAbilities.cooldownLeft(p, key));
        fresh(front);
        again(helper, p, before);
        helper.assertTrue(!ActiveAbilities.use(p, 0), "Nothing follows a swipe that hit nobody");
        ActiveAbilities.resetForTest(p);
        helper.assertTrue(ActiveAbilities.use(p, 0) && ActiveAbilities.cooldownLeft(p, key) > 0, "A Lunge by itself is what it was");
        helper.succeed();
    }

    /** Old hunter is of Claws and jaws, but the links of Tail and horns wait as long for them. */
    @GameTest(template = "floor", batch = "techniques")
    public static void anOldHunterHasLongerForEveryLink(GameTestHelper helper) {
        ServerPlayer p = hunter(helper, CLUB, TUSKS);
        Mob back = cow(helper, 4, 3.2, 1);
        learns(helper, p, Talent.SWEEP_AND_GORE);
        long now = helper.getLevel().getGameTime(), landed = now + HeavyMoves.WINDUP_TICKS;
        again(helper, p, now);
        helper.assertTrue(!PlayerHeavy.use(p, landed + TechniqueRules.LINK_TICKS + 1), "Too late for anybody else");
        learns(helper, p, Talent.OLD_HUNTER);
        fresh(back);
        again(helper, p, now);
        helper.assertTrue(!PlayerHeavy.use(p, landed + TechniqueRules.LINK_TICKS_OLD_HUNTER + 1) && PlayerHeavy.use(p, landed + TechniqueRules.LINK_TICKS_OLD_HUNTER), "But not for them");
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "techniques")
    public static void aBiteOutOfAFallKnocksDown(GameTestHelper helper) {
        ServerPlayer p = hunter(helper);
        Mob prey = ahead(helper, p, 0.5), big = cow(helper, 6.5, 6.5, 2);
        p.setOnGround(false);
        p.fallDistance = 3;
        double plain = bite(p, prey);
        helper.assertTrue(plain > 0 && !down(prey), "It stays on its feet");
        learns(helper, p, Talent.DROP_BITE);
        helper.assertTrue(near(bite(p, prey), plain) && down(prey), "Knocked down, and bitten no harder");
        bite(p, big);
        helper.assertTrue(!down(big), "Not one that is bigger");
        fresh(prey);
        p.fallDistance = (float) TechniqueRules.DROP_FALL - 0.1f;
        bite(p, prey);
        helper.assertTrue(!down(prey), "Nor after a little hop");
        p.setKnownMovement(new Vec3(0, 0, TechniqueRules.DROP_SPEED + 0.01));
        bite(p, prey);
        helper.assertTrue(down(prey), "But out of a pounce");
        fresh(prey);
        p.setOnGround(true);
        p.fallDistance = 3;
        bite(p, prey);
        helper.assertTrue(!down(prey), "And never from the ground");

        p.fallDistance = 0;
        p.setOnGround(false);
        lunge(helper, p);
        helper.assertTrue(prey.getHealth() < 100 && !down(prey), "A Lunge is always fast, so that counts for nothing");
        fresh(prey);
        before(helper, p, prey);
        p.fallDistance = 3;
        lunge(helper, p);
        helper.assertTrue(down(prey), "One out of a fall knocks down");
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "techniques")
    public static void aBiteAfterALungeWrenches(GameTestHelper helper) {
        ServerPlayer p = hunter(helper);
        Mob prey = ahead(helper, p, 0.5);
        lunge(helper, p);
        bite(p, prey);
        helper.assertTrue(prey.getDeltaMovement().horizontalDistance() < 1, "A bite is a bite: " + prey.getDeltaMovement());
        learns(helper, p, Talent.HOLD_ON, Talent.SHAKE);
        fresh(prey);
        before(helper, p, prey);
        bite(p, prey);
        helper.assertTrue(prey.getDeltaMovement().horizontalDistance() < 1, "And so is one without a Lunge: " + prey.getDeltaMovement());
        fresh(prey);
        lunge(helper, p);
        helper.assertTrue(Stuns.held(prey), "Held");
        bite(p, prey);
        helper.assertTrue(near(prey.getDeltaMovement().z, TechniqueRules.THROWN) && near(prey.getDeltaMovement().y, TechniqueRules.THROWN_UP) && !Stuns.held(prey) && ClawTechniques.holds(p) == null, "Thrown out of the grip: " + prey.getDeltaMovement());
        prey.setDeltaMovement(Vec3.ZERO);
        prey.discard();
        prey = ahead(helper, p, 0.5);
        lunge(helper, p);
        for (int i = 0; i < TechniqueRules.SHAKE_TICKS; i++) Techniques.tick(p);
        prey.setDeltaMovement(Vec3.ZERO);
        bite(p, prey);
        helper.assertTrue(prey.getDeltaMovement().horizontalDistance() < 1, "Too late: " + prey.getDeltaMovement());
        prey.discard();

        CreatureEntity giant = wild(helper, 4, 6.3, 0.5);
        giant.setRank(StageGoals.Rank.GIANT);
        giant.getAttribute(Attributes.SCALE).setBaseValue(0.5);
        giant.refreshDimensions();
        before(helper, p, giant);
        lunge(helper, p);
        giant.clearStaggerForTest();
        bite(p, giant);
        double wrenched = giant.staggerFill();
        giant.clearStaggerForTest();
        bite(p, giant);
        helper.assertTrue(near(wrenched - giant.staggerFill(), TechniqueRules.SHAKE_STAGGER_SHARE), "A giant staggers, once: " + wrenched + ", then " + giant.staggerFill());
        giant.discard();
        helper.succeed();
    }

    /** What the server has to do with a wall that is caught; that the body hangs there is their own game's, which no test here sees. */
    @GameTest(template = "floor", batch = "techniques")
    public static void aWallCaughtEndsAFall(GameTestHelper helper) {
        ServerPlayer p = hunter(helper);
        for (int y = 2; y < 6; y++) helper.setBlock(new BlockPos(6, y, 5), net.minecraft.world.level.block.Blocks.STONE);
        put(helper, p, 6 - p.getBbWidth() / 2 - 0.02, 5.5);
        p.setOnGround(false);
        p.fallDistance = 9;
        helper.assertTrue(WallCatches.wall(p, 0.1) == net.minecraft.core.Direction.EAST, "There is the wall: " + WallCatches.wall(p, 0.1));
        helper.assertTrue(!WallCatches.caught(p) && p.fallDistance == 9, "Nobody catches it by themselves");
        learns(helper, p, Talent.WALL_CATCH);
        p.setOnGround(true);
        helper.assertTrue(!WallCatches.caught(p), "Nor from the ground");
        p.setOnGround(false);
        put(helper, p, 3, 5.5);
        p.setOnGround(false);
        helper.assertTrue(!WallCatches.caught(p) && p.fallDistance == 9, "Nor the air");
        put(helper, p, 6 - p.getBbWidth() / 2 - 0.02, 5.5);
        p.setOnGround(false);
        helper.setBlock(new BlockPos(6, 2, 5), net.minecraft.world.level.block.Blocks.OAK_FENCE);
        helper.assertTrue(!WallCatches.caught(p), "Nor what is no wall");
        helper.setBlock(new BlockPos(6, 2, 5), net.minecraft.world.level.block.Blocks.STONE);
        helper.assertTrue(WallCatches.caught(p) && p.fallDistance == 0, "Their claws do");
        p.fallDistance = 9;
        helper.assertTrue(!WallCatches.caught(p) && p.fallDistance == 9, "But not every moment");
        helper.succeed();
    }

    // ---- Claws and jaws: what they teach ----------------------------------------------------------------------------

    @GameTest(template = "floor", batch = "techniques")
    public static void theyJoinIn(GameTestHelper helper) {
        ServerPlayer p = hunter(helper);
        CreatureEntity c = kin(helper, p, 6, 5), busy = kin(helper, p, 2, 5), sits = kin(helper, p, 6, 2);
        Mob first = ahead(helper, p, 1), other = cow(helper, 1, 7, 1), third = cow(helper, 1, 1, 1);
        sits.setOrderedToSit(true);
        bite(p, first);
        helper.assertTrue(c.getTarget() == null, "They look on");
        learns(helper, p, Talent.JOIN_IN);
        busy.setTarget(other);
        other.setHealth(50);
        bite(p, first);
        helper.assertTrue(c.getTarget() == first && busy.getTarget() == other && sits.getTarget() == null, "Whoever isn't at somebody hurt goes for it: " + c.getTarget() + ", " + busy.getTarget() + ", " + sits.getTarget());
        c.setTarget(null);
        bite(p, first);
        helper.assertTrue(c.getTarget() == null, "The first blow sends them, and no other");
        busy.setTarget(other);
        other.setHealth(100);
        bite(p, third);
        helper.assertTrue(c.getTarget() == third && busy.getTarget() == third, "And those whose foe isn't hurt yet turn from it");
        done(helper, p, c, busy, sits);
    }

    @GameTest(template = "floor", batch = "techniques")
    public static void kinAreTaughtTheGrip(GameTestHelper helper) {
        ServerPlayer p = hunter(helper);
        CreatureEntity c = kin(helper, p, 6, 6);
        Mob prey = cow(helper, 6, 7.2, 0.4), big = cow(helper, 2, 7, 2.5);
        Stuns.resetForTest();
        helper.assertTrue(c.doHurtTarget(prey) && !Stuns.held(prey), "A bite by itself holds nobody");
        learns(helper, p, Talent.KIN_HOLD);
        prey.invulnerableTime = 0;
        helper.assertTrue(c.doHurtTarget(prey) && held(prey, TechniqueRules.KIN_HOLD_TICKS), "Now it does");
        helper.assertTrue(c.doHurtTarget(big) && !Stuns.held(big), "But nobody bigger than it is");
        fresh(prey);
        helper.assertTrue(c.doHurtTarget(prey) && !Stuns.held(prey), "Nor the same one again so soon");

        Heroes.dismiss(p.server, c.getUUID());
        hero(p, c, Talent.HOLD_ON);
        Stuns.resetForTest();
        fresh(prey);
        helper.assertTrue(c.doHurtTarget(prey) && held(prey, TechniqueRules.HOLD_TICKS), "A hero who knows how holds longer");
        hero(p, c, Talent.SHAKE);
        prey.setDeltaMovement(Vec3.ZERO);
        prey.invulnerableTime = 0;
        helper.assertTrue(c.doHurtTarget(prey) && !Stuns.held(prey) && near(prey.getDeltaMovement().horizontalDistance(), TechniqueRules.THROWN) && near(prey.getDeltaMovement().y, TechniqueRules.THROWN_UP), "And one who can shake throws what is held: " + prey.getDeltaMovement());

        ServerPlayer other = TestPlayers.mock(helper);
        var pet = helper.spawnWithNoFreeWill(EntityType.WOLF, new BlockPos(6, 2, 7));
        pet.getAttribute(Attributes.SCALE).setBaseValue(0.5);
        pet.tame(other);
        Heroes.dismiss(p.server, c.getUUID());
        c.doHurtTarget(pet);
        helper.assertTrue(!Stuns.held(pet), "Nothing of it at another player's");
        pet.discard();
        done(helper, p, c);
    }

    @GameTest(template = "floor", batch = "techniques")
    public static void twoOfThemPin(GameTestHelper helper) {
        ServerPlayer p = hunter(helper);
        CreatureEntity a = kin(helper, p, 6, 6), b = kin(helper, p, 2, 6), prey = wild(helper, 4, 7, 0.4);
        prey.getAttribute(Attributes.MAX_HEALTH).setBaseValue(100);
        Mob cow = cow(helper, 7, 7, 0.4), big = cow(helper, 1, 7, 2.5);
        Stuns.resetForTest();
        bite(a, prey);
        bite(b, prey);
        helper.assertTrue(!prey.isPinned(), "Two bites are two bites");
        learns(helper, p, Talent.TWO_PIN);
        bite(a, prey);
        bite(a, prey);
        helper.assertTrue(!prey.isPinned(), "It takes two of them");
        bite(b, prey);
        helper.assertTrue(prey.isPinned(), "Who pin it");
        prey.unpin();
        bite(a, prey);
        helper.assertTrue(!prey.isPinned(), "Not again until it was over");
        bite(a, cow);
        bite(b, cow);
        helper.assertTrue(held(cow, TechniqueRules.PIN_TICKS), "Anything else is held: " + cow.getEffect(MobEffects.MOVEMENT_SLOWDOWN));
        bite(a, big);
        bite(b, big);
        helper.assertTrue(!Stuns.held(big), "Nobody bigger than both of them");
        prey.discard();
        done(helper, p, a, b);
    }

    @GameTest(template = "floor", batch = "techniques")
    public static void theyFollowALungeIn(GameTestHelper helper) {
        ServerPlayer p = hunter(helper);
        CreatureEntity c = kin(helper, p, 7, 4), sits = kin(helper, p, 1, 4);
        sits.setOrderedToSit(true);
        Mob prey = ahead(helper, p, 1);
        lunge(helper, p);
        helper.assertTrue(prey.getHealth() < 100 && c.getTarget() == null, "They stay behind");
        learns(helper, p, Talent.FOLLOW_ME_IN);
        fresh(prey);
        before(helper, p, prey);
        lunge(helper, p);
        helper.assertTrue(c.getTarget() == prey && near(c.getDeltaMovement().y, TechniqueRules.FOLLOW_UP) && c.getDeltaMovement().x < 0 && c.getDeltaMovement().z > 0 && c.getDeltaMovement().horizontalDistance() <= TechniqueRules.FOLLOW_LEAP + 1e-6,
                "Now they leap at the same one: " + c.getTarget() + ", " + c.getDeltaMovement());
        helper.assertTrue(sits.getTarget() == null && sits.getDeltaMovement().horizontalDistance() == 0, "But not who was told to stay");
        c.setTarget(null);
        bite(p, prey);
        helper.assertTrue(c.getTarget() == null, "Nor after a plain bite");
        p.setOnGround(false);
        p.fallDistance = 3;
        bite(p, prey);
        helper.assertTrue(c.getTarget() == prey, "Out of a fall they do");
        done(helper, p, c, sits);
    }

    @GameTest(template = "floor", batch = "techniques")
    public static void theyFinishWhatGoesDown(GameTestHelper helper) {
        ServerPlayer p = hunter(helper, HORNS);
        CreatureEntity c = kin(helper, p, 7, 4);
        Mob prey = cow(helper, 1, 7, 0.5), other = cow(helper, 7, 1, 1), run = ahead(helper, p, 0.5);
        other.setHealth(50);
        c.setTarget(other);
        helper.assertTrue(Techniques.trip(p, prey) && c.getTarget() == other, "They stay at theirs");
        learns(helper, p, Talent.FINISH_IT);
        helper.assertTrue(Techniques.trip(p, prey) && c.getTarget() == prey, "Now they turn on whoever is down");
        long now = helper.getLevel().getGameTime(), runs = now + HeavyMoves.WINDUP_TICKS;
        again(helper, p, now);
        PlayerHeavy.tick(p, runs + 1);
        helper.assertTrue(run.getHealth() < 100 && c.getTarget() == run, "And on whom a charge ran down: " + run.getHealth());
        c.setTarget(other);
        helper.assertTrue(!Techniques.trip(p, cow(helper, 1, 1, 3)) && c.getTarget() == other, "Not on one that stands");
        done(helper, p, c);
    }
}
