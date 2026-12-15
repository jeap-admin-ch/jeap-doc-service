import {test} from 'node:test';
import assert from 'node:assert/strict';
import {decoded, excerptPieces, titleOf, trailOf} from '../../main/resources/site/src/components/SearchHit/model.mjs';

test('a result is called by its title, unescaped, and by its URL when it has none', () => {
    assert.equal(titleOf({url: '/orders/', meta: {title: 'List&lt;Order&gt; &amp; more'}}), 'List<Order> & more');
    assert.equal(titleOf({url: '/guide/', meta: {}}), '/guide/');
    assert.equal(titleOf({url: '/guide/', meta: {title: ''}}), '/guide/');
    assert.equal(titleOf({url: '/guide/'}), '/guide/');
});

test('character references come back as themselves, and one that is no character stays as written', () => {
    assert.equal(decoded('&lt;T&gt; &quot;a&quot; &apos;b&apos; &#123;x&#125; &#x7B;y&#X7d;'), '<T> "a" \'b\' {x} {y}');
    assert.equal(decoded('&nbsp; &copy;'), '&nbsp; &copy;');
    assert.equal(decoded('&#1114112; &#x110000;'), '&#1114112; &#x110000;');
    assert.equal(decoded('&amp;lt;'), '&lt;');
    assert.equal(decoded('no references & no semicolon'), 'no references & no semicolon');
});

test('a hit names its system, its component and its microsite, outermost first', () => {
    assert.deepEqual(trailOf({system: 'orders', name: 'orders-intake', microsite: 'Intake handbook'}),
        ['orders', 'orders-intake', 'Intake handbook']);
    assert.deepEqual(trailOf({system: 'catalog', name: 'catalog-client'}), ['catalog', 'catalog-client']);
    assert.deepEqual(trailOf({system: 'orders'}), ['orders']);
});

test('a hit from an older index names its component by the old key, and the new key wins over it', () => {
    assert.deepEqual(trailOf({system: 'orders', component: 'orders-intake'}), ['orders', 'orders-intake']);
    assert.deepEqual(trailOf({system: 'orders', name: 'orders-api', component: 'orders-intake'}),
        ['orders', 'orders-api']);
});

test('a page of the site itself has no trail', () => {
    assert.deepEqual(trailOf({title: 'The upload guide'}), []);
    assert.deepEqual(trailOf({system: ''}), []);
    assert.deepEqual(trailOf(undefined), []);
});

test('an excerpt is split on the marks the index emits, and every piece is decoded text', () => {
    assert.deepEqual(excerptPieces('apply <mark>backpressure</mark> to &lt;Order&gt; and <mark>more</mark>.'), [
        {text: 'apply ', marked: false},
        {text: 'backpressure', marked: true},
        {text: ' to <Order> and ', marked: false},
        {text: 'more', marked: true},
        {text: '.', marked: false},
    ]);
    assert.deepEqual(excerptPieces('<mark>first</mark>'), [
        {text: '', marked: false}, {text: 'first', marked: true}, {text: '', marked: false},
    ]);
    assert.deepEqual(excerptPieces('nothing matched'), [{text: 'nothing matched', marked: false}]);
});

test('markup in an excerpt stays text, also once its escaping is removed', () => {
    const pieces = excerptPieces('&lt;script&gt;alert(1)&lt;/script&gt; <mark>orders</mark> <b>bold</b>');

    assert.deepEqual(pieces, [
        {text: '<script>alert(1)</script> ', marked: false},
        {text: 'orders', marked: true},
        {text: ' <b>bold</b>', marked: false},
    ]);
});
