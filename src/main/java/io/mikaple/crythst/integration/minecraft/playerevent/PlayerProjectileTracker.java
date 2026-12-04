package io.mikaple.crythst.integration.minecraft.playerevent;

import net.minecraft.world.entity.projectile.Projectile;

import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * Ensures one projectile-launch event per projectile even when an owner is
 * assigned more than once (for example by deflection or reload code).
 */
public final class PlayerProjectileTracker {
    private static final Set<Projectile> SEEN =
            Collections.newSetFromMap(Collections.synchronizedMap(new WeakHashMap<>()));

    private PlayerProjectileTracker() {
    }

    /** @return {@code true} the first time a projectile is seen */
    public static boolean markLaunched(Projectile projectile) {
        return SEEN.add(projectile);
    }

    public static void clear() {
        SEEN.clear();
    }
}
