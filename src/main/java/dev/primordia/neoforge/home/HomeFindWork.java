package dev.primordia.neoforge.home;

import dev.primordia.core.companion.Abilities;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.home.HomeFindBook;
import dev.primordia.core.home.HomeFindShapes;
import dev.primordia.core.home.HomeFinds;
import dev.primordia.core.home.HomeFinds.Kind;
import dev.primordia.core.part.PartTiers;
import dev.primordia.core.progress.CreatureGoals;
import dev.primordia.core.progress.StageGoals;
import dev.primordia.core.progress.UnlockRule;
import dev.primordia.core.social.Reputation;
import dev.primordia.core.wild.HerdNestRules;
import dev.primordia.core.wild.events.EventCreatureRules;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.data.Evolution;
import dev.primordia.neoforge.data.PartDataLoader;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.entity.Mights;
import dev.primordia.neoforge.entity.Nests;
import dev.primordia.neoforge.faction.Relations;
import dev.primordia.neoforge.form.Forms;
import dev.primordia.neoforge.progress.LoopGoals;
import dev.primordia.neoforge.progress.Progression;
import dev.primordia.neoforge.progress.WildSpawns;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.level.BlockEvent;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * What players do at the finds on the home world (rules in {@link HomeFinds}): finding one, digging a bone field's
 * ribs and skull, calling at an empty nest, the crashed ship's plates, hatch and console, and creeping past the giant
 * at a heap. Guards are an encounter, not residents: they wake for a player who hasn't settled the find, are never
 * saved, and are refused when they load. Every line pays once for each player at each find.
 */
public final class HomeFindWork {
    private HomeFindWork() {}

