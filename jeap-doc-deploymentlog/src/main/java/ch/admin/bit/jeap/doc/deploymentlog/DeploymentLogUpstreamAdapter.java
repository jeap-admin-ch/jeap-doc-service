package ch.admin.bit.jeap.doc.deploymentlog;

import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogDayContent;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogDayEntry;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogDeployment;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogResource;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogResourceKind;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogResourceRef;
import ch.admin.bit.jeap.doc.domain.port.DeploymentLogUnavailableException;
import ch.admin.bit.jeap.doc.domain.port.DeploymentLogUpstream;
import ch.admin.bit.jeap.doc.upstream.UpstreamException;
import ch.admin.bit.jeap.doc.upstream.UpstreamHttp;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ETag;
import org.springframework.web.util.UriUtils;
import tools.jackson.databind.JsonNode;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;

/**
 * The Deployment Log Service's {@code /docs-api} as the deployment-log import reads it.
 * <p>
 * A {@code 404} is an answer here, not a failure: a system renamed since a webhook call named it, or a day whose
 * last deployment was deleted. Everything else that is not a usable {@code 200} or {@code 304} is either a
 * {@link Fetch.Skipped} - the answer arrived and cannot be used - or a {@link DeploymentLogUnavailableException}.
 */
@Slf4j
@RequiredArgsConstructor
class DeploymentLogUpstreamAdapter implements DeploymentLogUpstream {

    static final String ROOT = "/docs-api";

    private final DeploymentLogClients clients;
    private final DeploymentLogProperties properties;
    private final Clock clock;

    @Override
    public boolean isConfigured() {
        return clients.isConfigured();
    }

    @Override
    public Fetch<DeploymentLogResource> resource(DeploymentLogResourceKind kind, String key, String knownEtag) {
        String subject = subjectOf(kind, key);
        return fetch(subject, pathOf(kind, key), knownEtag, (body, etag) -> Fetch.stored(
                new DeploymentLogResource(kind, key, etag, body, body.length, clock.instant())));
    }

    @Override
    public List<DeploymentLogResourceRef> entriesOf(DeploymentLogResource index) {
        return switch (index.kind()) {
            case SYSTEMS_INDEX -> parsed("the systems index", index.content(), body -> systemsOf(
                    clients.json().readValue(body, DeploymentLogDtos.SystemsIndexDto.class)));
            case JIRA_PROJECTS_INDEX -> parsed("the Jira projects index", index.content(), body -> projectsOf(
                    clients.json().readValue(body, DeploymentLogDtos.JiraProjectsIndexDto.class)));
            default -> throw new IllegalArgumentException("%s is not an index.".formatted(index.kind()));
        };
    }

    private static List<DeploymentLogResourceRef> systemsOf(DeploymentLogDtos.SystemsIndexDto dto) {
        if (dto == null || dto.systems() == null) {
            throw new DeploymentLogUnavailableException("The systems index has no list of systems. An index "
                                                        + "that lists nothing is not an index that is empty.");
        }
        List<DeploymentLogResourceRef> refs = new ArrayList<>();
        for (DeploymentLogDtos.SystemEntryDto system : dto.systems()) {
            if (system == null || isBlank(system.name()) || etagOf(system.currentState()) == null
                || etagOf(system.versionFlows()) == null) {
                throw new DeploymentLogUnavailableException("The systems index lists a system without a name or "
                                                            + "without the tags of its resources. An entry left "
                                                            + "out would be taken as withdrawn.");
            }
            refs.add(new DeploymentLogResourceRef(DeploymentLogResourceKind.CURRENT_STATE, system.name(),
                    etagOf(system.currentState())));
            refs.add(new DeploymentLogResourceRef(DeploymentLogResourceKind.VERSION_FLOWS, system.name(),
                    etagOf(system.versionFlows())));
        }
        return refs;
    }

    private static List<DeploymentLogResourceRef> projectsOf(DeploymentLogDtos.JiraProjectsIndexDto dto) {
        if (dto == null || dto.projects() == null) {
            throw new DeploymentLogUnavailableException("The Jira projects index has no list of projects. An "
                                                        + "index that lists nothing is not an index that is "
                                                        + "empty.");
        }
        List<DeploymentLogResourceRef> refs = new ArrayList<>();
        for (DeploymentLogDtos.JiraProjectEntryDto project : dto.projects()) {
            if (project == null || isBlank(project.key()) || isBlank(project.etag())) {
                throw new DeploymentLogUnavailableException("The Jira projects index lists a project without a "
                                                            + "key or a tag. An entry left out would be taken "
                                                            + "as withdrawn.");
            }
            refs.add(new DeploymentLogResourceRef(DeploymentLogResourceKind.JIRA_ISSUES, project.key(),
                    project.etag()));
        }
        return refs;
    }

