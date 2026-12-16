package dev.primordia.neoforge.save;

import com.mojang.serialization.Dynamic;
import dev.primordia.core.save.Migrations;
import net.minecraft.nbt.CompoundTag;

import java.util.Optional;

/**
 * Every Primordia save format and its upgrade steps, in one place. Each chain's {@code current()} is the version
 * written today. To change a format: append a step (never edit an old one), then add a game test in
 * {@code SaveGameTests} that loads data written in the old shape.
 *
 * <p>Genomes carry their own {@code format} field ({@code Genome.CURRENT_FORMAT}); the part-format change in
 * 0.13.0 goes there.
 */
public final class SaveFormats {
    private SaveFormats() {}

    /** Player attachment {@code primordia:form}: body, stage, species, founder. */
    public static final Migrations<Dynamic<?>> FORM = Versioned.dynamic("form")
            .step(0, Versioned.introduced())
            .build();

    /**
     * Player attachment {@code primordia:evolution}.
     * v1 (0.12.0): creature-only progress moves from the top level into {@code stages.creature}.
     * v2 (0.12.0): species reputation moves out to the world's relations ledger. The step can't reach world data,
     * so it parks the map at {@code legacy_reputation}; {@code Relations.adoptLegacy} moves it into the ledger
     * the next time the player is seen.
     */
    public static final Migrations<Dynamic<?>> EVOLUTION = Versioned.dynamic("evolution")
            .step(0, SaveFormats::creatureFieldsIntoStage)
            .step(1, SaveFormats::reputationToLedger)
            .build();

    /** Player attachment {@code primordia:journal}. */
    public static final Migrations<Dynamic<?>> JOURNAL = Versioned.dynamic("journal")
            .step(0, Versioned.introduced())
            .build();

    /** Player attachment {@code primordia:nest_progress}: migration scents and raid days. */
    public static final Migrations<Dynamic<?>> NEST_PROGRESS = Versioned.dynamic("nest_progress")
            .step(0, Versioned.introduced())
            .build();

    /** World data {@code primordia_work}: building work orders (0.12.0). */
    public static final Migrations<CompoundTag> WORK = Versioned.nbt("work")
            .step(0, Versioned.introduced())
            .build();

    /** World data {@code primordia_teams}. */
    public static final Migrations<CompoundTag> TEAMS = Versioned.nbt("teams")
            .step(0, Versioned.introduced())
            .build();

    /** World data {@code primordia_species}. Version 0 never existed on disk; raid species are imported instead. */
    public static final Migrations<CompoundTag> SPECIES = Versioned.nbt("species")
            .step(0, Versioned.introduced())
            .build();

    /** World data {@code primordia_relations}: the relations ledger and team loyalty. */
    public static final Migrations<CompoundTag> RELATIONS = Versioned.nbt("relations")
            .step(0, Versioned.introduced())
            .build();

    /** World data {@code primordia_groups}: off-screen tribes and rival towns, with their stores. */
    public static final Migrations<CompoundTag> GROUPS = Versioned.nbt("groups")
            .step(0, Versioned.introduced())
            .build();

    /** World data {@code primordia_claims}: chunk owners and their policies (0.12.0). */
    public static final Migrations<CompoundTag> CLAIMS = Versioned.nbt("claims")
            .step(0, Versioned.introduced())
            .build();

    /** World data {@code primordia_clock}: saved world-clock jobs (0.12.0). */
    public static final Migrations<CompoundTag> CLOCK = Versioned.nbt("clock")
            .step(0, Versioned.introduced())
            .build();

    /** World data {@code primordia_nests}: every owned Nest's place and last-known state, for the journal. */
    public static final Migrations<CompoundTag> NESTS = Versioned.nbt("nests")
            .step(0, Versioned.introduced())
            .build();

    static final String[] CREATURE_FIELDS = {"reputation", "social_acts", "predator_acts", "goals"};

    /** 0.11.x kept creature progress at the top level of the evolution data. */
    static Dynamic<?> creatureFieldsIntoStage(Dynamic<?> in) {
        return moveInto(in);
    }

    private static <T> Dynamic<T> moveInto(Dynamic<T> in) {
        Dynamic<T> stages = in.get("stages").result().orElseGet(in::emptyMap);
        Dynamic<T> creature = stages.get("creature").result().orElseGet(in::emptyMap);
        Dynamic<T> out = in;
        for (String f : CREATURE_FIELDS) {
            Optional<Dynamic<T>> v = in.get(f).result();
            if (v.isPresent()) {
                creature = creature.set(f, v.get());
                out = out.remove(f);
            }
        }
        return out.set("stages", stages.set("creature", creature));
    }

    /** 0.12 before the ledger kept species reputation in {@code stages.creature.reputation}. */
    static Dynamic<?> reputationToLedger(Dynamic<?> in) {
        return parkReputation(in);
    }

    private static <T> Dynamic<T> parkReputation(Dynamic<T> in) {
        Optional<Dynamic<T>> stages = in.get("stages").result();
        if (stages.isEmpty()) return in;
        Optional<Dynamic<T>> creature = stages.get().get("creature").result();
        if (creature.isEmpty()) return in;
        Optional<Dynamic<T>> rep = creature.get().get("reputation").result();
        if (rep.isEmpty()) return in;
        return in.set("legacy_reputation", rep.get())
                .set("stages", stages.get().set("creature", creature.get().remove("reputation")));
    }
}
