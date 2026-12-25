package dev.primordia.core.galaxy;

import dev.primordia.core.terrain.StampField;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * The colours of a generated planet's grass and leaves, 0xRRGGBB (docs/generated-planets.md, "Plant colours"). Worked
 * out from the planet's address and its air and kept nowhere, so a planet somebody has landed on has them too: they
 * change how its ground looks and not a block of it.
 */
public record PlanetPlants(int grass, int leaves) {
    /** One pair of kindred grasses and one of leaves that go with them. */
    record Card(int grass, int grassToo, int leaves, int leavesToo) {}

    /**
     * Brighter than they look on a planet: the game's grass and leaves are grey pictures, and a colour laid on them comes
     * out about half as bright. Two are greens, so that a green world is still met now and then, and is worth remarking on.
     */
    static final List<Card> CARDS = List.of(
            new Card(0x31DDC2, 0x71D399, 0xFFAF38, 0xFF7D38), // teal under amber
            new Card(0xFFC838, 0xF0B535, 0xFA4937, 0xFF7738), // gold under crimson
            new Card(0xA46CFA, 0x7F62F0, 0xFF6BBC, 0xF048B8), // violet under rose
            new Card(0xF07335, 0xD3612E, 0xFFDE38, 0xDDDD31), // rust under gold
            new Card(0x77D6FF, 0x59ACFF, 0x4C68FF, 0x359FF0), // ice under indigo
            new Card(0xFF909E, 0xFA78A4, 0x2CCABD, 0x3A9CD3), // rose under teal
            new Card(0xD5FA37, 0xA2DC54, 0xF035BB, 0xA133E6), // lime under magenta
            new Card(0x86C05A, 0x70B060, 0x5FA840, 0x88B040), // green
            new Card(0xFFF19C, 0xFADD78, 0xFF8E38, 0xF07035), // straw under orange
            new Card(0x628DF0, 0x506CDD, 0xFFDC38, 0xFFAB38), // slate under yellow
            new Card(0xE05A50, 0xC04A68, 0x9642C0, 0x6B3AA3), // crimson under plum
            new Card(0xA9F6D0, 0x78FACF, 0xF4EEF6, 0xB2FFFF), // mint under white
            new Card(0xFF9C38, 0xFA8837, 0x379EFA, 0x35C8F0), // orange under blue
            new Card(0x9CC868, 0x80B850, 0xA8C048, 0x50A060), // spring green
            new Card(0x8554D3, 0xB24FC0, 0xBEE554, 0x86D372), // purple under lime
            new Card(0x35E3F0, 0x37B9FA, 0xFF80B3, 0xFF5F94)); // turquoise under pink

    /** With no factor in common with the number of cards, so a star's planets run through all of them before one comes back. */
    private static final int STEP = 5;

    /** The colours of the planet's own ground, then those of each of its regions; none for the quiet world, which is as green as home. */
    public static Optional<List<PlanetPlants>> all(PlanetRecipe r) {
        if (HiddenHome.is(r)) return Optional.empty();
        Card c = CARDS.get(card(r.id()));
        // Whichever leaves stand out more against the horizon are the planet's own.
        boolean swap = apart(c.leavesToo, r.fogColor()) > apart(c.leaves, r.fogColor());
        int leaves = swap ? c.leavesToo : c.leaves, other = swap ? c.leaves : c.leavesToo;
        List<PlanetPlants> out = new ArrayList<>(List.of(new PlanetPlants(c.grass, leaves)));
        for (int i = 0; i < r.script().regions().size(); i++)
            out.add(i % 2 == 0 ? new PlanetPlants(c.grassToo, other) : new PlanetPlants(PlanetSky.mix(c.grass, c.grassToo, 0.5), PlanetSky.mix(leaves, other, 0.5)));
        return Optional.of(out);
    }

    /** Which card a planet has: its star's, and so many further on for its place round it. */
    static int card(PlanetId id) {
        long star = 0;
        for (int i = 0; i < id.star().length(); i++) star = StampField.mix(star + id.star().charAt(i) + 1);
        return (int) Math.floorMod(Math.floorMod(star, CARDS.size()) + (long) id.index() * STEP, CARDS.size());
    }

    /** How far apart two colours are, 0 to 765. */
    static int apart(int a, int b) {
        return Math.abs((a >> 16 & 255) - (b >> 16 & 255)) + Math.abs((a >> 8 & 255) - (b >> 8 & 255)) + Math.abs((a & 255) - (b & 255));
    }
}
