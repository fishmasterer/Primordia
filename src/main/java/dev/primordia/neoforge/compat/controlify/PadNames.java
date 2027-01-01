package dev.primordia.neoforge.compat.controlify;

import dev.isxander.controlify.api.ControlifyApi;
import dev.isxander.controlify.api.bind.ControlifyBindApi;
import dev.isxander.controlify.api.bind.InputBinding;
import dev.isxander.controlify.api.bind.InputBindingSupplier;
import dev.isxander.controlify.bindings.ControlifyBindings;
import dev.isxander.controlify.controller.ControllerEntity;
import dev.primordia.neoforge.client.DeepClient;
import dev.primordia.neoforge.client.HelmClient;
import dev.primordia.neoforge.client.PlayerFormClient;
import dev.primordia.neoforge.client.ShipPowerClient;
import dev.primordia.neoforge.client.WalkClient;
import dev.primordia.neoforge.client.ui.Tidepool;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;

import java.util.List;
import java.util.Optional;
import java.util.Set;

/** What the buttons are called in words, as printed on the kind of controller in use, for hints that name a key. */
final class PadNames {
    private PadNames() {}

    /** Keys the action wheel stands in for when they have no button of their own. */
    private static final Set<KeyMapping> WHEEL = Set.of(PlayerFormClient.JOURNAL, PlayerFormClient.STANCE, PlayerFormClient.STYLE_ABILITY, PlayerFormClient.HEAVY, PlayerFormClient.APEX_MOVE, PlayerFormClient.MOB_POWER,
            PlayerFormClient.TEAM, PlayerFormClient.SHIP_POWER, DeepClient.MAP, HelmClient.CUT, HelmClient.AUTO, ShipPowerClient.SEAT, ShipPowerClient.INSIDE, ShipPowerClient.DOCK);

    /** The button for a key, or empty to leave the key's name: on keyboard and mouse, or for another mod's key without a button. */
    static Optional<String> of(KeyMapping key) {
        ControlifyApi controlify = ControlifyApi.get();
        if (!controlify.currentInputMode().isController()) return Optional.empty();
        ControllerEntity pad = controlify.getCurrentController().orElse(null);
        if (pad == null) return Optional.empty();
        if (WalkClient.on()) {
            Optional<String> walk = walk(key).flatMap(PadNames::of);
            if (walk.isPresent()) return walk;
        }
        Optional<String> button = button(key, pad);
        if (button.isPresent() || !key.getCategory().equals("key.categories.primordia")) return button;
        // The power columns go round, so one button is enough to pick them.
        if (key == ShipPowerClient.RIGHT) return button(ShipPowerClient.LEFT, pad);
        if (WHEEL.contains(key)) return button(PlayerFormClient.ACTIONS, pad).map(b -> Tidepool.tr("pad.wheel", b));
        return Optional.of(Tidepool.tr("pad.none"));
    }

    /** The button something is on, while a controller is in use. */
    static Optional<String> of(InputBindingSupplier s) {
        ControlifyApi controlify = ControlifyApi.get();
        return controlify.currentInputMode().isController() ? controlify.getCurrentController().flatMap(pad -> button(s, pad)) : Optional.empty();
    }

    /** What stands in for a key in Walk mode, where the keys do other things. */
    private static Optional<InputBindingSupplier> walk(KeyMapping key) {
        var o = Minecraft.getInstance().options;
        return Optional.ofNullable(key == PlayerFormClient.STYLE_ABILITY ? PrimordiaControlify.walkTurn : key == o.keySwapOffhand ? PrimordiaControlify.walkFlip
                : key == o.keyDrop ? PrimordiaControlify.walkNext : key == DeepClient.MAP ? PrimordiaControlify.walkMirror
                : key == o.keyPickItem ? PrimordiaControlify.walkPick : null);
    }

    private static Optional<String> button(KeyMapping key, ControllerEntity pad) {
        return bindings(key).stream().flatMap(s -> button(s, pad).stream()).findFirst();
    }

    private static Optional<String> button(InputBindingSupplier s, ControllerEntity pad) {
        InputBinding b = s.onOrNull(pad);
        if (b == null || b.isUnbound()) return Optional.empty();
        return b.boundInput().getRelevantInputs().stream().findFirst().map(i -> name(i.getPath(), pad.info().type().namespace().getPath()));
    }

    /** Controlify moves, jumps and opens the inventory without pressing the keys, so it doesn't list those. */
    private static List<InputBindingSupplier> bindings(KeyMapping key) {
        var o = Minecraft.getInstance().options;
        if (key == o.keyJump) return List.of(ControlifyBindings.JUMP);
        if (key == o.keyUp) return List.of(ControlifyBindings.WALK_FORWARD);
        if (key == o.keyDown) return List.of(ControlifyBindings.WALK_BACKWARD);
        if (key == o.keyLeft) return List.of(ControlifyBindings.WALK_LEFT);
        if (key == o.keyRight) return List.of(ControlifyBindings.WALK_RIGHT);
        if (key == o.keyInventory) return List.of(ControlifyBindings.INVENTORY);
        return ControlifyBindApi.get().getKeyCorrelation(key);
    }

    private static String name(String input, String kind) {
        boolean sony = kind.startsWith("dual") || kind.equals("psp"), nintendo = kind.startsWith("switch");
        return switch (input) {
            case "button/south" -> sony ? "Cross" : nintendo ? "B" : "A";
            case "button/east" -> sony ? "Circle" : nintendo ? "A" : "B";
            case "button/west" -> sony ? "Square" : nintendo ? "Y" : "X";
            case "button/north" -> sony ? "Triangle" : nintendo ? "X" : "Y";
            case "button/left_shoulder" -> sony ? "L1" : nintendo ? "L" : "LB";
            case "button/right_shoulder" -> sony ? "R1" : nintendo ? "R" : "RB";
            case "axis/left_trigger", "button/left_trigger" -> sony ? "L2" : nintendo ? "ZL" : "LT";
            case "axis/right_trigger", "button/right_trigger" -> sony ? "R2" : nintendo ? "ZR" : "RT";
            case "button/left_stick" -> "L3";
            case "button/right_stick" -> "R3";
            case "button/back" -> kind.equals("dualsense") ? "Create" : sony ? "Share" : nintendo ? "Minus" : "View";
            case "button/start" -> sony ? "Options" : nintendo ? "Plus" : "Menu";
            case "button/dpad_up" -> "D-pad \u2191";
            case "button/dpad_down" -> "D-pad \u2193";
            case "button/dpad_left" -> "D-pad \u2190";
            case "button/dpad_right" -> "D-pad \u2192";
            case "axis/left_stick_up" -> "Left stick \u2191";
            case "axis/left_stick_down" -> "Left stick \u2193";
            case "axis/left_stick_left" -> "Left stick \u2190";
            case "axis/left_stick_right" -> "Left stick \u2192";
            default -> input.substring(input.indexOf('/') + 1).replace('_', ' ');
        };
    }
}
