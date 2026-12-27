package dev.primordia.neoforge.voyage;

import dev.primordia.core.civ.Town;
import dev.primordia.core.voyage.ShipRecord;
import dev.primordia.core.voyage.ship.CrewRights;
import dev.primordia.core.voyage.ship.HangarRules;
import dev.primordia.core.voyage.ship.PowerRules;
import dev.primordia.core.voyage.ship.ShipLayout;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.team.Teams;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.NonNullList;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.item.ItemStack;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * A player's ships beyond the one that is out ({@link HangarRules}), and who else may fly or rebuild one ({@link CrewRights}).
 *
 * <p>{@link Voyage.Data#ship} is always the ship that is out. One put away has no body: what its body held (cargo, hull, how
 * its power was shared) and the creatures aboard wait with its record, and go into the new body when it comes out again.
 * Whoever has a ship put away has one that is out.
 */
public final class Hangars {
    private Hangars() {}

    /** A ship put away, with everything aboard. {@code hull} is the health it had. */
    record Stowed(ShipRecord ship, List<ItemStack> bay, List<Specimens.Specimen> creatures, float hull, int power) {
        boolean empty() {
            return creatures.isEmpty() && bay.stream().allMatch(ItemStack::isEmpty);
        }

        int stacks() {
            return (int) bay.stream().filter(s -> !s.isEmpty()).count();
        }
    }

    // ---- the saved form ---------------------------------------------------------------------------------------

    /** One ship's record, with the creatures aboard. */
    static CompoundTag write(ShipRecord r, List<Specimens.Specimen> creatures) {
        CompoundTag e = new CompoundTag();
        e.putInt("Generation", r.generation());
        if (r.body() != null) e.putUUID("Body", r.body());
        e.putBoolean("Crippled", r.crippled());
        e.putLong("Towed", r.towed());
        e.putInt("Energy", r.energy());
        if (r.charge() > 0) e.putInt("Charge", r.charge());
        ListTag aboard = new ListTag();
        for (Specimens.Specimen s : creatures) aboard.add(s.write());
        if (!aboard.isEmpty()) e.put("Specimens", aboard);
        if (!r.owed().isEmpty()) {
            CompoundTag owed = new CompoundTag();
            r.owed().forEach(owed::putInt);
            e.put("Owed", owed);
        }
        if (!r.crew().equals(CrewRights.MINE)) e.put("Crew", write(r.crew()));
        if (r.plot() > 0) e.putInt("Plot", r.plot());
        e.putString("Design", r.design().encode());
        return e;
    }

    static ShipRecord readShip(UUID owner, CompoundTag e) {
        CompoundTag owes = e.getCompound("Owed");
        Map<String, Integer> owed = new LinkedHashMap<>();
        for (String item : owes.getAllKeys()) owed.put(item, owes.getInt(item));
        return new ShipRecord(owner, e.getInt("Generation"), e.hasUUID("Body") ? e.getUUID("Body") : null, e.getBoolean("Crippled"), e.getInt("Energy"),
                ShipLayout.decode(e.getString("Design")).orElseGet(() -> ShipLayout.starter(dev.primordia.core.voyage.Hull.DART)), e.getInt("Charge"), owed, readCrew(e.getCompound("Crew")), Math.max(0, e.getInt("Plot")), e.contains("Towed") ? e.getLong("Towed") : -1);
    }

    static List<Specimens.Specimen> readCreatures(CompoundTag e) {
        List<Specimens.Specimen> out = new ArrayList<>();
        for (Tag s : e.getList("Specimens", Tag.TAG_COMPOUND)) out.add(Specimens.Specimen.read((CompoundTag) s));
        return out;
    }

