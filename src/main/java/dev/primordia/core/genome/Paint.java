package dev.primordia.core.genome;

/** Three RGB colours (0xRRGGBB) and a pattern id. */
public record Paint(int base, int accent, int detail, String pattern) {
    public static final Paint DEFAULT = new Paint(0x6B5A3E, 0xC9A227, 0x2E2A24, "solid");
}
