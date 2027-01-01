package dev.primordia.neoforge.progress;

import dev.primordia.core.arena.LairMapArt;
import dev.primordia.core.arena.LairMapArt.Ground;
import dev.primordia.neoforge.Primordia;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BiomeTags;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;
import net.neoforged.neoforge.common.Tags;

/**
 * The map to an apex's lair (docs/lair-maps.md): one of Minecraft's own, with the lair in its middle, that knows whose land it leads to
 * ({@link Primordia#LAIR_MAP}) and has the kinds of ground round it already filled in. The client paints it on a hide
 * ({@code client/LairMapPainter}). It never tells which apex it is: only the land.
 */
public final class LairMaps {
    private LairMaps() {}

    /** Four blocks to a pixel. */
    private static final byte SCALE = 2;
    /** The world is looked at every other pixel. */
    private static final int LOOKS = LairMapArt.LAND / 2;

    /** Minecraft's colour that stands for each kind of ground in the saved map, in their order. Each only once; only ever add to its end. */
    private static final MapColor[] COLOURS = {MapColor.WATER, MapColor.WARPED_NYLIUM, MapColor.SAND, MapColor.GRASS, MapColor.PLANT, MapColor.EMERALD, MapColor.WARPED_STEM,
            MapColor.COLOR_YELLOW, MapColor.TERRACOTTA_WHITE, MapColor.COLOR_ORANGE, MapColor.TERRACOTTA_GREEN, MapColor.SNOW, MapColor.WOOL, MapColor.ICE,
            MapColor.STONE, MapColor.METAL, MapColor.COLOR_PINK, MapColor.COLOR_PURPLE};
    private static final Ground[] BY_COLOUR = new Ground[64];

    static {
        for (Ground g : Ground.values()) {
            int id = COLOURS[g.ordinal()].id;
            if (BY_COLOUR[id] != null) throw new IllegalStateException(g + " and " + BY_COLOUR[id] + " share a colour");
            BY_COLOUR[id] = g;
        }
    }

    public static ItemStack create(ServerLevel level, BlockPos lair, ApexDesigns.Lair land) {
        MapItemSavedData data = new MapItemSavedData(lair.getX(), lair.getZ(), SCALE, true, true, true, level.dimension());
        Ground[] ground = LairMapArt.finer(look(level, lair, land), LOOKS);
        for (int i = 0; i < ground.length; i++) data.colors[i] = COLOURS[ground[i].ordinal()].getPackedId(MapColor.Brightness.NORMAL);
        data.setDirty();
        var id = level.getFreeMapId();
        level.setMapData(id, data);
        ItemStack map = new ItemStack(Items.FILLED_MAP);
        map.set(DataComponents.MAP_ID, id);
        map.set(Primordia.LAIR_MAP.get(), land.name());
        return map;
    }

    /** Where a map leads, and to whose land; null where only the biome at the spot tells. */
    record Mark(int x, int z, @javax.annotation.Nullable ApexDesigns.Lair land) {}

    /** Where the lair maps this player carries lead, in the world they are in. */
    static java.util.List<Mark> carried(net.minecraft.server.level.ServerPlayer player) {
        java.util.List<Mark> out = new java.util.ArrayList<>();
        var pack = player.getInventory();
        for (int i = 0; i < pack.getContainerSize(); i++) {
            ItemStack map = pack.getItem(i);
            String name = map.get(Primordia.LAIR_MAP.get());
            ApexDesigns.Lair land = name == null ? null : ApexDesigns.Lair.byName(name);
            MapItemSavedData data = land == null ? null : net.minecraft.world.item.MapItem.getSavedData(map, player.level());
            if (data != null && data.dimension == player.level().dimension()) out.add(new Mark(data.centerX, data.centerZ, land));
        }
        return out;
    }

    /** What the pixels of a map are, or null while they are still on their way to this client. */
    @javax.annotation.Nullable
    public static Ground[] ground(MapItemSavedData data) {
        Ground[] out = new Ground[data.colors.length];
        for (int i = 0; i < out.length; i++) {
            out[i] = BY_COLOUR[(data.colors[i] & 0xFF) >> 2];
            if (out[i] == null) return null;
        }
        return out;
    }

