package dev.primordia.core.fx;

/**
 * Every drawn effect there is, and the numbers {@code v} each is told. The server says that there is one and the client
 * draws it; a picture made outside the game goes through here as well. Yaws and angles are the game's, in degrees.
 */
public enum ApexFx {
    // The ground.
    /** Where a blow will reach. v: r, yaw, angle (0 all round), inner r. */
    REACH(-1, (p, x, y, z, v, t, s) -> BlockFx.reach(p, x, y, z, v[0], v[1], v[2], v[3], t)),
    /** Something will come down here. v: r, ticks. */
    TARGET(-1, (p, x, y, z, v, t, s) -> BlockFx.target(p, x, y, z, v[0], Math.min(1, t / v[1]), t)),
    /** v: r of the body that lands or leaves, how far it flies. */
    SPLASH(BlockFx.SPLASH_TICKS, (p, x, y, z, v, t, s) -> BlockFx.splash(p, x, y, z, v[0], v[1], t, s)),
    /** v: size. */
    BURST(BlockFx.BURST_TICKS, (p, x, y, z, v, t, s) -> BlockFx.burst(p, x, y, z, v[0], t, s)),
    /** v: from r, to r, ticks, yaw, angle (0 all round), high. A stone stops it. */
    WAVE(v -> v[2] + 24, (p, x, y, z, v, t, s) -> BlockFx.wave(p, x, y, z, v[0], v[1], v[2], v[3], v[4], v[5], t, s)),
    /** v: r, ticks. */
    CLOUD(v -> v[1], (p, x, y, z, v, t, s) -> BlockFx.cloud(p, x, y, z, v[0], v[1], t, s)),
    /** v: yaw, near, far, wide. */
    CRACK(-1, (p, x, y, z, v, t, s) -> BlockFx.crack(p, x, y, z, v[0], v[1], v[2], v[3], t)),
    /** v: yaw, near, far, blocks a tick. */
    FURROW(v -> (v[2] - v[1]) / v[3] + BlockFx.FURROW_ENDS, (p, x, y, z, v, t, s) -> BlockFx.furrow(p, x, y, z, v[0], v[1], v[2], v[3], t, s)),
    /** v: r. */
    MOUND(-1, (p, x, y, z, v, t, s) -> BlockFx.mound(p, x, y, z, v[0], t)),
    /** v: r. */
    VORTEX(-1, (p, x, y, z, v, t, s) -> BlockFx.vortex(p, x, y, z, v[0], t)),

    // Blades.
    /** v: yaw, r, from, to, tilt, high, wide. */
    SLASH(BladeFx.TICKS, (p, x, y, z, v, t, s) -> BladeFx.slash(p, false, x, y, z, v[0], v[1], v[2], v[3], v[4], v[5], v[6], t)),
    /** The same. */
    CLAWS(BladeFx.TICKS, (p, x, y, z, v, t, s) -> BladeFx.slash(p, true, x, y, z, v[0], v[1], v[2], v[3], v[4], v[5], v[6], t)),
    /** v: to where it came from. */
    DASH(BladeFx.TICKS, (p, x, y, z, v, t, s) -> BladeFx.dash(p, x, y, z, v[0], v[1], v[2], t)),
    /** v: 1 for red, a blow is about to come. */
    EYES(-1, (p, x, y, z, v, t, s) -> BladeFx.eyes(p, x, y, z, v.length > 0 && v[0] > 0, t)),
    WATCHED(-1, (p, x, y, z, v, t, s) -> BladeFx.watched(p, x, y, z, t)),

    // Leaves.
    /** v: size. */
    LEAF_BURST(LeafFx.BURST_TICKS, (p, x, y, z, v, t, s) -> LeafFx.burst(p, x, y, z, v[0], t, s)),
    /** v: r, high. */
    LEAF_RING(-1, (p, x, y, z, v, t, s) -> LeafFx.ring(p, x, y, z, v[0], v[1], t)),
    /** v: from r, to r. */
    LEAF_STORM(-1, (p, x, y, z, v, t, s) -> LeafFx.storm(p, x, y, z, v[0], v[1], t)),
    /** v: from r, to r. Blades of light. */
    LEAF_CUTS(BladeFx.TICKS + 3, (p, x, y, z, v, t, s) -> LeafFx.cuts(p, x, y, z, v[0], v[1], t, s)),
    /** v: r, high. Light. */
    MOTES(-1, (p, x, y, z, v, t, s) -> LeafFx.motes(p, x, y, z, v[0], v[1], t)),
    /** v: to where. Light. */
    STREAM(-1, (p, x, y, z, v, t, s) -> LeafFx.stream(p, x, y, z, v[0], v[1], v[2], t)),

