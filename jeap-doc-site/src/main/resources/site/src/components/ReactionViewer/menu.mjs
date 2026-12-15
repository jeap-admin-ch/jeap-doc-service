/**
 * The sections and items of a node's context menu. Each item names its icon and what it does:
 * a link, a group change, a visibility or exploration action, or an exploration dialog.
 */
export function menuModel({kind, group, pinned, groupPinned, canExpand, canCollapse, canShowActions,
    allowPaths, destinations}) {
    const sections = [];
    if (destinations.length > 0 || !group) {
        sections.push({label: 'Documentation', items: destinations.length
            ? destinations.map(link => ({icon: 'documentation', label: link.label, href: link.href}))
            : [{icon: 'documentation', label: 'Documentation unavailable', disabled: true}]});
    }
    const visibility = [];
    if (group) {
        visibility.push({icon: canCollapse ? 'collapse' : 'expand', label: canCollapse ? 'Collapse group' : 'Expand group',
            disabled: !canCollapse && !canExpand, change: !canCollapse});
    }
    visibility.push({icon: pinned ? 'unpin' : 'pin', label: pinned ? 'Unpin' : 'Pin', action: 'pin'},
        {icon: 'hide', label: kind === 'group' ? groupPinned ? 'Unpin members and hide group' : 'Hide group'
            : pinned ? 'Unpin and hide' : 'Hide', action: 'hide'},
        {icon: 'outgoingHide', label: 'Hide outgoing paths', action: 'outgoing'},
        {icon: 'connectedHide', label: 'Hide connected subgraph', action: 'connected'});
    sections.push({label: 'Visibility', items: visibility});
    const exploration = [];
    if (kind === 'group') {
        exploration.push({icon: 'outgoing', label: 'Show outgoing actions', disabled: !canShowActions, action: 'show-actions'});
    }
    exploration.push({icon: 'focus', label: 'Focus', action: 'focus'},
        {icon: 'incoming', label: 'Expand incoming paths…', explore: 'incoming'},
        {icon: 'outgoing', label: 'Expand outgoing paths…', explore: 'outgoing'});
    if (allowPaths && ['message', 'http', 'interface'].includes(kind)) {
        exploration.push({icon: 'paths', label: 'Find paths from here', explore: 'paths'});
    }
    sections.push({label: 'Exploration', items: exploration});
    return sections;
}
