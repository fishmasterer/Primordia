package dev.primordia.neoforge.voyage;

import dev.primordia.core.voyage.ship.RoomKind;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Map;

/**
 * The lockers and cabinets of a ship's rooms: every one is a door to the ship's one hold ({@link HoldMenu}), and none stores anything itself. In a
 * room with a use it opens on what that room uses: food in the Galley, materials in the Workshop, samples in the Lab. All of the hold is one press
 * away. Whoever may open the hold ({@link Hangars#mayHold}) may open any of them.
 */
public final class Holds {
    private Holds() {}

    /** What a room's lockers open on. A room without a row opens the whole hold. */
    private static final Map<RoomKind, TagKey<Item>> USES = Map.of(RoomKind.GALLEY, tag("galley"), RoomKind.WORKSHOP, tag("workshop"),
            RoomKind.LAB, tag("lab"), RoomKind.SICK_BAY, tag("sick_bay"));

    private static TagKey<Item> tag(String room) {
        return TagKey.create(Registries.ITEM, ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "locker/" + room));
    }

    /** The rooms whose lockers open on what is used there, in the order the screen has them. */
    public static final List<RoomKind> ROOMS = List.of(RoomKind.GALLEY, RoomKind.WORKSHOP, RoomKind.LAB, RoomKind.SICK_BAY);

    /** Whether something is what a room uses. The Galley uses anything that can be eaten besides what is listed. */
    public static boolean uses(RoomKind room, ItemStack st) {
        TagKey<Item> of = USES.get(room);
        return of != null && st.is(of) || room == RoomKind.GALLEY && st.has(DataComponents.FOOD);
    }

    @Nullable
    private static RoomKind known(@Nullable RoomKind room) {
        return room != null && USES.containsKey(room) ? room : null;
    }

    /** Opens the hold, at a locker in a room of this kind, or with null anywhere else. */
    static void open(ServerPlayer p, ShipEntity ship, @Nullable RoomKind room) {
        if (!Hangars.mayHold(p, ship)) Notify.bar(p, Notify.Tone.NOTE, "voyage.ship.only_owner_bay");
        else if (ship.stats().rows() == 0) Notify.bar(p, Notify.Tone.NOTE, "voyage.ship.no_hold");
        else p.openMenu(new SimpleMenuProvider((id, inv, who) -> new HoldMenu(id, inv, ship, known(room)), Notify.text("voyage.ship.bay", ship.design().name())));
    }
}
