package ch.admin.bit.jeap.doc.web.site.browser;

import ch.admin.bit.jeap.doc.domain.ArchitectureImportProperties;
import ch.admin.bit.jeap.doc.domain.BuildProperties;
import ch.admin.bit.jeap.doc.domain.BuildTrigger;
import ch.admin.bit.jeap.doc.domain.DocumentationBuild;
import ch.admin.bit.jeap.doc.domain.DocumentationProvenance;
import ch.admin.bit.jeap.doc.domain.DocumentationSites;
import ch.admin.bit.jeap.doc.domain.PartKey;
import ch.admin.bit.jeap.doc.domain.PublicationProperties;
import ch.admin.bit.jeap.doc.domain.ReactionNetworkPublication;
import ch.admin.bit.jeap.doc.domain.SharedAssets;
import ch.admin.bit.jeap.doc.domain.Site;
import ch.admin.bit.jeap.doc.domain.SiteEnvironment;
import ch.admin.bit.jeap.doc.domain.SitePart;
import ch.admin.bit.jeap.doc.domain.SitePartition;
import ch.admin.bit.jeap.doc.domain.SiteProperties;
import ch.admin.bit.jeap.doc.domain.SystemSitePartition;
import ch.admin.bit.jeap.doc.domain.architecture.ArchitectureModel;
import ch.admin.bit.jeap.doc.domain.architecture.ComponentType;
import ch.admin.bit.jeap.doc.domain.architecture.DatabaseSchema;
import ch.admin.bit.jeap.doc.domain.architecture.DocumentedComponent;
import ch.admin.bit.jeap.doc.domain.architecture.DocumentedMessage;
import ch.admin.bit.jeap.doc.domain.architecture.DocumentedMessageVersion;
import ch.admin.bit.jeap.doc.domain.architecture.DocumentedSystem;
import ch.admin.bit.jeap.doc.domain.architecture.MessageKind;
import ch.admin.bit.jeap.doc.domain.architecture.MessageSchema;
import ch.admin.bit.jeap.doc.domain.architecture.MessageVersionSchemas;
import ch.admin.bit.jeap.doc.domain.architecture.ObservedReactions;
import ch.admin.bit.jeap.doc.domain.architecture.ObservedReactions.*;
import ch.admin.bit.jeap.doc.domain.architecture.PublishedReactions;
import ch.admin.bit.jeap.doc.domain.architecture.RestApiOperation;
import ch.admin.bit.jeap.doc.domain.architecture.RestApiOverview;
import ch.admin.bit.jeap.doc.domain.architecture.imports.ArchitectureArtifact;
import ch.admin.bit.jeap.doc.domain.architecture.imports.ArchitectureArtifactRef;
import ch.admin.bit.jeap.doc.domain.architecture.imports.ArchitectureImportKind;
import ch.admin.bit.jeap.doc.domain.architecture.imports.ArchitectureImportState;
import ch.admin.bit.jeap.doc.domain.architecture.imports.ArchitectureSnapshot;
import ch.admin.bit.jeap.doc.domain.architecture.imports.MessageVersionRef;
import ch.admin.bit.jeap.doc.domain.architecture.view.ReactionDocumentation;
import ch.admin.bit.jeap.doc.domain.custom.CustomDocumentation;
import ch.admin.bit.jeap.doc.domain.custom.CustomProperties;
import ch.admin.bit.jeap.doc.domain.port.ArchitectureArtifactContent;
import ch.admin.bit.jeap.doc.domain.port.ArchitectureArtifactRepository;
import ch.admin.bit.jeap.doc.domain.port.ArchitectureImportRepository;
import ch.admin.bit.jeap.doc.domain.port.ArchitectureModelSource;
import ch.admin.bit.jeap.doc.domain.port.BuildMetrics;
import ch.admin.bit.jeap.doc.domain.port.BuiltSite;
import ch.admin.bit.jeap.doc.domain.port.DisplayReads;
import ch.admin.bit.jeap.doc.domain.port.DocumentationBuildRepository;
import ch.admin.bit.jeap.doc.domain.port.DocumentationStatus;
import ch.admin.bit.jeap.doc.domain.port.MessageSchemaRepository;
import ch.admin.bit.jeap.doc.domain.port.PartPublication;
import ch.admin.bit.jeap.doc.domain.port.PublishedPart;
import ch.admin.bit.jeap.doc.domain.port.SitePublicationStorage;
import ch.admin.bit.jeap.doc.domain.template.DocumentationPaths;
import ch.admin.bit.jeap.doc.domain.template.DiagramLimits;
import ch.admin.bit.jeap.doc.domain.template.GenerationContext;
import ch.admin.bit.jeap.doc.domain.template.ReactionViews;
import ch.admin.bit.jeap.doc.domain.template.StructureTemplate;
import ch.admin.bit.jeap.doc.domain.template.StructureTemplates;
import ch.admin.bit.jeap.doc.domain.template.SystemDocumentation;
import ch.admin.bit.jeap.doc.domain.upload.UploadProperties;
import ch.admin.bit.jeap.doc.markdown.Markdown;
import ch.admin.bit.jeap.doc.markdown.MarkdownWriter;
import ch.admin.bit.jeap.doc.markdown.Md;
import ch.admin.bit.jeap.doc.sitegenerator.AboutThisDocumentation;
import ch.admin.bit.jeap.doc.sitegenerator.BuildWorkspaces;
import ch.admin.bit.jeap.doc.sitegenerator.DocusaurusSiteBuilder;
import ch.admin.bit.jeap.doc.sitegenerator.GenerationFingerprint;
import ch.admin.bit.jeap.doc.sitegenerator.EnvironmentModel;
import ch.admin.bit.jeap.doc.sitegenerator.GeneratorProperties;
import ch.admin.bit.jeap.doc.sitegenerator.NodeProcess;
import ch.admin.bit.jeap.doc.sitegenerator.ReactionNetworkFiles;
import ch.admin.bit.jeap.doc.sitegenerator.SiteSources;
import ch.admin.bit.jeap.doc.sitegenerator.SiteTemplate;
import ch.admin.bit.jeap.doc.sitegenerator.SiteUrls;
import ch.admin.bit.jeap.doc.sitegenerator.StaticSiteWriter;
import ch.admin.bit.jeap.doc.sitegenerator.SystemDocumentationWriter;
import ch.admin.bit.jeap.doc.sitegenerator.SystemPages;
import ch.admin.bit.jeap.doc.sitegenerator.WrittenContent;
import ch.admin.bit.jeap.doc.template.arc42.Arc42Template;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Route.FulfillOptions;
import com.microsoft.playwright.TimeoutError;
import com.microsoft.playwright.options.AriaRole;
import com.microsoft.playwright.options.MouseButton;
import lombok.extern.slf4j.Slf4j;
import org.assertj.core.api.Assertions;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.DefaultResourceLoader;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.util.FileSystemUtils;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.reflect.Proxy;
import java.math.BigDecimal;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.SortedSet;
import java.util.TreeSet;
import java.util.stream.Stream;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Drives a real browser over the documentation site, as it is served by the running service.
 * <p>
 * The site template is a React application, and everything else in this repository asserts the markup a build
 * produced rather than what that application does with it. These tests execute it - and they do so against the
 * service rather than against the build output directly, because the two are only the same until a header gets
 * in the way. The Content-Security-Policy the service sends applies to every path of a site and is what would
 * silently stop the diagrams or the colour mode from working; a suite serving the files itself
 * would send none and be green regardless.
 * <p>
 * <p>
 * The site is a fixture: it is built once for the whole test JVM, with the pages these tests need and no
 * architecture model behind it. A landscape that changes is {@link LandscapeChainIT}.
 */
@Slf4j
public abstract class SiteBrowserTestBase extends BrowserTestBase {

    /** A page that exists in every environment, so that switching environment has somewhere to land. */
    protected static final String GUIDE_ROUTE = "guide";

    /**
     * A page in the shape a generated site really has: inside a system, inside a <b>numbered</b> chapter
     * folder, inside a component's own tree.
     * <p>
     * <b>The numbers are the point.</b> Docusaurus serves a folder called {@code 5-building-block-view} at
     * {@code building-block-view}, so a page's route is not its path - and a search index that took one for
     * the other offered a dead link for every generated chapter of a real site while every test here stayed
     * green, because this fixture had no numbered folder in it.
     */
    protected static final String SYSTEM = "orders";
    protected static final String COMPONENT = "orders-intake";
    /** Where that page is written, below an environment tree. */
    protected static final String COMPONENT_PAGE_PATH =
            "systems/" + SYSTEM + "/system-architecture/5-building-block-view/components/" + COMPONENT
            + "/component-architecture/6-runtime-view";
    /** And where the site serves it: every number gone. */
    protected static final String COMPONENT_PAGE_ROUTE =
            "systems/" + SYSTEM + "/system-architecture/building-block-view/components/" + COMPONENT
            + "/component-architecture/runtime-view";
    /** A word that occurs on that page and nowhere else, so a search for it can only find it. */
    protected static final String COMPONENT_PAGE_WORD = "backpressure";

    /**
     * The system whose runtime views this suite draws - a second one, so that the hand-written page above and
     * the generated tree below never write the same file.
     * <p>
     * <b>These pages are generated by the real structure template</b>, from a model and a reaction graph,
     * rather than written by hand like the one above. The {@code ReactionViewer*BrowserIT} classes drive the viewer
     * rendered from the generated entry metadata and published snapshot, alongside the generated table.
     */
    protected static final String REACTING_SYSTEM = "shipping";
    protected static final String REACTING_COMPONENT = "shipping-dispatch";
    protected static final String REACTING_MESSAGE = "orders-payment-accepted-event";

    /** The three routes the runtime views are served at, below an environment tree. */
    protected static final String SYSTEM_REACTIONS_ROUTE =
            "systems/" + REACTING_SYSTEM + "/system-architecture/runtime-view/system-reactions";
    protected static final String COMPONENT_REACTIONS_ROUTE =
            "systems/" + REACTING_SYSTEM + "/system-architecture/building-block-view/components/"
            + REACTING_COMPONENT + "/component-architecture/runtime-view/component-reactions";
    protected static final String MESSAGE_REACTIONS_ROUTE =
            "systems/" + REACTING_SYSTEM + "/system-architecture/building-block-view/events/"
            + REACTING_MESSAGE;

    /** The observer's id of the reaction these pages draw. */
    protected static final long REACTION_ID = 4242;

    /** A component that reacts to one message three times, which is what a cluster is drawn for. */
    protected static final String BUSY_COMPONENT = "shipping-label-printer";

    /** A system whose message this one answers - drawn as another system's, and linked, because it has pages. */
    protected static final String OTHER_SYSTEM = "billing";

    /** And its component, which reacts to a message of the first system - so the two graphs point at each other. */
    protected static final String OTHER_COMPONENT = "billing-settlement";

    /** The reaction of that component, which a link from the other system's graph focuses. */
    protected static final long OTHER_REACTION_ID = 5150;

    /** The message the second system publishes, whose page draws what answered it. */
    protected static final String OTHER_MESSAGE = "billing-settled-event";

    /** A message no landscape documents: drawn, and deliberately not a link. */
    protected static final String UNDOCUMENTED_MESSAGE = "LegacyWarehouseSyncEvent";

    /** A component this landscape does not document, for the same reason. */
    protected static final String UNDOCUMENTED_COMPONENT = "warehouse-legacy-worker";

    /** The variant of the message type whose page draws two diagrams. */
    protected static final String VARIANT = "express";

