package dev.primordia.core.skill;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * What a player or a hero may choose as a skill grows (docs/skills.md, "Talents"): one of two at 50, 100, 150, 200 and 250, and one more at
 * 300. Each is one {@link Boon} and one number, and never code of its own. A choice stands for good. The first of two is for whoever takes
 * it, and the second for their people.
 */
public enum Talent {
    BOLD_START(Skill.LEADING, 50, Boon.EDGE, 0.05),
    DAILY_DRILL(Skill.LEADING, 50, Boon.DRILL, 2),
    KIND_JAILER(Skill.LEADING, 100, Boon.WILLING, 0.50),
    STAND_FIRM(Skill.LEADING, 100, Boon.MORALE, 5),
    FIRST_IN_LINE(Skill.LEADING, 150, Boon.GUARD, 0.05),
    MORE_TENTS(Skill.LEADING, 150, Boon.TROOPS, 8),
    SHARED_LESSONS(Skill.LEADING, 200, Boon.LESSONS, 0.10),
    DRILLMASTER(Skill.LEADING, 200, Boon.LEARN, 0.20),
    BELOVED(Skill.LEADING, 250, Boon.MORALE, 10),
    GREAT_CAMP(Skill.LEADING, 250, Boon.TROOPS, 16),
    BORN_LEADER(Skill.LEADING, 300, Boon.TROOPS, 30),

    // Claws and jaws: techniques, as for Tail and horns below.
    HOLD_ON(Skill.CLAWS, 50, Kind.TWIST),
    JOIN_IN(Skill.CLAWS, 50, Kind.TAUGHT),
    RAKE(Skill.CLAWS, 100, Kind.LINK),
    KIN_HOLD(Skill.CLAWS, 100, Kind.TAUGHT),
    WALL_CATCH(Skill.CLAWS, 150, Kind.HABIT),
    TWO_PIN(Skill.CLAWS, 150, Kind.TAUGHT),
    DROP_BITE(Skill.CLAWS, 200, Kind.LINK),
    FOLLOW_ME_IN(Skill.CLAWS, 200, Kind.TAUGHT),
    SHAKE(Skill.CLAWS, 250, Kind.TWIST),
    FINISH_IT(Skill.CLAWS, 250, Kind.TAUGHT),
    OLD_HUNTER(Skill.CLAWS, 300, Kind.LAST),

    // Tail and horns: techniques, not numbers (docs/skills.md, "Techniques"). What each does is in TechniqueRules and neoforge/skill/Techniques.
    TRIP(Skill.TAIL, 50, Kind.TWIST),
    BRACE_TOGETHER(Skill.TAIL, 50, Kind.TAUGHT),
    SWEEP_AND_GORE(Skill.TAIL, 100, Kind.LINK),
    KIN_TRIP(Skill.TAIL, 100, Kind.TAUGHT),
    TURNING_CHARGE(Skill.TAIL, 150, Kind.TWIST),
    WEDGE(Skill.TAIL, 150, Kind.TAUGHT),
    PROP(Skill.TAIL, 200, Kind.HABIT),
    FIRM_LINE(Skill.TAIL, 200, Kind.TAUGHT),
    SKID_SLAM(Skill.TAIL, 250, Kind.LINK),
    STOMP_WITH_ME(Skill.TAIL, 250, Kind.TAUGHT),
    GROUND_SHAKE(Skill.TAIL, 300, Kind.LAST),

    // Shooting: techniques.
    STEADY_BREATH(Skill.SHOOTING, 50, Kind.TWIST),
    POINT(Skill.SHOOTING, 50, Kind.TAUGHT),
    STEP_AND_SHOOT(Skill.SHOOTING, 100, Kind.LINK),
    VOLLEY(Skill.SHOOTING, 100, Kind.TAUGHT),
    MARK(Skill.SHOOTING, 150, Kind.HABIT),
    COVER_ME(Skill.SHOOTING, 150, Kind.TAUGHT),
    FOLLOW_THE_SHOT(Skill.SHOOTING, 200, Kind.LINK),
    HEADS_DOWN(Skill.SHOOTING, 200, Kind.TAUGHT),
    SPOIL(Skill.SHOOTING, 250, Kind.TWIST),
    PIN_DOWN(Skill.SHOOTING, 250, Kind.TAUGHT),
    LONG_EYE(Skill.SHOOTING, 300, Kind.LAST),

