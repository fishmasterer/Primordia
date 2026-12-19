package dev.primordia.neoforge.client;

import dev.primordia.core.voyage.Empire;
import dev.primordia.core.voyage.EmpirePolitics;
import dev.primordia.core.voyage.Spice;
import dev.primordia.core.voyage.SpiceRules;
import dev.primordia.neoforge.client.ui.Theme;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.client.ui.TidepoolButton;
import dev.primordia.neoforge.voyage.Empires;
import dev.primordia.neoforge.voyage.Planets;
import dev.primordia.neoforge.voyage.VoyagePayloads;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.List;

/**
 * An envoy's screen at a Trade Post (voyage.md, "Empires and spice"): on the left today's price for each spice and
 * what you carry; on the right whom you face, how your town stands with them, and what you can ask. Every button
 * sends one act; the server checks it and sends the screen again.
 */
public class EnvoyScreen extends Screen {
    private static final Theme T = Theme.DRAFT;
    private static final int W = 340, H = 220, ROW_H = 16;

    private CompoundTag data;
    private String picked = "";

    public EnvoyScreen(CompoundTag data) {
        super(Component.literal(Tidepool.tr("voyage.envoy.title")));
        this.data = data;
    }

    /** The server answered an act with the screen as it stands now. */
    public void refresh(CompoundTag next) {
        data = next;
        rebuildWidgets();
    }

    private Tidepool.Rect frame() {
        return Tidepool.frame(width, height, W, H);
    }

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

    static String spiceName(Spice s) {
        return I18n.get("item.primordia." + s.id);
    }

    private void send(String act, String arg) {
        PacketDistributor.sendToServer(new VoyagePayloads.EnvoyAct(data.getString("Planet"), act, arg));
    }

    private String ask(String name) {
        return data.getCompound("Asks?").getString(name);
    }

    @Override
    protected void init() {
        this.font = Tidepool.font();
        Tidepool.Rect f = frame();
        if (pickedRow() == null) {
            picked = "";
            for (Row r : rows()) if (r.held >= SpiceRules.LOT) { picked = r.spice.id; break; }
        }
        Row row = pickedRow();
        boolean trades = data.getBoolean("Trades"), lot = row != null && row.held >= SpiceRules.LOT;
        int x = f.x() + 12, y = f.bottom() - 28, bw = 56;
        var sell = TidepoolButton.tide(Component.literal(Tidepool.tr("voyage.envoy.sell")), b -> send("sell", picked)).bounds(x, y, bw, Tidepool.BUTTON_H).theme(T).primary().build();
        sell.active = trades && lot;
        addRenderableWidget(sell);
        var all = TidepoolButton.tide(Component.literal(Tidepool.tr("voyage.envoy.sell_all")), b -> send("sellall", picked)).bounds(x + bw + 4, y, bw, Tidepool.BUTTON_H).theme(T).build();
        all.active = trades && lot;
        addRenderableWidget(all);
        var gift = TidepoolButton.tide(Component.literal(Tidepool.tr("voyage.envoy.gift")), b -> send("gift", picked)).bounds(x + (bw + 4) * 2, y, bw, Tidepool.BUTTON_H).theme(T).build();
        gift.active = data.getBoolean("Gifts") && lot;
        addRenderableWidget(gift);
        int rx = f.x() + 200, rw = f.right() - 12 - rx;
        if (data.contains("Native")) {
            var buy = TidepoolButton.tide(Component.literal(Tidepool.tr("voyage.envoy.buy", data.getInt("Asks"))), b -> send("buy", "")).bounds(rx, y, rw, Tidepool.BUTTON_H).theme(T).build();
            buy.active = trades && data.getInt("Stock") > 0 && data.getInt("Emeralds") >= data.getInt("Asks");
            addRenderableWidget(buy);
        }
        String stance = data.getString("Stance");
        int half = (rw - 4) / 2, dy = y - Tidepool.BUTTON_H - 4;
        boolean allied = stance.equals("ALLIED"), war = stance.equals("WAR");
        var friend = TidepoolButton.tide(Component.literal(Tidepool.tr(allied ? "voyage.envoy.end" : "voyage.envoy.ally")), b -> send(allied ? "end" : "ally", ""))
                .bounds(rx, dy, half, Tidepool.BUTTON_H).theme(T).build();
        friend.active = ask(allied ? "END_ALLIANCE" : "ALLY").isEmpty();
        addRenderableWidget(friend);
        var fight = TidepoolButton.tide(Component.literal(Tidepool.tr(war ? "voyage.envoy.peace" : "voyage.envoy.war")), b -> send(war ? "peace" : "war", ""))
                .bounds(rx + half + 4, dy, rw - half - 4, Tidepool.BUTTON_H).theme(T).build();
        fight.active = ask(war ? "PEACE" : "WAR").isEmpty();
        addRenderableWidget(fight);
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        Tidepool.Rect f = frame();
        int x = f.x() + 12, y = f.y() + 40;
        List<Row> rows = rows();
        for (int i = 0; i < rows.size(); i++) {
            if (mx >= x && mx < x + 180 && my >= y + i * ROW_H && my < y + (i + 1) * ROW_H) {
                picked = rows.get(i).spice.id;
                Tidepool.click();
                rebuildWidgets();
                return true;
            }
        }
        return super.mouseClicked(mx, my, button);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        Tidepool.scrim(g, width, height);
    }

    static int stanceColour(String stance) {
        return switch (stance) {
            case "ALLIED" -> 0xFF8FE08A;
            case "WAR" -> 0xFFFF8A6A;
            default -> 0xFFF2C14E;
        };
    }

