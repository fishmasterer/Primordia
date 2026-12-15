package dev.primordia.neoforge.nest;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

/**
 * A player's migration and raid state (0.11.0), a data attachment kept apart from {@code EvolutionData}.
 *
 * @param scentsUpTo    the highest level a Migration Scent has been given for
 * @param scentLevel    the level of the current scent, 0 if none is active
 * @param siteDim       dimension of the migration site
 * @param siteX         site x
 * @param siteZ         site z
 * @param issuedAt      game time the scent was given
 * @param requiredPack  pack creatures that must arrive with you
 * @param lastRolledDay last day the nightly raid roll was made
 * @param lastRaidDay   last day a raid happened
 */
public record NestProgress(int scentsUpTo, int scentLevel, String siteDim, int siteX, int siteZ, long issuedAt,
                           int requiredPack, long lastRolledDay, long lastRaidDay) {
    public static final NestProgress NEW = new NestProgress(0, 0, "", 0, 0, 0, 0, Long.MIN_VALUE / 2, Long.MIN_VALUE / 2);

    private static final Codec<NestProgress> CURRENT_CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.INT.optionalFieldOf("scents_up_to", 0).forGetter(NestProgress::scentsUpTo),
            Codec.INT.optionalFieldOf("scent_level", 0).forGetter(NestProgress::scentLevel),
            Codec.STRING.optionalFieldOf("site_dim", "").forGetter(NestProgress::siteDim),
            Codec.INT.optionalFieldOf("site_x", 0).forGetter(NestProgress::siteX),
            Codec.INT.optionalFieldOf("site_z", 0).forGetter(NestProgress::siteZ),
            Codec.LONG.optionalFieldOf("issued_at", 0L).forGetter(NestProgress::issuedAt),
            Codec.INT.optionalFieldOf("required_pack", 0).forGetter(NestProgress::requiredPack),
            Codec.LONG.optionalFieldOf("last_rolled_day", NEW.lastRolledDay).forGetter(NestProgress::lastRolledDay),
            Codec.LONG.optionalFieldOf("last_raid_day", NEW.lastRaidDay).forGetter(NestProgress::lastRaidDay)
    ).apply(i, NestProgress::new));

    /** Saved with its save version (see {@link dev.primordia.neoforge.save.SaveFormats#NEST_PROGRESS}). */
    public static final Codec<NestProgress> CODEC = dev.primordia.neoforge.save.Versioned.codec(CURRENT_CODEC, dev.primordia.neoforge.save.SaveFormats.NEST_PROGRESS);

    public boolean migrating() { return scentLevel > 0; }

    public NestProgress withScent(int level, String dim, int x, int z, long now, int required) {
        return new NestProgress(Math.max(scentsUpTo, level), level, dim, x, z, now, required, lastRolledDay, lastRaidDay);
    }

    /** Marks scents up to {@code level} as handled without starting one (e.g. migration is turned off). */
    public NestProgress skipScentsTo(int level) {
        return new NestProgress(Math.max(scentsUpTo, level), scentLevel, siteDim, siteX, siteZ, issuedAt, requiredPack, lastRolledDay, lastRaidDay);
    }

    public NestProgress endMigration() {
        return new NestProgress(scentsUpTo, 0, "", 0, 0, 0, 0, lastRolledDay, lastRaidDay);
    }

    public NestProgress rolled(long day) {
        return new NestProgress(scentsUpTo, scentLevel, siteDim, siteX, siteZ, issuedAt, requiredPack, day, lastRaidDay);
    }

    public NestProgress raided(long day) {
        return new NestProgress(scentsUpTo, scentLevel, siteDim, siteX, siteZ, issuedAt, requiredPack, day, day);
    }
}
