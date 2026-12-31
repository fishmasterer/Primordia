package dev.primordia.neoforge.civ;

import dev.primordia.neoforge.util.Notify;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.primordia.core.civ.SkyfallRules;
import dev.primordia.core.civ.Town;
import dev.primordia.core.claim.Claimant;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.claim.Claims;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.stage.Transitions;
import io.netty.buffer.ByteBuf;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Skyfall (unity-spire-design.md, decisions 6 and 7). Once a town's last banner is raised, a star falls at the next
 * nightfall near its Unity Spire, while a member is near. It leaves a shallow crater with the Star Core, which gives
 * each member who uses it a Star Core item bound to the town. The core can't be broken, so it is never lost.
 */
public final class Skyfall {
    private Skyfall() {}

    static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(Primordia.MODID);
    static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(Primordia.MODID);
    static final DeferredRegister.DataComponents COMPONENTS = DeferredRegister.createDataComponents(Registries.DATA_COMPONENT_TYPE, Primordia.MODID);

    /** The town a Star Core item belongs to, and its name for the tooltip. */
    public record Bound(UUID town, String name) {
        public static final Codec<Bound> CODEC = RecordCodecBuilder.create(i -> i.group(
                UUIDUtil.CODEC.fieldOf("town").forGetter(Bound::town),
                Codec.STRING.fieldOf("name").forGetter(Bound::name)
        ).apply(i, Bound::new));
        public static final StreamCodec<ByteBuf, Bound> STREAM_CODEC = StreamCodec.composite(
                UUIDUtil.STREAM_CODEC, Bound::town, ByteBufCodecs.STRING_UTF8, Bound::name, Bound::new);
    }

    public static final DeferredHolder<DataComponentType<?>, DataComponentType<Bound>> BOUND =
            COMPONENTS.registerComponentType("star_core", b -> b.persistent(Bound.CODEC).networkSynchronized(Bound.STREAM_CODEC));

    public static final DeferredBlock<StarCoreBlock> STAR_CORE = BLOCKS.register("star_core",
            () -> new StarCoreBlock(BlockBehaviour.Properties.of().mapColor(MapColor.GOLD).strength(-1f, 3600000f)
                    .sound(SoundType.AMETHYST).lightLevel(s -> 15).noLootTable()));
    public static final DeferredItem<Item> STAR_CORE_ITEM = ITEMS.register("star_core",
            () -> new StarCoreItem(new Item.Properties().stacksTo(1).fireResistant().rarity(Rarity.EPIC)));

    /** The advancement for taking a Star Core. */
    public static final String TAKEN = "stages/star_core";

    public static void register(IEventBus modBus) {
        BLOCKS.register(modBus);
        ITEMS.register(modBus);
        COMPONENTS.register(modBus);
        WorldClock.every(20, Skyfall::tick);
        WorldClock.every(1, Skyfall::tickFalls);
        NeoForge.EVENT_BUS.addListener((ServerStoppingEvent e) -> stopping());
    }

    // ---- saved state --------------------------------------------------------------------------------------------

    public static final class Data extends SavedData {
        public static final Factory<Data> FACTORY = new Factory<>(Data::new, Data::load, null);
        /** Towns whose star hasn't fallen yet, and the game time it may fall from. */
        final Map<UUID, Long> pending = new HashMap<>();
        /** Where each town's Star Core lies. */
        final Map<UUID, Spire.Stone> cores = new HashMap<>();

        public static Data get(MinecraftServer server) {
            return server.overworld().getDataStorage().computeIfAbsent(FACTORY, "primordia_skyfall");
        }

        public boolean pending(UUID town) {
            return pending.containsKey(town);
        }

        public Optional<Spire.Stone> core(UUID town) {
            return Optional.ofNullable(cores.get(town));
        }

        Optional<UUID> townOfCore(String dim, BlockPos pos) {
            for (var e : cores.entrySet()) if (e.getValue().dim().equals(dim) && e.getValue().pos().equals(pos)) return Optional.of(e.getKey());
            return Optional.empty();
        }

        public void forget(UUID town) {
            if (pending.remove(town) != null | cores.remove(town) != null) setDirty();
        }

