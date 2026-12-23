package dev.primordia.core.voyage;

import dev.primordia.core.galaxy.Site;
import dev.primordia.core.galaxy.PlanetMinerals;
import dev.primordia.core.galaxy.SmallFinds;
import dev.primordia.core.journal.PlanetPage;
import dev.primordia.core.part.PartDefinition;
import dev.primordia.core.progress.UnlockRule;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Life on the planets (space-stage-plan.md step 3): what a Survey Lens records, what each first pays, when a planet's
 * apex can be calmed and when its Waymark gives up its mark. Rewards are a fixed list of firsts per planet and each
 * pays once (anti-grind rule 1). Pure; the game side is {@code neoforge.voyage.PlanetLife}.
 */
public final class SurveyRules {
    private SurveyRules() {}

    /** The firsts, as saved. A surveyed species is {@link #SPECIES} followed by its id, a found site {@link #SITE} by its number. */
    public static final String LANDED = "landed", SPECIES = "species:", ALL_SPECIES = "all_species", APEX_SEEN = "apex_seen",
            APEX = "apex", APEX_CALMED = "apex_calmed", WAYMARK = "waymark", LIVING = "living",
            SITE = "site:", ALL_SITES = "all_sites", GIANT = "giant_seen";

    /** The landing itself is paid by the jump ({@link PlanetRules#firstLandingDna}); here it only opens the planet's page. */
    public static final int SPECIES_DNA = 25, ALL_SPECIES_DNA = 50, APEX_SEEN_DNA = 30, APEX_DNA = 200, WAYMARK_DNA = 150,
            SITE_DNA = 30, ALL_SITES_DNA = 60, GIANT_DNA = 60;
    /** Finishing a planet's survey pays this much for each of its species, and never less than {@link #ALL_SPECIES_DNA}. */
    public static final int EACH_SPECIES_DNA = 10;
    /** You have found a site once you stand this close to its edge. */
    public static final int SITE_RANGE = 6;
    /** How far a Survey Lens reads a creature. */
    public static final double LENS_RANGE = 24;
    /** A planet's apex wakes when a player who still has to deal with it comes this close to the Waymark. */
    public static final int WAKE_RANGE = 48;
    /** Waymarks that open the last jump (anti-grind rule 9: 5 of 7). */
    public static final int WAYMARKS_FOR_KILN = 5;

    /** What a first pays, once. */
    public static int dna(String first) {
        if (first.startsWith(SPECIES)) return SPECIES_DNA;
        if (first.startsWith(SITE)) return SITE_DNA;
        if (first.startsWith(SmallFinds.FIRST)) return SmallFinds.FIRST_DNA;
        return switch (first) {
            case ALL_SITES -> ALL_SITES_DNA;
            case SmallFinds.ALL -> SmallFinds.ALL_DNA;
            case PlanetMinerals.FIRST -> PlanetMinerals.FIRST_DNA;
            case ALL_SPECIES -> ALL_SPECIES_DNA;
            case APEX_SEEN -> APEX_SEEN_DNA;
            case GIANT -> GIANT_DNA;
            case APEX, LIVING -> APEX_DNA; // a dead world made Living is that world's apex
            case WAYMARK -> WAYMARK_DNA;
            default -> 0;
        };
    }

    /** A survey made while a player's ship has a working Lab pays this share more, rounded down. */
    public static final double LAB_MORE = 0.25;

    /** Whether a first is a survey's, which a Lab pays more for: what the lens records, not what is fought or made. */
    public static boolean scan(String first) {
        return first.startsWith(SPECIES) || first.startsWith(SITE) || first.equals(ALL_SPECIES) || first.equals(ALL_SITES)
                || first.equals(APEX_SEEN) || first.equals(GIANT);
    }

    /** What a Lab adds to a survey's pay. Paid with the first, so never twice. */
    public static int labMore(int dna) {
        return (int) Math.floor(dna * LAB_MORE);
    }

    /** What surveying every one of a planet's species pays, once: a rich world is worth the longer stay. */
    public static int allSpeciesDna(int species) {
        return Math.max(ALL_SPECIES_DNA, EACH_SPECIES_DNA * species);
    }

