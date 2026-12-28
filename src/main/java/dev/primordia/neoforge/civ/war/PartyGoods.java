package dev.primordia.neoforge.civ.war;

import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.hero.Hero;
import dev.primordia.core.civ.war.CarryRules;
import dev.primordia.core.civ.war.Fare;
import dev.primordia.core.civ.war.Party;
import dev.primordia.core.civ.war.PartyRules;
import dev.primordia.core.companion.Saddlebags;
import dev.primordia.core.job.JobCatalogue;
import dev.primordia.core.skill.Boon;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.TownGoodsMap;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.civ.field.Fields;
import dev.primordia.neoforge.civ.field.Meetings;
import dev.primordia.neoforge.civ.hero.Heroes;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.form.Forms;
import dev.primordia.neoforge.nest.NestJobs;
import dev.primordia.neoforge.skill.PartySkills;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.camel.Camel;
import net.minecraft.world.entity.animal.horse.AbstractChestedHorse;
import net.minecraft.world.entity.animal.horse.AbstractHorse;
import net.minecraft.world.entity.animal.horse.TraderLlama;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.common.Tags;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;

/**
 * A party's goods (docs/party-goods.md): what a player's troops carry for them, counted by kind and with no slots. How much that is, is
 * {@link CarryRules}; what there is, is a {@link GoodsStore}. Only the player who leads the party uses it, and a hero's own party has none.
 */
public final class PartyGoods {
    private PartyGoods() {}

    /** Where the goods are, for the player whose they are now. */
    public enum Where {
        /** There is no party, and nothing lies anywhere. */
        NONE,
        /** With the party, near enough to use. */
        WITH,
        /** With the party, which is too far off, or its leader is in a battle. */
        AWAY, FIGHTING,
        /** With a party that is on its way home. */
        HOMEWARD,
        /** At the Hall, near enough to take from, or too far off. */
        HALL, HALL_FAR,
        /** Of a town that is gone, or that the player has left. */
        LOOSE;

        public boolean takes() { return this == WITH || this == HALL || this == LOOSE; }

        public boolean puts() { return this == WITH; }
    }

    /** How near an animal has to stand to be led along, in blocks. */
    private static final int NEAR = 16;

    public static GoodsStore of(ServerPlayer p) { return p.getData(Primordia.PARTY_GOODS); }

    // ---- where it is --------------------------------------------------------------------------------------------------

    /** The goods go with whoever has them: they lie at the Hall once their party is no more, and the next one takes them along from there. */
    static void settle(ServerPlayer p) {
        GoodsStore s = of(p);
        Party own = Armies.of(p).orElse(null);
        if (s.party != null && Armies.get(p.server, s.party).isEmpty()) s.at(null, s.town);
        if (s.party == null && own != null && (s.isEmpty() || loose(p, s) || atHall(p.server, own, s))) s.at(own.id(), own.town());
    }

    private static Optional<Town> town(MinecraftServer server, GoodsStore s) {
        return s.town == null ? Optional.empty() : TownSavedData.get(server).get(s.town);
    }

    private static boolean loose(ServerPlayer p, GoodsStore s) {
        return town(p.server, s).isEmpty() || RivalCities.townOf(p.server, p.getUUID()).filter(t -> t.id().equals(s.town)).isEmpty();
    }

    private static boolean atHall(MinecraftServer server, Party x, GoodsStore s) {
        return town(server, s).filter(t -> t.hall().dim().equals(x.dim()) && x.from(t.hall().x(), t.hall().z()) <= PartyRules.GATE).isPresent();
    }

    public static Where where(ServerPlayer p) {
        settle(p);
        GoodsStore s = of(p);
        Party own = Armies.of(p).orElse(null);
        if (s.party == null && s.isEmpty() && own == null) return Where.NONE;
        if (Fields.phase(p).isPresent() || Meetings.fightsHere(p.getUUID())) return Where.FIGHTING;
        if (s.party == null) {
            if (loose(p, s)) return Where.LOOSE;
            Town t = town(p.server, s).orElseThrow();
            return t.hall().dim().equals(p.level().dimension().location().toString()) && Math.hypot(p.getX() - t.hall().x(), p.getZ() - t.hall().z()) <= PartyRules.GATE ? Where.HALL : Where.HALL_FAR;
        }
        if (own == null || !own.id().equals(s.party)) return Where.HOMEWARD;
        return p.isAlive() && Armies.with(p).isPresent() ? Where.WITH : Where.AWAY;
    }

