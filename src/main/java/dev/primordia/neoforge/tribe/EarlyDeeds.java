package dev.primordia.neoforge.tribe;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.PartPlacement;
import dev.primordia.core.part.PartTiers;
import dev.primordia.core.stage.Stage;
import dev.primordia.core.tribe.CreatureDeeds;
import dev.primordia.core.tribe.RivalTribe;
import dev.primordia.core.tribe.Tribe;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.data.Evolution;
import dev.primordia.neoforge.data.PartDataLoader;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.form.Forms;
import dev.primordia.neoforge.progress.Samples;
import dev.primordia.neoforge.save.SaveFormats;
import dev.primordia.neoforge.save.WorldCodecs;
import dev.primordia.neoforge.save.WorldStore;
import dev.primordia.neoforge.species.SpeciesRegistry;
import dev.primordia.neoforge.stage.Stages;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Containers;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.block.entity.BaseContainerBlockEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.UnaryOperator;

/**
 * A player at the Creature stage among the free tribes (docs/early-peoples.md): taking food from a camp's stores unseen,
 * winning its members over one a day until they are friends, eating at their fire, and laying a crate there. What each
 * player did to each people is kept here, for {@link EarlyPeoples#adopt} and a town's first meeting with a city.
 */
public final class EarlyDeeds {
    private EarlyDeeds() {}

    /** @param with the tribe or the civilization */
    record Key(UUID player, UUID with) {}

    /**
     * @param camps  what each player did to each free tribe
     * @param carts  what each player did to each civilization's carts
     * @param bare   the day each camp's stores were last taken from
     * @param robbed the day a cart of each civilization last paid
     * @param peace  the first day each tribe may raid its old friend again
     * @param hunted the day wild hunters last came for each tribe's camp or civilization's cart
     */
    record Deeds(Map<Key, CreatureDeeds.Camp> camps, Map<Key, CreatureDeeds.Carts> carts, Map<UUID, Long> bare, Map<UUID, Long> robbed, Map<UUID, Long> peace, Map<UUID, Long> hunted) {
        static final Deeds NONE = new Deeds(Map.of(), Map.of(), Map.of(), Map.of(), Map.of(), Map.of());

        Deeds withCamps(Map<Key, CreatureDeeds.Camp> m) { return new Deeds(m, carts, bare, robbed, peace, hunted); }

        Deeds withCarts(Map<Key, CreatureDeeds.Carts> m) { return new Deeds(camps, m, bare, robbed, peace, hunted); }

        Deeds withBare(Map<UUID, Long> m) { return new Deeds(camps, carts, m, robbed, peace, hunted); }

        Deeds withRobbed(Map<UUID, Long> m) { return new Deeds(camps, carts, bare, m, peace, hunted); }

        Deeds withPeace(Map<UUID, Long> m) { return new Deeds(camps, carts, bare, robbed, m, hunted); }

        Deeds withHunted(Map<UUID, Long> m) { return new Deeds(camps, carts, bare, robbed, peace, m); }
    }

    /** World data {@code primordia_creature_deeds}. */
    public static final class Data extends WorldStore<Deeds> {
        public static final String NAME = "primordia_creature_deeds";

        private record CampRow(Key key, CreatureDeeds.Camp camp) {}

        private record CartRow(Key key, CreatureDeeds.Carts carts) {}

