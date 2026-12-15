import {test} from 'node:test';
import assert from 'node:assert/strict';
import {claimRestoreNotice, feedbackOf, withoutViewFragment} from '../../main/resources/site/src/components/ReactionViewer/feedback.mjs';

test('PNG and restore errors outrank address warnings, which outrank copy confirmations', () => {
    const copied = {copyFeedback: {message: 'Code copied'}};
    assert.deepEqual(feedbackOf({}), {message: undefined, tone: ''});
    assert.deepEqual(feedbackOf(copied), {message: 'Code copied', tone: ''});
    assert.deepEqual(feedbackOf({...copied, addressError: 'compression failed'}), {message: 'compression failed', tone: 'warning'});
    assert.deepEqual(feedbackOf({...copied, addressError: 'compression failed', notice: 'cannot be restored'}),
        {message: 'cannot be restored', tone: 'error'});
    assert.deepEqual(feedbackOf({...copied, addressError: 'compression failed', notice: 'cannot be restored', pngError: 'PNG failed'}),
        {message: 'PNG failed', tone: 'error'});
});

test('an encoding failure removes only the reaction-view fragment', () => {
    assert.equal(withoutViewFragment('https://docs.example/dev/reactions/#reaction-view=d1.abc'), 'https://docs.example/dev/reactions/');
    assert.equal(withoutViewFragment('https://docs.example/dev/reactions/?q=1#reaction-view=d1.abc'), 'https://docs.example/dev/reactions/?q=1');
    assert.equal(withoutViewFragment('https://docs.example/dev/reactions/#runtime-view'), null);
    assert.equal(withoutViewFragment('https://docs.example/dev/reactions/'), null);
});

test('an unaddressed link error is reported by the first viewer only; addressed errors only by their own viewer', () => {
    const notices = new Map(), first = {}, second = {};
    const unaddressed = Object.assign(new Error('This view cannot be restored on the current graph.'), {unaddressed: true});
    assert.equal(claimRestoreNotice(notices, '#a', first, unaddressed), true);
    assert.equal(claimRestoreNotice(notices, '#a', second, unaddressed), false);
    assert.equal(claimRestoreNotice(notices, '#a', first, unaddressed), true);
    assert.equal(claimRestoreNotice(notices, '#b', second, unaddressed), true);
    // Only the addressed viewer receives an addressed error; it never claims the link for later viewers.
    const addressed = new Error('This view cannot be restored on the current graph.');
    assert.equal(claimRestoreNotice(notices, '#c', second, addressed), true);
    assert.equal(notices.has('#c'), false);
});
