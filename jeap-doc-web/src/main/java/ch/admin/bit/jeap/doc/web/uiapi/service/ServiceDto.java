package ch.admin.bit.jeap.doc.web.uiapi.service;

/**
 * The doc service, as the footer of every page names it.
 *
 * @param version the version that is running, or null where it cannot be read
 */
record ServiceDto(String version) {
}
