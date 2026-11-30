import cytoscape from 'cytoscape';
import dagre from 'cytoscape-dagre';
import {expansionViewport} from './expansionViewport.mjs';
import {orderGroupChildren} from './layout.mjs';
import {nodeAppearance, foreignAppearance, pinnedAppearance, lightArrowColor} from './appearance.mjs';
import {presentationPan} from './presentation.mjs';
import {exportPng} from './pngExport.mjs';
import {prepareLegend} from './pngLegend';
cytoscape.use(dagre);

function wrap(label, kind) {
    if (kind === 'reaction' || kind === 'marker') return String(label);
    return String(label).split('\n').map(line => {
        if (line.startsWith('[') && line.endsWith(']')) return line;
        const words = line.split(/(?<=[a-z0-9])(?=[A-Z])|(?<=-)/);
        const rows = [''];
        for (const word of words) {
            if (rows.at(-1).length && rows.at(-1).length + word.length > (kind === 'message' ? 18 : 22)) rows.push('');
            rows[rows.length - 1] += word;
        }
        return rows.join('\n');
    }).join('\n');
}

const minimumZoom = 0.03;

const httpHeight = node => Math.max(60, node.data('displayLabel').split('\n')
    .reduce((lines, line) => lines + Math.max(1, Math.ceil(line.length / 22)), 0) * 20 + 20);

const groupPadding = node => node.data('displayLabel').split('\n').length * 18 + 18;

function graphStyle(dark) {
    const color = dark ? '#e5edf8' : '#172b4d';
    const arrow = dark ? '#9CA3AF' : lightArrowColor;
    const appearance = nodeAppearance(dark);
    return [
        {selector: 'node', style: {label: 'data(displayLabel)', color, 'font-family': 'system-ui, sans-serif',
            'font-size': 15, 'text-wrap': 'wrap', 'text-max-width': 180, 'text-valign': 'center',
            'text-overflow-wrap': 'anywhere', width: 210, height: 72,
            'background-color': dark ? '#25354d' : '#edf3fa', 'border-color': dark ? '#8296af' : '#8c9eb5', 'border-width': 1.5}},
        {selector: '[kind="message"]', style: {...appearance.message, 'text-max-width': 160,
            height: node => Math.max(72, node.data('displayLabel').split('\n')
                .reduce((lines, line) => lines + Math.max(1, Math.ceil(line.length / 18)), 0) * 20 + 24)}},
        {selector: '[kind="http"]', style: {...appearance.http, width: 200, height: httpHeight}},
        {selector: '[kind="interface"]', style: appearance.interface},
        {selector: '[kind="reaction"]', style: {...appearance.reaction, width: 130, height: 36}},
        {selector: '[kind="group"]', style: {...appearance.group, 'text-valign': 'top',
            'text-margin-y': node => groupPadding(node) - 8,
            'font-weight': 600, 'text-max-width': 210, 'min-width': 130, padding: groupPadding}},
        {selector: '[kind="marker"]', style: {...appearance.marker, width: 34, height: 34, 'font-weight': 700,
            'z-compound-depth': 'top', 'z-index': 10}},
        {selector: 'node[?pinned]', style: pinnedAppearance},
        {selector: 'node[?foreign][kind != "reaction"]', style: foreignAppearance},
        {selector: 'edge', style: {width: 'data(width)', 'line-color': arrow, 'target-arrow-color': arrow,
            'target-arrow-shape': 'triangle', 'arrow-scale': 1.15, 'curve-style': 'bezier', 'line-style': 'solid',
            // Keep left-to-right reaction arrows attached to the box edges, away from labels.
            'target-endpoint': edge => edge.target().data('kind') === 'reaction' ? '-50% 0%' : 'outside-to-node',
            'source-endpoint': edge => edge.source().data('kind') === 'reaction' ? '50% 0%' : 'outside-to-node'}},
    ];
}

