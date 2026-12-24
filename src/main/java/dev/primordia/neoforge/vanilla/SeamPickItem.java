package dev.primordia.neoforge.vanilla;

import dev.primordia.core.galaxy.PlanetMinerals.Mineral;
import dev.primordia.core.vanilla.WayLines;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.voyage.Minerals;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.saveddata.maps.MapDecorationTypes;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;

import javax.annotation.Nullable;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * The Seam Pick (vanilla bridges audit, idea 6, after Immersive Engineering's core sample drill): tapped on stone, it
 * names the nearest mineral seam within {@link #REACH} blocks and which way it lies, and marks it on a map held in the
 * other hand. Seams are still mined by hand. It reads only the world you stand on, so it never shows what lies on a
 * planet the team has not landed on.
 */
public class SeamPickItem extends Item {
    /** How far it hears a seam, the wait between taps, and how many taps before it breaks. */
    public static final int REACH = 32, COOLDOWN_TICKS = 30 * 20, USES = 64;

    public SeamPickItem(Properties props) {
        super(props.durability(USES));
    }

    @Override
    public InteractionResult useOn(UseOnContext ctx) {
        BlockState tapped = ctx.getLevel().getBlockState(ctx.getClickedPos());
        if (!tapped.is(BlockTags.BASE_STONE_OVERWORLD) && !tapped.is(net.neoforged.neoforge.common.Tags.Blocks.STONES)) return InteractionResult.PASS;
        if (!(ctx.getLevel() instanceof ServerLevel level) || !(ctx.getPlayer() instanceof ServerPlayer p)) return InteractionResult.sidedSuccess(ctx.getLevel().isClientSide);
        BlockPos from = ctx.getClickedPos();
        BlockPos seam = nearestSeam(level, from, REACH);
        level.playSound(null, from, SoundEvents.STONE_HIT, SoundSource.PLAYERS, 1f, 1.4f);
        p.getCooldowns().addCooldown(this, COOLDOWN_TICKS);
        ctx.getItemInHand().hurtAndBreak(1, p, ctx.getHand() == InteractionHand.MAIN_HAND ? EquipmentSlot.MAINHAND : EquipmentSlot.OFFHAND);
        if (seam == null) {
            Notify.bar(p, Notify.Tone.NOTE, "vanilla.seam_pick.none", REACH);
            return InteractionResult.SUCCESS;
        }
        int dx = seam.getX() - from.getX(), dz = seam.getZ() - from.getZ(), dy = seam.getY() - from.getY();
        int dist = (int) Math.round(Math.sqrt((double) dx * dx + (double) dz * dz));
        Component what = level.getBlockState(seam).getBlock().getName();
        Component depth = dy < -1 ? Notify.text("vanilla.seam_pick.below", -dy) : dy > 1 ? Notify.text("vanilla.seam_pick.above", dy) : Component.empty();
        Notify.bar(p, Notify.text("vanilla.seam_pick.found", what, dist, WayLines.point(dx, dz), depth));
        ItemStack other = p.getItemInHand(ctx.getHand() == InteractionHand.MAIN_HAND ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND);
        if (other.is(Items.FILLED_MAP)) MapItemSavedData.addTargetDecoration(other, seam, "primordia_seam", MapDecorationTypes.RED_X);
        return InteractionResult.SUCCESS;
    }

    /** Every mineral's seam block. */
    static Set<Block> seams() {
        Set<Block> out = new HashSet<>();
        for (Mineral m : Mineral.values()) out.add(Minerals.set(m).seam().get());
        return out;
    }

    /**
     * The nearest seam block within {@code reach} of {@code from}, or null. Only loaded chunks are read, and a chunk
     * section whose palette holds no seam is skipped whole.
     */
    @Nullable
    public static BlockPos nearestSeam(ServerLevel level, BlockPos from, int reach) {
        Set<Block> seams = seams();
        BlockPos best = null;
        double bestSq = (double) reach * reach;
        int minSx = SectionPos.blockToSectionCoord(from.getX() - reach), maxSx = SectionPos.blockToSectionCoord(from.getX() + reach);
        int minSz = SectionPos.blockToSectionCoord(from.getZ() - reach), maxSz = SectionPos.blockToSectionCoord(from.getZ() + reach);
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        for (int sx = minSx; sx <= maxSx; sx++)
            for (int sz = minSz; sz <= maxSz; sz++) {
                LevelChunk chunk = level.getChunkSource().getChunkNow(sx, sz);
                if (chunk == null) continue;
                LevelChunkSection[] sections = chunk.getSections();
                for (int i = 0; i < sections.length; i++) {
                    LevelChunkSection sec = sections[i];
                    if (sec == null || sec.hasOnlyAir() || !sec.maybeHas(s -> seams.contains(s.getBlock()))) continue;
                    int baseY = SectionPos.sectionToBlockCoord(chunk.getSectionYFromSectionIndex(i));
                    if (baseY + 15 < from.getY() - reach || baseY > from.getY() + reach) continue;
                    for (int y = 0; y < 16; y++)
                        for (int z = 0; z < 16; z++)
                            for (int x = 0; x < 16; x++) {
                                if (!seams.contains(sec.getBlockState(x, y, z).getBlock())) continue;
                                at.set((sx << 4) + x, baseY + y, (sz << 4) + z);
                                double d = at.distSqr(from);
                                if (d <= bestSq) {
                                    bestSq = d;
                                    best = at.immutable();
                                }
                            }
                }
            }
        return best;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext ctx, List<Component> lines, TooltipFlag flag) {
        lines.add(Notify.text("vanilla.seam_pick.tooltip", REACH).withStyle(ChatFormatting.GRAY));
    }
}
