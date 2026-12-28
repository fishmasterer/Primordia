package dev.primordia.neoforge.civ.war;

import dev.primordia.core.util.Ids;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.rival.VillageRules;
import dev.primordia.core.civ.roam.RoamRules;
import dev.primordia.core.civ.roam.Roamer;
import dev.primordia.core.civ.roam.Roamer.Goal;
import dev.primordia.core.civ.roam.Roamer.Purpose;
import dev.primordia.core.civ.war.Roster;
import dev.primordia.core.tribe.RivalTribe;
import dev.primordia.neoforge.civ.rival.Markets;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.civ.rival.RivalRoads;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.tribe.Villages;
import dev.primordia.neoforge.util.SharedTestWorld;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import org.jetbrains.annotations.Nullable;

/**
 * The carts that bring what a city's tribes make to its market (docs/villages.md, "On the road"). Each is a {@link Roamer}, moved with
 * the others by {@link Roamers}, and seen near a player as a real cart ({@link RivalRoads}). Whoever takes one has its crates, and the
 * city goes without them and without that tribe's food until another gets through.
 */
public final class TribeCarts {
    private TribeCarts() {}

    /** Whether the goods of a city's tribes go by road. Those of a city a town holds while nobody of that town is on are simply there: nobody could see to them. */
    public static boolean runs(MinecraftServer server, RivalCity c) {
        return !SharedTestWorld.is(server) && Roamers.enabled() && RivalRoads.enabled() && RivalCities.level(server, c.dim()).isPresent() && Roamers.answers(server, c.id());
    }

    /** A tribe's cart sets out from its camp. */
    public static Roamer send(MinecraftServer server, RivalTribe t, RivalCity c, String good) {
        double x = t.camp().x() + 0.5, z = t.camp().z() + 0.5;
        long now = WorldClock.now(server);
        double[] door = Roamers.gate(c, x, z);
        Roamer r = new Roamer(Ids.next(), Roamer.Kind.CART, c.id(), t.name(), Roamers.recruited(server, c, Roster.NONE, VillageRules.CREW), new Purpose(Goal.DELIVER, c.id(), door[0], door[1], now),
                c.dim(), x, z, x, z, 0, WorldClock.day(server), 0, 0, Optional.of(new Roamer.Loot(t.id(), c.id(), good, VillageRules.CRATES)));
        Roamers.add(server, r);
        return r;
    }

    /** One step of a cart. Null once it is in the city, or taken. */
    @Nullable
    static Roamer step(Roamers.Work w, Roamer r) {
        MinecraftServer server = w.server;
        RivalCity c = w.city(r.city()).orElse(null);
        Roamer.Loot load = r.loot().orElse(null);
        if (c == null || load == null) return null;
        if (!Roamers.answers(server, c.id())) return r; // as caravans do
        for (Roamer o : w.out.values())
            if (o.lord() && !o.inside(w.now) && o.dim().equals(r.dim()) && o.from(r.x(), r.z()) <= RoamRules.CATCH && RealmWars.atWar(server, o.city(), c.id())) {
                w.city(o.city()).ifPresent(home -> Markets.move(server, home, load.item(), load.crates()));
                taken(server, r, "civ.tribe_cart.lord", Roamers.who(server, o));
                return null;
            }
        boolean shut = Sieges.shut(server, c.id()), late = w.day - r.setOut() > VillageRules.CART_LATE;
        if (late && shut) return null; // back home with it
        if (late || !shut && Roamers.at(r, c)) {
            Markets.move(server, c, load.item(), load.crates());
            Villages.cart(server, load.from(), false);
            dev.primordia.neoforge.civ.rival.RealmBench.note("cart arrives", 1);
            return null;
        }
        if (RivalRoads.late(r.id())) return r;
        double[] safe = shut ? null : Roamers.shelter(w, r);
        if (safe != null) return Roamers.go(w, r.with(r.purpose().to(safe[0], safe[1])));
        double[] to = shut ? new double[]{r.x(), r.z()} : Roamers.gate(c, r.x(), r.z()); // nobody gets in: it waits where it is
        return Roamers.go(w, Roamers.aimed(w, r, Goal.DELIVER, c.id(), to[0], to[1]));
    }

    /** Somebody took it: that tribe's food and goods don't reach the city until another cart does, and a town that holds the city hears of it. */
    static void taken(MinecraftServer server, Roamer r, String key, Object by) {
        dev.primordia.neoforge.civ.rival.Safety.robbed(server, r.dim(), r.x(), r.z());
        r.loot().ifPresent(l -> {
            Villages.cart(server, l.from(), true);
            dev.primordia.neoforge.civ.rival.RealmBench.note("cart taken", 1);
            RivalCities.tellHolderOf(server, r.city(), key, by, r.name(), l.crates(), dev.primordia.neoforge.civ.rival.RivalCityWorld.itemName(l.item()));
        });
    }

    /** A player stopped it: its crates lie on the road. {@code RivalRoads} tells the city it was robbed, as for every cart. */
    static void stopped(ServerLevel level, BlockPos at, Roamer r) {
        r.loot().ifPresent(l -> {
            Villages.cart(level.getServer(), l.from(), true);
            BuiltInRegistries.ITEM.getOptional(ResourceLocation.parse(l.item())).ifPresent(item -> {
                for (int i = 0; i < l.crates(); i++) Block.popResource(level, at, new ItemStack(item, dev.primordia.core.civ.rival.TradeRoute.CRATE));
            });
        });
    }

    /** One step of a cart, without the others. */
    public static Optional<Roamer> forTestsStep(MinecraftServer server, Roamer r) {
        return Optional.ofNullable(step(new Roamers.Work(server), r));
    }

    /** The Test menu: the cart of a tribe of the city nearest a player goes by a few steps before them. */
    public static Optional<Roamer> forTestsNear(net.minecraft.server.level.ServerPlayer p) {
        MinecraftServer server = p.server;
        String dim = p.level().dimension().location().toString();
        for (var v : Villages.state(server).villages().stream().sorted(java.util.Comparator.comparingDouble(v -> dev.primordia.neoforge.civ.rival.RivalCityData.get(server).get(v.city()).map(c -> c.distanceTo(p.getBlockX(), p.getBlockZ())).orElse(1e9))).toList()) {
            RivalCity c = dev.primordia.neoforge.civ.rival.RivalCityData.get(server).get(v.city()).filter(x -> x.dim().equals(dim)).orElse(null);
            RivalTribe t = dev.primordia.neoforge.tribe.RivalSavedData.get(server).get(v.tribe()).orElse(null);
            if (c == null || t == null) continue;
            Roamer r = send(server, t, c, v.good()).at(p.getX() + p.getLookAngle().x * 12, p.getZ() + p.getLookAngle().z * 12);
            Roamers.forTestsPut(server, r);
            return Optional.of(r);
        }
        return Optional.empty();
    }

    private static final String ROUTE = "tribe_cart", LAST = "last", COUNT = "count";

    /** What stopping one costs a town with the city it was for: more each time while it goes on. */
    public static int blame(MinecraftServer server, UUID city, UUID town) {
        int day = (int) WorldClock.day(server), last = RivalCities.progress(server, city, town, ROUTE, LAST), count = RivalCities.progress(server, city, town, ROUTE, COUNT);
        int before = count > 0 && day - last <= VillageRules.STOPPED_DAYS ? count : 0;
        RivalCities.putProgress(server, city, town, ROUTE, LAST, day);
        RivalCities.putProgress(server, city, town, ROUTE, COUNT, before + 1);
        return VillageRules.stopped(before);
    }
}
