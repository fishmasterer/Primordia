package dev.primordia.neoforge.civ.war;

import dev.primordia.core.civ.Town;
import dev.primordia.core.skill.Boon;
import dev.primordia.core.civ.hero.HeroRules;
import dev.primordia.core.civ.war.CaptiveRules;
import dev.primordia.core.civ.war.SquadTuning;
import dev.primordia.core.civ.war.Captives;
import dev.primordia.core.civ.war.Fare;
import dev.primordia.core.civ.war.Party;
import dev.primordia.core.civ.war.PartyDraft;
import dev.primordia.core.civ.war.Party.State;
import dev.primordia.core.civ.war.PartyRules;
import dev.primordia.core.civ.war.PartyWits;
import dev.primordia.core.civ.war.Roster;
import dev.primordia.core.civ.war.RosterRules;
import dev.primordia.core.civ.war.Squad;
import dev.primordia.core.civ.war.SquadRules;
import dev.primordia.core.companion.CompanionRules;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.ownership.Owner;
import dev.primordia.core.skill.Skill;
import dev.primordia.core.skill.SkillRules;
import dev.primordia.core.work.Job;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.civ.hero.Captains;
import dev.primordia.neoforge.civ.hero.Heroes;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.entity.Unstick;
import dev.primordia.neoforge.nest.Raids;
import dev.primordia.neoforge.save.SaveFormats;
import dev.primordia.neoforge.save.Versioned;
import dev.primordia.core.companion.CombatRules;
import dev.primordia.core.tribe.TribeCombatRules;
import dev.primordia.neoforge.skill.PartySkills;
import dev.primordia.neoforge.tribe.TribeSavedData;
import dev.primordia.neoforge.tribe.Tribes;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Troops that are out with a player (docs/squads.md, "On the march"). A {@link Party} is a list of numbers, kept in the army's
 * file. While somebody is near, a banner bearer walks in the world for it with one of each of its stacks behind it, up to
 * {@value #COLUMN}; a battle makes its fighters with {@link #fighter} and writes down what becomes of them as it happens. None of
 * these creatures is ever saved.
 */
public final class Armies {
    private Armies() {}

    // ---- what is saved ----------------------------------------------------------------------------------------------

    public static final class Data extends SavedData {
        public static final String NAME = "primordia_armies";
        public static final Factory<Data> FACTORY = new Factory<>(Data::new, Data::load, null);
        private final Map<UUID, Party> parties = new LinkedHashMap<>();
        /** The parties and those who marched as a world from before 0.41 kept them, until {@link OldSquads} has read them. */
        ListTag oldParties = new ListTag(), oldBodies = new ListTag();

        public static Data get(MinecraftServer server) {
            return server.overworld().getDataStorage().computeIfAbsent(FACTORY, NAME);
        }

        /** Keeps a party as it is now; one with no troops is no party. */
        void put(Party p) {
            Party was = p.roster().isEmpty() ? parties.remove(p.id()) : parties.put(p.id(), p);
            if (!p.equals(was)) setDirty();
        }

        @Override
        public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
            ListTag l = new ListTag();
            for (Party p : parties.values()) l.add(write(p));
            tag.put("Parties", l);
            if (!oldParties.isEmpty()) tag.put("OldParties", oldParties);
            if (!oldBodies.isEmpty()) tag.put("OldBodies", oldBodies);
            return Versioned.stamp(tag, SaveFormats.ARMIES);
        }

        static Data load(CompoundTag saved, HolderLookup.Provider registries) {
            CompoundTag tag = Versioned.upgrade(saved, SaveFormats.ARMIES);
            Data d = new Data();
            for (Tag x : tag.getList("Parties", Tag.TAG_COMPOUND)) read((CompoundTag) x).ifPresent(p -> d.parties.put(p.id(), p));
            d.oldParties = tag.getList("OldParties", Tag.TAG_COMPOUND);
            d.oldBodies = tag.getList("OldBodies", Tag.TAG_COMPOUND);
            return d;
        }
    }

    public static CompoundTag write(Party p) {
        CompoundTag t = new CompoundTag();
        t.putUUID("Id", p.id());
        t.putUUID("Town", p.town());
        t.putString("LedBy", p.leader().kind().name());
        t.putUUID("Leader", p.leader().id());
        t.put("Stacks", SquadNbt.writeAll(p.roster().stacks()));
        t.putString("State", p.state().name());
        t.putString("Dim", p.dim());
        t.putDouble("X", p.x());
        t.putDouble("Z", p.z());
        t.putInt("Food", p.food());
        t.putInt("Hungry", p.hungry());
        SquadNbt.writeSpirit(t, p.spirit());
        SquadNbt.writeCaptives(t, p.captives());
        return t;
    }

    /** A party as it was saved. One whose town is torn out is none, for there is nobody to pay it. */
    public static Optional<Party> read(CompoundTag t) {
        if (!t.hasUUID("Id") || !t.hasUUID("Town")) return Optional.empty();
        boolean led = t.hasUUID("Leader");
        return Optional.of(new Party(t.getUUID("Id"), t.getUUID("Town"),
                new Party.Leader(t.getString("LedBy").equals(Party.Leader.Kind.COMPANION.name()) ? Party.Leader.Kind.COMPANION : Party.Leader.Kind.PLAYER, led ? t.getUUID("Leader") : new UUID(0, 0)),
                Garrisons.roster(t, "Stacks", t.getUUID("Town")), led ? State.byId(t.getString("State")) : State.HOME, t.getString("Dim"), t.getDouble("X"), t.getDouble("Z"),
                t.getInt("Food"), t.getInt("Hungry"), t.getDouble("Spirit"), SquadNbt.readCaptives(t)));
    }

    // ---- looking it up ----------------------------------------------------------------------------------------------

    /** Since when each party has been without its leader, in game time. */
    private static final ServerScoped<Map<UUID, Long>> ALONE = ServerScoped.of(HashMap::new); // memory-only: a leader gets the whole wait again after a restart
    private static final ServerScoped<Map<UUID, Bearer>> BEARERS = ServerScoped.of(HashMap::new); // memory-only: put back from the party's place

    public static List<Party> all(MinecraftServer server) {
        return List.copyOf(Data.get(server).parties.values());
    }

    public static Optional<Party> get(MinecraftServer server, UUID army) {
        return Optional.ofNullable(Data.get(server).parties.get(army));
    }

    /** The party a player leads, but for one they have sent home. */
    public static Optional<Party> of(ServerPlayer p) {
        return Data.get(p.server).parties.values().stream()
                .filter(x -> x.state() != State.HOME && x.leader().equals(Party.Leader.player(p.getUUID()))).findFirst();
    }

    /** The army a player leads, if it is near enough to fight with them. */
    public static Optional<Party> with(ServerPlayer p) {
        return of(p).filter(x -> x.dim().equals(dim(p.level())) && PartyRules.with(x, p.getX(), p.getZ()) && !dev.primordia.neoforge.civ.field.Fields.fights(x.id()));
    }

    /** Whether a party is within so many blocks of a place. */
    static boolean within(Party a, String dim, double x, double z, double range) {
        return a.dim().equals(dim) && Math.hypot(a.x() - x, a.z() - z) <= range;
    }

    /** The most troops a party may have before some leave it. */
    public static int most(MinecraftServer server, UUID town) {
        return RosterRules.party(TownSavedData.get(server).get(town).map(Town::level).orElse(1), marshal(server, town));
    }

    /** The same for a player's own, with the heroes beside them. */
    public static int most(ServerPlayer p, UUID town) {
        return HeroRules.troops(most(p.server, town), PartySkills.gift(p, Boon.TROOPS));
    }

    private static int most(MinecraftServer server, Party p) {
        return HeroRules.troops(most(server, p.town()), PartySkills.gift(server, p, Boon.TROOPS));
    }

    /** The player a party belongs to, if they are on: the one who leads it, or whose hero does. */
    @Nullable
    public static ServerPlayer player(MinecraftServer server, Party p) {
        return p.leader().kind() == Party.Leader.Kind.PLAYER ? server.getPlayerList().getPlayer(p.leader().id()) : Captains.player(server, p);
    }

    /** A party that sets out by itself, with a hero at its head. */
    public static void start(MinecraftServer server, Party p) {
        Data.get(server).put(p);
    }

    /** A party that is out has these troops and this much to eat from now on. With nobody left in it it is none. */
    static void set(MinecraftServer server, Party p, Roster roster, int food) {
        Data.get(server).put(p.with(roster).withFood(food, p.hungry()));
        if (roster.isEmpty()) putAway(p.id());
    }

    static boolean marshal(MinecraftServer server, UUID town) {
        return dev.primordia.neoforge.civ.Roles.Data.get(server).offices(town).containsKey(dev.primordia.core.civ.TownRoles.Office.MARSHAL);
    }

    /** What makes up a party's morale. */
    public static List<RosterRules.Reason> morale(MinecraftServer server, Party p) {
        return RosterRules.reasons(p.roster(), most(server, p), p.hungry(), p.spirit(), (int) PartySkills.gift(server, p, Boon.MORALE), PartyGoods.fare(server, p).size());
    }

    // ---- setting out and coming home --------------------------------------------------------------------------------

    /** Why a player can't move troops between their party and their town's garrison now, a key under {@code civ.army}, or nothing if they can. */
    static Optional<String> apart(ServerPlayer p, Town t) {
        BlockPos hall = hall(t);
        if (!t.hall().dim().equals(dim(p.level())) || Math.hypot(p.getX() - hall.getX(), p.getZ() - hall.getZ()) > PartyRules.GATE) return Optional.of("not_home");
        Optional<Party> army = of(p);
        if (army.isPresent() && !army.get().town().equals(t.id())) return Optional.of("not_home");
        if (army.isPresent() && (!army.get().dim().equals(t.hall().dim()) || army.get().from(hall.getX(), hall.getZ()) > PartyRules.GATE)) return Optional.of("army_not_home");
        return Optional.empty();
    }

    /** A player's party is made of these from now on, {@code more} of whom have just been hired. Those bring food for their first days. */
    static void join(ServerPlayer p, Town t, Roster roster, int more) {
        put(p, t, roster, of(p).map(Party::captives).orElse(Captives.NONE), false);
        of(p).ifPresent(x -> Data.get(p.server).put(x.withFood(x.food() + (eats(p.server, x) - RosterRules.eats(x.mouths() - more, RosterRules.free(x.roster().size() - more, before(p.server, x)))) * RosterRules.PACK_DAYS, x.hungry())));
    }

    /** A player's party is made of these from now on, with these captives. It packs food for its first days from the town's store, if it stands by it. */
    static void put(ServerPlayer p, Town t, Roster roster, Captives captives, boolean home) {
        MinecraftServer server = p.server;
        Party now = of(p).orElseGet(() -> new Party(UUID.randomUUID(), t.id(), Party.Leader.player(p.getUUID()), Roster.NONE, State.MARCH, dim(p.level()), p.getX(), p.getZ(), 0, 0, 0, Captives.NONE)).with(roster).with(captives);
        int pack = eats(server, now) * RosterRules.PACK_DAYS;
        if (home) {
            if (roster.isEmpty()) Tribes.storeFood(server, t.id(), now.food());
            else if (now.food() < pack) now = now.withFood(now.food() + Tribes.takeFood(server, t.id(), pack - now.food()), now.hungry());
        }
        Data.get(server).put(now);
        if (roster.isEmpty()) putAway(now.id());
    }

    /** Sends an army home. It walks there, and its troops join the garrison when it arrives. */
    public static void sendHome(MinecraftServer server, Party army) {
        Party home = army.with(State.HOME);
        Data.get(server).put(home);
        arriveIfNear(server, home, PartyRules.GATE);
    }

    private static boolean arriveIfNear(MinecraftServer server, Party p, int near) {
        Optional<Town> t = TownSavedData.get(server).get(p.town());
        if (t.isEmpty() || !p.dim().equals(t.get().hall().dim()) || p.from(t.get().hall().x(), t.get().hall().z()) > near) return false;
        Data d = Data.get(server);
        d.parties.remove(p.id());
        d.setDirty();
        putAway(p.id());
        long day = Garrisons.day(server, p.town());
        Garrisons.change(server, p.town(), r -> RosterRules.beds(r.with(p.roster().stacks().stream().map(s -> RosterRules.resting(s, day)).toList()), day, new java.util.Random(server.overworld().getRandom().nextLong())));
        Garrisons.jail(server, p.town(), j -> j.with(p.captives()));
        Tribes.storeFood(server, p.town(), p.food());
        Captains.home(server, p);
        Notify.eventAll(server, RivalCities.members(server, t.get()), "town", "civ.army.home", t.get().name(), p.roster().size());
        return true;
    }

    /** What a party eats at dawn, with what its best at Providing spares. */
    /** How many of a town's troops who are out are fed before a party is: its other parties take their turn by id. */
    public static int before(MinecraftServer server, Party p) {
        return all(server).stream().filter(x -> x.town().equals(p.town()) && x.id().compareTo(p.id()) < 0).mapToInt(x -> x.roster().size()).sum();
    }

    /** How many of a town's troops are out. */
    public static int out(MinecraftServer server, UUID town) {
        return all(server).stream().filter(x -> x.town().equals(town)).mapToInt(x -> x.roster().size()).sum();
    }

    /** What a party eats a day by itself: its town's free guard is counted among those who are out first. */
    public static int eats(MinecraftServer server, Party p) {
        return RosterRules.eats(p.mouths(), RosterRules.free(p.roster().size(), before(server, p)));
    }

    /** The whole days so much food lasts a party. */
    public static int days(MinecraftServer server, Party p, int food) {
        return RosterRules.days(food, p.mouths(), RosterRules.free(p.roster().size(), before(server, p)));
    }

    private static int needs(MinecraftServer server, Party p) {
        double less = SquadTuning.now().townWages() > 0 ? 0 : PartySkills.gift(server, p, Boon.WAGES); // where nobody is paid, who keeps them for less feeds them for less
        return (int) Math.ceil(eats(server, p) * (1 - less) / (1 + SkillRules.food(PartySkills.best(server, p, Skill.PROVIDING)) + PartySkills.gift(server, p, Boon.FOOD)));
    }

    /** Dawn of a town's online day for those of its troops who are out: they are paid, eat, mend, and some leave a party that is hungry or too big. */
    static void dawn(MinecraftServer server, Town t, java.util.function.BiFunction<Party, Squad, Squad> pay) {
        long day = Garrisons.day(server, t.id());
        for (Party out : all(server)) {
            if (!out.town().equals(t.id())) continue;
            int needs = needs(server, out), lesson = Fare.lesson(PartyGoods.fare(server, out).size(), out.roster().size(), !Captains.athome(out, t));
            Party p = PartyGoods.fed(server, out, needs);
            int eats = needs, hungry = p.food() >= eats ? 0 : p.hungry() + 1, before = p.roster().size();
            int most = most(server, p);
            java.util.Random luck = new java.util.Random(server.overworld().getRandom().nextLong());
            Heroes.partyDawn(server, p, before - p.roster().fit(day));
            PartySkills.partyDawn(server, p, before - p.roster().fit(day), hungry > 0 ? 0 : lesson);
            Roster r = hungry >= RosterRules.ILL_AFTER ? RosterRules.starved(p.roster(), RosterRules.STARVED, RosterRules.ROAD) : hungry > 0 ? p.roster()
                    : RosterRules.mended(p.roster(), day, RosterRules.mends(healer(server, p), PartySkills.gift(server, p, Boon.MEND)), luck);
            // A captain's troops sleep at home as the garrison does.
            if (p.leader().kind() == Party.Leader.Kind.COMPANION && Captains.athome(p, t)) r = r.each(s -> s.withHurt(List.of()));
            double drill = PartySkills.gift(server, p, Boon.DRILL);
            Roster paid = r.each(s -> SquadRules.learnt(pay.apply(p, s), hungry > 0 ? 0 : drill * s.fit(day)));
            double spirit = RosterRules.dawn(p.spirit(), RosterRules.unpaid(p.roster()), RosterRules.unpaid(paid));
            int morale = RosterRules.stays(morale(server, p.with(paid).withFood(p.food(), hungry).withSpirit(spirit)));
            Roster stay = RosterRules.disheartened(paid, morale, luck), now = RosterRules.gone(stay, RosterRules.crowded(stay.size(), most));
            int left = before - now.size();
            ServerPlayer leader = player(server, p);
            Captives captives = Captured.dawn(server, p.captives(), CaptiveRules.party(now.size()), PartySkills.gift(server, p, Boon.WILLING), leader == null ? List.of() : List.of(leader.getUUID()));
            Data.get(server).put(p.with(now).with(captives).withFood(p.food() - eats, hungry).withSpirit(spirit));
            if (leader == null) continue;
            if (left > 0) Notify.event(leader, "town", stay.size() < before ? "civ.army.disheartened" : "civ.army.crowded", left);
            else if (hungry > 0) Notify.event(leader, "town", hungry >= RosterRules.ILL_AFTER ? "civ.army.hungry" : "civ.army.hungry_slow");
        }
    }

    /** Stands one on the ground at a spot, or beside it where there is room. */
    public static void set(ServerLevel level, CreatureEntity c, BlockPos at) {
        c.moveTo(at.getX() + 0.5, at.getY() + 1, at.getZ() + 0.5, level.getRandom().nextFloat() * 360, 0);
        BlockPos to = Unstick.landing(level, c, at, 1, false, Integer.MAX_VALUE);
        if (to != null) c.moveTo(to.getX() + 0.5, to.getY(), to.getZ() + 0.5, c.getYRot(), 0);
        c.setDeltaMovement(Vec3.ZERO);
        c.fallDistance = 0;
    }

    /** A town is no more: its armies are none, and nobody is left to come home. */
    static void forgetTown(MinecraftServer server, UUID town) {
        Data d = Data.get(server);
        for (Party p : all(server)) if (p.town().equals(town)) {
            d.parties.remove(p.id());
            d.setDirty();
            putAway(p.id());
        }
    }

    // ---- orders -----------------------------------------------------------------------------------------------------

    /**
     * An order to a player's whole army, wherever they are: {@link State#MARCH} after them, {@link State#CAMP} where it is, or
     * {@link State#HOME}. False if they have none.
     */
    public static boolean order(ServerPlayer p, State to) {
        Optional<Party> army = of(p);
        if (army.isEmpty()) return false;
        if (dev.primordia.neoforge.civ.field.Fields.fights(army.get().id())) return false;
        if (to == State.HOME) sendHome(p.server, army.get());
        else Data.get(p.server).put(army.get().with(to));
        Notify.bar(p, Notify.Tone.NEWS, "civ.army.order." + to.name().toLowerCase(java.util.Locale.ROOT), number(p.server, army.get()));
        return true;
    }

    /** How many of a party can fight: what its flag shows. */
    public static int number(MinecraftServer server, Party p) {
        return p.roster().fit(Garrisons.day(server, p.town()));
    }

    // ---- while it is out --------------------------------------------------------------------------------------------

    public static void register() {
        WorldClock.every(PartyRules.STEP, Armies::tick);
        MarchTalk.register();
        WorldClock.every(10, server -> List.copyOf(BEARERS.get().values()).forEach(Bearer::walk));
        // Anyone of a player's own column opens the Party screen, as talking to one's troops does.
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.EntityInteract e) -> {
            if (!(e.getEntity() instanceof ServerPlayer p) || e.getHand() != net.minecraft.world.InteractionHand.MAIN_HAND || !(e.getTarget() instanceof CreatureEntity c)
                    || !madeHere(c)) return;
            Party party = walksFor(c).flatMap(id -> get(p.server, id)).orElse(null);
            if (party == null) return;
            if (player(p.server, party) != p) {
                if (!dev.primordia.neoforge.civ.field.RideIn.talk(p, party, c)) return; // a friend's, whose battle they may ride into
                e.setCanceled(true);
                e.setCancellationResult(net.minecraft.world.InteractionResult.SUCCESS);
                return;
            }
            if (party.leader().kind() == Party.Leader.Kind.COMPANION) Heroes.talk(p, party.leader().id());
            else if (!MarchTalk.open(p, party, c)) PartyOrders.open(p); // they have something to ask first
            e.setCanceled(true);
            e.setCancellationResult(net.minecraft.world.InteractionResult.SUCCESS);
        });
        NeoForge.EVENT_BUS.addListener((EntityJoinLevelEvent e) -> {
            if (e.getLevel().isClientSide() || !(e.getEntity() instanceof CreatureEntity c)) return;
            if (madeHere(c) && !MADE.get().contains(c.getUUID())) e.setCanceled(true); // a stray that was saved after all
        });
    }

    static void tick(MinecraftServer server) {
        BURDENED.get().keySet().removeIf(id -> get(server, id).isEmpty());
        for (Party p : all(server)) step(server, p);
    }

    private static void step(MinecraftServer server, Party p) {
        Data d = Data.get(server);
        Optional<Town> t = TownSavedData.get(server).get(p.town());
        if (t.isEmpty()) return; // whoever ends a town says so (forgetTown)
        Party now = p;
        ServerPlayer leader = player(server, p);
        if (now.state() != State.HOME && now.leader().kind() == Party.Leader.Kind.PLAYER) {
            long time = server.overworld().getGameTime();
            if (leader != null) {
                ALONE.get().remove(p.id());
                if (RivalCities.townOf(server, leader.getUUID()).filter(x -> x.id().equals(p.town())).isEmpty()) now = now.with(State.HOME);
            } else if (time - ALONE.get().computeIfAbsent(p.id(), k -> time) > PartyRules.PATIENCE) {
                now = now.with(State.HOME);
                ALONE.get().remove(p.id());
            }
        }
        burden(now, leader);
        boolean captain = now.leader().kind() == Party.Leader.Kind.COMPANION;
        if (captain && now.state() != State.HOME) now = Captains.step(server, now, t.get());
        Bearer b = BEARERS.get().get(p.id());
        if (b != null && !b.creature.isRemoved()) now = now.at(b.creature.getX(), b.creature.getZ());
        else {
            Vec3 to = heads(server, now, t.get(), leader);
            if (to != null) now = PartyRules.step(now, pace(server, now), to.x, to.z, now.state() == State.HOME ? 0 : PartyRules.CLOSE, !captain || now.state() == State.HOME || Captains.hurries(server, now));
        }
        d.put(now);
        if (now.state() == State.HOME && arriveIfNear(server, now, PartyRules.ARRIVED)) return;
        show(server, now, leader);
        if (!captain || now.state() == State.HOME) return;
        Captains.walked(server, now, now.from(p.x(), p.z()));
        Captains.meets(server, now, t.get());
    }

    /** How fast a party goes, a plain troop's walk being 1, with what the heroes with it add. */
    public static double pace(MinecraftServer server, Party p) {
        return PartyRules.pace(p.roster().stacks()) * (1 + PartySkills.gift(server, p, Boon.PACE)) * burdened(p) * RosterRules.pace(p.hungry());
    }

    /** What is left of a party's pace with the goods it carries, by party. */
    private static final ServerScoped<Map<UUID, Double>> BURDENED = ServerScoped.of(HashMap::new); // memory-only: worked out at every step

    /** The same as it was worked out last. */
    private static double burdened(Party p) {
        return BURDENED.get().getOrDefault(p.id(), 1.0);
    }

    /** Works out anew how much a player's party is slowed. */
    private static void burden(Party p, @Nullable ServerPlayer leader) {
        if (leader != null && p.leader().kind() == Party.Leader.Kind.PLAYER) BURDENED.get().put(p.id(), PartyGoods.pace(leader, p));
        else BURDENED.get().remove(p.id());
    }

    /** The next place on a long way, along a road where that serves. */
    @Nullable
    private static Vec3 byRoad(MinecraftServer server, Party p, @Nullable Vec3 to) {
        if (to == null || p.from(to.x, to.z) <= dev.primordia.neoforge.civ.road.Grounds.AHEAD) return to;
        double[] on = dev.primordia.neoforge.civ.road.Grounds.next(server, p.x(), p.z(), to.x, to.z, dev.primordia.neoforge.civ.road.Grounds.AHEAD);
        return on[0] == to.x && on[1] == to.z ? to : new Vec3(on[0], 0, on[1]);
    }

    /** Where a party is going, or null while it stays: one in another dimension than its leader waits, and so does one whose leader is in a battle. */
    @Nullable
    private static Vec3 heads(MinecraftServer server, Party p, Town t, @Nullable ServerPlayer leader) {
        if (p.state() == State.MARCH && p.leader().kind() == Party.Leader.Kind.COMPANION) return byRoad(server, p, Captains.heads(server, p, t));
        return switch (p.state()) {
            case CAMP -> null;
            case HOME -> byRoad(server, p, new Vec3(t.hall().x(), 0, t.hall().z()));
            case MARCH -> leader == null || dev.primordia.neoforge.civ.field.Fields.fights(p.id()) || dev.primordia.neoforge.civ.field.Fields.phase(leader).isPresent() || dev.primordia.neoforge.civ.field.Meetings.fightsHere(leader.getUUID()) || !leader.isAlive() || leader.isSpectator() || !p.dim().equals(dim(leader.level())) ? null : leader.position();
        };
    }

    // ---- the banner bearer ------------------------------------------------------------------------------------------

    /** It stands in the world while a player is this near, and until the second. */
    static final int SHOW = 56, HIDE = 80;
    /** The most who walk behind it, one for each stack. */
    static final int COLUMN = 8;
    /** Blocks between two who walk one behind the other, and from the banner to where they stand in camp. */
    private static final double BEHIND_EACH = 1.6, RING = 3.5;

    /** One who walks behind the banner, for a stack that was this troop then. */
    private record Walker(Squad as, CreatureEntity creature, ArmyWalk walk) {}

    /** One party's bearer in the world, and those behind it. */
    private static final class Bearer {
        final UUID party;
        final CreatureEntity creature;
        final List<Walker> column = new ArrayList<>();
        private final ArmyWalk walk;
        /** Where the banner went, the latest first. */
        private final java.util.ArrayDeque<Vec3> trail = new java.util.ArrayDeque<>();

        Bearer(UUID party, CreatureEntity creature) {
            this.party = party;
            this.creature = creature;
            this.walk = new ArmyWalk(creature, creature.getServer() == null || get(creature.getServer(), party).filter(p -> p.leader().kind() == Party.Leader.Kind.PLAYER).isPresent(), () -> column.stream().map(Walker::creature).toList());
        }

        void walk() {
            MinecraftServer server = creature.getServer();
            Party p = server == null ? null : get(server, party).orElse(null);
            Town t = p == null ? null : TownSavedData.get(server).get(p.town()).orElse(null);
            if (t == null || creature.isRemoved()) return;
            Vec3 to = heads(server, p, t, player(server, p));
            if (to != null && walk.led() && p.state() == State.MARCH) to = below(to);
            double hurry = (1 + PartySkills.gift(server, p, Boon.PACE)) * burdened(p), walk = hurry * CompanionRules.catchUp(creature.getAttributeValue(Attributes.MOVEMENT_SPEED));
            boolean behind = to != null && Math.hypot(to.x - creature.getX(), to.z - creature.getZ()) > PartyRules.BEHIND;
            if (this.walk.to(to, p.state() == State.MARCH, behind ? walk : Math.max(1, walk * 0.8))) trail.clear(); // everybody came along
            if (trail.isEmpty() || trail.peekFirst().distanceToSqr(creature.position()) >= BEHIND_EACH * BEHIND_EACH) trail.addFirst(creature.position());
            while (trail.size() > COLUMN + 1) trail.removeLast();
            List<Vec3> way = List.copyOf(trail);
            for (int i = 0; i < column.size(); i++) {
                Walker w = column.get(i);
                if (w.creature().isRemoved()) continue;
                double a = Math.PI * 2 * i / column.size();
                Vec3 at = p.state() == State.CAMP ? creature.position().add(Math.cos(a) * RING, 0, Math.sin(a) * RING) : way.get(Math.min(way.size() - 1, i + 1));
                double own = hurry * CompanionRules.catchUp(w.creature().getAttributeValue(Attributes.MOVEMENT_SPEED));
                w.walk().to(at, true, w.creature().position().distanceTo(at) > 4 ? own * 1.15 : Math.max(1, own * 0.8), 1);
            }
        }

        private Vec3 over = Vec3.ZERO, street = Vec3.ZERO;

        /** The street by a roof that its leader is on or flies over, or where they are. */
        private Vec3 below(Vec3 leader) {
            if (leader.distanceToSqr(over) > 1) {
                over = leader;
                street = grounded((ServerLevel) creature.level(), leader, creature.blockPosition().getY());
            }
            return street;
        }

        /** One of each stack walks behind it, those who are better first. In a city or a town nobody does: it is crowded enough. Nor while they fight in a camp, each for themselves. */
        void fall(MinecraftServer server, ServerLevel level, Party p) {
            long day = Garrisons.day(server, p.town());
            int colour = TownSavedData.get(server).get(p.town()).map(t -> Garrisons.colour(server, t)).orElse(0);
            List<Squad> want = new ArrayList<>(p.roster().stacks().stream().filter(s -> s.fit(day) > 0).sorted(java.util.Comparator.comparing(Squad::rank).reversed()).limit(dev.primordia.neoforge.tribe.CampFight.fights(p.id()) || built(server, p, column.isEmpty() ? 0 : -LEAVE) ? 0 : COLUMN).toList());
            for (Walker w : List.copyOf(column)) {
                if (!w.creature().isRemoved() && want.removeIf(s -> Roster.alike(s, w.as()))) continue;
                column.remove(w);
                unmake(w.creature());
            }
            for (Squad s : want) {
                CreatureEntity c = Garrisons.look(server, s).flatMap(b -> fighter(level, p.id(), s, b, colour)).orElse(null);
                if (c == null) continue;
                c.setInvulnerable(true);
                set(level, c, creature.blockPosition().below());
                if (!level.addFreshEntity(c)) continue;
                c.addTag(Raids.RAIDER_TAG);
                column.add(new Walker(s, c, new ArmyWalk(c, walk.led(), creature)));
            }
        }
    }

    /** How far inside a city's edge a column is put away: one that walks along the edge doesn't come and go. */
    private static final int LEAVE = 4;

    /** Whether a party is in a city or a town, or no farther out than {@code out} blocks. */
    private static boolean built(MinecraftServer server, Party p, int out) {
        if (dev.primordia.neoforge.civ.rival.RivalCityData.get(server).all().stream().anyMatch(c -> c.placed() && c.dim().equals(p.dim()) && c.beyond(p.x(), p.z()) <= out)) return true;
        return TownSavedData.get(server).all().stream().anyMatch(t -> t.hall().dim().equals(p.dim())
                && Math.max(Math.abs(p.x() - t.hall().x()), Math.abs(p.z() - t.hall().z())) <= dev.primordia.core.civ.TownWall.farthest(dev.primordia.neoforge.civ.Towns.size(server, t)) + out);
    }

    /** How far from a roof the street below it may be. */
    private static final int STREET = 32;

    /** Where a party waits for one who is on a roof or over it: in the street by it. Anywhere else, where they are. */
    private static Vec3 grounded(ServerLevel level, Vec3 at, int height) {
        return dev.primordia.neoforge.civ.road.Grounds.roof(level, at) ? dev.primordia.neoforge.civ.road.Grounds.street(level, at.x, at.z, STREET, height).map(Vec3::atBottomCenterOf).orElse(at) : at;
    }

    /** The bearer of a party, if it stands in the world now. */
    public static Optional<CreatureEntity> bearer(UUID army) {
        return Optional.ofNullable(BEARERS.get().get(army)).map(b -> b.creature).filter(c -> !c.isRemoved());
    }

    /** Those of a player's party who stand in the world now, its bearer first. */
    static List<UUID> seen(ServerPlayer p) {
        Bearer b = with(p).map(x -> BEARERS.get().get(x.id())).orElse(null);
        if (b == null) return List.of();
        List<UUID> out = new ArrayList<>(List.of(b.creature.getUUID()));
        for (Walker w : b.column) out.add(w.creature().getUUID());
        return out;
    }

    private static void show(MinecraftServer server, Party p, @Nullable ServerPlayer leader) {
        Bearer b = BEARERS.get().get(p.id());
        ResourceLocation dim = ResourceLocation.tryParse(p.dim());
        ServerLevel level = dim == null ? null : server.getLevel(ResourceKey.create(Registries.DIMENSION, dim));
        if (level == null) return;
        double near = level.players().stream().filter(x -> !x.isSpectator()).mapToDouble(x -> p.from(x.getX(), x.getZ())).min().orElse(Double.MAX_VALUE);
        if (b != null && (b.creature.isRemoved() || near > HIDE)) {
            putAway(p.id());
            b = null;
        }
        if (b != null) {
            b.creature.setArmyFlag(number(server, p));
            b.fall(server, level, p);
            return;
        }
        if (near > SHOW) return;
        BlockPos at = BlockPos.containing(p.x(), 0, p.z());
        if (!level.isPositionEntityTicking(at)) return;
        at = dev.primordia.neoforge.civ.road.Grounds.stand(level, p.x(), p.z(), p.x(), p.z());
        // Under a roof or in a cave it comes to where its leader stands, not on top of it.
        if (leader != null && leader.level() == level && p.from(leader.getX(), leader.getZ()) <= PartyRules.BEHIND) at = leader.blockPosition();
        if (p.leader().kind() == Party.Leader.Kind.PLAYER) at = BlockPos.containing(grounded(level, Vec3.atBottomCenterOf(at), at.getY()));
        Unit first = units(server, p).stream().filter(u -> u.fit() > 0).findFirst().orElse(null);
        CreatureEntity c = first == null ? null : Captains.bearer(level, p).or(() -> fighter(level, p, first.squad().id())).orElse(null);
        if (c == null) return;
        c.setInvulnerable(true);
        c.setArmyFlag(number(server, p));
        set(level, c, at.below());
        if (level.addFreshEntity(c)) {
            c.addTag(Raids.RAIDER_TAG); // keeps plant-eaters from fleeing people
            BEARERS.get().put(p.id(), new Bearer(p.id(), c));
        }
    }

    public static void putAway(UUID army) {
        Bearer b = BEARERS.get().remove(army);
        if (b == null) return;
        unmake(b.creature);
        b.column.forEach(w -> unmake(w.creature()));
    }

    /** One that was made here goes. */
    static void unmake(CreatureEntity c) {
        MADE.get().remove(c.getUUID());
        GuardPosts.forgetKit(c.getUUID());
        if (!c.isRemoved()) c.discard();
    }

    /** Ticks for which the body of one who {@link #dies} lies there. */
    public static final int LIES = 20 * 20;
    private static final String DEAD_TAG = "PrimordiaFallenLeader";

    /** A creature made here dies where it stands, for all to see. Its body lies there a while, leaves nothing, and is gone. */
    static void dies(CreatureEntity c) {
        c.getPersistentData().putBoolean(DEAD_TAG, true);
        c.setSquadMarks(0); // it falls as a body does, not as a troop on a battlefield
        c.setInvulnerable(false);
        c.kill();
    }

    /** Whether it was made here and {@link #dies}. */
    public static boolean lies(Entity e) {
        return e.getPersistentData().getBoolean(DEAD_TAG);
    }

    private static final String MADE_TAG = "PrimordiaTroop";
    private static final ServerScoped<Set<UUID>> MADE = ServerScoped.of(HashSet::new); // memory-only: creatures made this session, so stray saved copies are dropped

    /** A creature made for a battle is done with. */
    public static void forget(CreatureEntity c) {
        if (MADE.get().remove(c.getUUID())) GuardPosts.forgetKit(c.getUUID());
    }

    /** Whether this creature was made for the march or for a battle: it is nobody's citizen, and is never saved. */
    public static boolean madeHere(Entity e) {
        return e.getPersistentData().getBoolean(MADE_TAG);
    }

    /** The party a creature walks for, as its bearer or behind it. */
    public static Optional<UUID> walksFor(CreatureEntity c) {
        return BEARERS.get().values().stream().filter(b -> b.creature == c || b.column.stream().anyMatch(w -> w.creature() == c)).map(b -> b.party).findFirst();
    }

    /** Whether a creature walks for this player's own party, or for one a companion leads for them. */
    public static boolean leads(ServerPlayer p, CreatureEntity c) {
        return walksFor(c).flatMap(id -> get(p.server, id)).filter(party -> player(p.server, party) == p).isPresent();
    }

    /** One stack of an army, and how many of it can fight now. */
    public record Unit(Squad squad, int fit) {}

    /** An army's stacks. */
    public static List<Unit> units(MinecraftServer server, Party army) {
        long day = Garrisons.day(server, army.town());
        return army.roster().stacks().stream().map(s -> new Unit(s, s.fit(day))).toList();
    }

    /** Whether the town an army comes from has a healer, who has the wounded back a day sooner. */
    public static boolean healer(MinecraftServer server, Party army) {
        return TribeSavedData.get(server).get(army.town()).map(t -> !TribeCombatRules.healers(t).isEmpty()).orElse(false);
    }

    /**
     * A creature that fights for a stack of an army: a new one each time, whole and unhurt, with its species' body, and its troop's
     * numbers and marks. It isn't in the world yet. It is never saved, drops nothing it wears, and belongs to nobody's town. Empty
     * if there is no such stack.
     */
    public static Optional<CreatureEntity> fighter(ServerLevel level, Party army, UUID stack) {
        MinecraftServer server = level.getServer();
        Squad s = get(server, army.id()).flatMap(p -> p.roster().stack(stack)).or(() -> army.roster().stack(stack)).orElse(null);
        Town t = TownSavedData.get(server).get(army.town()).orElse(null);
        Optional<CreatureEntity> c = s == null || t == null ? Optional.empty() : Garrisons.look(server, s).flatMap(b -> fighter(level, army.id(), s, b, Garrisons.colour(server, t)));
        c.ifPresent(x -> hungry(x, get(server, army.id()).orElse(army).hungry()));
        return c;
    }

    /** The same for a stack of any side, such as a rival city's: one of this body. */
    public static Optional<CreatureEntity> fighter(ServerLevel level, UUID side, Squad squad, Genome body, int colour) {
        CreatureEntity c = Primordia.CREATURE.get().create(level);
        if (c == null) return Optional.empty();
        c.setGenome(body);
        ownHealth(c);
        return Optional.of(ready(c, side, squad, colour));
    }

    private static final net.minecraft.resources.ResourceLocation HUNGRY = net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "troop_hungry");

    /** Whoever had nothing to eat for so many dawns is slower, until they eat. */
    static void hungry(CreatureEntity c, int dawns) {
        var speed = c.getAttribute(Attributes.MOVEMENT_SPEED);
        if (speed == null || speed.hasModifier(HUNGRY) == dawns > 0) return;
        if (dawns > 0) speed.addTransientModifier(new net.minecraft.world.entity.ai.attributes.AttributeModifier(HUNGRY, RosterRules.pace(dawns) - 1, net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
        else speed.removeModifier(HUNGRY);
    }

    /** Gives a soldier made for a fight the health its body gives a citizen: what is nobody's has a wild creature's, more than twice that. */
    public static void ownHealth(CreatureEntity c) {
        if (!c.isTame()) c.getAttribute(Attributes.MAX_HEALTH).setBaseValue(c.getAttributeBaseValue(Attributes.MAX_HEALTH) / CombatRules.WILD_HEALTH_MULTIPLIER);
    }

    /** Somebody who is saved elsewhere, made again to stand in the world for them: whole, nobody's own, and never saved. Not in the world yet. */
    public static Optional<CreatureEntity> standIn(ServerLevel level, UUID side, CompoundTag saved) {
        CreatureEntity c = Primordia.CREATURE.get().create(level);
        if (c == null) return Optional.empty();
        CompoundTag tag = saved.copy();
        tag.remove("UUID");
        c.load(tag);
        c.setTame(false, false);
        c.setOwnerUUID(null);
        made(c, side);
        c.setHealth(c.getMaxHealth());
        return Optional.of(c);
    }

    private static void made(CreatureEntity c, UUID side) {
        c.setUUID(UUID.randomUUID());
        c.getPersistentData().putBoolean(MADE_TAG, true);
        MADE.get().add(c.getUUID());
        c.setGroupOwner(Owner.settlement(side));
        c.setPersistenceRequired();
        c.clearRestriction();
        for (EquipmentSlot slot : EquipmentSlot.values()) c.setDropChance(slot, 0);
        if (c.work.job() != Job.NONE) c.work.set(c, Job.NONE, c.blockPosition());
    }

    private static CreatureEntity ready(CreatureEntity c, UUID side, Squad squad, int colour) {
        made(c, side);
        squad.troop().ifPresent(troop -> {
            GuardPosts.kit(c, troop, 1);
            c.setSquadMarks(dev.primordia.core.anim.SquadMarks.of(colour, false, troop));
        });
        c.setHealth(c.getMaxHealth());
        return c;
    }

    static void change(MinecraftServer server, Party army, java.util.function.UnaryOperator<Party> f) {
        get(server, army.id()).ifPresent(p -> Data.get(server).put(f.apply(p)));
    }

    /** One of a stack has fallen in a battle: a hero there may save them, or they are gone for good, or hurt until its wound is healed. Written down at once, so a battle that never ends loses nothing but its ending. */
    public static void fell(MinecraftServer server, Party army, UUID stack, boolean killed) {
        change(server, army, p -> p.with(p.roster().fell(stack, killed && !(server.overworld().getRandom().nextDouble() < PartySkills.gift(server, p, Boon.SPARE)), Garrisons.day(server, p.town()), RosterRules.ROAD)));
    }

    /** Those of a beaten party's knocked out whom the others took. */
    public static Optional<Squad> captured(MinecraftServer server, Party army, UUID stack, int n) {
        Squad s = get(server, army.id()).flatMap(p -> p.roster().stack(stack)).orElse(null);
        if (s == null) return Optional.empty();
        change(server, army, p -> p.with(p.roster().captured(stack, n, Garrisons.day(server, p.town()))));
        int took = s.size() - get(server, army.id()).flatMap(p -> p.roster().stack(stack)).map(Squad::size).orElse(0);
        return Optional.of(CaptiveRules.captive(new Squad(UUID.randomUUID(), s.rank(), s.troop(), took, List.of(), s.species(), s.home(), 0, 0)));
    }

    /** A party takes these along, as many as it can guard. */
    static void hold(MinecraftServer server, UUID army, Captives more) {
        get(server, army).ifPresent(p -> Data.get(server).put(p.with(p.captives().with(more))));
    }

    /** A party that is home hands over its captives, as many as the Jail has room for. */
    public static Party jailed(MinecraftServer server, Party p) {
        int room = Garrisons.jailRoom(server, p.town());
        if (p.captives().isEmpty() || room == 0) return p;
        Captives left = p.captives(), go = Captives.NONE;
        for (Squad s : p.captives().all().stacks()) {
            Captives.Split split = left.take(s.species(), PartyDraft.kind(s), Math.min(s.size(), room - go.size()), false);
            left = split.left();
            go = go.with(split.taken());
        }
        Captives in = go;
        Garrisons.jail(server, p.town(), j -> j.with(in));
        return p.with(left);
    }

    /** A party that is home takes along up to {@code n} of the garrison who are well, first those of a troop it has, and never more than the garrison spares. */
    public static Party filled(MinecraftServer server, Party p, int n) {
        return filled(server, p, n, PartyWits.spares(Garrisons.of(server, p.town()).roster().fit(Garrisons.day(server, p.town())), Garrisons.most(server, p.town())));
    }

    /** The same where the garrison lets {@code most} go: a player who chooses how many may leave nobody at home. */
    public static Party filled(MinecraftServer server, Party p, int n, int most) {
        long day = Garrisons.day(server, p.town());
        Roster at = Garrisons.of(server, p.town()).roster(), with = p.roster();
        int left = Math.min(n, most);
        if (left <= 0) return p;
        List<Squad> from = at.stacks().stream().sorted(java.util.Comparator.comparing(s -> p.roster().stacks().stream().noneMatch(o -> Roster.alike(o, s)))).toList();
        for (Squad s : from) {
            Roster.Split split = at.take(s.id(), Math.min(left, s.fit(day)), day);
            if (split.taken().isEmpty()) continue;
            at = split.left();
            left -= split.taken().get().size();
            with = with.with(RosterRules.marching(split.taken().get(), day));
        }
        Roster stay = at;
        Garrisons.change(server, p.town(), r -> stay);
        return p.with(with);
    }

    /** A party lets some of a kind of captive go. */
    static void release(MinecraftServer server, UUID army, Squad like, int n) {
        get(server, army).ifPresent(p -> Data.get(server).put(p.with(p.captives().take(like.species(), PartyDraft.kind(like), n, false).left())));
    }

    /** A party finds food. */
    public static void feed(MinecraftServer server, UUID army, int more) {
        get(server, army).ifPresent(p -> Data.get(server).put(p.withFood(p.food() + more, p.hungry())));
    }

    /** What one of its stacks has learnt, in {@link SquadRules#lesson}'s measure. */
    public static void learnt(MinecraftServer server, Party army, UUID stack, double xp) {
        change(server, army, p -> p.with(p.roster().change(stack, s -> {
            Squad now = SquadRules.learnt(s, xp * (1 + PartySkills.gift(server, p, Boon.LEARN)));
            TownSavedData.get(server).get(p.town()).ifPresent(t -> Garrisons.tellReady(server, t, s, now));
            return now;
        })));
    }

    /** How a battle ended for an army. */
    public enum Outcome { WON, DRAWN, LOST }

    /** The same for one that ended without a blow, or was lost: there is nothing in it to be proud of. */
    public static void fought(MinecraftServer server, Party army, Outcome how) {
        fought(server, army, how, 0);
    }

    /** A battle is over; {@code pride} is what a win adds to morale ({@link RosterRules#won}). Beaten, an army goes home; after a draw each side takes back its own and marches on. */
    public static void fought(MinecraftServer server, Party army, Outcome how, double pride) {
        Party p = get(server, army.id()).orElse(null);
        if (p == null) return;
        boolean captain = p.leader().kind() == Party.Leader.Kind.COMPANION;
        ServerPlayer leader = player(server, p);
        int left = number(server, p);
        if (leader != null && !captain && how != Outcome.DRAWN)
            dev.primordia.neoforge.progress.PlayerStats.one(leader, how == Outcome.WON ? dev.primordia.core.journal.LifeStats.Stat.BATTLES_WON : dev.primordia.core.journal.LifeStats.Stat.BATTLES_LOST);
        if (leader != null && !captain) Notify.event(leader, "town", switch (how) {
            case WON -> "civ.army.won";
            case DRAWN -> "civ.army.drawn";
            case LOST -> "civ.army.beaten";
        }, left);
        if (how != Outcome.DRAWN) p = p.withSpirit(RosterRules.spirit(p.spirit(), how == Outcome.WON ? pride : RosterRules.LOST));
        if (how == Outcome.LOST && !p.captives().isEmpty()) { // whoever they held is free again
            if (leader != null) Notify.event(leader, "town", "civ.captives.freed", p.captives().size());
            p = p.with(Captives.NONE);
        }
        Data.get(server).put(p);
        if (how == Outcome.WON) Heroes.won(server, p);
        if (how == Outcome.WON && leader != null && !captain) MarchTalk.won(leader);
        PartySkills.fought(server, p, how == Outcome.WON);
        if (how == Outcome.LOST && captain) Captains.beaten(server, p);
        if (how == Outcome.LOST) sendHome(server, p);
    }

    // ---- small things -----------------------------------------------------------------------------------------------

    private static String dim(Level level) {
        return level.dimension().location().toString();
    }

    private static BlockPos hall(Town t) {
        return new BlockPos(t.hall().x(), t.hall().y(), t.hall().z());
    }

    // ---- for tests --------------------------------------------------------------------------------------------------

    public static void forTestsTick(MinecraftServer server) {
        tick(server);
    }

    public static void forTestsPut(MinecraftServer server, Party p) {
        Data.get(server).put(p);
    }

    /** Those who walk behind a party's banner now. */
    public static List<CreatureEntity> forTestsColumn(UUID army) {
        Bearer b = BEARERS.get().get(army);
        return b == null ? List.of() : b.column.stream().map(Walker::creature).toList();
    }

    /** An army's file read again as it would be after a restart. */
    public static boolean forTestsReads(MinecraftServer server) {
        Data d = Data.get(server);
        Data back = Data.load(d.save(new CompoundTag(), server.registryAccess()), server.registryAccess());
        return back.parties.equals(d.parties);
    }
}
