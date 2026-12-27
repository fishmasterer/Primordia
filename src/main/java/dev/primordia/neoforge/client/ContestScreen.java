package dev.primordia.neoforge.client;

import dev.primordia.core.companion.CombatRules;
import dev.primordia.core.contest.Contest;
import dev.primordia.core.contest.Fighter;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.look.FaceInput;
import dev.primordia.core.part.StatCalculator;
import dev.primordia.core.weapon.Piece;
import dev.primordia.core.weapon.Weapon;
import dev.primordia.core.weapon.TailStats;
import dev.primordia.core.weapon.WeaponStats;
import dev.primordia.neoforge.client.editor.WeaponDrawing;
import dev.primordia.neoforge.client.ui.CreaturePortrait;
import dev.primordia.neoforge.client.ui.Hide;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.data.PartDataLoader;
import dev.primordia.neoforge.network.TotemActionPayload;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;

/**
 * A championship (docs/championships.md): the prize on the left, the draw on the right as names on cords that are tied together round by
 * round, and whom the player meets next at the foot, beside the one thing to do.
 */
public final class ContestScreen extends Screen {
    private static final int W = 420, H = 232, FOOT = 50, CORD = 0xFFD8C49A, CORD_DARK = 0xFF8F7650, YOURS = Hide.GOLD;

    private final BlockPos totem;
    private final Screen parent;
    private final WeaponDrawing drawing = new WeaponDrawing();
    private Tidepool.Rect f;

    public ContestScreen(BlockPos totem, Screen parent) {
        super(Component.translatable("primordia.ui.contest.title"));
        this.totem = totem;
        this.parent = parent;
    }

    private static String tr(String key, Object... args) { return Tidepool.tr("contest." + key, args); }

    @Override
    protected void init() {
        this.font = Tidepool.font();
        f = Tidepool.frame(width, height, W, H);
        int y = f.bottom() - FOOT;
        if (ClientContest.open() != null && ClientContest.round() < 0)
            addRenderableWidget(Hide.plaque(tr("enter"), this::enter).at(f.right() - 12 - 84, y + 4).wide(84).tall(22));
        addRenderableWidget(Hide.button(tr("not_now"), this::onClose).at(f.right() - 12 - 84, y + 29).wide(84));
    }

    private void enter() {
        PacketDistributor.sendToServer(new TotemActionPayload(totem, TotemActionPayload.CONTEST, ""));
        minecraft.setScreen(null);
    }

    @Override
    public void onClose() { minecraft.setScreen(parent); }

    @Override
    public void removed() { drawing.close(); }

    @Override
    public boolean isPauseScreen() { return false; }

