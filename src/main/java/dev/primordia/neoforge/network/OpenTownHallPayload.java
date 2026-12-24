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
 * Server → client: open the Town Hall at {@code pos}. Before founding it carries what "Found a town" shows (what comes
 * with you, the style, the checklist); after, the town's summary. {@code refusal} is why the town can't be founded now,
 * as one line, or "" if it can.
 *
 * @param citizens  members who become citizens (before), or citizens now (after)
 * @param huts      finished huts that stay (before founding)
 * @param claimFrom chunks per side of the tribe's land, and {@code claimTo} of the town's
 * @param goods     after founding: food, materials and money (as credits) with today's intake against its cap
 * @param checks    before founding the "Ready to found" lines; after, the next level's bell cost, met or not
 * @param offers    after founding: offers from saved tribes waiting to be answered
 * @param level     town level; {@code size} its city size, {@code nextSize} the next one ("" at the top) and
 *                  {@code growth} what that size still needs
 * @param mood      after founding: how its citizens feel and why, or {@link Mood#NONE} with moods off
 * @param look      after founding: the town's look and colour ({@link dev.primordia.core.civ.TownDress.Choice#write}), and {@code paints}
 *                  whether this player may change them
 */
public record OpenTownHallPayload(BlockPos pos, boolean founded, String name, String refusal, String style, String perk,
                                  int citizens, int huts, int claimFrom, int claimTo, List<Check> checks, long foundedDay,
                                  List<Good> goods, int level, String size, String nextSize, List<Check> growth, String city,
                                  List<Held> held, int offers, Mood mood, String look, boolean paints, List<String> needs)
        implements CustomPacketPayload {
    /**
     * Without the Town page's "Needs you" list. {@code needs} (Town Hall design, step 3) holds one line a fix:
     * "page|lang key|argument", the page being the {@code HallDoors} page that fixes it.
     */
    public OpenTownHallPayload(BlockPos pos, boolean founded, String name, String refusal, String style, String perk, int citizens, int huts,
                               int claimFrom, int claimTo, List<Check> checks, long foundedDay, List<Good> goods, int level, String size,
                               String nextSize, List<Check> growth, String city, List<Held> held, int offers, Mood mood, String look, boolean paints) {
        this(pos, founded, name, refusal, style, perk, citizens, huts, claimFrom, claimTo, checks, foundedDay, goods, level, size, nextSize,
                growth, city, held, offers, mood, look, paints, List.of());
    }

    public OpenTownHallPayload(BlockPos pos, boolean founded, String name, String refusal, String style, String perk, int citizens, int huts,
                               int claimFrom, int claimTo, List<Check> checks, long foundedDay, List<Good> goods, int level, String size,
                               String nextSize, List<Check> growth, String city, List<Held> held, int offers) {
        this(pos, founded, name, refusal, style, perk, citizens, huts, claimFrom, claimTo, checks, foundedDay, goods, level, size, nextSize,
                growth, city, held, offers, Mood.NONE, "", false);
    }

    public static final Type<OpenTownHallPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "open_town_hall"));

    /** One "Ready to found" line and whether it is met. */
    public record Check(String label, boolean met) {}

    /** One stockpile good: how much the town holds, how much came in today, and today's cap. */
    public record Good(String id, long amount, int today, int cap) {}

    /** One city the town holds, for the ledger: what it is, how loyal, its governor's focus and anything wrong. */
    public record Held(String id, String name, String kind, int level, String size, int loyalty, String focus, String note,
                       long materials, long money) {}

    /** One line of the Mood tab: a source, the mood it gives, and the two numbers that explain it. */
    public record MoodRow(String source, int value, int have, int need) {}

    /**
     * The Mood tab. {@code target} is where the mood is heading, {@code pay} the percent of its usual daily money the
     * town gets now. {@code unrest} is "", "protest", "riot" or "promise", about {@code cause}. {@code partyWait} is
     * online days until the next street party, and {@code may} whether this player may throw one or make a promise.
     */
    public record Mood(String band, int mood, int target, int happy, int unhappy, int pay, List<MoodRow> rows, String unrest, String cause,
                       boolean partying, int partyWait, boolean may, int partyFood, int partyPrice) {
        public static final Mood NONE = new Mood("", 50, 50, 0, 0, 100, List.of(), "", "", false, 0, false, 0, 0);

        public boolean shown() {
            return !band.isEmpty();
        }

        void write(FriendlyByteBuf b) {
            b.writeUtf(band);
            if (!shown()) return;
            b.writeVarInt(mood); b.writeVarInt(target); b.writeVarInt(happy); b.writeVarInt(unhappy); b.writeVarInt(pay);
            b.writeVarInt(rows.size());
            for (MoodRow r : rows) {
                b.writeUtf(r.source); b.writeInt(r.value); b.writeInt(r.have); b.writeInt(r.need);
            }
            b.writeUtf(unrest); b.writeUtf(cause); b.writeBoolean(partying); b.writeVarInt(partyWait); b.writeBoolean(may);
            b.writeVarInt(partyFood); b.writeVarInt(partyPrice);
        }

        static Mood read(FriendlyByteBuf b) {
            String band = b.readUtf();
            if (band.isEmpty()) return NONE;
            int mood = b.readVarInt(), target = b.readVarInt(), happy = b.readVarInt(), unhappy = b.readVarInt(), pay = b.readVarInt(), n = b.readVarInt();
            List<MoodRow> rows = new ArrayList<>(n);
            for (int i = 0; i < n; i++) rows.add(new MoodRow(b.readUtf(), b.readInt(), b.readInt(), b.readInt()));
            return new Mood(band, mood, target, happy, unhappy, pay, rows, b.readUtf(), b.readUtf(), b.readBoolean(), b.readVarInt(), b.readBoolean(),
                    b.readVarInt(), b.readVarInt());
        }
    }

    public static final StreamCodec<FriendlyByteBuf, OpenTownHallPayload> STREAM_CODEC = StreamCodec.of(OpenTownHallPayload::write, OpenTownHallPayload::read);

    static void write(FriendlyByteBuf b, OpenTownHallPayload m) {
        b.writeBlockPos(m.pos);
        b.writeBoolean(m.founded);
        b.writeUtf(m.name);
        b.writeUtf(m.refusal);
        b.writeUtf(m.style);
        b.writeUtf(m.perk);
        b.writeVarInt(m.citizens);
        b.writeVarInt(m.huts);
        b.writeVarInt(m.claimFrom);
        b.writeVarInt(m.claimTo);
        b.writeVarInt(m.checks.size());
        for (Check c : m.checks) {
            b.writeUtf(c.label);
            b.writeBoolean(c.met);
        }
        b.writeVarLong(m.foundedDay);
        b.writeVarInt(m.goods.size());
        for (Good g : m.goods) {
            b.writeUtf(g.id);
            b.writeVarLong(g.amount);
            b.writeVarInt(g.today);
            b.writeVarInt(g.cap);
        }
        b.writeVarInt(m.level);
        b.writeUtf(m.size);
        b.writeUtf(m.nextSize);
        writeChecks(b, m.growth);
        b.writeUtf(m.city);
        b.writeVarInt(m.held.size());
        for (Held h : m.held) {
            b.writeUtf(h.id); b.writeUtf(h.name); b.writeUtf(h.kind); b.writeVarInt(h.level); b.writeUtf(h.size);
            b.writeVarInt(h.loyalty); b.writeUtf(h.focus); b.writeUtf(h.note); b.writeVarLong(h.materials); b.writeVarLong(h.money);
        }
        b.writeVarInt(m.offers);
        m.mood.write(b);
        b.writeUtf(m.look);
        b.writeBoolean(m.paints);
        b.writeVarInt(m.needs.size());
        for (String s : m.needs) b.writeUtf(s);
    }

    static void writeChecks(FriendlyByteBuf b, List<Check> checks) {
        b.writeVarInt(checks.size());
        for (Check c : checks) {
            b.writeUtf(c.label);
            b.writeBoolean(c.met);
        }
    }

    static List<Check> readChecks(FriendlyByteBuf b) {
        int n = b.readVarInt();
        List<Check> out = new ArrayList<>(n);
        for (int i = 0; i < n; i++) out.add(new Check(b.readUtf(), b.readBoolean()));
        return out;
    }

    static OpenTownHallPayload read(FriendlyByteBuf b) {
        BlockPos pos = b.readBlockPos();
        boolean founded = b.readBoolean();
        String name = b.readUtf(), refusal = b.readUtf(), style = b.readUtf(), perk = b.readUtf();
        int citizens = b.readVarInt(), huts = b.readVarInt(), claimFrom = b.readVarInt(), claimTo = b.readVarInt();
        int n = b.readVarInt();
        List<Check> checks = new ArrayList<>(n);
        for (int i = 0; i < n; i++) checks.add(new Check(b.readUtf(), b.readBoolean()));
        long foundedDay = b.readVarLong();
        int g = b.readVarInt();
        List<Good> goods = new ArrayList<>(g);
        for (int i = 0; i < g; i++) goods.add(new Good(b.readUtf(), b.readVarLong(), b.readVarInt(), b.readVarInt()));
        int level = b.readVarInt();
        String size = b.readUtf(), nextSize = b.readUtf();
        List<Check> growth = readChecks(b);
        String city = b.readUtf();
        int hn = b.readVarInt();
        List<Held> held = new ArrayList<>(hn);
        for (int i = 0; i < hn; i++)
            held.add(new Held(b.readUtf(), b.readUtf(), b.readUtf(), b.readVarInt(), b.readUtf(), b.readVarInt(), b.readUtf(), b.readUtf(),
                    b.readVarLong(), b.readVarLong()));
        return new OpenTownHallPayload(pos, founded, name, refusal, style, perk, citizens, huts, claimFrom, claimTo, checks, foundedDay, goods,
                level, size, nextSize, growth, city, held, b.readVarInt(), Mood.read(b), b.readUtf(), b.readBoolean(), readLines(b));
    }

    private static List<String> readLines(FriendlyByteBuf b) {
        int n = b.readVarInt();
        List<String> out = new ArrayList<>(n);
        for (int i = 0; i < n; i++) out.add(b.readUtf());
        return out;
    }

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
