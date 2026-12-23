package ch.admin.bit.jeap.doc.sitegenerator;

import ch.admin.bit.jeap.doc.domain.BuildProperties;
import ch.admin.bit.jeap.doc.domain.port.PreparedPart;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

/**
 * The command line the generator is started with. The integration tests build with real minification on one
 * path and without it on others, and nothing in their output says which one ran.
 */
class GenerateArgumentsTest {

    @TempDir
    Path workspace;

    @TempDir
    Path nodeModules;

    private final BuildProperties properties = new BuildProperties();
    private final NodeProcess node = mock(NodeProcess.class);

    @Test
    void generate_byDefault_thenTheSiteIsMinified() throws IOException {
        generate();

        verify(node).run(workspace, DocusaurusSiteBuilder.DOCUSAURUS_CLI, "build", "--out-dir", "build");
    }

    @Test
    void generate_whenMinifyIsOff_thenTheGeneratorIsToldSo() throws IOException {
        properties.setMinify(false);

        generate();

        verify(node).run(workspace, DocusaurusSiteBuilder.DOCUSAURUS_CLI, "build", "--out-dir", "build",
                "--no-minify");
    }

    private void generate() throws IOException {
        properties.setNodeModulesDirectory(nodeModules);
        doAnswer(invocation -> Files.createDirectories(workspace.resolve(DocusaurusSiteBuilder.OUTPUT_DIRECTORY)))
                .when(node).run(any(), any(), any(String[].class));
        new DocusaurusSiteBuilder(properties, null, mock(SiteTemplate.class), node, null, null)
                .generate(new PreparedPart(1, null, workspace, "digest"));
    }
}
