package dev.primordia.neoforge.client;

import dev.primordia.core.anim.LookFocus;
import dev.primordia.core.companion.StatusBoard;
import dev.primordia.neoforge.client.ui.HudAnim;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.entity.CreatureEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;

import java.util.ArrayList;
import java.util.List;

/**
 * A small card at the top of the screen, under the goal lines, for what the crosshair rests on: a creature's name,
 * whose it is, its health and why it isn't working (its {@link StatusBoard} reason); hold Shift for growth, training and exact health. Mod
 * blocks get their name. It fades in after a short look and lingers a moment after looking away ({@link LookFocus}),
 * so sweeping the view across a herd doesn't flicker.
 *
 * <p>What only the server knows (its tribe and job, its owner's name) is asked for when the card opens and now and
 * then while it stays ({@link dev.primordia.neoforge.network.LookQueryPayload}), so it reaches only the player looking.
 * The card's height settles instead of jumping ({@link dev.primordia.core.anim.Settle}), and the narrator reads it
 * when it opens ({@link dev.primordia.core.text.Narration}).
 */
public final class LookCard {
    private LookCard() {}

    private static final LookFocus focus = new LookFocus();
    /** The block whose card shows (blocks have no id to look up again once the crosshair leaves). */
    private static BlockPos block;
    private static long blockKey = LookFocus.NOTHING;
    private static final dev.primordia.core.anim.Settle height = new dev.primordia.core.anim.Settle();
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

    /** The server's answer for {@code c}, or null if it hasn't come yet. */
    @org.jetbrains.annotations.Nullable
    private static dev.primordia.neoforge.network.LookInfoPayload infoFor(CreatureEntity c) {
        return info != null && info.entityId() == c.getId() ? info : null;
    }

    static void render(GuiGraphics g, Minecraft mc) {
        if (mc.level == null || mc.player == null || mc.screen != null) {
            focus.reset();
            height.reset();
            narrated = LookFocus.NOTHING;
            return;
        }
        long now = net.minecraft.Util.getMillis();
        focus.update(target(mc), now);
        float alpha = focus.alpha(now);
        if (focus.shown() == LookFocus.NOTHING) {
            height.reset();
            narrated = LookFocus.NOTHING;
        }
        if (alpha < 0.05f || ClientState.hud.impressId() >= 0) return; // the Impress banner owns that spot
        List<Component> lines = new ArrayList<>();
        Component title;
        Style style = Style.BLOCK;
        CreatureEntity creature = null;
        List<dev.primordia.core.nest.NestRoles.Rating> good = List.of();
        long shown = focus.shown();
        if (shown == blockKey && block != null) {
            BlockState state = mc.level.getBlockState(block);
            if (state.isAir()) return;
            title = state.getBlock().getName();
            PieceLook.line(mc, block, state).ifPresent(lines::add); // a ship's piece says what Use does there
        } else if (mc.level.getEntity((int) shown) instanceof CreatureEntity c) {
            creature = c;
            title = c.getName();
            ask(c, now);
            var known = infoFor(c);
            style = Style.of(c, mc, known);
            // A named creature shows its species under its name (playtest 0.25.10).
            if (!c.givenName().isEmpty()) lines.add(Component.literal(c.speciesName()).withStyle(st -> st.withColor(Tidepool.SAND & 0xFFFFFF)));
            fightLines(c, known, lines);
            // Until the server answers, a kept creature that isn't yours says nothing rather than guess whose it is.
            // Nothing in a ship's rooms is told to be wild before the server has said it is no shipmate.
            if (known != null || !c.isTame() && !dev.primordia.neoforge.voyage.Interiors.is(mc.level) || c.isOwnedBy(mc.player) || c.belonging() != dev.primordia.core.tribe.Belonging.NONE)
                lines.add(whose(c, mc, known));
            if (known != null && !known.tribe().isEmpty()) lines.add(tribeLine(known));
            else if (known != null && known.rival().isEmpty() && !known.role().isEmpty()) lines.add(doing(roleName(known.role()), known));
            if (known != null && !known.talent().isEmpty()) talentLine(known.talent()).ifPresent(lines::add);
            if (known != null && !known.wants().isEmpty()) lines.add(Component.translatable("primordia.look.rival_wants", known.wants()));
            // What it would be good at, wild ones too: the reason to befriend one creature over another (Nest system design).
            if (known == null || known.rival().isEmpty()) {
                List<String> seasoned = known == null || known.seasoned().isEmpty() ? List.of() : List.of(known.seasoned().split(","));
                good = c.genome().map(b -> dev.primordia.core.nest.NestRoles.shown(dev.primordia.core.nest.NestService.with(dev.primordia.neoforge.client.ui.WorkPips.of(b), seasoned))).orElse(List.of());
                if (!seasoned.isEmpty()) lines.add(Component.translatable("primordia.look.seasoned", String.join(", ", seasoned.stream().map(dev.primordia.neoforge.client.ui.WorkPips::name).toList()))
                        .withStyle(st -> st.withColor(dev.primordia.neoforge.client.ui.WorkPips.ON & 0xFFFFFF)));
                // What it does by itself in your pack: always on your own, and on Shift for one you might befriend.
                if (c.isTame() && c.isOwnedBy(mc.player) && c.order().inPack() || !c.isTame() && PadKeys.details())
                    c.genome().map(b -> dev.primordia.core.companion.FieldSkills.of(dev.primordia.core.nest.NestService.with(dev.primordia.neoforge.client.ui.WorkPips.of(b), seasoned), seasoned))
                            .filter(s -> !s.none()).ifPresent(s -> lines.add(Component.translatable("primordia.look.field",
                                    Component.translatable("primordia.look.field." + s.role())).withStyle(st -> st.withColor(Tidepool.GILT & 0xFFFFFF))));
            }
            StatusBoard.Entry status = c.status();
            if (!status.isNone()) lines.add(statusLine(status));
            if (PadKeys.details()) {
                lines.add(Component.translatable("primordia.look.health", Math.round(c.getHealth()), Math.round(c.getMaxHealth())));
                lines.add(Component.translatable("primordia.look.growth", Math.round(c.growth() * 100)));
                if (c.training() > 0) lines.add(Component.translatable("primordia.look.training", c.training()));
            } else {
                lines.add(Component.translatable(EvadeClient.onController.getAsBoolean() ? "primordia.look.more_pad" : "primordia.look.more").withStyle(s -> s.withColor(Tidepool.FAINT & 0xFFFFFF)));
            }
        } else {
            return;
        }
        if (shown != narrated) { // read it once when it opens
            narrated = shown;
            StringBuilder said = new StringBuilder(title.getString());
            for (Component line : lines) // everything but the "Shift: more" hint
                if (!(line.getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents t && t.getKey().startsWith("primordia.look.more")))
                    said.append(". ").append(line.getString());
            if (!good.isEmpty()) said.append(". ").append(Tidepool.tr("work.good_at")).append(": ").append(dev.primordia.neoforge.client.ui.WorkPips.words(good));
            if (mc.getNarrator().isActive() && narration.shouldSay(said.toString(), now))
                mc.getNarrator().sayNow(Component.literal(said.toString()));
        }
        draw(g, Tidepool.font(), g.guiWidth(), title, creature, lines, good, style, alpha, now);
    }

