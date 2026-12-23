package dev.primordia.neoforge.voyage.people;

import dev.primordia.core.galaxy.people.Camp;
import dev.primordia.core.galaxy.people.PeopleLook;
import dev.primordia.core.galaxy.people.PeopleRules;
import dev.primordia.core.galaxy.people.PeopleSim;
import dev.primordia.core.galaxy.people.PlanetPeople;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.ownership.Owner;
import dev.primordia.core.progress.Diet;
import dev.primordia.core.tribe.MusicRules;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.data.PartDataLoader;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.tribe.Outfits;
import dev.primordia.neoforge.tribe.RivalMusic;
import dev.primordia.neoforge.tribe.Rivals;
import dev.primordia.neoforge.tribe.ThrownSpear;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import dev.primordia.neoforge.voyage.ShipEntity;
import dev.primordia.neoforge.worldgen.PlanetLevel;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;

import javax.annotation.Nullable;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * A camp's members as creatures, shown only while a player is within {@link PeopleRules#SHOW} blocks and at most
 * {@link PeopleRules#SHOWN} of them (docs/off-screen-groups.md: the record is the truth, entities are a view of it). By
 * day they wander the camp and a party of three goes out to hunt; at night they sit at the fire, and dance to their own
 * music when there is food to spare. They answer a landed ship as their camp met it, defend each other from the planet's
 * hunters and from whoever strikes them, and a feud's raid walks in on the real ground when a player is near to see it.
 */
public final class PeopleMembers {
    private PeopleMembers() {}

    static final String TAG = "PrimordiaPeople", T_PLANET = "Planet", T_CAMP = "Camp", T_CHIEF = "Chief", T_RAIDER = "Raider";
    /** Ticks: how long a camp answers a landing, and how long a raid party stays. */
    static final int ANSWER = 600, RAID_STAY = 1800;
    /** In blocks: where members wander by day, sit by night, and how far out a hunting party goes. */
    static final int WANDER = 22, SIT = 4, HUNT_OUT = 36;
    /** Damage of a spear thrown at someone who walked out of a ship. */
    static final double SPEAR = 2;

    /** What a member's tag says: its planet and camp, and whether it is the chief or one of a raid party. */
    public record Tag(String planet, int camp, boolean chief, boolean raider) {}

    /** A camp's answer to a landed ship, for a while. */
    private record Answer(UUID ship, String team, Camp.Meeting how, long until) {}

    /** camp key → entities shown now (chief first if shown). */
    private static final ServerScoped<Map<String, List<UUID>>> shown = ServerScoped.of(HashMap::new); // memory-only: entities shown now
    /** camp key → a raid party walking in now. */
    private static final ServerScoped<Map<String, List<UUID>>> raiders = ServerScoped.of(HashMap::new); // memory-only: entities shown now
    /** Every member entity spawned this session, so stray saved copies are dropped when their chunk loads. */
    private static final ServerScoped<Set<UUID>> ours = ServerScoped.of(HashSet::new); // memory-only: entities spawned this session
    /** camp key → its answer to the last ship that came down. */
    private static final ServerScoped<Map<String, Answer>> answers = ServerScoped.of(HashMap::new); // memory-only: a minute's behaviour
    /** raid party → the tick it goes home. */
    private static final ServerScoped<Map<String, Long>> raidUntil = ServerScoped.of(HashMap::new); // memory-only: a raid in sight now
    /** planet → its people's body. */
    private static final ServerScoped<Map<String, Optional<Genome>>> bodies = ServerScoped.of(HashMap::new); // memory-only: made again from the recipe

    /** The body a planet's people wear. */
    static Optional<Genome> body(PlanetLevel level) {
        return bodies.get().computeIfAbsent(level.dimension().location().toString(), k -> level.recipe().character().people()
                .flatMap(pp -> PeopleLook.of(level.recipe(), pp, PartDataLoader.INSTANCE)));
    }

    static void register() {
        NeoForge.EVENT_BUS.addListener((EntityJoinLevelEvent e) -> {
            if (e.getLevel().isClientSide() || !(e.getEntity() instanceof CreatureEntity c)) return;
            Optional<Tag> t = tagOf(c);
            if (t.isEmpty() || ours.get().contains(c.getUUID()) || c.getServer() == null) return;
            if (!t.get().raider() && PlanetPeoples.liftedAway(c.getServer(), t.get().planet(), c.getUUID())) return; // set down from a ship
            e.setCanceled(true);
        });
        NeoForge.EVENT_BUS.addListener(PeopleMembers::died);
        NeoForge.EVENT_BUS.addListener(PeopleMembers::struck);
        NeoForge.EVENT_BUS.addListener((ServerStoppingEvent e) -> {
            shown.get().clear();
            raiders.get().clear();
            ours.get().clear();
            answers.get().clear();
            raidUntil.get().clear();
            bodies.get().clear();
        });
    }

    static String key(String planet, int camp) {
        return planet + "#" + camp;
    }

    /** The settlement a camp's members belong to: nobody commands them. */
    static UUID settlement(String planet, int camp) {
        return UUID.nameUUIDFromBytes(("people:" + key(planet, camp)).getBytes(StandardCharsets.UTF_8));
    }

    public static Optional<Tag> tagOf(Entity e) {
        CompoundTag d = e.getPersistentData();
        if (!d.contains(TAG)) return Optional.empty();
        CompoundTag t = d.getCompound(TAG);
        return Optional.of(new Tag(t.getString(T_PLANET), t.getInt(T_CAMP), t.getBoolean(T_CHIEF), t.getBoolean(T_RAIDER)));
    }

    /** Whether this is one of a planet's people, of a camp or a city. */
    public static boolean isMember(Entity e) {
        return e.getPersistentData().contains(TAG) || PlanetCitizens.isCitizen(e);
    }

    /** No longer one of them: a wild creature from now on. */
    static void untag(CreatureEntity c) {
        c.getPersistentData().remove(TAG);
        c.setGroupOwner(null);
        c.setCustomName(null);
        c.clearRestriction();
        c.refreshBelonging();
    }

    /** It leaves the view without counting as lost (lifted away). */
    static void forget(CreatureEntity c) {
        ours.get().remove(c.getUUID());
        for (List<UUID> l : shown.get().values()) l.remove(c.getUUID());
    }

    // ---- each second, for one camp ----------------------------------------------------------------------------

    static void tick(PlanetLevel level, PlanetPeople p, Camp c, double near, List<PeopleSim.Event> events) {
        String key = key(p.planet(), c.index());
        boolean active = shown.get().containsKey(key);
        if (!PlanetPeoples.on() || near > (active ? PeopleRules.HIDE : PeopleRules.SHOW) || !PlanetPeoples.loaded(level, c)) {
            if (active) hide(level.getServer(), key);
            return;
        }
        BlockPos fire = PlanetPeoples.fire(level, c);
        show(level, p, c, fire);
        for (PeopleSim.Event ev : events)
            if (ev.kind() == PeopleSim.Event.Kind.RAID && ev.other() == c.index()) raid(level, p, p.camps().get(ev.camp()), c, fire);
        behave(level, p, c, fire);
        guard(level, c, key, fire);
    }

    static void show(PlanetLevel level, PlanetPeople p, Camp c, BlockPos fire) {
        MinecraftServer server = level.getServer();
        String key = key(p.planet(), c.index());
        List<UUID> list = shown.get().computeIfAbsent(key, k -> new ArrayList<>());
        list.removeIf(id -> !(level.getEntity(id) instanceof CreatureEntity m) || !m.isAlive());
        boolean chiefShown = false;
        int others = 0;
        for (UUID id : list) {
            if (level.getEntity(id) instanceof CreatureEntity m && tagOf(m).map(Tag::chief).orElse(false)) chiefShown = true;
            else others++;
        }
        boolean chiefWell = c.chiefDownUntil() <= WorldClock.day(server);
        int want = Math.min(PeopleRules.SHOWN, c.population());
        int wantOthers = want - (chiefWell ? 1 : 0);
        if (!chiefShown && chiefWell && want > 0 && spawn(level, p, c, fire, true, false) != null) chiefShown = true;
        for (int i = others; i < wantOthers; i++) if (spawn(level, p, c, fire, false, false) == null) break;
        // More shown than the camp has now (members lost while away): the extras go into the huts.
        int shownNow = list.size();
        for (int i = list.size() - 1; i >= 0 && shownNow > want; i--) {
            Entity e = level.getEntity(list.get(i));
            if (e != null && tagOf(e).map(Tag::chief).orElse(false) && chiefWell) continue;
            ours.get().remove(list.get(i));
            if (e != null) e.discard();
            list.remove(i);
            shownNow--;
        }
    }

    @Nullable
    static CreatureEntity spawn(PlanetLevel level, PlanetPeople p, Camp c, BlockPos fire, boolean chief, boolean raider) {
        Optional<Genome> body = body(level);
        if (body.isEmpty()) return null;
        RandomSource rng = level.getRandom();
        int x = fire.getX() + rng.nextInt(13) - 6, z = fire.getZ() + rng.nextInt(13) - 6;
        if (Math.abs(x - fire.getX()) <= 2 && Math.abs(z - fire.getZ()) <= 2) x += 4; // never in the fire
        return place(level, p, c, body.get(), x, z, fire.getY() + 1, chief, raider);
    }

    @Nullable
    private static CreatureEntity place(PlanetLevel level, PlanetPeople p, Camp c, Genome body, int x, int z, int nearY, boolean chief, boolean raider) {
        if (!level.isLoaded(new BlockPos(x, 0, z))) return null;
        int y = Rivals.standY(level, x, z, nearY);
        CreatureEntity m = Primordia.CREATURE.get().create(level);
        if (m == null) return null;
        m.moveTo(x + 0.5, y, z + 0.5, level.getRandom().nextFloat() * 360f, 0);
        m.finalizeSpawn(level, level.getCurrentDifficultyAt(m.blockPosition()), MobSpawnType.EVENT, null);
        m.setGenome(body);
        m.setGroupOwner(Owner.settlement(settlement(p.planet(), c.index())));
        m.setPersistenceRequired();
        CompoundTag t = new CompoundTag();
        t.putString(T_PLANET, p.planet());
        t.putInt(T_CAMP, c.index());
        if (chief) t.putBoolean(T_CHIEF, true);
        if (raider) t.putBoolean(T_RAIDER, true);
        m.getPersistentData().put(TAG, t);
        m.refreshBelonging();
        if (chief) m.setCustomName(Notify.text("voyage.people.chief", c.name()).withStyle(ChatFormatting.GOLD));
        // One outfit piece, the same for the whole camp: its look.
        var piece = Outfits.pieces().get(Math.floorMod(c.index() + (int) p.seed(), Outfits.pieces().size())).get();
        EquipmentSlot slot = piece instanceof ArmorItem a ? a.getEquipmentSlot() : EquipmentSlot.HEAD;
        m.setItemSlot(slot, new ItemStack(piece));
        m.setDropChance(slot, 0f);
        if (!raider) m.restrictTo(new BlockPos(c.x(), y, c.z()), WANDER);
        ours.get().add(m.getUUID());
        if (!level.addFreshEntity(m)) {
            ours.get().remove(m.getUUID());
            return null;
        }
        if (raider) raiders.get().computeIfAbsent(key(p.planet(), c.index()), k -> new ArrayList<>()).add(m.getUUID());
        else shown.get().computeIfAbsent(key(p.planet(), c.index()), k -> new ArrayList<>()).add(m.getUUID());
        return m;
    }

    static void hide(MinecraftServer server, String key) {
        for (Map<String, List<UUID>> from : List.of(shown.get(), raiders.get())) {
            for (UUID id : from.getOrDefault(key, List.of())) {
                ours.get().remove(id);
                Entity e = find(server, id);
                if (e != null) e.discard();
            }
            from.remove(key);
        }
        answers.get().remove(key);
    }

    private static List<CreatureEntity> members(ServerLevel level, String key) {
        List<CreatureEntity> out = new ArrayList<>();
        for (UUID id : shown.get().getOrDefault(key, List.of())) if (level.getEntity(id) instanceof CreatureEntity m && m.isAlive()) out.add(m);
        return out;
    }

    // ---- daily life -------------------------------------------------------------------------------------------

    static void behave(PlanetLevel level, PlanetPeople p, Camp c, BlockPos fire) {
        String key = key(p.planet(), c.index());
        long now = level.getGameTime();
        List<CreatureEntity> all = members(level, key);
        Answer a = answers.get().get(key);
        if (a != null && now > a.until()) {
            answers.get().remove(key);
            a = null;
        }
        if (a != null && level.getEntity(a.ship()) instanceof ShipEntity ship) {
            answer(level, c, all, ship, a, now);
            return;
        }
        boolean night = level.isNight();
        for (int i = 0; i < all.size(); i++) {
            CreatureEntity m = all.get(i);
            if (m.getTarget() != null) continue;
            boolean chief = tagOf(m).map(Tag::chief).orElse(false);
            if (night) {
                // At the fire: sitting round it, a place each.
                if (now % 200 == i * 7 % 200 || m.getNavigation().isDone() && m.distanceToSqr(Vec3.atCenterOf(fire)) > (SIT + 2) * (SIT + 2)) {
                    double ang = (i + 0.5) * 2 * Math.PI / Math.max(1, all.size());
                    m.getNavigation().moveTo(fire.getX() + 0.5 + Math.cos(ang) * SIT, fire.getY() + 1, fire.getZ() + 0.5 + Math.sin(ang) * SIT, 0.8);
                }
            } else if (!chief && i >= 1 && i <= 3 && c.population() >= PeopleRules.FLOOR + 3 && !level.recipe().life().isNone()) {
                // A hunting party of three goes out after the planet's herds, a new way every two minutes.
                double ang = (now / 2400 + c.index()) * 2.4;
                int hx = c.x() + (int) Math.round(Math.cos(ang) * HUNT_OUT), hz = c.z() + (int) Math.round(Math.sin(ang) * HUNT_OUT);
                m.restrictTo(new BlockPos(hx, fire.getY(), hz), 8);
                if (m.getNavigation().isDone() && m.distanceToSqr(hx + 0.5, m.getY(), hz + 0.5) > 64) m.getNavigation().moveTo(hx + 0.5, fire.getY() + 1, hz + 0.5, 0.9);
            } else {
                m.restrictTo(new BlockPos(c.x(), fire.getY(), c.z()), chief ? 6 : WANDER);
            }
        }
        // A party: their own music at the fire.
        if (night && c.food() > 2 * c.population() && now % 160 < PlanetPeoples.PERIOD && !all.isEmpty())
            RivalMusic.phrase(level, Vec3.atCenterOf(fire).add(0, 0.5, 0), MusicRules.Instrument.values()[(int) (now / 160 % MusicRules.Instrument.values().length)], 0.9f);
    }

    // ---- a ship comes down ------------------------------------------------------------------------------------

    /** A ship of {@code how}'s team has just come down near a camp: the camp answers it for a while. */
    static void landed(ServerLevel level, Camp c, ShipEntity ship, Camp.Meeting how) {
        String key = key(level.dimension().location().toString(), c.index());
        answers.get().put(key, new Answer(ship.getUUID(), PlanetPeoples.team(level.getServer(), ship.owner()), how, level.getGameTime() + ANSWER));
        if (how == Camp.Meeting.AWE) {
            // Food laid at the ramp.
            Vec3 at = ship.position().add(ship.getLookAngle().multiply(1, 0, 1).normalize().scale(ship.getBbWidth() / 2 + 1.5));
            ItemEntity food = new ItemEntity(level, at.x, ship.getY() + 0.5, at.z, new ItemStack(Items.SWEET_BERRIES, 3));
            level.addFreshEntity(food);
        }
    }

    private static void answer(ServerLevel level, Camp c, List<CreatureEntity> all, ShipEntity ship, Answer a, long now) {
        for (int i = 0; i < all.size(); i++) {
            CreatureEntity m = all.get(i);
            boolean chief = tagOf(m).map(Tag::chief).orElse(false);
            switch (a.how()) {
                case AWE -> {
                    // They gather under the ship and bow to it.
                    m.restrictTo(ship.blockPosition(), 12);
                    double ang = (i + 0.5) * 2 * Math.PI / Math.max(1, all.size()), r = ship.getBbWidth() / 2 + 3;
                    if (m.distanceToSqr(ship) > (r + 2) * (r + 2)) m.getNavigation().moveTo(ship.getX() + Math.cos(ang) * r, ship.getY(), ship.getZ() + Math.sin(ang) * r, 0.9);
                    else {
                        m.getNavigation().stop();
                        m.getLookControl().setLookAt(ship.getX(), ship.getY() + ship.getBbHeight() * 0.3, ship.getZ());
                    }
                }
                case FEAR -> {
                    // They run for the huts; the chief watches from its door.
                    m.restrictTo(new BlockPos(c.x(), m.getBlockY(), c.z()), 9);
                    double ang = (i * 1.3 + c.turn()) % (2 * Math.PI);
                    double r = chief ? 6 : 8;
                    m.getNavigation().moveTo(c.x() + 0.5 + Math.cos(ang) * r, m.getY(), c.z() + 0.5 + Math.sin(ang) * r, 1.3);
                    if (chief) m.getLookControl().setLookAt(ship);
                }
                case SPEARS -> {
                    if (chief || m.distanceTo(ship) > 32 || (now + i * 13) % 60 >= PlanetPeoples.PERIOD) continue;
                    m.getLookControl().setLookAt(ship);
                    ServerPlayer walked = walkedOut(level, ship, a.team());
                    if (walked != null) ThrownSpear.launch(m, walked, SPEAR);
                    else ThrownSpear.harmless(m, ship);
                }
            }
        }
    }

    /** Someone of that team who stands outside the ship near it, to throw at. */
    @Nullable
    private static ServerPlayer walkedOut(ServerLevel level, ShipEntity ship, String team) {
        for (ServerPlayer p : level.players())
            if (!p.gameMode.isCreative() && !p.isSpectator() && p.getVehicle() != ship && p.distanceTo(ship) < 16 && PlanetPeoples.team(level.getServer(), p.getUUID()).equals(team)) return p;
        return null;
    }

    // ---- fights -----------------------------------------------------------------------------------------------

    /**
     * Guards turn on the planet's hunters that go after one of them, and those hunters do go after them: a hungry one
     * near the camp now and then takes a member for prey. A raid party walks in to the fire and fights there.
     */
    static void guard(PlanetLevel level, Camp c, String key, BlockPos fire) {
        List<CreatureEntity> all = members(level, key);
        if (all.isEmpty()) return;
        AABB box = new AABB(fire).inflate(32);
        for (CreatureEntity wild : level.getEntitiesOfClass(CreatureEntity.class, box, w -> w.isAlive() && !isMember(w) && !w.isTame() && w.groupOwner().isEmpty())) {
            boolean hunter = wild.isApex() || wild.diet() == Diet.CARNIVORE;
            if (hunter && wild.getTarget() == null && level.getRandom().nextInt(30) == 0) wild.setTarget(all.get(level.getRandom().nextInt(all.size())));
            if (wild.getTarget() != null && isMember(wild.getTarget())) callGuards(all, wild);
        }
        // A raid party walks in to the fire, fights there, and goes home after a while.
        List<UUID> party = raiders.get().getOrDefault(key, List.of());
        Long until = raidUntil.get().get(key);
        if (party.isEmpty()) return;
        boolean over = until == null || level.getGameTime() > until;
        for (UUID id : List.copyOf(party)) {
            if (!(level.getEntity(id) instanceof CreatureEntity r) || !r.isAlive()) {
                party.remove(id);
                continue;
            }
            if (over) {
                ours.get().remove(id);
                r.discard();
                party.remove(id);
            } else if (r.distanceToSqr(Vec3.atCenterOf(fire)) > 64) {
                if (r.getNavigation().isDone()) r.getNavigation().moveTo(fire.getX() + 0.5, fire.getY() + 1, fire.getZ() + 0.5, 1.0);
            } else if (r.getTarget() == null) {
                CreatureEntity foe = all.get(level.getRandom().nextInt(all.size()));
                r.setTarget(foe);
                if (foe.getTarget() == null) foe.setTarget(r);
            }
        }
        if (party.isEmpty()) raidUntil.get().remove(key);
    }

    private static void callGuards(List<CreatureEntity> all, LivingEntity foe) {
        for (CreatureEntity m : all) if (m.getTarget() == null && !tagOf(m).map(Tag::chief).orElse(false)) m.setTarget(foe);
    }

    /** A feud's raid on this camp, seen: a party of the raiding camp walks in from its side. */
    static void raid(PlanetLevel level, PlanetPeople p, Camp from, Camp to, BlockPos fire) {
        String key = key(p.planet(), to.index());
        if (!raiders.get().getOrDefault(key, List.of()).isEmpty()) return;
        double dx = from.x() - to.x(), dz = from.z() - to.z(), d = Math.max(1, Math.hypot(dx, dz));
        int sx = to.x() + (int) Math.round(dx / d * 40), sz = to.z() + (int) Math.round(dz / d * 40);
        Optional<Genome> body = body(level);
        if (body.isEmpty()) return;
        for (int i = 0; i < dev.primordia.core.galaxy.people.PeopleSim.RAID_PARTY; i++) {
            CreatureEntity r = place(level, p, to, body.get(), sx + i % 2 * 2, sz + i / 2 * 2, fire.getY() + 1, false, true);
            if (r != null) r.getNavigation().moveTo(fire.getX() + 0.5, fire.getY() + 1, fire.getZ() + 0.5, 1.0);
        }
        raidUntil.get().put(key, level.getGameTime() + RAID_STAY);
    }

    /** Someone struck a member: the others defend it. */
    static void struck(LivingIncomingDamageEvent e) {
        if (!(e.getEntity() instanceof CreatureEntity c) || c.level().isClientSide()) return;
        Optional<Tag> t = tagOf(c);
        if (t.isEmpty() || !(e.getSource().getEntity() instanceof LivingEntity by) || by == c) return;
        Optional<Tag> theirs = tagOf(by);
        if (theirs.isPresent() && theirs.get().planet().equals(t.get().planet()) && theirs.get().camp() == t.get().camp() && theirs.get().raider() == t.get().raider()) return;
        if (by instanceof ServerPlayer p && (p.gameMode.isCreative() || p.isSpectator())) return;
        String key = key(t.get().planet(), t.get().camp());
        if (t.get().raider()) return; // raiders fight for themselves
        if (c.level() instanceof ServerLevel level) {
            callGuards(members(level, key), by);
            // Struck back: spears keep flying at that team a minute more.
            Answer a = answers.get().get(key);
            if (a != null && a.how() == Camp.Meeting.SPEARS && by instanceof ServerPlayer p && PlanetPeoples.team(level.getServer(), p.getUUID()).equals(a.team()))
                answers.get().put(key, new Answer(a.ship(), a.team(), a.how(), level.getGameTime() + PeopleRules.SPEARS_CALM * 20L));
        }
    }

    /** A member died. One of a camp is one fewer, never below the floor; a raider or a stray changes nothing. */
    static void died(LivingDeathEvent e) {
        if (e.getEntity().level().isClientSide() || !(e.getEntity() instanceof CreatureEntity c) || c.getServer() == null) return;
        Optional<Tag> t = tagOf(c);
        if (t.isEmpty() || !ours.get().remove(c.getUUID())) return;
        String key = key(t.get().planet(), t.get().camp());
        Optional.ofNullable(shown.get().get(key)).ifPresent(l -> l.remove(c.getUUID()));
        Optional.ofNullable(raiders.get().get(key)).ifPresent(l -> l.remove(c.getUUID()));
        if (t.get().raider()) return;
        long day = WorldClock.day(c.getServer());
        PlanetPeoples.edit(c.getServer(), t.get().planet(), t.get().camp(), x -> {
            Camp y = x.withPopulation(Math.max(PeopleRules.FLOOR, x.population() - 1));
            if (!t.get().chief()) return y;
            return new Camp(y.index(), y.x(), y.z(), y.turn(), y.name(), y.trait(), y.room(), y.population(), y.food(), y.huts(), y.tools(),
                    day + 1, y.built(), y.hungry(), y.lifted(), y.met(), y.seen(), y.memories());
        });
    }

    @Nullable
    static Entity find(MinecraftServer server, UUID id) {
        for (ServerLevel l : server.getAllLevels()) {
            Entity e = l.getEntity(id);
            if (e != null) return e;
        }
        return null;
    }

    // ---- for tests --------------------------------------------------------------------------------------------

    public static List<CreatureEntity> forTestsShown(ServerLevel level, String planet, int camp) {
        return members(level, key(planet, camp));
    }
}
