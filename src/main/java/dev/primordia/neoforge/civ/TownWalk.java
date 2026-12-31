package dev.primordia.neoforge.civ;

import dev.primordia.core.civ.IncomeTuning;
import dev.primordia.core.civ.CivTuning;
import dev.primordia.core.civ.Town;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.network.DawnPayPayload;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.UUID;

/**
 * A player's first look at Your town, once a Works stands or is planned beside a House (docs/town-sheet.md, "The first time"): the screen goes to
 * Income, then to Mood, and the first dawn that pays is shown over the Hall. Whether a player is due it is not kept here.
 */
public final class TownWalk {
    private TownWalk() {}

    /** Whether this player is still learning what a town earns by. */
    static boolean open(ServerPlayer p) { return false; }

    /** Whether the screen shows them round the next time it opens. */
    static boolean walks(ServerPlayer p) { return false; }

    /** They have been round, or closed it on the way. */
    static void walked(ServerPlayer p) {}

    /** What the town's screen needs to know for it. */
    static void tell(ServerPlayer p, CompoundTag sheet) {
        if (open(p)) sheet.putBoolean("Learning", true);
        if (walks(p)) sheet.putInt("Walk", CivTuning.money(IncomeTuning.now().worksLink()));
    }

    /** The town was paid so much at dawn. Those who are learning see it once: this dawn ends their lesson. */
    static void paid(MinecraftServer server, Town t, int paid) {
        if (paid <= 0) return;
        for (UUID m : RivalCities.members(server, t)) {
            ServerPlayer p = server.getPlayerList().getPlayer(m);
            if (p != null && open(p)) DawnPayPayload.send(p, Moods.hall(t), paid);
        }
    }
}
