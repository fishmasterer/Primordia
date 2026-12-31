package dev.primordia.neoforge.voyage.people;

import dev.primordia.api.event.DeedEvent;
import dev.primordia.core.faction.Side;
import dev.primordia.core.galaxy.people.Camp;
import dev.primordia.core.galaxy.people.CampKit;
import dev.primordia.core.galaxy.people.Need;
import dev.primordia.core.galaxy.people.PeopleMemory;
import dev.primordia.core.galaxy.people.PeopleMood;
import dev.primordia.core.galaxy.people.PeopleNeeds;
import dev.primordia.core.galaxy.people.PeopleRules;
import dev.primordia.core.galaxy.people.PeopleSim;
import dev.primordia.core.galaxy.people.PlanetPeople;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.faction.Relations;
import dev.primordia.neoforge.tribe.Tribes;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import dev.primordia.neoforge.work.Building;
import dev.primordia.neoforge.worldgen.PlanetLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.trading.ItemCost;
import net.minecraft.world.item.trading.Merchant;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.item.trading.MerchantOffers;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Dealing with a planet's people on foot (docs/planet-peoples.md, brief P5-b): gifts by the fire or to the chief, a
 * performance at their fire at night, each camp's need, trade at Liked, a member who joins at Friendly, the rewards of
 * each band, and what fighting them costs. Every deed is a memory of the doer's team ({@link PeopleMood}); the camp's
 * numbers, feuds and needs stay the planet's.
 */
public final class PeopleDeals {
    private PeopleDeals() {}

    /** In blocks: food dropped this near the fire is a gift; a tune played this near it at night is a performance. */
    static final int BY_FIRE = 4, PLAYED = 16;
    /** In blocks: a chief tells its need to whoever comes this near; a lost young one is home this near the fire. */
    static final int TELL = 16, HOME = 6;
    /** In blocks: a lost young one waits this far out; a beast is let loose this far from the fire. */
    static final int LOST_OUT = 70, BEAST_OUT = 28;
    /** Harm at which a camp's tool rack is broken (it is mended when the harm is). */
    static final int RACK_BREAKS = 20;
    /** DNA each player of a team on the planet gets, once, when all its camps are Friendly with them. */
    static final int ALLY_DNA = 150;
    /** Ticks a beaten chief's camp lies low before it shows its chief again: the rest of the day and the next. */
    static final int CHIEF_DOWN_DAYS = 2;
    /** The tag on a peace gift a chief gives to be carried to another camp. */
    static final String PEACE = "PrimordiaPeace";

    /** Players told a need, so each is told once: planet#camp#since#player. */
    private static final ServerScoped<Set<String>> told = ServerScoped.of(HashSet::new); // memory-only: a line each
    /** Camps raided today, so a store is taken at most once a day: planet#camp → day. */
    private static final ServerScoped<Map<String, Long>> raidedOn = ServerScoped.of(HashMap::new); // memory-only: a day's guard
    /** Peace gifts handed out, one per player per need: planet#camp#since#player. */
    private static final ServerScoped<Set<String>> peaceGiven = ServerScoped.of(HashSet::new); // memory-only: one each
    /** A lost young one following a player home: young id → player. */
    private static final ServerScoped<Map<UUID, UUID>> following = ServerScoped.of(HashMap::new); // memory-only: entities shown now

    static void register() {
        NeoForge.EVENT_BUS.addListener(PeopleDeals::interact);
        NeoForge.EVENT_BUS.addListener((ServerStoppingEvent e) -> {
            told.get().clear();
            following.get().clear();
            raidedOn.get().clear();
            peaceGiven.get().clear();
        });
    }

    // ---- memories and their rewards ---------------------------------------------------------------------------

    /** A camp remembers a deed of a team, and pays what the team's new mood is owed. How far the mood moved. */
    static double remember(MinecraftServer server, String planet, int camp, String team, String kind, double size) {
        Optional<PlanetPeople> p = PlanetPeoples.of(server, planet);
        if (p.isEmpty() || camp < 0 || camp >= p.get().camps().size()) return 0;
        PeopleMood.Result r = PeopleMood.remember(p.get(), camp, team, kind, size, WorldClock.day(server));
        PlanetPeoples.put(server, r.people());
        rewards(server, planet, team);
        return r.added();
    }

