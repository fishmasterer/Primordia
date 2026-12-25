package dev.primordia.neoforge.civ.travel;

import dev.primordia.neoforge.util.Notify;

import com.mojang.serialization.MapCodec;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.road.RouteLine;
import dev.primordia.neoforge.civ.road.Roads;
import dev.primordia.core.civ.rival.RobberyRules;
import dev.primordia.core.civ.road.WaystationRules;
import dev.primordia.core.sim.Resource;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.Spire;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.civ.rival.RivalCityData;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.UUID;

/**
 * Waystations (trade-risk-design.md): a post a town pays 20 materials for, which guards its trade routes from robbery
 * for 128 blocks either way along any route it stands near.
 */
public final class Waystations {
    private Waystations() {}

    static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(Primordia.MODID);
    static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(Primordia.MODID);

    public static final DeferredBlock<WaystationBlock> WAYSTATION = BLOCKS.register("waystation",
            () -> new WaystationBlock(BlockBehaviour.Properties.of().mapColor(MapColor.WOOD).strength(2f, 6f).sound(SoundType.WOOD)
                    .lightLevel(s -> 12).noOcclusion()));
    public static final DeferredItem<BlockItem> WAYSTATION_ITEM = ITEMS.register("waystation",
            () -> new BlockItem(WAYSTATION.get(), new Item.Properties()));

    public static void register(IEventBus modBus) {
        BLOCKS.register(modBus);
        ITEMS.register(modBus);
        modBus.addListener((BuildCreativeModeTabContentsEvent e) -> {
            if (e.getTabKey() == CreativeModeTabs.FUNCTIONAL_BLOCKS) e.accept(WAYSTATION_ITEM.get());
        });
    }

    // ---- saved state --------------------------------------------------------------------------------------------

    public static final class Data extends SavedData {
        public static final Factory<Data> FACTORY = new Factory<>(Data::new, Data::load, null);
        final Map<Spire.Stone, UUID> posts = new LinkedHashMap<>();
        /** Crates that have passed each post, its stage, and the stage its blocks have been built to (roads design, step 6). */
        final Map<Spire.Stone, Integer> crates = new java.util.HashMap<>(), stages = new java.util.HashMap<>(), built = new java.util.HashMap<>();

        public int crates(Spire.Stone at) {
            return crates.getOrDefault(at, 0);
        }

        public WaystationRules.Stage stage(Spire.Stone at) {
            return WaystationRules.Stage.of(stages.getOrDefault(at, 0));
        }

        public int built(Spire.Stone at) {
            return built.getOrDefault(at, 0);
        }

        public void markBuilt(Spire.Stone at, int stage) {
            built.put(at, stage);
            setDirty();
        }

        public Map<Spire.Stone, UUID> posts() {
            return java.util.Collections.unmodifiableMap(posts);
        }

        public static Data get(MinecraftServer server) {
            return server.overworld().getDataStorage().computeIfAbsent(FACTORY, "primordia_waystations");
        }

        public List<Spire.Stone> of(UUID town) {
            List<Spire.Stone> out = new ArrayList<>();
            posts.forEach((at, t) -> { if (t.equals(town)) out.add(at); });
            return out;
        }

        public void forgetTown(UUID town) {
            if (!posts.values().removeIf(town::equals)) return;
            for (var m : List.of(crates, stages, built)) m.keySet().retainAll(posts.keySet());
            setDirty();
        }

        @Override
        public CompoundTag save(CompoundTag tag, HolderLookup.Provider reg) {
            ListTag list = new ListTag();
            posts.forEach((at, t) -> {
                CompoundTag e = new CompoundTag();
                e.putString("Dim", at.dim());
                e.putLong("Pos", at.pos().asLong());
                e.putUUID("Town", t);
                e.putInt("Crates", crates.getOrDefault(at, 0));
                e.putInt("Stage", stages.getOrDefault(at, 0));
                e.putInt("Built", built.getOrDefault(at, 0));
                list.add(e);
            });
            tag.put("Posts", list);
            return dev.primordia.neoforge.save.Versioned.stamp(tag, dev.primordia.neoforge.save.SaveFormats.WAYSTATIONS);
        }

