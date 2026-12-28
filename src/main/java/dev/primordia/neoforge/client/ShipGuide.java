package dev.primordia.neoforge.client;

import dev.primordia.core.voyage.ship.FirstShip;
import dev.primordia.neoforge.client.ui.Fine;
import dev.primordia.neoforge.client.ui.Tidepool;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;

import java.util.HashSet;
import java.util.Set;
import java.util.function.Consumer;

/**
 * The First ship guide on the Shipyard ({@link FirstShip}): the one thing to do next, in words under the ship's numbers, and what is lit for it. It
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

    /** The words of the step, with how far along it is over them. Returns the line after, or {@code y} when the guide is away. */
    double draw(Fine f, double x, double y, double room) {
        if (shown() == null) return y;
        boolean cheer = net.minecraft.Util.getMillis() - cheered < 700;
        f.say(YardDraw.text(Tidepool.tr("voyage.first.title") + "  " + (next().ordinal() + 1) + "/" + FirstShip.Step.values().length), x, y, cheer ? YardDraw.GOOD : YardDraw.GOLD, 0);
        return YardDraw.lines(f, Tidepool.tr("voyage.first." + shown().id()), x, y + 11, room, YardDraw.WHITE) + 4;
    }
}
