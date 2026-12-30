package dev.primordia.core.tribe;

import dev.primordia.core.sim.Roles;

import java.util.List;
import java.util.Optional;

/**
 * The tribe's huts (Tribe spec, "Huts"; design list section 3). The Mender's Hut and the Drum Circle came with the
 * density check (gap 3): Spore has 9 tools against our 3 hut kinds. Neither is needed to found a town; each helps
 * one way of playing (keeping kin alive, winning rivals by the chief's trials). Each is a blueprint in
 * {@code data/primordia/blueprints/<id>.json}, planned with a Hut Stake and raised block by block by builders.
 *
 * <p>Like Spore's tool huts, each hut also stocks the tools of some roles: a member whose role has its tool stocked
 * works a little better ({@link HutRules#TOOL_BONUS}) and shows the tool. The Den stocks the builder's mallet, the
 * Larder the gatherer's basket and the trader's pack, the Watch Post the hunter's spear and the guard's shield.
 *
 * @param limit    most of this hut a tribe may have
 * @param food     food points taken from the Totem when the hut is staked: in the Tribe stage food is the only
 *                 price, and builders find the wood and stone themselves (Tribe vs Civilization split)
 * @param tools    roles whose tool this hut stocks
 * @param effect   one line for the Huts tab
 */
public enum HutKind {
    DEN("den", "Den", 2, 120, List.of(Roles.BUILDER), "+4 members, straw beds to sleep in, kin hatch here"),
    LARDER("larder", "Larder", 1, 80, List.of(Roles.GATHERER, Roles.TRADER, dev.primordia.core.job.JobCatalogue.FISHER), "+300 food store, dawn meals that heal, unlocks Traders" + Smoke.WORDS),
    WATCH_POST("watch_post", "Watch Post", 2, 60, List.of(Roles.HUNTER, Roles.GUARD), "Unlocks Guards, shoots at raiders, sees raids sooner"),
    MENDER("mender", "Mender's Hut", 1, 80, List.of(), "Unlocks the Healer job, the hurt rest here"),
    DRUM_CIRCLE("drum_circle", "Drum Circle", 1, 60, List.of(), "Evening drums give Strength. Kin at a performance play the drum, flute and horn"),
    /** The club, the axe and the spear, and the designs the chief hangs for them (Tribe plan, step 6). */
    ARMOURY("armoury", "Armoury", 1, 90, List.of(), "Arms hunters and guards with clubs, axes and spears"),
    // Before the Armoury: one small rack for each weapon. None can be planned now, but one that stands does the Armoury's work.
    RACK_CLUB("rack_club", "Club Rack", 1, 30, List.of(), "An old rack: arms hunters and guards as the Armoury does"),
    RACK_AXE("rack_axe", "Axe Rack", 1, 30, List.of(), "An old rack: arms hunters and guards as the Armoury does"),
    RACK_SPEAR("rack_spear", "Spear Rack", 1, 30, List.of(), "An old rack: arms hunters and guards as the Armoury does"),
    // Before the Drum Circle had a place for each instrument: one small stand each. One that stands does its work.
    STAND_DRUM("stand_drum", "Drum Stand", 1, 20, List.of(), "An old stand: does the Drum Circle's work"),
    STAND_FLUTE("stand_flute", "Flute Stand", 1, 20, List.of(), "An old stand: does the Drum Circle's work"),
    STAND_HORN("stand_horn", "Horn Stand", 1, 20, List.of(), "An old stand: does the Drum Circle's work"),
    // Before the Larder smoked what a full store turns away (30 Dec 2026). No more can be planned, but one that stands still smokes.
    SMOKE_RACK("smoke_rack", "Smoke Rack", 1, 20, List.of(), "With the firepit stoked, keeps meat and fish a full store turns away (up to "
            + SmokeRules.CAP + "); smoked food goes twice as far at dusk");

    private final String id, title, effect;
    private final int limit, food;
    private final List<String> tools;

    HutKind(String id, String title, int limit, int food, List<String> tools, String effect) {
        this.id = id;
        this.title = title;
        this.limit = limit;
        this.food = food;
        this.tools = tools;
        this.effect = effect;
    }

    public String id() { return id; }
    public String title() { return title; }
    public int limit() { return limit; }
    public int food() { return food; }
    public List<String> tools() { return tools; }
    public String effect() { return effect; }

    /** What it does in the sea, where nothing smokes. */
    public String effectAtSea() { return effect.replace(Smoke.WORDS, ""); }

    private static final class Smoke {
        static final String WORDS = ", smokes meat and fish a full store turns away";
    }

    /** The huts a tribe can plan, in the Huts tab's order. The rest are racks and stands whose work the Armoury, the Drum Circle and the Larder do now. */
    public static final List<HutKind> PLANNED = List.of(DEN, LARDER, WATCH_POST, MENDER, DRUM_CIRCLE, ARMOURY);

    /** Whether it is a rack or stand from before the Armoury, or a Smoke Rack: what stands works on, and no more can be planned. */
    public boolean old() { return !PLANNED.contains(this); }

    /** Whether it is one of the three weapon racks. */
    public boolean rack() { return this == RACK_CLUB || this == RACK_AXE || this == RACK_SPEAR; }

