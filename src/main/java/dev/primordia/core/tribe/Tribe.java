package dev.primordia.core.tribe;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.Optional;
import java.util.UUID;

/**
 * One player's tribe: its chief, Totem, the chief's copy, food store and members. Immutable; every change returns a
 * new record. Saved in the world (TribeSavedData), keyed by {@link #id}, so breaking and re-placing a Totem never
 * loses it.
 *
 * @param starvingDays days in a row the tribe couldn't eat in full at dusk
 * @param freeHatched  free kin hatched so far (of {@link TribeRules#FREE_KIN})
 * @param nextFreeHatch game time of the next free hatch
 * @param finishedHuts every finished hut, for the claim size
 * @param peak         the most members the tribe has had at once; it never goes down, so the town goal's 14 latches
 */
public record Tribe(UUID id, UUID chief, String name, Totem totem, ChiefCopy copy, int food, List<TribeMember> members,
                    int dens, int larders, int finishedHuts, int freeHatched, long nextFreeHatch, int starvingDays,
                    long foundedDay, long joinCounter, int peak) {
    /** Where the Totem stands. */
    public record Totem(String dim, int x, int y, int z) {}

    public Tribe {
        members = List.copyOf(members);
        if (name == null || name.isBlank()) name = "Tribe";
        food = Math.max(0, food);
        peak = Math.max(peak, members.size());
    }

    /** A tribe whose peak is its current population (records from before 0.16.6, and tests). */
    public Tribe(UUID id, UUID chief, String name, Totem totem, ChiefCopy copy, int food, List<TribeMember> members,
                 int dens, int larders, int finishedHuts, int freeHatched, long nextFreeHatch, int starvingDays,
                 long foundedDay, long joinCounter) {
        this(id, chief, name, totem, copy, food, members, dens, larders, finishedHuts, freeHatched, nextFreeHatch,
                starvingDays, foundedDay, joinCounter, 0);
    }

    /** Whether the tribe has reached the town's {@link TribeRules#TOWN_MEMBERS} at least once. */
    public boolean reachedTownSize() {
        return peak >= TribeRules.TOWN_MEMBERS;
    }

    /** A new tribe at founding, with the first free hatch due {@link TribeRules#FREE_HATCH_TICKS} from now. */
    public static Tribe found(UUID id, UUID chief, String name, Totem totem, ChiefCopy copy, int startingFood,
                              long gameTime, long day) {
        Tribe t = new Tribe(id, chief, name, totem, copy, 0, List.of(), 0, 0, 0, 0, gameTime + TribeRules.FREE_HATCH_TICKS, 0, day, 0);
        return t.storeFood(startingFood).tribe();
    }

    public int population() {
        return members.size();
    }

    public int kinCount() {
        int n = 0;
        for (TribeMember m : members) if (m.kin()) n++;
        return n;
    }

    public int cap(int maxMembers) {
        return TribeRules.populationCap(dens, maxMembers);
    }

    public int foodCap() {
        return TribeRules.foodCap(larders);
    }

    public int claimRadius() {
        return TribeRules.claimRadius(finishedHuts);
    }

    public boolean has(UUID member) {
        return find(member).isPresent();
    }

    public Optional<TribeMember> find(UUID member) {
        for (TribeMember m : members) if (m.id().equals(member)) return Optional.of(m);
        return Optional.empty();
    }

    public boolean starving() {
        return food == 0 && starvingDays > 0;
    }

    // ---- food -------------------------------------------------------------------------------------------------

    /** The tribe after storing food, and how much fit under the cap (the rest is not taken). */
    public record Stored(Tribe tribe, int accepted) {}

    public Stored storeFood(int points) {
        return storeFood(points, foodCap());
    }

    /** As {@link #storeFood(int)}, under a cap a town's Granary raised. */
    public Stored storeFood(int points, int cap) {
        int take = Math.max(0, Math.min(points, cap - food));
        return new Stored(with(food + take, members, freeHatched, nextFreeHatch, starvingDays), take);
    }

    /** What dusk did: food eaten and the kin that left from hunger, if any. */
    public record Dusk(Tribe tribe, int eaten, Optional<UUID> left) {}

    /**
     * Dusk: the members eat ({@link TribeRules#upkeep}). A tribe that can't eat in full empties its store
     * and counts a hungry day; after {@link TribeRules#STARVING_DAYS_TO_LEAVE} hungry days the newest kin leaves
     * and the count starts again. Companions are never lost to hunger.
     */
    public Dusk dusk() {
        return dusk(0, false, Set.of());
    }

    /**
     * The same where {@code fed} members take nothing from the store. From a town that stays hungry one leaves every
     * day, and not only the first time: the newest of those who came by themselves, or of its other kin when none is left. Nobody of {@code stay} leaves.
     */
    public Dusk dusk(int fed, boolean town, Set<UUID> stay) {
        int need = TribeRules.upkeep(Math.max(0, population() - fed));
        if (food >= need) return new Dusk(with(food - need, members, freeHatched, nextFreeHatch, 0), need, Optional.empty());
        int days = starvingDays + 1;
        if (days < TribeRules.STARVING_DAYS_TO_LEAVE) return new Dusk(with(0, members, freeHatched, nextFreeHatch, days), food, Optional.empty());
        Optional<TribeMember> newest = members.stream().filter(m -> m.kin() && !stay.contains(m.id()))
                .max(Comparator.comparing((TribeMember m) -> town && m.newcomer()).thenComparingLong(TribeMember::joined));
        if (newest.isEmpty()) return new Dusk(with(0, members, freeHatched, nextFreeHatch, days), food, Optional.empty());
        List<TribeMember> rest = new ArrayList<>(members);
        rest.remove(newest.get());
        return new Dusk(with(0, rest, freeHatched, nextFreeHatch, town ? TribeRules.STARVING_DAYS_TO_LEAVE - 1 : 0), food, Optional.of(newest.get().id()));
    }

    // ---- members ----------------------------------------------------------------------------------------------

    /** Adds a member if there is room under the cap and it isn't in already; otherwise returns this tribe. */
    public Tribe join(UUID member, TribeMember.Kind kind, int maxMembers) {
        if (has(member) || population() >= cap(maxMembers)) return this;
        List<TribeMember> m = new ArrayList<>(members);
        m.add(new TribeMember(member, kind, "idle", joinCounter + 1));
        return new Tribe(id, chief, name, totem, copy, food, m, dens, larders, finishedHuts, freeHatched, nextFreeHatch,
                starvingDays, foundedDay, joinCounter + 1, peak);
    }

    /** Adds a newcomer who moved into the House on {@code home}. */
    public Tribe moveIn(UUID member, String home, int maxMembers) {
        Tribe joined = join(member, TribeMember.Kind.KIN, maxMembers);
        if (joined == this) return this;
        List<TribeMember> m = new ArrayList<>(joined.members);
        TribeMember last = m.remove(m.size() - 1);
        m.add(new TribeMember(last.id(), last.kind(), last.role(), last.joined(), home, true));
        return joined.with(joined.food, m, freeHatched, nextFreeHatch, starvingDays);
    }

    /** The member living in the House on {@code home}, or in none with "". Who may and whether there is room is the town's ({@code Homes}). */
    public Tribe withHome(UUID member, String home) {
        List<TribeMember> m = new ArrayList<>(members);
        m.replaceAll(x -> x.id().equals(member) ? x.withHome(home) : x);
        return m.equals(members) ? this : with(food, m, freeHatched, nextFreeHatch, starvingDays);
    }

    /** The member as kin or as a companion from now on: kin raised to a hero live here as companions do. */
    public Tribe withKind(UUID member, TribeMember.Kind kind) {
        List<TribeMember> m = new ArrayList<>(members);
        m.replaceAll(x -> x.id().equals(member) ? x.withKind(kind) : x);
        return m.equals(members) ? this : with(food, m, freeHatched, nextFreeHatch, starvingDays);
    }

    /** How many members live in the House on {@code home}. */
    public int living(String home) {
        return (int) members.stream().filter(m -> m.home().equals(home)).count();
    }

    public Tribe leave(UUID member) {
        List<TribeMember> m = new ArrayList<>(members);
        m.removeIf(x -> x.id().equals(member));
        return m.size() == members.size() ? this : with(food, m, freeHatched, nextFreeHatch, starvingDays);
    }

    /** Whether a free kin hatch is due: fewer than {@link TribeRules#FREE_KIN} given, room under the cap, timer up. */
    public boolean freeHatchDue(long gameTime, int maxMembers) {
        return freeHatched < TribeRules.FREE_KIN && population() < cap(maxMembers) && gameTime >= nextFreeHatch;
    }

    /** A free kin hatched; the next is due {@link TribeRules#FREE_HATCH_TICKS} later. */
    public Tribe hatchFree(UUID kin, long gameTime, int maxMembers) {
        Tribe joined = join(kin, TribeMember.Kind.KIN, maxMembers);
        if (joined == this) return this;
        return joined.with(joined.food, joined.members, freeHatched + 1, gameTime + TribeRules.FREE_HATCH_TICKS, starvingDays);
    }

    /** Why a paid hatch can't happen now. */
    public enum HatchRefusal { FREE_PENDING, FULL, NO_FOOD, NO_DNA }

    public Optional<HatchRefusal> paidHatchRefusal(int dna, int maxMembers, boolean hearthbound) {
        if (freeHatched < TribeRules.FREE_KIN) return Optional.of(HatchRefusal.FREE_PENDING);
        if (population() >= cap(maxMembers)) return Optional.of(HatchRefusal.FULL);
        if (food < TribeRules.hatchFood(hearthbound)) return Optional.of(HatchRefusal.NO_FOOD);
        if (dna < TribeRules.HATCH_DNA) return Optional.of(HatchRefusal.NO_DNA);
        return Optional.empty();
    }

    /** A paid kin hatch: takes the food (DNA is the player's, taken by the caller). Check the refusal first. */
    public Tribe hatchPaid(UUID kin, int maxMembers, boolean hearthbound) {
        Tribe joined = join(kin, TribeMember.Kind.KIN, maxMembers);
        if (joined == this) return this;
        return joined.with(joined.food - TribeRules.hatchFood(hearthbound), joined.members, freeHatched, nextFreeHatch, starvingDays);
    }

    // ---- the rest ---------------------------------------------------------------------------------------------

    /** Removes up to {@code points} food (a raid, a theft), never below 0. */
    public Tribe takeFood(int points) {
        int left = Math.max(0, food - Math.max(0, points));
        return new Tribe(id, chief, name, totem, copy, left, members, dens, larders, finishedHuts, freeHatched,
                nextFreeHatch, starvingDays, foundedDay, joinCounter, peak);
    }

    public Tribe withCopy(ChiefCopy c) {
        return new Tribe(id, chief, name, totem, c, food, members, dens, larders, finishedHuts, freeHatched, nextFreeHatch,
                starvingDays, foundedDay, joinCounter, peak);
    }

    public Tribe withName(String n) {
        return new Tribe(id, chief, n, totem, copy, food, members, dens, larders, finishedHuts, freeHatched, nextFreeHatch,
                starvingDays, foundedDay, joinCounter, peak);
    }

    public Tribe withTotem(Totem t) {
        return new Tribe(id, chief, name, t, copy, food, members, dens, larders, finishedHuts, freeHatched, nextFreeHatch,
                starvingDays, foundedDay, joinCounter, peak);
    }

    /** A hut finished: Dens raise the cap, a Larder the food cap, and every hut counts toward the claim size. */
    public Tribe withHutFinished(HutKind k) {
        return new Tribe(id, chief, name, totem, copy, food, members, dens + (k == HutKind.DEN ? 1 : 0),
                larders + (k == HutKind.LARDER ? 1 : 0), finishedHuts + 1, freeHatched, nextFreeHatch, starvingDays, foundedDay, joinCounter, peak);
    }

    /** A finished hut was wrecked: its bonus (den room, larder store, claim count) stops until it is repaired. */
    public Tribe withHutLost(HutKind k) {
        return new Tribe(id, chief, name, totem, copy, food, members, Math.max(0, dens - (k == HutKind.DEN ? 1 : 0)),
                Math.max(0, larders - (k == HutKind.LARDER ? 1 : 0)), Math.max(0, finishedHuts - 1), freeHatched, nextFreeHatch,
                starvingDays, foundedDay, joinCounter, peak);
    }

    /** The tribe after paying food (never below 0). */
    public Tribe spendFood(int points) {
        return with(Math.max(0, food - points), members, freeHatched, nextFreeHatch, starvingDays);
    }

    /** The member with a new role ({@link RoleAssignment}); unchanged if it isn't a member or already has it. */
    public Tribe withRole(UUID member, String role) {
        List<TribeMember> m = new ArrayList<>(members);
        boolean changed = false;
        for (int i = 0; i < m.size(); i++) {
            if (m.get(i).id().equals(member) && !m.get(i).role().equals(role)) {
                m.set(i, m.get(i).withRole(role));
                changed = true;
            }
        }
        return changed ? with(food, m, freeHatched, nextFreeHatch, starvingDays) : this;
    }

    /** The same tribe with its peak raised to at least {@code p} (the peak never goes down). */
    public Tribe withPeak(int p) {
        if (p <= peak) return this;
        return new Tribe(id, chief, name, totem, copy, food, members, dens, larders, finishedHuts, freeHatched, nextFreeHatch,
                starvingDays, foundedDay, joinCounter, p);
    }

    private Tribe with(int f,List<TribeMember> m, int free, long nextFree, int starving) {
        return new Tribe(id, chief, name, totem, copy, f, m, dens, larders, finishedHuts, free, nextFree, starving, foundedDay, joinCounter, peak);
    }
}
