package dev.primordia.neoforge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.primordia.core.civ.rival.EnvoySquare;
import dev.primordia.core.tribe.CampShots;
import dev.primordia.neoforge.client.ui.CityBar;
import dev.primordia.neoforge.client.ui.Fine;
import dev.primordia.neoforge.client.ui.FinePress;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.network.OpenTownsPayload;
import dev.primordia.neoforge.network.OpenTownsPayload.Action;
import dev.primordia.neoforge.network.OpenTownsPayload.Entry;
import dev.primordia.neoforge.network.TownsActionPayload;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * The "Other towns" menu (docs/rival-relations.md): every rival city and player town yours has met has sent somebody to your square, who stands
 * beside its banner ({@link EnvoySquare}). A click chooses one, what can be done about it is a row of words, and the gold button does it. Each
 * press goes to the server, which sends the menu back with the same one chosen. What can't be done now says why.
 */
public class TownsScreen extends WordsScreen {
    /** The word that tells all that is known of the chosen one, and no action's id. */
    private static final String ABOUT = "about";
    private static final int NARROW = TroopYardScreen.NARROW;

    private OpenTownsPayload towns;
    private int selected;
    /** The word that is chosen: an action's id, or {@link #ABOUT}. */
    private String act = "";
    /** Whether the words are about the player's own town. */
    private boolean own;
    @Nullable private MusterYard.Yard yard;
    private double yardFor;
    private final Map<Long, Vec3> floors = new HashMap<>();

    public TownsScreen(OpenTownsPayload towns) {
        super(Component.translatable("primordia.ui.towns.title"));
        this.towns = towns;
        select(towns.focus());
    }

