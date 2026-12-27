package dev.primordia.neoforge.civ.war;

import dev.primordia.neoforge.util.Notify;

import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.TownEffects;
import dev.primordia.core.civ.war.GuardRules;
import dev.primordia.core.civ.war.Troop;
import dev.primordia.core.companion.Shot;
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
 * post takes one of the tribe's guards, who fights there with its own body. Ringing a bell on the town's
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
        SquadMoves.register();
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
        int guards = Garrisons.guards(server, t.id());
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
        Notify.bar(p, Notify.Tone.HINT, high(p.serverLevel(), pos, town.get()) ? "civ.guard_posts.post_high" : "civ.guard_posts.post");
    }

    static boolean high(ServerLevel level, BlockPos pos, UUID town) {
        return TownSavedData.get(level.getServer()).get(town).map(t -> pos.getY() >= t.hall().y() + HIGH).orElse(false);
    }

    /** Whether an engine stands on the post: its crew stays with it, on the wall or behind it. */
    static boolean engineAt(ServerLevel level, BlockPos pos) {
        return level.getBlockState(pos).getOptionalValue(GuardPostBlock.HUNG).flatMap(GuardPostBlock.Hung::engine).isPresent();
    }

    /** How near someone of the town has to be to get a weapon back, blocks. */
    private static final double HANDS_BACK = 8;

    /**
     * Shields and bows hung on a post, and swords in a guard's hand, are from before guards fought with their parts alone
     * (Sky, 26 Dec 2026). Each waits where it is until someone of the town comes near, and goes to them.
     */
    private static void handBack(ServerLevel level, Town t, Tribe tribe, List<Post> here) {
        List<ServerPlayer> people = new ArrayList<>();
        for (UUID id : RivalCities.members(level.getServer(), t)) {
            ServerPlayer p = level.getServer().getPlayerList().getPlayer(id);
            if (p != null && p.serverLevel() == level && p.isAlive() && !p.isSpectator()) people.add(p);
        }
        if (people.isEmpty()) return;
        for (Post at : here) {
            var state = level.getBlockState(at.pos());
            GuardPostBlock.Hung hung = state.getValue(GuardPostBlock.HUNG);
            if (!hung.weapon()) continue;
            near(people, Vec3.atCenterOf(at.pos())).ifPresent(p -> {
                level.setBlockAndUpdate(at.pos(), state.setValue(GuardPostBlock.HUNG, GuardPostBlock.Hung.NONE));
                handBack(p, hung.item());
            });
        }
        for (TribeMember m : tribe.members())
            if (level.getEntity(m.id()) instanceof CreatureEntity c && c.isAlive() && c.getMainHandItem().getItem() instanceof net.minecraft.world.item.SwordItem)
                near(people, c.position()).ifPresent(p -> handBack(p, dev.primordia.neoforge.vanilla.GuardGearing.laysDown(c)));
    }

    private static Optional<ServerPlayer> near(List<ServerPlayer> people, Vec3 at) {
        return people.stream().filter(p -> p.position().distanceTo(at) <= HANDS_BACK).min(java.util.Comparator.comparingDouble(p -> p.position().distanceToSqr(at)));
    }

    private static void handBack(ServerPlayer p, net.minecraft.world.item.ItemStack weapon) {
        Component name = weapon.getHoverName();
        if (!p.getInventory().add(weapon)) p.drop(weapon, false);
        Notify.news(p, Notify.Tone.HINT, "civ.guard_posts.handed_back", name);
    }

    // ---- manning the posts ------------------------------------------------------------------------------------------

    /** The town guard post a creature holds, if its job post is one. */
    public static Optional<UUID> townOfPost(CreatureEntity c) {
        if (c.work.job() != Job.GUARD || c.work.post().isEmpty() || c.getServer() == null) return Optional.empty();
        return Data.get(c.getServer()).townAt(post(c.level(), c.work.post().get()));
    }

    /** The town a creature fights for: that of its post, or of its garrison or the militia while it stands guard without one. */
    public static Optional<UUID> townOf(CreatureEntity c) {
        if (c.work.job() != Job.GUARD || c.getServer() == null) return Optional.empty();
        Optional<UUID> post = townOfPost(c);
        if (post.isPresent()) return post;
        return c.groupOwner().filter(o -> o.kind() == dev.primordia.core.ownership.Owner.Kind.SETTLEMENT).map(dev.primordia.core.ownership.Owner::id)
                .filter(town -> Garrisons.militia(town, c.getUUID()) || Muster.stack(town, c.getUUID()).isPresent());
    }

    /**
     * A town's guard goes down instead of dying: one of the garrison, its leader and the militia always, any other on its post the
     * first time each night (it gets up once).
     */
    public static boolean goesDown(CreatureEntity c) {
        Optional<UUID> town = townOf(c);
        return town.isPresent() && (!recovered.get().contains(c.getUUID()) || Garrisons.spared(c.getServer(), town.get(), c.getUUID()));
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
            Garrisons.tick(lvl.get(), t, tribe.get());
            man(lvl.get(), t, TribeSavedData.get(server).get(t.id()).orElse(tribe.get()), posts);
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
     * Puts the town's guards on its posts, the garrison before the rest, those who shoot first on the high ones. Whoever of the
     * garrison is left over stands before the Barracks, and any other guard by the Totem; while the alarm lasts all of them stand before the Hall, as the militia does. Sets each one's kit, and
     * watches for those who went down.
     */
    static void man(ServerLevel level, Town t, Tribe tribe, List<Post> posts) {
        MinecraftServer server = level.getServer();
        List<CreatureEntity> guards = new ArrayList<>(), alone = new ArrayList<>(), militia = new ArrayList<>();
        for (TribeMember m : tribe.members()) {
            boolean armed = Garrisons.militia(t.id(), m.id());
            if (!armed && !m.role().equals(Roles.GUARD) || !(level.getEntity(m.id()) instanceof CreatureEntity c) || !c.isAlive()) continue;
            (armed ? militia : alone).add(c);
        }
        Map<CreatureEntity, dev.primordia.core.civ.war.Squad> troops = Muster.standing(t.id());
        troops.keySet().stream().filter(c -> !Muster.fallen(t.id(), c.getUUID())).forEach(guards::add);
        guards.addAll(alone);
        String dim = level.dimension().location().toString();
        List<Post> here = new ArrayList<>();
        for (Post p : posts) if (p.dim().equals(dim) && level.isLoaded(p.pos()) && level.getBlockState(p.pos()).is(GUARD_POST.get())) here.add(p);
        boolean alarm = alarmed(server, t.id());
        BlockPos rest = alarm ? TownRaids.hall(t) : new BlockPos(tribe.totem().x(), tribe.totem().y(), tribe.totem().z());
        handBack(level, t, tribe, here);
        String land = Garrisons.land(server, t);
        List<Integer> where = GuardRules.places(here.stream().map(p -> high(level, p.pos(), t.id()) && !engineAt(level, p.pos())).toList(),
                guards.stream().map(c -> Optional.ofNullable(troops.get(c)).flatMap(dev.primordia.core.civ.war.Squad::troop).or(() -> plain(c, land))
                        .map(x -> x.role().kit() == GuardRules.Kit.WATCHER).orElse(false)).toList());
        int colour = Garrisons.colour(server, t);
        for (int i = 0; i < guards.size(); i++) {
            CreatureEntity c = guards.get(i);
            Post at = where.get(i) < 0 ? null : here.get(where.get(i));
            post(c, at != null ? at.pos() : troops.containsKey(c) && !alarm ? Muster.rest(server, t, i) : rest);
            Optional<dev.primordia.core.civ.war.Squad> squad = Optional.ofNullable(troops.get(c));
            // At an engine it serves the engine; anywhere else it fights as what it is, wherever its post.
            boolean engine = at != null && engineAt(level, at.pos());
            Optional<Troop> troop = squad.isPresent() ? squad.get().troop() : plain(c, land);
            if (engine || troop.isEmpty()) kit(c, engine ? GuardRules.Kit.WATCHER : GuardRules.Kit.BRAWLER, squad.map(s -> s.rank().body()).orElse(1.0));
            else kit(c, troop.get(), squad.isPresent() ? 1 : 1 / dev.primordia.core.civ.war.Squad.Rank.LEVY.body());
            tend(server, t, c, squad.map(dev.primordia.core.civ.war.Squad::id).orElse(null));
            if (at != null) TownEngines.work(level, t, at, c);
        }
        for (CreatureEntity c : militia) {
            post(c, rest);
            kit(c, GuardRules.Kit.BRAWLER, Math.sqrt(dev.primordia.core.civ.war.SquadRules.militiaStrength(1)));
            if (c.isDowned()) c.holdDown(PERIOD * 2); // it gets up when the alarm ends
        }
    }

    /** What a guard in no squad fights as: a foot soldier of its body's line, as strong as a Guard. */
    private static Optional<Troop> plain(CreatureEntity c, String land) {
        return c.genome().flatMap(g -> Garrisons.fit(g, land).first());
    }

    private static void post(CreatureEntity c, BlockPos want) {
        if (c.work.job() != Job.GUARD || c.work.post().filter(want::equals).isEmpty()) c.work.set(c, Job.GUARD, want);
    }

    /** Keeps a guard's gear counting by our numbers, and one that went down there until it gets up, once a night; one of the garrison is out of the fight the next time. */
    private static void tend(MinecraftServer server, Town t, CreatureEntity c, @org.jetbrains.annotations.Nullable UUID stack) {
        if (dev.primordia.neoforge.vanilla.GuardGearing.geared(c)) dev.primordia.neoforge.vanilla.GuardGearing.refresh(c);
        if (c.isDowned() && !gettingUp.get().containsKey(c.getUUID())) {
            if (recovered.get().add(c.getUUID())) gettingUp.get().put(c.getUUID(), server.overworld().getGameTime() + GuardRules.RECOVER_TICKS);
            else if (stack != null) Muster.fell(t.id(), c.getUUID(), stack);
        }
        if (gettingUp.get().containsKey(c.getUUID()) || c.isDowned() && (Muster.fallen(t.id(), c.getUUID()) || Garrisons.leads(server, t.id(), c.getUUID()) && alarmed(server, t.id()))) c.holdDown(PERIOD * 2);
    }

    /** It lays down its arms: a citizen again. */
    static void disarm(CreatureEntity c) {
        kit(c, (GuardRules.Kit) null, 1);
        gettingUp.get().remove(c.getUUID());
        if (c.work.job() == Job.GUARD) c.work.set(c, Job.NONE, c.blockPosition());
    }

    // ---- kits -------------------------------------------------------------------------------------------------------

    static final ResourceLocation KIT_HEALTH = ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "guard_kit_health"),
            KIT_DAMAGE = ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "guard_kit_damage"),
            KIT_SPEED = ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "guard_kit_speed");

    /** How a guard fights: its kit, its troop if it is one, and what its health, damage and speed are multiplied by. */
    private record Fit(GuardRules.Kit kit, Troop troop, double health, double damage, double speed) {}

    private static final dev.primordia.neoforge.util.ServerScoped<Map<UUID, Fit>> kits = dev.primordia.neoforge.util.ServerScoped.of(() -> new HashMap<>()); // memory-only: a cache of each guard's kit, read again from its post

    /** The kit a creature fights with now, if it holds a town post. */
    public static Optional<GuardRules.Kit> kitOf(CreatureEntity c) {
        return Optional.ofNullable(kits.get().get(c.getUUID())).map(Fit::kit);
    }

    public static Optional<Troop> forTestsTroop(CreatureEntity c) {
        return troopOf(c);
    }

    /** The troop a guard fights as now. */
    static Optional<Troop> troopOf(net.minecraft.world.entity.Entity c) {
        return Optional.ofNullable(kits.get().get(c.getUUID())).map(Fit::troop);
    }

    /** Sets a rival city guard's kit. */
    static void kit(CreatureEntity c, GuardRules.Kit kit) {
        kit(c, kit, 1);
    }

    /** It guards no longer, or has gone. */
    static void forgetKit(UUID guard) {
        kits.get().remove(guard);
    }

    /** The same for a city's guard who is a troop: as much better at its post as its tier makes it. */
    static void kit(CreatureEntity c, GuardRules.Kit kit, Troop troop) {
        double worth = Math.sqrt(troop.health() * troop.damage());
        kit(c, new Fit(kit, troop, worth * kit.health, worth * kit.damage, kit.speed));
    }

    /** Sets a guard's kit: the species' own stats, scaled (5.1), and by its rank. A null kit is the species' own body. */
    static void kit(CreatureEntity c, GuardRules.Kit kit, double body) {
        kit(c, kit == null && body == 1 ? null : new Fit(kit, null, body * (kit == null ? 1 : kit.health), body * (kit == null ? 1 : kit.damage), kit == null ? 1 : kit.speed));
    }

    /** Makes a guard fight as a troop, its health and damage {@code body} times that. */
    static void kit(CreatureEntity c, Troop troop, double body) {
        kit(c, new Fit(troop.role().kit(), troop, body * troop.health(), body * troop.damage(), troop.role().speed()));
    }

    private static void kit(CreatureEntity c, Fit fit) {
        boolean had = kits.get().containsKey(c.getUUID()) || c.getAttribute(Attributes.MAX_HEALTH) != null && c.getAttribute(Attributes.MAX_HEALTH).hasModifier(KIT_HEALTH);
        if (fit == null ? !had : fit.equals(kits.get().get(c.getUUID()))) return;
        if (fit == null) kits.get().remove(c.getUUID()); else kits.get().put(c.getUUID(), fit);
        scale(c.getAttribute(Attributes.MAX_HEALTH), KIT_HEALTH, fit == null ? 1 : fit.health);
        scale(c.getAttribute(Attributes.ATTACK_DAMAGE), KIT_DAMAGE, fit == null ? 1 : fit.damage);
        scale(c.getAttribute(Attributes.MOVEMENT_SPEED), KIT_SPEED, fit == null ? 1 : fit.speed);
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
        Optional<UUID> town = townOf(c);
        if (town.isEmpty()) return dev.primordia.core.work.JobRules.GUARD_RADIUS;
        if (kitOf(c).orElse(null) == GuardRules.Kit.WARDEN && townOfPost(c).isPresent()) return 3;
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
        return townOf(c).flatMap(id -> TownSavedData.get(c.getServer()).get(id)).map(t -> new BlockPos(t.hall().x(), t.hall().y(), t.hall().z()));
    }

    /**
     * The kit's behaviour, above plain melee: a Watcher shoots from its post and never leaves it; a Warden holds its
     * doorway and strikes what comes close, as does an engine's crew that can't shoot; a guard at 30% falls back to the Hall. Brawlers use the normal chase.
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
            if (c.isDowned() || !c.isAlive() || townOf(c).isEmpty()) return false;
            GuardRules.Kit kit = kitOf(c).orElse(null);
            if (kit == null) return false;
            if (fallingBack(c)) return true;
            if (dev.primordia.neoforge.util.Ticks.every(c, 10) && (c.getTarget() == null || !foe(c, c.getTarget()))) pick(c).ifPresent(c::setTarget);
            // A Brawler runs its foe down, and so does a Warden with no doorway to hold.
            if (kit == GuardRules.Kit.BRAWLER || kit == GuardRules.Kit.WARDEN && !holds(c)) return false;
            return c.getTarget() != null;
        }

        /** Whether it has a place of its own to hold: a post, or where an order put it. */
        private static boolean holds(CreatureEntity c) {
            return townOfPost(c).isPresent() || WhistleOrders.of(c).isPresent();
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
            if (t == null) return;
            // A Watcher with no post goes where it can shoot from.
            int range = range(c);
            boolean near = c.distanceTo(t) <= range - 2 && c.hasLineOfSight(t);
            BlockPos post = holds(c) ? WhistleOrders.anchor(c).orElse(c.blockPosition()) : near ? c.blockPosition().below() : t.blockPosition();
            c.getLookControl().setLookAt(t, 30, 30);
            if (c.position().distanceTo(Vec3.atBottomCenterOf(post.above())) > 1.5 && (c.getNavigation().isDone() || dev.primordia.neoforge.util.Ticks.every(c, 20)))
                c.getNavigation().moveTo(post.getX() + 0.5, post.getY() + 1, post.getZ() + 0.5, 1.0);
            if (kitOf(c).orElse(null) == GuardRules.Kit.WATCHER && shoots(c)) {
                if (cooldown == 0 && !TownEngines.busy(c) && c.distanceTo(t) <= range && c.hasLineOfSight(t)) {
                    shoot(c, t);
                    cooldown = 30;
                }
            } else if (cooldown == 0 && c.distanceTo(t) <= 2.5) {
                c.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
                c.doHurtTarget(t);
                cooldown = 20;
            }
            if (c.distanceTo(t) > leash(c) + 4) c.setTarget(null);
        }
    }

    /** Whether a guard has something to shoot with: its troop's parts, or its own. */
    public static boolean shoots(CreatureEntity c) {
        return troopOf(c).filter(x -> x.role().range() > 0).isPresent() || Shot.isRanged(c.abilities());
    }

    /** Blocks a guard shoots: its troop's range, or its own shot's. */
    static int range(CreatureEntity c) {
        return troopOf(c).map(x -> x.role().range()).filter(r -> r > 0)
                .orElseGet(() -> Shot.of(c.abilities()).map(s -> (int) Math.min(s.range, GuardRules.WATCHER_RANGE)).orElse(GuardRules.WATCHER_RANGE));
    }

    /** A shot from its own body, or its troop's parts; nothing if it has neither. */
    static void shoot(CreatureEntity c, LivingEntity t) {
        if (c.looseShot(t)) return;
        // One whose species has no shot of its own fires what its troop's parts do, weak up close (5.1).
        troopOf(c).filter(x -> x.role().range() > 0).ifPresent(x -> dev.primordia.neoforge.form.SpitGlob.launchAt(c, t,
                x.role().has(Troop.Trait.THROWER) ? Shot.QUILLS : Shot.SPIT, c.getAttributeValue(Attributes.ATTACK_DAMAGE) * (c.distanceTo(t) < 4 ? 0.4 : 1)));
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
        TribeSavedData.get(level.getServer()).get(t.id()).ifPresent(tr -> Garrisons.tick(level, t, tr));
        TribeSavedData.get(level.getServer()).get(t.id()).ifPresent(tr -> man(level, t, tr, Data.get(level.getServer()).of(t.id())));
    }

    public static void forTestsQuiet(UUID town) {
        alarm.get().remove(town);
    }

    public static void forTestsTick(MinecraftServer server) {
        tick(server);
    }
}
