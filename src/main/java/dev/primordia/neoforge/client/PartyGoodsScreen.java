package dev.primordia.neoforge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.primordia.core.civ.war.CarryRules;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.tribe.CampShots;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.war.PartyGoods;
import dev.primordia.neoforge.civ.war.PartyGoodsMenu;
import dev.primordia.neoforge.client.ui.Fine;
import dev.primordia.neoforge.client.ui.FinePress;
import dev.primordia.neoforge.client.ui.Theme;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.network.PartyGoodsActionPayload;
import dev.primordia.neoforge.network.PartyGoodsActionPayload.Action;
import dev.primordia.neoforge.network.PartyGoodsPayload;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.horse.AbstractChestedHorse;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

/**
 * The player's own slots on the left, what their party carries on the right, by kind and with no slots, and those who carry it in the world
 * between them (docs/party-goods.md).
 */
@EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT)
public final class PartyGoodsScreen extends AbstractContainerScreen<PartyGoodsMenu> implements CampView.Shown {
    /** GUI pixels: from the edge, from one place to the next, the top of both panels, inside of a panel, and its lines of words. */
    private static final int EDGE = 7, STEP = PartyGoodsMenu.STEP, TOP = 48, PAD = 5, WORDS = 13, BOTTOM = 56;
    private static final int WHITE = PlaceScreen.WHITE, SOFT = PlaceScreen.SOFT, GOLD = PlaceScreen.GOLD, BAD = PlaceScreen.BAD;
    /** The number that stands for the party's own food among the rows. */
    private static final int RATIONS = -1;

    private enum Show {
        ALL(s -> true), FOOD(s -> s.has(DataComponents.FOOD)), BLOCKS(s -> s.getItem() instanceof BlockItem && !s.has(DataComponents.FOOD)), GEAR(s -> s.getMaxStackSize() == 1 && !(s.getItem() instanceof BlockItem)),
        GOODS(s -> !FOOD.has.test(s) && !BLOCKS.has.test(s) && s.getMaxStackSize() > 1);

        final Predicate<ItemStack> has;

        Show(Predicate<ItemStack> has) { this.has = has; }
    }

    private enum Order { MOST, NAME, LOAD }

    // What the player last looked for stays for the next time.
    private static Show show = Show.ALL;
    private static Order order = Order.MOST;

    private final Map<Integer, PartyGoodsPayload.Row> rows = new HashMap<>();
    private PartyGoodsPayload.Head head = new PartyGoodsPayload.Head(PartyGoods.Where.AWAY, 0, 0, 0, 1000, List.of(), 0);
    private List<Genome> bodies = List.of();
    private List<PartyGoodsPayload.Row> shown = List.of();
    private EditBox search;
    private String looks = "";
    private int cols, lines, scroll, chosen;
    /** The kind of animal chosen in the list of who carries, or "". */
    private String beast = "";
    private boolean carriers;
    @Nullable private List<String> tip;

    public PartyGoodsScreen(PartyGoodsMenu menu, Inventory inv, Component title) { super(menu, inv, title); }

    static void got(PartyGoodsPayload m) {
        if (!(Minecraft.getInstance().screen instanceof PartyGoodsScreen s) || s.menu.containerId != m.menu()) return;
        s.told(m);
    }

    private void told(PartyGoodsPayload m) {
        if (m.first()) {
            rows.clear();
            bodies = m.bodies();
        }
        m.rows().forEach(r -> rows.put(r.id(), r));
        m.gone().forEach(rows::remove);
        head = m.head();
        sort();
    }

    private static String tr(String key, Object... args) { return Tidepool.tr("goods." + key, args); }

    private void send(Action a, int row, int amount) { send(a, row, amount, ""); }

    private void send(Action a, int row, int amount, String what) { PacketDistributor.sendToServer(new PartyGoodsActionPayload(a, menu.containerId, row, amount, what)); }

    // ---- what is shown ------------------------------------------------------------------------------------------------