        static Data load(CompoundTag saved, HolderLookup.Provider reg) {
            CompoundTag tag = dev.primordia.neoforge.save.Versioned.upgrade(saved, dev.primordia.neoforge.save.SaveFormats.WAYSTATIONS);
            Data d = new Data();
            for (Tag t : tag.getList("Posts", Tag.TAG_COMPOUND)) {
                CompoundTag e = (CompoundTag) t;
                Spire.Stone at = new Spire.Stone(e.getString("Dim"), BlockPos.of(e.getLong("Pos")));
                d.posts.put(at, e.getUUID("Town"));
                if (e.getInt("Crates") > 0) d.crates.put(at, e.getInt("Crates"));
                if (e.getInt("Stage") > 0) d.stages.put(at, e.getInt("Stage"));
                if (e.getInt("Built") > 0) d.built.put(at, e.getInt("Built"));
            }
            return d;
        }
    }

    static Spire.Stone at(Level level, BlockPos pos) {
        return new Spire.Stone(level.dimension().location().toString(), pos.immutable());
    }

    // ---- the route ----------------------------------------------------------------------------------------------

    /** The town's Waystations as seen from the route to {@code c}: how far along it and how far off its line. */
    public static List<RobberyRules.Along> along(MinecraftServer server, Town t, RivalCity c) {
        return along(server, t, c.id(), c.dim(), c.x(), c.z());
    }

    /** As above, for a road from the Hall to any point: a rival city, or another team's Town Hall. */
    public static List<RobberyRules.Along> along(MinecraftServer server, Town t, UUID to, String dim, int x, int z) {
        List<RobberyRules.Along> out = new ArrayList<>();
        if (!dim.equals(t.hall().dim())) return out;
        Optional<RouteLine> line = Roads.line(server, t.id(), to);
        for (Spire.Stone s : Data.get(server).of(t.id()))
            if (s.dim().equals(t.hall().dim()))
                out.add(alongRoute(t, x, z, line, s.pos().getX() + 0.5, s.pos().getZ() + 0.5));
        return out;
    }

    /**
     * Where (px, pz) lies on the route to (x, z): measured along the real road once a ride has made its line (roads
     * design, step 1), along the straight line from the Hall before that.
     */
    static RobberyRules.Along alongRoute(Town t, int x, int z, Optional<RouteLine> line, double px, double pz) {
        if (line.isEmpty()) return RobberyRules.along(t.hall().x(), t.hall().z(), x, z, px, pz);
        // The line starts at the edge of the town's land: the stretch from the Hall to there comes first.
        RobberyRules.Along a = line.get().project(px, pz);
        return new RobberyRules.Along(a.t() + home(t, line.get()), a.off());
    }

    /** From the Hall to where a road's line starts. */
    private static double home(Town t, RouteLine line) {
        var start = line.points().get(0);
        return Math.hypot(start.x() - t.hall().x(), start.z() - t.hall().z());
    }

    /** The route's length, from the Hall to the city: along its road once it has a line. */
    public static double length(MinecraftServer server, Town t, RivalCity c) {
        return length(server, t, c.id(), c.x(), c.z());
    }

    public static double length(MinecraftServer server, Town t, UUID to, int x, int z) {
        return Roads.line(server, t.id(), to).map(l -> home(t, l) + l.length())
                .orElse(Math.hypot(x - t.hall().x(), z - t.hall().z()));
    }

    /** How far along the route to {@code c} the first unguarded stretch's middle lies, or empty when it's guarded. */
    public static OptionalDouble gap(MinecraftServer server, Town t, RivalCity c) {
        return gap(server, t, c.id(), c.dim(), c.x(), c.z());
    }

    public static OptionalDouble gap(MinecraftServer server, Town t, UUID to, String dim, int x, int z) {
        return RobberyRules.gap(length(server, t, to, x, z), along(server, t, to, dim, x, z));
    }

    /** The block column {@code along} blocks out on the route to {@code c}: on its road once it has one. */
    public static BlockPos point(MinecraftServer server, Town t, RivalCity c, double along) {
        return point(server, t, c.id(), c.x(), c.z(), along);
    }

