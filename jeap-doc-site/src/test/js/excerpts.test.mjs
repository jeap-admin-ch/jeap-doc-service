import {test} from 'node:test';
import assert from 'node:assert/strict';
import {
    readEntry, contextPathOf, governanceUrl, scoreMarker, trendLabel, shortenComment, formatDate, formatDateTime,
    systemRows, componentEntry, complianceLine, sparkline, COMMENT_LIMIT,
    deploymentsUrl, excerptColumns, environmentLabel, isPageEnvironment, currentOn, versionParts, versionNote,
    formatShortDate, differsFromMain, deploymentState, stateText, deploymentRows, lastDeployment, deploymentSystems,
    deploymentVersion, deploymentsUrls, combineDeploymentExcerpts, COMPONENTS_PER_REQUEST,
} from '../../main/resources/site/src/components/Excerpts/model.mjs';

test('the placeholder is read, and anything else is not an excerpt', () => {
    assert.deepEqual(readEntry('{"page": "system", "system": "Orders", "environment": "prod", "components": ["a"]}\n'),
        {page: 'system', system: 'Orders', environment: 'prod', components: ['a']});
    assert.equal(readEntry('{not json'), null);
    assert.equal(readEntry('{"page": "message", "system": "Orders", "components": []}'), null);
    assert.equal(readEntry('{"page": "system", "system": "", "components": []}'), null);
    assert.equal(readEntry('{"page": "system", "system": "Orders", "components": [1]}'), null);
});

test('the context path is the base URL without the site, and the default site owns it', () => {
    assert.equal(contextPathOf('/docs/', 'default'), '/docs');
    assert.equal(contextPathOf('/', 'default'), '');
    assert.equal(contextPathOf('/docs/site/architecture/', 'architecture'), '/docs');
    assert.equal(contextPathOf('/site/architecture/', 'architecture'), '');
    assert.equal(governanceUrl('/docs', 'Orders & Co'), '/docs/ui-api/excerpts/governance/systems?system=Orders%20%26%20Co');
    assert.equal(governanceUrl('', 'a/b;c\\d%e'), '/ui-api/excerpts/governance/systems?system=a%2Fb%3Bc%5Cd%25e');
});

test('scores carry the governance site markers', () => {
    assert.equal(scoreMarker(80), '🟢');
    assert.equal(scoreMarker(79), '🟡');
    assert.equal(scoreMarker(50), '🟡');
    assert.equal(scoreMarker(49), '🔴');
    assert.equal(scoreMarker(null), '');
});

test('a trend is an arrow and a word, and nothing without one', () => {
    assert.deepEqual(trendLabel('UP'), {arrow: '↑', text: 'up'});
    assert.deepEqual(trendLabel('DOWN'), {arrow: '↓', text: 'down'});
    assert.deepEqual(trendLabel('STABLE'), {arrow: '→', text: 'stable'});
    assert.equal(trendLabel('NO_DATA'), null);
    assert.equal(trendLabel(null), null);
    assert.deepEqual(trendLabel('ODD'), {arrow: '', text: 'odd'});
});

test('a comment is joined with its first detail, cut, and counts the rest', () => {
    assert.deepEqual(shortenComment('Signature is not enforced', []), {text: 'Signature is not enforced', more: ''});
    assert.deepEqual(shortenComment('Outdated contracts', ['a uses 2.0.0', 'b uses 1.0.0', 'c uses 1.1.0']),
        {text: 'Outdated contracts: a uses 2.0.0', more: '+ 2 more'});
    assert.deepEqual(shortenComment(null, ['only detail']), {text: 'only detail', more: ''});
    const cut = shortenComment('x'.repeat(250), []);
    assert.equal(cut.text.length, COMMENT_LIMIT + 1);
    assert.ok(cut.text.endsWith('…'));
});

test('times are read in the offset the service delivered, not converted', () => {
    assert.equal(formatDateTime('2026-10-22T08:45:21+02:00'), '22.10.2026 08:45');
    assert.equal(formatDateTime('2026-10-22T23:45:21-05:00'), '22.10.2026 23:45');
    assert.equal(formatDate('2026-10-20T08:00:00+02:00'), '20.10.2026');
    assert.equal(formatDateTime(null), '');
    assert.equal(formatDate(undefined), '');
});