    /** Opens the menu, or refreshes it in place with the same one chosen. */
    static void open(OpenTownsPayload msg) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof TownsScreen s) {
            String keep = msg.focus().isEmpty() && s.entry() != null ? s.entry().id() : msg.focus();
            s.towns = msg;
            s.select(keep);
            s.rebuildWidgets();
        } else mc.setScreen(new TownsScreen(msg));
    }

    // ---- what is chosen ----------------------------------------------------------------------------------------------

    private void select(String id) {
        selected = 0;
        for (int i = 0; i < towns.entries().size(); i++) if (towns.entries().get(i).id().equals(id)) selected = i;
    }

    @Nullable
    private Entry entry() { return selected < towns.entries().size() ? towns.entries().get(selected) : null; }

    @Override
    List<String> ids() { return towns.entries().stream().map(Entry::id).toList(); }

    @Override
    String chosen() { return entry() == null || own ? "" : entry().id(); }

    @Override
    void press(String id) {
        own = false;
        act = "";
        select(id);
        rebuildWidgets();
    }

    @Override
    void step(int by) { if (!ids().isEmpty()) press(ids().get(Math.floorMod(selected + by, ids().size()))); }

    private List<Action> actions() { return own ? towns.header() : entry() == null ? List.of() : entry().actions(); }

    private void act(String id) {
        act = id;
        rebuildWidgets();
    }

    /** An action of the player's own town says after a colon what it is about. */
    private void send(Action a) {
        int cut = own ? a.id().indexOf(':') : -1;
        String what = cut < 0 ? a.id() : a.id().substring(0, cut), about = own ? cut < 0 ? "" : a.id().substring(cut + 1) : entry().id();
        PacketDistributor.sendToServer(new TownsActionPayload(about, what));
        if (what.equals("acts")) onClose(); // the answer is in the chat
    }

    @Override
    void buttons() {
        List<Action> all = actions();
        Entry e = own ? null : entry();
        if (act.isEmpty()) act = all.stream().filter(a -> a.enabled() && !a.id().equals("sheet")).findFirst().or(() -> all.stream().findFirst()).map(Action::id).orElse(ABOUT);
        else if (all.stream().noneMatch(a -> a.id().equals(act))) {
            // It was done, and can't be done again. Nothing else takes its place under the mouse, but for the same thing asked once more.
            int cut = act.indexOf(':');
            act = cut < 0 ? ABOUT : all.stream().map(Action::id).filter(id -> id.startsWith(act.substring(0, cut + 1))).findFirst().orElse(ABOUT);
        }
        Action picked = all.stream().filter(a -> a.id().equals(act)).findFirst().orElse(null);

        List<FinePress> words = new ArrayList<>();
        for (Action a : all) {
            FinePress b = FinePress.word(Tidepool.named(a.label()), () -> act(a.id())).on(() -> act.equals(a.id()));
            if (!a.enabled()) b.colour(DIM);
            words.add(b);
        }
        if (e != null) {
            words.add(FinePress.word(Tidepool.tr("towns.about"), () -> act(ABOUT)).on(() -> act.equals(ABOUT)));
            anthem(words, e);
        }
        List<FinePress> right = new ArrayList<>();
        if (towns.entries().size() > EnvoySquare.MOST) right.add(FinePress.word(Tidepool.tr("towns.more", page() + 1, Math.ceilDiv(towns.entries().size(), EnvoySquare.MOST)),
                () -> press(ids().get((page() + 1) * EnvoySquare.MOST < ids().size() ? (page() + 1) * EnvoySquare.MOST : 0))));
        if (!towns.header().isEmpty()) right.add(FinePress.word(Tidepool.tr("towns.own"), () -> {
            own = !own;
            act = "";
            rebuildWidgets();
        }).on(() -> own));
        right.add(FinePress.word(Tidepool.tr("talk.leave"), this::onClose));

        FinePress gold = picked == null ? null : FinePress.gold(Tidepool.fit(font, Tidepool.named(picked.label()), (int) (w * 0.55)), () -> send(picked));
        if (gold != null) gold.active = picked.enabled();
        lay(words, right, gold, says(e, picked));
    }

    private List<Said> says(@Nullable Entry e, @Nullable Action picked) {
        List<Said> out = new ArrayList<>();
        if (own) out.add(new Said(towns.pending().isEmpty() ? Tidepool.tr("towns.mode", towns.town(), towns.mode()) : Tidepool.tr("towns.mode_pending", towns.town(), towns.mode(), towns.pending()), WHITE));
        else if (e == null) out.add(new Said(Tidepool.tr("towns.none"), WHITE));
        else {
            out.add(new Said(e.name() + "  " + e.sub(), GOLD));
            boolean about = act.equals(ABOUT);
            List<String> known = new ArrayList<>(about ? e.lines() : e.lines().subList(0, Math.min(w < NARROW ? 1 : 2, e.lines().size())));
            if (about && e.city()) known.add(towns.guests());
            out.add(new Said(String.join(" ", known), WHITE));
        }
        if (picked != null && !picked.hint().isEmpty()) out.add(new Said(Tidepool.named(picked.hint()), picked.enabled() ? SOFT : BAD));
        return out;
    }

    /** Whether this player hears its anthem: a setting of their own, so it never goes to the server. */
    private void anthem(List<FinePress> words, Entry e) {
        try {
            UUID place = UUID.fromString(e.id());
            boolean off = AnthemPlayer.muted(place);
            words.add(tip(FinePress.word(Tidepool.tr(off ? "towns.anthem_off" : "towns.anthem_on"), () -> {
                AnthemPlayer.mute(place, !off);
                rebuildWidgets();
            }), Component.translatable("primordia.ui.towns.anthem_tip")));
        } catch (IllegalArgumentException notATown) {
            // an entry with no town or city behind it has no anthem
        }
    }

    // ---- the square --------------------------------------------------------------------------------------------------

    /** Those who are in the square now: all of them, or as many as there is room for, the chosen one among them. */
    private List<Entry> here() {
        int from = EnvoySquare.first(selected, towns.entries().size());
        return towns.entries().subList(from, Math.min(from + EnvoySquare.MOST, towns.entries().size()));
    }

    private int page() { return EnvoySquare.first(selected, towns.entries().size()) / EnvoySquare.MOST; }

    @Override
    BlockPos place() { return minecraft.player.blockPosition(); }

    @Override
    Set<UUID> people() { return Set.of(); }

    private Vec3 floor(double[] at) {
        double[] s = CampShots.spot(yard.middle(), yard.dir(), at[0], at[1]);
        return floors.computeIfAbsent(Math.round(s[0] * 20) * 31_000_003L ^ Math.round(s[2] * 20), z -> CampView.free(s, yard.dir()));
    }

    private void put(List<CampView.Stands> cast, List<Standing> now, String id, @Nullable CreatureEntity c, double[] at, double[] to) {
        if (c != null) stand(cast, now, id, c, floor(at), to, TroopYardScreen.whole(c) * (float) Math.min(1, EnvoySquare.LARGEST / TroopYardScreen.tall(c)));
    }

    @Override
    void gather() {
        double aspect = (double) width / Math.max(1, height), half = EnvoySquare.half(towns.entries().size());
        if (yard == null || yardFor != half) {
            yard = MusterYard.find(towns.yard().orElse(null), half, aspect);
            yardFor = half;
            floors.clear();
        }
        CampShots.Shot shot = yard.shot(half, aspect);
        CampView.to(shot);
        List<CampView.Stands> cast = new ArrayList<>();
        List<Standing> now = new ArrayList<>();
        List<Entry> here = here();
        List<double[]> spots = EnvoySquare.spots(here.size());
        for (int i = 0; i < here.size(); i++) {
            Entry e = here.get(i);
            put(cast, now, e.id(), e.body() < 0 ? null : made("envoy:" + e.id(), towns.bodies().get(e.body())), spots.get(i), shot.eye());
        }
        put(cast, now, "", made("towns:you", ClientForms.self().map(f -> f.genome).orElse(null)), EnvoySquare.YOU, yard.middle());
        // Whoever walks about there would stand in the middle of them.
        Set<Integer> out = new HashSet<>();
        Vec3 middle = new Vec3(yard.middle()[0], yard.middle()[1], yard.middle()[2]);
        for (Entity e : minecraft.level.entitiesForRendering()) if (e instanceof CreatureEntity && e.position().closerThan(middle, half + 2)) out.add(e.getId());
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
        if (yard == null || minecraft == null || minecraft.level == null) return;
        List<Entry> here = here();
        List<double[]> spots = EnvoySquare.spots(here.size());
        for (int i = 0; i < here.size(); i++) banner(pose, cam, buffers, floor(EnvoySquare.banner(spots.get(i))), yard.dir(), here.get(i).colour());
    }

    // ---- what is seen ------------------------------------------------------------------------------------------------

    @Override
    void draw(Fine f, float pt, @Nullable String hot) {
        title(f, getTitle().getString(), false);
        double y = titleY() + 15;
        if (!towns.entries().isEmpty()) for (String s : said(Tidepool.tr(yard == null || yard.home() ? "towns.sent" : "towns.sent_here"))) {
            f.say(Component.literal(s), EDGE, y, SOFT, 0);
            y += 10;
        }
        does(f);
        if (!own && entry() != null) feels(f, entry());
        List<Entry> here = here();
        List<double[]> spots = EnvoySquare.spots(here.size());
        for (int i = 0; i < here.size(); i++) {
            Entry e = here.get(i);
            Standing who = standing.stream().filter(s -> s.id().equals(e.id())).findFirst().orElse(null);
            boolean on = e.id().equals(chosen());
            if (who != null) body(who, e.id());
            Vec3 at = who != null ? who.feet().add(0, who.tall() + 0.3, 0) : floor(spots.get(i)).add(0, 2, 0);
            String state = e.state().isEmpty() ? Tidepool.bandName(e.relation()) : e.state();
            tag(at, e.name(), on ? GOLD : WHITE, on || w >= NARROW ? state : "", mood(e.relation()), on, e.id());
        }
    }

    private static int mood(int relation) { return relation >= 20 ? GOOD : relation <= -20 ? BAD : SOFT; }

    /** At the top on the right: how the chosen one feels about the player's town, and how far a city is won. The mouse says why. */
    private void feels(Fine f, Entry e) {
        double y = titleY() + 3;
        say(f, Tidepool.tr("towns.feels", Tidepool.bandName(e.relation()), (e.relation() > 0 ? "+" : "") + e.relation()), w - EDGE, y, true, mood(e.relation()), e::feeling);
        if (!e.city()) return;
        y += 13;
        say(f, e.loyalty() >= 0 ? Tidepool.tr("city.bar.loyalty") : CityBar.label(e.bars()), w - EDGE, y, true, SOFT, e::progress);
        int wide = 90, x = (int) (w - EDGE - wide), at = (int) y + 12;
        if (e.loyalty() >= 0) CityBar.held(f.g, theme(), x, at, wide, e.loyalty(), CityBar.path(e.held()));
        else CityBar.free(f.g, theme(), x, at, wide, e.bars(), e.cap());
        if (mx >= x && my >= at - 1 && my < at + CityBar.H + 1) tip = e.progress();
    }
}
