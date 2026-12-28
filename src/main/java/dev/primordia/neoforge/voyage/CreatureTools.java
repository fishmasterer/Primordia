package dev.primordia.neoforge.voyage;

import dev.primordia.core.civ.Town;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.progress.StageGoals;
import dev.primordia.core.voyage.ShipPart;
import dev.primordia.core.voyage.Sanctuary;
import dev.primordia.core.voyage.SpeciesMaking;
import dev.primordia.core.voyage.SpecimenRules;
import dev.primordia.core.voyage.TerraRules;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.data.Evolution;
import dev.primordia.neoforge.data.EvolutionData;
import dev.primordia.neoforge.data.Journals;
import dev.primordia.neoforge.data.PartDataLoader;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.entity.Presets;
import dev.primordia.neoforge.network.Net;
import dev.primordia.neoforge.network.OpenEditorPayload;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import dev.primordia.neoforge.voyage.people.PeopleMembers;
import dev.primordia.neoforge.voyage.people.PlanetCitizens;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Spore's Supersizer, Species Eradicator, Creature Tweaker and Creature Creator, used from the ship. For many
 * players: a world holds one enlarged giant at a time and makes one a day, neither works on what another town holds,
 * and no species is ended on a world where another town has a colony.
 */
public final class CreatureTools {
    private CreatureTools() {}

    /** The giant last made on a world, the day it was made, and whether it has fallen since. */
    record Enlarged(UUID giant, long day, boolean dead) {}

    static void register() {
        NeoForge.EVENT_BUS.addListener((LivingDeathEvent e) -> {
            if (!(e.getEntity() instanceof CreatureEntity c) || !c.isGiant() || c.getServer() == null) return;
            Voyage.Data d = Voyage.Data.get(c.getServer());
            for (Map.Entry<String, Enlarged> x : d.enlarged.entrySet())
                if (x.getValue().giant().equals(c.getUUID())) {
                    x.setValue(new Enlarged(c.getUUID(), x.getValue().day(), true));
                    d.setDirty();
                }
        });
    }

    /** The wild creature a crew member looks at, or null, having said why. */
    @Nullable
    private static CreatureEntity wild(ServerPlayer p, ShipEntity ship, ShipPart part) {
        if (!(ShipTools.aim(p, ship, ship.design().tool(part).range()).target() instanceof CreatureEntity c)) return no(p, "voyage.creature_tool.aim");
        if (PeopleMembers.isMember(c) || PlanetCitizens.isCitizen(c) || c.groupOwner().isPresent()) return no(p, "voyage.creature_tool.people");
        if (c.isTame() || c.isApex() || c.isGiant() || c.roams() || c.genome().isEmpty()) return no(p, "voyage.creature_tool.not_wild");
        return ShipTools.mayTouch(p, ship, c) ? c : no(p, "voyage.creature_tool.held");
    }

    @Nullable
    private static CreatureEntity no(ServerPlayer p, String why) {
        Notify.bar(p, Notify.Tone.NOTE, why);
        return null;
    }

    /** Whether something stands in the land of another town's colony, or close to it. */
    private static boolean held(ServerLevel level, @Nullable UUID town, Entity at) {
        String dim = Voyage.dim(level);
        return Voyage.Data.get(level.getServer()).allOutposts().stream()
                .anyMatch(o -> o.dim().equals(dim) && !o.town().equals(town) && o.distanceSq((int) at.getX(), (int) at.getZ()) <= 4 * TerraRules.REACH * TerraRules.REACH);
    }

    /** A planet keeps no more than {@link Sanctuary#ROOM} brought creatures, and a giant would crowd them. */
    private static boolean full(ServerPlayer p) {
        Notify.bar(p, Notify.Tone.NOTE, "voyage.creature_tool.full", Sanctuary.ROOM, Sanctuary.ROOM_FOR_ONE);
        return false;
    }

