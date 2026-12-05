package io.mikaple.crythst.api.module;

/**
 * Optional Crythst feature modules.
 *
 * <p>New modules are disabled by default in production and enabled
 * automatically in a Fabric development environment. A dependent mod can opt
 * in from its own initializer before or after Crythst's initializer:</p>
 *
 * <pre>{@code
 * CrythstModules.enable(CrythstModule.WORLD_RUNTIME);
 * CrythstModules.enable(CrythstModule.PERMISSION);
 * }</pre>
 *
 * <p>Disabling after a module has activated does not tear down already
 * registered event hooks or saved data. Use this API to choose the module set
 * during startup, not as a runtime kill switch.</p>
 */
public enum CrythstModule {
    /** Persistent world regions, region ticking and block operations. */
    WORLD_RUNTIME("world_runtime"),
    /** Sponge / MCEdit / Litematica / Axiom / vanilla blueprint readers. */
    BLUEPRINT("blueprint"),
    /** Simplified users, groups and permission nodes. */
    PERMISSION("permission"),
    /** Typed player behaviour event bus and its server hooks. */
    PLAYER_EVENTS("player_events"),
    /** Custom chunk generator codec and simplified terrain generators. */
    WORLDGEN("worldgen");

    private final String id;

    CrythstModule(String id) {
        this.id = id;
    }

    /** Stable identifier used in logs and system properties. */
    public String id() {
        return id;
    }

    /** Parses a stable identifier, case-insensitively. */
    public static CrythstModule byId(String id) {
        if (id == null) {
            throw new IllegalArgumentException("module id must not be null");
        }
        final String normalized = id.trim().toLowerCase(java.util.Locale.ROOT);
        for (CrythstModule module : values()) {
            if (module.id.equals(normalized)) {
                return module;
            }
        }
        throw new IllegalArgumentException("Unknown Crythst module: " + id);
    }
}
