package dev.primordia.neoforge.civ.field;

import dev.primordia.core.battle.Plan;
import dev.primordia.core.civ.war.Party;
import dev.primordia.core.civ.war.Squad;
import dev.primordia.core.civ.war.SquadRules;
import dev.primordia.core.civ.war.Troop;
import dev.primordia.core.genome.Genome;
import dev.primordia.neoforge.civ.war.Armies;
import dev.primordia.neoforge.entity.CreatureEntity;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * One side of a battle before it is on the field: whose bodies they are, the colour they wear, what their commander is like,
 * and their groups. A player's own army ({@link Armies}) is written down there too: who falls, and what its squads learn.
 *
 * @param body  the body of everyone who has none of their own
 * @param ledger where the army they are is written down, or null for one made up for this battle
 * @param heroes those with a name who fight along on a battlefield. They are none of the army's count
 */
public record FieldForce(Genome body, int colour, Plan.Nature nature, List<Unit> units, @Nullable FieldLedger ledger, List<Lead> heroes) {
    /**
     * A hero who fights among these units, as one of the captains of the biggest of them ({@code Heroes}).
     *
     * @param as   their creature as it is saved, of which a copy goes to the battle
     * @param tier how good a fighter they are, as a troop of that tier
     * @param with the stacks they may be among
     * @param leads the rival city whose lord or ruler this is, who fights as one of their own people in their own cloak; null for a hero
     */
    public record Lead(UUID id, UUID owner, net.minecraft.nbt.CompoundTag as, int tier, java.util.Set<UUID> with, @Nullable UUID leads) {
        public Lead(UUID id, UUID owner, net.minecraft.nbt.CompoundTag as, int tier, java.util.Set<UUID> with) {
            this(id, owner, as, tier, with, null);
        }
    }

    public FieldForce(Genome body, int colour, Plan.Nature nature, List<Unit> units, @Nullable FieldLedger ledger) {
        this(body, colour, nature, units, ledger, List.of());
    }

    /**
     * So many of one troop, the first of them their captain if they have one.
     *
     * @param squad the squad or stack they are in their army, or null
     */
    public record Unit(Troop troop, int count, boolean captain, @Nullable UUID squad) {}

    public FieldForce {
        units = List.copyOf(units);
        heroes = List.copyOf(heroes);
    }

    public int count() {
        return units.stream().mapToInt(Unit::count).sum();
    }

    /** What they are worth together, a Guard being 1. */
    public double strength() {
        return units.stream().mapToDouble(u -> u.count() * Squad.Rank.at(u.troop().tier()).strength()).sum();
    }

    /** The army a player has with them, those of it who can fight, and of the captains who go along ({@code Captains}). Empty without one. */
    public static Optional<FieldForce> of(ServerPlayer p, Genome body, int colour) {
        MinecraftServer server = p.server;
        Party army = Armies.with(p).orElse(null);
        if (army == null) return Optional.empty();
        List<Unit> units = new ArrayList<>();
        List<Party> all = new ArrayList<>(List.of(army));
        all.addAll(dev.primordia.neoforge.civ.hero.Captains.joins(p, Armies.number(server, army)));
        for (Party a : all) for (Armies.Unit u : Armies.units(server, a)) {
            Troop troop = u.squad().troop().or(() -> best(Troop.Group.LINE, u.squad().rank().tier())).orElse(null);
            if (troop != null && u.fit() > 0) units.add(new Unit(troop, u.fit(), u.fit() >= CAPTAINED, u.squad().id()));
        }
        return units.isEmpty() ? Optional.empty() : Optional.of(new FieldForce(body, colour, Plan.Nature.player(), units, new FieldLedger.Own(army, List.copyOf(all.subList(1, all.size()))),
                dev.primordia.neoforge.civ.hero.HeroFights.leads(p, all)));
    }

    /** A group smaller than this has no captain. */
    static final int CAPTAINED = 4;

    /**
     * An army of about this many for trying a battle out: a line, some who shoot, some who break a line and some who run.
     *
     * @param tier 1 to 4, how good they are
     */
    public static FieldForce sample(Genome body, int colour, Plan.Nature nature, int count, int tier) {
        List<Unit> units = new ArrayList<>();
        int shots = count / 4, shock = count / 6, fast = count / 6, line = count - shots - shock - fast;
        add(units, Troop.Group.LINE, tier, line);
        add(units, Troop.Group.SHOTS, tier, shots);
        add(units, Troop.Group.SHOCK, tier, shock);
        add(units, Troop.Group.RIDERS, tier, fast);
        return new FieldForce(body, colour, nature, units, null);
    }

