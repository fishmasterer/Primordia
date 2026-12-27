package dev.primordia.neoforge.util;

import dev.primordia.core.text.Wrap;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;

import java.util.List;
import java.util.Optional;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

/**
 * One style for every Primordia item tooltip: a gold headline for what this particular stack is, a short grey summary
 * of what it does, and the rest (every use, costs, fine print) behind Shift, with a faint "Shift for more" line when
 * something is hidden. Long lines are word-wrapped so tooltips stay narrow.
 *
 * <pre>{@code
 * Tooltips.into(lines)
 *         .headline(Component.literal(bp.name()))
 *         .summary(Notify.text("work.building_plans_item.right_click_block_plan"))
 *         .more(Notify.text("work.building_plans_item.builders_use_chests_barrels"))
 *         .done();
 * }</pre>
 *
 * <p>Pattern from tech mods' tooltip helpers (summary first, Shift for detail; written fresh here).
 */
public final class Tooltips {
    /** Characters per tooltip line before wrapping. */
    public static final int WIDTH = 42;
    /** Whether Shift is held. Set by the client; on a server (no tooltips) it is always false. */
    public static BooleanSupplier shiftDown = () -> false;

    /** The controller button that stands in for Shift, while one is in use. Set by the client. */
    public static Supplier<Optional<String>> shiftButton = Optional::empty;

    private final List<Component> lines;
    private final boolean expanded;
    private boolean hidden;

    private Tooltips(List<Component> lines) {
        this.lines = lines;
        this.expanded = shiftDown.getAsBoolean();
    }

    public static Tooltips into(List<Component> lines) {
        return new Tooltips(lines);
    }

    /** What this stack is: its blueprint, its stamp. Gold, always shown. */
    public Tooltips headline(Component text) {
        return add(text, ChatFormatting.GOLD);
    }

    /** What the item does, in a line or two. Grey, always shown. */
    public Tooltips summary(Component text) {
        return add(text, ChatFormatting.GRAY);
    }

    /** Extra uses and fine print. Shown only while Shift is held. */
    public Tooltips more(Component text) {
        if (!expanded) {
            hidden = true;
            return this;
        }
        return add(text, ChatFormatting.DARK_GRAY);
    }

    /** A list entry under a {@link #more} line, indented. Shown only while Shift is held. */
    public Tooltips moreItem(Component text) {
        return more(Component.literal(" ").append(text));
    }

    /** Ends the tooltip: adds the "Shift for more" hint if anything was held back. */
    public void done() {
        if (hidden) lines.add(shiftButton.get().map(b -> Notify.text("tooltip.hold_for_more", b)).orElseGet(() -> Notify.text("tooltip.shift_for_more")).withStyle(ChatFormatting.DARK_GRAY, ChatFormatting.ITALIC));
    }

    private Tooltips add(Component text, ChatFormatting colour) {
        for (String line : Wrap.lines(text.getString(), WIDTH)) lines.add(Component.literal(line).withStyle(colour));
        return this;
    }
}
