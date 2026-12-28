package dev.primordia.neoforge.network;

import dev.primordia.core.skill.Sheet;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.skill.SkillsData;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Server to client: what this player has learnt, when they log in and after every change (docs/skills.md). */
public record SkillsPayload(Sheet sheet) implements CustomPacketPayload {
    public static final Type<SkillsPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "skills"));
    public static final StreamCodec<ByteBuf, SkillsPayload> STREAM_CODEC = ByteBufCodecs.fromCodec(SkillsData.SHEET).map(SkillsPayload::new, SkillsPayload::sheet);

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
