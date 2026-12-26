package dev.primordia.neoforge.civ;

import dev.primordia.core.civ.CivTuning;
import dev.primordia.core.civ.FamilyRules;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.crew.HouseNames;
import dev.primordia.core.civ.family.Family;
import dev.primordia.core.civ.family.FamilyPrice;
import dev.primordia.core.civ.rival.CityStanding;
import dev.primordia.core.civ.rival.HeldKind;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.money.MoneyRules;
import dev.primordia.core.progress.Diet;
import dev.primordia.neoforge.PrimordiaConfig;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.civ.rival.RivalCityData;
import dev.primordia.neoforge.data.PartDataLoader;
import dev.primordia.neoforge.money.Money;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.function.IntPredicate;

/**
 * Families a town buys in its neighbouring cities, each of its city's own kind ({@link FamilyPrice},
 * docs/town-families.md): what a city offers, one or a street of them bought at its chief, and a standing order.
 */
public final class FamilyMarket {
    private FamilyMarket() {}

    /** Whether this city deals in families at all: the setting is on, and its people have a body. */
    public static boolean open(MinecraftServer server, RivalCity c) {
        return PrimordiaConfig.get(PrimordiaConfig.TOWN_FAMILIES) && Families.body(server, c.id()).isPresent();
    }

    /** What the city offers this town today. Looking is what brings new ones. */
    public static List<Family> offers(MinecraftServer server, RivalCity c, Town t) {
        Optional<Genome> body = Families.body(server, c.id());
        Households.Of all = Households.of(server, t.id());
        Households.Market m = all.market(c.id());
        long day = TownSavedData.get(server).onlineDays(t.id());
        if (m.day() == day || body.isEmpty()) return m.families();
        int n = FamilyPrice.offered(m.families().size(), m.day(), day, c.citizens());
        Random r = new Random(server.overworld().getRandom().nextLong());
        Set<HouseNames.Name> used = new HashSet<>(Households.names(server, t.id(), Homes.of(server, t.id())));
        used.addAll(all.names());
        List<Family> families = new ArrayList<>(m.families());
        while (families.size() < n) {
            Family f = Family.roll(r, Diet.of(body.get(), PartDataLoader.INSTANCE), HouseNames.free(r.nextInt(1 << 16), used), Optional.of(c.id()));
            used.add(f.name());
            families.add(f);
        }
        Households.update(server, t.id(), o -> o.with(c.id(), new Households.Market(day, families, 0, m.order())));
        return families;
    }

    /** What the city asks for its next family, or empty if it won't sell to this town. */
    public static OptionalInt price(MinecraftServer server, RivalCity c, Town t) {
        offers(server, c, t);
        return price(server, c, t, Households.of(server, t.id()).market(c.id()).sold());
    }

    private static OptionalInt price(MinecraftServer server, RivalCity c, Town t, int sold) {
        Optional<HeldKind> held = RivalCityData.get(server).existing(c.id(), t.id()).flatMap(CityStanding::held).map(CityStanding.Held::kind);
        OptionalInt p = FamilyPrice.of(RivalCities.relation(server, c, t), held, sold);
        return p.isEmpty() ? p : OptionalInt.of(CivTuning.money(p.getAsInt()));
    }

    /** Why no family of this city comes to the town now; empty when one would. */
    public static Optional<Component> refusal(MinecraftServer server, RivalCity c, Town t) {
        if (price(server, c, t).isEmpty()) return Optional.of(Notify.text("civ.families.hostile", c.name()));
        if (offers(server, c, t).isEmpty()) return Optional.of(Notify.text("civ.families.none", c.name()));
        Optional<String> held = Families.held(server, t);
        if (held.isPresent()) return Optional.of(Notify.text("civ.families.held." + held.get()));
        return Families.wanted(server, t) > 0 ? Optional.empty() : Optional.of(Notify.text("civ.families.full", t.name()));
    }

    /** A street of families: how many the town has Houses and {@code money} for at this city now, and what they cost together. */
    public record Street(int families, int price) {}

    public static Street street(MinecraftServer server, RivalCity c, Town t, int money) {
        if (refusal(server, c, t).isPresent()) return new Street(0, 0);
        int most = Math.min(offers(server, c, t).size(), Families.wanted(server, t)), sold = Households.of(server, t.id()).market(c.id()).sold(), n = 0, sum = 0;
        for (; n < most; n++) {
            int next = price(server, c, t, sold + n).orElseThrow();
            if (sum + next > money) break;
            sum += next;
        }
        return new Street(n, sum);
    }

    /** A member buys the family of this name. Returns whether it is on its way. */
    public static boolean buy(ServerPlayer p, RivalCity c, Town t, HouseNames.Name name) {
        return offers(p.server, c, t).stream().filter(f -> f.name().equals(name)).findFirst()
                .map(f -> buy(p.server, c, t, f, n -> Money.payForTown(p, t.id(), n, MoneyRules.FAMILY))).orElse(false);
    }

