package dev.primordia.neoforge.voyage;

import dev.primordia.api.event.DeedEvent;
import dev.primordia.api.event.SpecimenEvent;
import dev.primordia.core.claim.ClaimAction;
import dev.primordia.core.companion.Order;
import dev.primordia.core.voyage.ShipPart;
import dev.primordia.core.voyage.SpecimenRules;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.PrimordiaConfig;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.claim.Claims;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.nest.CreatureStorage;
import dev.primordia.neoforge.network.Net;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.ambient.AmbientCreature;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.animal.WaterAnimal;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.npc.AbstractVillager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.Tags;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * The Lift beam and what it carries ({@link SpecimenRules}). A lifted creature becomes a specimen: the whole saved
 * creature, kept on the ship's record ({@code Voyage.Data}), so it survives a jump, a recall, a restart and the loss of
 * the ship. It keeps its UUID, so journal entries still point at it.
 */
public final class Specimens {
    private Specimens() {}

    /** A creature aboard: its id and name, the bay slots it takes, the planet it was lifted from ("" at home), and the saved creature. */
    public record Specimen(UUID id, String name, int slots, String from, CompoundTag entity) {
        CompoundTag write() {
            CompoundTag t = new CompoundTag();
            t.putUUID("Id", id);
            t.putString("Name", name);
            t.putInt("Slots", slots);
            t.putString("From", from);
            t.put("Entity", entity.copy());
            return t;
        }

        static Specimen read(CompoundTag t) {
            return new Specimen(t.getUUID("Id"), t.getString("Name"), t.getInt("Slots"), t.getString("From"), t.getCompound("Entity"));
        }
    }

    @Nullable public static Boolean forTestsVillagers;

    public static void forTestsForget(ShipEntity ship, UUID creature) {
        Voyage.Data.get(((ServerLevel) ship.level()).getServer()).takeSpecimen(ship.owner(), creature);
    }

    public static List<Specimen> aboard(ShipEntity ship) {
        return ship.level() instanceof ServerLevel level && ShipTools.record(ship).isPresent()
                ? Voyage.Data.get(level.getServer()).specimens(ship.owner()) : List.of();
    }

    /** The bay slots the creatures aboard take up. */
    static int used(ShipEntity ship) {
        return SpecimenRules.used(aboard(ship).stream().map(Specimen::slots).toList());
    }

    static int stacks(ShipEntity ship) {
        int n = 0;
        for (int i = 0; i < ship.bay().getContainerSize(); i++) if (!ship.bay().getItem(i).isEmpty()) n++;
        return n;
    }

    static boolean fits(ShipEntity ship, int slots) {
        boolean deep = ship.owner() != null && ship.level() instanceof ServerLevel sl && Deeds.holds(sl.getServer(), ship.owner(), dev.primordia.core.voyage.StagePower.SPEED_DEMON);
        return SpecimenRules.fits(ship.stats().rows() * 9 + (deep ? dev.primordia.core.voyage.StagePower.DEEP_BAY_SLOTS : 0), ship.stats().pens(), used(ship), stacks(ship), slots);
    }

    @Nullable
    private static String planet(ServerLevel level) {
        return Planets.entryAt(level).map(java.util.Map.Entry::getKey).orElse(null);
    }

    // ---- lifting ----------------------------------------------------------------------------------------------

    /**
     * Whether the beam may take this: wild creatures, the crew member's or the ship owner's own pack, Minecraft's animals
     * and loose items; villagers only by the server's option. Never players, bosses, planet apexes, another player's or a
     * tribe's creatures, or anything on land that is protected from them.
     */
    public static boolean mayLift(ServerPlayer p, ShipEntity ship, Entity e) {
        if (!e.isAlive() || e.isPassenger() || e.isVehicle()) return false;
        if (e instanceof ItemEntity) return Claims.may(p, e.level().dimension(), e.blockPosition(), ClaimAction.OPEN_CONTAINERS);
        if (!Sanctuaries.mayLift(p, e)) return false;
        if (!(e instanceof Mob mob) || mob.getType().is(Tags.EntityTypes.BOSSES)) return false;
        if (mob instanceof CreatureEntity c) {
            // One of a planet's people may be lifted (Spore's abduction); their camp remembers who did it.
            if (dev.primordia.neoforge.voyage.people.PeopleMembers.isMember(c)) return dev.primordia.neoforge.voyage.people.PlanetPeoples.liftable(c, p) && !c.isDowned();
            if (c.groupOwner().isPresent() || c.isApex() || c.roams() || c.isDowned()) return false;
        } else if (mob instanceof AbstractVillager) {
            if (!(forTestsVillagers != null ? forTestsVillagers : PrimordiaConfig.get(PrimordiaConfig.SHIP_LIFTS_VILLAGERS))) return false;
        } else if (!(mob instanceof Animal || mob instanceof WaterAnimal || mob instanceof AmbientCreature)) return false;
        if (mob instanceof OwnableEntity o && o.getOwnerUUID() != null) {
            return o.getOwnerUUID().equals(p.getUUID()) || o.getOwnerUUID().equals(ship.owner());
        }
        return Claims.may(p, mob.level().dimension(), mob.blockPosition(), ClaimAction.HURT_ANIMALS);
    }

