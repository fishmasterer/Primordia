package dev.primordia.neoforge.civ.field;

import dev.primordia.core.battle.Battle;
import dev.primordia.core.battle.Fighter;
import dev.primordia.core.civ.war.Troop;
import dev.primordia.core.companion.Abilities;
import dev.primordia.core.part.StatCalculator;
import dev.primordia.neoforge.data.PartDataLoader;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.state.BlockState;

import java.util.HashSet;
import java.util.Set;
import java.util.function.DoubleBinaryOperator;

/**
 * The bodies of fliers and diggers on their way over or under the enemy ({@code core/battle/Passage} says who, when and where to): in the air with
 * their wings spread, or out of sight with the earth thrown up over them.
 */
final class Crossings {
    /** How high over the ground they fly, how near their place they begin to come down, and the most they rise or sink in a tick. */
    private static final double HIGH = 5, DOWN = 9, CLIMB = 0.45;
    /** Ticks between two throws of earth, and between two sounds of digging. */
    private static final int EARTH = 3, DIGS = 12;

    private final ServerLevel level;
    private final Battle battle;
    /** How high one stands at a spot of the field. */
    private final DoubleBinaryOperator top;
    private final Set<Fighter> gone = new HashSet<>();

    Crossings(ServerLevel level, Battle battle, DoubleBinaryOperator top) {
        this.level = level;
        this.battle = battle;
        this.top = top;
    }

    /** Somebody with a name among them whose own body can't do it stays on the ground. */
    static boolean grounded(CreatureEntity c, Troop.Role role) {
        boolean flies = role.has(Troop.Trait.FLIES);
        return (flies || role.has(Troop.Trait.DIGS)) && c.genome().filter(g -> StatCalculator.profile(g, PartDataLoader.INSTANCE).abilities().contains(flies ? Abilities.GLIDE : Abilities.DIG)).isEmpty();
    }

    /** Moves a body that is in the air or underground. False for one that isn't: it walks. */
    boolean moves(Fighter f, CreatureEntity c) {
        if (f.crosses() && !f.aloft() && !f.under() && f.has(Troop.Trait.DIGS) && battle.now() % EARTH == 0) earth(f, c, 6); // it digs itself in
        if (battle.over() || !f.up() || !f.aloft() && !f.under()) {
            lands(f, c);
            return false;
        }
        if (gone.add(f)) {
            c.setNoGravity(true);
            c.noPhysics = true;
            if (f.aloft()) {
                c.setGliding(true);
                level.playSound(null, c.getX(), c.getY(), c.getZ(), PrimordiaSounds.WING_BEAT.get(), SoundSource.NEUTRAL, 0.9f, 0.9f + 0.2f * level.random.nextFloat());
            } else {
                c.setInvisible(true);
                earth(f, c, 20);
            }
        }
        double pace = f.pace * f.speed, ground = top.applyAsDouble(f.x, f.z), at = f.aloft() ? ground + Mth.clamp(f.left() / DOWN, 0.1, 1) * HIGH : ground;
        c.setZza(0);
        c.setXxa(0);
        c.setSpeed(0);
        c.setDeltaMovement(f.goX * pace, Mth.clamp((at - c.getY()) * 0.3, -CLIMB, CLIMB), f.goZ * pace);
        if (f.under() && (battle.now() + c.getId()) % EARTH == 0) earth(f, c, 4);
        return true;
    }

    /** It is a body like any other again. Also for one who falls on the way: a dead flier drops. */
    void lands(Fighter f, CreatureEntity c) {
        if (!gone.remove(f)) return;
        c.setNoGravity(false);
        c.noPhysics = false;
        c.setGliding(false);
        double ground = top.applyAsDouble(f.x, f.z);
        if (c.getY() < ground) c.setPos(c.getX(), ground, c.getZ());
        if (!c.isInvisible()) return;
        c.setInvisible(false);
        c.setPos(c.getX(), ground, c.getZ());
        earth(f, c, 24);
        level.playSound(null, c.getX(), c.getY(), c.getZ(), SoundEvents.ROOTED_DIRT_BREAK, SoundSource.NEUTRAL, 1.2f, 0.7f);
    }

    /** Earth is thrown up where it digs. */
    private void earth(Fighter f, CreatureEntity c, int much) {
        double y = top.applyAsDouble(f.x, f.z);
        BlockState on = level.getBlockState(BlockPos.containing(c.getX(), y - 0.5, c.getZ()));
        if (on.isAir()) return;
        level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, on), c.getX(), y + 0.1, c.getZ(), much, c.getBbWidth() * 0.4, 0.1, c.getBbWidth() * 0.4, 0.1);
        if ((battle.now() + c.getId()) % DIGS < EARTH) level.playSound(null, c.getX(), y, c.getZ(), on.getSoundType().getHitSound(), SoundSource.NEUTRAL, 0.7f, 0.6f);
    }
}
