package dev.primordia.core.contest;

import java.util.UUID;

/**
 * Someone who has come to fight in a {@link Contest}.
 *
 * @param from    the tribe they fight for
 * @param species whose body they have
 * @param grade   1 to {@link ContestRules#GRADES}: how good they are, whatever their body
 */
public record Fighter(String name, String from, UUID species, int grade) {
    public Fighter { grade = Math.max(1, Math.min(ContestRules.GRADES, grade)); }
}
