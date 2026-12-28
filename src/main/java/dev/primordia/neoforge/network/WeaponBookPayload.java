package dev.primordia.neoforge.network;

import dev.primordia.core.weapon.WeaponBook;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.weapon.WeaponsData;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.Optional;
import java.util.UUID;

/**
 * Server → client: all of a player's own weapons and what they know, when they log in and after every change.
 *
 * @param openTier the best tier they may make by now; 0 before they have a body of their own
 * @param event    what just happened: "made", "salvaged", "worn", "off", "won", "no" for something refused, "forge" for a city's forge that is theirs to use, or "" for a change nobody asked for
 * @param about    the weapon it happened to
 */
public record WeaponBookPayload(WeaponBook book, int openTier, String event, Optional<UUID> about) implements CustomPacketPayload {
    public static final Type<WeaponBookPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "weapon_book"));
    public static final StreamCodec<ByteBuf, WeaponBookPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.fromCodec(WeaponsData.BOOK), WeaponBookPayload::book,
            ByteBufCodecs.VAR_INT, WeaponBookPayload::openTier,
            ByteBufCodecs.STRING_UTF8, WeaponBookPayload::event,
            ByteBufCodecs.optional(UUIDUtil.STREAM_CODEC), WeaponBookPayload::about,
            WeaponBookPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
