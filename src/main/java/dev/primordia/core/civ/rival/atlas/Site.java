package dev.primordia.core.civ.rival.atlas;

/**
 * Something that stands on the Atlas.
 *
 * @param colour its people's colour, 0xRRGGBB
 * @param state  what shows on it beside that: a spring's cave, a post that has faded, or ""
 */
public record Site(Kind kind, int x, int z, int colour, String state) {
    /** What it is, those that matter most first: where two would stand in each other's way the later one gives way. {@code room}: how far its ground reaches, in columns. */
    public enum Kind {
        HALL(10.5), CITY(13), TOWN(10), CASTLE(6.5), VILLAGE(9), RUMOUR(7), CAMP(5), SPRING(2.6), POST(2.2), NODE(2.2), WRECK(1.8);

        public final double room;

        Kind(double room) { this.room = room; }

        /** Whether it stays on the map however little room there is. */
        public boolean stays() { return ordinal() <= RUMOUR.ordinal(); }
    }

    public static Kind sized(String size) {
        return switch (size) { case "city" -> Kind.CITY; case "town" -> Kind.TOWN; default -> Kind.VILLAGE; };
    }
}
