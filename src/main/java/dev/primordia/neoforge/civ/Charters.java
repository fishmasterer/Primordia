package dev.primordia.neoforge.civ;

import dev.primordia.core.civ.CharterRules;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.rival.HeldKind;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.rival.RivalCityLayout;
import dev.primordia.core.civ.rival.RivalCityRules;
import dev.primordia.core.civ.rival.RivalTrait;
import dev.primordia.core.civ.rival.TradeRoute;
import dev.primordia.core.claim.ChunkRef;
import dev.primordia.core.claim.Claimant;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.civ.rival.RivalCityData;
import dev.primordia.neoforge.civ.rival.RivalCityWorld;
import dev.primordia.neoforge.claim.Claims;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.ownership.OwnershipData;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Charters (charters-design.md): earned at town level 3 and 5, used on one of the town's Claim Posts to found a city
 * of its own there. The city runs on the rival-city engine, held as Chartered and kept off the Atlas, so it never
 * counts toward the won-city cap, the mop-up or the Spire, and rivals never raid, absorb or besiege it.
 */
public final class Charters {
    private Charters() {}

    static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(Primordia.MODID);

    public static final DeferredItem<Item> CHARTER = ITEMS.register("charter", () -> new CharterItem(new Item.Properties().stacksTo(1)));

    public static void register(IEventBus modBus) {
        ITEMS.register(modBus);
        modBus.addListener((BuildCreativeModeTabContentsEvent e) -> {
            if (e.getTabKey() == CreativeModeTabs.TOOLS_AND_UTILITIES) e.accept(CHARTER.get());
        });
    }

    static final class CharterItem extends Item {
        CharterItem(Properties props) {
            super(props);
        }

        @Override
        public void appendHoverText(ItemStack stack, TooltipContext ctx, List<Component> lines, TooltipFlag flag) {
            lines.add(Component.translatable("item.primordia.charter.tip").withStyle(ChatFormatting.GRAY));
        }

        @Override
        public InteractionResult useOn(UseOnContext ctx) {
            if (!(ctx.getPlayer() instanceof ServerPlayer p) || !(ctx.getLevel() instanceof ServerLevel level)) return InteractionResult.sidedSuccess(ctx.getLevel().isClientSide);
            if (!level.getBlockState(ctx.getClickedPos()).is(ClaimPosts.CLAIM_POST.get())) {
                p.displayClientMessage(Component.literal("Use a Charter on one of your town's Claim Posts.").withStyle(ChatFormatting.YELLOW), true);
                return InteractionResult.FAIL;
            }
            if (found(p, level, ctx.getClickedPos()).isPresent() && !p.getAbilities().instabuild) ctx.getItemInHand().shrink(1);
            return InteractionResult.CONSUME;
        }
    }

    /** Gives the town's leader any Charters its level has earned and the Hall hasn't given yet. */
    public static int giveOwed(ServerPlayer p, Town t) {
        RivalCityData data = RivalCityData.get(p.server);
        int owed = CharterRules.owed(t.level(), data.chartersTaken(t.id()));
        for (int i = 0; i < owed; i++) {
            ItemStack c = new ItemStack(CHARTER.get());
            if (!p.getInventory().add(c)) p.drop(c, false);
            data.tookCharter(t.id());
        }
        if (owed > 0)
            p.sendSystemMessage(Component.literal(t.name() + " grants you a Charter. Use it on one of your Claim Posts, "
                    + CharterRules.MIN_DISTANCE + " blocks or more from your Hall, to found a city of your own there.").withStyle(ChatFormatting.GOLD));
        return owed;
    }

    /** Why the last founding was refused, for tests. */
    public static String lastRefusal = "";

