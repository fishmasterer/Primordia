package dev.primordia.neoforge.civ;

import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import dev.primordia.core.civ.Ending;
import dev.primordia.core.civ.EndingSteps;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.UnionRules;
import dev.primordia.core.civ.rival.CityStanding;
import dev.primordia.neoforge.civ.rival.FreeCities;
import dev.primordia.neoforge.civ.rival.RivalActs;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.civ.rival.RivalCityData;
import dev.primordia.neoforge.faction.Relations;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * The ending by alliance ({@link UnionRules}): when every city left on its Atlas is an ally, the town is offered a union. The
 * leader accepts on the Towns page or with {@code /town unite}, asked twice because it ends the stage for good.
 */
public final class Union {
    private Union() {}

    /** A second press within this many ticks accepts. */
    static final int CONFIRM_TICKS = 600;
    private static final ServerScoped<Map<UUID, Long>> ASKED = ServerScoped.perPlayer(HashMap::new); // memory-only: which leader was just asked

    public static void register() {
        NeoForge.EVENT_BUS.addListener((RegisterCommandsEvent e) -> e.getDispatcher().register(Commands.literal("town")
                .then(Commands.literal("unite").executes(Union::command))));
    }

    private static int command(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        return press(c.getSource().getPlayerOrException()) ? 1 : 0;
    }

    /**
     * How every city on the town's Atlas stands to it. The contested middle never counts, as on the Spire. A ruler's treaty is for all its
     * cities, so each must also like the town by itself before it counts as an ally.
     */
    private static Map<UUID, UnionRules.Stand> atlas(MinecraftServer server, Town t) {
        RivalCityData data = RivalCityData.get(server);
        Map<UUID, UnionRules.Stand> out = new java.util.LinkedHashMap<>();
        for (UUID id : data.stageAtlas(t.id())) {
            if (FreeCities.is(server, id)) continue;
            UUID flies = RivalActs.Data.get(server).absorbedBy(id).orElse(id);
            Optional<CityStanding> mine = data.existing(flies, t.id());
            UnionRules.Stand s = mine.filter(CityStanding::holds).isPresent() ? UnionRules.Stand.OWN
                    : dev.primordia.neoforge.civ.rival.Dealings.treaty(server, flies, t.id()) && data.get(flies).filter(c -> UnionRules.likes(RivalCities.relation(server, c, t))).isPresent()
                    ? UnionRules.Stand.ALLIED : UnionRules.Stand.OUT;
            if (s != UnionRules.Stand.OWN)
                for (CityStanding other : data.standingsOf(flies)) {
                    if (!other.holds() || other.town().equals(t.id()) || TownSavedData.get(server).get(other.town()).isEmpty()) continue;
                    boolean ally = Relations.allied(server, dev.primordia.core.faction.Side.town(t.id()), dev.primordia.core.faction.Side.town(other.town()));
                    s = ally ? UnionRules.Stand.ALLIED : UnionRules.Stand.TAKEN;
                    if (ally) break;
                }
            out.put(id, s);
        }
        return out;
    }

    public static UnionRules.Count count(MinecraftServer server, Town t) {
        RivalCityData data = RivalCityData.get(server);
        int charters = (int) data.charters(t.id()).stream().filter(id -> data.existing(id, t.id()).map(CityStanding::holds).orElse(false)).count();
        return UnionRules.count(List.copyOf(atlas(server, t).values()), charters);
    }

    /** The cities still to win over for a union, and what each lacks. */
    static List<EndingSteps.Left> left(MinecraftServer server, Town t) {
        RivalCityData data = RivalCityData.get(server);
        List<EndingSteps.Left> out = new ArrayList<>();
        atlas(server, t).forEach((id, s) -> {
            if (s != UnionRules.Stand.OUT) return;
            data.get(RivalActs.Data.get(server).absorbedBy(id).orElse(id)).ifPresent(c -> out.add(new EndingSteps.Left(c.name(), UnionRules.likes(RivalCities.relation(server, c, t)),
                    dev.primordia.neoforge.civ.rival.Dealings.treaty(server, c.id(), t.id()), Math.hypot(c.x() - t.hall().x(), c.z() - t.hall().z()))));
        });
        return out;
    }

    /** Whether the allies' offer stands. */
    public static boolean offered(MinecraftServer server, Town t) {
        return RivalCities.enabled() && !Spire.raised(server, t.id()) && count(server, t).ready();
    }

    /** At dawn: the allies make their offer, once each time it comes to stand. */
    public static void dawn(MinecraftServer server, Town t) {
        Spire.Data d = Spire.Data.get(server);
        if (!offered(server, t)) {
            if (d.offered.remove(t.id())) d.setDirty();
            return;
        }
        if (!d.offered.add(t.id())) return;
        d.setDirty();
        Notify.eventAll(server, RivalCities.members(server, t), "town", "civ.union.offer", t.name());
    }

    /** Whether this leader has been asked, and the next press accepts. */
    static boolean asked(ServerPlayer p) {
        Long at = ASKED.get().get(p.getUUID());
        return at != null && p.level().getGameTime() - at <= CONFIRM_TICKS;
    }

    /** The leader answers the offer: the first press asks, the second makes the union. Returns whether it was made. */
    public static boolean press(ServerPlayer p) {
        Optional<Town> town = RivalCities.townOf(p.server, p.getUUID());
        if (town.isEmpty() || !RivalCities.enabled()) {
            Notify.bar(p, Notify.Tone.NOTE, "civ.diplomacy.found_first");
            return false;
        }
        Town t = town.get();
        UnionRules.Count c = count(p.server, t);
        Optional<UnionRules.Refusal> no = UnionRules.refusal(t.leader().equals(p.getUUID()), Spire.raised(p.server, t.id()), c);
        if (no.isPresent()) {
            switch (no.get()) {
                case NOT_LEADER -> Notify.news(p, Notify.Tone.NOTE, "civ.union.no.not_leader");
                case OVER -> Notify.news(p, Notify.Tone.NOTE, "civ.union.no.over", t.name());
                case FEW_CITIES -> Notify.news(p, Notify.Tone.NOTE, "civ.union.no.few_cities", UnionRules.CITIES, c.cities());
                case NOT_ALL -> Notify.news(p, Notify.Tone.NOTE, "civ.union.no.not_all", c.allied(), c.out() + c.taken());
            }
            return false;
        }
        if (!asked(p)) {
            ASKED.get().put(p.getUUID(), p.level().getGameTime());
            Notify.news(p, Notify.Tone.NEWS, "civ.union.sure", c.allied());
            return false;
        }
        ASKED.get().remove(p.getUUID());
        unite(p, t);
        return true;
    }

    /** The stage ends. Every ally stays an ally, in its own colour and with its own ruler. */
    private static void unite(ServerPlayer leader, Town t) {
        Spire.ended(leader, t, Spire.foot(leader.server, t), Ending.UNION, false, Map.of(), allies(leader.server, t));
    }

    /** The cities on the town's Atlas that are its allies now. */
    static List<UUID> allies(MinecraftServer server, Town t) {
        List<UUID> out = new ArrayList<>();
        atlas(server, t).forEach((id, s) -> { if (s == UnionRules.Stand.ALLIED) out.add(id); });
        return out;
    }
}
