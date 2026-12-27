package dev.primordia.neoforge.test;

import dev.primordia.core.diorama.Diorama;
import dev.primordia.neoforge.Primordia;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** The creature editor's slices of country are made of blocks the game has. */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public class EditorStageGameTests {
    @GameTest(template = "floor")
    public static void editorCountryIsOfRealBlocks(GameTestHelper helper) {
        for (String id : Diorama.blockIds())
            helper.assertTrue(BuiltInRegistries.BLOCK.containsKey(ResourceLocation.parse(id)), "No such block: " + id);
        var biomes = helper.getLevel().registryAccess().registryOrThrow(net.minecraft.core.registries.Registries.BIOME);
        for (var s : dev.primordia.core.diorama.Setting.values())
            helper.assertTrue(biomes.containsKey(ResourceLocation.withDefaultNamespace(s.biome())), "No such biome: " + s.biome());
        helper.succeed();
    }
}
