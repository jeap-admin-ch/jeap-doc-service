package ch.admin.bit.jeap.doc.web.api;

import ch.admin.bit.jeap.doc.domain.Site;
import ch.admin.bit.jeap.doc.web.api.upload.docs.DocumentationTypeDto;

/**
 * The semantic roles the doc service authorizes against. Each role names the API resource it is granted on, and
 * the system a role is granted for is carried in the tenant part, so a pipeline holding
 * {@code <system-name>_%orders_@uploads_#write} may upload documentation for the system {@code orders} and for no
 * other system.
 */
public final class Roles {

    public static final String RESOURCE_UPLOADS = "uploads";
    /**
     * Uploading a static site's tree, granted for the site in the tenant part. A resource of its own, so that a
     * site's id is never read as a system's name, and a system's upload role never reaches a static site.
     */
    public static final String RESOURCE_SITE_UPLOADS = "site-uploads";
    public static final String RESOURCE_SITES = "sites";
    /**
     * The Governance Service's webhook call. Carries no tenant: the call reports that a scoring run completed,
     * which is not any one system's or site's.
     */
    public static final String RESOURCE_GOVERNANCE_NOTIFICATIONS = "governance-notifications";
    /**
     * The Deployment Log Service's webhook call. Carries no tenant, like the governance one: a deployment is
     * reported to the whole instance, not to one system's or site's grant.
     */
    public static final String RESOURCE_DEPLOYMENT_LOG_NOTIFICATIONS = "deployment-log-notifications";
    public static final String OPERATION_READ = "read";
    public static final String OPERATION_WRITE = "write";
    public static final String OPERATION_ADMIN = "admin";

    /**
     * The pieces the expressions are built from. They are concatenated from constants rather than written out,
     * so that every expression stays a compile-time constant - which is what an annotation needs, and why this
     * is not a method.
     */
    private static final String CHECKING = "hasRole('";
    private static final String CHECKING_FOR_THE_SYSTEM_PARAMETER = "hasRole(#system, '";
    /** The site a request names, or the default site where it names none - as the upload itself reads it. */
    private static final String CHECKING_FOR_THE_SITE_PARAMETER = "hasRole(#site ?: '" + Site.DEFAULT_SITE + "', '";
    private static final String THEN = "', '";
    private static final String DONE = "')";

    /**
     * Uploading documentation for the system named by the {@code system} parameter of the request.
     */
    public static final String HAS_UPLOADS_WRITE_ROLE_FOR_SYSTEM =
            CHECKING_FOR_THE_SYSTEM_PARAMETER + RESOURCE_UPLOADS + THEN + OPERATION_WRITE + DONE;

    /**
     * Uploading documentation, or checking a tree before uploading it: a static site's tree for the site named
     * by the {@code site} parameter, anything else for the system named by the {@code system} parameter. Which
     * of the two it is follows the {@code type} parameter, compared the way the upload parses it.
     */
    public static final String HAS_UPLOADS_WRITE_ROLE_FOR_THE_SUBJECT =
            "(#type == '" + DocumentationTypeDto.SITE_DOCS_PARAMETER + "' ? "
            + CHECKING_FOR_THE_SITE_PARAMETER + RESOURCE_SITE_UPLOADS + THEN + OPERATION_WRITE + DONE + " : "
            + CHECKING_FOR_THE_SYSTEM_PARAMETER + RESOURCE_UPLOADS + THEN + OPERATION_WRITE + DONE + ")";

    /**
     * Reading what became of an upload: one of a system's, by the system's upload role, or one of a static
     * site's, by the site's.
     */
    public static final String HAS_UPLOADS_WRITE_ROLE_FOR_THE_SYSTEM_OR_THE_SITE =
            "(#system != null ? "
            + CHECKING_FOR_THE_SYSTEM_PARAMETER + RESOURCE_UPLOADS + THEN + OPERATION_WRITE + DONE + " : "
            + CHECKING_FOR_THE_SITE_PARAMETER + RESOURCE_SITE_UPLOADS + THEN + OPERATION_WRITE + DONE + ")";

    /**
     * Administering the documentation sites: asking for a site to be published.
     * <p>
     * Deliberately <b>not</b> the upload role. That one is granted per system in the tenant part precisely so
     * that a pipeline can only change its own system's documentation, while a build is per site and republishes
     * the documentation of every system on it - granting it through a system's tenant would hand each pipeline a
     * lever over the whole site.
     */
    public static final String HAS_SITES_ADMIN_ROLE = CHECKING + RESOURCE_SITES + THEN + OPERATION_ADMIN + DONE;

    /**
     * Reading what the documentation generator has been doing, independent of a single system.
     */
    public static final String HAS_SITES_READ_ROLE = CHECKING + RESOURCE_SITES + THEN + OPERATION_READ + DONE;

    /**
     * Removing the documentation of one system: the pipeline of that system, or an administrator of the
     * sites.
     * <p>
     * <b>The administrator is there for the documentation nobody's pipeline can reach any more.</b> A
     * repository that has been archived, a component that was renamed, a team that has been disbanded - the
     * set stays current until somebody says otherwise, and by then there may be no pipeline left holding the
     * write role of that system. Removing documentation is not a step towards reading anything else, so
     * accepting the sites administrator here grants no access the role did not already imply.
     */
    public static final String HAS_UPLOADS_WRITE_ROLE_FOR_SYSTEM_OR_IS_SITES_ADMIN =
            CHECKING_FOR_THE_SYSTEM_PARAMETER + RESOURCE_UPLOADS + THEN + OPERATION_WRITE + DONE
            + " or " + CHECKING + RESOURCE_SITES + THEN + OPERATION_ADMIN + DONE;

    /**
     * Removing the tree of the static site named by the {@code site} parameter: the role that uploads it, or an
     * administrator of the sites - for the same reason a system's documentation may be removed by one.
     */
    public static final String HAS_SITE_UPLOADS_WRITE_ROLE_FOR_THE_SITE_OR_IS_SITES_ADMIN =
            CHECKING_FOR_THE_SITE_PARAMETER + RESOURCE_SITE_UPLOADS + THEN + OPERATION_WRITE + DONE
            + " or " + CHECKING + RESOURCE_SITES + THEN + OPERATION_ADMIN + DONE;

    /**
     * Notifying this service that a governance scoring run completed.
     */
    public static final String HAS_GOVERNANCE_NOTIFICATIONS_WRITE_ROLE =
            CHECKING + RESOURCE_GOVERNANCE_NOTIFICATIONS + THEN + OPERATION_WRITE + DONE;

    /**
     * Notifying this service that a deployment was recorded or changed.
     */
    public static final String HAS_DEPLOYMENT_LOG_NOTIFICATIONS_WRITE_ROLE =
            CHECKING + RESOURCE_DEPLOYMENT_LOG_NOTIFICATIONS + THEN + OPERATION_WRITE + DONE;

    private Roles() {
    }
}
