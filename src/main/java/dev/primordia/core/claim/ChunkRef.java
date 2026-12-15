package dev.primordia.core.claim;

/** One chunk in one dimension. {@code dim} is the dimension id, e.g. {@code minecraft:overworld}. */
public record ChunkRef(String dim, int x, int z) {
    /** The chunk a block column is in. */
    public static ChunkRef ofBlock(String dim, int blockX, int blockZ) {
        return new ChunkRef(dim, blockX >> 4, blockZ >> 4);
    }

    /** Packs x and z the way Minecraft's {@code ChunkPos.asLong} does. */
    public long packed() {
        return pack(x, z);
    }

    public static long pack(int x, int z) {
        return (x & 0xFFFFFFFFL) | (z & 0xFFFFFFFFL) << 32;
    }

    public static ChunkRef unpack(String dim, long packed) {
        return new ChunkRef(dim, (int) packed, (int) (packed >>> 32));
    }
}
