package dev.primordia.neoforge.civ;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.primordia.core.civ.CityPlan;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.TownBuilding;
import dev.primordia.core.civ.TownDraft;
import dev.primordia.core.civ.TownRoles;
import dev.primordia.core.civ.WardPlan;
import dev.primordia.core.ownership.Owner;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.save.SaveFormats;
import dev.primordia.neoforge.save.WorldCodecs;
import dev.primordia.neoforge.save.WorldStore;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.work.WorkData;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * What a town has pencilled in on its plan ({@link TownDraft}), and the queue that builds it. While the queue runs, the builders
 * start on the first building the town is large enough for as soon as its price is there: materials from the stockpile, money
 * from the town's fund, never from a player's purse. Nothing overtakes it; the planner says what it waits for. What the town's
 * wards are for ({@link TownWards}) is kept in the same file.
 */
public final class TownDrafts {
    private TownDrafts() {}

    record Kept(Map<UUID, TownDraft> towns, Map<UUID, WardPlan> wards) {
        private static final Codec<TownDraft.Entry> ENTRY = RecordCodecBuilder.create(i -> i.group(
                WorldCodecs.byId(TownBuilding::byId, (TownBuilding b) -> b.id, "building").fieldOf("Kind").forGetter(TownDraft.Entry::kind),
                WorldCodecs.byName(CityPlan.Quarter.class).fieldOf("Quarter").forGetter(e -> e.plot().quarter()),
                WorldCodecs.field(Codec.INT, "Ex", 0).forGetter(e -> e.plot().ex()),
                WorldCodecs.field(Codec.INT, "Ez", 0).forGetter(e -> e.plot().ez()),
                WorldCodecs.flag("Ward").forGetter(TownDraft.Entry::ward)
        ).apply(i, (kind, q, ex, ez, ward) -> new TownDraft.Entry(kind, new CityPlan.Plot(q, ex, ez), ward)));
        private static final Codec<TownDraft> DRAFT = RecordCodecBuilder.create(i -> i.group(
                WorldCodecs.field(WorldCodecs.list(ENTRY), "Entries", List.<TownDraft.Entry>of()).forGetter(TownDraft::entries),
                WorldCodecs.flag("Building").forGetter(TownDraft::building)
        ).apply(i, TownDraft::new));
        private static final Codec<Map.Entry<CityPlan.Plot, WardPlan.Ward>> WARD = RecordCodecBuilder.create(i -> i.group(
                WorldCodecs.byId(WardPlan.Purpose::byId, (WardPlan.Purpose p) -> p.id, "ward purpose").fieldOf("For").forGetter(e -> e.getValue().purpose()),
                WorldCodecs.byName(CityPlan.Quarter.class).fieldOf("Quarter").forGetter(e -> e.getKey().quarter()),
                WorldCodecs.field(Codec.INT, "Ex", 0).forGetter(e -> e.getKey().ex()),
                WorldCodecs.field(Codec.INT, "Ez", 0).forGetter(e -> e.getKey().ez()),
                WorldCodecs.flag("Fill").forGetter(e -> e.getValue().fill()),
                WorldCodecs.flag("Named").forGetter(e -> e.getValue().named())
        ).apply(i, (purpose, q, ex, ez, fill, named) -> Map.entry(new CityPlan.Plot(q, ex, ez), new WardPlan.Ward(purpose, fill, named))));
        private static final Codec<WardPlan> WARDS = RecordCodecBuilder.create(i -> i.group(
                WorldCodecs.field(WorldCodecs.list(WARD), "Wards", List.<Map.Entry<CityPlan.Plot, WardPlan.Ward>>of()).forGetter(w -> List.copyOf(w.wards().entrySet())),
                WorldCodecs.field(Codec.INT, "Reserve", WardPlan.NONE.reserve()).forGetter(WardPlan::reserve),
                WorldCodecs.flag("Asks").forGetter(w -> !w.own()) // only where the citizens may not choose wards, so older files stay as they are
        ).apply(i, (wards, reserve, asks) -> {
            WardPlan p = WardPlan.NONE.reserve(reserve).own(!asks);
            for (var w : wards) p = p.with(w.getKey(), w.getValue());
            return p;
        }));
        static final Codec<Kept> CODEC = RecordCodecBuilder.create(i -> i.group(
                WorldCodecs.field(WorldCodecs.map(WorldCodecs.UUID_TEXT, DRAFT), "Towns", Map.<UUID, TownDraft>of()).forGetter(Kept::towns),
                WorldCodecs.field(WorldCodecs.map(WorldCodecs.UUID_TEXT, WARDS), "Wards", Map.<UUID, WardPlan>of()).forGetter(Kept::wards)
        ).apply(i, Kept::new));
    }

    public static final class Data extends WorldStore<Kept> {
        public static final String NAME = "primordia_town_drafts";
        public static final Kind<Kept, Data> KIND = WorldStore.kind(NAME, SaveFormats.TOWN_DRAFTS, Kept.CODEC, () -> new Kept(Map.of(), Map.of()), Data::new);
        public static final Factory<Data> FACTORY = KIND.factory();

        private Data(Kept k) {
            super(KIND, k);
        }

        static Data get(MinecraftServer server) {
            return KIND.get(server);
        }
    }

