package dev.primordia.neoforge.network;

import dev.primordia.core.tribe.RhythmRules;
import dev.primordia.core.tribe.RhythmRules.Pattern;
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
 * @param mode      {@link #RIVAL}, {@link #PRACTICE}, {@link #SET}, {@link #DUEL} or {@link #MATCH}
 * @param title     the rival's or city's name (empty in practice)
 * @param pattern   the call; one of {@code RhythmRules.ALL} is sent as its index, any other note by note
 * @param lesson    1-3 for a tutorial lesson (slow, never fails), else 0
 * @param call      this call's number among the counted ones, from 1 (0 in a lesson)
 * @param calls     counted calls in the performance
 * @param nights    performances the rival has enjoyed, of {@code needed}; for a set, the stars so far, of three
 * @param slips     failed calls so far, of {@code slipsAllowed}
 * @param band      kin playing along
 * @param carried   bit mask of the instruments the band carries (by ordinal), when {@code band > 0}
 * @param temper    a crowd's temper in a set, 0 to 100
 */
public record RhythmCallPayload(int mode, String title, Pattern pattern, int stepTicks, long start, int lesson, int call, int calls,
                                int nights, int needed, int slips, int slipsAllowed, int band, int carried, int temper) implements CustomPacketPayload {
    /** Who listens: a rival tribe, nobody (at the home Totem), a city's crowd, one whose own performer plays the calls, or another player on the same notes ({@code tribe.SongMatches}). */
    public static final int RIVAL = 0, PRACTICE = 1, SET = 2, DUEL = 3, MATCH = 4;

    public static final Type<RhythmCallPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "rhythm_call"));
    public static final StreamCodec<FriendlyByteBuf, RhythmCallPayload> STREAM_CODEC = StreamCodec.ofMember(RhythmCallPayload::write, RhythmCallPayload::read);

    private void write(FriendlyByteBuf b) {
        b.writeVarInt(mode);
        b.writeUtf(title, 64);
        int known = RhythmRules.indexOf(pattern);
        b.writeVarInt(known + 1);
        if (known < 0) {
            b.writeUtf(pattern.notes(), 2 * RhythmRules.BAR_STEPS);
            b.writeVarIntArray(pattern.flute());
        }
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
        b.writeVarInt(temper);
    }

    private static RhythmCallPayload read(FriendlyByteBuf b) {
        return new RhythmCallPayload(b.readVarInt(), b.readUtf(64), pattern(b), b.readVarInt(), b.readVarLong(), b.readVarInt(),
                b.readVarInt(), b.readVarInt(), b.readVarInt(), b.readVarInt(), b.readVarInt(), b.readVarInt(), b.readVarInt(), b.readVarInt(), b.readVarInt());
    }

    private static Pattern pattern(FriendlyByteBuf b) {
        int known = b.readVarInt() - 1;
        if (known >= 0) return RhythmRules.ALL.get(Math.min(RhythmRules.ALL.size() - 1, known));
        return new Pattern("", b.readUtf(2 * RhythmRules.BAR_STEPS), b.readVarIntArray(2 * RhythmRules.BAR_STEPS), 3, RhythmRules.Level.EASY);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
