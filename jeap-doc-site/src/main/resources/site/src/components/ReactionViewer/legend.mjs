const kinds = {message: 'Message', http: 'REST', interface: 'Interface', reaction: 'Reaction',
    group: 'Group', marker: 'Hidden reactions'};

/** The legend explains the kinds on the canvas; REST is always listed. */
export function legendEntries(elements) {
    const present = new Set(elements.map(element => element.data.kind));
    present.add('http');
    return {
        kinds: Object.entries(kinds).filter(([kind]) => present.has(kind)).map(([kind, label]) => ({kind, label})),
        pinned: elements.some(element => element.data.pinned),
        foreign: elements.some(element => element.data.foreign),
        bundled: elements.some(element => element.data.bundled),
    };
}
