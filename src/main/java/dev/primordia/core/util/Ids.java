package dev.primordia.core.util;

import javax.annotation.Nullable;
import java.util.Random;
import java.util.UUID;

/** New ids for what a world's parties and camps are made of. Random, unless a bench asked for the same ones each time (RealmBench). Pure. */
public final class Ids {
    private Ids() {}

    @Nullable
    private static volatile Random seeded; // null in every game

    public static UUID next() {
        Random r = seeded;
        return r == null ? UUID.randomUUID() : new UUID(r.nextLong(), r.nextLong());
    }

    /** From here on the same ids in the same order. Benches only. */
    public static void forTestsSeed(long seed) {
        seeded = new Random(seed);
    }
}
