import {useLocation} from '@docusaurus/router';
import useDocusaurusContext from '@docusaurus/useDocusaurusContext';
import environments from '@site/content/environments.json';
import * as model from './environments.model.mjs';

/**
 * The environments of this site, in the order the switcher shows them. Empty for a site without environments,
 * which is one tree at the site root - where every function below answers null for the environment.
 *
 * The file is written by the site generator before the build; nothing here decides what an environment is.
 */
export const ENVIRONMENTS = model.sortedEnvironments(environments.environments);

/**
 * The environment served at the site root - exactly one is marked, which the generator guarantees. Null on a
 * site without environments.
 */
export const MAIN_ENVIRONMENT = model.mainEnvironmentOf(ENVIRONMENTS);

/**
 * What a search covers, in words: the environment the reader is in, or the documentation as a whole on a site
 * without environments.
 */
export function scopeLabelOf(environment) {
    return environment ? environment.label : 'the documentation';
}

/**
 * The environment of an id, and the main environment for an id that names none.
 *
 * What reads it is the search: the results page takes its scope from `?env=` rather than from a path, and the
 * navbar's switcher has to show the same answer while the reader is on it.
 */
export function environmentById(id) {
    return model.environmentById(ENVIRONMENTS, id);
}

/** `/dev`, and the empty string for the environment served at the site root. */
export const routePrefixOf = model.routePrefixOf;

const PREFIXED = model.prefixedEnvironments(ENVIRONMENTS);

/**
 * The environment a site-relative path belongs to. The main environment owns everything no prefix claims.
 */
export function environmentOfPath(sitePath) {
    return model.environmentOfPath(ENVIRONMENTS, sitePath, PREFIXED);
}

/** Strips the environment prefix, leaving an environment-relative path. */
export function withoutEnvironment(sitePath) {
    return model.withoutEnvironment(ENVIRONMENTS, sitePath, PREFIXED);
}

/** The site-relative path of the current location, with the base url removed. */
export function useSitePath() {
    const {pathname} = useLocation();
    const {siteConfig: {baseUrl}} = useDocusaurusContext();
    return pathname.startsWith(baseUrl) ? `/${pathname.slice(baseUrl.length)}` : pathname;
}

/**
 * The environment the reader is in, derived from the URL rather than from a stored preference - so a shared
 * link always opens the environment it points at.
 */
export function useEnvironment() {
    return environmentOfPath(useSitePath());
}
