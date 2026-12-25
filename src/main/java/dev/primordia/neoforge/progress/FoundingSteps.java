package dev.primordia.neoforge.progress;

import dev.primordia.neoforge.util.Notify;

import dev.primordia.api.event.PlayerProgressEvent;
import dev.primordia.core.progress.CreatureGoals;
import dev.primordia.core.progress.FoundingGoals;
import dev.primordia.core.stage.Stage;
import dev.primordia.core.tribe.Tribe;
import dev.primordia.core.tribe.TribeRules;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.data.Evolution;
import dev.primordia.neoforge.stage.Stages;
import dev.primordia.neoforge.tribe.TotemBlock;
import dev.primordia.neoforge.tribe.TotemBlockEntity;
import dev.primordia.neoforge.tribe.Tribes;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitlesAnimationPacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.level.BlockEvent;

import java.util.List;
import java.util.Optional;
import java.util.function.Predicate;

/**
 * The way from a finished creature to a founded tribe: the "ready" moment (title, how-to line, Totem recipe), the
 * goal tracker's founding checklist, and the tribe's first goals once it stands. Founding itself is in
 * {@link Tribes} and the Totem screen; this only points the player there. Rules: {@link FoundingGoals}.
 */
public final class FoundingSteps {
    private FoundingSteps() {}

