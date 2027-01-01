package dev.primordia.neoforge.client;

import dev.primordia.core.civ.hero.HeroRules;
import dev.primordia.core.skill.Skill;
import dev.primordia.core.skill.Talent;
import dev.primordia.core.skill.TalentRules;
import dev.primordia.core.tribe.CampShots;
import dev.primordia.neoforge.client.ui.Fine;
import dev.primordia.neoforge.client.ui.FinePress;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.network.HeroActionPayload;
import dev.primordia.neoforge.network.HeroPayload;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

/**
 * Somebody for hire in a city (docs/heroes.md, "For hire"): the player faces them, and what they are good at is a row of words. Each says
 * what it does for the player now. Once hired, {@link HeroScreen} is their page.
 */
public final class HireScreen extends WordsScreen {
    /** How far before the player they stand. */
    private static final double BEFORE = 3;
    private static final String CLOTHES = "clothes", OTHERS = "others";

    private HeroPayload view;
    /** What it was opened from, and goes back to. */
    @Nullable final Screen under;
    private String picked = "";
    @Nullable private TalkLook look;

    HireScreen(HeroPayload view, @Nullable Screen under) {
        super(Component.literal(view.name()));
        this.view = view;
        this.under = under;
    }

    /** The server says how things are now. */
    void now(HeroPayload msg) {
        if (!msg.name().equals(view.name())) look = null;
        view = msg;
        rebuildWidgets();
    }

    @Override
    public void onClose() { minecraft.setScreen(under); }

    private static String tr(String key, Object... args) { return Tidepool.tr("hero.hire." + key, args); }

    // ---- what is chosen ----------------------------------------------------------------------------------------------

    private List<Skill> known() { return HeroRules.known(view.knows()); }

    @Override
    List<String> ids() {
        List<String> out = new ArrayList<>(known().stream().map(Skill::id).toList());
        out.addAll(List.of(CLOTHES, OTHERS));
        return out;
    }

    @Override
    String chosen() { return picked; }

    @Override
    void press(String id) {
        if (!ids().contains(id)) return;
        picked = id;
        rebuildWidgets();
    }

    @Override
    void step(int by) {
        List<String> all = ids();
        press(all.get(Math.floorMod(all.indexOf(picked) + by, all.size())));
    }

    @Override
    void buttons() {
        List<String> all = ids();
        if (!all.contains(picked)) picked = all.getFirst();
        List<FinePress> words = new ArrayList<>();
        for (String id : all) words.add(FinePress.word(Skill.byId(id).map(s -> HeroScreen.name(s) + " " + view.knows().level(s)).orElseGet(() -> tr(id)), () -> press(id)).on(() -> picked.equals(id)));
        FinePress gold = FinePress.gold(tr("do", Tidepool.number(view.price())), () -> PacketDistributor.sendToServer(new HeroActionPayload(HeroActionPayload.Action.HIRE, view.id(), "")));
        gold.active = view.why().isEmpty();
        lay(words, List.of(FinePress.word(tr("not_now"), this::onClose)), gold, says());
    }

    private List<Said> says() {
        List<Said> out = new ArrayList<>();
        Skill s = Skill.byId(picked).orElse(null);
        if (s != null) {
            int level = view.knows().level(s), talents = TalentRules.open(s, level, true, List.of()).size();
            out.add(new Said(Tidepool.tr("hero.skill." + s.id() + ".gives", HeroScreen.amount(s, level)) + ".", WHITE));
            String what = Talent.techniques(s) ? "technique" : "talent";
            out.add(talents > 0 ? new Said(talents == 1 ? tr(what, HeroScreen.name(s)) : tr(what + "s", talents, HeroScreen.name(s)), GOOD) : new Said(Tidepool.tr("hero.skill." + s.id() + ".grows"), SOFT));
        } else out.add(new Said(tr(picked + ".more"), WHITE));
        if (!view.why().isEmpty()) out.add(new Said(tr("stop." + view.why()), BAD));
        else if (view.offer().filter(HeroPayload.Offer::stored).isPresent()) out.add(new Said(tr("stored", view.name()), GOLD));
        return out;
    }

