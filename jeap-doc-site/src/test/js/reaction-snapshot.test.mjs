import {test} from 'node:test';
import assert from 'node:assert/strict';
import {createSnapshotLoader, MissingSnapshot} from '../../main/resources/site/src/components/ReactionViewer/snapshot.mjs';

const snapshot = {formatVersion: 1, available: true, site: 'site', environment: 'dev', ownershipComplete: true,
    graph: {nodes: [], edges: []}};
const respond = (body, ok = true) => Promise.resolve({ok, json: () => Promise.resolve(body)});

test('variants share one request per URL, a failed request is retried on the next load, and a same-site unavailable marker is MissingSnapshot while a foreign one is a failure', async () => {
    const requests = [];
    const answers = [respond(null, false), respond(snapshot)];
    const load = createSnapshotLoader((url, options) => { requests.push([url, options]); return answers.shift(); });
    const pending = new Map();

    await assert.rejects(load(pending, '/reaction-graph.json', 'site', 'dev'), /Graph unavailable/);
    assert.equal(pending.size, 0);
    const first = load(pending, '/reaction-graph.json', 'site', 'dev');
    const second = load(pending, '/reaction-graph.json', 'site', 'dev');
    assert.equal(first, second);
    assert.ok((await first).nodes instanceof Map);
    assert.deepEqual(requests, [['/reaction-graph.json', {credentials: 'same-origin', cache: 'no-cache'}],
        ['/reaction-graph.json', {credentials: 'same-origin', cache: 'no-cache'}]]);

    const marker = {formatVersion: 1, site: 'site', environment: 'dev', available: false};
    const unavailable = createSnapshotLoader(() => respond(marker));
    await assert.rejects(unavailable(new Map(), '/dev/reaction-graph.json', 'site', 'dev'), MissingSnapshot);
    for (const [site, environment] of [['other', 'dev'], ['site', 'prod']]) {
        await assert.rejects(unavailable(new Map(), '/dev/reaction-graph.json', site, environment),
            error => !(error instanceof MissingSnapshot));
    }
    const unversioned = createSnapshotLoader(() => respond({available: false}));
    await assert.rejects(unversioned(new Map(), '/reaction-graph.json', 'site', 'dev'), error => !(error instanceof MissingSnapshot));
});
