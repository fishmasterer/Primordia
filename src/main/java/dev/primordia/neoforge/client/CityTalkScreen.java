package dev.primordia.neoforge.client;

import dev.primordia.core.civ.rival.TalkShots;
import dev.primordia.core.tribe.CampShots;
import dev.primordia.neoforge.client.ui.Fine;
import dev.primordia.neoforge.client.ui.FinePress;
import dev.primordia.neoforge.client.ui.Theme;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.network.CityTalkActionPayload;
import dev.primordia.neoforge.network.CityTalkPayload;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Talking to a city's governor, a market keeper or anybody else who has something to say (docs/city-dealings.md): the player faces them
 * where they stand ({@link TalkShots}). What can be said is a row of words. The chosen one says what it does, or why it can't be done now,
 * and nothing is said before the gold button. Each press goes to the server, which sends the talk back refreshed.
 */
public class CityTalkScreen extends PlaceScreen {
    private static final int LINE = 12, WORDS = 14;

    private CityTalkPayload talk;
    /** The action that is chosen. */
    private String picked = "";
    /** What is said and noted, and what the chosen action does, in lines that fit. */
    private List<Said> said = List.of();
    private List<String> does = List.of();
    private int scroll, rows = 1;

    private record Said(String text, int colour) {}

    /** Who speaks, as long as the talk goes on, and the view of them. */
    @Nullable private Entity speaker;
    @Nullable private Look look;

    private record Look(CampShots.Shot shot, Vec3 feet, Vec3 you, float size) {}

    public CityTalkScreen(CityTalkPayload talk) {
        super(talk.title());
        this.talk = talk;
    }