    public static BlockPos point(MinecraftServer server, Town t, UUID to, int x, int z, double along) {
        Optional<RouteLine> line = Roads.line(server, t.id(), to);
        if (line.isPresent()) {
            var start = line.get().points().get(0);
            double home = home(t, line.get());
            if (along >= home) {
                var p = line.get().at(along - home);
                return new BlockPos(p.x(), t.hall().y(), p.z());
            }
            double f = home < 1 ? 0 : along / home;
            return new BlockPos((int) Math.round(t.hall().x() + (start.x() - t.hall().x()) * f), t.hall().y(),
                    (int) Math.round(t.hall().z() + (start.z() - t.hall().z()) * f));
        }
        double len = Math.max(1, Math.hypot(x - t.hall().x(), z - t.hall().z()));
        double f = along / len;
        return new BlockPos((int) Math.round(t.hall().x() + (x - t.hall().x()) * f), t.hall().y(),
                (int) Math.round(t.hall().z() + (z - t.hall().z()) * f));
    }

    // ---- placing and using --------------------------------------------------------------------------------------

    /** A member's town pays for the post, or it comes back down. Returns whether it stands. */
    static boolean placed(ServerPlayer p, BlockPos pos) {
        Optional<Town> t = RivalCities.townOf(p.server, p.getUUID());
        String no = null;
        if (t.isEmpty()) no = "A Waystation is a town's: found or join one first.";
        else if (!t.get().hall().dim().equals(p.level().dimension().location().toString())) no = "A Waystation guards roads in your town's own world.";
        else {
            var data = TownSavedData.get(p.server);
            var ledger = data.ledger(t.get().id());
            if (ledger.amount(Resource.MATERIALS) < RobberyRules.WAYSTATION_COST)
                no = "A Waystation costs your town " + RobberyRules.WAYSTATION_COST + " materials (it has " + ledger.amount(Resource.MATERIALS) + ").";
            else data.putLedger(t.get().id(), ledger.spend(Map.of(Resource.MATERIALS, (long) RobberyRules.WAYSTATION_COST)));
        }
        if (no != null) {
            p.displayClientMessage(Component.literal(no).withStyle(ChatFormatting.RED), true);
            p.level().setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
            if (!p.getAbilities().instabuild && !p.getInventory().add(new ItemStack(WAYSTATION_ITEM.get()))) p.drop(new ItemStack(WAYSTATION_ITEM.get()), false);
            return false;
        }
        Data d = Data.get(p.server);
        d.posts.put(at(p.level(), pos), t.get().id());
        // Staked on an old camp a member settled, it starts as a rest stop, without its first 20 crates (docs/home-finds.md).
        if (dev.primordia.neoforge.home.HomeCamps.settledCampAt(p.serverLevel(), pos, RivalCities.members(p.server, t.get()))) {
            d.crates.put(at(p.level(), pos), WaystationRules.REST_STOP);
            d.stages.put(at(p.level(), pos), WaystationRules.Stage.REST_STOP.ordinal());
            Notify.news(p, Notify.Tone.NEWS, "home_finds.camp.rest_stop");
        }
        d.setDirty();
        p.serverLevel().playSound(null, pos, dev.primordia.neoforge.sound.PrimordiaSounds.WAYSTATION_LIT.get(), SoundSource.BLOCKS, 1, 1);
        Notify.news(p, Notify.Tone.NEWS, "civ.waystations.waystation_raised_for_materials", RobberyRules.WAYSTATION_COST, RobberyRules.REACH, RobberyRules.LANE);
        describe(p, pos);
        return true;
    }

    static void removed(Level level, BlockPos pos) {
        if (level.getServer() == null) return;
        Data d = Data.get(level.getServer());
        Spire.Stone at = at(level, pos);
        if (d.posts.remove(at) != null) d.setDirty();
        d.crates.remove(at);
        d.stages.remove(at);
        d.built.remove(at);
        dev.primordia.neoforge.civ.road.Outposts.removed(level.getServer(), at);
    }

