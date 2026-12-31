package dev.primordia.neoforge.voyage;

import dev.primordia.core.civ.hero.Duty;
import dev.primordia.core.civ.hero.Hero;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.skill.Skill;
import dev.primordia.core.nest.NestRoles;
import dev.primordia.core.voyage.ShipMesh;
import dev.primordia.core.voyage.ShipRecord;
import dev.primordia.core.voyage.fight.BoardRules;
import dev.primordia.core.voyage.ship.CrewWork;
import dev.primordia.core.voyage.ship.CrewWork.Job;
import dev.primordia.core.voyage.ship.ModuleKind;
import dev.primordia.neoforge.data.GenomeCodecs;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.entity.CreatureRecord;
import dev.primordia.neoforge.nest.CreatureStorage;
import dev.primordia.neoforge.nest.NestJobs;
import dev.primordia.neoforge.network.Net;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import dev.primordia.neoforge.civ.hero.Heroes;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.skill.PartySkills;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * The shipmates: creatures that crew a player's ship ({@link CrewWork}, {@code docs/ship-interiors.md}). One that comes aboard is packed into its
 * owner's storage as any other, and the ship keeps only a note of it ({@link RoomStore.Berth}). So nothing that happens to a ship can hurt,
 * lose or double one. What walks the rooms is its likeness ({@link AboardBodies}). Their work is worked out from the notes, whether or not
 * anyone is inside, and only while someone is aboard.
 */
public final class Berths {
    private Berths() {}

    /** One that crews a ship, as it is now. {@code pips}: how good it is at its job. */
    public record Mate(UUID id, UUID owner, String name, Genome body, Map<String, NestRoles.Rating> ratings, Optional<Job> job, int pips, boolean fed) {
        int works() {
            return CrewWork.works(pips, fed);
        }
    }

    /** A ship's shipmates as last worked out, and when. */
    private record Known(List<Mate> mates, long at) {}

    /** How long what is known of a ship's shipmates is good for, in ticks. Every change here forgets it at once. */
    private static final int KNOWN = 60;
    /** How many step up at once to be chosen from. */
    public static final int LINE = 4;

    private static final ServerScoped<Map<Integer, Known>> known = ServerScoped.of(HashMap::new); // memory-only: worked out from the notes
    private static final ServerScoped<Map<Integer, Long>> seconds = ServerScoped.of(HashMap::new); // memory-only: the second each plot was last looked after
    /** Hostile ships each ship's lookout has called out. */
    private static final ServerScoped<Map<Integer, Set<UUID>>> called = ServerScoped.of(HashMap::new); // memory-only: at worst it is called again
    /** What each player's stored creatures are good at, while they have the screen open. */
    private static final ServerScoped<Map<UUID, Map<UUID, Seen>>> rated = ServerScoped.perPlayer(HashMap::new); // memory-only

    /** The best Leading aboard each ship, as last looked at. */
    private static final ServerScoped<Map<Integer, Double>> led = ServerScoped.of(HashMap::new); // memory-only: looked at each second
    /** What leading shipmates taught somebody today: the day, and how much. */
    private static final ServerScoped<Map<UUID, long[]>> taught = ServerScoped.of(HashMap::new); // memory-only: a restart may teach a day twice

    private record Seen(String name, Genome body, Map<String, NestRoles.Rating> ratings) {}

    static void register() {
        WorldClock.everyPlayer(20, p -> {
            int plot = plot(p);
            if (plot == 0) return;
            long second = p.server.overworld().getGameTime() / 20;
            Long was = seconds.get().put(plot, second);
            if (was == null || was != second) second(p.server, plot, second % 5 == 0);
        });
    }

    /** The plot of the player's ship someone is aboard, in its rooms or its seats; 0 for none. */
    private static int plot(ServerPlayer p) {
        int in = Interiors.plotOf(p);
        if (in > 0) return BoardRules.hostilePlot(in) ? 0 : in;
        return p.getVehicle() instanceof ShipEntity s ? ShipTools.record(s).map(ShipRecord::plot).orElse(0) : 0;
    }

    // ---- who they are -------------------------------------------------------------------------------------------

