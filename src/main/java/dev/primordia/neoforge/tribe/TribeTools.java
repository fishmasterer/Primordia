package dev.primordia.neoforge.tribe;

import dev.primordia.core.claim.Claimant;
import dev.primordia.core.sim.Roles;
import dev.primordia.core.tribe.OutfitRules;
import dev.primordia.core.tribe.HutPlan;
import dev.primordia.core.tribe.RivalTribe;
import dev.primordia.core.tribe.Tribe;
import dev.primordia.core.tribe.TribeCombatRules;
import dev.primordia.core.tribe.TribeGear;
import dev.primordia.core.tribe.TribeMember;
import dev.primordia.core.tribe.TribeOrder;
import dev.primordia.core.tribe.TribeRules;
import dev.primordia.core.tribe.TribeWork;
import dev.primordia.core.tribe.Weapon;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.claim.Claims;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.work.WorkData;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Spore's tribe tools on the server (brief T-a): the Armoury and which job takes which of its weapons, the Chief's Staff,
 * the Alarm Drum and Show. The Armoury is a hut raised by builders like any other; the chief uses it with an empty hand to
 * hang a design or change the picks. The settings live in {@link TribeGear}, saved with the tribe's work.
 *
 * <p>Multiplayer: only those who may command the tribe use the Armoury or raise the staff; any player of the tribe's side may
 * strike its drum. Show is worked out here on the server and sent with the Totem screen; it never touches PvP damage.
 */
public final class TribeTools {
    private TribeTools() {}

    static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(Primordia.MODID);
    static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(Primordia.MODID);
    static final DeferredRegister<EntityType<?>> ENTITIES = DeferredRegister.create(Registries.ENTITY_TYPE, Primordia.MODID);

    public static final DeferredBlock<AlarmDrumBlock> ALARM_DRUM = BLOCKS.register("alarm_drum",
            () -> new AlarmDrumBlock(BlockBehaviour.Properties.of().mapColor(MapColor.WOOD).strength(1.5f, 6.0f).sound(SoundType.WOOD)));
    public static final DeferredItem<BlockItem> ALARM_DRUM_ITEM = ITEMS.registerSimpleBlockItem("alarm_drum", ALARM_DRUM, new Item.Properties());
    /** The Chief's Staff: raised at the Totem it works for the whole tribe; held at a rival's Totem it makes a demand. */
    public static final DeferredItem<Item> CHIEF_STAFF = ITEMS.registerItem("tribe_chief_staff", p -> new Item(p) {
        @Override
        public void appendHoverText(net.minecraft.world.item.ItemStack stack, TooltipContext ctx, List<net.minecraft.network.chat.Component> lines,
                                    net.minecraft.world.item.TooltipFlag flag) {
            lines.add(net.minecraft.network.chat.Component.translatable("item.primordia.tribe_chief_staff.tip").withStyle(net.minecraft.ChatFormatting.GRAY));
        }
    }, new Item.Properties().stacksTo(1));

    public static final DeferredHolder<EntityType<?>, EntityType<ThrownSpear>> THROWN_SPEAR = ENTITIES.register("thrown_spear",
            () -> EntityType.Builder.<ThrownSpear>of(ThrownSpear::new, MobCategory.MISC)
                    .sized(0.3f, 0.3f).clientTrackingRange(4).updateInterval(10).build("thrown_spear"));

    /** How often the staff's reach and the alarm's end are looked at, ticks. */
    static final int TICK = 40;

    public static void register(IEventBus modBus) {
        BLOCKS.register(modBus);
        ITEMS.register(modBus);
        ENTITIES.register(modBus);
        modBus.addListener((BuildCreativeModeTabContentsEvent e) -> {
            if (e.getTabKey() == CreativeModeTabs.FUNCTIONAL_BLOCKS) e.accept(ALARM_DRUM_ITEM.get());
            if (e.getTabKey() == CreativeModeTabs.TOOLS_AND_UTILITIES) e.accept(CHIEF_STAFF.get());
        });
        NeoForge.EVENT_BUS.addListener(TribeTools::onUse);
        NeoForge.EVENT_BUS.addListener(Fishers::onRod); // pinning fishing spots (brief T3 extra)
        NeoForge.EVENT_BUS.addListener(TribeTools::onHurt);
        NeoForge.EVENT_BUS.addListener(TribeTools::onStrike);
        WorldClock.every(TICK, TribeTools::tick);
        DrumPosts.register();
        FoodPile.register(); // brief T4
    }

