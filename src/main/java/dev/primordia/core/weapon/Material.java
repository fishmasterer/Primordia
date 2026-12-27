package dev.primordia.core.weapon;

/** What the pieces of a tier are made of. */
public enum Material {
    BONE("Bone"), IRON("Iron"), DIAMOND("Diamond"), SCRAP("Netherite");

    public final String title;

    Material(String title) { this.title = title; }

    public static Material of(int tier) { return values()[Math.max(1, Math.min(4, tier)) - 1]; }
}
