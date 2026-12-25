package dev.primordia.neoforge.home;

import dev.primordia.core.home.HomeFindBook;
import dev.primordia.core.home.HomeFinds;
import dev.primordia.core.tribe.Tribe;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.tribe.Tribes;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * The bone field's later use (docs/home-finds.md): a tribe's chief lifts a Great Bone from a skull they settled and
 * carries it to the Totem. Set there, it adds 1 Show and weapon racks cost 20 food, not 30. One a tribe. It is carried
 * like a lander's core: a blow and it is dropped, back to its skull.
 */
public final class HomeGreatBone {
    private HomeGreatBone() {}

    /** Who carries a Great Bone now, and from which bone field. */
    private static final ServerScoped<Map<UUID, String>> carrying = ServerScoped.of(HashMap::new); // memory-only: dropped when the carrier leaves

    static void register() {
        NeoForge.EVENT_BUS.addListener((LivingDamageEvent.Post e) -> {
            if (e.getEntity() instanceof ServerPlayer p && e.getNewDamage() > 0 && carrying.get().containsKey(p.getUUID())) drop(p, "home_finds.bone.dropped");
        });
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedOutEvent e) -> carrying.get().remove(e.getEntity().getUUID()));
        NeoForge.EVENT_BUS.addListener(HomeGreatBone::used);
        WorldClock.everyPlayer(20, HomeGreatBone::carry);
    }

    /** Whether a tribe has set a Great Bone at its Totem. */
    public static boolean has(MinecraftServer server, UUID tribe) {
        for (HomeFindBook.Find f : HomeFindsData.get(server).get().finds().values())
            if (HomeFinds.has(f.tribe(tribe), HomeFinds.GREAT_BONE_BIT)) return true;
        return false;
    }

    /** The chief uses a skull they settled: they lift its Great Bone, if their tribe has none yet. */
    static boolean lift(ServerPlayer p, HomeFindsWorld.At a) {
        Optional<Tribe> led = Tribes.ledBy(p);
        if (led.isEmpty() || !HomeFinds.has(HomeFindWork.bits(p, a.find().key()), HomeFinds.SETTLED_BIT)) return false;
        if (has(p.server, led.get().id())) return false;
        if (carrying.get().containsKey(p.getUUID())) {
            Notify.bar(p, Notify.Tone.NOTE, "home_finds.bone.carrying");
            return true;
        }
        carrying.get().put(p.getUUID(), a.find().key());
        p.serverLevel().playSound(null, a.pos(), SoundEvents.BONE_BLOCK_BREAK, SoundSource.PLAYERS, 1f, 0.6f);
        Notify.news(p, Notify.Tone.NEWS, "home_finds.bone.lifted");
        return true;
    }

    /** Every second: the carrier is slowed by the weight, and told how far the Totem is. */
    static void carry(ServerPlayer p) {
        if (!carrying.get().containsKey(p.getUUID())) return;
        Optional<Tribe> led = Tribes.ledBy(p);
        if (led.isEmpty()) {
            drop(p, "home_finds.bone.dropped");
            return;
        }
        p.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 30, 0, false, false));
        p.serverLevel().sendParticles(ParticleTypes.WHITE_ASH, p.getX(), p.getY() + 1.6, p.getZ(), 3, 0.3, 0.2, 0.3, 0.01);
        BlockPos totem = Tribes.totemPos(led.get());
        Notify.bar(p, Notify.Tone.HINT, "home_finds.bone.way", (int) Math.sqrt(p.blockPosition().distSqr(totem)));
    }

    static void drop(ServerPlayer p, String why) {
        if (carrying.get().remove(p.getUUID()) == null) return;
        p.removeEffect(MobEffects.MOVEMENT_SLOWDOWN);
        Notify.alert(p, Notify.text(why));
    }

    /** Using the tribe's own Totem while carrying a Great Bone sets it there. */
    private static void used(PlayerInteractEvent.RightClickBlock e) {
        if (!(e.getEntity() instanceof ServerPlayer p)) return;
        String key = carrying.get().get(p.getUUID());
        if (key == null || !p.level().getBlockState(e.getPos()).is(Primordia.TOTEM.get())) return;
        Optional<Tribe> led = Tribes.ledBy(p);
        if (led.isEmpty() || !e.getPos().equals(Tribes.totemPos(led.get()))) return;
        e.setCanceled(true);
        e.setCancellationResult(InteractionResult.SUCCESS);
        set(p, led.get(), key);
    }

    static void set(ServerPlayer p, Tribe t, String key) {
        carrying.get().remove(p.getUUID());
        p.removeEffect(MobEffects.MOVEMENT_SLOWDOWN);
        if (has(p.server, t.id())) return;
        HomeFindsData.get(p.server).update(b -> b.markTribe(key, t.id(), HomeFinds.GREAT_BONE_BIT));
        BlockPos at = Tribes.totemPos(t);
        p.serverLevel().playSound(null, at, SoundEvents.BONE_BLOCK_PLACE, SoundSource.BLOCKS, 1.2f, 0.6f);
        p.serverLevel().sendParticles(ParticleTypes.HAPPY_VILLAGER, at.getX() + 0.5, at.getY() + 1.5, at.getZ() + 0.5, 20, 0.6, 0.6, 0.6, 0.02);
        Notify.event(p, "tribe", "home_finds.bone.set", HomeFinds.GREAT_BONE_SHOW, HomeFinds.GREAT_BONE_RACKS);
    }

    // ---- for tests ------------------------------------------------------------------------------------------------

    public static boolean forTestsLift(ServerPlayer p, BlockPos skull) {
        return HomeFindsWorld.workAt(p.serverLevel(), skull).map(a -> lift(p, a)).orElse(false);
    }

    public static boolean forTestsCarrying(ServerPlayer p) {
        return carrying.get().containsKey(p.getUUID());
    }

    public static void forTestsSet(ServerPlayer p) {
        String key = carrying.get().get(p.getUUID());
        Tribes.ledBy(p).ifPresent(t -> { if (key != null) set(p, t, key); });
    }

    public static void forTestsDrop(ServerPlayer p) {
        drop(p, "home_finds.bone.dropped");
    }
}
