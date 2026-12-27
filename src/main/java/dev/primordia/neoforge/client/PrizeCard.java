package dev.primordia.neoforge.client;

import dev.primordia.core.genome.Genome;
import dev.primordia.core.weapon.Design;
import dev.primordia.core.weapon.Piece;
import dev.primordia.core.weapon.Quality;
import dev.primordia.neoforge.client.editor.WeaponDrawing;
import dev.primordia.neoforge.client.ui.Hide;
import dev.primordia.neoforge.client.ui.Tidepool;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;

/** A championship's prize: the weapon turned to look at, and below it how hard it hits beside what the player wears and which pieces it teaches. */
final class PrizeCard {
    private PrizeCard() {}

    static void draw(GuiGraphics g, Font font, WeaponDrawing drawing, Genome body, Design prize, Quality quality, int x, int y, int w, int bottom) {
        int words = 62, h = bottom - y - words;
        Hide.hollow(g, x, y, w, h, false, true);
        drawing.whole(g, body, prize, x + w / 2, y + h / 2, Math.min(w, h) - 10);
        y += h + 5;
        g.drawString(font, Tidepool.fit(font, WeaponDrawing.title(prize, quality), w), x, y, Hide.GOLD, true);
        g.drawString(font, Tidepool.fit(font, WeaponDrawing.kind(prize), w),
                x, y + 11, Hide.DIM, false);
        WeaponCompare.Line hit = WeaponCompare.of(body, prize, quality).lines().getFirst();
        double is = hit.is(), now = hit.was();
        String hits = num(is);
        g.drawString(font, Tidepool.fit(font, tr("damage", hits, num(now)), w), x, y + 24, hits.equals(num(now)) ? Hide.CREAM : is > now ? Hide.GOOD : Hide.BAD, false);
        List<Piece> lessons = prize.pieces().stream().filter(p -> p != Piece.NO_SPUR && !ClientWeapons.book().knows(p)).toList();
        String teaches = lessons.isEmpty() ? tr("teaches_none") : tr("teaches", lessons.stream().map(p -> Tidepool.tr("shape.piece." + p.id()).toLowerCase(Locale.ROOT)).collect(Collectors.joining(", ")));
        int at = y + 35;
        for (var line : font.split(Component.literal(teaches), w)) {
            if (at > bottom - 8) break;
            g.drawString(font, line, x, at, Hide.CREAM, false);
            at += 10;
        }
    }

    private static String num(double v) { return String.format(Locale.ROOT, "%.1f", v); }

    private static String tr(String key, Object... args) { return Tidepool.tr("contest." + key, args); }
}
