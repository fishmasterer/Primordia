package dev.primordia.neoforge.client;

import dev.primordia.core.anim.FirstLook;
import dev.primordia.core.anim.LabelSpot;
import dev.primordia.core.anim.LookFocus;
import dev.primordia.core.companion.StatusBoard;
import dev.primordia.neoforge.PrimordiaClientConfig;
import dev.primordia.neoforge.PrimordiaConfig;
import dev.primordia.neoforge.client.ui.Fine;
import dev.primordia.neoforge.client.ui.HudAnim;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.client.ui.WorkPips;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.entity.NestBlock;
import dev.primordia.neoforge.network.LookNest;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The label over what the crosshair rests on, in the thin style ({@link Fine}, no panel): a creature's name, its health as one thin line, and
 * one line of what matters most about it. A second line comes only when something is wrong or it is a boss. Hold Shift and the rest opens
 * beside it. Mod blocks get their name, and a Nest how it stands. It hangs over the head of what it names ({@link LabelSpot}), fades in after
 * a short look and lingers a moment after looking away ({@link LookFocus}), so sweeping the view across a herd doesn't flicker. Over a boss
 * whose bar is up it shows once, as you meet it, and then only with Shift ({@link FirstLook}).
 *
 * <p>What only the server knows (its tribe and job, its owner's name) is asked for when the label opens and now and then while it stays
 * ({@link dev.primordia.neoforge.network.LookQueryPayload}, {@link LookNest}), so it reaches only the player looking. The narrator reads it
 * when it opens ({@link dev.primordia.core.text.Narration}).
 */
public final class LookCard {
    private LookCard() {}

    private static final LookFocus focus = new LookFocus();
    private static final FirstLook met = new FirstLook();
    /** The block whose card shows (blocks have no id to look up again once the crosshair leaves). */
    private static BlockPos block;
    private static long blockKey = LookFocus.NOTHING;
    private static final dev.primordia.core.text.Narration narration = new dev.primordia.core.text.Narration();
    private static long narrated = LookFocus.NOTHING;

    /** How often an open card asks the server again, and the least gap between asks. */
    static final long REFRESH_MS = 1000, ASK_GAP_MS = 250;
    @org.jetbrains.annotations.Nullable private static dev.primordia.neoforge.network.LookInfoPayload info;
    private static int askedFor = -1;
    private static long askedAt = Long.MIN_VALUE / 2; // half, or the time since then overflows and nothing is ever asked

    /** The server's answer about a creature: kept while the card shows that creature. */
    public static void info(dev.primordia.neoforge.network.LookInfoPayload msg) {
        info = msg;
    }

    /** Asks the server about the creature whose card shows: at once for a new one, then every {@link #REFRESH_MS}. */
    private static void ask(CreatureEntity c, long now) {
        boolean fresh = c.getId() != askedFor;
        if (now - askedAt < ASK_GAP_MS || (!fresh && now - askedAt < REFRESH_MS)) return;
        askedFor = c.getId();
        askedAt = now;
        net.neoforged.neoforge.network.PacketDistributor.sendToServer(new dev.primordia.neoforge.network.LookQueryPayload(c.getId()));
    }

    @org.jetbrains.annotations.Nullable private static LookNest.Answer nest;
    private static BlockPos nestAsked;
    private static long nestAt = Long.MIN_VALUE;

    /** The server's answer about a Nest. */
    public static void nest(LookNest.Answer msg) {
        nest = msg;
    }

    /** What is known of the Nest here, asking for it as {@link #ask} does; null until the first answer. */
    @org.jetbrains.annotations.Nullable
    private static LookNest.Answer nestAt(BlockPos pos, long now) {
        if (now - nestAt >= (pos.equals(nestAsked) ? REFRESH_MS : ASK_GAP_MS)) {
            nestAsked = pos;
            nestAt = now;
            net.neoforged.neoforge.network.PacketDistributor.sendToServer(new LookNest.Ask(pos));
        }
        return nest != null && nest.pos().equals(pos) ? nest : null;
    }

    /** The server's answer for {@code c}, or null if it hasn't come yet. */
    @org.jetbrains.annotations.Nullable
    private static dev.primordia.neoforge.network.LookInfoPayload infoFor(CreatureEntity c) {
        return info != null && info.entityId() == c.getId() ? info : null;
    }

    /** The creature whose name the label shows now, so that it wears no name tag of its own under it. */
    private static int named = -1;
    private static long namedAt;

    static boolean names(CreatureEntity c) {
        return named == c.getId() && net.minecraft.Util.getMillis() - namedAt < 250; // no longer once the whole HUD is put away
    }

    /** One piece of a line: a small icon (or none), words in a colour, and pips (none below 0). */
    private record Bit(String icon, String words, int colour, int pips) {
        static Bit of(Component c, int colour) {
            return new Bit("", c.getString(), c.getStyle().getColor() != null ? 0xFF000000 | c.getStyle().getColor().getValue() : colour, -1);
        }

        double width() {
            return (icon.isEmpty() ? 0 : 10) + Tidepool.font().width(words) + (pips < 0 ? 0 : 4 + 5 * PIPS);
        }

        void draw(Fine f, double x, double y) {
            if (!icon.isEmpty()) {
                f.icon(icon, x, y);
                x += 10;
            }
            f.say(Component.literal(words), x, y, colour, 0);
            if (pips >= 0) f.pips(Math.min(PIPS, pips), PIPS, Fine.GOLD, x + Tidepool.font().width(words) + 4, y + 1.5);
        }
    }

    private static final int PIPS = dev.primordia.core.nest.NestRoles.MAX_PIPS;
    private static final int BONE = 0xFFFFFAEA, SOFT = 0xFFD5DDD3;

    /** What a label says: its name, one line under it, more lines only when they matter, and what Shift opens. */
    private static final class Words {
        Component title;
        Style style = Style.BLOCK;
        final List<Bit> first = new ArrayList<>();
        final List<Component> pressing = new ArrayList<>();
        final List<Bit> more = new ArrayList<>();

        void more(String icon, Component c) {
            more.add(new Bit(icon, c.getString(), BONE, -1));
        }
    }

    static void render(GuiGraphics g, Minecraft mc) {
        named = -1;
        if (mc.level == null || mc.player == null || mc.screen != null) {
            focus.reset();
            narrated = LookFocus.NOTHING;
            return;
        }
        long now = net.minecraft.Util.getMillis();
        focus.update(target(mc), now);
        float alpha = focus.alpha(now), part = mc.getTimer().getGameTimeDeltaPartialTick(true);
        if (focus.shown() == LookFocus.NOTHING) narrated = LookFocus.NOTHING;
        if (alpha < 0.05f || ClientState.hud.impressId() >= 0 || Befriending.shows()) return; // while you befriend one, and as it comes to you, that has the screen
        CreatureEntity creature = null;
        Words words;
        Vec3 head;
        double wide = 0.5;
        long shown = focus.shown();
        if (shown == blockKey && block != null) {
            BlockState state = mc.level.getBlockState(block);
            if (state.isAir()) return;
            words = block(mc, state, now);
            var shape = state.getShape(mc.level, block);
            head = Vec3.atLowerCornerOf(block).add(0.5, (shape.isEmpty() ? 1 : shape.max(net.minecraft.core.Direction.Axis.Y)) + 0.15, 0.5);
        } else if (mc.level.getEntity((int) shown) instanceof CreatureEntity c) {
            creature = c;
            named = c.getId();
            namedAt = now;
            if (BossBars.of(c) && !PadKeys.details()) { // its bar says the rest, so this is told once; Shift brings it back
                alpha *= infoFor(c) == null ? met.left(c.getUUID()) : met.look(c.getUUID(), now);
                if (alpha < 0.05f) return;
            }
            ask(c, now);
            words = creature(c, mc, infoFor(c));
            head = c.getPosition(part).add(0, c.getBbHeight() + 0.3, 0);
            wide = c.getBbWidth() / 2;
        } else {
            return;
        }
        if (shown != narrated) { // read it once when it opens
            narrated = shown;
            StringBuilder said = new StringBuilder(words.title.getString());
            for (Bit b : words.first) said.append(". ").append(b.icon.equals("attack") ? Component.translatable("primordia.look.might_is", b.words).getString() : b.words);
            for (Component line : words.pressing) said.append(". ").append(line.getString());
            for (Bit b : words.more) said.append(". ").append(b.words).append(b.pips < 0 ? "" : " " + Tidepool.tr("of", b.pips, Math.max(b.pips, PIPS)));
            if (mc.getNarrator().isActive() && narration.shouldSay(said.toString(), now)) mc.getNarrator().sayNow(Component.literal(said.toString()));
        }
        try (Fine f = Fine.open(g)) {
            draw(f, mc, words, creature, head.subtract(mc.gameRenderer.getMainCamera().getPosition()), wide, alpha);
        }
    }

    private static Words block(Minecraft mc, BlockState state, long now) {
        Words w = new Words();
        w.title = state.getBlock().getName();
        if (state.getBlock() instanceof NestBlock) {
            var n = nestAt(block, now);
            if (n == null) return w;
            boolean free = n.owner().isEmpty();
            if (n.yours()) w.title = Component.translatable("primordia.look.nest.yours");
            else if (!free) w.title = Component.translatable("primordia.look.nest.of", n.owner());
            if (free) w.first.add(Bit.of(Component.translatable("primordia.look.nest.free"), SOFT));
            else w.first.add(Bit.of(Component.translatable("primordia.look.nest.facts", state.getValue(NestBlock.LEVEL), n.residents(), n.room()), SOFT));
            if (n.yours()) w.first.add(new Bit("food", Component.translatable("primordia.look.nest.food", n.food()).getString(), BONE, -1));
            return w;
        }
        PieceLook.line(mc, block, state).ifPresent(l -> w.first.add(Bit.of(l, SOFT))); // a ship's piece says what Use does there
        return w;
    }

    private static Words creature(CreatureEntity c, Minecraft mc, @org.jetbrains.annotations.Nullable dev.primordia.neoforge.network.LookInfoPayload known) {
        Words w = new Words();
        Component[] party = party(c);
        w.title = party == null ? c.getName() : party[0];
        w.style = Style.of(c, mc, known);
        boolean mine = c.isTame() && c.isOwnedBy(mc.player), rival = known != null && !known.rival().isEmpty();
        boolean fights = known != null && known.might() > 0 && c.genome().isPresent();
        var parts = dev.primordia.neoforge.data.PartDataLoader.INSTANCE;
        Component how = !fights ? null : Component.translatable("primordia.look.fights."
                + dev.primordia.core.companion.Might.word(dev.primordia.core.part.StatCalculator.profile(c.genome().get(), parts)).id());

        // The one line: what it is to you and what it is doing.
        Component is = null;
        if (c.isDowned()) is = Component.translatable("primordia.look.downed").withStyle(st -> st.withColor(Fine.THEM_TEXT & 0xFFFFFF));
        else if (known != null && !rival && !known.role().isEmpty()) is = doing(roleName(known.role()), known);
        else if (mine && (known == null || known.tribe().isEmpty())) is = Component.translatable("primordia.look.order." + c.order().id());
        // Until the server answers, a kept creature that isn't yours says nothing rather than guess whose it is.
        // Nothing in a ship's rooms is told to be wild before the server has said it is no shipmate.
        else if (known != null || !c.isTame() && !dev.primordia.neoforge.voyage.Interiors.is(mc.level) || c.belonging() != dev.primordia.core.tribe.Belonging.NONE) {
            is = whose(c, mc, known);
            boolean wild = !c.isTame() && !rival && c.belonging() == dev.primordia.core.tribe.Belonging.NONE && (known == null || known.tribe().isEmpty());
            if (wild && !c.rank().title.isEmpty()) is = Component.literal(c.rank().title);
            else if (wild && c.ringSide() == dev.primordia.core.contest.RingSide.NONE && how != null && !c.isChampion() && known.odds().isEmpty()) is = Component.translatable("primordia.look.wild_as", how.getString().toLowerCase(Locale.ROOT));
        }
        if (party != null) is = is == null ? party[1] : Component.empty().append(is).append(" · ").append(party[1]);
        if (is != null) w.first.add(Bit.of(is, SOFT));
        if (fights) w.first.add(new Bit("attack", String.valueOf(known.might()), BONE, -1));

        // What can't wait for Shift: why it isn't working, how a boss compares, and what wins a rival over.
        StatusBoard.Entry status = c.status();
        if (!status.isNone()) w.pressing.add(statusLine(status));
        String[] odds = known == null ? new String[0] : known.odds().split("\\|", 2);
        if (odds.length == 2) {
            int colour = switch (odds[0]) { case "strong" -> 0xFFB9EFB6; case "even" -> Fine.NEWS; default -> Fine.THEM_TEXT; };
            w.pressing.add(Component.translatable("primordia.look.odds", Component.translatable("primordia.look.odds." + odds[0])).withStyle(st -> st.withColor(colour & 0xFFFFFF)));
        }
        if (known != null && !known.wants().isEmpty()) w.pressing.add(Component.translatable("primordia.look.rival_wants", known.wants()));

        // The rest, beside it.
        if (!c.givenName().isEmpty()) w.more("parts", Component.literal(c.speciesName()));
        if (known != null && !known.tribe().isEmpty() && !rival) w.more("banner", Component.translatable("primordia.look.tribe", known.tribe()));
        // Its marking, when it is one to be learnt from it.
        String coat = c.genome().map(g -> g.paint() == null ? "" : g.paint().pattern()).orElse("");
        if (!dev.primordia.core.genome.CoatPatterns.free(coat)) {
            boolean own = dev.primordia.core.genome.CoatPatterns.known(coat, ClientState.unlocked());
            w.more("parts", Component.translatable(own ? "primordia.look.pattern" : "primordia.look.pattern.new",
                    Component.translatable("primordia.ui.editor.pattern." + dev.primordia.core.genome.CoatPatterns.kind(coat)),
                    Component.translatable("primordia.ui.journal.species.rarity." + dev.primordia.core.genome.CoatPatterns.tier(coat).id())));
        }
        // What it would be good at, wild ones too: the reason to befriend one creature over another (Nest system design).
        if (!rival && c.genome().isPresent()) {
            List<String> seasoned = known == null || known.seasoned().isEmpty() ? List.of() : List.of(known.seasoned().split(","));
            var able = dev.primordia.core.nest.NestService.with(WorkPips.of(c.genome().get()), seasoned);
            for (var r : dev.primordia.core.nest.NestRoles.shown(able)) w.more.add(new Bit("role_" + r.role(), WorkPips.name(r.role()), BONE, r.pips()));
            if (!seasoned.isEmpty()) w.more("level", Component.translatable("primordia.look.seasoned", String.join(", ", seasoned.stream().map(WorkPips::name).toList())));
            var skill = dev.primordia.core.companion.FieldSkills.of(able, seasoned);
            if (!skill.none() && (mine && c.order().inPack() && c.belonging() == dev.primordia.core.tribe.Belonging.NONE || !c.isTame())) w.more("order_follow", Component.translatable("primordia.look.field", Component.translatable("primordia.look.field." + skill.role())));
        }
        if (known != null && !known.talent().isEmpty()) talentLine(known.talent()).ifPresent(l -> w.more("level", l));
        w.more("health", Component.translatable("primordia.look.health", Math.round(c.getHealth()), Math.round(c.getMaxHealth())));
        if (c.growth() < 0.995) w.more("speed", Component.translatable("primordia.look.growth", Math.round(c.growth() * 100)));
        if (c.training() > 0) w.more("level", Component.translatable("primordia.look.training", c.training()));
        if (fights) {
            w.more("attack", Component.translatable("primordia.look.might", known.might(), how));
            var top = dev.primordia.core.companion.Might.topParts(c.genome().get(), parts, 2).stream().map(JournalScreen::partName).toList();
            if (!top.isEmpty()) w.more("attack", Component.translatable("primordia.look.might_from", String.join(", ", top)));
            if (!c.isTame() && (c.isGiant() || c.isApex())) w.more("armour", Component.translatable("primordia.look.tough_hide"));
        }
        if (odds.length == 2 && !odds[1].isEmpty()) w.more("downed", Component.translatable("primordia.look.at_risk", odds[1]));
        return w;
    }

    /** What the crosshair is on as a {@link LookFocus} key: a creature's id, or a mod block's position. */
    private static long target(Minecraft mc) {
        HitResult hit = mc.hitResult;
        if (hit instanceof EntityHitResult eh && eh.getEntity() instanceof CreatureEntity c && !c.isInvisible()) return c.getId();
        if (hit instanceof BlockHitResult bh && hit.getType() == HitResult.Type.BLOCK) {
            BlockState state = mc.level.getBlockState(bh.getBlockPos());
            if (!BuiltInRegistries.BLOCK.getKey(state.getBlock()).getNamespace().equals(dev.primordia.neoforge.Primordia.MODID))
                return LookFocus.NOTHING;
            if (dev.primordia.neoforge.voyage.Doorways.openHere(state)) return LookFocus.NOTHING; // an open door isn't there to the eye
            long key = Long.MIN_VALUE | (bh.getBlockPos().asLong() & Long.MAX_VALUE); // negative, never a creature id
            if (key == LookFocus.NOTHING) key--;
            if (key != blockKey) {
                block = bh.getBlockPos().immutable();
                blockKey = key;
            }
            return key;
        }
        return LookFocus.NOTHING;
    }

    /** Who leads a party on the roads and what they are about, which the name over it says as one line; null for anybody else. */
    @org.jetbrains.annotations.Nullable
    private static Component[] party(CreatureEntity c) {
        return c.getCustomName() != null && c.getCustomName().getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents t
                && t.getKey().equals("primordia.msg.civ.roam.tag") && t.getArgs().length == 2
                ? new Component[]{said(t.getArgs()[0]), said(t.getArgs()[1])} : null;
    }

    private static Component said(Object arg) { return arg instanceof Component c ? c : Component.literal(String.valueOf(arg)); }

    private static Component whose(CreatureEntity c, Minecraft mc,
                                   @org.jetbrains.annotations.Nullable dev.primordia.neoforge.network.LookInfoPayload known) {
        Component line;
        // A tribe's kin and a rival tribe's members belong to their tribe, not to "someone" or the wild (playtest 0.25.8).
        if (c.ringSide() != dev.primordia.core.contest.RingSide.NONE) { // in a colosseum only their side matters
            line = Component.translatable("primordia.look.ring." + c.ringSide().key()).withStyle(st -> st.withColor(c.ringSide().rgb));
        } else if (known != null && known.rival().startsWith("city_")) {
            // A rival city's folk: "Fenreach · Market keeper · friendly" (playtest 19 Dec: they read "Wild").
            line = Component.translatable("primordia.look." + known.rival(), known.owner(),
                    Component.translatable("primordia.look.city_role." + (known.role().isEmpty() ? "citizen" : known.role())));
        } else if (known != null && known.rival().equals("crew")) {
            // One that crews a ship: "Sky's shipmate · Cook".
            line = Component.translatable("primordia.look.crew", known.owner(), Component.translatable("primordia.ui.voyage.mates.job." + known.role()));
        } else if (known != null && !known.rival().isEmpty()) line = Component.translatable("primordia.look.rival." + known.rival());
        // Your own tribe's kin say so too, not "Your companion" (playtest, 22 Dec 2026: "own tribe kin don't have labels").
        else if (known != null && !known.tribe().isEmpty()) line = Component.translatable(c.isTame() && c.isOwnedBy(mc.player) ? "primordia.look.kin_yours" : "primordia.look.kin");
        // Before the server's answer, what every client knows: a rival's never reads "Wild", kin always read as kin.
        else if (known == null && c.belonging() == dev.primordia.core.tribe.Belonging.RIVAL) line = Component.translatable("primordia.look.rival");
        else if (known == null && c.belonging() == dev.primordia.core.tribe.Belonging.KIN)
            line = Component.translatable(c.isTame() && c.isOwnedBy(mc.player) ? "primordia.look.kin_yours" : "primordia.look.kin");
        else if (c.isTame() && c.isOwnedBy(mc.player)) line = Component.translatable("primordia.look.yours");
        else if (c.isTame() && known != null && !known.owner().isEmpty()) line = Component.translatable("primordia.look.owned_by", known.owner());
        else line = Component.translatable(c.isTame() ? "primordia.look.tamed" : "primordia.look.wild");
        if (c.isChampion() || c.rank() == dev.primordia.core.progress.StageGoals.Rank.NORMAL && known != null && !known.odds().isEmpty()) return Component.translatable("primordia.look.champion").append(" · ").append(line);
        String rank = c.rank().title;
        return rank.isEmpty() ? line : Component.literal(rank + " · ").append(line);
    }

    private static Component roleName(String role) {
        return Component.translatable(role.equals("chief") ? "primordia.look.chief" : "primordia.ui.journal.pack.job." + role);
    }

    /** {@code line} with what the creature is doing now, or why it waits. */
    private static Component doing(Component line, dev.primordia.neoforge.network.LookInfoPayload known) {
        // What it is doing, or why it can't (job system redesign, look card).
        if (!known.reason().isEmpty()) return line.copy().append(Component.literal(" · ")).append(Component.literal(
                Tidepool.tr("jobs.waiting", TotemScreen.reasonText(known.reason()))).withStyle(s -> s.withColor(Tidepool.BAD_LIGHT & 0xFFFFFF)));
        if (!known.task().isEmpty()) return line.copy().append(Component.literal(" · " + Tidepool.tr("jobs.task." + known.task())));
        return line;
    }

    /** "Good eye: builds faster · veteran": the knack this member was born with, and how practised it is ({@code KinTalent}). What it is poor at isn't told. */
    private static java.util.Optional<Component> talentLine(String talent) {
        String[] t = talent.split("\\|", -1);
        if (t.length < 3 || t[0].isEmpty()) return java.util.Optional.empty();
        String knack = "primordia.kin.knack." + t[0]; // only the jobs a kin can be born to have one; a trade learnt in a town is just named
        net.minecraft.network.chat.MutableComponent line = net.minecraft.client.resources.language.I18n.exists(knack)
                ? Component.translatable("primordia.look.knack", Component.translatable(knack), Component.translatable(knack + ".does"))
                : Component.translatable("primordia.look.gift", Component.translatable("primordia.ui.journal.pack.job." + t[0]));
        if (!t[2].isEmpty()) line.append(Component.literal(" · ")).append(Component.translatable("primordia.look.rank." + t[2]));
        return java.util.Optional.of(line.withStyle(st -> st.withColor(Tidepool.GILT & 0xFFFFFF)));
    }

    private static Component statusLine(StatusBoard.Entry status) {
        Object[] args = status.reason() == StatusBoard.Reason.NEEDS_ITEM ? new Object[] {itemName(status.detail())}
                : status.reason() == StatusBoard.Reason.STUCK ? new Object[] {TotemScreen.reasonText(status.detail())}
                : status.reason() == StatusBoard.Reason.MOOD ? new Object[] {Component.translatable("primordia.ui.town.mood.want." + status.detail())} : new Object[0];
        int colour = status.reason().priority == StatusBoard.Priority.BLOCKING ? Tidepool.BAD_LIGHT : Tidepool.SAND;
        return Component.translatable(status.reason().key(), args).withStyle(s -> s.withColor(colour & 0xFFFFFF));
    }

    private static Component itemName(String id) {
        var item = BuiltInRegistries.ITEM.get(net.minecraft.resources.ResourceLocation.tryParse(id));
        return item == net.minecraft.world.item.Items.AIR ? Component.literal(id) : Component.translatable(item.getDescriptionId());
    }

    /** The colour of the name and of the health line: teal for your own, warm red for what is stronger than most, gold for the rest. */
    enum Style {
        YOURS(0xFF9FF5E4, Fine.YOU), OWNED(BONE, Fine.GOLD), TRIBE(0xFFFFE7A3, Fine.GOLD), ALPHA(0xFFF0C766, Fine.GOLD), WILD(BONE, Fine.GOLD), MIGHTY(Fine.THEM_TEXT, Fine.THEM), BLOCK(BONE, Fine.GOLD);

        final int ink;
        final String bar;

        Style(int ink, String bar) {
            this.ink = ink;
            this.bar = bar;
        }

        static Style of(CreatureEntity c, Minecraft mc, @org.jetbrains.annotations.Nullable dev.primordia.neoforge.network.LookInfoPayload known) {
            if (c.isTame() && c.isOwnedBy(mc.player)) return YOURS;
            if (known != null && (known.rival().equals("hostile") || known.rival().equals("city_hostile"))) return MIGHTY;
            if (known != null && (!known.tribe().isEmpty() || known.rival().startsWith("city_") || known.rival().startsWith("troops") || List.of("lord", "ruler", "robber").contains(known.rival()) || known.rival().equals("crew"))) return TRIBE;
            if (known == null && c.belonging() != dev.primordia.core.tribe.Belonging.NONE) return TRIBE;
            if (c.isTame()) return OWNED;
            return c.isAlpha() ? ALPHA : c.rank() == dev.primordia.core.progress.StageGoals.Rank.NORMAL ? WILD : MIGHTY;
        }
    }

    /** Fine pixels: how far down the name, the health line and a line of words go, and the longest line. */
    private static final double NAME = 13, BAR = 7, LINE = 11, GAP = 5, WIDEST = 230;

    private static void draw(Fine f, Minecraft mc, Words w, @org.jetbrains.annotations.Nullable CreatureEntity c, Vec3 off, double half, float alpha) {
        var font = Tidepool.font();
        double most = Math.min(WIDEST, f.w - 2 * LabelSpot.EDGE);
        Component name = Tidepool.title(Tidepool.fitTitle(font, w.title.getString(), (int) most));
        double first = -GAP;
        for (Bit b : w.first) first += b.width() + GAP;
        List<String> pressing = new ArrayList<>();
        for (Component line : w.pressing) pressing.add(Tidepool.fit(font, line.getString(), (int) most));
        boolean stacked = first > most; // too long for one line: each piece gets its own
        boolean hint = !w.more.isEmpty() && !PrimordiaConfig.get(PrimordiaClientConfig.LOOK_MORE_KNOWN);
        String key = Touch.on() ? Touch.label(Minecraft.getInstance().options.keyShift) : Component.translatable(EvadeClient.onController.getAsBoolean() ? "primordia.look.more_pad" : "primordia.look.more_key").getString();
        int bar = c == null ? 0 : (int) Math.max(40, Math.min(90, font.width(name) * 0.9));
        double wide = Math.max(font.width(name), Math.max(bar, stacked ? 0 : first));
        if (stacked) for (Bit b : w.first) wide = Math.max(wide, Math.min(most, b.width()));
        for (String line : pressing) wide = Math.max(wide, font.width(line));
        double high = NAME + (c == null ? 0 : BAR) + LINE * ((w.first.isEmpty() ? 0 : stacked ? w.first.size() : 1) + pressing.size()) + (hint ? Fine.KEY_H + 2 : 0);
        double[] at = HelmClient.project(f.g, off);
        LabelSpot spot = LabelSpot.over(at == null ? Double.NaN : at[0] / f.unit, at == null ? Double.NaN : at[1] / f.unit, wide, high, f.w, f.h, Hud.cardTop() / f.unit);
        double x = Math.round(spot.x() * 2) / 2.0, y = Math.round(spot.y() * 2) / 2.0;
        f.alpha(alpha);
        if (c != null && c.isAlpha()) { // its crown, whoever it belongs to
            f.icon("crown", x - font.width(name) / 2.0 - 5, y);
            f.say(name, x + 6, y, w.style.ink, 0.5);
        } else f.say(name, x, y, w.style.ink, 0.5);
        y += NAME;
        if (c != null) {
            f.bar(6, x - bar / 2.0, y, bar, w.style.bar, HudAnim.of("look:" + c.getId(), c.isDowned() ? 0 : c.getHealth() / Math.max(1f, c.getMaxHealth())).shown());
            y += BAR;
        }
        double from = x - first / 2;
        for (Bit b : w.first) {
            if (stacked) {
                new Bit(b.icon, Tidepool.fit(font, b.words, (int) most - 10), b.colour, b.pips).draw(f, x - Math.min(most, b.width()) / 2, y);
                y += LINE;
            } else {
                b.draw(f, from, y);
                from += b.width() + GAP;
            }
        }
        if (!stacked && !w.first.isEmpty()) y += LINE;
        for (int i = 0; i < pressing.size(); i++) {
            var colour = w.pressing.get(i).getStyle().getColor();
            f.say(Component.literal(pressing.get(i)), x, y, colour == null ? BONE : 0xFF000000 | colour.getValue(), 0.5);
            y += LINE;
        }
        if (w.more.isEmpty()) return;
        if (PadKeys.details()) {
            if (hint) known();
            beside(f, w.more, at == null ? f.w / 2 : at[0] / f.unit + half * HelmClient.scale(f.g, off) / f.unit, y + 3, alpha);
        } else if (hint) {
            String more = Component.translatable("primordia.look.more").getString();
            double kx = x - (Fine.keyWide(key) + 4 + font.width(more)) / 2.0;
            f.say(Component.literal(more), kx + f.key(key, kx, y + 1, false) + 4, y + 2, SOFT, 0);
        }
    }

    /** What Shift opens: a bone line down its side, and a line for each fact. */
    private static void beside(Fine f, List<Bit> lines, double right, double under, float alpha) {
        double wide = 0, high = lines.size() * 13 - 2;
        for (Bit b : lines) wide = Math.max(wide, Math.min(f.w - 20, b.width()));
        double x = LabelSpot.beside(Math.min(right + 6, f.w), wide + 5, f.w), y = LabelSpot.besideTop(under, high, f.h);
        f.box(x, y - 1, 0.5, high + 1, (int) (alpha * 0xC8) << 24 | BONE & 0xFFFFFF);
        for (Bit b : lines) {
            new Bit(b.icon, Tidepool.fit(Tidepool.font(), b.words, (int) f.w - 40), b.colour, b.pips).draw(f, x + 5, y);
            y += 13;
        }
    }

    /** The player has found Shift: the hint goes for good. */
    private static void known() {
        try {
            PrimordiaClientConfig.LOOK_MORE_KNOWN.set(true);
        } catch (RuntimeException e) {
            // Config not loaded (a dev run): the hint just stays.
        }
    }
}
