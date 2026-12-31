package dev.primordia.neoforge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.primordia.core.anim.CreatureRig;
import dev.primordia.core.anim.FightPose;
import dev.primordia.core.anim.HandMoves;
import dev.primordia.core.anim.RigAnimator;
import dev.primordia.core.anim.Vec3;
import dev.primordia.core.look.Grasp;
import dev.primordia.core.look.ItemHold;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.BucketItem;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ShieldItem;
import net.minecraft.world.item.TridentItem;
import net.minecraft.world.level.block.BushBlock;
import net.minecraft.world.level.block.CandleBlock;
import net.minecraft.world.level.block.LanternBlock;
import net.minecraft.world.level.block.LeverBlock;
import net.minecraft.world.level.block.TorchBlock;
import org.joml.Matrix4f;
import org.joml.Quaternionf;

import javax.annotation.Nullable;

/** Minecraft's things in the hands and jaws of creatures ({@link ItemHold}), and how a player's body uses them ({@link HandMoves}). See docs/holding.md. */
final class HeldItems {
    private HeldItems() {}

    /** What an item is to a hand, or null for one with a shape of its own, which only its own model knows how to hold. */
    @Nullable
    static ItemHold.Kind kind(ItemStack stack, LivingEntity who) {
        var item = stack.getItem();
        if (item instanceof ShieldItem) return ItemHold.Kind.SHIELD;
        if (item instanceof TridentItem) return ItemHold.Kind.TRIDENT;
        if (item instanceof CrossbowItem) return ItemHold.Kind.CROSSBOW;
        var model = Minecraft.getInstance().getItemRenderer().getModel(stack, who.level(), who, who.getId());
        if (item instanceof BlockItem b) {
            if (model.isCustomRenderer()) return null;
            if (model.isGui3d()) return ItemHold.Kind.BLOCK;
            var block = b.getBlock();
            if (block instanceof LanternBlock) return ItemHold.Kind.HANGS;
            return block instanceof TorchBlock || block instanceof BushBlock || block instanceof CandleBlock || block instanceof LeverBlock ? ItemHold.Kind.STEM : ItemHold.Kind.SMALL;
        }
        if (model.isCustomRenderer() || model.isGui3d()) return null;
        if (stack.getUseAnimation() == net.minecraft.world.item.UseAnim.BOW) return ItemHold.Kind.BOW;
        if (item instanceof BucketItem || stack.is(Items.MILK_BUCKET)) return ItemHold.Kind.HANGS;
        // A flat picture held by a handle says so by how it leans in a hand.
        var lean = model.getTransforms().thirdPersonRightHand.rotation;
        if (Math.abs(lean.z() - 55) < 1) return lean.y() > 0 ? ItemHold.Kind.ROD : ItemHold.Kind.TOOL;
        return ItemHold.Kind.SMALL;
    }

    /** Draws one of the two things it holds. In the rig's space before the x mirror, so rig x is flipped by hand. */
    static void draw(LivingEntity who, ItemStack stack, boolean other, Grasp grasp, double radius, CreatureRig.Motion motion, PoseStack pose, MultiBufferSource buffers, int light) {
        ItemHold.Kind kind = kind(stack, who);
        double tipped = motion.life().fight(FightPose.Ch.TOOL), raised = Math.max(0, Math.min(1, motion.life().fight(FightPose.Ch.AIM)));
        if (other) tipped = 0; // the other hand only carries, but for a shield or a bow
        pose.pushPose();
        if (kind == null) {
            asInAPlayersHand(grasp, other, radius, pose);
            Minecraft.getInstance().getItemRenderer().renderStatic(who, stack, ItemDisplayContext.THIRD_PERSON_RIGHT_HAND, false, pose, buffers, who.level(), light, OverlayTexture.NO_OVERLAY, who.getId());
            pose.popPose();
            return;
        }
        ItemHold.Put p = ItemHold.held(kind, grasp, other, radius, tipped, raised);
        pose.translate(-p.at().x(), p.at().y(), p.at().z());
        // The mirror would show an item from behind, so one of its axes is turned back: the one it is the same both ways along.
        boolean solid = kind == ItemHold.Kind.BLOCK || kind == ItemHold.Kind.SHIELD || kind == ItemHold.Kind.TRIDENT;
        Vec3 x = solid ? p.x().scale(-1) : p.x(), y = p.y(), z = solid ? p.z() : p.z().scale(-1);
        pose.mulPose(new Matrix4f(
                (float) -x.x(), (float) x.y(), (float) x.z(), 0,
                (float) -y.x(), (float) y.y(), (float) y.z(), 0,
                (float) -z.x(), (float) z.y(), (float) z.z(), 0,
                0, 0, 0, 1));
        float size = (float) p.size();
        pose.scale(size, size, size);
        pose.translate(0.5 - p.grip().x() / 16, 0.5 - p.grip().y() / 16, 0.5 - p.grip().z() / 16); // an item is drawn about its middle
        Minecraft.getInstance().getItemRenderer().renderStatic(who, stack, ItemDisplayContext.NONE, false, pose, buffers, who.level(), light, OverlayTexture.NO_OVERLAY, who.getId());
        pose.popPose();
    }

