package dev.primordia.neoforge.civ.influence;

import dev.primordia.core.money.MoneyRules;
import dev.primordia.neoforge.money.Money;
import dev.primordia.neoforge.util.Notify;

import dev.primordia.neoforge.sound.PrimordiaSounds;
import com.mojang.brigadier.context.CommandContext;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.TownBuilding;
import dev.primordia.core.civ.TownStyle;
import dev.primordia.core.civ.influence.InfluenceRules;
import dev.primordia.core.civ.rival.CityStanding;
import dev.primordia.core.civ.rival.HeldKind;
import dev.primordia.core.civ.rival.LoyaltySource;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.sim.Resource;
import dev.primordia.core.social.Display;
import dev.primordia.neoforge.civ.TownBuildings;
import dev.primordia.neoforge.civ.TownChests;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.civ.rival.RivalCityData;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.social.ImpressEncounter;
import dev.primordia.neoforge.social.Social;
import dev.primordia.neoforge.tribe.TribeSavedData;
import dev.primordia.neoforge.tribe.Tribes;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.projectile.FireworkRocketEntity;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.BannerBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Festivals (win-routes 3.3 and 3.5): held on your Temple's stage at dusk, with you there. Prepare the feast table (the
 * town's food and money, plus a barrel or chest of foods by the lectern for variety), invite up to two guests of
 * honour in person, then hold a Feast, a Song, the Games (three sparring bouts, see {@link Games}) or a Fair (buyers at your stalls, see {@link Fair}). In a Song the crowd asks for displays in turn and you answer with
 * Call, Dance, Flare or Glow; your body's power for each sets how long you have. A city that has sent an envoy joins
 * the night it is your only guest of honour at a festival of two stars or more.
 */
public final class Festivals {
    private Festivals() {}

    /** The host must stay this close to the stage, and the table, music and banners count this far from it. */
    public static final int STAGE_RANGE = 8, TABLE_RANGE = 4, FIREWORK_RANGE = 16;
    /** Session ticks per step. */
    static final int STEP = 5;
    /** A Feast lasts this long (ticks), for fireworks and the meal. */
    public static final int FEAST_TICKS = 600;

    /** A festival under way. */
    public static final class Session {
        public final UUID town, host;
        public final InfluenceRules.Kind kind;
        public final String dim;
        public final BlockPos stage;
        public final List<UUID> guests;
        public final List<Display> asks;
        public final int foods;
        public final boolean music, banners, free;
        /** The envoy's city when this is a Grand Festival, or null. */
        public final UUID grand;
        public boolean fireworks;
        public int t, hits, asked;
        /** The Games: the city sending champions, the bout under way, bouts won, ticks into the bout, pause left. */
        public UUID rival;
        /** The bout's champions and fighters (members at the stage, taking turns), and who has yielded. */
        public final List<UUID> champs = new ArrayList<>(), fighters = new ArrayList<>();
        public final Set<UUID> out = new java.util.HashSet<>();
        public int bout, wins, goodLosses, blows, boutT, pause;
        /** Rival towns at the Games: the guest town, its fighters in the bout, how worn each player is, its wins, the stake each put in. */
        public UUID guestTown;
        public final List<UUID> rivals = new ArrayList<>();
        public final java.util.Map<UUID, Double> worn = new java.util.HashMap<>();
        public int guestWins, stake;
        /** Rival Games' race and display round: posts each racer touched or asks each fighter answered, tonight's asks, who answered which. */
        public final java.util.Map<UUID, Integer> score = new java.util.HashMap<>();
        public List<Display> displayAsks = List.of();
        public final Set<String> answered = new java.util.HashSet<>();
        /** The Fair: tonight's orders, the buyer at the stalls, buyers served, and the last one served. */
        public List<InfluenceRules.Lot> lots = List.of();
        public UUID buyer;
        public int sold, servedBuyer = -1;
        int answeredAsk = -1;

        Session(UUID town, UUID host, InfluenceRules.Kind kind, String dim, BlockPos stage, List<UUID> guests, List<Display> asks,
                int foods, boolean music, boolean banners, boolean free, UUID grand) {
            this.town = town;
            this.host = host;
            this.kind = kind;
            this.dim = dim;
            this.stage = stage;
            this.guests = List.copyOf(guests);
            this.asks = List.copyOf(asks);
            this.foods = foods;
            this.music = music;
            this.banners = banners;
            this.free = free;
            this.grand = grand;
        }

