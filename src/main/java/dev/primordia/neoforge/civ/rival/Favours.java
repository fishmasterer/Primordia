package dev.primordia.neoforge.civ.rival;

import dev.primordia.api.event.CityEvent;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.rival.ChiefFavours;
import dev.primordia.core.civ.rival.ChiefTalk;
import dev.primordia.core.civ.rival.CityStanding;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.money.MoneyRules;
import dev.primordia.core.sim.Resource;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.civ.TownStores;
import dev.primordia.neoforge.money.Money;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.neoforged.neoforge.common.NeoForge;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * A chief's favours and news, in the world ({@link ChiefFavours}): what a rival city's chief does for a town beyond
 * greeting it. Kept in the town's standing with the city, under the dealings progress, so the save format is unchanged.
 */
public final class Favours {
    private Favours() {}

    /** Whether the town holds the city. */
    static boolean held(MinecraftServer server, RivalCity c, Town t) {
        return RivalCityData.get(server).existing(c.id(), t.id()).map(CityStanding::holds).orElse(false);
    }

    /** How the chief feels about the town now. */
    static ChiefTalk.Mood mood(MinecraftServer server, RivalCity c, Town t) {
        boolean attacked = RivalCityData.get(server).existing(c.id(), t.id()).map(CityStanding::attacked).orElse(false);
        return ChiefTalk.mood(c.trait(), RivalCities.relation(server, c, t), attacked);
    }

    /** Whether the chief talks of favours and news with this town at all: not a free or Charter city. */
    static boolean open(MinecraftServer server, RivalCity c) {
        return dev.primordia.neoforge.PrimordiaConfig.get(dev.primordia.neoforge.PrimordiaConfig.RIVALS) && !FreeCities.is(server, c.id()) && !RivalCityData.get(server).isCharter(c.id());
    }

    /** Whether the favour is the large one. */
    static boolean large(MinecraftServer server, RivalCity c, Town t) {
        return ChiefFavours.large(mood(server, c, t), held(server, c, t));
    }

    /** Why the chief grants no favour now, if anything. */
    public static Optional<ChiefFavours.Refusal> refusal(MinecraftServer server, RivalCity c, Town t) {
        long online = Dealings.online(server, t.id());
        Optional<ChiefFavours.Refusal> no = ChiefFavours.refusal(mood(server, c, t), held(server, c, t), Dealings.get(server, c.id(), t.id(), ChiefFavours.DAY), online);
        if (no.isPresent()) return no;
        if (ChiefFavours.kind(c.trait()) == ChiefFavours.Kind.SECRET && unmet(server, t).isEmpty()) return Optional.of(ChiefFavours.Refusal.NOTHING_TO_TELL);
        return Optional.empty();
    }

    /** Why not, in words for the button. */
    static String words(ChiefFavours.Refusal r, MinecraftServer server, RivalCity c, Town t) {
        return switch (r) {
            case NOT_WARM -> c.name() + " grants favours only to towns it thinks well of: relation " + ChiefTalk.WARM + " or more. It's at " + RivalCities.relation(server, c, t) + ".";
            case RESTING -> {
                long days = ChiefFavours.rest(Dealings.get(server, c.id(), t.id(), ChiefFavours.DAY), Dealings.online(server, t.id()));
                yield "It gave a favour lately. Ask again in " + days + " day" + (days == 1 ? "" : "s") + ".";
            }
            case NOTHING_TO_TELL -> "It knows of no city you haven't found already.";
        };
    }

    /** The favour's line on the button. */
    static String effect(MinecraftServer server, RivalCity c, Town t) {
        boolean large = large(server, c, t);
        String line = ChiefFavours.effect(ChiefFavours.kind(c.trait()), large, Money.number(ChiefFavours.purse(c.level(), large)) + " [money]");
        return held(server, c, t) ? line + " Your own city asks nothing for it." : line + " Relation -" + ChiefFavours.COST + ".";
    }