    /** The party that has a player's goods, while they lead it. */
    public static Optional<Party> party(ServerPlayer p) {
        settle(p);
        return Armies.of(p).filter(x -> x.id().equals(of(p).party));
    }

    // ---- how much it carries ------------------------------------------------------------------------------------------

    /** One line of who carries: {@code kind} is "troops", "you", "hero" or an animal's id; {@code carries} is what
     * they carry together in {@link CarryRules#STACK}ths, and {@code entity} who a hero is in the world, or 0. */
    public record Line(String kind, String name, int n, boolean strong, long carries, int entity) {}

    /** Who carries for a player's party, those who carry most of it first. */
    public static List<Line> lines(ServerPlayer p, Party x) {
        double more = PartySkills.gift(p.server, x, Boon.BAGS);
        List<Line> out = new ArrayList<>();
        int fit = Armies.number(p.server, x);
        if (fit > 0) out.add(new Line("troops", "", fit, false, carries(fit, false, more), 0));
        Map<String, int[]> beasts = new LinkedHashMap<>();
        for (GoodsStore.Beast b : of(p).beasts()) beasts.computeIfAbsent(b.type(), k -> new int[2])[b.pack() ? 1 : 0]++;
        beasts.forEach((type, n) -> {
            if (n[1] > 0) out.add(new Line(type, "", n[1], true, carries(n[1], true, more), 0));
            if (n[0] > 0) out.add(new Line(type, "", n[0], false, carries(n[0], false, more), 0));
        });
        for (Hero h : Heroes.with(p.server, x)) {
            CreatureEntity c = p.serverLevel().getEntity(h.id()) instanceof CreatureEntity body ? body : null;
            boolean strong = c != null && c.haulerPips() >= Saddlebags.PIPS;
            out.add(new Line("hero", h.name(), 1, strong, carries(1, strong, more), c == null ? 0 : c.getId()));
        }
        boolean strong = hauler(p);
        out.add(new Line("you", "", 1, strong, carries(1, strong, more), 0));
        out.sort(Comparator.comparingLong((Line l) -> -l.carries()));
        return out;
    }

    private static long carries(int n, boolean strong, double more) {
        return CarryRules.capacity(new CarryRules.Carriers(strong ? 0 : n, 0, 0, 0, strong ? n : 0), more);
    }

    private static boolean hauler(ServerPlayer p) {
        var r = Forms.genome(p).map(g -> NestJobs.ratings(Optional.of(g), Map.of()).get(JobCatalogue.HAULER)).orElse(null);
        return r != null && r.pips() >= Saddlebags.PIPS;
    }

    public static long capacity(ServerPlayer p, Party x) { return lines(p, x).stream().mapToLong(Line::carries).sum(); }

    /** What a party's own food weighs: 64 of it are a stack. */
    public static long rations(Party x) { return CarryRules.weight(x.food(), 64); }

    /** All that a player's goods weigh, with the food of the party that has them. */
    public static long load(ServerPlayer p) { return of(p).load() + party(p).map(PartyGoods::rations).orElse(0L); }

    /** What is left of a party's pace with all it carries and leads along. A party without its leader, or a hero's, has nothing to slow it. */
    static double pace(ServerPlayer leader, Party x) {
        if (party(leader).filter(o -> o.id().equals(x.id())).isEmpty()) return 1;
        return CarryRules.pace(load(leader), capacity(leader, x), PartySkills.gift(leader.server, x, Boon.LIGHT)) * CarryRules.herd(of(leader).beasts().size(), Armies.number(leader.server, x));
    }

    /** The weight that still goes in. */
    private static long room(ServerPlayer p) {
        return party(p).map(x -> Math.max(0, CarryRules.MOST * capacity(p, x) - load(p))).orElse(0L);
    }

    // ---- in and out ---------------------------------------------------------------------------------------------------

    /** Puts as much of a stack in as goes, and leaves the rest in it. Returns how many went in. */
    public static int put(ServerPlayer p, ItemStack from, int most) {
        return where(p).puts() ? in(p, from, most) : 0;
    }

