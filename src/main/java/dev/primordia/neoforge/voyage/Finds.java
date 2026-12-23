package dev.primordia.neoforge.voyage;

import dev.primordia.core.galaxy.PlanetRecipe;
import dev.primordia.core.galaxy.Site;
import dev.primordia.core.galaxy.SiteShapes;
import dev.primordia.core.galaxy.Star;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.voyage.FindRules;
import dev.primordia.core.voyage.Planet;
import dev.primordia.core.voyage.SurveyRules;
import dev.primordia.core.wild.AlienBody;
import dev.primordia.core.wild.PlanetNatives;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.data.PartDataLoader;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.network.Net;
import dev.primordia.neoforge.progress.LairSites;
import dev.primordia.neoforge.progress.Progression;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import dev.primordia.neoforge.worldgen.PlanetLevel;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingDestroyBlockEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.level.ExplosionEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import java.util.UUID;

/**
 * What the finds on a generated planet do (planets brief P3; rules in {@link FindRules}). Each find's chest gives each
 * player their own share, once. Six finds act: the observatory, garden, beacon and archive through a block a player
 * right-clicks, the ring when a team steps in, and the ice tomb when it is read with the Survey Lens. Using one is the
 * team's, once, and kept in {@link Voyage.Data}; nothing a find does changes a block, so no chunk is held for it.
 */
public final class Finds {
    private Finds() {}

    static void register() {
        NeoForge.EVENT_BUS.addListener(Finds::openChest);
        NeoForge.EVENT_BUS.addListener(Finds::keepChest);
        NeoForge.EVENT_BUS.addListener(Finds::keepChestFromBlasts);
        NeoForge.EVENT_BUS.addListener((LivingDestroyBlockEvent e) -> {
            if (findChest(e.getEntity().level(), e.getPos()).isPresent()) e.setCanceled(true);
        });
        NeoForge.EVENT_BUS.addListener(Finds::guardianFalls);
        NeoForge.EVENT_BUS.addListener((EntityJoinLevelEvent e) -> {
            // A guardian whose fight was lost with a restart goes back to sleep.
            if (e.getEntity() instanceof CreatureEntity c && c.getPersistentData().contains(GUARDIAN) && !fights.get().containsKey(c.getPersistentData().getString(GUARDIAN)))
                e.setCanceled(true);
        });
        WorldClock.everyPlayer(20, Finds::second);
        WorldClock.everyPlayer(20, Finds::beaconShows);
    }

    // ---- the block a find is worked by ----------------------------------------------------------------------------

    /** Which find a working block belongs to. */
    public enum Works implements StringRepresentable {
        OBSERVATORY, GARDEN, BEACON, ARCHIVE;

        @Override
        public String getSerializedName() {
            return name().toLowerCase(Locale.ROOT);
        }

        static Works of(Site.Kind kind) {
            return switch (kind) {
                case OBSERVATORY -> OBSERVATORY;
                case GARDEN -> GARDEN;
                case BEACON -> BEACON;
                default -> ARCHIVE;
            };
        }
    }

    public static final EnumProperty<Works> WORKS = EnumProperty.create("works", Works.class);

    /** The working block of a kind of find, as a planet's ground is dressed. */
    public static BlockState block(Site.Kind kind) {
        return Voyage.FIND.get().defaultBlockState().setValue(WORKS, Works.of(kind));
    }

    /** The sight glass, the urn, the cold lamp and the whole tablet: never broken in survival, never moved. */
    public static class FindBlock extends Block {
        public FindBlock(Properties props) {
            super(props);
            registerDefaultState(stateDefinition.any().setValue(WORKS, Works.ARCHIVE));
        }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
            b.add(WORKS);
        }

