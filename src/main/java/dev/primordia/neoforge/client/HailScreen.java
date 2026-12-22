package dev.primordia.neoforge.client;

import dev.primordia.core.genome.Genome;
import dev.primordia.core.look.FaceInput;
import dev.primordia.core.voyage.EmpireJob;
import dev.primordia.core.voyage.EmpirePolitics;
import dev.primordia.core.voyage.EmpireRules;
import dev.primordia.core.voyage.Planet;
import dev.primordia.core.voyage.Spice;
import dev.primordia.core.voyage.SpiceRules;
import dev.primordia.neoforge.client.ui.CreaturePortrait;
import dev.primordia.neoforge.client.ui.Theme;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.client.ui.TidepoolButton;
import dev.primordia.neoforge.data.GenomeCodecs;
import dev.primordia.neoforge.voyage.Empires;
import dev.primordia.neoforge.voyage.Jobs;
import dev.primordia.neoforge.voyage.Planets;
import dev.primordia.neoforge.voyage.VoyagePayloads;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Speaking to an empire, from orbit of a star it holds or to its envoy at a Trade Post: on the left whom you face and
 * how your town stands with them, on the right three tabs for trade, jobs and relations. Your own town's jobs open
 * here too, with that tab alone. Every button sends one act; the server checks it and sends the screen again.
 */
public class HailScreen extends Screen {
    private static final Theme T = Theme.DRAFT;
    private static final int W = 384, H = 228, LEFT = 112, OPTION_H = 23, OPTION_W = 122, TAB_W = 56, TAB_H = 16;
    /** The yard: a row for each licence, then one for each ship. */
    private static final int LICENCE_H = 14, SHIP_H = 24, PRICE_W = 70;
    private static final int GOOD = 0xFF8FE08A, WARN = 0xFFFF9A7A;

    private enum Tab { TRADE, JOBS, RELATIONS, YARD }

    /** The galaxy map this was opened over, or null. */
    @Nullable private final GalaxyMapScreen map;
    private CompoundTag data;
    @Nullable private Genome body;
    private Tab tab = Tab.TRADE;
    private String picked = "";
    /** The yard shows the tools it licenses in place of its modules and ships. */
    private boolean toolShelf;

    public HailScreen(CompoundTag data, @Nullable GalaxyMapScreen map) {
        super(Component.literal(Tidepool.tr("voyage.hail.title")));
        this.map = map;
        read(data);
    }

    private void read(CompoundTag next) {
        data = next;
        body = data.contains("Body") ? GenomeCodecs.GENOME.parse(NbtOps.INSTANCE, data.get("Body")).result().orElse(null) : null;
        if (town()) tab = Tab.JOBS;
    }

    /** The server answered an act with the screen as it stands now. */
    public void refresh(CompoundTag next) {
        read(next);
        rebuildWidgets();
    }

    /** Back from the purse: asks for the screen as it stands now. */
    void again() {
        send("open", "");
    }

    /** Whether this is your own town's jobs, with no empire in it. */
    private boolean town() {
        return data.getString("Planet").equals(Jobs.TOWN);
    }

    private Tidepool.Rect frame() {
        return Tidepool.frame(width, height, W, H);
    }

    private int left() { return frame().x() + 12; }

    private int right() { return left() + LEFT + 12; }

    private int top() { return frame().y() + 46; }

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

    /** Something that can be asked of them: its act, its button, a line about it, and whether it is allowed now. */
    private record Option(String act, String label, String line, boolean open) {}

