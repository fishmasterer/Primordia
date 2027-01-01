package dev.primordia.neoforge.mobpower;

import dev.primordia.core.companion.MobPower;
import dev.primordia.neoforge.apexmove.ApexPowers;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.block.Blocks;

import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** Woolly fleece: you leave it standing where you were, and whoever hunted you goes for it. It grows back by itself, or sooner on grass. */
final class Shed extends MobPowers.Run {
    private final Set<UUID> wise = new HashSet<>();
    private Decoy decoy;

    private Shed(ServerPlayer p) { super(p, MobPower.SHED); }

    static MobPowers.Run start(ServerPlayer p) {
        int left = MobPowers.bareLeft(p, MobPower.SHED);
        if (left > 0) {
            MobPowers.refuse(p, "fleece_grows", (left + 19) / 20);
            return null;
        }
        MobPowers.keep(p, MobPowers.kept(p).withShed(MobPowers.now(p)));
        ApexPowers.cry(p, SoundEvents.SHEEP_AMBIENT, 0.9f, 1);
        return new Shed(p);
    }

    @Override
    int lasts() { return MobPower.SHED_TELL; }

    @Override
    boolean tick() {
        if (age < MobPower.SHED_TELL) return true;
        if (age == MobPower.SHED_TELL) {
            decoy = new Decoy(p);
            level.addFreshEntity(decoy);
            MobPowers.keep(p, MobPowers.kept(p).withBare(power, MobPowers.kept(p).shed() + MobPower.FLEECE_GROWS));
            MobPowers.show(p);
            puff();
            ApexPowers.cry(p, SoundEvents.SHEEP_SHEAR, 1, 0.9f);
        }
        int stood = age - MobPower.SHED_TELL;
        if (!decoy.isAlive() || stood >= MobPower.DECOY_TICKS) return false;
        if (stood % MobPower.DECOY_EVERY == 0) fool();
        return true;
    }

    private void fool() {
        List<Mob> near = level.getEntitiesOfClass(Mob.class, decoy.getBoundingBox().inflate(MobPower.DECOY_ROUND), e -> MobPowers.apart(decoy.getBoundingBox(), e.getBoundingBox()) <= MobPower.DECOY_ROUND);
        long fooled = near.stream().filter(m -> m.getTarget() == decoy).count();
        near.stream().filter(m -> m.getTarget() == p && !wise.contains(m.getUUID()) && !ApexPowers.great(m) && ApexPowers.foe(p, m, true))
                .sorted(Comparator.comparingDouble(m -> m.distanceToSqr(decoy))).limit(Math.max(0, MobPower.DECOY_FOES - fooled)).forEach(m -> MobPowers.turn(m, decoy));
    }

    /** One they hit knows better. */
    void struck(Mob m) {
        wise.add(m.getUUID());
        if (decoy != null && m.getTarget() == decoy) MobPowers.turn(m, p);
    }

    private void puff() { level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.WHITE_WOOL.defaultBlockState()), decoy.getX(), decoy.getY(0.5), decoy.getZ(), 30, decoy.getBbWidth() * 0.5, decoy.getBbHeight() * 0.3, decoy.getBbWidth() * 0.5, 0.08); }

    @Override
    void end() {
        if (decoy == null) return;
        for (Mob m : level.getEntitiesOfClass(Mob.class, decoy.getBoundingBox().inflate(64), m -> m.getTarget() == decoy)) MobPowers.turn(m, null);
        puff();
        level.playSound(null, decoy.getX(), decoy.getY(), decoy.getZ(), SoundEvents.WOOL_BREAK, net.minecraft.sounds.SoundSource.PLAYERS, 1, 0.8f);
        decoy.discard();
    }

    // ---- grass -------------------------------------------------------------------------------------------------------------

    /** With nothing in hand and no fleece, they eat of the grass there. The grass stays as it is. */
    static boolean grazes(ServerPlayer p, BlockPos b) {
        int left = MobPowers.bareLeft(p, MobPower.SHED);
        if (left <= 0 || !MobPowers.has(p).contains(MobPower.SHED) || !p.getMainHandItem().isEmpty()) return false;
        var s = p.level().getBlockState(b);
        if (!(s.is(Blocks.GRASS_BLOCK) || s.is(Blocks.SHORT_GRASS) || s.is(Blocks.TALL_GRASS) || s.is(Blocks.FERN) || s.is(Blocks.LARGE_FERN))) return false;
        var k = MobPowers.kept(p);
        long back = MobPower.fleeceBack(k.shed(), MobPowers.now(p));
        if (back >= k.bare().getOrDefault(MobPower.SHED.name(), 0L)) return false; // it has had its grass
        MobPowers.keep(p, k.withBare(MobPower.SHED, back));
        p.swing(InteractionHand.MAIN_HAND, true);
        ApexPowers.cry(p, SoundEvents.SHEEP_AMBIENT, 0.5f, 1.2f);
        p.serverLevel().sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, s), b.getX() + 0.5, b.getY() + (s.is(Blocks.GRASS_BLOCK) ? 1.05 : 0.4), b.getZ() + 0.5, 12, 0.25, 0.1, 0.25, 0.05);
        int wait = MobPowers.bareLeft(p, MobPower.SHED);
        if (wait > 0) MobPowers.refuse(p, "grass_soon", (wait + 19) / 20);
        else MobPowers.refuse(p, "grass_back");
        MobPowers.send(p);
        return true;
    }
}
