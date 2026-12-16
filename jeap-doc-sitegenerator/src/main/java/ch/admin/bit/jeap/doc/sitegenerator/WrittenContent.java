package ch.admin.bit.jeap.doc.sitegenerator;

import ch.admin.bit.jeap.doc.domain.SitePart;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogLinkLookup;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.SequencedSet;
import java.util.TreeMap;

/**
 * What writing one part's content produced: what each environment's model contributed, and the timestamps of
 * the run that a digest of the content has to ignore. Sources may also contribute site-level metadata.
 *
 * @param models             per environment that reads an architecture model, what it contributed. An
 *                           environment that reads none is absent rather than zero
 * @param volatileTimestamps the timestamps this run wrote into the pages, in the order they have to be
 *                           replaced in. They are what makes two runs over the same documentation
 *                           differ, so {@link ContentDigest} takes them out
 * @param siteMetadata       source-specific properties for site.json; must not replace common site properties.
 *                           Keep these identical across parts and omit absent features to preserve content digests
 * @param deploymentLinks    the pages of a deployment site this part wrote that a deployment's details link to, to
 *                           be stored once the part is published; null for another content source
 * @param otherParts         the parts of the site the written pages may link into, as the writer read them for this
 *                           run, so that such a link leaves the build's own link check. Null where the parts follow
 *                           from the architecture models, as for a site cut on its systems
 */
public record WrittenContent(Map<String, EnvironmentModel> models,
                             SequencedSet<String> volatileTimestamps,
                             Map<String, Object> siteMetadata,
                             DeploymentLogLinkLookup deploymentLinks,
                             List<SitePart> otherParts) {
    public WrittenContent {
        // Stable key order keeps site.json identical across JVMs and parts.
        siteMetadata = Collections.unmodifiableMap(new TreeMap<>(siteMetadata));
        otherParts = otherParts == null ? null : List.copyOf(otherParts);
    }

    public WrittenContent(Map<String, EnvironmentModel> models, SequencedSet<String> volatileTimestamps,
                          Map<String, Object> siteMetadata, DeploymentLogLinkLookup deploymentLinks) {
        this(models, volatileTimestamps, siteMetadata, deploymentLinks, null);
    }

    public WrittenContent(Map<String, EnvironmentModel> models, SequencedSet<String> volatileTimestamps,
                          Map<String, Object> siteMetadata) {
        this(models, volatileTimestamps, siteMetadata, null);
    }

    public WrittenContent(Map<String, EnvironmentModel> models, SequencedSet<String> volatileTimestamps) {
        this(models, volatileTimestamps, Map.of());
    }
}
