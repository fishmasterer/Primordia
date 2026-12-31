package dev.primordia.neoforge.civ;

import dev.primordia.neoforge.util.Notify;

import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.api.event.PlayerProgressEvent;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.TownFounding;
import dev.primordia.core.civ.TownRules;
import dev.primordia.core.civ.TownStyle;
import dev.primordia.core.claim.ChunkRef;
import dev.primordia.core.claim.ClaimMap;
import dev.primordia.core.claim.Claimant;
import dev.primordia.core.claim.Relation;
import dev.primordia.core.ownership.Settlement;
import dev.primordia.core.stage.Stage;
import dev.primordia.core.tribe.Tribe;
import dev.primordia.core.tribe.TribeCard;
import dev.primordia.core.tribe.TribeMember;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.claim.Claims;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.entity.NestBlockEntity;
import dev.primordia.neoforge.network.Net;
import dev.primordia.neoforge.network.OpenTownHallPayload;
import dev.primordia.neoforge.network.TownHallActionPayload;
import dev.primordia.neoforge.ownership.OwnershipData;
import dev.primordia.neoforge.stage.Stages;
import dev.primordia.neoforge.tribe.TotemBlockEntity;
import dev.primordia.neoforge.tribe.TribeCards;
import dev.primordia.neoforge.tribe.Tribes;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitlesAnimationPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Founding a town: the Tribe to Civilization step. The tribe's chief, once the tribe stage is finished (all rivals won
 * and 14 members, latched by the tribe), crafts a Town Hall, places it on the tribe's land and uses it. The town is
 * the same settlement as the tribe ({@link Town}), so members become citizens and keep their roles, huts and the Totem
 * keep working, the land grows to 7x7 chunks, and the player enters the civilization stage. Rules: {@link TownFounding}.
 *
 * <p>Spore's tribe-to-civ step was a cutscene: the tribe's hut became the City Hall, the tribal card set the city's
 * type, and the creatures were gone. Here the step is an act the player chooses, the creature is still them, and the
 * card only sets a cost-only {@link TownStyle}.
 */
public final class Towns {
    private Towns() {}

