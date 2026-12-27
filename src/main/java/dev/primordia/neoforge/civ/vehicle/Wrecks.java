package dev.primordia.neoforge.civ.vehicle;

import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.vehicle.VehicleRules;
import dev.primordia.core.civ.vehicle.WreckRules;
import dev.primordia.core.claim.Claimant;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.civ.war.TownWars;
import dev.primordia.neoforge.claim.Claims;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.levelgen.Heightmap;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Wrecks (docs/vehicles.md, "Wrecks"): what is left of a town's vehicle lies where it was wrecked for some days, for its owners to
 * empty. When its time is up, the rest goes to the chests by its home pad.
 */
public final class Wrecks {
    private Wrecks() {}

    private static final int LOOK_EVERY = 20;
    private static final double REACH = 8;

    /** What a vehicle leaves: its cargo and half of what it was made of, in as few stacks as it goes in. It is out of the vehicle after this. */
    static List<ItemStack> leaves(VehicleEntity v) {
        List<ItemStack> out = new ArrayList<>();
        for (int i = 0; i < v.hold().getContainerSize(); i++) {
            ItemStack s = v.hold().removeItemNoUpdate(i);
            if (!s.isEmpty()) out.add(s);
        }
        VehicleRules.wreck(v.design()).forEach((key, n) -> {
            Item item = Vehicles.representative(key);
            if (item == Items.AIR) return;
            for (int left = n; left > 0; left -= item.getDefaultMaxStackSize()) out.add(new ItemStack(item, Math.min(left, item.getDefaultMaxStackSize())));
        });
        return out;
    }

    /** One of a town's vehicles is wrecked: what is left of it lies on the ground under it. Over a pit with no bottom it goes home at once. */
    static void leave(ServerLevel level, VehicleEntity v, UUID town) {
        MinecraftServer server = level.getServer();
        VehicleSavedData data = VehicleSavedData.get(server);
        long now = now(server);
        BlockPos at = v.blockPosition();
        double y = v.onGround() ? v.getY() : ground(level, at);
        Wreck w = new Wreck(UUID.randomUUID(), v.getUUID(), v.line(), GlobalPos.of(level.dimension(), new BlockPos(at.getX(), Double.isNaN(y) ? at.getY() : (int) Math.floor(y), at.getZ())),
                Double.isNaN(y) ? v.getY() : y, v.getYRot(), now, now + WreckRules.STAYS, v.home(), leaves(v));
        if (Double.isNaN(y)) {
            bringHome(server, town, w);
            return;
        }
        data.addWreck(town, w);
        while (data.wrecks(town).size() > WreckRules.MOST) {
            Wreck oldest = data.wrecks(town).get(0);
            data.removeWreck(oldest.id);
            bringHome(server, town, oldest);
        }
        show(level, w);
        tell(server, town, "civ.vehicles.wreck.left", w.name(), at.getX(), at.getZ(), WreckRules.daysLeft(w.until, now));
    }

    /** How high the ground or the water is at or under a place, or NaN where there is none. */
    private static double ground(ServerLevel level, BlockPos from) {
        BlockPos.MutableBlockPos at = from.mutable();
        for (; at.getY() >= level.getMinBuildHeight(); at.move(0, -1, 0)) {
            var s = level.getBlockState(at);
            var shape = s.getCollisionShape(level, at);
            if (!shape.isEmpty()) return at.getY() + shape.max(net.minecraft.core.Direction.Axis.Y);
            if (!s.getFluidState().isEmpty()) return at.getY() + s.getFluidState().getHeight(level, at);
        }
        return Double.NaN;
    }

    static long now(MinecraftServer server) {
        return server.overworld().getGameTime();
    }

    static void tick(MinecraftServer server) {
        if (now(server) % LOOK_EVERY == 0) look(server);
    }

    /** Shows every wreck whose place is loaded, lets go of those that are empty, and brings home what is left of those whose time is up. What a town that is no more left is anybody's, on the ground. */
    static void look(MinecraftServer server) {
        VehicleSavedData data = VehicleSavedData.get(server);
        long now = now(server);
        for (UUID town : data.townsWithWrecks()) for (Wreck w : data.wrecks(town)) {
            boolean orphan = TownSavedData.get(server).get(town).isEmpty();
            if (w.hold.isEmpty()) {
                data.removeWreck(w.id);
                discard(server, w);
            } else if (orphan || now >= w.until) {
                if (orphan && server.getLevel(w.at.dimension()) == null) continue; // nowhere to put it yet
                data.removeWreck(w.id);
                discard(server, w);
                bringHome(server, town, w);
            } else {
                ServerLevel level = server.getLevel(w.at.dimension());
                if (level != null && level.isPositionEntityTicking(w.at.pos())) show(level, w);
            }
        }
    }

