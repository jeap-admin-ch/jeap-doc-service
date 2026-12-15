import {test} from 'node:test';
import assert from 'node:assert/strict';
import {clampHeight, insidePathOf, sourceOf} from '../../main/resources/site/src/theme/DocItem/Content/microsite.mjs';

const MICROSITE = '/microsites/catalog/arc42/2-constraints/reference/';

test('the frame opens the entry point, below the base URL the site is served at', () => {
    assert.equal(sourceOf(MICROSITE, '/', '', 'light'), '/microsites/catalog/arc42/2-constraints/reference/');
    assert.equal(sourceOf(MICROSITE, '/docs/site/handbook/', '', 'light'),
        '/docs/site/handbook/microsites/catalog/arc42/2-constraints/reference/');
    assert.equal(sourceOf(MICROSITE, undefined, '', 'light'), MICROSITE, 'no base URL is the host root');
});

test('a path in the query opens that page of the microsite, and the dark mode is passed on after it', () => {
    assert.equal(sourceOf(MICROSITE, '/', '?path=pages/properties.html', 'light'),
        `${MICROSITE}pages/properties.html`);
    assert.equal(sourceOf(MICROSITE, '/', '?path=pages/properties.html', 'dark'),
        `${MICROSITE}pages/properties.html?theme=dark`);
    assert.equal(sourceOf(MICROSITE, '/', '', 'dark'), `${MICROSITE}?theme=dark`);
});

test('a path is taken relative to the microsite, however many slashes it starts with', () => {
    assert.equal(insidePathOf('?path=/pages/properties.html'), 'pages/properties.html');
    assert.equal(insidePathOf('?path=///index.html'), 'index.html');
    assert.equal(insidePathOf('?path=pages%2Fproperties.html'), 'pages/properties.html');
});

test('a path that could leave the microsite falls back to the entry point', () => {
    for (const path of ['../../somewhere-else.html', 'pages/../../x.html', './index.html', 'pages/./x.html',
        'pages\\..\\x.html', 'pages//x.html', '%2E%2E/x.html']) {
        assert.equal(insidePathOf(`?path=${path}`), '', path);
        assert.equal(sourceOf(MICROSITE, '/', `?path=${path}`, 'light'), MICROSITE, path);
    }
});

test('no path, or an empty one, is the entry point', () => {
    assert.equal(insidePathOf(''), '');
    assert.equal(insidePathOf('?path='), '');
    assert.equal(insidePathOf('?other=pages/x.html'), '');
});

test('a microsite sets its own height, between 240 px and four screens', () => {
    assert.equal(clampHeight(1200, 800), 1200);
    assert.equal(clampHeight(100, 800), 240, 'never smaller than 240 px');
    assert.equal(clampHeight(99999, 800), 3200, 'never taller than four screens');
    assert.equal(clampHeight(500, 50), 240, 'the floor wins over a cap below it');
});
