package dev.primordia.api.event;

import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;

/**
 * A player did something in Voyage that a badge counts ({@code core.voyage.Badges}). Post it once for each player who
 * was part of it, on the server thread, after the deed is done:
 * {@code NeoForge.EVENT_BUS.post(new DeedEvent(player, DeedEvent.SPICE_SOLD, "primordia:moonsalt", lots));}
 *
 * <p>{@code subject} says what it was done to. Deeds marked "each once" count a subject only the first time, so they
 * may be posted again freely; the others add {@code amount} every time. A deed no badge knows is ignored, so an
 * add-on may post its own.
 */
public final class DeedEvent extends PlayerEvent {
    /** Subject: the star's address. Each once. */
    public static final String STAR_CHARTED = "star_charted";
    /** The first charter on the server. Subject: the star's address. Each once. */
    public static final String FIRST_CHART = "first_chart";
    /** Subject: the planet's id. Each once. */
    public static final String PLANET_LANDED = "planet_landed";
    /** Subject: planet id, "|", species id. Each once. */
    public static final String SPECIES_SURVEYED = "species_surveyed";
    /** A creature aboard studied at a ship's Lab bench. Subject: planet id, "|", species id. Each once. */
    public static final String SPECIES_STUDIED = "species_studied";
    /** Every species of a planet surveyed. Subject: the planet's id. Each once. */
    public static final String PLANET_SURVEYED = "planet_surveyed";
    /** A planet's apex defeated or calmed. Subject: the planet's id. Each once. */
    public static final String APEX_DEALT = "apex_dealt";
    /** Subject: the planet's id. Each once. */
    public static final String WAYMARK_TAKEN = "waymark_taken";
    /** A black hole or wormhole flown through. Subject: the star's address. Each once. */
    public static final String BLACK_HOLE = "black_hole";
    /** Subject: the spice's id. Amount: lots. */
    public static final String SPICE_SOLD = "spice_sold";
    /** A sale at a Trade Post. Subject: the planet's id (or the star's address). Each once. */
    public static final String TRADE_POST = "trade_post";
    /** A gift an empire took. Subject: the empire's id. Amount: lots. */
    public static final String GIFT_GIVEN = "gift_given";
    /** First contact. Subject: the empire's id. Each once. */
    public static final String EMPIRE_MET = "empire_met";
    /** An alliance made. Subject: the empire's id. Each once. */
    public static final String ALLIANCE = "alliance";
    /** A war ended by peace. Subject: the empire's id. */
    public static final String PEACE_MADE = "peace_made";
    /** An empire's war party beaten. Subject: the empire's id. */
    public static final String WAR_PARTY_BEATEN = "war_party_beaten";
    /** A war party or cordon of the Gloam beaten. Subject: the empire's id. */
    public static final String GLOAM_BEATEN = "gloam_beaten";
    public static final String CORSAIR_BEATEN = "corsair_beaten";
    /** A beaten ship taken for the hangar. */
    public static final String HULK_CLAIMED = "hulk_claimed";
    /** A beaten ship stripped for what it teaches. */
    public static final String HULK_STRIPPED = "hulk_stripped";
    /** Subject: the job's kind. */
    public static final String JOB_DONE = "job_done";
    /** Subject: the planet's id. Each once. */
    public static final String COLONY_FOUNDED = "colony_founded";
    /** A world raised a level. Subject: planet id, "|", the level reached (1 to 3). Each once. */
    public static final String WORLD_RAISED = "world_raised";
    /** A world raised to Living. Subject: the planet's id. Each once. */
    public static final String WORLD_LIVING = "world_living";
    /** A creature lifted aboard. Subject: its species id. */
    public static final String CREATURE_LIFTED = "creature_lifted";
    /** A lifted creature set down on a planet that isn't its own. Subject: its species id. */
    public static final String CREATURE_SETTLED = "creature_settled";

    /** The town's sanctuary planet holds one more species that counts than this player has seen it hold. Subject: how many. Each once. */
    public static final String SANCTUARY_SPECIES = "sanctuary_species";

    /** A set of relics finished. Subject: the set's id. Each once. */
    public static final String RELIC_SET = "relic_set";
    /** An adventure finished. Subject: its id. Each once. */
    public static final String ADVENTURE_DONE = "adventure_done";
    /** Found the quiet world every galaxy hides. */
    public static final String HIDDEN_HOME = "hidden_home";
    /** Every camp of a tribe world came to be Friendly with the player's team; subject: the planet. */
    public static final String PEOPLE_WON = "people_won";
    /** A people your Monolith raised reached space; the subject is their planet. */
    public static final String PEOPLE_RAISED = "people_raised";
    /** Every city of a city world came to be Friendly with the player's team; subject: the planet. */
    public static final String CITIES_WON = "cities_won";
    /** Carried terms of peace between two nations of a planet to the end; subject: the planet. */
    public static final String CITY_PEACE = "city_peace";

    private final String deed, subject;
    private final int amount;

    public DeedEvent(ServerPlayer player, String deed, String subject, int amount) {
        super(player);
        this.deed = deed;
        this.subject = subject;
        this.amount = amount;
    }

    public DeedEvent(ServerPlayer player, String deed, String subject) {
        this(player, deed, subject, 1);
    }

    public ServerPlayer getServerPlayer() { return (ServerPlayer) getEntity(); }

    public String getDeed() { return deed; }

    public String getSubject() { return subject; }

    public int getAmount() { return amount; }
}
