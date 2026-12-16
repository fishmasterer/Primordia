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
     */
    public record Goals(String style, boolean apexDealt, Set<String> alphaSpecies, boolean hasLair, int lairX, int lairZ,
                        boolean apexCalmed) {
        public static final Goals NONE = new Goals("", false, Set.of(), false, 0, 0, false);
        public static final Codec<Goals> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.STRING.optionalFieldOf("style", "").forGetter(Goals::style),
                Codec.BOOL.optionalFieldOf("apex_dealt", false).forGetter(Goals::apexDealt),
                Codec.STRING.listOf().<Set<String>>xmap(Set::copyOf, List::copyOf).optionalFieldOf("alpha_species", Set.of()).forGetter(Goals::alphaSpecies),
                Codec.BOOL.optionalFieldOf("has_lair", false).forGetter(Goals::hasLair),
                Codec.INT.optionalFieldOf("lair_x", 0).forGetter(Goals::lairX),
                Codec.INT.optionalFieldOf("lair_z", 0).forGetter(Goals::lairZ),
                Codec.BOOL.optionalFieldOf("apex_calmed", false).forGetter(Goals::apexCalmed)
        ).apply(i, Goals::new));

        public Goals(String style, boolean apexDealt, Set<String> alphaSpecies, boolean hasLair, int lairX, int lairZ) {
            this(style, apexDealt, alphaSpecies, hasLair, lairX, lairZ, false);
        }

        public Goals {
            alphaSpecies = Set.copyOf(alphaSpecies);
        }

        public StageGoals.Style parsedStyle() {
            return StageGoals.Style.parse(style);
        }

        public Goals withStyle(String s) { return new Goals(s, apexDealt, alphaSpecies, hasLair, lairX, lairZ, apexCalmed); }

        public Goals withApexDealt() { return new Goals(style, true, alphaSpecies, hasLair, lairX, lairZ, apexCalmed); }

        public Goals withApexCalmed() { return new Goals(style, apexDealt, alphaSpecies, hasLair, lairX, lairZ, true); }

        public Goals withAlpha(String species) {
            Set<String> a = new HashSet<>(alphaSpecies);
            a.add(species);
            return new Goals(style, apexDealt, a, hasLair, lairX, lairZ, apexCalmed);
        }

        public Goals withLair(int x, int z) { return new Goals(style, apexDealt, alphaSpecies, true, x, z, apexCalmed); }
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
