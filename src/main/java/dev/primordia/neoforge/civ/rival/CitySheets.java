package dev.primordia.neoforge.civ.rival;

import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.mood.TownMood;
import dev.primordia.core.civ.rival.CitySafety;
import dev.primordia.core.civ.rival.CitySheet;
import dev.primordia.core.civ.rival.CityStanding;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.rival.RivalCityRules;
import dev.primordia.core.civ.sheet.Security;
import dev.primordia.core.civ.sheet.SheetRow;
import dev.primordia.core.civ.sheet.SheetRow.Cause;
import dev.primordia.core.civ.sheet.SheetRow.Kind;
import dev.primordia.core.civ.sheet.SheetRules;
import dev.primordia.core.civ.vehicle.PreachRules;
import dev.primordia.core.civ.war.GuardRules;
import dev.primordia.core.sim.Resource;
import dev.primordia.neoforge.civ.SheetTags;
import dev.primordia.neoforge.civ.SheetTags.Shown;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.civ.TownSheets;
import dev.primordia.neoforge.clock.WorldClock;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * The sheet of a rival city (docs/town-sheet.md): the same five numbers as the player's own town, worked out from the city and never saved. A town
 * reads the numbers of the cities it holds and of those it knows ({@link CitySheet#known}); of any other it has met, only what anybody can see.
 */
public final class CitySheets {
    private CitySheets() {}

    /** Empty for a city the town hasn't met. */
    public static Optional<CompoundTag> view(ServerPlayer p, Town t, UUID id) {
        MinecraftServer server = p.server;
        RivalCityData data = RivalCityData.get(server);
        long online = TownSavedData.get(server).onlineDays(t.id()), today = WorldClock.day(server);
        RivalCity c = data.get(id).orElse(null);
        CityStanding s = data.existing(id, t.id()).filter(x -> x.met() || x.holds()).orElse(null);
        if (c == null || s == null) return Optional.empty();
        boolean known = CitySheet.known(s, RivalCities.relation(server, c, t), online);
        CompoundTag tag = new CompoundTag();
        tag.putString("Id", id.toString());
        tag.putString("Name", c.name());
        tag.putString("Kind", s.holds() ? "held" : "rival");
        tag.putBoolean("Known", known);
        tag.putString("Size", c.size().displayName);
        tag.putInt("Level", c.level());
        tag.putString("Ways", c.trait().displayName);
        if (s.holds()) {
            tag.put("Places", TownSheets.places(server, t));
            tag.putString("Held", s.held().orElseThrow().kind().displayName);
            tag.putBoolean("Castle", c.castle());
            tag.putString("Given", Fiefs.holder(server, t, id));
            tag.putBoolean("Gives", dev.primordia.neoforge.civ.Roles.may(server, t, p.getUUID(), dev.primordia.core.civ.TownRoles.Act.LEAD) && RivalCities.members(server, t).size() > 1);
            tag.put("Governor", TownSheets.governor(p, t, id, Governors.governed(s, online)));
            tag.putInt("Pays", RivalCities.pays(server, c, t, s, online));
            if (Governors.governed(s, online)) {
                tag.putString("Focus", Governors.focus(s).displayName);
                tag.putString("Does", Governors.focus(s).does);
            }
            tag.putString("Trouble", Governors.note(server, c, t, s, online));
        }
        tag.put("Rows", SheetTags.rows(known ? rows(server, t, c, s, online, today) : rough(server, c, today)));
        return Optional.of(tag);
    }

    /** What anybody sees from outside. */
    static List<Shown> rough(MinecraftServer server, RivalCity c, long today) {
        CitySheet sheet = CitySheet.of(c, today, Safety.of(server, c));
        String guards = "guards." + sheet.strength();
        return List.of(Shown.rough(Kind.PEOPLE, "size." + c.size().name().toLowerCase(java.util.Locale.ROOT)), Shown.rough(Kind.FOOD, "food." + sheet.food().replace(' ', '_')),
                Shown.rough(Kind.LOYALTY, "band." + TownMood.band(sheet.order()).id()), Shown.rough(Kind.SECURITY, guards), Shown.rough(Kind.MILITIA, "unknown"));
    }

    /** What the sheet says a city's food does in a day, and why. */
    public static List<Cause> forTestsFood(MinecraftServer server, Town t, RivalCity c) {
        return rows(server, t, c, CityStanding.fresh(c.id(), t.id(), 0), 0, dev.primordia.neoforge.clock.WorldClock.day(server)).stream().filter(r -> r.row().kind() == Kind.FOOD).findFirst().orElseThrow().row().causes();
    }

    static List<Shown> rows(MinecraftServer server, Town t, RivalCity c, CityStanding s, long online, long today) {
        // A sleeping city's day does nothing, and the calm of a grand act holds it still.
        boolean still = dev.primordia.neoforge.civ.act.GrandActs.calm(server, c.id()) || EarlyCities.asleep(server, c.id());
        boolean besieged = dev.primordia.neoforge.civ.war.Sieges.shut(server, c.id()); // then nothing comes in
        double tribes = dev.primordia.neoforge.tribe.Villages.share(server, c.id());
        double market = Markets.fed(server, c);
        RivalCityRules.Step step = still ? new RivalCityRules.Step(c, RivalCityRules.Action.IDLE) : RivalCityRules.day(c, today + 1, besieged, tribes, market, Safety.parts(server, c, 1).sum(), RivalActs.mostLevel(server, c));
        RivalCity next = step.city();
        List<Shown> out = new ArrayList<>();

        int grows = next.citizens() - c.citizens();
        List<Cause> people = List.of(Cause.of(grows > 0 ? "city.people.grows" : grows < 0 ? "city.people.hungry" : c.citizens() >= c.housing() ? "city.people.full" : "city.people.steady", grows));
        out.add(new Shown(new SheetRow(Kind.PEOPLE, c.citizens(), grows, SheetRow.NOWHERE, people), c.housing(),
                grows > 0 ? "people.come" : grows < 0 ? "people.leave" : "people.room", grows == 0 ? Math.max(0, c.housing() - c.citizens()) : Math.abs(grows), "", 0));

        long food = c.amount(Resource.FOOD), then = next.amount(Resource.FOOD);
        List<Cause> stores = new ArrayList<>();
        if (!still) {
            long in = RivalCityRules.income(c, tribes).getOrDefault(Resource.FOOD, 0L), eat = RivalCityRules.upkeep(c);
            // What its own land gives, and what its tribes bring on top; one with no tribes at all has fields enough of its own.
            int villages = dev.primordia.neoforge.tribe.Villages.of(server, c.id()).size();
            long fields = villages == 0 ? in : Math.min(in, RivalCityRules.income(c, dev.primordia.neoforge.tribe.Villages.own(server, c.id())).getOrDefault(Resource.FOOD, 0L));
            if (besieged) {
                in = 0;
                stores.add(Cause.of("city.food.siege", 0));
            } else {
                stores.add(Cause.of("city.food.fields", fields));
                if (villages > 0) stores.add(Cause.of("city.food.tribes", in - fields));
                long left = RivalCityRules.income(c, tribes, market).getOrDefault(Resource.FOOD, 0L);
                if (left < in) stores.add(Cause.of("city.food.market", left - in));
                in = left;
            }
            stores.add(Cause.of("food.people", -eat, c.citizens()));
            long rest = then - food - in + eat;
            if (rest != 0) stores.add(Cause.of(rest < 0 ? "city.food.full" : "city.food.short", rest));
        }
        out.add(new Shown(new SheetRow(Kind.FOOD, food, then - food, SheetRow.NOWHERE, stores), c.stock().cap(), "food.days",
                (int) Math.min(99, food / Math.max(1, RivalCityRules.upkeep(c))), "", 0));

        CitySafety.Parts safety = Safety.parts(server, c, 0);
        double safe = safety.sum(), safer = Safety.parts(server, c, 1).sum(), mood = PreachRules.mood(c, today, safe);
        if (s.holds()) {
            RivalCities.Keep k = RivalCities.keep(server, c, t, s, online);
            int change = k.after().holds() ? k.after().loyalty() - s.loyalty() : 0, sum = 0;
            List<Cause> why = new ArrayList<>();
            int[] parts = {k.visited() ? RivalCityRules.VISIT : 0, k.guards(), k.governor(), k.ways(), k.placed(), k.unsafe()};
            String[] names = {"visit", "guards", "governor", "ways", "placed", "unsafe"};
            for (int i = 0; i < parts.length; i++) if (parts[i] != 0) why.add(Cause.of("city.loyalty." + names[i], parts[i]));
            for (int n : parts) sum += n;
            // The rest is how it was won: an Occupied city's unrest, a Partner whose route is cut. At the ends of the scale nothing more fits.
            if (change != sum) why.add(Cause.of(change < sum ? s.loyalty() + sum > 100 ? "city.loyalty.full" : "city.loyalty.unrest" : "city.loyalty.floor", change - sum));
            if (why.isEmpty()) why.add(Cause.of("city.loyalty.steady", 0));
            out.add(new Shown(new SheetRow(Kind.LOYALTY, s.loyalty(), change, SheetRow.NOWHERE, why), 100, "city.loyal", 0,
                    s.held().orElseThrow().kind() == dev.primordia.core.civ.rival.HeldKind.OCCUPIED ? "city.loyalty" : "", RivalCityRules.REBEL_BELOW));
        } else {
            SheetRow r = SheetRules.loyalty(mood, still ? mood : PreachRules.mood(next, today + 1, safer), PreachRules.rows(c, today, safe));
            out.add(new Shown(new SheetRow(r.kind(), r.value(), r.change(), SheetRow.NOWHERE, r.causes()), 100, "loyalty." + TownMood.band(mood).id(), 0, "city.mood", 0));
        }

        int guards = c.guards(today), after = c.guards(today + 1), needed = Security.needed(c.citizens());
        List<Cause> watch = new ArrayList<>();
        watch.add(Cause.of("city.security.quiet", CitySafety.BARE));
        watch.add(Cause.of("city.security.guards", safety.guards() - CitySafety.BARE, guards));
        if (safety.robbed() < 0) watch.add(Cause.of("city.security.robbed", safety.robbed()));
        if (safety.beaten() > 0) watch.add(Cause.of("city.security.beaten", safety.beaten()));
        if (safety.tribes() < 0) watch.add(Cause.of("city.security.raided", safety.tribes()));
        if (safety.siege() < 0) watch.add(Cause.of("city.security.siege", safety.siege()));
        if (safety.market() < 0) watch.add(Cause.of("city.security.market", safety.market()));
        out.add(new Shown(new SheetRow(Kind.SECURITY, safe, safer - safe, SheetRow.NOWHERE, watch), 100,
                guards >= needed ? "city.safety." + CitySafety.band(safe) : "security.few", needed - guards, s.holds() ? "city.security.held" : "city.security", 0));

        int militia = GuardRules.militia(guards);
        out.add(new Shown(new SheetRow(Kind.MILITIA, militia, GuardRules.militia(after) - militia, SheetRow.NOWHERE, List.of(Cause.of("city.militia.guards", militia, guards))),
                c.citizens(), "militia.arms", 0, "", 0));
        return out;
    }
}
