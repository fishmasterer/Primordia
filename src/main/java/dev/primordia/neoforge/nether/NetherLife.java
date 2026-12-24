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
 * The Creature stage in the Nether (Nether integration design, step 1): Nether plants as food and your pack
 * following you through portals. The Nether parts' effects are {@link NetherParts}. Native species, coats and fossils are data
 * and {@link dev.primordia.core.wild.NetherRules}; a native's fire immunity is {@link CreatureEntity#isHeatproof}.
 * Vanilla mobs are untouched.
 */
public final class NetherLife {
    private NetherLife() {}


    public static void register(IEventBus modBus) {
        modBus.addListener(NetherLife::netherPlantsAreFood);
        NetherParts.register();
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

    // ---- the pack through portals --------------------------------------------------------------------------

    /** Pack members to bring along, by player, between leaving one level and arriving in the next. */
    private static final dev.primordia.neoforge.util.ServerScoped<Map<UUID, List<UUID>>> travelling = dev.primordia.neoforge.util.ServerScoped.of(() -> new HashMap<>()); // memory-only: pack members crossing a portal with their player

    /** Without this a pack is stranded, as vanilla pets are. Members and party within 16 blocks go with you. */
    private static void leaving(EntityTravelToDimensionEvent e) {
        if (!(e.getEntity() instanceof ServerPlayer p) || !(p.level() instanceof ServerLevel from)) return;
        boolean nether = from.dimension() == Level.NETHER || e.getDimension() == Level.NETHER;
        if (!nether) return;
        List<UUID> pack = new ArrayList<>();
        for (CreatureEntity c : packNear(p)) pack.add(c.getUUID());
        // Tamed vanilla pets that are following, as the pack does (second vanilla audit, finding 1).
        for (var pet : dev.primordia.neoforge.vanilla.VanillaGameplay.pets(p, NetherRules.PACK_PORTAL_RANGE))
            if (!pet.isOrderedToSit()) pack.add(pet.getUUID());
        // A tribe's hunting party follows the same way (Nether design, "Your own tribe").
        for (CreatureEntity c : dev.primordia.neoforge.tribe.Party.of(p))
            if (c.distanceTo(p) <= NetherRules.PACK_PORTAL_RANGE && !pack.contains(c.getUUID())) pack.add(c.getUUID());
        if (pack.isEmpty()) travelling.get().remove(p.getUUID());
        else travelling.get().put(p.getUUID(), pack);
    }

    /** Pack members close enough to come through a portal with {@code p}: tame, theirs, following, and up. */
    public static List<CreatureEntity> packNear(ServerPlayer p) {
        return p.serverLevel().getEntitiesOfClass(CreatureEntity.class, p.getBoundingBox().inflate(NetherRules.PACK_PORTAL_RANGE),
                c -> c.isAlive() && c.isTame() && p.getUUID().equals(c.getOwnerUUID()) && c.travelsWithOwner() && !c.isDowned()
                        && c.distanceTo(p) <= NetherRules.PACK_PORTAL_RANGE);
    }

    private static void arrived(PlayerEvent.PlayerChangedDimensionEvent e) {
        if (!(e.getEntity() instanceof ServerPlayer p)) return;
        List<UUID> pack = travelling.get().remove(p.getUUID());
        if (pack == null) return;
        ServerLevel from = p.server.getLevel(e.getFrom());
        if (from == null) return;
        int n = 0;
        for (UUID id : pack) {
            if (from.getEntity(id) instanceof CreatureEntity c && c.isAlive()) {
                c.rejoin(p);
                n++;
            } else if (from.getEntity(id) instanceof net.minecraft.world.entity.TamableAnimal pet && pet.isAlive()) {
                pet.teleportTo(p.serverLevel(), p.getX(), p.getY(), p.getZ(), java.util.Set.of(), pet.getYRot(), pet.getXRot());
                n++;
            }
        }
        if (n > 0) p.serverLevel().playSound(null, p.blockPosition(), PrimordiaSounds.MILESTONE.get(), SoundSource.PLAYERS, 0.3f, 1.6f);
    }
}
