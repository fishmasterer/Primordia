package dev.primordia.neoforge.client;

import dev.primordia.core.genome.Genome;
import dev.primordia.core.sense.Sense;
import dev.primordia.core.sense.Senses;
import dev.primordia.core.skill.Boon;
import dev.primordia.core.civ.hero.HeroRules;
import dev.primordia.core.civ.rival.TradeRank;
import dev.primordia.core.diorama.Daylight;
import dev.primordia.core.diorama.Setting;
import dev.primordia.core.look.FaceInput;
import dev.primordia.core.skill.Bearing;
import dev.primordia.core.skill.Growth;
import dev.primordia.core.skill.ScoutRules;
import dev.primordia.core.skill.Sheet;
import dev.primordia.core.skill.Skill;
import dev.primordia.core.skill.Skill.Attribute;
import dev.primordia.core.skill.SkillRules;
import dev.primordia.core.skill.Talent;
import dev.primordia.core.skill.TalentRules;
import dev.primordia.core.stage.Stage;
import dev.primordia.neoforge.client.editor.EditorStage;
import dev.primordia.neoforge.client.ui.Fine;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.data.PartDataLoader;
import dev.primordia.neoforge.network.HeroActionPayload;
import dev.primordia.neoforge.network.SkillPagePayload;
import dev.primordia.neoforge.network.SkillPagePayload.Person;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.world.level.LightLayer;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * What a player and their heroes have learnt (docs/skills.md, "The page"): the creature stands where its stage is at home, the skills of its
 * body are tied to the parts they use, and the others hang as cords from the bones of what they come from, with a bead for every 25 points. A skill's talents have a view of their own: one cord, with the two of each level to its sides.
 */
public final class SkillScreen extends Screen {
    private static final int WHITE = 0xFFFFFAEA, SOFT = 0xFFCDBF9F, GOLD = 0xFFF0C766, DIM = 0xFF9A8B6E;
    private static final int EDGE_DARK = 0xFF1A110B, CORD = 0xFF8F6A42, CORD_DIM = 0xFF5A4A34, BONE = 0xFFE9DFC4, BONE_LOW = 0xFFA8987A;
    /** Points to a bead. */
    private static final int BEAD = 25;
    /** What a point costs in room under a cord: its name, its number and its focus. */
    private static final int UNDER = 44;
    /** What the page needs to be as it is meant, in its own units; a smaller window has the short one. */
    private static final int LEAST_W = 700, LEAST_H = 400;
    private static final List<Attribute> LEFT = List.of(Attribute.CUNNING, Attribute.TOUGHNESS), RIGHT = List.of(Attribute.CHARM, Attribute.WITS);
    private static final float SIDE = 250;

    private SkillPagePayload page;
    private int who;
    @Nullable private Skill chosen;
    /** The attribute the page tells about instead, after its bone was pressed. */
    @Nullable private Attribute bone;
    private final JournalScene scene = new JournalScene();
    /** GUI pixels to a unit, and the window in units. */
    private double unit = 1, w, h;
    private final List<Place> places = new ArrayList<>();
    private final List<Bone> bones = new ArrayList<>();
    private Press focus, point, byHand, talents, take;
    /** Whether the chosen skill's talents are shown instead of all skills, and the one of them that is told about. */
    private boolean tree;
    @Nullable private Talent looked;

    /** Where a skill is drawn: the box that can be clicked. */
    private record Place(Skill skill, double x, double y, double w, double h) {}

    /** Where an attribute's bone, or in a small window its name, is drawn. */
    private record Bone(Attribute attribute, double x, double y, double w, double h) {}

    private SkillScreen(SkillPagePayload page) {
        super(Component.translatable("primordia.ui.skills.title"));
        this.page = page;
    }

    /** Asks the server for the page; it opens when it comes. */
    static void ask() { PacketDistributor.sendToServer(new HeroActionPayload(HeroActionPayload.Action.SKILLS, HeroActionPayload.NOBODY, "")); }

    static void got(SkillPagePayload msg) {
        Minecraft mc = Minecraft.getInstance();
        if (msg.people().isEmpty()) return;
        if (mc.screen instanceof SkillScreen s) {
            s.page = msg;
            s.who = Math.min(s.who, msg.people().size() - 1);
            s.rebuildWidgets();
        } else if (mc.screen == null) mc.setScreen(new SkillScreen(msg));
    }

    /** What the player has learnt changes while they look at it. */
    private Sheet sheet() { return who == 0 && !devSheet ? ClientSkills.sheet() : person().sheet(); }

    /** For {@link SkillShots}: the player's own sheet is the one it was opened with. */
    private boolean devSheet;

    static SkillScreen dev(SkillPagePayload page, int who, @Nullable Skill chosen) {
        SkillScreen s = new SkillScreen(page);
        s.devSheet = true;
        s.who = who;
        s.chosen = chosen;
        return s;
    }

    void dev(Attribute a) { bone = a; }

    /** Shows the talents of the chosen skill. */
    void devTalents() {
        tree = true;
        looked = first();
        rebuildWidgets();
    }

    private Person person() { return page.people().get(who); }

    private Growth growth() { return sheet().growth(); }

    /** Whether the points are the player's to place: their own, and those of a hero they said so of. */
    private boolean places() { return you() || growth().byHand(); }

    private boolean canAdd(Attribute a) { return places() && growth().spareAttributes() > 0 && growth().attribute(a) < Growth.MOST; }

    private boolean canAdd(Skill s) { return places() && growth().spareFocus() > 0 && growth().focus(s) < Growth.MOST_FOCUS; }

    private void send(HeroActionPayload.Action what, String on) { PacketDistributor.sendToServer(new HeroActionPayload(what, person().id(), on)); }

    private boolean you() { return who == 0; }

