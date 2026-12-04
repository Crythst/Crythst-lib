package io.mikaple.crythst.api.playerevent;

import io.mikaple.crythst.util.Validate;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

/**
 * Fired before a server movement packet is applied.
 * Cancellation rejects this movement packet; vanilla will correct the client on
 * the next authoritative position update.
 */
public final class PlayerPreMoveEvent extends AbstractPlayerEvent {
    private final Vec3 from;
    private final Vec3 to;
    private final float yRot;
    private final float xRot;

    public PlayerPreMoveEvent(ServerPlayer player, Vec3 from, Vec3 to, float yRot, float xRot) {
        super(player, true);
        this.from = Validate.notNull(from, "from");
        this.to = Validate.notNull(to, "to");
        this.yRot = yRot;
        this.xRot = xRot;
    }

    public Vec3 from() {
        return from;
    }

    public Vec3 to() {
        return to;
    }

    public float yRot() {
        return yRot;
    }

    public float xRot() {
        return xRot;
    }
}
