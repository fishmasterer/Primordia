package dev.primordia.neoforge.voyage;

import dev.primordia.core.civ.Town;
import dev.primordia.core.faction.Side;
import dev.primordia.core.faction.Stance;
import dev.primordia.core.voyage.Empire;
import dev.primordia.core.voyage.FriendlyTools;
import dev.primordia.core.voyage.ToolBadges;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.faction.Relations;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.voyage.people.PeopleTools;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.MapColor;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredItem;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Spore's Embassy: bought from an empire and stood on one of its planets, by its Trade Post or one of its cities. While
 * it stands, the empire likes the town a little more each dawn ({@link Standing#dawn}). A town has one with each empire,
 * and only that town may take it up. One opened before it was a building goes on without.
 */
public final class Embassies {
    private Embassies() {}

    /** What {@link ToolBadges} knows it by. */
    static final String BADGES = "embassy";

    public static final DeferredBlock<EmbassyBlock> BLOCK = Voyage.BLOCKS.register("embassy", () -> new EmbassyBlock(BlockBehaviour.Properties.of()
            .mapColor(MapColor.QUARTZ).strength(5f, 3600000f).sound(SoundType.STONE).noOcclusion().lightLevel(s -> 7).pushReaction(net.minecraft.world.level.material.PushReaction.BLOCK)));
    public static final DeferredItem<BlockItem> ITEM = Voyage.ITEMS.register("embassy", () -> new BlockItem(BLOCK.get(), new Item.Properties().stacksTo(1).fireResistant()));

    static void register() {}

    /** Whether a player's badges let them buy one. */
    static boolean open(ServerPlayer p) {
        return ToolBadges.open(BADGES, b -> Deeds.tier(p.server, p.getUUID(), b));
    }

    private static String spot(Level level, BlockPos pos) {
        return level.dimension().location() + "|" + pos.asLong();
    }

    /** The town|empire whose embassy stands here. */
    private static Optional<String> at(ServerLevel level, BlockPos pos) {
        String spot = spot(level, pos);
        return EmpireRealms.Data.get(level.getServer()).embassyAt.entrySet().stream().filter(e -> e.getValue().equals(spot)).map(Map.Entry::getKey).findFirst();
    }

    /** Why a player can't stand one here, or empty. */
    private static Optional<String> refusal(ServerPlayer p, BlockPos pos) {
        UUID town = Voyage.town(p).map(Town::id).orElse(null);
        if (town == null) return Optional.of("voyage.embassy.no_town");
        Optional<String> empire = PeopleTools.empireNear(p.serverLevel(), pos.getX(), pos.getZ()).filter(e -> Empires.get(e).filter(x -> !x.core()).isPresent());
        if (empire.isEmpty()) return Optional.of("voyage.embassy.where");
        if (EmpireRealms.Data.get(p.server).embassies.contains(Empires.key(town, empire.get()))) return Optional.of("voyage.embassy.have");
        return Relations.get(p.server, Side.town(town), Empire.side(empire.get())).stance() == Stance.WAR ? Optional.of("voyage.embassy.war") : Optional.empty();
    }

    private static void open(ServerPlayer p, BlockPos pos) {
        UUID town = Voyage.town(p).map(Town::id).orElse(null);
        String empire = PeopleTools.empireNear(p.serverLevel(), pos.getX(), pos.getZ()).orElse(null);
        if (town == null || empire == null) return;
        EmpireRealms.Data d = EmpireRealms.Data.get(p.server);
        String key = Empires.key(town, empire);
        d.embassies.add(key);
        d.embassyAt.put(key, spot(p.level(), pos));
        d.setDirty();
        Empires.tell(p.server, town, Notify.Tone.NEWS, "voyage.hail.embassy", Empires.get(empire).map(Empire::name).orElse("?"));
    }

    /** One is gone from where it stood: it is closed. */
    private static void close(ServerLevel level, BlockPos pos) {
        at(level, pos).ifPresent(key -> {
            EmpireRealms.Data d = EmpireRealms.Data.get(level.getServer());
            d.embassies.remove(key);
            d.embassyAt.remove(key);
            d.setDirty();
        });
    }

    public static final class EmbassyBlock extends Block {
        public static final com.mojang.serialization.MapCodec<EmbassyBlock> CODEC = simpleCodec(EmbassyBlock::new);

        public EmbassyBlock(Properties props) {
            super(props);
        }

        @Override
        protected com.mojang.serialization.MapCodec<? extends Block> codec() {
            return CODEC;
        }

        @Override
        @Nullable
        public BlockState getStateForPlacement(BlockPlaceContext c) {
            if (!(c.getPlayer() instanceof ServerPlayer p)) return super.getStateForPlacement(c);
            Optional<String> no = refusal(p, c.getClickedPos());
            if (no.isEmpty()) return super.getStateForPlacement(c);
            Notify.bar(p, Notify.Tone.DANGER, no.get(), FriendlyTools.REACH);
            dev.primordia.neoforge.entity.NestBlock.resyncHeld(p);
            return null;
        }

        @Override
        public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity by, ItemStack stack) {
            super.setPlacedBy(level, pos, state, by, stack);
            if (by instanceof ServerPlayer p) open(p, pos);
        }

        /** The town it speaks for takes it up; nobody else can. One a war closed is nobody's. */
        @Override
        protected float getDestroyProgress(BlockState state, Player player, BlockGetter getter, BlockPos pos) {
            float one = super.getDestroyProgress(state, player, getter, pos);
            if (!(player instanceof ServerPlayer p) || !(p.level() instanceof ServerLevel level)) return one;
            Optional<String> key = at(level, pos);
            return key.isEmpty() || RivalCities.townOf(p.server, p.getUUID()).filter(t -> key.get().startsWith(t.id() + "|")).isPresent() ? one : 0;
        }

        @Override
        protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState now, boolean moved) {
            if (!now.is(this) && level instanceof ServerLevel sl) close(sl, pos);
            super.onRemove(state, level, pos, now, moved);
        }

        @Override
        public void appendHoverText(ItemStack stack, Item.TooltipContext ctx, List<Component> lines, net.minecraft.world.item.TooltipFlag flag) {
            lines.add(Notify.text("voyage.embassy.about", FriendlyTools.REACH).withStyle(net.minecraft.ChatFormatting.GRAY));
        }
    }

    // ---- for tests --------------------------------------------------------------------------------------------

    /** Why one can't stand here, or "". */
    public static String forTestsRefusal(ServerPlayer p, BlockPos pos) {
        return refusal(p, pos).orElse("");
    }

    /** Stands one here, as a player placing it would. */
    public static void forTestsPut(ServerPlayer p, BlockPos pos) {
        p.level().setBlockAndUpdate(pos, BLOCK.get().defaultBlockState());
        open(p, pos);
    }

    /** An embassy open without a building, as those from before it was one are. */
    public static void forTestsOld(MinecraftServer server, UUID town, String empireId) {
        EmpireRealms.Data.get(server).embassies.add(Empires.key(town, empireId));
    }

    public static boolean forTestsOpen(MinecraftServer server, UUID town, String empireId) {
        return EmpireRealms.Data.get(server).embassies.contains(Empires.key(town, empireId));
    }
}
