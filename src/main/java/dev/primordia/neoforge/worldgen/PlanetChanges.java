package dev.primordia.neoforge.worldgen;

import com.mojang.serialization.Codec;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.entity.CreatureEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.ticks.LevelTicks;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.ChunkEvent;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

import java.util.function.BiConsumer;
import java.util.function.LongPredicate;
import java.util.function.Supplier;

/**
 * Which chunks of a planet people have changed, so that a prune ({@link PlanetFiles}) can throw the rest away
 * (docs/runtime-planets.md). The mark is saved inside the chunk it is about, so the two can never disagree, even after
 * a crash.
 *
 * <p>Losing something a player built is far worse than keeping a chunk too many. So every block change counts unless it
 * is known to be the planet's own doing: the last touches the game gives new ground, growth, what wild creatures do,
 * and scheduled ticks (flowing, falling) that began in a chunk nobody has changed.
 */
public final class PlanetChanges {
    private PlanetChanges() {}

    /** As the planet made it. */
    static final int UNTOUCHED = 0;
    /** Something flowed, fell or grew in from a changed chunk next door. It does not pass this on, so marks can't creep. */
    static final int SPILL = 1;
    /** Changed here. */
    static final int CHANGED = 2;

    private static final DeferredRegister<AttachmentType<?>> ATTACHMENTS = DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES, Primordia.MODID);
    public static final Codec<Integer> CODEC = dev.primordia.neoforge.save.Versioned.codec(Codec.INT.fieldOf("mark").codec(), dev.primordia.neoforge.save.SaveFormats.PLANET_CHUNK);
    /** A chunk of a runtime planet: {@link #UNTOUCHED}, {@link #SPILL} or {@link #CHANGED}. Chunks saved before there was a mark have none. */
    private static final Supplier<AttachmentType<Integer>> MARK = ATTACHMENTS.register("planet_chunk",
            () -> AttachmentType.builder(() -> UNTOUCHED).serialize(PlanetChanges.CODEC).build());

    public static void register(IEventBus modBus) {
        ATTACHMENTS.register(modBus);
        NeoForge.EVENT_BUS.addListener((ChunkEvent.Load e) -> {
            if (e.isNewChunk() && e.getLevel() instanceof PlanetLevel && e.getChunk() instanceof LevelChunk c && !c.hasData(MARK)) c.setData(MARK, UNTOUCHED);
        });
    }

    static int mark(LevelChunk chunk) {
        return chunk.getExistingData(MARK).orElse(UNTOUCHED);
    }

    /** Whether anything has been changed in a loaded chunk of a planet. */
    public static boolean changedHere(LevelChunk chunk) {
        return mark(chunk) == CHANGED;
    }

    /** Whether somebody may have something in a loaded chunk: it is changed, or it is from before there were marks and somebody was near it. */
    public static boolean maybeSomebodys(LevelChunk chunk) {
        return changedHere(chunk) || !chunk.hasData(MARK) && (chunk.getInhabitedTime() > 0 || !chunk.getBlockEntities().isEmpty());
    }

    /** What a saved chunk says about itself, or -1 for a chunk from before there were marks. */
    static int saved(CompoundTag chunk) {
        CompoundTag all = chunk.getCompound(net.neoforged.neoforge.attachment.AttachmentHolder.ATTACHMENTS_NBT_KEY);
        return all.contains(MARK_ID, Tag.TAG_COMPOUND) ? all.getCompound(MARK_ID).getInt("mark") : -1;
    }

    private static final String MARK_ID = Primordia.MODID + ":planet_chunk";

    // ---- who is changing blocks now ---------------------------------------------------------------------------

    /** Whose doing the changes of this moment are. */
    private enum Doer {
        /** Nobody known, so somebody: players, commands, machines, other mods. Counts. */
        SOMEBODY,
        /** The planet or its wildlife. Doesn't count. */
        NATURE,
        /** Something set off in the chunk {@link Watch#from}: counts, as a spill, if that chunk was changed. */
        FROM_CHUNK,
        /** Block entities: they count, but not for only turning their own block's settings. */
        MACHINES
    }

    /** Runs work whose block changes are the planet's own, to be made again the same after a prune: they don't count as someone's. */
    public static void byItself(net.minecraft.server.level.ServerLevel level, Runnable work) {
        if (level instanceof PlanetLevel planet) planet.watch().as(Doer.NATURE, 0, work);
        else work.run();
    }

    /** Somebody changed something in this chunk that is no block: it is theirs from now on. */
    public static void changed(net.minecraft.server.level.ServerLevel level, LevelChunk chunk) {
        if (level instanceof PlanetLevel) chunk.setData(MARK, CHANGED);
    }

    /** Watches one level's block changes. Everything here is on the server thread. */
    static final class Watch {
        private final PlanetLevel level;
        private Doer doer = Doer.SOMEBODY;
        private long from;

        Watch(PlanetLevel level) {
            this.level = level;
        }

        private void as(Doer who, long chunk, Runnable work) {
            Doer before = doer;
            long beforeFrom = from;
            doer = who;
            from = chunk;
            try {
                work.run();
            } finally {
                doer = before;
                from = beforeFrom;
            }
        }

        void growing(LevelChunk chunk, Runnable work) {
            as(Doer.FROM_CHUNK, chunk.getPos().toLong(), work);
        }

        void machines(Runnable work) {
            as(Doer.MACHINES, 0, work);
        }

        void moving(Entity e, Runnable work) {
            if (e instanceof CreatureEntity c && !c.isTame() && c.groupOwner().isEmpty()) as(Doer.NATURE, 0, work);
            else if (e instanceof FallingBlockEntity f) as(Doer.FROM_CHUNK, ChunkPos.asLong(f.getStartPos()), work);
            else work.run();
        }

        /** The level's list of scheduled ticks, telling this watch where each one is. */
        <T> LevelTicks<T> ticks(LongPredicate ready) {
            return new LevelTicks<>(ready, level.getProfilerSupplier()) {
                @Override
                public void tick(long time, int most, BiConsumer<BlockPos, T> run) {
                    super.tick(time, most, (pos, what) -> as(Doer.FROM_CHUNK, ChunkPos.asLong(pos), () -> run.accept(pos, what)));
                }
            };
        }

        /**
         * New ground settling: as a chunk starts to tick, the game sets its fluids running and fits blocks to their
         * neighbours, with these flags. A bucket pours with others (11).
         */
        static boolean settling(BlockState now, int flags) {
            return flags == (Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_INVISIBLE) || flags == Block.UPDATE_ALL && now.getBlock() instanceof LiquidBlock;
        }

        void settle(Runnable work) {
            if (doer == Doer.SOMEBODY) as(Doer.NATURE, 0, work);
            else work.run();
        }

        void changed(BlockPos pos, BlockState was, BlockState now) {
            switch (doer) {
                case NATURE -> {}
                case SOMEBODY -> put(pos, CHANGED);
                case MACHINES -> { if (was.getBlock() != now.getBlock()) put(pos, CHANGED); }
                case FROM_CHUNK -> {
                    if (from == ChunkPos.asLong(pos)) return; // changed already, or nature
                    LevelChunk source = level.getChunkSource().getChunkNow(ChunkPos.getX(from), ChunkPos.getZ(from));
                    if (source != null && mark(source) == CHANGED) put(pos, SPILL);
                }
            }
        }

        /** What a block entity holds has changed: a player's doing unless it did so by itself. */
        void contents(BlockPos pos) {
            if (doer == Doer.SOMEBODY) put(pos, CHANGED);
        }

        private void put(BlockPos pos, int mark) {
            LevelChunk chunk = level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
            if (chunk != null && mark(chunk) < mark) chunk.setData(MARK, mark);
        }
    }

    // ---- creatures in saved chunks ----------------------------------------------------------------------------

    /** Whether saved entities include anything but wild creatures: a ship, a pet, a dropped item, an armor stand. */
    static boolean holdsMore(ListTag entities) {
        for (Tag t : entities) if (!(t instanceof CompoundTag e) || !wild(e)) return true;
        return false;
    }

    /** A saved creature that nobody owns, named, leashed or keeps. */
    private static boolean wild(CompoundTag e) {
        if (!e.getString("id").equals(CREATURE)) return false;
        CompoundTag own = e.getCompound(dev.primordia.neoforge.entity.CreatureRecord.KEY);
        if (e.getCompound("NeoForgeData").contains(dev.primordia.neoforge.voyage.Sanctuaries.TAG)) return false; // brought here by ship
        return !e.hasUUID("Owner") && !e.contains("leash") && e.getString(CreatureEntity.TAG_GIVEN_NAME).isEmpty()
                && own.getString("group_owner").isEmpty() && !own.contains("kept_at") && !own.contains("bond")
                && !holdsMore(e.getList("Passengers", Tag.TAG_COMPOUND));
    }

    private static final String CREATURE = Primordia.MODID + ":creature";
}
