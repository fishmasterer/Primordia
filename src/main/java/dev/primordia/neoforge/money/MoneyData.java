package dev.primordia.neoforge.money;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.primordia.core.money.Bank;
import dev.primordia.core.money.Purse;
import dev.primordia.core.money.TownFund;
import dev.primordia.neoforge.save.SaveFormats;
import dev.primordia.neoforge.save.WorldCodecs;
import dev.primordia.neoforge.save.WorldStore;
import net.minecraft.server.MinecraftServer;

import java.util.List;
import java.util.Map;
import java.util.Set;

/** World data {@code primordia_money}: the {@link Bank}. Kept by player, not on the player, so dying or changing stage can't touch it. */
public final class MoneyData extends WorldStore<Bank> {
    public static final String NAME = "primordia_money";

    private static final Codec<Purse> PURSE = Codec.INT.xmap(Purse::of, Purse::balance);

    private static final Codec<TownFund.Move> MOVE = RecordCodecBuilder.create(i -> i.group(
            WorldCodecs.field(Codec.LONG, "Day", 0L).forGetter(TownFund.Move::day),
            WorldCodecs.field(Codec.STRING, "Who", "").forGetter(TownFund.Move::who),
            WorldCodecs.field(Codec.INT, "Amount", 0).forGetter(TownFund.Move::amount),
            WorldCodecs.field(Codec.STRING, "Reason", "").forGetter(TownFund.Move::reason),
            WorldCodecs.field(Codec.STRING, "To", "").forGetter(TownFund.Move::to)
    ).apply(i, TownFund.Move::new));

    private static final Codec<TownFund> FUND = RecordCodecBuilder.create(i -> i.group(
            WorldCodecs.field(PURSE, "Balance", Purse.EMPTY).forGetter(TownFund::purse),
            WorldCodecs.field(WorldCodecs.list(MOVE), "Log", List.of()).forGetter(TownFund::log)
    ).apply(i, TownFund::new));

    private static final Codec<Bank.Changed> CHANGED = RecordCodecBuilder.create(i -> i.group(
            WorldCodecs.field(Codec.LONG, "Day", 0L).forGetter(Bank.Changed::day),
            WorldCodecs.field(Codec.INT, "Emeralds", 0).forGetter(Bank.Changed::emeralds)
    ).apply(i, Bank.Changed::new));

    static final Codec<Bank> CODEC = RecordCodecBuilder.create(i -> i.group(
            WorldCodecs.field(WorldCodecs.map(WorldCodecs.UUID_TEXT, PURSE), "Purses", Map.of()).forGetter(Bank::purses),
            WorldCodecs.field(WorldCodecs.map(WorldCodecs.UUID_TEXT, FUND), "Funds", Map.of()).forGetter(Bank::funds),
            WorldCodecs.field(WorldCodecs.map(WorldCodecs.UUID_TEXT, CHANGED), "Changed", Map.of()).forGetter(Bank::changed),
            WorldCodecs.field(WorldCodecs.list(WorldCodecs.UUID_TEXT), "Told", List.of()).forGetter(b -> List.copyOf(b.told()))
    ).apply(i, (purses, funds, changed, told) -> new Bank(purses, funds, changed, Set.copyOf(told))));

    public static final Kind<Bank, MoneyData> KIND = WorldStore.kind(NAME, SaveFormats.MONEY, CODEC, () -> Bank.EMPTY, MoneyData::new);
    public static final Factory<MoneyData> FACTORY = KIND.factory();

    private MoneyData(Bank bank) {
        super(KIND, bank);
    }

    static MoneyData get(MinecraftServer server) {
        return KIND.get(server);
    }
}
