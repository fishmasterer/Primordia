package dev.primordia.neoforge.contest;

import dev.primordia.core.contest.Contest;
import dev.primordia.core.contest.ContestRules;
import dev.primordia.core.contest.Contests;
import dev.primordia.core.contest.Fighter;
import dev.primordia.core.contest.TrialRules;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.ownership.Owner;
import dev.primordia.core.species.Species;
import dev.primordia.core.tribe.Tribe;
import dev.primordia.core.weapon.CarvingRules;
import dev.primordia.core.weapon.Weapon;
import dev.primordia.core.weapon.WeaponBook;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.influence.FestivalGuests;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.form.Forms;
import dev.primordia.neoforge.network.ContestPayload;
import dev.primordia.neoforge.network.Net;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.neoforge.species.SpeciesRegistry;
import dev.primordia.neoforge.tribe.Rivals;
import dev.primordia.neoforge.tribe.TribeSavedData;
import dev.primordia.neoforge.tribe.Tribes;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import dev.primordia.neoforge.weapon.Weapons;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingChangeTargetEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.UUID;

/**
 * The old championship at a chief's Totem: seven fighters, and whoever wins three bouts in a row takes the prize that was on show from the
 * start. Cities hold them now ({@link ColosseumFights}); one that was open when that changed can still be fought. A beaten fighter yields, and so does the chief. Nobody else can touch either of them.
 */
public final class Championships {
    private Championships() {}

