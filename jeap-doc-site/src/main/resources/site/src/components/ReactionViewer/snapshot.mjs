import {readGraph} from './model.mjs';

/** The site's own marker says no snapshot was imported yet; anything else unreadable is a failure. */
export class MissingSnapshot extends Error {}

/** A page with many variants fetches and validates one snapshot, with independent view states. */
export function createSnapshotLoader(fetcher) {
    return (pending, url, site, environment) => {
        if (!pending.has(url)) {
            const request = fetcher(url, {credentials: 'same-origin', cache: 'no-cache'}).then(response => {
                if (!response.ok) throw new Error('Graph unavailable');
                return response.json();
            }).then(payload => {
                if (payload.formatVersion === 1 && payload.site === site && payload.environment === environment
                    && payload.available === false) throw new MissingSnapshot();
                return readGraph(payload, site, environment);
            });
            pending.set(url, request);
            request.catch(() => pending.delete(url));
        }
        return pending.get(url);
    };
}
