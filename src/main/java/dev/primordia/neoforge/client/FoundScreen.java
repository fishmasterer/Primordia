package dev.primordia.neoforge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.primordia.core.moment.Ease;
import dev.primordia.core.tribe.CampShots;
import dev.primordia.core.tribe.NameBeam;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.client.ui.Fine;
import dev.primordia.neoforge.client.ui.FinePress;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.network.OpenTotemPayload;
import dev.primordia.neoforge.network.TotemActionPayload;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Founding a tribe (docs/tribe-screens.md): the bare Totem as it stands in the world, with you at its left, the creatures who would join at
 * its right, the first eggs at its foot and lights along the land that would be yours. The name goes on the Totem's crossbeam as it is typed
 * ({@link TotemBeam}). Once the server has founded the tribe the same view shows it: the face carved, the first fire burning, and the
 * tribe's name over it. Then the player is back in their own eyes.
 */
public final class FoundScreen extends Screen implements CampView.Shown {
    private static final int EDGE = 9, WHITE = 0xFFFFFAEA, SOFT = 0xFFCDBF9F, GOLD = 0xFFF0C766, BAD = 0xFFF09A7C;
    /** How long the founding is shown, how soon it can be left, how long the title takes to come and go, and how long an answer may take, in milliseconds. */
    private static final long SHOWN = 6500, LEAVE = 1200, FADE = 500, ANSWER = 4000;
    private static final double TITLE = 3;

    private OpenTotemPayload totem;
    private EditBox name;
    /** When the server was asked, and when it had founded the tribe; 0 before. */
    private long asked, founded;
    /** Until the first key, typing replaces the name that was proposed. */
    private boolean fresh = true;
    /** They read that founding closes King of creatures, and pressed all the same: the next press founds. */
    private boolean sure;
    private double w, h;

    private FoundScreen(OpenTotemPayload totem) {
        super(Component.translatable("primordia.ui.tribe.found_title"));
        this.totem = totem;
    }

