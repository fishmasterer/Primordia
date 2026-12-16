package dev.primordia.neoforge.breeding;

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
        if (!owner.isShiftKeyDown() || c.isBaby() || c.isDowned()) return false;
        if (c.getAge() > 0) {
            owner.displayClientMessage(Component.literal(c.getName().getString() + " needs to rest before laying again ("
                    + (c.getAge() / 20 + 1) + "s)."), true);
            return true;
        }
        if (!c.canFallInLove()) return true; // already courting
        food.consume(1, owner);
        c.setInLove(owner);
        owner.displayClientMessage(Component.literal(c.getName().getString()
                + " is ready to mate. Crouch-feed another of its species nearby."), true);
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
        Genome ga = a.genome().orElse(null), gb = b.genome().orElse(null);
        if (ga == null || gb == null) return eggs;
        int clutch = BreedingRules.clutch(a.getRandom().nextDouble());
        String parents = a.getName().getString() + " and " + b.getName().getString();
        for (int i = 0; i < clutch; i++) {
            var child = Inheritance.breed(ga, gb, PartDataLoader.INSTANCE,
                    new java.util.SplittableRandom(a.getRandom().nextLong()));
            ItemStack egg = EggBlockEntity.stackFor(new EggData(child.genome(), parents, child.mutations()));
            eggs.add(egg);
            a.spawnAtLocation(egg.copy());
        }

        ServerPlayer cause = a.getLoveCause() != null ? a.getLoveCause() : b.getLoveCause();
        if (cause != null) {
            cause.awardStat(net.minecraft.stats.Stats.ANIMALS_BRED);
            String what = clutch == 1 ? "an egg" : clutch == 2 ? "twin eggs" : "three eggs";
            cause.sendSystemMessage(Component.literal(parents + " laid " + what + "!").withStyle(ChatFormatting.GREEN));
        }
        a.setAge(BreedingRules.PARENT_COOLDOWN_TICKS);
        b.setAge(BreedingRules.PARENT_COOLDOWN_TICKS);
        a.resetLove();
        b.resetLove();
        level.broadcastEntityEvent(a, (byte) 18);
        a.playSound(PrimordiaSounds.EGG_LAY.get(), 1.0f, 1.0f);
        if (level.getGameRules().getBoolean(GameRules.RULE_DOMOBLOOT)) {
            level.addFreshEntity(new ExperienceOrb(level, a.getX(), a.getY(), a.getZ(), a.getRandom().nextInt(7) + 1));
        }
        return eggs;
    }
}
