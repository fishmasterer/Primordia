package dev.primordia.neoforge.vanilla;

import dev.primordia.core.claim.ClaimAction;
import dev.primordia.core.vanilla.WayLines;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.claim.Claims;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.entity.SignText;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Way Signs (vanilla bridges audit, idea 5, after Supplementaries' Way Sign): a compass used on a sign writes on the
 * side you face how far, and which way, your Nest, Totem and Town Hall lie, then the nearest rival camps and cities you
 * have met. Rules in {@link WayLines}. Only places already met, the same as map markers; never an apex lair, a fossil
 * or anything unmet; and nobody travels by it. The compass is not used up, and using it again brings the sign up to date.
 */
public final class WaySigns {
    private WaySigns() {}

    public static void register() {
        NeoForge.EVENT_BUS.addListener(WaySigns::onSign);
    }

    private static void onSign(PlayerInteractEvent.RightClickBlock e) {
        if (!e.getItemStack().is(Items.COMPASS) || !(e.getLevel().getBlockEntity(e.getPos()) instanceof SignBlockEntity sign)) return;
        if (sign.isWaxed()) return;
        e.setCanceled(true);
        e.setCancellationResult(InteractionResult.sidedSuccess(e.getLevel().isClientSide));
        if (!(e.getEntity() instanceof ServerPlayer p)) return;
        if (!Claims.may(p, p.level().dimension(), e.getPos(), ClaimAction.BREAK)) return;
        List<WayLines.Place> picked = WayLines.pick(places(p), e.getPos().getX(), e.getPos().getZ());
        if (picked.isEmpty()) {
            Notify.bar(p, Notify.Tone.NOTE, "vanilla.way_signs.nowhere");
            return;
        }
        write(sign, sign.isFacingFrontText(p), picked, e.getPos());
        p.level().playSound(null, e.getPos(), SoundEvents.UI_CARTOGRAPHY_TABLE_TAKE_RESULT, SoundSource.BLOCKS, 1f, 1f);
    }

    /** Writes the picked places on one side of the sign, a line each, and clears the lines left over. */
    public static void write(SignBlockEntity sign, boolean front, List<WayLines.Place> picked, BlockPos at) {
        sign.updateText(text -> {
            SignText t = text;
            for (int i = 0; i < WayLines.LINES; i++) {
                if (i >= picked.size()) {
                    t = t.setMessage(i, Component.empty());
                    continue;
                }
                WayLines.Place pl = picked.get(i);
                String tail = WayLines.tail(pl, at.getX(), at.getZ());
                // Your Nest and Totem are named in each reader's own language; other places by their own names.
                Component name = pl.name().startsWith("#") ? Component.translatable("primordia.msg.vanilla.way_signs." + pl.name().substring(1))
                        : Component.literal(WayLines.name(pl, at.getX(), at.getZ()));
                t = t.setMessage(i, name.copy().append(tail));
            }
            return t;
        }, front);
    }

    /** Your own places and the ones you have met, in the dimension you stand in. */
    public static List<WayLines.Place> places(ServerPlayer p) {
        String dim = p.level().dimension().location().toString();
        List<WayLines.Place> out = new ArrayList<>();
        List<GlobalPos> home = p.getData(Primordia.HOME);
        if (!home.isEmpty() && home.get(0).dimension().equals(p.level().dimension()))
            out.add(new WayLines.Place("#nest", home.get(0).pos().getX(), home.get(0).pos().getZ(), true));
        dev.primordia.neoforge.tribe.Tribes.teamTribe(p).ifPresent(t -> {
            if (t.totem().dim().equals(dim)) out.add(new WayLines.Place("#totem", t.totem().x(), t.totem().z(), true));
            for (var r : dev.primordia.neoforge.tribe.Rivals.of(p.server, t.id()))
                if (r.camp() != null && r.camp().dim().equals(dim)) out.add(new WayLines.Place(r.name(), r.camp().x(), r.camp().z(), false));
        });
        dev.primordia.neoforge.civ.rival.RivalCities.townOf(p.server, p.getUUID()).ifPresent(town -> {
            if (town.hall().dim().equals(dim)) out.add(new WayLines.Place(town.name(), town.hall().x(), town.hall().z(), true));
            var data = dev.primordia.neoforge.civ.rival.RivalCityData.get(p.server);
            for (UUID id : data.atlas(town.id()))
                data.get(id).filter(c -> c.met() && c.dim().equals(dim)).ifPresent(c -> out.add(new WayLines.Place(c.name(), c.x(), c.z(), false)));
        });
        return out;
    }
}
