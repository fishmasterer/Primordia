package dev.primordia.neoforge.client;

import dev.primordia.core.civ.CivTuning;
import dev.primordia.core.civ.rival.MarketRules;
import dev.primordia.core.civ.war.CaptiveRules;
import dev.primordia.core.civ.war.FieldSpoils;
import dev.primordia.core.civ.war.Squad;
import dev.primordia.core.companion.CombatRules;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.look.WeaponLook;
import dev.primordia.core.part.StatCalculator;
import dev.primordia.core.weapon.CarvingRules.Prize;
import dev.primordia.core.weapon.Weapon;
import dev.primordia.core.weapon.WeaponStats;
import dev.primordia.neoforge.client.editor.WeaponDrawing;
import dev.primordia.neoforge.client.ui.Hide;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.data.PartDataLoader;
import dev.primordia.neoforge.money.Money;
import dev.primordia.neoforge.network.AfterBattlePayload;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.Renderable;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * Choosing from a won field ({@link WonField}), laid out as Bannerlord's: what is there on the left, what is taken on the right, and what is picked in
 * the world between them. First the captives, then the spoils; one with nothing in it is left out. Nothing is settled before
 * the last Done, and the server goes over it again.
 */
public final class TakeScreen extends Screen {
    private static final int TOP = 40, ROW = 27, EDGE = 10;

    private enum Kind { CAPTIVE, WEAPON, GOODS, FOOD }

    private enum Show { ALL, WEAPONS, GOODS }

    /** One thing, on one of the two sides. */
    private record Thing(Kind kind, int i) {}

    private final boolean who;
    private final WeaponDrawing art = new WeaponDrawing();
    private Show show = Show.ALL;
    @Nullable private Thing picked;
    /** Which side the picked one was picked on. */
    private boolean pickedMine;
    private final int[] scroll = {0, 0};

    private TakeScreen(boolean who) {
        super(Component.translatable(who ? "primordia.ui.won.captives.title" : "primordia.ui.won.spoils"));
        this.who = who;
        pickFirst();
    }

    /** The first of them that has something in it. */
    static void first() {
        AfterBattlePayload told = WonField.told();
        if (told != null) open(!told.caught().isEmpty());
    }

    private static void open(boolean who) {
        WonField.go(who ? WonField.At.CAPTIVES : WonField.At.SPOILS);
        Minecraft.getInstance().setScreen(new TakeScreen(who));
    }

    private static String tr(String key, Object... args) {
        return Tidepool.tr("won." + key, args);
    }

    private static AfterBattlePayload told() {
        return WonField.told();
    }

    static String good(String id) {
        return item(id).getHoverName().getString();
    }

    private static ItemStack item(String id) {
        ResourceLocation at = ResourceLocation.tryParse(id);
        return at == null ? ItemStack.EMPTY : new ItemStack(BuiltInRegistries.ITEM.get(at));
    }

    /** A body to draw weapons on: the player's own, or if it has no arms, any other that is here. */
    static Genome armed() {
        return WeaponDrawing.holder(java.util.stream.Stream.concat(ClientForms.self().map(f -> f.genome).stream(), told().bodies().stream()));
    }

