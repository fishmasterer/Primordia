package dev.primordia.neoforge.test;

import dev.primordia.core.ownership.Owner;
import dev.primordia.core.sim.Resource;
import dev.primordia.core.sim.SimGroup;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.entity.Presets;
import dev.primordia.neoforge.save.SaveFormats;
import dev.primordia.neoforge.save.Versioned;
import dev.primordia.neoforge.sim.GroupRegistry;
import dev.primordia.neoforge.sim.GroupSim;
import dev.primordia.neoforge.species.SpeciesRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;

/** In-game checks for off-screen groups: saving, the ledger, and showing members as entities. */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class GroupGameTests {
    private GroupGameTests() {}

    private static SimGroup group(GameTestHelper helper, int members) {
        var body = Presets.ALL.get("starter").apply(UUID.randomUUID());
        SpeciesRegistry.get(helper.getLevel().getServer()).ensureWild(body, "Test grazers");
        BlockPos home = helper.absolutePos(new BlockPos(2, 1, 2));
        // Not a rival, so the world's daily pass never absorbs it mid-test.
        return SimGroup.found(UUID.randomUUID(), "Test tribe", Owner.species(body.id()), body.id(),
                GroupSim.dimension(helper.getLevel()), home.getX(), home.getY(), home.getZ(), members,
                GroupRegistry.today(helper.getLevel().getServer()), false,
                // A fresh seed per group: a fixed seed gave side-by-side tests the same member ids, which clashed.
                new Random(UUID.randomUUID().getMostSignificantBits()));
    }

    /** Shown members of this group only: tests in the same batch run side by side and show their own groups. */
    private static List<CreatureEntity> shown(GameTestHelper helper, SimGroup g) {
        AABB box = new AABB(helper.absolutePos(BlockPos.ZERO)).inflate(16).expandTowards(0, 200, 0); // some may stand on what another test built here
        return helper.getLevel().getEntitiesOfClass(CreatureEntity.class, box,
                c -> c.isAlive() && GroupSim.memberOf(c).map(m -> g.member(m).isPresent()).orElse(false));
    }

    @GameTest(template = "floor", batch = "groups")
    public static void groupsSaveAndLoad(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        SimGroup g = group(helper, 3).withStock(group(helper, 0).stock().add(Resource.MATERIALS, 42));
        GroupRegistry reg = GroupRegistry.get(server);
        reg.put(g);
        CompoundTag saved = reg.save(new CompoundTag(), server.registryAccess());
        helper.assertTrue(saved.getInt(Versioned.TAG) == SaveFormats.GROUPS.current(), "Saves its version");
        GroupRegistry loaded = GroupRegistry.FACTORY.deserializer().apply(saved, server.registryAccess());
        helper.assertTrue(loaded.find(g.id()).map(g::equals).orElse(false), "A group round-trips: " + loaded.find(g.id()));
        reg.remove(g.id());
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "groups")
    public static void ledgerSpendsAllOrNothing(GameTestHelper helper) {
        GroupRegistry reg = GroupRegistry.get(helper.getLevel().getServer());
        SimGroup g = group(helper, 2);
        reg.put(g);
        reg.deposit(g.id(), Resource.MATERIALS, 30);
        helper.assertFalse(reg.withdraw(g.id(), Map.of(Resource.MATERIALS, 20L, Resource.WEALTH, 1L)), "Short on wealth: nothing spent");
        helper.assertTrue(reg.find(g.id()).orElseThrow().stock().amount(Resource.MATERIALS) == 30, "Materials untouched");
        helper.assertTrue(reg.withdraw(g.id(), Map.of(Resource.MATERIALS, 20L)), "Can pay");
        helper.assertTrue(reg.find(g.id()).orElseThrow().stock().amount(Resource.MATERIALS) == 10, "Paid");
        reg.remove(g.id());
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "groups", timeoutTicks = 100)
    public static void membersAreShownThenHiddenAndDeathsCount(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        GroupRegistry reg = GroupRegistry.get(server);
        SimGroup g = group(helper, GroupSim.DISPLAY_CAP + 2);
        reg.put(g);
        GroupSim.show(helper.getLevel(), g);
        helper.runAfterDelay(2, () -> {
            List<CreatureEntity> shown = shown(helper, g);
            helper.assertTrue(shown.size() == GroupSim.DISPLAY_CAP, "Only the display cap is shown: " + shown.size());
            helper.assertTrue(GroupSim.shownCount(g) == GroupSim.DISPLAY_CAP, "Tracked as shown");
            GroupSim.show(helper.getLevel(), reg.find(g.id()).orElseThrow());
            helper.assertTrue(shown(helper, g).size() == GroupSim.DISPLAY_CAP, "Showing again adds no duplicates");
            CreatureEntity victim = shown.get(0);
            UUID member = GroupSim.memberOf(victim).orElseThrow();
            victim.kill();
            helper.runAfterDelay(2, () -> {
                SimGroup after = reg.find(g.id()).orElseThrow();
                helper.assertTrue(after.member(member).isEmpty(), "A killed member leaves the record");
                helper.assertTrue(after.population() == g.population() - 1, "Population drops by one");
                GroupSim.hide(server, g.id());
                helper.runAfterDelay(2, () -> {
                    helper.assertTrue(shown.stream().allMatch(c -> c == victim || c.isRemoved()), "Hiding removes the entities");
                    helper.assertTrue(reg.find(g.id()).orElseThrow().population() == g.population() - 1,
                            "Hidden members stay in the record");
                    reg.remove(g.id());
                    helper.succeed();
                });
            });
        });
    }
}
