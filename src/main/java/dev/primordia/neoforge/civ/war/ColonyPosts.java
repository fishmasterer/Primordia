package dev.primordia.neoforge.civ.war;

import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.TownRoles;
import dev.primordia.core.civ.war.Roster;
import dev.primordia.core.civ.war.RosterRules;
import dev.primordia.core.civ.war.Squad;
import dev.primordia.core.civ.war.SquadRules;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.voyage.Outpost;
import dev.primordia.core.voyage.PostRules;
import dev.primordia.neoforge.civ.Roles;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.save.SaveFormats;
import dev.primordia.neoforge.save.Versioned;
import dev.primordia.neoforge.tribe.Tribes;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.UUID;
import java.util.function.ToDoubleFunction;
import java.util.stream.Stream;

/**
 * Soldiers of a town's garrison posted to its colonies (docs/colonies.md, "Soldiers"; the rules are {@link PostRules}). They leave the
 * garrison the moment they are sent, travel with the colony's route and are there at the next dawn, and come home the same way. A
 * post is a list of numbers as a garrison is; while the colony is loaded its soldiers stand by the Outpost block as creatures that are
 * never saved.
 */
public final class ColonyPosts {
    private ColonyPosts() {}

    // ---- what is saved ----------------------------------------------------------------------------------------------

    /**
     * The soldiers of one colony.
     *
     * @param here    those who serve there
     * @param coming  those who left the garrison and are there at the next dawn
     * @param leaving those who left the colony and are home at the next dawn
     * @param food    what the colony keeps for them, in a town's food
     * @param hungry  dawns in a row there was too little
     */
    public record Post(Roster here, Roster coming, Roster leaving, int food, int hungry) {
        static final Post NONE = new Post(Roster.NONE, Roster.NONE, Roster.NONE, 0, 0);

        public boolean empty() {
            return here.isEmpty() && coming.isEmpty() && leaving.isEmpty();
        }

        public int room() {
            return PostRules.room(here.size(), coming.size());
        }

        Post withHere(Roster r) {
            return new Post(r, coming, leaving, food, hungry);
        }

        Post withFood(int n) {
            return new Post(here, coming, leaving, n, hungry);
        }

        Stream<Squad> all() {
            return Stream.of(here, coming, leaving).flatMap(r -> r.stacks().stream());
        }
    }

    public static final class Data extends SavedData {
        public static final String NAME = "primordia_colony_posts";
        public static final Factory<Data> FACTORY = new Factory<>(Data::new, Data::load, null);
        private final Map<UUID, Map<String, Post>> towns = new LinkedHashMap<>();

        public static Data get(MinecraftServer server) {
            return server.overworld().getDataStorage().computeIfAbsent(FACTORY, NAME);
        }

        /** Keeps a post. One with nobody in it and nothing to eat is none. */
        void put(UUID town, String colony, Post p) {
            Map<String, Post> of = towns.computeIfAbsent(town, k -> new LinkedHashMap<>());
            Post was = p.empty() && p.food() == 0 ? of.remove(colony) : of.put(colony, p);
            if (of.isEmpty()) towns.remove(town);
            if (!p.equals(was)) setDirty();
        }

        @Override
        public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
            ListTag l = new ListTag();
            towns.forEach((town, of) -> of.forEach((colony, p) -> {
                CompoundTag t = new CompoundTag();
                t.putUUID("Town", town);
                t.putString("Colony", colony);
                t.put("Here", SquadNbt.writeAll(p.here().stacks()));
                t.put("Coming", SquadNbt.writeAll(p.coming().stacks()));
                t.put("Leaving", SquadNbt.writeAll(p.leaving().stacks()));
                t.putInt("Food", p.food());
                t.putInt("Hungry", p.hungry());
                l.add(t);
            }));
            tag.put("Posts", l);
            return Versioned.stamp(tag, SaveFormats.COLONY_POSTS);
        }

