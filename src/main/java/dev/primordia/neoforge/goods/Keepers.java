package dev.primordia.neoforge.goods;

import dev.primordia.neoforge.team.Teams;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.entity.player.Player;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;

/** Who keeps a shared block (Feeding Trough, Scent Post): its placer, and their teammates by extension. */
public final class Keepers {
    @Nullable private UUID owner;
    private String name = "";

    public void set(Player p) {
        owner = p.getUUID();
        name = p.getScoreboardName();
    }

    @Nullable public UUID owner() { return owner; }
    public String name() { return name.isEmpty() ? "someone" : name; }

    /** The keeper or one of their teammates (or anyone, while nobody keeps it). */
    public boolean mayUse(Player p) {
        if (owner == null || owner.equals(p.getUUID())) return true;
        MinecraftServer server = p.getServer();
        return server != null && Teams.allied(server, owner, p.getUUID());
    }

    /** {@link #mayUse}, or a creative-mode operator. */
    public boolean mayBreak(Player p) {
        return mayUse(p) || p.isCreative() && p.hasPermissions(2);
    }

    public void save(CompoundTag tag) {
        if (owner != null) tag.putUUID("Owner", owner);
        tag.putString("OwnerName", name);
    }

    public void load(CompoundTag tag) {
        owner = tag.hasUUID("Owner") ? tag.getUUID("Owner") : null;
        name = tag.getString("OwnerName");
    }
}
