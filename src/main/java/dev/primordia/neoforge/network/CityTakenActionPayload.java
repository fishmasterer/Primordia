package dev.primordia.neoforge.network;

import dev.primordia.core.civ.war.HeldRules;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.war.HeldCities;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.UUID;

/** Client to server: what becomes of a city that was just taken. The server checks that it is still theirs to say. */
public record CityTakenActionPayload(UUID city, HeldRules.Spoils how) implements CustomPacketPayload {
    public static final Type<CityTakenActionPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "city_taken_action"));
    public static final StreamCodec<FriendlyByteBuf, CityTakenActionPayload> STREAM_CODEC = StreamCodec.of((b, m) -> {
        b.writeUUID(m.city);
        b.writeEnum(m.how);
    }, b -> new CityTakenActionPayload(b.readUUID(), b.readEnum(HeldRules.Spoils.class)));

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }

    public static void handle(CityTakenActionPayload m, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            if (ctx.player() instanceof ServerPlayer p) HeldCities.decide(p, m.city, m.how);
        });
    }
}