    /**
     * The observer's id of that variant's message node. A link into a message page addresses the node of the
     * variant it came from, and the variant's diagram is not the first one on the page - so this is the id
     * that says whether the link landed on the right of two.
     */
    protected static final long VARIANT_MESSAGE_ID = 9;

    /** How many further reactions the system's graph carries, so that it is one nobody reads at a glance. */
    protected static final int WIDE_REACTIONS = 30;

    protected static final Instant GENERATED_AT = Instant.parse("2026-08-26T10:15:30Z");

    /**
     * A system of its own for the tests that change what the imports stored, so that what they change is on no
     * page a test only reads. Its landing page is all it has.
     */
    protected static final String CHANGING_SYSTEM = "returns";
    protected static final String CHANGING_COMPONENT = "returns-intake";

    /**
     * The site the deployment excerpts link into. Generated once per JVM, by {@link ImportedData},
     * and only for the classes that open it.
     */
    protected static final String DEPLOYMENT_SITE = "deployments";

    /** The site the governance excerpts link into: configured so that they are answered, and never generated. */
    protected static final String GOVERNANCE_SITE = "scores";

    /** What the {@code instance} column of these builds says, so that a row is recognisable in the database. */
    private static final String INSTANCE = "browser-test";

    /**
     * Where the site generator's dependencies are installed by this module's build - the same {@code npm ci}
     * over the same lockfile an instance's image runs. See the pom.
     */
    private static final Path NODE_MODULES = Path.of("target/site-install/node_modules").toAbsolutePath();

    /**
     * The site is built and uploaded once for the whole test JVM - a Docusaurus build is around three quarters
     * of a minute, and it is read-only for every test here. What is recorded per test is only the row that
     * makes it the current one; see {@link #serveThisSuitesSite()}.
     */
    private static String publishedPrefix;

    /**
     * The class the prefix above was published for. The hook this suite overrides runs before every
     * <b>test</b>, and the copy is the whole built site - so without this the fixture would be published
     * again per test method rather than per class, for a risk that only exists between classes.
     */
    private static Class<?> publishedFor;

    /** What the build produced, kept so that the row can be written again without building anything. */
    private static BuiltSite builtSite;

    /** Static, because what it guards is - two test classes are two instances sharing these fields. */
    private static final Object BUILDING = new Object();

    @Autowired
    private SiteUrls urls;

    /** The schedules the service runs, which the page describing the documentation prints and fills in. */
    @Autowired
    private BuildProperties buildProperties;

    @Autowired
    private UploadProperties uploadProperties;

    @Autowired
    private CustomProperties customProperties;

    @Autowired
    private DocumentationSites sites;

    @Autowired
    private SitePublicationStorage publication;

    @Autowired
    private DocumentationBuildRepository builds;

    /**
     * How the site is cut into parts - asked rather than assumed, because what it answers depends on the
     * architecture model in the database this module's classes share. See
     * {@link #serveEveryPartOfItFromThisBuildToo}.
     */
    @Autowired
    private SitePartition partition;

    /**
     * A site that shows the deployment log and one that shows the governance data, both read from services
     * nothing here calls: the imports are switched off, and what they store is stored by the classes that need
     * it. Without such sites the excerpts on the architecture pages answer nothing at all, because nothing may
     * be read below {@code /ui-api} that no open site shows.
     * <p>
     * Declared here, for every class on this fixture, so that they share one context.
     */
    @DynamicPropertySource
    static void sitesTheExcerptsLinkInto(DynamicPropertyRegistry registry) {
        registry.add("jeap.doc.sites." + DEPLOYMENT_SITE + ".title", () -> "Deployments");
        registry.add("jeap.doc.sites." + DEPLOYMENT_SITE + ".per-environment", () -> "false");
        registry.add("jeap.doc.sites." + DEPLOYMENT_SITE + ".content", () -> "deployment-log");
        registry.add("jeap.doc.sites." + DEPLOYMENT_SITE + ".publish-on-upload", () -> "false");
        registry.add("jeap.doc.deploymentlog.url", () -> "http://localhost:9/deploymentlog");
        registry.add("jeap.doc.deploymentlog.client-registration", () -> "upstream");
        registry.add("jeap.doc.deploymentlog.import.cron", () -> "-");
        registry.add("jeap.doc.deploymentlog.import.full-cron", () -> "-");

        registry.add("jeap.doc.sites." + GOVERNANCE_SITE + ".title", () -> "Governance");
        registry.add("jeap.doc.sites." + GOVERNANCE_SITE + ".per-environment", () -> "false");
        registry.add("jeap.doc.sites." + GOVERNANCE_SITE + ".content", () -> "governance");
        registry.add("jeap.doc.sites." + GOVERNANCE_SITE + ".publish-on-upload", () -> "false");
        registry.add("jeap.doc.governance.url", () -> "http://localhost:9/governance");
        registry.add("jeap.doc.governance.client-registration", () -> "upstream");
        registry.add("jeap.doc.governance.import.cron", () -> "-");

        registry.add("spring.security.oauth2.client.registration.upstream.client-id", () -> "jme-doc-service");
        registry.add("spring.security.oauth2.client.registration.upstream.client-secret", () -> "secret");
        registry.add("spring.security.oauth2.client.registration.upstream.authorization-grant-type",
                () -> "client_credentials");
        registry.add("spring.security.oauth2.client.registration.upstream.provider", () -> "upstream");
        registry.add("spring.security.oauth2.client.provider.upstream.token-uri",
                () -> "http://localhost/auth/realms/test/protocol/openid-connect/token");
    }

    /**
     * The environments of the default site, as the service is configured for these tests.
     */
    protected List<SiteEnvironment> environments() {
        return defaultSite().environments();
    }

    protected Site defaultSite() {
        return sites.find(Site.DEFAULT_SITE).orElseThrow();
    }

    /**
     * Makes the site this suite generated the one the service serves, building and uploading it the first time.
     * <p>
     * The rows are written per test rather than once, because <b>the newest successful build is the published
     * one</b> and the other integration tests of this module publish sites of their own for the same site id.
     * Nothing orders the test classes, so a suite that published once would be driving another test's four
     * fixture files as soon as one of them happened to run in between.
     * <p>
     * <b>And the objects with them, once per class.</b> Pointing new rows at the prefix this suite published
     * once is only safe while that prefix is still there - and it is not: a build of this site by any other
     * class supersedes it, and the runner removes what it superseded. The site is generated once, which is
     * what costs the minute; publishing it again for each class costs a copy, and no more than that -
     * {@link #prepareWhatIsServed()} is called before every test.
     * <p>
     * The service's own {@link SiteUrls} is used to build rather than a second one assembled here: the site
     * carries the base URL it was built for into every asset path it emits, and a copy of that reasoning in the
     * test is how the two drift apart without anything saying so.
     */
    @Override
    protected void prepareWhatIsServed() {
        serveThisSuitesSite();
    }

    private void serveThisSuitesSite() {
        Site site = defaultSite();
        synchronized (BUILDING) {
            if (builtSite == null) {
                builtSite = buildTheSite(site);
            }
            if (getClass().equals(publishedFor)) {
                // Already this class's own publication, and nothing between two of its tests can have taken
                // it: the classes of this module run one after another.
                return;
            }
            // The objects too, and not only the rows. A build of this site by another class - the runner
            // picks up every part that is owed one, whichever class asked - publishes a newer prefix and
            // removes the superseded one, which is this fixture: 'Removed the published site under
            // default/284 (263 files)'. So each class publishes the site it built again, under its own
            // prefix, and nothing it drives can be served by a prefix somebody else has taken away.
            DocumentationBuild own = builds.start(PartKey.shellOf(site.id()),
                    BuildTrigger.IMPORT, INSTANCE, Instant.now(), null);
            publishedPrefix = site.id() + "/" + own.id();
            publication.publish(new PartPublication(publishedPrefix,
                    SharedAssets.prefixOf(site.id())),
                    builtSite.directory());
            recordAsPublished(own);
            serveEveryPartOfItFromThisBuildToo(site);
            publishedFor = getClass();
        }
    }

    /**
     * <b>One build, and it has to answer for every part of the site.</b> This suite builds the whole site as a
     * single part and publishes it as the shell - and the shell only answers for what no other part claims. A
     * part per system is claimed as soon as the architecture model of any environment knows that system, and
     * the model lives in the database the classes of this module share: a class that imported one leaves a
     * {@code system-orders} part behind whose own publication then answers every {@code /systems/orders/}
     * path of this fixture. Nothing fails - the other publication is a real site - so what a test drives is
     * quietly somebody else's page, which is how a suite goes green on a page it did not write.
     * <p>
     * So this build is recorded as the publication of every part there is: the parts the partition cuts the
     * site into now, and the ones something has published for it, which are not always the same set. All of
     * them point at the one prefix, so whichever part owns a path, the file served is this suite's.
     */
    private void serveEveryPartOfItFromThisBuildToo(Site site) {
        for (String part : otherPartsOf(site)) {
            recordAsPublished(builds.start(PartKey.of(site.id(), part),
                    BuildTrigger.IMPORT, INSTANCE, Instant.now(), null));
        }
    }

    /** Every part of the site but the shell, which is published above. */
    private SortedSet<String> otherPartsOf(Site site) {
        SortedSet<String> parts = new TreeSet<>();
        partition.partsOf(site).stream().map(SitePart::id).forEach(parts::add);
        builds.publishedPartsOf(site.id()).stream().map(PublishedPart::part).forEach(parts::add);
        parts.remove(SitePart.SHELL);
        return parts;
    }

    private void recordAsPublished(DocumentationBuild build) {
        builds.succeeded(build.id(), publishedPrefix, builtSite.pageCount(), builtSite.sizeInBytes(),
                builtSite.docusaurusMillis(), "digest-of-the-suites-site", Instant.now());
    }


    private ReactionNetworkFiles reactionNetworkFiles() {
        var networks = mock(ReactionNetworkPublication.class);
        when(networks.read(anyString())).thenReturn(Optional.of(reactionSnapshot()));
        return new ReactionNetworkFiles(networks) {
            @Override
            public void write(Site site, SitePart part, Path content,
                              Map<String, Optional<PublishedReactions>> snapshots,
                              Map<String, EnvironmentModel> ignored) throws IOException {
                // This suite writes its pages below; publish their destinations from the same fixture model.
                var models = new HashMap<String, EnvironmentModel>();
                for (var environment : site.environments()) {
                    var model = reactingModel();
                    var context = new GenerationContext(model, environment.id(), null, GENERATED_AT, GENERATED_AT,
                            new DiagramLimits(100, 4, 40, 100, 200, 40, 20, 1000),
                            urls.baseUrl(site) + (environment.main() ? "" : environment.id() + "/"));
                    var links = new Arc42Template().reactionDocumentationLinks(
                            new ReactionDocumentation(reactionSnapshot(), model).destinations(), context);
                    models.put(environment.id(), new EnvironmentModel(
                            List.of(), 0, 0, 0, GENERATED_AT, links));
                }
                super.write(site, part, content, snapshots, models);
            }
        };
    }

