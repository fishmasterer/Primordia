package dev.primordia.neoforge.civ.travel;

import dev.primordia.neoforge.util.Notify;

import com.mojang.serialization.MapCodec;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.rival.RobberyRules;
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
        static final Factory<Data> FACTORY = new Factory<>(Data::new, Data::load, null);
        final Map<Spire.Stone, UUID> posts = new LinkedHashMap<>();

        public static Data get(MinecraftServer server) {
            return server.overworld().getDataStorage().computeIfAbsent(FACTORY, "primordia_waystations");
        }

        public List<Spire.Stone> of(UUID town) {
            List<Spire.Stone> out = new ArrayList<>();
            posts.forEach((at, t) -> { if (t.equals(town)) out.add(at); });
            return out;
        }

        public void forgetTown(UUID town) {
            if (posts.values().removeIf(town::equals)) setDirty();
        }

        @Override
        public CompoundTag save(CompoundTag tag, HolderLookup.Provider reg) {
            ListTag list = new ListTag();
            posts.forEach((at, t) -> {
                CompoundTag e = new CompoundTag();
                e.putString("Dim", at.dim());
                e.putLong("Pos", at.pos().asLong());
                e.putUUID("Town", t);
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
                d.posts.put(new Spire.Stone(e.getString("Dim"), BlockPos.of(e.getLong("Pos"))), e.getUUID("Town"));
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
        List<RobberyRules.Along> out = new ArrayList<>();
        if (!c.dim().equals(t.hall().dim())) return out;
        Optional<dev.primordia.core.civ.road.RouteLine> line = dev.primordia.neoforge.civ.road.Roads.line(server, t.id(), c.id());
        for (Spire.Stone s : Data.get(server).of(t.id()))
            if (s.dim().equals(t.hall().dim()))
                out.add(alongRoute(t, c, line, s.pos().getX() + 0.5, s.pos().getZ() + 0.5));
        return out;
    }

    /**
     * Where (x, z) lies on the route to {@code c}: measured along the real road once a ride has made its line (roads
     * design, step 1), along the straight line from the Hall before that.
     */
    static RobberyRules.Along alongRoute(Town t, RivalCity c, Optional<dev.primordia.core.civ.road.RouteLine> line, double x, double z) {
        if (line.isEmpty()) return RobberyRules.along(t.hall().x(), t.hall().z(), c.x(), c.z(), x, z);
        // The line starts at the edge of the town's land: the stretch from the Hall to there comes first.
        var start = line.get().points().get(0);
        double home = Math.hypot(start.x() - t.hall().x(), start.z() - t.hall().z());
        RobberyRules.Along a = line.get().project(x, z);
        return new RobberyRules.Along(a.t() + home, a.off());
    }

    /** The route's length, from the Hall to the city: along its road once it has a line. */
    public static double length(MinecraftServer server, Town t, RivalCity c) {
        Optional<dev.primordia.core.civ.road.RouteLine> line = dev.primordia.neoforge.civ.road.Roads.line(server, t.id(), c.id());
        if (line.isEmpty()) return Math.hypot(c.x() - t.hall().x(), c.z() - t.hall().z());
        var start = line.get().points().get(0);
        return Math.hypot(start.x() - t.hall().x(), start.z() - t.hall().z()) + line.get().length();
    }

    /** How far along the route to {@code c} the first unguarded stretch's middle lies, or empty when it's guarded. */
    public static OptionalDouble gap(MinecraftServer server, Town t, RivalCity c) {
        return RobberyRules.gap(length(server, t, c), along(server, t, c));
    }

    /** The block column {@code along} blocks out on the route to {@code c}: on its road once it has one. */
    public static BlockPos point(MinecraftServer server, Town t, RivalCity c, double along) {
        Optional<dev.primordia.core.civ.road.RouteLine> line = dev.primordia.neoforge.civ.road.Roads.line(server, t.id(), c.id());
        if (line.isPresent()) {
            var start = line.get().points().get(0);
            double home = Math.hypot(start.x() - t.hall().x(), start.z() - t.hall().z());
            if (along >= home) {
                var p = line.get().at(along - home);
                return new BlockPos(p.x(), t.hall().y(), p.z());
            }
            double f = home < 1 ? 0 : along / home;
            return new BlockPos((int) Math.round(t.hall().x() + (start.x() - t.hall().x()) * f), t.hall().y(),
                    (int) Math.round(t.hall().z() + (start.z() - t.hall().z()) * f));
        }
        double len = Math.max(1, Math.hypot(c.x() - t.hall().x(), c.z() - t.hall().z()));
        double f = along / len;
        return new BlockPos((int) Math.round(t.hall().x() + (c.x() - t.hall().x()) * f), t.hall().y(),
                (int) Math.round(t.hall().z() + (c.z() - t.hall().z()) * f));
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
            p.sendSystemMessage(Component.literal(no).withStyle(ChatFormatting.RED));
            p.level().setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
            if (!p.getAbilities().instabuild && !p.getInventory().add(new ItemStack(WAYSTATION_ITEM.get()))) p.drop(new ItemStack(WAYSTATION_ITEM.get()), false);
            return false;
        }
        Data d = Data.get(p.server);
        d.posts.put(at(p.level(), pos), t.get().id());
        d.setDirty();
        p.serverLevel().playSound(null, pos, dev.primordia.neoforge.sound.PrimordiaSounds.WAYSTATION_LIT.get(), SoundSource.BLOCKS, 1, 1);
        Notify.chat(p, Notify.Tone.NEWS, "civ.waystations.waystation_raised_for_materials", RobberyRules.WAYSTATION_COST, RobberyRules.REACH, RobberyRules.LANE);
        describe(p, pos);
        return true;
    }

    static void removed(Level level, BlockPos pos) {
        if (level.getServer() == null) return;
        Data d = Data.get(level.getServer());
        if (d.posts.remove(at(level, pos)) != null) d.setDirty();
    }

    /** Names the routes this post guards, and whether each is guarded end to end. */
    static void describe(ServerPlayer p, BlockPos pos) {
        MinecraftServer server = p.server;
        UUID town = Data.get(server).posts.get(at(p.level(), pos));
        Optional<Town> t = town == null ? Optional.empty() : TownSavedData.get(server).get(town);
        if (t.isEmpty()) {
            Notify.chat(p, Notify.Tone.NOTE, "civ.waystations.this_waystation_belongs_no");
            return;
        }
        List<String> lines = new ArrayList<>();
        RivalCityData cities = RivalCityData.get(server);
        for (UUID id : cities.atlas(t.get().id())) {
            Optional<RivalCity> c = cities.get(id);
            if (c.isEmpty() || !dev.primordia.neoforge.civ.rival.TradeRoutes.isOpen(server, id, t.get().id())) continue;
            RobberyRules.Along a = alongRoute(t.get(), c.get(), dev.primordia.neoforge.civ.road.Roads.line(server, t.get().id(), id), pos.getX() + 0.5, pos.getZ() + 0.5);
            if (a.off() > RobberyRules.LANE || a.t() < -RobberyRules.REACH || a.t() > length(server, t.get(), c.get()) + RobberyRules.REACH) continue;
            OptionalDouble gap = gap(server, t.get(), c.get());
            lines.add(c.get().name() + (gap.isEmpty() ? " (guarded all the way)" : " (still open near " + where(point(server, t.get(), c.get(), gap.getAsDouble())) + ")"));
        }
        p.sendSystemMessage(Component.literal(lines.isEmpty() ? "This Waystation is on none of your open trade routes yet."
                : "This Waystation guards the road to " + String.join(", ", lines) + ".").withStyle(ChatFormatting.YELLOW));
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
            if (player instanceof ServerPlayer p) describe(p, pos);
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
}
