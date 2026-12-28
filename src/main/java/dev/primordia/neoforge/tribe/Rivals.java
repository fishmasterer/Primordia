package dev.primordia.neoforge.tribe;

import dev.primordia.core.util.Ids;
import dev.primordia.neoforge.util.Notify;

import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.primordia.api.event.WorldClockEvent;
import dev.primordia.core.dwell.Dwelling;
import dev.primordia.core.faction.Side;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.progress.Diet;
import dev.primordia.core.tribe.RivalRules;
import dev.primordia.core.tribe.RivalTribe;
import dev.primordia.core.tribe.RivalView;
import dev.primordia.core.tribe.RivalsConfig;
import dev.primordia.core.tribe.Tribe;
import dev.primordia.core.tribe.TribeRules;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.core.tribe.HutKind;
import dev.primordia.neoforge.data.PartDataLoader;
import dev.primordia.neoforge.faction.Relations;
import dev.primordia.neoforge.progress.Progression;
import dev.primordia.neoforge.progress.WildSpawns;
import dev.primordia.neoforge.species.SpeciesRegistry;
import dev.primordia.neoforge.stage.Stages;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimplePreparableReloadListener;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.AddReloadListenerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;

import java.io.Reader;
import java.util.ArrayList;
import java.util.List;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.UUID;

/**
 * Rival tribes, server side: they appear as the player's tribe grows, their camps are built once their chunk loads,
 * they regrow and fade at dusk, and the chief deals with them at their Totem. The rules live in
 * {@code core.tribe.RivalTribe}; this class reads the world for them and applies what they decide.
 *
 * <p>Hooks for the other routes: {@link #deliver} (a Trader's delivery), {@link #trialPassed} and
 * {@link #trialFailed} (a music performance, {@link RivalMusic}), {@link #chiefDefeated} and {@link #guardDefeated} (raid fights).
 */
public final class Rivals {
    private Rivals() {}

