package ch.admin.bit.jeap.doc.persistence;

/**
 * A deployment-log resource without its content, so that comparing tags never reads a stored body.
 */
interface DeploymentLogResourceRefView {

    String getKind();

    String getResourceKey();

    String getEtag();
}
