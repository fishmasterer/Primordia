package dev.primordia.core.voyage.adventure;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import dev.primordia.core.content.ContentRegistry;
import dev.primordia.core.galaxy.Site;
import dev.primordia.core.voyage.GearRules;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * A small written mission on foot, as Spore's captains go on ({@code data/<ns>/adventures/<name>.json},
 * docs/adventures.md): where it happens, what to do there one goal after another, and what it pays.
 *
 * @param name     what it is called
 * @param text     what the player is told as it starts
 * @param site     the ruin it is played in, or null for one played aboard a ship that came down
 * @param relic    whether it can be come upon where a relic lies, not only taken from an empire
 * @param days     how many days its party has, counting only days one of them played
 * @param dna      what it pays each player the first time
 * @param pay      what the empire that asked for it pays the town, and {@code standing} what it thinks of it
 * @param gear     the piece of captain's gear it gives a player the first time, if any
 */
public record Adventure(String name, String text, Site.Kind site, boolean relic, int days, int dna, int pay, int standing, Optional<GearRules.Kind> gear, List<Goal> goals) {
    public static final ContentRegistry<Adventure> REGISTRY = new ContentRegistry<>("adventures");

    /** The ruins that stand on their own feet and hold nothing that works, so they can be put up and taken down again. */
    public static final List<Site.Kind> SITES = List.of(Site.Kind.STONES, Site.Kind.HALL, Site.Kind.WRECK, Site.Kind.BONES, Site.Kind.TOWER, Site.Kind.IDOL);
    /** The word a file uses for a ship that came down. */
    public static final String DERELICT = "derelict";

    /** What a goal asks for. */
    public enum Act {
        /** Get to the site, or aboard. */
        REACH,
        /** Stay by a thing for a while and keep what comes for it off it. */
        DEFEND,
        /** Walk somebody to safety, alive. */
        ESCORT,
        /** Beat a beast that has a name. */
        DEFEAT,
        /** Take up something fragile and bring it whole to where it belongs. */
        CARRY;

        public final String id = name().toLowerCase(Locale.ROOT);

        static Act of(String id) {
            for (Act a : values()) if (a.id.equals(id)) return a;
            throw new IllegalArgumentException("No adventure goal " + id);
        }
    }

    /**
     * One goal.
     *
     * @param who      the thing kept, the one walked, the beast or what is carried, by name
     * @param seconds  how long to hold out (defend)
     * @param foes     how many come at a time, before what the place adds
     * @param distance how far to walk or carry, in blocks
     * @param strength how much the thing kept or carried can take
     */
    public record Goal(Act act, String who, int seconds, int foes, int distance, int strength) {
        public Goal {
            if (act != Act.REACH && who.isBlank()) throw new IllegalArgumentException("A " + act.id + " goal says who or what it is about");
            if (act == Act.DEFEND && (seconds < 20 || seconds > 300)) throw new IllegalArgumentException("Defending takes 20 to 300 seconds");
            if ((act == Act.ESCORT || act == Act.CARRY) && (distance < 16 || distance > 120)) throw new IllegalArgumentException("The way is 16 to 120 blocks long");
            if ((act == Act.DEFEND || act == Act.CARRY) && strength < 1) throw new IllegalArgumentException("It has to stand something");
            if (foes < 0 || foes > AdventureRules.MOST_FOES) throw new IllegalArgumentException("0 to " + AdventureRules.MOST_FOES + " foes at a time");
        }
    }

    public Adventure {
        goals = List.copyOf(goals);
        if (name.isBlank()) throw new IllegalArgumentException("An adventure has a name");
        if (goals.size() < 2 || goals.size() > 5 || goals.getFirst().act() != Act.REACH) throw new IllegalArgumentException("Two to five goals, and the first is to get there");
        if (site != null && !SITES.contains(site)) throw new IllegalArgumentException("No adventure can be played at a " + site.name().toLowerCase(Locale.ROOT));
        if (site == null && goals.stream().anyMatch(g -> g.act() == Act.DEFEAT || g.act() == Act.ESCORT)) throw new IllegalArgumentException("A ship's rooms are too small for a beast or somebody to walk with");
        if (site != null && goals.stream().anyMatch(g -> g.distance() > 0 && g.distance() < SitePlan.RADIUS + 8)) throw new IllegalArgumentException("The way ends outside the site");
        if (days < 1 || dna < 0 || pay < 0 || standing < 0) throw new IllegalArgumentException("Days, DNA, pay and standing are never less than nothing");
    }

    public boolean aboard() {
        return site == null;
    }

    public static Adventure read(JsonElement json) {
        JsonObject o = json.getAsJsonObject();
        String site = text(o, "site", "");
        List<Goal> goals = new ArrayList<>();
        for (JsonElement e : o.getAsJsonArray("goals")) {
            JsonObject g = e.getAsJsonObject();
            Act act = Act.of(text(g, "act", ""));
            goals.add(new Goal(act, text(g, "who", ""), number(g, "seconds", 0), number(g, "foes", 0), number(g, "distance", 0), number(g, "strength", 0)));
        }
        String gear = text(o, "gear", "");
        return new Adventure(text(o, "name", ""), text(o, "text", ""), site.equals(DERELICT) ? null : site(site), o.has("relic") && o.get("relic").getAsBoolean(),
                number(o, "days", 3), number(o, "dna", 60), number(o, "pay", 20), number(o, "standing", 6),
                gear.isEmpty() ? Optional.empty() : Optional.of(GearRules.Kind.byId(gear).orElseThrow(() -> new IllegalArgumentException("No captain's gear " + gear))), goals);
    }

    private static Site.Kind site(String id) {
        for (Site.Kind k : SITES) if (k.name().toLowerCase(Locale.ROOT).equals(id)) return k;
        throw new IllegalArgumentException("No adventure site " + id);
    }

    private static String text(JsonObject o, String key, String or) {
        return o.has(key) ? o.get(key).getAsString() : or;
    }

    private static int number(JsonObject o, String key, int or) {
        return o.has(key) ? o.get(key).getAsInt() : or;
    }
}
