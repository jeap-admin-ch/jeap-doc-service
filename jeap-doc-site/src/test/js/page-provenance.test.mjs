import {test} from 'node:test';
import assert from 'node:assert/strict';
import {sourceText} from '../../main/resources/site/src/components/PageProvenance/model.mjs';

test('a page written from the architecture model says so, also one that names no source', () => {
    assert.equal(sourceText('archrepo'), ' by the jEAP Doc Service from the architecture model');
    assert.equal(sourceText(undefined), ' by the jEAP Doc Service from the architecture model');
    assert.equal(sourceText(''), ' by the jEAP Doc Service from the architecture model');
});

test('a page written from another service names that service, not the architecture model', () => {
    assert.equal(sourceText('deployment-log-service'), ' by the jEAP Doc Service from the Deployment Log Service');
    assert.equal(sourceText('governance-service'), ' by the jEAP Doc Service from the Governance Service');
    assert.equal(sourceText('doc-service'), ' by the jEAP Doc Service, and not from an architecture model');
});

test('a source this version does not know claims none', () => {
    assert.equal(sourceText('something-new'), ' by the jEAP Doc Service');
    assert.equal(sourceText('toString'), ' by the jEAP Doc Service');
});
