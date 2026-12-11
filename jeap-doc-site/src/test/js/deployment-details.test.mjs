import {test} from 'node:test';
import assert from 'node:assert/strict';
import {
    detailsUrl, externalIdOf, siteLink, safeUrl, formatDateTime, durationBetween, titleOf, rowsOf, linksOf,
    propertiesOf, changelogOf, MESSAGES, NO_CHANGELOG_CAUSES,
} from '../../main/resources/site/src/components/DeploymentDetails/model.mjs';

const deployment = {
    externalId: 'orders-api-PROD-41',
    kind: 'DEPLOYMENT',
    state: 'SUCCESS',
    message: null,
    startedAt: '2026-10-20T16:12:00+02:00',
    endedAt: '2026-10-20T16:17:05+02:00',
    startedBy: 'pipeline',
    system: 'Orders',
    component: 'orders-api',
    environment: 'PROD',
    sequence: 'DEPLOYED',
    deploymentTypes: ['CODE'],
    version: {name: '1.0.0', versionControlUrl: 'https://git.example.com/orders',
        deploymentUnit: {type: 'DOCKER_IMAGE', coordinates: 'registry.example.com/orders-api:1.0.0',
            artifactRepositoryUrl: 'https://registry.example.com'}},
    target: {type: 'AWS', url: 'https://console.example.com', details: 'eu-central-2'},
    remedyChange: {id: 'CRQ1', url: null},
    links: [{label: 'Pipeline run', url: 'https://ci.example.com/run/7'}, {label: 'Bad', url: 'javascript:alert(1)'}],
    properties: {b: '2', a: '1'},
    buildJobLinks: [{label: 'Build', url: 'https://ci.example.com/build/42'}],
    changelog: {comment: 'Fixes', comparedToVersion: '0.9.0',
        jiraIssues: [{key: 'ORD-1', url: 'https://jira.example.com/browse/ORD-1'}, {key: 'ORD-2', url: null}]},
};

const links = {system: 'systems/orders/', component: 'systems/orders/components/orders-api/',
    jiraIssuePages: {'ORD-1': 'changes/ord/ord-1/'}};

test('the deployment is read by its identifier, encoded as a query value', () => {
    assert.equal(detailsUrl('/docs', 'a:b&c#d e'),
        '/docs/ui-api/deployment-log/deployments?externalId=a%3Ab%26c%23d%20e');
    assert.equal(externalIdOf('?id=a%3Ab%26c%23d%20e'), 'a:b&c#d e');
    assert.equal(externalIdOf('?id=a+b'), 'a b');
    assert.equal(externalIdOf(''), null);
    assert.equal(externalIdOf('?id=%20'), null);
});

test('links of the answer stay within the site they are resolved against', () => {
    assert.equal(siteLink('/docs/site/deployments/', 'systems/orders/'), '/docs/site/deployments/systems/orders/');
    assert.equal(siteLink('/site/deployments', 'systems/orders/'), '/site/deployments/systems/orders/');
    assert.equal(siteLink('/site/deployments/', '/systems/orders/'), null);
    assert.equal(siteLink('/site/deployments/', 'https://example.com/'), null);
    assert.equal(siteLink('/site/deployments/', '../default/'), null);
    assert.equal(siteLink('/site/deployments/', undefined), null);
});

test('only http, https and mailto are followed', () => {
    assert.equal(safeUrl('https://example.com'), 'https://example.com');
    assert.equal(safeUrl('javascript:alert(1)'), null);
    assert.equal(safeUrl(null), null);
});

test('times and durations read as on the lists', () => {
    assert.equal(formatDateTime('2026-10-20T16:12:00+02:00'), '2026-10-20 16:12:00');
    assert.equal(formatDateTime('nonsense'), '');
    assert.equal(durationBetween('2026-10-20T16:12:00+02:00', '2026-10-20T16:17:05+02:00'), '5 min 5 s');
    assert.equal(durationBetween('2026-10-20T16:12:00+02:00', '2026-10-20T20:24:00+02:00'), '4 h 12 min');
    assert.equal(durationBetween('2026-10-20T16:12:00+02:00', null), '');
});

test('times are written in the zone the generated pages are written in', () => {
    assert.equal(formatDateTime('2026-10-20T16:12:00+02:00', 'UTC'), '2026-10-20 14:12:00');
    assert.equal(formatDateTime('2026-10-20T23:30:00Z', 'Europe/Zurich'), '2026-10-21 01:30:00');
    assert.equal(formatDateTime('2026-12-20T00:05:00Z', 'Europe/Zurich'), '2026-12-20 01:05:00', 'winter time');
    assert.equal(formatDateTime('2026-10-20T16:12:00+02:00', 'Not/AZone'), '2026-10-20 16:12:00',
        'a zone the browser does not know: as delivered');
    assert.equal(formatDateTime('nonsense', 'UTC'), '');
    assert.equal(titleOf(deployment, 'UTC'), '2026-10-20 14:12:00 orders-api (PROD)');
    const started = rowsOf(deployment, {}, '/site/deployments/', 'UTC').find((row) => row.label === 'Started');
    assert.deepEqual(started.value, {text: '2026-10-20 14:12:00'});
});

