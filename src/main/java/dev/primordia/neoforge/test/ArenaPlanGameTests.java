package dev.primordia.neoforge.test;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import dev.primordia.core.arena.ArenaLand;
import dev.primordia.core.arena.ArenaPlan;
import dev.primordia.neoforge.Primordia;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** What only the game itself can say about the arenas' ground (docs/arenas.md). The rest is in {@code ArenaTests}. */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class ArenaPlanGameTests {
    private ArenaPlanGameTests() {}

    @GameTest(template = "floor")
    public static void everyArenaIsMadeOfRealBlocks(GameTestHelper helper) {
        var blocks = BuiltInRegistries.BLOCK.asLookup();
        for (ArenaLand land : ArenaLand.values()) {
            for (String name : ArenaPlan.of(land, 5).palette()) {
                try {
                    BlockState state = BlockStateParser.parseForBlock(blocks, name, false).blockState();
                    helper.assertTrue(name.equals("air") || !state.isAir(), land + ": " + name + " is air");
                } catch (CommandSyntaxException e) {
                    helper.fail(land + ": " + name + ": " + e.getMessage());
                }
            }
            var key = ResourceKey.create(Registries.BIOME, ResourceLocation.fromNamespaceAndPath(Primordia.MODID, land.biome()));
            helper.assertTrue(helper.getLevel().registryAccess().registryOrThrow(Registries.BIOME).containsKey(key), "No biome for " + land);
            helper.assertTrue(helper.getLevel().getServer().getResourceManager().getResource(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "apex/" + land.design + ".json")).isPresent(), "No apex for " + land);
        }
        helper.succeed();
    }
}
