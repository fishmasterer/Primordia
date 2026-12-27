package dev.primordia.neoforge.civ.road;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.primordia.neoforge.Primordia;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.loot.IGlobalLootModifier;
import net.neoforged.neoforge.common.loot.LootModifier;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.level.PistonEvent;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

/**
 * Where a road crew's blocks stand, kept with each chunk. In the wild anyone may break a road or a bridge, but it gives
 * nothing (Sky, 26 Dec 2026: "griefing is alright, but it should not give them any material"): by hand, with Silk Touch,
 * blown up, pushed off by a piston, or a lantern whose post is gone. A block a player puts there is theirs, and drops.
 */
public final class CrewWork {
    private CrewWork() {}

    static final DeferredRegister<AttachmentType<?>> ATTACHMENTS = DeferredRegister.create(NeoForgeRegistries.Keys.ATTACHMENT_TYPES, Primordia.MODID);
    static final DeferredRegister<MapCodec<? extends IGlobalLootModifier>> LOOT_MODIFIERS =
            DeferredRegister.create(NeoForgeRegistries.Keys.GLOBAL_LOOT_MODIFIER_SERIALIZERS, Primordia.MODID);

    public static final Codec<LongOpenHashSet> CODEC = dev.primordia.neoforge.save.Versioned.codec(
            Codec.LONG_STREAM.xmap(s -> new LongOpenHashSet(s.toArray()), s -> s.longStream().sorted()).fieldOf("spots").codec(), dev.primordia.neoforge.save.SaveFormats.CREW_WORK);
    private static final Supplier<AttachmentType<LongOpenHashSet>> SPOTS = ATTACHMENTS.register("crew_work",
            () -> AttachmentType.<LongOpenHashSet>builder(() -> new LongOpenHashSet()).serialize(CODEC, s -> !s.isEmpty()).build());
    private static final String FELL = "primordia_crew_work";

    public static void register(IEventBus modBus) {
        ATTACHMENTS.register(modBus);
        LOOT_MODIFIERS.register(modBus);
        LOOT_MODIFIERS.register("crew_work", () -> NoDrops.CODEC);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, CrewWork::placed);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, CrewWork::pushed);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, CrewWork::falls);
        NeoForge.EVENT_BUS.addListener(CrewWork::landed);
    }

    /** Whether what stands at {@code at} is a crew's. */
    public static boolean is(ServerLevel level, BlockPos at) {
        return level.isLoaded(at) && level.getChunkAt(at).getExistingData(SPOTS).map(s -> s.contains(at.asLong())).orElse(false);
    }

    public static void forTestsMark(ServerLevel level, BlockPos at) {
        mark(level, at, true);
    }

    /** Books a spot as a crew's, or no longer one. */
    static void mark(ServerLevel level, BlockPos at, boolean crews) {
        if (!level.isLoaded(at) || is(level, at) == crews) return;
        LevelChunk chunk = level.getChunkAt(at);
        LongOpenHashSet spots = chunk.getData(SPOTS);
        if (crews) spots.add(at.asLong());
        else spots.remove(at.asLong());
        chunk.setUnsaved(true);
    }

    private static void placed(BlockEvent.EntityPlaceEvent e) {
        if (!(e.getLevel() instanceof ServerLevel level)) return;
        if (e instanceof BlockEvent.EntityMultiPlaceEvent many) many.getReplacedBlockSnapshots().forEach(s -> mark(level, s.getPos(), false));
        // A slab put on a crew's slab leaves the crew's half where it was.
        else if (!(e.getPlacedBlock().getBlock() instanceof SlabBlock && e.getBlockSnapshot().getState().is(e.getPlacedBlock().getBlock()))) mark(level, e.getPos(), false);
    }

    /** What a piston moves stays whose it was. */
    private static void pushed(PistonEvent.Pre e) {
        if (!(e.getLevel() instanceof ServerLevel level) || e.getStructureHelper() == null) return;
        if (e.getPistonMoveType() == PistonEvent.PistonMoveType.RETRACT && !e.getState().is(Blocks.STICKY_PISTON)) return; // pulls nothing
        var moves = e.getStructureHelper();
        if (!moves.resolve()) return;
        Direction way = moves.getPushDirection();
        List<BlockPos> from = List.copyOf(moves.getToPush());
        List<Boolean> crews = new ArrayList<>();
        for (BlockPos at : from) crews.add(is(level, at));
        for (int i = 0; i < from.size(); i++) mark(level, from.get(i).relative(way), crews.get(i));
    }

    /** A gravel road that falls gives no gravel, and is still the crew's where it lands. */
    private static void falls(EntityJoinLevelEvent e) {
        if (e.loadedFromDisk() || !(e.getLevel() instanceof ServerLevel level) || !(e.getEntity() instanceof FallingBlockEntity f) || !is(level, f.blockPosition())) return;
        f.dropItem = false;
        f.getPersistentData().putBoolean(FELL, true);
    }

    private static void landed(EntityLeaveLevelEvent e) {
        if (!(e.getLevel() instanceof ServerLevel level) || !(e.getEntity() instanceof FallingBlockEntity f) || !f.getPersistentData().getBoolean(FELL)) return;
        BlockPos at = f.blockPosition();
        if (level.isLoaded(at) && level.getBlockState(at).is(f.getBlockState().getBlock())) mark(level, at, true);
    }

    /** Every way a block drops asks its loot table, so this one place empties them all (data/primordia/loot_modifiers/crew_work.json). */
    public static final class NoDrops extends LootModifier {
        public static final MapCodec<NoDrops> CODEC = RecordCodecBuilder.mapCodec(i -> codecStart(i).apply(i, NoDrops::new));

        public NoDrops(LootItemCondition[] conditions) {
            super(conditions);
        }

        @Override
        protected ObjectArrayList<ItemStack> doApply(ObjectArrayList<ItemStack> loot, LootContext ctx) {
            BlockState s = ctx.getParamOrNull(LootContextParams.BLOCK_STATE);
            Vec3 at = ctx.getParamOrNull(LootContextParams.ORIGIN);
            if (loot.isEmpty() || s == null || at == null || !is(ctx.getLevel(), BlockPos.containing(at))) return loot;
            if (s.hasProperty(SlabBlock.TYPE) && s.getValue(SlabBlock.TYPE) == SlabType.DOUBLE) loot.forEach(i -> i.shrink(1)); // half of it is a player's
            else loot.clear();
            return loot;
        }

        @Override
        public MapCodec<? extends IGlobalLootModifier> codec() {
            return CODEC;
        }
    }
}
