package dev.primordia.neoforge.civ.rival;

import com.mojang.brigadier.arguments.BoolArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import dev.primordia.api.event.CityEvent;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.mood.TownMood;
import dev.primordia.core.civ.rival.Bar;
import dev.primordia.core.civ.rival.CityRace;
import dev.primordia.core.civ.rival.CityStanding;
import dev.primordia.core.civ.rival.LoyaltySource;
import dev.primordia.core.civ.rival.MoveTuning;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.rival.RoadParties;
import dev.primordia.core.civ.war.HeldRules;
import dev.primordia.core.money.MoneyRules;
import dev.primordia.neoforge.civ.Moods;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.civ.act.GrandActs;
import dev.primordia.neoforge.civ.war.Defences;
import dev.primordia.neoforge.civ.war.Sieges;
import dev.primordia.neoforge.civ.war.TownRaids;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.money.Money;
import dev.primordia.neoforge.tribe.TribeSavedData;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.UuidArgument;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

import java.util.HashSet;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * A rival nation's moves on what a town holds, by the same three bars a town wins cities with ({@link MoveTuning}, docs/city-bars.md). Whoever
 * chooses the move calls {@link #act}; what it does to the bar, and what a full one means, is told here. A town's first town is never taken, and
 * nothing is done to a town while none of its people are on.
 */
public final class RivalMoves {
    private RivalMoves() {}

    /**
     * @param size  what is sent: strength for Force, stage vehicles for Influence, the day's deliveries for Trade
     * @param storm for Force, whether it is to take the place and not only to raid it
     */
    public record Move(Bar bar, int size, boolean storm) {}

    /** How a move went. One that is under way is told of by {@link CityEvent.RivalMove} once it is decided, unless the world closes first: then it is called off. */
    public enum Done { LANDED, BEATEN, COULD_NOT_GO, UNDER_WAY }

    /** What a nation goes for: a city {@code holder} has, or their first town, where there is no city. */
    record Target(UUID id, Town holder, @javax.annotation.Nullable RivalCity city) {
        String name() { return city == null ? holder.name() : city.name(); }
    }

    /** The cities whose sale has been offered since the world opened: one that isn't answered by the next dawn is refused. */
    private static final ServerScoped<Set<UUID>> OFFERED = ServerScoped.of(HashSet::new); // memory-only: after a restart the offer is made again

    static void register() {
        NeoForge.EVENT_BUS.addListener((RegisterCommandsEvent e) -> e.getDispatcher().register(Commands.literal("town").then(Commands.literal("sale")
                .then(Commands.argument("city", UuidArgument.uuid()).then(Commands.argument("sell", BoolArgumentType.bool()).executes(RivalMoves::command))))));
    }

    private static Optional<Target> target(MinecraftServer server, UUID id) {
        Optional<Town> town = TownSavedData.get(server).get(id);
        if (town.isPresent()) return town.map(t -> new Target(id, t, null));
        RivalCity c = RivalCityData.get(server).get(id).orElse(null);
        return c == null ? Optional.empty() : RivalActs.holder(server, id).map(t -> new Target(id, t, c));
    }

    // ---- what the target is worth to them ------------------------------------------------------------------------

    static int defenders(MinecraftServer server, UUID target) {
        return TownSavedData.get(server).get(target).isPresent() ? Defences.of(server, target) : Defences.ofCity(server, target);
    }

    static double mood(MinecraftServer server, UUID target) {
        return RivalCityData.get(server).get(target).map(c -> GrandActs.mood(server, c)).orElseGet(() -> Moods.of(server, target).mood());
    }

    private static int people(MinecraftServer server, Target at) {
        return at.city != null ? at.city.citizens() : TribeSavedData.get(server).get(at.id).map(t -> t.population()).orElse(1);
    }

    // ---- the move ------------------------------------------------------------------------------------------------

    /** {@code from} makes a move on a city a town holds, or on their first town. */
    public static Done act(MinecraftServer server, UUID from, UUID target, Move m) {
        RivalCity c = RivalCityData.get(server).get(from).orElse(null);
        Target at = target(server, target).orElse(null);
        if (c == null || at == null || m.size <= 0 || !RivalCityData.get(server).onMap(c) || !RivalActs.free(server, from) || Sieges.shut(server, from) || !mayTouch(server, at)) return Done.COULD_NOT_GO;
        if (Races.nation(server, from).equals(Races.nation(server, target)) || Dealings.truce(server, from, at.holder.id()) && m.bar == Bar.FORCE) return Done.COULD_NOT_GO;
        if (m.bar == Bar.TRADE && MoveTuning.now().trade(m.size, RivalCities.relation(server, c, at.holder)) == 0) return Done.COULD_NOT_GO;
        if (at.city == null) {
            // A raid on a town is fought on its square ({@link TownRaids}).
            if (m.bar == Bar.FORCE) return TownRaids.summon(server, at.holder, c) ? Done.UNDER_WAY : Done.COULD_NOT_GO;
            return decide(server, c, at, m) ? Done.LANDED : Done.BEATEN;
        }
        if (Sieges.shut(server, target)) return Done.COULD_NOT_GO;
        return switch (RivalRoads.send(server, c, at.city, m)) {
            case SENT -> Done.UNDER_WAY;
            case BUSY -> Done.COULD_NOT_GO;
            case NO_ROAD -> decide(server, c, at, m) ? Done.LANDED : Done.BEATEN;
        };
    }

    private static boolean mayTouch(MinecraftServer server, Target at) {
        return RivalMinds.on(server, at.holder) && !FreeCities.is(server, at.id) && !RivalCityData.get(server).isCharter(at.id);
    }

    /** Those sent by road are there. Nothing happens if the city has changed hands since, or its town has nobody on. */
    static void arrived(MinecraftServer server, RivalCity c, RivalCity o, @javax.annotation.Nullable UUID holder, Move m) {
        Target at = target(server, o.id()).filter(t -> t.holder.id().equals(holder) && mayTouch(server, t)).orElse(null);
        boolean landed = at != null && !(m.bar == Bar.FORCE && dev.primordia.neoforge.civ.war.Roamers.beatsOff(server, c, o)) && decide(server, c, at, m);
        if (holder != null) decided(server, o.id(), holder, c.id(), m.bar, landed);
    }

    static void decided(MinecraftServer server, UUID target, UUID holder, UUID from, Bar bar, boolean landed) {
        NeoForge.EVENT_BUS.post(new CityEvent.RivalMove(server, target, holder, from, bar.name(), landed));
    }

    /** A raid on a first town is over. */
    public static void raidOver(MinecraftServer server, Town t, UUID from, boolean landed) {
        if (landed) push(server, new Target(t.id(), t, null), from, Bar.FORCE, MoveTuning.now().raid() * CityRace.POINT);
        decided(server, t.id(), t.id(), from, Bar.FORCE, landed);
    }

    /** What a move that got there does. Returns whether it came to anything. */
    private static boolean decide(MinecraftServer server, RivalCity c, Target at, Move m) {
        MoveTuning w = MoveTuning.now();
        return switch (m.bar) {
            case FORCE -> {
                int held = defenders(server, at.id);
                if (!(m.storm ? MoveTuning.stormed(m.size, held) : w.raided(m.size, held))) {
                    RivalActs.tell(server, at.holder, Notify.text("civ.rival_moves.force_beaten", c.name(), at.name(), held).withStyle(ChatFormatting.GREEN));
                    yield false;
                }
                if (!m.storm) RivalActs.raided(server, c, at.city);
                push(server, at, c.id(), Bar.FORCE, m.storm ? CityRace.FULL : w.raid() * CityRace.POINT);
                yield true;
            }
            case SWAY -> {
                double mood = mood(server, at.id);
                int by = at.city != null && RivalMinds.covered(server, at.holder, at.city) ? 0 : w.visit(m.size, mood, people(server, at));
                if (by == 0) {
                    RivalActs.tell(server, at.holder, Notify.text("civ.rival_moves.sway_beaten", c.name(), at.name()).withStyle(ChatFormatting.GREEN));
                    yield false;
                }
                push(server, at, c.id(), Bar.SWAY, by);
                yield true;
            }
            case TRADE -> {
                int by = w.trade(m.size, RivalCities.relation(server, c, at.holder));
                if (by > 0) push(server, at, c.id(), Bar.TRADE, by);
                yield by > 0;
            }
        };
    }

    /** Fills a bar for a nation, and does what a full one means. */
    private static void push(MinecraftServer server, Target at, UUID from, Bar bar, int hundredths) {
        RivalCityData data = RivalCityData.get(server);
        UUID nation = Races.nation(server, from);
        String name = Races.name(server, nation).orElse("?");
        CityRace.Push p = data.race(at.id).push(bar, nation, hundredths, CityRace.FULL);
        data.setRace(at.id, p.race());
        int now = p.race().at(bar, nation);
        if (now < CityRace.FULL) {
            RivalActs.tell(server, at.holder, Notify.text("civ.rival_moves.moved", name, bar.displayName, at.name(), now / CityRace.POINT).withStyle(ChatFormatting.YELLOW));
            return;
        }
        if (at.city == null) {
            // The first town is never theirs: the bar goes back, and it has had a bad day.
            data.setRace(at.id, p.race().set(bar, nation, MoveTuning.now().after() * CityRace.POINT));
            if (bar == Bar.SWAY) Moods.raid(server, at.holder, false);
            RivalActs.tell(server, at.holder, Notify.text("civ.rival_moves.home_holds", name, bar.displayName, at.name()).withStyle(ChatFormatting.RED));
        } else if (bar == Bar.TRADE) {
            if (p.filled()) RivalActs.tell(server, at.holder, Notify.text("civ.rival_moves.offer_comes", name, at.name()).withStyle(ChatFormatting.RED));
        } else taken(server, at, from, bar);
    }

    /** The city is theirs. */
    private static void taken(MinecraftServer server, Target at, UUID from, Bar bar) {
        RivalCityData data = RivalCityData.get(server);
        UUID nation = Races.nation(server, from);
        String name = Races.name(server, nation).orElse("?");
        RivalCity by = data.get(from).map(c -> dev.primordia.neoforge.civ.war.Clans.real(server, c)).orElseThrow();
        data.setRace(at.id, CityRace.NONE);
        if (bar == Bar.FORCE) dev.primordia.neoforge.civ.war.CityCaptives.taken(server, by, at.holder, at.city, data.get(at.id).map(c -> c.roster().garrison()).orElse(java.util.List.of()));
        RivalCities.leave(server, at.id, at.holder.id(), 0, switch (bar) {
            case FORCE -> "taken by " + name;
            case SWAY -> "won over by " + name;
            case TRADE -> "it was sold to " + name;
        }, nation, bar);
        RivalCity now = data.get(at.id).orElseThrow();
        if (bar == Bar.FORCE) {
            long day = WorldClock.day(server);
            now = now.withGarrison(dev.primordia.core.civ.rival.Garrisons.of(now, dev.primordia.core.civ.war.Roster.NONE, day)).beaten(day);
            data.put(now);
        }
        if (now.castle()) Castles.award(server, now, by.id(), Optional.empty());
        else RivalActs.takenByLords(server, by, now, Optional.of(at.holder.id()), bar == Bar.FORCE ? HeldRules.Spoils.PILLAGE : HeldRules.Spoils.MERCY);
        OFFERED.get().remove(at.id);
        RivalActs.tell(server, at.holder, Notify.text("civ.rival_moves.taken." + bar.name().toLowerCase(java.util.Locale.ROOT), name, at.name()).withStyle(ChatFormatting.RED));
    }

    // ---- each dawn -----------------------------------------------------------------------------------------------

    /** What rivals won falls back a little, and whoever has filled a Trade bar makes their offer. */
    static void dawn(MinecraftServer server) {
        for (Town t : TownSavedData.get(server).all()) {
            if (!RivalMinds.on(server, t)) continue; // a town with nobody on is as it was left
            dawn(server, new Target(t.id(), t, null));
            for (UUID id : RivalCityData.get(server).citiesOf(t.id())) target(server, id).filter(x -> x.city != null && x.holder.id().equals(t.id())).ifPresent(x -> dawn(server, x));
        }
    }

    private static void dawn(MinecraftServer server, Target at) {
        RivalCityData data = RivalCityData.get(server);
        CityRace race = data.race(at.id);
        MoveTuning w = MoveTuning.now();
        if (rival(server, race, Bar.FORCE).isPresent()) race = race.defend(Bar.FORCE, w.forceFalls() * CityRace.POINT);
        if (rival(server, race, Bar.SWAY).isPresent()) race = race.defend(Bar.SWAY, w.drift(mood(server, at.id), people(server, at)));
        data.setRace(at.id, race);
        if (at.city == null) return;
        UUID buyer = buyer(server, at.id).orElse(null);
        if (buyer == null) {
            OFFERED.get().remove(at.id);
            return;
        }
        if (RivalCityData.get(server).existing(at.id, at.holder.id()).map(CityStanding::loyalty).orElse(100) < w.sellsItself()) sell(server, at, buyer);
        else if (!OFFERED.get().add(at.id)) refuse(server, at, buyer);
        else offer(server, at, buyer);
    }

    /** The rival nation that leads a bar, if one does and not another town. */
    private static Optional<UUID> rival(MinecraftServer server, CityRace race, Bar bar) {
        return race.lead(bar).map(CityRace.Lead::who).filter(w -> TownSavedData.get(server).get(w).isEmpty());
    }

    /** The city that speaks for the nation that may buy a city now. */
    private static Optional<UUID> buyer(MinecraftServer server, UUID city) {
        CityRace race = RivalCityData.get(server).race(city);
        return rival(server, race, Bar.TRADE).filter(w -> race.at(Bar.TRADE, w) >= CityRace.FULL).map(w -> Civilizations.all(server).stream().filter(c -> c.id().equals(w)).map(dev.primordia.core.civ.rival.Civilization::capital).findFirst().orElse(w))
                .filter(id -> RivalCityData.get(server).get(id).isPresent() && RivalActs.free(server, id));
    }

    /** What a town is paid for a city: what the town would have to pay for one like it of a nation its size. */
    static int price(MinecraftServer server, Target at) {
        return (int) Math.round(dev.primordia.core.civ.rival.CityPrice.price(at.city.buildings().size(), at.city.count(dev.primordia.core.civ.TownBuilding.WATCHTOWER), 1 + RivalCities.held(server, at.holder), 0));
    }

    private static void offer(MinecraftServer server, Target at, UUID buyer) {
        String name = Races.name(server, Races.nation(server, buyer)).orElse("?"), pays = Money.text(price(server, at)).getString();
        for (UUID m : RivalCities.members(server, at.holder)) {
            ServerPlayer p = server.getPlayerList().getPlayer(m);
            if (p == null) continue;
            Notify.alert(p, "civ.rival_moves.offer", name, pays, at.name());
            if (Dealings.may(p, at.holder)) p.sendSystemMessage(Dealings.button("civ.dealings.offer_accept", "/town sale " + at.id + " true", Notify.text("civ.rival_moves.sell_hover", pays, at.name()))
                    .append(" ").append(Dealings.button("civ.dealings.offer_refuse", "/town sale " + at.id + " false", Notify.text("civ.rival_moves.keep_hover", at.name(), -MoveTuning.now().refusedLoyalty(), name, -MoveTuning.now().refusedStanding()))));
        }
    }

    private static int command(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        return answer(ctx.getSource().getPlayerOrException(), UuidArgument.getUuid(ctx, "city"), BoolArgumentType.getBool(ctx, "sell")) ? 1 : 0;
    }

    /** The leader or a steward answers an offer for a city. Returns whether there was one. */
    public static boolean answer(ServerPlayer p, UUID city, boolean sell) {
        MinecraftServer server = p.server;
        Town t = RivalCities.townOf(server, p.getUUID()).orElse(null);
        Target at = target(server, city).filter(x -> x.city != null && t != null && x.holder.id().equals(t.id())).orElse(null);
        UUID buyer = at == null || !OFFERED.get().contains(city) ? null : buyer(server, city).orElse(null);
        if (buyer == null || !Dealings.may(p, t)) {
            Notify.bar(p, Notify.Tone.NOTE, "civ.dealings.offer_none");
            return false;
        }
        if (sell) sell(server, at, buyer);
        else refuse(server, at, buyer);
        return true;
    }

    private static void sell(MinecraftServer server, Target at, UUID buyer) {
        int pays = price(server, at);
        taken(server, at, buyer, Bar.TRADE);
        Money.earnFund(server, at.holder.id(), pays, MoneyRules.CITY);
        RivalActs.tell(server, at.holder, Notify.text("civ.rival_moves.paid", Money.text(pays)).withStyle(ChatFormatting.GREEN));
    }

    private static void refuse(MinecraftServer server, Target at, UUID buyer) {
        MoveTuning w = MoveTuning.now();
        RivalCityData data = RivalCityData.get(server);
        UUID nation = Races.nation(server, buyer);
        OFFERED.get().remove(at.id);
        RivalCities.addLoyalty(server, at.id, at.holder.id(), w.refusedLoyalty(), LoyaltySource.PUSHBACK);
        RivalCities.addRelation(server, buyer, at.holder.id(), w.refusedStanding(), "you would not sell it a city");
        data.setRace(at.id, data.race(at.id).set(Bar.TRADE, nation, w.after() * CityRace.POINT));
        RivalActs.tell(server, at.holder, Notify.text("civ.rival_moves.refused", Races.name(server, nation).orElse("?"), at.name(), -w.refusedLoyalty(), -w.refusedStanding()).withStyle(ChatFormatting.YELLOW));
    }

    /** The lit pips of a place's Mood. */
    static int lit(MinecraftServer server, UUID target) { return TownMood.lit(mood(server, target)); }

    // ---- for tests -----------------------------------------------------------------------------------------------

    /** The same as if they had got there. */
    public static boolean forTestsLand(MinecraftServer server, RivalCity c, UUID target, Move m) { return decide(server, c, target(server, target).orElseThrow(), m); }

    public static void forTestsDawn(MinecraftServer server) { dawn(server); }
}
