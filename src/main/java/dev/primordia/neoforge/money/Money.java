package dev.primordia.neoforge.money;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import dev.primordia.api.event.MoneyEvent;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.TownRoles;
import dev.primordia.core.money.Bank;
import dev.primordia.core.money.MoneyRules;
import dev.primordia.core.money.TownFund;
import dev.primordia.core.stage.Stage;
import dev.primordia.neoforge.PrimordiaConfig;
import dev.primordia.neoforge.civ.Roles;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.network.Net;
import dev.primordia.neoforge.stage.Stages;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.voyage.Empires;
import dev.primordia.neoforge.voyage.Voyage;
import net.minecraft.commands.Commands;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Items;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * The one door for money on the server: every price is paid and every payment made here, from the numbers saved in
 * {@link MoneyData}. No other code keeps a balance or takes an item as money. Rules: {@link Bank}, {@link MoneyRules}.
 *
 * <p>Its name is a placeholder and stands in the lang file once, as {@code primordia.ui.money.name}: messages take an
 * amount made by {@link #text}, and screen text says {@code [money]}.
 */
public final class Money {
    private Money() {}

    public static void register(IEventBus modBus) {
        modBus.addListener(Money::payloads);
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedInEvent e) -> {
            if (e.getEntity() instanceof ServerPlayer p) loggedIn(p);
        });
        NeoForge.EVENT_BUS.addListener(Money::commands);
    }

    private static void payloads(net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent e) {
        var r = e.registrar("1");
        r.playToClient(MoneyPayloads.Balance.TYPE, MoneyPayloads.Balance.STREAM_CODEC,
                (msg, ctx) -> ctx.enqueueWork(() -> dev.primordia.neoforge.client.MoneyClient.balance(msg)));
        r.playToClient(MoneyPayloads.Show.TYPE, MoneyPayloads.Show.STREAM_CODEC,
                (msg, ctx) -> ctx.enqueueWork(() -> dev.primordia.neoforge.client.MoneyClient.show(msg)));
        r.playToServer(MoneyPayloads.Act.TYPE, MoneyPayloads.Act.STREAM_CODEC,
                (msg, ctx) -> ctx.enqueueWork(() -> { if (ctx.player() instanceof ServerPlayer p) act(p, msg.act(), msg.to(), msg.n()); }));
    }

    /** An amount's digits with its thousands apart, as the screens write it. */
    public static String number(int n) {
        return String.format(java.util.Locale.ROOT, "%,d", n);
    }

    /** An amount in words, for a message. */
    public static MutableComponent text(int n) {
        return Component.translatable("primordia.ui.money.amount", number(n), Component.translatable("primordia.ui.money.name"));
    }

    // ---- a player's purse --------------------------------------------------------------------------------------

    private static Bank bank(MinecraftServer server) {
        return MoneyData.get(server).get();
    }

    public static int balance(ServerPlayer p) {
        return balance(p.server, p.getUUID());
    }

    public static int balance(MinecraftServer server, UUID player) {
        return bank(server).purse(player).balance();
    }

    /** A player earns money. */
    public static void earn(ServerPlayer p, int n, String reason) {
        if (n > 0) settle(p.server, bank(p.server).earn(p.getUUID(), n), reason, p.getUUID(), null);
    }

    /** A player pays a price, or nothing happens and it is false. */
    public static boolean pay(ServerPlayer p, int price, String reason) {
        return settle(p.server, bank(p.server).pay(p.getUUID(), price), reason, p.getUUID(), null);
    }

    /** The same for a player who may be away. */
    public static void earn(MinecraftServer server, UUID player, int n, String reason) {
        if (n > 0) settle(server, bank(server).earn(player, n), reason, player, null);
    }

    public static boolean pay(MinecraftServer server, UUID player, int price, String reason) {
        return settle(server, bank(server).pay(player, price), reason, player, null);
    }

    // ---- a town's fund -----------------------------------------------------------------------------------------

    public static int fund(MinecraftServer server, UUID town) {
        return bank(server).fund(town).balance();
    }

    public static List<TownFund.Move> fundLog(MinecraftServer server, UUID town) {
        return bank(server).fund(town).log();
    }

    /** Money comes to a town that nobody brought, such as a route's sale. */
    public static void earnFund(MinecraftServer server, UUID town, int n, String reason) {
        if (n > 0) settle(server, bank(server).earnFund(town, WorldClock.day(server), "", n, reason), reason, null, town);
    }

    /** The town pays for something by itself, such as a day's upkeep. False, and nothing paid, if its fund holds too little. */
    public static boolean charge(MinecraftServer server, UUID town, int n, String reason) {
        return n <= 0 || settle(server, bank(server).charge(town, WorldClock.day(server), "", n, reason), reason, null, town);
    }

    /** The rank a player acts with where the town's money is concerned: its Treasurer spends the fund as a steward does. */
    private static TownRoles.Rank rank(ServerPlayer p, UUID town) {
        return TownSavedData.get(p.server).get(town).filter(t -> RivalCities.members(p.server, t).contains(p.getUUID())).map(t -> {
            TownRoles.Rank r = Roles.acting(p.server, t, p.getUUID());
            return r == TownRoles.Rank.CITIZEN && Roles.may(p.server, t, p.getUUID(), TownRoles.Act.FUND) ? TownRoles.Rank.STEWARD : r;
        }).orElse(TownRoles.Rank.CITIZEN);
    }

    /** Who would pay for something this member buys for their town, or empty if neither the fund nor they can. */
    public static Optional<Bank.Payer> payer(ServerPlayer p, UUID town, int price) {
        return bank(p.server).payer(p.getUUID(), rank(p, town), town, price);
    }

    /** Whether a player may spend a town's fund. */
    public static boolean spends(ServerPlayer p, UUID town) {
        return TownRoles.may(rank(p, town), TownRoles.Act.FUND);
    }

    /** The highest price this member could meet for their town, from its fund or their own purse. */
    public static int reach(ServerPlayer p, UUID town) {
        return bank(p.server).reach(p.getUUID(), rank(p, town), town);
    }

    /** A member buys something for their town, from its fund if they may and it can, else from their purse. False if neither can pay. */
    public static boolean payForTown(ServerPlayer p, UUID town, int price, String reason) {
        boolean byFund = payer(p, town, price).equals(Optional.of(Bank.Payer.FUND));
        if (!settle(p.server, bank(p.server).payForTown(p.getUUID(), p.getGameProfile().getName(), rank(p, town), town, WorldClock.day(p.server), price, reason),
                reason, p.getUUID(), town)) return false;
        Notify.bar(p, Notify.Tone.NEWS, byFund ? "money.by_fund" : "money.by_purse", text(price));
        return true;
    }

    // ---- moves a player makes on the purse screen --------------------------------------------------------------

    /** Does what the purse screen asked, and sends it again. */
    private static void act(ServerPlayer p, String act, UUID to, int n) {
        switch (act) {
            case "pay" -> give(p, p.server.getPlayerList().getPlayer(to), n);
            case "fund" -> payIn(p, n);
            case "payout" -> payOut(p, p.server.getPlayerList().getPlayer(to), n);
            case "emeralds" -> change(p, n, true);
            default -> {}
        }
        Net.send(p, new MoneyPayloads.Show(screen(p), act.equals("open")));
    }

    /** Whether a player is near enough to be paid. */
    private static boolean near(ServerPlayer p, ServerPlayer to) {
        return to != p && to.isAlive() && !to.isSpectator() && to.level() == p.level() && to.distanceToSqr(p) <= MoneyRules.PAY_RANGE * MoneyRules.PAY_RANGE;
    }

    /** One player pays another who is online and near. */
    public static boolean give(ServerPlayer p, ServerPlayer to, int n) {
        if (n <= 0) return false;
        if (to == null || !near(p, to)) return refuse(p, "money.too_far", MoneyRules.PAY_RANGE);
        if (balance(p) < n) return refuse(p, "money.short", text(balance(p)));
        if (!settle(p.server, bank(p.server).give(p.getUUID(), to.getUUID(), n), MoneyRules.PAID, p.getUUID(), null, to.getUUID()))
            return refuse(p, "money.full", to.getGameProfile().getName());
        Notify.news(p, Notify.Tone.NEWS, "money.paid", to.getGameProfile().getName(), text(n));
        Notify.news(to, Notify.Tone.NEWS, "money.received", p.getGameProfile().getName(), text(n));
        return true;
    }

    /** A member pays into their town's fund. */
    public static boolean payIn(ServerPlayer p, int n) {
        Town t = Voyage.town(p).orElse(null);
        if (t == null || n <= 0) return false;
        if (balance(p) < n) return refuse(p, "money.short", text(balance(p)));
        if (!settle(p.server, bank(p.server).payIn(p.getUUID(), p.getGameProfile().getName(), t.id(), WorldClock.day(p.server), n), MoneyRules.FUND, p.getUUID(), t.id()))
            return refuse(p, "money.full", t.name());
        Notify.bar(p, Notify.Tone.NEWS, "money.fund_in", text(n), t.name());
        return true;
    }

    /** Whether a player may pay money out of a town's fund. */
    public static boolean paysOut(ServerPlayer p, UUID town) {
        return TownRoles.may(rank(p, town), TownRoles.Act.LEAD);
    }

    /** A town's leader pays a member who is online from its fund, themselves included. */
    public static boolean payOut(ServerPlayer p, ServerPlayer to, int n) {
        Town t = Voyage.town(p).orElse(null);
        if (t == null || to == null || n <= 0 || !paysOut(p, t.id()) || !RivalCities.members(p.server, t).contains(to.getUUID())) return false;
        // What a war may cost must not be put away first.
        if (dev.primordia.neoforge.civ.war.TownWars.wars(p.server).stream().anyMatch(w -> w.attacker().equals(t.id()) || w.defender().equals(t.id()))) return refuse(p, "money.at_war", t.name());
        String who = p.getGameProfile().getName(), whom = to.getGameProfile().getName();
        if (fund(p.server, t.id()) < n) return refuse(p, "money.fund_short", t.name(), text(fund(p.server, t.id())));
        if (!settle(p.server, bank(p.server).payOut(t.id(), rank(p, t.id()), who, to.getUUID(), whom, WorldClock.day(p.server), n), MoneyRules.PAID_OUT, to.getUUID(), t.id()))
            return refuse(p, "money.full", whom);
        Notify.news(p, Notify.Tone.NEWS, "money.fund_out", text(n), t.name(), whom);
        if (to != p) Notify.news(to, Notify.Tone.NEWS, "money.received", t.name(), text(n));
        return true;
    }

    /**
     * A player at a Trade Post or a market keeper changes emeralds they carry, for {@link MoneyRules#EMERALD} each, up to the day's limit. There is no way back.
     *
     * @param reach whether they must stand by a post that trades with them (off at a market keeper, who has checked, and for tests)
     */
    public static boolean change(ServerPlayer p, int n, boolean reach) {
        if (reach && !Empires.atPost(p)) return refuse(p, "money.no_post");
        int left = changeable(p), held = p.getInventory().countItem(Items.EMERALD);
        if (left <= 0) return refuse(p, "money.day_done");
        int k = Math.min(n, Math.min(left, held));
        // What is credited is what was really taken, so the two can never differ.
        int taken = k <= 0 ? 0 : p.getInventory().clearOrCountMatchingItems(s -> s.is(Items.EMERALD), k, p.inventoryMenu.getCraftSlots());
        if (taken <= 0) return refuse(p, "money.no_emeralds");
        settle(p.server, bank(p.server).change(p.getUUID(), WorldClock.playedDay(p.server), limit(), taken), MoneyRules.EMERALDS, p.getUUID(), null);
        Notify.bar(p, Notify.Tone.NEWS, "money.changed", taken, text(taken * MoneyRules.EMERALD));
        return true;
    }

    private static int limit() {
        return PrimordiaConfig.EMERALDS_A_DAY.get();
    }

    /** Emeralds a player may still change today. */
    public static int changeable(ServerPlayer p) {
        return bank(p.server).changeable(p.getUUID(), WorldClock.playedDay(p.server), limit());
    }

    private static boolean refuse(ServerPlayer p, String key, Object... args) {
        Notify.bar(p, Notify.Tone.NOTE, key, args);
        return false;
    }

    /** What the purse screen shows: the purse, who is near, the emeralds that can be changed, and the town's fund with its moves. */
    public static CompoundTag screen(ServerPlayer p) {
        CompoundTag t = new CompoundTag();
        t.putInt("Balance", balance(p));
        t.putBoolean("Post", Empires.atPost(p));
        t.putInt("Emeralds", p.getInventory().countItem(Items.EMERALD));
        t.putInt("Left", changeable(p));
        ListTag near = new ListTag();
        for (ServerPlayer o : p.serverLevel().players()) {
            if (!near(p, o)) continue;
            near.add(named(o));
        }
        t.put("Near", near);
        Voyage.town(p).ifPresent(town -> {
            t.putString("Town", town.name());
            t.putInt("Fund", fund(p.server, town.id()));
            t.putBoolean("Spends", spends(p, town.id()));
            t.putBoolean("PaysOut", paysOut(p, town.id()));
            ListTag members = new ListTag();
            members.add(named(p));
            for (UUID id : RivalCities.members(p.server, town)) {
                ServerPlayer o = p.server.getPlayerList().getPlayer(id);
                if (o != null && o != p) members.add(named(o));
            }
            t.put("Members", members);
            ListTag log = new ListTag();
            List<TownFund.Move> moves = fundLog(p.server, town.id());
            for (int i = moves.size() - 1; i >= 0; i--) {
                CompoundTag c = new CompoundTag();
                c.putLong("Day", moves.get(i).day());
                c.putString("Who", moves.get(i).who());
                c.putInt("Amount", moves.get(i).amount());
                c.putString("Reason", moves.get(i).reason());
                c.putString("To", moves.get(i).to());
                log.add(c);
            }
            t.put("Log", log);
        });
        return t;
    }

    private static CompoundTag named(ServerPlayer p) {
        CompoundTag c = new CompoundTag();
        c.putUUID("Id", p.getUUID());
        c.putString("Name", p.getGameProfile().getName());
        return c;
    }

    // ---- one move ----------------------------------------------------------------------------------------------

    private static boolean settle(MinecraftServer server, Optional<Bank> next, String reason, UUID player, UUID town, UUID... others) {
        next.ifPresent(b -> settle(server, b, reason, player, town, others));
        return next.isPresent();
    }

    /** Saves the bank as it is after a move, then tells the events and the players whose purse or fund changed. */
    private static void settle(MinecraftServer server, Bank next, String reason, UUID player, UUID town, UUID... others) {
        Bank was = bank(server);
        MoneyData.get(server).update(b -> next);
        if (player != null) moved(server, was, next, player, reason);
        for (UUID o : others) moved(server, was, next, o, reason);
        if (town == null) return;
        int by = next.fund(town).balance() - was.fund(town).balance();
        if (by != 0) NeoForge.EVENT_BUS.post(MoneyEvent.ofTown(server, town, by, reason, next.fund(town).balance()));
    }

    private static void moved(MinecraftServer server, Bank was, Bank next, UUID player, String reason) {
        int now = next.purse(player).balance(), by = now - was.purse(player).balance();
        if (by == 0) return;
        ServerPlayer p = server.getPlayerList().getPlayer(player);
        if (p != null) Net.send(p, new MoneyPayloads.Balance(now, by));
        NeoForge.EVENT_BUS.post(MoneyEvent.ofPlayer(server, player, by, reason, now));
    }

    // ---- joining, starting over, debug -------------------------------------------------------------------------

    /**
     * Sends the balance. The first time a player who is already in Civilization or Voyage joins with this version, they are told that
     * prices are no longer in emeralds; anyone else never knew them, and is marked as told.
     */
    public static boolean loggedIn(ServerPlayer p) {
        Net.send(p, new MoneyPayloads.Balance(balance(p), 0));
        if (bank(p.server).told().contains(p.getUUID())) return false;
        MoneyData.get(p.server).update(b -> b.tell(p.getUUID()));
        if (!Stage.VOYAGE.equals(Stages.current(p)) && !Stage.CIVILIZATION.equals(Stages.current(p))) return false;
        Notify.chat(p, Notify.Tone.NEWS, "money.new", Component.translatable("primordia.ui.money.name"), text(MoneyRules.EMERALD));
        return true;
    }

    /** Forgets a player's purse and a town's fund (starting over, and tests). */
    public static void forget(MinecraftServer server, UUID player, UUID town) {
        MoneyData.get(server).update(b -> b.without(player, town));
        ServerPlayer p = server.getPlayerList().getPlayer(player);
        if (p != null) Net.send(p, new MoneyPayloads.Balance(0, 0));
    }

    private static void commands(RegisterCommandsEvent e) {
        e.getDispatcher().register(Commands.literal("primordia").then(Commands.literal("money").requires(s -> s.hasPermission(2))
                .then(Commands.literal("give").then(Commands.argument("n", IntegerArgumentType.integer(1, dev.primordia.core.money.Purse.MAX)).executes(c -> {
                    ServerPlayer p = c.getSource().getPlayerOrException();
                    earn(p, IntegerArgumentType.getInteger(c, "n"), MoneyRules.DEBUG);
                    c.getSource().sendSuccess(() -> text(balance(p)), false);
                    return 1;
                })))));
    }
}
