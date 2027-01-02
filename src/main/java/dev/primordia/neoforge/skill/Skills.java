package dev.primordia.neoforge.skill;

import dev.primordia.core.skill.Growth;
import dev.primordia.core.skill.Sheet;
import dev.primordia.core.skill.Skill;
import dev.primordia.core.skill.SkillBook;
import dev.primordia.core.skill.Talent;
import dev.primordia.core.skill.TalentRules;
import dev.primordia.neoforge.PrimordiaConfig;
import dev.primordia.neoforge.civ.rival.Markets;
import dev.primordia.neoforge.form.Forms;
import dev.primordia.neoforge.network.Net;
import dev.primordia.neoforge.network.SkillsPayload;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.weapon.Weapons;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;

import java.util.Arrays;
import java.util.UUID;
import java.util.function.UnaryOperator;

/** What players have learnt (docs/skills.md): their one {@link Sheet} each, which only they are told of. A hero's is in {@code Heroes}. */
public final class Skills {
    private Skills() {}

    public static void register() {
        NeoForge.EVENT_BUS.addListener((ServerStartedEvent e) -> adopt(e.getServer()));
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedInEvent e) -> {
            if (!(e.getEntity() instanceof ServerPlayer p)) return;
            send(p);
            if (techniqueWaits(p)) Notify.Toast.of("skill_technique").title("skill.technique.waits").detail(Notify.text("skill.technique.waits.where", Component.keybind("key.primordia.skills"))).send(p);
        });
        Learning.register();
    }

    public static Sheet of(MinecraftServer server, UUID player) {
        return SkillsData.get(server).get().of(player);
    }

    /** How far a player has come in a skill, whether they are here or not. */
    public static double value(MinecraftServer server, UUID player, Skill skill) {
        return of(server, player).value(skill);
    }

    /** A skill of a player's is this now. A sum that went wrong changes nothing. */
    public static void set(MinecraftServer server, UUID player, Skill skill, double value) {
        if (!Double.isFinite(value)) return;
        change(server, player, s -> s.with(skill, value));
    }

    /** The one way a player's sheet changes. If they are here, they are told of each whole point, and their body goes by it. */
    static void change(MinecraftServer server, UUID player, UnaryOperator<Sheet> change) {
        Sheet was = of(server, player);
        SkillsData.get(server).update(b -> b.with(player, change));
        Sheet now = of(server, player);
        ServerPlayer p = server.getPlayerList().getPlayer(player);
        if (p == null || now == was) return;
        int level = now.growth().level();
        boolean points = Arrays.stream(Skill.values()).anyMatch(s -> was.level(s) != now.level(s));
        if (!points && now.talents().equals(was.talents()) && level == was.growth().level() && placed(was.growth(), now.growth())) return;
        send(p);
        if (level > was.begun().growth().level()) { // what an older world taught counts from the start, and Past tells of that
            Notify.Toast.of("skill_level").title("skill.level", level).detail(Notify.text("skill.level.place", now.growth().spareFocus(), now.growth().spareAttributes())).send(p);
            p.playNotifySound(SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 0.5f, 1.2f);
        }
        for (Skill s : Skill.values()) if (Learning.open(p, s) && TalentRules.opens(s, was.level(s), now.level(s), false))
            Notify.Toast.of("skill_talent").title("skill.talent", Notify.text("civ.heroes.skill." + s.id()), now.level(s)).detail(Notify.text(Talent.techniques(s) ? "skill.technique.choose" : "skill.talent.choose")).send(p);
        Markets.ranked(p, was.value(Skill.TRADING), now.value(Skill.TRADING));
        if (was.level(Skill.CLAWS) != now.level(Skill.CLAWS) || was.level(Skill.RUNNING) != now.level(Skill.RUNNING) || !now.talents().equals(was.talents())) Forms.applyStats(p);
    }

    /** Whether a player has a technique to choose now: they are told at login, also those whose old talents were handed back (docs/skills.md). */
    public static boolean techniqueWaits(ServerPlayer p) {
        Sheet s = of(p.server, p.getUUID());
        return TalentRules.open(Talents.offers(p), s::level, false, s.talents()).stream().anyMatch(o -> o.getFirst().technique());
    }

    private static boolean placed(Growth was, Growth now) {
        return was.attributes().equals(now.attributes()) && was.focus().equals(now.focus()) && was.gifts().equals(now.gifts());
    }

    /** What a player's level and their past gave them changes. */
    public static void grow(ServerPlayer p, UnaryOperator<Growth> change) {
        change(p.server, p.getUUID(), s -> s.with(change.apply(s.growth())));
    }

    /** How many times over everything teaches in this world: the server's to set. */
    public static double speed() {
        return PrimordiaConfig.LEARNING_SPEED.get();
    }

    private static void send(ServerPlayer p) {
        Net.send(p, new SkillsPayload(of(p.server, p.getUUID())));
    }

    /**
     * Brings in the trade rank and the carving skill that worlds from before the sheet kept with the markets and the weapons. Those
     * files hold on to them until this one has been read back from disk with them in it, so a crash between the saves loses nothing.
     */
    static void adopt(MinecraftServer server) {
        SkillsData skills = SkillsData.get(server);
        SkillBook read = skills.get();
        SkillBook now = read.adopt(Skill.TRADING, Markets.oldSkill(server)).adopt(Skill.CARVING, Weapons.oldSkill(server));
        // Only what was read back in full is let go of: an old file put back from a backup may have more in it.
        if (read.adopted() && now.equals(read)) {
            Markets.forgetOldSkill(server);
            Weapons.forgetOldSkill(server);
        } else skills.update(b -> now.asAdopted());
    }

    /** The start of a server whose sheets were saved with the old skills in them, or weren't yet. */
    public static void forTestsStart(MinecraftServer server, boolean adopted) {
        SkillsData.get(server).update(b -> new SkillBook(b.sheets(), adopted));
        adopt(server);
    }
}
