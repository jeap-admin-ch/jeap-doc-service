/**
 * The rules of `environments.js` as plain functions over a list of environments, so a test can call them
 * without Docusaurus. `environments.js` binds them to the site's own list.
 */

/** The environments in the order the switcher shows them. */
export function sortedEnvironments(environments) {
    return [...environments].sort((a, b) => a.order - b.order);
}

/** The environment served at the site root, or null on a site without environments. */
export function mainEnvironmentOf(environments) {
    return environments.find((environment) => environment.main) ?? null;
}

/** The environment of an id, and the main environment for an id that names none. */
export function environmentById(environments, id) {
    return environments.find((environment) => environment.id === id) ?? mainEnvironmentOf(environments);
}

/** `/dev`, and the empty string for the environment served at the site root. */
export function routePrefixOf(environment) {
    return environment.main ? '' : `/${environment.id}`;
}

/** Every prefix that is not the main environment's, longest first, so the check runs prefix-first. */
export function prefixedEnvironments(environments) {
    return environments.filter((environment) => !environment.main)
        .map((environment) => ({environment, prefix: routePrefixOf(environment)}))
        .sort((a, b) => b.prefix.length - a.prefix.length);
}

/**
 * The environment a site-relative path belongs to. The main environment owns everything no prefix claims.
 *
 * @param prefixed what `prefixedEnvironments` answers for the same environments
 */
export function environmentOfPath(environments, sitePath, prefixed = prefixedEnvironments(environments)) {
    const match = prefixed.find(({prefix}) => sitePath === prefix || sitePath.startsWith(`${prefix}/`));
    return match ? match.environment : mainEnvironmentOf(environments);
}

/** Strips the environment prefix, leaving an environment-relative path. */
export function withoutEnvironment(environments, sitePath, prefixed = prefixedEnvironments(environments)) {
    const environment = environmentOfPath(environments, sitePath, prefixed);
    const prefix = environment ? routePrefixOf(environment) : '';
    if (!prefix) {
        return sitePath;
    }
    const rest = sitePath.slice(prefix.length);
    return rest === '' ? '/' : rest;
}

/** Where the results page is: the shell part's own, at the site root and with no environment prefix. */
export const SEARCH_PATH = '/search/';

/** Whether an environment-relative path is the results page. */
export function isTheSearchPage(relativePath) {
    return relativePath === SEARCH_PATH || relativePath === '/search';
}

/**
 * The same page in another environment, as an unchecked absolute path including the base url.
 *
 * On the results page the environment is the `env` parameter, so only the query changes there.
 */
export function switcherHref(environment, {baseUrl, relativePath, search, onTheSearchPage}) {
    const site = baseUrl.replace(/\/$/, '');
    if (onTheSearchPage) {
        const parameters = new URLSearchParams(search);
        parameters.set('env', environment.id);
        return `pathname://${site}${SEARCH_PATH}?${parameters.toString()}`;
    }
    return `pathname://${site}${routePrefixOf(environment)}${relativePath}`;
}

/**
 * The environment the banner names, or null where it shows none: on the main environment, and on a site
 * without environments.
 */
export function bannerLabelOf(environment) {
    return !environment || environment.main ? null : environment.label;
}
