package dev.primordia.core.genome;

/**
 * The build of the body kit, separate from the spine's radii: {@code depth} is the torso's height over its width
 * against the default (below 1 a low, wide body, above 1 a tall, narrow one); {@code headWide} and {@code headTall}
 * scale the head box. The default changes nothing, so older saves look as they did.
 */
public record BodyBuild(double depth, double headWide, double headTall) {
    public static final BodyBuild DEFAULT = new BodyBuild(1, 1, 1);
    public static final double MIN_DEPTH = 0.55, MAX_DEPTH = 1.45, MIN_HEAD = 0.75, MAX_HEAD = 1.3;

    public BodyBuild {
        depth = clamp(depth, MIN_DEPTH, MAX_DEPTH);
        headWide = clamp(headWide, MIN_HEAD, MAX_HEAD);
        headTall = clamp(headTall, MIN_HEAD, MAX_HEAD);
    }

    public boolean isDefault() {
        return equals(DEFAULT);
    }

    public BodyBuild withDepth(double v) { return new BodyBuild(v, headWide, headTall); }

    public BodyBuild withHeadWide(double v) { return new BodyBuild(depth, v, headTall); }

    public BodyBuild withHeadTall(double v) { return new BodyBuild(depth, headWide, v); }

    private static double clamp(double v, double lo, double hi) {
        return Double.isFinite(v) ? Math.max(lo, Math.min(hi, v)) : 1;
    }
}
