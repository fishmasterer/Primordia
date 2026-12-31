package dev.primordia.neoforge.voyage.people;

import dev.primordia.api.event.DeedEvent;
import dev.primordia.core.civ.CityGrid;
import dev.primordia.core.civ.CitySize;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.rival.RivalCityLayout;
import dev.primordia.core.civ.war.SiegeRules;
import dev.primordia.core.galaxy.people.Cities;
import dev.primordia.core.galaxy.people.City;
import dev.primordia.core.galaxy.people.CityDeals;
import dev.primordia.core.galaxy.people.CityRules;
import dev.primordia.core.galaxy.people.PeopleMemory;
import dev.primordia.core.galaxy.people.PeopleMood;
import dev.primordia.core.galaxy.people.PlanetPeople;
import dev.primordia.core.money.MoneyRules;
import dev.primordia.core.voyage.Spice;
import dev.primordia.core.voyage.SpiceRules;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.civ.war.Sieges;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.money.Money;
import dev.primordia.neoforge.network.CityTalkPayload;
import dev.primordia.neoforge.network.Net;
import dev.primordia.neoforge.tribe.ThrownSpear;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import dev.primordia.neoforge.voyage.Climates;
import dev.primordia.neoforge.voyage.Empires;
import dev.primordia.neoforge.voyage.ShipEntity;
import dev.primordia.neoforge.voyage.TerraChunks;
import dev.primordia.neoforge.voyage.Voids;
import dev.primordia.neoforge.worldgen.PlanetLevel;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.item.AxeItem;
import net.minecraft.world.item.BucketItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.MaceItem;
import net.minecraft.world.item.ProjectileWeaponItem;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.item.TridentItem;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.UnaryOperator;

/**
 * A team on foot at a planet's city (docs/planet-peoples.md, "Dealing with a city"): the gate and its guards, the market
 * keeper, the chief in the hall with its requests and terms of peace, rewards, an assault and the tribute after it, and
 * the deeds Spore's cities remember (a building burnt, a flood, a citizen lifted, spice stolen, a climate tool's push).
 * What lasts is the city's record ({@link dev.primordia.core.galaxy.people.CityBook}); everyone shown here is a view.
 */
public final class CityVisits {
    private CityVisits() {}

    static final String ROLE = "Role", CHIEF = "chief", KEEPER = "keeper", GUARD = "guard";
    /** Those of an empire's headquarters only: who keeps its Yard, and the place only its kind has. */
    static final String YARD = "yard", OWN = "own", ROW = "row", ENVOY = "envoy", FOLK = "folk";
    /** The empire an envoy there speaks for. */
    static final String OF = "Of";
    static final String HUNTER = "PrimordiaCityPack", T_TEAM = "Team";
    static final String GOODS = "PrimordiaCityGoods";
    /** Talk-screen buttons. */
    public static final String TAKE = "take", HAND = "hand", GIFT = "gift", TERMS = "terms", TRIP = "trip", CREW = "crew",
            BUY_GOOD = "buy_good", BUY_SPICE = "buy_spice", SELL_SPICE = "sell_spice";
    /** In blocks: a player this near the outside of a gate is met there; guards throw this far. */
    static final double AT_GATE = 12, THROW = 16, SPEAR = 3;
    /** In blocks: how far beyond its held edge a hunter pack prowls, and how near a war a team must be to have fought in it. */
    static final int PACK_OUT = 24, WAR_NEAR = 160;
    /** Ticks between one guard's warnings, and between its spears. */
    static final int WARN_EVERY = 10 * 20, THROW_EVERY = 2 * 20;
    /** Ticks a fluid poured near a city is laid at its pourer's door. */
    static final int POURED = 5 * 60 * 20;
    /** In blocks: pouring this far beyond held ground is noted. */
    static final int POUR_NEAR = 64;
    /** In blocks: an assault's attackers work the gate this near it, and a ruler's engines guard ships this near. */
    static final double AT_WORK = 7, GUARDS_SHIPS = 56;
    /** Ticks with no attacker near before an assault lapses. */
    static final int LAPSES = 60 * 20;
    /** DNA each player of a team gets when a whole city world is won. */
    static final int ALLY_DNA = 150;

    /** An assault a team is making on a city. */
    static final class Assault {
        final String team;
        final UUID town;
        final String dim;
        final BlockPos banner;
        final SiegeRules.Gate gate;
        double gateMeter, square;
        long lastSeen;

        Assault(String team, UUID town, String dim, BlockPos banner, SiegeRules.Gate gate, long now) {
            this.team = team;
            this.town = town;
            this.dim = dim;
            this.banner = banner;
            this.gate = gate;
            this.lastSeen = now;
        }
    }

    private record Pour(String team, long tick) {}

    private static final ServerScoped<Map<String, Map<String, UUID>>> staff = ServerScoped.of(HashMap::new); // memory-only: entities shown now, by city key and role
    private static final ServerScoped<Map<String, Assault>> assaults = ServerScoped.of(HashMap::new); // memory-only: an assault lasts while its banner stands and the server runs
    private static final ServerScoped<Map<String, Set<UUID>>> packs = ServerScoped.of(HashMap::new); // memory-only: entities shown now, by city key|team
    private static final ServerScoped<Map<String, Long>> warned = ServerScoped.of(HashMap::new); // memory-only: a guard's last word to each player
    private static final ServerScoped<Map<String, Pour>> poured = ServerScoped.of(HashMap::new); // memory-only: five minutes long
    private static final ServerScoped<Map<String, Long>> flooded = ServerScoped.of(HashMap::new); // memory-only: a city's last flood, so a spreading sea counts once a minute

    static void register() {
        NeoForge.EVENT_BUS.addListener((PlayerInteractEvent.EntityInteract e) -> {
            if (!(e.getEntity() instanceof ServerPlayer p) || e.getHand() != InteractionHand.MAIN_HAND || !(e.getTarget() instanceof CreatureEntity m)) return;
            String role = roleOf(m);
            if (role.isEmpty()) return;
            e.setCanceled(true);
            e.setCancellationResult(InteractionResult.SUCCESS);
            talk(p, m);
        });
        NeoForge.EVENT_BUS.addListener((PlayerInteractEvent.RightClickBlock e) -> {
            if (!(e.getEntity() instanceof ServerPlayer p) || e.getHand() != InteractionHand.MAIN_HAND) return;
            if (p.level().getBlockState(e.getPos()).is(TerraChunks.VENT.get()) && vent(p, e.getPos())) {
                e.setCanceled(true);
                e.setCancellationResult(InteractionResult.SUCCESS);
                return;
            }
            poured(p, e.getItemStack(), e.getPos());
        });
        NeoForge.EVENT_BUS.addListener((PlayerInteractEvent.RightClickItem e) -> {
            if (e.getEntity() instanceof ServerPlayer p) poured(p, e.getItemStack(), p.blockPosition());
        });
        NeoForge.EVENT_BUS.addListener((LivingDeathEvent e) -> {
            if (e.getEntity() instanceof CreatureEntity m && m.getPersistentData().contains(HUNTER) && m.level() instanceof ServerLevel level) hunterDown(level, m);
        });
        NeoForge.EVENT_BUS.addListener((ServerStoppingEvent e) -> {
            staff.get().clear();
            assaults.get().clear();
            packs.get().clear();
            warned.get().clear();
            poured.get().clear();
            flooded.get().clear();
        });
    }

    // ---- the record -------------------------------------------------------------------------------------------

    /** A city remembers what a team did, and the team is paid for any band its mood has newly reached. */
    static void remember(MinecraftServer server, String planet, int city, String team, String kind, double size) {
        long day = WorldClock.day(server);
        PlanetCities.edit(server, planet, city, x -> x.remember(team, kind, size, day));
        rewards(server, planet, team);
    }

    static void edit(MinecraftServer server, String planet, UnaryOperator<Cities> change) {
        PlanetPeoples.of(server, planet).filter(p -> p.cities().isPresent()).ifPresent(p -> PlanetPeoples.put(server, p.withCities(change.apply(p.cities().get()))));
    }

    @Nullable
    static Cities cities(MinecraftServer server, String planet) {
        return PlanetPeoples.of(server, planet).flatMap(PlanetPeople::cities).orElse(null);
    }

    static String key(String planet, int city) {
        return PeopleMembers.key(planet, city);
    }

    static boolean assaulted(String planet, int city) {
        return assaults.get().containsKey(key(planet, city));
    }

    // ---- each second, at a city a player is near ---------------------------------------------------------------

