package dev.primordia.neoforge.goods;

import dev.primordia.core.tribe.MusicRules.Instrument;
import dev.primordia.neoforge.tribe.RivalMusic;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

import java.util.List;

/**
 * A tribal instrument other than the Hide Drum: the Reed Flute and the Tusk Horn. Rival tribes are befriended by
 * music ({@link RivalMusic}): bigger tribes call for more kinds of instrument, so a chief collects all three. Played
 * anywhere else it is a tune, and a strong Dance for a wild creature you are impressing, like the drum.
 */
public class InstrumentItem extends Item {
    /** Use cooldown in the open, and while answering a rival chief's calls. */
    public static final int COOLDOWN = 40, CALL_COOLDOWN = 10;
    private final Instrument kind;

    public InstrumentItem(Instrument kind, Properties props) {
        super(props);
        this.kind = kind;
    }

    public Instrument kind() { return kind; }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        int cooldown = COOLDOWN;
        if (player instanceof ServerPlayer sp) {
            if (RivalMusic.played(sp, kind)) cooldown = CALL_COOLDOWN;
            else {
                RivalMusic.phrase(sp.serverLevel(), sp.position(), kind, 1.0f);
                dev.primordia.neoforge.voyage.people.PeopleDeals.played(sp); // a performance at a planet's camp fire
                HideDrumItem.dance(sp);
                rouse(sp, kind);
            }
        }
        player.getCooldowns().addCooldown(this, cooldown);
        return InteractionResultHolder.consume(player.getItemInHand(hand));
    }

    /** How far a tune carries to the player's own people, and how long it lifts them (20 seconds). */
    public static final int ROUSE_RANGE = 12, ROUSE_TICKS = 400;

    /**
     * A tune for your own people, so the instruments keep their use after the rivals are won (playtest 0.25.8:
     * "instruments are useless after the tribe stage"): tribe kin, citizens and pack creatures in earshot are lifted
     * for a short while. The drum's beat quickens them, the flute's air mends them, the horn's call hardens them
     * for a fight. Returns how many heard it.
     */
    public static int rouse(ServerPlayer p, Instrument kind) {
        var tribe = dev.primordia.neoforge.tribe.TribeRoles.commandedBy(p);
        var effect = switch (kind) {
            case DRUM -> net.minecraft.world.effect.MobEffects.MOVEMENT_SPEED;
            case FLUTE -> net.minecraft.world.effect.MobEffects.REGENERATION;
            case HORN -> net.minecraft.world.effect.MobEffects.DAMAGE_BOOST;
        };
        int heard = 0;
        for (var c : p.serverLevel().getEntitiesOfClass(dev.primordia.neoforge.entity.CreatureEntity.class,
                p.getBoundingBox().inflate(ROUSE_RANGE), c -> c.isAlive() && !c.isDowned()
                        && ((c.isTame() && c.isOwnedBy(p)) || tribe.map(t -> t.has(c.getUUID())).orElse(false)))) {
            var now = c.getEffect(effect);
            // Refreshed only when nearly spent, so a held note doesn't keep resetting the flute's mending.
            if (now == null || now.getDuration() < 60) c.addEffect(new net.minecraft.world.effect.MobEffectInstance(effect, ROUSE_TICKS, 0, true, true));
            heard++;
        }
        if (heard > 0) {
            p.serverLevel().sendParticles(net.minecraft.core.particles.ParticleTypes.NOTE, p.getX(), p.getY() + 2.2, p.getZ(), 6, 1.5, 0.4, 1.5, 1);
            p.displayClientMessage(Notify.text(switch (kind) {
                case DRUM -> "goods.instrument_item.rouse_drum";
                case FLUTE -> "goods.instrument_item.rouse_flute";
                case HORN -> "goods.instrument_item.rouse_horn";
            }, heard), true);
        }
        return heard;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
        lines.add(Notify.text("goods.instrument_item.play_at_rival_totem").withStyle(ChatFormatting.GRAY));
        lines.add(Notify.text("goods.instrument_item.bigger_tribes_want_more").withStyle(ChatFormatting.GRAY));
        lines.add(Notify.text(kind == Instrument.FLUTE ? "goods.instrument_item.rouse_tip_flute" : kind == Instrument.HORN
                ? "goods.instrument_item.rouse_tip_horn" : "goods.instrument_item.rouse_tip_drum").withStyle(ChatFormatting.GRAY));
    }
}
