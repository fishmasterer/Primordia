package dev.primordia.neoforge.nether;

import dev.primordia.core.claim.ClaimAction;
import dev.primordia.core.companion.Abilities;
import dev.primordia.core.wild.NetherRules;
import dev.primordia.neoforge.claim.Claims;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.form.Forms;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.ModifyDefaultComponentsEvent;
import net.neoforged.neoforge.event.entity.EntityTravelToDimensionEvent;
import net.neoforged.neoforge.event.entity.living.LivingFallEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * The Creature stage in the Nether (Nether integration design, step 1): the five heat-adapted parts' effects,
 * Nether plants as food, and your pack following you through portals. Native species, coats and fossils are data
 * and {@link dev.primordia.core.wild.NetherRules}; a native's fire immunity is {@link CreatureEntity#isHeatproof}.
 * Vanilla mobs are untouched.
 */
public final class NetherLife {
    private NetherLife() {}

    private static final ResourceLocation SOUL_SAND_SPEED = ResourceLocation.fromNamespaceAndPath("primordia", "hollow_bones_soul_sand");
    private static final ResourceLocation SLAG_KNOCKBACK = ResourceLocation.fromNamespaceAndPath("primordia", "slag_plates");

    public static void register(IEventBus modBus) {
        modBus.addListener(NetherLife::netherPlantsAreFood);
        NeoForge.EVENT_BUS.addListener(NetherLife::heat);
        NeoForge.EVENT_BUS.addListener(NetherLife::fall);
        NeoForge.EVENT_BUS.addListener(NetherLife::serverTick);
        NeoForge.EVENT_BUS.addListener(NetherLife::lavaWalk);
        NeoForge.EVENT_BUS.addListener(NetherLife::thermals);
        NeoForge.EVENT_BUS.addListener(NetherLife::leaving);
        NeoForge.EVENT_BUS.addListener(NetherLife::arrived);
    }

    // ---- food --------------------------------------------------------------------------------------------

    /** Nether fungus, roots and wart are a small plant meal for every body, so a herbivore never starves there. */
    private static void netherPlantsAreFood(ModifyDefaultComponentsEvent e) {
        FoodProperties small = new FoodProperties.Builder().nutrition(NetherRules.PLANT_NUTRITION)
                .saturationModifier(NetherRules.PLANT_SATURATION).build();
        for (String id : NetherRules.PLANT_FOODS) {
            Item item = BuiltInRegistries.ITEM.get(ResourceLocation.parse(id));
            e.modify(item, b -> b.set(DataComponents.FOOD, small));
        }
    }

    public static boolean isNetherPlant(ItemStack stack) {
        return NetherRules.PLANT_FOODS.contains(BuiltInRegistries.ITEM.getKey(stack.getItem()).toString());
    }

    // ---- heat ----------------------------------------------------------------------------------------------

    private static Set<String> abilities(LivingEntity e) {
        if (e instanceof Player p) return Forms.abilities(p);
        if (e instanceof CreatureEntity c) return c.abilities();
        return Set.of();
    }

    /** Cinder Hide halves fire and lava damage; Magma Treads make magma blocks harmless. */
    private static void heat(LivingIncomingDamageEvent e) {
        LivingEntity victim = e.getEntity();
        if (victim.level().isClientSide) return;
        var source = e.getSource();
        boolean hotFloor = source.is(DamageTypes.HOT_FLOOR);
        if (!hotFloor && !source.is(DamageTypeTags.IS_FIRE)) return;
        Set<String> a = abilities(victim);
        if (hotFloor && a.contains(Abilities.LAVA_WALK)) {
            e.setCanceled(true);
            return;
        }
        if (a.contains(Abilities.HEATPROOF)) e.setAmount((float) (e.getAmount() * NetherRules.HEATPROOF_DAMAGE));
    }

    private static void fall(LivingFallEvent e) {
        if (e.getEntity() instanceof Player p && Forms.has(p, Abilities.HOLLOW_BONES)) {
            e.setDamageMultiplier((float) (e.getDamageMultiplier() * NetherRules.HOLLOW_BONES_FALL));
        }
    }

