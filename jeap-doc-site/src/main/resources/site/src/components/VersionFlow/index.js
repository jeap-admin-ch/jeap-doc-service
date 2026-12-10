import React, {useMemo} from 'react';
import useDocusaurusContext from '@docusaurus/useDocusaurusContext';
import {siteLink} from '../DeploymentDetails/model.mjs';
import {parse, layoutOf, tooltipOf, statusOf, labelOf, LEFT, RIGHT} from './model.mjs';
import styles from './styles.module.css';

/**
 * The version-flow diagram of a component page: one line per version through the stages it was deployed to, one
 * point per deployment, each linking to the deployment's details. Drawn from the page's `jeap-version-flow`
 * block - see the model for its format and its layout.
 */
export default function VersionFlow({source}) {
    const {siteConfig: {baseUrl, customFields: {displayTimeZone}}} = useDocusaurusContext();
    const layout = useMemo(() => {
        const data = parse(source);
        return data ? layoutOf(data, displayTimeZone) : null;
    }, [source, displayTimeZone]);
    if (!layout || layout.flows.length === 0) {
        return null;
    }
    return (
        <div className={styles.frame} data-jeap-version-flow="">
            <svg className={styles.diagram} role="img" aria-label="Deployments of each version over the stages"
                width={layout.width} height={layout.height} viewBox={`0 0 ${layout.width} ${layout.height}`}>
                {layout.rows.map((row) => (
                    <g key={row.y}>
                        <line className={styles.row} x1={LEFT - 10} y1={row.y} x2={layout.width - RIGHT + 20} y2={row.y}/>
                        <text className={styles.time} x={5} y={row.y + 4}>{row.label}</text>
                    </g>
                ))}
                {layout.stages.map((stage) => (
                    <g key={stage.name}>
                        <line className={styles.stage} x1={stage.x} y1={35} x2={stage.x} y2={layout.height - 10}/>
                        <text className={styles.stageName} x={stage.x} y={22} textAnchor="middle">{stage.name}</text>
                    </g>
                ))}
                {layout.flows.map((flow) => (
                    <g key={flow.version} className={styles[`flow${flow.color}`]} data-version={flow.version}>
                        {flow.points.length > 1 && (
                            <polyline className={styles.line}
                                points={flow.points.map((point) => `${point.x},${point.y}`).join(' ')}/>
                        )}
                        {flow.points.map((point, index) => (
                            <Point key={index} version={flow.version} point={point} baseUrl={baseUrl}
                                timeZone={displayTimeZone}/>
                        ))}
                    </g>
                ))}
            </svg>
        </div>
    );
}

function Point({version, point, baseUrl, timeZone}) {
    const status = statusOf(point.state);
    const label = labelOf(version);
    const content = (
        <g className={styles.point} data-stage={point.stage}>
            <title>{tooltipOf(version, point, timeZone)}</title>
            <circle className={styles.dot} cx={point.x} cy={point.y} r={6}/>
            <text className={`${styles.status} ${styles[status.kind]}`} x={point.x + 13} y={point.y + 6}>
                {status.icon}
            </text>
            {point.first && (
                <>
                    <rect className={styles.label} x={point.x + 39} y={point.y - 13} rx={4} height={23}
                        width={Math.max(48, Math.min(280, label.length * 7 + 14))}/>
                    <text className={styles.labelText} x={point.x + 46} y={point.y + 3}>{label}</text>
                </>
            )}
        </g>
    );
    const href = point.externalId ? siteLink(baseUrl, `deployment/?id=${encodeURIComponent(point.externalId)}`) : null;
    return href ? <a href={href}>{content}</a> : content;
}
