package dev.primordia.neoforge.civ.field;

import dev.primordia.core.civ.war.Party;
import dev.primordia.core.civ.war.RosterRules;
import dev.primordia.core.civ.war.Squad;
import dev.primordia.core.civ.war.SquadRules;
import dev.primordia.neoforge.civ.war.Armies;
import dev.primordia.neoforge.entity.CreatureEntity;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** Where an army that is more than its battle is written down: a player's own ({@link Own}), or a rival city's. Each thing is written as it happens. */
public interface FieldLedger {
    /** A new creature that fights as one of a unit, with its troop's numbers on. Not in the world yet. Empty if there is none to make. */
    Optional<CreatureEntity> made(ServerLevel level, FieldForce.Unit unit);

    /** Whether they have someone to tend the fallen, more of whom live then. */
    boolean healer(MinecraftServer server);

    /** What their morale adds to the nerve they begin with. */
    default double nerve(MinecraftServer server) {
        return 0;
    }

    /** The players' armies it is made of, that of whoever met the foe first. None for a rival city's or a lord's. */
    default List<Own> owns() {
        return List.of();
    }

    /** The player's army a squad of it is from, if it is from any. */
    default Optional<Own> own(@javax.annotation.Nullable UUID squad) {
        return squad == null ? Optional.empty() : owns().stream().filter(o -> o.has(squad)).findFirst();
    }

    /** How many of a squad have learnt enough for the next rank. */
    default int ready(MinecraftServer server, UUID squad) {
        return 0;
    }

    /** A lord or ruler who leads this side stands on the field in person: the body made for them takes their look, strength and name. */
    default void dress(MinecraftServer server, FieldForce.Lead lead, CreatureEntity body) {}

    /** That one went down there, so nothing is left to chance when the fight is over ({@link #fought}). */
    default void leaderFell(MinecraftServer server, FieldForce.Lead lead) {}

    /** One of a unit has fallen: gone for good, or hurt. */
    void fell(MinecraftServer server, FieldForce.Unit unit, boolean killed);

    /** Who a squad of it is, as it was when the battle began. */
    Optional<Squad> squad(UUID squad);

    /** Where the people of a squad live: a player's town, or a rival's city. Empty for robbers and for an army made up for a battle. */
    default Optional<Home> home(MinecraftServer server, @javax.annotation.Nullable UUID squad) {
        return Optional.empty();
    }

    /** What a people's home is like, and where it is. */
    record Home(dev.primordia.core.dwell.Dwelling dwelling, int x, int z) {
        /** How near its own hall a people fights as at home. */
        private static final double NEAR = 256;

        static Home of(dev.primordia.core.civ.rival.RivalCity c) {
            return new Home(c.dwelling(), c.x(), c.z());
        }

        public boolean near(double ax, double az) {
            return Math.hypot(ax - x, az - z) <= NEAR;
        }
    }

    /** The good its city is known for, which its troops have along; "" for none. */
    default String goods(MinecraftServer server) {
        return "";
    }

    /** What a beaten side had along besides its troops' own: money, so many of each item, and those it held, who are free now. */
    record Carried(int money, Map<String, Integer> goods, List<Squad> freed) {
        public static final Carried NONE = new Carried(0, Map.of(), List.of());
    }

    /**
     * The winner takes what this side carried, and it has it no more. Asked once, when the fight is won and before {@link #fought}.
     *
     * @param goods whether the winner can take its goods as well: only a player chooses from them
     */
    default Carried carried(MinecraftServer server, boolean goods) {
        return Carried.NONE;
    }

    /** Its city, for whoever takes something of theirs; "" for none. */
    default String from(MinecraftServer server) {
        return "";
    }

    /** Up to {@code n} of a unit's knocked out are the other side's captives now. Returns who they are, as captives. */
    Optional<Squad> captured(MinecraftServer server, UUID squad, int n);

    /** What a squad has learnt, and what its foes were worth against its own army. */
    void learnt(MinecraftServer server, UUID squad, double xp, double worth);

    /** It is over; {@code pride} is what a win is worth to those who won it. */
    void fought(MinecraftServer server, Armies.Outcome how, double pride);

    /** The same, and with {@code left} it was not fought out: the players of one side went, which is their loss and nobody else's ({@link Allied}). */
    default void fought(MinecraftServer server, Armies.Outcome how, double pride, boolean left) {
        fought(server, how, pride);
    }

    /** Whether a squad is written down here. */
    default boolean has(@javax.annotation.Nullable UUID squad) {
        return squad != null && squad(squad).isPresent();
    }

