package dev.primordia.neoforge.client;

import dev.primordia.core.companion.ActiveAbility;
import dev.primordia.core.look.FaceInput;
import dev.primordia.core.part.CreatureProfile;
import dev.primordia.core.part.StatCalculator;
import dev.primordia.core.progress.Diet;
import dev.primordia.core.progress.BodyGrowth;
import dev.primordia.core.progress.DnaRewards;
import dev.primordia.core.progress.StageGoals;
import dev.primordia.neoforge.client.ui.CreaturePortrait;
import dev.primordia.neoforge.client.ui.Theme;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.data.PartDataLoader;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The status screen (B), drawn as a Tidepool species card: a name banner, your creature idling on a floor disc,
 * stat bars in their fixed colours, ability slots and passive chips, the level badge, and DNA and the stage goal in
 * the footer. Read-only; you evolve at your Nest.
 */
public class StatusScreen extends Screen {
    static final String[] ABILITY_GLYPH = {"ability_lunge", "ability_roar", "ability_dash", "ability_spit"};

    /** The glyph for the ability on key {@code i} of a body: the Spit key shows the body's own shot. */
    static String glyph(int i, java.util.Set<String> abilities) {
        if (i != ActiveAbility.SPIT.key) return ABILITY_GLYPH[i];
        return switch (dev.primordia.core.companion.Shot.of(abilities).orElse(dev.primordia.core.companion.Shot.SPIT)) {
            case SPIT -> "ability_spit";
            case QUILLS -> "ability_quills";
            case ACID -> "ability_acid";
            case BEAM -> "ability_beam";
            case RAIL -> "ability_rail";
            case STUN -> "ability_stun";
            case SPARKS -> "ability_sparks";
        };
    }
    private static final String[] STAT_ICON = {"health", "speed", "attack", "armour", "senses", "jump"};
    private static final int[] STAT_COLOUR = {Tidepool.HEALTH, Tidepool.SPEED, Tidepool.ATTACK, Tidepool.ARMOUR, Tidepool.SENSES, Tidepool.JUMP};

    public StatusScreen() {
        super(Component.translatable("primordia.ui.status.title"));
    }

    /** The status card is a naturalist's specimen sheet. */
    private static final Theme T = Theme.CREATURE;