    private static void show(ServerLevel level, Wreck w) {
        if (level.getEntity(w.id) != null) return;
        WreckEntity e = Vehicles.WRECK.get().create(level);
        if (e == null) return;
        e.show(w);
        level.addFreshEntity(e);
    }

    private static void discard(MinecraftServer server, Wreck w) {
        ServerLevel level = server.getLevel(w.at.dimension());
        if (level != null && level.getEntity(w.id) instanceof WreckEntity e) e.discard();
    }

    /** Whether a place is the town's or nobody's: a pad that another town has since taken is no home, and nor are the chests by it. */
    private static boolean ours(MinecraftServer server, GlobalPos at, UUID town) {
        return Claims.ownerAt(server, at.dimension(), at.pos()).map(new Claimant(Claimant.SETTLEMENT, town)::equals).orElse(true);
    }

    /** Takes what is in a wreck to the chests by its home pad, and sets down there what they have no room for, where it stays until somebody takes it. */
    private static void bringHome(MinecraftServer server, UUID town, Wreck w) {
        List<ItemStack> all = w.empty();
        if (all.isEmpty()) return;
        GlobalPos hall = TownSavedData.get(server).get(town).map(Town::hall).map(h -> GlobalPos.of(
                ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse(h.dim())), new BlockPos(h.x(), h.y(), h.z()))).orElse(null);
        GlobalPos to = hall == null ? w.at : w.home.filter(h -> Tows.stands(server, h) && ours(server, h, town)).orElse(hall);
        ServerLevel level = server.getLevel(to.dimension());
        if (level == null) {
            to = w.at;
            level = server.getLevel(to.dimension());
        }
        if (level == null) { // a world that is gone: the overworld's spawn, so that nothing is lost
            level = server.overworld();
            to = GlobalPos.of(level.dimension(), level.getSharedSpawnPos());
        }
        Errands.hold(level, to.pos());
        List<ItemStack> left = level.getBlockState(to.pos()).is(Vehicles.WORKSHOP.get()) ? Pads.store(level, to.pos(), all) : all;
        BlockPos by = to.pos();
        double y = Math.max(by.getY() + 1, level.getMinBuildHeight());
        if (to.equals(w.at)) y = w.y + 0.2;
        else if (!level.getBlockState(by).is(Vehicles.WORKSHOP.get())) y = Math.max(y, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, by.getX(), by.getZ()));
        for (ItemStack s : left) {
            ItemEntity e = new ItemEntity(level, by.getX() + 0.5, y, by.getZ() + 0.5, s, 0, 0.1, 0);
            e.setUnlimitedLifetime();
            level.addFreshEntity(e);
        }
        tell(server, town, "civ.vehicles.wreck.home", w.name());
    }

    private static boolean mayOpen(ServerPlayer p, Wreck w) {
        UUID town = VehicleSavedData.get(p.server).townOfWreck(w.id).orElse(null), own = RivalCities.townOf(p.server, p.getUUID()).map(Town::id).orElse(null);
        if (town == null || own == null) return false;
        return WreckRules.mayOpen(town.equals(own), !own.equals(town) && TownWars.between(p.server, own, town).isPresent(), now(p.server) - w.since);
    }

    /** Opens a wreck for whoever may take from it. */
    static void open(ServerPlayer p, WreckEntity e) {
        VehicleSavedData data = VehicleSavedData.get(p.server);
        Wreck w = data.wreck(e.getUUID()).orElse(null);
        UUID town = w == null ? null : data.townOfWreck(w.id).orElse(null);
        if (town == null) return;
        UUID own = RivalCities.townOf(p.server, p.getUUID()).map(Town::id).orElse(null);
        long age = now(p.server) - w.since;
        boolean war = own != null && !own.equals(town) && TownWars.between(p.server, own, town).isPresent();
        if (!mayOpen(p, w)) {
            if (war) Notify.bar(p, Notify.Tone.NOTE, "civ.vehicles.wreck.wait", (WreckRules.ENEMY_WAITS - age + 1199) / 1200);
            else Notify.bar(p, Notify.Tone.DANGER, "civ.vehicles.wreck.theirs");
            return;
        }
        if (p.server.getPlayerList().getPlayers().stream().noneMatch(o -> o.containerMenu instanceof Hold h && h.of == w)) w.moveUp();
        p.openMenu(new SimpleMenuProvider((id, inv, who) -> new Hold(id, inv, w, e), e.getCustomName()));
        Notify.bar(p, Notify.Tone.NOTE, "civ.vehicles.wreck.stays", WreckRules.daysLeft(w.until, now(p.server)));
    }

    /** What is in a wreck: it can be taken out and nothing put in, or a wreck would be a free cart home. */
    private static final class Hold extends ChestMenu {
        final Wreck of;
        private final WreckEntity at;

        Hold(int id, net.minecraft.world.entity.player.Inventory inv, Wreck w, WreckEntity at) {
            super(MenuType.GENERIC_9x6, id, inv, w.hold, Wreck.ROWS);
            this.of = w;
            this.at = at;
        }

        @Override
        protected Slot addSlot(Slot s) {
            if (s.container instanceof net.minecraft.world.entity.player.Inventory) return super.addSlot(s);
            return super.addSlot(new Slot(s.container, s.getContainerSlot(), s.x, s.y) {
                @Override
                public boolean mayPlace(ItemStack stack) {
                    return false;
                }
            });
        }

        @Override
        public ItemStack quickMoveStack(Player p, int slot) {
            return slot < Wreck.SHOWN ? super.quickMoveStack(p, slot) : ItemStack.EMPTY;
        }

        @Override
        public boolean stillValid(Player p) {
            return !at.isRemoved() && p.distanceToSqr(at) < REACH * REACH && (!(p instanceof ServerPlayer sp) || mayOpen(sp, of));
        }
    }

    /** The wrecks of a player's town in the world they are in. */
    public static List<Mark> near(ServerPlayer p) {
        return RivalCities.townOf(p.server, p.getUUID()).map(t -> marks(p.server, t.id(), p.level().dimension().location().toString())).orElse(List.of());
    }

    /** How many days the wreck of one of the town's lost vehicles stays; 0 where there is none. */
    static int daysLeft(MinecraftServer server, UUID town, UUID vehicle) {
        return VehicleSavedData.get(server).wrecks(town).stream().filter(w -> w.vehicle.equals(vehicle)).findFirst().map(w -> WreckRules.daysLeft(w.until, now(server))).orElse(0);
    }

    /** One of a town's wrecks, for a map: where, its name and how many days it stays. */
    public record Mark(String name, BlockPos pos, int days) {}

    /** A town's wrecks in one world. */
    public static List<Mark> marks(MinecraftServer server, UUID town, String dim) {
        return VehicleSavedData.get(server).wrecks(town).stream().filter(w -> w.at.dimension().location().toString().equals(dim))
                .map(w -> new Mark(w.name(), w.at.pos(), WreckRules.daysLeft(w.until, now(server)))).toList();
    }

    private static void tell(MinecraftServer server, UUID town, String key, Object... args) {
        TownSavedData.get(server).get(town).ifPresent(t -> Notify.newsAll(server, RivalCities.members(server, t), Notify.Tone.NEWS, key, args));
    }

    // ---- for tests ---------------------------------------------------------------------------------------------

    public static void forTestsLook(MinecraftServer server) {
        look(server);
    }

    public static void forTestsForget(MinecraftServer server, UUID town) {
        VehicleSavedData data = VehicleSavedData.get(server);
        for (Wreck w : data.wrecks(town)) {
            data.removeWreck(w.id);
            discard(server, w);
        }
    }

    /** Has the time of every wreck of a town be up. */
    public static void forTestsExpire(MinecraftServer server, UUID town) {
        VehicleSavedData data = VehicleSavedData.get(server);
        for (Wreck w : data.wrecks(town)) {
            data.removeWreck(w.id);
            data.addWreck(town, new Wreck(w.id, w.vehicle, w.code, w.at, w.y, w.yaw, w.since, 0, w.home, w.items()));
        }
        look(server);
    }

    /** Everything in a town's wrecks. */
    public static List<ItemStack> forTestsHeld(MinecraftServer server, UUID town) {
        return VehicleSavedData.get(server).wrecks(town).stream().flatMap(w -> w.items().stream()).toList();
    }
}