        @Override
        public CompoundTag save(CompoundTag tag, HolderLookup.Provider reg) {
            CompoundTag p = new CompoundTag();
            pending.forEach((town, t) -> p.putLong(town.toString(), t));
            tag.put("Pending", p);
            CompoundTag c = new CompoundTag();
            cores.forEach((town, s) -> {
                CompoundTag e = new CompoundTag();
                e.putString("Dim", s.dim());
                e.putLong("Pos", s.pos().asLong());
                c.put(town.toString(), e);
            });
            tag.put("Cores", c);
            return dev.primordia.neoforge.save.Versioned.stamp(tag, dev.primordia.neoforge.save.SaveFormats.SKYFALL);
        }

        static Data load(CompoundTag saved, HolderLookup.Provider reg) {
            CompoundTag tag = dev.primordia.neoforge.save.Versioned.upgrade(saved, dev.primordia.neoforge.save.SaveFormats.SKYFALL);
            Data d = new Data();
            CompoundTag p = tag.getCompound("Pending");
            for (String k : p.getAllKeys()) d.pending.put(UUID.fromString(k), p.getLong(k));
            CompoundTag c = tag.getCompound("Cores");
            for (String k : c.getAllKeys()) {
                CompoundTag e = c.getCompound(k);
                d.cores.put(UUID.fromString(k), new Spire.Stone(e.getString("Dim"), BlockPos.of(e.getLong("Pos"))));
            }
            return d;
        }
    }

    /** Called when the last banner is raised: the star will fall at the next nightfall. */
    static void raised(MinecraftServer server, UUID town, long gameTime) {
        Data d = Data.get(server);
        if (d.cores.containsKey(town)) return;
        d.pending.put(town, gameTime + SkyfallRules.DELAY_TICKS);
        d.setDirty();
    }

    // ---- the fall -----------------------------------------------------------------------------------------------

    /** A star on its way down: where it lands, and the ticks left. */
    record Fall(UUID town, ServerLevel level, BlockPos site, Vec3 from, int[] left) {}

    static final dev.primordia.neoforge.util.ServerScoped<List<Fall>> falling = dev.primordia.neoforge.util.ServerScoped.of(() -> new ArrayList<>()); // memory-only: a fall lasts under a minute; the star stays pending (saved) until it lands, so after a restart it falls again

    /** What the star falls by: the Spire, or the Hall of a town that ended the stage without one ({@link Union}). */
    private static Optional<Spire.Stone> anchor(MinecraftServer server, UUID town) {
        return Spire.Data.get(server).stone(town).or(() -> TownSavedData.get(server).get(town)
                .map(t -> new Spire.Stone(t.hall().dim(), new BlockPos(t.hall().x(), t.hall().y(), t.hall().z()))));
    }

    /** How far off the star is seen, and the light over its core. */
    private static final double SEEN = 512, SHINES = 200;

    /** A thin line of light stands over a core for each member who has not taken it yet. */
    private static void shine(MinecraftServer server, Data d) {
        d.cores.forEach((town, at) -> TownSavedData.get(server).get(town).ifPresent(t -> {
            for (UUID id : RivalCities.members(server, t)) {
                ServerPlayer m = server.getPlayerList().getPlayer(id);
                if (m == null || !m.level().dimension().location().toString().equals(at.dim()) || !m.blockPosition().closerThan(at.pos(), SHINES) || Transitions.has(m, TAKEN)) continue;
                m.serverLevel().sendParticles(m, ParticleTypes.SOUL_FIRE_FLAME, true, at.pos().getX() + 0.5, at.pos().getY() + 24, at.pos().getZ() + 0.5, 40, 0.05, 11, 0.05, 0);
            }
        }));
    }

