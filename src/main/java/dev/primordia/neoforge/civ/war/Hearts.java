package dev.primordia.neoforge.civ.war;

import dev.primordia.neoforge.Primordia;
import dev.primordia.core.battle.Breed;
import dev.primordia.core.battle.BreedTuning;
import dev.primordia.core.battle.Nerves;
import dev.primordia.core.civ.war.Squad;
import dev.primordia.core.dwell.Dwelling;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.people.People;
import dev.primordia.neoforge.data.PartDataLoader;
import dev.primordia.neoforge.entity.CreatureEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;

/** What the courage of those who fight at a siege goes by: whose people each is of, and what is under and over it (docs/sieges.md, "Courage"). */
final class Hearts {
    private static final ResourceLocation WORN = ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "worn_down");

    private Hearts() {}

    /** One of a city's own people. Only its people and hours count at a siege, not what its body can do. */
    static Breed of(People p) {
        return new Breed(p.way(), p.waking(), false, false, false);
    }

    /** One of a stack, by the body its people has without whatever its line has grown. */
    static Breed of(MinecraftServer server, Squad stack, CreatureEntity c) {
        Genome body = Garrisons.look(server, stack).or(c::genome).orElse(null);
        return body == null ? Breed.NONE : of(People.of(body, PartDataLoader.INSTANCE, Dwelling.LAND));
    }

    static void under(Nerves nerves, CreatureEntity e) {
        nerves.under(e.getUUID(), e.level().getBlockState(e.getOnPos()).is(BlockTags.MINEABLE_WITH_SHOVEL), e.isInWater(), !e.level().canSeeSky(BlockPos.containing(e.getX(), e.getY() + e.getBbHeight(), e.getZ())));
    }

    /** A tank that has lost heart doesn't run, but hits less hard until it finds some again. */
    static void worn(Nerves nerves, CreatureEntity e) {
        Nerves.Soldier s = nerves.of(e.getUUID());
        var attack = e.getAttribute(Attributes.ATTACK_DAMAGE);
        if (s == null || attack == null || s.worn() == attack.hasModifier(WORN)) return;
        if (s.worn()) attack.addTransientModifier(new AttributeModifier(WORN, BreedTuning.now().of(BreedTuning.Key.TANK_WORN) - 1, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
        else attack.removeModifier(WORN);
    }
}
