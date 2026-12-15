import {test} from 'node:test';
import assert from 'node:assert/strict';
import {menuModel} from '../../main/resources/site/src/components/ReactionViewer/menu.mjs';

const base = {pinned: false, groupPinned: false, canExpand: false, canCollapse: false, canShowActions: false,
    allowPaths: false, destinations: []};
const labels = model => model.map(section => [section.label, section.items.map(item => item.label)]);
const item = (model, label) => model.flatMap(section => section.items).find(each => each.label === label);

test('the menu offers Find paths only in the Explorer for interfaces, labels hide by pin state, shows Documentation unavailable without destinations, and disables expand or collapse by group state', () => {
    const message = menuModel({...base, kind: 'message'});
    assert.deepEqual(labels(message), [
        ['Documentation', ['Documentation unavailable']],
        ['Visibility', ['Pin', 'Hide', 'Hide outgoing paths', 'Hide connected subgraph']],
        ['Exploration', ['Focus', 'Expand incoming paths…', 'Expand outgoing paths…']]]);
    assert.equal(item(message, 'Documentation unavailable').disabled, true);
    for (const kind of ['message', 'http', 'interface']) {
        assert.deepEqual(item(menuModel({...base, kind, allowPaths: true}), 'Find paths from here'), {icon: 'paths', label: 'Find paths from here', explore: 'paths'});
    }
    assert.equal(item(menuModel({...base, kind: 'reaction', group: 'g', allowPaths: true}), 'Find paths from here'), undefined);
    assert.equal(item(menuModel({...base, kind: 'group', group: 'g', allowPaths: true}), 'Find paths from here'), undefined);

    const links = [{href: '/systems/a/', label: 'Go to event documentation (arc42)'}, {href: '/b/', label: 'Go to event documentation (alternative)'}];
    assert.deepEqual(menuModel({...base, kind: 'message', destinations: links})[0].items,
        [{icon: 'documentation', label: links[0].label, href: links[0].href}, {icon: 'documentation', label: links[1].label, href: links[1].href}]);

    const reaction = menuModel({...base, kind: 'reaction', group: 'g', pinned: true, canCollapse: true});
    assert.deepEqual(labels(reaction)[0], ['Visibility', ['Collapse group', 'Unpin', 'Unpin and hide', 'Hide outgoing paths', 'Hide connected subgraph']]);
    assert.deepEqual(item(reaction, 'Collapse group'), {icon: 'collapse', label: 'Collapse group', disabled: false, change: false});
    assert.deepEqual(item(reaction, 'Unpin'), {icon: 'unpin', label: 'Unpin', action: 'pin'});

    const group = menuModel({...base, kind: 'group', group: 'g', canExpand: true, destinations: [links[0]]});
    assert.deepEqual(labels(group), [
        ['Documentation', [links[0].label]],
        ['Visibility', ['Expand group', 'Pin', 'Hide group', 'Hide outgoing paths', 'Hide connected subgraph']],
        ['Exploration', ['Show outgoing actions', 'Focus', 'Expand incoming paths…', 'Expand outgoing paths…']]]);
    assert.deepEqual(item(group, 'Expand group'), {icon: 'expand', label: 'Expand group', disabled: false, change: true});
    assert.equal(item(group, 'Show outgoing actions').disabled, true);
    assert.equal(item(menuModel({...base, kind: 'group', group: 'g', canShowActions: true}), 'Show outgoing actions').disabled, false);
    assert.equal(item(menuModel({...base, kind: 'group', group: 'g', groupPinned: true}), 'Unpin members and hide group').action, 'hide');
    assert.equal(item(menuModel({...base, kind: 'group', group: 'g'}), 'Expand group').disabled, true);
    assert.equal(menuModel({...base, kind: 'group', group: 'g'})[0].label, 'Visibility');
});
