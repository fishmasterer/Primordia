package dev.primordia.neoforge.skill;

import org.jetbrains.annotations.Nullable;
import dev.primordia.core.ownership.Owner;
import dev.primordia.neoforge.ownership.Ownership;
import dev.primordia.neoforge.form.Forms;
import dev.primordia.core.skill.SkillParts;
import dev.primordia.core.civ.war.Party;
import dev.primordia.core.civ.war.PartyRules;
import dev.primordia.core.skill.Boon;
import dev.primordia.core.skill.Skill;
import dev.primordia.core.skill.Talent;
import dev.primordia.core.skill.TalentRules;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.field.Fields;
import dev.primordia.neoforge.civ.hero.Heroes;
import dev.primordia.neoforge.civ.war.Armies;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.entity.CreatureEntity;
import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.food.FoodProperties;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingEntityUseItemEvent;
import net.neoforged.neoforge.event.entity.living.LivingFallEvent;
import net.neoforged.neoforge.event.entity.living.LivingHealEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.level.BlockDropsEvent;

import java.util.Arrays;
import java.util.List;
import java.util.UUID;

/**
 * What players choose from as their skills grow, and those talents that act in the world itself (docs/skills.md, "Talents"). Each kind of
 * {@link Boon} is asked for in one place in the game: most of them where the skill of the same thing is, through {@link PartySkills#gift}.
 */
public final class Talents {
    private Talents() {}

    static void register() {
        var bus = NeoForge.EVENT_BUS;
        bus.addListener(EventPriority.LOW, Talents::struck);
        bus.addListener((LivingHealEvent e) -> { if (!e.getEntity().level().isClientSide) e.setAmount((float) (e.getAmount() * (1 + own(e.getEntity(), Boon.HEAL)))); });
        bus.addListener((LivingFallEvent e) -> { if (e.getEntity() instanceof ServerPlayer p) e.setDamageMultiplier((float) (e.getDamageMultiplier() * (1 - PartySkills.gift(p, Boon.FALL)))); });
        WorldClock.everyPlayer(20, Talents::reach);
        bus.addListener(Talents::ate);
        bus.addListener(Talents::harvested);
    }

    // ---- choosing ---------------------------------------------------------------------------------------------------

    /** The skills a player may choose talents of now. */
    static List<Skill> offers(ServerPlayer p) {
        return Arrays.stream(Skill.values()).filter(s -> Learning.open(p, s)).toList();
    }

    /** A player takes a talent they are offered. */
    public static boolean choose(ServerPlayer p, Talent t) {
        var with = TalentRules.choose(Skills.of(p.server, p.getUUID()), offers(p), s -> Skills.of(p.server, p.getUUID()).level(s), false, t);
        with.ifPresent(s -> Skills.change(p.server, p.getUUID(), x -> x.with(t)));
        return with.isPresent();
    }

    // ---- what a body has ---------------------------------------------------------------------------------------------

    /** What a player who is on has of something by their own talents. Those of a skill that is closed to them now wait, and so do those for a body without its part. */
    public static double own(ServerPlayer p, Boon b) {
        return TalentRules.gives(Skills.of(p.server, p.getUUID()).talents().stream().filter(t -> t.gives == b && Learning.open(p, t.skill)
                && (b.reach != Boon.Reach.BODY || SkillParts.has(t.skill, Forms.fight(p)))).toList(), b);
    }

    /** What the talents of one way of fighting add to all of its blows. */
    static double blows(ServerPlayer p, Skill way) {
        return TalentRules.gives(Skills.of(p.server, p.getUUID()).talents().stream().filter(t -> t.skill == way).toList(), Boon.DAMAGE);
    }

    /** What a player, whether they are on or not, chose of something. */
    public static double of(MinecraftServer server, UUID player, Boon b) {
        return TalentRules.gives(Skills.of(server, player).talents(), b);
    }

    /** What somebody's own talents do for their own body: a player's or a hero's. */
    private static double own(LivingEntity e, Boon b) {
        if (e instanceof ServerPlayer p) return own(p, b);
        return e instanceof CreatureEntity c ? Heroes.own(c, b) : 0;
    }

    /** What their own blow at this one gains from how things stand: their troops beside them, and either of the two nearly beaten. */
    public static double edge(LivingEntity by, LivingEntity struck) {
        double n = own(by, Boon.EDGE);
        return (n > 0 && led(by) ? n : 0) + (half(struck) ? own(by, Boon.FINISH) : 0) + (half(by) ? own(by, Boon.CORNERED) : 0);
    }