    /** Who crews the ship of a plot, in the order they came. Notes that no longer hold are dropped: the creature left its owner's storage, its owner lost the right, or the ship has fewer places. */
    public static List<Mate> mates(MinecraftServer server, int plot) {
        long now = server.overworld().getGameTime();
        Known k = known.get().get(plot);
        if (k != null && now - k.at >= 0 && now - k.at < KNOWN) return k.mates;
        Voyage.Data d = Voyage.Data.get(server);
        RoomStore store = plot == 0 ? null : d.rooms.get(plot);
        if (store == null || store.berths.isEmpty()) return List.of();
        Optional<ShipRecord> ship = Interiors.record(server, plot);
        if (ship.isEmpty()) return List.of(); // in the hangar or wrecked: the notes wait
        int places = places(ship.get());
        List<Job> open = open(ship.get());
        Set<Job> taken = EnumSet.noneOf(Job.class);
        List<Mate> out = new ArrayList<>();
        List<RoomStore.Berth> kept = new ArrayList<>();
        for (RoomStore.Berth b : store.berths) {
            Optional<CompoundTag> tag = CreatureStorage.get(server).stored(b.owner(), b.id());
            if (tag.isEmpty() || kept.size() >= places || !Hangars.mayCrew(server, b.owner(), ship.get().owner())) continue;
            Seen seen = k == null ? null : k.mates.stream().filter(m -> m.id.equals(b.id())).findFirst().map(m -> new Seen(m.name, m.body, m.ratings)).orElse(null);
            if (seen == null) seen = seen(tag.get()).orElse(null);
            if (seen == null) continue;
            Map<String, NestRoles.Rating> can = seen.ratings;
            Optional<Job> job = Job.byId(b.job()).filter(j -> open.contains(j) && !taken.contains(j) && CrewWork.pips(j, can) > 0);
            job.ifPresent(taken::add);
            kept.add(b);
            out.add(new Mate(b.id(), b.owner(), seen.name, seen.body, can, job, job.map(j -> OwnPlaces.pips(server, b.id(), j, CrewWork.pips(j, can))).orElse(0), b.fed() == day(server)));
        }
        if (kept.size() < store.berths.size()) {
            store.berths.clear();
            store.berths.addAll(kept);
            d.setDirty();
        }
        List<Mate> mates = List.copyOf(out);
        known.get().put(plot, new Known(mates, now));
        return mates;
    }

    private static Optional<Seen> seen(CompoundTag tag) {
        var s = CreatureRecord.summary(tag);
        Optional<Genome> body = s.genome().flatMap(g -> GenomeCodecs.GENOME.parse(NbtOps.INSTANCE, g).result());
        if (body.isEmpty()) return Optional.empty();
        String name = tag.getString(CreatureEntity.TAG_GIVEN_NAME);
        return Optional.of(new Seen(name.isEmpty() ? body.get().name() : name, body.get(), NestJobs.ratings(body, s.nestDays())));
    }

    /** Works everything out again the next time it is asked for: something changed. */
    static void forget(int plot) {
        known.get().remove(plot);
    }

    private static int places(ShipRecord r) {
        return CrewWork.places(r.design().shipClass(), r.stats().bunks());
    }

    private static List<Job> open(ShipRecord r) {
        return CrewWork.open(r.stats().rooms(), (int) r.design().of(ModuleKind.HARDPOINT).stream().filter(ShipMesh::turret).count());
    }

    private static int day(MinecraftServer server) {
        return (int) (server.overworld().getDayTime() / 24000);
    }

    /** Whether a creature crews any ship, one in the hangar too: whoever does has no duty elsewhere. */
    public static boolean aboard(MinecraftServer server, UUID id) {
        return Voyage.Data.get(server).rooms.values().stream().anyMatch(r -> r.berths.stream().anyMatch(b -> b.id().equals(id)));
    }

    /** The best Leading of the players aboard, the heroes with them and those who crew the ship. */
    private static double leading(MinecraftServer server, int plot, List<Mate> mates) {
        double best = 0;
        for (ServerPlayer p : riders(server, plot)) best = Math.max(best, PartySkills.best(p, Skill.LEADING));
        for (Mate m : mates) best = Math.max(best, Heroes.get(server, m.id).filter(Hero::helps).map(h -> h.value(Skill.LEADING)).orElse(0.0));
        return best;
    }

    private static List<ServerPlayer> riders(MinecraftServer server, int plot) {
        return server.getPlayerList().getPlayers().stream().filter(p -> plot(p) == plot).toList();
    }