        private static final com.mojang.serialization.MapCodec<Key> KEY = RecordCodecBuilder.mapCodec(i -> i.group(
                WorldCodecs.UUID.fieldOf("Player").forGetter(Key::player),
                WorldCodecs.UUID.fieldOf("With").forGetter(Key::with)
        ).apply(i, Key::new));
        private static final Codec<CampRow> CAMP = RecordCodecBuilder.create(i -> i.group(
                KEY.forGetter(CampRow::key),
                WorldCodecs.field(Codec.INT, "Friends", 0).forGetter(r -> r.camp().friends()),
                WorldCodecs.field(Codec.LONG, "FriendDay", -1L).forGetter(r -> r.camp().friendDay()),
                WorldCodecs.field(Codec.LONG, "AteDay", -1L).forGetter(r -> r.camp().ateDay()),
                WorldCodecs.flag("Thief").forGetter(r -> r.camp().thief()),
                WorldCodecs.flag("Helped").forGetter(r -> r.camp().helped()),
                WorldCodecs.flag("Crate").forGetter(r -> r.camp().crate())
        ).apply(i, (k, f, fd, ad, t, h, c) -> new CampRow(k, new CreatureDeeds.Camp(f, fd, ad, t, h, c))));
        private static final Codec<CartRow> CART = RecordCodecBuilder.create(i -> i.group(
                KEY.forGetter(CartRow::key),
                WorldCodecs.field(Codec.INT, "Standing", 0).forGetter(r -> r.carts().standing()),
                WorldCodecs.flag("Sampled").forGetter(r -> r.carts().sampled())
        ).apply(i, (k, s, f) -> new CartRow(k, new CreatureDeeds.Carts(s, f))));
        private static final Codec<Map<UUID, Long>> DAYS = WorldCodecs.map(WorldCodecs.UUID_TEXT, Codec.LONG);
        static final Codec<Deeds> CODEC = RecordCodecBuilder.create(i -> i.group(
                WorldCodecs.field(WorldCodecs.list(CAMP), "Camps", List.<CampRow>of()).forGetter(d -> d.camps().entrySet().stream().map(e -> new CampRow(e.getKey(), e.getValue())).toList()),
                WorldCodecs.field(WorldCodecs.list(CART), "Carts", List.<CartRow>of()).forGetter(d -> d.carts().entrySet().stream().map(e -> new CartRow(e.getKey(), e.getValue())).toList()),
                WorldCodecs.field(DAYS, "Bare", Map.<UUID, Long>of()).forGetter(Deeds::bare),
                WorldCodecs.field(DAYS, "Robbed", Map.<UUID, Long>of()).forGetter(Deeds::robbed),
                WorldCodecs.field(DAYS, "Peace", Map.<UUID, Long>of()).forGetter(Deeds::peace),
                WorldCodecs.field(DAYS, "Hunted", Map.<UUID, Long>of()).forGetter(Deeds::hunted)
        ).apply(i, (camps, carts, bare, robbed, peace, hunted) -> {
            Map<Key, CreatureDeeds.Camp> a = new LinkedHashMap<>();
            camps.forEach(r -> a.put(r.key(), r.camp()));
            Map<Key, CreatureDeeds.Carts> b = new LinkedHashMap<>();
            carts.forEach(r -> b.put(r.key(), r.carts()));
            return new Deeds(a, b, bare, robbed, peace, hunted);
        }));
        public static final Kind<Deeds, Data> KIND = WorldStore.kind(NAME, SaveFormats.CREATURE_DEEDS, CODEC, () -> Deeds.NONE, Data::new);
        public static final Factory<Data> FACTORY = KIND.factory();

        private Data(Deeds d) {
            super(KIND, d);
        }

        static Data get(MinecraftServer server) {
            return KIND.get(server);
        }
    }

    private static <K, V> Map<K, V> with(Map<K, V> m, K k, V v) {
        Map<K, V> out = new LinkedHashMap<>(m);
        out.put(k, v);
        return out;
    }

    static void register() {
        NeoForge.EVENT_BUS.addListener(EarlyDeeds::store);
        EarlyHunters.register();
    }

    /** Whether a player is a wild creature to these peoples: at the Creature stage, with no town of its own or its team's. */
    public static boolean creature(ServerPlayer p) {
        return !p.isSpectator() && p.isAlive() && Forms.isEvolved(p) && Stage.CREATURE.equals(Stages.current(p)) && RivalCities.townOf(p.server, p.getUUID()).isEmpty();
    }

    /** Whether this is one of the world's own free tribes. Those of a rival city are free too, but answer to it and are won by towns. */
    static boolean early(MinecraftServer server, RivalTribe r) {
        return r.isFree() && Villages.city(server, r.id()).isEmpty();
    }

    // ---- what is kept -----------------------------------------------------------------------------------------------

    public static CreatureDeeds.Camp camp(MinecraftServer server, UUID player, UUID tribe) {
        return Data.get(server).get().camps().getOrDefault(new Key(player, tribe), CreatureDeeds.Camp.NONE);
    }

