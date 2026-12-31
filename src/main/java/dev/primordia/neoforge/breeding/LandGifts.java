package dev.primordia.neoforge.breeding;

import dev.primordia.core.breeding.EggBuild;
import dev.primordia.core.breeding.LandGift;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.GenomeEdits;
import dev.primordia.core.part.PartTiers;
import dev.primordia.neoforge.data.Evolution;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

/** The world's side of {@link LandGift}: what stands round an egg, lightning, and what a hatchling remembers of it. */
public final class LandGifts {
    private LandGifts() {}

    /** On a creature: what the land gave it, the eyes that took the place of, and how thick it would have been. */
    private static final String KEY = "PrimordiaLand";

    public static void register() {
        NeoForge.EVENT_BUS.addListener((EntityJoinLevelEvent e) -> {
            if (e.getLevel() instanceof ServerLevel level && e.getEntity() instanceof LightningBolt bolt) struck(level, bolt.blockPosition());
        });
    }

    /** Eggs near a strike take it, if they are still in their first third. A channeling trident's counts too. */
    public static void struck(ServerLevel level, BlockPos at) {
        int r = LandGift.STRIKE_RANGE;
        if (!level.hasChunksAt(at.offset(-r, -r, -r), at.offset(r, r, r))) return;
        for (BlockPos p : BlockPos.betweenClosed(at.offset(-r, -r, -r), at.offset(r, r, r)))
            if (level.getBlockState(p).getBlock() instanceof EggBlock && level.getBlockEntity(p) instanceof EggBlockEntity egg) egg.struck(level);
    }

    public static LandGift.Spot spot(Level level, BlockPos egg) {
        int cold = 0, water = 0;
        boolean fire = false;
        int r = LandGift.RANGE;
        for (BlockPos p : BlockPos.betweenClosed(egg.offset(-r, -1, -r), egg.offset(r, 1, r))) {
            BlockState s = level.getBlockState(p);
            if (s.is(BlockTags.SNOW) || s.is(BlockTags.ICE)) cold++;
            else if (s.getFluidState().is(FluidTags.WATER)) water++;
            fire |= burns(s);
        }
        boolean dark = level.getBrightness(LightLayer.SKY, egg) <= LandGift.DARK && level.getBrightness(LightLayer.BLOCK, egg) <= LandGift.DARK;
        return new LandGift.Spot(cold, water, fire, dark);
    }

    /** Fire, lava, magma or a lit campfire. */
    static boolean burns(BlockState s) {
        return s.is(BlockTags.FIRE) || s.is(Blocks.LAVA) || s.is(Blocks.MAGMA_BLOCK)
                || s.getBlock() instanceof CampfireBlock && CampfireBlock.isLitCampfire(s);
    }

    /** Whether they have found the part, at any tier. */
    static boolean found(ServerPlayer p, LandGift gift) {
        return Evolution.get(p).unlockedParts().stream().anyMatch(id -> PartTiers.baseOf(id).equals(gift.part));
    }

    static ParticleOptions sign(LandGift gift) {
        return switch (gift) {
            case FUR -> ParticleTypes.SNOWFLAKE;
            case GILLS -> ParticleTypes.SPLASH;
            case NIGHT_EYES -> ParticleTypes.GLOW;
            case SPARK -> ParticleTypes.ELECTRIC_SPARK;
        };
    }

    static ParticleOptions sign(EggBuild build) {
        return build == EggBuild.SLIMMER ? ParticleTypes.SMALL_FLAME : ParticleTypes.SNOWFLAKE;
    }

    /** Notes on a hatchling how thick it would have been. */
    static void markBuild(CompoundTag creature, double radius) {
        CompoundTag t = creature.getCompound(KEY); // a new one if it has none
        t.putDouble("Radius", radius);
        creature.put(KEY, t);
    }

    /** Notes on a hatchling what the land gave it. */
    static void mark(CompoundTag creature, LandGift gift, List<String> was) {
        CompoundTag t = new CompoundTag();
        t.putString("Gift", gift.id);
        ListTag ids = new ListTag();
        for (String id : was) ids.add(StringTag.valueOf(id));
        t.put("Was", ids);
        creature.put(KEY, t);
    }

    /** What the land gave a creature that its young are not born with. */
    static Optional<LandGift> gift(CompoundTag creature) {
        return LandGift.byId(creature.getCompound(KEY).getString("Gift"));
    }

    /** What a pair's young may make their own: what either parent took. */
    static List<String> lines(CompoundTag a, CompoundTag b) {
        return Stream.of(gift(a), gift(b)).flatMap(Optional::stream).map(g -> g.id).distinct().toList();
    }

    /** The body without what its egg took from the place it lay. */
    public static Genome born(CompoundTag creature, Genome body) {
        if (!creature.contains(KEY, Tag.TAG_COMPOUND)) return body;
        CompoundTag t = creature.getCompound(KEY);
        if (t.contains("Radius")) body = GenomeEdits.reshape(body, body.spineLength(), t.getDouble("Radius"));
        List<String> was = new ArrayList<>();
        for (Tag id : t.getList("Was", Tag.TAG_STRING)) was.add(id.getAsString());
        LandGift gift = LandGift.byId(t.getString("Gift")).orElse(null);
        return gift == null ? body : gift.without(body, was);
    }
}