    /** How many of a planet's species are in a player's firsts. */
    public static int surveyed(Set<String> firsts, List<String> speciesIds) {
        int n = 0;
        for (String id : speciesIds) if (firsts.contains(SPECIES + id)) n++;
        return n;
    }

    /**
     * Whether the apex will watch your displays instead of charging: you have surveyed every species it rules, so you
     * know how life here speaks. A planet with no species listed can always be calmed.
     */
    public static boolean mayCalm(Set<String> firsts, List<String> speciesIds) {
        return surveyed(firsts, speciesIds) >= speciesIds.size();
    }

    /** Why a Waymark keeps its mark. */
    public enum WaymarkRefusal {
        /** Voyage's tools need your own Civilization finished; a passenger can look. */
        NO_TOOLS,
        /** The planet's apex still guards it: defeat it or calm it. */
        APEX_GUARDS,
        /** You already carry this mark. */
        TAKEN,
        /** A dead world's Waymark: the land round your town's outpost there isn't Living yet. */
        LAND_DEAD
    }

    public static Optional<WaymarkRefusal> waymarkRefusal(boolean tools, Set<String> firsts) {
        return waymarkRefusal(tools, firsts, true);
    }

    /**
     * @param hasApex whether an apex guards this Waymark; one with none (Fallow's) opens with the {@link #LIVING}
     *                first instead, which the land round your town's outpost earns
     */
    public static Optional<WaymarkRefusal> waymarkRefusal(boolean tools, Set<String> firsts, boolean hasApex) {
        if (!tools) return Optional.of(WaymarkRefusal.NO_TOOLS);
        if (firsts.contains(WAYMARK)) return Optional.of(WaymarkRefusal.TAKEN);
        if (hasApex && !firsts.contains(APEX)) return Optional.of(WaymarkRefusal.APEX_GUARDS);
        if (!hasApex && !firsts.contains(LIVING)) return Optional.of(WaymarkRefusal.LAND_DEAD);
        return Optional.empty();
    }

    /** Whether a team may make the last jump. */
    public static boolean kilnOpen(int waymarks) {
        return waymarks >= WAYMARKS_FOR_KILN;
    }

    /**
     * The Waymarks the last jump asks for: five, or every one there is while fewer than five planets have one (no
     * planet is a wall, and neither is a planet that isn't built yet).
     *
     * @param waymarkPlanets reachable planets that have a Waymark, the Kiln aside
     */
    public static int kilnNeeds(int waymarkPlanets) {
        return Math.max(1, Math.min(WAYMARKS_FOR_KILN, waymarkPlanets));
    }

    public static boolean kilnOpen(int waymarks, int waymarkPlanets) {
        return waymarks >= kilnNeeds(waymarkPlanets);
    }

    /**
     * A part only a planet's apex gives up: it names where its apex lives and is found no other way. Befriending or
     * hunting the creatures that wear it never unlocks it, so the family is the apex's reward.
     */
    public static boolean apexOnly(PartDefinition def) {
        return def.unlock().type() == UnlockRule.Type.NONE && !def.unlock().where().isEmpty();
    }

    /** Which of a planet's sites a player stands at, or -1. */
    public static int siteAt(List<Site> sites, double x, double z) {
        for (int i = 0; i < sites.size(); i++) if (Math.hypot(sites.get(i).x() + 0.5 - x, sites.get(i).z() + 0.5 - z) <= sites.get(i).kind().radius + SITE_RANGE) return i;
        return -1;
    }

    /** The nearest site a player hasn't found, or -1. */
    public static int nextSite(List<Site> sites, Set<String> firsts, double x, double z) {
        int best = -1;
        double near = Double.MAX_VALUE;
        for (int i = 0; i < sites.size(); i++) {
            double d = Math.hypot(sites.get(i).x() + 0.5 - x, sites.get(i).z() + 0.5 - z);
            if (d < near && !firsts.contains(SITE + i)) {
                near = d;
                best = i;
            }
        }
        return best;
    }

