package dev.primordia.core.claim;

/**
 * How a player stands with the owner of a claim, best first. Members may do anything; what allies and outsiders
 * may do is the owner's {@link ClaimPolicy}. {@link #HOSTILE} is for sides at war: they get the outsider rules
 * minus anything the policy only grants to neutral outsiders (see {@link ClaimPolicy#allows}).
 */
public enum Relation {
    MEMBER, ALLY, OUTSIDER, HOSTILE;

    /**
     * Combines two sources' answers: membership in either wins, then war in either, then the friendlier one. So
     * being allied through a team doesn't cancel a war declared between factions.
     */
    public Relation combine(Relation other) {
        if (other == null) return this;
        if (this == MEMBER || other == MEMBER) return MEMBER;
        if (this == HOSTILE || other == HOSTILE) return HOSTILE;
        return ordinal() <= other.ordinal() ? this : other;
    }
}
