package dev.primordia.neoforge.faction;

import dev.primordia.core.faction.Relation;
import dev.primordia.core.faction.RelationLedger;
import dev.primordia.core.faction.Side;
import dev.primordia.core.faction.Stance;
import dev.primordia.core.social.Reputation;
import dev.primordia.neoforge.data.Evolution;
import dev.primordia.neoforge.data.EvolutionData;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;

import java.util.Map;
import java.util.UUID;

/**
 * Server-side access to the world's relations ledger: one meter, stance and gift count between any two
 * {@link Side}s (players, teams, species, later tribes and towns), and each team's loyalty bars.
 *
 * <p>The creature stage uses it for a player's standing with each wild species (this replaced the per-player
 * {@code reputation} map in 0.12; old saves are moved in by {@link #adoptLegacy} when the player is next seen).
 * A player's standing is their own, not their team's: wild animals judge the creature in front of them. Teams,
 * tribes and towns relate to each other through their own sides.
 */
public final class Relations {
    private Relations() {}

    public static void register() {
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedInEvent e) -> {
            if (e.getEntity() instanceof ServerPlayer p) adoptLegacy(p);
        });
    }

    public static RelationsData data(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(RelationsData.FACTORY, RelationsData.NAME);
    }

    /** Read-only use. Change relations through the methods below so the world gets saved. */
    public static RelationLedger ledger(MinecraftServer server) {
        return data(server).ledger;
    }

    private static long now(MinecraftServer server) {
        return dev.primordia.neoforge.clock.WorldClock.now(server);
    }

    private static long day(MinecraftServer server) {
        return server.overworld().getDayTime() / 24000;
    }

    // ---- any two sides -------------------------------------------------------------------------------------

    /**
     * Where two sides stand. Two towns, or two tribes, whose leaders share a team stand allied for as long as they do,
     * whatever the ledger holds short of a war ({@link dev.primordia.neoforge.civ.TeamTowns}); the meter is the ledger's.
     */
    public static Relation get(MinecraftServer server, Side a, Side b) {
        Relation r = ledger(server).get(a, b);
        return r.stance() == Stance.NEUTRAL && dev.primordia.neoforge.civ.TeamTowns.bonded(server, a, b) ? r.withStance(Stance.ALLIED, r.stanceSince()) : r;
    }

    /** What the ledger itself holds between two sides, without the alliance teammates' towns and tribes have. */
    public static Relation saved(MinecraftServer server, Side a, Side b) {
        return ledger(server).get(a, b);
    }

    /** Marks two sides as having met. */
    public static void meet(MinecraftServer server, Side a, Side b) {
        RelationsData d = data(server);
        if (d.ledger.meet(a, b)) d.setDirty();
    }

    public static RelationLedger.Change change(MinecraftServer server, Side a, Side b, int delta) {
        RelationsData d = data(server);
        RelationLedger.Change c = d.ledger.change(a, b, delta, now(server));
        d.setDirty();
        return c;
    }

    public static RelationLedger.StanceResult setStance(MinecraftServer server, Side a, Side b, Stance stance) {
        return setStance(server, a, b, stance, false);
    }

    /** As above; {@code agreed} lets a stance the other side has already said yes to past the meter's bands. */
    public static RelationLedger.StanceResult setStance(MinecraftServer server, Side a, Side b, Stance stance, boolean agreed) {
        RelationsData d = data(server);
        RelationLedger.StanceResult r = d.ledger.setStance(a, b, stance, now(server), agreed);
        if (r == RelationLedger.StanceResult.CHANGED) d.setDirty();
        return r;
    }

    public static RelationLedger.Change gift(MinecraftServer server, Side from, Side to, int worth) {
        RelationsData d = data(server);
        RelationLedger.Change c = d.ledger.gift(from, to, worth, day(server), now(server));
        d.setDirty();
        return c;
    }

    /** Sets a relation outright: a first meeting that starts off neutral, or a peace the other side sued for. */
    public static void restore(MinecraftServer server, Side a, Side b, Relation r) {
        RelationsData d = data(server);
        d.ledger.restore(a, b, r);
        d.setDirty();
    }

    public static boolean allied(MinecraftServer server, Side a, Side b) {
        return get(server, a, b).stance() == Stance.ALLIED;
    }

    public static boolean atWar(MinecraftServer server, Side a, Side b) {
        return get(server, a, b).stance() == Stance.WAR;
    }

    /** Whether the stance between two sides has stood long enough to change again. */
    public static boolean cooled(MinecraftServer server, Side a, Side b) {
        Relation r = get(server, a, b);
        return r.stanceSince() <= 0 || now(server) - r.stanceSince() >= dev.primordia.core.faction.RelationRules.STANCE_COOLDOWN_TICKS;
    }

    /** Drops everything about a side that no longer exists, such as a team whose last member left. */
    public static void forget(MinecraftServer server, Side s) {
        RelationsData d = data(server);
        if (d.ledger.forget(s)) d.setDirty();
    }

    // ---- team loyalty --------------------------------------------------------------------------------------

    public static void joinTeam(MinecraftServer server, UUID team, UUID member) {
        RelationsData d = data(server);
        if (d.ledger.join(Side.team(team), member.toString())) d.setDirty();
    }

    public static void leaveTeam(MinecraftServer server, UUID team, UUID member) {
        RelationsData d = data(server);
        if (d.ledger.leave(Side.team(team), member.toString())) d.setDirty();
    }

    public static int loyalty(MinecraftServer server, UUID team, UUID member) {
        return ledger(server).loyalty(Side.team(team), member.toString());
    }

    public static int changeLoyalty(MinecraftServer server, UUID team, UUID member, int delta) {
        RelationsData d = data(server);
        int v = d.ledger.changeLoyalty(Side.team(team), member.toString(), delta);
        d.setDirty();
        return v;
    }

    // ---- a player and the wild species (the creature stage's reputation) ----------------------------------

    /** The player's own side, after bringing in any standing saved by an older version. */
    public static Side of(ServerPlayer p) {
        adoptLegacy(p);
        return Side.player(p.getUUID());
    }

    public static int standing(ServerPlayer p, String species) {
        if (species.isEmpty()) return 0;
        return ledger(p.server).meter(of(p), Side.species(species));
    }

    public static Reputation.Band band(ServerPlayer p, String species) {
        Reputation.Band b = Reputation.band(standing(p, species));
        // Nether-born (three or more Nether parts): one step friendlier with every native Nether species.
        if (b != Reputation.Band.ALLIED && !species.isEmpty() && dev.primordia.neoforge.nether.NetherParts.netherBorn(p)
                && dev.primordia.neoforge.nether.NetherParts.nativeSpecies(p.server).contains(species))
            b = Reputation.Band.values()[b.ordinal() + 1];
        // A Nether rival of this species won by trade or trials: its kind is calm to the tribe across the Nether.
        if (b.ordinal() < Reputation.Band.FRIENDLY.ordinal() && dev.primordia.neoforge.tribe.NetherCamps.calmedByAlly(p, species))
            b = Reputation.Band.FRIENDLY;
        return b;
    }

    /** True once the player has met the species (befriended, hunted or hurt one). */
    public static boolean hasMet(ServerPlayer p, String species) {
        return !species.isEmpty() && ledger(p.server).known(of(p), Side.species(species));
    }

    /** Standing with every species the player has met, by species id. */
    public static Map<String, Integer> speciesStandings(ServerPlayer p) {
        return ledger(p.server).metersOf(of(p), Side.SPECIES);
    }

    public static RelationLedger.Change changeStanding(ServerPlayer p, String species, int delta) {
        return change(p.server, of(p), Side.species(species), delta);
    }

    /**
     * Moves a player's pre-ledger species reputation (kept on the player as {@code legacy_reputation} by the
     * evolution save upgrade) into the ledger, then clears it. Entries the ledger already has are left alone.
     */
    public static void adoptLegacy(ServerPlayer p) {
        EvolutionData e = Evolution.get(p);
        if (e.legacyReputation().isEmpty()) return;
        RelationsData d = data(p.server);
        Side me = Side.player(p.getUUID());
        e.legacyReputation().forEach((species, v) -> {
            if (!species.isEmpty()) d.ledger.adopt(me, Side.species(species), v);
        });
        d.setDirty();
        p.setData(dev.primordia.neoforge.Primordia.EVOLUTION, e.withoutLegacyReputation());
    }
}
