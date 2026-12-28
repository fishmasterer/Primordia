package dev.primordia.neoforge.progress;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.wild.ApexDesign;
import dev.primordia.core.look.ApexLook;
import dev.primordia.neoforge.data.PartDataLoader;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.UUID;

/**
 * The apex designs, from {@code data/<namespace>/apex/<name>.json} ({@link ApexDesign} says what one holds).
 * The species id comes from the file name, so every apex of a kind is the same species.
 */
public final class ApexDesigns {
    private ApexDesigns() {}

    public static final ResourceLocation BADLANDS = ResourceLocation.fromNamespaceAndPath("primordia", "apex/badlands.json");
    public static final ResourceLocation JUNGLE = ResourceLocation.fromNamespaceAndPath("primordia", "apex/jungle.json");
    public static final ResourceLocation SNOWY = ResourceLocation.fromNamespaceAndPath("primordia", "apex/snowy.json");
    public static final ResourceLocation DESERT = ResourceLocation.fromNamespaceAndPath("primordia", "apex/desert.json");
    public static final ResourceLocation FOREST = ResourceLocation.fromNamespaceAndPath("primordia", "apex/forest.json");
    public static final ResourceLocation SWAMP = ResourceLocation.fromNamespaceAndPath("primordia", "apex/swamp.json");
    public static final ResourceLocation PLAINS = ResourceLocation.fromNamespaceAndPath("primordia", "apex/plains.json");
    public static final ResourceLocation SAVANNA = ResourceLocation.fromNamespaceAndPath("primordia", "apex/savanna.json");
    public static final ResourceLocation REEF = ResourceLocation.fromNamespaceAndPath("primordia", "apex/reef.json");
    public static final ResourceLocation COAST = ResourceLocation.fromNamespaceAndPath("primordia", "apex/coast.json");
    public static final ResourceLocation HILLS = ResourceLocation.fromNamespaceAndPath("primordia", "apex/hills.json");
    public static final ResourceLocation CAVES = ResourceLocation.fromNamespaceAndPath("primordia", "apex/caves.json");
    /** The optional Nether apex, in a soul sand valley (Nether integration step 2). Not one of the {@link Lair}s. */
    public static final ResourceLocation SOUL_SAND = ResourceLocation.fromNamespaceAndPath("primordia", "apex/soul_sand.json");

    /** Selke's and Loft's: the one that swims and the one that flies. */
    public static final ResourceLocation SELKE = ResourceLocation.fromNamespaceAndPath("primordia", "apex/selke.json");
    public static final ResourceLocation LOFT = ResourceLocation.fromNamespaceAndPath("primordia", "apex/loft.json");
    /** Hush's, Scald's and Brumal's. */
    public static final ResourceLocation HUSH = ResourceLocation.fromNamespaceAndPath("primordia", "apex/hush.json");
    public static final ResourceLocation SCALD = ResourceLocation.fromNamespaceAndPath("primordia", "apex/scald.json");
    public static final ResourceLocation VERDANCE = ResourceLocation.fromNamespaceAndPath("primordia", "apex/verdance.json");
    public static final ResourceLocation KILN = ResourceLocation.fromNamespaceAndPath("primordia", "apex/kiln.json");
    public static final ResourceLocation BRUMAL = ResourceLocation.fromNamespaceAndPath("primordia", "apex/brumal.json");

    /** The species id of an apex design: every apex of a kind is the same species. */
    public static UUID idOf(ResourceLocation file) {
        return UUID.nameUUIDFromBytes(file.toString().getBytes(StandardCharsets.UTF_8));
    }

    /** The biomes with an apex lair, nearest first when a fossil hands out a map. The open sea's is for whoever can stay under water, every other for whoever breathes air. */
    public enum Lair {
        BADLANDS("the badlands", ApexDesigns.BADLANDS),
        JUNGLE("the jungle", ApexDesigns.JUNGLE),
        SNOWY("the snowy peaks", ApexDesigns.SNOWY),
        DESERT("the desert", ApexDesigns.DESERT),
        FOREST("the forest", ApexDesigns.FOREST),
        SWAMP("the swamp", ApexDesigns.SWAMP),
        PLAINS("the plains", ApexDesigns.PLAINS),
        SAVANNA("the savanna", ApexDesigns.SAVANNA),
        COAST("the coast", ApexDesigns.COAST),
        HILLS("the hills", ApexDesigns.HILLS),
        REEF("the open sea", ApexDesigns.REEF),
        CAVES("the caves", ApexDesigns.CAVES);

        public final String where;
        public final ResourceLocation design;

        Lair(String where, ResourceLocation design) {
            this.where = where;
            this.design = design;
        }

