package io.mikaple.crythst.api.world;

/**
 * Service-loader entry point for optional world-edit backends.
 *
 * <p>An add-on can either:</p>
 * <ol>
 *   <li>put an implementation class in
 *       {@code META-INF/services/io.mikaple.crythst.api.world.WorldEditBackendProvider},
 *       or</li>
 *   <li>call {@link WorldEditBackends#install(WorldEditBackendProvider)} (or
 *       {@link WorldEditBackends#installBackend(WorldEditBackend)}) during its
 *       own initializer.</li>
 * </ol>
 *
 * <p>The provider is instantiated once by {@link WorldEditBackends}. Its
 * {@link #createBackend()} method may return {@code null} when the native
 * library or platform is unavailable; the registry then keeps looking for
 * another provider and finally falls back to vanilla. Higher
 * {@link #priority()} values win when several providers are available.</p>
 *
 * <p>This is intentionally a one-way SPI: Crythst does not reference any
 * concrete add-on class, and add-ons never need a Crythst compile-time
 * implementation dependency.</p>
 */
public interface WorldEditBackendProvider {
    /** Creates the backend, or returns {@code null} when unavailable. */
    WorldEditBackend createBackend();

    /** Selection priority; higher wins. Defaults to {@code 0}. */
    default int priority() {
        return 0;
    }

    /** Provider identifier for diagnostics. */
    default String id() {
        return getClass().getName();
    }
}
