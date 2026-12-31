package dev.primordia.neoforge.client;

import dev.primordia.core.genome.Genome;
import dev.primordia.core.look.FaceInput;
import dev.primordia.core.look.Quirks;
import dev.primordia.core.voyage.EmpireJob;
import dev.primordia.core.voyage.EmpirePolitics;
import dev.primordia.core.voyage.EmpireRules;
import dev.primordia.core.voyage.Planet;
import dev.primordia.core.voyage.Spice;
import dev.primordia.core.voyage.SpiceRules;
import dev.primordia.core.voyage.talk.HailLayout;
import dev.primordia.core.voyage.talk.Mood;
import dev.primordia.neoforge.client.ui.CreaturePortrait;
import dev.primordia.neoforge.client.ui.Theme;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.client.ui.TidepoolButton;
import dev.primordia.neoforge.data.GenomeCodecs;
import dev.primordia.neoforge.voyage.Empires;
import dev.primordia.neoforge.voyage.Jobs;
import dev.primordia.neoforge.voyage.Planets;
import dev.primordia.neoforge.voyage.Talks;
import dev.primordia.neoforge.voyage.VoyagePayloads;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.FormattedCharSequence;
import net.neoforged.neoforge.network.PacketDistributor;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * A call with an empire, from orbit of a star it holds, at its envoy on a Trade Post, or answered from anywhere when
 * it calls you. On the left its speaker, alive and in the mood your town has put it in, over how you stand, what
 * stands next and what it remembers of you. On the right what it says, written out as it speaks, and under that the
 * topics you can turn to: trade, missions, diplomacy, its shipyard and questions about itself. Every button sends
 * one act; the server checks it and sends the call back with the speaker's answer. Your own town's jobs open here
 * too, with no speaker.
 */
public class HailScreen extends Screen implements Busy {
    private static final Theme T = Theme.VOYAGE;
    private static final int W = HailLayout.W, H = HailLayout.H, LEFT = HailLayout.LEFT, STAGE_H = HailLayout.STAGE_H, SAY_H = HailLayout.SAY_H, TAB_H = HailLayout.TAB_H,
            ROW = HailLayout.ROW, BUY_W = HailLayout.BUY_W;
    /** The yard: a row for each licence, then one for each ship, then the tools under a line of their own. */
    private static final int LICENCE_H = 13, SHIP_H = 22, PRICE_W = 70;
    /** The edge of a job's card that helps the town's goal. */
    private static final int HELPS = 0xFFD9A520;
    private static final int JOB_H = 37, OPTION_H = 19, ASK_W = 96, ASK_H = 21, END_W = 66;
    private static final int GOOD = 0xFF8FE08A, WARN = 0xFFFF9A7A;
    /** Milliseconds a letter takes to be said, and how long a farewell is heard before the call closes. */
    private static final int LETTER_MS = 22, FAREWELL_MS = 1300;

    private enum Topic {
        TRADE, MISSIONS, DIPLOMACY, YARD, ASK;

        final String id = name().toLowerCase(Locale.ROOT);
    }

    private static final String[] QUESTIONS = {"self", "neighbours", "wars", "craves", "stars"};

    /** The galaxy map this was opened over, or null. */
    @Nullable private final GalaxyMapScreen map;
    private CompoundTag data;
    private long hushedAt;
    @Nullable private Genome body;
    private Topic topic = Topic.TRADE;
    private String picked = "";
    private int yardScroll;
    /** What the speaker is saying, when it began, and how many letters have had their sound. */
    private String said = "";
    private long saidAt;
    private int voiced;
    /** When the standing last moved in this call, for the number that floats off the bar. */
    private long movedAt;
    private int moved;
    /** Whether the act just done moved nothing because its kind is at its limit. */
    private boolean noEffect;
    private long closingAt = -1;
    private final Map<TidepoolButton, Option> optionButtons = new IdentityHashMap<>();

    public HailScreen(CompoundTag data, @Nullable GalaxyMapScreen map) {
        super(Component.literal(Tidepool.tr("voyage.hail.title")));
        this.map = map;
        read(data);
    }

    private void read(CompoundTag next) {
        data = next;
        body = data.contains("Body") ? GenomeCodecs.GENOME.parse(NbtOps.INSTANCE, data.get("Body")).result().orElse(null) : null;
        CompoundTag talk = talk();
        boolean quiet = Util.getMillis() - hushedAt < 1500;
        hushedAt = 0;
        if (quiet) return; // back from the purse: the numbers are new, the talk is where it was
        speak(talk.getString("Line"));
        noEffect = talk.getBoolean("NoEffect");
        if (talk.getInt("Delta") != 0 || noEffect) {
            moved = talk.getInt("Delta");
            movedAt = Util.getMillis();
        }
        if (talk.contains("Told")) topic = Topic.ASK;
    }

    /** Back from the purse: asks for the screen as it stands now, without a second greeting. */
    void again() {
        hushedAt = Util.getMillis();
        send("open", "");
    }

    /** The server answered an act with the call as it stands now. */
    public void refresh(CompoundTag next) {
        read(next);
        choosing = "";
        breaking = false;
        rebuildWidgets();
    }

    /** Whether this is your own town's jobs, with no empire in it. */
    private boolean town() {
        return data.getString("Planet").equals(Jobs.TOWN);
    }

    private CompoundTag talk() {
        return data.getCompound("Talk");
    }

    private Mood mood() {
        String id = talk().getString("Mood");
        for (Mood m : Mood.values()) if (m.id.equals(id)) return m;
        return Mood.WARY;
    }

    /** A call answered from afar: there is talk, and nothing that needs their post or their star. */
    private boolean remote() {
        return talk().getBoolean("Remote");
    }

    /** Whether the town still has its first words to choose, or a plea to answer, before anything else. */
    private boolean first() {
        return talk().getBoolean("First");
    }

    private boolean plea() {
        return !first() && (talk().contains("Plea") || sue() || tribute() || purse());
    }

    /** Whether they sue for peace on this call, with a sum of their own: answered like a plea. */
    private boolean sue() {
        return !first() && talk().contains("Sue");
    }

    /** Whether they demand tribute: paid or withheld, like a plea. */
    private boolean tribute() {
        return !first() && talk().contains("Tribute");
    }

    /** Whether they offer the town money: taken or declined, like a plea. */
    private boolean purse() {
        return !first() && !tribute() && talk().contains("Purse");
    }

    /** Whether they are offering an alliance, to be answered yes or no before anything else. */
    private boolean offer() {
        return !first() && !plea() && talk().getBoolean("Offer");
    }

    /** The deal whose offers are shown in place of the options (gift, star or peace), or "". */
    private String choosing = "";
    /** Breaking an alliance asks to be pressed twice. */
    private boolean breaking;

    private Tidepool.Rect frame() {
        return Tidepool.frame(width, height, W, H);
    }

    private int left() { return frame().x() + 12; }

    private int right() { return left() + LEFT + 10; }

    private int rightW() { return frame().right() - 12 - right(); }

    /** Where what a topic shows begins: under the speaker's words and the topics, or for a town's jobs under the title. */
    private int top() { return frame().y() + (town() ? 28 : 24 + SAY_H + 3 + TAB_H + 4); }

    private int foot() { return frame().bottom() - 10 - Tidepool.BUTTON_H; }

    // ---- what the speaker says --------------------------------------------------------------------------------

    private void speak(String line) {
        String craved = Spice.byId(data.getString("Craves")).map(HailScreen::spiceName).orElse("");
        String next = line.replace("{spice}", craved);
        if (next.isEmpty() || next.equals(said)) return;
        said = next;
        saidAt = Util.getMillis();
        voiced = 0;
    }

    /** How many letters of the line have been said. */
    private int shown() {
        return (int) Math.min(said.length(), (Util.getMillis() - saidAt) / LETTER_MS);
    }

    private boolean speaking() {
        return shown() < said.length();
    }

