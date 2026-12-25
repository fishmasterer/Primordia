package dev.primordia.core.galaxy.deep;

/** What {@link DeepScene} draws with. The eye is at 0. The client's puts it on the screen; a test's or a preview's can do as it likes. */
public interface Pen {
    /** Solid paint, glass laid over what is there, or light added to it. */
    enum Ink { SOLID, GLASS, LIGHT }

    /** Starts a batch of patches. {@code depth}: whether nearer things since {@link #fresh} hide them; solid ones then hide what is behind them too. */
    void ink(Ink ink, boolean depth);

    /** One patch by its corners in order, x y z each, and a colour for each corner, 0xAARRGGBB. */
    void patch(double[] a, double[] b, double[] c, double[] d, int ca, int cb, int cc, int cd);

    default void patch(double[] a, double[] b, double[] c, double[] d, int argb) {
        patch(a, b, c, d, argb, argb, argb, argb);
    }

    /** A soft round light facing the eye, {@code r} to where it fades out. */
    void glow(double x, double y, double z, double r, int rgb, double k);

    /** A made ball, this big, here: solid, with depth. */
    void ball(BallMesh mesh, double x, double y, double z, double r);

    /** Forgets how near things so far are, so whatever comes next goes over them. */
    void fresh();
}
