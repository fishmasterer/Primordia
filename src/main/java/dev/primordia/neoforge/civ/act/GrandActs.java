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
import dev.primordia.core.civ.rival.CityStanding;
import dev.primordia.core.civ.rival.LoyaltySource;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.rival.RivalCityRules;
import dev.primordia.core.money.Bank;
import dev.primordia.core.money.MoneyRules;
import dev.primordia.core.tribe.TribeMember;
import dev.primordia.neoforge.PrimordiaConfig;
import dev.primordia.neoforge.civ.Moods;
import dev.primordia.neoforge.civ.Roles;
import dev.primordia.neoforge.civ.Spire;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.civ.rival.FreeCities;
import dev.primordia.neoforge.civ.rival.RivalActs;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.civ.rival.RivalCityData;
import dev.primordia.neoforge.civ.war.SiegeActs;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.money.Money;
import dev.primordia.neoforge.save.SaveFormats;
import dev.primordia.neoforge.save.WorldCodecs;
import dev.primordia.neoforge.save.WorldStore;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.neoforge.tribe.TribeSavedData;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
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
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.UnaryOperator;

/**
 * The grand acts of a town (docs/grand-acts.md; rules in {@link GrandActRules}): called at the Spire Stone by the leader
 * or a steward, paid as any town purchase is, and each at rest for some of the town's online days after. One that strikes
 * a siege waits until that siege is being fought, and is paid back if it never is. A last act takes the cities on the
 * town's Atlas that nobody holds, once ever, and only if the members online vote for it ({@link ActVote}). None can reach a city another
 * town holds except through a siege in a war for it, and none touches a player's town at all.
 */
public final class GrandActs {
    private GrandActs() {}

    /** How near the Spire Stone an act is called, and how near the Hall a Quiet Day reaches, in blocks. */
    private static final int AT_STONE = 8, QUIET_RANGE = 64;

    /** Each town's vote on a last act. */
    private static final ServerScoped<Map<UUID, ActVote>> votes = ServerScoped.of(() -> new HashMap<>()); // memory-only: a restart drops the vote, and nothing was paid

