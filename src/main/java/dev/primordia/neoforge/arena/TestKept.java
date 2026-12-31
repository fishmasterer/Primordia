package dev.primordia.neoforge.arena;

import dev.primordia.neoforge.dwell.PlayerElements;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.food.FoodData;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** What somebody had when they came to a test fight ({@link TestFights}). They go home with exactly that. */
record TestKept(List<ItemStack> things, GameType mode, boolean flying, float health, int food, float saturation, float exhaustion, double dry) {
    private static final String KEY = "PrimordiaTestFight";

    /** Call it while no container is open, so that nothing is held between two slots. */
    static TestKept of(ServerPlayer p) {
        Inventory inv = p.getInventory();
        List<ItemStack> things = new ArrayList<>();
        for (int i = 0; i < inv.getContainerSize(); i++) things.add(inv.getItem(i).copy());
        FoodData f = p.getFoodData();
        return new TestKept(things, p.gameMode.getGameModeForPlayer(), p.getAbilities().flying, p.getHealth(), f.getFoodLevel(), f.getSaturationLevel(), f.getExhaustionLevel(), PlayerElements.dry(p));
    }

    /** Kept with the player too, so that a crash in the middle of a test costs them nothing either. */
    void save(ServerPlayer p) {
        CompoundTag t = new CompoundTag();
        ListTag all = new ListTag();
        for (int i = 0; i < things.size(); i++) if (!things.get(i).isEmpty()) {
            CompoundTag one = new CompoundTag();
            one.putInt("at", i);
            one.put("item", things.get(i).save(p.registryAccess()));
            all.add(one);
        }
        t.put("things", all);
        t.putInt("size", things.size());
        t.putInt("mode", mode.getId());
        t.putBoolean("flying", flying);
        t.putFloat("health", health);
        t.putInt("food", food);
        t.putFloat("saturation", saturation);
        t.putFloat("exhaustion", exhaustion);
        t.putDouble("dry", dry);
        p.getPersistentData().put(KEY, t);
    }

    /** What a player who logs in left at a test that never ended, or null. */
    @Nullable
    static TestKept saved(ServerPlayer p) {
        if (!p.getPersistentData().contains(KEY)) return null;
        CompoundTag t = p.getPersistentData().getCompound(KEY);
        List<ItemStack> things = new ArrayList<>(Collections.nCopies(t.getInt("size"), ItemStack.EMPTY));
        for (Tag it : t.getList("things", Tag.TAG_COMPOUND)) {
            CompoundTag one = (CompoundTag) it;
            if (one.getInt("at") < things.size()) things.set(one.getInt("at"), ItemStack.parseOptional(p.registryAccess(), one.getCompound("item")));
        }
        return new TestKept(things, GameType.byId(t.getInt("mode")), t.getBoolean("flying"), t.getFloat("health"), t.getInt("food"), t.getFloat("saturation"), t.getFloat("exhaustion"), t.getDouble("dry"));
    }

    void giveBack(ServerPlayer p) {
        p.getPersistentData().remove(KEY);
        // What is on the pointer or in the crafting squares came out of the same things, so it goes first.
        p.containerMenu.setCarried(ItemStack.EMPTY);
        p.inventoryMenu.getCraftSlots().clearContent();
        if (p.containerMenu != p.inventoryMenu) p.closeContainer();
        Inventory inv = p.getInventory();
        for (int i = 0; i < things.size(); i++) inv.setItem(i, things.get(i).copy());
        if (p.gameMode.getGameModeForPlayer() != mode) p.setGameMode(mode);
        if (flying && p.getAbilities().mayfly) {
            p.getAbilities().flying = true;
            p.onUpdateAbilities();
        }
        FoodData f = p.getFoodData();
        f.setFoodLevel(food);
        f.setSaturation(saturation);
        f.setExhaustion(exhaustion);
        p.setHealth(Math.max(1, Math.min(health, p.getMaxHealth())));
        PlayerElements.dry(p, dry);
    }
}
