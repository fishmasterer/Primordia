package dev.primordia.core.galaxy;

import dev.primordia.core.galaxy.PlanetCharacter.Day;
import dev.primordia.core.galaxy.PlanetCharacter.Sky;

import dev.primordia.core.wild.PlanetNatives;

import java.util.ArrayList;
import java.util.List;

/**
 * What a pilot reads of a planet's character from orbit, and the Journal keeps: who lives there, its day, its sky and
 * its weather. In Spore the tech level is read before landing; so it is here. Each line is lang key suffixes under
 * {@code primordia.ui.planet.trait.}, joined by commas: the first is a whole phrase, the rest follow it in lower case.
 */
public final class PlanetTraits {
    private PlanetTraits() {}

    public static List<String> lines(PlanetRecipe planet) {
        PlanetCharacter c = planet.character();
        List<String> out = new ArrayList<>(WorldGifts.of(planet).map(WorldGifts::lines).orElse(List.of()));
        if (c.tech() != PlanetCharacter.Tech.NONE) out.add("tech." + c.tech().id());
        String life = life(planet);
        if (!life.isEmpty()) out.add(life);
        out.add(day(c.day()));
        out.add(sky(c.sky()));
        if (!planet.airless()) {
            String weather = "weather." + c.weather().kind().id();
            out.add(c.weather().aurora() ? weather + ",weather.aurora" : weather);
        }
        return out;
    }

    /** How much lives there, or the odd way it does, and a giant if one roams. Nothing for a fair planet: that is the usual. */
    static String life(PlanetRecipe planet) {
        if (planet.life().homes().isEmpty()) return "";
        PlanetCharacter c = planet.character();
        PlanetCharacter.Ecology e = PlanetNatives.ecology(planet);
        List<String> parts = new ArrayList<>();
        if (e != PlanetCharacter.Ecology.PLAIN) parts.add("life." + e.id());
        else if (c.grade() != PlanetCharacter.Grade.FAIR) parts.add("life." + c.grade().id());
        if (PlanetNatives.giant(planet).isPresent()) parts.add("life.giant");
        return String.join(",", parts);
    }

    static String day(Day d) {
        if (d.locked()) return "day." + d.spin().id();
        return d.length() < Day.HOME ? "day.short" : d.length() > Day.HOME ? "day.long" : "day.home";
    }

    static String sky(Sky s) {
        List<String> parts = new ArrayList<>();
        parts.add("sky.moons." + s.moons().size());
        if (s.ring().kind() != PlanetCharacter.RingKind.NONE) parts.add("sky.ring." + s.ring().kind().id());
        if (s.secondSun()) parts.add("sky.second_sun");
        if (s.giant().isPresent()) parts.add("sky.giant");
        return String.join(",", parts);
    }

    /** Whether a line says the planet has people. */
    public static boolean peopled(List<String> lines) {
        return lines.stream().anyMatch(l -> l.equals("tech.tribe") || l.equals("tech.city") || l.equals("tech.nations"));
    }
}
