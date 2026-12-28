package dev.primordia.neoforge.civ.rival;

import dev.primordia.core.civ.CitySize;
import dev.primordia.core.civ.CityWards;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.rival.CitySheet;
import dev.primordia.core.civ.rival.CityStanding;
import dev.primordia.core.civ.rival.CrowdTalk;
import dev.primordia.core.civ.rival.FolkTalk;
import dev.primordia.core.civ.rival.FolkTalk.Folk;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.rival.RivalCityLayout;
import dev.primordia.core.civ.rival.RivalCityRules;
import dev.primordia.core.civ.rival.TradeRoute;
import dev.primordia.core.civ.rival.Voice;
import dev.primordia.core.civ.rival.VoiceJobs;
import dev.primordia.core.civ.rival.WeaponOrders;
import dev.primordia.core.weapon.Quality;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.civ.war.Recruits;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.money.Money;
import dev.primordia.neoforge.network.CityTalkPayload;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.Where;
import dev.primordia.neoforge.voice.Voices;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Talking to the ordinary people of a rival city: those at work, the guards at its door and the people in the street, on the screen
 * its governor has ({@link CityTalk}). What each is good for: {@link FolkTalk}, docs/city-folk.md.
 */
public final class CityFolk {
    private CityFolk() {}

    /** The buttons. A trade's own opens what the governor or the market keeper would. */
    public static final String MARKET = "folk:market", HIRE = "folk:hire", CRATE = "folk:crate", CANDLE = "folk:candle", FORGE = "folk:forge", GIVE = "folk:give",
            NEWS = "folk:news", WAY = "folk:way", JOIN = "folk:join", BACK = "folk:back";
    /** People at work and guards are counted among those a town has asked, after every citizen. */
    private static final int WORKERS = 10_000, GUARDS = 20_000;

    /** Somebody of a city: what they are, the ward they work in or "", and their number among its people. */
    private record Person(RivalCity city, Folk folk, String ward, int who, Optional<Voice.Role> voice) {}

    private static Optional<Person> person(MinecraftServer server, Entity e) {
        RivalCity c = RivalCityWorld.cityOf(e).flatMap(id -> RivalCityData.get(server).get(id)).orElse(null);
        if (c == null) return Optional.empty();
        String role = e.getPersistentData().getString(RivalCityWorld.TAG_ROLE);
        int citizen = RivalCityWorld.number(e);
        if (citizen >= 0) return Optional.of(new Person(c, Folk.CITIZEN, "", citizen, Optional.empty()));
        if (role.equals(Doors.GUARD)) return Optional.of(new Person(c, Folk.GUARD, "", GUARDS + Math.floorMod(e.getUUID().hashCode(), 1_000), Optional.empty()));
        if (!role.startsWith(RivalCityWorld.WORKER)) return Optional.empty();
        String ward = role.substring(RivalCityWorld.WORKER.length());
        List<Map.Entry<String, CityWards.Job>> all = places(server, c);
        for (int i = 0; i < all.size(); i++)
            if (all.get(i).getKey().equals(ward)) return Optional.of(new Person(c, Folk.of(all.get(i).getValue().name()).orElse(Folk.CITIZEN), ward, WORKERS + i, Optional.ofNullable(seats(all).get(i))));
        return Optional.of(new Person(c, Folk.CITIZEN, ward, WORKERS + all.size(), Optional.empty())); // the ward was built over since they came to it
    }

    /** Where the city's people work, as it stands now. */
    private static List<Map.Entry<String, CityWards.Job>> places(MinecraftServer server, RivalCity c) {
        Optional<CitySize> size = RivalCityWorld.builtSize(RivalCityData.get(server).shown(c.id()));
        return size.isEmpty() ? List.of() : RivalCityWorld.workplaces(server, c, size.get());
    }

    /** Which of them speak for the city. */
    private static Map<Integer, Voice.Role> seats(List<Map.Entry<String, CityWards.Job>> all) {
        return VoiceJobs.seats(all.stream().map(j -> j.getValue().name()).toList());
    }

    /** Whether this is somebody who trades for their city, so that its market can be open at them. */
    static boolean trades(MinecraftServer server, Entity e) {
        return person(server, e).filter(x -> x.folk().trades()).isPresent();
    }

    // ---- talking ------------------------------------------------------------------------------------------------------