    private static PublishedReactions reactionSnapshot() {
        var interfaces = new ArrayList<ObservedInterface>();
        var reactions = new ArrayList<ObservedReaction>();
        var triggers = new ArrayList<ObservedTrigger>();
        var actions = new ArrayList<ObservedAction>();
        var ownership = new ArrayList<PublishedReactions.Ownership>();
        var messages = new HashMap<String, Identity>();
        interfaces.add(new ObservedMessage(new Identity("INTERFACE", "9007199254740993"), "OrderCreatedEvent", "priority"));
        addObservations(systemGraph(), REACTING_SYSTEM, interfaces, reactions, triggers, actions, ownership, messages);
        addObservations(otherSystemGraph(), OTHER_SYSTEM, interfaces, reactions, triggers, actions, ownership, messages);
        var http = new ObservedHttpOperation(new Identity("INTERFACE", "rest-test"), "http_request",
                "shipping-dispatch.GET./shipments", REACTING_COMPONENT, "GET", "/shipments");
        interfaces.add(http);
        actions.add(new ObservedAction(new Identity("REACTION", Long.toString(REACTION_ID)), http.identity()));
        var observations = new ObservedReactions("observer-v2", interfaces, reactions, triggers, actions, List.of());
        return new PublishedReactions(observations, Instant.parse("2026-10-29T08:00:00Z"), ownership, List.of(
                new PublishedReactions.MessageOwnership("OrdersPaymentAcceptedEvent", REACTING_SYSTEM),
                new PublishedReactions.MessageOwnership("ShippingDispatchedEvent", REACTING_SYSTEM),
                new PublishedReactions.MessageOwnership("BillingSettledEvent", OTHER_SYSTEM)), true);
    }

    private static void addObservations(ObservedReactions source, String system,
                                         List<ObservedInterface> interfaces, List<ObservedReaction> reactions,
                                         List<ObservedTrigger> triggers, List<ObservedAction> actions,
                                         List<PublishedReactions.Ownership> ownership, Map<String, Identity> messages) {
        Map<Identity, Identity> messageIds = new HashMap<>();
        for (ObservedMessage message : source.messages()) {
            String key = message.messageType() + "/" + Objects.toString(message.variant(), "");
            var identity = messages.computeIfAbsent(key, ignored -> {
                interfaces.add(message);
                return message.identity();
            });
            messageIds.put(message.identity(), identity);
        }
        source.reactions().forEach(reaction -> reactions.add(new ObservedReaction(reaction.identity(), system,
                reaction.component(), reaction.median(), reaction.status(), reaction.reactionModelVersion(),
                reaction.unidentifiedActionsRatio(), reaction.groupKey(), reaction.lastObserved())));
        source.reactions().forEach(reaction -> ownership.add(new PublishedReactions.Ownership(reaction.identity(), system, reaction.component())));
        source.triggers().forEach(trigger -> triggers.add(new ObservedTrigger(messageIds.get(trigger.interfaceId()), trigger.reactionId())));
        source.actions().forEach(action -> actions.add(new ObservedAction(action.reactionId(), messageIds.get(action.interfaceId()))));
    }

    /** Scroll and wait together: rendering may replace the diagram while it enters the viewport. */
    protected void showReactionViewer(int index) {
        showReactionViewer(page, index);
    }

    protected void showReactionViewer(Page document, int index) {
        document.waitForFunction("""
                index => {
                    const viewer = document.querySelectorAll('section[aria-label="Reaction chains"]')[index];
                    if (!viewer) return false;
                    viewer.scrollIntoView({block: 'start'});
                    return Boolean(viewer.querySelector('canvas'));
                }
                """, index);
    }

    // What the ReactionViewer*BrowserIT classes share. They drive the React viewer over the real published JSON
    // under the service's CSP; the rules behind it are tested in jeap-doc-site/src/test/js. Here rather than in a
    // superclass of their own: one more level in the class hierarchy changes the context cache key, so a
    // superclass would start a Spring context of its own.
    static final List<String> TOOLBAR_BUTTONS = List.of("Back", "Reset view", "Share link", "Download PNG",
            "Show source", "Zoom out", "Zoom in", "Fit all", "Show minimap", "Fullscreen");

    void awaitSearchHighlight(String key) {
        page.waitForFunction("""
                key => {
                    const cy = document.querySelector('div[aria-label^="Reaction graph."]')?._cyreg?.cy;
                    const node = cy?.nodes().filter(node => node.data('identity')?.key === key).first();
                    if (!node?.length || !node.hasClass('newlyExpanded')) return false;
                    const point = node.renderedPosition();
                    return Math.abs(point.x - cy.width() / 2) < 5 && Math.abs(point.y - cy.height() / 2) < 5;
                }
                """, key);
    }

    void assertLiveAndFallbackTablesMatchThePublishedSystem() {
        showExpandedReactionViewer(0);
        assertThat(page.locator("table[data-reaction-table='live']")).isVisible();
        Object comparison = page.evaluate("""
                async () => {
                    const payload = await (await fetch('/reaction-graph.json')).json();
                    const owners = new Map(payload.ownership.map(owner => [JSON.stringify(owner.reaction), owner]));
                    const published = payload.graph.nodes.filter(node => node.reaction
                        && owners.get(JSON.stringify(node.identity))?.system === 'shipping')
                        .map(node => `${node.reaction.component}:${node.reaction.median}`).sort();
                    const table = [...document.querySelectorAll('table[data-reaction-table="live"] tbody tr')]
                        .map(row => `${row.cells[1].textContent.trim()}:${row.cells[3].textContent.trim()}`).sort();
                    const fallback = [...document.querySelectorAll('.jeapReactionTableFallback table tbody tr')]
                        .map(row => `${row.cells[1].textContent.trim()}:${row.cells[3].textContent.trim()}`).sort();
                    return {published, table, fallback};
                }
                """);
        @SuppressWarnings("unchecked")
        var result = (Map<String, Object>) comparison;
        Assertions.assertThat((List<?>) result.get("published")).isNotEmpty();
        Assertions.assertThat(result)
                .containsEntry("published", result.get("table"))
                .containsEntry("published", result.get("fallback"));
    }

    /** Exactly these icon buttons: no extra control, such as a path view or a manual expansion fit, appears. */
    void assertToolbarButtons(Locator viewer) {
        var buttons = viewer.getByRole(AriaRole.GROUP, new Locator.GetByRoleOptions()
                .setName("Graph view").setExact(true)).locator("button");
        assertThat(buttons).hasCount(TOOLBAR_BUTTONS.size());
        Assertions.assertThat(buttons.evaluateAll("buttons => buttons.map(button => button.getAttribute('aria-label'))"))
                .isEqualTo(TOOLBAR_BUTTONS);
    }

    /** A non-main environment with observed reactions; the fixture runs no reaction observer for {@code abn}. */
    String reactingEnvironmentPrefix() {
        return environments().stream().filter(environment -> !environment.main() && !environment.id().equals("abn"))
                .findFirst().orElseThrow().routePrefix();
    }

    void assertPublishedLinksResolve(HttpClient http) throws IOException, InterruptedException {
        var payload = JsonMapper.builder().build().readTree(http.send(HttpRequest.newBuilder(
                URI.create(url("/reaction-graph.json"))).build(), HttpResponse.BodyHandlers.ofString()).body());
        Set<String> targets = new LinkedHashSet<>();
        for (String kind : List.of("componentLinks", "interfaceLinks")) {
            for (var link : payload.path("documentation").path(kind)) targets.add(link.path("href").asString());
        }
        Assertions.assertThat(targets)
                .anyMatch(target -> target.contains("/systems/" + REACTING_SYSTEM + "/"))
                .anyMatch(target -> target.contains("/systems/" + OTHER_SYSTEM + "/"))
                .anyMatch(target -> target.contains("component-reactions"))
                .anyMatch(target -> target.contains("/events/"))
                .noneMatch(target -> target.contains("/components/" + UNDOCUMENTED_COMPONENT + "/"));
        for (String target : targets) {
            Assertions.assertThat(http.send(HttpRequest.newBuilder(URI.create(url(target))).build(),
                    HttpResponse.BodyHandlers.discarding()).statusCode()).describedAs("published destination %s", target)
                    .isEqualTo(200);
        }
    }

    void assertWheelZoomOutKeepsViewport(Locator canvas) {
        Object before = canvas.evaluate("el => ({zoom: el._cyreg.cy.zoom(), pan: el._cyreg.cy.pan()})");
        wheelOverGraph(canvas, 200);
        Assertions.assertThat(canvas.evaluate("el => ({zoom: el._cyreg.cy.zoom(), pan: el._cyreg.cy.pan()})")).isEqualTo(before);
    }

    void wheelOverGraph(Locator canvas, double delta) {
        canvas.hover();
        page.waitForFunction("() => !document.querySelector('div[aria-label^=\"Reaction graph.\"]')?._cyreg?.cy.renderer().scrollingPage");
        canvas.evaluate("el => { window.wheelHandled = false; el._cyreg.cy.one('scrollzoom', () => { window.wheelHandled = true; }); }");
        page.mouse().wheel(0, delta);
        page.waitForFunction("() => window.wheelHandled === true");
    }

    void openInterfaceMenu(Locator viewer, String label) {
        viewer.getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Fit all")).click();
        var canvas = viewer.locator("div[aria-label^='Reaction graph.']");
        var position = (Map<?, ?>) canvas.evaluate("""
                (element, label) => element._cyreg.cy.nodes().filter(node => node.data('label') === label).first().renderedPosition()
                """, label);
        double x = ((Number) position.get("x")).doubleValue(), y = ((Number) position.get("y")).doubleValue();
        canvas.hover(new Locator.HoverOptions().setPosition(x, y));
        assertThat(viewer.getByRole(AriaRole.TOOLTIP)).hasCount(0);
        viewer.getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Fit all")).hover();
        assertThat(viewer.getByRole(AriaRole.TOOLTIP)).hasCount(0);
        canvas.click(new Locator.ClickOptions().setButton(MouseButton.RIGHT).setPosition(x, y));
        assertThat(viewer.getByRole(AriaRole.MENU)).isVisible();
        assertThat(viewer.getByRole(AriaRole.TOOLTIP)).hasCount(0);
        assertThat(viewer.locator(":scope > p")).hasCount(0);
    }

    static int pngLegendTop(BufferedImage png) {
        for (int y = 0; y < png.getHeight(); y++) {
            if (png.getRGB(0, y) == 0xffebedf0) return y;
        }
        throw new AssertionError("Missing legend divider in the PNG");
    }

    static void assertPngColor(BufferedImage png, int color, int top, int bottom) {
        for (int y = top; y < bottom; y++) {
            for (int x = 0; x < png.getWidth(); x++) {
                if (png.getRGB(x, y) == (0xff000000 | color)) return;
            }
        }
        Assertions.fail("Missing PNG colour #%06x between rows %d and %d", color, top, bottom);
    }

    void assertNoPins(Locator viewer) {
        Assertions.assertThat(viewer.locator("div[aria-label^='Reaction graph.']")
                .evaluate("el => el._cyreg.cy.nodes('[?pinned]').length")).isEqualTo(0);
        assertThat(viewer.getByLabel("Legend", new Locator.GetByLabelOptions().setExact(true)))
                .not().containsText("Pinned");
    }

    Object actionPosition(Locator viewer, String id) {
        return viewer.locator("div[aria-label^='Reaction graph.']").evaluate("""
                (el, id) => {
                    const cy = el._cyreg.cy;
                    return {point: cy.getElementById(id).renderedPosition(), zoom: cy.zoom()};
                }
                """, id);
    }

    void awaitExpansionPosition(String id, Object before) {
        page.waitForFunction("""
                ({id, before}) => {
                    const cy = document.querySelector('div[aria-label^="Reaction graph."]')?._cyreg?.cy;
                    if (!cy || cy.animated() || !cy.getElementById(id).length) return false;
                    const point = cy.getElementById(id).renderedPosition();
                    return point.x >= 0 && point.x <= cy.width() && point.y >= 0 && point.y <= cy.height()
                        && cy.zoom() > 0 && cy.zoom() <= before.zoom + 0.001;
                }
                """, Map.of("id", id, "before", before));
    }