    @Override
    public void renderBackground(GuiGraphics g, int mx, int my, float pt) { Tidepool.scrim(g, width, height); }

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        Genome body = ClientForms.self().map(s -> s.genome).orElse(null);
        if (body != null) drawing.frame(g, body);
        renderBackground(g, mx, my, pt);
        Hide.patch(g, f.x(), f.y(), f.w(), f.h());
        g.drawString(font, Tidepool.title(tr("title")), f.x() + 14, f.y() + 10, Hide.CREAM, true);
        Contest c = ClientContest.open();
        if (c == null) Tidepool.centred(g, font, tr("none"), f.cx(), f.y() + f.h() / 2 - 10, Hide.DIM, false);
        else {
            int left = f.w() * 2 / 5;
            if (body != null) prize(g, c, body, f.x() + 14, f.y() + 24, left - 20);
            draw(g, c, f.x() + left + 6, f.y() + 24, f.right() - 12, f.bottom() - FOOT - 8);
            foot(g, c);
        }
        for (var r : renderables) r.render(g, mx, my, pt);
    }

    // ---- the prize ------------------------------------------------------------------------------------------

    private void prize(GuiGraphics g, Contest c, Genome body, int x, int y, int w) {
        int bottom = f.bottom() - FOOT - 8, words = 62, h = bottom - y - words;
        Hide.hollow(g, x, y, w, h, false, true);
        drawing.whole(g, body, c.prize(), x + w / 2, y + h / 2, Math.min(w, h) - 10);
        y += h + 5;
        g.drawString(font, Tidepool.fit(font, WeaponDrawing.title(c.prize(), c.quality()), w), x, y, Hide.GOLD, true);
        g.drawString(font, Tidepool.fit(font, WeaponDrawing.kind(c.prize()), w),
                x, y + 11, Hide.DIM, false);
        double raw = StatCalculator.profile(body, PartDataLoader.INSTANCE).stats().attack() - 1;
        Weapon worn = ClientWeapons.book().wornBy(minecraft.player.getUUID(), c.prize().family().way).orElse(null);
        double is, now, attack = 1 + CombatRules.playerBodyAttack(raw);
        if (c.prize().family() == Piece.Family.TAIL) {
            is = TailStats.of(c.prize(), c.quality()).slam(Math.max(2, attack));
            now = worn == null ? TailStats.plain(Math.max(2, attack))[0] : worn.tail().slam(Math.max(2, attack));
        } else {
            is = WeaponStats.of(c.prize(), c.quality()).blow(raw);
            now = worn == null ? attack : worn.stats().blow(raw);
        }
        String hits = num(is);
        g.drawString(font, Tidepool.fit(font, tr("damage", hits, num(now)), w), x, y + 24, hits.equals(num(now)) ? Hide.CREAM : is > now ? Hide.GOOD : Hide.BAD, false);
        List<Piece> lessons = c.prize().pieces().stream().filter(p -> p != Piece.NO_SPUR && !ClientWeapons.book().knows(p)).toList();
        String teaches = lessons.isEmpty() ? tr("teaches_none") : tr("teaches", lessons.stream().map(p -> Tidepool.tr("shape.piece." + p.id()).toLowerCase(Locale.ROOT)).collect(Collectors.joining(", ")));
        int at = y + 35;
        for (var line : font.split(Component.literal(teaches), w)) {
            if (at > bottom - 8) break;
            g.drawString(font, line, x, at, Hide.CREAM, false);
            at += 10;
        }
    }

    private static String num(double v) { return String.format(Locale.ROOT, "%.1f", v); }

    // ---- the draw -------------------------------------------------------------------------------------------

    /** Everyone on a cord of their own, tied to their neighbour's in each round. What isn't fought yet hangs loose and dark. */
    private void draw(GuiGraphics g, Contest c, int x0, int y0, int x1, int y1) {
        int n = c.rivals().size() + 1, rounds = c.rounds(), done = Math.max(0, ClientContest.round());
        int row = (y1 - y0) / n, step = Math.min(34, (x1 - x0) / (rounds * 4)), names = x1 - x0 - rounds * step - 6;
        List<Integer> still = c.left(done);
        double[] at = new double[n];
        for (int i = 0; i < n; i++) {
            int y = y0 + i * row;
            at[i] = y + row / 2.0;
            boolean you = i == Contest.YOU, in = still.contains(i);
            Hide.strip(g, x0, y + 1, names, row - 2);
            int text = y + (row - 7) / 2, colour = you ? YOURS : in ? Hide.CREAM : Hide.FAINT;
            if (you) g.drawString(font, tr("you"), x0 + 6, text, colour, false);
            else {
                Fighter r = c.at(i);
                Hide.notches(g, x0 + 5, text, r.grade(), in ? Hide.GOLD : Hide.FAINT);
                g.drawString(font, Tidepool.fit(font, tr("fighter", r.name(), r.from()), names - 26), x0 + 21, text, colour, false);
            }
        }
        List<Integer> places = c.left(0);
        for (int r = 0, x = x0 + names; r < rounds; r++, x += step) {
            boolean over = r < done;
            List<Integer> next = over ? c.left(r + 1) : null;
            double[] mid = new double[places.size() / 2];
            for (int i = 0; i < mid.length; i++) {
                double a = at[2 * i], b = at[2 * i + 1];
                mid[i] = (a + b) / 2;
                int ya = (int) a, yb = (int) b, ym = (int) mid[i], knot = x + step - 8;
                boolean first = over && next.get(i).equals(places.get(2 * i));
                cord(g, x, ya, knot, ya, over && first, over && first && places.get(2 * i) == Contest.YOU);
                cord(g, x, yb, knot, yb, over && !first, false);
                cord(g, knot, ya, knot, ym, over && first, over && first && places.get(2 * i) == Contest.YOU);
                cord(g, knot, ym, knot, yb, over && !first, false);
                cord(g, knot, ym, x + step, ym, over, over && next.get(i) == Contest.YOU);
                g.fill(knot - 1, ym - 1, knot + 2, ym + 2, over ? CORD : CORD_DARK);
            }
            at = mid;
            if (over) places = next;
            else places = java.util.Collections.nCopies(mid.length, -1);
        }
    }

    private static void cord(GuiGraphics g, int x0, int y0, int x1, int y1, boolean lit, boolean yours) {
        int colour = yours ? YOURS : lit ? CORD : CORD_DARK;
        g.fill(Math.min(x0, x1), Math.min(y0, y1), Math.max(x0, x1) + 1, Math.max(y0, y1) + 1, colour);
    }

    // ---- who is next ----------------------------------------------------------------------------------------

    private void foot(GuiGraphics g, Contest c) {
        int x = f.x() + 14, y = f.bottom() - FOOT, w = f.w() - 26 - 84 - 10;
        Fighter next = c.opponent(Math.max(0, ClientContest.round()));
        Genome body = ClientContest.body(next.species());
        Hide.hollow(g, x, y + 2, 42, 40, false, false);
        if (body != null) CreaturePortrait.draw(g, body, x + 3, y + 4, x + 39, y + 40, CreaturePortrait.FRONT, 12, false, FaceInput.NONE);
        g.drawString(font, Tidepool.fit(font, tr("next", next.name(), next.from()), w - 48), x + 48, y + 5, Hide.CREAM, false);
        int at = y + 16;
        for (var line : font.split(Component.literal(tr("rules")), w - 48)) {
            if (at > f.bottom() - 13) break;
            g.drawString(font, line, x + 48, at, Hide.DIM, false);
            at += 10;
        }
    }
}