    /** A player uses one of them. Whether it had something to say. */
    static boolean use(ServerPlayer p, Entity e) {
        Optional<Person> x = person(p.server, e);
        if (x.isEmpty() || RivalCityWorld.shut(p, x.get().city().id())) return false;
        RivalCities.meet(p);
        if (e instanceof CreatureEntity body) {
            body.getLookControl().setLookAt(p);
            Voices.say(body, dev.primordia.core.voice.Voice.Utterance.HAPPY);
        }
        // Whoever is only passing by says something about their city at once. Those at work say what they do, and the news when asked.
        first(p, e, x.get(), x.get().folk() == Folk.CITIZEN ? CityCrowd.hear(p, x.get().city(), x.get().who(), e) : hello(p, x.get()));
        return true;
    }

    private static Component hello(ServerPlayer p, Person x) {
        int relation = relation(p, x.city());
        if (x.voice().isPresent() && relation > RivalCityRules.HOSTILE) {
            Optional<Town> t = town(p);
            String id = x.voice().get().id();
            Component said = t.isPresent() && CityVoices.times(p.server, x.city(), t.get(), x.voice().get()) > 0 ? Notify.text("civ.voices.hello.known", t.get().name()) : Notify.text("civ.voices.hello." + id, x.city().name());
            return TownNames.said(said, t.flatMap(mine -> TownNames.remark(p.server, x.city(), mine, x.voice().get())));
        }
        if (x.folk() == Folk.GANG && town(p).filter(t -> CityGang.times(p.server, x.city(), t) > 0).isPresent()) return Notify.text("civ.gang.hello.known", town(p).get().name());
        return Notify.text("civ.folk_talk." + FolkTalk.hello(x.folk(), relation, x.who(), WorldClock.day(p.server)), x.city().name());
    }

    private static int relation(ServerPlayer p, RivalCity c) {
        return town(p).map(t -> RivalCities.relation(p.server, c, t)).orElse(0);
    }

    private static Optional<Town> town(ServerPlayer p) {
        return RivalCities.townOf(p.server, p.getUUID());
    }

    /** Their page, opening with {@code said}. */
    private static void first(ServerPlayer p, Entity e, Person x, Component said) {
        RivalCity c = x.city();
        if (x.folk() == Folk.TAVERN) Recruits.speak(p, c, e);
        Optional<Town> town = town(p);
        List<Component> notes = new ArrayList<>();
        List<CityTalkPayload.Action> acts = new ArrayList<>();
        if (town.isPresent()) {
            Town t = town.get();
            CityRequests.wanted(p.server, c, t).ifPresent(d -> {
                if (d.ward().equals(x.ward())) {
                    notes.add(Notify.text("civ.folk_talk.wants", d.request().ask().count(), RivalCityWorld.itemName(d.request().ask().item())));
                    int have = CityRequests.carried(p, d);
                    acts.add(action(GIVE, Notify.text("civ.folk_talk.give", d.request().ask().count(), RivalCityWorld.itemName(d.request().ask().item())), CityRequests.reward(p.server, c, t),
                            have >= d.request().ask().count() ? Optional.empty() : Optional.of(Notify.text("civ.folk_talk.give.short", have))));
                } else notes.add(Notify.text("civ.folk_talk.wanted", d.request().job()));
            });
            x.voice().ifPresent(v -> CityVoices.page(p, c, t, v, notes, acts));
            notes.addAll(CityVoices.asking(p.server, c, t, x.voice()));
            CityCrowd.asking(p, c, t, e).ifPresent(a -> {
                notes.add(a.words());
                acts.add(action(JOIN, Notify.text("civ.folk_talk.join"), Notify.text("civ.folk_talk.join.does", t.name()), a.no()));
            });
        }
        trade(p, x, town, notes, acts);
        acts.add(action(NEWS, Notify.text("civ.folk_talk.news"), Notify.text("civ.folk_talk.news.does", c.name()), Optional.empty()));
        if (!places(p.server, c).isEmpty()) acts.add(action(WAY, Notify.text("civ.folk_talk.way"), Notify.text("civ.folk_talk.way.does", c.name()), Optional.empty()));
        CityTalk.folk(p, c, e, title(p.server, x, e), said, notes, acts, x.voice());
    }

