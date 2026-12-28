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
 */
record TalkLook(CampShots.Shot shot, Vec3 feet, Vec3 you, float size) {
    static double[] at(Vec3 v) { return new double[]{v.x, v.y, v.z}; }

    /** Somebody who stands at {@code at}, and the player's body, if it is known. */
    static TalkLook of(Entity who, Vec3 at, @Nullable CreatureEntity you, double aspect) {
        Vec3 me = Minecraft.getInstance().player.position();
        double tall = who instanceof CreatureEntity c ? Math.max(TroopYardScreen.tall(c) * 0.55, c.getBbHeight() * TroopYardScreen.whole(c) / Math.max(0.1f, c.getScale())) : Math.max(who.getBbHeight(), who.getBbWidth() * 0.55);
        double deep = you == null ? 1 : TroopYardScreen.tall(you), high = you == null ? 1.6 : Math.max(0.4, you.getBbHeight() * TroopYardScreen.whole(you) / Math.max(0.1f, you.getScale()));
        return best(CampShots.dir(at.x, at.z, me.x, me.z, Minecraft.getInstance().player.getYRot()), dir -> {
            TalkShots.Talk t = TalkShots.of(at(at), dir, Math.max(0.5, tall), high, deep, aspect);
            return new TalkLook(t.shot(), at, CampView.free(t.you(), dir), (float) t.size());
        }, tall);
    }

    /** Somebody by themselves at {@code at}, first of all from where the player looks. */
    static TalkLook alone(Vec3 at, Function<double[], CampShots.Shot> shot) {
        return best(CampShots.dir(0, 0, 0, 0, Minecraft.getInstance().player.getYRot() + 180), dir -> new TalkLook(shot.apply(dir), at, at, 1), 1);
    }

    /** The way to look from that has the fewest walls in it, first of all the way the player looks already. */
    private static TalkLook best(double[] first, Function<double[], TalkLook> from, double tall) {
        TalkLook best = null;
        double most = Double.NEGATIVE_INFINITY;
        for (int eighths : new int[]{0, 1, -1, 2, -2, 3, -3, 4}) {
            TalkLook l = from.apply(CampShots.turned(first, eighths));
            CampShots.Shot fit = CampView.fit(l.shot());
            double good = CampView.shows(fit, List.of(l.feet().add(0, tall * 0.5, 0), l.feet().add(0, tall * 0.9, 0), l.you().add(0, 0.6, 0))) - CampShots.trouble(eighths, 0, 0)
                    - 0.5 * new Vec3(fit.eye()[0], fit.eye()[1], fit.eye()[2]).distanceTo(new Vec3(l.shot().eye()[0], l.shot().eye()[1], l.shot().eye()[2])) / Math.max(1, tall);
            if (good <= most) continue;
            most = good;
            best = new TalkLook(fit, l.feet(), l.you(), l.size());
        }
        return best;
    }
}