    static final ResourceLocation RECIPE = ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "town_hall");
    static final ResourceLocation CHEST_RECIPE = ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "town_chest");

    public static void register() {
        NeoForge.EVENT_BUS.addListener(Towns::onStageCompleted);
        Roles.register();
        dev.primordia.neoforge.vanilla.TownTies.register();
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedInEvent e) -> {
            if (e.getEntity() instanceof ServerPlayer p && (readyToFound(p) || ledBy(p).isPresent())) unlockRecipe(p);
        });
    }

    public static Optional<Town> ledBy(ServerPlayer p) {
        return TownSavedData.get(p.server).ledBy(p.getUUID());
    }

    /**
     * The town the player lives in: the one they lead, else the oldest a teammate leads. Teammates may each lead a
     * town; those towns are allied while their leaders share a team ({@link TeamTowns}).
     */
    public static Optional<Town> teamTown(ServerPlayer p) {
        return dev.primordia.neoforge.civ.rival.RivalCities.townOf(p.server, p.getUUID());
    }

    /**
     * Whether the player may found a town as far as stages go ("Ready to found a town"): they finished the tribe stage
     * and haven't entered Civilization, or they are past it without a town (they left their team, or their tribe died
     * out) and their own tribe has met the town goal.
     */
    public static boolean readyToFound(ServerPlayer p) {
        String stage = Stages.current(p);
        if (Stage.TRIBE.equals(stage)) return Stages.readyToEnter(p);
        return Stage.order(stage) > Stage.order(Stage.TRIBE) && ledBy(p).isEmpty() && Tribes.readyForTown(p.server, p.getUUID());
    }

    // ---- the ready moment ---------------------------------------------------------------------------------------

    /** The tribe stage finished: a title, the Town Hall recipe and one line on how to found. */
    static void onStageCompleted(PlayerProgressEvent.StageCompleted e) {
        if (!Stage.TRIBE.equals(e.getStage()) || e.advanced()) return;
        ServerPlayer p = e.getServerPlayer();
        if (Tribes.ledBy(p).isEmpty() && Tribes.teamTribe(p).isPresent() || teamTown(p).isPresent()) return; // TeamStages tells them
        unlockRecipe(p);
        p.connection.send(new ClientboundSetTitlesAnimationPacket(10, 70, 20));
        p.connection.send(new ClientboundSetTitleTextPacket(Notify.text("civ.towns.ready_found_town").withStyle(ChatFormatting.GOLD)));
        p.connection.send(new ClientboundSetSubtitleTextPacket(Notify.text("civ.towns.tribe_has_outgrown_camp")));
        Notify.news(p, Notify.Tone.HINT, "civ.towns.craft_town_hall_from");
    }

    public static void unlockRecipe(ServerPlayer p) {
        p.server.getRecipeManager().byKey(RECIPE).ifPresent(r -> p.awardRecipes(List.of(r)));
        if (ledBy(p).isPresent()) p.server.getRecipeManager().byKey(CHEST_RECIPE).ifPresent(r -> p.awardRecipes(List.of(r)));
    }

    // ---- the checks -------------------------------------------------------------------------------------------

    /** The site as {@link TownFounding} sees it, for a player and a dimension. */
    static TownFounding.Site site(ServerPlayer p, ServerLevel level) {
        MinecraftServer server = p.server;
        Optional<Tribe> tribe = Tribes.ledBy(p);
        Optional<Claimant> land = tribe.map(t -> new Claimant(Claimant.SETTLEMENT, t.id()));
        boolean hasTown = tribe.isPresent() && TownSavedData.get(server).get(tribe.get().id()).isPresent();
        return new TownFounding.Site(readyToFound(p) || hasTown, land, hasTown,
                c -> Claims.map(server).ownerAt(c),
                owner -> friendly(server, p.getUUID(), owner),
                c -> strangerHomeIn(p, level, c, land));
    }

    static Optional<TownFounding.Refusal> placeRefusal(ServerPlayer p, ServerLevel level, BlockPos pos) {
        if (ledBy(p).isPresent()) {
            // A leader may raise a new Hall on the town's land, which moves the town's Hall there.
            return TownFounding.placeRefusal(site(p, level), ChunkRef.ofBlock(dim(level), pos.getX(), pos.getZ()))
                    .filter(r -> r != TownFounding.Refusal.HAS_TOWN);
        }
        Optional<TownFounding.Refusal> r = TownFounding.placeRefusal(site(p, level), ChunkRef.ofBlock(dim(level), pos.getX(), pos.getZ()));
        if (r.isPresent()) return r;
        // Nests and creature storage design, step 5: a new town grows from the camp, so its Hall goes beside the Totem.
        Optional<Tribe> tribe = Tribes.ledBy(p);
        if (tribe.isPresent() && dev.primordia.neoforge.tribe.SeaCamp.at(level, tribe.get())) return Optional.of(TownFounding.Refusal.IN_THE_SEA);
        return tribe.isPresent() && besideTotem(level, tribe.get(), pos) ? Optional.empty() : Optional.of(TownFounding.Refusal.NOT_BY_TOTEM);
    }

    /** How far from its tribe's Totem a new Hall may stand, in blocks across the ground. */
    public static final int HALL_BY_TOTEM = 2;

    /**
     * Whether {@code pos} is beside {@code tribe}'s Totem: within {@link #HALL_BY_TOTEM} blocks across, on the Totem's
     * own ground or on the ground of the Nest it stands on (one lower).
     */
    public static boolean besideTotem(ServerLevel level, Tribe tribe, BlockPos pos) {
        Tribe.Totem t = tribe.totem();
        if (!t.dim().equals(dim(level))) return false;
        int dy = t.y() - pos.getY();
        return (dy == 0 || dy == 1) && Math.max(Math.abs(t.x() - pos.getX()), Math.abs(t.z() - pos.getZ())) <= HALL_BY_TOTEM;
    }

    /** Why the player can't found at this Hall now, if they can't (the screen shows it too). */
    public static Optional<TownFounding.Refusal> foundingRefusal(ServerPlayer p, TownHallBlockEntity hall) {
        if (!(hall.getLevel() instanceof ServerLevel level)) return Optional.of(TownFounding.Refusal.GATE);
        BlockPos pos = hall.getBlockPos();
        return TownFounding.foundRefusal(site(p, level), ChunkRef.ofBlock(dim(level), pos.getX(), pos.getZ()));
    }

    static boolean friendly(MinecraftServer server, UUID player, Claimant owner) {
        Relation r = Claims.relation(server, player, owner);
        return r == Relation.MEMBER || r == Relation.ALLY;
    }

    /** Whether a loaded chunk holds a Nest the player may not use, or another tribe's Totem. */
    static boolean strangerHomeIn(ServerPlayer p, ServerLevel level, ChunkRef c, Optional<Claimant> own) {
        if (!c.dim().equals(dim(level)) || !level.hasChunk(c.x(), c.z())) return false;
        LevelChunk chunk = level.getChunk(c.x(), c.z());
        for (BlockEntity be : chunk.getBlockEntities().values()) {
            if (be instanceof NestBlockEntity nest && nest.owner() != null && !nest.mayUse(p)) return true;
            if (be instanceof TotemBlockEntity t && t.tribe().isPresent()
                    && own.map(o -> !o.id().equals(t.tribe().get())).orElse(true)
                    && !friendly(p.server, p.getUUID(), new Claimant(Claimant.SETTLEMENT, t.tribe().get()))) return true;
        }
        return false;
    }

    /** One chat line naming the rule that failed. */
    public static Component refusal(TownFounding.Refusal r) {
        String text = switch (r) {
            case GATE -> "Not ready yet: win all three rival tribes and reach 14 members.";
            case NO_TRIBE -> "A town grows from a tribe. Only a tribe's chief can found one.";
            case HAS_TOWN -> "Your tribe is a town already.";
            case OTHER_WORLD -> "A Town Hall can only stand on your home planet, in the Overworld.";
            case OUTSIDE_LAND -> "The Town Hall must stand on your tribe's own land.";
            case IN_THE_SEA -> "A town can't stand on the sea floor yet. Take your Totem down and raise it on a Nest of yours on land: the tribe and its land come with you.";
            case NOT_BY_TOTEM -> "Place the Town Hall right beside your tribe's Totem: the town grows from your camp.";
        };
        return Component.literal(text).withStyle(ChatFormatting.RED);
    }

    // ---- using the Hall ---------------------------------------------------------------------------------------

    static void use(ServerPlayer p, TownHallBlockEntity hall) {
        if (hall.town().isEmpty()) {
            if (hall.placer().filter(p.getUUID()::equals).isEmpty()) {
                Notify.bar(p, Notify.Tone.NOTE, "civ.towns.only_creature_who_raised");
                return;
            }
            openScreen(p, hall);
            return;
        }
        Optional<Town> town = TownSavedData.get(p.server).get(hall.town().get());
        if (town.isEmpty()) {
            Notify.bar(p, Notify.Tone.NOTE, "civ.towns.this_town_hall_belongs");
            return;
        }
        if (!friendly(p.server, p.getUUID(), new Claimant(Claimant.SETTLEMENT, town.get().id()))
                || !dev.primordia.neoforge.civ.rival.RivalCities.members(p.server, town.get()).contains(p.getUUID())) {
            Diplomacy.visit(p, town.get()); // another team's Hall: meet the town and see where you stand
            return;
        }
        openScreen(p, hall);
    }

    /** What the tribe brings, for the screen and the founding itself. */
    static TownFounding.Carryover carryover(MinecraftServer server, Tribe t) {
        return TownFounding.carryover(t.population(), t.finishedHuts(), t.claimRadius(), style(server, t));
    }

    /**
     * The town's style: the card this tribe earned by how it won its rivals. A chief whose card came from an earlier
     * tribe, or who has none, gets the style of their active card, else Mercantile (Spore's mixed outcome).
     */
    static TownStyle style(MinecraftServer server, Tribe t) {
        TribeCard.Held held = TribeCards.of(server, t.chief());
        return TownStyle.of(held.active());
    }

    /** What using the Hall opens: founding a town, or the town's sheet. */
    public static void openScreen(ServerPlayer p, TownHallBlockEntity hall) {
        openSheet(p, hall, "");
    }

    /** The same, on the sheet of the city {@code place} where there is one. */
    static void openSheet(ServerPlayer p, TownHallBlockEntity hall, String place) {
        Optional<Town> town = hall.town().flatMap(TownSavedData.get(p.server)::get);
        if (town.isEmpty()) openPage(p, hall);
        else TownSheets.open(p, screen(p, hall), town.get(), place);
    }

    /** The Hall's own screen: founding a town, its look and its stores. */
    static void openPage(ServerPlayer p, TownHallBlockEntity hall) {
        Net.send(p, screen(p, hall));
    }

    /** What the Hall knows. */
    static OpenTownHallPayload screen(ServerPlayer p, TownHallBlockEntity hall) {
        OpenTownHallPayload msg;
        if (hall.town().isEmpty()) {
            Optional<Tribe> tribe = Tribes.ledBy(p);
            String refusal = foundingRefusal(p, hall).map(r -> refusal(r).getString()).orElse("");
            TownFounding.Carryover c = tribe.map(t -> carryover(p.server, t))
                    .orElse(TownFounding.carryover(0, 0, 1, TownStyle.MERCANTILE));
            String name = tribe.map(t -> defaultName(t.name())).orElse("");
            msg = new OpenTownHallPayload(hall.getBlockPos(), false, name, refusal, c.style().displayName, c.style().perk(),
                    c.citizens(), c.huts(), c.claimFrom(), c.claimTo(), checklist(p, hall, tribe), 0, List.of(), 0, "", "", List.of(), "", List.of(), 0);
        } else {
            Town town = TownSavedData.get(p.server).get(hall.town().get()).orElseThrow();
            if (town.leader().equals(p.getUUID())) Charters.giveOwed(p, town); // towns already past level 3
            int citizens = dev.primordia.neoforge.tribe.TribeSavedData.get(p.server).get(town.id()).map(Tribe::population).orElse(0);
            List<OpenTownHallPayload.Check> bell = new ArrayList<>();
            for (var n : dev.primordia.core.civ.TownLevel.needs(town.level(), have(p, town))) bell.add(new OpenTownHallPayload.Check(n.label(), n.met()));
            var state = sizeState(p.server, town);
            var size = town.size(state);
            List<OpenTownHallPayload.Check> growth = new ArrayList<>();
            if (size.next() != size)
                for (String b : size.next().blockers(state)) growth.add(new OpenTownHallPayload.Check(b, false));
            msg = new OpenTownHallPayload(hall.getBlockPos(), true, town.name(), "", town.style().displayName, town.style().perk(),
                    citizens, 0, 0, TownRules.side(TownRules.claimRadius(size)), bell, town.foundedDay(), goods(p.server, town.id()),
                    town.level(), size.displayName, size.next() == size ? "" : size.next().displayName, growth, cityLine(p.server, town, size.rings),
                    dev.primordia.neoforge.civ.rival.Governors.ledger(p.server, town),
                    dev.primordia.neoforge.tribe.TribeOffers.waiting(p.server, town.id()), Moods.view(p, town),
                    TownLooks.now(p.server, town).write(), town.leader().equals(p.getUUID()),
                    HallNeeds.of(p, town, bell, growth, dev.primordia.neoforge.tribe.TribeOffers.waiting(p.server, town.id()), Moods.view(p, town)));
        }
        return msg;
    }

    /**
     * The town's goods for the screen: food (the tribe's store and its daily intake), then materials and money (the
     * ledger and the Town Chests' daily intake).
     */
    public static List<OpenTownHallPayload.Good> goods(MinecraftServer server, UUID town) {
        long today = WorldClock.playedDay(server);
        List<OpenTownHallPayload.Good> out = new ArrayList<>();
        Optional<Tribe> tribe = dev.primordia.neoforge.tribe.TribeSavedData.get(server).get(town);
        int citizens = tribe.map(Tribe::population).orElse(0);
        int foodCap = dev.primordia.core.tribe.TribeRules.dailyIntakeCap(citizens);
        int foodRoom = dev.primordia.neoforge.tribe.Tribes.intakeRoom(server, town);
        out.add(new OpenTownHallPayload.Good(dev.primordia.core.sim.Resource.FOOD.id(), tribe.map(Tribe::food).orElse(0),
                Math.max(0, foodCap - foodRoom), foodCap));
        dev.primordia.core.civ.TownGoods.Ledger ledger = TownSavedData.get(server).ledger(town);
        int players = TownChests.players(server, town);
        for (dev.primordia.core.sim.Resource r : List.of(dev.primordia.core.sim.Resource.MATERIALS, dev.primordia.core.sim.Resource.WEALTH))
            out.add(new OpenTownHallPayload.Good(dev.primordia.core.civ.TownGoods.name(r),
                    r == dev.primordia.core.sim.Resource.WEALTH ? dev.primordia.neoforge.money.Money.fund(server, town) : ledger.amount(r), ledger.takenToday(r, today),
                    dev.primordia.core.civ.TownGoods.dailyCap(r, TownChests.capCitizens(server, town), players, Moods.pay(server, town))));
        return out;
    }

    /** The town's next steps for the goal tracker and the Journal ({@link dev.primordia.core.civ.CivGuide}). */
    public static List<dev.primordia.core.progress.CreatureGoals.Goal> goals(MinecraftServer server, UUID town) {
        if (TownSavedData.get(server).get(town).filter(t -> Union.offered(server, t)).isPresent())
            return List.of(new dev.primordia.core.progress.CreatureGoals.Goal(Notify.text("civ.union.goal").getString(), 0, 0));
        return guide(server, town).map(dev.primordia.core.civ.CivGuide::steps).orElse(List.of());
    }

    /** The rival city this town should work on now, as its guide picks it ({@link dev.primordia.core.civ.CivGuide#target}). */
    static Optional<dev.primordia.core.civ.rival.RivalCity> workOn(MinecraftServer server, Town t) {
        var data = dev.primordia.neoforge.civ.rival.RivalCityData.get(server);
        return guide(server, t.id()).flatMap(g -> dev.primordia.core.civ.CivGuide.target(g.cities()))
                .flatMap(c -> Spire.banners(server, t).stream().map(b -> data.get(b.city())).flatMap(Optional::stream).filter(x -> x.name().equals(c.name())).findFirst());
    }

    /** The stage's pinned goal line: every rival city won, then the last banner. */
    public static Optional<dev.primordia.core.progress.CreatureGoals.Goal> stageGoal(MinecraftServer server, UUID town) {
        return guide(server, town).flatMap(dev.primordia.core.civ.CivGuide::stageGoal);
    }

    /** What the guide reads off a town: its stores, its buildings, and where it stands with each city on its Atlas. */
    public static Optional<dev.primordia.core.civ.CivGuide.State> guide(MinecraftServer server, UUID town) {
        Optional<Town> found = TownSavedData.get(server).get(town);
        if (found.isEmpty()) return Optional.empty();
        Town t = found.get();
        Optional<Tribe> tribe = dev.primordia.neoforge.tribe.TribeSavedData.get(server).get(town);
        var ledger = TownSavedData.get(server).ledger(town);
        var mats = dev.primordia.core.sim.Resource.MATERIALS;
        var steps = new dev.primordia.core.civ.TownSteps.State(tribe.map(Tribe::starving).orElse(false),
                tribe.map(Tribe::population).orElse(0), ledger.amount(mats), ledger.takenToday(mats, WorldClock.playedDay(server)),
                dev.primordia.core.civ.TownGoods.dailyCap(mats, TownChests.capCitizens(server, town), TownChests.players(server, town)), t.level());
        int buildings = 0;
        boolean temple = false;
        for (dev.primordia.core.civ.TownBuilding.Placed b : TownSavedData.get(server).buildings(town)) {
            if (b.kind().civic()) continue;
            buildings++;
            if (b.kind() == dev.primordia.core.civ.TownBuilding.TEMPLE && b.done()) temple = true;
        }
        var data = dev.primordia.neoforge.civ.rival.RivalCityData.get(server);
        List<UUID> guests = dev.primordia.neoforge.civ.influence.InfluenceData.get(server).plan(town).guests();
        List<dev.primordia.core.civ.CivGuide.City> cities = new ArrayList<>();
        for (Spire.Banner b : Spire.banners(server, t)) {
            var c = data.get(b.city());
            if (c.isEmpty()) continue;
            var s = data.existing(b.city(), town);
            int dx = c.get().x() - t.hall().x(), dz = c.get().z() - t.hall().z();
            int cap = dev.primordia.core.civ.rival.AtlasView.loyaltyCap(dev.primordia.neoforge.civ.rival.RivalCities.relation(server, c.get(), t),
                    dev.primordia.neoforge.civ.rival.RivalCities.heldByAnother(server, b.city(), town)).value();
            cities.add(new dev.primordia.core.civ.CivGuide.City(c.get().name(), c.get().trait(), s.map(x -> x.met()).orElse(false),
                    b.hook() != dev.primordia.core.civ.SpireRules.Hook.OUT, s.map(x -> x.bars().lead()).orElse(dev.primordia.core.civ.rival.Bar.TRADE), s.map(x -> x.footing()).orElse(0), cap,
                    dev.primordia.neoforge.civ.rival.TradeRoutes.isOpen(server, b.city(), town), guests.contains(b.city()),
                    dev.primordia.neoforge.civ.war.Sieges.on(server, b.city()).filter(sg -> sg.town.equals(town)).isPresent(),
                    (int) Math.round(Math.hypot(dx, dz)), dev.primordia.core.civ.rival.AtlasView.direction(dx, dz)));
        }
        var count = Spire.count(server, t);
        return Optional.of(new dev.primordia.core.civ.CivGuide.State(steps, count.banners(), count.need(), Spire.built(server, t),
                Spire.raised(server, town), buildings, temple, dev.primordia.core.civ.TownLevel.next(t.level()),
                dev.primordia.neoforge.money.Money.fund(server, town), cities));
    }

    /** The "Ready to found" lines on the screen, each met or not. */
    static List<OpenTownHallPayload.Check> checklist(ServerPlayer p, TownHallBlockEntity hall, Optional<Tribe> tribe) {
        List<OpenTownHallPayload.Check> out = new ArrayList<>();
        out.add(new OpenTownHallPayload.Check("Lead a tribe", tribe.isPresent()));
        out.add(new OpenTownHallPayload.Check("Tribe stage done", readyToFound(p)));
        boolean onLand = tribe.isPresent() && hall.getLevel() != null && Claims.ownerAt(p.server, hall.getLevel().dimension(), hall.getBlockPos())
                .filter(new Claimant(Claimant.SETTLEMENT, tribe.get().id())::equals).isPresent();
        out.add(new OpenTownHallPayload.Check("Hall on tribe land", onLand));
        if (hall.getLevel() instanceof ServerLevel level) {
            var s = TownSites.survey(level, hall.getBlockPos());
            if (!s.fewPlots() && !s.hall()) out.add(new OpenTownHallPayload.Check("Level Hall ground", false));
            else if (s.plots() > 0) out.add(new OpenTownHallPayload.Check("Level plots: " + s.usable() + "/" + s.plots(), !s.rough()));
        }
        return out;
    }

    static String defaultName(String tribeName) {
        String base = tribeName.endsWith(" Tribe") ? tribeName.substring(0, tribeName.length() - " Tribe".length()) : tribeName;
        String name = base.isBlank() ? "Town" : base + " Town";
        return name.length() > TownRules.MAX_NAME ? name.substring(0, TownRules.MAX_NAME) : name;
    }

    // ---- founding ---------------------------------------------------------------------------------------------

    /**
     * Founds a town at an unfounded Hall: the checks again, the record, the land, the settlement's new name, the stage,
     * and the citizens' cheer. Returns the town, or empty with the refusal sent to the player.
     */
    public static Optional<Town> found(ServerPlayer p, TownHallBlockEntity hall, String name) {
        return found(p, hall, name, dev.primordia.core.civ.TownDress.Choice.USUAL);
    }

    /** As above, in the look and colour picked at the Hall. */
    public static Optional<Town> found(ServerPlayer p, TownHallBlockEntity hall, String name, dev.primordia.core.civ.TownDress.Choice look) {
        if (!(hall.getLevel() instanceof ServerLevel level) || hall.town().isPresent()) return Optional.empty();
        Optional<TownFounding.Refusal> r = foundingRefusal(p, hall);
        if (r.isPresent()) {
            dev.primordia.neoforge.util.Notify.bar(p, refusal(r.get()));
            return Optional.empty();
        }
        Tribe tribe = Tribes.ledBy(p).orElseThrow();
        BlockPos pos = hall.getBlockPos();
        String dim = dim(level);
        String clean = cleanName(name);
        String townName = clean.isBlank() ? defaultName(tribe.name()) : clean;
        TownFounding.Carryover carry = carryover(p.server, tribe);
        Town town = new Town(tribe.id(), p.getUUID(), townName, new Town.Hall(dim, pos.getX(), pos.getY(), pos.getZ()),
                carry.style(), carry.citizens(), WorldClock.day(p.server));
        TownSavedData.get(p.server).put(town);
        TownLooks.start(p.server, town, look);
        TownGroundLayer.begin(p.server, town);
        dev.primordia.neoforge.money.Money.earnFund(p.server, town.id(), dev.primordia.core.civ.TownIncome.start(), dev.primordia.core.money.MoneyRules.FOUNDING);

        // The land grows around the Totem. Chunks a neighbour holds, or that cover a stranger's home, are skipped.
        Claimant land = new Claimant(Claimant.SETTLEMENT, tribe.id());
        int grown = 0;
        for (ChunkRef c : TownFounding.growth(site(p, level), tribe.totem().dim(), tribe.totem().x(), tribe.totem().z()))
            if (Claims.claim(p.server, c, land, 0, p.getUUID()) == ClaimMap.Result.CLAIMED) grown++;

        // The settlement is the same one; only its name changes.
        OwnershipData owners = OwnershipData.get(p.server);
        owners.settlement(tribe.id()).ifPresent(s -> owners.putSettlement(new Settlement(s.id(), townName, s.species(), s.leader(),
                s.dimension(), s.x(), s.y(), s.z())));

        hall.setTown(town.id());
        BlockState state = level.getBlockState(pos);
        if (state.getBlock() instanceof TownHallBlock) level.setBlock(pos, state.setValue(TownHallBlock.FOUNDED, true), Block.UPDATE_ALL);
        Stages.enter(p, Stage.CIVILIZATION);
        unlockRecipe(p);

        for (TribeMember m : tribe.members()) if (level.getEntity(m.id()) instanceof CreatureEntity c) c.celebrate();
        level.playSound(null, pos, PrimordiaSounds.TOWN_BELL.get(), SoundSource.BLOCKS, 1.5f, 1.0f);
        p.connection.send(new ClientboundSetTitlesAnimationPacket(10, 70, 20));
        p.connection.send(new ClientboundSetTitleTextPacket(Component.literal(townName).withStyle(ChatFormatting.GOLD)));
        p.connection.send(new ClientboundSetSubtitleTextPacket(Notify.text("civ.towns.welcome_civilization_stage")));
        Notify.event(p, "town", "civ.towns.founded_members_are_now", townName, carry.citizens());
        // One line at a time from here (CivHints): the goal first, then what each gift is for.
        CivHints.queue(p, "goal", Primordia.TOWN_HALL_ITEM.get(), "civ.hints.goal");
        // The first-hour step 1 (research 9.3): a Town Chest comes with the Hall.
        net.minecraft.world.item.ItemStack chest = new net.minecraft.world.item.ItemStack(Primordia.TOWN_CHEST_ITEM.get());
        if (!p.getInventory().add(chest)) p.drop(chest, false);
        CivHints.queue(p, "chest", Primordia.TOWN_CHEST_ITEM.get(), "civ.towns.here_town_chest_place");
        // The first-hour step 4: the first Claim Post is free.
        net.minecraft.world.item.ItemStack post = new net.minecraft.world.item.ItemStack(ClaimPosts.CLAIM_POST_ITEM.get());
        if (!p.getInventory().add(post)) p.drop(post, false);
        CivHints.queue(p, "post", ClaimPosts.CLAIM_POST_ITEM.get(), "civ.towns.claim_post_place_on");
        // The Atlas comes with the Hall too: the rival cities around the town, rumoured until met.
        net.minecraft.world.item.ItemStack atlas = dev.primordia.neoforge.civ.rival.Atlas.stack();
        if (!p.getInventory().add(atlas)) p.drop(atlas, false);
        CivHints.queue(p, "atlas", atlas.getItem(), "civ.towns.atlas_rival_cities_have");
        CivHints.queue(p, "style", Primordia.TOWN_HALL_ITEM.get(), "civ.towns.style_town_land_grew", carry.style().displayName, carry.style().perk(), grown);
        CivHints.queue(p, "totem", net.minecraft.world.item.Items.BELL, "civ.towns.totem_huts_stay_keep");
        int soldiers = dev.primordia.neoforge.civ.war.Garrisons.founded(p.server, town);
        if (soldiers > 0) CivHints.queue(p, "soldiers", Primordia.TOWN_HALL_ITEM.get(), "civ.towns.first_soldiers", soldiers);
        dev.primordia.neoforge.tribe.TribeRivalry.carryOver(p.server, town);
        TeamTowns.joined(p.server, p.getUUID()); // teammates' towns are allied from the start
        Residents.founded(p.server, p.getUUID());
        dev.primordia.neoforge.data.Journals.note(p, dev.primordia.core.journal.Chronicle.Kind.FOUNDED, town.name(), "town");
        return Optional.of(town);
    }

    /** A leader placed a new Hall on the town's land: it becomes the town's Hall. */
    static void moveHall(ServerPlayer p, TownHallBlockEntity hall) {
        Town town = ledBy(p).orElseThrow();
        if (!(hall.getLevel() instanceof ServerLevel level)) return;
        BlockPos pos = hall.getBlockPos();
        hall.setTown(town.id());
        BlockState state = level.getBlockState(pos);
        if (state.getBlock() instanceof TownHallBlock) level.setBlock(pos, state.setValue(TownHallBlock.FOUNDED, true), Block.UPDATE_ALL);
        TownSavedData.get(p.server).put(town.withHall(new Town.Hall(dim(level), pos.getX(), pos.getY(), pos.getZ())));
        Notify.event(p, "town", "civ.towns.gathers_at_new_town", town.name());
    }

    /** One action from the Hall's screen, after the range check. */
    public static void action(ServerPlayer p, BlockPos pos, int action, String text) {
        // Beside the Hall, or beside the Job Board its Jobs page was opened from (HallDoors).
        if (p.distanceToSqr(pos.getCenter()) > (double) TownRules.USE_RANGE * TownRules.USE_RANGE && !HallDoors.reaches(p, pos)) return;
        if (!(p.level().getBlockEntity(pos) instanceof TownHallBlockEntity hall)) return;
        switch (action) {
            case TownHallActionPayload.FOUND -> {
                if (hall.placer().filter(p.getUUID()::equals).isPresent()) {
                    int tab = text.indexOf('\t');
                    found(p, hall, tab < 0 ? text : text.substring(0, tab), dev.primordia.core.civ.TownDress.Choice.read(text.substring(tab + 1))
                            .orElse(dev.primordia.core.civ.TownDress.Choice.USUAL));
                }
            }
            case TownHallActionPayload.RENAME -> {
                Optional<Town> town = ledBy(p).filter(t -> hall.town().filter(t.id()::equals).isPresent());
                String clean = cleanName(text);
                if (town.isEmpty() || clean.isBlank()) return;
                TownSavedData.get(p.server).put(town.get().withName(clean));
                OwnershipData owners = OwnershipData.get(p.server);
                owners.settlement(town.get().id()).ifPresent(s -> owners.putSettlement(new Settlement(s.id(), clean, s.species(), s.leader(),
                        s.dimension(), s.x(), s.y(), s.z())));
                openScreen(p, hall);
            }
            case TownHallActionPayload.FOCUS -> {
                // Any member may set a held city's governor focus from the town's Hall (research 13.1).
                Optional<Town> town = dev.primordia.neoforge.civ.rival.RivalCities.townOf(p.server, p.getUUID())
                        .filter(t -> hall.town().filter(t.id()::equals).isPresent());
                if (town.isEmpty()) return;
                try {
                    dev.primordia.neoforge.civ.rival.Governors.cycleFocus(p.server, UUID.fromString(text), town.get());
                } catch (IllegalArgumentException e) {
                    return;
                }
                openSheet(p, hall, text);
            }
            case TownHallActionPayload.BLUEPRINT -> {
                // One Town Blueprint for the leader or a steward; another only if they have none.
                if (hall.town().isEmpty() || Roles.townFor(p, dev.primordia.core.civ.TownRoles.Act.BUILD).filter(t -> t.id().equals(hall.town().get())).isEmpty()) return;
                if (p.getInventory().countItem(TownBuildings.TOWN_BLUEPRINT.get()) > 0) {
                    Notify.bar(p, Notify.Tone.NOTE, "civ.towns.already_carry_town_blueprint");
                    return;
                }
                net.minecraft.world.item.ItemStack bp = new net.minecraft.world.item.ItemStack(TownBuildings.TOWN_BLUEPRINT.get());
                TownBuildings.refresh(p, bp);
                if (!p.getInventory().add(bp)) p.drop(bp, false);
            }
            case TownHallActionPayload.RING -> {
                if (hall.town().isPresent() && Roles.townFor(p, dev.primordia.core.civ.TownRoles.Act.BUILD).filter(t -> t.id().equals(hall.town().get())).isPresent()) ring(p, hall);
            }
            case TownHallActionPayload.PARTY, TownHallActionPayload.PROMISE -> {
                Optional<Town> town = dev.primordia.neoforge.civ.rival.RivalCities.townOf(p.server, p.getUUID())
                        .filter(t -> hall.town().filter(t.id()::equals).isPresent());
                if (town.isEmpty()) return;
                if (action == TownHallActionPayload.PARTY) Moods.party(p, town.get());
                else Moods.promise(p, town.get());
                openScreen(p, hall);
            }
            case TownHallActionPayload.PALETTE -> {
                if (ledBy(p).filter(t -> hall.town().filter(t.id()::equals).isPresent()).isEmpty()) return;
                dev.primordia.core.civ.TownDress.Choice.read(text).ifPresent(c -> TownLooks.choose(p, c));
                openPage(p, hall);
            }
            case TownHallActionPayload.ANTHEM -> Anthems.open(p, pos);
            case TownHallActionPayload.PLANNER -> Planner.open(p, pos);
            case TownHallActionPayload.HALL -> openScreen(p, hall);
            case TownHallActionPayload.SHEET -> {
                if (own(p, hall).isPresent()) openSheet(p, hall, text);
            }
            case TownHallActionPayload.WORK -> own(p, hall).ifPresent(t -> {
                TownSheets.pick(p, t, dev.primordia.core.civ.sheet.StandingWork.byId(text));
                openScreen(p, hall);
            });
            case TownHallActionPayload.RESHAPE -> own(p, hall).ifPresent(t -> {
                TownGroundLayer.answer(p, t, text.equals("yes"));
                openScreen(p, hall);
            });
            case TownHallActionPayload.WALKED -> TownWalk.walked(p);
            case TownHallActionPayload.DOOR -> HallDoors.open(p, hall, text);
            case TownHallActionPayload.CITIZENS -> Roles.citizens(p);
            case TownHallActionPayload.TOWNS -> Diplomacy.list(p);
            case TownHallActionPayload.OFFERS -> dev.primordia.neoforge.tribe.TribeOffers.open(p, pos);
            case TownHallActionPayload.OFFER_ACCEPT, TownHallActionPayload.OFFER_DECLINE -> {
                try {
                    UUID offer = UUID.fromString(text);
                    if (action == TownHallActionPayload.OFFER_ACCEPT) dev.primordia.neoforge.tribe.TribeOffers.accept(p, offer);
                    else dev.primordia.neoforge.tribe.TribeOffers.decline(p, offer);
                } catch (IllegalArgumentException e) {
                    return;
                }
                dev.primordia.neoforge.tribe.TribeOffers.open(p, pos);
            }
            default -> {}
        }
    }

    /** The player's town, if this is its Hall. */
    private static Optional<Town> own(ServerPlayer p, TownHallBlockEntity hall) {
        return dev.primordia.neoforge.civ.rival.RivalCities.townOf(p.server, p.getUUID()).filter(t -> hall.town().filter(t.id()::equals).isPresent());
    }

    // ---- level and size ---------------------------------------------------------------------------------------

    /** What the ringer carries and the town holds, for {@link dev.primordia.core.civ.TownLevel}. */
    static dev.primordia.core.civ.TownLevel.Have have(ServerPlayer p, Town town) {
        var ledger = TownSavedData.get(p.server).ledger(town.id());
        int items = dev.primordia.core.civ.TownLevel.next(town.level())
                .map(c -> countItem(p, c.item())).orElse(0);
        return new dev.primordia.core.civ.TownLevel.Have(items, ledger.amount(dev.primordia.core.sim.Resource.MATERIALS),
                dev.primordia.neoforge.money.Money.reach(p, town.id()));
    }

    /** Whether a stack is the bell's item: an item id, or {@code #namespace:tag} for any item in that tag. */
    static java.util.function.Predicate<net.minecraft.world.item.ItemStack> matcher(String id) {
        if (id.startsWith("#")) {
            var tag = net.minecraft.tags.TagKey.create(net.minecraft.core.registries.Registries.ITEM, ResourceLocation.parse(id.substring(1)));
            return s -> s.is(tag);
        }
        var item = net.minecraft.core.registries.BuiltInRegistries.ITEM.get(ResourceLocation.parse(id));
        return s -> s.is(item);
    }

    static int countItem(ServerPlayer p, String id) {
        var match = matcher(id);
        int n = 0;
        for (int i = 0; i < p.getInventory().getContainerSize(); i++) {
            var s = p.getInventory().getItem(i);
            if (!s.isEmpty() && match.test(s)) n += s.getCount();
        }
        return n;
    }

    /**
     * What the town's buildings do, as the Hall's row of stats: districts, buildings, extra citizens, the Granary, mood,
     * Influence, Claim Posts, the Spire, held cities, raids and robbers. One stat a line, as
     * {@code icon TAB label TAB tooltip}; the tooltip's lines are split by "|", and one starting with "@" names a
     * {@code primordia.ui.town.tip.*} lang key. It was one long line that ran off the Hall's page (playtest, Dec 2026).
     */
    static String cityLine(MinecraftServer server, Town town, int rings) {
        var placed = TownSavedData.get(server).buildings(town.id());
        var data = TownSavedData.get(server);
        var posts = data.posts(town.id());
        List<String> parts = new ArrayList<>();
        var districts = dev.primordia.core.civ.TownEffects.districts(placed);
        if (!districts.isEmpty()) {
            String names = String.join(", ", districts.values().stream().map(d -> d.displayName).distinct().toList());
            parts.add(stat("parts", names, "Districts|Your town's districts: " + names + ".|Each adds 4 to your pull on rival cities, and counts toward the next town size."));
        }
        var working = placed.stream().filter(b -> !b.kind().civic()).toList(); // decorations add no Renown
        if (working.isEmpty()) {
            parts.add(stat("role_builder", "No buildings yet", "Buildings|Take a Blueprint to plan the first House."));
        } else {
            int built = (int) working.stream().filter(dev.primordia.core.civ.TownBuilding.Placed::done).count(), rising = working.size() - built;
            long raised = working.stream().filter(b -> b.done() && b.level() > 1).count();
            parts.add(stat("role_builder", built + "/" + working.size() + " built",
                    "Buildings|" + built + " finished, " + rising + " still going up"
                            + (raised > 0 ? ", " + raised + " raised to level 2 or 3" : "") + ".|Each finished building adds 1 to your pull on rival cities."));
        }
        int extra = dev.primordia.core.civ.TownEffects.extraCitizens(placed);
        if (extra > 0) parts.add(stat("level", "+" + extra + " citizens", "Room|Your finished buildings make room for " + extra + " more citizens."));
        if (dev.primordia.core.civ.TownEffects.has(placed, dev.primordia.core.civ.TownBuilding.GRANARY)) {
            String times = String.valueOf(dev.primordia.core.civ.TownEffects.foodFactor(placed)).replaceFirst("\\.0$", "");
            parts.add(stat("food", "Food x" + times, "Granary|The Granary makes the food store " + times + " times as big."));
        }
        int cheer = dev.primordia.core.civ.TownEffects.cheer(placed, rings, TownWards.of(server, town.id()));
        int earns = dev.primordia.core.civ.TownIncome.trade(placed, rings);
        int citizens = dev.primordia.neoforge.tribe.TribeSavedData.get(server).get(town.id()).map(Tribe::population).orElse(0);
        int money = dev.primordia.core.civ.TownIncome.works(placed, rings, citizens, TownWards.of(server, town.id())), staffed = (int) Math.round(100 * dev.primordia.core.civ.TownIncome.staffed(placed, citizens, TownWards.of(server, town.id())));
        if (money > 0) parts.add(stat("heart_social", "+" + dev.primordia.neoforge.money.Money.number(money) + " a day",
                "Works|What your Works earn the town's fund each day, before its mood.|+ Each House beside a Works, and the Hall, earns more|Each Works needs "
                        + dev.primordia.core.civ.mood.MoodValue.WORKS_WORKERS.whole() + " citizens. Yours are " + staffed + "% staffed."));
        if (cheer != 0 || earns > 0) parts.add(stat("heart_social", (cheer > 0 ? "+" : "") + cheer + " links",
                "Building links|How well your buildings sit with each other.|Each point adds 2 to your pull on rival cities and lifts the town's mood."
                        + (earns > 0 ? "|Your Markets and Workshops earn " + dev.primordia.neoforge.money.Money.text(earns).getString() + " a day." : "")));
        parts.add(stat("path_peaceful", "Influence",
                "Influence|Your town's pull on rival cities is " + dev.primordia.neoforge.civ.influence.Influence.of(server, town.id()) + ". It fills their Influence bars.|+ A Temple 10, a district 4, a town level 3|+ A finished building 1, a point of building links 2|+ A joyful town 2; a riot takes 5|+ The pull of each Befriended city you hold"
                        + "|- A rival with more pull near a city halves yours there"));
        int postCap = dev.primordia.core.civ.ClaimNodes.cap(TownChests.citizens(server, town.id()));
        parts.add(stat("lock", "Posts " + dev.primordia.core.civ.ClaimNodes.active(posts, data.onlineDays(town.id())) + "/" + postCap,
                "Claim Posts|Posts your town holds, of the " + postCap + " it may: 2, and 1 more for every 4 citizens."
                        + "|Each costs " + dev.primordia.neoforge.money.Money.text(dev.primordia.core.civ.CivTuning.money(dev.primordia.core.civ.ClaimNodes.UPKEEP)).getString() + " a day.|Sneak-use your Atlas to survey for a resource node to claim."));
        var spire = Spire.count(server, town);
        parts.add(stat("complexity", spire.atlas() == 0 ? "Spire" : "Spire " + spire.banners() + "/" + spire.need(), "Unity Spire|" + Spire.line(server, town)
                + "|Every city on your Atlas that you win hangs a banner there."));
        Anthems.writer(server, town.id()).ifPresent(by -> parts.add(stat("heart_social", "Anthem", "Anthem|Written by " + by + ".|It plays when the bell rings, a festival opens or a member comes home.")));
        var rivals = dev.primordia.neoforge.civ.rival.RivalCityData.get(server);
        int held = rivals.held(town.id());
        if (held > 0) parts.add(stat("role_guard", "Holds " + held, "Held cities|Your town holds " + held + " cit" + (held == 1 ? "y" : "ies")
                + ", each with a governor.|Set a governor's focus at its Hall."));
        String raid = dev.primordia.neoforge.civ.war.TownRaids.line(server, town);
        if (!raid.endsWith("none announced")) parts.add(stat("attack", "Raid", "Raid|" + (raid.startsWith("Raid: ") ? raid.substring(6) : raid)));
        dev.primordia.neoforge.civ.rival.Robbery.line(server, town).ifPresent(l -> parts.add(stat("miss", "Robbers", "Robbers|" + l)));
        dev.primordia.neoforge.civ.road.Roads.ledgerLine(server, town).ifPresent(l -> parts.add(stat("role_builder", "Roads", "Roads|" + l)));
        return String.join("\n", parts);
    }

    private static String stat(String icon, String label, String tip) {
        return icon + "\t" + label + "\t" + tip;
    }

    /** The level a town's Hall stands in, or null while there is none of that name. */
    static ServerLevel levelOf(MinecraftServer server, Town t) {
        return server.getLevel(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.DIMENSION, ResourceLocation.parse(t.hall().dim())));
    }

    public static BlockPos hallOf(Town t) {
        return new BlockPos(t.hall().x(), t.hall().y(), t.hall().z());
    }

    public static dev.primordia.core.civ.CitySize.State sizeState(MinecraftServer server, Town town) {
        // Its own troops are its people still, so that nobody loses a rank by recruiting. They keep a rank, and never win the next one.
        int folk = dev.primordia.neoforge.tribe.TribeSavedData.get(server).get(town.id()).map(Tribe::population).orElse(0), all = folk + dev.primordia.neoforge.civ.war.Garrisons.ownTroops(server, town.id());
        int citizens = dev.primordia.core.civ.CitySize.counted(folk, all, Townsfolk.of(server, town.id()).size());
        return new dev.primordia.core.civ.CitySize.State(town.level(), citizens,
                TownWards.of(server, town.id()).districts(TownSavedData.get(server).buildings(town.id())),
                dev.primordia.neoforge.civ.influence.Influence.landmarks(server, town).size());
    }

    public static dev.primordia.core.civ.CitySize size(MinecraftServer server, Town town) {
        return town.size(sizeState(server, town));
    }

    /**
     * Rings the Hall's bell (research 9.2): with the tier's material in the ringer's pack and the stockpile's share in
     * the ledger, both are spent and the town goes up a level. Otherwise one line says what is missing.
     */
    public static boolean ring(ServerPlayer p, TownHallBlockEntity hall) {
        Optional<Town> led = Roles.townFor(p, dev.primordia.core.civ.TownRoles.Act.BUILD);
        if (led.isEmpty() || hall.town().filter(led.get().id()::equals).isEmpty() || !(hall.getLevel() instanceof ServerLevel level)) return false;
        Town town = led.get();
        var have = have(p, town);
        var cost = dev.primordia.core.civ.TownLevel.next(town.level());
        if (cost.isEmpty() || !dev.primordia.core.civ.TownLevel.canRing(town.level(), have)) {
            String why = cost.isEmpty() ? "Your town is at the highest level."
                    : "The bell needs: " + String.join(", ", dev.primordia.core.civ.TownLevel.needs(town.level(), have).stream()
                    .filter(n -> !n.met()).map(dev.primordia.core.civ.TownLevel.Need::label).toList()) + ".";
            dev.primordia.neoforge.util.Notify.bar(p, Component.literal(why).withStyle(ChatFormatting.RED));
            return false;
        }
        var c = cost.get();
        p.getInventory().clearOrCountMatchingItems(matcher(c.item()), c.itemCount(), p.inventoryMenu.getCraftSlots());
        TownSavedData data = TownSavedData.get(p.server);
        TownStores.spend(p, town.id(), c.materials(), c.money(), dev.primordia.core.money.MoneyRules.TOWN_LEVEL);
        var before = size(p.server, town);
        Town raised = town.withLevel(c.level());
        data.put(raised);
        var after = size(p.server, raised);
        BlockPos pos = hall.getBlockPos();
        level.playSound(null, pos, PrimordiaSounds.TOWN_BELL.get(), SoundSource.BLOCKS, 2.0f, 1.0f);
        level.playSound(null, pos, PrimordiaSounds.MILESTONE.get(), SoundSource.PLAYERS, 1.0f, 1.0f);
        dev.primordia.neoforge.tribe.TribeSavedData.get(p.server).get(town.id()).ifPresent(t -> {
            for (TribeMember m : t.members()) if (level.getEntity(m.id()) instanceof CreatureEntity ce) ce.celebrate();
        });
        p.connection.send(new ClientboundSetTitlesAnimationPacket(10, 60, 20));
        p.connection.send(new ClientboundSetTitleTextPacket(Notify.text("civ.towns.reached_level", town.name(), c.level()).withStyle(ChatFormatting.GOLD)));
        p.connection.send(new ClientboundSetSubtitleTextPacket(Component.literal(after != before ? "It is now a " + after.displayName.toLowerCase(java.util.Locale.ROOT)
                : "The " + c.tier() + " age")));
        WorldClock.later(p.server, 40, () -> Anthems.play(p.server, raised.id())); // after the bell
        Charters.giveOwed(p, raised);
        dev.primordia.neoforge.progress.BodyGrowthEvents.townRaised(p.server, raised); // each town level grows your body (0.26)
        openScreen(p, hall);
        return true;
    }

    /** A name a player typed: printable characters only, trimmed, at most {@link TownRules#MAX_NAME}. */
    static String cleanName(String text) {
        if (text == null) return "";
        StringBuilder b = new StringBuilder();
        for (char c : text.toCharArray()) if (c >= 32 && c != 127 && c != '§') b.append(c);
        String s = b.toString().trim();
        return s.length() > TownRules.MAX_NAME ? s.substring(0, TownRules.MAX_NAME) : s;
    }

    static String dim(Level level) {
        return level.dimension().location().toString();
    }
}
