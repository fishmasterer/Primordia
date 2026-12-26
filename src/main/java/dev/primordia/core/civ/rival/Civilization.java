package dev.primordia.core.civ.rival;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * A rival civilization ({@code docs/civilizations.md}): a few cities of one world under one ruler, who is the chief of its
 * capital. It belongs to its world and to no town. Immutable; the rules that change it are {@link CivilizationRules}.
 *
 * @param colour  the colour its cities share, 0xRRGGBB; and {@code look} the trait whose streets they build
 * @param capital the city its ruler sits in; once it has fallen, the last one it had
 * @param reign   how many rulers it has had before this one
 * @param members its cities, in the order they came to it; none once it has fallen
 * @param lost    the cities that towns took from it, which come back to it if they are ever free again
 */
public record Civilization(UUID id, String dim, String name, int colour, RivalTrait look, UUID capital, int reign, List<Member> members, List<UUID> lost) {
    /** A city of it, and what the city's chief thinks of the ruler, -100 to 100; nothing reads that yet. */
    public record Member(UUID city, int ofRuler) {
        public Member {
            ofRuler = Math.max(-100, Math.min(100, ofRuler));
        }
    }

    public Civilization {
        members = List.copyOf(members);
        lost = List.copyOf(lost);
    }

    public boolean has(UUID city) {
        for (Member m : members) if (m.city().equals(city)) return true;
        return false;
    }

    public List<UUID> cities() {
        return members.stream().map(Member::city).toList();
    }

    /** No city is left to it. The record stays. */
    public boolean fallen() {
        return members.isEmpty();
    }

    /** One city alone is a lone city to anyone who meets it, whatever it once was. */
    public boolean alone() {
        return members.size() < 2;
    }

    /** What to call it: its own name, or nothing while it is one city. */
    public Optional<String> title() {
        return alone() ? Optional.empty() : Optional.of(name);
    }

    public Civilization withCapital(UUID city, int newReign) {
        return new Civilization(id, dim, name, colour, look, city, newReign, members, lost);
    }

    /** With this city among its own, no longer lost. */
    public Civilization with(UUID city) {
        if (has(city)) return this;
        List<Member> m = new ArrayList<>(members);
        m.add(new Member(city, 0));
        return new Civilization(id, dim, name, colour, look, capital, reign, m, lost.stream().filter(c -> !c.equals(city)).toList());
    }

    /** Without this city; {@code remembered} if it may come back. */
    public Civilization without(UUID city, boolean remembered) {
        if (!has(city) && !lost.contains(city)) return this;
        List<UUID> l = new ArrayList<>(lost);
        l.remove(city);
        if (remembered) l.add(city);
        return new Civilization(id, dim, name, colour, look, capital, reign, members.stream().filter(m -> !m.city().equals(city)).toList(), l);
    }
}
