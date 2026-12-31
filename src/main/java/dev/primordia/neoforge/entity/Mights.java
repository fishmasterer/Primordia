package dev.primordia.neoforge.entity;

import dev.primordia.core.companion.Bond;
import dev.primordia.core.companion.ChampionRules;
import dev.primordia.core.companion.Might;
import dev.primordia.core.progress.StageGoals;
import dev.primordia.neoforge.data.Evolution;
import dev.primordia.neoforge.data.PartDataLoader;
import dev.primordia.neoforge.form.Forms;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.attributes.Attributes;

import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/** {@link Might} of what is in the world: creatures by their attributes, players with their gear, and stored ones by their body. */
public final class Mights {
    private Mights() {}

    /** Your pack counts toward the odds from this near. */
    private static final double SIDE = 32;
    /** The most hits a second that land, however light the weapon: a hurt creature can't be hurt again at once. */
    private static final double HITS = 2;

    public static double of(ServerPlayer p) {
        var body = Forms.genome(p).map(g -> dev.primordia.core.part.StatCalculator.profile(g, PartDataLoader.INSTANCE).abilities()).orElse(java.util.Set.of());
        // A player's speed attribute is half a creature's for the same pace.
        return Might.of(p.getMaxHealth(), p.getAttributeValue(Attributes.ATTACK_DAMAGE) * dev.primordia.neoforge.weapon.WeaponBlows.might(p), p.getAttributeValue(Attributes.ARMOR), p.getAttributeValue(Attributes.ARMOR_TOUGHNESS),
                p.getAttributeBaseValue(Attributes.MOVEMENT_SPEED) * 2, Math.min(HITS, p.getAttributeValue(Attributes.ATTACK_SPEED)), body);
    }

    /** One of {@code p}'s creatures that isn't in the world, from its body, its bond and {@code p}'s level. */
    public static double stored(ServerPlayer p, Optional<dev.primordia.core.genome.Genome> body, Bond bond) {
        return body.map(g -> Might.of(g, PartDataLoader.INSTANCE, Might.ownerBonus(Evolution.get(p).level()))).orElse(0.0);
    }

    private static List<CreatureEntity> pack(ServerPlayer p) {
        return p.serverLevel().getEntitiesOfClass(CreatureEntity.class, p.getBoundingBox().inflate(SIDE),
                c -> c.isAlive() && c.ownCompanion() && c.isOwnedBy(p) && c.order().inPack() && !c.isDowned());
    }

    /** A player and the pack at their side, together. */
    public static double side(ServerPlayer p) { return of(p) + might(pack(p)); }

    private static double might(List<CreatureEntity> pack) { return pack.stream().mapToDouble(CreatureEntity::might).sum(); }

    /** For a wild boss, or a chief who would fight as a champion: {@code p}'s odds against it with the pack at hand, and the companion most likely to go down; "" for anything else. */
    public static String odds(ServerPlayer p, CreatureEntity boss) {
        if (boss.isTame() || boss.rank() == StageGoals.Rank.NORMAL && Champion.could(boss) == ChampionRules.Kind.NONE) return "";
        List<CreatureEntity> pack = pack(p);
        // It is tougher for each friend who has hurt it, so they and their packs count too.
        double yours = of(p) + might(pack);
        for (ServerPlayer friend : p.serverLevel().players()) if (friend != p && friend.isAlive() && boss.coop().fought(friend)) yours += of(friend) + might(pack(friend));
        String frail = pack.stream().min(Comparator.comparingDouble(c -> Might.staying(c.getHealth(), c.getAttributeValue(Attributes.ARMOR), 0, List.of())))
                .map(c -> c.getName().getString()).orElse("");
        return Might.odds(yours, boss.might()).id() + "|" + frail;
    }
}
