package dev.primordia.neoforge.nest;

import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.entity.Nests;
import dev.primordia.neoforge.network.OpenCreaturesPayload;
import dev.primordia.neoforge.network.WhoRestsPayload;
import dev.primordia.neoforge.network.Net;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.ChatFormatting;
import net.minecraft.server.level.ServerPlayer;

import javax.annotation.Nullable;
import java.util.List;
import java.util.UUID;

/**
 * Somebody has come to trust a player whose party is full (Sky, 30 Dec 2026): it waits beside them while they say who rests in the box
 * instead. Unanswered, or when the player leaves, it goes into the box itself, marked as new there. That it waits is saved with it, so
 * that nobody ever keeps one too many.
 */
public final class WhoRests {
    private WhoRests() {}

    /** How long it waits, in ticks: long enough to name it first. */
    public static final int WAITS = 20 * 90;
    private static final double AWAY = 32;
    private static final String KEY = "PrimordiaWaits";

    public static boolean waits(CreatureEntity c) { return c.getPersistentData().contains(KEY); }

    /** Asks. Whoever can't be shown the question has it sent to the box at once. */
    public static void ask(ServerPlayer p, CreatureEntity c) {
        if (!waits(c)) begin(c); // asked again, it waits no longer than it would have
        List<OpenCreaturesPayload.Row> party = CreatureMoves.pack(p).stream().map(o -> CreatureMoves.row(OpenCreaturesPayload.PACK, o)).toList();
        if (party.isEmpty() || !Net.send(p, new WhoRestsPayload.Ask(c.getId(), CreatureMoves.row(OpenCreaturesPayload.STORAGE, c), party))) box(p, c);
    }

    public static void begin(CreatureEntity c) {
        c.nameIfKept();
        c.getPersistentData().putLong(KEY, c.level().getGameTime() + WAITS);
    }

    /** It fell while it waited: it recovers in the box, and waits for nothing after that. */
    static void fell(CreatureEntity c) { c.getPersistentData().remove(KEY); }

    /** Once a second for one that waits. */
    public static void tick(CreatureEntity c) {
        if (!waits(c)) return;
        long left = c.getPersistentData().getLong(KEY) - c.level().getGameTime();
        ServerPlayer p = c.getOwnerUUID() == null ? null : c.level().getServer().getPlayerList().getPlayer(c.getOwnerUUID());
        if (p != null && p.level() == c.level() && p.isAlive() && p.distanceToSqr(c) < AWAY * AWAY && left > 0 && left <= WAITS) return;
        if (p != null) box(p, c);
        else if (c.getOwnerUUID() != null) {
            c.getPersistentData().remove(KEY);
            BoxMarks.fresh(c);
            CreatureStorage.store(c.level().getServer(), c.getOwnerUUID(), c, true);
        }
    }

    /** The player's word: {@code rests} goes into the box and {@code friend} comes along, or with null the friend goes itself. */
    public static void answer(ServerPlayer p, UUID friend, @Nullable UUID rests) {
        if (!(p.serverLevel().getEntity(friend) instanceof CreatureEntity c) || !waits(c) || !c.isAlive() || !c.isOwnedBy(p)) return;
        if (rests == null || rests.equals(friend)) {
            box(p, c);
            return;
        }
        String why = CreatureMoves.mayRest(p, rests);
        if (why != null) { // asked again: another one may do
            Notify.bar(p, Notify.Tone.DANGER, why);
            ask(p, c);
            return;
        }
        CreatureStorage.store(p, (CreatureEntity) p.serverLevel().getEntity(rests), true);
        c.getPersistentData().remove(KEY);
        Notify.event(p, "pack", c.genome(), Notify.text("entity.creature_entity.has_befriended", c.getName().getString()).withStyle(ChatFormatting.GREEN));
    }

    private static void box(ServerPlayer p, CreatureEntity c) {
        c.getPersistentData().remove(KEY);
        if (Nests.sendHome(p, c)) return;
        BoxMarks.fresh(c);
        CreatureStorage.store(p, c, true); // its place was free when it was asked: never one too many beside the player
    }
}
