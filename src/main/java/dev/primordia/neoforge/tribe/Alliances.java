package dev.primordia.neoforge.tribe;

import dev.primordia.neoforge.util.Notify;

import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.api.event.WorldClockEvent;
import dev.primordia.core.companion.Order;
import dev.primordia.core.faction.RelationLedger;
import dev.primordia.core.faction.Side;
import dev.primordia.core.faction.Stance;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.ownership.Owner;
import dev.primordia.core.tribe.RivalBonds;
import dev.primordia.core.tribe.RivalBonds.Bond;
import dev.primordia.core.tribe.RivalRules;
import dev.primordia.core.tribe.RivalTribe;
import dev.primordia.core.tribe.Tribe;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.PrimordiaConfig;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.faction.Relations;
import dev.primordia.neoforge.progress.Progression;
import dev.primordia.neoforge.species.SpeciesRegistry;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ShieldItem;
import net.minecraft.world.item.TridentItem;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

/**
 * Rival feuds and living alliances (docs/rival-relations.md, release 1). Feuds: each pair of a tribe's rivals has a
 * meter in the relations ledger, and deliberate acts towards one rival ripple to the rivals it feuds with or is
 * friends with. Alliances: a rival won by Trade or Trials stays an ally that sends fighters when the tribe is
 * raided, sends a war party when you call your team at its Totem, calls for help at dawn, and can be armed with weapons. The rules are in
 * {@link RivalBonds}; this class is the Minecraft side.
 */
public final class Alliances {
    private Alliances() {}

