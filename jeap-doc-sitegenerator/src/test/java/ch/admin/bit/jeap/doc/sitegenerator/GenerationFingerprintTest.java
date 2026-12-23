package ch.admin.bit.jeap.doc.sitegenerator;

import ch.admin.bit.jeap.doc.domain.BuildProperties;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.net.URI;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * What a release changes in the digest of every part: what the site generator turns content into, and not the
 * version of the doc service.
 */
class GenerationFingerprintTest {

    private static final String TEMPLATE = "a-template-hash";
    private static final String INSTALLED = "an-installed-tree-hash";

    @Test
    void hashOf_thenTheSameInputsAlwaysGiveTheSameFingerprint() {
        assertThat(GenerationFingerprint.hashOf(TEMPLATE, INSTALLED, "24", true))
                .isEqualTo(GenerationFingerprint.hashOf(TEMPLATE, INSTALLED, "24", true))
                .hasSize(64);
    }

    /** A change to the template - its files, its configuration, its lockfile - rebuilds every part. */
    @Test
    void hashOf_whenTheTemplateChanged_thenTheFingerprintDiffers() {
        assertThat(GenerationFingerprint.hashOf("another-template-hash", INSTALLED, "24", true))
                .isNotEqualTo(GenerationFingerprint.hashOf(TEMPLATE, INSTALLED, "24", true));
    }

    @Test
    void hashOf_whenMinificationChanged_thenTheFingerprintDiffers() {
        assertThat(GenerationFingerprint.hashOf(TEMPLATE, INSTALLED, "24", false))
                .isNotEqualTo(GenerationFingerprint.hashOf(TEMPLATE, INSTALLED, "24", true));
    }

    /** The image takes Node's patch and minor releases often, and they do not change what the bundler emits. */
    @Test
    void nodeMajor_thenOnlyAMajorReleaseOfNodeCounts() {
        assertThat(GenerationFingerprint.nodeMajor("24.18.0")).isEqualTo(GenerationFingerprint.nodeMajor("24.24.1"))
                .isEqualTo("24");
        String onTheNextMajor = GenerationFingerprint.nodeMajor("26.0.0");
        String onThisMajor = GenerationFingerprint.nodeMajor("24.24.1");
        assertThat(GenerationFingerprint.hashOf(TEMPLATE, INSTALLED, onTheNextMajor, true))
                .isNotEqualTo(GenerationFingerprint.hashOf(TEMPLATE, INSTALLED, onThisMajor, true));
    }

    /** An answer Node is not expected to give is still told apart from a real version, and from no answer. */
    @Test
    void nodeMajor_whenTheVersionHasNoMajor_thenTheWholeAnswer() {
        assertThat(GenerationFingerprint.nodeMajor("unknown")).isEqualTo("unknown");
        assertThat(GenerationFingerprint.nodeMajor(null)).isEqualTo("null");
    }

    /** Over every file the template installs, in one order, so that two instances of one release agree. */
    @Test
    void fingerprint_ofTheSiteTemplate_thenTheSameEveryTimeItIsComputed() throws IOException {
        String once = new SiteTemplate().fingerprint();

        assertThat(new SiteTemplate().fingerprint()).isEqualTo(once).hasSize(64);
    }

    /** Node is asked once, and only its major version counts. */
    @Test
    void get_thenTheTemplateNodesMajorAndMinificationAreHashed(@TempDir Path workspaces) throws IOException {
        BuildProperties properties = new BuildProperties();
        properties.setWorkspaceDirectory(workspaces);
        NodeProcess node = mock(NodeProcess.class);
        when(node.runAndCapture(any(), any())).thenReturn("24.24.0\n");
        GenerationFingerprint generation = new GenerationFingerprint(new SiteTemplate(), properties, node,
                new BuildWorkspaces(properties));

        assertThat(generation.get()).isEqualTo(generation.get()).isEqualTo(GenerationFingerprint.hashOf(
                new SiteTemplate().fingerprint(), "none", "24", properties.isMinify()));
        verify(node, times(1)).runAndCapture(any(), any());
    }

