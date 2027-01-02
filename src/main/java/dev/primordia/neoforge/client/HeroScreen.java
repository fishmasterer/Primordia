package dev.primordia.neoforge.client;

import com.mojang.blaze3d.systems.RenderSystem;
import dev.primordia.core.skill.Boon;
import dev.primordia.core.skill.Talent;
import dev.primordia.core.civ.hero.HeroHeart;
import dev.primordia.core.civ.hero.HeroRules;
import dev.primordia.core.civ.rival.TradeRank;
import dev.primordia.core.skill.ScoutRules;
import dev.primordia.core.skill.Skill;
import dev.primordia.core.skill.TalentRules;
import dev.primordia.core.tribe.KinStory;
import dev.primordia.neoforge.client.ui.FocusCard;
import dev.primordia.neoforge.client.ui.Theme;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.client.ui.TidepoolButton;
import dev.primordia.neoforge.network.HeroActionPayload;
import dev.primordia.neoforge.network.HeroActionPayload.Action;
import dev.primordia.neoforge.network.HeroPayload;
import dev.primordia.neoforge.network.HeroPayload.About;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Renderable;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.opengl.GL11;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * One hero (docs/heroes.md): a single panel over the screen it was opened from, with who they are, what they do and wear, and
 * their skills. A skill that offers a talent is gold, and clicking it asks which of the two. The same panel shows a companion or
 * kin who could become a hero, with the button that makes them one. Somebody for hire has {@link HireScreen}.
 */
public final class HeroScreen extends Screen implements CampView.Shown {
    private static final Theme T = Theme.CIV;
    private static final int W = 304, H = 232, SKILL = 16;

    private HeroPayload view;
    /** What it was opened over, and goes back to. */
    @Nullable private final Screen under;
    /** The skill whose talents are to be chosen from now, and at which level. */
    @Nullable private Skill choosing;
    private int choosingAt;
    private boolean sure, changed, story;
    /** Whether the player answers later what the hero has to say. */
    private boolean later;
    private final List<Hover> hovers = new ArrayList<>();

    private record Hover(Tidepool.Rect at, Supplier<List<String>> lines) {}

    private HeroScreen(HeroPayload view, @Nullable Screen under) {
        super(Component.literal(view.name()));
        this.view = view;
        this.under = under;
    }

    // ---- opening it --------------------------------------------------------------------------------------------------

    /** Asks the server for the page of a hero, a companion or one of the player's kin. */
    static void ask(UUID id) {
        send(Action.ASK, id, "");
    }

    static void askPlayhouse() {
        send(Action.PLAYHOUSE, HeroActionPayload.NOBODY, "");
    }

    private static void send(Action a, UUID id, String perk) {
        PacketDistributor.sendToServer(new HeroActionPayload(a, id, perk));
    }

    static void got(HeroPayload msg) {
        Minecraft mc = Minecraft.getInstance();
        if (msg.about() == About.HIRE) {
            if (mc.screen instanceof HireScreen s) s.now(msg);
            else mc.setScreen(new HireScreen(msg, mc.screen));
        } else if (mc.screen instanceof HireScreen s) { // hired: their own page, over what the offer was opened from
            HeroScreen page = new HeroScreen(msg, s.under);
            page.changed = true;
            mc.setScreen(page);
        } else if (mc.screen instanceof HeroScreen s) {
            UUID was = s.view.id();
            s.view = msg;
            s.choosing = null;
            s.story = s.story && s.view.id().equals(was);
            s.sure = false;
            s.later = s.later && s.view.id().equals(was);
            s.rebuildWidgets();
        } else mc.setScreen(new HeroScreen(msg, mc.screen));
    }

    @Override
    public void onClose() {
        minecraft.setScreen(under);
        if (changed && under instanceof PartyScreen) PartyScreen.ask();
        if (changed && under instanceof RecruitsScreen) RecruitsScreen.again();
    }

    /** The place it was opened from goes on behind it. */
    @Override
    public void tick() { PlaceScreen.behind(under); }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void resize(Minecraft mc, int w, int h) {
        if (under != null) under.resize(mc, w, h);
        super.resize(mc, w, h);
    }

    // ---- where things are --------------------------------------------------------------------------------------------

