import {test} from 'node:test';
import assert from 'node:assert/strict';
import {
    COLUMNS, readStageEntry, stageUrl, rowsOf, truncationOf, emptyMessage,
} from '../../main/resources/site/src/components/DeploymentStage/model.mjs';

const BASE = '/docs/site/deployments/';

const DEPLOYED = {
    externalId: 'orders-api-PROD-41', undeployment: false, state: 'SUCCESS',
    startedAt: '2026-10-20T14:12:00Z', endedAt: '2026-10-20T14:15:05Z', startedBy: 'pipeline',
    system: 'orders', component: 'orders-api', deploymentTypes: ['CODE'], version: '2.4.0',
    links: {system: 'systems/orders/', component: 'systems/orders/components/orders-api/'},
};

test('the placeholder names the stage and its period, and anything else is not one', () => {
    assert.deepEqual(readStageEntry('{"environment":"PROD","period":"week"}\n'), {environment: 'PROD', period: 'week'});
    assert.deepEqual(readStageEntry('{"environment":"PROD"}'), {environment: 'PROD', period: null});
    assert.equal(readStageEntry('{"environment":" "}'), null);
    assert.equal(readStageEntry('{"environment":7}'), null);
    assert.equal(readStageEntry('{not json'), null);
    assert.equal(readStageEntry('null'), null);
});

test('the list is read per stage, with the name encoded', () => {
    assert.equal(stageUrl('/docs', {environment: 'PROD'}), '/docs/ui-api/deployment-log/stages?environment=PROD');
    assert.equal(stageUrl('', {environment: 'a&b c'}), '/ui-api/deployment-log/stages?environment=a%26b%20c');
});

test('a row has the cells of the generated list, each linking to the page of the site it names', () => {
    const [row] = rowsOf({deployments: [DEPLOYED]}, BASE, 'UTC');

    assert.equal(row.cells.length, COLUMNS.length);
    assert.deepEqual(row.cells, [
        {text: '2026-10-20 14:12:00', to: `${BASE}deployment/?id=orders-api-PROD-41`},
        {text: 'orders', to: `${BASE}systems/orders/`},
        {text: 'orders-api', to: `${BASE}systems/orders/components/orders-api/`},
        {code: '2.4.0', text: null},
        {text: 'CODE'},
        {text: 'SUCCESS'},
        {text: '3 min 5 s'},
        {text: 'pipeline'},
    ]);
});

test('the start is written in the zone the generated lists use', () => {
    const [row] = rowsOf({deployments: [DEPLOYED]}, BASE, 'Europe/Zurich');

    assert.equal(row.cells[0].text, '2026-10-20 16:12:00');
});

test('an undeployment says so, and what the answer does not know is unknown', () => {
    const [row] = rowsOf({deployments: [{
        externalId: 'catalog-PROD-7', undeployment: true, state: null, startedAt: null, endedAt: null,
        system: 'catalog', component: 7, deploymentTypes: ['CODE', 3], version: null, links: {},
    }]}, BASE, 'UTC');

    assert.deepEqual(row.cells.map((cell) => cell.text), [
        'catalog-PROD-7', 'catalog', '-', '- (undeployed)', 'UNDEPLOYMENT, CODE', '-', '', '-']);
    assert.deepEqual(row.cells.map((cell) => cell.to ?? null),
        [`${BASE}deployment/?id=catalog-PROD-7`, null, null, null, null, null, null, null]);
});

test('a version that was undeployed is code, with the note beside it', () => {
    const [row] = rowsOf({deployments: [{...DEPLOYED, undeployment: true}]}, BASE, 'UTC');

    assert.deepEqual(row.cells[3], {code: '2.4.0', text: '(undeployed)'});
});

test('nothing in the answer is trusted: a link leaving the site is dropped, a row without an id left out', () => {
    const rows = rowsOf({deployments: [
        {...DEPLOYED, links: {system: 'https://evil.example/', component: '../../admin/'}},
        {...DEPLOYED, externalId: ''},
        null,
    ]}, BASE, 'UTC');

    assert.equal(rows.length, 1);
    assert.equal(rows[0].cells[1].to, null);
    assert.equal(rows[0].cells[2].to, null);
    assert.deepEqual(rowsOf({deployments: 'none'}, BASE, 'UTC'), []);
    assert.deepEqual(rowsOf(null, BASE, 'UTC'), []);
});

test('the identifier is encoded in the link to its details', () => {
    const [row] = rowsOf({deployments: [{...DEPLOYED, externalId: 'a b&c'}]}, BASE, 'UTC');

    assert.equal(row.cells[0].to, `${BASE}deployment/?id=a%20b%26c`);
});

test('what the list leaves out is said as the generated lists said it, and nothing where it leaves out nothing', () => {
    assert.equal(truncationOf({total: 120}, 50, 'week'),
        '50 of 120 deployments in the last week are shown; 70 more are not listed.');
    assert.equal(truncationOf({total: 120}, 50, null), '50 of 120 deployments are shown; 70 more are not listed.');
    assert.equal(truncationOf({total: 50}, 50, 'week'), null);
    assert.equal(truncationOf({}, 3, 'week'), null);
    assert.equal(emptyMessage({environment: 'PROD', period: '2 weeks'}), 'No deployment started on PROD in the last 2 weeks.');
    assert.equal(emptyMessage({environment: 'PROD', period: null}), 'No deployment started on PROD in this period.');
});
