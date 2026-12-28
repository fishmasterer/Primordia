package dev.primordia.neoforge.civ.rival;

import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.rival.CityStanding;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.neoforge.civ.hero.HeroDesk;
import dev.primordia.neoforge.civ.war.Ransoms;
import dev.primordia.neoforge.civ.war.Recruits;
import dev.primordia.neoforge.money.Money;
import dev.primordia.neoforge.network.CityTalkPayload;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** What a rival city's tavern keeper has ({@link dev.primordia.core.civ.rival.TavernRules}, docs/city-folk.md): somebody for hire, a band of soldiers, a buyer for captives and a rumour. */
final class CityTavernDesk {
    private CityTavernDesk() {}

    static final String HERO = "folk:hero", BAND = "folk:band", CAPTIVES = "folk:captives";

    static void page(ServerPlayer p, RivalCity c, Optional<Town> town, List<Component> notes, List<CityTalkPayload.Action> acts) {
        if (town.isEmpty()) return;
        Town t = town.get();
        Optional<Map.Entry<String, Integer>> hero = HeroDesk.waiting(p);
        hero.ifPresent(h -> notes.add(Notify.text("civ.tavern.hero", h.getKey())));
        acts.add(CityFolk.action(HERO, hero.map(h -> Notify.text("civ.tavern.meet", h.getKey())).orElse(Notify.text("civ.tavern.meet.nobody")),
                Notify.text("civ.tavern.meet.does", Money.text(hero.map(Map.Entry::getValue).orElse(0))), hero.isPresent() ? Optional.empty() : Optional.of(Notify.text("civ.heroes.nobody"))));
        Optional<Recruits.Hired> band = Recruits.band(p, c, t);
        band.ifPresent(b -> notes.add(Notify.text("civ.tavern.band", b.count(), Component.translatable("primordia.ui.troop." + b.troop().id()), b.people().name())));
        String no = band.map(b -> Recruits.stop(p, t, c, b)).orElse("");
        acts.add(CityFolk.action(BAND, band.map(b -> Notify.text("civ.tavern.hire", Money.text(b.price()))).orElse(Notify.text("civ.tavern.hire.nobody")), Notify.text("civ.tavern.hire.does"),
                band.isEmpty() ? Optional.of(Notify.text("civ.tavern.hire.gone")) : no.isEmpty() ? Optional.empty() : Optional.of(Notify.text("civ.recruits." + no, t.name()))));
        acts.add(CityFolk.action(CAPTIVES, Notify.text("civ.ransom.ask"), Notify.text("civ.ransom.ask.does"), Ransoms.has(p) ? Optional.empty() : Optional.of(Notify.text("civ.tavern.captives.none"))));
    }

    /** One of the buttons above. Whether it opened something, or the page has to be shown again. */
    static boolean act(ServerPlayer p, RivalCity c, Town t, Entity e, String action) {
        switch (action) {
            case HERO -> {
                if (HeroDesk.waiting(p).isEmpty()) return false;
                HeroDesk.playhouse(p);
                return true;
            }
            case CAPTIVES -> {
                if (!Ransoms.has(p)) return false;
                Ransoms.open(p, c, e);
                return true;
            }
            default -> {
                Recruits.hireBand(p, c, t);
                return false;
            }
        }
    }

    /** What travellers say: which city the town has met pays best for what is made here. */
    static Optional<Component> rumour(ServerPlayer p, RivalCity c, Optional<Town> town) {
        if (town.isEmpty()) return Optional.empty();
        RivalCityData data = RivalCityData.get(p.server);
        Town t = town.get();
        String good = c.speciality();
        return data.atlas(t.id()).stream().filter(id -> !id.equals(c.id()) && data.existing(id, t.id()).filter(CityStanding::met).isPresent()).flatMap(id -> data.get(id).stream())
                .filter(o -> o.placed() && o.dim().equals(c.dim())).max(Comparator.comparingInt((RivalCity o) -> CityMarket.of(p, o, t.id()).pays(good)).thenComparing(RivalCity::id))
                .map(o -> Notify.text("civ.tavern.rumour", RivalCityWorld.itemName(good), o.name(), Money.text(CityMarket.of(p, o, t.id()).pays(good)), (int) RivalActs.distance(c, o)));
    }
}
