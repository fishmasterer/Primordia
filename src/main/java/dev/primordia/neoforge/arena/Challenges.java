package dev.primordia.neoforge.arena;

import dev.primordia.core.arena.ArenaLand;
import dev.primordia.core.arena.ArenaPlan;
import dev.primordia.core.crown.ArenaRules;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.progress.StageGoals;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.form.Forms;
import dev.primordia.neoforge.progress.ApexDesigns.Lair;
import dev.primordia.neoforge.progress.Crowns;
import dev.primordia.neoforge.progress.Goals;
import dev.primordia.neoforge.progress.Progression;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/** The apex in its arena: fought or befriended there, and who has dealt with it when it is over (docs/crowns.md). */
public final class Challenges {
    private Challenges() {}

    /**
     * @param land     whose apex it is
     * @param presence the one at the lair
     * @param lair     where that stands
     * @param design   what it looks like
     * @param kin      the species of the lair's own land
     * @param allied   those of the group who are Allied with as many of them as it takes
     * @param befriend whether they came to befriend it
     */
    public record Challenge(Lair land, UUID presence, BlockPos lair, Genome design, List<Genome> kin, Set<UUID> allied, boolean befriend) {}

    static void register() {
        Grants.register();
        NeoForge.EVENT_BUS.addListener((LivingDamageEvent.Post e) -> {
            if (e.getNewDamage() > 0 && e.getEntity() instanceof CreatureEntity c && c.arena() != null) struck(c.arena(), e.getSource(), e.getNewDamage());
            if (e.getNewDamage() > 0 && e.getEntity() instanceof ServerPlayer p && e.getSource().getEntity() instanceof CreatureEntity c && c.arena() != null && c.arena().trial() != null) c.arena().trial().hit(p);
        });
        NeoForge.EVENT_BUS.addListener(EventPriority.LOW, (LivingDeathEvent e) -> {
            if (!e.isCanceled() && e.getEntity() instanceof CreatureEntity c && c.arena() != null) beaten(c.arena());
        });
    }

    /** The arena of a land's apex. */
    public static ArenaLand arena(Lair land) {
        String file = land.design.getPath();
        return ArenaLand.of(file.substring(file.lastIndexOf('/') + 1, file.lastIndexOf('.')));
    }

    /** The newest challenge of the apex at a lair that goes on now, for those who wait there. */
    @Nullable
    public static Arena watched(UUID presence) {
        Arena out = null;
        for (Arena a : Arenas.all()) if (a.challenge != null && a.challenge.presence().equals(presence) && a.phase == Arena.Phase.FIGHT) out = a;
        return out;
    }

    // ---- the apex ---------------------------------------------------------------------------------------------

    /** Puts the apex in its arena, looking at those who came. */
    static void wake(Arena a) {
        CreatureEntity apex = Primordia.CREATURE.get().create(a.level());
        if (apex == null) throw new IllegalStateException("No apex could be made");
        apex.setGenome(a.challenge.design());
        apex.setRank(StageGoals.Rank.APEX);
        ArenaPlan.Spot s = a.plan.apex();
        Vec3 at = a.at(s.x() + 0.5, s.y(), s.z() + 0.5);
        apex.moveTo(at.x, at.y, at.z, 0, 0);
        apex.setYHeadRot(0);
        apex.setYBodyRot(0);
        apex.setArena(a, a.step().health * ArenaRules.health(a.group));
        apex.calm(ArenaRules.READY);
        if (!a.place(apex)) throw new IllegalStateException("The apex could not be put in");
        a.apex = apex;
        if (a.test) apex.addTag(dev.primordia.neoforge.debug.TestTools.TAG); // so that cleaning up ends it
        if (a.befriending) a.trial = new Trial(a, a.step().trial);
    }

    /** Every tick of the fight. It goes for somebody as long as anybody stands. */
    static void tick(Arena a) {
        CreatureEntity apex = a.apex;
        if (apex == null) return;
        for (ServerPlayer p : a.players()) if (ArenaGear.worn(p)) a.geared.add(p.getUUID());
        if (apex.isRemoved()) { // it is gone, and nobody beat it
            a.apex = null;
            Arenas.over(a, false);
            return;
        }
        if (a.trial() != null) {
            if (apex.isAlive()) a.trial().tick();
            return;
        }
        if (a.ticks % 20 != 0 || !a.apexSees() || apex.getTarget() != null || !apex.isAlive()) return;
        a.players().stream().filter(p -> !Forms.isDowned(p) && !p.isCreative() && apex.canAttack(p))
                .min(Comparator.comparingDouble(apex::distanceToSqr)).ifPresent(apex::setTarget);
    }