    private static boolean hasArms(Genome g) {
        return WeaponLook.arms(g, PartDataLoader.INSTANCE) >= 0;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    // ---- what there is ------------------------------------------------------------------------------------------------

    private static FieldSpoils spoils() {
        return told().spoils();
    }

    private static int most(boolean captives) {
        return captives ? told().numbers().room() : told().numbers().carried();
    }

    /** How many of a thing there are, and how many of them are taken; for goods and food in loads. */
    private static int all(Thing t) {
        return switch (t.kind) {
            case CAPTIVE -> told().caught().get(t.i).size();
            case WEAPON -> 1;
            case GOODS -> spoils().goods();
            case FOOD -> spoils().foodLoads();
        };
    }

    private static int taken(Thing t) {
        return switch (t.kind) {
            case CAPTIVE -> WonField.captives[t.i];
            case WEAPON -> WonField.weapons.contains(t.i) ? 1 : 0;
            case GOODS -> WonField.goods;
            case FOOD -> WonField.food;
        };
    }

    private static int count(Thing t, boolean mine) {
        return mine ? taken(t) : all(t) - taken(t);
    }

    private List<Thing> things() {
        List<Thing> out = new ArrayList<>();
        if (who) {
            for (int i = 0; i < told().caught().size(); i++) out.add(new Thing(Kind.CAPTIVE, i));
            out.sort(Comparator.comparing((Thing t) -> told().caught().get(t.i).rank()).reversed());
            return out;
        }
        if (show != Show.GOODS) {
            for (int i = 0; i < spoils().weapons().size(); i++) out.add(new Thing(Kind.WEAPON, i));
            out.sort(Comparator.comparingInt(t -> -FieldSpoils.worth(spoils().weapons().get(t.i))));
        }
        if (show != Show.WEAPONS) {
            if (spoils().goods() > 0) out.add(new Thing(Kind.GOODS, 0));
            if (spoils().food() > 0) out.add(new Thing(Kind.FOOD, 0));
        }
        return out;
    }

    private List<Thing> side(boolean mine) {
        return things().stream().filter(t -> count(t, mine) > 0).toList();
    }

    private static int load() {
        return WonField.take().load();
    }

    private int room() {
        return most(who) - (who ? java.util.Arrays.stream(WonField.captives).sum() : load());
    }

    // ---- choosing -----------------------------------------------------------------------------------------------------

    private void pickFirst() {
        List<Thing> all = things();
        pick(all.isEmpty() ? null : all.getFirst(), all.isEmpty() || count(all.getFirst(), false) == 0);
    }

    private void pick(@Nullable Thing t, boolean mine) {
        picked = t;
        pickedMine = mine;
        if (t != null && t.kind == Kind.CAPTIVE) WonField.look(told().caught().get(t.i));
    }

    /** Moves so many across, or as many as there are and fit. */
    private void move(Thing t, boolean mine, int n) {
        n = Math.min(n, count(t, mine));
        if (!mine) n = Math.min(n, room());
        if (n > 0) {
            int now = taken(t) + (mine ? -n : n);
            switch (t.kind) {
                case CAPTIVE -> WonField.captives[t.i] = now;
                case WEAPON -> {
                    if (now > 0) WonField.weapons.add(t.i);
                    else WonField.weapons.remove(t.i);
                }
                case GOODS -> WonField.goods = now;
                case FOOD -> WonField.food = now;
            }
        }
        pick(t, count(t, !mine) > 0 ? !mine : mine);
        rebuildWidgets();
    }

    private static int amount() {
        return hasControlDown() ? Integer.MAX_VALUE : hasShiftDown() ? 5 : 1;
    }

    private void all(boolean take) {
        if (who) {
            List<Squad> c = told().caught();
            WonField.captives = CaptiveRules.best(c.stream().map(Squad::size).toList(), c.stream().map(s -> s.rank().tier()).toList(), take ? most(true) : 0).stream().mapToInt(i -> i).toArray();
        } else WonField.take(take ? spoils().best(most(false)) : FieldSpoils.Take.NOTHING);
        rebuildWidgets();
    }

    private void done() {
        if (who && !spoils().isEmpty()) open(false);
        else WonField.done();
    }

    /** Back to the whole field, with everything as it was chosen. */
    @Override
    public void onClose() {
        WonField.go(WonField.At.ALL);
        Minecraft.getInstance().setScreen(new WonScreen());
    }

    @Override
    public void removed() {
        art.close();
        WonField.asBefore();
    }

    // ---- layout -------------------------------------------------------------------------------------------------------

    private int wide() {
        return Math.min(168, width * 31 / 100);
    }

    private int left(boolean mine) {
        return mine ? width - EDGE - wide() : EDGE;
    }

    private int foot() {
        return height - 34;
    }

    private int rowsTop() {
        return TOP + (who ? 22 : 36);
    }

    private int fits() {
        return Math.max(1, (foot() - (who ? 24 : 32) - rowsTop()) / ROW);
    }

    private int card() {
        return Math.min(176, width - 2 * wide() - 28);
    }

    private static final int MOVES = 14, CARD = 64;

    @Override
    protected void init() {
        WonField.small(this);
        font = Tidepool.font();
        if (told() == null) return;
        for (boolean mine : new boolean[] {false, true}) {
            int x = left(mine), w = wide();
            int tabs = java.util.Arrays.stream(Show.values()).mapToInt(s -> font.width(tr("show." + s.name().toLowerCase(Locale.ROOT)))).sum(), spare = (w - 12 - tabs) / 3, tx = x + 6;
            if (!who) for (Show s : Show.values()) {
                int each = font.width(tr("show." + s.name().toLowerCase(Locale.ROOT))) + spare;
                addRenderableWidget(Hide.word(tr("show." + s.name().toLowerCase(Locale.ROOT)), () -> {
                    show = s;
                    scroll[0] = scroll[1] = 0;
                    rebuildWidgets();
                }).at(tx, TOP + 20).wide(each).tall(13).on(() -> show == s));
                tx += each;
            }
            List<Thing> all = side(mine);
            int fits = fits(), side = mine ? 1 : 0;
            scroll[side] = Math.max(0, Math.min(scroll[side], all.size() - fits));
            for (int i = 0; i < Math.min(fits, all.size()); i++) addRenderableWidget(new Row(all.get(i + scroll[side]), mine, x + 6, rowsTop() + i * ROW, w - 12 - (all.size() > fits ? 4 : 0)));
            addRenderableWidget(Hide.button(tr(mine ? "leave_all" : "take_all"), () -> all(!mine)).at(x + 6, foot() - 20).wide(w - 12).tall(15));
        }
        int cx = width / 2;
        Hide.Press done = Hide.plaque(tr(who && !spoils().isEmpty() ? "next" : "done"), this::done).tall(18);
        done.wide(Math.max(64, done.getWidth()));
        addRenderableWidget(done.at(cx - done.getWidth() / 2, height - 25));
        Hide.Press reset = Hide.button(tr("reset"), () -> {
            WonField.reset(who);
            rebuildWidgets();
        }).tall(14);
        addRenderableWidget(reset.at(cx + done.getWidth() / 2 + 6, height - 23));
        Hide.Press back = Hide.button(tr("back"), this::onClose).tall(14);
        addRenderableWidget(back.at(cx - done.getWidth() / 2 - 6 - back.getWidth(), height - 23));
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double dx, double dy) {
        for (boolean mine : new boolean[] {false, true}) if (mouseX >= left(mine) && mouseX < left(mine) + wide()) {
            scroll[mine ? 1 : 0] -= (int) Math.signum(dy);
            rebuildWidgets();
            return true;
        }
        return false;
    }

    // ---- drawing ------------------------------------------------------------------------------------------------------

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {}

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        if (told() == null) return;
        g.fillGradient(0, 0, width, 44, 0xC0100A06, 0x00100A06);
        g.fillGradient(0, height - 60, width, height, 0x00100A06, 0xD0100A06);
        WonScreen.heading(g, title.getString(), width / 2, 10);
        Tidepool.centred(g, font, Tidepool.fit(font, tr(who ? "captives.what" : "spoils.what"), width - 20), width / 2, 23, Hide.CREAM, true);
        if (who) art.frame(g, armed());
        else WonScreen.weapons(g, art, picked != null && picked.kind == Kind.WEAPON ? picked.i : -1, width, height);
        Font big = minecraft.font;
        for (boolean mine : new boolean[] {false, true}) {
            int x = left(mine), w = wide();
            Hide.patch(g, x, TOP, w, foot() - TOP);
            String much = !mine ? "" : who ? told().numbers().along() + java.util.Arrays.stream(WonField.captives).sum() + " / " + told().numbers().most() : tr("load", load(), most(false));
            String head = tr(who ? mine ? "captives.yours" : "captives.foes" : mine ? "you_take" : "on_field");
            if (mine && !who && big.width(Tidepool.title(head)) > w - 24 - font.width(much)) much = load() + " / " + most(false);
            if (mine && big.width(Tidepool.title(head)) > w - 24 - font.width(much)) head = tr("yours_short");
            g.drawString(big, Tidepool.title(Tidepool.fitTitle(big, head, w - 24 - font.width(much))), x + 9, TOP + 8, Hide.GOLD, true);
            Tidepool.right(g, font, much, x + w - 9, TOP + 9, room() == 0 ? Hide.GOLD : Hide.CREAM, true);
            if (side(mine).isEmpty()) for (var l : lines(tr(mine ? "none_taken" : "none_left"), w - 24, x + 12, rowsTop() + 6)) g.drawString(font, l.text, l.x, l.y, Hide.DIM, true);
            int along = told().numbers().along();
            if (mine && who && along > 0 && side(true).size() < fits()) g.drawString(font, Tidepool.fit(font, tr("along", along), w - 24), x + 12, rowsTop() + side(true).size() * ROW + 4, Hide.DIM, true);
            if (mine && !who) {
                int bx = x + 8, bw = w - 16, y = foot() - 27;
                g.fill(bx, y, bx + bw, y + 3, 0xFF1A0F0A);
                g.fill(bx, y, bx + (int) (bw * Math.min(1, load() / (double) Math.max(1, most(false)))), y + 3, Hide.GOLD);
            }
            int all = side(mine).size(), fits = fits();
            if (all > fits) {
                int h = fits * ROW, bar = Math.max(8, h * fits / all), y = rowsTop() + (h - bar) * scroll[mine ? 1 : 0] / (all - fits);
                g.fill(x + w - 8, y, x + w - 6, y + bar, Hide.FAINT);
            }
        }
        if (who && picked != null) card(g);
        for (Renderable r : renderables) r.render(g, mouseX, mouseY, partialTick);
        if (!who) for (Renderable r : renderables) if (r instanceof Row row && row.isHoveredOrFocused()) {
            beside(g, row);
            break;
        }
        WonScreen.dark(g, width, height);
    }

