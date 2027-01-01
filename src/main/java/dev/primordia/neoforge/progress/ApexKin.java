package dev.primordia.neoforge.progress;

import dev.primordia.core.crown.Crown;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.social.Reputation;
import dev.primordia.core.wild.spawn.Niche;
import dev.primordia.neoforge.faction.Relations;
import dev.primordia.neoforge.wild.spawn.NicheSpecies;
import dev.primordia.neoforge.wild.spawn.SpawnProbe;
import net.minecraft.core.Holder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.biome.Biome;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Collectors;

/**
 * The species an apex answers for: those that really live round its lair, so a player can meet and befriend them. On land they
 * are the biome's own four. The sea's and the caves' are the swimmers and the cave dwellers, since the four never live there.
 * Newcomers are never among them: whose friend a player must be stays as it was.
 */
public final class ApexKin {
    private ApexKin() {}

    /** At most this many, the commonest: the rest are too hard to find to be asked for. */
    public static final int MOST = 4;

    /** Each of them, as it is born. {@code land} is null for the Nether's apex, which goes by its biome. */
    public static List<Genome> of(ServerLevel level, Holder<Biome> biome, @Nullable ApexDesigns.Lair land) {
        String id = SpawnProbe.biomeId(biome);
        List<Niche> live = NicheSpecies.resolve(level, biome).niches().stream().filter(n -> !n.newcomer() && lives(n, land)).sorted(Comparator
                // The biome's own four first, then those that need no rare block near them, then the commonest.
                .<Niche>comparingInt(n -> n.slot() >= 0 ? 0 : 1).thenComparingInt(n -> n.where().nearBlocks().isEmpty() ? 0 : 1)
                .thenComparing(Niche::bucket).thenComparing(n -> -n.weight()).thenComparing(Niche::id)).limit(MOST).toList();
        List<Genome> out = new ArrayList<>();
        for (Niche n : live) out.add(n.slot() >= 0 ? WildSpawns.designFor(level, id, biome, n.slot()) : WildSpawns.designForNiche(level, id, biome, n));
        if (out.isEmpty()) for (int i = 0; i < WildSpawns.SPECIES_PER_BIOME; i++) out.add(WildSpawns.designFor(level, id, biome, i));
        return out;
    }

    private static boolean lives(Niche n, @Nullable ApexDesigns.Lair land) {
        return switch (n.context()) {
            case WATER, SURFACE -> land == ApexDesigns.Lair.REEF;
            case CAVE -> land == ApexDesigns.Lair.CAVES;
            case LAND -> land != ApexDesigns.Lair.REEF && land != ApexDesigns.Lair.CAVES;
            case AIR -> false;
        };
    }

    /** Those of one design are one species. */
    private static int species(List<Genome> kin) { return (int) kin.stream().map(Genome::id).distinct().count(); }

    /** With how many of them a player must be Allied to befriend the apex of this land. */
    public static int needs(ApexDesigns.Lair land, List<Genome> kin) { return Crown.Land.valueOf(land.name()).step.allies(species(kin)); }

    /** Whether a player has the friends that befriending the apex of this land takes. */
    public static boolean trusted(ServerPlayer player, ApexDesigns.Lair land, List<Genome> kin) { return allied(player, kin).size() >= needs(land, kin); }

    /** The ids of those this player is Allied with. */
    public static List<String> allied(ServerPlayer player, List<Genome> kin) {
        return kin.stream().map(g -> g.id().toString()).distinct().filter(s -> Relations.band(player, s) == Reputation.Band.ALLIED).collect(Collectors.toList());
    }
}
