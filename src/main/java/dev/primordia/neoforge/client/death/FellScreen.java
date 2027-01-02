package dev.primordia.neoforge.client.death;

import dev.primordia.core.death.Fate;
import dev.primordia.core.death.LastScene;
import dev.primordia.core.hud.Hearts;
import dev.primordia.neoforge.client.ClientForms;
import dev.primordia.neoforge.client.HeartsHud;
import dev.primordia.neoforge.client.ui.Fine;
import dev.primordia.neoforge.client.ui.FinePress;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.death.Deaths;
import dev.primordia.neoforge.death.Deaths.Home;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.DeathScreen;
import net.minecraft.client.gui.screens.GenericMessageScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;

/**
 * The words of a creature's last scene ({@link DeathView}): its name, what it fell to, its hearts going out, what its life
 * was, and what stays and what comes along. It is Minecraft's own death screen to the game and to other mods, which ask for that.
 */
public final class FellScreen extends DeathScreen {
    /** How high the words stand over the lower edge, in fine pixels. */
    private static final int HIGH = 122;
    private final boolean only;
    private FinePress again, leave;
    private boolean sure, sent;

    public FellScreen(boolean hardcore) {
        super(null, hardcore);
        only = hardcore;
    }

    private static String tr(String key, Object... with) { return Tidepool.tr("last." + key, with); }

    @Override
    protected void init() {
        var life = DeathView.life();
        Home home = life == null ? Home.WORLD : life.home();
        again = addRenderableWidget(FinePress.gold(tr(only ? "watch" : home == Home.NEST ? "hatch" : home == Home.BED ? "wake" : "again"), this::again));
        leave = addRenderableWidget(FinePress.word(tr("leave"), this::leave));
        place();
        tick();
    }

    private void place() {
        double w = Fine.from(width), h = Fine.from(height);
        again.at(Math.round(w / 2 - again.wide() / 2.0), h - 31);
        leave.at(Math.round(w / 2 - leave.wide() / 2.0), h - 11);
    }

    private void again() {
        if (sent || minecraft.player == null) return;
        sent = true;
        again.active = leave.active = false;
        DeathView.hatch();
        minecraft.player.respawn();
    }

    /** Asked once more, as it is next to the other. */
    private void leave() {
        if (!sure && !only) {
            sure = true;
            leave.setMessage(Component.literal(tr("leave_sure")));
            leave.colour(Fine.THEM_TEXT);
            place();
            return;
        }
        minecraft.getReportingContext().draftReportHandled(minecraft, this, () -> {
            if (minecraft.level != null) minecraft.level.disconnect();
            minecraft.disconnect(new GenericMessageScreen(Component.translatable("menu.savingLevel")));
            minecraft.setScreen(new TitleScreen());
        }, true);
    }

