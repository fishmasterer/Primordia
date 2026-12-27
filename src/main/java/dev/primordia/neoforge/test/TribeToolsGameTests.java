package dev.primordia.neoforge.test;

import dev.primordia.core.ownership.Owner;
import dev.primordia.core.progress.Diet;
import dev.primordia.core.progress.StageGoals;
import dev.primordia.core.sim.Roles;
import dev.primordia.core.tribe.ChiefCopy;
import dev.primordia.core.tribe.RivalTribe;
import dev.primordia.core.tribe.Tribe;
import dev.primordia.core.tribe.TribeCombatRules;
import dev.primordia.core.tribe.TribeMember;
import dev.primordia.core.tribe.TribeOrder;
import dev.primordia.core.tribe.TribeRules;
import dev.primordia.core.tribe.Weapon;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.entity.Presets;
import dev.primordia.neoforge.ownership.Ownership;
import dev.primordia.neoforge.save.SaveFormats;
import dev.primordia.neoforge.save.Versioned;
import dev.primordia.neoforge.tribe.RivalSavedData;
import dev.primordia.neoforge.tribe.Rivals;
import dev.primordia.neoforge.tribe.TribeCombat;
import dev.primordia.neoforge.tribe.TribeRoles;
import dev.primordia.neoforge.tribe.TribeSavedData;
import dev.primordia.neoforge.tribe.TribeTools;
import dev.primordia.neoforge.tribe.TribeWorkData;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/** Spore's tribe tools (brief T-a): weapons from racks, the old tribe's free spear, the axe on a rival's Totem, the staff. */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class TribeToolsGameTests {
    private TribeToolsGameTests() {}

    /** A meat-eating tribe (hunters from the start) with one kin standing by the Totem spot. */
    private static Tribe tribe(GameTestHelper helper, List<CreatureEntity> out) {
        for (int x = 0; x < 6; x++) for (int y = 1; y < 4; y++) for (int z = 0; z < 6; z++) helper.setBlock(new BlockPos(x, y, z), Blocks.AIR);
        BlockPos at = helper.absolutePos(new BlockPos(1, 1, 1));
        UUID id = UUID.randomUUID(), chief = UUID.randomUUID();
        CreatureEntity c = helper.spawn(Primordia.CREATURE.get(), new BlockPos(3, 1, 3));
        c.setGenome(Presets.ALL.get("starter").apply(chief));
        Ownership.assign(c, Owner.settlement(id));
        out.add(c);
        Tribe t = new Tribe(id, chief, "Tool Tribe", new Tribe.Totem(helper.getLevel().dimension().location().toString(), at.getX(), at.getY(), at.getZ()),
                new ChiefCopy(null, Diet.CARNIVORE, Set.of(), StageGoals.Style.KINDRED), 0,
                List.of(new TribeMember(c.getUUID(), TribeMember.Kind.KIN, Roles.IDLE, 1)), 0, 0, 0, TribeRules.FREE_KIN, Long.MAX_VALUE, 0, 0, 1);
        TribeSavedData.get(helper.getLevel().getServer()).put(t);
        TribeWorkData d = TribeWorkData.get(helper.getLevel().getServer());
        var w = d.of(t);
        for (String r : dev.primordia.core.job.JobCatalogue.tribeIds()) w = w.withTarget(r, 0);
        d.put(w.withAuto(false).withTarget(Roles.HUNTER, 1));
        return t;
    }

    private static double roleAttack(CreatureEntity c) {
        var m = c.getAttribute(Attributes.ATTACK_DAMAGE).getModifier(TribeCombat.ROLE_ATTACK);
        return m == null ? 0 : m.amount();
    }

    /**
     * An old tribe's Watch Post gives it a spear rack on load (save v3), and its hunter takes the spear and hits exactly
     * as hard as the Watch Post's spear made it hit before: its skill and the old spear bonus.
     */
    @GameTest(template = "floor", batch = "tribe_tools")
    public static void oldTribeKeepsItsSpear(GameTestHelper helper) {
        CompoundTag v2 = new CompoundTag();
        v2.putInt(Versioned.TAG, 2);
        ListTag list = new ListTag();
        CompoundTag w = new CompoundTag();
        w.putUUID("Tribe", new UUID(7, 8));
        ListTag huts = new ListTag();
        CompoundTag post = new CompoundTag();
        post.putString("Kind", "watch_post");
        post.putUUID("Order", new UUID(9, 9));
        post.putBoolean("Done", true);
        huts.add(post);
        w.put("Huts", huts);
        list.add(w);
        CompoundTag none = new CompoundTag();
        none.putUUID("Tribe", new UUID(7, 9));
        list.add(none);
        v2.put("Work", list);
        CompoundTag up = Versioned.upgrade(v2, SaveFormats.TRIBE_WORK);
        var gears = up.getList("Work", net.minecraft.nbt.Tag.TAG_COMPOUND);
        helper.assertTrue(TribeWorkData.readGear(gears.getCompound(0).getCompound("Gear")).freeSpear(), "a Watch Post's tribe owns a spear rack: " + gears.getCompound(0));
        helper.assertFalse(TribeWorkData.readGear(gears.getCompound(1).getCompound("Gear")).freeSpear(), "a tribe with none does not");

        var server = helper.getLevel().getServer();
        List<CreatureEntity> kin = new java.util.ArrayList<>();
        Tribe t = tribe(helper, kin);
        TribeRoles.recheck(server, t);
        CreatureEntity hunter = kin.get(0);
        helper.assertTrue(TribeRoles.roleOf(TribeSavedData.get(server).get(t.id()).orElseThrow(), hunter.getUUID()).equals(Roles.HUNTER), "a hunter");
        helper.assertTrue(TribeTools.held(hunter).isEmpty(), "with no rack, bare jaws: " + hunter.tribeTool());
        var d = TribeWorkData.get(server);
        d.put(d.of(t).withGear(d.of(t).gear().withFreeSpear(true)));
        TribeRoles.recheck(server, t);
        double skill = TribeRoles.skill(hunter, Roles.HUNTER);
        helper.assertTrue(TribeTools.held(hunter).orElseThrow() == Weapon.SPEAR, "takes the spear: " + hunter.tribeTool());
        double before = (skill - 1.0) * TribeCombatRules.ATTACK_PER_SKILL + TribeCombatRules.SPEAR_ATTACK;
        helper.assertTrue(Math.abs(roleAttack(hunter) - before) < 1e-6, "hits as before: " + roleAttack(hunter) + " vs " + before);
        TribeSavedData.get(server).remove(t.id());
        helper.succeed();
    }

    /** Kin are dressed for their job, paint for war under the alarm, and wear nothing of the tribe's once they leave it. */
    @GameTest(template = "floor", batch = "tribe_tools")
    public static void kinAreDressedForTheirJob(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        List<CreatureEntity> kin = new java.util.ArrayList<>();
        Tribe t = tribe(helper, kin);
        TribeRoles.recheck(server, t);
        CreatureEntity c = kin.get(0);
        TribeRoles.forTestsPractice(c, Roles.HUNTER, dev.primordia.core.tribe.KinTalent.PRACTICE_FULL_TICKS);
        Tribe now = TribeSavedData.get(server).get(t.id()).orElseThrow();
        dev.primordia.neoforge.tribe.KinDress.forTestsDress(server, now);
        var dress = dev.primordia.core.look.Dress.unpack(c.dress(), 0);
        helper.assertTrue(dress.job() == dev.primordia.core.look.Dress.Job.HUNTER && dress.skill() == 3 && !dress.war(), "a master hunter at peace: " + dress);
        var d = TribeWorkData.get(server);
        d.put(d.of(t).withGear(d.of(t).gear().sounded(TribeOrder.WORK)));
        dev.primordia.neoforge.tribe.KinDress.forTestsDress(server, now);
        helper.assertTrue(dev.primordia.core.look.Dress.unpack(c.dress(), 0).war(), "war paint under the alarm");
        TribeSavedData.get(server).remove(t.id());
        c.refreshBelonging();
        helper.assertTrue(c.dress() == 0, "no clothes outside the tribe");
        helper.succeed();
    }

    /** Deeds are told of the kin who did them, come back from the save, and go when they die. */
    @GameTest(template = "floor", batch = "tribe_tools")
    public static void kinHaveStories(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        List<CreatureEntity> kin = new java.util.ArrayList<>();
        Tribe t = tribe(helper, kin);
        CreatureEntity c = kin.get(0);
        for (int i = 0; i < dev.primordia.core.tribe.NamedWeapons.HUNTS; i++) dev.primordia.neoforge.tribe.TribeGoals.forTestsHunted(server, t, c);
        var story = dev.primordia.neoforge.tribe.KinStories.of(server, c.getUUID());
        helper.assertTrue(story.deeds().stream().anyMatch(d -> d.kind() == dev.primordia.core.tribe.KinStory.Kind.NAMED_WEAPON && !d.about().isEmpty()), "ten hunts are told: " + story);
        helper.assertTrue(dev.primordia.neoforge.tribe.KinStories.forTestsAgain(server).of(c.getUUID()).equals(story), "the story comes back from the save");
        c.kill();
        helper.assertTrue(dev.primordia.neoforge.tribe.KinStories.of(server, c.getUUID()).deeds().isEmpty(), "and is not kept for the dead");
        TribeSavedData.get(server).remove(t.id());
        helper.succeed();
    }

    /** Under the alarm a member out of a fighting job takes a weapon too; standing down puts it back. */
    @GameTest(template = "floor", batch = "tribe_tools")
    public static void alarmArmsEveryone(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        List<CreatureEntity> kin = new java.util.ArrayList<>();
        Tribe t = tribe(helper, kin);
        var d = TribeWorkData.get(server);
        d.put(d.of(t).withTarget(Roles.HUNTER, 0).withTarget(Roles.GATHERER, 1).withGear(d.of(t).gear().withFreeSpear(true)));
        TribeRoles.recheck(server, t);
        CreatureEntity c = kin.get(0);
        helper.assertTrue(TribeTools.held(c).isEmpty(), "a gatherer carries no weapon: " + c.tribeTool());
        d.put(d.of(t).withGear(d.of(t).gear().sounded(TribeOrder.WORK)));
        TribeRoles.recheck(server, t);
        helper.assertTrue(TribeTools.held(c).orElseThrow() == Weapon.SPEAR, "to arms: " + c.tribeTool());
        helper.assertTrue(Math.abs(roleAttack(c) - Weapon.SPEAR.attack) < 1e-6, "and fights with it: " + roleAttack(c));
        d.put(d.of(t).withGear(d.of(t).gear().stoodDown()));
        TribeRoles.recheck(server, t);
        helper.assertTrue(TribeTools.held(c).isEmpty() && roleAttack(c) == 0, "stood down");
        TribeSavedData.get(server).remove(t.id());
        helper.succeed();
    }

    /** Members' weapons fell a rival's Totem in a raid, the club in half the blows of an axe; bare jaws do nothing. */
    @GameTest(template = "floor", batch = "tribe_tools")
    public static void clubFellsATotemFaster(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        var level = helper.getLevel();
        List<CreatureEntity> kin = new java.util.ArrayList<>();
        Tribe t = tribe(helper, kin);
        int[] blows = new int[2];
        Weapon[] tried = {Weapon.AXE, Weapon.CLUB};
        for (int i = 0; i < 2; i++) {
            BlockPos camp = new BlockPos(4, 1, 1 + 3 * i), abs = helper.absolutePos(camp);
            RivalTribe r = RivalTribe.appear(UUID.randomUUID(), t.id(), i, "Rival " + i, i, UUID.randomUUID(), Diet.OMNIVORE, 0,
                    new Tribe.Totem(t.totem().dim(), abs.getX(), abs.getY(), abs.getZ()), 6);
            RivalSavedData.get(server).put(r);
            dev.primordia.neoforge.tribe.RivalTotemBlock.place(level, abs);
            for (int k = 0; k < 30; k++) TribeTools.blow(level, r, Optional.of(Weapon.AXE));
            helper.assertTrue(TribeTools.blows(r.id()) == 0 && !level.getBlockState(abs).isAir(),
                    "armed members beside a rival the tribe has no quarrel with leave its Totem alone");
            TribeTools.forTestsStruck(server, r.id()); // the chief strikes one of theirs: now the tribe means it
            helper.assertFalse(TribeTools.blow(level, r, Optional.empty()), "bare jaws");
            helper.assertTrue(TribeTools.blows(r.id()) == 0, "do no harm");
            while (!TribeTools.blow(level, RivalSavedData.get(server).get(r.id()).orElseThrow(), Optional.of(tried[i]))) {
                blows[i]++;
                helper.assertTrue(blows[i] < 100, "the Totem never fell");
            }
            blows[i]++;
            helper.assertTrue(level.getBlockState(abs).isAir(), "the Totem is down");
            helper.assertFalse(RivalSavedData.get(server).get(r.id()).orElseThrow().totemStanding(), "and the rival knows it");
        }
        RivalSavedData.get(server).forgetTribe(t.id());
        helper.assertTrue(blows[0] == TribeCombatRules.blowsToFell(Optional.of(Weapon.AXE)) && blows[1] * 2 == blows[0],
                "axe " + blows[0] + " blows, club " + blows[1]);
        TribeSavedData.get(server).remove(t.id());
        helper.succeed();
    }

    /** The raised staff makes a member under it take a tenth less from a blow; away from it, the full blow. */
    @GameTest(template = "floor", batch = "tribe_tools")
    public static void staffHoldsMembersLonger(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        List<CreatureEntity> kin = new java.util.ArrayList<>();
        Tribe t = tribe(helper, kin);
        CreatureEntity c = kin.get(0);
        float full = c.getMaxHealth();
        c.setHealth(full);
        c.hurt(helper.getLevel().damageSources().generic(), 4f);
        float plain = full - c.getHealth();
        c.setHealth(full);
        c.invulnerableTime = 0;
        var d = TribeWorkData.get(server);
        d.put(d.of(t).withGear(d.of(t).gear().withStaff(true)));
        helper.assertTrue(TribeTools.underStaff(server, t, c), "the kin chief holds the staff at the Totem while the chief is away");
        c.hurt(helper.getLevel().damageSources().generic(), 4f);
        float staffed = full - c.getHealth();
        helper.assertTrue(plain > 0 && staffed < plain, "took " + staffed + " not " + plain);
        double show = TribeTools.show(server, t);
        helper.assertTrue(Math.abs(show - TribeRules.standingShow(0, 1, 0, true)) < 1e-6, "Show counts the staff and one member: " + show);
        TribeSavedData.get(server).remove(t.id());
        helper.succeed();
    }
}
