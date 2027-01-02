package dev.primordia.neoforge.vanilla;

import dev.primordia.core.civ.rival.CityMissions;
import dev.primordia.core.civ.rival.CityNeeds;
import dev.primordia.core.civ.rival.CityNeeds.Reach;
import dev.primordia.core.people.VillagerNeeds;
import dev.primordia.core.people.VillagerNeeds.Ask;
import dev.primordia.core.people.VillagerNeeds.Kind;
import dev.primordia.core.people.Villagers;
import dev.primordia.core.people.Villagers.NightWatch;
import dev.primordia.core.progress.CreatureGoals;
import dev.primordia.core.progress.MobParts;
import dev.primordia.neoforge.civ.rival.GapAsks;
import dev.primordia.neoforge.civ.rival.TraderEscort;
import dev.primordia.neoforge.claim.Claims;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.data.Evolution;
import dev.primordia.neoforge.data.Journals;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.progress.Progression;
import dev.primordia.neoforge.skill.Tracks;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import dev.primordia.neoforge.voyage.Adventures;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.protocol.game.ClientboundSetPassengersPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.ai.behavior.BehaviorUtils;
import net.minecraft.world.entity.ai.gossip.GossipType;
import net.minecraft.world.entity.ai.village.poi.PoiManager;
import net.minecraft.world.entity.ai.village.poi.PoiRecord;
import net.minecraft.world.entity.ai.village.poi.PoiTypes;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

import javax.annotation.Nullable;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * What Minecraft's villagers ask of a player ({@code docs/villagers.md}, "What they ask"), in the world. The rules are in {@link VillagerNeeds}, and
 * what is gathered and who is lost is seen to as for a city ({@link GapAsks}). A place that asks goes by its bell, which is where it is heard, taken
 * on and brought back to. Each player does an ask for themselves. Everything is kept in memory only.
 */
public final class VillagerAsks {
    private VillagerAsks() {}

    /** How long after hearing an ask the bell takes it on, in ticks. */
    private static final int THINKS = 60 * 20;
    /** How fast a lost villager walks, as a share of a creature: its legs are twice as quick for the same number. */
    private static final double PACE = 0.55;
    private static final String PARCEL = "primordia_parcel";

    /** Villagers round a bell, and what they ask in this window. */
    private static final class Place {
        final GlobalPos bell;
        final UUID id;
        long window = Long.MIN_VALUE;
        /** What they ask, and where it is: the bell itself, the thing, the other villagers' bell, or who is lost. Null while they ask nothing. */
        @Nullable Ask ask;
        @Nullable BlockPos at;

        Place(MinecraftServer server, GlobalPos bell) {
            this.bell = bell;
            this.id = UUID.nameUUIDFromBytes((server.overworld().getSeed() + "|" + bell.dimension().location() + "|" + bell.pos().asLong()).getBytes(StandardCharsets.UTF_8));
        }

        BlockPos pos() { return bell.pos(); }
    }

    /** What one player does for a place. */
    private static final class Doing {
        final Place place;
        final Ask ask;
        final UUID id = UUID.randomUUID();
        /** Where the thing, the other villagers or the lost one is, and where the lost one was at first. */
        BlockPos at;
        final BlockPos lost;
        /** Time left by the world's clock, and that clock at the last step, or -1 while its player is away. */
        long left, last = -1;
        /** The thing was gathered, or the lost one found. */
        boolean sprung;
        final NightWatch night = new NightWatch();
        /** What stands in the world for it now: the thing, or the lost one and how they walk. */
        @Nullable Entity thing;
        @Nullable TraderEscort.Steps walk;
        /** How long it has been seen to, in seconds of an ordinary body, or how long the lost one has been guarded. */
        double work;
        int steps;
        boolean settled;
        final Map<UUID, Integer> crouch = new HashMap<>();

        Doing(Place place, Ask ask, BlockPos at, long left) {
            this.place = place;
            this.ask = ask;
            this.at = this.lost = at;
            this.left = left;
        }

        Kind kind() { return ask.kind(); }

        void putAway() {
            if (thing != null) GapAsks.unshow(thing);
            thing = null;
            walk = null;
        }
    }

    private record Answer(GlobalPos bell, long window) {}

    private record Heard(GlobalPos bell, long window, long when) {}

    /** What villagers have yet to hear of somebody, because nobody was there to see them. */
    private record Word(GlobalPos bell, int gossip) {}

    private static final ServerScoped<Map<GlobalPos, Place>> PLACES = ServerScoped.of(HashMap::new); // memory-only: what is asked is drawn anew, and which places are known for parcels is found out again
    private static final ServerScoped<Map<UUID, Doing>> DOING = ServerScoped.of(HashMap::new); // memory-only: a restart forgets an ask, at no cost
    private static final ServerScoped<Map<UUID, List<Answer>>> ANSWERED = ServerScoped.of(HashMap::new); // memory-only: for a window of two played days
    private static final ServerScoped<Map<UUID, Heard>> HEARD = ServerScoped.perPlayer(HashMap::new); // memory-only: a minute
    private static final ServerScoped<Map<UUID, Answer>> TOLD = ServerScoped.perPlayer(HashMap::new); // memory-only: so that a line comes once
    private static final ServerScoped<Map<UUID, List<Word>>> WORDS = ServerScoped.of(HashMap::new); // memory-only: until the player is back there