    /** Puts a people after a need was met, then pays the rewards. */
    static void settle(MinecraftServer server, PlanetPeople after, String team) {
        PlanetPeoples.put(server, after);
        rewards(server, after.planet(), team);
    }

    /**
     * Pays what a team's moods have newly reached on a planet. Liked: the part the people wear for each player of the
     * team on the planet, and the planet's finds marked on their map. Friendly: one member may be asked to join. All
     * camps Friendly: the people are the team's allies for good, and each player there gets DNA once and a badge.
     */
    static void rewards(MinecraftServer server, String planet, String team) {
        Optional<PlanetPeople> found = PlanetPeoples.of(server, planet);
        if (found.isEmpty()) return;
        PlanetPeople p = found.get();
        List<ServerPlayer> here = teamOn(server, planet, team);
        for (int i = 0; i < p.camps().size(); i++) {
            Camp c = p.camps().get(i);
            List<PeopleMood.Band> owed = PeopleMood.owed(c, team);
            if (owed.isEmpty()) continue;
            for (PeopleMood.Band b : owed) {
                for (ServerPlayer pl : here) {
                    if (b == PeopleMood.Band.LIKED) {
                        teach(pl, planet);
                        dev.primordia.neoforge.voyage.Finds.light(server, dev.primordia.neoforge.voyage.Finds.team(pl), planet);
                        Notify.news(pl, Notify.Tone.NEWS, "voyage.people.liked", c.name());
                    } else if (b == PeopleMood.Band.FRIENDLY) Notify.news(pl, Notify.Tone.NEWS, "voyage.people.friendly", c.name());
                }
            }
            p = p.camp(i, x -> PeopleMood.rewardedTo(x, team));
        }
        if (!p.allies().contains(team) && PeopleMood.allFriendly(p, team)) {
            List<String> allies = new ArrayList<>(p.allies());
            allies.add(team);
            p = p.withAllies(allies);
            long day = WorldClock.day(server);
            for (int i = 0; i < p.camps().size(); i++) p = PeopleMood.remember(p, i, team, PeopleMemory.CONVERT, 1, day).people();
            for (ServerPlayer pl : here) {
                dev.primordia.neoforge.progress.Progression.giveDna(pl, ALLY_DNA, "voyage.people.allies");
                NeoForge.EVENT_BUS.post(new DeedEvent(pl, DeedEvent.PEOPLE_WON, planet));
                Notify.news(pl, Notify.Tone.NEWS, "voyage.people.allies");
            }
        }
        PlanetPeoples.put(server, p);
        if (p.allies().contains(team)) PeopleStars.join(server, p);
    }

    /** The players of a team on a planet now. */
    static List<ServerPlayer> teamOn(MinecraftServer server, String planet, String team) {
        List<ServerPlayer> out = new ArrayList<>();
        for (ServerPlayer pl : server.getPlayerList().getPlayers())
            if (pl.level().dimension().location().toString().equals(planet) && PlanetPeoples.team(server, pl.getUUID()).equals(team)) out.add(pl);
        return out;
    }

    /** The part the people wear that is only found off the home world, taught to a player. */
    static void teach(ServerPlayer pl, String planet) {
        if (!(pl.level() instanceof PlanetLevel level)) return;
        var body = level.recipe().character().people().flatMap(pp -> dev.primordia.core.galaxy.people.PeopleLook.of(level.recipe(), pp,
                dev.primordia.neoforge.data.PartDataLoader.INSTANCE));
        if (body.isEmpty()) return;
        for (var part : body.get().parts()) {
            var def = dev.primordia.neoforge.data.PartDataLoader.INSTANCE.get(part.partId());
            if (def.isPresent() && dev.primordia.core.part.PartCategories.fromSpace(def.get())) {
                dev.primordia.neoforge.progress.Progression.unlockPart(pl, part.partId(), dev.primordia.core.journal.PartFind.OTHER);
                return;
            }
        }
    }

    /** Whether two teams are at war: only then may one strip a camp the other is Liked at. */
    static boolean atWar(MinecraftServer server, String a, String b) {
        Optional<Side> x = Side.parse(a), y = Side.parse(b);
        return x.isPresent() && y.isPresent() && Relations.atWar(server, x.get(), y.get());
    }