    private static CreatureDeeds.Camp change(ServerPlayer p, UUID tribe, UnaryOperator<CreatureDeeds.Camp> f) {
        CreatureDeeds.Camp was = camp(p.server, p.getUUID(), tribe), now = f.apply(was);
        if (!now.equals(was)) Data.get(p.server).update(d -> d.withCamps(with(d.camps(), new Key(p.getUUID(), tribe), now)));
        return now;
    }

    public static CreatureDeeds.Carts carts(MinecraftServer server, UUID player, UUID civilization) {
        return Data.get(server).get().carts().getOrDefault(new Key(player, civilization), CreatureDeeds.Carts.NONE);
    }

    public static void changeCarts(ServerPlayer p, UUID civilization, UnaryOperator<CreatureDeeds.Carts> f) {
        CreatureDeeds.Carts now = f.apply(carts(p.server, p.getUUID(), civilization));
        Data.get(p.server).update(d -> d.withCarts(with(d.carts(), new Key(p.getUUID(), civilization), now)));
    }

    /** Whether wild hunters have come for these people today. */
    static boolean hunted(MinecraftServer server, UUID people) {
        return Data.get(server).get().hunted().getOrDefault(people, -1L) == WorldClock.day(server);
    }

    static void huntedNow(MinecraftServer server, UUID people) {
        Data.get(server).update(d -> d.withHunted(with(d.hunted(), people, WorldClock.day(server))));
    }

    /** Whether a cart of this civilization still pays today; it won't again until tomorrow. */
    public static boolean cartPays(MinecraftServer server, UUID civilization) {
        long today = WorldClock.day(server);
        if (Data.get(server).get().robbed().getOrDefault(civilization, -1L) == today) return false;
        Data.get(server).update(d -> d.withRobbed(with(d.robbed(), civilization, today)));
        return true;
    }

    // ---- the stores -------------------------------------------------------------------------------------------------

    private static void store(PlayerInteractEvent.RightClickBlock e) {
        if (!(e.getEntity() instanceof ServerPlayer p) || !(e.getLevel() instanceof ServerLevel level)
                || !(level.getBlockEntity(e.getPos()) instanceof BaseContainerBlockEntity) || !creature(p)) return;
        Rivals.campAround(p.server, level.dimension().location().toString(), e.getPos()).filter(r -> r.placed() && early(p.server, r)).ifPresent(r -> {
            e.setCanceled(true);
            e.setCancellationResult(InteractionResult.SUCCESS);
            if (e.getHand() == net.minecraft.world.InteractionHand.MAIN_HAND) sneak(p, r);
        });
    }

    /** A creature at a camp's stores: a day's food if nobody is near enough to see, once a day a camp; else they are after it. */
    public static boolean sneak(ServerPlayer p, RivalTribe r) {
        if (RivalCamps.folk(p.server, r.id()).stream().anyMatch(c -> c.isAlive() && c.level() == p.level() && c.distanceTo(p) <= CreatureDeeds.SEEN)) {
            CampStores.robbed(p, r, 0);
            return false;
        }
        long today = WorldClock.day(p.server);
        if (Data.get(p.server).get().bare().getOrDefault(r.id(), -1L) == today) {
            Notify.bar(p, Notify.Tone.NOTE, "tribe.free.bare");
            return false;
        }
        Data.get(p.server).update(d -> d.withBare(with(d.bare(), r.id(), today)));
        food(p.serverLevel(), p.position(), CreatureDeeds.FOOD);
        Notify.bar(p, Notify.Tone.NEWS, "tribe.free.unseen", r.name());
        return true;
    }

    /** Seen at it: they remember a thief, and whoever was won over is lost. */
    static void caught(ServerPlayer p, RivalTribe r) {
        if (early(p.server, r) && creature(p)) change(p, r.id(), CreatureDeeds.Camp::caught);
    }

    static void struck(ServerPlayer p, UUID tribe) {
        if (RivalSavedData.get(p.server).get(tribe).filter(r -> early(p.server, r)).isEmpty()) return;
        if (camp(p.server, p.getUUID(), tribe).friends() > 0) {
            change(p, tribe, CreatureDeeds.Camp::struck);
            RivalSavedData.get(p.server).get(tribe).ifPresent(r -> Notify.bar(p, Notify.Tone.DANGER, "tribe.free.friends_lost", r.name()));
        }
    }

