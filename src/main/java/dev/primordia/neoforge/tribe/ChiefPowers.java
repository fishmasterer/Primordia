package dev.primordia.neoforge.tribe;

import dev.primordia.core.claim.Claimant;
import dev.primordia.core.claim.Relation;
import dev.primordia.core.lineage.LineageRules;
import dev.primordia.core.stage.Stage;
import dev.primordia.core.tribe.ChiefPower;
import dev.primordia.core.tribe.RivalTribe;
import dev.primordia.core.tribe.Tribe;
import dev.primordia.neoforge.PrimordiaConfig;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.claim.Claims;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.form.Forms;
import dev.primordia.neoforge.network.TribeHudPayload;
import dev.primordia.neoforge.stage.Lineage;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import dev.primordia.neoforge.wild.events.WildEventDirector;
import it.unimi.dsi.fastutil.ints.IntList;
import dev.primordia.neoforge.weapon.WeaponBlows;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.projectile.FireworkRocketEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.FireworkExplosion;
import net.minecraft.world.item.component.Fireworks;
import net.minecraft.world.level.block.CaveVines;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.SweetBerryBushBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * The chief's two powers in the world ({@link ChiefPower}): asked for on the order wheel, checked and carried out here.
 * Only the chief of a tribe that is not yet a town has them. A power that finds nothing to do says why and is not
 * spent. None of them breaks or places a block, and none touches another player or what is theirs.
 */
public final class ChiefPowers {
    private ChiefPowers() {}

    private static final int PERIOD = 5;
    /** Marks a giant the snare is killing, so its fall pays no DNA ({@link #tookGiant}). */
    private static final String TAG_SNARED = "PrimordiaSnared";

    private record Rain(ServerLevel level, BlockPos at, long until) {}

    private static final class Snare {
        final ServerLevel level;
        final Vec3 at;
        final UUID chief;
        final long until;
        final Set<UUID> caught = new HashSet<>();

        Snare(ServerLevel level, Vec3 at, UUID chief, long until) {
            this.level = level;
            this.at = at;
            this.chief = chief;
            this.until = until;
        }
    }

    private record Helper(UUID tribe, long until) {}

    private static final ServerScoped<List<Rain>> RAINS = ServerScoped.of(() -> new ArrayList<>()); // memory-only: ten seconds of drops
    private static final ServerScoped<List<Snare>> SNARES = ServerScoped.of(() -> new ArrayList<>()); // memory-only: a minute's trap
    private static final ServerScoped<Map<UUID, Helper>> HELPERS = ServerScoped.of(() -> new HashMap<>()); // memory-only: a minute and a half of help

    static void register() {
        WorldClock.every(PERIOD, ChiefPowers::tick);
    }

    // ---- who has which ----------------------------------------------------------------------------------------

    /** The power of this kind that {@code p} has as the chief of {@code t}. */
    public static ChiefPower power(ServerPlayer p, Tribe t, ChiefPower.Kind kind) {
        if (kind == ChiefPower.Kind.PATH) return ChiefPower.path(t.copy().effectiveStyle());
        return ChiefPower.diet(Lineage.rows(p).stream().filter(r -> r.stage().equals(Stage.TIDE_POOL)).map(LineageRules.Row::mark).findFirst(),
                t.copy().diet());
    }

    /** The tribe {@code p} may use the powers for: one they lead, in the Tribe stage, before it is a town. */
    private static Optional<Tribe> tribe(ServerPlayer p) {
        if (!PrimordiaConfig.CHIEF_POWERS.get() || !Stage.TRIBE.equals(Forms.get(p).stage())) return Optional.empty();
        return Tribes.ledBy(p).filter(t -> TownSavedData.get(p.server).get(t.id()).isEmpty());
    }