    /** One line of the news, in the empires' own names. */
    static String newsLine(CompoundTag t) {
        EmpirePolitics.Event ev = Empires.readEvent(t).orElse(null);
        if (ev == null) return "";
        String a = Empires.get(ev.a()).map(Empire::name).orElse(ev.a()), b = Empires.get(ev.b()).map(Empire::name).orElse(ev.b());
        String planet = Planets.get(ev.planet()).map(dev.primordia.core.voyage.Planet::name).orElse(ev.planet());
        return Tidepool.tr("voyage.news." + ev.kind().name().toLowerCase(java.util.Locale.ROOT), a, b, planet);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        renderBackground(g, mouseX, mouseY, partialTick);
        Tidepool.Rect f = frame();
        T.panel(g, f);
        Empire e = Empires.get(data.getString("Empire")).orElse(null);
        String planet = Planets.get(data.getString("Planet")).map(dev.primordia.core.voyage.Planet::name).orElse("");
        T.titlePlate(g, font, Tidepool.tr("voyage.envoy.title_at", planet), f.cx(), f.y() + 4);
        // Left: the price board.
        int x = f.x() + 12, y = f.y() + 24;
        T.card(g, x, y, 180, 20 + ROW_H * Spice.values().length);
        g.drawString(font, Tidepool.tr("voyage.envoy.col_spice"), x + 18, y + 5, T.muted(), false);
        g.drawString(font, Tidepool.tr("voyage.envoy.col_held"), x + 104, y + 5, T.muted(), false);
        g.drawString(font, Tidepool.tr("voyage.envoy.col_pays", SpiceRules.LOT), x + 132, y + 5, T.muted(), false);
        y += 16;
        String native_ = data.getString("Native"), craved = e == null ? "" : e.craves();
        for (Row r : rows()) {
            boolean sel = r.spice.id.equals(picked);
            if (sel) g.fill(x + 2, y, x + 178, y + ROW_H - 1, 0x40F2C14E);
            g.fill(x + 6, y + 3, x + 14, y + 11, 0xFF12263E);
            g.fill(x + 7, y + 4, x + 13, y + 10, 0xFF000000 | r.spice.colour);
            g.drawString(font, Tidepool.fit(font, spiceName(r.spice), 84), x + 18, y + 4, r.held > 0 ? T.text() : T.muted(), false);
            g.drawString(font, String.valueOf(r.held), x + 104, y + 4, r.held >= SpiceRules.LOT ? T.text() : T.muted(), false);
            int col = r.spice.id.equals(native_) ? 0xFFFF9A7A : r.spice.id.equals(craved) ? 0xFF8FE08A : T.text();
            g.drawString(font, r.pays + (r.glut > 0 ? " ↓" : ""), x + 132, y + 4, col, false);
            y += ROW_H;
        }
        y += 6;
        g.drawString(font, Tidepool.tr("voyage.envoy.legend"), x, y, T.muted(), false);
        // Right: whom you face.
        int rx = f.x() + 200, rw = f.right() - 12 - rx, ry = f.y() + 26;
        if (e != null) {
            g.fill(rx, ry + 1, rx + 7, ry + 8, 0xFF000000 | e.colour());
            g.drawString(font, Tidepool.title(Tidepool.fit(font, e.name(), rw - 10)), rx + 10, ry, T.head(), false);
            ry += 13;
            for (var line : font.split(Component.literal(e.blurb()), rw)) {
                g.drawString(font, line, rx, ry, T.text(), false);
                ry += 10;
            }
            ry += 4;
        }
        String stance = data.getString("Stance");
        int meter = data.getInt("Meter");
        g.drawString(font, Tidepool.tr("voyage.stance." + stance.toLowerCase(java.util.Locale.ROOT)) + "  " + (meter > 0 ? "+" : "") + meter, rx, ry, stanceColour(stance), false);
        ry += 11;
        T.bar(g, rx, ry, rw, (meter + 100) / 200.0, stanceColour(stance));
        ry += 12;
        if (stance.equals("WAR") && e != null && !e.core()) {
            g.drawString(font, Tidepool.tr("voyage.envoy.beaten", data.getInt("Beaten"), dev.primordia.core.voyage.EmpireRules.PARTIES_TO_PEACE), rx, ry, T.muted(), false);
            ry += 10;
        }
        if (data.contains("Native")) {
            g.drawString(font, Tidepool.tr("voyage.envoy.stock", data.getInt("Stock"), data.getInt("Emeralds")), rx, ry, T.muted(), false);
            ry += 10;
        }
        var news = data.getList("News", Tag.TAG_COMPOUND);
        int room = (f.bottom() - 28 - Tidepool.BUTTON_H - 8 - ry) / 10;
        for (int i = news.size() - 1; i >= 0 && room > 0; i--) {
            for (var line : font.split(Component.literal("· " + newsLine(news.getCompound(i))), rw)) {
                if (room-- <= 0) break;
                g.drawString(font, line, rx, ry, T.muted(), false);
                ry += 10;
            }
        }
        for (var r : renderables) r.render(g, mouseX, mouseY, partialTick);
        // Why a stance button is greyed.
        int by = f.bottom() - 28 - Tidepool.BUTTON_H - 4, half = (rw - 4) / 2;
        if (mouseY >= by && mouseY < by + Tidepool.BUTTON_H && mouseX >= rx && mouseX < rx + rw) {
            boolean left = mouseX < rx + half;
            String why = left ? ask(stance.equals("ALLIED") ? "END_ALLIANCE" : "ALLY") : ask(stance.equals("WAR") ? "PEACE" : "WAR");
            if (!why.isEmpty() && !why.equals("not_now")) T.tooltip(g, font, List.of(Tidepool.tr("voyage.envoy.why." + why)), mouseX, mouseY, width, height);
        }
    }
}
