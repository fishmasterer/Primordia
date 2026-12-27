package dev.primordia.neoforge.network;

import dev.primordia.neoforge.Primordia;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.List;

/**
 * Server → client, just before the Totem's screen opens or is refreshed: where things are in the camp, for the view that moves through it.
 *
 * @param fire   the fire the tribe sits round, or the Totem itself where there is none
 * @param huts   the huts that stand
 * @param rivals the rivals of {@link TotemTabsPayload#rivals}, in the same order; a player's tribe has no body here
 * @param joining before founding, the ids of the creatures nearby that would join
 */
public record CampScenePayload(BlockPos fire, List<Hut> huts, List<Rival> rivals, List<Integer> joining) implements CustomPacketPayload {
    public static final Type<CampScenePayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "camp_scene"));
    public static final CampScenePayload EMPTY = new CampScenePayload(BlockPos.ZERO, List.of(), List.of(), List.of());
    private static final int MAX = 64;

    /** A hut that stands: its kind's id, and the middle of its top. */
    public record Hut(String kind, BlockPos top) {}

    /**
     * A rival's body and its camp.
     *
     * @param body the design's key, sent ahead by {@code GenomeSync}; 0 for none
     * @param dim  the dimension its camp is in
     */
    public record Rival(long body, String dim, BlockPos camp) {}

    public static final StreamCodec<FriendlyByteBuf, CampScenePayload> STREAM_CODEC = StreamCodec.of((b, m) -> {
        b.writeBlockPos(m.fire);
        b.writeVarInt(m.huts.size());
        for (Hut h : m.huts) {
            b.writeUtf(h.kind);
            b.writeBlockPos(h.top);
        }
        b.writeVarInt(m.rivals.size());
        for (Rival r : m.rivals) {
            b.writeLong(r.body);
            b.writeUtf(r.dim);
            b.writeBlockPos(r.camp);
        }
        b.writeVarInt(m.joining.size());
        for (int id : m.joining) b.writeVarInt(id);
    }, b -> {
        BlockPos fire = b.readBlockPos();
        List<Hut> huts = new ArrayList<>();
        for (int i = b.readVarInt(); i > 0; i--) huts.add(new Hut(b.readUtf(), b.readBlockPos()));
        List<Rival> rivals = new ArrayList<>();
        for (int i = b.readVarInt(); i > 0; i--) rivals.add(new Rival(b.readLong(), b.readUtf(), b.readBlockPos()));
        List<Integer> joining = new ArrayList<>();
        for (int i = b.readVarInt(); i > 0; i--) joining.add(b.readVarInt());
        return new CampScenePayload(fire, huts, rivals, joining);
    });

    /** No more than the client reads. */
    public CampScenePayload {
        huts = List.copyOf(huts.subList(0, Math.min(MAX, huts.size())));
        rivals = List.copyOf(rivals.subList(0, Math.min(MAX, rivals.size())));
        joining = List.copyOf(joining.subList(0, Math.min(MAX, joining.size())));
    }

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
