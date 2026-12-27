package dev.primordia.neoforge.tribe;

import dev.primordia.core.tribe.CampPlan;
import net.minecraft.core.BlockPos;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.EnumProperty;

import java.util.Locale;

/**
 * The land a camp stands in, and so what its huts, fence and firepit are made of: the same lands as the rivals' camps
 * ({@link CampPlan#biome}). It only picks textures; {@code tools/art/make_camp.py} has the table.
 */
public enum Land implements StringRepresentable {
    PLAINS, TAIGA, DESERT, SAVANNA, SNOW, SWAMP, JUNGLE, NETHER_WASTES, CRIMSON_FOREST, WARPED_FOREST, SOUL_SAND_VALLEY, BASALT_DELTAS;

    public static final EnumProperty<Land> LAND = EnumProperty.create("land", Land.class);

    @Override
    public String getSerializedName() { return name().toLowerCase(Locale.ROOT); }

    public static Land at(LevelReader level, BlockPos pos) {
        String name = CampPlan.biome(level.getBiome(pos).unwrapKey().map(k -> k.location().toString()).orElse("")).name();
        for (Land l : values()) if (l.getSerializedName().equals(name)) return l;
        return PLAINS;
    }

    /** This block made of the land's own materials, if it is one that has them. */
    public BlockState of(BlockState s) { return s.hasProperty(LAND) ? s.setValue(LAND, this) : s; }

    /** The same for the land at {@code pos}. */
    public static BlockState of(LevelReader level, BlockPos pos, BlockState s) { return s.hasProperty(LAND) ? at(level, pos).of(s) : s; }
}