    /** So many shipmates ate: that teaches whoever is aboard to lead, and the heroes among the crew half as much. */
    private static void lesson(MinecraftServer server, int plot, int ate) {
        if (ate == 0) return;
        for (ServerPlayer p : riders(server, plot)) {
            int n = lesson(server, p.getUUID(), ate * CrewWork.LESSON);
            if (n > 0) PartySkills.together(server, p.getUUID(), Skill.LEADING, n);
        }
        for (Mate m : mates(server, plot)) {
            int n = Heroes.get(server, m.id).isEmpty() ? 0 : lesson(server, m.id, ate * CrewWork.LESSON / 2);
            if (n > 0) Heroes.learn(server, m.id, Skill.LEADING, n);
        }
    }

    /** What is left of a day's lessons for somebody, out of {@code n}. Taking one off and aboard again teaches no more. */
    private static int lesson(MinecraftServer server, UUID who, int n) {
        long[] had = taught.get().computeIfAbsent(who, k -> new long[2]);
        if (had[0] != day(server)) {
            had[0] = day(server);
            had[1] = 0;
        }
        int more = (int) Math.min(n, CrewWork.LESSONS_A_DAY - had[1]);
        had[1] += Math.max(0, more);
        return more;
    }

    // ---- what they do -------------------------------------------------------------------------------------------

    /** How well a job is done aboard this ship by a creature, in pips: none if nobody has it, a player has taken its station, or no player is aboard. */
    public static int pips(ShipEntity ship, Job job) {
        if (relieved(ship, job)) return 0;
        int plot = ShipTools.record(ship).map(ShipRecord::plot).orElse(0);
        return plot == 0 || !manned(ship, plot) ? 0 : mate(ship.getServer(), plot, job).map(m -> CrewWork.works(m.pips, m.fed, led.get().getOrDefault(plot, 0.0))).orElse(0);
    }

    /** Whether a player rides this ship or is in its rooms: an empty one's creatures do nothing. */
    private static boolean manned(ShipEntity ship, int plot) {
        return ship.getPassengers().stream().anyMatch(e -> e instanceof ServerPlayer) || Interiors.anyone(ship.getServer(), plot);
    }

    private static Optional<Mate> mate(MinecraftServer server, int plot, Job job) {
        return mates(server, plot).stream().filter(m -> m.job.filter(j -> j == job).isPresent()).findFirst();
    }

    /** Whether a player sits where this job is done: the creature there makes way. */
    static boolean relieved(ShipEntity ship, Job job) {
        int seat = job == Job.ENGINEER ? ship.stationSeat() : job == Job.GUNNER && dev.primordia.core.voyage.BeltRules.GUNNER != ship.stationSeat() ? dev.primordia.core.voyage.BeltRules.GUNNER : -1;
        return seat >= 0 && ship.works(seat) && ship.getPassengers().stream().anyMatch(e -> e instanceof ServerPlayer && ship.seatOf(e) == seat);
    }

    /** Once a second for a ship someone is aboard. */
    private static void second(MinecraftServer server, int plot, boolean cooks) {
        List<Mate> mates = mates(server, plot);
        led.get().put(plot, leading(server, plot, mates));
        AboardBodies.second(server, plot, mates);
        ShipEntity ship = Interiors.body(server, plot).orElse(null);
        if (ship == null) return;
        watch(server, plot, ship);
        if (mates.isEmpty()) return;
        Voyage.Data d = Voyage.Data.get(server);
        if (cooks) cook(server, plot, ship, d);
        meals(server, plot, d);
        load(ship);
    }

    /** The cook keeps a few meals in the Larder, from the hold. Only plain food: nothing rare, and nothing that does more than fill. */
    private static void cook(MinecraftServer server, int plot, ShipEntity ship, Voyage.Data d) {
        Optional<Mate> cook = mate(server, plot, Job.COOK);
        // The Larder is open to more players than the hold may be: only for a cook whose owner may open both.
        if (cook.isEmpty() || !Hangars.mayHold(server, cook.get().owner(), ship.owner())) return;
        var larder = d.rooms(plot).larder();
        if (larder.stream().mapToInt(s -> plain(s) ? s.getCount() : 0).sum() >= LARDER_KEEPS) return;
        SimpleContainer bay = ship.bay();
        for (int i = 0; i < bay.getContainerSize(); i++) {
            ItemStack st = bay.getItem(i);
            if (!plain(st)) continue;
            for (int pass = 0; pass < 2; pass++)
                for (int j = 0; j < larder.size(); j++) {
                    ItemStack in = larder.get(j);
                    if (pass == 0 ? !ItemStack.isSameItemSameComponents(in, st) || in.getCount() >= in.getMaxStackSize() : !in.isEmpty()) continue;
                    ItemStack one = bay.removeItem(i, Math.min(LARDER_KEEPS, in.isEmpty() ? st.getMaxStackSize() : in.getMaxStackSize() - in.getCount()));
                    if (in.isEmpty()) larder.set(j, one);
                    else in.grow(one.getCount());
                    bay.setChanged();
                    d.setDirty();
                    return;
                }
        }
    }