    /** A guard's find, in its persistent data. Guards are refused when they load: nothing of them is saved. */
    static final String GUARD = "PrimordiaHomeGuard";
    private static final ResourceLocation TOUGHER = ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "home_guard");
    /** A player's first empty nest is kept under this key. */
    static final String NESTS = "~nests";

    static void register() {
        NeoForge.EVENT_BUS.addListener(HomeFindWork::struck);
        NeoForge.EVENT_BUS.addListener(HomeFindWork::founding);
        NeoForge.EVENT_BUS.addListener((EntityJoinLevelEvent e) -> {
            if (e.getEntity() instanceof CreatureEntity c && c.getPersistentData().contains(GUARD) && !c.isTame() && !owned(c)) e.setCanceled(true);
        });
        NeoForge.EVENT_BUS.addListener(HomeFindWork::died);
        NeoForge.EVENT_BUS.addListener(HomeFindWork::hurt);
        WorldClock.everyPlayer(20, HomeFindWork::second);
        WorldClock.every(10, HomeFindWork::tick);
    }

    static HomeFindsData data(MinecraftServer server) {
        return HomeFindsData.get(server);
    }

    static int bits(ServerPlayer p, String key) {
        return data(p.server).get().player(key, p.getUUID());
    }

    static void mark(ServerPlayer p, String key, int bit) {
        data(p.server).update(b -> b.mark(key, p.getUUID(), bit));
    }

    /** The tribe a player belongs to, if any. */
    static Optional<UUID> tribeOf(ServerPlayer p) {
        return dev.primordia.neoforge.tribe.Tribes.teamTribe(p).map(dev.primordia.core.tribe.Tribe::id);
    }

    // ---- live encounters ------------------------------------------------------------------------------------------

    /** Guards awake at a find, or an empty nest's straggler and its hunters, or a heap's giant. */
    static final class Encounter {
        final String key;
        final Kind kind;
        final ServerLevel level;
        final BlockPos centre;
        final List<CreatureEntity> guards = new ArrayList<>();
        @Nullable UUID alpha;
        final Set<UUID> takers = new HashSet<>();
        boolean struck, settled;
        final long started;
        // the empty nest
        @Nullable UUID caller;
        @Nullable CreatureEntity straggler;
        int phase;
        long huntersAt = -1;
        @Nullable Genome stragglerBody;
        // the heap
        long stirredAt = -1, nextStir;
        boolean awake;
        long calmSince = -1;
        @Nullable BlockPos bed;
        // the old camp
        @Nullable UUID tribe;
        @Nullable dev.primordia.core.tribe.MusicRules.Instrument call;
        boolean callTried;
        final Set<UUID> fled = new HashSet<>();
        final Map<UUID, Long> fledAt = new HashMap<>();

        Encounter(String key, Kind kind, ServerLevel level, BlockPos centre) {
            this.key = key;
            this.kind = kind;
            this.level = level;
            this.centre = centre;
            this.started = level.getGameTime();
        }

        void own(CreatureEntity c) {
            c.getPersistentData().putString(GUARD, key);
            c.setPersistenceRequired();
            guards.add(c);
        }

        boolean holds(CreatureEntity c) {
            return guards.contains(c) || c == straggler;
        }
    }

    private static final ServerScoped<Map<String, Encounter>> live = ServerScoped.of(HashMap::new); // memory-only: guards are never saved
    /** When the last encounter at a find ended, so late-comers wait two minutes. */
    private static final ServerScoped<Map<String, Long>> ended = ServerScoped.of(HashMap::new); // memory-only: two minutes long

    static boolean owned(CreatureEntity c) {
        Encounter e = live.get().get(c.getPersistentData().getString(GUARD));
        return e != null && e.holds(c);
    }

    @Nullable
    static Encounter encounterOf(CreatureEntity c) {
        if (!c.getPersistentData().contains(GUARD)) return null;
        Encounter e = live.get().get(c.getPersistentData().getString(GUARD));
        return e != null && e.holds(c) ? e : null;
    }

    /** Whether a creature is one of a find's guards (or its straggler or giant): never led into a pack by an Impress. */
    public static boolean guard(CreatureEntity c) {
        return c.getPersistentData().contains(GUARD);
    }

    private static void end(Encounter e) {
        for (CreatureEntity c : e.guards) gone(c);
        if (e.straggler != null && !e.straggler.isTame()) gone(e.straggler);
        live.get().remove(e.key);
        ended.get().put(e.key, e.level.getGameTime());
    }

    static void poof(CreatureEntity c) {
        gone(c);
    }

    private static void gone(CreatureEntity c) {
        if (!c.isAlive() || c.isRemoved() || c.isTame()) return;
        if (c.level() instanceof ServerLevel l) l.sendParticles(ParticleTypes.POOF, c.getX(), c.getY() + 0.5, c.getZ(), 12, 0.4, 0.4, 0.4, 0.02);
        c.discard();
    }

    private static boolean down(CreatureEntity c) {
        return !c.isAlive() || c.isRemoved() || c.isDowned();
    }

    // ---- finding one ----------------------------------------------------------------------------------------------

    /** Once a second for each player: finds they come upon, and guards that wake for them. */
    static void second(ServerPlayer p) {
        if (p.isSpectator() || !Forms.isEvolved(p)) return;
        ServerLevel level = p.serverLevel();
        for (HomeFindsWorld.Placed f : HomeFindsWorld.near(level, p.getBlockX(), p.getBlockZ(), HomeFinds.GIANT_IN)) {
            double d = f.distance(p.getX(), p.getZ());
            if (f.kind() == Kind.OLD_CAMP) {
                HomeCamps.near(p, level, f, d);
                continue;
            }
            if (!f.kind().creature()) continue;
            int bits = bits(p, f.key());
            if (f.kind().layer != HomeFinds.Layer.LAND) {
                HomeHollows.near(p, level, f, d, bits);
                continue;
            }
            if (!HomeFinds.has(bits, HomeFinds.FOUND_BIT) && d <= f.kind().radius + 2) {
                found(p, f);
                bits |= HomeFinds.FOUND_BIT;
            }
            switch (f.kind()) {
                case BONE_FIELD, CRASHED_SHIP -> {
                    if (d <= HomeFinds.WAKE && !HomeFinds.has(bits, HomeFinds.SETTLED_BIT)) guarded(p, level, f);
                }
                case BONE_HEAP -> HomeHeaps.near(p, level, f, d);
                default -> {}
            }
        }
    }

    static void found(ServerPlayer p, HomeFindsWorld.Placed f) {
        mark(p, f.key(), HomeFinds.FOUND_BIT);
        Progression.giveDna(p, HomeFinds.FOUND, "found a " + f.kind().id().replace('_', ' '));
        Notify.Toast.of("home_finds").title("home_finds." + f.kind().id()).detail(Notify.text("home_finds." + f.kind().id() + ".is")).icon(icon(f.kind())).send(p);
        p.serverLevel().playSound(null, p.blockPosition(), PrimordiaSounds.REWARD_CHIME.get(), SoundSource.PLAYERS, 0.5f, 0.9f);
    }

    private static ItemStack icon(Kind kind) {
        return new ItemStack(switch (kind) {
            case BONE_FIELD, BONE_HEAP -> Items.BONE;
            case EMPTY_NEST -> Items.HAY_BLOCK;
            case CRASHED_SHIP -> Items.IRON_INGOT;
            case OLD_CAMP -> Items.CAMPFIRE;
            case SUNKEN_RIBS, BONE_PIT -> Items.BONE;
            case SHELL_FIELD -> Items.NAUTILUS_SHELL;
            case CHIMNEY_RING -> Items.BASALT;
            case CRYSTAL_CHAMBER -> Items.AMETHYST_SHARD;
            case PAINTED_WALL -> Items.RED_DYE;
        });
    }

    // ---- guards ---------------------------------------------------------------------------------------------------

    /** Each find's guard body, worked out once. */
    private static final ServerScoped<Map<String, Genome>> bodies = ServerScoped.of(HashMap::new); // memory-only: worked out from the land

    /** The species whose herd guards a bone field: the one herd nests there would have. */
    static Genome boneFieldBody(ServerLevel level, HomeFindsWorld.Placed f) {
        return bodies.get().computeIfAbsent(f.key(), k -> WildSpawns.designForSlot(level, f.centre(), f.seed(),
                HerdNestRules.speciesIndex(f.x(), f.z(), WildSpawns.SPECIES_PER_BIOME), false));
    }

    /** The biome's meat-eater that dens in a wreck. */
    static Genome shipBody(ServerLevel level, HomeFindsWorld.Placed f) {
        return bodies.get().computeIfAbsent(f.key(), k -> WildSpawns.designForEvent(level, f.centre(), "runner", "home_ship|" + f.key(), false));
    }

    static String species(Genome g) {
        return g.id().toString();
    }

    /** Friends with a species: Friendly, Allied or bonded. They let you walk in. */
    static boolean friends(ServerPlayer p, String species) {
        if (LoopGoals.bond(p, species) != CreatureGoals.Bond.NONE) return true;
        Reputation.Band band = Relations.band(p, species);
        return band == Reputation.Band.FRIENDLY || band == Reputation.Band.ALLIED;
    }

    /** An unsettled player near a guarded find: friends walk in and are paid; anyone else wakes the guards. */
    static void guarded(ServerPlayer p, ServerLevel level, HomeFindsWorld.Placed f) {
        Genome body = f.kind() == Kind.BONE_FIELD ? boneFieldBody(level, f) : shipBody(level, f);
        if (friends(p, species(body))) {
            settle(p, f, true);
            Notify.bar(p, Notify.Tone.HINT, "home_finds.friends", body.name());
            return;
        }
        if (live.get().containsKey(f.key())) return;
        Long last = ended.get().get(f.key());
        if (last != null && level.getGameTime() - last < HomeFinds.RETURN_TICKS) return;
        wake(level, f, body);
    }

    /** Wakes a find's guards: a bone field's alpha and two of its herd, or three hunters denning in a wreck. */
    static Encounter wake(ServerLevel level, HomeFindsWorld.Placed f, Genome body) {
        Encounter e = new Encounter(f.key(), f.kind(), level, f.centre());
        live.get().put(f.key(), e); // before they join the world, which refuses guards of no encounter
        BlockPos at = home(f);
        int players = unsettledNear(level, f).size();
        double tough = HomeFinds.toughness(Math.max(1, players)) * (f.kind() == Kind.CRASHED_SHIP ? 1.5 : 1);
        for (int i = 0; i < 3; i++) {
            CreatureEntity c = Primordia.CREATURE.get().create(level);
            if (c == null) continue;
            c.setGenome(body);
            BlockPos spot = ground(level, at.getX() + (i - 1) * 3, at.getZ() + (i == 1 ? 2 : -2));
            c.moveTo(spot.getX() + 0.5, spot.getY(), spot.getZ() + 0.5, level.random.nextFloat() * 360, 0);
            c.finalizeSpawn(level, level.getCurrentDifficultyAt(spot), MobSpawnType.EVENT, null);
            if (i == 0) {
                c.setRank(StageGoals.Rank.ALPHA);
                e.alpha = c.getUUID();
            }
            toughen(c, tough);
            e.own(c);
            level.addFreshEntity(c);
        }
        level.playSound(null, at, SoundEvents.WOLF_GROWL, SoundSource.HOSTILE, 2.0f, 0.6f);
        return e;
    }

    /** Where a find's guards stand: by the skull, or in the hull by the hatch. */
    static BlockPos home(HomeFindsWorld.Placed f) {
        for (HomeFindsWorld.At a : HomeFindsWorld.works(f))
            if (a.work().look() == HomeFindShapes.Look.SKULL || a.work().look() == HomeFindShapes.Look.HATCH) return a.pos();
        return f.centre();
    }

    static BlockPos ground(ServerLevel level, int x, int z) {
        return new BlockPos(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z), z);
    }

    static void toughen(CreatureEntity c, double k) {
        if (k == 1) return;
        for (var attr : List.of(Attributes.MAX_HEALTH, Attributes.ATTACK_DAMAGE)) {
            var inst = c.getAttribute(attr);
            if (inst != null) inst.addOrReplacePermanentModifier(new AttributeModifier(TOUGHER, k - 1, AttributeModifier.Operation.ADD_MULTIPLIED_BASE));
        }
        c.setHealth(c.getMaxHealth());
    }

    static List<ServerPlayer> unsettledNear(ServerLevel level, HomeFindsWorld.Placed f) {
        List<ServerPlayer> out = new ArrayList<>();
        for (ServerPlayer p : level.players())
            if (!p.isSpectator() && f.distance(p.getX(), p.getZ()) <= HomeFinds.WAKE && !HomeFinds.has(bits(p, f.key()), HomeFinds.SETTLED_BIT)) out.add(p);
        return out;
    }

    /** Settles a find's guards for a player: the bone field's alpha pays; the ship's settling pays nothing itself. */
    static void settle(ServerPlayer p, HomeFindsWorld.Placed f, boolean friendly) {
        if (HomeFinds.has(bits(p, f.key()), HomeFinds.SETTLED_BIT)) return;
        mark(p, f.key(), HomeFinds.SETTLED_BIT);
        if (f.kind() == Kind.BONE_FIELD) Progression.giveDna(p, HomeFinds.ALPHA, friendly ? "befriended a bone field's alpha" : "beat a bone field's alpha");
        Notify.bar(p, Notify.Tone.NEWS, "home_finds." + f.kind().id() + (friendly ? ".settled_friendly" : ".settled_fought"));
    }

    /** Settles an encounter for everyone in it: every unsettled player near who struck, impressed, fed or carried. */
    static void settleAll(Encounter e, boolean friendly, @Nullable ServerPlayer also) {
        if (also != null) e.takers.add(also.getUUID());
        HomeFindsWorld.byKey(e.level, e.key).ifPresent(f -> {
            for (ServerPlayer p : e.level.players())
                if (e.takers.contains(p.getUUID()) && f.distance(p.getX(), p.getZ()) <= HomeFinds.WAKE) settle(p, f, friendly);
        });
        e.settled = true;
        for (CreatureEntity c : e.guards) if (!down(c)) c.setTarget(null);
    }

    /** An Impress won on a guard. Called by {@link dev.primordia.neoforge.social.Social#impressed}. */
    public static void impressed(ServerPlayer p, CreatureEntity c) {
        Encounter e = encounterOf(c);
        if (e == null || e.struck || e.kind == Kind.EMPTY_NEST || e.kind == Kind.BONE_HEAP) return;
        if (!c.getUUID().equals(e.alpha)) return;
        settleAll(e, true, p);
    }

    /** A player used Call: at an empty nest it brings a straggler. Called by {@link dev.primordia.neoforge.social.Social#useDisplay}. */
    public static void called(ServerPlayer p) {
        HomeNests.called(p);
    }

    /** Whether an Impress is refused because a guard was struck: the first act decides. */
    public static boolean refusesImpress(ServerPlayer p, CreatureEntity c) {
        Encounter e = encounterOf(c);
        if (e == null) return false;
        if (e.kind == Kind.BONE_HEAP || e.kind == Kind.OLD_CAMP) return true; // a camp's band is won with food or a call
        if (!HomeFinds.mayImpress(e.struck)) {
            Notify.bar(p, Notify.Tone.NOTE, "home_finds.struck");
            return true;
        }
        return false;
    }

    /** A hunter at an empty nest fed its own food leaves. Called when a player feeds a wild creature. */
    public static boolean fed(ServerPlayer p, CreatureEntity c, ItemStack stack) {
        Encounter e = encounterOf(c);
        if (e == null || e.kind != Kind.EMPTY_NEST || c == e.straggler) return false;
        if (!c.diet().accepts(CreatureEntity.isMeat(stack))) return false;
        if (!p.getAbilities().instabuild) stack.shrink(1);
        e.takers.add(p.getUUID());
        e.guards.remove(c);
        c.level().playSound(null, c.blockPosition(), SoundEvents.GENERIC_EAT, SoundSource.NEUTRAL, 1f, 0.8f);
        gone(c);
        return true;
    }

    private static void hurt(LivingIncomingDamageEvent e) {
        if (!(e.getEntity() instanceof CreatureEntity c)) return;
        Encounter enc = encounterOf(c);
        if (enc == null) return;
        ServerPlayer p = dev.primordia.neoforge.wild.events.WildEventDirector.playerBehind(e.getSource().getEntity());
        if (p == null) return;
        if (c == enc.straggler) return;
        enc.takers.add(p.getUUID());
        if (enc.kind == Kind.OLD_CAMP) {
            HomeCamps.struck(enc, c, p, e);
            return;
        }
        if (enc.kind == Kind.BONE_HEAP) {
            HomeHeaps.struck(enc, p);
            return;
        }
        enc.struck = true;
    }

    private static void died(LivingDeathEvent ev) {
        if (!(ev.getEntity() instanceof CreatureEntity c)) return;
        Encounter e = encounterOf(c);
        if (e == null) return;
        ServerPlayer p = dev.primordia.neoforge.wild.events.WildEventDirector.playerBehind(ev.getSource().getEntity());
        if (p != null) e.takers.add(p.getUUID());
        if (e.kind == Kind.BONE_HEAP) HomeHeaps.felled(e, c, p);
    }

    /** Whether this creature belongs to a find, as a guard or a heap's giant. */
    public static boolean keeps(CreatureEntity c) { return encounterOf(c) != null; }

    /** Whether felling a heap's giant pays its 150 DNA: a player gets one of the heap's two ways, whichever comes first. */
    public static boolean giantPays(ServerPlayer p, CreatureEntity giant) {
        Encounter e = encounterOf(giant);
        if (e == null || e.kind != Kind.BONE_HEAP) return true;
        return HomeHeaps.pays(p, e.key);
    }

    /** Every half second: guards keep to their find and go for whom they should, and encounters end. */
    static void tick(MinecraftServer server) {
        for (Encounter e : new ArrayList<>(live.get().values())) {
            switch (e.kind) {
                case BONE_FIELD, CRASHED_SHIP -> guardTick(e);
                case EMPTY_NEST -> HomeNests.tick(e);
                case BONE_HEAP -> HomeHeaps.tick(e);
                case OLD_CAMP -> HomeCamps.tick(e);
                default -> {}
            }
        }
    }

    private static void guardTick(Encounter e) {
        e.guards.removeIf(HomeFindWork::down);
        HomeFindsWorld.Placed f = HomeFindsWorld.byKey(e.level, e.key).orElse(null);
        if (f == null) {
            end(e);
            return;
        }
        CreatureEntity alpha = e.guards.stream().filter(c -> c.getUUID().equals(e.alpha)).findFirst().orElse(null);
        // Beaten: at the bone field when its alpha is down (the two break off), at the wreck when all three are.
        boolean beaten = f.kind() == Kind.BONE_FIELD ? alpha == null : e.guards.isEmpty();
        if (beaten && !e.settled) {
            settleAll(e, false, null);
            end(e);
            return;
        }
        List<ServerPlayer> unsettled = unsettledNear(e.level, f);
        if (unsettled.isEmpty() && e.level.getNearestPlayer(f.x(), f.y(), f.z(), HomeFinds.WAKE + 16, false) == null) {
            end(e);
            return;
        }
        if (unsettled.isEmpty() && e.settled) {
            end(e);
            return;
        }
        BlockPos home = home(f);
        for (CreatureEntity c : e.guards) {
            if (c.getTarget() instanceof ServerPlayer t && !HomeFinds.goesFor(bits(t, e.key), e.takers.contains(t.getUUID()) && e.struck)) c.setTarget(null);
            if (c.getTarget() == null && !e.settled) {
                ServerPlayer near = null;
                for (ServerPlayer p : unsettled)
                    if (p.distanceToSqr(home.getX(), home.getY(), home.getZ()) <= HomeFinds.DEFEND * HomeFinds.DEFEND && (near == null || p.distanceToSqr(c) < near.distanceToSqr(c))) near = p;
                if (near != null && !near.isCreative()) c.setTarget(near);
            }
            if (c.getTarget() == null && c.distanceToSqr(home.getX(), home.getY(), home.getZ()) > 64) c.getNavigation().moveTo(home.getX() + 0.5, home.getY(), home.getZ() + 0.5, 1.0);
        }
    }

    // ---- the ground stays open ------------------------------------------------------------------------------------

    /** Whether a block is one that founds a place: a Nest, Totem, Town Hall or Claim Post. */
    static boolean founds(net.minecraft.world.level.block.state.BlockState s) {
        return s.is(Primordia.NEST.get()) || s.is(Primordia.TOTEM.get()) || s.is(Primordia.TOWN_HALL.get()) || s.is(dev.primordia.neoforge.civ.ClaimPosts.CLAIM_POST.get());
    }

    /** No Nest, Totem, Hall or Claim Post is founded within 48 blocks of a find, so its ground stays open to everyone. */
    private static void founding(BlockEvent.EntityPlaceEvent e) {
        if (!(e.getLevel() instanceof ServerLevel level) || !founds(e.getPlacedBlock())) return;
        if (!HomeFindsWorld.refusesFounding(level, e.getPos())) return;
        e.setCanceled(true);
        if (e.getEntity() instanceof ServerPlayer p) Notify.bar(p, Notify.Tone.NOTE, "home_finds.too_near");
    }

    /** For game tests: whether founding here would be refused. */
    public static boolean forTestsRefusesFounding(ServerLevel level, BlockPos pos) {
        return HomeFindsWorld.refusesFounding(level, pos);
    }

    // ---- digging and taking ---------------------------------------------------------------------------------------

    /** Striking a working block: ribs and the skull are dug like a block is mined; nothing else gives way. */
    private static void struck(BlockEvent.BreakEvent e) {
        if (!e.getState().is(HomeFindsSetup.HOME_FIND.get()) || !(e.getPlayer() instanceof ServerPlayer p) || p.isCreative()) return;
        e.setCanceled(true);
        HomeFindBlock.Kind kind = e.getState().getValue(HomeFindBlock.KIND);
        if (kind.dug()) dig(p, e.getPos());
    }

    /** Right-clicking a working block. */
    static void use(ServerPlayer p, BlockPos pos, HomeFindBlock.Kind kind) {
        Optional<HomeFindsWorld.At> a = HomeFindsWorld.workAt(p.serverLevel(), pos);
        if (a.isEmpty()) return;
        if (!Forms.isEvolved(p)) {
            Notify.bar(p, Notify.Tone.NOTE, "home_finds.not_yet");
            return;
        }
        switch (kind) {
            case RIB, SKULL -> {
                if (kind == HomeFindBlock.Kind.SKULL && a.get().find().kind() == Kind.BONE_FIELD && HomeGreatBone.lift(p, a.get())) break;
                Notify.bar(p, Notify.Tone.HINT, HomeFindsWorld.open(p, a.get()) ? "home_finds.dig" : "home_finds.dug");
            }
            case NEST -> Notify.bar(p, Notify.Tone.HINT, HomeFindsWorld.open(p, a.get()) ? "home_finds.nest.call" : "home_finds.nest.held");
            case HATCH, CONSOLE, PLATE -> HomeShips.use(p, a.get());
            case BONE -> HomeHeaps.take(p, a.get());
            case CACHE -> HomeCamps.cache(p, a.get());
            case SHELL, CRUST, CRYSTAL -> HomeHollows.gather(p, a.get());
            case PAINTING -> HomeHollows.read(p, a.get());
        }
        HomeFindsWorld.showSoon(p, a.get());
    }

    static void dig(ServerPlayer p, BlockPos pos) {
        Optional<HomeFindsWorld.At> found = HomeFindsWorld.workAt(p.serverLevel(), pos);
        if (found.isEmpty()) return;
        HomeFindsWorld.At a = found.get();
        HomeFindsWorld.showSoon(p, a);
        if (!Forms.isEvolved(p)) {
            Notify.bar(p, Notify.Tone.NOTE, "home_finds.not_yet");
            return;
        }
        String key = a.find().key();
        int bits = bits(p, key);
        ServerLevel level = p.serverLevel();
        if (a.work().look() == HomeFindShapes.Look.RIB) {
            int bit = HomeFinds.spotBit(a.work().spot());
            if (HomeFinds.has(bits, bit)) {
                Notify.bar(p, Notify.Tone.NOTE, "home_finds.dug");
                return;
            }
            mark(p, key, bit);
            Progression.giveDna(p, HomeFinds.RIB, "dug out an old rib");
            int dug = HomeFinds.spots(bits | bit);
            Notify.bar(p, Notify.Tone.HINT, dug >= HomeFinds.RIBS ? "home_finds.ribs.done" : "home_finds.ribs.some", dug, HomeFinds.RIBS);
            level.playSound(null, pos, SoundEvents.SUSPICIOUS_GRAVEL_BREAK, SoundSource.BLOCKS, 1f, 0.9f);
            level.sendParticles(ParticleTypes.WHITE_ASH, pos.getX() + 0.5, pos.getY() + 1, pos.getZ() + 0.5, 20, 0.4, 0.3, 0.4, 0.02);
            return;
        }
        // The skull.
        if (HomeFinds.has(bits, HomeFinds.SHARE_BIT)) {
            Notify.bar(p, Notify.Tone.NOTE, "home_finds.dug");
            return;
        }
        if (!HomeFinds.skullOpen(bits)) {
            Notify.bar(p, Notify.Tone.HINT, "home_finds.skull.shut", HomeFinds.spots(bits), HomeFinds.RIBS);
            return;
        }
        mark(p, key, HomeFinds.SHARE_BIT);
        givePart(p, level, pos, key, false);
        dev.primordia.neoforge.data.Journals.tally(p, dev.primordia.core.journal.JournalExtras.FOSSILS);
        level.playSound(null, pos, SoundEvents.BONE_BLOCK_BREAK, SoundSource.BLOCKS, 1f, 0.7f);
        level.sendParticles(ParticleTypes.WHITE_ASH, pos.getX() + 0.5, pos.getY() + 1, pos.getZ() + 0.5, 40, 0.5, 0.5, 0.5, 0.02);
    }

    /**
     * Gives the part a skull, a heap bone or a hatch holds for this player: one they lack, else one to refine, else
     * {@link HomeFinds#NOTHING_LEFT} DNA. Bones hold the land's fossil parts; a hatch holds a chest-only part.
     */
    static void givePart(ServerPlayer p, ServerLevel level, BlockPos pos, String key, boolean chest) {
        var unlocked = Evolution.get(p).unlockedParts();
        Set<String> bases = new HashSet<>();
        for (String id : unlocked) bases.add(PartTiers.baseOf(id));
        List<String> lacking = new ArrayList<>(), refinable = new ArrayList<>();
        if (chest) {
            for (var def : PartDataLoader.INSTANCE.all().values()) {
                if (def.unlock().type() != UnlockRule.Type.LOOT) continue;
                if (!bases.contains(PartTiers.baseOf(def.id()))) lacking.add(def.id());
            }
            for (String id : unlocked) if (PartTiers.onFind(id, unlocked, PartDataLoader.INSTANCE).filter(next -> !next.equals(id)).isPresent()) refinable.add(id);
        } else {
            for (String id : Progression.fossilCandidates(p, level, pos)) (bases.contains(PartTiers.baseOf(id)) ? refinable : lacking).add(id);
        }
        Optional<String> part = HomeFinds.part(lacking, refinable, HomeFinds.shareSeed(level.getSeed(), key + (chest ? "#hatch" : "#" + pos.asLong()), p.getUUID()));
        if (part.isEmpty() || !Progression.unlockPart(p, part.get(), chest ? dev.primordia.core.journal.PartFind.SAMPLE : dev.primordia.core.journal.PartFind.FOSSIL))
            Progression.giveDna(p, HomeFinds.NOTHING_LEFT, chest ? "a hatch with nothing new in it" : "bones with nothing new in them");
    }

    // ---- for tests ------------------------------------------------------------------------------------------------

    public static Optional<String> forTestsEncounter(String key) {
        Encounter e = live.get().get(key);
        return e == null ? Optional.empty() : Optional.of(e.kind + (e.settled ? ":settled" : "") + ":" + e.guards.size());
    }

    public static List<CreatureEntity> forTestsGuards(String key) {
        Encounter e = live.get().get(key);
        return e == null ? List.of() : List.copyOf(e.guards);
    }

    /** What a second near the finds does for a player who is where they stand. */
    public static void forTestsSecond(ServerPlayer p) {
        second(p);
    }

    public static void forTestsDig(ServerPlayer p, BlockPos pos) {
        dig(p, pos);
    }

    public static void forTestsUse(ServerPlayer p, BlockPos pos) {
        var s = p.serverLevel().getBlockState(pos);
        if (s.is(HomeFindsSetup.HOME_FIND.get())) use(p, pos, s.getValue(HomeFindBlock.KIND));
    }

    public static void forTestsReset(MinecraftServer server) {
        for (Encounter e : new ArrayList<>(live.get().values())) end(e);
        live.get().clear();
        ended.get().clear();
        HomeFindsWorld.forgetTestFinds();
        data(server).update(b -> HomeFindBook.EMPTY);
    }

    static Map<String, Encounter> live() {
        return live.get();
    }

    static void ended(Encounter e) {
        end(e);
    }

    static void remember(Encounter e) {
        live.get().put(e.key, e);
    }

    static boolean waiting(ServerLevel level, String key) {
        Long last = ended.get().get(key);
        return last != null && level.getGameTime() - last < HomeFinds.RETURN_TICKS;
    }

    static boolean stealthy(ServerPlayer p) {
        return Forms.has(p, Abilities.STEALTH);
    }

    static double might(ServerPlayer p) {
        return Mights.of(p);
    }

    /** Brings a wild creature's strength to {@code target}, as a find's guards are. */
    public static void toughenTo(CreatureEntity c, double target) {
        toughen(c, strength(target, c));
    }

    static double strength(double target, CreatureEntity c) {
        return EventCreatureRules.strengthFactor(target, c.might());
    }

    static void toNest(ServerPlayer p, CreatureEntity c) {
        c.getPersistentData().remove(GUARD); // kept now, and saved like any pack creature
        if (CreatureEntity.packSize(p) < CreatureEntity.packLimit(p)) {
            c.tame(p);
            c.setOrder(dev.primordia.core.companion.Order.FOLLOW);
            c.setTarget(null);
            c.getNavigation().stop();
            Notify.event(p, "pack", c.genome(), "home_finds.nest.joined", c.getName().getString());
        } else if (Nests.hasRoom(p)) {
            c.tame(p);
            Nests.sendHome(p, c);
            Notify.event(p, "pack", c.genome(), "home_finds.nest.stored", c.getName().getString());
        } else {
            Notify.bar(p, Notify.Tone.NOTE, "home_finds.nest.full", c.getName().getString());
        }
    }

    static AABB around(BlockPos pos, double r) {
        return new AABB(pos).inflate(r);
    }
}