    /** A member buys as many as the town has Houses and money for. Returns how many are on their way. */
    public static int fill(ServerPlayer p, RivalCity c, Town t) {
        int n = street(p.server, c, t, Money.reach(p, t.id())).families(), bought = 0;
        while (bought < n && buy(p, c, t, offers(p.server, c, t).get(0).name())) bought++;
        return bought;
    }

    private static boolean buy(MinecraftServer server, RivalCity c, Town t, Family f, IntPredicate pays) {
        if (refusal(server, c, t).isPresent() || !pays.test(price(server, c, t).orElseThrow())) return false;
        long at = server.overworld().getGameTime() + FamilyRules.ROAD;
        Households.update(server, t.id(), o -> o.with(c.id(), o.market(c.id()).without(f)).with(new Households.Coming(f, at)));
        return true;
    }

    /** How many families the town has an empty House for. */
    public static int room(MinecraftServer server, Town t) {
        return Families.wanted(server, t);
    }

    /** One of a city's families, none of those it offers, is led away to the town against its will. */
    public static void taken(MinecraftServer server, RivalCity c, Town t) {
        Optional<Genome> body = Families.body(server, c.id());
        if (body.isEmpty()) return;
        Set<HouseNames.Name> used = new HashSet<>(Households.names(server, t.id(), Homes.of(server, t.id())));
        used.addAll(Households.of(server, t.id()).names());
        Random r = new Random(server.overworld().getRandom().nextLong());
        Family f = Family.roll(r, Diet.of(body.get(), PartDataLoader.INSTANCE), HouseNames.free(r.nextInt(1 << 16), used), Optional.of(c.id())).taken();
        long at = server.overworld().getGameTime() + FamilyRules.ROAD;
        Households.update(server, t.id(), o -> o.with(new Households.Coming(f, at)));
    }

    /** What troops the grown ones of a city's families would start as in this town's squads. */
    public static Optional<Component> troop(MinecraftServer server, RivalCity c, Town t) {
        return Families.body(server, c.id()).flatMap(b -> dev.primordia.neoforge.civ.war.Garrisons.startsAs(server, t, b));
    }

    /** A family that asked to come sets out, for nothing. The next one's price stays what it was. */
    public static void follow(MinecraftServer server, RivalCity c, Town t, Family f) {
        long at = server.overworld().getGameTime() + FamilyRules.ROAD;
        Households.update(server, t.id(), o -> {
            Households.Market m = o.market(c.id());
            return o.with(c.id(), new Households.Market(m.day(), m.without(f).families(), m.sold(), m.order())).with(new Households.Coming(f, at));
        });
    }

    /** The most the town pays this city for a family each day without being asked, or 0. */
    public static int order(MinecraftServer server, RivalCity c, Town t) {
        return Households.of(server, t.id()).market(c.id()).order();
    }

    /** Starts a standing order at today's first price, or ends it. */
    public static void toggleOrder(MinecraftServer server, RivalCity c, Town t) {
        int most = order(server, c, t) > 0 ? 0 : price(server, c, t, 0).orElse(0);
        offers(server, c, t);
        Households.update(server, t.id(), o -> o.with(c.id(), o.market(c.id()).withOrder(most)));
    }

    /** Each standing order buys one, from the town's fund. */
    static void dawn(MinecraftServer server, Town t) {
        for (UUID id : Households.of(server, t.id()).cities().entrySet().stream().filter(e -> e.getValue().order() > 0).map(java.util.Map.Entry::getKey).sorted().toList()) {
            Optional<RivalCity> c = RivalCityData.get(server).get(id);
            if (c.isEmpty() || !open(server, c.get()) || refusal(server, c.get(), t).isPresent() || price(server, c.get(), t).orElseThrow() > order(server, c.get(), t)) continue;
            Family f = offers(server, c.get(), t).get(0);
            if (buy(server, c.get(), t, f, n -> Money.charge(server, t.id(), n, MoneyRules.FAMILY)))
                Notify.newsAll(server, RivalCities.members(server, t), Notify.Tone.NOTE, "civ.families.ordered", Families.name(f), c.get().name(), t.name());
        }
    }

    /** "Wants: a Garden nearby, a quiet street, a friend at home." */
    public static Component wants(Family f) {
        MutableComponent wants = Component.empty();
        for (var want : f.wants()) {
            if (!wants.getSiblings().isEmpty()) wants.append(", ");
            wants.append(Component.translatable("primordia.ui.family.want." + want.id()));
        }
        return Notify.text("civ.families.offer", wants);
    }

    public static Component trade(Family f) {
        return Families.trade(f);
    }

    public static Component name(Family f) {
        return Families.name(f);
    }
}
