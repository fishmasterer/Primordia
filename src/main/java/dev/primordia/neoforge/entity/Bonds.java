package dev.primordia.neoforge.entity;

import dev.primordia.neoforge.Motes;
import dev.primordia.neoforge.util.Notify;

import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.core.companion.Bond;
import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Containers;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.ItemStack;

/**
 * The bond between a player and each pack member (0.13.0), from ARK's imprinting and Pokémon's affection:
 * grooming, favourite food, care requests and time together raise it; a higher bond means more health and attack
 * and a chance to hold on at 1 HP instead of going down. The numbers and sources live in {@link Bond}.
 */
public final class Bonds {
    private Bonds() {}

    /** How close the owner must be for time together and wants. */
    public static final double NEAR = 16;

    // ---- interactions -----------------------------------------------------------------------------------

    public static void groom(CreatureEntity c, ServerPlayer p) {
        long now = c.level().getGameTime();
        if (!c.bond.canGroom(now)) {
            long secs = (c.bond.groomWait(now) + 19) / 20;
            p.displayClientMessage(Notify.text("entity.bonds.was_groomed_recently_again", c.getName().getString(), (secs >= 60 ? (secs + 59) / 60 + " min" : secs + " s")), true);
            c.playSound(PrimordiaSounds.BOND_SHAKE.get(), 0.4f, 1.3f);
            return;
        }
        Bond.Want want = c.bond.want();
        int gained = c.bond.groom(now);
        c.level().broadcastEntityEvent(c, (byte) 7); // hearts
        c.playSound(PrimordiaSounds.BOND_PURR.get(), 0.8f, 0.8f + c.getRandom().nextFloat() * 0.3f);
        if (c.level() instanceof ServerLevel sl) sl.sendParticles(Motes.KIN.type(), c.getX(), c.getY() + c.getBbHeight() * 0.7, c.getZ(), 6, 0.4, 0.3, 0.4, 0);
        after(c, p, gained, "Groomed " + c.getName().getString(), want == Bond.Want.GROOM && c.bond.want() == null);
    }

    /** The owner fed it (call before the stack is used up). */
    public static void fed(CreatureEntity c, ServerPlayer p, ItemStack stack) {
        Bond.Want want = c.bond.want();
        int gained = c.bond.fed(BuiltInRegistries.ITEM.getKey(stack.getItem()).toString(), c.level().getGameTime());
        boolean fav = c.bond.favourite().equals(BuiltInRegistries.ITEM.getKey(stack.getItem()).toString());
        String fedLine = gained == 0 && c.bond.fullToday(c.level().getGameTime())
                ? c.getName().getString() + " has had its meals for today; come back tomorrow for more bond"
                : fav ? c.getName().getString() + " loves that" : "Fed " + c.getName().getString();
        after(c, p, gained, fedLine,
                want == Bond.Want.FAVOURITE && c.bond.want() == null);
    }

    public static void openPouch(CreatureEntity c, ServerPlayer p) {
        if (c.wearsBags()) // the pouch above, the saddlebags' open slots below (Palworld audit, idea 4)
            p.openMenu(new SimpleMenuProvider((id, inv, pl) -> new ChestMenu(MenuType.GENERIC_9x4, id, inv,
                    new net.minecraft.world.CompoundContainer(c.pouch, c.bags), 4),
                    Notify.text("entity.bonds.pouch_and_bags", c.getName().getString(), c.bagSlots())));
        else p.openMenu(new SimpleMenuProvider((id, inv, pl) -> new ChestMenu(MenuType.GENERIC_9x2, id, inv, c.pouch, 2),
                Notify.text("entity.bonds.pouch", c.getName().getString())));
        c.playSound(PrimordiaSounds.GOODS_DROP.get(), 0.6f, 1.0f);
    }

    public static void dropPouch(CreatureEntity c) {
        Containers.dropContents(c.level(), c, c.pouch);
    }

