package dev.primordia.neoforge.client;

import dev.primordia.core.voyage.ship.PieceHints;
import dev.primordia.core.voyage.ship.Rooms;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.voyage.Interiors;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.state.BlockState;

import java.util.Optional;

/**
 * What Use does at a piece of a ship's rooms ({@link PieceHints}), as a line for the {@link LookCard} under the piece's name.
 * So nobody has to press Use on everything to learn what a room is for. It reads only what this client already has, the
 * block looked at, so it asks the server nothing.
 */
final class PieceLook {
    private PieceLook() {}

    /** The line for the block at this place, if it is a piece with one. */
    static Optional<Component> line(Minecraft mc, BlockPos at, BlockState state) {
        if (mc.level == null || mc.player == null || mc.player.isSpectator()) return Optional.empty();
        if (state.getBlock() instanceof Interiors.WallBlock && mc.hitResult instanceof net.minecraft.world.phys.BlockHitResult on && ShelfClient.line(mc, on) instanceof Optional<Component> globe && globe.isPresent()) return globe;
        if (state.getBlock() instanceof Interiors.WallBlock && mc.hitResult instanceof net.minecraft.world.phys.BlockHitResult on && TrophyClient.line(on) instanceof Optional<Component> trophy && trophy.isPresent()) return trophy;
        if (state.getBlock() instanceof Interiors.WallBlock) // a locker or a screen, seen from its own room
            return !(mc.hitResult instanceof net.minecraft.world.phys.BlockHitResult hit) || hit.getDirection() != state.getValue(Interiors.PanelBlock.FACING) ? Optional.empty()
                    : PieceHints.use(Interiors.WallBlock.fixed(mc.level, at, state)).map(k -> Component.translatable(k, mc.options.keyUse.getTranslatedKeyMessage()));
        if (state.getBlock() instanceof dev.primordia.neoforge.voyage.AddOns.AddOnBlock a) return Optional.of(Component.translatable("primordia.ui.voyage.look.addon." + a.what.id));
        if (state.getBlock() instanceof Interiors.DeckBlock)
            return Interiors.LampBlock.at(mc.level, at) instanceof BlockPos lamp && mc.hitResult instanceof net.minecraft.world.phys.BlockHitResult hit && Interiors.LampBlock.used(mc.player, hit) ? Optional.of(Component.translatable("primordia.ui.voyage.look.lamps." + mc.level.getBlockState(lamp).getValue(Interiors.LampBlock.LAMPS).next().name().toLowerCase(java.util.Locale.ROOT), mc.options.keyUse.getTranslatedKeyMessage())) : Optional.empty();
        return looked(mc, at, state).map(p -> Component.translatable(p == Rooms.Piece.HATCH ? DoorView.hatchLine().orElse(PieceHints.use(p)) : PieceHints.use(p), mc.options.keyUse.getTranslatedKeyMessage()));
    }

    /** The piece at this place as it reads: a seat set before a station reads as that station. */
    private static Optional<Rooms.Piece> looked(Minecraft mc, BlockPos at, BlockState state) {
        Optional<Rooms.Piece> piece = piece(state);
        if (piece.isEmpty() || piece.get() != Rooms.Piece.SEAT || !state.hasProperty(Interiors.PanelBlock.FACING)) return piece;
        Rooms.Piece before = piece(mc.level.getBlockState(at.relative(state.getValue(Interiors.PanelBlock.FACING)))).orElse(null);
        return Optional.of(PieceHints.reads(Rooms.Piece.SEAT, before));
    }

    private static Optional<Rooms.Piece> piece(BlockState state) {
        ResourceLocation id = BuiltInRegistries.BLOCK.getKey(state.getBlock());
        return Primordia.MODID.equals(id.getNamespace()) ? PieceHints.piece(id.getPath()) : Optional.empty();
    }
}
