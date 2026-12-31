package dev.primordia.neoforge.client;

import dev.primordia.core.civ.war.RosterRules;
import dev.primordia.core.tribe.CampShots;
import dev.primordia.neoforge.client.ui.Fine;
import dev.primordia.neoforge.client.ui.FineCard;
import dev.primordia.neoforge.client.ui.FinePress;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.network.HeroPickPayload;
import dev.primordia.neoforge.network.HeroPickPayload.Row;
import dev.primordia.neoforge.network.HeroPickPayload.Who;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * A duty for a hero (docs/heroes.md, "Duties"): the player faces them, and what they could do is a row of words. Where a duty can be done at
 * several places, those are a second row under what it does.
 */
public final class HeroDutyScreen extends HeroPickScreen {
    /** Heroes further off than this aren't gone to: they are seen before the player. */
    private static final double NEAR = 12, BEFORE = 3;
    /** The most soldiers that are seen behind the hero. */
    private static final int SHOWN = 8;
    private final java.util.Map<Integer, Vec3> behind = new java.util.HashMap<>();
    @Nullable private TalkLook look;
    @Nullable private CreatureEntity hero;

    HeroDutyScreen(HeroPickPayload view, @Nullable Screen under) { super(view, under); }

    @Nullable
    private Who who() { return view.who().isEmpty() ? null : view.who().getFirst(); }

    // ---- what is chosen ----------------------------------------------------------------------------------------------

    @Override
    List<String> ids() { return view.rows().stream().map(Row::duty).toList(); }

    @Override
    String chosen() { return picked == null ? "" : picked.duty(); }

    @Override
    void press(String id) { view.rows().stream().filter(r -> r.duty().equals(id)).findFirst().ifPresent(this::pick); }

    @Override
    void step(int by) {
        int n = view.rows().size();
        if (n > 0) pick(view.rows().get(Math.floorMod(view.rows().indexOf(picked) + by, n)));
    }

    /** The first of these that they do already, or else that they could do. */
    private static Row first(List<Row> of) { return of.stream().filter(Row::now).findFirst().or(() -> of.stream().filter(Row::can).findFirst()).orElse(of.getFirst()); }

    @Override
    void buttons() {
        List<Row> rows = view.rows();
        if (go == 0) go = view.home().map(x -> Math.min(x.most(), Math.max(1, (x.there() + 1) / 2))).orElse(0);
        if (picked == null && !rows.isEmpty()) {
            picked = first(rows);
            if (picked.duty().equals(HeroPickPayload.LEAD) && !out(rows).isEmpty()) picked = first(out(rows));
        }
        List<FinePress> words = new ArrayList<>(), places = new ArrayList<>();
        for (String group : rows.stream().map(Row::group).distinct().toList()) {
            List<Row> of = of(rows, group);
            FinePress b = FinePress.word(Tidepool.tr("hero.pick.word." + group), () -> { if (!group.equals(picked.group())) pick(first(group.equals(HeroPickPayload.LEAD) && out(of).size() > 0 ? out(of) : of)); }).on(() -> picked.group().equals(group));
            if (of.stream().noneMatch(Row::can)) b.colour(DIM);
            words.add(b);
        }
        List<Row> same = picked == null ? List.of() : of(rows, picked.group());
        if (outs()) {
            setOut(words, out(same), same);
            return;
        }
        if (same.size() > 1) for (Row r : same) {
            FinePress b = FinePress.word(text(r.brief()), () -> pick(r)).on(() -> picked == r);
            if (!r.can()) b.colour(DIM);
            places.add(b);
        }
        List<FinePress> right = new ArrayList<>();
        if (who() != null && who().hero()) right.add(page(who().id()));
        right.add(leave());
        List<Said> says = new ArrayList<>();
        if (picked != null) {
            says.add(new Said(text(picked.label()) + "." + (picked.can() ? " " + text(picked.more()) : ""), WHITE));
            if (!picked.can()) says.add(new Said(text(picked.more()), BAD));
            else if (picked.now()) says.add(new Said(Tidepool.tr("hero.pick.now"), GOOD));
        }
        lay(words, right, picked == null ? null : gold(picked), says, places);
    }

