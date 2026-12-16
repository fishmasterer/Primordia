package dev.primordia.neoforge.entity;

import dev.primordia.core.companion.Bond;
import net.minecraft.ChatFormatting;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.Containers;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;

/**
 * The bond between a player and each pack member (0.13.0), inspired by ARK's imprinting: grooming, favourite
 * food, care requests and hunting together raise it; a higher bond means more health and attack, a longer revive
 * window, a bigger pouch and, at Devoted, getting back up alone once a day. The numbers live in {@link Bond}.
 */
public final class Bonds {
    private Bonds() {}

    /** How close the owner must be for time together, wants and shared hunts. */
    public static final double NEAR = 16;

    public static void register() {
        NeoForge.EVENT_BUS.addListener(Bonds::onDeath);
    }

    // ---- interactions -----------------------------------------------------------------------------------

    public static void groom(CreatureEntity c, ServerPlayer p) {
        long now = c.level().getGameTime();
        if (!c.bond.canGroom(now)) {
            long secs = (c.bond.groomWait(now) + 19) / 20;
            p.displayClientMessage(Component.literal(c.getName().getString() + " was groomed recently (again in "
                    + (secs >= 60 ? (secs + 59) / 60 + " min" : secs + " s") + ")."), true);
            c.playSound(SoundEvents.WOLF_SHAKE, 0.4f, 1.3f);
            return;
        }
        Bond.Want want = c.bond.want();
        int gained = c.bond.groom(now);
        c.level().broadcastEntityEvent(c, (byte) 7); // hearts
        c.playSound(SoundEvents.CAT_PURREOW, 0.8f, 0.8f + c.getRandom().nextFloat() * 0.3f);
        if (c.level() instanceof ServerLevel sl) sl.sendParticles(ParticleTypes.HAPPY_VILLAGER, c.getX(), c.getY() + c.getBbHeight() * 0.7, c.getZ(), 6, 0.4, 0.3, 0.4, 0);
        after(c, p, gained, "Groomed " + c.getName().getString(), want == Bond.Want.GROOM && c.bond.want() == null);
    }

    /** The owner fed it (call before the stack is used up). */
    public static void fed(CreatureEntity c, ServerPlayer p, ItemStack stack) {
        Bond.Want want = c.bond.want();
        int gained = c.bond.fed(BuiltInRegistries.ITEM.getKey(stack.getItem()).toString(), c.level().getGameTime());
        boolean fav = c.bond.favourite().equals(BuiltInRegistries.ITEM.getKey(stack.getItem()).toString());
        after(c, p, gained, fav ? c.getName().getString() + " loves that" : "Fed " + c.getName().getString(),
                want == Bond.Want.FAVOURITE && c.bond.want() == null);
    }

    public static void openPouch(CreatureEntity c, ServerPlayer p) {
        int rows = c.bond.pouchSlots() / 9;
        p.openMenu(new SimpleMenuProvider((id, inv, pl) -> new ChestMenu(rows == 2 ? MenuType.GENERIC_9x2 : MenuType.GENERIC_9x1,
                id, inv, c.pouch, rows), Component.literal(c.getName().getString() + "'s pouch")));
        c.playSound(SoundEvents.BUNDLE_DROP_CONTENTS, 0.6f, 1.0f);
    }

    public static void dropPouch(CreatureEntity c) {
        Containers.dropContents(c.level(), c, c.pouch);
    }

    /** A Devoted companion's daily second wind. */
    static void selfRevive(CreatureEntity c) {
        c.standUp();
        c.playSound(SoundEvents.PLAYER_LEVELUP, 0.6f, 1.4f);
        if (c.getOwner() instanceof ServerPlayer o) o.sendSystemMessage(Component.literal(c.getName().getString()
                + " got back up on its own. Its devotion carries it once a day.").withStyle(ChatFormatting.LIGHT_PURPLE));
    }

    // ---- over time ----------------------------------------------------------------------------------------

    public static void tick(CreatureEntity c, int ticks) {
        if (c.isDowned() || c.genome().isEmpty()) return;
        ServerPlayer owner = c.getOwner() instanceof ServerPlayer o && o.level() == c.level() && o.isAlive() ? o : null;
        boolean near = owner != null && c.distanceToSqr(owner) < NEAR * NEAR;
        long now = c.level().getGameTime();
        if (c.bond.favourite().isEmpty()) {
            var choices = Bond.favouriteChoices(c.diet());
            if (!choices.isEmpty()) {
                c.bond.setFavourite(choices.get(c.getRandom().nextInt(choices.size())));
                if (owner != null) owner.sendSystemMessage(Component.literal(c.getName().getString() + "'s favourite food is "
                        + itemName(c.bond.favourite()) + ". Right-click it with an empty hand to groom it, or sneak to open its pouch.")
                        .withStyle(ChatFormatting.GRAY));
            }
        }
        int before = c.bond.value();
        Bond.Tier tier = c.bond.tier();
        c.bond.passTime(now, ticks, near);
        if (c.bond.value() != before) changed(c, owner, tier);
        Bond.Want started = c.bond.updateWant(now, near, new java.util.Random(c.getRandom().nextLong()));
        if (started != null && owner != null) {
            owner.sendSystemMessage(Component.literal(c.getName().getString() + " " + started.describe(itemName(c.bond.favourite()))
                    + ". Answer within " + Bond.WANT_WINDOW_TICKS / 1200 + " minutes for a bigger bond.").withStyle(ChatFormatting.LIGHT_PURPLE));
            c.playSound(SoundEvents.FOX_SNIFF, 1.0f, 1.2f);
        }
        if (c.bond.want() != null && c.tickCount % 60 < ticks && c.level() instanceof ServerLevel sl) {
            sl.sendParticles(ParticleTypes.NOTE, c.getX(), c.getY() + c.getBbHeight() + 0.4, c.getZ(), 1, 0, 0, 0, 0.5);
        }
    }

