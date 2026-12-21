import React, {useEffect, useState} from 'react';
import useDocusaurusContext from '@docusaurus/useDocusaurusContext';
import Admonition from '@theme/Admonition';
import {TIMEOUT_MS, contextPathOf} from '../Excerpts/model.mjs';
import {sightingOf, sightingsUrl} from './model.mjs';

/**
 * When an importer of the architecture repository last saw the page's component, and a warning where that is
 * longer ago than the stale limit. Read when the page is shown rather than written into it: the time moves
 * without the documentation moving. Nothing at all where it cannot be read.
 */
export default function LastSeen({entry}) {
    const {siteConfig: {baseUrl, customFields: {docSite}}} = useDocusaurusContext();
    const url = sightingsUrl(contextPathOf(baseUrl, docSite), entry);
    const [sighting, setSighting] = useState(null);
    useEffect(() => {
        const controller = new AbortController();
        const timeout = setTimeout(() => controller.abort(), TIMEOUT_MS);
        fetch(url, {signal: controller.signal, credentials: 'same-origin', cache: 'no-cache',
            headers: {Accept: 'application/json'}})
            .then(response => (response.status === 200 ? response.json() : null))
            .then(answer => setSighting(sightingOf(answer, entry.component)))
            .catch(() => setSighting(null))
            .finally(() => clearTimeout(timeout));
        return () => {
            clearTimeout(timeout);
            controller.abort();
        };
    }, [url, entry.component]);
    if (!sighting) return null;
    return (
        <div data-pagefind-ignore="all" data-jeap-last-seen="true">
            <p>Last seen: {sighting.lastSeen}</p>
            {sighting.stale && (
                <Admonition type="warning" title="Not seen recently">
                    <p>
                        No importer has seen this component since <code>{sighting.lastSeen}</code>. What is
                        documented here may describe something that no longer exists.
                    </p>
                </Admonition>
            )}
        </div>
    );
}
