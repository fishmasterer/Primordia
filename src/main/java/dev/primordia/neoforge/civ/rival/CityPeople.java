package dev.primordia.neoforge.civ.rival;

import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.people.People;
import dev.primordia.neoforge.data.PartDataLoader;
import dev.primordia.neoforge.species.SpeciesRegistry;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.server.MinecraftServer;

import java.util.Optional;

/**
 * What a rival city's people are like ({@link People}, docs/peoples.md), worked out from their species' body and never saved. Only shown: nothing
 * in the game goes by it yet.
 */
public final class CityPeople {
    private CityPeople() {}

    /** Empty if the city's species is not on record. */
    public static Optional<People> of(MinecraftServer server, RivalCity c) {
        return SpeciesRegistry.get(server).find(c.species()).map(s -> People.of(s.body(), PartDataLoader.INSTANCE, c.dwelling()));
    }

    /**
     * For the Atlas and the city sheet of a town that has met the city: how its people live, what they respect and when they are awake. What they
     * like goes with it only if the town knows the city ({@code known}, CitySheet.known). Empty if there is nothing to tell.
     */
    static CompoundTag tag(MinecraftServer server, RivalCity c, boolean known) {
        CompoundTag tag = new CompoundTag();
        of(server, c).ifPresent(p -> {
            tag.putString("Way", p.way().id());
            tag.putString("Contest", p.way().contest.id());
            tag.putString("Waking", p.waking().id());
            if (!known) return;
            ListTag likes = new ListTag();
            p.taste().likes().forEach(d -> likes.add(StringTag.valueOf(d.name())));
            tag.put("Likes", likes);
            tag.putString("Dislikes", p.taste().dislike().name());
            tag.putString("Food", p.taste().food());
        });
        return tag;
    }
}