        public int length() {
            return switch (kind) {
                case SONG -> InfluenceRules.LEAD_TICKS + asks.size() * InfluenceRules.ASK_TICKS;
                case FAIR -> InfluenceRules.LEAD_TICKS + InfluenceRules.FAIR_BUYERS * InfluenceRules.BUYER_TICKS;
                case GAMES -> InfluenceRules.LEAD_TICKS + InfluenceRules.BOUTS * (InfluenceRules.BOUT_TICKS + InfluenceRules.BOUT_PAUSE + 2 * STEP);
                default -> FEAST_TICKS;
            };
        }

        /** The ask under way, if the performance has reached one. */
        public int askIndex() {
            if (kind != InfluenceRules.Kind.SONG || t < InfluenceRules.LEAD_TICKS) return -1;
            int i = (t - InfluenceRules.LEAD_TICKS) / InfluenceRules.ASK_TICKS;
            return i < asks.size() ? i : -1;
        }

        public Optional<Display> currentAsk() {
            int i = askIndex();
            return i < 0 ? Optional.empty() : Optional.of(asks.get(i));
        }

        int sinceAsk() {
            return (t - InfluenceRules.LEAD_TICKS) % InfluenceRules.ASK_TICKS;
        }

        public int stars() {
            return switch (kind) {
                case SONG -> InfluenceRules.songStars(hits, asks.size());
                case GAMES -> InfluenceRules.gamesStars(wins, goodLosses);
                case FAIR -> InfluenceRules.fairStars(sold, lots.size());
                default -> InfluenceRules.feastStars(foods);
            };
        }
    }

    private static final dev.primordia.neoforge.util.ServerScoped<Map<UUID, Session>> running = dev.primordia.neoforge.util.ServerScoped.of(() -> new HashMap<>()); // memory-only: a festival needs its host at the stage, so the world closing breaks it up (see stopping)

    static void register() {
        NeoForge.EVENT_BUS.addListener(Festivals::commands);
        NeoForge.EVENT_BUS.addListener(Festivals::lecternUsed);
        NeoForge.EVENT_BUS.addListener((ServerStoppingEvent e) -> stopping(e.getServer()));
        WorldClock.every(STEP, Festivals::step);
        Games.register();
    }

    /**
     * The world is closing. A festival breaks up when its host leaves the stage, and closing the world takes everyone
     * away, so each one ends as it would then: the Games' stakes are refunded, nothing is won, and the town's members
     * are told when they next log in.
     */
    public static void stopping(MinecraftServer server) {
        for (Session s : List.copyOf(running.get().values())) {
            running.get().remove(s.town);
            Games.clear(server, s);
            TownSavedData.get(server).get(s.town).ifPresent(t -> dev.primordia.neoforge.util.Notices.later(server,
                    RivalCities.members(server, t), Notify.text(Notify.Tone.NOTE, "civ.festivals.closed_world", t.name())));
        }
    }

    /** For tests: ends a town's festival at once, sending its guests home, with nothing won. */
    public static void forTestsEnd(MinecraftServer server, UUID town) {
        Session s = running.get().remove(town);
        if (s != null) Games.clear(server, s);
    }

    static java.util.Collection<Session> all() {
        return running.get().values();
    }

    public static Optional<Session> running(UUID town) {
        return Optional.ofNullable(running.get().get(town));
    }

    // ---- the stage --------------------------------------------------------------------------------------------

    /** The town's stages: the lectern of each finished Temple (or the Temple's centre if the lectern is gone). */
    public static List<BlockPos> stages(MinecraftServer server, Town t) {
        List<BlockPos> out = new ArrayList<>();
        ServerLevel level = Visitors.level(server, t).orElse(null);
        BlockPos hall = new BlockPos(t.hall().x(), t.hall().y(), t.hall().z());
        for (TownBuilding.Placed b : Influence.landmarks(server, t)) {
            BlockPos o = TownBuildings.origin(hall, b, t.hall().y());
            BlockPos found = null;
            if (level != null && level.isLoaded(o))
                for (BlockPos p : BlockPos.betweenClosed(o.offset(-2, -2, -2), o.offset(2, 4, 2)))
                    if (level.getBlockState(p).is(Blocks.LECTERN)) { found = p.immutable(); break; }
            out.add(found != null ? found : o.above());
        }
        return out;
    }

    static Optional<BlockPos> stageNear(MinecraftServer server, Town t, BlockPos at, double range) {
        for (BlockPos s : stages(server, t)) if (s.distSqr(at) <= range * range) return Optional.of(s);
        return Optional.empty();
    }

