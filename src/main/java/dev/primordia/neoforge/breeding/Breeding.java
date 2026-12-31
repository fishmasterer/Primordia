package dev.primordia.neoforge.breeding;

import dev.primordia.neoforge.util.Notify;

import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.core.breeding.BreedingRules;
import dev.primordia.core.breeding.Inheritance;
import dev.primordia.core.genome.Genome;
import dev.primordia.neoforge.data.PartDataLoader;
import dev.primordia.neoforge.entity.CreatureEntity;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameRules;

import java.util.ArrayList;
import java.util.List;

/**
 * Companion breeding. The owner crouches and feeds two adult companions of the same species; they find each
 * other (vanilla's breed goal) and lay one egg, sometimes twins or triplets.
 */
public final class Breeding {
    private Breeding() {}

    /**
     * Crouch-feeding an adult companion readies it to mate. Returns true if this feeding was courtship (the food
     * is used up here); false means it wasn't, and normal feeding goes on.
     */
    public static boolean court(CreatureEntity c, ServerPlayer owner, ItemStack food) {
        String favourite = dev.primordia.neoforge.social.ImpressEncounter.taste(c).food();
        boolean loved = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(food.getItem()).toString().equals(favourite);
        return court(c, owner, food, loved ? BreedingRules.Courtship.FAVOURITE : BreedingRules.Courtship.PLAIN);
    }

    /**
     * {@link #court(CreatureEntity, ServerPlayer, ItemStack)} with a known treat (Palworld audit, idea 5): the species'
     * favourite food makes twins likelier and a golden carrot a mutation, when both parents had the same one.
     */
    public static boolean court(CreatureEntity c, ServerPlayer owner, ItemStack food, BreedingRules.Courtship with) {
        if (!owner.isShiftKeyDown() || c.isBaby() || c.isDowned()) return false;
        if (c.getAge() > 0) {
            owner.displayClientMessage(Notify.text("breeding.breeding.needs_rest_before_laying", c.getName().getString(), (c.getAge() / 20 + 1)), true);
            return true;
        }
        if (!c.canFallInLove()) return true; // already courting
        food.consume(1, owner);
        c.setInLove(owner);
        c.courtedWith = with;
        String said = switch (with) {
            case FAVOURITE -> "breeding.breeding.ready_mate_favourite";
            case GOLDEN -> "breeding.breeding.ready_mate_golden";
            case PLAIN -> "breeding.breeding.ready_mate_crouch_feed";
        };
        owner.displayClientMessage(Notify.text(said, c.getName().getString()), true);
        return true;
    }

    /** Both parents ready, same species, friends with each other. */
    public static boolean canMate(CreatureEntity a, CreatureEntity b) {
        if (a == b || !a.isTame() || !b.isTame() || !a.isInLove() || !b.isInLove()) return false;
        if (a.isDowned() || b.isDowned() || a.isBaby() || b.isBaby() || !a.isFriendlyWith(b)) return false;
        Genome ga = a.genome().orElse(null), gb = b.genome().orElse(null);
        return ga != null && gb != null && Inheritance.compatible(ga, gb);
    }

    /** Lays the clutch at the parents' feet and starts their rest. */
    public static List<ItemStack> layEggs(ServerLevel level, CreatureEntity a, CreatureEntity b) {
        List<ItemStack> eggs = new ArrayList<>();
        Genome ga = dev.primordia.neoforge.entity.BondGrowth.born(a).orElse(null), gb = dev.primordia.neoforge.entity.BondGrowth.born(b).orElse(null);
        if (ga == null || gb == null) return eggs;
        BreedingRules.Courtship courted = BreedingRules.Courtship.pair(a.courtedWith, b.courtedWith);
        int clutch = BreedingRules.clutch(a.getRandom().nextDouble(), courted);
        String parents = a.getName().getString() + " and " + b.getName().getString();
        String born = a.dwelling() == dev.primordia.core.dwell.Dwelling.LAND ? "" : a.dwelling().id(); // the mother's, who lays them
        for (int i = 0; i < clutch; i++) {
            var child = Inheritance.breed(ga, gb, PartDataLoader.INSTANCE,
                    new java.util.SplittableRandom(a.getRandom().nextLong()), courted.mutationChance());
            ItemStack egg = EggBlockEntity.stackFor(new EggData(child.genome(), parents, child.mutations(), born, LandGifts.lines(a.getPersistentData(), b.getPersistentData())));
            eggs.add(egg);
            a.spawnAtLocation(egg.copy());
        }

        ServerPlayer cause = a.getLoveCause() != null ? a.getLoveCause() : b.getLoveCause();
        if (cause != null) {
            cause.awardStat(net.minecraft.stats.Stats.ANIMALS_BRED);
            String what = clutch == 1 ? "an egg" : clutch == 2 ? "twin eggs" : "three eggs";
            Notify.event(cause, "pack", "breeding.breeding.laid", parents, what);
        }
        a.setAge(BreedingRules.PARENT_COOLDOWN_TICKS);
        b.setAge(BreedingRules.PARENT_COOLDOWN_TICKS);
        a.resetLove();
        b.resetLove();
        a.courtedWith = b.courtedWith = BreedingRules.Courtship.PLAIN;
        level.broadcastEntityEvent(a, (byte) 18);
        a.playSound(PrimordiaSounds.EGG_LAY.get(), 1.0f, 1.0f);
        if (level.getGameRules().getBoolean(GameRules.RULE_DOMOBLOOT)) {
            level.addFreshEntity(new ExperienceOrb(level, a.getX(), a.getY(), a.getZ(), a.getRandom().nextInt(7) + 1));
        }
        return eggs;
    }
}
