package dev.primordia.neoforge.network;

import dev.primordia.core.moment.VoyageBeats;
import dev.primordia.neoforge.Primordia;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.UUID;

/**
 * Server → client: a big moment of the space stage, to somebody who is there (docs/space-moments.md). What it is of is done and saved.
 *
 * @param kind   which of {@link VoyageBeats.Kind}
 * @param first  whether it is the whole one
 * @param at     where: the ship's ground, or the Outpost block
 * @param planet the planet's name
 * @param level  the planet's level, for LIFE
 * @param fact   what its last line goes by. LANDING: home hangs in this sky. COLONY: it stands on a vent. LIFE: its air was the danger
 * @param townId the town, and {@code tune} its anthem, or ""
 */
public record VoyageMomentPayload(int kind, boolean first, BlockPos at, String planet, int level, boolean fact, UUID townId, String tune) implements CustomPacketPayload {
    public static final Type<VoyageMomentPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "voyage_moment"));
    public static final StreamCodec<FriendlyByteBuf, VoyageMomentPayload> STREAM_CODEC = StreamCodec.of((b, m) -> {
        b.writeVarInt(m.kind);
        b.writeBoolean(m.first);
        b.writeBlockPos(m.at);
        b.writeUtf(m.planet);
        b.writeVarInt(m.level);
        b.writeBoolean(m.fact);
        b.writeUUID(m.townId);
        b.writeUtf(m.tune);
    }, b -> new VoyageMomentPayload(b.readVarInt(), b.readBoolean(), b.readBlockPos(), b.readUtf(), b.readVarInt(), b.readBoolean(), b.readUUID(), b.readUtf()));

    public VoyageBeats.Kind what() { return VoyageBeats.Kind.values()[Math.clamp(kind, 0, VoyageBeats.Kind.values().length - 1)]; }

    /** Whether it may take the player's view. If not, its ring and its card come over play. */
    public boolean takesView() {
        return switch (what()) {
            case LANDING -> true;
            case COLONY -> first;
            case LIFE -> level == dev.primordia.core.voyage.TerraRules.Stage.LIVING.ordinal();
        };
    }

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
