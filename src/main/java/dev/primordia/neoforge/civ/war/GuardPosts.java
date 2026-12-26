package dev.primordia.neoforge.civ.war;

import dev.primordia.neoforge.util.Notify;

import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.TownEffects;
import dev.primordia.core.civ.war.GuardRules;
import dev.primordia.core.claim.Claimant;
import dev.primordia.core.sim.Roles;
import dev.primordia.core.tribe.Tribe;
import dev.primordia.core.tribe.TribeMember;
import dev.primordia.core.work.Job;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.claim.Claims;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.tribe.RivalRaids;
import dev.primordia.neoforge.tribe.TribeSavedData;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BellBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * A town's guard posts and the guards on them (civilization-win-routes.md section 5): a Barracks gives 4 posts; each
 * post takes one of the tribe's guards, and the token hung on it sets that guard's kit. Ringing a bell on the town's
 * land, or a raid arriving, puts every guard on alarm. Guards fall back at 30% health and get up once, 40 s after
 * going down. The same rules will run a rival city's defence in a siege.
 */
public final class GuardPosts {
    private GuardPosts() {}

    static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(Primordia.MODID);
    static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(Primordia.MODID);

    public static final DeferredBlock<GuardPostBlock> GUARD_POST = BLOCKS.register("guard_post",
            () -> new GuardPostBlock(BlockBehaviour.Properties.of().mapColor(MapColor.WOOD).strength(2f).sound(SoundType.WOOD).noOcclusion()));
    public static final DeferredItem<BlockItem> GUARD_POST_ITEM = ITEMS.register("guard_post",
            () -> new BlockItem(GUARD_POST.get(), new Item.Properties()));

    /** Ticks an alarm lasts after the bell (3 minutes). */
    public static final int ALARM_TICKS = 3 * 60 * 20;
    /** How often posts are manned and kits checked. */
    static final int PERIOD = 40;
    /** A post this many blocks above its Town Hall counts as a wall or tower post. */
    public static final int HIGH = 3;

    /** town → game time its alarm ends. */
    private static final dev.primordia.neoforge.util.ServerScoped<Map<UUID, Long>> alarm = dev.primordia.neoforge.util.ServerScoped.of(() -> new HashMap<>()); // memory-only: a bell's alarm lasts a short while
    /** guard → game time it gets up; guards that have used their one recovery since dawn. */
    private static final dev.primordia.neoforge.util.ServerScoped<Map<UUID, Long>> gettingUp = dev.primordia.neoforge.util.ServerScoped.of(() -> new HashMap<>()); // memory-only: a downed guard's timer
    private static final dev.primordia.neoforge.util.ServerScoped<Set<UUID>> recovered = dev.primordia.neoforge.util.ServerScoped.of(() -> new HashSet<>()); // memory-only: the one recovery since dawn
    /** guard → it has fallen back to the Hall. */
    private static final dev.primordia.neoforge.util.ServerScoped<Set<UUID>> fellBack = dev.primordia.neoforge.util.ServerScoped.of(() -> new HashSet<>()); // memory-only: guards that fell back tonight

    public static void register(IEventBus modBus) {
        BLOCKS.register(modBus);
        ITEMS.register(modBus);
        TownEngines.register();
        modBus.addListener((BuildCreativeModeTabContentsEvent e) -> {
            if (e.getTabKey() != CreativeModeTabs.FUNCTIONAL_BLOCKS) return;
            e.accept(GUARD_POST_ITEM.get());
            e.accept(TownEngines.BALLISTA.get());
            e.accept(TownEngines.WALL_CATAPULT.get());
            e.accept(TownEngines.FIRE_POTS.get());
        });
        WorldClock.every(PERIOD, GuardPosts::tick);
        NeoForge.EVENT_BUS.addListener((dev.primordia.api.event.WorldClockEvent.NewDay e) -> { recovered.get().clear(); fellBack.get().clear(); });
        NeoForge.EVENT_BUS.addListener(GuardPosts::bell);
        NeoForge.EVENT_BUS.addListener(GuardPosts::wardenHit);
        NeoForge.EVENT_BUS.addListener((ServerStoppingEvent e) -> { alarm.get().clear(); gettingUp.get().clear(); recovered.get().clear(); fellBack.get().clear(); });
    }

