package dev.primordia.neoforge.client;

import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.primordia.core.sim.Roles;
import dev.primordia.core.tribe.RoleSkills;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.network.TownPeoplePayload;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.resources.ResourceLocation;
import org.joml.Matrix4f;

/**
 * The befriended creatures of your town wear their names, with a heart and their job's medal (town people design, Dec
 * 2026, picture 5), so you can tell them from the families. {@link CreatureRenderer} draws the plate and the name.
 */
final class FriendTags {
    private FriendTags() {}

    static final int HEART = 9, MEDAL = 15;
    /** The game's own health heart: red, where the mod's social heart is green. */
    static final ResourceLocation HEART_SPRITE = ResourceLocation.withDefaultNamespace("hud/heart/full");

    /** This creature's job, "" for none, or null if it wears no tag. */
    static String job(CreatureEntity e) {
        for (TownPeoplePayload.Tag t : ClientState.townPeople.tags())
            if (t.entityId() == e.getId()) return t.job().equals(Roles.IDLE) || !RoleSkills.JOBS.contains(t.job()) ? "" : t.job();
        return null;
    }

    /** The heart at {@code left} and the medal on the plate's right end, {@code half} from its middle. */
    static void draw(Matrix4f m, MultiBufferSource buffers, String job, float left, int half, int light) {
        icon(m, buffers, HEART_SPRITE, left, -1, HEART, light);
        if (!job.isEmpty()) icon(m, buffers, Tidepool.sprite("nest_medal_" + job), half - MEDAL + 2, -4, MEDAL, light);
    }

    private static void icon(Matrix4f m, MultiBufferSource buffers, ResourceLocation name, float x, float y, int size, int light) {
        TextureAtlasSprite s = Minecraft.getInstance().getGuiSprites().getSprite(name);
        VertexConsumer vc = buffers.getBuffer(RenderType.text(s.atlasLocation()));
        float z = -0.02f; // in front of the plate and level with the name
        vc.addVertex(m, x, y + size, z).setColor(-1).setUv(s.getU0(), s.getV1()).setLight(light);
        vc.addVertex(m, x + size, y + size, z).setColor(-1).setUv(s.getU1(), s.getV1()).setLight(light);
        vc.addVertex(m, x + size, y, z).setColor(-1).setUv(s.getU1(), s.getV0()).setLight(light);
        vc.addVertex(m, x, y, z).setColor(-1).setUv(s.getU0(), s.getV0()).setLight(light);
    }
}
