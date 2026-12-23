package dev.primordia.neoforge.voyage;

import dev.primordia.core.civ.Town;
import dev.primordia.core.money.MoneyRules;
import dev.primordia.core.voyage.EmpireRules;
import dev.primordia.core.voyage.Outpost;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.civ.war.TownWars;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.money.Money;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredItem;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Spore's Uber Turret: bought once for a colony and placed on its planet, it shoots down whatever raids it, can't be
 * destroyed by raiders, and works while nobody is there. For many players: one a colony; it fires at players' ships only
 * while their town is at war with its own and the server allows it, and only then can they break it.
 */
public final class UberTurrets {
    private UberTurrets() {}

    /** How far it shoots, in blocks, how hard (at a first level ship: it grows with theirs), and how far from its colony's middle it may stand. All ours. */
    static final double RANGE = 96;
    static final float HURT = 40;
    static final int NEAR_COLONY = 48;
    /** Ticks between looks, and looks between shots; a player's ship is warned for as long as one shot takes, two seconds. */
    static final int LOOK = 10, SHOT = 4;
    /** The most of a player's ship's full hull one shot may take. */
    static final float MOST_OF_A_SHIP = 0.35f;

    /** What a turret is doing between shots. */
    private static final class Aim {
        /** Looks until it is ready again. */
        int wait;
        /** The player's ship its beam is on, and for how many looks. */
        @Nullable UUID on;
        int held;
    }

    private static final ServerScoped<Map<String, Aim>> aims = ServerScoped.of(HashMap::new); // memory-only: two seconds long

    public static final DeferredBlock<TurretBlock> BLOCK = Voyage.BLOCKS.register("uber_turret", () -> new TurretBlock(BlockBehaviour.Properties.of()
            .mapColor(MapColor.METAL).strength(20f, 3600000f).sound(SoundType.NETHERITE_BLOCK).noOcclusion().lightLevel(s -> 10).pushReaction(net.minecraft.world.level.material.PushReaction.BLOCK)));
    public static final DeferredItem<BlockItem> ITEM = Voyage.ITEMS.register("uber_turret", () -> new BlockItem(BLOCK.get(), new Item.Properties().stacksTo(1).fireResistant()));

    static void register() {
        WorldClock.every(LOOK, UberTurrets::shots);
    }

    /** Where a colony's turret stands, if it has one. */
    static Optional<BlockPos> of(MinecraftServer server, Outpost o) {
        return Optional.ofNullable(Voyage.Data.get(server).turrets.get(Climates.landKey(o)));
    }

    /** The colony whose turret stands here. */
    private static Optional<Outpost> at(ServerLevel level, BlockPos pos) {
        String dim = Voyage.dim(level);
        return Voyage.Data.get(level.getServer()).allOutposts().stream().filter(o -> o.dim().equals(dim) && of(level.getServer(), o).filter(pos::equals).isPresent()).findFirst();
    }

    /** The colony of the player's town a turret placed here would guard. */
    private static Optional<Outpost> colony(ServerPlayer p, BlockPos pos) {
        return Outposts.here(p, p.level()).filter(o -> o.distanceSq(pos.getX(), pos.getZ()) <= NEAR_COLONY * NEAR_COLONY);
    }

    // ---- buying -----------------------------------------------------------------------------------------------

    /** Buys one at a colony's desk. */
    static boolean buy(ServerPlayer p, Outpost o) {
        if (of(p.server, o).isPresent()) {
            Notify.bar(p, Notify.Tone.NOTE, "voyage.uber.have");
            return false;
        }
        if (!Money.payForTown(p, o.town(), EmpireRules.UBER_TURRET, MoneyRules.TURRET)) {
            Notify.bar(p, Notify.Tone.DANGER, "voyage.uber.no_money", Money.text(EmpireRules.UBER_TURRET));
            return false;
        }
        p.getInventory().placeItemBackInInventory(new ItemStack(ITEM.get()));
        Notify.bar(p, Notify.Tone.NEWS, "voyage.uber.bought", NEAR_COLONY);
        return true;
    }

    // ---- shooting ---------------------------------------------------------------------------------------------

    private static void shots(MinecraftServer server) {
        Voyage.Data d = Voyage.Data.get(server);
        if (d.turrets.isEmpty()) return;
        for (Outpost o : List.copyOf(d.allOutposts())) {
            BlockPos at = of(server, o).orElse(null);
            ServerLevel level = at == null ? null : Outposts.level(server, o.dim());
            if (level != null && level.isLoaded(at) && level.getBlockState(at).is(BLOCK.get())) shoot(level, o, at);
        }
    }

