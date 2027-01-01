package dev.primordia.neoforge.civ.war;

import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.rival.RivalCityLayout;
import dev.primordia.core.civ.war.SiegeLock;
import dev.primordia.core.civ.war.Walls;
import dev.primordia.core.claim.Claimant;
import dev.primordia.core.claim.ClaimAction;
import dev.primordia.neoforge.civ.rival.RivalCityData;
import dev.primordia.neoforge.civ.rival.RivalCityWorld;
import dev.primordia.neoforge.claim.Claims;
import dev.primordia.neoforge.network.Net;
import dev.primordia.neoforge.network.SiegeGroundPayload;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.entity.boss.wither.WitherBoss;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.vehicle.MinecartTNT;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.BoneMealItem;
import net.minecraft.world.item.BucketItem;
import net.minecraft.world.item.EndCrystalItem;
import net.minecraft.world.item.FireChargeItem;
import net.minecraft.world.item.FlintAndSteelItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.RespawnAnchorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.TriState;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.EntityMobGriefingEvent;
import net.neoforged.neoforge.event.entity.EntityTeleportEvent;
import net.neoforged.neoforge.event.entity.living.LivingFallEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.level.ExplosionEvent;
import net.neoforged.neoforge.event.level.PistonEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * The siege lock (docs/sieges.md, "The locked ground"; geometry in {@link SiegeLock}). While a War Banner stands before a
 * city, the land there stays as it was when the banner went up, for both sides, whoever holds the city: no blocks broken or
 * placed, no buckets, pistons, fire or explosions, no flight over the wall and no pearl through it; only a body's own wings open there once the assault is on. What the siege itself
 * puts up (ladders, engines, gates) is set by its own code and asks nobody. {@code claim.Claims} already kept outsiders from
 * most of this on the city's own land; this adds the ground round it, the people who hold the city, and the ways through the air.
 */
public final class SiegeGround {
    private SiegeGround() {}

    private static final int LOOK = 5;
    /** Players whose wings are shut there now, and who have been told so. */
    private static final ServerScoped<Set<UUID>> on = ServerScoped.perPlayer(HashSet::new); // memory-only: worked out again within five ticks

    /** Who was brought down off an elytra and hasn't landed yet. */
    private static final ServerScoped<Set<UUID>> dropped = ServerScoped.perPlayer(HashSet::new); // memory-only: the seconds of one fall

    static void register() {
        IEventBus bus = NeoForge.EVENT_BUS;
        bus.addListener(EventPriority.HIGH, SiegeGround::broken);
        bus.addListener(EventPriority.HIGH, SiegeGround::placed);
        bus.addListener(EventPriority.HIGH, SiegeGround::worked);
        bus.addListener(EventPriority.HIGH, SiegeGround::usedOn);
        bus.addListener(EventPriority.HIGH, SiegeGround::used);
        bus.addListener(EventPriority.HIGH, SiegeGround::pushed);
        bus.addListener(EventPriority.HIGH, SiegeGround::lit);
        bus.addListener(EventPriority.HIGH, SiegeGround::burst);
        bus.addListener(SiegeGround::grief);
        bus.addListener(SiegeGround::pearl);
        bus.addListener(SiegeGround::chorus);
        bus.addListener(SiegeGround::witherMade);
        bus.addListener(EventPriority.HIGH, SiegeGround::witherHurts);
        bus.addListener(SiegeGround::flight);
        bus.addListener(SiegeGround::landed);
    }

    // ---- where it is --------------------------------------------------------------------------------------------

