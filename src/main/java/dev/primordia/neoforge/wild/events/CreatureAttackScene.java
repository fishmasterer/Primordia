package dev.primordia.neoforge.wild.events;

import dev.primordia.core.wild.events.EventCreatureRules;
import dev.primordia.core.wild.events.WildEvents;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.claim.Claims;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.entity.Mights;
import dev.primordia.neoforge.progress.Progression;
import dev.primordia.neoforge.progress.WildSpawns;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.level.levelgen.Heightmap;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * The creature attack (Spore's): hungry hunters of the area's meat-eaters track one player in the open, away from a
 * Nest. Howls from two sides first; then two to four hunters of one species come in a pincer, half from each side, and
 * go for that player. Unlike a Nest raid it comes to the player, not the Nest. They give up once the player is 48
 * blocks off or reaches claimed land, and slink off when the event ends. When the whole pack is down, everyone who
 * fought it gets a hunt's DNA.
 */
final class CreatureAttackScene implements Scene {
    static final ResourceLocation STRONGER = ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "creature_attack");

    private UUID prey;
    private final BlockPos[] sides = new BlockPos[2];
    private final List<CreatureEntity> pack = new ArrayList<>();
    private boolean beaten;

    @Override
    public String prepare(ServerLevel level, ServerPlayer anchor, List<ServerPlayer> around) {
        prey = anchor.getUUID();
        if (sides[0] != null) return null; // set by a test
        double d = EventCreatureRules.ATTACK_MIN + level.random.nextInt(EventCreatureRules.ATTACK_MAX - EventCreatureRules.ATTACK_MIN + 1);
        double start = level.random.nextDouble() * Math.PI * 2;
        for (int i = 0; i < 8; i++) {
            double a = start + i * Math.PI / 4;
            BlockPos one = ground(level, anchor.getBlockX() + (int) Math.round(Math.cos(a) * d), anchor.getBlockZ() + (int) Math.round(Math.sin(a) * d));
            BlockPos two = ground(level, anchor.getBlockX() - (int) Math.round(Math.cos(a) * d), anchor.getBlockZ() - (int) Math.round(Math.sin(a) * d));
            if (one != null && two != null) {
                sides[0] = one;
                sides[1] = two;
                return null;
            }
        }
        return "no way in from two sides";
    }

    /** Open dry ground no one claims at this column, or null. */
    @Nullable
    private static BlockPos ground(ServerLevel level, int x, int z) {
        BlockPos at = new BlockPos(x, 0, z);
        if (!level.isLoaded(at)) return null;
        at = new BlockPos(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z), z);
        if (!level.getFluidState(at.below()).isEmpty() || !level.getFluidState(at).isEmpty()) return null;
        if (Claims.ownerAt(level.getServer(), level.dimension(), at).isPresent()) return null;
        return at;
    }

    /** For the game test: come from these two spots. */
    void preset(BlockPos one, BlockPos two) {
        sides[0] = one;
        sides[1] = two;
    }

    @Override
    public void leadIn(WildEventDirector.Live live, int left) {
        // Howls from one side, then the other.
        if (left % 30 != 0) return;
        BlockPos from = sides[(left / 30) % 2];
        live.level.playSound(null, from, SoundEvents.WOLF_HOWL, SoundSource.HOSTILE, 4.0f, 0.6f + live.level.random.nextFloat() * 0.2f);
    }

    @Override
    public boolean begin(WildEventDirector.Live live) {
        ServerLevel level = live.level;
        ServerPlayer target = level.getServer().getPlayerList().getPlayer(prey);
        if (target == null || !live.mayHunt(target)) return false;
        // Sized to the one they hunt and the huntable players by them, never to the rest of the area.
        List<Double> mights = new ArrayList<>();
        double group = EventCreatureRules.ATTACK_GROUP;
        for (ServerPlayer p : live.audience())
            if (live.mayHunt(p) && p.level() == level && p.distanceToSqr(target) <= group * group) mights.add(Mights.of(p));
        int n = EventCreatureRules.attackPack(mights.size(), level.random.nextDouble());
        double might = EventCreatureRules.attackMight(Mights.of(target), mights);
        // One species for the pack: the area's own meat-eater.
        var body = WildSpawns.designForEvent(level, sides[0], "runner", "creature_attack|" + WildEvents.key(live.area), false);
        int first = EventCreatureRules.firstSide(n);
        for (int i = 0; i < n; i++) {
            BlockPos at = sides[i < first ? 0 : 1].offset(i % 2, 0, i / 2 % 2);
            CreatureEntity c = Primordia.CREATURE.get().create(level);
            if (c == null) continue;
            c.setGenome(body);
            c.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, level.random.nextFloat() * 360, 0);
            c.finalizeSpawn(level, level.getCurrentDifficultyAt(at), MobSpawnType.EVENT, null);
            c.setPersistenceRequired();
            NightLurkerScene.scaleTo(c, might, STRONGER);
            live.own(c);
            level.addFreshEntity(c);
            c.setTarget(target);
            pack.add(c);
        }
        if (pack.isEmpty()) return false;
        for (BlockPos s : sides) level.playSound(null, s, SoundEvents.WOLF_GROWL, SoundSource.HOSTILE, 3.0f, 0.5f);
        return true;
    }

    @Override
    public boolean tick(WildEventDirector.Live live) {
        ServerLevel level = live.level;
        pack.removeIf(c -> !c.isAlive() || c.isRemoved());
        if (pack.isEmpty()) {
            beaten = true;
            for (ServerPlayer p : WildEventDirector.online(level.getServer(), live.takers)) {
                Progression.giveDna(p, EventCreatureRules.ATTACK_DNA, "hungry hunters beaten");
                Notify.news(p, Notify.Tone.NEWS, "wild_events.creature_attack.beaten");
            }
            return false;
        }
        if (live.age() % 10 != 0) return true;
        ServerPlayer target = level.getServer().getPlayerList().getPlayer(prey);
        double far = EventCreatureRules.ATTACK_GIVE_UP;
        boolean gone = target == null || target.level() != level || !live.mayHunt(target)
                || Claims.ownerAt(level.getServer(), level.dimension(), target.blockPosition()).isPresent()
                || pack.stream().allMatch(c -> c.distanceToSqr(target) > far * far);
        if (gone) return false;
        for (CreatureEntity c : pack) {
            // Anyone who struck one may be fought back; otherwise, back to the player they came for.
            if (c.getTarget() instanceof ServerPlayer p && p != target && live.mayHunt(p) && p.isAlive()) continue;
            if (c.getTarget() != target) c.setTarget(target);
        }
        return true;
    }

    @Override
    public void end(WildEventDirector.Live live) {
        for (CreatureEntity c : pack) {
            if (!c.isAlive() || c.isRemoved()) continue;
            live.level.sendParticles(ParticleTypes.POOF, c.getX(), c.getY() + 0.5, c.getZ(), 12, 0.4, 0.4, 0.4, 0.02);
            c.discard();
        }
        if (!beaten) for (ServerPlayer p : live.audience()) Notify.bar(p, Notify.Tone.NOTE, "wild_events.creature_attack.gone");
    }

    List<CreatureEntity> pack() {
        return pack;
    }

    boolean beaten() {
        return beaten;
    }
}