    // ---- friends ----------------------------------------------------------------------------------------------------

    private static Optional<RivalTribe> freeTribeOf(ServerPlayer p, Entity e) {
        return RivalCamps.rivalOf(e).flatMap(id -> RivalSavedData.get(p.server).get(id)).filter(r -> early(p.server, r));
    }

    /** Whether this creature may be won over: a free tribe's member other than its chief, by a creature that won none of them over today. */
    public static boolean mayBefriend(ServerPlayer p, CreatureEntity c) {
        return !RivalCamps.isChief(c) && creature(p) && freeTribeOf(p, c).filter(r -> camp(p.server, p.getUUID(), r.id()).mayBefriend(WorldClock.day(p.server))).isPresent();
    }

    /** Tells a creature why this member of a free tribe won't be won over now. Returns whether it was one. */
    public static boolean refuses(ServerPlayer p, CreatureEntity c) {
        Optional<RivalTribe> r = freeTribeOf(p, c);
        if (r.isEmpty() || !creature(p)) return false;
        CreatureDeeds.Camp d = camp(p.server, p.getUUID(), r.get().id());
        if (d.friend()) Notify.bar(p, Notify.Tone.NOTE, "tribe.free.are_friends", r.get().name());
        else if (RivalCamps.isChief(c)) Notify.bar(p, Notify.Tone.NOTE, "tribe.free.not_the_chief", CreatureDeeds.FRIENDS);
        else Notify.bar(p, Notify.Tone.NOTE, "tribe.free.tomorrow", r.get().name(), d.friends(), CreatureDeeds.FRIENDS);
        return true;
    }

    /** A free tribe's member was won over. It stays with its tribe. Returns false if it was no such creature. */
    public static boolean befriended(ServerPlayer p, CreatureEntity c) {
        if (!mayBefriend(p, c)) return false;
        RivalTribe r = freeTribeOf(p, c).orElseThrow();
        CreatureDeeds.Camp now = change(p, r.id(), d -> d.befriended(WorldClock.day(p.server)));
        c.level().broadcastEntityEvent(c, (byte) 7);
        if (now.friend()) {
            RivalCamps.forgive(p.server, r.id(), p.getUUID());
            Notify.event(p, "tribe", "tribe.free.friend", r.name());
        } else Notify.event(p, "tribe", "tribe.free.one_more", r.name(), now.friends(), CreatureDeeds.FRIENDS);
        return true;
    }

    // ---- at their fire ----------------------------------------------------------------------------------------------

    /** A creature uses a free tribe's Totem: a crate is laid there, a friend eats once a day, and anyone else is told what they make of it. */
    static boolean use(ServerPlayer p, RivalTribe r, ItemStack held) {
        if (!early(p.server, r) || !creature(p)) return false;
        CreatureDeeds.Camp d = camp(p.server, p.getUUID(), r.id());
        long today = WorldClock.day(p.server);
        if (isCrate(held)) {
            if (d.crate()) Notify.bar(p, Notify.Tone.NOTE, "tribe.free.has_crate", r.name());
            else {
                held.setCount(0);
                change(p, r.id(), CreatureDeeds.Camp::gaveCrate);
                Notify.event(p, "tribe", "tribe.free.crate", r.name());
            }
        } else if (d.mayEat(today)) {
            change(p, r.id(), c -> c.ate(today));
            food(p.serverLevel(), p.position(), CreatureDeeds.SCRAPS);
            p.getFoodData().eat(20, 1);
            Notify.bar(p, Notify.Tone.NEWS, "tribe.free.eats", r.name());
        } else if (d.friend()) Notify.bar(p, Notify.Tone.NOTE, "tribe.free.ate", r.name());
        else Notify.bar(p, Notify.Tone.HINT, "tribe.free.how", r.name(), CreatureDeeds.FRIENDS);
        return true;
    }

    private static final String CRATE = "PrimordiaCrate";

    /** A cart's crate of goods: of no use to a creature but as a gift. */
    public static ItemStack crate(Item goods) {
        ItemStack s = new ItemStack(goods, Math.min(goods.getDefaultMaxStackSize(), CreatureDeeds.CRATE_GOODS));
        CompoundTag t = new CompoundTag();
        t.putBoolean(CRATE, true);
        s.set(DataComponents.CUSTOM_DATA, CustomData.of(t));
        s.set(DataComponents.ITEM_NAME, Notify.text("tribe.free.crate_of", goods.getDescription()));
        return s;
    }