    private Tidepool.Rect frame() {
        return Tidepool.frame(width, height, W, H);
    }

    private Tidepool.Rect who() {
        Tidepool.Rect f = frame();
        return new Tidepool.Rect(f.x() + 9, f.y() + 24, 104, f.h() - 24 - 34);
    }

    private Tidepool.Rect skill(int i) {
        Tidepool.Rect f = frame(), l = who();
        return new Tidepool.Rect(l.right() + 6, l.y() + 13 + i * SKILL, f.right() - 9 - l.right() - 6, SKILL - 2);
    }

    private Tidepool.Rect popup() {
        Tidepool.Rect f = frame();
        int more = more();
        return new Tidepool.Rect(f.cx() - 134, f.y() + f.h() / 2 - 52 - more / 2, 268, 104 + more);
    }

    /** How much more room the cards of techniques need than those of talents: what they do takes more words, and each says its kind. */
    private int more() {
        if (choosing == null) return 0;
        return Talent.offers(choosing, choosingAt, true).stream().filter(Talent::technique).mapToInt(t -> font.split(Component.literal(does(t)), 112).size() * 10 - 20).filter(n -> n > 0).max().orElse(0);
    }

    private Tidepool.Rect talent(int i) {
        Tidepool.Rect p = popup();
        return new Tidepool.Rect(Talent.offers(choosing, choosingAt, true).size() == 1 ? p.cx() - 62 : p.x() + 8 + i * 128, p.y() + 22, 124, 52 + more());
    }

    // ---- widgets -----------------------------------------------------------------------------------------------------

    private int level(Skill s) {
        return view.knows().level(s);
    }

    /** One row each: those they can learn, with their own way of fighting. */
    private List<Skill> skills() {
        return HeroRules.SKILLS.stream().map(s -> s.fights() ? view.fights() : s).toList();
    }

    @Nullable
    private Talent had(Skill s, int at) {
        return view.knows().talents().stream().filter(t -> TalentRules.chosen(s, at, true, java.util.Set.of(t))).findFirst().orElse(null);
    }

    /** The levels at which a skill has talents. */
    private static List<Integer> levels(Skill s) { return Talent.LEVELS.stream().filter(at -> !Talent.offers(s, at, true).isEmpty()).toList(); }

    /** The lowest level at which a skill offers a talent that isn't chosen yet, or 0. */
    private int open(Skill s) {
        if (view.about() != About.HERO) return 0;
        return TalentRules.open(s, level(s), true, view.knows().talents()).stream().findFirst().map(o -> o.getFirst().at).orElse(0);
    }

