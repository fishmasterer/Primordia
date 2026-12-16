package dev.primordia.neoforge.test;

import dev.primordia.core.ownership.Owner;
import dev.primordia.core.progress.Diet;
import dev.primordia.core.progress.StageGoals;
import dev.primordia.core.sim.Roles;
import dev.primordia.core.tribe.ChiefCopy;
import dev.primordia.core.tribe.Tribe;
import dev.primordia.core.tribe.TribeMember;
import dev.primordia.core.tribe.TribeOrder;
import dev.primordia.core.tribe.TribeRules;
import dev.primordia.core.work.Job;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.entity.Presets;
import dev.primordia.neoforge.ownership.Ownership;
import dev.primordia.neoforge.tribe.TribeRoles;
import dev.primordia.neoforge.tribe.TribeSavedData;
import dev.primordia.neoforge.tribe.TribeWorkData;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** Tribe roles, skills, gatherers, hunters and Bone Whistle orders (Tribe stage, roles and orders). */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class TribeWorkGameTests {
    private TribeWorkGameTests() {}

    private static final BlockPos TOTEM = new BlockPos(1, 1, 1);

    /** A tribe record with {@code n} kin standing near the Totem spot; no Totem block or land needed. */
    private static Tribe tribe(GameTestHelper helper, UUID chief, Diet diet, int n, List<CreatureEntity> out) {
        clear(helper);
        BlockPos at = helper.absolutePos(TOTEM);
        UUID id = UUID.randomUUID();
        List<TribeMember> members = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            CreatureEntity c = helper.spawn(Primordia.CREATURE.get(), new BlockPos(2 + i, 1, 2));
            c.setGenome(Presets.ALL.get("starter").apply(chief));
            Ownership.assign(c, Owner.settlement(id));
            members.add(new TribeMember(c.getUUID(), TribeMember.Kind.KIN, Roles.IDLE, i + 1));
            out.add(c);
        }
        Tribe t = new Tribe(id, chief, "Work Tribe", new Tribe.Totem(helper.getLevel().dimension().location().toString(), at.getX(), at.getY(), at.getZ()),
                new ChiefCopy(null, diet, Set.of(), StageGoals.Style.KINDRED), 0, members, 0, 0, 0, TribeRules.FREE_KIN, Long.MAX_VALUE, 0, 0, n);
        TribeSavedData.get(helper.getLevel().getServer()).put(t);
        return t;
    }

    /** The floor template has blocks above y 0 in places; tests stand on a clear floor. */
    private static void clear(GameTestHelper helper) {
        for (int x = 0; x < 8; x++) for (int y = 1; y < 4; y++) for (int z = 0; z < 8; z++)
            if (!helper.getBlockState(new BlockPos(x, y, z)).is(Blocks.WHEAT) && !helper.getBlockState(new BlockPos(x, y, z)).is(Blocks.FARMLAND))
                helper.setBlock(new BlockPos(x, y, z), Blocks.AIR);
    }

    private static void cleanUp(GameTestHelper helper, Tribe t) {
        TribeSavedData.get(helper.getLevel().getServer()).remove(t.id());
    }

    private static void targets(GameTestHelper helper, Tribe t, String role, int n) {
        TribeWorkData d = TribeWorkData.get(helper.getLevel().getServer());
        var w = d.of(t);
        for (String r : List.of(Roles.GATHERER, Roles.BUILDER, Roles.HUNTER, Roles.GUARD, Roles.TRADER)) w = w.withTarget(r, 0);
        d.put(w.withTarget(role, n));
    }

    private static String role(GameTestHelper helper, Tribe t, CreatureEntity c) {
        return TribeRoles.roleOf(TribeSavedData.get(helper.getLevel().getServer()).get(t.id()).orElseThrow(), c.getUUID());
    }

    @GameTest(template = "floor", batch = "tribe_work")
    public static void rolesFollowTargetsAndLocks(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        List<CreatureEntity> kin = new ArrayList<>();
        Tribe t = tribe(helper, UUID.randomUUID(), Diet.HERBIVORE, 2, kin);
        targets(helper, t, Roles.BUILDER, 2);
        TribeRoles.recheck(server, t);
        helper.assertTrue(role(helper, t, kin.get(0)).equals(Roles.BUILDER) && role(helper, t, kin.get(1)).equals(Roles.BUILDER),
                "Both kin build, armless or not");
        helper.assertTrue(kin.get(0).work.job() == Job.BUILDER, "A builder gets the building job");

        targets(helper, t, Roles.GUARD, 2);
        TribeRoles.recheck(server, TribeSavedData.get(server).get(t.id()).orElseThrow());
        helper.assertTrue(role(helper, t, kin.get(0)).equals(Roles.IDLE), "Guards stay locked without a Watch Post");
        targets(helper, t, Roles.HUNTER, 1);
        TribeRoles.recheck(server, TribeSavedData.get(server).get(t.id()).orElseThrow());
        helper.assertTrue(role(helper, t, kin.get(0)).equals(Roles.IDLE), "A herbivore tribe can't hunt");

        var rows = TribeRoles.rows(server, t.id());
        helper.assertTrue(rows.size() == 5 && rows.stream().anyMatch(r -> r.role().equals(Roles.GUARD) && !r.unlocked() && !r.hint().isEmpty()),
                "The Roles tab shows five rows with lock hints");
        cleanUp(helper, t);
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "tribe_work")
    public static void whistleCyclesTribeOrders(GameTestHelper helper) {
        ServerPlayer chief = helper.makeMockServerPlayerInLevel();
        var server = helper.getLevel().getServer();
        List<CreatureEntity> kin = new ArrayList<>();
        Tribe t = tribe(helper, chief.getUUID(), Diet.OMNIVORE, 1, kin);
        targets(helper, t, Roles.BUILDER, 1);
        TribeRoles.recheck(server, t);
        helper.assertTrue(kin.get(0).work.job() == Job.BUILDER, "Working as a builder");
        helper.assertTrue(TribeRoles.cycleOrder(chief) && TribeRoles.order(server, t.id()) == TribeOrder.RALLY, "Work to Rally");
        helper.assertTrue(kin.get(0).work.job() == Job.NONE, "Jobs pause outside Work");
        helper.assertTrue(TribeRoles.cycleOrder(chief) && TribeRoles.order(server, t.id()) == TribeOrder.DEFEND, "Rally to Defend");
        helper.assertTrue(TribeRoles.cycleOrder(chief) && TribeRoles.order(server, t.id()) == TribeOrder.WORK, "Defend to Work");
        helper.assertTrue(kin.get(0).work.job() == Job.BUILDER, "Back to building");
        helper.assertTrue(TribeRoles.setTarget(chief, t.id(), Roles.GATHERER, 3), "The chief sets targets");
        ServerPlayer stranger = helper.makeMockServerPlayerInLevel();
        helper.assertFalse(TribeRoles.setTarget(stranger, t.id(), Roles.GATHERER, 0), "A stranger can't");
        cleanUp(helper, t);
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "tribe_work_field", timeoutTicks = 600)
    public static void gathererHarvestsAndReplants(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        clear(helper);
        BlockPos[] field = {new BlockPos(4, 1, 4), new BlockPos(5, 1, 4), new BlockPos(4, 1, 5)};
        for (BlockPos p : field) {
            helper.setBlock(p.below(), Blocks.FARMLAND);
            helper.setBlock(p, ((CropBlock) Blocks.WHEAT).getStateForAge(7));
        }
        List<CreatureEntity> kin = new ArrayList<>();
        // Members answer their chief and sit while no chief is around, so the chief is here.
        ServerPlayer chief = helper.makeMockServerPlayerInLevel();
        Tribe t = tribe(helper, chief.getUUID(), Diet.HERBIVORE, 1, kin);
        targets(helper, t, Roles.GATHERER, 1);
        TribeRoles.recheck(server, t);
        helper.succeedWhen(() -> {
            for (BlockPos p : field)
                helper.assertTrue(helper.getBlockState(p).is(Blocks.WHEAT) && !((CropBlock) Blocks.WHEAT).isMaxAge(helper.getBlockState(p)),
                        "Harvested and replanted at " + p + ": " + helper.getBlockState(p) + " below " + helper.getBlockState(p.below()) + " role " + role(helper, t, kin.get(0)) + " at " + kin.get(0).blockPosition() + " job " + kin.get(0).work.job());
            Tribe now = TribeSavedData.get(server).get(t.id()).orElseThrow();
            helper.assertTrue(now.food() > 0, "The harvest reached the Totem: " + now.food());
            cleanUp(helper, now);
        });
    }

    @GameTest(template = "floor", batch = "tribe_work_pen", timeoutTicks = 200)
    public static void hunterSkipsTheLastTwo(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        clear(helper);
        Cow a = helper.spawn(EntityType.COW, new BlockPos(5, 1, 5));
        Cow b = helper.spawn(EntityType.COW, new BlockPos(6, 1, 5));
        List<CreatureEntity> kin = new ArrayList<>();
        Tribe t = tribe(helper, helper.makeMockServerPlayerInLevel().getUUID(), Diet.CARNIVORE, 1, kin);
        targets(helper, t, Roles.HUNTER, 1);
        TribeRoles.recheck(server, t);
        helper.assertTrue(role(helper, t, kin.get(0)).equals(Roles.HUNTER), "A meat-eating tribe hunts");
        helper.runAfterDelay(120, () -> {
            helper.assertTrue(a.isAlive() && b.isAlive(), "The last two cows are left to breed: " + a.getLastDamageSource() + " / " + b.getLastDamageSource() + " " + a.getLastHurtByMob() + " " + b.getLastHurtByMob());
            helper.assertTrue(kin.get(0).getTarget() == null, "The hunter isn't after them");
            cleanUp(helper, t);
            helper.succeed();
        });
    }
}