    /** The Temple's lectern shows the festival menu to a member of its town. */
    static void lecternUsed(PlayerInteractEvent.RightClickBlock e) {
        if (!(e.getEntity() instanceof ServerPlayer p) || e.getHand() != net.minecraft.world.InteractionHand.MAIN_HAND) return;
        if (!Influence.enabled() || !e.getLevel().getBlockState(e.getPos()).is(Blocks.LECTERN)) return;
        Optional<Town> t = RivalCities.townOf(p.server, p.getUUID());
        if (t.isEmpty() || stageNear(p.server, t.get(), e.getPos(), 1.5).isEmpty()) return;
        e.setCanceled(true);
        e.setCancellationResult(InteractionResult.SUCCESS);
        menu(p, t.get(), e.getPos());
    }

    /** The menu: what the next festival would be, what it costs, and a button for each kind. */
    static void menu(ServerPlayer p, Town t, BlockPos stage) {
        menu(p, t, stage, List.of());
    }

    /** The festival menu on a readout card, under {@code first} (the renown lines, for /festival status). */
    static void menu(ServerPlayer p, Town t, BlockPos stage, List<String> first) {
        MinecraftServer server = p.server;
        InfluenceData.Plan plan = InfluenceData.get(server).plan(t.id());
        Notify.Readout out = Notify.readout("hall", Notify.text("civ.festivals.festival_stage", t.name()));
        for (String line : first) out.line(Component.literal(line));
        if (!first.isEmpty()) out.line(Component.empty());
        Optional<Session> now = running(t.id());
        if (now.isPresent()) {
            out.line(Notify.Tone.PLAIN, "civ.festivals.under_way", now.get().kind.displayName).send(p);
            return;
        }
        List<String> names = new ArrayList<>();
        for (UUID g : plan.guests()) RivalCityData.get(server).get(g).ifPresent(c -> names.add(c.name()));
        out.line(Component.literal(names.isEmpty() ? "No guests of honour yet. Invite a city at its Hall, in person."
                : "Guests of honour: " + String.join(", ", names)).withStyle(ChatFormatting.YELLOW));
        boolean free = free(t, plan);
        out.line(Component.literal(free ? "Your first festival is free (Hearthbound)."
                : "The feast table takes " + dev.primordia.core.civ.TownGoods.FESTIVAL_FOOD + " food and " + Money.text(dev.primordia.core.civ.CivTuning.money(InfluenceRules.FESTIVAL_MONEY)).getString()
                + ". Foods in a barrel or chest by the lectern add variety; music, banners and fireworks add more.").withStyle(ChatFormatting.GRAY));
        refusal(server, t, p, false).ifPresent(r -> out.line(Component.literal(r).withStyle(ChatFormatting.RED)));
        MutableComponent row = Component.empty();
        for (InfluenceRules.Kind k : InfluenceRules.Kind.values())
            row.append(Influence.button("[Hold a " + k.displayName + "] ", "/festival " + k.name().toLowerCase(), k.description));
        out.line(Component.empty()).line(row).send(p);
    }

    static boolean free(Town t, InfluenceData.Plan plan) {
        return t.style() == TownStyle.HEARTHBOUND && !plan.freeUsed();
    }

    /** Why the town can't hold a festival now, or empty. {@code anyTime} skips the dusk check (tests). */
    static Optional<String> refusal(MinecraftServer server, Town t, ServerPlayer host, boolean anyTime) {
        if (running.get().containsKey(t.id())) return Optional.of("A festival is already under way.");
        if (Influence.landmarks(server, t).isEmpty()) return Optional.of("Festivals are held at a Temple. Build one first.");
        InfluenceData.Plan plan = InfluenceData.get(server).plan(t.id());
        long online = TownSavedData.get(server).onlineDays(t.id());
        if (online - plan.lastFestival() < InfluenceRules.COOLDOWN_DAYS)
            return Optional.of("The town is still resting from its last festival. Try again in "
                    + (InfluenceRules.COOLDOWN_DAYS - (online - plan.lastFestival())) + " day(s).");
        if (!anyTime && !InfluenceRules.dusk(WorldClock.dayTime(server))) return Optional.of("Festivals begin at dusk. Come back as the sun sets.");
        if (!free(t, plan)) {
            int food = TribeSavedData.get(server).get(t.id()).map(tr -> tr.food()).orElse(0);
            int money = Money.fund(server, t.id()), cost = dev.primordia.core.civ.CivTuning.money(InfluenceRules.FESTIVAL_MONEY);
            if (food < dev.primordia.core.civ.TownGoods.FESTIVAL_FOOD || money < cost)
                return Optional.of("The feast table needs " + dev.primordia.core.civ.TownGoods.FESTIVAL_FOOD + " food (you have " + food + ") and "
                        + Money.text(cost).getString() + " in the town's fund (it has " + Money.number(money) + "). A hungry town can't host.");
        }
        return Optional.empty();
    }

