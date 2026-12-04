import {test} from 'node:test';
import assert from 'node:assert/strict';
import {
    KEYBOARD_STEP, MAX_WIDTH, MIN_WIDTH, STORAGE_KEY, clampWidth, pixelsOf, readStoredWidth, storeWidth, widthForKey,
} from '../../main/resources/site/src/components/SidebarResizeHandle/model.mjs';

const WIDE = 2000;

function memoryStorage(entries = {}) {
    const values = new Map(Object.entries(entries));
    return {
        getItem: key => values.has(key) ? values.get(key) : null,
        setItem: (key, value) => values.set(key, String(value)),
        removeItem: key => values.delete(key),
        values,
    };
}

const refusingStorage = {
    getItem: () => { throw new Error('denied'); },
    setItem: () => { throw new Error('denied'); },
    removeItem: () => { throw new Error('denied'); },
};

test('a width stays within the limits', () => {
    assert.equal(clampWidth(450, WIDE), 450);
    assert.equal(clampWidth(10, WIDE), MIN_WIDTH);
    assert.equal(clampWidth(5000, WIDE), MAX_WIDTH);
    assert.equal(clampWidth(333.6, WIDE), 334);
});

test('a width is never more than half the window, and never less than the minimum', () => {
    assert.equal(clampWidth(700, 1280), 640);
    assert.equal(clampWidth(700, 300), MIN_WIDTH);
});

test('a CSS length is read in pixels, and anything else is none', () => {
    assert.equal(pixelsOf('450px'), 450);
    assert.equal(pixelsOf(' 300px '), 300);
    assert.equal(pixelsOf('20rem'), null);
    assert.equal(pixelsOf(''), null);
    assert.equal(pixelsOf(undefined), null);
});

test('a stored width is read back and clamped to this window', () => {
    assert.equal(readStoredWidth(memoryStorage({[STORAGE_KEY]: '520'}), WIDE), 520);
    assert.equal(readStoredWidth(memoryStorage({[STORAGE_KEY]: '5000'}), WIDE), MAX_WIDTH);
    assert.equal(readStoredWidth(memoryStorage({[STORAGE_KEY]: '700'}), 1000), 500);
});

test('nothing stored, a stored value that is no number and a refusing storage are no width', () => {
    assert.equal(readStoredWidth(memoryStorage(), WIDE), null);
    assert.equal(readStoredWidth(memoryStorage({[STORAGE_KEY]: 'wide'}), WIDE), null);
    assert.equal(readStoredWidth(refusingStorage, WIDE), null);
});

test('a width is remembered, and forgotten again', () => {
    const storage = memoryStorage();
    storeWidth(storage, 480);
    assert.equal(storage.values.get(STORAGE_KEY), '480');
    storeWidth(storage, null);
    assert.equal(storage.values.has(STORAGE_KEY), false);
    assert.doesNotThrow(() => storeWidth(refusingStorage, 480));
});

test('the arrow keys step, Home and End go to the limits, Enter resets', () => {
    assert.equal(widthForKey('ArrowRight', 450, WIDE), 450 + KEYBOARD_STEP);
    assert.equal(widthForKey('ArrowLeft', 450, WIDE), 450 - KEYBOARD_STEP);
    assert.equal(widthForKey('ArrowLeft', MIN_WIDTH, WIDE), MIN_WIDTH);
    assert.equal(widthForKey('Home', 450, WIDE), MIN_WIDTH);
    assert.equal(widthForKey('End', 450, WIDE), MAX_WIDTH);
    assert.equal(widthForKey('End', 450, 1280), 640);
    assert.equal(widthForKey('Enter', 450, WIDE), 'reset');
});

test('any other key leaves the width alone', () => {
    assert.equal(widthForKey('a', 450, WIDE), null);
    assert.equal(widthForKey('Tab', 450, WIDE), null);
});