    void awaitActionPosition(String id, Object before) {
        page.waitForFunction("""
                ({id, before}) => {
                    const cy = document.querySelector('div[aria-label^="Reaction graph."]')?._cyreg?.cy;
                    if (!cy || !cy.getElementById(id).length) return false;
                    const point = cy.getElementById(id).renderedPosition();
                    return Math.abs(point.x - before.point.x) < 2 && Math.abs(point.y - before.point.y) < 2
                        && Math.abs(cy.zoom() - before.zoom) < 0.001;
                }
                """, Map.of("id", id, "before", before));
    }

    void menuAction(Locator viewer, String name) {
        viewer.getByRole(AriaRole.MENUITEM, new Locator.GetByRoleOptions()
                .setName(name).setExact(true)).click();
    }

    void openFixtureInterfaceMenu(Locator viewer, String name) {
        viewer.getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Fit all")).click();
        clickGraphNode(viewer, "[\"INTERFACE\",\"" + name + "\"]", true);
        assertThat(viewer.getByRole(AriaRole.MENU)).isVisible();
    }

    void clickGraphNode(Locator viewer, String id, boolean contextMenu) {
        var canvas = viewer.locator("div[aria-label^='Reaction graph.']");
        // Finish scrolling before resolving the renderer's click coordinates.
        canvas.scrollIntoViewIfNeeded();
        var position = (Map<?, ?>) canvas.evaluate("""
                async (el, id) => {
                    await new Promise(resolve => requestAnimationFrame(() => requestAnimationFrame(resolve)));
                    delete el.dataset.clickedNode;
                    el._cyreg.cy.one('tapstart cxttap', 'node', event => { el.dataset.clickedNode = event.target.id(); });
                    return el._cyreg.cy.getElementById(id).renderedPosition();
                }
                """, id);
        canvas.click(new Locator.ClickOptions()
                .setButton(contextMenu ? MouseButton.RIGHT : MouseButton.LEFT)
                .setPosition(((Number) position.get("x")).doubleValue(), ((Number) position.get("y")).doubleValue()));
        assertThat(canvas).hasAttribute("data-clicked-node", id);
    }

    void awaitPinned(String key) {
        page.waitForFunction("""
                key => [...document.querySelectorAll('div[aria-label^="Reaction graph."]')]
                    .some(el => el._cyreg?.cy.nodes().some(n => n.data('identity')?.key === key && n.data('pinned')))
                """, key);
    }

    void awaitGraphKeys(List<String> keys, boolean present) {
        page.waitForFunction("""
                args => {
                    const cy = document.querySelector('div[aria-label^="Reaction graph."]')?._cyreg?.cy;
                    return cy && args.keys.every(key => cy.nodes().some(n => n.data('identity')?.key === key) === args.present);
                }
                """, Map.of("keys", keys, "present", present));
    }

    /** Chains A-r1-B-r2-C and D-r4-E, an unconnected reaction r3, and a superseded reaction "old" from A to C. */
    void installVisibilityFixture() {
        page.route("**/reaction-graph.json", route -> {
            var response = route.fetch();
            var mapper = JsonMapper.builder().build();
            var payload = (ObjectNode) mapper.readTree(response.text());
            payload.putArray("ownership");
            var graph = payload.putObject("graph");
            var nodes = graph.putArray("nodes");
            for (String name : List.of("A", "B", "C", "D", "E")) {
                var node = nodes.addObject();
                node.putObject("identity").put("nodeType", "INTERFACE").put("key", name);
                node.put("nodeType", "MESSAGE");
                node.putObject("interfaceDetails").putObject("message").put("messageType", name).put("variant", "");
            }
            for (String name : List.of("r1", "r2", "r3", "r4", "old")) {
                var node = nodes.addObject();
                node.putObject("identity").put("nodeType", "REACTION").put("key", name);
                node.put("nodeType", "REACTION");
                node.putObject("reaction").put("system", "shipping").put("component", "shipping-dispatch")
                        .put("median", 10).put("status", name.equals("old") ? "SUPERSEDED" : "ACTIVE").put("groupKey", name);
            }
            var edges = graph.putArray("edges");
            for (String[] flow : new String[][]{{"A", "r1", "B"}, {"B", "r2", "C"}, {"D", "r4", "E"}, {"A", "old", "C"}}) {
                addFixtureEdge(edges, flow[0], flow[1], "TRIGGER");
                addFixtureEdge(edges, flow[1], flow[2], "ACTION");
            }
            var predecessor = edges.addObject().put("edgeType", "PREDECESSOR");
            predecessor.putObject("source").put("nodeType", "REACTION").put("key", "r1");
            predecessor.putObject("target").put("nodeType", "REACTION").put("key", "old");
            route.fulfill(new FulfillOptions().setResponse(response).setBody(mapper.writeValueAsString(payload)));
        });
    }

    void addFixtureEdge(ArrayNode edges, String source, String target, String type) {
        var edge = edges.addObject().put("edgeType", type);
        edge.putObject("source").put("nodeType", type.equals("ACTION") ? "REACTION" : "INTERFACE").put("key", source);
        edge.putObject("target").put("nodeType", type.equals("TRIGGER") ? "REACTION" : "INTERFACE").put("key", target);
    }

    int assertNoRepeatedScrollAfterAddressUpdate(Page document, Locator viewer) {
        int scrolls = ((Number) document.evaluate("window.reactionPageScrolls")).intValue();
        String previousAddress = document.url();
        document.evaluate("window.reactionTestScrollTo(0, 0)");
        viewer.locator("div[aria-label^='Reaction graph.']")
                .evaluate("element => { element._cyreg.cy.panBy({x: 40, y: 30}); }");
        // Wait for the debounced address publication and its render frames, not an elapsed interval.
        document.waitForURL(address -> !address.equals(previousAddress));
        document.evaluate("() => new Promise(resolve => requestAnimationFrame(() => requestAnimationFrame(resolve)))");
        Assertions.assertThat(document.evaluate("window.reactionPageScrolls")).isEqualTo(scrolls);
        Assertions.assertThat(((Number) document.evaluate("window.scrollY")).doubleValue()).isZero();
        return scrolls;
    }

    String sharedLink(Locator viewer) {
        viewer.getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Share link").setExact(true)).click();
        var link = viewer.getByRole(AriaRole.TEXTBOX, new Locator.GetByRoleOptions().setName("Shared view link").setExact(true));
        assertThat(link).isVisible();
        String address = link.inputValue();
        Assertions.assertThat(URI.create(address).getRawFragment()).startsWith("reaction-view=d1.");
        Assertions.assertThat(page.url()).isEqualTo(address);
        return address;
    }

    void awaitAutomaticLink(int steps, String variant) {
        awaitAutomaticLink(page, steps, variant);
    }

    void awaitAutomaticLink(Page document, int steps, String variant) {
        var expected = new HashMap<String, Object>();
        expected.put("steps", steps);
        if (variant != null) expected.put("variant", variant);
        document.waitForCondition(() -> Boolean.TRUE.equals(document.evaluate("""
                async expected => {
                    const prefix = '#reaction-view=d1.', hash = location.hash;
                    if (!hash.startsWith(prefix)) return false;
                    try {
                        const binary = atob(hash.slice(prefix.length).replaceAll('-', '+').replaceAll('_', '/'));
                        const bytes = Uint8Array.from(binary, c => c.charCodeAt(0));
                        const stream = new Blob([bytes]).stream().pipeThrough(new DecompressionStream('deflate-raw'));
                        const state = JSON.parse(await new Response(stream).text());
                        return state.v === 2 && state.s.length === expected.steps
                            && (!('variant' in expected) || state.r[state.w].targets[0].identity.message[1] === expected.variant);
                    } catch { return false; }
                }
                """, expected)));
        String current = (String) document.evaluate("location.href");
        document.waitForURL(address -> address.equals(current));
    }

    static final String SEMANTIC_PROJECTION = """
            cy => JSON.stringify(cy.elements().map(element => element.data()).sort((a, b) => a.id.localeCompare(b.id)))
            """;

    Object presentationOf(Locator viewer) {
        return viewer.locator("div[aria-label^='Reaction graph.']").evaluate("""
                el => {
                    const cy = el._cyreg.cy;
                    return {zoom: cy.zoom(), pan: cy.pan(), width: cy.width(), height: cy.height(),
                        positions: cy.nodes(':childless').map(node => [node.id(), node.position()])};
                }
                """);
    }

    void awaitPresentation(Page document, int index, Object expected, boolean positions) {
        document.waitForFunction("""
                args => {
                    const cy = document.querySelectorAll('section[aria-label="Reaction chains"] div[aria-label^="Reaction graph."]')[args.index]?._cyreg?.cy;
                    const before = args.expected, close = (a, b) => Math.abs(a - b) < .001;
                    if (!cy || !close(cy.zoom(), before.zoom)) return false;
                    if (args.positions) {
                        return close(cy.pan('x'), before.pan.x) && close(cy.pan('y'), before.pan.y)
                            && before.positions.every(([id, point]) => {
                                const node = cy.getElementById(id);
                                return node.length && close(node.position('x'), point.x) && close(node.position('y'), point.y);
                            });
                    }
                    const centre = {x: (cy.width() / 2 - cy.pan('x')) / cy.zoom(),
                        y: (cy.height() / 2 - cy.pan('y')) / cy.zoom()};
                    return close(centre.x, (before.width / 2 - before.pan.x) / before.zoom)
                        && close(centre.y, (before.height / 2 - before.pan.y) / before.zoom);
                }
                """, Map.of("index", index, "expected", expected, "positions", positions));
    }

    String semanticProjection(Locator viewer) {
        return (String) viewer.locator("div[aria-label^='Reaction graph.']")
                .evaluate("element => (" + SEMANTIC_PROJECTION + ")(element._cyreg.cy)");
    }

    void awaitSemanticProjection(Page document, int index, String expected) {
        String projectionAt = """
                index => {
                    const viewer = document.querySelectorAll('section[aria-label="Reaction chains"]')[index];
                    const cy = viewer?.querySelector('div[aria-label^="Reaction graph."]')?._cyreg?.cy;
                    return cy && !cy.destroyed() ? (""" + SEMANTIC_PROJECTION + ")(cy) : null; }";
        try {
            document.waitForFunction("args => (" + projectionAt + ")(args.index) === args.expected",
                    Map.of("index", index, "expected", expected));
        } catch (TimeoutError error) {
            Assertions.assertThat(document.evaluate(projectionAt, index))
                    .as("Viewer %s semantic projection (null if not rendered)", index).isEqualTo(expected);
            throw error;
        }
    }

    void assertGraphFitted(Locator viewer) {
        var canvas = viewer.locator("div[aria-label^='Reaction graph.']");
        Assertions.assertThat(canvas.evaluate("""
                element => {
                    const cy = element._cyreg.cy, box = cy.elements().renderedBoundingBox();
                    return cy.zoom() <= 1 && box.x1 >= 0 && box.y1 >= 0
                        && box.x2 <= cy.width() && box.y2 <= cy.height();
                }
                """)).isEqualTo(true);
    }

    void openReactionMenu(Locator viewer, String reaction) {
        viewer.getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Fit all")).click();
        var canvas = viewer.locator("div[aria-label^='Reaction graph.']");
        var id = (String) canvas.evaluate("""
                (element, reaction) => element._cyreg.cy.nodes('[kind="reaction"]')
                    .filter(node => JSON.parse(node.id())[1] === reaction).first().id()
                """, reaction);
        clickGraphNode(viewer, id, true);
        assertThat(viewer.getByRole(AriaRole.MENU)).isVisible();
    }

