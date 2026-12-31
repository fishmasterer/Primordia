package dev.primordia.neoforge.arena;

import com.mojang.brigadier.arguments.StringArgumentType;
import dev.primordia.core.arena.ArenaLand;
import dev.primordia.neoforge.civ.field.FieldGuard;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.vehicle.VehicleEntity;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.BoatItem;
import net.minecraft.world.item.BucketItem;
import net.minecraft.world.item.FireworkRocketItem;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.PlaceOnWaterBlockItem;
import net.minecraft.world.item.PotionItem;
import net.minecraft.world.item.ProjectileWeaponItem;
import net.minecraft.world.item.SpawnEggItem;
import net.minecraft.world.item.ThrowablePotionItem;
import net.minecraft.world.item.component.ChargedProjectiles;
import net.minecraft.world.item.component.SuspiciousStewEffects;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.TriState;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.EntityTeleportEvent;
import net.neoforged.neoforge.event.entity.EntityTravelToDimensionEvent;
import net.neoforged.neoforge.event.entity.ProjectileImpactEvent;
import net.neoforged.neoforge.event.entity.item.ItemTossEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingUseTotemEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.Arrays;
import java.util.Locale;

/**
 * What an arena never does to anyone, as {@code FieldGuard} for the battlefields: kill them, take their things, or keep them.
 * Who logs in there is brought back by that class, for both.
 */
public final class ArenaGuard {
    private ArenaGuard() {}

