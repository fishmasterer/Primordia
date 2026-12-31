package dev.primordia.core.editor;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageTypeSpecifier;
import javax.imageio.ImageWriter;
import javax.imageio.metadata.IIOMetadata;
import javax.imageio.metadata.IIOMetadataNode;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.OutputStream;
import java.util.List;

/**
 * A clip of a creature turning about once, as a GIF that never ends: Spore's movies in the size a chat takes. No Minecraft
 * imports.
 */
public final class Clip {
    private Clip() {}

    /** How many pictures there are in a turn, and how long each stays, in hundredths of a second: three seconds in all. */
    public static final int FRAMES = 50, DELAY = 6;
    /** As wide as it is written. */
    public static final int WIDTH = 480;

    /** How far round the picture {@code i} is seen from, in degrees. */
    public static double turn(int i) { return 360.0 * i / FRAMES; }

    /** The height that goes with a width, for a window of this shape. */
    public static int height(int width, int windowWidth, int windowHeight) {
        return Math.max(1, (int) Math.round((double) width * windowHeight / Math.max(1, windowWidth)));
    }

    /** A picture made smaller, each pixel the mean of those it covers. Colours are 0xRRGGBB. */
    public static int[] smaller(int[] rgb, int w, int h, int toW, int toH) {
        int[] out = new int[toW * toH];
        for (int y = 0; y < toH; y++) for (int x = 0; x < toW; x++) {
            int x0 = (int) ((long) x * w / toW), x1 = Math.max(x0 + 1, (int) ((long) (x + 1) * w / toW)), y0 = (int) ((long) y * h / toH), y1 = Math.max(y0 + 1, (int) ((long) (y + 1) * h / toH));
            long r = 0, g = 0, b = 0;
            for (int j = y0; j < y1; j++) for (int i = x0; i < x1; i++) {
                int c = rgb[j * w + i];
                r += c >> 16 & 0xFF;
                g += c >> 8 & 0xFF;
                b += c & 0xFF;
            }
            int n = (x1 - x0) * (y1 - y0);
            out[y * toW + x] = (int) (r / n) << 16 | (int) (g / n) << 8 | (int) (b / n);
        }
        return out;
    }

    /** Writes the pictures, all {@code w} by {@code h}, one after the other. */
    public static void write(List<int[]> pictures, int w, int h, OutputStream to) throws IOException {
        ImageWriter writer = ImageIO.getImageWritersByFormatName("gif").next();
        try (var out = ImageIO.createImageOutputStream(to)) {
            writer.setOutput(out);
            writer.prepareWriteSequence(null);
            for (int[] rgb : pictures) {
                BufferedImage image = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
                image.setRGB(0, 0, w, h, rgb, 0, w);
                writer.writeToSequence(new IIOImage(image, null, timed(writer, image)), null);
            }
            writer.endWriteSequence();
        } finally {
            writer.dispose();
        }
    }

    private static IIOMetadata timed(ImageWriter writer, BufferedImage image) throws IOException {
        IIOMetadata data = writer.getDefaultImageMetadata(ImageTypeSpecifier.createFromRenderedImage(image), null);
        String format = data.getNativeMetadataFormatName();
        IIOMetadataNode root = (IIOMetadataNode) data.getAsTree(format);
        IIOMetadataNode control = child(root, "GraphicControlExtension");
        control.setAttribute("disposalMethod", "none");
        control.setAttribute("userInputFlag", "FALSE");
        control.setAttribute("transparentColorFlag", "FALSE");
        control.setAttribute("transparentColorIndex", "0");
        control.setAttribute("delayTime", Integer.toString(DELAY));
        IIOMetadataNode loop = new IIOMetadataNode("ApplicationExtension");
        loop.setAttribute("applicationID", "NETSCAPE");
        loop.setAttribute("authenticationCode", "2.0");
        loop.setUserObject(new byte[]{1, 0, 0}); // over and over
        child(root, "ApplicationExtensions").appendChild(loop);
        data.setFromTree(format, root);
        return data;
    }

    private static IIOMetadataNode child(IIOMetadataNode root, String name) {
        for (int i = 0; i < root.getLength(); i++) if (root.item(i).getNodeName().equalsIgnoreCase(name)) return (IIOMetadataNode) root.item(i);
        IIOMetadataNode made = new IIOMetadataNode(name);
        root.appendChild(made);
        return made;
    }
}