    static CompoundTag write(Stowed s, HolderLookup.Provider reg) {
        CompoundTag e = write(s.ship(), s.creatures()), bay = new CompoundTag();
        NonNullList<ItemStack> items = NonNullList.withSize(s.bay().size(), ItemStack.EMPTY);
        for (int i = 0; i < items.size(); i++) items.set(i, s.bay().get(i));
        ContainerHelper.saveAllItems(bay, items, reg);
        bay.putInt("Slots", items.size());
        e.put("Bay", bay);
        e.putFloat("Hull", s.hull());
        e.putInt("Power", s.power());
        return e;
    }

    static Stowed readStowed(UUID owner, CompoundTag e, HolderLookup.Provider reg) {
        CompoundTag bay = e.getCompound("Bay");
        NonNullList<ItemStack> items = NonNullList.withSize(Math.max(0, Math.min(256, bay.getInt("Slots"))), ItemStack.EMPTY);
        ContainerHelper.loadAllItems(bay, items, reg);
        return new Stowed(readShip(owner, e).away(), items, readCreatures(e), e.getFloat("Hull"), e.getInt("Power"));
    }

    static CompoundTag write(CrewRights c) {
        CompoundTag t = new CompoundTag();
        t.putString("Fly", c.fly().id());
        t.putString("Rebuild", c.rebuild().id());
        t.putString("Furnish", c.furnish().id());
        t.putString("CrewIn", c.crew().id());
        t.putString("Hold", c.hold().id());
        if (c.locked()) t.putBoolean("Locked", true);
        ListTag named = new ListTag();
        c.named().forEach((id, name) -> {
            CompoundTag n = new CompoundTag();
            n.putUUID("Id", id);
            n.putString("Name", name);
            named.add(n);
        });
        t.put("Named", named);
        return t;
    }

    public static CrewRights readCrew(CompoundTag t) {
        Map<UUID, String> named = new LinkedHashMap<>();
        for (Tag n : t.getList("Named", Tag.TAG_COMPOUND))
            if (((CompoundTag) n).hasUUID("Id")) named.put(((CompoundTag) n).getUUID("Id"), ((CompoundTag) n).getString("Name"));
        // Furnishing and crew came with rooms (interiors brief R1): a ship from before has them for its team.
        return new CrewRights(CrewRights.Access.byId(t.getString("Fly")).orElse(CrewRights.Access.ME),
                CrewRights.Access.byId(t.getString("Rebuild")).orElse(CrewRights.Access.ME),
                CrewRights.Access.byId(t.getString("Furnish")).orElse(CrewRights.Access.TEAM),
                CrewRights.Access.byId(t.getString("CrewIn")).orElse(CrewRights.Access.TEAM),
                CrewRights.Access.byId(t.getString("Hold")).orElse(CrewRights.Access.ME), t.getBoolean("Locked"), named); // the hold was only ever its owner's
    }

    // ---- in and out -------------------------------------------------------------------------------------------

    /** The most ships a player may own. */
    public static int slots(ServerPlayer p) {
        return HangarRules.slots(Deeds.rank(p));
    }

    /** Whether a player can own one ship more. */
    static boolean room(ServerPlayer p) {
        Voyage.Data d = Voyage.Data.get(p.server);
        return (d.ship(p.getUUID()).isPresent() ? 1 : 0) + d.away.getOrDefault(p.getUUID(), List.of()).size() < slots(p);
    }

    /**
     * A ship that wasn't built here joins the hangar, with nothing aboard. It goes to the front of the list: the last one
     * is the one that comes back out if a new ship being built is given up.
     */
    static void arrive(ServerPlayer p, ShipRecord r) {
        Voyage.Data d = Voyage.Data.get(p.server);
        if (d.ship(p.getUUID()).isEmpty()) d.putShip(r); // the pad makes its body
        else d.away.computeIfAbsent(p.getUUID(), k -> new ArrayList<>()).add(0, new Stowed(r.away(), List.of(), List.of(), 0, 0));
        d.setDirty();
    }

