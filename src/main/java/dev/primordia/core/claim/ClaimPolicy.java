package dev.primordia.core.claim;

import java.util.EnumSet;
import java.util.Set;

/**
 * What allies and outsiders may do on one owner's land. Members may always do everything; hostile sides may do
 * nothing. The default lets allies use doors and buttons, and outsiders nothing.
 */
public record ClaimPolicy(Set<ClaimAction> allies, Set<ClaimAction> outsiders) {
    /**
     * Allies use doors and the like, and nothing else: an alliance with a stranger doesn't hand over the chests
     * (multiplayer audit, problem 7). An owner who wants that opens them ({@link #alliesOpenContainers}).
     */
    public static final ClaimPolicy DEFAULT = new ClaimPolicy(EnumSet.of(ClaimAction.USE), EnumSet.noneOf(ClaimAction.class));

    /** This policy with chests and other containers open to allies, or shut to them. */
    public ClaimPolicy alliesOpenContainers(boolean open) {
        return with(Relation.ALLY, ClaimAction.OPEN_CONTAINERS, open);
    }

    public ClaimPolicy {
        allies = allies.isEmpty() ? Set.of() : Set.copyOf(EnumSet.copyOf(allies));
        outsiders = outsiders.isEmpty() ? Set.of() : Set.copyOf(EnumSet.copyOf(outsiders));
    }

    public boolean allows(Relation relation, ClaimAction action) {
        return switch (relation) {
            case MEMBER -> true;
            case ALLY -> allies.contains(action) || outsiders.contains(action);
            case OUTSIDER -> outsiders.contains(action);
            case HOSTILE -> false;
        };
    }

    public ClaimPolicy with(Relation relation, ClaimAction action, boolean allowed) {
        EnumSet<ClaimAction> a = allies.isEmpty() ? EnumSet.noneOf(ClaimAction.class) : EnumSet.copyOf(allies);
        EnumSet<ClaimAction> o = outsiders.isEmpty() ? EnumSet.noneOf(ClaimAction.class) : EnumSet.copyOf(outsiders);
        EnumSet<ClaimAction> target = switch (relation) {
            case ALLY -> a;
            case OUTSIDER -> o;
            default -> throw new IllegalArgumentException("only ally and outsider rules can be changed");
        };
        if (allowed) target.add(action); else target.remove(action);
        return new ClaimPolicy(a, o);
    }
}