    /** The besieged city whose locked ground this is, if any. Cheap while nothing is besieged. */
    public static Optional<RivalCity> at(Level level, double x, double z) {
        MinecraftServer server = level.getServer();
        if (server == null || level.isClientSide) return Optional.empty();
        var sieges = Sieges.Data.get(server).sieges;
        if (sieges.isEmpty()) return Optional.empty();
        String dim = level.dimension().location().toString();
        for (Sieges.Siege s : sieges.values()) {
            if (!s.dim.equals(dim)) continue;
            Optional<RivalCity> c = RivalCityData.get(server).get(s.city).filter(RivalCity::placed);
            if (c.isPresent() && c.get().beyond(x - 0.5, z - 0.5) <= SiegeLock.MARGIN) return c;
        }
        return Optional.empty();
    }

    /** The cities under siege within {@code far} blocks of a spot. */
    public static List<RivalCity> near(ServerLevel level, double x, double z, double far) {
        String dim = level.dimension().location().toString();
        return Sieges.Data.get(level.getServer()).sieges.values().stream().filter(s -> s.dim.equals(dim))
                .flatMap(s -> RivalCityData.get(level.getServer()).get(s.city).filter(RivalCity::placed).stream())
                .filter(c -> c.beyond(x, z) <= far).toList();
    }

    /** Whether the land at a spot is locked. Someone else's claim that reaches into the ground round the city is not: a banner next door freezes nobody's home. */
    public static boolean locked(Level level, BlockPos pos) {
        return at(level, pos.getX() + 0.5, pos.getZ() + 0.5).filter(c -> !elsewhose(level, pos, c)).isPresent();
    }

    /** Whether a spot is claimed by someone other than the city. The city's own land is locked for whoever holds it, too. */
    private static boolean elsewhose(Level level, BlockPos pos, RivalCity c) {
        return Claims.ownerAt(level.getServer(), level.dimension(), pos).filter(o -> !o.equals(new Claimant(Claimant.CITY, c.id()))).isPresent()
                && c.beyond(pos.getX(), pos.getZ()) > 0;
    }

    private static boolean locked(LevelAccessor level, BlockPos pos) {
        return level instanceof Level l && locked(l, pos);
    }

    /** Whether the lock stops {@code who} from changing this spot; a player is told. Creative builders and other code are let be. */
    private static boolean refused(Entity who, LevelAccessor in, BlockPos pos) {
        if (who == null || !(in instanceof Level level)) return false;
        if (who instanceof ServerPlayer p && p.gameMode.isCreative()) return false;
        Optional<RivalCity> c = at(level, pos.getX() + 0.5, pos.getZ() + 0.5);
        // On another's claim beside the city, whoever may build there still may. The claim itself turns the rest away.
        if (c.isPresent() && who instanceof ServerPlayer p && elsewhose(level, pos, c.get()) && Claims.may(p, level.dimension(), pos, ClaimAction.PLACE)) return false;
        if (c.isPresent() && who instanceof ServerPlayer p) Notify.bar(p, Notify.Tone.NOTE, "civ.siege_lock.ground", c.get().name());
        return c.isPresent();
    }

    // ---- the land -----------------------------------------------------------------------------------------------

    private static void broken(BlockEvent.BreakEvent e) {
        if (e.getState().is(Sieges.WAR_BANNER.get())) return; // a banner has rules of its own
        if (refused(e.getPlayer(), e.getLevel(), e.getPos())) e.setCanceled(true);
    }

    private static void placed(BlockEvent.EntityPlaceEvent e) {
        if (e.getPlacedBlock().is(Sieges.WAR_BANNER.get())) return; // refused, with its reason, when it declares
        if (refused(e.getEntity(), e.getLevel(), e.getPos())) e.setCanceled(true);
    }

    /** An axe, a hoe or a shovel would change the block. */
    private static void worked(BlockEvent.BlockToolModificationEvent e) {
        if (!e.isSimulated() && refused(e.getPlayer(), e.getLevel(), e.getPos())) e.setCanceled(true);
    }

    /** Whether using this changes the land. A block is asked about again as it is placed. */
    private static boolean changesLand(Item i) {
        return i instanceof BucketItem || i instanceof FlintAndSteelItem || i instanceof FireChargeItem || i instanceof BoneMealItem || i instanceof EndCrystalItem;
    }

