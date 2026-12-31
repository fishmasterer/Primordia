package dev.primordia.core.galaxy;

/**
 * The galaxy map's camera: it looks at a spot on the disc from some way off, turned and tipped, and everything about
 * zooming from one star's planets out to the whole galaxy is how far off it stands. It eases towards where it was told
 * to go, so the map never cuts from one view to another.
 *
 * <p>Places are in the galaxy's own units: x and y on the disc, h above it. With no turn, x runs right and y runs
 * towards the viewer. Screen places are measured from the middle of the view, x right and y down.
 */
public final class MapCamera {
    /** Nearer the eye than this, nothing is drawn. */
    public static final double NEAREST = 0.8;
    /** How the view tips as it goes out: low beside a star, high over the galaxy. */
    private static final double LOW = Math.toRadians(27), HIGH = Math.toRadians(54);
    private static final double LOW_AT = 8, HIGH_AT = 260;
    private static final double TIP_MIN = Math.toRadians(12), TIP_MAX = Math.toRadians(86);
    /** The share of the way left after a second, as a rate. */
    private static final double RATE = 5;

    /** A place on the screen, from the middle of the view, and how far from the eye it is. */
    public record Spot(double x, double y, double depth) {
        public boolean shown() {
            return depth > NEAREST;
        }
    }

    private final double closest, limit;
    private double furthest;
    private double x, y, h, distance, turn, tip;
    private double toX, toY, toH, toDistance, toTurn, toTip;
    private double focal = 300;
    private double cosT, sinT, cosP, sinP;

    /** A camera that stands between {@code closest} and {@code furthest} off, looking no further out than {@code limit}. */
    public MapCamera(double closest, double furthest, double limit) {
        this.closest = closest;
        this.furthest = furthest;
        this.limit = limit;
        distance = toDistance = closest;
        aim();
    }

    /** The view's size on the screen: a thing this far off fills that many pixels for each unit it is across. */
    public void lens(double pixels) {
        focal = pixels;
    }

    public void furthest(double d) {
        furthest = Math.max(closest, d);
        toDistance = Math.min(toDistance, furthest);
    }

    private void aim() {
        double a = tipAt(distance) + tip;
        a = Math.max(TIP_MIN, Math.min(TIP_MAX, a));
        cosP = Math.cos(a);
        sinP = Math.sin(a);
        cosT = Math.cos(turn);
        sinT = Math.sin(turn);
    }

    private static double tipAt(double distance) {
        double f = Math.log(distance / LOW_AT) / Math.log(HIGH_AT / LOW_AT);
        f = Math.max(0, Math.min(1, f));
        return LOW + (HIGH - LOW) * f * f * (3 - 2 * f);
    }

    // ---- moving -----------------------------------------------------------------------------------------------

    /** Goes to look at a place from this far off, over the next moments. */
    public void fly(double x, double y, double h, double distance) {
        look(x, y, h);
        toDistance = clamp(distance);
    }

    /** Goes to look at a place, from as far off as now. */
    public void look(double x, double y, double h) {
        double out = Math.hypot(x, y), k = out > limit ? limit / out : 1;
        toX = x * k;
        toY = y * k;
        toH = h;
    }

    /** Zooms by {@code factor} (over 1 goes out) about a place, which stays where it is on the screen. */
    public void zoom(double factor, double aboutX, double aboutY) {
        double was = toDistance;
        toDistance = clamp(was * factor);
        double k = toDistance / was;
        look(aboutX + (toX - aboutX) * k, aboutY + (toY - aboutY) * k, 0);
    }

    /** Turns and tips the view by these many radians. */
    public void turn(double by, double tipBy) {
        toTurn += by;
        double middle = tipAt(toDistance);
        toTip = Math.max(TIP_MIN - middle, Math.min(TIP_MAX - middle, toTip + tipBy));
    }

    /** Turns the view, the short way round, until the viewer looks along this heading on the disc. */
    public void face(double dx, double dy) {
        double to = Math.atan2(dx, -dy);
        toTurn += Math.IEEEremainder(to - toTurn, 2 * Math.PI);
    }

