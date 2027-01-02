package dev.primordia.neoforge.civ;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.logging.LogUtils;
import dev.primordia.core.civ.CivTuning;
import dev.primordia.core.civ.mood.MoodTuning;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.network.CivTuningPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimplePreparableReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;
import org.slf4j.Logger;

import java.io.Reader;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Reads {@code data/primordia/civ_tuning.json}, the civilization stage's own numbers, on load and {@code /reload}. Each
 * section goes to the pure class that holds it ({@code mood}: {@link MoodTuning}; {@code vehicles}: {@link dev.primordia.core.civ.vehicle.FleetTuning};
 * {@code drivers}: {@link dev.primordia.core.civ.vehicle.DriverSkill.Tuning}; {@code acts}: {@link dev.primordia.core.civ.act.GrandActTuning};
 * {@code missions}: {@link dev.primordia.core.civ.rival.CityMissions};
 * {@code difficulty}: {@link dev.primordia.core.civ.CivDifficulty}; {@code wellsprings}: {@link dev.primordia.core.civ.WellspringTuning}; {@code rivals}: {@link dev.primordia.core.civ.rival.AimTuning}; {@code income}: {@link dev.primordia.core.civ.IncomeTuning}; {@code market}: {@link dev.primordia.core.civ.rival.MarketTuning}; {@code sieges}: {@link dev.primordia.core.civ.war.SiegeTuning}; {@code siege_machines}: {@link dev.primordia.core.civ.war.MachineTuning}; {@code squads}: {@link dev.primordia.core.civ.war.SquadTuning}; {@code wounds}: {@link dev.primordia.core.civ.war.WoundTuning}; {@code chain}: {@link dev.primordia.core.people.ChainTuning}; {@code contests}: {@link dev.primordia.core.contest.TrialTuning}; {@code money_scale}, {@code bars} and {@code dealings}: {@link CivTuning}). A data pack replaces the whole file;
 * a number it leaves out keeps its usual value.
 */