    public static boolean isCrate(ItemStack s) {
        CustomData d = s.get(DataComponents.CUSTOM_DATA);
        return d != null && d.contains(CRATE);
    }

    /** Drops {@code n} of meat and {@code n} of greens, so that any mouth finds something. */
    public static void food(ServerLevel level, Vec3 at, int n) {
        Containers.dropItemStack(level, at.x, at.y + 0.5, at.z, new ItemStack(Items.BEEF, n));
        Containers.dropItemStack(level, at.x, at.y + 0.5, at.z, new ItemStack(Items.CARROT, n));
    }

    /** A sample of a part these people have and the player lacks. Returns false if there is none. */
    public static boolean sample(ServerPlayer p, UUID species) {
        Genome body = SpeciesRegistry.get(p.server).find(species).map(s -> s.body()).orElse(null);
        if (body == null) return false;
        Set<String> have = new HashSet<>();
        for (String id : Evolution.get(p).unlockedParts()) have.add(PartTiers.baseOf(id));
        List<String> lacks = new ArrayList<>();
        for (PartPlacement part : body.parts()) {
            String id = PartTiers.baseOf(part.partId());
            if (!have.contains(id) && PartDataLoader.INSTANCE.get(id).isPresent() && !lacks.contains(id)) lacks.add(id);
        }
        if (lacks.isEmpty()) return false;
        Samples.give(p, lacks.get(p.getRandom().nextInt(lacks.size())), null);
        return true;
    }

    /** The player fought off the hunters at a free tribe's camp: its share of food, and the first time a sample. */
    static void helped(ServerPlayer p, RivalTribe r, Vec3 at) {
        food(p.serverLevel(), at, CreatureDeeds.SCRAPS);
        boolean first = !camp(p.server, p.getUUID(), r.id()).helped();
        change(p, r.id(), CreatureDeeds.Camp::helpedOut);
        boolean part = first && sample(p, r.species());
        Notify.event(p, "tribe", part ? "tribe.free.helped_sample" : "tribe.free.helped", r.name());
    }

    // ---- a tribe later ----------------------------------------------------------------------------------------------

    /** A free tribe becomes this tribe's rival: what its chief did as a creature, added to the first impression. A friend is left alone a while. */
    static int adopted(MinecraftServer server, Tribe t, RivalTribe r) {
        CreatureDeeds.Camp d = camp(server, t.chief(), r.id());
        Data.get(server).update(all -> {
            Map<Key, CreatureDeeds.Camp> m = new LinkedHashMap<>(all.camps());
            m.keySet().removeIf(k -> k.with().equals(r.id())); // it is one tribe's rival now, and nobody else's to befriend
            return d.friend() ? all.withCamps(m).withPeace(with(all.peace(), r.id(), WorldClock.day(server) + CreatureDeeds.LEFT_ALONE)) : all.withCamps(m);
        });
        ServerPlayer chief = server.getPlayerList().getPlayer(t.chief());
        if (chief != null && d.start() != 0) Notify.news(chief, d.start() > 0 ? Notify.Tone.NEWS : Notify.Tone.DANGER, d.start() > 0 ? "tribe.free.remembers_well" : "tribe.free.remembers_thief", r.name());
        return d.start();
    }

    /** Whether this rival still leaves an old friend's tribe alone. */
    static boolean atPeace(MinecraftServer server, UUID tribe) {
        return WorldClock.day(server) < Data.get(server).get().peace().getOrDefault(tribe, Long.MIN_VALUE);
    }

    /** For tests: a clean slate. */
    public static void forTestsClear(MinecraftServer server) {
        Data.get(server).update(d -> Deeds.NONE);
    }

    public static boolean forTestsAtPeace(MinecraftServer server, UUID tribe) {
        return atPeace(server, tribe);
    }

    /** For tests: {@link #use}. */
    public static boolean forTestsUse(ServerPlayer p, RivalTribe r, ItemStack held) {
        return use(p, r, held);
    }
}
