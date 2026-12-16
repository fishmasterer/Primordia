package dev.primordia.neoforge.wild;

import dev.primordia.core.progress.CreatureGoals;
import dev.primordia.core.social.Reputation;
import dev.primordia.core.wild.HerdNestRules;
import dev.primordia.core.wild.HerdNestRules.Welcome;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.faction.Relations;
import dev.primordia.neoforge.form.Forms;
import dev.primordia.neoforge.progress.LoopGoals;
import dev.primordia.neoforge.progress.Progression;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration;
import net.minecraft.world.phys.AABB;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.ArrayList;
import java.util.List;

/**
 * Wild herd nests: every wild species has home nests out in the world (placed by world generation, see
 * {@link HerdNestFeature}). The herd is raised there and stays near it. How it greets a player comes from
 * {@link HerdNestRules#welcome}: Allied species let you rest and heal, Dominated ones give up their stash, Wary
 * and Hostile ones defend the nest, and the rest watch. Migrating next to an Allied herd pays more.
 * Kept in its own package with its own registrations: {@code Primordia} calls {@link #register} once.
 */
public final class HerdNests {
    private HerdNests() {}

    static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(Primordia.MODID);
    static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(Primordia.MODID);
    static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES = DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, Primordia.MODID);
    static final DeferredRegister<Feature<?>> FEATURES = DeferredRegister.create(Registries.FEATURE, Primordia.MODID);

    public static final DeferredBlock<HerdNestBlock> HERD_NEST = BLOCKS.register("herd_nest",
            () -> new HerdNestBlock(BlockBehaviour.Properties.of().strength(1.0f).sound(SoundType.GRASS).noOcclusion()));
    public static final DeferredItem<BlockItem> HERD_NEST_ITEM = ITEMS.registerSimpleBlockItem("herd_nest", HERD_NEST);
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<HerdNestBlockEntity>> HERD_NEST_ENTITY =
            BLOCK_ENTITIES.register("herd_nest", () -> BlockEntityType.Builder.of(HerdNestBlockEntity::new, HERD_NEST.get()).build(null));
    public static final DeferredHolder<Feature<?>, HerdNestFeature> HERD_NEST_FEATURE =
            FEATURES.register("herd_nest", () -> new HerdNestFeature(NoneFeatureConfiguration.CODEC));

    public static void register(IEventBus modBus) {
        BLOCKS.register(modBus);
        ITEMS.register(modBus);
        BLOCK_ENTITIES.register(modBus);
        FEATURES.register(modBus);
        modBus.addListener((net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent e) -> {
            if (e.getTabKey() == net.minecraft.world.item.CreativeModeTabs.NATURAL_BLOCKS) e.accept(HERD_NEST_ITEM.get());
        });
        // Settling next to a herd that hates you is allowed, but you hear about it.
        NeoForge.EVENT_BUS.addListener((BlockEvent.EntityPlaceEvent e) -> {
            if (e.getEntity() instanceof ServerPlayer p && e.getPlacedBlock().is(Primordia.NEST.get())) warnHostileNeighbours(p, e.getPos());
        });
    }

    // ---- how a herd sees a player ---------------------------------------------------------------------------

    public static Welcome welcome(ServerPlayer p, String species) {
        if (species == null || species.isEmpty()) return Welcome.WATCH;
        CreatureGoals.Bond bond = LoopGoals.bond(p, species);
        return HerdNestRules.welcome(bond, Relations.band(p, species));
    }

    /** Wild members of a nest's herd that are alive and nearby. */
    public static List<CreatureEntity> members(ServerLevel level, BlockPos nest) {
        return level.getEntitiesOfClass(CreatureEntity.class, new AABB(nest).inflate(HerdNestRules.HOME_RADIUS + 16),
                c -> c.isAlive() && !c.isTame() && nest.equals(c.homeNest()));
    }

    /** Herd nests with a known species in the loaded chunks within {@code range} blocks of {@code pos}. */
    public static List<HerdNestBlockEntity> near(ServerLevel level, BlockPos pos, int range) {
        List<HerdNestBlockEntity> out = new ArrayList<>();
        int cr = (range >> 4) + 1;
        ChunkPos c = new ChunkPos(pos);
        for (int x = c.x - cr; x <= c.x + cr; x++) for (int z = c.z - cr; z <= c.z + cr; z++) {
            var chunk = level.getChunkSource().getChunkNow(x, z);
            if (chunk == null) continue;
            for (var be : chunk.getBlockEntities().values()) {
                if (be instanceof HerdNestBlockEntity h && !h.species().isEmpty()
                        && h.getBlockPos().distSqr(pos) <= (double) range * range) out.add(h);
            }
        }
        return out;
    }

    /** The name of an Allied herd whose nest is close to {@code pos}, or null: migration pays more next to friends. */
    public static String alliedNeighbour(ServerPlayer p, ServerLevel level, BlockPos pos) {
        for (HerdNestBlockEntity h : near(level, pos, HerdNestRules.ALLIED_NEIGHBOUR_RANGE)) {
            if (welcome(p, h.species()) == Welcome.REST) return h.speciesName();
        }
        return null;
    }

    static void warnHostileNeighbours(ServerPlayer p, BlockPos pos) {
        for (HerdNestBlockEntity h : near(p.serverLevel(), pos, HerdNestRules.HOSTILE_NEIGHBOUR_RANGE)) {
            if (welcome(p, h.species()) == Welcome.DEFEND) {
                p.sendSystemMessage(Component.literal("A " + h.speciesName() + " herd nests nearby, and they don't trust you. "
                        + "Expect trouble near their nest.").withStyle(ChatFormatting.YELLOW));
                return;
            }
        }
    }

    // ---- using a herd nest ----------------------------------------------------------------------------------

    /** Right-click on a herd nest. Returns true if something happened (a rest or a tribute). */
    public static boolean use(ServerPlayer p, HerdNestBlockEntity nest) {
        if (!(nest.getLevel() instanceof ServerLevel level)) return false;
        nest.resolve(level);
        String name = nest.speciesName();
        if (!Forms.isEvolved(p)) {
            p.displayClientMessage(Component.literal("A wild " + name + " nest. Hatch at a Nest of your own to deal with its herd."), true);
            return false;
        }
        if (dev.primordia.neoforge.stage.Stages.isSpawnling(p)) {
            p.displayClientMessage(Component.literal("You're far too small to be noticed here."), true);
            return false;
        }
        Welcome w = welcome(p, nest.species());
        return switch (w) {
            case REST -> rest(p, nest, level);
            case TRIBUTE -> tribute(p, nest, level);
            default -> {
                Reputation.Band band = Relations.band(p, nest.species());
                p.sendSystemMessage(Component.literal("The " + name + " nest. ").withStyle(ChatFormatting.GOLD)
                        .append(Component.literal("They see you as " + band.displayName.toLowerCase() + ". " + HerdNestRules.describe(w))
                                .withStyle(ChatFormatting.GRAY)));
                yield false;
            }
        };
    }

    /** Allied herd: rest to heal yourself and your pack nearby, once per half day. */
    static boolean rest(ServerPlayer p, HerdNestBlockEntity nest, ServerLevel level) {
        if (!WorldClock.tryCooldown(p.server, "herd_rest", p.getUUID(), HerdNestRules.REST_COOLDOWN_TICKS)) {
            p.displayClientMessage(Component.literal("You rested with a herd not long ago. Come back later."), true);
            return false;
        }
        int ticks = HerdNestRules.REST_SECONDS * 20;
        p.addEffect(new MobEffectInstance(MobEffects.REGENERATION, ticks, 1));
        p.addEffect(new MobEffectInstance(MobEffects.SATURATION, 20, 0));
        p.removeEffect(MobEffects.HUNGER);
        p.removeEffect(MobEffects.POISON);
        for (CreatureEntity c : level.getEntitiesOfClass(CreatureEntity.class, new AABB(nest.getBlockPos()).inflate(16),
                c -> c.isAlive() && c.isOwnedBy(p))) {
            c.heal(c.getMaxHealth());
        }
        level.playSound(null, nest.getBlockPos(), SoundEvents.CAT_PURR, SoundSource.BLOCKS, 1.0f, 0.7f);
        p.sendSystemMessage(Component.literal("You rest with the " + nest.speciesName() + " herd. ").withStyle(ChatFormatting.GREEN)
                .append(Component.literal("You and your pack heal.").withStyle(ChatFormatting.GRAY)));
        return true;
    }

    /** Dominated herd: its stash (DNA and food for your diet) every three days, per nest. */
    static boolean tribute(ServerPlayer p, HerdNestBlockEntity nest, ServerLevel level) {
        long now = WorldClock.now(p.server);
        if (!HerdNestRules.tributeReady(nest.lastTribute(p.getUUID()), now)) {
            p.displayClientMessage(Component.literal("The " + nest.speciesName() + " nest is bare. They'll gather more in a few days."), true);
            return false;
        }
        nest.setLastTribute(p.getUUID(), now);
        Progression.giveDna(p, HerdNestRules.TRIBUTE_DNA, "tribute from the " + nest.speciesName());
        ItemStack food = new ItemStack(Forms.diet(p).eatsMeat() && !Forms.diet(p).eatsPlants() ? Items.BEEF
                : Forms.diet(p).eatsPlants() && !Forms.diet(p).eatsMeat() ? Items.SWEET_BERRIES : Items.CHICKEN, HerdNestRules.TRIBUTE_FOOD);
        if (!p.getInventory().add(food)) p.drop(food, false);
        level.playSound(null, nest.getBlockPos(), SoundEvents.ARMOR_EQUIP_LEATHER.value(), SoundSource.BLOCKS, 1.0f, 0.8f);
        p.sendSystemMessage(Component.literal("The " + nest.speciesName() + " leave you their stash. ").withStyle(ChatFormatting.GOLD)
                .append(Component.literal("They keep their distance.").withStyle(ChatFormatting.GRAY)));
        return true;
    }

    /** A player broke a herd nest: unless the species is Dominated, the herd turns on them and remembers it. */
    static void wrecked(ServerPlayer p, HerdNestBlockEntity nest) {
        if (!(nest.getLevel() instanceof ServerLevel level) || nest.species().isEmpty() || p.isCreative()) return;
        if (welcome(p, nest.species()) == Welcome.TRIBUTE) return; // they don't dare
        Relations.changeStanding(p, nest.species(), HerdNestRules.WRECK_PENALTY);
        for (CreatureEntity c : members(level, nest.getBlockPos())) {
            c.setHomeNest(null);
            c.setTarget(p);
        }
        p.sendSystemMessage(Component.literal("You wrecked the " + nest.speciesName() + " nest. The herd won't forget it.")
                .withStyle(ChatFormatting.RED));
    }

    /** Cleared between game tests. */
    public static void reset() {
        WorldClock.cooldowns().clearKind("herd_rest");
        WorldClock.cooldowns().clearKind("herd_warn");
    }
}
