package dev.primordia.neoforge.arena;

import com.mojang.math.Transformation;
import dev.primordia.core.arena.ArenaPlan.Spot;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

/** Some blocks of an arena on the move together: a log on its ropes, a stack that falls, sails that turn. They are drawn, and stop nobody. */
final class ThingMover {
    /** The most blocks that are drawn. Of a larger thing some are left out, and the others are drawn a little larger. */
    private static final int MOST = 120;

    /** Where they are after so many ticks. */
    interface Way {
        /** @param turn to be set to how they are turned round the pivot. Returns how far the pivot has gone. */
        Vector3f at(double ticks, Quaternionf turn);
    }

    private record Piece(Display.BlockDisplay shown, Vector3f from, float size) {}

    private final List<Piece> pieces = new ArrayList<>();
    private final Way way;
    private final int lasts, every;
    private final Runnable then;
    private int ticks;

    /**
     * @param pivot what they turn round, in the world
     * @param lasts ticks until they are taken away, or -1 for as long as the arena is
     * @param every how often they are told where to go, in ticks. The game fills in what lies between
     * @param then  what happens once they are gone
     */
    ThingMover(Arena arena, List<Spot> blocks, Function<Spot, BlockState> look, Vec3 pivot, int lasts, int every, Way way, Runnable then) {
        this.way = way;
        this.lasts = lasts;
        this.every = every;
        this.then = then;
        int step = Math.max(1, (blocks.size() + MOST - 1) / MOST);
        float size = step == 1 ? 1 : 1.25f;
        ServerLevel level = arena.level();
        for (int i = 0; i < blocks.size(); i += step) {
            Display.BlockDisplay d = EntityType.BLOCK_DISPLAY.create(level);
            if (d == null) return;
            Spot s = blocks.get(i);
            Vec3 at = Vec3.atLowerCornerOf(arena.at(s.x(), s.y(), s.z())).subtract(pivot);
            float more = (size - 1) / 2;
            Piece p = new Piece(d, new Vector3f((float) at.x - more, (float) at.y - more, (float) at.z - more), size);
            d.setBlockState(look.apply(s));
            d.moveTo(pivot.x, pivot.y, pivot.z);
            pose(p, 0);
            if (arena.place(d)) pieces.add(p);
        }
    }

    private void pose(Piece p, double t) {
        Quaternionf turn = new Quaternionf();
        Vector3f gone = way.at(t, turn), at = turn.transform(new Vector3f(p.from)).add(gone);
        p.shown.setTransformation(new Transformation(at, turn, new Vector3f(p.size), null));
    }

    /** False once they are gone. */
    boolean tick() {
        if (lasts >= 0 && ticks > lasts) {
            stop();
            then.run();
            return false;
        }
        if (ticks % every == 0) for (Piece p : pieces) {
            p.shown.setTransformationInterpolationDelay(0);
            p.shown.setTransformationInterpolationDuration(every);
            pose(p, ticks + every);
        }
        ticks++;
        return true;
    }

    void stop() {
        for (Piece p : pieces) p.shown.discard();
        pieces.clear();
    }
}
