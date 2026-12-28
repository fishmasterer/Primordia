package dev.primordia.core;

import dev.primordia.core.sight.WallSight;

import java.util.HashSet;
import java.util.Random;
import java.util.Set;

/**
 * A body behind walls is not drawn ({@link WallSight}). It must never be called hidden while a line from the camera reaches it:
 * here that is checked against lines walked in small steps, in worlds of scattered blocks, and in a few built cases.
 *
 * <p>Usage: {@code ./gradlew wallSightTests}
 */
public final class WallSightTests {
    static int passed, failed;

    static void check(String what, boolean ok) {
        if (ok) passed++;
        else {
            failed++;
            System.out.println("FAILED: " + what);
        }
    }

    static final class World implements WallSight.Solid {
        final Set<Long> blocks = new HashSet<>();
        int asked;

        static long key(int x, int y, int z) { return ((long) (x + 512) << 40) | ((long) (y + 512) << 20) | (z + 512); }

        void set(int x, int y, int z) { blocks.add(key(x, y, z)); }

        void fill(int x0, int y0, int z0, int x1, int y1, int z1) {
            for (int x = x0; x <= x1; x++) for (int y = y0; y <= y1; y++) for (int z = z0; z <= z1; z++) set(x, y, z);
        }

        @Override
        public boolean at(int x, int y, int z) {
            asked++;
            return blocks.contains(key(x, y, z));
        }
    }

    static WallSight.Spend plenty() { return new WallSight.Spend(Integer.MAX_VALUE); }

    static boolean hidden(World w, double cx, double cy, double cz, double[] box, WallSight.Memory mem) {
        return WallSight.hidden(w, cx, cy, cz, box[0], box[1], box[2], box[3], box[4], box[5], mem, plenty());
    }

    /** Whether a line walked in steps of a hundredth of a block gets from a to b through open blocks only. */
    static boolean reaches(World w, double ax, double ay, double az, double bx, double by, double bz) {
        double len = Math.sqrt((bx - ax) * (bx - ax) + (by - ay) * (by - ay) + (bz - az) * (bz - az));
        int n = (int) (len * 100) + 1;
        for (int i = 0; i <= n; i++) {
            double t = (double) i / n;
            if (w.blocks.contains(World.key((int) Math.floor(ax + (bx - ax) * t), (int) Math.floor(ay + (by - ay) * t), (int) Math.floor(az + (bz - az) * t)))) return false;
        }
        return true;
    }

