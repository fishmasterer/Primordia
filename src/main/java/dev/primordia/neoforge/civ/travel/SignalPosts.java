package dev.primordia.neoforge.civ.travel;

import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.core.civ.SignalRules;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.rival.CityStanding;
import dev.primordia.core.civ.rival.TradeRoute;
import dev.primordia.core.claim.Claimant;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.civ.rival.RivalCityData;
import dev.primordia.neoforge.civ.rival.RivalCityWorld;
import dev.primordia.neoforge.claim.Claims;
import dev.primordia.neoforge.clock.WorldClock;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Signal Posts (research 13.2): one per city you hold, your home town included. A won city's post links to its town's
 * once a Road or Rail route runs between them; any two linked posts of the same town reach each other. Use a post to
 * pick a destination, sneak-use to ring it: after 5 seconds standing still and unhurt, you arrive at the other post.
 */
public final class SignalPosts {
    private SignalPosts() {}

    static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(Primordia.MODID);
    static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(Primordia.MODID);

    public static final DeferredBlock<SignalPostBlock> SIGNAL_POST = BLOCKS.register("signal_post",
            () -> new SignalPostBlock(BlockBehaviour.Properties.of().mapColor(MapColor.STONE).strength(3f, 6f).sound(SoundType.STONE)
                    .requiresCorrectToolForDrops()));
    public static final DeferredItem<BlockItem> SIGNAL_POST_ITEM = ITEMS.register("signal_post",
            () -> new BlockItem(SIGNAL_POST.get(), new Item.Properties()));

    public static void register(IEventBus modBus) {
        BLOCKS.register(modBus);
        ITEMS.register(modBus);
        modBus.addListener((BuildCreativeModeTabContentsEvent e) -> {
            if (e.getTabKey() == CreativeModeTabs.FUNCTIONAL_BLOCKS) e.accept(SIGNAL_POST_ITEM.get());
        });
        WorldClock.every(1, SignalPosts::tick);
        NeoForge.EVENT_BUS.addListener((LivingDamageEvent.Post e) -> {
            if (e.getEntity() instanceof ServerPlayer p && channels.containsKey(p.getUUID())) channels.get(p.getUUID()).hurt = true;
        });
        NeoForge.EVENT_BUS.addListener((ServerStoppingEvent e) -> channels.clear());
    }

    // ---- where the posts stand ---------------------------------------------------------------------------------------

    /** A post: whose land it stands on (the town itself, or a city), and where. */
    public record Post(UUID land, boolean city, String dim, BlockPos pos) {}

    public static final class Data extends SavedData {
        static final Factory<Data> FACTORY = new Factory<>(Data::new, Data::load, null);
        final Map<UUID, Post> posts = new LinkedHashMap<>();

        public static Data get(MinecraftServer server) {
            return server.overworld().getDataStorage().computeIfAbsent(FACTORY, "primordia_signal_posts");
        }

        public Optional<Post> of(UUID land) {
            return Optional.ofNullable(posts.get(land));
        }

        Optional<Post> at(String dim, BlockPos pos) {
            for (Post p : posts.values()) if (p.dim().equals(dim) && p.pos().equals(pos)) return Optional.of(p);
            return Optional.empty();
        }

        void put(Post p) {
            posts.put(p.land(), p);
            setDirty();
        }

        public void remove(UUID land) {
            if (posts.remove(land) != null) setDirty();
        }

        @Override
        public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
            ListTag l = new ListTag();
            for (Post p : posts.values()) {
                CompoundTag t = new CompoundTag();
                t.putUUID("Land", p.land());
                t.putBoolean("City", p.city());
                t.putString("Dim", p.dim());
                t.put("Pos", NbtUtils.writeBlockPos(p.pos()));
                l.add(t);
            }
            tag.put("Posts", l);
            return dev.primordia.neoforge.save.Versioned.stamp(tag, dev.primordia.neoforge.save.SaveFormats.SIGNAL_POSTS);
        }

