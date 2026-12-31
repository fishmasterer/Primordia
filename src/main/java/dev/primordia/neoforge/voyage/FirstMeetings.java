package dev.primordia.neoforge.voyage;

import dev.primordia.core.lineage.Path;
import dev.primordia.core.voyage.Empire;
import dev.primordia.core.voyage.EmpireDeeds;
import dev.primordia.core.voyage.StarMemory;
import dev.primordia.core.voyage.talk.Say;
import dev.primordia.core.voyage.talk.TalkRules;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Empires have heard how a town won Civilization before they meet it ({@link StarMemory#firstMeeting}): it shapes where
 * they start, who calls first, and what they say first. An empire a town had met before this was added is told nothing.
 */
final class FirstMeetings {
    private FirstMeetings() {}

    /** The memory a player's town brings to a first meeting, by how they won Civilization. */
    static Optional<String> how(ServerPlayer p) {
        List<Path> paths = Deeds.paths(p); // Civilization's is the last
        return StarMemory.firstMeeting(paths.isEmpty() ? Path.NONE : paths.get(paths.size() - 1), Voyage.town(p).filter(t -> EndingGifts.united(p.server, t.id())).isPresent());
    }

    /** What an empire says first to a town whose way it has heard of, while it still remembers it. */
    static Optional<Say> says(MinecraftServer server, UUID town, String empireId) {
        var b = EmpireRealms.Data.get(server).bonds.get(Empires.key(town, empireId));
        return b == null ? Optional.empty() : b.memories.keySet().stream().map(k -> Say.byId("first_" + (k.equals(EmpireDeeds.UNION_ENDED) ? EmpireDeeds.WON_UNION : k))).flatMap(Optional::stream).findFirst();
    }

    /** Where an empire would start with a player's town if they met now. */
    private static double start(ServerPlayer p, Empire e) {
        return Standing.nature(e) + Deeds.philosophy(p).map(f -> TalkRules.fit(f, e.trait(), e.temperament())).orElse(0)
                + how(p).map(k -> Standing.row(k, e).worth(1)).orElse(0.0);
    }

    /**
     * Who gives a town the very first welcome: of the empires awake, the one that would like it best. {@code asked}
     * itself once any has welcomed it or met it, or if none would like it better.
     */
    static String welcomes(ServerPlayer p, UUID town, String asked, Collection<String> awake) {
        EmpireRealms.Data d = EmpireRealms.Data.get(p.server);
        if (d.contacts.keySet().stream().anyMatch(k -> k.startsWith(town + "|")) || d.marks.keySet().stream().anyMatch(k -> k.startsWith("first|" + town + "|"))) return asked;
        String best = asked;
        double most = Empires.get(asked).map(e -> start(p, e)).orElse(Double.NEGATIVE_INFINITY);
        for (String id : awake) {
            Empire e = Empires.get(id).orElse(null);
            if (e == null || e.core() || start(p, e) <= most) continue;
            best = id;
            most = start(p, e);
        }
        return best;
    }
}
