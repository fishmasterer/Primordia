package dev.primordia.neoforge.client;

import com.mojang.logging.LogUtils;
import dev.primordia.core.civ.CityPlan;
import dev.primordia.core.civ.TownBuilding;
import dev.primordia.core.claim.Claimant;
import dev.primordia.core.progress.Diet;
import dev.primordia.core.progress.DnaRewards;
import dev.primordia.core.stage.Stage;
import dev.primordia.core.progress.StageGoals;
import dev.primordia.core.tribe.ChiefCopy;
import dev.primordia.core.tribe.Tribe;
import dev.primordia.core.tribe.TribeRules;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.Crews;
import dev.primordia.neoforge.civ.TownHallBlockEntity;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.civ.Towns;
import dev.primordia.neoforge.claim.Claims;
import dev.primordia.neoforge.data.Evolution;
import dev.primordia.neoforge.data.EvolutionData;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.entity.NestBlock;
import dev.primordia.neoforge.entity.Presets;
import dev.primordia.neoforge.ownership.OwnershipData;
import dev.primordia.neoforge.stage.Stages;
import dev.primordia.neoforge.tribe.TribeRoles;
import dev.primordia.neoforge.tribe.TribeSavedData;
import dev.primordia.neoforge.tribe.Tribes;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import org.slf4j.Logger;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * {@code -Pshots=people}: a town with six friends and full Houses, then its people's screens: People, Work and the
 * Nest from the Hall, the order wheel, and the friends' name tags. Development only.
 */
final class PeopleShots {
    private PeopleShots() {}

    private static final Logger LOG = LogUtils.getLogger();
    private static final List<String> NAMES = List.of("Mossy", "Thorn", "Bramble", "Loam", "Rill", "Pip");
    private static final int STEP = 25;
    private static BlockPos hall;

    /** Runs the scene; true once it is over. */
    static boolean run(Minecraft mc, int tick) {
        MinecraftServer server = mc.getSingleplayerServer();
        if (server == null) return false;
        UUID me = mc.player.getUUID();
        mc.getToasts().clear();
        if (tick == 20) server.execute(() -> {
            try { town(server.getPlayerList().getPlayer(me)); }
            catch (RuntimeException e) { LOG.error("Shots: no town", e); }
        });
        int from = 160, n = (tick - from) / STEP;
        if (tick < from || (tick - from) % STEP != 0) return false;
        if (n > 0) DevShots.shot(mc, "people-" + String.format("%02d", n));
        switch (n) {
            case 0 -> mc.setScreen(null); // the name tags over the friends
            case 1 -> server.execute(() -> {
                ServerPlayer p = server.getPlayerList().getPlayer(me);
                p.teleportTo(p.serverLevel(), hall.getX() + 0.5, hall.getY(), hall.getZ() + 2.5, 180, 8);
                if (p.serverLevel().getBlockEntity(hall) instanceof TownHallBlockEntity be) Towns.openScreen(p, be);
            });
            case 2 -> TownTabs.go(dev.primordia.neoforge.civ.HallDoors.CITIZENS);
            case 3 -> life(mc, t -> t.pressNth(2)); // another friend
            case 4 -> press(mc, "town_life.move"); // where it could live
            case 5 -> press(mc, "tribe_camp.cancel");
            case 6 -> life(mc, TownLifeScreen::visitFirst); // a House's people
            case 7 -> press(mc, "town_life.swap");
            case 8 -> TownTabs.go(dev.primordia.neoforge.civ.HallDoors.JOBS);
            case 9 -> { life(mc, t -> t.pressNth(2)); press(mc, "town_life.more"); }
            case 10 -> { press(mc, "crews.change"); press(mc, "crews.choose"); } // who could lead it
            case 11 -> TownTabs.go(dev.primordia.neoforge.civ.HallDoors.NEST);
            case 12 -> mc.setScreen(new TownWheelScreen());
            case 13 -> { if (mc.screen instanceof TownWheelScreen w) { w.padAim(0.9f, -0.5f); w.padAim(0, 0); w.padAim(0, -1); } }
            case 14 -> server.execute(() -> { // the name tags close by, once the first toasts are gone
                ServerPlayer p = server.getPlayerList().getPlayer(me);
                int i = 0;
                for (var m : TribeSavedData.get(server).all().iterator().next().members())
                    if (!m.kin() && i < 3 && p.serverLevel().getEntity(m.id()) instanceof CreatureEntity c) {
                        c.setNoAi(true);
                        c.teleportTo(p.getX() - 3 + 3 * i++, p.getY(), p.getZ() + 5);
                    }
                p.teleportTo(p.serverLevel(), p.getX(), p.getY(), p.getZ(), 0, 0);
            });
            case 15 -> mc.setScreen(null);
            case 16 -> server.execute(() -> {
                ServerPlayer p = server.getPlayerList().getPlayer(me);
                p.teleportTo(p.serverLevel(), hall.getX() + 0.5, hall.getY(), hall.getZ() + 2.5, 180, 8);
                if (p.serverLevel().getBlockEntity(hall) instanceof TownHallBlockEntity be) Towns.openScreen(p, be);
            });
            case 17 -> { size(mc, 960, 720); TownTabs.go(dev.primordia.neoforge.civ.HallDoors.CITIZENS); } // the same in the smallest window
            case 18 -> life(mc, TownLifeScreen::visitFirst);
            case 19 -> press(mc, "town.page.jobs");
            case 20 -> press(mc, "town_life.more");
            case 21 -> press(mc, "town.page.tribe");
            case 22 -> size(mc, 1280, 720);
            default -> { }
        }
        return n >= 24;
    }

