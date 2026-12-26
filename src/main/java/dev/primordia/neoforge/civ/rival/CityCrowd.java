package dev.primordia.neoforge.civ.rival;

import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.crew.HouseNames;
import dev.primordia.core.civ.rival.CitySheet;
import dev.primordia.core.civ.rival.CityStanding;
import dev.primordia.core.civ.rival.CrowdTalk;
import dev.primordia.core.civ.rival.HeldKind;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.voice.Voice;
import dev.primordia.neoforge.civ.FamilyMarket;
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

    /** A family that asked to leave, by its name, and the citizen who asked. */
    private record Asker(UUID citizen, HouseNames.Name family) {}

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
        if (!CrowdTalk.needy(sheet) || online < RivalCities.progress(p.server, c.id(), t.id(), CrowdTalk.ROUTE, CrowdTalk.NEXT) || FamilyMarket.refusal(p.server, c, t).isPresent()) return;
        RivalCities.putProgress(p.server, c.id(), t.id(), CrowdTalk.ROUTE, CrowdTalk.NEXT, online + CrowdTalk.ASKS_EVERY);
        today.asker = Optional.of(new Asker(last.getUUID(), FamilyMarket.offers(p.server, c, t).get(0).name()));
        asker(p, c, t, today);
    }

    /** The one who wants to leave asks again, or, when the player sneaks, comes along. */
    private static void asker(ServerPlayer p, RivalCity c, Town t, Asked today) {
        HouseNames.Name name = today.asker.orElseThrow().family();
        var family = FamilyMarket.offers(p.server, c, t).stream().filter(f -> f.name().equals(name)).findFirst();
        Optional<Component> no = family.isEmpty() ? Optional.of(Notify.text("civ.families.none", c.name())) : FamilyMarket.refusal(p.server, c, t);
        if (no.isPresent()) {
            Notify.bar(p, no.get().copy());
            if (family.isEmpty()) today.asker = Optional.empty();
            return;
        }
        boolean kindred = kindred(p.server, c, t);
        if (!p.isShiftKeyDown()) {
            Notify.news(p, Notify.Tone.NEWS, kindred ? "civ.crowd.asks_kindred" : "civ.crowd.asks", FamilyMarket.name(family.get()), c.name(), CrowdTalk.LEFT);
            return;
        }
        FamilyMarket.follow(p.server, c, t, family.get());
        today.asker = Optional.empty();
        if (!kindred) RivalCities.addRelation(p.server, c.id(), t.id(), -CrowdTalk.LEFT, "A family left with you");
        Notify.newsAll(p.server, RivalCities.members(p.server, t), Notify.Tone.NEWS, "civ.crowd.left", FamilyMarket.name(family.get()), c.name(), t.name());
    }

    private static boolean kindred(MinecraftServer server, RivalCity c, Town t) {
        return RivalCityData.get(server).existing(c.id(), t.id()).flatMap(CityStanding::held).filter(h -> h.kind() == HeldKind.KINDRED).isPresent();
    }
}
