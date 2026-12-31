package dev.primordia.neoforge.client;

import dev.primordia.core.phone.Finger;
import dev.primordia.neoforge.civ.rival.CityTalk;
import dev.primordia.neoforge.client.editor.Hall;
import dev.primordia.neoforge.client.ui.Fine;
import dev.primordia.neoforge.client.ui.FinePress;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.money.Money;
import dev.primordia.neoforge.network.CityOfferPayload;
import dev.primordia.neoforge.network.CityTalkActionPayload;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

import java.util.List;

/**
 * The table where a town offers to buy a whole city ({@code docs/city-bars.md}, "Buying a city"): the two of them in a hall ({@link Hall})
 * with the five sums that can be offered lying between them as piles of coins. One is picked, and nothing is offered before the gold button.
 */
public final class CityOfferScreen extends Screen implements Slides {
    private static final int BONE = 0xFFFFFAEA, SAND = 0xFFC9B894, GOLD = 0xFFF0C766, GOOD = 0xFF8FD6A0, BAD = 0xFFF0A08A;
    private static final double EDGE = 10;

    private CityOfferPayload deal;
    private final Hall hall = new Hall();
    private int picked;

    private CityOfferScreen(CityOfferPayload deal) {
        super(Component.literal(deal.city()));
        this.deal = deal;
        picked = first();
    }

