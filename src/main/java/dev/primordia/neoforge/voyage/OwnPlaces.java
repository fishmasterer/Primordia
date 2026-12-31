package dev.primordia.neoforge.voyage;

import dev.primordia.core.civ.Town;
import dev.primordia.core.faction.Memory;
import dev.primordia.core.faction.Side;
import dev.primordia.core.faction.Stance;
import dev.primordia.core.galaxy.Star;
import dev.primordia.core.money.MoneyRules;
import dev.primordia.core.nest.NestRoles;
import dev.primordia.core.voyage.CrossingRules;
import dev.primordia.core.voyage.Empire;
import dev.primordia.core.voyage.EmpireDeeds;
import dev.primordia.core.voyage.EmpireRules;
import dev.primordia.core.voyage.ShipRecord;
import dev.primordia.core.voyage.headquarters.HqKind;
import dev.primordia.core.voyage.headquarters.HqPlace;
import dev.primordia.core.voyage.headquarters.OwnRules;
import dev.primordia.core.voyage.ship.CrewWork;
import dev.primordia.core.voyage.ship.Makers;
import dev.primordia.core.voyage.ship.ModuleVariant;
import dev.primordia.core.voyage.ship.Modules;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.faction.Relations;
import dev.primordia.neoforge.money.Money;
import dev.primordia.neoforge.network.CityTalkPayload;
import dev.primordia.neoforge.network.Net;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.voyage.headquarters.HeadquartersData;
import dev.primordia.neoforge.voyage.headquarters.HqVisits;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.BooleanSupplier;

/**
 * What the keeper of the one place only this kind of headquarters has does for a town ({@link OwnRules}). A Trader's Floor is
 * {@link HqMarket}'s. Each offer is a button; it is worked out again when pressed, and paid for only when it could be done.
 */
public final class OwnPlaces {
    private OwnPlaces() {}

    private static final String OWN = "headquarters_own:";
    /** As many offers as a talk has room for beside its goodbye. */
    private static final int MOST = CityTalkPayload.MAX_ACTIONS - 1;

    /** One thing a keeper offers. {@code does} says whether it could be done. */
    private record Offer(String id, Component label, Component hint, int price, String reason, BooleanSupplier does) {}

    /** What a keeper says, with what they offer today. */
    public static void talk(ServerPlayer p, HqVisits.Here h, Entity keeper) {
        Town town = Voyage.town(p).orElse(null);
        if (town == null) {
            Notify.bar(p, Notify.Tone.NOTE, "voyage.empire.no_town");
            return;
        }
        String kind = h.kind().trait;
        long rest = rest(p.server, town.id(), h);
        List<Offer> offers = offers(p, town, h);
        Component said = rest < 0 ? Notify.text("voyage.own.done") : rest > 0 ? Notify.text("voyage.own.rest", rest) : Notify.text("voyage.own.said." + kind);
        List<Component> notes = new ArrayList<>();
        if (rest == 0) notes.add(Notify.text(offers.isEmpty() ? "voyage.own.none." + kind : OwnRules.once(h.kind()) ? "voyage.own.once" : "voyage.own.often", OwnRules.REST));
        List<CityTalkPayload.Action> acts = new ArrayList<>();
        int money = Money.balance(p);
        if (rest == 0) for (Offer o : offers)
            acts.add(new CityTalkPayload.Action(OWN + o.id, o.label.getString(), (money < o.price ? Notify.text("voyage.empire.no_money", Money.text(o.price)) : o.hint).getString(), money >= o.price));
        acts.add(new CityTalkPayload.Action(HqMarket.BYE, Notify.text("voyage.commission.bye").getString(), "", true));
        Component title = keeper.getCustomName() == null ? HqVisits.name(h.kind(), HqPlace.OWN) : keeper.getCustomName();
        if (!Net.send(p, new CityTalkPayload(keeper.getId(), "headquarters:" + h.star(), title, said, notes, acts))) p.sendSystemMessage(said);
    }

    private static long rest(MinecraftServer server, UUID town, HqVisits.Here h) {
        return OwnRules.rest(h.kind(), HeadquartersData.get(server).used(town, h.empire()), WorldClock.day(server));
    }

    /** A button on such a keeper's talk was pressed. Whether it was one. */
    public static boolean act(ServerPlayer p, Entity e, String action) {
        if (!action.startsWith(OWN)) return false;
        HqVisits.Here h = HqVisits.here(p).orElse(null);
        Town town = Voyage.town(p).orElse(null);
        if (h == null || town == null || HqVisits.keeps(h, e).filter(HqPlace.OWN::equals).isEmpty() || !HqVisits.open(p, h.empire(), HqPlace.OWN) || rest(p.server, town.id(), h) != 0) return true;
        Offer o = offers(p, town, h).stream().filter(x -> x.id.equals(action.substring(OWN.length()))).findFirst().orElse(null);
        if (o != null && Money.pay(p, o.price, o.reason)) {
            if (o.does.getAsBoolean()) HeadquartersData.get(p.server).use(town.id(), h.empire(), WorldClock.day(p.server));
            else {
                Money.earn(p, o.price, o.reason);
                Notify.bar(p, Notify.Tone.NOTE, "voyage.own.not_now");
            }
        }
        talk(p, h, e);
        return true;
    }

