/** Reorder siblings only when a swap removes more edge crossings than it introduces. */
export function orderGroupChildren(children, parents, elements, positions) {
    const neighbours = new Map();
    const connect = (child, other) => {
        const parent = parents.get(child);
        if (!parent) return;
        const origin = positions.get(parent), target = positions.get(parents.get(other) ?? other);
        if (!origin || !target || target.x === origin.x) return;
        if (!neighbours.has(child)) neighbours.set(child, {left: [], right: []});
        neighbours.get(child)[target.x < origin.x ? 'left' : 'right'].push(target.y);
    };
    for (const {data} of elements) {
        if (!data.source) continue;
        connect(data.source, data.target);
        connect(data.target, data.source);
    }
    const crossings = (upper, lower) => {
        const a = neighbours.get(upper), b = neighbours.get(lower);
        if (!a || !b) return 0;
        let count = 0;
        for (const side of ['left', 'right']) {
            for (const y of a[side]) for (const otherY of b[side]) if (y > otherY) count++;
        }
        return count;
    };
    return new Map([...children].map(([group, members]) => {
        const ordered = [...members];
        // Each swap strictly reduces crossings; ties retain the existing order.
        let changed;
        do {
            changed = false;
            for (let index = 0; index + 1 < ordered.length; index++) {
                const a = ordered[index], b = ordered[index + 1];
                if (crossings(a, b) > crossings(b, a)) {
                    [ordered[index], ordered[index + 1]] = [b, a];
                    changed = true;
                }
            }
        } while (changed);
        return [group, ordered];
    }));
}

/** Break diagram labels at camel-case and hyphen boundaries; reaction and marker labels stay as they are. */
export function wrapLabel(label, kind) {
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

/**
 * Place children in their group's rows around the routed group position, and markers beside their anchor.
 * Positions are those of the routed top-level nodes; edges get no position.
 */
export function placeElements(elements, positions, orderedChildren) {
    const parents = new Map(elements.filter(e => e.data.parent).map(e => [e.data.id, e.data.parent]));
    return elements.map(element => {
        const data = element.data;
        let position;
        if (!data.source) {
            const anchorParent = parents.get(data.anchor);
            position = {...positions.get(data.parent ?? anchorParent ?? data.anchor ?? data.id)};
            if (anchorParent) position.y += (orderedChildren.get(anchorParent).indexOf(data.anchor) - (orderedChildren.get(anchorParent).length - 1) / 2) * 54;
            if (data.parent) position.y += (orderedChildren.get(data.parent).indexOf(data.id) - (orderedChildren.get(data.parent).length - 1) / 2) * 54;
            if (data.anchor) {
                const offset = anchorParent ? 65 + 17 + 4 : 118;
                position.x += data.direction === 'incoming' ? -offset : offset;
                // Reaction markers follow their own row, not the group's boundary.
                position.y += anchorParent ? (data.restore ? -10 : 10) : (data.restore ? -38 : 38);
            }
        }
        return {...element, position};
    });
}

/**
 * Hiding follows the closest surviving upstream node, then downstream, before the group frame.
 * All distances are included so that subgraph hiding can find a remaining pinned boundary.
 */
export function hidingFocusOrder(elements, id) {
    const nodes = new Map(), incoming = new Map(), outgoing = new Map(), reactions = new Map();
    const add = (map, key, value) => { if (!map.has(key)) map.set(key, []); map.get(key).push(value); };
    for (const {data} of elements) {
        if (data.source) { add(incoming, data.target, data.source); add(outgoing, data.source, data.target); }
        else {
            nodes.set(data.id, data);
            if (data.parent && data.kind === 'reaction') add(reactions, data.parent, data.id);
        }
    }
    if (!nodes.has(id)) return [];
    const walk = neighbours => {
        const pending = [id, ...(reactions.get(id) ?? [])];
        const seen = new Set(pending);
        const found = [];
        for (let index = 0; index < pending.length; index++) {
            for (const next of neighbours.get(pending[index]) ?? []) {
                if (seen.has(next)) continue;
                seen.add(next); pending.push(next); found.push(next);
            }
        }
        return found;
    };
    const parent = nodes.get(id).parent;
    return [...new Set([id, ...walk(incoming), ...walk(outgoing), ...(parent ? [parent] : [])])]
        .filter(candidate => nodes.get(candidate)?.kind !== 'marker');
}
