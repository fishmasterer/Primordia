package dev.primordia.neoforge.arena;

import dev.primordia.neoforge.dwell.PlayerElements;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.food.FoodData;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;

import java.util.ArrayList;
import java.util.List;

/** What somebody had when they came to a test fight ({@link TestFights}). They go home with exactly that. */
record TestKept(List<ItemStack> things, GameType mode, boolean flying, float health, int food, float saturation, float exhaustion, double dry) {
    /** Call it while no container is open, so that nothing is held between two slots. */
    static TestKept of(ServerPlayer p) {
        Inventory inv = p.getInventory();
        List<ItemStack> things = new ArrayList<>();
        for (int i = 0; i < inv.getContainerSize(); i++) things.add(inv.getItem(i).copy());
        FoodData f = p.getFoodData();
        return new TestKept(things, p.gameMode.getGameModeForPlayer(), p.getAbilities().flying, p.getHealth(), f.getFoodLevel(), f.getSaturationLevel(), f.getExhaustionLevel(), PlayerElements.dry(p));
    }

    void giveBack(ServerPlayer p) {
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
