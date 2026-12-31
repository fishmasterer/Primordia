package dev.primordia.neoforge.voyage.space;

import dev.primordia.neoforge.Primordia;
import io.netty.buffer.ByteBuf;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

/** What the server tells a player in the Deep. They steer their own ship; nothing here is asked back. */
public final class DeepPayloads {
    private DeepPayloads() {}

    static void register(RegisterPayloadHandlersEvent e) {
        var r = e.registrar("1");
        r.playToClient(System.TYPE, System.STREAM_CODEC, (msg, ctx) -> ctx.enqueueWork(() -> dev.primordia.neoforge.client.DeepClient.system(msg.system())));
        r.playToClient(Course.TYPE, Course.STREAM_CODEC, (msg, ctx) -> ctx.enqueueWork(() -> dev.primordia.neoforge.client.DeepClient.course(msg.body())));
        r.playToClient(Warp.TYPE, Warp.STREAM_CODEC, (msg, ctx) -> ctx.enqueueWork(() -> dev.primordia.neoforge.client.DeepClient.warp(msg.ticks(), msg.star())));
        r.playToClient(Auto.TYPE, Auto.STREAM_CODEC, (msg, ctx) -> ctx.enqueueWork(() -> dev.primordia.neoforge.client.DeepClient.auto(msg)));
        r.playToClient(Ships.TYPE, Ships.STREAM_CODEC, (msg, ctx) -> ctx.enqueueWork(() -> dev.primordia.neoforge.client.DeepClient.ships(msg.at())));
        r.playToClient(Pins.TYPE, Pins.STREAM_CODEC, (msg, ctx) -> ctx.enqueueWork(() -> dev.primordia.neoforge.client.DeepClient.pins(msg.pins())));
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(Primordia.MODID, path);
    }

    /** What is round the star you have come to, and the sky from there ({@link Deep#write}). Empty once you are out of the Deep. */
    public record System(CompoundTag system) implements CustomPacketPayload {
        public static final Type<System> TYPE = new Type<>(id("deep_system"));
        public static final StreamCodec<ByteBuf, System> STREAM_CODEC = ByteBufCodecs.COMPOUND_TAG.map(System::new, System::system);

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** The body the pilot picked on the map, by its id; "" for none. */
    public record Course(String body) implements CustomPacketPayload {
        public static final Type<Course> TYPE = new Type<>(id("deep_course"));
        public static final StreamCodec<ByteBuf, Course> STREAM_CODEC = ByteBufCodecs.stringUtf8(128).map(Course::new, Course::body);

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** The ship you are in is warping, for this many more ticks, to a star of this name; 0 when it stops. */
    public record Warp(int ticks, String star) implements CustomPacketPayload {
        public static final Type<Warp> TYPE = new Type<>(id("deep_warp"));
        public static final StreamCodec<ByteBuf, Warp> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Warp::ticks, ByteBufCodecs.stringUtf8(64), Warp::star, Warp::new);

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** The autopilot flies the ship you are in, to a body by its id ("" straight on), for about so many seconds more; or it doesn't. */
    public record Auto(boolean on, String body, int seconds) implements CustomPacketPayload {
        public static final Type<Auto> TYPE = new Type<>(id("deep_auto"));
        public static final StreamCodec<ByteBuf, Auto> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.BOOL, Auto::on, ByteBufCodecs.stringUtf8(128), Auto::body, ByteBufCodecs.VAR_INT, Auto::seconds, Auto::new);

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** Your own places on every planet's globe ({@link dev.primordia.neoforge.voyage.Pins#all}). */
    public record Pins(CompoundTag pins) implements CustomPacketPayload {
        public static final Type<Pins> TYPE = new Type<>(id("deep_pins"));
        public static final StreamCodec<ByteBuf, Pins> STREAM_CODEC = ByteBufCodecs.COMPOUND_TAG.map(Pins::new, Pins::pins);

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** The other ships flying in this system: x, y, z and what it is, four numbers each: 1 a friend's, 2 an empire's freighter, 3 one that raiders are after, 0 anyone else's. */
    public record Ships(int[] at) implements CustomPacketPayload {
        public static final Type<Ships> TYPE = new Type<>(id("deep_ships"));
        public static final StreamCodec<ByteBuf, Ships> STREAM_CODEC = new StreamCodec<>() {
            @Override
            public Ships decode(ByteBuf b) {
                int n = net.minecraft.network.VarInt.read(b);
                if (n < 0 || n > 4 * Deep.BLIPS) throw new io.netty.handler.codec.DecoderException("Too many ships: " + n);
                int[] at = new int[n];
                for (int i = 0; i < n; i++) at[i] = b.readInt();
                return new Ships(at);
            }

            @Override
            public void encode(ByteBuf b, Ships s) {
                net.minecraft.network.VarInt.write(b, s.at.length);
                for (int v : s.at) b.writeInt(v);
            }
        };

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }
}
