package dev.primordia.neoforge.client;

import dev.primordia.core.contest.BodyClass;
import dev.primordia.core.contest.Championship;
import dev.primordia.core.contest.ColosseumRules;
import dev.primordia.core.contest.RingSide;
import dev.primordia.core.contest.Fighter;
import dev.primordia.core.genome.Genome;
import dev.primordia.neoforge.client.editor.WeaponDrawing;
import dev.primordia.neoforge.client.ui.Hide;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.contest.Trials;
import dev.primordia.neoforge.network.ColosseumActionPayload;
import dev.primordia.neoforge.network.ColosseumPayload;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.List;
import java.util.Locale;

/**
 * A colosseum's screen (docs/championships.md), at its colosseum keeper and between the rounds: the prize on the left, the sides of the player's
 * next match on the right with everybody who entered under them, and at the foot the bet and the one thing to do. While no championship
 * is open it says where one is and offers a practice fight.
 */
public final class ColosseumScreen extends Screen {
    private static final int W = 420, H = 244, FOOT = 50, LIST = 52, BUTTON = 92;

    private final ColosseumPayload is;
    private final Championship contest;
    private final WeaponDrawing drawing = new WeaponDrawing();
    private Tidepool.Rect f;
    private int bet;

    public ColosseumScreen(ColosseumPayload is) {
        super(Component.translatable(is.contest().isPresent() ? "primordia.ui.colosseum.title" : "primordia.ui.colosseum.title.quiet", is.name()));
        this.is = is;
        this.contest = is.contest().orElse(null);
    }

    private static String tr(String key, Object... args) { return Tidepool.tr("colosseum." + key, args); }

    @Override
    protected void init() {
        this.font = Tidepool.font();
        f = Tidepool.frame(width, height, W, H);
        int y = f.bottom() - FOOT, x = f.right() - 12 - BUTTON;
        boolean entered = is.standing().entered();
        addRenderableWidget(Hide.plaque(tr(contest == null ? "practise" : entered ? "fight" : "enter"), () -> act(contest == null ? ColosseumActionPayload.PRACTICE : ColosseumActionPayload.FIGHT)).at(x, y + 4).wide(BUTTON).tall(22));
        addRenderableWidget(Hide.button(tr(entered ? "give_up" : "not_now"), entered ? () -> act(ColosseumActionPayload.GIVE_UP) : this::onClose).at(x, y + 29).wide(BUTTON));
        if (is.watch()) addRenderableWidget(Hide.button(tr("watch"), () -> act(ColosseumActionPayload.WATCH)).at(x, f.y() + 6).wide(BUTTON));
        if (contest == null) return;
        var less = Hide.button("-", () -> bet(-ColosseumRules.BET_STEP)).at(f.x() + 14, y + 4).wide(20);
        var more = Hide.button("+", () -> bet(ColosseumRules.BET_STEP)).at(f.x() + 14 + 22 + BET, y + 4).wide(20);
        less.active = bet > 0;
        more.active = bet + ColosseumRules.BET_STEP <= most();
        addRenderableWidget(less);
        addRenderableWidget(more);
    }

    private static final int BET = 74;

    private int most() { return Math.min(ColosseumRules.MOST_BET, is.standing().money()); }

    private void bet(int by) {
        bet = Math.max(0, Math.min(most(), bet + by));
        rebuildWidgets();
    }

    private void act(int what) {
        PacketDistributor.sendToServer(new ColosseumActionPayload(is.city(), what, bet));
        minecraft.setScreen(null);
    }

    @Override
    public void removed() { drawing.close(); }

    @Override
    public boolean isPauseScreen() { return false; }