    // Out of the ground.
    /** v: yaw it lies across, half its length, where its gap is, how wide that is (0: not known yet). */
    ROW_CRACKS(-1, (p, x, y, z, v, t, s) -> LeafFx.rowCracks(p, x, y, z, v[0], v[1], v[2], v[3], t)),
    ROOT_ROW(LeafFx.ROOT_TICKS + 14, (p, x, y, z, v, t, s) -> LeafFx.rootRow(p, x, y, z, v[0], v[1], v[2], v[3], t, s)),
    /** v: ticks, how wide whom they hold is. */
    SNARE(v -> v[0], (p, x, y, z, v, t, s) -> LeafFx.snare(p, x, y, z, v[0], v[1], t, s)),
    /** Round whoever sees it. v: how strong, 0 to 1. */
    BLIZZARD(-1, (p, x, y, z, v, t, s) -> LeafFx.blizzard(p, x, y, z, t, v[0] * Math.min(1, t / 20))),

    // Fire: Dye.FIRE or Dye.SOUL.
    /** v: r, yaw, angle (0 all round), high. */
    FLAMES(-1, (p, x, y, z, v, t, s) -> FireFx.flames(p, x, y, z, v[0], v[1], v[2], v[3], t)),
    /** v: r, high. */
    SWIRL(-1, (p, x, y, z, v, t, s) -> FireFx.swirl(p, x, y, z, v[0], v[1], t)),
    /** v: r. */
    HAND(FireFx.HAND_TICKS, (p, x, y, z, v, t, s) -> FireFx.hand(p, x, y, z, v[0], t, s)),
    /** v: r, ticks it falls. */
    EMBER(v -> v[1], (p, x, y, z, v, t, s) -> FireFx.ember(p, x, y, z, v[0], v[1], t, s)),
    /** v: r, ticks. */
    PATCH(v -> v[1], (p, x, y, z, v, t, s) -> FireFx.patch(p, x, y, z, v[0], v[1], t, s)),
    /** v: r, how wide to each side of it, high. */
    FIRE_RING(FireFx.RING_TICKS, (p, x, y, z, v, t, s) -> FireFx.ring(p, x, y, z, v[0], v[1], v[2], t, s)),
    /** v: yaw, near, far, blocks a tick. */
    FIRE_LINE(v -> (v[2] - v[1]) / v[3] + FireFx.LINE_STAYS, (p, x, y, z, v, t, s) -> FireFx.line(p, x, y, z, v[0], v[1], v[2], v[3], t, s)),
    /** v: size. */
    SPARKS(FireFx.SPARK_TICKS, (p, x, y, z, v, t, s) -> FireFx.sparks(p, x, y, z, v[0], t, s)),

    // Light.
    /** v: r, from how high it falls. */
    SPOT(-1, (p, x, y, z, v, t, s) -> GleamFx.spot(p, x, y, z, v[0], v[1], t)),
    /** v: r. */
    FLASH(GleamFx.FLASH_TICKS, (p, x, y, z, v, t, s) -> GleamFx.flash(p, x, y, z, v[0], t)),
    /** v: size. */
    SUN(-1, (p, x, y, z, v, t, s) -> GleamFx.sun(p, x, y, z, v[0], t)),
    /** v: r. */
    SUNBURST(GleamFx.SUNBURST_TICKS, (p, x, y, z, v, t, s) -> GleamFx.sunburst(p, x, y, z, v[0], t)),
    /** v: yaw, near, far, high, how strong from 0 to 1. */
    BEAM(-1, (p, x, y, z, v, t, s) -> GleamFx.beam(p, x, y, z, v[0], v[1], v[2], v[3], v[4], t)),
    /** v: size. */
    LURE(-1, (p, x, y, z, v, t, s) -> GleamFx.lure(p, x, y, z, v[0], t)),
    /** v: to where, ticks. */
    CAP_FLIES(v -> v[3], (p, x, y, z, v, t, s) -> GleamFx.capFlies(p, x, y, z, v[0], v[1], v[2], v[3], t)),
    /** v: how near sets it off, 1 once it is ripe. */
    CAP(-1, (p, x, y, z, v, t, s) -> GleamFx.cap(p, x, y, z, v[0], v[1], t)),
    /** v: r. */
    SPORES(GleamFx.SPORE_TICKS, (p, x, y, z, v, t, s) -> GleamFx.spores(p, x, y, z, v[0], t, s)),
    /** v: yaw, near, far, half its width. */
    LANE(-1, (p, x, y, z, v, t, s) -> GleamFx.lane(p, x, y, z, v[0], v[1], v[2], v[3], t)),

