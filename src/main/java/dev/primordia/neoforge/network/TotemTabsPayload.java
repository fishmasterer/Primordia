package dev.primordia.neoforge.network;

import dev.primordia.neoforge.Primordia;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

/**
 * Server → client with a founded Totem's screen: what the Roles, Huts and Rivals tabs show, as plain values. Sent just
 * before {@link OpenTotemPayload}, which opens the screen.
 */
public record TotemTabsPayload(boolean command, String order, String orderHint, int idle, List<Role> roles,
                               List<Hut> huts, String building, List<Rival> rivals, int won, int total, int kinTier, int nextKinDna)
        implements CustomPacketPayload {
    public static final Type<TotemTabsPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "totem_tabs"));
    public static final TotemTabsPayload EMPTY = new TotemTabsPayload(false, "work", "", 0, List.of(), List.of(), "", List.of(), 0, 0, 0, -1);

    /**
     * A role row: whether it is open yet (else {@code hint} says how), the target count, how many hold it, and its
     * mastery rank with the DNA for the next one (-1 at the top).
     */
    public record Role(String role, boolean unlocked, String hint, int target, int count, int mastery, int nextMasteryDna) {}

    /**
     * A hut card: built of limit, the food it costs, what the stores still lack for the first style, why it can't be
     * planned now, and its styles.
     */
    public record Hut(String hut, String title, String effect, int built, int limit, int food, String missing, String refusal,
                      List<Style> styles) {}

    /** A hut style: its name, what the stores lack for it, and its full material list. */
    public record Style(String name, String missing, List<Mat> mats) {}

    /** One material: the item id, how many the Totem's stores hold and how many the hut takes. */
    public record Mat(String item, int have, int need) {}

    /**
     * A rival row; {@code route} is empty before any route is started, {@code hidden} until it is found out, and
     * {@code where} is its camp in words from where you stand ("(120, 64, -40), 85 blocks north-east").
     */
    public record Rival(String name, int colour, String mood, String route, int progress, int target, boolean won,
                        int members, String trait, String hidden, String where, String bonds, int meter) {}

    public static final StreamCodec<FriendlyByteBuf, TotemTabsPayload> STREAM_CODEC = StreamCodec.of(TotemTabsPayload::write, TotemTabsPayload::read);

    static void write(FriendlyByteBuf b, TotemTabsPayload m) {
        b.writeBoolean(m.command);
        b.writeUtf(m.order);
        b.writeUtf(m.orderHint);
        b.writeVarInt(m.idle);
        list(b, m.roles, r -> {
            b.writeUtf(r.role); b.writeBoolean(r.unlocked); b.writeUtf(r.hint); b.writeVarInt(r.target); b.writeVarInt(r.count);
            b.writeVarInt(r.mastery); b.writeVarInt(r.nextMasteryDna + 1);
        });
        list(b, m.huts, h -> {
            b.writeUtf(h.hut); b.writeUtf(h.title); b.writeUtf(h.effect); b.writeVarInt(h.built); b.writeVarInt(h.limit);
            b.writeVarInt(h.food); b.writeUtf(h.missing); b.writeUtf(h.refusal);
            list(b, h.styles, st -> {
                b.writeUtf(st.name); b.writeUtf(st.missing);
                list(b, st.mats, x -> { b.writeUtf(x.item); b.writeVarInt(x.have); b.writeVarInt(x.need); });
            });
        });
        b.writeUtf(m.building);
        list(b, m.rivals, r -> {
            b.writeUtf(r.name); b.writeInt(r.colour); b.writeUtf(r.mood); b.writeUtf(r.route); b.writeVarInt(r.progress);
            b.writeVarInt(r.target); b.writeBoolean(r.won); b.writeVarInt(r.members); b.writeUtf(r.trait); b.writeUtf(r.hidden); b.writeUtf(r.where); b.writeUtf(r.bonds); b.writeInt(r.meter);
        });
        b.writeVarInt(m.won);
        b.writeVarInt(m.total);
        b.writeVarInt(m.kinTier);
        b.writeVarInt(m.nextKinDna + 1);
    }

    static TotemTabsPayload read(FriendlyByteBuf b) {
        boolean command = b.readBoolean();
        String order = b.readUtf(), hint = b.readUtf();
        int idle = b.readVarInt();
        List<Role> roles = list(b, x -> new Role(b.readUtf(), b.readBoolean(), b.readUtf(), b.readVarInt(), b.readVarInt(), b.readVarInt(), b.readVarInt() - 1));
        List<Hut> huts = list(b, x -> new Hut(b.readUtf(), b.readUtf(), b.readUtf(), b.readVarInt(), b.readVarInt(), b.readVarInt(),
                b.readUtf(), b.readUtf(), list(b, y -> new Style(b.readUtf(), b.readUtf(),
                        list(b, z -> new Mat(b.readUtf(), b.readVarInt(), b.readVarInt()))))));
        String building = b.readUtf();
        List<Rival> rivals = list(b, x -> new Rival(b.readUtf(), b.readInt(), b.readUtf(), b.readUtf(), b.readVarInt(), b.readVarInt(),
                b.readBoolean(), b.readVarInt(), b.readUtf(), b.readUtf(), b.readUtf(), b.readUtf(), b.readInt()));
        int won = b.readVarInt(), total = b.readVarInt(), kinTier = b.readVarInt();
        return new TotemTabsPayload(command, order, hint, idle, roles, huts, building, rivals, won, total, kinTier, b.readVarInt() - 1);
    }

    private static <T> void list(FriendlyByteBuf b, List<T> items, java.util.function.Consumer<T> w) {
        b.writeVarInt(items.size());
        items.forEach(w);
    }

    private static <T> List<T> list(FriendlyByteBuf b, Function<Void, T> r) {
        int n = Math.min(b.readVarInt(), 32);
        List<T> out = new ArrayList<>(n);
        for (int i = 0; i < n; i++) out.add(r.apply(null));
        return out;
    }

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
