package dev.primordia.neoforge.nether;

import dev.primordia.neoforge.util.Notify;

import dev.primordia.core.claim.ClaimAction;
import dev.primordia.core.companion.Abilities;
import dev.primordia.core.companion.CompanionRules;
import dev.primordia.core.part.StatCalculator;
import dev.primordia.core.wild.NetherRules;
import dev.primordia.neoforge.claim.Claims;
import dev.primordia.neoforge.data.PartDataLoader;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.form.Forms;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.util.DefaultRandomPos;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.monster.hoglin.Hoglin;
import net.minecraft.world.entity.monster.piglin.AbstractPiglin;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.ProjectileImpactEvent;
import net.neoforged.neoforge.event.entity.living.LivingChangeTargetEvent;
import net.neoforged.neoforge.event.entity.living.LivingFallEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingKnockBackEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * The eight Nether parts' effects, which grow with tier (design: "Nether parts: tiers, look and mechanics"). Tier I
 * survives the hazard, tier II turns it into an advantage, tier III shares it with the pack or marks the world.
 * The numbers are {@link NetherRules}. Player movement runs on the player's client, so lava walking, thermals and
 * sinking in water run there; everything else runs on the server.
 */
public final class NetherParts {
    private NetherParts() {}

    private static ResourceLocation id(String path) { return ResourceLocation.fromNamespaceAndPath("primordia", path); }

    private static final ResourceLocation SOUL_GROUND_SPEED = id("hollow_bones_soul_ground");
    private static final ResourceLocation SLAG_KNOCKBACK = id("slag_plates");
    private static final ResourceLocation TREADS_SLOW = id("magma_treads_slow");
    private static final String WARP_MUSK = "primordia:warp_musk_until", CRIMSON_MUSK = "primordia:crimson_musk_until";

    static void register() {
        NeoForge.EVENT_BUS.addListener((LivingIncomingDamageEvent e) -> recordHit(e.getEntity(), e.getAmount()));
        NeoForge.EVENT_BUS.addListener(NetherParts::heat);
        NeoForge.EVENT_BUS.addListener(NetherParts::bankedBite);
        NeoForge.EVENT_BUS.addListener(NetherParts::fall);
        NeoForge.EVENT_BUS.addListener(NetherParts::knockback);
        NeoForge.EVENT_BUS.addListener(NetherParts::serverTick);
        NeoForge.EVENT_BUS.addListener(NetherParts::clientMovement);
        NeoForge.EVENT_BUS.addListener(NetherParts::phase);
        NeoForge.EVENT_BUS.addListener(NetherParts::piglins);
        NeoForge.EVENT_BUS.addListener(NetherParts::crustTick);
        NeoForge.EVENT_BUS.addListener((ServerStoppingEvent e) -> meltAllCrust(e.getServer()));
    }

    // ---- tiers ---------------------------------------------------------------------------------------------

    /** The tier (1 to 3) of the part giving {@code ability} on this body, or 0 if it has none. */
    public static int tier(LivingEntity e, String ability) {
        if (e instanceof Player p) return Forms.has(p, ability) ? Math.max(1, Forms.abilityLevel(p, ability)) : 0;
        if (e instanceof CreatureEntity c && c.has(ability))
            return c.genome().map(g -> Math.max(1, StatCalculator.profile(g, PartDataLoader.INSTANCE).level(ability))).orElse(1);
        return 0;
    }

    /** Wet: in water, rain or a bubble column. Water quenches heat and stops a Blink. */
    private static boolean wet(LivingEntity e) {
        return e.isInWaterRainOrBubble();
    }

    // ---- Cinder Hide and Magma Treads: heat ---------------------------------------------------------------

    /** Ticks of full heat immunity left, by player (Cinder Hide). */
    private static final dev.primordia.neoforge.util.ServerScoped<Map<UUID, Integer>> reserve = dev.primordia.neoforge.util.ServerScoped.of(() -> new HashMap<>()); // memory-only: ticks of heat immunity left
    /** Players whose next bite sets its target alight (Cinder Hide II). */
    private static final dev.primordia.neoforge.util.ServerScoped<Set<UUID>> banked = dev.primordia.neoforge.util.ServerScoped.of(() -> new HashSet<>()); // memory-only: a charged bite