    // ---- each second, at a camp a player is near --------------------------------------------------------------

    static void tick(PlanetLevel level, PlanetPeople p, Camp c, BlockPos fire) {
        MinecraftServer server = level.getServer();
        gifts(level, p, c, fire);
        tell(level, p, c);
        lost(level, p, c, fire);
        beast(level, p, c, fire);
        // The chief at the fire shows the camp's need with a sign above its head.
        if (c.need().open() && level.getGameTime() % 40 < PlanetPeoples.PERIOD)
            for (CreatureEntity m : PeopleMembers.shownOf(level, p.planet(), c.index()))
                if (PeopleMembers.tagOf(m).map(PeopleMembers.Tag::chief).orElse(false))
                    level.sendParticles(switch (c.need().kind()) {
                        case HUNGRY -> ParticleTypes.HAPPY_VILLAGER;
                        case BEAST -> ParticleTypes.ANGRY_VILLAGER;
                        case FEUD -> ParticleTypes.HEART;
                        case LOST -> ParticleTypes.CLOUD;
                        default -> ParticleTypes.EFFECT;
                    }, m.getX(), m.getY() + m.getBbHeight() + 0.6, m.getZ(), 3, 0.25, 0.1, 0.25, 0);
    }

    /** Food a player dropped by the fire is taken in as a gift. */
    static void gifts(ServerLevel level, PlanetPeople p, Camp c, BlockPos fire) {
        AABB box = new AABB(fire).inflate(BY_FIRE, 2, BY_FIRE);
        for (ItemEntity item : level.getEntitiesOfClass(ItemEntity.class, box, i -> i.isAlive() && i.getOwner() instanceof ServerPlayer)) {
            ServerPlayer by = (ServerPlayer) item.getOwner();
            int worth = Tribes.foodValue(item.getItem()) * item.getItem().getCount();
            if (worth <= 0) continue;
            item.discard();
            gift(by, p.planet(), c.index(), worth);
        }
    }

    /** A gift of food worth {@code worth}: a memory by its size, and food toward a hungry camp's need. */
    static void gift(ServerPlayer by, String planet, int camp, int worth) {
        MinecraftServer server = by.server;
        String team = PlanetPeoples.team(server, by.getUUID());
        long day = WorldClock.day(server);
        Optional<PlanetPeople> p = PlanetPeoples.of(server, planet);
        if (p.isEmpty()) return;
        boolean wasOpen = p.get().camps().get(camp).need().open();
        PlanetPeople fed = PeopleNeeds.fed(p.get(), camp, team, worth, day);
        boolean met = !fed.camps().get(camp).need().open() && fed.camps().get(camp).need().paid().contains(team)
                && !p.get().camps().get(camp).need().paid().contains(team);
        PeopleMood.Result r = PeopleMood.remember(fed, camp, team, PeopleMemory.GIFT, worth, day);
        settle(server, r.people(), team);
        Camp c = r.people().camps().get(camp);
        if (met) Notify.news(by, Notify.Tone.NEWS, "voyage.people.need_met", c.name());
        else Notify.bar(by, Notify.Tone.NEWS, r.added() > 0 ? "voyage.people.gift" : "voyage.people.gift_enough", c.name());
        if (wasOpen && !met && c.need().kind() == Need.Kind.HUNGRY)
            Notify.bar(by, Notify.Tone.NEWS, "voyage.people.hungry_more", c.name(), Math.max(0, PeopleNeeds.hungerMet(c) - c.need().progress()));
    }

    /** A chief tells its need, once, to each player who comes near. */
    static void tell(ServerLevel level, PlanetPeople p, Camp c) {
        if (!c.need().open()) return;
        for (ServerPlayer pl : level.players()) {
            if (PlanetPeoples.horizontal(pl.getX(), pl.getZ(), c) > TELL) continue;
            if (!told.get().add(p.planet() + "#" + c.index() + "#" + c.need().since() + "#" + c.need().kind().id() + "#" + pl.getUUID())) continue;
            Notify.news(pl, Notify.Tone.NEWS, needKey(c.need().kind()), c.name(), needDetail(level, p, c));
        }
    }

