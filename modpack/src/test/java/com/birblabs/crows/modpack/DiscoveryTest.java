package com.birblabs.crows.modpack;

import static com.birblabs.crows.modpack.ModRecord.Source.CURSEFORGE;
import static com.birblabs.crows.modpack.ModRecord.Source.MODRINTH;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class DiscoveryTest {
    private final Stub modrinth = new Stub(MODRINTH);
    private final Stub curseforge = new Stub(CURSEFORGE);
    private ModRecord.Source preferred = MODRINTH;
    private final Discovery discovery = new Discovery(modrinth, curseforge, () -> preferred);

    private static Project project(ModRecord.Source source, String slug, String title, String author) {
        return new Project(source, source + ":" + slug, slug, title, author, "", "", "", 0, 0, "", List.of(), List.of(),
                Map.of(), "", "");
    }

    private Project onModrinth(String name) {
        return project(MODRINTH, name, name, "someone");
    }

    private Project onCurseForge(String name) {
        return project(CURSEFORGE, name, name, "someone");
    }

    @Test
    void eachSiteKeepsItsOwnCategories() {
        modrinth.tags = List.of(new SearchTag("Worldgen", "worldgen", null), new SearchTag("Magic", "magic", null));
        curseforge.tags = List.of(new SearchTag("Magic", null, 419), new SearchTag("Addons", null, 426),
                new SearchTag("Magic", null, 420));

        assertEquals(new Discovery.Tags(List.of(new SearchTag("Magic", "magic", null),
                new SearchTag("Worldgen", "worldgen", null), new SearchTag("Addons", null, 426),
                new SearchTag("Magic", null, 419)), true), discovery.tags(ContentKind.MOD));

        curseforge.tags = null;
        assertEquals(new Discovery.Tags(List.of(new SearchTag("Magic", "magic", null),
                new SearchTag("Worldgen", "worldgen", null)), false), discovery.tags(ContentKind.MOD));
    }

    @Test
    void sameNeedsTwoOfThree() {
        assertTrue(Discovery.same(project(MODRINTH, "jade", "Jade \uD83D\uDD0D", ""),
                project(CURSEFORGE, "jade", "Jade", "Snownee")));
        assertTrue(Discovery.same(project(MODRINTH, "iris", "Iris Shaders", "coderbot"),
                project(CURSEFORGE, "iris", "Iris", "Coderbot")));
        assertTrue(Discovery.same(project(MODRINTH, "jei", "Just Enough Items", "mezz"),
                project(CURSEFORGE, "just-enough-items", "Just-Enough Items", "mezz")));
        assertFalse(Discovery.same(project(MODRINTH, "sodium", "Sodium", "jellysquid3"),
                project(CURSEFORGE, "sodium-reforged", "Sodium", "somebody")));
        assertFalse(Discovery.same(project(MODRINTH, "iris", "Iris Shaders", "coderbot"),
                project(CURSEFORGE, "irisshaders", "Iris", "coderbot")));
        assertFalse(Discovery.same(project(MODRINTH, "a", "Lib", ""), project(CURSEFORGE, "b", "Lib", "")));
        assertFalse(Discovery.same(project(MODRINTH, "", "Lib", ""), project(CURSEFORGE, "", "Lib", "")));
    }

    @Test
    void findsTheTwinByAddress() {
        modrinth.address(onModrinth("jade"));
        modrinth.address(project(MODRINTH, "lib", "Another Library", "else"));
        curseforge.address(onCurseForge("create"));

        assertEquals(Optional.of(onModrinth("jade").ref()), discovery.twin(onCurseForge("jade"), ContentKind.MOD));
        assertEquals(Optional.empty(), discovery.twin(onCurseForge("lib"), ContentKind.MOD));
        assertEquals(Optional.of(onCurseForge("create").ref()), discovery.twin(onModrinth("create"), ContentKind.MOD));
    }

    private static final class Stub implements Catalog {
        private final ModRecord.Source source;
        private final Map<String, Project> addresses = new HashMap<>();
        List<SearchTag> tags = List.of();

        Stub(ModRecord.Source source) {
            this.source = source;
        }

        void address(Project project) {
            addresses.put(project.slug(), project);
        }

        @Override
        public ModRecord.Source source() {
            return source;
        }

        @Override
        public List<SearchTag> tags(ContentKind kind) {
            if (tags == null) {
                throw new ModrinthException("offline");
            }
            return tags;
        }

        @Override
        public Slice slice(SearchQuery query, int limit) {
            throw new UnsupportedOperationException();
        }

        @Override
        public List<Project> matching(SearchQuery query, List<Project> others) {
            throw new UnsupportedOperationException();
        }

        @Override
        public List<ProjectVersion> allVersions(String projectId, ContentKind kind, Optional<Loader> loader,
                String minecraft) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Map<String, About> about(List<String> ids) {
            throw new UnsupportedOperationException();
        }

        @Override
        public List<Project> bySlug(List<String> slugs, ContentKind kind) {
            return slugs.stream().filter(addresses::containsKey).map(addresses::get).toList();
        }

        @Override
        public Project project(String id) {
            throw new UnsupportedOperationException();
        }

        @Override
        public List<Project> projects(List<String> ids) {
            throw new UnsupportedOperationException();
        }

        @Override
        public List<ProjectVersion> versions(String projectId, ContentKind kind, Optional<Loader> loader,
                String minecraft) {
            throw new UnsupportedOperationException();
        }

        @Override
        public ProjectVersion version(String projectId, String versionId) {
            throw new UnsupportedOperationException();
        }

        @Override
        public List<ProjectVersion> versionsById(List<String> versionIds) {
            throw new UnsupportedOperationException();
        }

        @Override
        public String changelog(String projectId, String versionId) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Map<Path, ProjectVersion> recognise(List<Path> files) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Map<Path, ProjectVersion> newer(List<Installed> installed, ContentKind kind, Optional<Loader> loader,
                String minecraft) {
            throw new UnsupportedOperationException();
        }
    }
}
