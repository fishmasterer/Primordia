package dev.primordia.neoforge.network;

import dev.primordia.neoforge.Primordia;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Server → client: whether you are on the locked ground of a siege, where wings don't carry you ({@code civ.war.SiegeGround}). */
public record SiegeGroundPayload(boolean on) implements CustomPacketPayload {
    public static final Type<SiegeGroundPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "siege_ground"));
    public static final StreamCodec<RegistryFriendlyByteBuf, SiegeGroundPayload> STREAM_CODEC =
            StreamCodec.composite(ByteBufCodecs.BOOL, SiegeGroundPayload::on, SiegeGroundPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
