package dev.primordia.core;

import dev.primordia.core.arena.LairMapArt;
import dev.primordia.core.arena.LairMapArt.Ground;
import dev.primordia.core.crown.Crown;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.util.Locale;

/**
 * Every apex lair map as the game puts it together, on a made-up stretch of each land: {@code ./gradlew lairMapPreview} writes them to
 * build/lair-maps, one pixel for one of the map's, and all in one picture.
 */
public final class LairMapPreview {
    private LairMapPreview() {}

    private static final int TIMES = 3, ACROSS = 4, GAP = 12;

    public static void main(String[] args) throws IOException {
        File to = new File(args.length > 0 ? args[0] : "build/lair-maps");
        to.mkdirs();
        int cell = LairMapArt.SIZE * TIMES + GAP, n = 0;
        BufferedImage all = new BufferedImage(ACROSS * cell + GAP, 3 * cell + GAP, BufferedImage.TYPE_INT_RGB);
        var g = all.createGraphics();
        g.setColor(new java.awt.Color(0x3A403C));
        g.fillRect(0, 0, all.getWidth(), all.getHeight());
        for (Crown.Land land : Crown.Land.values()) {
            BufferedImage one = new BufferedImage(LairMapArt.SIZE, LairMapArt.SIZE, BufferedImage.TYPE_INT_ARGB);
            one.setRGB(0, 0, LairMapArt.SIZE, LairMapArt.SIZE, LairMapArt.compose(art(land), country(land), 7), 0, LairMapArt.SIZE);
            ImageIO.write(one, "png", new File(to, land.name().toLowerCase(Locale.ROOT) + "_map.png"));
            g.drawImage(one, GAP + n % ACROSS * cell, GAP + n / ACROSS * cell, LairMapArt.SIZE * TIMES, LairMapArt.SIZE * TIMES, null);
            n++;
        }
        ImageIO.write(all, "png", new File(to, "preview.png"));
    }

    static int[] art(Crown.Land land) throws IOException {
        try (var in = LairMapPreview.class.getResourceAsStream("/assets/primordia/textures/map/lair/" + land.name().toLowerCase(Locale.ROOT) + ".png")) {
            BufferedImage i = ImageIO.read(in);
            if (i.getWidth() != LairMapArt.WIDE || i.getHeight() != LairMapArt.HIGH) throw new IOException(land + ": " + i.getWidth() + "x" + i.getHeight());
            return i.getRGB(0, 0, i.getWidth(), i.getHeight(), null, 0, i.getWidth());
        }
    }

    /** What is likely to lie round a lair of this land: itself, a neighbour, high ground and low. */
    private static Ground[] country(Crown.Land land) {
        Ground[] g = switch (land) {
            case PLAINS -> new Ground[]{Ground.PLAINS, Ground.FOREST, Ground.HILLS, Ground.WATER};
            case FOREST -> new Ground[]{Ground.FOREST, Ground.PLAINS, Ground.TAIGA, Ground.WATER};
            case SAVANNA -> new Ground[]{Ground.SAVANNA, Ground.PLAINS, Ground.DESERT, Ground.WATER};
            case HILLS -> new Ground[]{Ground.HILLS, Ground.TAIGA, Ground.PEAKS, Ground.WATER};
            case COAST -> new Ground[]{Ground.BEACH, Ground.PLAINS, Ground.FOREST, Ground.WATER};
            case DESERT -> new Ground[]{Ground.DESERT, Ground.SAVANNA, Ground.BADLANDS, Ground.WATER};
            case SWAMP -> new Ground[]{Ground.SWAMP, Ground.FOREST, Ground.PLAINS, Ground.WATER};
            case SNOWY -> new Ground[]{Ground.SNOW, Ground.SNOW_WOOD, Ground.PEAKS, Ground.ICE};
            case JUNGLE -> new Ground[]{Ground.JUNGLE, Ground.FOREST, Ground.HILLS, Ground.WATER};
            case BADLANDS -> new Ground[]{Ground.BADLANDS, Ground.DESERT, Ground.SAVANNA, Ground.WATER};
            case CAVES -> new Ground[]{Ground.TAIGA, Ground.HILLS, Ground.PEAKS, Ground.WATER};
            case REEF -> new Ground[]{Ground.REEF, Ground.WATER, Ground.WATER, Ground.BEACH};
        };
        int s = land.ordinal() * 13 + 5, n = LairMapArt.LAND / 2;
        Ground[] rough = new Ground[n * n];
        for (int y = 0; y < n; y++) for (int x = 0; x < n; x++) {
            double e = wavy(x, y, s), w = wavy(x + 200, y, s + 3), river = Math.abs(wavy(x, y + 300, s + 7)), far = Math.hypot(x - 32, y - 32);
            Ground at = e < -0.55 && far > 9 ? g[3] : e > 0.55 && far > 8 ? g[2] : w > 0.35 && far > 6 ? g[1] : g[0];
            if (land == Crown.Land.COAST) at = e < -0.1 ? Ground.WATER : e < 0.25 ? Ground.BEACH : w > 0 ? g[1] : g[2];
            else if (land != Crown.Land.REEF && river < 0.045 && far > 5) at = Ground.WATER;
            rough[y * n + x] = at;
        }
        return LairMapArt.finer(rough, n);
    }

    private static double wavy(int x, int y, int s) {
        return (Math.sin(x * 0.09 + s) + Math.sin(y * 0.11 + s * 1.7) + Math.sin((x + y) * 0.07 + s * 2.3) + 0.5 * Math.sin((x - y) * 0.19 + s * 3.1)) / 2.4;
    }
}