    /** What the order wheel and the Totem screen show {@code p}. */
    public static TribeHudPayload.Powers view(ServerPlayer p) {
        return tribe(p).map(t -> {
            ChiefPower.Used u = TribeCards.powers(p.server, p.getUUID());
            long day = WorldClock.day(p.server);
            return new TribeHudPayload.Powers(power(p, t, ChiefPower.Kind.DIET).id(), u.mayUse(ChiefPower.Kind.DIET, day),
                    power(p, t, ChiefPower.Kind.PATH).id(), u.mayUse(ChiefPower.Kind.PATH, day));
        }).orElse(TribeHudPayload.Powers.NONE);
    }

    /** The chief uses one of the two. Returns whether it did something, which is what spends it for the day. */
    public static boolean use(ServerPlayer p, ChiefPower.Kind kind) {
        Optional<Tribe> led = tribe(p);
        if (led.isEmpty()) return refuse(p, "only_the_chief");
        if (dev.primordia.neoforge.arena.ArenaLevel.borrowed(p.level())) return refuse(p, "arena");
        Tribe t = led.get();
        ChiefPower power = power(p, t, kind);
        long day = WorldClock.day(p.server);
        ChiefPower.Used used = TribeCards.powers(p.server, p.getUUID());
        if (!used.mayUse(kind, day)) return refuse(p, "spent", name(power));
        boolean done = switch (power) {
            case RIPENING_RAIN -> rain(p, t);
            case SEAS_BOUNTY -> sea(p, t);
            case PIT_SNARE -> snare(p, t);
            case SKY_BLOSSOMS -> blossoms(p, t);
            case WILD_KIN -> wildKin(p, t);
            case EMBER_POTS -> embers(p, t);
        };
        if (done) TribeCards.get(p.server).putPowers(p.getUUID(), used.used(kind, day));
        return done;
    }

    private static net.minecraft.network.chat.Component name(ChiefPower power) {
        return net.minecraft.network.chat.Component.translatable("primordia.ui.chief_power." + power.id());
    }

    private static boolean refuse(ServerPlayer p, String why, Object... args) {
        Notify.bar(p, Notify.Tone.NOTE, "tribe.chief_powers." + why, args);
        return false;
    }

    private static boolean did(ServerPlayer p, ChiefPower power, Object... args) {
        Notify.news(p, Notify.Tone.NEWS, "tribe.chief_powers." + power.id(), args);
        return true;
    }

    private static boolean nearTotem(ServerPlayer p, Tribe t, int range) {
        return Tribes.levelOf(p.server, t) == p.serverLevel() && Tribes.totemPos(t).closerThan(p.blockPosition(), range);
    }

    private static Iterable<BlockPos> land(BlockPos totem) {
        int r = ChiefPower.LAND_RANGE, h = ChiefPower.LAND_HEIGHT;
        return BlockPos.betweenClosed(totem.offset(-r, -h, -r), totem.offset(r, h, r));
    }

    // ---- Tide Pool: Ripening Rain, Sea's Bounty, Pit Snare ---------------------------------------------------------

    /** The plant grown to where a gatherer would harvest it, or null if it is not an unripe one of those. */
    private static BlockState ripe(ServerLevel level, BlockPos pos, BlockState s) {
        if (TribeGoals.harvestValue(level, pos, s) > 0) return null;
        BlockState grown = s.getBlock() instanceof CropBlock crop ? crop.getStateForAge(crop.getMaxAge())
                : s.getBlock() instanceof SweetBerryBushBlock ? s.setValue(SweetBerryBushBlock.AGE, SweetBerryBushBlock.MAX_AGE)
                : s.hasProperty(CaveVines.BERRIES) ? s.setValue(CaveVines.BERRIES, true) : null;
        return grown != null && TribeGoals.harvestValue(level, pos, grown) > 0 ? grown : null;
    }

