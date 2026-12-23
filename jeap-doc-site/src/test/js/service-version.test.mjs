import {test} from 'node:test';
import assert from 'node:assert/strict';
import {serviceUrl, versionOf, runningNote} from '../../main/resources/site/src/components/ServiceVersion/model.mjs';

test('the version is read below the context path of the service', () => {
    assert.equal(serviceUrl('/docs'), '/docs/ui-api/service');
    assert.equal(serviceUrl(''), '/ui-api/service');
});

test('only what looks like a release name is shown', () => {
    assert.equal(versionOf({version: '8.3.0'}), '8.3.0');
    assert.equal(versionOf({version: '8.3.0-SNAPSHOT'}), '8.3.0-SNAPSHOT');
    assert.equal(versionOf({version: null}), null);
    assert.equal(versionOf({version: '<b>8</b>'}), null);
    assert.equal(versionOf({version: 'x'.repeat(65)}), null);
    assert.equal(versionOf({version: 7}), null);
    assert.equal(versionOf(null), null);
});

test('the footer adds the running version after the sentence the build wrote, and nothing without one', () => {
    assert.equal(runningNote('8.3.0'), ' Running version 8.3.0.');
    assert.equal(runningNote(null), '');
});