    /** It took a lethal hit and held on at 1 HP for you. */
    static void heldOn(CreatureEntity c) {
        c.playSound(PrimordiaSounds.REWARD_CHIME.get(), 0.6f, 1.4f);
        if (c.level() instanceof ServerLevel sl) sl.sendParticles(Motes.BOND.type(), c.getX(), c.getY() + c.getBbHeight(), c.getZ(), 4, 0.3, 0.2, 0.3, 0);
        if (c.getOwner() instanceof ServerPlayer o) Notify.bar(o, Notify.Tone.NEWS, "entity.bonds.toughed_out_so_wouldn", c.getName().getString());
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
                c.bond.tellFavourite = true;
            }
        }
        // Not while you are still being shown its name, or giving it one.
        if (c.bond.tellFavourite && owner != null && !c.impress().justWon(now)) {
            c.bond.tellFavourite = false;
            Notify.news(owner, Notify.Tone.NOTE, "entity.bonds.favourite_food_right_click", c.getName().getString(), itemName(c.bond.favourite()));
        }
        if (near && !c.impress().justWon(now)) BondGrowth.remind(c, owner);
        int before = c.bond.value();
        Bond.Tier tier = c.bond.tier();
        if (owner != null) c.bond.warmer = dev.primordia.neoforge.skill.PartySkills.gift(owner, dev.primordia.core.skill.Boon.BOND);
        c.bond.passTime(now, ticks, near);
        if (c.bond.value() != before) changed(c, owner, tier);
        Bond.Want wanted = c.bond.want();
        int walked = c.bond.walkedTo(c.getX(), c.getZ(), now);
        if (walked > 0 && owner != null) after(c, owner, walked, c.getName().getString() + " loved the walk", wanted == Bond.Want.WALK);
        Bond.Want started = c.bond.updateWant(now, near, new java.util.Random(c.getRandom().nextLong()), c.getX(), c.getZ());
        if (started != null && owner != null) {
            Notify.news(owner, Notify.Tone.NEWS, "entity.bonds.answer_within_minutes_for", c.getName().getString(), started.describe(itemName(c.bond.favourite())), Bond.WANT_WINDOW_TICKS / 1200);
            c.playSound(PrimordiaSounds.SCENT.get(), 1.0f, 1.2f);
        }
        if (c.bond.want() != null && c.tickCount % 60 < ticks && c.level() instanceof ServerLevel sl) {
            sl.sendParticles(Motes.NOTE.type(), c.getX(), c.getY() + c.getBbHeight() + 0.4, c.getZ(), 1, 0, 0, 0, 0.5);
        }
    }

    // ---- shared -------------------------------------------------------------------------------------------

    private static void after(CreatureEntity c, ServerPlayer p, int gained, String what, boolean answered) {
        Bond.Tier before = Bond.Tier.of(c.bond.value() - gained);
        String tail = gained > 0 ? " (+" + gained + " bond, " + c.bond.value() + "/" + Bond.MAX + ")" : "";
        p.displayClientMessage(Component.literal(what + tail + (answered ? ". Request answered!" : ".")), true);
        if (answered) c.playSound(PrimordiaSounds.REWARD_CHIME.get(), 0.5f, 1.6f);
        changed(c, p, before);
    }

    private static void changed(CreatureEntity c, ServerPlayer p, Bond.Tier before) {
        c.applyBond();
        Bond.Tier now = c.bond.tier();
        if (now == before || p == null) return;
        c.bond.toldToGrow = false;
        Notify.event(p, "pack", c.genome(), "entity.bonds.now_bond", c.getName().getString(), now.title(), c.bond.value(), perk(now));
        c.playSound(PrimordiaSounds.MILESTONE.get(), 0.8f, 1.0f);
    }

    /** What a tier newly gives, for the tier-up message. */
    public static String perk(Bond.Tier t) {
        return switch (t) {
            case WARY -> "";
            case FAMILIAR -> "It follows up when you hit an open target.";
            case TRUSTED -> "It may now tough out a deadly hit at 1 HP (10%).";
            case LOYAL -> "It toughs out deadly hits more often (15%).";
            case DEVOTED -> "It toughs out deadly hits 25% of the time.";
        };
    }

    static String itemName(String id) {
        if (id.isEmpty()) return "food";
        var item = BuiltInRegistries.ITEM.get(ResourceLocation.parse(id));
        return new ItemStack(item).getHoverName().getString();
    }
}