    private static final String TAG = "PrimordiaContest";
    private static final ResourceLocation STRENGTH = ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "contest_strength");
    private static final int LOOK = 2, RING_SHOWN = 10;

    private enum Bout { ON, WON, LOST }

    /** A contest that is being fought, by the player who fights in it. */
    private static final class Session {
        final Contest contest;
        final ServerLevel level;
        final BlockPos middle;
        int round, pause = ContestRules.PAUSE, time, apart;
        CreatureEntity rival;
        Bout bout = Bout.ON;
        /** The bout that is on, or the last. */
        RingFight fight;

        Session(Contest contest, ServerLevel level, BlockPos middle) {
            this.contest = contest;
            this.level = level;
            this.middle = middle;
        }
    }

    private static final ServerScoped<Map<UUID, Session>> SESSIONS = ServerScoped.of(() -> new HashMap<>()); // memory-only: whoever goes away in the middle has lost

    public static void register() {
        WorldClock.every(LOOK, Championships::tick);
        WorldClock.every(1, server -> SESSIONS.get().values().forEach(s -> { if (s.rival != null) s.fight.tick(s.bout == Bout.ON); }));
        NeoForge.EVENT_BUS.addListener((LivingDamageEvent.Post e) -> {
            if (e.getEntity().level().isClientSide) return;
            Session s = ours(e.getEntity()) ? of(e.getEntity()) : SESSIONS.get().get(e.getEntity().getUUID());
            if (s != null && s.fight != null) s.fight.took(e);
        });
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedInEvent e) -> { if (e.getEntity() instanceof ServerPlayer p) send(p); });
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedOutEvent e) -> { if (e.getEntity() instanceof ServerPlayer p && SESSIONS.get().containsKey(p.getUUID())) lose(p, "left"); });
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGH, Championships::struck);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, Championships::hurt);
        NeoForge.EVENT_BUS.addListener((LivingChangeTargetEvent e) -> { if (e.getNewAboutToBeSetTarget() != null && ours(e.getNewAboutToBeSetTarget())) e.setCanceled(true); });
        NeoForge.EVENT_BUS.addListener((EntityJoinLevelEvent e) -> { if (e.loadedFromDisk() && ours(e.getEntity())) e.setCanceled(true); });
    }

    /** Whether {@code e} has come to a championship: it is nobody's to tame, and the land's rules don't shield it. */
    public static boolean isFighter(Entity e) { return ours(e) || ColosseumFights.isFighter(e); }

    private static boolean ours(Entity e) { return e.getTags().contains(TAG); }

    // ---- what was announced -----------------------------------------------------------------------------------

    private static void announce(ServerPlayer p, Tribe t) {
        List<ContestRules.Guest> guests = guests(p, t);
        if (guests.isEmpty()) return;
        Contest c = ContestRules.tribe(guests, Weapons.fits(Forms.genome(p)), Weapons.book(p.server, p.getUUID()).known(), p.getRandom().nextLong());
        ContestsData.get(p.server).update(x -> x.announced(p.getUUID(), c));
        send(p);
        Notify.event(p, "tribe", "contest.announced", prize(c));
    }

    /** The rival tribes near, or before there are any, bands of the wild kinds known here. */
    private static List<ContestRules.Guest> guests(ServerPlayer p, Tribe t) {
        SpeciesRegistry all = SpeciesRegistry.get(p.server);
        List<ContestRules.Guest> out = new ArrayList<>();
        for (var r : Rivals.of(p.server, t.id())) all.find(r.species()).ifPresent(s -> out.add(new ContestRules.Guest(r.name(), s.id(), s.name())));
        if (out.isEmpty()) all.all().stream().filter(Species::wild).limit(7).forEach(s -> out.add(new ContestRules.Guest(s.name(), s.id(), s.name())));
        if (out.isEmpty()) Forms.genome(p).ifPresent(g -> out.add(new ContestRules.Guest(t.name(), g.id(), g.name())));
        return out;
    }

    static String title(dev.primordia.core.weapon.CarvingRules.Prize p) { return new Weapon(new UUID(0, 0), p.design(), p.quality(), "", true, Optional.empty()).title(); }

    private static String prize(Contest c) { return new Weapon(new UUID(0, 0), c.prize(), c.quality(), "", true, Optional.empty()).title(); }

    static Optional<Genome> body(ServerPlayer p, UUID species) {
        return SpeciesRegistry.get(p.server).find(species).map(Species::body).or(() -> Forms.genome(p));
    }

    private static void send(ServerPlayer p) {
        Optional<Contest> open = ContestsData.get(p.server).get().open(p.getUUID());
        Map<UUID, Genome> bodies = new HashMap<>();
        open.ifPresent(c -> c.rivals().forEach(f -> body(p, f.species()).ifPresent(g -> bodies.put(f.species(), g))));
        Session s = SESSIONS.get().get(p.getUUID());
        Net.send(p, new ContestPayload(open, s == null ? -1 : s.round, bodies));
    }

    // ---- entering and leaving -------------------------------------------------------------------------------

    /** The chief steps into the ring by their Totem. Says why not otherwise. */
    public static boolean enter(ServerPlayer p) {
        String why = bar(p);
        if (!why.isEmpty()) {
            Notify.bar(p, Notify.Tone.NOTE, "contest.no." + why);
            return false;
        }
        Session s = new Session(ContestsData.get(p.server).get().open(p.getUUID()).orElseThrow(), p.serverLevel(), p.blockPosition());
        SESSIONS.get().put(p.getUUID(), s);
        send(p);
        next(p, s);
        return true;
    }

    private static String bar(ServerPlayer p) {
        if (SESSIONS.get().containsKey(p.getUUID())) return "already";
        if (ContestsData.get(p.server).get().open(p.getUUID()).isEmpty() || Weapons.openTier(p) == 0) return "none";
        Tribe t = TribeSavedData.get(p.server).ledBy(p.getUUID()).orElse(null);
        if (t == null || Tribes.levelOf(p.server, t) != p.level() || !p.blockPosition().closerThan(Tribes.totemPos(t), ContestRules.RING)) return "totem";
        if (p.isCreative()) return "creative";
        if (Weapons.book(p.server, p.getUUID()).weapons().size() >= WeaponBook.MOST_WEAPONS) return "full";
        return !p.isAlive() || Forms.isDowned(p) || p.isSpectator() || p.isPassenger() || Forms.genome(p).isEmpty() ? "body" : "";
    }

    private static void next(ServerPlayer p, Session s) {
        s.pause = ContestRules.PAUSE;
        Fighter f = s.contest.opponent(s.round);
        Notify.news(p, Notify.Tone.HINT, "contest.round." + s.round, f.name(), f.from());
        s.level.playSound(null, s.middle, PrimordiaSounds.TRIBE_DRUM.get(), SoundSource.NEUTRAL, 1.2f, .9f + .1f * s.round);
    }

    private static void tick(MinecraftServer server) {
        for (var e : List.copyOf(SESSIONS.get().entrySet())) {
            ServerPlayer p = server.getPlayerList().getPlayer(e.getKey());
            if (p != null) step(p, e.getValue());
        }
    }

    private static void step(ServerPlayer p, Session s) {
        if (!p.isAlive() || Forms.isDowned(p) || p.isSpectator()) { lose(p, "fell"); return; }
        if (p.level() != s.level || !p.blockPosition().closerThan(s.middle, ContestRules.LEFT)) { lose(p, "left"); return; }
        if (p.tickCount % 20 < LOOK) ring(p, s);
        if (s.bout == Bout.LOST) { lose(p, "yield"); return; }
        if (s.bout == Bout.WON) { won(p, s, false); return; }
        if (s.pause > 0) {
            s.pause -= LOOK;
            if (s.pause <= 0) begin(p, s);
            else if (s.pause % 20 < LOOK && s.pause <= 60) Notify.bar(p, Notify.Tone.HINT, "contest.soon", (s.pause + 19) / 20);
            return;
        }
        if (s.rival == null || !s.rival.isAlive() || s.rival.isRemoved()) { // lost some other way: the bout is fought again
            next(p, s);
            return;
        }
        s.apart = SparGoal.reaches(s.rival, p) ? 0 : s.apart + LOOK;
        if (s.apart >= ContestRules.APART) {
            BlockPos at = FestivalGuests.ring(s.level, p.blockPosition());
            if (at.getY() != p.getBlockY()) at = p.blockPosition(); // no floor beside them: onto their own
            s.rival.teleportTo(at.getX() + .5, at.getY(), at.getZ() + .5);
            s.apart = 0;
        }
        s.time += LOOK;
        if (s.time < ContestRules.BOUT) return;
        if (ContestRules.onPoints(p.getHealth() / p.getMaxHealth(), s.rival.getHealth() / s.rival.getMaxHealth())) won(p, s, true);
        else lose(p, "points");
    }

    private static void ring(ServerPlayer p, Session s) {
        for (int i = 0; i < 24; i++) {
            double a = Math.PI * i / 12;
            s.level.sendParticles(p, ParticleTypes.FLAME, false, s.middle.getX() + .5 + RING_SHOWN * Math.cos(a), s.middle.getY() + .2, s.middle.getZ() + .5 + RING_SHOWN * Math.sin(a), 1, 0, 0, 0, 0);
        }
    }

    // ---- the bouts ------------------------------------------------------------------------------------------

    private static void begin(ServerPlayer p, Session s) {
        Fighter f = s.contest.opponent(s.round);
        CreatureEntity c = body(p, f.species()).map(g -> fighter(s, f, g)).orElse(null);
        if (c == null) return; // tried again
        s.level.addFreshEntity(c);
        s.fight = new RingFight(s.level, Vec3.atBottomCenterOf(s.middle), ContestRules.LEFT - 2, ContestRules.LEFT - 2, s.contest.seed() + s.round);
        s.fight.add(p, 0);
        s.fight.add(c, 1, f.grade());
        s.rival = c;
        s.time = s.apart = 0;
        s.bout = Bout.ON;
        p.setHealth(p.getMaxHealth());
        s.level.playSound(null, s.middle, PrimordiaSounds.TRIBE_HORN.get(), SoundSource.NEUTRAL, 1.2f, 1);
    }

    private static CreatureEntity fighter(Session s, Fighter f, Genome body) {
        BlockPos at = FestivalGuests.ring(s.level, s.middle);
        return fighter(s.level, f, body, TAG, new Vec3(at.getX() + .5, at.getY(), at.getZ() + .5), 0, new UUID(s.contest.seed(), f.grade()), s.contest.seed() + s.round);
    }

    /** Someone who fights in a contest, not yet in the world: {@code f}'s body with their grade's strength as that body shapes it, and a weapon to look at. */
    static CreatureEntity fighter(ServerLevel level, Fighter f, Genome body, String tag, Vec3 at, float yaw, UUID side, long seed) {
        CreatureEntity c = Primordia.CREATURE.get().create(level);
        if (c == null) return null;
        c.moveTo(at.x, at.y, at.z, yaw, 0);
        c.finalizeSpawn(level, level.getCurrentDifficultyAt(c.blockPosition()), MobSpawnType.EVENT, null);
        c.addTag(tag);
        c.setGenome(body);
        c.setGroupOwner(Owner.settlement(side)); // no settlement there is: nobody commands it
        ContestRules.Strength is = TrialRules.shaped(Trials.build(body), f.grade());
        fights(c, is.health(), is.attack(), is.armour(), f.name());
        // Those who are any good carry a weapon of their own. It makes them no stronger.
        if (f.grade() > 1 && !Weapons.fits(Optional.of(body)).isEmpty()) {
            Random random = new Random(seed);
            List<dev.primordia.core.weapon.Piece.Family> fits = List.copyOf(Weapons.fits(Optional.of(body)));
            c.showWeaponOnly(CarvingRules.prize(fits.get(random.nextInt(fits.size())), f.grade() > 2 ? 2 : 1, java.util.Set.of(), random));
        }
        return c;
    }

    /** Gives a fighter exactly this health, attack and armour, whole, under a name over its head. */
    static void fights(CreatureEntity c, double health, double attack, double armour, String name) {
        set(c, Attributes.MAX_HEALTH, health);
        set(c, Attributes.ATTACK_DAMAGE, attack);
        set(c, Attributes.ARMOR, armour);
        c.setHealth(c.getMaxHealth());
        c.setCustomName(Component.literal(name).withStyle(ChatFormatting.GOLD));
        c.setCustomNameVisible(true);
    }

    /** Makes an attribute come to exactly {@code to}, whatever the body gives. */
    private static void set(CreatureEntity c, Holder<Attribute> what, double to) {
        var a = c.getAttribute(what);
        if (a != null) a.addOrReplacePermanentModifier(new AttributeModifier(STRENGTH, to - a.getValue(), AttributeModifier.Operation.ADD_VALUE));
    }

    private static Session of(Entity rival) {
        for (Session s : SESSIONS.get().values()) if (s.rival == rival) return s;
        return null;
    }

    /** Only the two in a bout can hurt one another, and once one has yielded neither can. Other players can't hurt the chief until it is all over. */
    private static void struck(LivingIncomingDamageEvent e) {
        if (e.getEntity().level().isClientSide) return;
        Entity by = e.getSource().getEntity();
        if (ours(e.getEntity())) {
            Session s = of(e.getEntity());
            if (s == null || s.bout != Bout.ON || !(by instanceof ServerPlayer p) || SESSIONS.get().get(p.getUUID()) != s) e.setCanceled(true);
            else s.fight.struck(e);
        } else if (by != null && ours(by)) {
            Session s = of(by);
            if (s == null || s.bout != Bout.ON || SESSIONS.get().get(e.getEntity().getUUID()) != s) e.setCanceled(true);
        } else if (by instanceof ServerPlayer && by != e.getEntity() && SESSIONS.get().containsKey(e.getEntity().getUUID())) e.setCanceled(true); // no other player spoils it
    }

    /** The last word on a blow, when armour and all else have had theirs: one that would go too far ends the bout and does no harm. */
    private static void hurt(LivingDamageEvent.Pre e) {
        LivingEntity v = e.getEntity();
        if (v.level().isClientSide) return;
        Entity by = e.getSource().getEntity();
        Session s = ours(v) ? of(v) : by != null && ours(by) ? of(by) : null;
        if (s == null || !ContestRules.yields(v.getHealth(), e.getNewDamage(), v.getMaxHealth())) return;
        e.setNewDamage(0);
        if (s.bout == Bout.ON) s.bout = v == s.rival ? Bout.WON : Bout.LOST;
    }

    private static void away(Session s) {
        if (s.rival == null) return;
        s.level.sendParticles(ParticleTypes.POOF, s.rival.getX(), s.rival.getY() + .5, s.rival.getZ(), 12, .4, .4, .4, .02);
        s.rival.discard();
        s.rival = null;
    }

    private static void won(ServerPlayer p, Session s, boolean onPoints) {
        away(s);
        s.bout = Bout.ON;
        s.round++;
        cheer(p, s);
        if (s.round < s.contest.rounds()) {
            Notify.bar(p, Notify.Tone.NEWS, onPoints ? "contest.won_points" : "contest.won");
            send(p);
            next(p, s);
            return;
        }
        p.setHealth(p.getMaxHealth());
        over(p);
        Weapons.win(p.server, p.getUUID(), s.contest.prize(), s.contest.quality(), "championship");
        Notify.bar(p, Notify.Tone.NEWS, "contest.champion");
        s.level.playSound(null, s.middle, PrimordiaSounds.TRIBE_HORN.get(), SoundSource.NEUTRAL, 1.4f, 1.2f);
    }

    private static void cheer(ServerPlayer p, Session s) {
        for (CreatureEntity c : s.level.getEntitiesOfClass(CreatureEntity.class, new AABB(s.middle).inflate(ContestRules.LEFT), c -> c.isAlive() && !ours(c) && c.isAlliedTo(p))) c.celebrate();
    }

    private static void lose(ServerPlayer p, String how) {
        Session s = SESSIONS.get().get(p.getUUID());
        if (s == null) return;
        away(s);
        over(p);
        if (how.equals("yield") || how.equals("points")) p.setHealth(p.getMaxHealth());
        Fighter winner = s.contest.winnerWithout(s.round);
        Notify.news(p, Notify.Tone.NOTE, "contest.lost." + how, winner.name(), winner.from());
    }

    private static void over(ServerPlayer p) {
        SESSIONS.get().remove(p.getUUID());
        ContestsData.get(p.server).update(x -> x.ended(p.getUUID(), WorldClock.day(p.server)));
        send(p);
    }

    // ---- for tests and the Try it menu ----------------------------------------------------------------------

    /** Announces one to a chief now, if none is open. */
    public static boolean announceNow(ServerPlayer p) {
        Tribe t = TribeSavedData.get(p.server).ledBy(p.getUUID()).orElse(null);
        if (t == null) return false;
        if (ContestsData.get(p.server).get().open(p.getUUID()).isEmpty()) announce(p, t);
        return ContestsData.get(p.server).get().open(p.getUUID()).isPresent();
    }

    public static Optional<Contest> open(ServerPlayer p) { return ContestsData.get(p.server).get().open(p.getUUID()); }

    /** The rival in the ring with a player; null before the bout. */
    public static CreatureEntity rival(ServerPlayer p) { return SESSIONS.get().containsKey(p.getUUID()) ? SESSIONS.get().get(p.getUUID()).rival : null; }

    /** The round a player is in, or -1. */
    public static int round(ServerPlayer p) { return SESSIONS.get().containsKey(p.getUUID()) ? SESSIONS.get().get(p.getUUID()).round : -1; }

    public static void forTestsHurry(ServerPlayer p) { Optional.ofNullable(SESSIONS.get().get(p.getUUID())).ifPresent(s -> s.pause = Math.min(s.pause, LOOK)); }
}
