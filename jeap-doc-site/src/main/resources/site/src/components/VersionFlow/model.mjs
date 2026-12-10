/**
 * The layout of the version-flow diagram of a component, without React and without the browser.
 *
 * It is the layout the deployment log's Confluence pages drew: the stages side by side, time from the bottom up,
 * one row per moment a deployment started, and one line per version through its deployments in the order they
 * started. A version that comes back to a stage while another one is still there gets a lane of its own beside
 * it, so that two lines never run on top of each other.
 *
 * The generator writes the data as JSON in a `jeap-version-flow` block:
 *
 *     {"stages": ["REF", "ABN", "PROD"],
 *      "versions": [{"name": "1.2.0", "deployments": [["<external ID>", "REF", "2026-10-20T09:33:00Z", "SUCCESS"]]}]}
 *
 * `stages` in staging order, `versions` in the order the page lists them, and each deployment as
 * `[external ID, stage, start, state]` - positional, because the block is the largest part of a component page.
 */
import {formatDateTime} from '../DeploymentDetails/model.mjs';

export const LANGUAGE = 'jeap-version-flow';

export const LEFT = 150;
export const RIGHT = 300;
export const TOP = 50;
export const BOTTOM = 30;
export const ROW = 44;
export const STAGE_SPACING = 120;
export const LANE = 10;

/** How many line colors there are; a version takes them in turn. */
export const COLORS = 8;

/** The block as the generator wrote it, or null where it is not one. */
export function parse(source) {
    let data;
    try {
        data = JSON.parse(String(source ?? ''));
    } catch {
        return null;
    }
    if (!data || !Array.isArray(data.stages) || !Array.isArray(data.versions)) {
        return null;
    }
    const stages = data.stages.filter((stage) => typeof stage === 'string' && stage);
    const versions = data.versions
        .filter((version) => version && typeof version.name === 'string')
        .map((version) => ({
            name: version.name,
            deployments: (Array.isArray(version.deployments) ? version.deployments : [])
                .filter((deployment) => Array.isArray(deployment) && typeof deployment[1] === 'string'
                    && !Number.isNaN(Date.parse(deployment[2])))
                .map(([externalId, stage, startedAt, state]) => ({
                    externalId: typeof externalId === 'string' ? externalId : null,
                    stage, startedAt, state: typeof state === 'string' ? state : null,
                })),
        }));
    return {stages, versions};
}

/**
 * Where everything of the diagram is drawn.
 *
 * @param data     what {@link parse} read
 * @param timeZone the zone the site writes its times in; see `formatDateTime`
 */
export function layoutOf(data, timeZone) {
    const stages = [...(data?.stages ?? [])];
    for (const version of data?.versions ?? []) {
        for (const deployment of version.deployments) {
            if (!stages.includes(deployment.stage)) {
                stages.push(deployment.stage);
            }
        }
    }
    const flows = (data?.versions ?? []).map((version, index) => ({
        version: version.name,
        color: index % COLORS,
        points: version.deployments
            .map((deployment, order) => ({...deployment, time: Date.parse(deployment.startedAt), order}))
            .sort((one, other) => one.time - other.time || one.order - other.order),
    })).filter((flow) => flow.points.length > 0);

    const times = [...new Set(flows.flatMap((flow) => flow.points.map((point) => point.time)))].sort((a, b) => a - b);
    const ordinalOf = new Map(times.map((time, ordinal) => [time, ordinal]));
    flows.forEach((flow) => flow.points.forEach((point) => {
        point.ordinal = ordinalOf.get(point.time);
    }));
    const lanes = allocateLanes(flows);

    const stageX = new Map();
    let x = LEFT;
    for (const stage of stages) {
        stageX.set(stage, x);
        x += Math.max(STAGE_SPACING, 80 + ((lanes.get(stage) ?? 1) - 1) * LANE);
    }
    const yOf = (ordinal) => TOP + (times.length - 1 - ordinal) * ROW;
    const last = stages.at(-1);
    const width = stages.length === 0 ? LEFT + RIGHT
        : stageX.get(last) + RIGHT + Math.max(0, (lanes.get(last) ?? 1) - 1) * LANE;
    const height = TOP + BOTTOM + Math.max(0, times.length - 1) * ROW;
    const labels = rowLabels(times, timeZone);

    return {
        width,
        height,
        stages: stages.map((stage) => ({name: stage, x: stageX.get(stage)})),
        rows: times.map((time, ordinal) => ({y: yOf(ordinal), label: labels[ordinal]})),
        flows: flows.map((flow) => ({
            version: flow.version,
            color: flow.color,
            points: flow.points.map((point, index) => ({
                x: stageX.get(point.stage) + point.lane * LANE,
                y: yOf(point.ordinal),
                stage: point.stage,
                state: point.state,
                externalId: point.externalId,
                startedAt: point.startedAt,
                first: index === 0,
            })),
        })),
    };
}

/**
 * A lane per stage for every run of a version's consecutive points on that stage, the first lane free at the
 * run's start. Returns how many lanes each stage needs.
 */
function allocateLanes(flows) {
    const runsByStage = new Map();
    flows.forEach((flow, flowIndex) => {
        let run = null;
        for (const point of flow.points) {
            if (!run || run.stage !== point.stage) {
                run = {stage: point.stage, flowIndex, start: point.ordinal, end: point.ordinal, points: []};
                if (!runsByStage.has(point.stage)) runsByStage.set(point.stage, []);
                runsByStage.get(point.stage).push(run);
            } else {
                run.end = point.ordinal;
            }
            run.points.push(point);
        }
    });
    const lanes = new Map();
    runsByStage.forEach((runs, stage) => {
        runs.sort((one, other) => one.start - other.start || one.end - other.end || one.flowIndex - other.flowIndex);
        const laneEnds = [];
        for (const run of runs) {
            let lane = 0;
            while (lane < laneEnds.length && laneEnds[lane] >= run.start) lane++;
            laneEnds[lane] = run.end;
            run.points.forEach((point) => {
                point.lane = lane;
            });
        }
        lanes.set(stage, laneEnds.length);
    });
    return lanes;
}

/** To the minute, as the lists write a time; to the second where two rows would otherwise read the same. */
function rowLabels(times, timeZone) {
    const full = times.map((time) => formatDateTime(new Date(time).toISOString(), timeZone));
    const minutes = full.map((label) => label.slice(0, 16));
    const count = new Map();
    minutes.forEach((minute) => count.set(minute, (count.get(minute) ?? 0) + 1));
    return full.map((label, index) => (count.get(minutes[index]) > 1 ? label : minutes[index]));
}

/** What a point says when the reader points at it. */
export function tooltipOf(version, point, timeZone) {
    return [version, point.stage, formatDateTime(point.startedAt, timeZone), point.state ?? 'UNKNOWN'].join(' | ');
}

/** The mark beside a point: done, failed, cancelled, running. */
export function statusOf(state) {
    switch (state) {
        case 'SUCCESS': return {icon: '✓', kind: 'success'};
        case 'FAILURE': return {icon: '✕', kind: 'failure'};
        case 'CANCELLED': return {icon: '−', kind: 'cancelled'};
        case 'STARTED': return {icon: '◷', kind: 'started'};
        default: return {icon: '•', kind: 'unknown'};
    }
}

/** A version name as its label shows it: long ones are cut, the full name is in the tooltip. */
export function labelOf(version) {
    const name = String(version ?? '');
    return name.length > 38 ? `${name.slice(0, 37)}…` : name;
}
