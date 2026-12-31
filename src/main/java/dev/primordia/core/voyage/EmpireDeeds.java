package dev.primordia.core.voyage;

import java.util.List;
import java.util.Set;

/**
 * Every kind of thing an empire remembers of a town. Each has its tuning in {@code empire_deeds/<kind>.json}
 * ({@link DeedKind}: a row for each temperament that feels it its own way) and a name
 * ({@code primordia.ui.voyage.heard.<kind>}).
 * Kinds whose act comes from a later piece of work are here already, with their tuning, and say so.
 */
public final class EmpireDeeds {
    private EmpireDeeds() {}

    // ---- what the empires hear a town did anywhere (EmpireHails.deed) ----
    public static final String CHART_STAR = "chart_star", SURVEY_SPECIES = "survey_species", WORLD_RAISED = "world_raised", WORLD_LOWERED = "world_lowered",
            HERD_LIFTED = "herd_lifted",
            /** The town declared war on someone else, or made peace with someone else. */
            DECLARE_WAR = "declare_war", MAKE_PEACE = "make_peace",
            /** The last of a species on one of their worlds died by the town's hand (fired by the planet tools' eradicating). */
            SPECIES_ENDED = "species_ended",
            /** A monolith on a world in their reach (fired by the young worlds' uplift). */
            UPLIFTED = "uplifted",
            /** The town's sanctuary planet reached a milestone. */
            SANCTUARY = "sanctuary",
            /** A planet breaker used (fired by the super weapons). Its row never decays. */
            USED_GREAT_WEAPON = "used_great_weapon",
            /** A tool with a galactic reach used for harm: every empire holding a star near the town's home hears (fired by the super weapons). */
            GALACTIC_BAD = "galactic_bad",
            /** Spore's broken code of conduct: a star turned by force of faith, or a world's buildings levelled by a ship's power. Every empire that knows the town hears. */
            CODE_BROKEN = "code_broken",
            /** A Bard's song played near an empire's stars: they think better of the town for a while. */
            SONG = "song";

    // ---- talk ----
    public static final String
            /** The first words a town chose for this empire: friendly, or proud. Felt by that empire alone. */
            GREET_WARM = "greet_warm", GREET_PROUD = "greet_proud",
            /** Choices on the Diplomacy topic, once a day each. */
            COMPLIMENT = "compliment", INSULT = "insult",
            /** How empires treat each other, kept here for their memories of one another (fired by empires with minds). */
            BE_NICE = "be_nice", BE_NASTY = "be_nasty",
            /** An empire raided another's world: the grudge the victim keeps of the raider (empires with minds). */
            RAIDED = "raided",
            /** A hail answered or made, once a day; and a landing at their post. */
            SPOKE = "spoke", VISIT = "visit",
            /** A call of theirs lapsed unanswered. */
            IGNORED_HAIL = "ignored_hail";

    // ---- dealings ----
    public static final String GIFT = "gift", RARE_GIFT = "rare_gift", TRADE_DONE = "trade_done",
            /** A gift of money they offered, taken; and a trade of theirs turned down (fired by deals and demands). */
            GIFT_ACCEPTED = "gift_accepted", TRADE_DECLINED = "trade_declined",
            /** Jobs: taken (fired once jobs are taken rather than open to all), done, and failed (fired by job failure). */
            JOB_TAKEN = "job_taken", JOB_DONE = "job_done", JOB_FAILED = "job_failed",
            EMBASSY = "embassy",
            /** A trade route of a pact cancelled by the town (no such act yet), or a lent ship lost. */
            DEAL_BROKEN = "deal_broken",
            /** The town demanded tribute of them, and a third demand in thirty days. */
            DEMANDED = "demanded", PUSHED_TOO_FAR = "pushed_too_far",
            /** Their demands of the town refused, tribute withheld, and offers when haggling (fired by deals and demands). */
            DEMAND_REFUSED = "demand_refused", TRIBUTE_WITHHELD = "tribute_withheld", TRIBUTE_PAID = "tribute_paid", GOOD_OFFER = "good_offer", BAD_OFFER = "bad_offer";

    // ---- stances and wars ----
    public static final String ALLIED = "allied", ALLIANCE_BROKEN = "alliance_broken",
            /** The town joined an alliance they are in (fired by empires with minds). */
            JOINED_ALLIANCE = "joined_alliance",
            /** The town declared war on them; and the grudge left when peace wipes the slate. */
            DECLARED_WAR = "declared_war", WAS_AT_WAR = "was_at_war",
            /** The town beat this empire's own war party. */
            BEAT_THEM = "beat_them",
            /** The town beat a war party of an empire they are at war with. */
            SHARED_ENEMY = "shared_enemy",
            /** The town is allied with, or stood with, their enemy; and the town allied with the Gloam (only in worlds from when it could). */
            ALLY_OF_ENEMY = "ally_of_enemy", GLOAM_ALLY = "gloam_ally",
            /** The town is at peace with the Gloam: held in full while it lasts, then it fades. */
            GLOAM_PEACE = "gloam_peace",
            /** The town answered their plea: stood with them, or with the empire they called against. */
            SIDED = "sided", SIDED_AGAINST = "sided_against",
            /** They ceded a star to the town by force. Its row never decays. */
            TOOK_STAR = "took_star",
            /** The town took a star by force from somebody else ({@link StarMemory}). Every empire it has met hears. */
            TOOK_THEIR_STAR = "took_their_star",
            /** One of their ships, or an ally's, destroyed by the town (fired once empires fly ships of their own). */
            SHIP_DOWNED = "ship_downed", ALLY_SHIP_DOWNED = "ally_ship_downed",
            /** A freighter of theirs saved from raiders, or robbed of its load, by the town ({@code neoforge.voyage.Errands}). */
            SHIP_HELPED = "ship_helped", SHIP_ROBBED = "ship_robbed",
            /** A ship of theirs boarded and taken by a town they aren't at war with; and a pirate's taken at their star. */
            SHIP_TAKEN = "ship_taken", CORSAIR_TAKEN = "corsair_taken",
            /** A city of theirs, or of an ally's, that had given up and was destroyed all the same. */
            CITY_RAZED = "city_razed";