const excerpt = {
    components: [
        {name: 'core', score: 86, failingRules: []},
        {name: 'borderpanel', score: 78, failingRules: [{ruleId: 'r'}]},
        {name: 'archive', score: 86, failingRules: []},
        {name: 'unscored', score: null, failingRules: []},
        {name: 'not-in-the-model', score: 10, failingRules: []},
    ],
};

test('the system page lists the components of the model the answer knows, lowest score first, then by name', () => {
    assert.deepEqual(systemRows(excerpt, ['core', 'borderpanel', 'archive', 'unscored', 'unknown']).map(c => c.name),
        ['borderpanel', 'archive', 'core', 'unscored']);
    assert.deepEqual(systemRows(excerpt, ['unknown']), []);
    assert.deepEqual(systemRows(excerpt, ['Core', 'CORE']).map(c => c.name), ['core']);
    assert.deepEqual(systemRows(null, ['core']), []);
});

test('a component page shows its own entry, and nothing for one the answer does not know', () => {
    assert.equal(componentEntry(excerpt, 'core').score, 86);
    assert.equal(componentEntry(excerpt, 'Core').score, 86);
    assert.equal(componentEntry(excerpt, 'unknown'), null);
});

test('the line under the component table counts the further compliant rules and the paused or disabled ones', () => {
    assert.equal(complianceLine({compliant: 12, pausedOrDisabled: 0, failingRules: [{}]}), '12 further rules compliant.');
    assert.equal(complianceLine({compliant: 12, pausedOrDisabled: 2, failingRules: [{}]}),
        '12 further rules compliant, 2 paused or disabled.');
    assert.equal(complianceLine({compliant: 1, pausedOrDisabled: 0, failingRules: []}), '1 rule compliant.');
});

test('the history line spans the box from the oldest to the newest day', () => {
    assert.equal(sparkline([{score: 90}, {score: 80}], 100, 20), '0,0 100,20');
    assert.equal(sparkline([{score: 90}, {score: 90}, {score: 90}], 100, 20), '0,10 50,10 100,10');
    assert.equal(sparkline([{score: 90}], 100, 20), '');
});

// ---------------------------------------------------------------------------------------------------------------
// The deployment excerpt.
// ---------------------------------------------------------------------------------------------------------------

const SITE_ENVIRONMENTS = [
    {id: 'prod', label: 'Production', order: 4, main: true},
    {id: 'dev', label: 'Development', order: 1, main: false},
    {id: 'abn', label: 'Acceptance', order: 3, main: false},
    {id: 'ref', label: 'Reference', order: 2, main: false},
];

const ORDERS_API = {
    name: 'orders-api',
    system: {name: 'orders', link: '/site/deployments/systems/orders/'},
    link: '/site/deployments/systems/orders/components/orders-api/',
    current: [
        {environment: 'ABN', version: '0.2.0-20261021142817', deployedAt: '2026-10-22T10:28:14+02:00',
            state: 'SUCCESS', details: '/site/deployments/deployment/?id=abn-1'},
        {environment: 'PROD', version: '0.2.0-20260910082636', deployedAt: '2026-10-13T11:29:29+02:00',
            state: 'SUCCESS', details: '/site/deployments/deployment/?id=prod-1'},
        {environment: 'DEV', version: '0.2.0-20260910082636', deployedAt: '2026-09-11T08:00:00+02:00',
            state: 'SUCCESS', details: '/site/deployments/deployment/?id=dev-1'},
    ],
    lastDeployments: [
        {environment: 'REF', version: '0.2.0-20261022084313', startedAt: '2026-10-22T10:28:14+02:00',
            state: 'STARTED', undeployment: false, details: '/site/deployments/deployment/?id=ref-2'},
    ],
};

