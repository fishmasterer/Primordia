package dev.primordia.core.part;

public enum PartSlot {
    MOUTH, EYES, LEG, ARM, WING, FIN, BODY, DETAIL;

    /** Slots that let a creature move. A valid creature needs at least one, or must be a crawler. */
    public boolean isLocomotion() {
        return this == LEG || this == WING || this == FIN;
    }
}
