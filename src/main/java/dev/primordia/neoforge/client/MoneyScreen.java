package dev.primordia.neoforge.client;

import dev.primordia.neoforge.client.ui.Theme;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.client.ui.TidepoolButton;
import dev.primordia.neoforge.money.MoneyPayloads;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

import javax.annotation.Nullable;
import java.util.List;
import java.util.UUID;

/**
 * Your purse, and your town's fund. On the first tab: what you have, the players near enough to pay (a second press
 * confirms), and emeralds to change at a Trade Post. On the second: the town's fund, paying into it, and every move in
 * or out of it with who made it; its leader can pay some out to a member there. The server sends every number and checks every move.
 */
public class MoneyScreen extends Screen {
    private static final Theme T = Theme.VOYAGE;
    private static final int W = 300, H = 212, TAB_W = 84, TAB_H = 16, BOX_W = 74, ROW = 22, LINE = 11;
    /** Ticks between looks at who is near. */
    private static final int LOOK = 40;

    /** The screen to go back to and the tab to show, for the answer to {@link #ask}. */
    @Nullable private static Screen askedFrom;
    private static boolean askedFund;

    @Nullable private final Screen parent;
    private CompoundTag data;
    private boolean fund;
    private EditBox amount;
    private int scroll, ticks;
    /** The member the fund would pay, by their place in the list. */
    private int member;
    /** The player whose Pay button was pressed once, for the amount that is typed. */
    @Nullable private UUID armed;

    MoneyScreen(CompoundTag data, @Nullable Screen parent, boolean fund) {
        super(Component.literal(Tidepool.tr("money.title")));
        this.data = data;
        this.parent = parent;
        this.fund = fund && data.contains("Town");
    }

    /** Asks the server for the purse, to open over {@code from}. */
    static void ask(@Nullable Screen from) {
        askedFrom = from;
        askedFund = false;
        send("open", MoneyPayloads.Act.NOBODY, 0);
    }

    /** The same, on the town's fund. */
    static void askFund(@Nullable Screen from) {
        ask(from);
        askedFund = true;
    }

    static void open(CompoundTag data) {
        Minecraft mc = Minecraft.getInstance();
        // Only over the screen that asked: if it has closed since, nothing opens.
        if (mc.screen != askedFrom) return;
        mc.setScreen(new MoneyScreen(data, askedFrom, askedFund));
        askedFrom = null;
    }

    void refresh(CompoundTag next) {
        if (next.equals(data)) return;
        // The members and what there is to pay may have changed under a pressed button.
        if (next.getInt("Balance") != data.getInt("Balance") || next.getInt("Fund") != data.getInt("Fund") || !next.getList("Members", Tag.TAG_COMPOUND).equals(data.getList("Members", Tag.TAG_COMPOUND))) armed = null;
        data = next;
        remake();
    }

    private static void send(String act, UUID to, int n) {
        PacketDistributor.sendToServer(new MoneyPayloads.Act(act, to, n));
    }

    private Tidepool.Rect frame() {
        return Tidepool.frame(width, height, W, H);
    }

    private int left() { return frame().x() + 12; }

    private int wide() { return frame().w() - 24; }

    private int top() { return frame().y() + 46; }

    private int bottom() { return frame().bottom() - 10 - Tidepool.BUTTON_H; }

