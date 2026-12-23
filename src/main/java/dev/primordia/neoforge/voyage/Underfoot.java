package dev.primordia.neoforge.voyage;

import dev.primordia.core.galaxy.HiddenHome;
import dev.primordia.core.galaxy.Site;
import dev.primordia.core.galaxy.SmallFinds;
import dev.primordia.core.galaxy.SmallFinds.Kind;
import dev.primordia.core.progress.Diet;
import dev.primordia.core.voyage.FindRules;
import dev.primordia.core.voyage.Planet;
import dev.primordia.core.voyage.SurveyRules;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.progress.Progression;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import dev.primordia.neoforge.wild.HerdLives;
import dev.primordia.neoforge.worldgen.PlanetLevel;
import dev.primordia.neoforge.worldgen.PlanetWeathers;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.protocol.game.ClientboundBlockUpdatePacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.level.ChunkWatchEvent;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * The small finds underfoot on a planet (docs/small-finds.md; rules in {@link SmallFinds}). Each player has what is in
 * one once, and taking it changes no block, so nobody races a friend to one and no chunk is kept for it. What a player
 * has taken is shown to them alone as spent: the server tells their client the block is shut, and nobody else's.
 */
public final class Underfoot {
    private Underfoot() {}

    static void register() {
        NeoForge.EVENT_BUS.addListener(Underfoot::struck);
        NeoForge.EVENT_BUS.addListener((ChunkWatchEvent.Sent e) -> show(e.getPlayer(), e.getLevel(), e.getChunk(), null));
        WorldClock.everyPlayer(20, Underfoot::second);
    }

    // ---- the block ------------------------------------------------------------------------------------------------

    /** The kind, as a block state names it. */
    public enum Look implements StringRepresentable {
        POD, BLOOM, GEODE, BONES, MARKER, CLUTCH, STAR_STONE, PACK, PUFF, CHIME, HUSK, TILE, MOUND;

        public final Kind kind = Kind.valueOf(name());

        @Override
        public String getSerializedName() {
            return kind.id();
        }
    }

    public static final EnumProperty<Look> LOOK = EnumProperty.create("kind", Look.class);
    /** Whether there is something in it still, for whoever is looking. In the world only a bloom is ever shut. */
    public static final BooleanProperty OPEN = BooleanProperty.create("open");

    /** A kind's block as a planet's ground has it. */
    public static BlockState block(Kind kind) {
        return Voyage.SMALL_FIND.get().defaultBlockState().setValue(LOOK, Look.valueOf(kind.name())).setValue(OPEN, kind != Kind.BLOOM);
    }

    public static class SmallFindBlock extends Block {
        private static final VoxelShape LOW = box(2, 0, 2, 14, 5, 14), TALL = box(4, 0, 4, 12, 14, 12), ROCK = box(3, 0, 3, 13, 9, 13);

        public SmallFindBlock(Properties props) {
            super(props);
            registerDefaultState(stateDefinition.any().setValue(LOOK, Look.GEODE).setValue(OPEN, true));
        }

        static int light(BlockState s) {
            if (!s.getValue(OPEN)) return 0;
            return switch (s.getValue(LOOK)) {
                case POD, BLOOM -> 9;
                case CHIME, GEODE -> 5;
                case STAR_STONE -> 3;
                default -> 0;
            };
        }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
            b.add(LOOK, OPEN);
        }

        @Override
        protected VoxelShape getShape(BlockState s, BlockGetter level, BlockPos pos, CollisionContext ctx) {
            return switch (s.getValue(LOOK)) {
                case POD, MARKER, CHIME, BLOOM -> TALL;
                case GEODE, STAR_STONE, PACK, PUFF, HUSK -> ROCK;
                default -> LOW;
            };
        }

        /** Only the stones are in the way. The rest are walked through, as plants are. */
        @Override
        protected VoxelShape getCollisionShape(BlockState s, BlockGetter level, BlockPos pos, CollisionContext ctx) {
            return switch (s.getValue(LOOK)) {
                case GEODE, STAR_STONE, MARKER -> getShape(s, level, pos, ctx);
                default -> Shapes.empty();
            };
        }

        @Override
        protected boolean canSurvive(BlockState s, LevelReader level, BlockPos pos) {
            return level.getBlockState(pos.below()).isFaceSturdy(level, pos.below(), Direction.UP);
        }

        @Override
        protected BlockState updateShape(BlockState s, Direction side, BlockState other, LevelAccessor level, BlockPos pos, BlockPos otherPos) {
            return side == Direction.DOWN && !canSurvive(s, level, pos) ? Blocks.AIR.defaultBlockState() : s;
        }