    /** One kind of troop only, led as a strong city's. */
    public static FieldForce forTests(Genome body, Troop.Group group, int tier, int count) {
        List<Unit> units = new ArrayList<>();
        add(units, group, tier, count);
        return new FieldForce(body, 0x3F6FD8, Plan.Nature.city(5), units, null);
    }

    /** One troop only. */
    public static FieldForce forTests(Genome body, Troop troop, int count) {
        return new FieldForce(body, 0x3F6FD8, Plan.Nature.city(5), List.of(new Unit(troop, count, false, null)), null);
    }

    private static void add(List<Unit> units, Troop.Group group, int tier, int count) {
        if (count > 0) best(group, tier).ifPresent(t -> units.add(new Unit(t, count, count >= CAPTAINED, null)));
    }

    static Optional<Troop> best(Troop.Group group, int tier) {
        return Troop.all().stream().filter(t -> t.role().group() == group && t.lands().isEmpty() && !t.elite() && t.tier() <= tier && t.root().body().stream().allMatch(b -> b.can().isEmpty())).max(Comparator.comparingInt(Troop::tier));
    }

    /** The unit a hero is among: the biggest of those they may be with that no other hero has, first of those who stay on the ground, or the biggest. Null where none of them came. */
    @Nullable
    static Unit among(Lead h, List<Unit> units, java.util.Set<Unit> led) {
        return units.stream().filter(u -> u.squad() != null && h.with().contains(u.squad())).max(Comparator.comparing((Unit u) -> !led.contains(u)).thenComparing(u -> !u.troop().role().has(Troop.Trait.FLIES) && !u.troop().role().has(Troop.Trait.DIGS)).thenComparingInt(Unit::count)).orElse(null);
    }

    /** This side with a friend's army beside it: one side, of which each army keeps its own record. */
    FieldForce with(FieldForce friend) {
        List<Unit> all = new ArrayList<>(units);
        all.addAll(friend.units);
        List<Lead> named = new ArrayList<>(heroes);
        named.addAll(friend.heroes);
        List<FieldLedger.Own> owns = new ArrayList<>(owns());
        owns.addAll(friend.owns());
        FieldLedger both = owns.isEmpty() ? ledger : new FieldLedger.Joint(owns);
        if (!players(ledger) || !players(friend.ledger)) { // a lord's party is among them: each part keeps its own record
            List<FieldLedger> parts = new ArrayList<>();
            for (FieldLedger l : new FieldLedger[]{ledger, friend.ledger}) {
                if (l instanceof FieldLedger.Allied a) parts.addAll(a.parts());
                else if (l != null) parts.add(l);
            }
            both = parts.size() == 1 ? parts.getFirst() : parts.isEmpty() ? null : new FieldLedger.Allied(parts);
        }
        return new FieldForce(body, colour, nature, all, both, named);
    }

    private static boolean players(@Nullable FieldLedger l) {
        return l == null || l instanceof FieldLedger.Own || l instanceof FieldLedger.Joint;
    }

    /**
     * Whose a unit is among those who fight side by side: the player's who leads its army, or the party's of a lord who fights beside players.
     * Null where the whole side is one army's, or nobody's.
     */
    @Nullable
    UUID whose(Unit unit) {
        UUID player = own(unit).map(FieldLedger.Own::leader).orElse(null);
        if (player != null || !(ledger instanceof FieldLedger.Allied a)) return player;
        return a.of(unit.squad()).flatMap(FieldLedger::onRoads).orElse(null);
    }

    /** What the lord is called whose unit this is, where one fights beside players; "" otherwise. */
    String lord(MinecraftServer server, Unit unit) {
        return ledger instanceof FieldLedger.Allied a ? a.of(unit.squad()).filter(l -> l.owns().isEmpty()).map(l -> l.from(server)).orElse("") : "";
    }

    /** The players' armies in it. */
    List<FieldLedger.Own> owns() {
        return ledger == null ? List.of() : ledger.owns();
    }

