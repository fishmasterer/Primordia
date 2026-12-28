package dev.primordia.neoforge.civ.war;

import dev.primordia.core.civ.CityBuilder;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.war.AssaultRules;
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
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import javax.annotation.Nullable;

/**
 * Siege ladders: a camp makes them, a besieger carries one to a plain stretch of a city's wall and raises it there
 * during an assault. A guard on the wall by its top pushes it off unless somebody stops them. The rungs are blocks, put
 * only where there was air; each ladder is kept with its siege and taken down when it is pushed off, when the assault or
 * the siege ends, and before the world is saved for closing.
 */
public final class SiegeLadders {
    private SiegeLadders() {}

    public static final DeferredBlock<SiegeLadderBlock> BLOCK = Sieges.BLOCKS.register("siege_ladder",
            () -> new SiegeLadderBlock(BlockBehaviour.Properties.of().mapColor(MapColor.WOOD).strength(-1f, 3_600_000f).sound(SoundType.LADDER)
                    .noOcclusion().noCollission().noLootTable().pushReaction(PushReaction.BLOCK)));
    public static final DeferredItem<LadderItem> ITEM = Sieges.ITEMS.register("siege_ladder", () -> new LadderItem(new Item.Properties().stacksTo(4)));

    /** Runs the class's registrations with {@link Sieges}' own. */
    static void register() {}

    /** One ladder: its lowest rung, how many it has, which way it looks from the wall, and how far a guard has got with pushing it. */
    static final class Ladder {
        final BlockPos foot;
        final int height;
        final Direction facing;
        int push;
        /** The guard sent to its top (memory-only). */
        UUID guard;

        Ladder(BlockPos foot, int height, Direction facing) {
            this.foot = foot.immutable();
            this.height = height;
            this.facing = facing;
        }

        boolean has(BlockPos at) {
            return at.getX() == foot.getX() && at.getZ() == foot.getZ() && at.getY() >= foot.getY() && at.getY() < foot.getY() + height;
        }

        /** Where somebody stands who has climbed it: on the wall, a step in from its top rung. */
        Vec3 top() {
            return Vec3.atBottomCenterOf(foot.above(height - 1).relative(facing.getOpposite()));
        }
    }

    // ---- saved with the siege --------------------------------------------------------------------------------------

    static ListTag save(List<Ladder> ladders) {
        ListTag l = new ListTag();
        for (Ladder x : ladders) {
            CompoundTag t = new CompoundTag();
            t.put("Foot", NbtUtils.writeBlockPos(x.foot));
            t.putInt("Height", x.height);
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
                Ladder made = new Ladder(foot, Math.max(1, Math.min(AssaultRules.LADDER_MOST + 1, t.getInt("Height"))), Direction.from2DDataValue(t.getInt("Facing")));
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
        Ladder made = fit.ladder();
        s.ladders.add(made); // known before the first rung goes up
        BlockState rung = BLOCK.get().defaultBlockState().setValue(SiegeLadderBlock.FACING, made.facing);
        // Not a block placed by hand, which the locked ground and the city's claim would both take away again at once.
        boolean caught = level.captureBlockSnapshots;
        level.captureBlockSnapshots = false;
        for (int i = 0; i < made.height; i++) level.setBlockAndUpdate(made.foot.above(i), rung);
        level.captureBlockSnapshots = caught;
        Sieges.Data.get(server).setDirty();
        level.playSound(null, made.foot, SoundEvents.LADDER_PLACE, SoundSource.BLOCKS, 1.5f, 0.7f);
        Notify.bar(p, Notify.Tone.NEWS, "civ.siege_ladder.raised");
        return Optional.empty();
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
        BlockPos foot = at;
        for (int i = 0; i < AssaultRules.LADDER_MOST && level.getBlockState(foot.below()).isAir(); i++) foot = foot.below();
        int wall = 0;
        while (wall <= AssaultRules.LADDER_MOST && level.getBlockState(foot.above(wall)).isAir() && solid(level, foot.above(wall).relative(in))) wall++;
        BlockPos over = foot.above(wall);
        // Up to the top of the wall and one rung past it, with nothing over the head, nor more wall behind this one.
        if (wall < AssaultRules.LADDER_LEAST) return Fit.no("not_the_wall");
        if (wall > AssaultRules.LADDER_MOST) return Fit.no("too_high");
        if (!level.getBlockState(over).isAir() || !clear(level, over.relative(in)) || !clear(level, over.above().relative(in)) || !clear(level, over.above().relative(in, 2))) return Fit.no("no_room");
        return new Fit(new Ladder(foot, wall + 1, out), "");
    }

    /** How far along the wall a place for a ladder is looked for, and how many are shown. */
    private static final int LOOKS = 24, SHOWN = 6;

    /** Shows a player who was refused the nearest places where a ladder does go up, and says where the first is. */
    private static Optional<MutableComponent> where(ServerPlayer p, Sieges.Geo g, boolean stone) {
        ServerLevel level = p.serverLevel();
        List<Ladder> all = new ArrayList<>();
        BlockPos me = p.blockPosition();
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
        if (all.isEmpty()) return Optional.empty();
        for (Ladder l : all.subList(0, Math.min(SHOWN, all.size()))) for (int i = 0; i < l.height; i++)
            level.sendParticles(p, ParticleTypes.END_ROD, true, l.foot.getX() + 0.5, l.foot.getY() + i + 0.5, l.foot.getZ() + 0.5, 2, 0.15, 0.2, 0.15, 0);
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

    // ---- the push --------------------------------------------------------------------------------------------------

    /** How near a ladder's top, or the guard pushing it, a besieger must be to stop the push, and from how far a wall guard comes to it. */
    private static final double STOPS = 3, COMES = 24;

    /** One second of every ladder against the wall. */
    static void tick(ServerLevel level, Sieges.Siege s, Sieges.Geo g, Sieges.Night n, Town t, List<LivingEntity> attackers) {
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
            down(level, s, l, true);
            level.playSound(null, l.foot, SoundEvents.LADDER_BREAK, SoundSource.HOSTILE, 2, 0.6f);
            near(level, l, attackers, "civ.siege_ladder.pushed_off");
        }
    }

    private static void near(ServerLevel level, Ladder l, List<LivingEntity> attackers, String key) {
        for (LivingEntity a : attackers)
            if (a instanceof ServerPlayer p && Sieges.flat(p.position(), Vec3.atBottomCenterOf(l.foot)) <= 32) Notify.bar(p, Notify.Tone.DANGER, key);
    }

    // ---- taking them down ------------------------------------------------------------------------------------------

    /** Takes a ladder's rungs away, and lays it at its foot if {@code back}. */
    private static void down(ServerLevel level, Sieges.Siege s, Ladder l, boolean back) {
        s.ladders.remove(l);
        CityGuards.fromLadder(l.guard);
        for (int i = 0; i < l.height; i++) if (level.getBlockState(l.foot.above(i)).is(BLOCK.get())) level.removeBlock(l.foot.above(i), false);
        Sieges.Data.get(level.getServer()).setDirty();
        if (back) lay(level, Vec3.atBottomCenterOf(l.foot), 1);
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
        if (s.ladders.isEmpty()) return;
        ServerLevel level = server.getLevel(ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse(s.dim)));
        if (level == null) return;
        for (Ladder l : List.copyOf(s.ladders)) down(level, s, l, back);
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

    public static boolean forTestsRaise(ServerPlayer p, BlockPos clicked, Direction face) {
        return raise(p, clicked, face).isEmpty();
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