    private static void struck(Arena a, DamageSource source, double harm) {
        Entity by = source.getEntity();
        ServerPlayer p = by instanceof ServerPlayer it ? it : by instanceof CreatureEntity c && c.getOwner() instanceof ServerPlayer o ? o : null;
        if (p == null || !a.arrived.contains(p.getUUID())) return;
        a.harm.merge(p.getUUID(), harm, Double::sum);
        if (p == by && ArenaGear.worn(p)) a.geared.add(p.getUUID());
        // Only a blow of their own turns it, not the spikes it ran into.
        if (p != by || source.is(DamageTypes.THORNS) || !a.befriending || a.phase != Arena.Phase.FIGHT) return;
        if (a.trial != null) a.trial.end();
        a.befriending = false;
        for (ServerPlayer o : a.players()) Notify.bar(o, Notify.Tone.DANGER, "progress.arena.turned", p.getDisplayName());
    }

    // ---- how it ends ------------------------------------------------------------------------------------------

    /** It falls. Whoever had a real part in it, and is still there, has beaten it. */
    private static void beaten(Arena a) {
        if (a.phase != Arena.Phase.FIGHT || a.challenge == null) return;
        double all = a.harm.values().stream().mapToDouble(Double::doubleValue).sum();
        List<ServerPlayer> fresh = new ArrayList<>();
        for (ServerPlayer p : a.players()) {
            if (!ArenaRules.shared(a.harm.getOrDefault(p.getUUID(), 0.0), all, a.group)) {
                Notify.event(p, "creature", "progress.arena.no_part");
                continue;
            }
            if (a.test) { // they see what it is like to win, and that is all
                fresh.add(p);
                continue;
            }
            if (!Crowns.hunts(p).dealt().contains(a.challenge.land().name())) {
                Goals.apexDealt(p, a.apex, Goals.DEFEATED);
                if (Crowns.hunts(p).defeated().contains(a.challenge.land().name())) fresh.add(p);
            } else again(p, a.challenge.land());
            if (!a.geared.contains(p.getUUID())) Crowns.clawed(p, a.challenge.land().name());
        }
        Arenas.over(a, true);
        Grants.after(a, false, fresh);
    }

    /** It trusts them: whoever stood their share of its trial, and is Allied with its land themselves, has befriended it. */
    static void befriended(Arena a) {
        if (a.phase != Arena.Phase.FIGHT || a.challenge == null || a.apex == null) return;
        a.apex.setTarget(null);
        a.level().broadcastEntityEvent(a.apex, (byte) 7); // hearts
        List<ServerPlayer> fresh = new ArrayList<>();
        for (ServerPlayer p : a.players()) {
            if (!a.trial.hadPart(p) || !a.trusts(p)) Notify.event(p, "creature", "progress.arena.no_part");
            else if (!Crowns.hunts(p).dealt().contains(a.challenge.land().name())) {
                Goals.apexDealt(p, a.apex, Goals.CALMED);
                Goals.apexCalmed(p, a.apex);
                if (Crowns.hunts(p).befriended().contains(a.challenge.land().name())) fresh.add(p);
            }
        }
        Arenas.over(a, true);
        Grants.after(a, true, fresh);
    }

    /** They failed too many rows running. */
    static void bored(Arena a) {
        if (a.phase != Arena.Phase.FIGHT || !a.befriending) return;
        for (ServerPlayer p : a.players()) Notify.bar(p, Notify.Tone.NOTE, "progress.arena.bored");
        Arenas.over(a, false);
    }

    /** Those who wait at the lair hear how it went. */
    static void over(MinecraftServer server, Arena a, boolean won) {
        CreatureEntity apex = a.apex;
        if (apex != null && apex.isAlive()) {
            apex.setTarget(null);
            apex.calm(ArenaRules.WON);
        }
        if (a.test) return; // it was never at a lair
        List<ServerPlayer> there = a.players();
        String who = there.stream().map(p -> p.getGameProfile().getName()).collect(Collectors.joining(", "));
        if (who.isEmpty()) return;
        String how = !won ? "progress.gate.lost" : a.befriending ? "progress.gate.befriended" : "progress.gate.beaten";
        double r = StageGoals.APEX_BAR_RANGE;
        for (ServerPlayer p : server.overworld().getPlayers(p -> p.blockPosition().distSqr(a.challenge.lair()) <= r * r))
            Notify.bar(p, Notify.Tone.NEWS, how, who, a.challenge.design().name());
    }

    /** Beaten again: a little, once a day for each land. */
    private static void again(ServerPlayer p, Lair land) {
        CompoundTag kept = p.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG);
        String key = "PrimordiaAgain" + land.name();
        long today = WorldClock.day(p.server) + 1;
        if (kept.getLong(key) == today) {
            Notify.event(p, "creature", "progress.arena.again_later");
            return;
        }
        kept.putLong(key, today);
        p.getPersistentData().put(Player.PERSISTED_NBT_TAG, kept);
        Progression.giveDna(p, ArenaRules.AGAIN_DNA, "beating an apex again");
        Notify.event(p, "creature", "progress.arena.again", ArenaRules.AGAIN_DNA);
    }
}
