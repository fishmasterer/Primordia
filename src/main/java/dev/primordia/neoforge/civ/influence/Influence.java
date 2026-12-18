package dev.primordia.neoforge.civ.influence;

import dev.primordia.neoforge.util.Notify;

import dev.primordia.api.event.WorldClockEvent;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.TownBuilding;
import dev.primordia.core.civ.influence.InfluenceRules;
import dev.primordia.core.civ.rival.CityStanding;
import dev.primordia.core.civ.rival.HeldKind;
import dev.primordia.core.civ.rival.LoyaltySource;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.rival.RivalCityRules;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.civ.rival.RivalCityData;
import dev.primordia.neoforge.civ.rival.RivalCityWorld;
import dev.primordia.neoforge.tribe.Tribes;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * The Influence route (civilization-win-routes.md section 3), server side: Renown, the landmarks' daily pull, a more
 * renowned rival's pushback, invitations, envoys and what a Kindred city sends home. Visitors are {@link Visitors};
 * festivals are {@link Festivals}. Loyalty only moves through {@link RivalCities#addLoyalty}, tagged by its source.
 */
public final class Influence {
    private Influence() {}

    /** The route's key in each city's progress. */
    public static final String ROUTE = "influence";
    public static final String HONOURED = "honoured", IMPRESSED = "impressed", FESTIVALS = "festivals", MIGRANTS = "migrants",
            ENVOY = "lastEnvoy", LAST_MIGRANT = "lastMigrant";

    public static void register() {
        NeoForge.EVENT_BUS.addListener((WorldClockEvent.NewDay e) -> newDay(e.getServer()));
        NeoForge.EVENT_BUS.addListener(Influence::hallUsed);
        Visitors.register();
        Festivals.register();
    }

    static boolean enabled() {
        return dev.primordia.neoforge.PrimordiaConfig.get(dev.primordia.neoforge.PrimordiaConfig.RIVALS);
    }

    // ---- Renown -----------------------------------------------------------------------------------------------

    /** A town's Renown now: its finished buildings, its level, and the Renown of the Kindred cities it holds. */
    public static InfluenceRules.Renown renown(MinecraftServer server, Town t) {
        List<TownBuilding> done = new ArrayList<>();
        for (TownBuilding.Placed b : TownSavedData.get(server).buildings(t.id())) if (b.done()) done.add(b.kind());
        RivalCityData data = RivalCityData.get(server);
        int kindred = 0;
        for (UUID id : data.atlas(t.id())) {
            Optional<CityStanding> s = data.existing(id, t.id());
            if (s.isPresent() && s.get().held().filter(h -> h.kind() == HeldKind.KINDRED).isPresent())
                kindred += data.get(id).map(c -> InfluenceRules.city(c).total()).orElse(0);
        }
        int cheer = dev.primordia.core.civ.TownEffects.cheer(TownSavedData.get(server).buildings(t.id()),
                dev.primordia.neoforge.civ.Towns.size(server, t).rings);
        return InfluenceRules.town(done, t.level(), cheer, kindred);
    }

    /** A town's Renown total, for the Trade route's Builder check and the ledger. */
    public static int of(MinecraftServer server, UUID town) {
        return TownSavedData.get(server).get(town).map(t -> renown(server, t).total()).orElse(0);
    }

    /** Whether the town has less Renown than this city (a Builder halves the town's influence then). */
    public static boolean lessRenowned(MinecraftServer server, Town t, RivalCity c) {
        return renown(server, t).total() < InfluenceRules.city(c).total();
    }

    /** Whether a rival city within range of {@code c}, not held by the town, has more Renown than the town (3.1). */
    public static boolean outshone(MinecraftServer server, Town t, RivalCity c, int townRenown) {
        RivalCityData data = RivalCityData.get(server);
        for (RivalCity o : data.all()) {
            if (o.id().equals(c.id()) || !o.dim().equals(c.dim())) continue;
            if (!InfluenceRules.inRange(Math.hypot(o.x() - c.x(), o.z() - c.z()))) continue;
            if (data.existing(o.id(), t.id()).map(CityStanding::holds).orElse(false)) continue;
            if (InfluenceRules.city(o).total() > townRenown) return true;
        }
        return false;
    }

    /** The town's landmarks: its finished Temples. */
    public static List<TownBuilding.Placed> landmarks(MinecraftServer server, Town t) {
        List<TownBuilding.Placed> out = new ArrayList<>();
        for (TownBuilding.Placed b : TownSavedData.get(server).buildings(t.id())) if (b.done() && b.kind() == TownBuilding.TEMPLE) out.add(b);
        return out;
    }

    static double distance(Town t, RivalCity c) {
        return Math.hypot(c.x() - t.hall().x(), c.z() - t.hall().z());
    }

    /** A loyalty gain from Influence: halved when outshone, then the trait's multiplier through the shared hook. */
    public static int gain(MinecraftServer server, Town t, RivalCity c, int amount, LoyaltySource source, int townRenown) {
        // A Welcoming tribe's town wins cities by Influence faster (its Tribe mark).
        if (dev.primordia.core.lineage.LineageRules.townMark(t.style()) == dev.primordia.core.lineage.LineageRules.Mark.FRIENDLY)
            amount = (int) Math.round(amount * dev.primordia.core.lineage.LineageRules.TOWN_MARK);
        int v = InfluenceRules.outshine(amount, outshone(server, t, c, townRenown));
        if (v <= 0) return 0;
        return RivalCities.addLoyalty(server, c.id(), t.id(), v, source, townRenown < InfluenceRules.city(c).total());
    }

    // ---- the day ----------------------------------------------------------------------------------------------

    static boolean someoneOn(MinecraftServer server, Town t) {
        for (UUID m : RivalCities.members(server, t)) if (server.getPlayerList().getPlayer(m) != null) return true;
        return false;
    }

    public static void newDay(MinecraftServer server) {
        if (!enabled()) return;
        for (Town t : TownSavedData.get(server).all()) if (someoneOn(server, t)) day(server, t);
    }

    /** One online day for a town: the landmarks pull, more renowned rivals push, Kindred cities send migrants, envoys come. */
    public static void day(MinecraftServer server, Town t) {
        RivalCityData data = RivalCityData.get(server);
        long online = TownSavedData.get(server).onlineDays(t.id());
        int renown = renown(server, t).total();
        int landmarks = landmarks(server, t).size();
        Visitors.clearQueue(t.id());
        for (UUID id : data.atlas(t.id())) {
            Optional<RivalCity> oc = data.get(id);
            Optional<CityStanding> os = data.existing(id, t.id());
            if (oc.isEmpty() || os.isEmpty() || !os.get().met()) continue;
            RivalCity c = oc.get();
            CityStanding s = os.get();
            double d = distance(t, c);
            if (s.holds()) {
                HeldKind kind = s.held().get().kind();
                if (outshone(server, t, c, renown)) {
                    int push = InfluenceRules.pushback(kind == HeldKind.KINDRED);
                    RivalCities.addLoyalty(server, id, t.id(), push, LoyaltySource.PUSHBACK, false);
                }
                if (kind == HeldKind.KINDRED) migrant(server, t, c, data.existing(id, t.id()).orElse(s), online);
                continue;
            }
            if (!InfluenceRules.inRange(d)) continue;
            if (landmarks > 0) {
                int pull = InfluenceRules.landmarkPull(landmarks, d, false);
                if (pull > 0) gain(server, t, c, pull, LoyaltySource.MONUMENT, renown);
            }
            if (s.noVisitorsUntil() <= online)
                Visitors.queue(t.id(), id, InfluenceRules.visitors(id.getMostSignificantBits(), online));
            CityStanding now = data.existing(id, t.id()).orElse(s);
            if (!now.holds() && InfluenceRules.envoy(now.loyalty(), now.progress(ROUTE, HONOURED)) && now.progress(ROUTE, ENVOY) == 0) {
                RivalCities.putProgress(server, id, t.id(), ROUTE, ENVOY, (int) Math.max(1, online));
                tell(server, t, Notify.text("civ.influence.sends_envoy_hold_festival", c.name(), c.name()).withStyle(ChatFormatting.GOLD));
            }
        }
    }

    /** A Kindred city sends a citizen every 2 online days, up to 6, when the tribe has room. */
    static void migrant(MinecraftServer server, Town t, RivalCity c, CityStanding s, long online) {
        int sent = s.progress(ROUTE, MIGRANTS);
        long last = s.progress().getOrDefault(ROUTE, java.util.Map.of()).containsKey(LAST_MIGRANT)
                ? s.progress(ROUTE, LAST_MIGRANT) : s.held().get().since();
        if (!InfluenceRules.migrantDue(online, last, sent)) return;
        if (!Tribes.migrant(server, t.id())) return;
        RivalCities.putProgress(server, c.id(), t.id(), ROUTE, MIGRANTS, sent + 1);
        RivalCities.putProgress(server, c.id(), t.id(), ROUTE, LAST_MIGRANT, (int) online);
        tell(server, t, Notify.text("civ.influence.migrant_from_has_joined", c.name(), t.name()).withStyle(ChatFormatting.GREEN));
    }

    static void tell(MinecraftServer server, Town t, Component msg) {
        for (UUID m : RivalCities.members(server, t)) {
            ServerPlayer p = server.getPlayerList().getPlayer(m);
            if (p != null) dev.primordia.neoforge.util.Notify.event(p, "town", msg);
        }
    }

    // ---- invitations ------------------------------------------------------------------------------------------

    /** Sneak-using a rival city's Hall invites it to your next festival, in person (3.3 step 2); a plain use says how. */
    static void hallUsed(PlayerInteractEvent.RightClickBlock e) {
        if (!(e.getEntity() instanceof ServerPlayer p) || e.getHand() != net.minecraft.world.InteractionHand.MAIN_HAND) return;
        if (!enabled() || !e.getLevel().getBlockState(e.getPos()).is(RivalCityWorld.RIVAL_HALL.get())) return;
        Optional<RivalCity> c = cityNear(p);
        Optional<Town> t = RivalCities.townOf(p.server, p.getUUID());
        if (c.isEmpty() || t.isEmpty()) return;
        InfluenceData.Plan plan = InfluenceData.get(p.server).plan(t.get().id());
        if (plan.guests().contains(c.get().id())) {
            Notify.event(p, "town", "civ.influence.guest_honour_at_next", c.get().name());
            return;
        }
        // No clickable line in chat (playtest, Dec 2026: "why is this in the chat?"): sneak-use the Hall to invite,
        // and a plain use says so above the hotbar.
        if (p.isShiftKeyDown()) invite(p);
        else Notify.bar(p, Notify.Tone.NOTE, "civ.influence.sneak_to_invite", c.get().name(), InfluenceRules.MAX_GUESTS);
    }

    /** The met city of the player's town whose ground the player stands in. */
    static Optional<RivalCity> cityNear(ServerPlayer p) {
        Optional<Town> t = RivalCities.townOf(p.server, p.getUUID());
        if (t.isEmpty()) return Optional.empty();
        RivalCityData data = RivalCityData.get(p.server);
        String dim = p.level().dimension().location().toString();
        for (UUID id : data.atlas(t.get().id())) {
            Optional<RivalCity> c = data.get(id);
            if (c.isEmpty() || !c.get().dim().equals(dim)) continue;
            if (Math.hypot(p.getX() - c.get().x(), p.getZ() - c.get().z()) <= RivalCityRules.MEET_RANGE) return c;
        }
        return Optional.empty();
    }

    /** Invites the city the player stands in as a guest of honour. The oldest invitation gives way past two. */
    public static boolean invite(ServerPlayer p) {
        Optional<Town> t = RivalCities.townOf(p.server, p.getUUID());
        if (t.isEmpty()) { Notify.bar(p, Notify.Tone.DANGER, "civ.influence.found_town_first"); return false; }
        if (!dev.primordia.neoforge.civ.Roles.check(p, t.get(), dev.primordia.core.civ.TownRoles.Act.FESTIVAL)) return false;
        RivalCities.meet(p);
        Optional<RivalCity> c = cityNear(p);
        if (c.isEmpty()) {
            Notify.bar(p, Notify.Tone.DANGER, "civ.influence.invitations_are_delivered_in");
            return false;
        }
        long online = TownSavedData.get(p.server).onlineDays(t.get().id());
        CityStanding s = RivalCityData.get(p.server).standing(c.get().id(), t.get().id(), online);
        if (s.holds()) {
            Notify.bar(p, Notify.Tone.NOTE, "civ.influence.already_answers", c.get().name());
            return false;
        }
        InfluenceData data = InfluenceData.get(p.server);
        InfluenceData.Plan plan = data.plan(t.get().id());
        List<UUID> guests = new ArrayList<>(plan.guests());
        if (!guests.contains(c.get().id())) {
            guests.add(c.get().id());
            while (guests.size() > InfluenceRules.MAX_GUESTS) guests.remove(0);
        }
        data.put(t.get().id(), plan.withGuests(guests));
        Notify.event(p, "town", "civ.influence.will_come_next_festival", c.get().name());
        return true;
    }

    static MutableComponent button(String text, String command, String hover) {
        return Component.literal(text).withStyle(s -> s.withColor(ChatFormatting.AQUA)
                .withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, command))
                .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, Component.literal(hover))));
    }
}