    private void sort() {
        String for_ = looks.toLowerCase(Locale.ROOT).strip();
        List<PartyGoodsPayload.Row> all = new ArrayList<>(rows.values());
        if (head.rations() > 0) all.add(new PartyGoodsPayload.Row(RATIONS, new ItemStack(Items.BREAD), head.rations(), false, CarryRules.weight(1, 64), 0));
        Comparator<PartyGoodsPayload.Row> by = switch (order) {
            case MOST -> Comparator.comparingLong(r -> -r.count());
            case NAME -> Comparator.comparing(r -> name(r).toLowerCase(Locale.ROOT));
            case LOAD -> Comparator.comparingLong(r -> -r.count() * r.weighs());
        };
        shown = all.stream().filter(r -> show.has.test(r.one()) && (for_.isEmpty() || name(r).toLowerCase(Locale.ROOT).contains(for_)
                || BuiltInRegistries.ITEM.getKey(r.one().getItem()).toString().contains(for_))).sorted(by.thenComparing(PartyGoodsPayload.Row::id)).toList();
        if (shown.stream().noneMatch(r -> r.id() == chosen)) chosen = 0;
        scroll = Math.clamp(scroll, 0, Math.max(0, Math.ceilDiv(shown.size(), Math.max(1, cols)) - lines));
        if (minecraft != null) buttons();
    }

    private static String name(PartyGoodsPayload.Row r) { return r.id() == RATIONS ? tr("rations") : r.one().getHoverName().getString(); }

    @Nullable
    private PartyGoodsPayload.Row chosen() { return shown.stream().filter(r -> r.id() == chosen).findFirst().orElse(null); }

    /** What so many are called in a small place. */
    static String few(long n) {
        if (n < 1000) return String.valueOf(n);
        if (n < 10_000) return String.format(Locale.ROOT, "%.1fk", Math.floor(n / 100.0) / 10);
        return n < 1_000_000 ? n / 1000 + "k" : n / 1_000_000 + "M";
    }

    /** Stacks with a digit after the point where they aren't whole. */
    private static String stacks(long weight) {
        double n = (double) weight / CarryRules.STACK;
        return n < 0.1 && weight > 0 ? tr("under_tenth") : Math.abs(n - Math.rint(n)) < 0.05 ? Tidepool.number((int) Math.rint(n)) : String.format(Locale.ROOT, "%.1f", n);
    }

    // ---- where things are ---------------------------------------------------------------------------------------------

    private int mineWide() { return 9 * STEP + 2 * PAD; }

    private int partyX() { return width - EDGE - cols * STEP - 2 * PAD; }

    private int gridX() { return partyX() + PAD; }

    private int gridY() { return TOP + 2 * WORDS + PAD; }

    private int gridHigh() { return lines * STEP; }

    private boolean overParty(double x, double y) { return x >= partyX() && x < width - EDGE && y >= TOP && y < gridY() + gridHigh() + PAD; }

    @Nullable
    private PartyGoodsPayload.Row at(double x, double y) {
        int c = (int) Math.floor((x - gridX()) / STEP), r = (int) Math.floor((y - gridY()) / STEP), i = (r + scroll) * cols + c;
        return c < 0 || c >= cols || r < 0 || r >= lines || i >= shown.size() ? null : shown.get(i);
    }

    @Override
    protected void init() {
        cols = Math.clamp((width - 3 * EDGE - mineWide() - 2 * PAD - (width > 440 ? 50 : 0)) / STEP, 5, 12);
        lines = Math.clamp((height - TOP - 2 * WORDS - 2 * PAD - BOTTOM) / STEP, 2, 6);
        imageWidth = 9 * STEP;
        imageHeight = PartyGoodsMenu.HOTBAR + STEP;
        super.init();
        leftPos = EDGE + PAD;
        topPos = TOP + WORDS + PAD;
        buttons();
        view();
    }

    /** Fine pixels to GUI ones, and back. */
    private static double fine(double gui) { return Fine.from(gui); }

