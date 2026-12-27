package dev.primordia.neoforge.tribe;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.primordia.core.civ.rival.DryLand;
import dev.primordia.core.dwell.Dwelling;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.ownership.Owner;
import dev.primordia.core.tribe.CampPlan;
import dev.primordia.core.tribe.RivalTribe;
import dev.primordia.core.tribe.StoneTrade;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.save.SaveFormats;
import dev.primordia.neoforge.save.WorldCodecs;
import dev.primordia.neoforge.save.WorldStore;
import dev.primordia.neoforge.species.SpeciesRegistry;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import dev.primordia.neoforge.util.Where;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.trading.ItemCost;
import net.minecraft.world.item.trading.Merchant;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.item.trading.MerchantOffers;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Meeting Stones (docs/low-tribes.md): each tribe of the sea and the caves has a ring of stones on dry land near its camp,
 * round a pool one block deep, where one of them comes by day to trade with anybody. Nobody needs to dive or dig to meet
 * them. What they swap is in {@link StoneTrade}.
 */
public final class MeetingStones {
    private MeetingStones() {}

    /** One ring. {@code y} is the first free block over its ground, or {@link RivalTribe#UNPLACED} until it is built. */
    public record Ring(UUID tribe, int x, int y, int z) {
        boolean built() { return y != RivalTribe.UNPLACED; }

        /** The Meeting Stone in its middle. */
        BlockPos stone() { return new BlockPos(x, y, z); }
    }

    public record Rings(List<Ring> all) {
        static final Rings NONE = new Rings(List.of());

        public Rings { all = List.copyOf(all); }

        Rings with(Ring r) {
            List<Ring> out = new ArrayList<>(all);
            out.removeIf(o -> o.tribe().equals(r.tribe()));
            out.add(r);
            return new Rings(out);
        }

        Rings without(UUID tribe) { return new Rings(all.stream().filter(r -> !r.tribe().equals(tribe)).toList()); }

        Optional<Ring> of(UUID tribe) { return all.stream().filter(r -> r.tribe().equals(tribe)).findFirst(); }
    }

    /** World data {@code primordia_meeting_stones}. */
    public static final class Data extends WorldStore<Rings> {
        public static final String NAME = "primordia_meeting_stones";
        private static final Codec<Ring> RING = RecordCodecBuilder.create(i -> i.group(
                WorldCodecs.UUID.fieldOf("Tribe").forGetter(Ring::tribe),
                Codec.INT.fieldOf("X").forGetter(Ring::x),
                Codec.INT.fieldOf("Y").forGetter(Ring::y),
                Codec.INT.fieldOf("Z").forGetter(Ring::z)
        ).apply(i, Ring::new));
        static final Codec<Rings> CODEC = RecordCodecBuilder.create(i -> i.group(
                WorldCodecs.field(WorldCodecs.list(RING), "Rings", List.<Ring>of()).forGetter(Rings::all)
        ).apply(i, Rings::new));
        public static final Kind<Rings, Data> KIND = WorldStore.kind(NAME, SaveFormats.MEETING_STONES, CODEC, () -> Rings.NONE, Data::new);
        public static final Factory<Data> FACTORY = KIND.factory();

        private Data(Rings r) { super(KIND, r); }

        static Data get(MinecraftServer server) { return KIND.get(server); }
    }

    /** On whoever stands at the stones for its tribe. */
    private static final String TAG_ENVOY = "PrimordiaStones";
    /** How near a player has to be for one of them to be there, how near for it to stay, and how far it strays in its pool. */
    private static final int SHOW = 40, HIDE = 64, STRAY = 3;
    /** The ring's ground, blocks out from its middle. */
    private static final int REACH = 8, STEEP = 8;