    private static void life(Minecraft mc, java.util.function.Consumer<TownLifeScreen> does) {
        if (mc.screen instanceof TownLifeScreen t) does.accept(t);
    }

    private static void size(Minecraft mc, int w, int h) {
        mc.getWindow().setWindowed(w, h);
        mc.options.guiScale().set(3);
        mc.resizeDisplay();
    }

    /** Presses the button that says {@code primordia.ui.<key>}. */
    private static void press(Minecraft mc, String key) {
        String says = net.minecraft.network.chat.Component.translatable("primordia.ui." + key).getString();
        MeetShots.press(mc, says);
    }

    /** The hall of the town {@link #town} founded. */
    static BlockPos hall() {
        return hall;
    }

    static void town(ServerPlayer p) {
        ServerLevel level = p.serverLevel();
        MinecraftServer server = p.server;
        level.setDayTime(3000);
        BlockPos at = p.blockPosition();
        for (BlockPos b : BlockPos.betweenClosed(at.offset(-12, -1, -12), at.offset(12, -1, 12))) level.setBlock(b, Blocks.GRASS_BLOCK.defaultBlockState(), 2);
        NestBlock.hatch(p);
        EvolutionData d = Evolution.get(p).addDna(DnaRewards.nextLevelDna(DnaRewards.MAX_LEVEL - 1));
        Evolution.set(p, d.withGoals(d.goals().withApexDealt()));
        Stages.checkCreatureGoal(p);
        Stages.enter(p, Stage.TRIBE);
        BlockPos totem = at.offset(4, 0, -8);
        String dim = level.dimension().location().toString();
        Tribe t = Tribe.found(UUID.randomUUID(), p.getUUID(), "Fernhollow", new Tribe.Totem(dim, totem.getX(), totem.getY(), totem.getZ()),
                new ChiefCopy(null, Diet.OMNIVORE, Set.of(), StageGoals.Style.KINDRED), 0, 0, 0);
        TribeSavedData.get(server).put(t);
        level.setBlockAndUpdate(totem.below(), Primordia.NEST.get().defaultBlockState());
        if (level.getBlockEntity(totem.below()) instanceof dev.primordia.neoforge.entity.NestBlockEntity nest) nest.claim(p);
        level.setBlockAndUpdate(totem, Primordia.TOTEM.get().defaultBlockState().setValue(dev.primordia.neoforge.tribe.TotemBlock.CARVED, true));
        if (level.getBlockEntity(totem) instanceof dev.primordia.neoforge.tribe.TotemBlockEntity be) be.setTribe(t.id());
        OwnershipData.get(server).putSettlement(new dev.primordia.core.ownership.Settlement(t.id(), t.name(), t.id(), Optional.of(p.getUUID()), dim, totem.getX(), totem.getY(), totem.getZ()));
        Claimant land = new Claimant(Claimant.SETTLEMENT, t.id());
        for (var c : TribeRules.claimChunks(dim, totem.getX(), totem.getZ(), 2)) Claims.claim(server, c, land, 0, p.getUUID());
        Stages.completeCurrent(p);

        List<String> bodies = List.copyOf(Presets.ALL.keySet());
        for (int i = 0; i < NAMES.size(); i++) {
            CreatureEntity c = Primordia.CREATURE.get().create(level);
            c.setGenome(Presets.ALL.get(bodies.get(i * 3 % bodies.size())).apply(p.getUUID()));
            c.moveTo(at.getX() - 5 + 2 * i, at.getY(), at.getZ() - 5);
            level.addFreshEntity(c);
            c.tame(p);
            c.setGivenName(NAMES.get(i));
            if (!Tribes.adopt(p, c)) LOG.warn("Shots: {} didn't join", NAMES.get(i));
        }
        hall = at.offset(-6, 0, -9);
        level.setBlockAndUpdate(hall, Primordia.TOWN_HALL.get().defaultBlockState());
        TownHallBlockEntity be = (TownHallBlockEntity) level.getBlockEntity(hall);
        be.setPlacer(p.getUUID());
        if (Towns.found(p, be, "Fernhollow").isEmpty()) LOG.warn("Shots: no town: {}", Towns.foundingRefusal(p, be));
        Tribes.storeFood(server, t.id(), 500);
        var plots = CityPlan.plots(2);
        for (int i = 0; i < 5; i++) {
            CityPlan.Plot plot = plots.get(i);
            TownSavedData.get(server).addBuilding(t.id(), new TownBuilding.Placed(TownBuilding.HOUSE, plot, UUID.randomUUID(), true));
            for (int k = 0; k < (i == 4 ? 1 : 4); k++) Tribes.moveIn(server, t.id(), plot.key(), at.offset(-8 + 2 * i, 0, 6 + k));
        }
        TownSavedData.get(server).addBuilding(t.id(), new TownBuilding.Placed(TownBuilding.HOUSE, plots.get(5), UUID.randomUUID(), true));
        TownSavedData.get(server).addBuilding(t.id(), new TownBuilding.Placed(TownBuilding.GARDEN, plots.get(6), UUID.randomUUID(), true));
        Tribe now = TribeSavedData.get(server).get(t.id()).orElseThrow();
        TownSavedData.get(server).addBuilding(t.id(), new TownBuilding.Placed(TownBuilding.WORKS, plots.get(7), UUID.randomUUID(), true));
        var friends = now.members().stream().filter(m -> !m.kin()).toList();
        TribeRoles.setLeader(p, t.id(), "crew/builder", friends.get(0).id());
        dev.primordia.neoforge.civ.Homes.move(server, t.id(), friends.get(0).id(), plots.get(4).key());
        LOG.info("Shots: {} members, homes {}", now.population(), Crews.view(server, TribeSavedData.get(server).get(t.id()).orElseThrow()).homes());
        p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Primordia.BONE_WHISTLE.get()));
        p.teleportTo(level, at.getX() + 0.5, at.getY(), at.getZ() - 0.5, 180, 8);
    }
}
