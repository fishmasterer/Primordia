package dev.primordia.neoforge.voyage;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.primordia.core.voyage.Hazard;
import dev.primordia.core.voyage.Meal;
import dev.primordia.core.voyage.Planet;
import dev.primordia.core.voyage.PlanetRules;
import dev.primordia.core.voyage.fight.BoardRules;
import dev.primordia.core.voyage.ship.AddOn;
import dev.primordia.core.voyage.ship.MealShots;
import dev.primordia.core.voyage.ship.RoomKind;
import dev.primordia.core.voyage.ship.Rooms;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.form.Forms;
import dev.primordia.neoforge.network.Net;
import dev.primordia.neoforge.save.SaveFormats;
import dev.primordia.neoforge.save.Versioned;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.voyage.space.Deep;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.TagKey;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/** Cooking at a ship's stove ({@link Meal}): what a meal needs comes out of the hold, and it is eaten on the spot. */
public final class Galleys {
    private Galleys() {}

    /**
     * What somebody ate last ("" for nothing), whether they have been out on a world with it, what they ate besides with a spice rack aboard,
     * and whether it is still good for one more landing after this. Dying ends it.
     */
    public record Eaten(String meal, boolean out, String second, boolean again) {
        public static final Eaten NOTHING = new Eaten("", false, "", false);

        List<Meal> all() {
            return java.util.stream.Stream.of(meal, second).flatMap(id -> Meal.byId(id).stream()).toList();
        }
    }

    public static final Codec<Eaten> EATEN = Versioned.codec(RecordCodecBuilder.create(i -> i.group(Codec.STRING.optionalFieldOf("meal", "").forGetter(Eaten::meal),
            Codec.BOOL.optionalFieldOf("out", false).forGetter(Eaten::out),
            Codec.STRING.optionalFieldOf("second", "").forGetter(Eaten::second), Codec.BOOL.optionalFieldOf("again", false).forGetter(Eaten::again)).apply(i, Eaten::new)), SaveFormats.EATEN);

    /** How near the stove a cook stands, in blocks. */
    private static final double REACH = 8;

    /** What a player has eaten that still counts. */
    public static List<Meal> eaten(Player p) {
        return p.getData(Primordia.EATEN).all();
    }

    /** How fast a planet's hazards get to a player for what they ate, 1 with nothing eaten against them. */
    public static double pace(Player p, Planet planet) {
        return Meal.pace(eaten(p), planet.hazardList(), Forms.abilities(p), Planets.worn(p));
    }

    // ---- how long it lasts -----------------------------------------------------------------------------------------

    /** Once a second: out on a world the meal is being used, and back aboard it is over. */
    static void second(ServerPlayer p) {
        Eaten now = p.getData(Primordia.EATEN);
        List<Meal> all = now.all();
        if (all.isEmpty()) return;
        if (now.out()) {
            if (!Interiors.is(p.level()) && !(p.getVehicle() instanceof ShipEntity)) return;
            p.setData(Primordia.EATEN, now.again() ? new Eaten(now.meal(), false, now.second(), false) : Eaten.NOTHING);
            Notify.bar(p, Notify.Tone.NOTE, now.again() ? "voyage.meal.again" : "voyage.meal.over", names(all));
            return;
        }
        boolean deep = Deep.is(p.level());
        Optional<Planet> here = deep ? Optional.of(Deep.around(p)) : Planets.at(p.level());
        if (here.isEmpty() || p.isSpectator() || Planets.sheltered(p) && !(deep && Deep.scorched(p))) return;
        p.setData(Primordia.EATEN, new Eaten(now.meal(), true, now.second(), now.again()));
        List<Meal> help = all.stream().filter(m -> Meal.pace(m, here.get().hazardList(), Forms.abilities(p), Planets.worn(p)) < 1).toList();
        if (!help.isEmpty()) Notify.bar(p, Notify.Tone.NEWS, now.again() ? "voyage.meal.helps_twice" : "voyage.meal.helps", names(help));
    }

