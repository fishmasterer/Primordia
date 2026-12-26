package dev.primordia.neoforge.civ;

import dev.primordia.core.civ.CityPlan;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.family.Family;
import dev.primordia.core.civ.family.Favour;
import dev.primordia.core.civ.family.Favour.Ask;
import dev.primordia.core.civ.crew.CrewShares;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.rival.RivalCityRules;
import dev.primordia.core.job.DayRoutine;
import dev.primordia.core.tribe.Tribe;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.civ.rival.RivalCityData;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.tribe.CampChores;
import dev.primordia.neoforge.tribe.CrewOrders;
import dev.primordia.neoforge.tribe.TribeSavedData;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Random;

/** What a town's settled families ask of the players, in the world ({@link Favour}, docs/town-families.md). */
public final class Favours {
    private Favours() {}

    private static final TagKey<Block> LAMPS = TagKey.create(Registries.BLOCK, ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "civic/lamps"));
    /** Blocks round the door that count as by it, how close a watch is stood, and how close something is brought home. */
    private static final int BY_DOOR = 3, WATCH = 16, HOME = 6;
    /** How far outside the town's streets a young one wanders. */
    private static final int WANDERS = 12;

    static void register() {
        NeoForge.EVENT_BUS.addListener((LivingIncomingDamageEvent e) -> { // a young one that went off to be found comes to no harm
            if (e.getEntity() instanceof CreatureEntity c && c.isBaby() && c.getServer() != null && lost(c)) e.setCanceled(true);
        });
        NeoForge.EVENT_BUS.addListener((PlayerInteractEvent.EntityInteract e) -> {
            if (e.getEntity() instanceof ServerPlayer p && e.getHand() == InteractionHand.MAIN_HAND && e.getTarget() instanceof CreatureEntity c && use(p, c)) {
                e.setCancellationResult(InteractionResult.SUCCESS);
                e.setCanceled(true);
            }
        });
    }

    private static Optional<ServerLevel> level(MinecraftServer server, Town t) {
        return Optional.ofNullable(Towns.levelOf(server, t));
    }

    private static int time(MinecraftServer server) {
        return DayRoutine.time(WorldClock.dayTime(server));
    }

    /** The families that wait for a favour, with their Houses. */
    private static List<Homes.House> asking(MinecraftServer server, Town t) {
        var homes = Households.of(server, t.id()).homes();
        return Homes.of(server, t.id()).stream().filter(h -> homes.containsKey(h.plot()) && homes.get(h.plot()).ask().isPresent()).toList();
    }

    static int waiting(MinecraftServer server, Town t) {
        return (int) asking(server, t).stream().filter(h -> Households.of(server, t.id()).homes().get(h.plot()).ask().orElseThrow().crew().isEmpty()).count();
    }

    private static void put(MinecraftServer server, Town t, String plot, Family f) {
        Households.update(server, t.id(), o -> o.with(plot, f));
    }

    // ---- asking -------------------------------------------------------------------------------------------------------

    /** The dawn of a town's day: a crew that was sent is done, those who waited long enough let it rest, and at most one more family asks. */
    public static void dawn(MinecraftServer server, Town t) {
        for (Homes.House h : asking(server, t)) {
            Family f = Households.of(server, t.id()).homes().get(h.plot());
            Ask a = f.ask().orElseThrow();
            if (!a.crew().isEmpty()) done(server, t, h, f);
            else {
                Optional<Ask> next = a.dawn();
                if (next.isEmpty()) child(server, t, h).ifPresent(CrewOrders::release);
                put(server, t, h.plot(), f.asking(next));
            }
        }
        if (asking(server, t).size() >= Favour.MOST) return;
        var homes = Households.of(server, t.id()).homes();
        List<Homes.House> may = Homes.of(server, t.id()).stream().filter(h -> homes.containsKey(h.plot()) && homes.get(h.plot()).mayAsk()).toList();
        if (may.isEmpty()) return;
        Random r = new Random(t.id().getLeastSignificantBits() ^ TownSavedData.get(server).onlineDays(t.id()) * 0x9E3779B97F4A7C15L);
        Homes.House h = may.get(r.nextInt(may.size()));
        List<Favour> can = possible(server, t, h, homes.get(h.plot()));
        ask(server, t, h.plot(), can.get(r.nextInt(can.size())));
    }

    /** What this family could ask now. */
    private static List<Favour> possible(MinecraftServer server, Town t, Homes.House h, Family f) {
        List<Favour> out = new ArrayList<>(List.of(Favour.MEAL, Favour.WATCH));
        if (level(server, t).filter(l -> l.isLoaded(Families.door(server, t, h.building()))).isPresent()) out.add(Favour.LAMPS);
        if (child(server, t, h).isPresent()) out.add(Favour.YOUNG);
        if (home(server, t, f).isPresent()) out.add(Favour.CRATE);
        return out;
    }

    /** A family asks for this. Public for tests. */
    public static void ask(MinecraftServer server, Town t, String plot, Favour kind) {
        Optional<Homes.House> h = house(server, t, plot);
        Family f = Households.of(server, t.id()).homes().get(plot);
        if (h.isEmpty() || f == null) return;
        put(server, t, plot, f.asking(Optional.of(Ask.of(kind, kind == Favour.LAMPS ? lamps(server, t, h.get()) : 0))));
        Notify.newsAll(server, RivalCities.members(server, t), Notify.Tone.NOTE, "civ.favours.asks", Families.name(f), text(kind));
    }

    static Component text(Favour kind) {
        return Component.translatable("primordia.ui.favour." + kind.id());
    }

    private static Optional<Homes.House> house(MinecraftServer server, Town t, String plot) {
        return Homes.of(server, t.id()).stream().filter(h -> h.plot().equals(plot)).findFirst();
    }

    // ---- doing it -----------------------------------------------------------------------------------------------------

    /** Looks at how each favour stands. Public for tests. */
    public static void tick(MinecraftServer server, Town t) {
        Optional<ServerLevel> level = level(server, t);
        if (level.isEmpty()) return;
        for (Homes.House h : asking(server, t)) {
            Family f = Households.of(server, t.id()).homes().get(h.plot());
            Ask a = f.ask().orElseThrow();
            BlockPos door = Families.door(server, t, h.building());
            if (!a.crew().isEmpty()) {
                if (!Favour.crewTime(time(server))) done(server, t, h, f);
                continue;
            }
            switch (a.kind()) {
                case LAMPS -> {
                    if (level.get().isLoaded(door) && lamps(server, t, h) >= a.progress() + Favour.LAMP_COUNT) done(server, t, h, f);
                }
                case WATCH -> {
                    if (!Favour.evening(time(server)) || near(server, t, level.get(), door, WATCH).isEmpty()) continue;
                    int watched = a.progress() + Families.TICK;
                    if (watched >= Favour.WATCH_TICKS) done(server, t, h, f);
                    else put(server, t, h.plot(), f.asking(Optional.of(a.at(watched))));
                }
                case CRATE -> {
                    Optional<RivalCity> city = home(server, t, f);
                    if (city.isEmpty()) put(server, t, h.plot(), f.asking(Optional.empty())); // nowhere to fetch it from any more
                    else if (a.progress() == 0) {
                        Optional<ServerPlayer> there = near(server, t, level.get(), new BlockPos(city.get().x(), city.get().y(), city.get().z()), RivalCityRules.MEET_RANGE);
                        if (there.isEmpty()) continue;
                        put(server, t, h.plot(), f.asking(Optional.of(a.at(1))));
                        Notify.news(there.get(), Notify.Tone.NEWS, "civ.favours.crate", Families.name(f), city.get().name());
                    } else if (near(server, t, level.get(), door, HOME).isPresent()) done(server, t, h, f);
                }
                case YOUNG -> {
                    if (!level.get().isLoaded(door)) continue;
                    Optional<CreatureEntity> young = child(server, t, h);
                    if (young.isEmpty()) {
                        if (h.living().stream().allMatch(m -> level.get().getEntity(m.id()) != null)) put(server, t, h.plot(), f.asking(Optional.empty())); // it grew up, or is gone
                    } else if (a.progress() == 0) wander(server, t, level.get(), young.get());
                    else if (Math.sqrt(young.get().distanceToSqr(door.getCenter())) <= HOME) {
                        CrewOrders.release(young.get());
                        done(server, t, h, f);
                    }
                }
                case MEAL -> {}
            }
        }
    }

    /** A player uses a member of a family: to bring it a meal, or to find its young one. Whether that was what it asked. Public for tests. */
    public static boolean use(ServerPlayer p, CreatureEntity c) {
        Optional<Tribe> tribe = TribeSavedData.get(p.server).withMember(c.getUUID());
        Optional<Town> t = tribe.flatMap(x -> TownSavedData.get(p.server).get(x.id())).filter(x -> RivalCities.members(p.server, x).contains(p.getUUID()));
        if (t.isEmpty()) return false;
        String plot = tribe.get().find(c.getUUID()).filter(m -> m.kin()).map(m -> m.home()).orElse("");
        Family f = Households.of(p.server, t.get().id()).homes().get(plot);
        Optional<Homes.House> h = house(p.server, t.get(), plot);
        if (f == null || h.isEmpty() || f.ask().filter(a -> a.crew().isEmpty()).isEmpty()) return false;
        Ask a = f.ask().get();
        var held = p.getItemInHand(InteractionHand.MAIN_HAND);
        if (a.kind() == Favour.MEAL && CampChores.cooked(p.serverLevel(), held)) {
            if (!Favour.evening(time(p.server))) {
                Notify.bar(p, Notify.Tone.NOTE, "civ.favours.not_yet", Families.name(f));
                return true;
            }
            held.consume(1, p);
            c.playEat();
            done(p.server, t.get(), h.get(), f);
            return true;
        }
        if (a.kind() != Favour.YOUNG || a.progress() > 0 || !c.isBaby() || !held.isEmpty()) return false;
        put(p.server, t.get(), plot, f.asking(Optional.of(a.at(1))));
        CrewOrders.follow(c, p);
        Notify.bar(p, Notify.Tone.NEWS, "civ.favours.found", Families.name(f));
        return true;
    }

    /** Sends the crew at {@code job} to do it: they stop work for the rest of the day. Why not, or empty. */
    public static Optional<Component> send(MinecraftServer server, Town t, String plot, String job) {
        Tribe tribe = TribeSavedData.get(server).get(t.id()).orElseThrow();
        Family f = Households.of(server, t.id()).homes().get(plot);
        Optional<Homes.House> h = house(server, t, plot);
        if (f == null || h.isEmpty() || f.ask().filter(a -> a.crew().isEmpty()).isEmpty()) return Optional.of(Notify.text("civ.favours.none"));
        if (!Crews.leaders(server, tribe).containsKey(CrewShares.group(job))) return Optional.of(Notify.text("civ.favours.no_leader"));
        if (!Favour.crewTime(time(server))) return Optional.of(Notify.text("civ.favours.late"));
        boolean busy = Households.of(server, t.id()).homes().values().stream().anyMatch(x -> x.ask().filter(a -> a.crew().equals(job)).isPresent());
        if (busy) return Optional.of(Notify.text("civ.favours.busy"));
        if (CrewOrders.sendAway(server, tribe, job, Families.door(server, t, h.get().building()), DayRoutine.DUSK_FROM - time(server)) == 0) return Optional.of(Notify.text("civ.favours.nobody"));
        put(server, t, plot, f.asking(f.ask().map(a -> a.sent(job))));
        return Optional.empty();
    }

    private static void done(MinecraftServer server, Town t, Homes.House h, Family f) {
        if (f.ask().filter(a -> a.kind() == Favour.YOUNG).isPresent()) child(server, t, h).ifPresent(CrewOrders::release);
        put(server, t, h.plot(), f.thanked());
        Notify.newsAll(server, RivalCities.members(server, t), Notify.Tone.NEWS, "civ.favours.done", Families.name(f));
    }

    private static boolean lost(CreatureEntity c) {
        Optional<Tribe> t = TribeSavedData.get(c.getServer()).withMember(c.getUUID());
        Family f = t.flatMap(x -> x.find(c.getUUID()).map(m -> Households.of(c.getServer(), x.id()).homes().get(m.home()))).orElse(null);
        return f != null && f.ask().filter(a -> a.kind() == Favour.YOUNG && a.crew().isEmpty()).isPresent();
    }

    // ---- what is where ------------------------------------------------------------------------------------------------

    /** The nearest of the town's players within {@code range} of a place. */
    private static Optional<ServerPlayer> near(MinecraftServer server, Town t, ServerLevel level, BlockPos at, int range) {
        return RivalCities.members(server, t).stream().map(server.getPlayerList()::getPlayer)
                .filter(p -> p != null && p.level() == level && !p.isSpectator() && Math.hypot(p.getX() - at.getX(), p.getZ() - at.getZ()) <= range).findFirst();
    }

    private static int lamps(MinecraftServer server, Town t, Homes.House h) {
        ServerLevel level = Towns.levelOf(server, t);
        BlockPos door = Families.door(server, t, h.building());
        int n = 0;
        for (BlockPos b : BlockPos.betweenClosed(door.offset(-BY_DOOR, -1, -BY_DOOR), door.offset(BY_DOOR, 4, BY_DOOR))) if (level.getBlockState(b).is(LAMPS)) n++;
        return n;
    }

    /** The family's young one, if it is here and not grown. */
    private static Optional<CreatureEntity> child(MinecraftServer server, Town t, Homes.House h) {
        ServerLevel level = Towns.levelOf(server, t);
        if (level == null) return Optional.empty();
        for (var m : h.living()) {
            Entity e = m.kin() ? level.getEntity(m.id()) : null;
            if (e instanceof CreatureEntity c && c.isAlive() && c.isBaby()) return Optional.of(c);
        }
        return Optional.empty();
    }

    /** The city a family is from, in the town's own world. */
    private static Optional<RivalCity> home(MinecraftServer server, Town t, Family f) {
        return f.city().flatMap(c -> RivalCityData.get(server).get(c)).filter(c -> c.dim().equals(t.hall().dim()));
    }

    /** It goes off a little way outside the streets, on the side its id picks, and waits there to be found. */
    private static void wander(MinecraftServer server, Town t, ServerLevel level, CreatureEntity c) {
        int out = CityPlan.edge(Towns.size(server, t).rings) + WANDERS, side = Math.floorMod(c.getUUID().hashCode(), 4);
        int x = t.hall().x() + (side == 0 ? out : side == 1 ? -out : 0), z = t.hall().z() + (side == 2 ? out : side == 3 ? -out : 0);
        if (!level.isLoaded(new BlockPos(x, t.hall().y(), z))) return;
        CrewOrders.keepAt(c, new BlockPos(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z), z), 2 * Families.TICK);
    }
}
