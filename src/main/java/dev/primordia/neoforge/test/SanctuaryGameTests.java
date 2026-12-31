package dev.primordia.neoforge.test;

import dev.primordia.api.event.DeedEvent;
import dev.primordia.core.faction.Side;
import dev.primordia.core.galaxy.PlanetId;
import dev.primordia.core.galaxy.PlanetRecipe;
import dev.primordia.core.galaxy.TestPlanets;
import dev.primordia.core.voyage.Empire;
import dev.primordia.core.voyage.Outpost;
import dev.primordia.core.voyage.Sanctuary;
import dev.primordia.core.voyage.ShipPart;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.faction.Relations;
import dev.primordia.neoforge.money.Money;
import dev.primordia.neoforge.voyage.Climates;
import dev.primordia.neoforge.voyage.ColonyDesk;
import dev.primordia.neoforge.voyage.Deeds;
import dev.primordia.neoforge.voyage.EmpireRealms;
import dev.primordia.neoforge.voyage.Empires;
import dev.primordia.neoforge.voyage.Outposts;
import dev.primordia.neoforge.voyage.Sanctuaries;
import dev.primordia.neoforge.voyage.Sicknesses;
import dev.primordia.neoforge.voyage.Specimens;
import dev.primordia.neoforge.voyage.Voyage;
import dev.primordia.neoforge.worldgen.RuntimePlanets;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.frog.Frog;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