public final class CivTuningFile extends SimplePreparableReloadListener<String> {
    private static final Logger LOG = LogUtils.getLogger();
    private static final ResourceLocation FILE = ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "civ_tuning.json");
    private static volatile String text = "{}";

    @Override
    protected String prepare(ResourceManager resources, ProfilerFiller profiler) {
        var file = resources.getResource(FILE);
        if (file.isEmpty()) return "{}";
        try (Reader r = file.get().openAsReader()) {
            return JsonParser.parseReader(r).toString();
        } catch (Exception e) {
            LOG.error("Could not read {}; the usual numbers are used", FILE, e);
            return "{}";
        }
    }

    @Override
    protected void apply(String json, ResourceManager resources, ProfilerFiller profiler) {
        text = json;
        use(json);
    }

    /** Puts a file's numbers to use: the server's own, and on a client what its server sent. */
    public static void use(String json) {
        List<String> problems = new ArrayList<>();
        Map<String, Double> mood = new LinkedHashMap<>(), look = new LinkedHashMap<>(), levels = new LinkedHashMap<>(), vehicles = new LinkedHashMap<>(), springs = new LinkedHashMap<>(), acts = new LinkedHashMap<>(), difficulty = new LinkedHashMap<>(), missions = new LinkedHashMap<>(), rivals = new LinkedHashMap<>(), offers = new LinkedHashMap<>(), demands = new LinkedHashMap<>(), bargain = new LinkedHashMap<>(), income = new LinkedHashMap<>(), market = new LinkedHashMap<>(), sieges = new LinkedHashMap<>(), squads = new LinkedHashMap<>(), wounds = new LinkedHashMap<>(), battles = new LinkedHashMap<>(), courage = new LinkedHashMap<>(), peoples = new LinkedHashMap<>(), chain = new LinkedHashMap<>(), contests = new LinkedHashMap<>(), skill = new LinkedHashMap<>(), drivers = new LinkedHashMap<>(), machines = new LinkedHashMap<>(), heroes = new LinkedHashMap<>();
        try {
            JsonObject root = JsonParser.parseString(json).getAsJsonObject();
            section(root, "mood", mood, problems);
            section(root, "look", look, problems);
            section(root, "levels", levels, problems);
            section(root, "vehicles", vehicles, problems);
            section(root, "drivers", drivers, problems);
            section(root, "heroes", heroes, problems);
            section(root, "acts", acts, problems);
            section(root, "wellsprings", springs, problems);
            section(root, "difficulty", difficulty, problems);
            section(root, "missions", missions, problems);
            section(root, "rivals", rivals, problems);
            section(root, "offers", offers, problems);
            section(root, "income", income, problems);
            section(root, "market", market, problems);
            section(root, "demands", demands, problems);
            section(root, "bargain", bargain, problems);
            section(root, "sieges", sieges, problems);
            section(root, "siege_machines", machines, problems);
            section(root, "squads", squads, problems);
            section(root, "wounds", wounds, problems);
            section(root, "battles", battles, problems);
            section(root, "courage", courage, problems);
            section(root, "peoples", peoples, problems);
            section(root, "chain", chain, problems);
            section(root, "contests", contests, problems);
            section(root, "skill", skill, problems);
        } catch (RuntimeException e) {
            problems.add("not a JSON object of sections");
        }
        MoodTuning.use(MoodTuning.read(mood, problems));
        dev.primordia.core.civ.IncomeTuning.use(dev.primordia.core.civ.IncomeTuning.read(income, problems));
        dev.primordia.core.civ.rival.MarketTuning.use(dev.primordia.core.civ.rival.MarketTuning.read(market, problems));
        dev.primordia.core.civ.LookTuning.use(dev.primordia.core.civ.LookTuning.read(look, problems));
        dev.primordia.core.civ.LevelTuning.use(dev.primordia.core.civ.LevelTuning.read(levels, problems));
        dev.primordia.core.civ.vehicle.FleetTuning.use(dev.primordia.core.civ.vehicle.FleetTuning.read(vehicles, problems));
        dev.primordia.core.civ.vehicle.DriverSkill.Tuning.use(dev.primordia.core.civ.vehicle.DriverSkill.Tuning.read(drivers, problems));
        dev.primordia.core.civ.hero.ErrandTuning.use(dev.primordia.core.civ.hero.ErrandTuning.read(heroes, problems));
        dev.primordia.core.civ.act.GrandActTuning.use(dev.primordia.core.civ.act.GrandActTuning.read(acts, problems));
        dev.primordia.core.civ.WellspringTuning.use(dev.primordia.core.civ.WellspringTuning.read(springs, problems));
        dev.primordia.core.civ.CivDifficulty.use(difficulty, problems);
        dev.primordia.core.civ.rival.CityMissions.use(dev.primordia.core.civ.rival.CityMissions.Tuning.read(missions, problems));
        dev.primordia.core.civ.rival.AimTuning.use(dev.primordia.core.civ.rival.AimTuning.read(rivals, problems));
        dev.primordia.core.civ.rival.OfferTuning.use(dev.primordia.core.civ.rival.OfferTuning.read(offers, problems));
        dev.primordia.core.civ.rival.DemandTuning.use(dev.primordia.core.civ.rival.DemandTuning.read(demands, problems));
        dev.primordia.core.civ.rival.BargainTuning.use(dev.primordia.core.civ.rival.BargainTuning.read(bargain, problems));
        dev.primordia.core.civ.war.SiegeTuning.use(dev.primordia.core.civ.war.SiegeTuning.read(sieges, problems));
        dev.primordia.core.civ.war.MachineTuning.use(dev.primordia.core.civ.war.MachineTuning.read(machines, problems));
        dev.primordia.core.civ.war.SquadTuning.use(dev.primordia.core.civ.war.SquadTuning.read(squads, problems));
        dev.primordia.core.battle.BattleTuning.use(dev.primordia.core.battle.BattleTuning.read(battles, problems));
        dev.primordia.core.battle.CourageTuning.use(dev.primordia.core.battle.CourageTuning.read(courage, problems));
        dev.primordia.core.battle.BreedTuning.use(dev.primordia.core.battle.BreedTuning.read(peoples, problems));
        dev.primordia.core.people.ChainTuning.use(dev.primordia.core.people.ChainTuning.read(chain, problems));
        dev.primordia.core.contest.TrialTuning.use(dev.primordia.core.contest.TrialTuning.read(contests, problems));
        dev.primordia.core.battle.SkillTuning.use(dev.primordia.core.battle.SkillTuning.read(skill, problems));
        dev.primordia.core.civ.war.WoundTuning.use(dev.primordia.core.civ.war.WoundTuning.read(wounds, problems));
        try {
            CivTuning.use(JsonParser.parseString(json));
        } catch (RuntimeException e) {
            problems.add("money_scale, bars or dealings: " + e.getMessage() + "; the usual numbers are used for all three");
            CivTuning.use(null);
        }
        for (String p : problems) LOG.warn("{}: {}", FILE, p);
    }

    private static void section(JsonObject root, String name, Map<String, Double> into, List<String> problems) {
        if (root.has(name)) root.getAsJsonObject(name).entrySet().forEach(e -> {
            try {
                into.put(e.getKey(), e.getValue().getAsDouble());
            } catch (RuntimeException bad) {
                problems.add(name + " number " + e.getKey() + " is not a number");
            }
        });
    }

    public static CivTuningPayload payload() {
        return new CivTuningPayload(text);
    }
}