    public static void open(CityOfferPayload deal) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof CityOfferScreen s && s.deal.entity() == deal.entity()) {
            s.deal = deal;
            if (!deal.sold()) s.picked = s.first();
            s.rebuildWidgets();
        } else mc.setScreen(new CityOfferScreen(deal));
    }

    /** The one it opens on: the lowest that is neither refused nor beyond what the town can pay. */
    private int first() {
        int from = Math.clamp(Math.max(deal.refused() + 1, deal.hint()), 0, Math.max(0, deal.offers().size() - 1));
        return pays(from) || deal.refused() < 0 || !pays(deal.refused()) ? from : deal.refused();
    }

    private boolean pays(int i) { return i < deal.offers().size() && deal.offers().get(i) <= deal.reach(); }

    private boolean can() { return !deal.sold() && deal.no().isEmpty() && pays(picked); }

    private int sum() { return deal.offers().isEmpty() ? 0 : deal.offers().get(picked); }

    private void pick(int i) {
        if (deal.sold() || i < 0 || i >= deal.offers().size() || i == picked) return;
        picked = i;
        rebuildWidgets();
    }

    private void offer() {
        if (can()) PacketDistributor.sendToServer(new CityTalkActionPayload(deal.entity(), CityTalk.OFFER + picked));
    }

    // ---- where things are ----------------------------------------------------------------------------------------------------

    private static String tr(String key, Object... args) { return Tidepool.tr("city_offer." + key, args); }

    private double fw() { return Fine.from(width); }

    private double fh() { return Fine.from(height); }

    /** Whether there is only room for few words. */
    private boolean small() { return fw() < 400; }

    /** What stands under a pile. */
    private String state(int i) {
        if (i == deal.refused()) return tr("refused");
        if (i < deal.refused()) return tr("lower");
        if (!pays(i)) return tr(small() ? "short.small" : "short");
        return tr(i == deal.hint() ? "enough" : "untried");
    }

    private double wide(int i) { return Math.max(font.width(Money.number(deal.offers().get(i))), font.width(state(i))); }

    /** The middle of the words under a pile: under the pile itself, or further apart where they would run into each other. */
    private double middle(int i) {
        int n = deal.offers().size();
        double most = 0, gap = 1e9;
        for (int k = 0; k < n; k++) most = Math.max(most, wide(k) + 9);
        for (int k = 1; k < n; k++) gap = Math.min(gap, Hall.pile(fw(), fh(), k)[0] - Hall.pile(fw(), fh(), k - 1)[0]);
        if (gap >= most) return Hall.pile(fw(), fh(), i)[0];
        double apart = Math.min(most, (fw() - 8) / n), mid = Math.clamp(Hall.pile(fw(), fh(), n / 2)[0], 4 + apart * n / 2, Math.max(4 + apart * n / 2, fw() - 4 - apart * n / 2));
        return mid + (i - (n - 1) / 2.0) * apart;
    }

    private double wordsY() { return Math.min(Hall.pile(fw(), fh(), 0)[1] + 5, fh() - 72); }

    @Override
    protected void init() {
        this.font = Tidepool.font();
        if (!deal.sold()) for (int i = 0; i < deal.offers().size(); i++) {
            int k = i;
            FinePress b = FinePress.word(Money.number(deal.offers().get(i)), () -> pick(k)).colour(i == picked ? GOLD : pays(i) ? BONE : SAND);
            addRenderableWidget(b.at(middle(i) - b.wide() / 2.0, wordsY()));
        }
        double right = fw() - EDGE;
        if (!deal.sold()) {
            FinePress gold = FinePress.gold(tr("offer", Money.number(sum())), this::offer);
            gold.active = can();
            right -= gold.wide();
            addRenderableWidget(gold.at(right, fh() - 26));
            right -= 13;
        }
        FinePress leave = FinePress.word(tr("leave"), this::onClose);
        addRenderableWidget(leave.at(right - leave.wide(), fh() - 22));
    }

    /** Where the words at the bottom have to end. */
    private double until() {
        int gold = deal.sold() ? 0 : FinePress.gold(tr("offer", Money.number(sum())), () -> {}).wide() + 13;
        return fw() - EDGE - gold - font.width(tr("leave")) - 14;
    }

    // ---- hands ---------------------------------------------------------------------------------------------------------------

    /** A pile, and the words under it, can be pressed as well as its sum. */
    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (super.mouseClicked(mx, my, button)) return true;
        double x = Fine.from(mx), y = Fine.from(my);
        if (button != 0 || deal.sold()) return false;
        for (int i = 0; i < deal.offers().size(); i++) {
            double[] pile = Hall.pile(fw(), fh(), i);
            boolean words = y >= wordsY() - 3 && y < wordsY() + 24 && Math.abs(x - middle(i)) <= wide(i) / 2 + 4;
            boolean coins = y < wordsY() - 3 && y > pile[1] - pile[2] && Math.abs(x - pile[0]) <= pile[3];
            if (!words && !coins) continue;
            Tidepool.click();
            pick(i);
            return true;
        }
        return false;
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double sx, double sy) {
        if (sy == 0) return false;
        pick(picked + (sy < 0 ? 1 : -1));
        return true;
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (key == GLFW.GLFW_KEY_LEFT || key == GLFW.GLFW_KEY_RIGHT) {
            pick(picked + (key == GLFW.GLFW_KEY_RIGHT ? 1 : -1));
            return true;
        }
        return super.keyPressed(key, scan, mods);
    }

    @Override
    public Finger.Slide slide(double x, double y, double dx, double dy) { return Finger.Slide.WHEEL; }

    // ---- drawing -------------------------------------------------------------------------------------------------------------

    @Override
    public void renderBackground(GuiGraphics g, int mx, int my, float pt) {}

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        Minecraft mc = Minecraft.getInstance();
        var them = mc.level != null && mc.level.getEntity(deal.entity()) instanceof CreatureEntity c && c.genome().isPresent() ? new Hall.Sitter(c.genome().get(), c.getUUID().hashCode(), c.dress()) : null;
        var me = mc.player == null ? null : ClientForms.self().map(f -> new Hall.Sitter(f.genome, mc.player.getUUID().hashCode())).orElse(null);
        hall.seat(me, them);
        hall.offers(deal.offers().size());
        hall.draw(g, width, height, switch (deal.mood()) {
            case CityOfferPayload.REFUSED -> -0.6;
            case CityOfferPayload.SOLD -> 0.2;
            case CityOfferPayload.GLAD -> 0.7;
            default -> 0;
        });
        try (Fine f = Fine.open(g)) {
            f.shade(0, 0, f.w, 34, 0xA00E0A08, false);
            f.shade(0, f.h - 78, f.w, 78, 0xE00E0A08, true);
            top(f);
            said(f);
            if (!deal.sold()) {
                for (int i = 0; i < deal.offers().size(); i++) under(f, i);
                bottom(f);
            }
        }
        for (var r : renderables) r.render(g, mx, my, pt);
    }

    private void top(Fine f) {
        String fund = Money.number(deal.fund()) + (small() ? "" : " " + Tidepool.tr("money.name")), of = tr(small() ? "fund.small" : "fund");
        f.say(Tidepool.title(fund), f.w - EDGE, 8, BONE, 1);
        f.say(Component.literal(of), f.w - EDGE, 22, SAND, 1);
        int room = (int) (f.w - EDGE * 2 - 12 - Math.max(font.width(Tidepool.title(fund)), font.width(of)));
        f.say(Tidepool.title(Tidepool.fitTitle(font, tr(small() ? "title.small" : "title", deal.city()), room)), EDGE, 8, BONE, 0);
        String price = deal.hint() >= 0 ? tr("hint", Money.number(deal.offers().get(deal.hint()))) : tr("secret", deal.speaker());
        if (font.width(price) > room) price = tr(deal.hint() >= 0 ? "hint.small" : "secret.small", deal.hint() >= 0 ? Money.number(deal.offers().get(deal.hint())) : "");
        f.say(Component.literal(Tidepool.fit(font, price, room)), EDGE, 22, SAND, 0);
    }

    /** What the city says, over the table. */
    private void said(Fine f) {
        List<String> lines = font.getSplitter().splitLines("\u201C" + Tidepool.named(deal.said()) + "\u201D", (int) Math.min(230, f.w - 40), Style.EMPTY).stream().map(l -> l.getString().strip()).toList();
        double wide = lines.stream().mapToInt(font::width).max().orElse(0) + 12, y = Math.max(40, f.h * 0.27);
        f.box((f.w - wide) / 2, y - 4, wide, lines.size() * 11 + 6, 0x96160F0B);
        int colour = deal.mood() == CityOfferPayload.REFUSED ? BAD : deal.sold() ? GOOD : BONE;
        for (int i = 0; i < lines.size(); i++) f.say(Component.literal(lines.get(i)), f.w / 2, y + 11 * i, colour, 0.5);
    }

    private void under(Fine f, int i) {
        double mid = middle(i), y = wordsY(), wide = wide(i) + 8;
        f.box(mid - wide / 2, y - 3, wide, 25, 0x9016100C);
        f.say(Component.literal(state(i)), mid, y + 11, i == deal.refused() ? BAD : !pays(i) ? SAND : i == deal.hint() ? GOOD : i == picked ? BONE : SAND, 0.5);
        if (i == picked) f.box(mid - wide / 2, y + 22, wide, 1, GOLD);
    }

    /** What the picked offer does, or why it can't be made. */
    private void bottom(Fine f) {
        int room = (int) (until() - EDGE);
        String sum = Money.number(sum());
        if (!deal.no().isEmpty() || !pays(picked)) {
            String why = deal.no().isEmpty() ? tr("no_money", sum) : Tidepool.named(deal.no());
            List<String> lines = font.getSplitter().splitLines(why, Math.max(60, room), Style.EMPTY).stream().map(l -> l.getString().strip()).toList();
            for (int i = 0; i < Math.min(3, lines.size()); i++) f.say(Component.literal(lines.get(i)), EDGE, f.h - 12 - 11 * (Math.min(3, lines.size()) - i), BAD, 0);
            return;
        }
        boolean own = deal.fund() < sum();
        String left = tr(own ? "left.purse" : "left", Money.number((own ? deal.purse() : deal.fund()) - sum())), yes = tr("yes", deal.speaker(), deal.city()), low = tr("low", deal.after());
        int after = font.width(sum) + 6;
        boolean one = after + font.width(left + " " + yes) <= room && font.width(low) <= room;
        double y = f.h - (one ? 30 : 41);
        f.say(Component.literal(sum), EDGE, y, GOLD, 0);
        f.say(Component.literal(one ? left + " " + yes : Tidepool.fit(font, left, room - after)), EDGE + after, y, BONE, 0);
        if (!one) f.say(Component.literal(Tidepool.fit(font, tr("yes.small", deal.speaker()), room)), EDGE, y += 11, SAND, 0);
        f.say(Component.literal(one ? low : Tidepool.fit(font, tr("low.small", deal.after()), room)), EDGE, y + 11, SAND, 0);
    }

    @Override
    public boolean isPauseScreen() { return false; }
}
