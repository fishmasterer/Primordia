package dev.primordia.neoforge.civ.rival;

import dev.primordia.core.civ.rival.ConquestRules;
import dev.primordia.neoforge.Primordia;
import dev.primordia.core.civ.Town;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.progress.Crowns;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The King of the world: whoever leads the town that won the conquest ({@link ConquestTowns}). They have a crown, a title and a monument
 * for the capital, and nothing that makes anyone stronger. Another leader of that town has the crown and the title from then on.
 */
public final class WorldKing {
    private WorldKing() {}

    static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(Primordia.MODID);
    static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(Primordia.MODID);

    public static final DeferredBlock<WorldMonumentBlock> MONUMENT = BLOCKS.register("world_monument", () -> new WorldMonumentBlock(
            BlockBehaviour.Properties.of().mapColor(MapColor.GOLD).strength(3f, 1200f).sound(SoundType.STONE).lightLevel(s -> 10).noOcclusion()));
    public static final DeferredItem<BlockItem> MONUMENT_ITEM = ITEMS.register("world_monument", () -> new BlockItem(MONUMENT.get(), new Item.Properties().stacksTo(1)));

    /** Who was shown as King of the world when last looked. */
    private static final ServerScoped<Set<UUID>> SHOWN = ServerScoped.perPlayer(ConcurrentHashMap::newKeySet); // memory-only: they are named again as they log in

    public static void registerBlocks(IEventBus modBus) {
        BLOCKS.register(modBus);
        ITEMS.register(modBus);
    }

    static void register() {
        WorldClock.everyPlayer(40, WorldKing::tick);
    }

    /** The town that won, while it stands. */
    static Optional<Town> town(MinecraftServer server) {
        return Conquest.state(server).winner().flatMap(TownSavedData.get(server)::get);
    }

    public static boolean is(ServerPlayer p) {
        return town(p.server).filter(t -> t.leader().equals(p.getUUID())).isPresent();
    }

    /** Whether they are, and wear the crown. */
    public static boolean crowned(ServerPlayer p) {
        return is(p) && !Conquest.state(p.server).honours().bare();
    }

    /** Another may lead the town by now, and a king who was away when it was won has the monument yet to come. */
    private static void tick(ServerPlayer p) {
        boolean king = is(p);
        if (king ? SHOWN.get().add(p.getUUID()) : SHOWN.get().remove(p.getUUID())) Crowns.named(p);
        ConquestRules.Honours h = Conquest.state(p.server).honours();
        if (!king || h.monument()) return;
        Conquest.Data.get(p.server).update(c -> c.with(new ConquestRules.Honours(true, h.bare())));
        ItemStack monument = new ItemStack(MONUMENT_ITEM.get());
        if (!p.getInventory().add(monument)) p.drop(monument, false);
        Notify.event(p, "town", "civ.conquest.monument");
    }

    /** The monument was used: it says who holds the world, and the king puts the crown on or takes it off. */
    static void used(ServerPlayer p) {
        Optional<Town> t = town(p.server);
        ConquestRules.Conquest c = Conquest.state(p.server);
        if (t.isEmpty()) Notify.news(p, Notify.Tone.PLAIN, "civ.conquest.monument.nobody");
        else if (is(p)) {
            ConquestRules.Honours h = c.honours();
            Conquest.Data.get(p.server).update(x -> x.with(new ConquestRules.Honours(h.monument(), !h.bare())));
            Crowns.named(p);
            Notify.news(p, Notify.Tone.PLAIN, h.bare() ? "civ.conquest.monument.on" : "civ.conquest.monument.off");
        } else Notify.news(p, Notify.Tone.PLAIN, "civ.conquest.monument.says", t.get().name(), c.won());
    }

    public static void forTestsTick(ServerPlayer p) { tick(p); }

    public static void forTestsUse(ServerPlayer p) { used(p); }
}