    /** How many meals the cook keeps in the Larder. */
    private static final int LARDER_KEEPS = 16;

    /** Food that only fills: what a creature eats, and what a cook takes. */
    static boolean plain(ItemStack s) {
        FoodProperties f = s.get(DataComponents.FOOD);
        return f != null && f.nutrition() > 0 && f.effects().isEmpty() && s.getRarity() == Rarity.COMMON && !s.is(Interiors.SHIP_GOODS) && !s.has(DataComponents.CUSTOM_NAME);
    }

    /** Each eats once a day from the Larder, on days someone is aboard. With nothing there it works as well as the least of them, and asks again. */
    private static void meals(MinecraftServer server, int plot, Voyage.Data d) {
        RoomStore store = d.rooms(plot);
        int day = day(server), ate = 0;
        for (int i = 0; i < store.berths.size(); i++) {
            RoomStore.Berth b = store.berths.get(i);
            if (b.fed() == day) continue;
            Optional<ItemStack> food = store.larder().stream().filter(Berths::plain).min(Comparator.comparingInt(s -> s.get(DataComponents.FOOD).nutrition()));
            if (food.isEmpty()) break;
            food.get().shrink(1);
            ate++;
            store.berths.set(i, new RoomStore.Berth(b.id(), b.owner(), b.job(), day));
            d.setDirty();
            forget(plot);
            AboardBodies.eats(server, plot, b.id());
        }
        lesson(server, plot, ate);
    }

    /** The loader carries what is thrown down beside the landed ship into its hold, for whoever may open the hold. */
    private static void load(ShipEntity ship) {
        if (!ship.onGround() || ship.crippled()) return;
        int stacks = CrewWork.carries(pips(ship, Job.LOADER));
        if (stacks == 0) return;
        for (ItemEntity e : ship.level().getEntitiesOfClass(ItemEntity.class, ship.getBoundingBox().inflate(CrewWork.LOADER_REACH + 8),
                e -> e.isAlive() && !e.hasPickUpDelay() && e.getOwner() instanceof ServerPlayer p && Hangars.mayHold(p, ship) && ship.distanceToHull(e.position()) <= CrewWork.LOADER_REACH)) {
            if (stacks == 0) return;
            ItemStack left = Cargo.put(ship, e.getItem());
            if (left.getCount() == e.getItem().getCount()) continue; // no room for it
            stacks--;
            ((ServerLevel) ship.level()).sendParticles(net.minecraft.core.particles.ParticleTypes.POOF, e.getX(), e.getY() + 0.2, e.getZ(), 3, 0.1, 0.1, 0.1, 0.01);
            ship.level().playSound(null, e.blockPosition(), net.minecraft.sounds.SoundEvents.ITEM_PICKUP, net.minecraft.sounds.SoundSource.NEUTRAL, 0.3f, 1.2f);
            if (left.isEmpty()) e.discard();
            else e.setItem(left);
        }
    }