    static String needKey(Need.Kind k) {
        return switch (k) {
            case HUNGRY -> "voyage.people.need.hungry";
            case BEAST -> "voyage.people.need.beast";
            case FEUD -> "voyage.people.need.feud";
            case LOST -> "voyage.people.need.lost";
            case SICK -> "voyage.people.need.sick";
            case NONE -> "voyage.people.need.none";
        };
    }

    private static Component needDetail(ServerLevel level, PlanetPeople p, Camp c) {
        Need n = c.need();
        return switch (n.kind()) {
            case HUNGRY -> Component.literal(Integer.toString(Math.max(0, PeopleNeeds.hungerMet(c) - n.progress())));
            case FEUD -> Component.literal(n.other() >= 0 && n.other() < p.camps().size() ? p.camps().get(n.other()).name() : "?");
            case SICK -> plant(n.item()).map(i -> (Component) i.getDescription()).orElse(Component.literal(n.item()));
            default -> Component.empty();
        };
    }

    /** The item of a plant block, if it has one. */
    static Optional<Item> plant(String id) {
        return Building.stateOf(id.contains(":") ? id : "minecraft:" + id).map(s -> s.getBlock().asItem()).filter(i -> i != Items.AIR);
    }

    /** What a planet offers its camps' needs: hunters for a beast, and the plants of the regions its other camps stand in. */
    static List<PeopleNeeds.Options> options(PlanetLevel level, PlanetPeople p) {
        var recipe = level.recipe();
        boolean hunters = dev.primordia.core.wild.PlanetNatives.of(recipe).stream().anyMatch(n -> n.role() == dev.primordia.core.wild.PlanetNatives.Role.HUNTER);
        List<String> plants = new ArrayList<>();
        for (Camp c : p.camps()) plants.add(CampKit.plant(recipe, c.x(), c.z()));
        List<PeopleNeeds.Options> out = new ArrayList<>();
        for (int i = 0; i < p.camps().size(); i++) {
            List<String> others = new ArrayList<>();
            for (int j = 0; j < plants.size(); j++) {
                String x = plants.get(j);
                if (j != i && !x.isEmpty() && !x.equals(plants.get(i)) && !others.contains(x) && plant(x).isPresent()) others.add(x);
            }
            out.add(new PeopleNeeds.Options(hunters, others));
        }
        return out;
    }

    // ---- the lost young one -----------------------------------------------------------------------------------

    /** A lost young one waits out on the land; whoever finds it and talks to it is followed home. */
    static void lost(PlanetLevel level, PlanetPeople p, Camp c, BlockPos fire) {
        if (c.need().kind() != Need.Kind.LOST || !c.need().open()) return;
        CreatureEntity young = PeopleMembers.lostOf(level, p, c, fire, LOST_OUT);
        if (young == null) return;
        UUID leader = following.get().get(young.getUUID());
        ServerPlayer pl = leader == null ? null : level.getServer().getPlayerList().getPlayer(leader);
        if (pl != null && pl.level() == level && pl.distanceTo(young) < 48) {
            if (young.distanceTo(pl) > 3 && young.getNavigation().isDone()) young.getNavigation().moveTo(pl, 1.2);
        }
        if (young.distanceToSqr(Vec3.atCenterOf(fire)) <= HOME * HOME) {
            String team = pl != null ? PlanetPeoples.team(level.getServer(), pl.getUUID()) : null;
            following.get().remove(young.getUUID());
            PeopleMembers.homeAgain(level, p, c, young);
            if (team != null) PeopleNeeds.meet(PlanetPeoples.of(level.getServer(), p.planet()).orElse(p), c.index(), team, WorldClock.day(level.getServer()))
                    .ifPresent(after -> {
                        settle(level.getServer(), after, team);
                        Notify.news(pl, Notify.Tone.NEWS, "voyage.people.need_met", c.name());
                    });
        }
    }

    // ---- the beast --------------------------------------------------------------------------------------------

    /** A beast of the planet prowls near a camp that asks to be rid of it, and goes for its members. */
    static void beast(PlanetLevel level, PlanetPeople p, Camp c, BlockPos fire) {
        if (c.need().kind() != Need.Kind.BEAST || !c.need().open()) return;
        CreatureEntity beast = PeopleMembers.beastOf(level, p, c, fire, BEAST_OUT);
        if (beast == null || beast.getTarget() != null) return;
        List<CreatureEntity> all = PeopleMembers.shownOf(level, p.planet(), c.index());
        if (!all.isEmpty() && level.getRandom().nextInt(10) == 0) beast.setTarget(all.get(level.getRandom().nextInt(all.size())));
    }

