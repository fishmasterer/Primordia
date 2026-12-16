package dev.primordia.neoforge.test;

import dev.primordia.core.ownership.Owner;
import dev.primordia.core.progress.Diet;
import dev.primordia.core.progress.StageGoals;
import dev.primordia.core.sim.Roles;
import dev.primordia.core.tribe.ChiefCopy;
import dev.primordia.core.tribe.Tribe;
import dev.primordia.core.tribe.TribeLifeRules;
import dev.primordia.core.tribe.TribeMember;
import dev.primordia.core.tribe.TribeRules;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.entity.Presets;
import dev.primordia.neoforge.ownership.Ownership;
import dev.primordia.neoforge.tribe.TribeSavedData;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** Tribe camp life in the world: the dusk gathering at the hearth. */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class TribeLifeGameTests {
    private TribeLifeGameTests() {}

    /** At dusk the tribe walks to the campfire by its Totem, lights it and stands in a ring round it. */
    @GameTest(template = "floor", batch = "tribe_life", timeoutTicks = 400)
    public static void tribeGathersAtTheFireAtDusk(GameTestHelper helper) {
        var level = helper.getLevel();
        for (int x = 0; x < 7; x++) for (int y = 1; y < 4; y++) for (int z = 0; z < 7; z++) helper.setBlock(new BlockPos(x, y, z), Blocks.AIR);
        BlockPos fire = new BlockPos(3, 1, 3);
        helper.setBlock(fire, Blocks.CAMPFIRE.defaultBlockState().setValue(CampfireBlock.LIT, false));
        // Members answer their chief and sit while no chief is around, so the chief is here.
        ServerPlayer chief = helper.makeMockServerPlayerInLevel();
        BlockPos totem = helper.absolutePos(new BlockPos(0, 1, 0));
        UUID id = UUID.randomUUID();
        List<TribeMember> members = new ArrayList<>();
        List<CreatureEntity> kin = new ArrayList<>();
        int[][] start = {{0, 0}, {6, 0}, {0, 6}};
        for (int i = 0; i < start.length; i++) {
            CreatureEntity c = helper.spawn(Primordia.CREATURE.get(), new BlockPos(start[i][0], 1, start[i][1]));
            c.setGenome(Presets.ALL.get("starter").apply(chief.getUUID()));
            Ownership.assign(c, Owner.settlement(id));
            members.add(new TribeMember(c.getUUID(), TribeMember.Kind.KIN, Roles.IDLE, i + 1));
            kin.add(c);
        }
        Tribe t = new Tribe(id, chief.getUUID(), "Life Tribe", new Tribe.Totem(level.dimension().location().toString(), totem.getX(), totem.getY(), totem.getZ()),
                new ChiefCopy(null, Diet.HERBIVORE, Set.of(), StageGoals.Style.KINDRED), 0, members, 0, 0, 0, TribeRules.FREE_KIN, Long.MAX_VALUE, 0, 0, start.length);
        TribeSavedData.get(level.getServer()).put(t);
        long was = level.getDayTime();
        level.setDayTime(was - Math.floorMod(was, 24_000L) + 12_000); // sunset
        Vec3 centre = Vec3.atBottomCenterOf(helper.absolutePos(fire));
        double r = TribeLifeRules.ringRadius(start.length);
        helper.succeedWhen(() -> {
            helper.assertTrue(helper.getBlockState(fire).getValue(CampfireBlock.LIT), "The first to arrive lit the campfire");
            for (CreatureEntity c : kin) {
                double d = Math.hypot(c.getX() - centre.x, c.getZ() - centre.z);
                helper.assertTrue(Math.abs(d - r) < 1.6, "In the ring round the fire: " + String.format("%.2f", d) + " from it, ring " + r);
            }
            level.setDayTime(was);
            TribeSavedData.get(level.getServer()).remove(id);
        });
    }
}
