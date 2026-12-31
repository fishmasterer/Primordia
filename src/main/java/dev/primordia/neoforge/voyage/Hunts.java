package dev.primordia.neoforge.voyage;

import dev.primordia.core.civ.Town;
import dev.primordia.core.galaxy.Charting;
import dev.primordia.core.galaxy.Clues;
import dev.primordia.core.galaxy.EmpireLand;
import dev.primordia.core.galaxy.Galaxy;
import dev.primordia.core.galaxy.PlanetRecipe;
import dev.primordia.core.galaxy.Site;
import dev.primordia.core.galaxy.Star;
import dev.primordia.core.galaxy.StarPlanets;
import dev.primordia.core.galaxy.SystemLayout;
import dev.primordia.core.voyage.Empire;
import dev.primordia.core.voyage.EmpireJob;
import dev.primordia.core.voyage.Hull;
import dev.primordia.core.voyage.SurveyRules;
import dev.primordia.core.voyage.ship.ShipLayout;
import dev.primordia.neoforge.PrimordiaConfig;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import dev.primordia.neoforge.voyage.space.Deep;
import dev.primordia.neoforge.worldgen.PlanetLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.SplittableRandom;
import java.util.UUID;

/**
 * Hunts: jobs found by clues ({@link Clues}), the Spore way, rather than by a name on the map. An empire that lost
 * something (FETCH) or a ship (SEEK) tells your town where to look in a few true statements, and you work out which
 * star they mean.
 *
 * <p>A hunt belongs to the town it was offered to, as every job does: each member sees its clues and any of them can
 * find it and hand it in. What is hunted is sealed to that town: a case at a site on the planet (FETCH), or a ship
 * adrift in the Deep (SEEK). Only its members can open it, so a rival who gets there first can take nothing that
 * spoils the hunt. Nothing happens while the town is offline: there is no timer.
 */
public final class Hunts {
    private Hunts() {}

    // ---- what is found ----------------------------------------------------------------------------------------

    /** What a FETCH hunt brings back, sealed to its hunt. */
    public static final DeferredItem<Item> LOST_CARGO = Voyage.ITEMS.register("lost_cargo", () -> new Item(new Item.Properties().stacksTo(1).fireResistant()));
    /** What a SEEK hunt brings back: the drifting ship's log. */
    public static final DeferredItem<Item> SHIP_LOG = Voyage.ITEMS.register("ship_log", () -> new Item(new Item.Properties().stacksTo(1).fireResistant()));

    public static final DeferredHolder<EntityType<?>, EntityType<DrifterEntity>> DRIFTER = Voyage.ENTITIES.register("drifter",
            () -> EntityType.Builder.<DrifterEntity>of(DrifterEntity::new, MobCategory.MISC).sized(1.7f, 1.2f).clientTrackingRange(16).updateInterval(2).build("drifter"));

    /** The entity tag every case carries, and the start of the one that names its hunt. */
    static final String CASE = "primordia_hunt_case", CASE_OF = "primordia_hunt=";
    /** What the custom data of a found thing names its hunt by. */
    static final String HUNT = "PrimordiaHunt";

    /** How near a member comes before what is hunted is put out, and how near a drifting ship gives its log, in blocks. */
    static final double PUT_OUT = 96, REACH = 12;
    /** How near a Corsair keeps a drifting ship's log from being taken. */
    static final double GUARD = 64;
    /** Where a drifting ship hangs in its system: this far from the sun, above the plane the planets lie in. */
    static final double DRIFT_OUT = 3300, DRIFT_UP = 300;
    /** One SEEK hunt in this many finds Corsairs there first. */
    static final int CORSAIRS_ONE_IN = 3;
    /** Every how many checks (of five seconds) the way to what is hunted is told again. */
    private static final int TELL_EVERY = 3;