        static Data load(CompoundTag saved, HolderLookup.Provider registries) {
            CompoundTag tag = dev.primordia.neoforge.save.Versioned.upgrade(saved, dev.primordia.neoforge.save.SaveFormats.SIGNAL_POSTS);
            Data d = new Data();
            for (Tag x : tag.getList("Posts", Tag.TAG_COMPOUND)) {
                CompoundTag t = (CompoundTag) x;
                NbtUtils.readBlockPos(t, "Pos").ifPresent(pos ->
                        d.posts.put(t.getUUID("Land"), new Post(t.getUUID("Land"), t.getBoolean("City"), t.getString("Dim"), pos)));
            }
            return d;
        }
    }

    /** The land a post at {@code pos} would serve for {@code t}: the town's own, or a city it holds. */
    static Optional<Post> landFor(MinecraftServer server, Town t, String dim, BlockPos pos) {
        ResourceKey<Level> key = ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse(dim));
        Optional<Claimant> owner = Claims.ownerAt(server, key, pos);
        if (owner.isEmpty()) return Optional.empty();
        if (owner.get().equals(new Claimant(Claimant.SETTLEMENT, t.id()))) return Optional.of(new Post(t.id(), false, dim, pos));
        if (owner.get().kind().equals(Claimant.CITY)) {
            UUID city = owner.get().id();
            if (held(server, city, t)) return Optional.of(new Post(city, true, dim, pos));
        }
        return Optional.empty();
    }

    static boolean held(MinecraftServer server, UUID city, Town t) {
        return RivalCityData.get(server).existing(city, t.id()).map(CityStanding::holds).orElse(false);
    }

    /** Placing a post: on the town's land or a held city's, one per place. Returns false (the post comes back) otherwise. */
    public static boolean placed(ServerPlayer p, BlockPos pos) {
        Optional<Town> t = RivalCities.townOf(p.server, p.getUUID());
        String dim = p.level().dimension().location().toString();
        Optional<Post> post = t.flatMap(town -> landFor(p.server, town, dim, pos));
        if (post.isEmpty()) {
            p.displayClientMessage(Component.literal("A Signal Post goes on your town's land or a city you hold.").withStyle(ChatFormatting.RED), true);
            return false;
        }
        Data data = Data.get(p.server);
        if (data.of(post.get().land()).isPresent()) {
            p.displayClientMessage(Component.literal("This place already has its Signal Post.").withStyle(ChatFormatting.RED), true);
            return false;
        }
        data.put(post.get());
        p.displayClientMessage(Component.literal("Signal Post raised. It links to your town's once a Road or Rail route joins them.")
                .withStyle(ChatFormatting.GOLD), true);
        return true;
    }

    static void removed(MinecraftServer server, Level level, BlockPos pos) {
        Data data = Data.get(server);
        data.at(level.dimension().location().toString(), pos).ifPresent(p -> data.remove(p.land()));
    }

    // ---- links -----------------------------------------------------------------------------------------------------

    /** The posts a town's network reaches: its own, and each held city's whose route to the town is a Road or better. */
    public static List<Post> network(MinecraftServer server, Town t) {
        Data data = Data.get(server);
        List<Post> out = new ArrayList<>();
        data.of(t.id()).ifPresent(out::add);
        for (UUID city : RivalCityData.get(server).citiesOf(t.id())) {
            Optional<Post> p = data.of(city);
            if (p.isEmpty() || !held(server, city, t)) continue;
            int grade = RivalCities.progress(server, city, t.id(), "trade", TradeRoute.GRADE);
            if (SignalRules.linked(grade)) out.add(p.get());
        }
        return out;
    }

    static String name(MinecraftServer server, Post p) {
        if (!p.city()) return TownSavedData.get(server).get(p.land()).map(Town::name).orElse("your town");
        return RivalCityData.get(server).get(p.land()).map(c -> c.name()).orElse("a city");
    }

    // ---- using a post ------------------------------------------------------------------------------------------------

    private static final Map<UUID, UUID> chosen = new HashMap<>();

    static final class Channel {
        final Post to;
        final Vec3 from;
        final long done;
        boolean hurt;

        Channel(Post to, Vec3 from, long done) {
            this.to = to;
            this.from = from;
            this.done = done;
        }
    }

    private static final Map<UUID, Channel> channels = new HashMap<>();

    /** Use: pick the next destination. Sneak-use: ring the post and channel toward it. */
    static void used(ServerPlayer p, BlockPos pos) {
        Data data = Data.get(p.server);
        String dim = p.level().dimension().location().toString();
        Optional<Post> here = data.at(dim, pos);
        Optional<Town> t = RivalCities.townOf(p.server, p.getUUID());
        if (here.isEmpty() || t.isEmpty()) {
            p.displayClientMessage(Component.literal("This Signal Post answers to nobody you know.").withStyle(ChatFormatting.GRAY), true);
            return;
        }
        List<Post> net = network(p.server, t.get());
        if (!net.contains(here.get())) {
            p.displayClientMessage(Component.literal("Not linked yet: ride a Road or Rail route between this city and your town.")
                    .withStyle(ChatFormatting.YELLOW), true);
            return;
        }
        List<Post> others = new ArrayList<>(net);
        others.remove(here.get());
        if (others.isEmpty()) {
            p.displayClientMessage(Component.literal("No other Signal Post is linked to this one yet.").withStyle(ChatFormatting.YELLOW), true);
            return;
        }
        Optional<Post> current = Optional.ofNullable(chosen.get(p.getUUID())).flatMap(data::of).filter(others::contains);
        if (!p.isShiftKeyDown() || current.isEmpty()) {
            Post next = SignalRules.next(others, current.orElse(null)).orElseThrow();
            if (p.isShiftKeyDown()) current = Optional.of(next);
            else {
                chosen.put(p.getUUID(), next.land());
                p.displayClientMessage(Component.literal("Signal set for " + name(p.server, next) + ". Sneak-use to ring it.")
                        .withStyle(ChatFormatting.AQUA), true);
                return;
            }
        }
        chosen.put(p.getUUID(), current.get().land());
        channels.put(p.getUUID(), new Channel(current.get(), p.position(), p.serverLevel().getGameTime() + SignalRules.CHANNEL));
        p.serverLevel().playSound(null, pos, PrimordiaSounds.SIGNAL_RING.get(), SoundSource.BLOCKS, 1.5f, 1.4f);
        p.displayClientMessage(Component.literal("Ringing for " + name(p.server, current.get()) + ": stand still for 5 seconds.")
                .withStyle(ChatFormatting.AQUA), true);
    }

    static void tick(MinecraftServer server) {
        if (channels.isEmpty()) return;
        for (var it = channels.entrySet().iterator(); it.hasNext(); ) {
            var e = it.next();
            ServerPlayer p = server.getPlayerList().getPlayer(e.getKey());
            Channel c = e.getValue();
            if (p == null) { it.remove(); continue; }
            if (SignalRules.broken(c.hurt, p.position().distanceTo(c.from))) {
                it.remove();
                p.displayClientMessage(Component.literal("The signal breaks.").withStyle(ChatFormatting.RED), true);
                continue;
            }
            p.serverLevel().sendParticles(ParticleTypes.END_ROD, p.getX(), p.getY() + 1, p.getZ(), 2, 0.3, 0.6, 0.3, 0.01);
            if (p.serverLevel().getGameTime() < c.done) continue;
            it.remove();
            arrive(server, p, c.to);
        }
    }

    /** Sends the player to a post, standing on top of it or beside it. */
    static boolean arrive(MinecraftServer server, ServerPlayer p, Post to) {
        ServerLevel level = server.getLevel(ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse(to.dim())));
        if (level == null) return false;
        if (!level.getBlockState(to.pos()).is(SIGNAL_POST.get()) && level.isLoaded(to.pos())) {
            Data.get(server).remove(to.land());
            p.displayClientMessage(Component.literal("That Signal Post is gone.").withStyle(ChatFormatting.RED), true);
            return false;
        }
        BlockPos at = to.pos().above();
        p.teleportTo(level, at.getX() + 0.5, at.getY(), at.getZ() + 0.5, p.getYRot(), p.getXRot());
        level.playSound(null, at, PrimordiaSounds.SIGNAL_LINK.get(), SoundSource.BLOCKS, 1f, 1.2f);
        p.displayClientMessage(Component.literal("You arrive at " + name(server, to) + ".").withStyle(ChatFormatting.GOLD), true);
        return true;
    }

    // ---- for tests -------------------------------------------------------------------------------------------------------

    public static void forTestsUse(ServerPlayer p, BlockPos pos) {
        used(p, pos);
    }

    public static boolean forTestsChanneling(UUID player) {
        return channels.containsKey(player);
    }

    public static void forTestsFinish(MinecraftServer server, UUID player) {
        Channel c = channels.remove(player);
        ServerPlayer p = server.getPlayerList().getPlayer(player);
        if (c != null && p != null) arrive(server, p, c.to);
    }

    public static void forTestsHurt(UUID player) {
        Channel c = channels.get(player);
        if (c != null) c.hurt = true;
    }

    public static void forTestsTick(MinecraftServer server) {
        tick(server);
    }
}
