package dev.primordia.neoforge.civ.war;

import dev.primordia.core.civ.CityBuilder;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.war.AssaultRules;
import dev.primordia.core.civ.war.LadderLean;
import dev.primordia.core.civ.war.SiegeRules;
import dev.primordia.core.civ.war.SiegeTuning;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.civ.rival.RivalCityData;
import dev.primordia.neoforge.civ.rival.RivalCityWorld;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredItem;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import javax.annotation.Nullable;

/**
 * Siege ladders: a camp makes them, a besieger carries one to a plain stretch of a city's wall and raises it there
 * during an assault. It is swung up from the ground and leans on the wall's edge ({@link LadderLean}). A guard on the wall by its top pushes it
 * off unless somebody stops them: it tips over with whoever is on it, and lies there until somebody raises it again. What is seen is a
 * {@link SiegeLadderEntity}. What one climbs are blocks along it, put only where there was air. Each ladder that stands is kept with its siege
 * and taken down when the assault or the siege ends, and before the world is saved for closing.
 */
public final class SiegeLadders {
    private SiegeLadders() {}

    public static final DeferredBlock<SiegeLadderBlock> BLOCK = Sieges.BLOCKS.register("siege_ladder",
            () -> new SiegeLadderBlock(BlockBehaviour.Properties.of().mapColor(MapColor.WOOD).strength(-1f, 3_600_000f).sound(SoundType.LADDER)
                    .noOcclusion().noLootTable().pushReaction(PushReaction.BLOCK)));
    public static final DeferredItem<LadderItem> ITEM = Sieges.ITEMS.register("siege_ladder", () -> new LadderItem(new Item.Properties().stacksTo(4)));