    /** The eight compass points, for the lens pointing at a Waymark. North is -z, east is +x. */
    public static String compass(double dx, double dz) {
        double deg = Math.toDegrees(Math.atan2(dx, -dz));
        String[] names = {"north", "north_east", "east", "south_east", "south", "south_west", "west", "north_west"};
        return names[(int) Math.floorMod(Math.round(deg / 45.0), 8)];
    }

    /**
     * A planet's page in the journal: its firsts in the order you meet them, with what each paid or will pay.
     *
     * @param species each of the planet's species as id, name
     * @param cover   how well the reader's body covers the planet, 0 to 1
     */
    public static PlanetPage.Entry page(String id, Planet planet, List<String[]> species, Set<String> firsts, double cover) {
        return page(id, planet, species, List.of(), firsts, cover);
    }

    /** @param sites the planet's sites, in the order its recipe has them */
    public static PlanetPage.Entry page(String id, Planet planet, List<String[]> species, List<Site> sites, Set<String> firsts, double cover) {
        return page(id, planet, species, false, sites, firsts, cover);
    }

    /** @param giant whether a giant roams the planet */
    public static PlanetPage.Entry page(String id, Planet planet, List<String[]> species, boolean giant, List<Site> sites, Set<String> firsts, double cover) {
        List<PlanetPage.Line> lines = new ArrayList<>();
        boolean made = dev.primordia.core.galaxy.PlanetId.ofDimension(id).isPresent(); // a generated planet: landing is counted, not paid
        lines.add(new PlanetPage.Line("landed", "", firsts.contains(LANDED), made ? 0 : PlanetRules.firstLandingDna(planet)));
        Planet.Life life = planet.life();
        if (!life.isNone()) {
            for (String[] s : species) {
                boolean done = firsts.contains(SPECIES + s[0]);
                lines.add(new PlanetPage.Line(done ? "species" : "species_unknown", done ? s[1] : "", done, SPECIES_DNA));
            }
            if (!species.isEmpty()) lines.add(new PlanetPage.Line("all_species", "", firsts.contains(ALL_SPECIES), allSpeciesDna(species.size())));
            if (life.hasWaymark() && !life.hasApex()) {
                lines.add(new PlanetPage.Line("living", "", firsts.contains(LIVING), APEX_DNA));
                lines.add(new PlanetPage.Line("waymark", "", firsts.contains(WAYMARK), WAYMARK_DNA));
            } else if (life.hasApex()) {
                // The Kiln (ring 0) has the Keeper for an apex and the forge for a Waymark.
                String apex = planet.ring() == 0 ? "keeper" : "apex";
                lines.add(new PlanetPage.Line(apex + "_seen", "", firsts.contains(APEX_SEEN), APEX_SEEN_DNA));
                lines.add(new PlanetPage.Line(firsts.contains(APEX_CALMED) ? apex + "_calmed" : firsts.contains(APEX) ? apex + "_defeated" : apex,
                        life.family(), firsts.contains(APEX), APEX_DNA));
                if (life.hasWaymark()) lines.add(new PlanetPage.Line(planet.ring() == 0 ? "rekindle" : "waymark", "", firsts.contains(WAYMARK), WAYMARK_DNA));
            }
        }
        if (giant || firsts.contains(GIANT)) lines.add(new PlanetPage.Line("giant_seen", "", firsts.contains(GIANT), GIANT_DNA));
        for (int i = 0; i < sites.size(); i++) {
            boolean done = firsts.contains(SITE + i);
            lines.add(new PlanetPage.Line(done ? "site_" + sites.get(i).kind().id() : "site_unknown", "", done, SITE_DNA));
        }
        if (!sites.isEmpty()) lines.add(new PlanetPage.Line("all_sites", "", firsts.contains(ALL_SITES), ALL_SITES_DNA));
        if (firsts.contains(dev.primordia.core.galaxy.HiddenHome.FIRST)) lines.add(new PlanetPage.Line("home", "", true, 0)); // only once found: nothing gives it away
        return new PlanetPage.Entry(id, planet.name(), planet.blurb(), life.family(), (int) Math.round(cover * 100), lines);
    }
}