    // ---- starting -----------------------------------------------------------------------------------------------

    /** The host starts a festival at the stage they stand by. Returns the session, or empty with the reason told. */
    public static Optional<Session> start(ServerPlayer host, InfluenceRules.Kind kind, boolean anyTime) {
        MinecraftServer server = host.server;
        Optional<Town> t = RivalCities.townOf(server, host.getUUID());
        if (t.isEmpty()) return refuse(host, "Found a town first.");
        if (!dev.primordia.neoforge.civ.Roles.check(host, t.get(), dev.primordia.core.civ.TownRoles.Act.FESTIVAL)) return Optional.empty();
        Optional<BlockPos> stage = host.level().dimension().location().toString().equals(t.get().hall().dim())
                ? stageNear(server, t.get(), host.blockPosition(), STAGE_RANGE) : Optional.empty();
        if (stage.isEmpty()) return refuse(host, "Stand on your Temple's stage to hold a festival.");
        Optional<String> no = refusal(server, t.get(), host, anyTime);
        if (no.isPresent()) return refuse(host, no.get());
        if ((kind == InfluenceRules.Kind.GAMES || kind == InfluenceRules.Kind.FAIR) && Games.rival(server, t.get(), InfluenceData.get(server).plan(t.get().id()).guests()).isEmpty())
            return refuse(host, kind == InfluenceRules.Kind.GAMES ? "No city will send champions yet. Meet a neighbour first."
                    : "No city will send buyers yet. Meet a neighbour first.");
        return Optional.of(begin(host, t.get(), kind, stage.get()));
    }

    static <T> Optional<T> refuse(ServerPlayer p, String why) {
        dev.primordia.neoforge.util.Notify.bar(p, Component.literal(why).withStyle(ChatFormatting.RED));
        return Optional.empty();
    }

    /** Pays for the table, counts what's around the stage, and opens the festival. */
    static Session begin(ServerPlayer host, Town t, InfluenceRules.Kind kind, BlockPos stage) {
        MinecraftServer server = host.server;
        ServerLevel level = host.serverLevel();
        InfluenceData.Plan plan = InfluenceData.get(server).plan(t.id());
        boolean free = free(t, plan);
        if (!free) {
            Tribes.takeFood(server, t.id(), dev.primordia.core.civ.TownGoods.FESTIVAL_FOOD);
            Money.charge(server, t.id(), dev.primordia.core.civ.CivTuning.money(InfluenceRules.FESTIVAL_MONEY), MoneyRules.FESTIVAL);
        }
        int foods = takeTable(level, stage);
        boolean music = false, banners = false;
        for (BlockPos p : BlockPos.betweenClosed(stage.offset(-STAGE_RANGE, -3, -STAGE_RANGE), stage.offset(STAGE_RANGE, 4, STAGE_RANGE))) {
            var s = level.getBlockState(p);
            if (s.is(Blocks.JUKEBOX) || s.is(Blocks.NOTE_BLOCK)) music = true;
            if (s.getBlock() instanceof net.minecraft.world.level.block.AbstractBannerBlock) banners = true;
        }
        // Guests still able to come: not held by the town, still on its Atlas.
        RivalCityData rd = RivalCityData.get(server);
        long online = TownSavedData.get(server).onlineDays(t.id());
        List<UUID> guests = new ArrayList<>();
        List<Display> likes = new ArrayList<>();
        for (UUID g : plan.guests()) {
            Optional<RivalCity> c = rd.get(g);
            if (c.isEmpty() || rd.standing(g, t.id(), online).holds()) continue;
            guests.add(g);
            likes.addAll(tasteOf(server, c.get()));
        }
        UUID grand = null;
        if (guests.size() == 1) {
            CityStanding s = rd.standing(guests.get(0), t.id(), online);
            if (s.progress(Influence.ROUTE, Influence.ENVOY) > 0 && InfluenceRules.envoy(s.bar(dev.primordia.core.civ.rival.Bar.SWAY), s.progress(Influence.ROUTE, Influence.HONOURED)))
                grand = guests.get(0);
        }
        List<Display> asks = kind == InfluenceRules.Kind.SONG ? InfluenceRules.asks(level.getRandom().nextLong(), likes, InfluenceRules.ASKS) : List.of();
        Session s = new Session(t.id(), host.getUUID(), kind, t.hall().dim(), stage, guests, asks, foods, music, banners, free, grand);
        if (kind == InfluenceRules.Kind.GAMES || kind == InfluenceRules.Kind.FAIR)
            s.rival = Games.rival(server, t, guests).map(RivalCity::id).orElse(null);
        if (kind == InfluenceRules.Kind.FAIR)
            s.lots = Fair.lots(level.getRandom().nextLong(), s.rival == null ? null : rd.get(s.rival).orElse(null));
        running.get().put(t.id(), s);
        level.playSound(null, stage, PrimordiaSounds.TOWN_BELL.get(), SoundSource.BLOCKS, 1.5f, 1.0f);
        dev.primordia.neoforge.clock.WorldClock.later(server, 40, () -> dev.primordia.neoforge.civ.Anthems.play(server, t.id())); // after the bell
        String who = guests.isEmpty() ? "no guests of honour" : guests.size() + (guests.size() == 1 ? " guest" : " guests") + " of honour";
        Influence.tell(server, t, Notify.text("civ.festivals.begins_at_temple_with", (grand != null ? "The Grand Festival" : "A " + kind.displayName), t.name(), who, foods, (foods == 1 ? " food" : " foods"))
                .withStyle(ChatFormatting.GOLD));
        if (kind == InfluenceRules.Kind.FAIR) Fair.announce(host, s);
        if (kind == InfluenceRules.Kind.GAMES)
            Notify.news(host, Notify.Tone.HINT, "civ.festivals.stay_by_stage_three");
        if (kind == InfluenceRules.Kind.GAMES) RivalGames.begin(server, t, s);
        if (kind == InfluenceRules.Kind.SONG)
            Notify.news(host, Notify.Tone.NEWS, "civ.festivals.stay_in_social_stance");
        return s;
    }