    /** What their trade adds: a button, and what they can tell of it. */
    private static void trade(ServerPlayer p, Person x, Optional<Town> town, List<Component> notes, List<CityTalkPayload.Action> acts) {
        RivalCity c = x.city();
        Optional<Component> none = town.isPresent() ? Optional.empty() : Optional.of(Notify.text("civ.folk_talk.no_town"));
        Folk f = x.folk();
        if (f == Folk.SMITH) for (WeaponOrders.Order o : Markets.orders(p.server, c))
            notes.add(Notify.text("civ.folk_talk.order", Component.translatable("primordia.ui.shape.family." + o.blade().family.id()), Money.text(o.pays(o.likely(), Quality.PLAIN)), o.days()));
        if (f == Folk.MASON) notes.add(Notify.text("civ.folk_talk.site", c.name(), c.level()));
        if (f.trades()) acts.add(action(MARKET, Notify.text("civ.folk_talk.market"), Notify.text("civ.folk_talk.market.does"), none.or(() -> MarketDesk.closed(p, c, town.get()).map(Component::literal))));
        if (f == Folk.SMITH) acts.add(action(FORGE, Notify.text("civ.folk_talk.forge"), Notify.text("civ.folk_talk.forge.does"),
                none.or(() -> RivalCities.relation(p.server, c, town.get()) <= RivalCityRules.HOSTILE && !holds(p.server, c, town.get()) ? Optional.of(Notify.text("civ.folk_talk.forge.hostile", c.name())) : Optional.empty())));
        if (f == Folk.TAVERN) CityTavernDesk.page(p, c, town, notes, acts);
        if (f == Folk.GANG) CityGang.page(p, c, town, notes, acts);
        if (f == Folk.JAILER) CityJailDesk.page(p, c, town, notes, acts);
        if (f.hires() || x.voice().isPresent()) acts.add(action(HIRE, Notify.text("civ.recruits.ask"), Notify.text("civ.recruits.ask.city", c.name()), none));
        if (f == Folk.PORTER) acts.add(crate(p, c, town, none));
        if (f == Folk.SHRINE) acts.add(action(CANDLE, Notify.text("civ.folk_talk.candle"), Notify.text("civ.folk_talk.candle.does", FolkTalk.BLESSED, FolkTalk.GOODWILL), none.or(() -> dark(p, c, town.get()))));
    }

    /** A crate for the town's route, as the market keeper takes it. */
    private static CityTalkPayload.Action crate(ServerPlayer p, RivalCity c, Optional<Town> town, Optional<Component> none) {
        if (none.isEmpty() && TradeRoutes.isOpen(p.server, c.id(), town.get().id())) {
            CityTalkPayload.Action a = CityTalk.deliver(p, c, town.get());
            return new CityTalkPayload.Action(CRATE, a.label(), a.hint(), a.enabled());
        }
        return action(CRATE, Notify.text("civ.folk_talk.crate"), Component.empty(), none.or(() -> Optional.of(Notify.text("civ.folk_talk.crate.no_route", c.name()))));
    }

    /** Why a town can't light a candle here now, if it can't. */
    private static Optional<Component> dark(ServerPlayer p, RivalCity c, Town t) {
        if (RivalCities.relation(p.server, c, t) <= RivalCityRules.HOSTILE && !holds(p.server, c, t)) return Optional.of(Notify.text("civ.folk_talk.candle.hostile", c.name()));
        if (!FolkTalk.mayLight(RivalCities.progress(p.server, c.id(), t.id(), FolkTalk.ROUTE, FolkTalk.LIT), TownSavedData.get(p.server).onlineDays(t.id()))) return Optional.of(Notify.text("civ.folk_talk.candle.lit", t.name()));
        return candles(p, true) >= FolkTalk.CANDLES ? Optional.empty() : Optional.of(Notify.text("civ.folk_talk.candle.none"));
    }

    private static int candles(ServerPlayer p, boolean look) {
        return ContainerHelper.clearOrCountMatchingItems(p.getInventory(), (ItemStack s) -> s.is(ItemTags.CANDLES), look ? 0 : FolkTalk.CANDLES, look);
    }

    private static boolean holds(MinecraftServer server, RivalCity c, Town t) {
        return RivalCityData.get(server).existing(c.id(), t.id()).filter(CityStanding::holds).isPresent();
    }

    static CityTalkPayload.Action action(String id, Component label, Component hint, Optional<Component> no) {
        return new CityTalkPayload.Action(id, label.getString(), no.orElse(hint).getString(), no.isEmpty());
    }