    @Override
    public void tick() { again.active = leave.active = !sent && DeathView.seconds() > DeathView.cut().buttons(); }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if ((key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) && getFocused() == null && again.active) {
            again.playDownSound(minecraft.getSoundManager());
            again();
            return true;
        }
        return super.keyPressed(key, scan, mods);
    }

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        for (var b : List.of(again, leave)) if (b.mouseClicked(x, y, button)) return true;
        return false;
    }

    @Override
    public Component getNarrationMessage() { return Component.literal(name() + ". " + fate(DeathView.life())); }

    private static String name() {
        String own = ClientForms.self().map(f -> f.genome.name()).orElse("");
        var p = net.minecraft.client.Minecraft.getInstance().player;
        return own == null || own.isBlank() ? p == null ? "" : p.getName().getString() : own;
    }

    private static String fate(Deaths.Life life) {
        if (life == null) return tr("other");
        String by = life.by().getString();
        if (life.fate() == Fate.SLAIN) return tr("slain", by);
        return life.fate() == Fate.BLAST && !by.isBlank() ? tr("blast_by", by) : tr(life.fate().id);
    }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partial) {}

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partial) {
        double t = DeathView.seconds();
        LastScene cut = DeathView.cut();
        var life = DeathView.life();
        double rises = cut.rises(t);
        g.fillGradient(0, 0, width, height * 2 / 5, (int) (0x8C * cut.grey(t)) << 24 | 0x0B0706, 0x000B0706); // the light goes too, from the edges in
        try (Fine f = Fine.open(g)) {
            f.alpha(rises);
            f.shade(0, f.h - HIGH - 46, f.w, HIGH + 46, (int) (0xE6 * rises) << 24 | 0x0B0706, true);
        }
        // Its hearts come up from over the hotbar to stand under its name, and go out.
        double unit = 1 / Fine.from(1), low = height - 39, top = Math.round(low + (height - (HIGH - 31) * unit - low) * rises);
        int hearts = minecraft.player == null ? 10 : Math.clamp((int) Math.ceil(minecraft.player.getMaxHealth() / 2), 1, 20);
        HeartsHud.row(g, hearts, Hearts.left(hearts, t), Math.round(width / 2.0 - (8 * hearts + 1) / 2.0), top);
        try (Fine f = Fine.open(g)) {
            double x = f.w / 2, y = f.h - HIGH;
            f.alpha(cut.line(t, 0));
            big(f, g, name(), x, y - 12, cut.line(t, 0));
            f.say(Component.literal(only ? tr("only", fate(life)) : fate(life)), x, y + 14, Fine.THEM_TEXT, 0.5);
            if (life != null) {
                f.alpha(cut.line(t, 1));
                facts(f, life, x, y + 49);
                f.alpha(cut.line(t, 2));
                f.say(Component.literal(stays(life)), x, y + 64, 0xFFD5DDD3, 0.5);
                if (!only) f.say(Component.literal(tr("comes")), x, y + 75, 0xFF9FF5E4, 0.5);
            }
            f.alpha(1);
        }
        double shown = Math.clamp((t - cut.buttons() + 0.35) / 0.35, 0, 1);
        if (shown <= 0.02) return;
        g.setColor(1, 1, 1, (float) shown);
        again.render(g, mouseX, mouseY, partial);
        leave.render(g, mouseX, mouseY, partial);
        g.setColor(1, 1, 1, 1);
    }

    /** The name, twice as large as any title, in the title's letters. */
    private static void big(Fine f, GuiGraphics g, String name, double x, double y, double alpha) {
        int a = (int) Math.round(255 * alpha);
        if (a < 8) return;
        var font = Tidepool.font();
        Component c = Tidepool.title(name);
        int wide = font.width(c);
        float k = (float) Math.min(2, (f.w - 20) / Math.max(1, wide));
        g.pose().pushPose();
        g.pose().translate(x - wide * k / 2, y, 0);
        g.pose().scale(k, k, 1);
        for (double[] o : new double[][]{{-0.5, 0}, {0.5, 0}, {0, -0.5}, {0, 0.5}, {0.5, 1}}) {
            g.pose().pushPose();
            g.pose().translate(o[0], o[1], 0);
            g.drawString(font, c, 0, 0, a << 24 | 0x140D0B, false);
            g.pose().popPose();
        }
        g.drawString(font, c, 0, 0, a << 24 | 0xF4EAD0, false);
        g.pose().popPose();
    }

    /** What this life was, in one row: an icon, a number and a word each. */
    private static void facts(Fine f, Deaths.Life l, double x, double y) {
        List<String[]> all = new ArrayList<>();
        int minutes = l.ticks() / 1200, days = l.ticks() / 24000;
        all.add(new String[]{"lantern", days > 0 ? tr(days == 1 ? "lived_day" : "lived_days", Tidepool.number(days)) : tr(minutes == 1 ? "lived_minute" : "lived_minutes", minutes)});
        if (l.walked() > 0) all.add(new String[]{"speed", tr(l.walked() == 1 ? "walked_one" : "walked", Tidepool.number(l.walked()))});
        if (l.hunted() > 0) all.add(new String[]{"order_hunt", tr("hunted", Tidepool.number(l.hunted()))});
        if (l.befriended() > 0) all.add(new String[]{"heart_social", tr("befriended", Tidepool.number(l.befriended()))});
        var font = Tidepool.font();
        double wide = -12;
        for (String[] s : all) wide += 11 + font.width(s[1]) + 12;
        double at = Math.round(x - wide / 2);
        for (String[] s : all) {
            f.icon(s[0], at, y);
            f.say(Component.literal(s[1]), at + 11, y, 0xFFFFFAEA, 0);
            at += 11 + font.width(s[1]) + 12;
        }
    }

    private static String stays(Deaths.Life l) {
        return switch (l.things()) {
            case NONE -> tr("stays_none");
            case KEPT -> tr("stays_kept");
            case LIES -> tr("stays_lies");
            case BONES -> l.count() == 1 ? tr("stays_one") : tr("stays", Tidepool.number(l.count()));
        };
    }
}
