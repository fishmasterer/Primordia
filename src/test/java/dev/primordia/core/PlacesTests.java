package dev.primordia.core;

import dev.primordia.core.voice.Places;
import dev.primordia.core.voice.Places.Bed;
import dev.primordia.core.voice.Places.Land;
import dev.primordia.core.voice.Places.Life;
import dev.primordia.core.voice.Places.Spot;

import java.io.File;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.SplittableRandom;

import static dev.primordia.core.CoreTests.check;

/** What a place sounds like: which background beds play where, and how loud. Run from CoreTests. */
final class PlacesTests {
    private PlacesTests() {}

    private static Spot at(Land land, boolean night, double sky, double depth, double y, boolean wet, boolean rain, int settled) {
        return new Spot(land, night, sky, depth, y, wet, rain, settled);
    }

    static void run() {
        Map<Bed, Float> day = Places.beds(at(Land.MEADOW, false, 1, 0, 70, false, false, 0));
        check("places: a meadow by day is one bed", day.keySet().equals(Set.of(Bed.MEADOW_DAY)));
        check("places: and another by night", Places.beds(at(Land.MEADOW, true, 1, 0, 70, false, false, 0)).keySet().equals(Set.of(Bed.MEADOW_NIGHT)));
        check("places: high up it is wind", Places.beds(at(Land.FOREST, false, 1, 0, 190, false, false, 0)).keySet().equals(Set.of(Bed.HEIGHTS)));
        Spot house = at(Land.MEADOW, false, 0, 4, 70, false, false, 0);
        float in = Places.beds(house).get(Bed.MEADOW_DAY);
        check("places: a house muffles the outdoors but isn't a cave", in > 0 && in < 0.4 * day.get(Bed.MEADOW_DAY));
        check("places: no far-off calls through a roof", !Places.lively(house, Bed.MEADOW_DAY, Life.DAY_PIPER));
        Spot cave = at(Land.MEADOW, false, 0, 30, 40, false, false, 0);
        check("places: under the ground it is a cave", Places.beds(cave).keySet().equals(Set.of(Bed.CAVE)) && Places.lively(cave, Bed.CAVE, Life.CAVE_DRIP));
        check("places: further down a deep one", Places.beds(at(Land.MEADOW, false, 0, 90, -30, false, false, 0)).keySet().equals(Set.of(Bed.DEEP_CAVE)));
        check("places: an overhang with sky to see is not a cave", Places.beds(at(Land.MEADOW, false, 0.4, 30, 40, false, false, 0)).containsKey(Bed.MEADOW_DAY));

        Spot rain = at(Land.FOREST, false, 1, 0, 70, false, true, 0);
        check("places: rain quiets insects", Places.beds(rain).get(Bed.FOREST_DAY) < 0.5 * Places.LOUD && !Places.lively(rain, Bed.FOREST_DAY, Life.DAY_CHATTER)
                && Places.lively(rain, Bed.FOREST_DAY, Life.GUST));
        check("places: rain leaves wind alone", Places.beds(at(Land.DESERT, false, 1, 0, 70, false, true, 0)).get(Bed.DESERT) > 0.9 * Places.LOUD);

        check("places: under the sea", Places.beds(at(Land.SEA, false, 0.5, 0, 50, true, false, 0)).keySet().equals(Set.of(Bed.UNDERSEA)));
        check("places: on the sea it is waves", Places.beds(at(Land.SEA, false, 1, 0, 64, false, false, 0)).keySet().equals(Set.of(Bed.COAST)));

        float few = Places.beds(at(Land.MEADOW, false, 1, 0, 70, false, false, Places.TOWN_FROM)).getOrDefault(Bed.TOWN, 0f);
        Map<Bed, Float> town = Places.beds(at(Land.MEADOW, false, 1, 0, 70, false, false, 60));
        check("places: a pack of five is no town", !Places.beds(at(Land.MEADOW, false, 1, 0, 70, false, false, Places.TOWN_FROM - 1)).containsKey(Bed.TOWN));
        check("places: a town grows louder with its people, over a quieter land", few > 0 && few < town.get(Bed.TOWN) && town.get(Bed.MEADOW_DAY) < day.get(Bed.MEADOW_DAY));
        check("places: a town is quieter at night", Places.beds(at(Land.MEADOW, true, 1, 0, 70, false, false, 60)).get(Bed.TOWN) < town.get(Bed.TOWN));
        check("places: silent land stays silent", Places.beds(at(Land.NONE, false, 1, 0, 70, false, false, 60)).isEmpty());

        boolean fine = true;
        for (Land l : Land.values()) for (int n = 0; n < 16; n++)
            for (float v : Places.beds(at(l, (n & 1) != 0, (n & 2) != 0 ? 1 : 0, (n & 4) != 0 ? 40 : 0, 60, (n & 8) != 0, false, 30)).values()) fine &= v > 0 && v <= (float) Places.LOUD;
        check("places: no bed is louder than a background", fine);

        check("places: beds rest longer than they are heard", Places.REST_MIN >= 2 * Places.SPELL_MAX);
        boolean fresh = true;
        Life before = null;
        for (int i = 0; i < 200; i++) {
            Life next = Places.next(Bed.DEEP_CAVE.lives(), before, new SplittableRandom(i)).orElse(null);
            fresh &= next != null && next != before;
            before = next;
        }
        check("places: a far-off sound never comes twice running", fresh && Places.next(List.of(Life.GUST), Life.GUST, new SplittableRandom(1)).isEmpty());

        // Every biome of our own worlds has a sound, so a new one can't be left silent by mistake.
        String[] biomes = new File("src/main/resources/data/primordia/worldgen/biome").list((d, n) -> n.endsWith(".json"));
        check("places: own biomes found", biomes != null && biomes.length > 20);
        for (String b : biomes) {
            String id = b.replace(".json", "");
            check("places: " + id + " has a sound", (Places.ownLand(id) == Land.NONE) == Set.of("aboard", "deep").contains(id));
        }
    }
}