    private static Component title(MinecraftServer server, Person x, Entity e) {
        if (x.voice().isPresent()) return CityVoices.title(server, x.city(), x.voice().get());
        return x.folk() == Folk.CITIZEN || x.folk() == Folk.GUARD ? Notify.text("civ.folk_talk.title." + x.folk().id(), x.city().name()) : e.getDisplayName();
    }

    // ---- the buttons --------------------------------------------------------------------------------------------------

    /** A button on one of their screens, checked again here. Whether it was one of theirs. */
    static boolean act(ServerPlayer p, Entity e, String action) {
        Optional<Person> found = person(p.server, e);
        if (!action.startsWith("folk:") && !(WarTalk.is(action) && found.filter(x -> x.folk() == Folk.JAILER).isPresent()) && (!action.startsWith("voice:") || found.isEmpty())) return false;
        if (found.isEmpty() || RivalCityWorld.shut(p, found.get().city().id())) return true;
        Person x = found.get();
        RivalCity c = x.city();
        switch (action) {
            case NEWS -> {
                Component heard = CityCrowd.hear(p, c, x.who(), e);
                first(p, e, x, x.folk() == Folk.TAVERN ? CityTavernDesk.rumour(p, c, town(p)).orElse(heard) : x.folk() == Folk.CITIZEN ? more(p, x) : heard);
                return true;
            }
            case WAY -> {
                CityTalk.folk(p, c, e, title(p.server, x, e), Notify.text("civ.folk_talk.way.said"), ways(p, x),
                        List.of(action(BACK, Notify.text("civ.folk_talk.thanks"), Notify.text("civ.folk_talk.thanks.does"), Optional.empty())), x.voice());
                return true;
            }
            default -> { }
        }
        Optional<Town> town = town(p);
        if (town.isPresent()) {
            Town t = town.get();
            Optional<Component> settled = x.folk() == Folk.JAILER ? CityJailDesk.lord(p, c, t, action) : Optional.empty();
            if (settled.isPresent()) {
                first(p, e, x, settled.get());
                return true;
            }
            switch (action) {
                case MARKET -> {
                    if (x.folk().trades() && MarketDesk.closed(p, c, t).isEmpty()) {
                        MarketDesk.open(p, c, t, e);
                        return true;
                    }
                }
                case HIRE -> {
                    if (x.folk().hires() || x.voice().isPresent()) {
                        Recruits.openCity(p, c, e);
                        return true;
                    }
                }
                case CRATE -> {
                    ItemStack crate = x.folk() == Folk.PORTER && TradeRoutes.isOpen(p.server, c.id(), t.id()) ? CityTalk.crate(p, c) : null;
                    if (crate != null) TradeRoutes.handOver(p, c, crate);
                }
                case CANDLE -> {
                    if (x.folk() == Folk.SHRINE && light(p, c, t)) {
                        if (x.voice().isPresent()) CityVoices.lean(p.server, c.id(), t.id(), x.voice().get(), FolkTalk.GOODWILL);
                        first(p, e, x, Notify.text("civ.folk_talk.candle.said", c.name()));
                        return true;
                    }
                }
                case GIVE -> {
                    if (CityRequests.wanted(p.server, c, t).filter(d -> d.ward().equals(x.ward()) && CityRequests.give(p, c, t, d)).isPresent()) {
                        first(p, e, x, Notify.text("civ.folk_talk.give.said"));
                        return true;
                    }
                }
                case FORGE -> {
                    if (x.folk() == Folk.SMITH && (RivalCities.relation(p.server, c, t) > RivalCityRules.HOSTILE || holds(p.server, c, t)) && dev.primordia.neoforge.weapon.Weapons.atForge(p, e)) return true;
                }
                case CityTavernDesk.HERO, CityTavernDesk.BAND, CityTavernDesk.CAPTIVES -> {
                    if (x.folk() == Folk.TAVERN && CityTavernDesk.act(p, c, t, e, action)) return true;
                }
                case CityGang.GIVE, CityGang.FIGHT -> {
                    Optional<Component> said = x.folk() == Folk.GANG ? CityGang.act(p, c, t, action) : Optional.empty();
                    if (said.isPresent()) {
                        first(p, e, x, said.get());
                        return true;
                    }
                }
                case CityJailDesk.SELL -> {
                    if (x.folk() == Folk.JAILER && CityJailDesk.sell(p, c, e)) return true;
                }
                case CityJailDesk.FREE -> {
                    Optional<Component> said = x.folk() == Folk.JAILER ? CityJailDesk.free(p, c, t) : Optional.empty();
                    if (said.isPresent()) {
                        first(p, e, x, said.get());
                        return true;
                    }
                }
                case JOIN -> CityCrowd.join(p, c, t, e);
                case Troubles.HERO -> {
                    if (CityVoices.askHero(p, c, t, x.voice(), action)) return true;
                }
                case CityVoices.GIVE, CityVoices.TAKE, Troubles.GIVE -> {
                    Optional<Component> said = CityVoices.act(p, c, t, x.voice(), action);
                    if (said.isPresent()) {
                        first(p, e, x, said.get());
                        return true;
                    }
                }
                default -> { }
            }
        }
        first(p, e, x, hello(p, x));
        return true;
    }

