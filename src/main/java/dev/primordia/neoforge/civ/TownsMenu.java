package dev.primordia.neoforge.civ;

import dev.primordia.core.civ.PlayerTrade;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.TownDiplomacy;
import dev.primordia.core.civ.TownRoles;
import dev.primordia.core.civ.TownStyle;
import dev.primordia.core.civ.influence.InfluenceRules;
import dev.primordia.core.civ.rival.CityStanding;
import dev.primordia.core.civ.rival.CityWays;
import dev.primordia.core.civ.rival.RivalTrait;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.rival.RivalCityRules;
import dev.primordia.core.civ.rival.TradeRoute;
import dev.primordia.core.faction.Relation;
import dev.primordia.core.faction.Stance;
import dev.primordia.core.sim.Resource;
import dev.primordia.neoforge.civ.influence.Influence;
import dev.primordia.neoforge.civ.rival.CityRequests;
import dev.primordia.neoforge.civ.rival.Governors;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.civ.rival.RivalCityData;
import dev.primordia.neoforge.civ.rival.RivalCityWorld;
import dev.primordia.neoforge.civ.rival.TradeRoutes;
import dev.primordia.neoforge.network.Net;
import dev.primordia.neoforge.network.OpenTownsPayload;
import dev.primordia.neoforge.network.OpenTownsPayload.Action;
import dev.primordia.neoforge.network.OpenTownsPayload.Entry;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * The "Other towns" menu (0.26 playtest: "this menu should be more interactive, like about the inviting feast thing
 * too"). One screen for every rival city and player town yours has met, opened from the Town Hall's Towns button,
 * {@code /town towns}, a rival city's Hall or another team's Hall. It replaces the readout list and the "[Invite ...]"
 * chat button: what can be done about a city or town is a button on its card, and a button that can't be used now is
 * sent disabled with the reason.
 */
public final class TownsMenu {
    private TownsMenu() {}

    /** Button ids, as {@link #act} takes them. */
    public static final String INVITE = "invite", UNINVITE = "uninvite", ROUTE = "route", FOCUS = "focus", MODE = "mode",
            WAYS = "ways", WAYS_BACK = "ways_back",
            TRADE = "trade", ALLY = "ally", UNALLY = "unally", DENOUNCE = "denounce", WITHDRAW = "withdraw";

    public static void open(ServerPlayer p) {
        open(p, "");
    }

    /** Opens the menu with {@code focus} (a city's or town's id) selected. */
    public static void open(ServerPlayer p, String focus) {
        open(p, focus, false);
    }

    /** {@link #open(ServerPlayer, String)}; with {@code choosing}, the focused city's buttons are the ways it could be given. */
    public static void open(ServerPlayer p, String focus, boolean choosing) {
        Optional<OpenTownsPayload> v = view(p, focus, choosing);
        if (v.isEmpty()) { Notify.bar(p, Notify.Tone.NOTE, "civ.diplomacy.found_first"); return; }
        Net.send(p, v.get());
    }

    /** What the menu shows this player, or empty without a town. */
    public static Optional<OpenTownsPayload> view(ServerPlayer p, String focus) {
        return view(p, focus, false);
    }

    public static Optional<OpenTownsPayload> view(ServerPlayer p, String focus, boolean choosing) {
        MinecraftServer server = p.server;
        Optional<Town> mine = RivalCities.townOf(server, p.getUUID());
        if (mine.isEmpty()) return Optional.empty();
        Town t = mine.get();
        boolean leads = Roles.may(server, t, p.getUUID(), TownRoles.Act.LEAD);
        TownDiplomacy.Mode mode = Diplomacy.mode(server, t.id());
        Optional<TownDiplomacy.Mode> pending = Diplomacy.Data.get(server).pending(t.id());

        List<Action> header = new ArrayList<>();
        if (leads) {
            TownDiplomacy.Mode other = mode == TownDiplomacy.Mode.PEACEFUL ? TownDiplomacy.Mode.OPEN : TownDiplomacy.Mode.PEACEFUL;
            Optional<String> no = Diplomacy.modeRefusal(server, t.id(), other);
            header.add(new Action(MODE + ":" + other.name().toLowerCase(), "Set the town " + other.displayName, no.orElse(other == TownDiplomacy.Mode.OPEN
                    ? "Open towns may war with other Open towns. It takes " + TownDiplomacy.MODE_DELAY_DAYS + " online days."
                    : "Peaceful towns cannot be warred on and cannot war. It takes " + TownDiplomacy.MODE_DELAY_DAYS + " online days."), no.isEmpty()));
        }

        List<Entry> entries = new ArrayList<>();
        List<UUID> guests = Influence.guests(server, t.id());
        RivalCityData data = RivalCityData.get(server);
        long online = TownSavedData.get(server).onlineDays(t.id());
        List<String> guestNames = new ArrayList<>();
        for (UUID id : data.atlas(t.id())) {
            Optional<RivalCity> c = data.get(id);
            if (c.isEmpty()) continue;
            CityStanding s = data.standing(id, t.id(), online);
            if (!s.met() && !s.holds()) continue; // a city that joined unmet is still yours to run
            if (guests.contains(id)) guestNames.add(c.get().name());
            entries.add(city(p, t, c.get(), s, online, guests.contains(id), choosing && id.toString().equals(focus)));
        }
        Set<UUID> met = new LinkedHashSet<>(data.metTowns(t.id()));
        for (Town o : TownSavedData.get(server).all()) if (Diplomacy.met(server, t.id(), o.id())) met.add(o.id());
        met.remove(t.id());
        for (UUID id : met) TownSavedData.get(server).get(id).ifPresent(o -> entries.add(town(server, t, o, leads)));

        String guestLine = guestNames.isEmpty() ? "No guests of honour for your next festival yet (up to " + InfluenceRules.MAX_GUESTS + ")."
                : "Guests of honour at your next festival: " + String.join(", ", guestNames) + ".";
        return Optional.of(new OpenTownsPayload(t.name(), mode.displayName, pending.map(m -> m.displayName).orElse(""), header, entries,
                focus == null ? "" : focus, guestLine));
    }

    private static Entry city(ServerPlayer p, Town t, RivalCity c, CityStanding s, long online, boolean guest, boolean choosing) {
        MinecraftServer server = p.server;
        int relation = RivalCities.relation(server, c, t);
        boolean open = TradeRoutes.isOpen(server, c.id(), t.id());
        boolean free = t.style() == TownStyle.MERCANTILE;
        String held = s.held().map(h -> "Yours (" + h.kind().displayName.toLowerCase() + ")").orElse("");
        List<String> lines = new ArrayList<>();
        lines.add(c.trait().description);
        List<String> wants = new ArrayList<>();
        for (String w : c.wants()) wants.add(RivalCityWorld.itemName(w));
        lines.add((wants.isEmpty() ? "" : "Wants " + String.join(", ", wants) + ". ") + "Sells " + RivalCityWorld.itemName(c.speciality()) + ".");
        lines.add(open ? "Trade route: " + TradeRoute.describe(TradeRoutes.grade(server, c.id(), t), TradeRoutes.doneToday(server, c.id(), t.id())) + "."
                : "No trade route yet.");
        if (s.holds()) {
            lines.add("Its ways: " + c.trait().displayName + ". It " + CityWays.gives(c.trait()) + "."
                    + (c.founded() != c.trait() ? " Its streets still stand as its " + c.founded().displayName + " founders built them." : ""));
            lines.add(Governors.line(s, online) + ".");
            CityRequests.line(server, c, t).ifPresent(lines::add);
        } else if (guest) lines.add("A guest of honour at your next festival.");
        lines.add("Your Atlas shows its place, its routes and how to win it.");

        List<Action> acts = new ArrayList<>();
        if (choosing && s.holds()) {
            // The chooser: one button for each way of life the city could take, and one to leave it be.
            long rested = Governors.waysRested(s, online);
            for (RivalTrait to : CityWays.CHOICES) {
                if (to == c.trait()) continue;
                Optional<CityWays.Refusal> no = Governors.waysRefusal(server, p.getUUID(), t, c, to);
                acts.add(new Action(WAYS + ":" + to.name().toLowerCase(), to.displayName + " (" + CityWays.cost(c.level()) + " wealth)",
                        no.map(r -> CityWays.words(r, c.name(), rested, c.level())).orElse("It " + CityWays.gives(to) + ". The change costs "
                                + CityWays.LOYALTY_DIP + " loyalty at once, and its ways then stay for " + CityWays.REST_DAYS + " days."), no.isEmpty()));
            }
            acts.add(new Action(WAYS_BACK, "Leave its ways", c.name() + " stays " + c.trait().displayName + ".", true));
            return new Entry(c.id().toString(), true, c.name(), c.size().displayName + " · " + c.trait().displayName, held, relation,
                    s.loyalty(), RivalCityRules.JOIN, lines, acts);
        }
        if (!s.holds()) {
            Optional<String> no = Influence.inviteRefusal(server, p.getUUID(), t, c);
            if (guest) acts.add(new Action(UNINVITE, "Withdraw invitation", no.orElse(c.name() + " will no longer be a guest of honour."), no.isEmpty()));
            else acts.add(new Action(INVITE, "Invite to next festival", no.orElse("Guests of honour get a festival's full value. Up to "
                    + InfluenceRules.MAX_GUESTS + "; a newer invitation replaces the oldest."), no.isEmpty()));
        }
        if (!open) {
            Optional<TradeRoute.Refusal> no = TradeRoute.openRefusal(false, relation, c.trait(),
                    TownSavedData.get(server).ledger(t.id()).amount(Resource.WEALTH), free);
            String hint = no.map(r -> r == TradeRoute.Refusal.RELATION
                    ? c.name() + " won't trade yet: relation " + relation + ", it needs above " + c.trait().routeOpensAt() + "."
                    : "Opening a route costs " + TradeRoute.OPEN_COST + " wealth from your town's stockpile.")
                    .orElse("Crates of " + TradeRoute.CRATE + " you bring its market keeper raise the relation and pay your town.");
            acts.add(new Action(ROUTE, free ? "Open trade route (free)" : "Open trade route (" + TradeRoute.OPEN_COST + " wealth)", hint, no.isEmpty()));
        }
        if (s.holds() && Governors.governed(s, online)) {
            var f = Governors.focus(s);
            acts.add(new Action(FOCUS, "Governor: " + f.displayName, "Now it " + f.does + ". Press for the next focus.", true));
        }
        if (s.holds()) acts.add(new Action(WAYS, "Change its ways", "Choose what " + c.name() + " is for. Now it "
                + CityWays.gives(c.trait()) + ".", true));
        return new Entry(c.id().toString(), true, c.name(), c.size().displayName + " · " + c.trait().displayName, !held.isEmpty() ? held
                : guest ? "Guest of honour" : open ? "Trade route" : "", relation, s.loyalty(), RivalCityRules.JOIN, lines, acts);
    }

    private static Entry town(MinecraftServer server, Town me, Town o, boolean leads) {
        Relation r = Diplomacy.relation(server, me.id(), o.id());
        boolean weDenounced = Diplomacy.denounced(server, me.id(), o.id()), theyDenounced = Diplomacy.denounced(server, o.id(), me.id());
        String label = TownDiplomacy.label(r.stance(), weDenounced, theyDenounced);
        boolean open = TownTrade.isOpen(server, me.id(), o.id());
        List<String> lines = new ArrayList<>();
        lines.add("Another team's town. You stand as: " + label + ".");
        lines.add("They want " + TownTrade.wantsLine(server, o.id()) + ".");
        lines.add(open ? "Trade route open: carry crates to their Hall." : "No trade route yet.");

        List<Action> acts = new ArrayList<>();
        if (!open) {
            Optional<PlayerTrade.Refusal> no = PlayerTrade.openRefusal(false, true, r.stance(), false);
            acts.add(new Action(TRADE, "Open trade route", no.isPresent() ? "Not while your towns are at war."
                    : "Crates you bring pay your town wealth, and fill their Market. War closes it.", no.isEmpty()));
        }
        if (leads) {
            if (r.stance() == Stance.ALLIED) acts.add(new Action(UNALLY, "End alliance", "Ends the alliance at once. The meter falls by 25.", true));
            else {
                boolean offered = Diplomacy.Data.get(server).offers.getOrDefault(o.id(), Set.of()).contains(me.id());
                boolean waiting = Diplomacy.Data.get(server).offers.getOrDefault(me.id(), Set.of()).contains(o.id());
                Optional<String> no = waiting ? Optional.of("Your offer waits for their leader.")
                        : TownDiplomacy.allianceRefusal(true, r.stance(), r.meter(), weDenounced || theyDenounced);
                acts.add(new Action(ALLY, offered ? "Accept alliance" : "Offer alliance", no.orElse(offered
                        ? "Allies are welcome on each other's land and hear of each other's raids."
                        : "Both leaders must agree, with the meter at 70 or more."), no.isEmpty()));
                if (weDenounced) acts.add(new Action(WITHDRAW, "Withdraw rivalry", "You no longer call them your rival.", true));
                else if (r.stance() != Stance.WAR) {
                    Optional<String> why = TownDiplomacy.denounceRefusal(true, false, r.stance(),
                            Diplomacy.inTruce(server, me.id(), o.id()));
                    acts.add(new Action(DENOUNCE, "Name rival", why.orElse("Tells both towns that war may come. War itself needs both towns Open and a full day as rivals."),
                            why.isEmpty()));
                }
            }
        }
        return new Entry(o.id().toString(), false, o.name(), "Level " + o.level() + " · " + Diplomacy.mode(server, o.id()).displayName,
                r.stance() == Stance.NEUTRAL && !weDenounced && !theyDenounced ? (open ? "Trade route" : "") : label, r.meter(), -1, 0, lines, acts);
    }

    /** A button pressed: does it (every rule is checked again by the act itself) and sends the menu back. */
    public static boolean act(ServerPlayer p, String target, String action) {
        MinecraftServer server = p.server;
        Optional<Town> mine = RivalCities.townOf(server, p.getUUID());
        if (mine.isEmpty()) return false;
        boolean done;
        if (action.equals(MODE)) {
            done = switch (target) {
                case "open" -> Diplomacy.setMode(p, TownDiplomacy.Mode.OPEN);
                case "peaceful" -> Diplomacy.setMode(p, TownDiplomacy.Mode.PEACEFUL);
                default -> false;
            };
            open(p, "");
            return done;
        }
        UUID id;
        try {
            id = UUID.fromString(target);
        } catch (IllegalArgumentException e) {
            return false;
        }
        Optional<RivalCity> city = RivalCityData.get(server).get(id);
        if (action.equals(WAYS)) { open(p, target, true); return city.isPresent(); }
        if (action.startsWith(WAYS + ":")) {
            RivalTrait to = null;
            for (RivalTrait x : CityWays.CHOICES) if (x.name().equalsIgnoreCase(action.substring(WAYS.length() + 1))) to = x;
            done = to != null && city.isPresent() && Governors.changeWays(p, id, to);
            open(p, target, !done && to != null); // a refused change keeps the chooser up, with its reasons
            return done;
        }
        boolean metCity = city.isPresent() && RivalCityData.get(server).existing(id, mine.get().id()).filter(CityStanding::met).isPresent();
        done = switch (action) {
            case INVITE -> metCity && Influence.invite(p, city.get());
            case UNINVITE -> metCity && Influence.uninvite(p, id);
            case ROUTE -> metCity && TradeRoutes.open(p, id);
            case FOCUS -> metCity && Governors.cycleFocus(server, id, mine.get());
            case TRADE -> TownTrade.open(p, id);
            case ALLY -> Diplomacy.ally(p, id);
            case UNALLY -> Diplomacy.endAlliance(p, id);
            case DENOUNCE -> Diplomacy.denounce(p, id);
            case WITHDRAW -> Diplomacy.withdraw(p, id);
            default -> false;
        };
        open(p, target);
        return done;
    }
}