    /** The party on the roads this is, for a lord's: what its troops are known by among friends on a field. */
    default Optional<UUID> onRoads() {
        return Optional.empty();
    }

    /**
     * Players' armies and a rival lord's party who fight on one side (docs/joining-battles.md). Each thing is written down where the one it
     * happened to belongs, and each part hears how it ended. A battle the players walked out of is lost for them; for the lord it was never
     * fought out, and he settles it with his enemy as lords do.
     */
    record Allied(List<FieldLedger> parts) implements FieldLedger {
        public Allied {
            parts = List.copyOf(parts);
        }

        /** The part a squad is of. */
        Optional<FieldLedger> of(@javax.annotation.Nullable UUID squad) {
            return parts.stream().filter(l -> l.has(squad)).findFirst();
        }

        private Optional<FieldLedger> of(FieldForce.Unit unit) {
            return of(unit.squad());
        }

        @Override
        public Optional<Home> home(MinecraftServer server, @javax.annotation.Nullable UUID squad) {
            return of(squad).flatMap(l -> l.home(server, squad));
        }

        @Override
        public List<Own> owns() {
            return parts.stream().flatMap(l -> l.owns().stream()).toList();
        }

        @Override
        public boolean has(@javax.annotation.Nullable UUID squad) {
            return of(squad).isPresent();
        }

        @Override
        public Optional<CreatureEntity> made(ServerLevel level, FieldForce.Unit unit) {
            return of(unit).flatMap(l -> l.made(level, unit));
        }

        @Override
        public boolean healer(MinecraftServer server) {
            return false;
        }

        @Override
        public int ready(MinecraftServer server, UUID squad) {
            return of(squad).map(l -> l.ready(server, squad)).orElse(0);
        }

        @Override
        public void dress(MinecraftServer server, FieldForce.Lead lead, CreatureEntity body) {
            parts.forEach(l -> l.dress(server, lead, body));
        }

        @Override
        public void leaderFell(MinecraftServer server, FieldForce.Lead lead) {
            parts.forEach(l -> l.leaderFell(server, lead));
        }

        @Override
        public void fell(MinecraftServer server, FieldForce.Unit unit, boolean killed) {
            of(unit).ifPresent(l -> l.fell(server, unit, killed));
        }

        @Override
        public Optional<Squad> squad(UUID squad) {
            return of(squad).flatMap(l -> l.squad(squad));
        }

        @Override
        public Optional<Squad> captured(MinecraftServer server, UUID squad, int n) {
            return of(squad).flatMap(l -> l.captured(server, squad, n));
        }

        @Override
        public void learnt(MinecraftServer server, UUID squad, double xp, double worth) {
            of(squad).ifPresent(l -> l.learnt(server, squad, xp, worth));
        }

        @Override
        public void fought(MinecraftServer server, Armies.Outcome how, double pride) {
            parts.forEach(l -> l.fought(server, how, pride));
        }

        /** What lies on the field and what they carried is the lords': a player's army leaves nothing to those who beat it. */
        private java.util.stream.Stream<FieldLedger> lords() {
            return parts.stream().filter(l -> l.owns().isEmpty());
        }

        @Override
        public String goods(MinecraftServer server) {
            return lords().map(l -> l.goods(server)).filter(s -> !s.isEmpty()).findFirst().orElse("");
        }

        @Override
        public String from(MinecraftServer server) {
            return lords().map(l -> l.from(server)).filter(s -> !s.isEmpty()).findFirst().orElse("");
        }

        @Override
        public Carried carried(MinecraftServer server, boolean goods) {
            int money = 0;
            Map<String, Integer> items = new java.util.TreeMap<>();
            List<Squad> freed = new java.util.ArrayList<>();
            for (FieldLedger l : lords().toList()) {
                Carried c = l.carried(server, goods);
                money += c.money();
                c.goods().forEach((k, n) -> items.merge(k, n, Integer::sum));
                freed.addAll(c.freed());
            }
            return new Carried(money, items, freed);
        }

        @Override
        public void fought(MinecraftServer server, Armies.Outcome how, double pride, boolean left) {
            for (FieldLedger l : parts) l.fought(server, left && l.owns().isEmpty() ? Armies.Outcome.DRAWN : how, pride);
        }
    }

    /** The armies of friends who fight side by side. Each thing is written down where the one it happened to belongs. */
    record Joint(List<Own> owns) implements FieldLedger {
        public Joint {
            owns = List.copyOf(owns);
        }

        private Optional<Own> of(FieldForce.Unit unit) {
            return own(unit.squad());
        }

