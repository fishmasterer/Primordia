package dev.primordia.neoforge.voyage;

import dev.primordia.core.voyage.Climate;
import dev.primordia.core.voyage.ColonyIncome;
import dev.primordia.core.voyage.ColonyRules;
import dev.primordia.core.voyage.FoodWeb;
import dev.primordia.core.voyage.Outpost;
import dev.primordia.core.voyage.PlanetTint;
import dev.primordia.core.voyage.SpiceRules;
import dev.primordia.core.voyage.TerraRules;
import dev.primordia.core.voyage.Vents;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.vehicle.ColonyVehicles;
import dev.primordia.neoforge.civ.war.ColonyPosts;
import dev.primordia.neoforge.network.Net;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

import java.util.Optional;

/** The colony's screen, server side: what it shows, and what its buttons do. */
public final class ColonyDesk {
    private ColonyDesk() {}

    /** Server → client: open (or refresh) a colony's screen. */
    public record Show(CompoundTag screen) implements CustomPacketPayload {
        public static final Type<Show> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "colony"));
        public static final StreamCodec<ByteBuf, Show> STREAM_CODEC = ByteBufCodecs.COMPOUND_TAG.map(Show::new, Show::screen);

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** Client → server: do this at the colony whose Outpost block stands here. The server checks everything again. */
    public record Act(BlockPos pos, String act, String arg) implements CustomPacketPayload {
        public static final Type<Act> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "colony_act"));
        public static final StreamCodec<ByteBuf, Act> STREAM_CODEC = StreamCodec.composite(BlockPos.STREAM_CODEC, Act::pos,
                ByteBufCodecs.stringUtf8(16), Act::act, ByteBufCodecs.stringUtf8(128), Act::arg, Act::new);

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    static void payloads(PayloadRegistrar r) {
        r.playToClient(Show.TYPE, Show.STREAM_CODEC, (msg, ctx) -> ctx.enqueueWork(() -> dev.primordia.neoforge.client.ColonyScreen.open(msg.screen())));
        r.playToServer(Act.TYPE, Act.STREAM_CODEC, (msg, ctx) -> ctx.enqueueWork(() -> {
            if (ctx.player() instanceof ServerPlayer p) act(p, msg.pos(), msg.act(), msg.arg());
        }));
    }

    static void open(ServerPlayer p, Outpost o) {
        Outpost now = Outposts.current(p.server, o);
        Ledgers.colony(p, now);
        Net.send(p, new Show(screen(p, now)));
    }

    /** {@code collect} takes the spice, {@code sell} sets the post the route sells to (none for ""), {@code sell_also} the second one a Market allows, {@code link} points the cargo link ("" for nowhere), {@code from_home} has home's barrels send here ("" to stop), {@code turret} buys an Uber Turret, {@code plan} shows what could be built, {@code raise} builds a kind on its best plot, {@code swap} turns an old colony's Works ("x,z" of its plot) into a House, {@code train} the colonists' next training, {@code depot} switches the Depot off or on, {@code home} goes home, {@code tint} colours the sky and water, {@code sanctuary} makes the planet the town's sanctuary and {@code sanctuary_end} gives it up, {@code post} and {@code recall} move soldiers (a stack's id, a colon and how many), {@code build} builds a saved vehicle design and {@code haul} sends a hauler for the other thing. */
    public static boolean act(ServerPlayer p, BlockPos pos, String act, String arg) {
        Optional<Outpost> found = Outposts.at(p.server, Voyage.dim(p.level()), pos);
        if (found.isEmpty() || !Outposts.friend(p, found.get()) || p.distanceToSqr(pos.getCenter()) > Voyage.REACH * Voyage.REACH * 2) return false;
        Outpost o = found.get();
        switch (act) {
            case "collect" -> Empires.collect(p, o);
            case "sell" -> {
                if (!arg.isEmpty() && Empires.postEmpire(p.server, arg, o.town()).isEmpty()) return false;
                // With no first post, the second is the first.
                Voyage.Data.get(p.server).putOutpost(arg.isEmpty() ? o.withSells(o.also()) : o.withSells(arg));
            }
            case "sell_also" -> {
                if (!o.has(dev.primordia.core.civ.TownBuilding.MARKET) || o.sells().isEmpty() || arg.equals(o.sells())) return false;
                if (!arg.isEmpty() && Empires.postEmpire(p.server, arg, o.town()).isEmpty()) return false;
                Voyage.Data.get(p.server).putOutpost(o.withAlso(arg));
            }
            case "link" -> {
                if (!CargoLinks.link(p.server, o, arg)) return false;
            }
            case "from_home" -> {
                if (!CargoLinks.fromHome(p.server, o, !arg.isEmpty())) return false;
            }
            case "tint" -> {
                if (!Tinting.choose(p, o, arg)) return false;
            }
            case "sanctuary" -> {
                if (!Sanctuaries.declare(p, o)) return false;
            }
            case "sanctuary_end" -> {
                if (!Sanctuaries.end(p, o)) return false;
            }
            case "train" -> {
                if (!dev.primordia.neoforge.tribe.TribeUpgradeData.trainColonists(p, o.town())) return false;
            }
            case "turret" -> {
                if (!UberTurrets.buy(p, o)) return false;
            }
            case "post", "recall" -> {
                String[] who = arg.split(":", 2);
                try {
                    java.util.UUID stack = java.util.UUID.fromString(who[0]);
                    int n = who.length == 2 ? Integer.parseInt(who[1]) : 1;
                    boolean fighting = ColonyThreats.waiting(o);
                    if (!(act.equals("post") ? ColonyPosts.post(p, o, stack, n, fighting) : ColonyPosts.recall(p, o, stack, n, fighting))) return false;
                } catch (IllegalArgumentException e) {
                    return false; // not one of the screen's own
                }
            }
            case "food" -> {
                if (!ColonyPosts.feed(p, o)) return false;
            }
            case "plan" -> {
                CompoundTag t = screen(p, o);
                ColonyBuilds.screen(p, o, t);
                Net.send(p, new Show(t));
                return true;
            }
            case "raise" -> {
                if (!ColonyBuilds.build(p, o, arg)) return false;
                o = Outposts.current(p.server, o);
            }
            case "depot" -> {
                if (!Depots.toggle(p, o)) return false;
            }
            case "build", "haul" -> {
                try {
                    java.util.UUID which = java.util.UUID.fromString(arg);
                    if (!(act.equals("build") ? ColonyVehicles.build(p, o, which, stores(p, o)) : ColonyVehicles.turn(p, o, which))) return false;
                } catch (IllegalArgumentException e) {
                    return false; // not one of the screen's own
                }
            }
            case "swap" -> {
                if (!Outposts.swap(p, o, arg)) return false;
            }
            case "home" -> {
                return Outposts.home(p);
            }
            default -> {
                return false;
            }
        }
        open(p, o);
        return true;
    }

    /** The chests and barrels by the Outpost block. */
    private static java.util.List<net.minecraft.world.Container> stores(ServerPlayer p, Outpost o) {
        var level = Outposts.level(p.server, o.dim());
        return level == null ? java.util.List.of() : dev.primordia.neoforge.work.Building.containers(level, Outposts.pos(o), ColonyRules.HOME_CHESTS);
    }

    /** Everything the screen shows this player. */
    public static CompoundTag screen(ServerPlayer p, Outpost o) {
        CompoundTag t = screen(p.server, o);
        Sanctuaries.screen(p, o).ifPresent(s -> t.put("Sanctuary", s));
        Outposts.town(p.server, o).ifPresent(town -> t.put("Governor", dev.primordia.neoforge.civ.TownSheets.governor(p, town, ColonyGovernors.place(o), true)));
        t.put("Vehicles", ColonyVehicles.screen(p, o, Climates.vents(p.server, o.planet()), Minerals.dug(p.server, o.dim()).isPresent(), Outposts.spiceInPeace(p.server, o), stores(p, o)));
        t.putInt("Manned", ColonyThreats.manned(p.server, o));
        t.putBoolean("Gloam", GloamRaids.near(p.server, o) > 0);
        t.put("Soldiers", ColonyPosts.screen(p, o, Climates.world(p.server, o.planet()).rows()));
        return t;
    }

    /** What it shows any of the town. */
    public static CompoundTag screen(MinecraftServer server, Outpost o) {
        CompoundTag t = new CompoundTag();
        Climates.World w = Climates.world(server, o.planet());
        TerraRules.Stage stage = w.stage;
        t.putLong("Pos", Outposts.pos(o).asLong());
        t.putString("Planet", Climates.name(o.planet()));
        t.putInt("Level", stage.ordinal());
        t.putIntArray("Gauges", new int[]{w.climate.air(), w.climate.heat(), w.climate.water()});
        t.putIntArray("Marked", w.marks.last());
        t.putBoolean("Flooded", Climates.flooded(server, o));
        t.putInt("ClimateLevel", w.climate.level());
        t.putInt("Unfilled", w.climate.unfilled());
        t.putInt("Rooted", w.climate.rooted());
        t.putInt("Resting", w.climate.resting());
        var rows = FoodWeb.rows(w.lands.values());
        t.putInt("Filled", w.rows());
        boolean steady = Climates.steady(server, o.planet());
        t.putBoolean("Slipping", !steady && w.climate.slipping(w.rows()));
        t.putBoolean("Steady", steady);
        ListTag rl = new ListTag();
        for (FoodWeb.Row r : rows) {
            CompoundTag e = new CompoundTag();
            ListTag names = new ListTag();
            for (String n : r.places()) names.add(StringTag.valueOf(n));
            e.put("Names", names);
            e.putInt("Helper", r.helper());
            rl.add(e);
        }
        t.put("Rows", rl);
        var working = w.climate.working(w.kinds());
        int[] devices = new int[Climate.Device.values().length];
        for (Climate.Device d : w.kinds()) devices[d.ordinal()]++;
        t.putIntArray("Devices", devices);
        t.putInt("Working", working.size());

        t.putInt("Turret", UberTurrets.of(server, o).isPresent() ? 0 : dev.primordia.core.voyage.EmpireRules.UBER_TURRET);
        t.putBoolean("Awake", Climates.awake(server, o));
        boolean home = Climates.homeStar(o.planet());
        t.putInt("Colonies", dev.primordia.core.voyage.HomeStar.sharing(Climates.colonies(server, o.planet()), o.town(), home).size());
        t.putBoolean("HomeStar", home);
        ColonyMoods.screen(server, o, t);
        t.putInt("Defence", ColonyThreats.turrets(server, o));
        t.putBoolean("Raid", ColonyThreats.waiting(o));
        t.putInt("Lots", ColonyRules.made(o, stage, Climates.flooded(server, o), ColonyMoods.of(server, o)));
        t.putInt("Waiting", o.waiting());
        t.putInt("Store", ColonyRules.store(o));
        t.putInt("Carries", ColonyRules.carries(o, Outposts.shipLots(server, o)));
        t.putInt("Kin", o.colonists().size());
        t.putInt("Training", dev.primordia.neoforge.tribe.TribeUpgradeData.of(server, o.town()).colonistTier());
        Minerals.dug(server, o.dim()).ifPresent(m -> t.putString("Mineral", Minerals.set(m).piece().get().getDescriptionId()));
        t.put("Cargo", CargoLinks.screen(server, o));
        Depots.screen(server, o).ifPresent(x -> t.put("Depot", x));
        Climates.spice(server, o.planet()).ifPresent(s -> {
            t.putString("Spice", s.id);
            t.putInt("Stored", Empires.stored(server, o.town(), o.key()));
            t.putInt("Room", ColonyRules.spiceRoom(o));
            t.putInt("ADawn", Outposts.spiceADawn(server, o));
            t.putBoolean("SecondAtStar", !Outposts.bestAtStar(server, o));
            t.putInt("Unrest", Outposts.unrest(server, o));
            var vents = Climates.vents(server, o.planet());
            t.putInt("Fed", ColonyIncome.fedWorks(o, vents));
            int[] v = Vents.nearest(vents, o.x(), o.z());
            if (v != null) t.putIntArray("Vent", new int[]{v[0], v[1], (int) Math.round(Math.sqrt(o.distanceSq(v[0], v[1])))});
            ListTag posts = new ListTag();
            for (String planet : new java.util.TreeMap<>(Empires.owners(server)).keySet()) {
                // Every post but the spice's own: what each buys is drawn again each day, so one that pays nothing today may tomorrow.
                if (Empires.nativeSpice(server, planet).filter(n -> n == s).isPresent()) continue;
                CompoundTag e = new CompoundTag();
                e.putString("Planet", planet);
                e.putString("Name", Climates.name(planet));
                e.putInt("Flies", Empires.pays(server, o.town(), planet, s));
                e.putInt("Pays", Empires.routePays(server, o.town(), planet, s));
                posts.add(e);
            }
            t.put("Posts", posts);
        });
        t.putString("Sells", o.sells());
        t.putBoolean("TwoPosts", o.has(dev.primordia.core.civ.TownBuilding.MARKET));
        t.putString("SellsToo", o.buyers().size() > 1 ? o.also() : "");
        // A Living planet's colours, and why they can't be changed now, if they can't.
        var no = Tinting.refusal(server, o).orElse(null);
        if (no != PlanetTint.Refusal.NOT_LIVING) {
            t.putIntArray("Tint", new int[]{w.tint.sky(), w.tint.water(), w.tint.strength()});
            t.putString("TintNo", no == null ? "" : no.name());
        }
        ListTag plots = new ListTag();
        for (var b : o.buildings()) {
            CompoundTag e = new CompoundTag();
            e.putString("Kind", b.kind().id);
            e.putInt("X", b.plot().minX());
            e.putInt("Z", b.plot().minZ());
            e.putBoolean("Done", b.done());
            plots.add(e);
        }
        t.put("Plots", plots);
        return t;
    }
}