    /**
     * One look. It fires at once at the nearest raider or enemy empire's ship. A player's ship it first holds a beam on for
     * two seconds, with a rising tone, and loses the shot if the ship leaves its range or its sight. Whether it fired.
     */
    static boolean shoot(ServerLevel level, Outpost o, BlockPos at) {
        Aim aim = aims.get().computeIfAbsent(Climates.landKey(o), k -> new Aim());
        if (aim.wait > 0) aim.wait--;
        Vec3 from = at.getCenter().add(0, 0.7, 0);
        List<LivingEntity> foes = new ArrayList<>(level.getEntitiesOfClass(ShipEntity.class, new AABB(at).inflate(RANGE), e -> foe(level, o, e)));
        for (LivingEntity e : ColonyThreats.raiders(level)) if (e.isAlive() && !(e instanceof ShipEntity)) foes.add(e);
        LivingEntity best = null;
        for (LivingEntity e : foes) {
            if (e.position().distanceTo(from) > RANGE) continue;
            if (players(e) && !sees(level, from, e)) continue;
            // It stays on the ship it warned; otherwise the nearest.
            if (e.getUUID().equals(aim.on)) {
                best = e;
                break;
            }
            if (best == null || e.distanceToSqr(from) < best.distanceToSqr(from)) best = e;
        }
        if (best == null || !players(best) || !best.getUUID().equals(aim.on)) {
            aim.on = null;
            aim.held = 0;
        }
        if (best == null || aim.wait > 0) return false;
        Vec3 to = best.getBoundingBox().getCenter();
        if (players(best)) {
            aim.on = best.getUUID();
            if (aim.held++ < SHOT) {
                Voids.trail(level, from, to, ParticleTypes.ELECTRIC_SPARK);
                level.playSound(null, best.blockPosition(), SoundEvents.NOTE_BLOCK_BIT.value(), SoundSource.BLOCKS, 1.5f, 0.6f + 0.3f * aim.held);
                level.playSound(null, at, SoundEvents.NOTE_BLOCK_BIT.value(), SoundSource.BLOCKS, 1.5f, 0.6f + 0.3f * aim.held);
                return false;
            }
        }
        aim.wait = SHOT;
        aim.on = null;
        aim.held = 0;
        if (best instanceof Voids.CorsairEntity c) c.byTurret = true;
        // No entity behind the shot: nobody gains or loses standing, money or a hulk by it. A ship's shield takes it first.
        best.hurt(level.damageSources().generic(), players(best) ? Math.min(HURT, best.getMaxHealth() * MOST_OF_A_SHIP) : HURT * strength(best));
        Voids.trail(level, from, to, ParticleTypes.END_ROD);
        level.playSound(null, at, SoundEvents.WARDEN_SONIC_BOOM, SoundSource.BLOCKS, 0.5f, 1.6f);
        return true;
    }

    /** How many times harder it hits a tougher raider: as many as the raider's hull is, so it brings a ship down in as many shots at any level. */
    private static float strength(LivingEntity e) {
        return e instanceof Voids.CorsairEntity c ? (float) dev.primordia.core.voyage.fight.NpcShip.strength(c.step()) : 1;
    }

    /** Whether it is a player's ship. */
    private static boolean players(LivingEntity e) {
        return e instanceof ShipEntity && !(e instanceof Voids.CorsairEntity);
    }

    private static boolean sees(ServerLevel level, Vec3 from, LivingEntity e) {
        Vec3 to = e.getBoundingBox().getCenter();
        // From just clear of its own block, whichever way the target is.
        Vec3 start = from.add(to.subtract(from).normalize().scale(2.2));
        return level.clip(new ClipContext(start, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, e)).getType() == HitResult.Type.MISS;
    }

    /** What it fires at: raiders, Corsairs, an empire's ships at war with the town, and players' ships in a war of towns. */
    private static boolean foe(ServerLevel level, Outpost o, ShipEntity e) {
        if (!e.isAlive() || e.isRemoved()) return false;
        if (e instanceof Voids.CorsairEntity c)
            return !c.adrift() && !c.boarded() && (c.corsair() || c.duty != Voids.CorsairEntity.Duty.TRADE && EmpireFleets.hostile(level.getServer(), o.town(), c.empire()));
        return !(e instanceof EmpireShips.AllyShip) && !e.crippled() && e.getControllingPassenger() instanceof ServerPlayer p && enemy(p, o) && awake(p.server, o);
    }

    /** Whether someone of the colony's town is on: with nobody there to answer, it leaves players alone, as colonies are left alone. */
    private static boolean awake(MinecraftServer server, Outpost o) {
        return Outposts.town(server, o).filter(t -> Climates.anyOnline(server, RivalCities.members(server, t))).isPresent();
    }

