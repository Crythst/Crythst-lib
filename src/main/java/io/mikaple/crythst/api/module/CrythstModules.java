package io.mikaple.crythst.api.module;

import io.mikaple.crythst.Crythst;

import java.util.Collections;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Startup registry for optional Crythst modules.
 *
 * <p>Production defaults to no optional modules. A Fabric development
 * environment enables every module unless a mod explicitly disabled it before
 * Crythst initialised. Dependent mods opt in from their own initializer:</p>
 *
 * <pre>{@code
 * CrythstModules.enable(CrythstModule.WORLD_RUNTIME);
 * CrythstModules.enable(CrythstModule.PERMISSION);
 * }</pre>
 *
 * <p>The call is safe before or after Crythst's own initializer. Enabling after
 * bootstrap activates the module immediately. Disabling after bootstrap removes
 * it from the active set; installed hooks check {@link #isEnabled} at runtime,
 * but commands already registered for this server stay visible until restart.</p>
 */
public final class CrythstModules {
    private static final EnumSet<CrythstModule> REQUESTED = EnumSet.noneOf(CrythstModule.class);
    private static final EnumSet<CrythstModule> ENABLED = EnumSet.noneOf(CrythstModule.class);
    private static final EnumSet<CrythstModule> EXPLICITLY_DISABLED =
            EnumSet.noneOf(CrythstModule.class);
    private static final Map<CrythstModule, Runnable> ACTIVATIONS =
            new EnumMap<>(CrythstModule.class);

    private static boolean initialized;
    private static boolean developmentEnvironment;

    private CrythstModules() {
    }

    /**
     * Registers a module's activation hook. Called by Crythst's Fabric
     * initializer; dependent mods normally only call {@link #enable}.
     */
    public static synchronized void install(CrythstModule module, Runnable activation) {
        Objects.requireNonNull(module, "module");
        Objects.requireNonNull(activation, "activation");
        if (ACTIVATIONS.putIfAbsent(module, activation) != null) {
            throw new IllegalStateException("Module activation already installed: " + module.id());
        }
        if (initialized && REQUESTED.contains(module)) {
            activate(module);
        }
    }

    /** Requests a module to be enabled. Idempotent. */
    public static synchronized void enable(CrythstModule module) {
        Objects.requireNonNull(module, "module");
        EXPLICITLY_DISABLED.remove(module);
        REQUESTED.add(module);
        if (initialized) {
            activate(module);
        }
    }

    /** Convenience overload accepting the stable module id. */
    public static void enable(String moduleId) {
        enable(CrythstModule.byId(moduleId));
    }

    /**
     * Prevents a module from defaulting on in development. If the module is
     * already active, this only logs a warning; it does not unregister hooks.
     */
    public static synchronized void disable(CrythstModule module) {
        Objects.requireNonNull(module, "module");
        EXPLICITLY_DISABLED.add(module);
        REQUESTED.remove(module);
        if (ENABLED.remove(module)) {
            Crythst.LOGGER.info("Crythst module disabled at runtime: {}", module.id());
        }
    }

    /** Convenience overload accepting the stable module id. */
    public static void disable(String moduleId) {
        disable(CrythstModule.byId(moduleId));
    }

    /**
     * Selects exactly this module set, disabling every other optional module.
     * This is especially useful in development, where all modules default on:
     *
     * <pre>{@code
     * CrythstModules.only(CrythstModule.WORLD_RUNTIME, CrythstModule.PERMISSION);
     * }</pre>
     */
    public static synchronized void only(CrythstModule... modules) {
        final EnumSet<CrythstModule> selected = EnumSet.noneOf(CrythstModule.class);
        if (modules != null) {
            for (CrythstModule module : modules) {
                if (module != null) {
                    selected.add(module);
                }
            }
        }
        for (CrythstModule module : CrythstModule.values()) {
            if (selected.contains(module)) {
                enable(module);
            } else {
                disable(module);
            }
        }
    }

    /** Whether a module has activated successfully. */
    public static synchronized boolean isEnabled(CrythstModule module) {
        return ENABLED.contains(module);
    }

    /** Whether a module was requested but has not activated yet. */
    public static synchronized boolean isRequested(CrythstModule module) {
        return REQUESTED.contains(module);
    }

    /** Immutable snapshot of active modules. */
    public static synchronized Set<CrythstModule> enabled() {
        return Collections.unmodifiableSet(EnumSet.copyOf(ENABLED));
    }

    /** Whether this process was classified as a development environment. */
    public static synchronized boolean developmentEnvironment() {
        return developmentEnvironment;
    }

    /** Diagnostic one-line summary. */
    public static synchronized String describe() {
        return "development=" + developmentEnvironment
                + " enabled=" + ENABLED
                + " requested=" + REQUESTED;
    }

    /**
     * Applies startup defaults and activates requested modules. Called once by
     * Crythst's Fabric initializer.
     *
     * @param development when true, every module defaults to enabled unless a
     *                    mod explicitly disabled it before this call
     */
    public static synchronized void initializeDefaults(boolean development) {
        if (initialized) {
            return;
        }
        initialized = true;
        developmentEnvironment = development;
        if (development) {
            for (CrythstModule module : CrythstModule.values()) {
                if (!EXPLICITLY_DISABLED.contains(module)) {
                    REQUESTED.add(module);
                }
            }
        }
        for (CrythstModule module : CrythstModule.values()) {
            if (REQUESTED.contains(module)) {
                activate(module);
            }
        }
        Crythst.LOGGER.info("Crythst optional modules: {}", describe());
    }

    private static void activate(CrythstModule module) {
        if (ENABLED.contains(module)) {
            return;
        }
        final Runnable activation = ACTIVATIONS.get(module);
        if (activation == null) {
            // A dependent mod may request a module before Crythst installs its
            // activation hook; install() will retry.
            return;
        }
        try {
            activation.run();
            ENABLED.add(module);
            Crythst.LOGGER.info("Crythst module enabled: {}", module.id());
        } catch (Throwable failure) {
            Crythst.LOGGER.error("Could not enable Crythst module {}", module.id(), failure);
            REQUESTED.remove(module);
        }
    }

    /** Clears registry state. Tests only. */
    public static synchronized void resetForTests() {
        REQUESTED.clear();
        ENABLED.clear();
        EXPLICITLY_DISABLED.clear();
        ACTIVATIONS.clear();
        initialized = false;
        developmentEnvironment = false;
    }
}