    public static int reserveTicks(Player p) {
        return reserve.get().getOrDefault(p.getUUID(), NetherRules.heatReserveSeconds(tier(p, Abilities.HEATPROOF)) * 20);
    }

    /**
     * Cinder Hide: a heat reserve of full immunity, then damage halved; tier III halves fire damage for the pack near
     * you. Magma Treads make magma blocks harmless.
     */
    private static void heat(LivingIncomingDamageEvent e) {
        LivingEntity victim = e.getEntity();
        if (victim.level().isClientSide) return;
        var source = e.getSource();
        boolean hotFloor = source.is(DamageTypes.HOT_FLOOR);
        if (!hotFloor && !source.is(DamageTypeTags.IS_FIRE)) return;
        if (hotFloor && tier(victim, Abilities.LAVA_WALK) > 0) {
            e.setCanceled(true);
            return;
        }
        int hide = tier(victim, Abilities.HEATPROOF);
        if (hide > 0) {
            if (victim instanceof Player p) {
                if (hide >= 2) banked.get().add(p.getUUID());
                if (reserveTicks(p) > 0) {
                    e.setCanceled(true);
                    return;
                }
            }
            e.setAmount((float) (e.getAmount() * NetherRules.HEATPROOF_DAMAGE));
            return;
        }
        // Cinder Hide III shares its heat: pack members close to their owner take half fire damage.
        if (victim instanceof CreatureEntity c && c.isTame() && c.getOwner() instanceof Player owner
                && c.distanceTo(owner) <= NetherRules.SHARED_HEAT_RANGE && tier(owner, Abilities.HEATPROOF) >= 3) {
            e.setAmount((float) (e.getAmount() * NetherRules.HEATPROOF_DAMAGE));
        }
    }

    /** Cinder Hide II: fire soaked up goes into your next bite, which sets its target alight. */
    private static void bankedBite(LivingIncomingDamageEvent e) {
        if (!(e.getSource().getEntity() instanceof ServerPlayer p) || e.getSource().getDirectEntity() != p) return;
        if (!banked.get().remove(p.getUUID())) return;
        e.getEntity().igniteForSeconds(NetherRules.BANKED_FIRE_SECONDS);
        p.serverLevel().sendParticles(ParticleTypes.FLAME, e.getEntity().getX(), e.getEntity().getY(0.5), e.getEntity().getZ(), 10, 0.3, 0.3, 0.3, 0.02);
    }

    private static boolean inHeat(Player p) {
        return p.isInLava() || p.level().getBlockStatesIfLoaded(p.getBoundingBox().inflate(0.05))
                .anyMatch(s -> s.is(BlockTags.FIRE) || s.is(BlockTags.CAMPFIRES) || s.getFluidState().is(FluidTags.LAVA));
    }

    // ---- Hollow Bones and Slag Plates: falls and knockback -------------------------------------------------

    private static void fall(LivingFallEvent e) {
        int t = tier(e.getEntity(), Abilities.HOLLOW_BONES);
        if (t > 0) e.setDamageMultiplier((float) (e.getDamageMultiplier() * NetherRules.hollowFall(t)));
    }

    /** The last hit's damage, by player, for Slag Plates III (small hits don't knock you back). */
    private static final dev.primordia.neoforge.util.ServerScoped<Map<UUID, Float>> lastHit = dev.primordia.neoforge.util.ServerScoped.of(() -> new HashMap<>()); // memory-only: the last hit's damage

    private static void knockback(LivingKnockBackEvent e) {
        LivingEntity v = e.getEntity();
        if (v.level().isClientSide) return;
        if (tier(v, Abilities.SLAG) >= 3 && lastHit.get().getOrDefault(v.getUUID(), 99f) < NetherRules.SLAG_SMALL_HIT) {
            e.setCanceled(true);
            return;
        }
        if (tier(v, Abilities.HOLLOW_BONES) > 0) e.setStrength((float) (e.getStrength() * NetherRules.HOLLOW_KNOCKBACK_TAKEN));
    }