    /** Whether it is a small hut (the Armoury, the Smoke Rack, an old rack or stand): furniture where a camp lives in rooms. */
    public boolean small() { return rack() || instrument().isPresent() || this == SMOKE_RACK || this == ARMOURY; }

    /** The instrument this stand holds, if it is one of the three instrument stands. */
    public Optional<MusicRules.Instrument> instrument() {
        return switch (this) {
            case STAND_DRUM -> Optional.of(MusicRules.Instrument.DRUM);
            case STAND_FLUTE -> Optional.of(MusicRules.Instrument.FLUTE);
            case STAND_HORN -> Optional.of(MusicRules.Instrument.HORN);
            default -> Optional.empty();
        };
    }

    /** The stand that holds this instrument. */
    public static HutKind standOf(MusicRules.Instrument i) {
        return switch (i) {
            case DRUM -> STAND_DRUM;
            case FLUTE -> STAND_FLUTE;
            case HORN -> STAND_HORN;
        };
    }

    /**
     * The blueprint id of the first style. The huts sculpted in Dec 2026 are {@code primordia:<id>_camp}; huts put up
     * before then keep their own ({@code primordia:<id>}), and take the new look when the chief moves them.
     */
    public String blueprint() { return "primordia:" + id + (rack() || instrument().isPresent() || this == ARMOURY ? "" : "_camp"); }

    /** A look a hut can be built in: its blueprint and the name the Huts tab shows. */
    public record Style(String blueprint, String name) {}

    /**
     * The styles the chief picks from on the Huts tab, the first being the default. All of a hut's styles have the
     * same footprint, so the choice changes the look and the materials, never the effect.
     */
    public List<Style> styles() {
        return switch (this) {
            case DEN -> List.of(new Style(blueprint(), "Painted hides"), new Style("primordia:den_lodge", "Lodge"),
                    new Style("primordia:den_dome", "Hay dome"));
            case LARDER -> List.of(new Style(blueprint(), "Baskets"), new Style("primordia:larder_cellar", "Stone cellar"),
                    new Style("primordia:larder_racks", "Drying racks"));
            case WATCH_POST -> List.of(new Style(blueprint(), "Beacon"), new Style("primordia:watch_post_stilts", "Stilts"),
                    new Style("primordia:watch_post_stone", "Stone tower"));
            case MENDER -> List.of(new Style(blueprint(), "Moss roof"), new Style("primordia:mender_moss", "Moss hollow"),
                    new Style("primordia:mender_stone", "Stone hut"));
            case DRUM_CIRCLE -> List.of(new Style(blueprint(), "Great drum"), new Style("primordia:drum_circle_stones", "Standing stones"),
                    new Style("primordia:drum_circle_logs", "Log seats"));
            case ARMOURY -> List.of(new Style(blueprint(), "Weapon wall"));
            case RACK_CLUB, RACK_AXE, RACK_SPEAR -> List.of(new Style(blueprint(), "Rack"));
            case STAND_DRUM, STAND_FLUTE, STAND_HORN -> List.of(new Style(blueprint(), "Stand"));
            case SMOKE_RACK -> List.of(new Style(blueprint(), "Rack"));
        };
    }

    /** The style every hut of a camp on the sea floor is built in, whichever the chief picked. */
    public static final int REEF = 9;

    /** Style {@code i}, the first one when out of range. */
    public Style style(int i) {
        if (i == REEF && ReefHut.may(this)) return new Style(ReefHut.id(this), "Reef");
        List<Style> all = styles();
        return i >= 0 && i < all.size() ? all.get(i) : all.get(0);
    }

    /** The tool a role carries, for the render layer and the tooltip. */
    public static String toolOf(String role) {
        return switch (role) {
            case Roles.GATHERER -> "tribe_basket";
            case Roles.BUILDER -> "tribe_mallet";
            case Roles.HUNTER -> "tribe_spear";
            case Roles.GUARD -> "tribe_shield";
            case Roles.TRADER -> "tribe_pack";
            case dev.primordia.core.job.JobCatalogue.FISHER -> "tribe_fishing_spear";
            default -> "";
        };
    }

    /**
     * The role whose tool a new tribe starts with, before any hut: Spore's tribes start with tools that follow the
     * creature's diet (plant eaters gather, meat eaters hunt). Plant eaters and mouthless kinds start with baskets,
     * omnivores with mallets, carnivores with spears.
     */
    public static String startingRole(dev.primordia.core.progress.Diet diet) {
        if (diet == null) return Roles.GATHERER;
        return switch (diet) {
            case CARNIVORE -> Roles.HUNTER;
            case OMNIVORE -> Roles.BUILDER;
            default -> Roles.GATHERER;
        };
    }

    /** The hut that stocks a role's tool. */
    public static Optional<HutKind> stocking(String role) {
        for (HutKind k : values()) if (k.tools.contains(role)) return Optional.of(k);
        return Optional.empty();
    }

    public static Optional<HutKind> parse(String s) {
        if (s == null) return Optional.empty();
        String bare = s.substring(s.indexOf(':') + 1);
        for (HutKind k : values()) if (k.id.equals(bare) || k.name().equalsIgnoreCase(bare)) return Optional.of(k);
        return Optional.empty();
    }
}