    /** What is typed in the amount box, or 0. */
    private int typed() {
        try {
            return amount == null || amount.getValue().isEmpty() ? 0 : Integer.parseInt(amount.getValue());
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private List<CompoundTag> list(String key) {
        return data.getList(key, Tag.TAG_COMPOUND).stream().map(CompoundTag.class::cast).toList();
    }

    /** The emeralds the change button changes: what is typed, or all that can be. */
    private int emeralds() {
        int most = Math.min(data.getInt("Emeralds"), data.getInt("Left"));
        return typed() > 0 ? Math.min(typed(), most) : most;
    }

    private int listTop() { return fund ? top() + 62 : top() + 50; }

    private int rows() { return Math.max(1, ((fund ? bottom() - 4 : bottom() - 40) - listTop()) / (fund ? LINE : ROW)); }

    // ---- widgets and input ------------------------------------------------------------------------------------

    private TidepoolButton button(String label, int x, int y, int w, boolean active, boolean primary, Runnable press) {
        TidepoolButton b = TidepoolButton.tide(Component.literal(label), q -> press.run()).bounds(x, y, w, Tidepool.BUTTON_H).theme(T).build();
        b.primary(primary);
        b.active = active;
        return addRenderableWidget(b);
    }

    /** A button that follows what is typed. */
    private record Live(TidepoolButton button, java.util.function.Supplier<String> label, java.util.function.BooleanSupplier open, java.util.function.BooleanSupplier main) {}

    private final List<Live> live = new java.util.ArrayList<>();

    @Override
    protected void init() {
        this.font = Tidepool.font();
        live.clear();
        String was = amount == null ? "" : amount.getValue();
        int x = left(), w = wide(), y = top() + 16;
        amount = new EditBox(font, x + 1, y + 2, BOX_W, 16, Component.literal(Tidepool.tr("money.amount_hint")));
        amount.setMaxLength(9);
        amount.setFilter(s -> s.chars().allMatch(c -> c >= '0' && c <= '9'));
        amount.setHint(Component.literal(Tidepool.tr("money.amount_hint")));
        amount.setValue(was);
        amount.setResponder(s -> { armed = null; update(); });
        addRenderableWidget(amount);
        button(Tidepool.tr("money.close"), x, bottom(), 80, true, false, this::onClose);
        scroll = Math.max(0, Math.min(scroll, list(fund ? "Log" : "Near").size() - rows()));
        if (fund) {
            live.add(new Live(button("", x + BOX_W + 8, y, 90, true, true, () -> send("fund", MoneyPayloads.Act.NOBODY, typed())), () -> Tidepool.tr("money.pay_in"), this::canPay, () -> true));
            if (data.getBoolean("PaysOut")) {
                List<CompoundTag> members = list("Members");
                member = Math.floorMod(member, members.size());
                UUID id = members.get(member).getUUID("Id");
                String name = members.get(member).getString("Name");
                button(Tidepool.fit(font, Tidepool.tr("money.pay_out_to", name), 118), x, top() + 38, 130, members.size() > 1, false, () -> {
                    member++;
                    armed = null;
                    remake();
                });
                live.add(new Live(button("", x + 134, top() + 38, w - 134, true, false, () -> {
                    boolean sure = id.equals(armed);
                    armed = sure ? null : id;
                    if (sure) send("payout", id, typed());
                    update();
                }), () -> id.equals(armed) ? Tidepool.tr("money.pay_out_sure") : Tidepool.tr("money.pay_out"), () -> typed() > 0 && typed() <= data.getInt("Fund"), () -> id.equals(armed)));
            }
            update();
            return;
        }
        List<CompoundTag> near = list("Near");
        for (int i = scroll; i < Math.min(near.size(), scroll + rows()); i++) {
            UUID id = near.get(i).getUUID("Id");
            String name = near.get(i).getString("Name");
            live.add(new Live(button("", x, listTop() + (i - scroll) * ROW, w, true, false, () -> {
                boolean sure = id.equals(armed);
                armed = sure ? null : id;
                if (sure) send("pay", id, typed());
                update();
            }), () -> id.equals(armed) ? Tidepool.tr("money.pay_sure", name, Tidepool.money(typed())) : Tidepool.tr("money.pay", name), this::canPay, () -> id.equals(armed)));
        }
        live.add(new Live(button("", x + w - 150, bottom(), 150, true, false, () -> send("emeralds", MoneyPayloads.Act.NOBODY, emeralds())),
                () -> Tidepool.tr("money.change", emeralds()), () -> data.getBoolean("Post") && emeralds() > 0, () -> false));
        update();
    }

    private boolean canPay() {
        return typed() > 0 && typed() <= data.getInt("Balance");
    }

    private void update() {
        for (Live l : live) {
            l.button.setMessage(Component.literal(Tidepool.fit(font, l.label.get(), l.button.getWidth() - 12)));
            l.button.active = l.open.getAsBoolean();
            l.button.primary(l.main.getAsBoolean());
        }
    }

    /** Lays the screen out again, with what was being typed. */
    private void remake() {
        boolean typing = amount != null && amount.isFocused();
        int at = typing ? amount.getCursorPosition() : 0;
        rebuildWidgets();
        if (!typing) return;
        setFocused(amount);
        amount.moveCursorTo(at, false);
    }

    @Override
    public void tick() {
        if (++ticks % LOOK == 0) send("look", MoneyPayloads.Act.NOBODY, 0);
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (data.contains("Town")) for (int i = 0; i < 2; i++) {
            int x = left() + i * (TAB_W + 3), y = top() - 21;
            if (mx < x || mx >= x + TAB_W || my < y || my >= y + TAB_H) continue;
            fund = i == 1;
            scroll = 0;
            armed = null;
            Tidepool.click();
            remake();
            return true;
        }
        return super.mouseClicked(mx, my, button);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double sx, double sy) {
        scroll -= (int) Math.signum(sy);
        remake(); // keeps the scroll inside the list
        return true;
    }

    @Override
    public void onClose() {
        if (minecraft == null) return;
        minecraft.setScreen(parent);
        if (parent instanceof HailScreen hail) hail.again();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    // ---- drawing ----------------------------------------------------------------------------------------------

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        Tidepool.scrim(g, width, height);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        renderBackground(g, mouseX, mouseY, partialTick);
        Tidepool.Rect f = frame();
        T.panel(g, f);
        T.titlePlate(g, font, fund ? Tidepool.tr("money.tab.fund") : getTitle().getString(), f.cx(), f.y() + 4);
        int x = left(), w = wide();
        if (data.contains("Town")) for (int i = 0; i < 2; i++) {
            int tx = x + i * (TAB_W + 3), ty = top() - 21;
            T.tab(g, tx, ty, TAB_W, TAB_H, fund == (i == 1));
            Tidepool.centred(g, font, Tidepool.tr(i == 0 ? "money.tab.purse" : "money.tab.fund"), tx + TAB_W / 2, ty + 4, fund == (i == 1) ? T.head() : T.muted(), false);
        }
        if (fund) fund(g, x, w);
        else purse(g, x, w);
        for (var r : renderables) r.render(g, mouseX, mouseY, partialTick);
    }

    private void purse(GuiGraphics g, int x, int w) {
        g.drawString(font, Tidepool.tr("money.have", Tidepool.money(data.getInt("Balance"))), x, top() + 2, T.head(), false);
        int near = list("Near").size();
        g.drawString(font, Tidepool.tr(near == 0 ? "money.nobody" : "money.near"), x, top() + 38, T.muted(), false);
        if (near > rows()) Tidepool.right(g, font, Tidepool.tr("money.scroll", scroll + 1, Math.min(near, scroll + rows()), near), x + w, top() + 38, T.muted(), false);
        int y = bottom() - 24;
        for (var line : font.split(Component.literal(Tidepool.tr(data.getBoolean("Post") ? "money.change_here" : "money.change_where", Tidepool.number(data.getInt("Left")))), w)) {
            g.drawString(font, line, x, y, T.muted(), false);
            y += 9;
        }
    }

    private void fund(GuiGraphics g, int x, int w) {
        g.drawString(font, Tidepool.fit(font, Tidepool.tr("money.fund_has", data.getString("Town"), Tidepool.money(data.getInt("Fund"))), w), x, top() + 2, T.head(), false);
        Tidepool.right(g, font, have(w - BOX_W - 106), x + w, top() + 22, T.muted(), false);
        if (!data.getBoolean("PaysOut")) g.drawString(font, Tidepool.fit(font, Tidepool.tr(data.getBoolean("Spends") ? "money.fund_yours" : "money.fund_theirs"), w), x, top() + 42, T.muted(), false);
        List<CompoundTag> log = list("Log");
        if (log.isEmpty()) g.drawString(font, Tidepool.tr("money.fund_empty"), x, listTop(), T.muted(), false);
        for (int i = scroll; i < Math.min(log.size(), scroll + rows()); i++) {
            CompoundTag m = log.get(i);
            int y = listTop() + (i - scroll) * LINE, n = m.getInt("Amount");
            g.drawString(font, Tidepool.tr("money.day", m.getLong("Day") + 1), x, y, T.muted(), false);
            Tidepool.right(g, font, (n > 0 ? "+" : "") + Tidepool.number(n), x + 92, y, n > 0 ? Tidepool.GOOD : Tidepool.BAD_LIGHT, false);
            String to = m.getString("To"), who = to.isEmpty() ? m.getString("Who") : Tidepool.tr("money.who_to", m.getString("Who"), to), why = reason(m.getString("Reason"));
            g.drawString(font, Tidepool.fit(font, who.isEmpty() ? why : why + " · " + who, w - 100), x + 100, y, T.text(), false);
        }
        if (log.size() > rows()) Tidepool.right(g, font, Tidepool.tr("money.scroll", scroll + 1, Math.min(log.size(), scroll + rows()), log.size()), x + w, bottom() + 6, T.muted(), false);
    }

    /** What the player has, without the money's name where that wouldn't fit. */
    private String have(int w) {
        String full = Tidepool.tr("money.have", Tidepool.money(data.getInt("Balance")));
        return font.width(full) <= w ? full : Tidepool.fit(font, Tidepool.tr("money.have", Tidepool.number(data.getInt("Balance"))), w);
    }

    /** What a move was for. An add-on's own reason shows as its id. */
    private static String reason(String id) {
        String key = "primordia.ui.money.reason." + id;
        return I18n.exists(key) ? I18n.get(key) : id;
    }

    // ---- for development screenshots (DevShots) ----------------------------------------------------------------

    static CompoundTag devScreen() {
        CompoundTag t = new CompoundTag();
        t.putInt("Balance", 62_000);
        t.putBoolean("Post", true);
        t.putInt("Emeralds", 37);
        t.putInt("Left", 52);
        ListTag near = new ListTag(), log = new ListTag();
        for (String s : List.of("Alex", "Steve")) {
            CompoundTag c = new CompoundTag();
            c.putUUID("Id", UUID.randomUUID());
            c.putString("Name", s);
            near.add(c);
        }
        t.put("Near", near);
        t.put("Members", near.copy());
        t.putBoolean("PaysOut", true);
        t.putString("Town", "Saltmere");
        t.putInt("Fund", 10_500);
        t.putBoolean("Spends", true);
        Object[][] moves = {{14L, "Alex", -1_600, "embassy"}, {13L, "", 2_100, "route"}, {12L, "Steve", 5_000, "fund"}, {11L, "Alex", -7_200, "star"}, {9L, "Alex", 12_200, "fund"}};
        for (Object[] m : moves) {
            CompoundTag c = new CompoundTag();
            c.putLong("Day", (Long) m[0]);
            c.putString("Who", (String) m[1]);
            c.putInt("Amount", (Integer) m[2]);
            c.putString("Reason", (String) m[3]);
            log.add(c);
        }
        t.put("Log", log);
        return t;
    }
}