    // ---- the two of them ---------------------------------------------------------------------------------------------

    @Override
    BlockPos place() { return minecraft.player.blockPosition(); }

    @Override
    Set<UUID> people() { return Set.of(); }

    /** Where they stand: before the player if there is open floor, or else the nearest way round that has some, as a tavern is full of tables. */
    private Vec3 spot(Vec3 me) {
        double[] ahead = CampShots.dir(0, 0, 0, 0, minecraft.player.getYRot() + 180);
        Vec3 first = null;
        for (int eighths : new int[]{0, 1, -1, 2, -2, 3, -3, 4}) {
            double[] dir = CampShots.turned(ahead, eighths);
            Vec3 to = CampView.free(CampShots.spot(TalkLook.at(me), dir, BEFORE, 0), dir);
            if (first == null) first = to;
            double off = to.subtract(me).horizontalDistance();
            if (off > 1.8 && off < BEFORE + 1.5 && Math.abs(to.y - me.y) <= 1 && CampView.clear(TalkLook.at(me.add(0, 0.7, 0)), TalkLook.at(to.add(0, 0.7, 0)))) return to;
        }
        return first;
    }

    @Override
    void gather() {
        CreatureEntity you = made("talk:you", ClientForms.self().map(f -> f.genome).orElse(null)), who = made("hire:" + view.name(), view.body().orElse(null));
        if (look == null) {
            Vec3 me = CampView.under();
            look = who == null ? TalkLook.alone(me, dir -> CampShots.close(TalkLook.at(me), dir, 1.6)) : TalkLook.of(who, spot(me), you, (double) width / Math.max(1, height));
        }
        CampView.to(look.shot());
        List<CampView.Stands> cast = new ArrayList<>();
        List<Standing> now = new ArrayList<>();
        if (who != null) stand(cast, now, "who", who, look.feet(), look.to(), TroopYardScreen.whole(who) * look.speaking());
        if (you != null) stand(cast, now, "you", you, look.you(), who == null ? look.shot().eye() : look.yours(), TroopYardScreen.whole(you) * look.size());
        Set<Integer> out = new HashSet<>();
        for (Entity e : minecraft.level.entitiesForRendering())
            if (e instanceof CreatureEntity && (e.position().closerThan(look.you(), 1.4) || e.position().closerThan(look.feet(), 1.4))) out.add(e.getId());
        cast(cast, now, out, look.shot().eye());
        CampView.ghost(List.of());
    }

    /** What they are in a word or two: "Healer and leader". */
    private String trade() {
        List<String> is = known().stream().map(s -> tr("is." + s.id())).toList();
        return is.isEmpty() ? "" : is.size() == 1 ? is.getFirst() : tr("is.both", is.get(0), is.get(1).toLowerCase(Locale.ROOT));
    }

    @Override
    void draw(Fine f, float pt, @Nullable String hot) {
        title(f, view.name(), false);
        title(f, Tidepool.money(view.price()), true);
        int days = view.offer().map(HeroPayload.Offer::days).orElse(0), fund = view.offer().map(HeroPayload.Offer::fund).orElse(0);
        lines(f, List.of(days == 1 ? tr("where.last", view.place()) : tr("where", view.place(), days), Tidepool.tr("hero.temper." + view.heart().temper() + ".cares")), false, SOFT);
        lines(f, List.of(tr("wage", Tidepool.number(view.pay())), tr("fund", Tidepool.number(fund))), true, fund < view.price() ? BAD : SOFT);
        does(f);
        for (Standing s : standing) if (s.id().equals("who")) tag(s.feet().add(0, look.top() + 0.15, 0), view.name(), WHITE, trade(), SOFT, false, "");
    }

    /** Lines under the name of a side; the last one of the right side in its own colour. */
    private void lines(Fine f, List<String> all, boolean right, int last) {
        double y = titleY() + 15;
        for (int i = 0; i < all.size(); i++) for (String s : said(all.get(i))) {
            f.say(Component.literal(s), right ? w - EDGE : EDGE, y, i == all.size() - 1 ? last : SOFT, right ? 1 : 0);
            y += 10;
        }
    }
}