        @Override
        public Optional<Home> home(MinecraftServer server, @javax.annotation.Nullable UUID squad) {
            return owns.getFirst().home(server, squad);
        }

        @Override
        public boolean has(@javax.annotation.Nullable UUID squad) {
            return own(squad).isPresent();
        }

        @Override
        public Optional<CreatureEntity> made(ServerLevel level, FieldForce.Unit unit) {
            return of(unit).flatMap(o -> o.made(level, unit));
        }

        @Override
        public boolean healer(MinecraftServer server) {
            return owns.getFirst().healer(server);
        }

        @Override
        public int ready(MinecraftServer server, UUID squad) {
            return own(squad).map(o -> o.ready(server, squad)).orElse(0);
        }

        @Override
        public void fell(MinecraftServer server, FieldForce.Unit unit, boolean killed) {
            of(unit).ifPresent(o -> o.fell(server, unit, killed));
        }

        @Override
        public Optional<Squad> squad(UUID squad) {
            return own(squad).flatMap(o -> o.squad(squad));
        }

        @Override
        public Optional<Squad> captured(MinecraftServer server, UUID squad, int n) {
            return own(squad).flatMap(o -> o.captured(server, squad, n));
        }

        @Override
        public void learnt(MinecraftServer server, UUID squad, double xp, double worth) {
            own(squad).ifPresent(o -> o.learnt(server, squad, xp, worth));
        }

        @Override
        public void fought(MinecraftServer server, Armies.Outcome how, double pride) {
            owns.forEach(o -> o.fought(server, how, pride));
        }
    }

    /** An army that marches with a player, and those of the heroes who go along with it. */
    record Own(Party party, List<Party> more) implements FieldLedger {
        @Override
        public Optional<Home> home(MinecraftServer server, @javax.annotation.Nullable UUID squad) {
            return dev.primordia.neoforge.civ.TownSavedData.get(server).get(party.town()).map(t -> new Home(dev.primordia.core.dwell.Dwelling.LAND, t.hall().x(), t.hall().z()));
        }

        @Override
        public List<Own> owns() {
            return List.of(this);
        }

        /** The player who leads it, or the hero of one that goes alone. */
        public UUID leader() {
            return party.leader().id();
        }

        @Override
        public boolean has(@javax.annotation.Nullable UUID stack) {
            return stack != null && has0(stack);
        }

        private boolean has0(UUID stack) {
            return party.roster().stack(stack).isPresent() || more.stream().anyMatch(p -> p.roster().stack(stack).isPresent());
        }

        /** Whether a party is one of these. */
        boolean is(UUID id) {
            return party.id().equals(id) || more.stream().anyMatch(p -> p.id().equals(id));
        }

        /** The one of them a stack marches with. */
        private Party of(UUID stack) {
            return more.stream().filter(p -> p.roster().stack(stack).isPresent()).findFirst().orElse(party);
        }

        @Override
        public Optional<CreatureEntity> made(ServerLevel level, FieldForce.Unit unit) {
            return unit.squad() == null ? Optional.empty() : Armies.fighter(level, of(unit.squad()), unit.squad());
        }

        @Override
        public boolean healer(MinecraftServer server) {
            return Armies.healer(server, party);
        }

        @Override
        public double nerve(MinecraftServer server) {
            return RosterRules.nerve(RosterRules.morale(Armies.morale(server, party)));
        }

        @Override
        public int ready(MinecraftServer server, UUID squad) {
            return Armies.get(server, of(squad).id()).stream().flatMap(p -> p.roster().stacks().stream()).filter(s -> s.id().equals(squad)).mapToInt(SquadRules::raises).sum();
        }

        @Override
        public void fell(MinecraftServer server, FieldForce.Unit unit, boolean killed) {
            if (unit.squad() != null) Armies.fell(server, of(unit.squad()), unit.squad(), killed);
        }

        @Override
        public Optional<Squad> squad(UUID squad) {
            return party.roster().stack(squad);
        }

        @Override
        public Optional<Squad> captured(MinecraftServer server, UUID squad, int n) {
            return Armies.captured(server, of(squad), squad, n);
        }

        @Override
        public void learnt(MinecraftServer server, UUID squad, double xp, double worth) {
            Armies.learnt(server, of(squad), squad, xp * worth);
        }

        @Override
        public void fought(MinecraftServer server, Armies.Outcome how, double pride) {
            Armies.fought(server, party, how, pride);
            more.forEach(p -> Armies.fought(server, p, how, pride));
        }
    }
}