    private static int in(ServerPlayer p, ItemStack from, int most) {
        if (from.isEmpty() || from.is(Primordia.JOURNAL_ITEM.get())) return 0;
        int n = (int) Math.min(Math.min(from.getCount(), most), room(p) / GoodsStore.weighs(from));
        if (n <= 0 || !of(p).add(from, n, p.registryAccess())) return 0;
        from.shrink(n);
        return n;
    }

    /** What was found on a field goes to the party that won it, wherever its leader stands. Leaves in the stack what doesn't fit. */
    public static void found(ServerPlayer p, UUID party, ItemStack s) {
        if (party(p).filter(x -> x.id().equals(party)).isPresent()) in(p, s, s.getCount());
    }

    /** How many items that stack to 64 a party still has room for; empty if it isn't one with a player's goods. */
    public static Optional<Integer> loads(ServerPlayer p, UUID party) {
        return party(p).filter(x -> x.id().equals(party)).map(x -> (int) Math.min(1_000_000, room(p) / CarryRules.weight(1, 64)));
    }

    /** Puts all that a player has in their pockets in, but for what is on their hotbar. Returns how many went in. */
    public static int putAll(ServerPlayer p) {
        int n = 0;
        for (int i = Inventory.getSelectionSize(); i < p.getInventory().items.size(); i++) {
            ItemStack s = p.getInventory().items.get(i);
            n += put(p, s, s.getCount());
            if (s.isEmpty()) p.getInventory().items.set(i, ItemStack.EMPTY);
        }
        p.getInventory().setChanged();
        return n;
    }

    /** Takes up to so many of a row into the player's pockets, and no more than fit there. */
    public static int take(ServerPlayer p, GoodsStore.Row r, long n) {
        if (!where(p).takes()) return 0;
        Inventory inv = p.getInventory();
        int size = r.one().getMaxStackSize();
        long fits = 0;
        for (ItemStack s : inv.items) fits += s.isEmpty() ? size : ItemStack.isSameItemSameComponents(s, r.one()) ? Math.max(0, size - s.getCount()) : 0;
        int all = (int) of(p).take(r, Math.min(n, fits));
        for (int left = all; left > 0; left -= size) {
            ItemStack out = r.one().copyWithCount(Math.min(left, size));
            inv.add(out);
            if (!out.isEmpty()) p.drop(out, false);
        }
        return all;
    }

    // ---- what is at hand ----------------------------------------------------------------------------------------------

    /** Rows that may be sold, handed over or eaten: plain things that aren't kept. */
    private static List<GoodsStore.Row> free(ServerPlayer p) {
        return where(p) != Where.WITH ? List.of() : of(p).rows().stream().filter(r -> !r.kept() && r.one().isComponentsPatchEmpty()).toList();
    }

    /** How many of something a player has at hand: in their pockets, and with their party beside them. */
    public static int count(ServerPlayer p, Predicate<ItemStack> what) {
        long n = 0;
        for (ItemStack s : p.getInventory().items) if (!s.isEmpty() && what.test(s)) n += s.getCount();
        for (GoodsStore.Row r : free(p)) if (what.test(r.one())) n += r.count();
        return (int) Math.min(Integer.MAX_VALUE, n);
    }

    /** Hands so many of it over, from the pockets first. */
    public static void spend(ServerPlayer p, Predicate<ItemStack> what, int n) {
        for (ItemStack s : p.getInventory().items) {
            if (n <= 0) break;
            if (s.isEmpty() || !what.test(s)) continue;
            int by = Math.min(n, s.getCount());
            s.shrink(by);
            n -= by;
        }
        for (GoodsStore.Row r : free(p)) if (n > 0 && what.test(r.one())) n -= (int) of(p).take(r, n);
        p.getInventory().setChanged();
    }

    /**
     * The goods as a market sees them, as if they lay in a chest: a stack in each place, and as many empty ones as there is room for. What
     * is changed in it is changed in the goods.
     */
    public static final class Chest extends SimpleContainer {
        private final ServerPlayer p;
        private boolean laid;

        private Chest(ServerPlayer p, List<ItemStack> in, int empty) {
            super(in.size() + empty);
            this.p = p;
            for (int i = 0; i < in.size(); i++) setItem(i, in.get(i));
            laid = true;
        }

        @Override
        public void setItem(int at, ItemStack now) {
            if (laid) {
                ItemStack was = getItem(at);
                if (!was.isEmpty()) of(p).row(was).ifPresent(r -> of(p).take(r, was.getCount()));
                if (!now.isEmpty() && !of(p).add(now, now.getCount(), p.registryAccess())) p.getInventory().placeItemBackInInventory(now.copy());
            }
            super.setItem(at, now);
        }
    }

