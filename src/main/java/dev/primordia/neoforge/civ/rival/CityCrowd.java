package dev.primordia.neoforge.civ.rival;

import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.folk.Newcomers;
import dev.primordia.core.civ.rival.CitySheet;
import dev.primordia.core.civ.rival.CityStanding;
import dev.primordia.core.civ.rival.CrowdTalk;
import dev.primordia.core.civ.rival.HeldKind;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.rival.RivalCityRules;
import dev.primordia.core.voice.Voice;
import dev.primordia.neoforge.civ.Arrivals;
import dev.primordia.neoforge.civ.Townsfolk;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.civ.TownScenes;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import dev.primordia.neoforge.voice.Voices;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/** A rival city's crowd talks ({@link CrowdTalk}): use a citizen with an empty hand. */
public final class CityCrowd {
    private CityCrowd() {}

    /** Some who want to leave, and the citizen who asks for them. */
    private record Asker(UUID citizen, int count) {}

    /** Whom a town has asked in a city today. */
    private static final class Asked {
        final long day;
        final Set<Integer> people = new HashSet<>();
        Optional<Asker> asker = Optional.empty();

        Asked(long day) {
            this.day = day;
        }
    }

    private static final ServerScoped<Map<String, Asked>> ASKED = ServerScoped.of(HashMap::new); // memory-only: today's talks; what they came to is saved with the standing

    public static void register() {
        NeoForge.EVENT_BUS.addListener((PlayerInteractEvent.EntityInteract e) -> {
            if (!(e.getEntity() instanceof ServerPlayer p) || e.getHand() != InteractionHand.MAIN_HAND || !p.getMainHandItem().isEmpty()
                    || TownScenes.holds(e.getTarget().getUUID()) || !use(p, e.getTarget())) return; // one in a scene says what the scene is about
            e.setCanceled(true);
            e.setCancellationResult(InteractionResult.SUCCESS);
        });
    }

    /** A player uses a citizen. Whether it had something to say. Public for tests. */
    public static boolean use(ServerPlayer p, Entity e) {
        int who = RivalCityWorld.number(e);
        Optional<RivalCity> found = RivalCityWorld.cityOf(e).flatMap(id -> RivalCityData.get(p.server).get(id));
        if (who < 0 || found.isEmpty() || RivalCityWorld.shut(p, found.get().id())) return false;
        RivalCity c = found.get();
        long day = WorldClock.day(p.server);
        Optional<Town> town = RivalCities.townOf(p.server, p.getUUID());
        Asked today = town.map(t -> ASKED.get().compute(t.id() + "/" + c.id(), (k, a) -> a == null || a.day != day ? new Asked(day) : a)).orElse(null);
        if (e instanceof CreatureEntity body) {
            body.getLookControl().setLookAt(p);
            Voices.say(body, Voice.Utterance.HAPPY);
        }
        if (today != null && today.asker.filter(a -> a.citizen().equals(e.getUUID())).isPresent()) {
            asker(p, c, town.get(), today);
            return true;
        }
        CitySheet sheet = CitySheet.of(c, day);
        CrowdTalk.Line line = CrowdTalk.pick(CrowdTalk.lines(c, sheet, town.map(t -> RivalCities.relation(p.server, c, t)).orElse(0)), who, day);
        Notify.news(p, Notify.Tone.HINT, "civ.crowd." + line.key(), c.name(), line.key().equals("wants") || line.key().equals("sells") ? RivalCityWorld.itemName(line.arg()) : line.arg());
        if (today != null && today.people.add(who) && today.people.size() == CrowdTalk.PEOPLE) heard(p, c, town.get(), today, sheet, e);
        return true;
    }

    /** The third person of the day: the town knows the city now, and somebody may want to leave it. */
    private static void heard(ServerPlayer p, RivalCity c, Town t, Asked today, CitySheet sheet, Entity last) {
        int online = (int) TownSavedData.get(p.server).onlineDays(t.id());
        RivalCities.putProgress(p.server, c.id(), t.id(), CrowdTalk.ROUTE, CrowdTalk.UNTIL, online + CrowdTalk.KNOWN_DAYS);
        Notify.news(p, Notify.Tone.NEWS, "civ.crowd.known", c.name(), CrowdTalk.KNOWN_DAYS);
        if (!CrowdTalk.needy(sheet) || online < RivalCities.progress(p.server, c.id(), t.id(), CrowdTalk.ROUTE, CrowdTalk.NEXT) || refusal(p.server, c, t).isPresent()) return;
        RivalCities.putProgress(p.server, c.id(), t.id(), CrowdTalk.ROUTE, CrowdTalk.NEXT, online + CrowdTalk.ASKS_EVERY);
        today.asker = Optional.of(new Asker(last.getUUID(), Newcomers.ASKER_LEAST + p.getRandom().nextInt(Newcomers.ASKER_MOST - Newcomers.ASKER_LEAST + 1)));
        asker(p, c, t, today);
    }

    /** The one who wants to leave asks again, or, when the player sneaks, comes along. */
    private static void asker(ServerPlayer p, RivalCity c, Town t, Asked today) {
        int count = today.asker.orElseThrow().count();
        Optional<Component> no = refusal(p.server, c, t);
        if (no.isPresent()) {
            Notify.bar(p, no.get().copy());
            return;
        }
        boolean kindred = kindred(p.server, c, t);
        if (!p.isShiftKeyDown()) {
            Notify.news(p, Notify.Tone.NEWS, kindred ? "civ.crowd.asks_kindred" : "civ.crowd.asks", count, c.name(), CrowdTalk.LEFT);
            return;
        }
        Arrivals.expect(p.server, t, Optional.of(c.id()), Math.min(count, Arrivals.places(p.server, t)));
        today.asker = Optional.empty();
        if (!kindred) RivalCities.addRelation(p.server, c.id(), t.id(), -CrowdTalk.LEFT, "Some of its people left with you");
        Notify.newsAll(p.server, RivalCities.members(p.server, t), Notify.Tone.NEWS, "civ.crowd.left", count, c.name(), t.name());
    }

    /** Why nobody of this city would move to the town now. */
    private static Optional<Component> refusal(MinecraftServer server, RivalCity c, Town t) {
        boolean holds = RivalCityData.get(server).existing(c.id(), t.id()).filter(CityStanding::holds).isPresent();
        if (Townsfolk.body(server, c.id()).isEmpty() || !holds && RivalCities.relation(server, c, t) <= RivalCityRules.HOSTILE) return Optional.of(Notify.text("civ.folk.hostile", c.name()));
        return Arrivals.stop(server, t).map(s -> Notify.text("civ.folk.nobody." + s.id(), t.name()));
    }

    private static boolean kindred(MinecraftServer server, RivalCity c, Town t) {
        return RivalCityData.get(server).existing(c.id(), t.id()).flatMap(CityStanding::held).filter(h -> h.kind() == HeldKind.KINDRED).isPresent();
    }
}
