package dev.primordia.neoforge.voyage;

import com.mojang.serialization.MapCodec;
import dev.primordia.core.voyage.Climate;
import dev.primordia.core.voyage.Outpost;
import dev.primordia.core.voyage.TerraRules;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredItem;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Optional;

/**
 * The climate devices, in the world ({@link Climate}): the Air Pump, Air Vent, Heater, Cooler, Water Pump and Drain. Stood within reach of
 * one of your town's colonies, each moves its gauge for the whole planet every dawn, whether or not anyone is there.
 * The Emitter they replaced still works, on whichever gauge is further out.
 */
public final class Terraform {
    private Terraform() {}

    public static final DeferredBlock<DeviceBlock> EMITTER = device(Climate.Device.EMITTER, MapColor.COLOR_LIGHT_GREEN);
    public static final DeferredBlock<DeviceBlock> AIR_PUMP = device(Climate.Device.AIR_PUMP, MapColor.COLOR_LIGHT_BLUE);
    public static final DeferredBlock<DeviceBlock> AIR_VENT = device(Climate.Device.AIR_VENT, MapColor.COLOR_LIGHT_GRAY);
    public static final DeferredBlock<DeviceBlock> HEATER = device(Climate.Device.HEATER, MapColor.COLOR_ORANGE);
    public static final DeferredBlock<DeviceBlock> COOLER = device(Climate.Device.COOLER, MapColor.ICE);
    public static final DeferredBlock<DeviceBlock> WATER_PUMP = device(Climate.Device.WATER_PUMP, MapColor.WATER);
    public static final DeferredBlock<DeviceBlock> DRAIN = device(Climate.Device.DRAIN, MapColor.SAND);
    public static final DeferredItem<BlockItem> EMITTER_ITEM = item(Climate.Device.EMITTER, EMITTER);
    public static final DeferredItem<BlockItem> AIR_PUMP_ITEM = item(Climate.Device.AIR_PUMP, AIR_PUMP);
    public static final DeferredItem<BlockItem> AIR_VENT_ITEM = item(Climate.Device.AIR_VENT, AIR_VENT);
    public static final DeferredItem<BlockItem> HEATER_ITEM = item(Climate.Device.HEATER, HEATER);
    public static final DeferredItem<BlockItem> COOLER_ITEM = item(Climate.Device.COOLER, COOLER);
    public static final DeferredItem<BlockItem> WATER_PUMP_ITEM = item(Climate.Device.WATER_PUMP, WATER_PUMP);
    public static final DeferredItem<BlockItem> DRAIN_ITEM = item(Climate.Device.DRAIN, DRAIN);

    private static DeferredBlock<DeviceBlock> device(Climate.Device kind, MapColor colour) {
        return Voyage.BLOCKS.register(kind.id, () -> new DeviceBlock(kind, BlockBehaviour.Properties.of().mapColor(colour).strength(3f, 1200f)
                .sound(SoundType.METAL).lightLevel(s -> 10)));
    }

    private static DeferredItem<BlockItem> item(Climate.Device kind, DeferredBlock<DeviceBlock> block) {
        return Voyage.ITEMS.register(kind.id, () -> new BlockItem(block.get(), new Item.Properties()));
    }

    /** The recipes a pilot learns when their town founds a colony. */
    static final List<ResourceLocation> RECIPES = List.of(Climate.Device.AIR_PUMP, Climate.Device.AIR_VENT, Climate.Device.HEATER, Climate.Device.COOLER,
                    Climate.Device.WATER_PUMP, Climate.Device.DRAIN)
            .stream().map(d -> ResourceLocation.fromNamespaceAndPath(Primordia.MODID, d.id)).toList();

    static void register() {
        // the blocks and items above register with Voyage's registers when this class loads
    }

    /** The planet a device at this spot is counted for, if it has joined. */
    static Optional<Climates.World> joined(ServerLevel level, BlockPos pos) {
        return Planets.entryAt(level).map(e -> Voyage.Data.get(level.getServer()).climates.get(e.getKey()))
                .filter(w -> w.devices.stream().anyMatch(d -> d.pos() == pos.asLong()));
    }

    /** A pilot stood a device: it joins the planet's if one of their town's colonies is within reach. Returns whether it did. */
    public static boolean placed(ServerPlayer p, ServerLevel level, BlockPos pos, Climate.Device kind) {
        if (joined(level, pos).isPresent()) return true;
        Optional<Outpost> here = Outposts.here(p, level).filter(o -> o.distanceSq(pos.getX(), pos.getZ()) <= (double) TerraRules.REACH * TerraRules.REACH);
        if (here.isEmpty()) {
            Notify.bar(p, Notify.Tone.DANGER, "voyage.terra.too_far", TerraRules.REACH);
            return false;
        }
        Climates.World w = Climates.world(p.server, here.get().planet());
        w.devices.add(new Climates.Stand(pos.asLong(), kind, here.get().town()));
        Voyage.Data.get(p.server).setDirty();
        level.playSound(null, pos, PrimordiaSounds.STAGE_ADVANCE.get(), SoundSource.BLOCKS, 0.6f, 1.4f);
        level.sendParticles(ParticleTypes.HAPPY_VILLAGER, pos.getX() + 0.5, pos.getY() + 1.2, pos.getZ() + 0.5, 20, 0.6, 0.6, 0.6, 0);
        report(p, w, pos);
        ColonyLessons.raising(p.server, here.get());
        return true;
    }