/** Sanctuary planets: declaring one, what counts, the first milestone, visitors, and who may harm what lives there. */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class SanctuaryGameTests {
    private SanctuaryGameTests() {}

    /** As in RuntimePlanetGameTests. */
    private static final int PATIENCE = 60000;
    private static final BlockPos OVER = new BlockPos(488, 140, 488);

    @GameTest(template = "floor", batch = "sanctuary", timeoutTicks = PATIENCE, skyAccess = true)
    public static void aLivingPlanetKeepsWhatIsBroughtToIt(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        PlanetRecipe recipe = TestPlanets.moon(new PlanetId("gametest-sanctuary" + helper.getLevel().getGameTime(), 0), 71);
        String id = recipe.id().dimension();
        ServerLevel level = RuntimePlanets.make(server, recipe);
        var r = new ShipToolsGameTests.Rig(helper, ShipToolsGameTests.dart(ShipPart.LIFT_BEAM).with(ShipPart.DEEP_HOLD));
        ServerPlayer stranger = TestPlayers.mock(helper);
        UUID town = r.town.id();
        Runnable clean = () -> {
            Sanctuaries.forTestsForget(server, town);
            Outposts.forTestsForget(server, town);
            r.cleanUp();
            Climates.forTestsForget(server, id);
            RuntimePlanets.drop(server, recipe.id());
        };
        BlockPos desk;
        Outpost own;
        try {
            List<EntityType<? extends Mob>> kinds = List.of(EntityType.PIG, EntityType.CHICKEN, EntityType.RABBIT, EntityType.OCELOT, EntityType.FROG);
            for (var k : kinds) helper.assertTrue(Specimens.forTestsTake(r.p, r.ship, r.spawn(k, 3, 2, 3)), "Aboard: " + k);
            r.flyTo(level, OVER);
            for (int x = -4; x <= 4; x++) for (int z = -4; z <= 4; z++) level.setBlockAndUpdate(OVER.offset(x, -10, z), Blocks.STONE.defaultBlockState());
            desk = r.p.blockPosition();
            own = Outpost.found(town, id, id, desk.getX(), desk.getY(), desk.getZ(), 0);
            Voyage.Data.get(server).putOutpost(own);

            // One set down before the planet is a sanctuary counts once it is one.
            helper.assertTrue(Specimens.forTestsSetDown(r.p, r.ship), "The frog goes down first");
            level.setChunkForced(OVER.getX() >> 4, OVER.getZ() >> 4, true);
        } catch (RuntimeException e) {
            clean.run();
            throw e;
        }
        // The planet's ground loads on other threads while test ticks race on.
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(level.getEntitiesOfClass(Frog.class, new AABB(OVER).inflate(16)).size() == 1, "The frog's chunk is not loaded yet")).thenExecute(() -> {
        try {
            Climates.forTestsLevel(server, id, 2);
            helper.assertTrue(!ColonyDesk.act(r.p, desk, "sanctuary", "") && !ColonyDesk.screen(r.p, own).contains("Sanctuary"), "Not before it is Living");
            Climates.forTestsLevel(server, id, 3);
            helper.assertTrue(ColonyDesk.screen(r.p, own).getCompound("Sanctuary").getString("No").isEmpty(), "Offered on a Living planet");
            helper.assertTrue(!Sicknesses.forTestsMayFallSick(server, id, town), "With every row full it never falls sick");
            Climates.forTestsSet(server, id, 50, 50, 2);
            helper.assertTrue(Climates.stage(server, id).ordinal() == 3 && Sicknesses.forTestsMayFallSick(server, id, town), "A colony world with a row short may");
            helper.assertTrue(ColonyDesk.act(r.p, desk, "sanctuary", ""), "Declared");
            helper.assertTrue(!Sicknesses.forTestsMayFallSick(server, id, town), "A sanctuary may not");
            helper.assertTrue(!ColonyDesk.act(r.p, desk, "sanctuary", ""), "Once");
            helper.assertTrue(species(server, town) == 1, "The frog counts: " + species(server, town));

            // A Warden or Scholar the town has met hears of the first milestone and comes to look.
            String empire = EmpireRealms.realms(server).keySet().stream().filter(e -> Empires.get(e).filter(x -> Sanctuary.CURIOUS.contains(x.trait())).isPresent()).findFirst().orElseThrow();
            Sanctuaries.forTestsMeet(r.p, town, empire);
            int before = Relations.get(server, Side.town(town), Empire.side(empire)).meter();
            for (int i = 0; i < 4; i++) helper.assertTrue(Specimens.forTestsSetDown(r.p, r.ship), "Another goes down");
            helper.assertTrue(species(server, town) == 5, "Five species: " + species(server, town));
            helper.assertTrue(Deeds.count(r.p, DeedEvent.SANCTUARY_SPECIES) == 5, "The badge counts them: " + Deeds.count(r.p, DeedEvent.SANCTUARY_SPECIES));
            int heard = Relations.get(server, Side.town(town), Empire.side(empire)).meter();
            helper.assertTrue(heard > before, "They think better of the town: " + before + " to " + heard);
            int fund = Money.fund(server, town);
            Sanctuaries.forTestsDawn(server, town);
            helper.assertTrue(Money.fund(server, town) == fund + Sanctuary.takings(5, 1), "Visitors pay: " + fund + " to " + Money.fund(server, town));

            // One of the planet's own, or one only moved about here, is nothing new.
            Mob cow = EntityType.COW.create(level);
            cow.moveTo(OVER.getX() + 0.5, OVER.getY() - 9, OVER.getZ() + 0.5);
            level.addFreshEntity(cow);
            helper.assertTrue(Specimens.forTestsTake(r.p, r.ship, cow) && Specimens.forTestsSetDown(r.p, r.ship) && species(server, town) == 5, "Lifted here, set down here");

            // Nature spares the last pair, a stranger may touch none, and the town may do as it likes.
            Mob pig = (Mob) level.getEntity(UUID.fromString(living(server, town, "minecraft:pig")));
            helper.assertTrue(!pig.hurt(level.damageSources().drown(), 2), "Nature spares the last pig");
            pig.invulnerableTime = 0;
            helper.assertTrue(!pig.hurt(level.damageSources().playerAttack(stranger), 2) && !Specimens.mayLift(stranger, r.ship, pig), "A stranger can't hurt or lift it");
            pig.setTarget(stranger);
            helper.assertTrue(pig.hurt(level.damageSources().playerAttack(stranger), 100) && pig.isAlive() && pig.getHealth() == 1 && pig.getTarget() == null,
                    "Unless it is after them, and even then the last pig lives: " + pig.getHealth());
            pig.setHealth(pig.getMaxHealth());
            pig.invulnerableTime = 0;
            helper.assertTrue(!pig.hurt(level.damageSources().playerAttack(stranger), 2), "Once it has let go, neither may they");
            helper.assertTrue(pig.hurt(level.damageSources().playerAttack(r.p), 2), "Its keepers can");
            List<String> posted = new ArrayList<>();
            Consumer<DeedEvent> listen = e -> { if (e.getDeed().equals(DeedEvent.SANCTUARY_SPECIES)) posted.add(e.getSubject()); };
            NeoForge.EVENT_BUS.addListener(DeedEvent.class, listen);
            int told = Sanctuaries.forTestsTold(server, town);
            helper.assertTrue(Specimens.forTestsTake(r.p, r.ship, pig) && species(server, town) == 4, "Lifted away, it is counted no more");
            helper.assertTrue(Specimens.forTestsSetDown(r.p, r.ship) && species(server, town) == 5, "And counts again when it is back");
            NeoForge.EVENT_BUS.unregister(listen);
            helper.assertTrue(posted.isEmpty() && told == 5 && Sanctuaries.forTestsTold(server, town) == 5, "With no news and no deed: " + posted + ", " + told);
            helper.assertTrue(Relations.get(server, Side.town(town), Empire.side(empire)).meter() == heard, "The milestone is told once");

            // A planet keeps twelve of a kind, and those past that are ordinary creatures.
            for (int i = 1; i < Sanctuary.ROOM_FOR_ONE + 1; i++) {
                Mob more = EntityType.PIG.create(level);
                more.moveTo(OVER.getX() + 0.5, OVER.getY() - 9, OVER.getZ() + 0.5);
                more.getPersistentData().putString(Sanctuaries.TAG, "");
                helper.assertTrue(Specimens.forTestsTake(r.p, r.ship, more) && Specimens.forTestsSetDown(r.p, r.ship), "Pig " + i);
                boolean kept = level.getEntity(more.getUUID()).getPersistentData().contains(Sanctuaries.TAG);
                helper.assertTrue(kept == (i < Sanctuary.ROOM_FOR_ONE), "Pig " + (i + 1) + " kept: " + kept);
            }

            helper.assertTrue(ColonyDesk.act(r.p, desk, "sanctuary_end", "") && Sanctuaries.of(server, town).isEmpty(), "Given up");
            helper.assertTrue(ColonyDesk.act(r.p, desk, "sanctuary", "") && species(server, town) == 5
                    && Relations.get(server, Side.town(town), Empire.side(empire)).meter() == heard, "Taken up again, it pays for no milestone twice");
            Outposts.forTestsForget(server, town);
            Sanctuaries.forTestsTick(server);
            helper.assertTrue(Sanctuaries.of(server, town).isEmpty(), "It ends with the town's last colony there");
        } finally {
            clean.run();
        }
        }).thenSucceed();
    }

    private static int species(MinecraftServer server, UUID town) {
        return Sanctuaries.of(server, town).map(Sanctuary::species).orElse(-1);
    }

    private static String living(MinecraftServer server, UUID town, String species) {
        return Sanctuaries.of(server, town).orElseThrow().living().entrySet().stream().filter(e -> e.getValue().species().equals(species)).findFirst().orElseThrow().getKey();
    }
}