    @Override
    public List<DeploymentLogDayEntry> days(LocalDate from) {
        String path = ROOT + "/deployment-days" + (from == null ? "" : "?from=" + from);
        Fetch<List<DeploymentLogDayEntry>> answer = fetch("the index of the deployment days", path, null,
                (body, etag) -> Fetch.stored(parsed("the index of the deployment days", body,
                        bytes -> daysOf(clients.json().readValue(bytes, DeploymentLogDtos.DaysIndexDto.class)))));
        return switch (answer) {
            case Fetch.Stored<List<DeploymentLogDayEntry>>(List<DeploymentLogDayEntry> days) -> days;
            case Fetch.Skipped<List<DeploymentLogDayEntry>>(String reason) ->
                    throw new DeploymentLogUnavailableException(
                            "The index of the deployment days could not be used: %s.".formatted(reason));
            default -> throw new DeploymentLogUnavailableException(
                    "The index of the deployment days answered %s.".formatted(answerName(answer)));
        };
    }

    private static List<DeploymentLogDayEntry> daysOf(DeploymentLogDtos.DaysIndexDto dto) {
        if (dto == null || dto.days() == null) {
            throw new DeploymentLogUnavailableException("The index of the deployment days has no list of days.");
        }
        List<DeploymentLogDayEntry> days = new ArrayList<>();
        for (DeploymentLogDtos.DayEntryDto entry : dto.days()) {
            if (entry == null || entry.day() == null) {
                throw new DeploymentLogUnavailableException(
                        "The index of the deployment days lists an entry without a day.");
            }
            // A day without a tag is one the Deployment Log Service has not tagged yet. It is read every time
            // until it has one.
            days.add(new DeploymentLogDayEntry(entry.day(), entry.deployments() == null ? 0 : entry.deployments(),
                    isBlank(entry.etag()) ? null : entry.etag()));
        }
        return days;
    }

    @Override
    public Fetch<DeploymentLogDayContent> day(LocalDate day, String knownEtag) {
        String subject = "the deployment day %s".formatted(day);
        return fetch(subject, ROOT + "/deployment-days/" + day, knownEtag, (body, etag) -> {
            JsonNode deployments = parsed(subject, body, bytes -> clients.json().readTree(bytes)).get("deployments");
            if (deployments == null || !deployments.isArray()) {
                return skipped(subject, "it has no list of deployments");
            }
            List<DeploymentLogDeployment> parsed = new ArrayList<>();
            for (JsonNode node : deployments) {
                byte[] content = clients.json().writeValueAsBytes(node);
                Optional<DeploymentLogDeployment> deployment = deploymentOf(node, content);
                if (deployment.isEmpty()) {
                    // A day is replaced whole, so a deployment left out of it would be deleted.
                    return skipped(subject, "it lists a deployment without an identifier, a start, a system, a "
                                            + "component, an environment or a tag");
                }
                if (!deployment.get().day().equals(day)) {
                    return skipped(subject, "it lists the deployment '%s', which started on %s"
                            .formatted(deployment.get().externalId(), deployment.get().day()));
                }
                parsed.add(deployment.get());
            }
            return Fetch.stored(new DeploymentLogDayContent(day, etag, List.copyOf(parsed)));
        });
    }

    @Override
    public Fetch<DeploymentLogDeployment> deployment(String externalId, String knownEtag) {
        String subject = "the deployment '%s'".formatted(externalId);
        String validator = knownEtag == null ? null : ETag.quoteETagIfNecessary(knownEtag);
        return fetch(subject, ROOT + "/deployments/" + segment(externalId), validator, (body, etag) ->
                deploymentOf(parsed(subject, body, bytes -> clients.json().readTree(bytes)), body)
                        .<Fetch<DeploymentLogDeployment>>map(Fetch::stored)
                        .orElseGet(() -> skipped(subject, "it has no identifier, start, system, component, "
                                                          + "environment or tag")));
    }

    private Optional<DeploymentLogDeployment> deploymentOf(JsonNode node, byte[] content) {
        DeploymentLogDtos.DeploymentKeysDto keys;
        try {
            keys = clients.json().treeToValue(node, DeploymentLogDtos.DeploymentKeysDto.class);
        } catch (RuntimeException e) {
            return Optional.empty();
        }
        if (keys == null || isBlank(keys.externalId()) || isBlank(keys.startedAt()) || isBlank(keys.system())
            || isBlank(keys.component()) || isBlank(keys.environment()) || isBlank(keys.etag())) {
            return Optional.empty();
        }
        OffsetDateTime startedAt;
        try {
            startedAt = OffsetDateTime.parse(keys.startedAt());
        } catch (DateTimeParseException e) {
            return Optional.empty();
        }
        // The Deployment Log Service writes times with the offset of the zone its days are counted in, so the
        // local date of the start is the day it lists the deployment under.
        return Optional.of(new DeploymentLogDeployment(keys.externalId(), startedAt.toLocalDate(), keys.etag(),
                keys.system(), keys.component(), keys.environment(), startedAt.toInstant(), content));
    }

