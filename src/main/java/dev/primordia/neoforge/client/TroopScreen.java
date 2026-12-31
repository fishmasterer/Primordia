package dev.primordia.neoforge.client;

import dev.primordia.core.anim.SquadMarks;
import dev.primordia.core.civ.CivTuning;
import dev.primordia.core.civ.war.Offers;
import dev.primordia.core.civ.war.SquadTuning;
import dev.primordia.core.civ.war.Squad;
import dev.primordia.core.civ.war.SquadRules;
import dev.primordia.core.civ.war.Troop;
import dev.primordia.core.civ.war.TroopPage;
import dev.primordia.core.civ.war.TroopTree;
import dev.primordia.core.genome.Genome;
import dev.primordia.neoforge.client.ui.Fine;
import dev.primordia.neoforge.client.ui.FinePress;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.form.Forms;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * A troop's page (docs/squads.md), laid out as Bannerlord's is: the troop itself stands large at the left, and beside it every troop of its
 * land is a tree of portraits that grows from left to right ({@link TroopPage}). Under them is what the picked one is like, what it costs,
 * and whom it is good against. The Party screen, the Recruits screen and the Journal lead here, and it leads back to whichever it was opened from.
 */
public final class TroopScreen extends WordsScreen {
    private static final int LINES = 0xFFB9A988, NARROW = TroopYardScreen.NARROW;

    private final Screen back;
    private final Genome body;
    private final int colour;
    private Troop picked;
    private TroopTree tree;
    private TroopPage page;
    /** Whether there is room for a name under each portrait. */
    private boolean named;
    /** The view of a troop so large in a window of this shape, looked for once. */
    @Nullable private TalkLook look;
    private String lookFor = "";

    /** @param body whose body the troops are shown with; the player's own if there is none */
    private TroopScreen(Screen back, Troop picked, Genome body, int colour) {
        super(Component.translatable("primordia.ui.troops.title"));
        this.back = back;
        this.body = body;
        this.colour = colour;
        show(picked);
    }

    static void open(Troop t, Genome body, int colour) {
        Minecraft mc = Minecraft.getInstance();
        Genome of = body != null ? body : mc.player == null ? null : Forms.get(mc.player).genome().orElse(null);
        if (of != null) mc.setScreen(new TroopScreen(mc.screen, t, of, colour));
    }

    /** From the Journal: the troops of the first land, from where the words lead to the others. */
    static void openAll() { open(first(TroopTree.lands().getFirst()), null, PartyKit.NAVY); }

    private static Troop first(String land) { return TroopTree.of(land).rows().keySet().stream().filter(Troop::first).findFirst().orElseThrow(); }

    private void show(Troop t) {
        picked = t;
        tree = TroopTree.with(t);
    }

    @Override
    public void onClose() { minecraft.setScreen(back); }

    // ---- what is chosen ----------------------------------------------------------------------------------------------

    @Override
    List<String> ids() { return tree.rows().keySet().stream().map(Troop::id).toList(); }

    @Override
    String chosen() { return picked.id(); }

    @Override
    void press(String id) {
        Troop.byId(id).ifPresent(this::show);
        rebuildWidgets();
    }

    @Override
    void step(int by) { press(ids().get(Math.floorMod(ids().indexOf(chosen()) + by, ids().size()))); }

    private void land(String land) { press(first(land).id()); }

    @Override
    void buttons() {
        List<String> lands = TroopTree.lands();
        List<FinePress> words = new ArrayList<>();
        int at = lands.indexOf(tree.land());
        // A narrow window has no room for the names of ten lands.
        if (w >= NARROW) for (String land : lands) words.add(FinePress.word(Tidepool.tr("troops.land." + land), () -> land(land)).on(() -> land.equals(tree.land())));
        else for (int by : new int[]{-1, 1}) {
            String land = lands.get(Math.floorMod(at < 0 ? Math.min(by, 0) : at + by, lands.size())), name = Tidepool.tr("troops.land." + land);
            words.add(FinePress.word(by < 0 ? "\u2190 " + name : name + " \u2192", () -> land(land)));
        }
        List<Said> says = new ArrayList<>();
        says.add(new Said(name(picked), GOLD));
        says.add(new Said(numbers(picked), WHITE));
        says.add(new Said(more(picked), SOFT));
        lay(words, List.of(FinePress.word(Tidepool.tr("talk.leave"), this::onClose)), null, says);

        double top = titleY() + 20, bottom = wordsY() - 12;
        page = TroopPage.of(w, top, bottom, EDGE, tree.depth(), true);
        named = page.size() >= 22 && tree.rows().keySet().stream().allMatch(t -> font.width(name(t)) <= page.wide() - 3);
        if (!named) page = TroopPage.of(w, top, bottom, EDGE, tree.depth(), false);
    }

    // ---- what is said about it ---------------------------------------------------------------------------------------

    private static String numbers(Troop t) {
        return Tidepool.tr("troops.numbers", Math.round(t.health() * 100), Math.round(t.damage() * 100), Math.round(t.role().speed() * 100)) + " "
                + (t.role().range() == 0 ? "" : Tidepool.tr("troops.range", t.role().range()) + " ")
                + Tidepool.tr(SquadTuning.now().townWages() > 0 ? "troops.costs" : "troops.costs.once", Tidepool.number(CivTuning.money(Offers.price(t, false))), Tidepool.number(CivTuning.money(SquadRules.wage(Squad.Rank.at(t.tier())))));
    }