    /** How often rivals are checked: appearing, camp building, chiefs returning. */
    static final int CHECK = 100;
    /** Food points a rival gathers each day per member, off-screen. */
    static final int GATHER_PER_MEMBER = 5;
    static final ResourceLocation CONFIG = ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "tribe/rivals.json");

    static RivalsConfig config = RivalsConfig.DEFAULT;
    private static final org.slf4j.Logger LOGGER = com.mojang.logging.LogUtils.getLogger();

    public static void register() {
        WorldClock.every(CHECK, Rivals::check);
        RivalCamps.register();
        CampFight.register();
        EarlyPeoples.register();
        Villages.register();
        NetherCamps.register();
        RivalRaids.register();
        FoodThieves.register();
        RivalMoods.register();
        CampPeace.register();
        CampStores.register();
        ChiefPowers.register();
        RivalMusic.register();
        RivalMeetings.register();
        PactTalk.register();
        Alliances.register();
        NeoForge.EVENT_BUS.addListener((WorldClockEvent.NightFell e) -> dusk(e.getServer()));
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.EntityInteract e) -> {
            if (e.getEntity() instanceof ServerPlayer p && e.getHand() == net.minecraft.world.InteractionHand.MAIN_HAND
                    && e.getTarget() instanceof CreatureEntity c && c.isAlive() && !e.getItemStack().isEmpty()
                    && giveTrader(p, c, e.getItemStack())) {
                e.setCanceled(true);
                e.setCancellationResult(net.minecraft.world.InteractionResult.SUCCESS);
            }
        });
        NeoForge.EVENT_BUS.addListener((AddReloadListenerEvent e) -> e.addListener(new ConfigLoader()));
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedInEvent e) -> {
            if (e.getEntity() instanceof ServerPlayer p) {
                int owed = RivalSavedData.get(p.server).takeOwed(p.getUUID());
                if (owed > 0) Progression.giveDna(p, owed, "rival tribes won");
            }
        });
    }

    public static RivalsConfig config() {
        return config;
    }

    // ---- reading, for screens and HUD -------------------------------------------------------------------------

    public static List<RivalTribe> of(MinecraftServer server, UUID tribe) {
        return RivalSavedData.get(server).of(tribe);
    }

    /** How many rivals this tribe has won, any way. */
    public static int wonCount(MinecraftServer server, UUID tribe) {
        int n = 0;
        for (RivalTribe r : RivalSavedData.get(server).of(tribe)) if (r.won()) n++;
        return n;
    }

    static final ResourceLocation TOUGHER_HEALTH = ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "rival_tougher_health");
    static final ResourceLocation TOUGHER_DAMAGE = ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "rival_tougher_damage");

    /** A member, chief or raider of an unwon rival as it appears: stronger for every tribe the player has already won. */
    static void toughen(MinecraftServer server, RivalTribe r, dev.primordia.neoforge.entity.CreatureEntity c) {
        double bonus = r.won() || r.isFree() ? 0 : RivalRules.tougher(wonCount(server, r.tribe()));
        if (bonus <= 0) return;
        var health = c.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH);
        if (health != null) health.addOrReplacePermanentModifier(new net.minecraft.world.entity.ai.attributes.AttributeModifier(TOUGHER_HEALTH, bonus,
                net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation.ADD_MULTIPLIED_BASE));
        var damage = c.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.ATTACK_DAMAGE);
        if (damage != null) damage.addOrReplacePermanentModifier(new net.minecraft.world.entity.ai.attributes.AttributeModifier(TOUGHER_DAMAGE, bonus,
                net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation.ADD_MULTIPLIED_BASE));
        c.setHealth(c.getMaxHealth());
    }

    /** For tests: {@link #dusk}. */
    public static void forTestsDusk(MinecraftServer server) {
        dusk(server);
    }

    /** For tests: {@link #toughen}. */
    public static void forTestsToughen(MinecraftServer server, RivalTribe r, dev.primordia.neoforge.entity.CreatureEntity c) {
        toughen(server, r, c);
    }

    /** The rival board a tribe's Totem screen and HUD show. */
    public static RivalView.Board board(MinecraftServer server, UUID tribe) {
        List<RivalTribe> rivals = of(server, tribe);
        List<Integer> meters = new ArrayList<>();
        for (RivalTribe r : rivals) meters.add(meter(server, r));
        int peak = TribeSavedData.get(server).get(tribe).map(Tribe::peak).orElse(0);
        return RivalView.board(rivals, meters, config, peak);
    }

    public static int meter(MinecraftServer server, RivalTribe r) {
        if (r.isFree()) return 0; // it has no feelings about anyone yet
        return Relations.get(server, Side.tribe(r.tribe()), Side.tribe(r.id())).meter();
    }

    /**
     * A tribe disbanded: its rivals' records go, and their camps stay in the world as ruins (the rival Totem is left
     * standing but no longer belongs to anyone, so using it does nothing).
     */
    public static void forget(MinecraftServer server, UUID tribeId) {
        for (RivalTribe r : RivalSavedData.get(server).of(tribeId)) RivalCamps.hide(server, r.id());
        RivalSavedData.get(server).forgetTribe(tribeId);
    }

    /** The live rival whose camp chunk (and the ring around it) this is, so founding treats it as taken. */
    public static Optional<dev.primordia.core.claim.Claimant> reservedBy(MinecraftServer server, dev.primordia.core.claim.ChunkRef c) {
        for (RivalTribe r : RivalSavedData.get(server).all()) {
            if (r.camp().dim().equals(c.dim()) && RivalRules.onCampLand(r.camp().x(), r.camp().z(), c.x() << 4, c.z() << 4))
                return Optional.of(new dev.primordia.core.claim.Claimant(dev.primordia.core.claim.Claimant.SETTLEMENT, r.id()));
        }
        return Optional.empty();
    }

    /**
     * The rival, not yet won, whose camp land holds block {@code x, z}: nobody's Nest goes there, whichever tribe the
     * rival faces (playtest, 22 Dec 2026). A camp whose blocks aren't built yet counts too: they will be.
     */
    public static Optional<RivalTribe> landAt(MinecraftServer server, String dim, int x, int z) {
        boolean shared = dev.primordia.neoforge.util.SharedTestWorld.is(server);
        for (RivalTribe r : RivalSavedData.get(server).all())
            if (!r.won() && r.camp().dim().equals(dim) && RivalRules.onCampLand(r.camp().x(), r.camp().z(), x, z)
                    && (!shared || totemStands(server, r))) return Optional.of(r);
        return Optional.empty();
    }

    /**
     * On the shared test world, rivals other tests left in the records would wall off their neighbours' arenas: there
     * only a camp whose Totem stands right now has land.
     */
    private static boolean totemStands(MinecraftServer server, RivalTribe r) {
        ServerLevel level = levelOf(server, r.camp().dim());
        BlockPos at = new BlockPos(r.camp().x(), r.camp().y(), r.camp().z());
        return level != null && r.placed() && level.isLoaded(at) && level.getBlockState(at).is(dev.primordia.neoforge.Primordia.RIVAL_TOTEM.get());
    }

    // ---- appearing and camps ----------------------------------------------------------------------------------

    static void check(MinecraftServer server) {
        if (!dev.primordia.neoforge.PrimordiaConfig.get(dev.primordia.neoforge.PrimordiaConfig.RIVALS)) return;
        if (dev.primordia.neoforge.util.SharedTestWorld.is(server)) return; // camps would be built over other tests' arenas
        Spoils.check(server);
        RivalSavedData data = RivalSavedData.get(server);
        long now = server.overworld().getGameTime();
        boolean tradeHour = !WorldClock.isNight(server); // Traders travel by day
        for (Tribe t : TribeSavedData.get(server).all()) {
            appear(server, t);
            NetherCamps.topUp(server, t);
            scoutReports(server, t);
            for (RivalTribe r : of(server, t.id())) if (!r.won()) payOwed(server, r);
            if (tradeHour) traderRuns(server, t);
        }
        boolean looked = false;
        for (RivalTribe r : data.all()) {
            RivalTribe next = r.tick(now);
            if (!next.placed() && next.dwelling().buildable() && !looked && !next.nether() && vetted.get().add(next.id())) {
                looked = true; // one a check: reading ground from noise is slow
                ServerLevel level = levelOf(server, next.camp().dim());
                if (level != null && !dry(level, next.camp().x(), next.camp().z())) next = moved(server, level, next);
            }
            if (!next.placed()) next = buildCamp(server, next);
            if (next != r) data.put(next);
        }
    }

    /** A rival from before the one meter gets the warmth it had earned by its songs and loads, once ({@link dev.primordia.core.tribe.RivalWants#cameTo}). */
    static void payOwed(MinecraftServer server, RivalTribe r) {
        int owed = r.meeting().owed(), meter = meter(server, r);
        if (owed > 0) {
            RivalSavedData.get(server).put(r.paidUp());
            if (owed > meter) Relations.change(server, Side.tribe(r.tribe()), Side.tribe(r.id()), owed - meter);
        }
        RivalMeetings.offerIfReady(server, r.id());
    }

    /** Adds the rivals a tribe of this size should have and returns the full list. */
    public static List<RivalTribe> appear(MinecraftServer server, Tribe t) {
        return appear(server, t, RivalRules.due(config, t.population()));
    }

    /** Test command ({@code /primordia rivals appear}): every rival settles now, whatever the tribe's size. */
    public static List<RivalTribe> appearAll(MinecraftServer server, Tribe t) {
        return appear(server, t, config.count());
    }

    static List<RivalTribe> appear(MinecraftServer server, Tribe t, int due) {
        RivalSavedData data = RivalSavedData.get(server);
        List<RivalTribe> have = data.of(t.id());
        ServerLevel level = Tribes.levelOf(server, t);
        if (level == null) return have;
        // Nether rivals (NetherCamps) are extra: they never fill a place the Overworld rivals are due.
        long here = have.stream().filter(r -> !r.nether()).count();
        Dwelling home = here < due ? LowTribes.home(level, t) : Dwelling.LAND;
        while (here < due) {
            // A free tribe that lives near takes the place before a new one is made (early peoples).
            Optional<RivalTribe> neighbour = EarlyPeoples.neighbour(server, t, home);
            // A tribe below has rivals of its own layer, and those of the land only where none has room.
            Optional<RivalTribe> below = neighbour.isPresent() || home == Dwelling.LAND ? Optional.empty() : LowTribes.rival(level, t, home, have.size(), seed(level, t, have.size()));
            if (neighbour.isEmpty() && below.isEmpty() && home != Dwelling.LAND) neighbour = EarlyPeoples.neighbour(server, t, Dwelling.LAND);
            if (neighbour.isPresent()) {
                have.add(EarlyPeoples.adopt(server, t, neighbour.get(), have.size()));
                here++;
                continue;
            }
            RivalTribe r = data.put(below.isPresent() ? below.get() : create(level, t, have.size()));
            have.add(r);
            here++;
            // First impressions (brief T6): a tribe with more Show is met a little warmer, never colder.
            Relations.change(server, Side.tribe(t.id()), Side.tribe(r.id()),
                    r.startMeter());
            ServerPlayer chief = server.getPlayerList().getPlayer(t.chief());
            if (chief != null)
                Notify.event(chief, "tribe", "tribe.rivals.rival_tribe_has_settled", r.name(), distanceWords(t, r));
        }
        return have;
    }

    private static long seed(ServerLevel level, Tribe t, int index) { return level.getSeed() ^ t.id().getMostSignificantBits() * 31 + index * 0x9E3779B97F4A7C15L; }

    /** A new rival: a wild species native to its camp's biome, with its camp chosen but not yet built. */
    static RivalTribe create(ServerLevel level, Tribe t, int index) {
        long seed = seed(level, t, index);
        Random rng = new Random(seed);
        RivalRules.Spot first = RivalRules.campSpot(config, index, t.totem().x(), t.totem().z(), rng);
        RivalRules.Spot spot = dry(level, first.x(), first.z()) ? first
                : RivalRules.round(config, t.totem().x(), t.totem().z(), first.x(), first.z()).stream().filter(s -> dry(level, s.x(), s.z())).findFirst().orElse(first);
        // Read without loading the chunk: unloaded spots fall back to the generator's noise biome.
        Holder<Biome> biome = level.getBiome(new BlockPos(spot.x(), t.totem().y(), spot.z()));
        String biomeId = biome.unwrapKey().map(k -> k.location().toString()).orElse("unknown");
        // A species none of the tribe's other rivals is of, if the land has one.
        List<UUID> others = of(level.getServer(), t.id()).stream().map(RivalTribe::species).toList();
        Genome body = WildSpawns.designFor(level, biomeId, biome, Math.floorMod(seed, WildSpawns.SPECIES_PER_BIOME));
        for (int n = 1; n < WildSpawns.SPECIES_PER_BIOME && others.contains(body.id()); n++)
            body = WildSpawns.designFor(level, biomeId, biome, Math.floorMod(seed + n, WildSpawns.SPECIES_PER_BIOME));
        SpeciesRegistry.get(level.getServer()).ensureWild(body, body.name());
        Diet diet = Diet.of(body, PartDataLoader.INSTANCE);
        return RivalTribe.appear(Ids.next(), t.id(), index, body.name() + " Tribe", seed, body.id(), diet,
                body.paint().base(), new Tribe.Totem(t.totem().dim(), spot.x(), RivalTribe.UNPLACED, spot.z()),
                RivalRules.size(config, index));
    }


    /** A camp site: fit to build on, unfit (sea, river, someone's build, another camp), or not loaded enough to tell. */
    public enum Site { GOOD, BAD, UNKNOWN }

    /** How far a camp reaches from its Totem (a 29-block clearing round a fire four blocks off), and how close two camps may be. */
    static final int CAMP_HALF = 18, CAMP_SPACING = 44;

    static boolean wetBiome(Holder<Biome> b) {
        return b.is(net.minecraft.tags.BiomeTags.IS_OCEAN) || b.is(net.minecraft.tags.BiomeTags.IS_DEEP_OCEAN)
                || b.is(net.minecraft.tags.BiomeTags.IS_RIVER);
    }

    /** Blocks that mean someone built here: no camp is stamped over them. */
    public static boolean built(ServerLevel level, BlockPos pos) {
        if (level.getBlockEntity(pos) != null) return true;
        var s = level.getBlockState(pos);
        return s.is(net.minecraft.tags.BlockTags.PLANKS) || s.is(net.minecraft.tags.BlockTags.WOOL)
                || s.is(net.minecraft.tags.BlockTags.DOORS) || s.is(net.minecraft.tags.BlockTags.FENCES)
                || s.is(net.minecraft.tags.BlockTags.WALLS) || s.is(net.minecraft.tags.BlockTags.SLABS)
                || s.is(net.minecraft.tags.BlockTags.STAIRS) || s.is(net.minecraft.tags.BlockTags.RAILS)
                || s.is(net.minecraft.tags.BlockTags.CROPS) || s.is(net.neoforged.neoforge.common.Tags.Blocks.GLASS_BLOCKS)
                || s.is(Blocks.FARMLAND) || s.is(Blocks.COBBLESTONE) || s.is(Blocks.BRICKS) || s.is(Blocks.TORCH)
                || s.is(Blocks.HAY_BLOCK) || s.is(Blocks.DIRT_PATH) || s.getBlock() instanceof HutBlocks.Piece;
    }

    /**
     * The most a camp's ground may rise and fall across its clearing (0.24.6 playtest: "a tribe can just spawn halfway
     * hanging off a cliff"). Steeper sites are passed over for a gentler spot round the ring; if none fits, the camp
     * goes down anyway on the most level ground there, and its edge is graded into the hillside.
     */
    static final int CAMP_STEEP = 10;
    /** How wide the graded ring round a camp is. */
    static final int CAMP_TAPER = 8;

    /** The ground's height at points across a camp's clearing round (x, z), under any trees. */
    static int[] heights(ServerLevel level, int x, int z) {
        int r = dev.primordia.core.tribe.CampPlan.RADIUS;
        java.util.List<Integer> out = new java.util.ArrayList<>();
        for (int dx = -r; dx <= r; dx += 3)
            for (int dz = -r; dz <= r; dz += 3)
                if (dx * dx + dz * dz <= r * r) out.add(groundY(level, x + dx, z + dz));
        return out.stream().mapToInt(Integer::intValue).sorted().toArray();
    }

    /** How far the ground rises and falls across a camp's clearing. */
    public static int spread(ServerLevel level, int x, int z) {
        int[] h = heights(level, x, z);
        return h[h.length - 1] - h[0];
    }

    /** The level a camp's ground is cut and filled to: the middle height of its clearing, so as much is cut as filled. */
    public static int padY(ServerLevel level, int x, int z) {
        int[] h = heights(level, x, z);
        return h[h.length / 2];
    }

    public static Site site(MinecraftServer server, ServerLevel level, RivalTribe r, int x, int z) {
        Site s = siteGround(server, level, r, x, z);
        return s == Site.GOOD && spread(level, x, z) > CAMP_STEEP ? Site.BAD : s;
    }

    /** As {@link #site}, but any slope will do. */
    static Site siteGround(MinecraftServer server, ServerLevel level, RivalTribe r, int x, int z) {
        if (wetBiome(level.getBiome(new BlockPos(x, 64, z)))) return Site.BAD;
        for (RivalTribe o : RivalSavedData.get(server).all())
            if (!o.id().equals(r.id()) && o.camp().dim().equals(r.camp().dim())
                    && Math.abs(o.camp().x() - x) < CAMP_SPACING && Math.abs(o.camp().z() - z) < CAMP_SPACING) return Site.BAD;
        if (Tribes.reservedBy(server, dev.primordia.core.claim.ChunkRef.ofBlock(r.camp().dim(), x, z))
                .filter(c -> !c.id().equals(r.id())).isPresent()) return Site.BAD;
        for (int dx = -CAMP_HALF; dx <= CAMP_HALF; dx += 2 * CAMP_HALF)
            for (int dz = -CAMP_HALF; dz <= CAMP_HALF; dz += 2 * CAMP_HALF)
                if (!level.hasChunkAt(new BlockPos(x + dx, 0, z + dz))) return Site.UNKNOWN;
        int wet = 0;
        for (int dx = -CAMP_HALF; dx <= CAMP_HALF; dx++)
            for (int dz = -CAMP_HALF; dz <= CAMP_HALF; dz++) {
                int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x + dx, z + dz);
                BlockPos ground = new BlockPos(x + dx, y - 1, z + dz);
                if (!level.getFluidState(ground).isEmpty()) wet++;
                for (int dy = -1; dy <= 5; dy++) if (built(level, ground.above(dy))) return Site.BAD;
            }
        return wet > (2 * CAMP_HALF + 1) * (2 * CAMP_HALF + 1) / 6 ? Site.BAD : Site.GOOD; // swamps may be wet, not flooded
    }

    /** Whether a camp here would stand dry, by the biome and the land's noise: no ground is loaded. */
    static boolean dry(ServerLevel level, int x, int z) {
        if (wetBiome(level.getBiome(new BlockPos(x, 64, z)))) return false;
        var land = dev.primordia.neoforge.civ.rival.RivalCities.land(level);
        return !dev.primordia.core.civ.rival.CoastRules.wet(land, x, z) && dev.primordia.core.civ.rival.DryLand.around(land, x, z, CAMP_HALF, 8);
    }

    /** Where each unbuilt camp found no ground to stand on: it never looks there again. */
    private static final dev.primordia.neoforge.util.ServerScoped<java.util.Map<UUID, List<int[]>>> failed = dev.primordia.neoforge.util.ServerScoped.of(() -> new java.util.HashMap<>()); // memory-only: a restart may look at a failed spot once more
    /** Unbuilt camps whose spot was looked at by the land's noise. */
    private static final dev.primordia.neoforge.util.ServerScoped<java.util.Set<UUID>> vetted = dev.primordia.neoforge.util.ServerScoped.of(() -> new java.util.HashSet<>()); // memory-only: each is looked at once a session
    /** Camps with no land in reach → the game time they look again. */
    private static final dev.primordia.neoforge.util.ServerScoped<java.util.Map<UUID, Long>> landless = dev.primordia.neoforge.util.ServerScoped.of(() -> new java.util.HashMap<>()); // memory-only: a retry timer, a restart just retries sooner

    /** Whether a tribe has found no land for its camp anywhere in reach: there is no camp to show. */
    public static boolean landless(RivalTribe r) {
        return !r.placed() && landless.get().containsKey(r.id());
    }

    /** A camp that can't stand where it was put, at the next spot to try; the same one if there is none, and then it looks again in a day. */
    static RivalTribe moved(MinecraftServer server, ServerLevel level, RivalTribe r) {
        List<int[]> spots = failed.get().computeIfAbsent(r.id(), k -> new ArrayList<>());
        spots.add(new int[]{r.camp().x(), r.camp().z()});
        Optional<int[]> to = betterSite(server, level, r, spots);
        if (to.isEmpty()) {
            failed.get().remove(r.id());
            landless.get().put(r.id(), server.overworld().getGameTime() + 24_000);
            return r;
        }
        landless.get().remove(r.id());
        return r.movedTo(to.get()[0], to.get()[1]);
    }

    /**
     * Another spot for an unfit camp ({@link RivalRules#round}), dry by the land's noise and none of those that
     * {@code failed}. A loaded fitting spot of its own ring wins; otherwise the first not yet loaded, to be checked when
     * someone comes near.
     */
    private static Optional<int[]> betterSite(MinecraftServer server, ServerLevel level, RivalTribe r, List<int[]> failed) {
        // A city's tribe stays round its city; any other free tribe's ring is the one round the world's spawn.
        dev.primordia.core.civ.rival.RivalCity city = Villages.city(server, r.id()).orElse(null);
        Optional<int[]> middle = city != null ? Optional.of(new int[]{city.x(), city.z()}) : r.isFree() ? Optional.of(new int[]{level.getSharedSpawnPos().getX(), level.getSharedSpawnPos().getZ()})
                : TribeSavedData.get(server).get(r.tribe()).map(t -> new int[]{t.totem().x(), t.totem().z()});
        if (middle.isEmpty()) return Optional.empty();
        RivalsConfig ring = city != null ? Villages.ring(server, city) : r.isFree() ? dev.primordia.core.tribe.EarlyPeoplesRules.TRIBES : config;
        int[] unknown = null;
        int n = 0;
        for (RivalRules.Spot spot : RivalRules.round(ring, middle.get()[0], middle.get()[1], r.camp().x(), r.camp().z())) {
            if (++n > RING_SPOTS && unknown != null) break;
            int x = spot.x(), z = spot.z();
            if (city != null && !Villages.mayStand(server, city, r.id(), x, z)) continue;
            if (dev.primordia.core.civ.rival.DryLand.failed(failed, x, z) || !dry(level, x, z)) continue;
            Site s = site(server, level, r, x, z);
            if (s == Site.GOOD) return Optional.of(new int[]{x, z});
            if (s == Site.UNKNOWN && unknown == null) unknown = new int[]{x, z};
        }
        return Optional.ofNullable(unknown);
    }

    /** Spots of a camp's own ring, looked at for loaded ground before one that isn't loaded is taken. */
    private static final int RING_SPOTS = 24;

    static RivalTribe buildCamp(MinecraftServer server, RivalTribe r) {
        ServerLevel level = levelOf(server, r.camp().dim());
        if (level == null || !level.hasChunkAt(new BlockPos(r.camp().x(), 0, r.camp().z()))) return r;
        if (r.nether()) return NetherCamps.build(server, level, r);
        if (!r.dwelling().buildable()) return LowTribes.build(server, level, r); // no land camp that strayed
        Site here = site(server, level, r, r.camp().x(), r.camp().z());
        if (here == Site.UNKNOWN) return r;
        if (here == Site.BAD) {
            // MineColonies and Minecraft's own villages only build on fitting ground: try spots round the same ring.
            if (landless.get().getOrDefault(r.id(), 0L) > server.overworld().getGameTime()) return r; // nowhere fits; look again later
            RivalTribe moved = moved(server, level, r);
            if (landless(moved)) {
                // Nowhere is level enough: build here if only the slope was wrong, graded into the hill.
                if (siteGround(server, level, r, r.camp().x(), r.camp().z()) == Site.GOOD) {
                    BlockPos totem = RivalCampBuilder.build(level, r, r.camp().x(), r.camp().z());
                    return r.placedAt(totem.getY());
                }
                return r;
            }
            return level.hasChunkAt(new BlockPos(moved.camp().x(), 0, moved.camp().z())) && site(server, level, moved, moved.camp().x(), moved.camp().z()) == Site.GOOD
                    ? buildCamp(server, moved) : moved;
        }
        // The camp from the design spec: biome materials, the rival's colour, props for its trait (DESIGN.md section 4).
        BlockPos totem = RivalCampBuilder.build(level, r, r.camp().x(), r.camp().z());
        return r.placedAt(totem.getY());
    }

    /** The ground under any trees: the top block that isn't a log or leaves. */
    static int groundY(ServerLevel level, int x, int z) {
        int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos(x, y - 1, z);
        while (at.getY() > level.getMinBuildHeight() && (dev.primordia.neoforge.work.Building.treePart(level.getBlockState(at))
                || level.getBlockState(at).canBeReplaced() && level.getFluidState(at).isEmpty())) at.move(0, -1, 0);
        return at.getY() + 1;
    }

    /**
     * Levels a camp's square: natural ground standing above the camp's floor is dug away (a few blocks up) and gaps
     * under it filled with dirt (a few blocks down), so a camp on choppy ground sits flat instead of being cut into
     * the slope.
     */
    static void levelGround(ServerLevel level, BlockPos at, int half) {
        levelGround(level, at, half, CAMP_STEEP + 6, CAMP_STEEP + 4, Blocks.DIRT.defaultBlockState());
    }

    /**
     * Grades the ring round a camp's clearing (centre {@code at}, floor at its y) into the land: each column out to
     * {@link #CAMP_TAPER} blocks is cut or filled toward the camp's level, eased, so the camp sits in the hillside
     * rather than on a pad with sheer walls. Built things, water and the trees' trunks are left alone.
     */
    public static void taper(ServerLevel level, BlockPos at, int half) {
        taper(level, at, half, null, null);
    }

    /** As above, with this ground and fill under it in place of grass and dirt (a planet's own), where given. */
    public static void taper(ServerLevel level, BlockPos at, int half, @javax.annotation.Nullable net.minecraft.world.level.block.state.BlockState ground,
                             @javax.annotation.Nullable net.minecraft.world.level.block.state.BlockState under) {
        int floor = at.getY() - 1, out = half + CAMP_TAPER;
        for (int dx = -out; dx <= out; dx++)
            for (int dz = -out; dz <= out; dz++) {
                int d = (int) Math.ceil(Math.sqrt(dx * dx + dz * dz) - (half + 0.5));
                if (d <= 0 || d > CAMP_TAPER) continue;
                int x = at.getX() + dx, z = at.getZ() + dz;
                if (!level.isLoaded(new BlockPos(x, floor, z))) continue;
                int top = groundY(level, x, z) - 1;
                BlockPos surfaceAt = new BlockPos(x, top, z);
                var s = level.getBlockState(surfaceAt);
                if (!level.getFluidState(surfaceAt).isEmpty() || built(level, surfaceAt)) continue;
                int target = dev.primordia.core.civ.rival.RivalCityLayout.taperHeight(floor, top, d, CAMP_TAPER);
                if (target == top) continue;
                var surface = ground != null ? ground : s.is(net.minecraft.tags.BlockTags.SAND) || s.is(Blocks.GRAVEL) || s.is(Blocks.SNOW_BLOCK) ? s : Blocks.GRASS_BLOCK.defaultBlockState();
                var fill = under != null ? under : s.is(net.minecraft.tags.BlockTags.SAND) ? s : Blocks.DIRT.defaultBlockState();
                if (target > top) for (int y = top; y < target; y++) level.setBlock(new BlockPos(x, y, z), fill, 2);
                else for (int y = top; y > target; y--) level.setBlock(new BlockPos(x, y, z), Blocks.AIR.defaultBlockState(), 2);
                level.setBlock(new BlockPos(x, target, z), surface, 2);
                // Plants and trunks left standing over a cut, or buried by a fill, go.
                for (int dy = 1; dy <= 16; dy++) {
                    BlockPos up = new BlockPos(x, target + dy, z);
                    var st = level.getBlockState(up);
                    if (st.isAir()) { if (dy > 2) break; continue; }
                    if (!(st.canBeReplaced() || dev.primordia.neoforge.work.Building.treePart(st)) || built(level, up)) break;
                    level.setBlock(up, Blocks.AIR.defaultBlockState(), 2);
                }
            }
    }

    /** As above, clearing {@code above} blocks up and filling with {@code fill} (netherrack under a Nether camp). */
    static void levelGround(ServerLevel level, BlockPos at, int half, int above, net.minecraft.world.level.block.state.BlockState fill) {
        levelGround(level, at, half, above, 4, fill);
    }

    /** As above, filling down to {@code below} blocks under the floor (a camp cut into a hillside needs more). */
    public static void levelGround(ServerLevel level, BlockPos at, int half, int above, int below, net.minecraft.world.level.block.state.BlockState fill) {
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int dx = -half; dx <= half; dx++)
            for (int dz = -half; dz <= half; dz++) {
                if (dx * dx + dz * dz > (half + 0.5) * (half + 0.5)) continue; // the camp is round
                for (int dy = 0; dy <= above; dy++) {
                    p.set(at.getX() + dx, at.getY() + dy, at.getZ() + dz);
                    var st = level.getBlockState(p);
                    if (!st.isAir() && !built(level, p)) level.setBlock(p, Blocks.AIR.defaultBlockState(), 2);
                }
                for (int dy = 1; dy <= below; dy++) {
                    p.set(at.getX() + dx, at.getY() - dy, at.getZ() + dz);
                    var st = level.getBlockState(p);
                    if (st.isAir() || st.canBeReplaced() || !level.getFluidState(p).isEmpty())
                        level.setBlock(p, fill, 2);
                    else break;
                }
            }
    }

    /**
     * Fills the camp's barrels with what a tribe keeps: food, bones, feathers, string and the odd flint (0.19.0
     * playtest: "barrels could be lootable"). Taking from them is theft: see {@link CampStores}.
     */
    static void stockBarrels(ServerLevel level, BlockPos at, int half, long seed) {
        stockBarrels(level, at, half, seed, false);
    }

    /** As above; a Nether camp keeps hoglin meat and Nether goods instead. */
    static void stockBarrels(ServerLevel level, BlockPos at, int half, long seed, boolean nether) {
        var rng = net.minecraft.util.RandomSource.create(seed ^ at.asLong());
        net.minecraft.world.item.Item[] food = {net.minecraft.world.item.Items.SWEET_BERRIES, net.minecraft.world.item.Items.APPLE,
                net.minecraft.world.item.Items.BREAD, net.minecraft.world.item.Items.COOKED_MUTTON, net.minecraft.world.item.Items.DRIED_KELP,
                net.minecraft.world.item.Items.CARROT, net.minecraft.world.item.Items.POTATO, net.minecraft.world.item.Items.COOKED_COD};
        net.minecraft.world.item.Item[] goods = {net.minecraft.world.item.Items.BONE, net.minecraft.world.item.Items.FEATHER,
                net.minecraft.world.item.Items.STRING, net.minecraft.world.item.Items.FLINT, net.minecraft.world.item.Items.LEATHER,
                net.minecraft.world.item.Items.STICK, net.minecraft.world.item.Items.WHEAT};
        if (nether) {
            food = new net.minecraft.world.item.Item[]{net.minecraft.world.item.Items.COOKED_PORKCHOP, net.minecraft.world.item.Items.CRIMSON_FUNGUS,
                    net.minecraft.world.item.Items.WARPED_FUNGUS, net.minecraft.world.item.Items.COOKED_PORKCHOP};
            goods = new net.minecraft.world.item.Item[]{net.minecraft.world.item.Items.QUARTZ, net.minecraft.world.item.Items.GLOWSTONE_DUST,
                    net.minecraft.world.item.Items.NETHER_WART, net.minecraft.world.item.Items.MAGMA_CREAM, net.minecraft.world.item.Items.BLACKSTONE,
                    net.minecraft.world.item.Items.BONE};
        }
        stock(level, at, half, rng, food, goods);
    }

    /** The same for a camp of the sea or of the caves, with what is found there. */
    static void stockLow(ServerLevel level, BlockPos at, int half, long seed, boolean sea) {
        net.minecraft.world.item.Item[] food = sea ? new net.minecraft.world.item.Item[]{net.minecraft.world.item.Items.DRIED_KELP, net.minecraft.world.item.Items.COD,
                net.minecraft.world.item.Items.SALMON, dev.primordia.neoforge.wild.SeaMeals.SHELL_MEAT.get()}
                : new net.minecraft.world.item.Item[]{net.minecraft.world.item.Items.BROWN_MUSHROOM, net.minecraft.world.item.Items.RED_MUSHROOM, net.minecraft.world.item.Items.GLOW_BERRIES,
                net.minecraft.world.item.Items.MUSHROOM_STEW};
        net.minecraft.world.item.Item[] goods = sea ? new net.minecraft.world.item.Item[]{net.minecraft.world.item.Items.PRISMARINE_SHARD, net.minecraft.world.item.Items.INK_SAC,
                net.minecraft.world.item.Items.KELP, net.minecraft.world.item.Items.BONE, net.minecraft.world.item.Items.SEA_PICKLE}
                : new net.minecraft.world.item.Item[]{net.minecraft.world.item.Items.FLINT, net.minecraft.world.item.Items.BONE, net.minecraft.world.item.Items.STRING,
                net.minecraft.world.item.Items.RAW_COPPER, net.minecraft.world.item.Items.COAL};
        stock(level, at, half, net.minecraft.util.RandomSource.create(seed ^ at.asLong()), food, goods);
    }

    private static void stock(ServerLevel level, BlockPos at, int half, net.minecraft.util.RandomSource rng, net.minecraft.world.item.Item[] food, net.minecraft.world.item.Item[] goods) {
        for (BlockPos p : BlockPos.betweenClosed(at.offset(-half, -1, -half), at.offset(half, 3, half))) {
            if (!(level.getBlockEntity(p) instanceof net.minecraft.world.level.block.entity.BarrelBlockEntity barrel)) continue;
            int stacks = 3 + rng.nextInt(3);
            for (int i = 0; i < stacks; i++) {
                boolean isFood = rng.nextInt(3) > 0;
                var item = isFood ? food[rng.nextInt(food.length)] : goods[rng.nextInt(goods.length)];
                barrel.setItem(rng.nextInt(barrel.getContainerSize()), new net.minecraft.world.item.ItemStack(item, Math.min(item.getDefaultMaxStackSize(), 2 + rng.nextInt(isFood ? 6 : 4))));
            }
        }
    }

    // ---- the day ----------------------------------------------------------------------------------------------

    /** Dusk for every rival: gathering, regrowth, fading goodwill, the trade route's missed days, and won routes paying food. */
    static void dusk(MinecraftServer server) {
        RivalSavedData data = RivalSavedData.get(server);
        long day = WorldClock.day(server);
        for (RivalTribe r : data.all()) {
            if (r.isFree()) {
                RivalTribe next = r.freeDusk();
                if (next != r) data.put(next);
                if (!r.totemStanding()) raiseTotem(server, next);
                continue;
            }
            if (TribeSavedData.get(server).get(r.tribe()).isEmpty()) continue;
            if (r.won()) {
                if (r.routeFoodPerDay() > 0) Tribes.storeFood(server, r.tribe(), r.routeFoodPerDay());
                // Friends made by music walk over with a gift of food each dusk, for as long as they stay allies.
                if (r.friendGiftFood() > 0 && Alliances.isAlly(server, r)) {
                    int kept = Tribes.storeFood(server, r.tribe(), r.friendGiftFood());
                    ServerPlayer chief = TribeSavedData.get(server).get(r.tribe()).map(t -> server.getPlayerList().getPlayer(t.chief())).orElse(null);
                    if (chief != null && kept > 0) Notify.news(chief, Notify.Tone.NOTE, "tribe.rivals.friends_bring_food", r.name(), kept);
                }
                continue;
            }
            RivalTribe.Outcome o = r.gather(r.members() * GATHER_PER_MEMBER).dusk().tradeDayEnd(day);
            apply(server, r, o, "", false);
        }
    }

    // ---- the routes -------------------------------------------------------------------------------------------

    /**
     * A Trader's run with the rival's ask arrived. Returns whether it counted: at most one every
     * {@link RivalRules#DELIVERY_GAP_TICKS}.
     */
    public static boolean deliver(MinecraftServer server, UUID rival) {
        return deliver(server, rival, false);
    }

    /** As above; {@code byHand} is the chief's own load, which always counts (no gap). */
    public static boolean deliver(MinecraftServer server, UUID rival, boolean byHand) {
        Optional<RivalTribe> found = RivalSavedData.get(server).get(rival);
        if (found.isEmpty()) return false;
        RivalTribe r = found.get();
        RivalTribe.Outcome o = r.deliver(WorldClock.day(server), WorldClock.now(server), byHand);
        if (byHand) apply(server, r, o, "");
        else { // Traders alone warm a rival no further than gifts do
            int warmth = Outfits.warmth(server, r.tribe(), o.meterDelta());
            apply(server, r, new RivalTribe.Outcome(o.rival(), RivalRules.giftMeter(meter(server, r), warmth), 0), "", true, false);
        }
        if (o.rival().pactReady() && !r.pactReady()) pactOpens(server, o.rival());
        return o.rival() != r;
    }

    /**
     * Trader runs: with a Larder, each Trader carries {@link RivalRules#DELIVERY_FOOD} food from the store to one
     * rival whose next delivery can count (one every 5 minutes), the route furthest along first. Hostile rivals are
     * skipped.
     */
    public static void traderRuns(MinecraftServer server, Tribe t) {
        traderAsks(server, t);
        List<UUID> traders = new ArrayList<>();
        for (var m : t.members()) if (m.role().equals(dev.primordia.core.sim.Roles.TRADER)) traders.add(m.id());
        if (!RivalTribe.canTrade(t.larders(), traders.size())) return;
        long day = WorldClock.day(server), now = WorldClock.now(server);
        List<RivalTribe> open = new ArrayList<>();
        for (RivalTribe r : of(server, t.id()))
            if (!r.won() && r.trade().ready(now) && meter(server, r) < RivalRules.GIFT_METER_CAP && !RivalRules.raids(meter(server, r)) && !TraderWalk.bound(r.id())) open.add(r);
        open.sort(java.util.Comparator.comparingInt((RivalTribe r) -> -r.trade().deliveries()));
        ServerPlayer chief = server.getPlayerList().getPlayer(t.chief());
        traders.removeIf(TraderWalk::away); // a trader already on the road carries one load at a time
        for (int i = 0; i < Math.min(traders.size(), open.size()); i++) {
            RivalTribe r = open.get(i);
            int have = TribeSavedData.get(server).get(t.id()).map(Tribe::food).orElse(0);
            if (have < RivalRules.DELIVERY_FOOD) {
                if (chief != null && WorldClock.tryCooldown(server, "trader_food", t.id(), RivalRules.DELIVERY_GAP_TICKS))
                    Notify.bar(chief, Notify.Tone.NOTE, "tribe.rivals.traders_need_food_in", RivalRules.DELIVERY_FOOD, r.name());
                return;
            }
            Tribes.takeFood(server, t.id(), RivalRules.DELIVERY_FOOD); // loaded at the Larder
            // A trader whose rival's camp is near and loaded walks there (job system step 6); else the run is worked out here.
            if (TraderWalk.send(server, t, traders.get(i), r)) continue;
            delivered(server, t, r.id());
        }
    }

    /**
     * The chief hands a Trader the goods a rival asks for today (playtest 0.25.8: "the traders should ask the player
     * for the items to send to the tribes"): the trader takes one load and walks it to that rival's camp, where it
     * counts as the chief's own load would. True if the trader took the click.
     */
    public static boolean giveTrader(ServerPlayer p, CreatureEntity trader, ItemStack held) {
        Optional<Tribe> led = Tribes.ledBy(p);
        if (led.isEmpty() || !led.get().has(trader.getUUID()) || trader.isDowned()
                || !TribeRoles.roleOf(led.get(), trader.getUUID()).equals(dev.primordia.core.sim.Roles.TRADER)) return false;
        Tribe t = led.get();
        long day = WorldClock.day(p.server);
        RivalTribe to = null;
        for (RivalTribe r : of(p.server, t.id())) {
            if (r.won() || r.pactReady() || r.nether() || RivalRules.raids(meter(p.server, r)) || !isAsk(r.askToday(day), held)) continue;
            if (to == null || r.trade().deliveries() > to.trade().deliveries()) to = r; // the route furthest along first
        }
        if (to == null) return false;
        if (TraderWalk.bound(to.id())) {
            p.displayClientMessage(Notify.text("tribe.rivals.deal_on_its_way", to.name()), true);
            return true;
        }
        RivalRules.Ask ask = to.askToday(day);
        int load = to.dealOn(day).items();
        String what = ask.name().toLowerCase(java.util.Locale.ROOT);
        if (TraderWalk.away(trader.getUUID())) {
            p.displayClientMessage(Notify.text("tribe.rivals.trader_on_road"), true);
            return true;
        }
        int have = askCount(p, ask);
        if (have < load) {
            p.displayClientMessage(Notify.text("tribe.rivals.trader_needs_load", load, what, to.name(), have), true);
            return true;
        }
        takeAsk(p, ask, held, load);
        trader.celebrate();
        p.serverLevel().playSound(null, trader.blockPosition(), PrimordiaSounds.TRIBE_AGREE.get(), SoundSource.NEUTRAL, 0.8f, 1.1f);
        if (TraderWalk.send(p.server, t, trader.getUUID(), to, true))
            p.displayClientMessage(Notify.text("tribe.rivals.trader_sets_out", load, what, to.name()), true);
        else deliveredByHand(p.server, t, to.id(), to.trade().deal()); // too far to walk in view: carried there off-screen
        return true;
    }

    /** For game tests: whether this trader is out on a walk. */
    public static boolean forTestsTraderAway(UUID trader) { return TraderWalk.away(trader); }

    /** For game tests: drops a trader's walk and the tribe's rivals. */
    public static void forTestsForget(MinecraftServer server, UUID tribe, UUID trader) {
        TraderWalk.forget(trader);
        forget(server, tribe);
    }

    /**
     * A load the chief handed a trader for deal number {@code deal}, handed over at the rival's camp: it fills that
     * deal if it is still the open one, and tells the chief. If the deal lapsed or the pact opened on the way, the
     * load is taken as a gift instead.
     */
    static void deliveredByHand(MinecraftServer server, Tribe t, UUID rival, int deal) {
        ServerPlayer chief = server.getPlayerList().getPlayer(t.chief());
        Optional<RivalTribe> before = RivalSavedData.get(server).get(rival);
        if (before.isEmpty() || before.get().won()) return;
        if (before.get().pactReady() || before.get().trade().deal() != deal) {
            giveGift(server, before.get(), RivalRules.METER_GIFT);
            if (chief != null) Notify.news(chief, Notify.Tone.NOTE, "tribe.rivals.deal_gone_gift", before.get().name());
            return;
        }
        deliver(server, rival, true);
        if (chief == null) return;
        RivalSavedData.get(server).get(rival).ifPresent(after -> {
            if (!after.won()) Notify.news(chief, Notify.Tone.NOTE, "tribe.rivals.trader_filled_deal",
                    after.name(), warmth(server, after), JOIN);
        });
    }

    /**
     * Idle traders speak up: once every few minutes the chief is told what a Trader could carry and to whom, so the
     * trade route doesn't wait on the chief guessing (playtest 0.25.8).
     */
    static void traderAsks(MinecraftServer server, Tribe t) {
        ServerPlayer chief = server.getPlayerList().getPlayer(t.chief());
        if (chief == null) return;
        UUID idle = null;
        for (var m : t.members()) if (m.role().equals(dev.primordia.core.sim.Roles.TRADER) && !TraderWalk.away(m.id())) { idle = m.id(); break; }
        if (idle == null) return;
        long day = WorldClock.day(server);
        RivalTribe to = null;
        for (RivalTribe r : of(server, t.id())) {
            if (r.won() || r.pactReady() || r.nether() || RivalRules.raids(meter(server, r))) continue;
            if (to == null || r.trade().deliveries() > to.trade().deliveries()) to = r;
        }
        if (to == null || !WorldClock.tryCooldown(server, "trader_asks", t.id(), TRADER_ASK_TICKS)) return;
        dev.primordia.core.tribe.TradeDeals.Deal deal = to.dealOn(day);
        Notify.bar(chief, Notify.Tone.NOTE, "tribe.rivals.trader_asks", deal.items(), deal.ask().name().toLowerCase(java.util.Locale.ROOT), to.name(), dealWhen(deal, day));
    }

    /** How often an idle Trader asks its chief for goods to carry (4 minutes). */
    static final int TRADER_ASK_TICKS = 4 * 60 * 20;

    /** A trader's load handed over at a rival's camp: counts toward the trade route and tells the chief. */
    static void delivered(MinecraftServer server, Tribe t, UUID rival) {
        ServerPlayer chief = server.getPlayerList().getPlayer(t.chief());
        if (deliver(server, rival) && chief != null) {
            RivalSavedData.get(server).get(rival).ifPresent(after -> {
                if (!after.won()) Notify.news(chief, Notify.Tone.NOTE, meter(server, after) < RivalRules.GIFT_METER_CAP ? "tribe.rivals.trader_brought" : "tribe.rivals.trader_brought_cap",
                        after.name(), warmth(server, after), JOIN, after.name());
            });
        }
    }

    // ---- deals and the pact (Dec 2026) -------------------------------------------------------------------------

    /** "by tonight", "by tomorrow night" or "within 3 days", for a deal's deadline. */
    static String dealWhen(dev.primordia.core.tribe.TradeDeals.Deal deal, long day) {
        long left = deal.daysLeft(day);
        return left <= 1 ? "by tonight" : left == 2 ? "by tomorrow night" : "within " + left + " days";
    }

    private static final int JOIN = dev.primordia.core.tribe.RivalWants.JOIN;

    /** How far a rival has warmed, out of {@link dev.primordia.core.tribe.RivalWants#JOIN}. */
    static int warmth(MinecraftServer server, RivalTribe r) { return dev.primordia.core.tribe.RivalWants.along(meter(server, r)); }

    /** "berries", for a line that names what a rival asks for. */
    static String goods(RivalRules.Ask ask) { return ask.name().toLowerCase(java.util.Locale.ROOT); }

    /** The trade part of the look line: the open deal, or the pact waiting. */
    static String tradeWords(MinecraftServer server, RivalTribe r, long day) {
        if (r.pactReady()) {
            PactView v = pactTerms(server, r.id()).orElse(null);
            return v == null ? "the pact" : "a pact for " + v.asking() + " loads of " + v.goods();
        }
        var d = r.dealOn(day);
        return d.items() + " " + d.ask().name().toLowerCase(java.util.Locale.ROOT) + " " + dealWhen(d, day)
                + " (+" + r.dealMeter(d) + ")";
    }

    /** Enough has been traded: the chief is told the rival's chief will now talk terms. */
    static void pactOpens(MinecraftServer server, RivalTribe r) {
        ServerPlayer chief = TribeSavedData.get(server).get(r.tribe()).map(t -> server.getPlayerList().getPlayer(t.chief())).orElse(null);
        if (chief == null) return;
        pactTerms(server, r.id()).ifPresent(v ->
                Notify.news(chief, Notify.Tone.NEWS, "tribe.rivals.pact_opens", r.name(), v.asking(), v.goods(), v.items()));
    }

    /**
     * The pact as the chief talk screen shows it: the price the rival's chief asks now (in loads, and items of
     * {@code goods}), the offers under its lowest it will still hear today, and whether a price was agreed today.
     */
    public record PactView(UUID rival, int asking, String goods, int items, int triesLeft, boolean agreed) {}

    /** A day's haggling with one rival's chief: never saved, so a restart only gives back a day's tries. */
    private record Haggle(long day, int triesLeft, int price, boolean agreed) {}

    private static final dev.primordia.neoforge.util.ServerScoped<Map<UUID, Haggle>> HAGGLES =
            dev.primordia.neoforge.util.ServerScoped.of(HashMap::new); // memory-only: today's haggling; the pact itself is the saved route

    private static Haggle haggle(MinecraftServer server, RivalTribe r) {
        long day = WorldClock.day(server);
        Haggle h = HAGGLES.get().get(r.id());
        if (h != null && h.day() == day) return h;
        h = new Haggle(day, dev.primordia.core.tribe.PactRules.TRIES_PER_DAY,
                dev.primordia.core.tribe.PactRules.asking(meter(server, r), r.personality()), false);
        HAGGLES.get().put(r.id(), h);
        return h;
    }

    /** The pact's terms today, once enough has been traded and while the pact isn't paid. The talk screen's hook. */
    public static Optional<PactView> pactTerms(MinecraftServer server, UUID rival) {
        Optional<RivalTribe> found = RivalSavedData.get(server).get(rival);
        if (found.isEmpty() || !found.get().pactReady()) return Optional.empty();
        RivalTribe r = found.get();
        Haggle h = haggle(server, r);
        RivalRules.Ask ask = r.askToday(WorldClock.day(server));
        return Optional.of(new PactView(r.id(), h.price(), ask.name().toLowerCase(java.util.Locale.ROOT),
                h.price() * RivalRules.handLoad(ask), h.triesLeft(), h.agreed()));
    }

    /**
     * The chief offers {@code loads} for the pact: the talk screen's hook for haggling. Agreed, the price holds for
     * the day and is paid at the rival's Totem, or with {@link #payPact}. Returns the reply, or empty if there is no
     * pact to talk about (or the price is already agreed).
     */
    public static Optional<dev.primordia.core.tribe.PactRules.Reply> haggle(ServerPlayer p, UUID rival, int loads) {
        Optional<RivalTribe> found = RivalSavedData.get(p.server).get(rival);
        Optional<Tribe> led = Tribes.ledBy(p);
        if (found.isEmpty() || !found.get().pactReady() || led.isEmpty() || !led.get().id().equals(found.get().tribe()))
            return Optional.empty();
        RivalTribe r = found.get();
        Haggle h = haggle(p.server, r);
        if (h.agreed()) return Optional.empty();
        int lowest = dev.primordia.core.tribe.PactRules.lowest(meter(p.server, r), r.personality());
        var reply = dev.primordia.core.tribe.PactRules.reply(loads, h.price(), lowest, h.triesLeft());
        HAGGLES.get().put(r.id(), new Haggle(h.day(), reply.triesLeft(), reply.counter(),
                reply.answer() == dev.primordia.core.tribe.PactRules.Answer.AGREED));
        return Optional.of(reply);
    }

    /**
     * Pays the pact from the chief's inventory, {@code held} first: today's price in loads of the goods the rival
     * trades for. Returns whether it was paid; short of the goods, the chief is told.
     */
    public static boolean payPact(ServerPlayer p, UUID rival, ItemStack held) {
        Optional<PactView> terms = pactTerms(p.server, rival);
        Optional<RivalTribe> found = RivalSavedData.get(p.server).get(rival);
        if (terms.isEmpty() || found.isEmpty()) return false;
        PactView v = terms.get();
        RivalTribe r = found.get();
        RivalRules.Ask ask = r.askToday(WorldClock.day(p.server));
        int have = askCount(p, ask);
        if (have < v.items()) {
            p.displayClientMessage(Notify.text("tribe.rivals.pact_price", r.name(), v.asking(), v.items(), v.goods(), have), true);
            return false;
        }
        takeAsk(p, ask, held, v.items());
        sealPact(p.server, r.id());
        p.serverLevel().playSound(null, p.blockPosition(), PrimordiaSounds.TRIBE_AGREE.get(), SoundSource.NEUTRAL, 0.9f, 1.0f);
        return true;
    }

    /** Seals the pact once it is paid. Returns whether it did. */
    public static boolean sealPact(MinecraftServer server, UUID rival) {
        Optional<RivalTribe> found = RivalSavedData.get(server).get(rival);
        if (found.isEmpty() || !found.get().pactReady()) return false;
        RivalTribe r = found.get();
        HAGGLES.get().remove(r.id());
        apply(server, r, r.sealPact(), "", true, false);
        ServerPlayer chief = TribeSavedData.get(server).get(r.tribe()).map(t -> server.getPlayerList().getPlayer(t.chief())).orElse(null);
        if (chief != null) Notify.event(chief, "tribe", "tribe.rivals.pact_sealed", r.name(), dev.primordia.core.tribe.RivalWants.PACT);
        return true;
    }

    /**
     * Whether {@code stack} is what the rival asks for today, so the chief can carry a delivery by hand: a load of
     * {@link RivalRules#handLoad} items that counts at once. Spore's tribal stage wins friends with gifts; here the
     * right gift is trade.
     */
    public static boolean isAsk(RivalRules.Ask ask, ItemStack stack) {
        if (stack.isEmpty()) return false;
        String id = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath();
        return switch (ask) {
            case MEAT -> stack.is(net.minecraft.tags.ItemTags.MEAT);
            case FISH -> stack.is(net.minecraft.tags.ItemTags.FISHES);
            case BERRIES -> id.equals("sweet_berries") || id.equals("glow_berries");
            case CROPS -> stack.is(net.minecraft.world.item.Items.WHEAT) || stack.is(net.minecraft.world.item.Items.CARROT)
                    || stack.is(net.minecraft.world.item.Items.POTATO) || stack.is(net.minecraft.world.item.Items.BEETROOT)
                    || stack.is(net.minecraft.world.item.Items.MELON_SLICE) || stack.is(net.minecraft.world.item.Items.BREAD)
                    || stack.is(net.minecraft.world.item.Items.HAY_BLOCK);
            case WOOD -> stack.is(net.minecraft.tags.ItemTags.LOGS) || stack.is(net.minecraft.tags.ItemTags.PLANKS);
            case STONE -> stack.is(net.minecraft.tags.ItemTags.STONE_TOOL_MATERIALS) || stack.is(net.minecraft.world.item.Items.STONE);
            case WOOL -> stack.is(net.minecraft.tags.ItemTags.WOOL);
            case BONES -> stack.is(net.minecraft.world.item.Items.BONE) || stack.is(net.minecraft.world.item.Items.BONE_MEAL);
            case WATER -> stack.is(net.minecraft.world.item.Items.WATER_BUCKET);
        };
    }

    /** Items matching today's ask in the player's inventory. */
    public static int askCount(ServerPlayer p, RivalRules.Ask ask) {
        int n = 0;
        for (ItemStack s : p.getInventory().items) if (isAsk(ask, s)) n += s.getCount();
        for (ItemStack s : p.getInventory().offhand) if (isAsk(ask, s)) n += s.getCount();
        return n;
    }

    /** Takes {@code n} items of the ask from the player's inventory, the held stack first; water leaves its buckets. */
    public static void takeAsk(ServerPlayer p, RivalRules.Ask ask, ItemStack held, int n) {
        int left = n;
        List<ItemStack> stacks = new ArrayList<>();
        stacks.add(held);
        stacks.addAll(p.getInventory().items);
        stacks.addAll(p.getInventory().offhand);
        for (ItemStack s : stacks) {
            if (left == 0) break;
            if (!isAsk(ask, s)) continue;
            int take = Math.min(left, s.getCount());
            s.shrink(take);
            left -= take;
        }
        if (ask == RivalRules.Ask.WATER)
            for (int i = 0; i < n - left; i++)
                if (!p.getInventory().add(new ItemStack(net.minecraft.world.item.Items.BUCKET)))
                    p.drop(new ItemStack(net.minecraft.world.item.Items.BUCKET), false);
    }

    /** The chief played well at the rival with {@code band} kin beside them. */
    public static void trialPassed(MinecraftServer server, UUID rival, int band) {
        ChiefMemory.saw(server, rival, dev.primordia.core.tribe.RivalChiefTalk.Deed.SONG_GOOD);
        RivalSavedData.get(server).get(rival).ifPresent(r -> apply(server, r, r.trialPassed(server.overworld().getGameTime(), WorldClock.day(server), band), ""));
    }

    /** The rival won't listen to music again before game tick {@code tick} ({@link RivalTribe#restingUntil}). */
    public static void restUntil(MinecraftServer server, UUID rival, long tick) {
        RivalSavedData.get(server).get(rival).ifPresent(r -> apply(server, r, new RivalTribe.Outcome(r.restingUntil(tick), 0, 0), "", false));
    }

    public static void trialFailed(MinecraftServer server, UUID rival) {
        ChiefMemory.saw(server, rival, dev.primordia.core.tribe.RivalChiefTalk.Deed.SONG_BAD);
        RivalSavedData.get(server).get(rival).ifPresent(r ->
                apply(server, r, r.trialFailed(server.overworld().getGameTime()), ""));
    }

    public static void guardDefeated(MinecraftServer server, UUID rival) {
        ChiefMemory.saw(server, rival, dev.primordia.core.tribe.RivalChiefTalk.Deed.GUARD_FELL);
        RivalSavedData.get(server).get(rival).ifPresent(r -> apply(server, r, r.guardDefeated(), ""));
    }

    static void raiderDefeated(MinecraftServer server, UUID rival) {
        ChiefMemory.saw(server, rival, dev.primordia.core.tribe.RivalChiefTalk.Deed.RAIDERS_FELL);
        RivalSavedData.get(server).get(rival).ifPresent(r -> apply(server, r, r.raiderDefeated(), ""));
    }

    public static void chiefDefeated(MinecraftServer server, UUID rival) {
        RivalSavedData.get(server).get(rival).ifPresent(r -> apply(server, r,
                r.chiefDefeated(server.overworld().getGameTime()), "The " + r.name() + " is conquered. Their carving joins your Totem."));
    }

    /** Sets a camp's Totem up again where it stood, whatever is there now. Its chunk is loaded for it: one camp, at dusk or as it is taken on. */
    static void raiseTotem(MinecraftServer server, RivalTribe r) {
        ServerLevel level = levelOf(server, r.camp().dim());
        if (level == null || !r.placed()) return;
        BlockPos at = new BlockPos(r.camp().x(), r.camp().y(), r.camp().z());
        if (level.getBlockState(at).is(dev.primordia.neoforge.Primordia.RIVAL_TOTEM.get())) return;
        for (BlockPos p : List.of(at.above(), at)) if (!level.getBlockState(p).isAir()) level.destroyBlock(p, true);
        RivalTotemBlock.place(level, at);
        RivalTotemBlock.carve(level, r);
    }

    /** The rival Totem was broken by {@code by} (null for anything else). */
    public static void totemBroken(ServerLevel level, BlockPos pos, ServerPlayer by) {
        String dim = level.dimension().location().toString();
        RivalSavedData.get(level.getServer()).at(dim, pos.getX(), pos.getY(), pos.getZ()).ifPresent(r -> {
            RivalCamps.endTruce(r.id());
            if (r.isFree()) {
                RivalSavedData.get(level.getServer()).put(r.freeTotemLost());
                return;
            }
            apply(level.getServer(), r, r.totemBroken(level.getGameTime()), "The " + r.name() + " is conquered. Their carving joins your Totem.");
        });
    }

    /**
     * Whether {@code p} may conquer this rival by breaking its Totem or killing its guards: the tribe's chief and the
     * chief's teammates (0.16.3). Anyone else's blows don't count, so an outsider can't win a rival for someone.
     */
    public static boolean mayConquer(ServerPlayer p, RivalTribe r) {
        if (Stages.isSpawnling(p)) return false;
        return TribeSavedData.get(p.server).get(r.tribe()).map(t -> t.chief().equals(p.getUUID())
                || dev.primordia.neoforge.team.Teams.allied(p.server, t.chief(), p.getUUID())).orElse(false);
    }

    /**
     * A theft from a rival's store (the chief sneaking at its Totem, or a party raiding a camp barrel): the rival
     * loses the food and takes it badly, and the food goes to the thief's Totem. Returns the food kept, or -1 if
     * their store was empty.
     */
    static int steal(MinecraftServer server, RivalTribe r) {
        RivalTribe.Theft t = r.stealFood();
        if (t.taken() == 0) return -1;
        RivalCamps.endTruce(r.id()); // a robbed camp fights, fed or not
        ChiefMemory.saw(server, r.id(), dev.primordia.core.tribe.RivalChiefTalk.Deed.THEFT);
        RivalSavedData.get(server).put(t.rival());
        Relations.change(server, Side.tribe(r.tribe()), Side.tribe(r.id()), t.meterDelta());
        Alliances.ripple(server, r, t.meterDelta());
        return Tribes.storeFood(server, r.tribe(), t.taken());
    }

    /**
     * The chief holds the Chief's Staff out at a rival's Totem and demands tribute (brief T6): a rival the tribe's Show
     * outclasses by {@link dev.primordia.core.tribe.TribeRules#YIELD_RATIO} hands over food without a fight, and takes it
     * a little badly; one that doesn't refuses and takes it worse. Once a day per rival. Returns how the chief
     * answers, or empty when nobody heard (no tribe, or no staff raised).
     */
    static Optional<dev.primordia.core.tribe.RivalChiefTalk.Reply> demand(ServerPlayer p, RivalTribe r) {
        Optional<Tribe> t = TribeSavedData.get(p.server).get(r.tribe());
        if (t.isEmpty()) return Optional.empty();
        long today = WorldClock.day(p.server);
        TribeWorkData data = TribeWorkData.get(p.server);
        dev.primordia.core.tribe.TribeWork w = data.of(t.get());
        // Only someone who may command the tribe, with its staff raised at the Totem, speaks for it.
        if (!TribeRoles.mayCommand(p, t.get()) || !w.gear().staff()) {
            p.displayClientMessage(Notify.text("tribe.tools.demand_no_staff", t.get().name()), true);
            return Optional.empty();
        }
        if (!w.gear().mayDemand(r.id(), today)) {
            p.displayClientMessage(Notify.text("tribe.tools.demanded_today", r.name()), true);
            return Optional.of(dev.primordia.core.tribe.RivalChiefTalk.Reply.DEMAND_NOT_TODAY);
        }
        data.put(w.withGear(w.gear().withDemand(r.id(), today)));
        RivalCamps.endTruce(r.id());
        double ours = TribeTools.show(p.server, t.get()), theirs = dev.primordia.core.tribe.TribeRules.rivalShow(r.members(), r.size());
        ServerLevel level = p.serverLevel();
        BlockPos at = RivalCamps.campPos(r);
        if (!dev.primordia.core.tribe.TribeRules.yieldsToDemand(ours, theirs)) {
            Relations.change(p.server, Side.tribe(r.tribe()), Side.tribe(r.id()), dev.primordia.core.tribe.TribeRules.REFUSED_METER);
            level.playSound(null, at, net.minecraft.sounds.SoundEvents.VILLAGER_NO, SoundSource.NEUTRAL, 1f, 0.6f);
            p.displayClientMessage(Notify.text("tribe.tools.demand_refused", r.name(), Math.round(ours), Math.round(theirs)), true);
            ChiefMemory.saw(p.server, r.id(), dev.primordia.core.tribe.RivalChiefTalk.Deed.DEMAND_REFUSED);
            return Optional.of(dev.primordia.core.tribe.RivalChiefTalk.Reply.DEMAND_REFUSED);
        }
        int give = Math.min(r.food(), dev.primordia.core.tribe.TribeRules.TRIBUTE_FOOD);
        if (give > 0) RivalSavedData.get(p.server).put(r.paid(give));
        Relations.change(p.server, Side.tribe(r.tribe()), Side.tribe(r.id()), dev.primordia.core.tribe.TribeRules.TRIBUTE_METER);
        int kept = give > 0 ? Tribes.storeFood(p.server, r.tribe(), give) : 0;
        level.playSound(null, at, PrimordiaSounds.TRIBE_AGREE.get(), SoundSource.NEUTRAL, 0.8f, 0.7f);
        p.displayClientMessage(Notify.text("tribe.tools.demand_yielded", r.name(), kept), true);
        ChiefMemory.saw(p.server, r.id(), dev.primordia.core.tribe.RivalChiefTalk.Deed.DEMAND_PAID);
        return Optional.of(dev.primordia.core.tribe.RivalChiefTalk.Reply.DEMAND_YIELD);
    }

    /** The rival whose camp holds {@code pos}, if any: within its camp's square. */
    static Optional<RivalTribe> campAround(MinecraftServer server, String dim, BlockPos pos) {
        for (RivalTribe r : RivalSavedData.get(server).all())
            if (r.camp().dim().equals(dim) && Math.abs(r.camp().x() - pos.getX()) <= CAMP_HALF + 1
                    && Math.abs(r.camp().z() - pos.getZ()) <= CAMP_HALF + 1 && Math.abs(r.camp().y() - pos.getY()) <= 8) return Optional.of(r);
        return Optional.empty();
    }

    /** Whether the Totem at {@code pos}, if it is a rival's, may be broken by {@code p}. */
    public static boolean mayBreakTotem(ServerPlayer p, BlockPos pos) {
        ServerLevel level = p.serverLevel();
        pos = RivalTotemBlock.base(level.getBlockState(pos), pos);
        return RivalSavedData.get(p.server).at(level.dimension().location().toString(), pos.getX(), pos.getY(), pos.getZ())
                .map(r -> mayConquer(p, r) || p.isCreative() && p.hasPermissions(2)).orElse(true);
    }

    /** Whether {@code p} is on the side this rival faces: that tribe's chief or the chief's teammate, at any stage. */
    static boolean ourSide(ServerPlayer p, RivalTribe r) {
        return TribeSavedData.get(p.server).get(r.tribe()).map(t -> t.chief().equals(p.getUUID())
                || dev.primordia.neoforge.team.Teams.allied(p.server, t.chief(), p.getUUID())).orElse(false);
    }

    /**
     * Whether this rival's camp is closed to {@code p}: it faces someone else's tribe, so {@code p} can't break, loot
     * or attack there ({@link CampPeace}). Each tribe's rivals are its own story to win. An op in creative mode is
     * never kept out, and nor is anyone once the tribe it faced is gone.
     */
    public static boolean keptOut(ServerPlayer p, RivalTribe r) {
        if (p.isCreative() && p.hasPermissions(2)) return false;
        return TribeSavedData.get(p.server).get(r.tribe()).isPresent() && !ourSide(p, r);
    }

    /** The name of the chief whose tribe this rival faces, to tell an outsider whose rival it is; empty if unknown. */
    public static String ownerName(MinecraftServer server, RivalTribe r) {
        return TribeSavedData.get(server).get(r.tribe()).map(t -> {
            ServerPlayer online = server.getPlayerList().getPlayer(t.chief());
            if (online != null) return online.getGameProfile().getName();
            return Optional.ofNullable(server.getProfileCache()).flatMap(c -> c.get(t.chief())).map(g -> g.getName()).orElse("");
        }).orElse("");
    }

    /** Whether a rival now stands with the tribe it faced: its ally, or beaten by it. Never one that has broken with it since. */
    static boolean sidesWith(MinecraftServer server, RivalTribe r) {
        return Alliances.isAlly(server, r) || r.won() && !dev.primordia.core.tribe.RivalBonds.allyRoute(r);
    }

    /** What an outsider tried at a rival that faces another tribe. */
    public enum Tried { DEAL, TOPPLE, CAMP }

    /** The line for a player who tried something at a rival that faces another tribe: whose rival it is. */
    public static net.minecraft.network.chat.Component notYours(MinecraftServer server, RivalTribe r, Tried tried) {
        String owner = ownerName(server, r);
        String key = "tribe.rivals.not_your_" + switch (tried) { case DEAL -> "rival"; case TOPPLE -> "totem"; case CAMP -> "camp"; }
                + (sidesWith(server, r) ? "_ally" : RivalRules.mood(meter(server, r)) == RivalRules.Mood.FRIENDLY ? "_friend" : "");
        if (!owner.isEmpty()) return Notify.text(key, r.name(), owner);
        String unnamed = key + "_unnamed";
        return Notify.text(unnamed, r.name());
    }

    /** Why this rival won't deal with {@code p}: it faces another tribe, {@code p} is a Spawnling, or isn't the chief. */
    public static net.minecraft.network.chat.Component whyNoDeal(ServerPlayer p, RivalTribe r) {
        if (r.isFree()) return Villages.city(p.server, r.id()).map(c -> Notify.text("tribe.villages.answers_to", r.name(), c.name()))
                .orElseGet(() -> Notify.text("tribe.rivals.keep_to_themselves", r.name()));
        if (TribeSavedData.get(p.server).get(r.tribe()).isEmpty()) return Notify.text("tribe.rivals.ignores", r.name());
        if (!ourSide(p, r)) return notYours(p.server, r, Tried.DEAL);
        if (Stages.isSpawnling(p)) return Notify.text("tribe.rivals.ignores_spawnling", r.name());
        return Notify.text("tribe.rivals.chief_only", r.name());
    }

    /** Why {@code p} can't break the rival Totem at {@code pos}: it faces another tribe, by name, or only a chief's side may. */
    public static net.minecraft.network.chat.Component whyNoTopple(ServerPlayer p, BlockPos pos) {
        ServerLevel level = p.serverLevel();
        BlockPos base = RivalTotemBlock.base(level.getBlockState(pos), pos);
        return RivalSavedData.get(p.server).at(level.dimension().location().toString(), base.getX(), base.getY(), base.getZ())
                .filter(r -> keptOut(p, r)).map(r -> notYours(p.server, r, Tried.TOPPLE))
                .orElseGet(() -> Notify.text("team.player_property.only_chief_tribe_this"));
    }

    /** Whether {@code p} may deal with this rival: its tribe's chief, never a Spawnling. */
    public static boolean mayDeal(ServerPlayer p, RivalTribe r) {
        if (Stages.isSpawnling(p)) return false;
        return Tribes.ledBy(p).map(t -> t.id().equals(r.tribe())).orElse(false);
    }

    /**
     * The chief uses the rival Totem: holding food gives it as a gift (one item); sneaking with an empty hand
     * steals from their store into the tribe's. Returns whether anything happened.
     */
    /** Gifts counted today per rival: {day, count}. Not saved; a restart forgives a day's count at most. */
    static final dev.primordia.neoforge.util.ServerScoped<Map<UUID, long[]>> GIFTS = dev.primordia.neoforge.util.ServerScoped.of(() -> new HashMap<>()); // memory-only: a restart forgives a day's count at most

    static long[] gifts(MinecraftServer server, RivalTribe r) {
        long day = WorldClock.day(server);
        long[] g = GIFTS.get().computeIfAbsent(r.id(), k -> new long[]{day, 0});
        if (g[0] != day) { g[0] = day; g[1] = 0; }
        return g;
    }

    /** Whether the chief has fed this rival today: a counted gift, a load of what it trades or wants, its want met (a beast driven off is as good as a meal), or Sky Blossoms. */
    static boolean fedToday(MinecraftServer server, RivalTribe r) {
        return gifts(server, r)[1] > 0 || BLOSSOMS.get().getOrDefault(r.id(), -1L) == WorldClock.day(server) || r.trade().lastDay() == WorldClock.day(server)
                || r.meeting().loadsOn(WorldClock.day(server)) > 0 || r.meeting().met() && r.meeting().metDay() == WorldClock.day(server);
    }

    public static int forTestsSteal(MinecraftServer server, RivalTribe r) { return steal(server, r); }

    public static void forTestsPayOwed(MinecraftServer server, RivalTribe r) { payOwed(server, r); }

    public static boolean forTestsFedToday(MinecraftServer server, RivalTribe r) { return fedToday(server, r); }

    /** Rival → the day the chief last sent up Sky Blossoms over it. */
    private static final dev.primordia.neoforge.util.ServerScoped<Map<UUID, Long>> BLOSSOMS = dev.primordia.neoforge.util.ServerScoped.of(() -> new HashMap<>()); // memory-only: a day's welcome, as the gift count

    /** Sky Blossoms ({@link ChiefPowers}): warmth up to what gifts can reach, the day's welcome, and a minute's peace. */
    static void blossoms(MinecraftServer server, RivalTribe r) {
        BLOSSOMS.get().put(r.id(), WorldClock.day(server));
        ChiefMemory.saw(server, r.id(), dev.primordia.core.tribe.RivalChiefTalk.Deed.BLOSSOMS);
        RivalCamps.lowerGuard(server, r, "tribe.rivals.they_watch_the_sky");
        apply(server, r, new RivalTribe.Outcome(r, RivalRules.giftMeter(meter(server, r), dev.primordia.core.tribe.ChiefPower.BLOSSOM_METER), 0), "", true, false);
    }

    /** Gifts this rival will still count today. */
    public static int giftsLeft(MinecraftServer server, RivalTribe r) {
        return (int) Math.max(0, RivalRules.GIFTS_PER_DAY - gifts(server, r)[1]);
    }

    /**
     * One gift to a rival: goodwill, and up to {@code delta} on the relation but never past what gifts alone can reach.
     * Nothing happens past today's count; the caller keeps the item then.
     */
    public static RivalRules.GiftTaken giveGift(MinecraftServer server, RivalTribe r, int delta) {
        long[] g = gifts(server, r);
        int meter = meter(server, r);
        RivalRules.GiftTaken taken = RivalRules.giftTaken((int) g[1], meter);
        if (taken == RivalRules.GiftTaken.TOO_MANY || r.won()) return taken;
        g[1]++;
        RivalCamps.fed(server, r);
        ChiefMemory.saw(server, r.id(), dev.primordia.core.tribe.RivalChiefTalk.Deed.GIFT);
        RivalTribe.Outcome o = r.gift();
        // The chief's Charisma warms a gift too, but never past what gifts alone can reach.
        apply(server, r, new RivalTribe.Outcome(o.rival(), RivalRules.giftMeter(meter, Outfits.warmth(server, r.tribe(), delta)), o.dna()), "", true, false);
        return taken;
    }

    public static boolean use(ServerPlayer p, BlockPos pos, ItemStack held) {
        ServerLevel level = p.serverLevel();
        String dim = level.dimension().location().toString();
        Optional<RivalTribe> found = RivalSavedData.get(p.server).at(dim, pos.getX(), pos.getY(), pos.getZ());
        if (found.isEmpty()) return false;
        RivalTribe r = found.get();
        if (held.isEmpty() && p.isShiftKeyDown() && VillageRaids.start(p, r)) return true;
        if (!mayDeal(p, r)) {
            p.displayClientMessage(whyNoDeal(p, r), true);
            return true;
        }
        if (r.nether() && NetherCamps.barter(p, r, held)) return true;
        if (r.won()) {
            if (Alliances.use(p, r, held)) return true;
            p.displayClientMessage(Notify.text("tribe.rivals.already_follows", r.name(), routeWords(r)), true);
            return true;
        }
        if (held.is(TribeTools.CHIEF_STAFF.get())) {
            demand(p, r);
            return true;
        }
        if (held.isEmpty() && !p.isShiftKeyDown() && (RivalMeetings.accept(p, r) || RivalMeetings.challenge(p, r))) return true;
        if (RivalMusic.offer(p, r, held)) return true;
        if (RivalMeetings.load(p, r, held)) return true;
        long today = WorldClock.day(p.server);
        RivalRules.Ask ask = r.askToday(today);
        dev.primordia.core.tribe.TradeDeals.Deal deal = r.dealOn(today);
        // Food short of a load is a gift to a tribe not yet fed today, so "food first" never asks for sixteen berries.
        int wanted = r.pactReady() ? pactTerms(p.server, r.id()).map(PactView::items).orElse(deal.items()) : deal.items();
        boolean firstFood = held.has(DataComponents.FOOD) && !fedToday(p.server, r) && askCount(p, ask) < wanted;
        if (isAsk(ask, held) && !firstFood) {
            if (r.pactReady()) {
                payPact(p, r.id(), held);
                return true;
            }
            // The chief fills the open deal: it counts at once, and the next deal is posted.
            int load = deal.items(), have = askCount(p, ask);
            if (have < load) {
                p.displayClientMessage(Notify.text("tribe.rivals.bring_a_load", r.name(), load, ask.name().toLowerCase(), dealWhen(deal, today), have), true);
                return true;
            }
            takeAsk(p, ask, held, load);
            deliver(p.server, r.id(), true);
            ChiefMemory.saw(p.server, r.id(), dev.primordia.core.tribe.RivalChiefTalk.Deed.LOAD);
            dev.primordia.neoforge.progress.DailyInstincts.record(p, dev.primordia.core.progress.Instincts.Kind.RIVAL_GIFT);
            level.playSound(null, pos, PrimordiaSounds.TRIBE_AGREE.get(), SoundSource.NEUTRAL, 0.8f, 1.2f);
            RivalTribe now = RivalSavedData.get(p.server).get(r.id()).orElse(r);
            if (!now.won() && !now.pactReady()) {
                var next = now.dealOn(today);
                p.displayClientMessage(Notify.text("tribe.rivals.takes_a_load", r.name(), warmth(p.server, now), JOIN,
                        next.items(), next.ask().name().toLowerCase(java.util.Locale.ROOT), dealWhen(next, today)), true);
            }
            return true;
        }
        if (held.getItem() instanceof dev.primordia.neoforge.goods.GiftBundleItem) {
            // A Gift Bundle counts each food item in it as a gift, up to a few.
            int left = giftsLeft(p.server, r);
            if (left == 0) {
                p.displayClientMessage(Notify.text("tribe.rivals.enough_gifts_today", r.name()), true);
                return true;
            }
            int n = dev.primordia.neoforge.goods.GiftBundleItem.takeFood(held, Math.min(left, dev.primordia.neoforge.goods.GiftBundleItem.MAX_RIVAL_FOOD));
            if (n == 0) {
                p.displayClientMessage(Notify.text("tribe.rivals.only_takes_food", r.name()), true);
                return true;
            }
            for (int i = 0; i < n; i++) giveGift(p.server, RivalSavedData.get(p.server).get(r.id()).orElse(r), RivalRules.METER_GIFT);
            level.playSound(null, pos, PrimordiaSounds.TRIBE_AGREE.get(), SoundSource.NEUTRAL, 0.8f, 1.2f);
            p.displayClientMessage(Notify.text("tribe.rivals.accepts_gift_bundle_food", r.name(), n), true);
            dev.primordia.neoforge.progress.DailyInstincts.record(p, dev.primordia.core.progress.Instincts.Kind.RIVAL_GIFT);
            return true;
        }
        if (feed(p, r, held, pos).isPresent()) return true;
        if (held.isEmpty() && p.isShiftKeyDown()) {
            int kept = steal(p.server, r);
            if (kept < 0) {
                p.displayClientMessage(Notify.text("tribe.rivals.their_store_empty"), true);
                return true;
            }
            p.displayClientMessage(Notify.text("tribe.rivals.stole_food_from", kept, r.name()), true);
            return true;
        }
        long day = WorldClock.day(p.server);
        // How warm they are, what they want most, what they trade for and what they want to hear.
        String music = dev.primordia.core.tribe.MusicRules.words(r.wantedInstruments());
        var pers = r.personality();
        p.displayClientMessage(Notify.text("tribe.rivals.today_they_ask_for", r.name(), pers.fixed().label, (r.hiddenKnown() ? ", " + pers.hidden().label : ""),
                RivalRules.mood(meter(p.server, r)).name().toLowerCase(), warmth(p.server, r), JOIN, dev.primordia.core.tribe.RivalWants.words(r, day), tradeWords(p.server, r, day), music), true);
        return true;
    }

    /**
     * One held food item given to a rival as a gift, at its Totem or on its chief's talk screen. Returns how it was
     * taken, or empty if {@code held} isn't food; the item is kept when the day's gifts are used up.
     */
    static Optional<RivalRules.GiftTaken> feed(ServerPlayer p, RivalTribe r, ItemStack held, BlockPos soundAt) {
        if (held.get(DataComponents.FOOD) == null) return Optional.empty();
        RivalRules.GiftTaken taken = giveGift(p.server, r, RivalRules.METER_GIFT);
        if (taken == RivalRules.GiftTaken.TOO_MANY) {
            p.displayClientMessage(Notify.text("tribe.rivals.enough_gifts_today", r.name()), true);
            return Optional.of(taken);
        }
        held.shrink(1);
        p.serverLevel().playSound(null, soundAt, PrimordiaSounds.TRIBE_AGREE.get(), SoundSource.NEUTRAL, 0.8f, 1.2f);
        p.displayClientMessage(Notify.text(taken == RivalRules.GiftTaken.CAPPED ? "tribe.rivals.gift_warms_not_wins"
                : "tribe.rivals.accepts_gift", r.name()), true);
        dev.primordia.neoforge.progress.DailyInstincts.record(p, dev.primordia.core.progress.Instincts.Kind.RIVAL_GIFT);
        return Optional.of(taken);
    }

    /** Saves an outcome, moves the ledger meter, and pays and announces a win. */
    static void apply(MinecraftServer server, RivalTribe before, RivalTribe.Outcome o, String winLine) {
        apply(server, before, o, winLine, true);
    }

    /**
     * As above; {@code deliberate} acts (deliveries, trials, gifts, attacks) ripple to the rival's feuds and
     * friends, the day's own changes (a missed trade day) do not (docs/rival-relations.md).
     */
    static void apply(MinecraftServer server, RivalTribe before, RivalTribe.Outcome o, String winLine, boolean deliberate) {
        apply(server, before, o, winLine, deliberate, deliberate);
    }

    /** As above; {@code warm} raises a deed's warmth by the chief's Charisma ({@link Outfits#warmth}). */
    static void apply(MinecraftServer server, RivalTribe before, RivalTribe.Outcome o, String winLine, boolean deliberate, boolean warm) {
        if (before.isFree()) return; // it faces nobody: no route moves, no feeling changes
        RivalSavedData data = RivalSavedData.get(server);
        if (o.rival() != before) data.put(o.rival());
        int delta = warm ? Outfits.warmth(server, before.tribe(), o.meterDelta()) : o.meterDelta();
        if (delta != 0) Relations.change(server, Side.tribe(before.tribe()), Side.tribe(before.id()), delta);
        if (deliberate) Alliances.ripple(server, before, Math.min(o.meterDelta(), dev.primordia.core.tribe.RivalWants.RIPPLES));
        if (!o.won()) {
            if (delta > 0) RivalMeetings.offerIfReady(server, before.id());
            return;
        }
        Alliances.onWin(server, o.rival());
        if (o.rival().wonBy().filter(w -> w == RivalTribe.Route.RAID).isPresent()) dev.primordia.neoforge.civ.war.Recruits.beaten(server, before.id(), before.tribe());
        Optional<Tribe> tribe = TribeSavedData.get(server).get(before.tribe());
        if (tribe.isEmpty()) return;
        ServerPlayer chief = server.getPlayerList().getPlayer(tribe.get().chief());
        RivalTribe.Route route = o.rival().wonBy().orElseThrow();
        boolean pays = paysWinDna(server, tribe.get().chief(), route);
        data.oweSpoils(before.id());
        TribeCards.check(server, tribe.get()); // after the DNA check: the last win awards the tribe's card at once
        if (chief == null) {
            if (pays) data.owe(tribe.get().chief(), o.dna());
            return;
        }
        TribeUpgradeData.rivalSample(chief, before.species()); // a part from their bodies to take to the editor (0.17)
        dev.primordia.neoforge.stage.Transitions.award(chief, "discover/rival_won");
        dev.primordia.neoforge.data.Journals.note(chief, dev.primordia.core.journal.Chronicle.Kind.RIVAL, before.name(), route.name().toLowerCase(java.util.Locale.ROOT));
        dev.primordia.neoforge.progress.BodyGrowthEvents.rivalWon(chief, o.rival().id()); // and room on your body for it (0.26)
        if (pays) Progression.giveDna(chief, o.dna(), "won the " + before.name());
        else Notify.bar(chief, Notify.Tone.NOTE, "tribe.rivals.already_hold_this_route");
        if (route == RivalTribe.Route.RAID) {
            int joined = RivalCamps.survivorsJoin(server, o.rival(), chief);
            if (joined > 0) Notify.news(chief, Notify.Tone.NOTE, "tribe.rivals.their_survivors_joined_tribe", joined);
        }
        if (!winLine.isEmpty()) dev.primordia.neoforge.util.Notify.event(chief, "tribe", Component.literal(winLine).withStyle(ChatFormatting.GOLD));
        RivalView.Board b = board(server, tribe.get().id());
        // Say where the trophy went (playtest 0.25.8: the heads on the Totem went unnoticed until the fifth).
        Notify.news(chief, Notify.Tone.NEWS, "tribe.rivals.head_on_totem", before.name());
        Spoils.check(server);
        Notify.bar(chief, Notify.Tone.NOTE, "tribe.rivals.rival_tribes_won_needed", b.won(), b.needed(), (b.total() > b.needed() ? " (" + b.total() + " nearby)." : "."));
        // Room for one more member, and the tribes still out there take note.
        Notify.news(chief, Notify.Tone.NOTE, "tribe.rivals.room_for_more", RivalRules.ROOM_PER_WIN);
        if (b.won() < b.total())
            Notify.news(chief, Notify.Tone.NEWS, RivalRules.torches(b.won()) && !RivalRules.torches(b.won() - 1)
                    ? "tribe.rivals.others_tougher_with_fire" : "tribe.rivals.others_tougher");
        if (b.readyForTown()) Tribes.announceTown(server, tribe.get());
        else if (b.rivalsWon())
            Notify.event(chief, "tribe", "tribe.rivals.enough_rivals_are_won", TribeRules.TOWN_MEMBERS);
    }

    /**
     * Whether a win on {@code route} pays DNA: not if the player already earned that route's card on an earlier tribe,
     * so disbanding and re-founding can't farm DNA ({@link TribeCards#paysWinDna}).
     */
    static boolean paysWinDna(MinecraftServer server, UUID player, RivalTribe.Route route) {
        return TribeCards.paysWinDna(server, player, route);
    }

    // ---- helpers ----------------------------------------------------------------------------------------------

    static String routeWords(RivalTribe r) {
        return r.wonBy().map(w -> switch (w) {
            case RAID -> "conquered";
            case TRADE -> "trade allies";
            case TRIALS -> "befriended by music";
        }).orElse("");
    }

    /** Player data key: the rivals this chief's scouts have reported (the key is from when they were compasses). */
    static final String COMPASSES_GIVEN = "primordia_rival_compasses";

    /**
     * The scouts' report: once per rival, the online chief hears which way and how far its camp lies from the Totem
     * (rivals from before 0.16.2 too). No compass or coordinates (0.17.4 playtest: the glowing compass felt like
     * hand-holding); the goal tracker keeps the nearest unwon rival's direction ({@link #nextRivalWords}).
     */
    static void scoutReports(MinecraftServer server, Tribe t) {
        ServerPlayer chief = server.getPlayerList().getPlayer(t.chief());
        if (chief == null) return;
        // Under PlayerPersisted, which survives death, so a respawn doesn't report them again.
        var persisted = chief.getPersistentData().getCompound(net.minecraft.world.entity.player.Player.PERSISTED_NBT_TAG);
        var given = persisted.getList(COMPASSES_GIVEN, net.minecraft.nbt.Tag.TAG_STRING);
        java.util.Set<String> have = new java.util.HashSet<>();
        for (int i = 0; i < given.size(); i++) have.add(given.getString(i));
        for (RivalTribe r : RivalSavedData.get(server).of(t.id())) {
            if (r.won() || have.contains(r.id().toString())) continue;
            given.add(net.minecraft.nbt.StringTag.valueOf(r.id().toString()));
            Notify.event(chief, "tribe", "tribe.rivals.scouts_report_have_made", r.name(), distanceWords(t, r));
        }
        persisted.put(COMPASSES_GIVEN, given);
        chief.getPersistentData().put(net.minecraft.world.entity.player.Player.PERSISTED_NBT_TAG, persisted);
    }

    /**
     * The goal tracker's pointer to the nearest rival not yet won, from the Totem: "the Mossback Tribe, about 230
     * blocks north-east". Empty when every rival that has settled is won.
     */
    public static String nextRivalWords(MinecraftServer server, Tribe t) {
        return nextRival(server, t).map(r -> "the " + r.name() + ", " + distanceWords(t, r)).orElse("");
    }

    /** The rival the scouts point at: the nearest not yet won, Overworld camps first. */
    public static Optional<RivalTribe> nextRival(MinecraftServer server, Tribe t) {
        RivalTribe best = null;
        double bestD = Double.MAX_VALUE;
        for (RivalTribe r : RivalSavedData.get(server).of(t.id())) {
            if (r.won()) continue;
            // Overworld rivals first: a Nether camp is pointed to only once every Overworld one is won.
            double d = Math.hypot(r.camp().x() - t.totem().x(), r.camp().z() - t.totem().z()) + (r.nether() ? 1e9 : 0);
            if (d < bestD) { bestD = d; best = r; }
        }
        return Optional.ofNullable(best);
    }

    /** The next rival as the goal tracker's concrete step: its route under way and a hut that would help it. */
    public static dev.primordia.core.progress.FoundingGoals.RivalStep nextStep(MinecraftServer server, Tribe t) {
        Optional<RivalTribe> next = nextRival(server, t);
        if (next.isEmpty()) return null;
        RivalTribe r = next.get();
        RivalView v = RivalView.of(r, meter(server, r));
        Optional<RivalTribe.Route> route = v.route();
        HutKind helps = route.map(x -> switch (x) {
            case TRADE -> t.larders() == 0 ? HutKind.LARDER : null;
            case RAID -> TribeRoles.work(server, t).built(HutKind.WATCH_POST) == 0 ? HutKind.WATCH_POST : null;
            case TRIALS -> TribeRoles.work(server, t).built(HutKind.DRUM_CIRCLE) == 0 ? HutKind.DRUM_CIRCLE : null;
        }).orElse(null);
        // A hut already staked for this is on its own line ("Your builder is raising the Larder").
        HutKind hut = helps != null && TribeHuts.progress(server, t.id()).map(h -> h.hut().equals(helps.id())).orElse(false) ? null : helps;
        return new dev.primordia.core.progress.FoundingGoals.RivalStep("the " + r.name(), "the " + r.name() + ", " + distanceWords(t, r),
                route.map(x -> x.name().toLowerCase(java.util.Locale.ROOT)).orElse(""), v.progress(), v.target(), goods(r.askToday(WorldClock.day(server))),
                hut == null ? "" : hut.title(), hut == null ? "" : hut.effect(), missingInstrument(server, t, r), dev.primordia.core.tribe.RivalWants.words(r, WorldClock.day(server)));
    }

    /**
     * What a player looking at a rival tribe's member is told (the look card): the rival's name, its mood (friendly,
     * wary, hostile, or won), and the instruments it listens to while it can still be won. Empty for anything else.
     */
    public static Optional<String[]> lookAt(ServerPlayer p, net.minecraft.world.entity.Entity e) {
        return RivalCamps.rivalOf(e).flatMap(id -> RivalSavedData.get(p.server).get(id)).map(r -> new String[] {r.name(),
                r.won() ? "won" : RivalRules.mood(meter(p.server, r)).name().toLowerCase(java.util.Locale.ROOT),
                r.won() ? "" : dev.primordia.core.tribe.MusicRules.words(r.wantedInstruments())});
    }

    /** The first instrument this rival wants to hear that the tribe's chief doesn't carry, or empty (also when offline). */
    static String missingInstrument(MinecraftServer server, Tribe t, RivalTribe r) {
        ServerPlayer chief = server.getPlayerList().getPlayer(t.chief());
        if (chief == null) return "";
        List<dev.primordia.core.tribe.MusicRules.Instrument> missing =
                dev.primordia.core.tribe.MusicRules.missing(r.wantedInstruments(), RivalMusic.owned(chief));
        return missing.isEmpty() ? "" : missing.get(0).title;
    }

    static String distanceWords(Tribe t, RivalTribe r) {
        if (r.nether()) return NetherCamps.distanceWords(t, r);
        int dx = r.camp().x() - t.totem().x(), dz = r.camp().z() - t.totem().z();
        int dist = (int) Math.round(Math.hypot(dx, dz));
        String[] dirs = {"north", "north-east", "east", "south-east", "south", "south-west", "west", "north-west"};
        float bearing = dev.primordia.core.tribe.RivalRaidView.bearing(t.totem().x(), t.totem().z(), r.camp().x(), r.camp().z());
        return "about " + dist + " blocks " + dirs[Math.round(bearing / 45f) % 8];
    }

    /**
     * Where a creature stands at {@code x, z}: the ground in the Overworld, beside a hut and never on it; in a world with a roof (the
     * Nether) the open floor nearest {@code nearY}, so nobody is put on the roof.
     */
    public static BlockPos stand(ServerLevel level, int x, int z, int nearY) {
        if (!level.dimensionType().hasCeiling() || nearY == RivalTribe.UNPLACED) return dev.primordia.neoforge.civ.road.Grounds.ground(level, x, z);
        return new BlockPos(x, NetherCamps.floorNear(level, x, z, nearY, 8).orElse(nearY), z);
    }

    static ServerLevel levelOf(MinecraftServer server, String dim) {
        for (ServerLevel l : server.getAllLevels()) if (l.dimension().location().toString().equals(dim)) return l;
        return null;
    }

    /** Reads {@code data/primordia/tribe/rivals.json}; a missing or broken file keeps the spec's defaults. */
    static final class ConfigLoader extends SimplePreparableReloadListener<RivalsConfig> {
        @Override
        protected RivalsConfig prepare(ResourceManager rm, ProfilerFiller profiler) {
            return rm.getResource(CONFIG).map(res -> {
                try (Reader reader = res.openAsReader()) {
                    return parse(JsonParser.parseReader(reader).getAsJsonObject());
                } catch (Exception e) {
                    LOGGER.warn("Bad {}: {}", CONFIG, e.getMessage());
                    return RivalsConfig.DEFAULT;
                }
            }).orElse(RivalsConfig.DEFAULT);
        }

        @Override
        protected void apply(RivalsConfig c, ResourceManager rm, ProfilerFiller profiler) {
            config = c;
        }
    }

    static RivalsConfig parse(JsonObject o) {
        RivalsConfig d = RivalsConfig.DEFAULT;
        List<Integer> sizes = new ArrayList<>();
        if (o.has("sizes")) for (JsonElement e : o.getAsJsonArray("sizes")) sizes.add(e.getAsInt());
        else sizes.addAll(d.sizes());
        JsonObject dist = o.has("spawn_distance") ? o.getAsJsonObject("spawn_distance") : new JsonObject();
        return new RivalsConfig(o.has("count") ? o.get("count").getAsInt() : d.count(), sizes,
                o.has("release_population") ? o.get("release_population").getAsInt() : d.releasePopulation(),
                dist.has("min") ? dist.get("min").getAsInt() : d.minDistance(),
                dist.has("max") ? dist.get("max").getAsInt() : d.maxDistance(),
                o.has("wins_needed") ? o.get("wins_needed").getAsInt() : o.has("count") ? 0 : d.winsNeeded());
    }
}
