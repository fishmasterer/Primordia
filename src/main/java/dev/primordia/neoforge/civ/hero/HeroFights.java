package dev.primordia.neoforge.civ.hero;

import dev.primordia.core.civ.hero.Hero;
import dev.primordia.core.civ.hero.HeroRules;
import dev.primordia.core.civ.war.Party;
import dev.primordia.core.civ.war.Squad;
import dev.primordia.core.skill.Skill;
import dev.primordia.neoforge.civ.field.FieldForce;
import dev.primordia.neoforge.civ.war.Armies;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.nest.CreatureStorage;
import dev.primordia.neoforge.nest.Fainting;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Heroes on a battlefield (docs/heroes.md, "On a battlefield"). Their own creature stays where it is, or in Storage; a copy of it
 * fights, known by the hero's id, so that their skills and their own weapon count and what they learn is theirs. Whoever is
 * knocked out there is hurt for a day once their player is back.
 */
public final class HeroFights {
    private HeroFights() {}

    /** Those who came to a player's battle with them. */
    private static final ServerScoped<Map<UUID, Set<UUID>>> ALONG = ServerScoped.of(HashMap::new); // memory-only: a battle ends with the server
    /** Those who were knocked out in one, and whose own creature doesn't know yet. */
    private static final ServerScoped<Set<UUID>> FELL = ServerScoped.of(HashSet::new); // memory-only: at worst somebody is spared a day of rest

    /** Everybody with a name who fights along with a player: those beside them, and the captains of the parties that join them. */
    public static List<FieldForce.Lead> leads(ServerPlayer p, List<Party> parties) {
        List<FieldForce.Lead> out = new ArrayList<>();
        Set<UUID> own = new HashSet<>();
        for (Hero h : Heroes.with(p)) if (p.serverLevel().getEntity(h.id()) instanceof CreatureEntity c) {
            CompoundTag tag = new CompoundTag();
            c.saveWithoutId(tag);
            out.add(lead(h, tag, parties.getFirst()));
            own.add(h.id());
        }
        ALONG.get().put(p.getUUID(), own);
        FELL.get().removeAll(own); // they are on their feet
        for (Party x : parties) Captains.of(p.server, x).ifPresent(h -> CreatureStorage.get(p.server).stored(h.owner(), h.id()).ifPresent(tag -> out.add(lead(h, tag, x))));
        return out;
    }

    private static FieldForce.Lead lead(Hero h, CompoundTag as, Party with) {
        return new FieldForce.Lead(h.id(), h.owner(), as, HeroRules.tier(h.level(Skill.CLAWS)), with.roster().stacks().stream().map(Squad::id).collect(Collectors.toSet()));
    }

    /** The heroes who came to a battle with a player and are still on their feet. */
    static List<Hero> along(ServerPlayer p) {
        Set<UUID> who = ALONG.get().getOrDefault(p.getUUID(), Set.of());
        return Heroes.owned(p.server, p.getUUID()).stream().filter(h -> who.contains(h.id()) && !FELL.get().contains(h.id())).toList();
    }

    /** One who fights for a hero, whole, with their looks and their weapon. Not in the world yet. */
    public static Optional<CreatureEntity> copy(ServerLevel level, UUID side, FieldForce.Lead h) {
        Optional<CreatureEntity> c = Armies.standIn(level, side, h.as());
        c.ifPresent(x -> x.standFor(h.id(), h.owner()));
        return c;
    }

    /** A hero's creature as it stands now, from which copies of them can be made; empty if they aren't beside the player. */
    public static Optional<FieldForce.Lead> lead(ServerPlayer p, Hero h, int tier) {
        if (!(p.serverLevel().getEntity(h.id()) instanceof CreatureEntity c) || !Heroes.near(p, c)) return Optional.empty();
        CompoundTag tag = new CompoundTag();
        c.saveWithoutId(tag);
        return Optional.of(new FieldForce.Lead(h.id(), h.owner(), tag, tier, Set.of()));
    }

    /** Whether somebody still is this player's hero, and is neither knocked out nor hurt wherever they are. */
    public static boolean able(ServerPlayer p, UUID hero) {
        if (Heroes.get(p.server, hero).filter(h -> h.owner().equals(p.getUUID())).isEmpty() || Fainting.recovers(p.server, p.getUUID(), hero)) return false;
        for (ServerLevel l : p.server.getAllLevels()) if (l.getEntity(hero) instanceof CreatureEntity c && (!c.isAlive() || c.isDowned())) return false;
        return true;
    }

    /** A hero was knocked out on a battlefield. */
    public static void fell(MinecraftServer server, UUID hero) {
        FELL.get().add(hero);
    }

    /** Whoever was knocked out goes off to recover as soon as their player is back beside them. A captain who won stays with their party; one who lost is hurt already ({@link Captains#beaten}). */
    static void look(ServerPlayer p, Hero h) {
        if (!FELL.get().contains(h.id())) return;
        if (h.duty().kind().leads() || Fainting.recovers(p.server, p.getUUID(), h.id())) {
            FELL.get().remove(h.id());
            return;
        }
        if (!(p.serverLevel().getEntity(h.id()) instanceof CreatureEntity c) || !c.isAlive()) return;
        FELL.get().remove(h.id());
        if (Heroes.dies(c)) c.hurt(c.damageSources().genericKill(), Float.MAX_VALUE);
        else Fainting.faint(c);
    }

    public static boolean forTestsFell(UUID hero) {
        return FELL.get().contains(hero);
    }
}