    @Override
    protected void init() {
        this.font = Tidepool.font();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        Tidepool.scrim(g, width, height);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
        var form = ClientForms.self().orElse(null);
        if (form == null) { onClose(); return; }
        CreatureProfile p = StatCalculator.profile(form.genome, PartDataLoader.INSTANCE);
        Diet diet = Diet.of(form.genome, PartDataLoader.INSTANCE);
        Tidepool.Rect f = Tidepool.frame(width, height, 320, 226);
        int x = f.x(), y = f.y(), w = f.w(), h = f.h();
        List<String> tip = null;
        T.panel(g, f);

        // Name plate across the top edge, lineage under it.
        String name = Tidepool.fit(font, form.genome.name(), 150);
        T.titlePlate(g, font, name, f.cx(), y + 2);
        String sub = Tidepool.tr("status.generation", form.genome.generation()) + "  ·  " + Tidepool.tr("diet." + diet.id());
        int subW = font.width(sub) + 11;
        String dietIcon = dietIcon(diet);
        int sx0 = f.cx() - subW / 2;
        if (dietIcon != null) Tidepool.icon(g, dietIcon, sx0, y + 20);
        g.drawString(font, sub, sx0 + 11, y + 21, T.muted(), false);

        // Portrait on the left, with the level badge under it.
        int px0 = x + 10, py0 = y + 33, pw = 112, ph = 104;
        T.card(g, px0, py0, pw, ph);
        g.drawString(font, Tidepool.tr("status.fig"), px0 + 4, py0 + ph - 11, T.cardMuted(), false);
        double lookYaw = Math.max(-0.6, Math.min(0.6, (mouseX - (px0 + pw / 2.0)) / 150.0));
        double lookPitch = Math.max(-0.3, Math.min(0.3, (mouseY - (py0 + ph / 2.0)) / 200.0));
        CreaturePortrait.draw(g, form.genome, px0 + 4, py0 + 4, px0 + pw - 4, py0 + ph - 4, CreaturePortrait.FRONT, 12, true,
                new FaceInput(lookYaw, lookPitch, form.genome.name().hashCode(), false, false));

        int lv = DnaRewards.level(ClientState.lifetimeDna());
        int next = DnaRewards.nextLevelDna(lv);
        var rung = ClientState.grown().next(ClientState.lifetimeDna()).orElse(null); // past level 5, the stage that brings the next level
        int level = ClientState.shownLevel();
        double frac = ClientState.levelProgress();
        int ly = py0 + ph + 4;
        Tidepool.levelBadge(g, font, px0, ly, level, frac);
        g.drawString(font, next > 0 ? Tidepool.tr("status.level_of", lv, DnaRewards.MAX_LEVEL)
                : rung != null ? Tidepool.tr("status.level_of", level, BodyGrowth.TOP_LEVEL) : Tidepool.tr("status.level_max", level), px0 + 28, ly + 2, T.text(), false);
        T.bar(g, px0 + 28, ly + 13, pw - 28, frac, T.dna());
        if (mouseX >= px0 && mouseX < px0 + pw && mouseY >= ly && mouseY < ly + 24) {
            DnaRewards.Milestone m = DnaRewards.nextMilestone(ClientState.lifetimeDna());
            if (m != null && m.step()) {
                tip = new ArrayList<>(List.of(Tidepool.tr("status.level", lv),
                        Tidepool.tr("status.growth", m.number(), DnaRewards.GROWTH_STEPS),
                        Tidepool.tr("status.level.earned", Tidepool.number(ClientState.lifetimeDna()), Tidepool.number(m.to()))));
                for (String perk : dev.primordia.core.progress.CreatureGoals.stepPerks(m.number())) tip.add("+ " + perk);
            } else if (rung != null) {
                tip = List.of(Tidepool.tr("status.level", level), Tidepool.tr("status.rung." + rung.id, ClientState.grown().have(rung), rung.need, rung.level()),
                        Tidepool.tr("status.rung.room", ClientState.complexityCap(), BodyGrowth.MAX_CAP));
            } else {
                tip = next > 0
                        ? List.of(Tidepool.tr("status.level", lv), Tidepool.tr("status.level.earned", Tidepool.number(ClientState.lifetimeDna()), Tidepool.number(next)),
                        Tidepool.tr("status.level.next", lv + 1))
                        : List.of(Tidepool.tr("status.level", level), Tidepool.tr("status.level.top"));
            }
        }

        // Stats on the right.
        int rx = x + 132, rw = x + w - 10 - rx, ry = y + 34;
        T.heading(g, font, Tidepool.tr("status.body"), rx, ry, rw);
        ry += 13;
        var s = p.stats();
        double speedPct = (s.speed() / 0.22 - 1) * 100;
        // Your body's attack as it lands: part attack past a set of fangs counts at half, up to a cap (CombatRules).
        double attack = 1 + dev.primordia.core.companion.CombatRules.playerBodyAttack(s.attack() - 1);
        double[] fracs = {s.health() / 60, (Math.max(-40, Math.min(60, speedPct)) + 40) / 100,
                attack / (1 + dev.primordia.core.companion.CombatRules.BODY_ATTACK_CAP), s.defence() / 20,
                s.perception() / 32, s.jump() / 1.5};
        String[] shown = {
                String.format(Locale.ROOT, "%.0f", Math.max(8, Math.min(60, s.health()))),
                String.format(Locale.ROOT, "%+.0f%%", Math.max(-40, Math.min(60, speedPct))),
                String.format(Locale.ROOT, "%.1f", attack),
                String.format(Locale.ROOT, "%.0f", s.defence()),
                String.format(Locale.ROOT, "%.0f", s.perception()),
                String.format(Locale.ROOT, "%.2f", s.jump())};
        int barX = rx + 52, barW = rw - 52 - 32;
        for (int i = 0; i < 6; i++) {
            Tidepool.icon(g, STAT_ICON[i], rx, ry);
            g.drawString(font, Tidepool.tr("stat." + STAT_ICON[i]), rx + 12, ry + 1, T.text(), false);
            T.bar(g, barX, ry + 2, barW, fracs[i], STAT_COLOUR[i]);
            Tidepool.right(g, font, shown[i], rx + rw, ry + 1, T.text(), false);
            ry += 12;
        }
        Tidepool.icon(g, "complexity", rx, ry);
        g.drawString(font, Tidepool.tr("stat.complexity"), rx + 12, ry + 1, T.text(), false);
        T.bar(g, barX, ry + 2, barW, p.complexity() / 100.0, 0xFFB8892E);
        Tidepool.right(g, font, p.complexity() + "%", rx + rw, ry + 1, T.text(), false);
        if (mouseX >= rx && mouseX < rx + rw && mouseY >= ry && mouseY < ry + 10) {
            tip = List.of(Tidepool.tr("status.complexity.tip", p.complexity()), Tidepool.tr("status.complexity.tip2"));
        }
        ry += 16;

        // Abilities: slots for actives, chips for passives.
        T.heading(g, font, Tidepool.tr("status.abilities"), rx, ry, rw);
        ry += 13;
        int ax = rx;
        boolean any = false;
        for (int i = 0; i < PlayerFormClient.ABILITY.length; i++) {
            ActiveAbility a = ActiveAbility.slot(i, p.abilities()).orElse(null);
            if (a == null || !a.availableWith(p.abilities())) continue;
            var key = a.effect.equals(ActiveAbility.DASH.effect) ? EvadeClient.EVADE : Moves.keyOf(new String[]{"lunge", "roar", "third", "shot"}[i]);
            any = true;
            plate(g, ax, ry, glyph(i, p.abilities()), key == null ? "" : PadKeys.cap(key));
            if (mouseX >= ax && mouseX < ax + 22 && mouseY >= ry && mouseY < ry + 22) {
                int abilityLv = Math.max(1, p.level(a.requires));
                var hot = i == ShotClient.KEY ? dev.primordia.core.companion.Shot.of(p.abilities()).orElse(null) : null;
                var fires = hot == null ? null : ClientWeapons.shooter().map(made -> made.shooter().rule()).orElse(dev.primordia.core.companion.FireRule.of(hot));
                int cd = (int) Math.round((hot != null ? fires.coolTicks() : a.cooldownTicks) * dev.primordia.core.part.PartTiers.cooldownShare(abilityLv));
                tip = List.of(Tidepool.tr("status.ability.level", a.displayName, abilityLv, dev.primordia.core.part.PartTiers.MAX), a.effect.equals(ActiveAbility.DASH.effect)
                                ? Tidepool.tr("status.ability.stamina", (int) dev.primordia.core.companion.EvadeRules.Step.DASH.cost) : hot != null ? Tidepool.tr("ranged.mode." + fires.mode().id()) + " " + Tidepool.tr("status.ability.overheats", fires.shots(), (cd + 19) / 20) : Tidepool.tr("cooldown", (cd + 19) / 20),
                        key == null ? Tidepool.tr("moves.no_key") : Tidepool.tr("key", key.getTranslatedKeyMessage().getString()));
            }
            ax += 25;
        }
        var style = ClientState.style();
        if (style != StageGoals.Style.NONE) {
            any = true;
            var key = Moves.keyOf(dev.primordia.core.companion.MoveKeys.STYLE);
            plate(g, ax, ry, "ability_style", key == null ? "" : PadKeys.cap(key));
            if (mouseX >= ax && mouseX < ax + 22 && mouseY >= ry && mouseY < ry + 22) {
                tip = List.of(style.ability, style.effect, Tidepool.tr("status.style", style.displayName));
            }
            ax += 25;
        }
        int cx = ax, cy = ry + 5;
        for (String passive : p.abilities()) {
            String kind = passive.endsWith("glide") ? "glide" : passive.endsWith("swim") ? "swim" : passive.endsWith("dig") ? "dig"
                    : passive.equals(dev.primordia.core.companion.Abilities.CLIMB) ? "climb" : passive.equals(dev.primordia.core.companion.Abilities.RAM) ? "ram" : null;
            String[] chip = kind == null ? null : new String[]{Tidepool.tr("passive." + kind), Tidepool.tr("passive." + kind + ".tip")};
            if (chip == null) continue;
            any = true;
            int cw = font.width(chip[0]) + 8;
            if (cx + cw > rx + rw) { cx = rx; cy += 14; }
            T.chip(g, font, cx, cy, chip[0], T.cardText());
            if (mouseX >= cx && mouseX < cx + cw && mouseY >= cy && mouseY < cy + 12) tip = List.of(chip[0], chip[1]);
            cx += cw + 4;
        }
        if (!any) g.drawString(font, Tidepool.tr("status.abilities.none"), rx, ry + 6, T.muted(), false);

        // Footer: DNA, parts, play style and the stage goal.
        int fy = y + h - 34;
        g.fill(x + 12, fy, x + w - 12, fy + 1, T.rule());
        fy += 6;
        Tidepool.icon(g, "dna", x + 12, fy - 1);
        String dna = Tidepool.number(ClientState.dna()) + " DNA";
        g.drawString(font, dna, x + 24, fy, T.dna(), false);
        int after = x + 24 + font.width(dna) + 12;
        Tidepool.icon(g, "parts", after, fy - 1);
        String parts = dev.primordia.core.genome.CoatPatterns.parts(ClientState.unlocked()) + " parts";
        g.drawString(font, parts, after + 12, fy, T.text(), false);
        String styleText = style != StageGoals.Style.NONE ? Tidepool.tr("status.style", style.displayName)
                : Tidepool.tr("status.leaning", StageGoals.style(ClientState.socialActs(), ClientState.predatorActs()).displayName);
        int sw = font.width(styleText);
        var path = dev.primordia.core.lineage.Path.of(style != StageGoals.Style.NONE ? style
                : StageGoals.style(ClientState.socialActs(), ClientState.predatorActs()));
        Tidepool.right(g, font, styleText, x + w - 12, fy, path == dev.primordia.core.lineage.Path.NONE ? T.head() : path.colour, false);
        if (path.hasIcon()) Tidepool.icon(g, path.icon, x + w - 12 - sw - 11, fy - 1);
        if (mouseX >= x + w - 12 - sw && mouseX < x + w - 12 && mouseY >= fy - 2 && mouseY < fy + 10) {
            tip = style != StageGoals.Style.NONE
                    ? List.of(Tidepool.tr("status.style", style.displayName), style.ability + ": " + style.effect)
                    : List.of(Tidepool.tr("status.style.sofar"), Tidepool.tr("status.style.acts", ClientState.socialActs(), ClientState.predatorActs()),
                    Tidepool.tr("status.style.fixed", DnaRewards.STYLE_STEP));
        }
        fy += 11;
        String goal;
        int goalColour;
        if (StageGoals.complete(lv, ClientState.apexDealt())) {
            // Point at the next founding step from the tracker, so "ready" always says what to do.
            var steps = ClientState.hud.goals();
            goal = steps.isEmpty() ? Tidepool.tr("status.goal.done") : Tidepool.tr("status.goal.next", steps.get(0).text());
            goalColour = 0xFF4FA25E;
            if (!steps.isEmpty() && mouseX >= x + 12 && mouseX < x + w - 12 && mouseY >= fy - 2 && mouseY < fy + 10) {
                List<String> lines = new ArrayList<>();
                lines.add(Tidepool.tr("status.goal.done"));
                for (var st : steps) lines.add(st.need() > 0 ? st.text() + " " + st.have() + "/" + st.need() : st.text());
                tip = lines;
            }
            // While a crown is still to be won, that comes first: it ends with the Totem.
            var crown = ClientJournal.crown();
            if (crown.atStake()) goal = Tidepool.tr("status.goal.crown", crown.done(), crown.rows().size());
        } else {
            goal = Tidepool.tr("status.goal", DnaRewards.MAX_LEVEL + (lv >= DnaRewards.MAX_LEVEL ? " ✔" : ""),
                    ClientState.apexDealt() ? " ✔" : "");
            goalColour = T.muted();
        }
        g.drawString(font, Tidepool.fit(font, goal, w - 24), x + 12, fy, goalColour, false);

        if (tip != null) T.tooltip(g, font, new ArrayList<>(tip), mouseX, mouseY, width, height);
    }

    /** An ability on the specimen sheet: a card tile with the glyph and its key in the corner. */
    private void plate(GuiGraphics g, int x, int y, String glyph, String key) {
        T.card(g, x, y, 22, 22);
        Tidepool.glyph(g, glyph, x + 3, y + 3);
        Tidepool.right(g, font, key.length() > 2 ? key.substring(0, 1) : key, x + 21, y + 14, T.head(), false);
    }

    static String dietIcon(Diet diet) {
        return switch (diet) {
            case HERBIVORE -> "diet_plant";
            case CARNIVORE -> "diet_meat";
            case OMNIVORE -> "diet_omni";
            case NONE -> null;
        };
    }

    private static String cap(String s) {
        return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1).toLowerCase(Locale.ROOT);
    }
}
