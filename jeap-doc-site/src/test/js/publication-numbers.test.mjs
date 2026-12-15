import {test} from 'node:test';
import assert from 'node:assert/strict';
import {isStatus, rowsOf, spellOutDuration} from '../../main/resources/site/src/clientModules/publicationNumbers.model.mjs';

test('a duration is spelled out in whole seconds, and in minutes from one minute on', () => {
    assert.equal(spellOutDuration(0), '0 s');
    assert.equal(spellOutDuration(1499), '1 s');
    assert.equal(spellOutDuration(1500), '2 s', 'rounded, not cut off');
    assert.equal(spellOutDuration(59_400), '59 s');
    assert.equal(spellOutDuration(59_500), '1 min', 'a rounded minute has no seconds');
    assert.equal(spellOutDuration(92_000), '1 min 32 s');
    assert.equal(spellOutDuration(3_600_000), '60 min', 'no hours');
});

test('the rows are the duration of the run and of the site generator in it, and nothing else', () => {
    assert.deepEqual(rowsOf({generatedInMillis: 92_000, generatorMillis: 61_000, pageCount: 263, memoryBytes: 1}), [
        ['Generated in', '1 min 32 s'],
        ['Of which the site generator', '1 min 1 s'],
    ]);
});

test('only an object carrying both durations as finite numbers is a status', () => {
    assert.equal(isStatus({generatedInMillis: 92_000, generatorMillis: 61_000}), true);
    assert.equal(isStatus({generatedInMillis: 0, generatorMillis: 0}), true);

    assert.equal(isStatus(null), false);
    assert.equal(isStatus(undefined), false);
    assert.equal(isStatus('92000'), false);
    assert.equal(isStatus([92_000, 61_000]), false);
    assert.equal(isStatus({generatedInMillis: 92_000}), false, 'every number the table formats is checked');
    assert.equal(isStatus({generatedInMillis: 92_000, generatorMillis: '61000'}), false);
    assert.equal(isStatus({generatedInMillis: Number.NaN, generatorMillis: 61_000}), false);
    assert.equal(isStatus({generatedInMillis: Number.POSITIVE_INFINITY, generatorMillis: 61_000}), false);
});