export function render(container, elements, dark, onZoom, {onNodeMenu, onDismissMenu, onHover, onRestore, onExpand, viewport, actionFocus} = {}) {
    // Route between groups, then place their children inside. Dagre cannot route to compound parents.
    const parents = new Map(elements.filter(e => e.data.parent).map(e => [e.data.id, e.data.parent]));
    const children = new Map();
    for (const [child, parent] of parents) {
        if (!children.has(parent)) children.set(parent, []);
        children.get(parent).push(child);
    }
    const flat = elements.filter(e => !e.data.parent && !e.data.anchor).map(e => ({data: {...e.data,
        displayLabel: wrap(e.data.displayLabel ?? e.data.label ?? '', e.data.kind),
        ...(e.data.source ? {source: parents.get(e.data.source) ?? e.data.source,
            target: parents.get(e.data.target) ?? e.data.target} : {})}}));
    const layout = cytoscape({headless: true, styleEnabled: true, elements: flat,
        style: [{selector: 'node', style: {width: node => node.data('kind') === 'message' ? 190 : node.data('kind') === 'http' ? 200 : 280,
            height: node => node.data('kind') === 'http'
                ? httpHeight(node)
                : Math.max(120, (children.get(node.id())?.length ?? 0) * 54 + groupPadding(node) * 2)}}]});
    // Pack disconnected chains instead of letting dagre make one very tall column of unrelated nodes.
    const components = layout.elements().components().sort((a, b) => b.nodes().length - a.nodes().length);
    let x = 0, y = 0, rowHeight = 0;
    for (const component of components) {
        component.layout({name: 'dagre', rankDir: 'LR', nodeSep: 45, rankSep: 100, fit: false}).run();
        const bounds = component.boundingBox();
        if (x && x + bounds.w > 1500) { x = 0; y += rowHeight + 70; rowHeight = 0; }
        component.nodes().shift({x: x - bounds.x1, y: y - bounds.y1});
        x += bounds.w + 70;
        rowHeight = Math.max(rowHeight, bounds.h);
    }
    const orderedChildren = orderGroupChildren(children, parents, elements,
        new Map(layout.nodes().map(node => [node.id(), node.position()])));
    const positioned = elements.map(element => {
        const data = {...element.data, displayLabel: wrap(element.data.displayLabel ?? element.data.label ?? '', element.data.kind)};
        let position;
        if (!data.source) {
            const anchorParent = parents.get(data.anchor);
            position = {...layout.getElementById(data.parent ?? anchorParent ?? data.anchor ?? data.id).position()};
            if (anchorParent) position.y += (orderedChildren.get(anchorParent).indexOf(data.anchor) - (children.get(anchorParent).length - 1) / 2) * 54;
            if (data.parent) position.y += (orderedChildren.get(data.parent).indexOf(data.id) - (children.get(data.parent).length - 1) / 2) * 54;
            if (data.anchor) {
                const offset = anchorParent ? 65 + 17 + 4 : 118;
                position.x += data.direction === 'incoming' ? -offset : offset;
                // Reaction markers follow their own row, not the group's boundary.
                position.y += anchorParent ? (data.restore ? -10 : 10) : (data.restore ? -38 : 38);
            }
        }
        return {...element, data, position};
    });
    layout.destroy();
    const cy = cytoscape({container, elements: positioned, layout: {name: 'preset', fit: false},
        minZoom: minimumZoom, maxZoom: 3, autoungrabify: true, style: [
            ...graphStyle(dark),
            {selector: '.newlyExpanded', style: {'underlay-color': '#e8a23b', 'underlay-opacity': 0.35, 'underlay-padding': 7}},
        ]});
    // Group padding grows with its title; keep the action opener outside the actual frame.
    cy.nodes('[kind="marker"]').forEach(marker => {
        if (marker.data('explore')?.type !== 'show-actions') return;
        const group = cy.getElementById(marker.data('anchor'));
        const bounds = group.boundingBox({includeLabels: false, includeOverlays: false});
        marker.position('x', bounds.x2 + marker.outerWidth() / 2 + 6);
    });
    let activeGroup = viewport?.group, activeNode = viewport?.node;
    const groupOf = node => node.data('kind') === 'group' ? node : node.parent();
    const openNodeMenu = (node, position) => {
        if (!node.length) return;
        const target = node.data('kind') === 'marker'
            ? (node.data('anchor') ? cy.getElementById(node.data('anchor')) : groupOf(node)) : node;
        const group = groupOf(target);
        if (!target.length || !['reaction', 'group', 'message', 'http', 'interface'].includes(target.data('kind'))) return;
        activeGroup = group.id(); activeNode = target.id();
        position ??= target.renderedPosition();
        onHover?.(null);
        onNodeMenu?.({kind: target.data('kind'), id: target.id(), group: group.id(),
            label: target.data('displayLabel').replaceAll('\n', ' '), x: position.x, y: position.y});
    };
    cy.on('cxttap', 'node', event => openNodeMenu(event.target, event.renderedPosition));
    cy.on('tapstart pan zoom', () => { onDismissMenu?.(); onHover?.(null); });
    cy.on('tap', 'node', event => {
        const node = event.target;
        if (node.data('restore')) { onRestore?.(node.data('restore'), node.data('anchor') ?? node.parent().id()); return; }
        if (node.data('explore')) { onExpand?.(node.data('explore')); return; }
        activeGroup = groupOf(node).id(); activeNode = node.id();
    });
    cy.on('mouseover mousemove', 'edge, node[kind="reaction"], node[kind="marker"][tooltip]', event => {
        onHover?.({text: event.target.data('tooltip'), x: event.renderedPosition.x, y: event.renderedPosition.y});
    });
    cy.on('mouseout', 'edge, node[kind="reaction"], node[kind="marker"][tooltip]', () => onHover?.(null));
    cy.on('zoom', () => {
        if (cy.zoom() >= minimumZoom) cy.minZoom(minimumZoom);
        onZoom(Math.round(cy.zoom() * 100));
    });
    // A tiny fitted viewport is its own lower bound until zooming back into the normal range.
    // Restoring the normal minimum earlier makes Cytoscape's wheel/pinch zoom-out jump inward.
    const setViewport = (zoom, pan) => {
        try {
            cy.minZoom(Math.min(minimumZoom, zoom));
            cy.zoom(zoom); cy.pan(pan);
        } finally { cy.minZoom(Math.min(minimumZoom, cy.zoom())); }
    };
    const fit = () => { cy.stop(); cy.resize(); cy.fit(undefined, 45); onZoom(Math.round(cy.zoom() * 100)); };
    const reset = () => {
        fit();
        if (cy.zoom() > 1) cy.zoom(1);
        cy.center();
    };
    if (viewport?.restorePositions && viewport.positions) {
        const positions = new Map(viewport.positions);
        cy.batch(() => cy.nodes(':childless').positions(node => positions.get(node.id()) ?? node.position()));
    }
    if (viewport) {
        setViewport(viewport.zoom, presentationPan(viewport, cy.width(), cy.height()));
        onZoom(Math.round(cy.zoom() * 100));
    }
    else reset();
    let highlightTarget;
    // A semantic redraw may move nodes in model coordinates. Keep the action target at its screen position.
    if (actionFocus) {
        const target = actionFocus.candidates.map(candidate => ({...candidate, node: cy.getElementById(candidate.id)}))
            .find(candidate => candidate.node.length);
        if (target) {
            const position = target.node.position(), zoom = cy.zoom();
            const bounds = target.node.boundingBox({includeLabels: true, includeOverlays: false});
            const keepVisible = (desired, size, before, after) => {
                const low = 24 + before * zoom, high = size - 24 - after * zoom;
                return low <= high ? Math.max(low, Math.min(high, desired)) : size / 2;
            };
            cy.pan({x: keepVisible(target.point.x, cy.width(), position.x - bounds.x1, bounds.x2 - position.x) - position.x * zoom,
                y: keepVisible(target.point.y, cy.height(), position.y - bounds.y1, bounds.y2 - position.y) - position.y * zoom});
            if (actionFocus.hiding) highlightTarget = target.node;
            activeNode = target.id; activeGroup = groupOf(target.node).id();
        }
    }
    let highlightTimer;
    const highlight = elements => {
        clearTimeout(highlightTimer);
        cy.elements().removeClass('newlyExpanded');
        elements.addClass('newlyExpanded');
        highlightTimer = setTimeout(() => cy.elements().removeClass('newlyExpanded'), 1800);
    };
    if (highlightTarget) highlight(highlightTarget);
    if (actionFocus?.expanding) {
        const previous = new Set(actionFocus.visibleIds);
        const added = cy.elements().filter(node => node.data('kind') !== 'marker' && !previous.has(node.id()));
        const anchor = cy.getElementById(actionFocus.candidates[0]?.id);
        if (added.length && anchor.length) {
            const expansion = added.union(anchor).union(added.edges().connectedNodes());
            const next = expansionViewport({bounds: expansion.boundingBox({includeLabels: true}),
                width: cy.width(), height: cy.height(), zoom: cy.zoom(), pan: {...cy.pan()}, anchor: anchor.position()});
            const reducedMotion = window.matchMedia('(prefers-reduced-motion: reduce)').matches;
            if (next.zoom < cy.minZoom() || reducedMotion) setViewport(next.zoom, next.pan);
            else cy.animate({zoom: next.zoom, pan: next.pan}, {duration: 250});
            highlight(added.union(added.connectedEdges()));
        }
    }
    // A pointer gesture takes precedence over the automatic viewport movement.
    const stopFollowing = event => {
        if (!event.target.closest('[data-png-download]')) cy.stop();
    };
    const gestureArea = container.closest('section') ?? container;
    gestureArea.addEventListener('pointerdown', stopFollowing);
    container.addEventListener('wheel', stopFollowing, {passive: true});
    const resize = new ResizeObserver(() => cy.resize());
    resize.observe(container);
    return {
        fit, reset,
        png: () => exportPng(cy, (container, elements) => cytoscape({
            container, elements, layout: {name: 'preset', fit: false}, style: graphStyle(false),
            pixelRatio: 1,
        }), prepareLegend),
        locate: ids => {
            let targets = cy.collection(ids.flatMap(id => cy.getElementById(id).toArray())).nodes();
            // A component is represented by its visible groups, whether their members are expanded or collapsed.
            const groups = targets.filter('[kind="group"]');
            if (groups.length) targets = groups;
            if (!targets.length) return;
            cy.stop(); onHover?.(null); onDismissMenu?.();
            const bounds = targets.boundingBox({includeLabels: true, includeOverlays: false, includeUnderlays: false});
            const fitZoom = Math.min(Math.max(1, cy.width() - 96) / Math.max(1, bounds.w),
                Math.max(1, cy.height() - 96) / Math.max(1, bounds.h));
            const zoom = Math.min(cy.maxZoom(), Math.max(1, cy.zoom()), fitZoom);
            const pan = {x: cy.width() / 2 - (bounds.x1 + bounds.x2) / 2 * zoom,
                y: cy.height() / 2 - (bounds.y1 + bounds.y2) / 2 * zoom};
            if (zoom < cy.minZoom() || window.matchMedia('(prefers-reduced-motion: reduce)').matches) setViewport(zoom, pan);
            else cy.animate({zoom, pan}, {duration: 250});
            activeNode = targets.first().id(); activeGroup = groupOf(targets.first()).id();
            highlight(targets);
        },
        actionFocus: (id, expanding = false, hiding = false) => {
            const node = cy.getElementById(id);
            if (!node.length) return {candidates: [{id, point: {x: cy.width() / 2, y: cy.height() / 2}}]};
            // Hiding follows the closest surviving upstream node, then downstream, before a group frame.
            // Include all distances so subgraph hiding can find a remaining pinned boundary.
            const walk = incoming => {
                const pending = node.union(node.children('[kind="reaction"]')).toArray();
                const seen = new Set(pending.map(n => n.id()));
                const found = [];
                for (let index = 0; index < pending.length; index++) {
                    const edges = incoming ? pending[index].incomers('edge') : pending[index].outgoers('edge');
                    for (const edge of edges) {
                        const next = incoming ? edge.source() : edge.target();
                        if (seen.has(next.id())) continue;
                        seen.add(next.id()); pending.push(next); found.push(next);
                    }
                }
                return cy.collection(found);
            };
            const candidates = (hiding ? node.union(walk(true)).union(walk(false)).union(node.parent())
                : node.union(node.parent()).union(node.connectedEdges().connectedNodes()))
                .filter(candidate => candidate.data('kind') !== 'marker');
            return {expanding, hiding, visibleIds: cy.elements().map(node => node.id()), candidates: candidates.map(candidate => ({id: candidate.id(), point: {...candidate.renderedPosition()}}))};
        },
        overview: () => ({bounds: cy.elements().boundingBox(),
            image: cy.png({full: true, maxWidth: 440, maxHeight: 320})}),
        observeViewport: listener => {
            const changed = () => listener(cy.extent());
            cy.on('pan zoom resize', changed); changed();
            return () => cy.off('pan zoom resize', changed);
        },
        observeChanges: listener => {
            cy.on('pan zoom', listener);
            return () => cy.off('pan zoom', listener);
        },
        centerAt: point => cy.pan({x: cy.width() / 2 - point.x * cy.zoom(), y: cy.height() / 2 - point.y * cy.zoom()}),
        viewport: () => ({zoom: cy.zoom(), pan: {...cy.pan()}, width: cy.width(), height: cy.height(),
            group: activeGroup, node: activeNode,
            positions: cy.nodes(':childless').map(node => [node.id(), {...node.position()}])}),
        openNodeMenu: () => {
            const node = activeNode ? cy.getElementById(activeNode) : cy.collection();
            openNodeMenu(node.length ? node : activeGroup ? cy.getElementById(activeGroup) : cy.nodes('[kind="group"]').first());
        },
        zoom: factor => {
            if (factor < 1 && cy.zoom() <= cy.minZoom()) return;
            cy.zoom({level: Math.max(cy.minZoom(), Math.min(cy.maxZoom(), cy.zoom() * factor)),
                renderedPosition: {x: cy.width() / 2, y: cy.height() / 2}});
        },
        pan: (x, y) => cy.panBy({x, y}),
        destroy: () => { clearTimeout(highlightTimer); gestureArea.removeEventListener('pointerdown', stopFollowing); container.removeEventListener('wheel', stopFollowing); resize.disconnect(); cy.destroy(); },
    };
}
