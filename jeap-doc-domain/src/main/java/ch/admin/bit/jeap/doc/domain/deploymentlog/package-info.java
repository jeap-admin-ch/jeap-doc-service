/**
 * The deployment-log import: what it reads from the Deployment Log Service's {@code /docs-api} and stores, the
 * webhook that asks for it, and the schedule behind it.
 * <p>
 * Like the governance import there is no environment: one Deployment Log Service feeds one Doc Service. Unlike
 * it, the data is large - every deployment the Deployment Log Service retains - so it is read by day, and a
 * webhook call names what changed so that only that is read.
 * <p>
 * A build never reaches anything here: the content source and its pages read what was imported through
 * {@link ch.admin.bit.jeap.doc.domain.port.DeploymentLogResourceRepository} and
 * {@link ch.admin.bit.jeap.doc.domain.port.DeploymentLogDeploymentRepository}.
 */
package ch.admin.bit.jeap.doc.domain.deploymentlog;