    private void buttons() {
        boolean typing = search != null && search.isFocused();
        clearWidgets();
        double x = fine(gridX()), y = fine(TOP + 4);
        for (Show s : Show.values()) {
            FinePress b = FinePress.word(tr("show." + s.name().toLowerCase(Locale.ROOT)), () -> {
                show = s;
                scroll = 0;
                sort();
            }).on(() -> show == s);
            if (x + b.wide() > fine(width - EDGE)) break;
            addRenderableWidget(b.at(x, y));
            x += b.wide() + 8;
        }
        FinePress by = tip(FinePress.word(tr("order." + order.name().toLowerCase(Locale.ROOT)), () -> {
            order = Order.values()[(order.ordinal() + 1) % Order.values().length];
            sort();
        }), "order.does");
        addRenderableWidget(by.at(fine(width - EDGE - PAD) - by.wide(), fine(TOP + 4 + WORDS)));
        int room = (int) (cols * STEP - by.wide() * width / fine(width) - 8);
        search = new EditBox(font, gridX() + 2, TOP + 4 + WORDS, Math.max(30, Math.min(120, room)), 10, Component.literal(tr("search")));
        search.setBordered(false);
        search.setMaxLength(40);
        search.setHint(Component.literal(tr("search")).withColor(SOFT & 0xFFFFFF));
        search.setValue(looks);
        search.setResponder(s -> {
            if (s.equals(looks)) return;
            looks = s;
            scroll = 0;
            sort();
        });
        addRenderableWidget(search);
        if (typing) setFocused(search);

        double low = fine(height) - 20, right = fine(width - EDGE);
        FinePress done = FinePress.word(tr("done"), this::onClose);
        addRenderableWidget(done.at(right -= done.wide(), low + 3));
        if (head.where().puts()) {
            FinePress all = tip(FinePress.gold(tr("store_all"), () -> send(Action.STORE_ALL, 0, 0)), "store_all.does");
            addRenderableWidget(all.at(right -= all.wide() + 10, low));
            if (head.near() > 0) {
                FinePress lead = tip(FinePress.word(tr("lead", head.near()), () -> send(Action.LEAD, 0, 0)), "lead.does");
                addRenderableWidget(lead.at(right - lead.wide() - 10, low + 3));
            }
        }
        double left = fine(EDGE);
        PartyGoodsPayload.Row r = chosen();
        List<FinePress> row = new ArrayList<>();
        if (!beast.isEmpty()) {
            if (head.where().takes()) row.add(FinePress.word(tr("give_back"), () -> {
                send(Action.GIVE_BACK, 0, 0, beast);
                beast = "";
                buttons();
            }));
        } else if (r != null && r.id() != RATIONS) {
            if (head.where().takes()) {
                row.add(FinePress.word(tr("take_one"), () -> send(Action.TAKE, r.id(), 1)));
                if (r.count() > 1 && r.one().getMaxStackSize() > 1) row.add(FinePress.word(tr("take_stack"), () -> send(Action.TAKE, r.id(), r.one().getMaxStackSize())));
                if (r.count() > 1) row.add(FinePress.word(tr("take_all"), () -> send(Action.TAKE, r.id(), Integer.MAX_VALUE)));
            }
            row.add(tip(FinePress.word(tr(r.kept() ? "unkeep" : "keep"), () -> send(Action.KEEP, r.id(), 0)), "keep.does"));
        }
        for (FinePress b : row) {
            addRenderableWidget(b.at(left, low + 3));
            left += b.wide() + 12;
        }
    }

    private static FinePress tip(FinePress b, String key) { return PlaceScreen.tip(b, Component.literal(tr(key))); }

