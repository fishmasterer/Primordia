package dev.primordia.neoforge.client.moment;

import dev.primordia.core.civ.TownWall;
import dev.primordia.core.moment.LightRing;
import dev.primordia.neoforge.voyage.headquarters.CapitalBlocks;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;

import java.util.HashMap;
import java.util.Map;

/**
 * A city's banners, and whatever else it has in its colour, as this player sees them while it changes hands: the old colour until the ring of
 * light has passed ({@link LightRing}), and then the new one. The server changes them when it is ready to, before or after. What it says of
 * such a block is kept here and shown at the end, so the world on the screen is the server's again whatever happened. One city at a time.
 */
public final class BannerTurn {
    private BannerTurn() {}

    /** Ticks the new colour stays up after the ring for a server that hasn't got round to it. */
    private static final int LINGERS = 300;
    private static final int LOW = 4, HIGH = 44;

    private static final class Held {
        final BlockState now;
        /** What the server has there. */
        BlockState real;
        boolean turned;

        Held(BlockState real, BlockState now) {
            this.real = real;
            this.now = now;
        }
    }

    private static final Map<BlockPos, Held> held = new HashMap<>();
    private static ClientLevel level;
    private static long until = -1;
    private static boolean mine;

    /** Holds every block of one dye round a city's bell stone as it is. */
    static void hold(ClientLevel l, BlockPos bell, double far, String was, String now) { hold(l, bell, far, was, now, LOW, HIGH); }

    static void hold(ClientLevel l, BlockPos bell, double far, String was, String now, int low, int high) {
        release();
        level = l;
        until = -1;
        if (was.isEmpty() || now.isEmpty() || was.equals(now)) return;
        Map<Block, Block> pairs = new HashMap<>();
        for (Block b : BuiltInRegistries.BLOCK) {
            ResourceLocation id = BuiltInRegistries.BLOCK.getKey(b);
            if (!id.getNamespace().equals("minecraft") || !id.getPath().startsWith(was + "_")) continue;
            ResourceLocation to = id.withPath(now + id.getPath().substring(was.length()));
            if (BuiltInRegistries.BLOCK.containsKey(to) && TownWall.sameButColour(id.toString(), to.toString())) pairs.put(b, BuiltInRegistries.BLOCK.get(to));
        }
        DyeColor old = DyeColor.byName(was, null), next = DyeColor.byName(now, null); // a capital city's cloth has its colour in its state
        int r = (int) Math.ceil(far), y0 = Math.max(l.getMinBuildHeight(), bell.getY() - low), y1 = Math.min(l.getMaxBuildHeight() - 1, bell.getY() + high);
        for (int cx = SectionPos.blockToSectionCoord(bell.getX() - r); cx <= SectionPos.blockToSectionCoord(bell.getX() + r); cx++)
            for (int cz = SectionPos.blockToSectionCoord(bell.getZ() - r); cz <= SectionPos.blockToSectionCoord(bell.getZ() + r); cz++) {
                if (!l.hasChunk(cx, cz)) continue;
                LevelChunk chunk = l.getChunk(cx, cz);
                for (int s = SectionPos.blockToSectionCoord(y0); s <= SectionPos.blockToSectionCoord(y1); s++) {
                    var section = chunk.getSection(l.getSectionIndexFromSectionY(s));
                    if (section.hasOnlyAir() || !section.maybeHas(b -> pairs.containsKey(b.getBlock()) || dyed(b, old))) continue;
                    for (int i = 0; i < 4096; i++) {
                        int x = i & 15, y = i >> 8, z = i >> 4 & 15;
                        BlockState b = section.getBlockState(x, y, z);
                        Block to = pairs.get(b.getBlock());
                        boolean dyed = to == null && next != null && dyed(b, old);
                        if (to != null || dyed) held.put(new BlockPos((cx << 4) + x, (s << 4) + y, (cz << 4) + z), new Held(b, dyed ? b.setValue(CapitalBlocks.DYE, next) : to.withPropertiesOf(b)));
                    }
                }
            }
    }

    private static boolean dyed(BlockState b, DyeColor c) { return c != null && b.hasProperty(CapitalBlocks.DYE) && b.getValue(CapitalBlocks.DYE) == c; }

    /** Turns what the ring has passed. */
    static void turn(LightRing ring, double t) {
        for (var e : held.entrySet()) if (!e.getValue().turned && ring.passed(e.getKey().getX() + 0.5, e.getKey().getZ() + 0.5, t)) turn(e.getKey(), e.getValue());
    }

    private static void turn(BlockPos at, Held h) {
        h.turned = true;
        put(at, h.now);
    }

    /** The scene is over, or there was none: everything is in the new colour. */
    static void done() {
        if (level == null || until >= 0) return;
        held.forEach((at, h) -> { if (!h.turned) turn(at, h); });
        until = level.getGameTime() + LINGERS;
    }

    /** Once a client tick. */
    static void tick(ClientLevel now) {
        if (level == null) return;
        if (now != level) {
            held.clear();
            level = null;
        } else if (until >= 0) {
            held.values().removeIf(h -> h.real == h.now); // the server has it too
            if (held.isEmpty() || level.getGameTime() > until) release();
        }
    }

    /** The server sent this ground anew: it is as the server has it, and nothing kept from before may be put over it. */
    static void loaded(ClientLevel l, net.minecraft.world.level.ChunkPos c) {
        if (l == level) held.keySet().removeIf(at -> at.getX() >> 4 == c.x && at.getZ() >> 4 == c.z);
    }

    /** The world on the screen is the server's again. */
    private static void release() {
        if (level != null) held.forEach((at, h) -> put(at, h.real));
        held.clear();
        level = null;
        until = -1;
    }

    private static void put(BlockPos at, BlockState to) {
        if (!level.isLoaded(at) || level.getBlockState(at) == to) return;
        mine = true;
        try {
            level.setServerVerifiedBlockState(at, to, Block.UPDATE_ALL);
        } finally {
            mine = false;
        }
    }

    /** The server says what a block is. Whether that waits: only a change of colour does, and anything else shows at once. */
    public static boolean keeps(ClientLevel l, BlockPos at, BlockState to) {
        if (mine || l != level || held.isEmpty()) return false;
        Held h = held.get(at);
        if (h == null) return false;
        if (to == h.now || to == h.real) {
            h.real = to;
            return true;
        }
        held.remove(at.immutable());
        return false;
    }
}