        @Override
        protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
            if (state.getValue(WORKS) != Works.BEACON || !fire(stack)) return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
            if (player instanceof ServerPlayer p && light(p, pos)) {
                if (stack.isDamageableItem()) stack.hurtAndBreak(1, p, net.minecraft.world.entity.LivingEntity.getSlotForHand(hand));
                else if (!p.getAbilities().instabuild && !stack.is(Items.TORCH) && !stack.is(Items.SOUL_TORCH)) stack.shrink(1);
            }
            return ItemInteractionResult.sidedSuccess(level.isClientSide);
        }

        @Override
        protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
            if (player instanceof ServerPlayer p) work(p, pos, state.getValue(WORKS));
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
    }

    /** What lights a beacon: a fire you carry. */
    public static boolean fire(ItemStack stack) {
        return stack.is(Items.FLINT_AND_STEEL) || stack.is(Items.FIRE_CHARGE) || stack.is(Items.TORCH) || stack.is(Items.SOUL_TORCH) || stack.is(Items.BLAZE_POWDER);
    }

    /** A find on the planet a player stands on, by its number in the recipe. */
    public record Here(PlanetLevel level, String planetId, Planet planet, int find, Site site) {}

    /** The find whose block of {@code role} is at {@code pos}, if any. Only the block's column is compared: each find has one. */
    static Optional<Here> at(Level level, BlockPos pos, SiteShapes.Role role) {
        if (!(level instanceof PlanetLevel made)) return Optional.empty();
        var entry = Planets.entryAt(level);
        if (entry.isEmpty()) return Optional.empty();
        List<Site> sites = made.recipe().sites();
        for (int i = 0; i < sites.size(); i++) {
            Site s = sites.get(i);
            if (Math.abs(s.x() - pos.getX()) > s.kind().radius + 2 || Math.abs(s.z() - pos.getZ()) > s.kind().radius + 2) continue;
            int[] at = place(s, role);
            if (at != null && s.x() + at[0] == pos.getX() && s.z() + at[2] == pos.getZ()) return Optional.of(new Here(made, entry.get().getKey(), entry.get().getValue(), i, s));
        }
        return Optional.empty();
    }

    /** Where a find's chest or working block lies, kept: a causeway is thousands of blocks to build for one answer. */
    private static final ServerScoped<Map<String, Optional<int[]>>> places = ServerScoped.of(java.util.concurrent.ConcurrentHashMap::new); // memory-only: worked out from the recipe

    @Nullable
    static int[] place(Site s, SiteShapes.Role role) {
        return places.get().computeIfAbsent(s.kind() + ":" + s.turn() + ":" + s.seed() + ":" + role, k -> Optional.ofNullable(SiteShapes.where(s, role))).orElse(null);
    }

    public static UUID team(ServerPlayer p) {
        return Galaxies.team(p);
    }

    static boolean used(ServerPlayer p, Here h) {
        return Voyage.Data.get(p.server).teamFinds(team(p), h.planetId()).contains(FindRules.USED + h.find());
    }

    static boolean use(ServerPlayer p, Here h) {
        return Voyage.Data.get(p.server).addTeamFind(team(p), h.planetId(), FindRules.USED + h.find());
    }

    /** Right-clicking a find's working block. */
    static void work(ServerPlayer p, BlockPos pos, Works works) {
        Optional<Here> h = at(p.level(), pos, SiteShapes.Role.USE);
        if (h.isEmpty()) return;
        switch (works) {
            case OBSERVATORY -> chart(p, h.get());
            case GARDEN -> seed(p, h.get());
            case BEACON -> Notify.bar(p, Notify.Tone.HINT, FindRules.lit(Voyage.Data.get(p.server).litUntil(team(p), h.get().planetId()), p.server.overworld().getGameTime())
                    ? "voyage.find.beacon.lit" : "voyage.find.beacon.cold");
            case ARCHIVE -> clue(p, h.get());
        }
    }

    // ---- the observatory ------------------------------------------------------------------------------------------

    static void chart(ServerPlayer p, Here h) {
        if (used(p, h)) {
            Notify.bar(p, Notify.Tone.NOTE, "voyage.find.used.observatory");
            return;
        }
        var g = Galaxies.galaxy(p.server);
        Star from = Galaxies.at(p);
        UUID team = team(p);
        OptionalInt star = FindRules.chartable(g, from, Galaxies.Data.get(p.server).charted(team));
        if (star.isEmpty()) {
            Notify.bar(p, Notify.Tone.NOTE, "voyage.find.observatory.none");
            return;
        }
        use(p, h);
        Galaxies.Data.get(p.server).chart(team, star.getAsInt());
        Star found = g.star(star.getAsInt()).orElseThrow();
        Notify.Toast.of("planet_firsts").title("voyage.find.observatory").detail(Notify.text("voyage.find.observatory.charted", found.name())).icon(Items.SPYGLASS).send(p);
        p.serverLevel().sendParticles(ParticleTypes.END_ROD, p.getX(), p.getY() + 2, p.getZ(), 30, 0.6, 1.5, 0.6, 0.05);
        p.serverLevel().playSound(null, p.blockPosition(), PrimordiaSounds.REWARD_CHIME.get(), SoundSource.PLAYERS, 0.6f, 1.2f);
    }

    // ---- the garden -----------------------------------------------------------------------------------------------

    static void seed(ServerPlayer p, Here h) {
        if (used(p, h)) {
            Notify.bar(p, Notify.Tone.NOTE, "voyage.find.used.garden");
            return;
        }
        use(p, h);
        String[] plant = FindRules.gardenPlant(h.site().seed(), h.level().recipe().script().groundBlocks());
        ItemStack seeds = new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse(plant[1])), FindRules.SEEDS);
        net.minecraft.network.chat.Component name = seeds.getHoverName();
        if (!p.getInventory().add(seeds)) p.drop(seeds, false);
        Notify.Toast.of("planet_firsts").title("voyage.find.garden").detail(Notify.text("voyage.find.garden.seeds", FindRules.SEEDS, name)).icon(seeds.isEmpty() ? new ItemStack(Items.WHEAT_SEEDS) : seeds).send(p);
        p.serverLevel().playSound(null, p.blockPosition(), SoundEvents.AZALEA_LEAVES_BREAK, SoundSource.PLAYERS, 0.8f, 1.0f);
    }

    // ---- the archive ----------------------------------------------------------------------------------------------

    static void clue(ServerPlayer p, Here h) {
        if (used(p, h)) {
            Notify.bar(p, Notify.Tone.NOTE, "voyage.find.used.archive");
            return;
        }
        var g = Galaxies.galaxy(p.server);
        UUID team = team(p);
        OptionalInt star = FindRules.clue(g, Galaxies.at(p), EmpireRealms.holders(p.server), Galaxies.Data.get(p.server).charted(team));
        if (star.isEmpty()) {
            Notify.bar(p, Notify.Tone.NOTE, "voyage.find.archive.none");
            return;
        }
        use(p, h);
        Star named = g.star(star.getAsInt()).orElseThrow();
        boolean held = EmpireRealms.holders(p.server).containsKey(named.address());
        Notify.Toast.of("planet_firsts").title("voyage.find.archive").detail(Notify.text(held ? "voyage.find.archive.people" : "voyage.find.archive.planets", named.name())).icon(Items.PAPER).send(p);
        Notify.news(p, Notify.Tone.NOTE, held ? "voyage.find.archive.people" : "voyage.find.archive.planets", named.name());
        p.serverLevel().playSound(null, p.blockPosition(), SoundEvents.BOOK_PAGE_TURN, SoundSource.PLAYERS, 1f, 0.8f);
    }

    // ---- the beacon -----------------------------------------------------------------------------------------------

    /** A beacon lit by a player: it shows the planet's finds to their team for a day. False if it was lit already. */
    static boolean light(ServerPlayer p, BlockPos pos) {
        Optional<Here> h = at(p.level(), pos, SiteShapes.Role.USE);
        if (h.isEmpty()) return false;
        boolean fresh = light(p.server, team(p), h.get().planetId());
        p.serverLevel().sendParticles(ParticleTypes.SOUL_FIRE_FLAME, pos.getX() + 0.5, pos.getY() + 1.2, pos.getZ() + 0.5, 40, 0.3, 0.6, 0.3, 0.03);
        p.serverLevel().playSound(null, pos, SoundEvents.FIRECHARGE_USE, SoundSource.BLOCKS, 1f, 0.7f);
        Notify.Toast.of("planet_firsts").title("voyage.find.beacon").detail(Notify.text(fresh ? "voyage.find.beacon.shows" : "voyage.find.beacon.again")).icon(Items.SOUL_LANTERN).send(p);
        sent.get().clear(); // everyone on the team gets the new markers at the next second
        return true;
    }

    /** Lights a team's beacon on a planet for a day from now. Whether it was out. */
    public static boolean light(net.minecraft.server.MinecraftServer server, UUID team, String planet) {
        Voyage.Data d = Voyage.Data.get(server);
        long now = server.overworld().getGameTime();
        boolean was = FindRules.lit(d.litUntil(team, planet), now);
        if (!was) d.light(team, planet, now + FindRules.BEACON_TICKS);
        return !was;
    }

    /** Which planet's markers, and until when, each player was last sent. */
    private static final ServerScoped<Map<UUID, String>> sent = ServerScoped.perPlayer(HashMap::new); // memory-only: resent after a login or restart

    /** Once a second: a player whose team's beacon on this planet is lit is shown its finds; otherwise the markers go. */
    static void beaconShows(ServerPlayer p) {
        String planet = Planets.dim(p.level());
        long until = p.level() instanceof PlanetLevel ? Voyage.Data.get(p.server).litUntil(team(p), planet) : 0;
        boolean lit = FindRules.lit(until, p.server.overworld().getGameTime());
        String key = lit ? planet + "@" + until : "";
        if (key.equals(sent.get().getOrDefault(p.getUUID(), ""))) return;
        sent.get().put(p.getUUID(), key);
        List<Marker> out = new ArrayList<>();
        if (lit && p.level() instanceof PlanetLevel made) {
            for (Site s : made.recipe().sites()) {
                if (s.kind() == Site.Kind.BEACON) continue;
                int y = made.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, s.x(), s.z());
                out.add(new Marker(s.kind().id(), s.x(), y, s.z()));
            }
        }
        Net.send(p, new MarkersPayload(out, lit ? until : 0));
    }

    /** One find shown by a lit beacon: its kind, for its name, and where it is. */
    public record Marker(String kind, int x, int y, int z) {
        public static final StreamCodec<ByteBuf, Marker> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.STRING_UTF8, Marker::kind, ByteBufCodecs.VAR_INT, Marker::x, ByteBufCodecs.VAR_INT, Marker::y, ByteBufCodecs.VAR_INT, Marker::z, Marker::new);
    }

    /** Server → client: the finds a lit beacon shows, until a game time; none clears them. */
    public record MarkersPayload(List<Marker> markers, long until) implements CustomPacketPayload {
        public static final Type<MarkersPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "find_markers"));
        public static final StreamCodec<ByteBuf, MarkersPayload> STREAM_CODEC = StreamCodec.composite(
                Marker.STREAM_CODEC.apply(ByteBufCodecs.list(16)), MarkersPayload::markers, ByteBufCodecs.VAR_LONG, MarkersPayload::until, MarkersPayload::new);

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    // ---- the chest: a share for each player -----------------------------------------------------------------------

    /** What lies in the chest of a kind of find. */
    static ResourceKey<LootTable> loot(Site.Kind kind) {
        return ResourceKey.create(Registries.LOOT_TABLE, ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "chests/site_" + kind.id()));
    }

    /**
     * The find whose chest stands at {@code pos}, if a chest does. Pistons can't move a chest, as they can't move any
     * block that holds things, so breaking and blasts are all there is to refuse.
     */
    static Optional<Here> findChest(Level level, BlockPos pos) {
        if (!(level.getBlockState(pos).getBlock() instanceof ChestBlock)) return Optional.empty();
        return at(level, pos, SiteShapes.Role.CHEST);
    }

    /**
     * Opening a find's chest gives this player their own share, once, instead of what is in it. A find's chest is built
     * empty; one with a loot table or anything in it was built before shares (or was filled since), and opens as a
     * chest, so nothing in it is locked away.
     */
    static void openChest(PlayerInteractEvent.RightClickBlock e) {
        if (!(e.getEntity() instanceof ServerPlayer p) || p.isSpectator()) return;
        Optional<Here> h = findChest(e.getLevel(), e.getPos());
        if (h.isEmpty()) return;
        if (e.getLevel().getBlockEntity(e.getPos()) instanceof ChestBlockEntity c && (c.getLootTable() != null || !c.isEmpty())) return;
        e.setCanceled(true);
        e.setCancellationResult(InteractionResult.SUCCESS);
        if (e.getHand() == InteractionHand.MAIN_HAND && FindWork.opens(p, h.get(), e.getPos())) takeShare(p, h.get(), e.getPos());
    }

    /** A find's chest can't be broken in survival, or no one after could take their share. */
    static void keepChest(BlockEvent.BreakEvent e) {
        if (e.getPlayer() != null && e.getPlayer().isCreative()) return;
        if (e.getLevel() instanceof Level level && findChest(level, e.getPos()).isPresent()) e.setCanceled(true);
    }

    /** Nor blown up. */
    static void keepChestFromBlasts(ExplosionEvent.Detonate e) {
        if (!(e.getLevel() instanceof PlanetLevel)) return;
        e.getAffectedBlocks().removeIf(pos -> findChest(e.getLevel(), pos).isPresent());
    }

    /** Gives a player their share of a find's chest. The items given; none if they had theirs. */
    public static List<ItemStack> takeShare(ServerPlayer p, Here h, BlockPos chest) {
        if (!Voyage.Data.get(p.server).addFirst(p.getUUID(), h.planetId(), FindRules.LOOT + h.find())) {
            Notify.bar(p, Notify.Tone.NOTE, "voyage.find.share_taken");
            return List.of();
        }
        LootTable table = p.server.reloadableRegistries().getLootTable(loot(h.site().kind()));
        LootParams params = new LootParams.Builder(p.serverLevel()).withParameter(LootContextParams.ORIGIN, Vec3.atCenterOf(chest))
                .withParameter(LootContextParams.THIS_ENTITY, p).withLuck(p.getLuck()).create(LootContextParamSets.CHEST);
        List<ItemStack> got = table.getRandomItems(params, FindRules.shareSeed(h.level().recipe().seed(), h.find(), h.site().seed(), p.getUUID()));
        for (ItemStack s : got) {
            ItemStack give = s.copy();
            if (!p.getInventory().add(give)) p.drop(give, false);
        }
        // A load brought home is shared out far from its chest, which may not be there to open.
        if (p.serverLevel().isLoaded(chest)) {
            p.serverLevel().blockEvent(chest, p.serverLevel().getBlockState(chest).getBlock(), 1, 1);
            p.serverLevel().playSound(null, chest, SoundEvents.CHEST_OPEN, SoundSource.BLOCKS, 0.6f, 1f);
        }
        WorldClock.later(p.server, 30, () -> {
            if (p.serverLevel().isLoaded(chest) && p.serverLevel().getBlockState(chest).getBlock() instanceof ChestBlock) {
                p.serverLevel().blockEvent(chest, p.serverLevel().getBlockState(chest).getBlock(), 1, 0);
                p.serverLevel().playSound(null, chest, SoundEvents.CHEST_CLOSE, SoundSource.BLOCKS, 0.6f, 1f);
            }
        });
        Notify.bar(p, Notify.Tone.HINT, "voyage.find.share", got.size());
        FindWork.after(p, h);
        return got;
    }

    // ---- the ring -------------------------------------------------------------------------------------------------

    /** The persistent-data key that marks a ring's guardian, holding its fight's key. */
    static final String GUARDIAN = "primordia_ring_guardian";

    /** A fight on in a ring: whose, its guardian, and how long nobody of the team has been in the ring. */
    static final class Fight {
        final UUID team, guardian;
        final ServerLevel level;
        final String planet;
        final int find;
        final BlockPos middle;
        int empty;

        Fight(UUID team, UUID guardian, ServerLevel level, String planet, int find, BlockPos middle) {
            this.team = team;
            this.level = level;
            this.guardian = guardian;
            this.planet = planet;
            this.find = find;
            this.middle = middle;
        }
    }

    /** Fights on now, by planet and find. */
    private static final ServerScoped<Map<String, Fight>> fights = ServerScoped.of(HashMap::new); // memory-only: a restart ends a fight, and its guardian sleeps

    static String key(String planet, int find) {
        return planet + "#" + find;
    }

    /** The middle of a ring's floor, where its guardian stands. */
    static BlockPos floor(PlanetLevel level, Site s) {
        int foot = level.getChunkSource().getGenerator().getBaseHeight(s.x(), s.z(), Heightmap.Types.OCEAN_FLOOR_WG, level, level.getChunkSource().randomState());
        return new BlockPos(s.x(), foot - SiteShapes.RING_DEPTH, s.z());
    }

    /** Whether a player stands in a ring: on its floor, or just above it. */
    static boolean inRing(net.minecraft.world.entity.Entity e, BlockPos middle) {
        return Math.hypot(e.getX() - middle.getX() - 0.5, e.getZ() - middle.getZ() - 0.5) <= SiteShapes.RING_FLOOR + 0.5 && e.getY() >= middle.getY() - 1 && e.getY() <= middle.getY() + 4;
    }

    /** Once a second: a player stepping into a ring wakes it, and a fight nobody is in goes back to sleep. */
    static void second(ServerPlayer p) {
        if (!(p.level() instanceof PlanetLevel made) || p.isSpectator()) return;
        String planet = Planets.dim(made);
        List<Site> sites = made.recipe().sites();
        for (int i = 0; i < sites.size(); i++) {
            Site s = sites.get(i);
            if (s.kind() != Site.Kind.RING || Math.hypot(s.x() - p.getX(), s.z() - p.getZ()) > SiteShapes.RING_FLOOR + 1) continue;
            BlockPos middle = floor(made, s);
            if (!inRing(p, middle)) continue;
            Fight on = fights.get().get(key(planet, i));
            if (on != null && made.getEntity(on.guardian) == null) { // gone without falling: a fight that is over
                fights.get().remove(key(planet, i));
                on = null;
            }
            boolean beaten = Voyage.Data.get(p.server).teamFinds(team(p), planet).contains(FindRules.USED + i);
            var quiet = FindRules.wakes(beaten, team(p), on == null ? null : on.team);
            if (quiet.isEmpty()) wake(p, made, planet, i, s, middle);
            else if (quiet.get() == FindRules.Quiet.BUSY) Notify.bar(p, Notify.Tone.NOTE, "voyage.find.ring.busy");
        }
        tend(p.server);
    }

    /** Keeps each guardian in its ring, and puts it back to sleep when its team has been gone a while. */
    private static void tend(net.minecraft.server.MinecraftServer server) {
        long now = server.overworld().getGameTime();
        if (now == lastTend) return;
        lastTend = now;
        for (var it = fights.get().values().iterator(); it.hasNext(); ) {
            Fight f = it.next();
            ServerLevel level = f.level;
            var g = level.getEntity(f.guardian);
            if (g == null || !g.isAlive()) {
                it.remove();
                continue;
            }
            boolean anyone = level.players().stream().anyMatch(pl -> pl instanceof ServerPlayer sp && !sp.isSpectator() && team(sp).equals(f.team) && inRing(sp, f.middle));
            f.empty = anyone ? 0 : f.empty + 1;
            if (f.empty > FindRules.RING_PATIENCE) {
                g.discard();
                it.remove();
                continue;
            }
            if (Math.hypot(g.getX() - f.middle.getX() - 0.5, g.getZ() - f.middle.getZ() - 0.5) > SiteShapes.RING_FLOOR + 2)
                g.teleportTo(f.middle.getX() + 0.5, f.middle.getY(), f.middle.getZ() + 0.5);
        }
    }

    private static long lastTend = -1;

    /** Wakes a ring's guardian for a player's team: one of the planet's own, made hard. */
    static void wake(ServerPlayer p, PlanetLevel level, String planet, int find, Site s, BlockPos middle) {
        Genome g = guardianDesign(level, find);
        CreatureEntity c = Primordia.CREATURE.get().create(level);
        if (c == null || g == null) return;
        c.setGenome(g);
        c.setRank(dev.primordia.core.progress.StageGoals.Rank.ALPHA);
        c.moveTo(middle.getX() + 0.5, middle.getY(), middle.getZ() + 0.5, level.getRandom().nextFloat() * 360, 0);
        String key = key(planet, find);
        c.getPersistentData().putString(GUARDIAN, key);
        fights.get().put(key, new Fight(team(p), c.getUUID(), level, planet, find, middle));
        LairSites.settle(level, c, middle, middle, middle, SiteShapes.RING_FLOOR);
        level.addFreshEntity(c);
        c.setTarget(p);
        for (ServerPlayer o : level.players()) if (inRing(o, middle)) Notify.alert(o, Notify.text("voyage.find.ring.wakes", c.getName().getString()));
        level.playSound(null, middle, SoundEvents.RAVAGER_ROAR, SoundSource.HOSTILE, 1f, 0.8f);
    }

    /** A ring's guardian: one of the planet's own species, its hunter if it has one. */
    @Nullable
    static Genome guardianDesign(PlanetLevel level, int find) {
        PlanetRecipe r = level.recipe();
        if (!r.life().isNone() && !r.life().homes().isEmpty()) {
            List<PlanetNatives.Native> natives = PlanetNatives.of(r);
            PlanetNatives.Native who = natives.stream().filter(n -> n.role() == PlanetNatives.Role.HUNTER).findFirst().orElse(natives.isEmpty() ? null : natives.get(0));
            if (who != null) return dev.primordia.neoforge.progress.WildSpawns.designForNative(r, who);
        }
        // A planet nothing lives on now: what lived there once.
        return extinct(r, find + 40, PlanetNatives.Role.HUNTER);
    }

    /** Beating a guardian pays everyone in its ring, and its ring sleeps for their teams from then on. */
    static void guardianFalls(LivingDeathEvent e) {
        if (!(e.getEntity() instanceof CreatureEntity c) || !c.getPersistentData().contains(GUARDIAN)) return;
        Fight f = fights.get().remove(c.getPersistentData().getString(GUARDIAN));
        if (f == null || !(c.level() instanceof PlanetLevel level)) return;
        Planet planet = Planets.entryAt(level).map(Map.Entry::getValue).orElse(null);
        if (planet == null) return;
        Set<UUID> teams = new java.util.HashSet<>();
        for (ServerPlayer p : level.players()) {
            if (p.isSpectator() || !inRing(p, f.middle)) continue;
            teams.add(team(p));
            if (Voyage.Data.get(p.server).addFirst(p.getUUID(), f.planet, FindRules.RING + f.find))
                Progression.giveDna(p, FindRules.RING_DNA, "a ring's guardian on " + planet.name());
            Notify.Toast.of("planet_firsts").title("voyage.find.ring").detail(Notify.text("voyage.find.ring.beaten", c.getName().getString())).icon(Items.IRON_SWORD).send(p);
        }
        teams.add(f.team);
        for (UUID t : teams) Voyage.Data.get(level.getServer()).addTeamFind(t, f.planet, FindRules.USED + f.find);
    }

    // ---- the ice tomb ---------------------------------------------------------------------------------------------

    /** A creature of a planet's that no longer lives there. */
    @Nullable
    static Genome extinct(PlanetRecipe r, int find, PlanetNatives.Role role) {
        List<AlienBody> bodies = AlienBody.ALL;
        if (bodies.isEmpty()) return null;
        String plan = bodies.get((int) Math.floorMod(r.seed() + find * 0x9E3779B97F4A7C15L, (long) bodies.size())).name();
        var who = new PlanetNatives.Native(FindRules.extinct(find), 0, role, plan);
        return PlanetNatives.design(r, who, PartDataLoader.INSTANCE.all().values(), PartDataLoader.INSTANCE);
    }

    /**
     * The Survey Lens at an ice tomb: the creature in it is written into the reader's journal. The DNA a species pays
     * is the team's, once. True if the lens was used on a tomb.
     */
    static boolean readTomb(ServerPlayer p) {
        if (!(p.level() instanceof PlanetLevel made)) return false;
        List<Site> sites = made.recipe().sites();
        int at = SurveyRules.siteAt(sites, p.getX(), p.getZ());
        if (at < 0 || sites.get(at).kind() != Site.Kind.ICE_TOMB) return false;
        var entry = Planets.entryAt(made).orElseThrow();
        Here h = new Here(made, entry.getKey(), entry.getValue(), at, sites.get(at));
        Genome g = extinct(made.recipe(), at, PlanetNatives.Role.PREY);
        if (g == null) return false;
        boolean fresh = !dev.primordia.neoforge.data.Journals.get(p).species().containsKey(g.id().toString());
        dev.primordia.neoforge.data.Journals.met(p, g.id().toString(), g.name());
        boolean first = use(p, h);
        if (first) Progression.giveDna(p, SurveyRules.SPECIES_DNA, "a creature in the ice on " + h.planet().name());
        Notify.Toast.of("planet_firsts").title("voyage.find.ice_tomb").detail(Notify.text(fresh ? "voyage.find.ice_tomb.read" : "voyage.find.ice_tomb.known", g.name())).icon(Voyage.SURVEY_LENS.get()).send(p);
        p.serverLevel().sendParticles(ParticleTypes.SNOWFLAKE, h.site().x() + 0.5, p.getY() + 2, h.site().z() + 0.5, 30, 2, 1.5, 2, 0.02);
        p.serverLevel().playSound(null, p.blockPosition(), PrimordiaSounds.REWARD_CHIME.get(), SoundSource.PLAYERS, 0.6f, 1.4f);
        return true;
    }

    // ---- for tests ------------------------------------------------------------------------------------------------

    public static Optional<Here> forTestsAt(Level level, BlockPos pos, SiteShapes.Role role) {
        return at(level, pos, role);
    }

    public static void forTestsWork(ServerPlayer p, BlockPos pos) {
        BlockState s = p.level().getBlockState(pos);
        if (s.is(Voyage.FIND.get())) work(p, pos, s.getValue(WORKS));
    }

    public static boolean forTestsLight(ServerPlayer p, BlockPos pos) {
        return light(p, pos);
    }

    public static void forTestsSecond(ServerPlayer p) {
        second(p);
    }

    public static boolean forTestsReadTomb(ServerPlayer p) {
        return readTomb(p);
    }

    public static Optional<CreatureEntity> forTestsGuardian(ServerLevel level, String planet, int find) {
        Fight f = fights.get().get(key(planet, find));
        return f == null ? Optional.empty() : Optional.ofNullable(level.getEntity(f.guardian) instanceof CreatureEntity c ? c : null);
    }

    /** Forgets what a team did with finds, and its charts. */
    public static void forTestsForget(net.minecraft.server.MinecraftServer server, UUID team) {
        Voyage.Data d = Voyage.Data.get(server);
        d.teamFinds.remove(team);
        d.findsLit.remove(team);
        d.setDirty();
        Galaxies.Data.get(server).charted.remove(team);
        sent.get().clear();
    }

    public static Optional<UUID> forTestsFighting(String planet, int find) {
        return Optional.ofNullable(fights.get().get(key(planet, find))).map(f -> f.team);
    }
}