    /** What the crosshair is on as a {@link LookFocus} key: a creature's id, or a mod block's position. */
    private static long target(Minecraft mc) {
        HitResult hit = mc.hitResult;
        if (hit instanceof EntityHitResult eh && eh.getEntity() instanceof CreatureEntity c && !c.isInvisible()) return c.getId();
        if (hit instanceof BlockHitResult bh && hit.getType() == HitResult.Type.BLOCK) {
            BlockState state = mc.level.getBlockState(bh.getBlockPos());
            if (!BuiltInRegistries.BLOCK.getKey(state.getBlock()).getNamespace().equals(dev.primordia.neoforge.Primordia.MODID))
                return LookFocus.NOTHING;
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

    private static Component whose(CreatureEntity c, Minecraft mc,
                                   @org.jetbrains.annotations.Nullable dev.primordia.neoforge.network.LookInfoPayload known) {
        Component line;
        // A tribe's kin and a rival tribe's members belong to their tribe, not to "someone" or the wild (playtest 0.25.8).
        if (known != null && known.rival().startsWith("city_")) {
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

    /** Its Might and how it fights, the parts behind that on Shift, and for a boss how you and your pack compare. */
    private static void fightLines(CreatureEntity c, @org.jetbrains.annotations.Nullable dev.primordia.neoforge.network.LookInfoPayload known, List<Component> lines) {
        if (known == null || known.might() <= 0 || c.genome().isEmpty()) return;
        var parts = dev.primordia.neoforge.data.PartDataLoader.INSTANCE;
        var body = c.genome().get();
        var word = dev.primordia.core.companion.Might.word(dev.primordia.core.part.StatCalculator.profile(body, parts));
        lines.add(Component.translatable("primordia.look.might", known.might(), Component.translatable("primordia.look.fights." + word.id())).withStyle(st -> st.withColor(Tidepool.GILT & 0xFFFFFF)));
        if (PadKeys.details()) {
            var top = dev.primordia.core.companion.Might.topParts(body, parts, 2).stream().map(JournalScreen::partName).toList();
            if (!top.isEmpty()) lines.add(Component.translatable("primordia.look.might_from", String.join(", ", top)));
        }
        if (!c.isTame() && (c.isGiant() || c.isApex())) lines.add(Component.translatable("primordia.look.tough_hide"));
        String[] odds = known.odds().split("\\|", 2);
        if (odds.length < 2) return;
        int colour = switch (odds[0]) { case "strong" -> Tidepool.GOOD; case "even" -> Tidepool.GILT; default -> Tidepool.BAD_LIGHT; };
        lines.add(Component.translatable("primordia.look.odds", Component.translatable("primordia.look.odds." + odds[0])).withStyle(st -> st.withColor(colour & 0xFFFFFF)));
        if (!odds[1].isEmpty()) lines.add(Component.translatable("primordia.look.at_risk", odds[1]));
    }

    /** "Tribe Ashfall · Gatherer". */
    private static Component tribeLine(dev.primordia.neoforge.network.LookInfoPayload known) {
        Component role = known.role().isEmpty() ? Component.empty() : Component.literal(" · ").append(roleName(known.role()));
        return doing(Component.translatable("primordia.look.tribe", known.tribe()).append(role), known);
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

    /**
     * The card's look by what it shows (playtest 0.25.5: one scroll banner for everything read as plain and cramped):
     * your own creature in DNA teal, another player's in sand, a tribe's on laced hide, a wild one in green, and an
     * alpha, apex or giant in ember orange as a warning. A mod block gets the plain plate.
     */
    enum Style {
        YOURS("", Tidepool.DNA, "dna"), OWNED("", Tidepool.SAND, "sand"), TRIBE("camp", Tidepool.SAND, "sand"),
        WILD("", Tidepool.GOOD, "dna"), MIGHTY("", Tidepool.ATTACK, "coral"), BLOCK("", Tidepool.MUTED, "sand");

        final String skin, gem;
        final int accent;

        Style(String skin, int accent, String gem) {
            this.skin = skin;
            this.accent = accent;
            this.gem = gem;
        }

        static Style of(CreatureEntity c, Minecraft mc, @org.jetbrains.annotations.Nullable dev.primordia.neoforge.network.LookInfoPayload known) {
            if (known != null && (!known.tribe().isEmpty() || known.rival().startsWith("city_") || known.rival().equals("crew"))) return TRIBE;
            if (known == null && c.belonging() != dev.primordia.core.tribe.Belonging.NONE) return TRIBE;
            if (c.isTame()) return c.isOwnedBy(mc.player) ? YOURS : OWNED;
            return c.rank() == dev.primordia.core.progress.StageGoals.Rank.NORMAL ? WILD : MIGHTY;
        }
    }

    static final int MIN_W = 120, MAX_W = 220;

    private static void draw(GuiGraphics g, Font font, int screenW, Component title, CreatureEntity c, List<Component> lines,
                             List<dev.primordia.core.nest.NestRoles.Rating> good, Style style, float alpha, long now) {
        Component name = Tidepool.title(title.getString());
        int natural = font.width(name) + 30;
        for (Component line : lines) natural = Math.max(natural, font.width(line) + 20);
        if (!good.isEmpty()) natural = Math.max(natural, dev.primordia.neoforge.client.ui.WorkPips.rowWidth(font, good) + 20);
        int w = Math.max(MIN_W, Math.min(MAX_W, natural));
        int h = height.size(19 + (c != null ? 11 : 0) + lines.size() * 10 + (good.isEmpty() ? 0 : 11) + 5, now);
        int x = screenW / 2 - w / 2, y = Hud.cardTop();
        int a = Math.max(4, (int) (alpha * 255)) << 24;
        int accent = a | (style.accent & 0xFFFFFF);
        g.pose().pushPose();
        g.pose().translate(0, 0, 200);
        g.setColor(1f, 1f, 1f, alpha);
        com.mojang.blaze3d.systems.RenderSystem.enableBlend();
        Tidepool.hudPanel(g, style.skin, x, y, w, h);
        g.fill(x + 3, y + 3, x + w - 3, y + 5, accent); // the accent rule along the top
        // Name in the title face with a glow of the accent, flanked by gems.
        String s = Tidepool.fit(font, title.getString(), w - 30);
        int nw = font.width(Tidepool.title(s));
        int nx = screenW / 2 - nw / 2;
        Tidepool.glowTitle(g, font, s, nx, y + 8, a | (Tidepool.GILT & 0xFFFFFF), style.accent);
        Tidepool.gem(g, style.gem, nx - 11, y + 8);
        Tidepool.gem(g, style.gem, nx + nw + 4, y + 8);
        int ly = y + 20;
        if (c != null) {
            Tidepool.gauge(g, x + 8, ly, w - 16, HudAnim.of("look:" + c.getId(), c.getHealth() / Math.max(1f, c.getMaxHealth())), Tidepool.HEALTH, 0);
            ly += 11;
        }
        if (!good.isEmpty()) {
            dev.primordia.neoforge.client.ui.WorkPips.row(g, font, good, screenW / 2 - dev.primordia.neoforge.client.ui.WorkPips.rowWidth(font, good) / 2, ly,
                    a | (Tidepool.TEXT & 0xFFFFFF), dev.primordia.neoforge.client.ui.WorkPips.ON, dev.primordia.neoforge.client.ui.WorkPips.OFF);
            ly += 11;
        }
        boolean first = c != null;
        for (Component line : lines) {
            String text = Tidepool.fit(font, line.getString(), w - 14);
            int colour = line.getStyle().getColor() != null ? line.getStyle().getColor().getValue()
                    : first ? Tidepool.lighten(style.accent) & 0xFFFFFF : Tidepool.TEXT & 0xFFFFFF;
            g.drawString(font, text, screenW / 2 - font.width(text) / 2, ly, a | colour, false);
            ly += 10;
            if (line.getStyle().getColor() == null) first = false;
        }
        g.setColor(1f, 1f, 1f, 1f);
        g.pose().popPose();
    }
}
