package dev.primordia.neoforge.tribe;

import dev.primordia.neoforge.util.Notify;

import dev.primordia.core.faction.Side;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.progress.Diet;
import dev.primordia.core.tribe.CampPlan;
import dev.primordia.core.tribe.NetherCampRules;
import dev.primordia.core.tribe.RivalRules;
import dev.primordia.core.tribe.RivalTribe;
import dev.primordia.core.tribe.Tribe;
import dev.primordia.neoforge.PrimordiaConfig;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.data.PartDataLoader;
import dev.primordia.neoforge.faction.Relations;
import dev.primordia.neoforge.progress.WildSpawns;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.neoforge.species.SpeciesRegistry;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Random;
import java.util.UUID;

/**
 * Nether rival camps, server side (Nether integration design, step 3). A tribe's first Nether rival settles the first
 * time one of its players enters the Nether, near the spot under its Totem (one Nether block is eight Overworld
 * blocks), on a cavern floor above the lava sea. A second settles once the first is won. They use the whole rival
 * system, except that they never raid through a portal; they barter Nether goods for Overworld ones at their Totem;
 * and once won by trade or trials their species is calm to the tribe across the Nether. The rules are in
 * {@link NetherCampRules}; the five hut kits are in {@link CampPlan}.
 */
public final class NetherCamps {
    private NetherCamps() {}