    /** What is said of a row, on a hide of its own beside the list. */
    private void beside(GuiGraphics g, Row row) {
        List<FormattedCharSequence> lines = font.split(about(row.thing), 150);
        int w = lines.stream().mapToInt(font::width).max().orElse(0) + 18, high = lines.size() * 10 + 15;
        int x = row.mine ? left(true) - w - 3 : left(false) + wide() + 3, y = Math.min(row.getY() - 4, foot() - high);
        g.pose().pushPose();
        g.pose().translate(0, 0, 200);
        Hide.patch(g, x, y, w, high);
        for (int i = 0; i < lines.size(); i++) g.drawString(font, lines.get(i), x + 9, y + 8 + i * 10 + (i > 0 ? 1 : 0), Hide.CREAM, true);
        g.flush();
        g.pose().popPose();
    }

    private record Line(FormattedCharSequence text, int x, int y) {}

    private List<Line> lines(String s, int wide, int x, int y) {
        List<Line> out = new ArrayList<>();
        for (FormattedCharSequence l : font.split(Component.literal(s), wide)) out.add(new Line(l, x, y + out.size() * 10));
        return out;
    }

    private void card(GuiGraphics g) {
        int w = card(), high = CARD, x = width / 2 - w / 2, y = foot() - high;
        Hide.patch(g, x, y, w, high);
        String name = name(picked);
        if (minecraft.font.width(Tidepool.title(name)) <= w - 18) g.drawString(minecraft.font, Tidepool.title(name), x + 9, y + 9, Hide.GOLD, true);
        else for (Line l : lines(name, w - 18, x + 9, font.width(name) > w - 18 ? y + 4 : y + 9)) g.drawString(font, l.text, l.x, l.y, Hide.GOLD, true);
        Squad s = told().caught().get(picked.i);
        int pays = CivTuning.money(CaptiveRules.ransom(s, new UUID(0, 0)));
        String each = tr("each", Money.text(pays).getString());
        fact(g, 0, "pays", font.width(each + tr("pays")) > card() - 20 ? tr("each", Tidepool.number(pays)) : each);
        fact(g, 1, "joins", tr("percent", Math.round(CaptiveRules.agrees(s.rank()) * 100)));
        fact(g, 2, "guards", tr("troops", CaptiveRules.GUARDS));
    }

