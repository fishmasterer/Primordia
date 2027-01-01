package dev.primordia.neoforge.test;

import dev.primordia.core.civ.hero.Hero;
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
import dev.primordia.neoforge.form.Evade;
import dev.primordia.neoforge.form.Forms;
import dev.primordia.neoforge.form.PlayerHeavy;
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

/** What each technique of Tail and horns does, and that nothing of it happens without it ({@link Techniques}, {@link PlayerHeavy}). */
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
        Vec3 at = helper.absoluteVec(new Vec3(x, 1, z));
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
        Skills.set(p.server, p.getUUID(), Skill.CLAWS, 100);
        Skills.set(p.server, p.getUUID(), Skill.TAIL, 49);
        helper.assertFalse(Skills.techniqueWaits(p), "Nothing yet, for claws have talents");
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
}