    /** Says why the beam leaves the creature under it, if it is one a neighbour's planet level stands on. Whether it did. */
    static boolean saysWhy(ServerPlayer p, ShipEntity ship) {
        if (under(p, ship, e -> e instanceof LivingEntity l && Climates.holdsLevel(p, l)) == null) return false;
        Notify.bar(p, Notify.Tone.NOTE, "voyage.tool.lift.neighbours");
        return true;
    }

    /** How far down the beam works, with the power the tools have now. */
    private static double reach(ShipEntity ship) {
        return SpecimenRules.REACH * ship.powered().range();
    }

    /** The nearest thing straight under the beam that the beam may take and can see, or null. */
    @Nullable
    static Entity under(ServerPlayer p, ShipEntity ship) {
        return under(p, ship, e -> !(e instanceof LivingEntity l && Climates.holdsLevel(p, l)));
    }

    @Nullable
    private static Entity under(ServerPlayer p, ShipEntity ship, java.util.function.Predicate<Entity> which) {
        double r = SpecimenRules.COLUMN;
        Vec3 from = ship.muzzle(ShipPart.LIFT_BEAM);
        AABB column = new AABB(from.x - r, ship.getY() - reach(ship), from.z - r, from.x + r, ship.getY() + 0.5, from.z + r);
        Entity best = null;
        double near = Double.MAX_VALUE;
        for (Entity e : ship.level().getEntities(ship, column, e -> !ship.hasPassenger(e) && mayLift(p, ship, e) && which.test(e))) {
            double d = e.distanceToSqr(from);
            if (d < near && clear(ship, e)) {
                near = d;
                best = e;
            }
        }
        return best;
    }

    private static boolean clear(ShipEntity ship, Entity e) {
        return ship.level().clip(new ClipContext(ship.muzzle(ShipPart.LIFT_BEAM), e.getBoundingBox().getCenter(),
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, ship)).getType() == HitResult.Type.MISS;
    }

    /** What the beam would take hold of now, or null. */
    @Nullable
    public static Entity forTestsUnder(ServerPlayer p, ShipEntity ship) {
        return under(p, ship);
    }

    /** One tick of the beam on what it has hold of. False when it is aboard, gone, or won't fit. */
    static boolean pull(ServerPlayer p, ShipEntity ship, ShipTools.Held h) {
        Entity t = h.target;
        ServerLevel level = (ServerLevel) ship.level();
        if (t == null || t.level() != level || !mayLift(p, ship, t)) return false;
        Vec3 from = ship.muzzle(ShipPart.LIFT_BEAM), to = from.subtract(t.position());
        if (to.length() > reach(ship) + 8) return false;
        if (level.getGameTime() % 2 == 0) Voids.trail(level, from, t.getBoundingBox().getCenter(), ShipTools.LIFT_TRAIL);
        if (to.horizontalDistance() < 2 && to.y < t.getBbHeight() + 1.2) {
            h.target = null;
            if (t instanceof LivingEntity l && Climates.holdsLevel(p, l)) { // another beam took one of its herd meanwhile
                Notify.bar(p, Notify.Tone.NOTE, "voyage.tool.lift.neighbours");
                drop(t);
                return false;
            }
            take(p, ship, t);
            return false;
        }
        Vec3 aim = to.normalize().scale(SpecimenRules.RISE);
        t.setDeltaMovement(aim.x + ship.getDeltaMovement().x, Math.max(0.1, aim.y + ship.getDeltaMovement().y), aim.z + ship.getDeltaMovement().z);
        t.hasImpulse = true;
        t.hurtMarked = true;
        t.resetFallDistance();
        return true;
    }