    static void register() {
        WorldClock.every(GapAsks.STEP, VillagerAsks::tick);
        NeoForge.EVENT_BUS.addListener(VillagerAsks::use);
        NeoForge.EVENT_BUS.addListener((LivingDamageEvent.Post e) -> {
            if (e.getEntity() instanceof Villager v && e.getNewDamage() > 0 && v.level() instanceof ServerLevel level) hurt(level, v, e.getSource().getEntity());
        });
        // A lost one is not failed by a stray swing.
        NeoForge.EVENT_BUS.addListener((LivingIncomingDamageEvent e) -> {
            if (e.getEntity() instanceof Villager v && e.getSource().getEntity() instanceof Player && GapAsks.isAsked(v)) e.setCanceled(true);
        });
        NeoForge.EVENT_BUS.addListener((LivingDeathEvent e) -> {
            if (!(e.getEntity() instanceof Villager v) || v.getServer() == null || !GapAsks.isAsked(v)) return;
            for (var x : Map.copyOf(DOING.get()).entrySet()) if (x.getValue().thing == v) fail(v.getServer(), x.getKey(), x.getValue(), "lost_died");
        });
    }

    // ---- places -----------------------------------------------------------------------------------------------------

    /** The bell that stands for the villagers round this one: where several hang close to each other, always the same of them. */
    private static BlockPos one(ServerLevel level, BlockPos bell) {
        for (int i = 0; i < 8; i++) {
            BlockPos first = level.getPoiManager().getInRange(t -> t.is(PoiTypes.MEETING), bell, (int) Villagers.PLACE, PoiManager.Occupancy.ANY)
                    .map(PoiRecord::getPos).min(Comparator.comparingLong(BlockPos::asLong)).orElse(bell);
            if (first.asLong() >= bell.asLong()) break;
            bell = first;
        }
        return bell;
    }

    private static Optional<BlockPos> bell(ServerLevel level, BlockPos near) {
        return level.getPoiManager().findClosest(t -> t.is(PoiTypes.MEETING), near, (int) Villagers.PLACE, PoiManager.Occupancy.ANY).map(b -> one(level, b));
    }

    /** The place of a bell, if enough villagers live round it. */
    private static Optional<Place> place(ServerLevel level, BlockPos bell) {
        if (villagers(level, bell).size() < Villagers.A_FEW) return Optional.empty();
        return Optional.of(PLACES.get().computeIfAbsent(GlobalPos.of(level.dimension(), bell.immutable()), k -> new Place(level.getServer(), k)));
    }

    private static List<Villager> villagers(ServerLevel level, BlockPos bell) {
        Vec3 at = Vec3.atCenterOf(bell);
        return level.getEntitiesOfClass(Villager.class, new AABB(bell).inflate(Villagers.PLACE), v -> v.isAlive() && !GapAsks.isAsked(v) && v.position().distanceTo(at) <= Villagers.PLACE);
    }

    private static boolean same(GlobalPos a, GlobalPos b) {
        return a.dimension().equals(b.dimension()) && a.pos().distSqr(b.pos()) <= Villagers.PLACE * Villagers.PLACE;
    }

    private static long window(MinecraftServer server) { return VillagerNeeds.window(WorldClock.playedDay(server)); }

    // ---- what is asked ----------------------------------------------------------------------------------------------

    /** What a place asks in this window, whoever wants to know. It is worked out once. */
    private static void draw(ServerLevel level, Place x, long window) {
        if (x.window == window) return;
        x.window = window;
        x.ask = null;
        x.at = null;
        for (Ask a : VillagerNeeds.draw(x.id, window)) {
            Optional<BlockPos> at = where(level, x, a, window);
            if (at.isEmpty()) continue;
            x.ask = a;
            x.at = at.get();
            return;
        }
    }

    private static Optional<BlockPos> where(ServerLevel level, Place x, Ask a, long window) {
        boolean days = !level.dimensionType().hasFixedTime();
        if (a.kind() != Kind.WATCH && level.dimensionType().hasCeiling()) return Optional.empty(); // no open land to go by
        return switch (a.kind()) {
            case WATCH -> days ? Optional.of(x.pos()) : Optional.empty();
            case PARCEL -> days ? next(x) : Optional.empty();
            case FETCH -> look(level, x, a, window, CityMissions.Kind.FETCH, CityNeeds.FETCH);
            case FIND -> look(level, x, a, window, CityMissions.Kind.FIND, CityNeeds.LOST);
        };
    }

