package dev.primordia.neoforge.client;

import com.mojang.authlib.GameProfile;
import dev.primordia.neoforge.voyage.Interiors;
import dev.primordia.neoforge.voyage.VoyagePayloads;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ai.attributes.Attributes;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * The crew as those in a ship's rooms see them. Whoever flies the ship sits in its seat in the world outside, so a likeness
 * of them stands at the helm in here, on this client only. It can't be touched, hit or walked into.
 */
public final class RideCrew {
    private RideCrew() {}

    /** Ids no entity of the server's has. */
    private static final int FIRST = -73_000;
    private static final List<Likeness> shown = new ArrayList<>();

    public static void seen(VoyagePayloads.Crew msg) {
        ClientLevel level = Minecraft.getInstance().level;
        clear();
        if (level == null || !Interiors.is(level)) return;
        for (VoyagePayloads.Mate m : msg.mates()) {
            Likeness l = new Likeness(level, m, FIRST - shown.size());
            shown.add(l);
            ClientForms.set(l.getId(), m.body(), false, "");
            level.addEntity(l);
        }
    }

    static void clear() {
        for (Likeness l : shown) {
            ClientForms.set(l.getId(), Optional.empty(), false, "");
            if (l.level() instanceof ClientLevel in) in.removeEntity(l.getId(), Entity.RemovalReason.DISCARDED);
        }
        shown.clear();
    }

    private static final class Likeness extends RemotePlayer {
        private final UUID of;

        Likeness(ClientLevel level, VoyagePayloads.Mate m, int id) {
            super(level, new GameProfile(m.id(), m.name()));
            of = m.id();
            // The player themselves may walk in at any moment.
            setUUID(UUID.nameUUIDFromBytes(("ship crew " + of).getBytes(java.nio.charset.StandardCharsets.UTF_8)));
            setId(id);
            var scale = getAttribute(Attributes.SCALE);
            if (scale != null) scale.setBaseValue(m.scale());
            refreshDimensions();
            moveTo(m.x(), m.y(), m.z(), m.yaw(), 0);
            setOldPosAndRot();
            yBodyRot = yBodyRotO = yHeadRot = yHeadRotO = m.yaw();
            noPhysics = true;
            setOnGround(true);
        }

        @Nullable
        @Override
        protected PlayerInfo getPlayerInfo() {
            var net = Minecraft.getInstance().getConnection();
            return net == null ? null : net.getPlayerInfo(of);
        }

        /** They keep their place; only their looks move ({@link ClientForms#tick}). */
        @Override
        public void tick() {
            setOldPosAndRot();
        }

        @Override
        public boolean isPickable() {
            return false;
        }

        @Override
        public boolean isPushable() {
            return false;
        }

        @Override
        public boolean canBeCollidedWith() {
            return false;
        }
    }
}