    // ---- a party from home -------------------------------------------------------------------------------------------

    /** How many soldiers go along, and the first of the places that are shown. */
    private int go, from;

    @Override
    int troops() { return go; }

    /** The rows that set out with soldiers from home; the one left over changes troops by hand. */
    private static List<Row> out(List<Row> of) { return of.stream().filter(r -> r.duty().startsWith(HOME)).toList(); }

    /** Whether where to is being chosen for a party from home. */
    private boolean outs() { return picked != null && picked.duty().startsWith(HOME) && view.home().isPresent(); }

    @Override
    double wordsY() { return super.wordsY() - (outs() ? FineCard.HIGH + 5 : 0); }

    private void more(int by) {
        go = Math.clamp(go + by, 1, Math.min(view.home().orElseThrow().there(), view.home().orElseThrow().most()));
        rebuildWidgets();
    }

    /** How many and where to, as cards under the row of words. */
    private void setOut(List<FinePress> words, List<Row> places, List<Row> all) {
        HeroPickPayload.Home at = view.home().orElseThrow();
        List<FinePress> right = new ArrayList<>();
        all.stream().filter(r -> r.duty().equals(HeroPickPayload.LEAD)).findFirst().ifPresent(r -> right.add(FinePress.word(Tidepool.tr("hero.pick.do.troops"), () -> {
            picked = r;
            done();
        })));
        right.add(leave());
        String name = who() == null ? "" : who().name();
        String does = picked.duty().endsWith(HeroPickPayload.PLACE) ? Tidepool.tr("hero.pick.do.place") : Tidepool.fit(font, Tidepool.tr("hero.pick.set_out", name, go), (int) (w * 0.55));
        List<Said> says = List.of(new Said(text(picked.label()) + ". " + text(picked.more()), WHITE), new Said(Tidepool.tr("hero.pick.set_out.how", at.there() - go, RosterRules.PACK_DAYS), at.there() == go ? BAD : SOFT));
        lay(words, right, FinePress.gold(does, this::done), says);
        double y = factsY() - FineCard.HIGH - 7, count = Math.max(70, font.width(soldiers()) + 40), x = EDGE;
        FinePress less = FinePress.word("-", () -> more(hasShiftDown() ? -5 : -1)), plus = FinePress.word("+", () -> more(hasShiftDown() ? 5 : 1));
        less.active = go > 1;
        plus.active = go < Math.min(at.there(), at.most());
        addRenderableWidget(less).at(x + 7, y + 10);
        addRenderableWidget(plus).at(x + count - 7 - plus.wide(), y + 10);
        counter = new double[]{x, y, count};
        x += count + 7;
        // As many places as there is room for; the last card turns to the next ones.
        double room = w - EDGE - x;
        int fit = Math.max(1, (int) ((room + 7) / (Math.min(118, (room - 14) / 3) + 7))), n = places.size() > fit ? Math.max(1, fit - 1) : places.size();
        double wide = Math.min(118, (room - 7.0 * (fit - 1)) / fit);
        if (from >= places.size()) from = 0;
        for (Row r : places.subList(from, Math.min(places.size(), from + n))) {
            addRenderableWidget(new FineCard(text(r.label()), "", SOFT, text(r.more()), r == picked, r.can(), () -> pick(r))).at(x, y, wide);
            x += wide + 7;
        }
        if (places.size() > n) addRenderableWidget(new FineCard(Tidepool.tr("hero.pick.others"), "", SOFT, Tidepool.tr("hero.pick.others.of", places.size()), false, true, () -> {
            from = from + n >= places.size() ? 0 : from + n;
            rebuildWidgets();
        })).at(x, y, wide);
    }

