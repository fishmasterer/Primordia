package dev.primordia.neoforge.network;

import dev.primordia.neoforge.Primordia;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * Server → client: the next call of a rhythm performance ({@code core.tribe.RhythmRules}). The client counts in, plays
 * the chief's bar and judges the player's bar on its own clock from {@code start} (a server game tick), then answers
 * with a {@link RhythmResultPayload}. Sent again with a later start when a hit pauses the song.
 *
 * @param mode      0 a rival's performance, 1 practice at the home Totem
 * @param title     the rival's name (empty in practice)
 * @param pattern   index into {@code RhythmRules.ALL}
 * @param lesson    1-3 for a tutorial lesson (slow, never fails), else 0
 * @param call      this call's number among the counted ones, from 1 (0 in a lesson)
 * @param calls     counted calls in the performance
 * @param nights    performances the rival has enjoyed, of {@code needed}
 * @param slips     failed calls so far, of {@code slipsAllowed}
 * @param band      kin playing along
 * @param carried   bit mask of the instruments the band carries (by ordinal), when {@code band > 0}
 */
public record RhythmCallPayload(int mode, String title, int pattern, int stepTicks, long start, int lesson, int call, int calls,
                                int nights, int needed, int slips, int slipsAllowed, int band, int carried) implements CustomPacketPayload {
    public static final Type<RhythmCallPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "rhythm_call"));
    public static final StreamCodec<FriendlyByteBuf, RhythmCallPayload> STREAM_CODEC = StreamCodec.ofMember(RhythmCallPayload::write, RhythmCallPayload::read);

    private void write(FriendlyByteBuf b) {
        b.writeVarInt(mode);
        b.writeUtf(title, 64);
        b.writeVarInt(pattern);
        b.writeVarInt(stepTicks);
        b.writeVarLong(start);
        b.writeVarInt(lesson);
        b.writeVarInt(call);
        b.writeVarInt(calls);
        b.writeVarInt(nights);
        b.writeVarInt(needed);
        b.writeVarInt(slips);
        b.writeVarInt(slipsAllowed);
        b.writeVarInt(band);
        b.writeVarInt(carried);
    }

    private static RhythmCallPayload read(FriendlyByteBuf b) {
        return new RhythmCallPayload(b.readVarInt(), b.readUtf(64), b.readVarInt(), b.readVarInt(), b.readVarLong(), b.readVarInt(),
                b.readVarInt(), b.readVarInt(), b.readVarInt(), b.readVarInt(), b.readVarInt(), b.readVarInt(), b.readVarInt(), b.readVarInt());
    }

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
