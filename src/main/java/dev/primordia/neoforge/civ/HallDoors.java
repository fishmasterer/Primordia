package dev.primordia.neoforge.civ;

import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.TownRules;
import dev.primordia.core.tribe.Tribe;
import dev.primordia.neoforge.entity.NestBlockEntity;
import dev.primordia.neoforge.tribe.TotemBlockEntity;
import dev.primordia.neoforge.tribe.TribeSavedData;
import dev.primordia.neoforge.tribe.Tribes;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * The Town Hall runs the whole town (Dec 2026 playtest: "it's unclear that the civilization stage still needs the Totem
 * to allocate jobs"). Its tabs open the town tribe's Totem tabs (Members, Jobs, Stores) and the camp Nest's tabs (Nest,
 * Creatures, Nests) from beside the Hall, as the Totem's own tabs open the Nest it stands on. A player who opened one
 * this way may then act on that Totem and that Nest while they stand by the Hall: {@link #covers} answers the range
 * checks those screens make.
 */
public final class HallDoors {
    private HallDoors() {}

    /**
     * What can be opened from the town's sheet (docs/town-sheet.md). The sheet itself shows {@link #SHEET_PAGES}, the Hall screen {@link #HALL_PAGES};
     * the rest are the Totem's, the Nest's or another screen, opened from beside the Hall.
     */
    public static final String OVERVIEW = "overview", MOOD = "mood", LOOK = "look", CITIZENS = "citizens", ARMY = "army", TRIBE = "tribe", PLAYERS = "players",
            JOBS = "jobs", PLANNER = "planner", GOODS = "goods", ITEMS = "items", NEST = "nest", CREATURES = "creatures",
            NESTS = "nests", TOWNS = "towns", OFFERS = "offers", WAR_MAP = "war_map", VEHICLES = "vehicles", ATLAS = "atlas";
    public static final java.util.Set<String> HALL_PAGES = java.util.Set.of(LOOK);
    public static final java.util.Set<String> SHEET_PAGES = java.util.Set.of(OVERVIEW, MOOD);

    /**
     * Which Hall a player last opened a page from, the Totem behind it, and where they stood to do it: the Hall, or a
     * Job Board of the town. Memory only.
     */
    private record Opened(BlockPos hall, BlockPos totem, String dim, BlockPos anchor) {
        boolean near(ServerPlayer p) {
            double r = (double) TownRules.USE_RANGE * TownRules.USE_RANGE;
            return p.distanceToSqr(hall.getCenter()) <= r || p.distanceToSqr(anchor.getCenter()) <= r || HallDesk.inside(p, hall);
        }
    }
    private static final dev.primordia.neoforge.util.ServerScoped<Map<UUID, Opened>> OPENED =
            dev.primordia.neoforge.util.ServerScoped.of(java.util.HashMap::new); // memory-only: the Hall a player's open town screens came from

    /** Opens the page {@code key} for the town whose Hall is at {@code hall}; the caller has checked the player is beside it. */
    static void open(ServerPlayer p, TownHallBlockEntity hall, String key) {
        Opened was = OPENED.get().get(p.getUUID());
        BlockPos anchor = was != null && was.hall().equals(hall.getBlockPos()) && was.near(p) ? was.anchor() : hall.getBlockPos();
        open(p, hall, key, anchor);
    }

    private static void open(ServerPlayer p, TownHallBlockEntity hall, String key, BlockPos anchor) {
        if (HALL_PAGES.contains(key)) {
            Towns.openPage(p, hall);
            return;
        }
        if (SHEET_PAGES.contains(key)) {
            Towns.openScreen(p, hall);
            return;
        }
        Optional<Town> town = hall.town().flatMap(id -> dev.primordia.neoforge.civ.rival.RivalCities.townOf(p.server, p.getUUID()).filter(t -> t.id().equals(id)));
        if (town.isEmpty()) {
            Notify.bar(p, Notify.Tone.NOTE, "civ.hall_doors.not_yours");
            return;
        }
        switch (key) { // the Hall's own other screens
            case GOODS -> { TownSheets.openGoods(p, Towns.screen(p, hall), town.get()); return; }
            case PLAYERS -> { Roles.citizens(p); return; }
            case PLANNER -> { Planner.open(p, hall.getBlockPos()); return; }
            case VEHICLES -> { Planner.vehicles(p, town.get()); return; }
            case TOWNS -> { Diplomacy.list(p); return; }
            case ARMY -> { dev.primordia.neoforge.civ.war.PartyOrders.open(p); return; }
            case WAR_MAP -> { dev.primordia.neoforge.civ.rival.Atlas.open(p, true); return; }
            case ATLAS -> { dev.primordia.neoforge.civ.rival.Atlas.open(p); return; }
            case OFFERS -> { dev.primordia.neoforge.tribe.TribeOffers.open(p, hall.getBlockPos()); return; }
            default -> {}
        }
        Optional<Tribe> tribe = TribeSavedData.get(p.server).get(town.get().id());
        BlockPos totemPos = tribe.map(Tribes::totemPos).orElse(null);
        if (totemPos == null || !tribe.get().totem().dim().equals(p.level().dimension().location().toString())
                || !p.level().isLoaded(totemPos) || !(p.level().getBlockEntity(totemPos) instanceof TotemBlockEntity totem)) {
            away(p, "no_totem");
            return;
        }
        OPENED.get().put(p.getUUID(), new Opened(hall.getBlockPos().immutable(), totemPos.immutable(), tribe.get().totem().dim(), anchor.immutable()));
        switch (key) {
            case CITIZENS, TRIBE, JOBS -> Tribes.openScreen(p, totem);
            case ITEMS -> {
                if (totem.canOpen(p)) p.openMenu(totem);
            }
            case NEST, CREATURES, NESTS -> {
                if (!(p.level().getBlockEntity(totemPos.below()) instanceof NestBlockEntity camp) || !camp.mayUse(p)) {
                    away(p, "no_nest");
                    return;
                }
                if (key.equals(NEST)) dev.primordia.neoforge.entity.NestBlock.openScreen(p, camp);
                else if (key.equals(CREATURES)) dev.primordia.neoforge.nest.CreatureMoves.open(p, camp);
                else dev.primordia.neoforge.nest.NestList.open(p, camp);
            }
            default -> {}
        }
    }

    /** Says why a page can't open. A toast, because the Hall's own screen hides the action bar. */
    private static void away(ServerPlayer p, String why) {
        Notify.toast(p, "civ.hall_doors." + why + ".title", Notify.text("civ.hall_doors." + why));
    }

    /**
     * A Job Board opens the town's Jobs page (Town Hall design: shortcuts stay), wearing the town's tabs, so its other
     * pages work from beside the board too. False if the town's Hall can't be reached, and the caller does as before.
     */
    public static boolean fromBoard(ServerPlayer p, Town town, BlockPos board) {
        return from(p, town, board, JOBS);
    }

    /**
     * After founding the Totem opens the Hall's pages (Town Hall design, the handover): its Citizens page, wearing the
     * town's tabs, with the town's other pages working from beside the Totem. False if the Hall can't be reached.
     */
    public static boolean fromTotem(ServerPlayer p, Town town, BlockPos totem) {
        return from(p, town, totem, CITIZENS);
    }

    private static boolean from(ServerPlayer p, Town town, BlockPos anchor, String page) {
        BlockPos at = Towns.hallOf(town);
        if (!town.hall().dim().equals(p.level().dimension().location().toString()) || !p.level().isLoaded(at)
                || !(p.level().getBlockEntity(at) instanceof TownHallBlockEntity hall) || hall.town().filter(town.id()::equals).isEmpty()) return false;
        dev.primordia.neoforge.network.Net.send(p, new dev.primordia.neoforge.network.TownViewPayload(at, page));
        open(p, hall, page, anchor);
        return true;
    }

    /** Whether the player stands where the Hall at {@code hall} may be used from: beside it, or by the board they opened it from. */
    public static boolean reaches(ServerPlayer p, BlockPos hall) {
        if (HallDesk.inside(p, hall) && p.level().getBlockEntity(hall) instanceof TownHallBlockEntity) return true; // inside the Hall building
        Opened o = OPENED.get().get(p.getUUID());
        return o != null && o.hall().equals(hall) && o.dim().equals(p.level().dimension().location().toString()) && o.near(p);
    }

    /**
     * Whether the player may act on the Totem or camp Nest at {@code pos} from where they stand: they opened it from a
     * Hall page and are still beside that Hall, or the board they came from.
     */
    public static boolean covers(ServerPlayer p, BlockPos pos) {
        Opened o = OPENED.get().get(p.getUUID());
        if (o == null || !o.dim().equals(p.level().dimension().location().toString())) return false;
        if (!pos.equals(o.totem()) && !pos.equals(o.totem().below())) return false;
        return o.near(p) && p.level().getBlockEntity(o.hall()) instanceof TownHallBlockEntity;
    }
}