    private void fact(GuiGraphics g, int row, String key, String is) {
        int w = card(), x = width / 2 - w / 2, y = foot() - CARD + 24 + row * 11;
        if (font.width(tr(key)) > w - 20 - font.width(is)) key += ".short";
        g.drawString(font, Tidepool.fit(font, tr(key), w - 20 - font.width(is)), x + 9, y, Hide.DIM, true);
        Tidepool.right(g, font, is, x + w - 9, y, Hide.CREAM, true);
    }

    /** What is said of one of the spoils when it is pointed at. */
    private static Component about(Thing t) {
        MutableComponent out = Component.literal(name(t)).withColor(Hide.GOLD & 0xFFFFFF);
        switch (t.kind) {
            case CAPTIVE -> {}
            case WEAPON -> {
                Prize p = spoils().weapons().get(t.i);
                WeaponStats is = WeaponStats.of(p.design(), p.quality()), was = ClientWeapons.book().wornBy(Minecraft.getInstance().player.getUUID()).map(Weapon::stats).orElse(null);
                Genome body = ClientForms.self().map(f -> f.genome).orElse(null);
                double raw = body == null ? 0 : StatCalculator.profile(body, PartDataLoader.INSTANCE).stats().attack() - 1;
                compare(out, "damage", was == null ? 1 + CombatRules.playerBodyAttack(raw) : was.blow(raw), is.blow(raw));
                compare(out, "reach", was == null ? 0 : was.reach(), is.reach());
                compare(out, "speed", was == null ? 2 : was.rate(), is.rate());
                line(out, Tidepool.tr(was == null ? "market.weapon.bare" : "market.weapon.yours"));
                line(out, tr("at_nest"));
            }
            case GOODS -> line(out, tr("goods.sells"));
            case FOOD -> {
                int mouths = Math.max(1, told().numbers().mouths() + java.util.Arrays.stream(WonField.captives).sum());
                line(out, tr("lasts", (told().numbers().food() + spoils().food(WonField.food)) / mouths));
            }
        }
        if (all(t) > 1) line(out, tr("keys"));
        return out;
    }

