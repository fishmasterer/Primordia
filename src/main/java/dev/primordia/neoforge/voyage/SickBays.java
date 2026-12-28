package dev.primordia.neoforge.voyage;

import dev.primordia.core.voyage.ship.AddOn;
import dev.primordia.core.voyage.ship.CrewWork;
import dev.primordia.core.voyage.ship.RoomKind;
import dev.primordia.core.voyage.ship.SickBay;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.neoforge.common.EffectCures;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * The Sick bay ({@link SickBay}): whoever is aboard a ship with a working one mends out of a fight. Players in its rooms
 * are tended from {@link Interiors}, with the creatures in those rooms; players in its seats are tended here. Nothing is
 * saved: when someone was last hurt and last mended is memory, and a restart only means a few more seconds' wait.
 */
public final class SickBays {
    private SickBays() {}

    /** When each living thing in a ship was last hurt, in game ticks. Memory only, and only for those in a ship. */
    private static final ServerScoped<Map<UUID, Long>> hurt = ServerScoped.of(HashMap::new); // memory-only
    /** When each was last mended here. */
    private static final ServerScoped<Map<UUID, Long>> mended = ServerScoped.of(HashMap::new); // memory-only
    /** The second each plot's creatures were last tended in. */
    private static final ServerScoped<Map<Integer, Long>> plots = ServerScoped.of(HashMap::new); // memory-only

    static void register() {
        WorldClock.everyPlayer(20, SickBays::seated);
        NeoForge.EVENT_BUS.addListener((LivingDamageEvent.Post e) -> {
            LivingEntity who = e.getEntity();
            if (who.level().isClientSide()) return;
            if (who.getVehicle() instanceof ShipEntity || Interiors.is(who.level())) hurt.get().put(who.getUUID(), who.level().getGameTime());
        });
    }

    /** A player in one of a ship's seats. */
    private static void seated(ServerPlayer p) {
        if (p.getVehicle() instanceof ShipEntity s && s.stats().has(RoomKind.SICK_BAY)) tend(s, p);
    }

    /** Whether a player's fainted creatures get well faster: the ship they have out has a Sick bay that works, and isn't crippled. */
    public static boolean cares(MinecraftServer server, UUID owner) {
        return Voyage.Data.get(server).ship(owner).filter(r -> !r.crippled() && r.stats().has(RoomKind.SICK_BAY)).isPresent();
    }

    /** Whether that Sick bay has a Tide Cradle, asked once it is known to care. */
    public static boolean cradles(MinecraftServer server, UUID owner) {
        return Voyage.Data.get(server).ship(owner).filter(r -> AddOns.has(server, r, AddOn.TIDE_CRADLE)).isPresent();
    }

    /** Mends one aboard this ship, if the rule says so now. */
    static void tend(ShipEntity ship, LivingEntity who) {
        long now = who.level().getGameTime();
        int unhurt = seconds(now, hurt.get().get(who.getUUID())), since = seconds(now, mended.get().get(who.getUUID()));
        boolean quiet = (ship.tickCount - ship.lastHit) / 20 >= SickBay.QUIET_SECONDS;
        // Poison hurts, so this can't wait until they have gone unhurt.
        if (quiet && AddOns.has(ship, AddOn.HERB_CABINET)) who.getActiveEffects().stream().filter(e -> e.getEffect().value().getCategory() == MobEffectCategory.HARMFUL && e.getCures().contains(EffectCures.MILK))
                .findFirst().ifPresent(e -> who.removeEffect(e.getEffect()));
        if (!SickBay.mends(who.getHealth(), who.getMaxHealth(), unhurt, (ship.tickCount - ship.lastHit) / 20, since)) return;
        who.heal(SickBay.HEAL * (AddOns.has(ship, AddOn.HEALING_LAMP) ? 2 : 1) * CrewWork.heals(Berths.pips(ship, CrewWork.Job.MEDIC)));
        mended.get().put(who.getUUID(), now);
    }

    private static int seconds(long now, Long then) {
        return then == null ? Integer.MAX_VALUE : (int) Math.min(Integer.MAX_VALUE, Math.max(0, now - then) / 20);
    }

    /** Whether this is the first call this second for the plot. */
    static boolean firstThisSecond(MinecraftServer server, int plot) {
        long second = server.overworld().getGameTime() / 20;
        Long was = plots.get().put(plot, second);
        return was == null || was != second;
    }

    // ---- for tests --------------------------------------------------------------------------------------------

    public static void forTestsForget(LivingEntity who) {
        hurt.get().remove(who.getUUID());
        mended.get().remove(who.getUUID());
    }

    public static void forTestsTend(ShipEntity ship, LivingEntity who) {
        tend(ship, who);
    }

    public static void forTestsHurtNow(LivingEntity who) {
        hurt.get().put(who.getUUID(), who.level().getGameTime());
    }
}