    /** Moves the disc under the pointer, dragged from one screen place to another. At once, so it keeps to the hand. */
    public void drag(double fromX, double fromY, double byX, double byY) {
        double[] a = onDisc(fromX, fromY), b = onDisc(fromX + byX, fromY + byY);
        if (a == null || b == null) return;
        double most = distance; // near the horizon a small drag would cross the galaxy
        double dx = Math.max(-most, Math.min(most, a[0] - b[0])), dy = Math.max(-most, Math.min(most, a[1] - b[1]));
        look(toX + dx, toY + dy, 0);
        double out = Math.hypot(x + dx, y + dy), k = out > limit ? limit / out : 1;
        x = (x + dx) * k;
        y = (y + dy) * k;
    }

    /** Eases on by some seconds. */
    public void step(double seconds) {
        double k = 1 - Math.exp(-RATE * Math.max(0, seconds));
        x += (toX - x) * k;
        y += (toY - y) * k;
        h += (toH - h) * k;
        distance *= Math.pow(toDistance / distance, k);
        turn += (toTurn - turn) * k;
        tip += (toTip - tip) * k;
        aim();
    }

    /** Arrives at once. */
    public void settle() {
        x = toX;
        y = toY;
        h = toH;
        distance = toDistance;
        turn = toTurn;
        tip = toTip;
        aim();
    }

    private double clamp(double d) {
        return Math.max(closest, Math.min(furthest, d));
    }

    // ---- where things are -------------------------------------------------------------------------------------

    public double distance() { return distance; }

    /** How far off it is going to stand. */
    public double goal() { return toDistance; }

    /** Where it is going to look. */
    public double goalX() { return toX; }

    public double goalY() { return toY; }

    /** How far a place on the disc is from what it is looking at now. */
    public double from(double px, double py) {
        return Math.hypot(px - x, py - y);
    }

    /** How far round a heading on the disc is from straight away from the viewer, in degrees: a right turn is positive. */
    public double bearing(double dx, double dy) {
        return Math.toDegrees(Math.atan2(dx * cosT + dy * sinT, dx * sinT - dy * cosT));
    }

    public Spot spot(double px, double py, double ph) {
        double dx = px - x, dy = py - y, dh = ph - h;
        double right = dx * cosT + dy * sinT, away = dx * sinT - dy * cosT;
        double depth = distance + away * cosP - dh * sinP;
        double d = Math.max(depth, 1e-6);
        return new Spot(focal * right / d, -focal * (away * sinP + dh * cosP) / d, depth);
    }

    /** How many pixels one unit is, this far from the eye. */
    public double scale(double depth) {
        return focal / Math.max(depth, 1e-6);
    }

    /** The place on the disc (h = 0) under a screen place, or null above the horizon. */
    public double[] onDisc(double sx, double sy) {
        // The ray from the eye, in units along right, up the screen, and away.
        double r = sx / focal, u = -sy / focal;
        double down = sinP - u * cosP; // how fast it falls to the disc
        if (down < 1e-3) return null;
        double height = h + distance * sinP, t = height / down;
        double away = t * (cosP + u * sinP) - distance * cosP, right = t * r;
        return new double[]{x + right * cosT + away * sinT, y + right * sinT - away * cosT};
    }

    /** A direction in the galaxy as the viewer sees it: right, up the screen, and towards the viewer. */
    public double[] facing(double dx, double dy, double dh) {
        double right = dx * cosT + dy * sinT, away = dx * sinT - dy * cosT;
        return new double[]{right, away * sinP + dh * cosP, dh * sinP - away * cosP};
    }

    /** Its way right, up and on, each as x, height and y, which is how the Deep counts: for drawing what has a true shape. */
    public double[][] axes() {
        return new double[][]{{cosT, 0, sinT}, {sinT * sinP, cosP, -cosT * sinP}, {sinT * cosP, -sinP, -cosT * cosP}};
    }

    /** Where the eye is, as x, height and y. */
    public double[] eye() {
        double[] on = axes()[2];
        return new double[]{x - on[0] * distance, h - on[1] * distance, y - on[2] * distance};
    }

    /** How many pixels a thing across is for each unit of it, one unit off. */
    public double focal() { return focal; }

    /** How far round the view is turned, in radians. */
    public double turned() { return turn; }

    /** What it is looking at now. */
    public double lookX() { return x; }

    public double lookY() { return y; }

    /** How far the view is tipped down, in degrees. */
    public double tipDegrees() {
        return Math.toDegrees(Math.atan2(sinP, cosP));
    }
}