    /** The land as the world will be, whether anyone was there yet or not. Loads and makes no chunks. */
    private static Ground[] look(ServerLevel level, BlockPos lair, ApexDesigns.Lair land) {
        return look(level.getChunkSource().getGenerator().getBiomeSource(), level.getChunkSource().randomState().sampler(), level.getMaxBuildHeight(), lair, land);
    }

    /** From {@code top}, high up, or the caves under a hill would show. */
    private static Ground[] look(BiomeSource biomes, Climate.Sampler climate, int top, BlockPos lair, ApexDesigns.Lair land) {
        int apart = 2 << SCALE, half = LairMapArt.LAND << SCALE >> 1, y = QuartPos.fromBlock(top);
        Ground[] out = new Ground[LOOKS * LOOKS];
        for (int j = 0; j < LOOKS; j++) for (int i = 0; i < LOOKS; i++) {
            int x = lair.getX() - half + i * apart + apart / 2, z = lair.getZ() - half + j * apart + apart / 2;
            out[j * LOOKS + i] = of(biomes.getNoiseBiome(QuartPos.fromBlock(x), y, QuartPos.fromBlock(z), climate), land);
        }
        return out;
    }

    /** What a biome is drawn as. The sea round a reef's lair is told apart into shallow and deep. */
    static Ground of(Holder<Biome> b, ApexDesigns.Lair land) {
        if (b.is(Biomes.FROZEN_OCEAN) || b.is(Biomes.DEEP_FROZEN_OCEAN) || b.is(Biomes.FROZEN_RIVER) || b.is(Biomes.ICE_SPIKES)) return Ground.ICE;
        if (b.is(BiomeTags.IS_OCEAN)) return b.is(Biomes.WARM_OCEAN) || b.is(Biomes.LUKEWARM_OCEAN) || land == ApexDesigns.Lair.REEF && !b.is(BiomeTags.IS_DEEP_OCEAN) ? Ground.REEF : Ground.WATER;
        if (b.is(BiomeTags.IS_RIVER)) return Ground.WATER;
        if (b.is(Biomes.SNOWY_BEACH)) return Ground.SNOW;
        if (b.is(BiomeTags.IS_BEACH) || b.is(Biomes.STONY_SHORE)) return b.is(Biomes.STONY_SHORE) ? Ground.HILLS : Ground.BEACH;
        if (b.is(Tags.Biomes.IS_MUSHROOM)) return Ground.MUSHROOM;
        if (b.is(Biomes.CHERRY_GROVE)) return Ground.BLOSSOM;
        if (b.is(BiomeTags.IS_BADLANDS)) return Ground.BADLANDS;
        if (b.is(BiomeTags.IS_JUNGLE)) return Ground.JUNGLE;
        if (b.is(Tags.Biomes.IS_SWAMP)) return Ground.SWAMP;
        if (b.is(Biomes.GROVE) || b.is(Biomes.SNOWY_TAIGA)) return Ground.SNOW_WOOD;
        if (b.is(Biomes.SNOWY_SLOPES) || b.is(Biomes.FROZEN_PEAKS) || b.is(Biomes.JAGGED_PEAKS)) return Ground.PEAKS;
        if (b.is(Tags.Biomes.IS_SNOWY)) return Ground.SNOW;
        if (b.is(Tags.Biomes.IS_DESERT)) return Ground.DESERT;
        if (b.is(BiomeTags.IS_SAVANNA)) return Ground.SAVANNA;
        if (b.is(BiomeTags.IS_TAIGA)) return Ground.TAIGA;
        if (b.is(BiomeTags.IS_FOREST)) return Ground.FOREST;
        if (b.is(Biomes.MEADOW)) return Ground.PLAINS;
        if (b.is(BiomeTags.IS_HILL) || b.is(BiomeTags.IS_MOUNTAIN)) return Ground.HILLS;
        return Ground.PLAINS;
    }
}
