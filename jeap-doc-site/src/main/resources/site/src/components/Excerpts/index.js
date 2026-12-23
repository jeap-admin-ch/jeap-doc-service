import React, {useEffect, useState} from 'react';
import useDocusaurusContext from '@docusaurus/useDocusaurusContext';
import {
    TIMEOUT_MS, LAST_DEPLOYMENTS, contextPathOf, governanceUrl, deploymentsUrls, combineDeploymentExcerpts, scoreMarker, trendLabel, shortenComment,
    formatDate, formatDateTime, systemRows, componentEntry, complianceLine, sparkline, excerptColumns, environmentLabel,
    isPageEnvironment, currentOn, versionParts, versionNote, differsFromMain, stateText, deploymentRows, lastDeployment,
    deploymentSystems, deploymentVersion,
} from './model.mjs';
import styles from './styles.module.css';

/**
 * Reads one excerpt once the page has mounted, from one request or several, whose answers {@code combine} makes
 * one excerpt of. Until every answer has arrived, and on any status but 200 and 204 - which has nothing to show -
 * an error or after {@link TIMEOUT_MS}, it hands back null - and the excerpt renders nothing: no frame, no spinner,
 * no message. A part of the excerpt is not shown as if it were the whole. Without a request nothing is read.
 */
function useExcerpt(urls, combine) {
    const [excerpt, setExcerpt] = useState(null);
    const key = urls.join('\n');
    useEffect(() => {
        if (urls.length === 0) return undefined;
        const controller = new AbortController();
        const timeout = setTimeout(() => controller.abort(), TIMEOUT_MS);
        Promise.all(urls.map(url => fetch(url, {signal: controller.signal, credentials: 'same-origin',
            cache: 'no-cache', headers: {Accept: 'application/json'}})
            .then(response => {
                if (response.status === 204) return null;
                if (response.status !== 200) throw new Error(`excerpt answered ${response.status}`);
                return response.json().then(payload => (payload && typeof payload === 'object' ? payload : null));
            })))
            .then(answers => setExcerpt(combine(answers)))
            .catch(() => setExcerpt(null))
            .finally(() => clearTimeout(timeout));
        return () => {
            clearTimeout(timeout);
            controller.abort();
        };
        // The requests are what the key names; a new array of the same requests reads nothing again.
        // eslint-disable-next-line react-hooks/exhaustive-deps
    }, [key, combine]);
    return excerpt;
}

const single = answers => answers[0] ?? null;

function Link({href, className, children}) {
    return href ? <a className={className} href={href}>{children}</a> : <span className={className}>{children}</span>;
}

function Frame({title, href, source, children, footer}) {
    return (
        <section className={styles.excerpt} data-pagefind-ignore="all" data-jeap-excerpt={title.toLowerCase()}>
            <header className={styles.header}>
                <h3 className={styles.title}>
                    <Link href={href}>{title}{href ? ' ↗' : ''}</Link>
                </h3>
                <span className={styles.source}><span className={styles.live} aria-hidden="true"/>{source}</span>
            </header>
            {children}
            <footer className={styles.footer}>{footer}</footer>
        </section>
    );
}

function Score({score, trend, history}) {
    const label = trendLabel(trend);
    const points = sparkline(history, 120, 24);
    return (
        <div className={styles.score}>
            <span className={styles.scoreValue}>
                {scoreMarker(score)} {typeof score === 'number' ? `${score} %` : '–'}
            </span>
            {label && <span className={styles.trend}>{label.arrow} {label.text}</span>}
            {points && (
                <span className={styles.history}>
                    <svg width="120" height="24" viewBox="-1 -1 122 26" aria-hidden="true">
                        <polyline points={points} fill="none" className={styles.historyLine}/>
                    </svg>
                    <span className={styles.historyLabel}>last 14 days</span>
                </span>
            )}
        </div>
    );
}

function sourceLine(excerpt) {
    const scored = formatDateTime(excerpt.scoredAt);
    return scored ? `live · scoring run of ${scored}` : 'live';
}

