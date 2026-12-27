package dev.primordia.neoforge.civ;

import dev.primordia.core.civ.CivTuning;
import dev.primordia.core.money.MoneyRules;
import dev.primordia.neoforge.money.Money;
import dev.primordia.neoforge.util.Notify;

import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.api.event.WorldClockEvent;
import dev.primordia.core.civ.ClaimNodes;
import dev.primordia.core.civ.Town;
import dev.primordia.core.claim.ChunkRef;
import dev.primordia.core.claim.Claimant;
import dev.primordia.core.claim.ClaimMap;
import dev.primordia.core.sim.Resource;
import dev.primordia.neoforge.Primordia;
import dev.primordia.core.civ.Wellsprings;
import dev.primordia.neoforge.civ.rival.WellspringWorld;
import dev.primordia.neoforge.claim.Claims;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.tribe.Tribes;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BiomeTags;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.Tags;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Claim Posts on resource nodes ({@link ClaimNodes}): the town's leader places one by hand on an ore cave, farmland,
 * a river crossing or a coast. It claims its chunk for the town, pays its good at each new day less its upkeep in money,
 * and fades after 5 online days with no visit from the town's team.
 */
public final class ClaimPosts {
    private ClaimPosts() {}

    static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(Primordia.MODID);
    static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(Primordia.MODID);

    public static final DeferredBlock<ClaimPostBlock> CLAIM_POST = BLOCKS.register("claim_post",
            () -> new ClaimPostBlock(BlockBehaviour.Properties.of().mapColor(net.minecraft.world.level.material.MapColor.WOOD)
                    .strength(2.0f).sound(SoundType.WOOD).noOcclusion()));
    public static final DeferredItem<ClaimPostItem> CLAIM_POST_ITEM = ITEMS.register("claim_post",
            () -> new ClaimPostItem(CLAIM_POST.get(), new Item.Properties().stacksTo(16)));

    public static void register(IEventBus modBus) {
        BLOCKS.register(modBus);
        ITEMS.register(modBus);
        modBus.addListener((net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent e) -> {
            if (e.getTabKey() == net.minecraft.world.item.CreativeModeTabs.TOOLS_AND_UTILITIES) e.accept(CLAIM_POST_ITEM.get());
        });
        NeoForge.EVENT_BUS.addListener((WorldClockEvent.NewDay e) -> newDay(e.getServer()));
        WorldClock.everyPlayer(100, ClaimPosts::visit);
    }

    static Claimant land(UUID town) {
        return new Claimant(Claimant.SETTLEMENT, town);
    }

    /** What the land around {@code pos} holds, for {@link ClaimNodes#classify}. */
    public static ClaimNodes.Survey survey(ServerLevel level, BlockPos pos) {
        int ores = 0, farmland = 0, water = 0;
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (int dx = -8; dx <= 8; dx++)
            for (int dz = -8; dz <= 8; dz++) {
                for (int dy = -24; dy <= 2; dy++) {
                    m.set(pos.getX() + dx, pos.getY() + dy, pos.getZ() + dz);
                    BlockState s = level.getBlockState(m);
                    if (s.is(Tags.Blocks.ORES)) ores++;
                    if (dy >= -3 && (s.is(Blocks.FARMLAND) || s.is(BlockTags.CROPS))) farmland++;
                    if (dy >= -3 && dy <= 1 && s.getFluidState().is(Fluids.WATER) && s.getFluidState().isSource()) water++;
                }
            }
        var biome = level.getBiome(pos);
        return new ClaimNodes.Survey(ores, farmland, water, biome.is(BiomeTags.IS_RIVER),
                biome.is(BiomeTags.IS_BEACH) || biome.is(BiomeTags.IS_OCEAN));
    }

    static String describe(ClaimNodes.Refusal r, int cap) {
        return switch (r) {
            case NOT_LEADER -> "Only a town's leader or a steward places Claim Posts.";
            case AT_CAP -> "Your town holds " + cap + " posts, its most. More citizens raise the cap (2 + citizens / 4).";
            case TOO_CLOSE -> "Another Claim Post stands within " + ClaimNodes.SPACING + " blocks.";
            case CLAIMED -> "This land belongs to someone else.";
            case NO_NODE -> "No node here.";
        };
    }