    public static void register() {
        IEventBus game = NeoForge.EVENT_BUS;
        game.addListener((ServerTickEvent.Post e) -> {
            Arenas.tick(e.getServer());
            Scenes.tick(e.getServer());
            Gates.tick(e.getServer());
        });
        Challenges.register();
        ArenaGear.register();
        Gates.register();
        TestFights.register();
        // Everyone is home before the world is saved.
        game.addListener(EventPriority.HIGHEST, (ServerStoppingEvent e) -> {
            Arenas.stop(e.getServer());
            Scenes.stop(e.getServer());
        });
        game.addListener(ArenaGuard::commands);
        // Before anyone else hears of it, so nobody logs out downed or with things left behind.
        game.addListener(EventPriority.HIGHEST, (PlayerEvent.PlayerLoggedOutEvent e) -> {
            if (!(e.getEntity() instanceof ServerPlayer p)) return;
            Arenas.loggedOut(p);
            Scenes.loggedOut(p);
        });
        // The only way in is a challenge. Any way out is leaving it.
        game.addListener((EntityTravelToDimensionEvent e) -> {
            if ((e.getDimension() == ArenaLevel.KEY || e.getDimension() == ArenaLevel.COLOSSEUM) && !(e.getEntity() instanceof ServerPlayer p && (Arenas.moving(p.getUUID()) || Scenes.moving(p.getUUID())))) e.setCanceled(true);
        });
        game.addListener((PlayerEvent.PlayerChangedDimensionEvent e) -> {
            if (e.getFrom() == ArenaLevel.KEY && e.getEntity() instanceof ServerPlayer p) Arenas.gone(p);
            if (e.getFrom() == ArenaLevel.COLOSSEUM && e.getEntity() instanceof ServerPlayer p) Scenes.gone(p);
        });
        game.addListener((EntityTeleportEvent.EnderPearl e) -> {
            if (e.getPlayer().level() != e.getPearlEntity().level() && (ArenaLevel.borrowed(e.getPlayer().level()) || ArenaLevel.borrowed(e.getPearlEntity().level()))) e.setCanceled(true);
        });

        game.addListener(EventPriority.HIGHEST, (LivingDeathEvent e) -> {
            if (e.getEntity() instanceof ServerPlayer p && ArenaLevel.is(p.level()) && Arenas.dying(p, e.getSource())) e.setCanceled(true);
            if (e.getEntity() instanceof ServerPlayer p && ArenaLevel.colosseum(p.level())) {
                e.setCanceled(true);
                Scenes.fell(p);
            }
        });
        game.addListener(EventPriority.HIGHEST, (LivingIncomingDamageEvent e) -> {
            if (ArenaLevel.is(e.getEntity().level()) && !Arenas.fighting(e.getEntity())) e.setCanceled(true);
            if (ArenaLevel.colosseum(e.getEntity().level()) && !Scenes.mayHurt(e.getEntity(), e.getSource().getEntity())) e.setCanceled(true);
        });
        game.addListener((ItemTossEvent e) -> {
            if (!(e.getPlayer() instanceof ServerPlayer p) || !ArenaLevel.borrowed(p.level())) return;
            e.setCanceled(true);
            if (TestFights.in(p)) p.getInventory().add(e.getEntity().getItem()); // they get all they came with anyway, and nothing may come out twice
            else FieldGuard.giveBack(p, e.getEntity().getItem());
        });
        game.addListener((EntityJoinLevelEvent e) -> {
            if (e.getLevel().isClientSide) return;
            if (!(e.getLevel() instanceof ArenaLevel arena)) {
                if (e.getEntity() instanceof CreatureEntity c) ArenaPacks.joined(c);
                return;
            }
            var it = e.getEntity();
            if (it instanceof ItemEntity item && !e.loadedFromDisk()) {
                e.setCanceled(true);
                if (!TestFights.in(item)) FieldGuard.dropped(arena, item);
            } else if (e.loadedFromDisk() || it instanceof ExperienceOrb
                    || !arena.placing() && (it instanceof Mob && (it instanceof CreatureEntity || !(it instanceof TamableAnimal)) || it instanceof FallingBlockEntity || it instanceof VehicleEntity)) e.setCanceled(true);
        });

        game.addListener(EventPriority.HIGHEST, (PlayerInteractEvent.EntityInteract e) -> {
            if (!(e.getTarget() instanceof CreatureEntity c) || !(e.getEntity() instanceof ServerPlayer p) || !c.arenaCopy()) return;
            e.setCanceled(true);
            e.setCancellationResult(InteractionResult.SUCCESS);
            c.tendCopy(p, e.getHand());
        });
        game.addListener(EventPriority.HIGHEST, (PlayerInteractEvent.EntityInteract e) -> {
            if (e.getEntity() instanceof ServerPlayer p && Scenes.watches(p)) e.setCanceled(true);
        });
        // Nobody dies there, so nothing is spent on not dying.
        game.addListener((LivingUseTotemEvent e) -> {
            if (ArenaLevel.borrowed(e.getEntity().level())) e.setCanceled(true);
        });

        // The ground can't change (ArenaLevel). These keep what is held from being used up on it, and tell the arena's things.
        game.addListener((BlockEvent.BreakEvent e) -> {
            if (e.getLevel() instanceof ArenaLevel) e.setCanceled(true);
        });
        game.addListener((PlayerInteractEvent.LeftClickBlock e) -> {
            if (e.getAction() == PlayerInteractEvent.LeftClickBlock.Action.START && e.getEntity() instanceof ServerPlayer p) Arenas.struck(p.level(), p, e.getPos());
        });
        game.addListener((ProjectileImpactEvent e) -> {
            if (e.getProjectile().isOnFire()) Arenas.burned(e.getProjectile().level(), e.getRayTraceResult().getLocation());
            if (e.getRayTraceResult() instanceof BlockHitResult hit) Arenas.struck(e.getProjectile().level(), e.getProjectile().getOwner(), hit.getBlockPos());
        });
        game.addListener((PlayerInteractEvent.RightClickBlock e) -> {
            if (!ArenaLevel.borrowed(e.getLevel())) return;
            e.setUseBlock(TriState.FALSE);
            e.setUseItem(TriState.FALSE);
            if (e.getHand() != InteractionHand.MAIN_HAND || !(e.getEntity() instanceof ServerPlayer p) || !Arenas.used(p, e.getPos())) return;
            p.swing(InteractionHand.MAIN_HAND, true);
            e.setCanceled(true);
            e.setCancellationResult(InteractionResult.SUCCESS);
        });
        // A test gives everything back, so nothing that does its good outside the fight is used up in one.
        game.addListener(EventPriority.HIGHEST, (PlayerInteractEvent.RightClickItem e) -> {
            ItemStack s = e.getItemStack();
            if (s.getMaxStackSize() > 1 && !s.has(DataComponents.FOOD) && s.getItemHolder().unwrapKey().filter(k -> k.location().getNamespace().equals(dev.primordia.neoforge.Primordia.MODID)).isPresent()
                    && TestFights.in(e.getEntity())) e.setCanceled(true);
        });
        // Potions are left at the door: none is used up there for nothing.
        game.addListener(EventPriority.HIGHEST, (PlayerInteractEvent.RightClickItem e) -> {
            if (!ArenaLevel.is(e.getLevel()) || !potion(e.getEntity(), e.getItemStack())) return;
            e.setCanceled(true);
            if (e.getEntity() instanceof ServerPlayer p) Notify.bar(p, Notify.Tone.NOTE, "progress.arena.no_potions");
        });
        game.addListener((PlayerInteractEvent.RightClickItem e) -> {
            Item i = e.getItemStack().getItem();
            if (ArenaLevel.borrowed(e.getLevel()) && (e.getEntity() instanceof ServerPlayer p && Scenes.watches(p) || i instanceof BoatItem || i instanceof BucketItem || i instanceof SpawnEggItem || i instanceof PlaceOnWaterBlockItem || i instanceof FireworkRocketItem)) e.setCanceled(true);
        });
    }