function SystemGovernance({excerpt, entry}) {
    const rows = systemRows(excerpt, entry.components);
    return (
        <Frame title="Governance" href={excerpt.link} source={sourceLine(excerpt)} footer={<>
            <Link className={styles.bottomLink} href={excerpt.link}>{excerpt.system} on the governance site →</Link>
            {excerpt.rulesOverview && <> · <a href={excerpt.rulesOverview}>Rules overview →</a></>}
        </>}>
            <Score score={excerpt.score} trend={excerpt.trend} history={excerpt.history}/>
            {rows.length > 0 && <div className="tableScroll"><table className={styles.table}>
                <thead><tr><th>Component</th><th>Score</th><th>Failing rules</th></tr></thead>
                <tbody>
                {rows.map(component => (
                    <tr key={component.name}>
                        <td><Link href={component.link}>{component.name}</Link></td>
                        <td className={styles.nowrap}>
                            {scoreMarker(component.score)} {typeof component.score === 'number' ? component.score : '–'}
                        </td>
                        <td>
                            {component.failingRules.length}
                            {component.failingRules.length > 0 && ' · '}
                            {component.failingRules.map((rule, index) => (
                                <React.Fragment key={rule.ruleId ?? index}>
                                    {index > 0 && ', '}
                                    <Link className={styles.rule} href={rule.link}>{rule.label}</Link>
                                </React.Fragment>
                            ))}
                        </td>
                    </tr>
                ))}
                </tbody>
            </table></div>}
        </Frame>
    );
}

function ComponentGovernance({excerpt, entry}) {
    const component = componentEntry(excerpt, entry.components[0]);
    if (!component) return null;
    return (
        <Frame title="Governance" href={component.link} source={sourceLine(excerpt)} footer={
            <Link className={styles.bottomLink} href={component.link}>{component.name} on the governance site →</Link>
        }>
            <Score score={component.score} trend={component.trend} history={component.history}/>
            {component.failingRules.length > 0 && (
                <div className="tableScroll"><table className={styles.table}>
                    <thead><tr><th>Failing rule</th><th>State</th><th>Comment</th><th>Since</th></tr></thead>
                    <tbody>
                    {component.failingRules.map((rule, index) => {
                        const comment = shortenComment(rule.comment, rule.details ?? []);
                        return (
                            <tr key={rule.ruleId ?? index}>
                                <td><Link className={styles.rule} href={rule.link}>{rule.label}</Link></td>
                                <td className={styles.nowrap}>❌ Non-compliant</td>
                                <td className={styles.comment}>
                                    {comment.text}{comment.more && <> <span className={styles.more}>{comment.more}</span></>}
                                </td>
                                <td className={styles.nowrap}>{formatDate(rule.since)}</td>
                            </tr>
                        );
                    })}
                    </tbody>
                </table></div>
            )}
            <p className={styles.compliance}>{complianceLine(component)}</p>
        </Frame>
    );
}

/** A column header of the deployment excerpt, which says so to a screen reader where it is the page's own. */
function EnvironmentHeader({column, current}) {
    return (
        <th className={current ? styles.currentEnvironment : undefined}>
            {column.label}
            {current && <span className={styles.visuallyHidden}> (current environment)</span>}
        </th>
    );
}

/** A version on the system page: shortened where it carries its build time, the whole one on hover. */
function VersionCell({component, column, mainColumn, current}) {
    const deployed = currentOn(component, column.id);
    const className = current ? styles.currentEnvironment : undefined;
    if (!deployed) {
        return <td className={className}>–</td>;
    }
    const {shown} = versionParts(deployed.version);
    return (
        <td className={className}>
            <Link className={styles.version} href={deployed.details}>
                <span title={deployed.version}>{shown}</span>
            </Link>
            {differsFromMain(component, column, mainColumn) && (
                <span className={styles.differs} title={`Differs from ${mainColumn.label}`}>
                    ≠ {mainColumn.id}
                </span>
            )}
            <span className={styles.versionNote}>{versionNote(deployed)}</span>
        </td>
    );
}

function deploymentSource(page) {
    return page === 'system' ? 'live · from the deployments site · current version per environment'
        : 'live · from the deployments site';
}

