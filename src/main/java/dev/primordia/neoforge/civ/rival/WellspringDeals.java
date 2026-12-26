package dev.primordia.neoforge.civ.rival;

import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import dev.primordia.core.civ.ClaimNodes;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.TownRoles;
import dev.primordia.core.civ.WellspringRules;
import dev.primordia.core.civ.WellspringRules.Deal;
import dev.primordia.core.civ.WellspringTuning;
import dev.primordia.core.civ.Wellsprings.Site;
import dev.primordia.core.civ.Wellsprings.State;
import dev.primordia.core.civ.rival.AtlasView;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.vehicle.FleetRules;
import dev.primordia.core.civ.vehicle.FrameStats;
import dev.primordia.core.money.MoneyRules;
import dev.primordia.core.sim.Resource;
import dev.primordia.neoforge.civ.ClaimPosts;
import dev.primordia.neoforge.civ.Roles;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.civ.vehicle.VehicleEntity;
import dev.primordia.neoforge.civ.war.Sieges;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.money.Money;
import dev.primordia.neoforge.network.CityTalkPayload;
import dev.primordia.neoforge.network.Net;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Taking a wellspring without a fight ({@link WellspringRules}): bought from the city that holds it, or its guards bribed, by a
 * trader vehicle or in person at one of the guards; won over by preachers ({@code vehicle.WellspringSermons}); or bought from
 * another town, if that town agrees. Whoever gets one has a Claim Post there from then on, like any other.
 */
public final class WellspringDeals {
    private WellspringDeals() {}

    /** One town's offer for another's wellspring, until the other answers or it lapses. */
    private record Offer(UUID site, UUID buyer, UUID by, int price, long until) {}

    private static final ServerScoped<Map<UUID, Offer>> offers = ServerScoped.of(HashMap::new); // memory-only: an offer stands for minutes and no money has moved
    private static final long OFFER_TICKS = 20 * 60 * 5;
    /** A trader vehicle this near makes a deal in person as good as its own; a town's member this near its post may ask for it. */
    private static final double NEAR = 24;
    private static final String WELL = "well:";

