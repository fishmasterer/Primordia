package dev.primordia.neoforge.voyage;

import dev.primordia.core.civ.TownRoles;
import dev.primordia.core.progress.CreatureGoals;
import dev.primordia.core.voyage.Outpost;
import dev.primordia.core.voyage.TerraRules;
import dev.primordia.neoforge.civ.Roles;
import dev.primordia.neoforge.civ.Towns;
import dev.primordia.neoforge.civ.war.ColonyPosts;
import dev.primordia.neoforge.civ.war.Garrisons;
import dev.primordia.neoforge.data.Journals;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Brings in soldiers at a colony, once for each player who may send them: the first dawn there is something to guard (the colony was
 * raided once, or its planet is Sheltered) and somebody at home to send. A toast says so, the Journal's page is marked new, and the
 * tracker has a line until the page is read or somebody is posted.
 */
public final class PostHints {
    private PostHints() {}

    public static final String PAGE = "colony_soldiers";
    private static final String MARK = "page:" + PAGE;

    static void dawn(MinecraftServer server, Outpost o, List<UUID> members) {
        if (o.threat() <= 0 && Climates.stage(server, o.planet()) == TerraRules.Stage.of(0)) return;
        if (Garrisons.of(server, o.town()).roster().isEmpty()) return;
        for (UUID id : members) {
            ServerPlayer p = server.getPlayerList().getPlayer(id);
            if (p == null || Journals.get(p).hasLearned(MARK) || !may(p)) continue;
            Journals.update(p, j -> j.learn(MARK).withExtras(j.extras().markUnread(MARK)));
            Notify.Toast.of("colony_soldiers").title("voyage.posts.guide").detail(Notify.text("voyage.posts.guide.1", Climates.name(o.planet()))).icon(Outposts.OUTPOST.get()).send(p);
        }
    }

    private static boolean may(ServerPlayer p) {
        return Towns.teamTown(p).filter(t -> Roles.may(p.server, t, p.getUUID(), TownRoles.Act.WAR_BANNER)).isPresent();
    }

    /** The tracker's line for it, while it is new. */
    public static Optional<CreatureGoals.Goal> goal(ServerPlayer p) {
        if (!Journals.get(p).extras().isUnread(MARK) || Towns.teamTown(p).filter(t -> !ColonyPosts.any(p.server, t.id())).isEmpty()) return Optional.empty();
        return Optional.of(new CreatureGoals.Goal("Guard a colony: use its Outpost block and post soldiers from your garrison", 0, 1));
    }
}
