package dev.primordia.neoforge.civ.act;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.primordia.core.civ.SpireRules;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.TownRoles;
import dev.primordia.core.civ.act.ActVote;
import dev.primordia.core.civ.act.GrandAct;
import dev.primordia.core.civ.act.GrandActRules;
import dev.primordia.core.civ.act.GrandActTuning;
import dev.primordia.core.civ.rival.Bar;
import dev.primordia.core.civ.rival.CityRace;
import dev.primordia.core.civ.rival.CityStanding;
import dev.primordia.core.civ.rival.HeldKind;
import dev.primordia.core.civ.rival.LoyaltySource;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.CityShape;
import dev.primordia.core.civ.rival.RivalCityRules;
import dev.primordia.core.civ.rival.RoadParties;
import dev.primordia.core.civ.vehicle.PreachRules;
import dev.primordia.core.civ.war.SiegeRules;
import dev.primordia.core.lineage.LineageRules;
import dev.primordia.core.lineage.LineageRules.Mark;
import dev.primordia.core.moment.ActBeats;
import dev.primordia.core.money.Bank;
import dev.primordia.core.money.MoneyRules;
import dev.primordia.core.tribe.TribeMember;
import dev.primordia.neoforge.PrimordiaConfig;
import dev.primordia.neoforge.civ.Moods;
import dev.primordia.neoforge.civ.Roles;
import dev.primordia.neoforge.civ.Spire;
import dev.primordia.neoforge.civ.TownLooks;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.civ.rival.CityLooks;
import dev.primordia.neoforge.civ.rival.CityMoments;
import dev.primordia.neoforge.civ.rival.FreeCities;
import dev.primordia.neoforge.civ.rival.RivalActs;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.civ.rival.RivalCityData;
import dev.primordia.neoforge.civ.rival.RivalRoads;
import dev.primordia.neoforge.civ.rival.TradeDeals;
import dev.primordia.neoforge.civ.vehicle.GiantSongs;
import dev.primordia.neoforge.civ.vehicle.VehicleEntity;
import dev.primordia.neoforge.civ.vehicle.Vehicles;
import dev.primordia.neoforge.civ.war.SiegeActs;
import dev.primordia.neoforge.civ.war.Sieges;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.money.Money;
import dev.primordia.neoforge.network.Net;
import dev.primordia.neoforge.save.SaveFormats;
import dev.primordia.neoforge.save.WorldCodecs;
import dev.primordia.neoforge.save.WorldStore;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.neoforge.stage.Lineage;
import dev.primordia.neoforge.tribe.TribeSavedData;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.UnaryOperator;

/**
 * The grand acts of a town (docs/grand-acts.md; rules in {@link GrandActRules}): called from anywhere by the leader
 * or a steward, paid as any town purchase is, and each at rest for some of the town's online days after. A rival city that
 * no town holds can be struck at any time. One the town itself besieges is struck when that siege is being fought, and the
 * act is paid back if it never is. A last act takes the cities on the
 * town's Atlas that nobody holds, once ever, and only if the members online vote for it ({@link ActVote}). None can reach a city another
 * town holds except through a siege in a war for it, and none touches a player's town at all.
 */
public final class GrandActs {
    private GrandActs() {}

    /** How near the Hall a Quiet Day reaches, in blocks. */
    private static final int QUIET_RANGE = 64;

    /** Each town's vote on a last act. */
    private static final ServerScoped<Map<UUID, ActVote>> votes = ServerScoped.of(() -> new HashMap<>()); // memory-only: a restart drops the vote, and nothing was paid

    public static void register() {
        WorldClock.every(20, GrandActs::tick);
        WorldClock.every(200, GrandActs::news);
        NeoForge.EVENT_BUS.addListener((RegisterCommandsEvent e) -> e.getDispatcher().register(Commands.literal("town")
                .then(Commands.literal("act").executes(c -> list(c.getSource().getPlayerOrException()) ? 1 : 0)
                        .then(Commands.argument("act", StringArgumentType.word()).executes(c -> command(c, ""))
                                .then(Commands.argument("target", StringArgumentType.word()).executes(c -> command(c, StringArgumentType.getString(c, "target"))))))
                .then(Commands.literal("vote").executes(GrandActs::card)
                        .then(Commands.literal("yes").executes(c -> answer(c, true)))
                        .then(Commands.literal("no").executes(c -> answer(c, false))))));
    }

    public static boolean enabled() {
        return PrimordiaConfig.get(PrimordiaConfig.RIVALS) && PrimordiaConfig.get(PrimordiaConfig.GRAND_ACTS);
    }

    // ---- what is kept ------------------------------------------------------------------------------------------

    /** An act that was paid for and waits for the siege of a city to be fought. */
    public record Waiting(GrandAct act, UUID city, int paid) {}

    /** The last act a town used, and the world day it did. */
    public record Used(GrandAct act, long day) {}

    /** An act that is still at work: on a city until a day of the world's, or, for Hard Hulls, on the town until a tick of its clock. */
    public record Running(GrandAct act, Optional<UUID> city, long until) {}

    /**
     * @param ready    the town's online day each act may be called again
     * @param voteFrom the town's online day the next vote may be called
     * @param told     the acts its members have been told they earned
     * @param running  the acts still at work
     * @param past     the marks of each member's earlier stages, as last seen while they were on
     */
    public record TownActs(Map<GrandAct, Long> ready, List<Waiting> waiting, Optional<Used> last, long voteFrom, List<GrandAct> told,
                           List<Running> running, Map<UUID, List<Mark>> past) {
        static final TownActs NONE = new TownActs(Map.of(), List.of(), Optional.empty(), 0, List.of(), List.of(), Map.of());

        TownActs withReady(Map<GrandAct, Long> r) { return new TownActs(r, waiting, last, voteFrom, told, running, past); }
        TownActs withWaiting(List<Waiting> w) { return new TownActs(ready, List.copyOf(w), last, voteFrom, told, running, past); }
        TownActs withLast(Used u) { return new TownActs(ready, waiting, Optional.of(u), voteFrom, told, running, past); }
        TownActs withVoteFrom(long d) { return new TownActs(ready, waiting, last, d, told, running, past); }
        TownActs withTold(List<GrandAct> t) { return new TownActs(ready, waiting, last, voteFrom, List.copyOf(t), running, past); }
        TownActs withRunning(List<Running> r) { return new TownActs(ready, waiting, last, voteFrom, told, List.copyOf(r), past); }
        TownActs withPast(Map<UUID, List<Mark>> p) { return new TownActs(ready, waiting, last, voteFrom, told, running, Map.copyOf(p)); }
    }