    // ---- reading ------------------------------------------------------------------------------------------------

    /** The tribe whose land holds {@code pos}, if any. */
    public static Optional<Tribe> tribeAt(MinecraftServer server, ServerLevel level, BlockPos pos) {
        return Claims.ownerAt(server, level.dimension(), pos).filter(c -> Claimant.SETTLEMENT.equals(c.kind()))
                .flatMap(c -> TribeSavedData.get(server).get(c.id()));
    }

    /** The players of the tribe's side who are online: its chief and the chief's teammates. */
    public static List<ServerPlayer> side(MinecraftServer server, Tribe t) {
        List<ServerPlayer> out = new ArrayList<>();
        for (ServerPlayer p : server.getPlayerList().getPlayers())
            if (p.getUUID().equals(t.chief()) || dev.primordia.neoforge.team.Teams.allied(server, t.chief(), p.getUUID())) out.add(p);
        return out;
    }

    /** The weapons the tribe owns: its Armoury's or old racks', and those an old camp's armoury gave it. */
    public static java.util.EnumSet<Weapon> owns(MinecraftServer server, Tribe t) {
        var out = TribeRoles.work(server, t).weapons();
        out.addAll(dev.primordia.neoforge.home.HomeCamps.freeRacks(server, t.id()));
        return out;
    }

    /** The weapon a member holds, read from the tool it shows. */
    public static Optional<Weapon> held(CreatureEntity c) {
        return Weapon.ofTool(c.tribeTool());
    }

    /** Where the staff's reach is centred now: on the chief when they are in the camp's world, else on the Totem. */
    public static Optional<net.minecraft.world.phys.Vec3> staffCentre(MinecraftServer server, Tribe t) {
        if (!TribeRoles.work(server, t).gear().staff()) return Optional.empty();
        ServerPlayer chief = server.getPlayerList().getPlayer(t.chief());
        if (chief != null && chief.isAlive() && chief.level().dimension().location().toString().equals(t.totem().dim()))
            return Optional.of(chief.position());
        BlockPos totem = Tribes.totemPos(t);
        return Optional.of(net.minecraft.world.phys.Vec3.atCenterOf(totem));
    }

    /** Whether a member stands within the staff's reach. */
    public static boolean underStaff(MinecraftServer server, Tribe t, LivingEntity member) {
        return staffCentre(server, t).map(at -> member.position().distanceToSqr(at) <= TribeRules.STAFF_RANGE * TribeRules.STAFF_RANGE)
                .orElse(false);
    }

    /** The tribe's Show (brief T6): racks and stands, members, its members' average outfit points, the staff. */
    public static double show(MinecraftServer server, Tribe t) {
        TribeWork w = TribeRoles.work(server, t);
        int tools = owns(server, t).size() + stands(w);
        ServerLevel level = Tribes.levelOf(server, t);
        double points = 0;
        int dressed = 0;
        if (level != null) for (TribeMember m : t.members()) {
            if (!(level.getEntity(m.id()) instanceof CreatureEntity c)) continue;
            double p = 0;
            for (OutfitRules.Stat s : OutfitRules.Stat.values()) p += Outfits.points(c, s);
            points += p;
            dressed++;
        }
        return TribeRules.standingShow(tools, t.population(), dressed == 0 ? 0 : points / dressed, w.gear().staff())
                + (dev.primordia.neoforge.home.HomeGreatBone.has(server, t.id()) ? dev.primordia.core.home.HomeFinds.GREAT_BONE_SHOW : 0); // a Great Bone at the Totem
    }

    /** Instruments the tribe can play. */
    static int stands(TribeWork w) {
        return w.stands().size();
    }

    /** Show in tenths, as the Totem screen shows it. */
    public static int showTenths(MinecraftServer server, Tribe t) {
        return (int) Math.round(show(server, t) * 10);
    }

    // ---- the chief's uses ---------------------------------------------------------------------------------------

