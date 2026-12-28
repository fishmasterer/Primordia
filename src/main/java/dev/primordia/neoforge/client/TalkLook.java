package dev.primordia.neoforge.client;

import dev.primordia.core.civ.rival.TalkShots;
import dev.primordia.core.tribe.CampShots;
import dev.primordia.neoforge.entity.CreatureEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.List;
import java.util.function.Function;

/**
 * The view of somebody the player faces ({@link TalkShots}), from the side with the fewest walls in it.
 *
 * @param feet where whoever speaks stands, {@code you} where the player does, and {@code size} how much of their own size they are drawn at
 * @param speaking how much of their own size whoever speaks is drawn at, {@code to} what they look at, {@code yours} what the player looks at, and {@code top} how high whoever speaks reaches
 */
record TalkLook(CampShots.Shot shot, Vec3 feet, Vec3 you, float size, float speaking, double[] to, double[] yours, double top) {
    static double[] at(Vec3 v) { return new double[]{v.x, v.y, v.z}; }

    private static final TalkShots.Place HERE = new TalkShots.Place() {
        @Override
        public boolean open(double[] a, double[] b) { return CampView.clear(a, b); }

        @Override
        public double[] stand(double[] at, double[] dir) { return at(CampView.free(at, dir)); }

        @Override
        public double near(CampShots.Shot shot) { return CampView.near(shot); }
    };

    /** Somebody who stands at {@code at}, and the player's body, if it is known. */
    static TalkLook of(Entity who, Vec3 at, @Nullable CreatureEntity you, double aspect) {
        Minecraft mc = Minecraft.getInstance();
        Vec3 me = mc.player.position();
        TalkShots.Body plain = TalkShots.Body.plain(who.getBbHeight(), who.getBbWidth()), speaker = who instanceof CreatureEntity c ? body(c, plain) : plain;
        TalkShots.Talk t = TalkShots.of(at(at), CampShots.dir(at.x, at.z, me.x, me.z, mc.player.getYRot()), speaker,
                you == null ? TalkShots.Body.plain(1.6, 0.6) : body(you, TalkShots.Body.plain(1.6, 0.6)), aspect, speaker == plain, HERE);
        double[] stands = t.you().feet();
        return new TalkLook(t.shot(), at, new Vec3(stands[0], stands[1], stands[2]), (float) t.size(), (float) t.speaking(), t.speaker().to(), t.you().to(), t.speaker().body().top());
    }

    /** Somebody's body as it is drawn, or {@code plain} while their design hasn't come. */
    private static TalkShots.Body body(CreatureEntity c, TalkShots.Body plain) {
        TroopLooks.Look look = TroopLooks.of(c);
        return look == null || look.rig() == null ? plain : TalkShots.Body.of(look.genome(), look.rig(), TroopYardScreen.whole(c)).with(CreatureRenderer.eyes(c, look));
    }

    /** Somebody by themselves at {@code at}, first of all from where the player looks: the way that has the fewest walls in it. */
    static TalkLook alone(Vec3 at, Function<double[], CampShots.Shot> shot) {
        double[] first = CampShots.dir(0, 0, 0, 0, Minecraft.getInstance().player.getYRot() + 180);
        TalkLook best = null;
        double most = Double.NEGATIVE_INFINITY;
        for (int eighths : new int[]{0, 1, -1, 2, -2, 3, -3, 4}) {
            CampShots.Shot whole = shot.apply(CampShots.turned(first, eighths)), fit = CampView.fit(whole);
            double good = CampView.shows(fit, List.of(at.add(0, 0.5, 0), at.add(0, 0.9, 0), at.add(0, 0.6, 0))) - CampShots.trouble(eighths, 0, 0)
                    - 0.5 * new Vec3(fit.eye()[0], fit.eye()[1], fit.eye()[2]).distanceTo(new Vec3(whole.eye()[0], whole.eye()[1], whole.eye()[2]));
            if (good <= most) continue;
            most = good;
            best = new TalkLook(fit, at, at, 1, 1, fit.eye(), fit.eye(), 1);
        }
        return best;
    }
}