    private static List<Offer> offers(ServerPlayer p, Town town, HqVisits.Here h) {
        List<Offer> all = switch (h.kind()) {
            case BUILDER -> foundry(p);
            case SCHOLAR -> archive(p);
            case ENVOY -> council(p, town);
            case WARLIKE -> warHall(p, town, h.empire());
            case DEVOUT -> shrine(p, town, h.empire());
            case WARDEN -> garden(p);
            case MINSTREL -> stage(p);
            case TRADER -> List.of();
        };
        return all.subList(0, Math.min(MOST, all.size()));
    }

    private static Component ui(String key) {
        return Component.translatable("primordia.ui." + key);
    }

    // ---- what each does ---------------------------------------------------------------------------------------

    /** The licence of a module nobody sells: the Gloam's own line, which is otherwise learnt off their wrecks. */
    private static List<Offer> foundry(ServerPlayer p) {
        Set<String> found = Voyage.found(p);
        List<Offer> out = new ArrayList<>();
        for (String id : Makers.line(Makers.GLOAM)) {
            ModuleVariant v = Modules.get(id).orElseThrow();
            if (found.contains(v.unlock())) continue;
            int price = OwnRules.foundry(v);
            out.add(new Offer(id, Notify.text("voyage.own.foundry", v.name(), Money.text(price)), Notify.text("voyage.own.foundry_hint"), price, MoneyRules.LICENCE, () -> {
                Voyage.Data.get(p.server).addDrive(p.getUUID(), v.unlock());
                Notify.chat(p, Notify.Tone.NEWS, "voyage.yard.licence", v.name());
                return true;
            }));
        }
        return out;
    }

    /** Every star on the shortest way to the Kiln, but for the Kiln's own. */
    private static List<Offer> archive(ServerPlayer p) {
        ShipRecord r = Voyage.Data.get(p.server).ship(p.getUUID()).orElse(null);
        Optional<CrossingRules.Trip> trip = r == null ? Optional.empty() : CrossingBoard.trip(p, r);
        Galaxies.Data d = Galaxies.Data.get(p.server);
        UUID team = Galaxies.team(p);
        Set<Integer> had = d.charted(team);
        int centre = Galaxies.galaxy(p.server).centre().address();
        List<Integer> way = trip.map(CrossingRules.Trip::stars).orElse(List.of()).stream().filter(a -> a != centre && !had.contains(a)).toList();
        if (way.isEmpty()) return List.of();
        return List.of(new Offer("charts", Notify.text("voyage.own.charts", way.size(), Money.text(OwnRules.CHARTS)), Notify.text("voyage.own.charts_hint", trip.get().stars().size()), OwnRules.CHARTS, MoneyRules.HEADQUARTERS, () -> {
            for (int a : way) d.chart(team, a);
            Notify.chat(p, Notify.Tone.NEWS, "voyage.own.charted", way.size());
            return true;
        }));
    }

    /** Peace in one of the town's wars, at half of what the enemy would take. The Gloam listen to no Council. */
    private static List<Offer> council(ServerPlayer p, Town town) {
        List<Offer> out = new ArrayList<>();
        for (String id : met(p.server, town)) {
            Empire e = Empires.get(id).orElseThrow();
            if (Empires.relation(p.server, town.id(), id).stance() != Stance.WAR) continue;
            int price = OwnRules.peace(EmpireDeals.peacePrice(p.server, town.id(), id));
            out.add(new Offer(id, Notify.text("voyage.own.peace", e.name(), Money.text(price)), Notify.text("voyage.own.peace_hint"), price, MoneyRules.PEACE,
                    () -> Empires.ask(p.server, town.id(), id, EmpireRules.Ask.PEACE, p, true).isEmpty()));
        }
        return out;
    }

    /** A ship of theirs flies with whoever hires it, as an ally's would. */
    private static List<Offer> warHall(ServerPlayer p, Town town, String empire) {
        Empire e = Empires.get(empire).orElse(null);
        if (e == null || Empires.relation(p.server, town.id(), empire).stance() == Stance.ALLIED || EmpireShips.lent(p).contains(empire)
                || EmpireShips.lent(p).size() >= Deeds.fleet(p)) return List.of(); // an ally's comes for nothing, and nobody's is sent home for a hired one
        return List.of(new Offer("wing", Notify.text("voyage.own.wing", Money.text(OwnRules.WING)), Notify.text("voyage.own.wing_hint", OwnRules.WING_DAYS), OwnRules.WING, MoneyRules.HEADQUARTERS, () -> {
            HeadquartersData.get(p.server).hire(p.getUUID(), empire, WorldClock.day(p.server) + OwnRules.WING_DAYS);
            EmpireShips.lend(p, empire, e);
            return true;
        }));
    }

    /** Whether an empire's ship flies with a player for pay: until its days are over, or a war with it. */
    static boolean hired(ServerPlayer p, UUID town, String empire) {
        return WorldClock.day(p.server) < HeadquartersData.get(p.server).hired(p.getUUID(), empire) && Empires.relation(p.server, town, empire).stance() != Stance.WAR;
    }