    /** Opens the talk, or refreshes it in place after a button. */
    public static void open(CityTalkPayload msg) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof CityTalkScreen s && s.talk.entity() == msg.entity()) {
            s.talk = msg;
            s.scroll = 0;
            s.rebuildWidgets();
        } else mc.setScreen(new CityTalkScreen(msg));
    }

    @Override
    int tiles() { return 0; }

    @Override
    Theme theme() { return Theme.CIV; }

    // ---- what can be said --------------------------------------------------------------------------------------------

    @Nullable
    private CityTalkPayload.Action action() { return talk.actions().stream().filter(a -> a.id().equals(picked)).findFirst().orElse(null); }

    @Override
    List<String> ids() { return talk.actions().stream().map(CityTalkPayload.Action::id).toList(); }

    @Override
    String chosen() { return picked; }

    /** A second click on a word says it. */
    @Override
    void press(String id) {
        if (id.equals(picked)) {
            say();
            return;
        }
        picked = id;
        rebuildWidgets();
    }

    /** The wheel reads on where there is more to read, and otherwise goes to the next word. */
    @Override
    void step(int by) {
        List<String> all = ids();
        if (most() > 0) scroll = Math.clamp(scroll + by, 0, most());
        else if (!all.isEmpty()) {
            picked = all.get(Math.floorMod(all.indexOf(picked) + by, all.size()));
            rebuildWidgets();
        }
    }

    private void say() {
        CityTalkPayload.Action a = action();
        if (a == null || !a.enabled()) return;
        PacketDistributor.sendToServer(new CityTalkActionPayload(talk.entity(), a.id()));
        if (a.id().endsWith(CityTalkPayload.CLOSES)) onClose();
    }

    // ---- the two of them ---------------------------------------------------------------------------------------------

    @Override
    BlockPos place() { return minecraft.player.blockPosition(); }

    @Override
    Set<UUID> people() { return Set.of(); }

    @Override
    void gather() {
        if (speaker == null && minecraft.level.getEntity(talk.entity()) != minecraft.player) speaker = minecraft.level.getEntity(talk.entity());
        CreatureEntity you = made("talk:you", ClientForms.self().map(f -> f.genome).orElse(null));
        if (look == null) look = speaker == null ? alone(you) : find(speaker, you);
        CampView.to(look.shot());
        List<CampView.Stands> cast = new ArrayList<>();
        List<Standing> now = new ArrayList<>();
        Set<Integer> out = new HashSet<>();
        double[] eye = look.shot().eye(), feet = {look.feet().x, look.feet().y, look.feet().z};
        // Whoever speaks stands still for as long as they are spoken to, and looks at the player.
        if (speaker instanceof CreatureEntity c && c.genome().isPresent()) {
            stand(cast, now, "", c, look.feet(), new double[]{(eye[0] + look.you().x) / 2, 0, (eye[2] + look.you().z) / 2}, TroopYardScreen.whole(c));
            out.add(c.getId());
        }
        if (you != null) stand(cast, now, "you", you, look.you(), speaker == null ? eye : feet, TroopYardScreen.whole(you) * look.size());
        for (Entity e : minecraft.level.entitiesForRendering())
            if (e != speaker && e instanceof CreatureEntity && (e.position().closerThan(look.you(), 1.4) || e.position().closerThan(look.feet(), 0.8))) out.add(e.getId());
        cast(cast, now, out, eye);
        CampView.ghost(List.of());
    }

    /** A letter is read where the player stands. */
    private Look alone(@Nullable CreatureEntity you) {
        Vec3 at = minecraft.player.position();
        double[] feet = {at.x, at.y, at.z};
        return best(CampShots.dir(0, 0, 0, 0, minecraft.player.getYRot() + 180), dir -> new Look(CampShots.close(feet, dir, you == null ? 1.6 : TroopYardScreen.tall(you)), at, at, 1), 1);
    }

    private Look find(Entity who, @Nullable CreatureEntity you) {
        Vec3 at = who.position(), me = minecraft.player.position();
        double[] feet = {at.x, at.y, at.z};
        double tall = who instanceof CreatureEntity c ? Math.max(TroopYardScreen.tall(c) * 0.55, c.getBbHeight() * TroopYardScreen.whole(c) / Math.max(0.1f, c.getScale())) : Math.max(who.getBbHeight(), who.getBbWidth() * 0.55);
        double deep = you == null ? 1 : TroopYardScreen.tall(you), high = you == null ? 1.6 : Math.max(0.4, you.getBbHeight() * TroopYardScreen.whole(you) / Math.max(0.1f, you.getScale()));
        return best(CampShots.dir(at.x, at.z, me.x, me.z, minecraft.player.getYRot()), dir -> {
            TalkShots.Talk t = TalkShots.of(feet, dir, Math.max(0.5, tall), high, deep, (double) width / Math.max(1, height));
            return new Look(t.shot(), at, CampView.free(t.you(), dir), (float) t.size());
        }, tall);
    }

    /** The way to look from that has the fewest walls in it, first of all the way the player looks already. */
    private static Look best(double[] first, java.util.function.Function<double[], Look> from, double tall) {
        Look best = null;
        double most = Double.NEGATIVE_INFINITY;
        for (int eighths : new int[]{0, 1, -1, 2, -2, 3, -3, 4}) {
            Look l = from.apply(CampShots.turned(first, eighths));
            CampShots.Shot fit = CampView.fit(l.shot());
            double good = CampView.shows(fit, List.of(l.feet().add(0, tall * 0.5, 0), l.feet().add(0, tall * 0.9, 0), l.you().add(0, 0.6, 0))) - CampShots.trouble(eighths, 0, 0)
                    - 0.5 * new Vec3(fit.eye()[0], fit.eye()[1], fit.eye()[2]).distanceTo(new Vec3(l.shot().eye()[0], l.shot().eye()[1], l.shot().eye()[2])) / Math.max(1, tall);
            if (good <= most) continue;
            most = good;
            best = new Look(fit, l.feet(), l.you(), l.size());
        }
        return best;
    }

    // ---- the words ---------------------------------------------------------------------------------------------------

    @Override
    double factsY() { return h - 13 - LINE * Math.max(2, does.size()); }

    @Override
    double wordsY() { return factsY() - 17 - WORDS * (rows - 1); }

    @Override
    double shadeY() { return wordsY() - 18; }

    private List<String> lines(String text, double room) {
        return text.isEmpty() ? List.of() : font.getSplitter().splitLines(text, (int) Math.max(60, room), Style.EMPTY).stream().map(q -> q.getString().strip()).toList();
    }

    @Override
    void buttons() {
        if (action() == null) picked = talk.actions().stream().filter(CityTalkPayload.Action::enabled).findFirst().or(() -> talk.actions().stream().findFirst()).map(CityTalkPayload.Action::id).orElse("");
        CityTalkPayload.Action a = action();
        FinePress leave = FinePress.word(Tidepool.tr("talk.leave"), this::onClose), gold = a == null ? null : FinePress.gold(Tidepool.fit(font, Tidepool.named(a.label()), (int) (w * 0.55)), this::say);
        does = a == null ? List.of() : lines(Tidepool.named(a.hint()), w - 2 * EDGE - gold.wide() - 14);

        // As many rows of words as it takes, the first at the top.
        double until = w - EDGE - leave.wide() - 13, x = EDGE;
        List<FinePress> words = new ArrayList<>();
        List<double[]> at = new ArrayList<>();
        rows = 1;
        for (CityTalkPayload.Action o : talk.actions()) {
            FinePress b = FinePress.word(Tidepool.named(o.label()), () -> press(o.id())).on(() -> o.id().equals(picked));
            if (!o.enabled()) b.colour(0xFF8A7258);
            if (x > EDGE && x + b.wide() > until) {
                x = EDGE;
                rows++;
            }
            words.add(b);
            at.add(new double[]{x, rows - 1});
            x += b.wide() + 13;
        }
        for (int i = 0; i < words.size(); i++) addRenderableWidget(words.get(i)).at(at.get(i)[0], wordsY() + WORDS * at.get(i)[1]);
        addRenderableWidget(leave).at(w - EDGE - leave.wide(), wordsY());
        if (gold != null) {
            gold.active = a.enabled();
            addRenderableWidget(gold).at(w - EDGE - gold.wide(), h - 26);
        }

        List<Said> all = new ArrayList<>();
        double room = Math.min(420, w - 2 * EDGE) - 12;
        for (String s : lines("\u201C" + Tidepool.named(talk.said().getString()) + "\u201D", room)) all.add(new Said(s, WHITE));
        for (Component c : talk.notes()) for (String s : lines(Tidepool.named(c.getString()), room)) all.add(new Said(s, SOFT));
        said = all;
        scroll = Math.clamp(scroll, 0, most());
    }

    /** How many lines of what is said there is room for, under the speaker's head. */
    private int fit() { return Math.max(2, (int) ((wordsY() - 10 - Math.max(56, h * 0.42)) / 11)); }

    private int most() { return Math.max(0, said.size() - fit()); }

    @Override
    double low() { return wordsY() - 14 - 11 * Math.min(fit(), said.size()); }

    @Override
    void draw(Fine f, float pt, @Nullable String hot) {
        boolean feels = !talk.feeling().isEmpty();
        double end = w - EDGE;
        if (feels) {
            String band = Tidepool.bandName(talk.relation()), more = Tidepool.tr("talk.relation", talk.relation());
            Component large = Tidepool.title(band);
            int wide = Math.max(font.width(large), font.width(more));
            f.say(large, w - EDGE, titleY(), talk.relation() > 0 ? GOOD : talk.relation() < 0 ? BAD : WHITE, 1);
            f.say(Component.literal(more), w - EDGE, titleY() + 15, SOFT, 1);
            end -= wide;
            if (mx >= end && my >= titleY() - 2 && my < titleY() + 26) tip = talk.feeling();
            end -= 12;
        }
        f.say(Tidepool.title(Tidepool.fitTitle(font, getTitle().getString(), (int) (end - EDGE))), EDGE, titleY(), WHITE, 0);

        for (int i = 0; i < does.size(); i++) f.say(Component.literal(does.get(i)), EDGE, factsY() + i * LINE, action() != null && action().enabled() ? SOFT : BAD, 0);

        int shown = Math.min(fit(), said.size());
        double wide = said.stream().mapToInt(s -> font.width(s.text())).max().orElse(0) + 12, x = (w - wide) / 2, y = wordsY() - 10 - 11 * shown;
        f.box(x, y - 3, wide, 11 * shown + 5, 0x96160F0B);
        for (int i = 0; i < shown; i++) f.say(Component.literal(said.get(scroll + i).text()), x + 6, y + 11 * i, said.get(scroll + i).colour(), 0);
        if (most() > 0) { // how far it has been read, at the side
            double high = 11 * shown + 5, part = high * shown / said.size();
            f.box(x + wide - 2, y - 3 + (high - part) * scroll / most(), 2, part, SOFT);
        }
    }

    /** Every name keeps off what is said. */
    @Override
    boolean words(double x, double y, double wide) { return true; }
}
