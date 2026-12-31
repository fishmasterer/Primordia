package dev.primordia.neoforge.client.moment;

import dev.primordia.core.fx.FxPen;
import dev.primordia.core.moment.View;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.phys.Vec3;

/**
 * What one kind of big moment in space shows ({@link VoyageMoment}, which looks after when it plays, its ring, its card, who is hidden and how
 * it ends). Seconds are those of {@link dev.primordia.core.moment.VoyageBeats.Kind}; a short one begins partway.
 */
interface VoyageScene {
    /** What the screen shows. The frame fades it in and out. */
    View view(double t, float partial);

    /** Each tick: poses, and sounds by {@link VoyageMoment#comes}. */
    default void tick(double t) {}

    /** Light, between {@link GrantLight#begin} and {@link GrantLight#end}. {@code o} is the moment's place from the camera. */
    default void lights(Vec3 o, Vec3 cam, double t) {}

    /** Things made of blocks, from the camera. */
    default void props(FxPen pen, Vec3 cam, double t) {}

    /** Darkens the picture before any light is drawn, where the scene is at night. */
    default void night() {}

    /** Things with depth of their own, after the light. {@code o} as in {@link #lights}. */
    default void solids(Vec3 o, double t) {}

    /** Over the whole picture, under the card and the bars. */
    default void overlay(GuiGraphics g, double t) {}

    /** The scene is over, however it ended. */
    default void ended() {}

    /** How far round its place creatures and players who are really there are left out of the picture, for bodies of its own; 0 leaves everyone in. */
    default double alone() { return 0; }
}