    static void tick(MinecraftServer server) {
        Data d = Data.get(server);
        shine(server, d);
        for (var e : new ArrayList<>(d.pending.entrySet())) {
            UUID town = e.getKey();
            if (falling.get().stream().anyMatch(f -> f.town().equals(town))) continue;
            Optional<Town> t = TownSavedData.get(server).get(town);
            Optional<Spire.Stone> stone = anchor(server, town);
            if (t.isEmpty() || stone.isEmpty()) continue;
            ServerLevel level = server.getLevel(ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse(stone.get().dim())));
            if (level == null) continue;
            BlockPos at = stone.get().pos();
            boolean near = false;
            for (UUID id : RivalCities.members(server, t.get())) {
                ServerPlayer m = server.getPlayerList().getPlayer(id);
                if (m != null && m.level() == level && m.blockPosition().closerThan(at, SkyfallRules.NEAR)) near = true;
            }
            if (!SkyfallRules.falls(SkyfallRules.night(level.getDayTime()), near, level.getGameTime(), e.getValue())) continue;
            site(level, t.get(), at, level.getRandom()).ifPresent(site -> start(level, town, site));
        }
    }

    static void start(ServerLevel level, UUID town, BlockPos site) {
        RandomSource r = level.getRandom();
        double a = r.nextDouble() * Math.PI * 2;
        Vec3 from = new Vec3(site.getX() + Math.cos(a) * 120, Math.min(level.getMaxBuildHeight(), site.getY() + 160), site.getZ() + Math.sin(a) * 120);
        falling.get().add(new Fall(town, level, site, from, new int[]{SkyfallRules.WAIT_TICKS + SkyfallRules.CROSS_TICKS + SkyfallRules.FALL_TICKS}));
        tell(level, town, site, SkyfallRules.WAIT_TICKS);
    }

    /** Everyone near sees the lamps burn low for so many ticks, and then the star. */
    private static void tell(ServerLevel level, UUID town, BlockPos site, int in) {
        dev.primordia.neoforge.network.FallingStarPayload m = new dev.primordia.neoforge.network.FallingStarPayload(anchor(level.getServer(), town).map(Spire.Stone::pos).orElse(site.north()), site, in);
        for (ServerPlayer p : level.players()) if (p.blockPosition().closerThan(site, SEEN)) dev.primordia.neoforge.network.Net.send(p, m);
    }

    /** A few of the town at a time come out round the Spire, or the Hall, and look up. */
    private static void comeOut(Fall f) {
        MinecraftServer server = f.level().getServer();
        RandomSource r = f.level().getRandom();
        Optional<BlockPos> hall = TownSavedData.get(server).get(f.town()).map(t -> new BlockPos(t.hall().x(), t.hall().y(), t.hall().z()));
        (r.nextBoolean() ? hall : anchor(server, f.town()).map(Spire.Stone::pos)).ifPresent(s -> {
            double a = r.nextDouble() * Math.PI * 2, far = 6 + r.nextInt(8);
            TownScenes.play(server, f.town(), "primordia:stargazers", s.offset((int) Math.round(Math.cos(a) * far), 0, (int) Math.round(Math.sin(a) * far)));
        });
    }

    private static void crosses(ServerLevel level, UUID town, BlockPos site) {
        tell(level, town, site, 0); // again, for whoever came since
        level.playSound(null, site, dev.primordia.neoforge.sound.PrimordiaSounds.SKYFALL_STREAK.get(), SoundSource.AMBIENT, 6f, 0.5f);
    }

    static void tickFalls(MinecraftServer server) {
        for (Fall f : new ArrayList<>(falling.get())) {
            int left = --f.left()[0];
            int waits = left - SkyfallRules.CROSS_TICKS - SkyfallRules.FALL_TICKS;
            if (waits > 0 && waits % SkyfallRules.GROUP_TICKS == 0) comeOut(f);
            if (waits == 0) crosses(f.level(), f.town(), f.site());
            if (left >= SkyfallRules.FALL_TICKS) continue; // still up in the sky, where each player's game draws it
            double k = 1 - left / (double) SkyfallRules.FALL_TICKS;
            Vec3 to = Vec3.atCenterOf(f.site());
            Vec3 at = f.from().lerp(to, k);
            for (ServerPlayer p : f.level().players())
                f.level().sendParticles(p, ParticleTypes.END_ROD, true, at.x, at.y, at.z, 6, 0.6, 0.6, 0.6, 0.02);
            for (ServerPlayer p : f.level().players())
                f.level().sendParticles(p, ParticleTypes.FIREWORK, true, at.x, at.y, at.z, 4, 0.3, 0.3, 0.3, 0.05);
            if (left > 0) continue;
            falling.get().remove(f);
            land(f.level(), f.town(), f.site());
        }
    }

    /** Where the star lands: open ground 48 to 96 blocks out, or failing that the edge of the town's own city. */
    static Optional<BlockPos> site(ServerLevel level, Town t, BlockPos spire, RandomSource r) {
        Claimant own = new Claimant(Claimant.SETTLEMENT, t.id());
        for (int pass = 0; pass < 2; pass++) {
            int min = pass == 0 ? SkyfallRules.MIN : SkyfallRules.FALLBACK_MIN, max = pass == 0 ? SkyfallRules.MAX : SkyfallRules.FALLBACK_MAX;
            for (int i = 0; i < 32; i++) {
                double a = r.nextDouble() * Math.PI * 2, d = min + r.nextDouble() * (max - min);
                int x = spire.getX() + (int) Math.round(Math.cos(a) * d), z = spire.getZ() + (int) Math.round(Math.sin(a) * d);
                Optional<BlockPos> ground = open(level, x, z, own, pass == 1);
                if (ground.isPresent()) return ground;
            }
        }
        return Optional.empty();
    }

    /** The ground at a spot if the whole crater is loaded, dry and natural, and on nobody's land (or the town's own). */
    static Optional<BlockPos> open(ServerLevel level, int x, int z, Claimant own, boolean ownLand) {
        int r = SkyfallRules.RADIUS;
        if (!level.hasChunksAt(x - r, z - r, x + r, z + r)) return Optional.empty();
        for (int dx = -r; dx <= r; dx += r) for (int dz = -r; dz <= r; dz += r) {
            BlockPos c = new BlockPos(x + dx, 0, z + dz);
            Optional<Claimant> owner = Claims.ownerAt(level.getServer(), level.dimension(), c);
            if (owner.isPresent() && !(ownLand && owner.get().equals(own))) return Optional.empty();
            BlockPos top = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, c).below();
            if (!ground(level, top)) return Optional.empty();
        }
        return Optional.of(level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, new BlockPos(x, 0, z)).below());
    }

    /** Natural ground a crater may dig: dirt, sand, stone, gravel, snow, clay, with nothing kept in it. */
    static boolean ground(Level level, BlockPos pos) {
        BlockState s = level.getBlockState(pos);
        if (!s.getFluidState().isEmpty() || level.getBlockEntity(pos) != null) return false;
        return s.is(BlockTags.DIRT) || s.is(BlockTags.SAND) || s.is(BlockTags.BASE_STONE_OVERWORLD) || s.is(Blocks.GRAVEL)
                || s.is(Blocks.SNOW_BLOCK) || s.is(Blocks.CLAY) || s.is(Blocks.DIRT_PATH) || s.is(Blocks.FARMLAND);
    }

    /** Plants and snow lying on the ground. */
    static boolean cover(Level level, BlockPos pos) {
        BlockState s = level.getBlockState(pos);
        if (!s.getFluidState().isEmpty() || level.getBlockEntity(pos) != null) return false;
        return s.is(BlockTags.REPLACEABLE) || s.is(BlockTags.FLOWERS) || s.is(BlockTags.SAPLINGS) || s.is(Blocks.SNOW);
    }

    /** The star lands: a shallow bowl lined with basalt and blackstone, the Star Core at its centre. Returns the core. */
    static BlockPos land(ServerLevel level, UUID town, BlockPos centre) {
        MinecraftServer server = level.getServer();
        int r = SkyfallRules.RADIUS, gy = centre.getY();
        for (int dx = -r; dx <= r; dx++) for (int dz = -r; dz <= r; dz++) {
            int k = SkyfallRules.depth(dx, dz);
            if (k < 0) continue;
            boolean dug = true;
            for (int y = gy + 4; y > gy - k; y--) {
                BlockPos p = new BlockPos(centre.getX() + dx, y, centre.getZ() + dz);
                if (level.getBlockState(p).isAir()) continue;
                if (!cover(level, p) && !ground(level, p)) { dug = false; break; }
                level.setBlock(p, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
            }
            BlockPos floor = new BlockPos(centre.getX() + dx, gy - k, centre.getZ() + dz);
            if (dug && ground(level, floor))
                level.setBlock(floor, ((dx * 7 + dz * 13) & 3) == 0 ? Blocks.BLACKSTONE.defaultBlockState() : Blocks.SMOOTH_BASALT.defaultBlockState(), Block.UPDATE_ALL);
        }
        BlockPos core = new BlockPos(centre.getX(), gy - SkyfallRules.DEPTH + 1, centre.getZ());
        level.setBlock(core, STAR_CORE.get().defaultBlockState(), Block.UPDATE_ALL);

        Data d = Data.get(server);
        d.pending.remove(town);
        d.cores.put(town, new Spire.Stone(level.dimension().location().toString(), core));
        d.setDirty();

        level.sendParticles(ParticleTypes.EXPLOSION_EMITTER, core.getX() + 0.5, core.getY() + 1, core.getZ() + 0.5, 1, 0, 0, 0, 0);
        level.sendParticles(ParticleTypes.END_ROD, core.getX() + 0.5, core.getY() + 1, core.getZ() + 0.5, 80, 2, 1, 2, 0.15);
        level.playSound(null, core, dev.primordia.neoforge.sound.PrimordiaSounds.SKYFALL_IMPACT.get(), SoundSource.AMBIENT, 4f, 0.6f);
        level.playSound(null, core, dev.primordia.neoforge.sound.PrimordiaSounds.SKYFALL_GLOW.get(), SoundSource.BLOCKS, 2f, 0.8f);
        Vec3 c = Vec3.atCenterOf(core);
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(core).inflate(SkyfallRules.SHOCK)))
            if (!(e instanceof Player)) e.knockback(1.0, c.x - e.getX(), c.z - e.getZ());

        Optional<Town> t = TownSavedData.get(server).get(town);
        List<UUID> members = t.map(x -> RivalCities.members(server, x)).orElse(List.of());
        Optional<Spire.Stone> spire = anchor(server, town);
        for (ServerPlayer p : level.players()) {
            if (members.contains(p.getUUID())) {
                String where = spire.map(s -> (int) Math.hypot(core.getX() - s.pos().getX(), core.getZ() - s.pos().getZ()) + " blocks "
                        + Spire.compass(core.getX() - s.pos().getX(), core.getZ() - s.pos().getZ()) + (Spire.Data.get(server).stone(town).isPresent() ? " of the Spire" : " of your Town Hall")).orElse("near your city");
                Notify.event(p, "town", "civ.skyfall.star_has_fallen_core", where);
            } else {
                Notify.news(p, Notify.Tone.NOTE, "civ.skyfall.star_falls_in_distance");
            }
        }
        return core;
    }

    /** Where the town's star fell, for the Spire Stone. */
    static Optional<String> fellLine(MinecraftServer server, UUID town, BlockPos from) {
        Data d = Data.get(server);
        if (d.pending(town)) return Optional.of("The star will fall at nightfall, while one of you is in town.");
        return d.core(town).map(s -> "The star fell " + (int) Math.hypot(s.pos().getX() - from.getX(), s.pos().getZ() - from.getZ()) + " blocks "
                + Spire.compass(s.pos().getX() - from.getX(), s.pos().getZ() - from.getZ()) + ". Its core waits in the crater.");
    }

    // ---- the core -----------------------------------------------------------------------------------------------

    static void used(ServerPlayer p, BlockPos pos) {
        MinecraftServer server = p.server;
        Optional<UUID> town = Data.get(server).townOfCore(p.level().dimension().location().toString(), pos);
        Optional<Town> t = town.flatMap(id -> TownSavedData.get(server).get(id));
        if (t.isEmpty()) {
            Notify.bar(p, Notify.Tone.NOTE, "civ.skyfall.star_light_cold_no");
            return;
        }
        if (!RivalCities.members(server, t.get()).contains(p.getUUID())) {
            Notify.bar(p, Notify.Tone.NOTE, "civ.skyfall.this_star_fell_for", t.get().name());
            return;
        }
        if (carries(p, t.get().id())) {
            Notify.bar(p, Notify.Tone.NOTE, "civ.skyfall.already_carry_star_core");
            return;
        }
        ItemStack core = new ItemStack(STAR_CORE_ITEM.get());
        core.set(BOUND.get(), new Bound(t.get().id(), t.get().name()));
        if (!p.getInventory().add(core)) p.drop(core, false);
        p.level().playSound(null, pos, dev.primordia.neoforge.sound.PrimordiaSounds.SKYFALL_SHARD.get(), SoundSource.BLOCKS, 1.5f, 1f);
        Notify.toast(p, "civ.toast.star_core", Notify.text("civ.skyfall.take_star_core_launch"));
        Transitions.award(p, TAKEN);
        dev.primordia.neoforge.voyage.Voyage.starCoreTaken(p);
    }

    /**
     * The goal line after the last banner, until the player has taken their Star Core: wait for the star while it is
     * still to fall, then go to the crater. Empty before the banner, or once the core is taken.
     */
    public static Optional<dev.primordia.core.progress.CreatureGoals.Goal> goal(ServerPlayer p, UUID town) {
        if (!Spire.raised(p.server, town) || Transitions.has(p, TAKEN)) return Optional.empty();
        if (Data.get(p.server).pending(town))
            return Optional.of(new dev.primordia.core.progress.CreatureGoals.Goal("Watch the sky near the Unity Spire at nightfall", 0, 1));
        if (Data.get(p.server).core(town).isPresent())
            return Optional.of(new dev.primordia.core.progress.CreatureGoals.Goal("Take the Star Core from the crater", 0, 1));
        return Optional.empty();
    }

    static boolean carries(ServerPlayer p, UUID town) {
        for (ItemStack s : p.getInventory().items) {
            Bound b = s.get(BOUND.get());
            if (s.is(STAR_CORE_ITEM.get()) && b != null && b.town().equals(town)) return true;
        }
        return false;
    }

    /** The Star Core block in the crater: unbreakable, it gives each member a core. */
    public static class StarCoreBlock extends Block {
        public static final MapCodec<StarCoreBlock> CODEC = simpleCodec(StarCoreBlock::new);

        public StarCoreBlock(Properties props) {
            super(props);
        }

        @Override
        protected MapCodec<? extends Block> codec() {
            return CODEC;
        }

        @Override
        protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
            if (player instanceof ServerPlayer p) used(p, pos);
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
    }

    /** The Star Core item: bound to a town, and kept for the Launch Pad. */
    public static class StarCoreItem extends Item {
        public StarCoreItem(Properties props) {
            super(props);
        }

        @Override
        public void appendHoverText(ItemStack stack, TooltipContext ctx, List<Component> lines, TooltipFlag flag) {
            Bound b = stack.get(BOUND.get());
            if (b != null) lines.add(Component.translatable("item.primordia.star_core.bound", b.name()).withStyle(ChatFormatting.GOLD));
            lines.add(Component.translatable("item.primordia.star_core.tip").withStyle(ChatFormatting.GRAY));
        }

        @Override
        public boolean isFoil(ItemStack stack) {
            return true;
        }
    }

    // ---- tests --------------------------------------------------------------------------------------------------

    /** The world is closing: a star still on its way down stays pending (saved) and falls again another night. */
    public static void stopping() {
        falling.get().clear();
    }

    /** For tests: the last banner was raised, and the star starts to fall on {@code site}. */
    public static void forTestsStart(ServerLevel level, UUID town, BlockPos site) {
        raised(level.getServer(), town, level.getGameTime());
        start(level, town, site);
    }

    /** For tests: so many ticks of every star that comes, at once. */
    public static void forTestsPass(MinecraftServer server, int ticks) {
        for (int i = 0; i < ticks; i++) tickFalls(server);
    }

    /** For tests: whether a town's star is on its way down now. */
    public static boolean forTestsFalling(UUID town) {
        return falling.get().stream().anyMatch(f -> f.town().equals(town));
    }

    public static BlockPos forTestsLand(ServerLevel level, UUID town, BlockPos centre) {
        return land(level, town, centre);
    }

    public static void forTestsUse(ServerPlayer p, BlockPos pos) {
        used(p, pos);
    }

    public static Optional<BlockPos> forTestsSite(ServerLevel level, Town t, BlockPos spire) {
        return site(level, t, spire, level.getRandom());
    }
}