    /** Where the number of soldiers stands: {left, top, how wide}. */
    private double[] counter = {0, 0, 0};

    private String soldiers() { return Tidepool.tr(go == 1 ? "hero.pick.soldier" : "hero.pick.soldiers", go); }

    // ---- the two of them ---------------------------------------------------------------------------------------------

    @Override
    void gather() {
        CreatureEntity you = made("talk:you", ClientForms.self().map(f -> f.genome).orElse(null));
        // The same body for as long as it is open, also if the real one walks out of sight.
        if (hero == null && who() != null) hero = body(who());
        if (look == null) {
            Vec3 me = CampView.under();
            boolean here = hero != null && bodies().containsValue(hero) && hero.position().closerThan(me, NEAR);
            double[] ahead = CampShots.dir(0, 0, 0, 0, minecraft.player.getYRot() + 180);
            look = hero == null ? TalkLook.alone(me, dir -> CampShots.close(at(me), dir, 1.6))
                    : TalkLook.of(hero, here ? hero.position() : CampView.free(CampShots.spot(at(me), ahead, BEFORE, 0), ahead), you, (double) width / Math.max(1, height));
        }
        CampView.to(look.shot());
        List<CampView.Stands> cast = new ArrayList<>();
        List<Standing> now = new ArrayList<>();
        Set<Integer> out = new HashSet<>();
        double[] eye = look.shot().eye();
        if (hero != null) {
            stand(cast, now, "hero", hero, look.feet(), look.to(), TroopYardScreen.whole(hero) * look.speaking());
            out.add(hero.getId());
        }
        if (you != null) stand(cast, now, "you", you, look.you(), hero == null ? eye : look.yours(), TroopYardScreen.whole(you) * look.size());
        if (outs() && hero != null) {
            // Those who go stand behind the hero, away from where the player does.
            List<dev.primordia.core.genome.Genome> kinds = view.home().orElseThrow().bodies();
            Vec3 f = look.feet(), y = look.you();
            double[] dir = CampShots.dir(f.x, f.z, y.x, y.z, 0);
            for (int i = 0; i < Math.min(SHOWN, go) && !kinds.isEmpty(); i++) {
                CreatureEntity c = made("goes:" + i, kinds.get(i % kinds.size()));
                if (c == null) continue;
                double[] at = CampShots.spot(at(f), dir, -1.8 - 1.7 * (i / 4), (i % 4 - 1.5) * 1.7);
                Vec3 feet = behind.computeIfAbsent(i, z -> CampView.free(at, dir));
                stand(cast, now, "goes", c, feet, eye, TroopYardScreen.whole(c) * (float) Math.min(1, 1.9 / TroopYardScreen.tall(c)));
                clear(out, feet, 0.6);
            }
        }
        clear(out, look.you(), 1.4);
        clear(out, look.feet(), 0.8);
        cast(cast, now, out, eye);
        CampView.ghost(List.of());
    }

    @Override
    void draw(Fine f, float pt, @Nullable String hot) {
        title(f, text(getTitle()), false);
        f.say(Component.literal(text(view.under())), EDGE, titleY() + 15, SOFT, 0);
        does(f);
        if (outs()) {
            HeroPickPayload.Home at = view.home().orElseThrow();
            f.say(Component.literal(Tidepool.tr("hero.pick.at_home", at.there())), w - EDGE, titleY() + 1, WHITE, 1);
            f.say(Component.literal(Tidepool.tr("hero.pick.food", at.food())), w - EDGE, titleY() + 14, SOFT, 1);
            f.say(Component.literal(soldiers()), counter[0] + counter[2] / 2, counter[1] + 10, WHITE, 0.5);
        }
        for (Standing s : standing) if (s.id().equals("hero")) tag(s.feet().add(0, look.top() + 0.15, 0), who().name(), WHITE, "", SOFT, false, "");
    }
}
