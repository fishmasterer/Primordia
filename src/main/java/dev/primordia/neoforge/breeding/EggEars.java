package dev.primordia.neoforge.breeding;

import dev.primordia.core.breeding.EggCalling;
import dev.primordia.core.job.JobCatalogue;
import dev.primordia.core.sim.Roles;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.ClipBlockStateContext;
import net.minecraft.world.level.block.BellBlock;
import net.minecraft.world.level.block.ComposterBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gameevent.BlockPositionSource;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.level.gameevent.GameEventListener;
import net.minecraft.world.level.gameevent.PositionSource;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;

/** An egg hears what a sculk sensor does, through the game's own events, and wool between them keeps it out ({@link EggCalling}). */
final class EggEars implements GameEventListener {
    private final EggBlockEntity egg;
    private final PositionSource source;

    EggEars(EggBlockEntity egg) {
        this.egg = egg;
        this.source = new BlockPositionSource(egg.getBlockPos());
    }

    @Override
    public PositionSource getListenerSource() { return source; }

    @Override
    public int getListenerRadius() { return EggCalling.RANGE; }

    @Override
    public boolean handleGameEvent(ServerLevel level, Holder<GameEvent> event, GameEvent.Context context, Vec3 at) {
        if (!egg.listens()) return false;
        String job = job(event, context.affectedState() != null ? context.affectedState() : level.getBlockState(BlockPos.containing(at)));
        if (job == null || muffled(level, at, egg.getBlockPos().getCenter())) return false;
        return egg.hear(level, job);
    }

    /** The Nest job this is the sound of, or null. */
    @Nullable
    static String job(Holder<GameEvent> e, BlockState block) {
        if (e.is(GameEvent.BLOCK_CHANGE)) return block.getBlock() instanceof BellBlock ? Roles.GUARD : block.getBlock() instanceof ComposterBlock ? Roles.GATHERER : null;
        if (e.is(GameEvent.BLOCK_PLACE) || e.is(GameEvent.BLOCK_DESTROY)) return block.is(BlockTags.CROPS) ? Roles.GATHERER : Roles.BUILDER;
        if (e.is(GameEvent.CONTAINER_OPEN) || e.is(GameEvent.CONTAINER_CLOSE)) return JobCatalogue.HAULER;
        if (e.is(GameEvent.PROJECTILE_LAND) || e.is(GameEvent.ENTITY_DIE)) return Roles.HUNTER;
        if (e.is(GameEvent.NOTE_BLOCK_PLAY) || e.is(GameEvent.INSTRUMENT_PLAY)) return JobCatalogue.SCOUT;
        if (e.is(GameEvent.EAT) || e.is(GameEvent.DRINK)) return JobCatalogue.HEALER;
        return null;
    }

    /** As a sculk sensor asks it: wool on every line from the sound to the egg. */
    private static boolean muffled(ServerLevel level, Vec3 from, Vec3 to) {
        Vec3 middle = BlockPos.containing(from).getCenter();
        for (Direction d : Direction.values())
            if (level.isBlockInLine(new ClipBlockStateContext(middle.relative(d, 1e-5), to, s -> s.is(BlockTags.OCCLUDES_VIBRATION_SIGNALS))).getType() != HitResult.Type.BLOCK) return false;
        return true;
    }
}