    /** From a skill's talents back to all skills, and from there back to the game. */
    @Override
    public void onClose() {
        if (tree) show(false);
        else super.onClose();
    }

    @Override
    public boolean isPauseScreen() { return false; }

    @Override
    public void removed() {
        scene.close();
        super.removed();
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (super.keyPressed(key, scan, mods)) return true;
        if (!PlayerFormClient.SKILLS.matches(key, scan) && !minecraft.options.keyInventory.matches(key, scan)) return false;
        super.onClose();
        return true;
    }

    // ---- talents -----------------------------------------------------------------------------------------------------

    /** Whether a skill has talents for this person at all. */
    private boolean has(Skill s) { return Talent.LEVELS.stream().anyMatch(at -> !Talent.offers(s, at, !you()).isEmpty()); }

    /** Whether a level of a skill has a talent waiting to be chosen. */
    private boolean waits(Skill s, int at) { return has(s) && sheet().level(s) >= at && !Talent.offers(s, at, !you()).isEmpty() && !took(s, at); }

    private boolean waits(Skill s) { return Talent.LEVELS.stream().anyMatch(at -> waits(s, at)); }

    private boolean took(Skill s, int at) { return TalentRules.chosen(s, at, !you(), sheet().talents()); }

    /** What the talents view tells about at first: what waits, else what was chosen last, else what comes first. */
    private Talent first() {
        List<Talent> all = Talent.LEVELS.stream().flatMap(at -> Talent.offers(chosen, at, !you()).stream()).toList();
        return all.stream().filter(t -> waits(chosen, t.at)).findFirst().or(() -> all.stream().filter(sheet().talents()::contains).reduce((a, b) -> b)).orElse(all.getFirst());
    }

    private void show(boolean talents) {
        tree = talents;
        if (talents) looked = first();
        rebuildWidgets();
    }

    /** Where the cord of a skill's talents hangs, and how far down it a level is. */
    private double middle() { return Math.round(w * (small() ? 0.66 : 0.74)); }

    private double down(int points) { return Math.round((small() ? 12 : 50) + points / 300.0 * (h - (small() ? 100 : 150))); }

    /** Where a talent's name stands: the first of two at the left, the other at the right, and the last one on the cord. */
    private Place tag(Talent t) {
        List<Talent> row = Talent.offers(chosen, t.at, !you());
        double wide = font.width(HeroScreen.name(t)) + 16, y = down(t.at) - 7;
        return new Place(chosen, row.size() == 1 ? middle() - Math.round(wide / 2) : t == row.getFirst() ? middle() - 26 - wide : middle() + 26, y, wide, 17);
    }

    private static String take(Talent t) { return Tidepool.tr("skills.take", HeroScreen.name(t)); }

    private double wide(Talent t) { return Math.max(92, font.width(take(t)) + 14); }

    private void talents(Fine f) {
        Skill s = chosen;
        int level = sheet().level(s), limit = growth().limit(s);
        double x = middle();
        f.fade(w * 0.45, 0, w * 1.1, h, 0xC0100B08, true);
        f.say(Tidepool.title(name(s)), 9, 9, WHITE, 0);
        f.say(Component.literal(Tidepool.tr("skills.of", person().name(), level, Skill.TOP)), 9, 23, SOFT, 0);
        if (!small()) {
            bone(f, x - 66, 14, 132, s.attribute);
            f.say(Component.literal(Tidepool.tr(you() ? "skills.talents.you" : "skills.talents.them")), x - 34, 38, SOFT, 1);
            f.say(Component.literal(Tidepool.tr("skills.talents.people")), x + 34, 38, SOFT, 0);
        }
        double top = small() ? 8 : 28;
        f.box(x - 1, top, 3, down(300) - top, CORD);
        f.box(x + 2, top, 1, down(300) - top, EDGE_DARK);
        for (int i = 12; i <= level; i += 12) {
            int at = i;
            if (Talent.LEVELS.stream().allMatch(l -> Math.abs(l - at) > (small() ? 13 : 8)) && down(i) > top + 6) bead(f, x, down(i) - 2, colour(s.attribute), Bead.PLAIN);
        }
        if (limit < Skill.TOP) {
            knot(f, x, down(limit) + 3);
            if (!small()) f.say(Component.literal(Tidepool.tr("skills.talents.knot", limit)), x + 10, down(limit) + (Talent.LEVELS.stream().anyMatch(l -> Math.abs(l - limit) < 18) ? 12 : 1), SOFT, 0);
        }
        for (int at : Talent.LEVELS) {
            List<Talent> row = Talent.offers(s, at, !you());
            boolean waits = waits(s, at), took = took(s, at);
            for (Talent t : row) {
                Place p = tag(t);
                boolean on = sheet().talents().contains(t), dim = took && !on, look = t == looked;
                if (row.size() > 1) f.box(p.x < x ? p.x + p.w : x + 3, p.y + 8, 24, 1, dim ? CORD_DIM : CORD);
                f.box(p.x, p.y, p.w, p.h, 0xC8140D0B);
                outline(f, p.x, p.y, p.w, p.h, look || waits ? GOLD : on ? BONE : CORD_DIM);
                if (look && waits) {
                    f.box(p.x + 1, p.y + 1, p.w - 2, p.h - 2, GOLD);
                    f.ink(Component.literal(HeroScreen.name(t)), p.x + p.w / 2, p.y + 5, 0.5);
                } else f.say(Component.literal(HeroScreen.name(t)), p.x + p.w / 2, p.y + 5, waits ? GOLD : on ? WHITE : dim ? 0xFF857659 : SOFT, 0.5);
            }
            if (row.size() > 1) {
                bead(f, x, down(at) - 2, 0xFF5A4A34, took ? Bead.CARVED : waits ? Bead.WAITS : Bead.PLAIN);
                f.say(Component.literal(String.valueOf(at)), x - 10, down(at) + (small() ? 5 : 11), SOFT, 1);
            } else if (!row.isEmpty()) f.say(Component.literal(String.valueOf(at)), tag(row.getFirst()).x - 6, down(at) - 2, SOFT, 1);
        }
        about(f, looked);
    }