    private static boolean half(LivingEntity e) { return e.getHealth() < e.getMaxHealth() / 2; }

    /** The player who leads this creature as one of their own, if they are near it. Troops of a town's are none of these. */
    @Nullable
    private static ServerPlayer leads(LivingEntity e) {
        if (!(e instanceof CreatureEntity c) || c.standsFor().isPresent()) return null;
        return Ownership.owner(c).filter(o -> o.kind() == Owner.Kind.PLAYER && c.getServer().getPlayerList().getPlayer(o.id()) instanceof ServerPlayer p
                && p.level() == c.level() && p.distanceTo(c) <= PartyRules.WITH).map(o -> c.getServer().getPlayerList().getPlayer(o.id())).orElse(null);
    }

    private static void struck(LivingIncomingDamageEvent e) {
        if (e.getEntity().level().isClientSide || e.getSource().getEntity() == null) return;
        double n = own(e.getEntity(), Boon.GUARD);
        double off = n > 0 && led(e.getEntity()) ? n : 0;
        if (e.getSource().getDirectEntity() != e.getSource().getEntity()) off += own(e.getEntity(), Boon.SHELL);
        ServerPlayer covers = leads(e.getEntity()), sends = e.getSource().getEntity() instanceof LivingEntity by ? leads(by) : null;
        if (covers != null) off += PartySkills.gift(covers, Boon.COVER);
        // Never against a player or what is theirs, whatever their own talents say.
        double more = sends != null && BodySkills.player(e.getEntity()).isEmpty() ? PartySkills.gift(sends, Boon.PACK) : 0;
        if (off > 0 || more > 0) e.setAmount((float) (e.getAmount() * (1 - off) * (1 + more)));
    }

    /** Whether a player, or the one a hero follows, has troops beside them: on a battlefield, or on the road with a party that has caught up. */
    private static boolean led(LivingEntity e) {
        ServerPlayer p = e instanceof ServerPlayer x ? x : e instanceof CreatureEntity c ? Heroes.player(c) : null;
        if (p == null) return false;
        if (Fields.side(p).isPresent()) return true;
        Party party = Armies.of(p).orElse(null);
        return party != null && !party.roster().isEmpty() && party.dim().equals(p.level().dimension().location().toString()) && party.from(p.getX(), p.getZ()) <= PartyRules.WITH;
    }

    /** What a player's own talents add to their health, as a share of all of it. */
    public static void toughen(ServerPlayer p) {
        put(p, Attributes.MAX_HEALTH, "talent_health", own(p, Boon.HEALTH), AttributeModifier.Operation.ADD_MULTIPLIED_BASE);
    }

    private static void put(ServerPlayer p, Holder<Attribute> what, String id, double n, AttributeModifier.Operation how) {
        AttributeInstance a = p.getAttribute(what);
        ResourceLocation key = ResourceLocation.fromNamespaceAndPath(Primordia.MODID, id);
        if (a == null || (a.getModifier(key) == null ? 0 : a.getModifier(key).amount()) == n) return;
        a.removeModifier(key);
        if (n > 0) a.addPermanentModifier(new AttributeModifier(key, n, how)); // saved, as the body's health is
    }

    // ---- a player's own hands ----------------------------------------------------------------------------------------

    private static void reach(ServerPlayer p) {
        put(p, Attributes.BLOCK_INTERACTION_RANGE, "talent_reach", PartySkills.gift(p, Boon.REACH), AttributeModifier.Operation.ADD_VALUE);
    }

    private static void ate(LivingEntityUseItemEvent.Finish e) {
        if (!(e.getEntity() instanceof ServerPlayer p)) return;
        FoodProperties food = e.getItem().getFoodProperties(p);
        if (food == null) return;
        double more = food.nutrition() * PartySkills.gift(p, Boon.FEAST);
        int whole = (int) more + (p.getRandom().nextDouble() < more % 1 ? 1 : 0);
        if (whole > 0) p.getFoodData().eat(whole, 0);
    }

    /** What a ripe plant gave, it may give once more. */
    private static void harvested(BlockDropsEvent e) {
        if (!(e.getBreaker() instanceof ServerPlayer p) || p.isCreative() || !MinecraftActs.ripe(e.getState())) return;
        double odds = PartySkills.gift(p, Boon.CROPS);
        if (odds <= 0 || p.getRandom().nextDouble() >= odds) return;
        for (ItemEntity i : List.copyOf(e.getDrops())) e.getDrops().add(new ItemEntity(e.getLevel(), i.getX(), i.getY(), i.getZ(), i.getItem().copy()));
    }
}
