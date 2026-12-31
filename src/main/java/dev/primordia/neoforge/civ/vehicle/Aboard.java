package dev.primordia.neoforge.civ.vehicle;

import dev.primordia.core.civ.vehicle.Comfort;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.PrimordiaConfig;
import dev.primordia.neoforge.util.Notify;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.CraftingMenu;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.CanContinueSleepingEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** What riders can do aboard a vehicle with the parts for it (docs/vehicles.md, "Comfort"): sleep, cook and craft; and what a closed cabin keeps off them. */
public final class Aboard {
    private Aboard() {}

    /** What a rider asks for. */
    public enum Ask {
        SLEEP(Comfort.BUNK), COOK(Comfort.GALLEY), CRAFT(Comfort.GALLEY);

        public final Comfort by;

        Ask(Comfort by) {
            this.by = by;
        }
    }

    /** Client to server: a rider wants to sleep, cook or craft where they sit. The server checks everything. */
    public record Asked(int what) implements CustomPacketPayload {
        public static final Type<Asked> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "vehicle_aboard"));
        public static final StreamCodec<ByteBuf, Asked> STREAM_CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Asked::what, Asked::new);

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }

        static void handle(Asked msg, IPayloadContext ctx) {
            ctx.enqueueWork(() -> {
                if (ctx.player() instanceof ServerPlayer p && msg.what() >= 0 && msg.what() < Ask.values().length) ask(p, Ask.values()[msg.what()]);
            });
        }
    }

    public static void ask(ServerPlayer p, Ask what) {
        if (!(p.getVehicle() instanceof VehicleEntity v) || !v.comforts().contains(what.by) || !p.isAlive() || p.isSleeping() || v.trial() || v.refitting() || v.knockedOut()) return;
        switch (what) {
            case SLEEP -> sleep(p, v);
            case COOK -> v.galley().open(p, v);
            case CRAFT -> p.openMenu(new SimpleMenuProvider((id, inv, who) -> new CraftingMenu(id, inv, ContainerLevelAccess.create(p.level(), p.blockPosition())) {
                @Override
                public boolean stillValid(Player x) {
                    return v.isAlive() && x.getVehicle() == v;
                }
            }, Component.translatable("container.crafting")));
        }
    }

    // ---- the bunk ---------------------------------------------------------------------------------------------------

    /**
     * Sleeping aboard. The rider stays a rider, so the vehicle can go on under way, and where they come back to if they die stays as it was.
     * Beds' own rules are kept: by night or in a thunderstorm, with no monster near.
     */
    private static void sleep(ServerPlayer p, VehicleEntity v) {
        ServerLevel level = p.serverLevel();
        if (!PrimordiaConfig.get(PrimordiaConfig.VEHICLE_BUNKS)) {
            Notify.bar(p, Notify.Tone.DANGER, "civ.aboard.off");
            return;
        }
        if (v.berth(p) == null) {
            Notify.bar(p, Notify.Tone.HINT, "civ.aboard.full");
            return;
        }
        // A sleeper just up is still waking, and would count as one who has slept long.
        if (p.getSleepTimer() > 0 || !dev.primordia.neoforge.entity.NestBlock.mayRest(p, p.blockPosition())) return;
        p.resetStat(Stats.CUSTOM.get(Stats.TIME_SINCE_REST));
        p.setPose(Pose.SLEEPING);
        p.setSleepingPos(p.blockPosition());
        p.awardStat(Stats.SLEEP_IN_BED);
        if (!level.canSleepThroughNights()) p.displayClientMessage(Component.translatable("sleep.not_possible"), true);
        level.updateSleepingPlayerList();
    }

    /** The game asks each tick whether a sleeper still has a bed. A bunk is one, while they ride. */
    static void sleepsOn(CanContinueSleepingEvent e) {
        if (e.getProblem() == Player.BedSleepingProblem.NOT_POSSIBLE_HERE && e.getEntity() instanceof Player p && p.getVehicle() instanceof VehicleEntity v
                && v.comforts().contains(Comfort.BUNK) && !v.knockedOut()) e.setContinueSleeping(true);
    }

    // ---- the cabin --------------------------------------------------------------------------------------------------

    /** Whether a closed cabin takes this hit for its rider: anything a mob does with its body or throws, but not what blows up or goes through armour. */
    static boolean shuts(VehicleEntity v, Entity rider, DamageSource by) {
        var at = v.place(rider);
        return at != null && at.closed() && !v.knockedOut() && !dev.primordia.neoforge.civ.war.Machines.strikes(v, by.getEntity()) && !(rider instanceof LivingEntity l && l.isSleeping()) && by.getEntity() instanceof Mob
                && !by.is(DamageTypeTags.IS_EXPLOSION) && !by.is(DamageTypeTags.BYPASSES_ARMOR);
    }

    /** The cabin itself is struck instead. */
    static void struck(LivingIncomingDamageEvent e) {
        if (!(e.getEntity().getVehicle() instanceof VehicleEntity v) || !shuts(v, e.getEntity(), e.getSource())) return;
        e.setCanceled(true);
        if (!v.level().isClientSide) v.hurt(e.getSource(), e.getAmount());
    }
}