    private static void usedOn(PlayerInteractEvent.RightClickBlock e) {
        if (!(e.getEntity() instanceof ServerPlayer p)) return;
        BlockPos pos = e.getPos();
        BlockState state = e.getLevel().getBlockState(pos);
        boolean blast = state.getBlock() instanceof BedBlock && !BedBlock.canSetSpawn(e.getLevel())
                || state.getBlock() instanceof RespawnAnchorBlock && !RespawnAnchorBlock.canSetSpawn(e.getLevel());
        if (blast && refused(p, e.getLevel(), pos)) e.setUseBlock(TriState.FALSE);
        Direction face = e.getFace() == null ? Direction.UP : e.getFace();
        if (changesLand(e.getItemStack().getItem()) && (refused(p, e.getLevel(), pos) || refused(p, e.getLevel(), pos.relative(face)))) e.setUseItem(TriState.FALSE);
    }

    /** A bucket is not used on a block but in the air, and looks for its own. Water lilies and frogspawn do the same. */
    private static void used(PlayerInteractEvent.RightClickItem e) {
        if (!(e.getEntity() instanceof ServerPlayer p)) return;
        Item i = e.getItemStack().getItem();
        if (!(i instanceof BucketItem) && !(i instanceof net.minecraft.world.item.PlaceOnWaterBlockItem)) return;
        if (Sieges.Data.get(p.server).sieges.isEmpty() || !(p.pick(p.blockInteractionRange(), 1, true) instanceof net.minecraft.world.phys.BlockHitResult hit)
                || hit.getType() == HitResult.Type.MISS) return;
        if (!refused(p, p.level(), hit.getBlockPos()) && !refused(p, p.level(), hit.getBlockPos().relative(hit.getDirection()))) return;
        e.setCanceled(true);
        e.setCancellationResult(net.minecraft.world.InteractionResult.FAIL);
        p.containerMenu.sendAllDataToRemote(); // their client has already poured it
    }

    private static void pushed(PistonEvent.Pre e) {
        if (!(e.getLevel() instanceof Level level) || level.isClientSide || Sieges.Data.get(level.getServer()).sieges.isEmpty()) return;
        boolean stop = locked(level, e.getPos()) || locked(level, e.getFaceOffsetPos());
        if (!stop) {
            var helper = e.getStructureHelper();
            if (helper == null || !helper.resolve()) return;
            for (BlockPos at : helper.getToPush()) stop |= locked(level, at) || locked(level, at.relative(helper.getPushDirection()));
            for (BlockPos at : helper.getToDestroy()) stop |= locked(level, at);
        }
        if (stop) e.setCanceled(true);
    }

    /** Whether water or lava is kept from spreading there: nothing new flows on locked ground, wherever it comes from. */
    public static boolean fluidRefused(Level level, BlockPos to) {
        return locked(level, to);
    }

    /** TNT, crystals, beds and anchors don't go off there at all. A bed or an anchor names no source. */
    private static void lit(ExplosionEvent.Start e) {
        Vec3 at = e.getExplosion().center();
        Entity by = e.getExplosion().getDirectSourceEntity();
        if (by != null && !(by instanceof PrimedTnt) && !(by instanceof MinecartTNT) && !(by instanceof EndCrystal)) return;
        if (at(e.getLevel(), at.x, at.z).isPresent()) e.setCanceled(true);
    }

    /** Any other blast, or one just outside, leaves its blocks standing. */
    private static void burst(ExplosionEvent.Detonate e) {
        if (!e.getAffectedBlocks().isEmpty()) e.getAffectedBlocks().removeIf(pos -> at(e.getLevel(), pos.getX() + 0.5, pos.getZ() + 0.5).isPresent());
    }

