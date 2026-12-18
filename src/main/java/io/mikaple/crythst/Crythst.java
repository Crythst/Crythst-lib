package io.mikaple.crythst;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Global constants and the shared logger for Crythst.
 *
 * <p>Crythst is the core library mod: feature mods depend on it for shared
 * configuration, permissions, player events, world regions, world generation
 * and render APIs. Physics, structures, portals and their content commands
 * live in the separate Crythst-quasar project, which depends on Crythst.</p>
 */
public final class Crythst {
    public static final String MOD_ID = "crythst";
    public static final String MOD_NAME = "Crythst";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_NAME);

    private Crythst() {
    }
}
