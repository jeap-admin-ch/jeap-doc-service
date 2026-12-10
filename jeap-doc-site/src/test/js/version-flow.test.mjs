// The layout of the version-flow diagram - no npm install needed.
import test from 'node:test';
import assert from 'node:assert/strict';
import {parse, layoutOf, statusOf, labelOf, tooltipOf, LEFT, TOP, ROW, STAGE_SPACING, LANE} from
    '../../main/resources/site/src/components/VersionFlow/model.mjs';

const block = (versions, stages = ['REF', 'ABN', 'PROD']) => JSON.stringify({stages, versions});

const THREE_VERSIONS = parse(block([
    {name: '16.0.0', deployments: [
        ['d6', 'PROD', '2026-10-22T07:49:00Z', 'SUCCESS'],
        ['d5', 'ABN', '2026-10-22T07:43:00Z', 'SUCCESS'],
        ['d4', 'REF', '2026-10-22T07:33:00Z', 'SUCCESS']]},
    {name: '15.4.0', deployments: [
        ['d3', 'PROD', '2026-10-20T15:14:00Z', 'SUCCESS'],
        ['d2', 'PROD', '2026-10-20T10:13:00Z', 'FAILURE'],
        ['d1', 'REF', '2026-10-20T09:56:00Z', 'SUCCESS']]},
    {name: '15.3.0', deployments: [['d0', 'REF', '2026-10-19T09:00:00Z', 'SUCCESS']]},
]));

test('one line per version, one point per deployment', () => {
    const layout = layoutOf(THREE_VERSIONS, 'UTC');

    assert.deepEqual(layout.flows.map((flow) => flow.version), ['16.0.0', '15.4.0', '15.3.0']);
    assert.deepEqual(layout.flows.map((flow) => flow.points.length), [3, 3, 1]);
    assert.deepEqual(layout.flows.map((flow) => flow.color), [0, 1, 2]);
});

test('the stages side by side in the order delivered, time from the bottom up', () => {
    const layout = layoutOf(THREE_VERSIONS, 'UTC');

    assert.deepEqual(layout.stages, [
        {name: 'REF', x: LEFT}, {name: 'ABN', x: LEFT + STAGE_SPACING}, {name: 'PROD', x: LEFT + 2 * STAGE_SPACING}]);
    assert.equal(layout.rows.length, 7, 'one row per moment a deployment started');
    assert.equal(layout.rows[0].label, '2026-10-19 09:00', 'the oldest first in the list...');
    assert.equal(layout.rows[0].y, TOP + 6 * ROW, '...and at the bottom');
    assert.equal(layout.rows[6].y, TOP);
    const newest = layout.flows[0].points;
    assert.deepEqual(newest.map((point) => point.stage), ['REF', 'ABN', 'PROD'], 'a line in the order it started');
    assert.deepEqual(newest.map((point) => point.first), [true, false, false], 'the label at its first deployment');
});

test('a stage the block does not name is added after the others', () => {
    const layout = layoutOf(parse(block([{name: '1.0', deployments: [['x', 'DEV', '2026-10-19T09:00:00Z', 'SUCCESS']]}],
        ['REF'])), 'UTC');
    assert.deepEqual(layout.stages.map((stage) => stage.name), ['REF', 'DEV']);
});

test('the rows are written in the site zone, to the second where two would read the same', () => {
    const layout = layoutOf(parse(block([{name: '1.0', deployments: [
        ['a', 'REF', '2026-10-20T09:33:10Z', 'SUCCESS'], ['b', 'ABN', '2026-10-20T09:33:40Z', 'SUCCESS'],
        ['c', 'PROD', '2026-10-20T11:00:00Z', 'SUCCESS']]}])), 'Europe/Zurich');
    assert.deepEqual(layout.rows.map((row) => row.label),
        ['2026-10-20 11:33:10', '2026-10-20 11:33:40', '2026-10-20 13:00']);
});

test('two versions on one stage at the same time get a lane each', () => {
    const layout = layoutOf(parse(block([
        {name: '2.0', deployments: [['a', 'PROD', '2026-10-20T10:00:00Z', 'SUCCESS'], ['b', 'PROD', '2026-10-20T12:00:00Z', 'SUCCESS']]},
        {name: '1.0', deployments: [['c', 'PROD', '2026-10-20T11:00:00Z', 'SUCCESS'], ['d', 'PROD', '2026-10-20T13:00:00Z', 'SUCCESS']]},
    ], ['PROD'])), 'UTC');
    assert.deepEqual(layout.flows.map((flow) => flow.points[0].x), [LEFT, LEFT + LANE]);
});

test('a block that is not one draws nothing, and broken entries are left out', () => {
    assert.equal(parse('not json'), null);
    assert.equal(parse('{"versions": []}'), null);
    const data = parse(block([{name: '1.0', deployments: [['a', 'REF', 'yesterday', 'SUCCESS'], 'x', ['b', 'REF', '2026-10-20T10:00:00Z']]}]));
    assert.equal(data.versions[0].deployments.length, 1);
    assert.equal(data.versions[0].deployments[0].state, null);
    assert.equal(layoutOf(parse(block([{name: '1.0', deployments: []}])), 'UTC').flows.length, 0);
});

test('the marks, the labels and the tooltips', () => {
    assert.deepEqual(statusOf('SUCCESS'), {icon: '✓', kind: 'success'});
    assert.deepEqual(statusOf('FAILURE'), {icon: '✕', kind: 'failure'});
    assert.deepEqual(statusOf('SOMETHING'), {icon: '•', kind: 'unknown'});
    assert.equal(labelOf('1.0'), '1.0');
    assert.equal(labelOf('x'.repeat(50)), `${'x'.repeat(37)}…`);
    const point = layoutOf(THREE_VERSIONS, 'UTC').flows[1].points[1];
    assert.equal(tooltipOf('15.4.0', point, 'UTC'), '15.4.0 | PROD | 2026-10-20 10:13:00 | FAILURE');
});