    /** The nearest other villagers in reach of a parcel that somebody has been to. */
    private static Optional<BlockPos> next(Place x) {
        return PLACES.get().keySet().stream().filter(o -> o.dimension().equals(x.bell.dimension())).map(GlobalPos::pos)
                .filter(o -> o.distSqr(x.pos()) >= (double) VillagerNeeds.NEXT * VillagerNeeds.NEXT && o.distSqr(x.pos()) <= (double) VillagerNeeds.REACH * VillagerNeeds.REACH)
                .min(Comparator.<BlockPos>comparingDouble(o -> o.distSqr(x.pos())).thenComparingLong(BlockPos::asLong));
    }

    private static Optional<BlockPos> look(ServerLevel level, Place x, Ask a, long window, CityMissions.Kind as, int[] ring) {
        return GapAsks.look(level, as, a.target(), false, x.pos().getX(), x.pos().getZ(), VillagerNeeds.seed(x.id, window, a.kind()), ring[0], ring[1],
                (bx, bz) -> Claims.ownerAt(level.getServer(), level.dimension(), new BlockPos(bx, 0, bz)).isEmpty());
    }

    /** Whether these villagers have something to ask this player now. */
    private static boolean offers(ServerPlayer p, Place x) {
        List<Villager> there = villagers(p.serverLevel(), x.pos());
        if (DOING.get().containsKey(p.getUUID()) || !VillagerPeople.reads(p) || !VillagerNeeds.asks(VillagerPeople.standing(there, p), there.size())) return false;
        draw(p.serverLevel(), x, window(p.server));
        return x.ask != null && ANSWERED.get().getOrDefault(p.getUUID(), List.of()).stream().noneMatch(a -> a.window == x.window && same(a.bell, x.bell));
    }

    /** Whether the villagers a player is near have something to ask that is still to be told. {@code back} is whether the player has just come, and is told anyway. */
    static boolean tells(ServerPlayer p, boolean back) {
        ServerLevel level = p.serverLevel();
        Place x = bell(level, p.blockPosition()).flatMap(b -> place(level, b)).orElse(null); // also how a place gets known for parcels
        if (x == null || !offers(p, x)) return false;
        Answer now = new Answer(x.bell, x.window);
        return !now.equals(TOLD.get().put(p.getUUID(), now)) || back;
    }

    // ---- the bell ---------------------------------------------------------------------------------------------------

    /** An empty hand, or one with what they wait for, on the bell of villagers who have something to say. Any other use rings it, and so does any while sneaking. */
    private static void use(PlayerInteractEvent.RightClickBlock e) {
        if (e.getHand() != InteractionHand.MAIN_HAND || !(e.getEntity() instanceof ServerPlayer p) || p.isSecondaryUseActive()
                || !e.getItemStack().isEmpty() && !(DOING.get().get(p.getUUID()) instanceof Doing d && is(e.getItemStack(), d))
                || !p.serverLevel().getBlockState(e.getPos()).is(Blocks.BELL) || !ask(p, e.getPos())) return;
        e.setCanceled(true);
        e.setCancellationResult(InteractionResult.SUCCESS);
    }

    /** Returns whether they had anything to say. */
    private static boolean ask(ServerPlayer p, BlockPos bell) {
        if (!VillagerPeople.reads(p)) return false;
        ServerLevel level = p.serverLevel();
        BlockPos one = one(level, bell);
        GlobalPos here = GlobalPos.of(level.dimension(), one);
        Doing d = DOING.get().get(p.getUUID());
        if (d != null) {
            if (d.kind() == Kind.PARCEL && same(here, GlobalPos.of(d.place.bell.dimension(), d.at))) {
                if (take(p, d)) finish(p, d, villagers(level, one), false);
                else Notify.bar(p, Notify.Tone.NOTE, "vanilla.villager_asks.no_parcel");
                return true;
            }
            if (!same(here, d.place.bell)) return false;
            if (d.kind() == Kind.FETCH && d.sprung && take(p, d)) finish(p, d, villagers(level, one), false);
            else Notify.bar(p, line(p, d).withStyle(Notify.Tone.HINT.colour));
            return true;
        }
        Place x = place(level, one).orElse(null);
        if (x == null || !offers(p, x)) return false;
        long now = WorldClock.now(p.server);
        Heard h = HEARD.get().get(p.getUUID());
        if (h == null || !h.bell.equals(x.bell) || h.window != x.window || now - h.when > THINKS) {
            HEARD.get().put(p.getUUID(), new Heard(x.bell, x.window, now));
            say(p, x);
            return true;
        }
        HEARD.get().remove(p.getUUID());
        begin(p, x);
        return true;
    }

    private static long time(ServerLevel level, Place x, Ask a, BlockPos at) {
        return a.kind() == Kind.PARCEL ? VillagerNeeds.parcelTime(level.getDayTime(), Math.sqrt(at.distSqr(x.pos()))) : VillagerNeeds.TIME;
    }

