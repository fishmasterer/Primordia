package dev.primordia.neoforge.civ;

import dev.primordia.neoforge.util.Notify;

import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.TownGoods;
import dev.primordia.core.claim.Claimant;
import dev.primordia.core.sim.Resource;
import dev.primordia.core.tribe.Tribe;
import dev.primordia.neoforge.claim.Claims;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.tribe.TribeSavedData;
import dev.primordia.neoforge.tribe.Tribes;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * What a Town Chest does with its items. Food goes into the tribe's food store at its hunger value and counts toward
 * the tribe's daily food intake, exactly as on the Totem, so a town has one food value. Items in the
 * {@code primordia:town_goods} data map become materials or wealth in the town's ledger: at full value up to
 * {@link TownGoods#dailyCap}, then at a quarter of their value up to {@link TownGoods#overflowCap}. Everything else,
 * and whatever is past both, stays in the chest.
 *
 * <p>Every Town Chest on a town's land feeds the same ledger and shares the same cap, so a second chest is a
 * convenience, never a way round the cap.
 */
public final class TownChests {
    private TownChests() {}

    /** Ticks between sweeps. */
    static final int SWEEP = 20;

    /** The town whose land this block is on, if any. */
    public static Optional<Town> townAt(MinecraftServer server, Level level, BlockPos pos) {
        return Claims.ownerAt(server, level.dimension(), pos)
                .filter(c -> Claimant.SETTLEMENT.equals(c.kind()))
                .flatMap(c -> TownSavedData.get(server).get(c.id()));
    }

    /** A town's citizens: the members of the tribe it grew from. */
    public static int citizens(MinecraftServer server, UUID town) {
        return TribeSavedData.get(server).get(town).map(Tribe::population).orElse(0);
    }

    /**
     * The citizens the chests' daily cap counts: an Industrious tribe's town (its Tribe mark) takes in a quarter more
     * a day, as if it had a quarter more citizens.
     */
    public static int capCitizens(MinecraftServer server, UUID town) {
        int c = citizens(server, town);
        boolean industrious = TownSavedData.get(server).get(town)
                .map(t -> dev.primordia.core.lineage.LineageRules.townMark(t.style()) == dev.primordia.core.lineage.LineageRules.Mark.INDUSTRIOUS)
                .orElse(false);
        return industrious ? (int) Math.round(c * dev.primordia.core.lineage.LineageRules.TOWN_MARK) : c;
    }

    /** Players in the town leader's team, the leader included (the cap grows with co-op, {@link TownGoods#coop}). */
    public static int players(MinecraftServer server, UUID town) {
        return TownSavedData.get(server).get(town)
                .map(t -> dev.primordia.neoforge.team.Teams.roster(server).membersWith(t.leader()).size()).orElse(1);
    }

    /** How much more of {@code good} the town's chests may take in today at full value. */
    public static int room(MinecraftServer server, UUID town, Resource good) {
        return TownSavedData.get(server).ledger(town).room(good, capCitizens(server, town), players(server, town), WorldClock.day(server));
    }

    /** Converts what it can of the chest's items. Returns whether anything changed. */
    static boolean sweep(ServerLevel level, TownChestBlockEntity chest) {
        MinecraftServer server = level.getServer();
        Optional<Town> town = townAt(server, level, chest.getBlockPos());
        if (town.isEmpty()) return false;
        UUID id = town.get().id();
        TownSavedData data = TownSavedData.get(server);
        long today = WorldClock.day(server);
        int citizens = capCitizens(server, id), players = players(server, id);
        TownGoods.Ledger ledger = data.ledger(id), before = ledger;
        boolean changed = false;
        for (ItemStack stack : chest.slots()) {
            if (stack.isEmpty()) continue;
            Optional<TownGoods.Value> value = TownGoodsMap.of(stack);
            // A Keepsake is wealth, worth more from rarer creatures (creature loot, step 4).
            var keepsake = dev.primordia.neoforge.remains.KeepsakeItem.data(stack);
            if (value.isPresent() && keepsake != null)
                value = Optional.of(new TownGoods.Value(value.get().good(),
                        value.get().amount() * dev.primordia.core.remains.KeepsakeUses.baseWorth(keepsake.parsedRank()), value.get().per()));
            if (value.isPresent()) {
                TownGoods.Intake in = TownGoods.intake(ledger, value.get(), stack.getCount(), citizens, players, today);
                if (in.itemsUsed() == 0) continue;
                stack.shrink(in.itemsUsed());
                ledger = in.ledger();
                changed = true;
                continue;
            }
            int food = Tribes.foodValue(stack);
            if (food <= 0) continue;
            // As on the Totem: counts toward the tribe's daily food intake and its store's cap.
            while (!stack.isEmpty() && Tribes.foodRoom(server, id) >= food && Tribes.feedTotem(server, id, food) > 0) {
                stack.shrink(1);
                changed = true;
            }
        }
        if (ledger != before) data.putLedger(id, ledger);
        return changed;
    }

    /** The Town Chest screen's panel: the town it feeds, today's intake, and the next level's cost. */
    public static TownChestPanel panel(ServerPlayer p, TownChestBlockEntity chest) {
        Optional<Town> town = townAt(p.server, chest.getLevel(), chest.getBlockPos());
        if (town.isEmpty()) return TownChestPanel.EMPTY;
        List<dev.primordia.neoforge.network.OpenTownHallPayload.Check> next = new ArrayList<>();
        for (var n : dev.primordia.core.civ.TownLevel.needs(town.get().level(), Towns.have(p, town.get())))
            next.add(new dev.primordia.neoforge.network.OpenTownHallPayload.Check(n.label(), n.met()));
        return new TownChestPanel(town.get().name(), Towns.goods(p.server, town.get().id()), town.get().level(), next);
    }

    /** On town land only those who may live in the town open its chests; off it, anyone may. */
    static boolean mayOpen(ServerPlayer p, TownChestBlockEntity chest) {
        if (chest.getLevel() == null) return false;
        Optional<Town> town = townAt(p.server, chest.getLevel(), chest.getBlockPos());
        return town.isEmpty() || Towns.friendly(p.server, p.getUUID(), new Claimant(Claimant.SETTLEMENT, town.get().id()));
    }

    static void refuse(ServerPlayer p) {
        Notify.chat(p, Notify.Tone.NOTE, "civ.town_chests.this_town_chest_belongs");
    }
}
