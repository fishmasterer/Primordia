package dev.primordia.neoforge.client.moment;

import dev.primordia.core.moment.View;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;

/**
 * A few seconds the game stages for this player: {@link MomentPlayer} asks it for a view every frame. All times are seconds
 * since it began.
 */
public interface Moment {
    double length();

    /** What the screen shows now, worked out each frame, so a view can follow something that moves. Null leaves the player's own. */
    View view(double seconds, float partial);

    /**
     * Whether it takes the controls and hides the rest of the screen. One that doesn't may only pull at the view (a high
     * {@link View#own}), and gives way at once if the player is hurt or opens a screen.
     */
    boolean holds();

    /** Whether one that doesn't hold the controls goes on behind this screen, instead of giving way to it. */
    default boolean goesOnBehind(Screen screen) { return false; }

    /** False ends it at once: what it shows is gone. */
    default boolean alive() { return true; }

    default void tick(double seconds) {}

    /** Drawn over the world, under the fades and the bars. */
    default void overlay(GuiGraphics g, double seconds) {}

    /** Whether holding the skip key now would do something. */
    default boolean canSkip(double seconds) { return false; }

    default void skip() {}

    /** The skip key was pressed, not held: a moment may use it for something of its own. */
    default void pressed(double seconds) {}

    /** Whether the skip hint shows before the player has pressed anything. */
    default boolean hintAtOnce() { return false; }

    /** It is over, however it ended. */
    default void ended() {}
}