    static void register() {
        NeoForge.EVENT_BUS.addListener((PlayerInteractEvent.EntityInteract e) -> {
            if (!e.getTarget().getPersistentData().getBoolean(WellspringWorld.TAG) || !(e.getEntity() instanceof ServerPlayer p) || !WellspringWorld.stores()) return;
            if (e.getHand() == InteractionHand.MAIN_HAND && e.getTarget() instanceof CreatureEntity g) talk(p, g, null);
            e.setCanceled(true);
            e.setCancellationResult(InteractionResult.SUCCESS);
        });
        // Asked for before the land rules, which let no stranger use a post.
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGH, (PlayerInteractEvent.RightClickBlock e) -> {
            if (!(e.getEntity() instanceof ServerPlayer p) || e.getHand() != InteractionHand.MAIN_HAND || p.isSecondaryUseActive() || !p.getMainHandItem().isEmpty()
                    || !e.getLevel().getBlockState(e.getPos()).is(ClaimPosts.CLAIM_POST.get()) || !WellspringWorld.stores()) return;
            if (!postUsed(p, e.getPos())) return;
            e.setCanceled(true);
            e.setCancellationResult(InteractionResult.SUCCESS);
        });
        NeoForge.EVENT_BUS.addListener((RegisterCommandsEvent e) -> e.getDispatcher().register(Commands.literal("town")
                .then(Commands.literal("wellspring")
                        .then(Commands.literal("offer").executes(WellspringDeals::offer))
                        .then(Commands.literal("sell").executes(c -> answer(c, true)))
                        .then(Commands.literal("refuse").executes(c -> answer(c, false))))));
    }

    private static boolean may(ServerPlayer p, Town t) {
        return Roles.may(p.server, t, p.getUUID(), TownRoles.Act.FUND);
    }

    // ---- with the city that holds one ---------------------------------------------------------------------------

    /** Why a town can't take this wellspring from its city now, whichever way but force, or empty. */
    public static Optional<Component> refusal(MinecraftServer server, Site s, Town t) {
        Optional<RivalCity> c = s.who() == null ? Optional.empty() : RivalCityData.get(server).get(s.who());
        if (!WellspringWorld.stores() || !WellspringWorld.cityOwn(server, s) || c.isEmpty()) return Optional.of(Notify.text("civ.wellsprings.not_a_citys"));
        if (!RivalCityData.get(server).atlas(t.id()).contains(s.who())) return Optional.of(Notify.text("civ.wellsprings.off_atlas", c.get().name()));
        if (Sieges.on(server, s.who()).isPresent()) return Optional.of(Notify.text("civ.wellsprings.besieged", c.get().name()));
        return ClaimPosts.plantRefusal(server, t, s).map(r -> r == ClaimNodes.Refusal.AT_CAP ? Notify.text("civ.wellsprings.at_cap", t.name()) : Notify.text("civ.wellsprings.no_room"));
    }

    /** The same for a deal, which depends on what the city thinks of the town. */
    public static Optional<Component> refusal(MinecraftServer server, Site s, Town t, Deal deal) {
        Optional<Component> no = refusal(server, s, t);
        if (no.isPresent()) return no;
        RivalCity c = RivalCityData.get(server).get(s.who()).orElseThrow();
        return WellspringRules.refusal(deal, c.trait(), RivalCities.relation(server, c, t)).map(r -> switch (r) {
            case DISLIKED -> Notify.text("civ.wellsprings.disliked", c.name(), WellspringTuning.now().buyFrom());
            case PROUD -> Notify.text("civ.wellsprings.proud", c.name());
        });
    }

    /** What is left to pay for it. */
    public static int price(MinecraftServer server, Site s, Town t, Deal deal, boolean inPerson) {
        return WellspringRules.price(deal, RivalCityData.get(server).get(s.who()).orElseThrow().trait(), s.asStore(), cities(server, t), WellspringWorld.Data.get(server).claim(s.id(), t.id()).paid(), inPerson);
    }

    /** The cities a buyer has, its own counted. */
    private static int cities(MinecraftServer server, Town t) {
        return 1 + RivalCityData.get(server).held(t.id());
    }

    /** Money handed over: the city's own stock gets what it sold for, and the guards keep a bribe. */
    public static void paid(MinecraftServer server, Site s, Deal deal, int sum) {
        if (deal == Deal.BUY) RivalCities.payStock(server, s.who(), Resource.WEALTH, sum / WellspringRules.MONEY_A_GOOD);
    }

    /**
     * The town has won it: the city's people leave, and the town's Claim Post goes up. False if there is no room for one now,
     * and then the city keeps it.
     */
    public static boolean take(ServerLevel level, Site s, Town t, String how) {
        MinecraftServer server = level.getServer();
        UUID city = s.who();
        String name = RivalCityData.get(server).get(city).map(RivalCity::name).orElse("The city");
        if (!ClaimPosts.plant(level, t, s)) return false;
        if (how.equals(Deal.BRIBE.id)) {
            WellspringWorld.Data d = WellspringWorld.Data.get(server);
            d.bribed.add(new WellspringWorld.Data.Bribed(city, t.id(), s.kind().id));
            d.setDirty();
        } else if (how.equals("sway")) RivalCities.addRelation(server, city, t.id(), WellspringTuning.now().swayRelation(), "you won a wellspring's people over");
        WellspringWorld.despawn(s.id());
        level.playSound(null, new BlockPos(s.x(), level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, s.x(), s.z()), s.z()),
                PrimordiaSounds.CITY_AGREES.get(), SoundSource.NEUTRAL, 1, 1);
        Notify.eventAll(server, RivalCities.members(server, t), "town", "civ.wellsprings.won." + how, name, s.kind().displayName);
        return true;
    }

    /** Whether one of the town's trader vehicles stands by. */
    private static boolean traderNear(ServerPlayer p, Town t) {
        return !p.serverLevel().getEntitiesOfClass(VehicleEntity.class, p.getBoundingBox().inflate(NEAR),
                v -> t.id().equals(v.town()) && !v.knockedOut() && FleetRules.purpose(v.design()) == FrameStats.Purpose.TRADER).isEmpty();
    }

    /** What a wellspring's guard says and will hear of. */
    private static void talk(ServerPlayer p, CreatureEntity guard, @javax.annotation.Nullable Component first) {
        if (guard.getTarget() != null) return;
        Site s = WellspringWorld.guardedBy(p.server, guard).orElse(null);
        Town t = RivalCities.townOf(p.server, p.getUUID()).orElse(null);
        RivalCity c = s == null || s.who() == null ? null : RivalCityData.get(p.server).get(s.who()).orElse(null);
        if (c == null) return;
        List<Component> notes = new ArrayList<>();
        List<CityTalkPayload.Action> acts = new ArrayList<>();
        notes.add(Notify.text("civ.wellsprings.holds", s.holds(), s.most(), s.kind().good.name().toLowerCase()));
        if (t != null) {
            boolean trader = traderNear(p, t);
            notes.add(Component.literal(AtlasView.leading(WellspringWorld.bars(p.server, s, t.id())) + "."));
            if (!trader) notes.add(Notify.text("civ.wellsprings.no_trader"));
            for (Deal d : Deal.values()) {
                int price = price(p.server, s, t, d, !trader);
                Optional<Component> no = may(p, t) ? refusal(p.server, s, t, d) : Optional.of(Notify.text("civ.dealings.rank", t.name()));
                if (no.isEmpty() && Money.payer(p, t.id(), price).isEmpty()) no = Optional.of(Notify.text("civ.dealings.no_money", Money.text(price)));
                acts.add(new CityTalkPayload.Action(WELL + d.id, Notify.text("civ.wellsprings.ask." + d.id, Money.number(price) + " [money]").getString(),
                        no.orElseGet(() -> Notify.text("civ.wellsprings.ask." + d.id + ".hint", c.name(), WellspringRules.bribeRelation())).getString(), no.isEmpty()));
            }
        }
        Component said = first != null ? first : t == null ? Notify.text("civ.wellsprings.said.stranger", c.name()) : Notify.text("civ.wellsprings.said", c.name(), t.name());
        Net.send(p, new CityTalkPayload(guard.getId(), "", Notify.text("civ.wellsprings.guard", c.name()), said, notes, acts,
                t == null ? 0 : RivalCities.relation(p.server, c, t), t == null ? List.of() : RivalCities.feeling(p.server, c, t)));
    }

    /** A button on a guard's screen. Returns whether it was one. */
    static boolean act(ServerPlayer p, Entity speaker, String action) {
        if (!action.startsWith(WELL)) return false;
        if (!(speaker instanceof CreatureEntity guard) || guard.getTarget() != null) return true;
        for (Deal d : Deal.values())
            if (action.equals(WELL + d.id)) WellspringWorld.guardedBy(p.server, guard).ifPresent(s -> inPerson(p, s, d).ifPresent(no -> talk(p, guard, no)));
        return true;
    }

    /** The leader or a steward pays all of it at once, on the spot. Returns why not, if there is no deal. */
    public static Optional<Component> inPerson(ServerPlayer p, Site s, Deal deal) {
        Town t = RivalCities.townOf(p.server, p.getUUID()).orElse(null);
        if (t == null || !may(p, t)) return Optional.of(Notify.text("civ.dealings.rank", t == null ? "" : t.name()));
        Optional<Component> no = refusal(p.server, s, t, deal);
        if (no.isPresent()) return no;
        if (ClaimPosts.plantSpot(p.serverLevel(), t, s).isEmpty()) return Optional.of(Notify.text("civ.wellsprings.no_room"));
        int price = price(p.server, s, t, deal, !traderNear(p, t));
        if (!Money.payForTown(p, t.id(), price, MoneyRules.WELLSPRING)) return Optional.of(Notify.text("civ.dealings.no_money", Money.text(price)));
        if (!take(p.serverLevel(), s, t, deal.id)) { // the land was looked at just now, so only an add-on forbidding the claim gets here
            Money.earnFund(p.server, t.id(), price, MoneyRules.WELLSPRING);
            return Optional.of(Notify.text("civ.wellsprings.no_room"));
        }
        paid(p.server, s, deal, price);
        return Optional.empty();
    }

    // ---- with another town --------------------------------------------------------------------------------------

    /** A bare hand on a wellspring's post: its own town reads what is in it, another may make an offer for it. */
    private static boolean postUsed(ServerPlayer p, BlockPos pos) {
        Site s = WellspringWorld.at(p.server, p.level().dimension().location().toString(), pos.getX(), pos.getZ()).orElse(null);
        Town t = RivalCities.townOf(p.server, p.getUUID()).orElse(null);
        if (s == null || s.state() != State.TOWN || t == null) return false;
        if (t.id().equals(s.who())) {
            Notify.bar(p, Notify.Tone.NEWS, "civ.wellsprings.post", s.holds(), s.most(), s.kind().good.name().toLowerCase());
            return true;
        }
        Town holder = TownSavedData.get(p.server).get(s.who()).orElse(null);
        if (holder == null) return false;
        int price = WellspringRules.price(s.asStore(), cities(p.server, t));
        p.sendSystemMessage(Notify.text(Notify.Tone.NEWS, "civ.wellsprings.theirs", holder.name(), s.kind().displayName));
        if (may(p, t)) p.sendSystemMessage(button("civ.wellsprings.offer", "/town wellspring offer", Notify.text("civ.wellsprings.offer_hover", Money.text(price), holder.name())));
        return true;
    }

    private static MutableComponent button(String key, String command, Component hover) {
        return Notify.text(key).withStyle(Style.EMPTY.withColor(ChatFormatting.AQUA)
                .withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, command)).withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, hover)));
    }

    private static int offer(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        ServerPlayer p = ctx.getSource().getPlayerOrException();
        Optional<Component> no = offer(p);
        no.ifPresent(c -> Notify.bar(p, c));
        return no.isEmpty() ? 1 : 0;
    }

    /** The leader or a steward offers another town the usual price for the wellspring they stand by. No money moves until it agrees. */
    public static Optional<Component> offer(ServerPlayer p) {
        MinecraftServer server = p.server;
        String dim = p.level().dimension().location().toString();
        Town t = RivalCities.townOf(server, p.getUUID()).orElse(null);
        Site s = WellspringWorld.Data.get(server).all().stream().filter(x -> x.state() == State.TOWN && x.dim().equals(dim) && x.distanceTo(p.getBlockX(), p.getBlockZ()) <= NEAR)
                .findFirst().orElse(null);
        Town holder = s == null ? null : TownSavedData.get(server).get(s.who()).orElse(null);
        if (!WellspringWorld.stores() || t == null || holder == null || holder.id().equals(t.id())) return Optional.of(Notify.text("civ.wellsprings.none_here"));
        if (!may(p, t)) return Optional.of(Notify.text("civ.dealings.rank", t.name()));
        if (ClaimPosts.atCap(server, t)) return Optional.of(Notify.text("civ.wellsprings.at_cap", t.name()));
        int price = WellspringRules.price(s.asStore(), cities(server, t));
        if (Money.payer(p, t.id(), price).isEmpty()) return Optional.of(Notify.text("civ.dealings.no_money", Money.text(price)));
        long now = server.overworld().getGameTime();
        Offer was = offers.get().get(holder.id());
        if (was != null && now < was.until()) return Optional.of(Notify.text("civ.wellsprings.offer_open", holder.name()));
        List<ServerPlayer> able = RivalCities.members(server, holder).stream().map(m -> server.getPlayerList().getPlayer(m)).filter(m -> m != null && may(m, holder)).toList();
        if (able.isEmpty()) return Optional.of(Notify.text("civ.wellsprings.nobody_on", holder.name()));
        offers.get().put(holder.id(), new Offer(s.id(), t.id(), p.getUUID(), price, now + OFFER_TICKS));
        for (ServerPlayer m : able) {
            m.sendSystemMessage(Notify.text(Notify.Tone.NEWS, "civ.wellsprings.offered", t.name(), Money.text(price), s.kind().displayName, s.x(), s.z()));
            m.sendSystemMessage(button("civ.wellsprings.sell", "/town wellspring sell", Notify.text("civ.wellsprings.sell_hover", Money.text(price), holder.name()))
                    .append(" ").append(button("civ.wellsprings.refuse", "/town wellspring refuse", Notify.text("civ.wellsprings.refuse_hover", t.name()))));
        }
        Notify.bar(p, Notify.Tone.NEWS, "civ.wellsprings.asked", holder.name());
        return Optional.empty();
    }

    private static int answer(CommandContext<CommandSourceStack> ctx, boolean sell) throws CommandSyntaxException {
        ServerPlayer p = ctx.getSource().getPlayerOrException();
        Optional<Component> no = answer(p, sell);
        no.ifPresent(c -> Notify.bar(p, c));
        return no.isEmpty() ? 1 : 0;
    }

    /** The holding town's leader or a steward sells, or doesn't. The buyer must still be on and able to pay. */
    public static Optional<Component> answer(ServerPlayer p, boolean sell) {
        MinecraftServer server = p.server;
        Town t = RivalCities.townOf(server, p.getUUID()).orElse(null);
        Offer o = t == null ? null : offers.get().get(t.id());
        if (o == null || server.overworld().getGameTime() >= o.until()) return Optional.of(Notify.text("civ.wellsprings.no_offer"));
        if (!may(p, t)) return Optional.of(Notify.text("civ.dealings.rank", t.name()));
        offers.get().remove(t.id());
        Town buyer = TownSavedData.get(server).get(o.buyer()).orElse(null);
        ServerPlayer by = server.getPlayerList().getPlayer(o.by());
        Site s = WellspringWorld.Data.get(server).get(o.site()).filter(x -> x.state() == State.TOWN && t.id().equals(x.who())).orElse(null);
        if (!sell) {
            if (by != null) Notify.bar(by, Notify.Tone.NOTE, "civ.wellsprings.wont_sell", t.name());
            return Optional.empty();
        }
        if (buyer == null || by == null || s == null || !WellspringWorld.stores() || !may(by, buyer) || Money.payer(by, buyer.id(), o.price()).isEmpty())
            return Optional.of(Notify.text("civ.wellsprings.offer_off"));
        if (!ClaimPosts.handOver(server, t, buyer, s)) return Optional.of(Notify.text("civ.wellsprings.offer_off"));
        Money.payForTown(by, buyer.id(), o.price(), MoneyRules.WELLSPRING);
        Money.earnFund(server, t.id(), o.price(), MoneyRules.WELLSPRING);
        for (Town side : List.of(t, buyer))
            Notify.eventAll(server, RivalCities.members(server, side), "town", "civ.wellsprings.sold", t.name(), buyer.name(), s.kind().displayName, Money.text(o.price()));
        return Optional.empty();
    }
}
