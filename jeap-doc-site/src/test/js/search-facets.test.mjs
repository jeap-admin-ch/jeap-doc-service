import {test} from 'node:test';
import assert from 'node:assert/strict';
import {
    FACETS, SOURCE, SUBJECT, countingFiltersOf, everything, filtersOf, isNarrowed, selectionFrom, toggled, writeInto,
} from '../../main/resources/site/src/data/searchFacets.mjs';

const ALL_SOURCES = ['generated', 'markdown', 'html'];
const ALL_SUBJECTS = ['system', 'component', 'library'];

test('a URL without a selection selects everything', () => {
    assert.deepEqual(selectionFrom(new URLSearchParams('q=orders')), {source: ALL_SOURCES, subject: ALL_SUBJECTS});
    assert.deepEqual(selectionFrom(new URLSearchParams('q=orders&source=')), {source: ALL_SOURCES, subject: ALL_SUBJECTS});
});

test('a shared URL opens with its selection, read from the comma-separated values', () => {
    assert.deepEqual(selectionFrom(new URLSearchParams('q=orders&source=markdown,html')),
        {source: ['markdown', 'html'], subject: ALL_SUBJECTS});
    assert.deepEqual(selectionFrom(new URLSearchParams('q=orders&source=markdown%2Chtml&subject=library')),
        {source: ['markdown', 'html'], subject: ['library']});
});

test('an unknown value in a URL is ignored, and one naming nothing known selects everything', () => {
    assert.deepEqual(selectionFrom(new URLSearchParams('source=markdown,pdf,,')).source, ['markdown']);
    assert.deepEqual(selectionFrom(new URLSearchParams('source=pdf')).source, ALL_SOURCES);
});

test('a search is scoped to the environment and sends only the groups the reader narrowed, as any-of', () => {
    assert.deepEqual(filtersOf(everything(), 'dev'), {environment: ['dev']});
    assert.deepEqual(filtersOf({source: ['markdown', 'html'], subject: ALL_SUBJECTS}, 'dev'),
        {environment: ['dev'], source: {any: ['markdown', 'html']}});
    assert.deepEqual(filtersOf({source: ['generated'], subject: ['system', 'library']}, 'prod'),
        {environment: ['prod'], source: {any: ['generated']}, subject: {any: ['system', 'library']}});
});

test('a site without environments searches the whole index, and a missing group counts as everything', () => {
    assert.deepEqual(filtersOf(everything(), null), {});
    assert.deepEqual(filtersOf({}, null), {});
    assert.deepEqual(filtersOf({source: ['html']}, null), {source: {any: ['html']}});
});

test('the navbar box sends only its own group', () => {
    assert.deepEqual(filtersOf({source: ['generated'], subject: ['system']}, 'dev', [SOURCE]),
        {environment: ['dev'], source: {any: ['generated']}});
});

test('the counting search names every group empty, so it narrows nothing but answers a count for each', () => {
    assert.deepEqual(countingFiltersOf('dev'), {environment: ['dev'], source: [], subject: []});
    assert.deepEqual(countingFiltersOf(null), {source: [], subject: []});
    assert.deepEqual(countingFiltersOf('dev', [SOURCE]), {environment: ['dev'], source: []});
});

test('a selection is written into the URL, and a group with everything selected is removed from it', () => {
    const parameters = new URLSearchParams('q=orders&env=dev&subject=system');

    writeInto(parameters, {source: ['markdown', 'html'], subject: ALL_SUBJECTS});

    assert.equal(parameters.toString(), 'q=orders&env=dev&source=markdown%2Chtml');
    assert.equal(writeInto(new URLSearchParams('q=orders&source=html'), everything()).toString(), 'q=orders');
});

test('a selection read back from the URL it was written into is the same selection', () => {
    const selection = {source: ['generated', 'html'], subject: ['component']};

    assert.deepEqual(selectionFrom(writeInto(new URLSearchParams(), selection)), selection);
});

test('a chip turned off leaves the others, and turned on again takes its place in the order of the group', () => {
    const off = toggled(everything(), SOURCE, 'generated');
    assert.deepEqual(off.source, ['markdown', 'html']);
    assert.deepEqual(off.subject, ALL_SUBJECTS);

    assert.deepEqual(toggled(off, SOURCE, 'generated').source, ALL_SOURCES);
    assert.deepEqual(toggled({source: ['html']}, SOURCE, 'generated').source, ['generated', 'html']);
});

test('the last selected chip of a group stays selected', () => {
    const selection = {source: ['generated'], subject: ALL_SUBJECTS};

    assert.equal(toggled(selection, SOURCE, 'generated'), selection);
    assert.deepEqual(toggled(selection, SUBJECT, 'library').subject, ['system', 'component']);
});

test('the reset selects everything again, and only a narrowed selection offers it', () => {
    assert.deepEqual(everything(), {source: ALL_SOURCES, subject: ALL_SUBJECTS});
    assert.deepEqual(everything([SOURCE]), {source: ALL_SOURCES});
    assert.equal(isNarrowed(everything()), false);
    assert.equal(isNarrowed({}), false);
    assert.equal(isNarrowed({source: ['markdown'], subject: ALL_SUBJECTS}), true);
    assert.equal(isNarrowed({source: ALL_SOURCES, subject: ['library']}), true);
    assert.equal(isNarrowed({source: ALL_SOURCES, subject: ['library']}, [SOURCE]), false);
});

test('the results page offers both groups and the navbar box the source group', () => {
    assert.deepEqual(FACETS, [SOURCE, SUBJECT]);
    assert.deepEqual(SOURCE.values.map((value) => value.label), ['Generated', 'Uploaded MD', 'Uploaded HTML']);
    assert.deepEqual(SUBJECT.values.map((value) => value.label), ['System', 'Component', 'Library']);
});