    static void register() {
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerChangedDimensionEvent e) -> {
            if (e.getTo() == Level.NETHER && e.getEntity() instanceof ServerPlayer p) entered(p);
        });
    }

    /** A player entered the Nether: if they belong to a tribe, its Nether rivals settle now. */
    static void entered(ServerPlayer p) {
        tribeOf(p).ifPresent(t -> ensure(p.server, t));
    }

    /** The tribe {@code p} leads, or whose chief they are a teammate of. */
    static Optional<Tribe> tribeOf(ServerPlayer p) {
        Optional<Tribe> led = Tribes.ledBy(p);
        if (led.isPresent()) return led;
        for (Tribe t : TribeSavedData.get(p.server).all())
            if (dev.primordia.neoforge.team.Teams.allied(p.server, t.chief(), p.getUUID())) return Optional.of(t);
        return Optional.empty();
    }

    /** The periodic check: a tribe that has been to the Nether gets its second rival once the first is won. */
    static void topUp(MinecraftServer server, Tribe t) {
        if (Rivals.of(server, t.id()).stream().anyMatch(RivalTribe::nether)) ensure(server, t);
    }

    /** Adds the Nether rivals {@code t} is due and returns them. Only for a tribe whose Totem is in the Overworld. */
    public static List<RivalTribe> ensure(MinecraftServer server, Tribe t) {
        List<RivalTribe> mine = new java.util.ArrayList<>(Rivals.of(server, t.id()).stream().filter(RivalTribe::nether).toList());
        if (!PrimordiaConfig.get(PrimordiaConfig.RIVALS) || !t.totem().dim().equals(Level.OVERWORLD.location().toString())) return mine;
        ServerLevel nether = server.getLevel(Level.NETHER);
        if (nether == null) return mine;
        RivalSavedData data = RivalSavedData.get(server);
        int won = (int) mine.stream().filter(RivalTribe::won).count();
        while (mine.size() < NetherCampRules.due(mine.size(), won)) {
            RivalTribe r = create(nether, t, Rivals.of(server, t.id()).size(), mine.size());
            data.put(r);
            mine.add(r);
            Relations.change(server, Side.tribe(t.id()), Side.tribe(r.id()), r.startMeter());
            ServerPlayer chief = server.getPlayerList().getPlayer(t.chief());
            if (chief != null)
                Notify.event(chief, "tribe", "tribe.nether_camps.nether_tribe_lives_below", r.name(), distanceWords(t, r));
        }
        return mine;
    }

    /** A new Nether rival: a species native to its camp's Nether biome, its camp chosen but not yet built. */
    static RivalTribe create(ServerLevel nether, Tribe t, int index, int n) {
        long seed = nether.getSeed() ^ t.id().getLeastSignificantBits() * 37 + (index + 1) * 0x9E3779B97F4A7C15L;
        Random rng = new Random(seed);
        int ax = NetherCampRules.below(t.totem().x()), az = NetherCampRules.below(t.totem().z());
        RivalRules.Spot spot = NetherCampRules.spot(n, ax, az, rng);
        Holder<Biome> biome = nether.getBiome(new BlockPos(spot.x(), 64, spot.z()));
        String biomeId = biome.unwrapKey().map(k -> k.location().toString()).orElse("minecraft:nether_wastes");
        Genome body = WildSpawns.designFor(nether, biomeId, biome, Math.floorMod(seed, WildSpawns.SPECIES_PER_BIOME));
        SpeciesRegistry.get(nether.getServer()).ensureWild(body, body.name());
        Diet diet = Diet.of(body, PartDataLoader.INSTANCE);
        return RivalTribe.appear(UUID.randomUUID(), t.id(), index, body.name() + " Tribe", seed, body.id(), diet,
                body.paint().base(), new Tribe.Totem(NetherCampRules.NETHER, spot.x(), RivalTribe.UNPLACED, spot.z()),
                RivalRules.size(Rivals.config(), index));
    }

    // ---- the site ---------------------------------------------------------------------------------------------

    static boolean solid(ServerLevel level, BlockPos pos) {
        BlockState s = level.getBlockState(pos);
        return level.getFluidState(pos).isEmpty() && s.isFaceSturdy(level, pos, Direction.UP) && !s.is(Blocks.BEDROCK)
                && !s.is(Blocks.MAGMA_BLOCK);
    }

    static boolean open(ServerLevel level, BlockPos pos) {
        BlockState s = level.getBlockState(pos);
        return level.getFluidState(pos).isEmpty() && (s.isAir() || s.canBeReplaced());
    }

    /** A floor at {@code x, z} within {@code reach} of {@code nearY}: solid underfoot and three blocks of room, nearest first. */
    public static OptionalInt floorNear(ServerLevel level, int x, int z, int nearY, int reach) {
        for (int d = 0; d <= reach; d++)
            for (int sign = 1; sign >= -1; sign -= 2) {
                int y = nearY + sign * d;
                BlockPos at = new BlockPos(x, y, z);
                if (solid(level, at.below()) && open(level, at) && open(level, at.above()) && open(level, at.above(2)))
                    return OptionalInt.of(y);
                if (d == 0) break;
            }
        return OptionalInt.empty();
    }

    /**
     * The floor a Nether camp centred at {@code x, z} would stand on, if the spot fits: a cavern floor above the lava
     * sea where most of a 25-block disc has ground within three blocks of it and none of it is lava. Empty if it doesn't
     * fit; the caller checks the chunks are loaded first.
     */
    public static OptionalInt floor(ServerLevel level, int x, int z) {
        for (int y = NetherCampRules.FLOOR_MAX; y >= NetherCampRules.FLOOR_MIN; y--) {
            BlockPos at = new BlockPos(x, y, z);
            if (!(solid(level, at.below()) && open(level, at) && open(level, at.above()) && open(level, at.above(2)))) continue;
            int ok = 0, total = 0;
            boolean lava = false;
            for (int dx = -12; dx <= 12 && !lava; dx += 3)
                for (int dz = -12; dz <= 12; dz += 3) {
                    if (dx * dx + dz * dz > 144) continue;
                    total++;
                    for (int dy = -3; dy <= 1; dy++)
                        if (!level.getFluidState(new BlockPos(x + dx, y + dy, z + dz)).isEmpty()) lava = true;
                    if (floorNear(level, x + dx, z + dz, y, 3).isPresent()) ok++;
                }
            if (!lava && ok * 4 >= total * 3) return OptionalInt.of(y);
            y -= 4; // a ledge that doesn't fit: look further down past it
        }
        return OptionalInt.empty();
    }

    /** Whether the camp's square round {@code x, z} is loaded. */
    static boolean loaded(ServerLevel level, int x, int z) {
        int h = Rivals.CAMP_HALF;
        for (int dx = -h; dx <= h; dx += 2 * h)
            for (int dz = -h; dz <= h; dz += 2 * h)
                if (!level.hasChunkAt(new BlockPos(x + dx, 0, z + dz))) return false;
        return true;
    }

    /** Whether another camp or someone's land is too close to {@code x, z} for this rival. */
    static boolean taken(MinecraftServer server, RivalTribe r, int x, int z) {
        for (RivalTribe o : RivalSavedData.get(server).all())
            if (!o.id().equals(r.id()) && o.camp().dim().equals(r.camp().dim())
                    && Math.abs(o.camp().x() - x) < Rivals.CAMP_SPACING && Math.abs(o.camp().z() - z) < Rivals.CAMP_SPACING) return true;
        return Tribes.reservedBy(server, dev.primordia.core.claim.ChunkRef.ofBlock(r.camp().dim(), x, z))
                .filter(c -> !c.id().equals(r.id())).isPresent();
    }

    /**
     * Builds an unplaced Nether camp if its spot is loaded and fits; otherwise moves it to the nearest loaded spot that
     * fits round the spot under the Totem, or to the first not yet loaded, to be checked when someone comes near.
     */
    static RivalTribe build(MinecraftServer server, ServerLevel level, RivalTribe r) {
        int x = r.camp().x(), z = r.camp().z();
        if (!loaded(level, x, z)) return r;
        OptionalInt y = taken(server, r, x, z) ? OptionalInt.empty() : floor(level, x, z);
        if (y.isPresent()) return r.placedAt(buildAt(level, r, x, z, y.getAsInt()).getY());
        Optional<Tribe> t = TribeSavedData.get(server).get(r.tribe());
        if (t.isEmpty()) return r;
        int ax = NetherCampRules.below(t.get().totem().x()), az = NetherCampRules.below(t.get().totem().z());
        RivalRules.Spot unknown = null;
        for (RivalRules.Spot s : NetherCampRules.candidates(ax, az)) {
            if (s.x() == x && s.z() == z || taken(server, r, s.x(), s.z())) continue;
            if (!loaded(level, s.x(), s.z())) {
                if (unknown == null) unknown = s;
                continue;
            }
            OptionalInt fy = floor(level, s.x(), s.z());
            if (fy.isPresent()) return r.movedTo(s.x(), s.z()).placedAt(buildAt(level, r.movedTo(s.x(), s.z()), s.x(), s.z(), fy.getAsInt()).getY());
        }
        return unknown == null ? r : r.movedTo(unknown.x(), unknown.z());
    }

    /** Clears the cavern over the camp, seals lava round it, and stamps the camp. Returns the Totem's lower half. */
    static BlockPos buildAt(ServerLevel level, RivalTribe r, int x, int z, int floorY) {
        BlockPos totem = RivalCampBuilder.build(level, r, x, z, floorY);
        sealLava(level, new BlockPos(x, floorY, z));
        return totem;
    }

    /** Lava next to the cleared cavern would pour in: the shell round it becomes netherrack wherever there is lava. */
    static void sealLava(ServerLevel level, BlockPos centre) {
        int r = CampPlan.REACH + 3;
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int dx = -r; dx <= r; dx++)
            for (int dz = -r; dz <= r; dz++)
                for (int dy = -2; dy <= NetherCampRules.CLEAR_ABOVE + 2; dy++) {
                    p.set(centre.getX() + dx, centre.getY() + dy, centre.getZ() + dz);
                    if (level.isLoaded(p) && !level.getFluidState(p).isEmpty())
                        level.setBlock(p, Blocks.NETHERRACK.defaultBlockState(), 2);
                }
    }

    // ---- words ------------------------------------------------------------------------------------------------

    /** "in the Nether, about 40 blocks south-west of the spot under your Totem". */
    static String distanceWords(Tribe t, RivalTribe r) {
        int ax = NetherCampRules.below(t.totem().x()), az = NetherCampRules.below(t.totem().z());
        int dist = (int) Math.round(Math.hypot(r.camp().x() - ax, r.camp().z() - az));
        String[] dirs = {"north", "north-east", "east", "south-east", "south", "south-west", "west", "north-west"};
        float bearing = dev.primordia.core.tribe.RivalRaidView.bearing(ax, az, r.camp().x(), r.camp().z());
        return "in the Nether, about " + dist + " blocks " + dirs[Math.round(bearing / 45f) % 8] + " of the spot under your Totem";
    }

    // ---- barter -----------------------------------------------------------------------------------------------

    /** Trades made today, by rival: (day, count). Kept in memory; a restart only gives a fresh day's stock. */
    private static final dev.primordia.neoforge.util.ServerScoped<Map<UUID, long[]>> traded = dev.primordia.neoforge.util.ServerScoped.of(() -> new HashMap<>()); // memory-only: a restart only gives a fresh day's stock

    /** The kind of Overworld good {@code held} is to a Nether rival, if it wants it. */
    static Optional<RivalRules.Ask> want(ItemStack held) {
        if (held.isEmpty()) return Optional.empty();
        if (held.is(net.minecraft.tags.ItemTags.LOGS) && !held.is(net.minecraft.tags.ItemTags.NON_FLAMMABLE_WOOD)
                || held.is(net.minecraft.tags.ItemTags.PLANKS) && !held.is(net.minecraft.tags.ItemTags.NON_FLAMMABLE_WOOD))
            return Optional.of(RivalRules.Ask.WOOD);
        if (held.is(Items.HAY_BLOCK) || held.is(Items.WHEAT)) return Optional.of(RivalRules.Ask.CROPS);
        if (held.is(net.minecraft.tags.ItemTags.WOOL)) return Optional.of(RivalRules.Ask.WOOL);
        if (held.is(Items.WATER_BUCKET)) return Optional.of(RivalRules.Ask.WATER);
        return Optional.empty();
    }

    /**
     * The chief barters at a Nether rival's Totem (design: "They sell what your tribe cannot gather"): a lot of wood,
     * hay, wool or a water bucket for quartz, glowstone, wart, magma cream or blackstone, a few times a day. Hostile
     * rivals don't trade, and today's ask, when the chief carries a full load of it, goes to the trade route instead.
     * Returns whether it was handled.
     */
    public static boolean barter(ServerPlayer p, RivalTribe r, ItemStack held) {
        Optional<RivalRules.Ask> kind = want(held);
        if (kind.isEmpty()) return false;
        long day = WorldClock.day(p.server);
        if (!r.won() && Rivals.isAsk(r.askToday(day), held)
                && Rivals.askCount(p, r.askToday(day)) >= (r.pactReady()
                        ? Rivals.pactTerms(p.server, r.id()).map(Rivals.PactView::items).orElse(Integer.MAX_VALUE)
                        : r.dealOn(day).items())) return false; // a full deal or the pact's price goes to the route
        if (!r.won() && RivalRules.raids(Rivals.meter(p.server, r))) {
            p.displayClientMessage(Notify.text("tribe.nether_camps.won_t_trade_with", r.name()), true);
            return true;
        }
        int price = NetherCampRules.price(kind.get(), held.is(Items.HAY_BLOCK));
        if (held.getCount() < price) {
            p.displayClientMessage(Notify.text("tribe.nether_camps.trade_for_at_time", r.name(), price), true);
            return true;
        }
        long[] today = traded.get().compute(r.id(), (k, v) -> v == null || v[0] != day ? new long[]{day, 0} : v);
        if (today[1] >= NetherCampRules.TRADES_PER_DAY) {
            p.displayClientMessage(Notify.text("tribe.nether_camps.have_nothing_more_trade", r.name()), true);
            return true;
        }
        NetherCampRules.Good good = NetherCampRules.goodOn(r.seed(), day, (int) today[1]);
        today[1]++;
        held.shrink(price);
        if (kind.get() == RivalRules.Ask.WATER) give(p, new ItemStack(Items.BUCKET));
        var item = BuiltInRegistries.ITEM.get(ResourceLocation.parse(good.item()));
        ItemStack got = new ItemStack(item, good.count());
        String words = got.getCount() + " " + got.getHoverName().getString();
        give(p, got);
        p.serverLevel().playSound(null, p.blockPosition(), PrimordiaSounds.TRADE_DEAL.get(), SoundSource.NEUTRAL, 0.7f, 1.0f);
        p.displayClientMessage(Notify.text("tribe.nether_camps.trade_more_today", r.name(), words, (NetherCampRules.TRADES_PER_DAY - today[1])), true);
        return true;
    }

    static void give(ServerPlayer p, ItemStack s) {
        if (!p.getInventory().add(s)) p.drop(s, false);
    }

    // ---- calm species -----------------------------------------------------------------------------------------

    /**
     * Whether {@code species} is calm to {@code p} across the Nether: a Nether rival of that species was won by trade
     * or trials by the tribe {@code p} leads or is a teammate in (design: "Allying with one makes its species calm").
     */
    public static boolean calmedByAlly(ServerPlayer p, String species) {
        if (species.isEmpty()) return false;
        for (RivalTribe r : RivalSavedData.get(p.server).all()) {
            if (!r.nether() || !r.species().toString().equals(species)) continue;
            if (r.wonBy().filter(w -> w != RivalTribe.Route.RAID).isEmpty()) continue;
            Optional<Tribe> t = TribeSavedData.get(p.server).get(r.tribe());
            if (t.isPresent() && (t.get().chief().equals(p.getUUID())
                    || dev.primordia.neoforge.team.Teams.allied(p.server, t.get().chief(), p.getUUID()))) return true;
        }
        return false;
    }
}