    /** A member asks the chief for its favour. Returns whether it was granted. */
    public static boolean ask(ServerPlayer p, RivalCity c, Town t) {
        MinecraftServer server = p.server;
        if (!open(server, c)) return false;
        Optional<ChiefFavours.Refusal> no = refusal(server, c, t);
        if (no.isPresent()) {
            Notify.bar(p, net.minecraft.network.chat.Component.literal(words(no.get(), server, c, t)).withStyle(net.minecraft.ChatFormatting.YELLOW));
            return false;
        }
        boolean held = held(server, c, t), large = large(server, c, t);
        long online = Dealings.online(server, t.id());
        ChiefFavours.Kind kind = ChiefFavours.kind(c.trait());
        String did = switch (kind) {
            case SOLDIERS -> {
                int n = Dealings.get(server, c.id(), t.id(), ChiefFavours.SOLDIERS) + ChiefFavours.soldiers(large);
                Dealings.put(server, c.id(), t.id(), ChiefFavours.SOLDIERS, n);
                Dealings.put(server, c.id(), t.id(), ChiefFavours.SOLDIERS_UNTIL, (int) online + ChiefFavours.SOLDIER_DAYS + 1);
                yield "its soldiers will meet the next raid on the road";
            }
            case PURSE -> {
                int sum = ChiefFavours.purse(c.level(), large);
                Money.earnFund(server, t.id(), sum, MoneyRules.CITY_FAVOUR);
                yield Money.number(sum) + " for the town's fund";
            }
            case BLESSING -> {
                int ticks = ChiefFavours.blessingSeconds(large) * 20;
                for (UUID id : RivalCities.members(server, t)) {
                    ServerPlayer m = server.getPlayerList().getPlayer(id);
                    if (m == null) continue;
                    m.addEffect(new MobEffectInstance(MobEffects.REGENERATION, ticks, 0));
                    m.addEffect(new MobEffectInstance(MobEffects.HERO_OF_THE_VILLAGE, ticks, large ? 1 : 0));
                }
                yield "a blessing on everyone in the town who is on";
            }
            case MASONS -> {
                int n = ChiefFavours.masons(large);
                TownStores.add(server, t.id(), Resource.MATERIALS, n, MoneyRules.CITY_FAVOUR);
                yield n + " materials for the stockpile";
            }
            case SECRET -> {
                List<String> told = new ArrayList<>();
                for (RivalCity o : unmet(server, t)) {
                    if (told.size() >= ChiefFavours.secrets(large)) break;
                    reveal(server, o, t);
                    told.add(o.name() + " (" + o.trait().displayName + ", at " + o.x() + ", " + o.z() + ")");
                }
                yield "where to find " + String.join(" and ", told) + ", now on the Atlas";
            }
        };
        Dealings.put(server, c.id(), t.id(), ChiefFavours.DAY, (int) online + 1);
        if (!held) RivalCities.addRelation(server, c.id(), t.id(), -ChiefFavours.COST, "a favour asked");
        p.serverLevel().playSound(null, p.blockPosition(), PrimordiaSounds.CITY_AGREES.get(), SoundSource.NEUTRAL, 0.8f, 1);
        Notify.newsAll(server, RivalCities.members(server, t), Notify.Tone.NEWS, "civ.favours.granted", p.getGameProfile().getName(), c.name(), did);
        return true;
    }

    /** The cities on the town's Atlas it hasn't met, nearest to its Hall first. */
    public static List<RivalCity> unmet(MinecraftServer server, Town t) {
        RivalCityData data = RivalCityData.get(server);
        List<RivalCity> out = new ArrayList<>();
        for (UUID id : RivalCities.ensureRing(server, t)) {
            Optional<RivalCity> o = data.get(id);
            if (o.isEmpty() || !o.get().dim().equals(t.hall().dim())) continue; // a city not built yet still has its place
            if (data.existing(id, t.id()).map(CityStanding::met).orElse(false)) continue;
            out.add(o.get());
        }
        out.sort(Comparator.comparingDouble(o -> RivalActs.distance(o, t)));
        return out;
    }

    /** A chief tells the town where a city is: the town has met it, as if one of its members had walked there. */
    static void reveal(MinecraftServer server, RivalCity o, Town t) {
        RivalCityData data = RivalCityData.get(server);
        long online = Dealings.online(server, t.id());
        data.put(data.standing(o.id(), t.id(), online).metNow());
        if (!o.met()) data.put(o.metNow());
        NeoForge.EVENT_BUS.post(new CityEvent.Met(server, o.id(), t.id()));
    }