    /** What they want, whom it suits, what it is worth and by when. */
    private static void say(ServerPlayer p, Place x) {
        Ask a = x.ask;
        Notify.chat(p, Notify.Tone.NEWS, "vanilla.villager_asks.ask." + a.kind().id() + (a.kind() == Kind.FETCH ? "." + CityNeeds.reach(a.target()).id() : ""), CityNeeds.AMOUNT, item(a).getHoverName());
        p.sendSystemMessage(GapAsks.suits(p, VillagerNeeds.suits(a)).copy().withStyle(Notify.Tone.NOTE.colour));
        Notify.chat(p, Notify.Tone.NOTE, "vanilla.villager_asks.terms", a.kind().emeralds, minutes(time(p.serverLevel(), x, a, x.at)));
        if (a.kind() == Kind.FIND) Notify.chat(p, Notify.Tone.NOTE, "vanilla.villager_asks.terms.guarded", CityNeeds.GUARD / 60, VillagerNeeds.guarded(a.kind().emeralds));
        if (teaches(p, a.kind())) Notify.chat(p, Notify.Tone.NOTE, "civ.missions.terms.part", Progression.prettyPart(MobParts.allied(MobParts.VILLAGER)));
        Notify.chat(p, Notify.Tone.HINT, "vanilla.villager_asks.take");
        p.level().playSound(null, p.blockPosition(), SoundEvents.VILLAGER_AMBIENT, SoundSource.NEUTRAL, 1, 1);
    }

    private static void begin(ServerPlayer p, Place x) {
        Doing d = new Doing(x, x.ask, x.at, time(p.serverLevel(), x, x.ask, x.at));
        DOING.get().put(p.getUUID(), d);
        long window = x.window;
        List<Answer> answered = ANSWERED.get().computeIfAbsent(p.getUUID(), k -> new ArrayList<>());
        answered.removeIf(a -> a.window < window);
        answered.add(new Answer(x.bell, window));
        if (d.kind() == Kind.PARCEL) give(p, parcel(d));
        Notify.news(p, Notify.Tone.NEWS, "vanilla.villager_asks.taken");
        p.sendSystemMessage(line(p, d).withStyle(Notify.Tone.HINT.colour));
        p.level().playSound(null, p.blockPosition(), SoundEvents.VILLAGER_YES, SoundSource.NEUTRAL, 1, 1);
    }

    // ---- things in hand ---------------------------------------------------------------------------------------------