    /** Puts the ship that is out away, with everything aboard. One with a body somewhere it can't be found stays out. */
    private static boolean putAway(Voyage.Data d, MinecraftServer server, UUID owner, int at) {
        ShipRecord r = d.ship(owner).orElse(null);
        if (r == null) return false;
        Optional<ShipEntity> body = Voyage.findBody(server, r);
        if (body.isEmpty() && r.body() != null) return false;
        List<ItemStack> bay = new ArrayList<>();
        body.ifPresent(b -> {
            b.ejectPassengers();
            for (int i = 0; i < b.bay().getContainerSize(); i++) bay.add(b.bay().removeItemNoUpdate(i));
        });
        List<Stowed> away = d.away.computeIfAbsent(owner, k -> new ArrayList<>());
        Stowed s = new Stowed(r.away(), List.copyOf(bay), d.specimens(owner), body.map(ShipEntity::getHealth).orElse(0f), body.map(b -> b.power().pack()).orElse(0));
        away.add(Math.min(at, away.size()), s);
        d.ships.remove(owner);
        d.specimens.remove(owner);
        d.setDirty();
        body.ifPresent(ShipEntity::discard);
        return true;
    }

    /** Before a new ship is built: the one that is out goes to the end of the list. Whether none is out now. */
    static boolean makeRoom(Voyage.Data d, MinecraftServer server, UUID owner) {
        return d.ship(owner).isEmpty() || putAway(d, server, owner, Integer.MAX_VALUE);
    }

    /** A new ship was given up: its record goes, and the ship put away last comes out in its place. */
    static void newestOut(Voyage.Data d, ServerLevel level, BlockPos pos, UUID owner) {
        d.ships.remove(owner);
        d.setDirty();
        List<Stowed> away = d.away.getOrDefault(owner, List.of());
        if (!away.isEmpty()) bringOut(d, level, pos, owner, away.size() - 1);
    }

    private static void bringOut(Voyage.Data d, ServerLevel level, BlockPos pos, UUID owner, int index) {
        List<Stowed> away = d.away.get(owner);
        Stowed s = away.remove(index);
        if (away.isEmpty()) d.away.remove(owner);
        if (!s.creatures().isEmpty()) d.specimens.put(owner, new ArrayList<>(s.creatures()));
        d.putShip(s.ship());
        ShipEntity b = body(d, level, pos, s.ship(), 0);
        if (b == null) return;
        b.specimen(Deeds.holds(level.getServer(), owner, dev.primordia.core.voyage.StagePower.PRIME_SPECIMEN));
        if (s.hull() > 0 && !s.ship().crippled()) b.setHealth(Math.min(s.hull(), b.getMaxHealth()));
        PowerRules.Sharing.unpack(s.power()).ifPresent(b::sharePower);
        for (int i = 0; i < s.bay().size(); i++) {
            if (i < b.bay().getContainerSize()) b.bay().setItem(i, s.bay().get(i));
            else net.minecraft.world.level.block.Block.popResource(level, pos.above(), s.bay().get(i));
        }
        b.syncEnergy(s.ship().hundredths());
    }

    /** Makes a new body for a ship at a pad, and saves its record. Null if none could be made; then nothing has changed. */
    @Nullable
    static ShipEntity body(Voyage.Data d, ServerLevel level, BlockPos pos, ShipRecord r, float yaw) {
        ShipEntity ship = Voyage.SHIP.get().create(level);
        if (ship == null) return null;
        ShipRecord now = r.withBody(ship.getUUID());
        ship.setUp(now.design(), now.owner(), now.generation());
        ship.moveTo(pos.getX() + 0.5, pos.getY() + 1, pos.getZ() + 0.5, yaw, 0);
        if (now.crippled()) ship.cripple(1);
        d.putShip(now); // before the body joins, or it would look stale
        level.addFreshEntity(ship);
        ship.settleAt(pos);
        return ship;
    }