    static void tick(PlanetLevel level, PlanetPeople p, City c, double near) {
        String key = key(p.planet(), c.index());
        double reach = near - RivalCityLayout.footprint(c.size());
        if (reach > CityRules.HIDE) {
            hide(level, key);
            return;
        }
        Assault a = assaults.get().get(key);
        staffed(level, p, c, a);
        gates(level, p, c, a);
        burnt(level, c);
        defend(level, p, c);
        if (a != null) assault(level, p, c, a);
    }

    static void hide(ServerLevel level, String key) {
        Map<String, UUID> out = staff.get().remove(key);
        if (out != null) for (UUID id : out.values()) if (level.getEntity(id) instanceof CreatureEntity m) PlanetCitizens.discard(m);
    }

    /** The chief at its desk in the hall (on the wall over the gate in an assault), the keeper at the stall, and two guards at the gate nearest a player. */
    private static void staffed(PlanetLevel level, PlanetPeople p, City c, @Nullable Assault a) {
        String key = key(p.planet(), c.index());
        Map<String, UUID> out = staff.get().computeIfAbsent(key, k -> new HashMap<>());
        int y = c.y() + 1;
        BlockPos chief;
        if (a != null) {
            int[] face = a.gate.face(CityGrid.WALL, 0);
            chief = new BlockPos(c.x() + face[0], top(level, c.x() + face[0], c.z() + face[1], y + 12), c.z() + face[1]);
        } else chief = new BlockPos(c.x() + RivalCityLayout.CHIEF_HALL[0], y, c.z() + RivalCityLayout.CHIEF_HALL[1]);
        place(level, p, c, out, CHIEF, chief, a != null);
        place(level, p, c, out, KEEPER, new BlockPos(c.x() + RivalCityLayout.KEEPER[0], y, c.z() + RivalCityLayout.KEEPER[1]), false);
        SiegeRules.Gate g = a != null ? a.gate : nearestGate(level, c);
        int[] face = g.face(CityGrid.WALL - 2, 0);
        for (int i = 0; i < 2; i++) {
            int side = i == 0 ? -2 : 2;
            BlockPos at = new BlockPos(c.x() + face[0] + (g.dx == 0 ? side : 0), y, c.z() + face[1] + (g.dz == 0 ? side : 0));
            place(level, p, c, out, GUARD + i, at, true);
        }
    }

    /** The highest standing block at a spot, from {@code from} down: the wall walk over a gate. */
    private static int top(ServerLevel level, int x, int z, int from) {
        for (int y = from; y > from - 16; y--) if (!level.getBlockState(new BlockPos(x, y - 1, z)).isAir()) return y;
        return from;
    }

    private static SiegeRules.Gate nearestGate(ServerLevel level, City c) {
        SiegeRules.Gate best = SiegeRules.Gate.SOUTH;
        double d = Double.MAX_VALUE;
        for (ServerPlayer pl : level.players())
            for (SiegeRules.Gate g : SiegeRules.Gate.values()) {
                int[] f = g.face(CityGrid.WALL, 0);
                double far = pl.distanceToSqr(c.x() + f[0] + 0.5, pl.getY(), c.z() + f[1] + 0.5);
                if (far < d) { d = far; best = g; }
            }
        return best;
    }