    /** The Enlarger: this creature is a giant from now on. */
    static boolean enlarge(ServerPlayer p, ShipEntity ship) {
        CreatureEntity c = wild(p, ship, ShipPart.ENLARGER);
        if (c == null) return false;
        ServerLevel level = (ServerLevel) ship.level();
        UUID town = Voyage.town(p).map(Town::id).orElse(null);
        String dim = Voyage.dim(level);
        Voyage.Data d = Voyage.Data.get(level.getServer());
        if (held(level, town, c)) return no(p, "voyage.creature_tool.held") != null;
        if (Sanctuaries.full(level, c)) return full(p);
        Enlarged last = d.enlarged.get(dim);
        long today = WorldClock.day(level.getServer());
        if (last != null && (!last.dead() || last.day() == today)) {
            Notify.bar(p, Notify.Tone.NOTE, last.dead() ? "voyage.creature_tool.tomorrow" : "voyage.creature_tool.one");
            return false;
        }
        d.enlarged.put(dim, new Enlarged(c.getUUID(), today, false));
        d.setDirty();
        c.setRank(StageGoals.Rank.GIANT);
        level.sendParticles(ParticleTypes.TOTEM_OF_UNDYING, c.getX(), c.getY() + c.getBbHeight() / 2, c.getZ(), 80, c.getBbWidth() / 2, c.getBbHeight() / 2, c.getBbWidth() / 2, 0.3);
        level.playSound(null, c.blockPosition(), SoundEvents.BEACON_ACTIVATE, SoundSource.PLAYERS, 2, 0.6f);
        Notify.bar(p, Notify.Tone.NEWS, "voyage.creature_tool.enlarged", c.getName());
        return true;
    }

    /** The Species ender: this creature's species is gone from the planet, as one lost to sickness is. */
    static boolean end(ServerPlayer p, ShipEntity ship) {
        CreatureEntity c = wild(p, ship, ShipPart.SPECIES_ENDER);
        if (c == null) return false;
        ServerLevel level = (ServerLevel) ship.level();
        var at = Planets.entryAt(level).orElse(null);
        String species = c.genome().orElseThrow().id().toString();
        if (at == null || !PlanetLife.speciesIds(level, at.getValue()).contains(species)) return no(p, "voyage.creature_tool.not_native") != null;
        UUID town = Voyage.town(p).map(Town::id).orElse(null);
        if (Climates.colonies(level.getServer(), at.getKey()).stream().anyMatch(o -> !o.town().equals(town))) return no(p, "voyage.creature_tool.colony") != null;
        if (Sanctuaries.is(level.getServer(), at.getKey())) return no(p, "voyage.creature_tool.sanctuary") != null;
        if (Sicknesses.star(level.getServer(), at.getKey()).filter(s -> s.role() == dev.primordia.core.galaxy.Star.Role.HOME).isPresent()) return no(p, "voyage.creature_tool.home") != null;
        if (Voyage.Data.get(level.getServer()).setDown.getOrDefault(at.getKey() + "|" + species, java.util.Set.of()).stream().anyMatch(t -> !t.equals(town)))
            return no(p, "voyage.creature_tool.set_down") != null;
        String name = c.getName().getString();
        level.playSound(null, c.blockPosition(), SoundEvents.WITHER_DEATH, SoundSource.PLAYERS, 1, 1.4f);
        Sicknesses.end(level.getServer(), at.getKey(), species, town, p);
        Notify.newsAll(level.getServer(), town == null ? List.of(p.getUUID()) : Sicknesses.members(level.getServer(), java.util.Set.of(town.toString())), Notify.Tone.DANGER,
                "voyage.creature_tool.ended", p.getGameProfile().getName(), name, at.getValue().name());
        return true;
    }

    // ---- making a species ({@link SpeciesMaking}) --------------------------------------------------------------

    /** What someone was given to work on: with which tool, on which ship, and out of what. */
    private record Bench(UUID ship, ShipPart part, Genome from) {}

    private static final ServerScoped<Map<UUID, Bench>> benches = ServerScoped.perPlayer(HashMap::new); // memory-only: an editor left open is opened again

    /** The Species shaper and maker: the editor opens on what there is to work on. Nothing is used up until it is saved. */
    static boolean design(ServerPlayer p, ShipEntity ship, ShipPart part) {
        if (held((ServerLevel) ship.level(), Voyage.town(p).map(Town::id).orElse(null), ship)) return no(p, "voyage.creature_tool.held") != null;
        Genome from = part == ShipPart.SPECIES_MAKER ? Presets.ALL.get("starter").apply(p.getUUID()) : model(p, ship);
        if (from == null) return false;
        if (SpeciesMaking.fit(SpecimenRules.SMALL, n -> Specimens.fits(ship, n)) == 0) return no(p, "voyage.creature_tool.no_bay") != null;
        benches.get().put(p.getUUID(), new Bench(ship.getUUID(), part, from));
        Net.send(p, new OpenEditorPayload(ship.getId(), Optional.of(from)));
        return false;
    }