    // ---- the mouse and the keys ---------------------------------------------------------------------------------------

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        if (search.isFocused() && !search.isMouseOver(x, y)) setFocused(null);
        if (!overParty(x, y) || getChildAt(x, y).isPresent()) {
            if (carriers && beastAt(x, y) != null) {
                beast = beastAt(x, y);
                chosen = 0;
                buttons();
                Tidepool.click();
                return true;
            }
            return super.mouseClicked(x, y, button);
        }
        if (!menu.getCarried().isEmpty()) {
            send(Action.STORE, 0, button == 1 ? 1 : menu.getCarried().getCount());
            return true;
        }
        PartyGoodsPayload.Row r = at(x, y);
        beast = "";
        boolean again = Touch.on() && r != null && r.id() == chosen; // a second tap takes a stack
        chosen = r == null ? 0 : r.id();
        buttons();
        if (r == null) return true;
        Tidepool.click();
        if (r.id() != RATIONS && head.where().takes()) {
            if (button == 1) send(Action.TAKE, r.id(), 1);
            else if (hasShiftDown() || again) send(Action.TAKE, r.id(), r.one().getMaxStackSize());
        }
        return true;
    }

    @Override
    public boolean mouseReleased(double x, double y, int button) { return overParty(x, y) && !isQuickCrafting ? true : super.mouseReleased(x, y, button); }

    /** What the pointer holds isn't thrown into the picture. */
    @Override
    protected boolean hasClickedOutside(double x, double y, int left, int top, int button) { return false; }

    @Override
    public boolean mouseScrolled(double x, double y, double dx, double dy) {
        if (!overParty(x, y) || dy == 0) return super.mouseScrolled(x, y, dx, dy);
        scroll = Math.clamp(scroll + (dy < 0 ? 1 : -1), 0, Math.max(0, Math.ceilDiv(shown.size(), cols) - lines));
        return true;
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (!search.isFocused()) return super.keyPressed(key, scan, mods);
        if (key == com.mojang.blaze3d.platform.InputConstants.KEY_ESCAPE) setFocused(null);
        else search.keyPressed(key, scan, mods);
        return true;
    }

    // ---- drawing ------------------------------------------------------------------------------------------------------

    @Override
    public void renderBackground(GuiGraphics g, int mx, int my, float pt) { renderBg(g, pt, mx, my); }

    @Override
    protected void renderLabels(GuiGraphics g, int mx, int my) {}

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        tip = null;
        super.render(g, mx, my, pt);
        if (carriers) try (Fine f = Fine.open(g)) {
            g.pose().translate(0, 0, 300);
            carriers(f, mx, my);
        }
        if (!menu.getCarried().isEmpty()) return;
        PartyGoodsPayload.Row r = getChildAt(mx, my).isPresent() ? null : at(mx, my);
        if (r != null && r.id() != RATIONS) {
            List<Component> says = new ArrayList<>(getTooltipFromItem(minecraft, r.one()));
            says.add(Component.literal(tr("with_party", Tidepool.number((int) r.count()))).withColor(GOLD & 0xFFFFFF));
            if (head.where().takes()) says.add(Component.literal(tr("clicks")).withColor(SOFT & 0xFFFFFF));
            g.renderComponentTooltip(font, says, mx, my);
        } else if (r != null) tip = List.of(tr("rations"), tr("rations.does"));
        if (tip != null) Theme.CIV.tooltip(g, font, tip, mx, my, width, height);
        renderTooltip(g, mx, my);
    }

    private void panel(GuiGraphics g, int x, int wide, int high) { g.fill(x, TOP, x + wide, TOP + high, 0x96160F0B); }

    private static void place(GuiGraphics g, int x, int y, boolean on) {
        g.fill(x, y, x + STEP, y + STEP, on ? GOLD : 0x5CC8B18A);
        g.fill(x + 1, y + 1, x + STEP - 1, y + STEP - 1, on ? 0xE0463425 : 0xB0241A14);
    }

    @Override
    protected void renderBg(GuiGraphics g, float pt, int mx, int my) {
        g.fillGradient(0, 0, width, 70, 0x8A120B08, 0x00120B08);
        g.fillGradient(0, height - 80, width, height, 0x00120B08, 0xC8120B08);
        panel(g, EDGE, mineWide(), WORDS + 2 * PAD + imageHeight);
        for (var s : menu.slots) place(g, leftPos + s.x - 1, topPos + s.y - 1, false);
        panel(g, partyX(), cols * STEP + 2 * PAD, 2 * WORDS + 2 * PAD + gridHigh());
        g.fill(gridX(), TOP + 2 + WORDS, gridX() + search.getWidth() + 4, TOP + 2 + WORDS + 11, 0x80140D0B);
        for (int i = 0; i < cols * lines; i++) {
            int n = i + scroll * cols, x = gridX() + i % cols * STEP, y = gridY() + i / cols * STEP;
            PartyGoodsPayload.Row r = n < shown.size() ? shown.get(n) : null;
            place(g, x, y, r != null && r.id() == chosen);
            if (r == null) continue;
            g.renderItem(r.one(), x + 1, y + 1);
            g.renderItemDecorations(font, r.one(), x + 1, y + 1, ""); // how worn it is
            count(g, r, x, y);
        }
        int all = Math.ceilDiv(shown.size(), cols);
        if (all > lines) {
            int high = Math.max(6, gridHigh() * lines / all), y = gridY() + (gridHigh() - high) * scroll / (all - lines);
            g.fill(width - EDGE - 3, y, width - EDGE - 1, y + high, 0xFFC8B18A);
        }
        try (Fine f = Fine.open(g)) { words(f, mx, my); }
    }

    private void count(GuiGraphics g, PartyGoodsPayload.Row r, int x, int y) {
        g.pose().pushPose();
        g.pose().translate(0, 0, 200);
        if (r.count() > 1) {
            String s = few(r.count());
            float k = Math.min(1, 16f / font.width(s));
            g.pose().pushPose();
            g.pose().translate(x + STEP - font.width(s) * k, y + STEP - 8 * k - 1, 0);
            g.pose().scale(k, k, 1);
            g.drawString(font, s, 0, 0, 0xFFFFFF, true);
            g.pose().popPose();
        }
        if (r.kept()) Tidepool.icon(g, "lock", x, y);
        g.pose().popPose();
    }

    /** All the words that are no buttons. */
    private void words(Fine f, int mouseX, int mouseY) {
        double left = fine(EDGE), right = fine(width - EDGE), half = fine(width) / 2 - left - 6;
        double mx = fine(mouseX), my = fine(mouseY);
        f.say(Tidepool.title(tr("personal")), left, 9, WHITE, 0);
        int free = (int) minecraft.player.getInventory().items.stream().filter(ItemStack::isEmpty).count();
        f.say(Component.literal(tr("slots", free, 36)), left, 24, SOFT, 0);
        f.say(Component.literal(tr("own_slots")), fine(leftPos), fine(TOP + 4), SOFT, 0);
        f.say(Tidepool.title(tr("party")), right, 9, WHITE, 1);

        boolean over = head.load() > head.capacity(), known = head.capacity() > 0;
        String load = known ? tr("load", Tidepool.number((int) CarryRules.stacks(head.load())), Tidepool.number((int) CarryRules.stacks(head.capacity()))) : tr("load_only", Tidepool.number((int) CarryRules.stacks(head.load())));
        f.say(Component.literal(load), right, 24, over && known ? BAD : WHITE, 1);
        int slower = (int) Math.round((1000 - head.pace()) / 10.0);
        String why = head.where() == PartyGoods.Where.WITH ? slower == 0 ? tr("no_slower") : tr("slower", slower) : tr("where." + head.where().name().toLowerCase(Locale.ROOT));
        String fit = Tidepool.fit(font, why, (int) Math.max(half, 60));
        f.say(Component.literal(fit), right, 35, head.where() != PartyGoods.Where.WITH || over ? BAD : SOFT, 1);
        double wide = Math.max(font.width(load), font.width(fit)), end = right - wide - 8;
        int bar = (int) Math.min(110, end - fine(width) / 2);
        if (known && bar >= 40) {
            f.bar(4, end - bar, 26, bar, over ? Fine.THEM : Fine.GOLD, Math.min(1, (double) head.load() / head.capacity()));
            wide += bar + 8;
        }
        boolean on = mx >= right - wide && my >= 20 && my < 46;
        carriers = !head.lines().isEmpty() && menu.getCarried().isEmpty() && (on || carriers && inCarriers(mx, my));
        if (carriers) f.rule(right - font.width(load), 33, font.width(load));

        double low = fine(height) - 20;
        PartyGoodsPayload.Row r = chosen();
        double room = fine(width) - 2 * left;
        if (!beast.isEmpty()) {
            head.lines().stream().filter(l -> l.kind().equals(beast)).findFirst().ifPresentOrElse(l -> {
                f.say(Component.literal(who(l)), left, low - 24, GOLD, 0);
                f.say(Component.literal(tr("beast.does")), left, low - 12, SOFT, 0);
            }, () -> beast = "");
        } else if (r != null) {
            String name = Tidepool.fit(font, name(r), (int) (room * 0.5));
            f.say(Component.literal(name), left, low - 24, GOLD, 0);
            if (r.id() == RATIONS) f.say(Component.literal(tr("rations.does")), left, low - 12, SOFT, 0);
            else {
                int own = minecraft.player.getInventory().items.stream().filter(s -> s.is(r.one().getItem())).mapToInt(ItemStack::getCount).sum();
                f.say(Component.literal(tr("counts", Tidepool.number((int) r.count()), Tidepool.number(own))), left + font.width(name) + 8, low - 24, WHITE, 0);
                String says = tr("weighs", stacks(r.count() * r.weighs())) + (r.kept() ? " " + tr("kept") : "");
                f.say(Component.literal(Tidepool.fit(font, says, (int) room)), left, low - 12, SOFT, 0);
            }
        } else if (rows.isEmpty() && head.where().puts()) f.say(Component.literal(Tidepool.fit(font, tr("empty"), (int) room)), left, low - 12, SOFT, 0);
    }

    // ---- who carries --------------------------------------------------------------------------------------------------

    private static final double LIST = 170, LINE = 11;

    private double listX() { return fine(width - EDGE) - LIST; }

    private double listHigh() { return LINE * (head.lines().size() + 2) + 14; }

    private boolean inCarriers(double mx, double my) { return mx >= listX() - 4 && my >= 20 && my < 46 + listHigh(); }

    private boolean isBeast(PartyGoods.Line l) { return l.kind().contains(":"); }

    /** The kind of animal whose line is at a place of the window, or null. */
    @Nullable
    private String beastAt(double x, double y) {
        double mx = fine(x), i = (fine(y) - 46 - 5 - LINE) / LINE;
        if (mx < listX() || i < 0 || i >= head.lines().size()) return null;
        PartyGoods.Line l = head.lines().get((int) i);
        return isBeast(l) ? l.kind() : null;
    }

    private void carriers(Fine f, int mouseX, int mouseY) {
        double x = listX(), y = 46;
        f.box(x, y, LIST, listHigh(), 0xF0160F0B);
        f.say(Component.literal(tr("carriers")), x + 6, y += 5, GOLD, 0);
        String over = beastAt(mouseX, mouseY);
        for (PartyGoods.Line l : head.lines()) {
            y += LINE;
            boolean hot = l.kind().equals(over);
            f.say(Component.literal(Tidepool.fit(font, who(l), (int) LIST - 50)), x + 6, y, hot ? GOLD : WHITE, 0);
            f.say(Component.literal(stacks(l.carries())), x + LIST - 6, y, hot ? GOLD : WHITE, 1);
        }
        y += LINE + 2;
        f.box(x + 6, y, LIST - 12, 0.5, 0xFFC8B18A);
        f.say(Component.literal(tr("carriers.all")), x + 6, y + 4, SOFT, 0);
        f.say(Component.literal(stacks(head.capacity())), x + LIST - 6, y + 4, GOLD, 1);
    }

    private String who(PartyGoods.Line l) {
        return switch (l.kind()) {
            case "troops" -> tr(l.n() == 1 ? "who.troop" : "who.troops", l.n());
            case "you" -> tr(l.strong() ? "who.you.hauler" : "who.you");
            case "hero" -> l.strong() ? tr("who.hauler", l.name()) : l.name();
            default -> {
                String what = kind(l.kind()).map(t -> t.getDescription().getString()).orElse(l.kind());
                yield tr(l.strong() ? "who.packs" : "who.beasts", l.n(), what);
            }
        };
    }

    private static java.util.Optional<EntityType<?>> kind(String id) { return BuiltInRegistries.ENTITY_TYPE.getOptional(ResourceLocation.tryParse(id)); }

    // ---- the picture --------------------------------------------------------------------------------------------------

    private static final double HALF = 4.6;
    /** Where they stand: how far to the viewer, and how far to the right. */
    private static final double[] YOU = {2.3, -0.7};
    private static final double[][] HEROES = {{1, -2.1}, {0.2, -3.4}, {-0.8, -4.2}}, TROOPS = {{-1.6, 0}, {-1.7, -1.5}, {-1.7, 1.5}, {-1.9, -3}, {-1.9, 3}}, BEASTS = {{1.3, 1.5}, {0.3, 3}, {-0.6, 4.4}};

    @Nullable private MusterYard.Yard yard;
    private final Map<Object, CreatureEntity> made = new HashMap<>();
    private final Map<String, LivingEntity> animals = new HashMap<>();
    private final Map<double[], Vec3> floors = new HashMap<>();

    private Vec3 spot(double[] at) { return floors.computeIfAbsent(at, z -> CampView.free(CampShots.spot(yard.middle(), yard.dir(), at[0], at[1]), yard.dir())); }

    private void view() {
        if (minecraft.level == null || minecraft.player == null) return;
        double aspect = (double) width / Math.max(1, height);
        if (yard == null) yard = MusterYard.find(null, HALF, aspect);
        CampView.to(yard.shot(HALF, aspect));
        gather();
    }

    @Nullable
    private CreatureEntity body(Object who, @Nullable Genome g) {
        if (g == null) return null;
        return made.computeIfAbsent(who, z -> {
            CreatureEntity c = Primordia.CREATURE.get().create(minecraft.level);
            c.setGenome(g);
            c.setId(-8200 - made.size());
            c.setPos(minecraft.player.position());
            return c;
        });
    }

    private void stand(List<CampView.Stands> cast, @Nullable CreatureEntity c, double[] at) {
        if (c == null) return;
        Vec3 feet = spot(at);
        double[] viewer = CampShots.spot(yard.middle(), yard.dir(), 9, 0);
        cast.add(new CampView.Stands(c, feet, (float) CampShots.facing(new double[]{feet.x, feet.y, feet.z}, viewer), TroopYardScreen.whole(c)));
    }

    /** Stands everybody in the picture. Once a tick, as they come and go. */
    private void gather() {
        if (yard == null) return;
        List<CampView.Stands> cast = new ArrayList<>();
        stand(cast, body("you", ClientForms.self().map(f -> f.genome).orElse(null)), YOU);
        List<PartyGoods.Line> heroes = head.lines().stream().filter(l -> l.kind().equals("hero")).toList();
        for (int i = 0; i < Math.min(HEROES.length, heroes.size()); i++) if (minecraft.level.getEntity(heroes.get(i).entity()) instanceof CreatureEntity c && c.genome().isPresent()) stand(cast, c, HEROES[i]);
        for (int i = 0; i < Math.min(TROOPS.length, bodies.size()); i++) stand(cast, body(i, bodies.get(i)), TROOPS[i]);
        Set<Integer> without = PlaceScreen.others();
        CampView.cast(cast, without);
        CampView.more(this::beasts);
    }

    @Override
    protected void containerTick() {
        if (minecraft.player.hurtTime > 0) onClose(); // struck, they are back in their own eyes at once
        else gather();
    }

    private void beasts(PoseStack pose, Vec3 cam, MultiBufferSource.BufferSource buffers) {
        if (yard == null || minecraft.level == null) return;
        int i = 0;
        for (PartyGoods.Line l : head.lines()) {
            if (!isBeast(l) || i >= BEASTS.length) continue;
            LivingEntity e = animals.computeIfAbsent(l.kind() + l.strong(), z -> animal(l));
            if (e == null) continue;
            Vec3 at = spot(BEASTS[i++]);
            double[] viewer = CampShots.spot(yard.middle(), yard.dir(), 9, -4);
            float yaw = (float) CampShots.facing(new double[]{at.x, at.y, at.z}, viewer);
            e.setPos(at);
            e.yBodyRot = e.yBodyRotO = e.yHeadRot = e.yHeadRotO = yaw;
            e.setYRot(yaw);
            e.yRotO = yaw;
            minecraft.getEntityRenderDispatcher().render(e, at.x - cam.x, at.y - cam.y, at.z - cam.z, yaw, 1, pose, buffers, LevelRenderer.getLightColor(minecraft.level, BlockPos.containing(at.add(0, 0.5, 0))));
        }
    }

    @Nullable
    private LivingEntity animal(PartyGoods.Line l) {
        Entity e = kind(l.kind()).map(t -> (Entity) t.create(minecraft.level)).orElse(null);
        if (e instanceof AbstractChestedHorse h) h.setChest(l.strong());
        return e instanceof LivingEntity x ? x : null;
    }

    // ---- the way here -------------------------------------------------------------------------------------------------

    /** The two words over the player's own inventory, from the Civilization stage on. */
    @SubscribeEvent
    public static void tabs(ScreenEvent.Init.Post e) {
        if (!(e.getScreen() instanceof InventoryScreen s) || !ShortcutRow.shows()) return;
        e.addListener(new Tab(s, "personal"));
        e.addListener(new Tab(s, "party"));
    }

    private static final class Tab extends net.minecraft.client.gui.components.AbstractWidget {
        private final InventoryScreen over;
        private final boolean party;

        Tab(InventoryScreen over, String key) {
            super(0, 0, 10, 12, Component.literal(tr(key)));
            this.over = over;
            party = key.equals("party");
            setWidth(Tidepool.font().width(getMessage()) + 6);
        }

        /** The recipe book moves the inventory aside, and these go with it. */
        @Override
        protected void renderWidget(GuiGraphics g, int mx, int my, float pt) {
            setPosition(over.getGuiLeft() + (party ? Tidepool.font().width(tr("personal")) + 14 : 2), Math.max(1, over.getGuiTop() - 13));
            try (Fine f = Fine.open(g)) {
                double x = fine(getX() + 3), y = fine(getY() + 2);
                f.say(getMessage(), x, y, party ? isHoveredOrFocused() ? 0xFFF0D08C : 0xFFC9B894 : WHITE, 0);
                if (!party) f.rule(x, y + 9, Tidepool.font().width(getMessage()));
            }
        }

        @Override
        public void onClick(double x, double y) {
            if (!party) return;
            over.onClose();
            PacketDistributor.sendToServer(PartyGoodsActionPayload.OPEN);
        }

        @Override
        protected void updateWidgetNarration(net.minecraft.client.gui.narration.NarrationElementOutput out) { defaultButtonNarrationText(out); }
    }

    /** What the pointer holds isn't thrown away by letting go over one of them. */
    @SubscribeEvent
    public static void released(ScreenEvent.MouseButtonReleased.Pre e) {
        if (!(e.getScreen() instanceof InventoryScreen s) || s.children().stream().noneMatch(c -> c instanceof Tab b && b.isMouseOver(e.getMouseX(), e.getMouseY()))) return;
        s.setDragging(false);
        e.setCanceled(true);
    }

    // ---- pictures -----------------------------------------------------------------------------------------------------

    /** Shows made-up goods ({@link PartyShots}). */
    static void forShots(PartyGoodsPayload m, boolean carriers) {
        Minecraft mc = Minecraft.getInstance();
        PartyGoodsScreen s = new PartyGoodsScreen(new PartyGoodsMenu(m.menu(), mc.player.getInventory()), mc.player.getInventory(), Component.empty());
        mc.setScreen(s);
        s.told(m);
        s.chosen = m.rows().getFirst().id();
        s.buttons();
        s.carriers = carriers;
    }
}
