package dev.primordia.neoforge.form;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.primordia.core.dwell.Dwelling;
import dev.primordia.core.genome.Genome;
import dev.primordia.neoforge.data.GenomeCodecs;
import net.minecraft.core.UUIDUtil;

import java.util.Optional;
import java.util.UUID;

/**
 * A player's own creature body and species, stored as a data attachment on the player. Empty until they first
 * use a Nest; until then they play as a normal Minecraft player.
 *
 * @param genome        the current body
 * @param stage         the evolution stage they're in ("creature" for now; "tide_pool", "tribe", ... later)
 * @param speciesId     their species, fixed at hatching; later stages (tribe, town) belong to this species
 * @param founderGenome the body they hatched with, kept as the species' origin for later stages
 * @param born          the element the species was born to, which is what its body does without a part
 *                      ({@link dev.primordia.core.dwell.Elements}); land for every body made before there was a choice
 */
public record PlayerForm(Optional<Genome> genome, String stage, Optional<UUID> speciesId, Optional<Genome> founderGenome, Dwelling born) {
    public static final String STAGE_NONE = dev.primordia.core.stage.Stage.NONE, STAGE_CREATURE = dev.primordia.core.stage.Stage.CREATURE;
    public static final PlayerForm HUMAN = new PlayerForm(Optional.empty(), STAGE_NONE, Optional.empty(), Optional.empty(), Dwelling.LAND);

    private static final Codec<PlayerForm> CURRENT_CODEC = RecordCodecBuilder.create(i -> i.group(
            GenomeCodecs.GENOME.optionalFieldOf("genome").forGetter(PlayerForm::genome),
            Codec.STRING.optionalFieldOf("stage", STAGE_NONE).forGetter(PlayerForm::stage),
            UUIDUtil.STRING_CODEC.optionalFieldOf("species").forGetter(PlayerForm::speciesId),
            GenomeCodecs.GENOME.optionalFieldOf("founder").forGetter(PlayerForm::founderGenome),
            Codec.STRING.xmap(Dwelling::byId, Dwelling::id).optionalFieldOf("born", Dwelling.LAND).forGetter(PlayerForm::born)
    ).apply(i, PlayerForm::new));

    /** Saved form, with its save version (see {@link dev.primordia.neoforge.save.SaveFormats#FORM}). */
    public static final Codec<PlayerForm> CODEC = dev.primordia.neoforge.save.Versioned.codec(CURRENT_CODEC, dev.primordia.neoforge.save.SaveFormats.FORM);

    public PlayerForm(Optional<Genome> genome) {
        this(genome, genome.isPresent() ? STAGE_CREATURE : STAGE_NONE, genome.map(Genome::id), genome, Dwelling.LAND);
    }

    /** The same species, born to another element. */
    public PlayerForm bornTo(Dwelling element) {
        return new PlayerForm(genome, stage, speciesId, founderGenome, element);
    }

    public boolean evolved() {
        return genome.isPresent();
    }

    /** The same body and species in another stage. */
    public PlayerForm withStage(String newStage) {
        return new PlayerForm(genome, newStage, speciesId, founderGenome, born);
    }

    /** The same species with a new body (evolving keeps species and founder). */
    public PlayerForm withBody(Optional<Genome> body) {
        if (body.isEmpty()) return HUMAN;
        if (!evolved() || speciesId.isEmpty()) return new PlayerForm(body).bornTo(born);
        return new PlayerForm(body, stage.equals(STAGE_NONE) ? STAGE_CREATURE : stage, speciesId, founderGenome, born);
    }
}