    // ---- growing (roads design, step 6) -------------------------------------------------------------------------

    /** Whether a post guards the route to {@code c}: near its line, between the town and the city. */
    static boolean onRoute(MinecraftServer server, Town t, RivalCity c, Spire.Stone s) {
        if (!s.dim().equals(t.hall().dim()) || !c.dim().equals(t.hall().dim())) return false;
        RobberyRules.Along a = alongRoute(t, c.x(), c.z(), Roads.line(server, t.id(), c.id()), s.pos().getX() + 0.5, s.pos().getZ() + 0.5);
        return a.off() <= RobberyRules.LANE && a.t() >= -RobberyRules.REACH && a.t() <= length(server, t, c) + RobberyRules.REACH;
    }

    /** A crate went along the route to {@code c}: each post on it counts it, and one may grow into a rest stop. */
    public static void cratePassed(MinecraftServer server, Town t, RivalCity c) {
        Data d = Data.get(server);
        for (Spire.Stone s : d.of(t.id())) {
            if (!onRoute(server, t, c, s)) continue;
            int n = d.crates(s) + 1;
            d.crates.put(s, n);
            WaystationRules.Stage now = d.stage(s), grown = WaystationRules.grown(now, n);
            if (grown != now) {
                d.stages.put(s, grown.ordinal());
                dev.primordia.neoforge.civ.road.Roads.tellTown(server, t, Notify.text("civ.waystations.grew_rest_stop", where(s.pos())));
            }
            d.setDirty();
        }
    }

    /** The town's rest stops and outposts, where caravans rest at midday. */
    public static List<BlockPos> restStops(MinecraftServer server, UUID town) {
        Data d = Data.get(server);
        List<BlockPos> out = new ArrayList<>();
        for (Spire.Stone s : d.of(town)) if (d.stage(s).ordinal() >= WaystationRules.Stage.REST_STOP.ordinal()) out.add(s.pos());
        return out;
    }

    /** The town's outposts. */
    public static List<Spire.Stone> outposts(MinecraftServer server, UUID town) {
        Data d = Data.get(server);
        List<Spire.Stone> out = new ArrayList<>();
        for (Spire.Stone s : d.of(town)) if (d.stage(s) == WaystationRules.Stage.OUTPOST) out.add(s);
        return out;
    }

    /** The first open route a post stands on: its outpost's stall sells that city's speciality. */
    public static Optional<RivalCity> routeCity(MinecraftServer server, Town t, Spire.Stone s) {
        RivalCityData cities = RivalCityData.get(server);
        for (UUID id : cities.atlas(t.id())) {
            Optional<RivalCity> c = cities.get(id);
            if (c.isPresent() && dev.primordia.neoforge.civ.rival.TradeRoutes.isOpen(server, id, t.id()) && onRoute(server, t, c.get(), s)) return c;
        }
        return Optional.empty();
    }

    /** Sneak-use: a member pays to raise a busy rest stop into an outpost. */
    static boolean raise(ServerPlayer p, BlockPos pos) {
        Data d = Data.get(p.server);
        Spire.Stone at = at(p.level(), pos);
        UUID town = d.posts.get(at);
        Optional<Town> mine = RivalCities.townOf(p.server, p.getUUID());
        if (town == null || mine.isEmpty() || !mine.get().id().equals(town)) return false;
        if (!WaystationRules.mayRaiseOutpost(d.stage(at), d.crates(at))) return false;
        var towns = TownSavedData.get(p.server);
        var ledger = towns.ledger(town);
        if (ledger.amount(Resource.MATERIALS) < WaystationRules.OUTPOST_COST) {
            Notify.chat(p, Notify.Tone.DANGER, "civ.waystations.outpost_poor", WaystationRules.OUTPOST_COST, ledger.amount(Resource.MATERIALS));
            return true;
        }
        towns.putLedger(town, ledger.spend(Map.of(Resource.MATERIALS, (long) WaystationRules.OUTPOST_COST)));
        d.stages.put(at, WaystationRules.Stage.OUTPOST.ordinal());
        d.setDirty();
        p.serverLevel().playSound(null, pos, dev.primordia.neoforge.sound.PrimordiaSounds.WAYSTATION_LIT.get(), SoundSource.BLOCKS, 1, 0.8f);
        Notify.chat(p, Notify.Tone.NEWS, "civ.waystations.outpost_raised", WaystationRules.OUTPOST_COST, WaystationRules.GUARDS, WaystationRules.GUARD_REACH);
        return true;
    }

