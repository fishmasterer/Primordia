package dev.primordia.neoforge.stage;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.primordia.core.progress.StageGoals;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Progress that only means something in the creature stage (split out of {@code EvolutionData} in 0.12.0).
 * Standing with wild species moved to the world's relations ledger later in 0.12.0.
 *
 * @param socialActs   befriends, gifts and peaceful wins, for the end-of-stage play style
 * @param predatorActs wild creatures and alphas defeated, for the end-of-stage play style
 * @param goals        the creature-stage goal: style, apex, alphas, lair
 */
public record CreatureProgress(int socialActs, int predatorActs, Goals goals) {
    public static final CreatureProgress NEW = new CreatureProgress(0, 0, Goals.NONE);

    /**
     * The creature-stage goal (0.10.0).
     *
     * @param style        the stage-end play style (a {@link StageGoals.Style} name), "" until earned
     * @param apexDealt    whether this player has defeated or calmed the apex (its reward is once per player)
     * @param alphaSpecies species whose first alpha sample this player has had
     * @param hasLair      whether a lair map has pointed this player to an apex lair at lairX, lairZ
     * @param apexCalmed   whether this player has calmed an apex (the peaceful path; its extras are once per player)
     * @param nether       the optional Nether apex in a soul sand valley (Nether integration step 2); never part of the goal
     */
    public record Goals(String style, boolean apexDealt, Set<String> alphaSpecies, boolean hasLair, int lairX, int lairZ,
                        boolean apexCalmed, NetherLair nether, Set<String> seenParts) {
        public static final Goals NONE = new Goals("", false, Set.of(), false, 0, 0, false, NetherLair.NONE, Set.of());

        /**
         * The Nether apex's lair, found with a Nether fossil's map: where it is, and whether this player has dealt
         * with it (defeated or calmed) and calmed it. Its reward is once per player, like the Overworld apex's.
         */
        public record NetherLair(boolean has, int x, int z, boolean dealt, boolean calmed) {
            public static final NetherLair NONE = new NetherLair(false, 0, 0, false, false);
            public static final Codec<NetherLair> CODEC = RecordCodecBuilder.create(i -> i.group(
                    Codec.BOOL.optionalFieldOf("has", false).forGetter(NetherLair::has),
                    Codec.INT.optionalFieldOf("x", 0).forGetter(NetherLair::x),
                    Codec.INT.optionalFieldOf("z", 0).forGetter(NetherLair::z),
                    Codec.BOOL.optionalFieldOf("dealt", false).forGetter(NetherLair::dealt),
                    Codec.BOOL.optionalFieldOf("calmed", false).forGetter(NetherLair::calmed)
            ).apply(i, NetherLair::new));

            public NetherLair at(int nx, int nz) { return new NetherLair(true, nx, nz, dealt, calmed); }

            public NetherLair withDealt() { return new NetherLair(has, x, z, true, calmed); }

            public NetherLair withCalmed() { return new NetherLair(has, x, z, dealt, true); }
        }
        public static final Codec<Goals> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.STRING.optionalFieldOf("style", "").forGetter(Goals::style),
                Codec.BOOL.optionalFieldOf("apex_dealt", false).forGetter(Goals::apexDealt),
                Codec.STRING.listOf().<Set<String>>xmap(Set::copyOf, List::copyOf).optionalFieldOf("alpha_species", Set.of()).forGetter(Goals::alphaSpecies),
                Codec.BOOL.optionalFieldOf("has_lair", false).forGetter(Goals::hasLair),
                Codec.INT.optionalFieldOf("lair_x", 0).forGetter(Goals::lairX),
                Codec.INT.optionalFieldOf("lair_z", 0).forGetter(Goals::lairZ),
                Codec.BOOL.optionalFieldOf("apex_calmed", false).forGetter(Goals::apexCalmed),
                NetherLair.CODEC.optionalFieldOf("nether_lair", NetherLair.NONE).forGetter(Goals::nether),
                Codec.STRING.listOf().<Set<String>>xmap(Set::copyOf, List::copyOf).optionalFieldOf("seen_parts", Set.of()).forGetter(Goals::seenParts)
        ).apply(i, Goals::new));

        public Goals(String style, boolean apexDealt, Set<String> alphaSpecies, boolean hasLair, int lairX, int lairZ) {
            this(style, apexDealt, alphaSpecies, hasLair, lairX, lairZ, false, NetherLair.NONE);
        }

        public Goals(String style, boolean apexDealt, Set<String> alphaSpecies, boolean hasLair, int lairX, int lairZ, boolean apexCalmed) {
            this(style, apexDealt, alphaSpecies, hasLair, lairX, lairZ, apexCalmed, NetherLair.NONE);
        }

        public Goals(String style, boolean apexDealt, Set<String> alphaSpecies, boolean hasLair, int lairX, int lairZ, boolean apexCalmed, NetherLair nether) {
            this(style, apexDealt, alphaSpecies, hasLair, lairX, lairZ, apexCalmed, nether, Set.of());
        }

        public Goals {
            alphaSpecies = Set.copyOf(alphaSpecies);
            if (nether == null) nether = NetherLair.NONE;
            seenParts = seenParts == null ? Set.of() : Set.copyOf(seenParts);
        }

        public StageGoals.Style parsedStyle() {
            return StageGoals.Style.parse(style);
        }

        public Goals withStyle(String s) { return new Goals(s, apexDealt, alphaSpecies, hasLair, lairX, lairZ, apexCalmed, nether, seenParts); }

        public Goals withApexDealt() { return new Goals(style, true, alphaSpecies, hasLair, lairX, lairZ, apexCalmed, nether, seenParts); }

        public Goals withApexCalmed() { return new Goals(style, apexDealt, alphaSpecies, hasLair, lairX, lairZ, true, nether, seenParts); }

        public Goals withAlpha(String species) {
            Set<String> a = new HashSet<>(alphaSpecies);
            a.add(species);
            return new Goals(style, apexDealt, a, hasLair, lairX, lairZ, apexCalmed, nether, seenParts);
        }

        public Goals withLair(int x, int z) { return new Goals(style, apexDealt, alphaSpecies, true, x, z, apexCalmed, nether, seenParts); }

        /**
         * Every part unlocked so far marked as seen at the Nest, so "Evolve at Nest: N ready" counts only parts found
         * since the player last evolved, not every spare part they could still afford.
         */
        public Goals withSeenParts(Set<String> parts) {
            Set<String> seen = new HashSet<>(seenParts);
            seen.addAll(parts);
            return new Goals(style, apexDealt, alphaSpecies, hasLair, lairX, lairZ, apexCalmed, nether, seen);
        }

        public Goals withNether(NetherLair n) { return new Goals(style, apexDealt, alphaSpecies, hasLair, lairX, lairZ, apexCalmed, n, seenParts); }
    }

    public static final Codec<CreatureProgress> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.INT.optionalFieldOf("social_acts", 0).forGetter(CreatureProgress::socialActs),
            Codec.INT.optionalFieldOf("predator_acts", 0).forGetter(CreatureProgress::predatorActs),
            Goals.CODEC.optionalFieldOf("goals", Goals.NONE).forGetter(CreatureProgress::goals)
    ).apply(i, CreatureProgress::new));

    public CreatureProgress addActs(int social, int predator) {
        return new CreatureProgress(socialActs + social, predatorActs + predator, goals);
    }

    public CreatureProgress withGoals(Goals g) {
        return new CreatureProgress(socialActs, predatorActs, g);
    }
}
