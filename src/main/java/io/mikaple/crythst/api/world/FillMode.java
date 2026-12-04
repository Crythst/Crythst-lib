package io.mikaple.crythst.api.world;

/**
 * Fill shape modes for {@code WorldEditor.fill}.
 *
 * <p>Shell positions are the six faces of the region. Interior positions are
 * everything else.</p>
 */
public enum FillMode {
    /** Write the state at every position. */
    REPLACE(true, true, false, false),
    /** Write the state on the shell and clear the interior to air. */
    HOLLOW(true, true, true, false),
    /** Write the state on the shell and leave the interior untouched. */
    OUTLINE(true, false, false, false),
    /** Write the state only where the target is currently air. */
    KEEP(true, true, false, true);

    private final boolean appliesToShell;
    private final boolean appliesToInterior;
    private final boolean clearsInterior;
    private final boolean onlyAirTargets;

    FillMode(boolean appliesToShell, boolean appliesToInterior,
             boolean clearsInterior, boolean onlyAirTargets) {
        this.appliesToShell = appliesToShell;
        this.appliesToInterior = appliesToInterior;
        this.clearsInterior = clearsInterior;
        this.onlyAirTargets = onlyAirTargets;
    }

    public boolean appliesToShell() {
        return appliesToShell;
    }

    public boolean appliesToInterior() {
        return appliesToInterior;
    }

    public boolean clearsInterior() {
        return clearsInterior;
    }

    public boolean onlyAirTargets() {
        return onlyAirTargets;
    }

    /** Whether this mode writes anything at the given shell/interior position. */
    public boolean appliesTo(boolean shell) {
        return shell ? appliesToShell : appliesToInterior;
    }
}