    /** Takes one of each different food from the containers by the stage; returns how many different foods there were. */
    static int takeTable(ServerLevel level, BlockPos stage) {
        Set<Item> seen = new LinkedHashSet<>();
        for (BlockPos p : BlockPos.betweenClosed(stage.offset(-TABLE_RANGE, -2, -TABLE_RANGE), stage.offset(TABLE_RANGE, 2, TABLE_RANGE))) {
            if (!(level.getBlockEntity(p) instanceof Container box)) continue;
            for (int i = 0; i < box.getContainerSize(); i++) {
                ItemStack st = box.getItem(i);
                if (st.isEmpty() || !st.has(DataComponents.FOOD) || seen.contains(st.getItem())) continue;
                seen.add(st.getItem());
                st.shrink(1);
                box.setChanged();
            }
        }
        return seen.size();
    }

    /** The displays a city's species likes (from a creature of its kind, built from its body). */
    static List<Display> tasteOf(MinecraftServer server, RivalCity c) {
        return dev.primordia.neoforge.species.SpeciesRegistry.get(server).find(c.species()).map(sp -> {
            var g = sp.body();
            return dev.primordia.core.social.Taste.generate(g.id().getMostSignificantBits() ^ g.id().getLeastSignificantBits(),
                    dev.primordia.core.social.SocialRules.powers(g, dev.primordia.neoforge.data.PartDataLoader.INSTANCE),
                    dev.primordia.core.progress.Diet.OMNIVORE).likes();
        }).orElse(List.of());
    }

    // ---- the performance ----------------------------------------------------------------------------------------

    static void step(MinecraftServer server) {
        for (Session s : new ArrayList<>(running.get().values())) advance(server, s, STEP);
    }