    @Override
    protected void init() {
        this.font = Tidepool.font();
        PlaceScreen.behind(under);
        if (choosing != null) {
            List<Talent> two = Talent.offers(choosing, choosingAt, true);
            for (int i = 0; i < two.size(); i++) {
                Talent k = two.get(i);
                addRenderableWidget(new FocusCard(talent(i), Component.literal(name(k)), () -> decide(Action.PERK, k.id())));
            }
            Tidepool.Rect p = popup();
            addRenderableWidget(TidepoolButton.of(tr("later"), b -> {
                choosing = null;
                rebuildWidgets();
            }, p.cx() - 30, p.bottom() - 24, 60, 18).theme(T));
            return;
        }
        if (story) {
            Tidepool.Rect p = popup();
            addRenderableWidget(TidepoolButton.of(tr("back"), b -> tell(false), p.cx() - 30, p.bottom() - 24, 60, 18).theme(T));
            return;
        }
        if (speaks()) {
            Tidepool.Rect p = popup();
            int y = p.bottom() - 24, w = (p.w() - 16 - 60 - 8) / 2;
            var promise = addRenderableWidget(TidepoolButton.of(tr("says.promise"), b -> decide(Action.PROMISE, ""), p.x() + 8, y, w, 18).theme(T));
            promise.active = view.heart().believes();
            addRenderableWidget(TidepoolButton.of(tr("says.refuse"), b -> decide(Action.REFUSE, ""), p.x() + 12 + w, y, w, 18).theme(T));
            addRenderableWidget(TidepoolButton.of(tr("later"), b -> {
                later = true;
                rebuildWidgets();
            }, p.right() - 8 - 60, y, 60, 18).theme(T));
            return;
        }
        if (!view.story().isEmpty()) {
            Tidepool.Rect l = who();
            addRenderableWidget(TidepoolButton.of(tr("story"), b -> tell(true), l.right() - 5 - 38, l.y() + 47, 38, 14).theme(T));
        }
        for (Skill s : skills()) if (open(s) > 0) addRenderableWidget(new FocusCard(skill(skills().indexOf(s)), Component.literal(name(s)), () -> {
            choosing = s;
            choosingAt = open(s);
            rebuildWidgets();
        }));
        Tidepool.Rect f = frame();
        int y = f.bottom() - 27;
        addRenderableWidget(TidepoolButton.of(tr("back"), b -> onClose(), f.right() - 9 - 54, y, 54, 18).theme(T));
        if (view.about() == About.HERO) {
            addRenderableWidget(TidepoolButton.of(tr("duty"), b -> HeroPickScreen.ask(view.id()), f.right() - 9 - 54 - 4 - 104, y, 104, 18).theme(T)).active = !view.task().equals("hurt") && !view.task().equals("down");
            addRenderableWidget(TidepoolButton.of(tr(sure ? "dismiss.sure" : "dismiss"), b -> {
                if (sure) {
                    decide(Action.DISMISS, "");
                    return;
                }
                sure = true;
                rebuildWidgets();
            }, f.x() + 9, y, 104, 18).theme(T));
        } else {
            var b = addRenderableWidget(TidepoolButton.of(tr(key(view.about())), z -> decide(Action.valueOf(view.about().name()), ""), f.right() - 9 - 54 - 4 - 104, y, 104, 18).theme(T)).primary();
            b.active = view.why().isEmpty();
        }
    }

    /** Whether they have something to say that the player hasn't answered or put off. */
    private boolean speaks() { return !later && choosing == null && !story && !view.heart().says().isEmpty(); }

    private void tell(boolean on) {
        story = on;
        rebuildWidgets();
    }

    private void decide(Action a, String perk) {
        changed = true;
        send(a, view.id(), perk);
    }

    private static Component tr(String key) {
        return Component.translatable("primordia.ui.hero." + key);
    }

    private static String key(Enum<?> e) {
        return e.name().toLowerCase(java.util.Locale.ROOT);
    }

    static String name(Skill s) {
        return Tidepool.tr("hero.skill." + s.id());
    }

    static String name(Talent p) {
        return Tidepool.tr("hero.talent." + p.id());
    }

    static String does(Talent p) {
        return Tidepool.tr("hero.talent." + p.id() + ".does");
    }

    /** What sort of technique it is, in a word. */
    static String kind(Talent p) {
        return Tidepool.tr("technique." + p.kind.id());
    }

    // ---- drawing -----------------------------------------------------------------------------------------------------

    @Override
    public void renderBackground(GuiGraphics g, int mx, int my, float partialTick) {
        if (under != null) {
            under.render(g, -1, -1, partialTick);
            above(g);
        }
        Tidepool.scrim(g, width, height);
    }

    /** What is drawn from now on lies over what was, the bodies in it too. */
    static void above(GuiGraphics g) {
        g.flush();
        RenderSystem.clear(GL11.GL_DEPTH_BUFFER_BIT, Minecraft.ON_OSX);
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float partialTick) {
        renderBackground(g, mx, my, partialTick);
        hovers.clear();
        boolean picks = choosing != null || story || speaks();
        Tidepool.Rect f = frame();
        T.panel(g, f);
        T.titlePlate(g, font, Tidepool.fitTitle(font, view.name(), f.w() - 60), f.cx(), f.y() + 4);
        who(g);
        Tidepool.Rect first = skill(0);
        T.heading(g, font, Tidepool.tr("hero.skills"), first.x(), first.y() - 13, first.w());
        for (Skill s : skills()) skill(g, s, !picks && skill(skills().indexOf(s)).contains(mx, my) || focused(s));
        if (!view.why().isEmpty()) NestFrame.wrapped(g, font, Tidepool.tr("hero.stop." + view.why()), f.x() + 9, f.bottom() - 31, f.w() - 18 - 54 - 4 - 104 - 6, PartyKit.BAD);
        if (picks) {
            above(g);
            Tidepool.scrim(g, width, height);
            if (story) story(g);
            else if (speaks()) says(g);
            else choose(g, mx, my);
        }
        for (Renderable r : renderables) r.render(g, mx, my, partialTick);
        if (!picks) for (Hover h : hovers) if (h.at().contains(mx, my)) T.tooltip(g, font, h.lines().get().stream().filter(s -> !s.isEmpty()).toList(), mx, my, width, height);
    }

