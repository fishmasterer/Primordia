package dev.primordia.neoforge.vanilla;

import dev.primordia.core.companion.Order;
import dev.primordia.core.progress.DnaRewards;
import dev.primordia.neoforge.form.Stealth;
import dev.primordia.neoforge.progress.FossilBlock;
import dev.primordia.neoforge.progress.Progression;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.level.saveddata.maps.MapDecorationType;
import net.minecraft.world.level.saveddata.maps.MapDecorationTypes;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.VanillaGameEvent;
import net.neoforged.neoforge.event.entity.living.LivingEntityUseItemEvent;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Vanilla ties for the body and the world (second vanilla audit, findings 1, 4, 5 and 13): tamed vanilla pets hear the
 * Bone Whistle, stealth feet don't set off sculk, a brush uncovers a Fossil, and a map used on your Totem or Town Hall
 * marks it and the rivals you have met. See {@code docs/vanilla-gameplay.md}.
 */
public final class VanillaGameplay {
    private VanillaGameplay() {}

    /** Ticks of brushing a Fossil takes: about three times as long as mining one with an iron pickaxe. */
    public static final int BRUSH_TICKS = 80;

    public static void register() {
        NeoForge.EVENT_BUS.addListener(VanillaGameplay::quietFeet);
        NeoForge.EVENT_BUS.addListener(VanillaGameplay::brushing);
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.tick.PlayerTickEvent.Post e) -> {
            if (e.getEntity() instanceof ServerPlayer p && p.tickCount % 5 == 0) glow(p);
        });
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.entity.player.PlayerEvent.PlayerLoggedOutEvent e) -> {
            if (e.getEntity() instanceof ServerPlayer p) unlight(p);
        });
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.server.ServerStoppingEvent e) -> {
            for (ServerPlayer p : e.getServer().getPlayerList().getPlayers()) unlight(p);
        });
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.entity.player.PlayerEvent.PlayerChangedDimensionEvent e) -> {
            if (e.getEntity() instanceof ServerPlayer p) unlight(p);
        });
    }

    // ---- glow parts ------------------------------------------------------------------------------------------------

    /** Parts that glow, and the light a body wearing one gives: 10, under a torch's 14, so torches still matter. */
    public static final java.util.Set<String> GLOW_PARTS = java.util.Set.of("primordia:eyes_glow", "primordia:lithic_lantern",
            "primordia:eyes_lantern", "primordia:mycel_lures");
    public static final int GLOW_LIGHT = 10;

    private record Lit(net.minecraft.resources.ResourceKey<net.minecraft.world.level.Level> dim, BlockPos pos) {}

    /** The one light block each glowing player has put down (memory only; each is taken up as they move on). */
    private static final ServerScoped<Map<UUID, Lit>> LIT = ServerScoped.of(HashMap::new); // memory-only: each light is taken up as its player moves, leaves or the server stops

    /** Whether this body wears a glowing part. */
    public static boolean glows(ServerPlayer p) {
        return !p.isSpectator() && p.isAlive() && dev.primordia.neoforge.form.Forms.genome(p)
                .map(g -> g.parts().stream().anyMatch(pl -> GLOW_PARTS.contains(dev.primordia.core.part.PartTiers.baseOf(pl.partId())))).orElse(false);
    }

    /** Lights the air at a glowing body's head where it is darker than the glow, and takes up the last light. Public for tests. */
    public static void glow(ServerPlayer p) {
        Lit was = LIT.get().get(p.getUUID());
        BlockPos at = p.blockPosition().above();
        ServerLevel level = p.serverLevel();
        if (was != null && was.dim().equals(level.dimension()) && was.pos().equals(at) && glows(p)) return;
        unlight(p);
        if (!glows(p) || !level.getBlockState(at).is(net.minecraft.world.level.block.Blocks.AIR) && !level.getBlockState(at).is(net.minecraft.world.level.block.Blocks.CAVE_AIR)) return;
        if (level.getBrightness(net.minecraft.world.level.LightLayer.BLOCK, at) >= GLOW_LIGHT) return;
        if (!dev.primordia.neoforge.claim.Claims.may(p, level.dimension(), at, dev.primordia.core.claim.ClaimAction.PLACE)) return;
        level.setBlock(at, net.minecraft.world.level.block.Blocks.LIGHT.defaultBlockState().setValue(net.minecraft.world.level.block.LightBlock.LEVEL, GLOW_LIGHT),
                net.minecraft.world.level.block.Block.UPDATE_CLIENTS);
        LIT.get().put(p.getUUID(), new Lit(level.dimension(), at));
    }

    /** Takes up this player's light, if it is still there. */
    public static void unlight(ServerPlayer p) {
        Lit was = LIT.get().remove(p.getUUID());
        if (was == null) return;
        ServerLevel level = p.server.getLevel(was.dim());
        if (level != null && level.isLoaded(was.pos()) && level.getBlockState(was.pos()).is(net.minecraft.world.level.block.Blocks.LIGHT))
            level.setBlock(was.pos(), net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), net.minecraft.world.level.block.Block.UPDATE_CLIENTS);
    }

    // ---- pets ------------------------------------------------------------------------------------------------------

    /**
     * The Bone Whistle's order reaches tamed vanilla pets in earshot too: Stay sits them, Follow and Hunt stand them up.
     * They never join the pack or count toward its size. Returns how many heard it.
     */
    public static int orderPets(ServerPlayer p, Order order, double range) {
        if (order != Order.STAY && order != Order.FOLLOW && order != Order.HUNT) return 0;
        List<TamableAnimal> pets = pets(p, range);
        for (TamableAnimal t : pets) {
            t.setOrderedToSit(order == Order.STAY);
            t.setInSittingPose(order == Order.STAY);
            t.getNavigation().stop();
        }
        return pets.size();
    }

    /** Tamed vanilla pets of this player within {@code range}, awake and alive. */
    public static List<TamableAnimal> pets(ServerPlayer p, double range) {
        return p.serverLevel().getEntitiesOfClass(TamableAnimal.class, p.getBoundingBox().inflate(range),
                t -> t.isAlive() && t.isTame() && t.isOwnedBy(p) && !(t instanceof dev.primordia.neoforge.entity.CreatureEntity));
    }

    // ---- sculk -----------------------------------------------------------------------------------------------------

    /** Walking on stealth feet makes no vibration; running, landing, fighting and breaking blocks still do. */
    static void quietFeet(VanillaGameEvent e) {
        if (!(e.getCause() instanceof ServerPlayer p) || p.isSprinting()) return;
        Holder<GameEvent> ev = e.getVanillaEvent();
        if (!ev.is(GameEvent.STEP) && !ev.is(GameEvent.SWIM)) return;
        if (Stealth.canHideNow(p)) e.setCanceled(true);
    }

    // ---- brushing fossils ------------------------------------------------------------------------------------------

    private record Brushing(BlockPos pos, int ticks) {}

    /** Who is brushing which Fossil, and for how long (memory only: a few seconds of work). */
    private static final ServerScoped<Map<UUID, Brushing>> BRUSHING = ServerScoped.of(HashMap::new); // memory-only: a few seconds of brushing

    /** Each tick a brush is used: on the same Fossil for {@link #BRUSH_TICKS}, it comes out whole. */
    static void brushing(LivingEntityUseItemEvent.Tick e) {
        if (!(e.getEntity() instanceof ServerPlayer p) || !e.getItem().is(Items.BRUSH)) return;
        Map<UUID, Brushing> all = BRUSHING.get();
        BlockPos at = lookedAt(p);
        if (at == null || !(p.serverLevel().getBlockState(at).getBlock() instanceof FossilBlock)) {
            all.remove(p.getUUID());
            return;
        }
        Brushing was = all.get(p.getUUID());
        int ticks = was != null && was.pos().equals(at) ? was.ticks() + 1 : 1;
        if (ticks % 10 == 0) p.serverLevel().playSound(null, at, SoundEvents.BRUSH_GRAVEL, SoundSource.PLAYERS, 0.8f, 1f);
        if (ticks < BRUSH_TICKS) {
            all.put(p.getUUID(), new Brushing(at, ticks));
            return;
        }
        all.remove(p.getUUID());
        brushOpen(p, p.serverLevel(), at);
        EquipmentSlot slot = p.getUsedItemHand() == net.minecraft.world.InteractionHand.MAIN_HAND ? EquipmentSlot.MAINHAND : EquipmentSlot.OFFHAND;
        e.getItem().hurtAndBreak(1, p, slot);
    }

    /** A brushed Fossil: opened with the brushed part chance, then broken as if mined. Public for tests. */
    public static void brushOpen(ServerPlayer p, ServerLevel level, BlockPos at) {
        Progression.openFossil(p, level, at, DnaRewards.BRUSHED_FOSSIL_PART_CHANCE);
        level.destroyBlock(at, true, p);
    }

    private static BlockPos lookedAt(ServerPlayer p) {
        double reach = p.blockInteractionRange();
        Vec3 eye = p.getEyePosition();
        BlockHitResult hit = p.level().clip(new ClipContext(eye, eye.add(p.getLookAngle().scale(reach)), ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, p));
        return hit.getType() == HitResult.Type.BLOCK ? hit.getBlockPos() : null;
    }

    // ---- maps ------------------------------------------------------------------------------------------------------

    /**
     * Marks a filled map with a home (a banner in its colour) and the places given (a red X for a rival camp, a house
     * for a rival city). Places off the map's edge are left off by Minecraft. Returns whether it was a map.
     */
    public static boolean markMap(ItemStack map, String key, BlockPos home, String colour, List<BlockPos> camps, List<BlockPos> cities) {
        if (!map.is(Items.FILLED_MAP)) return false;
        MapItemSavedData.addTargetDecoration(map, home, key + "_home", banner(colour));
        for (int i = 0; i < camps.size(); i++) MapItemSavedData.addTargetDecoration(map, camps.get(i), key + "_camp" + i, MapDecorationTypes.RED_X);
        for (int i = 0; i < cities.size(); i++) MapItemSavedData.addTargetDecoration(map, cities.get(i), key + "_city" + i, MapDecorationTypes.PLAINS_VILLAGE);
        return true;
    }

    /** The banner marker of a dye colour's name, white for any other. */
    static Holder<MapDecorationType> banner(String colour) {
        return BuiltInRegistries.MAP_DECORATION_TYPE.getHolder(net.minecraft.resources.ResourceLocation.withDefaultNamespace(colour + "_banner"))
                .<Holder<MapDecorationType>>map(h -> h).orElse(MapDecorationTypes.WHITE_BANNER);
    }
}
