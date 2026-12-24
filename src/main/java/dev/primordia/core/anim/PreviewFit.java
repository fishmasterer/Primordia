package dev.primordia.core.anim;

import java.util.List;

/**
 * Fits a posed body into a flat GUI box (the inventory's player preview): how big to draw it and which point to turn
 * it about, from the real corners of every part, so tall, wide and long bodies all fit whole and centred.
 *
 * <p>The fit holds for every view the preview can turn to (yaw within {@code yawSwing} and pitch within
 * {@code pitchSwing} degrees of the base view),
 * so the body never grows, shrinks or slides as the mouse moves.
 *
 * <p>View convention, matching the GUI pose stack: the point turned about is subtracted, rig x is mirrored (rig +x is
 * the creature's right, Minecraft -x), then the body is turned {@code yaw} degrees about Y and tipped {@code -pitch}
 * degrees about X (JOML's {@code rotationDegrees}).
 */
public final class PreviewFit {
    private PreviewFit() {}

    /**
     * @param scale  GUI pixels per rig unit
     * @param centre the rig-space point to put at the box's middle (and turn the body about)
     */
    public record Fit(double scale, Vec3 centre) {}

    /** Steps between the sampled views, in degrees. */
    static final double STEP = 4;

    /**
     * @param boxes  the posed body
     * @param width  box width in pixels
     * @param height box height in pixels
     * @param margin empty pixels to keep on every side
     * @param yaw    base view yaw in degrees
     * @param pitch  base view pitch in degrees
     * @param yawSwing   how far either way the body may turn from the base yaw, in degrees
     * @param pitchSwing how far either way the view may tip from the base pitch, in degrees
     */
    public static Fit fit(List<OrientedBox> boxes, double width, double height, double margin, double yaw, double pitch,
                          double yawSwing, double pitchSwing) {
        if (boxes.isEmpty()) return new Fit(1, Vec3.ZERO);
        double minX = Double.MAX_VALUE, minY = Double.MAX_VALUE, minZ = Double.MAX_VALUE;
        double maxX = -Double.MAX_VALUE, maxY = -Double.MAX_VALUE, maxZ = -Double.MAX_VALUE;
        Vec3[] pts = new Vec3[boxes.size() * 8];
        int n = 0;
        for (OrientedBox b : boxes) {
            for (int i = 0; i < 8; i++) {
                Vec3 p = b.corner(i);
                pts[n++] = p;
                minX = Math.min(minX, p.x()); maxX = Math.max(maxX, p.x());
                minY = Math.min(minY, p.y()); maxY = Math.max(maxY, p.y());
                minZ = Math.min(minZ, p.z()); maxZ = Math.max(maxZ, p.z());
            }
        }
        Vec3 c = new Vec3((minX + maxX) / 2, (minY + maxY) / 2, (minZ + maxZ) / 2);
        double halfW = 1e-6, halfH = 1e-6;
        int ys = Math.max(1, (int) Math.ceil(yawSwing / STEP)), ps = Math.max(1, (int) Math.ceil(pitchSwing / STEP));
        for (int iy = -ys; iy <= ys; iy++) {
            double a = Math.toRadians(yaw + yawSwing * iy / ys);
            double ca = Math.cos(a), sa = Math.sin(a);
            for (int ip = -ps; ip <= ps; ip++) {
                double t = Math.toRadians(-(pitch + pitchSwing * ip / ps));
                double ct = Math.cos(t), st = Math.sin(t);
                for (int k = 0; k < n; k++) {
                    Vec3 p = pts[k];
                    double x = -(p.x() - c.x()), y = p.y() - c.y(), z = p.z() - c.z();
                    double x1 = ca * x + sa * z, z1 = -sa * x + ca * z;
                    double y2 = ct * y - st * z1;
                    halfW = Math.max(halfW, Math.abs(x1));
                    halfH = Math.max(halfH, Math.abs(y2));
                }
            }
        }
        double room = Math.max(1e-3, Math.min((width / 2 - margin) / halfW, (height / 2 - margin) / halfH));
        return new Fit(room, c);
    }
}
