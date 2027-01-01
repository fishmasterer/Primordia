package dev.primordia.neoforge.client;

import dev.primordia.core.anim.BodyTalk;
import dev.primordia.core.anim.GatePoses;
import dev.primordia.core.civ.rival.ChiefTalk;
import dev.primordia.core.civ.rival.CityFront;
import dev.primordia.core.civ.rival.TalkShots;
import dev.primordia.core.tribe.CampShots;
import dev.primordia.neoforge.client.ui.Fine;
import dev.primordia.neoforge.client.ui.FinePress;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.network.CityTalkActionPayload;
import dev.primordia.neoforge.network.CityTalkPayload;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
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
public class CityTalkScreen extends WordsScreen {
    private CityTalkPayload talk;
    /** The action that is chosen. */
    private String picked = "";
    /** What is said and noted, in lines that fit. */
    private List<Said> said = List.of();
    private int scroll;
    /** Which of an action's sums is chosen. */
    private String tile = "";

    /** Who speaks, as long as the talk goes on, and the view of them. */
    @Nullable private Entity speaker;
    @Nullable private TalkLook look;
    /** Ticks since they began to talk. */
    private int age;

    public CityTalkScreen(CityTalkPayload talk) {
        super(talk.title());
        this.talk = talk;
    }

    /** Whether the talk on the screen is with them. */
    static boolean with(int entity) { return Minecraft.getInstance().screen instanceof CityTalkScreen s && s.talk.entity() == entity; }

