package dev.primordia.neoforge.client;

import dev.primordia.core.civ.hero.HeroErrand;
import dev.primordia.core.civ.rival.AtlasRace;
import dev.primordia.neoforge.client.ui.Fine;
import dev.primordia.neoforge.client.ui.FineCard;
import dev.primordia.neoforge.client.ui.FinePress;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.network.HeroPickPayload;
import dev.primordia.neoforge.network.HeroPickPayload.Row;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/**
 * Sending a hero to a city (docs/heroes.md, "Sent to a city"): {@link HeroLineScreen} with a second choice, what they do there. Each way is a
 * card that names the number it moves; over each hero stands what they would do, and at the top right how that way of winning the city goes.
 */
public final class HeroSendScreen extends HeroLineScreen {
    private final HeroPickPayload.City city;
    private String way;

    HeroSendScreen(HeroPickPayload view, @Nullable Screen under) {
        super(view, under);
        city = view.city().orElseThrow();
        // The way somebody else is winning it by comes first, if one of theirs can go.
        way = lead(true).map(AtlasRace.Lead::bar).flatMap(b -> city.ways().stream().map(HeroPickPayload.Way::group).filter(g -> bar(g) == b).findFirst())
                .filter(g -> of(view.rows(), g).stream().anyMatch(Row::can))
                .or(() -> city.ways().stream().map(HeroPickPayload.Way::group).filter(g -> of(view.rows(), g).stream().anyMatch(Row::can)).findFirst()).orElse(city.ways().getFirst().group());
    }

    @Override
    List<Row> shown() { return of(view.rows(), way); }

    @Nullable
    private static dev.primordia.core.civ.rival.Bar bar(String group) {
        for (HeroErrand e : HeroErrand.values()) if (e.id().equals(group)) return e.bar;
        return null;
    }

    /** Who is furthest along here: of those who aren't the player's town, or of anybody. */
    private java.util.Optional<AtlasRace.Lead> lead(boolean others) {
        return city.leads().stream().filter(l -> !others || !l.yours()).max(java.util.Comparator.comparingInt(AtlasRace.Lead::points));
    }

    private int colour(String group) {
        var b = bar(group);
        return b == null ? GOOD : 0xFF000000 | b.colour();
    }

    @Override
    int tint(Row r) { return r.can() ? colour(r.group()) : super.tint(r); }

    private void take(String group) {
        java.util.UUID who = picked == null ? null : picked.hero();
        way = group;
        picked = shown().stream().filter(r -> r.hero().equals(who)).findFirst().orElse(null);
        // Whoever was chosen stays so, unless they can't do this and another can.
        if (picked != null && !picked.can() && shown().stream().anyMatch(Row::can)) picked = null;
        rebuildWidgets();
    }

    // ---- the cards along the bottom ------------------------------------------------------------------------------------

    @Override
    double wordsY() { return factsY() - FineCard.HIGH - 7; }

    @Override
    void place(List<FinePress> words, FinePress gold, List<Said> says) {
        FinePress leave = leave();
        List<FinePress> beside = new ArrayList<>(words);
        beside.add(leave);
        // The words stand left of the button, and what is said has the rest of the row.
        keep = beside.stream().mapToDouble(b -> b.wide() + 13).sum();
        lay(List.of(), List.of(), gold, says);
        double end = w - EDGE - (gold == null ? 0 : gold.wide() + 13);
        for (FinePress b : beside.reversed()) {
            end -= b.wide();
            addRenderableWidget(b).at(end, h - 22);
            end -= 13;
        }
        int n = city.ways().size();
        double wide = Math.min(210, (w - 2 * EDGE - 7.0 * (n - 1)) / n), x = EDGE;
        for (HeroPickPayload.Way c : city.ways()) {
            Row r = of(view.rows(), c.group()).stream().filter(o -> picked != null && o.hero().equals(picked.hero())).findFirst().orElse(null);
            boolean can = of(view.rows(), c.group()).stream().anyMatch(Row::can);
            addRenderableWidget(new FineCard(Tidepool.tr("hero.pick.word." + c.group()), r != null && r.can() ? text(r.brief()) : "", colour(c.group()), text(c.under()), c.group().equals(way), can, () -> take(c.group()))).at(x, wordsY(), wide);
            x += wide + 7;
        }
    }

    // ---- how it stands -------------------------------------------------------------------------------------------------

    @Override
    void draw(Fine f, float pt, @Nullable String hot) {
        super.draw(f, pt, hot);
        AtlasRace.Lead l = city.leads().stream().filter(o -> o.bar() == bar(way)).findFirst().or(() -> bar(way) == null ? lead(true) : java.util.Optional.empty()).orElse(null);
        if (l == null) return;
        String points = "" + l.points();
        double y = titleY() + 1, right = w - EDGE - font.width(points), wide = Math.min(70, w * 0.16);
        f.say(Component.literal(points), w - EDGE, y, WHITE, 1);
        AtlasMarks.bar(f, right - 6 - wide, y + 1, wide, l);
        f.say(Component.literal(l.bar().displayName), right - 12 - wide, y, 0xFF000000 | l.bar().colour(), 1);
        f.say(Component.literal(Tidepool.tr("hero.pick.leads", l.who())), w - EDGE, y + 13, 0xFF000000 | l.colour(), 1);
    }
}