    /** Names the routes this post guards, and whether each is guarded end to end. */
    static void describe(ServerPlayer p, BlockPos pos) {
        MinecraftServer server = p.server;
        UUID town = Data.get(server).posts.get(at(p.level(), pos));
        Optional<Town> t = town == null ? Optional.empty() : TownSavedData.get(server).get(town);
        if (t.isEmpty()) {
            Notify.bar(p, Notify.Tone.NOTE, "civ.waystations.this_waystation_belongs_no");
            return;
        }
        List<String> lines = new ArrayList<>();
        RivalCityData cities = RivalCityData.get(server);
        for (UUID id : cities.atlas(t.get().id())) {
            Optional<RivalCity> c = cities.get(id);
            if (c.isEmpty() || !dev.primordia.neoforge.civ.rival.TradeRoutes.isOpen(server, id, t.get().id())) continue;
            RobberyRules.Along a = alongRoute(t.get(), c.get().x(), c.get().z(), Roads.line(server, t.get().id(), id), pos.getX() + 0.5, pos.getZ() + 0.5);
            if (a.off() > RobberyRules.LANE || a.t() < -RobberyRules.REACH || a.t() > length(server, t.get(), c.get()) + RobberyRules.REACH) continue;
            OptionalDouble gap = gap(server, t.get(), c.get());
            lines.add(c.get().name() + (gap.isEmpty() ? " (guarded all the way)" : " (still open near " + where(point(server, t.get(), c.get(), gap.getAsDouble())) + ")"));
        }
        dev.primordia.neoforge.util.Notify.news(p, Component.literal(lines.isEmpty() ? "This Waystation is on none of your open trade routes yet."
                : "This Waystation guards the road to " + String.join(", ", lines) + ".").withStyle(ChatFormatting.YELLOW));
        Data d = Data.get(server);
        Spire.Stone s = at(p.level(), pos);
        Notify.chat(p, Notify.Tone.NOTE, "civ.waystations.stage_line", d.stage(s).displayName, d.crates(s), WaystationRules.next(d.stage(s), d.crates(s)));
    }

    public static String where(BlockPos at) {
        return at.getX() + ", " + at.getZ();
    }

    // ---- the block ----------------------------------------------------------------------------------------------

    public static class WaystationBlock extends Block {
        public static final MapCodec<WaystationBlock> CODEC = simpleCodec(WaystationBlock::new);

        public WaystationBlock(Properties props) {
            super(props);
        }

        @Override
        protected MapCodec<? extends Block> codec() {
            return CODEC;
        }

        @Override
        public void appendHoverText(ItemStack stack, Item.TooltipContext ctx, List<Component> lines, TooltipFlag flag) {
            lines.add(Component.translatable("block.primordia.waystation.tip").withStyle(ChatFormatting.GRAY));
        }

        @Override
        protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
            if (player instanceof ServerPlayer p && !(p.isShiftKeyDown() && raise(p, pos))) describe(p, pos);
            return InteractionResult.sidedSuccess(level.isClientSide);
        }

        @Override
        public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity by, ItemStack stack) {
            if (!level.isClientSide && by instanceof ServerPlayer p) placed(p, pos);
        }

        @Override
        protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState now, boolean moved) {
            if (!now.is(this) && !level.isClientSide) removed(level, pos);
            super.onRemove(state, level, pos, now, moved);
        }
    }

    // ---- tests --------------------------------------------------------------------------------------------------

    public static boolean forTestsPlaced(ServerPlayer p, BlockPos pos) { return placed(p, pos); }

    public static boolean forTestsRaise(ServerPlayer p, BlockPos pos) { return raise(p, pos); }
}