    private void about(Fine f, Talent t) {
        List<String> lines = new ArrayList<>(List.of(HeroScreen.does(t) + "."));
        String one = Talent.offers(chosen, t.at, !you()).size() > 1 ? "skills.talents.one" : t.at < Talent.LEVELS.getLast() ? "skills.techniques.only" : word(chosen, ".last");
        if (t.technique() && !small()) lines.add(Tidepool.tr("technique." + t.kind.id() + ".does"));
        if (!t.technique() || !small()) Talent.offers(chosen, t.at, !you()).stream().filter(o -> o != t).forEach(o -> lines.add(Tidepool.tr("skills.talents.other", HeroScreen.name(o), HeroScreen.does(o))));
        lines.add(sheet().talents().contains(t) ? Tidepool.tr("skills.talents.yours") : took(chosen, t.at) ? Tidepool.tr("skills.talents.passed")
                : waits(chosen, t.at) ? Tidepool.tr(one) : Tidepool.tr("skills.talents.at", name(chosen), t.at));
        Component title = Tidepool.title(HeroScreen.name(t));
        double y = tell(f, title, lines);
        if (t.technique()) f.say(Component.literal(HeroScreen.kind(t)), 9 + font.width(title) + 10, y - 15, SOFT, 0);
    }

    /** The key of a word about what a skill offers, which are talents or techniques. */
    private static String word(Skill s, String of) { return (Talent.techniques(s) ? "skills.techniques" : "skills.talents") + of; }

    // ---- laying it out -----------------------------------------------------------------------------------------------

    private boolean small() { return w < LEAST_W || h < LEAST_H; }

    @Override
    protected void init() {
        font = Tidepool.font();
        var window = minecraft.getWindow();
        int dots = Math.max(2, (int) Math.min(window.getWidth() / 760.0, window.getHeight() / 430.0));
        unit = dots / window.getGuiScale();
        w = width / unit;
        h = height / unit;
        places.clear();
        bones.clear();
        if (!tree) lay();
        if (chosen == null || !person().open().contains(chosen)) chosen = person().open().stream().max(java.util.Comparator.comparingDouble(s -> sheet().value(s))).orElse(null);
        if (page.people().size() > 1) {
            double x = 9;
            for (int i = 0; i < page.people().size(); i++) {
                int at = i;
                String name = name(i);
                addRenderableWidget(new Press(name, x - 3, 6, font.width(name) + 6, 15, () -> {
                    who = at;
                    rebuildWidgets();
                }));
                x += font.width(name) + 13;
            }
        }
        if (tree && (chosen == null || !has(chosen))) tree = false;
        if (tree) {
            clearWidgets();
            for (int at : Talent.LEVELS) for (Talent t : Talent.offers(chosen, at, !you())) {
                Place p = tag(t);
                addRenderableWidget(new Press(HeroScreen.name(t), p.x, p.y, p.w, p.h, () -> {
                    looked = t;
                    rebuildWidgets();
                }));
            }
            take = addRenderableWidget(new Press(take(looked), w - 9 - wide(looked), h - 34, wide(looked), 15, () -> send(HeroActionPayload.Action.TALENT, looked.id())));
            take.visible = waits(chosen, looked.at);
            talents = addRenderableWidget(new Press(Tidepool.tr("skills.back"), w - 9 - (take.visible && !small() ? wide(looked) + 8 : 0) - 60, h - (take.visible && small() ? 53 : 34), 60, 15, () -> show(false)));
            return;
        }
        for (Place p : places) addRenderableWidget(new Press(name(p.skill), p.x, p.y, p.w, p.h, () -> {
            chosen = p.skill;
            bone = null;
        }));
        if (bone != null && bones.stream().noneMatch(b -> b.attribute == bone)) bone = null;
        for (Bone b : bones) addRenderableWidget(new Press(name(b.attribute), b.x, b.y, b.w, b.h, () -> bone = b.attribute));
        focus = addRenderableWidget(new Press(Tidepool.tr("skills.add.focus"), w - 101, h - 34, 92, 15, () -> { if (chosen != null) send(HeroActionPayload.Action.FOCUS, chosen.id()); }));
        point = addRenderableWidget(new Press(Tidepool.tr("skills.add.point"), w - 101, h - 34, 92, 15, () -> { if (bone != null) send(HeroActionPayload.Action.ATTRIBUTE, bone.id()); }));
        talents = addRenderableWidget(new Press(Tidepool.tr("skills.talents"), w - 201, h - 34, 92, 15, () -> show(true)));
        String whose = whose();
        byHand = addRenderableWidget(new Press(whose, w - 12 - font.width(whose), h - 53, font.width(whose) + 6, 13, () -> send(HeroActionPayload.Action.POINTS, "")));
    }

    private String name(int i) { return i == 0 ? Tidepool.tr("skills.you") : page.people().get(i).name(); }

    /** Who places a hero's points, which a press turns round. */
    private String whose() { return Tidepool.tr(growth().byHand() ? "skills.points.you" : "skills.points.they"); }

    private static String name(Skill s) { return Tidepool.tr("skill." + s.id()); }

    private static String name(Attribute a) { return Tidepool.tr("attribute." + a.id()); }

    private List<Skill> open(Attribute a) { return Arrays.stream(Skill.values()).filter(s -> s.attribute == a && s != Skill.RUNNING && person().open().contains(s)).toList(); }

    private double pitch() { return Math.max(150, Math.min(190, (h - 144) / 2)); }