    /** Runs the class's registrations with {@link Sieges}' own. */
    static void register() {
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.tick.ServerTickEvent.Post e) -> move(e.getServer()));
    }

    /** Where a ladder is on its way: only one that stands is a way in, and kept with its siege. */
    enum Phase { RISES, STANDS, FALLS, LIES }

    /** One ladder: where its foot is, how many rungs it has with the one over the wall's edge, how far its foot is from the block against the wall, which way it looks from the wall, and how far a guard has got with pushing it. */
    static final class Ladder {
        final BlockPos foot;
        final int height, lean;
        final Direction facing;
        int push;
        /** The guard sent to its top (memory-only). */
        UUID guard;
        /** What it does now and for how many ticks, its pitch and how fast it falls, and what is seen of it (memory-only). */
        Phase phase = Phase.STANDS;
        int ticks;
        double pitch, speed;
        @Nullable
        SiegeLadderEntity seen;

        Ladder(BlockPos foot, int height, int lean, Direction facing) {
            this.foot = foot.immutable();
            this.height = height;
            this.lean = lean;
            this.facing = facing;
            pitch = against();
        }

        int rise() {
            return Math.max(1, height - 1);
        }

        double against() {
            return LadderLean.against(rise(), lean);
        }

        /** Its blocks: the rungs, and the air before each of them. */
        Map<BlockPos, BlockState> blocks() {
            Map<BlockPos, BlockState> out = new LinkedHashMap<>();
            BlockState rung = BLOCK.get().defaultBlockState().setValue(SiegeLadderBlock.FACING, facing), before = rung.setValue(SiegeLadderBlock.BEFORE, true);
            Direction in = facing.getOpposite();
            for (LadderLean.Rung r : LadderLean.rungs(rise(), lean)) {
                BlockPos at = foot.above(r.up()).relative(in, r.in());
                out.put(at, rung.setValue(SiegeLadderBlock.DEPTH, r.depth()));
                out.put(at.relative(facing), before);
            }
            out.put(foot.above(rise()).relative(in, lean), before);
            return out;
        }

        boolean has(BlockPos at) {
            return at.getY() >= foot.getY() && at.getY() < foot.getY() + height && blocks().containsKey(at);
        }

        /** Where somebody stands who has climbed it: on the wall, a step in from its top rung. */
        Vec3 top() {
            return Vec3.atBottomCenterOf(foot.above(height - 1).relative(facing.getOpposite(), lean + 1));
        }

        /** Where the ground inside the wall is looked for, behind it. */
        Vec3 inside() {
            return Vec3.atBottomCenterOf(foot.relative(facing.getOpposite(), lean + Ways.INSIDE));
        }

        /** Where somebody is who is so far up it, however it stands just now. */
        Vec3 on(double up) {
            double[] at = LadderLean.on(up, rise(), lean, pitch);
            return Vec3.atBottomCenterOf(foot).add(Vec3.atLowerCornerOf(facing.getNormal()).scale(at[0])).add(0, at[1], 0);
        }
    }

    /** Those of each besieged city that don't stand: going up, falling, or on the ground. */
    private static final dev.primordia.neoforge.util.ServerScoped<Map<UUID, List<Ladder>>> LOOSE = dev.primordia.neoforge.util.ServerScoped.of(java.util.HashMap::new); // memory-only: laid down as items before the world closes

    static List<Ladder> loose(UUID city) {
        return LOOSE.get().getOrDefault(city, List.of());
    }

    // ---- saved with the siege --------------------------------------------------------------------------------------

    static ListTag save(List<Ladder> ladders) {
        ListTag l = new ListTag();
        for (Ladder x : ladders) {
            CompoundTag t = new CompoundTag();
            t.put("Foot", NbtUtils.writeBlockPos(x.foot));
            t.putInt("Height", x.height);
            t.putInt("Lean", x.lean);
            t.putInt("Facing", x.facing.get2DDataValue());
            t.putInt("Push", x.push);
            l.add(t);
        }
        return l;
    }

    static List<Ladder> load(ListTag l) {
        List<Ladder> out = new ArrayList<>();
        for (Tag x : l) {
            CompoundTag t = (CompoundTag) x;
            NbtUtils.readBlockPos(t, "Foot").ifPresent(foot -> {
                Ladder made = new Ladder(foot, Math.max(1, Math.min(AssaultRules.LADDER_MOST + 1, t.getInt("Height"))), Math.max(0, Math.min(LadderLean.LEAN_MOST, t.getInt("Lean"))), Direction.from2DDataValue(t.getInt("Facing")));
                made.push = t.getInt("Push");
                out.add(made);
            });
        }
        return out;
    }

    // ---- raising one -----------------------------------------------------------------------------------------------

    /** The ladder in hand: use it on a city's wall during your town's assault. */
    public static final class LadderItem extends Item implements dev.primordia.neoforge.claim.ClaimExempt { // raise() asks whose assault it is
        LadderItem(Properties props) {
            super(props);
        }

        @Override
        public InteractionResult useOn(UseOnContext ctx) {
            if (ctx.getPlayer() instanceof ServerPlayer p) {
                Optional<MutableComponent> no = raise(p, ctx.getClickedPos(), ctx.getClickedFace());
                if (no.isPresent()) {
                    Notify.bar(p, no.get().withStyle(ChatFormatting.RED));
                    return InteractionResult.FAIL;
                }
                ctx.getItemInHand().consume(1, p);
            }
            return InteractionResult.sidedSuccess(ctx.getLevel().isClientSide);
        }

        @Override
        public void appendHoverText(ItemStack stack, TooltipContext ctx, List<Component> lines, TooltipFlag flag) {
            lines.add(Component.translatable("item.primordia.siege_ladder.tip").withStyle(ChatFormatting.GRAY));
        }
    }

    /** Raises a ladder where a player points. Returns why not, if it can't stand there. */
    static Optional<MutableComponent> raise(ServerPlayer p, BlockPos clicked, Direction face) {
        ServerLevel level = p.serverLevel();
        MinecraftServer server = p.server;
        Town t = RivalCities.townOf(server, p.getUUID()).orElse(null);
        Sieges.Siege s = t == null ? null : Sieges.Data.get(server).all().stream().filter(x -> x.town.equals(t.id()) && x.fighting() && Storm.on(server, x) && Sieges.ground(server, x, p))
                .findFirst().orElse(null);
        RivalCity c = s == null ? null : RivalCityData.get(server).get(s.city).orElse(null);
        if (c == null) return Optional.of(Notify.text("civ.siege_ladder.in_an_assault"));
        Sieges.Geo g = Sieges.Geo.of(server, c);
        if (!g.walled()) return Optional.of(Notify.text("civ.siege_ladder.not_the_wall"));
        boolean stone = CityBuilder.stoneWall(RivalCityWorld.kit(level, c), g.size());
        Fit fit = fit(level, g, stone, clicked.relative(face));
        if (fit.ladder() == null) {
            MutableComponent why = Notify.text(fit.no());
            return Optional.of(where(p, g, stone).map(n -> why.append(" ").append(n)).orElse(why));
        }
        raise(level, s, fit.ladder());
        Notify.bar(p, Notify.Tone.NEWS, "civ.siege_ladder.raised");
        return Optional.empty();
    }

    /** Starts to swing one up. */
    static void raise(ServerLevel level, Sieges.Siege s, Ladder l) {
        List<Ladder> loose = LOOSE.get().computeIfAbsent(s.city, k -> new ArrayList<>());
        if (!loose.contains(l)) loose.add(l);
        rise(level, l);
    }

    /** Lets one be seen going up. */
    static void rise(ServerLevel level, Ladder l) {
        l.phase = Phase.RISES;
        l.ticks = l.push = 0;
        l.guard = null;
        l.speed = 0;
        l.pitch = LadderLean.FLAT;
        show(level, l);
        level.playSound(null, l.foot, SoundEvents.LADDER_PLACE, SoundSource.BLOCKS, 1.5f, 0.7f);
    }

    /** Lets one that stands be seen falling. */
    static void topple(Ladder l) {
        l.phase = Phase.FALLS;
        l.ticks = l.push = 0;
        l.speed = 0;
    }

    /** One tick of what is seen of a ladder. Returns whether it has just got to the wall's edge. */
    static boolean animate(ServerLevel level, Ladder l) {
        boolean up = false;
        l.ticks++;
        switch (l.phase) {
            case RISES -> {
                l.pitch = LadderLean.rising(l.ticks, l.against());
                up = l.ticks >= LadderLean.RAISE;
            }
            case STANDS -> l.pitch = LadderLean.pushed(l.against(), l.push / (double) (SiegeTuning.now().pushSeconds() * Sieges.SECOND), level.getGameTime());
            case FALLS -> {
                double[] now = LadderLean.fall(l.pitch, l.speed);
                l.pitch = now[0];
                l.speed = now[1];
                if (l.pitch >= LadderLean.FLAT) lies(level, l);
            }
            case LIES -> {}
        }
        show(level, l);
        return up;
    }

    /** It leans on the wall: a way in from now on. If something has got in its way it falls back. */
    private static void stands(ServerLevel level, Sieges.Siege s, Ladder l) {
        Map<BlockPos, BlockState> blocks = l.blocks();
        loose(s.city).remove(l);
        l.phase = Phase.STANDS;
        l.pitch = l.against();
        s.ladders.add(l); // known before the first rung goes up
        // Not a block placed by hand, which the locked ground and the city's claim would both take away again at once.
        boolean caught = level.captureBlockSnapshots;
        level.captureBlockSnapshots = false;
        blocks.forEach((at, b) -> {
            if (level.getBlockState(at).isAir()) level.setBlockAndUpdate(at, b);
        });
        level.captureBlockSnapshots = caught;
        Sieges.Data.get(level.getServer()).setDirty();
        level.playSound(null, l.foot.above(l.rise()), SoundEvents.WOOD_PLACE, SoundSource.BLOCKS, 2, 0.6f);
    }

    /** A tick of what is seen of all of them. */
    private static void move(MinecraftServer server) {
        for (ServerLevel level : CLIMBS.get().isEmpty() ? java.util.Collections.<ServerLevel>emptyList() : server.getAllLevels()) climb(level);
        for (Sieges.Siege s : Sieges.Data.get(server).all()) {
            if (s.ladders.isEmpty() && loose(s.city).isEmpty()) continue;
            ServerLevel level = server.getLevel(ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse(s.dim)));
            if (level == null) continue;
            for (Ladder l : s.ladders) animate(level, l);
            for (Ladder l : List.copyOf(loose(s.city))) if (level.isLoaded(l.foot) && animate(level, l)) stands(level, s, l);
        }
    }

    /** It hits the ground, and whoever was on it with it ({@link Stormers}). */
    private static void lies(ServerLevel level, Ladder l) {
        l.phase = Phase.LIES;
        l.ticks = 0;
        Vec3 out = Vec3.atLowerCornerOf(l.facing.getNormal()), at = Vec3.atBottomCenterOf(l.foot);
        for (double d = 0; d < l.height; d += 1.5) level.sendParticles(ParticleTypes.POOF, at.x + out.x * d, at.y + 0.2, at.z + out.z * d, 3, 0.3, 0.1, 0.3, 0.02);
        level.playSound(null, l.foot, SoundEvents.LADDER_BREAK, SoundSource.HOSTILE, 2, 0.6f);
    }

    private static void show(ServerLevel level, Ladder l) {
        if (l.seen == null || l.seen.isRemoved()) {
            if (!level.isLoaded(l.foot)) return;
            l.seen = make(level, Vec3.atBottomCenterOf(l.foot), l.facing.toYRot());
            if (l.seen == null) return;
        }
        l.seen.set(LadderLean.length(l.rise(), l.lean), l.pitch, l.phase == Phase.LIES);
    }

    /** What is seen of a ladder, with its foot there. */
    @Nullable
    static SiegeLadderEntity make(ServerLevel level, Vec3 at, float yaw) {
        SiegeLadderEntity e = CityEngines.LADDER.get().create(level);
        if (e == null) return null;
        e.moveTo(at.x, at.y, at.z, yaw, 0);
        return level.addFreshEntity(e) ? e : null;
    }

    /** A ladder that can stand somewhere, or why none can. */
    private record Fit(@Nullable Ladder ladder, String no) {
        static Fit no(String why) {
            return new Fit(null, "civ.siege_ladder." + why);
        }
    }

    /** What a ladder that is held to the wall from {@code at} would be. */
    private static Fit fit(ServerLevel level, Sieges.Geo g, boolean stone, BlockPos at) {
        int dx = at.getX() - g.x(), dz = at.getZ() - g.z();
        Optional<AssaultRules.NoLadder> no = g.line().ladderAt(dx, dz, stone);
        if (no.isPresent()) return Fit.no(switch (no.get()) {
            case NOT_THE_WALL -> "not_the_wall";
            case GATE -> "gate";
            case TOWER -> "tower";
            case OTHER_SIDE -> "other_side";
        });
        SiegeRules.Gate side = g.toward(dx, dz);
        Direction out = Direction.getNearest(side.dx, 0, side.dz), in = out.getOpposite();
        BlockPos over = at;
        while (over.getY() - at.getY() <= AssaultRules.LADDER_MOST && level.getBlockState(over).isAir() && solid(level, over.relative(in))) over = over.above();
        // Up to the wall's edge and one rung past it, with nothing over the head, nor more wall behind this one.
        if (over.equals(at)) return Fit.no("not_the_wall");
        if (!level.getBlockState(over).isAir() || !clear(level, over.relative(in)) || !clear(level, over.above().relative(in)) || !clear(level, over.above().relative(in, 2))) return Fit.no("no_room");
        String why = "no_room";
        for (int lean = LadderLean.LEAN_MOST; lean >= 0; lean--) {
            BlockPos foot = over.relative(out, lean);
            while (over.getY() - foot.getY() <= AssaultRules.LADDER_MOST && level.getBlockState(foot.below()).isAir()) foot = foot.below();
            int rise = over.getY() - foot.getY();
            if (rise < AssaultRules.LADDER_LEAST) why = "not_the_wall";
            else if (rise > AssaultRules.LADDER_MOST) why = "too_high";
            else if (lean <= LadderLean.lean(rise) && solid(level, foot.below())) { // the farthest out that isn't too flat, or steeper where there is less room
                Ladder l = new Ladder(foot, rise + 1, lean, out);
                if (l.blocks().entrySet().stream().allMatch(b -> level.getBlockState(b.getKey()).isAir() || b.getValue().getValue(SiegeLadderBlock.BEFORE) && !level.getBlockState(b.getKey()).is(BLOCK.get()))) return new Fit(l, "");
                why = "no_room";
            }
        }
        return Fit.no(why);
    }

    /** How far along the wall a place for a ladder is looked for, and how many are shown. */
    private static final int LOOKS = 24, SHOWN = 6;

    /** The places where a ladder can go up within {@link #LOOKS} blocks, the nearest first. */
    static List<Ladder> places(ServerLevel level, Sieges.Geo g, boolean stone, BlockPos me) {
        List<Ladder> all = new ArrayList<>();
        for (int x = -LOOKS; x <= LOOKS; x++) for (int z = -LOOKS; z <= LOOKS; z++) {
            BlockPos at = me.offset(x, 0, z);
            if (!level.isLoaded(at) || g.line().ladderAt(at.getX() - g.x(), at.getZ() - g.z(), stone).isPresent()) continue;
            // From the ground there, which may lie higher or lower than where they stand.
            int up = 0;
            while (up < 6 && !level.getBlockState(at.above(up)).isAir()) up++;
            Ladder l = fit(level, g, stone, at.above(up)).ladder();
            if (l != null) all.add(l);
        }
        all.sort(java.util.Comparator.comparingDouble(l -> l.foot.distSqr(me)));
        return all;
    }

    /** Where the next ladder of an assault goes up: at one side of the city, near somebody, with room to those that are there and those on their way. */
    static Optional<Ladder> next(ServerLevel level, Sieges.Geo g, boolean stone, SiegeRules.Gate side, Vec3 near, List<Ladder> others) {
        BlockPos before = BlockPos.containing(g.face(side, 3));
        return places(level, g, stone, before).stream().filter(l -> l.facing.getStepX() == side.dx && l.facing.getStepZ() == side.dz)
                .filter(l -> others.stream().allMatch(o -> o.foot.distManhattan(l.foot) >= ROOM)).min(java.util.Comparator.comparingDouble(l -> Sieges.flat(near, Vec3.atBottomCenterOf(l.foot))));
    }

    /** Whether a city's wall is of stone, with towers along it. */
    static boolean stone(ServerLevel level, Sieges.Siege s, Sieges.Geo g) {
        return RivalCityData.get(level.getServer()).get(s.city).map(c -> CityBuilder.stoneWall(RivalCityWorld.kit(level, c), g.size())).orElse(false);
    }

    /** Blocks from one ladder of the troops to the next. */
    private static final int ROOM = 6;

    /** Where the ladders of a siege lie: on the ground in the camp, and where they fell. */
    static LadderCrews.Stock stock(Sieges.Siege s) {
        return new LadderCrews.Stock() {
            @Override
            public Vec3 nearest(ServerLevel level, Vec3 to) {
                return java.util.stream.Stream.concat(items(level).stream().map(ItemEntity::position), loose(s.city).stream().filter(l -> l.phase == Phase.LIES).map(l -> Vec3.atBottomCenterOf(l.foot)))
                        .min(java.util.Comparator.comparingDouble(to::distanceToSqr)).orElse(null);
            }

            @Override
            public boolean take(ServerLevel level, Vec3 at) {
                for (Ladder l : loose(s.city)) if (l.phase == Phase.LIES && Sieges.flat(at, Vec3.atBottomCenterOf(l.foot)) < 1) {
                    down(level, s, l, false);
                    return true;
                }
                for (ItemEntity e : items(level)) if (e.position().distanceTo(at) < 4) {
                    ItemStack left = e.getItem().copy();
                    left.shrink(1);
                    if (left.isEmpty()) e.discard();
                    else e.setItem(left);
                    return true;
                }
                return false;
            }

            @Override
            public void drop(ServerLevel level, Vec3 at) {
                lay(level, at, 1);
            }

            @Override
            public boolean raise(ServerLevel level, Ladder to) {
                if (!to.blocks().entrySet().stream().allMatch(b -> level.getBlockState(b.getKey()).isAir() || b.getValue().getValue(SiegeLadderBlock.BEFORE))) return false;
                SiegeLadders.raise(level, s, to);
                return true;
            }

            private List<ItemEntity> items(ServerLevel level) {
                net.minecraft.world.phys.AABB all = new net.minecraft.world.phys.AABB(s.banner).inflate(CAMP);
                RivalCity c = RivalCityData.get(level.getServer()).get(s.city).orElse(null);
                if (c != null) all = all.minmax(Sieges.Geo.of(level.getServer(), c).area());
                return level.getEntitiesOfClass(ItemEntity.class, all, e -> e.isAlive() && e.getItem().is(ITEM.get()));
            }
        };
    }

    /** How far round the War Banner the troops look for ladders. */
    private static final double CAMP = 32;

    /** Shows a player who was refused the nearest places where a ladder does go up, and says where the first is. */
    private static Optional<MutableComponent> where(ServerPlayer p, Sieges.Geo g, boolean stone) {
        ServerLevel level = p.serverLevel();
        BlockPos me = p.blockPosition();
        List<Ladder> all = places(level, g, stone, me);
        if (all.isEmpty()) return Optional.empty();
        for (Ladder l : all.subList(0, Math.min(SHOWN, all.size()))) for (int i = 0; i < l.height; i++)
            level.sendParticles(p, ParticleTypes.END_ROD, true, l.on(i).x, l.on(i).y + 0.5, l.on(i).z, 2, 0.15, 0.2, 0.15, 0);
        BlockPos to = all.get(0).foot;
        int far = Math.max(1, (int) Math.round(Math.sqrt(to.distSqr(me))));
        return Optional.of(Notify.text("civ.siege_ladder.nearest", far, dev.primordia.neoforge.civ.Spire.compass(to.getX() - me.getX(), to.getZ() - me.getZ())));
    }

    private static boolean solid(ServerLevel level, BlockPos at) {
        return !level.getBlockState(at).getCollisionShape(level, at).isEmpty();
    }

    private static boolean clear(ServerLevel level, BlockPos at) {
        return !solid(level, at);
    }

    // ---- companions ------------------------------------------------------------------------------------------------

    /** A companion on its way up. */
    private static final class Climb {
        final dev.primordia.neoforge.entity.CreatureEntity who;
        final Ladder ladder;
        final LivingEntity after;
        double up;

        Climb(dev.primordia.neoforge.entity.CreatureEntity who, Ladder ladder, LivingEntity after) {
            this.who = who;
            this.ladder = ladder;
            this.after = after;
        }
    }

    private static final dev.primordia.neoforge.util.ServerScoped<Map<UUID, Climb>> CLIMBS = dev.primordia.neoforge.util.ServerScoped.of(java.util.HashMap::new); // memory-only: whoever is on one when the world closes stands where they were
    /** How near its foot one starts up, how far up a tick, and how far apart two of them are. */
    private static final double UP_FROM = 2.5, UP = 0.15, APART = 2.5;

    /** One second of the companions whose owner is over the wall, or on it: they come up a ladder after them. */
    private static void follow(ServerLevel level, Sieges.Siege s, Sieges.Geo g, List<LivingEntity> attackers) {
        if (s.ladders.isEmpty()) return;
        for (LivingEntity a : attackers) {
            if (!(a instanceof dev.primordia.neoforge.entity.CreatureEntity c) || !c.isTame() || !(c.getOwner() instanceof ServerPlayer p) || CLIMBS.get().containsKey(c.getUUID())
                    || c.isOrderedToSit() || c.isPassenger() || c.isVehicle() || c.isDowned() || c.getTarget() != null || Ways.inside(g, c.position()) || !attackers.contains(p)) continue;
            Ladder l = s.ladders.stream().min(java.util.Comparator.comparingDouble(x -> c.position().distanceToSqr(Vec3.atBottomCenterOf(x.foot)))).orElseThrow();
            if (c.getY() >= l.top().y - 1 || !Ways.inside(g, p.position()) && p.getY() < l.top().y - 1) continue;
            Vec3 foot = Vec3.atBottomCenterOf(l.foot);
            if (Sieges.flat(c.position(), foot) > UP_FROM) c.getNavigation().moveTo(foot.x, foot.y, foot.z, 1.2);
            else if (CLIMBS.get().values().stream().noneMatch(x -> x.ladder == l && x.up < APART)) CLIMBS.get().put(c.getUUID(), new Climb(c, l, p));
        }
    }

    /** One tick of them: up with the ladder, down with it if it falls, and at its top to whoever they follow. */
    private static void climb(ServerLevel level) {
        for (Climb b : List.copyOf(CLIMBS.get().values())) {
            Ladder l = b.ladder;
            var c = b.who;
            if (c.level() != level && !c.isRemoved()) continue;
            boolean fell = l.phase == Phase.LIES, gone = l.seen == null || c.isRemoved() || !c.isAlive() || c.isDowned();
            if (fell || gone) {
                CLIMBS.get().remove(c.getUUID());
                if (fell && !gone && b.up > SAFE) c.hurt(level.damageSources().fall(), (float) (b.up - SAFE));
                continue;
            }
            hold(c, l, b.up);
            if (l.phase == Phase.FALLS) continue;
            b.up += UP;
            if (b.up < l.rise()) continue;
            CLIMBS.get().remove(c.getUUID());
            Vec3 to = b.after.getY() >= l.top().y - 1 ? l.top() : Vec3.atBottomCenterOf(CityGuards.ground(level, l.inside()));
            c.teleportTo(to.x, to.y, to.z);
        }
    }

    /** One who falls with a ladder from no higher than this is unhurt. */
    static final double SAFE = 3;

    /** Somebody is on a ladder, so far up, and looks at it. */
    static void hold(dev.primordia.neoforge.entity.CreatureEntity c, Ladder l, double up) {
        float yaw = l.facing.getOpposite().toYRot();
        c.getNavigation().stop();
        c.setDeltaMovement(Vec3.ZERO);
        c.fallDistance = 0;
        c.setYRot(yaw);
        c.yBodyRot = c.yHeadRot = yaw;
        c.setPos(l.on(up));
    }

    // ---- the push --------------------------------------------------------------------------------------------------

    /** How near a ladder's top, or the guard pushing it, a besieger must be to stop the push, and from how far a wall guard comes to it. */
    private static final double STOPS = 3, COMES = 24;

    /** One second of every ladder against the wall. */
    static void tick(ServerLevel level, Sieges.Siege s, Sieges.Geo g, Sieges.Night n, Town t, List<LivingEntity> attackers) {
        follow(level, s, g, attackers);
        for (Ladder l : List.copyOf(s.ladders)) {
            if (!level.isLoaded(l.foot)) continue;
            Vec3 top = l.top();
            if (l.guard == null || !(level.getEntity(l.guard) instanceof dev.primordia.neoforge.entity.CreatureEntity e) || e.isDowned())
                l.guard = CityGuards.onWall(level, n, top, COMES).map(e2 -> {
                    CityGuards.toLadder(e2, BlockPos.containing(top.add(Vec3.atLowerCornerOf(l.facing.getOpposite().getNormal()))));
                    return e2.getUUID();
                }).orElse(null);
            LivingEntity guard = CityGuards.onWall(level, n, top, SiegeTuning.now().pushReach()).orElse(null);
            boolean stopped = SiegeActs.dark(level.getServer(), s.city);
            for (LivingEntity a : attackers) if (a.position().distanceTo(top) <= STOPS && a.getY() >= top.y - 1 || guard != null && a.distanceTo(guard) <= STOPS) stopped = true;
            boolean was = l.push > 0;
            l.push = AssaultRules.push(l.push, guard != null, stopped, Sieges.SECOND);
            if (l.push <= 0) continue;
            level.playSound(null, BlockPos.containing(top), SoundEvents.LADDER_STEP, SoundSource.HOSTILE, 2, 0.6f + 0.1f * l.push / Sieges.SECOND);
            level.sendParticles(ParticleTypes.CLOUD, top.x, top.y + 0.5, top.z, 6, 0.4, 0.3, 0.4, 0.02);
            level.sendParticles(ParticleTypes.ANGRY_VILLAGER, guard.getX(), guard.getY() + guard.getBbHeight() + 0.3, guard.getZ(), 1, 0, 0, 0, 0);
            if (!was) near(level, l, attackers, "civ.siege_ladder.pushing");
            if (!AssaultRules.pushedOff(l.push)) continue;
            guard.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
            tip(level, s, l, attackers);
            near(level, l, attackers, "civ.siege_ladder.pushed_off");
        }
    }

    private static void near(ServerLevel level, Ladder l, List<LivingEntity> attackers, String key) {
        for (LivingEntity a : attackers)
            if (a instanceof ServerPlayer p && Sieges.flat(p.position(), Vec3.atBottomCenterOf(l.foot)) <= 32) Notify.bar(p, Notify.Tone.DANGER, key);
    }

    // ---- taking them down ------------------------------------------------------------------------------------------

    /** A ladder no longer stands: nobody climbs it any more. */
    private static void unmake(ServerLevel level, Sieges.Siege s, Ladder l) {
        s.ladders.remove(l);
        loose(s.city).remove(l);
        CityGuards.fromLadder(l.guard);
        l.guard = null;
        l.push = 0;
        for (BlockPos at : l.blocks().keySet()) if (level.getBlockState(at).is(BLOCK.get())) level.removeBlock(at, false);
        Sieges.Data.get(level.getServer()).setDirty();
    }

    /** It tips away from the wall, and the players on it are thrown off. The troops on it fall with it. */
    private static void tip(ServerLevel level, Sieges.Siege s, Ladder l, List<LivingEntity> attackers) {
        Vec3 out = Vec3.atLowerCornerOf(l.facing.getNormal());
        for (LivingEntity a : attackers) if (a instanceof ServerPlayer p && l.has(p.blockPosition())) {
            p.setDeltaMovement(out.scale(0.45).add(0, 0.15, 0));
            p.hurtMarked = true;
        }
        unmake(level, s, l);
        topple(l);
        LOOSE.get().computeIfAbsent(s.city, k -> new ArrayList<>()).add(l);
    }

    /** Takes a ladder away, and lays it at its foot if {@code back}. */
    private static void down(ServerLevel level, Sieges.Siege s, Ladder l, boolean back) {
        unmake(level, s, l);
        if (l.seen != null) l.seen.discard();
        l.seen = null;
        if (back) lay(level, Vec3.atBottomCenterOf(l.foot), 1);
    }

    /** Somebody picks up one that lies on the ground. */
    static void pickUp(ServerPlayer p, SiegeLadderEntity e) {
        for (Sieges.Siege s : Sieges.Data.get(p.server).all()) for (Ladder l : List.copyOf(loose(s.city))) if (l.seen == e && l.phase == Phase.LIES) {
            if (RivalCities.townOf(p.server, p.getUUID()).filter(t -> t.id().equals(s.town)).isEmpty()) return;
            down(p.serverLevel(), s, l, false);
            ItemStack back = new ItemStack(ITEM.get());
            if (!p.getInventory().add(back)) lay(p.serverLevel(), p.position(), 1);
            return;
        }
    }

    /** Puts ladders on the ground, to stay until somebody picks them up. */
    static void lay(ServerLevel level, Vec3 at, int count) {
        ItemEntity e = new ItemEntity(level, at.x, at.y + 0.2, at.z, new ItemStack(ITEM.get(), count), 0, 0.1, 0);
        e.setUnlimitedLifetime();
        level.addFreshEntity(e);
    }

    /** Whether ladders lie there to be picked up. */
    static boolean lie(ServerLevel level, BlockPos at) {
        return !level.getEntitiesOfClass(ItemEntity.class, new net.minecraft.world.phys.AABB(at).inflate(2.5), e -> e.getItem().is(ITEM.get())).isEmpty();
    }

    /** Every ladder of a siege comes down. A chunk that isn't loaded is loaded for it: no rung may stay in a city. */
    static void clear(MinecraftServer server, Sieges.Siege s, boolean back) {
        if (s.ladders.isEmpty() && loose(s.city).isEmpty()) return;
        ServerLevel level = server.getLevel(ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse(s.dim)));
        if (level == null) return;
        for (Ladder l : List.copyOf(s.ladders)) down(level, s, l, back);
        for (Ladder l : List.copyOf(loose(s.city))) down(level, s, l, back);
        LOOSE.get().remove(s.city);
    }

    /** Whether a rung belongs to a ladder of an assault going on now. */
    static boolean known(ServerLevel level, BlockPos at) {
        String dim = level.dimension().location().toString();
        for (Sieges.Siege s : Sieges.Data.get(level.getServer()).all())
            if (s.fighting() && s.dim.equals(dim)) for (Ladder l : s.ladders) if (l.has(at)) return true;
        return false;
    }

    /** A besieger takes a ladder back down into their hands. */
    static void takeDown(ServerPlayer p, BlockPos at) {
        String dim = p.level().dimension().location().toString();
        for (Sieges.Siege s : Sieges.Data.get(p.server).all()) {
            if (!s.dim.equals(dim) || RivalCities.townOf(p.server, p.getUUID()).filter(t -> t.id().equals(s.town)).isEmpty()) continue;
            for (Ladder l : List.copyOf(s.ladders)) if (l.has(at)) {
                down(p.serverLevel(), s, l, false);
                ItemStack back = new ItemStack(ITEM.get());
                if (!p.getInventory().add(back)) lay(p.serverLevel(), p.position(), 1);
                return;
            }
        }
    }

    // ---- for tests -------------------------------------------------------------------------------------------------

    /** Raises one as a player does, and it stands at once. */
    public static boolean forTestsRaise(ServerPlayer p, BlockPos clicked, Direction face) {
        if (raise(p, clicked, face).isPresent()) return false;
        forTestsUp(p.server);
        return true;
    }

    /** Those that are being raised stand, and those that fall lie on the ground. */
    public static void forTestsUp(MinecraftServer server) {
        for (Sieges.Siege s : Sieges.Data.get(server).all()) for (Ladder l : List.copyOf(loose(s.city)))
            if (l.phase == Phase.RISES) stands(server.getLevel(ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse(s.dim))), s, l);
            else if (l.phase == Phase.FALLS) {
                l.pitch = LadderLean.FLAT;
                l.phase = Phase.LIES;
                show(server.getLevel(ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse(s.dim))), l);
            }
    }

    /** The first that stands is pushed off now. */
    public static boolean forTestsPush(ServerLevel level, UUID city, List<LivingEntity> attackers) {
        Sieges.Siege s = Sieges.on(level.getServer(), city).orElseThrow();
        if (s.ladders.isEmpty()) return false;
        tip(level, s, s.ladders.getFirst(), attackers);
        return true;
    }

    /** Puts ladders on the ground, as the camp's rack has them when they are made. */
    public static void forTestsLay(ServerLevel level, BlockPos at, int count) {
        lay(level, Vec3.atBottomCenterOf(at), count);
    }

    /** How many are falling or on the ground at a city. */
    public static int forTestsFallen(UUID city) {
        return (int) loose(city).stream().filter(l -> l.phase == Phase.FALLS || l.phase == Phase.LIES).count();
    }

    /** What somebody is told who can't raise one where they are: where the nearest place is. */
    public static Optional<MutableComponent> forTestsNearest(ServerPlayer p) {
        return Sieges.Data.get(p.server).all().stream().filter(s -> Sieges.ground(p.server, s, p)).findFirst().flatMap(s -> RivalCityData.get(p.server).get(s.city))
                .flatMap(c -> where(p, Sieges.Geo.of(p.server, c), CityBuilder.stoneWall(RivalCityWorld.kit(p.serverLevel(), c), c.size())));
    }

    public static int forTestsCount(MinecraftServer server, UUID city) {
        return Sieges.on(server, city).map(s -> s.ladders.size()).orElse(0);
    }

    /** Puts one of tonight's guards on the wall by a ladder's top, as if it had walked there. */
    public static void forTestsAtTop(ServerLevel level, UUID city, dev.primordia.neoforge.entity.CreatureEntity guard) {
        Ladder l = Sieges.on(level.getServer(), city).orElseThrow().ladders.get(0);
        guard.moveTo(l.top());
        CityGuards.forTestsOnWall(guard);
    }
}