    static final String TAG_HELPER = "PrimordiaAllyHelper", TAG_ATTACKER = "PrimordiaAllyAttacker";
    static final ResourceLocation ARMS_HEALTH = ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "ally_arms_health");
    static final ResourceLocation ARMS_DAMAGE = ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "ally_arms_damage");

    /** A war party following a chief: the ally, the chief, the fighters and when they go home. */
    record Party(UUID ally, UUID chief, List<CreatureEntity> fighters, long until) {}

    /** tribe → ally fighters in the current raid. */
    private static final dev.primordia.neoforge.util.ServerScoped<Map<UUID, List<CreatureEntity>>> helpers = dev.primordia.neoforge.util.ServerScoped.of(() -> new HashMap<>()); // memory-only: ally fighters in a raid now
    /** ally → its war party. */
    private static final dev.primordia.neoforge.util.ServerScoped<Map<UUID, Party>> parties = dev.primordia.neoforge.util.ServerScoped.of(() -> new HashMap<>()); // memory-only: war parties out now, sent home on restart
    /** ally → attackers spawned for its open call for help. */
    private static final dev.primordia.neoforge.util.ServerScoped<Map<UUID, List<CreatureEntity>>> attackers = dev.primordia.neoforge.util.ServerScoped.of(() -> new HashMap<>()); // memory-only: attackers for an open call for help
    /** Every entity this class spawned, so stray saved copies are dropped when their chunk loads. */
    private static final dev.primordia.neoforge.util.ServerScoped<Set<UUID>> ours = dev.primordia.neoforge.util.ServerScoped.of(() -> new HashSet<>()); // memory-only: entities spawned this session

    static void register() {
        WorldClock.every(20, Alliances::tick);
        NeoForge.EVENT_BUS.addListener((WorldClockEvent.DayBroke e) -> dawn(e.getServer()));
        NeoForge.EVENT_BUS.addListener((WorldClockEvent.NightFell e) -> dusk(e.getServer()));
        NeoForge.EVENT_BUS.addListener((EntityJoinLevelEvent e) -> {
            if (e.getLevel().isClientSide()) return;
            var tag = e.getEntity().getPersistentData();
            if ((tag.getBoolean(TAG_HELPER) || tag.getBoolean(TAG_ATTACKER)) && !ours.get().contains(e.getEntity().getUUID())) e.setCanceled(true);
        });
        NeoForge.EVENT_BUS.addListener(Alliances::struck);
        NeoForge.EVENT_BUS.addListener((ServerStoppingEvent e) -> reset());
    }

    static boolean enabled() {
        return PrimordiaConfig.get(PrimordiaConfig.ALLIANCES);
    }

    // ---- reading ----------------------------------------------------------------------------------------------

    static Side side(RivalTribe r) {
        return Side.tribe(r.id());
    }

    public static int pairMeter(MinecraftServer server, RivalTribe a, RivalTribe b) {
        return Relations.get(server, side(a), side(b)).meter();
    }

    public static Bond bond(MinecraftServer server, RivalTribe a, RivalTribe b) {
        return RivalBonds.bond(pairMeter(server, a, b));
    }

    public static Stance stance(MinecraftServer server, RivalTribe r) {
        return Relations.get(server, Side.tribe(r.tribe()), side(r)).stance();
    }

    /** A live ally: won by Trade or Trials and still Allied. */
    public static boolean isAlly(MinecraftServer server, RivalTribe r) {
        return RivalBonds.isAlly(r, stance(server, r));
    }

    /**
     * Whether {@code e} belongs to a rival that stands with {@code member}'s tribe: one of the ally's camp, or a
     * fighter it sent. A tribe member never keeps fighting one, even if the fight began before the alliance.
     */
    public static boolean standsWith(CreatureEntity member, LivingEntity e) {
        MinecraftServer server = member.getServer();
        if (server == null || member.groupOwner().isEmpty() || RivalRaids.isRaider(e)) return false;
        Optional<UUID> rival = RivalCamps.rivalOf(e);
        if (rival.isEmpty() && e instanceof CreatureEntity o && o.getPersistentData().getBoolean(TAG_HELPER))
            rival = o.groupOwner().map(Owner::id);
        if (rival.isEmpty()) return false;
        UUID tribe = member.groupOwner().get().id();
        return RivalSavedData.get(server).get(rival.get()).filter(r -> r.tribe().equals(tribe) && isAlly(server, r)).isPresent();
    }

    public static int armsLevel(MinecraftServer server, RivalTribe r) {
        return RivalBonds.armsLevel(AllianceSavedData.get(server).get(r.id()).weapons());
    }

    /** The extra line on the rival card: its feuds and friendships, and the alliance. */
    public static String cardNote(MinecraftServer server, RivalTribe r) {
        List<String> parts = new ArrayList<>();
        for (RivalTribe b : Rivals.of(server, r.tribe())) {
            if (b.id().equals(r.id())) continue;
            Bond bond = bond(server, r, b);
            if (bond != Bond.NONE) parts.add(bond.words + " the " + b.name());
        }
        if (r.offers(Rivals.meter(server, r))) parts.add("They offer to join: use their Totem with an empty hand");
        if (RivalBonds.allyRoute(r)) {
            if (isAlly(server, r)) parts.add("Ally, arms " + armsLevel(server, r) + " of " + RivalBonds.MAX_ARMS);
            else parts.add("Alliance broken");
            if (AllianceSavedData.get(server).get(r.id()).callOpen()) parts.add("Calls for help!");
        }
        return String.join(", ", parts);
    }

    // ---- feuds --------------------------------------------------------------------------------------------------

    /**
     * Deals the pair meters between a tribe's rivals that have none yet (new rivals, or worlds saved before feuds).
     * Every tribe of three rivals gets one feud, one wary pair and one friendship.
     */
    public static void dealPairs(MinecraftServer server, UUID tribe) {
        List<RivalTribe> rivals = Rivals.of(server, tribe);
        if (rivals.size() < 2) return;
        RelationLedger ledger = Relations.ledger(server);
        long seed = tribe.getMostSignificantBits() ^ tribe.getLeastSignificantBits();
        for (int i = 0; i < rivals.size(); i++)
            for (int j = i + 1; j < rivals.size(); j++) {
                RivalTribe a = rivals.get(i), b = rivals.get(j);
                if (ledger.known(side(a), side(b))) continue;
                Relations.change(server, side(a), side(b), RivalBonds.pairStart(a.index(), b.index(), seed));
            }
    }

    /**
     * The player's tribe did something to rival {@code a} that moved its meter by {@code delta}: every other placed,
     * unwon rival that feuds with or is friends with {@code a} reacts once. Ripples never ripple.
     */
    public static void ripple(MinecraftServer server, RivalTribe a, int delta) {
        if (delta == 0) return;
        for (RivalTribe b : Rivals.of(server, a.tribe())) {
            if (b.id().equals(a.id()) || b.won() || !b.placed()) continue;
            int d = RivalBonds.ripple(pairMeter(server, a, b), delta);
            if (d == 0) continue;
            moveAndTell(server, b, d, "The " + b.name() + " heard what you did " + (delta > 0 ? "for" : "to") + " the " + a.name() + ".");
        }
    }

    /** Rival {@code won} was just won: one-off ripples to the others, and an alliance if it was won by Trade or Trials. */
    public static void onWin(MinecraftServer server, RivalTribe won) {
        RivalTribe.Route route = won.wonBy().orElse(null);
        if (route == null) return;
        for (RivalTribe b : Rivals.of(server, won.tribe())) {
            if (b.id().equals(won.id()) || b.won() || !b.placed()) continue;
            int d = RivalBonds.winRipple(pairMeter(server, won, b), route) + dev.primordia.core.tribe.RivalWants.WORD_SPREADS; // every win is heard of
            if (d == 0) continue;
            moveAndTell(server, b, d, "The " + b.name() + " heard that the " + won.name() + (route == RivalTribe.Route.RAID ? " fell to you." : " joined you."));
        }
        if (!RivalBonds.allyRoute(won)) return;
        Side mine = Side.tribe(won.tribe());
        int meter = Rivals.meter(server, won);
        if (meter < dev.primordia.core.faction.RelationRules.ALLY_MIN)
            Relations.change(server, mine, side(won), dev.primordia.core.faction.RelationRules.ALLY_MIN - meter);
        Relations.setStance(server, mine, side(won), Stance.ALLIED);
        tellChief(server, won.tribe(), Notify.text("tribe.alliances.now_stand_with_as", won.name()).withStyle(ChatFormatting.GOLD));
    }

    /** Moves the player's meter with {@code b} and tells the chief when its mood changes. */
    static void moveAndTell(MinecraftServer server, RivalTribe b, int delta, String why) {
        RivalRules.Mood before = RivalRules.mood(Rivals.meter(server, b));
        change(server, b, delta);
        RivalRules.Mood after = RivalRules.mood(Rivals.meter(server, b));
        if (before != after)
            tellChief(server, b.tribe(), Notify.text("tribe.alliances.they_are_now", why, after.name().toLowerCase(java.util.Locale.ROOT))
                    .withStyle(after == RivalRules.Mood.HOSTILE ? ChatFormatting.RED : ChatFormatting.YELLOW));
        if (delta > 0) RivalMeetings.offerIfReady(server, b.id());
    }

    /** Moves the player's meter with {@code r}, announcing an alliance that breaks. */
    static RelationLedger.Change change(MinecraftServer server, RivalTribe r, int delta) {
        RelationLedger.Change c = Relations.change(server, Side.tribe(r.tribe()), side(r), delta);
        if (c.before().stance() == Stance.ALLIED && c.after().stance() != Stance.ALLIED)
            tellChief(server, r.tribe(), Notify.text("tribe.alliances.no_longer_stand_with", r.name())
                    .withStyle(ChatFormatting.RED));
        return c;
    }

    // ---- the ally's Totem --------------------------------------------------------------------------------------

    /** Whether an item counts as a weapon to arm an ally: swords, axes, bows, crossbows, tridents and shields. */
    public static boolean isWeapon(ItemStack s) {
        return s.is(ItemTags.SWORDS) || s.is(ItemTags.AXES) || s.getItem() instanceof BowItem || s.getItem() instanceof CrossbowItem
                || s.getItem() instanceof TridentItem || s.getItem() instanceof ShieldItem;
    }

    /** The chief used a won rival's Totem. Returns false to fall back to the old message (a raided rival). */
    static boolean use(ServerPlayer p, RivalTribe r, ItemStack held) {
        if (!RivalBonds.allyRoute(r)) return false;
        MinecraftServer server = p.server;
        boolean ally = isAlly(server, r);
        if (isWeapon(held)) {
            if (!ally) {
                p.displayClientMessage(Notify.text("tribe.alliances.will_not_take_weapons", r.name()), true);
                return true;
            }
            AllianceSavedData data = AllianceSavedData.get(server);
            AllianceSavedData.Ally a = data.get(r.id());
            if (!RivalBonds.takesWeapon(a.weapons())) {
                p.displayClientMessage(Notify.text("tribe.alliances.are_as_well_armed", r.name()), true);
                return true;
            }
            String name = held.getHoverName().getString();
            held.shrink(1);
            int before = RivalBonds.armsLevel(a.weapons());
            data.put(r.id(), a.withWeapons(a.weapons() + 1));
            int level = RivalBonds.armsLevel(a.weapons() + 1);
            p.level().playSound(null, p.blockPosition(), PrimordiaSounds.ALLIANCE.get(), SoundSource.NEUTRAL, 0.8f, 1.0f);
            int toNext = RivalBonds.WEAPONS_PER_LEVEL - (a.weapons() + 1) % RivalBonds.WEAPONS_PER_LEVEL;
            p.displayClientMessage(Component.literal(level > before
                    ? "The " + r.name() + " are better armed: level " + level + " of " + RivalBonds.MAX_ARMS + "."
                    : "The " + r.name() + " take your " + name + " (" + toNext + " more for the next arms level)."), true);
            return true;
        }
        if (held.get(net.minecraft.core.component.DataComponents.FOOD) != null) {
            held.shrink(1);
            change(server, r, RivalRules.METER_GIFT);
            p.level().playSound(null, p.blockPosition(), PrimordiaSounds.TRIBE_AGREE.get(), SoundSource.NEUTRAL, 0.8f, 1.2f);
            p.displayClientMessage(Notify.text("tribe.alliances.accept_gift", r.name()), true);
            return true;
        }
        p.displayClientMessage(Component.literal(ally
                ? "The " + r.name() + " stand with you (arms level " + armsLevel(server, r) + " of " + RivalBonds.MAX_ARMS
                        + "). Give them weapons to arm them, or call your team with the Bone Whistle here for a war party."
                : "The " + r.name() + " are cold towards you (" + RivalRules.mood(Rivals.meter(server, r)).name().toLowerCase(java.util.Locale.ROOT)
                        + "). Bring food to win them back."), true);
        return true;
    }

    /** One of an ally's own was killed by the tribe's side: the attack penalty, and its ripples. */
    static void allyKilled(MinecraftServer server, RivalTribe r) {
        if (!RivalBonds.allyRoute(r)) return;
        int delta = r.personality().attack(RivalRules.METER_ATTACK);
        tellChief(server, r.tribe(), Notify.text("tribe.alliances.saw_kill_one_their", r.name()).withStyle(ChatFormatting.RED));
        change(server, r, delta);
        ripple(server, r, delta);
    }

    // ---- arms ---------------------------------------------------------------------------------------------------

    /** Gives an ally's fighter its arms bonus to health and damage. */
    static void arm(CreatureEntity c, int level) {
        double bonus = RivalBonds.armsBonus(level);
        if (bonus <= 0) return;
        var health = c.getAttribute(Attributes.MAX_HEALTH);
        if (health != null && !health.hasModifier(ARMS_HEALTH))
            health.addPermanentModifier(new AttributeModifier(ARMS_HEALTH, bonus, AttributeModifier.Operation.ADD_MULTIPLIED_BASE));
        var damage = c.getAttribute(Attributes.ATTACK_DAMAGE);
        if (damage != null && !damage.hasModifier(ARMS_DAMAGE))
            damage.addPermanentModifier(new AttributeModifier(ARMS_DAMAGE, bonus, AttributeModifier.Operation.ADD_MULTIPLIED_BASE));
        c.setHealth(c.getMaxHealth());
    }

    /** An ally's camp member as it appears: armed, and never turning on the chief by itself. */
    static void dressCampMember(MinecraftServer server, RivalTribe r, CreatureEntity c) {
        if (!RivalBonds.allyRoute(r)) return;
        c.calm(Integer.MAX_VALUE / 2);
        arm(c, armsLevel(server, r));
    }

    /** One of the ally's fighters at {@code x, z}, or null if it can't be placed. */
    @Nullable
    static CreatureEntity spawnFighter(ServerLevel level, RivalTribe ally, int x, int z, int near, String tag) {
        Optional<Genome> body = SpeciesRegistry.get(level.getServer()).find(ally.species()).map(s -> s.body());
        if (body.isEmpty() || !level.isLoaded(new BlockPos(x, 0, z))) return null;
        CreatureEntity c = Primordia.CREATURE.get().create(level);
        if (c == null) return null;
        c.moveTo(Vec3.atBottomCenterOf(LowTribes.put(level, ally, c, x, z, near)), level.getRandom().nextFloat() * 360, 0);
        c.finalizeSpawn(level, level.getCurrentDifficultyAt(c.blockPosition()), MobSpawnType.EVENT, null);
        c.setGenome(body.get());
        c.getPersistentData().putBoolean(tag, true);
        c.refreshBelonging();
        KinDress.fighter(ally, c, false);
        c.setCustomName(net.minecraft.network.chat.Component.literal(String.valueOf(ally.name()) + " fighter").withStyle(ChatFormatting.AQUA));
        ours.get().add(c.getUUID());
        if (!level.addFreshEntity(c)) { ours.get().remove(c.getUUID()); return null; }
        return c;
    }

    // ---- a) allies defend you ------------------------------------------------------------------------------------

    /** Raiders just arrived at a tribe's Totem: each ally sends fighters a little later. */
    static void raidArrived(MinecraftServer server, RivalRaids.Raid raid) {
        if (!enabled()) return;
        Optional<Tribe> t = TribeSavedData.get(server).get(raid.tribe);
        Optional<RivalTribe> raider = RivalSavedData.get(server).get(raid.rival);
        if (t.isEmpty() || raider.isEmpty()) return;
        for (RivalTribe ally : Rivals.of(server, raid.tribe)) {
            if (ally.id().equals(raid.rival) || !ally.placed() || !isAlly(server, ally) || ally.members() <= 0) continue;
            ServerLevel there = Tribes.levelOf(server, t.get());
            if (there == null || !LowTribes.comes(there, t.get(), ally)) continue; // they can't get to its camp
            boolean friends = bond(server, ally, raider.get()) == Bond.FRIENDS;
            int n = RivalBonds.helpers(Rivals.meter(server, ally), ally.members(), friends);
            if (friends) {
                tellChief(server, raid.tribe, Notify.text("tribe.alliances.will_not_fight_their", ally.name(), raider.get().name())
                        .withStyle(ChatFormatting.GRAY));
                continue;
            }
            if (n <= 0) continue;
            UUID allyId = ally.id();
            WorldClock.later(server, RivalBonds.HELPER_DELAY_TICKS, () -> sendHelpers(server, raid, allyId, n));
        }
    }

    static void sendHelpers(MinecraftServer server, RivalRaids.Raid raid, UUID allyId, int n) {
        if (RivalRaids.raidOn(raid.tribe).orElse(null) != raid) return; // the raid is over
        Optional<Tribe> t = TribeSavedData.get(server).get(raid.tribe);
        Optional<RivalTribe> ally = RivalSavedData.get(server).get(allyId);
        if (t.isEmpty() || ally.isEmpty()) return;
        ServerLevel level = Tribes.levelOf(server, t.get());
        if (level == null) return;
        Random rng = new Random(server.overworld().getGameTime() ^ allyId.getLeastSignificantBits());
        double toward = Math.atan2(ally.get().camp().z() - t.get().totem().z(), ally.get().camp().x() - t.get().totem().x());
        int arms = armsLevel(server, ally.get()), sent = 0;
        List<CreatureEntity> list = helpers.get().computeIfAbsent(raid.tribe, k -> new ArrayList<>());
        for (int i = 0; i < n; i++) {
            double angle = toward + (rng.nextDouble() - 0.5) * 0.8;
            double dist = 24 + rng.nextDouble() * 8;
            CreatureEntity c = spawnFighter(level, ally.get(), t.get().totem().x() + (int) Math.round(Math.cos(angle) * dist),
                    t.get().totem().z() + (int) Math.round(Math.sin(angle) * dist), t.get().totem().y(), TAG_HELPER);
            if (c == null) continue;
            c.setGroupOwner(Owner.settlement(allyId));
            c.calm(Integer.MAX_VALUE / 2);
            arm(c, arms);
            list.add(c);
            sent++;
        }
        if (sent > 0) tellChief(server, raid.tribe, Notify.text("tribe.alliances.have_come_help", ally.get().name()).withStyle(ChatFormatting.GREEN));
    }

    /** The raid on a tribe ended: its helpers go home. */
    static void raidEnded(UUID tribe) {
        List<CreatureEntity> list = helpers.get().remove(tribe);
        if (list != null) list.forEach(Alliances::sendHome);
    }

    // ---- b) allies join your raid -------------------------------------------------------------------------------

    /** The team was called (the Bone Whistle's Call your team, or an old Call Horn). Near an ally's Totem it asks for a war party; returns whether an ally was there. */
    public static boolean horn(ServerPlayer p) {
        if (!enabled()) return false;
        Optional<Tribe> t = Tribes.ledBy(p);
        if (t.isEmpty()) return false;
        String dim = p.level().dimension().location().toString();
        for (RivalTribe r : Rivals.of(p.server, t.get().id())) {
            if (!RivalBonds.allyRoute(r) || !r.placed() || !r.camp().dim().equals(dim)) continue;
            if (p.position().distanceTo(Vec3.atBottomCenterOf(RivalCamps.campPos(r))) > RivalBonds.HORN_RANGE) continue;
            warParty(p, r);
            return true;
        }
        return false;
    }

    static void warParty(ServerPlayer p, RivalTribe r) {
        MinecraftServer server = p.server;
        AllianceSavedData data = AllianceSavedData.get(server);
        AllianceSavedData.Ally a = data.get(r.id());
        long today = WorldClock.day(server);
        int meter = Rivals.meter(server, r);
        RivalBonds.PartyAnswer answer = isAlly(server, r) ? RivalBonds.warParty(meter, r.members(), a.partyDay(), today)
                : RivalBonds.PartyAnswer.NOT_CLOSE_ENOUGH;
        String no = switch (answer) {
            case NOT_CLOSE_ENOUGH -> "The " + r.name() + " will not march with you until you are close allies again.";
            case ALREADY_TODAY -> "The " + r.name() + " already sent you fighters today.";
            case NO_MEMBERS -> "The " + r.name() + " have nobody to spare.";
            case SENT -> "";
        };
        if (!no.isEmpty()) {
            dev.primordia.neoforge.util.Notify.bar(p, Component.literal(no).withStyle(ChatFormatting.GRAY));
            return;
        }
        ServerLevel level = p.serverLevel();
        List<CreatureEntity> fighters = new ArrayList<>();
        int arms = armsLevel(server, r);
        for (int i = 0; i < Math.min(RivalBonds.WAR_PARTY, r.members()); i++) {
            CreatureEntity c = spawnFighter(level, r, r.camp().x() + level.getRandom().nextInt(7) - 3,
                    r.camp().z() + level.getRandom().nextInt(7) - 3, r.camp().y() - 1, TAG_HELPER);
            if (c == null) continue;
            c.tame(p);
            c.setOrder(Order.FOLLOW);
            arm(c, arms);
            fighters.add(c);
        }
        if (fighters.isEmpty()) {
            Notify.bar(p, Notify.Tone.NOTE, "tribe.alliances.could_not_gather_war", r.name());
            return;
        }
        Party old = parties.get().put(r.id(), new Party(r.id(), p.getUUID(), fighters, WorldClock.now(server) + RivalBonds.WAR_PARTY_TICKS));
        if (old != null) old.fighters().forEach(Alliances::sendHome);
        data.put(r.id(), a.withParty(today));
        change(server, r, -RivalBonds.WAR_PARTY_COST);
        Notify.event(p, "tribe", "tribe.alliances.send_fighters_with_for", r.name(), fighters.size(), RivalBonds.WAR_PARTY_TICKS / 1200);
    }

    /** The chief struck a rival member: a war party whose tribe is friends with that rival goes home. */
    static void struck(LivingIncomingDamageEvent e) {
        if (!(e.getSource().getEntity() instanceof ServerPlayer p) || !(e.getEntity() instanceof CreatureEntity victim)) return;
        Optional<UUID> rival = RivalCamps.rivalOf(victim);
        if (rival.isEmpty() || parties.get().isEmpty()) return;
        MinecraftServer server = p.server;
        Optional<RivalTribe> hit = RivalSavedData.get(server).get(rival.get());
        if (hit.isEmpty()) return;
        for (Party party : List.copyOf(parties.get().values())) {
            if (!party.chief().equals(p.getUUID())) continue;
            Optional<RivalTribe> ally = RivalSavedData.get(server).get(party.ally());
            if (ally.isEmpty() || ally.get().id().equals(hit.get().id())) continue;
            if (bond(server, ally.get(), hit.get()) != Bond.FRIENDS) continue;
            parties.get().remove(party.ally());
            party.fighters().forEach(Alliances::sendHome);
            Notify.news(p, Notify.Tone.NOTE, "tribe.alliances.will_not_raid_their", ally.get().name(), hit.get().name());
        }
    }

    // ---- c) allies call for help --------------------------------------------------------------------------------

    /** Dawn: each tribe's allies may call for help, at most one open call per tribe. */
    public static void dawn(MinecraftServer server) {
        if (!enabled()) return;
        long today = WorldClock.day(server);
        AllianceSavedData data = AllianceSavedData.get(server);
        for (Tribe t : TribeSavedData.get(server).all()) {
            ServerPlayer chief = server.getPlayerList().getPlayer(t.chief());
            boolean home = chief != null && chief.level().dimension().location().toString().equals(t.totem().dim())
                    && chief.position().distanceTo(Vec3.atBottomCenterOf(Tribes.totemPos(t))) <= RivalBonds.CHIEF_RANGE;
            boolean raidOn = RivalRaids.raidOn(t.id()).isPresent();
            List<RivalTribe> rivals = Rivals.of(server, t.id());
            boolean anyOpen = rivals.stream().anyMatch(r -> data.get(r.id()).callOpen());
            for (RivalTribe ally : rivals) {
                if (!isAlly(server, ally) || !ally.placed() || ally.members() <= 0 || ally.nether()) continue; // no calls through portals
                AllianceSavedData.Ally a = data.get(ally.id());
                if (!RivalBonds.callEligible(true, anyOpen, a.lastCallDay(), today, home, raidOn)) continue;
                if (!RivalBonds.callRolls(chief.getRandom().nextDouble())) continue;
                Optional<RivalTribe> by = rivals.stream().filter(b -> !b.id().equals(ally.id()) && !b.won() && b.placed() && b.members() > 0 && !b.nether()
                        && bond(server, ally, b) == Bond.FEUD).findFirst();
                data.put(ally.id(), a.called(today, by.map(RivalTribe::id)));
                Notify.event(chief, "tribe", "tribe.alliances.are_under_attack_by", ally.name(), by.map(b -> "the " + b.name()).orElse("a wild alpha"));
                chief.serverLevel().playSound(null, chief.blockPosition(), PrimordiaSounds.WAR_HORN.get(), SoundSource.NEUTRAL, 0.6f, 1.3f);
                anyOpen = true;
                break;
            }
        }
    }

    /** Dusk: any call still open was ignored. */
    public static void dusk(MinecraftServer server) {
        AllianceSavedData data = AllianceSavedData.get(server);
        data.all().forEach((id, a) -> {
            if (!a.callOpen()) return;
            data.put(id, a.callClosed());
            clearAttackers(id);
            Optional<RivalTribe> r = RivalSavedData.get(server).get(id);
            if (r.isEmpty()) return;
            RivalSavedData.get(server).put(r.get().withMembers(RivalBonds.afterIgnored(r.get().members())));
            tellChief(server, r.get().tribe(), Notify.text("tribe.alliances.nobody_came_help_they", r.get().name())
                    .withStyle(ChatFormatting.RED));
            change(server, r.get(), RivalBonds.IGNORED_METER);
        });
    }

    static void tickCalls(MinecraftServer server) {
        AllianceSavedData data = AllianceSavedData.get(server);
        data.all().forEach((id, a) -> {
            if (!a.callOpen()) return;
            Optional<RivalTribe> r = RivalSavedData.get(server).get(id);
            Optional<Tribe> t = r.flatMap(x -> TribeSavedData.get(server).get(x.tribe()));
            if (r.isEmpty() || t.isEmpty() || !isAlly(server, r.get())) {
                data.put(id, a.callClosed());
                clearAttackers(id);
                return;
            }
            ServerPlayer chief = server.getPlayerList().getPlayer(t.get().chief());
            ServerLevel level = Rivals.levelOf(server, r.get().camp().dim());
            if (chief == null || level == null || chief.level() != level) return;
            Vec3 camp = Vec3.atBottomCenterOf(RivalCamps.campPos(r.get()));
            List<CreatureEntity> list = attackers.get().get(id);
            if (list == null) {
                if (chief.position().distanceTo(camp) > RivalBonds.CALL_REACH) return;
                list = spawnAttackers(level, r.get(), a.attacker().flatMap(u -> RivalSavedData.get(server).get(u)));
                if (list.isEmpty()) return;
                attackers.get().put(id, list);
                Notify.alert(chief, "tribe.alliances.attackers_are_here_defend", r.get().name());
                return;
            }
            list.removeIf(c -> !c.isAlive() || c.isRemoved());
            if (list.isEmpty()) {
                attackers.get().remove(id);
                data.put(id, a.callClosed());
                change(server, r.get(), RivalBonds.ANSWERED_METER);
                TribeOffers.saved(server, r.get()); // what "they will not forget it" comes to: a rare gift or champion for the town
                Notify.event(chief, "tribe", "tribe.alliances.saved_they_will_not", r.get().name());
                Progression.giveDna(chief, RivalBonds.ANSWERED_DNA, "helped the " + r.get().name());
                return;
            }
            for (CreatureEntity c : list) {
                if (c.getTarget() != null && c.getTarget().isAlive()) continue;
                LivingEntity target = nearestDefender(level, c, r.get(), chief);
                if (target != null) c.setTarget(target);
                else c.getNavigation().moveTo(camp.x, camp.y, camp.z, 1.15);
            }
        });
    }

    static final String TAG_ALPHA = "PrimordiaRivalAlpha";

    /** A fighter one tribe sent to help or attack another. The alpha that comes for a tribe is a wild one. */
    public static boolean sent(net.minecraft.world.entity.Entity e) {
        var tag = e.getPersistentData();
        return tag.getBoolean(TAG_HELPER) || tag.getBoolean(TAG_ATTACKER) && !tag.getBoolean(TAG_ALPHA);
    }

    /** A strong wild creature of another species near the camp, out for the rival's food. */
    static CreatureEntity spawnAlpha(ServerLevel level, RivalTribe r) {
        Random rng = new Random(r.seed() ^ level.getGameTime());
        double angle = rng.nextDouble() * Math.PI * 2;
        int x = r.camp().x() + (int) Math.round(Math.cos(angle) * RivalRules.ALPHA_DISTANCE);
        int z = r.camp().z() + (int) Math.round(Math.sin(angle) * RivalRules.ALPHA_DISTANCE);
        BlockPos at = new BlockPos(x, 0, z);
        if (!level.isLoaded(at)) return null;
        var biome = level.getBiome(at);
        String biomeId = biome.unwrapKey().map(k -> k.location().toString()).orElse("unknown");
        Genome body = null;
        for (int i = 0; i < dev.primordia.neoforge.progress.WildSpawns.SPECIES_PER_BIOME && body == null; i++) {
            Genome g = dev.primordia.neoforge.progress.WildSpawns.designFor(level, biomeId, biome, i);
            if (!g.id().equals(r.species())) body = g;
        }
        if (!r.dwelling().buildable()) body = LowTribes.beast(level, r, rng.nextLong()).orElse(null); // the camp isn't where that biome's herds are
        if (body == null) return null;
        CreatureEntity c = Primordia.CREATURE.get().create(level);
        if (c == null) return null;
        c.moveTo(Vec3.atBottomCenterOf(LowTribes.put(level, r, c, x, z, r.camp().y() - 1)), rng.nextFloat() * 360, 0);
        c.finalizeSpawn(level, level.getCurrentDifficultyAt(c.blockPosition()), MobSpawnType.EVENT, null);
        c.setGenome(body);
        c.setCustomName(Component.literal("Alpha " + body.name()).withStyle(ChatFormatting.RED));
        c.getPersistentData().putBoolean(TAG_ALPHA, true);
        var health = c.getAttribute(Attributes.MAX_HEALTH);
        ResourceLocation id = ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "rival_alpha_health");
        if (health != null) health.addPermanentModifier(new AttributeModifier(id, 0.5, AttributeModifier.Operation.ADD_MULTIPLIED_BASE));
        c.setHealth(c.getMaxHealth());
        c.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.GLOWING, RivalRules.ALPHA_TICKS, 0, false, false));
        c.setPersistenceRequired();
        c.restrictTo(RivalCamps.campPos(r), 20);
        level.addFreshEntity(c);
        return c;
    }

    static List<CreatureEntity> spawnAttackers(ServerLevel level, RivalTribe ally, Optional<RivalTribe> by) {
        List<CreatureEntity> out = new ArrayList<>();
        if (by.filter(o -> dev.primordia.core.tribe.LowTribeRules.meet(o.dwelling(), ally.dwelling())).isEmpty()) {
            CreatureEntity alpha = spawnAlpha(level, ally);
            if (alpha != null) {
                alpha.getPersistentData().putBoolean(TAG_ATTACKER, true);
                ours.get().add(alpha.getUUID());
                out.add(alpha);
            }
            return out;
        }
        Optional<Genome> body = SpeciesRegistry.get(level.getServer()).find(by.get().species()).map(s -> s.body());
        if (body.isEmpty()) return out;
        Random rng = new Random(level.getGameTime() ^ ally.seed());
        int n = Math.min(by.get().members(), RivalBonds.ATTACKERS_MIN + rng.nextInt(RivalBonds.ATTACKERS_MAX - RivalBonds.ATTACKERS_MIN + 1));
        double toward = Math.atan2(by.get().camp().z() - ally.camp().z(), by.get().camp().x() - ally.camp().x());
        for (int i = 0; i < n; i++) {
            double angle = toward + (rng.nextDouble() - 0.5) * 0.8, dist = 24 + rng.nextDouble() * 8;
            int x = ally.camp().x() + (int) Math.round(Math.cos(angle) * dist), z = ally.camp().z() + (int) Math.round(Math.sin(angle) * dist);
            if (!level.isLoaded(new BlockPos(x, 0, z))) continue;
            CreatureEntity c = Primordia.CREATURE.get().create(level);
            if (c == null) continue;
            c.moveTo(Vec3.atBottomCenterOf(LowTribes.put(level, ally, c, x, z, ally.camp().y() - 1)), rng.nextFloat() * 360, 0);
            c.finalizeSpawn(level, level.getCurrentDifficultyAt(c.blockPosition()), MobSpawnType.EVENT, null);
            c.setGenome(body.get());
            c.setCustomName(net.minecraft.network.chat.Component.literal(String.valueOf(by.get().name()) + " attacker").withStyle(ChatFormatting.RED));
            c.getPersistentData().putBoolean(TAG_ATTACKER, true);
            c.setPersistenceRequired();
            ours.get().add(c.getUUID());
            if (!level.addFreshEntity(c)) { ours.get().remove(c.getUUID()); continue; }
            c.addTag(dev.primordia.neoforge.nest.Raids.RAIDER_TAG); // plant-eaters come in instead of fleeing
            out.add(c);
        }
        return out;
    }

    /** The nearest of the ally's camp members, else the chief if close. */
    @Nullable
    static LivingEntity nearestDefender(ServerLevel level, CreatureEntity attacker, RivalTribe ally, ServerPlayer chief) {
        AABB box = attacker.getBoundingBox().inflate(24);
        LivingEntity best = null;
        double bestD = Double.MAX_VALUE;
        for (CreatureEntity m : level.getEntitiesOfClass(CreatureEntity.class, box,
                m -> m.isAlive() && RivalCamps.rivalOf(m).filter(ally.id()::equals).isPresent())) {
            double d = m.distanceToSqr(attacker);
            if (d < bestD) { bestD = d; best = m; }
        }
        if (best == null && chief.distanceToSqr(attacker) < 24 * 24 && !chief.isCreative() && !chief.isSpectator()) best = chief;
        return best;
    }

    static void clearAttackers(UUID ally) {
        List<CreatureEntity> list = attackers.get().remove(ally);
        if (list != null) list.forEach(Alliances::sendHome);
    }

    // ---- the tick ---------------------------------------------------------------------------------------------

    static void tick(MinecraftServer server) {
        for (Tribe t : TribeSavedData.get(server).all()) dealPairs(server, t.id());
        reform(server);
        long now = WorldClock.now(server);
        // Helpers go for the raiders.
        for (Map.Entry<UUID, List<CreatureEntity>> e : List.copyOf(helpers.get().entrySet())) {
            Optional<RivalRaids.Raid> raid = RivalRaids.raidOn(e.getKey());
            if (raid.isEmpty()) { raidEnded(e.getKey()); continue; }
            e.getValue().removeIf(c -> !c.isAlive() || c.isRemoved());
            for (CreatureEntity c : e.getValue()) {
                if (c.getTarget() != null && c.getTarget().isAlive()) continue;
                CreatureEntity best = null;
                double bestD = Double.MAX_VALUE;
                for (CreatureEntity r : raid.get().raiders) {
                    if (!r.isAlive() || r.level() != c.level()) continue;
                    double d = r.distanceToSqr(c);
                    if (d < bestD) { bestD = d; best = r; }
                }
                if (best != null) c.setTarget(best);
            }
        }
        // War parties go home when their time is up.
        for (Party p : List.copyOf(parties.get().values())) {
            p.fighters().removeIf(c -> !c.isAlive() || c.isRemoved());
            if (now >= p.until() || p.fighters().isEmpty()) {
                parties.get().remove(p.ally());
                p.fighters().forEach(Alliances::sendHome);
                ServerPlayer chief = server.getPlayerList().getPlayer(p.chief());
                if (chief != null && !p.fighters().isEmpty())
                    Notify.news(chief, Notify.Tone.NOTE, "tribe.alliances.allies_war_party_heads");
            }
        }
        if (enabled()) tickCalls(server);
    }

    /** A won ally whose meter is back to 70 stands with the tribe again (the stance cooldown still applies). */
    static void reform(MinecraftServer server) {
        for (RivalTribe r : RivalSavedData.get(server).all()) {
            if (r.isFree() || !RivalBonds.reforms(r, stance(server, r), Rivals.meter(server, r))) continue;
            if (Relations.setStance(server, Side.tribe(r.tribe()), side(r), Stance.ALLIED) == RelationLedger.StanceResult.CHANGED)
                tellChief(server, r.tribe(), Notify.text("tribe.alliances.stand_with_again", r.name()).withStyle(ChatFormatting.GREEN));
        }
    }

    // ---- helpers ----------------------------------------------------------------------------------------------

    static void sendHome(CreatureEntity c) {
        ours.get().remove(c.getUUID());
        if (c.isAlive() && !c.isRemoved()) {
            if (c.level() instanceof ServerLevel sl) sl.sendParticles(ParticleTypes.POOF, c.getX(), c.getY() + 0.5, c.getZ(), 8, 0.3, 0.3, 0.3, 0.02);
            c.discard();
        }
    }

    static void tellChief(MinecraftServer server, UUID tribe, Component line) {
        TribeSavedData.get(server).get(tribe).map(t -> server.getPlayerList().getPlayer(t.chief())).ifPresent(p -> dev.primordia.neoforge.util.Notify.event(p, "tribe", line));
    }

    /** The war party following a chief from an ally, if any (for tests). */
    public static Optional<List<CreatureEntity>> partyOf(UUID ally) {
        return Optional.ofNullable(parties.get().get(ally)).map(Party::fighters);
    }

    /** The ally fighters in a tribe's current raid (for tests). */
    public static List<CreatureEntity> helpersOf(UUID tribe) {
        return helpers.get().getOrDefault(tribe, List.of());
    }

    /** The attackers at an ally's camp (for tests). */
    public static List<CreatureEntity> attackersOf(UUID ally) {
        return attackers.get().getOrDefault(ally, List.of());
    }

    /** Cleared between game tests and on server stop. */
    public static void reset() {
        helpers.get().clear();
        parties.get().clear();
        attackers.get().clear();
        ours.get().clear();
    }
}