    /**
     * One conditional read, with every answer but a usable {@code 200} decided here.
     *
     * @param read what a {@code 200} with a tag and a body becomes
     */
    private <T> Fetch<T> fetch(String subject, String path, String knownEtag, Reader<T> read) {
        requireConfigured();
        long cap = properties.getMaxResourceSize().toBytes();
        UpstreamHttp.Answer answer;
        try {
            answer = clients.retrying(() -> clients.getBounded(path, knownEtag, cap));
        } catch (UpstreamException e) {
            if (e.isNotFound()) {
                return Fetch.gone();
            }
            throw new DeploymentLogUnavailableException(("The Deployment Log Service at %s could not be read: %s")
                    .formatted(clients.url().orElse(""), e.getMessage()), e);
        } catch (RuntimeException e) {
            throw new DeploymentLogUnavailableException(("The Deployment Log Service at %s could not be reached: "
                                                         + "%s").formatted(clients.url().orElse(""), e.getMessage()), e);
        }
        if (answer.isNotModified()) {
            return Fetch.unchanged();
        }
        if (answer.isRedirect()) {
            return skipped(subject, "it answered with a redirect to %s, which is not followed"
                    .formatted(answer.location()));
        }
        if (answer.tooLarge()) {
            return skipped(subject, "it is larger than the %s this service reads"
                    .formatted(properties.getMaxResourceSize()));
        }
        if (isBlank(answer.etag())) {
            return skipped(subject, "it arrived without an entity tag");
        }
        byte[] body = answer.body() == null ? new byte[0] : answer.body();
        if (body.length == 0) {
            return skipped(subject, "it arrived without a body");
        }
        return read.apply(body, answer.etag());
    }

    /** Malformed JSON reads as the resource being unavailable, like every other way it could fail to answer. */
    private static <T> T parsed(String subject, byte[] body, Function<byte[], T> parse) {
        try {
            return parse.apply(body);
        } catch (DeploymentLogUnavailableException e) {
            throw e;
        } catch (RuntimeException e) {
            throw new DeploymentLogUnavailableException("%s could not be read as JSON: %s"
                    .formatted(capitalized(subject), e.getMessage()), e);
        }
    }

    private static <T> Fetch<T> skipped(String subject, String reason) {
        log.warn("{} of the Deployment Log Service is not replicated: {}.", capitalized(subject), reason);
        return Fetch.skipped(reason);
    }

    private void requireConfigured() {
        if (!clients.isConfigured()) {
            throw new DeploymentLogUnavailableException("No Deployment Log Service is configured.");
        }
    }

    static String pathOf(DeploymentLogResourceKind kind, String key) {
        return switch (kind) {
            case ENVIRONMENTS -> ROOT + "/environments";
            case SYSTEMS_INDEX -> ROOT + "/systems";
            case CURRENT_STATE -> ROOT + "/systems/" + segment(key) + "/current-state";
            case VERSION_FLOWS -> ROOT + "/systems/" + segment(key) + "/version-flows";
            case JIRA_PROJECTS_INDEX -> ROOT + "/jira-projects";
            case JIRA_ISSUES -> ROOT + "/jira-projects/" + segment(key) + "/issues";
        };
    }

    private static String subjectOf(DeploymentLogResourceKind kind, String key) {
        return switch (kind) {
            case ENVIRONMENTS -> "the environments";
            case SYSTEMS_INDEX -> "the systems index";
            case CURRENT_STATE -> "the current state of '%s'".formatted(key);
            case VERSION_FLOWS -> "the version flows of '%s'".formatted(key);
            case JIRA_PROJECTS_INDEX -> "the Jira projects index";
            case JIRA_ISSUES -> "the Jira issues of '%s'".formatted(key);
        };
    }

    private static String segment(String value) {
        return UriUtils.encodePathSegment(value, StandardCharsets.UTF_8);
    }

    private static String etagOf(DeploymentLogDtos.ResourceLinkDto link) {
        return link == null || isBlank(link.etag()) ? null : link.etag();
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    private static String capitalized(String subject) {
        return Character.toUpperCase(subject.charAt(0)) + subject.substring(1);
    }

    private static String answerName(Fetch<?> answer) {
        return switch (answer) {
            case Fetch.Unchanged<?> ignored -> "\"not modified\" to an unconditional request";
            case Fetch.Gone<?> ignored -> "404";
            default -> answer.toString();
        };
    }

    @FunctionalInterface
    private interface Reader<T> {
        Fetch<T> apply(byte[] body, String etag);
    }
}
