package dev.primordia.neoforge.network;

import dev.primordia.neoforge.Primordia;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * Server → client: an instinct prompt to show above the hotbar (onboarding step 3), or, with empty text, to take
 * the prompt {@code id} down because the player just did it.
 */
public record InstinctPromptPayload(String id, Component text) implements CustomPacketPayload {
    public static final Type<InstinctPromptPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "instinct_prompt"));
    public static final StreamCodec<RegistryFriendlyByteBuf, InstinctPromptPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.STRING_UTF8, InstinctPromptPayload::id,
            ComponentSerialization.STREAM_CODEC, InstinctPromptPayload::text,
            InstinctPromptPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