    /** Cinder Hide stops the burning once you're out of the fire; Hollow Bones cross soul sand at full speed. */
    private static void serverTick(PlayerTickEvent.Post e) {
        if (!(e.getEntity() instanceof ServerPlayer p) || p.tickCount % 2 != 0) return;
        Set<String> a = Forms.abilities(p);
        if (a.contains(Abilities.HEATPROOF) && p.isOnFire() && !p.isInLava() && !touchingFire(p)) p.clearFire();
        var kb = p.getAttribute(Attributes.KNOCKBACK_RESISTANCE);
        if (kb != null) {
            if (a.contains(Abilities.SLAG)) kb.addOrUpdateTransientModifier(new AttributeModifier(SLAG_KNOCKBACK,
                    NetherRules.SLAG_KNOCKBACK_RESISTANCE, AttributeModifier.Operation.ADD_VALUE));
            else kb.removeModifier(SLAG_KNOCKBACK);
        }
        var speed = p.getAttribute(Attributes.MOVEMENT_SPEED);
        if (speed == null) return;
        boolean onSoulSand = a.contains(Abilities.HOLLOW_BONES) && p.onGround()
                && p.level().getBlockState(p.getBlockPosBelowThatAffectsMyMovement()).is(Blocks.SOUL_SAND);
        if (onSoulSand) speed.addOrUpdateTransientModifier(new AttributeModifier(SOUL_SAND_SPEED, NetherRules.SOUL_SAND_SPEED_BONUS,
                AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
        else speed.removeModifier(SOUL_SAND_SPEED);
    }

    private static boolean touchingFire(Player p) {
        return p.level().getBlockStatesIfLoaded(p.getBoundingBox().inflate(0.05))
                .anyMatch(s -> s.is(BlockTags.FIRE) || s.is(BlockTags.CAMPFIRES) || s.getFluidState().is(FluidTags.LAVA));
    }

    /**
     * Magma Treads: walk on lava while moving, like a strider. Player movement runs on the player's own client, so
     * this runs there: moving over lava holds you on its surface; stop or sneak and you sink.
     */
    private static void lavaWalk(PlayerTickEvent.Pre e) {
        Player p = e.getEntity();
        if (!p.isControlledByLocalInstance() || p.isShiftKeyDown() || p.getAbilities().flying || p.isPassenger()) return;
        Vec3 v = p.getDeltaMovement();
        if (v.horizontalDistanceSqr() < 1.0e-4 || !Forms.has(p, Abilities.LAVA_WALK)) return;
        double surface = lavaSurface(p.level(), p.blockPosition());
        if (Double.isNaN(surface)) surface = lavaSurface(p.level(), p.blockPosition().below());
        if (Double.isNaN(surface) || p.getY() > surface + 0.05 || p.getY() < surface - 0.6) return;
        p.setPos(p.getX(), surface, p.getZ());
        p.setDeltaMovement(v.x, Math.max(v.y, 0), v.z);
        p.setOnGround(true);
        p.resetFallDistance();
    }

    /**
     * Thermal Sails: a glide over lava, fire or a campfire (within {@link NetherRules#THERMAL_REACH} blocks below)
     * rises on the heat. Works over Overworld lava and campfires too. Runs on the player's client, like gliding.
     */
    private static void thermals(PlayerTickEvent.Pre e) {
        Player p = e.getEntity();
        if (!p.isControlledByLocalInstance() || !dev.primordia.neoforge.form.Movement.isGliding(p) || !Forms.has(p, Abilities.THERMAL)) return;
        BlockPos.MutableBlockPos m = p.blockPosition().mutable();
        for (int i = 0; i < NetherRules.THERMAL_REACH; i++) {
            m.move(0, -1, 0);
            var s = p.level().getBlockState(m);
            if (s.getFluidState().is(FluidTags.LAVA) || s.is(BlockTags.FIRE) || s.is(BlockTags.CAMPFIRES) || s.is(Blocks.MAGMA_BLOCK)) {
                Vec3 v = p.getDeltaMovement();
                p.setDeltaMovement(v.x, Math.max(v.y, NetherRules.THERMAL_LIFT), v.z);
                return;
            }
            if (!s.isAir() && !s.canBeReplaced()) return; // the heat is blocked
        }
    }

    /** The top of the lava at {@code pos}, or NaN if there's no lava there or air isn't above it. */
    private static double lavaSurface(Level level, BlockPos pos) {
        FluidState f = level.getFluidState(pos);
        if (!f.is(FluidTags.LAVA) || !level.getFluidState(pos.above()).isEmpty()) return Double.NaN;
        return pos.getY() + f.getHeight(level, pos);
    }

    // ---- blink ---------------------------------------------------------------------------------------------

    /**
     * Warp Gland: Dash becomes a short teleport the way you look. It stops short of the first solid block (never
     * through a wall) and never carries you into land you may not use.
     */
    public static void blink(ServerPlayer p) {
        ServerLevel level = p.serverLevel();
        Vec3 from = p.position().add(0, 0.1, 0);
        Vec3 dir = p.getLookAngle();
        if (dir.lengthSqr() < 1.0e-6) return;
        dir = dir.normalize();
        Vec3 far = from.add(dir.scale(NetherRules.BLINK_RANGE + 0.5));
        // Clear along the feet and the head line, so a low ceiling also stops it.
        double clear = Math.min(clearance(level, p, from, far), clearance(level, p, from.add(0, p.getBbHeight() * 0.9, 0),
                far.add(0, p.getBbHeight() * 0.9, 0)));
        double d = NetherRules.blinkDistance(clear);
        Vec3 to = from.add(dir.scale(d));
        // Stop at the edge of claimed land you may not use.
        for (double s = 0.5; s <= d; s += 0.5) {
            Vec3 at = from.add(dir.scale(s));
            if (!Claims.may(p, level.dimension(), BlockPos.containing(at), ClaimAction.USE)) {
                d = Math.max(0, s - 1);
                to = from.add(dir.scale(d));
                break;
            }
        }
        if (d < 1 || !level.noCollision(p, p.getBoundingBox().move(to.subtract(p.position())))) {
            p.displayClientMessage(net.minecraft.network.chat.Component.literal("No room to blink there."), true);
            return;
        }
        level.sendParticles(ParticleTypes.REVERSE_PORTAL, p.getX(), p.getY(0.5), p.getZ(), 20, 0.3, 0.5, 0.3, 0.05);
        p.teleportTo(to.x, to.y - 0.1, to.z);
        p.resetFallDistance();
        level.playSound(null, to.x, to.y, to.z, SoundEvents.ENDERMAN_TELEPORT, SoundSource.PLAYERS, 0.7f, 1.4f);
        level.sendParticles(ParticleTypes.REVERSE_PORTAL, to.x, to.y + p.getBbHeight() / 2, to.z, 20, 0.3, 0.5, 0.3, 0.05);
    }

    private static double clearance(ServerLevel level, ServerPlayer p, Vec3 from, Vec3 to) {
        var hit = level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
        return hit.getType() == HitResult.Type.MISS ? from.distanceTo(to) : from.distanceTo(hit.getLocation());
    }

    // ---- the pack through portals --------------------------------------------------------------------------

    /** Pack members to bring along, by player, between leaving one level and arriving in the next. */
    private static final Map<UUID, List<UUID>> travelling = new HashMap<>();

    /** Without this a pack is stranded, as vanilla pets are. Members within 16 blocks go with you. */
    private static void leaving(EntityTravelToDimensionEvent e) {
        if (!(e.getEntity() instanceof ServerPlayer p) || !(p.level() instanceof ServerLevel from)) return;
        boolean nether = from.dimension() == Level.NETHER || e.getDimension() == Level.NETHER;
        if (!nether) return;
        List<UUID> pack = new ArrayList<>();
        for (CreatureEntity c : packNear(p)) pack.add(c.getUUID());
        if (pack.isEmpty()) travelling.remove(p.getUUID());
        else travelling.put(p.getUUID(), pack);
    }

    /** Pack members close enough to come through a portal with {@code p}: tame, theirs, following, and up. */
    public static List<CreatureEntity> packNear(ServerPlayer p) {
        return p.serverLevel().getEntitiesOfClass(CreatureEntity.class, p.getBoundingBox().inflate(NetherRules.PACK_PORTAL_RANGE),
                c -> c.isAlive() && c.isTame() && p.getUUID().equals(c.getOwnerUUID()) && c.travelsWithOwner() && !c.isDowned()
                        && c.distanceTo(p) <= NetherRules.PACK_PORTAL_RANGE);
    }

    private static void arrived(PlayerEvent.PlayerChangedDimensionEvent e) {
        if (!(e.getEntity() instanceof ServerPlayer p)) return;
        List<UUID> pack = travelling.remove(p.getUUID());
        if (pack == null) return;
        ServerLevel from = p.server.getLevel(e.getFrom());
        if (from == null) return;
        int n = 0;
        for (UUID id : pack) {
            if (from.getEntity(id) instanceof CreatureEntity c && c.isAlive()) {
                c.rejoin(p);
                n++;
            }
        }
        if (n > 0) p.serverLevel().playSound(null, p.blockPosition(), PrimordiaSounds.MILESTONE.get(), SoundSource.PLAYERS, 0.3f, 1.6f);
    }
}
