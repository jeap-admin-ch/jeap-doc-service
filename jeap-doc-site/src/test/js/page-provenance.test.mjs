import {test} from 'node:test';
import assert from 'node:assert/strict';
import {isLinkable, sourceText, whenOf} from '../../main/resources/site/src/components/PageProvenance/model.mjs';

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

test('a generated page names when its model was imported, and failing that when it was generated', () => {
    const imported = {doc_model_imported_at: '2026-08-26T10:15:30Z', doc_model_imported_at_display: '26.08.2026 12:15:30'};
    const generated = {doc_generated_at: '2026-08-27T08:00:00Z', doc_generated_at_display: '27.08.2026 10:00:00'};

    assert.deepEqual(whenOf({...imported, ...generated}), {what: 'imported', at: '26.08.2026 12:15:30'});
    assert.deepEqual(whenOf(generated), {what: 'generated', at: '27.08.2026 10:00:00'});
    assert.equal(whenOf({}), null);
});

test('a time without its display form is named as it was written', () => {
    assert.deepEqual(whenOf({doc_model_imported_at: '2026-08-26T10:15:30Z'}),
        {what: 'imported', at: '2026-08-26T10:15:30Z'});
    assert.deepEqual(whenOf({doc_model_imported_at_display: '', doc_generated_at: '2026-08-27T08:00:00Z'}),
        {what: 'generated', at: '2026-08-27T08:00:00Z'});
});

test('only an http or https repository becomes a link', () => {
    assert.equal(isLinkable('https://git.example.com/orders/orders-docs.git'), true);
    assert.equal(isLinkable('http://git.example.com/orders/orders-docs'), true);
});

test('a repository that is a name, a relative path or any other scheme stays text', () => {
    for (const repository of [
        'javascript:alert(1)',
        'JavaScript:alert(1)',
        ' javascript:alert(1)',
        'data:text/html,<script>alert(1)</script>',
        'vbscript:msgbox(1)',
        'git@git.example.com:orders/orders-docs.git',
        'ssh://git.example.com/orders/orders-docs.git',
        'file:///home/orders/orders-docs',
        '//git.example.com/orders/orders-docs',
        '/orders/orders-docs',
        '../orders-docs',
        'orders-docs',
        'https:git.example.com/orders',
        'https:/git.example.com/orders',
        ' https://git.example.com/orders',
        'HTTPS://git.example.com/orders',
        '',
    ]) {
        assert.equal(isLinkable(repository), false, repository);
    }
});
