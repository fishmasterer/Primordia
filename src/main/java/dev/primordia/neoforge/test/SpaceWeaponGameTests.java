package dev.primordia.neoforge.test;

import dev.primordia.core.companion.FireRule;
import dev.primordia.core.companion.KnockoutRules;
import dev.primordia.core.companion.MoveRules.Kind;
import dev.primordia.core.companion.Shot;
import dev.primordia.core.companion.ShotFeel;
import dev.primordia.core.companion.WeaponRules;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.GenomeEdits;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.data.Evolution;
import dev.primordia.neoforge.data.PartDataLoader;
import dev.primordia.neoforge.entity.BattleBodies;
import dev.primordia.neoforge.entity.BattleFallEvent;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.entity.NestBlock;
import dev.primordia.neoforge.entity.Stuns;
import dev.primordia.neoforge.form.ActiveAbilities;
import dev.primordia.neoforge.form.Forms;
import dev.primordia.neoforge.form.PlayerShots;
import dev.primordia.neoforge.form.SpitGlob;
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
import java.util.Set;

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
        helper.assertTrue(ActiveAbilities.use(p, 3), "It fires at once");
        helper.succeedWhen(() -> {
            helper.assertTrue(c.isKnockedOut() && c.getHealth() == 1, "Not out yet: " + c.getHealth());
            helper.assertFalse(hit(c, p.damageSources().generic(), 5), "Nothing but a player harms it now");
            helper.assertFalse(hit(c, weapon(p, true), 5), "Nor another stun");
            helper.assertTrue(c.getTarget() == null && !dev.primordia.neoforge.voyage.Specimens.mayLift(p, null, c), "No beam lifts it");
            hit(c, weapon(p, false), 50);
            helper.assertFalse(c.isAlive(), "A blow meant to kill does");
        });
    }

    /** The rail spine, the one that winds up: held, it waits for you to let go; a hit loses it, and it never waits for ever. */
    @GameTest(template = "floor", batch = "stuns")
    public static void aHeldRailWaitsUntilYouLetGo(GameTestHelper helper) {
        ServerPlayer p = player(helper, "rail_spine");
        long now = helper.getLevel().getGameTime();
        int charge = FireRule.of(Shot.RAIL).charge();
        PlayerShots.trigger(p, true, true, false);
        helper.assertTrue(PlayerShots.charging(p) && !ActiveAbilities.use(p, 0), "It winds up, and nothing else meanwhile");
        PlayerShots.tick(p, now + charge + 20);
        helper.assertTrue(bolts(helper, p) == 0 && PlayerShots.busy(p), "Held, it waits");
        PlayerShots.trigger(p, false, false, false);
        PlayerShots.tick(p, now + charge + 21);
        helper.assertTrue(bolts(helper, p) == 1, "Let go, it leaves");
        ActiveAbilities.resetForTest(p);
        PlayerShots.trigger(p, true, true, false);
        PlayerShots.tick(p, now + charge + ShotFeel.HOLD_TICKS);
        helper.assertTrue(bolts(helper, p) == 2, "It goes by itself in the end");
        ActiveAbilities.resetForTest(p);
        PlayerShots.trigger(p, true, true, false);
        PlayerShots.hurtForTest(p, 1);
        PlayerShots.fireForTest(p);
        helper.assertTrue(bolts(helper, p) == 2 && !PlayerShots.charging(p) && PlayerShots.strain(p).heat() > 0, "A hit loses it, heat and all");
        helper.succeed();
    }

    /** Held down, the beam fires by itself until it is too hot, and again once it is cold; let go, it stops. */
    @GameTest(template = "floor", batch = "stuns", timeoutTicks = 400)
    public static void aHeldBeamFiresUntilItOverheats(GameTestHelper helper) {
        ServerPlayer p = player(helper, "beam_organ");
        p.lookAt(EntityAnchorArgument.Anchor.EYES, p.getEyePosition().add(0, 20, 1)); // at nothing
        FireRule beam = FireRule.of(Shot.BEAM);
        Set<java.util.UUID> seen = new java.util.HashSet<>();
        long from = helper.getLevel().getGameTime();
        long[] hotAt = {0};
        PlayerShots.trigger(p, true, true, false);
        helper.assertTrue(bolts(helper, p) == 1, "The first leaves at once");
        helper.onEachTick(() -> {
            long now = helper.getLevel().getGameTime();
            PlayerShots.tick(p, now);
            for (var g : helper.getLevel().getEntitiesOfClass(SpitGlob.class, p.getBoundingBox().inflate(12), g -> g.getOwner() == p)) seen.add(g.getUUID());
            if (hotAt[0] == 0 && PlayerShots.strain(p).overheated()) {
                hotAt[0] = now;
                helper.assertTrue(seen.size() == beam.shots(), "After " + seen.size() + " shots");
                helper.assertTrue(now - from >= (beam.shots() - 1) * beam.every(), "Too fast: " + (now - from));
            } else if (hotAt[0] > 0 && now - hotAt[0] == 60) helper.assertTrue(seen.size() == beam.shots() && !ActiveAbilities.use(p, 3), "Too hot to fire");
        });
        helper.succeedWhen(() -> helper.assertTrue(hotAt[0] > 0 && seen.size() > beam.shots() && helper.getLevel().getGameTime() - hotAt[0] >= beam.coolTicks(),
                "Cold, it goes on: " + seen.size()));
    }

    /** A click a shot, however long it is held; one a moment too soon still counts. Every shot of a burst hurts. */
    @GameTest(template = "floor", batch = "stuns", timeoutTicks = 100)
    public static void aStunGlandFiresOnceAClick(GameTestHelper helper) {
        ServerPlayer p = player(helper, "stun_gland");
        var golem = helper.spawn(EntityType.IRON_GOLEM, new BlockPos(3, 1, 5));
        golem.setNoAi(true);
        p.lookAt(EntityAnchorArgument.Anchor.EYES, golem.getBoundingBox().getCenter());
        long now = helper.getLevel().getGameTime();
        FireRule rule = FireRule.of(Shot.STUN);
        double each = (1 + dev.primordia.core.skill.SkillRules.PRACTISED) * rule.hit(Shot.STUN, p.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.ATTACK_DAMAGE));
        PlayerShots.trigger(p, true, true, true);
        PlayerShots.trigger(p, true, true, true); // too soon
        helper.onEachTick(() -> PlayerShots.tick(p, helper.getLevel().getGameTime()));
        helper.runAfterDelay(4, () -> PlayerShots.trigger(p, true, true, true));
        helper.runAfterDelay(50, () -> {
            helper.assertTrue(Math.abs(golem.getMaxHealth() - golem.getHealth() - 2 * each) < 0.05, "Two of " + each + " land inside one half second: " + (golem.getMaxHealth() - golem.getHealth()));
            helper.succeed();
        });
    }

    /** The beam reaches what is far beyond a creature's shot. */
    @GameTest(template = "floor", batch = "stuns")
    public static void aPlayersShotFliesFar(GameTestHelper helper) {
        ServerPlayer p = player(helper, "beam_organ");
        p.moveTo(p.position().add(0, 20, 0)); // clear of the arena's roof
        p.lookAt(EntityAnchorArgument.Anchor.EYES, p.getEyePosition().add(0, 60, 0.5)); // up, where nothing is
        PlayerShots.trigger(p, false, true, true);
        SpitGlob g = helper.getLevel().getEntitiesOfClass(SpitGlob.class, p.getBoundingBox().inflate(6), b -> b.getOwner() == p).get(0);
        double most = 0;
        for (int i = 0; i < 40 && !g.isRemoved(); i++) {
            g.tickCount++;
            g.tick();
            most = Math.max(most, g.flown());
        }
        helper.assertTrue(most > 55 && g.isRemoved(), "Flew " + most);
        helper.succeed();
    }

    private static int bolts(GameTestHelper helper, ServerPlayer p) {
        return helper.getLevel().getEntitiesOfClass(SpitGlob.class, p.getBoundingBox().inflate(12), g -> g.getOwner() == p).size();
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

    // ---- battles: a player's blunt parts knock out, other blows may kill (core.companion.KnockoutRules) --------------------------------

    private static final java.util.List<Kind> ASKED = java.util.List.of(Kind.SNAP, Kind.TAIL_SLAM, Kind.CHARGE, Kind.POUNCE, Kind.STOMP, Kind.HAMMER, Kind.LUNGE, Kind.CRUNCH);

    /** The real part files: which of a body's blows knock out. */
    @GameTest(template = "floor", batch = "stuns")
    public static void bluntPartsKnockOutWithTheirOwnMoves(GameTestHelper helper) {
        blunt(helper, "", "mouth_basic");
        blunt(helper, "SNAP", "mouth_basic", "head_dome");
        blunt(helper, "SNAP", "mouth_grazer", "arm_grasper");
        blunt(helper, "SNAP", "mouth_basic", "arm_tentacle", "tail_blade"); // the blade cuts only with its own slam
        blunt(helper, "SNAP TAIL_SLAM", "mouth_basic", "detail_tail_club");
        blunt(helper, "TAIL_SLAM", "mouth_fangs", "detail_tail_club");
        blunt(helper, "", "mouth_fangs", "tail_blade");
        blunt(helper, "SNAP", "mouth_basic", "detail_tail_club", "tail_blade");
        blunt(helper, "SNAP CHARGE", "mouth_basic", "horns_ram");
        blunt(helper, "", "mouth_basic", "detail_antlers");
        blunt(helper, "", "arm_pincer", "head_cowl");
        blunt(helper, "POUNCE", "mouth_basic", "leg_jumper");
        blunt(helper, "", "mouth_basic", "leg_talon");
        blunt(helper, "STOMP", "mouth_crusher", "leg_stout");
        blunt(helper, "SNAP HAMMER", "mouth_basic", "arm_breaker");
        for (var d : dev.primordia.core.part.PartTiers.expand(part("mouth_basic"), 4).values())
            helper.assertTrue(KnockoutRules.blunt(java.util.List.of(d, part("head_dome"))).contains(Kind.SNAP), d.id() + " is still a plain mouth");
        helper.succeed();
    }

    private static dev.primordia.core.part.PartDefinition part(String id) { return PartDataLoader.INSTANCE.get("primordia:" + id).orElseThrow(); }

    private static void blunt(GameTestHelper helper, String expected, String... parts) {
        var blunt = KnockoutRules.blunt(java.util.Arrays.stream(parts).map(SpaceWeaponGameTests::part).toList());
        String found = ASKED.stream().filter(blunt::contains).map(Kind::name).collect(java.util.stream.Collectors.joining(" "));
        helper.assertTrue(found.equals(expected), String.join(", ", parts) + " knock out with [" + found + "], not [" + expected + "]");
    }

    /** A clubbed, fanged player: the club knocks a troop out and the bite is meant to kill, but only in a battle. */
    @GameTest(template = "floor", batch = "stuns", timeoutTicks = 80)
    public static void inABattleAPlayersBluntBlowKnocksOut(GameTestHelper helper) {
        ServerPlayer p = player(helper, "mouth_fangs", "detail_tail_club");
        var blunt = Forms.fight(p).blunt();
        helper.assertTrue(blunt.contains(Kind.TAIL_SLAM) && !blunt.contains(Kind.SNAP), "Setup: club and fangs, not " + blunt);
        CreatureEntity clubbed = null;
        for (int i = 0; i < 30; i++) { // a Levy with no healer dies nine times in ten, so chance alone can't pass this
            CreatureEntity c = wild(helper);
            c.enterBattle(1, false, false);
            hit(c, Stuns.playerBlow(p, Kind.TAIL_SLAM), 500);
            helper.assertTrue(c.isKnockedOut() && c.isAlive() && c.getHealth() == 1, "The club always knocks out: " + c.getHealth());
            if (clubbed != null) c.discard();
            else clubbed = c;
        }
        CreatureEntity hunted = wild(helper);
        hit(hunted, Stuns.playerBlow(p, Kind.TAIL_SLAM), 500);
        helper.assertFalse(hunted.isAlive(), "Outside a battle it kills");

        CreatureEntity out = clubbed, by = wild(helper);
        out.setOutTicksForTest(1);
        out.heal(5);
        helper.assertFalse(hit(out, weapon(p, false), 50), "Nobody finishes it off");
        helper.assertFalse(by.canAttack(out), "Nor goes for it");
        helper.assertFalse(Social.greet(p, out), "Nor befriends it");
        helper.runAfterDelay(30, () -> {
            helper.assertTrue(out.isKnockedOut() && out.getHealth() == 1, "It lies there until the battle is over");
            out.leaveBattle();
        });
        helper.runAfterDelay(50, () -> {
            helper.assertFalse(out.isKnockedOut(), "Then it comes round");
            helper.succeed();
        });
    }

    /** One made for the battle, knocked out: no creature is left, only a body for clients to draw, until the battle clears its ground. */
    @GameTest(template = "floor", batch = "stuns", timeoutTicks = 100)
    public static void aTroopKnockedOutLiesThereAsABodyOnly(GameTestHelper helper) {
        ServerPlayer p = player(helper, "mouth_fangs", "detail_tail_club");
        CreatureEntity out = wild(helper), dies = wild(helper);
        out.setItemSlot(net.minecraft.world.entity.EquipmentSlot.HEAD, new ItemStack(net.minecraft.world.item.Items.IRON_HELMET));
        for (CreatureEntity c : java.util.List.of(out, dies)) {
            c.setNoAi(false);
            c.enterBattle(1, false, true);
            c.setDropChance(net.minecraft.world.entity.EquipmentSlot.HEAD, 1);
        }
        java.util.List<BattleFallEvent> falls = new java.util.ArrayList<>();
        java.util.function.Consumer<BattleFallEvent> listen = falls::add;
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(BattleFallEvent.class, listen);
        dies.setItemSlot(net.minecraft.world.entity.EquipmentSlot.HEAD, new ItemStack(net.minecraft.world.item.Items.IRON_HELMET));
        dies.hurt(helper.getLevel().damageSources().genericKill(), Float.MAX_VALUE);
        hit(out, Stuns.playerBlow(p, Kind.TAIL_SLAM), 500);
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.unregister(listen);
        helper.assertTrue(falls.size() == 2 && falls.get(0).troop() == dies && falls.get(0).killed() && falls.get(0).by() == BattleFallEvent.By.OTHER
                && falls.get(1).troop() == out && !falls.get(1).killed() && falls.get(1).by() == BattleFallEvent.By.PLAYER, "One fall each, one of them dead: " + falls.size());
        var level = helper.getLevel();
        var area = helper.getBounds().inflate(4);
        helper.runAfterDelay(50, () -> {
            helper.assertTrue(out.isRemoved() && BattleBodies.count(level, area) == 2, "Two bodies, no creature: " + BattleBodies.count(level, area));
            var body = BattleBodies.forTests(level, out.getId()).orElseThrow();
            helper.assertTrue(body.id() == out.getId() && body.worn().stream().anyMatch(s -> s.is(net.minecraft.world.item.Items.IRON_HELMET)), "It is that one, helmet and all");
            var buf = new net.minecraft.network.RegistryFriendlyByteBuf(io.netty.buffer.Unpooled.buffer(), level.registryAccess());
            var codec = dev.primordia.neoforge.network.BattleBodiesPayload.STREAM_CODEC;
            codec.encode(buf, new dev.primordia.neoforge.network.BattleBodiesPayload(java.util.List.of(body), java.util.List.of(7)));
            int size = buf.readableBytes();
            var read = codec.decode(buf);
            CreatureEntity drawn = Primordia.CREATURE.get().create(level);
            drawn.getEntityData().assignValues(read.lie().getFirst().looks().packedItems());
            helper.assertTrue(drawn.isKnockedOut() && drawn.genomeKey() == out.genomeKey() && read.gone().equals(java.util.List.of(7)), "Clients draw the same creature, lying down");
            CreatureEntity dead = Primordia.CREATURE.get().create(level);
            dead.getEntityData().assignValues(BattleBodies.forTests(level, dies.getId()).orElseThrow().looks().packedItems());
            helper.assertTrue(dead.isDeadOrDying() && !drawn.isDeadOrDying(), "and can tell the dead from the knocked out");
            helper.assertTrue(size < 1000, "A body is small to send: " + size + " bytes");
            helper.assertTrue(dies.isRemoved() && level.getEntities((net.minecraft.world.entity.Entity) null, area,
                    e -> e instanceof net.minecraft.world.entity.item.ItemEntity || e instanceof net.minecraft.world.entity.ExperienceOrb
                            || e instanceof dev.primordia.neoforge.remains.RemainsEntity).isEmpty(), "And the dead leave nothing");
            BattleBodies.clear(level, area);
            helper.assertTrue(BattleBodies.count(level, area) == 0, "Gone with the battle");
            helper.succeed();
        });
    }

    /** Whatever else fells a troop, it dies or lives by its rank and its party's healer; a club on a creature changes nothing. */
    @GameTest(template = "floor", batch = "stuns", timeoutTicks = 60)
    public static void aFelledTroopLivesByChance(GameTestHelper helper) {
        ServerPlayer p = player(helper, "mouth_fangs");
        CreatureEntity by = wild(helper);
        by.setGenome(GenomeEdits.addPart(by.genome().orElseThrow(), part("detail_tail_club")));
        by.strikeForTest(Kind.TAIL_SLAM);
        int recruits = lives(helper, by.damageSources().mobAttack(by), 1, false), bitten = lives(helper, Stuns.playerBlow(p, Kind.LUNGE), 1, false),
                best = lives(helper, by.damageSources().mobAttack(by), 5, true);
        // Of 200: about 21 live with no healer at the lowest rank, about 121 at the fifth with one. Five deviations either way.
        helper.assertTrue(recruits > 0 && recruits < 44 && bitten > 0 && bitten < 44, "Few recruits live: " + recruits + " and " + bitten + " of 200");
        helper.assertTrue(best > 86 && best < 156, "Most of the best live, with a healer: " + best + " of 200");
        helper.succeed();
    }

    private static int lives(GameTestHelper helper, DamageSource blow, int rank, boolean healer) {
        int out = 0;
        for (int i = 0; i < 200; i++) {
            CreatureEntity c = wild(helper);
            c.enterBattle(rank, healer, false);
            hit(c, blow, 500);
            helper.assertTrue(c.isKnockedOut() ? c.getHealth() == 1 : !c.isAlive(), "Either out or dead: " + c.getHealth());
            if (c.isKnockedOut()) out++;
            c.discard();
        }
        return out;
    }
}