    /** Moves a festival on by {@code ticks}: asks, the host's presence, fireworks, and the end. Public for tests. */
    public static void advance(MinecraftServer server, Session s, int ticks) {
        Optional<Town> t = TownSavedData.get(server).get(s.town);
        ServerLevel level = t.flatMap(tt -> Visitors.level(server, tt)).orElse(null);
        if (t.isEmpty() || level == null) { running.get().remove(s.town); return; }
        int before = s.askIndex();
        int buyerBefore = s.kind == InfluenceRules.Kind.FAIR ? Fair.buyerIndex(s) : -1;
        s.t += ticks;
        ServerPlayer host = server.getPlayerList().getPlayer(s.host);
        if (host == null || host.isRemoved() || !host.level().dimension().location().toString().equals(s.dim)
                || host.blockPosition().distSqr(s.stage) > (double) (STAGE_RANGE * 2) * (STAGE_RANGE * 2)) {
            running.get().remove(s.town);
            Games.clear(server, s);
            Influence.tell(server, t.get(), Notify.text("civ.festivals.festival_broke_up_host").withStyle(ChatFormatting.RED));
            return;
        }
        if (!s.fireworks && !level.getEntitiesOfClass(FireworkRocketEntity.class, new AABB(s.stage).inflate(FIREWORK_RANGE)).isEmpty()) {
            s.fireworks = true;
            Notify.bar(host, Notify.Tone.NEWS, "civ.festivals.fireworks_crowd_roars");
        }
        if (s.t % 40 < ticks) level.sendParticles(ParticleTypes.NOTE, s.stage.getX() + 0.5, s.stage.getY() + 1.5, s.stage.getZ() + 0.5, 3, 1.5, 0.5, 1.5, 1);
        int now = s.askIndex();
        if (now >= 0 && now != before) {
            s.asked++;
            Display d = s.asks.get(now);
            ItemStack icon = ImpressEncounter.icon(new dev.primordia.core.social.Taste.Wish(Optional.of(d)), null);
            for (CreatureEntity c : level.getEntitiesOfClass(CreatureEntity.class, new AABB(s.stage).inflate(16), Visitors::isVisitor))
                c.setImpressDisplay(icon, 50);
            level.playSound(null, s.stage, PrimordiaSounds.FESTIVAL_BELL.get(), SoundSource.BLOCKS, 1.0f, 1.2f);
        }
        if (now >= 0 && s.answeredAsk != now) {
            int window = InfluenceRules.window(Social.power(host, s.asks.get(now)));
            if (s.sinceAsk() < window)
                Notify.bar(host, Notify.Tone.NEWS, "civ.festivals.crowd_asks_for", s.asks.get(now).displayName);
        }
        if (s.kind == InfluenceRules.Kind.FAIR) Fair.tick(server, level, host, s, buyerBefore);
        if (s.kind == InfluenceRules.Kind.GAMES && Games.tick(server, level, host, s, ticks)) { finish(server, t.get(), s); return; }
        if (s.t >= s.length()) finish(server, t.get(), s);
    }

    /** A display from the host or a teammate answers the crowd's ask while its window is open. */
    public static void answer(ServerPlayer p, Display d, int power) {
        if (RivalGames.display(p, d, power)) return; // a fighter in a rival display round answers the round, not the Song
        Optional<Town> t = RivalCities.townOf(p.server, p.getUUID());
        if (t.isEmpty()) return;
        Session s = running.get().get(t.get().id());
        if (s == null || p.blockPosition().distSqr(s.stage) > (double) (STAGE_RANGE * 2) * (STAGE_RANGE * 2)) return;
        answer(p.serverLevel(), s, d, power);
    }

    /** Answers the open ask; returns whether it was a hit. Public for tests. */
    public static boolean answer(ServerLevel level, Session s, Display d, int power) {
        int i = s.askIndex();
        if (i < 0 || s.answeredAsk == i || s.sinceAsk() >= InfluenceRules.window(power)) return false;
        s.answeredAsk = i;
        boolean hit = s.asks.get(i) == d;
        if (hit) {
            s.hits++;
            level.sendParticles(ParticleTypes.HEART, s.stage.getX() + 0.5, s.stage.getY() + 1.5, s.stage.getZ() + 0.5, 6, 2, 0.5, 2, 0);
            level.playSound(null, s.stage, PrimordiaSounds.FESTIVAL_CHIME.get(), SoundSource.BLOCKS, 1.0f, 1.0f + s.hits / 12f);
        } else {
            level.playSound(null, s.stage, PrimordiaSounds.FESTIVAL_BASS.get(), SoundSource.BLOCKS, 1.0f, 0.6f);
        }
        for (CreatureEntity c : level.getEntitiesOfClass(CreatureEntity.class, new AABB(s.stage).inflate(16), Visitors::isVisitor))
            c.setImpressDisplay(ItemStack.EMPTY, -1);
        return hit;
    }

    // ---- the end ------------------------------------------------------------------------------------------------

