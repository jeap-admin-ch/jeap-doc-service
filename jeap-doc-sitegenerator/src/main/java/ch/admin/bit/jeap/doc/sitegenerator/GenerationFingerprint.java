package ch.admin.bit.jeap.doc.sitegenerator;

import ch.admin.bit.jeap.doc.domain.BuildProperties;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * What turns the same content into a different site: the part of a part's digest that is not its content.
 * <p>
 * <b>Not the version of the doc service.</b> That changes with every release, and a release that touches only
 * the backend would regenerate every part of every site, minutes of a busy service each, for pages that come out
 * exactly as before. A change of the backend that changes a page changes its Markdown, which the content digest
 * already covers. What it does not see is what the site generator turns the Markdown into, and that is this:
 * <ul>
 *     <li><b>the site template</b>, every file it installs - the application, its plugins, its configuration
 *     and the lockfile the dependencies were installed from ({@link SiteTemplate#fingerprint()});</li>
 *     <li><b>the dependencies as installed</b>: npm's record of the installed tree,
 *     {@code node_modules/.package-lock.json}, where there is one. The startup check holds the image's lockfile
 *     to the template's, but only where the image kept it; this covers an image that did not;</li>
 *     <li><b>the major version of Node</b> the generator runs on. A patch or minor release of Node does not
 *     change what the bundler emits, and the image takes them often;</li>
 *     <li><b>whether the output is minified</b>;</li>
 *     <li>and <b>{@link #RENDERING_EPOCH}</b>, for what this service changes about the output in Java.</li>
 * </ul>
 * Computed once, by the startup check, and logged there - before the first part is prepared.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class GenerationFingerprint {

    /**
     * <b>Raise it in a release that changes what the site generator makes of the same content and template</b>:
     * the arguments the generator is run with, how the template is installed into a workspace, or the environment
     * of the Node process where it changes the output. Every part is then generated again once.
     * <p>
     * What a publication records per part belongs in the content instead, where the digest sees it: the deployment
     * site's link lookups are written there for that reason (see {@code DeploymentLogContentWriter.writeLinks}).
     * <p>
     * Not needed for a change to the template, to its dependencies or to what is written as content: the
     * fingerprint and the content digest see those by themselves.
     */
    static final int RENDERING_EPOCH = 1;

    /** The script that asks Node for its version, where nothing else has asked yet. */
    private static final String VERSION_SCRIPT = "node-version.mjs";

    private static final Pattern MAJOR = Pattern.compile("^(\\d+)\\.");

    /** What npm writes into {@code node_modules} about the tree it installed. */
    static final String INSTALLED_RECORD = ".package-lock.json";

    private final SiteTemplate template;
    private final BuildProperties properties;
    private final NodeProcess node;
    private final BuildWorkspaces workspaces;

    private volatile String nodeVersion;
    private volatile String fingerprint;

    /** The fingerprint, the same for every part a running instance prepares. */
    public String get() {
        String known = fingerprint;
        if (known != null) {
            return known;
        }
        try {
            fingerprint = hashOf(template.fingerprint(), installedDependencies(), nodeMajor(nodeVersion()),
                    properties.isMinify());
        } catch (IOException e) {
            throw new UncheckedIOException("The site template could not be read to fingerprint it.", e);
        }
        log.info("Parts are compared under the generation fingerprint {}: the site template, the installed "
                 + "dependencies, Node {}, minify {} and rendering epoch {}. A part whose content and fingerprint are "
                 + "what it was published with is not generated again.", fingerprint, nodeMajor(nodeVersion()),
                properties.isMinify(), RENDERING_EPOCH);
        return fingerprint;
    }

    /**
     * The version of Node the generator runs on, as {@code process.versions.node} reports it. Asked once, by the
     * startup check, which also compares it with the oldest one supported.
     */
    String nodeVersion() {
        String known = nodeVersion;
        if (known != null) {
            return known;
        }
        try {
            Files.createDirectories(workspaces.root());
            Path probe = Files.createTempDirectory(workspaces.root(), "node-version");
            try {
                Files.writeString(probe.resolve(VERSION_SCRIPT), "console.log(process.versions.node)\n",
                        StandardCharsets.UTF_8);
                nodeVersion = node.runAndCapture(probe, VERSION_SCRIPT).strip();
            } finally {
                Files.deleteIfExists(probe.resolve(VERSION_SCRIPT));
                Files.deleteIfExists(probe);
            }
        } catch (IOException e) {
            throw new UncheckedIOException("Node could not be asked for its version.", e);
        }
        return nodeVersion;
    }

    /** The hash of npm's record of the installed tree, or {@code none} where there is no such record. */
    String installedDependencies() throws IOException {
        Path nodeModules = properties.getNodeModulesDirectory();
        Path installedTree = nodeModules == null ? null : nodeModules.resolve(INSTALLED_RECORD);
        if (installedTree == null || !Files.isRegularFile(installedTree)) {
            return "none";
        }
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(installedTree)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is not available.", e);
        }
    }

    /** The major version, or the whole value where it has none: an unexpected answer is still a difference. */
    static String nodeMajor(String version) {
        Matcher major = MAJOR.matcher(version == null ? "" : version);
        return major.find() ? major.group(1) : String.valueOf(version);
    }

    static String hashOf(String templateFingerprint, String installedDependencies, String nodeMajor,
                         boolean minify) {
        MessageDigest digest;
        try {
            digest = MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is not available.", e);
        }
        String inputs = "template:" + templateFingerprint + "\u0000installed:" + installedDependencies
                        + "\u0000node:" + nodeMajor + "\u0000minify:" + minify + "\u0000epoch:" + RENDERING_EPOCH;
        return HexFormat.of().formatHex(digest.digest(inputs.getBytes(StandardCharsets.UTF_8)));
    }
}
