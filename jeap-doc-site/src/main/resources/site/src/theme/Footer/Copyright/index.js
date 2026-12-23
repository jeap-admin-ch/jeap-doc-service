import React, {useEffect, useState} from 'react';
import useDocusaurusContext from '@docusaurus/useDocusaurusContext';
import {contextPathOf} from '../../../components/Excerpts/model.mjs';
import {TIMEOUT_MS, serviceUrl, versionOf, runningNote} from '../../../components/ServiceVersion/model.mjs';

/**
 * The sentence the build wrote, and after it the version of the doc service that is running - read live, so that a
 * release does not change every page of every site. As text, not as markup: the original component injects the
 * configured string as HTML. Nothing is added where the version cannot be read, and nothing before the page has
 * mounted, so the first render is the one the build wrote.
 */
export default function FooterCopyright({copyright}) {
    const {siteConfig: {baseUrl, customFields: {docSite}}} = useDocusaurusContext();
    const url = serviceUrl(contextPathOf(baseUrl, docSite));
    const [version, setVersion] = useState(null);
    useEffect(() => {
        const controller = new AbortController();
        const timeout = setTimeout(() => controller.abort(), TIMEOUT_MS);
        fetch(url, {signal: controller.signal, credentials: 'same-origin', headers: {Accept: 'application/json'}})
            .then((response) => (response.ok ? response.json() : null))
            .then((answer) => setVersion(versionOf(answer)))
            .catch(() => setVersion(null))
            .finally(() => clearTimeout(timeout));
        return () => {
            clearTimeout(timeout);
            controller.abort();
        };
    }, [url]);
    return (
        <div className="footer__copyright" data-jeap-service-version={version ?? undefined}>
            {copyright}{runningNote(version)}
        </div>
    );
}