    /** The lookout, or the Watch Bell, calls out a hostile ship to everyone aboard, once for each ship. */
    private static void watch(MinecraftServer server, int plot, ShipEntity ship) {
        double far = CrewWork.calls(pips(ship, Job.LOOKOUT), AddOns.has(ship, dev.primordia.core.voyage.ship.AddOn.WATCH_BELL));
        if (far == 0 || !(ship.getControllingPassenger() instanceof ServerPlayer pilot)) return;
        Set<UUID> told = called.get().computeIfAbsent(plot, k -> new HashSet<>());
        List<Voids.CorsairEntity> near = ship.level().getEntitiesOfClass(Voids.CorsairEntity.class, ship.getBoundingBox().inflate(far), c -> c.isAlive() && c.hostileTo(pilot) && c.distanceTo(ship) <= far);
        told.retainAll(near.stream().map(Voids.CorsairEntity::getUUID).toList()); // one that went away and came back is news again
        String name = mate(server, plot, Job.LOOKOUT).map(Mate::name).orElse("");
        for (Voids.CorsairEntity c : near) {
            if (!told.add(c.getUUID())) continue;
            for (ServerPlayer p : server.getPlayerList().getPlayers()) if (plot(p) == plot) {
                long off = Math.round(c.distanceTo(ship) / 10) * 10;
                if (name.isEmpty()) {
                    Notify.bar(p, Notify.Tone.DANGER, "voyage.mate.bell", c.getName(), off);
                    p.playNotifySound(net.minecraft.sounds.SoundEvents.BELL_BLOCK, net.minecraft.sounds.SoundSource.PLAYERS, 0.7f, 1.2f);
                } else Notify.bar(p, Notify.Tone.DANGER, "voyage.mate.sees", name, c.getName(), off);
            }
        }
    }

    /**
     * What a creature at the guns fires at with no mark to go by: whoever is already after this ship or its pilot, the nearest first. It never
     * starts a fight.
     */
    static Optional<LivingEntity> foe(ServerLevel level, ShipEntity ship, ServerPlayer pilot, double range) {
        return level.getEntitiesOfClass(LivingEntity.class, ship.getBoundingBox().inflate(range), e -> e.isAlive() && e != ship
                        && (e instanceof Voids.CorsairEntity c ? c.hunts(ship, pilot) : e instanceof Enemy && e instanceof Mob m && (m.getTarget() == ship || m.getTarget() == pilot))
                        && ShipTools.mayHurt(pilot, ship, e))
                .stream().min(Comparator.comparingDouble(e -> e.distanceToSqr(ship)));
    }

    // ---- the screen ---------------------------------------------------------------------------------------------

    /** Opens the shipmates' screen for someone at the Ship's Nest. */
    static void open(ServerPlayer p) {
        send(p, NOBODY, 0, true);
    }

    /** Whom the screen lists besides the crew: nobody, whoever could come aboard, or (a job's id) whoever could do that job. */
    public static final String NOBODY = "", ANYONE = "any";

    /** Sends what the screen shows. {@code rooms}: with the floors and the stations too, which only a screen that opens needs. */
    private static void send(ServerPlayer p, String list, int page, boolean rooms) {
        int plot = Interiors.plotOf(p);
        Optional<ShipRecord> r = Interiors.record(p.server, plot);
        if (r.isEmpty() || BoardRules.hostilePlot(plot)) return;
        ShipEntity ship = Interiors.body(p.server, plot).orElse(null);
        List<Job> open = open(r.get());
        List<Mate> mates = mates(p.server, plot);
        CompoundTag t = new CompoundTag();
        t.putString("Ship", r.get().design().name());
        t.putInt("Places", places(r.get()));
        t.putInt("Open", open.stream().mapToInt(j -> 1 << j.ordinal()).sum());
        t.putInt("Food", Voyage.Data.get(p.server).rooms(plot).larder().stream().mapToInt(s -> plain(s) ? s.getCount() : 0).sum());
        boolean may = Hangars.mayCrew(p.server, p.getUUID(), r.get().owner());
        t.putBoolean("May", may);
        ListTag crew = new ListTag();
        for (Mate m : mates) {
            CompoundTag e = row(m.id, m.name, m.body, m.job, m.pips);
            e.putBoolean("Hungry", !m.fed);
            e.putBoolean("Relieved", ship != null && m.job.filter(j -> relieved(ship, j)).isPresent());
            e.putBoolean("Mine", m.owner.equals(p.getUUID()) || r.get().owner().equals(p.getUUID()));
            if (!m.owner.equals(p.getUUID())) e.putString("Owner", p.server.getProfileCache() == null ? "?" : p.server.getProfileCache().get(m.owner).map(com.mojang.authlib.GameProfile::getName).orElse("?"));
            crew.add(e);
        }
        t.put("Crew", crew);
        if (rooms) t.put("Rooms", AboardBodies.rooms(p.serverLevel(), plot));
        Optional<Job> job = Job.byId(list).filter(open::contains);
        if (may && (job.isPresent() || list.equals(ANYONE))) {
            List<Could> could = could(p, plot, open);
            List<CompoundTag> rows = new ArrayList<>();
            if (job.isEmpty()) for (Could c : could) rows.add(row(c.id, c.seen.name, c.seen.body, c.best, c.best.map(j -> CrewWork.pips(j, c.seen.ratings)).orElse(0)));
            else {
                for (Mate m : mates) if (m.job.filter(j -> j == job.get()).isEmpty()) rows.add(row(m.id, m.name, m.body, m.job, CrewWork.pips(job.get(), m.ratings)));
                for (Could c : could) rows.add(row(c.id, c.seen.name, c.seen.body, Optional.empty(), CrewWork.pips(job.get(), c.seen.ratings)));
                rows.removeIf(e -> e.getInt("Pips") == 0);
                rows.sort(Comparator.comparingInt(e -> -e.getInt("Pips"))); // equals stay: the crew before those ashore
                for (CompoundTag e : rows) e.putString("How", CrewWork.change(crewOf(mates), places(r.get()), job.get(), e.getUUID("Id").toString()).name().toLowerCase(java.util.Locale.ROOT));
            }
            int pages = Math.max(1, (rows.size() + LINE - 1) / LINE), at = Math.floorMod(page, pages);
            ListTag some = new ListTag();
            some.addAll(rows.subList(Math.min(rows.size(), at * LINE), Math.min(rows.size(), (at + 1) * LINE)));
            t.put("Could", some);
            t.putInt("Page", at);
            t.putInt("Pages", pages);
        }
        t.putString("List", job.map(Job::id).orElse(may && list.equals(ANYONE) ? ANYONE : NOBODY));
        Net.send(p, new VoyagePayloads.Shipmates(t));
    }