    private static void line(MutableComponent out, String s) {
        out.append(Component.literal("\n" + s).withColor(Hide.DIM & 0xFFFFFF));
    }

    /** What it is with what the player fights with now, and with this one. */
    private static void compare(MutableComponent out, String key, double was, double is) {
        String a = num(was), b = num(is);
        out.append(Component.literal("\n" + tr(key) + " " + (a.equals(b) ? "" : a + " \u2192 ")));
        out.append(Component.literal(b).withColor((a.equals(b) ? Hide.CREAM : is > was ? Hide.GOOD : Hide.BAD) & 0xFFFFFF));
    }

    private static String num(double v) {
        return String.format(Locale.ROOT, "%.1f", v);
    }

    private static String name(Thing t) {
        return switch (t.kind) {
            case CAPTIVE -> PartyKit.name(told().caught().get(t.i));
            case WEAPON -> WeaponDrawing.title(spoils().weapons().get(t.i).design(), spoils().weapons().get(t.i).quality());
            case GOODS -> good(spoils().good());
            case FOOD -> tr("food.name");
        };
    }

    /** One row: a click picks it, a click on its arrow or a second one on the row moves it across. */
    private final class Row extends AbstractButton {
        private final Thing thing;
        private final boolean mine;

        Row(Thing thing, boolean mine, int x, int y, int w) {
            super(x, y, w, ROW - 1, Component.literal(name(thing)));
            this.thing = thing;
            this.mine = mine;
            if (!who || all(thing) < 2) return;
            setTooltip(Tooltip.create(Component.literal(tr("keys"))));
            setTooltipDelay(java.time.Duration.ofMillis(700));
        }

