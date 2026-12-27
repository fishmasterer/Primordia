package dev.primordia.neoforge.network;

import dev.primordia.neoforge.Primordia;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Server → client, when it changes (checked every two seconds): every tribe in the player's dimension, and every rival's
 * camp near them, as its Totem, land, colours, which tint hut paint and Totems, and name, which its Totem bears; and the huts the player's own tribe is building, whose ghost
 * stays up over the site until they are done.
 */
public record TribeViewPayload(List<Look> looks, List<Site> sites) implements CustomPacketPayload {
    public static final Type<TribeViewPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "tribe_view"));
    public static final int MAX = 64;

    /**
     * A tribe: its Totem, how far its land reaches (blocks, flat), its species' base and accent colours, and the
     * colours of the rival tribes it has won, which paint the carvings on its Totem, and its name.
     */
    public record Look(UUID tribe, BlockPos totem, int reach, int base, int accent, List<Integer> trophies, String name) {
        public Look {
            trophies = trophies == null ? List.of() : List.copyOf(trophies);
        }
    }

    /** At most this many rival carvings are sent for one Totem. */
    public static final int MAX_TROPHIES = 8;

    /** A hut being built: blueprint, origin, orientation, blocks placed of all, and the item it is stopped for. */
    public record Site(String blueprint, BlockPos origin, int turns, int placed, int total, String waitingFor) {}

    public static final StreamCodec<FriendlyByteBuf, TribeViewPayload> STREAM_CODEC = StreamCodec.of((b, m) -> {
        b.writeVarInt(m.looks.size());
        for (Look l : m.looks) {
            UUIDUtil.STREAM_CODEC.encode(b, l.tribe);
            b.writeBlockPos(l.totem);
            b.writeVarInt(l.reach);
            b.writeInt(l.base);
            b.writeInt(l.accent);
            b.writeVarInt(Math.min(l.trophies.size(), MAX_TROPHIES));
            for (int i = 0; i < Math.min(l.trophies.size(), MAX_TROPHIES); i++) b.writeInt(l.trophies.get(i));
            b.writeUtf(l.name);
        }
        b.writeVarInt(m.sites.size());
        for (Site s : m.sites) {
            b.writeUtf(s.blueprint);
            b.writeBlockPos(s.origin);
            b.writeVarInt(s.turns);
            b.writeVarInt(s.placed);
            b.writeVarInt(s.total);
            b.writeUtf(s.waitingFor);
        }
    }, b -> {
        int n = Math.min(b.readVarInt(), MAX);
        List<Look> looks = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            UUID tribe = UUIDUtil.STREAM_CODEC.decode(b);
            BlockPos totem = b.readBlockPos();
            int reach = b.readVarInt(), base = b.readInt(), accent = b.readInt();
            int won = Math.min(b.readVarInt(), MAX_TROPHIES);
            List<Integer> trophies = new ArrayList<>(won);
            for (int t = 0; t < won; t++) trophies.add(b.readInt());
            looks.add(new Look(tribe, totem, reach, base, accent, trophies, b.readUtf()));
        }
        int k = Math.min(b.readVarInt(), MAX);
        List<Site> sites = new ArrayList<>(k);
        for (int i = 0; i < k; i++) sites.add(new Site(b.readUtf(), b.readBlockPos(), b.readVarInt(), b.readVarInt(), b.readVarInt(), b.readUtf()));
        return new TribeViewPayload(looks, sites);
    });

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
