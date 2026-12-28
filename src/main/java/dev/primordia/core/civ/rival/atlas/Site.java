package dev.primordia.core.civ.rival.atlas;

import dev.primordia.core.civ.CitySize;
import dev.primordia.core.civ.Wellsprings;
import dev.primordia.core.civ.rival.AtlasView;
import dev.primordia.core.civ.rival.RivalCityLayout;
import dev.primordia.core.tribe.CampPlan;

/**
 * Something that stands on the Atlas.
 *
 * @param colour its people's colour, 0xRRGGBB
 * @param state  what shows on it beside that: a spring's cave, a post that has faded, or ""
 * @param reach  how far its real ground goes from its middle along an axis, in blocks: far less than it is drawn when seen from afar
 */
public record Site(Kind kind, int x, int z, int colour, String state, int reach) {
    /** One as large as its kind usually is. */
    public Site(Kind kind, int x, int z, int colour, String state) { this(kind, x, z, colour, state, kind.reach); }

    /** What it is, those that matter most first: where two would stand in each other's way the later one gives way. {@code room}: how far its ground reaches, in columns; {@code tall}: how high it stands; {@code reach}: how far it usually does in the world, in blocks. */
    public enum Kind {
        HALL(10.5, 6, RivalCityLayout.footprint(CitySize.CITY)), CITY(13, 9, RivalCityLayout.footprint(CitySize.CITY)), TOWN(10, 6, RivalCityLayout.footprint(CitySize.TOWN)),
        CASTLE(6.5, 9.2, RivalCityLayout.footprint(CitySize.CASTLE)), VILLAGE(9, 5, RivalCityLayout.footprint(CitySize.VILLAGE)), RUMOUR(7, 0.5, AtlasView.RUMOUR_WIDTH / 2),
        CAMP(5, 3.6, CampPlan.REACH), SPRING(2.6, 2.8, Wellsprings.RADIUS), POST(2.2, 2.8, 3), NODE(2.2, 1.2, 3), WRECK(1.8, 1.2, 3);

        public final double room, tall;
        public final int reach;

        Kind(double room, double tall, int reach) {
            this.room = room;
            this.tall = tall;
            this.reach = reach;
        }

        /** Whether it stays on the map however little room there is. */
        public boolean stays() { return ordinal() <= RUMOUR.ordinal(); }
    }

    public static Kind sized(String size) {
        return switch (size) { case "city" -> Kind.CITY; case "town" -> Kind.TOWN; default -> Kind.VILLAGE; };
    }
}