    /** The worst thing each other empire holds against the town, forgotten. */
    private static List<Offer> shrine(ServerPlayer p, Town town, String host) {
        List<Offer> out = new ArrayList<>();
        for (String id : met(p.server, town)) {
            if (id.equals(host) || Empires.relation(p.server, town.id(), id).stance() == Stance.WAR) continue;
            Memory worst = Standing.bond(p.server, town.id(), id).memories.values().stream().filter(m -> Math.round(m.value()) < 0 && !m.kind().equals(EmpireDeeds.DECREE))
                    .min(Comparator.comparingDouble(Memory::value)).orElse(null);
            if (worst == null) continue;
            String name = Empires.get(id).orElseThrow().name();
            Component what = ui("voyage.heard." + worst.kind());
            out.add(new Offer(id, Notify.text("voyage.own.forgive", name, Math.round(-worst.value())), Notify.text("voyage.own.forgive_hint", name, what), 0, MoneyRules.HEADQUARTERS, () -> {
                if (!Standing.forget(p.server, town.id(), id, Set.of(worst.kind()))) return false;
                Notify.chat(p, Notify.Tone.NEWS, "voyage.own.forgiven", name, what);
                return true;
            }));
        }
        return out;
    }

    /** The plants of a food row, to set out on a world of the town's. */
    private static List<Offer> garden(ServerPlayer p) {
        List<Offer> out = new ArrayList<>();
        for (int i = 0; i < OwnRules.SETS.size(); i++) {
            List<ItemStack> set = OwnRules.SETS.get(i).stream().map(b -> new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse(b)), OwnRules.EACH)).toList();
            MutableComponent names = Component.empty();
            for (int k = 0; k < set.size(); k++) names.append(k == 0 ? "" : ", ").append(set.get(k).getHoverName());
            out.add(new Offer("set" + i, Notify.text("voyage.own.plants", names, Money.text(OwnRules.PLANTS)), Notify.text("voyage.own.plants_hint", OwnRules.EACH), OwnRules.PLANTS, MoneyRules.HEADQUARTERS, () -> {
                set.forEach(s -> p.getInventory().placeItemBackInInventory(s.copy()));
                return true;
            }));
        }
        return out;
    }

    /** One of the player's own shipmates, at the engines or the guns, taught to do it as well as a player. */
    private static List<Offer> stage(ServerPlayer p) {
        int plot = Voyage.Data.get(p.server).ship(p.getUUID()).map(ShipRecord::plot).orElse(0);
        List<Offer> out = new ArrayList<>();
        for (Berths.Mate m : Berths.mates(p.server, plot)) {
            CrewWork.Job job = m.job().filter(j -> j == CrewWork.Job.ENGINEER || j == CrewWork.Job.GUNNER).orElse(null);
            if (job == null || m.pips() >= NestRoles.MAX_PIPS) continue;
            Component seat = ui("voyage.mates.job." + job.id());
            out.add(new Offer(job.id(), Notify.text("voyage.own.lessons", m.name(), Money.text(OwnRules.LESSONS)), Notify.text("voyage.own.lessons_hint", seat), OwnRules.LESSONS, MoneyRules.HEADQUARTERS, () -> {
                HeadquartersData.get(p.server).train(m.id(), job);
                Berths.forget(plot);
                Notify.chat(p, Notify.Tone.NEWS, "voyage.own.trained", m.name(), seat);
                return true;
            }));
        }
        return out;
    }

    /** How good a shipmate is at a job: the best there is once a Stage has taught it. */
    static int pips(MinecraftServer server, UUID mate, CrewWork.Job job, int pips) {
        return HeadquartersData.get(server).trained(mate, job) ? NestRoles.MAX_PIPS : pips;
    }

    /** The empires a town has met, but for the Gloam, by id. */
    private static List<String> met(MinecraftServer server, Town town) {
        Side a = Side.town(town.id());
        return EmpireRealms.realms(server).keySet().stream().filter(id -> Empires.get(id).filter(e -> !e.core()).isPresent() && Relations.ledger(server).known(a, Empire.side(id))).sorted().toList();
    }

    // ---- for tests --------------------------------------------------------------------------------------------

    /** Every offer a kind of headquarters has for a player now. */
    public static List<String> forTestsOffers(ServerPlayer p, HqKind kind, String empire) {
        return offers(p, Voyage.town(p).orElseThrow(), new HqVisits.Here(empire, kind, 0, null, p.blockPosition(), false)).stream().map(Offer::id).toList();
    }

    /** Does one of them, unpaid. Whether it could be done. */
    public static boolean forTestsDo(ServerPlayer p, HqKind kind, String empire, String id) {
        return offers(p, Voyage.town(p).orElseThrow(), new HqVisits.Here(empire, kind, 0, null, p.blockPosition(), false)).stream().filter(o -> o.id.equals(id)).findFirst().orElseThrow().does.getAsBoolean();
    }

    public static boolean forTestsAct(ServerPlayer p, Entity keeper, String id) {
        return act(p, keeper, OWN + id);
    }
}