    /** Something else that somebody in the street knows, after what they said first. It counts as the same person. */
    private static Component more(ServerPlayer p, Person x) {
        List<CrowdTalk.Line> all = CityCrowd.lines(p, x.city());
        int now = all.indexOf(CrowdTalk.pick(all, x.who(), WorldClock.day(p.server)));
        return CityCrowd.words(x.city(), all.get((now + 1 + p.getRandom().nextInt(all.size() - 1)) % all.size()));
    }

    /** Takes the candle, blesses who lit it and wins their town a little goodwill. */
    private static boolean light(ServerPlayer p, RivalCity c, Town t) {
        if (dark(p, c, t).isPresent()) return false;
        candles(p, false);
        RivalCities.putProgress(p.server, c.id(), t.id(), FolkTalk.ROUTE, FolkTalk.LIT, (int) TownSavedData.get(p.server).onlineDays(t.id()) + 1);
        if (!holds(p.server, c, t)) RivalCities.warm(p.server, c.id(), t.id(), FolkTalk.GOODWILL, Notify.text("civ.folk_talk.candle.why").getString());
        p.addEffect(new MobEffectInstance(MobEffects.REGENERATION, FolkTalk.BLESSED * 20, 0));
        p.level().playSound(null, p.blockPosition(), SoundEvents.FLINTANDSTEEL_USE, SoundSource.NEUTRAL, 0.7f, 1.2f);
        return true;
    }

    /** The way to its governor, its market and one of each trade, from where the player stands. */
    private static List<Component> ways(ServerPlayer p, Person x) {
        RivalCity c = x.city();
        List<Component> out = new ArrayList<>();
        out.add(way(p, Notify.text("civ.folk_talk.place.governor"), c.x() + RivalCityLayout.CHIEF_HALL[0], c.z() + RivalCityLayout.CHIEF_HALL[1]));
        out.add(way(p, Notify.text("civ.folk_talk.place.market"), c.x() + RivalCityLayout.KEEPER[0], c.z() + RivalCityLayout.KEEPER[1]));
        for (java.util.UUID of : HallLords.in(p.server, c))
            out.add(way(p, dev.primordia.neoforge.civ.war.Roamers.leader(p.server, of), HallCourt.door(p.server, c).getX(), HallCourt.door(p.server, c).getZ()));
        List<Map.Entry<String, CityWards.Job>> all = places(p.server, c);
        Map<Integer, Voice.Role> seats = seats(all);
        seats.forEach((i, r) -> {
            CityWards.Job j = all.get(i).getValue();
            if (x.voice().filter(r::equals).isEmpty()) out.add(way(p, CityVoices.title(p.server, c, r), c.x() + j.dx(), c.z() + j.dz()));
        });
        Set<String> told = new HashSet<>();
        java.util.stream.IntStream.range(0, all.size()).filter(i -> !seats.containsKey(i)).mapToObj(i -> all.get(i).getValue())
                .sorted(java.util.Comparator.comparingDouble(j -> Math.hypot(c.x() + j.dx() - p.getX(), c.z() + j.dz() - p.getZ())))
                .filter(j -> !j.name().equals(x.folk().job) && told.add(j.name()))
                .forEach(j -> out.add(way(p, Component.literal(j.name()), c.x() + j.dx(), c.z() + j.dz())));
        return out;
    }

    private static Component way(ServerPlayer p, Component what, int x, int z) {
        double dx = x + 0.5 - p.getX(), dz = z + 0.5 - p.getZ();
        int far = (int) Math.round(Math.hypot(dx, dz));
        return far < 6 ? Notify.text("civ.folk_talk.way.here", what) : Notify.text("civ.folk_talk.way.line", what, far, Where.compass(dx, dz));
    }
}