    /**
     * Places a post for {@code p}'s town at {@code pos}, or says why not. Returns the post. The block itself is placed
     * by the caller.
     */
    public static Optional<ClaimNodes.Post> place(ServerPlayer p, ServerLevel level, BlockPos pos) {
        Optional<Town> led = Roles.townFor(p, dev.primordia.core.civ.TownRoles.Act.BUILD);
        if (led.isEmpty()) return refuse(p, describe(ClaimNodes.Refusal.NOT_LEADER, 0));
        Town town = led.get();
        if (dev.primordia.neoforge.voyage.people.PlanetPeoples.near(level, pos, dev.primordia.core.galaxy.people.PeopleRules.NO_COLONY)) {
            dev.primordia.neoforge.util.Notify.bar(p, dev.primordia.neoforge.util.Notify.Tone.DANGER, "voyage.outpost.no.people");
            return Optional.empty();
        }
        if (dev.primordia.neoforge.voyage.Planets.at(level).isPresent()) { // planets have colonies, not nodes
            dev.primordia.neoforge.util.Notify.bar(p, dev.primordia.neoforge.util.Notify.Tone.DANGER, "civ.claim_posts.not_on_planet");
            return Optional.empty();
        }
        TownSavedData data = TownSavedData.get(p.server);
        int citizens = TownChests.citizens(p.server, town.id());
        long day = data.onlineDays(town.id());
        String dim = level.dimension().location().toString();
        Optional<ClaimNodes.Refusal> no = ClaimNodes.refusal(data.posts(town.id()), data.allPosts(), day, citizens, dim, pos.getX(), pos.getZ());
        if (no.isPresent()) return refuse(p, describe(no.get(), ClaimNodes.cap(citizens)));
        Optional<Claimant> owner = Claims.ownerAt(p.server, level.dimension(), pos);
        if (owner.isPresent() && !owner.get().equals(land(town.id()))) return refuse(p, describe(ClaimNodes.Refusal.CLAIMED, 0));
        // A wellspring needs no survey: the post takes it, if nobody holds it (Wellsprings).
        Optional<Wellsprings.Site> spring = WellspringWorld.at(p.server, dim, pos.getX(), pos.getZ());
        if (spring.isPresent()) {
            Optional<String> held = WellspringWorld.claimable(p.server, spring.get(), town);
            if (held.isPresent()) return refuse(p, held.get());
        }
        Optional<ClaimNodes.Kind> kind = spring.map(w -> w.kind().node);
        if (kind.isEmpty()) {
            ClaimNodes.Survey s = survey(level, pos);
            kind = ClaimNodes.classify(s);
            if (kind.isEmpty()) return refuse(p, ClaimNodes.missing(s));
        }
        boolean own = false;
        if (owner.isEmpty()) {
            ClaimMap.Result r = Claims.claim(p.server, Claims.chunk(level.dimension(), pos), land(town.id()), 0, p.getUUID());
            if (r != ClaimMap.Result.CLAIMED) return refuse(p, describe(ClaimNodes.Refusal.CLAIMED, 0));
            own = true;
        }
        ClaimNodes.Post post = new ClaimNodes.Post(UUID.randomUUID(), dim, pos.getX(), pos.getY(), pos.getZ(), kind.get(), day, own);
        data.putPost(town.id(), post);
        int y = ClaimNodes.dailyYield(kind.get(), post.distanceTo(town.hall().x(), town.hall().z()));
        level.playSound(null, pos, PrimordiaSounds.PLANS_DRAWN.get(), SoundSource.PLAYERS, 1, 1);
        if (spring.isPresent()) {
            WellspringWorld.claimed(p.server, spring.get(), town, post.id());
            String good = kind.get().good.name().toLowerCase();
            Wellsprings.Site now = WellspringWorld.Data.get(p.server).get(spring.get().id()).orElse(spring.get());
            if (now.fromCave() && !now.root().reached()) Notify.event(p, "town", "civ.wellsprings.claimed_cave", now.kind().displayName, town.name(), ClaimNodes.FADE_DAYS);
            else if (WellspringWorld.stores()) Notify.event(p, "town", "civ.wellsprings.claimed_store", spring.get().kind().displayName, town.name(), now.holds(), good, ClaimNodes.FADE_DAYS);
            else Notify.event(p, "town", "civ.wellsprings.claimed", spring.get().kind().displayName, town.name(), Wellsprings.RICH, good, ClaimNodes.FADE_DAYS);
        } else Notify.event(p, "town", "civ.claim_posts.claimed_for_day_1", kind.get().displayName, town.name(),
                kind.get().good == Resource.WEALTH ? Money.text(dev.primordia.core.civ.rival.RivalCityRules.worth(y)) : Component.literal(y + " " + kind.get().good.name().toLowerCase()),
                Money.text(CivTuning.money(ClaimNodes.UPKEEP)), ClaimNodes.FADE_DAYS);
        return Optional.of(post);
    }

    /** How far from a wellspring's centre its new holder's post may be put up. */
    private static final int PLANT = 8;

    /** Why a town can't have a post by a wellspring that it is about to get by a deal, or empty. */
    public static Optional<ClaimNodes.Refusal> plantRefusal(MinecraftServer server, Town town, Wellsprings.Site s) {
        TownSavedData data = TownSavedData.get(server);
        return ClaimNodes.refusal(data.posts(town.id()), data.allPosts(), data.onlineDays(town.id()), TownChests.citizens(server, town.id()), s.dim(), s.x(), s.z());
    }

