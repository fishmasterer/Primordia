package dev.primordia.core.galaxy.people;

import dev.primordia.core.galaxy.PlanetCharacter;
import dev.primordia.core.galaxy.PlanetRecipe;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.part.PartLookup;
import dev.primordia.core.wild.AlienBody;
import dev.primordia.core.wild.Coats;
import dev.primordia.core.wild.PlanetNatives;

import java.util.Random;
import java.util.SplittableRandom;

/** The body a planet's people wear (docs/planet-peoples.md): P1's body with hands, in P1's coat, made from the people's seed. */
public final class PeopleLook {
    private PeopleLook() {}

    /** The people's genome; empty when its body is unknown (a later version's). */
    public static java.util.Optional<Genome> of(PlanetRecipe planet, PlanetCharacter.People people, PartLookup lookup) {
        AlienBody body = AlienBody.of(people.body()).orElse(null);
        if (body == null) return java.util.Optional.empty();
        SplittableRandom seeds = new SplittableRandom(people.seed() ^ 0x7F4A7C159E3779B9L);
        Genome g = PlanetNatives.built(body, false, planet.gravity(), new Random(seeds.nextLong()), new Random(seeds.nextLong()), lookup);
        var coat = Coats.ALL.get(Math.floorMod(people.coat(), Coats.ALL.size()));
        return java.util.Optional.of(new Genome(g.format(), g.id(), g.name(), g.author(), g.segments(), g.spineLength(), g.parts(), coat,
                g.generation(), g.dnaSpent(), g.build()));
    }
}
