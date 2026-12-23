package dev.primordia.core.voyage.ship;

import dev.primordia.core.voyage.ship.RideRules.Place;

/**
 * A ship's way between the server's messages, as its windows show it. Messages come every {@link RideRules#EVERY} ticks and
 * not evenly, so going straight from one to the next stops short when one is late and turns in steps. This goes from one
 * to the next, and a {@link Glide} takes the corners off. Pure, so that is tested.
 */
public final class RideTrack {
    private final Glide glide = new Glide();
    private Place from, to, was, is;
    private int age;

    /** It starts here, or was moved here and didn't fly. */
    public RideTrack(Place at) {
        from = to = was = is = at;
    }

    /** The server's word on where it is now. */
    public void tell(Place next) {
        double dx = next.x() - to.x(), dy = next.y() - to.y(), dz = next.z() - to.z();
        if (dx * dx + dy * dy + dz * dz > RideRules.JUMP * RideRules.JUMP) {
            glide.letGo();
            from = to = was = is = next;
        } else {
            from = aim();
            to = next;
        }
        age = 0;
    }

    private Place aim() {
        return RideRules.between(from, to, age / (double) RideRules.EVERY);
    }

    public void tick() {
        age++;
        was = is;
        Place aim = aim();
        glide.to(new double[]{is.x(), is.y(), is.z(), is.yaw()}, aim.x(), aim.y(), aim.z(), aim.yaw());
        double[] at = glide.step();
        is = new Place(at[0], at[1], at[2], (float) at[3]);
    }

    /** Where it is drawn, this far into the tick. */
    public Place place(float partial) {
        return RideRules.between(was, is, partial);
    }

    /** Where it was drawn a tick ago, and is now. */
    public Place was() {
        return was;
    }

    public Place is() {
        return is;
    }

    /** Where the server last said it was. */
    public Place told() {
        return to;
    }
}
