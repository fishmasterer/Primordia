package dev.primordia.neoforge.network;

import dev.primordia.neoforge.Primordia;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.List;
import java.util.Optional;

/**
 * Server → client: the three ways a town's Civilization stage can end, side by side ({@link dev.primordia.neoforge.civ.EndingChoice}). All three
 * are read from one count.
 *
 * @param foot    the Spire Stone, or the Hall's block
 * @param held    its cities, itself counted, and {@code all} that count
 * @param left    the cities it has not won, nearest first
 * @param fund    what the town can pay
 * @param lead    whether this player is its leader
 * @param aim     the id of the ending the town works toward, or ""
 * @param act     the last act of the way it won most cities by, and {@code light} that way's light
 * @param price   what the act costs now, and {@code each} for each city
 * @param no      why it can't be called now
 * @param allies  how many of those left are allies
 * @param united  whether the allies' offer stands, and {@code asked} whether the next press accepts it
 * @param dye     the town's
 * @param rulers  the allies' rulers
 */
public record EndingChoicePayload(BlockPos foot, String town, int held, int all, List<String> left, int fund, boolean lead, String aim, String act, int light, int price, int each,
                                  Optional<Component> no, int allies, boolean united, boolean asked, String dye, List<EndingPayload.Ruler> rulers) implements CustomPacketPayload {
    public static final Type<EndingChoicePayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "ending_choice"));

    public static final StreamCodec<RegistryFriendlyByteBuf, EndingChoicePayload> STREAM_CODEC = StreamCodec.of((b, m) -> {
        b.writeBlockPos(m.foot);
        b.writeUtf(m.town);
        b.writeVarInt(m.held);
        b.writeVarInt(m.all);
        b.writeCollection(m.left, FriendlyByteBuf::writeUtf);
        b.writeInt(m.fund);
        b.writeBoolean(m.lead);
        b.writeUtf(m.aim);
        b.writeUtf(m.act);
        b.writeVarInt(m.light);
        b.writeInt(m.price);
        b.writeInt(m.each);
        b.writeOptional(m.no, (o, c) -> ComponentSerialization.TRUSTED_STREAM_CODEC.encode((RegistryFriendlyByteBuf) o, c));
        b.writeVarInt(m.allies);
        b.writeBoolean(m.united);
        b.writeBoolean(m.asked);
        b.writeUtf(m.dye);
        b.writeCollection(m.rulers, EndingPayload.Ruler::write);
    }, b -> new EndingChoicePayload(b.readBlockPos(), b.readUtf(), b.readVarInt(), b.readVarInt(), b.readList(FriendlyByteBuf::readUtf), b.readInt(), b.readBoolean(), b.readUtf(), b.readUtf(), b.readVarInt(),
            b.readInt(), b.readInt(), b.readOptional(o -> ComponentSerialization.TRUSTED_STREAM_CODEC.decode((RegistryFriendlyByteBuf) o)), b.readVarInt(), b.readBoolean(), b.readBoolean(), b.readUtf(),
            b.readList(EndingPayload.Ruler::read)));

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }

    /** Client → server: {@link #SHOW}, {@link #CALL} the vote on the last act, {@link #UNITE}, or {@link #AIM} and an ending's id. */
    public record Press(String what) implements CustomPacketPayload {
        public static final String SHOW = "show", CALL = "call", UNITE = "unite", AIM = "aim:";
        public static final Type<Press> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "ending_choice_press"));
        public static final StreamCodec<io.netty.buffer.ByteBuf, Press> STREAM_CODEC = ByteBufCodecs.stringUtf8(32).map(Press::new, Press::what);

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }
}
