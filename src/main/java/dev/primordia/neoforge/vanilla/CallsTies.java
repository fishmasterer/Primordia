package dev.primordia.neoforge.vanilla;

import dev.primordia.core.civ.Town;
import dev.primordia.core.progress.VanillaMilestones;
import dev.primordia.core.stage.Stage;
import dev.primordia.core.tribe.MusicRules;
import dev.primordia.neoforge.civ.TownChests;
import dev.primordia.neoforge.data.Journals;
import dev.primordia.neoforge.progress.Progression;
import dev.primordia.neoforge.stage.Stages;
import dev.primordia.neoforge.tribe.RivalMusic;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.village.poi.PoiManager;
import net.minecraft.world.entity.ai.village.poi.PoiTypes;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.state.properties.NoteBlockInstrument;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.AdvancementEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.entity.player.TradeWithVillagerEvent;
import net.neoforged.neoforge.event.level.NoteBlockEvent;

import java.util.Optional;

/**
 * The calls Sky made on the second vanilla audit, each with its balance guard ({@code docs/vanilla-gameplay.md}):
 * vanilla milestones pay a little DNA (finding 3), a village on your town's land gives homes and trade (finding 8), a
 * goat horn or a note block plays along in a tribe's performance (finding 10), and the Ender Dragon pays once (finding 16).
 */
public final class CallsTies {
    private CallsTies() {}

    /** Homes a vanilla village on your town's land adds at most. */
    public static final int VILLAGE_HOMES_MOST = 10;
    /** Money a trade with a villager on your town's land pays the town. */
    public static final int TRADE_MONEY = 2;
    /** How far a note block reaches a player in a performance. */
    static final double NOTE_RANGE = 6;
    /** The Ender Dragon's first fall: DNA for whoever brings it down. */
    public static final int DRAGON_DNA = 40;