    /** Tests about individual reaction nodes explicitly unfold the otherwise collapsed entry. */
    void showExpandedReactionViewer(int index) {
        showReactionViewer(index);
        var viewer = page.locator("section[aria-label='Reaction chains']").nth(index);
        @SuppressWarnings("unchecked")
        var groups = (List<String>) viewer.locator("div[aria-label^='Reaction graph.']").evaluate(
                "element => element._cyreg.cy.nodes('[kind=\"group\"]').map(group => group.id())");
        groups.forEach(group -> expandGroup(viewer, group));
    }

    String showGroupContaining(int index, String reaction) {
        showReactionViewer(index);
        var viewer = page.locator("section[aria-label='Reaction chains']").nth(index);
        String group = groupOfReaction(viewer, reaction);
        expandGroup(viewer, group);
        return group;
    }

    void expandGroup(Locator viewer, String group) {
        var canvas = viewer.locator("div[aria-label^='Reaction graph.']");
        String expanded = "(el, id) => el._cyreg.cy.getElementById(id).children('[kind=\"reaction\"]').length > 0";
        if (Boolean.TRUE.equals(canvas.evaluate(expanded, group))) return;
        openGroupMenu(viewer, group);
        menuAction(viewer, "Expand group");
        page.waitForCondition(() -> Boolean.TRUE.equals(canvas.evaluate(expanded, group)));
    }

    String groupOfReaction(Locator viewer, String reaction) {
        return (String) viewer.locator("div[aria-label^='Reaction graph.']").evaluate("""
                (element, reaction) => {
                    const cy = element._cyreg.cy;
                    const member = cy.nodes('[kind="reaction"]').filter(node => JSON.parse(node.id())[1] === reaction).first();
                    if (member.length) return member.parent().id();
                    return cy.nodes('[kind="marker"]').filter(node => node.data('restore')
                        ?.some(id => JSON.parse(id)[1] === reaction)).first().parent().id();
                }
                """, reaction);
    }

    /**
     * Right-clicks a collapsed group's marker, or an uncovered interior point of an expanded group.
     * The marker provides a stable target even where a cycle crosses the group's narrow header. The renderer
     * maps its context menu to the parent group. Check the actual click target, not only that a menu appeared.
     */
    void openGroupMenu(Locator viewer, String group) {
        viewer.getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Fit all")).click();
        var canvas = viewer.locator("div[aria-label^='Reaction graph.']");
        String clicked = null;
        Map<?, ?> position = null;
        for (int attempt = 0; attempt < 2 && !group.equals(clicked); attempt++) {
            if (clicked != null && !clicked.isEmpty()) {
                page.keyboard().press("Escape");
            }
            // Finish scrolling before resolving the renderer's click coordinates.
            canvas.scrollIntoViewIfNeeded();
            position = (Map<?, ?>) canvas.evaluate("""
                    async (element, id) => {
                        await new Promise(resolve => requestAnimationFrame(() => requestAnimationFrame(resolve)));
                        const cy = element._cyreg.cy, group = cy.getElementById(id), box = group.boundingBox({includeLabels: false});
                        const marker = group.children('[kind="marker"]').first();
                        const point = (x, y) => {
                            delete element.dataset.clickedNode;
                            cy.one('cxttap', 'node', event => {
                                const target = event.target;
                                element.dataset.clickedNode = target.data('kind') === 'marker'
                                    ? target.parent().id() : target.id();
                            });
                            return {x: x * cy.zoom() + cy.pan().x, y: y * cy.zoom() + cy.pan().y};
                        };
                        if (marker.length) return point(marker.position('x'), marker.position('y'));
                        const answersFor = (x, y) => cy.renderer().findNearestElement(x, y, true, false)?.same(group);
                        for (let y = box.y1 + 2; y < box.y2; y += 2) {
                            for (const x of [(box.x1 + box.x2) / 2, box.x1 + 4, box.x2 - 4]) {
                                if (answersFor(x, y)) return point(x, y);
                            }
                        }
                        return null;
                    }
                    """, group);
            Assertions.assertThat(position).as("A point of the group %s that is not covered", group)
                    .isNotNull();
            canvas.click(new Locator.ClickOptions().setButton(MouseButton.RIGHT)
                    .setPosition(((Number) position.get("x")).doubleValue(), ((Number) position.get("y")).doubleValue()));
            try {
                page.waitForCondition(() -> canvas.getAttribute("data-clicked-node") != null,
                        new Page.WaitForConditionOptions().setTimeout(2_000));
            } catch (TimeoutError missed) {
                // The click reached no node at all; the next attempt resolves the point again.
            }
            clicked = canvas.getAttribute("data-clicked-node");
            if (clicked == null) {
                clicked = "";
            }
        }
        Assertions.assertThat(clicked).as("The node right-clicked at %s", position).isEqualTo(group);
        assertThat(viewer.getByRole(AriaRole.MENU)).isVisible();
    }

    void awaitGroupMembers(String group, int count) {
        page.waitForFunction("""
                args => {
                    const cy = document.querySelector('section[aria-label="Reaction chains"] div[aria-label^="Reaction graph."]')?._cyreg?.cy;
                    return cy && cy.getElementById(args.group).length === 1 && cy.getElementById(args.group).children('[kind="reaction"]').length === args.count;
                }
                """, Map.of("group", group, "count", count));
    }

    /**
     * What this suite's fixture site is made of: the pages the generator writes, plus a guide page in every
     * environment tree that says which tree it is.
     * <p>
     * Shared with {@link SiteSearchBrowserIT}, which builds a search index over the same content. An index
     * over a fixture that merely looked like the site would prove nothing about the site.
     */
    protected SiteSources fixtureSources(SiteUrls urls, BuildProperties properties) {
        var reactions = mock(ReactionNetworkPublication.class);
        // ABN has no configured observer, so navigation tests exercise both availability states.
        when(reactions.isEnabled(anyString())).thenAnswer(call -> !"abn".equals(call.getArgument(0)));
        return new SiteSources(urls, new DefaultResourceLoader(), List.of(new SystemDocumentationWriter(withoutSystemPages(), reactionNetworkFiles(), reactions),
                        new StaticSiteWriter(new NoCustomDocumentation(), new NoCustomStorage(),
                                new CustomProperties())),
                new DocumentationSites(new SiteProperties()),
                new SystemSitePartition(NO_MODEL, new NoCustomDocumentation()), properties, provenance(),
                new AboutThisDocumentation(), new PublicationProperties()) {
            @Override
            public WrittenContent write(long buildId, Site written, SitePart part, Path content,
                                        Instant generatedAt) throws IOException {
                WrittenContent sources = super.write(buildId, written, part, content, generatedAt);
                for (SiteEnvironment environment : written.environments()) {
                    writeGuidePage(content.resolve(environment.id()), environment);
                    writeFoldPage(content.resolve(environment.id()));
                    writeChartPages(content.resolve(environment.id()));
                    writeTablesPage(content.resolve(environment.id()));
                    writeComponentPage(content.resolve(environment.id()));
                    writeReactingSystem(content.resolve(environment.id()), environment);
                    writeDocumentedSystem(content.resolve(environment.id()), environment);
                    writeLandingPages(environment, content.resolve(environment.id()), changingModel(),
                            List.of());
                }
                return sources;
            }
        };
    }

    /**
     * These tests drive the site template in a browser, not the documentation in it: they build a site with the
     * pages they need and nothing else. What a real build reads from the architecture repository is covered by
     * {@link LandscapeChainIT}.
     */
    private SystemPages withoutSystemPages() {
        return new SystemPages(withoutArchitectureModel(), withoutMessageSchemas(), withoutArtifacts(),
                withoutArtifacts(), new NoCustomDocumentation(),
                new NoCustomStorage(), new CustomProperties(), new StructureTemplates(List.of()),
                new GeneratorProperties(), new ArchitectureImportProperties(),
                BuildMetrics.NONE, urls);
    }

    /** A system with nothing uploaded for it: this suite writes its pages by hand. */
    private static SystemDocumentation withoutUploads(
            DocumentedSystem system) {
        return SystemDocumentation.of(Site.DEFAULT_SITE, system,
                CustomDocumentation.nothing(),
                (subject, chapter, directory) -> 0);
    }

    /**
     * An instance whose artifacts have never been replicated. Throwing rather than answering "none", like
     * the message schemas next to it: this site configures no architecture repository, so nothing asks, and a
     * change that made it ask should fail here rather than look like a landscape without artifacts.
     */
    private static Artifacts withoutArtifacts() {
        return new Artifacts(false);
    }

    /**
     * Both halves of the artifact reading. The site's own system pages never reach them; the landing pages ask
     * for a component's artifacts, and are told there are none.
     */
    private static final class Artifacts
            implements ArchitectureArtifactRepository,
            ArchitectureArtifactContent {

        private final boolean answersNone;

        private Artifacts(boolean answersNone) {
            this.answersNone = answersNone;
        }

        @Override
        public List<ArchitectureArtifactRef>
                findRefs(String environment,
                         ArchitectureImportKind kind) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Optional<ArchitectureArtifact> find(
                String environment,
                ArchitectureImportKind kind, String system,
                String component) {
            if (answersNone) {
                return Optional.empty();
            }
            throw new UnsupportedOperationException();
        }

        @Override
        public void store(ArchitectureArtifact artifact) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void confirm(String environment,
                            ArchitectureImportKind kind,
                            String system, String component, Instant checkedAt) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void remove(Collection<
                ArchitectureArtifactRef> artifacts) {
            throw new UnsupportedOperationException();
        }

        @Override
        public int removeOrphans(String environment) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Optional<DatabaseSchema> databaseSchema(
                ArchitectureArtifact artifact) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Optional<RestApiOverview> restApi(
                ArchitectureArtifact artifact) {
            throw new UnsupportedOperationException();
        }
    }

    /** An instance whose message schemas have never been replicated - these tests are not about them. */
    private static MessageSchemaRepository withoutMessageSchemas() {
        return new MessageSchemaRepository() {

            // Throwing, not answering "none": this site configures no architecture repository, so
            // SystemPages.write returns before it asks - and a stub that answers quietly would let a change
            // that made it ask look like a landscape with no schemas rather than like a test to rewrite.
            @Override
            public List<MessageVersionRef> findRefs(
                    String environment) {
                throw new UnsupportedOperationException();
            }

            @Override
            public List<MessageVersionSchemas> findAll(
                    String environment, String system) {
                throw new UnsupportedOperationException();
            }

            @Override
            public void store(MessageVersionSchemas schemas) {
                throw new UnsupportedOperationException();
            }

            @Override
            public void confirm(String environment, String system, String message, String version,
                                Instant checkedAt) {
                throw new UnsupportedOperationException();
            }

            @Override
            public void remove(Collection<
                    MessageVersionRef> versions) {
                throw new UnsupportedOperationException();
            }
        };
    }

    /** An instance with no architecture repository configured, which is a legitimate one. */
    private static ArchitectureModelSource withoutArchitectureModel() {
        return new ArchitectureModelSource() {

            @Override
            public boolean isConfiguredFor(String environment) {
                return false;
            }

            @Override
            public Optional<String> sourceUrlOf(String environment) {
                return Optional.empty();
            }

            @Override
            public Optional<Instant> lastSuccessfulImportAt(String environment) {
                return Optional.empty();
            }

            @Override
            public ArchitectureSnapshot read(String environment) {
                return ArchitectureSnapshot.empty();
            }

            @Override
            public List<String> systemSlugsOf(String environment) {
                return List.of();
            }
        };
    }