    public static final class Data extends WorldStore<Map<UUID, TownActs>> {
        public static final String NAME = "primordia_grand_acts";
        private static final Codec<GrandAct> ACT = WorldCodecs.byId(GrandAct::byId, a -> a.id, "grand act");
        private static final Codec<Waiting> WAITING = RecordCodecBuilder.create(i -> i.group(
                ACT.fieldOf("Act").forGetter(Waiting::act),
                WorldCodecs.UUID.fieldOf("City").forGetter(Waiting::city),
                WorldCodecs.field(Codec.INT, "Paid", 0).forGetter(Waiting::paid)
        ).apply(i, Waiting::new));
        private static final Codec<Used> USED = RecordCodecBuilder.create(i -> i.group(
                ACT.fieldOf("Act").forGetter(Used::act),
                WorldCodecs.field(Codec.LONG, "Day", 0L).forGetter(Used::day)
        ).apply(i, Used::new));
        private static final Codec<Mark> MARK = WorldCodecs.byId(Mark::parse, Mark::name, "lineage mark");
        private static final Codec<Running> RUNNING = RecordCodecBuilder.create(i -> i.group(
                ACT.fieldOf("Act").forGetter(Running::act),
                WorldCodecs.optional(WorldCodecs.UUID, "City").forGetter(Running::city),
                WorldCodecs.field(Codec.LONG, "Until", 0L).forGetter(Running::until)
        ).apply(i, Running::new));
        private static final Codec<TownActs> TOWN = RecordCodecBuilder.create(i -> i.group(
                WorldCodecs.field(WorldCodecs.map(ACT, Codec.LONG), "Ready", Map.of()).forGetter(TownActs::ready),
                WorldCodecs.field(WorldCodecs.list(WAITING), "Waiting", List.of()).forGetter(TownActs::waiting),
                WorldCodecs.optional(USED, "Last").forGetter(TownActs::last),
                WorldCodecs.field(Codec.LONG, "VoteFrom", 0L).forGetter(TownActs::voteFrom),
                WorldCodecs.field(WorldCodecs.list(ACT), "Told", List.of()).forGetter(TownActs::told),
                WorldCodecs.field(WorldCodecs.list(RUNNING), "Running", List.of()).forGetter(TownActs::running),
                WorldCodecs.field(WorldCodecs.map(WorldCodecs.UUID_TEXT, WorldCodecs.list(MARK)), "Past", Map.of()).forGetter(TownActs::past)
        ).apply(i, TownActs::new));
        static final Codec<Map<UUID, TownActs>> CODEC = RecordCodecBuilder.<Map<UUID, TownActs>>create(i -> i.group(
                WorldCodecs.field(WorldCodecs.map(WorldCodecs.UUID_TEXT, TOWN), "Towns", Map.of()).forGetter(m -> m)
        ).apply(i, m -> m));
        public static final Kind<Map<UUID, TownActs>, Data> KIND = WorldStore.kind(NAME, SaveFormats.GRAND_ACTS, CODEC, Map::of, Data::new);
        public static final Factory<Data> FACTORY = KIND.factory();

        private Data(Map<UUID, TownActs> towns) {
            super(KIND, towns);
        }

        public static Data get(MinecraftServer server) {
            return KIND.get(server);
        }
    }

    public static TownActs of(MinecraftServer server, UUID town) {
        return Data.get(server).get().getOrDefault(town, TownActs.NONE);
    }

    private static void change(MinecraftServer server, UUID town, UnaryOperator<TownActs> f) {
        Data.get(server).update(m -> WorldCodecs.with(m, town, f.apply(m.getOrDefault(town, TownActs.NONE))));
    }

    public static void forget(MinecraftServer server, UUID town) {
        votes.get().remove(town);
        Data.get(server).update(m -> WorldCodecs.without(m, town));
    }

    static long online(MinecraftServer server, UUID town) {
        return TownSavedData.get(server).onlineDays(town);
    }

    // ---- who may call what -------------------------------------------------------------------------------------

    /** The Atlas cities the town holds itself, and how each was won, as its Spire's banners show them. */
    public static GrandActRules.Held held(MinecraftServer server, Town t) {
        List<Optional<Bar>> won = new ArrayList<>();
        // One that another city took in flies a banner, but is no city of its own.
        for (Spire.Banner b : Spire.banners(server, t)) if (b.hook() == SpireRules.Hook.OWN && RivalActs.Data.get(server).absorbedBy(b.city()).isEmpty()) won.add(switch (b.mark()) {
            case COIN -> Optional.of(Bar.TRADE);
            case LANTERN -> Optional.of(Bar.SWAY);
            case BLADE -> Optional.of(Bar.FORCE);
            case PLAIN -> Optional.<Bar>empty();
        });
        return GrandActRules.Held.of(won);
    }

    /**
     * The marks the town's people earned in earlier stages, and the one its style stands for. The leader's count at once.
     * Anyone else's count from the first dawn they are on as a member, so nobody lends a town their past for a minute.
     */
    public static Set<Mark> marks(MinecraftServer server, Town t) {
        Set<Mark> out = EnumSet.of(LineageRules.townMark(t.style()));
        Map<UUID, List<Mark>> past = of(server, t.id()).past();
        for (UUID id : RivalCities.members(server, t)) {
            ServerPlayer m = server.getPlayerList().getPlayer(id);
            if (m != null && id.equals(t.leader())) out.addAll(marks(m));
            out.addAll(past.getOrDefault(id, List.of()));
        }
        return out;
    }

    private static List<Mark> marks(ServerPlayer p) {
        return Lineage.rows(p).stream().map(LineageRules.Row::mark).toList();
    }

    public static MutableComponent name(GrandAct act) {
        return Notify.text("civ.acts.name." + act.id);
    }

    /** Whether a vote on a last act is open in a town. */
    static boolean voting(UUID town) { return votes.get().containsKey(town); }

    /** Whether nothing but its price stands between the town and an act. */
    public static boolean ready(MinecraftServer server, Town t, GrandAct act) {
        return refusal(server, t, act).isEmpty();
    }

    /** Why the town can't call the act now, whoever asks; empty if it can. */
    static Optional<MutableComponent> refusal(MinecraftServer server, Town t, GrandAct act) {
        if (!enabled()) return Optional.of(Notify.text("civ.acts.off"));
        TownActs acts = of(server, t.id());
        if (act.last()) {
            if (acts.last().isPresent()) return Optional.of(Notify.text("civ.acts.last_used", name(acts.last().get().act())));
            if (Spire.raised(server, t.id())) return Optional.of(Notify.text("civ.acts.raised"));
        }
        Optional<GrandActRules.Need> need = GrandActRules.lacks(act, held(server, t), marks(server, t));
        if (need.isPresent()) return Optional.of(switch (need.get()) {
            case PAST -> Notify.text("civ.acts.need_past", act.past.get(0).displayName, Lineage.stageTitle(act.past.get(0).stage));
            case CITIES -> Notify.text("civ.acts.need_cities", act.cities());
            case ROUTE -> Notify.text("civ.acts.need_route", act.route.displayName);
            case MOST -> Notify.text("civ.acts.need_most", act.route.displayName);
        });
        long today = online(server, t.id());
        for (Waiting w : acts.waiting()) if (w.act() == act) return Optional.of(Notify.text("civ.acts.waits", city(server, w.city())));
        long rest = GrandActRules.rest(act, acts.ready(), today);
        if (rest > 0) return Optional.of(Notify.text("civ.acts.rests", rest));
        if (act.last()) {
            if (votes.get().containsKey(t.id())) return Optional.of(Notify.text("civ.acts.voting"));
            if (acts.voteFrom() > today) return Optional.of(Notify.text("civ.acts.vote_again", acts.voteFrom() - today));
        }
        if (act.kind != GrandAct.Kind.HOME && targets(server, t, act).isEmpty()) return Optional.of(Notify.text("civ.acts.no_target." + act.kind.name().toLowerCase(java.util.Locale.ROOT)));
        return Optional.empty();
    }

    private static String city(MinecraftServer server, UUID city) {
        return RivalCityData.get(server).get(city).map(RivalCity::name).orElse("?");
    }