    public static void register() {
        NeoForge.EVENT_BUS.addListener(CallsTies::advancement);
        NeoForge.EVENT_BUS.addListener(CallsTies::goatHorn);
        NeoForge.EVENT_BUS.addListener(CallsTies::noteBlock);
        NeoForge.EVENT_BUS.addListener(CallsTies::trade);
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.entity.living.LivingDeathEvent e) -> {
            if (e.getEntity() instanceof net.minecraft.world.entity.boss.enderdragon.EnderDragon && e.getSource().getEntity() instanceof ServerPlayer p) dragon(p);
        });
        // Riding your own creature was taken out: a player saved on their creature's back gets down when they come in.
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.entity.player.PlayerEvent.PlayerLoggedInEvent e) -> {
            if (e.getEntity() instanceof ServerPlayer p) offOwnCreature(p);
        });
    }

    /** Puts {@code p} down off a pack creature of their own, left from when creatures could be ridden. A Tide Pool sucker's host, a planet giant or anything else they ride is left alone. */
    public static boolean offOwnCreature(ServerPlayer p) {
        if (!(p.getVehicle() instanceof dev.primordia.neoforge.entity.CreatureEntity c) || c.roams() || !c.isTame() || !c.isOwnedBy(p)) return false;
        p.stopRiding();
        return true;
    }

    // ---- milestones ------------------------------------------------------------------------------------------------

    static void advancement(AdvancementEvent.AdvancementEarnEvent e) {
        if (!(e.getEntity() instanceof ServerPlayer p)) return;
        // Mock players earn real advancements as other game tests run (a kill, a breed): that DNA would throw off
        // their sums. The milestone test calls milestone() directly.
        if (dev.primordia.neoforge.util.SharedTestWorld.is(p.server)) return;
        milestone(p, e.getAdvancement().id().toString());
    }

    /** Pays a vanilla milestone if it counts. Returns the DNA paid. Public for tests. */
    public static int milestone(ServerPlayer p, String advancement) {
        String tally = VanillaMilestones.tally(advancement);
        boolean creature = Stage.CREATURE.equals(Stages.current(p)) && dev.primordia.neoforge.form.Forms.isEvolved(p);
        int dna = VanillaMilestones.pay(advancement, creature, Journals.get(p).extras().tally(tally) > 0);
        if (dna <= 0) return 0;
        Journals.tally(p, tally);
        Progression.giveDna(p, dna, "milestone");
        return dna;
    }

    /** The Ender Dragon's first fall for this player: DNA and the nearest star they don't know yet. Public for tests. */
    public static boolean dragon(ServerPlayer p) {
        String tally = "vanilla_milestone:ender_dragon";
        if (Journals.get(p).extras().tally(tally) > 0) return false;
        Journals.tally(p, tally);
        Progression.giveDna(p, DRAGON_DNA, "the Ender Dragon");
        dev.primordia.neoforge.voyage.Galaxies.revealNearest(p);
        return true;
    }

    // ---- tribe music -----------------------------------------------------------------------------------------------

    /** A goat horn blown during a performance answers a Tusk Horn call. Its own long cooldown keeps the crafted horn better. */
    static void goatHorn(PlayerInteractEvent.RightClickItem e) {
        if (e.getEntity() instanceof ServerPlayer p && e.getItemStack().is(Items.GOAT_HORN) && !p.getCooldowns().isOnCooldown(Items.GOAT_HORN))
            RivalMusic.played(p, MusicRules.Instrument.HORN);
    }

    /** A note block struck beside a player in a performance plays a drum (bass drum) or flute note for them. */
    static void noteBlock(NoteBlockEvent.Play e) {
        if (!(e.getLevel() instanceof ServerLevel level)) return;
        MusicRules.Instrument kind = instrument(e.getInstrument());
        if (kind == null) return;
        BlockPos at = e.getPos();
        for (ServerPlayer p : level.getEntitiesOfClass(ServerPlayer.class, new AABB(at).inflate(NOTE_RANGE)))
            if (RivalMusic.played(p, kind)) return; // one player's note, never a band's
    }

    /** The tribe instrument a note block's sound stands for, or null. */
    public static MusicRules.Instrument instrument(NoteBlockInstrument i) {
        return switch (i) {
            case BASEDRUM -> MusicRules.Instrument.DRUM;
            case FLUTE -> MusicRules.Instrument.FLUTE;
            default -> null;
        };
    }

    // ---- villages --------------------------------------------------------------------------------------------------

    /** How far from the Hall village beds are looked for. */
    static final int VILLAGE_RANGE = 64;

    /** Village beds on the town's land, as homes, in the Hall's level; 0 if it isn't loaded. */
    public static int villageHomes(net.minecraft.server.MinecraftServer server, Town t) {
        ServerLevel level = server.getLevel(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.DIMENSION,
                net.minecraft.resources.ResourceLocation.parse(t.hall().dim())));
        return level == null ? 0 : villageHomes(level, t, VILLAGE_RANGE);
    }

    /** Village beds on the town's land, as homes: ten at most, while that land is loaded. */
    public static int villageHomes(ServerLevel level, Town t, int radius) {
        BlockPos hall = new BlockPos(t.hall().x(), t.hall().y(), t.hall().z());
        if (!level.isLoaded(hall)) return 0;
        PoiManager poi = level.getPoiManager();
        long n = poi.findAll(h -> h.is(PoiTypes.HOME), pos -> TownChests.townAt(level.getServer(), level, pos).map(o -> o.id().equals(t.id())).orElse(false),
                hall, radius, PoiManager.Occupancy.ANY).limit(VILLAGE_HOMES_MOST).count();
        return (int) n;
    }

    /** A trade with a villager on a town's land pays that town a little, within the Town Chest's daily money cap. */
    static void trade(TradeWithVillagerEvent e) {
        if (!(e.getEntity() instanceof ServerPlayer p) || !(e.getAbstractVillager().level() instanceof ServerLevel level)) return;
        Optional<Town> t = TownChests.townAt(p.server, level, e.getAbstractVillager().blockPosition());
        if (t.isEmpty()) return;
        long day = dev.primordia.neoforge.clock.WorldClock.playedDay(p.server);
        var paid = TRADES.get();
        long key = day;
        int[] today = paid.computeIfAbsent(t.get().id(), k -> new int[]{(int) key, 0});
        if (today[0] != (int) key) { today[0] = (int) key; today[1] = 0; }
        if (today[1] + TRADE_MONEY > TRADE_MONEY_A_DAY) return;
        today[1] += TRADE_MONEY;
        dev.primordia.neoforge.money.Money.earnFund(p.server, t.get().id(), TRADE_MONEY, "a village trade");
    }

    /** Money village trades may pay a town in one day (ten trades). */
    public static final int TRADE_MONEY_A_DAY = 20;

    /** What village trades paid each town today: {day, money} (memory only: a restart forgives a day's count). */
    private static final dev.primordia.neoforge.util.ServerScoped<java.util.Map<java.util.UUID, int[]>> TRADES =
            dev.primordia.neoforge.util.ServerScoped.of(java.util.HashMap::new); // memory-only: a restart forgives one day of the count
}