    /** Opens the talk, or refreshes it in place after a button. */
    public static void open(CityTalkPayload msg) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof CityTalkScreen s && s.talk.entity() == msg.entity()) {
            s.talk = msg;
            s.scroll = 0;
            s.rebuildWidgets();
        } else mc.setScreen(new CityTalkScreen(msg));
    }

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
        if (talk.tiles().stream().anyMatch(t -> t.id().equals(id))) {
            if (id.equals(tile)) say();
            else {
                tile = id;
                rebuildWidgets();
            }
            return;
        }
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

    /** The sums that what is picked can be done for. */
    private List<CityTalkPayload.Tile> sums() { return talk.tiles().stream().filter(t -> t.of().equals(picked)).toList(); }

    /** The chosen one of them, or null for an action without. */
    @Nullable
    private CityTalkPayload.Tile sum() {
        List<CityTalkPayload.Tile> all = sums();
        return all.stream().filter(t -> t.id().equals(tile)).findFirst().or(() -> all.stream().filter(CityTalkPayload.Tile::enabled).findFirst()).or(() -> all.stream().findFirst()).orElse(null);
    }

    private void say() {
        CityTalkPayload.Action a = action();
        CityTalkPayload.Tile sum = sum();
        if (a == null || !a.enabled() || sum != null && !sum.enabled()) return;
        PacketDistributor.sendToServer(new CityTalkActionPayload(talk.entity(), sum == null ? a.id() : sum.id()));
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
        if (look == null) look = speaker == null ? alone(you) : TalkLook.of(speaker, speaker.position(), you, (double) width / Math.max(1, height));
        CampView.to(look.shot());
        List<CampView.Stands> cast = new ArrayList<>();
        List<Standing> now = new ArrayList<>();
        Set<Integer> out = new HashSet<>();
        double[] eye = look.shot().eye();
        // Whoever speaks stands still for as long as they are spoken to, and looks at the player.
        if (speaker instanceof CreatureEntity c && c.genome().isPresent()) {
            stand(cast, now, "", c, look.feet(), look.to(), TroopYardScreen.whole(c) * look.speaking());
            out.add(c.getId());
            if (talk.manner() >= 0 && talk.manner() < CityFront.Kind.values().length)
                c.staged(GatePoses.rules(CityFront.Kind.values()[talk.manner()], talk.relation() <= ChiefTalk.HOSTILE, age++ / 20.0));
        }
        if (you != null) stand(cast, now, "you", you, look.you(), speaker == null ? eye : look.yours(), TroopYardScreen.whole(you) * look.size());
        // What either says with their body before the talk, mood and answer.
        cast.replaceAll(s -> s.body() == you ? says(s, ClientForms.talk(minecraft.player), ClientForms.talkTicks(minecraft.player)) : s.body() == speaker ? says(s, s.body().talk(), s.body().talkTicks()) : s);
        for (Entity e : minecraft.level.entitiesForRendering())
            if (e != speaker && e instanceof CreatureEntity && (e.position().closerThan(look.you(), 1.4) || e.position().closerThan(look.feet(), 0.8))) out.add(e.getId());
        cast(cast, now, out, eye);
        CampView.ghost(List.of());
    }

    private static CampView.Stands says(CampView.Stands s, BodyTalk what, int ticks) {
        if (what == BodyTalk.NONE) return s;
        int legs = s.body().genome().map(g -> legs(g)).orElse(4);
        long at = net.minecraft.Util.getMillis();
        return s.showing(() -> new CampView.Shows(what.pose(ticks + (net.minecraft.Util.getMillis() - at) / 50.0, legs), null, 0));
    }

    private static int legs(dev.primordia.core.genome.Genome g) {
        return g.parts().stream().filter(p -> dev.primordia.neoforge.data.PartDataLoader.INSTANCE.get(p.partId()).filter(d -> d.slot().is(dev.primordia.core.part.PartSlot.LEG)).isPresent())
                .mapToInt(dev.primordia.core.genome.PartPlacement::instances).sum();
    }

    @Override
    public void removed() {
        super.removed();
        if (speaker instanceof CreatureEntity c && talk.manner() >= 0) c.staged(null);
    }

    /** A letter is read where the player stands. */
    private TalkLook alone(@Nullable CreatureEntity you) { return TalkLook.alone(CampView.under(), dir -> CampShots.close(TalkLook.at(CampView.under()), dir, you == null ? 1.6 : TroopYardScreen.tall(you))); }

    // ---- the words ---------------------------------------------------------------------------------------------------

    @Override
    void buttons() {
        if (action() == null) picked = talk.actions().stream().filter(CityTalkPayload.Action::enabled).findFirst().or(() -> talk.actions().stream().findFirst()).map(CityTalkPayload.Action::id).orElse("");
        CityTalkPayload.Action a = action();
        CityTalkPayload.Tile sum = sum();
        FinePress leave = FinePress.word(Tidepool.tr("talk.leave"), this::onClose), gold = a == null ? null : FinePress.gold(Tidepool.fit(font, Tidepool.named(sum == null ? a.label() : sum.button()), (int) (w * 0.55)), this::say);
        if (gold != null) gold.active = a.enabled() && (sum == null || sum.enabled());
        List<FinePress> words = new ArrayList<>();
        for (CityTalkPayload.Action o : talk.actions()) {
            FinePress b = FinePress.word(Tidepool.named(o.label()), () -> press(o.id())).on(() -> o.id().equals(picked));
            if (!o.enabled()) b.colour(DIM);
            words.add(b);
        }
        lay(words, List.of(leave), gold, a == null ? List.of() : sum == null ? List.of(new Said(Tidepool.named(a.hint()), a.enabled() ? SOFT : BAD))
                : List.of(new Said(Tidepool.named(sum.says()), sum.enabled() ? WHITE : BAD), new Said(Tidepool.named(a.hint()), SOFT)));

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

    private static final int TILE = 20;

    /** The words stand over the row of sums, if there is one. */
    @Override
    double wordsY() { return super.wordsY() - (sums().isEmpty() ? 0 : TILE + 6); }

    /** What each sum does, on a tile of its own. */
    private void tiles(Fine f) {
        List<CityTalkPayload.Tile> all = sums();
        if (all.isEmpty()) return;
        CityTalkPayload.Tile on = sum();
        double wide = Math.min(96, (w - 2 * EDGE - 6 * (all.size() - 1)) / all.size()), x = EDGE, y = factsY() - TILE - 8;
        for (CityTalkPayload.Tile t : all) {
            boolean hot = spot(x, y, wide, TILE, t.id()), lit = t == on;
            f.box(x, y, wide, TILE, lit ? GOLD : hot ? SOFT : 0xFF6B563D);
            f.box(x + 1, y + 1, wide - 2, TILE - 2, 0xFF2F231C);
            f.icon("coin", x + 5, y + 5.5);
            f.say(Component.literal(Tidepool.named(t.sum())), x + 18, y + 6, !t.enabled() ? DIM : lit ? GOLD : WHITE, 0);
            f.say(Component.literal(t.gain()), x + wide - 6, y + 6, t.enabled() ? GOOD : DIM, 1);
            x += wide + 6;
        }
    }

    // ---- what the city thinks ----------------------------------------------------------------------------------------

    /** A reason for what it thinks of the town, and how much it counts. */
    private record Reason(String text, int by) {}

    /** The reasons that count most, as many as there is room for. */
    private List<Reason> reasons() {
        return talk.feeling().stream().filter(s -> s.matches("[+-]\\d+ .*")).map(s -> {
            int at = s.indexOf(' ');
            String text = Tidepool.named(s.substring(at + 1)).replaceAll(" \\(.*\\)$", "");
            return new Reason(text.isEmpty() ? text : Character.toUpperCase(text.charAt(0)) + text.substring(1), Integer.parseInt(s.substring(0, at)));
        }).sorted(java.util.Comparator.comparingInt((Reason r) -> -Math.abs(r.by()))).limit(small() ? 3 : 4).toList();
    }

    private boolean small() { return w < 500; }

    /** Its Standing and the largest reasons for it, at the top right. The mouse over them tells all. Returns where the title has to end. */
    private double standing(Fine f) {
        double y = titleY(), left = w - EDGE;
        List<Reason> why = reasons();
        String band = Tidepool.bandName(talk.relation());
        int number = why.stream().mapToInt(r -> font.width(signed(r.by()))).max().orElse(0) + 6, room = (int) Math.min(190, w * 0.42) - number;
        double wide = font.width(band) + 13;
        for (Reason r : why) wide = Math.max(wide, font.width(Tidepool.fit(font, r.text(), room)) + number);
        left -= wide;
        if (small()) f.box(left - 5, y - 4, wide + 10, 16 + 12 * why.size(), 0x7816100C);
        f.icon(dev.primordia.core.social.Feeling.of(talk.relation()).icon, w - EDGE - font.width(band) - 13, y);
        f.say(Component.literal(band), w - EDGE, y, talk.relation() > 0 ? GOOD : talk.relation() < 0 ? BAD : WHITE, 1);
        for (int i = 0; i < why.size(); i++) {
            Reason r = why.get(i);
            double line = y + 13 + 12 * i;
            f.say(Component.literal(signed(r.by())), w - EDGE, line, r.by() > 0 ? GOOD : BAD, 1);
            f.say(Component.literal(Tidepool.fit(font, r.text(), room)), w - EDGE - number, line, SOFT, 1);
        }
        if (mx >= left - 5 && my >= y - 4 && my < y + 13 + 12 * why.size()) tip = talk.feeling();
        return left - 12;
    }

    private static String signed(int n) { return n > 0 ? "+" + n : String.valueOf(n); }

    @Override
    double low() { return wordsY() - 14 - 11 * Math.min(fit(), said.size()); }

    @Override
    void draw(Fine f, float pt, @Nullable String hot) {
        boolean feels = !talk.feeling().isEmpty();
        double end = w - EDGE;
        if (talk.seat().isPresent()) {
            CityTalkPayload.Seat s = talk.seat().get();
            if (feels) end = standing(f);
            f.say(Tidepool.title(Tidepool.fitTitle(font, s.city(), (int) (end - EDGE))), EDGE, titleY(), WHITE, 0);
            String about = Tidepool.named(s.about());
            if (font.width(about) > end - EDGE) about = about.substring(0, about.indexOf('.') + 1);
            f.say(Component.literal(about), EDGE, titleY() + 15, SOFT, 0);
            for (Standing q : standing) if (q.id().isEmpty()) tag(q.feet().add(0, q.tall() + 0.15, 0), s.name(), WHITE, s.name().contains(s.role()) ? "" : s.role(), SOFT, false, "");
        } else if (feels) {
            String band = Tidepool.bandName(talk.relation()), more = Tidepool.tr("talk.relation", talk.relation());
            Component large = Tidepool.title(band);
            int wide = Math.max(font.width(large), font.width(more));
            f.say(large, w - EDGE, titleY(), talk.relation() > 0 ? GOOD : talk.relation() < 0 ? BAD : WHITE, 1);
            f.say(Component.literal(more), w - EDGE, titleY() + 15, SOFT, 1);
            end -= wide;
            if (mx >= end && my >= titleY() - 2 && my < titleY() + 26) tip = talk.feeling();
            end -= 12;
        }
        if (talk.seat().isEmpty()) f.say(Tidepool.title(Tidepool.fitTitle(font, getTitle().getString(), (int) (end - EDGE))), EDGE, titleY(), WHITE, 0);

        does(f);
        tiles(f);

        int shown = Math.min(fit(), said.size());
        aloud(f, said, scroll, shown);
    }

    /** Every name keeps off what is said, but for a ruler's own, which only keeps off the corners. */
    @Override
    boolean words(double x, double y, double wide) { return talk.seat().isEmpty() || corners(x, y, wide); }
}