    static void onUse(PlayerInteractEvent.RightClickBlock e) {
        if (!(e.getEntity() instanceof ServerPlayer p) || e.getHand() != InteractionHand.MAIN_HAND || !(e.getLevel() instanceof ServerLevel level)) return;
        BlockPos pos = e.getPos();
        if (p.getMainHandItem().is(CHIEF_STAFF.get()) && level.getBlockState(pos).is(Primordia.TOTEM.get())) {
            Optional<Tribe> t = tribeAt(p.server, level, pos);
            if (t.isEmpty() || !t.get().chief().equals(p.getUUID())) return;
            e.setCanceled(true);
            e.setCancellationResult(InteractionResult.SUCCESS);
            raiseStaff(p, t.get());
            return;
        }
        if (p.isShiftKeyDown() || !p.getMainHandItem().isEmpty()) return;
        Optional<Tribe> t = tribeAt(p.server, level, pos);
        if (t.isEmpty() || !TribeRoles.mayCommand(p, t.get())) return;
        Optional<HutPlan> h = TribeHuts.hutAt(p.server, t.get(), level, pos);
        if (h.isEmpty() || !h.get().done() || h.get().kind() != dev.primordia.core.tribe.HutKind.ARMOURY && !h.get().kind().rack()) return;
        e.setCanceled(true);
        e.setCancellationResult(InteractionResult.SUCCESS);
        if (hang(p, t.get())) {
            level.playSound(null, pos, SoundEvents.SMITHING_TABLE_USE, SoundSource.BLOCKS, 0.8f, 1.0f);
            return;
        }
        nextPicks(p.server, t.get()).ifPresent(g -> {
            Notify.bar(p, Notify.Tone.NEWS, "tribe.tools.picks", name(g.pick(Roles.HUNTER)), name(g.pick(Roles.GUARD)));
            level.playSound(null, pos, SoundEvents.ARMOR_EQUIP_LEATHER.value(), SoundSource.BLOCKS, 0.8f, 1.0f);
        });
    }

    private static net.minecraft.network.chat.Component name(Weapon w) {
        return Notify.text("tribe.tools.weapon." + w.id());
    }

    /**
     * The chief hangs the design of the claws they wear: kin who carry its kind get its look and half its strength
     * ({@link dev.primordia.core.tribe.KinBlows#designAttack}). The weapon stays theirs. Returns false with nothing new to hang.
     */
    public static boolean hang(ServerPlayer p, Tribe t) {
        Optional<dev.primordia.core.weapon.Design> d = dev.primordia.neoforge.weapon.Weapons.worn(p).stream().map(dev.primordia.core.weapon.Weapon::design)
                .filter(x -> x.family() == dev.primordia.core.weapon.Piece.Family.CLAW).findFirst();
        if (d.isEmpty() || !TribeRoles.mayCommand(p, t)) return false;
        TribeWorkData data = TribeWorkData.get(p.server);
        TribeWork w = data.of(t);
        TribeGear g = w.gear().withDesign(d.get());
        if (g.equals(w.gear())) return false;
        data.put(w.withGear(g));
        TribeRoles.recheck(p.server, t);
        Weapon kind = dev.primordia.core.tribe.KinBlows.kindOf(d.get());
        Notify.bar(p, Notify.Tone.NEWS, "tribe.tools.hung", name(kind), Math.round(dev.primordia.core.tribe.KinBlows.designAttack(d) * 100));
        return true;
    }

    /** Picks the weapon a job takes, or the next one the tribe owns when it doesn't own that. */
    public static boolean pick(ServerPlayer p, Tribe t, String role, Weapon weapon) {
        if (!TribeRoles.mayCommand(p, t) || !TribeCombatRules.fighter(role)) return false;
        var owns = owns(p.server, t);
        if (owns.isEmpty()) return false;
        Weapon[] all = Weapon.values();
        while (!owns.contains(weapon)) weapon = all[(weapon.ordinal() + 1) % all.length];
        put(p.server, t, TribeRoles.work(p.server, t).gear().withPick(role, weapon));
        return true;
    }

    /** The next pair of picks for hunters and guards, out of the weapons the tribe owns. Returns the gear after it. */
    public static Optional<TribeGear> nextPicks(MinecraftServer server, Tribe t) {
        List<Weapon> own = List.copyOf(owns(server, t));
        if (own.isEmpty()) return Optional.empty();
        TribeGear g = TribeRoles.work(server, t).gear();
        int n = own.size(), at = Math.max(0, own.indexOf(g.pick(Roles.HUNTER))) * n + Math.max(0, own.indexOf(g.pick(Roles.GUARD)));
        at = (at + 1) % (n * n);
        TribeGear next = g.withPick(Roles.HUNTER, own.get(at / n)).withPick(Roles.GUARD, own.get(at % n));
        put(server, t, next);
        return Optional.of(next);
    }

