package dev.primordia.neoforge.client;

import dev.primordia.neoforge.client.ui.Fine;
import dev.primordia.neoforge.client.ui.FinePress;
import dev.primordia.neoforge.client.ui.Theme;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.entity.CreatureEntity;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

/** What the screens share where troops stand on open ground ({@link MusterYard}): the Party screen and Recruits. Facts are at the top on both sides. */
abstract class TroopYardScreen extends PlaceScreen {
    /** Under this width the lines about who is chosen are above the row of words, as the buttons need the bottom for themselves. */
    static final int NARROW = 560;
    /** The line height at the top. */
    static final int LINE = 13;

    /** The yard they stand in. */
    @Nullable MusterYard.Yard yard;
    /** The floor at each place already looked for. */
    final Map<Long, Vec3> floors = new HashMap<>();

    TroopYardScreen(Component title) { super(title); }

    @Override
    int tiles() { return 0; }

    @Override
    Theme theme() { return Theme.CIV; }

    /** The scale somebody is drawn at outside of a picture. */
    static float whole(CreatureEntity c) {
        TroopLooks.Look look = TroopLooks.of(c);
        return c.getScale() * c.getAgeScale() * (look == null ? 1 : (float) look.body().size());
    }

    /** How large somebody is as they are drawn here. */
    static double tall(CreatureEntity c) { return size(c) * whole(c) / Math.max(0.1f, c.getScale()); }

    Vec3 floor(double[] at) {
        return floors.computeIfAbsent(Math.round(at[0] * 20) * 31_000_003L ^ Math.round(at[2] * 20), z -> CampView.free(at, yard.dir()));
    }

    boolean narrow() { return w < NARROW; }

    /** Where the two lines about who is chosen are. */
    double textY() { return narrow() ? wordsY() - 30 : factsY(); }

    @Override
    double low() { return Math.min(super.low(), textY()); }

    @Override
    double shadeY() { return Math.min(super.shadeY(), textY() - 18); }

    static FinePress tip(FinePress b, String key, Object... args) { return tip(b, Component.literal(Tidepool.tr(key, args))); }

    /** The most room the lines at the top of a side have. */
    double half() { return Math.min(230, w / 2 - EDGE - 6); }

    List<String> said(String text) {
        return font.getSplitter().splitLines(text, (int) half(), Style.EMPTY).stream().map(q -> q.getString().strip()).toList();
    }

    /** A line at the top, on the left or against the right edge, that says more about itself under the mouse. Where it ends. */
    double say(Fine f, String text, double x, double y, boolean right, int colour, Supplier<List<String>> more) {
        int wide = font.width(text);
        if (right) x -= wide;
        f.say(Component.literal(text), x, y, colour, 0);
        if (mx >= x && mx < x + wide && my >= y - 1 && my < y + 10) tip = more.get().stream().filter(s -> !s.isEmpty()).toList();
        return right ? x - 10 : x + wide + 10;
    }

    void title(Fine f, String text, boolean right) {
        f.say(Tidepool.title(Tidepool.fitTitle(font, text, (int) half())), right ? w - EDGE : EDGE, titleY(), WHITE, right ? 1 : 0);
    }

    /** Names in the yard keep off the lines at the top. */
    @Override
    boolean words(double x, double y, double wide) { return y < titleY() + 15 + 4 * LINE && (x < Math.min(EDGE + 130, w * 0.3) || x + wide > w - Math.min(EDGE + 130, w * 0.3)) || y < titleY() + 10; }

    /** A name over whoever has this id, over the middle of them if they are several. */
    void tag(String id, String line, String under, int colour) {
        List<Standing> all = standing.stream().filter(s -> s.id().equals(id)).toList();
        if (all.isEmpty()) return;
        Vec3 sum = Vec3.ZERO;
        double top = 0;
        for (Standing s : all) {
            sum = sum.add(s.feet());
            top = Math.max(top, s.feet().y + s.tall());
        }
        Vec3 at = sum.scale(1.0 / all.size());
        tag(new Vec3(at.x, top + 0.3, at.z), line, WHITE, under, colour, chosen().equals(id), id);
    }
}