    public static Chest chest(ServerPlayer p) {
        List<ItemStack> in = new ArrayList<>();
        int begun = 0;
        for (GoodsStore.Row r : free(p)) {
            int size = r.one().getMaxStackSize();
            for (long left = r.count(); left > 0; left -= size) {
                in.add(r.one().copyWithCount((int) Math.min(left, size)));
                if (left < size) begun++; // it may be filled up
            }
        }
        return new Chest(p, in, where(p).puts() ? (int) Math.max(0, room(p) / CarryRules.STACK - begun) : 0);
    }

    // ---- food ---------------------------------------------------------------------------------------------------------

    /** What one of it feeds, or 0 for what the troops leave alone. */
    private static int feeds(GoodsStore.Row r) {
        ItemStack one = r.one();
        if (r.kept() || !one.isComponentsPatchEmpty() || !one.getCraftingRemainingItem().isEmpty()) return 0;
        var food = one.getFoodProperties(null);
        return food == null || food.usingConvertsTo().isPresent() ? 0 : TownGoodsMap.foodValue(one);
    }

    /** What the food among a player's goods feeds, beside the party's rations. */
    public static int food(ServerPlayer p) {
        return party(p).isEmpty() ? 0 : (int) Math.min(1_000_000, of(p).rows().stream().mapToLong(r -> feeds(r) * r.count()).sum());
    }

    /** All a party has to eat: its rations, and what is among its leader's goods while they are on. */
    public static int food(MinecraftServer server, Party x) {
        ServerPlayer p = x.leader().kind() == Party.Leader.Kind.PLAYER ? Armies.player(server, x) : null;
        return x.food() + (p != null && party(p).filter(o -> o.id().equals(x.id())).isPresent() ? food(p) : 0);
    }

    /** Which kind of food one of it is to the troops, if any: nothing golden, and nothing that makes them ill. */
    private static Optional<Fare> fare(GoodsStore.Row r) {
        ItemStack s = r.one();
        if (feeds(r) <= 0 || s.is(Tags.Items.FOODS_GOLDEN) || s.is(Tags.Items.FOODS_FOOD_POISONING)) return Optional.empty();
        return s.is(Tags.Items.FOODS_BREAD) ? Optional.of(Fare.BREAD) : s.is(Tags.Items.FOODS_COOKED_MEAT) || s.is(Tags.Items.FOODS_RAW_MEAT) ? Optional.of(Fare.MEAT)
                : s.is(Tags.Items.FOODS_COOKED_FISH) || s.is(Tags.Items.FOODS_RAW_FISH) ? Optional.of(Fare.FISH)
                : s.is(Tags.Items.FOODS_FRUIT) || s.is(Tags.Items.FOODS_VEGETABLE) || s.is(Tags.Items.FOODS_BERRY) ? Optional.of(Fare.GREENS)
                : s.is(Tags.Items.FOODS_COOKIE) || s.is(Tags.Items.FOODS_PIE) || s.is(Tags.Items.FOODS_CANDY) ? Optional.of(Fare.SWEETS) : Optional.empty();
    }

    /** The kinds of food a party has enough of beside its rations: what is among its leader's goods while they are on. */
    public static Set<Fare> fare(MinecraftServer server, Party x) {
        ServerPlayer p = x.leader().kind() == Party.Leader.Kind.PLAYER ? Armies.player(server, x) : null;
        Map<Fare, Long> all = new java.util.EnumMap<>(Fare.class);
        if (p != null && party(p).filter(o -> o.id().equals(x.id())).isPresent()) for (GoodsStore.Row r : of(p).rows()) fare(r).ifPresent(f -> all.merge(f, r.count(), Long::sum));
        int enough = Fare.helping(x.roster().size());
        all.values().removeIf(n -> n < enough);
        return all.keySet();
    }

