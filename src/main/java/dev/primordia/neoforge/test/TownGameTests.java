package dev.primordia.neoforge.test;

import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.TownFounding;
import dev.primordia.core.claim.ChunkRef;
import dev.primordia.core.claim.Claimant;
import dev.primordia.core.progress.Diet;
import dev.primordia.core.progress.DnaRewards;
import dev.primordia.core.progress.StageGoals;
import dev.primordia.core.stage.Stage;
import dev.primordia.core.tribe.ChiefCopy;
import dev.primordia.core.tribe.Tribe;
import dev.primordia.core.tribe.TribeRules;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.TownHallBlock;
import dev.primordia.neoforge.civ.TownHallBlockEntity;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.civ.Towns;
import dev.primordia.neoforge.claim.Claims;
import dev.primordia.neoforge.data.Evolution;
import dev.primordia.neoforge.data.EvolutionData;
import dev.primordia.neoforge.entity.NestBlock;
import dev.primordia.neoforge.ownership.OwnershipData;
import dev.primordia.neoforge.stage.Stages;
import dev.primordia.neoforge.tribe.TribeSavedData;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/** Founding a town at a Town Hall: the Tribe to Civilization step. */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class TownGameTests {
    private TownGameTests() {}

    private static final BlockPos TOTEM = new BlockPos(4, 1, 4), HALL = new BlockPos(2, 1, 2);

    /** A chief in the tribe stage with a tribe of {@code members} on its 5x5 land. The tribe stage is not finished yet. */
    private static Tribe chief(GameTestHelper helper, ServerPlayer p) {
        for (int x = 0; x < 7; x++) for (int y = 1; y < 4; y++) for (int z = 0; z < 7; z++) helper.setBlock(new BlockPos(x, y, z), Blocks.AIR);
        p.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
        p.moveTo(helper.absoluteVec(new Vec3(3, 1, 3)));
        NestBlock.hatch(p);
        EvolutionData d = Evolution.get(p).addDna(DnaRewards.nextLevelDna(DnaRewards.MAX_LEVEL - 1));
        Evolution.set(p, d.withGoals(d.goals().withApexDealt()));
        Stages.checkCreatureGoal(p);
        Stages.enter(p, Stage.TRIBE);

        var server = p.server;
        var dim = helper.getLevel().dimension();
        BlockPos totem = helper.absolutePos(TOTEM);
        // Other tests' claims can land near as the test grid shifts; free the town-sized land first.
        for (int dx = -64; dx <= 64; dx += 16) for (int dz = -64; dz <= 64; dz += 16) {
            BlockPos b = totem.offset(dx, 0, dz);
            Claims.ownerAt(server, dim, b).ifPresent(o -> Claims.unclaim(server, Claims.chunk(dim, b), o));
        }
        String dimId = dim.location().toString();
        Tribe t = Tribe.found(UUID.randomUUID(), p.getUUID(), "Oak Tribe", new Tribe.Totem(dimId, totem.getX(), totem.getY(), totem.getZ()),
                new ChiefCopy(null, Diet.OMNIVORE, Set.of(), StageGoals.Style.KINDRED), 0, 0, 0);
        t = new Tribe(t.id(), t.chief(), t.name(), t.totem(), t.copy(), t.food(), t.members(), t.dens(), t.larders(),
                TribeRules.HUTS_TO_GROW_CLAIM, t.freeHatched(), t.nextFreeHatch(), t.starvingDays(), t.foundedDay(), t.joinCounter());
        TribeSavedData.get(server).put(t);
        OwnershipData.get(server).putSettlement(new dev.primordia.core.ownership.Settlement(t.id(), t.name(), t.id(), Optional.of(p.getUUID()),
                dimId, totem.getX(), totem.getY(), totem.getZ()));
        Claimant land = new Claimant(Claimant.SETTLEMENT, t.id());
        for (ChunkRef c : TribeRules.claimChunks(dimId, totem.getX(), totem.getZ(), t.claimRadius())) Claims.claim(server, c, land, 0, p.getUUID());
        return t;
    }

    private static TownHallBlockEntity hall(GameTestHelper helper, ServerPlayer p) {
        helper.setBlock(HALL, Primordia.TOWN_HALL.get().defaultBlockState());
        TownHallBlockEntity h = (TownHallBlockEntity) helper.getBlockEntity(HALL);
        h.setPlacer(p.getUUID());
        return h;
    }

    private static void cleanUp(GameTestHelper helper, Tribe t) {
        var server = helper.getLevel().getServer();
        Claims.releaseAll(server, new Claimant(Claimant.SETTLEMENT, t.id()));
        TribeSavedData.get(server).remove(t.id());
        TownSavedData.get(server).remove(t.id());
    }

    @GameTest(template = "floor", batch = "town_found")
    public static void foundingATown(GameTestHelper helper) {
        ServerPlayer p = helper.makeMockServerPlayerInLevel();
        Tribe tribe = chief(helper, p);
        TownHallBlockEntity hall = hall(helper, p);

        helper.assertTrue(Towns.foundingRefusal(p, hall).equals(Optional.of(TownFounding.Refusal.GATE)), "Refused before the tribe stage is done");
        helper.assertTrue(Towns.found(p, hall, "Oakmere").isEmpty() && Stages.current(p).equals(Stage.TRIBE), "Nothing founded, still a tribe");

        Stages.completeCurrent(p); // what the tribe's town gate does once all rivals are won with 14 members
        helper.assertTrue(Stages.current(p).equals(Stage.TRIBE) && Towns.readyToFound(p), "Finishing the tribe stage only unlocks the town");
        helper.assertTrue(Towns.foundingRefusal(p, hall).isEmpty(), "Every rule met: " + Towns.foundingRefusal(p, hall));

        Optional<Town> founded = Towns.found(p, hall, "Oakmere");
        helper.assertTrue(founded.isPresent(), "Founded");
        Town town = founded.get();
        helper.assertTrue(Stages.current(p).equals(Stage.CIVILIZATION), "Now in the civilization stage: " + Stages.current(p));
        helper.assertTrue(town.id().equals(tribe.id()) && town.name().equals("Oakmere"), "The town is the tribe's settlement, renamed");
        helper.assertTrue(TribeSavedData.get(p.server).get(tribe.id()).isPresent() && dev.primordia.neoforge.tribe.Tribes.leadsTribe(p),
                "The tribe stays: its members are the citizens and keep working");
        helper.assertTrue(OwnershipData.get(p.server).settlement(tribe.id()).map(s -> s.name().equals("Oakmere")).orElse(false), "The settlement took the town's name");
        helper.assertTrue(helper.getBlockState(HALL).getValue(TownHallBlock.FOUNDED) && hall.town().filter(tribe.id()::equals).isPresent(), "The Hall is founded");

        BlockPos ring = helper.absolutePos(TOTEM).offset(3 * 16, 0, 0);
        helper.assertTrue(Claims.ownerAt(p.server, helper.getLevel().dimension(), ring)
                .filter(new Claimant(Claimant.SETTLEMENT, tribe.id())::equals).isPresent(), "The land grew to 7x7 chunks");
        helper.assertTrue(Towns.foundingRefusal(p, hall).isPresent() && Towns.found(p, hall, "Again").isEmpty(), "One town per tribe");
        cleanUp(helper, tribe);
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "town_found")
    public static void theHallMustStandOnTribeLand(GameTestHelper helper) {
        ServerPlayer p = helper.makeMockServerPlayerInLevel();
        Tribe tribe = chief(helper, p);
        Stages.completeCurrent(p);
        TownHallBlockEntity hall = hall(helper, p);
        Claims.unclaim(p.server, Claims.chunk(helper.getLevel().dimension(), hall.getBlockPos()), new Claimant(Claimant.SETTLEMENT, tribe.id()));
        helper.assertTrue(Towns.foundingRefusal(p, hall).equals(Optional.of(TownFounding.Refusal.OUTSIDE_LAND)), "Refused off tribe land");
        helper.assertTrue(Stages.current(p).equals(Stage.TRIBE), "Still a tribe");
        cleanUp(helper, tribe);
        helper.succeed();
    }
}
