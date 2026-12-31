package dev.primordia.neoforge.civ.rival;

import dev.primordia.neoforge.util.LandReads;

import java.util.UUID;

/**
 * How far the search for a town's rival cities has come ({@link RivalCities#ensureRing}). A new town reads the land of a hundred spots:
 * done in one go it stopped the server for three seconds. So it goes on from the same spot whenever its land is read.
 */
final class RingSearch {
    final UUID town;
    /** Whether the town had no city yet as the search began. */
    final boolean first;
    final LandReads land = new LandReads();
    /** The band and the spot in it that are looked at, and how many more spots a city on a plan is held out for there. */
    int band, spot, big = BigCities.LOOKS;

    RingSearch(UUID town, boolean first) {
        this.town = town;
        this.first = first;
    }

    /** On to another spot: what was read for the last one is done with. */
    void at(int band, int spot, int big) {
        if (band != this.band || spot != this.spot) land.clear();
        this.band = band;
        this.spot = spot;
        this.big = big;
    }
}