    /** How many checks each player has had while near a hunt: for telling the way now and then. Memory-only. */
    private static final ServerScoped<Map<UUID, Integer>> told = ServerScoped.perPlayer(HashMap::new); // memory-only: a hint on the action bar
    /** The SEEK hunts whose Corsairs came out since the server started. Memory-only: after a restart they are there again. */
    private static final ServerScoped<Set<String>> ambushed = ServerScoped.of(HashSet::new); // memory-only: Corsairs aren't saved either

    static void register(IEventBus modBus) {
        modBus.addListener((EntityAttributeCreationEvent e) -> e.put(DRIFTER.get(), ShipEntity.createAttributes().build()));
        dev.primordia.neoforge.clock.WorldClock.everyPlayer(100, Hunts::look);
        NeoForge.EVENT_BUS.addListener((PlayerInteractEvent.EntityInteract e) -> {
            if (!e.getTarget().getTags().contains(CASE)) return;
            if (e.getEntity() instanceof ServerPlayer p && e.getHand() == InteractionHand.MAIN_HAND) open(p, e.getTarget());
            e.setCanceled(true);
            e.setCancellationResult(InteractionResult.SUCCESS);
        });
    }

    public static boolean on() {
        return PrimordiaConfig.get(PrimordiaConfig.CLUE_HUNTS);
    }

    /** A hunt's name in saves, items and entities: town, giver, kind and target. Unique while it is open. */
    public static String key(UUID town, String giver, EmpireJob j) {
        return town + "|" + giver + "|" + j.kind().id + "|" + j.target();
    }

    /** The hunts a town has open, by {@link #key}. */
    static Map<String, EmpireJob> open(MinecraftServer server, UUID town) {
        Map<String, EmpireJob> out = new java.util.TreeMap<>();
        EmpireRealms.Data.get(server).boards.forEach((k, b) -> {
            if (!k.startsWith(town.toString())) return;
            String giver = k.substring(k.indexOf('|') + 1);
            for (EmpireJob j : b.open) if (j.kind().hunt()) out.put(key(town, giver, j), j);
        });
        return out;
    }

    // ---- offering ---------------------------------------------------------------------------------------------

    /**
     * The hunts an empire could offer a town now: a FETCH from every empire, and a SEEK too from those who keep
     * records or trade far (Scholars and Traders). Each is drawn from the empire's seed, the town and how many jobs it
     * has opened, so two towns get different hunts and the same town never gets a new one by asking again.
     */
    static List<EmpireJob> choices(MinecraftServer server, UUID town, String giver, Star from, int serial) {
        if (!on() || giver.equals(Jobs.TOWN)) return List.of();
        Empire e = Empires.get(giver).orElse(null);
        if (e == null || e.core()) return List.of();
        Galaxy g = Galaxies.galaxy(server);
        Map<Integer, Charting.State> known = Charting.known(g, Galaxies.Data.get(server).charted(town), Charting.sight(2));
        Set<Integer> pool = known.keySet();
        Map<Integer, String> holders = EmpireRealms.holders(server);
        long seed = Empires.seed(server) ^ Empires.key(town, giver).hashCode() * 0x9E3779B97F4A7C15L ^ serial * 0xBF58476D1CE4E5B9L;
        List<Star> targets = pool.stream().map(a -> g.star(a).orElseThrow())
                .filter(s -> s.role() == Star.Role.NONE && s.address() != from.address() && s.kind() != Star.Kind.CENTRE && !g.gloam(s)
                        && !holders.getOrDefault(s.address(), "").startsWith(EmpireLand.TOWN)) // never in a team's own space
                .sorted(Comparator.comparingInt(Star::address)).toList();
        List<EmpireJob> out = new ArrayList<>();
        hunt(server, g, seed, targets.stream().filter(s -> !s.planets().isEmpty()).toList(), from, pool, true)
                .ifPresent(h -> out.add(new EmpireJob(EmpireJob.Kind.FETCH, StarPlanets.id(h.star.address(), h.planet).dimension(), 1,
                        1_200 + (int) Math.round(from.distance(h.star) * 25), 8).withClues(h.clues)));
        boolean far = e.trait().equals("scholar") || e.trait().equals("trader");
        if (far && Deep.on())
            hunt(server, g, seed ^ 0x5DEECE66DL, targets.stream().filter(s -> s.kind() != Star.Kind.BLACK_HOLE).toList(), from, pool, false)
                    .ifPresent(h -> out.add(new EmpireJob(EmpireJob.Kind.SEEK, String.valueOf(h.star.address()), 1,
                            1_500 + (int) Math.round(from.distance(h.star) * 25), 6).withClues(h.clues)));
        return out;
    }