    /** Whether using this would give anyone a potion's good: potions, food with one in it as a golden apple, and a bow with a tipped arrow. */
    static boolean potion(Player p, ItemStack s) {
        if (s.getItem() instanceof PotionItem || s.getItem() instanceof ThrowablePotionItem) return true;
        FoodProperties food = s.get(DataComponents.FOOD);
        if (food != null && food.effects().stream().anyMatch(x -> x.effect().getEffect().value().isBeneficial())) return true;
        if (s.getOrDefault(DataComponents.SUSPICIOUS_STEW_EFFECTS, SuspiciousStewEffects.EMPTY).effects().stream().anyMatch(x -> x.effect().value().isBeneficial())) return true;
        if (s.getOrDefault(DataComponents.CHARGED_PROJECTILES, ChargedProjectiles.EMPTY).contains(Items.TIPPED_ARROW)) return true;
        return s.getItem() instanceof ProjectileWeaponItem && !CrossbowItem.isCharged(s) && p.getProjectile(s).is(Items.TIPPED_ARROW);
    }

    /** {@code /primordia arena visit <land>} and {@code leave}, for operators to look at one with their pack. */
    private static void commands(RegisterCommandsEvent e) {
        e.getDispatcher().register(Commands.literal("primordia").requires(s -> s.hasPermission(2)).then(Commands.literal("arena")
                .then(Commands.literal("visit").then(Commands.argument("land", StringArgumentType.word())
                        .suggests((c, b) -> SharedSuggestionProvider.suggest(Arrays.stream(ArenaLand.values()).map(l -> l.design), b))
                        .executes(c -> {
                            ServerPlayer p = c.getSource().getPlayerOrException();
                            ArenaLand land = ArenaLand.of(StringArgumentType.getString(c, "land").toLowerCase(Locale.ROOT));
                            if (land == null) {
                                Notify.bar(p, Notify.Tone.NOTE, "progress.arena.no_land");
                                return 0;
                            }
                            Arenas.Answer a = Arenas.visit(p, land);
                            Notify.bar(p, a == Arenas.Answer.COMING ? Notify.Tone.HINT : Notify.Tone.NOTE, a.key());
                            return a == Arenas.Answer.COMING ? 1 : 0;
                        })))
                .then(Commands.literal("leave").executes(c -> {
                    ServerPlayer p = c.getSource().getPlayerOrException();
                    boolean left = Arenas.leave(p);
                    Notify.bar(p, Notify.Tone.NOTE, left ? "progress.arena.left" : "progress.arena.not_in");
                    return left ? 1 : 0;
                }))));
    }
}
