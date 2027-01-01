package dev.primordia.neoforge.test;

import dev.primordia.core.arena.Gathering;
import dev.primordia.core.arena.Gathering.Act;
import dev.primordia.core.companion.Order;
import dev.primordia.core.crown.ArenaRules;
import dev.primordia.core.crown.Crown;
import dev.primordia.core.progress.StageGoals;
import dev.primordia.core.social.Display;
import dev.primordia.core.stage.Stage;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.arena.Arena;
import dev.primordia.neoforge.arena.ArenaLevel;
import dev.primordia.neoforge.arena.Arenas;
import dev.primordia.neoforge.arena.Gates;
import dev.primordia.neoforge.arena.Trial;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.entity.Presets;
import dev.primordia.neoforge.faction.Relations;
import dev.primordia.neoforge.form.Forms;
import dev.primordia.neoforge.network.GatheringPayload;
import dev.primordia.neoforge.progress.ApexDesigns;
import dev.primordia.neoforge.progress.Crowns;
import dev.primordia.neoforge.progress.Goals;
import dev.primordia.neoforge.team.Teams;
import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.neoforged.neoforge.common.CommonHooks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.Optional;
import java.util.UUID;

/** The apex at its lair, those who gather there, and who has dealt with it when the challenge is over (docs/crowns.md). */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class ApexGateGameTests {
    private ApexGateGameTests() {}

    /** The ground is made on other threads while test ticks race on. No test waits it out unless it fails. */
    private static final int PATIENCE = 60000;
    private static final String JUNGLE = "JUNGLE";

    private static ServerPlayer player(GameTestHelper helper, int x) { return player(helper, x, TestPlayers.mock(helper)); }

    private static ServerPlayer player(GameTestHelper helper, int x, ServerPlayer p) {
        p.setGameMode(GameType.SURVIVAL);
        BlockPos b = helper.absolutePos(new BlockPos(x, 2, 1));
        p.moveTo(b.getX() + 0.5, b.getY(), b.getZ() + 0.5, 30, 0);
        p.setOnGround(true);
        Forms.set(p, Optional.of(Presets.ALL.get("starter").apply(p.getUUID())));
        return p;
    }

    private static CreatureEntity companion(GameTestHelper helper, ServerPlayer p) {
        CreatureEntity c = Primordia.CREATURE.get().create(helper.getLevel());
        c.setGenome(Presets.ALL.get("starter").apply(p.getUUID()));
        c.moveTo(p.getX(), p.getY(), p.getZ());
        c.tame(p);
        c.setOrder(Order.FOLLOW);
        helper.getLevel().addFreshEntity(c);
        return c;
    }

    /** The jungle's apex, at home here. */
    private static CreatureEntity apex(GameTestHelper helper) {
        CreatureEntity c = helper.spawn(Primordia.CREATURE.get(), new BlockPos(3, 2, 5));
        c.setGenome(ApexDesigns.load(helper.getLevel(), ApexDesigns.JUNGLE));
        c.setRank(StageGoals.Rank.APEX);
        c.bossUnstick().setLair(helper.absolutePos(new BlockPos(3, 2, 5)));
        return c;
    }

    private static void ask(ServerPlayer p, Act act, UUID who) { Gates.answer(p, new Gathering.Answer(act, who)); }

    /** Allied with every species of its land, as the jungle asks. */
    private static void ally(GameTestHelper helper, ServerPlayer p, CreatureEntity apex) {
        for (var kin : Goals.kin(helper.getLevel(), apex)) Relations.changeStanding(p, kin.id().toString(), 1000);
    }

    /** Nothing in the world can touch the apex at a lair, and it touches nobody. */
    @GameTest(template = "floor", batch = "apexPresence", timeoutTicks = 200)
    public static void theApexAtItsLairIsAPresence(GameTestHelper helper) {
        ServerPlayer p = player(helper, 1);
        CreatureEntity apex = apex(helper), pet = companion(helper, p);
        helper.assertTrue(apex.presence() && apex.land() == ApexDesigns.Lair.JUNGLE, "It is at home");
        apex.hurt(apex.damageSources().playerAttack(p), 500);
        apex.hurt(apex.damageSources().mobAttack(pet), 500);
        apex.hurt(apex.damageSources().lava(), 500);
        helper.assertTrue(apex.getHealth() == apex.getMaxHealth(), "Nothing harms it");
        helper.assertTrue(!apex.attacksOnSight(p) && !apex.canAttack(p) && !pet.canAttack(apex) && !apex.canBeLeashed() && !apex.isPushable(), "nor does it harm anyone, or is moved");
        ally(helper, p, apex);
        helper.assertTrue(apex.impress().greet(apex, p) != dev.primordia.neoforge.social.ImpressEncounter.Opening.JOINED && !apex.guards(p), "A song doesn't win it here");
        apex.impress().end(apex);
        helper.runAfterDelay(60, () -> {
            helper.assertTrue(apex.getTarget() == null && p.getHealth() == p.getMaxHealth(), "It leaves them be");
            pet.discard();
            apex.discard();
            helper.succeed();
        });
    }

    /** Nobody builds in the ring of a lair or takes it apart, unless they are shut in under its floor. */
    @GameTest(template = "floor", batch = "apexGround", timeoutTicks = 200)
    public static void aLairIsNeitherBuiltOnNorBroken(GameTestHelper helper) {
        ServerPlayer p = player(helper, 1, TestPlayers.survival(helper));
        BlockPos stone = helper.absolutePos(new BlockPos(2, 2, 1));
        var level = helper.getLevel();
        var block = net.minecraft.world.level.block.Blocks.STONE.defaultBlockState();
        level.setBlockAndUpdate(stone, block);
        CreatureEntity apex = apex(helper);
        BlockPos lair = apex.bossUnstick().lair();
        helper.assertTrue(!p.gameMode.destroyBlock(stone) && level.getBlockState(stone).is(block.getBlock()), "Nothing is broken there");
        var place = new net.neoforged.neoforge.event.level.BlockEvent.EntityPlaceEvent(
                net.neoforged.neoforge.common.util.BlockSnapshot.create(level.dimension(), level, stone), block, p);
        helper.assertTrue(net.neoforged.neoforge.common.NeoForge.EVENT_BUS.post(place).isCanceled(), "nor built");
        apex.bossUnstick().setLair(lair.above(3));
        helper.assertTrue(p.gameMode.destroyBlock(stone), "Whoever is under its floor digs their way out");
        level.setBlockAndUpdate(stone, block);
        apex.bossUnstick().setLair(lair.offset(40, 0, 0));
        helper.assertTrue(p.gameMode.destroyBlock(stone), "Outside the ring anyone digs");
        apex.discard();
        helper.succeed();
    }

    /** The screen at the gate: who may choose, who may come, and what they are told. */
    @GameTest(template = "floor", batch = "apexGate", timeoutTicks = 200)
    public static void whoGathersAtAnApexGate(GameTestHelper helper) {
        ServerPlayer a = player(helper, 1), b = player(helper, 4), chief = player(helper, 5);
        chief.setData(Primordia.FORM, Forms.get(chief).withStage(Stage.TRIBE));
        for (ServerPlayer o : java.util.List.of(b, chief)) {
            Teams.offer(a, o);
            Teams.offer(o, a);
        }
        CreatureEntity apex = apex(helper);
        CreatureEntity[] pets = {companion(helper, a), companion(helper, a), companion(helper, a), companion(helper, a)};
        a.interactOn(apex, InteractionHand.MAIN_HAND);
        Gathering g = Gates.forTests(a);
        helper.assertTrue(g != null && g.strength().each() == 3 && g.coming() == 3 && g.yours().size() == 4 && g.strength().step() == 3 && g.strength().health() == 100, "Alone with three of four: " + g);
        var buf = Unpooled.buffer();
        var sent = new GatheringPayload(Optional.of(g), true, a.blockPosition(), 0, 1);
        GatheringPayload.STREAM_CODEC.encode(buf, sent);
        helper.assertTrue(GatheringPayload.STREAM_CODEC.decode(buf).equals(sent), "It survives the wire");
        helper.assertTrue(g.stops().befriend().equals("stranger") && g.stops().fight().isEmpty() && g.stops().ready().isEmpty(), "A stranger may only fight: " + g.stops());
        ask(a, Act.BEFRIEND, null);
        helper.assertTrue(!Gates.forTests(a).befriend(), "even if they ask");
        helper.assertTrue(g.needs() == g.kin().size() && g.kin().stream().noneMatch(Gathering.Kin::allied), "It takes them all: " + g.kin());
        Relations.changeStanding(a, Goals.kin(helper.getLevel(), apex).getFirst().id().toString(), 1000);
        helper.assertTrue(g.needs() < 2 || Gates.forTests(a).stops().befriend().equals("stranger"), "One friend is not enough here");
        ally(helper, a, apex);
        ask(a, Act.BEFRIEND, null);
        helper.assertTrue(Gates.forTests(a).befriend(), "An ally may befriend it");
        var pals = g.friends();
        helper.assertTrue(pals.size() == 2 && pals.stream().allMatch(f -> f.stop().equals(f.id().equals(chief.getUUID()) ? "moved_on" : "")), "Only creatures come along: " + pals);
        ask(a, Act.ASK, chief.getUUID());
        ask(a, Act.ASK, b.getUUID());
        b.interactOn(apex, InteractionHand.MAIN_HAND);
        Gathering his = Gates.forTests(b), hers = Gates.forTests(a);
        helper.assertTrue(his.guests().size() == 2 && his.stops().fight().equals("host") && hers.strength().health() == 155 && hers.coming() == 2, "Two of them, with two each: " + hers);
        ask(b, Act.FIGHT, null);
        helper.assertTrue(Gates.forTests(a).befriend(), "The first of them chooses");
        ask(a, Act.READY, null);
        helper.assertTrue(Gates.forTests(a).ready() && Arenas.phase(a).isEmpty(), "One ready is not enough");
        ask(a, Act.FIGHT, null);
        helper.assertTrue(!Gates.forTests(a).ready(), "A new choice asks everyone again");
        ask(a, Act.LEAVE, null);
        helper.assertTrue(Gates.forTests(a) == null && Gates.forTests(b).stops().fight().isEmpty() && Gates.forTests(b).guests().size() == 1, "The next one chooses when the first leaves");
        chief.interactOn(apex, InteractionHand.MAIN_HAND);
        helper.assertTrue(Gates.forTests(chief).guests().size() == 1 && Gates.forTests(chief).friends().stream().allMatch(f -> f.stop().equals("alone")) && Gates.forTests(chief).stops().ready().isEmpty(),
                "A chief goes alone");
        b.moveTo(b.getX() + 100, b.getY(), b.getZ());
        helper.runAfterDelay(25, () -> {
            helper.assertTrue(Gates.forTests(b) == null, "Whoever walks off has left");
            ask(chief, Act.LEAVE, null);
            for (CreatureEntity c : pets) c.discard();
            apex.discard();
            Teams.leave(b);
            Teams.leave(chief);
            helper.succeed();
        });
    }

    /** Two fight the apex and one of them does nothing: only the other has beaten it. */
    @GameTest(template = "floor", batch = "apexFight", timeoutTicks = PATIENCE)
    public static void onlyThoseWithAPartBeatAnApex(GameTestHelper helper) {
        ServerPlayer a = player(helper, 1), b = player(helper, 4);
        Teams.offer(a, b);
        Teams.offer(b, a);
        CreatureEntity apex = apex(helper);
        a.interactOn(apex, InteractionHand.MAIN_HAND);
        ask(a, Act.ASK, b.getUUID());
        b.interactOn(apex, InteractionHand.MAIN_HAND);
        a.addEffect(new MobEffectInstance(MobEffects.DAMAGE_BOOST, 6000));
        ask(a, Act.READY, null);
        ask(b, Act.READY, null);
        helper.assertTrue(Arenas.phase(a).isPresent() && Gates.forTests(a) == null, "All ready, so in they go");
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(ArenaLevel.is(a.level()) && ArenaLevel.is(b.level()) && Arenas.phase(a).orElse(null) == Arena.Phase.FIGHT, "The fight is on")).thenExecute(() -> {
            Arena arena = Arenas.forTestsArena(a);
            CreatureEntity it = arena.apex();
            helper.assertTrue(it != null && it != apex && it.isApex() && !it.presence() && it.getHealth() == it.getMaxHealth(), "Another like it waits there, whole");
            helper.assertTrue(Math.abs(it.getMaxHealth() / apex.getMaxHealth() - 1.55 * Crown.Step.FAR.health) < 0.02 && it.getAttributeValue(Attributes.ATTACK_DAMAGE) == Crown.Step.FAR.attack, "with more health for two and a jungle's strength: " + it.getMaxHealth() + " of " + apex.getMaxHealth());
            a.hasChangedDimension();
            b.hasChangedDimension();
            it.hurt(it.damageSources().playerAttack(a), 30);
            helper.assertTrue(it.getHealth() < it.getMaxHealth() && apex.getHealth() == apex.getMaxHealth(), "It can be hurt, and the one outside doesn't feel it");
            helper.assertTrue(!a.hasEffect(MobEffects.DAMAGE_BOOST), "Potions stay at the door");
            a.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.GOLDEN_APPLE));
            helper.assertTrue(CommonHooks.onItemRightClick(a, InteractionHand.MAIN_HAND) != null, "nor does a golden apple work");
            a.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.COOKED_BEEF));
            helper.assertTrue(CommonHooks.onItemRightClick(a, InteractionHand.MAIN_HAND) == null, "but food does");
            b.moveTo(a.getX() + 1, a.getY(), a.getZ());
            b.setHealth(b.getMaxHealth());
            b.hurt(b.damageSources().mobAttack(it), 10000);
            helper.assertTrue(!Forms.isDowned(b) && Math.abs(b.getHealth() / b.getMaxHealth() - (1 - ArenaRules.ONE_BLOW)) < 0.01, "No one blow fells the unhurt: " + b.getHealth());
            double[] took = new double[3];
            for (int i = 0; i < 3; i++) {
                ItemStack suit = i == 0 ? ItemStack.EMPTY : new ItemStack(i == 1 ? Items.IRON_CHESTPLATE : Items.NETHERITE_CHESTPLATE);
                if (i == 2) suit.enchant(helper.getLevel().registryAccess().holderOrThrow(Enchantments.PROTECTION), 4);
                b.setItemSlot(EquipmentSlot.CHEST, suit);
                b.getAttribute(Attributes.ARMOR).addOrUpdateTransientModifier(new AttributeModifier(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "test"), i == 0 ? 0 : i == 1 ? 15 : 40, AttributeModifier.Operation.ADD_VALUE));
                b.setHealth(b.getMaxHealth());
                b.invulnerableTime = 0;
                b.hurt(b.damageSources().mobAttack(it), 10);
                took[i] = b.getMaxHealth() - b.getHealth();
            }
            helper.assertTrue(took[1] < took[0] && Math.abs(took[2] - took[1]) < 0.3, "Iron helps, and nothing better does: " + java.util.Arrays.toString(took));
            b.setHealth(1);
            b.invulnerableTime = 0;
            b.hurt(b.damageSources().mobAttack(it), 10000);
            helper.assertTrue(Forms.isDowned(b), "Downed, with a friend near");
            Forms.revive(b, a);
            b.setHealth(1);
            b.invulnerableTime = 0;
            b.hurt(b.damageSources().mobAttack(it), 10000);
            helper.assertTrue(!Forms.isDowned(b), "Nobody is got up twice");
            it.invulnerableTime = 0;
            it.setHealth(1);
            it.hurt(it.damageSources().playerAttack(a), 1000);
            helper.assertTrue(Crowns.hunts(a).defeated().contains(JUNGLE), "It is beaten: " + Crowns.hunts(a));
            helper.assertTrue(Crowns.hunts(a).clawed().contains(JUNGLE), "by tooth and claw");
            helper.assertTrue(Crowns.hunts(b).dealt().isEmpty(), "but not by the one who only watched");
            helper.assertTrue(Arenas.phase(a).orElse(null) == Arena.Phase.OVER && ArenaLevel.is(a.level()), "They may look round for a while");
            Arenas.leaves(a);
            Arenas.leaves(b);
            helper.assertTrue(a.hasEffect(MobEffects.DAMAGE_BOOST), "The potion waited for them");
            helper.assertTrue(a.level() == helper.getLevel() && Arenas.rest(a) == 0 && apex.isAlive() && apex.presence(), "or go home, where the apex still stands");
            a.interactOn(apex, InteractionHand.MAIN_HAND);
            ally(helper, a, apex);
            helper.assertTrue(Gates.forTests(a).stops().befriend().equals("beaten"), "One that is beaten is never befriended");
            ask(a, Act.LEAVE, null);
            apex.discard();
            Teams.leave(a);
        }).thenSucceed();
    }

    /** One befriends the apex: it is a friend at its lair from then on. A blow would have made it a fight. */
    @GameTest(template = "floor", batch = "apexFriend", timeoutTicks = PATIENCE)
    public static void anApexIsBefriendedInItsArena(GameTestHelper helper) {
        ServerPlayer a = player(helper, 1), b = player(helper, 4);
        CreatureEntity apex = apex(helper);
        for (ServerPlayer p : java.util.List.of(a, b)) {
            ally(helper, p, apex);
            p.interactOn(apex, InteractionHand.MAIN_HAND);
            ask(p, Act.BEFRIEND, null);
            ask(p, Act.READY, null);
        }
        helper.startSequence().thenWaitUntil(() -> {
            for (ServerPlayer p : java.util.List.of(a, b)) helper.assertTrue(Arenas.phase(p).orElse(null) == Arena.Phase.FIGHT, "Each has an arena of their own");
        }).thenExecute(() -> {
            Arena mine = Arenas.forTestsArena(a), other = Arenas.forTestsArena(b);
            helper.assertTrue(mine != other && mine.befriending() && !mine.apex().attacksOnSight(a), "It watches them, and does nothing");
            CreatureEntity it = mine.apex(), foe = other.apex();
            foe.hurt(foe.damageSources().playerAttack(b), 30);
            helper.assertTrue(!other.befriending() && foe.attacksOnSight(b), "Struck, it fights");
            Arenas.leaves(b);
            helper.assertTrue(Crowns.hunts(b).dealt().isEmpty() && Arenas.rest(b) > 0, "Leaving it is losing it");
            beside(a, it, 4);
            it.setNoAi(true);
            Trial trial = mine.trial();
            helper.assertTrue(trial != null && other.trial() == null && Trial.of(a) == trial, "One is on trial, the other fights");
            helper.assertTrue(dev.primordia.neoforge.social.Social.inStance(a) && !dev.primordia.neoforge.social.Social.greet(a, it), "They can answer at once, and a greeting starts nothing else");
        }).thenWaitUntil(() -> {
            Arena mine = Arenas.forTestsArena(a);
            helper.assertTrue(mine.trial().tests(a), "It has chosen whom to test");
        }).thenExecute(() -> {
            Arena mine = Arenas.forTestsArena(a);
            CreatureEntity it = mine.apex();
            Trial trial = mine.trial();
            trial.forTestsBout(5000);
            helper.assertTrue(trial.fights() && trial.asks() == null, "With no attack made yet it doesn't come to the moods, however long somebody hides");
            // Trust rises by rows, falls by blows, and never below nothing.
            for (int i = 0; i < 3; i++) row(helper, trial, a);
            double won = trial.trust();
            helper.assertTrue(won > 0 && trial.fights(), "Three clean rows win some of it: " + won);
            TestPlayers.ready(a);
            a.hurt(it.damageSources().mobAttack(it), 1);
            double hurt = trial.trust();
            helper.assertTrue(hurt < won, "A blow that lands costs trust: " + won + ", then " + hurt);
            trial.forTestsAsk();
            trial.answer(a, other(trial.asks()), 3);
            helper.assertTrue(trial.trust() < hurt && trial.misses() == 0, "So does a wrong answer, and here the first failed row is forgiven");
            it.hurt(a.damageSources().thorns(a), 1);
            helper.assertTrue(mine.befriending(), "Spikes it ran into are no blow of theirs");
            for (int i = 0; i < 30 && mine.trial() != null && Trial.of(a) != null; i++) row(helper, trial, a);
            helper.assertTrue(Crowns.hunts(a).befriended().contains(JUNGLE), "It trusts them: " + Crowns.hunts(a) + ", trust " + trial.trust());
            Arenas.leaves(a);
            a.interactOn(apex, InteractionHand.MAIN_HAND);
            helper.assertTrue(Gates.forTests(a) == null && a.level() == helper.getLevel(), "At its lair it greets its friend, and there is nothing to fight about");
            apex.discard();
        }).thenSucceed();
    }

    /** Puts a player so far east of an apex, on top of the ground there: it may be a step higher, and nothing sees a player who is in the ground. */
    private static void beside(ServerPlayer p, CreatureEntity it, double east) {
        p.moveTo(it.getX() + east, it.getY(), it.getZ());
        for (int up = 0; up < 8 && !p.level().noCollision(p); up++) p.moveTo(p.getX(), Math.floor(p.getY()) + 1, p.getZ());
    }

    private static Display other(Display d) { return d == Display.CALL ? Display.DANCE : Display.CALL; }

    /** Every mood of one row, answered as it wishes. */
    private static void row(GameTestHelper helper, Trial trial, ServerPlayer p) {
        trial.forTestsAsk();
        int moods = Crown.Land.valueOf(JUNGLE).step.trial.moods();
        for (int i = 0; i < moods; i++) {
            helper.assertTrue(trial.asks() != null, "It shows mood " + (i + 1));
            trial.answer(p, trial.asks(), 3);
            if (i < moods - 1) trial.forTestsNext();
        }
    }

    /** Left to itself it attacks whoever it tests, then waits for an answer, and loses interest when none comes. The pack keeps out of it. */
    @GameTest(template = "floor", batch = "apexTrial", timeoutTicks = PATIENCE + 2400)
    public static void anApexTestsWhoWouldBefriendIt(GameTestHelper helper) {
        ServerPlayer p = player(helper, 1, TestPlayers.survival(helper));
        CreatureEntity apex = apex(helper);
        ally(helper, p, apex);
        p.interactOn(apex, InteractionHand.MAIN_HAND);
        ask(p, Act.BEFRIEND, null);
        ask(p, Act.READY, null);
        int[] seen = new int[2], idle = new int[2];
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(Arenas.phase(p).orElse(null) == Arena.Phase.FIGHT, "In the arena")).thenExecute(() -> {
            CreatureEntity it = Arenas.forTestsArena(p).apex();
            p.getAttribute(Attributes.MAX_HEALTH).setBaseValue(1000);
            p.setHealth(1000);
            TestPlayers.ready(p);
            beside(p, it, 5);
        }).thenWaitUntil(() -> {
            Arena mine = Arenas.forTestsArena(p);
            helper.assertTrue(mine != null, "Still there");
            Trial t = mine.trial();
            if (t != null && t.fights()) seen[0] = Math.max(seen[0], mine.apex().brain().made());
            // Nothing pulls a stand-in for a player down: one whom a blow threw up hung over the apex, out of its reach, until time was up.
            if (p.level().noCollision(p, p.getBoundingBox().move(0, -0.25, 0))) p.moveTo(p.getX(), p.getY() - 0.25, p.getZ());
            // A leap can come down on somebody who stands still, and leave them in a hollow under it, out of its sight. A player steps out of there.
            if (t != null && t.fights() && !mine.apex().midMove() && !mine.apex().getSensing().hasLineOfSight(p))
                beside(p, mine.apex(), 5);
            // It may see them and have no way to them, and then it waits until time is up. They are told to come out, and a player does: now on one side, now on the other.
            boolean waits = t != null && t.fights() && !mine.apex().midMove() && mine.apex().brain().made() == idle[1];
            idle[0] = waits ? idle[0] + 1 : 0;
            if (t != null) idle[1] = mine.apex().brain().made();
            if (waits && idle[0] % 400 == 0) beside(p, mine.apex(), idle[0] % 800 == 0 ? 5 : -5);
            if (t != null && t.asks() != null) {
                seen[1]++;
                helper.assertTrue(mine.apex().getTarget() == null && !mine.apex().canAttack(p), "It holds still for an answer");
            }
            helper.assertTrue(Arenas.phase(p).orElse(null) == Arena.Phase.OVER, "It loses interest in the end: moves " + seen[0] + ", ticks of moods " + seen[1]);
        }).thenExecute(() -> {
            int most = Crown.Land.valueOf(JUNGLE).step.trial.patience();
            helper.assertTrue(seen[0] >= most && seen[1] > 100, "It attacked before each row: moves " + seen[0] + ", ticks of moods " + seen[1]);
            helper.assertTrue(p.getHealth() < p.getMaxHealth(), "Its blows are real");
            helper.assertTrue(Crowns.hunts(p).befriended().isEmpty(), "Nothing is won by waiting");
            Arenas.leaves(p);
            apex.discard();
        }).thenSucceed();
    }
}