    /** Clues to one star, for a ship lost on its way from another: empty if none tell it from its neighbours. */
    static Optional<List<Clues.Clue>> seek(MinecraftServer server, UUID town, Star at, Star from, long seed) {
        Galaxy g = Galaxies.galaxy(server);
        Set<Integer> known = Charting.known(g, Galaxies.Data.get(server).charted(town), Charting.sight(2)).keySet(), pool = new HashSet<>(known);
        pool.add(at.address()); // whoever lost it says that much
        SplittableRandom r = new SplittableRandom(seed);
        for (int tries = 0; tries < 6; tries++) {
            var clues = Clues.make(g, r.nextLong(), at, -1, from, pool, known);
            if (clues.isPresent()) return clues;
        }
        return Optional.empty();
    }

    private record Drawn(Star star, int planet, List<Clues.Clue> clues) {}

    /** A target drawn from the list, and clues to it; a few tries, since some stars can't be told apart from their neighbours. */
    private static Optional<Drawn> hunt(MinecraftServer server, Galaxy g, long seed, List<Star> from, Star origin, Set<Integer> pool, boolean planet) {
        if (from.isEmpty()) return Optional.empty();
        SplittableRandom r = new SplittableRandom(seed);
        for (int tries = 0; tries < 6; tries++) {
            Star s = from.get(r.nextInt(from.size()));
            int p = planet ? r.nextInt(s.planets().size()) : -1;
            if (planet && WorldBreaker.broken(server, StarPlanets.id(s.address(), p).dimension())) continue;
            Optional<List<Clues.Clue>> clues = Clues.make(g, r.nextLong(), s, p, origin, pool, pool);
            if (clues.isPresent()) return Optional.of(new Drawn(s, p, clues.get()));
        }
        return Optional.empty();
    }

    // ---- handing in -------------------------------------------------------------------------------------------

    /** Whether this player carries what this hunt is after. */
    static boolean carries(ServerPlayer p, String key) {
        for (ItemStack s : p.getInventory().items) if (isFor(s, key)) return true;
        return isFor(p.getOffhandItem(), key);
    }