    /** The player's army a unit is from, if it is from any. */
    Optional<FieldLedger.Own> own(Unit unit) {
        return ledger == null ? Optional.empty() : ledger.own(unit.squad());
    }

    /** Whether this is an enemy army that is more than its battle, whose fallen leave something: between players there is only what was theirs. */
    boolean leaves() {
        return ledger != null && (ledger.owns().isEmpty() || ledger instanceof FieldLedger.Allied a && a.parts().stream().anyMatch(l -> l.owns().isEmpty()));
    }

    /** The same for one unit of it: a player's troops beside a lord's leave nothing, the lord's do. */
    boolean leaves(Unit unit) {
        return leaves() && own(unit).isEmpty();
    }

    // ---- what is written down of an army ----------------------------------------------------------------------

    /** A creature from the army's own record, or empty for an army made up for this battle. */
    Optional<CreatureEntity> made(ServerLevel level, Unit unit) {
        return ledger == null ? Optional.empty() : ledger.made(level, unit);
    }

    /** The body of the people a unit is of, as it is without whatever the unit has grown since. */
    Genome people(MinecraftServer server, Unit unit) {
        return ledger == null || unit.squad() == null ? body : ledger.squad(unit.squad()).flatMap(s -> dev.primordia.neoforge.civ.war.Garrisons.look(server, s)).orElse(body);
    }

    Optional<FieldLedger.Home> home(MinecraftServer server, Unit unit) {
        return ledger == null ? Optional.empty() : ledger.home(server, unit.squad());
    }

    /** What a unit makes of hour and ground, and how it holds: {@code worn} is the body it fights in. */
    dev.primordia.core.battle.Breed breed(MinecraftServer server, Unit unit, Genome worn) {
        return dev.primordia.core.battle.Breed.of(people(server, unit), home(server, unit).map(FieldLedger.Home::dwelling).orElse(dev.primordia.core.dwell.Dwelling.LAND), worn, dev.primordia.neoforge.data.PartDataLoader.INSTANCE);
    }

    boolean healer(MinecraftServer server) {
        return ledger != null && ledger.healer(server);
    }

    /** Whether somebody tends the fallen of a unit: whoever came with it. */
    boolean healer(MinecraftServer server, Unit unit) {
        return own(unit).map(o -> o.healer(server)).orElseGet(() -> healer(server));
    }

    /** Whoever leads them in person takes their own look. */
    void dress(MinecraftServer server, Lead lead, CreatureEntity body) {
        if (ledger != null) ledger.dress(server, lead, body);
    }

    /** Whoever leads them in person is down. */
    void leaderFell(MinecraftServer server, Lead lead) {
        if (ledger != null) ledger.leaderFell(server, lead);
    }

    /** One of them has fallen. Only an army remembers. */
    void fell(MinecraftServer server, Unit unit, boolean killed) {
        if (ledger != null) ledger.fell(server, unit, killed);
    }

    /** What a unit's nerve begins at, above or below what anyone's does. */
    double nerve(MinecraftServer server, Unit unit) {
        return ledger == null ? 0 : own(unit).map(o -> o.nerve(server)).orElseGet(() -> ledger.nerve(server));
    }

    /** How many of a unit have learnt enough for the next rank. */
    int ready(MinecraftServer server, Unit unit) {
        return ledger == null || unit.squad() == null ? 0 : ledger.ready(server, unit.squad());
    }

    void learnt(MinecraftServer server, UUID squad, double xp, FieldForce foes) {
        if (ledger != null && xp > 0) ledger.learnt(server, squad, xp, SquadRules.worth(strength(), foes.strength()));
    }

    void fought(MinecraftServer server, Armies.Outcome how, FieldForce foes) {
        fought(server, how, foes, false);
    }

    /** @param left it was not fought out: the players of one side went */
    void fought(MinecraftServer server, Armies.Outcome how, FieldForce foes, boolean left) {
        if (ledger != null) ledger.fought(server, how, dev.primordia.core.civ.war.RosterRules.won(power(), foes.power(), dev.primordia.core.civ.war.RosterRules.IN_THE_FIELD), left);
    }

    private double power() {
        return units.stream().mapToDouble(u -> u.count() * SquadRules.power(u.troop().tier())).sum();
    }
}
