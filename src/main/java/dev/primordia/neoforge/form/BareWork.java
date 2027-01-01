package dev.primordia.neoforge.form;

import dev.primordia.core.genome.Genome;
import dev.primordia.core.work.BodyWork;
import dev.primordia.core.work.BodyWork.Kind;
import dev.primordia.neoforge.data.PartDataLoader;
import dev.primordia.neoforge.stage.Stages;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.protocol.game.ClientboundLevelEventPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.CommonHooks;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/** A player's body breaking blocks with no tool in hand: {@link BodyWork} at Minecraft's blocks (docs/body-work.md). */
public final class BareWork {
    private BareWork() {}

    /** The block each player last began to break by hand, so that moves which ask whether a block may go don't cost the hunger of digging it. */
    private static final ServerScoped<Map<UUID, BlockPos>> struck = ServerScoped.perPlayer(HashMap::new); // memory-only: what is being broken right now

    /** A block a tall body broke, whose neighbour above goes with it once it is gone. */
    private record Above(ServerPlayer by, ServerLevel level, BlockPos first, BlockState was, float hard, Kind kind) {}

    private static final ServerScoped<List<Above>> above = ServerScoped.of(ArrayList::new); // memory-only: until the end of this tick

    /** What Minecraft takes for a block broken by hand. */
    static final float PLAIN = 0.005f;

    static void register() {
        NeoForge.EVENT_BUS.addListener(BareWork::harvest);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, BareWork::strike);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, BareWork::broke);
        NeoForge.EVENT_BUS.addListener(BareWork::takeAbove);
        Grazes.register();
    }

    /** The kinds of work a block is for. */
    public static Set<Kind> kinds(BlockState s) {
        Set<Kind> out = EnumSet.noneOf(Kind.class);
        if (s.is(BlockTags.MINEABLE_WITH_SHOVEL)) out.add(Kind.EARTH);
        if (s.is(BlockTags.MINEABLE_WITH_AXE)) out.add(Kind.WOOD);
        if (s.is(BlockTags.MINEABLE_WITH_PICKAXE)) out.add(Kind.STONE);
        // Besides what a hoe is for, what shears or a sword go through fast.
        if (s.is(BlockTags.MINEABLE_WITH_HOE) || s.is(BlockTags.LEAVES) || s.is(BlockTags.CROPS) || s.is(BlockTags.SWORD_EFFICIENT) || s.is(BlockTags.WOOL)
                || s.is(Blocks.VINE) || s.is(Blocks.GLOW_LICHEN) || s.is(Blocks.COBWEB)) out.add(Kind.PLANTS);
        return out;
    }

    static boolean holdsTool(Player p) { return p.getMainHandItem().get(DataComponents.TOOL) != null; }

    /** What this player's body can do to blocks; nothing without a creature's body, or as a Spawnling. */
    public static Map<Kind, Integer> of(Player p) {
        Optional<Genome> g = Forms.genome(p);
        return g.isEmpty() || Stages.isSpawnling(p) ? Map.of() : BodyWork.of(g.get(), PartDataLoader.INSTANCE);
    }

    /** The work this player's body does on a block right now: empty with a tool in hand, or with no part for it. */
    public static Optional<Kind> at(Player p, BlockState s) {
        return holdsTool(p) ? Optional.empty() : BodyWork.best(of(p), kinds(s));
    }

    private static void harvest(PlayerEvent.HarvestCheck e) {
        if (e.canHarvest()) return;
        BlockState s = e.getTargetBlock();
        if (BodyWork.harvests(holdsTool(e.getEntity()), of(e.getEntity()), kinds(s), s.is(BlockTags.INCORRECT_FOR_STONE_TOOL))) e.setCanHarvest(true);
    }

    private static void strike(PlayerInteractEvent.LeftClickBlock e) {
        if (e.getEntity() instanceof ServerPlayer p && e.getAction() == PlayerInteractEvent.LeftClickBlock.Action.START) struck.get().put(p.getUUID(), e.getPos().immutable());
    }

    /** Last, and never for a break that a claim or anything else has stopped. */
    private static void broke(BlockEvent.BreakEvent e) {
        if (!(e.getPlayer() instanceof ServerPlayer p) || p.isCreative() || !e.getPos().equals(struck.get().get(p.getUUID()))) return;
        struck.get().remove(p.getUUID());
        // What comes off at a touch takes no work.
        float hard = e.getState().getDestroySpeed(e.getLevel(), e.getPos());
        Kind kind = hard > 0 ? at(p, e.getState()).orElse(null) : null;
        if (kind == null) return;
        p.causeFoodExhaustion(BodyWork.EXHAUSTION);
        above.get().add(new Above(p, p.serverLevel(), e.getPos().immutable(), e.getState(), hard, kind));
    }

    /** At the end of the tick, when the first is gone and whatever hung on it has dropped: two at once could drop something twice. */
    private static void takeAbove(ServerTickEvent.Post e) {
        List<Above> all = above.get();
        if (all.isEmpty()) return;
        List<Above> now = List.copyOf(all);
        all.clear();
        for (Above a : now) {
            ServerPlayer p = a.by;
            if (p.isRemoved() || p.level() != a.level || a.level.getBlockState(a.first).is(a.was.getBlock())) continue;
            BlockPos up = a.first.above();
            BlockState s = a.level.getBlockState(up);
            if (s.hasBlockEntity() || Forms.genome(p).isEmpty() || !BodyWork.takesAbove(Forms.fit(Forms.genome(p).get()).height(), a.hard, s.getDestroySpeed(a.level, up), kinds(s).contains(a.kind), gets(p, s))) continue;
            take(p, up, a.kind);
        }
    }

    // ---- blocks that go with one ----------------------------------------------------------------------------------------

    static boolean gets(ServerPlayer p, BlockState s) { return BodyWork.harvests(holdsTool(p), of(p), kinds(s), s.is(BlockTags.INCORRECT_FOR_STONE_TOOL)); }

    /** Breaking {@code at} from here on is no digging by hand. */
    static void noDigging(ServerPlayer p, BlockPos at) { struck.get().remove(p.getUUID(), at); }

    /** Whether the player may break a block: claims and everything else that guards one are asked as for a break by hand. */
    static boolean may(ServerPlayer p, BlockPos at, BlockState s) {
        noDigging(p, at);
        return !CommonHooks.fireBlockBreak(p.serverLevel(), p.gameMode.getGameModeForPlayer(), p, at, s).isCanceled();
    }

    /**
     * Breaks one more block with the body, as the player's own game would: with the same leave, drops and hunger.
     *
     * @param kind the work that does it
     * @return whether it went
     */
    static boolean take(ServerPlayer p, BlockPos at, Kind kind) {
        ServerLevel level = p.serverLevel();
        BlockState s = level.getBlockState(at);
        if (p.isCreative() || s.getDestroySpeed(level, at) < 0 || !kinds(s).contains(kind) || !gets(p, s)) return false;
        noDigging(p, at);
        if (!p.gameMode.destroyBlock(at)) return false;
        p.connection.send(new ClientboundLevelEventPacket(2001, at, Block.getId(s), false)); // the others are told by the break itself
        p.causeFoodExhaustion(BodyWork.EXHAUSTION);
        return true;
    }
}
