package dev.primordia.neoforge.civ.field;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.logging.LogUtils;
import dev.primordia.core.field.FieldLand;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import dev.primordia.neoforge.worldgen.RuntimePlanets;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.BoatItem;
import net.minecraft.world.item.BucketItem;
import net.minecraft.world.item.FireworkRocketItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.PlaceOnWaterBlockItem;
import net.minecraft.world.item.SpawnEggItem;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.TriState;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.EntityTeleportEvent;
import net.neoforged.neoforge.event.entity.EntityTravelToDimensionEvent;
import net.neoforged.neoforge.event.entity.item.ItemTossEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.slf4j.Logger;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

/**
 * What a battlefield never does to anyone (docs/battlefields.md): kill them, take their things, or keep them. And the
 * operators' command to go and look at one, the only way there yet.
 */
public final class FieldGuard {
    private FieldGuard() {}

    private static final Logger LOG = LogUtils.getLogger();
    private static final ServerScoped<Set<UUID>> stranded = ServerScoped.perPlayer(HashSet::new); // memory-only: players logging in on a battlefield, for one tick

    public static void register(IEventBus bus) {
        FieldTrip.register(bus);
        IEventBus game = NeoForge.EVENT_BUS;
        game.addListener((ServerTickEvent.Post e) -> Fields.tick(e.getServer()));
        game.addListener(FieldGuard::commands);
        // Logging out leaves the battle. Where to go back to stays with the player, for when they log in.
        game.addListener((PlayerEvent.PlayerLoggedOutEvent e) -> {
            if (!(e.getEntity() instanceof ServerPlayer p)) return;
            if (p.level() instanceof FieldLevel field) Fields.bringBelongings(p, field); // before their file is saved
            Fields.gone(p);
        });
        game.addListener((PlayerEvent.LoadFromFile e) -> {
            if (e.getEntity() instanceof ServerPlayer p && FieldLevel.is(RuntimePlanets.savedDimension(p, e.getPlayerDirectory()))) stranded.get().add(p.getUUID());
        });
        game.addListener((PlayerEvent.PlayerLoggedInEvent e) -> {
            if (!(e.getEntity() instanceof ServerPlayer p)) return;
            if (stranded.get().remove(p.getUUID()) || p.level() instanceof FieldLevel) FieldTrip.back(p);
            else FieldTrip.forget(p);
        });
        // The only way in is a battle. Any way out is leaving it.
        game.addListener((EntityTravelToDimensionEvent e) -> {
            if (FieldLevel.is(e.getDimension()) && !(e.getEntity() instanceof ServerPlayer p && Fields.moving(p.getUUID()))) e.setCanceled(true);
        });
        game.addListener((PlayerEvent.PlayerChangedDimensionEvent e) -> {
            if (!FieldLevel.is(e.getFrom()) || !(e.getEntity() instanceof ServerPlayer p)) return;
            ServerLevel field = p.server.getLevel(e.getFrom());
            if (field != null) Fields.bringBelongings(p, field);
            Fields.gone(p);
            FieldTrip.forget(p);
        });
        game.addListener((EntityTeleportEvent.EnderPearl e) -> {
            if (e.getPlayer().level() != e.getPearlEntity().level() && (on(e.getPlayer().level()) || on(e.getPearlEntity().level()))) e.setCanceled(true);
        });

        game.addListener(EventPriority.HIGHEST, FieldGuard::dying);
        game.addListener((LivingIncomingDamageEvent e) -> {
            if (e.getEntity() instanceof ServerPlayer p && on(p.level()) && Fields.phase(p).orElse(null) != Fields.Phase.FOUGHT) e.setCanceled(true);
        });
        game.addListener((ItemTossEvent e) -> {
            if (!(e.getPlayer() instanceof ServerPlayer p) || !on(p.level())) return;
            e.setCanceled(true);
            giveBack(p, e.getEntity().getItem());
        });
        game.addListener((EntityJoinLevelEvent e) -> {
            if (!(e.getLevel() instanceof FieldLevel field)) return;
            if (e.getEntity() instanceof ItemEntity item && !e.loadedFromDisk()) {
                e.setCanceled(true);
                dropped(field, item);
            } else if (e.loadedFromDisk() || e.getEntity() instanceof ExperienceOrb) e.setCanceled(true);
        });
        // The ground can't change (FieldLevel). These keep what is held from being used up on it.
        game.addListener((BlockEvent.BreakEvent e) -> {
            if (e.getLevel() instanceof FieldLevel) e.setCanceled(true);
        });
        game.addListener((PlayerInteractEvent.RightClickBlock e) -> {
            if (!on(e.getLevel())) return;
            e.setUseBlock(TriState.FALSE);
            e.setUseItem(TriState.FALSE);
        });
        game.addListener((PlayerInteractEvent.RightClickItem e) -> {
            Item i = e.getItemStack().getItem();
            if (on(e.getLevel()) && (i instanceof BoatItem || i instanceof BucketItem || i instanceof SpawnEggItem || i instanceof PlaceOnWaterBlockItem || i instanceof FireworkRocketItem)) e.setCanceled(true);
        });
    }