    /** Let go of on the way up: a creature floats down instead of falling. */
    static void drop(Entity e) {
        e.resetFallDistance();
        if (e instanceof LivingEntity l && l.isAlive()) l.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, 200, 0, true, false));
    }

    /** Into the bay: a stack is stowed, a creature becomes a specimen. False if there is no room. */
    static boolean take(ServerPlayer p, ShipEntity ship, Entity e) {
        ServerLevel level = (ServerLevel) ship.level();
        if (e instanceof ItemEntity it) {
            ItemStack left = ship.stow(it.getItem());
            if (left.isEmpty()) it.discard();
            else it.setItem(left);
            if (!left.isEmpty()) Notify.bar(p, Notify.Tone.NOTE, "voyage.tool.lift.full");
            return left.isEmpty();
        }
        if (Sicknesses.lifting(p, e)) return true; // a sick creature counts toward the cure and dies in the beam: it takes no room
        int slots = SpecimenRules.slots(e.getBbWidth(), e.getBbHeight());
        if (ShipTools.record(ship).isEmpty() || !fits(ship, slots)) {
            Notify.bar(p, Notify.Tone.NOTE, "voyage.tool.lift.no_room", e.getDisplayName(), slots);
            drop(e);
            return false;
        }
        if (e instanceof Mob m) m.dropLeash(true, true);
        if (e instanceof CreatureEntity c) {
            if (c.order() == Order.NEST) c.setOrder(Order.FOLLOW); // frees its Nest place, as storage does
            c.nameIfKept();
        }
        e.setDeltaMovement(Vec3.ZERO);
        Specimen s = stow(ship, e, slots, Objects.requireNonNullElse(planet(level), ""));
        if (s == null) return false;
        NeoForge.EVENT_BUS.post(new SpecimenEvent.Lifted(e, p, planet(level)));
        NeoForge.EVENT_BUS.post(new DeedEvent(p, DeedEvent.CREATURE_LIFTED, species(e)));
        e.discard();
        level.playSound(null, ship.blockPosition(), SoundEvents.BUNDLE_INSERT, SoundSource.PLAYERS, 1f, 0.7f);
        Notify.bar(p, Notify.Tone.NEWS, "voyage.tool.lift.aboard", s.name(), used(ship), ship.stats().room());
        return true;
    }

    /** Puts a creature on the ship's record, where there is room for it; null if it can't be saved. */
    @Nullable
    static Specimen stow(ShipEntity ship, Entity e, int slots, String from) {
        CompoundTag tag = new CompoundTag();
        if (!e.save(tag)) return null;
        Specimen s = new Specimen(e.getUUID(), e.getName().getString(), slots, from, tag);
        ship.packBay(slots);
        Voyage.Data.get(((ServerLevel) ship.level()).getServer()).addSpecimen(ship.owner(), s);
        ship.syncLoad(used(ship));
        return s;
    }

    // ---- setting down -----------------------------------------------------------------------------------------

    /** Sets the last creature lifted down on the ground under the ship. False if it can't go there. */
    static boolean setDown(ServerPlayer p, ShipEntity ship) {
        List<Specimen> all = aboard(ship);
        if (all.isEmpty()) {
            Notify.bar(p, Notify.Tone.NOTE, "voyage.tool.lift.empty");
            return false;
        }
        ServerLevel level = (ServerLevel) ship.level();
        Vec3 from = ship.muzzle(ShipPart.LIFT_BEAM);
        var ground = level.clip(new ClipContext(from, from.add(0, -reach(ship), 0), ClipContext.Block.COLLIDER, ClipContext.Fluid.ANY, ship));
        if (ground.getType() == HitResult.Type.MISS) {
            Notify.bar(p, Notify.Tone.NOTE, "voyage.tool.lift.too_high");
            return false;
        }
        if (!Claims.may(p, level.dimension(), BlockPos.containing(ground.getLocation()), ClaimAction.PLACE)) {
            Notify.bar(p, Notify.Tone.NOTE, "voyage.tool.lift.not_here");
            return false;
        }
        if (HomeLimits.siege(level, ground.getLocation())) {
            Notify.bar(p, Notify.Tone.NOTE, "voyage.tool.lift.siege");
            return false;
        }
        Specimen s = all.get(all.size() - 1);
        // Wild life of another planet has no place among the home world's, where others are still Creatures.
        if (!s.from().isEmpty() && HomeLimits.here(level) && !mine(p, s) && !Sculpting.ownLand(p, level, BlockPos.containing(ground.getLocation()))) {
            Notify.bar(p, Notify.Tone.NOTE, "voyage.tool.lift.stranger", s.name());
            return false;
        }
        Voyage.Data d = Voyage.Data.get(level.getServer());
        d.takeSpecimen(ship.owner(), s.id());
        Entity e = release(level, s, ground.getLocation(), p);
        if (e == null) { // its kind is gone (a removed mod): keep it aboard
            d.addSpecimen(ship.owner(), s);
            return false;
        }
        if (settles(level, s, e)) NeoForge.EVENT_BUS.post(new DeedEvent(p, DeedEvent.CREATURE_SETTLED, species(e)));
        ship.syncLoad(used(ship));
        Voids.trail(level, from, ground.getLocation(), ShipTools.LIFT_TRAIL);
        Notify.bar(p, Notify.Tone.NEWS, "voyage.tool.lift.set_down", s.name());
        return true;
    }

    /** What a badge knows a creature by: its species' id, or for Minecraft's animals their kind's. */
    static String species(Entity e) {
        return e instanceof CreatureEntity c && c.genome().isPresent() ? c.genome().get().id().toString() : EntityType.getKey(e.getType()).toString();
    }

    /** Whether a creature set down here has been brought to a planet that isn't its own: not where it was lifted, and not one its species lives on. */
    private static boolean settles(ServerLevel level, Specimen s, Entity e) {
        var here = Planets.entryAt(level);
        return here.isPresent() && !here.get().getKey().equals(s.from()) && !nativeHere(level, e);
    }

    /** Whether a creature's species is one of this planet's own. */
    private static boolean nativeHere(ServerLevel level, Entity e) {
        return Planets.entryAt(level).map(here -> PlanetLife.speciesIds(level, here.getValue()).contains(species(e))).orElse(false);
    }

    /** Puts a specimen back in the world, or null if it can't be made. */
    @Nullable
    private static Entity release(ServerLevel level, Specimen s, Vec3 at, @Nullable ServerPlayer by) {
        CompoundTag tag = s.entity().copy();
        // Never two creatures with one UUID: if one somehow still stands in the world, this one gets a new one.
        if (level.getEntity(s.id()) != null) tag.putUUID("UUID", UUID.randomUUID());
        Entity e = EntityType.loadEntityRecursive(tag, level, x -> {
            x.moveTo(at.x, at.y, at.z, x.getYRot(), 0);
            return x;
        });
        if (e == null) return null;
        e.resetFallDistance();
        Sicknesses.restock(level, species(e)); // a species lost to sickness lives there again once one is set down
        var full = Sanctuaries.mark(level, e, s.from(), nativeHere(level, e));
        if (!level.addFreshEntity(e)) return null;
        if (by != null && nativeHere(level, e)) Voyage.town(by).ifPresent(t -> Voyage.Data.get(level.getServer()).setDown(planet(level), species(e), t.id()));
        if (by != null) full.ifPresent(why -> Notify.chat(by, Notify.Tone.NOTE, "voyage.sanctuary.full." + why.name().toLowerCase(java.util.Locale.ROOT), s.name(),
                dev.primordia.core.voyage.Sanctuary.ROOM, dev.primordia.core.voyage.Sanctuary.ROOM_FOR_ONE));
        NeoForge.EVENT_BUS.post(new SpecimenEvent.Released(e, by, planet(level), false));
        return e;
    }

    // ---- the bay and creature Storage -------------------------------------------------------------------------

    /** Whether this player's own ship stands where creatures may pass between its bay and Storage: their pad or a colony. */
    static boolean mayTrade(ServerPlayer p, ShipEntity ship) {
        return p.getUUID().equals(ship.owner()) && ship.level() == p.level() && ship.distanceToHull(p.position()) < 64
                && RivalCities.townOf(p.server, p.getUUID()).map(t -> ShipTools.parkedHome(p.serverLevel(), ship, t)).orElse(false);
    }

    /** Opens the Specimens screen for the owner of a parked ship. */
    static boolean open(ServerPlayer p, ShipEntity ship) {
        if (!mayTrade(p, ship)) return false;
        CompoundTag t = new CompoundTag();
        ListTag aboard = new ListTag(), stored = new ListTag();
        for (Specimen s : aboard(ship)) {
            CompoundTag c = new CompoundTag();
            c.putUUID("Id", s.id());
            c.putString("Name", s.name());
            c.putInt("Slots", s.slots());
            c.putBoolean("Mine", mine(p, s));
            aboard.add(c);
        }
        CreatureStorage storage = CreatureStorage.get(p.server);
        storage.nameUnnamed(p.getUUID());
        for (CompoundTag s : storage.of(p.getUUID())) {
            CompoundTag c = new CompoundTag();
            c.putUUID("Id", s.getUUID("UUID"));
            c.putString("Name", s.getString(CreatureEntity.TAG_GIVEN_NAME));
            stored.add(c);
        }
        t.put("Aboard", aboard);
        t.put("Stored", stored);
        t.putInt("Used", used(ship) + stacks(ship));
        t.putInt("Slots", ship.stats().room());
        Net.send(p, new VoyagePayloads.SpecimenList(t));
        return true;
    }

    /** Storage holds only creatures their owner has befriended, so the beam is no way round befriending one. */
    private static boolean mine(ServerPlayer p, Specimen s) {
        return EntityType.by(s.entity()).filter(t -> t == Primordia.CREATURE.get()).isPresent()
                && s.entity().hasUUID("Owner") && s.entity().getUUID("Owner").equals(p.getUUID());
    }

    /** Moves one creature from the bay into its owner's Storage, or back aboard. */
    public static boolean move(ServerPlayer p, UUID creature, boolean toShip) {
        if (!(p.getVehicle() instanceof ShipEntity ship) || !mayTrade(p, ship)) return false;
        Voyage.Data d = Voyage.Data.get(p.server);
        CreatureStorage storage = CreatureStorage.get(p.server);
        String why = null;
        if (toShip) {
            CompoundTag tag = storage.take(p.getUUID(), creature);
            if (tag == null) return false;
            CompoundTag full = tag.copy();
            full.putString("id", EntityType.getKey(Primordia.CREATURE.get()).toString());
            CreatureEntity c = Primordia.CREATURE.get().create(p.serverLevel()); // only to measure it
            int slots = SpecimenRules.LARGE;
            if (c != null) {
                c.load(tag.copy());
                c.refreshDimensions();
                slots = SpecimenRules.slots(c.getBbWidth(), c.getBbHeight());
            }
            if (fits(ship, slots)) {
                ship.packBay(slots);
                String name = tag.getString(CreatureEntity.TAG_GIVEN_NAME);
                d.addSpecimen(p.getUUID(), new Specimen(creature, name, slots, Objects.requireNonNullElse(planet(p.serverLevel()), ""), full));
            } else {
                storage.add(p.getUUID(), tag, true);
                why = "voyage.specimens.no_room";
            }
        } else {
            Specimen s = d.specimens(p.getUUID()).stream().filter(x -> x.id().equals(creature)).findFirst().orElse(null);
            if (s == null) return false;
            if (!mine(p, s)) why = "voyage.specimens.wild";
            else if (!storage.hasRoom(p.getUUID())) why = "nest.creatures.storage_full";
            else {
                CompoundTag tag = s.entity().copy();
                tag.remove("id");
                storage.add(p.getUUID(), tag, false);
                d.takeSpecimen(p.getUUID(), creature);
            }
        }
        if (why != null) Notify.bar(p, Notify.Tone.NOTE, why);
        ship.syncLoad(used(ship));
        open(p, ship);
        return why == null;
    }

    // ---- for tests --------------------------------------------------------------------------------------------

    /** Puts a creature aboard as if it had been lifted on a planet. */
    public static void forTestsStow(ShipEntity ship, Entity e, String from) {
        stow(ship, e, 1, from);
    }

    public static boolean forTestsTake(ServerPlayer p, ShipEntity ship, Entity e) {
        return mayLift(p, ship, e) && take(p, ship, e);
    }

    public static String forTestsSpecies(Entity e) {
        return species(e);
    }

    public static boolean forTestsSetDown(ServerPlayer p, ShipEntity ship) {
        return setDown(p, ship);
    }
}