    private static List<CrewWork.Hand> crewOf(List<Mate> mates) {
        return mates.stream().map(m -> new CrewWork.Hand(m.id.toString(), m.job, m.ratings)).toList();
    }

    private static CompoundTag row(UUID id, String name, Genome body, Optional<Job> job, int pips) {
        CompoundTag e = new CompoundTag();
        e.putUUID("Id", id);
        e.putString("Name", name);
        GenomeCodecs.GENOME.encodeStart(NbtOps.INSTANCE, body).result().ifPresent(b -> e.put("Body", b));
        e.putString("Job", job.map(Job::id).orElse(""));
        e.putInt("Pips", pips);
        return e;
    }

    /** One that could come aboard, with the job it is best at. */
    private record Could(UUID id, Seen seen, Optional<Job> best) {}

    /** Who of a player's own could come: those of the pack that are with them, and all in storage, whoever is best at a job nobody has yet first. */
    private static List<Could> could(ServerPlayer p, int plot, List<Job> open) {
        Set<UUID> gone = new HashSet<>(mates(p.server, plot).stream().map(Mate::id).toList());
        List<Job> free = new ArrayList<>(open);
        mates(p.server, plot).forEach(m -> m.job.ifPresent(free::remove));
        Map<UUID, Seen> was = rated.get().getOrDefault(p.getUUID(), Map.of()), now = new HashMap<>();
        List<Could> out = new ArrayList<>();
        for (CreatureEntity c : pack(p)) c.genome().ifPresent(g -> out.add(could(c.getUUID(), new Seen(c.getName().getString(), g, NestJobs.ratings(c.genome(), c.work.days())), free, open)));
        CreatureStorage.get(p.server).nameUnnamed(p.getUUID());
        for (CompoundTag t : CreatureStorage.get(p.server).of(p.getUUID())) {
            UUID id = t.getUUID("UUID");
            if (gone.contains(id) || t.getInt("Age") < 0) continue;
            Seen s = was.containsKey(id) ? was.get(id) : seen(t).orElse(null);
            if (s == null) continue;
            now.put(id, s);
            out.add(could(id, s, free, open));
        }
        rated.get().put(p.getUUID(), now);
        out.sort(Comparator.comparingInt((Could c) -> -c.best.map(j -> CrewWork.pips(j, c.seen.ratings) + (free.contains(j) ? 10 : 0)).orElse(0)).thenComparing(c -> c.seen.name));
        return out;
    }

    private static Could could(UUID id, Seen s, List<Job> free, List<Job> open) {
        return new Could(id, s, CrewWork.best(free, s.ratings).or(() -> CrewWork.best(open, s.ratings)));
    }