    static void removed(ServerLevel level, BlockPos pos) {
        joined(level, pos).ifPresent(w -> {
            w.devices.removeIf(d -> d.pos() == pos.asLong());
            Voyage.Data.get(level.getServer()).setDirty();
        });
    }

    /** What this device is doing for the planet, on one line. */
    static void report(ServerPlayer p, Climates.World w, BlockPos pos) {
        int at = 0;
        while (at < w.devices.size() && w.devices.get(at).pos() != pos.asLong()) at++;
        if (at == w.devices.size()) return;
        if (w.climate.resting() > 0) {
            Notify.bar(p, Notify.Tone.NOTE, "voyage.terra.waits", w.climate.resting());
            return;
        }
        int[] by = w.climate.push(w.devices.get(at).kind());
        if (w.climate.working(w.kinds()).contains(at))
            Notify.bar(p, Notify.Tone.NEWS, by[0] != 0 ? "voyage.terra.moves_air" : by[1] != 0 ? "voyage.terra.moves_heat" : "voyage.terra.moves_water", Climates.name(w.planet),
                    by[0] != 0 ? w.climate.air() : by[1] != 0 ? w.climate.heat() : w.climate.water(), Climate.STEP);
        else if (by[0] == 0 && by[1] == 0 && by[2] == 0) Notify.bar(p, Notify.Tone.NOTE, "voyage.terra.rests");
        else Notify.bar(p, Notify.Tone.NOTE, "voyage.terra.spare", Climate.MAX_DEVICES);
    }

    /** Whether the planet a player stands on is Living, so that its hazards are gone. */
    static boolean living(ServerPlayer p) {
        return Climates.stageAt(p.serverLevel()) == TerraRules.Stage.LIVING;
    }

    /** A climate device: stand it within reach of your colony, and the planet's air or heat moves every dawn. */
    public static class DeviceBlock extends Block {
        public static final MapCodec<DeviceBlock> CODEC = simpleCodec(p -> new DeviceBlock(Climate.Device.EMITTER, p));
        public final Climate.Device kind;

        public DeviceBlock(Climate.Device kind, Properties props) {
            super(props);
            this.kind = kind;
        }

        @Override
        protected MapCodec<? extends Block> codec() {
            return CODEC;
        }

        @Override
        public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity by, ItemStack stack) {
            if (by instanceof ServerPlayer p && level instanceof ServerLevel sl) placed(p, sl, pos, kind);
        }

        @Override
        protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState now, boolean moved) {
            if (!now.is(this) && level instanceof ServerLevel sl) removed(sl, pos);
            super.onRemove(state, level, pos, now, moved);
        }

        @Override
        protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
            if (player instanceof ServerPlayer p && level instanceof ServerLevel sl) {
                Optional<Climates.World> w = joined(sl, pos);
                if (w.isPresent()) report(p, w.get(), pos);
                else placed(p, sl, pos, kind);
            }
            return InteractionResult.sidedSuccess(level.isClientSide);
        }

        @Override
        public void animateTick(BlockState state, Level level, BlockPos pos, net.minecraft.util.RandomSource r) {
            if (r.nextInt(3) != 0) return;
            var what = kind == Climate.Device.HEATER ? ParticleTypes.SMALL_FLAME : kind == Climate.Device.COOLER ? ParticleTypes.SNOWFLAKE
                    : kind == Climate.Device.EMITTER ? ParticleTypes.HAPPY_VILLAGER : kind == Climate.Device.WATER_PUMP ? ParticleTypes.FALLING_WATER
                    : kind == Climate.Device.DRAIN ? ParticleTypes.DRIPPING_WATER : ParticleTypes.CLOUD;
            level.addParticle(what, pos.getX() + r.nextDouble(), pos.getY() + 1.1, pos.getZ() + r.nextDouble(), 0, kind == Climate.Device.AIR_VENT ? 0.12 : 0.04, 0);
        }

        @Override
        public void appendHoverText(ItemStack stack, Item.TooltipContext ctx, List<net.minecraft.network.chat.Component> lines, net.minecraft.world.item.TooltipFlag flag) {
            lines.add(Notify.text("voyage.terra.tip." + kind.id).withStyle(net.minecraft.ChatFormatting.GRAY));
        }
    }
}
