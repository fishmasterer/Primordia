package dev.primordia.neoforge.client;

import dev.primordia.core.companion.Abilities;
import dev.primordia.core.dwell.Elements;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.PrimordiaConfig;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.form.Forms;
import dev.primordia.neoforge.stage.Stages;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.AbstractSchoolingFish;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/** The side line (docs/elements.md): what moves in the water around you, felt along your flanks and shown on the {@link CompassHud} strip. */
@EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT)
public final class SideLineClient {
    private SideLineClient() {}

    /** A school's middle, or one big body. */
    record Felt(boolean school, Vec3 at) {}

    private static List<Felt> felt;

    /** What this player feels now, or null without a side line or out of the water. */
    @Nullable
    static List<Felt> felt(Minecraft mc) { return felt; }

    @SubscribeEvent
    static void tick(ClientTickEvent.Post e) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || !mc.player.isUnderWater() || !PrimordiaConfig.get(PrimordiaConfig.ELEMENTS)
                || !Forms.isEvolved(mc.player) || Stages.isSpawnling(mc.player) || !Forms.has(mc.player, Abilities.SIDE_LINE)) {
            felt = null;
            return;
        }
        if (felt != null && mc.player.tickCount % Elements.SIDE_EVERY != 0) return;
        felt = feel(mc.player);
    }

    /** Bodies of one kind near each other are one school. Those too few and too small to feel are left out, and so are your own. */
    static List<Felt> feel(Player me) {
        List<LivingEntity> left = new ArrayList<>(me.level().getEntitiesOfClass(LivingEntity.class, me.getBoundingBox().inflate(Elements.SIDE_RANGE),
                o -> o != me && o.isAlive() && o.isInWater() && o.distanceTo(me) <= Elements.SIDE_RANGE && !(o instanceof Player && o.isInvisible())
                        && !(o instanceof CreatureEntity c && c.isTame() && me.getUUID().equals(c.getOwnerUUID()))));
        List<Felt> out = new ArrayList<>();
        while (!left.isEmpty()) {
            LivingEntity one = left.removeFirst();
            List<LivingEntity> with = new ArrayList<>(List.of(one));
            left.removeIf(o -> kin(one, o) && o.distanceTo(one) <= Elements.SCHOOL_WIDE && with.add(o));
            if (with.size() >= Elements.SCHOOL) out.add(new Felt(true, with.stream().map(Entity::position).reduce(Vec3.ZERO, Vec3::add).scale(1.0 / with.size())));
            else for (LivingEntity b : with) if (Elements.felt(b.getBbWidth(), b.getBbHeight())) out.add(new Felt(false, b.position()));
        }
        return out;
    }

    private static boolean kin(LivingEntity a, LivingEntity b) {
        if (a instanceof CreatureEntity x) return b instanceof CreatureEntity y && x.genomeKey() == y.genomeKey();
        return a instanceof AbstractSchoolingFish && a.getType() == b.getType();
    }
}