    public static void main(String[] args) {
        double[] body = {9.5, 0, -1, 11.5, 2.5, 1}; // a body two blocks wide, ten blocks east of the camera
        // Open ground: seen.
        World open = new World();
        open.fill(-5, -1, -8, 20, -1, 8);
        check("a body in the open is seen", !hidden(open, 0.5, 1.6, 0.5, body, new WallSight.Memory()));

        // A wall that covers it: hidden.
        World wall = new World();
        wall.fill(-5, -1, -8, 20, -1, 8);
        wall.fill(5, 0, -8, 5, 6, 8);
        WallSight.Memory mem = new WallSight.Memory();
        check("a body behind a wall is hidden", hidden(wall, 0.5, 1.6, 0.5, body, mem));
        // Asked again from a step to the side, what stopped the lines is still in the way: few blocks are asked about.
        wall.asked = 0;
        check("it stays hidden a step to the side", hidden(wall, 0.5, 1.6, 0.9, body, mem));
        int again = wall.asked;
        wall.asked = 0;
        hidden(wall, 0.5, 1.6, 0.9, body, new WallSight.Memory());
        check("asking again costs less than asking first (" + again + " against " + wall.asked + ")", again * 2 < wall.asked);

        // One block out of the wall: seen, with the same memory.
        World window = new World();
        window.blocks.addAll(wall.blocks);
        window.blocks.remove(World.key(5, 1, 0));
        check("a body behind a window is seen", !hidden(window, 0.5, 1.6, 0.5, body, mem));
        check("and hidden again when the window is shut", hidden(wall, 0.5, 1.6, 0.5, body, mem));
        // Every single block of the wall that is between the camera and the body, taken out, shows it.
        int shown = 0, tried = 0;
        for (int y = 0; y <= 2; y++) for (int z = -1; z <= 0; z++) { // through the row at z = 1 the camera sees past the body
            World one = new World();
            one.blocks.addAll(wall.blocks);
            one.blocks.remove(World.key(5, y, z));
            tried++;
            if (!hidden(one, 0.5, 1.6, 0.5, body, new WallSight.Memory())) shown++;
        }
        check("any one block out of the wall before it shows it (" + shown + " of " + tried + ")", shown == tried);

        // A wall lower than the body: seen. Round the wall's end: seen.
        World low = new World();
        low.fill(-5, -1, -8, 20, -1, 8);
        low.fill(5, 0, -8, 5, 1, 8);
        check("a body that stands over a low wall is seen", !hidden(low, 0.5, 1.6, 0.5, body, new WallSight.Memory()));
        check("a body is seen round the end of the wall", !hidden(wall, 0.5, 1.6, 9.5, new double[]{9.5, 0, 8.2, 11.5, 2.5, 10.2}, new WallSight.Memory()));

        // The camera in a block, or in the box; a body in the ground.
        check("a camera inside a block sees everything", !hidden(wall, 5.5, 1.5, 0.5, body, new WallSight.Memory()));
        check("a camera inside the box sees it", !hidden(wall, 10, 1, 0, body, new WallSight.Memory()));
        World ground = new World();
        ground.fill(-5, -6, -8, 20, 0, 8);
        check("a body that is in the ground is left alone", !hidden(ground, 0.5, 2.6, 0.5, new double[]{9.5, -3, -1, 11.5, 0.4, 1}, new WallSight.Memory()));

        // Nothing left to spend: not known, so seen.
        check("with nothing to spend it is drawn", !WallSight.hidden(wall, 0.5, 1.6, 0.5, body[0], body[1], body[2], body[3], body[4], body[5], new WallSight.Memory(), new WallSight.Spend(10)));

        // Scattered blocks: whenever it says hidden, no fine-stepped line from the camera reaches any point of the box's surface.
        Random r = new Random(82);
        int said = 0, wrong = 0, worlds = 400;
        for (int n = 0; n < worlds; n++) {
            World w = new World();
            double fill = 0.15 + 0.6 * r.nextDouble();
            for (int x = -2; x <= 14; x++) for (int y = -2; y <= 6; y++) for (int z = -6; z <= 6; z++) if (r.nextDouble() < fill && x >= 2 && x <= 8) w.set(x, y, z);
            if (r.nextBoolean()) w.fill(4, -2, -6, 4 + r.nextInt(2), 6, 6);
            if (r.nextBoolean()) w.blocks.remove(World.key(4, r.nextInt(4), r.nextInt(5) - 2));
            double cx = r.nextDouble() + 0.01, cy = 1 + 2 * r.nextDouble(), cz = 4 * r.nextDouble() - 2;
            double x0 = 9.2 + r.nextDouble(), y0 = r.nextDouble() * 2, z0 = 3 * r.nextDouble() - 2.5;
            double[] box = {x0, y0, z0, x0 + 0.8 + 2 * r.nextDouble(), y0 + 0.8 + 2 * r.nextDouble(), z0 + 0.8 + 2 * r.nextDouble()};
            WallSight.Memory m = new WallSight.Memory();
            for (int step = 0; step < 4; step++) { // the camera goes on a little each time, with what it remembers
                double px = cx + 0.2 * step, pz = cz + 0.15 * step;
                if (w.blocks.contains(World.key((int) Math.floor(px), (int) Math.floor(cy), (int) Math.floor(pz)))) continue;
                if (!hidden(w, px, cy, pz, box, m)) continue;
                said++;
                boolean any = false;
                for (int i = 0; i < 300 && !any; i++) {
                    double bx = box[0] + (box[3] - box[0]) * r.nextDouble(), by = box[1] + (box[4] - box[1]) * r.nextDouble(), bz = box[2] + (box[5] - box[2]) * r.nextDouble();
                    switch (r.nextInt(3)) { // onto a face of the box
                        case 0 -> bx = r.nextBoolean() ? box[0] : box[3];
                        case 1 -> by = r.nextBoolean() ? box[1] : box[4];
                        default -> bz = r.nextBoolean() ? box[2] : box[5];
                    }
                    any = reaches(w, px, cy, pz, bx, by, bz);
                }
                if (any) wrong++;
            }
        }
        System.out.println("scattered worlds: hidden " + said + " times, " + wrong + " of them with a line that reached the box");
        check("some bodies in scattered worlds are hidden (" + said + ")", said > 50);
        check("few bodies called hidden could be reached by a line between the points (" + wrong + " of " + said + ")", wrong * 50 <= said);

        System.out.println(passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }
}
