package io.mikaple.crythst.mixin.client;

import io.mikaple.crythst.client.render.portal.PortalRenderManager;
import io.mikaple.crythst.client.render.portal.PortalViewSettle;
import io.mikaple.crythst.integration.minecraft.PlayerGravity;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.world.entity.Entity;
import org.joml.Quaterniond;
import org.joml.Quaternionf;
import org.joml.Vector3d;
import org.joml.Vector3f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Applies {@link PortalViewSettle}: the camera keeps the roll a crossing hands
 * it, then spins upright over {@link PortalViewSettle#DURATION_NANOS}.
 *
 * <p>Yaw and pitch cannot carry roll, so vanilla renders every frame with world
 * up. A crossing between openings with different orientations therefore levels
 * the picture the instant it happens. This left-multiplies the vanilla
 * orientation by a rotation <em>about the view axis</em>:</p>
 *
 * <pre>
 * orientation' = R(forward, roll * weight) * vanillaOrientation
 * </pre>
 *
 * <p>Because the axis is the view direction, the forward vector — and therefore
 * what the player aims at — is unchanged; only the picture rolls. The rotation
 * is composed from {@code Camera#rotation()} rather than from
 * {@code state#orientation} so nested extraction cannot stack it twice.</p>
 *
 * <p>Directional gravity already owns the camera's up vector (see
 * {@code CameraGravityMixin}, which runs on the same injection point), and the
 * portal destination extraction temporarily re-aims the real camera, so both
 * cases are skipped.</p>
 */
@Mixin(Camera.class)
public abstract class PortalViewSettleMixin {
    @Inject(method = "extractRenderState", at = @At("RETURN"))
    private void crythst$settleViewRoll(CameraRenderState state,
                                        DeltaTracker deltaTracker,
                                        CallbackInfo ci) {
        if (PortalRenderManager.isDestinationExtracting()) {
            return;
        }
        final Minecraft minecraft = Minecraft.getInstance();
        final LocalPlayer player = minecraft.player;
        if (player == null) {
            return;
        }
        // With directional gravity the gravity frame defines the camera's up;
        // a portal roll on top of it would fight that frame.
        if (PlayerGravity.hasDirectionalGravity(player)) {
            return;
        }
        final Entity cameraEntity = ((Camera) (Object) this).entity();
        if (cameraEntity != null && cameraEntity != player) {
            return;
        }
        final PortalViewSettle settle = PortalViewSettle.current();
        if (settle == null) {
            return;
        }
        final Quaternionf vanillaOrientation =
                new Quaternionf(((Camera) (Object) this).rotation());
        // The roll is measured against the up vanilla is already rendering with,
        // not world up: a floor-portal exit looks straight up, where world up
        // projects onto the view axis and the angle would be undefined.
        final Vector3f vanillaUp = vanillaOrientation.transform(new Vector3f(0.0f, 1.0f, 0.0f));
        final Quaterniond roll = settle.rotation(System.nanoTime(),
                new Vector3d(vanillaUp.x, vanillaUp.y, vanillaUp.z), new Quaterniond());
        if (roll == null) {
            return;
        }

        final Quaternionf rotation = new Quaternionf(
                (float) roll.x, (float) roll.y, (float) roll.z, (float) roll.w);
        state.orientation.set(rotation.mul(vanillaOrientation));

        // The view direction is untouched, so yRot/xRot and the position stay as
        // vanilla computed them. Only the roll-dependent view matrix and the
        // culling frustum have to be rebuilt.
        final Quaternionf conjugate = state.orientation.conjugate(new Quaternionf());
        state.viewRotationMatrix.rotation(conjugate);
        if (state.cullFrustum != null) {
            final Frustum frustum = new Frustum(state.viewRotationMatrix, state.projectionMatrix);
            frustum.prepare(state.pos.x, state.pos.y, state.pos.z);
            state.cullFrustum.set(frustum);
        }
    }
}