    /** Why the ship that is out can't be put away here, as a message, if it can't. */
    static Optional<String> stuck(ServerPlayer p, BlockPos pos) {
        Voyage.Data d = Voyage.Data.get(p.server);
        if (d.jobs.containsKey(p.getUUID())) return Optional.of("voyage.ship.being_built");
        Optional<ShipRecord> r = d.ship(p.getUUID());
        if (r.isEmpty() || r.get().body() == null) return Optional.empty();
        if (Interiors.anyone(p.server, r.get().plot())) return Optional.of("voyage.inside.someone");
        return Voyage.findBody(p.server, r.get()).filter(b -> Voyage.parkedAt(b, p.level(), pos)).isPresent() ? Optional.empty() : Optional.of("voyage.editor.not_parked");
    }

    /** Whether the row the player pressed is still the ship they saw there. */
    private static Optional<Stowed> row(Voyage.Data d, ServerPlayer p, int index, String design) {
        List<Stowed> away = d.away.getOrDefault(p.getUUID(), List.of());
        return index >= 0 && index < away.size() && away.get(index).ship().design().encode().equals(design) ? Optional.of(away.get(index)) : Optional.empty();
    }

    /** Swaps the ship that is out, parked on this pad, for one in the hangar. */
    public static boolean swap(ServerPlayer p, BlockPos pos, int index, String design) {
        Voyage.Data d = Voyage.Data.get(p.server);
        if (!Voyage.atPad(p, pos)) return false;
        Optional<Stowed> to = row(d, p, index, design);
        Optional<String> no = stuck(p, pos);
        if (to.isEmpty() || no.isPresent()) {
            no.ifPresent(key -> Notify.bar(p, Notify.Tone.NOTE, key));
            return false;
        }
        // The one put away takes the place in the list of the one that comes out.
        boolean had = d.ship(p.getUUID()).isPresent();
        if (had && !putAway(d, p.server, p.getUUID(), index)) return false;
        bringOut(d, p.serverLevel(), pos, p.getUUID(), had ? index + 1 : index);
        p.level().playSound(null, pos, dev.primordia.neoforge.sound.PrimordiaSounds.VEHICLE_BUILT.get(), SoundSource.BLOCKS, 0.7f, 1.2f);
        if (to.get().ship().crippled()) Notify.bar(p, Notify.Tone.NOTE, "voyage.hangar.out_crippled", to.get().ship().design().name());
        else Notify.bar(p, Notify.Tone.NEWS, "voyage.hangar.out", to.get().ship().design().name());
        return true;
    }

    /** Takes a ship in the hangar apart, for what it is worth less what it owes. Never one with anything aboard. */
    public static boolean scrap(ServerPlayer p, BlockPos pos, int index, String design) {
        Voyage.Data d = Voyage.Data.get(p.server);
        if (!Voyage.atPad(p, pos) || d.jobs.containsKey(p.getUUID())) return false;
        Optional<Stowed> s = row(d, p, index, design);
        if (s.isEmpty()) return false;
        if (!s.get().empty()) {
            Notify.bar(p, Notify.Tone.DANGER, "voyage.hangar.not_empty");
            return false;
        }
        Optional<String> left = Interiors.leftInside(p.server, s.get().ship().plot());
        if (left.isPresent()) {
            Notify.bar(p, Notify.Tone.DANGER, left.get());
            return false;
        }
        List<Stowed> away = d.away.get(p.getUUID());
        away.remove(index);
        if (away.isEmpty()) d.away.remove(p.getUUID());
        d.setDirty();
        d.rooms.remove(s.get().ship().plot()); // its log goes with it; lockers and larder were empty
        DryDock.give(p.serverLevel(), pos, p, HangarRules.scrap(s.get().ship()));
        Notify.bar(p, Notify.Tone.NEWS, "voyage.hangar.scrapped", s.get().ship().design().name());
        return true;
    }