    // ---- the saved posts ---------------------------------------------------------------------------------------

    public record Post(String dim, BlockPos pos) {}

    public static final class Data extends SavedData {
        public static final Factory<Data> FACTORY = new Factory<>(Data::new, Data::load, null);
        final Map<UUID, List<Post>> posts = new LinkedHashMap<>();

        public static Data get(MinecraftServer server) {
            return server.overworld().getDataStorage().computeIfAbsent(FACTORY, "primordia_guard_posts");
        }

        public List<Post> of(UUID town) {
            return List.copyOf(posts.getOrDefault(town, List.of()));
        }

        void add(UUID town, Post p) {
            posts.computeIfAbsent(town, k -> new ArrayList<>()).add(p);
            setDirty();
        }

        Optional<UUID> remove(Post p) {
            for (var e : posts.entrySet()) if (e.getValue().remove(p)) { setDirty(); return Optional.of(e.getKey()); }
            return Optional.empty();
        }

        public void forgetTown(UUID town) {
            if (posts.remove(town) != null) setDirty();
        }

        public Optional<UUID> townAt(Post p) {
            for (var e : posts.entrySet()) if (e.getValue().contains(p)) return Optional.of(e.getKey());
            return Optional.empty();
        }

        @Override
        public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
            ListTag l = new ListTag();
            posts.forEach((town, list) -> {
                for (Post p : list) {
                    CompoundTag t = new CompoundTag();
                    t.putUUID("Town", town);
                    t.putString("Dim", p.dim());
                    t.put("Pos", NbtUtils.writeBlockPos(p.pos()));
                    l.add(t);
                }
            });
            tag.put("Posts", l);
            return dev.primordia.neoforge.save.Versioned.stamp(tag, dev.primordia.neoforge.save.SaveFormats.GUARD_POSTS);
        }