test('the deployment excerpt is read with one parameter per component, each encoded', () => {
    assert.equal(deploymentsUrl('/docs', ['orders-api', 'orders & co']),
        '/docs/ui-api/excerpts/deployments?component=orders-api&component=orders%20%26%20co');
    assert.equal(deploymentsUrl('', ['a/b']), '/ui-api/excerpts/deployments?component=a%2Fb');
});

test('the columns are the site environments in their configured order, with their labels', () => {
    assert.deepEqual(excerptColumns(SITE_ENVIRONMENTS).map(column => column.label),
        ['Development', 'Reference', 'Acceptance', 'Production']);
    assert.deepEqual(excerptColumns(SITE_ENVIRONMENTS).filter(column => column.main).map(column => column.id), ['prod']);
    assert.deepEqual(excerptColumns(undefined), []);
    assert.equal(excerptColumns([{id: 'x', order: 1}])[0].label, 'x');
});

test('a deployment-log environment is the site environment of the same name ignoring case', () => {
    const columns = excerptColumns(SITE_ENVIRONMENTS);
    assert.equal(currentOn(ORDERS_API, 'prod').details, '/site/deployments/deployment/?id=prod-1');
    assert.equal(currentOn(ORDERS_API, 'ref'), null);
    assert.equal(environmentLabel(columns, 'PROD'), 'Production');
    assert.equal(environmentLabel(columns, 'SANDBOX'), 'SANDBOX');
    assert.equal(isPageEnvironment({id: 'ref'}, 'REF'), true);
    assert.equal(isPageEnvironment({id: 'ref'}, 'prod'), false);
});

test('a version with a build time is shortened to x.y.z and its build day; any other is shown whole', () => {
    assert.deepEqual(versionParts('0.2.0-20261021142817'), {shown: '0.2.0', built: '21.10.'});
    assert.deepEqual(versionParts('5.22.0'), {shown: '5.22.0', built: null});
    assert.deepEqual(versionParts('3f9c2ab'), {shown: '3f9c2ab', built: null});
    assert.deepEqual(versionParts('1.2.3-2026102114281'), {shown: '1.2.3-2026102114281', built: null});
    assert.equal(versionNote(ORDERS_API.current[0]), 'build 21.10. · deployed 22.10.');
    assert.equal(versionNote({version: '5.22.0', deployedAt: '2026-10-13T11:29:29+02:00'}), 'deployed 13.10.');
    assert.equal(formatShortDate('2026-10-13T23:59:00+02:00'), '13.10.');
});

test('a version that differs from production is marked, but not in the production column or without one', () => {
    const columns = excerptColumns(SITE_ENVIRONMENTS);
    const main = columns.find(column => column.main);
    const column = id => columns.find(each => each.id === id);
    assert.equal(differsFromMain(ORDERS_API, column('abn'), main), true);
    assert.equal(differsFromMain(ORDERS_API, column('dev'), main), false);
    assert.equal(differsFromMain(ORDERS_API, column('prod'), main), false);
    assert.equal(differsFromMain(ORDERS_API, column('ref'), main), false);
    const notOnProd = {...ORDERS_API, current: ORDERS_API.current.filter(current => current.environment !== 'PROD')};
    assert.equal(differsFromMain(notOnProd, column('abn'), main), false);
    assert.equal(differsFromMain(ORDERS_API, column('abn'), null), false);
});

test('deployment states carry the markers of the deployment site, any other is its name in lower case', () => {
    assert.deepEqual(deploymentState('SUCCESS'), {marker: '✅', text: 'success'});
    assert.deepEqual(deploymentState('FAILURE'), {marker: '❌', text: 'failed'});
    assert.deepEqual(deploymentState('CANCELLED'), {marker: '⚪', text: 'cancelled'});
    assert.deepEqual(deploymentState('STARTED'), {marker: '⏳', text: 'running'});
    assert.deepEqual(deploymentState('ROLLED_BACK'), {marker: '', text: 'rolled_back'});
    assert.equal(stateText('STARTED'), '⏳ running');
    assert.equal(stateText(null), '');
});