    private List<Option> options() {
        List<Option> out = new ArrayList<>();
        boolean allied = data.getString("Stance").equals("ALLIED");
        CompoundTag no = data.getCompound("No"), asks = data.getCompound("Asks?");
        if (data.contains("Pact")) out.add(new Option("", Tidepool.tr("voyage.hail.pact"), Tidepool.tr("voyage.hail.pact_done", data.getInt("Pact"), EmpireRules.LOTS_FOR_STAR), false));
        else out.add(new Option("pact", Tidepool.tr("voyage.hail.pact"), Tidepool.tr("voyage.hail.pact_line"), no.getString("pact").isEmpty()));
        out.add(new Option("embassy", Tidepool.tr("voyage.hail.embassy", Tidepool.money(EmpireRules.EMBASSY_PRICE)), Tidepool.tr(data.getBoolean("Embassy") ? "voyage.hail.embassy_done" : "voyage.hail.embassy_line"),
                no.getString("embassy").isEmpty()));
        out.add(allied ? new Option("end", Tidepool.tr("voyage.envoy.end"), Tidepool.tr("voyage.hail.end_line"), asks.getString("END_ALLIANCE").isEmpty())
                : new Option("ally", Tidepool.tr("voyage.envoy.ally"), Tidepool.tr("voyage.hail.ally_line"), asks.getString("ALLY").isEmpty()));
        out.add(new Option("ship", Tidepool.tr(data.getBoolean("Ship") ? "voyage.hail.ship_send" : "voyage.hail.ship"), Tidepool.tr("voyage.hail.ship_line"), no.getString("ship").isEmpty()));
        out.add(data.contains("StarPrice") ? new Option("star", Tidepool.tr("voyage.hail.star", Tidepool.money(data.getInt("StarPrice"))), Tidepool.tr("voyage.hail.star_line", EmpireRules.LOTS_FOR_STAR), no.getString("star").isEmpty())
                : new Option("star", Tidepool.tr("voyage.hail.star_none"), Tidepool.tr("voyage.hail.star_none_line"), false));
        out.add(new Option("demand", Tidepool.tr("voyage.hail.demand"), Tidepool.tr("voyage.hail.demand_line"), no.getString("demand").isEmpty()));
        out.add(war() ? new Option("peace", Tidepool.tr("voyage.envoy.peace"), Tidepool.tr("voyage.hail.peace_line"), asks.getString("PEACE").isEmpty())
                : new Option("war", Tidepool.tr("voyage.envoy.war"), Tidepool.tr("voyage.hail.war_line"), asks.getString("WAR").isEmpty()));
        return out;
    }

    /** Something their Shipyard sells: a module by its id or a ship by its code, the price, and why it can't be bought. */
    private record Good(String id, @Nullable dev.primordia.core.voyage.ship.ShipLayout ship, int price, String no) {
        /** The tool this is a licence for, or null. */
        @Nullable
        dev.primordia.core.voyage.ShipPart tool() {
            return dev.primordia.core.voyage.ShipPart.byId(id).filter(dev.primordia.core.voyage.ship.Yards.TOOLS::contains).orElse(null);
        }
    }

    private boolean sellsTools() {
        return !yard().getList("Tools", Tag.TAG_COMPOUND).isEmpty();
    }

    /** Whether the shelf on show is open: tools say for themselves why they can't be bought. */
    private boolean shelfOpen() {
        return toolShelf && sellsTools() || yard().getString("Shut").isEmpty();
    }

    private CompoundTag yard() {
        return data.getCompound("Yard");
    }

    private List<Good> goods() {
        List<Good> out = new ArrayList<>();
        if (toolShelf && sellsTools()) {
            for (Tag t : yard().getList("Tools", Tag.TAG_COMPOUND)) out.add(new Good(((CompoundTag) t).getString("Id"), null, ((CompoundTag) t).getInt("Price"), ((CompoundTag) t).getString("No")));
            return out;
        }
        for (Tag t : yard().getList("Modules", Tag.TAG_COMPOUND)) out.add(new Good(((CompoundTag) t).getString("Id"), null, ((CompoundTag) t).getInt("Price"), ((CompoundTag) t).getString("No")));
        for (Tag t : yard().getList("Ships", Tag.TAG_COMPOUND)) dev.primordia.core.voyage.ship.ShipLayout.decode(((CompoundTag) t).getString("Design"))
                .ifPresent(l -> out.add(new Good("", l, ((CompoundTag) t).getInt("Price"), ((CompoundTag) t).getString("No"))));
        return out;
    }

    private int goodY(List<Good> goods, int i) {
        int y = top() + 12;
        for (int k = 0; k < i; k++) y += goods.get(k).ship == null ? LICENCE_H : SHIP_H;
        return goods.get(i).ship == null ? y : y + 4;
    }

    private void send(String act, String arg) {
        PacketDistributor.sendToServer(new VoyagePayloads.EnvoyAct(data.getString("Planet"), act, arg));
    }

    // ---- widgets and input ------------------------------------------------------------------------------------

    private void button(String label, int x, int y, int w, boolean active, boolean primary, Runnable press) {
        var b = TidepoolButton.tide(Component.literal(label), q -> press.run()).bounds(x, y, w, Tidepool.BUTTON_H).theme(T).build();
        b.primary(primary);
        b.active = active;
        addRenderableWidget(b);
    }

