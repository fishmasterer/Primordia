package dev.primordia.core.hud;

/**
 * Which picture stands for each of Minecraft's hearts, hunger and armour icons (docs/hearts.md): the same icon in Primordia's colours, and for
 * a heart that a blow just took, one bitten down to bone. No Minecraft imports.
 */
public final class Hearts {
    private Hearts() {}

    /** What the recoloured ones end in, as assets/minecraft/atlases/gui.json makes them. */
    public static final String OURS = "_primordia";
    private static final String IN = "gui/sprites/", HEART = "hud/heart/", LIT = "_blinking";

    /** Every icon there is in our colours. What isn't here keeps Minecraft's: poison, wither, frost and gold say something by theirs. */
    public static final java.util.Set<String> ICONS = java.util.Set.of(
            "hud/heart/container", "hud/heart/container_blinking", "hud/heart/container_hardcore", "hud/heart/container_hardcore_blinking",
            "hud/heart/full", "hud/heart/half", "hud/heart/hardcore_full", "hud/heart/hardcore_half",
            "hud/heart/full_blinking", "hud/heart/half_blinking", "hud/heart/hardcore_full_blinking", "hud/heart/hardcore_half_blinking", "hud/heart/vehicle_container",
            "hud/food_empty", "hud/food_empty_hunger", "hud/armor_empty", "hud/armor_half", "hud/armor_full");

    /** Whether it is a heart that was just lost. Minecraft shows those only while its bar flashes. */
    public static boolean lost(String icon) { return icon.startsWith(HEART) && icon.endsWith(LIT) && !icon.startsWith(HEART + "container"); }

    /**
     * The picture to draw in place of one of Minecraft's.
     *
     * @param flash whether Minecraft's bar flashes now; the hearts just lost show all the while, so their sockets must not
     */
    public static String ours(String icon, boolean flash) {
        String as = icon;
        if (lost(icon)) as = HEART + (icon.contains("hardcore_") ? "hardcore_" : "") + (half(icon) ? "half" : "full") + LIT; // bone is bone, whatever ailed it
        else if (!flash && icon.startsWith(HEART + "container") && icon.endsWith(LIT)) as = icon.substring(0, icon.length() - LIT.length());
        return ICONS.contains(as) ? IN + as + OURS : icon;
    }

    public static boolean half(String icon) { return icon.contains("half"); }

    /** How many hearts are still seen as just lost {@code t} seconds into a last scene: they go out one by one, from the last to the first. */
    public static int left(int hearts, double t) { return (int) Math.clamp(Math.ceil(hearts * (1 - (t - 1.2) / 1.2)), 0, hearts); }
}