    private static boolean rain(ServerPlayer p, Tribe t) {
        if (!nearTotem(p, t, ChiefPower.HOME_RANGE)) return refuse(p, "near_totem", ChiefPower.HOME_RANGE);
        ServerLevel level = p.serverLevel();
        BlockPos totem = Tribes.totemPos(t);
        Claimant ours = new Claimant(Claimant.SETTLEMENT, t.id());
        List<BlockPos> plants = new ArrayList<>();
        for (BlockPos at : land(totem))
            if (ripe(level, at, level.getBlockState(at)) != null
                    && Claims.ownerAt(p.server, level.dimension(), at).map(ours::equals).orElse(true)) plants.add(at.immutable());
        if (plants.isEmpty()) return refuse(p, "nothing_to_ripen");
        plants.sort(Comparator.comparingDouble(at -> at.distSqr(totem)));
        int n = 0;
        for (BlockPos at : plants) {
            if (n >= ChiefPower.RAIN_PLANTS) break;
            BlockState grown = ripe(level, at, level.getBlockState(at)); // a neighbour's growth may have changed it
            if (grown == null) continue;
            level.setBlock(at, grown, net.minecraft.world.level.block.Block.UPDATE_ALL);
            level.sendParticles(ParticleTypes.HAPPY_VILLAGER, at.getX() + 0.5, at.getY() + 0.6, at.getZ() + 0.5, 4, 0.3, 0.3, 0.3, 0);
            n++;
        }
        TribeGoals.USED.get().remove(t.id()); // the foraging spots are fresh again
        RAINS.get().add(new Rain(level, totem, level.getGameTime() + ChiefPower.RAIN_TICKS));
        sound(level, Vec3.atCenterOf(totem), SoundEvents.LIGHTNING_BOLT_THUNDER, 2f, 0.9f);
        return did(p, ChiefPower.RIPENING_RAIN, n);
    }

    private static boolean sea(ServerPlayer p, Tribe t) {
        if (!nearTotem(p, t, ChiefPower.HOME_RANGE)) return refuse(p, "near_totem", ChiefPower.HOME_RANGE);
        ServerLevel level = p.serverLevel();
        BlockPos totem = Tribes.totemPos(t), water = null;
        int open = 0;
        for (BlockPos at : land(totem)) {
            var fluid = level.getFluidState(at);
            if (!fluid.is(FluidTags.WATER) || !fluid.isSource() || !level.getBlockState(at.above()).isAir() || !level.canSeeSky(at.above())) continue;
            open++;
            if (water == null || at.distSqr(totem) < water.distSqr(totem)) water = at.immutable();
        }
        if (open < ChiefPower.SEA_WATER) return refuse(p, "no_open_water");
        // Ashore: the nearest firm ground by that water with room above it, or the water itself if there is none.
        BlockPos shore = BlockPos.findClosestMatch(water, 4, 2, at -> level.getBlockState(at).isAir() && level.getFluidState(at.below()).isEmpty()
                && level.getBlockState(at.below()).isFaceSturdy(level, at.below(), net.minecraft.core.Direction.UP)).map(BlockPos::immutable).orElse(water.above());
        Vec3 from = Vec3.atCenterOf(water).add(0, 1, 0), over = Vec3.atCenterOf(shore);
        for (int i = 0; i < ChiefPower.SEA_FISH; i++) {
            ItemEntity fish = new ItemEntity(level, over.x, over.y + 0.5, over.z, new ItemStack(i % 2 == 0 ? Items.COD : Items.SALMON),
                    level.random.nextGaussian() * 0.03, 0.25, level.random.nextGaussian() * 0.03);
            fish.setDefaultPickUpDelay();
            level.addFreshEntity(fish);
        }
        particles(level, ParticleTypes.SPLASH, from, 160, 1.5, 0.8);
        particles(level, ParticleTypes.CLOUD, from, 20, 1, 0.5);
        sound(level, from, SoundEvents.PLAYER_SPLASH_HIGH_SPEED, 1.5f, 0.6f);
        int stored = Tribes.storeFood(p.server, t.id(), ChiefPower.SEA_FOOD);
        return did(p, ChiefPower.SEAS_BOUNTY, Math.max(0, stored));
    }