    /** At dawn a party eats a helping of each kind of food its leader's goods have enough of, the plainest of each, and fills up with the rest if its rations don't last the day. */
    static Party fed(MinecraftServer server, Party x, int eats) {
        ServerPlayer p = x.leader().kind() == Party.Leader.Kind.PLAYER ? Armies.player(server, x) : null;
        if (p == null || party(p).filter(o -> o.id().equals(x.id())).isEmpty()) return x;
        int have = x.food();
        for (Fare f : List.copyOf(fare(server, x))) {
            int left = Fare.helping(x.roster().size());
            for (GoodsStore.Row r : of(p).rows().stream().filter(o -> fare(o).filter(f::equals).isPresent()).sorted(Comparator.comparingInt(PartyGoods::feeds)).toList()) {
                if (left <= 0) break;
                int took = (int) of(p).take(r, left);
                left -= took;
                have += took * feeds(r); // what is left over goes to the rations
            }
        }
        for (GoodsStore.Row r : of(p).rows().stream().filter(r -> feeds(r) > 0).sorted(Comparator.comparingInt(PartyGoods::feeds)).toList()) {
            if (have >= eats) break;
            int each = feeds(r);
            have += (int) of(p).take(r, Math.ceilDiv(eats - have, each)) * each;
        }
        return x.withFood(have, x.hungry());
    }

    // ---- animals ------------------------------------------------------------------------------------------------------

    /** A player's own animals near them that their party could lead along. A camel belongs to nobody, so it has to be on their lead. */
    public static List<AbstractHorse> near(ServerPlayer p) {
        return p.level().getEntitiesOfClass(AbstractHorse.class, p.getBoundingBox().inflate(NEAR), h -> h.isAlive() && !h.isBaby() && !h.isVehicle() && !h.isPassenger() && !(h instanceof TraderLlama)
                && (h.getLeashHolder() == null || h.getLeashHolder() == p) && (h instanceof Camel ? h.getLeashHolder() == p : h.isTamed() && p.getUUID().equals(h.getOwnerUUID())));
    }

    /** Those near a player go with their party: at most one for each troop that is well, and none with something in its chest. */
    public static int lead(ServerPlayer p) {
        Party x = party(p).orElse(null);
        if (x == null || !where(p).puts()) return 0;
        int n = 0;
        boolean loaded = false;
        for (AbstractHorse h : near(p)) {
            if (of(p).beasts().size() >= Armies.number(p.server, x)) {
                if (n == 0) Notify.bar(p, Notify.Tone.NOTE, "civ.goods.herd_full");
                break;
            }
            CompoundTag t = new CompoundTag();
            h.saveWithoutId(t);
            if (!t.getList("Items", Tag.TAG_COMPOUND).isEmpty()) {
                loaded = true;
                continue;
            }
            for (String gone : List.of("UUID", "Pos", "Motion", "leash", "Passengers", "FallDistance")) t.remove(gone);
            t.putString("id", EntityType.getKey(h.getType()).toString());
            if (t.sizeInBytes() > GoodsStore.KIND_BYTES || t.sizeInBytes() + of(p).bytes() > GoodsStore.BYTES) continue;
            if (h.getLeashHolder() != null) h.dropLeash(true, true);
            of(p).lead(new GoodsStore.Beast(t, h instanceof AbstractChestedHorse c && c.hasChest()));
            h.discard();
            n++;
        }
        if (n == 0 && loaded) Notify.bar(p, Notify.Tone.NOTE, "civ.goods.chest_full");
        return n;
    }

    /** How many animals come back at once: many more on one spot would crush each other. */
    private static final int AT_ONCE = 8;

    /** Animals of a kind are given back, beside the player. */
    public static int giveBack(ServerPlayer p, String type) {
        if (!where(p).takes()) return 0;
        int n = 0;
        for (GoodsStore.Beast b : of(p).beasts()) {
            if (n >= AT_ONCE) break;
            if (!b.type().equals(type)) continue;
            Entity e = EntityType.create(b.saved().copy(), p.serverLevel()).orElse(null);
            if (e == null) continue;
            e.moveTo(p.getX(), p.getY(), p.getZ(), p.getYRot(), 0);
            if (!p.serverLevel().addFreshEntity(e)) continue;
            of(p).letGo(b);
            n++;
        }
        return n;
    }

    // ---- the screen ---------------------------------------------------------------------------------------------------

    public static void open(ServerPlayer p) {
        Where w = where(p);
        if (w == Where.NONE || !p.isAlive()) {
            Notify.bar(p, Notify.Tone.NOTE, "civ.goods.none");
            return;
        }
        p.openMenu(new SimpleMenuProvider((id, inv, who) -> new PartyGoodsMenu(id, inv), Notify.text("civ.goods.title")));
    }
}
