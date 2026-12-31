package dev.primordia.neoforge.entity;

import dev.primordia.core.companion.Order;
import dev.primordia.neoforge.ownership.Ownership;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Pointing the Bone Whistle (combat-allies-reputation plan, A1): at a creature, your pack attacks it and opens
 * with its signature moves; at the ground, the pack holds there; at the sky, it comes back to you.
 */
public final class PackCommands {
    private PackCommands() {}

    /** The last thing each player pointed their pack at (entity id), so whistling at the sky calls that fight off. */
    private static final dev.primordia.neoforge.util.ServerScoped<Map<UUID, Integer>> POINTED = dev.primordia.neoforge.util.ServerScoped.of(() -> new HashMap<>()); // memory-only: the last thing a player pointed at

    /** Your pack within whistle range: not tribe members, not creatures living at your Nest, not downed. */
    public static List<CreatureEntity> members(ServerPlayer sp) {
        double r = dev.primordia.neoforge.progress.BoneWhistleItem.RANGE;
        return sp.serverLevel().getEntitiesOfClass(CreatureEntity.class, new AABB(sp.blockPosition()).inflate(r),
                c -> c.isOwnedBy(sp) && !c.isDowned() && c.groupOwner().isEmpty() && c.order().inPack());
    }

    /** The pack attacks {@code target}. Returns how many took the order (0: no pack, or it won't turn on a friend). */
    public static int attack(ServerPlayer sp, LivingEntity target) {
        if (target instanceof Player && !dev.primordia.neoforge.PrimordiaConfig.creaturePvp()) return 0;
        PackStalk.called(sp);
        int n = 0;
        for (CreatureEntity c : members(sp)) {
            if (c == target || Ownership.allied(c, target) || !c.canAttack(target)) continue;
            if (c.order() == Order.STAY) c.setOrder(Order.FOLLOW); // up and at it
            c.hold(null);
            c.setTarget(target);
            n++;
        }
        if (n > 0) {
            POINTED.get().put(sp.getUUID(), target.getId());
            // The whistle sends the tribe's party first (Party.attack), then the pack: count both, so the line doesn't
            // read "2 creatures" with the whole tribe charging (playtest 0.25.8).
            int all = n;
            for (CreatureEntity k : dev.primordia.neoforge.tribe.Party.of(sp)) if (k.getTarget() == target && k.groupOwner().isPresent()) all++;
            say(sp, all + (all == 1 ? " creature attacks " : " creatures attack ") + target.getName().getString(), 1.4f);
        }
        return n;
    }

    /** The pack goes to {@code pos} and holds there, fighting what comes, until you whistle at the sky. */
    public static int hold(ServerPlayer sp, BlockPos pos) {
        PackStalk.called(sp);
        List<CreatureEntity> pack = members(sp);
        for (CreatureEntity c : pack) {
            if (c.order() == Order.STAY) c.setOrder(Order.FOLLOW);
            c.setTarget(null);
            c.hold(pos.above());
        }
        if (!pack.isEmpty()) say(sp, pack.size() + (pack.size() == 1 ? " creature holds" : " creatures hold") + " there", 0.7f);
        return pack.size();
    }

    /** The pack drops the fight you pointed it at, or its hold, and comes back. False when there was neither. */
    public static boolean recall(ServerPlayer sp) {
        PackStalk.called(sp);
        Integer pointed = POINTED.get().remove(sp.getUUID());
        int n = 0;
        for (CreatureEntity c : members(sp)) {
            boolean onPointed = pointed != null && c.getTarget() != null && c.getTarget().getId() == pointed;
            if (c.holdAt() == null && !onPointed) continue;
            c.hold(null);
            c.setTarget(null);
            n++;
        }
        if (n > 0) say(sp, "Your pack comes back to you", 1.0f);
        return n > 0;
    }

    private static void say(ServerPlayer sp, String text, float pitch) {
        sp.displayClientMessage(Component.literal(text).withStyle(ChatFormatting.GOLD), true);
        sp.serverLevel().playSound(null, sp.blockPosition(), PrimordiaSounds.TRIBE_FLUTE.get(), SoundSource.PLAYERS, 0.8f, pitch);
    }
}