    private double step() { return Math.max(3, Math.min(7.5, (pitch() - 53 - UNDER) / 12.4)); }

    private static double wide(int skills) { return skills == 1 ? 120 : 184; }

    private void lay() {
        places.clear();
        bones.clear();
        if (small()) {
            int i = 0;
            for (Attribute a : Attribute.values()) {
                List<Skill> of = Arrays.stream(Skill.values()).filter(s -> s.attribute == a && person().open().contains(s)).toList();
                if (of.isEmpty()) continue;
                double x = 8 + i % 3 * (w - 16) / 3, y = 40 + i / 3 * 56;
                for (int k = 0; k < of.size(); k++) places.add(new Place(of.get(k), x, y + 14 + k * 12, (w - 16) / 3 - 8, 12));
                bones.add(new Bone(a, x, y, (w - 16) / 3 - 8, 13));
                i++;
            }
            return;
        }
        for (boolean right : new boolean[]{false, true}) {
            double y = 64;
            for (Attribute a : right ? RIGHT : LEFT) {
                List<Skill> of = open(a);
                if (of.isEmpty()) continue;
                double all = wide(of.size()), x = right ? w - 12 - all : 12, each = all / of.size();
                for (int k = 0; k < of.size(); k++) places.add(new Place(of.get(k), x + each * (k + 0.5) - 30, y + 13, 60, step() * 12.4 - 2 + UNDER));
                bones.add(new Bone(a, x, y - 1, all, 15));
                y += pitch();
            }
        }
        double cx = w / 2, from = Math.max(204, cx - 179), to = Math.min(w - 204 - 96, cx + 129);
        for (Skill s : Skill.FIGHTING) if (person().open().contains(s)) places.add(new Place(s, s == Skill.TAIL ? from : s == Skill.CLAWS ? to : cx - 48, 63, 96, 42));
        if (places.stream().anyMatch(q -> q.skill.fights())) bones.add(new Bone(Attribute.STRENGTH, cx - 66, 33, 132, 15));
        if (person().open().contains(Skill.RUNNING)) places.add(new Place(Skill.RUNNING, cx - 48, h - 139, 96, 42));
    }

    /** Something to press, which the page itself draws. It takes the keyboard's focus and is read out. */
    private final class Press extends Button {
        Press(String text, double x, double y, double wide, double high, Runnable run) {
            super((int) Math.floor(x * unit), (int) Math.floor(y * unit), (int) Math.ceil(wide * unit), (int) Math.ceil(high * unit), Component.literal(text), b -> run.run(), DEFAULT_NARRATION);
        }

        @Override
        protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float pt) {
            if (isFocused()) g.renderOutline(getX(), getY(), getWidth(), getHeight(), 0x90FFFAEA);
        }