    /** The way a player's hanging arm has it, which every item's model is made for: upright, whichever way the creature's own arm points. */
    private static void asInAPlayersHand(Grasp grasp, boolean other, double radius, PoseStack pose) {
        Grasp.Spot hand = other ? grasp.left() : grasp.right(), s = hand != null ? hand : other ? grasp.flank() : grasp.jaws();
        Vec3 ahead = (hand == null && other ? s.out() : s.along()).flatDir(), d = ahead.scale(0.35).add(new Vec3(0, -1, 0)).normalize();
        pose.translate(-s.at().x(), s.at().y(), s.at().z());
        pose.mulPose(new Quaternionf().rotationTo(0, -1, 0, (float) -d.x(), (float) d.y(), (float) d.z()));
        if (hand == null && !other) pose.mulPose(Axis.YP.rotationDegrees(90)); // crosswise in the jaws
        pose.mulPose(Axis.XP.rotationDegrees(-90));
        pose.mulPose(Axis.YP.rotationDegrees(180));
        float size = (float) (0.75 * dev.primordia.core.look.KinWear.toolSize(radius));
        pose.scale(size, size, size);
    }

    // ---- how a player uses them --------------------------------------------------------------------------------

    /** Tells a player's body what its hands do this tick. */
    static void tick(Player p, RigAnimator body, boolean arms) {
        boolean right = !p.getMainHandItem().isEmpty(), left = !p.getOffhandItem().isEmpty();
        if (p.isUsingItem()) {
            ItemStack stack = p.getUseItem();
            double ticks = p.getTicksUsingItem();
            HandMoves.Use use = switch (stack.getUseAnimation()) {
                case DRINK -> HandMoves.Use.DRINK;
                case BOW -> HandMoves.Use.BOW;
                case CROSSBOW -> HandMoves.Use.CROSSBOW;
                case BLOCK -> HandMoves.Use.SHIELD;
                case SPEAR -> HandMoves.Use.THROW;
                case SPYGLASS, TOOT_HORN -> HandMoves.Use.LOOK;
                default -> HandMoves.Use.NONE;
            };
            if (use != HandMoves.Use.NONE) {
                double full = use == HandMoves.Use.CROSSBOW ? CrossbowItem.getChargeDuration(stack, p) : use == HandMoves.Use.THROW ? 10 : 20;
                body.hands(HandMoves.use(use, ticks / full, ticks, p.getXRot(), arms, p.getUsedItemHand() == InteractionHand.OFF_HAND), 0.4, right, left);
                return;
            }
        }
        if (CrossbowItem.isCharged(p.getMainHandItem())) {
            body.hands(HandMoves.use(HandMoves.Use.CROSSBOW, 0, 0, p.getXRot(), arms, false), 0.3, right, left);
            return;
        }
        if (p.swinging && p.swingingArm != InteractionHand.OFF_HAND) {
            body.hands(HandMoves.swing(swing(p.getMainHandItem()), p.getAttackAnim(1), p.getXRot(), arms, (p.tickCount / 6 & 1) == 0), 0.75, right, left);
            return;
        }
        body.hands(FightPose.NONE, 0.35, right, left);
    }

    private static HandMoves.Swing swing(ItemStack held) {
        if (held.isEmpty()) return HandMoves.Swing.HAND;
        if (held.is(ItemTags.PICKAXES) || held.is(ItemTags.HOES)) return HandMoves.Swing.PICK;
        if (held.is(ItemTags.AXES)) return HandMoves.Swing.AXE;
        if (held.is(ItemTags.SHOVELS)) return HandMoves.Swing.SHOVEL;
        if (held.is(ItemTags.SWORDS) || held.getItem() instanceof TridentItem) return HandMoves.Swing.BLADE;
        return HandMoves.Swing.PLACE;
    }
}