    @Override
    public void renderBackground(GuiGraphics g, int mx, int my, float pt) { Tidepool.scrim(g, width, height); }

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        Genome body = ClientForms.self().map(s -> s.genome).orElse(null);
        if (body != null && contest != null) drawing.frame(g, body);
        renderBackground(g, mx, my, pt);
        Hide.patch(g, f.x(), f.y(), f.w(), f.h());
        g.drawString(font, Tidepool.title(Tidepool.fitTitle(font, getTitle().getString(), f.w() - 28 - (is.watch() ? BUTTON : 0))), f.x() + 14, f.y() + 10, Hide.CREAM, true);
        if (contest == null) quiet(g);
        else {
            int left = f.w() * 2 / 5, x = f.x() + left + 6, right = f.right() - 12, bottom = f.bottom() - FOOT - 8;
            if (body != null) PrizeCard.draw(g, font, drawing, body, contest.prize().design(), contest.prize().quality(), f.x() + 14, f.y() + 24, left - 20, bottom);
            sides(g, x, f.y() + 24, right - x, bottom - LIST - 6);
            everybody(g, x, bottom - LIST, right - x);
            foot(g);
        }
        for (var r : renderables) r.render(g, mx, my, pt);
    }

    // ---- while none is open -------------------------------------------------------------------------------------------

    private void quiet(GuiGraphics g) {
        int x = f.x() + 14, w = f.w() - 28, y = f.y() + 28;
        y = lines(g, tr("quiet"), x, y, w, Hide.CREAM) + 4;
        for (String place : is.places()) y = lines(g, place, x, y, w, Hide.GOLD) + 2;
        y += 6;
        y = lines(g, tr("practice"), x, y, w, Hide.CREAM) + 4;
        int col = Math.min(76, w / 5), at = x;
        for (int n : new int[] {3, 6, 10, 20, ColosseumRules.PRACTICE}) {
            Hide.hollow(g, at, y, col - 4, 28, false, false);
            Tidepool.centred(g, font, n == ColosseumRules.PRACTICE ? tr("all") : tr("beat", n), at + (col - 4) / 2, y + 5, Hide.DIM, false);
            Tidepool.centred(g, font, Tidepool.money(ColosseumRules.pay(n)), at + (col - 4) / 2, y + 16, Hide.GOLD, false);
            at += col;
        }
        lines(g, tr(is.standing().paidDay() ? "paid" : "once"), x, f.bottom() - FOOT + 6, f.w() - 40 - BUTTON, Hide.DIM);
    }

    private int lines(GuiGraphics g, String text, int x, int y, int w, int colour) {
        for (var line : font.split(Component.literal(text), w)) {
            g.drawString(font, line, x, y, colour, false);
            y += 10;
        }
        return y;
    }

    // ---- who fights --------------------------------------------------------------------------------------------------

    private boolean ours(int fighter) { return fighter == Championship.YOU || is.heroes().contains(fighter); }

    private String name(int fighter) { return fighter == Championship.YOU ? Tidepool.tr("contest.you") : contest.at(fighter).name(); }

    /** The sides of the match the player is in next, theirs first, each in a hollow of its own. */
    private void sides(GuiGraphics g, int x, int y, int w, int bottom) {
        int round = is.standing().round();
        var match = contest.round(round, is.standing().in()).stream().filter(m -> m.side(Championship.YOU) >= 0).findFirst().orElse(null);
        g.drawString(font, Tidepool.fit(font, round == Championship.ROUNDS - 1 ? tr("last") : tr("round", round + 1, Championship.ROUNDS), w), x, y, Hide.GOLD, true);
        BodyClass held = contest.held().orElse(BodyClass.HEAVY);
        y = lines(g, tr("contest", Trials.name(contest.contest()), Trials.name(held), Trials.tests(contest.contest())), x, y + 11, w, Hide.CREAM);
        if (is.standing().above() > 0) y = lines(g, Trials.above(contest.contest(), held, is.standing().above()).getString(), x, y, w, Hide.GOLD);
        y -= 10;
        if (match == null) return;
        List<List<Integer>> sides = new java.util.ArrayList<>(match.sides());
        sides.add(0, sides.remove(match.side(Championship.YOU)));
        y += 13;
        int rows = sides.size() / 2, each = (w - 6) / 2, tall = (bottom - y - (rows - 1) * 4) / rows, on = sides.getFirst().size();
        for (int s = 0; s < sides.size(); s++) {
            int sx = x + s % 2 * (each + 6), sy = y + s / 2 * (tall + 4), row = Math.min(14, (tall - 6) / on), top = sy + (tall - row * on) / 2;
            Hide.hollow(g, sx, sy, each, tall, false, s == 0);
            g.fill(sx + 2, sy + 3, sx + 5, sy + tall - 3, 0xFF000000 | RingSide.of(s, 0).rgb); // the colour they wear on the sand
            for (int i = 0; i < on; i++) {
                int who = sides.get(s).get(i), ty = top + i * row + (row - 7) / 2;
                boolean mine = ours(who);
                if (who != Championship.YOU) Hide.notches(g, sx + 7, ty, contest.at(who).grade(), mine ? Hide.GOLD : Hide.DIM);
                int tx = who == Championship.YOU ? sx + 7 : sx + 29;
                g.drawString(font, Tidepool.fit(font, name(who), sx + each - 5 - tx), tx, ty, mine ? Hide.GOLD : Hide.CREAM, false);
            }
        }
    }

    /** All sixteen, those who are out dim and struck through. */
    private void everybody(GuiGraphics g, int x, int y, int w) {
        int col = w / 4;
        for (int i = 0; i < Championship.FIGHTERS; i++) {
            int cx = x + i % 4 * col, cy = y + i / 4 * 13;
            boolean in = is.standing().in().contains(i), lord = i != Championship.YOU && i <= contest.lords();
            Hide.strip(g, cx, cy, col - 2, 12);
            String name = Tidepool.fit(font, name(i), col - 9);
            g.drawString(font, name, cx + 4, cy + 3, !in ? Hide.FAINT : ours(i) ? Hide.GOLD : lord ? Hide.TEAL : Hide.CREAM, false);
            if (!in) g.fill(cx + 3, cy + 6, cx + 5 + font.width(name), cy + 7, Hide.FAINT);
        }
    }

    // ---- the bet --------------------------------------------------------------------------------------------------------

    private void foot(GuiGraphics g) {
        var s = is.standing();
        int x = f.x() + 14, y = f.bottom() - FOOT, w = f.w() - 26 - BUTTON - 10;
        Hide.hollow(g, x + 21, y + 4, BET, 18, false, bet > 0);
        Tidepool.centred(g, font, bet == 0 ? tr("no_bet") : Tidepool.money(bet), x + 21 + BET / 2, y + 9, bet > 0 ? Hide.GOLD : Hide.DIM, false);
        int tx = x + BET + 50, all = s.staked() + ColosseumRules.pays(bet, s.round(), s.won());
        String odds = String.format(Locale.ROOT, "%.1f", ColosseumRules.odds(s.round(), s.won()));
        g.drawString(font, Tidepool.fit(font, all > 0 ? tr("pays", Tidepool.money(all)) : tr("odds", odds), x + w - tx), tx, y + 9, all > 0 ? Hide.GOLD : Hide.DIM, false);
        int at = y + 27;
        for (var line : font.split(Component.literal(tr("rules")), w)) {
            if (at > f.bottom() - 12) break;
            g.drawString(font, line, x, at, Hide.DIM, false);
            at += 10;
        }
    }
}
