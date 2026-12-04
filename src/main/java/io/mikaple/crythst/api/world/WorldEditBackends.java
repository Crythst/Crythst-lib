package io.mikaple.crythst.api.world;

import io.mikaple.crythst.Crythst;

import java.util.ArrayList;
import java.util.List;
import java.util.ServiceConfigurationError;
import java.util.ServiceLoader;

/**
 * Registry and service-loader bridge for {@link WorldEditBackend}s.
 *
 * <p>Resolution order is: manually installed providers, then providers found
 * through {@link ServiceLoader}, then the built-in vanilla fallback. Only
 * available backends participate; the highest provider priority wins, with
 * installation order breaking ties. The active backend is recomputed on demand
 * so an add-on can flip {@link WorldEditBackend#available()} after its native
 * library loads.</p>
 *
 * <p>Crythst itself calls {@link #discover()} and {@link #active()} from the
 * world module initializer and logs the result. Add-ons that cannot use a
 * service file can call {@link #install(WorldEditBackendProvider)} or
 * {@link #installBackend(WorldEditBackend)} from their initializer.</p>
 */
public final class WorldEditBackends {
    private static final List<WorldEditBackendProvider> PROVIDERS = new ArrayList<>();
    private static final WorldEditBackend FALLBACK = new VanillaWorldEditBackend();
    private static boolean discovered;

    private WorldEditBackends() {
    }

    /** Registers a provider. Safe to call more than once; duplicates are kept but harmless. */
    public static synchronized void install(WorldEditBackendProvider provider) {
        if (provider == null) {
            throw new NullPointerException("provider");
        }
        PROVIDERS.add(provider);
        Crythst.LOGGER.info("Installed world edit backend provider {}", provider.id());
    }

    /**
     * Convenience adapter for an add-on that already has a concrete backend.
     * This is the trivial path when a native module exposes a factory class
     * instead of a service provider.
     */
    public static void installBackend(WorldEditBackend backend) {
        if (backend == null) {
            throw new NullPointerException("backend");
        }
        install(new WorldEditBackendProvider() {
            @Override
            public WorldEditBackend createBackend() {
                return backend;
            }

            @Override
            public String id() {
                return backend.id();
            }
        });
    }

    /**
     * Loads providers from
     * {@code META-INF/services/io.mikaple.crythst.api.world.WorldEditBackendProvider}
     * once. Manual installs made before or after this call are kept.
     */
    public static synchronized void discover() {
        if (discovered) {
            return;
        }
        discovered = true;
        final ClassLoader loader = Thread.currentThread().getContextClassLoader() != null
                ? Thread.currentThread().getContextClassLoader()
                : WorldEditBackendProvider.class.getClassLoader();
        final ServiceLoader<WorldEditBackendProvider> services =
                ServiceLoader.load(WorldEditBackendProvider.class, loader);
        try {
            for (WorldEditBackendProvider provider : services) {
                PROVIDERS.add(provider);
                Crythst.LOGGER.info("Discovered world edit backend provider {}", provider.id());
            }
        } catch (ServiceConfigurationError error) {
            Crythst.LOGGER.warn("Could not load a world edit backend provider", error);
        }
    }

    /** All installed providers, in installation/discovery order. */
    public static synchronized List<WorldEditBackendProvider> providers() {
        discover();
        return List.copyOf(PROVIDERS);
    }

    /**
     * Best currently available backend, or the vanilla fallback. Never null.
     */
    public static synchronized WorldEditBackend active() {
        discover();
        WorldEditBackendProvider bestProvider = null;
        WorldEditBackend bestBackend = null;
        for (WorldEditBackendProvider provider : PROVIDERS) {
            final WorldEditBackend candidate;
            try {
                candidate = provider.createBackend();
            } catch (Throwable error) {
                Crythst.LOGGER.warn("World edit backend provider {} failed to create a backend",
                        provider.id(), error);
                continue;
            }
            if (candidate == null) {
                continue;
            }
            final boolean available;
            try {
                available = candidate.available();
            } catch (Throwable error) {
                Crythst.LOGGER.warn("World edit backend {} failed its availability check",
                        candidate.id(), error);
                continue;
            }
            if (!available) {
                continue;
            }
            if (bestBackend == null
                    || provider.priority() > bestProvider.priority()) {
                bestProvider = provider;
                bestBackend = candidate;
            }
        }
        return bestBackend == null ? FALLBACK : bestBackend;
    }

    /** The built-in fallback, independent of provider discovery. */
    public static WorldEditBackend fallback() {
        return FALLBACK;
    }

    public static boolean isFallback(WorldEditBackend backend) {
        return backend == FALLBACK;
    }

    /** Diagnostic line for logs and commands. */
    public static String describe() {
        final WorldEditBackend active = active();
        return "backend=" + active.id()
                + " (" + active.description() + ")"
                + " fallback=" + isFallback(active)
                + " providers=" + providers().size();
    }

    /**
     * Clears manual and discovered providers so tests start from the fallback.
     * Production code must not call this.
     */
    public static synchronized void resetForTests() {
        PROVIDERS.clear();
        discovered = false;
    }
}