    /** Where a post can be put up by a wellspring: open, dry ground that is nobody's or the town's own. Only where chunks are loaded. */
    public static Optional<BlockPos> plantSpot(ServerLevel level, Town town, Wellsprings.Site s) {
        for (int r = 0; r <= PLANT; r += 2)
            for (int dx = -r; dx <= r; dx += 2)
                for (int dz = -r; dz <= r; dz += 2) {
                    if (Math.max(Math.abs(dx), Math.abs(dz)) != r || !level.isLoaded(new BlockPos(s.x() + dx, 0, s.z() + dz))) continue;
                    BlockPos at = level.getHeightmapPos(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, new BlockPos(s.x() + dx, 0, s.z() + dz));
                    BlockState here = level.getBlockState(at);
                    if (!here.canBeReplaced() || !here.getFluidState().isEmpty() || !level.getBlockState(at.below()).isFaceSturdy(level, at.below(), net.minecraft.core.Direction.UP)) continue;
                    Optional<Claimant> owner = Claims.ownerAt(level.getServer(), level.dimension(), at);
                    if (owner.isEmpty() || owner.get().equals(land(town.id()))) return Optional.of(at);
                }
        return Optional.empty();
    }

    /** Puts up a town's post by a wellspring it got by a deal, and claims the wellspring with it. Returns whether it stands. */
    public static boolean plant(ServerLevel level, Town town, Wellsprings.Site s) {
        MinecraftServer server = level.getServer();
        Optional<BlockPos> at = plantRefusal(server, town, s).isPresent() ? Optional.empty() : plantSpot(level, town, s);
        if (at.isEmpty()) return false;
        boolean own = false;
        if (Claims.ownerAt(server, level.dimension(), at.get()).isEmpty()) {
            if (Claims.claim(server, Claims.chunk(level.dimension(), at.get()), land(town.id()), 0, null) != ClaimMap.Result.CLAIMED) return false;
            own = true;
        }
        TownSavedData data = TownSavedData.get(server);
        ClaimNodes.Post post = new ClaimNodes.Post(UUID.randomUUID(), s.dim(), at.get().getX(), at.get().getY(), at.get().getZ(), s.kind().node, data.onlineDays(town.id()), own);
        level.setBlockAndUpdate(at.get(), CLAIM_POST.get().defaultBlockState());
        data.putPost(town.id(), post);
        WellspringWorld.claimed(server, s, town, post.id());
        return true;
    }

    /** One town's post on a wellspring becomes another's, with the chunk it claimed. Returns whether it did. */
    public static boolean handOver(MinecraftServer server, Town from, Town to, Wellsprings.Site s) {
        TownSavedData data = TownSavedData.get(server);
        Optional<ClaimNodes.Post> post = data.posts(from.id()).stream().filter(p -> p.id().equals(s.post())).findFirst();
        Optional<ServerLevel> level = level(server, s.dim());
        if (post.isEmpty() || level.isEmpty() || atCap(server, to)) return false;
        ClaimNodes.Post was = post.get();
        boolean own = false;
        if (was.ownChunk()) {
            ChunkRef chunk = Claims.chunk(level.get().dimension(), new BlockPos(was.x(), was.y(), was.z()));
            Claims.unclaim(server, chunk, land(from.id()));
            if (Claims.claim(server, chunk, land(to.id()), 0, null) != ClaimMap.Result.CLAIMED) {
                Claims.claim(server, chunk, land(from.id()), 0, null);
                return false;
            }
            own = true;
        }
        data.removePost(from.id(), was.id());
        data.putPost(to.id(), new ClaimNodes.Post(was.id(), was.dim(), was.x(), was.y(), was.z(), was.kind(), data.onlineDays(to.id()), own));
        WellspringWorld.claimed(server, s, to, was.id());
        return true;
    }

    /** Whether a town has as many posts as it may. */
    public static boolean atCap(MinecraftServer server, Town t) {
        TownSavedData data = TownSavedData.get(server);
        return ClaimNodes.active(data.posts(t.id()), data.onlineDays(t.id())) >= ClaimNodes.cap(TownChests.citizens(server, t.id()));
    }

    private static Optional<ClaimNodes.Post> refuse(ServerPlayer p, String why) {
        p.displayClientMessage(Component.literal(why).withStyle(ChatFormatting.RED), true);
        return Optional.empty();
    }