    // ---- their worlds ----
    public static final String
            /** A block of one of their posts broken by the town. */
            BUILDING_BROKEN = "building_broken",
            /** One of their people lifted by a ship's beam, and goods taken from their post (fired once a post has people and stores to take). */
            CITIZEN_TAKEN = "citizen_taken", GOODS_STOLEN = "goods_stolen",
            /** Toys and sea level landing on their city (fired by the toys and the water gauge). */
            CITY_FLOODED = "city_flooded", CITY_PANICKED = "city_panicked",
            /** A friendly or a harmful planet tool used within {@link #TOOL_REACH} blocks of their post. */
            TOOL_GOOD = "tool_good", TOOL_BAD = "tool_bad",
            /** A cheer ray or fireworks by one of their posts or cities: Spore's friendly tools, which share one cap. */
            CHEERED = "cheered";

    // ---- the town's whole standing from before memories, and the debug command's ----
    public static final String OLD_STANDING = "old_standing", OLD_GRUDGE = "old_grudge", DECREE = "decree";

    /** How the town won Civilization, told once, when an empire first meets it ({@link StarMemory#firstMeeting}). */
    public static final String WON_FORCE = "won_force", WON_INFLUENCE = "won_influence", WON_TRADE = "won_trade", WON_UNION = "won_union";

    /** The town set down the Monolith that brought this empire's people to space. */
    public static final String RAISED_US = "raised_us";

    /** The town ended its Civilization stage in a union: the first empire it meets has heard of it ({@link EndingGifts}). */
    public static final String UNION_ENDED = "union_ended";

    public static final List<String> LIST = List.of(CHART_STAR, SURVEY_SPECIES, WORLD_RAISED, WORLD_LOWERED, HERD_LIFTED, DECLARE_WAR, MAKE_PEACE, SPECIES_ENDED,
            UPLIFTED, SANCTUARY, USED_GREAT_WEAPON, GALACTIC_BAD, CODE_BROKEN, SONG, GREET_WARM, GREET_PROUD, COMPLIMENT, INSULT, BE_NICE, BE_NASTY, RAIDED, SPOKE, VISIT, IGNORED_HAIL, GIFT,
            GIFT_ACCEPTED, RARE_GIFT, TRADE_DONE, TRADE_DECLINED, JOB_TAKEN, JOB_DONE, JOB_FAILED, EMBASSY, DEAL_BROKEN, DEMANDED, PUSHED_TOO_FAR,
            DEMAND_REFUSED, TRIBUTE_WITHHELD, TRIBUTE_PAID, GOOD_OFFER, BAD_OFFER, ALLIED, JOINED_ALLIANCE, ALLIANCE_BROKEN, DECLARED_WAR, WAS_AT_WAR, BEAT_THEM, SHARED_ENEMY, ALLY_OF_ENEMY, GLOAM_ALLY, GLOAM_PEACE, SIDED, SIDED_AGAINST, TOOK_STAR, TOOK_THEIR_STAR, SHIP_DOWNED, ALLY_SHIP_DOWNED, SHIP_HELPED, SHIP_ROBBED, SHIP_TAKEN, CORSAIR_TAKEN, CITY_RAZED,
            BUILDING_BROKEN, CITIZEN_TAKEN, GOODS_STOLEN, CITY_FLOODED, CITY_PANICKED, TOOL_GOOD, TOOL_BAD, CHEERED, OLD_STANDING, OLD_GRUDGE, DECREE, RAISED_US,
            WON_FORCE, WON_INFLUENCE, WON_TRADE, WON_UNION, UNION_ENDED);
    public static final Set<String> ALL = Set.copyOf(LIST);
    /** Deeds an empire never calls a town about: they happen in the middle of a talk with it, or every day. */
    public static final Set<String> QUIET = Set.of(SONG, VISIT, SPOKE, GIFT, RARE_GIFT, GREET_WARM, GREET_PROUD, COMPLIMENT, INSULT, TRADE_DONE, EMBASSY,
            IGNORED_HAIL, GLOAM_PEACE, ALLIED, ALLIANCE_BROKEN, DECLARED_WAR, WAS_AT_WAR, DEMANDED, PUSHED_TOO_FAR, SIDED, SIDED_AGAINST, TOOK_STAR, JOB_DONE,
            OLD_STANDING, OLD_GRUDGE, DECREE, RAIDED, RAISED_US, WON_FORCE, WON_INFLUENCE, WON_TRADE, WON_UNION, UNION_ENDED);

    /** A lot of spice worth at least this much is a rare gift. */
    public static final int RARE_BASE = 400;
    /** How near their post a planet tool must be used for them to care, for a tool with no radius of its own. */
    public static final int TOOL_REACH = 64;
}