    private static void put(MinecraftServer server, Tribe t, TribeGear g) {
        TribeWorkData data = TribeWorkData.get(server);
        data.put(data.of(t).withGear(g));
        TribeRoles.recheck(server, t);
    }

    /** The chief raises the staff at the Totem: the whole tribe has it from now on. The item is kept for demands. */
    public static boolean raiseStaff(ServerPlayer p, Tribe t) {
        TribeWorkData data = TribeWorkData.get(p.server);
        TribeWork w = data.of(t);
        if (w.gear().staff()) {
            Notify.bar(p, Notify.Tone.NOTE, "tribe.tools.staff_already", t.name());
            return false;
        }
        data.put(w.withGear(w.gear().withStaff(true)));
        ServerLevel level = p.serverLevel();
        BlockPos totem = Tribes.totemPos(t);
        level.playSound(null, totem, SoundEvents.BELL_RESONATE, SoundSource.PLAYERS, 0.8f, 1.2f);
        level.sendParticles(net.minecraft.core.particles.ParticleTypes.HAPPY_VILLAGER, totem.getX() + 0.5, totem.getY() + 1.5, totem.getZ() + 0.5, 12, 0.5, 0.6, 0.5, 0);
        Notify.eventAll(p.server, side(p.server, t).stream().map(ServerPlayer::getUUID).toList(), "tribe", "tribe.tools.staff_raised", t.name());
        TribeRoles.recheck(p.server, t);
        return true;
    }

    /** A member under the staff holds a tenth longer: what reaches it is cut. Never a player: PvP is untouched. */
    static void onHurt(LivingIncomingDamageEvent e) {
        if (!(e.getEntity() instanceof CreatureEntity c) || c.level().isClientSide() || c.groupOwner().isEmpty()) return;
        Optional<Tribe> t = TribeRoles.tribeOf(c);
        if (t.isEmpty() || !underStaff(c.getServer(), t.get(), c)) return;
        e.setAmount(TribeRules.staffedDamage(e.getAmount()));
    }

    // ---- the alarm drum -----------------------------------------------------------------------------------------

    /** A drum was put down: it is the tribe's whose land it stands on. */
    static void drumPlaced(ServerLevel level, BlockPos pos) {
        tribeAt(level.getServer(), level, pos).ifPresent(t -> {
            TribeWorkData data = TribeWorkData.get(level.getServer());
            TribeWork w = data.of(t);
            data.put(w.withGear(w.gear().withDrum(spot(level, pos))));
        });
    }

    static void drumRemoved(ServerLevel level, BlockPos pos) {
        TribeGear.Spot s = spot(level, pos);
        TribeWorkData data = TribeWorkData.get(level.getServer());
        for (Tribe t : TribeSavedData.get(level.getServer()).all()) {
            TribeWork w = data.of(t);
            if (w.gear().drums().contains(s)) data.put(w.withGear(w.gear().withoutDrum(s)));
        }
    }

