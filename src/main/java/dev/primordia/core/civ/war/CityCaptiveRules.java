package dev.primordia.core.civ.war;

/** What becomes of a town's troops in a rival city's hands ({@link CityCaptive}). Ours: in Bannerlord prisoners are sold or escape by chance. */
public final class CityCaptiveRules {
    private CityCaptiveRules() {}

    /** Days a city holds them before it lets them go. */
    public static final int DAYS = 20;
    /** Days before that at which their town is reminded. */
    public static final int WARNS = 5;
    /** Days those who are let go for nothing are hurt when they are home. Ransomed or freed by a peace, they come home sound. */
    public static final int HURT = 2;

    /** What their town pays for each of a stack, before the money scale: what a recruit of that rank costs to hire. */
    public static double ransom(Squad s) {
        return SquadTuning.now().price(s.rank().tier());
    }

    public static double ransom(Roster r) {
        double sum = 0;
        for (Squad s : r.stacks()) sum += s.size() * ransom(s);
        return sum;
    }

    /** Days until they are let go. */
    public static long left(long day, long taken) {
        return Math.max(0, taken + DAYS - day);
    }

    public static boolean letGo(long day, long taken) {
        return day - taken >= DAYS;
    }

    /** Whether today is the day their town is reminded. */
    public static boolean warns(long day, long taken) {
        return left(day, taken) == WARNS;
    }
}
