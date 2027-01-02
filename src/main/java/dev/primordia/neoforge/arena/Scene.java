package dev.primordia.neoforge.arena;

import dev.primordia.core.arena.ColosseumLand;
import dev.primordia.core.arena.ColosseumPlan;
import dev.primordia.core.crown.ArenaRules;
import net.minecraft.Util;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;

/** One fight's own colosseum (docs/championships.md): its ground, who fights there and who watches. {@link Scenes} brings them there and home. */
public final class Scene {
    /** What goes on in it. */
    public interface Fight {
        /** The fighter stands in it. */
        void ready(Scene s);

        /** The fighter goes home before {@link Scene#finish}: by their own wish, by logging out, or because they fell. Never called for a server that stops. */
        void left(ServerPlayer p, boolean fell);

        /** It couldn't be made, or the fighter couldn't come. {@code p} is null for one who isn't there. */
        void failed(@Nullable ServerPlayer p);

        /** Everybody has gone home, and what is left in it goes next. */
        void closed(Scene s);
    }

    enum Phase { MAKING, LOADING, OPEN }

    final UUID id = UUID.randomUUID();
    public final UUID city, fighter;
    public final ColosseumLand land;
    final Fight fight;
    final CompletableFuture<ArenaChunks.Ground> making;
    final long asked = Util.getMillis();
    Phase phase = Phase.MAKING;
    int ticks;
    @Nullable ArenaWorld.Spot spot;
    @Nullable ColosseumPlan plan;
    /** Those who watch or are to be brought to, with the number of their seat. Its fighter is one of them while a hero fights for them. */
    final Map<UUID, Integer> watchers = new LinkedHashMap<>();
    /** Everyone who is there now. */
    final Set<UUID> here = new HashSet<>();
    /** Whether blows count now. */
    private boolean on;
    private boolean lifted;
    /** Ticks until everybody goes home, or -1 while it isn't over. */
    int closing = -1;

    Scene(UUID city, UUID fighter, ColosseumLand land, Fight fight, CompletableFuture<ArenaChunks.Ground> making) {
        this.city = city;
        this.fighter = fighter;
        this.land = land;
        this.fight = fight;
        this.making = making;
    }

    ChunkPos centre() { return new ChunkPos(ArenaRules.middle(spot.slot()) >> 4, 0); }

    boolean holds(BlockPos at) { return spot != null && ArenaRules.slot(at.getX(), at.getZ()) == spot.slot(); }

    public ColosseumPlan plan() { return plan; }

    public ServerLevel level() { return spot.level(); }

    /** Whether the fighter is there and it isn't over. */
    public boolean open() { return phase == Phase.OPEN && closing < 0; }

    /** Where a spot of the plan is in the world. */
    public Vec3 at(double x, double y, double z) { return new Vec3(ArenaRules.middle(spot.slot()) + x, ArenaRules.FLOOR + y, z); }

    /** A place in the world as the plan counts it. */
    public Vec3 inPlan(Vec3 world) { return world.subtract(ArenaRules.middle(spot.slot()), ArenaRules.FLOOR, 0); }

    public BlockPos seat(ColosseumPlan.Seat s) { return BlockPos.containing(at(s.x(), s.y(), s.z())); }

    /** Runs what puts creatures here. None gets in any other way. */
    public <T> T letIn(Supplier<T> by) { return spot.level().letIn(by); }

    /** Takes the lid off the sand for a race through the air, or puts it back ({@link ColosseumPlan#lifts}). */
    public void lift(boolean off) {
        if (off == lifted || plan == null) return;
        lifted = off;
        int wide = (int) ColosseumPlan.LONG + 1, deep = (int) ColosseumPlan.SHORT + 1;
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        for (int x = -wide; x <= wide; x++) for (int z = -deep; z <= deep; z++) for (int y = plan.floor(x, z); y <= ColosseumPlan.LIFTED; y++)
            if (plan.lifts(x, y, z)) spot.level().change(at.set(ArenaRules.middle(spot.slot()) + x, ArenaRules.FLOOR + y, z), (off ? Blocks.AIR : Blocks.BARRIER).defaultBlockState());
    }

    public boolean lifted() { return lifted; }

    /** Blows count from now on, or no longer. */
    public void fighting(boolean on) { this.on = on; }

    boolean fighting() { return on && closing < 0; }

    /** It is over. Everybody may look round for so many ticks. */
    public void finish(int ticks) {
        on = false;
        if (closing < 0) closing = ticks;
    }

    /** Every creature that is in it. */
    List<Entity> creatures() {
        List<Entity> out = new java.util.ArrayList<>();
        for (Entity e : spot.level().getAllEntities()) if (!(e instanceof ServerPlayer) && holds(e.blockPosition())) out.add(e);
        return out;
    }
}