    /** Founds a Charter city at one of the town's Claim Posts. Returns the city, or empty with the reason told. */
    public static Optional<RivalCity> found(ServerPlayer p, ServerLevel level, BlockPos post) {
        MinecraftServer server = p.server;
        Optional<Town> town = RivalCities.townOf(server, p.getUUID());
        Optional<Map.Entry<UUID, dev.primordia.core.civ.ClaimNodes.Post>> entry = ClaimPosts.at(server, level, post);
        boolean own = town.isPresent() && entry.isPresent() && entry.get().getKey().equals(town.get().id());
        RivalCityData data = RivalCityData.get(server);
        String dim = level.dimension().location().toString();
        double fromHall = town.map(t -> Math.hypot(post.getX() - t.hall().x(), post.getZ() - t.hall().z())).orElse(0.0);
        double nearest = Double.MAX_VALUE;
        for (RivalCity c : data.all()) if (c.dim().equals(dim)) nearest = Math.min(nearest, c.distanceTo(post.getX(), post.getZ()));
        String why = CharterRules.refusal(own, fromHall, nearest, town.map(t -> data.charters(t.id()).size()).orElse(0));
        if (why == null && !RivalCityWorld.loaded(level, post.getX(), post.getZ(), RivalCityLayout.maxFootprint()))
            why = "Stand nearer: the ground for the city isn't all loaded.";
        if (why != null) {
            lastRefusal = why;
            p.displayClientMessage(Component.literal(why).withStyle(ChatFormatting.RED), true);
            return Optional.empty();
        }
        Town t = town.get();
        // The town's own claims over the city's ground pass to the city; they come back if the ground won't take it.
        Claimant mine = new Claimant(Claimant.SETTLEMENT, t.id());
        List<ChunkRef> given = new ArrayList<>();
        for (ChunkRef ch : RivalCityWorld.chunks(dim, post.getX(), post.getZ(), RivalCityLayout.maxFootprint()))
            if (Claims.map(server).ownerAt(ch).filter(mine::equals).isPresent() && Claims.unclaim(server, ch, mine)) given.add(ch);
        long seed = level.getRandom().nextLong();
        RivalCityRules.Start start = RivalCityRules.start(1);
        UUID species = OwnershipData.get(server).settlement(t.id()).map(s -> s.species()).orElse(new UUID(0, 0));
        long today = WorldClock.day(server);
        RivalCity c = new RivalCity(UUID.randomUUID(), RivalCityRules.name(seed), species, 0xC9A227, RivalTrait.BUILDER, dim,
                post.getX(), RivalCity.UNPLACED, post.getZ(), 1, 1, start.citizens(), start.buildings(), start.stock(),
                0, 0, 0, -1, List.of(), "", today, today, true);
        data.put(c);
        RivalCityLayout.Site site = RivalCityWorld.lay(level, c);
        if (site != null && site != RivalCityLayout.Site.GOOD) {
            RivalCityWorld.forget(server, c.id());
            for (ChunkRef ch : given) Claims.claim(server, ch, mine, 0, p.getUUID());
            lastRefusal = site.name();
            p.displayClientMessage(Component.literal("The ground here won't take a city (" + site.name().toLowerCase()
                    + "): try another Claim Post.").withStyle(ChatFormatting.RED), true);
            return Optional.empty();
        }
        // The Claim Post makes way for the city (laying it may already have cleared the block).
        if (level.getBlockState(post).is(ClaimPosts.CLAIM_POST.get())) level.removeBlock(post, false);
        else ClaimPosts.removed(server, level, post);
        data.addCharter(t.id(), c.id());
        data.standing(c.id(), t.id(), TownSavedData.get(server).onlineDays(t.id()));
        RivalCities.join(server, c.id(), t.id(), HeldKind.CHARTERED, RivalCityRules.JOIN);
        RivalCities.putProgress(server, c.id(), t.id(), "trade", TradeRoute.OPEN, 1); // its road home is open from the start
        level.playSound(null, post, dev.primordia.neoforge.sound.PrimordiaSounds.TOWN_BELL.get(), SoundSource.BLOCKS, 2, 1);
        p.sendSystemMessage(Component.literal(c.name() + " is founded by charter of " + t.name() + ". It grows on its own, under a governor;"
                + " ride a road to it to link its Signal Post.").withStyle(ChatFormatting.GOLD));
        return Optional.of(data.get(c.id()).orElse(c));
    }
}