    static final ResourceLocation TOTEM_RECIPE = ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "totem");
    static final TagKey<Item> STRIPPED_LOGS = TagKey.create(Registries.ITEM, ResourceLocation.fromNamespaceAndPath("c", "stripped_logs"));
    /** Where the player's unfounded Totem stands, in their persistent data. */
    static final String PLACED = "primordia_unfounded_totem";

    public static void register() {
        NeoForge.EVENT_BUS.addListener(FoundingSteps::onStageCompleted);
        NeoForge.EVENT_BUS.addListener(FoundingSteps::onLogin);
        NeoForge.EVENT_BUS.addListener(FoundingSteps::onPlace);
    }

    // ---- the ready moment ----------------------------------------------------------------------------------------

    static void onStageCompleted(PlayerProgressEvent.StageCompleted e) {
        if (!Stage.CREATURE.equals(e.getStage()) || e.advanced()) return;
        ServerPlayer p = e.getServerPlayer();
        unlockRecipe(p);
        if (Tribes.teamTribe(p).isPresent()) return; // they join their team's tribe instead (TeamStages)
        p.connection.send(new ClientboundSetTitlesAnimationPacket(10, 70, 20));
        p.connection.send(new ClientboundSetTitleTextPacket(Notify.text("progress.founding_steps.ready_found_tribe").withStyle(ChatFormatting.GOLD)));
        p.connection.send(new ClientboundSetSubtitleTextPacket(Notify.text("progress.founding_steps.kind_ready_gather")));
        Notify.news(p, Notify.Tone.HINT, "progress.founding_steps.craft_totem_from_stripped", FoundingGoals.LOGS, FoundingGoals.BONE_BLOCKS, FoundingGoals.FEATHERS);
        Notify.news(p, Notify.Tone.NOTE, "progress.founding_steps.kin_will_hatch_with");
    }

    /** Players who finished before this release, or lost the recipe, get it back when they join. */
    static void onLogin(PlayerEvent.PlayerLoggedInEvent e) {
        if (e.getEntity() instanceof ServerPlayer p && (Stages.readyToEnter(p) || Tribes.leadsTribe(p))) unlockRecipe(p);
    }

    static void unlockRecipe(ServerPlayer p) {
        p.server.getRecipeManager().byKey(TOTEM_RECIPE).ifPresent(r -> p.awardRecipes(List.of(r)));
    }

    // ---- an unfounded Totem --------------------------------------------------------------------------------------

    static void onPlace(BlockEvent.EntityPlaceEvent e) {
        if (!(e.getEntity() instanceof ServerPlayer p) || !(e.getPlacedBlock().getBlock() instanceof TotemBlock)) return;
        if (Tribes.leadsTribe(p)) return;
        CompoundTag t = new CompoundTag();
        t.putString("Dim", p.level().dimension().location().toString());
        t.putLong("Pos", e.getPos().asLong());
        p.getPersistentData().put(PLACED, t);
    }

    /** Whether the Totem this player placed still stands unfounded (forgets it once it doesn't). */
    static boolean unfoundedTotem(ServerPlayer p) {
        CompoundTag data = p.getPersistentData();
        if (!data.contains(PLACED)) return false;
        CompoundTag t = data.getCompound(PLACED);
        ResourceKey<Level> dim = ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse(t.getString("Dim")));
        ServerLevel level = p.server.getLevel(dim);
        BlockPos pos = BlockPos.of(t.getLong("Pos"));
        if (level == null || !level.isLoaded(pos)) return true;  // can't see it: assume it still stands
        var state = level.getBlockState(pos);
        boolean stands = state.getBlock() instanceof TotemBlock && state.getValue(TotemBlock.HALF) == DoubleBlockHalf.LOWER
                && level.getBlockEntity(pos) instanceof TotemBlockEntity totem && totem.tribe().isEmpty();
        if (!stands) data.remove(PLACED);
        return stands;
    }

    // ---- the tracker ---------------------------------------------------------------------------------------------

    /** The founding checklist for a player who finished the creature stage. */
    public static List<CreatureGoals.Goal> foundingGoals(ServerPlayer p) {
        var d = Evolution.get(p);
        return FoundingGoals.goals(new FoundingGoals.Prep(!p.getData(Primordia.HOME).isEmpty(),
                count(p, s -> s.is(STRIPPED_LOGS)), count(p, s -> s.is(Items.BONE_BLOCK)), count(p, s -> s.is(Items.FEATHER)),
                count(p, s -> s.is(Primordia.SPECIES_CARD.get())) > 0, count(p, s -> s.is(Primordia.TOTEM_ITEM.get())) > 0,
                unfoundedTotem(p), d.dna(), LoopGoals.affordableParts(p, d)));
    }

    /** The first goals of the player's tribe (their team's counts), or the way to found one if they have none. */
    public static List<CreatureGoals.Goal> tribeGoals(ServerPlayer p) {
        Optional<Tribe> led = Tribes.teamTribe(p);
        if (led.isEmpty()) return foundingGoals(p);
        Tribe t = led.get();
        var board = dev.primordia.neoforge.tribe.Rivals.board(p.server, t.id());
        List<CreatureGoals.Goal> goals = new java.util.ArrayList<>(FoundingGoals.tribeGoals(new FoundingGoals.TribeState(t.kinCount(), t.population(), t.food(),
                TribeRules.UPKEEP_PER_MEMBER * t.population(), t.starving(),
                t.freeHatched() < TribeRules.FREE_KIN && t.population() < t.cap(Tribes.maxMembers(p.server, t.id())),
                t.cap(Tribes.maxMembers(p.server, t.id())), t.dens(), t.peak(), board.won(), board.needed(),
                dev.primordia.neoforge.tribe.Rivals.nextRivalWords(p.server, t),
                dev.primordia.neoforge.tribe.TribeRoles.work(p.server, t).huts().size(),
                dev.primordia.neoforge.tribe.TribeHuts.progress(p.server, t.id())
                        .map(h -> new FoundingGoals.Site(dev.primordia.core.tribe.HutKind.parse(h.hut()).map(dev.primordia.core.tribe.HutKind::title).orElse("hut"),
                                h.placed(), h.total(), h.waitingFor()))
                        .orElse(null),
                dev.primordia.neoforge.tribe.Rivals.nextStep(p.server, t))));
        // At dusk: the ritual, first thing while the gathering lasts.
        String ritual = dev.primordia.core.tribe.RitualRules.goal(dev.primordia.neoforge.tribe.DuskRitual.heldToday(p.server, t.id()),
                dev.primordia.core.tribe.TribeLifeRules.phase(p.level().getDayTime()) == dev.primordia.core.tribe.TribeLifeRules.Phase.GATHER);
        if (ritual != null) goals.add(0, new CreatureGoals.Goal(ritual, 0, 0));
        // Nights are dangerous: ask for campfires by the Totem, after any hunger warning.
        int fires = dev.primordia.neoforge.tribe.NightProwlers.firesAt(p.server, t);
        String fireGoal = dev.primordia.core.tribe.NightRules.fireGoal(t.population(), fires);
        if (fireGoal != null) {
            goals.add(Math.min(1, goals.size()), new CreatureGoals.Goal(fireGoal, fires,
                    dev.primordia.core.tribe.NightRules.firesWanted(t.population())));
        }
        return goals.size() > CreatureGoals.SHOWN ? List.copyOf(goals.subList(0, CreatureGoals.SHOWN)) : goals;
    }

    /** The pinned town goal over the tribe's chores, or empty if they have no tribe or it is already ready. */
    public static Optional<CreatureGoals.Goal> stageGoal(ServerPlayer p) {
        Optional<Tribe> led = Tribes.teamTribe(p);
        if (led.isEmpty()) return Optional.empty();
        var board = dev.primordia.neoforge.tribe.Rivals.board(p.server, led.get().id());
        if (board.readyForTown()) return Optional.empty();
        String leaning = dev.primordia.core.tribe.TribeCard.decide(dev.primordia.core.tribe.RivalView.routesRecord(
                dev.primordia.neoforge.tribe.Rivals.of(p.server, led.get().id())), dev.primordia.neoforge.home.HomeCamps.lean(p.server, led.get().id())).map(c -> c.displayName).orElse("");
        return Optional.of(FoundingGoals.stageGoal(board.won(), board.needed(), led.get().peak(), leaning));
    }

    static int count(ServerPlayer p, Predicate<ItemStack> what) {
        int n = 0;
        var inv = p.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack s = inv.getItem(i);
            if (!s.isEmpty() && what.test(s)) n += s.getCount();
        }
        return n;
    }
}