    @Override
    protected void init() {
        this.font = Tidepool.font();
        Tidepool.Rect f = frame();
        int x = right(), w = f.right() - 12 - x, bottom = f.bottom() - 10 - Tidepool.BUTTON_H;
        button(Tidepool.tr("voyage.hail.close"), left(), bottom, LEFT, true, false, this::onClose);
        button(Tidepool.money(town() ? MoneyClient.balance() : data.getInt("Balance")), left(), bottom - Tidepool.BUTTON_H - 3, LEFT, true, false, () -> MoneyScreen.ask(this));
        switch (tab) {
            case TRADE -> {
                if (pickedRow() == null) {
                    picked = "";
                    for (Row r : rows()) if (r.held >= SpiceRules.LOT) { picked = r.spice.id; break; }
                }
                Row row = pickedRow();
                boolean trades = data.getBoolean("Trades"), lot = row != null && row.held >= SpiceRules.LOT;
                int third = (w - 8) / 3;
                button(Tidepool.tr("voyage.envoy.sell"), x, bottom, third, trades && lot, true, () -> send("sell", picked));
                button(Tidepool.tr("voyage.envoy.sell_all"), x + third + 4, bottom, third, trades && lot, false, () -> send("sellall", picked));
                button(Tidepool.tr("voyage.envoy.gift"), x + 2 * (third + 4), bottom, w - 2 * (third + 4), data.getBoolean("Gifts") && lot, false, () -> send("gift", picked));
            }
            case JOBS -> {
                List<CompoundTag> jobs = war() ? List.of() : jobs();
                int h = jobHeight();
                for (int i = 0; i < jobs.size(); i++) {
                    CompoundTag j = jobs.get(i);
                    String arg = String.valueOf(i);
                    button(Tidepool.tr("voyage.hail.hand_in"), x + w - 66, top() + i * h + 5, 60, j.getInt("Have") >= j.getInt("Need"), true, () -> send("job", arg));
                }
            }
            case YARD -> {}
            case RELATIONS -> {
                List<Option> options = options();
                for (int i = 0; i < options.size(); i++) {
                    Option o = options.get(i);
                    button(o.label, x, top() - 1 + i * OPTION_H, OPTION_W, o.open, false, () -> send(o.act, ""));
                }
            }
        }
        if (tab == Tab.YARD) {
            List<Good> goods = goods();
            boolean open = shelfOpen();
            if (sellsTools()) addRenderableWidget(TidepoolButton.tide(Component.literal(Tidepool.tr(toolShelf ? "voyage.yard.show_ships" : "voyage.yard.show_tools")), z -> {
                toolShelf = !toolShelf;
                rebuildWidgets();
            }).bounds(x + w - PRICE_W, top() - 4, PRICE_W, LICENCE_H - 1).theme(T).build());
            for (int i = 0, ships = 0; i < goods.size(); i++) {
                Good q = goods.get(i);
                String arg = q.ship == null ? q.id : String.valueOf(ships++);
                var b = TidepoolButton.tide(Component.literal(q.no.equals("yard_had") ? Tidepool.tr("voyage.yard.had") : Tidepool.money(q.price)),
                        z -> send(q.ship == null ? "licence" : "buyship", arg)).bounds(x + w - PRICE_W, goodY(goods, i) + (q.ship == null ? 0 : 4), PRICE_W, LICENCE_H - 1).theme(T)
                        .tooltip(net.minecraft.client.gui.components.Tooltip.create(Component.literal(tip(q)))).build();
                b.active = open && q.no.isEmpty();
                addRenderableWidget(b);
            }
        }
        // The local spice, bought from the row under the board.
        if (tab == Tab.TRADE && data.contains("Native"))
            button(Tidepool.tr("voyage.envoy.buy", Tidepool.money(data.getInt("Asks"))), x, bottom - Tidepool.BUTTON_H - 3, w,
                    data.getBoolean("Trades") && data.getInt("Stock") > 0 && data.getInt("Balance") >= data.getInt("Asks"), false, () -> send("buy", ""));
    }