    // Wind and snow.
    /** v: yaw, near, reach, angle. */
    GUST(WindFx.GUST_TICKS, (p, x, y, z, v, t, s) -> WindFx.gust(p, x, y, z, v[0], v[1], v[2], v[3], t, s)),
    /** v: yaw, reach, angle. */
    DRAWS(-1, (p, x, y, z, v, t, s) -> WindFx.draws(p, x, y, z, v[0], v[1], v[2], t)),
    /** v: to where, ticks it flies, ticks it sticks there. */
    PLUME(v -> 2 * v[3] + v[4], (p, x, y, z, v, t, s) -> WindFx.plume(p, x, y, z, v[0], v[1], v[2], v[3], v[4], t)),
    /** v: yaw, how far off, half its width, high. */
    SNOWBANK(-1, (p, x, y, z, v, t, s) -> WindFx.snowbank(p, x, y, z, v[0], v[1], v[2], v[3], t)),
    /** v: yaw, near, reach, angle, high, how strong from 0 to 1. */
    BREATH(-1, (p, x, y, z, v, t, s) -> WindFx.breath(p, x, y, z, v[0], v[1], v[2], v[3], v[4], v[5], t)),
    /** v: yaw, near, far, blocks a tick, size. */
    HERD(v -> (v[2] - v[1]) / v[3] + WindFx.HERD_ENDS, (p, x, y, z, v, t, s) -> WindFx.herd(p, x, y, z, v[0], v[1], v[2], v[3], v[4], t, s)),

    // The Miremother.
    /** v: yaw, near, far, ticks. */
    TONGUE_LINE(-1, (p, x, y, z, v, t, s) -> MireFx.tongueLine(p, x, y, z, -Math.sin(Math.toRadians(v[0])), Math.cos(Math.toRadians(v[0])), v[1], v[2], t, v[3])),
    /** v: to its end, and 1 while it pulls. */
    TONGUE(-1, (p, x, y, z, v, t, s) -> MireFx.tongue(p, x, y, z, x + v[0], y + v[1], z + v[2], t, v[3])),
    /** v: how wide. */
    FROTH(-1, (p, x, y, z, v, t, s) -> MireFx.froth(p, x, y, z, v[0], t)),
    BUBBLE(-1, (p, x, y, z, v, t, s) -> MireFx.bubble(p, x, y, z, t, s)),
    /** v: 1 if it harms. */
    POP(MireFx.POP_TICKS, (p, x, y, z, v, t, s) -> MireFx.pop(p, x, y, z, t, v[0] > 0, s)),
    /** v: how wide, yaw, ticks its leap takes. */
    MIRE_SHADOW(-1, (p, x, y, z, v, t, s) -> BlockFx.target(p, x, y, z, v[0], Math.min(1, t / v[2]), t)),
    /** v: r. */
    CROAK_EDGE(-1, (p, x, y, z, v, t, s) -> BlockFx.reach(p, x, y, z, v[0], 0, 0, 0, t)),
    /** v: from r, to r. */
    CROAK(36, (p, x, y, z, v, t, s) -> BlockFx.wave(p, x, y, z, v[0], v[1], 12, 0, 0, 0.9, t, s)),