    public static void register() {
        WorldClock.every(20, GrandActs::tick);
        WorldClock.every(200, GrandActs::news);
        NeoForge.EVENT_BUS.addListener((RegisterCommandsEvent e) -> e.getDispatcher().register(Commands.literal("town")
                .then(Commands.literal("act")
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

    /**
     * @param ready    the town's online day each act may be called again
     * @param voteFrom the town's online day the next vote may be called
     * @param told     the acts its members have been told they earned
     */
    public record TownActs(Map<GrandAct, Long> ready, List<Waiting> waiting, Optional<Used> last, long voteFrom, List<GrandAct> told) {
        static final TownActs NONE = new TownActs(Map.of(), List.of(), Optional.empty(), 0, List.of());

        TownActs withReady(Map<GrandAct, Long> r) { return new TownActs(r, waiting, last, voteFrom, told); }
        TownActs withWaiting(List<Waiting> w) { return new TownActs(ready, List.copyOf(w), last, voteFrom, told); }
        TownActs withLast(Used u) { return new TownActs(ready, waiting, Optional.of(u), voteFrom, told); }
        TownActs withVoteFrom(long d) { return new TownActs(ready, waiting, last, d, told); }
        TownActs withTold(List<GrandAct> t) { return new TownActs(ready, waiting, last, voteFrom, List.copyOf(t)); }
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
        private static final Codec<TownActs> TOWN = RecordCodecBuilder.create(i -> i.group(
                WorldCodecs.field(WorldCodecs.map(ACT, Codec.LONG), "Ready", Map.of()).forGetter(TownActs::ready),
                WorldCodecs.field(WorldCodecs.list(WAITING), "Waiting", List.of()).forGetter(TownActs::waiting),
                WorldCodecs.optional(USED, "Last").forGetter(TownActs::last),
                WorldCodecs.field(Codec.LONG, "VoteFrom", 0L).forGetter(TownActs::voteFrom),
                WorldCodecs.field(WorldCodecs.list(ACT), "Told", List.of()).forGetter(TownActs::told)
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

    private static long online(MinecraftServer server, UUID town) {
        return TownSavedData.get(server).onlineDays(town);
    }

    // ---- who may call what -------------------------------------------------------------------------------------

    /** The Atlas cities the town holds itself, and how each was won, as its Spire's banners show them. */
    public static GrandActRules.Held held(MinecraftServer server, Town t) {
        List<Optional<Bar>> won = new ArrayList<>();
        for (Spire.Banner b : Spire.banners(server, t)) if (b.hook() == SpireRules.Hook.OWN) won.add(switch (b.mark()) {
            case COIN -> Optional.of(Bar.TRADE);
            case LANTERN -> Optional.of(Bar.SWAY);
            case BLADE -> Optional.of(Bar.FORCE);
            case PLAIN -> Optional.<Bar>empty();
        });
        return GrandActRules.Held.of(won);
    }

    private static MutableComponent name(GrandAct act) {
        return Notify.text("civ.acts.name." + act.id);
    }

    /** Why the town can't call the act now, whoever asks; empty if it can. */
    private static Optional<MutableComponent> refusal(MinecraftServer server, Town t, GrandAct act) {
        if (!enabled()) return Optional.of(Notify.text("civ.acts.off"));
        if (!Spire.built(server, t)) return Optional.of(Notify.text("civ.acts.no_spire"));
        TownActs acts = of(server, t.id());
        if (act.last()) {
            if (acts.last().isPresent()) return Optional.of(Notify.text("civ.acts.last_used", name(acts.last().get().act())));
            if (Spire.raised(server, t.id())) return Optional.of(Notify.text("civ.acts.raised"));
        }
        Optional<GrandActRules.Need> need = GrandActRules.lacks(act, held(server, t));
        if (need.isPresent()) return Optional.of(switch (need.get()) {
            case CITIES -> Notify.text("civ.acts.need_cities", act.cities());
            case ROUTE -> Notify.text("civ.acts.need_route", act.route.displayName);
            case MOST -> Notify.text("civ.acts.need_most", act.route.displayName);
        });
        long today = online(server, t.id());
        for (Waiting w : acts.waiting()) if (w.act() == act) return Optional.of(Notify.text("civ.acts.waits", city(server, w.city())));
        long rest = acts.ready().getOrDefault(act, 0L) - today;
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
            case SIEGE -> SiegeActs.targets(server, t.id(), act);
            case CITY -> unheld(server, t).stream().filter(c -> goldenGain(server, t, c) > 0).toList();
            case LAST -> unheld(server, t);
        };
    }

    /**
     * The cities on the town's Atlas that nobody holds, its own or another town's, alone or through the city that took them in.
     * Free cities and Charter cities never count, and neither does one another town besieges now.
     */
    private static List<RivalCity> unheld(MinecraftServer server, Town t) {
        RivalCityData data = RivalCityData.get(server);
        List<RivalCity> out = new ArrayList<>();
        for (UUID id : data.atlas(t.id())) {
            Optional<RivalCity> c = data.get(id);
            if (c.isEmpty() || FreeCities.is(server, id) || data.isCharter(id) || RivalCities.holder(server, id).isPresent()
                    || RivalActs.Data.get(server).absorbedBy(id).flatMap(by -> RivalCities.holder(server, by)).isPresent()
                    || SiegeActs.besiegedByAnother(server, id, t.id())) continue;
            out.add(c.get());
        }
        return out;
    }

    /** What a Golden Week would add to the Trade bar of a city the town has met. */
    private static int goldenGain(MinecraftServer server, Town t, RivalCity c) {
        CityStanding s = RivalCityData.get(server).existing(c.id(), t.id()).orElse(null);
        if (s == null || !s.met() || RivalActs.absorbedAway(server, c.id(), t.id())) return 0;
        return RivalCityRules.addLoyalty(s, c, GrandActTuning.now().whole("golden_week_trade"), LoyaltySource.GRAND_ACT, false,
                RivalCities.relation(server, c, t), false, true, online(server, t.id())).delta();
    }

    private static int price(MinecraftServer server, Town t, GrandAct act) {
        return act.last() ? GrandActRules.lastPrice(act, Math.max(1, targets(server, t, act).size())) : act.price();
    }

    // ---- the Spire Stone's pages -------------------------------------------------------------------------------

    /** The lines the Spire Stone adds for a member: every act, and how it stands. */
    public static void lines(Notify.Readout out, ServerPlayer p, Town t) {
        MinecraftServer server = p.server;
        if (!enabled() || !Spire.built(server, t)) return;
        out.line(Component.empty()).line(Notify.text("civ.acts.title"));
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
            case STONEFALL -> new Object[]{Math.round(n.get("stonefall_gate") * 100)};
            case DARK_SKY -> new Object[]{n.whole("dark_sky_seconds")};
            case QUIET_DAY -> new Object[]{n.whole("quiet_day_mood")};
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
                out.line(Notify.text("civ.acts.vote_rule", GrandActTuning.now().whole("vote_minutes")).withStyle(ChatFormatting.GRAY));
                out.line(button(Notify.text("civ.acts.call_vote"), go + "go", hover));
            }
            default -> {
                if (act.kind == GrandAct.Kind.SIEGE) out.line(Notify.text("civ.acts.siege_rule").withStyle(ChatFormatting.GRAY));
                for (RivalCity c : targets) out.line(button(Notify.text("civ.acts.use_on", c.name()), go + c.id(), hover));
            }
        }
        out.send(p);
    }

    private static String names(List<RivalCity> cities) {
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

    private static boolean atStone(ServerPlayer p, Town t) {
        return Spire.Data.get(p.server).stone(t.id()).filter(s -> s.dim().equals(p.level().dimension().location().toString())
                && s.pos().getCenter().distanceToSqr(p.position()) <= AT_STONE * AT_STONE).isPresent();
    }

    /** The leader or a steward calls an act, on a city's id where it needs one. */
    static boolean call(ServerPlayer p, Town t, GrandAct act, String target) {
        MinecraftServer server = p.server;
        if (!Roles.check(p, t, TownRoles.Act.FUND)) return false;
        Optional<MutableComponent> no = refusal(server, t, act);
        if (no.isPresent()) return refuse(p, no.get());
        if (!atStone(p, t)) return refuse(p, Notify.text("civ.acts.at_stone"));
        List<RivalCity> targets = targets(server, t, act);
        int price = price(server, t, act);
        if (act.last()) return callVote(p, t, act, targets, price);
        RivalCity c = targets.stream().filter(x -> x.id().toString().equals(target)).findFirst().orElse(null);
        if (c == null && act.kind != GrandAct.Kind.HOME) return refuse(p, Notify.text("civ.acts.no_target." + act.kind.name().toLowerCase(java.util.Locale.ROOT)));
        if (!pays(p, t, price)) return false;
        change(server, t.id(), a -> a.withReady(WorldCodecs.with(a.ready(), act, GrandActRules.readyAgain(act, online(server, t.id())))));
        String who = p.getGameProfile().getName();
        switch (act.kind) {
            case HOME -> {
                quietDay(server, t);
                tell(server, t, Notify.Tone.NEWS, "quiet_day", who, t.name());
            }
            case CITY -> {
                int got = RivalCities.addLoyalty(server, c.id(), t.id(), GrandActTuning.now().whole("golden_week_trade"), LoyaltySource.GRAND_ACT, false);
                tell(server, t, Notify.Tone.NEWS, "golden_week", who, c.name(), got);
            }
            default -> {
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
        level.playSound(null, hall, PrimordiaSounds.TOWN_BELL.get(), SoundSource.BLOCKS, 1.5f, 0.8f);
        level.sendParticles(ParticleTypes.HAPPY_VILLAGER, hall.getX() + 0.5, hall.getY() + 2, hall.getZ() + 0.5, 60, 8, 2, 8, 0);
    }

    // ---- the ones that wait for a siege ------------------------------------------------------------------------

    /** Lets each act that waits fall if its moment has come, and pays back one whose siege is over. */
    private static void strike(MinecraftServer server, Town t) {
        for (Waiting w : of(server, t.id()).waiting()) {
            SiegeActs.Fall fall = enabled() ? SiegeActs.fall(server, t.id(), w.city(), w.act()) : SiegeActs.Fall.GONE;
            if (fall == SiegeActs.Fall.WAITS) continue;
            change(server, t.id(), a -> a.withWaiting(a.waiting().stream().filter(x -> !x.equals(w)).toList()));
            if (fall == SiegeActs.Fall.DONE) {
                tell(server, t, Notify.Tone.NEWS, "falls." + w.act().id, fallArgs(w.act(), city(server, w.city())));
                continue;
            }
            Money.earnFund(server, t.id(), w.paid(), MoneyRules.GRAND_ACT);
            change(server, t.id(), a -> a.withReady(WorldCodecs.without(a.ready(), w.act())));
            tell(server, t, Notify.Tone.NOTE, "paid_back", name(w.act()), Money.text(w.paid()));
        }
    }

    private static Object[] fallArgs(GrandAct act, String city) {
        return act == GrandAct.DARK_SKY ? new Object[]{city, GrandActTuning.now().whole("dark_sky_seconds")} : new Object[]{city};
    }

    private static void tick(MinecraftServer server) {
        for (UUID id : Data.get(server).get().keySet()) {
            if (of(server, id).waiting().isEmpty()) continue;
            TownSavedData.get(server).get(id).ifPresent(t -> strike(server, t));
        }
        for (UUID id : List.copyOf(votes.get().keySet()))
            TownSavedData.get(server).get(id).ifPresentOrElse(t -> settle(server, t), () -> votes.get().remove(id));
    }

    /** Tells a town's members of the acts it has newly earned. */
    private static void news(MinecraftServer server) {
        if (!enabled()) return;
        for (Town t : TownSavedData.get(server).all()) {
            List<ServerPlayer> on = online(server, t);
            if (on.isEmpty() || !Spire.built(server, t)) continue;
            GrandActRules.Held held = held(server, t);
            TownActs acts = of(server, t.id());
            List<GrandAct> fresh = new ArrayList<>();
            for (GrandAct a : GrandAct.values()) if (!acts.told().contains(a) && GrandActRules.lacks(a, held).isEmpty() && !(a.last() && Spire.raised(server, t.id()))) fresh.add(a);
            if (fresh.isEmpty()) continue;
            List<GrandAct> told = new ArrayList<>(acts.told());
            told.addAll(fresh);
            change(server, t.id(), a -> a.withTold(told));
            MutableComponent list = Component.empty();
            for (int i = 0; i < fresh.size(); i++) list.append(i == 0 ? "" : ", ").append(name(fresh.get(i)));
            tell(server, t, Notify.Tone.NEWS, "earned", t.name(), list);
        }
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
            m.sendSystemMessage(ballot().append(" ").append(button(Notify.text("civ.acts.see_vote"), "/town vote", Notify.text("civ.acts.vote_rule", GrandActTuning.now().whole("vote_minutes")))));
        }
        settle(server, t);
        if (votes.get().containsKey(t.id())) Notify.news(p, Notify.Tone.NOTE, "civ.acts.vote_open", v.voters().size() - 1, v.needed() - 1);
        return true;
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
        take(server, t, v.act(), cities);
    }

    /** Who pays for a passed vote: whoever called it, else anyone online who may spend the fund, and then only from the fund. */
    private static Optional<ServerPlayer> payer(MinecraftServer server, Town t, UUID caller, int price) {
        List<ServerPlayer> may = online(server, t).stream().filter(m -> Roles.may(server, t, m.getUUID(), TownRoles.Act.FUND)).toList();
        return may.stream().filter(m -> m.getUUID().equals(caller) && Money.payer(m, t.id(), price).isPresent()).findFirst()
                .or(() -> may.stream().filter(m -> Money.payer(m, t.id(), price).equals(Optional.of(Bank.Payer.FUND))).findFirst());
    }

    /** A last act happens: each city joins the town as if it had been won by the act's route. The leader still raises the last banner. */
    private static void take(MinecraftServer server, Town t, GrandAct act, List<RivalCity> cities) {
        change(server, t.id(), a -> a.withLast(new Used(act, WorldClock.day(server))));
        int loyalty = GrandActTuning.now().whole(act.route == Bar.FORCE ? "last_force_loyalty" : "last_loyalty");
        List<RivalCity> joined = new ArrayList<>();
        for (RivalCity c : cities) {
            SiegeActs.lift(server, c.id(), t.id());
            RivalActs.Data.get(server).free(c.id());
            RivalCities.join(server, c.id(), t.id(), act.route.wins, loyalty); // one that came along with a neighbour is in already
            if (RivalCities.holder(server, c.id()).filter(t.id()::equals).isPresent()) {
                joined.add(c);
                if (act.route == Bar.FORCE) dev.primordia.neoforge.civ.rival.CityLooks.wreck(server, c.id());
            }
        }
        // A city that could not join after all is not paid for.
        int back = GrandActRules.lastPrice(act, cities.size() - joined.size());
        if (back > 0) {
            Money.earnFund(server, t.id(), back, MoneyRules.GRAND_ACT);
            tell(server, t, Notify.Tone.NOTE, "not_joined", cities.size() - joined.size(), Money.text(back));
        }
        Spire.Data.get(server).stone(t.id()).ifPresent(s -> {
            ServerLevel level = server.getLevel(ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse(s.dim())));
            if (level == null || !level.isLoaded(s.pos())) return;
            Spire.sync(level, t, s.pos());
            level.playSound(null, s.pos(), PrimordiaSounds.SPIRE_BELL.get(), SoundSource.BLOCKS, 2f, 0.9f);
        });
        server.getPlayerList().broadcastSystemMessage(Notify.text("civ.acts.last_done", t.name(), name(act), names(joined)).withStyle(ChatFormatting.GOLD), false);
        if (Spire.count(server, t).full()) tell(server, t, Notify.Tone.NEWS, "raise_it", t.name());
    }

    // ---- for tests ---------------------------------------------------------------------------------------------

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

    public static void forTestsTick(MinecraftServer server) {
        tick(server);
    }

    /** Why the town can't call an act now, or empty. */
    public static Optional<String> forTestsRefusal(MinecraftServer server, Town t, GrandAct act) {
        return refusal(server, t, act).map(Component::getString);
    }
}
