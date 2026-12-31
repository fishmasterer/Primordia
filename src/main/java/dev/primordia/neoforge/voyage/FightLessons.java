package dev.primordia.neoforge.voyage;

import dev.primordia.core.voyage.ShipPart;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/**
 * What ship fights ask of a pilot, each brought in once, at the moment it first matters: one line that says what to do, and one that
 * says what it did the first time they do it. Kept among what the player has learnt of ships ({@link ShipLessons}).
 */
public final class FightLessons {
    private FightLessons() {}

    public enum Lesson {
        /** Their shield ran out: power to it, and break off until it is back. */
        SHIELD,
        /** A ship gave up: take its offer or finish it. */
        TERMS,
        /** They fire a cannon at a raised shield, with a Beam aboard. */
        BEAM,
        /** A ship's shield is down, with a Static lance aboard. */
        LANCE,
        /** Raiders over a colony: the one with the stolen spice comes first. */
        RAID;

        private String key(boolean done) {
            return "fight:" + name().toLowerCase(Locale.ROOT) + (done ? ":done" : "");
        }

        private String text(boolean done) {
            return "voyage.fight." + name().toLowerCase(Locale.ROOT) + (done ? ".done" : "");
        }
    }

    private static boolean learn(ServerPlayer p, String key) {
        Voyage.Data d = Voyage.Data.get(p.server);
        if (d.learnt(p.getUUID()).contains(key)) return false;
        Set<String> all = new HashSet<>(d.learnt(p.getUUID()));
        all.add(key);
        d.learnt(p.getUUID(), all);
        return true;
    }

    /** Says what to do, the first time only. */
    static void show(ServerPlayer p, Lesson l) {
        if (Voyage.Data.get(p.server).learnt(p.getUUID()).contains(l.key(true)) || !learn(p, l.key(false))) return;
        Object[] keys = switch (l) {
            case LANCE -> new Object[]{Component.keybind("key.primordia.mark")};
            case SHIELD -> new Object[]{Component.keybind("key.primordia.power_right"), Component.keybind("key.primordia.power_more")};
            default -> new Object[0];
        };
        Notify.chat(p, Notify.Tone.NOTE, l.text(false), keys);
    }

    /** They did it: says what came of it, once, if they were ever told. */
    static void done(ServerPlayer p, Lesson l) {
        if (Voyage.Data.get(p.server).learnt(p.getUUID()).contains(l.key(false)) && learn(p, l.key(true))) Notify.chat(p, Notify.Tone.NEWS, l.text(true));
    }

    /** A player's ship hit another with this weapon. */
    static void hit(ServerPlayer by, ShipEntity from, Voids.CorsairEntity foe, ShipPart weapon, boolean broke) {
        boolean shielded = foe.wardUp() && foe.shieldPool() > 0;
        if (weapon == ShipPart.BEAM && broke) done(by, Lesson.BEAM);
        else if (weapon == ShipPart.PULSE_CANNON && shielded && from.design().belt().contains(ShipPart.BEAM)) show(by, Lesson.BEAM);
        else if (!shielded && foe.canDisable() && !foe.adrift() && from.design().belt().contains(ShipPart.STATIC_LANCE)) show(by, Lesson.LANCE);
    }

    public static boolean forTestsKnows(ServerPlayer p, Lesson l, boolean done) {
        return Voyage.Data.get(p.server).learnt(p.getUUID()).contains(l.key(done));
    }
}
