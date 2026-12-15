package dev.primordia.core.sim;

/**
 * One line of a group's daily income: {@code flat + perWorker × (members with role) + perMember × (all members)},
 * rounded down. A negative {@code perMember} is upkeep (food eaten every day).
 *
 * @param role the job that produces it, or {@code ""} when only the flat and per-member parts apply
 */
public record IncomeRule(Resource resource, String role, double flat, double perWorker, double perMember) {
    public IncomeRule {
        role = role == null ? "" : role;
    }

    public double amount(int workers, int members) {
        return flat + perWorker * workers + perMember * members;
    }
}