    /** Turns a drum's redstone signal on or off where it stands ({@link AlarmDrumBlock}). */
    static void drumSignal(MinecraftServer server, TribeGear.Spot s, boolean on) {
        ServerLevel level = server.getLevel(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.DIMENSION,
                net.minecraft.resources.ResourceLocation.parse(s.dim())));
        if (level != null) AlarmDrumBlock.power(level, new BlockPos(s.x(), s.y(), s.z()), on);
    }

    /** Whether the drum here belongs to a tribe that is called to arms right now. */
    static boolean toArmsAt(ServerLevel level, BlockPos pos) {
        TribeGear.Spot s = spot(level, pos);
        TribeWorkData data = TribeWorkData.get(level.getServer());
        for (Tribe t : TribeSavedData.get(level.getServer()).all()) {
            TribeWork w = data.of(t);
            if (w.gear().toArms() && w.gear().drums().contains(s)) return true;
        }
        return false;
    }

    static TribeGear.Spot spot(ServerLevel level, BlockPos pos) {
        return new TribeGear.Spot(level.dimension().location().toString(), pos.getX(), pos.getY(), pos.getZ());
    }

    /** Whether this player is of the side of the tribe whose land the drum stands on; they are told if not. */
    static boolean mayUseDrum(ServerPlayer p, ServerLevel level, BlockPos pos) {
        Optional<Tribe> t = tribeAt(p.server, level, pos);
        if (t.isEmpty()) return false;
        if (Tribes.friendly(p.server, p.getUUID(), new Claimant(Claimant.SETTLEMENT, t.get().id()))) return true;
        Notify.bar(p, Notify.Tone.NOTE, "tribe.tools.drum_not_yours", t.get().name());
        return false;
    }

    /** A player strikes a drum. Only the tribe's own side can; a drum on no tribe's land is only a drum. */
    static boolean strike(ServerPlayer p, ServerLevel level, BlockPos pos) {
        Optional<Tribe> t = tribeAt(p.server, level, pos);
        level.playSound(null, pos, SoundEvents.NOTE_BLOCK_BASEDRUM.value(), SoundSource.BLOCKS, 1.6f, 0.6f);
        if (!mayUseDrum(p, level, pos)) return false;
        if (!TribeRoles.work(p.server, t.get()).gear().drums().contains(spot(level, pos))) drumPlaced(level, pos);
        if (RivalRaids.raidOn(t.get().id()).isEmpty()) {
            if (!DrumPosts.foeAbout(level, t.get(), pos)) {
                Notify.bar(p, Notify.Tone.NOTE, "tribe.tools.drum_no_raid");
                return false;
            }
            if (TribeRoles.order(p.server, t.get().id()) != TribeOrder.WORK) {
                Notify.bar(p, Notify.Tone.NOTE, "tribe.tools.drum_order");
                return false;
            }
        }
        return DrumPosts.call(level, t.get(), pos, p.getName().getString());
    }

    /**
     * The alarm sounds: every grown member takes a weapon and holds the Totem (the Hold order) until the raid ends.
     * With no raid on, the drum only booms. {@code by} is who struck it, for the line every member of the side reads.
     */
    public static boolean sound(MinecraftServer server, Tribe t, String by) {
        if (RivalRaids.raidOn(t.id()).isEmpty()) {
            for (ServerPlayer p : side(server, t)) Notify.bar(p, Notify.Tone.NOTE, "tribe.tools.drum_no_raid");
            return false;
        }
        TribeWorkData data = TribeWorkData.get(server);
        TribeWork w = data.of(t);
        if (w.gear().toArms()) return false;
        data.put(w.withGear(w.gear().sounded(w.order())));
        ServerLevel level = Tribes.levelOf(server, t);
        if (level != null) for (TribeGear.Spot s : w.gear().drums()) {
            level.playSound(null, new BlockPos(s.x(), s.y(), s.z()), SoundEvents.NOTE_BLOCK_BASEDRUM.value(), SoundSource.BLOCKS, 2f, 0.5f);
            AlarmDrumBlock.pulse(level, new BlockPos(s.x(), s.y(), s.z())); // then it listens again for who comes where (DrumPosts)
        }
        for (ServerPlayer p : side(server, t)) Notify.alert(p, "tribe.tools.to_arms", t.name(), by);
        TribeRoles.setOrder(server, TribeSavedData.get(server).get(t.id()).orElse(t), TribeOrder.HOLD);
        RivalRaids.raidOn(t.id()).flatMap(r -> RivalSavedData.get(server).get(r.rival))
                .ifPresent(r -> Tactics.alarm(server, t, new net.minecraft.world.phys.Vec3(r.camp().x() - t.totem().x(), 0, r.camp().z() - t.totem().z())));
        return true;
    }

    /** A raid began: a guard strikes the tribe's drum, if it has one and a guard to strike it. */
    static void raidBegan(MinecraftServer server, Tribe t) {
        TribeWork w = TribeRoles.work(server, t);
        if (w.gear().drums().isEmpty()) return;
        boolean guard = t.members().stream().anyMatch(m -> dev.primordia.core.sim.Roles.GUARD.equals(m.role()));
        if (guard) sound(server, t, Notify.text("tribe.tools.a_guard").getString());
    }

    /** The alarm ends with the raid: everyone goes back to the order they had. Checked every {@link #TICK}. */
    static void tick(MinecraftServer server) {
        TribeWorkData data = TribeWorkData.get(server);
        for (Tribe t : TribeSavedData.get(server).all()) {
            TribeWork w = data.of(t);
            if (!w.gear().toArms() || RivalRaids.raidOn(t.id()).isPresent()) continue;
            TribeOrder back = w.gear().before();
            data.put(w.withGear(w.gear().stoodDown()));
            DrumPosts.over(server, t);
            for (TribeGear.Spot s : w.gear().drums()) drumSignal(server, s, false);
            for (ServerPlayer p : side(server, t)) Notify.bar(p, Notify.Tone.NEWS, "tribe.tools.stand_down", t.name());
            TribeRoles.setOrder(server, t, back);
        }
    }

    // ---- weapons in a fight ---------------------------------------------------------------------------------------

    /** Each rival Totem's blows taken from members' weapons this session (a restart lets it stand again). */
    static final dev.primordia.neoforge.util.ServerScoped<Map<UUID, Integer>> BLOWS = dev.primordia.neoforge.util.ServerScoped.of(() -> new HashMap<>()); // memory-only: a raid needs the chief there

    /**
     * One member's blow on a rival's Totem with the weapon it holds. Returns whether the Totem fell. Only the rival's
     * own player tribe can fell it, as only its chief can break it by hand ({@link Rivals#mayConquer}).
     */
    public static boolean blow(ServerLevel level, RivalTribe r, Optional<Weapon> weapon) {
        int chop = TribeCombatRules.chop(weapon);
        if (chop == 0 || r.won() || !r.totemStanding() || !attacking(level.getServer(), r)) return false;
        return damageTotem(level, r, chop);
    }

    /** Takes {@code points} from a standing rival Totem's {@link TribeCombatRules#CHOP_HP}. Returns whether it fell. */
    static boolean damageTotem(ServerLevel level, RivalTribe r, int points) {
        int now = BLOWS.get().merge(r.id(), points, Integer::sum);
        BlockPos at = new BlockPos(r.camp().x(), r.camp().y(), r.camp().z());
        level.playSound(null, at, SoundEvents.ZOMBIE_ATTACK_WOODEN_DOOR, SoundSource.HOSTILE, 0.7f, 1.2f);
        level.sendParticles(new net.minecraft.core.particles.BlockParticleOption(net.minecraft.core.particles.ParticleTypes.BLOCK,
                level.getBlockState(at)), at.getX() + 0.5, at.getY() + 1, at.getZ() + 0.5, 6, 0.3, 0.4, 0.3, 0.05);
        if (now < TribeCombatRules.CHOP_HP) return false;
        BLOWS.get().remove(r.id());
        level.destroyBlock(at, false);
        return true;
    }

    /**
     * Whether the rival's own tribe means to attack it now ({@link TribeCombatRules#meansToAttack}), and its chief or a
     * teammate is the one who may conquer it ({@link Rivals#mayConquer} by hand asks the same of a player).
     */
    public static boolean attacking(MinecraftServer server, RivalTribe r) {
        if (RivalCamps.holdsOff(server, r.id())) return false; // a gift was just given: a blow by hand ends the peace first
        boolean hostile = dev.primordia.core.tribe.RivalRules.mood(Rivals.meter(server, r)) == dev.primordia.core.tribe.RivalRules.Mood.HOSTILE;
        Long struck = STRUCK.get().get(r.id());
        boolean lately = struck != null && server.overworld().getGameTime() - struck <= TribeCombatRules.STRUCK_TICKS;
        return TribeCombatRules.meansToAttack(hostile, r.raid().guardsDefeated() > 0, lately);
    }

    /** Rival → game time its own tribe's chief (or a teammate) last struck one of its members. Memory only. */
    static final dev.primordia.neoforge.util.ServerScoped<Map<UUID, Long>> STRUCK = dev.primordia.neoforge.util.ServerScoped.of(() -> new HashMap<>()); // memory-only: a fight's intent lasts half a minute

    /** A player hurt a rival's member: if they may conquer that rival, its tribe now means to attack it. */
    static void onStrike(net.neoforged.neoforge.event.entity.living.LivingDamageEvent.Post e) {
        if (!(e.getSource().getEntity() instanceof ServerPlayer p) || !(e.getEntity() instanceof CreatureEntity c)) return;
        RivalCamps.rivalOf(c).flatMap(id -> RivalSavedData.get(p.server).get(id))
                .filter(r -> Rivals.mayConquer(p, r)).ifPresent(r -> STRUCK.get().put(r.id(), p.server.overworld().getGameTime()));
    }

    /** For tests: the tribe struck this rival just now. */
    public static void forTestsStruck(MinecraftServer server, UUID rival) {
        STRUCK.get().put(rival, server.overworld().getGameTime());
    }

    /** For tests: blows a rival Totem has taken. */
    public static int blows(UUID rival) {
        return BLOWS.get().getOrDefault(rival, 0);
    }

    /**
     * A member with a weapon, following the chief, hacks at a rival Totem it stands next to while the chief is near
     * (Spore's raid: weapons break buildings; the axe best). Runs beside the fighting goals.
     */
    static final class ChopGoal extends Goal {
        private final CreatureEntity c;
        private int next;
        private RivalTribe target;

        ChopGoal(CreatureEntity c) {
            this.c = c;
            setFlags(EnumSet.of(Flag.LOOK));
        }

        @Override
        public boolean canUse() {
            if (c.tickCount < next || c.getTarget() != null || held(c).isEmpty() || !TribeGoals.follows(c)) return false;
            if (!(c.level() instanceof ServerLevel level)) return false;
            next = c.tickCount + TribeCombatRules.CHOP_TICKS;
            Optional<Tribe> t = TribeRoles.tribeOf(c);
            if (t.isEmpty()) return false;
            ServerPlayer chief = level.getServer().getPlayerList().getPlayer(t.get().chief());
            if (chief == null || chief.distanceToSqr(c) > 16 * 16) return false;
            target = Rivals.campAround(level.getServer(), level.dimension().location().toString(), c.blockPosition())
                    .filter(r -> r.tribe().equals(t.get().id()) && !r.won() && r.totemStanding() && attacking(level.getServer(), r)
                            && c.distanceToSqr(r.camp().x() + 0.5, r.camp().y(), r.camp().z() + 0.5) <= 3.5 * 3.5)
                    .orElse(null);
            return target != null;
        }

        @Override
        public boolean canContinueToUse() { return false; }

        @Override
        public void start() {
            c.getLookControl().setLookAt(target.camp().x() + 0.5, target.camp().y() + 1, target.camp().z() + 0.5);
            c.swing(InteractionHand.MAIN_HAND, true);
            blow((ServerLevel) c.level(), target, held(c));
        }
    }

    /** A member holding a spear throws it at a target 3.5 to 10 blocks off, every {@link TribeCombatRules#THROW_TICKS}. */
    static final class ThrowGoal extends Goal {
        private final CreatureEntity c;
        private int next;

        ThrowGoal(CreatureEntity c) {
            this.c = c;
            setFlags(EnumSet.noneOf(Flag.class));
        }

        @Override
        public boolean canUse() {
            LivingEntity t = c.getTarget();
            if (t == null || c.tickCount < next || c.isBaby() || c.isDowned() || !t.isAlive()) return false;
            return TribeCombatRules.throwsAt(held(c), c.distanceTo(t)) && c.getSensing().hasLineOfSight(t);
        }

        @Override
        public boolean canContinueToUse() { return false; }

        @Override
        public void start() {
            next = c.tickCount + TribeCombatRules.THROW_TICKS;
            LivingEntity t = c.getTarget();
            c.getLookControl().setLookAt(t, 30, 30);
            c.swing(InteractionHand.MAIN_HAND, true);
            ThrownSpear.launch(c, t, c.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.ATTACK_DAMAGE) * TribeCombatRules.THROW_DAMAGE);
        }
    }

    /** The goals a tribe member gets for its weapon. */
    static void addGoals(CreatureEntity c, net.minecraft.world.entity.ai.goal.GoalSelector goals) {
        goals.addGoal(2, new ThrowGoal(c));
        goals.addGoal(1, new KinFight.BraceGoal(c));
        Tactics.addGoals(c, goals);
        goals.addGoal(TribeGoals.ROLE_PRIORITY, new ChopGoal(c));
    }
}