    /**
     * Slag Plates II+: piglins take the gold veins for gold armour, unless you hurt them. And a mob that lost you to a
     * Blink after-image or fled a Soul Howl doesn't pick you again until its time is up.
     */
    private static void piglins(LivingChangeTargetEvent e) {
        if (e.getEntity() instanceof Mob m && lostTrack(m, e.getNewAboutToBeSetTarget())) {
            e.setCanceled(true);
            return;
        }
        if (!(e.getEntity() instanceof AbstractPiglin piglin) || !(e.getNewAboutToBeSetTarget() instanceof Player p)) return;
        if (!NetherRules.slagCalmsPiglins(tier(p, Abilities.SLAG)) || piglin.getLastHurtByMob() == p) return;
        e.setCanceled(true);
    }

    // ---- the server tick: reserve, speed, knockback, musk ---------------------------------------------------

    private static void serverTick(PlayerTickEvent.Post e) {
        if (!(e.getEntity() instanceof ServerPlayer p) || p.tickCount % 2 != 0) return;
        Set<String> a = Forms.abilities(p);
        lastHit.get().remove(p.getUUID());
        // Cinder Hide: the reserve drains in the heat, refills at half speed out of it, and water empties it.
        int hide = a.contains(Abilities.HEATPROOF) ? tier(p, Abilities.HEATPROOF) : 0;
        if (hide > 0) {
            int full = NetherRules.heatReserveSeconds(hide) * 20, left = reserveTicks(p);
            if (wet(p)) left = 0;
            else if (inHeat(p)) left = Math.max(0, left - 2);
            else {
                left = Math.min(full, left + 2 / NetherRules.HEAT_REFILL_STEP);
                if (p.isOnFire()) p.clearFire(); // you never keep burning
            }
            reserve.get().put(p.getUUID(), left);
        } else {
            reserve.get().remove(p.getUUID());
            banked.get().remove(p.getUUID());
        }
        var kb = p.getAttribute(Attributes.KNOCKBACK_RESISTANCE);
        if (kb != null) {
            int slag = a.contains(Abilities.SLAG) ? tier(p, Abilities.SLAG) : 0;
            if (slag > 0) kb.addOrUpdateTransientModifier(new AttributeModifier(SLAG_KNOCKBACK, NetherRules.slagKnockback(slag),
                    AttributeModifier.Operation.ADD_VALUE));
            else kb.removeModifier(SLAG_KNOCKBACK);
        }
        var speed = p.getAttribute(Attributes.MOVEMENT_SPEED);
        if (speed != null) {
            int bones = a.contains(Abilities.HOLLOW_BONES) ? tier(p, Abilities.HOLLOW_BONES) : 0;
            soulGround(p, bones);
            // Magma Treads drawback: slower on snow and ice, and swimming.
            double slow = 0;
            if (a.contains(Abilities.LAVA_WALK)) {
                var below = p.level().getBlockState(p.getBlockPosBelowThatAffectsMyMovement());
                if (p.isInWater()) slow = NetherRules.TREADS_SWIM_SLOW;
                else if (below.is(BlockTags.ICE) || below.is(BlockTags.SNOW) || below.is(Blocks.POWDER_SNOW)) slow = NetherRules.TREADS_SNOW_SLOW;
            }
            if (slow != 0) speed.addOrUpdateTransientModifier(new AttributeModifier(TREADS_SLOW, slow, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
            else speed.removeModifier(TREADS_SLOW);
            // Hollow Bones III: pack members following you aren't slowed by soul sand either.
            if (bones >= 3) for (CreatureEntity c : NetherLife.packNear(p)) soulGround(c, 1);
        }
        int treads = a.contains(Abilities.LAVA_WALK) ? tier(p, Abilities.LAVA_WALK) : 0;
        if (treads >= 3) crustUnder(p);
        if (p.tickCount % 10 == 0) musk(p);
    }

    /** Hollow Bones: soul sand doesn't slow (soul ground bonus by tier on top), soul soil gets the bonus too. */
    private static void soulGround(LivingEntity e, int bones) {
        var speed = e.getAttribute(Attributes.MOVEMENT_SPEED);
        if (speed == null) return;
        var below = e.level().getBlockState(e.getBlockPosBelowThatAffectsMyMovement());
        boolean sand = below.is(Blocks.SOUL_SAND), soil = below.is(Blocks.SOUL_SOIL);
        double bonus = 0;
        if (bones > 0 && e.onGround() && (sand || soil)) {
            double tierBonus = 1 + NetherRules.soulGroundBonus(bones);
            bonus = (sand ? (1 + NetherRules.SOUL_SAND_SPEED_BONUS) : 1) * tierBonus - 1;
        }
        if (bonus > 0) speed.addOrUpdateTransientModifier(new AttributeModifier(SOUL_GROUND_SPEED, bonus, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
        else speed.removeModifier(SOUL_GROUND_SPEED);
    }

    // ---- Magma Treads III: crust ---------------------------------------------------------------------------

    private record Crust(ResourceKey<Level> dim, BlockPos pos, long until) {}

    private static final dev.primordia.neoforge.util.ServerScoped<List<Crust>> crusts = dev.primordia.neoforge.util.ServerScoped.of(() -> new ArrayList<>()); // memory-only: short-lived slag crusts

    /** Lava you cross hardens for a few seconds so your pack and team can follow. Never inside another's claim. */
    private static void crustUnder(ServerPlayer p) {
        ServerLevel level = p.serverLevel();
        BlockPos under = p.blockPosition().below();
        for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) {
            BlockPos at = under.offset(dx, 0, dz);
            FluidState f = level.getFluidState(at);
            if (!f.is(FluidTags.LAVA) || !f.isSource() || !level.getBlockState(at).is(Blocks.LAVA)) continue;
            if (!Claims.may(p, level.dimension(), at, ClaimAction.PLACE)) continue;
            level.setBlock(at, Blocks.MAGMA_BLOCK.defaultBlockState(), 3);
            crusts.get().add(new Crust(level.dimension(), at.immutable(), level.getGameTime() + NetherRules.CRUST_TICKS));
        }
    }

    private static void crustTick(ServerTickEvent.Post e) {
        if (crusts.get().isEmpty()) return;
        for (Iterator<Crust> it = crusts.get().iterator(); it.hasNext(); ) {
            Crust c = it.next();
            ServerLevel level = e.getServer().getLevel(c.dim());
            if (level == null || level.getGameTime() >= c.until()) {
                if (level != null) melt(level, c.pos());
                it.remove();
            }
        }
    }

    /** Crust always melts back to the same lava (only if it is still the crust). */
    private static void melt(ServerLevel level, BlockPos pos) {
        if (level.getBlockState(pos).is(Blocks.MAGMA_BLOCK)) level.setBlock(pos, Blocks.LAVA.defaultBlockState(), 3);
    }

    private static void meltAllCrust(net.minecraft.server.MinecraftServer server) {
        for (Crust c : crusts.get()) {
            ServerLevel level = server.getLevel(c.dim());
            if (level != null) melt(level, c.pos());
        }
        crusts.get().clear();
    }

    // ---- Fungal Maw: musk ----------------------------------------------------------------------------------

    /** A Nether plant eaten with a Fungal Maw: warped fungus gives Warp Musk, crimson (II+) Crimson Musk, wart (III) regeneration. */
    public static void ateNetherPlant(ServerPlayer p, ItemStack food) {
        int maw = tier(p, Abilities.FUNGIVORE);
        if (maw <= 0) return;
        long until = p.level().getGameTime() + NetherRules.muskSeconds(maw) * 20L;
        List<LivingEntity> wearers = new ArrayList<>(List.of(p));
        if (maw >= 3) for (CreatureEntity c : NetherLife.packNear(p)) if (c.distanceTo(p) <= NetherRules.MUSK_SHARE_RANGE) wearers.add(c);
        if (food.is(Items.WARPED_FUNGUS)) {
            for (LivingEntity w : wearers) w.getPersistentData().putLong(WARP_MUSK, until);
            p.displayClientMessage(Notify.text("nether.nether_parts.warp_musk_hoglins_will", NetherRules.muskSeconds(maw)), true);
        } else if (food.is(Items.CRIMSON_FUNGUS) && NetherRules.crimsonMusk(maw)) {
            for (LivingEntity w : wearers) w.getPersistentData().putLong(CRIMSON_MUSK, until);
            p.displayClientMessage(Notify.text("nether.nether_parts.crimson_musk_hoglins_crimson", NetherRules.muskSeconds(maw)), true);
        } else if (food.is(Items.NETHER_WART) && maw >= 3) {
            p.addEffect(new MobEffectInstance(MobEffects.REGENERATION, NetherRules.WART_REGEN_SECONDS * 20, 0));
        }
    }

    private static boolean musked(LivingEntity e, String key) {
        return e.getPersistentData().getLong(key) > e.level().getGameTime();
    }

    /** Hoglins keep away from Warp Musk and stay calm near Crimson Musk; so do crimson natives. */
    private static void musk(ServerPlayer p) {
        List<LivingEntity> wearers = new ArrayList<>();
        wearers.add(p);
        wearers.addAll(NetherLife.packNear(p));
        for (LivingEntity w : wearers) {
            boolean warp = musked(w, WARP_MUSK), crimson = musked(w, CRIMSON_MUSK);
            if (!warp && !crimson) continue;
            for (Hoglin h : w.level().getEntitiesOfClass(Hoglin.class, w.getBoundingBox().inflate(12))) {
                var brain = h.getBrain();
                if (brain.getMemory(MemoryModuleType.ATTACK_TARGET).map(t -> t == w).orElse(false)) brain.eraseMemory(MemoryModuleType.ATTACK_TARGET);
                if (warp) brain.setMemoryWithExpiry(MemoryModuleType.AVOID_TARGET, w, 100);
            }
            if (crimson) {
                for (CreatureEntity c : w.level().getEntitiesOfClass(CreatureEntity.class, w.getBoundingBox().inflate(12),
                        c -> c.isHeatproof() && !c.isTame() && c.getTarget() == w)) c.calm(100);
            }
        }
    }

    // ---- client: lava walking, thermals, sinking ----------------------------------------------------------

    /** Ticks the local player has stood still on lava (Magma Treads grace), and the last tick their sails were wet. */
    private static int stillOnLava;
    private static int wetSailsUntil;

    private static void clientMovement(PlayerTickEvent.Pre e) {
        Player p = e.getEntity();
        if (!p.isControlledByLocalInstance() || p.getAbilities().flying || p.isPassenger()) return;
        lavaWalk(p);
        thermals(p);
        // Slag Plates drawback: you sink in water.
        if (p.isInWater() && Forms.has(p, Abilities.SLAG)) {
            Vec3 v = p.getDeltaMovement();
            p.setDeltaMovement(v.x, v.y - NetherRules.SLAG_SINK, v.z);
        }
        // Hollow Bones II+: glides sink slower.
        int bones = tier(p, Abilities.HOLLOW_BONES);
        if (bones >= 2 && dev.primordia.neoforge.form.Movement.isGliding(p)) {
            Vec3 v = p.getDeltaMovement();
            p.setDeltaMovement(v.x, Math.max(v.y, -CompanionRules.GLIDE_MAX_FALL * (1 - NetherRules.glideSinkCut(bones))), v.z);
        }
    }

    /**
     * Magma Treads: walk on lava like a strider, at 70/85/100% speed by tier. Stand still and you sink after the
     * grace (1/2/3 s); sneak and you sink at once. From tier II, falling onto lava lands you on it.
     */
    private static void lavaWalk(Player p) {
        int treads = tier(p, Abilities.LAVA_WALK);
        if (treads <= 0 || p.isShiftKeyDown()) { stillOnLava = 0; return; }
        Vec3 v = p.getDeltaMovement();
        double surface = lavaSurface(p.level(), p.blockPosition());
        if (Double.isNaN(surface)) surface = lavaSurface(p.level(), p.blockPosition().below());
        if (Double.isNaN(surface) || p.getY() > surface + 0.05) { stillOnLava = 0; return; }
        boolean falling = v.y < -0.3 && NetherRules.safeLavaLanding(treads);
        if (p.getY() < surface - (falling ? 1.5 : 0.6)) { stillOnLava = 0; return; }
        boolean moving = v.horizontalDistanceSqr() >= 1.0e-4;
        stillOnLava = moving ? 0 : stillOnLava + 1;
        if (stillOnLava > NetherRules.lavaGraceTicks(treads)) return; // stood too long: sink
        double share = NetherRules.lavaSpeed(treads);
        p.setPos(p.getX(), surface, p.getZ());
        p.setDeltaMovement(v.x * (share < 1 ? 0.9 + 0.1 * share : 1), Math.max(v.y, 0), v.z * (share < 1 ? 0.9 + 0.1 * share : 1));
        p.setOnGround(true);
        p.resetFallDistance();
    }

    /** The top of the lava at {@code pos}, or NaN if there's no lava there or air isn't above it. */
    private static double lavaSurface(Level level, BlockPos pos) {
        FluidState f = level.getFluidState(pos);
        if (!f.is(FluidTags.LAVA) || !level.getFluidState(pos.above()).isEmpty()) return Double.NaN;
        return pos.getY() + f.getHeight(level, pos);
    }

    /**
     * Thermal Sails: a glide over lava, fire, a campfire or magma rises on the heat, up to a ceiling above it. Reach
     * and ceiling grow with tier; a campfire on a hay bale doubles the reach (II+), soul fire lifts faster (III).
     * Wet sails give no lift for a while. Works in every dimension.
     */
    private static void thermals(Player p) {
        int sails = tier(p, Abilities.THERMAL);
        if (sails <= 0) return;
        if (wet(p)) wetSailsUntil = p.tickCount + NetherRules.WET_SAILS_TICKS;
        if (p.tickCount < wetSailsUntil || !dev.primordia.neoforge.form.Movement.isGliding(p)) return;
        BlockPos.MutableBlockPos m = p.blockPosition().mutable();
        int maxReach = NetherRules.thermalReach(sails, true);
        for (int i = 1; i <= maxReach; i++) {
            m.move(0, -1, 0);
            var s = p.level().getBlockState(m);
            boolean campfire = s.is(BlockTags.CAMPFIRES) && s.getValue(CampfireBlock.LIT);
            boolean heat = s.getFluidState().is(FluidTags.LAVA) || s.is(BlockTags.FIRE) || campfire || s.is(Blocks.MAGMA_BLOCK);
            if (heat) {
                boolean onHay = campfire && p.level().getBlockState(m.below()).is(Blocks.HAY_BLOCK);
                if (i > NetherRules.thermalReach(sails, onHay) || i > NetherRules.thermalCeiling(sails)) return;
                boolean soul = s.is(Blocks.SOUL_FIRE) || s.is(Blocks.SOUL_CAMPFIRE);
                double lift = NetherRules.THERMAL_LIFT * (soul && sails >= 3 ? NetherRules.SOUL_FIRE_LIFT : 1);
                Vec3 v = p.getDeltaMovement();
                p.setDeltaMovement(v.x, Math.max(v.y, lift), v.z);
                return;
            }
            if (!s.isAir() && !s.canBeReplaced()) return; // the heat is blocked
        }
    }

    // ---- Warp Gland: Blink ---------------------------------------------------------------------------------

    /** Game time until which a player's body lets arrows and fireballs through (Warp Gland II+). */
    private static final dev.primordia.neoforge.util.ServerScoped<Map<UUID, Long>> phasing = dev.primordia.neoforge.util.ServerScoped.of(() -> new HashMap<>()); // memory-only: a short phasing window

    /**
     * Warp Gland: Dash becomes a teleport where you look, upward too (6/8/10 blocks by tier). It stops short of the
     * first solid block, never enters a claim you may not use, resets your fall and costs a point of hunger. Not
     * while wet. Tier II lets shots pass through you a moment after; tier III leaves an after-image that whatever was
     * chasing you follows instead.
     */
    public static boolean blink(ServerPlayer p, Vec3 dir) {
        if (wet(p)) {
            p.displayClientMessage(Notify.text("nether.nether_parts.too_wet_blink"), true);
            return false;
        }
        int gland = Math.max(1, tier(p, Abilities.BLINK));
        ServerLevel level = p.serverLevel();
        Vec3 from = p.position().add(0, 0.1, 0);
        if (dir.lengthSqr() < 1.0e-6) return false;
        dir = dir.normalize();
        Vec3 far = from.add(dir.scale(NetherRules.blinkRange(gland) + 0.5));
        double clear = Math.min(clearance(level, p, from, far), clearance(level, p, from.add(0, p.getBbHeight() * 0.9, 0),
                far.add(0, p.getBbHeight() * 0.9, 0)));
        double d = NetherRules.blinkDistance(clear, gland);
        Vec3 to = from.add(dir.scale(d));
        for (double s = 0.5; s <= d; s += 0.5) {
            Vec3 at = from.add(dir.scale(s));
            if (!Claims.may(p, level.dimension(), BlockPos.containing(at), ClaimAction.USE)) {
                d = Math.max(0, s - 1);
                to = from.add(dir.scale(d));
                break;
            }
        }
        if (d < 1 || !level.noCollision(p, p.getBoundingBox().move(to.subtract(p.position())))) {
            p.displayClientMessage(Notify.text("nether.nether_parts.no_room_blink_there"), true);
            return false;
        }
        Vec3 left = p.position();
        level.sendParticles(ParticleTypes.REVERSE_PORTAL, p.getX(), p.getY(0.5), p.getZ(), 20, 0.3, 0.5, 0.3, 0.05);
        p.teleportTo(to.x, to.y - 0.1, to.z);
        p.resetFallDistance();
        p.causeFoodExhaustion(NetherRules.BLINK_EXHAUSTION);
        level.playSound(null, to.x, to.y, to.z, dev.primordia.neoforge.sound.PrimordiaSounds.BLINK.get(), SoundSource.PLAYERS, 0.7f, 1.4f);
        level.sendParticles(ParticleTypes.REVERSE_PORTAL, to.x, to.y + p.getBbHeight() / 2, to.z, 20, 0.3, 0.5, 0.3, 0.05);
        if (gland >= 2) phasing.get().put(p.getUUID(), level.getGameTime() + NetherRules.BLINK_PHASE_TICKS);
        if (gland >= 3) {
            // The after-image: a lingering shape where you were, and the chase loses you.
            level.sendParticles(ParticleTypes.SOUL, left.x, left.y + p.getBbHeight() / 2, left.z, 30, 0.25, p.getBbHeight() / 3, 0.25, 0.0);
            for (Mob m : level.getEntitiesOfClass(Mob.class, new AABB(left, left).inflate(24), m -> m.getTarget() == p)) {
                m.setTarget(null);
                m.getBrain().eraseMemory(MemoryModuleType.ATTACK_TARGET);
                m.getNavigation().moveTo(left.x, left.y, left.z, 1.0);
                m.getPersistentData().putLong("primordia:lost_until", level.getGameTime() + NetherRules.BLINK_LOSE_TICKS);
            }
        }
        return true;
    }

    private static double clearance(ServerLevel level, ServerPlayer p, Vec3 from, Vec3 to) {
        var hit = level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
        return hit.getType() == HitResult.Type.MISS ? from.distanceTo(to) : from.distanceTo(hit.getLocation());
    }

    /** Warp Gland II+: arrows and fireballs pass through you for a moment after a Blink. */
    private static void phase(ProjectileImpactEvent e) {
        if (!(e.getRayTraceResult() instanceof EntityHitResult hit) || !(hit.getEntity() instanceof ServerPlayer p)) return;
        Long until = phasing.get().get(p.getUUID());
        if (until != null && p.level().getGameTime() <= until) e.setCanceled(true);
    }

    /** A mob that lost you to a Blink after-image doesn't pick you again until the time is up. */
    public static boolean lostTrack(Mob m, LivingEntity target) {
        return target instanceof Player && m.getPersistentData().getLong("primordia:lost_until") > m.level().getGameTime();
    }

    // ---- Soul Howl -----------------------------------------------------------------------------------------

    private static final Set<EntityType<?>> NETHER_UNDEAD = Set.of(EntityType.SKELETON, EntityType.WITHER_SKELETON, EntityType.ZOMBIFIED_PIGLIN);

    /**
     * Soul Howl: the roar slows everything it reaches (3/4/5 s by tier) and calls pack members within 48 blocks to
     * you. Tier II makes Nether undead flee; tier III's rallied pack runs faster. The roar already carries through
     * walls. Loud: hostile mobs within 24 blocks notice you.
     */
    public static void howl(ServerPlayer p, double radius) {
        int howl = tier(p, Abilities.SOUL_HOWL);
        if (howl <= 0) return;
        ServerLevel level = p.serverLevel();
        for (LivingEntity l : level.getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().inflate(radius),
                l -> l != p && l.isAlive() && l.distanceTo(p) <= radius && !(l instanceof Player)
                        && !l.getType().is(net.neoforged.neoforge.common.Tags.EntityTypes.BOSSES)
                        && !(l instanceof CreatureEntity c && c.isOwnedBy(p)))) {
            l.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, NetherRules.howlSlowTicks(howl), NetherRules.SOUL_HOWL_AMPLIFIER));
            level.sendParticles(ParticleTypes.SOUL, l.getX(), l.getY(0.5), l.getZ(), 4, 0.3, 0.3, 0.3, 0.02);
            if (howl >= 2 && NETHER_UNDEAD.contains(l.getType()) && l instanceof PathfinderMob m) {
                m.setTarget(null);
                Vec3 away = DefaultRandomPos.getPosAway(m, 16, 7, p.position());
                if (away != null) m.getNavigation().moveTo(away.x, away.y, away.z, 1.3);
                m.getPersistentData().putLong("primordia:lost_until", level.getGameTime() + NetherRules.HOWL_FLEE_TICKS);
            }
        }
        // The rally: the pack comes to you.
        for (CreatureEntity c : level.getEntitiesOfClass(CreatureEntity.class, p.getBoundingBox().inflate(NetherRules.HOWL_RALLY_RANGE),
                c -> c.isAlive() && c.isOwnedBy(p) && !c.isDowned())) {
            c.setTarget(null);
            c.getNavigation().moveTo(p, 1.3);
            if (howl >= 3) c.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, NetherRules.HOWL_RALLY_SPEED_TICKS, 1));
        }
        // Loud: hostiles near notice you (except the undead a tier II howl sent running).
        for (Mob m : level.getEntitiesOfClass(Mob.class, p.getBoundingBox().inflate(NetherRules.HOWL_NOTICE_RANGE),
                m -> m instanceof Enemy && m.getTarget() == null && m.distanceTo(p) <= NetherRules.HOWL_NOTICE_RANGE
                        && !(howl >= 2 && NETHER_UNDEAD.contains(m.getType())))) {
            m.setTarget(p);
        }
    }

    /** For Slag Plates III, called with every hit a player takes. */
    static void recordHit(LivingEntity victim, float amount) {
        if (victim instanceof Player) lastHit.get().put(victim.getUUID(), amount);
    }

    // ---- Nether-born -----------------------------------------------------------------------------------------

    private static final Set<String> NETHER_PARTS = Set.of("primordia:cinder_hide", "primordia:fungal_maw", "primordia:warp_gland",
            "primordia:hollow_bones", "primordia:magma_treads", "primordia:slag_plates", "primordia:thermal_sails", "primordia:soul_howl");

    /** A body wearing three or more Nether parts (any tier) is Nether-born. */
    public static boolean netherBorn(Player p) {
        return Forms.genome(p).map(g -> g.parts().stream().map(pl -> dev.primordia.core.part.PartTiers.baseOf(pl.partId()))
                .filter(NETHER_PARTS::contains).distinct().count() >= NetherRules.NETHER_BORN_PARTS).orElse(false);
    }

    private static long nativesSeed = Long.MIN_VALUE;
    private static Set<String> natives = Set.of();

    /** The native species of the five Nether biomes in this world (four each), by species id. */
    public static Set<String> nativeSpecies(net.minecraft.server.MinecraftServer server) {
        ServerLevel nether = server.getLevel(Level.NETHER);
        if (nether == null) return Set.of();
        if (nativesSeed == nether.getSeed()) return natives;
        var biomes = server.registryAccess().registryOrThrow(net.minecraft.core.registries.Registries.BIOME);
        Set<String> out = new HashSet<>();
        for (var key : List.of(net.minecraft.world.level.biome.Biomes.NETHER_WASTES, net.minecraft.world.level.biome.Biomes.CRIMSON_FOREST,
                net.minecraft.world.level.biome.Biomes.WARPED_FOREST, net.minecraft.world.level.biome.Biomes.SOUL_SAND_VALLEY,
                net.minecraft.world.level.biome.Biomes.BASALT_DELTAS)) {
            var holder = biomes.getHolder(key);
            if (holder.isEmpty()) continue;
            for (int i = 0; i < dev.primordia.neoforge.progress.WildSpawns.SPECIES_PER_BIOME; i++)
                out.add(dev.primordia.neoforge.progress.WildSpawns.designFor(nether, key.location().toString(), holder.get(), i).id().toString());
        }
        natives = Set.copyOf(out);
        nativesSeed = nether.getSeed();
        return natives;
    }
}