    static void register() {
        WorldClock.every(100, TownDrafts::tick);
        WorldClock.every(100, TownWards::tick);
    }

    public static TownDraft of(MinecraftServer server, UUID town) {
        return Data.get(server).get().towns().getOrDefault(town, TownDraft.NONE);
    }

    static void set(MinecraftServer server, UUID town, TownDraft d) {
        if (!d.equals(of(server, town)) || d.entries().isEmpty() && Data.get(server).get().towns().containsKey(town)) Data.get(server).update(k -> new Kept(d.entries().isEmpty() ? WorldCodecs.without(k.towns(), town) : WorldCodecs.with(k.towns(), town, d), k.wards()));
    }

    // ---- what the planner asks ------------------------------------------------------------------------------------------

    /** Changes a town's draft: {@code add kind plot}, {@code rub}, {@code up} or {@code down} and a plot, {@code clear}, {@code start} or {@code pause}. Returns what to tell the player, or null. */
    static Component change(ServerPlayer p, Town t, String[] a) {
        if (!Roles.may(p.server, t, p.getUUID(), TownRoles.Act.BUILD)) return Notify.text("civ.planner.no.not_you");
        var built = TownSavedData.get(p.server).buildings(t.id());
        TownDraft d = of(p.server, t.id()).fitting(built);
        switch (a[0]) {
            case "add" -> {
                Optional<TownBuilding> kind = a.length < 5 ? Optional.empty() : TownBuilding.byId(a[1]);
                if (kind.isEmpty()) return null;
                CityPlan.Plot plot = Planner.plot(a, 2);
                TownDraft.Entry whole = plot.ward().map(w -> new TownDraft.Entry(kind.get(), w.get(0), true)).orElse(null);
                TownDraft.Entry e = whole != null && dev.primordia.core.civ.TownForms.wardSized(kind.get()) && d.refusal(whole, built).isEmpty() ? whole : new TownDraft.Entry(kind.get(), plot, false);
                Optional<TownBuilding.Refusal> no = d.refusal(e, built);
                if (no.isPresent()) return Component.literal(TownBuildings.describe(no.get(), kind.get()));
                d = d.with(e);
            }
            case "rub" -> d = d.without(Planner.plot(a, 1));
            case "up" -> d = d.moved(Planner.plot(a, 1), -1);
            case "down" -> d = d.moved(Planner.plot(a, 1), 1);
            case "clear" -> d = TownDraft.NONE;
            case "start" -> {
                if (d.building()) return null; // asked again: the queue keeps its own pace
                d = d.building(true);
            }
            case "pause" -> d = d.building(false);
            default -> { return null; }
        }
        set(p.server, t.id(), d);
        if (a[0].equals("start")) step(p.server, t);
        return null;
    }

    // ---- the queue --------------------------------------------------------------------------------------------------------

    /** Looks at every town's queue once. */
    public static void tick(MinecraftServer server) {
        TownSavedData towns = TownSavedData.get(server);
        for (UUID id : List.copyOf(Data.get(server).get().towns().keySet())) {
            Optional<Town> t = towns.get(id);
            if (t.isEmpty()) set(server, id, TownDraft.NONE);
            else {
                set(server, id, of(server, id).fitting(towns.buildings(id)));
                if (of(server, id).building()) step(server, t.get());
            }
        }
    }

    /** Starts on the next building if it can go up now. One at a time: the next look is 5 seconds later. */
    private static void step(MinecraftServer server, Town t) {
        if (tryNext(server, t, true).isPresent()) return;
        TownDraft d = of(server, t.id());
        d.next(Towns.size(server, t).rings).ifPresent(e -> set(server, t.id(), d.without(e.plot())));
    }

    /** What the queue waits for, or empty when it can go on or has nothing to do. */
    static Optional<Component> waits(MinecraftServer server, Town t) {
        return tryNext(server, t, false);
    }

    /** Why the next building can't go up now, or empty; with {@code go} it is then ordered. */
    private static Optional<Component> tryNext(MinecraftServer server, Town t, boolean go) {
        TownDraft d = of(server, t.id());
        if (d.entries().isEmpty()) return Optional.empty();
        Optional<TownDraft.Entry> next = d.next(Towns.size(server, t).rings);
        if (next.isEmpty()) return Optional.of(Notify.text("civ.draft.grow"));
        if (WorkData.get(server).board().open(Owner.settlement(t.id())).size() >= TownDraft.AT_ONCE) return Optional.of(Notify.text("civ.draft.busy"));
        ServerLevel level = level(server, t);
        BlockPos hall = Towns.hallOf(t);
        CityPlan.Plot p = next.get().plot();
        if (level == null || !level.hasChunkAt(new BlockPos(hall.getX() + p.minX() + CityPlan.PLOT / 2, hall.getY(), hall.getZ() + p.minZ() + CityPlan.PLOT / 2))) return Optional.of(Notify.text("civ.draft.far"));
        return TownBuildings.raise(server, level, t, next.get(), go);
    }

    static ServerLevel level(MinecraftServer server, Town t) {
        for (ServerLevel l : server.getAllLevels()) if (l.dimension().location().toString().equals(t.hall().dim())) return l;
        return null;
    }
}