        @Override
        public void playDownSound(SoundManager sounds) { Tidepool.click(); }
    }

    // ---- drawing -----------------------------------------------------------------------------------------------------

    @Override
    public void renderBackground(GuiGraphics g, int mx, int my, float pt) {}

    /** Where the creature stands: its Nest, its tribe's camp or its town's square, always at the end of the day. */
    private JournalScene.Place place() {
        boolean afloat = minecraft.player.isUnderWater();
        int stage = Stage.order(page.stage());
        EditorStage.Scene at = afloat ? EditorStage.Scene.WIDE : stage >= Stage.order(Stage.CIVILIZATION) ? EditorStage.Scene.TOWN : stage >= Stage.order(Stage.TRIBE) ? EditorStage.Scene.CAMP : EditorStage.Scene.NEST;
        boolean under = !afloat && minecraft.level.getBrightness(LightLayer.SKY, minecraft.player.blockPosition()) == 0;
        return new JournalScene.Place(under ? Setting.PLAINS : null, afloat, Daylight.DUSK, at, false);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float pt) {
        double mx = mouseX / unit, my = mouseY / unit, tall = tree ? height * (small() ? 0.6 : 0.85) : small() ? height * 0.6 : Math.min((w - 408) * 0.78 * unit, height * 0.72);
        Person p = person();
        float yaw = SIDE + (float) Math.sin(net.minecraft.Util.getMillis() / 2600.0) * 2;
        var face = new FaceInput(Math.max(-0.6, Math.min(0.6, (mouseX - width / 2.0) / (width / 2.0))), 0, p.body().name().hashCode(), false, false);
        scene.draw(g, width, height, place(), new JournalScene.Who(p.body(), false, ""), width * (tree ? small() ? 0.2 : 0.3 : 0.5), height * (small() || tree ? 0.8 : 0.67), tall, yaw, face);
        Skill over = places.stream().filter(q -> mx >= q.x && mx < q.x + q.w && my >= q.y && my < q.y + q.h).map(Place::skill).findFirst().orElse(chosen);
        if (!tree) buttons();
        try (Fine f = Fine.open(g, unit)) {
            if (tree) {
                f.shade(0, h - 110, w, 110, 0xD0100B08, true);
                talents(f);
                button(f, talents, Tidepool.tr("skills.back"), false);
                if (take.visible) button(f, take, take(looked), true);
                for (var r : renderables) r.render(g, mouseX, mouseY, pt);
                return;
            }
            shades(f);
            people(f);
            if (small()) rows(f, over);
            else {
                cords(f, over);
                ties(f, over);
            }
            if (bone != null && over == chosen) about(f, bone);
            else if (over != null) about(f, over);
            buttons(f);
        }
        for (var r : renderables) r.render(g, mouseX, mouseY, pt);
    }

    /** Which of the buttons there are now, and where. */
    private void buttons() {
        focus.visible = bone == null && chosen != null && canAdd(chosen);
        point.visible = bone != null && canAdd(bone);
        byHand.visible = !you();
        talents.visible = bone == null && chosen != null && has(chosen);
        // Side by side, or one over the other where the words need the room.
        talents.setX((int) Math.floor((w - (focus.visible && !small() ? 201 : 101)) * unit));
        talents.setY((int) Math.floor((h - (focus.visible && small() ? 53 : 34)) * unit));
        byHand.setY((int) Math.floor((h - (small() && focus.visible && talents.visible ? 72 : 53)) * unit));
    }

    private void shades(Fine f) {
        if (small()) f.box(0, 0, w, h, 0xA0120B08);
        else {
            f.fade(-w * 0.3, 0, w * 0.6, h, 0xB0100B08, true);
            f.fade(w * 0.7, 0, w * 0.6, h, 0xB0100B08, true);
        }
        f.shade(0, h - 110, w, 110, 0xD0100B08, true);
    }

    private void people(Fine f) {
        double y = 9;
        if (page.people().size() > 1) {
            double x = 9;
            for (int i = 0; i < page.people().size(); i++) {
                String n = name(i);
                f.say(Component.literal(n), x, 9, i == who ? WHITE : SOFT, 0);
                if (i == who) f.rule(x, 18, font.width(n));
                x += font.width(n) + 13;
            }
            y = 26;
        }
        if (!small() || page.people().size() == 1) f.say(Tidepool.title(Tidepool.fitTitle(font, person().name(), 180)), 9, y, WHITE, 0);
        Growth g = growth();
        String level = Tidepool.tr("skills.level", g.level());
        double under = small() && page.people().size() > 1 ? 24 : y + 14;
        f.say(Component.literal(level), 9, under, SOFT, 0);
        if (g.level() < Growth.TOP) f.bar(3, 9 + font.width(level) + 7, under + 2, 40, Fine.GOLD, g.next());
        if (!places() || g.spareFocus() == 0 && g.spareAttributes() == 0) return;
        List<String> spare = new ArrayList<>();
        if (g.spareFocus() > 0) spare.add(Tidepool.tr("skills.place.focus", g.spareFocus()));
        if (g.spareAttributes() > 0) spare.add(Tidepool.tr(g.spareAttributes() == 1 ? "skills.place.attribute" : "skills.place.attributes", g.spareAttributes()));
        f.say(Component.literal(Tidepool.tr("skills.place")), w - 9, 9, SOFT, 1);
        f.say(Component.literal(String.join(", ", spare)), w - 9, 20, GOLD, 1);
    }

    /** One plate of bone, or of gold for what waits. */
    private void button(Fine f, Press b, String text, boolean gold) {
        double x = Math.round(b.getX() / unit), y = Math.round(b.getY() / unit), wide = Math.round(b.getWidth() / unit);
        f.box(x - 1, y - 1, wide + 2, 17, EDGE_DARK);
        f.box(x, y, wide, 15, gold != b.isHovered() ? GOLD : BONE);
        f.box(x, y + 13, wide, 2, gold ? 0xFFB98A35 : BONE_LOW);
        f.ink(Component.literal(text), x + wide / 2, y + 3, 0.5);
    }

    /** The buttons at the bottom right, where there is something to do with them. */
    private void buttons(Fine f) {
        if (focus.visible) button(f, focus, Tidepool.tr("skills.add.focus"), false);
        if (point.visible) button(f, point, Tidepool.tr("skills.add.point"), false);
        if (talents.visible) button(f, talents, Tidepool.tr(word(chosen, waits(chosen) ? ".choose" : "")), waits(chosen));
        if (byHand.visible) f.say(Component.literal(whose()), w - 9, Math.round(byHand.getY() / unit) + 3, byHand.isHovered() ? GOLD : SOFT, 1);
    }

    // ---- the cords ---------------------------------------------------------------------------------------------------

    private void cords(Fine f, @Nullable Skill lit) {
        for (boolean right : new boolean[]{false, true}) {
            double y = 64;
            for (Attribute a : right ? RIGHT : LEFT) {
                List<Skill> of = open(a);
                if (of.isEmpty()) continue;
                double all = wide(of.size()), x = right ? w - 12 - all : 12, each = all / of.size(), foot = y + 11 + step() * 12.4;
                for (int i = 0; i < of.size(); i++) {
                    Skill s = of.get(i);
                    double cx = Math.round(x + each * (i + 0.5));
                    if (s == lit) f.box(cx - 30, y + 13, 60, foot + UNDER - y - 13, 0x80140D0B);
                    if (s == chosen && bone == null) outline(f, cx - 30, y + 13, 60, foot + UNDER - y - 13);
                    cord(f, cx, y + 11, s, growth().limit(s), i % 2 == 0 ? 1 : -1);
                    f.say(Component.literal(name(s)), cx, foot + 11, s == lit ? GOLD : WHITE, 0.5);
                    f.say(Component.literal(String.valueOf(sheet().level(s))), cx, foot + 22, WHITE, 0.5);
                    pips(f, cx, foot + 35, growth().focus(s));
                }
                bone(f, x, y, all, a);
                y += pitch();
            }
        }
    }

    private void cord(Fine f, double x, double y, Skill s, int limit, int sway) {
        double step = step();
        int level = sheet().level(s);
        for (double i = 0; i < 12.4; i += 0.5) {
            double at = hang(x, i, sway), top = Math.round(y + i * step), low = Math.round(y + (i + 0.5) * step);
            f.box(at - 1, top, 2, low - top, CORD);
            f.box(at + 1, top, 1, low - top, EDGE_DARK);
        }
        if (limit < Skill.TOP) knot(f, hang(x, limit / (double) BEAD + 0.25, sway), Math.round(y + (limit / (double) BEAD + 0.25) * step));
        for (int i = 1; i <= level / BEAD; i++) bead(f, hang(x, i - 0.7, sway), Math.round(y + (i - 0.7) * step), colour(s.attribute), at(s, i));
        double end = hang(x, 12.4, sway), low = Math.round(y + 12.4 * step);
        f.box(end - 2, low, 4, 2, CORD);
        f.box(end - 2, low + 2, 1, 5, CORD);
        f.box(end, low + 2, 1, 6, CORD);
        f.box(end + 2, low + 2, 1, 4, CORD);
    }

    private static double hang(double x, double at, int sway) { return x + Math.round(sway * Math.sin(at / 4) * 2.4); }

    /** Up to where a skill is learnt fast. */
    private static void knot(Fine f, double x, double y) {
        f.box(x - 4, y - 1, 8, 5, EDGE_DARK);
        f.box(x - 3, y, 6, 3, 0xFFD8B88A);
        f.box(x - 1, y, 1, 3, CORD);
    }

    /** The focus in a skill, out of five. */
    private static void pips(Fine f, double x, double y, int focus) {
        for (int i = 0; i < Growth.MOST_FOCUS; i++) {
            double at = Math.round(x) - 17 + i * 7;
            f.box(at, y - 1, 6, 6, EDGE_DARK);
            f.box(at + 1, y, 4, 4, i < focus ? GOLD : 0xFF6B5A42);
            if (i >= focus) f.box(at + 2, y + 1, 2, 2, 0xFF241A12);
        }
    }

    /** A plain bead; a carved one of bone where a talent was chosen; and one of gold that glows where one waits. */
    private enum Bead { PLAIN, CARVED, WAITS }

    /** What the bead of this place on a cord is, one for each 25 points. */
    private Bead at(Skill s, int bead) { return took(s, bead * BEAD) ? Bead.CARVED : waits(s, bead * BEAD) ? Bead.WAITS : Bead.PLAIN; }

    private static void bead(Fine f, double x, double y, int colour, Bead kind) {
        if (kind == Bead.WAITS) for (int r = 14; r >= 8; r -= 3) {
            f.box(x - r, y + 2.5 - r / 2.0, 2 * r, r, 0x30FFCD60);
            f.box(x - r / 2.0, y + 2.5 - r, r, 2 * r, 0x30FFCD60);
            f.box(x - r * 0.8, y + 2.5 - r * 0.8, r * 1.6, r * 1.6, 0x30FFCD60);
        }
        if (kind != Bead.PLAIN) {
            int bone = kind == Bead.WAITS ? GOLD : BONE;
            f.box(x - 6, y - 1, 12, 7, EDGE_DARK);
            f.box(x - 4, y - 2, 8, 9, EDGE_DARK);
            f.box(x - 5, y, 10, 5, bone);
            f.box(x - 3, y - 1, 6, 7, bone);
            f.box(x - 1, y + 1, 2, 3, 0xFF7A4A22);
            f.box(x - 3, y + 2, 6, 1, 0xFF7A4A22);
            return;
        }
        f.box(x - 5, y, 10, 5, EDGE_DARK);
        f.box(x - 4, y - 1, 8, 7, EDGE_DARK);
        f.box(x - 4, y, 8, 5, colour);
        f.box(x - 2, y + 1, 2, 1, mix(colour, 0xFFFFFF, 0.55));
        f.box(x - 4, y + 4, 8, 1, mix(colour, 0, 0.3));
    }

    private static int mix(int a, int b, double k) {
        int out = 0xFF;
        for (int s = 16; s >= 0; s -= 8) out = out << 8 | (int) ((a >> s & 255) * (1 - k) + (b >> s & 255) * k);
        return out;
    }

    private static int colour(Attribute a) {
        return switch (a) {
            case STRENGTH -> 0xFFC8503A;
            case TOUGHNESS -> 0xFFD99A3C;
            case CUNNING -> 0xFF2FA596;
            case CHARM -> 0xFFD9738C;
            case WITS -> 0xFF5E86D6;
        };
    }

    private void bone(Fine f, double x, double y, double wide, Attribute a) {
        f.box(x + 3, y, wide - 6, 14, EDGE_DARK);
        for (double q : new double[]{x - 1, x + wide - 6}) for (double t : new double[]{y - 1, y + 7}) f.box(q - 1, t - 1, 9, 10, EDGE_DARK);
        for (double q : new double[]{x - 1, x + wide - 6}) for (double t : new double[]{y - 1, y + 7}) {
            f.box(q, t, 7, 8, BONE);
            f.box(q, t + 6, 7, 2, BONE_LOW);
        }
        f.box(x + 3, y + 1, wide - 6, 11, BONE);
        f.box(x + 3, y + 11, wide - 6, 2, BONE_LOW);
        f.ink(Component.literal(name(a) + " " + growth().attribute(a)), x + wide / 2, y + 3, 0.5);
        if (a == bone) outline(f, x - 3, y - 3, wide + 6, 20);
        if (!canAdd(a)) return;
        double plus = x + wide - 20;
        f.box(plus - 1, y + 1, 11, 12, EDGE_DARK);
        f.box(plus, y + 2, 9, 10, GOLD);
        f.box(plus + 2, y + 6, 5, 2, 0xFF3A2414);
        f.box(plus + 3.5, y + 4.5, 2, 5, 0xFF3A2414);
    }

    private static void outline(Fine f, double x, double y, double wide, double high) { outline(f, x, y, wide, high, GOLD); }

    private static void outline(Fine f, double x, double y, double wide, double high, int colour) {
        f.box(x, y, wide, 1, colour);
        f.box(x, y + high - 1, wide, 1, colour);
        f.box(x, y, 1, high, colour);
        f.box(x + wide - 1, y, 1, high, colour);
    }

    // ---- the skills of the body --------------------------------------------------------------------------------------

    private void ties(Fine f, @Nullable Skill lit) {
        JournalScene.Marks m = scene.marks();
        double cx = w / 2;
        List<Place> ties = places.stream().filter(p -> p.skill.fights() || p.skill == Skill.RUNNING).toList();
        for (Place p : ties) {
            boolean lacks = person().lacks().contains(p.skill);
            if (p.skill.fights()) string(f, cx + Math.signum(Math.round(p.x + 48 - cx)) * 42, 49, p.x + 48, p.y, lacks);
            if (m == null) continue;
            double[] at = switch (p.skill) { case TAIL -> m.tail(); case SHOOTING -> m.shoots(); case CLAWS -> m.jaws(); default -> m.feet(); };
            double x = at[0] / unit, y = at[1] / unit;
            string(f, p.x + 48, y > p.y + 20 ? p.y + p.h : p.y, x, y, lacks);
            f.box(x - 3, y - 3, 7, 7, EDGE_DARK);
            f.box(x - 2, y - 2, 5, 5, lacks ? CORD_DIM : BONE);
        }
        for (Place p : ties) {
            boolean lacks = person().lacks().contains(p.skill);
            int level = sheet().level(p.skill);
            f.box(p.x, p.y, p.w, p.h, p.skill == lit ? 0xE0140D0B : 0xA5140D0B);
            if (p.skill == chosen && bone == null) outline(f, p.x, p.y, p.w, p.h);
            if (lacks) {
                f.say(Component.literal(name(p.skill)), p.x + 48, p.y + 3, DIM, 0.5);
                double y = p.y + 17;
                for (var line : font.getSplitter().splitLines(Tidepool.tr("skill." + p.skill.id() + ".lacks"), 90, Style.EMPTY)) {
                    f.say(Component.literal(line.getString().strip()), p.x + 48, y, SOFT, 0.5);
                    y += 10;
                }
                continue;
            }
            f.say(Component.literal(name(p.skill)), p.x + 4, p.y + 4, p.skill == lit ? GOLD : WHITE, 0);
            f.say(Component.literal(String.valueOf(level)), p.x + p.w - 4, p.y + 4, WHITE, 1);
            laid(f, p.x + 6, p.y + 18, 84, p.skill, growth().limit(p.skill));
            pips(f, p.x + 48, p.y + 33, growth().focus(p.skill));
        }
        if (ties.stream().anyMatch(p -> p.skill.fights())) bone(f, cx - 66, 34, 132, Attribute.STRENGTH);
    }

    /** A short cord that hangs between two ends, with the same beads. */
    private void laid(Fine f, double x, double y, double wide, Skill s, int limit) {
        double step = wide / 12;
        int level = sheet().level(s);
        for (int i = 0; i < 24; i++) {
            double low = Math.round(y + 4 * Math.sin(i / 24.0 * Math.PI));
            f.box(x + i * step / 2, low + 2, step / 2 + 0.5, 2, CORD);
            f.box(x + i * step / 2, low + 4, step / 2 + 0.5, 1, EDGE_DARK);
        }
        double end = limit / (double) BEAD + 0.25;
        if (limit < Skill.TOP) knot(f, Math.round(x + end * step), Math.round(y + 1 + 4 * Math.sin(end / 12 * Math.PI)));
        for (int i = 1; i <= level / BEAD; i++) bead(f, Math.round(x + (i - 0.5) * step), Math.round(y + 4 * Math.sin((i - 0.5) / 12 * Math.PI)), colour(s.attribute), at(s, i));
    }

    private static void string(Fine f, double x0, double y0, double x1, double y1, boolean dim) {
        double len = Math.hypot(x1 - x0, y1 - y0);
        var pose = f.g.pose();
        pose.pushPose();
        pose.translate(x0, y0, 0);
        pose.mulPose(com.mojang.math.Axis.ZP.rotation((float) Math.atan2(y1 - y0, x1 - x0)));
        f.box(0, -1.5, len, 3, EDGE_DARK);
        f.box(0, -0.5, len, 1, dim ? CORD_DIM : CORD);
        pose.popPose();
    }

    // ---- a small window ----------------------------------------------------------------------------------------------

    private void rows(Fine f, @Nullable Skill lit) {
        Attribute was = null;
        for (Place p : places) {
            if (p.skill.attribute != was) f.say(Component.literal(name(was = p.skill.attribute) + " " + growth().attribute(was) + (canAdd(was) ? " +" : "")), p.x + 3, p.y - 12, was == bone ? GOLD : mix(colour(was), 0xFFFFFF, 0.35), 0);
            boolean lacks = person().lacks().contains(p.skill);
            if (p.skill == lit) f.box(p.x, p.y, p.w, p.h, 0x90140D0B);
            f.say(Component.literal(Tidepool.fit(font, name(p.skill), (int) p.w - 26)), p.x + 3, p.y + 2, lacks ? DIM : p.skill == lit || waits(p.skill) ? GOLD : WHITE, 0);
            f.say(Component.literal(String.valueOf(sheet().level(p.skill))), p.x + p.w - 3, p.y + 2, lacks ? DIM : WHITE, 1);
        }
    }

    // ---- what a skill does -------------------------------------------------------------------------------------------

    private void about(Fine f, Skill s) {
        int level = sheet().level(s);
        boolean lacks = person().lacks().contains(s);
        List<String> lines = new ArrayList<>(List.of(lacks ? Tidepool.tr("skill." + s.id() + ".lacks") + "." : you() ? Tidepool.tr("skill." + s.id() + ".gives", (Object[]) gives(s, level)) : Tidepool.tr("hero.skill." + s.id() + ".gives", HeroScreen.amount(s, level)) + "."));
        lines.add(Tidepool.tr(you() ? "skill." + s.id() + ".trains" : "hero.skill." + s.id() + ".grows"));
        if (!lacks && level < Skill.TOP) lines.add(learns(growth(), s, level));
        if (!lacks && you() && Bearing.SHOWN.contains(s)) lines.add(Tidepool.tr("skill.bearing", Tidepool.tr("skill.bearing." + Bearing.of(level).id())));
        if (s == Skill.SCOUTING) lines.addAll(senses(person().body(), level));
        double next = level >= Skill.TOP ? 1 : sheet().value(s) - level;
        Component title = Tidepool.title(name(s) + " " + level);
        double y = tell(f, title, lines);
        if (level < Skill.TOP) {
            f.bar(4, 9 + font.width(title) + 10, y - 13, 60, Fine.GOLD, next);
            f.say(Component.literal(String.valueOf(level + 1)), 9 + font.width(title) + 76, y - 15, SOFT, 0);
        }
    }

    /** What a body scouts with (docs/scouting.md): how far it sees, what each of its senses reads, and what would give it those it hasn't. */
    static List<String> senses(Genome body, int level) {
        Senses has = Senses.of(body, PartDataLoader.INSTANCE);
        List<String> out = new ArrayList<>();
        out.add(Tidepool.tr("skill.scouting.sees", Math.round(ScoutRules.sight(has, level, false, 0)), Math.round(ScoutRules.sight(has, level, true, 0))));
        for (boolean there : new boolean[]{true, false}) {
            List<String> of = Arrays.stream(Sense.values()).filter(x -> has.has(x) == there).map(x -> Tidepool.tr((there ? "sense." : "sense.lacks.") + x.id())).toList();
            if (!of.isEmpty()) out.add(String.join(" ", of));
        }
        return out;
    }

    /** What an attribute is good for. */
    private void about(Fine f, Attribute a) {
        List<String> of = Arrays.stream(Skill.values()).filter(s -> s.attribute == a && person().open().contains(s)).map(SkillScreen::name).toList();
        String all = of.size() < 2 ? String.join("", of) : Tidepool.tr("skills.and", String.join(", ", of.subList(0, of.size() - 1)), of.getLast());
        tell(f, Tidepool.title(name(a) + " " + growth().attribute(a)), List.of(Tidepool.tr("skills.attribute.gives", all), Tidepool.tr("skills.attribute.comes", Growth.ATTRIBUTE_EACH, Growth.MOST)));
    }

    /** How far a skill is learnt fast, and where it stops. */
    static String learns(Growth g, Skill s, int level) {
        int limit = g.limit(s), stops = g.stops(s);
        return limit >= Skill.TOP ? Tidepool.tr("skills.learns.all") : level >= stops ? Tidepool.tr("skills.learns.stopped", limit) : level > limit ? Tidepool.tr("skills.learns.slow", limit, stops) : Tidepool.tr("skills.learns.fast", limit);
    }

    /** Writes a title and lines at the bottom left, and says how high up the lines begin. */
    private double tell(Fine f, Component title, List<String> lines) {
        double room = tree && take.visible ? wide(looked) + 27 : 128;
        List<String> laid = new ArrayList<>();
        List<Integer> colours = new ArrayList<>();
        for (int i = 0; i < lines.size(); i++) for (var part : font.getSplitter().splitLines(lines.get(i), (int) Math.min(520, w - room), Style.EMPTY)) {
            laid.add(part.getString().strip());
            colours.add(i == 0 ? WHITE : SOFT);
        }
        double y = h - 12 - laid.size() * 12;
        f.say(title, 9, y - 16, GOLD, 0);
        for (int i = 0; i < laid.size(); i++) f.say(Component.literal(laid.get(i)), 9, y + i * 12, colours.get(i), 0);
        return y;
    }

    /** The numbers in what a skill says of itself, in the order of its line in the lang file. */
    private static String[] gives(Skill s, int level) {
        return switch (s) {
            case CLAWS -> of(SkillRules.blows(level), 1 - SkillRules.rest(level));
            case TAIL -> of(1 - SkillRules.heavy(level), 1 - SkillRules.rest(level));
            case SHOOTING -> of(1 - SkillRules.reload(level), 1 - SkillRules.spread(level));
            case RUNNING -> of(SkillRules.pace(level), SkillRules.footing(level));
            case EVADING -> of(1 - SkillRules.evade(level));
            case CARVING -> new String[0];
            case SCOUTING -> new String[]{String.valueOf((int) ScoutRules.further(level)), String.valueOf((int) ScoutRules.reach(level))};
            case TACTICS -> of(SkillRules.blow(level), SkillRules.unseen(level));
            case LOOTING -> of(SkillRules.loot(level));
            case BEFRIENDING -> of(SkillRules.standing(level));
            case LEADING -> new String[]{String.valueOf((int) HeroRules.points(x -> x == s ? level : 0, Boon.MORALE)), String.valueOf((int) HeroRules.points(x -> x == s ? level : 0, Boon.TROOPS))};
            case TRADING -> of(1 - TradeRank.cut(1, level));
            case BUILDING -> of(SkillRules.mining(level), SkillRules.town(level), SkillRules.engines(level));
            case PROVIDING -> of(SkillRules.food(level), HeroRules.points(x -> x == s ? level : 0, Boon.INCOME));
            case HEALING -> of(HeroRules.points(x -> x == s ? level : 0, Boon.MEND), HeroRules.points(x -> x == s ? level : 0, Boon.RECOVER));
        };
    }

    private static String[] of(double... shares) { return Arrays.stream(shares).mapToObj(SkillScreen::percent).toArray(String[]::new); }

    /** A share in hundredths, with one more place where there is something in it. */
    static String percent(double share) {
        double p = Math.round(share * 1000) / 10.0;
        return (p == Math.rint(p) ? String.valueOf((int) p) : String.format(Locale.ROOT, "%.1f", p)) + "%";
    }
}