function SystemDeployments({excerpt, entry, columns}) {
    const rows = deploymentRows(excerpt, entry.components);
    if (rows.length === 0) return null;
    const systems = deploymentSystems(rows);
    const mainColumn = columns.find(column => column.main) ?? null;
    const newest = lastDeployment(rows);
    return (
        <Frame title="Deployments" href={systems[0]?.link} source={deploymentSource('system')} footer={
            systems.map((system, index) => (
                <React.Fragment key={system.name}>
                    {index > 0 && ' · '}
                    <Link className={styles.bottomLink} href={system.link}>{system.name} on the deployments site →</Link>
                </React.Fragment>
            ))
        }>
            <div className="tableScroll"><table className={styles.table}>
                <thead>
                <tr>
                    <th>Component</th>
                    {columns.map(column => (
                        <EnvironmentHeader key={column.id} column={column}
                                           current={isPageEnvironment(column, entry.environment)}/>
                    ))}
                </tr>
                </thead>
                <tbody>
                {rows.map(component => (
                    <tr key={component.name}>
                        <td><Link href={component.link}>{component.name}</Link></td>
                        {columns.map(column => (
                            <VersionCell key={column.id} component={component} column={column} mainColumn={mainColumn}
                                         current={isPageEnvironment(column, entry.environment)}/>
                        ))}
                    </tr>
                ))}
                </tbody>
            </table></div>
            {newest && (
                <p className={styles.compliance}>
                    Last deployment: {newest.component} <Link href={newest.details}>{deploymentVersion(newest)}</Link>
                    {' '}on {environmentLabel(columns, newest.environment)} · {formatDateTime(newest.startedAt)}
                    {newest.state && <> · {stateText(newest.state)}</>}
                </p>
            )}
        </Frame>
    );
}

function ComponentDeployments({excerpt, entry, columns}) {
    const component = componentEntry(excerpt, entry.components[0]);
    if (!component) return null;
    const lastDeployments = (component.lastDeployments ?? []).slice(0, LAST_DEPLOYMENTS);
    return (
        <Frame title="Deployments" href={component.link} source={deploymentSource('component')} footer={
            <Link className={styles.bottomLink} href={component.link}>{component.name} on the deployments site →</Link>
        }>
            <div className="tableScroll"><table className={styles.table}>
                <thead><tr><th>Environment</th><th>Current version</th><th>Deployed</th><th>State</th></tr></thead>
                <tbody>
                {columns.map(column => {
                    const deployed = currentOn(component, column.id);
                    const current = isPageEnvironment(column, entry.environment);
                    return (
                        <tr key={column.id} className={current ? styles.currentEnvironment : undefined}>
                            <td>
                                {column.label}
                                {current && <span className={styles.visuallyHidden}> (current environment)</span>}
                            </td>
                            <td>{deployed ? <Link href={deployed.details}>{deployed.version}</Link> : '–'}</td>
                            <td className={styles.nowrap}>{deployed ? formatDateTime(deployed.deployedAt) : ''}</td>
                            <td className={styles.nowrap}>{deployed ? stateText(deployed.state) : ''}</td>
                        </tr>
                    );
                })}
                </tbody>
            </table></div>
            {lastDeployments.length > 0 && <>
                <h4 className={styles.subheading}>Last deployments</h4>
                <div className="tableScroll"><table className={styles.table}>
                    <thead><tr><th>Started</th><th>Environment</th><th>Version</th><th>State</th></tr></thead>
                    <tbody>
                    {lastDeployments.map((deployment, index) => (
                        <tr key={deployment.details ?? index}>
                            <td className={styles.nowrap}>{formatDateTime(deployment.startedAt)}</td>
                            <td>{environmentLabel(columns, deployment.environment)}</td>
                            <td><Link href={deployment.details}>{deploymentVersion(deployment)}</Link></td>
                            <td className={styles.nowrap}>{stateText(deployment.state)}</td>
                        </tr>
                    ))}
                    </tbody>
                </table></div>
            </>}
        </Frame>
    );
}

/**
 * The live excerpts of a system's or a component's page, filled in from the placeholder the generator wrote:
 * the deployment excerpt, then the governance excerpt. Each is read on its own and shows nothing on its own.
 */
export default function Excerpts({entry}) {
    const {siteConfig: {baseUrl, customFields: {docSite, excerptEnvironments}}} = useDocusaurusContext();
    const contextPath = contextPathOf(baseUrl, docSite);
    const columns = excerptColumns(excerptEnvironments);
    const deployments = useExcerpt(deploymentsUrls(contextPath, entry.components), combineDeploymentExcerpts);
    const governance = useExcerpt([governanceUrl(contextPath, entry.system)], single);
    const system = entry.page === 'system';
    return (
        <>
            {deployments && columns.length > 0 && (system
                ? <SystemDeployments excerpt={deployments} entry={entry} columns={columns}/>
                : <ComponentDeployments excerpt={deployments} entry={entry} columns={columns}/>)}
            {governance && (system
                ? <SystemGovernance excerpt={governance} entry={entry}/>
                : <ComponentGovernance excerpt={governance} entry={entry}/>)}
        </>
    );
}