    private static ItemStack item(Ask a) {
        return a.kind() == Kind.FETCH ? new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse(CityNeeds.item(a.target()))), CityNeeds.AMOUNT) : ItemStack.EMPTY;
    }

    private static ItemStack parcel(Doing d) {
        ItemStack s = new ItemStack(Items.PAPER);
        CompoundTag tag = new CompoundTag();
        tag.putUUID(PARCEL, d.id);
        s.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
        s.set(DataComponents.CUSTOM_NAME, Notify.text("vanilla.villager_asks.parcel").withStyle(x -> x.withItalic(false).withColor(ChatFormatting.YELLOW)));
        s.set(DataComponents.MAX_STACK_SIZE, 1);
        return s;
    }

    private static void give(ServerPlayer p, ItemStack s) {
        if (!p.getInventory().add(s) || !s.isEmpty()) p.drop(s, false);
    }

    private static boolean is(ItemStack s, Doing d) {
        if (d.kind() == Kind.FETCH) return s.is(item(d.ask).getItem());
        if (d.kind() != Kind.PARCEL) return false;
        CompoundTag tag = s.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
        return tag.hasUUID(PARCEL) && tag.getUUID(PARCEL).equals(d.id);
    }

    /** Takes what was asked for out of a player's pockets. False, and nothing taken, if they haven't got it. */
    private static boolean take(ServerPlayer p, Doing d) {
        int want = d.kind() == Kind.FETCH ? CityNeeds.AMOUNT : 1, have = 0;
        var pockets = p.getInventory();
        for (int i = 0; i < pockets.getContainerSize(); i++) if (is(pockets.getItem(i), d)) have += pockets.getItem(i).getCount();
        if (have < want) return false;
        pockets.clearOrCountMatchingItems(s -> is(s, d), want, p.inventoryMenu.getCraftSlots());
        return true;
    }

    // ---- once a step ------------------------------------------------------------------------------------------------

    private static void tick(MinecraftServer server) {
        for (UUID id : List.copyOf(DOING.get().keySet())) step(server, id);
    }

    /** One step of what a player does for villagers. Public for tests. */
    public static void step(MinecraftServer server, UUID id) {
        Doing d = DOING.get().get(id);
        if (d == null) return;
        ServerPlayer p = server.getPlayerList().getPlayer(id);
        if (!VillagerPeople.on()) {
            drop(server, id, d);
            return;
        }
        ServerLevel level = server.getLevel(d.place.bell.dimension());
        if (level == null) return;
        if (p == null || !VillagerPeople.reads(p)) { // it waits for them
            d.last = -1;
            if (p == null) away(server, d);
            return;
        }
        long time = level.getDayTime();
        if (d.last >= 0) d.left -= Math.max(0, time - d.last);
        d.last = time;
        if (gone(level, d)) {
            drop(server, id, d);
            Notify.news(p, Notify.Tone.NOTE, "vanilla.villager_asks.gone");
            return;
        }
        d.steps++;
        if (d.thing != null && d.thing.isRemoved()) d.putAway(); // unloaded with its chunk
        switch (d.kind()) {
            case WATCH -> watch(p, level, d, time);
            case FETCH -> fetch(p, level, d);
            case FIND -> find(p, level, d);
            case PARCEL -> {}
        }
        if (d.left <= 0 && DOING.get().get(id) == d) fail(server, id, d, "late");
    }

    /** Whether nobody is left to do it for, or to take it to, as far as anybody can see now. */
    private static boolean gone(ServerLevel level, Doing d) {
        if (d.steps % (5 * GapAsks.A_SECOND) != 0) return false;
        BlockPos home = d.place.pos(), to = d.kind() == Kind.PARCEL ? d.at : home;
        return there(level, home) && bell(level, home).isEmpty() || there(level, to) && (bell(level, to).isEmpty() || d.kind() == Kind.WATCH && villagers(level, to).size() < Villagers.A_FEW);
    }

    /** Whether all of a place is loaded, villagers too. */
    private static boolean there(ServerLevel level, BlockPos at) {
        int r = (int) Villagers.PLACE;
        for (int x = -r; x <= r; x += 16) for (int z = -r; z <= r; z += 16) if (!level.isPositionEntityTicking(at.offset(x, 0, z))) return false;
        return true;
    }

    // ---- keeping watch ----------------------------------------------------------------------------------------------

    private static void watch(ServerPlayer p, ServerLevel level, Doing d, long time) {
        List<Villager> there = p.level() == level && Math.sqrt(d.place.pos().distToCenterSqr(p.position())) <= Villagers.PLACE ? villagers(level, d.place.pos()) : List.of();
        boolean was = d.night.on();
        if (d.night.look(time, there.size())) {
            VillagerPeople.paid(p, time);
            finish(p, d, there, false);
            return;
        }
        if (was != d.night.on()) Notify.news(p, was ? Notify.Tone.NOTE : Notify.Tone.HINT, was ? "vanilla.villager_asks.watch.broken" : "vanilla.villager_asks.watch.begins");
        if (!d.night.on() || d.steps % (VillagerNeeds.WARNS * GapAsks.A_SECOND) != 0 || !VillagerNeeds.suits(d.ask, GapAsks.build(p))) return;
        level.getEntitiesOfClass(Mob.class, p.getBoundingBox().inflate(VillagerNeeds.MAKES_OUT), m -> m instanceof Enemy && m.isAlive() && m.distanceTo(p) <= VillagerNeeds.MAKES_OUT
                        && there.stream().anyMatch(v -> v.distanceTo(m) <= VillagerNeeds.COMES)).stream()
                .min(Comparator.comparingDouble(m -> there.stream().mapToDouble(v -> v.distanceToSqr(m)).min().orElse(0)))
                .ifPresent(m -> Notify.bar(p, Notify.Tone.DANGER, "vanilla.villager_asks.watch.comes", m.getName(), GapAsks.compass(m.getX() - p.getX(), m.getZ() - p.getZ()), GapAsks.round(m.distanceTo(p))));
    }

    /** Whether a player keeps watch now because these villagers asked for it. */
    static boolean watches(ServerPlayer p) {
        return DOING.get().get(p.getUUID()) instanceof Doing d && d.kind() == Kind.WATCH && d.night.on();
    }

    /** A villager was hurt: whoever was asked to watch over them let it happen, if a monster or they themselves did it. */
    private static void hurt(ServerLevel level, Villager v, @Nullable Entity by) {
        if (DOING.get().isEmpty() || GapAsks.isAsked(v)) return;
        for (var x : Map.copyOf(DOING.get()).entrySet()) {
            Doing d = x.getValue();
            if (d.kind() != Kind.WATCH || !d.night.on() || !d.place.bell.dimension().equals(level.dimension()) || Math.sqrt(d.place.pos().distToCenterSqr(v.position())) > Villagers.PLACE) continue;
            if (by instanceof Enemy || by != null && by.getUUID().equals(x.getKey())) fail(level.getServer(), x.getKey(), d, "watch.hurt");
        }
    }

    // ---- fetching ---------------------------------------------------------------------------------------------------

    private static void fetch(ServerPlayer p, ServerLevel level, Doing d) {
        if (d.sprung) return;
        Reach r = CityNeeds.reach(d.ask.target());
        double near = p.level() == level ? Math.hypot(p.getX() - d.at.getX(), p.getZ() - d.at.getZ()) : Double.MAX_VALUE;
        if (near > GapAsks.HIDE) d.putAway();
        if (near > GapAsks.HIDE || !level.isLoaded(d.at)) return;
        if (near <= GapAsks.SHOW && !d.settled) {
            d.settled = true;
            d.at = GapAsks.settle(level, r, d.at);
        }
        Vec3 middle = Vec3.atBottomCenterOf(d.at);
        ItemStack what = item(d.ask);
        if (near <= GapAsks.SHOW && d.thing == null) d.thing = GapAsks.show(level, middle, what);
        if (d.thing != null) GapAsks.shines(level, middle);
        List<CreatureEntity> friends = GapAsks.friends(level, List.of(p), middle, CityNeeds.NEAR);
        boolean friend = friends.stream().anyMatch(f -> VillagerNeeds.suits(d.ask, GapAsks.build(f))), by = p.position().distanceTo(middle) <= CityNeeds.NEAR;
        if (!by && !friend) return;
        d.work = GapAsks.gathered(level, d.at, d.work, CityNeeds.pace(by && VillagerNeeds.suits(d.ask, GapAsks.build(p)), friend), what, by ? List.of(p) : List.of());
        if (d.work < CityNeeds.TAKES) return;
        d.sprung = true;
        d.putAway();
        Component name = what.getHoverName();
        give(p, what);
        Notify.event(p, "creature", "vanilla.villager_asks.fetched", CityNeeds.AMOUNT, name);
    }

    // ---- finding ----------------------------------------------------------------------------------------------------

    private static void find(ServerPlayer p, ServerLevel level, Doing d) {
        List<ServerPlayer> who = List.of(p);
        Villager e = d.thing instanceof Villager v ? v : null;
        double x = e == null ? d.at.getX() + 0.5 : e.getX(), z = e == null ? d.at.getZ() + 0.5 : e.getZ(), far = p.level() == level ? Math.hypot(p.getX() - x, p.getZ() - z) : Double.MAX_VALUE;
        if (!d.sprung) GapAsks.smell(level, who, d.lost, scent(d), d.id, Notify.text("vanilla.villager_asks.scent"));
        if (e == null) {
            if (far > GapAsks.SHOW || !level.isLoaded(d.at)) return;
            e = lost(level, d);
            if (e == null) return;
            d.thing = e;
            d.walk = new TraderEscort.Steps(e, PACE);
        }
        if (!d.sprung) {
            e.getNavigation().stop();
            if (GapAsks.finds(who, e).isEmpty()) {
                boolean calls = d.steps % (CityNeeds.CALLS * GapAsks.A_SECOND) == 0;
                GapAsks.sense(level, who, e, calls, d.steps % (5 * GapAsks.A_SECOND) == 0);
                if (calls) call(e);
                if (far > GapAsks.HIDE) d.putAway();
                return;
            }
            d.sprung = true;
            e.setInvulnerable(false);
            Tracks.fade(level.getServer(), scent(d));
            call(e);
            Notify.event(p, "creature", "vanilla.villager_asks.found", CityNeeds.GUARD / 60);
        }
        d.at = e.blockPosition();
        if (far > GapAsks.HIDE && !e.isPassenger()) {
            d.putAway();
            return;
        }
        if (d.place.pos().closerToCenterThan(e.position(), CityNeeds.HOME)) {
            home(level, d, e);
            finish(p, d, List.of(e), false);
            return;
        }
        ServerPlayer lead = far == Double.MAX_VALUE ? null : p;
        if (GapAsks.guards(lead, e, d.lost)) {
            int before = (int) d.work;
            d.work += 1.0 / GapAsks.A_SECOND;
            if ((int) d.work > before && GapAsks.guarded(level, who, e, (int) d.work)) {
                finish(p, d, List.of(e), true);
                return;
            }
        }
        GapAsks.carry(level, who, e, d.crouch, GapAsks.CROUCH);
        if (e.isPassenger()) e.getNavigation().stop();
        else TraderEscort.follow(d.walk, lead, far, true);
    }

    private static List<UUID> scent(Doing d) { return GapAsks.scentIds("villagers|" + d.id); }

    private static void call(Villager v) { v.level().playSound(null, v, SoundEvents.VILLAGER_NO, SoundSource.NEUTRAL, 3, v.getVoicePitch()); }

    /** A villager out on its own, who waits to be found and then walks after the player. It isn't saved until it is home. */
    @Nullable
    private static Villager lost(ServerLevel level, Doing d) {
        Villager v = EntityType.VILLAGER.create(level);
        if (v == null) return null;
        BlockPos at = d.sprung ? d.at : GapAsks.surface(level, d.at);
        v.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, level.getRandom().nextFloat() * 360, 0);
        v.finalizeSpawn(level, level.getCurrentDifficultyAt(at), MobSpawnType.EVENT, null);
        v.setAge(0);
        v.setCustomName(Notify.text("vanilla.villager_asks.lost_one").withStyle(ChatFormatting.YELLOW));
        v.removeFreeWill();
        v.setInvulnerable(!d.sprung); // nothing takes it while nobody has found it
        return GapAsks.join(level, v) ? v : null;
    }

    /** It is one of the villagers there again, for good. */
    private static void home(ServerLevel level, Doing d, Villager v) {
        Entity bearer = v.getVehicle();
        v.stopRiding();
        if (bearer instanceof ServerPlayer p) p.connection.send(new ClientboundSetPassengersPacket(p)); // nobody tells a player of their own riders
        GapAsks.release(v);
        v.clearRestriction();
        v.setCustomName(null);
        v.refreshBrain(level);
        d.thing = null; // it is no longer the ask's to take away
        d.walk = null;
    }

    // ---- how it ends ------------------------------------------------------------------------------------------------

    private static void away(MinecraftServer server, Doing d) {
        d.putAway();
        if (d.kind() == Kind.FIND) Tracks.fade(server, scent(d));
    }

    /** It ends without a word, good or bad. */
    private static void drop(MinecraftServer server, UUID id, Doing d) {
        DOING.get().remove(id);
        away(server, d);
        ServerPlayer p = server.getPlayerList().getPlayer(id);
        if (p != null && d.kind() == Kind.PARCEL) take(p, d);
    }

    private static boolean teaches(ServerPlayer p, Kind k) {
        return VillagerNeeds.teaches(Journals.get(p).extras().tally(k.tally())) && !Evolution.get(p).unlockedParts().contains(MobParts.allied(MobParts.VILLAGER));
    }

    /** Done: the villagers who asked think better of the player, one of {@code by} hands over emeralds, and the first of its kind teaches a step to a part. */
    private static void finish(ServerPlayer p, Doing d, List<Villager> by, boolean guarded) {
        if (!DOING.get().remove(p.getUUID(), d)) return;
        Kind k = d.kind();
        int emeralds = guarded ? VillagerNeeds.guarded(k.emeralds) : k.emeralds;
        word(p, d.place.bell, guarded ? VillagerNeeds.guarded(k.gossip) : k.gossip);
        if (k == Kind.PARCEL) word(p, GlobalPos.of(d.place.bell.dimension(), d.at), k.gossip); // so do those it was for
        ItemStack pay = new ItemStack(Items.EMERALD, emeralds);
        Villager hands = by.stream().filter(v -> v.level() == p.level() && v.distanceTo(p) <= Villagers.PLACE).min(Comparator.comparingDouble(v -> v.distanceToSqr(p))).orElse(null);
        if (hands == null) give(p, pay);
        else {
            BehaviorUtils.throwItem(hands, pay, p.position());
            hands.level().broadcastEntityEvent(hands, (byte) 14); // it is glad
            hands.playSound(SoundEvents.VILLAGER_CELEBRATE, 1, hands.getVoicePitch());
        }
        away(p.server, d);
        Notify.event(p, "creature", "vanilla.villager_asks.done." + k.id() + (guarded ? ".guarded" : ""), emeralds);
        boolean teaches = teaches(p, k);
        Journals.tally(p, k.tally());
        if (teaches) Adventures.stepTo(p, MobParts.allied(MobParts.VILLAGER), "vanilla.villager_asks.part");
    }

    private static void fail(MinecraftServer server, UUID id, Doing d, String why) {
        if (DOING.get().get(id) != d) return;
        drop(server, id, d);
        ServerPlayer p = server.getPlayerList().getPlayer(id);
        if (p == null) return;
        word(p, d.place.bell, -VillagerNeeds.LATE);
        Notify.event(p, "creature", "vanilla.villager_asks." + why);
    }

    /** Good word of a player, or bad, among the villagers of a place: now if they are there, else once the player is back. */
    private static void word(ServerPlayer p, GlobalPos bell, int gossip) {
        if (!says(p, bell, gossip)) WORDS.get().computeIfAbsent(p.getUUID(), k -> new ArrayList<>()).add(new Word(bell, gossip));
    }

    private static boolean says(ServerPlayer p, GlobalPos bell, int gossip) {
        ServerLevel level = p.server.getLevel(bell.dimension());
        List<Villager> there = level == null || !level.isLoaded(bell.pos()) ? List.of() : villagers(level, bell.pos());
        for (Villager v : there) {
            int n = gossip > 0 ? gossip : VillagerNeeds.costs(v.getPlayerReputation(p));
            if (n > 0) v.getGossips().add(p.getUUID(), gossip > 0 ? GossipType.MINOR_POSITIVE : GossipType.MINOR_NEGATIVE, n);
        }
        return !there.isEmpty();
    }

    /** The villagers near a player hear what there is to hear of them. */
    static void heard(ServerPlayer p) {
        List<Word> words = WORDS.get().get(p.getUUID());
        if (words == null) return;
        words.removeIf(w -> w.bell.dimension().equals(p.level().dimension()) && w.bell.pos().closerToCenterThan(p.position(), Villagers.PLACE) && says(p, w.bell, w.gossip));
        if (words.isEmpty()) WORDS.get().remove(p.getUUID());
    }

    // ---- words ------------------------------------------------------------------------------------------------------

    private static int minutes(long ticks) { return (int) Math.max(1, Math.round(ticks / 1200.0)); }

    /** What a player has to do now, and how far off it is. */
    private static MutableComponent line(ServerPlayer p, Doing d) {
        int left = minutes(d.left);
        if (!p.level().dimension().equals(d.place.bell.dimension())) return Notify.text("vanilla.villager_asks.goal.elsewhere", left);
        String how = d.kind().id();
        BlockPos to = d.sprung || d.kind() == Kind.WATCH ? d.place.pos() : d.at;
        if (d.sprung) how = how.concat(".then");
        else if (d.kind() == Kind.WATCH && d.night.on()) how = "watch.on";
        else if (d.kind() == Kind.FIND) {
            int[] c = CityNeeds.circle(d.lost.getX(), d.lost.getZ());
            to = new BlockPos(c[0], 0, c[1]);
            if (Math.hypot(to.getX() - p.getX(), to.getZ() - p.getZ()) <= CityNeeds.CIRCLE) how = "find.near";
        }
        double dx = to.getX() + 0.5 - p.getX(), dz = to.getZ() + 0.5 - p.getZ();
        return Notify.text("vanilla.villager_asks.goal." + how, GapAsks.round(Math.hypot(dx, dz)), GapAsks.compass(dx, dz), left, item(d.ask).getHoverName(), CityNeeds.AMOUNT);
    }

    /** The same for the goal tracker. */
    public static Optional<CreatureGoals.Goal> goal(ServerPlayer p) {
        return Optional.ofNullable(DOING.get().get(p.getUUID())).map(d -> new CreatureGoals.Goal(line(p, d).getString(), 0, 0));
    }

    // ---- for tests and the test tools -------------------------------------------------------------------------------

    /** Forgets everything between a player and the villagers who asked them for something. */
    static void forget(ServerPlayer p) {
        Doing d = DOING.get().get(p.getUUID());
        if (d != null) drop(p.server, p.getUUID(), d);
        ANSWERED.get().remove(p.getUUID());
        HEARD.get().remove(p.getUUID());
        TOLD.get().remove(p.getUUID());
        WORDS.get().remove(p.getUUID());
    }

    /** Makes the villagers round the bell nearest to {@code bell} ask for this in the present window. False if there are too few of them. */
    public static boolean forTestsAsk(ServerPlayer p, BlockPos bell, Ask a, BlockPos at) {
        Place x = bell(p.serverLevel(), bell).flatMap(b -> place(p.serverLevel(), b)).orElse(null);
        if (x == null) return false;
        x.window = window(p.server);
        x.ask = a;
        x.at = at;
        return true;
    }

    /** What a player does for villagers now. */
    public static Optional<Kind> doing(ServerPlayer p) { return Optional.ofNullable(DOING.get().get(p.getUUID())).map(Doing::kind); }

    /** Whether the villagers near a player have something to ask them. */
    public static boolean forTestsOffers(ServerPlayer p) {
        return bell(p.serverLevel(), p.blockPosition()).flatMap(b -> place(p.serverLevel(), b)).filter(x -> offers(p, x)).isPresent();
    }

    /** Whether the thing was gathered, or the lost one found. */
    public static boolean forTestsSprung(ServerPlayer p) { return DOING.get().get(p.getUUID()) instanceof Doing d && d.sprung; }

    /** What stands in the world for what a player was asked. */
    public static Optional<Entity> forTestsThing(ServerPlayer p) { return Optional.ofNullable(DOING.get().get(p.getUUID())).map(d -> d.thing); }

    /** So much less time is left. */
    public static void forTestsPass(ServerPlayer p, long ticks) { DOING.get().get(p.getUUID()).left -= ticks; }

    /** One look at the night of an ask, at a time of the test's own. */
    public static void forTestsWatch(ServerPlayer p, long time) { watch(p, p.serverLevel(), DOING.get().get(p.getUUID()), time); }

    /** What the villagers near a player ask in a window, as the land has it, and where it is. */
    public static Optional<Map.Entry<Ask, BlockPos>> forTestsDraw(ServerPlayer p, long window) {
        Place x = bell(p.serverLevel(), p.blockPosition()).flatMap(b -> place(p.serverLevel(), b)).orElseThrow();
        draw(p.serverLevel(), x, window);
        return Optional.ofNullable(x.ask).map(a -> Map.entry(a, x.at));
    }

    /** Where a parcel from the villagers near a player would go, if they know of any others in reach. */
    public static Optional<BlockPos> forTestsNext(ServerPlayer p) {
        return bell(p.serverLevel(), p.blockPosition()).flatMap(b -> place(p.serverLevel(), b)).flatMap(VillagerAsks::next);
    }

    /** Forgets every place, as a restart does, so that no other test's villagers are the next ones for a parcel. */
    public static void forTestsForgetPlaces() { PLACES.get().clear(); }
}
