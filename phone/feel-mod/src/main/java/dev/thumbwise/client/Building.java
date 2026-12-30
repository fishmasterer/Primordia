package dev.thumbwise.client;

import dev.thumbwise.Settings;
import dev.thumbwise.Thumbwise;
import dev.thumbwise.client.mixin.MinecraftAccess;
import dev.thumbwise.core.Aim;
import dev.thumbwise.core.Row;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.InputEvent;

/** Holding use with a block lays a row ({@link Row}), and the air just past the block underfoot can be built on. Each block is an ordinary use of the item. */
@EventBusSubscriber(modid = Thumbwise.ID, value = Dist.CLIENT)
public final class Building {
    private Building() {}

    /** Blocks a tick, so that nobody outruns what a server takes for a player. */
    private static final int MOST = 2;

    private static Row row;
    private static Item item;
    private static InteractionHand hand;
    /** Where the press that is going on would put its block, until it is known whether it did. */
    private static BlockPos hoped;
    private static Vec3 began = Vec3.ZERO;

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void edge(InputEvent.InteractionKeyMappingTriggered e) {
        Minecraft mc = Minecraft.getInstance();
        if (!e.isUseItem() || mc.player == null || !Phone.on() || !(mc.player.getItemInHand(e.getHand()).getItem() instanceof BlockItem)) return;
        BlockHitResult past = around(mc, mc.player);
        if (past != null) mc.hitResult = past;
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void pressed(InputEvent.InteractionKeyMappingTriggered e) { // not heard when something else took it
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        if (!e.isUseItem() || p == null || row != null || !Phone.on() || !Settings.BLOCK_ROWS.get()) return;
        ItemStack s = p.getItemInHand(e.getHand());
        if (!(s.getItem() instanceof BlockItem) || !(mc.hitResult instanceof BlockHitResult hit) || hit.getType() != HitResult.Type.BLOCK) return;
        hoped = new BlockPlaceContext(p, e.getHand(), s, hit).getClickedPos().immutable();
        item = s.getItem();
        hand = e.getHand();
        began = p.position();
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post e) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        if (p == null || mc.level == null || mc.gameMode == null || mc.screen != null || !mc.options.keyUse.isDown() || !Phone.on()) { stop(); return; }
        if (hoped != null) {
            // The game puts a block down at once and asks the server after, so by now it is there or it won't be.
            if (row == null && ours(mc, hoped)) row = new Row(cell(hoped));
            hoped = null;
        }
        if (row == null) return;
        ItemStack s = p.getItemInHand(hand);
        if (s.getItem() != item) { stop(); return; }
        ((MinecraftAccess) mc).thumbwise$useDelay(4); // the game's own repeat waits for as long as there is a row
        if (p.isHandsBusy() || !ours(mc, pos(row.last()))) return;
        boolean met = mc.hitResult instanceof BlockHitResult && mc.hitResult.getType() == HitResult.Type.BLOCK;
        BlockHitResult hit = met ? (BlockHitResult) mc.hitResult : around(mc, p);
        if (hit == null) return;
        BlockPos want = new BlockPlaceContext(p, hand, s, hit).getClickedPos(), feet = p.blockPosition(), last = pos(row.last());
        if (met && hit.getBlockPos().equals(last) && !row.meant(cell(want), p.getX() - began.x, p.getZ() - began.z)) return;
        int left = MOST;
        for (Row.Cell c : row.next(cell(want), feet.getX() == last.getX() && feet.getZ() == last.getZ())) {
            BlockPos at = pos(c), from = pos(row.last());
            if (left-- == 0 || !mc.level.getBlockState(at).canBeReplaced() || !p.canInteractWithBlock(from, 0)) return;
            Direction way = Direction.fromDelta(c.x() - row.last().x(), c.y() - row.last().y(), c.z() - row.last().z());
            if (way == null) return;
            var did = mc.gameMode.useItemOn(p, hand, new BlockHitResult(Vec3.atCenterOf(from).relative(way, 0.5), way, from, false));
            if (!did.consumesAction() || !ours(mc, at)) return;
            if (did.shouldSwing()) p.swing(hand);
            row.placed(c);
        }
    }
    private static void stop() {
        row = null;
        hoped = null;
    }

    /** One of the row's blocks, and one that does nothing when it is used, as the next is put against it. */
    private static boolean ours(Minecraft mc, BlockPos at) {
        BlockState b = mc.level.getBlockState(at);
        return item instanceof BlockItem i && b.is(i.getBlock()) && !b.hasBlockEntity() && b.getMenuProvider(mc.level, at) == null;
    }

    /** The side of the block underfoot that the player looks past, when the look meets nothing else. */
    private static BlockHitResult around(Minecraft mc, LocalPlayer p) {
        if (!Settings.REACH_AROUND.get() || !p.onGround() || mc.hitResult == null || mc.hitResult.getType() != HitResult.Type.MISS) return null;
        BlockPos on = p.getOnPos();
        Direction way = p.getDirection();
        BlockPos at = on.relative(way);
        BlockState b = mc.level.getBlockState(on);
        if (!mc.level.getBlockState(at).canBeReplaced() || b.canBeReplaced() || b.getMenuProvider(mc.level, on) != null) return null;
        Vec3 eye = p.getEyePosition(), look = p.getViewVector(1);
        double more = 0.75;
        double[] box = {at.getX() - more, at.getY() - more, at.getZ() - more, at.getX() + 1 + more, at.getY() + 1 + more, at.getZ() + 1 + more};
        if (look.y >= 0 || !Aim.through(new double[] {eye.x, eye.y, eye.z}, new double[] {look.x, look.y, look.z}, box, p.blockInteractionRange())) return null;
        return new BlockHitResult(Vec3.atCenterOf(on).relative(way, 0.5), way, on, false);
    }

    private static Row.Cell cell(BlockPos p) { return new Row.Cell(p.getX(), p.getY(), p.getZ()); }
    private static BlockPos pos(Row.Cell c) { return new BlockPos(c.x(), c.y(), c.z()); }
}
