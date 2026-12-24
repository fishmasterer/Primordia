package dev.primordia.neoforge.network;

import dev.primordia.core.civ.road.ShapeRules;
import dev.primordia.neoforge.Primordia;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * Server → client: the site this player's Shaper's Stake has marked and the work picked for it, for the see-through
 * picture of what will change ({@code client.SculptGhost}).
 *
 * @param corners how many corners are marked, 0 to 2
 */
public record ShapeSitePayload(int corners, ShapeRules.Site site, int choice) implements CustomPacketPayload {
    public static final Type<ShapeSitePayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "shape_site"));
    private static final StreamCodec<ByteBuf, ShapeRules.Site> SITE = StreamCodec.composite(
            ByteBufCodecs.INT, ShapeRules.Site::x0, ByteBufCodecs.INT, ShapeRules.Site::z0,
            ByteBufCodecs.INT, ShapeRules.Site::x1, ByteBufCodecs.INT, ShapeRules.Site::z1,
            ByteBufCodecs.INT, ShapeRules.Site::y, ShapeRules.Site::new);
    public static final StreamCodec<ByteBuf, ShapeSitePayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, ShapeSitePayload::corners, SITE, ShapeSitePayload::site,
            ByteBufCodecs.VAR_INT, ShapeSitePayload::choice, ShapeSitePayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
