package dev.primordia.neoforge.tribe;

import dev.primordia.neoforge.civ.Crews;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.core.nest.NestRoles;
import dev.primordia.core.nest.NestService;
import dev.primordia.neoforge.util.Notify;

import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.core.claim.Claimant;
import dev.primordia.core.ownership.Owner;
import dev.primordia.core.sim.Roles;
import dev.primordia.core.stage.StageRules;
import dev.primordia.core.job.Allocation;
import dev.primordia.core.job.AutoCounts;
import dev.primordia.core.job.JobFold;
import dev.primordia.core.tribe.HutKind;
import dev.primordia.core.tribe.HutRules;
import dev.primordia.core.tribe.RoleAssignment;
import dev.primordia.core.tribe.RoleSkills;
import dev.primordia.core.tribe.TribeCombatRules;
import dev.primordia.core.tribe.Tribe;
import dev.primordia.core.tribe.TribeMember;
import dev.primordia.core.tribe.TribeOrder;
import dev.primordia.core.tribe.TribeWork;
import dev.primordia.core.tribe.TribeWorkRules;
import dev.primordia.core.work.Job;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.data.PartDataLoader;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.stage.Stages;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Tribe roles and orders on the server (Tribe spec, "Roles" and "Orders through the Bone Whistle"). Every
 * {@link TribeWorkRules#ROLE_RECHECK_TICKS} each loaded member re-checks its role ({@link RoleAssignment}); its skills
 * come from its own body ({@link RoleSkills}). Builders and guards reuse the creature jobs (blueprint building, guard
 * post at the Totem); gatherers and hunters run {@link TribeGoals}.
 *
 * <p>The Totem screen calls {@link #setTarget}, {@link #rows} and {@link #order}; the Bone Whistle calls
 * {@link #cycleOrder}.
 */
public final class TribeRoles {
    private TribeRoles() {}

    public static void register() {
        dev.primordia.neoforge.job.Jobs.register();
        dev.primordia.neoforge.job.JobWatch.register();
        WorldClock.every(TribeWorkRules.ROLE_RECHECK_TICKS, TribeRoles::recheckAll);
        TribeUpgradeData.register();
        TribeCombat.register();
        KinDress.register();
    }

    /** The loaded weights by job id ({@code data/<ns>/jobs}), falling back to {@link RoleSkills#DEFAULTS}. */
    public static Map<String, RoleSkills.Weights> weights() {
        return dev.primordia.neoforge.job.Jobs.weights();
    }

    /**
     * A creature's skill for every role, from its own body, plus the tool bonus where its tribe's huts stock the tool,
     * plus its outfit ({@link Outfits#withOutfit}).
     */
    public static Map<String, Double> skills(CreatureEntity c) {
        Optional<Tribe> t = tribeOf(c);
        Map<String, Double> s = RoleSkills.skills(weights(), features(c));
        if (t.isPresent()) s = own(c, s);
        if (t.isPresent()) TribeUpgradeData.withBonuses(withTools(s, work(c.getServer(), t.get())), c.getServer(), t.get());
        return Outfits.withOutfit(s, c); // what it wears: a bead's stat raises the jobs it helps
    }

    // ---- what sets one member apart from the next (KinTalent) ------------------------------------------------

    /** Where a member's practice is kept on the creature: job to ticks held, and when it was last counted. */
    static final String TAG_PRACTICE = "PrimordiaPractice", TAG_PRACTICE_AT = "PrimordiaPracticeAt";

    /** A member's own skills: its body's, with its talent and its practice ({@link dev.primordia.core.tribe.KinTalent}). */
    static Map<String, Double> own(CreatureEntity c, Map<String, Double> body) {
        return new java.util.LinkedHashMap<>(dev.primordia.core.tribe.KinTalent.apply(served(c, body), c.getUUID(), RoleSkills.TALENTS, folds(c) ? JobFold.learnt(practice(c)) : practice(c), learntGift(c)));
    }

    /** Whether a tribe has the six jobs of the Tribe stage ({@link JobFold}): a town keeps its fishers, haulers and scouts. */
    static boolean folds(MinecraftServer server, UUID tribe) {
        return !TribeUpgradeData.hasTown(server, tribe);
    }

    private static boolean folds(CreatureEntity c) {
        return c.getServer() != null && tribeOf(c).filter(t -> folds(c.getServer(), t.id())).isPresent();
    }

    /** The job this one of the tribe's would hold in place of {@code job}, by its body. */
    static String folded(MinecraftServer server, Tribe t, CreatureEntity c, String job) {
        if (!folds(server, t.id())) return job;
        return JobFold.of(job, t.find(c.getUUID()).filter(TribeMember::kin).isPresent() || RoleSkills.hasArms(features(c)));
    }

    /** The job a young one learnt from the friend it grew up with. */
    static final String TAG_RAISED = "PrimordiaRaisedAt";

    /** The job this creature is gifted at because of the work it did in a town, or of the friend it grew up with, or "". */
    public static String learntGift(CreatureEntity c) {
        String learnt = c.getPersistentData().getString(TAG_RAISED);
        return !learnt.isEmpty() ? learnt : c.getServer() == null ? "" : tribeOf(c).map(t -> dev.primordia.neoforge.civ.Townsfolk.gift(c.getServer(), t.id(), c.getUUID())).orElse("");
    }

    /** The body's skills with what long service in a role added ({@link NestService}): it comes along from the Nest. */
    private static Map<String, Double> served(CreatureEntity c, Map<String, Double> body) {
        List<String> seasoned = NestService.seasoned(folds(c) ? JobFold.served(c.work.days()) : c.work.days());
        if (seasoned.isEmpty()) return body;
        Map<String, Double> out = new LinkedHashMap<>(body);
        for (String role : seasoned) out.computeIfPresent(role, (k, v) -> v + NestService.SKILL);
        return out;
    }

    /** The last day of tribe work counted toward {@link NestService}. */
    static final String TAG_SERVED_DAY = "PrimordiaServedDay";

    /** One more day at a role the Nest knows, for a fed member met on a new day. The chief hears when it makes it Seasoned. */
    static void serve(MinecraftServer server, Tribe t, CreatureEntity c, String role, long day) {
        var data = c.getPersistentData();
        if (data.contains(TAG_SERVED_DAY) && data.getLong(TAG_SERVED_DAY) == day) return;
        boolean first = !data.contains(TAG_SERVED_DAY);
        data.putLong(TAG_SERVED_DAY, day);
        if (first || t.starving() || !NestRoles.ALL.contains(role)) return;
        List<String> before = NestService.seasoned(c.work.days());
        c.work.setDays(NestService.plus(c.work.days(), Map.of(role, 1)));
        ServerPlayer chief = server.getPlayerList().getPlayer(t.chief());
        if (chief != null && !before.contains(role) && NestService.seasoned(c.work.days()).contains(role))
            Notify.event(chief, "tribe", "nest.work.seasoned", c.getName(), net.minecraft.network.chat.Component.translatable("primordia.ui.journal.pack.job." + role));
    }

    /**
     * A creature joining the tribe keeps the role it had at its Nest or in the pack: it starts in it, and a role its
     * owner picked stays pinned. A role the tribe has no hut for yet is pinned too, which holds it open ({@link #unlocks}).
     */
    static Tribe arrive(MinecraftServer server, Tribe t, CreatureEntity c, String was) {
        KinStories.tell(server, c.getUUID(), dev.primordia.core.tribe.KinStory.Kind.JOINED, "");
        String role = folded(server, t, c, c.work.pin().isEmpty() ? was : c.work.pin());
        c.work.setRole("");
        if (!RoleSkills.JOBS.contains(role)) return t;
        if (!c.work.pin().isEmpty() || !unlocks(server, t).unlocked(role)) {
            TribeWorkData data = TribeWorkData.get(server);
            data.put(data.of(t).withPin(c.getUUID(), role));
        }
        return t.withRole(c.getUUID(), role);
    }

    /** Ticks this creature has held each job. */
    public static Map<String, Long> practice(CreatureEntity c) {
        Map<String, Long> out = new HashMap<>();
        var tag = c.getPersistentData().getCompound(TAG_PRACTICE);
        for (String job : tag.getAllKeys()) out.put(job, tag.getLong(job));
        return out;
    }

    /**
     * Counts the time since the last check toward the job the member holds. At most one recheck's worth a time, so
     * an extra recheck or a long absence adds nothing it didn't work for.
     */
    static void practise(CreatureEntity c, String role, long now) {
        var data = c.getPersistentData();
        long last = data.contains(TAG_PRACTICE_AT) ? data.getLong(TAG_PRACTICE_AT) : now;
        data.putLong(TAG_PRACTICE_AT, now);
        long gained = Math.max(0, Math.min(TribeWorkRules.ROLE_RECHECK_TICKS, now - last));
        if (gained == 0 || role.equals(Roles.IDLE)) return;
        var tag = data.getCompound(TAG_PRACTICE);
        long had = tag.getLong(role), full = dev.primordia.core.tribe.KinTalent.PRACTICE_FULL_TICKS;
        tag.putLong(role, Math.min(full, had + gained));
        if (had < full && had + gained >= full && c.getServer() != null) KinStories.tell(c.getServer(), c.getUUID(), dev.primordia.core.tribe.KinStory.Kind.MASTER, role);
        data.put(TAG_PRACTICE, tag);
    }

    /** For game tests and commands: sets how long a member has held a job. */
    public static void forTestsPractice(CreatureEntity c, String job, long ticks) {
        var tag = c.getPersistentData().getCompound(TAG_PRACTICE);
        tag.putLong(job, ticks);
        c.getPersistentData().put(TAG_PRACTICE, tag);
    }

    static Map<String, Double> withTools(Map<String, Double> skills, TribeWork w) {
        skills.replaceAll((role, v) -> w.hasTool(role) ? Math.min(RoleSkills.MAX, v + HutRules.TOOL_BONUS) : v);
        return skills;
    }

    /** Every skill a tenth better for a member under the Chief's Staff, never past the cap. */
    static Map<String, Double> withStaff(Map<String, Double> skills, boolean under) {
        if (under) skills.replaceAll((role, v) -> Math.min(RoleSkills.MAX, v + dev.primordia.core.tribe.TribeRules.STAFF_WORK));
        return skills;
    }

    static Map<String, Double> features(CreatureEntity c) {
        return RoleSkills.features(c.genome().orElse(null), PartDataLoader.INSTANCE);
    }

    public static double skill(CreatureEntity c, String role) {
        double own = skills(c).getOrDefault(role, 1.0);
        // A town crew's leader makes everyone in it a little better at the work, past the cap on a body's own skill.
        return tribeOf(c).filter(t -> roleOf(t, c.getUUID()).equals(role)).map(t -> own + Crews.bonus(c.getServer(), t.id(), role)).orElse(own);
    }

    /** Whether this member could hold {@code job}: it is open to the tribe, and the body can do it. */
    public static boolean canDo(MinecraftServer server, Tribe t, CreatureEntity c, String job) {
        Map<String, Double> f = features(c);
        return RoleAssignment.eligible(new RoleAssignment.Member(c.getUUID(), Roles.IDLE, Map.of(), RoleSkills.hasArms(f), false), job, unlocks(server, t));
    }

    // ---- who belongs where ------------------------------------------------------------------------------------

    /** The tribe a creature belongs to, if any. */
    public static Optional<Tribe> tribeOf(CreatureEntity c) {
        if (c.getServer() == null) return Optional.empty();
        Optional<Owner> o = c.groupOwner();
        if (o.isEmpty() || o.get().kind() != Owner.Kind.SETTLEMENT) return Optional.empty();
        return TribeSavedData.get(c.getServer()).get(o.get().id()).filter(t -> t.has(c.getUUID()));
    }

    public static String roleOf(Tribe t, UUID member) {
        return t.find(member).map(TribeMember::role).orElse(Roles.IDLE);
    }

    public static TribeWork work(MinecraftServer server, Tribe t) {
        return TribeWorkData.get(server).of(t);
    }

    public static TribeOrder order(MinecraftServer server, UUID tribe) {
        return TribeSavedData.get(server).get(tribe).map(t -> TribeMove.underway(server, tribe) ? TribeOrder.FOLLOW : work(server, t).order()).orElse(TribeOrder.WORK);
    }

    /** What unlocks roles for this tribe: its diet and its finished huts. */
    public static RoleAssignment.Unlocks unlocks(MinecraftServer server, Tribe t) {
        TribeWork w = work(server, t);
        java.util.Map<String, Integer> huts = new java.util.HashMap<>();
        for (HutKind k : HutKind.values()) huts.put(k.id(), w.built(k));
        huts.put(HutKind.LARDER.id(), t.larders()); // larders are counted on the tribe
        java.util.Set<String> held = new java.util.HashSet<>(w.pins().values());
        if (dev.primordia.neoforge.civ.TownSavedData.get(server).get(t.id()).isPresent()) {
            huts.put(dev.primordia.core.job.JobDef.TOWN, 1);
            for (var a : Crews.asks(server, t.id(), w, t.larders())) held.add(a.job()); // a Barracks opens its job as a Watch Post does
        }
        if (folds(server, t.id())) held.removeAll(JobFold.INTO.keySet()); // a pin from before the six jobs opens nothing
        return new RoleAssignment.Unlocks(t.copy().diet(), huts, held);
    }

    /**
     * May this player change roles and give tribe orders? The chief always; a teammate only once they have finished
     * their own creature stage (spec, "Living in a group and commanding it are separate").
     */
    public static boolean mayCommand(ServerPlayer p, Tribe t) {
        if (t.chief().equals(p.getUUID())) return true;
        return Stages.allows(p, StageRules.Feature.TRIBE_COMMAND)
                && Tribes.friendly(p.server, p.getUUID(), new Claimant(Claimant.SETTLEMENT, t.id()));
    }

    // ---- the Totem screen's Roles tab -------------------------------------------------------------------------

    /** One row of the Jobs tab, in job order: whether it is open (else {@code hint} says how), its count and lock, and the weapon it takes ("" for none). */
    public record RoleRow(String role, boolean unlocked, String hint, int target, int count, String icon, boolean locked, String weapon) {}

    public static List<RoleRow> rows(MinecraftServer server, UUID tribe) {
        Optional<Tribe> t = TribeSavedData.get(server).get(tribe);
        if (t.isEmpty()) return List.of();
        TribeWork w = work(server, t.get());
        RoleAssignment.Unlocks u = unlocks(server, t.get());
        Map<String, Integer> counts = new HashMap<>();
        boolean folds = folds(server, tribe);
        var owns = TribeTools.owns(server, t.get());
        for (TribeMember m : t.get().members()) counts.merge(folds ? JobFold.of(m.role()) : m.role(), 1, Integer::sum);
        Map<String, dev.primordia.core.job.JobDef> defs = dev.primordia.neoforge.job.Jobs.all();
        List<RoleRow> out = new ArrayList<>();
        for (String r : w.jobOrder()) {
            if (!RoleSkills.JOBS.contains(r)) continue;
            // A town's own jobs show only once the tribe has founded a town.
            if (defs.containsKey(r) && dev.primordia.core.job.JobDef.TOWN.equals(defs.get(r).unlock()) && !u.unlocked(r)) continue;
            String icon = defs.containsKey(r) ? defs.get(r).icon() : "";
            out.add(new RoleRow(r, u.unlocked(r), u.hint(r), w.target(r), counts.getOrDefault(r, 0), icon, w.isLocked(r),
                    TribeCombatRules.fighter(r) && folds ? w.gear().weaponFor(r, owns).map(dev.primordia.core.tribe.Weapon::id).orElse("") : ""));
        }
        return out;
    }

    /**
     * One member as the Jobs and Members tabs show it: its job and what it is doing (a task, or why it can't), whether
     * it is pinned or the tribe's best at its job, and its skill in each job in {@code rows}' order. Away members have
     * no skills and no activity.
     */
    public record Worker(UUID id, String name, String job, boolean kin, float health, float maxHealth, String task, String reason,
                         boolean pinned, boolean best, List<Float> skills, boolean here, String weapon) {}

    /** The member card's named-weapon line ("Redfang, 12 hunts"), empty before {@link dev.primordia.core.tribe.NamedWeapons#HUNTS} kills. */
    static String weaponLine(int hunts, UUID member) {
        return dev.primordia.core.tribe.NamedWeapons.named(hunts) ? dev.primordia.core.tribe.NamedWeapons.name(member) + ", " + hunts + " hunts" : "";
    }

    public static List<Worker> workers(MinecraftServer server, Tribe t, List<String> order) {
        ServerLevel level = Tribes.levelOf(server, t);
        TribeWork w = work(server, t);
        Map<UUID, Map<String, Double>> skills = new HashMap<>();
        Map<String, Double> top = new HashMap<>();
        for (TribeMember m : t.members()) {
            if (level == null || !(level.getEntity(m.id()) instanceof CreatureEntity c)) continue;
            Map<String, Double> s = skills(c);
            skills.put(m.id(), s);
            s.forEach((job, v) -> top.merge(job, v, Math::max));
        }
        List<Worker> out = new ArrayList<>();
        for (TribeMember m : t.members()) {
            var e = level == null ? null : level.getEntity(m.id());
            String name = e != null ? e.getName().getString() : (m.kin() ? "Kin" : "Companion") + " (away)";
            Map<String, Double> s = skills.get(m.id());
            List<Float> row = new ArrayList<>();
            if (s != null) for (String r : order) row.add((float) (double) s.getOrDefault(r, 1.0));
            var a = dev.primordia.neoforge.job.Activities.of(m.id());
            boolean doingIt = a.job().equals(m.role());
            boolean best = s != null && !m.role().equals(Roles.IDLE) && s.getOrDefault(m.role(), 0.0) >= top.getOrDefault(m.role(), 9.0) - 1e-6;
            float hp = e instanceof CreatureEntity c ? c.getHealth() : 0, max = e instanceof CreatureEntity c ? c.getMaxHealth() : 0;
            out.add(new Worker(m.id(), name, m.role(), m.kin(), hp, max, doingIt ? a.task() : "", doingIt ? a.reason() : "",
                    w.pins().containsKey(m.id()), best, row, e != null, weaponLine(w.gear().huntsOf(m.id()), m.id())));
        }
        return out;
    }

    /**
     * The Jobs tab's top strip: days of food, how the builders stand for materials (1 when none wait) and safety (low
     * in a raid, full with a guard). {@code pulling} names the need that is short ("food", "materials", "safety"), or "".
     */
    public record Needs(float foodDays, float materials, float safety, String pulling, int hands) {}

    public static Needs needs(MinecraftServer server, Tribe t, List<Worker> workers) {
        TribeWork w = work(server, t);
        float days = (float) AutoCounts.foodDays(t.food(), t.population());
        long waiting = workers.stream().filter(x -> dev.primordia.core.job.Reason.code(x.reason()).equals(dev.primordia.core.job.Reason.NO_MATERIALS)).count();
        long builders = workers.stream().filter(x -> x.job().equals(Roles.BUILDER)).count();
        float materials = builders == 0 ? 1 : 1 - (float) waiting / builders;
        boolean raid = RivalRaids.raidOn(t.id()).isPresent();
        long guards = workers.stream().filter(x -> x.job().equals(Roles.GUARD)).count();
        float safety = raid ? 0.2f : guards > 0 || !unlocks(server, t).unlocked(Roles.GUARD) ? 1f : 0.6f;
        int food = (int) workers.stream().filter(x -> x.job().equals(Roles.GATHERER) || x.job().equals(Roles.HUNTER)).count();
        if (days < 2) return new Needs(days, materials, safety, "food", food);
        if (raid) return new Needs(days, materials, safety, "safety", (int) guards);
        if (waiting > 0) return new Needs(days, materials, safety, "materials", (int) waiting);
        return new Needs(days, materials, safety, "", 0);
    }

    /** Members without a role, for the footer. */
    public static int idle(MinecraftServer server, UUID tribe) {
        return TribeSavedData.get(server).get(tribe)
                .map(t -> (int) t.members().stream().filter(m -> m.role().equals(Roles.IDLE)).count()).orElse(0);
    }

    /**
     * Sets a job's count. With Auto on this locks the job to the chief's number. Returns false if the player may not
     * command this tribe or the job is unknown. Applies at once.
     */
    public static boolean setTarget(ServerPlayer p, UUID tribe, String role, int n) {
        Optional<Tribe> t = commandable(p, tribe, role);
        if (t.isEmpty() || TownSavedData.get(p.server).get(tribe).isPresent()) return false; // a town's citizens choose
        TribeWorkData data = TribeWorkData.get(p.server);
        data.put(data.of(t.get()).withChiefTarget(role, RoleAssignment.clampTarget(n, Tribes.maxMembers(p.server, tribe))));
        applyNow(p, t.get());
        return true;
    }

    /** Hands a locked job's count back to Auto. */
    public static boolean unlockTarget(ServerPlayer p, UUID tribe, String role) {
        Optional<Tribe> t = commandable(p, tribe, role);
        if (t.isEmpty()) return false;
        TribeWorkData data = TribeWorkData.get(p.server);
        data.put(data.of(t.get()).unlocked(role));
        applyNow(p, t.get());
        return true;
    }

    /** Turns Auto head counts on or off. */
    public static boolean setAuto(ServerPlayer p, UUID tribe, boolean on) {
        Optional<Tribe> t = commandable(p, tribe, Roles.GATHERER);
        if (t.isEmpty() || TownSavedData.get(p.server).get(tribe).isPresent()) return false; // a town's citizens choose
        TribeWorkData data = TribeWorkData.get(p.server);
        data.put(data.of(t.get()).withAuto(on));
        applyNow(p, t.get());
        return true;
    }

    /** Puts a befriended creature at the head of a town crew; a null {@code who} takes the leader away. */
    public static boolean setLeader(ServerPlayer p, UUID town, String group, @org.jetbrains.annotations.Nullable UUID who) {
        String job = dev.primordia.core.civ.crew.CrewShares.jobOf(group);
        Optional<Tribe> t = commandable(p, town, job);
        if (t.isEmpty() || who != null && !Crews.mayLead(p.server, t.get(), job, who)) return false;
        TribeWorkData data = TribeWorkData.get(p.server);
        if (group.startsWith(dev.primordia.core.civ.crew.CrewShares.SQUAD) && !dev.primordia.neoforge.civ.war.Garrisons.group(town).equals(group)) return false;
        if (who != null) data.put(data.of(t.get()).withPin(who, "")); // it goes where it leads
        Crews.leader(p.server, town, group, who);
        applyNow(p, t.get());
        return true;
    }

    /** Sets a town's goal for the day: this crew's. */
    public static boolean setGoal(ServerPlayer p, UUID town, String job) {
        Optional<Tribe> t = commandable(p, town, job);
        if (t.isEmpty() || TownSavedData.get(p.server).get(town).isEmpty()) return false;
        Optional<net.minecraft.network.chat.Component> no = Crews.setGoal(p.server, t.get(), job);
        no.ifPresent(why -> dev.primordia.neoforge.util.Notify.bar(p, why.copy()));
        return no.isEmpty();
    }

    /** Picks the specialty of a town crew that met its goals. */
    public static boolean specialise(ServerPlayer p, UUID town, String id) {
        var s = dev.primordia.core.civ.crew.Specialty.byId(id);
        return s.isPresent() && commandable(p, town, s.get().job).isPresent() && TownSavedData.get(p.server).get(town).isPresent()
                && Crews.specialise(p.server, town, s.get());
    }

    /** Lets a town's citizens choose their work: every number and share the player set before is let go. */
    public static boolean letChoose(ServerPlayer p, UUID town) {
        Optional<Tribe> t = commandable(p, town, Roles.GATHERER);
        if (t.isEmpty() || TownSavedData.get(p.server).get(town).isEmpty()) return false;
        TribeWorkData data = TribeWorkData.get(p.server);
        Crews.letChoose(p.server, town);
        data.put(data.of(t.get()).letChoose());
        applyNow(p, t.get());
        return true;
    }

    /**
     * Whether the player knows this member by name: befriended, hatched by them, or a hero. The one rule for whom the
     * player may give a job; everyone else in a town finds their own.
     */
    public static boolean known(Tribe t, UUID member) {
        return t.find(member).filter(TribeMember::known).isPresent();
    }

    /** Pins a member to a job (empty unpins). The pin applies at once and the tribe never moves the member. */
    public static boolean pin(ServerPlayer p, UUID tribe, UUID member, String job) {
        Optional<Tribe> t = TribeSavedData.get(p.server).get(tribe);
        if (t.isEmpty() || !t.get().has(member) || !mayCommand(p, t.get()) || !job.isEmpty() && !known(t.get(), member)) return false;
        if (p.serverLevel().getEntity(member) instanceof CreatureEntity c) job = folded(p.server, t.get(), c, job);
        if (!job.isEmpty() && (!RoleSkills.JOBS.contains(job) || !unlocks(p.server, t.get()).unlocked(job))) return false;
        TribeWorkData data = TribeWorkData.get(p.server);
        data.put(data.of(t.get()).withPin(member, job));
        // The pin goes along if it moves to the pack or another Nest.
        if (p.serverLevel().getEntity(member) instanceof CreatureEntity c && (job.isEmpty() || NestRoles.ALL.contains(job))) c.work.setPin(job);
        applyNow(p, t.get());
        return true;
    }

    /** Moves a job up ({@code by} -1) or down (+1) the job order. */
    public static boolean moveJob(ServerPlayer p, UUID tribe, String job, int by) {
        Optional<Tribe> t = commandable(p, tribe, job);
        if (t.isEmpty()) return false;
        TribeWorkData data = TribeWorkData.get(p.server);
        data.put(data.of(t.get()).movedJob(job, by));
        applyNow(p, t.get());
        return true;
    }

    /** The tribe, if this player may change this job's settings (a town's Jobs tab too: boards only add seats). */
    private static Optional<Tribe> commandable(ServerPlayer p, UUID tribe, String role) {
        Optional<Tribe> t = TribeSavedData.get(p.server).get(tribe);
        if (t.isEmpty() || !RoleSkills.JOBS.contains(role) || !mayCommand(p, t.get())) return Optional.empty();
        return t;
    }

    /** Reassigns straight away, with the horn, so a change is seen (the 30 second check stays as a safety net). */
    private static void applyNow(ServerPlayer p, Tribe t) {
        Tribe fresh = TribeSavedData.get(p.server).get(t.id()).orElse(t);
        recheck(p.server, fresh);
        p.serverLevel().playSound(null, p.blockPosition(), PrimordiaSounds.TRIBE_HORN.get(), SoundSource.PLAYERS, 0.5f, 1.2f);
    }

    // ---- orders -----------------------------------------------------------------------------------------------

    /**
     * The tribe whose order a player's whistle changes: the one they lead, else the nearest friendly tribe whose
     * Totem is within {@link TribeWorkRules#RALLY_RANGE} and which they may command.
     */
    public static Optional<Tribe> commandedBy(ServerPlayer p) {
        Optional<Tribe> led = Tribes.ledBy(p);
        if (led.isPresent()) return led;
        String dim = p.level().dimension().location().toString();
        Tribe best = null;
        double bestD = (double) TribeWorkRules.RALLY_RANGE * TribeWorkRules.RALLY_RANGE;
        for (Tribe t : TribeSavedData.get(p.server).all()) {
            if (!t.totem().dim().equals(dim)) continue;
            double d = p.distanceToSqr(t.totem().x() + 0.5, t.totem().y(), t.totem().z() + 0.5);
            if (d <= bestD && mayCommand(p, t)) {
                best = t;
                bestD = d;
            }
        }
        return Optional.ofNullable(best);
    }

    /** Sneak-use of the Bone Whistle: the next tribe order. Returns false if the player commands no tribe. */
    public static boolean cycleOrder(ServerPlayer p) {
        Optional<Tribe> t = commandedBy(p);
        if (t.isEmpty()) return false;
        give(p, t.get(), work(p.server, t.get()).order().next());
        return true;
    }

    /** The order wheel's tribe wedges: gives a tribe order. Returns false if the player commands no tribe. */
    public static boolean giveOrder(ServerPlayer p, TribeOrder next) {
        Optional<Tribe> t = commandedBy(p);
        if (t.isEmpty()) return false;
        give(p, t.get(), next);
        return true;
    }

    /** The order wheel's Work late: the Work order, and the coming night the tribe works until midnight. */
    public static boolean workLate(ServerPlayer p) {
        Optional<Tribe> t = commandedBy(p);
        if (t.isEmpty()) return false;
        if (work(p.server, t.get()).order() != TribeOrder.WORK) setOrder(p.server, t.get(), TribeOrder.WORK);
        TribeDay.workLate(p.serverLevel(), t.get());
        Notify.bar(p, Notify.Tone.NEWS, "tribe.work_late.set", t.get().name());
        p.serverLevel().playSound(null, p.blockPosition(), PrimordiaSounds.TRIBE_HORN.get(), SoundSource.PLAYERS, 0.9f, 0.7f);
        return true;
    }

    private static void give(ServerPlayer p, Tribe t, TribeOrder next) {
        setOrder(p.server, t, next);
        Tactics.ordered(p, t, next);
        Tactics.hold(p.server, t);
        p.displayClientMessage(Notify.text("tribe.tribe_roles.msg", t.name(), next.title(), next.hint())
                .withStyle(next == TribeOrder.HOLD ? ChatFormatting.RED : ChatFormatting.GOLD), true);
        p.serverLevel().playSound(null, p.blockPosition(), PrimordiaSounds.TRIBE_HORN.get(), SoundSource.PLAYERS,
                0.9f, 0.8f + next.ordinal() * 0.2f);
    }

    public static void setOrder(MinecraftServer server, Tribe t, TribeOrder o) {
        TribeWorkData data = TribeWorkData.get(server);
        data.put(data.of(t).withOrder(o));
        if (o == TribeOrder.WORK) TribeGoals.releaseFollowers(t);
        if (o == TribeOrder.FOLLOW) TribeGoals.answerRally(server, t);
        recheck(server, t); // jobs pause outside Work and come back with it
    }

    // ---- the re-check -----------------------------------------------------------------------------------------

    static void recheckAll(MinecraftServer server) {
        for (Tribe t : TribeSavedData.get(server).all()) recheck(server, t);
    }

    /**
     * Gives every loaded member the job it should have ({@link Allocation}: pins, job order, best fit) and the matching
     * creature job. With Auto on, the counts are set from what the tribe needs first ({@link AutoCounts}).
     */
    public static void recheck(MinecraftServer server, Tribe t) {
        ServerLevel level = Tribes.levelOf(server, t);
        if (level == null || !level.isLoaded(Tribes.totemPos(t))) return;
        TribeWorkData data = TribeWorkData.get(server);
        TribeWork w = data.of(t);
        // Newcomers to a town choose their own work, so a job picked for one in an older world is let go.
        TribeWork cleaned = w.pinsOnly(t.members().stream().filter(TribeMember::known).map(TribeMember::id).collect(java.util.stream.Collectors.toSet()));
        if (folds(server, t.id())) {
            RoleAssignment.Unlocks open = unlocks(server, t);
            Map<String, List<String>> went = new HashMap<>();
            for (TribeMember m : t.members())
                if (JobFold.INTO.containsKey(m.role()) && level.getEntity(m.id()) instanceof CreatureEntity c && !c.isBaby())
                    went.computeIfAbsent(m.role(), k -> new ArrayList<>()).add(folded(server, t, c, m.role()));
            cleaned = cleaned.folded(went, open::unlocked);
            for (var pin : w.pins().entrySet()) // its body says what a pin from before the six jobs becomes, so it waits for it to load
                if (JobFold.INTO.containsKey(pin.getValue()) && level.getEntity(pin.getKey()) instanceof CreatureEntity c && !c.isBaby())
                    cleaned = cleaned.withPin(pin.getKey(), folded(server, t, c, pin.getValue()));
            if (cleaned != w) data.put(cleaned);
        }
        RoleAssignment.Unlocks u = unlocks(server, t);
        Map<UUID, CreatureEntity> loaded = new LinkedHashMap<>();
        List<RoleAssignment.Member> members = new ArrayList<>();
        // The Chief's Staff (brief T5): members near the chief, or near the Totem while the chief is away, work better.
        Optional<net.minecraft.world.phys.Vec3> staff = TribeTools.staffCentre(server, t);
        var bodies = JobBodyData.of(server, t.id());
        for (TribeMember m : t.members()) {
            if (!(level.getEntity(m.id()) instanceof CreatureEntity c) || !c.isAlive()) continue;
            if (c.isBaby()) { // hatchlings play by the Totem until they grow up
                applyJob(c, Roles.IDLE, Tribes.totemPos(t));
                continue;
            }
            loaded.put(m.id(), c);
            Map<String, Double> f = features(c);
            members.add(new RoleAssignment.Member(m.id(), folded(server, t, c, m.role()), withStaff(TribeUpgradeData.withBonuses(withTools(own(c, RoleSkills.skills(weights(), f)), w), server, t),
                    staff.map(at -> c.position().distanceToSqr(at) <= dev.primordia.core.tribe.TribeRules.STAFF_RANGE * dev.primordia.core.tribe.TribeRules.STAFF_RANGE).orElse(false)),
                    RoleSkills.hasArms(f), m.kin()));
        }
        // Whoever drives a vehicle leaves their job to somebody else for as long as they do, so they are no hands to share out. A guard is a guard there too.
        List<RoleAssignment.Member> here = members.stream().filter(m -> m.role().equals(Roles.GUARD) || !dev.primordia.neoforge.civ.vehicle.Drivers.busy(loaded.get(m.id()))).toList();
        if (cleaned.auto()) {
            Map<String, Integer> want = Crews.targets(server, t, needs(server, t, cleaned, here.size()), u, cleaned,
                    (int) here.stream().filter(m -> RoleAssignment.eligible(m, Roles.BUILDER, u)).count());
            if (!want.equals(cleaned.targets())) cleaned = cleaned.withTargets(want);
        }
        if (cleaned != w) data.put(cleaned);
        w = cleaned;
        Map<UUID, String> pins = new HashMap<>(Crews.pins(server, t, w.pins()));
        for (RoleAssignment.Member m : members) if (m.role().equals(Roles.TRADER) && TribeTrade.onTheWay(loaded.get(m.id()))) pins.put(m.id(), Roles.TRADER);
        Map<UUID, String> jobs = Allocation.assign(here, w.targets(), pins, w.jobOrder(), u);
        Crews.lead(server, t, members.stream().filter(m -> !loaded.get(m.id()).isDowned())
                .collect(java.util.stream.Collectors.toMap(RoleAssignment.Member::id, RoleAssignment.Member::skills)));
        var owns = TribeTools.owns(server, t);
        Tribe updated = t;
        for (RoleAssignment.Member m : members) {
            String role = jobs.getOrDefault(m.id(), Roles.IDLE);
            if (!role.equals(roleOf(t, m.id()))) {
                if (m.role().equals(Roles.IDLE) && !role.equals(Roles.IDLE) && t.find(m.id()).filter(TribeMember::newcomer).isEmpty()) announce(server, t, loaded.get(m.id()), role);
                updated = updated.withRole(m.id(), role);
            }
            CreatureEntity c = loaded.get(m.id());
            practise(c, role, level.getGameTime());
            JobBodyData.grow(c, t, role, bodies);
            serve(server, t, c, role, WorldClock.day(server));
            boolean armed = dev.primordia.neoforge.civ.war.Garrisons.militia(t.id(), m.id());
            String job = armed ? Roles.GUARD : w.order() == TribeOrder.WORK && !TribeGoals.away(c) ? role : Roles.IDLE;
            // Guards hold the foot of a Watch Post (spread over the posts); everyone else is based at the Totem.
            applyJob(c, job, job.equals(Roles.GUARD) ? HutLife.guardPost(level, t, c.getUUID()) : Tribes.totemPos(t));
            // Hunters and guards take a weapon (everyone does under the alarm), else show their tool.
            // A town's guards and militia never do: their parts are their weapons.
            boolean bare = armed || role.equals(Roles.GUARD) && dev.primordia.neoforge.civ.TownSavedData.get(server).get(t.id()).isPresent();
            Optional<dev.primordia.core.tribe.Weapon> weapon = bare ? Optional.empty() : w.gear().weaponFor(role, owns);
            boolean giant = w.gear().champion(m.id());
            var design = weapon.flatMap(w.gear()::design);
            c.setKinDesign(giant ? "" : design.map(dev.primordia.core.weapon.Design::code).orElse(""));
            String tool = bare ? "" : weapon.map(x -> giant ? x.giantTool() : x.tool()).orElse(toolFor(role, m.kin(), w));
            if (bare || weapon.isEmpty() || !ArmFetch.sent(level, t, c, tool)) c.setTribeTool(tool);
            // Hunters and guards fight with their skill; the weapon and the guard's shield count in a fight.
            TribeCombat.apply(c, role, m.skills().getOrDefault(role, 1.0) + Crews.bonus(server, t.id(), role), !bare && w.hasTool(role), weapon, design);
        }
        // Healers carry the healer staff (Spore's healer hut).
        for (UUID h : TribeCombatRules.healers(updated)) if (loaded.get(h) != null) loaded.get(h).setTribeTool(TribeCombatRules.HEALER_TOOL);
        if (updated != t) TribeSavedData.get(server).put(updated);
    }

    /** What Auto reads: grown members, days of food, open hut plans and whether raiders are about. */
    static AutoCounts.Needs needs(MinecraftServer server, Tribe t, TribeWork w, int grown) {
        double days = AutoCounts.foodDays(t.food(), t.population());
        boolean raid = RivalRaids.raidOn(t.id()).isPresent();
        // Fishing spots in reach, only for a town, whose fishers are a job of their own: the count scans the camp's water (brief T3 extra).
        ServerLevel level = Tribes.levelOf(server, t);
        int spots = level != null && !folds(server, t.id()) && w.built(HutKind.LARDER) > 0 ? Fishers.spotsInReach(level, t) : 0;
        return new AutoCounts.Needs(grown, days, w.openPlans(), raid, t.copy().diet(), spots);
    }

    /** Tells the chief what a member who just took up a job will do (0.19.0 playtest: what members do was unclear). */
    static void announce(MinecraftServer server, Tribe t, CreatureEntity c, String role) {
        var chief = server.getPlayerList().getPlayer(t.chief());
        if (chief == null) return;
        String name = c.hasCustomName() ? c.getCustomName().getString() : "A member";
        String title = role.substring(0, 1).toUpperCase(java.util.Locale.ROOT) + role.substring(1);
        dev.primordia.neoforge.util.Notify.event(chief, "tribe", Notify.text("tribe.tribe_roles.now", name, title, Roles.describe(role)).withStyle(net.minecraft.ChatFormatting.GRAY));
    }

    /**
     * The tool a member shows: its role's tool once a hut stocks it (Spore's tool huts). Companions keep their own look
     * and carry only the hunter's spear or the guard's shield (design list, "Members").
     */
    public static String toolFor(String role, boolean kin, TribeWork w) {
        if (!w.hasTool(role)) return "";
        if (!kin && !role.equals(Roles.HUNTER) && !role.equals(Roles.GUARD)) return "";
        return HutKind.toolOf(role);
    }

    /**
     * The creature job behind a role: builders build plans, guards hold a post ({@code totem}: the Totem, or the foot
     * of a Watch Post, see {@link HutLife#guardPost}), the rest use TribeGoals.
     */
    public static void applyJob(CreatureEntity c, String role, BlockPos totem) {
        Job want = Job.forRole(role);
        if (c.work.job() == want && (want != Job.GUARD || c.work.post().map(totem::equals).orElse(false))) return;
        // A town's guard stays where GuardPosts put it: on a post, or by the Hall in an alarm.
        if (want == Job.GUARD && dev.primordia.neoforge.civ.war.GuardPosts.townOf(c).isPresent() && c.work.job() == Job.GUARD) return;
        c.work.set(c, want, totem);
        if (c.getServer() != null) dev.primordia.neoforge.work.WorkData.get(c.getServer()).board().release(c.getUUID());
    }

    /**
     * The Trader's work: carrying goods to a rival on a trade route. Trade routes belong to the rival tribes code; with
     * no route a Trader earns nothing (spec), so this does nothing until that code fills it in.
     */
    public static Optional<BlockPos> traderWork(CreatureEntity trader) {
        return Optional.empty();
    }
}