    /** Takes every copy of what this hunt was after from a player who handed it in. */
    static void takeAll(ServerPlayer p, String key) {
        var inv = p.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) if (isFor(inv.getItem(i), key)) inv.setItem(i, ItemStack.EMPTY);
    }

    static boolean isFor(ItemStack s, String key) {
        if (!s.is(LOST_CARGO.get()) && !s.is(SHIP_LOG.get())) return false;
        CustomData d = s.get(DataComponents.CUSTOM_DATA);
        return d != null && d.copyTag().getString(HUNT).equals(key);
    }

    /** What a member takes from a case or a drifting ship: sealed to the hunt, with who it is for. */
    static ItemStack found(MinecraftServer server, String key, EmpireJob.Kind kind) {
        ItemStack s = new ItemStack(kind == EmpireJob.Kind.SEEK ? SHIP_LOG.get() : LOST_CARGO.get());
        CompoundTag t = new CompoundTag();
        t.putString(HUNT, key);
        s.set(DataComponents.CUSTOM_DATA, CustomData.of(t));
        String giver = key.split("\\|")[1];
        String name = Empires.get(giver).map(Empire::name).orElse(giver);
        s.set(DataComponents.LORE, new ItemLore(List.of(Component.translatable("primordia.ui.voyage.hunt.for", name).withStyle(net.minecraft.ChatFormatting.GRAY))));
        return s;
    }

    /** Gives a member what was found, unless they carry it already. */
    private static void give(ServerPlayer p, String key, EmpireJob j) {
        if (carries(p, key)) {
            Notify.bar(p, Notify.Tone.NOTE, "voyage.hunt.have");
            return;
        }
        p.getInventory().placeItemBackInInventory(found(p.server, key, j.kind()));
        p.serverLevel().playSound(null, p.blockPosition(), SoundEvents.VAULT_OPEN_SHUTTER, SoundSource.PLAYERS, 0.8f, 1f);
        String giver = key.split("\\|")[1];
        Notify.news(p, Notify.Tone.NEWS, j.kind() == EmpireJob.Kind.SEEK ? "voyage.hunt.log" : "voyage.hunt.found", Empires.get(giver).map(Empire::name).orElse(giver));
    }

    // ---- out in the galaxy ------------------------------------------------------------------------------------

    /** Every five seconds for each player: what their town hunts near them is put out, and the way to it told. */
    static void look(ServerPlayer p) {
        Town town = Voyage.town(p).orElse(null);
        if (town == null || !on()) return;
        Level level = p.level();
        Map<String, EmpireJob> hunts = open(p.server, town.id());
        dropStale(p, town.id(), hunts);
        if (level instanceof PlanetLevel made) {
            sweepCases((ServerLevel) level, p, town.id(), hunts);
            String here = Planets.entryAt(level).map(Map.Entry::getKey).orElse("");
            hunts.forEach((k, j) -> { if (j.kind() == EmpireJob.Kind.FETCH && j.target().equals(here)) caseNear(p, made, k, j); });
        } else if (Deep.is(level)) {
            Optional<Star> system = Deep.systemOf(p);
            if (system.isEmpty()) return;
            hunts.forEach((k, j) -> { if (j.kind() == EmpireJob.Kind.SEEK && j.target().equals(String.valueOf(system.get().address()))) drifterNear(p, (ServerLevel) level, system.get(), k, j); });
        }
    }

    /** Copies a member still carries of a hunt another member has handed in are no use to anyone: they go. */
    private static void dropStale(ServerPlayer p, UUID town, Map<String, EmpireJob> hunts) {
        var inv = p.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack s = inv.getItem(i);
            if (!s.is(LOST_CARGO.get()) && !s.is(SHIP_LOG.get())) continue;
            CustomData d = s.get(DataComponents.CUSTOM_DATA);
            String key = d == null ? "" : d.copyTag().getString(HUNT);
            if (key.startsWith(town.toString()) && !hunts.containsKey(key)) inv.setItem(i, ItemStack.EMPTY);
        }
    }

    public static ListTag forTestsChart(ServerPlayer p) {
        return chart(p).getList("List", net.minecraft.nbt.Tag.TAG_COMPOUND);
    }

    /** Where a FETCH hunt's case lies on its planet: by a wreck or a vault if the planet has one, else any site, else by the landing. */
    static BlockPos caseSpot(PlanetRecipe r) {
        List<Site> sites = r.sites();
        Optional<Site> site = sites.stream().filter(s -> s.kind() == Site.Kind.WRECK || s.kind() == Site.Kind.VAULT).findFirst().or(() -> sites.stream().findFirst());
        if (site.isPresent()) return new BlockPos(site.get().x() + 3, 0, site.get().z() + 3);
        var pads = r.script().pads();
        return pads.isEmpty() ? new BlockPos(40, 0, 40) : new BlockPos(pads.get(0).x() + 24, 0, pads.get(0).z() + 24);
    }

    private static void caseNear(ServerPlayer p, PlanetLevel level, String key, EmpireJob j) {
        BlockPos spot = caseSpot(level.recipe());
        double dx = spot.getX() + 0.5 - p.getX(), dz = spot.getZ() + 0.5 - p.getZ(), d = Math.hypot(dx, dz);
        if (d <= PUT_OUT && level.hasChunkAt(spot)) {
            BlockPos ground = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, spot);
            if (cases(level, key, new AABB(ground).inflate(16)).isEmpty()) putOut(level, ground, key);
            level.sendParticles(ParticleTypes.END_ROD, ground.getX() + 0.5, ground.getY() + 1.5, ground.getZ() + 0.5, 6, 0.1, 2.5, 0.1, 0.01);
        }
        if (d > 24 && !carries(p, key) && told.get().merge(p.getUUID(), 1, Integer::sum) % TELL_EVERY == 1)
            Notify.bar(p, Notify.Tone.HINT, "voyage.hunt.here", (int) Math.round(d), Notify.text("voyage.life.compass." + SurveyRules.compass(dx, dz)));
    }

    /** A sealed case: a vault to look at, and a box to use it by. Both are tagged with their hunt and saved with the chunk. */
    static void putOut(ServerLevel level, BlockPos at, String key) {
        CompoundTag look = new CompoundTag();
        look.putString("id", "minecraft:block_display");
        CompoundTag state = new CompoundTag();
        state.putString("Name", "minecraft:vault");
        look.put("block_state", state);
        CompoundTag use = new CompoundTag();
        use.putString("id", "minecraft:interaction");
        use.putFloat("width", 1.2f);
        use.putFloat("height", 1.2f);
        use.putBoolean("response", true);
        for (CompoundTag t : List.of(look, use)) {
            ListTag tags = new ListTag();
            tags.add(StringTag.valueOf(CASE));
            tags.add(StringTag.valueOf(CASE_OF + key));
            t.put("Tags", tags);
            EntityType.create(t, level).ifPresent(e -> {
                e.moveTo(at.getX() + (e.getType() == EntityType.INTERACTION ? 0.5 : 0), at.getY(), at.getZ() + (e.getType() == EntityType.INTERACTION ? 0.5 : 0), 0, 0);
                e.setInvulnerable(true);
                level.addFreshEntity(e);
            });
        }
    }

    static List<Entity> cases(ServerLevel level, String key, AABB box) {
        return level.getEntities((Entity) null, box, e -> e.getTags().contains(CASE_OF + key));
    }

    /** Cases of this town's hunts that are over are taken away when a member comes by. Other towns' are left alone. */
    private static void sweepCases(ServerLevel level, ServerPlayer p, UUID town, Map<String, EmpireJob> hunts) {
        for (Entity e : level.getEntities((Entity) null, p.getBoundingBox().inflate(PUT_OUT), e -> e.getTags().contains(CASE))) {
            String key = e.getTags().stream().filter(t -> t.startsWith(CASE_OF)).findFirst().map(t -> t.substring(CASE_OF.length())).orElse("");
            if (key.startsWith(town.toString()) && !hunts.containsKey(key) || key.isEmpty()) e.discard();
        }
    }

    /** A member used a case: if it is sealed to their town, they take what is in it. */
    static void open(ServerPlayer p, Entity box) {
        String key = box.getTags().stream().filter(t -> t.startsWith(CASE_OF)).findFirst().map(t -> t.substring(CASE_OF.length())).orElse("");
        Town town = Voyage.town(p).orElse(null);
        EmpireJob j = town == null ? null : open(p.server, town.id()).get(key);
        if (j == null) {
            Notify.bar(p, Notify.Tone.NOTE, "voyage.hunt.sealed");
            return;
        }
        give(p, key, j);
    }

    /** Where a SEEK hunt's ship drifts in its star's cell of the Deep: the same place every time. */
    static Vec3 driftSpot(int star, String key) {
        double a = Math.floorMod(key.hashCode(), 360) * Math.PI / 180;
        return new Vec3(SystemLayout.middleX(star) + Math.cos(a) * DRIFT_OUT, DRIFT_UP, SystemLayout.middleZ(star) + Math.sin(a) * DRIFT_OUT);
    }

    private static void drifterNear(ServerPlayer p, ServerLevel level, Star star, String key, EmpireJob j) {
        Vec3 spot = driftSpot(star.address(), key);
        double dx = spot.x - p.getX(), dz = spot.z - p.getZ(), d = Math.hypot(dx, dz);
        if (d <= PUT_OUT && level.hasChunkAt(BlockPos.containing(spot))) {
            boolean there = !level.getEntitiesOfClass(DrifterEntity.class, new AABB(BlockPos.containing(spot)).inflate(200), x -> key.equals(x.hunt)).isEmpty();
            if (!there) {
                DrifterEntity ship = DRIFTER.get().create(level);
                if (ship != null) {
                    ship.dress(ShipLayout.starter(Math.floorMod(key.hashCode(), 2) == 0 ? Hull.HAULER : Hull.DART));
                    ship.hunt = key;
                    ship.moveTo(spot.x, spot.y, spot.z, Math.floorMod(key.hashCode(), 360), 0);
                    level.addFreshEntity(ship);
                }
                if (Math.floorMod(key.hashCode() >>> 3, CORSAIRS_ONE_IN) == 0 && ambushed.get().add(key)) Voids.spawnCorsairs(p, 2);
            }
        }
        if (d > REACH * 2 && !carries(p, key) && told.get().merge(p.getUUID(), 1, Integer::sum) % TELL_EVERY == 1)
            Notify.bar(p, Notify.Tone.HINT, "voyage.hunt.signal", (int) Math.round(d), Notify.text("voyage.life.compass." + SurveyRules.compass(dx, dz)));
    }

    /**
     * A ship adrift, for a SEEK hunt. It hangs still in the Deep where its clues lead, and gives its log to any member
     * of the hunting town who comes within reach, on foot or in a ship, once no Corsair is near it. Nothing harms it.
     * Never saved: it is put out again whenever a member comes near.
     */
    public static class DrifterEntity extends Hulks.HulkEntity {
        @Nullable String hunt;

        public DrifterEntity(EntityType<? extends ShipEntity> type, Level level) {
            super(type, level);
        }

        @Override
        public InteractionResult interact(Player player, InteractionHand hand) {
            if (player instanceof ServerPlayer p) takeLog(p);
            return InteractionResult.sidedSuccess(level().isClientSide);
        }

        @Override
        protected void onSecond(ServerLevel level) {
            if (hunt == null) {
                discard();
                return;
            }
            level.sendParticles(ParticleTypes.CAMPFIRE_COSY_SMOKE, getX(), getY() + 1, getZ(), 1, 0.8, 0.3, 0.8, 0.01);
            for (ServerPlayer p : level.players()) if (near(p, REACH)) takeLog(p);
            // Nobody of its town near it any more: it goes, and comes back when one is.
            if (level.players().stream().noneMatch(p -> near(p, PUT_OUT * 2))) discard();
        }

        private void takeLog(ServerPlayer p) {
            Town town = Voyage.town(p).orElse(null);
            EmpireJob j = town == null ? null : Hunts.open(p.server, town.id()).get(hunt);
            if (j == null) return; // another town's: nothing to say, it is only a wreck to them
            if (!level().getEntitiesOfClass(Voids.CorsairEntity.class, getBoundingBox().inflate(GUARD), c -> c.isAlive() && c.hostileTo(p)).isEmpty()) {
                Notify.bar(p, Notify.Tone.DANGER, "voyage.hunt.guarded");
                return;
            }
            if (!carries(p, hunt)) give(p, hunt, j);
        }
    }

    // ---- what the screens are sent ----------------------------------------------------------------------------

    /**
     * What a hunt's clues need for their words and the map: each star they name, by address, with its name if the team
     * has charted it, what kind of landmark it is, and whether it lies nearer the core than where the hunt was given.
     * Only stars on the team's map are ever named in clues, so nothing here is news to the team.
     */
    static CompoundTag marks(MinecraftServer server, UUID town, EmpireJob j) {
        Galaxy g = Galaxies.galaxy(server);
        Set<Integer> charted = Galaxies.Data.get(server).charted(town);
        long seed = Empires.seed(server);
        CompoundTag out = new CompoundTag();
        Star from = null;
        for (Clues.Clue c : j.clues()) if (c.type() == Clues.Type.ABOUT || c.type() == Clues.Type.CORE) from = g.star(c.a()).orElse(null);
        for (Clues.Clue c : j.clues())
            for (int a : c.stars()) {
                Star s = g.star(a).orElse(null);
                if (s == null) continue;
                CompoundTag m = new CompoundTag();
                boolean named = charted.contains(a) || s.role() != Star.Role.NONE || c.type() == Clues.Type.ABOUT || c.type() == Clues.Type.CORE;
                m.putString("Name", named ? s.name() : "");
                m.putString("Mark", Clues.landmark(s, seed).map(Clues.Mark::id).orElse(s.kind().id));
                if (from != null) m.putBoolean("Coreward", Clues.coreward(Clues.Light.of(s, true), Clues.Light.of(from, true)));
                out.put(String.valueOf(a), m);
            }
        return out;
    }

    /** A hunt for the map: its line, its clues and the stars they name. */
    static CompoundTag mapRow(MinecraftServer server, UUID town, String giver, EmpireJob j) {
        CompoundTag t = Jobs.write(j);
        t.remove("Target"); // the place the clues are there to hide: kept in the save only
        t.putString("Giver", Empires.get(giver).map(Empire::name).orElse(giver));
        t.put("Marks", marks(server, town, j));
        return t;
    }

    /** Every hunt a player's town has open, for the galaxy map; and whether the map may dim stars that don't fit. */
    static CompoundTag chart(ServerPlayer p) {
        CompoundTag out = new CompoundTag();
        out.putBoolean("Help", PrimordiaConfig.get(PrimordiaConfig.CLUE_HELP));
        ListTag list = new ListTag();
        Voyage.town(p).ifPresent(town -> EmpireRealms.Data.get(p.server).boards.forEach((k, b) -> {
            if (!k.startsWith(town.id().toString())) return;
            String giver = k.substring(k.indexOf('|') + 1);
            for (EmpireJob j : b.open) if (j.kind().hunt()) list.add(mapRow(p.server, town.id(), giver, j));
        }));
        out.put("List", list);
        return out;
    }

    // ---- for tests --------------------------------------------------------------------------------------------

    public static List<EmpireJob> forTestsChoices(MinecraftServer server, UUID town, String giver, int serial) {
        Galaxy g = Galaxies.galaxy(server);
        var realm = EmpireRealms.realms(server).get(giver);
        return choices(server, town, giver, realm == null ? g.home() : g.star(realm.home()).orElseThrow(), serial);
    }

    public static ItemStack forTestsFound(MinecraftServer server, String key, EmpireJob.Kind kind) {
        return found(server, key, kind);
    }

    public static void forTestsOpen(ServerPlayer p, Entity box) {
        open(p, box);
    }

    public static Map<String, EmpireJob> forTestsHunts(MinecraftServer server, UUID town) {
        return open(server, town);
    }

    /** Puts out a sealed case here; returns the box to use it by. */
    public static Entity forTestsPutOut(ServerLevel level, BlockPos at, String key) {
        putOut(level, at, key);
        return cases(level, key, new AABB(at).inflate(2)).stream().filter(e -> e.getType() == EntityType.INTERACTION).findFirst().orElseThrow();
    }

    public static List<Entity> forTestsCases(ServerLevel level, BlockPos at, String key) {
        return cases(level, key, new AABB(at).inflate(4));
    }

    public static DrifterEntity forTestsDrifter(ServerLevel level, Vec3 at, String key) {
        DrifterEntity ship = DRIFTER.get().create(level);
        ship.dress(ShipLayout.starter(Hull.DART));
        ship.hunt = key;
        ship.moveTo(at.x, at.y, at.z, 0, 0);
        level.addFreshEntity(ship);
        return ship;
    }

    public static void forTestsLook(ServerPlayer p) {
        look(p);
    }
}
