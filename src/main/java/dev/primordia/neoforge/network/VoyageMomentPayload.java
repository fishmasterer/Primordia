package dev.primordia.neoforge.network;

import dev.primordia.core.moment.VoyageBeats;
import dev.primordia.neoforge.Primordia;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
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
 * @param level  the planet's level, for LIFE. STAR and CEDED: which {@link dev.primordia.core.moment.LightRing.Light} won it. {@code planet} is the star's name there.
 *               GREET: which {@link dev.primordia.core.moment.GreetBeats.Heard}; {@code planet} is the empire.
 *               KILN: 1 where its fires burnt before; {@code planet} is the town. CROSSING: which {@link dev.primordia.core.moment.CrossBeats.Part}. WOKEN: how many of the Gloam's worlds that makes; {@code planet} is the world, or the town at the fifth
 *               HOME: as STAR, and {@code planet} is the empire.
 *               RAID: which {@link dev.primordia.core.moment.RaidBeats.Phase}; {@code at} is the Outpost block
 * @param fact   what its last line goes by. LANDING: home hangs in this sky. COLONY: it stands on a vent. LIFE: its air was the danger. STAR: they are in space, or where
 *               it was decided, so it may take their view. GREET: they are in space. KILN: they are at the hearth; if not, a star flares in their sky. WOKEN: they are by the ship. HOME: they are at that headquarters, which is {@code first} too, or in space
 * @param townId the town, and {@code tune} its anthem, or ""
 * @param extra  STAR: its system, ships and people ({@code VoyageMoments}); CEDED: whose they were, and how many; GREET: how they stand, and one of their ships; KILN: who came, their ships, the stars and the way there; WOKEN: the ship, and how the worlds look; CROSSING: the ships; COLONY: its vent ({@link #there}); HOME: as STAR, and the headquarters; RAID: which ship pulls and how many crates, or the last ship and where it was hit; else empty
 */
public record VoyageMomentPayload(int kind, boolean first, BlockPos at, String planet, int level, boolean fact, UUID townId, String tune, CompoundTag extra) implements CustomPacketPayload {
    public VoyageMomentPayload(int kind, boolean first, BlockPos at, String planet, int level, boolean fact, UUID townId, String tune) { this(kind, first, at, planet, level, fact, townId, tune, new CompoundTag()); }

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
        b.writeNbt(m.extra);
    }, b -> new VoyageMomentPayload(b.readVarInt(), b.readBoolean(), b.readBlockPos(), b.readUtf(), b.readVarInt(), b.readBoolean(), b.readUUID(), b.readUtf(), java.util.Objects.requireNonNullElseGet(b.readNbt(), CompoundTag::new)));

    /** Another place it is of: a colony's vent, if it stands on one; else {@link #at}. */
    public BlockPos there() { return extra.contains("There") ? BlockPos.of(extra.getLong("There")) : at; }

    /** What {@link #there} is read from. */
    public static CompoundTag there(BlockPos at) {
        CompoundTag t = new CompoundTag();
        t.putLong("There", at.asLong());
        return t;
    }

    public VoyageBeats.Kind what() { return VoyageBeats.Kind.values()[Math.clamp(kind, 0, VoyageBeats.Kind.values().length - 1)]; }

    /** Whether it may take the player's view. If not, its ring and its card come over play. */
    public boolean takesView() {
        return switch (what()) {
            case LANDING -> true;
            case COLONY -> first;
            case STAR -> fact;
            case CEDED, GREET, RAID, CROSSING -> false;
            case KILN, WOKEN, HOME -> fact;
            case LIFE -> level == dev.primordia.core.voyage.TerraRules.Stage.LIVING.ordinal();
        };
    }

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