    // Running: techniques, most of them habits.
    LONG_SLIDE(Skill.RUNNING, 50, Kind.HABIT),
    KEEP_UP(Skill.RUNNING, 50, Kind.TAUGHT),
    RUNNING_LEAP(Skill.RUNNING, 100, Kind.HABIT),
    OVER_THE_LEDGE(Skill.RUNNING, 100, Kind.TAUGHT),
    ROLL(Skill.RUNNING, 150, Kind.HABIT),
    SOFT_FEET(Skill.RUNNING, 150, Kind.TAUGHT),
    SHOULDER(Skill.RUNNING, 200, Kind.TWIST),
    MAKE_WAY(Skill.RUNNING, 200, Kind.TAUGHT),
    SLIDE_SPRING(Skill.RUNNING, 250, Kind.LINK),
    SWIM_WITH_ME(Skill.RUNNING, 250, Kind.TAUGHT),
    SECOND_WIND_RUN(Skill.RUNNING, 300, Kind.LAST),

    // Evading: techniques, most of them links.
    RIPOSTE(Skill.EVADING, 50, Kind.LINK),
    SCATTER(Skill.EVADING, 50, Kind.TAUGHT),
    STEP_IN(Skill.EVADING, 100, Kind.LINK),
    WATCH_MY_BACK(Skill.EVADING, 100, Kind.TAUGHT),
    MOVING_BRACE(Skill.EVADING, 150, Kind.TWIST),
    TURN_ASIDE(Skill.EVADING, 150, Kind.TAUGHT),
    SHOVE_BACK(Skill.EVADING, 200, Kind.LINK),
    BACK_ME_UP(Skill.EVADING, 200, Kind.TAUGHT),
    SLIP_BEHIND(Skill.EVADING, 250, Kind.TWIST),
    STAND_OVER_ME(Skill.EVADING, 250, Kind.TAUGHT),
    SEND_IT_BACK(Skill.EVADING, 300, Kind.LAST),

    GOOD_CUSTOMER(Skill.TRADING, 50, Boon.BUY, 0.10),
    FAIR_WAGES(Skill.TRADING, 50, Boon.WAGES, 0.05),
    SECOND_SHOP(Skill.TRADING, 100, Boon.WORKSHOPS, 1),
    TRADE_WINDS(Skill.TRADING, 100, Boon.CARAVAN, 0.15),
    SELLER(Skill.TRADING, 150, Boon.SELL, 0.05),
    HAGGLER(Skill.TRADING, 150, Boon.HIRE, 0.10),
    SHOP_KEEPER(Skill.TRADING, 200, Boon.WORKS, 0.25),
    QUIET_DEALS(Skill.TRADING, 200, Boon.WAGES, 0.10),
    MERCHANT(Skill.TRADING, 250, Boon.SELL, 0.10),
    PAYMASTER(Skill.TRADING, 250, Boon.HIRE, 0.15),
    KNOWN_EVERYWHERE(Skill.TRADING, 300, Boon.BUY, 0.30),

    HEARTY_EATER(Skill.PROVIDING, 50, Boon.FEAST, 0.20),
    CAREFUL_PACKER(Skill.PROVIDING, 50, Boon.FOOD, 0.10),
    GREEN_FINGERS(Skill.PROVIDING, 100, Boon.CROPS, 0.10),
    PLAIN_LIVING(Skill.PROVIDING, 100, Boon.WAGES, 0.05),
    BOOKKEEPER(Skill.PROVIDING, 150, Boon.INCOME, 0.10),
    FAIR_HAND(Skill.PROVIDING, 150, Boon.LOYALTY, 1),
    HARVEST_HOME(Skill.PROVIDING, 200, Boon.CROPS, 0.15),
    FIELD_KITCHEN(Skill.PROVIDING, 200, Boon.FOOD, 0.15),
    MONEYMAKER(Skill.PROVIDING, 250, Boon.INCOME, 0.20),
    PEACEKEEPER(Skill.PROVIDING, 250, Boon.LOYALTY, 2),
    WELL_KEPT(Skill.PROVIDING, 300, Boon.WAGES, 0.20),