    // The coast and the hills.
    /** A reef of a shell that nobody is in. v: yaw, how wide. */
    SHELL(-1, (p, x, y, z, v, t, s) -> WreckFx.shell(p, x, y, z, v[0], v[1])),
    /** v: yaw, r, from, to, ticks, r of the body that swings it. */
    ANCHOR(v -> v[4] + WreckFx.ANCHOR_ENDS, (p, x, y, z, v, t, s) -> WreckFx.anchor(p, x, y, z, v[0], v[1], v[2], v[3], v[4], v[5], t)),
    /** v: yaw it rolls, blocks a tick. */
    BARREL(-1, (p, x, y, z, v, t, s) -> WreckFx.barrel(p, x, y, z, v[0], v[1], t)),
    /** A barrel breaks. v: yaw it rolled. */
    STAVES(WreckFx.STAVE_TICKS, (p, x, y, z, v, t, s) -> WreckFx.staves(p, x, y, z, v[0], t, s)),
    /** Something rolled up in its own slates. v: yaw, how high, blocks a tick. */
    BALL(-1, (p, x, y, z, v, t, s) -> WreckFx.slateBall(p, x, y, z, v[0], v[1], v[2], t)),
    /** v: to where, ticks it flies, ticks it sticks there. */
    SLATE(v -> v[3] + v[4], (p, x, y, z, v, t, s) -> WreckFx.slate(p, x, y, z, v[0], v[1], v[2], v[3], v[4], t, s)),
    /** Rocks that roll outwards all round. v: from r, to r, ticks. A stone stops them. */
    ROCKS(v -> v[2] + WreckFx.ROCK_ENDS, (p, x, y, z, v, t, s) -> WreckFx.rocks(p, x, y, z, v[0], v[1], v[2], t, s)),
    /** A player's own anchor, which stands where they dropped it. v: yaw, 1 while it is there and 0 to take it away. */
    MOORED(-1, (p, x, y, z, v, t, s) -> WreckFx.moored(p, x, y, z, v[0], t));

    /** One that stands there for minutes is told of this seldom, ticks, and is gone when it hasn't been for {@link #MOORED_GONE}. */
    public static final int MOORED_EVERY = 20, MOORED_GONE = 50;

    private interface Drawn { void draw(FxPen pen, double x, double y, double z, float[] v, double age, int seed); }

    private interface Life { double ticks(float[] v); }

    /** The most numbers any of them is told. */
    public static final int MOST = 7;

    /** Whether it is there for as long as it is told of, and not for a time of its own. */
    public final boolean lasts;
    private final Life life;
    private final Drawn drawn;

    ApexFx(int ticks, Drawn drawn) {
        this.lasts = ticks < 0;
        this.life = v -> ticks;
        this.drawn = drawn;
    }

    ApexFx(Life life, Drawn drawn) {
        this.lasts = false;
        this.life = life;
        this.drawn = drawn;
    }

    /** How long one that doesn't last goes on, ticks. */
    public double ticks(float[] v) { return life.ticks(v); }

    /** Whether a stone in its way stops it, so it is worth knowing how far the way is open. */
    public boolean stopped() { return this == WAVE || this == ROCKS; }

    /** Its numbers with every way they name turned by {@code yaw}. */
    public float[] turned(float[] v, double yaw) {
        int at = switch (this) {
            case CRACK, FURROW, SLASH, CLAWS, ROW_CRACKS, ROOT_ROW, TONGUE_LINE, FIRE_LINE, BEAM, LANE, GUST, DRAWS, SNOWBANK, BREATH, HERD, SHELL, ANCHOR, BARREL, STAVES, BALL, MOORED -> 0;
            case REACH, MIRE_SHADOW, FLAMES -> 1;
            case WAVE -> 3;
            default -> -1;
        };
        float[] out = v.clone();
        if (at >= 0 && at < v.length) out[at] += (float) yaw;
        if (this == DASH || this == STREAM || this == TONGUE || this == CAP_FLIES || this == PLUME || this == SLATE) {
            double c = Math.cos(Math.toRadians(yaw)), n = Math.sin(Math.toRadians(yaw));
            out[0] = (float) (v[0] * c - v[2] * n);
            out[2] = (float) (v[2] * c + v[0] * n);
        }
        return out;
    }

    /** @param v at least as many numbers as it is told; @param open see {@link FxPen#open} */
    public void draw(FxPen pen, Dye dye, double x, double y, double z, float[] v, double age, int seed, double[] open) {
        pen.dye = dye;
        pen.open = open;
        drawn.draw(pen, x, y, z, v, age, seed);
        pen.open = null;
    }
}