    /** Each ring's envoy while somebody is near. */
    private static final ServerScoped<Map<UUID, UUID>> envoys = ServerScoped.of(HashMap::new); // memory-only: it comes again when somebody is near
    /** Places that turned out not to fit, for each ring. */
    private static final ServerScoped<Map<UUID, List<int[]>>> failed = ServerScoped.of(HashMap::new); // memory-only: a restart may look at one again
    /** What is left of today's trades, by tribe. */
    private static final ServerScoped<Map<UUID, Stock>> stock = ServerScoped.of(HashMap::new); // memory-only: a restart only gives a fresh day's stock
    /** Who has been told where which camp lies. */
    private static final ServerScoped<Set<String>> told = ServerScoped.of(HashSet::new); // memory-only: said again after a restart

    private record Stock(long day, MerchantOffers offers) {}

    public static void register() {
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGH, (PlayerInteractEvent.EntityInteract e) -> {
            if (!(e.getTarget() instanceof CreatureEntity c) || !isEnvoy(c)) return;
            e.setCanceled(true);
            e.setCancellationResult(InteractionResult.SUCCESS);
            if (e.getHand() == InteractionHand.MAIN_HAND && e.getEntity() instanceof ServerPlayer p) RivalCamps.rivalOf(c).ifPresent(id -> trade(p, id));
        });
    }

    static boolean isEnvoy(Entity e) { return e.getPersistentData().getBoolean(TAG_ENVOY); }

    private static Optional<RivalTribe> tribe(MinecraftServer server, UUID id) {
        return RivalSavedData.get(server).get(id).filter(r -> !r.dwelling().buildable());
    }

    // ---- placing ------------------------------------------------------------------------------------------------

    /** Finds a place for the stones of every tribe of the sea and the caves that has none. */
    public static void place(MinecraftServer server) {
        for (RivalTribe r : RivalSavedData.get(server).free())
            if (!r.dwelling().buildable() && Data.get(server).get().of(r.id()).isEmpty()) choose(server, r);
    }

    /** The nearest dry land to the camp, by the world's noise, that hasn't been tried. With none in reach the tribe has no stones. */
    private static void choose(MinecraftServer server, RivalTribe r) {
        ServerLevel level = Rivals.levelOf(server, r.camp().dim());
        if (level == null) return;
        DryLand.search(r.camp().x(), r.camp().z(), failed.get().getOrDefault(r.id(), List.of()), (x, z) -> !NetherCamps.taken(server, r, x, z) && Rivals.dry(level, x, z))
                .ifPresentOrElse(at -> Data.get(server).update(d -> d.with(new Ring(r.id(), at[0], RivalTribe.UNPLACED, at[1]))),
                        () -> Data.get(server).update(d -> d.without(r.id())));
    }

    /** The tribe is to live elsewhere: stones that aren't built yet go with it. */
    static void moved(MinecraftServer server, RivalTribe r) {
        if (Data.get(server).get().of(r.id()).filter(Ring::built).isPresent()) return;
        failed.get().remove(r.id());
        choose(server, r);
    }

    /** Where each ring stands or is to stand, for the list of the test tools. */
    public static List<String> list(MinecraftServer server) {
        return Data.get(server).get().all().stream().map(o -> "Meeting Stones of " + tribe(server, o.tribe()).map(RivalTribe::name).orElse("nobody")
                + (o.built() ? ", at " : ", not built yet, at ") + dev.primordia.core.text.Coords.of(o.x(), o.built() ? o.y() : 0, o.z())).toList();
    }

    // ---- once a second ------------------------------------------------------------------------------------------

    static void tick(MinecraftServer server) {
        for (Ring ring : Data.get(server).get().all()) {
            Optional<RivalTribe> r = tribe(server, ring.tribe());
            if (r.isEmpty()) { // the stones stand on, with nobody to come to them
                hide(server, ring.tribe());
                Data.get(server).update(d -> d.without(ring.tribe()));
                continue;
            }
            ServerLevel level = Rivals.levelOf(server, r.get().camp().dim());
            if (level != null) tick(server, level, r.get(), ring);
        }
    }

    private static void tick(MinecraftServer server, ServerLevel level, RivalTribe r, Ring ring) {
        for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++)
            if (!level.hasChunkAt(new BlockPos(ring.x() + dx * 16, 0, ring.z() + dz * 16))) {
                hide(server, r.id());
                return;
            }
        if (!ring.built()) {
            build(level, r, ring);
            return;
        }
        if (!level.getBlockState(ring.stone()).is(Primordia.MEETING_STONE.get())) { // something was built over it: they meet elsewhere
            again(server, r, ring);
            return;
        }
        Vec3 at = ring.stone().getCenter();
        CreatureEntity who = envoy(server, r.id());
        boolean here = who != null;
        if (here && who.position().distanceTo(at) > STRAY + 3) stand(who, ring); // it wandered or was washed off
        if (WorldClock.isNight(server) || !RivalCamps.playerWithin(level, at, here ? HIDE : SHOW)) hide(server, r.id());
        else if (!here) show(level, r, ring);
    }

    private static void again(MinecraftServer server, RivalTribe r, Ring ring) {
        hide(server, r.id());
        failed.get().computeIfAbsent(r.id(), k -> new ArrayList<>()).add(new int[]{ring.x(), ring.z()});
        choose(server, r);
    }

    /** Builds a ring where it was placed, or places it elsewhere if the real ground is steep, wet, claimed or built on. */
    private static boolean build(ServerLevel level, RivalTribe r, Ring ring) {
        List<Integer> ground = new ArrayList<>();
        boolean fits = !NetherCamps.taken(level.getServer(), r, ring.x(), ring.z());
        for (int dx = -REACH; fits && dx <= REACH; dx++) for (int dz = -REACH; dz <= REACH; dz++) {
            int y = Rivals.groundY(level, ring.x() + dx, ring.z() + dz);
            BlockPos top = new BlockPos(ring.x() + dx, y - 1, ring.z() + dz);
            fits &= level.getFluidState(top).isEmpty() && !Rivals.built(level, top) && !Rivals.built(level, top.above());
            ground.add(y);
        }
        if (fits) {
            ground.sort(null);
            fits = ground.getLast() - ground.getFirst() <= STEEP;
        }
        if (!fits) {
            again(level.getServer(), r, ring);
            return false;
        }
        BlockPos at = new BlockPos(ring.x(), ground.get(ground.size() / 2), ring.z());
        RivalCampBuilder.clearTrees(level, at.below());
        Rivals.levelGround(level, at, REACH);
        Rivals.taper(level, at, REACH);
        LowCampBuilder.stamp(level, at.below(), CampPlan.stones(r.dwelling(), CampPlan.colour(r.index())), false);
        Data.get(level.getServer()).update(d -> d.with(new Ring(r.id(), at.getX(), at.getY(), at.getZ())));
        return true;
    }

    // ---- the one who comes --------------------------------------------------------------------------------------

    @Nullable
    private static CreatureEntity envoy(MinecraftServer server, UUID tribe) {
        UUID id = envoys.get().get(tribe);
        if (id == null) return null;
        for (ServerLevel l : server.getAllLevels()) if (l.getEntity(id) instanceof CreatureEntity c && c.isAlive()) return c;
        return null;
    }

    private static void hide(MinecraftServer server, UUID tribe) {
        CreatureEntity c = envoy(server, tribe);
        envoys.get().remove(tribe);
        if (c == null) return;
        RivalCamps.disown(c);
        c.discard();
    }

    /** One of the tribe stands in the pool: a trader and no fighter, whom nobody can hurt and who hurts nobody. */
    private static void show(ServerLevel level, RivalTribe r, Ring ring) {
        Optional<Genome> body = SpeciesRegistry.get(level.getServer()).find(r.species()).map(s -> s.body());
        CreatureEntity c = Primordia.CREATURE.get().create(level);
        if (body.isEmpty() || c == null) return;
        c.setDwelling(r.dwelling());
        stand(c, ring);
        c.finalizeSpawn(level, level.getCurrentDifficultyAt(c.blockPosition()), MobSpawnType.EVENT, null);
        c.setGenome(body.get());
        c.setGroupOwner(Owner.settlement(r.id()));
        c.setPersistenceRequired();
        c.setInvulnerable(true);
        c.getPersistentData().putUUID(RivalCamps.TAG_RIVAL, r.id());
        c.getPersistentData().putBoolean(TAG_ENVOY, true);
        c.refreshBelonging();
        c.setCustomName(Notify.text("tribe.stones.envoy", r.name()));
        c.setCustomNameVisible(true);
        c.restrictTo(ring.stone(), STRAY);
        RivalCamps.adopt(c);
        if (level.addFreshEntity(c)) envoys.get().put(r.id(), c.getUUID());
        else RivalCamps.disown(c);
    }

    private static void stand(CreatureEntity c, Ring ring) { c.moveTo(ring.x() + 0.5, ring.y() - 1, ring.z() + 2.5, 0, 0); }

    // ---- trading ------------------------------------------------------------------------------------------------

    /** A player used a Meeting Stone. */
    static void use(ServerPlayer p, BlockPos pos) {
        Data.get(p.server).get().all().stream().filter(r -> r.built() && r.stone().equals(pos)).findFirst()
                .ifPresentOrElse(r -> trade(p, r.tribe()), () -> Notify.bar(p, Notify.Tone.NOTE, "tribe.stones.nobody"));
    }

    private static void trade(ServerPlayer p, UUID id) {
        RivalTribe r = tribe(p.server, id).orElse(null);
        if (r == null) {
            Notify.bar(p, Notify.Tone.NOTE, "tribe.stones.nobody");
            return;
        }
        if (WorldClock.isNight(p.server)) {
            Notify.bar(p, Notify.Tone.NOTE, "tribe.stones.night", r.name());
            return;
        }
        if (RivalCamps.struckBy(r.id(), p.getUUID())) {
            Notify.bar(p, Notify.Tone.NOTE, "tribe.stones.struck", r.name());
            return;
        }
        if (r.placed() && told.get().add(p.getUUID() + " " + r.id())) {
            double dx = r.camp().x() - p.getX(), dz = r.camp().z() - p.getZ();
            Notify.news(p, Notify.Tone.HINT, r.dwelling() == Dwelling.WATER ? "tribe.stones.camp_sea" : "tribe.stones.camp_cave", r.name(),
                    (int) Math.hypot(dx, dz), Where.compass(dx, dz), Math.max(0, p.getBlockY() - r.camp().y()));
        }
        Trader trader = new Trader(offers(p.server, r));
        trader.setTradingPlayer(p);
        trader.openTradingScreen(p, Notify.text("tribe.stones.trade", r.name()), 0);
    }

    /** What the tribe still swaps today, the same for everybody. */
    static MerchantOffers offers(MinecraftServer server, RivalTribe r) {
        long day = WorldClock.day(server);
        return stock.get().compute(r.id(), (k, s) -> s != null && s.day() == day ? s : new Stock(day, fresh(r.dwelling()))).offers();
    }

    private static MerchantOffers fresh(Dwelling home) {
        MerchantOffers out = new MerchantOffers();
        for (StoneTrade.Offer o : StoneTrade.of(home)) out.add(new MerchantOffer(new ItemCost(item(o.cost()), o.asks()), new ItemStack(item(o.good()), o.gives()), o.times(), 0, 0));
        return out;
    }

    private static Item item(String id) { return BuiltInRegistries.ITEM.get(ResourceLocation.parse(id)); }

    /** The tribe as a trader for one sitting. */
    private static final class Trader implements Merchant {
        private final MerchantOffers offers;
        @Nullable private Player customer;

        Trader(MerchantOffers offers) { this.offers = offers; }

        @Override public void setTradingPlayer(@Nullable Player p) { customer = p; }
        @Nullable @Override public Player getTradingPlayer() { return customer; }
        @Override public MerchantOffers getOffers() { return offers; }
        @Override public void overrideOffers(MerchantOffers o) {}
        @Override public void notifyTrade(MerchantOffer o) { o.increaseUses(); }
        @Override public void notifyTradeUpdated(ItemStack s) {}
        @Override public int getVillagerXp() { return 0; }
        @Override public void overrideXp(int xp) {}
        @Override public boolean showProgressBar() { return false; }
        @Override public SoundEvent getNotifyTradeSound() { return SoundEvents.VILLAGER_YES; }
        @Override public boolean isClientSide() { return false; }
    }

    // ---- the block ----------------------------------------------------------------------------------------------

    /** The carved stone in the middle of a ring. It can't be broken or carried off. */
    public static final class Stone extends Block {
        public Stone(Properties p) { super(p); }

        @Override
        protected InteractionResult useWithoutItem(BlockState s, Level level, BlockPos pos, Player p, BlockHitResult hit) {
            if (p instanceof ServerPlayer sp) use(sp, pos);
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
    }

    // ---- testing ------------------------------------------------------------------------------------------------

    /** Test tools: the nearest ring, built if it wasn't, with the player beside it. Empty if there is none. */
    public static Optional<RivalTribe> visit(ServerPlayer p) {
        place(p.server);
        ServerLevel level = p.serverLevel();
        String dim = level.dimension().location().toString();
        Optional<RivalTribe> r = Data.get(p.server).get().all().stream().filter(o -> tribe(p.server, o.tribe()).filter(t -> t.camp().dim().equals(dim)).isPresent())
                .min(java.util.Comparator.comparingDouble(o -> Math.hypot(o.x() - p.getX(), o.z() - p.getZ()))).flatMap(o -> tribe(p.server, o.tribe()));
        for (int i = 0; r.isPresent() && i < 12; i++) {
            Ring ring = Data.get(p.server).get().of(r.get().id()).orElse(null);
            if (ring == null) return Optional.empty();
            if (ring.built()) {
                p.teleportTo(level, ring.x() + 0.5, ring.y(), ring.z() + 7.5, 180, 10);
                return r;
            }
            for (int x = -2; x <= 2; x++) for (int z = -2; z <= 2; z++) level.getChunk((ring.x() >> 4) + x, (ring.z() >> 4) + z);
            build(level, r.get(), ring);
        }
        return Optional.empty();
    }

    /** For tests: puts this tribe's ring at {@code x, z}, builds it if it fits there, and says where its stone stands. */
    public static Optional<BlockPos> forTestsBuild(ServerLevel level, RivalTribe r, int x, int z) {
        Ring ring = new Ring(r.id(), x, RivalTribe.UNPLACED, z);
        Data.get(level.getServer()).update(d -> d.with(ring));
        return build(level, r, ring) ? Data.get(level.getServer()).get().of(r.id()).map(Ring::stone) : Optional.empty();
    }

    /** For tests: what the tribe swaps today. */
    public static MerchantOffers forTestsOffers(MinecraftServer server, RivalTribe r) { return offers(server, r); }

    /** For tests: the second's work of the stones. */
    public static void forTestsTick(MinecraftServer server) { tick(server); }

    /** For tests: takes this tribe's ring out of the record. */
    public static void forTestsForget(MinecraftServer server, UUID tribe) {
        hide(server, tribe);
        Data.get(server).update(d -> d.without(tribe));
    }

    /** For tests: whoever stands at this tribe's stones. */
    public static Optional<CreatureEntity> forTestsEnvoy(MinecraftServer server, UUID tribe) { return Optional.ofNullable(envoy(server, tribe)); }
}
