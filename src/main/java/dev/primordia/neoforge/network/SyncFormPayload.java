package dev.primordia.neoforge.network;

import dev.primordia.core.genome.Genome;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.data.GenomeCodecs;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.Optional;

/**
 * Server → client: what a player looks like. Sent to the player and everyone tracking them whenever their
 * creature body changes, when they log in, respawn or change dimension, and when someone starts tracking them.
 */
public record SyncFormPayload(int entityId, Optional<Genome> genome, boolean downed, String stage, int tideStep, String born, String weapon, int bearing) implements CustomPacketPayload {
    /**
     * {@code stage} is the player's stage id; {@code tideStep} their Tide Pool growth step (0 outside it); {@code born} the element they were born to;
     * {@code weapon} the designs they wear ({@code Design.codes}), or ""; {@code bearing} how practised they look ({@link dev.primordia.core.skill.Bearing#pack}).
     */
    public static final Type<SyncFormPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "sync_form"));

    private static final StreamCodec<ByteBuf, Optional<Genome>> BODY = ByteBufCodecs.optional(ByteBufCodecs.fromCodec(GenomeCodecs.GENOME));
    private static final StreamCodec<ByteBuf, String> WEAPON = ByteBufCodecs.stringUtf8(512);

    /** Written out, for it has more fields than {@code composite} takes. */
    public static final StreamCodec<ByteBuf, SyncFormPayload> STREAM_CODEC = StreamCodec.of((buf, m) -> {
        ByteBufCodecs.VAR_INT.encode(buf, m.entityId);
        BODY.encode(buf, m.genome);
        ByteBufCodecs.BOOL.encode(buf, m.downed);
        ByteBufCodecs.STRING_UTF8.encode(buf, m.stage);
        ByteBufCodecs.VAR_INT.encode(buf, m.tideStep);
        ByteBufCodecs.STRING_UTF8.encode(buf, m.born);
        WEAPON.encode(buf, m.weapon);
        ByteBufCodecs.VAR_INT.encode(buf, m.bearing);
    }, buf -> new SyncFormPayload(ByteBufCodecs.VAR_INT.decode(buf), BODY.decode(buf), ByteBufCodecs.BOOL.decode(buf), ByteBufCodecs.STRING_UTF8.decode(buf),
            ByteBufCodecs.VAR_INT.decode(buf), ByteBufCodecs.STRING_UTF8.decode(buf), WEAPON.decode(buf), ByteBufCodecs.VAR_INT.decode(buf)));

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