    /** The result: loyalty to every city in range (full to guests of honour), and the Grand Festival's win. */
    static void finish(MinecraftServer server, Town t, Session s) {
        running.get().remove(s.town);
        RivalGames.settle(server, t, s);
        Games.clear(server, s);
        ServerPlayer host = server.getPlayerList().getPlayer(s.host);
        boolean call = host != null && Social.power(host, Display.CALL) > 0;
        int stars = s.stars();
        dev.primordia.neoforge.civ.Moods.festival(server, t, stars);
        guests(server, t, s);
        dev.primordia.neoforge.civ.rival.CityAsks.festival(server, t, java.util.Set.copyOf(s.guests), stars);
        // Cheer for every member at the stage (cheer-design.md): stars earn it, being there collects it.
        ServerLevel cheerLevel = server.getLevel(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.DIMENSION,
                net.minecraft.resources.ResourceLocation.parse(s.dim)));
        if (cheerLevel != null) dev.primordia.neoforge.civ.Cheer.dropForMembers(cheerLevel, t, s.stage,
                dev.primordia.core.civ.CheerRules.festival(stars), dev.primordia.core.civ.CheerRules.REACH);
        int full = InfluenceRules.value(s.kind, stars, new InfluenceRules.Extras(s.music, s.fireworks, s.banners), s.foods, call);
        LoyaltySource source = switch (s.kind) {
            case SONG -> LoyaltySource.SONG;
            case GAMES -> LoyaltySource.GAMES;
            case FAIR -> LoyaltySource.FAIR;
            default -> LoyaltySource.FEAST;
        };
        RivalCityData data = RivalCityData.get(server);
        long online = TownSavedData.get(server).onlineDays(t.id());
        int renown = Influence.renown(server, t).total();
        List<String> lines = new ArrayList<>();
        for (UUID id : data.atlas(t.id())) {
            Optional<RivalCity> c = data.get(id);
            Optional<CityStanding> st = data.existing(id, t.id());
            if (c.isEmpty() || st.isEmpty() || !st.get().met() || st.get().holds()) continue;
            boolean guest = s.guests.contains(id);
            if (!guest && !InfluenceRules.inRange(Influence.distance(t, c.get()))) continue;
            int got = Influence.gain(server, t, c.get(), InfluenceRules.share(full, guest), source, renown);
            if (guest) {
                RivalCities.putProgress(server, id, t.id(), Influence.ROUTE, Influence.HONOURED,
                        RivalCities.progress(server, id, t.id(), Influence.ROUTE, Influence.HONOURED) + 1);
            }
            RivalCities.putProgress(server, id, t.id(), Influence.ROUTE, Influence.FESTIVALS,
                    RivalCities.progress(server, id, t.id(), Influence.ROUTE, Influence.FESTIVALS) + 1);
            if (got != 0) lines.add(c.get().name() + " +" + got + (guest ? " (guest of honour)" : ""));
        }
        InfluenceData.get(server).put(t.id(), InfluenceData.get(server).plan(t.id()).held(online, s.free));
        String starText = stars + (stars == 1 ? " star" : " stars");
        Influence.tell(server, t, Notify.text("civ.festivals.over", s.kind.displayName, starText, (s.kind == InfluenceRules.Kind.SONG ? " (" + s.hits + " of " + s.asks.size() + " asks answered)"
                : s.kind == InfluenceRules.Kind.GAMES ? " (" + s.wins + " of " + InfluenceRules.BOUTS + " bouts won)"
                : s.kind == InfluenceRules.Kind.FAIR ? " (" + s.sold + " of " + s.lots.size() + " buyers served)" : ""))
                .withStyle(ChatFormatting.GOLD));
        if (!lines.isEmpty()) Influence.tell(server, t, Component.literal(String.join(", ", lines)).withStyle(ChatFormatting.LIGHT_PURPLE));
        else Influence.tell(server, t, Notify.text("civ.festivals.no_city_in_range").withStyle(ChatFormatting.GRAY));
        if (s.grand != null) {
            Optional<RivalCity> c = data.get(s.grand);
            Optional<CityStanding.Held> held = data.existing(s.grand, t.id()).flatMap(CityStanding::held);
            // The festival's own gains may have carried it to 100 and joined it already: that is still tonight's win.
            boolean joinedTonight = held.filter(h -> h.kind() == HeldKind.KINDRED && h.since() == online).isPresent();
            boolean already = held.isPresent();
            if (c.isPresent() && joinedTonight) {
                hangBanner(server, t, s.stage, c.get());
            } else if (c.isPresent() && !already && InfluenceRules.grandWin(true, s.guests.size(), stars)) {
                int loyalty = data.existing(s.grand, t.id()).map(x -> x.bar(dev.primordia.core.civ.rival.Bar.SWAY)).orElse(InfluenceRules.GRAND_LOYALTY);
                if (RivalCities.join(server, s.grand, t.id(), HeldKind.KINDRED, loyalty))
                    hangBanner(server, t, s.stage, c.get());
            } else if (c.isPresent() && !already) {
                Influence.tell(server, t, Notify.text("civ.festivals.envoy_wanted_two_stars", c.get().name())
                        .withStyle(ChatFormatting.GRAY));
            }
        }
        if (s.kind == InfluenceRules.Kind.FEAST && host != null) {
            ServerLevel level = host.serverLevel();
            level.sendParticles(ParticleTypes.HAPPY_VILLAGER, s.stage.getX() + 0.5, s.stage.getY() + 1, s.stage.getZ() + 0.5, 20, 3, 1, 3, 0);
        }
    }

    /** Players from other towns at the stage: each of their towns warms to yours (rival-multiplayer step 2). */
    static void guests(MinecraftServer server, Town t, Session s) {
        Set<UUID> towns = new LinkedHashSet<>();
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            if (!p.level().dimension().location().toString().equals(s.dim) || p.blockPosition().distSqr(s.stage) > (double) (STAGE_RANGE * 2) * (STAGE_RANGE * 2))
                continue;
            RivalCities.townOf(server, p.getUUID()).filter(o -> !o.id().equals(t.id())).ifPresent(o -> towns.add(o.id()));
        }
        for (UUID o : towns) {
            dev.primordia.neoforge.civ.Diplomacy.change(server, t.id(), o, dev.primordia.core.civ.TownDiplomacy.FESTIVAL_GUEST);
            TownSavedData.get(server).get(o).ifPresent(ot -> Notify.chatAll(server, RivalCities.members(server, ot), Notify.Tone.NEWS,
                    "civ.diplomacy.festival_guests", t.name(), dev.primordia.core.civ.TownDiplomacy.FESTIVAL_GUEST));
        }
    }

    /** The joined city's banner goes up on the stage, in its colour. */
    static void hangBanner(MinecraftServer server, Town t, BlockPos stage, RivalCity c) {
        ServerLevel level = Visitors.level(server, t).orElse(null);
        if (level == null) return;
        var banner = BannerBlock.byColor(nearestDye(dev.primordia.neoforge.civ.rival.Civilizations.colour(server, c)));
        for (BlockPos p : BlockPos.betweenClosed(stage.offset(-2, 0, -2), stage.offset(2, 0, 2))) {
            if (p.equals(stage) || !level.getBlockState(p).isAir() || !level.getBlockState(p.below()).isSolid()) continue;
            level.setBlockAndUpdate(p.immutable(), banner.defaultBlockState());
            level.sendParticles(ParticleTypes.TOTEM_OF_UNDYING, p.getX() + 0.5, p.getY() + 1, p.getZ() + 0.5, 30, 0.5, 1, 0.5, 0.3);
            return;
        }
    }

    static DyeColor nearestDye(int rgb) {
        DyeColor best = DyeColor.WHITE;
        long bestD = Long.MAX_VALUE;
        for (DyeColor d : DyeColor.values()) {
            int c = d.getTextureDiffuseColor();
            long dr = ((c >> 16) & 255) - ((rgb >> 16) & 255), dg = ((c >> 8) & 255) - ((rgb >> 8) & 255), db = (c & 255) - (rgb & 255);
            long dist = dr * dr + dg * dg + db * db;
            if (dist < bestD) { bestD = dist; best = d; }
        }
        return best;
    }

    // ---- the command --------------------------------------------------------------------------------------------

    static void commands(RegisterCommandsEvent e) {
        e.getDispatcher().register(Commands.literal("festival")
                .executes(c -> status(c))
                .then(Commands.literal("feast").executes(c -> hold(c, InfluenceRules.Kind.FEAST)))
                .then(Commands.literal("song").executes(c -> hold(c, InfluenceRules.Kind.SONG)))
                .then(Commands.literal("games").executes(c -> hold(c, InfluenceRules.Kind.GAMES)))
                .then(Commands.literal("fair").executes(c -> hold(c, InfluenceRules.Kind.FAIR)))
                .then(Commands.literal("invite").executes(c -> Influence.invite(c.getSource().getPlayerOrException()) ? 1 : 0)));
    }

    static int hold(CommandContext<CommandSourceStack> c, InfluenceRules.Kind kind) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        return start(c.getSource().getPlayerOrException(), kind, false).isPresent() ? 1 : 0;
    }

    static int status(CommandContext<CommandSourceStack> c) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayer p = c.getSource().getPlayerOrException();
        Optional<Town> t = RivalCities.townOf(p.server, p.getUUID());
        if (t.isEmpty()) { Notify.bar(p, Notify.Tone.DANGER, "civ.festivals.found_town_first"); return 0; }
        List<BlockPos> st = stages(p.server, t.get());
        menu(p, t.get(), st.isEmpty() ? p.blockPosition() : st.get(0), Influence.renown(p.server, t.get()).lines());
        return 1;
    }
}
