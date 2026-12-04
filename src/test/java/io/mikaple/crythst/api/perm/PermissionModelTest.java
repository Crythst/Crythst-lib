package io.mikaple.crythst.api.perm;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PermissionModelTest {
    private static final PermissionContext EMPTY = PermissionContext.empty();

    @Test
    void wildcardAllowAndSpecificDenyInSameGroup() {
        final GroupData builders = new GroupData("builder", List.of(), List.of(
                new PermissionEntry("crythst.world.*", true),
                new PermissionEntry("crythst.world.region.create", false)));
        final UUID id = UUID.randomUUID();
        final PermissionModel model = PermissionModel.builder()
                .group(builders)
                .user(new UserData(id, "Alice", List.of(), List.of("builder")))
                .build();
        final Subject alice = Subject.user(id, "Alice");

        assertTrue(model.has(alice, "crythst.world.fill", EMPTY));
        assertFalse(model.has(alice, "crythst.world.region.create", EMPTY),
                "the more specific deny must beat the wildcard allow");

        final PermissionExplanation explanation =
                model.explain(alice, "crythst.world.region.create", EMPTY);
        assertFalse(explanation.allowed());
        assertNotNull(explanation.winner());
        assertEquals("crythst.world.region.create", explanation.winner().entry().node());
        assertEquals("group:builder", explanation.winner().source());
        assertEquals(1, explanation.winner().depth());
        assertTrue(explanation.describe().contains("pattern=crythst.world.region.create"));
        assertEquals(2, explanation.considered().size(),
                "both matching entries should be visible to diagnostics");
    }

    @Test
    void directEntriesOverrideInheritedEntries() {
        final UUID id = UUID.randomUUID();
        final GroupData moderators = new GroupData("moderator", List.of(), List.of(
                new PermissionEntry("crythst.world.fill", false)));
        final PermissionModel model = PermissionModel.builder()
                .group(moderators)
                .user(new UserData(id, "Alice",
                        List.of(new PermissionEntry("crythst.world.fill", true)),
                        List.of("moderator")))
                .build();
        final Subject alice = Subject.user(id, "Alice");

        assertTrue(model.has(alice, "crythst.world.fill", EMPTY),
                "a direct allow must override the inherited deny");
        final PermissionExplanation explanation = model.explain(alice, "crythst.world.fill", EMPTY);
        assertTrue(explanation.allowed());
        assertEquals(0, explanation.winner().depth());
        assertEquals("user:" + id, explanation.winner().source());
    }

    @Test
    void directDenyBeatsInheritedWildcardAllow() {
        final UUID id = UUID.randomUUID();
        final GroupData builders = new GroupData("builder", List.of(), List.of(
                new PermissionEntry("crythst.world.*", true)));
        final PermissionModel model = PermissionModel.builder()
                .group(builders)
                .user(new UserData(id, "Alice",
                        List.of(new PermissionEntry("crythst.world.region.create", false)),
                        List.of("builder")))
                .build();

        assertFalse(model.has(Subject.user(id, "Alice"), "crythst.world.region.create", EMPTY));
        assertTrue(model.has(Subject.user(id, "Alice"), "crythst.world.fill", EMPTY));
    }

    @Test
    void specificDenyBeatsWildcardAllowFromASiblingGroupAtTheSameDepth() {
        final UUID id = UUID.randomUUID();
        final PermissionModel model = PermissionModel.builder()
                .group(new GroupData("alpha", List.of(), List.of(
                        new PermissionEntry("crythst.world.*", true))))
                .group(new GroupData("zeta", List.of(), List.of(
                        new PermissionEntry("crythst.world.region.create", false))))
                .user(new UserData(id, "Alice", List.of(), List.of("alpha", "zeta")))
                .build();

        assertTrue(model.has(Subject.user(id, "Alice"), "crythst.world.fill", EMPTY));
        assertFalse(model.has(Subject.user(id, "Alice"), "crythst.world.region.create", EMPTY),
                "depth is equal, so the more specific exact deny wins over the wildcard allow");
    }

    @Test
    void denyWinsAtEqualSpecificityInsideOneSource() {
        final UUID id = UUID.randomUUID();
        final PermissionModel model = PermissionModel.builder()
                .user(new UserData(id, "Alice", List.of(
                        new PermissionEntry("crythst.world.fill", true),
                        new PermissionEntry("crythst.world.fill", false)), List.of()))
                .build();

        assertFalse(model.has(Subject.user(id, "Alice"), "crythst.world.fill", EMPTY));
        final PermissionExplanation explanation =
                model.explain(Subject.user(id, "Alice"), "crythst.world.fill", EMPTY);
        assertFalse(explanation.winner().allow());
    }

    @Test
    void groupCyclesAreSafeAndDeterministic() {
        final GroupData a = new GroupData("a", List.of("b"), List.of(
                new PermissionEntry("crythst.world.*", true)));
        final GroupData b = new GroupData("b", List.of("a"), List.of(
                new PermissionEntry("crythst.world.region.create", false)));
        final UUID id = UUID.randomUUID();
        final PermissionModel model = PermissionModel.builder()
                .group(a)
                .group(b)
                .user(new UserData(id, "Alice", List.of(), List.of("a")))
                .build();
        final Subject alice = Subject.user(id, "Alice");

        final PermissionExplanation first = model.explain(alice, "crythst.world.region.create", EMPTY);
        final PermissionExplanation second = model.explain(alice, "crythst.world.region.create", EMPTY);
        assertTrue(first.allowed(), "the nearer group's wildcard allow wins");
        assertEquals("group:a", first.winner().source());
        assertEquals(first.winner(), second.winner());
        assertEquals(first.considered(), second.considered());
        assertEquals(2, first.considered().size(), "the cycle must not repeat groups");
    }

    @Test
    void nearerDenyWinsWhenTheUserStartsAtTheOtherSideOfTheCycle() {
        final GroupData a = new GroupData("a", List.of("b"), List.of(
                new PermissionEntry("crythst.world.*", true)));
        final GroupData b = new GroupData("b", List.of("a"), List.of(
                new PermissionEntry("crythst.world.region.create", false)));
        final UUID id = UUID.randomUUID();
        final PermissionModel model = PermissionModel.builder()
                .group(a)
                .group(b)
                .user(new UserData(id, "Alice", List.of(), List.of("b")))
                .build();

        assertFalse(model.has(Subject.user(id, "Alice"), "crythst.world.region.create", EMPTY));
        assertTrue(model.has(Subject.user(id, "Alice"), "crythst.world.fill", EMPTY));
    }

    @Test
    void contextFiltersEntriesWithExactAndWildcardValues() {
        final GroupData contexts = new GroupData("ctx", List.of(), List.of(
                new PermissionEntry("crythst.blueprint.read", true,
                        PermissionContext.dimension("minecraft:overworld")),
                new PermissionEntry("crythst.world.fill", true,
                        PermissionContext.dimension("minecraft:*")),
                new PermissionEntry("crythst.world.fill", false,
                        PermissionContext.dimension("minecraft:the_nether")),
                new PermissionEntry("crythst.world.region.create", true,
                        PermissionContext.of(java.util.Map.of(
                                PermissionContext.REGION, "spawn-*")))));
        final UUID id = UUID.randomUUID();
        final PermissionModel model = PermissionModel.builder()
                .group(contexts)
                .user(new UserData(id, "Alice", List.of(), List.of("ctx")))
                .build();
        final Subject alice = Subject.user(id, "Alice");

        final PermissionContext overworld = PermissionContext.dimension("minecraft:overworld");
        final PermissionContext nether = PermissionContext.dimension("minecraft:the_nether");
        final PermissionContext end = PermissionContext.dimension("minecraft:the_end");

        assertTrue(model.has(alice, "crythst.blueprint.read", overworld));
        assertFalse(model.has(alice, "crythst.blueprint.read", nether));
        assertFalse(model.has(alice, "crythst.blueprint.read", EMPTY),
                "an entry with a context does not apply without a matching query context");

        assertTrue(model.has(alice, "crythst.world.fill", overworld));
        assertFalse(model.has(alice, "crythst.world.fill", nether),
                "the exact nether deny must beat the wildcard allow");
        assertTrue(model.has(alice, "crythst.world.fill", end));

        assertTrue(model.has(alice, "crythst.world.region.create",
                overworld.with(PermissionContext.REGION, "spawn-market")));
        assertFalse(model.has(alice, "crythst.world.region.create",
                overworld.with(PermissionContext.REGION, "market")));
        assertTrue(model.has(alice, "crythst.blueprint.read",
                overworld.with(PermissionContext.WORLD, "anything")),
                "extra query keys must not break a dimension-only match");
    }

    @Test
    void defaultGroupExistsAppliesToUsersAndIsTheWeakestSource() {
        final UUID id = UUID.randomUUID();
        final PermissionModel model = PermissionModel.builder()
                .group(new GroupData("default", List.of(), List.of(
                        new PermissionEntry("crythst.blueprint.read", true),
                        new PermissionEntry("crythst.world.break", false))))
                .group(new GroupData("blocked", List.of(), List.of(
                        new PermissionEntry("crythst.blueprint.read", false))))
                .user(new UserData(id, "Alice", List.of(), List.of()))
                .build();
        final Subject alice = Subject.user(id, "Alice");

        assertTrue(model.groups().containsKey("default"));
        assertTrue(model.has(alice, "crythst.blueprint.read", EMPTY),
                "the default group participates without an explicit parent");

        final PermissionModel blocked = model.toBuilder()
                .user(new UserData(id, "Alice", List.of(), List.of("blocked")))
                .build();
        assertFalse(blocked.has(alice, "crythst.blueprint.read", EMPTY),
                "an explicit group outranks the default group");

        final PermissionModel direct = model.toBuilder()
                .user(new UserData(id, "Alice",
                        List.of(new PermissionEntry("crythst.world.break", true)), List.of()))
                .build();
        assertTrue(direct.has(alice, "crythst.world.break", EMPTY),
                "a direct allow outranks the default group's deny");
    }

    @Test
    void groupSubjectsCanBeQueriedDirectly() {
        final PermissionModel model = PermissionModel.builder()
                .group(new GroupData("builder", List.of(), List.of(
                        new PermissionEntry("crythst.world.*", true))))
                .build();

        assertTrue(model.has(Subject.group("builder"), "crythst.world.fill", EMPTY));
        assertFalse(model.has(Subject.group("builder"), "crythst.blueprint.read", EMPTY));
        assertFalse(model.has(Subject.group("missing"), "crythst.world.fill", EMPTY));
    }

    @Test
    void explanationReportsDefaultDenyWhenNothingMatches() {
        final UUID id = UUID.randomUUID();
        final PermissionModel model = PermissionModel.builder()
                .user(new UserData(id, "Alice", List.of(), List.of()))
                .build();
        final PermissionExplanation explanation =
                model.explain(Subject.user(id, "Alice"), "crythst.world.fill", EMPTY);

        assertFalse(explanation.allowed());
        assertNull(explanation.winner());
        assertTrue(explanation.considered().isEmpty());
        assertTrue(explanation.describe().contains("default deny"));
    }

    @Test
    void userNamesCanBeLookedUpOfflineCaseInsensitively() {
        final UUID id = UUID.randomUUID();
        final PermissionModel model = PermissionModel.builder()
                .user(new UserData(id, "Alice", List.of(), List.of()))
                .build();

        assertEquals(id, model.userByName("alice").orElseThrow().uuid());
        assertEquals(id, model.userByName("ALICE").orElseThrow().uuid());
    }
}
