package dev.primordia.core.galaxy.people;

import java.util.List;

/**
 * What a camp asks of visitors (docs/planet-peoples.md, "Needs"), one at a time: the chief stands at the totem with a
 * sign of it and says it when someone comes near. Any team may meet it; the camp remembers the team that did, and a
 * second team that brings what was asked the same day is paid as well. A need never fails while nobody is there.
 *
 * @param kind     what is asked, or {@link Kind#NONE}
 * @param since    the world day it was asked
 * @param other    for {@link Kind#FEUD}: the camp a peace gift is to be carried to; else -1
 * @param item     for {@link Kind#SICK}: the plant to bring (a block id); for {@link Kind#FETCH}: the ground and the item, as a city's ask has them; else ""
 * @param progress for {@link Kind#HUNGRY}: food brought so far toward {@link PeopleNeeds#hungerMet}
 * @param metDay   the day it was met, or -1 while it is open; a met need goes at the next dawn
 * @param paid     the teams paid for meeting it, so each is paid once
 */
public record Need(Kind kind, long since, int other, String item, int progress, long metDay, List<String> paid) {
    public static final Need NONE = new Need(Kind.NONE, 0, -1, "", 0, -1, List.of());

    public Need {
        item = item == null ? "" : item;
        paid = List.copyOf(paid);
    }

    public enum Kind {
        NONE,
        /** Bring food. */
        HUNGRY,
        /** A beast of the planet is taking members: drive it off. */
        BEAST,
        /** Carry a gift from this chief to the chief of the camp it feuds with. */
        FEUD,
        /** A young one is out on the land: bring it home. */
        LOST,
        /** Bring a plant that grows in another region of the planet. */
        SICK,
        /** Bring a thing from ground their body can't take ({@code CityNeeds.Reach}), as a city asks. */
        FETCH;

        /** Asked because of what their own body lacks. */
        public boolean gap() {
            return this == BEAST || this == LOST || this == FETCH;
        }

        public String id() {
            return name().toLowerCase(java.util.Locale.ROOT);
        }
    }

    public static Need of(Kind kind, long day, int other, String item) {
        return new Need(kind, day, other, item, 0, -1, List.of());
    }

    public boolean none() {
        return kind == Kind.NONE;
    }

    /** Asked and not yet met. */
    public boolean open() {
        return kind != Kind.NONE && metDay < 0;
    }

    public Need withProgress(int p) {
        return new Need(kind, since, other, item, p, metDay, paid);
    }

    /** The same need, met on {@code day} and paid to {@code team}. */
    public Need metBy(String team, long day) {
        List<String> p = new java.util.ArrayList<>(paid);
        if (!p.contains(team)) p.add(team);
        return new Need(kind, since, other, item, progress, metDay < 0 ? day : metDay, p);
    }
}