    private static boolean snare(ServerPlayer p, Tribe t) {
        if (!nearTotem(p, t, ChiefPower.SNARE_HOME_RANGE)) return refuse(p, "near_totem", ChiefPower.SNARE_HOME_RANGE);
        ServerLevel level = p.serverLevel();
        if (Claims.ownerAt(p.server, level.dimension(), p.blockPosition())
                .filter(o -> Claims.relation(p.server, p.getUUID(), o) != Relation.MEMBER).isPresent()) return refuse(p, "not_your_land");
        SNARES.get().add(new Snare(level, p.position(), p.getUUID(), level.getGameTime() + ChiefPower.SNARE_TICKS));
        sound(level, p.position(), SoundEvents.TRIPWIRE_ATTACH, 1f, 0.6f);
        return did(p, ChiefPower.PIT_SNARE, ChiefPower.SNARE_CATCH, ChiefPower.SNARE_TICKS / 20);
    }

    /** What a snare takes: wild creatures and night prowlers, never what belongs to anyone, an apex or an event's own. */
    private static boolean snares(CreatureEntity c) {
        if (!c.isAlive() || FoodThieves.isThief(c) || RivalCamps.isRivals(c) || RivalRaids.isRaider(c)) return false;
        if (NightProwlers.isProwler(c)) return true;
        return wild(c) && !(c.isGiant() && dev.primordia.neoforge.civ.vehicle.GiantSongs.town(c) != null);
    }

    private static boolean wild(CreatureEntity c) {
        return c.isAlive() && !c.isTame() && c.groupOwner().isEmpty() && !c.isApex() && !WildEventDirector.isEventCreature(c)
                && !RivalCamps.isRivals(c) && !dev.primordia.neoforge.tidepool.TidePool.isMicroSwimmer(c);
    }

    /** Whether this giant is falling to a snare's one blow: it leaves what giants leave, and pays no DNA. */
    public static boolean tookGiant(Entity e) {
        return e instanceof CreatureEntity c && c.isGiant() && c.getPersistentData().getBoolean(TAG_SNARED);
    }