    /** Any kill by the owner or one of their creatures counts as a shared hunt for every pack member close to the owner. */
    private static void onDeath(LivingDeathEvent e) {
        LivingEntity victim = e.getEntity();
        if (victim.level().isClientSide || victim instanceof Player) return;
        Entity killer = e.getSource().getEntity();
        ServerPlayer owner = killer instanceof ServerPlayer sp ? sp
                : killer instanceof CreatureEntity ce && ce.getOwner() instanceof ServerPlayer o ? o : null;
        if (owner == null || (victim instanceof CreatureEntity vc && vc.isTame())) return;
        long now = victim.level().getGameTime();
        for (CreatureEntity c : owner.serverLevel().getEntitiesOfClass(CreatureEntity.class, owner.getBoundingBox().inflate(NEAR),
                c -> c.isAlive() && !c.isDowned() && c.isTame() && c.isOwnedBy(owner))) {
            Bond.Want want = c.bond.want();
            int gained = c.bond.killedWithOwner(now);
            if (gained > 0 && want == Bond.Want.HUNT && c.bond.want() == null) after(c, owner, gained, c.getName().getString() + " enjoyed the hunt", true);
            else if (gained > 0) changed(c, owner, Bond.Tier.of(c.bond.value() - gained));
        }
    }

    // ---- shared -------------------------------------------------------------------------------------------

    private static void after(CreatureEntity c, ServerPlayer p, int gained, String what, boolean answered) {
        Bond.Tier before = Bond.Tier.of(c.bond.value() - gained);
        String tail = gained > 0 ? " (+" + gained + " bond, " + c.bond.value() + "/" + Bond.MAX + ")" : "";
        p.displayClientMessage(Component.literal(what + tail + (answered ? ". Request answered!" : ".")), true);
        if (answered) c.playSound(SoundEvents.PLAYER_LEVELUP, 0.5f, 1.6f);
        changed(c, p, before);
    }

    private static void changed(CreatureEntity c, ServerPlayer p, Bond.Tier before) {
        c.applyBond();
        Bond.Tier now = c.bond.tier();
        if (now == before || p == null) return;
        p.sendSystemMessage(Component.literal(c.getName().getString() + " is now " + now.title() + " (bond " + c.bond.value()
                + "). " + perk(now)).withStyle(ChatFormatting.GOLD));
        c.playSound(SoundEvents.PLAYER_LEVELUP, 0.8f, 1.0f);
    }

    /** What a tier newly gives, for the tier-up message. */
    public static String perk(Bond.Tier t) {
        return switch (t) {
            case WARY -> "";
            case FAMILIAR -> "It grows stronger as your bond grows.";
            case TRUSTED -> "It holds on longer when downed.";
            case LOYAL -> "Its pouch has a second row.";
            case DEVOTED -> "Once a day it gets back up by itself instead of dying.";
        };
    }

    static String itemName(String id) {
        if (id.isEmpty()) return "food";
        var item = BuiltInRegistries.ITEM.get(ResourceLocation.parse(id));
        return new ItemStack(item).getHoverName().getString();
    }

    // ---- saving -------------------------------------------------------------------------------------------

    static void save(CreatureEntity c, CompoundTag tag, HolderLookup.Provider reg) {
        CompoundTag b = new CompoundTag();
        b.putLongArray("Times", c.bond.saveTimes());
        b.putString("Want", c.bond.wantId());
        b.putString("Favourite", c.bond.favourite());
        b.put("Pouch", c.pouch.createTag(reg));
        tag.put("PrimordiaBond", b);
    }

    static void load(CreatureEntity c, CompoundTag tag, HolderLookup.Provider reg) {
        if (!tag.contains("PrimordiaBond", Tag.TAG_COMPOUND)) return;
        CompoundTag b = tag.getCompound("PrimordiaBond");
        c.bond.load(b.getLongArray("Times"), b.getString("Want"), b.getString("Favourite"));
        c.pouch.fromTag(b.getList("Pouch", Tag.TAG_COMPOUND), reg);
        c.applyBond();
    }
}
