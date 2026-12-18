import {test} from 'node:test';
import assert from 'node:assert/strict';
import {markedHrefIn, marksOf, normalizedPath} from '../../main/resources/site/src/components/SidebarMarks/model.mjs';

const BASE = '/docs/site/deployments/';
const sidebar = [
    {type: 'link', label: 'Start page', href: BASE},
    {type: 'category', label: 'Systems', href: `${BASE}systems/`, items: [
        {type: 'link', label: 'Systems', href: `${BASE}systems/`},
        {type: 'link', label: 'Orders', href: `pathname://${BASE}systems/orders/`},
        {type: 'link', label: 'Shipping', href: `pathname://${BASE}systems/shipping/`},
    ]},
    {type: 'category', label: 'Stages', href: `${BASE}stages/`, items: [
        {type: 'link', label: 'Stages', href: `${BASE}stages/`},
        {type: 'link', label: 'DEV', href: `${BASE}stages/dev/`},
        {type: 'link', label: 'PROD', href: `${BASE}stages/prod/`},
    ]},
    {type: 'category', label: 'Changes', href: `${BASE}changes/`, items: [
        {type: 'link', label: 'PROD', href: `pathname://${BASE}changes/prod/`},
    ]},
];

test('a path is compared without the unchecked prefix, the query, and case, with a trailing slash', () => {
    assert.equal(normalizedPath('pathname:///Docs/Systems/Orders'), '/docs/systems/orders/');
    assert.equal(normalizedPath('/docs/stages/prod/?id=1#x'), '/docs/stages/prod/');
    assert.equal(normalizedPath(undefined), null);
});

test('the system is marked under Systems, and only it: one category is open at a time', () => {
    const marks = marksOf(BASE, 'systems/orders/', 'PROD');
    assert.deepEqual(sidebar.map((item) => markedHrefIn(item, marks)),
        [null, `pathname://${BASE}systems/orders/`, null, null]);
});

test('a system without a page has its stage marked under Stages instead', () => {
    assert.deepEqual(sidebar.map((item) => markedHrefIn(item, marksOf(BASE, null, 'PROD'))),
        [null, null, `${BASE}stages/prod/`, null]);
});

test('the stage is found by its label below the stages, ignoring case, never the stages index itself', () => {
    const marks = marksOf(BASE, null, 'prod ');
    assert.equal(markedHrefIn(sidebar[2], marks), `${BASE}stages/prod/`);
    assert.equal(markedHrefIn(sidebar[2], marksOf(BASE, null, 'Stages')), null);
    assert.equal(markedHrefIn(sidebar[3], marks), null, 'a label outside the stages is no stage');
});

test('a system without a page or a path that leaves the site marks nothing under Systems', () => {
    assert.equal(markedHrefIn(sidebar[1], marksOf(BASE, null, 'PROD')), null);
    assert.equal(markedHrefIn(sidebar[1], marksOf(BASE, '/systems/orders/', null)), null);
    assert.equal(marksOf(BASE, '//evil.example/', null), null);
});

test('without marks, nothing is marked', () => {
    assert.equal(marksOf(BASE, null, null), null);
    assert.deepEqual(sidebar.map((item) => markedHrefIn(item, null)), [null, null, null, null]);
});
