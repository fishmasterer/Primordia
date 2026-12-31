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
 * The doors of a besieged city's Hall (docs/sieges.md, "The Hall's doors"): once nobody defends the walls any more, rams, stones and blows
 * break them, which is the last part of the town's Force there. While somebody still defends, nothing does anything to them. A city without
 * walls has nothing built that would hold anybody up. The rules are {@link MachineRules}. Part of an assault, and memory-only as it is.
 */
final class HallDoors {
    /** How near the doorstep a stone comes down on the doors, and how near somebody on foot, or the front of a ram, strikes at them. */
    static final double STONE = 5, BLOW = 5, RAM = 4;
    /** Ticks for which it is said that a machine is at them too early. */
    private static final int SAYS = 5 * SiegeRules.SECOND;

    /** The ground before them. */
    final Vec3 step;
    /** The share of their health that is gone. */
    private double lost;
    private boolean struck;
    private int early;
    private final Map<UUID, Integer> rams = new HashMap<>();

    HallDoors(ServerLevel level, RivalCity c, Sieges.Geo g) {
        BlockPos door = HallCourt.place(level.getServer(), c).map(h -> HallCourt.at(c, h, GreatHall.DOORSTEP)).orElseGet(() -> g.keep() ? g.stand() : HallCourt.door(level.getServer(), c));
        step = Vec3.atBottomCenterOf(door);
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

    /** One second in which somebody still defends: a ram that beats at them already is told so. */
    void held(ServerLevel level, Sieges.Siege s) {
        early = Math.max(0, early - SiegeRules.SECOND);
        for (UUID id : s.party) if (ram(level, id)) early = SAYS;
    }

    /** One second with the walls won. Returns whether anything struck them. */
    boolean second(ServerLevel level, Sieges.Siege s, List<LivingEntity> attackers) {
        early = 0;
        struck = true;
        double blow = 0;
        for (UUID id : s.party) {
            if (!ram(level, id)) {
                rams.remove(id);
                continue;
            }
            int was = rams.getOrDefault(id, 0), now = was + SiegeRules.SECOND;
            rams.put(id, now);
            blow += AssaultRules.ramBlows(was, now) * SiegeTuning.now().ramBlow();
        }
        for (LivingEntity a : attackers.stream().filter(a -> !(a instanceof Player) && a.getVehicle() == null && near(a.position(), BLOW) && a.getAttributes().hasAttribute(Attributes.ATTACK_DAMAGE))
                .sorted(Comparator.comparingDouble(a -> a.distanceToSqr(step))).limit(MachineRules.ABREAST).toList()) {
            a.swing(InteractionHand.MAIN_HAND);
            blow += AssaultRules.onGate(a.getAttributeValue(Attributes.ATTACK_DAMAGE));
        }
        return strike(level, blow);
    }

    /** A stone comes down there. */
    boolean stone(ServerLevel level, BlockPos at) {
        if (!near(Vec3.atBottomCenterOf(at), STONE)) return false;
        if (!struck) early = SAYS;
        return struck && strike(level, SiegeTuning.now().catapultBlow());
    }

    /** A player's own blow. */
    boolean blow(ServerLevel level, double blow) {
        return struck && strike(level, AssaultRules.onGate(blow));
    }

    boolean near(Vec3 at, double range) {
        return Sieges.flat(at, step) <= range && Math.abs(at.y - step.y) <= 8;
    }

    private boolean ram(ServerLevel level, UUID id) {
        return level.getEntity(id) instanceof VehicleEntity v && v.stats().ram() && !v.knockedOut() && v.isVehicle() && near(v.position(), v.getBbWidth() / 2 + RAM);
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