test('the title names when, what and where, and marks an undeployment', () => {
    assert.equal(titleOf(deployment), '2026-10-20 16:12:00 orders-api (PROD)');
    assert.equal(titleOf({...deployment, kind: 'UNDEPLOYMENT'}), '2026-10-20 16:12:00 orders-api (PROD) - undeployment');
    assert.equal(titleOf(undefined), 'Deployment');
});

test('every field the deployment has is a row, in the order of Confluence, linking into the site', () => {
    const rows = rowsOf(deployment, links, '/site/deployments/');
    const byLabel = Object.fromEntries(rows.map((row) => [row.label, row.value]));
    assert.deepEqual(rows.map((row) => row.label), ['Kind', 'System', 'Component', 'Deployment types', 'Version',
        'Sequence', 'Environment', 'Platform', 'State', 'Started', 'Ended', 'Duration', 'Started by',
        'Deployment unit', 'ID', 'Remedy change']);
    assert.deepEqual(byLabel.System, {text: 'Orders', to: '/site/deployments/systems/orders/'});
    assert.deepEqual(byLabel.Component, {text: 'orders-api', to: '/site/deployments/systems/orders/components/orders-api/'});
    assert.deepEqual(byLabel.Version, {code: '1.0.0', href: 'https://git.example.com/orders'});
    assert.deepEqual(byLabel['Remedy change'], {text: 'CRQ1', href: null});
    assert.deepEqual(byLabel.Platform, {text: 'AWS · eu-central-2', href: 'https://console.example.com'});
    assert.deepEqual(byLabel['Deployment unit'], {text: 'DOCKER_IMAGE',
        code: 'registry.example.com/orders-api:1.0.0', href: 'https://registry.example.com'});
    assert.deepEqual(byLabel.ID, {text: 'orders-api-PROD-41'});
    assert.equal(byLabel.Message, undefined);
});

test('without links, system and component are text', () => {
    const rows = rowsOf(deployment, {}, '/site/deployments/');
    assert.deepEqual(rows.find((row) => row.label === 'System').value, {text: 'Orders'});
});

test('links keep an unsafe target as text, and properties are sorted', () => {
    assert.deepEqual(linksOf(deployment.links), [{label: 'Pipeline run', href: 'https://ci.example.com/run/7'},
        {label: 'Bad', href: null}]);
    assert.deepEqual(propertiesOf(deployment.properties), [{key: 'a', value: '1'}, {key: 'b', value: '2'}]);
});

test('the changelog links its issues into Jira and to their views on the site', () => {
    assert.deepEqual(changelogOf(deployment, links, '/site/deployments/'), {
        comment: 'Fixes', comparedToVersion: '0.9.0',
        issues: [{key: 'ORD-1', href: 'https://jira.example.com/browse/ORD-1', to: '/site/deployments/changes/ord/ord-1/'},
            {key: 'ORD-2', href: null, to: null}],
    });
    assert.equal(changelogOf({...deployment, changelog: null}, links, '/'), null);
});

test('a changelog that names nothing is no changelog, and the page says why there may be none', () => {
    assert.equal(changelogOf({...deployment, changelog: {comment: null, comparedToVersion: null, jiraIssues: []}},
        links, '/'), null);
    assert.deepEqual(changelogOf({...deployment, changelog: {comparedToVersion: '0.9.0', jiraIssues: []}}, links, '/'),
        {comment: null, comparedToVersion: '0.9.0', issues: []});
    assert.equal(NO_CHANGELOG_CAUSES.length, 3);
});

/** What the answer holds where the stored payload could not be read: the key columns, every other field null. */
const KEYED_ONLY = {externalId: 'orders-api-PROD-41', kind: null, state: null, startedAt: '2026-10-20T14:12:00Z',
    system: 'orders', component: 'orders-api', environment: 'PROD', deploymentTypes: [], version: null,
    target: null, remedyChange: null, links: [], buildJobLinks: [], properties: {}, changelog: null};

test('an answer of the key columns only shows those, and no kind it was not told', () => {
    const rows = rowsOf(KEYED_ONLY, {system: 'systems/orders/'}, '/site/deployments/', 'UTC');

    assert.deepEqual(rows.map((row) => row.label), ['System', 'Component', 'Environment', 'Started', 'ID']);
    assert.equal(rows[0].value.to, '/site/deployments/systems/orders/');
});

test('the page says when a deployment is unknown and when it cannot be loaded', () => {
    assert.match(MESSAGES.unknown, /not known/);
    assert.match(MESSAGES.unknown, /next import/);
    assert.match(MESSAGES.unavailable, /could not be loaded/);
});
