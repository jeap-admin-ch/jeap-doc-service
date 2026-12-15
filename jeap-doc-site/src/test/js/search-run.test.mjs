import {test} from 'node:test';
import assert from 'node:assert/strict';
import {runSearch} from '../../main/resources/site/src/components/SearchPage/search.mjs';

const COUNTS = {source: {generated: 3, markdown: 1, html: 0}};

/** An index whose searches answer from a list of outcomes, one per call, and that records what it was asked. */
function index(...outcomes) {
    const calls = [];
    const module = {
        options: async (options) => calls.push({options}),
        search: async (query, options) => {
            calls.push({query, filters: options.filters});
            const outcome = outcomes.shift();
            if (outcome instanceof Error) {
                throw outcome;
            }
            return outcome;
        },
    };
    return {module, calls};
}

function found(...urls) {
    return {results: urls.map((url) => ({data: async () => ({url})}))};
}

/** Runs one search and answers what the page was told, in order. */
async function run(pagefind, {isCurrent = () => true} = {}) {
    const told = [];
    await runSearch({
        pagefind,
        baseUrl: '/docs/',
        query: 'orders',
        filters: {environment: ['dev'], source: {any: ['markdown']}},
        countingFilters: {environment: ['dev'], source: [], subject: []},
        isCurrent,
        onResults: (shown) => told.push(['results', shown]),
        onUnavailable: () => told.push(['unavailable']),
        onCounts: (counts) => told.push(['counts', counts]),
    });
    return told;
}

test('a search shows its results first and then what each chip would bring, from a second search', async () => {
    const {module, calls} = index(found('/dev/guide/', '/dev/orders/'), {filters: COUNTS});

    const told = await run(async () => module);

    assert.deepEqual(told, [
        ['results', [{url: '/dev/guide/'}, {url: '/dev/orders/'}]],
        ['counts', COUNTS],
    ]);
    assert.deepEqual(calls, [
        {options: {baseUrl: '/docs/'}},
        {query: 'orders', filters: {environment: ['dev'], source: {any: ['markdown']}}},
        {query: 'orders', filters: {environment: ['dev'], source: [], subject: []}},
    ]);
});

test('a failed counting search keeps the results and gives no counts', async () => {
    const {module} = index(found('/dev/guide/'), new Error('The counting search failed.'));

    const told = await run(async () => module);

    assert.deepEqual(told, [['results', [{url: '/dev/guide/'}]], ['counts', null]]);
});

test('an index that cannot be loaded for counting keeps the results too', async () => {
    const {module} = index(found('/dev/guide/'));
    let loads = 0;

    const told = await run(async () => {
        loads += 1;
        if (loads === 2) {
            throw new Error('The module could not be loaded.');
        }
        return module;
    });

    assert.deepEqual(told, [['results', [{url: '/dev/guide/'}]], ['counts', null]]);
});

test('a failed first search is unavailable, and nothing is counted', async () => {
    const failedSearch = index(new Error('The index is broken.'));
    assert.deepEqual(await run(async () => failedSearch.module), [['unavailable']]);
    assert.equal(failedSearch.calls.filter((call) => call.query).length, 1);

    const missing = async () => {
        throw new Error('404');
    };
    assert.deepEqual(await run(missing), [['unavailable']]);

    const {module} = index({results: [{data: async () => { throw new Error('A fragment is missing.'); }}]});
    assert.deepEqual(await run(async () => module), [['unavailable']]);
});

test('a search a later one has overtaken tells the page nothing more from then on', async () => {
    const expected = [[], [], [['results', [{url: '/dev/guide/'}]]]];
    for (let checksBeforeOvertaken = 0; checksBeforeOvertaken < expected.length; checksBeforeOvertaken++) {
        const {module} = index(found('/dev/guide/'), {filters: COUNTS});
        let checks = 0;

        const told = await run(async () => module, {isCurrent: () => checks++ < checksBeforeOvertaken});

        assert.deepEqual(told, expected[checksBeforeOvertaken], `overtaken after ${checksBeforeOvertaken} checks`);
    }
});

test('a failure of a search a later one has overtaken is not reported either', async () => {
    const failing = index(new Error('The index is broken.'));
    assert.deepEqual(await run(async () => failing.module, {isCurrent: () => false}), []);

    let checks = 0;
    const countingFails = index(found('/dev/guide/'), new Error('The counting search failed.'));
    const told = await run(async () => countingFails.module, {isCurrent: () => checks++ < 2});
    assert.deepEqual(told, [['results', [{url: '/dev/guide/'}]]]);
});
