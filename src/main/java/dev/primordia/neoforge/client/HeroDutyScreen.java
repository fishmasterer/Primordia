package dev.primordia.neoforge.client;

import dev.primordia.core.tribe.CampShots;
import dev.primordia.neoforge.client.ui.Fine;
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
        if (picked == null && !rows.isEmpty()) picked = first(rows);
        List<FinePress> words = new ArrayList<>(), places = new ArrayList<>();
        for (String group : rows.stream().map(Row::group).distinct().toList()) {
            List<Row> of = of(rows, group);
            FinePress b = FinePress.word(Tidepool.tr("hero.pick.word." + group), () -> { if (!group.equals(picked.group())) pick(first(of)); }).on(() -> picked.group().equals(group));
            if (of.stream().noneMatch(Row::can)) b.colour(DIM);
            words.add(b);
        }
        List<Row> same = picked == null ? List.of() : of(rows, picked.group());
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

    // ---- the two of them ---------------------------------------------------------------------------------------------

    @Override
    void gather() {
        CreatureEntity you = made("talk:you", ClientForms.self().map(f -> f.genome).orElse(null));
        // The same body for as long as it is open, also if the real one walks out of sight.
        if (hero == null && who() != null) hero = body(who());
        if (look == null) {
            Vec3 me = minecraft.player.position();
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
            stand(cast, now, "hero", hero, look.feet(), new double[]{(eye[0] + look.you().x) / 2, 0, (eye[2] + look.you().z) / 2}, TroopYardScreen.whole(hero));
            out.add(hero.getId());
        }
        if (you != null) stand(cast, now, "you", you, look.you(), hero == null ? eye : at(look.feet()), TroopYardScreen.whole(you) * look.size());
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
        for (Standing s : standing) if (s.id().equals("hero")) tag(s.feet().add(0, s.tall() + 0.3, 0), who().name(), WHITE, "", SOFT, false, "");
    }
}
