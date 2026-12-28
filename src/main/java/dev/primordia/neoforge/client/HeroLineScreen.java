package dev.primordia.neoforge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.primordia.core.civ.hero.HeroLine;
import dev.primordia.core.tribe.CampShots;
import dev.primordia.neoforge.client.ui.Fine;
import dev.primordia.neoforge.client.ui.FinePress;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.network.HeroPickPayload;
import dev.primordia.neoforge.network.HeroPickPayload.Row;
import dev.primordia.neoforge.network.HeroPickPayload.Who;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Who governs a place, or who gets it (docs/heroes.md, "Governors"): everybody who could stands before its Hall, whoever has it now at the
 * door between two banners ({@link HeroLine}). A click on one says what they would bring, and the gold button gives it to them.
 */
public final class HeroLineScreen extends HeroPickScreen {
    /** With more than this many, or in a narrow window, only the chosen one says more than their name. */
    private static final int FEW = 6, NARROW = TroopYardScreen.NARROW;
    @Nullable private MusterYard.Yard yard;
    private double yardFor;
    private final Map<Long, Vec3> floors = new HashMap<>();

    HeroLineScreen(HeroPickPayload view, @Nullable Screen under) { super(view, under); }

    // ---- what is chosen ----------------------------------------------------------------------------------------------

    /** The rows that somebody stands for, from left to right as the keys and the wheel go; whoever has no body here is a word. */
    private List<Row> line() { return view.rows().stream().filter(r -> who(r.hero()).filter(x -> body(x) != null).isPresent()).toList(); }

    @Nullable
    private Row now() { return view.rows().stream().filter(Row::now).findFirst().orElse(null); }

    @Override
    List<String> ids() { return view.rows().stream().map(r -> r.hero().toString()).toList(); }

    @Override
    String chosen() { return picked == null ? "" : picked.hero().toString(); }

    @Override
    void press(String id) { view.rows().stream().filter(r -> r.hero().toString().equals(id)).findFirst().ifPresent(this::pick); }

    @Override
    void step(int by) {
        int n = view.rows().size();
        if (n > 0) pick(view.rows().get(Math.floorMod(view.rows().indexOf(picked) + by, n)));
    }

    @Override
    void buttons() {
        List<Row> rows = view.rows(), line = line();
        if (picked == null) picked = rows.stream().filter(r -> r.can() && !r.now()).findFirst().or(() -> rows.stream().findFirst()).orElse(null);
        List<FinePress> words = new ArrayList<>();
        for (Row r : rows) if (!line.contains(r)) {
            FinePress b = FinePress.word(text(r.label()), () -> pick(r)).on(() -> picked == r);
            if (!r.can()) b.colour(DIM);
            words.add(b);
        }
        List<Said> says = new ArrayList<>();
        if (picked != null) {
            if (who(picked.hero()).filter(Who::hero).isPresent()) words.add(page(picked.hero()));
            says.add(new Said(text(picked.label()), GOLD));
            says.add(new Said(text(picked.more()), picked.can() ? WHITE : picked.now() ? GOOD : BAD));
            Row now = now();
            if (now != null && now != picked && picked.can() && picked.group().equals("govern")) says.add(new Said(Tidepool.tr("hero.pick.instead", text(now.label())), SOFT));
        }
        lay(words, List.of(leave()), picked == null ? null : gold(picked), says);
    }

    // ---- before the Hall ---------------------------------------------------------------------------------------------

    private Vec3 floor(double[] at) {
        double[] s = CampShots.spot(yard.middle(), yard.dir(), at[0], at[1]);
        return floors.computeIfAbsent(Math.round(s[0] * 20) * 31_000_003L ^ Math.round(s[2] * 20), z -> CampView.free(s, yard.dir()));
    }

    @Override
    void gather() {
        double aspect = (double) width / Math.max(1, height);
        List<Row> line = line();
        List<double[]> spots = HeroLine.spots((int) line.stream().filter(r -> !r.now()).count());
        double half = HeroLine.half(spots.size());
        if (yard == null || yardFor != half) {
            yard = MusterYard.find(view.yard().orElse(null), half, aspect);
            yardFor = half;
            floors.clear();
        }
        CampShots.Shot shot = yard.shot(half, aspect);
        CampView.to(shot);
        List<CampView.Stands> cast = new ArrayList<>();
        List<Standing> now = new ArrayList<>();
        Set<Integer> out = new HashSet<>();
        int next = 0;
        for (Row r : line) {
            CreatureEntity c = body(who(r.hero()).orElseThrow());
            stand(cast, now, r.hero().toString(), c, floor(r.now() ? HeroLine.DOOR : spots.get(next++)), shot.eye(), TroopYardScreen.whole(c) * (float) Math.min(1, HeroLine.LARGEST / TroopYardScreen.tall(c)));
            out.add(c.getId());
        }
        out.addAll(others(new Vec3(yard.middle()[0], yard.middle()[1], yard.middle()[2]), half + 2));
        cast(cast, now, out, shot.eye());
        CampView.ghost(List.of());
        CampView.more(this::banners);
    }

    @Override
    public void removed() {
        CampView.more(null);
        super.removed();
    }

    private void banners(PoseStack pose, Vec3 cam, MultiBufferSource.BufferSource buffers) {
        if (yard != null && minecraft != null && minecraft.level != null) for (double[] at : HeroLine.BANNERS) banner(pose, cam, buffers, floor(at), yard.dir(), view.colour());
    }

    // ---- what is seen ------------------------------------------------------------------------------------------------

    @Override
    void draw(Fine f, float pt, @Nullable String hot) {
        title(f, text(getTitle()), false);
        double y = titleY() + 15;
        for (String s : said(text(view.under()))) {
            f.say(Component.literal(s), EDGE, y, SOFT, 0);
            y += 10;
        }
        does(f);
        boolean few = standing.size() <= FEW && w >= NARROW;
        for (Standing s : standing) for (Row r : view.rows()) if (r.hero().toString().equals(s.id())) {
            boolean on = r == picked;
            body(s, s.id());
            tag(s.feet().add(0, s.tall() + 0.3, 0), text(r.label()), on ? GOLD : WHITE, few || on || r.now() ? text(r.brief()) : "", r.now() ? GOOD : r.can() ? SOFT : BAD, on, s.id());
        }
    }
}