    /** The cities an act can be used on now; for a last act, all it would take. */
    public static List<RivalCity> targets(MinecraftServer server, Town t, GrandAct act) {
        return switch (act.kind) {
            case HOME -> List.of();
            case CITY -> {
                List<RivalCity> out = new ArrayList<>(act.siege ? SiegeActs.targets(server, t.id(), act) : List.of());
                for (RivalCity c : unheld(server, t)) if (!out.contains(c) && open(server, t, c, act)) out.add(c);
                yield out;
            }
            case LAST -> unheld(server, t);
        };
    }

    /** Whether an act has anything to do at a city that nobody holds, siege or none. */
    private static boolean open(MinecraftServer server, Town t, RivalCity c, GrandAct act) {
        if (!c.placed() || !RivalCityData.get(server).existing(c.id(), t.id()).map(CityStanding::met).orElse(false)) return false;
        // Its walls are being fought over: these fall when the fighting starts, or not at all.
        if (act.siege && act != GrandAct.BROKEN_GATES && Sieges.on(server, c.id()).isPresent()) return false;
        return switch (act) {
            case GOLDEN_WEEK -> goldenGain(server, t, c) > 0;
            case GOOD_WORD -> RivalCities.relation(server, c, t) < GrandActTuning.now().whole("good_word_relation");
            case STONEFALL -> CityLooks.standing(server, c) > 0;
            default -> !runs(server, act, c.id());
        };
    }

    /**
     * The cities on the town's Atlas that nobody holds, its own or another town's, alone or through the city that took them in.
     * Free cities and Charter cities never count, and neither does one another town besieges now, nor the far cities no stage needs.
     */
    private static List<RivalCity> unheld(MinecraftServer server, Town t) {
        RivalCityData data = RivalCityData.get(server);
        List<RivalCity> out = new ArrayList<>();
        for (UUID id : data.atlas(t.id())) {
            Optional<RivalCity> c = data.get(id);
            if (c.isEmpty() || data.far(t.id()).contains(id) || FreeCities.is(server, id) || data.isCharter(id) || RivalCities.holder(server, id).isPresent()
                    || RivalActs.Data.get(server).absorbedBy(id).flatMap(by -> RivalCities.holder(server, by)).isPresent()
                    || SiegeActs.besiegedByAnother(server, id, t.id())) continue;
            out.add(c.get());
        }
        return out;
    }

    /** What a Golden Week would add to the Trade bar of a city the town has met. */
    static int goldenGain(MinecraftServer server, Town t, RivalCity c) {
        CityStanding s = RivalCityData.get(server).existing(c.id(), t.id()).orElse(null);
        if (s == null || !s.met() || RivalActs.absorbedAway(server, c.id(), t.id())) return 0;
        return golden(server, t, c) - s.bar(Bar.TRADE);
    }

    /** How far the town's Trade bar at a city is after a Golden Week, whoever led it and whatever the city thinks of the town. */
    private static int golden(MinecraftServer server, Town t, RivalCity c) {
        int had = RivalCityData.get(server).existing(c.id(), t.id()).map(s -> s.bar(Bar.TRADE)).orElse(0);
        return Math.min(RivalCityRules.JOIN, had + GrandActTuning.now().whole("golden_week_trade"));
    }

    static int price(MinecraftServer server, Town t, GrandAct act) {
        return act.last() ? GrandActRules.lastPrice(act, Math.max(1, targets(server, t, act).size())) : act.price();
    }

    // ---- the pages ---------------------------------------------------------------------------------------------

    /** Opens the row of stones to pick an act from ({@link ActRows}), for a member who asks from the Hall's Towns page or by {@code /town act}. */
    public static boolean list(ServerPlayer p) {
        Optional<Town> t = RivalCities.townOf(p.server, p.getUUID());
        if (t.isEmpty() || !enabled()) return false;
        Net.send(p, ActRows.of(p, t.get()));
        return true;
    }

    /** The lines for a member: every act, and how it stands. */
    public static void lines(Notify.Readout out, ServerPlayer p, Town t) {
        MinecraftServer server = p.server;
        if (!enabled()) return;
        out.line(Notify.text("civ.acts.title"));
        if (votes.get().containsKey(t.id())) out.line(button(Notify.text("civ.acts.see_vote"), "/town vote", Notify.text("civ.acts.voting")));
        for (Bar route : new Bar[]{Bar.FORCE, Bar.SWAY, Bar.TRADE})
            for (GrandAct act : GrandActRules.of(route)) {
                Component how = refusal(server, t, act).orElseGet(() -> Notify.text("civ.acts.ready", Money.text(price(server, t, act))));
                out.line(button(name(act), "/town act " + act.id, Notify.text("civ.acts.what." + act.id, args(act))).append(Component.literal(" ").withStyle(Style.EMPTY)).append(plain(how)));
            }
    }

    /** A line's words after a button: without its click and underline. */
    private static MutableComponent plain(Component c) {
        return c.copy().withStyle(Style.EMPTY.withColor(ChatFormatting.GRAY).withClickEvent(null).withHoverEvent(null));
    }

    private static Object[] args(GrandAct act) {
        GrandActTuning n = GrandActTuning.now();
        return switch (act) {
            case STONEFALL -> new Object[]{n.whole("stonefall_buildings"), Math.round(n.get("stonefall_gate") * 100)};
            case BROKEN_GATES -> new Object[]{n.whole("broken_gates_relation")};
            case HARD_HULLS -> new Object[]{n.whole("hard_hulls_seconds")};
            case GOOD_WORD -> new Object[]{n.whole("good_word_days"), n.whole("good_word_relation")};
            case DEAD_CALM -> new Object[]{n.whole("dead_calm_days"), n.whole("dead_calm_seconds")};
            case FAT_PURSE -> new Object[]{n.whole("fat_purse_days")};
            case DARK_SKY -> new Object[]{n.whole("dark_sky_days"), n.whole("dark_sky_seconds")};
            case QUIET_DAY -> new Object[]{n.whole("quiet_day_mood"), n.whole("quiet_day_days")};
            case GOLDEN_WEEK -> new Object[]{n.whole("golden_week_trade")};
            default -> new Object[0];
        };
    }

