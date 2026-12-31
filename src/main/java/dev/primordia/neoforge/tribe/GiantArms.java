package dev.primordia.neoforge.tribe;

import dev.primordia.core.tribe.KinBlows;
import dev.primordia.core.tribe.KinStory;
import dev.primordia.core.tribe.Tribe;
import dev.primordia.core.tribe.TribeCombatRules;
import dev.primordia.core.tribe.TribeGear;
import dev.primordia.core.tribe.TribeWork;
import dev.primordia.core.tribe.Weapon;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.weapon.GiantBones;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

/**
 * A tribe's champion: the one hunter or guard whose club, axe or spear is bound with a giant's bone (docs/giant-bone.md). The chief gives it
 * the bone by hand. What only that weapon does then reaches every foe round it ({@link KinBlows#GIANT_RANGE}). The bone is never lost: it
 * comes back when another becomes champion, and lies where its champion fell.
 */
public final class GiantArms {
    private GiantArms() {}

    private static final int EVERY = 200;

    public static void register() {
        NeoForge.EVENT_BUS.addListener((PlayerInteractEvent.EntityInteract e) -> {
            if (e.getHand() != InteractionHand.MAIN_HAND || !(e.getTarget() instanceof CreatureEntity c) || !c.isAlive() || !e.getItemStack().is(GiantBones.ITEM.get())
                    || !(e.getEntity() instanceof ServerPlayer p)) return;
            Tribe t = TribeRoles.tribeOf(c).filter(x -> TribeRoles.mayCommand(p, x)).orElse(null);
            if (t == null) return;
            e.setCanceled(true);
            e.setCancellationResult(InteractionResult.SUCCESS);
            give(p, t, c, e.getItemStack());
        });
        NeoForge.EVENT_BUS.addListener(net.neoforged.bus.api.EventPriority.LOWEST, (LivingDeathEvent e) -> {
            if (e.getEntity() instanceof CreatureEntity c && c.getServer() != null) TribeSavedData.get(c.getServer()).all().stream()
                    .filter(t -> TribeRoles.work(c.getServer(), t).gear().champion(c.getUUID())).findFirst().ifPresent(t -> c.spawnAtLocation(takeBack(c.getServer(), t)));
        });
        WorldClock.every(EVERY, server -> TribeSavedData.get(server).all().forEach(t -> left(server, t)));
    }

    /** Whether it holds a weapon of a giant's bone now. */
    static boolean carries(CreatureEntity c) { return Weapon.ofTool(c.tribeTool()).filter(w -> w.giantTool().equals(c.tribeTool())).isPresent(); }

    /** Its weapon's trick took in everyone round it. */
    static void shown(CreatureEntity c) { GiantBones.shown(c, KinBlows.GIANT_RANGE); }

    /** {@code c} becomes the champion, for one bone out of {@code held}. Whoever was gives theirs back. */
    public static boolean give(ServerPlayer p, Tribe t, CreatureEntity c, ItemStack held) {
        TribeWork w = TribeRoles.work(p.server, t);
        String no = w.gear().champion(c.getUUID()) ? "already" : c.isBaby() || !TribeCombatRules.fighter(TribeRoles.roleOf(t, c.getUUID())) ? "fighter"
                : TribeTools.owns(p.server, t).isEmpty() ? "armoury" : "";
        if (!no.isEmpty()) {
            Notify.bar(p, Notify.Tone.NOTE, "tribe.champion.no." + no, c.getDisplayName());
            return false;
        }
        String giant = whose(held);
        if (w.gear().champion().isPresent()) p.getInventory().placeItemBackInInventory(takeBack(p.server, t));
        if (!p.hasInfiniteMaterials()) held.shrink(1);
        set(p.server, t, new TribeGear.Champion(c.getUUID(), giant));
        TribeRoles.recheck(p.server, t);
        KinStories.tell(p.server, c.getUUID(), KinStory.Kind.GIANT_WEAPON, giant);
        p.serverLevel().playSound(null, c.blockPosition(), PrimordiaSounds.GOAL_COMPLETE.get(), SoundSource.PLAYERS, 1, .8f);
        Notify.event(p, "tribe", "tribe.champion.now", c.getDisplayName());
        return true;
    }

    /** The giant a bone came from, as its tooltip has it. */
    private static String whose(ItemStack bone) {
        var lore = bone.get(DataComponents.LORE);
        return lore != null && !lore.lines().isEmpty() && lore.lines().getFirst().getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents x && x.getArgs().length == 1
                ? String.valueOf(x.getArgs()[0] instanceof net.minecraft.network.chat.Component n ? n.getString() : x.getArgs()[0]) : "";
    }

    private static void set(MinecraftServer server, Tribe t, TribeGear.Champion c) {
        TribeWorkData data = TribeWorkData.get(server);
        TribeWork w = data.of(t);
        data.put(w.withGear(w.gear().withChampion(c)));
    }

    /** The tribe has no champion now, and this is their bone. */
    private static ItemStack takeBack(MinecraftServer server, Tribe t) {
        String giant = TribeRoles.work(server, t).gear().champion().map(TribeGear.Champion::giant).orElse("");
        set(server, t, null);
        return GiantBones.of(giant);
    }

    /** A champion who is of the tribe no more leaves the bone at its Totem. */
    public static void left(MinecraftServer server, Tribe t) {
        var champion = TribeRoles.work(server, t).gear().champion();
        ServerLevel level = Tribes.levelOf(server, t);
        if (champion.isEmpty() || t.find(champion.get().member()).isPresent() || level == null || !level.isLoaded(Tribes.totemPos(t))) return;
        var at = Tribes.totemPos(t);
        level.addFreshEntity(new ItemEntity(level, at.getX() + .5, at.getY() + 1.5, at.getZ() + 1.5, takeBack(server, t)));
    }
}
