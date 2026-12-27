package dev.primordia.neoforge.tidepool;

import dev.primordia.core.tidepool.SwimParts;
import dev.primordia.neoforge.data.Evolution;
import dev.primordia.neoforge.progress.Progression;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;

import java.util.List;

/**
 * The choice at each growth step ({@link SwimParts#OFFERS}): one of two parts, one for a hunter and one for a grazer, unlocked free. The
 * card with both stays on the Spawnling's screen (client/TidePoolHud) until it picks with the third or fourth ability key, which have no
 * other use in the sea. Offers not answered yet are saved, and shown one at a time, oldest first.
 */
public final class PartOffers {
    private PartOffers() {}

    /** The first ability key that picks: this one takes the first part, the next one the second. */
    public static final int FIRST_KEY = 2;

    /** A growth step was reached: its choice waits, after any still open. */
    static void offer(ServerPlayer p, int step) {
        if (SwimParts.offerAt(step).isEmpty()) return;
        TidePool.set(p, TidePool.data(p).withOffers(SwimParts.withOffer(TidePool.data(p).offers(), step)));
        settle(p);
    }

    /** The step whose choice is on the card now, or 0. */
    public static int open(ServerPlayer p) {
        return SwimParts.firstOffer(TidePool.data(p).offers());
    }

    /** Takes the first (0) or second (1) part of the open choice. False if there is none. */
    public static boolean pick(ServerPlayer p, int which) {
        int step = open(p);
        List<String> parts = SwimParts.offerAt(step);
        if (which < 0 || which >= parts.size()) return false;
        take(p, step, parts.get(which));
        settle(p);
        TidePool.syncProgress(p);
        return true;
    }

    /**
     * A choice between a part you have (taken from a swimmer since, or kept from a life on land) and one you don't is no
     * choice: you get the one you lack. With both there is nothing to give.
     */
    static void settle(ServerPlayer p) {
        for (int step = open(p); step > 0; step = open(p)) {
            var has = Evolution.get(p).unlockedParts();
            List<String> lacks = SwimParts.offerAt(step).stream().filter(id -> !has.contains(id)).toList();
            if (lacks.size() > 1) return;
            if (lacks.isEmpty()) close(p, step);
            else take(p, step, lacks.get(0));
        }
    }

    private static void close(ServerPlayer p, int step) {
        TidePool.set(p, TidePool.data(p).withOffers(SwimParts.withoutOffer(TidePool.data(p).offers(), step)));
    }

    private static void take(ServerPlayer p, int step, String part) {
        close(p, step);
        Evolution.set(p, Evolution.get(p).unlock(part));
        Notify.news(p, Notify.Tone.NEWS, "tidepool.offer.taken", Progression.prettyPart(part));
        p.serverLevel().playSound(null, p.blockPosition(), PrimordiaSounds.REWARD_CHIME.get(), SoundSource.PLAYERS, 0.5f, 1.8f);
    }
}
