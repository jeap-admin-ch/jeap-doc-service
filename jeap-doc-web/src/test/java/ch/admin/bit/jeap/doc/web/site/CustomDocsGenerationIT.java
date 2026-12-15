package ch.admin.bit.jeap.doc.web.site;

import ch.admin.bit.jeap.doc.domain.DocumentationBuildRunner;
import ch.admin.bit.jeap.doc.domain.port.DocumentationBuildRequestRepository;
import ch.admin.bit.jeap.doc.web.DocServiceIntegrationTestBase;
import ch.admin.bit.jeap.doc.web.api.upload.UploadPaths;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The story end to end: a team uploads documentation, a build runs, and a reader gets the pages.
 * <p>
 * <b>A site of its own, with no architecture repository at all.</b> Everything served here came out of an
 * upload, so nothing that passes can be coming from the architecture model - which is what makes this the
 * test of the seam rather than of the generator. It drives the real endpoint, the S3 bundle, the real runner and
 * the real Docusaurus build, and reads the HTML the service serves.
 * <p>
 * <b>One upload pass and one build for the whole class</b>: the shell and the part of the one system. Every
 * test only reads what that build published.
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class CustomDocsGenerationIT extends DocServiceIntegrationTestBase {

    private static final String SITE = "uploaded";
    private static final String SYSTEM = "catalog";
    private static final String COMPONENT = "catalog-search";
    private static final String BASE = "/site/" + SITE;
    private static final String SYSTEM_TREE = BASE + "/systems/" + SYSTEM + "/system-architecture/";
    private static final String COMPONENT_TREE = SYSTEM_TREE + "building-block-view/components/" + COMPONENT
                                                 + "/component-architecture/";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private DocumentationBuildRunner runner;

    @Autowired
    private DocumentationBuildRequestRepository requests;

    /** What the component's set carries beside its pages, by path within the set. */
    private final Map<String, byte[]> assets = new LinkedHashMap<>();

    @DynamicPropertySource
    static void site(DynamicPropertyRegistry registry) {
        registry.add("jeap.doc.sites." + SITE + ".title", () -> "Uploaded Documentation");
        registry.add("jeap.doc.sites." + SITE + ".environments[0].id", () -> "abn");
        registry.add("jeap.doc.sites." + SITE + ".environments[0].short-name", () -> "ABN");
        registry.add("jeap.doc.sites." + SITE + ".environments[0].label", () -> "Acceptance");
        registry.add("jeap.doc.sites." + SITE + ".environments[0].main", () -> "true");
        registry.add("jeap.doc.sites." + SITE + ".environments[0].latest", () -> "true");
    }

    /**
     * The system's first upload and its component's, then one tick of the runner. The upload asks for the
     * system's part and for the shell, whose systems index changes when a system is documented the first time.
     */
    @BeforeAll
    void uploadAndBuild() throws Exception {
        Map<String, byte[]> system = new LinkedHashMap<>();
        system.put("1-intro/goals.md", page("What we are building"));
        system.put("2-constraints/given.md", page("What was given"));
        system.put("12-glossary/terms.md", page("Terms"));
        upload(systemDocs(), zipOf(system));

        assets.put("1-intro/img/diagrams/overview.png", picture());
        assets.put("1-intro/files/spec.pdf", "%PDF-1.4\n% the specification\n".getBytes(StandardCharsets.UTF_8));
        assets.put("1-intro/files/data/sample.json", "{\"sample\": true}\n".getBytes(StandardCharsets.UTF_8));
        assets.put("1-intro/config.yaml", "timeout: 5s\n".getBytes(StandardCharsets.UTF_8));
        Map<String, byte[]> component = new LinkedHashMap<>();
        component.put("1-intro/why.md", page("Why the search exists"));
        component.put("1-intro/pictures.md", picturesPage());
        component.putAll(assets);
        upload(componentDocs(), zipOf(component));

        runner.runOnce();

        assertThat(requests.pending()).describedAs("every part of %s is built in one tick", SITE)
                .noneMatch(request -> request.site().equals(SITE));
    }

    @Test
    void anUploadedSet_isServedInTheChapterItsFolderNames() throws Exception {
        // The page is where its chapter folder says, with the number prefix stripped from the URL.
        assertThat(served(SYSTEM_TREE + "intro/goals/"))
                .contains(bodyOf("What we are building"))
                .describedAs("and it says where it came from, as the upload parameters said")
                .contains("catalog-docs.git", "beef1234");
        assertThat(served(SYSTEM_TREE + "constraints/given/")).contains(bodyOf("What was given"));
        assertThat(served(SYSTEM_TREE + "glossary/terms/")).contains(bodyOf("Terms"));
    }

    @Test
    void aComponentNoArchitectureModelKnows_isServedAllTheSame() throws Exception {
        assertThat(served(COMPONENT_TREE + "intro/why/")).contains(bodyOf("Why the search exists"));
    }

    /**
     * The shell and the system's part are built separately, so the index and the sidebar the shell publishes
     * name a system only if the upload asked for the shell as well.
     */
    @Test
    void aSystemsFirstUpload_isNamedByTheIndexAndTheNavigation() throws Exception {
        String systemPage = BASE + "/systems/" + SYSTEM + "/";

        assertThat(linksIn(sidebarOf(served(BASE + "/"))))
                .describedAs("the root page's sidebar").contains(systemPage);
        assertThat(linksIn(served(BASE + "/systems/"))).describedAs("the systems index").contains(systemPage);
        served(systemPage);
    }

    /**
     * <b>What a page shows or links to arrives with it, from a folder inside the chapter.</b> The upload takes
     * the files, the writer puts them in their folders, and Docusaurus has to resolve every reference relative
     * to the page and emit each file under a URL of its own - which only a real build says, and only the served
     * files prove.
     * <p>
     * <b>The picture is over 10 KB on purpose.</b> Docusaurus inlines a smaller image into the page as a data
     * URL, and an inlined picture would pass without any file having been published.
     */
    @Test
    void theAssetsOfAPage_areServedFromTheFoldersTheyWereUploadedIn() throws Exception {
        String page = served(COMPONENT_TREE + "intro/pictures/");

        assertServed(page, "src", "overview", "png", assets.get("1-intro/img/diagrams/overview.png"), "image/png");
        assertServed(page, "href", "spec", "pdf", assets.get("1-intro/files/spec.pdf"), "application/pdf");
        assertServed(page, "href", "sample", "json", assets.get("1-intro/files/data/sample.json"),
                "application/json");
        assertServed(page, "href", "config", "yaml", assets.get("1-intro/config.yaml"), "application/yaml");
    }

    private String served(String path) throws Exception {
        return mockMvc.perform(get(path)).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
    }

    /** The docs sidebar of a page as Docusaurus renders it on the server. */
    private static String sidebarOf(String page) {
        Matcher sidebar = Pattern.compile("<nav[^>]*class=\"?menu[\\s\"][\\s\\S]*?</nav>").matcher(page);
        assertThat(sidebar.find()).describedAs("the page has a sidebar").isTrue();
        return sidebar.group();
    }

    /** Every href of the HTML, whether Docusaurus quoted it or not. */
    private static List<String> linksIn(String html) {
        Matcher href = Pattern.compile("href=\"?([^\"\\s>]+)").matcher(html);
        List<String> links = new ArrayList<>();
        while (href.find()) {
            links.add(href.group(1));
        }
        return links;
    }

    /**
     * The file the page references is published as a file of its own and served as it was uploaded.
     * <p>
     * <b>Followed the way a browser follows it.</b> Docusaurus names the emitted file after the uploaded one
     * with a content hash, writes the attribute unquoted where it can, and gives a link the trailing slash of a
     * route - which the service answers with a redirect to the file.
     */
    private void assertServed(String page, String attribute, String name, String extension, byte[] uploaded,
                              String mediaType) throws Exception {
        Matcher matcher = Pattern.compile(attribute + "=\"?([^\"\\s>]*/" + name + "[^\"\\s>/]*\\." + extension
                                          + "/?)[\"\\s>]").matcher(page);
        assertThat(matcher.find()).describedAs("the page references %s.%s", name, extension).isTrue();
        String location = matcher.group(1);
        assertThat(location).describedAs("published as a file of its own rather than inlined into the page")
                .startsWith(BASE + "/");

        MockHttpServletResponse served = mockMvc.perform(get(location)).andReturn().getResponse();
        if (served.getStatus() == 301) {
            location = served.getHeader("Location");
            served = mockMvc.perform(get(location)).andReturn().getResponse();
        }
        assertThat(served.getStatus()).describedAs("%s is served", location).isEqualTo(200);
        assertThat(served.getContentType()).describedAs("the media type of %s", location).contains(mediaType);
        assertThat(served.getContentAsByteArray()).describedAs("%s as it was uploaded", location)
                .isEqualTo(uploaded);
    }

    private void upload(Map<String, String> parameters, byte[] bundle) throws Exception {
        MockHttpServletRequestBuilder request =
                put(UploadPaths.DOCS + "/{uploadId}", UUID.randomUUID()).contentType("application/zip")
                        .content(bundle);
        parameters.forEach(request::param);
        mockMvc.perform(request.with(authentication(tokenWithRoles(uploadsRole(SYSTEM, "write")))))
                .andExpect(status().isCreated());
    }

    private static Map<String, String> systemDocs() {
        Map<String, String> parameters = new LinkedHashMap<>();
        parameters.put("site", SITE);
        parameters.put("type", "system-docs");
        parameters.put("system", SYSTEM);
        parameters.put("template", "arc42");
        parameters.put("source-format", "markdown");
        parameters.put("source-repository", "ssh://git@example.ch/catalog/catalog-docs.git");
        parameters.put("source-revision", "beef1234");
        parameters.put("source-ref", "main");
        parameters.put("source-timestamp", "2026-09-01T09:12:00+02:00");
        return parameters;
    }

    private static Map<String, String> componentDocs() {
        Map<String, String> parameters = systemDocs();
        parameters.put("type", "component-docs");
        parameters.put("component", COMPONENT);
        parameters.put("version", "2.1.0");
        return parameters;
    }

    private static byte[] page(String title) {
        return ("""
                ---
                title: %s
                description: written by the team
                ---

                # %s

                %s
                """).formatted(title, title, bodyOf(title)).getBytes(StandardCharsets.UTF_8);
    }

    /** A sentence a test can search the served page for. */
    private static String bodyOf(String title) {
        return "The team wrote this about " + title + ".";
    }

    private static byte[] picturesPage() {
        return ("""
                ---
                title: Pictures and files
                description: written by the team
                ---

                # Pictures and files

                ![The overview](img/diagrams/overview.png)

                [The specification](files/spec.pdf), [a sample](files/data/sample.json) and
                [the configuration](config.yaml).
                """).getBytes(StandardCharsets.UTF_8);
    }

    private static byte[] zipOf(Map<String, byte[]> files) {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(bytes)) {
            for (Map.Entry<String, byte[]> file : files.entrySet()) {
                ZipEntry entry = new ZipEntry(file.getKey());
                entry.setTime(0L);
                zip.putNextEntry(entry);
                zip.write(file.getValue());
                zip.closeEntry();
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return bytes.toByteArray();
    }

    /** A PNG of noise, which does not compress below the size Docusaurus would inline. */
    private static byte[] picture() {
        BufferedImage image = new BufferedImage(128, 128, BufferedImage.TYPE_INT_RGB);
        Random random = new Random(7);
        for (int x = 0; x < image.getWidth(); x++) {
            for (int y = 0; y < image.getHeight(); y++) {
                image.setRGB(x, y, random.nextInt(0x1000000));
            }
        }
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try {
            ImageIO.write(image, "png", bytes);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return bytes.toByteArray();
    }
}
