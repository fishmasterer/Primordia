package dev.primordia.neoforge.civ.war;

import dev.primordia.core.civ.GreatHall;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.war.AssaultRules;
import dev.primordia.core.civ.war.MachineRules;
import dev.primordia.core.civ.war.SiegeRules;
import dev.primordia.core.civ.war.SiegeTuning;
import dev.primordia.neoforge.civ.rival.HallCourt;
import dev.primordia.neoforge.civ.vehicle.VehicleEntity;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The doors of a besieged city's Hall (docs/sieges.md, "The Hall's doors"): once nobody defends the walls any more, charges, stones and blows
 * break them, which is the last part of the town's Force there. While somebody still defends, nothing does anything to them. A city without
 * walls has nothing built that would hold anybody up. The rules are {@link MachineRules}. Part of an assault, and memory-only as it is.
 */
final class HallDoors {
    /** How near the doorstep a stone comes down on the doors, and how near somebody on foot strikes at them. */
    static final double STONE = 5, BLOW = 5;
    /** Ticks for which it is said that a machine is at them too early. */
    private static final int SAYS = 5 * SiegeRules.SECOND;

    /** The ground before them. */
    final Vec3 step;
    /** The share of their health that is gone. */
    private double lost;
    private boolean struck;
    private int early;
    private final Charges charges = new Charges();
    /** The way out from them. */
    private final Vec3 away;

    HallDoors(ServerLevel level, RivalCity c, Sieges.Geo g) {
        BlockPos door = HallCourt.place(level.getServer(), c).map(h -> HallCourt.at(c, h, GreatHall.DOORSTEP)).orElseGet(() -> g.keep() ? g.stand() : HallCourt.door(level.getServer(), c));
        step = Vec3.atBottomCenterOf(door);
        Vec3 out = HallCourt.place(level.getServer(), c).map(h -> step.subtract(Vec3.atBottomCenterOf(HallCourt.at(c, h, GreatHall.HOLDING)))).orElse(new Vec3(0, 0, 1));
        away = Math.abs(out.x) > Math.abs(out.z) ? new Vec3(Math.signum(out.x), 0, 0) : new Vec3(0, 0, out.z < 0 ? -1 : 1);
    }

    boolean down() {
        return lost >= 1;
    }

    double lost() {
        return lost;
    }

    /** Whether the walls are won, so that blows count. */
    boolean struck() {
        return struck;
    }

    /** Whether a machine is at them while the city still has defenders. */
    boolean early() {
        return early > 0;
    }

    /** One second in which somebody still defends. */
    void held() {
        early = Math.max(0, early - SiegeRules.SECOND);
    }

    /** One second with the walls won. Returns whether anything struck them. */
    boolean second(ServerLevel level, List<LivingEntity> attackers) {
        early = 0;
        struck = true;
        double blow = 0;
        for (double x : charges.second(level, attackers, step, away, MachineRules.ABREAST, MachineRules.ABREAST)) blow += x;
        return strike(level, blow);
    }

    /** A stone comes down there. */
    boolean stone(ServerLevel level, BlockPos at) {
        if (!near(Vec3.atBottomCenterOf(at), STONE)) return false;
        if (!struck) early = SAYS;
        return struck && strike(level, SiegeTuning.now().catapultBlow());
    }

    /** What a player's own blow takes from them. */
    boolean blow(ServerLevel level, double blow) {
        return struck && strike(level, blow);
    }

    boolean near(Vec3 at, double range) {
        return Sieges.flat(at, step) <= range && Math.abs(at.y - step.y) <= 8;
    }

    private boolean strike(ServerLevel level, double blow) {
        if (blow <= 0 || down()) return false;
        lost = MachineRules.struckDoors(lost, blow);
        level.playSound(null, BlockPos.containing(step), PrimordiaSounds.RAM_HIT.get(), SoundSource.BLOCKS, 0.6f + (float) Math.min(1, blow / 20), 0.9f - 0.3f * (float) lost);
        level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.DARK_OAK_PLANKS.defaultBlockState()), step.x, step.y + 1.5, step.z, 6 + (int) (30 * lost), 1.2, 1, 1.2, 0.05);
        return true;
    }

    void forTestsBreak() {
        lost = 1;
    }
}
