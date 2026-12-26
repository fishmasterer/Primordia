package dev.primordia.neoforge.civ;

import dev.primordia.core.civ.CityPlan;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.TownDress;
import dev.primordia.core.civ.WardPlan;
import dev.primordia.core.civ.rival.MarketRules;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.claim.Claimant;
import dev.primordia.core.job.DayRoutine;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.civ.rival.RivalCityData;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.neoforge.tribe.TownJobs;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import dev.primordia.neoforge.work.WorkData;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Container;
import net.minecraft.world.Containers;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.StandingSignBlock;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * What a complete ward does ({@link WardPlan#complete}). The first time it is complete it gets a name and a sign by its front.
 * Homes help their families settle sooner, Trade has market days, Craft spares the Works a hand each, Leisure puts on a show at
 * dusk, Arms keeps more guard posts, and Green draws visitors as a landmark does.
 */
public final class WardLife {
    private WardLife() {}

    /** How near the front of a ward the show can be watched from, and how long it runs. */
    public static final int WATCH = 16, SHOW_TICKS = 1200;

    /** town → the day of its last show, negative until it has ended. */
    private static final ServerScoped<Map<UUID, Long>> SHOWS = ServerScoped.of(HashMap::new); // memory-only: a restart during the show ends it

    public static List<CityPlan.Plot> helping(MinecraftServer server, UUID town, WardPlan.Purpose purpose) {
        WardPlan w = TownWards.of(server, town);
        return w.wards().isEmpty() ? List.of() : w.helping(purpose, TownSavedData.get(server).buildings(town));
    }

    /** How many days fewer a family on this plot needs for its next step. */
    static int sooner(MinecraftServer server, Town t, CityPlan.Plot plot) {
        return TownWards.of(server, t.id()).helped(plot, WardPlan.Purpose.HOMES, TownSavedData.get(server).buildings(t.id())) ? WardPlan.FAMILY_DAYS : 0;
    }

    /** "Fern Row". */
    public static Component name(CityPlan.Plot key, WardPlan.Purpose purpose) {
        return Component.translatable("primordia.ui.planner.name." + purpose.id, Component.translatable("primordia.ui.people.house." + WardPlan.word(key)));
    }

    /** The middle of a ward, at the Hall's height. */
    public static BlockPos middle(Town t, CityPlan.Plot key) {
        int[] min = key.wardMin();
        return Towns.hallOf(t).offset(min[0] + CityPlan.PLOT, 0, min[1] + CityPlan.PLOT);
    }

    // ---- its name and sign ----------------------------------------------------------------------------------------------

    static void tick(MinecraftServer server, Town t) {
        WardPlan wards = TownWards.of(server, t.id());
        for (var e : wards.wards().entrySet()) {
            if (e.getValue().named() || !wards.complete(e.getKey(), TownSavedData.get(server).buildings(t.id()))) continue;
            TownWards.set(server, t.id(), TownWards.of(server, t.id()).with(e.getKey(), e.getValue().withName()));
            sign(server, t, e.getKey(), e.getValue().purpose());
            Notify.newsAll(server, RivalCities.members(server, t), Notify.Tone.NEWS, "civ.wards.complete", name(e.getKey(), e.getValue().purpose()),
                    Component.translatable("primordia.ui.planner.gives." + e.getValue().purpose().id));
        }
        show(server, t);
    }

    /** The places by the front of a ward, the middle first, where the ground is loaded, open and at the ward's own height. */
    private static List<BlockPos> front(ServerLevel level, Town t, CityPlan.Plot key) {
        BlockPos hall = Towns.hallOf(t);
        int side = CityPlan.PLOT * 2, y = TownSavedData.get(level.getServer()).buildings(t.id()).stream().filter(b -> b.plots().contains(key)).findFirst()
                .flatMap(b -> WorkData.get(level.getServer()).board().get(b.order())).map(o -> o.y()).orElse(hall.getY());
        int[] min = key.wardMin(), f = key.wardFront().orElseThrow();
        List<BlockPos> out = new ArrayList<>();
        for (int i = 0; i < side; i++) {
            int along = side / 2 + (i % 2 == 0 ? i / 2 : -(i + 1) / 2); // out from the middle, one side and then the other
            int dx = f[0] == 0 ? min[0] + along : f[0] > 0 ? min[0] + side : min[0] - 1;
            int dz = f[0] != 0 ? min[1] + along : f[1] > 0 ? min[1] + side : min[1] - 1;
            BlockPos at = hall.offset(dx, 0, dz);
            if (!level.hasChunkAt(at)) continue;
            BlockPos top = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, at);
            if (Math.abs(top.getY() - y) <= 2) out.add(top);
        }
        return out;
    }

    private static Optional<BlockPos> signed(ServerLevel level, Town t, CityPlan.Plot key, Component name) {
        // A sign counts as the top of the land, so look under it as well.
        return front(level, t, key).stream().flatMap(p -> java.util.stream.Stream.of(p, p.below())).filter(p -> level.getBlockEntity(p) instanceof SignBlockEntity s && s.getFrontText().getMessage(1, false).equals(name)).findFirst();
    }

    private static void sign(MinecraftServer server, Town t, CityPlan.Plot key, WardPlan.Purpose purpose) {
        ServerLevel level = Towns.levelOf(server, t);
        if (level == null) return;
        Component name = name(key, purpose);
        if (signed(level, t, key, name).isPresent()) return;
        int[] f = key.wardFront().orElseThrow();
        BlockState sign = Blocks.OAK_SIGN.defaultBlockState().setValue(StandingSignBlock.ROTATION, f[1] > 0 ? 0 : f[0] < 0 ? 4 : f[1] < 0 ? 8 : 12);
        BlockPos hall = Towns.hallOf(t);
        Claimant land = new Claimant(Claimant.SETTLEMENT, t.id());
        Set<Long> lamps = new HashSet<>(); // the citizens' lamps and trees keep their places
        for (TownDress.Ornament o : TownDressLayer.ornamentsOf(TownBuildings.palette(server, t, level, hall), TownDressLayer.looks(level, t, hall), Towns.size(server, t)).now())
            lamps.add(BlockPos.asLong(hall.getX() + o.x(), 0, hall.getZ() + o.z()));
        for (BlockPos p : front(level, t, key)) {
            if (lamps.contains(BlockPos.asLong(p.getX(), 0, p.getZ())) || !level.getBlockState(p).isAir() || !sign.canSurvive(level, p) || !TownDressLayer.ours(server, level, p, land)) continue;
            level.setBlockAndUpdate(p, sign);
            if (level.getBlockEntity(p) instanceof SignBlockEntity s) {
                s.updateText(x -> x.setMessage(1, name), true);
                s.updateText(x -> x.setMessage(1, name), false);
                s.setWaxed(true);
            }
            return;
        }
    }

    /** Takes a ward's sign away when it becomes something else. */
    static void unsign(MinecraftServer server, Town t, WardPlan wards, CityPlan.Plot in) {
        Optional<CityPlan.Plot> key = WardPlan.key(in);
        Optional<WardPlan.Ward> w = wards.at(in).filter(WardPlan.Ward::named);
        ServerLevel level = Towns.levelOf(server, t);
        if (w.isPresent() && level != null) signed(level, t, key.get(), name(key.get(), w.get().purpose())).ifPresent(p -> level.removeBlock(p, false));
    }

    // ---- market days ----------------------------------------------------------------------------------------------------

    /** Every third day a Trade ward has a market: a city the town knows brings some of its own good. */
    static void dawn(MinecraftServer server, Town t) {
        long day = WorldClock.day(server);
        if (day % WardPlan.MARKET_DAYS != 0) return;
        ServerLevel level = Towns.levelOf(server, t);
        BlockPos hall = Towns.hallOf(t);
        if (level == null || !level.hasChunkAt(hall)) return;
        RivalCityData data = RivalCityData.get(server);
        List<RivalCity> sellers = data.atlas(t.id()).stream().map(data::get).flatMap(Optional::stream)
                .filter(c -> data.existing(c.id(), t.id()).filter(s -> s.met()).isPresent() && FamilyMarket.price(server, c, t).isPresent() && !c.speciality().isEmpty()).toList();
        if (sellers.isEmpty()) return;
        int nth = (int) (day / WardPlan.MARKET_DAYS);
        for (CityPlan.Plot key : helping(server, t.id(), WardPlan.Purpose.TRADE)) {
            RivalCity c = sellers.get(Math.floorMod(nth++, sellers.size()));
            Item item = BuiltInRegistries.ITEM.get(ResourceLocation.parse(c.speciality()));
            if (item == Items.AIR) continue;
            ItemStack goods = new ItemStack(item, MarketRules.lotSize(c.speciality()));
            Notify.newsAll(server, RivalCities.members(server, t), Notify.Tone.NEWS, "civ.wards.market", name(key, WardPlan.Purpose.TRADE), c.name(), goods.getCount(), goods.getHoverName());
            Optional<Container> chest = TownJobs.chest(level, hall).map(p -> (Container) level.getBlockEntity(p));
            ItemStack left = chest.map(b -> HopperBlockEntity.addItem(null, b, goods, Direction.UP)).orElse(goods);
            if (!left.isEmpty()) Containers.dropItemStack(level, hall.getX() + 0.5, hall.getY() + 1.2, hall.getZ() + 0.5, left);
        }
    }

    // ---- the show ----------------------------------------------------------------------------------------------------------

    /** Leisure wards put on a show as dusk falls; whoever is there at the end gets Cheer. */
    private static void show(MinecraftServer server, Town t) {
        int time = DayRoutine.time(WorldClock.dayTime(server)), into = time - DayRoutine.DUSK_FROM;
        long day = WorldClock.day(server) + 1; // from 1, so that its negative is another number
        long last = SHOWS.get().getOrDefault(t.id(), 0L);
        if (into < 0 || last == day || last != -day && into >= SHOW_TICKS / 4) return;
        ServerLevel level = Towns.levelOf(server, t);
        List<CityPlan.Plot> wards = helping(server, t.id(), WardPlan.Purpose.LEISURE);
        if (level == null || wards.isEmpty()) return;
        boolean starts = last != -day, ends = into >= SHOW_TICKS;
        SHOWS.get().put(t.id(), ends ? day : -day);
        for (CityPlan.Plot key : wards) {
            Optional<BlockPos> at = front(level, t, key).stream().findFirst();
            if (at.isEmpty()) continue;
            BlockPos p = at.get();
            level.sendParticles(ParticleTypes.NOTE, p.getX() + 0.5, p.getY() + 2, p.getZ() + 0.5, 12, 3, 1, 3, 1);
            level.playSound(null, p, PrimordiaSounds.FESTIVAL_CHIME.get(), SoundSource.BLOCKS, 1.2f, starts ? 1f : 1.2f);
            if (starts) Notify.newsAll(server, RivalCities.members(server, t), Notify.Tone.NEWS, "civ.wards.show", name(key, WardPlan.Purpose.LEISURE));
            if (ends) Cheer.dropForMembers(level, t, p, WardPlan.SHOW, WATCH);
        }
    }
}