    /** What it does that others don't, and whom it is good against. */
    private static String more(Troop t) {
        List<String> out = new ArrayList<>();
        for (Troop.Trait trait : Troop.Trait.values()) if (t.role().has(trait)) out.add(Tidepool.tr("troops.trait." + trait.name().toLowerCase(Locale.ROOT)) + ".");
        kinds(out, "beats", TroopTree.beats(t));
        kinds(out, "loses", TroopTree.losesTo(t));
        return String.join(" ", out);
    }

    private static void kinds(List<String> out, String key, Set<Troop.Group> of) {
        if (of.isEmpty()) return;
        Set<Troop.Group> rest = EnumSet.allOf(Troop.Group.class);
        rest.removeAll(of);
        boolean most = of.size() > rest.size() + 1;
        String who = String.join(", ", (most ? rest : of).stream().map(TroopScreen::group).toList());
        out.add(Tidepool.tr("troops." + key, most ? rest.isEmpty() ? Tidepool.tr("troops.everyone") : Tidepool.tr("troops.all_but", who) : who) + ".");
    }

    private static String name(Troop t) { return Tidepool.tr("troop." + t.id()); }

    private static String group(Troop.Group g) { return Tidepool.tr("army.group." + g.name().toLowerCase(Locale.ROOT)); }

    // ---- the troop itself --------------------------------------------------------------------------------------------

    @Override
    BlockPos place() { return minecraft.player.blockPosition(); }

    @Override
    Set<UUID> people() { return Set.of(); }

    /** It stands where the player does. */
    @Override
    void gather() {
        CreatureEntity c = made("troop:" + picked.id(), body);
        if (c == null) return;
        c.setSquadMarks(SquadMarks.of(colour, false, picked));
        double aspect = (double) width / Math.max(1, height), size = TroopYardScreen.tall(c), low = 1 - 2 * (wordsY() - 14) / h, top = 1 - 2 * (titleY() + 36) / h;
        String now = Math.round(size * 20) + " " + width + " " + height + " " + Math.round(wordsY());
        if (look == null || !lookFor.equals(now)) {
            Vec3 me = look == null ? CampView.under() : look.feet();
            look = TalkLook.alone(me, dir -> TroopPage.shot(TalkLook.at(me), dir, size, aspect, low, top));
            lookFor = now;
        }
        CampView.to(look.shot());
        List<CampView.Stands> cast = new ArrayList<>();
        List<Standing> now2 = new ArrayList<>();
        double[] eye = look.shot().eye();
        stand(cast, now2, "", c, look.feet(), eye, TroopYardScreen.whole(c));
        Set<Integer> out = new HashSet<>();
        for (Entity e : minecraft.level.entitiesForRendering()) if (e instanceof CreatureEntity && e.position().closerThan(look.feet(), size + 1)) out.add(e.getId());
        cast(cast, now2, out, eye);
        CampView.ghost(List.of());
    }

    // ---- what is seen ------------------------------------------------------------------------------------------------

    @Override
    void draw(Fine f, float pt, @Nullable String hot) {
        title(f, Tidepool.tr(tree.land().isEmpty() ? "troops.common" : "recruits.land." + tree.land()), false);
        does(f);
        f.pips(picked.tier(), TroopPage.TIERS, Fine.GOLD, EDGE + font.width(name(picked)) + 7, factsY() + 1.5);
        for (Troop t : tree.rows().keySet()) for (Troop n : t.next()) if (tree.rows().containsKey(n) && t != picked && n != picked) line(f, t, n, LINES);
        for (Troop t : tree.rows().keySet()) for (Troop n : t.next()) if (tree.rows().containsKey(n) && (t == picked || n == picked)) line(f, t, n, WHITE);
        for (Map.Entry<Troop, Double> e : tree.rows().entrySet()) {
            Troop t = e.getKey();
            double x = page.left(t.tier()), y = page.up(e.getValue()), size = page.size();
            boolean over = spot(x, y, size, size + (named ? TroopPage.NAME : 0), t.id()), on = t == picked;
            f.box(x, y, size, size, on ? 0xF06B5136 : over ? 0xE0503C2A : 0xD02F231C);
            if (on) f.box(x, y + size, size, 1, WHITE);
            portrait(f, t, x + 1, y + 1, size - 2);
            if (named) f.say(Component.literal(name(t)), x + size / 2, y + size + 3, on || over ? WHITE : SOFT, 0.5);
            else if (over && !on) tip = List.of(name(t));
        }
    }

    /** Portraits are drawn in the window's whole pixels. */
    private void portrait(Fine f, Troop t, double x, double y, double size) {
        GuiGraphics g = f.g;
        g.pose().pushPose();
        g.pose().scale((float) (1 / f.unit), (float) (1 / f.unit), 1);
        TroopLooks.portrait(g, body, t, colour, (int) Math.round(x * f.unit), (int) Math.round(y * f.unit), (int) Math.floor(size * f.unit), (int) Math.floor(size * f.unit));
        g.pose().popPose();
    }

    /** From one troop to who it can become. */
    private void line(Fine f, Troop a, Troop b, int colour) {
        double from = page.left(a.tier()) + page.size(), to = page.left(b.tier()), mid = Math.floor((from + to) / 2), ay = Math.floor(page.up(tree.rows().get(a)) + page.size() / 2), by = Math.floor(page.up(tree.rows().get(b)) + page.size() / 2);
        f.box(from, ay, mid - from, 1, colour);
        f.box(mid, Math.min(ay, by), 1, Math.abs(ay - by) + 1, colour);
        f.box(mid, by, to - mid, 1, colour);
    }
}
