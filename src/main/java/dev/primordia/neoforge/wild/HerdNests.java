package dev.primordia.neoforge.wild;

import dev.primordia.neoforge.util.Notify;

import dev.primordia.neoforge.sound.PrimordiaSounds;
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
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration;
import net.minecraft.world.phys.AABB;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.List;

/**
 * Wild herd nests: every wild species has home nests out in the world (placed by world generation, see
 * {@link HerdNestFeature}). The herd is raised there and stays near it. How it greets a player comes from
 * {@link HerdNestRules#welcome}: near the nest of an Allied or Dominated species you and your pack heal, Wary and
 * Hostile herds defend their nest, and the rest watch. Kept in its own package with its own registrations:
 * {@code Primordia} calls {@link #register} once.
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
    /** Bones on the surface over shallow fossil veins (onboarding step 4). */
    public static final DeferredHolder<Feature<?>, FossilMarkerFeature> FOSSIL_MARKER_FEATURE =
            FEATURES.register("fossil_marker", () -> new FossilMarkerFeature(NoneFeatureConfiguration.CODEC));

    public static void register(IEventBus modBus) {
        BLOCKS.register(modBus);
        ITEMS.register(modBus);
        BLOCK_ENTITIES.register(modBus);
        FEATURES.register(modBus);
        modBus.addListener((net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent e) -> {
            if (e.getTabKey() == net.minecraft.world.item.CreativeModeTabs.NATURAL_BLOCKS) e.accept(HERD_NEST_ITEM.get());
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

    // ---- using a herd nest ----------------------------------------------------------------------------------

    /** Right-click on a herd nest: who lives here and how they see you. */
    private static final dev.primordia.neoforge.util.ServerScoped<java.util.Map<java.util.UUID, Long>> lastLook = dev.primordia.neoforge.util.ServerScoped.of(() -> new java.util.concurrent.ConcurrentHashMap<>()); // memory-only: a click cooldown

    public static void use(ServerPlayer p, HerdNestBlockEntity nest) {
        if (!(nest.getLevel() instanceof ServerLevel level)) return;
        nest.resolve(level);
        String name = nest.speciesName();
        if (!Forms.isEvolved(p)) {
            p.displayClientMessage(Notify.text("wild.herd_nests.wild_nest_hatch_at", name), true);
            return;
        }
        if (p.isShiftKeyDown() && nest.eggs() > 0) {
            eatEgg(p, nest, level);
            return;
        }
        // Holding use repeats it every few ticks, which printed this twice (0.16.0 playtest): once per 2 seconds.
        long now = level.getGameTime();
        Long last = lastLook.get().get(p.getUUID());
        if (last != null && now - last < 40 && now >= last) return;
        lastLook.get().put(p.getUUID(), now);
        Welcome w = welcome(p, nest.species());
        giftFor(p, nest, level);
        Reputation.Band band = Relations.band(p, nest.species());
        CreatureGoals.Bond bond = LoopGoals.bond(p, nest.species());
        String seen = bond != CreatureGoals.Bond.NONE ? bond.displayName : band.displayName;
        dev.primordia.neoforge.util.Notify.event(p, "creature", Notify.text("wild.herd_nests.nest", name, seen).withStyle(ChatFormatting.GOLD)
                .append(Component.literal(HerdNestRules.describe(w)
                        + (nest.eggs() > 0 ? " " + nest.eggs() + (nest.eggs() == 1 ? " egg" : " eggs") + " in the nest"
                        + (HerdNestRules.eatsEggs(Forms.diet(p)) ? " (sneak and use it to eat one)." : ".") : "")).withStyle(ChatFormatting.GRAY)));
    }

    /**
     * An allied herd leaves you a gift at its nest every few days: what one of its kind shed, which also teaches
     * you a part of its body (creature loot, step 2). The day of the last gift is kept on the player, per species.
     */
    static void giftFor(ServerPlayer p, HerdNestBlockEntity nest, ServerLevel level) {
        if (nest.species().isEmpty() || LoopGoals.bond(p, nest.species()) != CreatureGoals.Bond.ALLIED) return;
        var design = nest.design();
        if (design == null) return;
        String key = "primordia_nest_gift/" + nest.species();
        var data = p.getPersistentData();
        long today = dev.primordia.neoforge.clock.WorldClock.day(p.server);
        if (!dev.primordia.core.remains.BodyPieces.giftReady(today, data.contains(key) ? data.getLong(key) : -1)) return;
        var part = dev.primordia.core.remains.BodyPieces.pickShed(design,
                dev.primordia.neoforge.remains.BodyStudy.pieces(p, nest.species()), new java.util.Random(level.getRandom().nextLong()));
        if (part.isEmpty()) return;
        data.putLong(key, today);
        dev.primordia.neoforge.util.Notify.event(p, "creature", Notify.text("remains.piece.nest_gift", nest.speciesName()).withStyle(ChatFormatting.GOLD));
        dev.primordia.neoforge.remains.BodyStudy.given(p, design, part.get());
    }

    /**
     * A meat-eating player eats an egg from the nest: food and a little DNA, but the species loses standing as
     * for a kill and, unless you dominate it, the herd turns on you. Returns true if an egg was eaten.
     */
    public static boolean eatEgg(ServerPlayer p, HerdNestBlockEntity nest, ServerLevel level) {
        if (!HerdNestRules.eatsEggs(Forms.diet(p))) {
            p.displayClientMessage(Notify.text("wild.herd_nests.body_doesn_t_eat"), true);
            return false;
        }
        if (!nest.takeEgg()) return false;
        p.getFoodData().eat(HerdNestRules.EGG_FOOD, HerdNestRules.EGG_SATURATION);
        dev.primordia.neoforge.progress.Progression.giveDna(p, HerdNestRules.EGG_FOOD / 2, "ate");
        level.playSound(null, nest.getBlockPos(), PrimordiaSounds.EGG_BREAK.get(), net.minecraft.sounds.SoundSource.BLOCKS, 1.0f, 1.0f);
        Relations.changeStanding(p, nest.species(), HerdNestRules.EGG_PENALTY);
        if (LoopGoals.bond(p, nest.species()) != CreatureGoals.Bond.DOMINATED && !p.gameMode.isCreative()) {
            for (CreatureEntity c : members(level, nest.getBlockPos())) c.setTarget(p);
        }
        Notify.bar(p, Notify.Tone.DANGER, "wild.herd_nests.ate_egg_they_won", nest.speciesName());
        return true;
    }

    /** Near a nest that welcomes them and not hurt lately: the player and their pack heal. Returns true if it did. */
    public static boolean rest(ServerPlayer p, HerdNestBlockEntity nest, ServerLevel level) {
        if (p.isDeadOrDying() || welcome(p, nest.species()) != Welcome.REST || !HerdNestRules.canRest(sinceHurt(p))) return false;
        if (p.distanceToSqr(nest.getBlockPos().getCenter()) > HerdNestRules.REST_RANGE * HerdNestRules.REST_RANGE) return false;
        MobEffectInstance regen = p.getEffect(MobEffects.REGENERATION);
        if (regen == null || regen.getDuration() < 30) p.addEffect(new MobEffectInstance(MobEffects.REGENERATION, 60, 0, true, true));
        for (CreatureEntity c : level.getEntitiesOfClass(CreatureEntity.class, new AABB(nest.getBlockPos()).inflate(HerdNestRules.REST_RANGE + 2),
                c -> c.isAlive() && c.isOwnedBy(p) && HerdNestRules.canRest(sinceHurt(c)))) {
            c.heal(1.0f);
        }
        return true;
    }

    private static int sinceHurt(net.minecraft.world.entity.LivingEntity e) {
        return e.getLastHurtByMob() == null ? HerdNestRules.CALM_TICKS : e.tickCount - e.getLastHurtByMobTimestamp();
    }

    /** Marks a nest on every filled map the player carries, coloured by how its herd sees them. */
    static void markMaps(ServerPlayer p, HerdNestBlockEntity nest) {
        var type = switch (welcome(p, nest.species())) {
            case REST -> dev.primordia.neoforge.MapMarkers.NEST_RING;
            case DEFEND -> dev.primordia.neoforge.MapMarkers.TUSKED_SKULL;
            case WATCH -> dev.primordia.neoforge.MapMarkers.PAW_PRINT;
        };
        var inv = p.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack s = inv.getItem(i);
            if (s.is(Items.FILLED_MAP)) MapItemSavedData.addTargetDecoration(s, nest.getBlockPos(), "herd_nest_" + nest.getBlockPos().asLong(), type);
        }
    }

    /** A player broke a herd nest: unless the species is Dominated, the herd turns on them and remembers it. */
    static void wrecked(ServerPlayer p, HerdNestBlockEntity nest) {
        if (!(nest.getLevel() instanceof ServerLevel level) || nest.species().isEmpty() || p.gameMode.isCreative()) return;
        if (LoopGoals.bond(p, nest.species()) == CreatureGoals.Bond.DOMINATED) return; // they don't dare
        Relations.changeStanding(p, nest.species(), HerdNestRules.WRECK_PENALTY);
        for (CreatureEntity c : members(level, nest.getBlockPos())) {
            c.setHomeNest(null);
            c.setTarget(p);
        }
        Notify.alert(p, "wild.herd_nests.wrecked_nest_herd_won", nest.speciesName());
    }

    /** Cleared between game tests. */
    public static void reset() {
        WorldClock.cooldowns().clearKind("herd_warn");
    }
}