    /**
     * The publishable facts, for a suite that builds one real site per JVM. The imports have never run here,
     * which is what a fresh instance looks like, and the page describing the documentation is written all the
     * same - these tests are what prove it renders.
     * <p>
     * The schedules are the running service's own: the page prints them, and the service answers when each
     * fires next by the same expressions, which is how the page's client module finds the cell to fill.
     */
    private DocumentationProvenance provenance() {
        NeverImported imports = new NeverImported();
        return new DocumentationProvenance(
                new DocumentationSites(new SiteProperties()), imports, importStatesOf(imports),
                withoutArchitectureModel(),
                new StructureTemplates(List.of()),
                buildProperties, new ArchitectureImportProperties(),
                uploadProperties,
                customProperties,
                Clock.systemDefaultZone());
    }

    /** The one display read a provenance asks for, answered by the same import state. */
    private static DisplayReads importStatesOf(NeverImported imports) {
        return (DisplayReads) Proxy.newProxyInstance(
                SiteBrowserTestBase.class.getClassLoader(),
                new Class<?>[]{DisplayReads.class},
                (proxy, method, arguments) -> {
                    if (!method.getName().equals("importState")) {
                        throw new UnsupportedOperationException(method.getName());
                    }
                    return imports.state((String) arguments[0],
                            (ArchitectureImportKind) arguments[1]);
                });
    }

    /** An instance whose architecture imports have never run. */
    private static final class NeverImported
            implements ArchitectureImportRepository {

        @Override
        public ArchitectureImportState state(
                String environment, ArchitectureImportKind kind) {
            return ArchitectureImportState.none(environment, kind);
        }

        @Override
        public List<ArchitectureImportState> states() {
            return List.of();
        }

        @Override
        public void save(ArchitectureImportState state) {
            // nothing: this suite never imports
        }
    }

