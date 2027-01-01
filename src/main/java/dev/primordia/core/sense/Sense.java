package dev.primordia.core.sense;

import dev.primordia.core.companion.Abilities;
import dev.primordia.core.part.PartDefinition;
import dev.primordia.core.part.PartSlot;

import java.util.Collection;
import java.util.EnumSet;
import java.util.Locale;
import java.util.Set;

/** What a scout can go by (docs/scouting.md). Not to be taken for the senses a companion warns with ({@link dev.primordia.core.companion.SenseRules}). */
public enum Sense {
    EYES, NOSE, EARS, HEAT;

    public String id() { return name().toLowerCase(Locale.ROOT); }

    /** The sense named in a part file, or null for a name nothing knows. */
    public static Sense parse(String id) {
        for (Sense s : values()) if (s.id().equals(id)) return s;
        return null;
    }

    /** The senses of a part file's {@code "senses"} list. Names nothing knows, from a newer datapack, are left out. */
    public static Set<Sense> parse(Collection<String> ids) {
        Set<Sense> out = EnumSet.noneOf(Sense.class);
        for (String id : ids) {
            Sense s = parse(id);
            if (s != null) out.add(s);
        }
        return out;
    }

    /** What a part gives: what its file says, eyes for any part in the eyes' place, ears for echo, and heat for sails that feel warm air rise. */
    public static Set<Sense> of(PartDefinition d) {
        Set<Sense> out = EnumSet.noneOf(Sense.class);
        out.addAll(d.senses());
        if (d.slot().is(PartSlot.EYES)) out.add(EYES);
        if (d.abilities().contains(Abilities.ECHO)) out.add(EARS);
        if (d.abilities().contains(Abilities.THERMAL)) out.add(HEAT);
        return out;
    }
}
