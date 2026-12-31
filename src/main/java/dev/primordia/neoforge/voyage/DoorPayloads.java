package dev.primordia.neoforge.voyage;

import dev.primordia.core.voyage.ShipDoor;
import dev.primordia.neoforge.Primordia;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** What goes between server and client for a ship's doorway that is seen and walked through ({@link Doorways}). */
public final class DoorPayloads {
    private DoorPayloads() {}

    private static <T extends CustomPacketPayload> CustomPacketPayload.Type<T> named(String name) {
        return new CustomPacketPayload.Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, name));
    }

    private static void frame(FriendlyByteBuf b, ShipDoor.Frame f) {
        b.writeDouble(f.x()).writeDouble(f.y()).writeDouble(f.z());
        b.writeFloat((float) f.ox()).writeFloat((float) f.oz());
    }

    private static ShipDoor.Frame frame(FriendlyByteBuf b) {
        double x = b.readDouble(), y = b.readDouble(), z = b.readDouble();
        // Sent as floats and made a length of one again, or a hair's turn would add up over the doorway.
        double ox = b.readFloat(), oz = b.readFloat(), len = Math.max(1e-6, Math.sqrt(ox * ox + oz * oz));
        return new ShipDoor.Frame(x, y, z, ox / len, oz / len);
    }

    /**
     * Server → client, to whoever is in a ship's rooms: where its door is and whether it stands open. A door that is shut has
     * {@code state} say why ({@link ShipDoor.State}, by its place).
     *
     * @param hatch where their docking hatch leads now: {@link #SHUT}, {@link #SHIP} or {@link #STATION}
     */
    public record Here(ShipDoor.Frame door, int state, int hatch) implements CustomPacketPayload {
        public static final int SHUT = 0, SHIP = 1, STATION = 2;
        public static final Type<Here> TYPE = named("ship_door_here");
        public static final StreamCodec<FriendlyByteBuf, Here> STREAM_CODEC = StreamCodec.of((b, m) -> {
            frame(b, m.door);
            b.writeByte(m.state);
            b.writeByte(m.hatch);
        }, b -> new Here(frame(b), b.readByte(), b.readByte()));

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /**
     * Server → client: you are near an open doorway, and this is what lies behind it. Everything sent for it after this carries
     * {@code view}; anything with another number is from a doorway that has shut since.
     *
     * @param inside   whether you are in the ship's rooms, looking out
     * @param here     the doorway where you are, and {@code there} where it leads
     * @param far      the world it leads to, its kind, and the seed its biomes are blended by
     * @param ship     the ship's entity where it stands
     * @param fade     whether to go through as doors always did, with the screen dark, and be sent nothing to look at
     * @param hereOpen what stands open on this side, by {@link Doorways#DOOR} and the like, and {@code farOpen} on the other
     */
    public record View(int view, boolean inside, ShipDoor.Frame here, ShipDoor.Frame there, ResourceLocation far, ResourceLocation kind, long seed, int ship, boolean fade, int hereOpen, int farOpen) implements CustomPacketPayload {
        public static final Type<View> TYPE = named("ship_door_view");
        public static final StreamCodec<FriendlyByteBuf, View> STREAM_CODEC = StreamCodec.of((b, m) -> {
            b.writeVarInt(m.view);
            b.writeBoolean(m.inside);
            frame(b, m.here);
            frame(b, m.there);
            b.writeResourceLocation(m.far);
            b.writeResourceLocation(m.kind);
            b.writeLong(m.seed);
            b.writeVarInt(m.ship);
            b.writeBoolean(m.fade);
            b.writeByte(m.hereOpen).writeByte(m.farOpen);
        }, b -> new View(b.readVarInt(), b.readBoolean(), frame(b), frame(b), b.readResourceLocation(), b.readResourceLocation(), b.readLong(), b.readVarInt(), b.readBoolean(), b.readByte(), b.readByte()));

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** Server → client: that doorway is shut, or you have left it behind. */
    public record Shut(int view) implements CustomPacketPayload {
        public static final Type<Shut> TYPE = named("ship_door_shut");
        public static final StreamCodec<FriendlyByteBuf, Shut> STREAM_CODEC = StreamCodec.of((b, m) -> b.writeVarInt(m.view), b -> new Shut(b.readVarInt()));

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** Server → client: the doorway you walked into won't take you through. */
    public record Stay(int view) implements CustomPacketPayload {
        public static final Type<Stay> TYPE = named("ship_door_stay");
        public static final StreamCodec<FriendlyByteBuf, Stay> STREAM_CODEC = StreamCodec.of((b, m) -> b.writeVarInt(m.view), b -> new Stay(b.readVarInt()));

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /**
     * Server → client: one of the game's own packets about the far side, as its own codec wrote it, to be read into the far side's
     * copy on the client and never into the world they are in.
     */
    public record Far(int view, int kind, byte[] data) implements CustomPacketPayload {
        public static final int CHUNK = 0, BLOCKS = 1, LIGHT = 2, BLOCK_ENTITY = 3;
        /** A chunk larger than this is not sent: the far land's own model stands there instead. */
        public static final int MOST = 900_000;
        public static final Type<Far> TYPE = named("ship_door_far");
        public static final StreamCodec<FriendlyByteBuf, Far> STREAM_CODEC = StreamCodec.of((b, m) -> {
            b.writeVarInt(m.view);
            b.writeByte(m.kind);
            b.writeByteArray(m.data);
        }, b -> new Far(b.readVarInt(), b.readByte(), b.readByteArray(MOST + 1024)));

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /**
     * One body on the far side.
     *
     * @param kind  its entity type, by its number in the registry
     * @param name  a player's name, else ""
     * @param data  its synched data as the game's own packet has it, or empty for no change
     * @param worn  what it wears and holds, likewise
     */
    public record Body(int id, UUID uuid, int kind, String name, double x, double y, double z, float yaw, float pitch, float head, boolean ground, byte[] data, byte[] worn) {
        static void write(FriendlyByteBuf b, Body m) {
            b.writeVarInt(m.id);
            b.writeUUID(m.uuid);
            b.writeVarInt(m.kind);
            b.writeUtf(m.name, 64);
            b.writeDouble(m.x).writeDouble(m.y).writeDouble(m.z);
            b.writeFloat(m.yaw).writeFloat(m.pitch).writeFloat(m.head);
            b.writeBoolean(m.ground);
            b.writeByteArray(m.data);
            b.writeByteArray(m.worn);
        }

        static Body read(FriendlyByteBuf b) {
            return new Body(b.readVarInt(), b.readUUID(), b.readVarInt(), b.readUtf(64), b.readDouble(), b.readDouble(), b.readDouble(), b.readFloat(), b.readFloat(), b.readFloat(),
                    b.readBoolean(), b.readByteArray(1 << 18), b.readByteArray(1 << 16));
        }
    }

    /** Server → client: everybody that can be seen on the far side just now. Whoever is not among them is gone from there. */
    public record Bodies(int view, List<Body> all) implements CustomPacketPayload {
        public static final Type<Bodies> TYPE = named("ship_door_bodies");
        public static final StreamCodec<FriendlyByteBuf, Bodies> STREAM_CODEC = StreamCodec.of((b, m) -> {
            b.writeVarInt(m.view);
            b.writeVarInt(m.all.size());
            for (Body one : m.all) Body.write(b, one);
        }, b -> {
            int view = b.readVarInt(), n = Math.min(b.readVarInt(), 64);
            List<Body> all = new ArrayList<>(n);
            for (int i = 0; i < n; i++) all.add(Body.read(b));
            return new Bodies(view, all);
        });

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /**
     * Server → client: you have walked through, and the change of world that follows is this step and no other. Only for that one
     * does the client keep what it saw through the doorway and go without a loading screen.
     */
    public record Go(int step, int view, ResourceLocation to) implements CustomPacketPayload {
        public static final Type<Go> TYPE = named("ship_door_go");
        public static final StreamCodec<FriendlyByteBuf, Go> STREAM_CODEC = StreamCodec.of((b, m) -> {
            b.writeVarInt(m.step);
            b.writeVarInt(m.view);
            b.writeResourceLocation(m.to);
        }, b -> new Go(b.readVarInt(), b.readVarInt(), b.readResourceLocation()));

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /**
     * Client → server: how I want doorways.
     *
     * @param see    whether to be sent the far side at all; without, a doorway is walked into with the screen dark
     * @param chunks how many chunks each way to be sent of the land outside
     * @param bodies whether to be sent who is over there
     */
    public record Ask(boolean see, int chunks, boolean bodies) implements CustomPacketPayload {
        public static final Type<Ask> TYPE = named("ship_door_ask");
        public static final StreamCodec<FriendlyByteBuf, Ask> STREAM_CODEC = StreamCodec.of((b, m) -> {
            b.writeBoolean(m.see);
            b.writeByte(m.chunks);
            b.writeBoolean(m.bodies);
        }, b -> new Ask(b.readBoolean(), b.readByte(), b.readBoolean()));

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** Client → server: so many chunks of that view have arrived and are read; send on. */
    public record Got(int view, int chunks) implements CustomPacketPayload {
        public static final Type<Got> TYPE = named("ship_door_got");
        public static final StreamCodec<FriendlyByteBuf, Got> STREAM_CODEC = StreamCodec.of((b, m) -> {
            b.writeVarInt(m.view);
            b.writeVarInt(m.chunks);
        }, b -> new Got(b.readVarInt(), b.readVarInt()));

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** Client → server: sell this hulk, which was taken by boarding. */
    public record Sell(int hulk) implements CustomPacketPayload {
        public static final Type<Sell> TYPE = named("ship_sell_prize");
        public static final StreamCodec<FriendlyByteBuf, Sell> STREAM_CODEC = StreamCodec.of((b, m) -> b.writeVarInt(m.hulk), b -> new Sell(b.readVarInt()));

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }
}
