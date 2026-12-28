package dev.primordia.neoforge.client;

import dev.primordia.core.civ.war.Squad;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.weapon.CarvingRules.Prize;
import dev.primordia.neoforge.client.editor.WeaponDrawing;
import dev.primordia.neoforge.client.ui.Hide;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.money.Money;
import dev.primordia.neoforge.network.AfterBattlePayload;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Renderable;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

/** A won battle ({@link WonField}): what it brought, in few words over the field itself, and what it cost along the foot. From here the player goes home, or chooses first. */
public final class WonScreen extends Screen {
    private final WeaponDrawing art = new WeaponDrawing();

    WonScreen() {
        super(Component.translatable("primordia.ui.won.title"));
    }

    private static String tr(String key, Object... args) {
        return Tidepool.tr("won." + key, args);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    protected void init() {
        WonField.small(this);
        font = Tidepool.font();
        Hide.Press choose = Hide.plaque(tr("choose"), this::choose).tall(18);
        choose.wide(Math.max(58, choose.getWidth()));
        Hide.Press home = Hide.button(tr("home"), WonField::done).tall(14);
        home.wide(Math.max(54, home.getWidth()));
        addRenderableWidget(choose.at(width - 10 - choose.getWidth(), height - 26));
        addRenderableWidget(home.at(choose.getX() - 6 - home.getWidth(), height - 24));
        setInitialFocus(choose);
    }

    private void choose() {
        TakeScreen.first();
    }

    @Override
    public void onClose() {
        WonField.done();
    }

    @Override
    public void removed() {
        art.close();
        WonField.asBefore();
    }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {}

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        AfterBattlePayload told = WonField.told();
        if (told == null) return;
        g.fillGradient(0, 0, width, 54, 0xA0100A06, 0x00100A06);
        g.fillGradient(0, height - 62, width, height, 0x00100A06, 0xB0100A06);
        AfterBattlePayload.Numbers n = told.numbers();
        heading(g, tr("title"), width / 2, 12);
        String fell = n.money() > 0 ? tr("fell", n.fallen(), Money.text(n.money()).getString(), told.town()) : tr("fell.only", n.fallen());
        Tidepool.centred(g, font, Tidepool.fit(font, fell, width - 20), width / 2, 25, Hide.CREAM, true);

        int caught = told.caught().stream().mapToInt(Squad::size).sum();
        if (caught > 0) label(g, WonField.on(WonField.over(true), width, height), tr("captives", caught),
                told.caught().stream().collect(Collectors.groupingBy(PartyKit::name, java.util.LinkedHashMap::new, Collectors.summingInt(Squad::size))).entrySet().stream().limit(3).map(e -> tr("some", e.getValue() == 1 ? e.getKey() : many(e.getKey()), e.getValue())).collect(Collectors.joining(", ")));
        var s = told.spoils();
        List<String> what = new ArrayList<>();
        if (!s.weapons().isEmpty()) what.add(tr(s.weapons().size() == 1 ? "weapon" : "weapons", s.weapons().size()));
        if (s.food() > 0) what.add(tr("food"));
        for (int i = 0; i < s.piles(); i++) if (s.goods(i) > 0) what.add(TakeScreen.good(s.good(i)).toLowerCase(java.util.Locale.ROOT));
        if (!what.isEmpty()) label(g, WonField.on(WonField.over(false), width, height), tr("spoils"), String.join(", ", what));
        weapons(g, art, -1, width, height);
        cost(g, told);
        for (Renderable r : renderables) r.render(g, mouseX, mouseY, partialTick);
        dark(g, width, height);
    }

    /** The weapons where they lie on their hide, the picked one larger. */
    static void weapons(GuiGraphics g, WeaponDrawing art, int picked, int width, int height) {
        List<Prize> all = WonField.told().spoils().weapons();
        Genome body = TakeScreen.armed();
        art.frame(g, body);
        for (int i = 0; i < all.size(); i++) {
            int[] at = WonField.on(WonField.weapon(i), width, height), next = WonField.on(WonField.weapon(i + 1), width, height);
            art.whole(g, body, all.get(i).design(), at[0], at[1], (int) (Math.hypot(next[0] - at[0], next[1] - at[1]) * (i == picked ? 1.25 : 0.85)));
        }
    }

    /** The name of a troop for more than one of them. */
    private static String many(String name) {
        return name.endsWith("y") ? tr("many.y", name.substring(0, name.length() - 1)) : tr("many", name);
    }

    static void heading(GuiGraphics g, String s, int cx, int y) {
        Font big = Minecraft.getInstance().font;
        Component c = Tidepool.title(s);
        g.drawString(big, c, cx - big.width(c) / 2, y, 0xFFFFE7A3, true);
    }

    static void dark(GuiGraphics g, int width, int height) {
        int a = (int) (255 * WonField.dark());
        if (a > 3) g.fill(0, 0, width, height, a << 24);
    }

    private void label(GuiGraphics g, int[] at, String head, String line) {
        line = Tidepool.fit(font, line, width / 2 - 24);
        int wide = Math.max(80, font.width(line)), x = Math.max(wide / 2 + 10, Math.min(width - wide / 2 - 10, at[0])), y = Math.max(40, at[1] - 22);
        heading(g, head, x, y);
        g.fill(x - 14, y + 10, x + 14, y + 11, 0x90E9C46A);
        Tidepool.centred(g, font, line, x, y + 13, Hide.CREAM, true);
    }

    /** What it cost and taught, stack by stack; those nothing happened to aren't there. */
    private void cost(GuiGraphics g, AfterBattlePayload told) {
        int x = 14, most = renderables.isEmpty() ? width : width - 140;
        for (AfterBattlePayload.Line l : told.lines()) {
            List<String> all = new ArrayList<>();
            if (l.dead() > 0) all.add(tr("dead", l.dead()));
            if (l.hurt() > 0) all.add(tr("hurt", l.hurt()));
            boolean bad = !all.isEmpty();
            if (l.ready() > 0) all.add(tr("ready", l.ready()));
            if (all.isEmpty()) continue;
            String name = PartyKit.name(l.stack()), how = String.join(", ", all);
            int wide = Math.max(font.width(name), font.width(how));
            if (x + wide > most) return;
            g.drawString(font, name, x, height - 27, Hide.CREAM, true);
            g.drawString(font, how, x, height - 17, bad ? Hide.BAD : Hide.GOOD, true);
            x += wide + 16;
        }
    }
}
