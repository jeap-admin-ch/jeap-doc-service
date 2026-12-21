import {test} from 'node:test';
import assert from 'node:assert/strict';
import {readLastSeenEntry, sightingOf, sightingsUrl} from '../../main/resources/site/src/components/LastSeen/model.mjs';

test('the placeholder is read, and anything else is not one', () => {
    assert.deepEqual(readLastSeenEntry('{"system": "Orders", "environment": "prod", "component": "orders-service"}\n'),
        {system: 'Orders', environment: 'prod', component: 'orders-service'});
    assert.equal(readLastSeenEntry('{not json'), null);
    assert.equal(readLastSeenEntry('{"system": "Orders", "environment": "prod"}'), null);
    assert.equal(readLastSeenEntry('{"system": "", "environment": "prod", "component": "a"}'), null);
    assert.equal(readLastSeenEntry('null'), null);
});

test('the sightings are read per system, with every name encoded', () => {
    assert.equal(sightingsUrl('/docs', {system: 'Orders & Co', environment: 'prod', component: 'a'}),
        '/docs/ui-api/architecture/component-sightings?environment=prod&system=Orders%20%26%20Co');
    assert.equal(sightingsUrl('', {system: 'a/b', environment: 'd?v', component: 'a'}),
        '/ui-api/architecture/component-sightings?environment=d%3Fv&system=a%2Fb');
});

test("the page's component is picked out of the answer, and nothing in it is trusted", () => {
    const answer = {components: [
        {name: 'orders-service', lastSeen: '2026-12-21 06:05:08', stale: false},
        {name: 'orders-ui', lastSeen: '2026-11-01 10:00:00', stale: true},
        {name: 'orders-batch', lastSeen: null, stale: false},
    ]};
    assert.deepEqual(sightingOf(answer, 'orders-service'), {lastSeen: '2026-12-21 06:05:08', stale: false});
    assert.deepEqual(sightingOf(answer, 'orders-ui'), {lastSeen: '2026-11-01 10:00:00', stale: true});
    assert.equal(sightingOf(answer, 'orders-batch'), null);
    assert.equal(sightingOf(answer, 'unknown'), null);
    assert.equal(sightingOf(null, 'orders-service'), null);
    assert.equal(sightingOf({components: 'x'}, 'orders-service'), null);
    assert.deepEqual(sightingOf({components: [null, {name: 'a', lastSeen: 'x', stale: 'yes'}]}, 'a'),
        {lastSeen: 'x', stale: false});
});
