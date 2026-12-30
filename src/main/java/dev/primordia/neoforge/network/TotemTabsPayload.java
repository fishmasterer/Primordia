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
                               List<Hut> huts, String building, List<Rival> rivals, int won, int total, int kinTier, int nextKinDna,
                               boolean auto, Needs needs, List<Worker> workers, int boards, boolean jobsFirst, String camp)
        implements CustomPacketPayload {
    public static final Type<TotemTabsPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "totem_tabs"));
    public static final TotemTabsPayload EMPTY = new TotemTabsPayload(false, "work", "", 0, List.of(), List.of(), "", List.of(), 0, 0, 0, -1,
            false, Needs.NONE, List.of(), 0, false, "");

    /** The Jobs tab's top strip (job system redesign): days of food, materials and safety, and the need that is short. */
    public record Needs(float foodDays, float materials, float safety, String pulling, int hands) {
        public static final Needs NONE = new Needs(99, 1, 1, "", 0);
    }

    /**
     * One member for the Jobs and Members tabs: its job, its task or why it can't work ({@code dev.primordia.core.job.Reason}),
     * pinned or the best at its job, and its skill in each job in {@link #roles}' order (empty when it is away).
     */
    public record Worker(java.util.UUID id, String name, String job, boolean kin, float health, float maxHealth, String task,
                         String reason, boolean pinned, boolean best, List<Float> skills, boolean here, String weapon) {}

    /**
     * A role row: whether it is open yet (else {@code hint} says how), the target count, how many hold it, and its
     * mastery rank with the DNA for the next one (-1 at the top), what it brought in today ({@code JobToday}), and the
     * weapon the chief picked for it ("" for a job that takes none, or a tribe with no weapons).
     */
    public record Role(String role, boolean unlocked, String hint, int target, int count, int mastery, int nextMasteryDna,
                       String icon, boolean locked, int today, String weapon) {}

    /**
     * A hut card: built of limit, the food it costs now, with the wood and stone put towards it, what the stores still lack for the first style, why it can't be
     * planned now, and its styles.
     */
    public record Hut(String hut, String title, String effect, int built, int limit, int food, int helped, String missing, String refusal,
                      List<Style> styles) {}

    /** A hut style: its name, what the stores lack for it, and its full material list. */
    public record Style(String name, String missing, List<Mat> mats) {}

    /** One material: the item id, how many the Totem's stores hold and how many the hut takes. */
    public record Mat(String item, int have, int need) {}

    /**
     * A rival row; {@code route} is empty before any route is started, {@code hidden} until it is found out, and
     * {@code prize} is what it hands over when won, empty for a won one or a player's tribe.
     * {@code where} is its camp in words from where you stand ("(120, 64, -40), 85 blocks north-east").
     */
    public record Rival(String name, int colour, String mood, String route, int progress, int target, boolean won,
                        int members, String trait, String hidden, String where, String bonds, int meter, String prize, String acts) {
        /** A rival with no buttons: {@code acts} is a player tribe's card buttons, comma-separated ("friend,challenge"). */
        public Rival(String name, int colour, String mood, String route, int progress, int target, boolean won,
                     int members, String trait, String hidden, String where, String bonds, int meter, String prize) {
            this(name, colour, mood, route, progress, target, won, members, trait, hidden, where, bonds, meter, prize, "");
        }
    }

    public static final StreamCodec<FriendlyByteBuf, TotemTabsPayload> STREAM_CODEC = StreamCodec.of(TotemTabsPayload::write, TotemTabsPayload::read);

    static void write(FriendlyByteBuf b, TotemTabsPayload m) {
        b.writeBoolean(m.command);
        b.writeUtf(m.order);
        b.writeUtf(m.orderHint);
        b.writeVarInt(m.idle);
        list(b, m.roles, r -> {
            b.writeUtf(r.role); b.writeBoolean(r.unlocked); b.writeUtf(r.hint); b.writeVarInt(r.target); b.writeVarInt(r.count);
            b.writeVarInt(r.mastery); b.writeVarInt(r.nextMasteryDna + 1); b.writeUtf(r.icon); b.writeBoolean(r.locked); b.writeVarInt(r.today); b.writeUtf(r.weapon);
        });
        list(b, m.huts, h -> {
            b.writeUtf(h.hut); b.writeUtf(h.title); b.writeUtf(h.effect); b.writeVarInt(h.built); b.writeVarInt(h.limit);
            b.writeVarInt(h.food); b.writeVarInt(h.helped); b.writeUtf(h.missing); b.writeUtf(h.refusal);
            list(b, h.styles, st -> {
                b.writeUtf(st.name); b.writeUtf(st.missing);
                list(b, st.mats, x -> { b.writeUtf(x.item); b.writeVarInt(x.have); b.writeVarInt(x.need); });
            });
        });
        b.writeUtf(m.building);
        list(b, m.rivals, r -> {
            b.writeUtf(r.name); b.writeInt(r.colour); b.writeUtf(r.mood); b.writeUtf(r.route); b.writeVarInt(r.progress);
            b.writeVarInt(r.target); b.writeBoolean(r.won); b.writeVarInt(r.members); b.writeUtf(r.trait); b.writeUtf(r.hidden); b.writeUtf(r.where); b.writeUtf(r.bonds); b.writeInt(r.meter); b.writeUtf(r.prize); b.writeUtf(r.acts);
        });
        b.writeVarInt(m.won);
        b.writeVarInt(m.total);
        b.writeVarInt(m.kinTier);
        b.writeVarInt(m.nextKinDna + 1);
        b.writeBoolean(m.auto);
        b.writeFloat(m.needs.foodDays()); b.writeFloat(m.needs.materials()); b.writeFloat(m.needs.safety());
        b.writeUtf(m.needs.pulling()); b.writeVarInt(m.needs.hands());
        list(b, m.workers, w -> {
            b.writeUUID(w.id); b.writeUtf(w.name); b.writeUtf(w.job); b.writeBoolean(w.kin); b.writeFloat(w.health); b.writeFloat(w.maxHealth);
            b.writeUtf(w.task); b.writeUtf(w.reason); b.writeBoolean(w.pinned); b.writeBoolean(w.best);
            list(b, w.skills, b::writeFloat);
            b.writeBoolean(w.here);
            b.writeUtf(w.weapon);
        });
        b.writeVarInt(m.boards);
        b.writeBoolean(m.jobsFirst);
        b.writeUtf(m.camp);
    }

    static TotemTabsPayload read(FriendlyByteBuf b) {
        boolean command = b.readBoolean();
        String order = b.readUtf(), hint = b.readUtf();
        int idle = b.readVarInt();
        List<Role> roles = list(b, x -> new Role(b.readUtf(), b.readBoolean(), b.readUtf(), b.readVarInt(), b.readVarInt(), b.readVarInt(), b.readVarInt() - 1,
                b.readUtf(), b.readBoolean(), b.readVarInt(), b.readUtf()));
        List<Hut> huts = list(b, x -> new Hut(b.readUtf(), b.readUtf(), b.readUtf(), b.readVarInt(), b.readVarInt(), b.readVarInt(), b.readVarInt(),
                b.readUtf(), b.readUtf(), list(b, y -> new Style(b.readUtf(), b.readUtf(),
                        list(b, z -> new Mat(b.readUtf(), b.readVarInt(), b.readVarInt()))))));
        String building = b.readUtf();
        List<Rival> rivals = list(b, x -> new Rival(b.readUtf(), b.readInt(), b.readUtf(), b.readUtf(), b.readVarInt(), b.readVarInt(),
                b.readBoolean(), b.readVarInt(), b.readUtf(), b.readUtf(), b.readUtf(), b.readUtf(), b.readInt(), b.readUtf(), b.readUtf()));
        int won = b.readVarInt(), total = b.readVarInt(), kinTier = b.readVarInt(), nextKin = b.readVarInt() - 1;
        boolean auto = b.readBoolean();
        Needs needs = new Needs(b.readFloat(), b.readFloat(), b.readFloat(), b.readUtf(), b.readVarInt());
        List<Worker> workers = list(b, x -> new Worker(b.readUUID(), b.readUtf(), b.readUtf(), b.readBoolean(), b.readFloat(), b.readFloat(),
                b.readUtf(), b.readUtf(), b.readBoolean(), b.readBoolean(), list(b, y -> b.readFloat()), b.readBoolean(), b.readUtf()));
        int boards = b.readVarInt();
        boolean jobsFirst = b.readBoolean();
        String camp = b.readUtf();
        return new TotemTabsPayload(command, order, hint, idle, roles, huts, building, rivals, won, total, kinTier, nextKin, auto, needs, workers, boards, jobsFirst, camp);
    }

    private static <T> void list(FriendlyByteBuf b, List<T> items, java.util.function.Consumer<T> w) {
        b.writeVarInt(items.size());
        items.forEach(w);
    }

    private static <T> List<T> list(FriendlyByteBuf b, Function<Void, T> r) {
        int n = Math.min(b.readVarInt(), 1024);
        List<T> out = new ArrayList<>(n);
        for (int i = 0; i < n; i++) out.add(r.apply(null));
        return out;
    }

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