    /** A camp's beast was killed: whoever's team did it met the need. */
    static void beastKilled(ServerLevel level, String planet, int camp, @Nullable Entity by) {
        if (!(by instanceof ServerPlayer pl)) return;
        String team = PlanetPeoples.team(level.getServer(), pl.getUUID());
        PlanetPeoples.of(level.getServer(), planet).flatMap(p -> PeopleNeeds.meet(p, camp, team, WorldClock.day(level.getServer()))).ifPresent(after -> {
            settle(level.getServer(), after, team);
            Notify.news(pl, Notify.Tone.NEWS, "voyage.people.need_met", after.camps().get(camp).name());
        });
    }

    // ---- talking to them --------------------------------------------------------------------------------------

    /** Using a member: the chief takes gifts, a sick camp's plant and a peace gift, gives one, and trades; a member may be asked to join. */
    static void interact(PlayerInteractEvent.EntityInteract e) {
        if (!(e.getEntity() instanceof ServerPlayer pl) || !(e.getTarget() instanceof CreatureEntity m) || e.getHand() != InteractionHand.MAIN_HAND) return;
        Optional<PeopleMembers.Tag> t = PeopleMembers.tagOf(m);
        if (t.isEmpty() || t.get().raider() || pl.isSpectator()) return;
        e.setCanceled(true);
        e.setCancellationResult(InteractionResult.SUCCESS);
        use(pl, m, t.get(), pl.getMainHandItem());
    }

    static void use(ServerPlayer pl, CreatureEntity m, PeopleMembers.Tag t, ItemStack held) {
        MinecraftServer server = pl.server;
        Optional<PlanetPeople> found = PlanetPeoples.of(server, t.planet());
        if (found.isEmpty() || t.camp() >= found.get().camps().size()) return;
        PlanetPeople p = found.get();
        Camp c = p.camps().get(t.camp());
        String team = PlanetPeoples.team(server, pl.getUUID());
        long day = WorldClock.day(server);
        if (t.lost()) {
            following.get().put(m.getUUID(), pl.getUUID());
            Notify.bar(pl, Notify.Tone.NEWS, "voyage.people.lost_follows", c.name());
            return;
        }
        if (!t.chief()) {
            if (pl.isShiftKeyDown()) recruit(pl, m, p, c, team);
            else Notify.bar(pl, Notify.Tone.HINT, "voyage.people.ask_chief", c.name());
            return;
        }
        int worth = Tribes.foodValue(held) * held.getCount();
        if (worth > 0) {
            held.shrink(held.getCount());
            gift(pl, p.planet(), c.index(), worth);
            return;
        }
        Need n = c.need();
        if (n.kind() == Need.Kind.SICK && !held.isEmpty() && plant(n.item()).map(held::is).orElse(false)) {
            Optional<PlanetPeople> after = PeopleNeeds.meet(p, c.index(), team, day);
            if (after.isPresent()) {
                held.shrink(1);
                settle(server, after.get(), team);
                Notify.news(pl, Notify.Tone.NEWS, "voyage.people.need_met", c.name());
            }
            return;
        }
        Optional<int[]> peace = peaceOf(held, p.planet());
        if (peace.isPresent() && peace.get()[1] == c.index()) {
            int from = peace.get()[0];
            Optional<PlanetPeople> after = from >= 0 && from < p.camps().size() ? PeopleNeeds.meet(p, from, team, day) : Optional.empty();
            held.shrink(1);
            if (after.isPresent()) {
                settle(server, after.get(), team);
                Notify.news(pl, Notify.Tone.NEWS, "voyage.people.peace_made", p.camps().get(from).name(), c.name());
            }
            return;
        }
        if (held.isEmpty() && PeopleNeeds.peaceAllowed(p, c.index(), team)
                && peaceGiven.get().add(p.planet() + "#" + c.index() + "#" + n.since() + "#" + pl.getUUID())) {
            pl.getInventory().placeItemBackInInventory(peaceGift(p, c.index(), n.other()));
            Notify.news(pl, Notify.Tone.NEWS, "voyage.people.peace_gift", c.name(), p.camps().get(n.other()).name());
            return;
        }
        if (c.fears(team)) {
            Notify.bar(pl, Notify.Tone.DANGER, "voyage.people.fears_you", c.name());
            return;
        }
        PeopleMood.Band band = PeopleMood.band(c, team);
        if (band.atLeast(PeopleMood.Band.LIKED)) {
            rewards(server, p.planet(), team); // a player who wasn't there when the band was reached is paid now
            for (ServerPlayer here : List.of(pl)) teach(here, p.planet());
            trade(pl, level(pl), c);
            return;
        }
        if (n.open()) {
            told.get().add(p.planet() + "#" + c.index() + "#" + n.since() + "#" + n.kind().id() + "#" + pl.getUUID());
            Notify.news(pl, Notify.Tone.NEWS, needKey(n.kind()), c.name(), needDetail(level(pl), p, c));
        } else Notify.bar(pl, Notify.Tone.HINT, "voyage.people.mood", c.name(), Notify.text(switch (band) {
            case HATED -> "voyage.people.band.hated";
            case DISLIKED -> "voyage.people.band.disliked";
            case NEUTRAL -> "voyage.people.band.neutral";
            case LIKED -> "voyage.people.band.liked";
            case FRIENDLY -> "voyage.people.band.friendly";
        }));
    }