    /** A player's own pack that is in the rooms with them. */
    private static List<CreatureEntity> pack(ServerPlayer p) {
        return p.serverLevel().getEntitiesOfClass(CreatureEntity.class, Interiors.bounds(Interiors.plotOf(p)),
                c -> c.isAlive() && !c.isDowned() && !c.isBaby() && c.isTame() && c.isOwnedBy(p) && c.groupOwner().isEmpty() && c.order().inPack() && !c.isVehicle() && !c.isPassenger());
    }

    /** Something done on the screen: one comes aboard, is given a job (the list's) or goes home, or others are to step up. Refusals are told; the screen is sent again either way. */
    static void act(ServerPlayer p, VoyagePayloads.MateAct msg) {
        int plot = Interiors.plotOf(p);
        Optional<ShipRecord> r = Interiors.record(p.server, plot);
        if (r.isEmpty() || BoardRules.hostilePlot(plot) || !p.isAlive() || p.isSpectator()) return;
        String no = switch (msg.act()) {
            case "add" -> add(p, plot, r.get(), msg.who());
            case "give" -> Job.byId(msg.list()).map(j -> give(p, plot, r.get(), msg.who(), j)).orElse(null);
            case "home" -> home(p, plot, r.get(), msg.who());
            default -> null;
        };
        if (no != null) Notify.bar(p, Notify.Tone.DANGER, no);
        send(p, msg.act().equals("list") ? msg.list() : NOBODY, msg.page(), false);
    }

    private static String add(ServerPlayer p, int plot, ShipRecord r, UUID id) {
        if (!Hangars.mayCrew(p.server, p.getUUID(), r.owner())) return "voyage.mate.not_yours";
        if (Heroes.get(p.server, id).filter(h -> h.duty().kind() != Duty.Kind.NONE).isPresent()) return "voyage.mate.on_duty"; // away doing something else
        List<Mate> mates = mates(p.server, plot);
        if (mates.size() >= places(r)) return "voyage.mate.full";
        Voyage.Data d = Voyage.Data.get(p.server);
        if (mates.stream().anyMatch(m -> m.id.equals(id))) return "voyage.mate.away";
        CreatureStorage storage = CreatureStorage.get(p.server);
        if (storage.stored(p.getUUID(), id).isEmpty()) {
            CreatureEntity c = pack(p).stream().filter(x -> x.getUUID().equals(id)).findFirst().orElse(null);
            if (c == null) return "voyage.mate.away";
            if (c.bagsHoldItems()) return "nest.creatures.empty_bags";
            if (!CreatureStorage.store(p, c, false)) return "nest.creatures.storage_full";
        }
        Optional<Seen> s = storage.stored(p.getUUID(), id).filter(t -> t.getInt("Age") >= 0).flatMap(Berths::seen);
        if (s.isEmpty()) return "voyage.mate.away";
        List<Job> free = new ArrayList<>(open(r));
        mates.forEach(m -> m.job.ifPresent(free::remove));
        // One that crews another ship, as one in the hangar, leaves it for this one.
        d.rooms.forEach((n, there) -> {
            if (there.berths.removeIf(b -> b.id().equals(id))) forget(n);
        });
        d.rooms(plot).berths.add(new RoomStore.Berth(id, p.getUUID(), CrewWork.best(free, s.get().ratings).map(Job::id).orElse(""), day(p.server) - 1)); // its first meal is from this ship's Larder
        changed(p.server, plot, d);
        return null;
    }