    /** The list for the Shipyard, in order: design, what is aboard, and whether it is crippled. */
    static ListTag list(Voyage.Data d, UUID owner) {
        ListTag l = new ListTag();
        for (Stowed s : d.away.getOrDefault(owner, List.of())) {
            CompoundTag t = new CompoundTag();
            t.putString("Design", s.ship().design().encode());
            t.putBoolean("Crippled", s.ship().crippled());
            t.putInt("Stacks", s.stacks());
            t.putInt("Creatures", s.creatures().size());
            t.putInt("Energy", s.ship().energy());
            l.add(t);
        }
        return l;
    }

    // ---- the crew ---------------------------------------------------------------------------------------------

    /** Whether two players are on one team, allied, or in one town. */
    static boolean together(MinecraftServer server, UUID a, UUID b) {
        if (a.equals(b) || Teams.allied(server, a, b)) return true;
        Optional<Town> t = RivalCities.townOf(server, b);
        return t.isPresent() && RivalCities.members(server, t.get()).contains(a);
    }

    private static CrewRights rights(MinecraftServer server, ShipEntity ship) {
        return ShipTools.record(ship).map(ShipRecord::crew).orElse(CrewRights.MINE);
    }

    /** Whether a player may have the helm of a ship: its owner, and whoever the owner lets. */
    public static boolean mayFly(ServerPlayer p, ShipEntity ship) {
        UUID owner = ship.owner();
        return owner != null && rights(p.server, ship).mayFly(p.getUUID(), owner, together(p.server, owner, p.getUUID()));
    }

    /** Whether a player may furnish the rooms of a ship whose owner this is: place and break, and open what is placed. */
    public static boolean mayFurnish(MinecraftServer server, UUID who, UUID owner) {
        CrewRights c = Voyage.Data.get(server).ship(owner).map(ShipRecord::crew).orElse(CrewRights.MINE);
        return c.mayFurnish(who, owner, together(server, owner, who));
    }

    /** Whether a player may have creatures of their own crew a ship whose owner this is, and set the crew's jobs. */
    public static boolean mayCrew(MinecraftServer server, UUID who, UUID owner) {
        CrewRights c = Voyage.Data.get(server).ship(owner).map(ShipRecord::crew).orElse(CrewRights.MINE);
        return c.mayCrew(who, owner, together(server, owner, who));
    }

    /** Whether a player, here or not, may open the hold of a ship whose owner this is. */
    static boolean mayHold(MinecraftServer server, UUID who, UUID owner) {
        CrewRights c = Voyage.Data.get(server).ship(owner).map(ShipRecord::crew).orElse(CrewRights.MINE);
        return c.mayHold(who, owner, together(server, owner, who));
    }

    /** Whether a player may open a ship's hold: its owner, and whoever the owner lets. */
    public static boolean mayHold(ServerPlayer p, ShipEntity ship) {
        UUID owner = ship.owner();
        return owner != null && rights(p.server, ship).mayHold(p.getUUID(), owner, together(p.server, owner, p.getUUID()));
    }

    /** Whether a player may change a ship in the Shipyard: its owner, and whoever the owner lets. */
    public static boolean mayRebuild(ServerPlayer p, UUID owner) {
        CrewRights c = Voyage.Data.get(p.server).ship(owner).map(ShipRecord::crew).orElse(CrewRights.MINE);
        return c.mayRebuild(p.getUUID(), owner, together(p.server, owner, p.getUUID()));
    }

    /**
     * Whether someone else is out in a player's ship, so that it can't be called back from under them: a friend at its helm, or
     * anyone aboard on another world. Says who.
     */
    public static boolean inUse(ServerPlayer owner, ShipEntity ship) {
        ServerPlayer by = ship.getControllingPassenger() instanceof ServerPlayer pilot && pilot != owner ? pilot : null;
        if (by == null && ship.level() != owner.level()) by = ship.getPassengers().stream().filter(e -> e instanceof ServerPlayer && e != owner).map(ServerPlayer.class::cast).findFirst().orElse(null);
        if (by == null) return false;
        Notify.bar(owner, Notify.Tone.NOTE, "voyage.pad.in_use", by.getGameProfile().getName());
        return true;
    }

