package dev.primordia.neoforge.dwell;

import dev.primordia.core.claim.ClaimAction;
import dev.primordia.core.companion.Abilities;
import dev.primordia.core.dwell.BurrowRules;
import dev.primordia.core.dwell.BurrowRules.Way;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.claim.Claims;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.form.Forms;
import dev.primordia.neoforge.home.SpiceRoots;
import dev.primordia.neoforge.stage.Stages;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import dev.primordia.neoforge.wild.CaveMeals;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.BrushableBlock;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.CommonHooks;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.Tags;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Burrowing: while a player whose body digs holds the key, the soft ground ahead gives way block by block ({@link BurrowRules}).
 * The limits are the boring wagon's: natural ground only, clear of anything built, and never on somebody else's land. The earth is
 * pushed aside, so nothing drops.
 */
public final class Burrowing {
    private Burrowing() {}

    /** What gives way: earth, sand, gravel, clay, mud and moss. */
    public static final TagKey<Block> SOFT = TagKey.create(Registries.BLOCK, ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "burrows"));
    /** What grows in caves by itself, which is no sign of anybody. */
    public static final TagKey<Block> CAVE_GROWN = TagKey.create(Registries.BLOCK, ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "cave_grown"));

    /** Why it doesn't dig on. The words are {@code dwell.burrow.<name>}. */
    public enum No { HARD, BUILT, LAND, FLUID }

    /** Client to server: the key went down, or came up. */
    public record Held(boolean held) implements CustomPacketPayload {
        public static final Type<Held> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "burrow"));
        public static final StreamCodec<ByteBuf, Held> STREAM_CODEC = ByteBufCodecs.BOOL.map(Held::new, Held::held);

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** Who holds the key, and for how many ticks they have been at the block ahead. */
    private static final ServerScoped<Map<UUID, Integer>> digging = ServerScoped.perPlayer(HashMap::new); // memory-only: a key held down

    public static void register(IEventBus modBus) {
        modBus.addListener((RegisterPayloadHandlersEvent e) -> e.registrar("1").playToServer(Held.TYPE, Held.STREAM_CODEC,
                (msg, ctx) -> ctx.enqueueWork(() -> { if (ctx.player() instanceof ServerPlayer p) hold(p, msg.held()); })));
        NeoForge.EVENT_BUS.addListener((PlayerTickEvent.Post e) -> { if (e.getEntity() instanceof ServerPlayer p) tick(p); });
    }

    public static void hold(ServerPlayer p, boolean held) {
        if (held) digging.get().putIfAbsent(p.getUUID(), 0);
        else digging.get().remove(p.getUUID());
    }

    private static boolean can(ServerPlayer p) {
        return p.isAlive() && !p.isSpectator() && p.mayBuild() && Forms.has(p, Abilities.DIG) && !Stages.isSpawnling(p) && !Forms.isDowned(p) && !p.isPassenger() && !p.getAbilities().flying;
    }

    /** A tick of holding the key. */
    public static void tick(ServerPlayer p) {
        Integer at = digging.get().get(p.getUUID());
        if (at == null) return;
        if (!can(p)) {
            digging.get().put(p.getUUID(), 0);
            return;
        }
        ServerLevel level = p.serverLevel();
        List<BlockPos> ahead = ahead(p);
        BlockPos first = ahead.stream().filter(b -> !open(level.getBlockState(b))).findFirst().orElse(null);
        if (first == null) { // it is open there: it walks on
            digging.get().put(p.getUUID(), 0);
            return;
        }
        if (at == 0) {
            No no = refusal(p, ahead);
            if (no != null) {
                if (p.tickCount % 20 == 0) Notify.bar(p, Notify.Tone.NOTE, "dwell.burrow." + no.name().toLowerCase(java.util.Locale.ROOT));
                return;
            }
        }
        BlockState earth = level.getBlockState(first);
        if (at % 4 == 0) {
            level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, earth), first.getX() + 0.5, first.getY() + 0.5, first.getZ() + 0.5, 8, 0.4, 0.4, 0.4, 0.05);
            level.playSound(null, first, earth.getSoundType().getHitSound(), SoundSource.PLAYERS, 0.5f, 0.7f);
        }
        if (at + 1 < BurrowRules.BLOCK_TICKS) {
            digging.get().put(p.getUUID(), at + 1);
            return;
        }
        digging.get().put(p.getUUID(), 0);
        dig(p);
    }

    /** Digs the block ahead at once, or says why not. */
    @Nullable
    public static No dig(ServerPlayer p) {
        ServerLevel level = p.serverLevel();
        List<BlockPos> ahead = ahead(p);
        No no = refusal(p, ahead);
        if (no != null) return no;
        for (BlockPos b : ahead) {
            BlockState s = level.getBlockState(b);
            if (!s.isAir() && CommonHooks.fireBlockBreak(level, p.gameMode.getGameModeForPlayer(), p, b, s).isCanceled()) return No.LAND;
        }
        BlockState earth = null;
        int top = ahead.stream().mapToInt(BlockPos::getY).max().orElse(0);
        // What would fall in from over it is packed first.
        for (BlockPos b : ahead) if (b.getY() == top) pack(level, b.above());
        for (BlockPos b : ahead) {
            BlockState s = level.getBlockState(b);
            if (s.isAir()) continue;
            if (!open(s)) earth = s;
            level.setBlock(b, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        }
        if (earth != null) level.playSound(null, p.blockPosition(), earth.getSoundType().getBreakSound(), SoundSource.PLAYERS, 0.9f, 0.8f);
        return null;
    }

    private static void pack(ServerLevel level, BlockPos over) {
        BlockState s = level.getBlockState(over);
        if (!(s.getBlock() instanceof FallingBlock) || !s.is(SOFT)) return;
        level.setBlock(over, (s.is(Blocks.RED_SAND) ? Blocks.RED_SANDSTONE : s.is(BlockTags.SAND) ? Blocks.SANDSTONE : Blocks.COARSE_DIRT).defaultBlockState(), Block.UPDATE_CLIENTS);
    }

    /** Whether a body walks through it. */
    private static boolean open(BlockState s) { return s.canBeReplaced() && s.getFluidState().isEmpty() || s.is(BlockTags.FLOWERS); }

    /** The blocks a body has to have open to come one block on, and the largest of the pack behind it. */
    static List<BlockPos> ahead(ServerPlayer p) {
        Way way = BurrowRules.way(p.getYRot(), p.getXRot());
        double wide = p.getBbWidth(), tall = p.getBbHeight();
        for (CreatureEntity c : p.level().getEntitiesOfClass(CreatureEntity.class, p.getBoundingBox().inflate(BurrowRules.PACK_NEAR), c -> c.isTame() && p.getUUID().equals(c.getOwnerUUID()) && c.followsOwner())) {
            wide = Math.max(wide, Math.min(BurrowRules.WIDEST, c.getBbWidth()));
            tall = Math.max(tall, Math.min(BurrowRules.TALLEST, c.getBbHeight()));
        }
        // From the middle of the block it stands in, so that a tunnel runs straight however its digger sways in it.
        double x = Math.floor(p.getX()) + 0.5, z = Math.floor(p.getZ()) + 0.5, y = Math.floor(p.getY() + 0.01), r = Math.max(0.3, wide / 2 - 0.01);
        AABB body = new AABB(x - r, y + 0.01, z - r, x + r, y + tall - 0.01, z + r);
        AABB to = body.move(way.dx(), way.dy(), way.dz());
        List<BlockPos> out = new ArrayList<>();
        for (BlockPos b : BlockPos.betweenClosed(BlockPos.containing(to.minX, to.minY, to.minZ), BlockPos.containing(to.maxX, to.maxY, to.maxZ))) out.add(b.immutable());
        if (way.dy() > 0) // room to step up
            for (BlockPos b : BlockPos.betweenClosed(BlockPos.containing(body.minX, body.maxY + 1, body.minZ), BlockPos.containing(body.maxX, body.maxY + 1, body.maxZ))) out.add(b.immutable());
        if (way.dy() < 0 && way.dx() + way.dz() != 0) // and head room to step down
            for (BlockPos b : BlockPos.betweenClosed(BlockPos.containing(to.minX, to.maxY + 1, to.minZ), BlockPos.containing(to.maxX, to.maxY + 1, to.maxZ))) out.add(b.immutable());
        return out;
    }

    /** Why these can't be dug, or null. */
    @Nullable
    static No refusal(ServerPlayer p, List<BlockPos> ahead) {
        ServerLevel level = p.serverLevel();
        for (BlockPos b : ahead) {
            BlockState s = level.getBlockState(b);
            if (!open(s) && (!s.is(SOFT) || s.getBlock() instanceof BrushableBlock)) return s.getFluidState().isEmpty() ? natural(s) ? No.HARD : No.BUILT : No.FLUID;
            if (!level.mayInteract(p, b) || !Claims.may(p, level.dimension(), b, ClaimAction.BREAK) || dev.primordia.neoforge.civ.war.SiegeGround.locked(level, b)) return No.LAND;
            for (Direction d : Direction.values()) if (!level.getFluidState(b.relative(d)).isEmpty() && !ahead.contains(b.relative(d))) return No.FLUID;
        }
        // All round but behind, where its own tunnel is, with what it has put up in there.
        Way way = BurrowRules.way(p.getYRot(), p.getXRot());
        int r = BurrowRules.CLEAR_OF_BUILT;
        AABB box = AABB.encapsulatingFullBlocks(ahead.getFirst(), ahead.getLast());
        BlockPos from = BlockPos.containing(box.minX - (way.dx() > 0 ? 0 : r), box.minY - r, box.minZ - (way.dz() > 0 ? 0 : r));
        BlockPos to = BlockPos.containing(box.maxX - 1 + (way.dx() < 0 ? 0 : r), box.maxY - 1 + (way.dy() < 0 && way.dx() + way.dz() == 0 ? 0 : r), box.maxZ - 1 + (way.dz() < 0 ? 0 : r));
        for (BlockPos b : BlockPos.betweenClosed(from, to)) if (!natural(level.getBlockState(b))) return No.BUILT;
        return null;
    }

    /** Ground, ore, air and what grows wild. */
    public static boolean natural(BlockState s) {
        return SpiceRoots.gives(s) || s.is(Tags.Blocks.ORES) || s.is(CAVE_GROWN) || s.is(SOFT) || s.is(Blocks.BEDROCK) || s.getBlock() instanceof BrushableBlock
                || s.is(CaveMeals.GRUB_NEST.get()) || s.is(CaveMeals.GRAZED.get());
    }
}
