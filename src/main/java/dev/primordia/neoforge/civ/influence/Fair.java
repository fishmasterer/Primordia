package dev.primordia.neoforge.civ.influence;

import dev.primordia.core.civ.influence.InfluenceRules;
import dev.primordia.core.civ.rival.RequestRules;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.money.MoneyRules;
import dev.primordia.neoforge.civ.rival.RivalCityData;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.money.Money;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Container;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * The Fair (win-routes 3.3, after Stardew Valley's fair and Moonlighter's shop): stock the barrels and chests by the
 * stage, and six buyers from a neighbour come one at a time, each after one good. A buyer who finds enough of it in
 * the stalls takes it and pays the town's fund; you can still fetch or craft the good while they wait. The
 * night's buyers are told at the start. Stars are buyers served; gains count as a Fair (the Trade route's festival).
 */
public final class Fair {
    private Fair() {}

    /** Stalls count this far from the stage. */
    public static final int STALL_RANGE = Festivals.TABLE_RANGE + 2;

    /** The night's orders: the rival's board wants, and the everyday goods citizens ask for. */
    static List<InfluenceRules.Lot> lots(long seed, RivalCity c) {
        Map<String, Integer> everyday = new TreeMap<>();
        for (RequestRules.Ask a : RequestRules.ASKS.values()) everyday.put(a.item(), a.count());
        return InfluenceRules.fairLots(seed, c == null ? List.of() : c.wants(), everyday, InfluenceRules.FAIR_BUYERS);
    }

    static String words(InfluenceRules.Lot l) {
        return l.count() + " " + item(l.item()).getDescription().getString();
    }

    static Item item(String id) {
        return BuiltInRegistries.ITEM.get(ResourceLocation.parse(id));
    }

    /** Tells the host tonight's buyers. */
    static void announce(ServerPlayer host, Festivals.Session s) {
        List<String> all = new ArrayList<>();
        for (InfluenceRules.Lot l : s.lots) all.add(words(l) + (l.wanted() ? " (wanted)" : ""));
        dev.primordia.neoforge.util.Notify.news(host, Component.literal("Buyers tonight, in order: " + String.join(", ", all)
                + ". Stock the barrels and chests by the stage. Wanted goods pay more.").withStyle(ChatFormatting.YELLOW));
    }

    /** The buyer under way, or -1 before the first or after the last. */
    static int buyerIndex(Festivals.Session s) {
        if (s.t < InfluenceRules.LEAD_TICKS) return -1;
        int i = (s.t - InfluenceRules.LEAD_TICKS) / InfluenceRules.BUYER_TICKS;
        return i < s.lots.size() ? i : -1;
    }

    /** Moves the Fair on: a new buyer arrives at each turn, and buys as soon as the stalls hold their order. */
    static void tick(MinecraftServer server, ServerLevel level, ServerPlayer host, Festivals.Session s, int before) {
        int now = buyerIndex(s);
        if (now != before) {
            FestivalGuests.discard(server, s.buyer);
            s.buyer = null;
            if (before >= 0 && s.servedBuyer != before && host != null)
                dev.primordia.neoforge.util.Notify.news(host, Component.literal("The buyer leaves without their " + words(s.lots.get(before)) + ".")
                        .withStyle(ChatFormatting.GRAY));
            if (now >= 0) arrive(server, level, host, s, now);
        }
        if (now >= 0 && s.servedBuyer != now && sell(level, s.stage, s.lots.get(now))) {
            s.servedBuyer = now;
            s.sold++;
            int pay = dev.primordia.neoforge.civ.SellBack.difficulty(server).pays(s.lots.get(now).pay());
            Money.earnFund(server, s.town, pay, MoneyRules.FAIR);
            level.sendParticles(ParticleTypes.HAPPY_VILLAGER, s.stage.getX() + 0.5, s.stage.getY() + 1.2, s.stage.getZ() + 0.5, 8, 1.5, 0.5, 1.5, 0);
            level.playSound(null, s.stage, PrimordiaSounds.FESTIVAL_CHIME.get(), SoundSource.BLOCKS, 1.0f, 1.0f + s.sold / 12f);
            if (host != null) dev.primordia.neoforge.util.Notify.news(host, Component.literal("Sold " + words(s.lots.get(now)) + " for ")
                    .append(Money.text(pay)).append(", paid to the town's fund. " + s.sold + " of " + (now + 1) + " buyers served.").withStyle(ChatFormatting.GREEN));
            Entity b = s.buyer == null ? null : level.getEntity(s.buyer);
            if (b instanceof CreatureEntity c) c.celebrate();
        }
    }

    static void arrive(MinecraftServer server, ServerLevel level, ServerPlayer host, Festivals.Session s, int i) {
        InfluenceRules.Lot l = s.lots.get(i);
        RivalCity c = s.rival == null ? null : RivalCityData.get(server).get(s.rival).orElse(null);
        String from = c == null ? "A" : c.name() + "'s";
        if (c != null) {
            CreatureEntity e = FestivalGuests.guest(server, level, c, FestivalGuests.ring(level, s.stage.offset(0, 0, 0)));
            if (e != null) {
                e.setNoAi(true);
                e.setCustomName(Component.literal(c.name() + " buyer: " + words(l)).withStyle(ChatFormatting.YELLOW));
                e.setCustomNameVisible(true);
                if (level.addFreshEntity(e)) s.buyer = e.getUUID();
            }
        }
        level.playSound(null, s.stage, PrimordiaSounds.FESTIVAL_BELL.get(), SoundSource.BLOCKS, 1.0f, 1.3f);
        if (host != null) host.displayClientMessage(Component.literal(from + " buyer wants " + words(l) + ".").withStyle(ChatFormatting.LIGHT_PURPLE), true);
    }

    /** Takes the order from the stalls if they hold enough. Public for tests. */
    public static boolean sell(ServerLevel level, BlockPos stage, InfluenceRules.Lot l) {
        Item want = item(l.item());
        List<Container> stalls = new ArrayList<>();
        int have = 0;
        for (BlockPos p : BlockPos.betweenClosed(stage.offset(-STALL_RANGE, -2, -STALL_RANGE), stage.offset(STALL_RANGE, 2, STALL_RANGE))) {
            if (!(level.getBlockEntity(p) instanceof Container box)) continue;
            stalls.add(box);
            for (int i = 0; i < box.getContainerSize(); i++) if (box.getItem(i).is(want)) have += box.getItem(i).getCount();
        }
        if (have < l.count()) return false;
        int left = l.count();
        for (Container box : stalls) {
            for (int i = 0; i < box.getContainerSize() && left > 0; i++) {
                ItemStack st = box.getItem(i);
                if (!st.is(want)) continue;
                int take = Math.min(left, st.getCount());
                st.shrink(take);
                left -= take;
            }
            box.setChanged();
            if (left == 0) break;
        }
        return true;
    }
}