    /**
     * Someone leaves the server aboard a ship that isn't theirs. The game keeps a ship with its only rider and takes it out
     * of the world, so they get off first: a ship stays where its owner can find it. They float down when they are back.
     * Its owner gets off too while anyone is inside, who would lose the ship round them.
     */
    static void leftServer(ServerPlayer p) {
        if (!(p.getVehicle() instanceof ShipEntity ship)
                || p.getUUID().equals(ship.owner()) && !ShipTools.record(ship).map(r -> Interiors.anyone(p.server, r.plot())).orElse(false)) return;
        p.stopRiding();
        if (!p.onGround()) p.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.SLOW_FALLING, FLOAT, 0, false, false));
    }

    /** Ticks of slow falling: enough from the top of any sky. */
    private static final int FLOAT = 20 * 240;

    /** Whether a ship's owner has named this player, who may then come aboard whatever team they are on. */
    static boolean named(ServerPlayer p, ShipEntity ship) {
        return rights(p.server, ship).named().containsKey(p.getUUID());
    }

    /** Opens the Shipyard on a friend's ship that stands on a pad of this player's town, if they may rebuild it. */
    static boolean openFor(ServerPlayer p, ShipEntity ship) {
        if (ship.owner() == null || ShipTools.record(ship).isEmpty() || !mayRebuild(p, ship.owner())) return false;
        Optional<BlockPos> pad = Voyage.padUnder(p, ship);
        if (pad.isEmpty()) return false;
        Voyage.openEditor(p, pad.get(), ship.owner(), "");
        return true;
    }

    /** Changes who may fly and rebuild the ship that is out. Only its owner can. */
    public static void setCrew(ServerPlayer p, CrewRights c) {
        Voyage.Data d = Voyage.Data.get(p.server);
        d.ship(p.getUUID()).filter(r -> !r.crew().equals(c)).ifPresent(r -> {
            d.putShip(r.withCrew(c));
            Voyage.findBody(p.server, r).ifPresent(ShipEntity::reseat); // whoever may no longer fly leaves the helm
            Lockers.handBack(p.server, p.getUUID(), r.plot()); // whoever may no longer furnish gets their locker back
        });
    }

    /** Adds someone by name to those who may be named, if they have ever been on this server. */
    public static boolean addNamed(ServerPlayer p, String name) {
        String wanted = name.strip();
        Optional<com.mojang.authlib.GameProfile> who = Optional.ofNullable(p.server.getPlayerList().getPlayerByName(wanted)).map(net.minecraft.world.entity.player.Player::getGameProfile);
        if (who.isEmpty() && p.server.getProfileCache() != null && wanted.matches("[A-Za-z0-9_]{1,16}")) who = known(p.server, wanted);
        CrewRights c = Voyage.Data.get(p.server).ship(p.getUUID()).map(ShipRecord::crew).orElse(CrewRights.MINE);
        if (who.isEmpty() || who.get().getId().equals(p.getUUID())) {
            Notify.bar(p, Notify.Tone.NOTE, "voyage.crew.nobody", wanted);
            return false;
        }
        if (c.named().size() >= CrewRights.MOST) {
            Notify.bar(p, Notify.Tone.NOTE, "voyage.crew.full", CrewRights.MOST);
            return false;
        }
        setCrew(p, c.with(who.get().getId(), who.get().getName()));
        return true;
    }

    /** Someone who isn't here, from the towns and teams this server knows, without asking Mojang. */
    private static Optional<com.mojang.authlib.GameProfile> known(MinecraftServer server, String name) {
        java.util.Set<UUID> all = new java.util.HashSet<>(Voyage.Data.get(server).ships.keySet());
        for (UUID id : all) {
            Optional<com.mojang.authlib.GameProfile> g = server.getProfileCache().get(id);
            if (g.filter(x -> name.equalsIgnoreCase(x.getName())).isPresent()) return g;
        }
        return Optional.empty();
    }

    // ---- from the screens -------------------------------------------------------------------------------------

    /** What a player pressed in the Shipyard's lists or at the dry dock. Everything is checked again. */
    static void act(ServerPlayer p, VoyagePayloads.Yard msg) {
        if (msg.act().equals("stop")) {
            DryDock.stop(p, msg.owner());
            return;
        }
        if (msg.act().equals("learn")) { // the Journal asks for it too, away from any pad
            ShipLessons.act(p, msg.text());
            return;
        }
        if (!Voyage.atPad(p, msg.pos())) return;
        CrewRights c = Voyage.Data.get(p.server).ship(p.getUUID()).map(ShipRecord::crew).orElse(CrewRights.MINE);
        switch (msg.act()) {
            case "swap" -> swap(p, msg.pos(), msg.n(), msg.text());
            case "scrap" -> scrap(p, msg.pos(), msg.n(), msg.text());
            case "plan" -> {
                ShipPlans.write(p, msg.text());
                return; // the screen keeps what is being built in it
            }
            case "lay" -> {
                dev.primordia.core.voyage.ship.ShipClass size = dev.primordia.core.voyage.ship.ShipClass.byLetter(msg.text().isEmpty() ? ' ' : msg.text().charAt(0)).orElse(null);
                if (size == null) return;
                if (msg.n() > 0) Decks.lay(p, msg.pos(), size);
                else Decks.show(p, msg.pos(), size, msg.text().endsWith("+"));
                if (msg.n() > 0) dev.primordia.neoforge.network.Net.send(p, new VoyagePayloads.DeckNow(Decks.write(p, msg.pos())));
                return; // the screen keeps what is being built in it
            }
            case "fly" -> CrewRights.Access.byId(msg.text()).ifPresent(a -> setCrew(p, c.withFly(a)));
            case "rebuild" -> CrewRights.Access.byId(msg.text()).ifPresent(a -> setCrew(p, c.withRebuild(a)));
            case "furnish" -> CrewRights.Access.byId(msg.text()).ifPresent(a -> setCrew(p, c.withFurnish(a)));
            case "crew" -> CrewRights.Access.byId(msg.text()).ifPresent(a -> setCrew(p, c.withCrew(a)));
            case "hold" -> CrewRights.Access.byId(msg.text()).ifPresent(a -> setCrew(p, c.withHold(a)));
            case "lock" -> setCrew(p, c.withLocked(!c.locked()));
            case "name" -> addNamed(p, msg.text());
            case "unname" -> c.named().entrySet().stream().filter(e -> e.getValue().equals(msg.text())).findFirst().ifPresent(e -> setCrew(p, c.without(e.getKey())));
            default -> {
                return;
            }
        }
        Voyage.openEditor(p, msg.pos());
    }

    // ---- for tests --------------------------------------------------------------------------------------------

    /** Puts a creature aboard the ship that is out. */
    public static void forTestsAboard(MinecraftServer server, UUID owner, String name) {
        CompoundTag pig = new CompoundTag();
        pig.putString("id", "minecraft:pig");
        Voyage.Data.get(server).addSpecimen(owner, new Specimens.Specimen(UUID.randomUUID(), name, 3, "", pig));
    }

    /** The designs in a player's hangar, without the ship that is out. */
    public static void forTestsLogout(ServerPlayer p) {
        leftServer(p);
    }

    public static Optional<String> forTestsStuck(ServerPlayer p, BlockPos pos) {
        return stuck(p, pos);
    }

    public static List<ShipLayout> forTestsAway(MinecraftServer server, UUID owner) {
        return Voyage.Data.get(server).away.getOrDefault(owner, List.of()).stream().map(s -> s.ship().design()).toList();
    }
}