    private static void grief(EntityMobGriefingEvent e) {
        if (e.getEntity() instanceof Enemy && locked(e.getEntity().level(), e.getEntity().blockPosition())) e.setCanGrief(false);
    }

    // ---- over the wall ------------------------------------------------------------------------------------------

    /** The wall's foot for someone who would get from one spot to another through or over a besieged city's wall. */
    private static Optional<Vec3> foot(ServerLevel level, Vec3 from, Vec3 to) {
        Optional<RivalCity> c = at(level, to.x, to.z).or(() -> at(level, from.x, from.z));
        if (c.isEmpty() || !Sieges.Geo.of(level.getServer(), c.get()).walled()) return Optional.empty();
        double x = c.get().x() + 0.5, z = c.get().z() + 0.5;
        return SiegeLock.foot(from.x - x, from.z - z, to.x - x, to.z - z, Sieges.Geo.of(level.getServer(), c.get()).line()).map(o -> {
            if (x + o[0] == from.x && z + o[1] == from.z) return from;
            BlockPos at = BlockPos.containing(x + o[0], from.y, z + o[1]);
            level.getChunk(at); // the way there was flown over, so it is loaded or next to it
            return new Vec3(x + o[0], level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, at.getX(), at.getZ()), z + o[1]);
        });
    }

    private static void pearl(EntityTeleportEvent.EnderPearl e) {
        ServerPlayer p = e.getPlayer();
        if (p.gameMode.isCreative() || p.level() != e.getPearlEntity().level()) return;
        foot(p.serverLevel(), p.position(), e.getTarget()).ifPresent(at -> {
            e.setTargetX(at.x);
            e.setTargetY(at.y);
            e.setTargetZ(at.z);
            Notify.bar(p, Notify.Tone.NOTE, "civ.siege_lock.pearl");
        });
    }

    private static void chorus(EntityTeleportEvent.ChorusFruit e) {
        if (e.getEntityLiving() instanceof ServerPlayer p && !p.gameMode.isCreative() && foot(p.serverLevel(), p.position(), e.getTarget()).isPresent()) e.setCanceled(true);
    }

    /** Until when somebody's own wings are shut, whom a net or a roof stopped. */
    private static final ServerScoped<java.util.Map<UUID, Long>> folded = ServerScoped.perPlayer(java.util.HashMap::new); // memory-only: a few seconds

    /** A creature's own wings open over a siege only while the assault is on, when the city answers them ({@link Crossers}). */
    private static boolean shut(ServerPlayer p) {
        if (p.level().getGameTime() < folded.get().getOrDefault(p.getUUID(), 0L)) return true;
        return at(p.level(), p.getX(), p.getZ()).filter(c -> !(Sieges.nights().containsKey(c.id()) && Sieges.on(p.server, c.id()).filter(s -> s.fighting() && Storm.on(p.server, s)).isPresent())).isPresent();
    }

    /** Shuts a player's own wings for some ticks and pushes them. */
    static void foldWings(ServerPlayer p, int ticks, Vec3 push) {
        folded.get().put(p.getUUID(), p.level().getGameTime() + ticks);
        if (on.get().add(p.getUUID())) Net.send(p, new SiegeGroundPayload(true));
        dev.primordia.neoforge.form.Wings.act(p, dev.primordia.neoforge.form.Wings.FOLD);
        p.setDeltaMovement(push);
        p.hurtMarked = true;
        dropped.get().add(p.getUUID());
    }

    /** An elytra closes at the edge of the locked ground, and so do a creature's own wings until the assault. */
    private static void flight(PlayerTickEvent.Post e) {
        if (!(e.getEntity() instanceof ServerPlayer p) || p.tickCount % LOOK != 0 && !p.isFallFlying()) return;
        bar(p);
        if (p.onGround()) dropped.get().remove(p.getUUID());
        boolean here = !p.gameMode.isCreative() && !p.isSpectator() && at(p.level(), p.getX(), p.getZ()).isPresent();
        boolean shut = here && shut(p);
        if (shut ? on.get().add(p.getUUID()) : on.get().remove(p.getUUID())) Net.send(p, new SiegeGroundPayload(shut));
        if (!here || !p.isFallFlying()) return;
        p.stopFallFlying();
        p.setDeltaMovement(0, Math.min(0, p.getDeltaMovement().y), 0);
        p.hurtMarked = true;
        dropped.get().add(p.getUUID());
        Notify.bar(p, Notify.Tone.NOTE, "civ.siege_lock.glide");
    }

    /** Where a player last was on one side of a big city's quay or drop. */
    private record Stood(UUID city, boolean inside, Vec3 at) {}

    private static final ServerScoped<java.util.Map<UUID, Stood>> stood = ServerScoped.perPlayer(java.util.HashMap::new); // memory-only: known again a quarter of a second later

    /**
     * A big city's quay and its drop have no wall, and a siege isn't won across them: they are barred while it is on. Whoever swims,
     * climbs or sails over that edge is set back where they last stood, on whichever side that was.
     */
    private static void bar(ServerPlayer p) {
        RivalCity c = p.gameMode.isCreative() || p.isSpectator() || !p.isAlive() ? null : at(p.level(), p.getX(), p.getZ()).orElse(null);
        Walls walls = c == null ? null : Sieges.Geo.of(p.server, c).line();
        if (walls == null || !walls.keep()) {
            stood.get().remove(p.getUUID());
            return;
        }
        double dx = p.getX() - (c.x() + 0.5), dz = p.getZ() - (c.z() + 0.5);
        Stood was = stood.get().get(p.getUUID());
        boolean inside = walls.out(dx, dz) < 1;
        if (was != null && was.city.equals(c.id()) && was.inside != inside && walls.barred(dx, dz) && was.at.distanceTo(p.position()) < SET_BACK) {
            p.stopRiding();
            p.teleportTo(was.at.x, was.at.y, was.at.z);
            Notify.bar(p, Notify.Tone.NOTE, "civ.siege_lock.quay", c.name());
            return;
        }
        stood.get().put(p.getUUID(), new Stood(c.id(), inside, p.position()));
    }

    public static void forTestsBar(ServerPlayer p) {
        bar(p);
    }

    /** Further than this in a quarter of a second is no walk but a journey: a bed, a command, a death. */
    private static final double SET_BACK = 16;

    /** Whoever was brought down lands unhurt, unless they still came down past the wall. */
    private static void landed(LivingFallEvent e) {
        if (!(e.getEntity() instanceof ServerPlayer p) || !dropped.get().remove(p.getUUID())) return;
        Optional<RivalCity> c = at(p.level(), p.getX(), p.getZ());
        if (c.isEmpty() || SiegeLock.side(p.getX() - (c.get().x() + 0.5), p.getZ() - (c.get().z() + 0.5), Walls.of(c.get().ground(), c.get().size())) == SiegeLock.Side.OUTSIDE) e.setCanceled(true);
    }

    // ---- the Wither ---------------------------------------------------------------------------------------------

    /** One can't be made there, by hand or by a dispenser. */
    private static void witherMade(EntityJoinLevelEvent e) {
        if (e.getEntity() instanceof WitherBoss w && !e.loadedFromDisk() && w.getInvulnerableTicks() > 0 && at(e.getLevel(), w.getX(), w.getZ()).isPresent()) e.setCanceled(true);
    }

    /** One that wanders in is no part of the siege: it can't fell the city's people for anyone. */
    private static void witherHurts(LivingIncomingDamageEvent e) {
        if (e.getSource().getEntity() instanceof WitherBoss && RivalCityWorld.cityOf(e.getEntity()).isPresent()
                && at(e.getEntity().level(), e.getEntity().getX(), e.getEntity().getZ()).isPresent()) e.setCanceled(true);
    }
}