    QUICK_HEALER(Skill.HEALING, 50, Boon.HEAL, 0.15),
    CLEAN_BANDAGES(Skill.HEALING, 50, Boon.MEND, 0.10),
    GOOD_HEALTH(Skill.HEALING, 100, Boon.HEALTH, 0.05),
    HEALERS_TENT(Skill.HEALING, 100, Boon.MEND, 0.15),
    QUICK_RETURN(Skill.HEALING, 150, Boon.RECOVER, 1),
    WOUND_BINDER(Skill.HEALING, 150, Boon.MEND, 0.10),
    STRONG_BLOOD(Skill.HEALING, 200, Boon.HEAL, 0.25),
    SOFT_BEDS(Skill.HEALING, 200, Boon.RECOVER, 0.50),
    LIFESAVER(Skill.HEALING, 250, Boon.SPARE, 0.25),
    FIELD_HEALER(Skill.HEALING, 250, Boon.MEND, 0.20),
    MASTER_HEALER(Skill.HEALING, 300, Boon.MEND, 0.50),

    STRONG_PICKS(Skill.BUILDING, 50, Boon.DIG, 0.03),
    ROPES_AND_POLES(Skill.BUILDING, 50, Boon.ENGINES, 0.10),
    LONG_ARMS(Skill.BUILDING, 100, Boon.REACH, 0.50),
    GOOD_CARPENTERS(Skill.BUILDING, 100, Boon.BUILD, 0.12),
    DEEP_DIGGER(Skill.BUILDING, 150, Boon.DIG, 0.05),
    HEAVY_STONES(Skill.BUILDING, 150, Boon.WALLS, 0.25),
    SURE_FOOTING(Skill.BUILDING, 200, Boon.FALL, 0.25),
    BIG_CREWS(Skill.BUILDING, 200, Boon.BUILD, 0.18),
    HIGH_SCAFFOLDS(Skill.BUILDING, 250, Boon.REACH, 1),
    ENGINE_MAKER(Skill.BUILDING, 250, Boon.ENGINES, 0.25),
    MASTER_BUILDER(Skill.BUILDING, 300, Boon.BUILD, 0.30),

    WRITTEN_IN_MUD(Skill.SCOUTING, 50, Boon.TRACKS, 0.20),
    LONG_MARCHES(Skill.SCOUTING, 50, Boon.DRILL, 2),
    HIGH_GROUND(Skill.SCOUTING, 100, Boon.SIGHT, 8),
    KNOWN_ROADS(Skill.SCOUTING, 100, Boon.TROOPS, 5),
    PATHFINDER(Skill.SCOUTING, 150, Boon.PACE, 0.05),
    KEEN_EYES(Skill.SCOUTING, 150, Boon.SIGHT, 16),
    OLD_TRAILS(Skill.SCOUTING, 200, Boon.TRACKS, 0.30),
    LIVE_OFF_THE_LAND(Skill.SCOUTING, 200, Boon.FOOD, 0.10),
    TRAILBLAZER(Skill.SCOUTING, 250, Boon.PACE, 0.10),
    FAR_SIGHT(Skill.SCOUTING, 250, Boon.SIGHT, 16),
    NOTHING_HIDDEN(Skill.SCOUTING, 300, Boon.SIGHT, 32),

    FIRST_STRIKE(Skill.TACTICS, 50, Boon.EDGE, 0.05),
    CLEAR_ORDERS(Skill.TACTICS, 50, Boon.BLOWS, 0.02),
    GOOD_GROUND(Skill.TACTICS, 100, Boon.UNSEEN, 0.05),
    MORE_BANNERS(Skill.TACTICS, 100, Boon.TROOPS, 5),
    COOL_HEAD(Skill.TACTICS, 150, Boon.GUARD, 0.05),
    STAND_TOGETHER(Skill.TACTICS, 150, Boon.HOLD, 0.03),
    THINK_AHEAD(Skill.TACTICS, 200, Boon.UNSEEN, 0.10),
    TRUST_THE_PLAN(Skill.TACTICS, 200, Boon.MORALE, 5),
    AT_THE_FRONT(Skill.TACTICS, 250, Boon.EDGE, 0.07),
    LEAVE_NOBODY(Skill.TACTICS, 250, Boon.SPARE, 0.10),
    GRAND_PLAN(Skill.TACTICS, 300, Boon.BLOWS, 0.05),