        /** Whether somebody with this body could fight there. */
        public boolean open(dev.primordia.core.dwell.Elements.Body body) {
            return body.canStay(layer());
        }

        /** Whether nothing about the way there is hard on this body: such a land comes before any other. */
        public boolean suits(dev.primordia.core.dwell.Elements.Body body) { return body.atHome(layer()); }

        /** One of the easy lands, where a player's first map leads. */
        public boolean home() { return dev.primordia.core.crown.Crown.Land.valueOf(name()).step == dev.primordia.core.crown.Crown.Step.HOME; }

        private dev.primordia.core.dwell.Dwelling layer() {
            return switch (this) {
                case REEF -> dev.primordia.core.dwell.Dwelling.WATER;
                case CAVES -> dev.primordia.core.dwell.Dwelling.UNDERGROUND;
                default -> dev.primordia.core.dwell.Dwelling.LAND;
            };
        }

        /** The land with this name, or null: a save may know one this version doesn't. */
        @javax.annotation.Nullable
        public static Lair byName(String name) {
            for (Lair l : values()) if (l.name().equals(name)) return l;
            return null;
        }

        /** The land this apex belongs to, or null for the Nether's and the planets'. */
        @javax.annotation.Nullable
        public static Lair home(Genome apex) {
            for (Lair l : values()) if (idOf(l.design).equals(apex.id())) return l;
            return null;
        }

        /** The lair kind for a biome, or null if no apex lives there. */
        @javax.annotation.Nullable
        public static Lair of(net.minecraft.core.Holder<net.minecraft.world.level.biome.Biome> biome) {
            if (biome.is(net.minecraft.world.level.biome.Biomes.LUSH_CAVES) || biome.is(net.minecraft.world.level.biome.Biomes.DRIPSTONE_CAVES)) return CAVES;
            if (biome.is(net.minecraft.tags.BiomeTags.IS_BADLANDS)) return BADLANDS;
            if (biome.is(net.minecraft.tags.BiomeTags.IS_JUNGLE)) return JUNGLE;
            if (biome.is(net.minecraft.world.level.biome.Biomes.SNOWY_SLOPES) || biome.is(net.minecraft.world.level.biome.Biomes.FROZEN_PEAKS)
                    || biome.is(net.minecraft.world.level.biome.Biomes.JAGGED_PEAKS) || biome.is(net.minecraft.world.level.biome.Biomes.GROVE)
                    || biome.is(net.minecraft.world.level.biome.Biomes.ICE_SPIKES) || biome.is(net.minecraft.world.level.biome.Biomes.SNOWY_PLAINS)) return SNOWY;
            if (biome.is(net.minecraft.world.level.biome.Biomes.DESERT)) return DESERT;
            if (biome.is(net.minecraft.tags.BiomeTags.IS_FOREST) || biome.is(net.minecraft.tags.BiomeTags.IS_TAIGA)) return FOREST;
            if (biome.is(net.neoforged.neoforge.common.Tags.Biomes.IS_SWAMP)) return SWAMP;
            if (biome.is(net.neoforged.neoforge.common.Tags.Biomes.IS_PLAINS)) return PLAINS;
            if (biome.is(net.minecraft.tags.BiomeTags.IS_SAVANNA)) return SAVANNA;
            if (biome.is(net.minecraft.tags.BiomeTags.IS_BEACH) || biome.is(net.minecraft.world.level.biome.Biomes.STONY_SHORE)) return COAST;
            if (biome.is(net.minecraft.tags.BiomeTags.IS_HILL) || biome.is(net.minecraft.tags.BiomeTags.IS_MOUNTAIN)) return HILLS;
            if (biome.is(net.minecraft.tags.BiomeTags.IS_OCEAN) && !biome.is(net.minecraft.world.level.biome.Biomes.FROZEN_OCEAN)
                    && !biome.is(net.minecraft.world.level.biome.Biomes.DEEP_FROZEN_OCEAN)) return REEF; // no icebergs over it
            return null;
        }
    }

    public static Genome badlands(ServerLevel level) {
        return load(level, BADLANDS);
    }

    /** The apex for the lair at this spot: its biome's design, or the badlands apex where the biome has none. */
    public static Genome forLair(ServerLevel level, net.minecraft.core.BlockPos centre) {
        Lair lair = Lair.of(level.getBiome(centre));
        return load(level, lair == null ? BADLANDS : lair.design);
    }

    public static Genome load(ServerLevel level, ResourceLocation file) {
        JsonObject json;
        try (var in = level.getServer().getResourceManager().getResourceOrThrow(file).open()) {
            json = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
        } catch (Exception e) {
            throw new IllegalStateException("Missing or broken apex design " + file, e);
        }
        return ApexDesign.read(json, idOf(file), PartDataLoader.INSTANCE);
    }
}
