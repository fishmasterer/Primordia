package dev.primordia.neoforge.network;

import dev.primordia.neoforge.Primordia;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.network.protocol.game.ClientboundSetEntityDataPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

import java.util.List;

/**
 * Server → client: dead or knocked-out troops that now lie on a battlefield, and those that no longer do. Each is sent once: it never
 * moves or changes. Its design goes ahead of it by key ({@code GenomeSync}).
 */
public record BattleBodiesPayload(List<Body> lie, List<Integer> gone) implements CustomPacketPayload {
    public static final Type<BattleBodiesPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "battle_bodies"));

    /**
     * One body, and all its looks depend on.
     *
     * @param looks what the creature it was had told clients of itself, with the entity id it had
     * @param worn  what it wore and held, by equipment slot
     */
    public record Body(double x, double y, double z, float yaw, float scale, ClientboundSetEntityDataPacket looks, List<ItemStack> worn) {
        public int id() { return looks.id(); }

        static final StreamCodec<RegistryFriendlyByteBuf, Body> STREAM_CODEC = new StreamCodec<>() {
            @Override
            public Body decode(RegistryFriendlyByteBuf b) {
                return new Body(b.readDouble(), b.readDouble(), b.readDouble(), b.readFloat(), b.readFloat(),
                        ClientboundSetEntityDataPacket.STREAM_CODEC.decode(b), ItemStack.OPTIONAL_LIST_STREAM_CODEC.decode(b));
            }

            @Override
            public void encode(RegistryFriendlyByteBuf b, Body body) {
                b.writeDouble(body.x).writeDouble(body.y).writeDouble(body.z).writeFloat(body.yaw).writeFloat(body.scale);
                ClientboundSetEntityDataPacket.STREAM_CODEC.encode(b, body.looks);
                ItemStack.OPTIONAL_LIST_STREAM_CODEC.encode(b, body.worn);
            }
        };
    }

    public static final StreamCodec<RegistryFriendlyByteBuf, BattleBodiesPayload> STREAM_CODEC = StreamCodec.composite(
            Body.STREAM_CODEC.apply(ByteBufCodecs.list()), BattleBodiesPayload::lie,
            ByteBufCodecs.VAR_INT.apply(ByteBufCodecs.list()), BattleBodiesPayload::gone,
            BattleBodiesPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