    private static MutableComponent button(Component label, String command, Component hover) {
        return Component.literal("[").append(label).append("]").withStyle(Style.EMPTY.withColor(ChatFormatting.AQUA)
                .withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, command)).withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, hover)));
    }

    /** One act's page: what it does, what it costs, and a button for each city it can be used on. */
    private static void page(ServerPlayer p, Town t, GrandAct act) {
        MinecraftServer server = p.server;
        Notify.Readout out = Notify.readout("hall", name(act)).line(Notify.text("civ.acts.what." + act.id, args(act)));
        if (act.last()) out.line(Notify.text("civ.acts.costs_each", Money.text(act.price())));
        else out.line(Notify.text("civ.acts.costs", Money.text(act.price()), act.rest()));
        Optional<MutableComponent> no = refusal(server, t, act);
        if (no.isPresent()) {
            out.line(no.get().withStyle(ChatFormatting.GRAY)).send(p);
            return;
        }
        List<RivalCity> targets = targets(server, t, act);
        String go = "/town act " + act.id + " ";
        Component hover = Notify.text("civ.acts.costs_hover", Money.text(price(server, t, act)));
        switch (act.kind) {
            case HOME -> out.line(button(Notify.text("civ.acts.use_home", t.name()), go + "go", hover));
            case LAST -> {
                out.line(Notify.text("civ.acts.takes", names(targets), Money.text(price(server, t, act))));
                out.line(ends(server, t));
                out.line(Notify.text("civ.acts.vote_rule", GrandActTuning.now().whole("vote_minutes")).withStyle(ChatFormatting.GRAY));
                out.line(button(Notify.text("civ.acts.call_vote"), go + "go", hover));
            }
            default -> {
                if (act.siege && targets.stream().anyMatch(c -> inSiege(server, t, act, c))) out.line(Notify.text("civ.acts.siege_rule").withStyle(ChatFormatting.GRAY));
                for (RivalCity c : targets) out.line(button(Notify.text("civ.acts.use_on", c.name()), go + c.id(), hover));
            }
        }
        out.send(p);
    }

    static String names(List<RivalCity> cities) {
        return String.join(", ", cities.stream().map(RivalCity::name).toList());
    }

    private static int command(CommandContext<CommandSourceStack> ctx, String target) throws CommandSyntaxException {
        ServerPlayer p = ctx.getSource().getPlayerOrException();
        Optional<Town> t = RivalCities.townOf(p.server, p.getUUID());
        Optional<GrandAct> act = GrandAct.byId(StringArgumentType.getString(ctx, "act"));
        if (t.isEmpty() || act.isEmpty()) return 0;
        if (target.isEmpty()) {
            page(p, t.get(), act.get());
            return 1;
        }
        return call(p, t.get(), act.get(), target) ? 1 : 0;
    }

    // ---- calling one -------------------------------------------------------------------------------------------

    private static boolean refuse(ServerPlayer p, Component why) {
        Notify.bar(p, why);
        return false;
    }

    /** The leader or a steward calls an act, on a city's id where it needs one. */
    static boolean call(ServerPlayer p, Town t, GrandAct act, String target) {
        MinecraftServer server = p.server;
        if (!Roles.check(p, t, TownRoles.Act.GRAND_ACT)) return false;
        Optional<MutableComponent> no = refusal(server, t, act);
        if (no.isPresent()) return refuse(p, no.get());
        List<RivalCity> targets = targets(server, t, act);
        int price = price(server, t, act);
        if (act.last()) return callVote(p, t, act, targets, price);
        RivalCity c = targets.stream().filter(x -> x.id().toString().equals(target)).findFirst().orElse(null);
        if (c == null && act.kind != GrandAct.Kind.HOME) return refuse(p, Notify.text("civ.acts.no_target." + act.kind.name().toLowerCase(java.util.Locale.ROOT)));
        if (!pays(p, t, price)) return false;
        change(server, t.id(), a -> a.withReady(WorldCodecs.with(a.ready(), act, GrandActRules.readyAgain(act, online(server, t.id())))));
        String who = p.getGameProfile().getName();
        GrandActShow.call(p, act);
        dev.primordia.neoforge.progress.PlayerStats.one(p, dev.primordia.core.journal.LifeStats.Stat.GRAND_ACTS);
        switch (act.kind) {
            case HOME -> {
                if (act == GrandAct.HARD_HULLS) {
                    int seconds = GrandActTuning.now().whole("hard_hulls_seconds");
                    run(server, t, act, null, seconds * 20L);
                    hulls(server, t.id(), seconds, true);
                    tell(server, t, Notify.Tone.NEWS, "hard_hulls", who, seconds);
                } else {
                    quietDay(server, t);
                    run(server, t, act, null, GrandActTuning.now().whole("quiet_day_days"));
                    tell(server, t, Notify.Tone.NEWS, "quiet_day", who, t.name());
                }
            }
            default -> {
                if (!inSiege(server, t, act, c)) {
                    strike(server, t, act, c, who, price);
                    return true;
                }
                change(server, t.id(), a -> a.withWaiting(WorldCodecs.plus(a.waiting(), new Waiting(act, c.id(), price))));
                tell(server, t, Notify.Tone.NEWS, "called", who, name(act), c.name());
                strike(server, t);
                // In a war for the city its holders hear of it now, while they can still come; one that fell at once has told them.
                if (of(server, t.id()).waiting().stream().anyMatch(w -> w.act() == act))
                    RivalCities.holder(server, c.id()).flatMap(TownSavedData.get(server)::get).ifPresent(h ->
                            Notify.alertAll(server, RivalCities.members(server, h), "civ.acts.coming", t.name(), name(act), c.name()));
            }
        }
        return true;
    }

    private static boolean pays(ServerPlayer p, Town t, int price) {
        if (price <= 0 || Money.payForTown(p, t.id(), price, MoneyRules.GRAND_ACT)) return true;
        return refuse(p, Notify.text("civ.acts.no_money", Money.text(price)));
    }

    private static void tell(MinecraftServer server, Town t, Notify.Tone tone, String key, Object... args) {
        Notify.newsAll(server, RivalCities.members(server, t), tone, "civ.acts." + key, args);
    }

    /** Protests end, the mood is lifted to its floor, and members and citizens near the Hall are healed. */
    private static void quietDay(MinecraftServer server, Town t) {
        Moods.quiet(server, t, GrandActTuning.now().get("quiet_day_mood"));
        RivalCityData data = RivalCityData.get(server);
        for (UUID city : data.atlas(t.id())) if (data.existing(city, t.id()).map(CityStanding::holds).orElse(false)) {
            CityRace race = data.race(city);
            race.lead(Bar.SWAY).filter(l -> !l.who().equals(t.id())).ifPresent(l -> data.setRace(city, race.set(Bar.SWAY, l.who(), (int) (l.at() * GrandActTuning.now().get("quiet_day_rival_influence")))));
        }
        ServerLevel level = server.getLevel(ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse(t.hall().dim())));
        if (level == null) return;
        BlockPos hall = new BlockPos(t.hall().x(), t.hall().y(), t.hall().z());
        double far = QUIET_RANGE * QUIET_RANGE;
        for (UUID id : RivalCities.members(server, t)) {
            ServerPlayer m = server.getPlayerList().getPlayer(id);
            if (m != null && m.isAlive() && m.level() == level && m.distanceToSqr(hall.getCenter()) <= far) m.heal(m.getMaxHealth());
        }
        TribeSavedData.get(server).get(t.id()).ifPresent(tribe -> {
            for (TribeMember m : tribe.members())
                if (level.getEntity(m.id()) instanceof CreatureEntity c && c.isAlive() && !c.isDowned() && c.distanceToSqr(hall.getCenter()) <= far) c.heal(c.getMaxHealth());
        });
        // Its vehicles are mended wherever they are, as in Spore; one that was knocked out stays so.
        for (ServerLevel l : server.getAllLevels())
            for (VehicleEntity v : l.getEntities(Vehicles.VEHICLE.get(), v -> t.id().equals(v.town()) && v.isAlive() && !v.knockedOut())) v.setHealth(v.getMaxHealth());
        GrandActShow.quiet(level, hall, QUIET_RANGE, true);
    }

    // ---- on a rival city, at any time --------------------------------------------------------------------------

    /** Whether an act on this city goes to the town's own siege of it. Broken Gates takes a city nobody holds outright. */
    static boolean inSiege(MinecraftServer server, Town t, GrandAct act, RivalCity c) {
        return act.siege && (act != GrandAct.BROKEN_GATES || RivalCities.holder(server, c.id()).isPresent())
                && SiegeActs.targets(server, t.id(), act).stream().anyMatch(x -> x.id().equals(c.id()));
    }

    /** An act falls on a city that nobody holds and the town isn't besieging. */
    private static void strike(MinecraftServer server, Town t, GrandAct act, RivalCity c, String who, int paid) {
        GrandActTuning n = GrandActTuning.now();
        long today = WorldClock.day(server);
        if (act != GrandAct.BROKEN_GATES && act != GrandAct.STONEFALL) show(server, t, c, act, ActBeats.SETS_OUT, List.of(), false); // those two know what fell only afterwards
        switch (act) {
            case STONEFALL -> {
                List<Integer> lay = CityLooks.ruins(server, c.id());
                int fell = CityLooks.wreck(server, c.id(), n.whole("stonefall_buildings"));
                List<Integer> hit = CityLooks.ruins(server, c.id()).stream().filter(i -> !lay.contains(i)).toList();
                show(server, t, c, act, ActBeats.SETS_OUT, hit, false);
                CityLooks.hold(server, c.id(), (int) Math.round(20 * (ActBeats.SETS_OUT + ActBeats.lands(hit.size())))); // they fall as the stones land
                run(server, t, act, c.id(), 1); // only its sign: smoke until its guards are back
                // Half its guards, so a siege that opens tonight still has a fight in it, and no lasting gloom: that is the Dark Sky's.
                RivalCityData.get(server).get(c.id()).ifPresent(x -> RivalCityData.get(server).put(x.withHurt(x.guards(today) / 2, today + 1, today)));
                RivalRoads.recall(server, c.id());
                area(server, c).ifPresent(a -> GiantSongs.blow(a.level(), a.box(), t.id(), n.get("stonefall_giant")));
                RivalCities.addRelation(server, c.id(), t.id(), RoadParties.ATTACKED, "you brought Stonefall on it");
                tell(server, t, Notify.Tone.NEWS, "strikes.stonefall", who, c.name(), fell);
            }
            case BROKEN_GATES -> take(server, t, c, who, paid);
            case GOOD_WORD -> {
                run(server, t, act, c.id(), n.whole("good_word_days"));
                tell(server, t, Notify.Tone.NEWS, "strikes.good_word", who, c.name(), n.whole("good_word_days"));
            }
            case DARK_SKY -> {
                run(server, t, act, c.id(), n.whole("dark_sky_days"));
                tell(server, t, Notify.Tone.NEWS, "strikes.dark_sky", who, c.name(), n.whole("dark_sky_days"));
            }
            case DEAD_CALM, FAT_PURSE -> {
                run(server, t, act, c.id(), n.whole(act.id + "_days"));
                RivalRoads.recall(server, c.id());
                tell(server, t, Notify.Tone.NEWS, "strikes." + act.id, who, c.name(), n.whole(act.id + "_days"));
            }
            case GOLDEN_WEEK -> {
                int gain = goldenGain(server, t, c);
                run(server, t, act, c.id(), n.whole("golden_week_days")); // until the first offer
                TradeDeals.cheaper(server, c.id(), t.id());
                RivalCities.setBar(server, c.id(), t.id(), Bar.TRADE, golden(server, t, c), LoyaltySource.GRAND_ACT.words);
                tell(server, t, Notify.Tone.NEWS, "golden_week", who, c.name(), gain);
            }
            default -> { }
        }
    }

    /** Broken Gates takes the city, wrecked and in unrest, and every other city that knows the town thinks the worse of it. */
    private static void take(MinecraftServer server, Town t, RivalCity c, String who, int paid) {
        SiegeActs.lift(server, c.id(), t.id());
        RivalActs.Data.get(server).free(c.id());
        if (!RivalCities.join(server, c.id(), t.id(), HeldKind.OCCUPIED, SiegeRules.OCCUPIED_JOINS_AT)) {
            Money.earnFund(server, t.id(), paid, MoneyRules.GRAND_ACT);
            change(server, t.id(), a -> a.withReady(WorldCodecs.without(a.ready(), GrandAct.BROKEN_GATES)));
            tell(server, t, Notify.Tone.NOTE, "not_joined", c.name(), Money.text(paid));
            return;
        }
        RivalCities.putProgress(server, c.id(), t.id(), "force", "unrestUntil", (int) (online(server, t.id()) + SiegeRules.UNREST_DAYS));
        CityLooks.wreck(server, c.id());
        show(server, t, c, GrandAct.BROKEN_GATES, 0, List.of(), true);
        run(server, t, GrandAct.BROKEN_GATES, c.id(), 1); // only its sign: dust at the gates
        RivalRoads.recall(server, c.id());
        area(server, c).ifPresent(a -> GiantSongs.blow(a.level(), a.box(), t.id(), 1));
        int cost = GrandActTuning.now().whole("broken_gates_relation");
        RivalCityData data = RivalCityData.get(server);
        for (UUID o : dev.primordia.neoforge.civ.rival.Opinions.apiece(server, data.atlas(t.id()).stream().filter(o -> RivalActs.free(server, o) && data.existing(o, t.id()).map(CityStanding::met).orElse(false)).toList(), t.id()))
            RivalCities.addRelation(server, o, t.id(), -cost, "you broke the gates of " + c.name());
        tell(server, t, Notify.Tone.NEWS, "strikes.broken_gates", who, c.name(), cost);
    }

    private static Optional<ServerLevel> level(MinecraftServer server, String dim) {
        return Optional.ofNullable(server.getLevel(ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse(dim))));
    }

    /** Shows the moment an act of a town's strikes a city, so many seconds from now. */
    private static void show(MinecraftServer server, Town t, RivalCity c, GrandAct act, double delay, List<Integer> fell, boolean taken) {
        int rgb = DyeColor.byName(TownLooks.now(server, t).colour(), DyeColor.WHITE).getTextureDiffuseColor() & 0xFFFFFF;
        level(server, c.dim()).ifPresent(l -> GrandActShow.strike(l, c, act, delay, rgb, fell, taken));
    }

    private static void sign(MinecraftServer server, RivalCity c, GrandAct act) {
        level(server, c.dim()).ifPresent(l -> GrandActShow.sign(l, c, act));
    }

    /** The signs of the acts still at work: over their cities, over the town on its Quiet Day, and on its vehicles while its hulls are hard. */
    private static void showRunning(MinecraftServer server, UUID town) {
        for (Running r : of(server, town).running()) {
            long left = r.until() - clock(server, r.act());
            if (left <= 0) continue;
            if (r.act() == GrandAct.GOLDEN_WEEK && left < GrandActTuning.now().whole("golden_week_days")) continue; // the stalls are there for its first day
            if (r.city().isPresent()) RivalCityData.get(server).get(r.city().get()).ifPresent(c -> sign(server, c, r.act()));
            else if (r.act() == GrandAct.HARD_HULLS) hulls(server, town, left / 20.0, false);
            else if (r.act() == GrandAct.QUIET_DAY && !WorldClock.isNight(server)) TownSavedData.get(server).get(town).ifPresent(t -> level(server, t.hall().dim()).filter(l -> !l.isRaining())
                    .ifPresent(l -> GrandActShow.quiet(l, new BlockPos(t.hall().x(), t.hall().y(), t.hall().z()), QUIET_RANGE, false)));
        }
    }

    private static void hulls(MinecraftServer server, UUID town, double left, boolean closes) {
        for (ServerLevel l : server.getAllLevels())
            for (VehicleEntity v : l.getEntities(Vehicles.VEHICLE.get(), v -> town.equals(v.town()) && v.isAlive() && !v.knockedOut())) GrandActShow.hull(l, v, left, closes);
    }

    private record Area(ServerLevel level, AABB box) {}

    private static Optional<Area> area(MinecraftServer server, RivalCity c) {
        CityShape.Rect r = c.ground().bounds(c.size());
        return Optional.ofNullable(server.getLevel(ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse(c.dim()))))
                .map(l -> new Area(l, new AABB(c.x() + r.x0(), l.getMinBuildHeight(), c.z() + r.z0(), c.x() + r.x1() + 1, l.getMaxBuildHeight(), c.z() + r.z1() + 1)));
    }

    // ---- the ones that go on for a while ------------------------------------------------------------------------

    /** The clock an act runs by: days, which pass as fast as its rest when people sleep, or ticks for a minute or two. */
    private static long clock(MinecraftServer server, GrandAct act) {
        return act == GrandAct.HARD_HULLS ? WorldClock.now(server) : WorldClock.day(server);
    }

    private static void run(MinecraftServer server, Town t, GrandAct act, UUID city, long lasts) {
        Running r = new Running(act, Optional.ofNullable(city), clock(server, act) + lasts);
        change(server, t.id(), a -> a.withRunning(WorldCodecs.plus(a.running().stream().filter(x -> x.act() != act || !x.city().equals(r.city())).toList(), r)));
    }

    private static boolean runs(MinecraftServer server, UUID town, GrandAct act, UUID city) {
        if (!enabled()) return false;
        for (Running r : of(server, town).running()) if (r.act() == act && r.city().equals(Optional.ofNullable(city)) && clock(server, act) < r.until()) return true;
        return false;
    }

    /** Whether any town's act of this kind is at work on a city. */
    private static boolean runs(MinecraftServer server, GrandAct act, UUID city) {
        for (UUID town : Data.get(server).get().keySet()) if (runs(server, town, act, city)) return true;
        return false;
    }

    /** Whether nothing can harm the town's vehicles now: Hard Hulls. */
    public static boolean hardHulls(MinecraftServer server, UUID town) {
        return runs(server, town, GrandAct.HARD_HULLS, null);
    }

    /** Whether Hard Hulls turn this blow away from a town's vehicle, which is seen on its plates. */
    public static boolean turns(VehicleEntity v, UUID town, DamageSource by) {
        if (!(v.level() instanceof ServerLevel l) || !hardHulls(l.getServer(), town)) return false;
        GrandActShow.turned(l, v, by);
        return true;
    }

    /** What a Good Word makes of a city's opinion of a town: never below its number while it lasts. */
    public static int relation(MinecraftServer server, UUID city, UUID town, int relation) {
        return runs(server, town, GrandAct.GOOD_WORD, city) ? Math.max(relation, GrandActTuning.now().whole("good_word_relation")) : relation;
    }

    /** Whether a city sends nobody out: a Fat Purse or a Dead Calm. */
    public static boolean staysIn(MinecraftServer server, UUID city) {
        return runs(server, GrandAct.FAT_PURSE, city) || calm(server, city);
    }

    /** Whether another town's Fat Purse keeps the goods of {@code who}, a town or a nation, from counting in a city. */
    public static boolean paidOff(MinecraftServer server, UUID city, UUID who) {
        for (UUID town : Data.get(server).get().keySet()) if (!town.equals(who) && runs(server, town, GrandAct.FAT_PURSE, city)) return true;
        return false;
    }

    /** Whether a Quiet Day still holds a town's mood up. */
    public static boolean quiet(MinecraftServer server, UUID town) {
        return runs(server, town, GrandAct.QUIET_DAY, null);
    }

    /** What share of its usual price a city asks of a town: less for the first offer after a Golden Week. */
    public static double priceShare(MinecraftServer server, UUID city, UUID town) {
        return runs(server, town, GrandAct.GOLDEN_WEEK, city) ? GrandActTuning.now().get("golden_week_first_offer") : 1;
    }

    /** A town has made a city its offer: that was the one a Golden Week made cheaper. */
    public static void offered(MinecraftServer server, UUID city, UUID town) {
        if (runs(server, town, GrandAct.GOLDEN_WEEK, city)) change(server, town, a -> a.withRunning(a.running().stream().filter(r -> r.act() != GrandAct.GOLDEN_WEEK || !r.city().equals(Optional.of(city))).toList()));
    }

    /** Whether a city's work stands still: a Dead Calm. */
    public static boolean calm(MinecraftServer server, UUID city) {
        return runs(server, GrandAct.DEAD_CALM, city);
    }

    /** Whether a Dark Sky lies over a city. */
    public static boolean dark(MinecraftServer server, UUID city) {
        return runs(server, GrandAct.DARK_SKY, city);
    }

    /** A rival city's mood, which a Dark Sky over it holds down. */
    public static double mood(MinecraftServer server, RivalCity c) {
        double mood = dev.primordia.neoforge.civ.rival.Shoring.mood(server, c.id(), PreachRules.mood(c, WorldClock.day(server)));
        return dark(server, c.id()) ? Math.min(mood, GrandActTuning.now().get("dark_sky_mood")) : mood;
    }

    // ---- the ones that wait for a siege ------------------------------------------------------------------------

    /** Lets each act that waits fall if its moment has come, and pays back one whose siege is over. */
    private static void strike(MinecraftServer server, Town t) {
        for (Waiting w : of(server, t.id()).waiting()) {
            SiegeActs.Fall fall = enabled() ? SiegeActs.fall(server, t.id(), w.city(), w.act()) : SiegeActs.Fall.GONE;
            if (fall == SiegeActs.Fall.WAITS) continue;
            change(server, t.id(), a -> a.withWaiting(a.waiting().stream().filter(x -> !x.equals(w)).toList()));
            if (fall == SiegeActs.Fall.DONE) {
                RivalCityData.get(server).get(w.city()).ifPresent(c -> show(server, t, c, w.act(), 0, List.of(), false));
                tell(server, t, Notify.Tone.NEWS, "falls." + w.act().id, fallArgs(w.act(), city(server, w.city())));
                continue;
            }
            Money.earnFund(server, t.id(), w.paid(), MoneyRules.GRAND_ACT);
            change(server, t.id(), a -> a.withReady(WorldCodecs.without(a.ready(), w.act())));
            tell(server, t, Notify.Tone.NOTE, "paid_back", name(w.act()), Money.text(w.paid()));
        }
    }

    private static Object[] fallArgs(GrandAct act, String city) {
        return act == GrandAct.DARK_SKY || act == GrandAct.DEAD_CALM ? new Object[]{city, GrandActTuning.now().whole(act.id + "_seconds")} : new Object[]{city};
    }

    private static void tick(MinecraftServer server) {
        for (UUID id : List.copyOf(Data.get(server).get().keySet())) {
            if (of(server, id).running().stream().anyMatch(r -> r.until() <= clock(server, r.act())))
                change(server, id, a -> a.withRunning(a.running().stream().filter(r -> r.until() > clock(server, r.act())).toList()));
            if (enabled() && !of(server, id).running().isEmpty()) showRunning(server, id);
            if (of(server, id).waiting().isEmpty()) continue;
            TownSavedData.get(server).get(id).ifPresent(t -> strike(server, t));
        }
        if (enabled()) SiegeActs.signs(server, (city, act) -> RivalCityData.get(server).get(city).ifPresent(c -> sign(server, c, act)));
        for (UUID id : List.copyOf(votes.get().keySet()))
            TownSavedData.get(server).get(id).ifPresentOrElse(t -> settle(server, t), () -> votes.get().remove(id));
    }

    /** Tells a town's members of the acts it has newly earned. */
    private static void news(MinecraftServer server) {
        if (!enabled()) return;
        for (Town t : TownSavedData.get(server).all()) {
            List<ServerPlayer> on = online(server, t);
            if (on.isEmpty()) continue;
            GrandActRules.Held held = held(server, t);
            Set<Mark> marks = marks(server, t);
            TownActs acts = of(server, t.id());
            List<GrandAct> fresh = new ArrayList<>();
            for (GrandAct a : GrandAct.values()) if (!acts.told().contains(a) && GrandActRules.lacks(a, held, marks).isEmpty() && !(a.last() && Spire.raised(server, t.id()))) fresh.add(a);
            if (fresh.isEmpty()) continue;
            List<GrandAct> told = new ArrayList<>(acts.told());
            told.addAll(fresh);
            change(server, t.id(), a -> a.withTold(told));
            MutableComponent list = Component.empty();
            for (int i = 0; i < fresh.size(); i++) list.append(i == 0 ? "" : ", ").append(name(fresh.get(i)));
            tell(server, t, Notify.Tone.NEWS, "earned", t.name(), list);
        }
    }

    /** A new day: each town learns the pasts of the members who are on. */
    public static void newDay(MinecraftServer server) {
        if (enabled()) for (Town t : TownSavedData.get(server).all()) remember(server, t, online(server, t));
    }

    /** Keeps the marks of the members who are on, so the town still has them when they are not. Who has left the town is forgotten. */
    private static void remember(MinecraftServer server, Town t, List<ServerPlayer> on) {
        Map<UUID, List<Mark>> was = of(server, t.id()).past(), now = new HashMap<>(was);
        now.keySet().retainAll(Set.copyOf(RivalCities.members(server, t)));
        for (ServerPlayer p : on) {
            List<Mark> m = marks(p);
            if (!m.isEmpty()) now.put(p.getUUID(), m);
        }
        if (!now.equals(was)) change(server, t.id(), a -> a.withPast(now));
    }

    private static List<ServerPlayer> online(MinecraftServer server, Town t) {
        List<ServerPlayer> out = new ArrayList<>();
        for (UUID id : RivalCities.members(server, t)) {
            ServerPlayer m = server.getPlayerList().getPlayer(id);
            if (m != null) out.add(m);
        }
        return out;
    }

    // ---- the vote ----------------------------------------------------------------------------------------------

    private static boolean callVote(ServerPlayer p, Town t, GrandAct act, List<RivalCity> cities, int price) {
        MinecraftServer server = p.server;
        if (!GrandActRules.mayCallVote(t.leader().equals(p.getUUID()), RivalCities.members(server, t).size(), online(server, t).size()))
            return refuse(p, Notify.text("civ.acts.alone"));
        if (Money.payer(p, t.id(), price).isEmpty()) return refuse(p, Notify.text("civ.acts.no_money", Money.text(price)));
        Set<UUID> on = new HashSet<>();
        for (ServerPlayer m : online(server, t)) on.add(m.getUUID());
        long ends = WorldClock.now(server) + Math.round(GrandActTuning.now().get("vote_minutes") * 60 * 20);
        ActVote v = ActVote.call(act, p.getUUID(), cities.stream().map(RivalCity::id).toList(), on, ends);
        votes.get().put(t.id(), v);
        for (ServerPlayer m : online(server, t)) if (!m.getUUID().equals(p.getUUID())) {
            Notify.alert(m, "civ.acts.vote_called", p.getGameProfile().getName(), name(act));
            m.sendSystemMessage(Notify.text("civ.acts.takes", names(cities), Money.text(price)));
            m.sendSystemMessage(ends(server, t));
            m.sendSystemMessage(ballot().append(" ").append(button(Notify.text("civ.acts.see_vote"), "/town vote", Notify.text("civ.acts.vote_rule", GrandActTuning.now().whole("vote_minutes")))));
        }
        settle(server, t);
        if (votes.get().containsKey(t.id())) Notify.news(p, Notify.Tone.NOTE, "civ.acts.vote_open", v.voters().size() - 1, v.needed() - 1);
        return true;
    }

    /** What a last act would do to the stage: end it at once, or leave the last banner to the leader because a city stays out. */
    private static MutableComponent ends(MinecraftServer server, Town t) {
        boolean ends = SpireRules.count(Spire.banners(server, t).stream().map(b -> b.hook() == SpireRules.Hook.OUT ? SpireRules.Hook.OWN : b.hook()).toList()).full();
        return Notify.text(ends ? "civ.acts.ends" : "civ.acts.ends_not").withStyle(ChatFormatting.GOLD);
    }

    private static MutableComponent ballot() {
        return button(Notify.text("civ.acts.yes"), "/town vote yes", Notify.text("civ.acts.yes_hover")).append(" ")
                .append(button(Notify.text("civ.acts.no"), "/town vote no", Notify.text("civ.acts.no_hover")));
    }

    /** The card of the vote that is open: the act, the cities, the answers so far, and the member's own. */
    private static int card(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        ServerPlayer p = ctx.getSource().getPlayerOrException();
        MinecraftServer server = p.server;
        Optional<Town> t = RivalCities.townOf(server, p.getUUID());
        ActVote v = t.map(x -> votes.get().get(x.id())).orElse(null);
        if (v == null) {
            Notify.bar(p, Notify.Tone.NOTE, "civ.acts.no_vote");
            return 0;
        }
        List<RivalCity> cities = still(server, t.get(), v);
        Notify.Readout out = Notify.readout("hall", name(v.act())).line(Notify.text("civ.acts.what." + v.act().id, args(v.act())))
                .line(Notify.text("civ.acts.takes", names(cities), Money.text(GrandActRules.lastPrice(v.act(), cities.size()))))
                .line(ends(server, t.get()))
                .line(Notify.text("civ.acts.count", v.yes().size(), v.no().size(), v.needed(), Math.max(0, (v.ends() - WorldClock.now(server)) / 20)));
        if (v.voters().contains(p.getUUID())) out.line(ballot());
        else out.line(Notify.text("civ.acts.not_a_voter").withStyle(ChatFormatting.GRAY));
        out.send(p);
        return 1;
    }

    private static int answer(CommandContext<CommandSourceStack> ctx, boolean yes) throws CommandSyntaxException {
        ServerPlayer p = ctx.getSource().getPlayerOrException();
        return answer(p, yes) ? 1 : 0;
    }

    static boolean answer(ServerPlayer p, boolean yes) {
        Optional<Town> t = RivalCities.townOf(p.server, p.getUUID());
        ActVote v = t.map(x -> votes.get().get(x.id())).orElse(null);
        if (v == null) return refuse(p, Notify.text("civ.acts.no_vote"));
        if (!v.voters().contains(p.getUUID())) return refuse(p, Notify.text("civ.acts.not_a_voter"));
        votes.get().put(t.get().id(), v.answer(p.getUUID(), yes));
        Notify.bar(p, Notify.Tone.NEWS, yes ? "civ.acts.said_yes" : "civ.acts.said_no");
        settle(p.server, t.get());
        return true;
    }

    /** The cities on a vote's card that it could still take. */
    private static List<RivalCity> still(MinecraftServer server, Town t, ActVote v) {
        return unheld(server, t).stream().filter(c -> v.cities().contains(c.id())).toList();
    }

    /** Why this last act can't be called now, for {@link dev.primordia.neoforge.civ.EndingChoice}. */
    public static Optional<MutableComponent> lastRefusal(MinecraftServer server, Town t, GrandAct act) { return refusal(server, t, act); }

    /** A member calls the vote on a last act from there. */
    public static boolean callLast(ServerPlayer p, Town t, GrandAct act) { return act.last() && call(p, t, act, "go"); }

    /** Closes a vote that is decided. A vote that fails can be called again a day later; one that passes is paid for, and happens. */
    private static void settle(MinecraftServer server, Town t) {
        ActVote v = votes.get().get(t.id());
        if (v == null) return;
        ActVote.Result r = v.result(WorldClock.now(server));
        if (r == ActVote.Result.OPEN) return;
        votes.get().remove(t.id());
        if (r == ActVote.Result.FAILED) {
            long from = online(server, t.id()) + GrandActTuning.now().whole("vote_again_days");
            change(server, t.id(), a -> a.withVoteFrom(from));
            tell(server, t, Notify.Tone.NOTE, "vote_failed", name(v.act()), v.yes().size(), v.voters().size());
            return;
        }
        List<RivalCity> cities = still(server, t, v);
        int price = GrandActRules.lastPrice(v.act(), cities.size());
        // It was checked at the call; five minutes later it may no longer hold.
        if (cities.isEmpty() || refusal(server, t, v.act()).isPresent()) {
            tell(server, t, Notify.Tone.NOTE, "vote_lapsed", name(v.act()));
            return;
        }
        ServerPlayer payer = payer(server, t, v.caller(), price).orElse(null);
        if (payer == null || price > 0 && !Money.payForTown(payer, t.id(), price, MoneyRules.GRAND_ACT)) {
            tell(server, t, Notify.Tone.NOTE, "vote_unpaid", name(v.act()), Money.text(price));
            return;
        }
        take(server, payer, t, v.act(), cities);
    }

    /** Who pays for a passed vote: whoever called it, else anyone online who may spend the fund, and then only from the fund. */
    private static Optional<ServerPlayer> payer(MinecraftServer server, Town t, UUID caller, int price) {
        List<ServerPlayer> may = online(server, t).stream().filter(m -> Roles.may(server, t, m.getUUID(), TownRoles.Act.FUND)).toList();
        return may.stream().filter(m -> m.getUUID().equals(caller) && Money.payer(m, t.id(), price).isPresent()).findFirst()
                .or(() -> may.stream().filter(m -> Money.payer(m, t.id(), price).equals(Optional.of(Bank.Payer.FUND))).findFirst());
    }

    /** A last act happens: each city joins the town as if it had been won by the act's route. If that brings in every banner the stage ends with it; a city that stays out leaves the last one to the leader. */
    private static void take(MinecraftServer server, ServerPlayer who, Town t, GrandAct act, List<RivalCity> cities) {
        change(server, t.id(), a -> a.withLast(new Used(act, WorldClock.day(server))));
        dev.primordia.neoforge.progress.PlayerStats.one(who, dev.primordia.core.journal.LifeStats.Stat.GRAND_ACTS);
        int loyalty = GrandActTuning.now().whole(act.route == Bar.FORCE ? "last_force_loyalty" : "last_loyalty");
        List<RivalCity> joined = new ArrayList<>();
        for (RivalCity c : cities) {
            SiegeActs.lift(server, c.id(), t.id());
            RivalActs.Data.get(server).free(c.id());
            RivalCities.join(server, c.id(), t.id(), act.route.wins, loyalty); // one that came along with a neighbour is in already
            if (RivalCities.holder(server, c.id()).filter(t.id()::equals).isPresent()) {
                joined.add(c);
                if (act.route == Bar.FORCE) CityLooks.wreck(server, c.id());
            }
        }
        // A city that could not join after all is not paid for.
        int back = GrandActRules.lastPrice(act, cities.size() - joined.size());
        if (back > 0) {
            Money.earnFund(server, t.id(), back, MoneyRules.GRAND_ACT);
            tell(server, t, Notify.Tone.NOTE, "not_joined", cities.size() - joined.size(), Money.text(back));
        }
        Spire.Data.get(server).gifts(t.id()).take(joined.stream().map(RivalCity::id).toList());
        boolean ends = Spire.count(server, t).full();
        if (!ends) Spire.Data.get(server).stone(t.id()).ifPresent(s -> {
            ServerLevel level = server.getLevel(ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse(s.dim())));
            if (level == null || !level.isLoaded(s.pos())) return;
            Spire.sync(level, t, s.pos());
            level.playSound(null, s.pos(), PrimordiaSounds.SPIRE_BELL.get(), SoundSource.BLOCKS, 2f, 0.9f);
        });
        server.getPlayerList().broadcastSystemMessage(Notify.text("civ.acts.last_done", t.name(), name(act), names(joined)).withStyle(ChatFormatting.GOLD), false);
        if (ends) Spire.byLastAct(who, t, CityMoments.quiet(t.id()));
    }

    // ---- for tests ---------------------------------------------------------------------------------------------

    /** As if this member had played earlier stages so. */
    public static void forTestsPast(MinecraftServer server, UUID town, UUID member, Mark... marks) {
        change(server, town, a -> a.withPast(WorldCodecs.with(a.past(), member, List.of(marks))));
    }

    /** As if every act of a town had rested. */
    public static void forTestsRested(MinecraftServer server, UUID town) { change(server, town, a -> a.withReady(Map.of())); }

    /** What the screen for picking one shows. */
    public static dev.primordia.neoforge.network.ActRowPayload forTestsRows(ServerPlayer p, Town t) { return ActRows.of(p, t); }

    public static boolean forTestsCall(ServerPlayer p, Town t, GrandAct act, UUID city) {
        return call(p, t, act, city == null ? "go" : city.toString());
    }

    public static boolean forTestsAnswer(ServerPlayer p, boolean yes) {
        return answer(p, yes);
    }

    public static Optional<ActVote> forTestsVote(UUID town) {
        return Optional.ofNullable(votes.get().get(town));
    }

    /** Lets the vote's time run out. */
    public static void forTestsTimeUp(MinecraftServer server, Town t) {
        votes.get().computeIfPresent(t.id(), (id, v) -> new ActVote(v.act(), v.caller(), v.cities(), v.voters(), v.yes(), v.no(), 0));
        settle(server, t);
    }

    public static void forTestsShow(MinecraftServer server, RivalCity c, GrandAct act) {
        level(server, c.dim()).ifPresent(l -> GrandActShow.strike(l, c, act, 0, -1, List.of(), false));
    }

    public static void forTestsTick(MinecraftServer server) {
        tick(server);
    }

    /** Why the town can't call an act now, or empty. */
    public static Optional<String> forTestsRefusal(MinecraftServer server, Town t, GrandAct act) {
        return refusal(server, t, act).map(Component::getString);
    }
}
