package dev.primordia.core.skill;

import dev.primordia.core.stage.Stage;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/** What somebody with a name gets better at by doing it: a player, or a hero of theirs (docs/skills.md). Each goes from 0 to {@link #TOP}. */
public enum Skill {
    CLAWS(Attribute.STRENGTH, Stage.CREATURE),
    TAIL(Attribute.STRENGTH, Stage.CREATURE),
    SHOOTING(Attribute.STRENGTH, Stage.CREATURE),
    RUNNING(Attribute.TOUGHNESS, Stage.CREATURE),
    EVADING(Attribute.TOUGHNESS, Stage.CREATURE),
    CARVING(Attribute.TOUGHNESS, Stage.TRIBE),
    SCOUTING(Attribute.CUNNING, Stage.CIVILIZATION),
    TACTICS(Attribute.CUNNING, Stage.CIVILIZATION),
    LOOTING(Attribute.CUNNING, Stage.CIVILIZATION),
    BEFRIENDING(Attribute.CHARM, Stage.CREATURE),
    LEADING(Attribute.CHARM, Stage.TRIBE),
    TRADING(Attribute.CHARM, Stage.CIVILIZATION),
    BUILDING(Attribute.WITS, Stage.CREATURE),
    PROVIDING(Attribute.WITS, Stage.TRIBE),
    HEALING(Attribute.WITS, Stage.TRIBE);

    public static final int TOP = 300;
    /** The three that are learnt with a part of the body each. */
    public static final List<Skill> FIGHTING = List.of(CLAWS, TAIL, SHOOTING);

    /** Three skills each. */
    public enum Attribute {
        STRENGTH, TOUGHNESS, CUNNING, CHARM, WITS;

        /** What it is saved as, and its key in the lang file. */
        public String id() {
            return name().toLowerCase(Locale.ROOT);
        }

        public static Optional<Attribute> byId(String id) {
            return Arrays.stream(values()).filter(a -> a.id().equals(id)).findFirst();
        }
    }

    public final Attribute attribute;
    /** The id of the stage it is first learnt in. */
    public final String opens;

    Skill(Attribute attribute, String opens) {
        this.attribute = attribute;
        this.opens = opens;
    }

    /** Whether it is one of {@link #FIGHTING}. */
    public boolean fights() {
        return attribute == Attribute.STRENGTH;
    }

    /** What it is saved as, and its key in the lang file. */
    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    public static Optional<Skill> byId(String id) {
        return Arrays.stream(values()).filter(s -> s.id().equals(id)).findFirst();
    }
}
