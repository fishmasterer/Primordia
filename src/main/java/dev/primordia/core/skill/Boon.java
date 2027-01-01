package dev.primordia.core.skill;

/** Something that talents add to, and for some of them the points of a skill too, with the most they ever add together (docs/skills.md, "Talents"). */
public enum Boon {
    // ---- the body of whoever has it ----
    /** Their own blows, points and talents together. A talent of a player's counts only for blows of the skill it is of, as its points do. */
    DAMAGE(0.75, Reach.BODY),
    /** Their own blows at something with less than half of its health left. */
    FINISH(0.20, Reach.BODY),
    /** Their own blows while they have less than half of their own health left. */
    CORNERED(0.25, Reach.BODY),
    /** Their own health. */
    HEALTH(0.40, Reach.BODY),
    /** Off the damage of all that is shot or thrown at them. */
    SHELL(0.20, Reach.BODY),
    /** Their own blows while their troops are beside them. */
    EDGE(0.25, Reach.BODY),
    /** Off the damage they take while their troops are beside them. */
    GUARD(0.20, Reach.BODY),
    /** More health from whatever heals them. */
    HEAL(0.50, Reach.BODY),
    /** More learnt from all they do. */
    LESSONS(0.25, Reach.BODY),
    /** How much faster a player walks and runs: with the points of Running under what Speed I does. */
    SPEED(0.04, Reach.BODY),
    /** Off the hunger of a player's running. */
    TIRELESS(0.50, Reach.BODY),
    /** How much more of a push a player stands up to. */
    FOOTING(0.15, Reach.BODY),
    /** Off the stamina of a player's sidesteps and braces, on top of what points do. */
    EVADE(0.25, Reach.BODY),
    /** More stamina back from a parry of a player's. */
    PARRY(0.75, Reach.BODY),
    /** A player's own plain blows with a weapon of made pieces. */
    BLADE(0.05, Reach.BODY),
    /** How much surer a player's hand is at carving ({@code CarvingRules.hand}). */
    CRAFT(15, Reach.BODY),
    /** How much faster a player's carving stamina comes back. */
    STAMINA(0.25, Reach.BODY),
    /** More learnt of pieces, from making weapons and taking them apart. */
    PIECES(0.20, Reach.BODY),
    /** The chance of one material more from a weapon taken apart. */
    SALVAGE(0.25, Reach.BODY),

    /** A technique of their own body: it adds to nothing, and what it does is asked for by its name ({@code Talent.Kind}). */
    TECHNIQUE(0, Reach.BODY),

    // ---- a player, by their own talents or those of a hero beside them ----
    /** A technique taught to a player's own creatures near them. */
    TAUGHT(0, Reach.PARTY),
    /** Food fills a player more. */
    FEAST(0.50, Reach.PARTY),
    /** The chance that a ripe plant a player harvests gives as much again. */
    CROPS(0.25, Reach.PARTY),
    /** Blocks a player digs faster: with the points of Building under what Haste I does. */
    DIG(0.10, Reach.PARTY),
    /** Blocks further off that a player digs and builds. */
    REACH(1.5, Reach.PARTY),
    /** Off the damage of a player's falls. */
    FALL(0.50, Reach.PARTY),
    /** Off a keeper's cut of each trade. */
    BUY(0.40, Reach.PARTY),
    /** More for goods sold. */
    SELL(0.25, Reach.PARTY),
    /** Workshops more that a player may own. */
    WORKSHOPS(1, Reach.PARTY),
    /** More from a player's workshops. */
    WORKS(0.50, Reach.PARTY),
    /** More from a player's caravans. */
    CARAVAN(0.50, Reach.PARTY),

    /** The blows of a player's own creatures near them. */
    PACK(0.20, Reach.PARTY),
    /** Off the damage that a player's own creatures near them take. */
    COVER(0.20, Reach.PARTY),

    /** How much faster a player's own creatures grow fond of them. */
    BOND(0.50, Reach.PARTY),
    /** More standing from what pleases others. */
    STANDING(2.05, Reach.PARTY),
    /** Off the standing lost by what angers others. */
    ANGER(0.30, Reach.PARTY),
    /** How much further off tracks are found. */
    TRACKS(0.50, Reach.PARTY),

    // ---- the party ----
    /** The blows of its troops on a battlefield, and its strength in a fight nobody sees. */
    BLOWS(0.20, Reach.PARTY),
    /** Off the damage its troops take on a battlefield, and as much more strength in a fight nobody sees. */
    HOLD(0.10, Reach.PARTY),
    /** Its strength in a fight nobody sees, on top of what points do. */
    UNSEEN(0.15, Reach.PARTY),
    /** More money, goods and food after a fight won. */
    LOOT(1.10, Reach.PARTY),
    /** More from a city for captives. */
    RANSOM(0.30, Reach.PARTY),
    /** Troops more in the party. */
    TROOPS(150, Reach.PARTY),
    /** How much more troops learn from fights. */
    LEARN(1, Reach.PARTY),
    /** What each fit troop on the road learns a day, in what a fight teaches. */
    DRILL(10, Reach.PARTY),
    /** Points of the party's morale. */
    MORALE(50, Reach.PARTY),
    /** Off the price of recruits: never so much that hiring is cheaper than training. */
    HIRE(0.25, Reach.PARTY),
    /** Off the wages of the party's troops. */
    WAGES(0.30, Reach.PARTY),
    /** Food goes further on the road. */
    FOOD(0.50, Reach.PARTY),
    /** More carried by pack animals, and by those with a Hauler's body. */
    BAGS(0.20, Reach.PARTY),
    /** Off what too much of a load costs the party's pace. */
    LIGHT(0.20, Reach.PARTY),
    /** The chance that a captive offers to serve grows by this share of itself. */
    WILLING(1, Reach.PARTY),
    /** The share of the hurt who mend each dawn on the road, on top of what always does. */
    MEND(4, Reach.PARTY),
    /** How much faster heroes with the party recover from a knock-out: 1 is twice as fast. */
    RECOVER(3, Reach.PARTY),
    /** Troops who live though they would have died, only in fights this hero is in. */
    SPARE(0.25, Reach.PARTY),
    /** The party's pace: held under what a rival's party could still catch. */
    PACE(0.15, Reach.PARTY),
    /** Blocks further off that foes are seen, on top of what points of Scouting give. */
    SIGHT(96, Reach.PARTY),
    /** How much faster a siege camp works. */
    ENGINES(0.50, Reach.PARTY),
    /** How much harder a camp's stones hit walls and gates. */
    WALLS(0.50, Reach.PARTY),

    // ---- a place ----
    /** How much faster the builders of the tribe or town they lead work. */
    BUILD(0.60, Reach.LED),
    /** Loyalty a day, only for the place they govern. */
    LOYALTY(6, Reach.GOVERNED),
    /** Income, only from the place they govern. */
    INCOME(1, Reach.GOVERNED);

    /** Whom something counts for. */
    public enum Reach {
        /** Only whoever has it. */
        BODY,
        /** A player and their party: the best of the player and the heroes beside them, never the sum. */
        PARTY,
        /** The tribe or town of whoever leads it. */
        LED,
        /** The place a hero governs, or the town of a leader who left it to nobody. */
        GOVERNED
    }

    public final double most;
    public final Reach reach;

    Boon(double most, Reach reach) {
        this.most = most;
        this.reach = reach;
    }

    /** Whether what one of a party gives counts for all of it. */
    public boolean shared() {
        return reach == Reach.PARTY;
    }
}
