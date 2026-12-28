package dev.primordia.neoforge.skill;

import dev.primordia.core.civ.hero.Hero;
import dev.primordia.core.skill.Boon;
import dev.primordia.core.civ.hero.HeroRules;
import dev.primordia.core.civ.war.Party;
import dev.primordia.core.ownership.Owner;
import dev.primordia.core.skill.Skill;
import dev.primordia.core.skill.SkillRules;
import dev.primordia.core.tribe.Tribe;
import dev.primordia.neoforge.civ.hero.Heroes;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.ownership.Ownership;
import dev.primordia.neoforge.tribe.TribeSavedData;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import org.jetbrains.annotations.Nullable;

import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * The skills that count for everybody with a player: the best of the player and the heroes beside them, never the sum (docs/skills.md). What a
 * player's deeds teach them of these is here too.
 */
public final class PartySkills {
    private PartySkills() {}

    // ---- what they give ---------------------------------------------------------------------------------------------

    /** How far the best of a player and those with them has come in a skill. */
    public static double best(ServerPlayer p, Skill s) {
        return Math.max(own(p, s), Heroes.with(p).stream().mapToDouble(h -> h.value(s)).max().orElse(0));
    }

    /** The same for a party, which a hero may lead alone. */
    public static double best(MinecraftServer server, Party party, Skill s) {
        ServerPlayer p = leader(server, party);
        return Math.max(p == null ? 0 : own(p, s), Heroes.with(server, party).stream().mapToDouble(h -> h.value(s)).max().orElse(0));
    }

    private static double own(ServerPlayer p, Skill s) {
        return Learning.open(p, s) ? Skills.value(p.server, p.getUUID(), s) : 0;
    }

    /** What the best of a player and those with them adds to something. */
    public static double gift(ServerPlayer p, Boon g) {
        return gift(p, Heroes.with(p), g);
    }

    /** The same for a party. */
    public static double gift(MinecraftServer server, Party party, Boon g) {
        return gift(leader(server, party), Heroes.with(server, party), g);
    }

    /** The same for a player who may be away, whose heroes then count for nothing. */
    public static double gift(MinecraftServer server, UUID player, Boon g) {
        ServerPlayer p = server.getPlayerList().getPlayer(player);
        return p != null ? gift(p, g) : Talents.of(server, player, g);
    }

    /** As above, with these heroes. */
    public static double gift(@Nullable ServerPlayer p, Collection<Hero> with, Boon g) {
        double heroes = HeroRules.best(with, g);
        return p == null || !g.shared() ? heroes : Math.max(heroes, Math.min(g.most, HeroRules.points(s -> own(p, s), g) + Talents.own(p, g)));
    }

    /** The player at the head of a party, if they are on. */
    @Nullable
    private static ServerPlayer leader(MinecraftServer server, Party party) {
        return party.leader().kind() == Party.Leader.Kind.PLAYER ? server.getPlayerList().getPlayer(party.leader().id()) : null;
    }

    // ---- what teaches a player ----------------------------------------------------------------------------------------

    /** One of the mod's own acts taught a player who is on. */
    public static void teach(MinecraftServer server, UUID player, Skill s, double experience) {
        ServerPlayer p = server.getPlayerList().getPlayer(player);
        if (p != null) Learning.teach(p, s, experience, false);
    }

    private static void teach(MinecraftServer server, Party party, Skill s, double experience) {
        ServerPlayer p = leader(server, party);
        if (p != null) Learning.teach(p, s, experience, false);
    }

    /** Dawn on the road, with so many hurt. */
    public static void partyDawn(MinecraftServer server, Party party, int hurt) {
        teach(server, party, Skill.LEADING, HeroRules.led(party.roster().size()));
        teach(server, party, Skill.HEALING, HeroRules.healed(hurt));
    }

    /** A party they command fought. */
    public static void fought(MinecraftServer server, Party party, boolean won) {
        teach(server, party, Skill.TACTICS, won ? SkillRules.WON : SkillRules.FOUGHT);
        if (won) teach(server, party, Skill.LEADING, SkillRules.FOUGHT);
    }

    /** What is left of a share of good will, by player. */
    private static final ServerScoped<Map<UUID, Double>> REST = ServerScoped.perPlayer(HashMap::new); // memory-only: less than a point

    /** Standing that a player's own deed wins: more with Befriending, which it teaches. A deed that angers stays as it is. */
    public static int warmth(@Nullable ServerPlayer p, int delta) {
        if (p == null || delta <= 0) return delta;
        double all = delta * (1 + SkillRules.standing(best(p, Skill.BEFRIENDING))) + REST.get().getOrDefault(p.getUUID(), 0.0);
        int whole = (int) (all + 1e-9);
        REST.get().put(p.getUUID(), all - whole);
        Learning.teach(p, Skill.BEFRIENDING, delta * (double) SkillRules.STANDING, false);
        return whole;
    }

    /** What is found after a fight, with whoever is best at Looting there. */
    public static int loot(MinecraftServer server, Party party, int found) {
        return (int) (found * (1 + SkillRules.loot(best(server, party, Skill.LOOTING))));
    }

    /** What a player took: money, before the world's scale, and captives. */
    public static void looted(MinecraftServer server, Party party, double money, int captives) {
        teach(server, party, Skill.LOOTING, money * SkillRules.LOOT_MONEY + captives * SkillRules.CAPTIVE);
    }

    // ---- a tribe or town ----------------------------------------------------------------------------------------------

    /** How much faster a builder works, by the Building and the talents of whoever leads their tribe or town, or keeps them. */
    public static double building(CreatureEntity c) {
        Optional<UUID> leads = Ownership.owner(c).flatMap(o -> leader(c.getServer(), o));
        return leads.map(l -> SkillRules.town(Skills.value(c.getServer(), l, Skill.BUILDING)) + Talents.of(c.getServer(), l, Boon.BUILD)).orElse(0.0);
    }

    /** A building stands. */
    public static void built(MinecraftServer server, Owner o) {
        leader(server, o).ifPresent(l -> teach(server, l, Skill.BUILDING, SkillRules.BUILT));
    }

    private static Optional<UUID> leader(MinecraftServer server, Owner o) {
        return switch (o.kind()) {
            case PLAYER -> Optional.of(o.id());
            case SETTLEMENT -> TribeSavedData.get(server).get(o.id()).map(Tribe::chief);
            case SPECIES -> Optional.empty();
        };
    }
}