    /** The post standing at {@code pos}, with its town. */
    public static Optional<Map.Entry<UUID, ClaimNodes.Post>> at(MinecraftServer server, Level level, BlockPos pos) {
        TownSavedData data = TownSavedData.get(server);
        String dim = level.dimension().location().toString();
        for (Town t : data.all())
            for (ClaimNodes.Post p : data.posts(t.id()))
                if (p.dim().equals(dim) && p.x() == pos.getX() && p.y() == pos.getY() && p.z() == pos.getZ())
                    return Optional.of(Map.entry(t.id(), p));
        return Optional.empty();
    }

    /** A post's block is gone: the post goes, and the chunk it claimed is given back. */
    public static void removed(MinecraftServer server, Level level, BlockPos pos) {
        at(server, level, pos).ifPresent(e -> {
            TownSavedData.get(server).removePost(e.getKey(), e.getValue().id());
            WellspringWorld.postRemoved(server, e.getValue().id());
            if (e.getValue().ownChunk()) Claims.unclaim(server, Claims.chunk(level.dimension(), pos), land(e.getKey()));
        });
    }

    /** A team member near one of their town's posts visits it. */
    static void visit(ServerPlayer p) {
        TownSavedData data = TownSavedData.get(p.server);
        String dim = p.level().dimension().location().toString();
        for (Town t : data.all()) {
            if (!members(p.server, t).contains(p.getUUID())) continue;
            long day = data.onlineDays(t.id());
            for (ClaimNodes.Post post : data.posts(t.id())) {
                if (!post.dim().equals(dim) || post.lastVisit() >= day) continue;
                if (p.distanceToSqr(post.x() + 0.5, post.y(), post.z() + 0.5) <= ClaimNodes.VISIT_RANGE * ClaimNodes.VISIT_RANGE)
                    data.putPost(t.id(), post.visited(day));
            }
        }
    }

    static java.util.Collection<UUID> members(MinecraftServer server, Town t) {
        return dev.primordia.neoforge.civ.rival.RivalCities.members(server, t);
    }

    /** At each new day: an online day for towns with someone on, then yields and upkeep. */
    public static void newDay(MinecraftServer server) {
        TownSavedData data = TownSavedData.get(server);
        for (Town t : data.all()) {
            boolean online = members(server, t).stream().anyMatch(id -> server.getPlayerList().getPlayer(id) != null);
            if (online) {
                data.tickOnlineDay(t.id());
                Moods.dawn(server, t);
                TownSheets.dawn(server, t);
                dev.primordia.neoforge.civ.war.Garrisons.dawn(server, t);
                Arrivals.dawn(server, t);
                dev.primordia.neoforge.civ.rival.CityAsks.dawn(server, t);
            }
            pay(server, t);
        }
    }

    /** What a town's posts bring and cost on a day like this one. */
    static ClaimNodes.Day day(MinecraftServer server, Town t) {
        TownSavedData data = TownSavedData.get(server);
        var posts = data.posts(t.id());
        return ClaimNodes.day(posts, data.onlineDays(t.id()), t.hall().x(), t.hall().z(), dev.primordia.neoforge.civ.vehicle.Vehicles.tapped(server, t.id(), posts),
                post -> WellspringWorld.stores() && WellspringWorld.at(server, post.dim(), post.x(), post.z()).isPresent());
    }

    /** One day's yields from a town's posts, if it can pay their upkeep. Returns whether it paid. */
    public static boolean pay(MinecraftServer server, Town t) {
        TownSavedData data = TownSavedData.get(server);
        var posts = data.posts(t.id());
        if (posts.isEmpty()) return true;
        ClaimNodes.Day d = day(server, t);
        if (d.upkeep() > 0) {
            int upkeep = CivTuning.money(d.upkeep());
            int treasure = dev.primordia.core.civ.rival.RivalCityRules.worth(d.yields().getOrDefault(Resource.WEALTH, 0)); // what the posts bring today can pay for them
            if (Money.fund(server, t.id()) + (long) treasure < upkeep) {
                tell(server, t, Notify.text("civ.claim_posts.claim_posts_unpaid_today", Money.text(upkeep)));
                return false;
            }
        }
        for (var e : d.yields().entrySet()) {
            if (e.getKey() == Resource.FOOD) Tribes.storeFood(server, t.id(), e.getValue());
            else TownStores.add(server, t.id(), e.getKey(), e.getValue(), MoneyRules.NODES);
        }
        Money.charge(server, t.id(), CivTuning.money(d.upkeep()), MoneyRules.UPKEEP);
        return true;
    }

    static void tell(MinecraftServer server, Town t, Component text) {
        ServerPlayer leader = server.getPlayerList().getPlayer(t.leader());
        if (leader != null) dev.primordia.neoforge.util.Notify.event(leader, "town", text.copy().withStyle(Notify.Tone.NOTE.colour));
    }

    /** The level a post stands in. */
    static Optional<ServerLevel> level(MinecraftServer server, String dim) {
        return Optional.ofNullable(server.getLevel(ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse(dim))));
    }
}