    @Override
    public void tick() {
        super.tick();
        // The voice: a short note every few letters, in this empire's own pitch and a little off it by mood.
        int shown = shown();
        if (shown > voiced && shown < said.length()) {
            if (shown / 3 > voiced / 3 && Character.isLetter(said.charAt(shown))) {
                float pitch = talk().getFloat("Pitch") * switch (mood()) {
                    case HOSTILE -> 0.82f;
                    case COLD -> 0.92f;
                    case AFRAID -> 1.18f;
                    case PLEASED -> 1.1f;
                    default -> 1f;
                } + (said.charAt(shown) % 5 - 2) * 0.02f;
                Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.NOTE_BLOCK_FLUTE.value(), Math.max(0.5f, Math.min(2f, pitch)), 0.12f));
            }
            voiced = shown;
        }
        if (closingAt >= 0 && Util.getMillis() - closingAt > FAREWELL_MS) leave();
    }

    // ---- what the server sent ---------------------------------------------------------------------------------

    private record Row(Spice spice, int pays, int held, int glut) {}

    private List<Row> rows() {
        List<Row> out = new ArrayList<>();
        for (Tag t : data.getList("Rows", Tag.TAG_COMPOUND)) {
            CompoundTag r = (CompoundTag) t;
            Spice.byId(r.getString("Spice")).ifPresent(s -> out.add(new Row(s, r.getInt("Pays"), r.getInt("Held"), r.getInt("Glut"))));
        }
        return out;
    }

    private static final String RELIC = "relic";

    /** The relic in hand, which stands on the trade board as a last row of its own; empty without one. */
    private static net.minecraft.world.item.ItemStack relic() {
        var player = Minecraft.getInstance().player;
        var hand = player == null ? net.minecraft.world.item.ItemStack.EMPTY : player.getMainHandItem();
        return dev.primordia.neoforge.voyage.RelicHunt.RelicItem.id(hand).isPresent() ? hand : net.minecraft.world.item.ItemStack.EMPTY;
    }

    private int relicPrice() { return dev.primordia.core.voyage.Relics.price(data.getString("Trait")); }

    private Row pickedRow() {
        for (Row r : rows()) if (r.spice.id.equals(picked)) return r;
        return null;
    }

    private List<CompoundTag> jobs() {
        return data.getList("Jobs", Tag.TAG_COMPOUND).stream().map(CompoundTag.class::cast).toList();
    }

    private boolean war() {
        return data.getString("Stance").equals("WAR");
    }

    private String name() {
        return data.getCompound("About").getString("Name");
    }

    /**
     * Something that can be asked of them: its act, its button, a line about it, and why it is refused now ("" if it
     * isn't).
     */
    private record Option(String act, String label, String line, String why) {
        boolean open() { return why.isEmpty() && !act.isEmpty(); }
    }

    private String whyNo(String code) {
        if (code.isEmpty()) return "";
        String ui = "primordia.ui.voyage.envoy.why." + code, msg = "primordia.msg.voyage.hail.no." + code;
        return I18n.exists(ui) ? I18n.get(ui) : I18n.exists(msg) ? I18n.get(msg, name()) : I18n.get("primordia.msg.voyage.hail.no.not_now", name());
    }

    private List<Option> options() {
        List<Option> out = new ArrayList<>();
        if (data.contains("Gloam")) { // with the Gloam there is only war or peace, on a screen of its own
            out.add(new Option("gloam", Tidepool.tr("voyage.peace.option"), Tidepool.tr("voyage.peace.option_line"), ""));
            return out;
        }
        boolean allied = data.getString("Stance").equals("ALLIED");
        CompoundTag no = data.getCompound("No"), asks = data.getCompound("Asks?");
        if (data.contains("Pact")) out.add(new Option("", Tidepool.tr("voyage.hail.pact"), Tidepool.tr("voyage.deal.pact_bar", data.getInt("Pact")), ""));
        else out.add(new Option("pact", Tidepool.tr("voyage.hail.pact"), Tidepool.tr("voyage.deal.pact_line", data.getInt("PactsHeld"), data.getInt("PactCap")), whyNo(no.getString("pact"))));
        out.add(data.getBoolean("Embassy") ? new Option("", Tidepool.tr("voyage.talk.embassy"), Tidepool.tr("voyage.hail.embassy_done"), "")
                : new Option("embassy", Tidepool.tr("voyage.talk.embassy"), Tidepool.tr("voyage.talk.embassy_line", Tidepool.money(EmpireRules.EMBASSY_PRICE)), whyNo(no.getString("embassy"))));
        out.add(allied ? new Option("end", Tidepool.tr(breaking ? "voyage.deal.end_confirm" : "voyage.envoy.end"), Tidepool.tr("voyage.hail.end_line"), whyNo(asks.getString("END_ALLIANCE")))
                : new Option("ally", Tidepool.tr("voyage.envoy.ally"), Tidepool.tr("voyage.deal.ally_line", Tidepool.tr("voyage.deal.chance." + data.getString("AllyChance"))),
                        data.getBoolean("AllyAsked") ? Tidepool.tr("voyage.deal.why_asked") : war() ? whyNo("not_now") : asks.getString("ALLY").equals("gloam_peace") ? whyNo("gloam_peace") : ""));
        out.add(new Option("ship", Tidepool.tr(data.getBoolean("Ship") ? "voyage.hail.ship_send" : "voyage.hail.ship"), Tidepool.tr("voyage.hail.ship_line"), whyNo(no.getString("ship"))));
        out.add(data.contains("StarOffers") ? new Option("star", Tidepool.tr("voyage.talk.star"), Tidepool.tr("voyage.deal.star_line", Tidepool.money(data.getInt("StarWorth"))),
                data.getBoolean("StarAsked") ? Tidepool.tr("voyage.deal.why_asked") : whyNo(no.getString("star")))
                : new Option("", Tidepool.tr("voyage.hail.star_none"), Tidepool.tr("voyage.hail.star_none_line"), ""));
        out.add(new Option("demand", Tidepool.tr("voyage.hail.demand"), Tidepool.tr("voyage.hail.demand_line"), whyNo(no.getString("demand"))));
        out.add(allied ? new Option("strike", Tidepool.tr("voyage.deal.strike.option"), Tidepool.tr("voyage.deal.strike.line"),
                        talk().getBoolean("StrikeAsked") ? Tidepool.tr("voyage.deal.why_asked") : talk().getList("Strikes", net.minecraft.nbt.Tag.TAG_COMPOUND).isEmpty() ? Tidepool.tr("voyage.deal.strike.none") : "")
                : war() ? new Option("peace", Tidepool.tr("voyage.envoy.peace"), Tidepool.tr("voyage.deal.peace_line"), data.contains("PeaceOffers") ? "" : whyNo("not_now"))
                : new Option("war", Tidepool.tr("voyage.envoy.war"), Tidepool.tr("voyage.hail.war_line"), whyNo(asks.getString("WAR"))));
        return out;
    }

    /** Something their Shipyard sells: a module by its id or a ship by its code, the price, and why it can't be bought. */
    private record Good(String id, @Nullable dev.primordia.core.voyage.ship.ShipLayout ship, int price, String no) {
        /** A line of its own between two kinds of goods, with nothing to buy. */
        static final Good TOOLS = new Good("", null, 0, ""), GEAR = new Good("gear", null, 0, "");

        /** The captain's gear this is, or nothing. */
        net.minecraft.world.item.ItemStack gear() {
            return id.startsWith("gear:") ? GearClient.good(id) : net.minecraft.world.item.ItemStack.EMPTY;
        }
        /** Mending the hurt ship that stands at the post. */
        static final String MEND = "mend";
        /** Filling the tank of the ship that stands at the post, paid for by how empty it is. */
        static final String REFILL = "refill";

        /** A Monolith ({@link EmpireRules#sellsMonoliths}). */
        static final String MONOLITH = "monolith";

        /** A charge for the World breaker. */
        static final String CHARGE = "charge";

        /** Mending, a refill, a Monolith or a charge: something with a name and a rule of its own, which is sold even when the yard is shut. */
        boolean apart() {
            return MEND.equals(id) || REFILL.equals(id) || MONOLITH.equals(id) || CHARGE.equals(id);
        }

        /** The tool this is a licence for, or null. */
        @Nullable
        dev.primordia.core.voyage.ShipPart tool() {
            return dev.primordia.core.voyage.ShipPart.byId(id).filter(dev.primordia.core.voyage.ship.Yards::licensed).orElse(null);
        }
    }

    /** Whether something may be bought now. Tools have rules of their own, so a yard shut for its modules still sells them. */
    private boolean open(Good q) {
        return q.no.isEmpty() && (q.apart() || q.tool() != null || !q.gear().isEmpty() || yard().getString("Shut").isEmpty());
    }

    private CompoundTag yard() {
        return data.getCompound("Yard");
    }

    private List<Good> goods() {
        List<Good> out = new ArrayList<>();
        if (yard().contains("Mend")) out.add(new Good(Good.MEND, null, yard().getCompound("Mend").getInt("Price"), yard().getCompound("Mend").getString("No")));
        if (yard().contains("Refill")) out.add(new Good(Good.REFILL, null, yard().getCompound("Refill").getInt("Price"), yard().getCompound("Refill").getString("No")));
        if (yard().contains("Monolith")) out.add(new Good(Good.MONOLITH, null, yard().getCompound("Monolith").getInt("Price"), yard().getCompound("Monolith").getString("No")));
        if (yard().contains("Charge")) out.add(new Good(Good.CHARGE, null, yard().getCompound("Charge").getInt("Price"), yard().getCompound("Charge").getString("No")));
        for (Tag t : yard().getList("Modules", Tag.TAG_COMPOUND)) out.add(new Good(((CompoundTag) t).getString("Id"), null, ((CompoundTag) t).getInt("Price"), ((CompoundTag) t).getString("No")));
        for (Tag t : yard().getList("Ships", Tag.TAG_COMPOUND)) dev.primordia.core.voyage.ship.ShipLayout.decode(((CompoundTag) t).getString("Design"))
                .ifPresent(l -> out.add(new Good("", l, ((CompoundTag) t).getInt("Price"), ((CompoundTag) t).getString("No"))));
        if (!yard().getList("Tools", Tag.TAG_COMPOUND).isEmpty()) out.add(Good.TOOLS);
        for (Tag t : yard().getList("Tools", Tag.TAG_COMPOUND)) out.add(new Good(((CompoundTag) t).getString("Id"), null, ((CompoundTag) t).getInt("Price"), ((CompoundTag) t).getString("No")));
        if (!yard().getList("Gear", Tag.TAG_COMPOUND).isEmpty()) out.add(Good.GEAR);
        for (Tag t : yard().getList("Gear", Tag.TAG_COMPOUND)) out.add(new Good(((CompoundTag) t).getString("Id"), null, ((CompoundTag) t).getInt("Price"), ((CompoundTag) t).getString("No")));
        return out;
    }

    /** Where a good's row is drawn, or -1 for one scrolled out of sight. */
    private int goodY(List<Good> goods, int i) {
        int y = top() + 11;
        for (int k = yardScroll; k < goods.size(); k++) {
            int h = goods.get(k).ship == null ? LICENCE_H : SHIP_H;
            if (y + h > foot() + Tidepool.BUTTON_H - 12) return -1;
            if (k == i) return y;
            y += h;
        }
        return -1;
    }

    private int yardMostScroll() {
        List<Good> goods = goods();
        int room = foot() + Tidepool.BUTTON_H - 12 - (top() + 11), from = goods.size();
        while (from > 0) {
            int h = goods.get(from - 1).ship == null ? LICENCE_H : SHIP_H;
            if (room < h) break;
            room -= h;
            from--;
        }
        return from;
    }

    private void send(String act, String arg) {
        PacketDistributor.sendToServer(new VoyagePayloads.EnvoyAct(data.getString("Planet"), act, arg));
    }

    // ---- widgets and input ------------------------------------------------------------------------------------

    private TidepoolButton button(String label, int x, int y, int w, int h, boolean active, boolean primary, Runnable press) {
        var b = TidepoolButton.tide(Component.literal(Tidepool.fit(font, label, w - 6)), q -> press.run()).bounds(x, y, w, h).theme(T).build();
        b.primary(primary);
        b.active = active;
        return addRenderableWidget(b);
    }

    private TidepoolButton button(String label, int x, int y, int w, boolean active, boolean primary, Runnable press) {
        return button(label, x, y, w, Tidepool.BUTTON_H, active, primary, press);
    }

    @Override
    protected void init() {
        this.font = Tidepool.font();
        optionButtons.clear();
        int x = right(), w = rightW(), bottom = foot(), top = top();
        button(Tidepool.tr(town() ? "voyage.hail.close" : "voyage.talk.end"), left(), bottom, END_W, true, false, this::onClose);
        // The purse, and a way into it, beside the way out.
        button(Tidepool.money(town() ? MoneyClient.balance() : data.getInt("Balance")), left() + END_W + 3, bottom, LEFT - END_W - 3, true, false, () -> MoneyScreen.ask(this));
        if (town()) {
            jobButtons(x, w, top);
            return;
        }
        if (first()) {
            String[] tones = {"warm", "proud", "plain"};
            for (int i = 0; i < tones.length; i++) {
                String tone = tones[i];
                button(Tidepool.tr("voyage.talk.tone." + tone), x, top + 14 + i * 33, w, true, i == 0, () -> send("tone_" + tone, ""));
            }
            return;
        }
        if (plea()) {
            String yes, no, yesLabel, noLabel;
            if (sue()) { yes = "sue_yes"; no = "sue_no"; yesLabel = Tidepool.tr("voyage.deal.sue_yes", Tidepool.money(talk().getInt("Sue"))); noLabel = Tidepool.tr("voyage.deal.sue_no"); }
            else if (tribute()) { yes = "tribute_pay"; no = "tribute_no"; yesLabel = Tidepool.tr("voyage.deal.tribute.pay", Tidepool.money(talk().getInt("Tribute"))); noLabel = Tidepool.tr("voyage.deal.tribute.no"); }
            else if (purse()) { yes = "purse_yes"; no = "purse_no"; yesLabel = Tidepool.tr("voyage.deal.purse.yes", Tidepool.money(talk().getInt("Purse"))); noLabel = Tidepool.tr("voyage.deal.purse.no"); }
            else { yes = "plea_yes"; no = "plea_no"; yesLabel = Tidepool.tr("voyage.talk.plea_yes", name()); noLabel = Tidepool.tr("voyage.talk.plea_no"); }
            button(yesLabel, x, top + 14, w, true, true, () -> send(yes, ""));
            button(noLabel, x, top + 58, w, true, false, () -> send(no, ""));
            return;
        }
        if (offer()) {
            button(Tidepool.tr("voyage.talk.offer_yes", name()), x, top + 14, w, true, true, () -> send("offer_yes", ""));
            button(Tidepool.tr("voyage.talk.offer_no"), x, top + 58, w, true, false, () -> send("offer_no", ""));
            return;
        }
        if (remote() && topic != Topic.ASK) return;
        switch (topic) {
            case TRADE -> {
                boolean relic = !relic().isEmpty();
                if (pickedRow() == null && !(relic && picked.equals(RELIC))) {
                    picked = relic ? RELIC : "";
                    for (Row r : rows()) if (r.held >= SpiceRules.LOT) { picked = r.spice.id; break; }
                }
                Row row = pickedRow();
                boolean trades = data.getBoolean("Trades"), lot = row != null && row.held >= SpiceRules.LOT, buys = row != null && row.pays > 0;
                int third = (w - 8) / 3;
                // The buttons act on the row that is picked: a relic is sold, or given as a rare gift.
                if (picked.equals(RELIC)) {
                    int half = (w - 4) / 2;
                    button(Tidepool.tr("voyage.envoy.relic_sell"), x, bottom, half, trades, true, () -> send("relic_sell", ""));
                    button(Tidepool.tr("voyage.envoy.relic_gift"), x + half + 4, bottom, w - half - 4, data.getBoolean("Gifts"), false, () -> send("relic_gift", ""));
                } else {
                    button(Tidepool.tr("voyage.envoy.sell"), x, bottom, third, trades && lot && buys, true, () -> send("sell", picked));
                    button(Tidepool.tr("voyage.envoy.sell_all"), x + third + 4, bottom, third, trades && lot && buys, false, () -> send("sellall", picked));
                    button(Tidepool.tr("voyage.envoy.gift"), x + 2 * (third + 4), bottom, w - 2 * (third + 4), data.getBoolean("Gifts") && lot, false, () -> send("gift", picked));
                }
                // The local spice is bought on its own row of the board.
                List<Row> rows = rows();
                for (int i = 0; i < rows.size(); i++) {
                    if (!rows.get(i).spice.id.equals(data.getString("Native"))) continue;
                    var b = button(Tidepool.tr("voyage.talk.buy", Tidepool.number(data.getInt("Asks"))), x + w - BUY_W, top + 10 + i * ROW, BUY_W, ROW - 1,
                            trades && data.getInt("Stock") > 0 && data.getInt("Balance") >= data.getInt("Asks"), false, () -> send("buy", ""));
                    b.setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.literal(Tidepool.tr("voyage.envoy.buy", Tidepool.money(data.getInt("Asks"))) + "\n"
                            + Tidepool.tr("voyage.talk.stock", data.getInt("Stock"), Tidepool.money(data.getInt("Balance"))))));
                }
            }
            case MISSIONS -> jobButtons(x, w, top);
            case DIPLOMACY -> {
                int half = (w - 4) / 2;
                if (!choosing.isEmpty()) {
                    choices(x, half, top);
                    return;
                }
                List<Option> options = options();
                for (int i = 0; i < options.size(); i++) {
                    Option o = options.get(i);
                    optionButtons.put(button(o.label, x + (i % 2) * (half + 4), top + (i / 2) * OPTION_H, half, OPTION_H - 2, o.open(), false, () -> pick(o.act)), o);
                }
                // The eighth place: a gift, of credits in three sizes or of spice from the trade board.
                Option gift = new Option("gift", Tidepool.tr("voyage.talk.gift"), Tidepool.tr("voyage.deal.gift_line", talk().getInt("GiftAny"), talk().getInt("GiftCraved")), "");
                optionButtons.put(button(gift.label, x + half + 4, top + 3 * OPTION_H, half, OPTION_H - 2, data.getBoolean("Gifts"), false, () -> pick("gift")), gift);
                // The last row: a kind word or a hard one, each once a day.
                String[] words = {"compliment", "insult"};
                for (int i = 0; i < words.length; i++) {
                    String act = words[i];
                    boolean said = talk().getBoolean("Today_" + act);
                    Option o = new Option(act, Tidepool.tr("voyage.talk." + act), Tidepool.tr("voyage.talk." + act + "_line"), said ? Tidepool.tr("voyage.talk.said_today") : "");
                    optionButtons.put(button(o.label, x + i * (half + 4), top + 4 * OPTION_H, half, OPTION_H - 2, o.open(), false, () -> send(act, "")), o);
                }
            }
            case YARD -> {
                List<Good> goods = goods();
                yardScroll = Math.max(0, Math.min(yardScroll, yardMostScroll()));
                for (int i = 0, ships = 0; i < goods.size(); i++) {
                    Good q = goods.get(i);
                    String arg = q.ship == null ? q.id : String.valueOf(ships++);
                    int y = goodY(goods, i);
                    if (y < 0 || q == Good.TOOLS || q == Good.GEAR) continue;
                    var b = button(q.no.equals("yard_had") ? Tidepool.tr("voyage.yard.had") : Tidepool.money(q.price), x + w - PRICE_W, y + (q.ship == null ? 0 : 4), PRICE_W, LICENCE_H - 1,
                            open(q), false, () -> send(q.apart() ? q.id : q.ship == null ? "licence" : "buyship", arg));
                    b.setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.literal(tip(q))));
                }
            }
            case ASK -> {
                for (int i = 0; i < QUESTIONS.length; i++) {
                    String q = QUESTIONS[i];
                    boolean can = !q.equals("craves") || !data.getString("Craves").isEmpty();
                    button(Tidepool.tr("voyage.talk.ask." + q), x, top + i * ASK_H, ASK_W, ASK_H - 3, can, q.equals(talk().getCompound("Told").getString("Kind")), () -> send("ask", q));
                }
            }
        }
    }

    /** An option pressed: a deal with offers opens them, breaking an alliance asks again, anything else is asked. */
    private void pick(String act) {
        switch (act) {
            case "gift", "star", "peace", "strike" -> {
                choosing = act;
                rebuildWidgets();
            }
            case "end" -> {
                if (breaking) send(act, "");
                else {
                    breaking = true;
                    rebuildWidgets();
                }
            }
            case "gloam" -> PacketDistributor.sendToServer(new VoyagePayloads.EnvoyAct(dev.primordia.neoforge.voyage.GloamPeace.PLACE, "open", ""));
            default -> send(act, "");
        }
    }

    /** The offers of the deal being chosen, in the options' grid, and a way back. */
    private void choices(int x, int half, int top) {
        net.minecraft.nbt.ListTag strikes = talk().getList("Strikes", net.minecraft.nbt.Tag.TAG_COMPOUND);
        int[] sums = switch (choosing) {
            case "gift" -> data.getIntArray("GiftMoney");
            case "strike" -> strikes.stream().mapToInt(t -> ((CompoundTag) t).getInt("Price")).toArray();
            case "star" -> data.getIntArray("StarOffers");
            default -> data.getIntArray("PeaceOffers");
        };
        int[] left = data.getIntArray("GiftLeft");
        int balance = data.getInt("Balance");
        for (int i = 0; i < sums.length; i++) {
            int sum = sums[i], at = i;
            String label = switch (choosing) {
                case "gift" -> Tidepool.tr("voyage.deal.gift." + dev.primordia.core.voyage.Deals.GIFTS[i], Tidepool.money(sum));
                case "peace" -> Tidepool.money(sum);
                case "strike" -> Tidepool.tr("voyage.deal.strike.target", strikes.getCompound(i).getString("Star"), Tidepool.money(sum));
                default -> Tidepool.money(sum);
            };
            boolean can = switch (choosing) {
                case "gift" -> data.getBoolean("Gifts") && balance >= sum;
                case "star" -> data.getCompound("No").getString("star").isEmpty() && !data.getBoolean("StarAsked") && data.getInt("Spend") >= sum;
                case "strike" -> !talk().getBoolean("StrikeAsked") && data.getInt("Spend") >= sum;
                default -> balance >= sum;
            };
            String tip = switch (choosing) {
                case "gift" -> i < left.length && left[i] > 0 ? Tidepool.tr("voyage.deal.gift_left", left[i]) : Tidepool.tr("voyage.deal.gift_none");
                case "star" -> Tidepool.tr("voyage.deal.star_tip");
                case "strike" -> Tidepool.tr(strikes.getCompound(i).getBoolean("Busy") ? "voyage.deal.strike.tip_busy" : "voyage.deal.strike.tip", strikes.getCompound(i).getString("Empire"));
                default -> Tidepool.tr("voyage.deal.peace_tip");
            };
            String act = choosing.equals("gift") ? "giftmoney" : choosing;
            var b = button(label, x + (i % 2) * (half + 4), top + (i / 2) * OPTION_H, half, OPTION_H - 2, can, i == sums.length - 1, () -> send(act, String.valueOf(at)));
            b.setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.literal(tip)));
        }
        int next = sums.length;
        if (choosing.equals("gift")) {
            button(Tidepool.tr("voyage.deal.gift_spice"), x + (next % 2) * (half + 4), top + (next / 2) * OPTION_H, half, OPTION_H - 2, data.getBoolean("Gifts"), false, () -> turnTo(Topic.TRADE));
            next++;
        }
        button(Tidepool.tr("voyage.deal.back"), x + (next % 2) * (half + 4), top + (next / 2) * OPTION_H, half, OPTION_H - 2, true, false, () -> { choosing = ""; rebuildWidgets(); });
    }

    private void jobButtons(int x, int w, int top) {
        List<CompoundTag> jobs = war() ? List.of() : jobs();
        for (int i = 0; i < Math.min(3, jobs.size()); i++) {
            CompoundTag j = jobs.get(i);
            String arg = String.valueOf(i);
            button(Tidepool.tr("voyage.hail.hand_in"), x + w - 64, top + i * JOB_H + 7, 58, j.getInt("Have") >= j.getInt("Need"), true, () -> send("job", arg));
            if (!town()) // an empire's job can be dropped: it fails, and they mind
                button("✕", x + w - 80, top + i * JOB_H + 10, 14, 14, true, false, () -> send("drop", arg))
                        .setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.literal(Tidepool.tr("voyage.hail.drop"))));
        }
    }

    private int[] tabBounds(Topic t) {
        int x = right();
        for (Topic o : Topic.values()) {
            int w = font.width(Tidepool.tr("voyage.talk.topic." + o.id)) + 10;
            if (o == t) return new int[]{x, w};
            x += w + 2;
        }
        return new int[]{x, 0};
    }

    private void turnTo(Topic t) {
        topic = t;
        speak(talk().getCompound("Topics").getString("topic_" + (t == Topic.YARD ? "yard" : t.id)));
        Tidepool.click();
        rebuildWidgets();
    }

    @Override
    public void busy(Places to) {
        to.gui(frame());
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (town()) return super.mouseClicked(mx, my, button);
        Tidepool.Rect f = frame();
        // A press on the words says the rest of them at once.
        if (mx >= right() && mx < f.right() - 12 && my >= f.y() + 24 && my < f.y() + 24 + SAY_H && speaking()) {
            saidAt = 0;
            voiced = said.length();
            return true;
        }
        if (!first() && !plea() && !offer()) for (Topic t : Topic.values()) {
            int[] b = tabBounds(t);
            int y = f.y() + 24 + SAY_H + 3;
            if (mx >= b[0] && mx < b[0] + b[1] && my >= y && my < y + TAB_H) {
                turnTo(t);
                return true;
            }
        }
        if (topic == Topic.TRADE && !first() && !plea() && !offer() && !remote()) {
            List<Row> rows = rows();
            int last = top() + 10 + rows.size() * ROW;
            if (!relic().isEmpty() && mx >= right() && mx < f.right() - 12 && my >= last && my < last + ROW) {
                picked = RELIC;
                Tidepool.click();
                rebuildWidgets();
                return true;
            }
            for (int i = 0; i < rows.size(); i++) {
                int y = top() + 10 + i * ROW;
                boolean buy = rows.get(i).spice.id.equals(data.getString("Native")) && mx >= f.right() - 12 - BUY_W;
                if (!buy && mx >= right() && mx < f.right() - 12 && my >= y && my < y + ROW) {
                    picked = rows.get(i).spice.id;
                    Tidepool.click();
                    rebuildWidgets();
                    return true;
                }
            }
        }
        return super.mouseClicked(mx, my, button);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double dx, double dy) {
        if (!town() && overMemories(mx, my) && remembered().size() > MEMORY_ROWS) {
            memoryScroll = Math.max(0, Math.min(remembered().size() - MEMORY_ROWS, memoryScroll - (int) Math.signum(dy)));
            return true;
        }
        if (topic == Topic.YARD && !town() && yardMostScroll() > 0) {
            int next = Math.max(0, Math.min(yardMostScroll(), yardScroll - (int) Math.signum(dy)));
            if (next != yardScroll) {
                yardScroll = next;
                rebuildWidgets();
            }
            return true;
        }
        return super.mouseScrolled(mx, my, dx, dy);
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        // Left and right turn through the topics, for a controller's pad as for the keys.
        if (!town() && !first() && !plea() && !offer() && getFocused() == null && (key == org.lwjgl.glfw.GLFW.GLFW_KEY_LEFT || key == org.lwjgl.glfw.GLFW.GLFW_KEY_RIGHT)) {
            int n = Topic.values().length;
            turnTo(Topic.values()[(topic.ordinal() + (key == org.lwjgl.glfw.GLFW.GLFW_KEY_RIGHT ? 1 : n - 1)) % n]);
            return true;
        }
        if (key == org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE) {
            leave();
            return true;
        }
        return super.keyPressed(key, scan, mods);
    }

    /** The End call button: the speaker says goodbye first, and a second press doesn't wait for it. */
    @Override
    public void onClose() {
        String bye = talk().getCompound("Topics").getString("farewell");
        if (town() || bye.isEmpty() || closingAt >= 0) {
            leave();
            return;
        }
        speak(bye);
        closingAt = Util.getMillis();
    }

    private void leave() {
        if (map == null || minecraft == null) {
            super.onClose();
            return;
        }
        minecraft.setScreen(map); // back over the galaxy, which asks for what has changed
        PacketDistributor.sendToServer(new VoyagePayloads.AskChart(0));
    }

    @Nullable
    GalaxyMapScreen map() {
        return map;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    // ---- drawing ----------------------------------------------------------------------------------------------

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        if (map != null) g.fillGradient(0, 0, width, height, 0xFF050B16, 0xFF0B1526);
        else Tidepool.scrim(g, width, height);
    }

    static String spiceName(Spice s) {
        return I18n.get("item.primordia." + s.id);
    }

    static int stanceColour(String stance) {
        return switch (stance) {
            case "ALLIED" -> GOOD;
            case "WAR" -> 0xFFFF8A6A;
            default -> 0xFFF2C14E;
        };
    }

    private static int moodColour(Mood m) {
        return switch (m) {
            case PLEASED, WARM -> GOOD;
            case WARY -> 0xFFF2C14E;
            case COLD -> 0xFF9DB7D6;
            case HOSTILE -> 0xFFFF8A6A;
            case AFRAID -> 0xFFD9A6FF;
        };
    }

    /** One line of the news, in the names the server sent with it. */
    static String newsLine(CompoundTag t) {
        EmpirePolitics.Event ev = Empires.readEvent(t).orElse(null);
        if (ev == null) return "";
        String where = t.getString("Where");
        return Tidepool.tr("voyage.news." + ev.kind().name().toLowerCase(Locale.ROOT), t.getString("NameA"), t.getString("NameB"),
                where.isEmpty() ? Tidepool.tr("voyage.news.somewhere") : where);
    }

    /** What a job asks for, in a line. */
    static String jobLine(CompoundTag t) {
        EmpireJob j = Jobs.read(t).orElse(null);
        if (j == null) return "";
        String name = j.kind() == EmpireJob.Kind.DELIVER ? Spice.byId(j.target()).map(HailScreen::spiceName).orElse(j.target()) : t.getString("Name");
        if (j.kind().hunt()) return Tidepool.tr("voyage.job." + j.kind().id, j.clues().size(), name);
        if (j.kind() == EmpireJob.Kind.BRING) { // a plant or spice is named here, in the player's language
            String[] parts = j.target().split("\\|", -1);
            if (parts.length > 1 && parts[0].equals("spice")) name = Spice.byId(parts[1]).map(HailScreen::spiceName).orElse(name);
            else if (parts.length > 1 && parts[0].equals("plant")) {
                var id = net.minecraft.resources.ResourceLocation.tryParse(parts[1]);
                if (id != null) name = net.minecraft.core.registries.BuiltInRegistries.ITEM.get(id).getDescription().getString();
            }
        }
        if (j.kind() == EmpireJob.Kind.ROUND) name = Spice.byId(j.target().split("\\|", -1)[0]).map(HailScreen::spiceName).orElse(name);
        String where = t.getString("Where");
        if (j.kind() == EmpireJob.Kind.CHEER) { // what its people ask, in the player's language
            String[] parts = j.target().split("\\|", -1);
            String ask = parts.length > 1 ? parts[1] : "";
            where = Tidepool.tr("voyage.job.cheer." + ask, ask.equals("spice") ? Spice.byId(t.getString("Spice")).map(HailScreen::spiceName).orElse("") : j.need());
        }
        if (j.raisesOwn()) return Tidepool.tr("voyage.job.raise_own", name, dev.primordia.core.voyage.TerraRules.Stage.of(j.base()).title);
        return Tidepool.tr("voyage.job." + j.kind().id + (j.kind() == EmpireJob.Kind.CHART && j.target().isEmpty() ? "_any" : ""), j.need(), name, where);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        renderBackground(g, mouseX, mouseY, partialTick);
        Tidepool.Rect f = frame();
        T.panel(g, f);
        String at = Planets.get(data.getString("Planet")).map(Planet::name).orElse(data.getString("Star"));
        String place = data.getString("Planet");
        T.titlePlate(g, font, town() ? Tidepool.tr("voyage.hail.town", data.getString("Town")) : remote() ? Tidepool.tr("voyage.talk.title_call", name())
                : place.startsWith("#") ? Tidepool.tr("voyage.hail.at", Tidepool.tr("voyage.hail.title"), at) : Tidepool.tr("voyage.envoy.title_at", at), f.cx(), f.y() + 4);
        int x = right(), w = rightW();
        if (town()) {
            wrap(g, Tidepool.tr("voyage.hail.town_blurb"), left(), top(), LEFT, T.text(), 12);
            jobs(g, x, w);
            for (var r : renderables) r.render(g, mouseX, mouseY, partialTick);
            return;
        }
        stage(g, mouseX, mouseY);
        standing(g);
        words(g, x, f.y() + 24, w);
        if (first()) {
            g.drawString(font, Tidepool.tr("voyage.talk.first"), x, top(), T.head(), false);
            String[] tones = {"warm", "proud", "plain"};
            for (int i = 0; i < tones.length; i++) g.drawString(font, Tidepool.fit(font, Tidepool.tr("voyage.talk.tone." + tones[i] + "_line"), w), x, top() + 14 + i * 33 + Tidepool.BUTTON_H + 2, T.muted(), false);
        } else if (plea()) {
            if (sue()) {
                g.drawString(font, Tidepool.fit(font, Tidepool.tr("voyage.deal.sue", name()), w), x, top(), T.head(), false);
                wrap(g, Tidepool.tr("voyage.deal.sue_yes_line"), x, top() + 14 + Tidepool.BUTTON_H + 2, w, T.muted(), 2);
                wrap(g, Tidepool.tr("voyage.deal.sue_no_line"), x, top() + 58 + Tidepool.BUTTON_H + 2, w, T.muted(), 2);
            } else if (tribute()) {
                g.drawString(font, Tidepool.fit(font, Tidepool.tr("voyage.deal.tribute.title", name(), talk().getInt("TributeDays")), w), x, top(), T.head(), false);
                wrap(g, Tidepool.tr("voyage.deal.tribute.pay_line"), x, top() + 14 + Tidepool.BUTTON_H + 2, w, T.muted(), 2);
                wrap(g, Tidepool.tr("voyage.deal.tribute.no_line"), x, top() + 58 + Tidepool.BUTTON_H + 2, w, T.muted(), 2);
            } else if (purse()) {
                g.drawString(font, Tidepool.fit(font, Tidepool.tr("voyage.deal.purse.title", name()), w), x, top(), T.head(), false);
                wrap(g, Tidepool.tr("voyage.deal.purse.yes_line"), x, top() + 14 + Tidepool.BUTTON_H + 2, w, T.muted(), 2);
                wrap(g, Tidepool.tr("voyage.deal.purse.no_line"), x, top() + 58 + Tidepool.BUTTON_H + 2, w, T.muted(), 2);
            } else {
                g.drawString(font, Tidepool.fit(font, Tidepool.tr("voyage.talk.plea", talk().getString("Plea")), w), x, top(), T.head(), false);
                wrap(g, Tidepool.tr("voyage.talk.plea_yes_line", talk().getString("Plea")), x, top() + 14 + Tidepool.BUTTON_H + 2, w, T.muted(), 2);
                wrap(g, Tidepool.tr("voyage.talk.plea_no_line"), x, top() + 58 + Tidepool.BUTTON_H + 2, w, T.muted(), 2);
            }
        } else if (offer()) {
            g.drawString(font, Tidepool.fit(font, Tidepool.tr("voyage.talk.offer", name()), w), x, top(), T.head(), false);
            wrap(g, Tidepool.tr("voyage.talk.offer_yes_line"), x, top() + 14 + Tidepool.BUTTON_H + 2, w, T.muted(), 2);
            wrap(g, Tidepool.tr("voyage.talk.offer_no_line"), x, top() + 58 + Tidepool.BUTTON_H + 2, w, T.muted(), 2);
        } else {
            for (Topic t : Topic.values()) {
                int[] b = tabBounds(t);
                int ty = f.y() + 24 + SAY_H + 3;
                T.tab(g, b[0], ty, b[1], TAB_H, t == topic);
                Tidepool.centred(g, font, Tidepool.tr("voyage.talk.topic." + t.id), b[0] + b[1] / 2, ty + 4, t == topic ? T.head() : T.muted(), false);
            }
            if (remote() && topic != Topic.ASK) wrap(g, Tidepool.tr("voyage.talk.remote", name()), x, top() + 4, w, T.muted(), 4);
            else switch (topic) {
                case TRADE -> trade(g, x, w);
                case MISSIONS -> jobs(g, x, w);
                case YARD -> yard(g, x, w);
                case DIPLOMACY -> diplomacy(g, x, w);
                case ASK -> told(g, x + ASK_W + 6, w - ASK_W - 6);
            }
        }
        for (var r : renderables) r.render(g, mouseX, mouseY, partialTick);
        if (!first() && !plea() && !offer() && !remote() && topic == Topic.MISSIONS) clueTip(g, mouseX, mouseY, x, w);
        // What they remember, in full, under the cursor.
        int hy = f.y() + HailLayout.MEMORIES;
        List<Remembered> rows = remembered();
        if (rows.size() > 0 && overMemories(mouseX, mouseY)) {
            List<String> lines = new ArrayList<>();
            lines.add(Tidepool.tr("voyage.talk.heard", name()) + " · " + Tidepool.tr("journal.band." + talk().getString("Band")));
            for (Remembered r : rows) lines.add(r.text);
            T.tooltip(g, font, lines, mouseX, mouseY, width, height);
        }
    }

    /** One row of what makes their standing: the fit of your philosophy, their nature, then each memory. */
    private record Remembered(String text, int colour) {}

    /** Memory rows the left side shows at once, and how far down the list it is scrolled. */
    private static final int MEMORY_ROWS = HailLayout.MEMORY_ROWS;
    private int memoryScroll;

    private boolean overMemories(double mx, double my) {
        int y = frame().y() + HailLayout.MEMORIES;
        return mx >= left() && mx < left() + LEFT && my >= y && my < y + MEMORY_ROWS * 9;
    }

    private List<Remembered> remembered() {
        List<Remembered> out = new ArrayList<>();
        CompoundTag talk = talk();
        int fit = talk.getInt("Fit");
        if (fit != 0) out.add(new Remembered(signed(fit) + " " + Tidepool.tr(fit > 0 ? "voyage.talk.fit_good" : "voyage.talk.fit_bad",
                Tidepool.tr("philosophy." + talk.getString("Philosophy"))), fit > 0 ? GOOD : WARN));
        int nature = talk.getInt("Nature");
        if (nature != 0) out.add(new Remembered(signed(nature) + " " + Tidepool.tr("voyage.talk.nature"), nature > 0 ? GOOD : WARN));
        for (Tag t : talk.getList("Memories", Tag.TAG_COMPOUND)) {
            CompoundTag m = (CompoundTag) t;
            int value = (int) Math.round(m.getDouble("Value"));
            String key = "primordia.ui.voyage.heard." + m.getString("What");
            StringBuilder line = new StringBuilder(signed(value)).append(" ").append(I18n.exists(key) ? I18n.get(key) : m.getString("What"));
            // Which way it is wearing off, if it is.
            if (m.getBoolean("Fading")) line.append(m.getDouble("Value") > 0 ? " ↓" : " ↑");
            if (m.getBoolean("Capped")) line.append(" · ").append(Tidepool.tr("voyage.talk.at_limit"));
            if (!m.getString("By").isEmpty()) line.append(" · ").append(m.getString("By"));
            out.add(new Remembered(line.toString(), value > 0 ? GOOD : value < 0 ? WARN : T.muted()));
        }
        return out;
    }

    private static String signed(int n) {
        return n > 0 ? "+" + n : n < 0 ? String.valueOf(n) : "·";
    }

    private int wrap(GuiGraphics g, String s, int x, int y, int w, int colour, int most) {
        for (var line : font.split(Component.literal(s), w)) {
            if (most-- <= 0) break;
            g.drawString(font, line, x, y, colour, false);
            y += 9;
        }
        return y;
    }

    /** A number from a name, the same every time: for the stars of a backdrop and an empire's mark. */
    private static int hash(String s, int i) {
        int h = s.hashCode() * 31 + i * 0x9E3779B9;
        h ^= h >>> 15;
        h *= 0x2C1B3C6D;
        h ^= h >>> 12;
        return h & 0x7FFFFFFF;
    }

    /**
     * The left side, top: the speaker, alive, in front of where the call comes from. From orbit or from afar that is
     * the bridge of one of their ships, with their star in its window; at a Trade Post it is their city under the
     * planet's sky. Their colour is in the lights, and their mark, made from their name, hangs in the corner.
     */
    private void stage(GuiGraphics g, int mx, int my) {
        CompoundTag about = data.getCompound("About");
        int x = left(), y = frame().y() + 24, w = LEFT, h = STAGE_H;
        int colour = 0xFF000000 | about.getInt("Colour");
        String id = data.getString("Empire");
        Mood mood = mood();
        boolean aboard = data.getString("Planet").startsWith("#") || remote();
        T.card(g, x - 1, y - 1, w + 2, h + 2);
        g.enableScissor(x, y, x + w, y + h);
        if (aboard) {
            // Space through the window, then the bridge round it.
            g.fillGradient(x, y, x + w, y + h, 0xFF040813, 0xFF0A1630);
            for (int i = 0; i < 46; i++) {
                int sx = x + hash(id, i) % w, sy = y + hash(id, i + 100) % (h - 30);
                int twinkle = (int) (Math.sin(Util.getMillis() / 600.0 + i) * 40);
                g.fill(sx, sy, sx + 1, sy + 1, ((150 + twinkle + hash(id, i + 200) % 60) << 24) | 0xE8F0FF);
            }
            // Their world's limb, low in the window, in their colour.
            int cx = x + w - 34, cy = y + h + 26, r = 62;
            for (int dy = -r; dy <= 0; dy++) {
                int half = (int) Math.sqrt(r * r - dy * dy);
                g.fill(cx - half, cy + dy, cx + half, cy + dy + 1, Tidepool.mix(Tidepool.darken(colour), 0xFF0A1630, 0.35 + 0.3 * (-dy / (double) r)));
            }
            g.fill(x, y, x + w, y + 5, 0xFF161D2B);
            g.fill(x, y + 5, x + w, y + 6, Tidepool.darken(colour));
            for (int i = 0; i <= 3; i++) g.fill(x + i * (w - 3) / 3, y, x + i * (w - 3) / 3 + 3, y + h, 0xFF161D2B);
            // The console under the window, with lights in their colour that run faster when they are pleased or afraid.
            g.fillGradient(x, y + h - 16, x + w, y + h, 0xFF1B2436, 0xFF0D121D);
            double beat = Util.getMillis() / (mood == Mood.PLEASED || mood == Mood.AFRAID ? 140.0 : 420.0);
            for (int i = 0; i < 12; i++) {
                boolean on = (hash(id, i + 300) + (long) beat) % 3 != 0;
                g.fill(x + 8 + i * 12, y + h - 9, x + 14 + i * 12, y + h - 6, on ? (mood == Mood.HOSTILE ? 0xFFFF6A4A : colour) : 0xFF2A3447);
            }
        } else {
            // Their city under the planet's sky: towers in their colour's shade, with lit windows.
            g.fillGradient(x, y, x + w, y + h, Tidepool.mix(0xFF16233F, colour, 0.18), Tidepool.mix(0xFF5B6E8E, colour, 0.3));
            for (int layer = 0; layer < 2; layer++) {
                int shade = Tidepool.mix(Tidepool.darken(colour), 0xFF0C1220, layer == 0 ? 0.55 : 0.8);
                for (int i = 0, tx = x - 4; tx < x + w; i++) {
                    int tw = 9 + hash(id, i + layer * 50) % 12, th = 18 + hash(id, i + 400 + layer * 50) % (layer == 0 ? 44 : 26);
                    g.fill(tx, y + h - th, tx + tw, y + h, shade);
                    for (int k = 0; k < th / 7 && layer == 1; k++)
                        if (hash(id, i * 16 + k) % 3 == 0) g.fill(tx + 2 + (hash(id, i + k) % Math.max(1, tw - 5)), y + h - th + 3 + k * 7, tx + 4 + (hash(id, i + k) % Math.max(1, tw - 5)), y + h - th + 5 + k * 7, 0xFFFFE9A8);
                    tx += tw + 1 + hash(id, i + 800) % 3;
                }
            }
            g.fill(x, y + h - 10, x + w, y + h, 0xFF10151F);
        }
        // Their mark: five by five, the same on both sides, from their name.
        g.fill(x + 4, y + 9, x + 20, y + 25, 0xC0101622);
        for (int c = 0; c < 3; c++) for (int r = 0; r < 5; r++)
            if (hash(id, 900 + c * 5 + r) % 5 < 3) for (int col : new int[]{c, 4 - c})
                g.fill(x + 5 + col * 3, y + 10 + r * 3, x + 7 + col * 3, y + 12 + r * 3, colour);
        if (body != null) speaker(g, body, mood, x, y + 6, x + w, y + h - (aboard ? 8 : 2), mx, my, id.hashCode());
        // Anger reddens the edges; fear dims the room.
        if (mood == Mood.HOSTILE) {
            int a = (int) (40 + 25 * Math.sin(Util.getMillis() / 350.0));
            g.fillGradient(x, y, x + w, y + 22, (a << 24) | 0xFF3020, 0x00FF3020);
            g.fillGradient(x, y + h - 22, x + w, y + h, 0x00FF3020, (a << 24) | 0xFF3020);
        } else if (mood == Mood.AFRAID) g.fill(x, y, x + w, y + h, 0x30000010);
        g.disableScissor();
        String word = Tidepool.tr("voyage.talk.mood." + mood.id);
        int cw = font.width(word) + 8;
        g.fill(x + w - cw - 2, y + h - 13, x + w - 2, y + h - 2, 0xD0101622);
        g.drawString(font, word, x + w - cw + 2, y + h - 11, moodColour(mood), false);
    }

    /**
     * The speaker in its mood. Pleased, it bounces; warm, it sways and watches you; wary, it stands a little turned;
     * cold, it turns away with half-shut eyes; hostile, it looms and glares; afraid, it shrinks back and trembles.
     * While it speaks it nods with the words.
     */
    private void speaker(GuiGraphics g, Genome genome, Mood mood, int x0, int y0, int x1, int y1, int mx, int my, long seed) {
        double t = Util.getMillis() / 1000.0;
        double cx = (x0 + x1) / 2.0, cy = y0 + (y1 - y0) * 0.4;
        double lookYaw = Math.max(-0.6, Math.min(0.6, (mx - cx) / 150.0)), lookPitch = Math.max(-0.3, Math.min(0.3, (my - cy) / 200.0));
        float turn = (float) Math.max(-25, Math.min(25, (mx - cx) / 8.0)), pitch = 9, scale = 1;
        double dx = 0, dy = 0;
        Quirks.Eye eyes = null;
        switch (mood) {
            case PLEASED -> {
                dy = -Math.abs(Math.sin(t * 5.5)) * 4;
                eyes = Quirks.Eye.HAPPY;
            }
            case WARM -> dy = Math.sin(t * 2) * 1.2;
            case WARY -> {
                turn = turn * 0.4f - 14;
                lookYaw *= 0.6;
            }
            case COLD -> {
                turn = -30;
                lookYaw = -0.35;
                lookPitch = 0.05;
                eyes = Quirks.Eye.HALF;
            }
            case HOSTILE -> {
                scale = 1.12f;
                pitch = 15;
                dx = Math.sin(t * 1.4) * 1.5;
                eyes = Quirks.Eye.ANGRY;
            }
            case AFRAID -> {
                scale = 0.88f;
                dx = Math.sin(t * 41) * 0.7;
                dy = 2;
                turn = turn * 0.3f + 12;
                pitch = 5;
            }
        }
        if (speaking()) lookPitch += Math.sin(t * 15) * 0.07;
        float feet = y1 - (y1 - y0) * 0.12f;
        g.pose().pushPose();
        g.pose().translate(cx + dx, feet + dy, 0);
        g.pose().scale(scale, scale, 1);
        g.pose().translate(-cx, -feet, 0);
        CreaturePortrait.draw(g, genome, x0, y0, x1, y1, CreaturePortrait.FRONT - turn, pitch, false, new FaceInput(lookYaw, lookPitch, seed, false, mood == Mood.PLEASED).withEyes(eyes));
        g.pose().popPose();
    }

    /** The left side, under the speaker: who they are, how your town stands with them, what stands next and what they remember. */
    private void standing(GuiGraphics g) {
        CompoundTag about = data.getCompound("About");
        int x = left(), y = frame().y() + 24 + STAGE_H + 4;
        g.fill(x, y + 1, x + 6, y + 7, 0xFF000000 | about.getInt("Colour"));
        g.drawString(font, Tidepool.fit(font, about.getString("Name"), LEFT - 9), x + 9, y, T.head(), false);
        y += 10;
        g.drawString(font, Tidepool.fit(font, about.getString("Trait") + (about.getBoolean("Core") ? "" : " · " + GalaxyMapScreen.starCount(about.getInt("Stars"))), LEFT), x, y, T.muted(), false);
        y += 11;
        String stance = data.getString("Stance");
        int meter = data.getInt("Meter");
        g.drawString(font, Tidepool.tr("voyage.hail.meter", Tidepool.tr("voyage.stance." + stance.toLowerCase(Locale.ROOT)), (meter > 0 ? "+" : "") + meter), x, y, stanceColour(stance), false);
        // The change just made floats off the line for a moment: what was really added, or that nothing was.
        long since = Util.getMillis() - movedAt;
        if ((moved != 0 || noEffect) && since < 2200) {
            int alpha = (int) (255 * Math.min(1, (2200 - since) / 600.0));
            int colour = moved > 0 ? GOOD : moved < 0 ? WARN : T.muted();
            String text = moved != 0 ? (moved > 0 ? "+" : "") + moved : Tidepool.tr("voyage.talk.no_effect");
            if (alpha > 8) Tidepool.right(g, font, text, x + LEFT, y - (int) (since / 300), (alpha << 24) | (colour & 0xFFFFFF), false);
        } else if (!talk().getString("Band").isEmpty()) {
            Tidepool.right(g, font, Tidepool.tr("journal.band." + talk().getString("Band")), x + LEFT, y, T.muted(), false);
        }
        y += 10;
        T.bar(g, x, y, LEFT, (meter + 100) / 200.0, stanceColour(stance));
        List<CompoundTag> next = talk().getList("Next", Tag.TAG_COMPOUND).stream().map(CompoundTag.class::cast).toList();
        for (CompoundTag s : next) {
            if (s.getString("Id").equals("parties")) continue;
            int tx = x + 1 + (int) Math.round((LEFT - 2) * (s.getInt("At") + 100) / 200.0);
            boolean bad = s.getString("Id").equals("declares") || s.getString("Id").equals("breaks");
            g.fill(tx, y - 1, tx + 1, y + 6, bad ? WARN : GOOD);
        }
        y += 8;
        if (war() && !about.getBoolean("Core") && next.isEmpty()) g.drawString(font, Tidepool.fit(font, Tidepool.tr("voyage.envoy.beaten", data.getInt("Beaten"), EmpireRules.PARTIES_TO_PEACE), LEFT), x, y, WARN, false);
        for (int i = 0; i < next.size(); i++) {
            CompoundTag s = next.get(i);
            boolean bad = s.getString("Id").equals("declares") || s.getString("Id").equals("breaks");
            g.drawString(font, Tidepool.fit(font, Tidepool.tr("voyage.talk.next." + s.getString("Id"), s.getInt("Away"), s.getInt("At")), LEFT), x, y + i * 9, bad ? WARN : T.text(), false);
        }
        y = frame().y() + HailLayout.MEMORIES;
        List<Remembered> rows = remembered();
        memoryScroll = Math.max(0, Math.min(memoryScroll, rows.size() - MEMORY_ROWS));
        if (rows.isEmpty()) g.drawString(font, Tidepool.fit(font, Tidepool.tr("voyage.talk.heard_none"), LEFT), x, y, T.muted(), false);
        for (int i = 0; i < MEMORY_ROWS && memoryScroll + i < rows.size(); i++) {
            Remembered r = rows.get(memoryScroll + i);
            g.drawString(font, Tidepool.fit(font, r.text, LEFT - (rows.size() > MEMORY_ROWS ? 6 : 0)), x, y + i * 9, r.colour, false);
        }
        if (rows.size() > MEMORY_ROWS) Tidepool.right(g, font, memoryScroll + MEMORY_ROWS < rows.size() ? "▾" : "▴", x + LEFT, y, T.muted(), false);
    }

    /** What the speaker says, written out as it is said. */
    private void words(GuiGraphics g, int x, int y, int w) {
        T.card(g, x, y, w, SAY_H);
        int colour = 0xFF000000 | data.getCompound("About").getInt("Colour");
        g.fill(x + 3, y + 4, x + 5, y + SAY_H - 4, colour);
        int shown = shown(), drawn = 0, ly = y + 5;
        for (FormattedCharSequence line : font.split(Component.literal(said), w - 16)) {
            StringBuilder sb = new StringBuilder();
            line.accept((i, style, cp) -> { sb.appendCodePoint(cp); return true; });
            String s = sb.toString();
            int take = Math.max(0, Math.min(s.length(), shown - drawn));
            if (take > 0) g.drawString(font, s.substring(0, take), x + 9, ly, T.cardText(), false);
            drawn += s.length() + 1;
            ly += 9;
            if (ly > y + SAY_H - 10) break;
        }
        if (!speaking() && (Util.getMillis() / 500) % 2 == 0) g.fill(x + w - 8, y + SAY_H - 7, x + w - 5, y + SAY_H - 4, T.cardMuted());
    }

    private void trade(GuiGraphics g, int x, int w) {
        int y = top();
        // Spice trades through the ship's hold, as in Spore: with no ship near, the rows say so and nothing else changes.
        boolean near = !data.contains("HoldNear") || data.getBoolean("HoldNear");
        var relic = relic();
        String line = Tidepool.tr(!near ? "voyage.envoy.bring_ship" : data.getBoolean("Trades") ? "voyage.envoy.legend" : "voyage.talk.no_trade");
        boolean warns = !near || !data.getBoolean("Trades");
        // A relic's row takes the line's place under the board, so a warning goes over it.
        if (!relic.isEmpty() && warns) g.drawString(font, Tidepool.fit(font, line, w), x, y, WARN, false);
        else {
            g.drawString(font, Tidepool.tr("voyage.envoy.col_spice"), x + 14, y, T.muted(), false);
            g.drawString(font, Tidepool.tr("voyage.envoy.col_held"), x + HailLayout.HOLD_X, y, T.muted(), false);
            g.drawString(font, Tidepool.tr("voyage.envoy.col_pays", SpiceRules.LOT), x + HailLayout.PAYS_X, y, T.muted(), false);
        }
        y += 10;
        String own = data.getString("Native"), craved = data.getString("Craves");
        for (Row r : rows()) {
            if (r.spice.id.equals(picked)) g.fill(x, y, x + w - (r.spice.id.equals(own) ? BUY_W + 2 : 0), y + ROW - 1, 0x40F2C14E);
            g.fill(x + 2, y + 2, x + 10, y + 10, 0xFF12263E);
            g.fill(x + 3, y + 3, x + 9, y + 9, 0xFF000000 | r.spice.colour);
            g.drawString(font, Tidepool.fit(font, spiceName(r.spice), HailLayout.HOLD_X - HailLayout.NAME_X - 4), x + HailLayout.NAME_X, y + 2, r.held > 0 ? T.text() : T.muted(), false);
            g.drawString(font, near ? String.valueOf(r.held) : "—", x + HailLayout.HOLD_X, y + 2, r.held >= SpiceRules.LOT ? T.text() : T.muted(), false);
            int col = r.spice.id.equals(own) ? WARN : r.spice.id.equals(craved) ? GOOD : T.text();
            g.drawString(font, r.pays == 0 ? "—" : Tidepool.number(r.pays) + (r.glut > 0 ? " ↓" : ""), x + HailLayout.PAYS_X, y + 2, r.pays == 0 ? T.muted() : col, false);
            y += ROW;
        }
        if (relic.isEmpty()) {
            g.drawString(font, Tidepool.fit(font, line, w), x, frame().y() + HailLayout.legend(rows().size()), warns ? WARN : T.muted(), false);
            return;
        }
        if (picked.equals(RELIC)) g.fill(x, y, x + w, y + ROW - 1, 0x40F2C14E);
        g.fill(x + 3, y + 3, x + 9, y + 9, 0xFFF2C14E);
        g.drawString(font, Tidepool.fit(font, relic.getHoverName().getString(), HailLayout.PAYS_X - HailLayout.NAME_X - 4), x + HailLayout.NAME_X, y + 2, T.text(), false);
        g.drawString(font, Tidepool.number(relicPrice()), x + HailLayout.PAYS_X, y + 2, T.text(), false);
    }

    private void diplomacy(GuiGraphics g, int x, int w) {
        if (!choosing.isEmpty()) {
            wrap(g, Tidepool.tr("voyage.deal.choose." + choosing, name()), x, top() + 5 * OPTION_H + 1, w, T.muted(), 2);
            return;
        }
        Option shown = null;
        for (var e : optionButtons.entrySet()) if (e.getKey().isHoveredOrFocused()) shown = e.getValue();
        int y = top() + 5 * OPTION_H + 1;
        // A star and an embassy are the town's, so its fund pays for them when whoever asks may spend it.
        String fund = data.getString("TownName").isEmpty() ? "" : Tidepool.tr(data.getBoolean("Spends") ? "voyage.hail.fund_pays" : "voyage.hail.fund", Tidepool.money(data.getInt("Fund")));
        if (shown == null) {
            y = wrap(g, Tidepool.tr("voyage.talk.point"), x, y, w, T.muted(), fund.isEmpty() ? 2 : 1);
            if (!fund.isEmpty()) g.drawString(font, Tidepool.fit(font, fund, w), x, y, T.muted(), false);
            return;
        }
        boolean towns = !fund.isEmpty() && shown.why.isEmpty() && (shown.act.equals("embassy") || shown.act.equals("star"));
        // Two lines fit under the options. Why it can't be done matters most: when that needs both, it has them.
        String why = shown.why.isEmpty() ? "" : Character.toUpperCase(shown.why.charAt(0)) + shown.why.substring(1);
        if (!why.isEmpty() && font.split(Component.literal(why), w).size() > 1) {
            wrap(g, why, x, y, w, WARN, 2);
            return;
        }
        y = wrap(g, shown.line, x, y, w, T.text(), shown.why.isEmpty() && !towns ? 2 : 1);
        if (!why.isEmpty()) wrap(g, why, x, y, w, WARN, 1);
        else if (towns) g.drawString(font, Tidepool.fit(font, fund, w), x, y, T.muted(), false);
    }

    /** What they answered to the last question, beside the questions. */
    private void told(GuiGraphics g, int x, int w) {
        CompoundTag told = talk().getCompound("Told");
        int y = top() + 1;
        List<CompoundTag> rows = told.getList("Rows", Tag.TAG_COMPOUND).stream().map(CompoundTag.class::cast).toList();
        switch (told.getString("Kind")) {
            case "self" -> {
                CompoundTag mind = told.getCompound("Mind");
                if (mind.contains("Arms")) {
                    y = wrap(g, Tidepool.tr("voyage.talk.self_means", mind.getInt("Arms"), mind.getInt("Strength")), x, y, w, T.text(), 2) + 2;
                    String q = mind.getString("Quirk");
                    if (!q.equals("none") && !q.isEmpty())
                        y = wrap(g, Tidepool.tr("voyage.talk.self_quirk", Tidepool.tr("voyage.quirk." + q), Tidepool.tr("voyage.quirk_about." + q)), x, y, w, T.muted(), 2) + 2;
                }
                for (CompoundTag r : rows) {
                    if (y > foot() + 8) break;
                    int by = r.getInt("By");
                    String key = "primordia.ui.voyage.heard." + r.getString("Deed");
                    g.drawString(font, Tidepool.fit(font, (by > 0 ? "+" : "") + by + " " + (I18n.exists(key) ? I18n.get(key) : r.getString("Deed")), w), x, y, by > 0 ? GOOD : WARN, false);
                    y += 10;
                }
                if (rows.isEmpty()) y = wrap(g, Tidepool.tr("voyage.talk.self_none"), x, y, w, T.text(), 3) + 2;
                if (told.getInt("Gifts") != 100 && y <= foot() + 8) { g.drawString(font, Tidepool.fit(font, Tidepool.tr("voyage.talk.self_gifts", told.getInt("Gifts")), w), x, y, T.muted(), false); y += 10; }
            }
            case "neighbours" -> {
                if (rows.isEmpty()) wrap(g, Tidepool.tr("voyage.talk.neighbours_none"), x, y, w, T.muted(), 3);
                for (CompoundTag r : rows) {
                    String stance = r.getString("Stance");
                    g.fill(x, y + 1, x + 6, y + 7, 0xFF000000 | r.getInt("Colour"));
                    g.drawString(font, Tidepool.fit(font, r.getString("Name"), w - 9), x + 9, y, r.getBoolean("Met") ? T.text() : T.muted(), false);
                    g.drawString(font, Tidepool.fit(font, Tidepool.tr("voyage.stance." + stance.toLowerCase(Locale.ROOT)) + (r.getBoolean("Met") ? "" : " · " + Tidepool.tr("voyage.talk.not_met")), w - 9), x + 9, y + 9, stanceColour(stance), false);
                    y += 20;
                    if (y > foot()) break;
                }
            }
            case "wars" -> {
                if (rows.isEmpty()) wrap(g, Tidepool.tr("voyage.talk.wars_none"), x, y, w, T.muted(), 3);
                for (CompoundTag r : rows) {
                    if (y > foot()) break;
                    y = wrap(g, "· " + newsLine(r), x, y, w, T.text(), 3) + 2;
                }
            }
            case "craves" -> {
                Spice s = Spice.byId(told.getString("Spice")).orElse(null);
                if (s == null) break;
                g.fill(x, y, x + 10, y + 10, 0xFF12263E);
                g.fill(x + 1, y + 1, x + 9, y + 9, 0xFF000000 | s.colour);
                g.drawString(font, Tidepool.fit(font, spiceName(s), w - 14), x + 14, y + 1, T.head(), false);
                y = wrap(g, Tidepool.tr("voyage.talk.craves_gift", told.getInt("Gift")), x, y + 14, w, GOOD, 2);
                wrap(g, Tidepool.tr("voyage.talk.craves_pays"), x, y + 2, w, T.text(), 3);
            }
            case "stars" -> {
                g.drawString(font, Tidepool.fit(font, GalaxyMapScreen.starCount(told.getInt("Stars")) + " · " + Tidepool.tr("voyage.talk.stars_marked"), w), x, y, T.muted(), false);
                y += 12;
                for (CompoundTag r : rows) {
                    g.drawString(font, Tidepool.fit(font, r.getString("Name") + (r.getBoolean("Home") ? " · " + Tidepool.tr("voyage.talk.stars_home") : ""), w), x, y, T.text(), false);
                    g.drawString(font, Tidepool.tr("voyage.talk.stars_far", r.getInt("Far")), x, y + 9, T.muted(), false);
                    y += 20;
                    if (y > foot()) break;
                }
            }
            default -> wrap(g, Tidepool.tr("voyage.talk.ask_hint"), x, y, w, T.muted(), 4);
        }
    }

    /** What a thing for sale is, and why it can't be bought now. */
    private String tip(Good q) {
        String about = q.apart() ? Tidepool.tr("voyage.yard." + q.id + "_tip") : q.tool() != null ? q.tool().description : !q.gear().isEmpty() ? GearClient.about(q.gear()) : q.ship == null ? dev.primordia.core.voyage.ship.Modules.get(q.id).map(v -> v.description()).orElse("") : Tidepool.tr("voyage.yard.ship_tip");
        return q.no.isEmpty() || q.no.equals("yard_had") ? about : about + "\n" + I18n.get("primordia.msg.voyage.hail.no." + q.no, name());
    }

    private void yard(GuiGraphics g, int x, int w) {
        var maker = dev.primordia.core.voyage.ship.Makers.get(yard().getString("Maker"));
        String shut = yard().getString("Shut");
        List<Good> goods = goods();
        if (goods.isEmpty() || maker.isEmpty()) {
            g.drawString(font, Tidepool.tr("voyage.yard.none"), x, top() + 4, T.muted(), false);
            return;
        }
        g.drawString(font, Tidepool.fit(font, shut.isEmpty() ? Tidepool.tr("voyage.yard.licences", maker.get().name()) : I18n.get("primordia.msg.voyage.hail.no." + shut, name()), w - 70), x, top(), shut.isEmpty() ? T.head() : WARN, false);
        Tidepool.right(g, font, Tidepool.tr("money.have", Tidepool.money(data.getInt("Balance"))), x + w, top(), T.muted(), false);
        var skin = dev.primordia.core.voyage.ship.ModuleSkin.current();
        int trim = data.getCompound("About").getInt("Colour");
        for (int i = 0; i < goods.size(); i++) {
            Good q = goods.get(i);
            int y = goodY(goods, i);
            if (y < 0) continue;
            boolean ok = open(q) || q.no.equals("yard_had") && (q.tool() != null || !q.gear().isEmpty() || shut.isEmpty());
            if (q == Good.TOOLS) {
                g.drawString(font, Tidepool.tr("voyage.yard.tools"), x, y + 3, T.head(), false);
            } else if (q == Good.GEAR) {
                g.drawString(font, Tidepool.tr("voyage.yard.gear"), x, y + 3, T.head(), false);
            } else if (!q.gear().isEmpty()) {
                g.renderItem(q.gear(), x - 1, y - 2);
                g.drawString(font, Tidepool.fit(font, q.gear().getHoverName().getString(), w - PRICE_W - 22), x + 17, y + 3, ok ? T.text() : T.muted(), false);
            } else if (q.apart()) {
                g.drawString(font, Tidepool.fit(font, Tidepool.tr("voyage.yard." + q.id), w - PRICE_W - 6), x + 1, y + 3, ok ? T.text() : T.muted(), false);
            } else if (q.tool() != null) {
                BeltClient.thumb(g, q.tool(), x + 7, y + 6, 12, trim, -1);
                g.drawString(font, Tidepool.fit(font, q.tool().title, w - PRICE_W - 22), x + 17, y + 3, ok ? T.text() : T.muted(), false);
            } else if (q.ship == null) {
                var v = dev.primordia.core.voyage.ship.Modules.get(q.id).orElse(null);
                BeltClient.thumb(g, skin.faces(q.id), ShipClient.ShipRenderer.modules(), skin.sheet(), x + 7, y + 6, 12, trim, -1);
                g.drawString(font, Tidepool.fit(font, v == null ? q.id : v.name(), w - PRICE_W - 22), x + 17, y + 3, ok ? T.text() : T.muted(), false);
            } else {
                T.card(g, x, y, w - PRICE_W - 4, SHIP_H - 1);
                BeltClient.thumb(g, dev.primordia.core.voyage.ShipMesh.model(q.ship).faces(), ShipClient.ShipRenderer.modules(), skin.sheet(), x + 14, y + 10, 18, trim, -1);
                var st = dev.primordia.core.voyage.ship.ShipStats.of(q.ship);
                g.drawString(font, Tidepool.fit(font, q.ship.name(), w - PRICE_W - 36), x + 28, y + 2, T.head(), false);
                g.drawString(font, Tidepool.fit(font, Tidepool.tr("voyage.yard.ship_line", q.ship.shipClass(), st.seats(), st.cargo()), w - PRICE_W - 36), x + 28, y + 11, T.muted(), false);
            }
        }
        if (yardMostScroll() > 0) Tidepool.right(g, font, yardScroll < yardMostScroll() ? "▼" : "▲", x + w, foot() + Tidepool.BUTTON_H - 9, T.muted(), false);
    }

    private void jobs(GuiGraphics g, int x, int w) {
        List<CompoundTag> jobs = war() ? List.of() : jobs();
        if (jobs.isEmpty()) g.drawString(font, Tidepool.tr(war() ? "voyage.hail.jobs_war" : "voyage.hail.no_jobs"), x, top() + 4, T.muted(), false);
        for (int i = 0; i < Math.min(3, jobs.size()); i++) {
            CompoundTag j = jobs.get(i);
            int y = top() + i * JOB_H, have = j.getInt("Have"), need = j.getInt("Need");
            T.card(g, x, y, w, JOB_H - 3);
            if (j.getBoolean("Helps")) g.fill(x + 1, y + 2, x + 3, y + JOB_H - 5, HELPS);
            String text = j.getString("Text");
            g.drawString(font, Tidepool.fit(font, jobLine(j), w - (town() ? 78 : 94)), x + 7, y + 6, T.cardHead(), false);
            g.drawString(font, have + " / " + need, x + 7, y + 18, have >= need ? 0xFF2F7A3A : T.cardText(), false);
            String pay = town() ? Tidepool.money(j.getInt("Pay")) : Tidepool.tr("voyage.hail.pay_standing", Tidepool.money(j.getInt("Pay")), j.getInt("Standing"));
            boolean late = j.contains("Left");
            if (late) pay = Tidepool.tr(j.getInt("Left") == 1 ? "voyage.job.last_day" : "voyage.job.left", j.getInt("Left")) + " · " + pay; // days of play left
            g.drawString(font, Tidepool.fit(font, pay, w - 118), x + 44, y + 18, late && j.getInt("Left") == 1 ? 0xFFA0402A : T.cardMuted(), false);
            if (!text.isEmpty() && jobs.size() == 1) wrap(g, text, x + 2, y + JOB_H + 1, w - 4, T.text(), 7); // a written favour comes alone, with room under it
        }
    }

    /** A hunt's clues under the cursor, in full: the card has room for its line only. */
    private void clueTip(GuiGraphics g, int mouseX, int mouseY, int x, int w) {
        List<CompoundTag> jobs = war() ? List.of() : jobs();
        for (int i = 0; i < Math.min(3, jobs.size()); i++) {
            int y = top() + i * JOB_H;
            if (mouseX < x || mouseX >= x + w - 66 || mouseY < y || mouseY >= y + JOB_H - 3) continue;
            List<String> clues = ClueLines.of(jobs.get(i));
            CompoundTag j = jobs.get(i);
            if (clues.isEmpty() && !j.getString("Text").isEmpty() && jobs.size() > 1) { // a chain's step among others: its words on hover
                List<String> lines = new ArrayList<>();
                if (j.contains("Ways")) lines.add(Tidepool.tr("voyage.job.ways", Tidepool.tr("philosophy." + j.getString("Ways"))));
                if (j.contains("ChainTitle")) lines.add(Tidepool.tr("voyage.job.chain", j.getString("ChainTitle"), j.getInt("ChainStep") + 1, j.getInt("ChainSteps")));
                for (var l : font.split(Component.literal(j.getString("Text")), 200)) {
                    StringBuilder b = new StringBuilder();
                    l.accept((idx, style, cp) -> { b.appendCodePoint(cp); return true; });
                    lines.add(b.toString());
                }
                if (j.getBoolean("Helps")) lines.add(Tidepool.tr("voyage.job.helps"));
                Tidepool.tooltip(g, font, lines, mouseX, mouseY, width, height);
                return;
            }
            if (clues.isEmpty()) {
                if (j.getBoolean("Helps")) Tidepool.tooltip(g, font, List.of(Tidepool.tr("voyage.job.helps")), mouseX, mouseY, width, height);
                return;
            }
            List<String> lines = new ArrayList<>();
            lines.add(Tidepool.tr("voyage.hunt.clues"));
            for (String c : clues) lines.add("· " + c);
            lines.add(Tidepool.tr("voyage.hunt.map_hint"));
            Tidepool.tooltip(g, font, lines, mouseX, mouseY, width, height);
            return;
        }
    }

    // ---- for development screenshots (DevShots) ----------------------------------------------------------------

    void devTab(int i) {
        topic = Topic.values()[i];
        rebuildWidgets();
    }

    /** The place of a call from this empire, for the HUD and the map to answer it. */
    static String callPlace(String empire) {
        return Talks.CALL + empire;
    }
}
