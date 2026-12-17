package dev.primordia.neoforge.work;

import dev.primordia.neoforge.sound.PrimordiaSounds;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import dev.primordia.core.ownership.Owner;
import dev.primordia.core.work.Blueprint;
import dev.primordia.core.work.Job;
import dev.primordia.core.work.WorkBoard;
import dev.primordia.core.work.WorkOrder;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.ownership.Ownership;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.AABB;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.Arrays;
import java.util.Comparator;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Creature jobs and building (0.12.0): builders, gatherers and guards, work orders, Building Plans and blueprints.
 * Everything is registered from {@link #register}.
 */
public final class Work {
    private Work() {}

    static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(Primordia.MODID);
    static final DeferredRegister.DataComponents COMPONENTS =
            DeferredRegister.createDataComponents(Registries.DATA_COMPONENT_TYPE, Primordia.MODID);

    /** The blueprint a Building Plans item is set to. */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<String>> PLANS_BLUEPRINT =
            COMPONENTS.registerComponentType("plans_blueprint", b -> b.persistent(com.mojang.serialization.Codec.STRING)
                    .networkSynchronized(net.minecraft.network.codec.ByteBufCodecs.STRING_UTF8));

    public static final DeferredItem<BuildingPlansItem> BUILDING_PLANS = ITEMS.registerItem("building_plans",
            BuildingPlansItem::new, new net.minecraft.world.item.Item.Properties().stacksTo(1));

    /** Plans can't start closer than this to another open plan. */
    static final int MIN_SPACING = 3;

    public static void register(IEventBus modBus) {
        ITEMS.register(modBus);
        COMPONENTS.register(modBus);
        Blueprints.register();
        modBus.addListener(Work::creativeTab);
        NeoForge.EVENT_BUS.addListener(Work::commands);
    }

    private static void creativeTab(BuildCreativeModeTabContentsEvent e) {
        if (e.getTabKey() == net.minecraft.world.item.CreativeModeTabs.TOOLS_AND_UTILITIES) e.accept(BUILDING_PLANS.get());
    }

    /** Quarter turns that make a blueprint's front (its first row, north when unturned) face {@code front}. */
    public static int turnsToFace(Direction front) {
        return switch (front) {
            case EAST -> 1;
            case SOUTH -> 2;
            case WEST -> 3;
            default -> 0;
        };
    }

    /** Places a work order for the player and tells them what it costs. Returns the order if it was placed. */
    public static Optional<WorkOrder> plan(ServerPlayer sp, ServerLevel level, String id, Blueprint bp, BlockPos origin,
                                           int turns, boolean free) {
        WorkOrder o = new WorkOrder(UUID.randomUUID(), Owner.player(sp.getUUID()), id, level.dimension().location().toString(),
                origin.getX(), origin.getY(), origin.getZ(), turns, free);
        WorkData data = WorkData.get(level.getServer());
        Optional<WorkBoard.Refusal> no = data.board().add(o, MIN_SPACING);
        if (no.isPresent()) {
            sp.displayClientMessage(Component.literal(no.get() == WorkBoard.Refusal.TOO_MANY
                    ? "You already have " + dev.primordia.core.work.JobRules.ORDERS_PER_OWNER + " plans open"
                    : "Another plan starts right here").withStyle(ChatFormatting.RED), true);
            return Optional.empty();
        }
        data.setDirty();
        BuildingPlansItem.outline(level, bp, origin, turns);
        level.playSound(null, origin, PrimordiaSounds.PLANS_DRAWN.get(), SoundSource.PLAYERS, 1, 1);
        int builders = level.getEntitiesOfClass(CreatureEntity.class, new AABB(origin).inflate(dev.primordia.core.work.JobRules.ORDER_SEARCH),
                c -> c.work.job() == Job.BUILDER && WorkGoals.mayServe(c, o)).size();
        sp.sendSystemMessage(Component.literal(bp.name() + " planned" + (free ? " (free in creative)" : "")
                + ". Put " + BuildingPlansItem.total(bp.cost()) + " blocks in a chest or barrel next to it.").withStyle(ChatFormatting.GOLD));
        if (builders == 0) sp.sendSystemMessage(Component.literal(
                "None of your creatures nearby is a builder: sneak + right-click one with the Bone Whistle to give it a job.")
                .withStyle(ChatFormatting.GRAY));
        return Optional.of(o);
    }

    /** Gives a creature a job, working around where it stands. */
    public static void setJob(CreatureEntity c, Job job) {
        c.work.set(c, job, c.blockPosition());
        if (c.getServer() != null) WorkData.get(c.getServer()).board().release(c.getUUID());
    }

    public static Component describe(Job job) {
        return Component.literal(switch (job) {
            case NONE -> "no job";
            case BUILDER -> "builder (builds your plans)";
            case GATHERER -> "gatherer (collects drops into chests here)";
            case GUARD -> "guard (protects this spot)";
        });
    }

    // ---- commands ------------------------------------------------------------------------------------------

    private static void commands(RegisterCommandsEvent e) {
        e.getDispatcher().register(Commands.literal("primordia").requires(s -> s.hasPermission(2))
                .then(Commands.literal("job").then(Commands.argument("job", StringArgumentType.word())
                        .suggests((c, b) -> SharedSuggestionProvider.suggest(Arrays.stream(Job.values()).map(Job::id), b))
                        .executes(Work::jobCommand)))
                .then(Commands.literal("orders").executes(c -> {
                    BuildingPlansItem.report(c.getSource().getPlayerOrException());
                    return 1;
                }))
                .then(Commands.literal("blueprint")
                        .then(Commands.literal("list").executes(Work::listBlueprints))
                        .then(Commands.literal("place").then(blueprintArg().executes(Work::placeNow)))
                        .then(Commands.literal("plan").then(blueprintArg().executes(Work::planHere)))));
    }

    private static com.mojang.brigadier.builder.RequiredArgumentBuilder<CommandSourceStack, String> blueprintArg() {
        return Commands.argument("blueprint", StringArgumentType.greedyString())
                .suggests((c, b) -> SharedSuggestionProvider.suggest(Blueprints.ids(), b));
    }

    private static int jobCommand(CommandContext<CommandSourceStack> c) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayer p = c.getSource().getPlayerOrException();
        Job job = Job.parse(StringArgumentType.getString(c, "job"));
        Optional<CreatureEntity> nearest = p.serverLevel().getEntitiesOfClass(CreatureEntity.class, new AABB(p.blockPosition()).inflate(16),
                cr -> Ownership.canCommand(p, cr)).stream().min(Comparator.comparingDouble(cr -> cr.distanceToSqr(p)));
        if (nearest.isEmpty()) {
            c.getSource().sendFailure(Component.literal("No creature of yours within 16 blocks"));
            return 0;
        }
        setJob(nearest.get(), job);
        c.getSource().sendSuccess(() -> nearest.get().getName().copy().append(": ").append(describe(job)), false);
        return 1;
    }

    private static int listBlueprints(CommandContext<CommandSourceStack> c) {
        for (var e : Blueprints.REGISTRY.all().entrySet()) {
            Blueprint bp = e.getValue();
            c.getSource().sendSuccess(() -> Component.literal(e.getKey() + ": " + bp.name() + ", " + bp.sizeX() + "×" + bp.sizeY() + "×"
                    + bp.sizeZ() + ", " + BuildingPlansItem.total(bp.cost()) + " blocks"), false);
        }
        return Blueprints.REGISTRY.all().size();
    }

    private static Optional<Map.Entry<String, Blueprint>> blueprint(CommandContext<CommandSourceStack> c) {
        String id = StringArgumentType.getString(c, "blueprint");
        if (!id.contains(":")) id = Primordia.MODID + ":" + id;
        String key = id;
        Optional<Blueprint> bp = Blueprints.get(key);
        if (bp.isEmpty()) c.getSource().sendFailure(Component.literal("No blueprint " + key));
        return bp.map(b -> Map.entry(key, b));
    }

    /** Places the blueprint at once a few blocks in front of the player, its front facing them. */
    private static int placeNow(CommandContext<CommandSourceStack> c) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayer p = c.getSource().getPlayerOrException();
        var bp = blueprint(c);
        if (bp.isEmpty()) return 0;
        BlockPos origin = p.blockPosition().relative(p.getDirection(), bp.get().getValue().sizeZ() / 2 + 2);
        int n = Building.placeAll(p.serverLevel(), bp.get().getValue(), origin, turnsToFace(p.getDirection().getOpposite()));
        c.getSource().sendSuccess(() -> Component.literal("Placed " + bp.get().getValue().name() + " (" + n + " blocks)"), true);
        return n;
    }

    private static int planHere(CommandContext<CommandSourceStack> c) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayer p = c.getSource().getPlayerOrException();
        var bp = blueprint(c);
        if (bp.isEmpty()) return 0;
        BlockPos origin = p.blockPosition().relative(p.getDirection(), bp.get().getValue().sizeZ() / 2 + 2);
        return plan(p, p.serverLevel(), bp.get().getKey(), bp.get().getValue(), origin,
                turnsToFace(p.getDirection().getOpposite()), p.isCreative()).isPresent() ? 1 : 0;
    }
}
