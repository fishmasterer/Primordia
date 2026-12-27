package dev.primordia.neoforge.network;

import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.weapon.Weapons;
import io.netty.buffer.ByteBuf;
import net.minecraft.Util;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.ByIdMap;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.UUID;

/**
 * Client → server: something done in the Shape view. The server checks everything.
 *
 * @param weapon which of the player's weapons, for the acts about one
 * @param wearer who is to wear it: the player or a companion of theirs
 * @param design what to make, keep or forget
 */
public record WeaponActPayload(Act act, UUID weapon, UUID wearer, String design) implements CustomPacketPayload {
    public enum Act { MAKE, SALVAGE, WEAR, TAKE_OFF, KEEP, FORGET }

    public static final Type<WeaponActPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "weapon_act"));
    private static final StreamCodec<ByteBuf, Act> ACT = ByteBufCodecs.idMapper(ByIdMap.continuous(Act::ordinal, Act.values(), ByIdMap.OutOfBoundsStrategy.WRAP), Act::ordinal);
    public static final StreamCodec<ByteBuf, WeaponActPayload> STREAM_CODEC = StreamCodec.composite(
            ACT, WeaponActPayload::act,
            UUIDUtil.STREAM_CODEC, WeaponActPayload::weapon,
            UUIDUtil.STREAM_CODEC, WeaponActPayload::wearer,
            ByteBufCodecs.stringUtf8(128), WeaponActPayload::design,
            WeaponActPayload::new);

    public static WeaponActPayload design(Act act, String design) { return new WeaponActPayload(act, Util.NIL_UUID, Util.NIL_UUID, design); }

    public static WeaponActPayload weapon(Act act, UUID weapon, UUID wearer) { return new WeaponActPayload(act, weapon, wearer, ""); }

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }

    public static void handle(WeaponActPayload msg, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            if (ctx.player() instanceof ServerPlayer p) Weapons.act(p, msg.act(), msg.weapon(), msg.wearer(), msg.design());
        });
    }
}
