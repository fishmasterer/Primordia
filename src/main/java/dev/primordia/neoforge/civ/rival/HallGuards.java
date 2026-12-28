package dev.primordia.neoforge.civ.rival;

import dev.primordia.core.civ.CivTuning;
import dev.primordia.core.civ.GreatHall;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.rival.HallGate;
import dev.primordia.core.civ.rival.HallGate.Access;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.money.MoneyRules;
import dev.primordia.neoforge.civ.war.TownSides;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.money.Money;
import dev.primordia.neoforge.network.CityTalkPayload;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * The guards at the door of a great hall let in whom {@link HallGate} says. Whoever is inside without leave is put back on the
 * doorstep. They mind nobody in a siege, nor where a town holds the place, as there is no court then.
 */
final class HallGuards {
    private HallGuards() {}

    static final String BRIBE = "court:bribe", SNEAK = "court:sneak";
    /** On a player, kept through death: until which day they may go in, by place, and the day they last tried to slip in anywhere. */
    private static final String LEAVE = "PrimordiaHallLeave", TRIED = "PrimordiaHallTried";

    static void register() {
        WorldClock.every(10, HallGuards::watch);
    }

    private static Access access(ServerPlayer p, RivalCity c) {
        Optional<Town> t = RivalCities.townOf(p.server, p.getUUID());
        return HallGate.access(t.isPresent(), t.filter(x -> war(p.server, c, x)).isPresent(), t.map(x -> RivalCities.relation(p.server, side(p.server, c), x)).orElse(0));
    }

    /** Whose word counts at a door: a castle's is its lord's city. */
    private static RivalCity side(MinecraftServer server, RivalCity c) {
        return RivalCityData.get(server).get(Civilizations.lordly(server, c.id())).orElse(c);
    }

    private static boolean war(MinecraftServer server, RivalCity c, Town t) {
        return TownSides.enabled() && TownSides.war(server, side(server, c), t).isPresent();
    }

    static boolean mayEnter(ServerPlayer p, RivalCity c) {
        return access(p, c) == Access.FREE || HallGate.holds(kept(p).getCompound(LEAVE).getLong(c.id().toString()), WorldClock.day(p.server) + 1);
    }