    private boolean focused(Skill s) {
        return choosing == null && !story && !speaks() && getFocused() instanceof FocusCard c && c.getY() == skill(skills().indexOf(s)).y();
    }

    /** Their face, what they are, what they do, what they are paid, and what they wear. */
    private void who(GuiGraphics g) {
        Tidepool.Rect r = who();
        g.fill(r.x(), r.y(), r.right(), r.bottom(), PartyKit.BRASS);
        g.fill(r.x() + 1, r.y() + 1, r.right() - 1, r.bottom() - 1, PartyKit.NAVY);
        Tidepool.Rect face = new Tidepool.Rect(r.x() + 4, r.y() + 4, r.w() - 8, 58);
        g.fill(face.x(), face.y(), face.right(), face.bottom(), PartyKit.CREAM);
        if (view.body().isPresent()) TroopLooks.portrait(g, view.body().get(), null, view.colour(), face.x(), face.y(), face.w(), face.h());
        int y = face.bottom() + 5, x = r.x() + 5, w = r.w() - 10;
        g.drawString(font, Tidepool.fit(font, Tidepool.tr(view.kin() ? "hero.kin" : "hero.companion"), w), x, y, 0xFFFFE7A3, false);
        String task = view.task().equals("hurt") ? Tidepool.tr("hero.task.hurt", view.hours()) : view.place().isEmpty() ? Tidepool.tr("hero.task." + view.task()) : Tidepool.tr("hero.task." + view.task() + ".at", view.place());
        g.drawString(font, Tidepool.fit(font, task, w), x, y + 11, 0xFFD5DDEA, false);
        hovers.add(new Hover(new Tidepool.Rect(r.x(), face.bottom(), r.w(), 27), () -> List.of(task, Tidepool.tr("hero.task." + view.task() + ".more"))));
        int ox = r.x() + (r.w() - 4 * 20 + 2) / 2, oy = r.bottom() - 22;
        for (int i = 0; i < view.outfit().size(); i++) {
            ItemStack s = view.outfit().get(i);
            Tidepool.Rect slot = new Tidepool.Rect(ox + i * 20, oy, 18, 18);
            g.fill(slot.x(), slot.y(), slot.right(), slot.bottom(), 0xFF1D3355);
            if (!s.isEmpty()) g.renderItem(s, slot.x() + 1, slot.y() + 1);
            hovers.add(new Hover(slot, () -> List.of(s.isEmpty() ? Tidepool.tr("hero.outfit.none") : s.getHoverName().getString(), s.isEmpty() ? Tidepool.tr("hero.outfit.how") : "")));
        }
        if (!view.heart().temper().isEmpty()) {
            int level = heart().level(), fy = y + (view.pay() > 0 ? 33 : 22);
            String temper = Tidepool.tr("hero.temper." + view.heart().temper()), feels = Tidepool.tr("hero.feels." + HeroHeart.word(level));
            g.drawString(font, Tidepool.fit(font, temper, w), x, fy, 0xFFD5DDEA, false);
            g.drawString(font, Tidepool.fit(font, feels, w), x, fy + 11, level > 0 ? 0xFF9BE08A : level < 0 ? 0xFFFF9C8A : 0xFFD5DDEA, false);
            hovers.add(new Hover(new Tidepool.Rect(r.x(), fy - 1, r.w(), 21), () -> List.of(temper, Tidepool.tr("hero.temper." + view.heart().temper() + ".cares"), Tidepool.tr("hero.feels." + HeroHeart.word(level) + ".more" + (level == -2 && view.pay() == 0 ? ".kin" : "")))));
        }
        if (view.pay() > 0) {
            String pay = Tidepool.tr("hero.pay", Tidepool.number(view.pay()));
            g.drawString(font, Tidepool.fit(font, pay, w), x, y + 22, 0xFFD5DDEA, false);
            hovers.add(new Hover(new Tidepool.Rect(r.x(), y + 21, r.w(), 10), () -> List.of(pay, Tidepool.tr("hero.pay.more", Tidepool.number(view.pay()), HeroRules.PATIENCE))));
        }
    }