    /** The species the shaper works on: that of the creature looked at, or else of the last one lifted. */
    @Nullable
    private static Genome model(ServerPlayer p, ShipEntity ship) {
        if (ShipTools.aim(p, ship, ship.design().tool(ShipPart.SPECIES_SHAPER).range()).target() instanceof CreatureEntity c) {
            if (PeopleMembers.isMember(c) || PlanetCitizens.isCitizen(c) || c.groupOwner().isPresent()) { no(p, "voyage.creature_tool.people"); return null; }
            Genome g = c.genome().orElse(null);
            if (g == null || c.isTame() && !c.isOwnedBy(p)) { no(p, "voyage.creature_tool.not_wild"); return null; }
            if (!Journals.get(p).hasMet(g.id().toString()) && !c.isOwnedBy(p)) { no(p, "voyage.creature_tool.not_met"); return null; }
            return g;
        }
        List<Specimens.Specimen> aboard = Specimens.aboard(ship);
        for (int i = aboard.size() - 1; i >= 0; i--)
            if (EntityType.loadEntityRecursive(aboard.get(i).entity().copy(), ship.level(), e -> e) instanceof CreatureEntity c && c.genome().isPresent()
                    && !PeopleMembers.isMember(c) && !PlanetCitizens.isCitizen(c)) return c.genome().get();
        no(p, "voyage.creature_tool.aim_met");
        return null;
    }

    /** The editor was saved: the species is checked again, made, and as many as fit go into the hold. */
    public static boolean make(ServerPlayer p, ShipEntity ship, Genome wanted) {
        Bench b = benches.get().get(p.getUUID());
        if (b == null || p.getVehicle() != ship || !b.ship().equals(ship.getUUID()) || !ship.design().belt().contains(b.part()) || ShipTools.record(ship).isEmpty()) return false;
        if (ShipTools.refusal(p, ship, b.part()).isPresent()) return no(p, "voyage.creature_tool.not_ready") != null;
        if (held((ServerLevel) ship.level(), Voyage.town(p).map(Town::id).orElse(null), ship)) return no(p, "voyage.creature_tool.held") != null;
        EvolutionData data = Evolution.get(p);
        var problems = SpeciesMaking.problems(b.from(), wanted, PartDataLoader.INSTANCE, SpeciesMaking.context(data.unlockedParts(), b.from(), data.complexityCap()));
        if (!problems.isEmpty()) {
            p.displayClientMessage(Component.literal(problems.get(0).message()), true);
            return false;
        }
        Genome made = SpeciesMaking.made(b.from(), wanted, UUID.randomUUID(), p.getUUID());
        ServerLevel level = (ServerLevel) ship.level();
        CreatureEntity first = creature(level, ship, made);
        int slots = SpecimenRules.slots(first.getBbWidth(), first.getBbHeight());
        int n = SpeciesMaking.fit(slots, x -> Specimens.fits(ship, x));
        if (n == 0) {
            Notify.bar(p, Notify.Tone.NOTE, "voyage.tool.lift.no_room", made.name(), slots);
            return false;
        }
        for (int i = 0; i < n; i++) Specimens.stow(ship, i == 0 ? first : creature(level, ship, made), slots, "");
        benches.get().remove(p.getUUID());
        Journals.met(p, made.id().toString(), made.name());
        ShipTools.spend(ship, b.part());
        level.playSound(null, ship.blockPosition(), SoundEvents.TURTLE_EGG_HATCH, SoundSource.PLAYERS, 1.5f, 0.8f);
        Notify.bar(p, Notify.Tone.NEWS, "voyage.creature_tool.made", made.name(), n);
        return true;
    }

    private static CreatureEntity creature(ServerLevel level, ShipEntity ship, Genome g) {
        CreatureEntity c = Primordia.CREATURE.get().create(level);
        c.setGenome(g);
        c.moveTo(ship.getX(), ship.getY(), ship.getZ(), 0, 0);
        return c;
    }

    // ---- for tests --------------------------------------------------------------------------------------------

    /** As if a town had set a species of this planet down there again; none forgets them all. */
    public static void forTestsSetDown(net.minecraft.server.MinecraftServer server, String planet, String species, @Nullable UUID town) {
        if (town == null) Voyage.Data.get(server).setDown.remove(planet + "|" + species);
        else Voyage.Data.get(server).setDown(planet, species, town);
    }

    public static boolean forTestsForget(net.minecraft.server.MinecraftServer server, String dim) {
        return Voyage.Data.get(server).enlarged.remove(dim) != null;
    }
}