    /** One of the staff kept at its post: shown when missing, and walked or put back there. */
    private static void place(PlanetLevel level, PlanetPeople p, City c, Map<String, UUID> out, String role, BlockPos at, boolean put) {
        UUID id = out.get(role);
        if (id != null && level.getEntity(id) instanceof CreatureEntity m && m.isAlive()) {
            double far = m.distanceToSqr(Vec3.atBottomCenterOf(at));
            if (far > 24 * 24 || put && far > 4) m.teleportTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5);
            else if (far > 2) m.getNavigation().moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, 1.0);
            m.restrictTo(at, 2);
            return;
        }
        if (!level.isLoaded(at)) return;
        CreatureEntity m = PlanetCitizens.spawn(level, p, c, at);
        if (m == null) return;
        m.getPersistentData().getCompound(PlanetCitizens.TAG).putString(ROLE, role.startsWith(GUARD) ? GUARD : role);
        m.restrictTo(at, 2);
        out.put(role, m.getUUID());
    }

    /** The staff role of one of a city's citizens: "chief", "keeper", "guard", or "". */
    static String roleOf(Entity e) {
        return PlanetCitizens.isCitizen(e) ? e.getPersistentData().getCompound(PlanetCitizens.TAG).getString(ROLE) : "";
    }

    /** Whether somebody guards a city. */
    public static boolean guard(Entity e) {
        return roleOf(e).equals(GUARD);
    }

    private static List<CreatureEntity> guards(ServerLevel level, String key) {
        List<CreatureEntity> out = new ArrayList<>();
        Map<String, UUID> s = staff.get().getOrDefault(key, Map.of());
        s.forEach((role, id) -> { if (role.startsWith(GUARD) && level.getEntity(id) instanceof CreatureEntity m && m.isAlive() && !m.isDowned()) out.add(m); });
        return out;
    }

    // ---- the gate ---------------------------------------------------------------------------------------------

    /** Whether a player has a weapon drawn. */
    static boolean armed(ServerPlayer pl) {
        Item i = pl.getMainHandItem().getItem();
        return i instanceof SwordItem || i instanceof AxeItem || i instanceof ProjectileWeaponItem || i instanceof TridentItem || i instanceof MaceItem
                || BuiltInRegistries.ITEM.getKey(i).getPath().contains("spear");
    }

    /**
     * Each gate's portcullis is up, unless someone the city won't let in is at it, or the city is assaulted. The guards
     * warn whoever the gate turns away, and throw at the Hated, outside the wall or in.
     */
    private static void gates(PlanetLevel level, PlanetPeople p, City c, @Nullable Assault a) {
        MinecraftServer server = level.getServer();
        String key = key(p.planet(), c.index());
        long now = level.getGameTime();
        int n = SiegeRules.Gate.values().length;
        List<List<CityDeals.Gate>> outside = new ArrayList<>();
        for (int i = 0; i < n; i++) outside.add(new ArrayList<>());
        List<CityDeals.Gate> inside = new ArrayList<>();
        for (ServerPlayer pl : level.players()) {
            if (pl.isSpectator()) continue;
            String team = PlanetPeoples.team(server, pl.getUUID());
            CityDeals.Gate how = pl.gameMode.isCreative() ? CityDeals.Gate.OPEN : CityDeals.gate(c, team, armed(pl), a != null);
            boolean in = Math.max(Math.abs(pl.getX() - c.x() - 0.5), Math.abs(pl.getZ() - c.z() - 0.5)) < CityGrid.WALL;
            if (in) inside.add(how);
            boolean atAny = false;
            for (SiegeRules.Gate g : SiegeRules.Gate.values()) {
                int[] f = g.face(CityGrid.WALL + 3, 0);
                if (in || Math.hypot(pl.getX() - c.x() - f[0], pl.getZ() - c.z() - f[1]) > AT_GATE) continue;
                outside.get(g.ordinal()).add(how);
                atAny = true;
            }
            // The guards warn whoever a gate turns away, and throw at the Hated, outside the wall or in.
            if (how == CityDeals.Gate.OPEN || how == CityDeals.Gate.SHUT || !(atAny || in && how == CityDeals.Gate.ATTACK)) continue;
            String told = pl.getUUID() + "|" + key;
            if (now - warned.get().getOrDefault(told, -WARN_EVERY * 2L) < (how == CityDeals.Gate.ATTACK ? THROW_EVERY : WARN_EVERY)) continue;
            warned.get().put(told, now);
            if (how == CityDeals.Gate.WARN)
                Notify.bar(pl, Notify.Tone.DANGER, armed(pl) ? "voyage.people.gate_weapon" : "voyage.people.gate_warn", c.name());
            else {
                Notify.bar(pl, Notify.Tone.DANGER, "voyage.people.gate_attack", c.name());
                for (CreatureEntity gd : guards(level, key)) if (gd.distanceTo(pl) <= THROW) ThrownSpear.launch(gd, pl, SPEAR);
            }
        }
        for (SiegeRules.Gate g : SiegeRules.Gate.values()) {
            boolean down = a != null ? !(g == a.gate && a.gateMeter >= 1) : CityDeals.drops(outside.get(g.ordinal()), inside, false);
            Sieges.portcullis(level, new BlockPos(c.x(), c.y(), c.z()), g, down, CityGrid.WALL);
        }
    }

    /** The burnt buildings smoke until the citizens build them again. */
    private static void burnt(ServerLevel level, City c) {
        int n = c.book().burnt();
        if (n == 0 || level.getGameTime() % 40 >= PlanetPeoples.PERIOD) return;
        List<int[]> doors = dev.primordia.core.civ.CityBuilder.doors(dev.primordia.core.galaxy.people.CityLook.look(
                PlanetPeoples.of(level.getServer(), level.dimension().location().toString()).flatMap(PlanetPeople::cities).orElseThrow(), c), c.size());
        for (int i = 0; i < Math.min(n, doors.size()); i++) {
            int[] d = doors.get(i * 7 % doors.size());
            level.sendParticles(ParticleTypes.LARGE_SMOKE, c.x() + d[0] + 0.5, c.y() + 5, c.z() + d[1] + 0.5, 6, 1.5, 1.5, 1.5, 0.01);
        }
    }

    // ---- talking ----------------------------------------------------------------------------------------------

    static void talk(ServerPlayer pl, CreatureEntity m) {
        Optional<City> found = PlanetCitizens.cityOf(m);
        if (found.isEmpty() || !(pl.level() instanceof PlanetLevel level)) return;
        String planet = level.dimension().location().toString();
        Cities all = cities(pl.server, planet);
        if (all == null) return;
        City c = all.cities().get(found.get().index());
        // An empire's leader at its headquarters, and an envoy or a keeper there.
        if (roleOf(m).equals(ENVOY)) {
            Capitals.here(pl).ifPresent(h -> dev.primordia.neoforge.voyage.EnvoysRow.envoy(pl, h, m, m.getPersistentData().getCompound(PlanetCitizens.TAG).getString(OF)));
            return;
        }
        if (roleOf(m).equals(FOLK)) {
            Capitals.here(pl).ifPresent(h -> dev.primordia.neoforge.voyage.headquarters.HqTownsfolk.talk(pl, h, m));
            return;
        }
        var home = leads(m) || keeps(m).isPresent() ? Capitals.here(pl) : Optional.<dev.primordia.neoforge.voyage.headquarters.HqVisits.Here>empty();
        if (home.isPresent()) {
            if (leads(m)) dev.primordia.neoforge.voyage.headquarters.HqVisits.leader(pl, home.get(), m);
            else dev.primordia.neoforge.voyage.headquarters.HqVisits.keeper(pl, home.get(), keeps(m).get(), m);
            return;
        }
        switch (roleOf(m)) {
            case CHIEF -> chief(pl, m, planet, all, c);
            case KEEPER -> keeper(pl, m, planet, c);
            case GUARD -> Notify.bar(pl, Notify.Tone.NOTE, "voyage.people.guard_says", c.name());
            default -> {}
        }
    }

    /** A button pressed on a talk screen with one of a planet city's staff: checked again here. Whether it was theirs. */
    public static boolean act(ServerPlayer pl, Entity e, String action) {
        if (!(e instanceof CreatureEntity m) || roleOf(m).isEmpty() || !(pl.level() instanceof PlanetLevel level)) return false;
        String planet = level.dimension().location().toString();
        Cities all = cities(pl.server, planet);
        Optional<City> found = PlanetCitizens.cityOf(m);
        if (all == null || found.isEmpty()) return true;
        City c = all.cities().get(found.get().index());
        String team = PlanetPeoples.team(pl.server, pl.getUUID());
        long day = WorldClock.day(pl.server);
        switch (action) {
            case TAKE -> takeRequest(pl, level, all, c, team, day);
            case HAND -> handIn(pl, all, c, team, day);
            case GIFT -> gift(pl, planet, c, team);
            case TERMS -> terms(pl, planet, all, c, team);
            case TRIP -> trip(pl, planet, c, team, day);
            case CREW -> crew(pl, level, planet, c, team);
            case BUY_GOOD -> buyGood(pl, planet, all, c, team, day);
            case BUY_SPICE -> buySpice(pl, planet, c, team, day);
            case SELL_SPICE -> sellSpice(pl, planet, c, team, day);
            default -> { return true; }
        }
        if (roleOf(m).equals(KEEPER)) goods(pl, m);
        else talk(pl, m);
        return true;
    }

    /** What a city's market keeper has of the city's own. */
    public static void goods(ServerPlayer pl, Entity e) {
        if (!(e instanceof CreatureEntity m) || !roleOf(m).equals(KEEPER) || !(pl.level() instanceof PlanetLevel l)) return;
        String planet = l.dimension().location().toString();
        Cities all = cities(pl.server, planet);
        if (all != null) PlanetCitizens.cityOf(m).ifPresent(c -> keeper(pl, m, planet, all.cities().get(c.index())));
    }

    /** The place of an empire's headquarters that somebody keeps: its Exchange, for a city's market keeper. */
    public static Optional<dev.primordia.core.voyage.headquarters.HqPlace> keeps(Entity e) {
        if (!(e instanceof CreatureEntity m) || !(e.level() instanceof PlanetLevel l) || PlanetCitizens.cityOf(m).filter(c -> Capitals.of(l.dimension().location().toString(), c) != null).isEmpty()) return Optional.empty();
        return switch (roleOf(m)) {
            case KEEPER -> Optional.of(dev.primordia.core.voyage.headquarters.HqPlace.EXCHANGE);
            case YARD -> Optional.of(dev.primordia.core.voyage.headquarters.HqPlace.YARD);
            case OWN -> Optional.of(dev.primordia.core.voyage.headquarters.HqPlace.OWN);
            case ROW -> Optional.of(dev.primordia.core.voyage.headquarters.HqPlace.ROW);
            default -> Optional.empty();
        };
    }

    /** Whose envoy somebody at an empire's capital is. */
    public static Optional<String> speaksFor(Entity e) {
        return e instanceof CreatureEntity m && roleOf(m).equals(ENVOY) ? Optional.of(m.getPersistentData().getCompound(PlanetCitizens.TAG).getString(OF)) : Optional.empty();
    }

    /** Whether somebody is the chief of an empire's headquarters. */
    public static boolean leads(Entity e) {
        return e instanceof CreatureEntity m && roleOf(m).equals(CHIEF) && e.level() instanceof PlanetLevel l
                && PlanetCitizens.cityOf(m).filter(c -> Capitals.of(l.dimension().location().toString(), c) != null).isPresent();
    }

    private static void send(ServerPlayer pl, CreatureEntity m, City c, Component title, Component said, List<Component> notes, List<CityTalkPayload.Action> acts) {
        CityTalkPayload talk = new CityTalkPayload(m.getId(), "planet:" + c.index(), title, said, notes, acts);
        if (Net.send(pl, talk)) return;
        pl.sendSystemMessage(title.copy().withStyle(ChatFormatting.GOLD));
        pl.sendSystemMessage(said);
        notes.forEach(pl::sendSystemMessage);
    }

    private static CityTalkPayload.Action act(String id, Component label, Component hint, boolean on) {
        return new CityTalkPayload.Action(id, label.getString(), hint.getString(), on);
    }

    // ---- the chief --------------------------------------------------------------------------------------------

    private static void chief(ServerPlayer pl, CreatureEntity m, String planet, Cities all, City c) {
        MinecraftServer server = pl.server;
        String team = PlanetPeoples.team(server, pl.getUUID());
        long day = WorldClock.day(server);
        PeopleMood.Band band = CityDeals.band(c, team);
        Component title = Notify.text("voyage.people.chief_title", c.name());
        List<Component> notes = new ArrayList<>();
        List<CityTalkPayload.Action> acts = new ArrayList<>();
        notes.add(Notify.text("voyage.people.city_mood", c.name(), Notify.text(bandKey(band))));
        if (assaulted(planet, c.index())) {
            send(pl, m, c, title, Notify.text("voyage.people.chief_on_wall"), notes, acts);
            return;
        }
        Component said = switch (band) {
            case HATED, DISLIKED -> Notify.text("voyage.people.chief_cold", c.name());
            case NEUTRAL -> Notify.text(c.seen().size() <= 1 ? "voyage.people.chief_sky" : "voyage.people.chief_neutral", c.name());
            case LIKED -> Notify.text("voyage.people.chief_liked", c.name());
            case FRIENDLY -> Notify.text("voyage.people.chief_friendly", c.name());
        };
        // A request: today's, or the one the team took and hasn't done.
        Optional<CityDeals.Request> q = CityDeals.offer(all, c, team, day, hunters((PlanetLevel) pl.level()), spared(server, all, team));
        if (q.isPresent()) {
            boolean took = CityDeals.taken(c, team, day);
            notes.add(Notify.text(took ? "voyage.people.request_taken" : "voyage.people.request_offer", describe(all, q.get())));
            if (!took) acts.add(act(TAKE, Notify.text("voyage.people.request_take"), describe(all, q.get()), true));
            else if (q.get().ask() == CityDeals.Ask.BRING) {
                boolean has = count(pl, q.get().item()) >= q.get().count();
                acts.add(act(HAND, Notify.text("voyage.people.request_hand"), Notify.text(has ? "voyage.people.request_has" : "voyage.people.request_needs",
                        q.get().count(), itemName(q.get().item())), has));
            }
        } else if (c.book().deal(team).done() == day) notes.add(Notify.text("voyage.people.request_done_today"));
        // Goods carried here for this city, from a city that trades with it.
        Optional<int[]> parcel = parcel(pl, planet, c.index());
        if (parcel.isPresent()) acts.add(act(HAND, Notify.text("voyage.people.parcel_hand"), Notify.text("voyage.people.parcel_from", all.cities().get(parcel.get()[0]).name()), true));
        // Terms of peace.
        Optional<Integer> carrying = CityDeals.carrying(all, team, c.index());
        if (carrying.isPresent()) {
            int from = carrying.get();
            acts.add(act(TRIP, Notify.text("voyage.people.terms_deliver"), Notify.text("voyage.people.terms_trip", all.cities().get(from).book().deal(team).trips() + 1, CityDeals.TRIPS), true));
        } else {
            Optional<City> enemy = all.nearest(c, o -> CityDeals.canCarry(all, team, c.index(), o.index()));
            enemy.ifPresent(o -> acts.add(act(TERMS, Notify.text("voyage.people.terms_take", o.name()), Notify.text("voyage.people.terms_hint", CityDeals.TRIPS), true)));
        }
        // A gift, and at Friendly, a citizen to join the team.
        ItemStack held = pl.getMainHandItem();
        if (!held.isEmpty() && !armed(pl)) acts.add(act(GIFT, Notify.text("voyage.people.gift_give", held.getCount(), held.getHoverName()), Notify.text("voyage.people.gift_hint"), true));
        if (band.atLeast(PeopleMood.Band.FRIENDLY))
            acts.add(act(CREW, Notify.text("voyage.people.crew_ask"), Notify.text(CityDeals.mayJoin(c, team) ? "voyage.people.crew_hint" : "voyage.people.crew_done"), CityDeals.mayJoin(c, team)));
        send(pl, m, c, title, said, notes, acts);
    }

    static String bandKey(PeopleMood.Band b) {
        return switch (b) {
            case HATED -> "voyage.people.band.hated";
            case DISLIKED -> "voyage.people.band.disliked";
            case NEUTRAL -> "voyage.people.band.neutral";
            case LIKED -> "voyage.people.band.liked";
            case FRIENDLY -> "voyage.people.band.friendly";
        };
    }

    static Component describe(Cities all, CityDeals.Request q) {
        return switch (q.ask()) {
            case CARRY -> Notify.text("voyage.people.request_carry", all.cities().get(q.to()).name());
            case BRING -> Notify.text("voyage.people.request_bring", q.count(), itemName(q.item()));
            case CLEAR -> Notify.text("voyage.people.request_clear", q.count());
            case SIDE -> Notify.text("voyage.people.request_side", all.cities().get(q.to()).name());
        };
    }

    static Component itemName(String id) {
        return BuiltInRegistries.ITEM.get(ResourceLocation.parse(id)).getDescription();
    }

    private static int count(ServerPlayer pl, String id) {
        Item item = BuiltInRegistries.ITEM.get(ResourceLocation.parse(id));
        return pl.getInventory().countItem(item);
    }

    static boolean hunters(PlanetLevel level) {
        return dev.primordia.core.wild.PlanetNatives.of(level.recipe()).stream().anyMatch(n -> n.role() == dev.primordia.core.wild.PlanetNatives.Role.HUNTER);
    }

    /** Nations "side with us" spares a team now: those another team online, not at war with it, is Friendly with. */
    static Set<Integer> spared(MinecraftServer server, Cities all, String team) {
        Set<String> online = new HashSet<>();
        for (ServerPlayer o : server.getPlayerList().getPlayers()) online.add(PlanetPeoples.team(server, o.getUUID()));
        return CityDeals.spared(all, team, online, (a, b) -> PeopleDeals.atWar(server, a, b));
    }

    private static void takeRequest(ServerPlayer pl, PlanetLevel level, Cities all, City c, String team, long day) {
        if (CityDeals.taken(c, team, day)) return;
        Optional<CityDeals.Request> q = CityDeals.offer(all, c, team, day, hunters(level), spared(pl.server, all, team));
        if (q.isEmpty()) return;
        PlanetCities.edit(pl.server, level.dimension().location().toString(), c.index(), x -> CityDeals.take(x, q.get(), team, day));
        switch (q.get().ask()) {
            case CARRY -> {
                ItemStack goods = parcelFor(all, c, all.cities().get(q.get().to()), team);
                if (!pl.getInventory().add(goods)) pl.drop(goods, false);
            }
            case CLEAR -> loosePack(level, c, team);
            default -> {}
        }
        Notify.bar(pl, Notify.Tone.NEWS, "voyage.people.request_took", describe(all, q.get()));
    }

    /** Hands in what the chief asked for, or goods carried here from another city. */
    private static void handIn(ServerPlayer pl, Cities all, City c, String team, long day) {
        String planet = pl.level().dimension().location().toString();
        Optional<int[]> parcel = parcel(pl, planet, c.index());
        if (parcel.isPresent()) {
            int from = parcel.get()[0];
            for (ItemStack s : pl.getInventory().items) if (parcelOf(s, planet).filter(x -> x[1] == c.index()).isPresent()) { s.shrink(1); break; }
            City sender = all.cities().get(from);
            edit(pl.server, planet, x -> CityDeals.done(x, new CityDeals.Request(CityDeals.Ask.CARRY, from, c.index(), "", 1), team, day));
            PlanetCities.edit(pl.server, planet, c.index(), x -> x.remember(team, PeopleMemory.TRADE_DONE, day));
            Notify.bar(pl, Notify.Tone.NEWS, "voyage.people.request_did", sender.name());
            rewards(pl.server, planet, team);
            return;
        }
        Optional<CityDeals.Request> q = CityDeals.offer(all, c, team, day, hunters((PlanetLevel) pl.level()), spared(pl.server, all, team));
        if (q.isEmpty() || q.get().ask() != CityDeals.Ask.BRING || !CityDeals.taken(c, team, day) || count(pl, q.get().item()) < q.get().count()) return;
        Item item = BuiltInRegistries.ITEM.get(ResourceLocation.parse(q.get().item()));
        int left = q.get().count();
        for (ItemStack s : pl.getInventory().items) {
            if (left <= 0) break;
            if (!s.is(item)) continue;
            int take = Math.min(left, s.getCount());
            s.shrink(take);
            left -= take;
        }
        edit(pl.server, planet, x -> CityDeals.done(x, q.get(), team, day));
        Notify.bar(pl, Notify.Tone.NEWS, "voyage.people.request_did", c.name());
        rewards(pl.server, planet, team);
    }

    /** A sealed crate of a city's goods for another city's chief. */
    static ItemStack parcelFor(Cities all, City from, City to, String team) {
        ItemStack s = new ItemStack(Items.BUNDLE);
        CompoundTag t = new CompoundTag();
        CompoundTag g = new CompoundTag();
        g.putInt("from", from.index());
        g.putInt("to", to.index());
        g.putString(T_TEAM, team);
        t.put(GOODS, g);
        s.set(DataComponents.CUSTOM_DATA, CustomData.of(t));
        s.set(DataComponents.CUSTOM_NAME, Notify.text("voyage.people.parcel_name", from.name(), to.name()).withStyle(ChatFormatting.GOLD));
        return s;
    }

    /** From and to of a crate of a planet city's goods, if this is one. */
    static Optional<int[]> parcelOf(ItemStack s, String planet) {
        CustomData d = s.get(DataComponents.CUSTOM_DATA);
        if (d == null || !d.contains(GOODS)) return Optional.empty();
        CompoundTag g = d.copyTag().getCompound(GOODS);
        return Optional.of(new int[]{g.getInt("from"), g.getInt("to")});
    }

    /** A crate the player carries for this city, if any. */
    static Optional<int[]> parcel(ServerPlayer pl, String planet, int city) {
        for (ItemStack s : pl.getInventory().items) {
            Optional<int[]> p = parcelOf(s, planet);
            if (p.isPresent() && p.get()[1] == city) return p;
        }
        return Optional.empty();
    }

    /** A gift handed to the chief: what is in hand, worth a little for each item. */
    private static void gift(ServerPlayer pl, String planet, City c, String team) {
        ItemStack held = pl.getMainHandItem();
        if (held.isEmpty() || armed(pl)) return;
        int n = held.getCount();
        held.shrink(n);
        remember(pl.server, planet, c.index(), team, PeopleMemory.GIFT, n);
        Notify.bar(pl, Notify.Tone.NEWS, "voyage.people.city_gift", c.name());
    }

    private static void terms(ServerPlayer pl, String planet, Cities all, City c, String team) {
        Optional<City> enemy = all.nearest(c, o -> CityDeals.canCarry(all, team, c.index(), o.index()));
        if (enemy.isEmpty()) return;
        edit(pl.server, planet, x -> CityDeals.startTerms(x, team, c.index(), enemy.get().index()));
        Notify.bar(pl, Notify.Tone.NEWS, "voyage.people.terms_took", enemy.get().name());
    }

    private static void trip(ServerPlayer pl, String planet, City c, String team, long day) {
        Cities all = cities(pl.server, planet);
        if (all == null) return;
        Optional<Integer> from = CityDeals.carrying(all, team, c.index());
        if (from.isEmpty()) return;
        int na = all.cities().get(from.get()).nation(), nb = all.cities().get(all.cities().get(from.get()).book().deal(team).terms()).nation();
        CityDeals.Trip t = CityDeals.trip(all, team, from.get(), day);
        edit(pl.server, planet, x -> t.cities());
        if (t.dropped()) Notify.bar(pl, Notify.Tone.NOTE, "voyage.people.terms_dropped");
        else if (t.peace()) {
            for (ServerPlayer o : PeopleDeals.teamOn(pl.server, planet, team)) {
                Notify.news(o, Notify.Tone.NEWS, "voyage.people.terms_peace", PlanetCities.people(t.cities(), na), PlanetCities.people(t.cities(), nb));
                NeoForge.EVENT_BUS.post(new DeedEvent(o, DeedEvent.CITY_PEACE, planet));
            }
            rewards(pl.server, planet, team);
        } else {
            City back = t.cities().cities().get(from.get());
            int next = back.book().deal(team).trips() % 2 == 0 ? back.book().deal(team).terms() : back.index();
            Notify.bar(pl, Notify.Tone.NEWS, "voyage.people.terms_next", t.cities().cities().get(next).name());
        }
    }

    /** At Friendly, one citizen of each city joins a team: it follows the player who asked. */
    private static void crew(ServerPlayer pl, PlanetLevel level, String planet, City c, String team) {
        if (!CityDeals.mayJoin(c, team)) return;
        PlanetPeople p = PlanetPeoples.of(pl.server, planet).orElse(null);
        if (p == null) return;
        CreatureEntity m = PlanetCitizens.spawn(level, p, c, pl.blockPosition());
        if (m == null) return;
        m.getPersistentData().remove(PlanetCitizens.TAG);
        PlanetCitizens.discardTracking(m);
        m.tame(pl);
        PlanetCities.edit(pl.server, planet, c.index(), x -> x.deal(team, d -> d.withCrew()));
        Notify.news(pl, Notify.Tone.NEWS, "voyage.people.crew_joined", c.name());
    }

    // ---- the market -------------------------------------------------------------------------------------------

    private static void keeper(ServerPlayer pl, CreatureEntity m, String planet, City c) {
        MinecraftServer server = pl.server;
        String team = PlanetPeoples.team(server, pl.getUUID());
        long day = WorldClock.day(server);
        Cities all = cities(server, planet);
        Component title = Notify.text("voyage.people.keeper_title", c.name());
        List<Component> notes = new ArrayList<>();
        List<CityTalkPayload.Action> acts = new ArrayList<>();
        boolean assault = assaulted(planet, c.index());
        if (!CityDeals.trades(c, team, assault)) {
            send(pl, m, c, title, Notify.text(assault ? "voyage.people.keeper_shut" : "voyage.people.keeper_not_yet", c.name()), notes, acts);
            return;
        }
        int left = CityDeals.left(c, team, day);
        CityDeals.Good good = CityDeals.good(all, c, PlanetPeoples.of(server, planet).map(PlanetPeople::seed).orElse(0L));
        notes.add(Notify.text("voyage.people.keeper_left", left, CityDeals.LOTS));
        acts.add(act(BUY_GOOD, Notify.text("voyage.people.keeper_buy", CityDeals.LOT, itemName(good.item()), Money.text(good.price())),
                Notify.text("voyage.people.keeper_only_here"), left > 0 && Money.balance(pl) >= good.price()));
        Optional<Spice> spice = Climates.spice(server, planet);
        spice.ifPresent(s -> {
            int price = CityDeals.spicePrice(s);
            acts.add(act(BUY_SPICE, Notify.text("voyage.people.keeper_buy", SpiceRules.LOT, new ItemStack(Empires.item(s)).getHoverName(), Money.text(price)),
                    Notify.text("voyage.people.keeper_source"), left > 0 && Money.balance(pl) >= price));
            if (CityDeals.band(c, team).atLeast(PeopleMood.Band.FRIENDLY))
                acts.add(act(SELL_SPICE, Notify.text("voyage.people.keeper_sell", SpiceRules.LOT, new ItemStack(Empires.item(s)).getHoverName(), Money.text(CityDeals.spiceBuys(s))),
                        Notify.text(c.book().deal(team).spiceDay() == day ? "voyage.people.keeper_not_back" : "voyage.people.keeper_buys"),
                        CityDeals.buysSpice(c, team, day, false) && pl.getInventory().countItem(Empires.item(s)) >= SpiceRules.LOT));
        });
        send(pl, m, c, title, Notify.text("voyage.people.keeper_hello", c.name()), notes, acts);
    }

    private static boolean sells(ServerPlayer pl, String planet, City c, String team, long day, int price) {
        if (!CityDeals.trades(c, team, assaulted(planet, c.index())) || CityDeals.left(c, team, day) <= 0) return false;
        if (!Money.pay(pl, price, MoneyRules.MARKET)) {
            Notify.bar(pl, Notify.Tone.NOTE, "voyage.empire.no_money", Money.text(price));
            return false;
        }
        return true;
    }

    private static void sold(ServerPlayer pl, String planet, City c, String team, long day, ItemStack goods) {
        if (!pl.getInventory().add(goods)) pl.drop(goods, false);
        PlanetCities.edit(pl.server, planet, c.index(), x -> CityDeals.traded(x, team, day));
        rewards(pl.server, planet, team);
    }

    private static void buyGood(ServerPlayer pl, String planet, Cities all, City c, String team, long day) {
        CityDeals.Good good = CityDeals.good(all, c, PlanetPeoples.of(pl.server, planet).map(PlanetPeople::seed).orElse(0L));
        Item item = BuiltInRegistries.ITEM.get(ResourceLocation.parse(good.item()));
        if (item == Items.AIR || !sells(pl, planet, c, team, day, good.price())) return;
        sold(pl, planet, c, team, day, new ItemStack(item, CityDeals.LOT));
    }

    private static void buySpice(ServerPlayer pl, String planet, City c, String team, long day) {
        Optional<Spice> s = Climates.spice(pl.server, planet);
        if (s.isEmpty() || !sells(pl, planet, c, team, day, CityDeals.spicePrice(s.get()))) return;
        ItemStack goods = new ItemStack(Empires.item(s.get()), SpiceRules.LOT);
        if (!pl.getInventory().add(goods)) pl.drop(goods, false);
        PlanetCities.edit(pl.server, planet, c.index(), x -> CityDeals.soldSpice(x, team, day));
        rewards(pl.server, planet, team);
    }

    private static void sellSpice(ServerPlayer pl, String planet, City c, String team, long day) {
        Optional<Spice> s = Climates.spice(pl.server, planet);
        if (s.isEmpty() || !CityDeals.buysSpice(c, team, day, assaulted(planet, c.index()))) return;
        Item item = Empires.item(s.get());
        if (pl.getInventory().countItem(item) < SpiceRules.LOT) return;
        int left = SpiceRules.LOT;
        for (ItemStack st : pl.getInventory().items) {
            if (left <= 0) break;
            if (!st.is(item)) continue;
            int take = Math.min(left, st.getCount());
            st.shrink(take);
            left -= take;
        }
        Money.earn(pl, CityDeals.spiceBuys(s.get()), MoneyRules.SPICE_SOLD);
        PlanetCities.edit(pl.server, planet, c.index(), x -> CityDeals.traded(x, team, day));
        rewards(pl.server, planet, team);
    }

    // ---- requests out in the world ----------------------------------------------------------------------------

    /** A pack of the planet's hunters let loose in a city's fields, for the team that took the request to clear. */
    static void loosePack(PlanetLevel level, City c, String team) {
        String key = key(level.dimension().location().toString(), c.index()) + "|" + team;
        Set<UUID> out = packs.get().computeIfAbsent(key, k -> new HashSet<>());
        out.removeIf(id -> !(level.getEntity(id) instanceof CreatureEntity m) || !m.isAlive());
        if (!out.isEmpty()) return;
        var hunter = dev.primordia.core.wild.PlanetNatives.of(level.recipe()).stream()
                .filter(n -> n.role() == dev.primordia.core.wild.PlanetNatives.Role.HUNTER).findFirst();
        if (hunter.isEmpty()) return;
        int out2 = CityRules.held(c) + PACK_OUT;
        double ang = Math.floorMod(team.hashCode() * 31 + c.index() * 97, 360) * Math.PI / 180;
        for (int i = 0; i < CityDeals.PACK; i++) {
            int x = c.x() + (int) Math.round(Math.cos(ang) * out2) + i * 3, z = c.z() + (int) Math.round(Math.sin(ang) * out2);
            if (!level.isLoaded(new BlockPos(x, 0, z))) continue;
            CreatureEntity m = Primordia.CREATURE.get().create(level);
            if (m == null) continue;
            m.moveTo(net.minecraft.world.phys.Vec3.atBottomCenterOf(dev.primordia.neoforge.tribe.Rivals.stand(level, x, z, c.y() + 1)), level.getRandom().nextFloat() * 360f, 0);
            m.finalizeSpawn(level, level.getCurrentDifficultyAt(m.blockPosition()), MobSpawnType.EVENT, null);
            m.setGenome(dev.primordia.neoforge.progress.WildSpawns.designForNative(level.recipe(), hunter.get()));
            m.setPersistenceRequired();
            CompoundTag t = new CompoundTag();
            t.putString(PlanetCitizens.T_PLANET, level.dimension().location().toString());
            t.putInt(PlanetCitizens.T_CITY, c.index());
            t.putString(T_TEAM, team);
            m.getPersistentData().put(HUNTER, t);
            if (level.addFreshEntity(m)) out.add(m.getUUID());
        }
    }

    /** One of a pack is down: the last of it does the request of the team that took it. */
    private static void hunterDown(ServerLevel level, CreatureEntity m) {
        CompoundTag t = m.getPersistentData().getCompound(HUNTER);
        String planet = t.getString(PlanetCitizens.T_PLANET), team = t.getString(T_TEAM);
        int city = t.getInt(PlanetCitizens.T_CITY);
        String key = key(planet, city) + "|" + team;
        Set<UUID> pack = packs.get().get(key);
        if (pack == null) return;
        pack.remove(m.getUUID());
        pack.removeIf(id -> !(level.getEntity(id) instanceof CreatureEntity x) || !x.isAlive());
        if (!pack.isEmpty()) return;
        packs.get().remove(key);
        MinecraftServer server = level.getServer();
        Cities all = cities(server, planet);
        if (all == null || city >= all.cities().size()) return;
        long day = WorldClock.day(server);
        City c = all.cities().get(city);
        if (!CityDeals.taken(c, team, day)) return;
        edit(server, planet, x -> CityDeals.done(x, new CityDeals.Request(CityDeals.Ask.CLEAR, city, -1, "", CityDeals.PACK), team, day));
        for (ServerPlayer o : PeopleDeals.teamOn(server, planet, team)) Notify.bar(o, Notify.Tone.NEWS, "voyage.people.request_did", c.name());
        rewards(server, planet, team);
    }

    /**
     * A war between a planet's nations has had its fight in front of somebody: each team near it that had taken a city's
     * "side with us" for the side that came out on top has done it.
     */
    static void warOver(PlanetLevel level, PlanetPeople p, Cities.March m, boolean won) {
        MinecraftServer server = level.getServer();
        Cities all = p.cities().orElseThrow();
        City to = all.cities().get(m.to());
        int winner = won ? m.nation() : to.nation();
        long day = WorldClock.day(server);
        Set<String> near = new HashSet<>();
        for (ServerPlayer pl : level.players())
            if (Math.hypot(pl.getX() - to.x(), pl.getZ() - to.z()) <= WAR_NEAR) near.add(PlanetPeoples.team(server, pl.getUUID()));
        for (String team : near)
            for (City c : all.cities()) {
                if (c.nation() != winner || !CityDeals.taken(c, team, day)) continue;
                Optional<CityDeals.Request> q = CityDeals.offer(all, c, team, day, hunters(level), Set.of());
                if (q.isEmpty() || q.get().ask() != CityDeals.Ask.SIDE) continue;
                edit(server, p.planet(), x -> CityDeals.done(x, q.get(), team, day));
                for (ServerPlayer o : PeopleDeals.teamOn(server, p.planet(), team)) Notify.bar(o, Notify.Tone.NEWS, "voyage.people.sided", c.name());
                rewards(server, p.planet(), team);
            }
    }

    // ---- Spore's deeds ----------------------------------------------------------------------------------------

    /** Spice taken by hand from a vent a city works: a lot once a day, and the city remembers it as stolen. Whether the vent was a city's. */
    static boolean vent(ServerPlayer pl, BlockPos pos) {
        if (!(pl.level() instanceof PlanetLevel level) || pl.gameMode.isCreative()) return false;
        String planet = level.dimension().location().toString();
        Cities all = cities(pl.server, planet);
        Optional<Spice> spice = Climates.spice(pl.server, planet);
        if (all == null || spice.isEmpty()) return false;
        List<int[]> vents = Climates.vents(pl.server, planet);
        int[] works = CityRules.vents(all, vents);
        for (int i = 0; i < works.length; i++) {
            if (works[i] < 0) continue;
            int[] v = vents.get(works[i]);
            if (Math.abs(v[0] - pos.getX()) > 3 || Math.abs(v[1] - pos.getZ()) > 3) continue;
            City c = all.cities().get(i);
            String team = PlanetPeoples.team(pl.server, pl.getUUID());
            long day = WorldClock.day(pl.server);
            Optional<City> after = CityDeals.stole(c, team, day);
            if (after.isEmpty()) {
                Notify.bar(pl, Notify.Tone.NOTE, "voyage.people.vent_taken_today", c.name());
                return true;
            }
            PlanetCities.edit(pl.server, planet, c.index(), x -> CityDeals.stole(x, team, day).orElse(x));
            ItemStack lot = new ItemStack(Empires.item(spice.get()), SpiceRules.LOT);
            if (!pl.getInventory().add(lot)) pl.drop(lot, false);
            Notify.bar(pl, Notify.Tone.DANGER, "voyage.people.vent_stolen", c.name());
            PlanetCities.alarm(level, PlanetPeoples.of(pl.server, planet).orElseThrow(), c, team);
            return true;
        }
        return false;
    }

    /** A bucket of water or lava, poured near a city: a flood that reaches it later is laid at the team's door. */
    private static void poured(ServerPlayer pl, ItemStack held, BlockPos at) {
        if (!(held.getItem() instanceof BucketItem b) || b.content == Fluids.EMPTY || !(pl.level() instanceof PlanetLevel level)) return;
        pouredNear(level, PlanetPeoples.team(pl.server, pl.getUUID()), at.getX(), at.getZ());
    }

    /** Someone of a team let water or lava loose here, by hand or by a ship's tool. */
    static void pouredNear(PlanetLevel level, String team, double x, double z) {
        Cities all = cities(level.getServer(), level.dimension().location().toString());
        if (all == null) return;
        for (City c : all.cities())
            if (c.built() && PlanetCities.out(c, x, z) <= POUR_NEAR) poured.get().put(key(level.dimension().location().toString(), c.index()), new Pour(team, level.getGameTime()));
    }

    /** Water or lava was stopped at a city's ring: still a flood, laid at whoever let it loose (once a minute at most). */
    static void floodReached(ServerLevel level, City c) {
        String planet = level.dimension().location().toString(), key = key(planet, c.index());
        long now = level.getGameTime();
        if (now - flooded.get().getOrDefault(key, -1200L) < 1200) return;
        flooded.get().put(key, now);
        Pour by = poured.get().get(key);
        if (by == null || now - by.tick() > POURED) return;
        remember(level.getServer(), planet, c.index(), by.team(), PeopleMemory.FLOODED, 1);
        PlanetPeoples.of(level.getServer(), planet).ifPresent(p -> PlanetCities.alarm(level, p, c, by.team()));
    }

    /** A climate tool pushed the planet: each city the ship is near takes it as help or harm, as Spore's do. */
    public static void climateTool(ServerPlayer pl, ShipEntity ship, boolean good) {
        if (!(ship.level() instanceof PlanetLevel level)) return;
        String planet = level.dimension().location().toString();
        Cities all = cities(pl.server, planet);
        if (all == null) return;
        String team = PlanetPeoples.team(pl.server, pl.getUUID());
        for (City c : all.cities())
            if (c.built() && Math.hypot(ship.getX() - c.x(), ship.getZ() - c.z()) <= CityRules.SHIP_RANGE)
                remember(pl.server, planet, c.index(), team, good ? PeopleMemory.GOOD_TOOL : PeopleMemory.BAD_TOOL, 1);
    }

    /** A bomb fell in a city: one of its buildings burns, unless the floor between teams spares it; remembered either way. */
    static void bombed(ServerLevel level, PlanetPeople p, City c, ServerPlayer by) {
        MinecraftServer server = level.getServer();
        String team = PlanetPeoples.team(server, by.getUUID());
        long day = WorldClock.day(server);
        boolean spared = CityDeals.shielded(c, team, (a, b) -> PeopleDeals.atWar(server, a, b));
        PlanetCities.edit(server, p.planet(), c.index(), x -> CityDeals.destroyed(x, team, day, spared));
    }

    // ---- an assault -------------------------------------------------------------------------------------------

    /**
     * A War Banner planted by a planet's city: a member who may plant one begins an assault for their town, unless the
     * floor between teams, tribute already owed, or another town's colony on the planet forbids it. Empty when no planet
     * city is near enough for this to be about one.
     */
    public static Optional<Boolean> declare(ServerPlayer pl, BlockPos pos) {
        if (!(pl.level() instanceof PlanetLevel level)) return Optional.empty();
        MinecraftServer server = pl.server;
        String planet = level.dimension().location().toString();
        Cities all = cities(server, planet);
        if (all == null) return Optional.empty();
        City c = null;
        SiegeRules.Gate gate = null;
        double best = SiegeRules.BANNER_RANGE;
        for (City x : all.cities())
            for (SiegeRules.Gate g : SiegeRules.Gate.values()) {
                int[] f = g.face(CityGrid.WALL, 0);
                double d = Math.hypot(pos.getX() - x.x() - f[0], pos.getZ() - x.z() - f[1]);
                if (d <= best) { best = d; c = x; gate = g; }
            }
        if (c == null) return Optional.empty();
        Optional<Town> town = RivalCities.townOf(server, pl.getUUID());
        if (town.isEmpty()) {
            Notify.bar(pl, Notify.Tone.DANGER, "voyage.people.assault_no_town");
            return Optional.of(false);
        }
        if (!dev.primordia.neoforge.civ.Roles.check(pl, town.get(), dev.primordia.core.civ.TownRoles.Act.WAR_BANNER)) return Optional.of(false);
        String team = PlanetPeoples.team(server, pl.getUUID());
        if (assaulted(planet, c.index())) {
            Notify.bar(pl, Notify.Tone.DANGER, "voyage.people.assault_on", c.name());
            return Optional.of(false);
        }
        // An empire's city, or one a town took from it, is fought for from the air.
        if (c.book().owner().isPresent() || EmpireCities.holder(server, PlanetPeoples.of(server, planet).orElseThrow(), c).isPresent()) {
            Notify.bar(pl, Notify.Tone.NOTE, "voyage.star_war.no_banner", c.name());
            return Optional.of(false);
        }
        Optional<CityDeals.NoAssault> no = CityDeals.assaultRefusal(c, team, (a, b) -> PeopleDeals.atWar(server, a, b));
        if (no.isEmpty() && otherColony(server, planet, town.get().id())) {
            Notify.bar(pl, Notify.Tone.DANGER, "voyage.people.assault_colony", c.name());
            return Optional.of(false);
        }
        if (no.isPresent()) {
            Notify.bar(pl, Notify.Tone.DANGER, switch (no.get()) {
                case FLOOR -> "voyage.people.assault_floor";
                case PAYING -> "voyage.people.assault_paying";
                case BUILDING -> "voyage.people.assault_building";
            }, c.name());
            return Optional.of(false);
        }
        long day = WorldClock.day(server);
        int ci = c.index();
        assaults.get().put(key(planet, ci), new Assault(team, town.get().id(), planet, pos.immutable(), gate, level.getGameTime()));
        PlanetCities.edit(server, planet, ci, x -> CityDeals.assaulted(x, team, day));
        level.playSound(null, new BlockPos(c.x(), c.y() + 4, c.z()), dev.primordia.neoforge.sound.PrimordiaSounds.SIEGE_ALARM.get(), SoundSource.HOSTILE, 6, 1);
        Notify.chatAll(server, RivalCities.members(server, town.get()), Notify.Tone.DANGER, "voyage.people.assault_begun", town.get().name(), c.name());
        return Optional.of(true);
    }

    /** Whether another town has a colony on this planet: then no town may assault its cities unless the two are at war and PvP is on. */
    static boolean otherColony(MinecraftServer server, String planet, UUID town) {
        for (var o : Climates.colonies(server, planet)) {
            if (o.town().equals(town)) continue;
            String us = dev.primordia.core.faction.Side.town(town).key(), them = dev.primordia.core.faction.Side.town(o.town()).key();
            if (!(PeopleDeals.atWar(server, us, them) && server.isPvpAllowed())) return true;
        }
        return false;
    }

    /** A War Banner by a planet city is gone: its assault is over. */
    public static void bannerDown(MinecraftServer server, String dim, BlockPos pos) {
        assaults.get().entrySet().removeIf(e -> {
            if (!e.getValue().dim.equals(dim) || !e.getValue().banner.equals(pos)) return false;
            ended(server, e.getKey(), e.getValue(), "voyage.people.assault_banner");
            return true;
        });
    }

    private static void ended(MinecraftServer server, String key, Assault a, String line) {
        TownOf(server, a.town).ifPresent(t -> {
            String name = PlanetPeoples.of(server, a.dim).flatMap(PlanetPeople::cities)
                    .map(all -> all.cities().get(Integer.parseInt(key.substring(key.lastIndexOf('/') + 1))).name()).orElse("");
            Notify.chatAll(server, RivalCities.members(server, t), Notify.Tone.NOTE, line, name);
        });
    }

    private static Optional<Town> TownOf(MinecraftServer server, UUID town) {
        return dev.primordia.neoforge.civ.TownSavedData.get(server).get(town);
    }

    /**
     * A second of an assault, the siege rules on a planet city: the attackers work the gate nearest their banner while the
     * walls' engines and the guards answer; through it, they hold the square with no guard left in it. A city the floor
     * between teams shields holds at its last quarter, and the assault is called off. Taken, it pays tribute.
     */
    private static void assault(PlanetLevel level, PlanetPeople p, City c, Assault a) {
        MinecraftServer server = level.getServer();
        String key = key(p.planet(), c.index());
        long now = level.getGameTime();
        int[] face = a.gate.face(CityGrid.WALL + 3, 0);
        double gx = c.x() + 0.5 + face[0], gz = c.z() + 0.5 + face[1];
        boolean atGate = false, inSquare = false;
        ServerPlayer near = null;
        for (ServerPlayer pl : level.players()) {
            if (pl.isSpectator() || !PlanetPeoples.team(server, pl.getUUID()).equals(a.team)) continue;
            double d = Math.hypot(pl.getX() - c.x(), pl.getZ() - c.z());
            if (d > CityRules.held(c) + SiegeRules.BANNER_RANGE) continue;
            a.lastSeen = now;
            atGate |= Math.hypot(pl.getX() - gx, pl.getZ() - gz) <= AT_WORK;
            inSquare |= Math.abs(pl.getX() - c.x() - 0.5) <= RivalCityLayout.SQUARE && Math.abs(pl.getZ() - c.z() - 0.5) <= RivalCityLayout.SQUARE;
            if (near == null || pl.distanceToSqr(c.x(), c.y(), c.z()) < near.distanceToSqr(c.x(), c.y(), c.z())) near = pl;
        }
        if (now - a.lastSeen > LAPSES) {
            assaults.get().remove(key);
            ended(server, key, a, "voyage.people.assault_lapsed");
            return;
        }
        if (near != null) {
            PlanetCities.shoot(level, p, c, near, GUARDS_SHIPS);
            for (CreatureEntity g : guards(level, key)) if (g.distanceTo(near) <= THROW && now % THROW_EVERY < PlanetPeoples.PERIOD) ThrownSpear.launch(g, near, SPEAR);
        }
        if (a.gateMeter < 1) {
            a.gateMeter = SiegeRules.gateTick(a.gateMeter, c.size() == CitySize.CITY, atGate, false, PlanetPeoples.PERIOD);
            if (a.gateMeter >= 1) level.playSound(null, BlockPos.containing(gx, c.y() + 1, gz), SoundEvents.IRON_DOOR_OPEN, SoundSource.HOSTILE, 2, 0.6f);
            return;
        }
        boolean guarded = guards(level, key).stream().anyMatch(g -> Math.abs(g.getX() - c.x()) <= RivalCityLayout.SQUARE && Math.abs(g.getZ() - c.z()) <= RivalCityLayout.SQUARE);
        a.square = SiegeRules.meterTick(a.square, c.size(), inSquare, guarded, false, false, PlanetPeoples.PERIOD);
        boolean shielded = CityDeals.shielded(c, a.team, (x, y) -> PeopleDeals.atWar(server, x, y));
        if (shielded && a.square >= CityDeals.HOLDS_AT) {
            assaults.get().remove(key);
            ended(server, key, a, "voyage.people.assault_holds");
            return;
        }
        if (a.square < 1) return;
        assaults.get().remove(key);
        long day = WorldClock.day(server);
        PlanetCities.edit(server, p.planet(), c.index(), x -> CityDeals.conquered(x, a.team, day));
        TownOf(server, a.town).ifPresent(t -> Notify.chatAll(server, RivalCities.members(server, t), Notify.Tone.NEWS, "voyage.people.assault_won",
                t.name(), c.name(), CityDeals.TRIBUTE_DAWNS));
        level.playSound(null, new BlockPos(c.x(), c.y() + 4, c.z()), SoundEvents.BELL_BLOCK, SoundSource.BLOCKS, 6f, 0.6f);
    }

    /** A day of tribute from a planet's cities to each team owed it that has a member online. */
    static void tribute(MinecraftServer server, PlanetPeople p, Set<String> online, long day) {
        if (p.cities().isEmpty() || p.cities().get().cities().stream().allMatch(c -> c.book().tribute().isEmpty())) return;
        CityDeals.Paid paid = CityDeals.tribute(p.cities().get(), online, day);
        if (paid.pay().isEmpty()) return;
        PlanetPeoples.put(server, p.withCities(paid.cities()));
        int star = dev.primordia.neoforge.voyage.StarWars.star(server, p.planet());
        paid.pay().forEach((team, n) -> dev.primordia.core.faction.Side.parse(team)
                .filter(s -> s.kind().equals(dev.primordia.core.faction.Side.TOWN))
                .map(s -> UUID.fromString(s.id()))
                .ifPresent(t -> Money.earnFund(server, t, dev.primordia.neoforge.voyage.StarWars.unrest(server, t, star) > 0 ? dev.primordia.core.voyage.fight.StarWar.half(n) : n, MoneyRules.FUND)));
    }

    // ---- rewards ----------------------------------------------------------------------------------------------

    /**
     * Pays what a team's moods have newly reached at a planet's cities. Liked: the market opens, and the city marks the
     * planet's finds and camps on the team's map. Friendly: a citizen may join, the city buys the planet's spice, and its
     * engines guard the team's ships near it. Every city Friendly: the planet's page is complete, a badge, and when its
     * people reach space they begin as the team's ally.
     */
    static void rewards(MinecraftServer server, String planet, String team) {
        Optional<PlanetPeople> found = PlanetPeoples.of(server, planet);
        if (found.isEmpty() || found.get().cities().isEmpty()) return;
        PlanetPeople p = found.get();
        Cities all = p.cities().get();
        List<ServerPlayer> here = PeopleDeals.teamOn(server, planet, team);
        boolean changed = false;
        for (City c : all.cities()) {
            List<PeopleMood.Band> owed = CityDeals.owed(c, team);
            if (owed.isEmpty()) continue;
            for (PeopleMood.Band b : owed)
                for (ServerPlayer pl : here) {
                    if (b == PeopleMood.Band.LIKED) {
                        dev.primordia.neoforge.voyage.Finds.light(server, dev.primordia.neoforge.voyage.Finds.team(pl), planet);
                        Notify.news(pl, Notify.Tone.NEWS, "voyage.people.city_liked", c.name());
                    } else Notify.news(pl, Notify.Tone.NEWS, "voyage.people.city_friendly", c.name());
                }
            if (owed.contains(PeopleMood.Band.LIKED)) {
                // The city tells of the planet's camps: the team has seen them all.
                List<dev.primordia.core.galaxy.people.Camp> camps = new ArrayList<>();
                for (var camp : p.camps()) camps.add(camp.seen().contains(team) ? camp : camp.seenBy(team));
                p = p.withCamps(camps);
            }
            all = all.city(c.index(), x -> CityDeals.rewardedTo(x, team));
            changed = true;
        }
        p = p.withCities(all);
        if (!p.allies().contains(team) && CityDeals.allFriendly(all, team)) {
            List<String> allies = new ArrayList<>(p.allies());
            allies.add(team);
            p = p.withAllies(allies);
            changed = true;
            for (ServerPlayer pl : here) {
                dev.primordia.neoforge.progress.Progression.giveDna(pl, ALLY_DNA, "voyage.people.cities_won");
                NeoForge.EVENT_BUS.post(new DeedEvent(pl, DeedEvent.CITIES_WON, planet));
                Notify.news(pl, Notify.Tone.NEWS, "voyage.people.cities_won");
            }
        }
        if (changed) PlanetPeoples.put(server, p);
        if (changed && p.allies().contains(team)) PeopleStars.join(server, p);
    }

    /** A Friendly city's engines shoot at Corsairs near any ship of a team it is Friendly with. */
    private static void defend(PlanetLevel level, PlanetPeople p, City c) {
        if (level.getGameTime() % 40 >= PlanetPeoples.PERIOD) return;
        double r = GUARDS_SHIPS + RivalCityLayout.footprint(c.size());
        AABB box = new AABB(c.x() - r, level.getMinBuildHeight(), c.z() - r, c.x() + r, level.getMaxBuildHeight() + 256, c.z() + r);
        List<ShipEntity> friends = level.getEntitiesOfClass(ShipEntity.class, box, s -> s.isAlive() && s.owner() != null
                && CityDeals.band(c, PlanetPeoples.team(level.getServer(), s.owner())).atLeast(PeopleMood.Band.FRIENDLY));
        if (friends.isEmpty()) return;
        for (Voids.CorsairEntity foe : level.getEntitiesOfClass(Voids.CorsairEntity.class, box, s -> s.isAlive() && s.owner() == null && !s.adrift()))
            if (friends.stream().anyMatch(s -> s.distanceTo(foe) <= GUARDS_SHIPS)) {
                PlanetCities.shoot(level, p, c, foe, r);
                return;
            }
    }

    // ---- for tests --------------------------------------------------------------------------------------------

    @Nullable
    public static CreatureEntity forTestsStaff(ServerLevel level, String planet, int city, String role) {
        UUID id = staff.get().getOrDefault(key(planet, city), Map.of()).get(role);
        return id != null && level.getEntity(id) instanceof CreatureEntity m ? m : null;
    }

    /** Begins an assault on a city by a team as if its banner stood at a gate, without a town. */
    public static void forTestsAssault(PlanetLevel level, int city, String team, SiegeRules.Gate gate) {
        String planet = level.dimension().location().toString();
        assaults.get().put(key(planet, city), new Assault(team, new UUID(0, 0), planet, BlockPos.ZERO, gate, level.getGameTime()));
    }

    public static void forTestsEnd(String planet, int city) {
        assaults.get().remove(key(planet, city));
    }

    public static boolean forTestsAssaulted(String planet, int city) {
        return assaulted(planet, city);
    }

    /** Puts an assault's gate meter, as if its attackers had worked it so long. */
    public static void forTestsGate(String planet, int city, double meter) {
        Assault a = assaults.get().get(key(planet, city));
        if (a != null) a.gateMeter = meter;
    }

    public static void forTestsTick(PlanetLevel level, int city) {
        PlanetPeople p = PlanetPeoples.of(level.getServer(), level.dimension().location().toString()).orElseThrow();
        tick(level, p, p.cities().orElseThrow().cities().get(city), PlanetCities.nearestPlayer(level, p.cities().get().cities().get(city)));
    }
}