    /** Whether what the server says of a Totem is this screen's to show: an uncarved one, or the one a tribe was just founded at. */
    static boolean takes(OpenTotemPayload msg) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof FoundScreen s && s.totem.pos().equals(msg.pos())) {
            s.totem = msg;
            s.asked = 0;
            if (!msg.founded()) s.rebuildWidgets(); // refused, and it says why
            else if (s.founded == 0) s.begin();
            return true;
        }
        if (msg.founded()) return false;
        mc.setScreen(new FoundScreen(msg));
        return true;
    }

    private static String tr(String key, Object... args) { return Tidepool.tr("tribe_found." + key, args); }

    // ---- the picture -----------------------------------------------------------------------------------------------------

    /** Where somebody stands: before the founding, and by the fire after it. */
    private record Place(Vec3 before, Vec3 after) {
        Vec3 at(double k) { return before.lerp(after, k); }
    }

    /** The view of the beam that shows the most: the way from the Totem to the viewer, and the views before and after. */
    private record Look(double[] dir, CampShots.Shot before, CampShots.Shot after) {}

    @Nullable private Look look;
    private Place chief;
    private List<Place> joiners = List.of(), eggs = List.of();
    private List<CreatureEntity> joining = List.of();
    private LandEdge land;
    /** Your own body as a creature in no world's list. */
    @Nullable private CreatureEntity you;
    private float yourSize = 1;

    private double[] foot() {
        BlockPos p = totem.pos();
        return new double[]{p.getX() + 0.5, p.getY(), p.getZ() + 0.5};
    }

    private void lay() {
        double[] foot = foot();
        List<CreatureEntity> with = new ArrayList<>();
        for (int id : CampScreen.scene.joining()) if (with.size() < CampShots.JOINERS && minecraft.level.getEntity(id) instanceof CreatureEntity c && c.genome().isPresent()) with.add(c);
        joining = with;
        look = look(foot);
        double[] dir = look.dir();
        double size = with.stream().mapToDouble(CreatureEntity::getBbHeight).average().orElse(1);
        chief = place(CampShots.chief(foot, dir, false), CampShots.chief(foot, dir, true));
        joiners = places(CampShots.joiners(foot, dir, with.size(), size, false), CampShots.joiners(foot, dir, with.size(), size, true));
        eggs = places(CampShots.eggs(foot, dir, totem.freeLeft(), false), CampShots.eggs(foot, dir, totem.freeLeft(), true));
        land = LandEdge.of(minecraft.level, totem.pos(), dev.primordia.core.tribe.TribeRules.claimRadius(0));
        ClientForms.self().ifPresent(form -> {
            CreatureEntity c = Primordia.CREATURE.get().create(minecraft.level);
            if (c == null) return;
            c.setGenome(form.genome);
            c.setId(-7199);
            c.setPos(chief.before());
            you = c;
            yourSize = form.drawScale(minecraft.player);
        });
    }

    private Place place(double[] before, double[] after) { return new Place(CampView.free(before, look.dir()), CampView.free(after, look.dir())); }

    private List<Place> places(List<double[]> before, List<double[]> after) {
        List<Place> out = new ArrayList<>();
        for (int i = 0; i < before.size(); i++) out.add(place(before.get(i), after.get(i)));
        return out;
    }

    /** The name is cut into the beam's two long sides, so the view is from one of them, or a little round it: the player's own side unless the other shows much more. */
    private Look look(double[] foot) {
        double near = minecraft.player.getZ() < foot[2] ? -1 : 1, best = Double.NEGATIVE_INFINITY;
        Look found = null;
        for (double side : new double[]{near, -near}) for (double turn : new double[]{0, 18, -18, 34, -34}) {
            double[] dir = CampShots.swung(new double[]{0, side}, turn);
            List<Vec3> see = new ArrayList<>();
            for (double x : new double[]{-1.7, 0, 1.7}) see.add(new Vec3(foot[0] + x, foot[1] + (NameBeam.foot(0) + 6) / 16, foot[2] + side * 0.6));
            see.add(new Vec3(foot[0] + dir[0] * 0.8, foot[1] + 0.8, foot[2] + dir[1] * 0.8));
            for (double up : new double[]{0.4, 1.2}) {
                see.add(CampView.free(CampShots.chief(foot, dir, false), dir).add(0, up, 0));
                see.add(CampView.free(CampShots.joiners(foot, dir, 1, 1, false).get(0), dir).add(0, up, 0));
            }
            for (double lift : CampShots.LIFTS) {
                CampShots.Shot whole = CampShots.lifted(CampShots.found(foot, dir, false), lift);
                for (CampShots.Shot s : new CampShots.Shot[]{whole, CampView.fit(whole)}) {
                    double good = CampView.shows(s, see) - Math.abs(turn) * 0.004 - 0.03 * lift - (side == near ? 0 : 0.15) - (s == whole ? 0 : 0.1);
                    if (good > best) {
                        best = good;
                        found = new Look(dir, s, CampView.fit(CampShots.lifted(CampShots.found(foot, dir, true), lift)));
                    }
                }
            }
        }
        return found;
    }

    /** How far the picture has come from choosing to founded, 0 to 1. */
    private double after() { return founded == 0 ? 0 : Ease.soft(0, 750, Util.getMillis() - founded); }

    private void gather() {
        if (look == null) lay();
        CampView.to(founded == 0 ? look.before() : look.after());
        double k = after();
        double[] dir = look.dir(), foot = foot();
        // They look at who looks at them, and then at the fire.
        double out = Mth.lerp(k, 8, CampShots.FIRST_FIRE);
        double[] to = {foot[0] + dir[0] * out, 0, foot[2] + dir[1] * out};
        List<CampView.Stands> cast = new ArrayList<>();
        if (you != null) cast.add(stand(you, chief.at(k), to, yourSize));
        Set<Integer> without = new HashSet<>();
        for (int i = 0; i < joining.size(); i++) {
            CreatureEntity c = joining.get(i);
            if (c.isRemoved()) continue;
            without.add(c.getId());
            cast.add(stand(c, joiners.get(i).at(k), to, c.getScale() * c.getAgeScale()));
        }
        // Nobody else stands among them, or right before the viewer.
        double[] e = (founded == 0 ? look.before() : look.after()).eye();
        Vec3 eye = new Vec3(e[0], e[1], e[2]);
        for (Entity q : minecraft.level.entitiesForRendering())
            if (q instanceof CreatureEntity && (q.getBoundingBox().inflate(2.5).contains(eye) || cast.stream().anyMatch(s -> s.at().distanceToSqr(q.position()) < 2.2))) without.add(q.getId());
        CampView.cast(cast, without);
        CampView.more(this::more);
        TotemBeam.typing = new TotemBeam.Typing(totem.pos(), founded == 0 ? name == null ? totem.name() : name.getValue() : totem.name(), k, founded == 0 && asked == 0);
    }

    private static CampView.Stands stand(CreatureEntity c, Vec3 at, double[] to, float scale) {
        return new CampView.Stands(c, at, (float) CampShots.facing(new double[]{at.x, at.y, at.z}, to), scale);
    }

    /** The eggs, and the lights along the land. */
    private void more(PoseStack pose, Vec3 cam, MultiBufferSource.BufferSource buffers) {
        double k = after();
        var egg = Primordia.CREATURE_EGG.get().defaultBlockState();
        for (Place p : eggs) {
            Vec3 at = p.at(k);
            pose.pushPose();
            pose.translate(at.x - cam.x - 0.5, at.y - cam.y, at.z - cam.z - 0.5);
            minecraft.getBlockRenderer().renderSingleBlock(egg, pose, buffers, LevelRenderer.getLightColor(minecraft.level, BlockPos.containing(at.add(0, 0.4, 0))), OverlayTexture.NO_OVERLAY);
            pose.popPose();
        }
        land.draw(pose, cam, buffers, k);
    }

    // ---- founding --------------------------------------------------------------------------------------------------------

    private void ask() {
        if (founded != 0 || asked != 0 || !totem.refusal().isEmpty()) return;
        if (!sure && ClientJournal.crown().atStake()) {
            sure = true;
            rebuildWidgets();
            return;
        }
        asked = Util.getMillis();
        PacketDistributor.sendToServer(new TotemActionPayload(totem.pos(), TotemActionPayload.FOUND, name.getValue()));
    }

    private void begin() {
        founded = Util.getMillis();
        clearWidgets();
        if (look == null) return;
        gather();
        // The first fire may burn elsewhere than in the picture, where the ground had no room for it.
        BlockPos fire = CampScreen.scene.fire();
        for (int i = 0; i < 30; i++) spark(fire.equals(totem.pos()) ? Vec3.atBottomCenterOf(fire).add(0, 2, 0) : Vec3.atCenterOf(fire), 0.5);
    }

    private void spark(Vec3 at, double wide) {
        var r = minecraft.level.random;
        minecraft.level.addParticle(r.nextInt(3) == 0 ? ParticleTypes.FLAME : ParticleTypes.WAX_ON, at.x + (r.nextDouble() - 0.5) * 2 * wide, at.y + r.nextDouble() * 0.6, at.z + (r.nextDouble() - 0.5) * 2 * wide,
                (r.nextDouble() - 0.5) * 0.08, 0.05 + r.nextDouble() * 0.07, (r.nextDouble() - 0.5) * 0.08);
    }

    /** What a tribe is called when it is spoken of: "The Mossback Tribe" of Mossback, and a longer name as it is. */
    static String spoken(String name) {
        String n = name.strip();
        if (n.toLowerCase(Locale.ROOT).startsWith("the ")) return n;
        return tr(n.contains(" ") || n.toLowerCase(Locale.ROOT).endsWith("tribe") ? "the" : "the_tribe", n);
    }

    // ---- the buttons and the keys ----------------------------------------------------------------------------------------

    @Override
    protected void init() {
        this.font = Tidepool.font();
        w = Fine.from(width);
        h = Fine.from(height);
        if (founded != 0) return;
        String typed = name == null ? totem.name() : name.getValue();
        // The box itself is never drawn: what is in it is cut into the beam.
        double unit = 1 / Fine.from(1);
        name = addWidget(new EditBox(font, (int) (w * 0.3 * unit), (int) (h * 0.25 * unit), (int) (w * 0.4 * unit), 24, Component.literal(Tidepool.tr("tribe.name"))));
        name.setMaxLength(TotemActionPayload.MAX_NAME);
        name.setValue(typed);
        if (fresh) name.setHighlightPos(0);
        setInitialFocus(name);
        boolean stake = ClientJournal.crown().atStake();
        FinePress found = FinePress.gold(stake && sure ? tr("sure") : Tidepool.tr("tribe.found"), this::ask), later = FinePress.word(stake ? tr("stay") : Tidepool.tr("tribe.not_yet"), this::onClose);
        found.active = totem.refusal().isEmpty();
        addRenderableWidget(later).at(w - EDGE - found.wide() - 14 - later.wide(), h - EDGE - Fine.PLAQUE_H + 3);
        addRenderableWidget(found).at(w - EDGE - found.wide(), h - EDGE - Fine.PLAQUE_H);
        gather();
    }

    @Override
    public boolean charTyped(char c, int mods) {
        boolean did = super.charTyped(c, mods);
        if (did) typedOn();
        return did;
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (founded != 0) {
            leave();
            return true;
        }
        boolean writing = getFocused() == name;
        if (writing && (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER)) {
            ask();
            return true;
        }
        boolean did = super.keyPressed(key, scan, mods);
        if (did && writing && key != GLFW.GLFW_KEY_TAB) typedOn();
        return did;
    }

    /** The name is only ever written at its end, where the mark on the beam is. */
    private void typedOn() {
        fresh = false;
        if (name != null) name.moveCursorToEnd(false);
    }

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        if (founded == 0) return super.mouseClicked(x, y, button);
        leave();
        return true;
    }

    private void leave() { if (Util.getMillis() - founded > LEAVE) onClose(); }

    // ---- drawing ---------------------------------------------------------------------------------------------------------

    @Override
    public boolean isPauseScreen() { return false; }

    @Override
    public void removed() {
        TotemBeam.typing = null;
        if (founded != 0) minecraft.gui.clear(); // the title everybody else is shown has been said here
        if (!(minecraft.screen instanceof CampView.Shown)) CampView.end();
    }

    /** Struck while they look, the player is back in their own eyes at once. */
    @Override
    public void tick() {
        long now = Util.getMillis();
        if (minecraft.player == null || minecraft.player.hurtTime > 0 || !minecraft.player.isAlive() || founded != 0 && now - founded > SHOWN || asked != 0 && now - asked > ANSWER) {
            onClose();
            return;
        }
        if (founded == 0) return;
        double[] f = foot();
        for (int i = 0; i < 2; i++) spark(new Vec3(f[0], f[1] + minecraft.level.random.nextDouble() * 2.5, f[2]), 2.6);
    }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float pt) {}

    private record Box(double x, double y, double w, double h) {}

    private final List<Box> laid = new ArrayList<>();

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float pt) {
        gather();
        laid.clear();
        try (Fine f = Fine.open(g)) {
            if (founded != 0) drawFounded(f);
            else drawChoice(f);
        }
        for (var r : renderables) r.render(g, mouseX, mouseY, pt);
    }

    private List<String> split(String text, double room) {
        return font.getSplitter().splitLines(text, (int) Math.max(60, room), Style.EMPTY).stream().map(q -> q.getString().strip()).toList();
    }

    private void drawChoice(Fine f) {
        f.g.fillGradient(0, 0, (int) Math.ceil(w), 60, 0x8A120B08, 0x00120B08);
        // What it costs, or why it can't be now, over the buttons; and what changes, beside them or over them in a narrow window.
        List<String> cost = new ArrayList<>();
        var crown = ClientJournal.crown();
        if (totem.refusal().isEmpty() && crown.atStake()) cost.addAll(split(tr("crown", crown.done(), crown.rows().size()), Math.min(220, w - 2 * EDGE)));
        int warned = cost.size();
        cost.addAll(totem.refusal().isEmpty() ? List.of(tr("cost", totem.cost(), totem.dna())) : split(totem.refusal(), Math.min(220, w - 2 * EDGE)));
        double right = cost.stream().mapToInt(font::width).max().orElse(0);
        boolean beside = w >= 420;
        double costY = h - EDGE - Fine.PLAQUE_H - 5 - 12 * cost.size();
        List<String> changes = split(tr("changes") + (totem.nestFood() > 0 ? " " + tr("food", totem.nestFood()) : ""), beside ? Math.min(330, w - 2 * EDGE - Math.max(150, right) - 16) : w - 2 * EDGE);
        double y = (beside ? h - EDGE : costY - 4) - 12 * changes.size() - 12;
        f.shade(0, Math.min(y, costY) - 26, w, h - Math.min(y, costY) + 26, 0xC8120B08, true);
        laid.add(new Box(0, Math.min(y, costY) - 4, w, h));
        f.say(Component.literal(tr("from_now")), EDGE, y, WHITE, 0);
        for (String s : changes) f.say(Component.literal(s), EDGE, y += 12, SOFT, 0);
        y = costY;
        for (int i = 0; i < cost.size(); i++) {
            f.say(Component.literal(cost.get(i)), w - EDGE, y, totem.refusal().isEmpty() && i >= warned ? WHITE : BAD, 1);
            y += 12;
        }
        f.say(Tidepool.title(Tidepool.tr("tribe.found_title")), EDGE, 9, WHITE, 0);
        List<String> why = split(tr("why"), w - 2 * EDGE);
        y = 24;
        for (String s : why) {
            f.say(Component.literal(s), EDGE, y, SOFT, 0);
            y += 12;
        }
        laid.add(new Box(0, 0, Math.min(w, EDGE + why.stream().mapToInt(font::width).max().orElse(0) + 4), y));
        double[] foot = foot();
        // The name in the air where something stands on the pole and there is no beam.
        boolean beam = minecraft.level.getBlockState(totem.pos().above(2)).isAir();
        tag(f, new Vec3(foot[0], foot[1] + (beam ? 3.5 : 2.4), foot[2]), beam ? tr("type") : name.getValue() + "_", beam ? SOFT : GOLD, beam ? "" : tr("type"));
        tag(f, chief.before().add(0, 1.8 * minecraft.player.getScale() + 0.35, 0), tr("you"), GOLD, tr("trait", totem.style(), totem.ability()));
        if (totem.joining() > 0) {
            Vec3 at = joining.isEmpty() ? CampView.floor(CampShots.joiners(foot, look.dir(), 1, 1, false).get(0)).add(0, 0.8, 0) : joiners.get(0).before().add(0, joining.get(0).getBbHeight() + 0.4, 0);
            tag(f, at, totem.joining() == 1 ? tr("join_one") : Tidepool.tr("tribe.with_creatures", totem.joining()), WHITE, joining.size() < Math.min(totem.joining(), CampShots.JOINERS) ? tr("from_nest") : "");
        }
        if (!eggs.isEmpty()) tag(f, eggs.get(0).before().lerp(eggs.get(eggs.size() - 1).before(), 0.5).add(look.dir()[0] * 1.2, -0.1, look.dir()[1] * 1.2), tr("eggs", totem.freeLeft()), WHITE, tr("eggs_body"));
        Vec3 far = land.seen(foot, look.dir());
        if (far != null) tag(f, far.add(0, 3.2, 0), tr("land"), WHITE, tr("land_grows"));
    }

    /** Words over a spot in the world, moved up from others and left out where they would lie on the screen's own lines. */
    private void tag(Fine f, Vec3 at, String line, int colour, String under) {
        double[] s = CampView.on(at);
        if (s == null || s[0] < -0.02 || s[0] > 1.02 || s[1] < 0 || s[1] > 1) return;
        double tw = Math.max(font.width(line), font.width(under)) + 8, th = under.isEmpty() ? 12 : 22, x = Math.clamp(s[0] * w - tw / 2, EDGE, Math.max(EDGE, w - EDGE - tw)), y = Math.min(s[1] * h - th, laid.get(0).y() - th - 2);
        for (int tries = 0; tries < 8; tries++) {
            Box over = null;
            for (Box b : laid) if (x < b.x() + b.w() + 2 && b.x() < x + tw + 2 && y < b.y() + b.h() + 1 && b.y() < y + th + 1) over = b;
            if (over == null) break;
            y = over.y() - th - 2;
        }
        if (y < 2) return;
        laid.add(new Box(x, y, tw, th));
        f.box(x, y, tw, th, 0x96160F0B);
        f.say(Component.literal(line), x + tw / 2, y + 2, colour, 0.5);
        if (!under.isEmpty()) f.say(Component.literal(under), x + tw / 2, y + 12, SOFT, 0.5);
    }

    private void drawFounded(Fine f) {
        long age = Util.getMillis() - founded;
        double shown = Math.min(Ease.soft(FADE, 2 * FADE, age), 1 - Ease.soft(SHOWN - FADE, SHOWN, age));
        f.g.fillGradient(0, 0, (int) Math.ceil(w), 90, 0x8A120B08, 0x00120B08);
        Component title = Tidepool.title(spoken(totem.name()));
        double large = Math.clamp((w - 2 * EDGE) / Math.max(1, font.width(title)), 1, TITLE);
        f.alpha(shown);
        f.g.pose().pushPose();
        f.g.pose().translate(w / 2, 16, 0);
        f.g.pose().scale((float) large, (float) large, 1);
        f.say(title, 0, 0, GOLD, 0.5);
        f.g.pose().popPose();
        f.say(Component.literal(tr("is_founded")), w / 2, 16 + 13 * large, WHITE, 0.5);
        f.alpha(1);
    }
}
