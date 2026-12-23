package dev.primordia.neoforge.voyage;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.primordia.api.event.DeedEvent;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.TownRoles;
import dev.primordia.core.faction.Stance;
import dev.primordia.core.money.MoneyRules;
import dev.primordia.core.voyage.Empire;
import dev.primordia.core.voyage.EmpireDeeds;
import dev.primordia.core.voyage.Outpost;
import dev.primordia.core.voyage.Sanctuary;
import dev.primordia.core.voyage.TerraRules;
import dev.primordia.neoforge.civ.Roles;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.money.Money;
import dev.primordia.neoforge.save.SaveFormats;
import dev.primordia.neoforge.save.WorldCodecs;
import dev.primordia.neoforge.save.WorldStore;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.living.MobDespawnEvent;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Sanctuary planets ({@link Sanctuary}): one for each town, declared at its Outpost on a Living planet. Every creature
 * set down there from another world is counted until it dies, is lifted away or is befriended.
 *
 * <p>A creature a ship brings to a planet that isn't its own carries {@link #TAG} from then on, wherever it goes next.
 * It never despawns and keeps its chunk through a prune, and is written down on every planet, so those brought before
 * one was declared count too. A planet keeps only so many ({@link Sanctuary#ROOM}); past that a creature set down is
 * an ordinary wild one.
 */
public final class Sanctuaries {
    private Sanctuaries() {}

    /** On a creature brought to a world that isn't its own: the planet it came from first ("" for home). */
    public static final String TAG = "PrimordiaBrought";

    /**
     * A town's choice of planet.
     *
     * @param told the species the town has had news of there, so one lifted and set down again is no news
     */
    record Declared(String planet, long since, long visited, List<String> told) {}

    /**
     * @param open    each town's sanctuary
     * @param paid    the milestones each town has been paid for, for good: a new sanctuary pays none of them again
     * @param brought every brought creature living on each planet, by its id
     */
    record Book(Map<UUID, Declared> open, Map<UUID, Integer> paid, Map<String, Map<String, Sanctuary.Resident>> brought) {
        static final Book EMPTY = new Book(Map.of(), Map.of(), Map.of());

        Book with(UUID town, Declared d) { return new Book(WorldCodecs.with(open, town, d), paid, brought); }

        Book without(UUID town) { return new Book(WorldCodecs.without(open, town), paid, brought); }

        Book paid(UUID town, int tier) { return new Book(open, WorldCodecs.with(paid, town, tier), brought); }

        Map<String, Sanctuary.Resident> on(String planet) { return brought.getOrDefault(planet, Map.of()); }

        Book living(String planet, Map<String, Sanctuary.Resident> now) {
            return now == on(planet) ? this : new Book(open, paid, now.isEmpty() ? WorldCodecs.without(brought, planet) : WorldCodecs.with(brought, planet, now));
        }
    }

    /** World data {@code primordia_sanctuaries}. */
    public static final class Data extends WorldStore<Book> {
        public static final String NAME = "primordia_sanctuaries";

        private static final Codec<Sanctuary.Resident> RESIDENT = RecordCodecBuilder.create(i -> i.group(
                Codec.STRING.fieldOf("Species").forGetter(Sanctuary.Resident::species),
                WorldCodecs.field(Codec.STRING, "Name", "").forGetter(Sanctuary.Resident::name),
                WorldCodecs.field(Codec.STRING, "From", "").forGetter(Sanctuary.Resident::from)
        ).apply(i, Sanctuary.Resident::new));
        private static final Codec<Declared> DECLARED = RecordCodecBuilder.create(i -> i.group(
                Codec.STRING.fieldOf("Planet").forGetter(Declared::planet),
                WorldCodecs.field(Codec.LONG, "Since", 0L).forGetter(Declared::since),
                WorldCodecs.field(Codec.LONG, "Visited", 0L).forGetter(Declared::visited),
                WorldCodecs.field(WorldCodecs.list(Codec.STRING), "Told", List.of()).forGetter(Declared::told)
        ).apply(i, Declared::new));
        static final Codec<Book> CODEC = RecordCodecBuilder.create(i -> i.group(
                WorldCodecs.field(WorldCodecs.map(WorldCodecs.UUID_TEXT, DECLARED), "Open", Map.of()).forGetter(Book::open),
                WorldCodecs.field(WorldCodecs.map(WorldCodecs.UUID_TEXT, Codec.INT), "Paid", Map.of()).forGetter(Book::paid),
                WorldCodecs.field(WorldCodecs.map(Codec.STRING, WorldCodecs.map(Codec.STRING, RESIDENT)), "Brought", Map.of()).forGetter(Book::brought)
        ).apply(i, Book::new));

        public static final Kind<Book, Data> KIND = WorldStore.kind(NAME, SaveFormats.SANCTUARIES, CODEC, () -> Book.EMPTY, Data::new);
        public static final Factory<Data> FACTORY = KIND.factory();

        private Data(Book b) {
            super(KIND, b);
        }

        static Data get(MinecraftServer server) {
            return KIND.get(server);
        }
    }

    /** Ticks after a brought creature hits someone in which they may hit back, and the health a last one keeps. */
    private static final int FIGHT_BACK = 200;
    private static final float LEFT = 1;
    /** When a brought creature last hurt a player, by creature|player. */
    private static final ServerScoped<Map<String, Long>> hits = ServerScoped.of(HashMap::new); // memory-only: ten seconds long

    static void register() {
        NeoForge.EVENT_BUS.addListener((EntityJoinLevelEvent e) -> {
            if (e.getLevel() instanceof ServerLevel level && e.getEntity().getPersistentData().contains(TAG)) joined(level, e.getEntity());
        });
        NeoForge.EVENT_BUS.addListener((EntityLeaveLevelEvent e) -> {
            // Dead, lifted, stored or gone to another world; not one whose chunk only unloaded.
            Entity.RemovalReason why = e.getEntity().getRemovalReason();
            if (e.getLevel() instanceof ServerLevel level && why != null && (why.shouldDestroy() || why == Entity.RemovalReason.CHANGED_DIMENSION)
                    && e.getEntity().getPersistentData().contains(TAG)) left(level.getServer(), planet(level), e.getEntity().getStringUUID());
        });
        NeoForge.EVENT_BUS.addListener((MobDespawnEvent e) -> {
            if (e.getEntity().getPersistentData().contains(TAG)) e.setResult(MobDespawnEvent.Result.DENY);
        });
        NeoForge.EVENT_BUS.addListener((LivingIncomingDamageEvent e) -> {
            if (e.getEntity().getPersistentData().contains(TAG) && safe(e.getEntity(), e.getSource())) e.setCanceled(true);
        });
        NeoForge.EVENT_BUS.addListener((LivingDamageEvent.Pre e) -> {
            // A visitor defending themselves may beat back one of the last pair, not kill it.
            LivingEntity hurt = e.getEntity();
            if (!hurt.getPersistentData().contains(TAG) || !lastOfItsKind(hurt, e.getSource()) || e.getNewDamage() < hurt.getHealth() - LEFT) return;
            e.setNewDamage(Math.max(0, hurt.getHealth() - LEFT));
            if (hurt instanceof Mob m) m.setTarget(null);
            hits.get().keySet().removeIf(k -> k.startsWith(hurt.getStringUUID() + "|"));
        });
        NeoForge.EVENT_BUS.addListener((LivingDamageEvent.Post e) -> {
            if (!(e.getEntity() instanceof ServerPlayer p) || e.getSource().getEntity() == null || !e.getSource().getEntity().getPersistentData().contains(TAG)) return;
            long now = p.server.overworld().getGameTime();
            hits.get().values().removeIf(at -> now - at > FIGHT_BACK);
            hits.get().put(e.getSource().getEntity().getStringUUID() + "|" + p.getUUID(), now);
        });
        WorldClock.every(100, Sanctuaries::tick);
    }

    // ---- looking ----------------------------------------------------------------------------------------------

    private static String planet(ServerLevel level) {
        return Planets.entryAt(level).map(Map.Entry::getKey).orElse("");
    }

    public static Optional<Sanctuary> of(MinecraftServer server, UUID town) {
        Book b = Data.get(server).get();
        return Optional.ofNullable(b.open().get(town)).map(d -> new Sanctuary(d.planet(), d.since(), d.visited(), b.on(d.planet())));
    }

    /** The town that keeps a planet as its sanctuary. */
    public static Optional<UUID> keeper(MinecraftServer server, String planet) {
        for (var e : Data.get(server).get().open().entrySet()) if (e.getValue().planet().equals(planet)) return Optional.of(e.getKey());
        return Optional.empty();
    }

    /** Whether a planet is somebody's sanctuary: nothing falls sick there. */
    public static boolean is(MinecraftServer server, String planet) {
        return keeper(server, planet).isPresent();
    }

    private static List<UUID> members(MinecraftServer server, UUID town) {
        return TownSavedData.get(server).get(town).map(t -> RivalCities.members(server, t)).orElse(List.of());
    }

    // ---- creatures come and go --------------------------------------------------------------------------------

    /**
     * A creature is about to be let out of a ship: it is marked as brought if this world isn't its own, and the mark
     * goes when it is home again. Returns why it isn't kept, on a planet that has no more room.
     *
     * @param from   the planet it was lifted from ("" at home)
     * @param nativeHere whether its species lives here anyway
     */
    static Optional<Sanctuary.Full> mark(ServerLevel level, Entity e, String from, boolean nativeHere) {
        CompoundTag t = e.getPersistentData();
        String here = planet(level);
        String first = t.contains(TAG) ? t.getString(TAG) : from;
        if (here.isEmpty() || nativeHere || first.equals(here)) {
            t.remove(TAG);
            return Optional.empty();
        }
        Optional<Sanctuary.Full> full = owned(e) ? Optional.empty() : Sanctuary.full(Data.get(level.getServer()).get().on(here), Specimens.species(e));
        if (full.isPresent()) t.remove(TAG);
        else t.putString(TAG, first);
        return full;
    }

    /** Whether a planet has no room to keep one more like this. */
    static boolean full(ServerLevel level, Entity e) {
        String here = planet(level);
        return !here.isEmpty() && Sanctuary.full(Data.get(level.getServer()).get().on(here), Specimens.species(e)).isPresent();
    }

    /** Somebody's own creature is their companion, not one of the wild ones here. */
    private static boolean owned(Entity e) {
        return e instanceof CreatureEntity c && (c.isTame() || c.groupOwner().isPresent()) || e instanceof OwnableEntity o && o.getOwnerUUID() != null;
    }

    private static void joined(ServerLevel level, Entity e) {
        MinecraftServer server = level.getServer();
        String planet = planet(level), id = e.getStringUUID();
        if (planet.isEmpty() || owned(e)) return;
        String species = Specimens.species(e), name = e instanceof CreatureEntity c ? c.speciesName() : e.getType().getDescription().getString();
        Sanctuary.Resident r = new Sanctuary.Resident(species, name, e.getPersistentData().getString(TAG));
        if (r.equals(Data.get(server).get().on(planet).get(id))) return;
        Data.get(server).update(b -> b.living(planet, WorldCodecs.with(b.on(planet), id, r)));
        keeper(server, planet).ifPresent(town -> news(server, town));
    }

    /** Tells a town of each species it hasn't heard of there, counts the badge and pays the milestones. */
    private static void news(MinecraftServer server, UUID town) {
        Sanctuary s = of(server, town).orElseThrow();
        List<UUID> members = members(server, town);
        for (Sanctuary.Kind k : s.kinds()) {
            Declared d = Data.get(server).get().open().get(town);
            if (d.told().contains(k.species())) continue;
            Data.get(server).update(b -> b.with(town, new Declared(d.planet(), d.since(), d.visited(), WorldCodecs.plus(d.told(), k.species()))));
            Notify.newsAll(server, members, Notify.Tone.NEWS, "voyage.sanctuary.new", k.name(), Climates.name(s.planet()), s.counted());
        }
        for (UUID u : members)
            if (server.getPlayerList().getPlayer(u) instanceof ServerPlayer p)
                for (int n = Deeds.count(p, DeedEvent.SANCTUARY_SPECIES) + 1; n <= s.counted(); n++)
                    NeoForge.EVENT_BUS.post(new DeedEvent(p, DeedEvent.SANCTUARY_SPECIES, String.valueOf(n)));
        milestones(server, town, s);
    }

    private static void left(MinecraftServer server, String planet, String creature) {
        Data.get(server).update(b -> b.living(planet, WorldCodecs.without(b.on(planet), creature)));
    }

    /** Each milestone a town reaches pays once: the empires hear of it. The DNA is the badge's. */
    private static void milestones(MinecraftServer server, UUID town, Sanctuary s) {
        int tier = Sanctuary.tier(s.counted());
        for (int t = Data.get(server).get().paid().getOrDefault(town, 0) + 1; t <= tier; t++) {
            int reached = t; // written down first, so nothing that hears of it can pay it again
            Data.get(server).update(b -> b.paid(town, reached));
            Notify.newsAll(server, members(server, town), Notify.Tone.NEWS, "voyage.sanctuary.milestone", Climates.name(s.planet()), Sanctuary.MILESTONES.get(t - 1));
            EmpireHails.deed(server, town, EmpireDeeds.SANCTUARY);
        }
    }

    // ---- kept from harm ---------------------------------------------------------------------------------------

    /** Who is behind a blow or a beam: a player, or the owner of a creature. */
    @Nullable
    private static UUID hand(@Nullable Entity by) {
        return by instanceof Player p ? p.getUUID() : by instanceof OwnableEntity o ? o.getOwnerUUID() : null;
    }

    /**
     * Whether a brought creature takes no harm from this. Only the town that keeps the sanctuary may hurt what lives in
     * it, and nature may never take one of the last pair of a species.
     */
    private static boolean safe(LivingEntity e, DamageSource source) {
        if (!(e.level() instanceof ServerLevel level) || source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) return false;
        UUID town = keeper(level.getServer(), planet(level)).orElse(null);
        Sanctuary s = town == null ? null : of(level.getServer(), town).orElse(null);
        if (s == null || !s.living().containsKey(e.getStringUUID())) return false;
        UUID hand = hand(source.getEntity());
        return hand == null ? s.spared(e.getStringUUID()) : !members(level.getServer(), town).contains(hand) && !attacked(e, source.getEntity(), hand);
    }

    /** Whether a creature is after someone (or what they sent), or hurt them in the last ten seconds: they may hit back. */
    private static boolean attacked(LivingEntity by, Entity hitter, UUID hand) {
        LivingEntity after = by instanceof Mob m ? m.getTarget() : null;
        if (after != null && (after == hitter || after.getUUID().equals(hand))) return true;
        Long at = hits.get().get(by.getStringUUID() + "|" + hand);
        return at != null && by.level().getServer().overworld().getGameTime() - at <= FIGHT_BACK;
    }

    /** Whether this blow is an outsider's and the creature one of the last pair of a sanctuary. */
    private static boolean lastOfItsKind(LivingEntity e, DamageSource source) {
        UUID hand = hand(source.getEntity());
        if (hand == null || !(e.level() instanceof ServerLevel level) || source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) return false;
        UUID town = keeper(level.getServer(), planet(level)).orElse(null);
        return town != null && !members(level.getServer(), town).contains(hand) && of(level.getServer(), town).orElseThrow().spared(e.getStringUUID());
    }

    /** Whether the Lift beam may take a creature as far as sanctuaries go: from another town's, never. */
    static boolean mayLift(ServerPlayer p, Entity e) {
        if (!e.getPersistentData().contains(TAG) || !(e.level() instanceof ServerLevel level)) return true;
        UUID town = keeper(p.server, planet(level)).orElse(null);
        return town == null || members(p.server, town).contains(p.getUUID()) || !of(p.server, town).orElseThrow().living().containsKey(e.getStringUUID());
    }

    // ---- declaring and ending ---------------------------------------------------------------------------------

    static Optional<Sanctuary.Refusal> refusal(ServerPlayer p, Outpost o) {
        boolean lead = Outposts.town(p.server, o).map(t -> Roles.may(p.server, t, p.getUUID(), TownRoles.Act.BUILD)).orElse(false);
        return Sanctuary.refusal(lead, of(p.server, o.town()).isPresent(), keeper(p.server, o.planet()).filter(t -> !t.equals(o.town())).isPresent(),
                Climates.stage(p.server, o.planet()));
    }

    static String refusalKey(Sanctuary.Refusal r) {
        return "voyage.sanctuary.no." + r.name().toLowerCase(java.util.Locale.ROOT);
    }

    /** Makes a colony's planet its town's sanctuary, and counts what was brought there already. */
    static boolean declare(ServerPlayer p, Outpost o) {
        Optional<Sanctuary.Refusal> no = refusal(p, o);
        if (no.isPresent()) {
            Notify.bar(p, Notify.Tone.NOTE, refusalKey(no.get()));
            return false;
        }
        Data.get(p.server).update(b -> b.with(o.town(), new Declared(o.planet(), WorldClock.day(p.server), WorldClock.day(p.server), List.of())));
        Notify.chatAll(p.server, members(p.server, o.town()), Notify.Tone.NEWS, "voyage.sanctuary.declared", p.getName().getString(), Climates.name(o.planet()));
        news(p.server, o.town());
        return true;
    }

    /** A town gives its sanctuary up, by its own choice at the Outpost block. The creatures stay where they are. */
    static boolean end(ServerPlayer p, Outpost o) {
        Town t = Outposts.town(p.server, o).orElse(null);
        if (t == null || of(p.server, t.id()).filter(s -> s.planet().equals(o.planet())).isEmpty()) return false;
        if (!Roles.may(p.server, t, p.getUUID(), TownRoles.Act.BUILD)) {
            Notify.bar(p, Notify.Tone.NOTE, refusalKey(Sanctuary.Refusal.NOT_LEAD));
            return false;
        }
        end(p.server, t.id());
        return true;
    }

    private static void end(MinecraftServer server, UUID town) {
        Sanctuary s = of(server, town).orElseThrow();
        Data.get(server).update(b -> b.without(town));
        Notify.chatAll(server, members(server, town), Notify.Tone.NOTE, "voyage.sanctuary.ended", Climates.name(s.planet()));
    }

    // ---- the clock --------------------------------------------------------------------------------------------

    static void tick(MinecraftServer server) {
        long today = WorldClock.day(server);
        // One that was befriended is a companion now.
        for (var e : Data.get(server).get().brought().entrySet()) {
            ServerLevel level = Planets.get(e.getKey()).map(p -> Outposts.level(server, p.dimension())).orElse(null);
            if (level != null) for (String id : e.getValue().keySet()) {
                Entity there = level.getEntity(UUID.fromString(id));
                if (there != null && owned(there)) left(server, e.getKey(), id);
            }
        }
        for (var e : Data.get(server).get().open().entrySet()) {
            UUID town = e.getKey();
            Declared d = e.getValue();
            if (Voyage.Data.get(server).outposts(town).values().stream().noneMatch(o -> o.planet().equals(d.planet()))) {
                end(server, town); // its last colony there is gone
                continue;
            }
            if (today > d.visited() && Climates.anyOnline(server, members(server, town))) {
                Data.get(server).update(b -> b.with(town, new Declared(d.planet(), d.since(), today, d.told())));
                visitors(server, town, of(server, town).orElseThrow());
            }
        }
    }

    /** The empires that would come to look today: Scholars and Wardens the town has met and isn't at war with. */
    static List<Empire> curious(MinecraftServer server, UUID town) {
        return EmpireRealms.realms(server).keySet().stream().filter(id -> EmpireRealms.Data.get(server).contact(town, id).isPresent()
                        && Empires.relation(server, town, id).stance() != Stance.WAR)
                .flatMap(id -> Empires.get(id).stream()).filter(e -> Sanctuary.CURIOUS.contains(e.trait())).toList();
    }

    /** A day's visitors look round and pay the town's fund. None come while the planet has slipped from Living. */
    private static void visitors(MinecraftServer server, UUID town, Sanctuary s) {
        if (Climates.stage(server, s.planet()) != TerraRules.Stage.LIVING) return;
        List<Empire> who = curious(server, town).stream().limit(Sanctuary.VISITORS).toList();
        int paid = Sanctuary.takings(s.counted(), who.size());
        if (paid == 0) return;
        Money.earnFund(server, town, paid, MoneyRules.SANCTUARY);
        Notify.chatAll(server, members(server, town), Notify.Tone.NEWS, "voyage.sanctuary.visitors",
                String.join(", ", who.stream().map(Empire::name).toList()), Climates.name(s.planet()), Money.text(paid));
    }

    // ---- the Outpost block's screen ---------------------------------------------------------------------------

    /** The sanctuary tab, on a Living planet or on the town's own sanctuary; empty elsewhere. */
    static Optional<CompoundTag> screen(ServerPlayer p, Outpost o) {
        Sanctuary here = of(p.server, o.town()).filter(s -> s.planet().equals(o.planet())).orElse(null);
        if (here == null && Climates.stage(p.server, o.planet()) != TerraRules.Stage.LIVING) return Optional.empty();
        CompoundTag t = new CompoundTag();
        t.putBoolean("Here", here != null);
        t.putBoolean("Lead", Outposts.town(p.server, o).map(x -> Roles.may(p.server, x, p.getUUID(), TownRoles.Act.BUILD)).orElse(false));
        if (here == null) {
            refusal(p, o).ifPresent(r -> t.putString("No", r.name().toLowerCase(java.util.Locale.ROOT)));
            of(p.server, o.town()).ifPresent(s -> t.putString("At", Climates.name(s.planet())));
            return Optional.of(t);
        }
        ListTag kinds = new ListTag();
        for (Sanctuary.Kind k : here.kinds()) {
            CompoundTag e = new CompoundTag();
            e.putString("Name", k.name());
            e.putString("From", k.from().isEmpty() ? "" : Climates.name(k.from()));
            e.putInt("N", k.count());
            e.putInt("Of", here.from(k.from()));
            kinds.add(e);
        }
        t.put("Kinds", kinds);
        t.putInt("Counted", here.counted());
        t.putInt("Pays", Climates.stage(p.server, o.planet()) == TerraRules.Stage.LIVING
                ? Sanctuary.takings(here.counted(), curious(p.server, o.town()).size()) : 0);
        return Optional.of(t);
    }

    // ---- for tests --------------------------------------------------------------------------------------------

    /** Visitors come now, as at a dawn. */
    public static void forTestsDawn(MinecraftServer server, UUID town) {
        of(server, town).ifPresent(s -> visitors(server, town, s));
    }

    /** A player of the town speaks to an empire for the first time. */
    public static void forTestsMeet(ServerPlayer p, UUID town, String empire) {
        EmpireHails.meet(p, town, empire, Empires.get(empire).orElseThrow(), EmpireDeeds.VISIT);
    }

    public static int forTestsTold(MinecraftServer server, UUID town) {
        return Data.get(server).get().open().get(town).told().size();
    }

    public static void forTestsTick(MinecraftServer server) {
        tick(server);
    }

    public static void forTestsForget(MinecraftServer server, UUID town) {
        Data.get(server).update(b -> new Book(WorldCodecs.without(b.open(), town), WorldCodecs.without(b.paid(), town), b.brought()));
    }
}