    private static ServerLevel level(ServerPlayer pl) {
        return pl.serverLevel();
    }

    /** At Friendly, one member of a camp joins each team: it leaves the camp and follows the player who asked. */
    static void recruit(ServerPlayer pl, CreatureEntity m, PlanetPeople p, Camp c, String team) {
        if (!PeopleMood.band(c, team).atLeast(PeopleMood.Band.FRIENDLY) || c.fears(team)) {
            Notify.bar(pl, Notify.Tone.HINT, "voyage.people.recruit_not_yet", c.name());
            return;
        }
        if (c.crew().contains(team)) {
            Notify.bar(pl, Notify.Tone.HINT, "voyage.people.recruit_done", c.name());
            return;
        }
        if (c.population() <= PeopleRules.FLOOR || m.isBaby()) {
            Notify.bar(pl, Notify.Tone.HINT, "voyage.people.recruit_too_few", c.name());
            return;
        }
        PeopleMembers.forget(m);
        PeopleMembers.untag(m);
        m.tame(pl);
        PlanetPeoples.edit(pl.server, p.planet(), c.index(), x -> x.with(e -> {
            e.population = x.population() - 1;
            e.crew.add(team);
        }));
        remember(pl.server, p.planet(), c.index(), team, PeopleMemory.RECRUIT, 1);
        Notify.news(pl, Notify.Tone.NEWS, "voyage.people.recruited", c.name());
    }

    // ---- the peace gift ---------------------------------------------------------------------------------------

    /** A gift from one chief to another, to make peace between their camps. */
    static ItemStack peaceGift(PlanetPeople p, int from, int to) {
        ItemStack s = new ItemStack(Items.FLOWER_POT);
        CompoundTag t = new CompoundTag();
        CompoundTag d = new CompoundTag();
        d.putString("Planet", p.planet());
        d.putInt("From", from);
        d.putInt("To", to);
        t.put(PEACE, d);
        s.set(DataComponents.CUSTOM_DATA, CustomData.of(t));
        s.set(DataComponents.CUSTOM_NAME, Notify.text("voyage.people.peace_gift_item", p.camps().get(from).name(), p.camps().get(to).name()));
        return s;
    }

    /** The camps a peace gift is from and to, if it is one for this planet. */
    static Optional<int[]> peaceOf(ItemStack s, String planet) {
        CustomData data = s.get(DataComponents.CUSTOM_DATA);
        if (data == null) return Optional.empty();
        CompoundTag t = data.copyTag();
        if (!t.contains(PEACE)) return Optional.empty();
        CompoundTag d = t.getCompound(PEACE);
        if (!d.getString("Planet").equals(planet)) return Optional.empty();
        return Optional.of(new int[]{d.getInt("From"), d.getInt("To")});
    }