        static Data load(CompoundTag saved, HolderLookup.Provider registries) {
            CompoundTag tag = dev.primordia.neoforge.save.Versioned.upgrade(saved, dev.primordia.neoforge.save.SaveFormats.GUARD_POSTS);
            Data d = new Data();
            for (Tag x : tag.getList("Posts", Tag.TAG_COMPOUND)) {
                CompoundTag t = (CompoundTag) x;
                NbtUtils.readBlockPos(t, "Pos").ifPresent(pos ->
                        d.posts.computeIfAbsent(t.getUUID("Town"), k -> new ArrayList<>()).add(new Post(t.getString("Dim"), pos)));
            }
            return d;
        }
    }

    static Post post(Level level, BlockPos pos) {
        return new Post(level.dimension().location().toString(), pos.immutable());
    }

    /** Posts a town may have: 4 per Barracks (TownEffects), and 2 more for a complete Arms ward. */
    public static int cap(MinecraftServer server, Town t) {
        return TownEffects.guardPosts(TownSavedData.get(server).buildings(t.id()))
                + dev.primordia.core.civ.WardPlan.POSTS * dev.primordia.neoforge.civ.WardLife.helping(server, t.id(), dev.primordia.core.civ.WardPlan.Purpose.ARMS).size();
    }

    // ---- placing and hanging --------------------------------------------------------------------------------------

    /** A town member placed a post: it counts for the town if it stands on the town's land and under the cap. */
    public static void placed(ServerPlayer p, BlockPos pos) {
        Optional<Town> t = RivalCities.townOf(p.server, p.getUUID());
        String no = null;
        if (t.isEmpty()) no = "Guard posts belong to a town. Found or join one first.";
        else if (!postLand(p.server, t.get(), Claims.ownerAt(p.server, p.level().dimension(), pos)))
            no = "A guard post must stand on your town's land, or in a city it holds by force.";
        else if (Data.get(p.server).of(t.get().id()).size() >= cap(p.server, t.get()))
            no = "Your town has " + cap(p.server, t.get()) + " guard posts, its most. Each Barracks gives " + TownEffects.GUARDS_PER_BARRACKS + ", more once raised.";
        if (no != null) {
            Notify.bar(p, Notify.Tone.DANGER, "civ.guard_posts.this_post_holds_no", no);
            return;
        }
        Data.get(p.server).add(t.get().id(), post(p.level(), pos));
        Notify.news(p, Notify.Tone.HINT, "civ.guard_posts.guard_post_set_hang");
    }

    /** Land a town may post guards on: its own, and an Occupied city it holds (win-routes 4.6). */
    static boolean postLand(MinecraftServer server, Town t, Optional<Claimant> owner) {
        if (owner.isEmpty()) return false;
        if (owner.get().equals(new Claimant(Claimant.SETTLEMENT, t.id()))) return true;
        if (!owner.get().kind().equals(Claimant.CITY)) return false;
        return dev.primordia.neoforge.civ.rival.RivalCityData.get(server).existing(owner.get().id(), t.id())
                .flatMap(dev.primordia.core.civ.rival.CityStanding::held)
                .map(h -> h.kind() == dev.primordia.core.civ.rival.HeldKind.OCCUPIED).orElse(false);
    }

    /** How many of a town's posts on {@code land} have a guard: posts are manned in order, one guard each. */
    public static int manned(MinecraftServer server, Town t, Claimant land) {
        int guards = TribeSavedData.get(server).get(t.id()).map(tr -> (int) tr.members().stream().filter(m -> m.role().equals(Roles.GUARD)).count()).orElse(0);
        List<Post> posts = Data.get(server).of(t.id());
        int n = 0;
        for (int i = 0; i < Math.min(guards, posts.size()); i++) {
            Post p = posts.get(i);
            var dim = net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.DIMENSION, ResourceLocation.parse(p.dim()));
            if (Claims.ownerAt(server, dim, p.pos()).filter(land::equals).isPresent()) n++;
        }
        return n;
    }

    static void removed(MinecraftServer server, Level level, BlockPos pos) {
        Data.get(server).remove(post(level, pos));
    }

    static boolean mayChange(ServerPlayer p, BlockPos pos) {
        return Claims.may(p, p.level().dimension(), pos, dev.primordia.core.claim.ClaimAction.USE);
    }

    static void changed(ServerPlayer p, BlockPos pos, GuardPostBlock.Hung hung) {
        p.serverLevel().playSound(null, pos, PrimordiaSounds.GUARD_POST.get(), SoundSource.BLOCKS, 1, 1);
        describe(p, pos);
    }

    static void describe(ServerPlayer p, BlockPos pos) {
        Optional<UUID> town = Data.get(p.server).townAt(post(p.level(), pos));
        if (town.isEmpty()) {
            Notify.bar(p, Notify.Tone.NOTE, "civ.guard_posts.this_post_holds_no_2");
            return;
        }
        var engine = p.serverLevel().getBlockState(pos).getOptionalValue(GuardPostBlock.HUNG).flatMap(GuardPostBlock.Hung::engine);
        if (engine.isPresent()) {
            boolean works = TownEngines.placed(engine.get(), high(p.serverLevel(), pos, town.get()));
            Notify.bar(p, works ? Notify.Tone.HINT : Notify.Tone.NOTE, works ? "civ.guard_posts.engine" : "civ.guard_posts.engine_needs_height",
                    net.minecraft.network.chat.Component.translatable("primordia.engine." + engine.get().id), HIGH);
            return;
        }
        GuardRules.Kit kit = kitAt(p.serverLevel(), pos, town.get());
        Notify.bar(p, Notify.Tone.HINT, "civ.guard_posts.post", kit.displayName, (high(p.serverLevel(), pos, town.get()) ? " (high)" : ""));
    }

    static boolean high(ServerLevel level, BlockPos pos, UUID town) {
        return TownSavedData.get(level.getServer()).get(town).map(t -> pos.getY() >= t.hall().y() + HIGH).orElse(false);
    }

    public static GuardRules.Kit kitAt(ServerLevel level, BlockPos pos, UUID town) {
        var state = level.getBlockState(pos);
        GuardPostBlock.Hung hung = state.is(GUARD_POST.get()) ? state.getValue(GuardPostBlock.HUNG) : GuardPostBlock.Hung.NONE;
        // An engine's crew stays with it, on the wall or behind it.
        if (hung.engine().isPresent()) return GuardRules.Kit.WATCHER;
        return GuardRules.kit(hung.token(), high(level, pos, town));
    }

    // ---- manning the posts ------------------------------------------------------------------------------------------

    /** The town guard post a creature holds, if its job post is one. */
    public static Optional<UUID> townOfPost(CreatureEntity c) {
        if (c.work.job() != Job.GUARD || c.work.post().isEmpty() || c.getServer() == null) return Optional.empty();
        return Data.get(c.getServer()).townAt(post(c.level(), c.work.post().get()));
    }

    /** A town guard on its post goes down instead of dying, the first time each night (it gets up once). */
    public static boolean goesDown(CreatureEntity c) {
        return !recovered.get().contains(c.getUUID()) && townOfPost(c).isPresent();
    }

    public static boolean alarmed(MinecraftServer server, UUID town) {
        if (alarm.get().getOrDefault(town, 0L) > server.overworld().getGameTime()) return true;
        return RivalRaids.raidOn(town).map(RivalRaids.Raid::spawned).orElse(false) || TownRaids.raidOn(town).isPresent();
    }

    public static void soundAlarm(MinecraftServer server, UUID town) {
        alarm.get().put(town, server.overworld().getGameTime() + ALARM_TICKS);
    }

    static void tick(MinecraftServer server) {
        Data data = Data.get(server);
        long now = server.overworld().getGameTime();
        for (Town t : TownSavedData.get(server).all()) {
            List<Post> posts = data.of(t.id());
            Optional<Tribe> tribe = TribeSavedData.get(server).get(t.id());
            Optional<ServerLevel> lvl = Optional.ofNullable(server.getLevel(net.minecraft.resources.ResourceKey.create(
                    net.minecraft.core.registries.Registries.DIMENSION, ResourceLocation.parse(t.hall().dim()))));
            if (tribe.isEmpty() || lvl.isEmpty()) continue;
            man(lvl.get(), t, tribe.get(), posts);
        }
        // Downed guards get up once, at their post's barracks (here: their post), 40 s after going down.
        for (var it = gettingUp.get().entrySet().iterator(); it.hasNext(); ) {
            var e = it.next();
            if (now < e.getValue()) continue;
            it.remove();
            for (ServerLevel l : server.getAllLevels())
                if (l.getEntity(e.getKey()) instanceof CreatureEntity c && c.isDowned()) {
                    c.getUp((float) GuardRules.RECOVER_HEALTH);
                    c.work.post().ifPresent(p -> c.teleportTo(p.getX() + 0.5, p.getY() + 1, p.getZ() + 0.5));
                }
        }
    }

    /**
     * Puts the tribe's guards on the town's posts, in order: each post its own guard, the rest at the Totem. Sets each
     * posted guard's kit and watches for downed guards.
     */
    static void man(ServerLevel level, Town t, Tribe tribe, List<Post> posts) {
        List<CreatureEntity> guards = new ArrayList<>();
        for (TribeMember m : tribe.members())
            if (m.role().equals(Roles.GUARD) && level.getEntity(m.id()) instanceof CreatureEntity c && c.isAlive()) guards.add(c);
        String dim = level.dimension().location().toString();
        List<Post> here = new ArrayList<>();
        for (Post p : posts) if (p.dim().equals(dim) && level.isLoaded(p.pos()) && level.getBlockState(p.pos()).is(GUARD_POST.get())) here.add(p);
        BlockPos totem = new BlockPos(tribe.totem().x(), tribe.totem().y(), tribe.totem().z());
        for (int i = 0; i < guards.size(); i++) {
            CreatureEntity c = guards.get(i);
            BlockPos want = i < here.size() ? here.get(i).pos() : totem;
            if (c.work.post().filter(want::equals).isEmpty()) c.work.set(c, Job.GUARD, want);
            kit(c, i < here.size() ? kitAt(level, want, t.id()) : null);
            if (dev.primordia.neoforge.vanilla.GuardGearing.geared(c)) dev.primordia.neoforge.vanilla.GuardGearing.refresh(c); // its gear counts by our numbers
            if (c.isDowned() && !gettingUp.get().containsKey(c.getUUID()) && !recovered.get().contains(c.getUUID())) {
                recovered.get().add(c.getUUID());
                gettingUp.get().put(c.getUUID(), level.getServer().overworld().getGameTime() + GuardRules.RECOVER_TICKS);
            }
            if (gettingUp.get().containsKey(c.getUUID())) c.holdDown(PERIOD * 2);
            if (i < here.size()) TownEngines.work(level, t, here.get(i), c);
        }
    }

    // ---- kits -------------------------------------------------------------------------------------------------------

    static final ResourceLocation KIT_HEALTH = ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "guard_kit_health"),
            KIT_DAMAGE = ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "guard_kit_damage"),
            KIT_SPEED = ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "guard_kit_speed");

    static final dev.primordia.neoforge.util.ServerScoped<Map<UUID, GuardRules.Kit>> kits = dev.primordia.neoforge.util.ServerScoped.of(() -> new HashMap<>()); // memory-only: a cache of each guard's kit, read again from its post

    /** The kit a creature fights with now, if it holds a town post. */
    public static Optional<GuardRules.Kit> kitOf(CreatureEntity c) {
        return Optional.ofNullable(kits.get().get(c.getUUID()));
    }

    /** Sets a guard's kit: the species' own stats, scaled (5.1). Null clears it. */
    static void kit(CreatureEntity c, GuardRules.Kit kit) {
        if (kits.get().get(c.getUUID()) == kit) return;
        if (kit == null) kits.get().remove(c.getUUID()); else kits.get().put(c.getUUID(), kit);
        scale(c.getAttribute(Attributes.MAX_HEALTH), KIT_HEALTH, kit == null ? 1 : kit.health);
        scale(c.getAttribute(Attributes.ATTACK_DAMAGE), KIT_DAMAGE, kit == null ? 1 : kit.damage);
        scale(c.getAttribute(Attributes.MOVEMENT_SPEED), KIT_SPEED, kit == null ? 1 : kit.speed);
        if (c.getHealth() > c.getMaxHealth()) c.setHealth(c.getMaxHealth());
    }

    static void scale(AttributeInstance a, ResourceLocation id, double factor) {
        if (a == null) return;
        a.removeModifier(id);
        if (factor != 1) a.addPermanentModifier(new AttributeModifier(id, factor - 1, AttributeModifier.Operation.ADD_MULTIPLIED_BASE));
    }

    /** The leash now: 12 at peace, 24 on alarm; a Warden holds its doorway (2). */
    public static double leash(CreatureEntity c) {
        Optional<Integer> ordered = WhistleOrders.leash(c);
        if (ordered.isPresent()) return ordered.get();
        Optional<UUID> town = townOfPost(c);
        if (town.isEmpty()) return dev.primordia.core.work.JobRules.GUARD_RADIUS;
        if (kitOf(c).orElse(null) == GuardRules.Kit.WARDEN) return 3;
        return GuardRules.leash(alarmed(c.getServer(), town.get()));
    }

    // ---- the bell -------------------------------------------------------------------------------------------------

    /** Ringing a bell on your own town's land sounds the alarm for 3 minutes. */
    static void bell(PlayerInteractEvent.RightClickBlock e) {
        if (!(e.getEntity() instanceof ServerPlayer p) || !(p.level().getBlockState(e.getPos()).getBlock() instanceof BellBlock)) return;
        Optional<Town> t = RivalCities.townOf(p.server, p.getUUID());
        if (t.isEmpty()) return;
        if (!Claims.ownerAt(p.server, p.level().dimension(), e.getPos()).filter(new Claimant(Claimant.SETTLEMENT, t.get().id())::equals).isPresent()) return;
        boolean was = alarmed(p.server, t.get().id());
        soundAlarm(p.server, t.get().id());
        if (!was) for (UUID m : RivalCities.members(p.server, t.get())) {
            ServerPlayer o = p.server.getPlayerList().getPlayer(m);
            if (o != null) Notify.alert(o, "civ.guard_posts.alarm_rings_in_every", t.get().name(), GuardRules.ALARM_LEASH);
        }
    }

    /** A Warden's blow knocks the attacker back out of its doorway (5.1). */
    static void wardenHit(LivingDamageEvent.Post e) {
        if (!(e.getSource().getEntity() instanceof CreatureEntity c) || kitOf(c).orElse(null) != GuardRules.Kit.WARDEN) return;
        LivingEntity target = e.getEntity();
        target.knockback(1.0, c.getX() - target.getX(), c.getZ() - target.getZ());
    }

    // ---- what a guard fights ------------------------------------------------------------------------------------------

    /** Whether a guard may fight this: raiders, hostile mobs (not creepers), never a protected player. */
    static boolean foe(CreatureEntity c, LivingEntity e) {
        if (!e.isAlive() || e == c) return false;
        if (RivalRaids.isRaider(e) || TownRaids.isRaider(e) || dev.primordia.neoforge.civ.rival.Robbery.isRobber(e)) return true;
        return e instanceof Enemy && !(e instanceof Creeper);
    }

    /**
     * Picks a target for a posted guard by the rules: objective workers, then crews, then the nearest, at most 3
     * guards on one foe (5.2). Today's foes are raiders and hostile mobs, all "fighting".
     */
    public static Optional<LivingEntity> pick(CreatureEntity c) {
        Optional<BlockPos> anchor = WhistleOrders.anchor(c);
        if (anchor.isEmpty()) return Optional.empty();
        BlockPos post = anchor.get();
        double leash = leash(c);
        AABB box = new AABB(post).inflate(leash);
        List<LivingEntity> near = c.level().getEntitiesOfClass(LivingEntity.class, box, e -> foe(c, e));
        if (near.isEmpty()) return Optional.empty();
        Map<UUID, Integer> taken = new HashMap<>();
        for (CreatureEntity other : c.level().getEntitiesOfClass(CreatureEntity.class, box.inflate(8), o -> o != c && kits.get().containsKey(o.getUUID())))
            if (other.getTarget() != null) taken.merge(other.getTarget().getUUID(), 1, Integer::sum);
        Map<UUID, LivingEntity> byId = new HashMap<>();
        List<GuardRules.Foe> foes = new ArrayList<>();
        for (LivingEntity e : near) {
            byId.put(e.getUUID(), e);
            foes.add(new GuardRules.Foe(e.getUUID(), GuardRules.Doing.FIGHTING, e.distanceTo(c), false));
        }
        return GuardRules.pick(foes, taken).map(f -> byId.get(f.id()));
    }

    /** The guard has fallen to 30%: it falls back to the Hall for the rest of the night. */
    static boolean fallingBack(CreatureEntity c) {
        if (fellBack.get().contains(c.getUUID())) return true;
        if (GuardRules.fallsBack(c.getHealth(), c.getMaxHealth())) { fellBack.get().add(c.getUUID()); return true; }
        return false;
    }

    static Optional<BlockPos> hallOf(CreatureEntity c) {
        return townOfPost(c).flatMap(id -> TownSavedData.get(c.getServer()).get(id)).map(t -> new BlockPos(t.hall().x(), t.hall().y(), t.hall().z()));
    }

    /**
     * The kit's behaviour, above plain melee: a Watcher shoots from its post and never leaves it; a Warden holds its
     * doorway and strikes what comes close; a guard at 30% falls back to the Hall. Brawlers use the normal chase.
     */
    public static final class KitGoal extends net.minecraft.world.entity.ai.goal.Goal {
        private final CreatureEntity c;
        private int cooldown;

        public KitGoal(CreatureEntity c) {
            this.c = c;
            setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
        }

        @Override
        public boolean canUse() {
            if (c.isDowned() || !c.isAlive() || townOfPost(c).isEmpty()) return false;
            GuardRules.Kit kit = kitOf(c).orElse(null);
            if (kit == null) return false;
            if (fallingBack(c)) return true;
            if (kit == GuardRules.Kit.BRAWLER) return false;
            if (c.getTarget() == null || !foe(c, c.getTarget())) pick(c).ifPresent(c::setTarget);
            return c.getTarget() != null;
        }

        @Override
        public boolean canContinueToUse() {
            return canUse();
        }

        @Override
        public boolean requiresUpdateEveryTick() {
            return true;
        }

        @Override
        public void tick() {
            if (cooldown > 0) cooldown--;
            if (fallingBack(c)) {
                c.setTarget(null);
                hallOf(c).ifPresent(h -> {
                    if (c.position().distanceTo(Vec3.atCenterOf(h)) > 4 && (c.getNavigation().isDone() || dev.primordia.neoforge.util.Ticks.every(c, 20)))
                        c.getNavigation().moveTo(h.getX() + 0.5, h.getY(), h.getZ() + 0.5, 1.1);
                });
                return;
            }
            LivingEntity t = c.getTarget();
            BlockPos post = WhistleOrders.anchor(c).orElse(c.blockPosition());
            if (t == null) return;
            c.getLookControl().setLookAt(t, 30, 30);
            GuardRules.Kit kit = kitOf(c).orElse(GuardRules.Kit.BRAWLER);
            if (c.position().distanceTo(Vec3.atBottomCenterOf(post.above())) > 1.5 && (c.getNavigation().isDone() || dev.primordia.neoforge.util.Ticks.every(c, 20)))
                c.getNavigation().moveTo(post.getX() + 0.5, post.getY() + 1, post.getZ() + 0.5, 1.0);
            if (kit == GuardRules.Kit.WATCHER) {
                if (cooldown == 0 && !TownEngines.busy(c) && c.distanceTo(t) <= GuardRules.WATCHER_RANGE && c.hasLineOfSight(t)) {
                    shoot(c, t);
                    cooldown = 30;
                }
            } else if (kit == GuardRules.Kit.WARDEN) {
                if (cooldown == 0 && c.distanceTo(t) <= 2.5) {
                    c.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
                    c.doHurtTarget(t);
                    cooldown = 20;
                }
            }
            if (c.distanceTo(t) > leash(c) + 4) c.setTarget(null);
        }
    }

    /** A Watcher's shot: an arrow, weak up close (5.1). */
    public static void shoot(CreatureEntity c, LivingEntity t) {
        Arrow a = new Arrow(c.level(), c, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.ARROW), null);
        double dx = t.getX() - c.getX(), dz = t.getZ() - c.getZ(), dy = t.getY(0.33) - a.getY();
        double d = Math.sqrt(dx * dx + dz * dz);
        a.shoot(dx, dy + d * 0.2, dz, 1.6f, 4f);
        a.setBaseDamage(c.distanceTo(t) < 4 ? 1.0 : 2.5);
        a.pickup = net.minecraft.world.entity.projectile.AbstractArrow.Pickup.DISALLOWED;
        c.level().addFreshEntity(a);
        c.level().playSound(null, c.blockPosition(), PrimordiaSounds.GUARD_SHOOT.get(), SoundSource.HOSTILE, 1, 1);
    }

    /** For tests: whether a guard has used its one recovery, and is waiting to get up. */
    public static boolean waitingToGetUp(UUID guard) {
        return gettingUp.get().containsKey(guard);
    }

    /** For tests: skip the wait. */
    public static void getUpNow(UUID guard) {
        if (gettingUp.get().containsKey(guard)) gettingUp.get().put(guard, 0L);
    }

    public static void forTestsMan(ServerLevel level, Town t) {
        TribeSavedData.get(level.getServer()).get(t.id()).ifPresent(tr -> man(level, t, tr, Data.get(level.getServer()).of(t.id())));
    }

    public static void forTestsTick(MinecraftServer server) {
        tick(server);
    }
}