    private BuiltSite buildTheSite(Site site) {
        BuildProperties properties = new BuildProperties();
        properties.setNodeModulesDirectory(NODE_MODULES);
        // The performance log changes nothing the browser sees, and costs a third of the build. Minification
        // stays on: this is the site the browser tests run, and they have to run the scripts an instance serves.
        properties.setPerfLog(false);
        Path workspaceRoot;
        try {
            workspaceRoot = Files.createTempDirectory("jeap-doc-browser-test");
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        // At the end of the JVM, not of a class: every class publishes the built directory again.
        Runtime.getRuntime().addShutdownHook(new Thread(() -> deleteQuietly(workspaceRoot)));
        properties.setWorkspaceDirectory(workspaceRoot);
        SiteSources sources = fixtureSources(urls, properties);
        DocusaurusSiteBuilder builder = new DocusaurusSiteBuilder(properties, new BuildWorkspaces(properties),
                new SiteTemplate(), new NodeProcess(properties), sources, new GenerationFingerprint(new SiteTemplate(),
                properties, new NodeProcess(properties), new BuildWorkspaces(properties)));
        // One part carrying the whole site: this suite is about what the template does in a browser, and
        // that is the same whichever part a page came out of.
        SitePart whole = new SitePart(
                PartKey.shellOf(site.id()), "the site itself", "", true,
                site.environments().stream().map(SiteEnvironment::id).toList(), List.of());
        BuiltSite built = builder.generate(builder.prepare(1, site, whole, GENERATED_AT));
        // What a run cost, as the runner writes it at the seam between the generator and the upload. Without
        // it the page describing the documentation has nothing to fetch, and these tests are what prove the
        // fetching works at all - under the site's own Content-Security-Policy, in a real browser.
        // Through of(...), which is what DocumentationBuildRunner calls: built positionally, this fixture
        // would keep compiling through a reordering of two same-typed components and quietly change what
        // SiteServingBrowserIT asserts the page shows.
        builder.describeRun(built, DocumentationStatus.of(1L, GENERATED_AT,
                92_000L, built));
        return built;
    }

    private static void deleteQuietly(Path directory) {
        try {
            FileSystemUtils.deleteRecursively(directory);
        } catch (IOException e) {
            // A leftover temporary directory fails no test, and the JVM is on its way out.
        }
    }

    /**
     * What the guide page of one environment says about itself.
     * <p>
     * The four copies are otherwise the same page, so a test that landed on the wrong one could not tell. This
     * is how a page names the tree it came out of.
     */
    protected static String guideMarkerOf(SiteEnvironment environment) {
        return "This copy is the one in the %s tree.".formatted(environment.id());
    }

    /**
     * The PlantUML the generator writes, in the syntax it writes it.
     * <p>
     * The generator's own tests assert that it emits these constructs; nothing there says PlantUML accepts
     * them. A diagram that does not parse renders as an error box in the reader's browser and the site build
     * does not notice, so the constructs are rendered here for real: the package block of a whitebox view,
     * <b>a second package holding a component of another system</b>, a box that is gold and bolded and linked
     * at once, <b>both blue arrows</b>, and a label carrying the escaped line break that several messages on
     * one arrow produce.
     * <p>
     * <b>Two boxes share a label and differ only in their alias.</b> That is what a component context view
     * emits where two systems each have a component of one name, and it is the construct that would silently
     * merge them into one box carrying the arrows of both.
     * <p>
     * <b>A package carries a link.</b> The neighbour of a component context view is a package rather than a
     * box, so that is where the way into the neighbour's own documentation now lives.
     * <p>
     * <b>One box links somewhere else than the page it is on.</b> A link inside a fence is the one kind the
     * generator does not rewrite - it is written absolute already - so nothing but a browser says whether it
     * is followed at all, or followed into a new tab. {@code c_gateway_2} points at the site root so that
     * following it is observable; the others point at the page itself.
     */
    private static final String GENERATED_DIAGRAM = """
            @startuml
            left to right direction
            skinparam nodesep 8
            skinparam ranksep 20
            package "orders" [[/guide/]] {
              component "orders-intake" as c_orders_intake [[/guide/]] #Gold;line.bold
              component "orders-risk" as c_orders_risk [[/guide/]]
            }
            package "shipping" [[/guide/]] {
              component "gateway" as c_gateway [[/guide/]]
            }
            package "catalog" [[/guide/]] {
              component "gateway" as c_gateway_2 [[/]]
            }
            c_orders_intake -[#green,dashed]-> c_orders_risk : OrdersPaymentAcceptedEvent\\nOrdersPaymentRejectedEvent
            c_orders_intake -[#blue,dashed]-> c_gateway : ShippingArrangeCommand
            c_orders_intake -[#blue]-> c_gateway_2 : GET /api/tariffs
            @enduml""";

    /**
     * The entity relationship diagram the generator writes, in the syntax it writes it.
     * <p>
     * Different constructs from the one above: entities rather than components, a separator inside a box,
     * stereotype markers and a crow's-foot arrow. PlantUML draws a syntax error as a picture too, so only
     * rendering these in a browser says whether they parse.
     * <p>
     * <b>A parameterised type and an array type sit between two plain columns on purpose.</b> PlantUML tells
     * a field from a method by whether the line has parentheses, which those two types have - so if that
     * heuristic applied to an entity's members they would be drawn in a compartment of their own, after
     * {@code remark}. It does not: every member of an entity is a field, drawn where it was declared, and
     * the assertion in {@code SiteTemplateBrowserIT} is what keeps that from changing under us.
     * <p>
     * <b>The entry of a configured table group is named with angle brackets</b> - {@code orders_<entity>_<yymm>}
     * - which PlantUML could read as a formatting tag inside a label. The assertion in
     * {@code SiteTemplateBrowserIT} checks that the name is drawn as written.
     */
    private static final String GENERATED_SCHEMA_DIAGRAM = """
            @startuml
            skinparam nodesep 8
            skinparam ranksep 20
            entity "orders_<entity>_<yymm>" {
              * id_real : varchar <<PK>>
              --
              * hash : bytea
            }
            entity "orders_order" {
              * id : uuid <<PK>>
              --
                party_id : uuid <<FK>>
                ref_id : varchar <<FK>>
              * total : numeric(12,2)
                tags : text[]
                remark : text
            }
            entity "orders_party" {
              * id : uuid <<PK>>
            }
            "orders_order" }o--|| "orders_party" : party_id
            "orders_order" }o--|| "orders_<entity>_<yymm>" : ref_id
            @enduml""";

    /** The system nothing has deployed and a team has documented - see {@code CustomDocsBrowserIT}. */
    protected static final String DOCUMENTED_SYSTEM = "catalog";

    /** Its library, which no architecture model could ever hold. */
    protected static final String DOCUMENTED_LIBRARY = "catalog-client";

    /** Where a reader finds that system's uploaded pages. */
    protected static final String DOCUMENTED_CHAPTER_ROUTE =
            "systems/" + DOCUMENTED_SYSTEM + "/system-architecture/glossary";

    /** And its library's tree, beside the components of its system. */
    protected static final String DOCUMENTED_LIBRARY_ROUTE =
            "systems/" + DOCUMENTED_SYSTEM + "/system-architecture/building-block-view/libraries/"
            + DOCUMENTED_LIBRARY + "/library-architecture";

    /** Where the page with folds is served. */
    protected static final String FOLD_ROUTE = "folds";

    /**
     * A page of folds, written by {@code MarkdownWriter} as a generated page is. One fold per kind of content a
     * generated page folds: code, and the two diagram languages, which draw when they come into view.
     */
    private static void writeFoldPage(Path environmentTree) throws IOException {
        MarkdownWriter page = new MarkdownWriter()
                .heading(1, "Folds")
                .details("Version 1.0.0", body -> body.fence("java", "record FoldedKey(String id) {}"))
                .details("PlantUML", body -> body.fence("plantuml", """
                        @startuml
                        component "folded-left" as l
                        component "folded-right" as r
                        l --> r
                        @enduml"""))
                .details("GraphViz", body -> body.fence("dot", "digraph { foldedA -> foldedB }"))
                .details("<script>window.MARKER_FOLD = 1</script>", body -> body.paragraph("Harmless."));
        Files.writeString(environmentTree.resolve(FOLD_ROUTE + ".md"), page.text(), StandardCharsets.UTF_8);
    }

    /** Where the page with a score history chart is served - see {@code MermaidChartBrowserIT}. */
    protected static final String CHART_ROUTE = "charts";

    /** Where the page with a chart that does not parse is served, on its own so its error stays off the other. */
    protected static final String BROKEN_CHART_ROUTE = "broken-charts";

    /** A day on the x axis of the chart, which only a drawn chart shows as text. */
    protected static final String CHART_DAY = "2026-11-02";

    /**
     * A score history chart in the syntax {@code GovernanceContentWriter.historyChart} writes, copied by hand.
     * Change it with the generator, or this goes on proving the old syntax. The broken one beside it differs in
     * one keyword, which is what shows that the check can fail.
     */
    private static void writeChartPages(Path environmentTree) throws IOException {
        String chart = """
                ---
                config:
                  xyChart:
                    xAxis:
                      labelRotation: -90
                  themeVariables:
                    xyChart:
                      plotColorPalette: "#3498db"
                ---
                xychart-beta
                    title "Score history"
                    x-axis ["2026-11-01", "%s", "2026-11-03"]
                    y-axis "Score (%%)" 0 --> 100
                    line [68, 70, 72]""".formatted(CHART_DAY);
        MarkdownWriter page = new MarkdownWriter()
                .heading(1, "Charts")
                .heading(2, "Score history")
                .fence("mermaid", chart);
        Files.writeString(environmentTree.resolve(CHART_ROUTE + ".md"), page.text(), StandardCharsets.UTF_8);
        MarkdownWriter broken = new MarkdownWriter()
                .heading(1, "Broken charts")
                .heading(2, "Score history")
                .fence("mermaid", chart.replace("x-axis", "x-axes"));
        Files.writeString(environmentTree.resolve(BROKEN_CHART_ROUTE + ".md"), broken.text(), StandardCharsets.UTF_8);
    }

    /** Where the page with a long and a short table is served - see {@code TableControlsBrowserIT}. */
    protected static final String TABLES_ROUTE = "tables";

    /**
     * An endpoint as a team's own page names one, in code: one word as long as itself, which set the least width
     * of its column - and of the table, which then ran over what was beside it.
     */
    protected static final String LONG_ENDPOINT =
            "https://ws.orders-reference.example.com/services/OrderAccompanyingDocumentService/v1";
    protected static final String RULE_RESULT_FIRST_LINE = "Outdated message contracts";
    protected static final List<String> RULE_RESULT_ITEMS = List.of(
            "OrderPlacedEvent (CONSUMER on orders-placed) uses 1.0.0, latest is 1.1.0",
            "PaymentAcceptedEvent (PRODUCER on payments-accepted) uses 2.4.0, latest is 2.5.0",
            "<b>not bold</b>");

    /** The rows of the long table, above the threshold at which a table gets a filter. */
    protected static final int RELATIONS = 20;

    /** The counts of the short table, in the order written; a numeric sort must not order them as text. */
    protected static final List<String> TIMES_OBSERVED = List.of("12'408", "987", "96", "2'150", "31", "4");

    /** The column of counterparts, written as the generator writes one: links, comma separated. */
    protected static final String CALLERS_COLUMN = "Callers";

    /** A description with commas in it, which is prose and not a list of anything. */
    protected static final String PROSE_DESCRIPTION = "Manages orders, invoices, deliveries, and returns";

    /** The counterparts of the row the chip is tested on, the last two of them behind it. */
    protected static final List<String> WIDE_CALLERS =
            List.of("alpha-caller", "beta-caller", "gamma-caller", "delta-caller", "epsilon-caller");

    /**
     * A cell of counterparts, as the component pages write one: one link per counterpart, comma separated.
     * The first row carries five, which is what the client module collapses behind its chip.
     */
    private static Markdown callers(int row) {
        if (row == 0) {
            // The first caller carries a pact above the line, as a component page writes one: it is part of
            // that item and not an item of its own.
            return Md.joinWith(", ", WIDE_CALLERS.stream()
                    .map(caller -> caller.equals(WIDE_CALLERS.getFirst())
                            ? Md.sentence("{}{}",
                                    Md.link("#" + caller, caller),
                                    Md.superscript(
                                            Md.link("#pact", "pact")))
                            : Md.link("#" + caller, caller))
                    .toList());
        }
        if (row % 4 == 0) {
            return Md.text("-");
        }
        return Md.joinWith(", ", List.of(
                Md.link("#caller-" + row, "caller-" + row),
                Md.code("caller-" + row + "-b")));
    }

    private static void writeTablesPage(Path environmentTree) throws IOException {
        String[] systems = {"orders", "shipping", "billing", "catalog", "warehouse"};
        String[] types = {"publishes", "consumes", "calls"};
        String[] travels = {"OrderPlacedEvent", "PaymentAcceptedEvent", "ShipmentCreatedCommand", "InvoiceIssuedEvent",
                "StockReservedEvent"};
        List<List<Markdown>> relations = new ArrayList<>();
        for (int i = 0; i < RELATIONS; i++) {
            String from = systems[i % systems.length] + "-" + (i % 2 == 0 ? "intake" : "worker");
            String to = systems[(i * 3 + 1) % systems.length] + "-" + (i % 3 == 0 ? "dispatch" : "service");
            relations.add(List.of(Md.link("#" + from, from),
                    Md.text(to),
                    Md.text(types[i % types.length]),
                    Md.code(travels[(i * 7) % travels.length]),
                    callers(i)));
        }
        String[] reactions = {"OrderPlacedEvent", "PaymentAcceptedEvent", "ShipmentCreatedCommand",
                "InvoiceIssuedEvent", "StockReservedEvent", "RefundRequestedCommand"};
        List<List<Markdown>> observed = new ArrayList<>();
        for (int i = 0; i < reactions.length; i++) {
            observed.add(List.of(Md.code(reactions[i]),
                    Md.text("shipping-dispatch"),
                    Md.text(TIMES_OBSERVED.get(i))));
        }
        MarkdownWriter page = new MarkdownWriter()
                .heading(1, "Tables")
                .paragraph(Md.link("./" + FOLD_ROUTE + ".md", "The page with folds"))
                .heading(2, "Relations")
                .table(List.of("From", "To", "Type", "Interaction", CALLERS_COLUMN), relations)
                .heading(2, "Reactions")
                .table(List.of("Trigger", "Reacting component", "Times observed"), observed)
                // A table of prose, as a description column is: its commas are not separators.
                .heading(2, "Descriptions")
                .table(List.of("Component", "Description"),
                        List.of(List.of(Md.code("orders-intake"),
                                Md.text(PROSE_DESCRIPTION))))
                // As the governance pages write the further lines of a rule's result: the first line, then a
                // bullet list inside the same cell. The last item holds markup, which has to stay text.
                .heading(2, "Rule results")
                .table(List.of("Component", "Comment"),
                        List.of(List.of(Md.code("orders-intake"),
                                Md.joinWith(" ", List.of(
                                        Md.text(RULE_RESULT_FIRST_LINE),
                                        Md.listInCell(RULE_RESULT_ITEMS.stream()
                                                .map(Md::text)
                                                .toList()))))))
                // As wide as a team's environment matrix: an endpoint in code in every row of the last column.
                .heading(2, "Endpoints")
                .table(List.of("Environment", "Web interface", "mTLS login", "Identity provider", "SOAP endpoint"),
                        Stream.of("dev", "ref", "abn", "prod")
                                .map(stage -> List.of(Md.text(stage.toUpperCase(Locale.ROOT)),
                                        Md.code("https://" + stage + "-orders.example.com/orders-web/"),
                                        Md.code("https://b2b-mtls.orders-" + stage + ".example.com"),
                                        Md.text("Keycloak, realm orders, PAMS " + stage.toUpperCase(Locale.ROOT)),
                                        Md.code(LONG_ENDPOINT.replace("reference", stage + "-reference"))))
                                .toList());
        Files.writeString(environmentTree.resolve(TABLES_ROUTE + ".md"), page.text(), StandardCharsets.UTF_8);
    }

    /**
     * Shared with {@link SiteSearchBrowserIT}, which indexes the same pages the site is built from.
     * <p>
     * A page in every environment, holding the two things the generated root pages do not: a line naming the
     * environment it belongs to, so one copy can be told from its neighbours, and a diagram fence, so that the
     * plugin rendering it has something to render.
     */
    protected static void writeGuidePage(Path environmentTree, SiteEnvironment environment) throws IOException {
        Files.writeString(environmentTree.resolve(GUIDE_ROUTE + ".md"), """
                # The upload guide

                Documentation reaches the doc service through the upload API of its pipeline.

                %s

                ```plantuml
                %s
                ```

                ```plantuml
                %s
                ```
                """.formatted(guideMarkerOf(environment), GENERATED_DIAGRAM, GENERATED_SCHEMA_DIAGRAM), StandardCharsets.UTF_8);
    }

    /**
     * The page inside a component's tree, in a numbered chapter - see {@link #COMPONENT_PAGE_PATH}.
     * <p>
     * Written by hand rather than generated: this suite configures no architecture repository, and what is
     * needed here is the <b>shape</b> of a generated page's path, which is what a route is derived from.
     */
    private static void writeComponentPage(Path environmentTree) throws IOException {
        Path page = environmentTree.resolve(COMPONENT_PAGE_PATH + ".md");
        Files.createDirectories(page.getParent());
        Files.writeString(page, ("""
                ---
                title: 6. Runtime View
                ---

                # 6. Runtime View

                The intake applies WORD when the queue grows.
                """).replace("WORD", COMPONENT_PAGE_WORD), StandardCharsets.UTF_8);
    }

    /**
     * The tree of a system with reactions, written by the arc42 template itself: its chapter 6, the chapter 6
     * of its component, and the section on the page of the message that triggered them.
     * <p>
     * The graph is one message, one component reacting and one message published in answer - small enough to
     * read in a browser and enough to carry every feature the story asks for: a node to search for, a node to
     * link to, and an edge between them.
     */
    private static ArchitectureModel reactingModel() {
        DocumentedMessage trigger = message("OrdersPaymentAcceptedEvent", REACTING_MESSAGE)
                .withVersions(TRIGGER_VERSIONS);
        DocumentedMessage dispatched = message("ShippingDispatchedEvent", "shipping-dispatched-event");
        DocumentedSystem shipping = new DocumentedSystem("shipping", REACTING_SYSTEM, "Ships what was ordered",
                List.of(), null,
                List.of(component(REACTING_COMPONENT, "Dispatches what has been paid for"),
                        component(BUSY_COMPONENT, "Prints a label per parcel")),
                List.of(), List.of(trigger, dispatched));
        // A second system with reactions of its own, so that the two systems' graphs point at each other: a
        // component of this one answers a message of that one, and publishes a message that one draws.
        DocumentedSystem billing = new DocumentedSystem("billing", OTHER_SYSTEM, "Settles what was shipped",
                List.of(), null, List.of(component(OTHER_COMPONENT, "Settles a shipment")), List.of(),
                List.of(message("BillingSettledEvent", OTHER_MESSAGE)));
        return ArchitectureModel.of(List.of(shipping, billing));
    }

    private void writeReactingSystem(Path environmentTree, SiteEnvironment environment)
            throws IOException {
        ArchitectureModel model = reactingModel();
        DocumentedSystem shipping = model.find(REACTING_SYSTEM).orElseThrow();
        DocumentedSystem billing = model.find(OTHER_SYSTEM).orElseThrow();

        var reactionPages = new ReactionDocumentation(reactionSnapshot(), model);
        ReactionViews reactions = reactionPages.ofSystem(shipping);

        // The prefix a link inside a fence has to carry, and it is the site's own rule: the base URL, then the
        // environment - except the main one, whose tree is served at the site root. Getting this wrong is a
        // link that 404s for a reader while every generated page still looks right.
        String linkPrefix = urls.baseUrl(defaultSite()) + (environment.main() ? "" : environment.id() + "/");
        GenerationContext context = new GenerationContext(model, environment.id(), "https://archrepo.example",
                GENERATED_AT, GENERATED_AT, new DiagramLimits(100, 4, 40, 100, 200, 40, 20, 1000), linkPrefix)
                .withReactions(reactions);
        writeLandingPages(environment, environmentTree, model, List.of(new Arc42Template()));
        new Arc42Template().writeSystem(withoutUploads(shipping), context,
                environmentTree.resolve("systems").resolve(REACTING_SYSTEM));

        // The other system's tree, with its own reactions - which is what makes crossing from one system's
        // graph into the other's, and back, something a test can walk.
        ReactionViews billingReactions = reactionPages.ofSystem(billing);
        new Arc42Template().writeSystem(withoutUploads(billing),
                new GenerationContext(model, environment.id(), "https://archrepo.example", GENERATED_AT,
                        GENERATED_AT, new DiagramLimits(100, 4, 40, 100, 200, 40, 20, 1000), linkPrefix, null,
                        billingReactions),
                environmentTree.resolve("systems").resolve(OTHER_SYSTEM));
    }

    /**
     * A system whose documentation a team wrote: no architecture model holds it, it has a library, and its
     * pages are the ones an upload brings. Written through the template and the real page writer, so what a
     * browser sees here is what an upload produces.
     */
    private void writeDocumentedSystem(Path environmentTree, SiteEnvironment environment) throws IOException {
        GenerationContext context = new GenerationContext(new ArchitectureModel(List.of()), environment.id(),
                "https://archrepo.example", GENERATED_AT, GENERATED_AT,
                new DiagramLimits(100, 4, 40, 100, 200, 40, 20, 1000), "/");
        writeSystemPage(environmentTree, DOCUMENTED_SYSTEM, "Documented by hand");
        new Arc42Template().writeSystem(UploadedDocumentation.of(DOCUMENTED_SYSTEM, DOCUMENTED_LIBRARY),
                context, environmentTree.resolve("systems").resolve(DOCUMENTED_SYSTEM));
    }

    /**
     * The landing pages of the systems a model holds, as the generator writes them: with the components, the
     * structures written for them, and the placeholder the excerpts are read into. A page written by hand would
     * only imitate that placeholder.
     * <p>
     * Written by the real {@link SystemPages} into a scratch tree, and only the landing pages copied over: the
     * trees below them are this suite's own, written with the reaction graphs it draws. So the templates named
     * here have to be the ones that write those trees, or a landing page links to a structure nothing wrote.
     */
    private void writeLandingPages(SiteEnvironment environment, Path environmentTree, ArchitectureModel model,
                                   List<StructureTemplate> templates) throws IOException {
        Site site = defaultSite();
        Path scratch = Files.createTempDirectory("jeap-doc-landing-pages");
        try {
            landingPagesOf(model, templates).write(site, environment, SitePart.wholeSiteOf(site), scratch,
                    GENERATED_AT, Optional.empty());
            for (DocumentedSystem system : model.systems()) {
                Path page = Path.of(DocumentationPaths.SYSTEMS_SEGMENT, system.slug(), "index.md");
                Files.createDirectories(environmentTree.resolve(page).getParent());
                Files.copy(scratch.resolve(page), environmentTree.resolve(page), StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            FileSystemUtils.deleteRecursively(scratch);
        }
    }

    /** The generator's system pages over a landscape that holds the model, and nothing replicated beside it. */
    private SystemPages landingPagesOf(ArchitectureModel model, List<StructureTemplate> templates) {
        return new SystemPages(landscapeOf(model), nothingReplicated(), new Artifacts(true), new Artifacts(true),
                new NoCustomDocumentation(), new NoCustomStorage(), new CustomProperties(),
                new StructureTemplates(templates), new GeneratorProperties(), new ArchitectureImportProperties(),
                BuildMetrics.NONE, urls);
    }

    private static ArchitectureModelSource landscapeOf(ArchitectureModel model) {
        return new ArchitectureModelSource() {

            @Override
            public boolean isConfiguredFor(String environment) {
                return true;
            }

            @Override
            public Optional<String> sourceUrlOf(String environment) {
                return Optional.of("https://archrepo.example");
            }

            @Override
            public Optional<Instant> lastSuccessfulImportAt(String environment) {
                return Optional.empty();
            }

            @Override
            public ArchitectureSnapshot read(String environment) {
                return new ArchitectureSnapshot(model, GENERATED_AT);
            }

            @Override
            public List<String> systemSlugsOf(String environment) {
                return model.systems().stream().map(DocumentedSystem::slug).toList();
            }
        };
    }

    /** The schemas of a landscape whose messages have none replicated. Only the read is ever asked for. */
    private static MessageSchemaRepository nothingReplicated() {
        return new MessageSchemaRepository() {

            @Override
            public List<MessageVersionRef> findRefs(String environment) {
                throw new UnsupportedOperationException();
            }

            @Override
            public List<MessageVersionSchemas> findAll(String environment, String system) {
                return List.of();
            }

            @Override
            public void store(MessageVersionSchemas schemas) {
                throw new UnsupportedOperationException();
            }

            @Override
            public void confirm(String environment, String system, String message, String version,
                                Instant checkedAt) {
                throw new UnsupportedOperationException();
            }

            @Override
            public void remove(Collection<MessageVersionRef> versions) {
                throw new UnsupportedOperationException();
            }
        };
    }

    /** The system the changing tests are given: one component, documented by nothing but its landing page. */
    private static ArchitectureModel changingModel() {
        return ArchitectureModel.of(List.of(new DocumentedSystem(CHANGING_SYSTEM, CHANGING_SYSTEM,
                "Takes back what was sent", List.of(), null,
                List.of(component(CHANGING_COMPONENT, "Receives what comes back")), List.of(), List.of())));
    }

    /**
     * The system's own page, which the generator writes above the structure and the template's pages link back
     * to. Written by hand here because this suite generates a system's tree and not a site's worth - and a
     * link to a page nothing wrote fails the whole site build, which is the rule these pages are subject to as
     * much as a real build's.
     */
    private static void writeSystemPage(Path environmentTree, String slug, String description)
            throws IOException {
        Path systemDirectory = environmentTree.resolve("systems").resolve(slug);
        Files.createDirectories(systemDirectory);
        Files.writeString(systemDirectory.resolve("index.md"),
                ("---\ntitle: " + slug + "\n---\n\n# " + slug + "\n\n" + description + "\n"),
                StandardCharsets.UTF_8);
    }

    /**
     * The graph of the system: the reaction every test addresses, a component that reacts to one message
     * several times, a message of another system, a message no landscape documents, a reaction of a component
     * this landscape does not have, and one reaction nothing triggered.
     * <p>
     * Each of those is a case the drawing has to answer differently - a cluster, a blue node, a node that is
     * not a link, a box with no arrow into it - and a graph with one of everything is what makes a page worth
     * looking at.
     */
    private static ObservedReactions systemGraph() {
        List<ObservedInterface> messages = new ArrayList<>(List.of(
                observedMessage(1, "OrdersPaymentAcceptedEvent", null),
                observedMessage(3, "ShippingDispatchedEvent", null),
                observedMessage(5, "BillingSettledEvent", null),
                observedMessage(7, UNDOCUMENTED_MESSAGE, null),
                observedMessage(VARIANT_MESSAGE_ID, "OrdersPaymentAcceptedEvent", VARIANT)));
        List<ObservedReaction> reactions = new ArrayList<>(List.of(
                observedReaction(REACTION_ID, REACTING_COMPONENT, 12),
                // Three reactions of one component to one message: one dashed box with three nodes in it.
                observedReaction(4243, BUSY_COMPONENT, 400),
                observedReaction(4244, BUSY_COMPONENT, 4),
                observedReaction(4245, BUSY_COMPONENT, 0),
                // A component this landscape does not document: drawn, and not a link.
                observedReaction(4246, UNDOCUMENTED_COMPONENT, 7),
                // And one nothing triggered, which the observer can hold.
                observedReaction(4247, REACTING_COMPONENT, 0),
                observedReaction(5242, REACTING_COMPONENT, 12),
                observedReaction(5243, BUSY_COMPONENT, 400)));
        List<ObservedTrigger> triggers = new ArrayList<>(List.of(
                observedTrigger(1, REACTION_ID),
                observedTrigger(1, 4243),
                observedTrigger(1, 4244),
                observedTrigger(1, 4245),
                observedTrigger(7, 4246),
                observedTrigger(VARIANT_MESSAGE_ID, 5242),
                observedTrigger(VARIANT_MESSAGE_ID, 5243)));
        List<ObservedAction> actions = new ArrayList<>(List.of(
                observedAction(REACTION_ID, 3),
                observedAction(4243, 5),
                observedAction(4246, VARIANT_MESSAGE_ID)));
        // And enough further reactions that the picture is one a reader has to navigate: a minimap and a
        // fitted view are features of a graph nobody can read at once.
        for (int index = 0; index < WIDE_REACTIONS; index++) {
            long message = 100 + index;
            long reaction = 200 + index;
            messages.add(observedMessage(message, "ShippingBulkEvent" + index, null));
            reactions.add(observedReaction(reaction, "shipping-bulk-" + index, index));
            triggers.add(observedTrigger(message, reaction));
        }
        return new ObservedReactions(messages, reactions, triggers, actions);
    }

    /**
     * What the second system saw: its component answering a message of the first, and publishing one the
     * first system's graph draws. Two systems whose graphs point at each other is what makes a link between
     * them worth walking.
     */
    private static ObservedReactions otherSystemGraph() {
        return new ObservedReactions(
                List.of(observedMessage(11, "ShippingDispatchedEvent", null),
                        observedMessage(13, "BillingSettledEvent", null)),
                List.of(observedReaction(OTHER_REACTION_ID, OTHER_COMPONENT, 3)),
                List.of(observedTrigger(11, OTHER_REACTION_ID)),
                List.of(observedAction(OTHER_REACTION_ID, 13)));
    }

    private static ObservedMessage observedMessage(long id, String name, String variant) {
        return new ObservedMessage(new Identity("INTERFACE", Long.toString(id)), name, variant);
    }

    private static ObservedReaction observedReaction(long id, String component, int median) {
        return new ObservedReaction(new Identity("REACTION", Long.toString(id)), component, BigDecimal.valueOf(median));
    }

    private static ObservedTrigger observedTrigger(long message, long reaction) {
        return new ObservedTrigger(new Identity("INTERFACE", Long.toString(message)), new Identity("REACTION", Long.toString(reaction)));
    }

    private static ObservedAction observedAction(long reaction, long message) {
        return new ObservedAction(new Identity("REACTION", Long.toString(reaction)), new Identity("INTERFACE", Long.toString(message)));
    }

    private static DocumentedComponent component(String name, String description) {
        return new DocumentedComponent(name, name, description, ComponentType.SELF_CONTAINED_SYSTEM, null,
                null, null, name.equals(REACTING_COMPONENT)
                ? List.of(new RestApiOperation("GET", "/shipments")) : List.of(),
                null, null, null);
    }

    /**
     * The versions of the triggering message: one with a key and a value schema, and one with a value schema
     * only - so the versions table has a group of two rows and a group of one.
     */
    protected static final List<DocumentedMessageVersion> TRIGGER_VERSIONS = List.of(
            new DocumentedMessageVersion("1.0.0", null, null, null,
                    new MessageSchema("OrdersPaymentAcceptedEvent_v1.avdl", "https://registry.example/v1.avdl",
                            "record OrdersPaymentAcceptedEventPayload {\n    string orderId;\n}")),
            new DocumentedMessageVersion("2.0.0", "BACKWARD", "1.0.0",
                    new MessageSchema("OrdersPaymentAcceptedEvent_key.avdl", "https://registry.example/key.avdl",
                            "record OrdersPaymentAcceptedEventKey {\n    string orderId;\n}"),
                    new MessageSchema("OrdersPaymentAcceptedEvent_v2.avdl", "https://registry.example/v2.avdl",
                            """
                            record OrdersPaymentAcceptedEventPayload {
                                string orderId;
                                union { null, string } aFieldWithAVeryLongNameThatWouldRunPastANarrowColumn = null;
                            }""")));

    private static DocumentedMessage message(String name, String slug) {
        return new DocumentedMessage(name, slug, MessageKind.EVENT, "internal", "shipping-topic", null, null,
                null, List.of(), List.of());
    }

    /**
     * A model source that knows no system, so a site has one part: its shell. What the parts of a site are is
     * SystemSitePartitionTest's business; here they only have to exist.
     */
    private static final ArchitectureModelSource NO_MODEL =
            new ArchitectureModelSource() {

                @Override
                public boolean isConfiguredFor(String environment) {
                    return false;
                }

                @Override
                public Optional<String> sourceUrlOf(String environment) {
                    return Optional.empty();
                }

                @Override
                public Optional<Instant> lastSuccessfulImportAt(String environment) {
                    return Optional.empty();
                }

                @Override
                public ArchitectureSnapshot read(
                        String environment) {
                    return ArchitectureSnapshot.empty();
                }

                @Override
                public List<String> systemSlugsOf(String environment) {
                    return List.of();
                }
            };
}