    // ---- trade ------------------------------------------------------------------------------------------------

    /** At Liked the chief swaps the planet's own goods for food and worked goods. No emerald price. */
    static void trade(ServerPlayer pl, ServerLevel level, Camp c) {
        String plantId = level instanceof PlanetLevel made ? CampKit.plant(made.recipe(), c.x(), c.z()) : "";
        Item plant = plant(plantId).orElse(Items.SWEET_BERRIES);
        MerchantOffers offers = new MerchantOffers();
        offers.add(new MerchantOffer(new ItemCost(Items.BREAD, 4), new ItemStack(plant, 8), 12, 0, 0));
        offers.add(new MerchantOffer(new ItemCost(Items.COOKED_BEEF, 3), new ItemStack(Items.LEATHER, 3), 12, 0, 0));
        offers.add(new MerchantOffer(new ItemCost(Items.IRON_INGOT, 1), new ItemStack(Items.SWEET_BERRIES, 12), 12, 0, 0));
        offers.add(new MerchantOffer(new ItemCost(Items.STRING, 4), new ItemStack(Items.RABBIT_HIDE, 4), 12, 0, 0));
        Trader trader = new Trader(offers);
        trader.setTradingPlayer(pl);
        trader.openTradingScreen(pl, Notify.text("voyage.people.trade", c.name()), 0);
    }

    /** A camp's chief as a trader for one sitting. */
    static final class Trader implements Merchant {
        private final MerchantOffers offers;
        @Nullable private Player customer;

        Trader(MerchantOffers offers) {
            this.offers = offers;
        }

        @Override public void setTradingPlayer(@Nullable Player p) { customer = p; }
        @Nullable @Override public Player getTradingPlayer() { return customer; }
        @Override public MerchantOffers getOffers() { return offers; }
        @Override public void overrideOffers(MerchantOffers o) {}
        @Override public void notifyTrade(MerchantOffer o) { o.increaseUses(); }
        @Override public void notifyTradeUpdated(ItemStack s) {}
        @Override public int getVillagerXp() { return 0; }
        @Override public void overrideXp(int xp) {}
        @Override public boolean showProgressBar() { return false; }
        @Override public net.minecraft.sounds.SoundEvent getNotifyTradeSound() { return net.minecraft.sounds.SoundEvents.VILLAGER_YES; }
        @Override public boolean isClientSide() { return false; }
    }

    // ---- a performance ----------------------------------------------------------------------------------------

    /**
     * A tune played near a camp's fire at night is a performance for them: a social memory (Spore's social), worth less
     * each time the same day.
     */
    public static void played(ServerPlayer pl) {
        played(pl, pl.level().isNight());
    }

    static void played(ServerPlayer pl, boolean night) {
        if (!(pl.level() instanceof PlanetLevel level) || !night) return;
        Optional<PlanetPeople> p = PlanetPeoples.of(pl.server, level.dimension().location().toString());
        if (p.isEmpty()) return;
        for (Camp c : p.get().camps()) {
            if (!c.built() || PlanetPeoples.horizontal(pl.getX(), pl.getZ(), c) > PLAYED) continue;
            String team = PlanetPeoples.team(pl.server, pl.getUUID());
            double added = remember(pl.server, p.get().planet(), c.index(), team, PeopleMemory.SOCIAL, 1);
            Notify.bar(pl, Notify.Tone.NEWS, added > 0 ? "voyage.people.danced" : "voyage.people.danced_enough", c.name());
            PeopleMembers.dance(level, p.get().planet(), c.index());
            return;
        }
    }

    // ---- fighting them ----------------------------------------------------------------------------------------

    /** A player struck one of them. */
    static void struck(ServerPlayer by, PeopleMembers.Tag t) {
        remember(by.server, t.planet(), t.camp(), PlanetPeoples.team(by.server, by.getUUID()), PeopleMemory.ATTACK, 1);
    }

