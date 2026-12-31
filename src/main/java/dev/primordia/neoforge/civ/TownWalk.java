package dev.primordia.neoforge.civ;

import dev.primordia.core.civ.CivLesson;
import dev.primordia.core.civ.CivTuning;
import dev.primordia.core.civ.IncomeTuning;
import dev.primordia.core.civ.Town;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.network.DawnPayPayload;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.UUID;

/**
 * A player's first look at Your town, once a Works stands or is planned beside a House (docs/town-sheet.md, "The first time"): the screen goes to
 * Income, then to Mood, and the first dawn that pays is shown over the Hall. {@link CivLessons} says who is due it.
 */
public final class TownWalk {
    private TownWalk() {}

    /** What the town's screen needs to know for it. */
    static void tell(ServerPlayer p, CompoundTag sheet) {
        if (CivLessons.open(p, CivLesson.TOWN)) sheet.putBoolean("Learning", true);
        if (CivLessons.walks(p, CivLesson.TOWN)) sheet.putInt("Walk", CivTuning.money(IncomeTuning.now().worksLink()));
    }

    /** Whether the next dawn's pay is the first this player learns from: a Works stands beside a House, and none has paid yet. Public for tests. */
    public static boolean due(ServerPlayer p, Town t) {
        return CivLessons.open(p, CivLesson.TOWN) && CivLessons.facts(p, t).works() == CivLesson.Site.READY;
    }

    /** The town was paid so much at dawn. Those who are learning see it once: this dawn ends their lesson. */
    static void paid(MinecraftServer server, Town t, int paid) {
        if (paid <= 0) return;
        for (UUID m : RivalCities.members(server, t)) {
            ServerPlayer p = server.getPlayerList().getPlayer(m);
            if (p != null && due(p, t)) DawnPayPayload.send(p, Moods.hall(t), paid);
        }
    }
}
