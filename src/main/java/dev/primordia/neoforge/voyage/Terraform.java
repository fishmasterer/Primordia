package dev.primordia.neoforge.voyage;

import com.mojang.serialization.MapCodec;
import dev.primordia.core.civ.Town;
import dev.primordia.core.voyage.Outpost;
import dev.primordia.core.voyage.Planet;
import dev.primordia.core.voyage.TerraRules;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.commands.FillBiomeCommand;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredItem;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Terraforming, in the world ({@link TerraRules}). An Emitter is a block a pilot stands within reach of their town's
 * outpost. Every dawn each one (up to three) moves the land a point towards Living. As the stages come, the air
 * round the Outpost block shifts biome chunk by chunk, the ground turns to soil, then grass, then flowers and
 * saplings, the colony makes more, and at Living the planet's hazards stop inside the green. The world only changes
 * while its chunks are loaded; the points keep counting while everyone is away.
 */
public final class Terraform {
    private Terraform() {}

    public static final DeferredBlock<EmitterBlock> EMITTER = Voyage.BLOCKS.register("emitter",
            () -> new EmitterBlock(BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_LIGHT_GREEN).strength(3f, 1200f)
                    .sound(SoundType.METAL).lightLevel(s -> 10)));
    public static final DeferredItem<BlockItem> EMITTER_ITEM = Voyage.ITEMS.register("emitter",
            () -> new BlockItem(EMITTER.get(), new Item.Properties()));

    /** The recipe a pilot learns when their town founds an outpost. */
    static final ResourceLocation RECIPE = ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "emitter");
    /** The world only greens while somebody is this close to see it. */
    static final int WATCHED = 128;
    /** Saplings and flowers keep this far from the Outpost block, off the plots. */
    static final int CLEAR = 26;

    static void register() {
        // the block and item above register with Voyage's registers when this class loads
    }

    // ---- emitters ---------------------------------------------------------------------------------------------

    /** The outpost an Emitter at this spot works for. */
    static Optional<Outpost> ownerOf(MinecraftServer server, String dim, BlockPos pos) {
        long key = pos.asLong();
        for (Outpost o : Voyage.Data.get(server).allOutposts()) if (o.dim().equals(dim) && o.emitters().contains(key)) return Optional.of(o);
        return Optional.empty();
    }

    /** A pilot stood an Emitter: it joins their town's outpost here if it is within reach. Returns whether it joined. */
    public static boolean placed(ServerPlayer p, ServerLevel level, BlockPos pos) {
        if (ownerOf(p.server, Voyage.dim(level), pos).isPresent()) return true;
        Optional<Outpost> here = Outposts.here(p, level);
        if (here.isEmpty() || here.get().distanceSq(pos.getX(), pos.getZ()) > (double) TerraRules.REACH * TerraRules.REACH) {
            Notify.bar(p, Notify.Tone.DANGER, "voyage.terra.too_far", TerraRules.REACH);
            return false;
        }
        Outpost o = here.get();
        List<Long> next = new ArrayList<>(o.emitters());
        next.add(pos.asLong());
        o = o.withEmitters(next);
        Voyage.Data.get(p.server).putOutpost(o);
        level.playSound(null, pos, PrimordiaSounds.STAGE_ADVANCE.get(), SoundSource.BLOCKS, 0.6f, 1.4f);
        level.sendParticles(ParticleTypes.HAPPY_VILLAGER, pos.getX() + 0.5, pos.getY() + 1.2, pos.getZ() + 0.5, 20, 0.6, 0.6, 0.6, 0);
        if (next.size() > TerraRules.MAX_EMITTERS) Notify.bar(p, Notify.Tone.NOTE, "voyage.terra.spare", TerraRules.MAX_EMITTERS);
        else status(p, o);
        return true;
    }

    static void removed(MinecraftServer server, String dim, BlockPos pos) {
        ownerOf(server, dim, pos).ifPresent(o -> {
            List<Long> next = new ArrayList<>(o.emitters());
            next.remove(Long.valueOf(pos.asLong()));
            Voyage.Data.get(server).putOutpost(o.withEmitters(next));
        });
    }

    /** What the outpost's land is like and what comes next, in chat. */
    static void status(ServerPlayer p, Outpost o) {
        TerraRules.Stage s = o.stage();
        Notify.chat(p, Notify.Tone.NEWS, "voyage.terra.status", s.title, o.terra(), TerraRules.Stage.LIVING.points,
                TerraRules.working(o.emitters().size()), TerraRules.MAX_EMITTERS, s.gives);
        int dawns = TerraRules.dawnsToNext(o.terra(), o.emitters().size());
        if (s == TerraRules.Stage.LIVING) Notify.chat(p, Notify.Tone.NOTE, "voyage.terra.done");
        else if (dawns < 0) Notify.chat(p, Notify.Tone.NOTE, "voyage.terra.how", TerraRules.REACH);
        else Notify.chat(p, Notify.Tone.NOTE, "voyage.terra.next", s.next().title, dawns, s.next().gives);
    }

    // ---- the clock --------------------------------------------------------------------------------------------

    /** A dawn: the Emitters move the land on, and the town hears when a stage comes. */
    static Outpost dawn(MinecraftServer server, Outpost o, long days) {
        int points = TerraRules.dawn(o.terra(), o.emitters().size(), days);
        if (points == o.terra()) return o;
        Outpost next = o.withTerra(points);
        if (next.stage() != o.stage()) Outposts.town(server, o).ifPresent(t -> Notify.chatAll(server, RivalCities.members(server, t), Notify.Tone.NEWS,
                "voyage.terra.stage", Planets.get(o.planet()).map(Planet::name).orElse(o.planet()), next.stage().title, next.stage().gives));
        return next;
    }

    /** Every five seconds at a loaded outpost: the air shifts a little further out and the ground greens. */
    static Outpost pass(ServerLevel level, Outpost seen) {
        Outpost o = seen;
        TerraRules.Stage stage = o.stage();
        if (stage == TerraRules.Stage.BARREN) return o;
        BlockPos centre = Outposts.pos(o);
        List<int[]> cells = TerraRules.cells(stage);
        if (o.shifted() < cells.size()) {
            Optional<Holder.Reference<Biome>> biome = level.registryAccess().registryOrThrow(Registries.BIOME)
                    .getHolder(ResourceKey.create(Registries.BIOME, ResourceLocation.parse(stage.biome)));
            int done = o.shifted();
            for (int n = 0; n < TerraRules.CELLS_A_PASS && done < cells.size() && biome.isPresent(); n++) {
                int cx = (centre.getX() >> 4) + cells.get(done)[0], cz = (centre.getZ() >> 4) + cells.get(done)[1];
                if (!level.hasChunk(cx, cz)) break;
                int low = Math.max(level.getMinBuildHeight(), centre.getY() - 32), high = Math.min(level.getMaxBuildHeight() - 1, centre.getY() + 63);
                var result = FillBiomeCommand.fill(level, new BlockPos(cx << 4, low, cz << 4), new BlockPos((cx << 4) + 15, high, (cz << 4) + 15), biome.get());
                if (result.right().isPresent()) break;
                done++;
            }
            if (done != o.shifted()) {
                o = o.withShifted(done);
                Voyage.Data.get(level.getServer()).putOutpost(o);
            }
        }
        if (level.getNearestPlayer(centre.getX(), centre.getY(), centre.getZ(), WATCHED, false) == null) return o;
        RandomSource random = level.random;
        int reach = stage.blocks();
        for (int n = 0; n < TerraRules.SPOTS_A_PASS; n++)
            green(level, centre, stage, centre.getX() + random.nextInt(reach * 2 + 1) - reach, centre.getZ() + random.nextInt(reach * 2 + 1) - reach, random);
        for (long e : o.emitters()) {
            BlockPos at = BlockPos.of(e);
            if (level.isLoaded(at)) level.sendParticles(ParticleTypes.HAPPY_VILLAGER, at.getX() + 0.5, at.getY() + 1.3, at.getZ() + 0.5, 6, 0.5, 0.5, 0.5, 0);
        }
        return o;
    }

    /** Ground the Emitters can turn: bare natural ground, never anything a player built with. */
    static boolean bare(BlockState s) {
        return s.is(BlockTags.DIRT) || s.is(BlockTags.BASE_STONE_OVERWORLD) || s.is(BlockTags.BASE_STONE_NETHER) || s.is(BlockTags.SAND)
                || s.is(BlockTags.TERRACOTTA) || s.is(Blocks.END_STONE) || s.is(Blocks.GRAVEL) || s.is(Blocks.SNOW_BLOCK) || s.is(Blocks.SANDSTONE)
                || s.is(Blocks.RED_SANDSTONE) || s.is(Blocks.CALCITE) || s.is(Blocks.MAGMA_BLOCK) || s.is(Blocks.PACKED_ICE)
                // The planets' stamps and regions lay these (docs/planet-terrain-plan.md).
                || s.is(Blocks.SMOOTH_BASALT) || s.is(Blocks.DRIPSTONE_BLOCK) || s.is(Blocks.PACKED_MUD) || s.is(Blocks.SMOOTH_SANDSTONE) || s.is(Blocks.BLUE_ICE);
    }

    /** Greens one spot of ground, if it is inside the stage's reach, loaded and bare. Returns whether it changed. */
    static boolean green(ServerLevel level, BlockPos centre, TerraRules.Stage stage, int x, int z, RandomSource random) {
        double dx = x - centre.getX(), dz = z - centre.getZ();
        if (!TerraRules.inside(stage, dx * dx + dz * dz) || !level.hasChunk(x >> 4, z >> 4)) return false;
        BlockPos ground = new BlockPos(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) - 1, z);
        BlockState on = level.getBlockState(ground);
        if (!bare(on)) return false;
        BlockPos above = ground.above();
        BlockState over = level.getBlockState(above);
        if (!over.isAir() && !over.is(Blocks.SNOW)) return false;
        TerraRules.Growth g = TerraRules.growth(stage, random.nextInt(100));
        if (g == TerraRules.Growth.NONE) return false;
        boolean changed = false;
        if (g == TerraRules.Growth.SOIL) {
            if (!on.is(BlockTags.DIRT)) changed = level.setBlockAndUpdate(ground, Blocks.DIRT.defaultBlockState());
            return changed;
        }
        if (over.is(Blocks.SNOW)) level.setBlockAndUpdate(above, Blocks.AIR.defaultBlockState());
        if (!on.is(Blocks.GRASS_BLOCK)) changed = level.setBlockAndUpdate(ground, Blocks.GRASS_BLOCK.defaultBlockState());
        boolean off = Math.max(Math.abs(dx), Math.abs(dz)) > CLEAR;
        Block top = switch (g) {
            case GRASS_AND_BLADES -> Blocks.SHORT_GRASS;
            case GRASS_AND_FLOWER -> off ? FLOWERS[random.nextInt(FLOWERS.length)] : Blocks.SHORT_GRASS;
            case GRASS_AND_SAPLING -> off ? (random.nextBoolean() ? Blocks.OAK_SAPLING : Blocks.BIRCH_SAPLING) : null;
            default -> null;
        };
        if (top != null) changed |= level.setBlockAndUpdate(above, top.defaultBlockState());
        return changed;
    }

    private static final Block[] FLOWERS = {Blocks.DANDELION, Blocks.POPPY, Blocks.AZURE_BLUET, Blocks.CORNFLOWER, Blocks.OXEYE_DAISY};

    /** Whether a player stands inside a Living outpost's green, where the planet's hazards have stopped. */
    static boolean living(ServerPlayer p) {
        String dim = Voyage.dim(p.level());
        for (Outpost o : Voyage.Data.get(p.server).allOutposts())
            if (o.dim().equals(dim) && o.stage().shelters() && TerraRules.inside(o.stage(), o.distanceSq(p.getX(), p.getZ()))) return true;
        return false;
    }

    // ---- the block --------------------------------------------------------------------------------------------

    /** The Emitter: stand it within reach of your outpost and the land round the outpost changes, dawn by dawn. */
    public static class EmitterBlock extends Block {
        public static final MapCodec<EmitterBlock> CODEC = simpleCodec(EmitterBlock::new);

        public EmitterBlock(Properties props) {
            super(props);
        }

        @Override
        protected MapCodec<? extends Block> codec() {
            return CODEC;
        }

        @Override
        public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity by, ItemStack stack) {
            if (by instanceof ServerPlayer p && level instanceof ServerLevel sl) placed(p, sl, pos);
        }

        @Override
        protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState now, boolean moved) {
            if (!now.is(this) && level instanceof ServerLevel sl) removed(sl.getServer(), Voyage.dim(sl), pos);
            super.onRemove(state, level, pos, now, moved);
        }

        @Override
        protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
            if (player instanceof ServerPlayer p && level instanceof ServerLevel sl) {
                Optional<Outpost> o = ownerOf(p.server, Voyage.dim(sl), pos);
                if (o.isPresent()) status(p, o.get());
                else placed(p, sl, pos);
            }
            return InteractionResult.sidedSuccess(level.isClientSide);
        }

        @Override
        public void appendHoverText(ItemStack stack, Item.TooltipContext ctx, List<net.minecraft.network.chat.Component> lines, net.minecraft.world.item.TooltipFlag flag) {
            lines.add(Notify.text("voyage.terra.tip").withStyle(net.minecraft.ChatFormatting.GRAY));
        }
    }

    // ---- for tests --------------------------------------------------------------------------------------------

    /** Runs dawns and then passes until the air has shifted, as time would. */
    public static Outpost forTestsGrow(MinecraftServer server, ServerLevel level, Outpost o, int days) {
        Voyage.Data d = Voyage.Data.get(server);
        Outpost now = dawn(server, Outposts.current(server, o), days);
        d.putOutpost(now);
        for (int i = 0; i < 40 && now.shifted() < TerraRules.cells(now.stage()).size(); i++) {
            Outpost after = pass(level, now);
            if (after.shifted() == now.shifted()) break;
            now = after;
        }
        return now;
    }

    public static boolean forTestsGreen(ServerLevel level, Outpost o, int x, int z) {
        return green(level, Outposts.pos(o), o.stage(), x, z, level.random);
    }

    public static boolean forTestsLiving(ServerPlayer p) {
        return living(p);
    }
}