    /**
     * The dependencies as installed count, through npm's record of the tree: an image whose packages differ from the
     * template's lockfile rebuilds every part, whether or not it kept the lockfile beside them.
     */
    @Test
    void installedDependencies_thenNpmsRecordOfTheInstalledTreeIsHashed(@TempDir Path directory) throws IOException {
        Path nodeModules = Files.createDirectories(directory.resolve("node_modules"));
        BuildProperties properties = new BuildProperties();
        properties.setNodeModulesDirectory(nodeModules);
        GenerationFingerprint generation = new GenerationFingerprint(new SiteTemplate(), properties, null, null);
        assertThat(generation.installedDependencies()).isEqualTo("none");

        Files.writeString(nodeModules.resolve(GenerationFingerprint.INSTALLED_RECORD), "{\"packages\": {\"a\": 1}}");
        String installed = generation.installedDependencies();
        Files.writeString(nodeModules.resolve(GenerationFingerprint.INSTALLED_RECORD), "{\"packages\": {\"a\": 2}}");

        assertThat(installed).hasSize(64).isNotEqualTo(generation.installedDependencies());
        assertThat(GenerationFingerprint.hashOf(TEMPLATE, installed, "24", true))
                .isNotEqualTo(GenerationFingerprint.hashOf(TEMPLATE, "none", "24", true));
    }

    /** What production reads, from the jar, hashes as what the build reads from the classes directory. */
    @Test
    void fingerprintAt_thenAJarAndADirectoryOfTheSameTemplateAgree(@TempDir Path directory) throws IOException {
        Path template = templateIn(directory);

        assertThat(SiteTemplate.fingerprintAt(jarOf(template, directory.resolve("template.jar"))))
                .isEqualTo(SiteTemplate.fingerprintAt(markerOf(template)));
    }

    /** A file of the template changed, its lockfile changed, or a file moved: every part is rebuilt. */
    @Test
    void fingerprintAt_whenAFileOfTheTemplateChanged_thenTheFingerprintDiffers(@TempDir Path directory)
            throws IOException {
        Path template = templateIn(directory);
        String before = SiteTemplate.fingerprintAt(markerOf(template));

        Files.writeString(template.resolve("src/theme/Root.js"),
                "export default function Root() { return 2; }\n");
        String afterAFile = SiteTemplate.fingerprintAt(markerOf(template));
        Files.writeString(template.resolve("package-lock.json"),
                "{\"lockfileVersion\": 3, \"packages\": {\"a\": 2}}\n");
        String afterTheLockfile = SiteTemplate.fingerprintAt(markerOf(template));
        Files.move(template.resolve("src/theme/Root.js"), template.resolve("src/theme/Root.mjs"));
        String afterAMove = SiteTemplate.fingerprintAt(markerOf(template));

        assertThat(List.of(before, afterAFile, afterTheLockfile, afterAMove)).doesNotHaveDuplicates();
    }

    private static Path templateIn(Path directory) throws IOException {
        Path template = Files.createDirectories(directory.resolve(SiteTemplate.ROOT));
        Files.writeString(template.resolve("package.json"), "{\"name\": \"jeap-doc-site\"}\n");
        Files.writeString(template.resolve("package-lock.json"), "{\"lockfileVersion\": 3, \"packages\": {}}\n");
        Files.createDirectories(template.resolve("src/theme"));
        Files.writeString(template.resolve("src/theme/Root.js"),
                "export default function Root() { return 1; }\n");
        return template;
    }

    private static URL markerOf(Path template) throws IOException {
        return template.resolve("package.json").toUri().toURL();
    }

    /** The template packed as the jeap-doc-site artifact packs it: its files under {@code site/}. */
    private static URL jarOf(Path template, Path jar) throws IOException {
        try (JarOutputStream out = new JarOutputStream(Files.newOutputStream(jar));
             Stream<Path> files = Files.walk(template)) {
            for (Path file : files.sorted(Comparator.reverseOrder()).toList()) {
                String relative = template.getParent().relativize(file).toString().replace('\\', '/');
                out.putNextEntry(new JarEntry(Files.isDirectory(file) ? relative + "/" : relative));
                if (Files.isRegularFile(file)) {
                    out.write(Files.readAllBytes(file));
                }
                out.closeEntry();
            }
        }
        return URI.create("jar:" + jar.toUri() + "!/" + SiteTemplate.ROOT + "/package.json").toURL();
    }
}
