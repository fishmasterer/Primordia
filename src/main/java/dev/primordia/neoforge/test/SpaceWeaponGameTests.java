package dev.primordia.neoforge.test;

import dev.primordia.core.companion.WeaponRules;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.GenomeEdits;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.data.Evolution;
import dev.primordia.neoforge.data.PartDataLoader;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.entity.NestBlock;
import dev.primordia.neoforge.entity.Stuns;
import dev.primordia.neoforge.form.ActiveAbilities;
import dev.primordia.neoforge.form.Forms;
import dev.primordia.neoforge.form.PlayerShots;
import dev.primordia.neoforge.progress.SpaceParts;
import dev.primordia.neoforge.social.ImpressEncounter;
import dev.primordia.neoforge.social.Social;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.Optional;

/** The Space stage's weapon parts: what stuns, who is knocked out, and winning them over (core.companion.WeaponRules). */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class SpaceWeaponGameTests {
    private SpaceWeaponGameTests() {}

    private static ServerPlayer player(GameTestHelper helper, String... parts) {
        CreatureGameTests.clearArena(helper);
        ServerPlayer p = TestPlayers.mock(helper);
        p.setGameMode(GameType.SURVIVAL);
        p.moveTo(helper.absoluteVec(new Vec3(3.5, 1, 1.5)));
        NestBlock.hatch(p);
        Genome g = Forms.genome(p).orElseThrow();
        for (String id : parts) g = GenomeEdits.addPart(g, PartDataLoader.INSTANCE.get("primordia:" + id).orElseThrow());
        Forms.set(p, Optional.of(g));
        ActiveAbilities.resetForTest(p);
        p.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY); // hatching gives it something to hold
        return p;
    }

    private static CreatureEntity wild(GameTestHelper helper) {
        CreatureEntity c = helper.spawn(Primordia.CREATURE.get(), new BlockPos(3, 1, 5));
        c.finalizeSpawn(helper.getLevel(), helper.getLevel().getCurrentDifficultyAt(c.blockPosition()), MobSpawnType.NATURAL, null);
        c.setNoAi(true);
        return c;
    }

    private static DamageSource weapon(ServerPlayer p, boolean stuns) {
        return new Stuns.Weapon(p.damageSources().playerAttack(p), stuns);
    }

    /** One hit, past the moment of safety after the last. */
    private static boolean hit(LivingEntity e, DamageSource s, float damage) {
        e.invulnerableTime = 0;
        return e.hurt(s, damage);
    }

    private static void knockOut(GameTestHelper helper, CreatureEntity c, ServerPlayer p) {
        hit(c, weapon(p, true), 500);
        helper.assertTrue(c.isKnockedOut() && c.isAlive() && c.getHealth() == 1, "Knocked out at 1 health: " + c.getHealth());
    }

    /** The stun gland's bolt itself: it flies, and leaves a wild creature unconscious; a lethal hit then ends it. */
    @GameTest(template = "floor", batch = "stuns", timeoutTicks = 60)
    public static void aStunBoltKnocksOutAndALethalHitKills(GameTestHelper helper) {
        ServerPlayer p = player(helper, "stun_gland");
        CreatureEntity c = wild(helper);
        c.setHealth(1.5f);
        p.lookAt(EntityAnchorArgument.Anchor.EYES, c.getBoundingBox().getCenter());
        helper.assertTrue(ActiveAbilities.use(p, 3), "It winds up on the Spit key");
        PlayerShots.fireForTest(p);
        helper.succeedWhen(() -> {
            helper.assertTrue(c.isKnockedOut() && c.getHealth() == 1, "Not out yet: " + c.getHealth());
            helper.assertFalse(hit(c, p.damageSources().generic(), 5), "Nothing but a player harms it now");
            helper.assertFalse(hit(c, weapon(p, true), 5), "Nor another stun");
            helper.assertTrue(c.getTarget() == null && !dev.primordia.neoforge.voyage.Specimens.mayLift(p, null, c), "No beam lifts it");
            hit(c, weapon(p, false), 50);
            helper.assertFalse(c.isAlive(), "A blow meant to kill does");
        });
    }

    /** Held, a ready shot waits for you to let go; a hit still loses it, and it never waits for ever. */
    @GameTest(template = "floor", batch = "stuns")
    public static void aHeldShotWaitsUntilYouLetGo(GameTestHelper helper) {
        ServerPlayer p = player(helper, "beam_organ");
        long now = helper.getLevel().getGameTime();
        int tell = dev.primordia.core.companion.Shot.BEAM.tell();
        helper.assertTrue(ActiveAbilities.use(p, 3), "It winds up");
        PlayerShots.hold(p, true);
        PlayerShots.tick(p, now + tell + 20);
        helper.assertTrue(bolts(helper, p) == 0 && PlayerShots.busy(p), "Held, it waits");
        PlayerShots.hold(p, false);
        PlayerShots.tick(p, now + tell + 21);
        helper.assertTrue(bolts(helper, p) == 1, "Let go, it leaves");
        ActiveAbilities.resetForTest(p);
        helper.assertTrue(ActiveAbilities.use(p, 3), "Again");
        PlayerShots.hold(p, true);
        PlayerShots.tick(p, now + tell + dev.primordia.core.companion.ShotFeel.HOLD_TICKS);
        helper.assertTrue(bolts(helper, p) == 2, "It goes by itself in the end");
        helper.succeed();
    }

    /** Six beams one after another, and then it is too hot until it cools. */
    @GameTest(template = "floor", batch = "stuns", timeoutTicks = 400)
    public static void aPartOverheatsAndCools(GameTestHelper helper) {
        ServerPlayer p = player(helper, "beam_organ");
        int[] fired = {0};
        long[] hotAt = {0};
        helper.onEachTick(() -> {
            long now = helper.getLevel().getGameTime();
            if (hotAt[0] == 0) {
                if (ActiveAbilities.use(p, 3)) {
                    PlayerShots.tick(p, now + dev.primordia.core.companion.Shot.BEAM.tell());
                    fired[0]++;
                    if (PlayerShots.strain(p).overheated()) hotAt[0] = now;
                }
            } else if (now - hotAt[0] == 60) helper.assertFalse(ActiveAbilities.use(p, 3), "Too hot to fire");
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(hotAt[0] > 0 && helper.getLevel().getGameTime() - hotAt[0] > 61 && !PlayerShots.strain(p).spent(helper.getLevel().getGameTime()), "Still hot, or never was: " + fired[0]);
            helper.assertTrue(fired[0] == dev.primordia.core.companion.Strain.shots(dev.primordia.core.companion.Shot.BEAM), "After " + fired[0] + " shots");
            helper.assertTrue(ActiveAbilities.use(p, 3), "Cold, it fires again");
        });
    }

    private static int bolts(GameTestHelper helper, ServerPlayer p) {
        return helper.getLevel().getEntitiesOfClass(dev.primordia.neoforge.form.SpitGlob.class, p.getBoundingBox().inflate(6), g -> g.getOwner() == p).size();
    }

    /** Knocked out, it is won over by the usual displays and food, and joins at half its health. */
    @GameTest(template = "floor", batch = "stuns", timeoutTicks = 1200)
    public static void aKnockedOutCreatureIsBefriended(GameTestHelper helper) {
        ServerPlayer p = player(helper);
        CreatureEntity c = wild(helper);
        knockOut(helper, c, p);
        helper.assertTrue(c.mobInteract(p, InteractionHand.MAIN_HAND).consumesAction() && c.impress().isWith(p) && Social.inStance(p), "Greeting opens it");
        var taste = ImpressEncounter.taste(c);
        helper.onEachTick(() -> {
            var enc = c.impress();
            if (!enc.active() || enc.wish().isEmpty()) return;
            var wish = enc.wish().get();
            if (wish.isFood()) enc.giveFood(c, p, new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse(taste.food()))));
            else enc.answer(c, p, wish.display().get(), taste.power());
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(c.isOwnedBy(p), "Not yet: active " + c.impress().active() + ", rapport " + c.impress().rapport() + ", out " + c.isKnockedOut());
            helper.assertTrue(!c.isKnockedOut() && !c.isDowned() && c.getHealth() >= c.getMaxHealth() * 0.49, "Up again at half: " + c.getHealth());
        });
    }

    /** The first try is the one who did it; left alone, it comes round at a quarter health. */
    @GameTest(template = "floor", batch = "stuns", timeoutTicks = 100)
    public static void theFirstTryIsYoursThenItWakes(GameTestHelper helper) {
        ServerPlayer p = player(helper), other = player(helper);
        CreatureEntity c = wild(helper);
        knockOut(helper, c, p);
        helper.assertTrue(c.outForOthers(other) && !c.outForOthers(p), "Whoever knocked it out goes first");
        helper.assertFalse(Social.greet(other, c), "Nobody else opens it");
        Social.setStance(other, false);
        c.setOutTicksForTest(5);
        helper.succeedWhen(() -> helper.assertTrue(!c.isKnockedOut() && c.isAlive() && c.getHealth() >= c.getMaxHealth() * 0.24 && c.getHealth() < c.getMaxHealth() * 0.5,
                "Awake at a quarter: " + c.getHealth() + " of " + c.getMaxHealth()));
    }

    /** An alpha gives one try a day. */
    @GameTest(template = "floor", batch = "stuns")
    public static void anAlphaGivesOneTryADay(GameTestHelper helper) {
        ServerPlayer p = player(helper);
        CreatureEntity c = wild(helper);
        helper.assertTrue(c.takeAlphaTry(p) && !c.takeAlphaTry(p), "One, and no more today");
        helper.succeed();
    }

    /** A giant is never knocked out and takes half; an animal reels at 1 health. */
    @GameTest(template = "floor", batch = "stuns")
    public static void giantsAndAnimalsAreNotKnockedOut(GameTestHelper helper) {
        ServerPlayer p = player(helper);
        CreatureEntity g = wild(helper);
        g.setRank(dev.primordia.core.progress.StageGoals.Rank.GIANT);
        for (int i = 0; i < 5; i++) hit(g, weapon(p, true), 5000);
        helper.assertTrue(g.isAlive() && !g.isKnockedOut() && g.getHealth() >= 1, "A giant keeps its feet: " + g.getHealth());
        var pig = helper.spawn(EntityType.PIG, new BlockPos(1, 1, 5));
        hit(pig, weapon(p, true), 500);
        helper.assertTrue(pig.isAlive() && pig.getHealth() == 1 && pig.hasEffect(MobEffects.MOVEMENT_SLOWDOWN), "A pig reels: " + pig.getHealth());
        helper.succeed();
    }

    /** One use does 6 to a player at most, all three sparks together, and a stun never kills them. */
    @GameTest(template = "floor", batch = "stuns", timeoutTicks = 120)
    public static void playersAreCappedAndNeverStunnedToDeath(GameTestHelper helper) {
        ServerPlayer p = player(helper), other = player(helper);
        helper.runAfterDelay(65, () -> { // nothing harms a player for 3 seconds after they join
            other.setHealth(other.getMaxHealth());
            float before = other.getHealth();
            p.server.setPvpAllowed(false);
            hit(other, weapon(p, true), 40);
            helper.assertTrue(other.getHealth() == before && !other.hasEffect(MobEffects.MOVEMENT_SLOWDOWN), "With fights between players off, nothing at all");
            p.server.setPvpAllowed(true);
            for (int i = 0; i < 3; i++) hit(other, weapon(p, false), 40);
            helper.assertTrue(before - other.getHealth() > 0 && before - other.getHealth() <= WeaponRules.PLAYER_CAP + 0.01f, "Took " + (before - other.getHealth()));
            float held = other.getHealth();
            hit(other, weapon(p, true), 40);
            helper.assertTrue(other.getHealth() == held, "Nor does a stun after it add more");
            Stuns.resetForTest(); // five seconds later
            other.setHealth(2);
            hit(other, weapon(p, true), 40);
            p.server.setPvpAllowed(false);
            helper.assertTrue(other.isAlive() && other.getHealth() == 1 && other.hasEffect(MobEffects.MOVEMENT_SLOWDOWN), "Left at 1 and slowed: " + other.getHealth());
            helper.succeed();
        });
    }

    /** With a stunning part and social stance, a bare blow is halved and can't kill; without the stance it can. */
    @GameTest(template = "floor", batch = "stuns")
    public static void holdingBackNeverKills(GameTestHelper helper) {
        ServerPlayer p = player(helper, "arm_shock");
        CreatureEntity c = wild(helper);
        Social.setStance(p, true);
        helper.assertTrue(Stuns.holdsBack(p), "Held back in stance");
        hit(c, p.damageSources().playerAttack(p), 500);
        helper.assertTrue(c.isKnockedOut(), "Out, not dead: " + c.getHealth());
        Social.setStance(p, false);
        helper.assertFalse(Stuns.holdsBack(p), "And not out of it");
        CreatureEntity d = wild(helper);
        hit(d, p.damageSources().playerAttack(p), 500);
        helper.assertFalse(d.isAlive(), "Which kills");
        helper.succeed();
    }

    /** Ships and hulks teach them all in turn, and then nothing. */
    @GameTest(template = "floor", batch = "stuns")
    public static void shipsTeachWeaponParts(GameTestHelper helper) {
        ServerPlayer p = player(helper);
        try {
            SpaceParts.forTestsChance = 0.0;
            helper.assertFalse(SpaceParts.fromShip(p), "Not every ship");
            SpaceParts.forTestsChance = 1.0;
            for (int i = 0; i < 8; i++) helper.assertTrue(SpaceParts.fromShip(p), "Part " + i);
            for (String id : new String[] {"beam_organ", "rail_spine", "stun_gland", "shock_fan", "arm_edge", "arm_breaker", "arm_shock", "shock_horn"})
                helper.assertTrue(Evolution.get(p).unlockedParts().contains("primordia:" + id), "All eight first, missing " + id);
            for (int i = 0; i < 16; i++) helper.assertTrue(SpaceParts.teach(p), "Then better ones, " + i);
            helper.assertFalse(SpaceParts.teach(p), "And then no more");
        } finally {
            SpaceParts.forTestsChance = null;
        }
        helper.succeed();
    }
}