    private static CompoundTag kept(ServerPlayer p) {
        return p.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG);
    }

    private static void give(ServerPlayer p, UUID place, int days) {
        CompoundTag kept = kept(p), leave = kept.getCompound(LEAVE);
        long today = WorldClock.day(p.server) + 1; // 0 is none
        for (String k : List.copyOf(leave.getAllKeys())) if (!HallGate.holds(leave.getLong(k), today)) leave.remove(k);
        leave.putLong(place.toString(), today + days - 1);
        kept.put(LEAVE, leave);
        p.getPersistentData().put(Player.PERSISTED_NBT_TAG, kept);
    }

    // ---- the door --------------------------------------------------------------------------------------------------------

    private static void watch(MinecraftServer server) {
        if (!RivalCities.enabled() || server.getPlayerCount() == 0) return;
        for (RivalCity c : RivalCityData.get(server).places()) {
            if (!c.placed()) continue;
            RivalCities.level(server, c.dim()).filter(l -> !l.players().isEmpty()).ifPresent(l -> watch(l, c));
        }
    }

    static void watch(ServerLevel level, RivalCity c) {
        int reach = RivalCityData.get(level.getServer()).half(c);
        AABB in = null;
        for (ServerPlayer p : level.players()) {
            if (p.isSpectator() || p.gameMode.isCreative() || Math.abs(p.getX() - c.x()) > reach || Math.abs(p.getZ() - c.z()) > reach) continue;
            if (in == null) {
                Optional<GreatHall.Place> hall = HallCourt.place(level.getServer(), c);
                if (hall.isEmpty() || !HallCourt.guarded(level.getServer(), c)) return;
                in = AABB.encapsulatingFullBlocks(HallCourt.at(c, hall.get(), GreatHall.IN_FROM), HallCourt.at(c, hall.get(), GreatHall.IN_TO));
            }
            if (in.contains(p.position()) && !mayEnter(p, c)) out(p, c);
        }
    }

    /** Back before the door. */
    private static void out(ServerPlayer p, RivalCity c) {
        put(p, c, GreatHall.DOORSTEP, GreatHall.DOOR);
        Notify.bar(p, Notify.Tone.NOTE, access(p, c) == Access.SHUT ? "civ.court.stopped.shut" : "civ.court.stopped");
    }

    private static void put(ServerPlayer p, RivalCity c, GreatHall.Spot spot, GreatHall.Spot looks) {
        GreatHall.Place hall = HallCourt.place(p.server, c).orElse(null);
        if (hall == null) return;
        BlockPos at = HallCourt.at(c, hall, spot), to = HallCourt.at(c, hall, looks);
        p.stopRiding();
        float yaw = (float) Math.toDegrees(Math.atan2(at.getX() - to.getX(), to.getZ() - at.getZ()));
        p.teleportTo(p.serverLevel(), at.getX() + 0.5, at.getY(), at.getZ() + 0.5, yaw, 0);
    }

    // ---- the talk --------------------------------------------------------------------------------------------------------

    /** What a guard says to somebody: who may go in, and how else. */
    static Component said(ServerPlayer p, RivalCity c) {
        if (mayEnter(p, c)) return Notify.text("civ.court.said.guard");
        return Notify.text(access(p, c) == Access.SHUT ? "civ.court.said.guard.shut" : "civ.court.said.guard.bribe");
    }

    static void offers(ServerPlayer p, RivalCity c, List<CityTalkPayload.Action> acts) {
        if (mayEnter(p, c)) return;
        if (access(p, c) == Access.BRIBE) {
            int price = price(c);
            acts.add(CityFolk.action(BRIBE, Notify.text("civ.court.bribe", Money.text(price)), Notify.text("civ.court.bribe.does", HallGate.BRIBED),
                    Money.balance(p) < price ? Optional.of(Notify.text("civ.court.bribe.poor", Money.text(Money.balance(p)))) : Optional.empty()));
        } else acts.add(CityFolk.action(SNEAK, Notify.text("civ.court.sneak"), Notify.text("civ.court.sneak.does", (int) Math.round(chance(p, c) * 100)),
                tried(p) ? Optional.of(Notify.text("civ.court.sneak.tried")) : Optional.empty()));
    }

    private static int price(RivalCity c) {
        return CivTuning.money(HallGate.bribe(c.level()));
    }

    private static double chance(ServerPlayer p, RivalCity c) {
        return HallGate.unseen(p.level().isNight(), RivalCities.townOf(p.server, p.getUUID()).filter(t -> war(p.server, c, t)).isPresent());
    }

    private static boolean tried(ServerPlayer p) {
        return kept(p).getLong(TRIED) == WorldClock.day(p.server) + 1;
    }

    /** What comes of paying a guard or slipping by, or nothing if this is neither or can't be done now. */
    static Optional<Component> act(ServerPlayer p, RivalCity c, String action, double luck) {
        if (mayEnter(p, c)) return Optional.empty();
        Access a = access(p, c);
        if (action.equals(BRIBE) && a == Access.BRIBE) {
            if (!Money.pay(p, price(c), MoneyRules.BRIBE)) return Optional.empty();
            give(p, c.id(), HallGate.BRIBED);
            return Optional.of(Notify.text("civ.court.bribe.said"));
        }
        if (!action.equals(SNEAK) || a != Access.SHUT || tried(p)) return Optional.empty();
        CompoundTag kept = kept(p);
        kept.putLong(TRIED, WorldClock.day(p.server) + 1);
        p.getPersistentData().put(Player.PERSISTED_NBT_TAG, kept);
        if (luck >= chance(p, c)) return Optional.of(Notify.text("civ.court.sneak.caught"));
        give(p, c.id(), HallGate.UNSEEN);
        put(p, c, GreatHall.DOOR, GreatHall.SEAT);
        return Optional.of(Notify.text("civ.court.sneak.in"));
    }
}