test('the system page lists the components the answer knows, sorted by name, and nothing for the others', () => {
    const ordersWeb = {...ORDERS_API, name: 'orders-web', lastDeployments: []};
    const excerpt = {components: [ordersWeb, ORDERS_API]};
    assert.deepEqual(deploymentRows(excerpt, ['orders-web', 'Orders-API', 'orders-unknown']).map(row => row.name),
        ['orders-api', 'orders-web']);
    assert.deepEqual(deploymentRows({components: []}, ['orders-api']), []);
    assert.deepEqual(deploymentRows(null, ['orders-api']), []);
});

test('the last deployment of a system is the newest of all its components, with the component named', () => {
    const ordersWeb = {...ORDERS_API, name: 'orders-web', lastDeployments: [
        {environment: 'DEV', version: '1.0.0', startedAt: '2026-10-21T09:00:00+02:00', state: 'FAILURE'}]};
    assert.equal(lastDeployment([ordersWeb, ORDERS_API]).component, 'orders-api');
    assert.equal(lastDeployment([ordersWeb, ORDERS_API]).state, 'STARTED');
    assert.equal(lastDeployment([{...ORDERS_API, lastDeployments: []}]), null);
});

test('the last deployment is the newest moment, also where summer time ends and the offsets differ', () => {
    // 02:15+01:00 is 01:15Z, after 02:45+02:00, which is 00:45Z - though its text sorts before it.
    const ordersApi = {...ORDERS_API, lastDeployments: [
        {environment: 'REF', version: '1.0.0', startedAt: '2026-10-25T02:45:00+02:00', state: 'SUCCESS'}]};
    const ordersWeb = {...ORDERS_API, name: 'orders-web', lastDeployments: [
        {environment: 'REF', version: '2.0.0', startedAt: '2026-10-25T02:15:00+01:00', state: 'SUCCESS'}]};
    assert.equal(lastDeployment([ordersApi, ordersWeb]).component, 'orders-web');
    assert.equal(lastDeployment([ordersWeb, ordersApi]).component, 'orders-web');
});

test('more components than one request may name are read in several requests', () => {
    const names = Array.from({length: 2 * COMPONENTS_PER_REQUEST + 1}, (_, index) => `orders-${index}`);
    const urls = deploymentsUrls('/docs', names);
    assert.equal(urls.length, 3);
    assert.deepEqual(urls.map(url => new URL(url, 'http://host').searchParams.getAll('component').length),
        [COMPONENTS_PER_REQUEST, COMPONENTS_PER_REQUEST, 1]);
    assert.equal(urls[2], '/docs/ui-api/excerpts/deployments?component=orders-200');
    assert.deepEqual(deploymentsUrls('/docs', ['orders-api']), [deploymentsUrl('/docs', ['orders-api'])]);
    assert.deepEqual(deploymentsUrls('/docs', []), []);
});

test('the answers of several requests are one excerpt, and none where no answer has a component', () => {
    const ordersWeb = {...ORDERS_API, name: 'orders-web'};
    assert.deepEqual(combineDeploymentExcerpts([{components: [ORDERS_API]}, null, {components: [ordersWeb]}]),
        {components: [ORDERS_API, ordersWeb]});
    assert.equal(combineDeploymentExcerpts([null, {components: []}]), null);
    assert.equal(combineDeploymentExcerpts([]), null);
});

test('each system of the deployment log the components belong to is linked once', () => {
    const batch = {...ORDERS_API, name: 'orders-batch', system: {name: 'ops-orders', link: '/s/ops-orders/'}};
    const web = {...ORDERS_API, name: 'orders-web', system: {name: 'Orders', link: '/s/orders/'}};
    assert.deepEqual(deploymentSystems([ORDERS_API, batch, web]), [
        {name: 'orders', link: '/site/deployments/systems/orders/'}, {name: 'ops-orders', link: '/s/ops-orders/'}]);
});

test('an undeployment says so beside its version', () => {
    assert.equal(deploymentVersion({version: '1.0.0', undeployment: true}), '1.0.0 (undeployed)');
    assert.equal(deploymentVersion({version: '1.0.0', undeployment: false}), '1.0.0');
    assert.equal(deploymentVersion({version: null}), '–');
});
