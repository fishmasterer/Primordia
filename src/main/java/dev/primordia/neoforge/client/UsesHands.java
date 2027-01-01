package dev.primordia.neoforge.client;

import dev.primordia.core.anim.Clip;
import dev.primordia.core.anim.HandMoves;
import dev.primordia.core.look.CreatureLook;
import dev.primordia.core.look.Grasp;
import dev.primordia.core.work.BodyWork;
import dev.primordia.neoforge.client.look.CreatureLooks;
import dev.primordia.neoforge.data.PartDataLoader;
import dev.primordia.neoforge.form.BareWork;
import net.minecraft.client.Minecraft;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ArrowItem;
import net.minecraft.world.item.AxeItem;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.EnderpearlItem;
import net.minecraft.world.item.FishingRodItem;
import net.minecraft.world.item.HoeItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.PickaxeItem;
import net.minecraft.world.item.ProjectileItem;
import net.minecraft.world.item.ShovelItem;
import net.minecraft.world.item.TieredItem;
import net.minecraft.world.item.TridentItem;
import net.minecraft.world.item.UseAnim;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

import javax.annotation.Nullable;

/** What a player who is a creature does with the thing in its hand or its jaws, seen from outside: {@link HandMoves}. See docs/holding.md. */
final class UsesHands {
    /** A swing begun again before it is over is a block being dug: how many ticks after the last of them it still is. */
    private static final int DIGS = 7;

    private int swung = -1, digs;
    private boolean back;
    /** What it aimed or held drawn last tick, for the moment it lets go. */
    @Nullable
    private UseAnim aimed;
    private boolean aimedOther, wound;

    /** Asked once a tick: what this player does now, or null. */
    @Nullable
    Clip now(Player p, ClientForms.Form f) {
        boolean begins = p.swinging && swung < 0;
        digs = digging(p) ? DIGS : Math.max(0, digs - 1);
        UseAnim let = aimed;
        boolean other = aimedOther, was = wound;
        ItemStack held = p.getMainHandItem();
        aimed = p.isUsingItem() ? p.getUseItem().getUseAnimation() : null;
        aimedOther = p.isUsingItem() && p.getUsedItemHand() == InteractionHand.OFF_HAND;
        wound = CrossbowItem.isCharged(held);
        if (f.downed || p.isPassenger() || p.isSleeping()) return null;
        double[] mouth = toMouth(f);
        boolean arms = mouth != null;
        if (aimed != null) {
            Clip c = uses(aimed, p, arms, mouth);
            if (c != null || aimed != UseAnim.NONE) return c != null && aimedOther && arms ? c.mirrored() : c;
        }
        if (let == UseAnim.BOW || let == UseAnim.SPEAR) {
            Clip c = let == UseAnim.BOW ? HandMoves.loose(arms) : HandMoves.hurl(arms);
            return other && arms ? c.mirrored() : c;
        }
        if (was && !wound && held.getItem() instanceof CrossbowItem) return HandMoves.loose(arms);
        if (digs > 0) {
            if (held.getItem() instanceof PickaxeItem) return HandMoves.pick(arms, p.getXRot());
            if (held.getItem() instanceof AxeItem) return HandMoves.axe(arms);
            if (held.getItem() instanceof ShovelItem || held.getItem() instanceof HoeItem) return HandMoves.shovel(arms);
            return bare(p, f);
        }
        if (begins && !held.isEmpty()) {
            boolean with = p.swingingArm != InteractionHand.OFF_HAND;
            if (with && held.getItem() instanceof TieredItem || with && held.getItem() instanceof TridentItem) return HandMoves.slash(arms, back = !back);
            ItemStack by = with ? held : p.getOffhandItem();
            Clip c = by.getItem() instanceof ProjectileItem && !(by.getItem() instanceof ArrowItem) || by.getItem() instanceof FishingRodItem || by.getItem() instanceof EnderpearlItem ? HandMoves.toss(arms) : HandMoves.place(arms);
            return with || !arms ? c : c.mirrored();
        }
        return wound ? HandMoves.level(arms) : null;
    }

    @Nullable
    private static Clip uses(UseAnim how, Player p, boolean arms, @Nullable double[] mouth) {
        return switch (how) {
            case EAT -> HandMoves.eat(mouth);
            case DRINK -> HandMoves.drink(mouth);
            case BLOCK -> HandMoves.guard(arms);
            case BOW -> HandMoves.draw(arms);
            case SPEAR -> HandMoves.poise(arms);
            case CROSSBOW -> HandMoves.wind(arms, CrossbowItem.getChargeDuration(p.getUseItem(), p));
            case SPYGLASS, TOOT_HORN -> HandMoves.raise(mouth);
            default -> null;
        };
    }

    /** A body that does a tool's work without one moves as with that tool, with its arms or its head. Anything else is claws and fists, as they do. */
    @Nullable
    private static Clip bare(Player p, ClientForms.Form f) {
        if (!(p.pick(p.blockInteractionRange() + 0.5, 1, false) instanceof BlockHitResult hit) || hit.getType() != HitResult.Type.BLOCK) return null;
        var kind = BareWork.at(p, p.level().getBlockState(hit.getBlockPos())).orElse(null);
        if (kind == null) return null;
        var with = BodyWork.with(f.genome, PartDataLoader.INSTANCE, kind);
        if (with == BodyWork.With.OTHER) return null;
        boolean arms = with == BodyWork.With.ARMS;
        return switch (kind) {
            case STONE -> HandMoves.pick(arms, p.getXRot());
            case WOOD -> HandMoves.axe(arms);
            case EARTH -> HandMoves.shovel(arms);
            case PLANTS, GRAZE -> null; // a blade's own cut; and grazing is no digging
        };
    }

    private boolean digging(Player p) {
        int was = swung;
        swung = p.swinging ? p.swingTime : -1;
        Minecraft mc = Minecraft.getInstance();
        if (p == mc.player && mc.gameMode != null && mc.gameMode.isDestroying()) return true;
        // Nobody else's game says so, and the player's own forgets it when they look away with the button held and back at the same block. But the arm of one who digs starts over again and again, and it looks at a block.
        return p.swinging && was > swung && p.pick(p.blockInteractionRange() + 0.5, 1, false) instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK;
    }

    /** How this body's arm reaches its mouth; null without arms. */
    @Nullable
    private static double[] toMouth(ClientForms.Form f) {
        ClientForms.Shown s = f.shown();
        CreatureLook look = CreatureLooks.get(s.genome(), s.rig()).look();
        return Grasp.toMouth(s.genome(), PartDataLoader.INSTANCE, s.rig(), look, HandMoves.EATS);
    }
}