        private boolean chosen() {
            return thing.equals(picked) && mine == pickedMine;
        }

        @Override
        public void onClick(double mouseX, double mouseY) {
            if (mouseX >= getX() + width - MOVES || chosen()) move(thing, mine, amount());
            else choose();
        }

        private void choose() {
            pick(thing, mine);
            rebuildWidgets();
        }

        /** With the keys or a controller. */
        @Override
        public void onPress() {
            if (chosen()) move(thing, mine, amount());
            else choose();
        }

        @Override
        public void playDownSound(SoundManager sounds) {
            Tidepool.click();
        }

        @Override
        protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
            int x = getX(), y = getY(), right = x + width - 5;
            Hide.hollow(g, x, y, width, height, isHoveredOrFocused(), chosen());
            boolean art = width >= 130;
            int tx = art ? x + 32 : x + 7;
            String sub = "", much = count(thing, mine) > 1 || thing.kind != Kind.WEAPON ? String.valueOf(count(thing, mine)) : "";
            switch (thing.kind) {
                case CAPTIVE -> {
                    Squad s = told().caught().get(thing.i);
                    if (art) WonField.body(s.species()).ifPresent(b -> TroopLooks.portrait(g, b, s.troop().orElse(null), 0x8A8274, x + 3, y + 2, 26, 22));
                    sub = tr("tier", PartyKit.roman(s.rank().tier()));
                }
                case WEAPON -> {
                    Prize p = spoils().weapons().get(thing.i);
                    if (art) TakeScreen.this.art.whole(g, armed(), p.design(), x + 16, y + 13, 24);
                    int pays = MarketRules.weapon(p.design(), p.quality());
                    String sells = tr("worth", Money.text(pays).getString());
                    if (font.width(sells) > right - tx - 8) sells = tr("worth", Tidepool.number(pays));
                    sub = sells;
                }
                case GOODS -> {
                    if (art) g.renderItem(item(spoils().good()), x + 8, y + 5);
                    sub = tr("load_each");
                }
                case FOOD -> {
                    if (art) g.renderItem(new ItemStack(Items.BREAD), x + 8, y + 5);
                    sub = tr("load_food", FieldSpoils.FOOD_LOAD);
                }
            }
            int room = right - tx - (much.isEmpty() ? 0 : font.width(much) + 4) - (thing.kind == Kind.WEAPON ? 8 : 0);
            List<Line> name = lines(getMessage().getString(), room, tx, y + 4);
            if (name.size() > 1) name = lines(getMessage().getString(), room, tx, y + 3);
            for (Line l : name.subList(0, Math.min(2, name.size()))) g.drawString(font, l.text, l.x, l.y, Hide.CREAM, true);
            if (name.size() == 1) g.drawString(font, Tidepool.fit(font, sub, right - tx - 8), tx, y + 15, Hide.DIM, true);
            Tidepool.right(g, font, much, right, y + 5, Hide.GOLD, true);
            boolean can = mine || room() > 0;
            Tidepool.right(g, font, mine ? "\u2190" : "\u2192", right, y + 15, can ? Hide.CREAM : Hide.FAINT, true);
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput out) {
            defaultButtonNarrationText(out);
        }
    }

    // ---- for pictures -------------------------------------------------------------------------------------------------

    static void forShots(boolean who) {
        open(who);
    }
}