        @Override
        protected InteractionResult useWithoutItem(BlockState s, Level level, BlockPos pos, Player player, BlockHitResult hit) {
            if (player instanceof ServerPlayer p && !p.isSpectator()) take(p, pos);
            return InteractionResult.sidedSuccess(level.isClientSide);
        }

        @Override
        protected void entityInside(BlockState s, Level level, BlockPos pos, Entity e) {
            if (s.getValue(LOOK) == Look.PUFF && e instanceof ServerPlayer p && !p.isSpectator() && !p.isShiftKeyDown() && !p.isPassenger() && !p.getAbilities().flying) take(p, pos);
        }

        @Override
        public void animateTick(BlockState s, Level level, BlockPos pos, net.minecraft.util.RandomSource r) {
            if (!s.getValue(OPEN) || r.nextInt(5) != 0) return;
            double x = pos.getX() + 0.3 + r.nextDouble() * 0.4, y = pos.getY() + 0.5 + r.nextDouble() * 0.4, z = pos.getZ() + 0.3 + r.nextDouble() * 0.4;
            switch (s.getValue(LOOK)) {
                case POD, BLOOM -> level.addParticle(ParticleTypes.GLOW, x, y, z, 0, 0.02, 0);
                case CHIME -> level.addParticle(ParticleTypes.NOTE, x, y + 0.4, z, r.nextDouble(), 0, 0);
                case PUFF -> level.addParticle(ParticleTypes.CLOUD, x, y, z, 0, 0.03, 0);
                case STAR_STONE -> level.addParticle(ParticleTypes.SMOKE, x, y, z, 0, 0.02, 0);
                default -> {}
            }
        }
    }

    // ---- where they are -------------------------------------------------------------------------------------------

    private static final ServerScoped<Map<String, Optional<SmallFinds.Deck>>> decks = ServerScoped.of(java.util.concurrent.ConcurrentHashMap::new); // memory-only: worked out from the planet

    /** What a planet has underfoot; empty anywhere else. Safe on the threads that make ground. */
    public static Optional<SmallFinds.Deck> deck(ServerLevel level) {
        if (level instanceof PlanetLevel made)
            return HiddenHome.is(made.recipe()) ? Optional.empty() : decks.get().computeIfAbsent(Planets.dim(level) + "@" + made.recipe().seed(), k -> Optional.of(SmallFinds.of(made.recipe())));
        return decks.get().computeIfAbsent(Planets.dim(level), k -> Planets.at(level).filter(p -> p.ring() > 0).map(p -> SmallFinds.deal(level.getSeed() ^ k.hashCode() * 0x9E3779B97F4A7C15L,
                !p.hazards().isEmpty(), !p.life().isNone(), !p.life().isNone(), false)));
    }

    /** A small find lying in a chunk. */
    public record Lying(Kind kind, BlockPos pos) {}

    /** The one in a chunk, while it still lies where the planet put it with nothing on top. */
    static Optional<Lying> lying(SmallFinds.Deck deck, LevelChunk chunk) {
        ChunkPos at = chunk.getPos();
        Optional<Kind> kind = SmallFinds.in(deck, at.x, at.z);
        if (kind.isEmpty()) return Optional.empty();
        for (int[] s : SmallFinds.spots(deck, at.x, at.z)) {
            int x = at.getMinBlockX() + s[0], z = at.getMinBlockZ() + s[1];
            BlockPos pos = new BlockPos(x, chunk.getHeight(Heightmap.Types.WORLD_SURFACE, x, z), z);
            if (is(chunk.getBlockState(pos), kind.get())) return Optional.of(new Lying(kind.get(), pos));
        }
        return Optional.empty();
    }

    private static boolean is(BlockState s, Kind kind) {
        return s.is(Voyage.SMALL_FIND.get()) && s.getValue(LOOK).kind == kind;
    }

    /** Those within so many blocks of a player that have something for them still. */
    static List<Lying> near(ServerPlayer p, int range) {
        ServerLevel level = p.serverLevel();
        SmallFinds.Deck deck = deck(level).orElse(null);
        if (deck == null) return List.of();
        List<Lying> out = new java.util.ArrayList<>();
        int r = (range >> 4) + 1;
        ChunkPos at = p.chunkPosition();
        for (int cx = at.x - r; cx <= at.x + r; cx++) for (int cz = at.z - r; cz <= at.z + r; cz++) {
            if (SmallFinds.in(deck, cx, cz).isEmpty()) continue;
            LevelChunk chunk = level.getChunkSource().getChunkNow(cx, cz);
            if (chunk == null) continue;
            lying(deck, chunk).filter(l -> open(p, level, l.kind(), l.pos()) && Math.hypot(l.pos().getX() + 0.5 - p.getX(), l.pos().getZ() + 0.5 - p.getZ()) <= range).ifPresent(out::add);
        }
        return out;
    }

    // ---- what each player sees ------------------------------------------------------------------------------------

    /** Until when, in game ticks, a pod or a chime is done for each player, by where it is. */
    private static final ServerScoped<Map<UUID, Map<Long, Long>>> resting = ServerScoped.perPlayer(HashMap::new); // memory-only: pods are grown back after a restart
    /** Whether each player stood in a storm at the last look, and so sees blooms open. */
    private static final ServerScoped<Map<UUID, Boolean>> stormy = ServerScoped.perPlayer(HashMap::new); // memory-only

    /** Whether a small find has something for a player now. */
    static boolean open(ServerPlayer p, ServerLevel level, Kind kind, BlockPos pos) {
        if (kind.lasts) return resting.get().getOrDefault(p.getUUID(), Map.of()).getOrDefault(pos.asLong(), 0L) <= level.getGameTime();
        if (Voyage.Data.get(level.getServer()).smallTaken(p.getUUID(), Planets.dim(level)).contains(ChunkPos.asLong(pos))) return false;
        return kind != Kind.BLOOM || PlanetWeathers.storm(level, pos.getX() + 0.5, pos.getZ() + 0.5) > 0;
    }

    /** Tells a player's client how the small find in a chunk looks to them, if that isn't how it lies there. */
    private static void show(ServerPlayer p, ServerLevel level, LevelChunk chunk, @javax.annotation.Nullable Kind only) {
        SmallFinds.Deck deck = deck(level).orElse(null);
        if (deck == null) return;
        lying(deck, chunk).filter(l -> only == null || l.kind() == only).ifPresent(l -> {
            boolean open = open(p, level, l.kind(), l.pos());
            if (only != null || open != chunk.getBlockState(l.pos()).getValue(OPEN)) show(p, l.pos(), l.kind(), open);
        });
    }

    private static void show(ServerPlayer p, BlockPos pos, Kind kind, boolean open) {
        if (p.connection != null) p.connection.send(new ClientboundBlockUpdatePacket(pos, block(kind).setValue(OPEN, open)));
    }

    /** Shows one again a tick on, after the game has told the client how the block really is. */
    private static void showSoon(ServerPlayer p, BlockPos pos, Kind kind) {
        ServerLevel level = p.serverLevel();
        WorldClock.later(p.server, 1, () -> {
            if (p.serverLevel() == level && level.isLoaded(pos) && is(level.getBlockState(pos), kind)) show(p, pos, kind, open(p, level, kind, pos));
        });
    }

    /** Once a second: what has grown back, and blooms as a storm comes over and goes. */
    static void second(ServerPlayer p) {
        ServerLevel level = p.serverLevel();
        Map<Long, Long> mine = resting.get().get(p.getUUID());
        if (mine != null) mine.entrySet().removeIf(e -> {
            if (e.getValue() > level.getGameTime()) return false;
            BlockPos pos = BlockPos.of(e.getKey());
            if (level.isLoaded(pos) && level.getBlockState(pos).is(Voyage.SMALL_FIND.get())) show(p, pos, level.getBlockState(pos).getValue(LOOK).kind, true);
            return true;
        });
        boolean storm = level instanceof PlanetLevel && PlanetWeathers.storm(level, p.getX(), p.getZ()) > 0;
        Boolean was = stormy.get().put(p.getUUID(), storm);
        SmallFinds.Deck deck = (was != null && was) == storm ? null : deck(level).orElse(null);
        if (deck == null || !deck.kinds().contains(Kind.BLOOM)) return;
        int r = Math.min(10, p.server.getPlayerList().getViewDistance());
        for (int cx = -r; cx <= r; cx++) for (int cz = -r; cz <= r; cz++) {
            LevelChunk chunk = level.getChunkSource().getChunkNow(p.chunkPosition().x + cx, p.chunkPosition().z + cz);
            if (chunk != null) show(p, level, chunk, Kind.BLOOM);
        }
    }

    // ---- taking one -----------------------------------------------------------------------------------------------

    /** Striking one takes what is in it, as using it does; only an empty one breaks. */
    private static void struck(BlockEvent.BreakEvent e) {
        if (!(e.getPlayer() instanceof ServerPlayer p) || p.isCreative() || !e.getState().is(Voyage.SMALL_FIND.get())) return;
        Kind kind = e.getState().getValue(LOOK).kind;
        if (kind != Kind.PUFF && take(p, e.getPos())) e.setCanceled(true);
    }

    /** Gives a player what a small find has for them. False if it has nothing. */
    static boolean take(ServerPlayer p, BlockPos pos) {
        ServerLevel level = p.serverLevel();
        BlockState state = level.getBlockState(pos);
        var here = Planets.entryAt(level);
        SmallFinds.Deck deck = deck(level).orElse(null);
        if (here.isEmpty() || deck == null || !state.is(Voyage.SMALL_FIND.get())) return false;
        Kind kind = state.getValue(LOOK).kind;
        String id = here.get().getKey();
        Planet planet = here.get().getValue();
        showSoon(p, pos, kind);
        if (!open(p, level, kind, pos)) {
            Notify.bar(p, Notify.Tone.NOTE, kind == Kind.BLOOM && !Voyage.Data.get(p.server).smallTaken(p.getUUID(), Planets.dim(level)).contains(ChunkPos.asLong(pos))
                    ? "voyage.small.bloom.shut" : kind.lasts ? "voyage.small." + kind.id() + ".resting" : "voyage.small.taken");
            return false;
        }
        if (kind == Kind.POD && !Planets.ease(p, SmallFinds.POD_FILL)) {
            Notify.bar(p, Notify.Tone.NOTE, "voyage.small.pod.full");
            first(p, id, planet, deck, kind);
            return true; // a strike must not break it either
        }
        if (kind == Kind.PUFF) {
            rest(p, pos, 1);
            throwUp(p, planet);
        } else if (kind == Kind.POD) rest(p, pos, SmallFinds.POD_SECONDS);
        else if (kind == Kind.CHIME) rest(p, pos, SmallFinds.CHIME_SECONDS);
        if (!kind.lasts) {
            int had = Voyage.Data.get(p.server).smallTaken(p.getUUID(), Planets.dim(level)).size();
            // A block set by hand in a chunk whose own was taken has nothing: a chunk gives once.
            if (!Voyage.Data.get(p.server).takeSmall(p.getUUID(), Planets.dim(level), ChunkPos.asLong(pos))) return false;
            int dna = SmallFinds.dna(had);
            if (dna > 0) Progression.giveDna(p, dna, "a small find on " + planet.name());
        }
        effect(p, level, id, planet, deck, kind, pos);
        first(p, id, planet, deck, kind);
        return true;
    }

    private static void rest(ServerPlayer p, BlockPos pos, int seconds) {
        resting.get().computeIfAbsent(p.getUUID(), k -> new HashMap<>()).put(pos.asLong(), p.serverLevel().getGameTime() + seconds * 20L);
    }

    /** The first of a kind on a planet goes in the journal, and so does having seen them all. */
    private static void first(ServerPlayer p, String id, Planet planet, SmallFinds.Deck deck, Kind kind) {
        if (!PlanetLife.first(p, id, planet, SmallFinds.FIRST + kind.id())) return;
        Set<String> firsts = PlanetLife.firsts(p, id);
        Notify.Toast.of("planet_firsts").title("voyage.small." + kind.id()).detail(Notify.text("voyage.small." + kind.id() + ".is")).icon(Voyage.SURVEY_LENS.get()).send(p);
        if (SmallFinds.known(deck, firsts) >= deck.kinds().size() && PlanetLife.first(p, id, planet, SmallFinds.ALL)) Notify.event(p, "voyage", "voyage.small.all", planet.name());
    }

    private static void effect(ServerPlayer p, ServerLevel level, String id, Planet planet, SmallFinds.Deck deck, Kind kind, BlockPos pos) {
        switch (kind) {
            case POD -> {
                Notify.bar(p, Notify.Tone.HINT, "voyage.small.pod.eased");
                puff(level, pos, ParticleTypes.GLOW, 18);
                sound(level, pos, SoundEvents.HONEY_DRINK, 1.2f);
            }
            case BLOOM -> {
                give(p, deck, kind, pos);
                puff(level, pos, ParticleTypes.GLOW, 30);
                sound(level, pos, SoundEvents.AMETHYST_CLUSTER_BREAK, 0.8f);
            }
            case GEODE -> {
                give(p, deck, kind, pos);
                sound(level, pos, SoundEvents.AMETHYST_BLOCK_BREAK, 0.9f);
            }
            case BONES -> {
                Notify.bar(p, Notify.Tone.HINT, planet.life().isNone() ? "voyage.small.bones.dead" : "voyage.small.bones.read");
                sound(level, pos, SoundEvents.BONE_BLOCK_BREAK, 0.8f);
            }
            case MARKER -> {
                point(p, level, id);
                sound(level, pos, SoundEvents.STONE_HIT, 0.6f);
            }
            case CLUTCH -> {
                Progression.giveDna(p, CLUTCH_DNA, "a clutch on " + planet.name());
                Notify.bar(p, Notify.Tone.DANGER, anger(p, level) > 0 ? "voyage.small.clutch.seen" : "voyage.small.clutch.quiet");
                sound(level, pos, SoundEvents.TURTLE_EGG_CRACK, 0.8f);
            }
            case STAR_STONE -> {
                give(p, deck, kind, pos);
                sound(level, pos, SoundEvents.ANCIENT_DEBRIS_BREAK, 1f);
            }
            case PACK -> {
                give(p, deck, kind, pos);
                sound(level, pos, SoundEvents.BUNDLE_DROP_CONTENTS, 1f);
            }
            case PUFF -> {
                puff(level, pos, ParticleTypes.CLOUD, 24);
                sound(level, pos, SoundEvents.PUFFER_FISH_BLOW_UP, 0.8f);
            }
            case CHIME -> {
                PlanetCompass.pulse(p);
                Notify.bar(p, Notify.Tone.HINT, "voyage.small.chime.rings");
                sound(level, pos, SoundEvents.AMETHYST_BLOCK_CHIME, 0.7f);
            }
            case HUSK -> {
                give(p, deck, kind, pos);
                sound(level, pos, SoundEvents.AZALEA_LEAVES_BREAK, 0.9f);
            }
            case TILE -> {
                Notify.news(p, Notify.Tone.NOTE, "voyage.small.tile." + (1 + Math.floorMod(FindRules.shareSeed(deck.seed(), 0, ChunkPos.asLong(pos), new UUID(0, 0)), TILE_LINES)));
                sound(level, pos, SoundEvents.BOOK_PAGE_TURN, 0.7f);
            }
            case MOUND -> {
                give(p, deck, kind, pos);
                sound(level, pos, SoundEvents.ROOTED_DIRT_BREAK, 0.8f);
            }
        }
    }

    /** How many lines there are to read on tiles. */
    public static final int TILE_LINES = 10;
    /** What a clutch pays besides, for the trouble. */
    static final int CLUTCH_DNA = 8;
    /** How far off a herd sees its eggs touched, and how many of it come. */
    private static final int CLUTCH_SIGHT = 32, CLUTCH_COME = 4;

    private static void sound(ServerLevel level, BlockPos pos, SoundEvent s, float pitch) {
        level.playSound(null, pos, s, SoundSource.BLOCKS, 0.9f, pitch);
    }

    private static void puff(ServerLevel level, BlockPos pos, net.minecraft.core.particles.SimpleParticleType what, int n) {
        level.sendParticles(what, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, n, 0.3, 0.3, 0.3, 0.02);
    }

    /** What lies in a kind that holds things. */
    static ResourceKey<LootTable> loot(Kind kind) {
        return ResourceKey.create(Registries.LOOT_TABLE, ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "small_finds/" + kind.id()));
    }

    /** Gives a player their own share of one, the same however often it is asked for. */
    private static void give(ServerPlayer p, SmallFinds.Deck deck, Kind kind, BlockPos pos) {
        LootTable table = p.server.reloadableRegistries().getLootTable(loot(kind));
        LootParams params = new LootParams.Builder(p.serverLevel()).withParameter(LootContextParams.ORIGIN, Vec3.atCenterOf(pos)).withParameter(LootContextParams.THIS_ENTITY, p).create(LootContextParamSets.CHEST);
        net.minecraft.network.chat.MutableComponent names = net.minecraft.network.chat.Component.empty();
        boolean any = false;
        long share = FindRules.shareSeed(deck.seed(), kind.ordinal(), ChunkPos.asLong(pos), p.getUUID());
        List<ItemStack> found = new java.util.ArrayList<>(table.getRandomItems(params, share));
        // A geode holds a piece or two of the planet's own mineral besides.
        if (kind == Kind.GEODE) Minerals.of(p.serverLevel()).ifPresent(m -> found.addFirst(new ItemStack(Minerals.set(m).piece().get(), 1 + (int) (share & 1))));
        for (ItemStack s : found) {
            if (any) names.append(", ");
            names.append(s.getCount() > 1 ? s.getCount() + " " : "").append(s.getHoverName());
            any = true;
            ItemStack give = s.copy();
            if (!p.getInventory().add(give)) p.drop(give, false);
        }
        if (any) Notify.bar(p, Notify.Tone.HINT, "voyage.small.got", names);
    }

    /** A marker stone tells of the nearest find a player hasn't been to or been told of: it is on their compass from then on. */
    static void point(ServerPlayer p, ServerLevel level, String id) {
        List<Site> sites = level instanceof PlanetLevel made ? made.recipe().sites() : List.of();
        Set<String> firsts = new java.util.HashSet<>(PlanetLife.firsts(p, id));
        for (int i = 0; i < sites.size(); i++) if (firsts.contains(PlanetCompass.TOLD + i)) firsts.add(SurveyRules.SITE + i);
        int next = SurveyRules.nextSite(sites, firsts, p.getX(), p.getZ());
        if (next < 0) {
            Notify.bar(p, Notify.Tone.NOTE, "voyage.small.marker.none");
            return;
        }
        Voyage.Data.get(p.server).addFirst(p.getUUID(), id, PlanetCompass.TOLD + next);
        Site s = sites.get(next);
        double dx = s.x() + 0.5 - p.getX(), dz = s.z() + 0.5 - p.getZ();
        Notify.bar(p, Notify.Tone.HINT, "voyage.small.marker.points", Notify.text("voyage.life.site." + s.kind().id()), (int) Math.round(Math.hypot(dx, dz)),
                Notify.text("voyage.life.compass." + SurveyRules.compass(dx, dz)));
        p.serverLevel().playSound(null, p.blockPosition(), PrimordiaSounds.REWARD_CHIME.get(), SoundSource.PLAYERS, 0.4f, 1.1f);
    }

    /** The nearest grown plant eaters of a herd that see it turn on whoever touched their eggs. How many. */
    private static int anger(ServerPlayer p, ServerLevel level) {
        if (p.isCreative()) return 0;
        List<CreatureEntity> herd = level.getEntitiesOfClass(CreatureEntity.class, p.getBoundingBox().inflate(CLUTCH_SIGHT),
                c -> HerdLives.inHerd(c) && !c.isTame() && !c.isBaby() && !c.isDowned() && c.diet() == Diet.HERBIVORE && c.canAttack(p));
        herd.sort(java.util.Comparator.comparingDouble(c -> c.distanceToSqr(p)));
        List<CreatureEntity> come = herd.subList(0, Math.min(CLUTCH_COME, herd.size()));
        for (CreatureEntity c : come) {
            c.provoke(p);
            c.setTarget(p);
        }
        return come.size();
    }

    /** About eight blocks up at home's weight and higher where a body weighs less, and down softly. */
    /** How hard a dead world's puffcap throws a body forward, in blocks a tick. */
    private static final double LEAP = 1.1;

    private static void throwUp(ServerPlayer p, Planet planet) {
        // Where nothing lives they grow fat, and throw a body the way it looks: a leap of forty blocks or so on a light world.
        double on = planet.life().isNone() ? LEAP : 0, yaw = Math.toRadians(p.getYRot());
        Vec3 v = p.getDeltaMovement();
        p.setDeltaMovement(v.x * 1.5 - Math.sin(yaw) * on, 1.25 * Math.sqrt(Math.min(1.5, planet.gravity())), v.z * 1.5 + Math.cos(yaw) * on);
        p.hurtMarked = true;
        p.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, 120, 0, false, false, true));
    }

    // ---- for tests --------------------------------------------------------------------------------------------

    public static Optional<Lying> forTestsLying(ServerLevel level, int chunkX, int chunkZ) {
        return deck(level).flatMap(d -> lying(d, level.getChunk(chunkX, chunkZ)));
    }

    public static boolean forTestsTake(ServerPlayer p, BlockPos pos) {
        return take(p, pos);
    }

    public static boolean forTestsOpen(ServerPlayer p, Kind kind, BlockPos pos) {
        return open(p, p.serverLevel(), kind, pos);
    }

    public static void forTestsForget(net.minecraft.server.MinecraftServer server, UUID player) {
        Voyage.Data d = Voyage.Data.get(server);
        d.smallTaken.remove(player);
        d.setDirty();
        resting.get().remove(player);
    }
}