    private void skill(GuiGraphics g, Skill s, boolean lit) {
        Tidepool.Rect r = skill(skills().indexOf(s));
        int level = level(s), open = open(s);
        if (lit && open > 0) T.cardSelected(g, r.x(), r.y(), r.w(), r.h());
        else T.card(g, r.x(), r.y(), r.w(), r.h());
        if (open > 0) g.fill(r.x() + 2, r.y() + 2, r.right() - 2, r.bottom() - 2, lit ? 0xFFFFDF8E : PartyKit.BRASS);
        g.drawString(font, Tidepool.fit(font, name(s), 78), r.x() + 5, r.y() + 3, T.cardHead(), false);
        Tidepool.right(g, font, String.valueOf(level), r.x() + 102, r.y() + 3, T.text(), false);
        int right = r.right() - 5;
        if (open > 0) {
            String say = Tidepool.tr("hero.choose");
            Tidepool.right(g, font, say, right, r.y() + 3, T.cardHead(), false);
            right -= font.width(say) + 5;
        } else for (int at : levels(s).reversed()) {
            PartyKit.pip(g, right - 2, r.y() + 7, had(s, at) != null ? PartyKit.BRASS : 0xFFCBB98F);
            right -= 7;
        }
        double next = level >= Skill.TOP ? 1 : Math.max(0, view.knows().value(s) - level);
        if (right - r.x() - 110 > 8) T.bar(g, r.x() + 107, r.y() + 4, right - r.x() - 110, next, PartyKit.ADDED);
        hovers.add(new Hover(r, () -> about(s, level)));
    }

    private List<String> about(Skill s, int level) {
        List<String> out = new ArrayList<>(List.of(name(s) + " " + level, Tidepool.tr("hero.skill." + s.id() + ".grows"), Tidepool.tr("hero.skill." + s.id() + ".gives", amount(s, level))));
        if (level < Skill.TOP) out.add("\u00a77" + SkillScreen.learns(view.knows().growth(), s, level));
        if (s == Skill.SCOUTING) view.body().ifPresent(b -> out.addAll(SkillScreen.senses(b, level)));
        for (int at : levels(s)) {
            Talent k = had(s, at);
            out.add(k != null ? "\u00a7a" + name(k) + (k.technique() ? " (" + kind(k) + ")" : ": " + does(k)) : "\u00a77" + Tidepool.tr(Talent.techniques(s) ? "hero.technique.at" : "hero.talent.at", at));
        }
        return out;
    }

    /** What a skill gives now, as the player reads it: a count, or hundredths. */
    static String amount(Skill s, int level) {
        java.util.function.ToDoubleFunction<Skill> of = x -> x == s ? level : 0;
        return switch (s) {
            case TACTICS -> SkillScreen.percent(HeroRules.points(of, Boon.BLOWS));
            case LOOTING -> SkillScreen.percent(HeroRules.points(of, Boon.LOOT));
            case BEFRIENDING -> SkillScreen.percent(HeroRules.points(of, Boon.STANDING));
            case BUILDING -> SkillScreen.percent(dev.primordia.core.skill.SkillRules.town(level));
            case LEADING -> String.valueOf((int) HeroRules.points(of, Boon.TROOPS));
            case TRADING -> Math.round(100 * (1 - TradeRank.cut(1, level))) + "%";
            case PROVIDING -> String.format(java.util.Locale.ROOT, "%.1f", HeroRules.points(of, Boon.LOYALTY));
            case HEALING -> Math.round(100 * HeroRules.points(of, Boon.MEND)) + "%";
            case SCOUTING -> String.valueOf((int) ScoutRules.further(level));
            default -> Math.round(100 * HeroRules.points(of, Boon.DAMAGE)) + "%";
        };
    }

