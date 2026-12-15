import {test} from 'node:test';
import assert from 'node:assert/strict';
import {
    bannerLabelOf, environmentById, environmentOfPath, isTheSearchPage, mainEnvironmentOf, sortedEnvironments,
    switcherHref, withoutEnvironment,
} from '../../main/resources/site/src/data/environments.model.mjs';

const PROD = {id: 'prod', label: 'Production', short: 'PROD', order: 1, main: true};
const DEV = {id: 'dev', label: 'Development', short: 'DEV', order: 3, main: false};
const DEVELOP = {id: 'develop', label: 'Develop branch', short: 'DVB', order: 4, main: false};
const REF = {id: 'ref', label: 'Reference', short: 'REF', order: 2, main: false};
const ENVIRONMENTS = sortedEnvironments([DEVELOP, DEV, PROD, REF]);

test('environments are listed by their order, and the main one is the marked one', () => {
    assert.deepEqual(ENVIRONMENTS.map((environment) => environment.id), ['prod', 'ref', 'dev', 'develop']);
    assert.equal(mainEnvironmentOf(ENVIRONMENTS), PROD);
    assert.equal(mainEnvironmentOf([]), null);
});

test('an id names its environment, and an unknown or missing id the main one', () => {
    assert.equal(environmentById(ENVIRONMENTS, 'dev'), DEV);
    assert.equal(environmentById(ENVIRONMENTS, 'staging'), PROD);
    assert.equal(environmentById(ENVIRONMENTS, null), PROD);
    assert.equal(environmentById([], 'dev'), null);
});

test('a path belongs to the environment whose prefix is a whole segment of it, and otherwise to the main one', () => {
    assert.equal(environmentOfPath(ENVIRONMENTS, '/dev/guide/'), DEV);
    assert.equal(environmentOfPath(ENVIRONMENTS, '/dev'), DEV);
    assert.equal(environmentOfPath(ENVIRONMENTS, '/develop/guide/'), DEVELOP);
    assert.equal(environmentOfPath(ENVIRONMENTS, '/devices/guide/'), PROD);
    assert.equal(environmentOfPath(ENVIRONMENTS, '/guide/'), PROD);
    assert.equal(environmentOfPath(ENVIRONMENTS, '/'), PROD);
    assert.equal(environmentOfPath([], '/dev/guide/'), null);
});

test('without its environment a path is relative to the tree, and a tree root is the slash', () => {
    assert.equal(withoutEnvironment(ENVIRONMENTS, '/dev/guide/'), '/guide/');
    assert.equal(withoutEnvironment(ENVIRONMENTS, '/develop/guide/'), '/guide/');
    assert.equal(withoutEnvironment(ENVIRONMENTS, '/dev'), '/');
    assert.equal(withoutEnvironment(ENVIRONMENTS, '/dev/'), '/');
    assert.equal(withoutEnvironment(ENVIRONMENTS, '/guide/'), '/guide/');
    assert.equal(withoutEnvironment([], '/dev/guide/'), '/dev/guide/');
});

test('the switcher offers the same page in the other tree, under the base url and outside the link check', () => {
    const at = (relativePath, baseUrl = '/') => ({baseUrl, relativePath, search: '', onTheSearchPage: false});

    assert.equal(switcherHref(DEV, at('/guide/')), 'pathname:///dev/guide/');
    assert.equal(switcherHref(PROD, at('/guide/')), 'pathname:///guide/');
    assert.equal(switcherHref(DEV, at('/guide/', '/docs/default/')), 'pathname:///docs/default/dev/guide/');
    assert.equal(switcherHref(PROD, at('/', '/docs/default/')), 'pathname:///docs/default/');
});

test('on the results page the switcher rewrites the env parameter and keeps the rest of the query', () => {
    const onTheSearchPage = {baseUrl: '/docs/', relativePath: '/search/', search: '?q=orders&source=markdown,html',
        onTheSearchPage: true};

    assert.equal(switcherHref(DEV, onTheSearchPage), 'pathname:///docs/search/?q=orders&source=markdown%2Chtml&env=dev');
    assert.equal(switcherHref(PROD, {...onTheSearchPage, search: '?q=orders&env=dev'}),
        'pathname:///docs/search/?q=orders&env=prod');
});

test('the results page is recognized with and without its trailing slash, and nothing below it is', () => {
    assert.equal(isTheSearchPage('/search/'), true);
    assert.equal(isTheSearchPage('/search'), true);
    assert.equal(isTheSearchPage('/search/more/'), false);
    assert.equal(isTheSearchPage('/guide/'), false);
});

test('the banner names every environment but the main one, and a site without environments has none', () => {
    assert.equal(bannerLabelOf(DEV), 'Development');
    assert.equal(bannerLabelOf(REF), 'Reference');
    assert.equal(bannerLabelOf(PROD), null);
    assert.equal(bannerLabelOf(null), null);
});
