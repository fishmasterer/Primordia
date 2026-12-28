package dev.primordia.neoforge.civ.war;

import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.rival.VillageRules;
import dev.primordia.core.civ.roam.RoamRules;
import dev.primordia.core.civ.roam.Roamer;
import dev.primordia.core.civ.roam.Roamer.Goal;
import dev.primordia.core.civ.war.PartyRules;
import dev.primordia.core.civ.war.SquadRules;
import dev.primordia.core.civ.war.UnseenFight;
import dev.primordia.core.tribe.RivalTribe;
import dev.primordia.neoforge.civ.rival.RivalActs;
import dev.primordia.neoforge.tribe.RivalSavedData;
import dev.primordia.neoforge.tribe.Villages;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Lords who raid the tribes of an enemy's city in a war, as Bannerlord's raid villages (docs/wars.md): they beat its people first and
 * then stay until they have everything. {@link Roamers} moves them and decides; here is the raid itself.
 */
final class LordRaids {
    private LordRaids() {}

    /** A raid that goes on: which tribe, whether its people are beaten, and how much is done. */
    private static final class Raid {
        final UUID tribe;
        boolean won;
        double done;

        Raid(UUID tribe) {
            this.tribe = tribe;
        }
    }

    /** By the lord's party. */
    private static final ServerScoped<Map<UUID, Raid>> RAIDS = ServerScoped.of(HashMap::new); // memory-only: a raid in progress; after a restart the lord, still beside the tribe, begins it again

    /** How one step of a raid went. */
    enum Step { GOES_ON, OVER, BEATEN }

    record Went(Step step, Roamer lord, int fell) {}

    // ---- asking -----------------------------------------------------------------------------------------------------

    /** The tribe a purpose is about, if it is one that belongs to a city. */
    static Optional<RivalTribe> tribe(MinecraftServer server, UUID id) {
        return Villages.state(server).of(id).flatMap(v -> RivalSavedData.get(server).get(id));
    }

    /** What stands at a tribe: its own people, who fight as militia do. */
    static double folk(RivalTribe t) {
        return SquadRules.militiaStrength(t.members());
    }

    /** Ticks until a lord who is raiding, or on the way to, would be done with it. */
    static long left(Roamer lord, double pace, RivalTribe t, long day) {
        Raid raid = RAIDS.get().get(lord.id());
        double done = raid != null && raid.tribe.equals(t.id()) ? raid.done : 0, far = Math.max(0, lord.from(t.camp().x(), t.camp().z()) - RoamRules.THERE);
        return Math.round(far / Math.max(0.1, pace) * 20 + (1 - done) / Math.max(1e-9, VillageRules.raids(Math.max(1, lord.roster().fit(day)))));
    }

    // ---- the raid ---------------------------------------------------------------------------------------------------

    /** Forgets the raids of lords who turned to something else. */
    static void prune(Map<UUID, Roamer> out) {
        RAIDS.get().entrySet().removeIf(e -> {
            Roamer r = out.get(e.getKey());
            return r == null || !r.purpose().same(Goal.RAID, e.getValue().tribe);
        });
    }

    /** One step of a lord who stands at the tribe they came to raid. */
    static Went step(MinecraftServer server, Roamer lord, RivalCity home, RivalTribe t, long day) {
        RivalCity victim = Villages.city(server, t.id()).orElse(null);
        if (victim == null || Villages.mends(server, t.id()) > 0) return new Went(Step.OVER, lord, 0);
        Raid raid = RAIDS.get().compute(lord.id(), (id, was) -> was != null && was.tribe.equals(t.id()) ? was : new Raid(t.id()));
        int fell = 0;
        if (!raid.won) {
            UnseenFight fight = UnseenFight.of(Roamers.strength(server, lord), folk(t), lord.roster().fit(day), t.members(), server.overworld().getRandom().nextDouble());
            fell = Math.min(fight.own(), lord.roster().fit(day) - 1);
            RivalTribe after = t;
            for (int i = 0; i < fight.foes(); i++) after = after.freeMemberLost();
            RivalSavedData.get(server).put(after);
            RealmWars.count(server, lord.city(), victim.id(), fell, 0, 0);
            RealmWars.count(server, victim.id(), lord.city(), t.members() - after.members(), 0, 0);
            if (!fight.won()) {
                RAIDS.get().remove(lord.id());
                tell(server, victim, lord, Notify.text("civ.war.tribe_held", t.name(), victim.name(), Roamers.who(server, lord)));
                return new Went(Step.BEATEN, lord, fell);
            }
            raid.won = true;
            Clans.won(server, List.of(lord), dev.primordia.core.civ.clan.ClanRules.Fight.CAMP, folk(t), Roamers.strength(server, lord), 0);
        }
        raid.done += VillageRules.raids(Math.max(1, lord.roster().fit(day) - fell)) * PartyRules.STEP;
        if (raid.done < 1) return new Went(Step.GOES_ON, lord, fell);
        RAIDS.get().remove(lord.id());
        var good = Villages.good(server, t.id());
        if (good.isPresent()) lord = lord.with(lord.pack().with(good.get(), Villages.crates(t))); // sold at their next stop
        int left = Villages.raided(server, t.id());
        RealmWars.count(server, victim.id(), lord.city(), 0, 0, 1);
        var news = Notify.text("civ.war.tribe_raided", Roamers.who(server, lord), t.name(), victim.name());
        tell(server, victim, lord, left > 0 ? news.append(" ").append(Notify.text("tribe.raid.left", left)) : news);
        return new Went(Step.OVER, lord.withFood(RoamRules.FOOD), fell);
    }

    /** The towns that know either city hear of it. */
    private static void tell(MinecraftServer server, RivalCity victim, Roamer lord, net.minecraft.network.chat.MutableComponent what) {
        java.util.Set<UUID> heard = new java.util.HashSet<>();
        Component line = what.withStyle(ChatFormatting.GRAY);
        for (UUID city : List.of(victim.id(), lord.city()))
            for (var t : RivalActs.townsKnowing(server, city)) if (heard.add(t.id())) RivalActs.tell(server, t, line);
    }
}