    /** The pop-up: two talents of which one can be had, or the last one. */
    private void choose(GuiGraphics g, int mx, int my) {
        Tidepool.Rect p = popup();
        T.panel(g, p);
        Tidepool.centred(g, font, Tidepool.fit(font, Tidepool.tr(Talent.offers(choosing, choosingAt, true).size() > 1 ? "hero.pick" : choosingAt < Talent.LEVELS.getLast() ? "hero.pick.only" : Talent.techniques(choosing) ? "hero.pick.last.technique" : "hero.pick.last", name(choosing), choosingAt), p.w() - 16), p.cx(), p.y() + 8, T.head(), false);
        List<Talent> two = Talent.offers(choosing, choosingAt, true);
        for (int i = 0; i < two.size(); i++) {
            Tidepool.Rect r = talent(i);
            int at = i;
            boolean lit = r.contains(mx, my) || getFocused() instanceof FocusCard c && c.getX() == talent(at).x();
            if (lit) T.cardSelected(g, r.x(), r.y(), r.w(), r.h());
            else T.card(g, r.x(), r.y(), r.w(), r.h());
            g.drawString(font, Tidepool.fit(font, name(two.get(i)), r.w() - 12), r.x() + 6, r.y() + 6, T.cardHead(), false);
            boolean technique = two.get(i).technique();
            if (technique) g.drawString(font, kind(two.get(i)), r.x() + 6, r.y() + 17, T.cardHead(), false);
            NestFrame.wrapped(g, font, does(two.get(i)), r.x() + 6, r.y() + (technique ? 28 : 18), r.w() - 12, T.text());
        }
    }

    private HeroHeart heart() {
        return new HeroHeart(null, view.heart().feels(), java.util.Optional.empty(), HeroHeart.NEVER, HeroHeart.NEVER, HeroHeart.NEVER, HeroHeart.NEVER, false, true);
    }

    /** The pop-up with what they have to say about a deed of the town. */
    private void says(GuiGraphics g) {
        Tidepool.Rect p = popup();
        T.panel(g, p);
        Tidepool.centred(g, font, Tidepool.fit(font, Tidepool.tr("hero.says.title", view.name()), p.w() - 16), p.cx(), p.y() + 8, T.head(), false);
        int y = NestFrame.wrapped(g, font, Component.translatable("primordia.msg.civ.heroes.says." + view.heart().says()).getString(), p.x() + 10, p.y() + 24, p.w() - 20, T.text());
        NestFrame.wrapped(g, font, Tidepool.tr(view.heart().believes() ? "hero.says.how" : "hero.says.doubts"), p.x() + 10, y + 4, p.w() - 20, T.cardHead());
    }

    /** The pop-up with their deeds, each with its day: the same story their page as one of the kin told. */
    private void story(GuiGraphics g) {
        Tidepool.Rect p = popup();
        T.panel(g, p);
        Tidepool.centred(g, font, Tidepool.fit(font, Tidepool.tr("hero.story.of", view.name()), p.w() - 16), p.cx(), p.y() + 8, T.head(), false);
        int days = 0, y = p.y() + 28;
        for (KinStory.Deed d : view.story()) days = Math.max(days, font.width(day(d)) + 8);
        for (KinStory.Deed d : view.story()) {
            g.drawString(font, day(d), p.x() + 10, y, T.cardHead(), false);
            g.drawString(font, Tidepool.fit(font, KinScreen.told(d), p.w() - 20 - days), p.x() + 10 + days, y, T.text(), false);
            y += 15;
        }
    }

    private static String day(KinStory.Deed d) {
        return Tidepool.tr("kin_page.day", d.day());
    }

    // ---- for pictures ------------------------------------------------------------------------------------------------

    /** Opens it over what is open now, with this in it, and with the choice of a skill's talent if one is given. */
    static void forShots(HeroPayload msg, @Nullable Skill choose) {
        Minecraft mc = Minecraft.getInstance();
        HeroScreen s = new HeroScreen(msg, mc.screen instanceof HeroScreen h ? h.under : mc.screen);
        s.choosing = choose;
        s.choosingAt = choose == null ? 0 : s.open(choose);
        mc.setScreen(s);
    }

    /** The same with their story open. */
    static void forShotsStory(HeroPayload msg) {
        forShots(msg, null);
        if (Minecraft.getInstance().screen instanceof HeroScreen s) s.tell(true);
    }
}