    KEEN_FINGERS(Skill.LOOTING, 50, Boon.LOOT, 0.05),
    KIND_OFFER(Skill.LOOTING, 50, Boon.WILLING, 0.20),
    HARD_BARGAIN(Skill.LOOTING, 100, Boon.RANSOM, 0.10),
    FULL_BAGS(Skill.LOOTING, 100, Boon.BAGS, 0.20),
    DEEP_BAGS(Skill.LOOTING, 150, Boon.LOOT, 0.10),
    SHARE_THE_SPOILS(Skill.LOOTING, 150, Boon.TROOPS, 5),
    QUICK_SALE(Skill.LOOTING, 200, Boon.SELL, 0.05),
    PAID_IN_LOOT(Skill.LOOTING, 200, Boon.WAGES, 0.05),
    RICH_PRISONERS(Skill.LOOTING, 250, Boon.RANSOM, 0.20),
    A_NEW_LIFE(Skill.LOOTING, 250, Boon.WILLING, 0.30),
    LEAVE_NOTHING(Skill.LOOTING, 300, Boon.LOOT, 0.20),

    WARM_WORDS(Skill.BEFRIENDING, 50, Boon.STANDING, 0.05),
    GOOD_FRIENDS(Skill.BEFRIENDING, 50, Boon.BOND, 0.20),
    SOFT_VOICE(Skill.BEFRIENDING, 100, Boon.ANGER, 0.10),
    LOOK_AFTER_THEM(Skill.BEFRIENDING, 100, Boon.COVER, 0.05),
    GIFT_GIVER(Skill.BEFRIENDING, 150, Boon.STANDING, 0.10),
    TOWN_FRIEND(Skill.BEFRIENDING, 150, Boon.LOYALTY, 1),
    MAKE_AMENDS(Skill.BEFRIENDING, 200, Boon.ANGER, 0.20),
    TRUE_FRIENDS(Skill.BEFRIENDING, 200, Boon.BOND, 0.30),
    KNOWN_FACE(Skill.BEFRIENDING, 250, Boon.STANDING, 0.15),
    HAPPY_CAMP(Skill.BEFRIENDING, 250, Boon.MORALE, 5),
    FRIEND_OF_ALL(Skill.BEFRIENDING, 300, Boon.STANDING, 0.20),

    SECOND_WIND(Skill.CARVING, 50, Boon.STAMINA, 0.25),
    TOUGH_STRAPS(Skill.CARVING, 50, Boon.HOLD, 0.02),
    QUICK_STUDY(Skill.CARVING, 100, Boon.PIECES, 0.20),
    SHARP_FOR_ALL(Skill.CARVING, 100, Boon.BLOWS, 0.02),
    SURE_CUTS(Skill.CARVING, 150, Boon.CRAFT, 5),
    CARVED_GIFTS(Skill.CARVING, 150, Boon.STANDING, 0.05),
    WASTE_NOTHING(Skill.CARVING, 200, Boon.SALVAGE, 0.25),
    FITTED_PLATES(Skill.CARVING, 200, Boon.HOLD, 0.03),
    KEEN_EDGES(Skill.CARVING, 250, Boon.BLADE, 0.05),
    SHAPED_STONES(Skill.CARVING, 250, Boon.WALLS, 0.10),
    MASTER_CARVER(Skill.CARVING, 300, Boon.CRAFT, 10);

    /**
     * What sort of thing a talent is. A {@link #NUMBER} is a {@link Boon} and an amount. The rest are techniques, which change what a move does
     * and never how hard it hits: a twist on a move the part has, a link from one move into another, a habit that happens by itself, one
     * that is taught to their own creatures, and the last of a skill.
     */
    public enum Kind {
        NUMBER, TWIST, LINK, HABIT, TAUGHT, LAST;