    private static boolean spring(MinecraftServer server, Snare s) {
        ServerPlayer chief = server.getPlayerList().getPlayer(s.chief);
        if (chief == null || s.level.getGameTime() >= s.until) return false;
        int r = ChiefPower.SNARE_RADIUS;
        for (CreatureEntity c : s.level.getEntitiesOfClass(CreatureEntity.class, new AABB(s.at, s.at).inflate(r, 3, r),
                c -> !s.caught.contains(c.getUUID()) && c.position().subtract(s.at).horizontalDistance() <= r && snares(c))) {
            s.caught.add(c.getUUID());
            if (!dev.primordia.neoforge.apexmove.ApexPowers.handled(c)) { // an apex's move just had hold of it
                c.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, ChiefPower.SNARE_HOLD_TICKS, 6));
                c.getNavigation().stop();
            }
            particles(s.level, ParticleTypes.CRIT, c.position().add(0, 0.5, 0), 16, 0.5, 0.3);
            sound(s.level, c.position(), SoundEvents.TRIPWIRE_CLICK_ON, 1f, 0.6f);
            c.invulnerableTime = 0;
            if (c.isGiant()) {
                c.getPersistentData().putBoolean(TAG_SNARED, true);
                c.hurt(new WeaponBlows.ByOtherMeans(s.level.damageSources().playerAttack(chief)), c.getMaxHealth() * 20);
                c.getPersistentData().remove(TAG_SNARED); // something spared it: a later kill is an honest one
            } else c.hurt(new WeaponBlows.ByOtherMeans(s.level.damageSources().playerAttack(chief)), ChiefPower.SNARE_DAMAGE);
            if (s.caught.size() >= ChiefPower.SNARE_CATCH) return false;
        }
        for (int i = 0; i < 12; i++) {
            double a = i * Math.PI / 6 + s.level.getGameTime() * 0.02;
            s.level.sendParticles(ParticleTypes.CRIT, s.at.x + Math.cos(a) * r, s.at.y + 0.15, s.at.z + Math.sin(a) * r, 1, 0, 0, 0, 0);
        }
        return true;
    }

    // ---- Creature: Sky Blossoms, Wild Kin, Ember Pots ------------------------------------------------------------------

    private static boolean here(ServerLevel level, RivalTribe r, Vec3 at, double range) {
        return r.placed() && r.camp().dim().equals(level.dimension().location().toString())
                && Vec3.atCenterOf(RivalCamps.campPos(r)).closerThan(at, range);
    }

    private static boolean blossoms(ServerPlayer p, Tribe t) {
        ServerLevel level = p.serverLevel();
        List<RivalTribe> near = Rivals.of(p.server, t.id()).stream().filter(r -> here(level, r, p.position(), ChiefPower.BLOSSOM_RANGE + 1)).toList();
        Optional<RivalTribe> rival = near.stream().filter(r -> !r.won()).findFirst();
        if (rival.isEmpty()) return near.isEmpty() ? refuse(p, "no_rival_totem") : refuse(p, "already_friends", near.get(0).name());
        RivalTribe r = rival.get();
        BlockPos sky = RivalCamps.campPos(r).above(8);
        for (int i = 0; i < 3; i++) {
            ItemStack rocket = new ItemStack(Items.FIREWORK_ROCKET);
            rocket.set(DataComponents.FIREWORKS, new Fireworks(1, List.of(new FireworkExplosion(FireworkExplosion.Shape.LARGE_BALL,
                    IntList.of(i == 0 ? 0xF2A7C3 : i == 1 ? 0xE9C46A : 0x5CE1CF), IntList.of(0xF1EBDD), true, false))));
            double a = i * Math.PI * 2 / 3;
            level.addFreshEntity(new FireworkRocketEntity(level, sky.getX() + 0.5 + Math.cos(a) * 2, sky.getY(), sky.getZ() + 0.5 + Math.sin(a) * 2, rocket));
        }
        Rivals.blossoms(p.server, r);
        return did(p, ChiefPower.SKY_BLOSSOMS, r.name());
    }

    private static boolean wildKin(ServerPlayer p, Tribe t) {
        ServerLevel level = p.serverLevel();
        List<CreatureEntity> near = new ArrayList<>(level.getEntitiesOfClass(CreatureEntity.class, p.getBoundingBox().inflate(ChiefPower.KIN_RANGE),
                c -> wild(c) && c.aboard() == null && !c.isGiant() && !c.isBaby() && !c.isHelping()));
        if (near.isEmpty()) return refuse(p, "no_wild_near", ChiefPower.KIN_RANGE);
        near.sort(Comparator.comparingDouble(c -> c.distanceToSqr(p)));
        List<CreatureEntity> come = near.subList(0, Math.min(ChiefPower.KIN_COUNT, near.size()));
        for (CreatureEntity c : come) {
            if (c.getTarget() != null) c.setTarget(null);
            c.helpFight(p, ChiefPower.KIN_TICKS);
            HELPERS.get().put(c.getUUID(), new Helper(t.id(), level.getServer().overworld().getGameTime() + ChiefPower.KIN_TICKS));
            particles(level, ParticleTypes.HEART, c.position().add(0, c.getBbHeight() + 0.3, 0), 3, 0.3, 0.2);
        }
        return did(p, ChiefPower.WILD_KIN, come.size(), ChiefPower.KIN_TICKS / 20);
    }

    /** Whether this wild creature is helping that tribe's chief now, so it plays in its band. */
    static boolean helps(CreatureEntity c, UUID tribe) {
        Helper h = HELPERS.get().get(c.getUUID());
        return h != null && c.isHelping() && h.tribe.equals(tribe) && c.getServer() != null && c.getServer().overworld().getGameTime() < h.until;
    }

    private static boolean embers(ServerPlayer p, Tribe t) {
        ServerLevel level = p.serverLevel();
        if (!(p.pick(ChiefPower.EMBER_REACH, 1, false) instanceof BlockHitResult aim) || aim.getType() != HitResult.Type.BLOCK)
            return refuse(p, "aim_at_ground", ChiefPower.EMBER_REACH);
        Vec3 at = aim.getLocation();
        Map<UUID, RivalTribe> foes = new HashMap<>();
        for (RivalTribe r : Rivals.of(p.server, t.id())) if (!r.won()) foes.put(r.id(), r);
        Set<UUID> hit = new HashSet<>();
        List<CreatureEntity> burnt = level.getEntitiesOfClass(CreatureEntity.class, new AABB(at, at).inflate(ChiefPower.EMBER_RADIUS), c -> c.isAlive()
                && c.position().closerThan(at, ChiefPower.EMBER_RADIUS)
                && RivalCamps.rivalOf(c).map(foes::containsKey).orElseGet(() -> NightProwlers.isProwler(c)));
        for (CreatureEntity c : burnt) RivalCamps.rivalOf(c).ifPresent(hit::add);
        List<RivalTribe> alight = foes.values().stream().filter(r -> r.totemStanding() && here(level, r, at, ChiefPower.EMBER_RADIUS)).toList();
        alight.forEach(r -> hit.add(r.id()));
        if (burnt.isEmpty() && alight.isEmpty()) return refuse(p, "nothing_to_burn");

        particles(level, ParticleTypes.FLAME, at.add(0, 0.5, 0), 120, 3, 0.6);
        particles(level, ParticleTypes.LAVA, at.add(0, 0.5, 0), 24, 2, 0.3);
        sound(level, at, SoundEvents.FIRECHARGE_USE, 1.2f, 0.7f);
        for (CreatureEntity c : burnt) {
            c.invulnerableTime = 0;
            c.hurt(new WeaponBlows.ByOtherMeans(level.damageSources().playerAttack(p)), RivalCamps.isChief(c) ? ChiefPower.EMBER_CHIEF_DAMAGE : ChiefPower.EMBER_DAMAGE);
            if (c.isAlive()) c.igniteForSeconds(ChiefPower.EMBER_BURN_SECONDS);
        }
        RivalSavedData data = RivalSavedData.get(p.server);
        for (UUID id : hit) {
            TribeTools.STRUCK.get().put(id, p.server.overworld().getGameTime());
            RivalCamps.endTruce(id);
            RivalMusic.struck(p, id);
            // Each step reads the rival again: a guard's death, or the Totem's fall, has already changed it.
            boolean totem = alight.stream().anyMatch(r -> r.id().equals(id));
            if (totem) data.get(id).filter(r -> !r.won()).ifPresent(r -> data.put(r.paid(ChiefPower.EMBER_FOOD)));
            data.get(id).filter(r -> !r.won()).ifPresent(r -> Rivals.apply(p.server, r, new RivalTribe.Outcome(r, ChiefPower.EMBER_METER, 0), ""));
            if (totem) data.get(id).filter(r -> !r.won() && r.totemStanding()).ifPresent(r -> TribeTools.damageTotem(level, r, ChiefPower.EMBER_TOTEM));
        }
        return did(p, ChiefPower.EMBER_POTS);
    }

    // ---- over time --------------------------------------------------------------------------------------------

    private static void tick(MinecraftServer server) {
        for (Iterator<Rain> i = RAINS.get().iterator(); i.hasNext(); ) {
            Rain r = i.next();
            if (r.level.getGameTime() >= r.until) { i.remove(); continue; }
            r.level.sendParticles(ParticleTypes.FALLING_WATER, r.at.getX() + 0.5, r.at.getY() + 9, r.at.getZ() + 0.5, 60, 8, 1, 8, 0);
        }
        SNARES.get().removeIf(s -> !spring(server, s));
        if (!HELPERS.get().isEmpty()) {
            long now = server.overworld().getGameTime();
            HELPERS.get().values().removeIf(h -> now >= h.until);
        }
    }

    /** For tests: the snares and helpers act now. */
    public static void forTestsTick(MinecraftServer server) { tick(server); }

    private static void particles(ServerLevel level, ParticleOptions what, Vec3 at, int n, double wide, double tall) {
        level.sendParticles(what, at.x, at.y, at.z, n, wide, tall, wide, 0.05);
    }

    private static void sound(ServerLevel level, Vec3 at, SoundEvent what, float volume, float pitch) {
        level.playSound(null, at.x, at.y, at.z, what, SoundSource.PLAYERS, volume, pitch);
    }
}
