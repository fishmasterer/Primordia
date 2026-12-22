package dev.primordia.neoforge.client;

import dev.primordia.core.voyage.ship.FirstShip;
import dev.primordia.neoforge.client.ui.Theme;
import dev.primordia.neoforge.client.ui.Tidepool;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;

/**
 * The First ship guide on the Shipyard ({@link FirstShip}): a panel with the one thing to do next, and what is lit for it. It
 * also knows which modules are new. The server keeps both, so they are the same at every pad.
 */
final class ShipGuide {
    private final Set<String> done = new HashSet<>(), fresh = new HashSet<>();
    private final Consumer<String> tell;
    private boolean off;
    private FirstShip.Sight last = new FirstShip.Sight(false, false, false, false, false, false, false, false);
    /** How many modules the ship had when the step began, or -1. */
    private int from = -1;
    private long cheered;

    /** @param tell says to the server what was done */
    ShipGuide(CompoundTag learn, Consumer<String> tell) {
        this.tell = tell;
        off = learn.isEmpty() || learn.getBoolean("Off");
        for (Tag t : learn.getList("Steps", Tag.TAG_STRING)) done.add(t.getAsString());
        for (Tag t : learn.getList("New", Tag.TAG_STRING)) fresh.add(t.getAsString());
    }

    boolean over() {
        return FirstShip.next(done).isEmpty();
    }

    boolean on() {
        return !off && !over();
    }

    /** Puts the guide away, takes it out where it was left, or once it is over starts it again. */
    void toggle() {
        if (over()) {
            done.clear();
            off = false;
            tell.accept("again");
        } else {
            off = !off;
            tell.accept(off ? "off" : "on");
        }
        from = -1;
    }

    /** What the player sees and has done now. Returns whether that finished a step. */
    boolean see(int modules, FirstShip.Sight s) {
        if (from < 0) from = modules;
        last = new FirstShip.Sight(s.goal(), s.carrying(), modules > from, s.broken(), s.number(), s.painted(), s.deck(), s.built());
        boolean moved = false;
        for (FirstShip.Step step = next(); step != null && FirstShip.done(step, last); step = next()) {
            finish(step);
            moved = true;
            // Taking a module and placing it are told apart by the same count.
            if (step == FirstShip.Step.TAKE) continue;
            from = modules;
            last = new FirstShip.Sight(last.goal(), last.carrying(), false, last.broken(), last.number(), last.painted(), last.deck(), last.built());
        }
        return moved;
    }

    void built() {
        if (on() && next() == FirstShip.Step.BUILD) finish(FirstShip.Step.BUILD);
    }

    private void finish(FirstShip.Step step) {
        done.add(step.id());
        tell.accept(step.id());
        cheered = net.minecraft.Util.getMillis();
        net.minecraft.client.Minecraft.getInstance().getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(
                net.minecraft.sounds.SoundEvents.EXPERIENCE_ORB_PICKUP, 1.2f, 0.3f));
    }

    private FirstShip.Step next() {
        return FirstShip.next(done).orElse(null);
    }

    /** The step whose words are shown, or null when the guide is away. */
    FirstShip.Step shown() {
        return on() ? FirstShip.shown(next(), last) : null;
    }

    boolean isNew(String module) {
        return fresh.contains(module);
    }

    void looked(String module) {
        if (fresh.remove(module)) tell.accept("looked:" + module);
    }

    /** How much room it takes in a box this wide. */
    int high(Font font, int w) {
        return shown() == null ? 0 : 20 + 10 * words(font, w).size();
    }

    private List<net.minecraft.util.FormattedCharSequence> words(Font font, int w) {
        return font.split(Component.literal(Tidepool.tr("voyage.first." + shown().id())), w - 12);
    }

    void draw(GuiGraphics g, Font font, Theme theme, int x, int y, int w) {
        if (shown() == null) return;
        List<net.minecraft.util.FormattedCharSequence> lines = words(font, w);
        int high = high(font, w);
        boolean cheer = net.minecraft.Util.getMillis() - cheered < 700;
        g.fill(x, y, x + w, y + high - 2, 0xD0071C22);
        g.renderOutline(x, y, w, high - 2, cheer ? 0xFF7CE08A : 0xFFFFD65A);
        g.drawString(font, Tidepool.tr("voyage.first.title"), x + 6, y + 4, 0xFFFFD65A, false);
        String at = (next().ordinal() + 1) + " / " + FirstShip.Step.values().length;
        g.drawString(font, at, x + w - 6 - font.width(at), y + 4, theme.muted(), false);
        int ly = y + 15;
        for (var l : lines) {
            g.drawString(font, l, x + 6, ly, 0xFFFFFFFF, false);
            ly += 10;
        }
    }
}
