package dev.primordia.neoforge.civ;

import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.api.event.WorldClockEvent;
import dev.primordia.core.civ.ClaimNodes;
import dev.primordia.core.civ.Town;
import dev.primordia.core.claim.ChunkRef;
import dev.primordia.core.claim.Claimant;
import dev.primordia.core.claim.ClaimMap;
import dev.primordia.core.sim.Resource;
import dev.primordia.neoforge.Primordia;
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
 * a river crossing or a coast. It claims its chunk for the town, pays its good at each new day less 1 wealth upkeep,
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
        if (level.dimension() == Level.NETHER) return netherSurvey(level, pos);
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

    /**
     * The Nether's survey: quartz, Nether gold, gilded blackstone and glowstone within 8 blocks round the post, up
     * and down. Ancient debris never counts, so netherite stays something a player digs for.
     */
    static ClaimNodes.Survey netherSurvey(ServerLevel level, BlockPos pos) {
        int ores = 0;
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (int dx = -8; dx <= 8; dx++)
            for (int dz = -8; dz <= 8; dz++)
                for (int dy = -12; dy <= 12; dy++) {
                    BlockState s = level.getBlockState(m.set(pos.getX() + dx, pos.getY() + dy, pos.getZ() + dz));
                    if (s.is(Blocks.NETHER_QUARTZ_ORE) || s.is(Blocks.NETHER_GOLD_ORE) || s.is(Blocks.GILDED_BLACKSTONE) || s.is(Blocks.GLOWSTONE)) ores++;
                }
        return new ClaimNodes.Survey(ores, 0, 0, false, false);
    }

    static String describe(ClaimNodes.Refusal r, int cap) {
        return switch (r) {
            case NOT_LEADER -> "Only a town's leader places Claim Posts.";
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
        Optional<Town> led = Towns.ledBy(p);
        if (led.isEmpty()) return refuse(p, describe(ClaimNodes.Refusal.NOT_LEADER, 0));
        Town town = led.get();
        TownSavedData data = TownSavedData.get(p.server);
        int citizens = TownChests.citizens(p.server, town.id());
        long day = data.onlineDays(town.id());
        String dim = level.dimension().location().toString();
        Optional<ClaimNodes.Refusal> no = ClaimNodes.refusal(data.posts(town.id()), data.allPosts(), day, citizens, dim, pos.getX(), pos.getZ());
        if (no.isPresent()) return refuse(p, describe(no.get(), ClaimNodes.cap(citizens)));
        Optional<Claimant> owner = Claims.ownerAt(p.server, level.dimension(), pos);
        if (owner.isPresent() && !owner.get().equals(land(town.id()))) return refuse(p, describe(ClaimNodes.Refusal.CLAIMED, 0));
        ClaimNodes.Survey s = survey(level, pos);
        Optional<ClaimNodes.Kind> kind = ClaimNodes.classify(s, dim);
        if (kind.isEmpty()) return refuse(p, ClaimNodes.NETHER.equals(dim)
                ? "No node here. A Nether Mine needs " + ClaimNodes.CAVE_ORES + " quartz, gold or glowstone blocks around it (" + s.ores() + ")."
                : ClaimNodes.missing(s));
        boolean own = false;
        if (owner.isEmpty()) {
            ClaimMap.Result r = Claims.claim(p.server, Claims.chunk(level.dimension(), pos), land(town.id()), 0, p.getUUID());
            if (r != ClaimMap.Result.CLAIMED) return refuse(p, describe(ClaimNodes.Refusal.CLAIMED, 0));
            own = true;
        }
        ClaimNodes.Post post = new ClaimNodes.Post(UUID.randomUUID(), dim, pos.getX(), pos.getY(), pos.getZ(), kind.get(), day, own);
        data.putPost(town.id(), post);
        int y = ClaimNodes.dailyYield(kind.get(), post.fromHall(town.hall().x(), town.hall().z()));
        if (kind.get() == ClaimNodes.Kind.NETHER_MINE) {
            level.playSound(null, pos, PrimordiaSounds.PLANS_DRAWN.get(), SoundSource.PLAYERS, 1, 1);
            p.sendSystemMessage(Component.literal("Nether Mine claimed for " + town.name() + ": an outpost that sends " + (2 * y) + " quartz, "
                    + (2 * y) + " gold nuggets and " + y + " glowstone dust to your Market each day, 1 wealth upkeep. Visit within "
                    + ClaimNodes.FADE_DAYS + " days you play or it fades.").withStyle(ChatFormatting.GOLD));
            return Optional.of(post);
        }
        level.playSound(null, pos, PrimordiaSounds.PLANS_DRAWN.get(), SoundSource.PLAYERS, 1, 1);
        p.sendSystemMessage(Component.literal(kind.get().displayName + " claimed for " + town.name() + ": " + y + " "
                + kind.get().good.name().toLowerCase() + " a day, 1 wealth upkeep. Visit within " + ClaimNodes.FADE_DAYS
                + " days you play or it fades.").withStyle(ChatFormatting.GOLD));
        return Optional.of(post);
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
        return dev.primordia.neoforge.team.Teams.roster(server).membersWith(t.leader());
    }

    /** At each new day: an online day for towns with someone on, then yields and upkeep. */
    public static void newDay(MinecraftServer server) {
        TownSavedData data = TownSavedData.get(server);
        for (Town t : data.all()) {
            boolean online = members(server, t).stream().anyMatch(id -> server.getPlayerList().getPlayer(id) != null);
            if (online) data.tickOnlineDay(t.id());
            pay(server, t);
        }
    }

    /** One day's yields from a town's posts, if it can pay their upkeep. Returns whether it paid. */
    public static boolean pay(MinecraftServer server, Town t) {
        TownSavedData data = TownSavedData.get(server);
        var posts = data.posts(t.id());
        if (posts.isEmpty()) return true;
        ClaimNodes.Day d = ClaimNodes.day(posts, data.onlineDays(t.id()), t.hall().x(), t.hall().z());
        var ledger = data.ledger(t.id());
        if (d.upkeep() > 0) {
            var paid = ledger.spend(Map.of(Resource.WEALTH, (long) d.upkeep()));
            if (paid == ledger) {
                tell(server, t, "Claim Posts unpaid today: " + d.upkeep() + " wealth upkeep was short, so the nodes gave nothing.");
                return false;
            }
            ledger = paid;
        }
        for (var e : d.yields().entrySet()) {
            if (e.getKey() == Resource.FOOD) Tribes.storeFood(server, t.id(), e.getValue());
            else ledger = ledger.receive(e.getKey(), e.getValue());
        }
        // Nether Mines send their goods to the Market's stores; what doesn't fit (or with no Market) pays as wealth.
        var stores = dev.primordia.neoforge.civ.rival.TradeRoutes.marketStores(server, t);
        for (int y : ClaimNodes.mines(posts, data.onlineDays(t.id()), t.hall().x(), t.hall().z())) {
            boolean all = true;
            for (var g : ClaimNodes.mineGoods(y).entrySet()) {
                var item = net.minecraft.core.registries.BuiltInRegistries.ITEM.get(ResourceLocation.parse(g.getKey()));
                all &= deposit(stores, new net.minecraft.world.item.ItemStack(item, g.getValue()));
            }
            if (!all) ledger = ledger.receive(Resource.WEALTH, y);
        }
        data.putLedger(t.id(), ledger);
        return true;
    }

    /** Puts {@code s} into the first stores with room. Returns whether all of it fit. */
    static boolean deposit(java.util.List<net.minecraft.world.Container> stores, net.minecraft.world.item.ItemStack s) {
        for (var c : stores) {
            for (int i = 0; i < c.getContainerSize() && !s.isEmpty(); i++) {
                var have = c.getItem(i);
                if (have.isEmpty()) { c.setItem(i, s.copy()); s.setCount(0); }
                else if (net.minecraft.world.item.ItemStack.isSameItemSameComponents(have, s)) {
                    int n = Math.min(s.getCount(), have.getMaxStackSize() - have.getCount());
                    have.grow(n);
                    s.shrink(n);
                }
            }
            c.setChanged();
            if (s.isEmpty()) return true;
        }
        return s.isEmpty();
    }

    static void tell(MinecraftServer server, Town t, String text) {
        ServerPlayer leader = server.getPlayerList().getPlayer(t.leader());
        if (leader != null) leader.sendSystemMessage(Component.literal(text).withStyle(ChatFormatting.GRAY));
    }

    /** The level a post stands in. */
    static Optional<ServerLevel> level(MinecraftServer server, String dim) {
        return Optional.ofNullable(server.getLevel(ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse(dim))));
    }
}
