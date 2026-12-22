import React, {useMemo} from 'react';
import CodeBlock from '@theme-original/CodeBlock';
import ReactionViewer from '../../components/ReactionViewer';
import Excerpts from '../../components/Excerpts';
import DeploymentDetails from '../../components/DeploymentDetails';
import DeploymentStage from '../../components/DeploymentStage';
import VersionFlow from '../../components/VersionFlow';
import LastSeen from '../../components/LastSeen';
import {readEntry} from '../../components/Excerpts/model.mjs';
import {readLastSeenEntry} from '../../components/LastSeen/model.mjs';
import {readStageEntry} from '../../components/DeploymentStage/model.mjs';

export default function CodeBlockWrapper(props) {
    const excerpts = useMemo(() => (props.className === 'language-jeap-excerpts' ? readEntry(props.children) : undefined),
        [props.className, props.children]);
    const entry = useMemo(() => {
        if (props.className !== 'language-reaction-view') return null;
        const params = new URLSearchParams(String(props.children).trim());
        const componentLinks = params.getAll('componentLink').map(value => Object.fromEntries(new URLSearchParams(value)));
        const interfaceLinks = params.getAll('interfaceLink').map(value => Object.fromEntries(new URLSearchParams(value)));
        params.delete('componentLink');
        params.delete('interfaceLink');
        return {...Object.fromEntries(params), componentLinks, interfaceLinks};
    }, [props.className, props.children]);
    // The placeholder of the deployment details page: the details are read in the browser, never shown as code.
    if (props.className === 'language-jeap-deployment-details') {
        return <DeploymentDetails/>;
    }
    // The list of a stage page, read live: never shown as code, and nothing where the block names no stage.
    if (props.className === 'language-jeap-deployment-stage') {
        const stage = readStageEntry(props.children);
        return stage ? <DeploymentStage entry={stage}/> : null;
    }
    // The version flows of a component page, drawn from the data in the block rather than shown as it.
    if (props.className === 'language-jeap-version-flow') {
        return <VersionFlow source={props.children}/>;
    }
    // When the component was last seen, read live: never shown as code, and nothing where it cannot be read.
    if (props.className === 'language-jeap-last-seen') {
        const lastSeen = readLastSeenEntry(props.children);
        return lastSeen ? <LastSeen entry={lastSeen}/> : null;
    }
    // The placeholder of the live excerpts: never shown as code, and nothing at all where it cannot be read.
    if (excerpts !== undefined) {
        return excerpts ? <Excerpts entry={excerpts}/> : null;
    }
    if (entry && ['SYSTEM', 'COMPONENT', 'MESSAGE'].includes(entry.kind)) {
        return <ReactionViewer entry={entry}/>;
    }
    return <CodeBlock {...props}/>;
}
