package dev.primordia.core.battle;

/** How a group stands. Each member has a place in it, and walks to that. */
public enum Shape {
    /** Two ranks: what everyone does unless told otherwise. */
    LINE(1.5, 2, 1),
    /** Shoulder to shoulder at half speed. It can't be pushed through, and the shielded lock their shields in it. */
    TIGHT(1.1, 2, 0.5),
    /** Three blocks apart: takes half as many hits from shots, and is weak to a charge. */
    LOOSE(3, 2, 1),
    /** A point that breaks a line it hits, weak at the sides. */
    WEDGE(1.6, 0, 1),
    /** All round, facing out. It has no side and no rear, walks at half speed, and can't charge or lock shields. */
    RING(1.3, 0, 0.5);

    /** Fewer than this can't stand in a ring. */
    public static final int RING_LEAST = 8;

    /** Blocks from one member to the next, for a body a block wide or less. */
    public final double apart;
    public final double pace;
    private final int ranks;

    Shape(double apart, int ranks, double pace) {
        this.apart = apart;
        this.ranks = ranks;
        this.pace = pace;
    }

    /** How far apart members of this width stand. */
    public double apart(double body) {
        return Math.max(apart, apart + body - 1);
    }

    /** How wide a group of {@code n} stands if it has the room. */
    public double width(int n, double body) {
        double a = apart(body);
        return switch (this) {
            case WEDGE -> a * Math.ceil(Math.sqrt(n * 2));
            case RING -> 2 * radius(n, body);
            default -> a * Math.max(1, Math.ceil(n / (double) ranks) - 1);
        };
    }

    double radius(int n, double body) {
        return Math.max(2, n * apart(body) / (2 * Math.PI));
    }

    /**
     * Where everyone stands: for each place, how far to the left of the middle and how far to the front, the first rank first.
     *
     * @param deep  how long a member is: the ranks stand that much further apart
     * @param width the widest it may be; 0 for as wide as it likes
     */
    public double[][] places(int n, double body, double deep, double width) {
        double[][] out = new double[n][2];
        double a = apart(body), back = apart(Math.max(body, deep));
        if (this == RING) {
            double r = radius(n, body);
            for (int i = 0; i < n; i++) {
                double w = Math.PI * 2 * i / Math.max(1, n);
                out[i][0] = Math.sin(w) * r;
                out[i][1] = Math.cos(w) * r;
            }
            return out;
        }
        if (this == WEDGE) {
            int i = 0;
            for (int rank = 0; i < n; rank++) for (int f = 0; f <= rank && i < n; f++, i++) {
                out[i][0] = middle(f) * a + (rank % 2 == 0 ? 0 : a / 2);
                out[i][1] = -rank * back * 0.9;
            }
            return out;
        }
        int files = Math.max(1, (int) Math.ceil(n / (double) ranks));
        if (width > 0) files = Math.max(1, Math.min(n, (int) Math.floor(width / a) + 1));
        for (int i = 0; i < n; i++) {
            int rank = i / files, in = Math.min(files, n - rank * files), f = i % files;
            out[i][0] = (f - (in - 1) / 2.0) * a + (this == LINE && rank % 2 == 1 && in == files ? a * 0.3 : 0);
            out[i][1] = -rank * back;
        }
        return out;
    }

    /** 0, 1, -1, 2, -2 and so on. */
    private static int middle(int i) {
        return (i + 1) / 2 * (i % 2 == 0 ? -1 : 1);
    }
}
