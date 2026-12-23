package dev.primordia.neoforge.wild.events;

import dev.primordia.core.social.Reputation;
import dev.primordia.core.wild.events.EventCreatureRules;
import dev.primordia.core.wild.events.WildEvent;
import dev.primordia.core.wild.events.WildEventKind;
import dev.primordia.core.wild.events.WildEvents;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.faction.Relations;
import dev.primordia.neoforge.social.Social;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Summoned help (Spore's "summon creature"): a Creature-stage player brought under a third of their health by a foe
 * gets an Allied species' herd from close by, unasked, once a game day. Up to three of the species with most members
 * within 64 blocks come and fight beside them for a minute, as they do when Called. It belongs to the player, not an
 * area, so two players in trouble side by side each get their own; with no Allied herd near, nothing happens and the
 * day's help is not used up.
 */
final class SummonHelp {
    private SummonHelp() {}

    static void hurt(ServerPlayer p, DamageSource source) {
        if (!WildEventDirector.enabled(WildEventKind.SUMMON_HELP)) return;
        WildEvent e = WildEventDirector.event(WildEventKind.SUMMON_HELP);
        LivingEntity foe = source.getEntity() instanceof LivingEntity l && l != p && !(l instanceof Player) ? l : null;
        if (!EventCreatureRules.inTrouble(p.getHealth(), p.getMaxHealth(), foe != null)) return;
        if (!WildEventDirector.eligible(p, e) || !WildEventDirector.prey(p)) return;
        var server = p.server;
        long key = WildEvents.personal(p.getUUID()), day = WorldClock.day(server);
        if (WildEventData.get(server).get().refusal(key, e, day) != null) return;
        if (come(p, e) == 0) return;
        WildEventData.get(server).update(l -> l.happened(key, WildEventKind.SUMMON_HELP, day));
    }

    /** Sends the Allied herd to {@code p}; how many came. */
    static int come(ServerPlayer p, WildEvent e) {
        double range = e.number("range", EventCreatureRules.SUMMON_RANGE);
        Map<String, List<CreatureEntity>> bySpecies = new HashMap<>();
        for (CreatureEntity c : p.serverLevel().getEntitiesOfClass(CreatureEntity.class, p.getBoundingBox().inflate(range),
                c -> c.isAlive() && !c.isTame() && c.groupOwner().isEmpty() && !c.isApex() && !c.isGiant() && !c.isBaby()
                        && !WildEventDirector.isEventCreature(c) && !dev.primordia.neoforge.tidepool.TidePool.isMicroSwimmer(c))) {
            String sp = Social.species(c);
            if (!sp.isEmpty() && Reputation.answersCall(Relations.band(p, sp))) bySpecies.computeIfAbsent(sp, k -> new ArrayList<>()).add(c);
        }
        Map<String, Integer> counts = new HashMap<>();
        bySpecies.forEach((k, v) -> counts.put(k, v.size()));
        String sp = EventCreatureRules.summonSpecies(counts);
        if (sp == null) return 0;
        List<CreatureEntity> herd = bySpecies.get(sp);
        herd.sort(Comparator.comparingDouble(c -> c.distanceToSqr(p)));
        int n = Math.min((int) e.number("helpers", EventCreatureRules.SUMMON_HELPERS), herd.size());
        for (CreatureEntity c : herd.subList(0, n)) c.helpFight(p, EventCreatureRules.SUMMON_TICKS);
        String name = herd.get(0).genome().map(g -> g.name()).filter(s -> !s.isBlank()).orElse("Your allies");
        Notify.news(p, Notify.Tone.NEWS, "wild_events.summon_help.came", name);
        return n;
    }
}