    /** Gives a creature a job, from ashore too. Whoever had it takes the other's job, rests, or goes home for the bunk ({@link CrewWork#change}). */
    private static String give(ServerPlayer p, int plot, ShipRecord r, UUID id, Job job) {
        if (!Hangars.mayCrew(p.server, p.getUUID(), r.owner())) return "voyage.mate.not_yours";
        List<Mate> mates = mates(p.server, plot);
        Mate m = mates.stream().filter(x -> x.id.equals(id)).findFirst().orElse(null), had = mates.stream().filter(x -> x.job.filter(j -> j == job).isPresent()).findFirst().orElse(null);
        if (!open(r).contains(job) || had != null && had.id.equals(id) || m != null && CrewWork.pips(job, m.ratings) == 0) return "voyage.mate.away";
        CrewWork.Change change = CrewWork.change(crewOf(mates), places(r), job, id.toString());
        if (change == CrewWork.Change.FULL) return "voyage.mate.full";
        Voyage.Data d = Voyage.Data.get(p.server);
        List<RoomStore.Berth> berths = d.rooms(plot).berths;
        if (m == null) {
            // One from ashore that can't do it stays there, and so does whoever is asked for by someone else's screen.
            if (could(p, plot, open(r)).stream().noneMatch(c -> c.id.equals(id) && CrewWork.pips(job, c.seen.ratings) > 0)) return "voyage.mate.away";
            RoomStore.Berth gone = change == CrewWork.Change.REPLACES ? berths.stream().filter(b -> b.id().equals(had.id)).findFirst().orElse(null) : null;
            if (gone != null) {
                String no = home(p, plot, r, had.id);
                if (no != null) return no;
            }
            String no = add(p, plot, r, id);
            if (no != null) {
                if (gone != null) berths.add(gone);
                changed(p.server, plot, d);
                return no;
            }
        }
        String others = change == CrewWork.Change.SWAPS ? m.job.map(Job::id).orElse("") : "";
        berths.replaceAll(b -> b.id().equals(id) ? new RoomStore.Berth(id, b.owner(), job.id(), b.fed()) : had != null && b.id().equals(had.id) ? new RoomStore.Berth(b.id(), b.owner(), others, b.fed()) : b);
        changed(p.server, plot, d);
        return null;
    }

    private static String home(ServerPlayer p, int plot, ShipRecord r, UUID id) {
        Voyage.Data d = Voyage.Data.get(p.server);
        RoomStore.Berth b = d.rooms(plot).berths.stream().filter(x -> x.id().equals(id)).findFirst().orElse(null);
        if (b == null) return "voyage.mate.away";
        if (!b.owner().equals(p.getUUID()) && !r.owner().equals(p.getUUID())) return "voyage.mate.not_yours";
        d.rooms(plot).berths.remove(b);
        changed(p.server, plot, d);
        return null;
    }

    private static void changed(MinecraftServer server, int plot, Voyage.Data d) {
        d.setDirty();
        forget(plot);
        AboardBodies.second(server, plot, mates(server, plot));
    }

    // ---- for tests ----------------------------------------------------------------------------------------------

    /** How many hostile ships were called out aboard a ship and are still near. */
    public static int forTestsCalled(int plot) {
        return called.get().getOrDefault(plot, Set.of()).size();
    }

    /** What a second aboard does, now, with everything worked out afresh. */
    public static void forTestsSecond(MinecraftServer server, int plot) {
        forget(plot);
        second(server, plot, false); // the cook's turn is below, whatever second of the game it is
        ShipEntity ship = Interiors.body(server, plot).orElse(null);
        if (ship != null) cook(server, plot, ship, Voyage.Data.get(server));
    }

    public static Optional<String> forTestsAdd(ServerPlayer p, UUID id) {
        int plot = Interiors.plotOf(p);
        return Optional.ofNullable(add(p, plot, Interiors.record(p.server, plot).orElseThrow(), id));
    }

    public static Optional<String> forTestsHome(ServerPlayer p, UUID id) {
        int plot = Interiors.plotOf(p);
        return Optional.ofNullable(home(p, plot, Interiors.record(p.server, plot).orElseThrow(), id));
    }

    /** Gives one a job, as pressing its button often enough does; "" for off duty. */
    public static void forTestsJob(MinecraftServer server, int plot, UUID id, String job) {
        Voyage.Data d = Voyage.Data.get(server);
        d.rooms(plot).berths.replaceAll(b -> b.id().equals(id) ? new RoomStore.Berth(id, b.owner(), job, b.fed()) : b);
        changed(server, plot, d);
    }

    /** Gives one a job as the screen does, from ashore too. */
    public static Optional<String> forTestsGive(ServerPlayer p, UUID id, Job job) {
        int plot = Interiors.plotOf(p);
        return Optional.ofNullable(give(p, plot, Interiors.record(p.server, plot).orElseThrow(), id, job));
    }

    /** As if each had eaten today, or last the day before. */
    public static void forTestsFed(MinecraftServer server, int plot, boolean fed) {
        Voyage.Data.get(server).rooms(plot).berths.replaceAll(b -> new RoomStore.Berth(b.id(), b.owner(), b.job(), day(server) - (fed ? 0 : 1)));
        forget(plot);
    }

    public static void forTestsForget(int plot) {
        forget(plot);
    }
}
