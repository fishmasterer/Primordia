package dev.primordia.core.civ.war;

import java.util.UUID;

/**
 * Troops of a town of players whom a rival city holds, since the city they stood in fell to its lord ({@code docs/town-wars.md}).
 * They want to go home and change sides for nobody. The rules are {@link CityCaptiveRules}.
 *
 * @param keeper the rival city that holds them
 * @param town   whose they were, and are again once they are home
 * @param from   the city that fell
 * @param day    the world's day they were taken
 */
public record CityCaptive(UUID keeper, UUID town, UUID from, Roster troops, long day) {
    public int size() {
        return troops.size();
    }
}
