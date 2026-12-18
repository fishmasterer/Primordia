package dev.primordia.neoforge.civ.travel;

import dev.primordia.neoforge.util.Notify;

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
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.primordia.neoforge.save.WorldCodecs;
import dev.primordia.neoforge.save.WorldStore;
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
            if (e.getEntity() instanceof ServerPlayer p && channels.get().containsKey(p.getUUID())) channels.get().get(p.getUUID()).hurt = true;
        });
        NeoForge.EVENT_BUS.addListener((ServerStoppingEvent e) -> channels.get().clear());
    }

    // ---- where the posts stand ---------------------------------------------------------------------------------------

    /** A post: whose land it stands on (the town itself, or a city), and where. */
    public record Post(UUID land, boolean city, String dim, BlockPos pos) {}

    /** Every signal post, by the land it stands for ({@code primordia_signal_posts}). */
    public static final class Data extends WorldStore<Map<UUID, Post>> {
        private static final Codec<Post> POST = RecordCodecBuilder.create(i -> i.group(
                WorldCodecs.UUID.fieldOf("Land").forGetter(Post::land),
                WorldCodecs.field(Codec.BOOL, "City", false).forGetter(Post::city),
                WorldCodecs.field(Codec.STRING, "Dim", "").forGetter(Post::dim),
                WorldCodecs.XYZ.xmap(a -> new BlockPos(a[0], a[1], a[2]), b -> new int[]{b.getX(), b.getY(), b.getZ()}).fieldOf("Pos").forGetter(Post::pos)
        ).apply(i, Post::new));

        static final Codec<Map<UUID, Post>> CODEC = WorldCodecs.root("Posts", WorldCodecs.list(POST), List.of()).xmap(l -> {
            Map<UUID, Post> m = new LinkedHashMap<>();
            for (Post p : l) m.put(p.land(), p);
            return java.util.Collections.unmodifiableMap(m);
        }, m -> List.copyOf(m.values()));

        public static final Kind<Map<UUID, Post>, Data> KIND = WorldStore.kind("primordia_signal_posts",
                dev.primordia.neoforge.save.SaveFormats.SIGNAL_POSTS, CODEC, Map::of, Data::new);
        public static final Factory<Data> FACTORY = KIND.factory();

        private Data(Map<UUID, Post> posts) {
            super(KIND, posts);
        }

        public static Data get(MinecraftServer server) {
            return KIND.get(server);
        }

        public Optional<Post> of(UUID land) {
            return Optional.ofNullable(get().get(land));
        }

        Optional<Post> at(String dim, BlockPos pos) {
            for (Post p : get().values()) if (p.dim().equals(dim) && p.pos().equals(pos)) return Optional.of(p);
            return Optional.empty();
        }

        void put(Post p) {
            update(m -> p.equals(m.get(p.land())) ? m : WorldCodecs.with(m, p.land(), p));
        }

        public void remove(UUID land) {
            update(m -> WorldCodecs.without(m, land));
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
            Notify.bar(p, Notify.Tone.DANGER, "civ.signal_posts.signal_post_goes_on");
            return false;
        }
        Data data = Data.get(p.server);
        if (data.of(post.get().land()).isPresent()) {
            Notify.bar(p, Notify.Tone.DANGER, "civ.signal_posts.this_place_already_has");
            return false;
        }
        data.put(post.get());
        Notify.bar(p, Notify.Tone.NEWS, "civ.signal_posts.signal_post_raised_links");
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

    private static final dev.primordia.neoforge.util.ServerScoped<Map<UUID, UUID>> chosen = dev.primordia.neoforge.util.ServerScoped.of(() -> new HashMap<>()); // memory-only: a choice in an open menu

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

    private static final dev.primordia.neoforge.util.ServerScoped<Map<UUID, Channel>> channels = dev.primordia.neoforge.util.ServerScoped.of(() -> new HashMap<>()); // memory-only: a travel in progress

    /** Use: pick the next destination. Sneak-use: ring the post and channel toward it. */
    static void used(ServerPlayer p, BlockPos pos) {
        Data data = Data.get(p.server);
        String dim = p.level().dimension().location().toString();
        Optional<Post> here = data.at(dim, pos);
        Optional<Town> t = RivalCities.townOf(p.server, p.getUUID());
        if (here.isEmpty() || t.isEmpty()) {
            Notify.bar(p, Notify.Tone.NOTE, "civ.signal_posts.this_signal_post_answers");
            return;
        }
        List<Post> net = network(p.server, t.get());
        if (!net.contains(here.get())) {
            Notify.bar(p, Notify.Tone.HINT, "civ.signal_posts.not_linked_yet_ride");
            return;
        }
        List<Post> others = new ArrayList<>(net);
        others.remove(here.get());
        if (others.isEmpty()) {
            Notify.bar(p, Notify.Tone.HINT, "civ.signal_posts.no_other_signal_post");
            return;
        }
        Optional<Post> current = Optional.ofNullable(chosen.get().get(p.getUUID())).flatMap(data::of).filter(others::contains);
        if (!p.isShiftKeyDown() || current.isEmpty()) {
            Post next = SignalRules.next(others, current.orElse(null)).orElseThrow();
            if (p.isShiftKeyDown()) current = Optional.of(next);
            else {
                chosen.get().put(p.getUUID(), next.land());
                Notify.bar(p, Notify.Tone.NEWS, "civ.signal_posts.signal_set_for_sneak", name(p.server, next));
                return;
            }
        }
        chosen.get().put(p.getUUID(), current.get().land());
        channels.get().put(p.getUUID(), new Channel(current.get(), p.position(), p.serverLevel().getGameTime() + SignalRules.CHANNEL));
        p.serverLevel().playSound(null, pos, PrimordiaSounds.SIGNAL_RING.get(), SoundSource.BLOCKS, 1.5f, 1.4f);
        Notify.bar(p, Notify.Tone.NEWS, "civ.signal_posts.ringing_for_stand_still", name(p.server, current.get()));
    }

    static void tick(MinecraftServer server) {
        if (channels.get().isEmpty()) return;
        for (var it = channels.get().entrySet().iterator(); it.hasNext(); ) {
            var e = it.next();
            ServerPlayer p = server.getPlayerList().getPlayer(e.getKey());
            Channel c = e.getValue();
            if (p == null) { it.remove(); continue; }
            if (SignalRules.broken(c.hurt, p.position().distanceTo(c.from))) {
                it.remove();
                Notify.bar(p, Notify.Tone.DANGER, "civ.signal_posts.signal_breaks");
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
            Notify.bar(p, Notify.Tone.DANGER, "civ.signal_posts.that_signal_post_gone");
            return false;
        }
        BlockPos at = to.pos().above();
        p.teleportTo(level, at.getX() + 0.5, at.getY(), at.getZ() + 0.5, p.getYRot(), p.getXRot());
        level.playSound(null, at, PrimordiaSounds.SIGNAL_LINK.get(), SoundSource.BLOCKS, 1f, 1.2f);
        Notify.bar(p, Notify.Tone.NEWS, "civ.signal_posts.arrive_at", name(server, to));
        return true;
    }

    // ---- for tests -------------------------------------------------------------------------------------------------------

    public static void forTestsUse(ServerPlayer p, BlockPos pos) {
        used(p, pos);
    }

    public static boolean forTestsChanneling(UUID player) {
        return channels.get().containsKey(player);
    }

    public static void forTestsFinish(MinecraftServer server, UUID player) {
        Channel c = channels.get().remove(player);
        ServerPlayer p = server.getPlayerList().getPlayer(player);
        if (c != null && p != null) arrive(server, p, c.to);
    }

    public static void forTestsHurt(UUID player) {
        Channel c = channels.get().get(player);
        if (c != null) c.hurt = true;
    }

    public static void forTestsTick(MinecraftServer server) {
        tick(server);
    }
}