        public String id() { return name().toLowerCase(Locale.ROOT); }
    }

    /** The ids of the talents that techniques took the place of, by the save format that let go of them ({@code SaveFormats}). Never reuse one. */
    public static final List<String> BEFORE_TAIL_TECHNIQUES = List.of("broad_back", "close_ranks", "follow_through", "ground_shaker", "heavy_tail", "big_name",
            "hard_to_move", "ram_the_gate", "bone_crusher", "all_want_to_join", "earthquake");

    public static final List<String> BEFORE_CLAWS_TECHNIQUES = List.of("clean_kill", "pack_hunter", "cornered", "show_them_how", "hard_hitter", "thick_hide", "no_escape",
            "lead_the_hunt", "champion", "unbroken", "last_one_up");

    public static final List<String> BEFORE_SHOOTING_TECHNIQUES = List.of("weak_points", "lookout", "shot_for_shot", "target_practice", "hard_spit", "good_company", "from_the_back",
            "covering_fire", "piercing_shots", "famous_aim", "never_misses");
    public static final List<String> BEFORE_RUNNING_TECHNIQUES = List.of("light_feet", "run_together", "long_wind", "small_meals", "firm_step", "walk_it_away", "soft_landing",
            "worth_following", "never_tired", "light_packs", "like_the_wind");
    public static final List<String> BEFORE_EVADING_TECHNIQUES = List.of("easy_steps", "watch_out", "duck", "keep_your_head", "second_breath", "calm_nerves", "slippery", "stay_low",
            "turn_the_blow", "guardian", "hard_to_hit");

    /**
     * Techniques that only somebody at the keys can do: a link is made with a key, and a wall is caught with a jump. A hero is not offered
     * them ({@code HeroRules.open}), so at their levels a hero has only what they teach.
     */
    public static final java.util.Set<Talent> NOT_FOR_HEROES = java.util.EnumSet.of(RAKE, WALL_CATCH, DROP_BITE, OLD_HUNTER, SWEEP_AND_GORE, SKID_SLAM,
            STEADY_BREATH, STEP_AND_SHOOT, FOLLOW_THE_SHOT, LONG_EYE);

    /** The levels of a skill at which there is something to choose. */
    public static final List<Integer> LEVELS = List.of(50, 100, 150, 200, 250, 300);

    /** What it is a talent of. */
    public final Skill skill;
    /** The level of the skill it is offered at. */
    public final int at;
    public final Boon gives;
    public final double amount;
    public final Kind kind;

    Talent(Skill skill, int at, Boon gives, double amount) {
        this.skill = skill;
        this.at = at;
        this.gives = gives;
        this.amount = amount;
        this.kind = Kind.NUMBER;
    }

    /** A technique: it has no number. */
    Talent(Skill skill, int at, Kind kind) {
        this.skill = skill;
        this.at = at;
        this.gives = kind == Kind.TAUGHT ? Boon.TAUGHT : Boon.TECHNIQUE;
        this.amount = 0;
        this.kind = kind;
    }

    /** Whether it changes what a move does, and is no number. */
    public boolean technique() { return kind != Kind.NUMBER; }

    /** Whether what a skill offers are techniques, so that texts call them so. */
    public static boolean techniques(Skill skill) { return Arrays.stream(values()).anyMatch(t -> t.skill == skill && t.technique()); }

    /** What it is saved as, and its key in the lang file. */
    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    public static Optional<Talent> byId(String id) {
        for (Talent p : values()) if (p.id().equals(id)) return Optional.of(p);
        return Optional.empty();
    }

    /** What a skill offers at a level: two, or one at the top, or none where it has none yet. */
    public static List<Talent> offers(Skill skill, int at) {
        return Arrays.stream(values()).filter(p -> p.skill == skill && p.at == at).toList();
    }

    /** The same for a hero, whom some of them would be of no use to ({@link #NOT_FOR_HEROES}). */
    public static List<Talent> offers(Skill skill, int at, boolean hero) {
        return offers(skill, at).stream().filter(t -> !hero || !NOT_FOR_HEROES.contains(t)).toList();
    }
}
