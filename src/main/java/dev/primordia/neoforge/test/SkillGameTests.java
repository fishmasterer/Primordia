package dev.primordia.neoforge.test;

import dev.primordia.core.companion.HeavyMoves;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.GenomeEdits;
import dev.primordia.core.skill.Growth;
import dev.primordia.core.skill.Sheet;
import dev.primordia.core.skill.Skill;
import dev.primordia.core.skill.SkillRules;
import dev.primordia.core.skill.Talent;
import dev.primordia.core.stage.Stage;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.hero.HeroDesk;
import dev.primordia.neoforge.data.PartDataLoader;
import dev.primordia.neoforge.entity.Presets;
import dev.primordia.neoforge.form.Evade;
import dev.primordia.neoforge.form.Forms;
import dev.primordia.neoforge.form.PlayerHeavy;
import dev.primordia.neoforge.network.HeroActionPayload;
import dev.primordia.neoforge.skill.BodySkills;
import dev.primordia.neoforge.skill.Learning;
import dev.primordia.neoforge.skill.Past;
import dev.primordia.neoforge.skill.Skills;
import dev.primordia.neoforge.skill.SkillsData;
import dev.primordia.neoforge.skill.Talents;
import dev.primordia.neoforge.skill.Tracks;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.Optional;

/** What players learn by doing, and what it gives them ({@link Learning}, {@link BodySkills}). */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class SkillGameTests {
    private SkillGameTests() {}

    /** A creature of the Creature stage who can bite, and has these parts besides. */
    private static ServerPlayer somebody(GameTestHelper helper, String... parts) {
        ServerPlayer p = TestPlayers.mock(helper);
        Genome g = Presets.ALL.get("starter").apply(p.getUUID());
        for (String part : parts) g = GenomeEdits.addPart(g, PartDataLoader.INSTANCE.get("primordia:" + part).orElseThrow());
        Forms.set(p, Optional.of(g));
        TestPlayers.ready(p);
        var at = helper.absoluteVec(new net.minecraft.world.phys.Vec3(4, 1, 5));
        p.moveTo(at.x, at.y, at.z, 0, 0);
        return p;
    }

    private static <T extends Mob> T foe(GameTestHelper helper, EntityType<T> type, double z) {
        T e = helper.spawnWithNoFreeWill(type, new BlockPos(0, 1, 0));
        e.getAttribute(Attributes.MAX_HEALTH).setBaseValue(100);
        e.setHealth(100);
        var at = helper.absoluteVec(new net.minecraft.world.phys.Vec3(4, 1, z));
        e.moveTo(at.x, at.y, at.z, 0, 0);
        return e;
    }

    private static double bitten(ServerPlayer p, LivingEntity e) {
        e.setHealth(100);
        e.invulnerableTime = 0;
        e.hurt(p.damageSources().playerAttack(p), 10);
        return 100 - e.getHealth();
    }

    private static double value(ServerPlayer p, Skill s) {
        Learning.learn(p);
        return Skills.value(p.server, p.getUUID(), s);
    }

    @GameTest(template = "floor", batch = "skills")
    public static void blowsTeachOnlyAgainstWhatFights(GameTestHelper helper) {
        ServerPlayer p = somebody(helper);
        bitten(p, foe(helper, EntityType.COW, 6));
        helper.assertTrue(value(p, Skill.CLAWS) == 0, "Cattle teach nothing");
        Mob farmed = foe(helper, EntityType.ZOMBIE, 6);
        farmed.finalizeSpawn(helper.getLevel(), helper.getLevel().getCurrentDifficultyAt(farmed.blockPosition()), MobSpawnType.SPAWNER, null);
        net.neoforged.neoforge.event.EventHooks.finalizeMobSpawn(farmed, helper.getLevel(), helper.getLevel().getCurrentDifficultyAt(farmed.blockPosition()), MobSpawnType.SPAWNER, null);
        bitten(p, farmed);
        helper.assertTrue(value(p, Skill.CLAWS) == 0, "Nor what a spawner made");
        bitten(p, foe(helper, EntityType.HUSK, 6));
        double one = value(p, Skill.CLAWS);
        helper.assertTrue(one > 0, "A monster does");
        p.getInventory().setItem(p.getInventory().selected, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.IRON_SWORD));
        bitten(p, foe(helper, EntityType.HUSK, 6));
        helper.assertTrue(value(p, Skill.CLAWS) == one, "But not a sword");
        p.getInventory().setItem(p.getInventory().selected, net.minecraft.world.item.ItemStack.EMPTY);
        helper.assertTrue(value(p, Skill.TAIL) == 0 && value(p, Skill.SHOOTING) == 0, "And only what it was struck with");
        Mob other = foe(helper, EntityType.HUSK, 6);
        for (int i = 0; i < 200; i++) bitten(p, other);
        value(p, Skill.CLAWS);
        Sheet s = Skills.of(p.server, p.getUUID());
        long day = dev.primordia.neoforge.clock.WorldClock.playedDay(p.server);
        helper.assertTrue(s.today().of(Skill.CLAWS, day) == SkillRules.DAY_MINECRAFT, "Minecraft's monsters fill half a day: " + s.today());
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "skills")
    public static void aSkillHitsHarderButLessSoAtPlayers(GameTestHelper helper) {
        ServerPlayer p = somebody(helper);
        Mob cow = foe(helper, EntityType.COW, 6);
        double plain = bitten(p, cow), rate = p.getAttributeValue(Attributes.ATTACK_SPEED), pace = p.getAttributeValue(Attributes.MOVEMENT_SPEED);
        Skills.set(p.server, p.getUUID(), Skill.CLAWS, 300);
        Skills.set(p.server, p.getUUID(), Skill.RUNNING, 300);
        helper.assertTrue(Math.abs(bitten(p, cow) / plain - 1.45) < .01, "45% more at the top: " + bitten(p, cow) / plain);
        helper.assertTrue(Math.abs(p.getAttributeValue(Attributes.ATTACK_SPEED) / rate - 1.21) < .01, "Faster blows");
        helper.assertTrue(Math.abs(p.getAttributeValue(Attributes.MOVEMENT_SPEED) / pace - 1.15) < .01, "Faster feet");
        var pet = helper.spawnWithNoFreeWill(EntityType.WOLF, new BlockPos(4, 1, 6));
        pet.getAttribute(Attributes.MAX_HEALTH).setBaseValue(100);
        double wild = bitten(p, pet);
        pet.setTame(true, false);
        pet.setOwnerUUID(java.util.UUID.randomUUID());
        pet.getAttribute(Attributes.MAX_HEALTH).setBaseValue(100);
        double tame = bitten(p, pet);
        helper.assertTrue(Math.abs(wild / tame - 1.45 / 1.2) < .01, "At most 20% more at what is another player's: " + wild + " and " + tame);
        Skills.set(p.server, p.getUUID(), Skill.TAIL, 300);
        helper.assertTrue(BodySkills.value(p, Skill.TAIL) == 0, "Without a tail its skill waits");
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "skills")
    public static void aSlamTeachesTheTailAndComesFaster(GameTestHelper helper) {
        ServerPlayer p = somebody(helper, "detail_tail_club");
        PlayerHeavy.resetForTest(p);
        Mob back = foe(helper, EntityType.HUSK, 3.2);
        long now = helper.getLevel().getGameTime();
        helper.assertTrue(PlayerHeavy.use(p), "The slam started");
        PlayerHeavy.tick(p, now + HeavyMoves.WINDUP_TICKS);
        helper.assertTrue(back.getHealth() < 100 && value(p, Skill.TAIL) > 0 && value(p, Skill.CLAWS) == 0, "It landed and taught the tail");
        Skills.set(p.server, p.getUUID(), Skill.TAIL, 300);
        PlayerHeavy.resetForTest(p);
        helper.assertTrue(PlayerHeavy.use(p) && PlayerHeavy.cooldownLeft(p) == Math.round(HeavyMoves.COOLDOWN_TICKS / 1.18), "And recharges sooner: " + PlayerHeavy.cooldownLeft(p));
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "skills")
    public static void runningAndEvadingTeach(GameTestHelper helper) {
        ServerPlayer p = somebody(helper, "leg_fast");
        BodySkills.ran(p, 6);
        helper.assertTrue(value(p, Skill.RUNNING) == 0, "Walking teaches nothing");
        p.setSprinting(true);
        BodySkills.ran(p, 500);
        helper.assertTrue(value(p, Skill.RUNNING) == 0, "Nor does being moved");
        for (int i = 0; i < 10; i++) BodySkills.ran(p, 6);
        helper.assertTrue(value(p, Skill.RUNNING) > 0, "Sprinting does");
        p.setOnGround(true);
        helper.assertTrue(dev.primordia.neoforge.form.ActiveAbilities.use(p, 2) && Evade.isDodging(p), "Dodging");
        float hp = p.getHealth();
        p.hurt(p.damageSources().mobAttack(foe(helper, EntityType.HUSK, 6)), 4);
        helper.assertTrue(p.getHealth() == hp && value(p, Skill.EVADING) > 0, "A blow that missed teaches Evading");
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "skills")
    public static void aClosedSkillLearnsNothing(GameTestHelper helper) {
        ServerPlayer p = somebody(helper);
        Learning.teach(p, Skill.TACTICS, 1_000, false);
        helper.assertTrue(value(p, Skill.TACTICS) == 0, "Not before Civilization");
        Learning.teach(p, Skill.TAIL, 1_000, false);
        helper.assertTrue(value(p, Skill.TAIL) == 0, "Nor without the part");
        Learning.teach(p, Skill.RUNNING, 1_000, false);
        helper.assertTrue(value(p, Skill.RUNNING) > 0, "Open ones do");
        helper.succeed();
    }

    // ---- the party's skills ------------------------------------------------------------------------------------------

    @GameTest(template = "floor", batch = "skills")
    public static void minecraftsOwnWaysTeach(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.survival(helper);
        Forms.set(p, Optional.of(Presets.ALL.get("starter").apply(p.getUUID())));
        TestPlayers.ready(p);
        var level = helper.getLevel();
        BlockPos at = helper.absolutePos(new BlockPos(3, 1, 3));
        p.moveTo(at.getX() + 1.5, at.getY(), at.getZ() + 1.5, 0, 0);
        p.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.DIAMOND_PICKAXE));
        level.setBlockAndUpdate(at, net.minecraft.world.level.block.Blocks.IRON_ORE.defaultBlockState());
        helper.assertTrue(p.gameMode.destroyBlock(at) && value(p, Skill.BUILDING) == 0, "Ore without experience teaches nothing");
        level.setBlockAndUpdate(at, net.minecraft.world.level.block.Blocks.LAPIS_ORE.defaultBlockState());
        helper.assertTrue(p.gameMode.destroyBlock(at) && value(p, Skill.BUILDING) > 0, "Ore with it teaches Building");
        var chest = net.minecraft.world.level.block.Blocks.CHEST.defaultBlockState();
        level.setBlockAndUpdate(at, chest);
        var hit = new net.minecraft.world.phys.BlockHitResult(at.getCenter(), net.minecraft.core.Direction.UP, at, false);
        dev.primordia.neoforge.stage.Stages.markCompleted(p, dev.primordia.core.stage.Stage.CIVILIZATION);
        helper.assertTrue(Learning.open(p, Skill.LOOTING), "Looting is open");
        p.gameMode.useItemOn(p, level, p.getMainHandItem(), net.minecraft.world.InteractionHand.MAIN_HAND, hit);
        helper.assertTrue(value(p, Skill.LOOTING) == 0, "A chest of one's own teaches nothing");
        p.closeContainer();
        ((net.minecraft.world.level.block.entity.ChestBlockEntity) level.getBlockEntity(at)).setLootTable(net.minecraft.world.level.storage.loot.BuiltInLootTables.SIMPLE_DUNGEON, 1);
        p.gameMode.useItemOn(p, level, p.getMainHandItem(), net.minecraft.world.InteractionHand.MAIN_HAND, hit);
        double once = value(p, Skill.LOOTING);
        p.closeContainer();
        p.gameMode.useItemOn(p, level, p.getMainHandItem(), net.minecraft.world.InteractionHand.MAIN_HAND, hit);
        helper.assertTrue(once > 0 && value(p, Skill.LOOTING) == once, "A structure's does, the first time");
        p.closeContainer();
        level.removeBlock(at, false);
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "skills")
    public static void goodWillGrowsWithBefriending(GameTestHelper helper) {
        ServerPlayer p = somebody(helper);
        helper.assertTrue(dev.primordia.neoforge.skill.PartySkills.warmth(p, 5) == 5 && dev.primordia.neoforge.skill.PartySkills.warmth(p, -5) == -5, "As it was at first");
        helper.assertTrue(value(p, Skill.BEFRIENDING) > 0, "And it teaches");
        Skills.set(p.server, p.getUUID(), Skill.BEFRIENDING, 100);
        int all = 0;
        for (int i = 0; i < 4; i++) all += dev.primordia.neoforge.skill.PartySkills.warmth(p, 1);
        helper.assertTrue(all == 6, "Half as much again, with nothing lost to rounding: " + all);
        helper.assertTrue(dev.primordia.neoforge.skill.PartySkills.warmth(null, 4) == 4, "Nobody's is nobody's");
        helper.succeed();
    }

    /** Robbers' tracks and their hideout: found by whoever has the skill, told by how much, and shown to nobody else. */
    @GameTest(template = "floor", batch = "skill_tracks", timeoutTicks = 200)
    public static void tracksAreFoundByAScout(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.survival(helper), other = TestPlayers.survival(helper);
        for (ServerPlayer who : List.of(p, other)) {
            Forms.set(who, Optional.of(Presets.ALL.get("starter").apply(who.getUUID())));
            TestPlayers.ready(who);
        }
        String dim = p.level().dimension().location().toString();
        var none = new java.util.UUID(0, 0);
        var squad = new dev.primordia.core.civ.war.Squad(java.util.UUID.randomUUID(), dev.primordia.core.civ.war.Squad.Rank.GUARD, Optional.empty(), 40, List.of(), none, dev.primordia.core.claim.Claimant.player(none), 0, 0);
        var robbers = new dev.primordia.core.civ.roam.Roamer(java.util.UUID.randomUUID(), dev.primordia.core.civ.roam.Roamer.Kind.BAND, none, "", new dev.primordia.core.civ.war.Roster(List.of(squad)),
                new dev.primordia.core.civ.roam.Roamer.Purpose(dev.primordia.core.civ.roam.Roamer.Goal.HOME, none, p.getX(), p.getZ(), 0), dim, p.getX(), p.getZ(), p.getX(), p.getZ(), 0, 0, 0, 0, Optional.empty());
        try {
            Tracks.forTestsTrack(p.server, robbers, p.getX() + 5, p.getZ(), 0);
            Tracks.forTestsLook(p);
            helper.assertTrue(Tracks.found(p, dim).isEmpty(), "Nobody finds tracks without the skill");
            Skills.set(p.server, p.getUUID(), Skill.SCOUTING, 130);
            value(p, Skill.SCOUTING);
            Growth before = Skills.of(p.server, p.getUUID()).growth();
            Tracks.forTestsLook(p);
            var found = Tracks.found(p, dim);
            helper.assertTrue(found.size() == 1 && found.get(0).line().contains("Robbers") && !found.get(0).line().contains("enemies"), "At 130 the kind is told, and not yet whether they are enemies: " + found);
            helper.assertTrue(value(p, Skill.SCOUTING) == 130 && Skills.of(p.server, p.getUUID()).growth().raw() > before.raw(), "Which counts toward their level, though without focus they learn no more of it");
            Tracks.forTestsLook(p);
            helper.assertTrue(Tracks.found(p, dim).size() == 1 && Tracks.found(other, dim).isEmpty(), "Once, and only for the one who found them");
        } finally {
            Tracks.forTestsForget();
        }
        helper.succeed();
    }

    /** What is behind a player gives points once, by the path they took, and they place the rest themselves. */
    @GameTest(template = "floor", batch = "skill_growth")
    public static void thePastGivesPointsAndTheRestIsPlaced(GameTestHelper helper) {
        ServerPlayer p = somebody(helper);
        Skills.set(p.server, p.getUUID(), Skill.CLAWS, 77);
        Past.look(p);
        Growth g = Skills.of(p.server, p.getUUID()).growth();
        helper.assertTrue(g.gifts().equals(java.util.Set.of(Stage.TIDE_POOL)) && g.spareAttributes() == 1 + g.level() / 4 && g.level() > 1 && g.spareFocus() == g.level() + 1, "A skipped tide pool leaves two points to place, and what was known counts for a level: " + g);
        dev.primordia.neoforge.stage.Stages.completeCurrent(p);
        Past.look(p);
        Past.look(p);
        Growth now = Skills.of(p.server, p.getUUID()).growth();
        helper.assertTrue(now.gifts().equals(java.util.Set.of(Stage.TIDE_POOL, Stage.CREATURE)), "The next stage gives its own once: " + now);
        HeroDesk.act(p, new HeroActionPayload(HeroActionPayload.Action.FOCUS, p.getUUID(), "claws"));
        HeroDesk.act(p, new HeroActionPayload(HeroActionPayload.Action.FOCUS, p.getUUID(), "tactics"));
        HeroDesk.act(p, new HeroActionPayload(HeroActionPayload.Action.ATTRIBUTE, p.getUUID(), "strength"));
        Growth placed = Skills.of(p.server, p.getUUID()).growth();
        helper.assertTrue(placed.focus(Skill.CLAWS) == now.focus(Skill.CLAWS) + 1 && placed.focus(Skill.TACTICS) == 0 && placed.attribute(Skill.Attribute.STRENGTH) == now.attribute(Skill.Attribute.STRENGTH) + 1, "Placed where it was asked, and not in what is closed: " + placed);
        helper.assertTrue(SkillsData.of(p.server).equals(SkillsData.again(p.server)), "A save keeps it");
        helper.succeed();
    }

    /** The page has what is open, says which part is missing, and arrives whole. */
    @GameTest(template = "floor", batch = "skill_page", timeoutTicks = 100)
    public static void theSkillPageShowsWhatIsOpen(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.survival(helper);
        Forms.set(p, Optional.of(Presets.ALL.get("starter").apply(p.getUUID())));
        TestPlayers.ready(p);
        Skills.set(p.server, p.getUUID(), Skill.CLAWS, 77);
        var page = dev.primordia.neoforge.civ.hero.HeroDesk.skills(p);
        var you = page.people().getFirst();
        helper.assertTrue(you.open().contains(Skill.CLAWS) && !you.open().contains(Skill.TRADING) && you.sheet().level(Skill.CLAWS) == 77, "What a creature can learn, and no more: " + you.open());
        helper.assertTrue(you.lacks().contains(Skill.SHOOTING) && !you.lacks().contains(Skill.CLAWS), "It has nothing to shoot with: " + you.lacks());
        var buf = new net.minecraft.network.FriendlyByteBuf(io.netty.buffer.Unpooled.buffer());
        dev.primordia.neoforge.network.SkillPagePayload.STREAM_CODEC.encode(buf, page);
        helper.assertTrue(dev.primordia.neoforge.network.SkillPagePayload.STREAM_CODEC.decode(buf).equals(page) && buf.readableBytes() == 0, "It arrives whole");
        helper.succeed();
    }

    /** One of two is chosen for good, does its work in the world, and is saved. */
    @GameTest(template = "floor", batch = "skill_talents", timeoutTicks = 100)
    public static void aTalentIsChosenOnceAndDoesItsWork(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.survival(helper);
        Forms.set(p, Optional.of(Presets.ALL.get("starter").apply(p.getUUID())));
        TestPlayers.ready(p);
        var at = helper.absoluteVec(new net.minecraft.world.phys.Vec3(4, 1, 5));
        p.moveTo(at.x, at.y, at.z, 0, 0);
        Skills.set(p.server, p.getUUID(), Skill.BUILDING, 200);
        Skills.set(p.server, p.getUUID(), Skill.HEALING, 100);
        Forms.applyStats(p);
        float health = p.getMaxHealth();
        double far = p.blockInteractionRange();
        helper.assertTrue(!Talents.choose(p, Talent.GOOD_HEALTH), "Not of a skill that isn't open yet");
        HeroDesk.act(p, new HeroActionPayload(HeroActionPayload.Action.TALENT, p.getUUID(), "high_scaffolds"));
        helper.assertTrue(Skills.of(p.server, p.getUUID()).talents().isEmpty(), "Nor before its level");
        HeroDesk.act(p, new HeroActionPayload(HeroActionPayload.Action.TALENT, p.getUUID(), "long_arms"));
        HeroDesk.act(p, new HeroActionPayload(HeroActionPayload.Action.TALENT, p.getUUID(), "good_carpenters"));
        HeroDesk.act(p, new HeroActionPayload(HeroActionPayload.Action.TALENT, p.getUUID(), "sure_footing"));
        helper.assertTrue(Skills.of(p.server, p.getUUID()).talents().equals(java.util.Set.of(Talent.LONG_ARMS, Talent.SURE_FOOTING)), "One of the two, for good: " + Skills.of(p.server, p.getUUID()).talents());
        var fall = new net.neoforged.neoforge.event.entity.living.LivingFallEvent(p, 10, 1);
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.post(fall);
        helper.assertTrue(Math.abs(fall.getDamageMultiplier() - 0.75) < 1e-6, "A quarter off a fall: " + fall.getDamageMultiplier());
        dev.primordia.neoforge.stage.Stages.markCompleted(p, Stage.CIVILIZATION);
        helper.assertTrue(Talents.choose(p, Talent.GOOD_HEALTH) && Math.abs(p.getMaxHealth() / health - 1.05) < 0.001, "A little more health: " + health + " to " + p.getMaxHealth());
        helper.assertTrue(Talents.choose(p, Talent.QUICK_HEALER), "And it heals");
        p.setHealth(1);
        p.heal(10);
        helper.assertTrue(Math.abs(p.getHealth() - 12.5) < 0.01, "15 in a hundred more of what heals: " + p.getHealth());
        helper.assertTrue(SkillsData.of(p.server).equals(SkillsData.again(p.server)), "A save keeps them");
        helper.succeedWhen(() -> helper.assertTrue(p.blockInteractionRange() == far + 0.5, "A longer reach: " + p.blockInteractionRange()));
    }
}