    private static net.minecraft.network.chat.Component names(List<Meal> of) {
        var one = net.minecraft.network.chat.Component.translatable("primordia.ui.voyage.meal." + of.getFirst().id);
        return of.size() == 1 ? one : net.minecraft.network.chat.Component.translatable("primordia.ui.voyage.meal.both", one, net.minecraft.network.chat.Component.translatable("primordia.ui.voyage.meal." + of.get(1).id));
    }

    // ---- the hold --------------------------------------------------------------------------------------------------

    private static final Map<String, TagKey<Item>> TAGS = java.util.Arrays.stream(Meal.values()).flatMap(m -> m.needs.stream())
            .collect(java.util.stream.Collectors.toUnmodifiableMap(Meal.Need::id, n -> TagKey.create(Registries.ITEM, ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "meal/" + n.id()))));

    /** Whether something can go in a meal. What somebody gave a name is not for the pot. */
    private static boolean fits(ItemStack st, Meal.Need need) {
        return st.is(TAGS.get(need.id())) && !st.has(DataComponents.CUSTOM_NAME);
    }

    private static int has(ShipEntity ship, Meal.Need need) {
        SimpleContainer bay = ship.bay();
        int n = 0;
        for (int i = 0; i < bay.getContainerSize(); i++) if (fits(bay.getItem(i), need)) n += bay.getItem(i).getCount();
        return n;
    }

    private static void take(ServerPlayer p, ShipEntity ship, Meal.Need need, boolean pot) {
        SimpleContainer bay = ship.bay();
        int left = need.count(pot);
        for (int i = 0; i < bay.getContainerSize() && left > 0; i++) {
            ItemStack st = bay.getItem(i);
            if (!fits(st, need)) continue;
            ItemStack back = st.getCraftingRemainingItem();
            int n = bay.removeItem(i, left).getCount();
            left -= n;
            if (back.isEmpty()) continue;
            // The empty bottle goes back where the honey stood, or to the cook.
            ItemStack rest = back.copyWithCount(n);
            if (bay.getItem(i).isEmpty()) bay.setItem(i, rest);
            else if (!p.getInventory().add(rest)) p.drop(rest, false);
        }
    }

    // ---- the screen ------------------------------------------------------------------------------------------------

    /** Opens the cooking screen for someone at the stove. */
    static void open(ServerPlayer p) {
        ShipEntity ship = ready(p);
        if (ship != null) send(p, ship, true);
    }

    /** The ship whose stove a player may cook at, or null, having told them why not. */
    private static ShipEntity ready(ServerPlayer p) {
        int plot = Interiors.plotOf(p);
        ShipEntity ship = plot == 0 || BoardRules.hostilePlot(plot) ? null : Interiors.body(p.server, plot).orElse(null);
        if (ship == null) return null;
        String no = !ship.stats().has(RoomKind.GALLEY) ? "voyage.inside.room_cut" : !Hangars.mayHold(p, ship) ? "voyage.meal.not_yours" : null;
        if (no == null) return ship;
        Notify.bar(p, Notify.Tone.NOTE, no);
        return null;
    }

    private static Optional<Rooms.Spot> stove(ServerPlayer p, int plot) {
        return Interiors.shellOf(p.server, plot).all(Rooms.Piece.STOVE).stream().min(Comparator.comparingDouble(s -> Interiors.place(plot, s).distToCenterSqr(p.position())));
    }

    private static void send(ServerPlayer p, ShipEntity ship, boolean rooms) {
        int plot = Interiors.plotOf(p);
        CompoundTag t = new CompoundTag();
        Eaten had = p.getData(Primordia.EATEN);
        t.putString("Eaten", had.meal());
        t.putString("Second", had.second());
        t.putBoolean("Again", had.again());
        Set<AddOn> on = AddOns.in(p.server, plot);
        t.putBoolean("Rack", on.contains(AddOn.SPICE_RACK));
        t.putBoolean("Box", on.contains(AddOn.COLD_BOX));
        t.putBoolean("Pot", on.contains(AddOn.STOCK_POT));
        t.putIntArray("Has", java.util.Arrays.stream(Meal.values()).flatMap(m -> m.needs.stream()).mapToInt(n -> has(ship, n)).toArray());
        boolean deep = Deep.is(ship.level());
        Planets.at(ship.level()).ifPresent(planet -> {
            t.putString("World", planet.name());
            Planets.lacks(p, planet).ifPresent(h -> t.putString("Hazard", h.id));
        });
        if (deep && !Planets.worn(p).contains(Hazard.NO_AIR)) t.putString("Hazard", Hazard.NO_AIR.id);
        if (rooms) {
            Rooms.Shell shell = Interiors.shellOf(p.server, plot);
            stove(p, plot).ifPresent(s -> {
                t.putLong("Stove", Interiors.place(plot, s).asLong());
                MealShots.beside(s, shell.all(Rooms.Piece.LARDER)).ifPresent(l -> t.putLong("Larder", Interiors.place(plot, l).asLong()));
                t.putLongArray("Floor", AboardBodies.floor(p.serverLevel(), plot, shell).stream().filter(f -> f.y() == s.y() && Math.abs(f.x() - s.x()) + Math.abs(f.z() - s.z()) <= 6)
                        .mapToLong(f -> Interiors.place(plot, f).asLong()).toArray());
            });
        }
        t.putBoolean("Open", rooms);
        Net.send(p, new VoyagePayloads.Kitchen(t));
    }

    /** Cooks a meal and eats it, if all of it still holds. The screen hears how things stand either way. */
    static void cook(ServerPlayer p, String id) {
        Meal m = Meal.byId(id).orElse(null);
        if (m == null || !p.isAlive() || p.isSpectator() || !Interiors.is(p.level())) return;
        int plot = Interiors.plotOf(p);
        ShipEntity ship = ready(p);
        if (ship == null) return;
        BlockPos at = stove(p, plot).map(s -> Interiors.place(plot, s)).orElse(null);
        if (at == null || at.distToCenterSqr(p.position()) > REACH * REACH) return;
        Set<AddOn> on = AddOns.in(p.server, plot);
        boolean pot = on.contains(AddOn.STOCK_POT);
        if (!eaten(p).contains(m) && m.needs.stream().allMatch(n -> has(ship, n) >= n.count(pot))) {
            for (Meal.Need n : m.needs) take(p, ship, n, pot);
            ship.bay().setChanged();
            p.setData(Primordia.EATEN, with(p.getData(Primordia.EATEN), m, on));
            p.getFoodData().eat(Meal.FOOD, Meal.SATURATION);
            Rested.rest(p);
            lay(p, plot, at);
            p.level().playSound(null, at, SoundEvents.SMOKER_SMOKE, SoundSource.BLOCKS, 1, 1);
            p.level().playSound(null, p.blockPosition(), SoundEvents.PLAYER_BURP, SoundSource.PLAYERS, 0.4f, 1);
        }
        send(p, ship, false);
    }

    /** What was cooked in and eaten from stays out till morning, on the Larder nearest to the stove. Only for looks. */
    private static void lay(ServerPlayer p, int plot, BlockPos stove) {
        Interiors.shellOf(p.server, plot).all(Rooms.Piece.LARDER).stream().map(s -> Interiors.place(plot, s)).min(Comparator.comparingDouble(b -> b.distSqr(stove)))
                .ifPresent(b -> {
                    if (p.level().getBlockEntity(b) instanceof Interiors.PanelBlockEntity be) be.lay();
                });
    }

    /** What somebody has eaten once they eat this too. With a rack aboard the last one before it still counts. */
    private static Eaten with(Eaten was, Meal m, Set<AddOn> on) {
        List<Meal> before = was.all();
        return new Eaten(m.id, false, on.contains(AddOn.SPICE_RACK) && !before.isEmpty() ? before.getFirst().id : "", on.contains(AddOn.COLD_BOX));
    }

    /** For the tests: cooks as the screen asks for it. */
    public static void forTestsCook(ServerPlayer p, Meal m) {
        cook(p, m.id);
    }

    public static void forTestsEat(ServerPlayer p, Meal m) {
        p.setData(Primordia.EATEN, new Eaten(m.id, false, "", false));
    }

    public static void forTestsSecond(ServerPlayer p) {
        second(p);
    }
}
