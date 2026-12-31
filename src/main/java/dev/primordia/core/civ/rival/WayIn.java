package dev.primordia.core.civ.rival;

import dev.primordia.core.civ.CivTuning;
import dev.primordia.core.civ.war.CityDefence;

/** How open a city is to each way of winning it, which its card says and a rival nation chooses by. Pure. */
public enum WayIn {
    OPEN, HALF, SHUT;

    /** By Force: an army of so many against so many Defenders. Nobody opens nothing. */
    public static WayIn force(double army, int defenders) {
        CityDefence.Weights w = CivTuning.now().bars().defenders();
        return army <= 0 ? SHUT : army >= w.open() * defenders ? OPEN : army >= w.half() * defenders ? HALF : SHUT;
    }

    /** By Influence: how many pips of its Mood are lit. A happy crowd doesn't listen. */
    public static WayIn influence(int pips) {
        CityDefence.Weights w = CivTuning.now().bars().defenders();
        return pips <= w.mood() ? OPEN : pips <= w.halfMood() ? HALF : SHUT;
    }

    /** By Trade: what its ruler thinks of who would trade. */
    public static WayIn trade(int standing) {
        CityDefence.Weights w = CivTuning.now().bars().defenders();
        return standing >= w.standing() ? OPEN : standing >= w.halfStanding() ? HALF : SHUT;
    }
}
