package dev.primordia.neoforge.network;

import dev.primordia.core.journal.JournalExtras;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.data.Journals;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * Client → server: something the player did to their own book. {@link #READ}: they looked at an entry, so its
 * new-dot goes. {@link #NOTE}: they wrote (or cleared) their note on an entry. {@link #PIN}: they pinned or unpinned
 * it. The server keeps it in the journal and sends nothing back: the screen already shows the change.
 */
public record JournalMarkPayload(int action, String key, String text) implements CustomPacketPayload {
    public static final int READ = 0, NOTE = 1, PIN = 2;

    /** The longest entry key the server takes. */
    static final int KEY_MAX = 128;

    public static final Type<JournalMarkPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "journal_mark"));
    public static final StreamCodec<FriendlyByteBuf, JournalMarkPayload> STREAM_CODEC = StreamCodec.of(
            (buf, msg) -> {
                buf.writeVarInt(msg.action());
                buf.writeUtf(msg.key(), KEY_MAX);
                buf.writeUtf(msg.text(), JournalExtras.NOTE_MAX * 2);
            },
            buf -> new JournalMarkPayload(buf.readVarInt(), buf.readUtf(KEY_MAX), buf.readUtf(JournalExtras.NOTE_MAX * 2)));

    public static JournalMarkPayload read(String key) { return new JournalMarkPayload(READ, key, ""); }

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }

    public static void handle(JournalMarkPayload msg, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            if (ctx.player() instanceof ServerPlayer p) apply(p, msg);
        });
    }

    /** Applies a mark to the player's journal. Notes and pins only go on entries the journal holds. */
    public static void apply(ServerPlayer p, JournalMarkPayload msg) {
        String key = msg.key();
        Journals.update(p, j -> {
            JournalExtras x = j.extras();
            return j.withExtras(switch (msg.action()) {
                case READ -> x.read(key);
                case NOTE -> known(j, key) ? x.withNote(key, msg.text()) : x;
                case PIN -> known(j, key) || x.pinned(key) ? x.togglePin(key) : x;
                default -> x;
            });
        });
    }

    /** Whether a key names a species the player has met or a part they have found. */
    static boolean known(dev.primordia.core.journal.Journal j, String key) {
        if (key.startsWith("species:")) return j.hasMet(key.substring("species:".length()));
        if (key.startsWith("part:")) return p(key);
        return false;
    }

    private static boolean p(String key) {
        return dev.primordia.neoforge.data.PartDataLoader.INSTANCE.get(key.substring("part:".length())).isPresent();
    }
}
