package dev.primordia.core.genome;

import dev.primordia.core.anim.Vec3;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.zip.Deflater;
import java.util.zip.Inflater;

/**
 * A creature's design as a line of text that can be copied, sent to a friend and pasted into the editor. It
 * carries the look only: spine, body build, parts and paint. Who made a creature, its generation and the DNA
 * spent on it stay with the body the code is pasted onto, and the server checks and prices a pasted design like
 * any other edit, so a code can't grant parts, stats or DNA.
 *
 * <p>The code is {@link #PREFIX} then URL-safe base64 of the deflated design text. Reading is strict about size
 * and shape, because a code can come from anywhere.
 */
public final class ShareCode {
    private ShareCode() {}

    public static final String PREFIX = "PRIMORDIA1:";
    /** Longest code read, in characters, and the largest design text it may unpack to, in bytes. */
    static final int MAX_CODE = 8192, MAX_TEXT = 16384;
    static final int MAX_SEGMENTS = 8, MAX_PARTS = 64;

    public static String encode(Genome g) {
        StringBuilder b = new StringBuilder();
        b.append("L ").append(num(g.spineLength())).append('\n');
        BodyBuild bb = g.build();
        b.append("B ").append(num(bb.depth())).append(' ').append(num(bb.headWide())).append(' ').append(num(bb.headTall())).append('\n');
        Paint pt = g.paint();
        b.append("C ").append(Integer.toHexString(pt.base() & 0xFFFFFF)).append(' ').append(Integer.toHexString(pt.accent() & 0xFFFFFF)).append(' ')
                .append(Integer.toHexString(pt.detail() & 0xFFFFFF)).append(' ').append(pt.pattern()).append('\n');
        for (SpineSegment s : g.segments())
            b.append("S ").append(num(s.t())).append(' ').append(num(s.radius())).append(' ').append(num(s.pitchDeg()))
                    .append(s.depth() == 1 ? "" : " " + num(s.depth())).append('\n');
        for (PartPlacement p : g.parts()) {
            PartShape sh = p.shape();
            Vec3 o = p.offset() == null ? Vec3.ZERO : p.offset();
            b.append("P ").append(p.partId()).append(' ').append(num(p.seg())).append(' ').append(num(p.angleDeg())).append(' ')
                    .append(num(o.x())).append(' ').append(num(o.y())).append(' ').append(num(o.z())).append(' ')
                    .append(num(p.scale())).append(' ').append(p.mirror() ? 1 : 0).append(' ')
                    .append(num(sh.length())).append(' ').append(num(sh.width())).append(' ').append(num(sh.bend())).append(' ')
                    .append(num(sh.pitch())).append(' ').append(num(sh.yaw())).append(' ').append(num(sh.roll())).append('\n');
        }
        byte[] text = b.toString().getBytes(StandardCharsets.UTF_8);
        Deflater d = new Deflater(Deflater.BEST_COMPRESSION);
        d.setInput(text);
        d.finish();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[1024];
        while (!d.finished()) out.write(buf, 0, d.deflate(buf));
        d.end();
        return PREFIX + Base64.getUrlEncoder().withoutPadding().encodeToString(out.toByteArray());
    }

    /** Whether {@code text} looks like a code at all (so the editor can tell a code from other clipboard text). */
    public static boolean looksLikeCode(String text) {
        return text != null && text.trim().startsWith(PREFIX);
    }

    /**
     * The design in {@code code} put onto {@code onto}: its spine, build, parts and paint, with {@code onto}'s
     * name, id, author, generation and DNA spent. Empty if the code is not one, is damaged or is too big.
     */
    public static Optional<Genome> apply(String code, Genome onto) {
        try {
            if (!looksLikeCode(code)) return Optional.empty();
            String body = code.trim().substring(PREFIX.length());
            if (body.length() > MAX_CODE) return Optional.empty();
            Inflater inf = new Inflater();
            inf.setInput(Base64.getUrlDecoder().decode(body));
            byte[] text = new byte[MAX_TEXT + 1];
            int n = 0;
            while (!inf.finished() && n <= MAX_TEXT) {
                int got = inf.inflate(text, n, text.length - n);
                if (got == 0 && (inf.needsInput() || inf.needsDictionary())) break;
                n += got;
            }
            boolean whole = inf.finished();
            inf.end();
            if (!whole || n > MAX_TEXT) return Optional.empty();

            double length = Double.NaN;
            BodyBuild build = BodyBuild.DEFAULT;
            Paint paint = null;
            List<SpineSegment> segs = new ArrayList<>();
            List<PartPlacement> parts = new ArrayList<>();
            for (String line : new String(text, 0, n, StandardCharsets.UTF_8).split("\n")) {
                if (line.isEmpty()) continue;
                String[] f = line.split(" ");
                switch (f[0]) {
                    case "L" -> length = d(f, 1);
                    case "B" -> build = new BodyBuild(d(f, 1), d(f, 2), d(f, 3));
                    case "C" -> {
                        if (f.length != 5 || !f[4].matches("[a-z0-9_:./-]{1,64}")) return Optional.empty();
                        paint = new Paint(Integer.parseInt(f[1], 16) & 0xFFFFFF, Integer.parseInt(f[2], 16) & 0xFFFFFF,
                                Integer.parseInt(f[3], 16) & 0xFFFFFF, f[4]);
                    }
                    case "S" -> {
                        if (segs.size() >= MAX_SEGMENTS) return Optional.empty();
                        // The depth is left off when it is 1, and codes from before vertebrae had one never carry it.
                        segs.add(new SpineSegment(d(f, 1), d(f, 2), d(f, 3), f.length > 4 ? d(f, 4) : 1));
                    }
                    case "P" -> {
                        if (parts.size() >= MAX_PARTS || f.length != 15 || !f[1].matches("[a-z0-9_.-]{1,64}:[a-z0-9_./-]{1,64}")) return Optional.empty();
                        parts.add(new PartPlacement(f[1], d(f, 2), d(f, 3), new Vec3(d(f, 4), d(f, 5), d(f, 6)), d(f, 7), f[8].equals("1"),
                                new PartShape(d(f, 9), d(f, 10), d(f, 11), d(f, 12), d(f, 13), d(f, 14))));
                    }
                    default -> { return Optional.empty(); }
                }
            }
            if (Double.isNaN(length) || paint == null || segs.size() < 2) return Optional.empty();
            return Optional.of(new Genome(onto.format(), onto.id(), onto.name(), onto.author(), segs, length, parts, paint,
                    onto.generation(), onto.dnaSpent(), build));
        } catch (RuntimeException | java.util.zip.DataFormatException e) {
            return Optional.empty();
        }
    }

    private static double d(String[] f, int i) {
        double v = Double.parseDouble(f[i]);
        if (!Double.isFinite(v)) throw new NumberFormatException("not finite");
        return v;
    }

    /** Short and exact enough: four decimals, no trailing zeros. */
    private static String num(double v) {
        String s = String.format(Locale.ROOT, "%.4f", v);
        s = s.replaceAll("0+$", "");
        if (s.endsWith(".")) s = s.substring(0, s.length() - 1);
        return s.equals("-0") ? "0" : s;
    }
}
