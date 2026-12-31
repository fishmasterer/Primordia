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
     * An old tribe's Watch Post gives it a spear rack on load (save v3), and its hunter takes the spear and hits by its
     * skill and what the spear adds in the hand.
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
        double due = (skill - 1.0) * TribeCombatRules.ATTACK_PER_SKILL + Weapon.SPEAR.attack;
        helper.assertTrue(Math.abs(roleAttack(hunter) - due) < 1e-6, "hits by its skill and spear: " + roleAttack(hunter) + " vs " + due);
        TribeSavedData.get(server).remove(t.id());
        helper.succeed();
    }

    /**
     * Tribe work v3 -> v4: the first standing rack becomes the Armoury and the first standing stand the Drum Circle, each with
     * the work order it had; the rest stay, and so does one still being raised. Whom the racks armed becomes what each job takes.
     */
    @GameTest(template = "floor", batch = "tribe_tools")
    public static void oldRacksBecomeOneArmoury(GameTestHelper helper) {
        String[][] kinds = {{"den", "done"}, {"rack_spear", ""}, {"rack_club", "done"}, {"rack_axe", "done"}, {"stand_flute", "repair"}, {"stand_horn", "done"}};
        ListTag huts = new ListTag();
        for (int i = 0; i < kinds.length; i++) {
            CompoundTag h = new CompoundTag();
            h.putString("Kind", kinds[i][0]);
            h.putUUID("Order", new UUID(20, i));
            h.putBoolean("Done", kinds[i][1].equals("done"));
            if (kinds[i][1].equals("repair")) h.putBoolean("Repair", true);
            huts.add(h);
        }
        CompoundTag w = new CompoundTag(), gear = new CompoundTag(), arms = new CompoundTag(), targets = new CompoundTag();
        w.putUUID("Tribe", new UUID(7, 10));
        w.put("Huts", huts);
        targets.putInt("fisher", 2);
        targets.putInt("gatherer", 1);
        w.put("Targets", targets);
        arms.putString("club", "hunters");
        gear.put("Arms", arms);
        gear.putBoolean("Staff", true);
        gear.putInt("Smoked", 12);
        w.put("Gear", gear);
        ListTag list = new ListTag();
        list.add(w);
        CompoundTag v3 = new CompoundTag();
        v3.putInt(Versioned.TAG, 3);
        v3.put("Work", list);
        CompoundTag up = Versioned.upgrade(v3, SaveFormats.TRIBE_WORK).getList("Work", net.minecraft.nbt.Tag.TAG_COMPOUND).getCompound(0);
        var after = up.getList("Huts", net.minecraft.nbt.Tag.TAG_COMPOUND);
        List<String> now = new java.util.ArrayList<>();
        for (int i = 0; i < after.size(); i++) {
            helper.assertTrue(after.getCompound(i).getUUID("Order").equals(new UUID(20, i)), "every hut keeps its work order: " + after);
            now.add(after.getCompound(i).getString("Kind"));
        }
        helper.assertTrue(now.equals(List.of("den", "rack_spear", "armoury", "rack_axe", "stand_flute", "drum_circle")), "one Armoury and one Drum Circle, the rest as they were: " + now);
        var g = TribeWorkData.readGear(up.getCompound("Gear"));
        helper.assertTrue(g.pick(Roles.HUNTER) == Weapon.CLUB && g.pick(Roles.GUARD) == Weapon.AXE, "hunters keep the clubs that were theirs, guards the axes: " + g.jobs());
        helper.assertTrue(g.staff() && g.smoked() == 12, "and nothing else in the gear changes");
        helper.assertTrue(up.getCompound("Targets").getInt("fisher") == 2, "the counts wait for the tribe itself, as a town keeps its fishers");
        var hung = g.withDesign(dev.primordia.core.weapon.Design.FIRST);
        helper.assertTrue(TribeWorkData.readGear(TribeWorkData.writeGearForTests(hung)).equals(hung), "picks and designs save and load");
        helper.succeed();
    }

    /** One more kin of the tribe, in this job, with a Watch Post, a Mender's Hut and an Armoury standing on paper. */
    private static CreatureEntity more(GameTestHelper helper, UUID tribe, String role, BlockPos at) {
        var server = helper.getLevel().getServer();
        CreatureEntity c = helper.spawn(Primordia.CREATURE.get(), at);
        c.setGenome(Presets.ALL.get("starter").apply(UUID.randomUUID()));
        Ownership.assign(c, Owner.settlement(tribe));
        Tribe t = TribeSavedData.get(server).get(tribe).orElseThrow();
        TribeSavedData.get(server).put(t.join(c.getUUID(), TribeMember.Kind.KIN, 12).withRole(c.getUUID(), role));
        TribeWorkData d = TribeWorkData.get(server);
        d.put(d.of(t).withPin(c.getUUID(), role));
        return c;
    }

    private static void huts(GameTestHelper helper, Tribe t, dev.primordia.core.tribe.HutKind... kinds) {
        TribeWorkData d = TribeWorkData.get(helper.getLevel().getServer());
        var w = d.of(t);
        for (var k : kinds) w = w.withHut(new dev.primordia.core.tribe.HutPlan(k, UUID.randomUUID(), true));
        d.put(w);
    }

    private static net.minecraft.world.entity.monster.Zombie foe(GameTestHelper helper, double x, double z) {
        var foe = helper.spawn(net.minecraft.world.entity.EntityType.ZOMBIE, new net.minecraft.world.phys.Vec3(x, 1, z));
        foe.setNoAi(true);
        foe.getAttribute(Attributes.MAX_HEALTH).setBaseValue(200);
        foe.setHealth(200);
        foe.setItemSlot(net.minecraft.world.entity.EquipmentSlot.HEAD, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.LEATHER_HELMET));
        return foe;
    }

    private static float bite(CreatureEntity c, net.minecraft.world.entity.LivingEntity foe) {
        foe.invulnerableTime = 0;
        float had = foe.getHealth();
        c.doHurtTarget(foe);
        return had - foe.getHealth();
    }

    /** Each weapon in a kin's hands: the club's third hit stuns, the axe goes on into a second foe, the set spear hits twice as hard and stops its foe. */
    @GameTest(template = "floor", batch = "tribe_tools")
    public static void eachWeaponDoesItsOwn(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        dev.primordia.neoforge.tribe.KinFight.reset();
        List<CreatureEntity> kin = new java.util.ArrayList<>();
        Tribe t = tribe(helper, kin);
        CreatureEntity c = kin.get(0);
        c.setNoAi(true);
        c.getRandom().setSeed(1);
        huts(helper, t, dev.primordia.core.tribe.HutKind.ARMOURY);
        TribeRoles.recheck(server, t);
        helper.assertTrue(TribeTools.held(c).orElseThrow() == Weapon.SPEAR, "a hunter takes the spear from the Armoury: " + c.tribeTool());
        var first = foe(helper, 3.5, 4.5);
        var second = foe(helper, 4.5, 4.5);
        var behind = foe(helper, 3.5, 1.5);
        float plain = bite(c, first);
        helper.assertTrue(plain > 0 && second.getHealth() == 200, "a spear hits one: " + plain);
        first.invulnerableTime = 0;
        float had = first.getHealth();
        dev.primordia.neoforge.tribe.KinFight.forTestsBrace(c, first);
        float braced = had - first.getHealth();
        helper.assertTrue(braced > plain * 1.6f, "set against a charge it hits about twice as hard: " + braced + " against " + plain);
        helper.assertTrue(first.hasEffect(net.minecraft.world.effect.MobEffects.MOVEMENT_SLOWDOWN), "and stops it");
        first.removeAllEffects();

        TribeWorkData d = TribeWorkData.get(server);
        Tribe now = TribeSavedData.get(server).get(t.id()).orElseThrow();
        d.put(d.of(now).withGear(d.of(now).gear().withPick(Roles.HUNTER, Weapon.CLUB)));
        TribeRoles.recheck(server, now);
        for (int i = 1; i <= 3; i++) {
            helper.assertFalse(first.hasEffect(net.minecraft.world.effect.MobEffects.MOVEMENT_SLOWDOWN), "no stun before the third blow, now " + i);
            bite(c, first);
        }
        helper.assertTrue(first.hasEffect(net.minecraft.world.effect.MobEffects.MOVEMENT_SLOWDOWN), "the club's third blow stuns");

        d.put(d.of(now).withGear(d.of(now).gear().withPick(Roles.HUNTER, Weapon.AXE)));
        TribeRoles.recheck(server, now);
        second.setHealth(200);
        behind.setHealth(200);
        float axe = bite(c, first), swept = 200 - second.getHealth();
        helper.assertTrue(swept > 0 && swept < axe, "the axe goes on into the second foe for less: " + swept + " of " + axe);
        helper.assertTrue(behind.getHealth() == 200, "never into one behind");
        for (var z : List.of(first, second, behind)) z.discard();
        TribeSavedData.get(server).remove(t.id());
        helper.succeed();
    }

    /** A champion (docs/giant-bone.md): one at a time, its weapon's trick takes in every foe round it, and the bone always comes back. */
    @GameTest(template = "floor", batch = "tribe_tools")
    public static void aChampionCarriesAGiantsBone(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        var bone = dev.primordia.neoforge.weapon.GiantBones.ITEM.get();
        dev.primordia.neoforge.tribe.KinFight.reset();
        List<CreatureEntity> kin = new java.util.ArrayList<>();
        Tribe t = tribe(helper, kin);
        CreatureEntity c = kin.get(0), next = more(helper, t.id(), Roles.HUNTER, new BlockPos(1, 1, 1));
        c.setNoAi(true);
        next.setNoAi(true);
        t = TribeSavedData.get(server).get(t.id()).orElseThrow();
        TribeWorkData d = TribeWorkData.get(server);
        d.put(d.of(t).withTarget(Roles.HUNTER, 2));
        var p = TestPlayers.survival(helper);
        p.getInventory().clearContent();
        dev.primordia.neoforge.weapon.GiantBones.give(p, "Old Grumble");
        var held = p.getInventory().items.stream().filter(s -> s.is(bone)).findFirst().orElseThrow();
        helper.assertTrue(held.is(bone), "one bone in the hand");
        helper.assertFalse(dev.primordia.neoforge.tribe.GiantArms.give(p, t, c, held), "no Armoury, no weapon to bind it to");
        huts(helper, t, dev.primordia.core.tribe.HutKind.ARMOURY);
        d.put(d.of(t).withGear(d.of(t).gear().withPick(Roles.HUNTER, Weapon.AXE)));
        TribeRoles.recheck(server, t);
        t = TribeSavedData.get(server).get(t.id()).orElseThrow();
        helper.assertTrue(dev.primordia.neoforge.tribe.GiantArms.give(p, t, c, held) && p.getInventory().countItem(bone) == 0, "given");
        helper.assertTrue(c.tribeTool().equals(Weapon.AXE.giantTool()) && next.tribeTool().equals(Weapon.AXE.tool()), "it alone holds a giant axe: " + c.tribeTool() + ", " + next.tribeTool());
        var saved = d.save(new CompoundTag(), helper.getLevel().registryAccess());
        helper.assertTrue(TribeWorkData.FACTORY.deserializer().apply(saved, helper.getLevel().registryAccess()).of(t).gear().champion().equals(d.of(t).gear().champion()), "and is saved");

        var first = foe(helper, 3.5, 4.5);
        var second = foe(helper, 4.5, 4.5);
        var behind = foe(helper, 3.5, 1.5);
        bite(c, first);
        helper.assertTrue(second.getHealth() < 200 && behind.getHealth() < 200, "its swing goes all the way round: " + second.getHealth() + ", " + behind.getHealth());
        for (var z : List.of(first, second, behind)) z.discard();

        dev.primordia.neoforge.weapon.GiantBones.give(p, "Another");
        var other = p.getInventory().items.stream().filter(s -> s.is(bone)).findFirst().orElseThrow();
        helper.assertTrue(dev.primordia.neoforge.tribe.GiantArms.give(p, t, next, other), "another takes over");
        helper.assertTrue(p.getInventory().countItem(bone) == 1 && !c.tribeTool().startsWith("giant") && next.tribeTool().startsWith("giant"), "the first one's bone is back: " + c.tribeTool() + ", " + next.tribeTool());
        TribeSavedData.get(server).put(t.leave(next.getUUID()));
        dev.primordia.neoforge.tribe.GiantArms.left(server, TribeSavedData.get(server).get(t.id()).orElseThrow());
        helper.assertTrue(d.of(t).gear().champion().isEmpty(), "one who leaves is champion no more");
        helper.assertTrue(helper.getLevel().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, new net.minecraft.world.phys.AABB(dev.primordia.neoforge.tribe.Tribes.totemPos(t)).inflate(5), i -> i.getItem().is(bone)).size() == 1,
                "and leaves the bone at the Totem");
        TribeSavedData.get(server).remove(t.id());
        helper.killAllEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class);
        helper.succeed();
    }

    /** Under Defend a guard with its shield takes less from the front than from behind, and draws the foe off its friends. */
    @GameTest(template = "floor", batch = "tribe_tools")
    public static void guardsHoldTheLine(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        List<CreatureEntity> kin = new java.util.ArrayList<>();
        Tribe t = tribe(helper, kin);
        huts(helper, t, dev.primordia.core.tribe.HutKind.WATCH_POST);
        CreatureEntity guard = more(helper, t.id(), Roles.GUARD, new BlockPos(3, 1, 1));
        TribeRoles.recheck(server, TribeSavedData.get(server).get(t.id()).orElseThrow());
        t = TribeSavedData.get(server).get(t.id()).orElseThrow();
        helper.assertTrue(TribeRoles.roleOf(t, guard.getUUID()).equals(Roles.GUARD), "a guard: " + t.members());
        guard.setNoAi(true);
        guard.setYRot(0);
        guard.yBodyRot = 0; // looking south, along +z
        var front = foe(helper, 3.5, 3.5);
        float open = taken(guard, front);
        TribeRoles.setOrder(server, t, TribeOrder.HOLD);
        guard.yBodyRot = 0;
        float held = taken(guard, front);
        guard.yBodyRot = 180;
        float back = taken(guard, front);
        helper.assertTrue(held < open * 0.75f && back > held * 1.3f, "from the front " + held + ", from behind " + back + ", without the order " + open);
        front.setTarget(kin.get(0));
        dev.primordia.neoforge.tribe.KinFight.forTestsDraw(server, t);
        helper.assertTrue(front.getTarget() == guard, "the foe turns on the guard: " + front.getTarget());
        var one = dev.primordia.neoforge.tribe.KinFight.line(helper.getLevel(), t, guard.getUUID());
        helper.assertTrue(one.at().distanceTo(net.minecraft.world.phys.Vec3.atBottomCenterOf(dev.primordia.neoforge.tribe.Tribes.totemPos(t))) < 6, "the line stands before the Totem: " + one);
        front.discard();
        TribeSavedData.get(server).remove(t.id());
        helper.succeed();
    }

    private static float taken(CreatureEntity c, net.minecraft.world.entity.LivingEntity from) {
        c.invulnerableTime = 0;
        c.setHealth(c.getMaxHealth());
        c.hurt(from.damageSources().mobAttack(from), 4);
        return c.getMaxHealth() - c.getHealth();
    }

    /** A healer picks a fallen kin up, carries it to the Totem when the tribe has no Mender's Hut standing, and it stands again. */
    @GameTest(template = "floor", batch = "tribe_tools", timeoutTicks = 500)
    public static void healersCarryTheFallen(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        dev.primordia.neoforge.tribe.Healers.reset();
        List<CreatureEntity> kin = new java.util.ArrayList<>();
        Tribe t = tribe(helper, kin);
        huts(helper, t, dev.primordia.core.tribe.HutKind.MENDER);
        CreatureEntity healer = more(helper, t.id(), dev.primordia.core.job.JobCatalogue.HEALER, new BlockPos(2, 1, 4)), fallen = kin.get(0);
        TribeRoles.recheck(server, TribeSavedData.get(server).get(t.id()).orElseThrow());
        fallen.hurt(helper.getLevel().damageSources().generic(), 1000);
        fallen.invulnerableTime = 0;
        if (!fallen.isDowned()) fallen.hurt(helper.getLevel().damageSources().generic(), 1000);
        helper.assertTrue(fallen.isDowned() && fallen.isAlive(), "a kin falls");
        boolean[] carried = new boolean[1];
        helper.onEachTick(() -> carried[0] |= fallen.getVehicle() == healer);
        helper.succeedWhen(() -> {
            helper.assertTrue(carried[0], "The healer picks it up: at " + helper.relativeVec(healer.position()) + ", the fallen at " + helper.relativeVec(fallen.position()));
            helper.assertTrue(dev.primordia.neoforge.tribe.Healers.forTestsMending(fallen) && !fallen.isPassenger() && fallen.isDowned(), "and lays it down to mend");
            dev.primordia.neoforge.tribe.Healers.forTestsMended(fallen);
            helper.assertTrue(!fallen.isDowned() && Math.abs(fallen.getHealth() / fallen.getMaxHealth() - 0.2f) < 0.05f, "It stands again with a fifth of its health: " + fallen.getHealth());
            TribeSavedData.get(server).remove(t.id());
        });
    }

    /** A world saved while a healer carried someone: the healer takes the walk up again, and one that gets up by itself is let down. */
    @GameTest(template = "floor", batch = "tribe_tools", timeoutTicks = 300)
    public static void healersCarryOnAfterALoad(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        dev.primordia.neoforge.tribe.Healers.reset();
        List<CreatureEntity> kin = new java.util.ArrayList<>();
        Tribe t = tribe(helper, kin);
        huts(helper, t, dev.primordia.core.tribe.HutKind.MENDER);
        CreatureEntity healer = more(helper, t.id(), dev.primordia.core.job.JobCatalogue.HEALER, new BlockPos(2, 1, 4)), fallen = kin.get(0);
        TribeRoles.recheck(server, TribeSavedData.get(server).get(t.id()).orElseThrow());
        for (int i = 0; i < 2 && !fallen.isDowned(); i++) {
            fallen.invulnerableTime = 0;
            fallen.hurt(helper.getLevel().damageSources().generic(), 1000);
        }
        helper.assertTrue(fallen.isDowned() && fallen.startRiding(healer, true), "on the healer's back, with nothing remembered");
        fallen.getUp(0.2f);
        helper.assertTrue(!fallen.isPassenger(), "one that gets up is let down");
        fallen.invulnerableTime = 0;
        fallen.hurt(helper.getLevel().damageSources().generic(), 1000);
        helper.assertTrue(fallen.isDowned() && fallen.startRiding(healer, true), "and down again");
        helper.succeedWhen(() -> {
            helper.assertTrue(dev.primordia.neoforge.tribe.Healers.forTestsMending(fallen) && !fallen.isPassenger(), "The healer carries on and lays it down");
            TribeSavedData.get(server).remove(t.id());
        });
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