        static Data load(CompoundTag saved, HolderLookup.Provider registries) {
            CompoundTag tag = Versioned.upgrade(saved, SaveFormats.COLONY_POSTS);
            Data d = new Data();
            for (Tag x : tag.getList("Posts", Tag.TAG_COMPOUND)) {
                CompoundTag t = (CompoundTag) x;
                if (!t.hasUUID("Town") || t.getString("Colony").isEmpty()) continue;
                UUID town = t.getUUID("Town");
                d.towns.computeIfAbsent(town, k -> new LinkedHashMap<>()).put(t.getString("Colony"), new Post(Garrisons.roster(t, "Here", town), Garrisons.roster(t, "Coming", town),
                        Garrisons.roster(t, "Leaving", town), Math.max(0, t.getInt("Food")), Math.max(0, t.getInt("Hungry"))));
            }
            return d;
        }
    }

    // ---- looking it up ----------------------------------------------------------------------------------------------

    public static Post of(MinecraftServer server, Outpost o) {
        return Data.get(server).towns.getOrDefault(o.town(), Map.of()).getOrDefault(o.key(), Post.NONE);
    }

    private static void put(MinecraftServer server, Outpost o, Post p) {
        Data.get(server).put(o.town(), o.key(), p);
    }

    /** Every stack a town has at its colonies or on the way. */
    static Stream<Squad> stacks(MinecraftServer server, UUID town) {
        return Data.get(server).towns.getOrDefault(town, Map.of()).values().stream().flatMap(Post::all);
    }

    /** Every stack any town has there. */
    static Stream<Squad> stacks(MinecraftServer server) {
        return Data.get(server).towns.values().stream().flatMap(m -> m.values().stream()).flatMap(Post::all);
    }

    /** Whether a town ever had, or has, soldiers at a colony now. */
    public static boolean any(MinecraftServer server, UUID town) {
        return stacks(server, town).findAny().isPresent();
    }

    /** What those who can fight now are worth in Guards, less those who fell in the fight that is on. */
    public static double strength(MinecraftServer server, Outpost o) {
        Roster r = of(server, o).here();
        double n = r.strength(Garrisons.day(server, o.town()));
        for (UUID stack : FELL.get().getOrDefault(key(o), List.of())) n -= r.stack(stack).map(s -> s.rank().strength()).orElse(0.0);
        return Math.max(0, n);
    }

    /** How many Turrets they hold off as much as. */
    public static int turrets(MinecraftServer server, Outpost o) {
        return PostRules.turrets(strength(server, o));
    }

    // ---- orders -----------------------------------------------------------------------------------------------------

    private static boolean no(ServerPlayer p, String why, Object... args) {
        Notify.bar(p, Notify.Tone.NOTE, "voyage.posts.no." + why, args);
        return false;
    }

    /** Whether this player may move the colony's soldiers now; they are told if not. */
    private static Optional<Town> may(ServerPlayer p, Outpost o, boolean fighting) {
        Optional<Town> t = TownSavedData.get(p.server).get(o.town());
        if (t.isEmpty() || !Roles.check(p, t.get(), TownRoles.Act.WAR_BANNER)) return Optional.empty();
        if (!fighting) return t;
        no(p, "fighting");
        return Optional.empty();
    }

    /**
     * Up to {@code n} of a stack of the garrison set out for the colony, the well before the hurt.
     *
     * @param fighting whether something is at the colony, or on its way there
     */
    public static boolean post(ServerPlayer p, Outpost o, UUID stack, int n, boolean fighting) {
        MinecraftServer server = p.server;
        Optional<Town> t = may(p, o, fighting);
        if (t.isEmpty() || Garrisons.busy(p, o.town())) return false;
        Garrisons.Garrison g = Garrisons.of(server, o.town());
        if (g.hungry() >= RosterRules.STAYS_AFTER) return no(p, "hungry");
        Post was = of(server, o);
        if (was.room() == 0) return no(p, "full", PostRules.MOST);
        Roster.Split split = g.roster().take(stack, Math.min(n, was.room()), Garrisons.day(server, o.town()));
        if (split.taken().isEmpty()) return false;
        Garrisons.change(server, o.town(), r -> split.left());
        put(server, o, new Post(was.here(), was.coming().with(split.taken().get()), was.leaving(), was.food(), was.hungry()));
        Notify.bar(p, Notify.Tone.NEWS, "voyage.posts.sent", split.taken().get().size());
        return true;
    }

    /** Up to {@code n} of a stack go home: at the next dawn, or at once if they hadn't set out yet. */
    public static boolean recall(ServerPlayer p, Outpost o, UUID stack, int n, boolean fighting) {
        MinecraftServer server = p.server;
        if (may(p, o, fighting).isEmpty()) return false;
        Post was = of(server, o);
        long day = Garrisons.day(server, o.town());
        Roster.Split off = was.coming().take(stack, n, day);
        if (off.taken().isPresent()) {
            if (Garrisons.busy(p, o.town())) return false;
            put(server, o, new Post(was.here(), off.left(), was.leaving(), was.food(), was.hungry()));
            Garrisons.change(server, o.town(), r -> r.with(off.taken().get()));
            Notify.bar(p, Notify.Tone.NEWS, "voyage.posts.stayed", off.taken().get().size());
            return true;
        }
        Roster.Split split = was.here().take(stack, n, day);
        if (split.taken().isEmpty()) return false;
        put(server, o, new Post(split.left(), was.coming(), was.leaving().with(split.taken().get()), was.food(), was.hungry()));
        Notify.bar(p, Notify.Tone.NEWS, "voyage.posts.recalled", split.taken().get().size());
        return true;
    }

    /** Food used on the Outpost block goes to the colony's soldiers, as many of the stack as there is room for. False if it isn't for them. */
    public static boolean feed(ServerPlayer p, Outpost o, ItemStack held) {
        int each = Tribes.foodValue(held);
        Post was = of(p.server, o);
        if (each <= 0 || was.empty()) return false;
        int n = Math.min(held.getCount(), (PostRules.foodRoom(o) - was.food()) / each);
        if (n <= 0) {
            no(p, "food_full");
            return true;
        }
        put(p.server, o, was.withFood(was.food() + n * each));
        held.consume(n, p);
        Notify.bar(p, Notify.Tone.NEWS, "voyage.posts.fed", n * each, was.food() + n * each, PostRules.foodRoom(o));
        return true;
    }

    /** Whether "Hand in food" may take it from a bag by itself: plain food, nothing rare, and nothing that does more than feed. */
    public static boolean handsIn(ItemStack s) {
        var food = s.get(net.minecraft.core.component.DataComponents.FOOD);
        return Tribes.foodValue(s) > 0 && s.getRarity() == net.minecraft.world.item.Rarity.COMMON && (food == null || food.effects().isEmpty());
    }

    /** The first plain food in a player's own bag goes to the colony's soldiers. */
    public static boolean feed(ServerPlayer p, Outpost o) {
        for (ItemStack s : p.getInventory().items) if (handsIn(s)) return feed(p, o, s);
        return false;
    }

    // ---- a new day --------------------------------------------------------------------------------------------------

    /**
     * A dawn at a colony: its soldiers eat and mend, then those on the way are there or home. Nobody eats, or goes hungry, while the
     * whole town is away.
     *
     * @param rows rows of life its planet has
     * @param spice what the colony has in its store to buy food with
     * @return the spice that went
     */
    public static int dawn(MinecraftServer server, Outpost o, String colony, int rows, int spice, boolean online) {
        Post was = of(server, o);
        if (was.empty()) return 0;
        UUID town = o.town();
        long day = Garrisons.day(server, town);
        List<UUID> members = members(server, town);
        Roster here = was.here();
        int food = was.food(), hungry = was.hungry(), spent = 0;
        if (online && !here.isEmpty()) {
            PostRules.Meal meal = PostRules.meal(food, PostRules.foodRoom(o), rows, here.size(), spice);
            food = meal.food();
            spent = meal.spice();
            hungry = meal.fed() ? 0 : hungry + 1;
            here = hungry >= RosterRules.ILL_AFTER ? RosterRules.starved(here, RosterRules.STARVED_HOME, day + 1) : hungry > 0 ? here : here.each(s -> SquadRules.healed(s, day));
            if (hungry > 0) Notify.eventAll(server, members, "town", hungry >= RosterRules.ILL_AFTER ? "voyage.posts.ill" : "voyage.posts.hungry", colony);
            else if (spent > 0) Notify.chatAll(server, members, Notify.Tone.NOTE, "voyage.posts.spice", spent, colony);
        } else if (here.isEmpty()) hungry = 0;
        if (!was.coming().isEmpty()) Notify.chatAll(server, members, Notify.Tone.NEWS, "voyage.posts.arrived", was.coming().size(), colony);
        boolean home = !HeldTowns.is(server, town); // none go into a held town: they wait
        if (home && !was.leaving().isEmpty()) {
            Garrisons.change(server, town, r -> r.with(was.leaving().stacks()));
            Notify.chatAll(server, members, Notify.Tone.NEWS, "voyage.posts.home", was.leaving().size(), colony);
        }
        put(server, o, new Post(here.with(was.coming().stacks()), Roster.NONE, home ? Roster.NONE : was.leaving(), food, hungry));
        return spent;
    }

    private static List<UUID> members(MinecraftServer server, UUID town) {
        return TownSavedData.get(server).get(town).map(t -> RivalCities.members(server, t)).orElse(List.of());
    }

    /** A colony is no more: its soldiers, and those on the way there or back, are in their town's garrison again. */
    public static void colonyGone(MinecraftServer server, Outpost o) {
        Post was = of(server, o);
        putAway(o);
        FELL.get().remove(key(o));
        put(server, o, Post.NONE);
        if (!was.empty() && TownSavedData.get(server).get(o.town()).isPresent()) Garrisons.change(server, o.town(), r -> r.with(was.all().toList()));
    }

    /** A town is no more, and its soldiers with it. */
    static void forget(MinecraftServer server, UUID town) {
        Data d = Data.get(server);
        if (d.towns.remove(town) != null) d.setDirty();
        for (String k : List.copyOf(STANDING.get().keySet())) if (k.startsWith(town + "|")) putAway(k);
        FELL.get().keySet().removeIf(k -> k.startsWith(town + "|"));
    }

    // ---- those who stand there --------------------------------------------------------------------------------------

    private record Out(Squad as, CreatureEntity creature) {}

    private static final ServerScoped<Map<String, Map<UUID, Out>>> STANDING = ServerScoped.of(HashMap::new); // memory-only: made again after a restart
    /** The stack of each who fell in the fight a colony is in. */
    private static final ServerScoped<Map<String, List<UUID>>> FELL = ServerScoped.of(HashMap::new); // memory-only: a restart calls a colony's trouble off, and nobody is lost

    private static String key(Outpost o) {
        return o.town() + "|" + o.key();
    }

    private static void putAway(Outpost o) {
        putAway(key(o));
    }

    private static void putAway(String key) {
        Map<UUID, Out> here = STANDING.get().remove(key);
        if (here != null) here.values().forEach(x -> Armies.unmake(x.creature()));
    }

    /** The colony's soldiers in the world now. */
    public static List<CreatureEntity> standing(Outpost o) {
        return STANDING.get().getOrDefault(key(o), Map.of()).values().stream().map(Out::creature).filter(LivingEntity::isAlive).toList();
    }

    /** Whoever of them died since the last look fell in the fight that is on. One that went with its chunk didn't. */
    private static void count(String key, boolean fighting) {
        Map<UUID, Out> here = STANDING.get().getOrDefault(key, new HashMap<>());
        for (var e : List.copyOf(here.entrySet())) {
            CreatureEntity c = e.getValue().creature();
            if (c.isAlive()) continue;
            if (fighting && c.isDeadOrDying()) FELL.get().computeIfAbsent(key, k -> new ArrayList<>()).add(e.getValue().as().id());
            here.remove(e.getKey());
            if (!c.isDeadOrDying()) Armies.unmake(c);
            else Armies.forget(c);
        }
    }

    /**
     * Keeps as many standing by the Outpost block as can fight, once a second while the colony is loaded.
     *
     * @param level    the colony's planet, or null while it isn't loaded
     * @param fighting whether raiders or sick beasts are there: nobody takes the place of the fallen
     */
    public static void keep(@javax.annotation.Nullable ServerLevel level, MinecraftServer server, Outpost o, BlockPos core, boolean fighting) {
        Post post = of(server, o);
        String key = key(o);
        if (post.here().isEmpty() && !STANDING.get().containsKey(key)) return;
        if (level == null || !level.isPositionEntityTicking(core)) {
            putAway(key);
            return;
        }
        count(key, fighting);
        Map<UUID, Out> here = STANDING.get().computeIfAbsent(key, k -> new LinkedHashMap<>());
        long day = Garrisons.day(server, o.town());
        Map<UUID, Integer> want = new HashMap<>();
        for (Squad s : post.here().stacks()) want.put(s.id(), s.fit(day));
        for (UUID fell : FELL.get().getOrDefault(key, List.of())) want.merge(fell, -1, Integer::sum);
        for (var e : List.copyOf(here.entrySet())) {
            Squad as = e.getValue().as();
            CreatureEntity c = e.getValue().creature();
            if (post.here().stack(as.id()).filter(s -> Roster.alike(s, as)).isPresent() && want.merge(as.id(), -1, Integer::sum) >= 0) {
                Armies.hungry(c, post.hungry());
                if (c.getTarget() != null && !c.getTarget().isAlive()) c.setTarget(null);
                if (c.getTarget() == null && c.distanceToSqr(core.getCenter()) > (PostRules.STANDS + 5) * (PostRules.STANDS + 5) && c.getNavigation().isDone())
                    c.getNavigation().moveTo(core.getX() + 0.5, core.getY(), core.getZ() + 0.5, 1);
                continue;
            }
            here.remove(e.getKey());
            Armies.unmake(c);
        }
        Town t = TownSavedData.get(server).get(o.town()).orElse(null);
        if (t == null) return;
        int colour = Garrisons.colour(server, t);
        for (Squad s : post.here().stacks()) for (int i = want.getOrDefault(s.id(), 0); i > 0; i--) {
            Genome body = Garrisons.look(server, s).orElse(null);
            CreatureEntity c = body == null ? null : Armies.fighter(level, o.town(), s, body, colour).orElse(null);
            if (c == null) break;
            Armies.hungry(c, post.hungry());
            double turn = Math.PI * 2 * here.size() / PostRules.MOST;
            Armies.set(level, c, core.offset((int) Math.round(Math.cos(turn) * PostRules.STANDS), -1, (int) Math.round(Math.sin(turn) * PostRules.STANDS)));
            c.restrictTo(core, PostRules.LEASH);
            if (level.addFreshEntity(c)) here.put(c.getUUID(), new Out(s, c));
        }
    }

    /** They shoot at the nearest of these ships, each by its strength against a Turret's {@code hurt}. */
    public static void volley(ServerLevel level, Outpost o, List<? extends LivingEntity> ships, ToDoubleFunction<LivingEntity> hurt) {
        Map<LivingEntity, Double> hits = new HashMap<>();
        dev.primordia.neoforge.civ.vehicle.ColonyVehicles.volley(level, o, ships, hurt, hits);
        for (Out x : STANDING.get().getOrDefault(key(o), Map.of()).values()) {
            CreatureEntity c = x.creature();
            if (!c.isAlive()) continue;
            LivingEntity at = null;
            for (LivingEntity s : ships) if (s.isAlive() && c.distanceToSqr(s) <= PostRules.REACH * PostRules.REACH && (at == null || c.distanceToSqr(s) < c.distanceToSqr(at))) at = s;
            if (at == null) continue;
            c.getLookControl().setLookAt(at);
            hits.merge(at, hurt.applyAsDouble(at) * x.as().rank().strength() / PostRules.PER_TURRET, Double::sum);
            double y = c.getEyeY();
            for (int k = 1; k <= 8; k++)
                level.sendParticles(ParticleTypes.CRIT, c.getX() + (at.getX() - c.getX()) * k / 8, y + (at.getY() + 0.5 - y) * k / 8, c.getZ() + (at.getZ() - c.getZ()) * k / 8, 1, 0, 0, 0, 0);
            level.playSound(null, c.blockPosition(), SoundEvents.ARROW_SHOOT, SoundSource.NEUTRAL, 0.5f, 1.1f);
        }
        // One blow for all of them: a ship can't be hurt again within half a second.
        hits.forEach((s, n) -> s.hurt(level.damageSources().generic(), n.floatValue()));
    }

    /** A Fighter's burst at the nearest of them. */
    public static void burst(ServerLevel level, Outpost o, LivingEntity ship) {
        standing(o).stream().filter(c -> c.distanceToSqr(ship) <= PostRules.REACH * PostRules.REACH).min(java.util.Comparator.comparingDouble(ship::distanceToSqr)).ifPresent(c -> {
            c.hurt(level.damageSources().generic(), PostRules.BURST_HURTS);
            level.sendParticles(ParticleTypes.SMOKE, c.getX(), c.getY() + 0.5, c.getZ(), 6, 0.3, 0.3, 0.3, 0.01);
        });
    }

    // ---- after a fight ----------------------------------------------------------------------------------------------

    /** Trouble at a colony was called off: whoever fell is as well as before. */
    public static void calledOff(Outpost o) {
        FELL.get().remove(key(o));
    }

    /** Trouble somebody was there for is over: who fell is hurt or dead, by the chances of a fight at home. */
    public static void fought(MinecraftServer server, Outpost o, String colony, int foes) {
        count(key(o), true);
        settle(server, o, colony, foes, FELL.get().getOrDefault(key(o), List.of()), true);
    }

    /** The same where nobody came: who fell follows from how strong they were. */
    public static void unseen(MinecraftServer server, Outpost o, String colony, int foes) {
        long day = Garrisons.day(server, o.town());
        List<UUID> fit = new ArrayList<>();
        for (Squad s : of(server, o).here().stacks()) fit.addAll(Collections.nCopies(s.fit(day), s.id()));
        Collections.shuffle(fit, luck(server));
        settle(server, o, colony, foes, fit.subList(0, SquadRules.fallenUnseen(strength(server, o), foes, fit.size())), false);
    }

    private static Random luck(MinecraftServer server) {
        return new Random(server.overworld().getRandom().nextLong());
    }

    private static void settle(MinecraftServer server, Outpost o, String colony, int foes, List<UUID> fell, boolean seen) {
        Post post = of(server, o);
        long day = Garrisons.day(server, o.town());
        double strength = post.here().strength(day);
        List<Squad> stacks = post.here().stacks();
        List<Integer> down = stacks.stream().map(s -> Math.min(s.fit(day), (int) fell.stream().filter(s.id()::equals).count())).toList();
        List<Integer> dead = RosterRules.dead(down, stacks.stream().map(s -> s.rank().tier()).toList(), seen, luck(server));
        List<Squad> after = new ArrayList<>();
        for (int i = 0; i < stacks.size(); i++) {
            Squad s = stacks.get(i);
            double lesson = strength <= 0 ? 0 : SquadRules.lessonUnseen(s.rank().tier(), strength, foes) * SquadRules.strength(s, day) / strength;
            after.add(RosterRules.resting(SquadRules.after(SquadRules.learnt(s, lesson), down.get(i), dead.get(i), day, false), day));
        }
        FELL.get().remove(key(o));
        put(server, o, post.withHere(new Roster(after)));
        int all = down.stream().mapToInt(Integer::intValue).sum(), gone = dead.stream().mapToInt(Integer::intValue).sum();
        if (all > 0) Notify.chatAll(server, members(server, o.town()), Notify.Tone.NOTE, gone == 0 ? "voyage.posts.hurt" : "voyage.posts.lost", colony, all - gone, gone);
    }

    // ---- the screen -------------------------------------------------------------------------------------------------

    /** What the Soldiers tab shows. */
    public static CompoundTag screen(ServerPlayer p, Outpost o, int rows) {
        MinecraftServer server = p.server;
        long day = Garrisons.day(server, o.town());
        Post post = of(server, o);
        CompoundTag t = new CompoundTag();
        t.put("Here", rows(server, post.here(), day));
        t.put("Coming", rows(server, post.coming(), day));
        t.put("Garrison", rows(server, Garrisons.of(server, o.town()).roster(), day));
        TownSavedData.get(server).get(o.town()).ifPresent(x -> t.putInt("Colour", Garrisons.colour(server, x)));
        t.putInt("Leaving", post.leaving().size());
        t.putInt("Turrets", turrets(server, o));
        t.putInt("Food", post.food());
        t.putInt("Room", PostRules.foodRoom(o));
        t.putInt("Eats", PostRules.eats(post.here().size() + post.coming().size()));
        t.putInt("Grows", PostRules.grows(rows));
        t.putInt("Hungry", post.hungry());
        t.putBoolean("May", TownSavedData.get(server).get(o.town()).filter(x -> Roles.may(server, x, p.getUUID(), TownRoles.Act.WAR_BANNER)).isPresent());
        return t;
    }

    private static ListTag rows(MinecraftServer server, Roster r, long day) {
        ListTag l = new ListTag();
        for (Squad s : r.stacks()) {
            CompoundTag t = new CompoundTag();
            t.putUUID("Id", s.id());
            t.putString("Troop", s.troop().map(dev.primordia.core.civ.war.Troop::id).orElse(""));
            t.putInt("Tier", s.rank().tier());
            t.putInt("N", s.size());
            t.putInt("Hurt", s.size() - s.fit(day));
            Garrisons.look(server, s).flatMap(b -> dev.primordia.neoforge.data.GenomeCodecs.GENOME.encodeStart(net.minecraft.nbt.NbtOps.INSTANCE, b).result()).ifPresent(b -> t.put("Body", b));
            l.add(t);
        }
        return l;
    }

    // ---- for tests --------------------------------------------------------------------------------------------------

    /** This post read back as it would be after a restart. */
    public static Post forTestsReload(MinecraftServer server, Outpost o) {
        return Data.load(Data.get(server).save(new CompoundTag(), server.registryAccess()), server.registryAccess()).towns.getOrDefault(o.town(), Map.of()).getOrDefault(o.key(), Post.NONE);
    }

    public static void forTestsPut(MinecraftServer server, Outpost o, Roster here, int food) {
        put(server, o, new Post(here, Roster.NONE, Roster.NONE, food, 0));
    }
}