    // ---- soldiers against a raid --------------------------------------------------------------------------------

    /**
     * A raid on the town is starting: the soldiers every Martial chief lent it, and still waiting, meet the raiders on
     * the road and go home. Returns how many raiders they stop, and tells the town who sent them.
     */
    public static int meetRaid(MinecraftServer server, Town t, String raider) {
        RivalCityData data = RivalCityData.get(server);
        long online = Dealings.online(server, t.id());
        int stopped = 0;
        List<String> who = new ArrayList<>();
        for (UUID id : data.atlas(t.id())) {
            if (data.existing(id, t.id()).isEmpty()) continue;
            int n = Dealings.get(server, id, t.id(), ChiefFavours.SOLDIERS);
            if (n <= 0) continue;
            boolean waiting = Dealings.get(server, id, t.id(), ChiefFavours.SOLDIERS_UNTIL) > online;
            Dealings.put(server, id, t.id(), ChiefFavours.SOLDIERS, 0);
            if (!waiting) continue;
            stopped += n;
            data.get(id).ifPresent(c -> who.add(c.name()));
        }
        if (stopped > 0)
            Notify.newsAll(server, RivalCities.members(server, t), Notify.Tone.NEWS, "civ.favours.soldiers_met", String.join(" and ", who), raider, stopped);
        return stopped;
    }

    // ---- news -----------------------------------------------------------------------------------------------------

    /** What the chief has heard: who has the town in its sights, a raid on its way, quarrels between cities, and the weakest city near it. */
    public static List<String> news(MinecraftServer server, RivalCity c, Town t) {
        RivalCityData data = RivalCityData.get(server);
        List<ChiefFavours.Rumour> heard = new ArrayList<>();
        if (RivalMinds.nemesis(server, c.id()).filter(t.id()::equals).isPresent()) heard.add(new ChiefFavours.Rumour(ChiefFavours.Topic.US_AGAINST_YOU, Civilizations.label(server, c)));
        java.util.Set<UUID> sides = new java.util.HashSet<>(List.of(Civilizations.seat(server, c.id()))); // a civilization's quarrel is told once
        dev.primordia.neoforge.civ.war.TownRaids.Data.get(server).of(t.id()).announced().flatMap(data::get)
                .ifPresent(o -> heard.add(new ChiefFavours.Rumour(ChiefFavours.Topic.RAID_COMING, o.name())));
        RivalCity weakest = null;
        for (UUID id : data.atlas(t.id())) {
            if (id.equals(c.id())) continue;
            Optional<RivalCity> o = data.get(id);
            if (o.isEmpty() || !o.get().placed() || data.existing(id, t.id()).filter(CityStanding::met).isEmpty()) continue;
            Optional<UUID> aim = sides.add(Civilizations.seat(server, id)) ? RivalMinds.nemesis(server, id) : Optional.empty();
            if (aim.filter(t.id()::equals).isPresent()) heard.add(new ChiefFavours.Rumour(ChiefFavours.Topic.AGAINST_YOU, Civilizations.label(server, o.get())));
            else aim.flatMap(data::get).ifPresent(b -> heard.add(new ChiefFavours.Rumour(ChiefFavours.Topic.AT_ODDS, Civilizations.label(server, o.get()), Civilizations.label(server, b))));
            boolean free = RivalActs.holder(server, id).isEmpty() && !FreeCities.is(server, id) && !data.isCharter(id);
            if (free && (weakest == null || o.get().strength() < weakest.strength())) weakest = o.get();
        }
        if (weakest != null) heard.add(new ChiefFavours.Rumour(ChiefFavours.Topic.WEAKEST, weakest.name()));
        List<String> out = new ArrayList<>();
        out.add(ChiefFavours.newsOpening(c.trait()));
        out.addAll(ChiefFavours.news(c.trait(), t.name(), heard, 3, CityMarket.news(server, t)));
        return out;
    }
}
