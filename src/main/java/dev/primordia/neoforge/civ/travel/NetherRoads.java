package dev.primordia.neoforge.civ.travel;

import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.rival.RobberyRules;
import dev.primordia.core.civ.rival.TradeRoute;
import dev.primordia.core.claim.Claimant;
import dev.primordia.neoforge.civ.TownChests;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.civ.rival.RivalCityData;
import dev.primordia.neoforge.civ.rival.TradeRoutes;
import dev.primordia.neoforge.claim.Claims;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityTravelToDimensionEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Nether roads (Nether integration design, step 4). A town member who goes through a portal on the town's land and
 * comes out of the Nether within {@link TradeRoute#NETHER_PORTAL_REACH} blocks of a trade city's land (or the other
 * way round) teaches that open route the Nether way, by the same rule that teaches a cart its road. From then on the
 * route is measured in Nether blocks, one eighth of the surface, so a Waystation in the Nether guards eight times
 * as much of it, and an unguarded stretch is robbed one grade worse ({@link RobberyRules#chance(TradeRoute.Grade, boolean)}).
 * No cart crosses a portal: crews settle routes at dawn without moving vehicles.
 */
public final class NetherRoads {
    private NetherRoads() {}

    /** Where each player last stepped into the Nether from the Overworld, until they come back out. */
    private static final Map<UUID, BlockPos> wentIn = new HashMap<>();

    public static void register() {
        NeoForge.EVENT_BUS.addListener((EntityTravelToDimensionEvent e) -> {
            if (e.getEntity() instanceof ServerPlayer p && p.level().dimension() == Level.OVERWORLD && e.getDimension() == Level.NETHER)
                wentIn.put(p.getUUID(), p.blockPosition());
        });
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerChangedDimensionEvent e) -> {
            if (e.getEntity() instanceof ServerPlayer p && e.getFrom() == Level.NETHER && e.getTo() == Level.OVERWORLD) {
                BlockPos from = wentIn.remove(p.getUUID());
                if (from != null) travelled(p, from, p.blockPosition());
            }
        });
        NeoForge.EVENT_BUS.addListener((ServerStoppingEvent e) -> wentIn.clear());
    }

    /**
     * A member went into the Nether at {@code from} and came out at {@code to}, both in the Overworld. Every open route
     * of their town with one end on the town's land and the other near the city's land becomes a Nether road.
     * Returns how many became one.
     */
    public static int travelled(ServerPlayer p, BlockPos from, BlockPos to) {
        MinecraftServer server = p.server;
        Optional<Town> t = RivalCities.townOf(server, p.getUUID());
        ServerLevel over = server.overworld();
        if (t.isEmpty() || !t.get().hall().dim().equals(Level.OVERWORLD.location().toString())) return 0;
        boolean fromHome = onTownLand(server, over, t.get(), from), toHome = onTownLand(server, over, t.get(), to);
        if (!fromHome && !toHome) return 0;
        int made = 0;
        RivalCityData cities = RivalCityData.get(server);
        for (UUID id : cities.atlas(t.get().id())) {
            Optional<RivalCity> c = cities.get(id);
            if (c.isEmpty() || !c.get().dim().equals(t.get().hall().dim()) || !TradeRoutes.isOpen(server, id, t.get().id())) continue;
            boolean linked = fromHome && nearCity(server, over, c.get(), to) || toHome && nearCity(server, over, c.get(), from);
            if (!linked || !TradeRoutes.makeNether(server, id, t.get().id())) continue;
            made++;
            p.sendSystemMessage(Component.literal("The road to " + c.get().name() + " now runs through the Nether: "
                    + Math.round(Waystations.length(t.get(), c.get()) / RobberyRules.NETHER_SCALE) + " Nether blocks instead of "
                    + Math.round(Waystations.length(t.get(), c.get())) + ". A Waystation in the Nether guards " + RobberyRules.REACH
                    + " Nether blocks each way, but an unguarded Nether road is robbed more often.").withStyle(ChatFormatting.GOLD));
        }
        return made;
    }

    static boolean onTownLand(MinecraftServer server, Level level, Town t, BlockPos pos) {
        return TownChests.townAt(server, level, pos).filter(x -> x.id().equals(t.id())).isPresent();
    }

    /** Whether {@code pos} is on the city's land or within {@link TradeRoute#NETHER_PORTAL_REACH} blocks of it. */
    static boolean nearCity(MinecraftServer server, Level level, RivalCity c, BlockPos pos) {
        Claimant city = new Claimant(Claimant.CITY, c.id());
        int r = TradeRoute.NETHER_PORTAL_REACH;
        for (int dx = -r; dx <= r; dx += 16)
            for (int dz = -r; dz <= r; dz += 16) {
                if (dx * dx + dz * dz > r * r) continue;
                if (Claims.ownerAt(server, level.dimension(), pos.offset(dx, 0, dz)).filter(city::equals).isPresent()) return true;
            }
        return false;
    }
}