    /**
     * A player killed one of them. A beaten chief is a raid (Spore's stakes): the camp gives up half its store (once a
     * day at most), lies low without its chief, and fears the team (members run, no trade) until its mood climbs back.
     * A camp shielded from the raider by another team's liking (the floor between teams) has its chief back at the next
     * dawn, so no team can keep a camp another team is friends with chiefless.
     */
    static void killed(ServerPlayer by, PeopleMembers.Tag t, Vec3 where) {
        MinecraftServer server = by.server;
        String team = PlanetPeoples.team(server, by.getUUID());
        remember(server, t.planet(), t.camp(), team, PeopleMemory.KILL, 1);
        if (!t.chief()) return;
        Optional<PlanetPeople> p = PlanetPeoples.of(server, t.planet());
        if (p.isEmpty()) return;
        Camp c = p.get().camps().get(t.camp());
        long day = WorldClock.day(server);
        boolean shielded = PeopleMood.shielded(c, team, (a, b) -> atWar(server, a, b));
        Long last = raidedOn.get().put(t.planet() + "#" + t.camp(), day);
        int taken = last != null && last == day ? 0 : c.food() / 2;
        PlanetPeoples.edit(server, t.planet(), t.camp(), x -> x.with(e -> {
            e.food = x.food() - taken;
            e.chiefDownUntil = Math.max(x.chiefDownUntil(), day + (shielded ? 1 : CHIEF_DOWN_DAYS));
            if (!e.feared.contains(team)) e.feared.add(team);
        }));
        remember(server, t.planet(), t.camp(), team, PeopleMemory.RAID, 1);
        // The store, carried off: a loaf for every five food.
        int loaves = Math.max(taken > 0 ? 1 : 0, taken / 5);
        for (int i = 0; i < loaves; i += 16)
            by.serverLevel().addFreshEntity(new ItemEntity(by.serverLevel(), where.x, where.y + 0.5, where.z, new ItemStack(Items.BREAD, Math.min(16, loaves - i))));
        Notify.news(by, Notify.Tone.DANGER, "voyage.people.raided", c.name(), taken);
    }

    /**
     * A player tried to break a camp's block: harm to its huts, totem and tools, as a number (nothing breaks in the
     * world). Past {@link #RACK_BREAKS} its tool rack is down until mended. A camp at Liked with another team, not at
     * war with this one, takes no harm from it.
     */
    static void harmed(ServerPlayer by, PlanetPeople p, Camp c) {
        MinecraftServer server = by.server;
        String team = PlanetPeoples.team(server, by.getUUID());
        if (PeopleMood.shielded(c, team, (a, b) -> atWar(server, a, b))) return;
        boolean rack = c.tools() > 0 && c.harm() + 1 >= RACK_BREAKS;
        PlanetPeoples.edit(server, p.planet(), c.index(), x -> x.with(e -> {
            e.harm = x.harm() + 1;
            e.huts = Math.max(0, PeopleRules.HUTS - e.harm / PeopleSim.HARM_PER_HUT);
            if (rack) e.tools = 0;
        }));
        remember(server, p.planet(), c.index(), team, PeopleMemory.HARM, 1);
        if (rack) remember(server, p.planet(), c.index(), team, PeopleMemory.DESTROY_TOOL, 1);
    }

    // ---- for tests --------------------------------------------------------------------------------------------

    public static void forTestsUse(ServerPlayer pl, CreatureEntity m, ItemStack held) {
        PeopleMembers.tagOf(m).ifPresent(t -> use(pl, m, t, held));
    }

    public static void forTestsGift(ServerPlayer by, String planet, int camp, int worth) {
        gift(by, planet, camp, worth);
    }

    public static ItemStack forTestsPeaceGift(PlanetPeople p, int from, int to) {
        return peaceGift(p, from, to);
    }

    /** A tune played by the fire, as if it were night. */
    public static void forTestsPlayed(ServerPlayer pl) {
        played(pl, true);
    }

    public static void forTestsKilled(ServerPlayer by, PeopleMembers.Tag t, Vec3 where) {
        killed(by, t, where);
    }

    public static void forTestsHarm(ServerPlayer by, PlanetPeople p, int camp) {
        harmed(by, p, p.camps().get(camp));
    }

    /** One second of a camp's dealings: gifts by the fire, its need, its lost one and its beast. */
    public static void forTestsTick(PlanetLevel level, int camp) {
        PlanetPeoples.of(level.getServer(), level.dimension().location().toString()).ifPresent(p -> {
            Camp c = p.camps().get(camp);
            tick(level, p, c, PlanetPeoples.fire(level, c));
        });
    }
}