    private int jobHeight() {
        return 54;
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (!town()) for (Tab t : Tab.values()) {
            int x = right() + t.ordinal() * (TAB_W + 3), y = top() - 21;
            if (mx >= x && mx < x + TAB_W && my >= y && my < y + TAB_H) {
                tab = t;
                Tidepool.click();
                rebuildWidgets();
                return true;
            }
        }
        if (tab == Tab.TRADE) {
            List<Row> rows = rows();
            for (int i = 0; i < rows.size(); i++) {
                int y = top() + 12 + i * boardRow();
                if (mx >= right() && mx < frame().right() - 12 && my >= y && my < y + boardRow()) {
                    picked = rows.get(i).spice.id;
                    Tidepool.click();
                    rebuildWidgets();
                    return true;
                }
            }
        }
        return super.mouseClicked(mx, my, button);
    }

    private int boardRow() {
        return 14;
    }

    @Override
    public void onClose() {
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

    /** One line of the news, in the names the server sent with it. */
    static String newsLine(CompoundTag t) {
        EmpirePolitics.Event ev = Empires.readEvent(t).orElse(null);
        if (ev == null) return "";
        String where = t.getString("Where");
        return Tidepool.tr("voyage.news." + ev.kind().name().toLowerCase(Locale.ROOT), t.getString("NameA"), t.getString("NameB"),
                where.isEmpty() ? Tidepool.tr("voyage.news.somewhere") : where);
    }

    /** What a job asks for, in a line. */
    private static String jobLine(CompoundTag t) {
        EmpireJob j = Jobs.read(t).orElse(null);
        if (j == null) return "";
        String name = j.kind() == EmpireJob.Kind.DELIVER ? Spice.byId(j.target()).map(HailScreen::spiceName).orElse(j.target()) : t.getString("Name");
        return Tidepool.tr("voyage.job." + j.kind().id + (j.kind() == EmpireJob.Kind.CHART && j.target().isEmpty() ? "_any" : ""), j.need(), name);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        renderBackground(g, mouseX, mouseY, partialTick);
        Tidepool.Rect f = frame();
        T.panel(g, f);
        CompoundTag about = data.getCompound("About");
        String at = Planets.get(data.getString("Planet")).map(Planet::name).orElse(data.getString("Star"));
        T.titlePlate(g, font, town() ? Tidepool.tr("voyage.hail.town", data.getString("Town")) : data.getString("Planet").startsWith("#") ? Tidepool.tr("voyage.hail.at", Tidepool.tr("voyage.hail.title"), at)
                : Tidepool.tr("voyage.envoy.title_at", at), f.cx(), f.y() + 4);
        if (town()) wrap(g, Tidepool.tr("voyage.hail.town_blurb"), left(), top(), LEFT, T.text(), 12);
        else face(g, about);
        int x = right(), w = f.right() - 12 - x;
        if (!town()) for (Tab t : Tab.values()) {
            int tx = x + t.ordinal() * (TAB_W + 3), ty = top() - 21;
            T.tab(g, tx, ty, TAB_W, TAB_H, t == tab);
            Tidepool.centred(g, font, Tidepool.tr("voyage.hail.tab." + t.name().toLowerCase(Locale.ROOT)), tx + TAB_W / 2, ty + 4, t == tab ? T.head() : T.muted(), false);
        }
        switch (tab) {
            case TRADE -> trade(g, x, w);
            case JOBS -> jobs(g, x, w);
            case YARD -> yard(g, x, w);
            case RELATIONS -> {
                List<Option> options = options();
                for (int i = 0; i < options.size(); i++) {
                    var lines = font.split(Component.literal(options.get(i).line), w - OPTION_W - 6);
                    int y = top() - 1 + i * OPTION_H + (lines.size() > 1 ? 1 : 6);
                    for (int k = 0; k < Math.min(2, lines.size()); k++) g.drawString(font, lines.get(k), x + OPTION_W + 6, y + k * 9, options.get(i).open ? T.text() : T.muted(), false);
                }
                // A star and an embassy are the town's, so its fund pays for them when whoever asks may spend it.
                if (!data.getString("TownName").isEmpty()) Tidepool.right(g, font, Tidepool.fit(font, Tidepool.tr(data.getBoolean("Spends") ? "voyage.hail.fund_pays" : "voyage.hail.fund",
                        Tidepool.money(data.getInt("Fund"))), w), x + w, f.bottom() - 28, T.muted(), false);
                if (data.contains("MetBy")) g.drawString(font, Tidepool.tr("voyage.hail.met_by", data.getString("MetBy"), data.getLong("MetDay") + 1), x, f.bottom() - 18, T.muted(), false);
            }
        }
        for (var r : renderables) r.render(g, mouseX, mouseY, partialTick);
    }

    private int wrap(GuiGraphics g, String s, int x, int y, int w, int colour, int most) {
        for (var line : font.split(Component.literal(s), w)) {
            if (most-- <= 0) break;
            g.drawString(font, line, x, y, colour, false);
            y += 9;
        }
        return y;
    }

    /** The left side: the envoy, alive, then who they are and how your town stands with them. */
    private void face(GuiGraphics g, CompoundTag about) {
        int x = left(), y = frame().y() + 24;
        T.card(g, x, y, LEFT, 72);
        if (body != null) CreaturePortrait.draw(g, body, x + 3, y + 3, x + LEFT - 3, y + 69, CreaturePortrait.FRONT, 8, true, FaceInput.NONE);
        y += 77;
        g.fill(x, y + 1, x + 6, y + 7, 0xFF000000 | about.getInt("Colour"));
        g.drawString(font, Tidepool.fit(font, about.getString("Name"), LEFT - 9), x + 9, y, T.head(), false);
        y += 10;
        int stars = about.getInt("Stars");
        g.drawString(font, about.getString("Trait") + (about.getBoolean("Core") ? "" : " · " + GalaxyMapScreen.starCount(stars)), x, y, T.muted(), false);
        y += 11;
        String stance = data.getString("Stance");
        int meter = data.getInt("Meter");
        g.drawString(font, Tidepool.tr("voyage.hail.meter", Tidepool.tr("voyage.stance." + stance.toLowerCase(Locale.ROOT)), (meter > 0 ? "+" : "") + meter), x, y, stanceColour(stance), false);
        y += 10;
        T.bar(g, x, y, LEFT, (meter + 100) / 200.0, stanceColour(stance));
        y += 10;
        int most = (frame().bottom() - 57 - y) / 9;
        if (war() && !about.getBoolean("Core")) wrap(g, Tidepool.tr("voyage.envoy.beaten", data.getInt("Beaten"), EmpireRules.PARTIES_TO_PEACE), x, y, LEFT, WARN, most);
        else wrap(g, about.getString("Blurb"), x, y, LEFT, T.text(), most);
    }

    private void trade(GuiGraphics g, int x, int w) {
        int y = top();
        g.drawString(font, Tidepool.tr("voyage.envoy.col_spice"), x + 14, y, T.muted(), false);
        g.drawString(font, Tidepool.tr("voyage.envoy.col_held"), x + 118, y, T.muted(), false);
        g.drawString(font, Tidepool.tr("voyage.envoy.col_pays", SpiceRules.LOT), x + 158, y, T.muted(), false);
        y += 12;
        String own = data.getString("Native"), craved = data.getString("Craves");
        for (Row r : rows()) {
            if (r.spice.id.equals(picked)) g.fill(x, y, x + w, y + boardRow() - 1, 0x40F2C14E);
            g.fill(x + 2, y + 2, x + 10, y + 10, 0xFF12263E);
            g.fill(x + 3, y + 3, x + 9, y + 9, 0xFF000000 | r.spice.colour);
            g.drawString(font, Tidepool.fit(font, spiceName(r.spice), 98), x + 14, y + 3, r.held > 0 ? T.text() : T.muted(), false);
            g.drawString(font, String.valueOf(r.held), x + 118, y + 3, r.held >= SpiceRules.LOT ? T.text() : T.muted(), false);
            int col = r.spice.id.equals(own) ? WARN : r.spice.id.equals(craved) ? GOOD : T.text();
            g.drawString(font, r.pays + (r.glut > 0 ? " ↓" : ""), x + 158, y + 3, col, false);
            y += boardRow();
        }
    }

    /** What a thing for sale is, and why it can't be bought now. */
    private String tip(Good q) {
        String about = q.tool() != null ? q.tool().description : q.ship == null ? dev.primordia.core.voyage.ship.Modules.get(q.id).map(v -> v.description()).orElse("") : Tidepool.tr("voyage.yard.ship_tip");
        return q.no.isEmpty() || q.no.equals("yard_had") ? about : about + "\n" + I18n.get("primordia.msg.voyage.hail.no." + q.no, data.getCompound("About").getString("Name"));
    }

    private void yard(GuiGraphics g, int x, int w) {
        var maker = dev.primordia.core.voyage.ship.Makers.get(yard().getString("Maker"));
        String shut = shelfOpen() ? "" : yard().getString("Shut");
        List<Good> goods = goods();
        if (goods.isEmpty() || maker.isEmpty()) {
            g.drawString(font, Tidepool.tr("voyage.yard.none"), x, top() + 4, T.muted(), false);
            return;
        }
        g.drawString(font, toolShelf && sellsTools() ? Tidepool.tr("voyage.yard.tools") : Tidepool.tr("voyage.yard.licences", maker.get().name()), x, top(), T.head(), false);
        if (!sellsTools()) Tidepool.right(g, font, Tidepool.tr("money.have", Tidepool.money(data.getInt("Balance"))), x + w, top(), T.muted(), false);
        var skin = dev.primordia.core.voyage.ship.ModuleSkin.current();
        int trim = data.getCompound("About").getInt("Colour");
        for (int i = 0; i < goods.size(); i++) {
            Good q = goods.get(i);
            int y = goodY(goods, i);
            boolean ok = shut.isEmpty() && (q.no.isEmpty() || q.no.equals("yard_had"));
            if (q.tool() != null) {
                BeltClient.thumb(g, q.tool(), x + 7, y + 6, 12, trim, 0xFFFFFF);
                g.drawString(font, Tidepool.fit(font, q.tool().title, w - PRICE_W - 22), x + 17, y + 3, ok ? T.text() : T.muted(), false);
            } else if (q.ship == null) {
                var v = dev.primordia.core.voyage.ship.Modules.get(q.id).orElse(null);
                BeltClient.thumb(g, skin.faces(q.id), ShipClient.ShipRenderer.modules(), skin.height, x + 7, y + 6, 12, trim, 0xFFFFFF);
                g.drawString(font, Tidepool.fit(font, v == null ? q.id : v.name(), w - PRICE_W - 22), x + 17, y + 3, ok ? T.text() : T.muted(), false);
            } else {
                T.card(g, x, y, w - PRICE_W - 4, SHIP_H - 2);
                BeltClient.thumb(g, dev.primordia.core.voyage.ShipMesh.model(q.ship).faces(), ShipClient.ShipRenderer.modules(), skin.height, x + 14, y + 11, 20, trim, 0xFFFFFF);
                var st = dev.primordia.core.voyage.ship.ShipStats.of(q.ship);
                g.drawString(font, Tidepool.fit(font, q.ship.name(), w - PRICE_W - 36), x + 28, y + 3, T.head(), false);
                g.drawString(font, Tidepool.fit(font, Tidepool.tr("voyage.yard.ship_line", q.ship.shipClass(), st.seats(), st.cargo()), w - PRICE_W - 36), x + 28, y + 12, T.muted(), false);
            }
        }
        if (!shut.isEmpty()) wrap(g, I18n.get("primordia.msg.voyage.hail.no." + shut, data.getCompound("About").getString("Name")), x, frame().bottom() - 28, w, WARN, 2);
    }

    private void jobs(GuiGraphics g, int x, int w) {
        List<CompoundTag> jobs = war() ? List.of() : jobs();
        if (jobs.isEmpty()) g.drawString(font, Tidepool.tr(war() ? "voyage.hail.jobs_war" : "voyage.hail.no_jobs"), x, top() + 4, T.muted(), false);
        for (int i = 0; i < jobs.size(); i++) {
            CompoundTag j = jobs.get(i);
            int y = top() + i * jobHeight(), have = j.getInt("Have"), need = j.getInt("Need");
            T.card(g, x, y, w, jobHeight() - 4);
            String line = jobLine(j), text = j.getString("Text");
            int end = wrap(g, line, x + 7, y + 6, w - 80, T.head(), 2);
            g.drawString(font, have + " / " + need, x + 7, end + 1, have >= need ? GOOD : T.text(), false);
            String pay = town() ? Tidepool.money(j.getInt("Pay")) : Tidepool.tr("voyage.hail.pay_standing", Tidepool.money(j.getInt("Pay")), j.getInt("Standing"));
            g.drawString(font, pay, x + 40, end + 1, T.muted(), false);
            if (!text.isEmpty()) wrap(g, text, x + 2, y + jobHeight() + 2, w - 4, T.text(), 6); // a written favour comes alone, with room under it
        }
    }

    // ---- for development screenshots (DevShots) ----------------------------------------------------------------

    void devTab(int i) {
        tab = Tab.values()[i];
        rebuildWidgets();
    }
}