    /** Whether a level is a battle world, on either side. */
    private static boolean on(net.minecraft.world.level.Level level) {
        return FieldLevel.is(level.dimension());
    }

    /** Nobody dies here: whoever would is stood up again behind their own line. */
    private static void dying(LivingDeathEvent e) {
        if (!(e.getEntity() instanceof ServerPlayer p) || !on(p.level())) return;
        e.setCanceled(true);
        p.setHealth(p.getMaxHealth());
        p.clearFire();
        p.setAirSupply(p.getMaxAirSupply());
        p.removeAllEffects();
        Fields.toZone(p);
        Notify.bar(p, Notify.Tone.NOTE, "civ.battlefield.fell");
    }

    /** Back into their pack, or if it is full, on the ground where they came from. */
    static void giveBack(ServerPlayer p, ItemStack stack) {
        p.getInventory().add(stack);
        if (stack.isEmpty()) return;
        FieldTrip trip = FieldTrip.of(p).orElse(null);
        ServerLevel to = trip == null ? null : trip.level(p).orElse(null);
        if (to != null) to.addFreshEntity(new ItemEntity(to, trip.x(), trip.y(), trip.z(), stack.copyAndClear()));
        else {
            ItemStack left = p.getEnderChestInventory().addItem(stack);
            if (!left.isEmpty()) LOG.warn("Primordia found no room for {} that {} had on a battlefield", left, p.getScoreboardName());
        }
    }

    /** Something was dropped by other means than throwing it away. Nothing may lie here, so whoever dropped it, or the nearest player, has it. */
    private static void dropped(FieldLevel field, ItemEntity item) {
        if (item.getItem().isEmpty()) return;
        ServerPlayer to = item.getOwner() instanceof ServerPlayer owner && owner.level() == field ? owner : null;
        if (to == null) for (ServerPlayer p : field.players())
            if (!p.isSpectator() && (to == null || p.distanceToSqr(item) < to.distanceToSqr(item))) to = p;
        if (to != null) giveBack(to, item.getItem().copyAndClear());
    }

    /** {@code /primordia battlefield visit [land]} and {@code leave}. */
    private static void commands(RegisterCommandsEvent e) {
        e.getDispatcher().register(Commands.literal("primordia").requires(s -> s.hasPermission(2)).then(Commands.literal("battlefield")
                .then(Commands.literal("visit").executes(c -> visit(c.getSource().getPlayerOrException(), null))
                        .then(Commands.argument("land", StringArgumentType.word())
                                .suggests((c, b) -> SharedSuggestionProvider.suggest(Arrays.stream(FieldLand.values()).map(FieldLand::id), b))
                                .executes(c -> {
                                    String name = StringArgumentType.getString(c, "land").toLowerCase(Locale.ROOT);
                                    ServerPlayer p = c.getSource().getPlayerOrException();
                                    FieldLand land = Arrays.stream(FieldLand.values()).filter(l -> l.id().equals(name)).findFirst().orElse(null);
                                    if (land != null) return visit(p, land);
                                    Notify.bar(p, Notify.Tone.NOTE, "civ.battlefield.no_land");
                                    return 0;
                                })))
                .then(Commands.literal("leave").executes(c -> {
                    ServerPlayer p = c.getSource().getPlayerOrException();
                    boolean left = Fields.leave(p);
                    Notify.bar(p, Notify.Tone.NOTE, left ? "civ.battlefield.left" : "civ.battlefield.not_on");
                    return left ? 1 : 0;
                }))));
    }

    private static int visit(ServerPlayer p, @javax.annotation.Nullable FieldLand land) {
        Fields.Answer a = Fields.visit(p, land);
        Notify.bar(p, a == Fields.Answer.COMING ? Notify.Tone.HINT : Notify.Tone.NOTE, a.key());
        return a == Fields.Answer.COMING ? 1 : 0;
    }
}