    /** Whether a player's town is at war with a colony's, where players may fight. */
    private static boolean enemy(ServerPlayer p, Outpost o) {
        Town t = RivalCities.townOf(p.server, p.getUUID()).orElse(null);
        return t != null && !t.id().equals(o.town()) && ShipTools.pvp(p.server) && TownWars.switchOn() && TownWars.war(p.server, t.id(), o.town()).isPresent();
    }

    // ---- the block --------------------------------------------------------------------------------------------

    public static final class TurretBlock extends Block {
        public static final com.mojang.serialization.MapCodec<TurretBlock> CODEC = simpleCodec(TurretBlock::new);

        public TurretBlock(Properties props) {
            super(props);
        }

        @Override
        protected com.mojang.serialization.MapCodec<? extends Block> codec() {
            return CODEC;
        }

        /** It goes down only by a colony of the player's own town that has none yet. */
        @Override
        @Nullable
        public BlockState getStateForPlacement(BlockPlaceContext c) {
            if (!(c.getPlayer() instanceof ServerPlayer p)) return super.getStateForPlacement(c);
            Optional<Outpost> o = colony(p, c.getClickedPos());
            if (o.isPresent() && of(p.server, o.get()).isEmpty()) return super.getStateForPlacement(c);
            Notify.bar(p, Notify.Tone.DANGER, o.isPresent() ? "voyage.uber.have" : "voyage.uber.where", NEAR_COLONY);
            return null;
        }

        @Override
        public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity by, ItemStack stack) {
            super.setPlacedBy(level, pos, state, by, stack);
            if (by instanceof ServerPlayer p) colony(p, pos).ifPresent(o -> put(p.server, o, pos));
        }

        /** Its own town takes it up; a town at war with it breaks it, at a fifth of the speed; nobody else can. */
        @Override
        protected float getDestroyProgress(BlockState state, Player player, BlockGetter getter, BlockPos pos) {
            float one = super.getDestroyProgress(state, player, getter, pos);
            if (!(player instanceof ServerPlayer p) || !(p.level() instanceof ServerLevel level)) return one;
            Optional<Outpost> o = at(level, pos);
            return o.isEmpty() || Outposts.friend(p, o.get()) ? one : enemy(p, o.get()) ? one / 5 : 0;
        }

        @Override
        protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState now, boolean moved) {
            if (!now.is(this) && level instanceof ServerLevel sl) at(sl, pos).ifPresent(o -> {
                Voyage.Data.get(sl.getServer()).turrets.remove(Climates.landKey(o));
                Voyage.Data.get(sl.getServer()).setDirty();
            });
            super.onRemove(state, level, pos, now, moved);
        }

        @Override
        public void appendHoverText(ItemStack stack, Item.TooltipContext ctx, List<Component> lines, net.minecraft.world.item.TooltipFlag flag) {
            lines.add(Notify.text("voyage.uber.about", NEAR_COLONY).withStyle(net.minecraft.ChatFormatting.GRAY));
        }
    }

    static void put(MinecraftServer server, Outpost o, BlockPos pos) {
        Voyage.Data d = Voyage.Data.get(server);
        d.turrets.put(Climates.landKey(o), pos.immutable());
        d.setDirty();
        Notify.chatAll(server, Outposts.town(server, o).map(t -> RivalCities.members(server, t)).orElse(List.<UUID>of()), Notify.Tone.NEWS, "voyage.uber.up", Climates.name(o.planet()));
    }

    // ---- for tests --------------------------------------------------------------------------------------------

    public static boolean forTestsBuy(ServerPlayer p, Outpost o) {
        return buy(p, o);
    }

    /** Stands one by a colony, as a player placing it would. */
    public static void forTestsPut(ServerLevel level, Outpost o, BlockPos pos) {
        level.setBlockAndUpdate(pos, BLOCK.get().defaultBlockState());
        put(level.getServer(), o, pos);
    }

    /** One look, with the turret ready. Whether it fired. */
    public static boolean forTestsShoot(ServerLevel level, Outpost o) {
        aims.get().computeIfAbsent(Climates.landKey(o), k -> new Aim()).wait = 0;
        return of(level.getServer(), o).filter(at -> shoot(level, o, at)).isPresent();
    }

    /** Where it stands once the world is saved and loaded again. */
    public static Optional<BlockPos> forTestsReload(MinecraftServer server, Outpost o) {
        var reg = server.registryAccess();
        return Optional.ofNullable(Voyage.Data.load(Voyage.Data.get(server).save(new net.minecraft.nbt.CompoundTag(), reg), reg).turrets.get(Climates.landKey(o)));
    }

    public static boolean forTestsHas(MinecraftServer server, Outpost o) {
        return of(server, o).isPresent();
    }
}
