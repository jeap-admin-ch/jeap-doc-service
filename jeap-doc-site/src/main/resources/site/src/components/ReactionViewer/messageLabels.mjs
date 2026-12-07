/** Published topics are normalized by ObservedMessage; preserve that value in the browser. */
export function knownTopic(message) {
    const topic = typeof message?.topic === 'string' ? message.topic : '';
    return topic || null;
}

export function topicLabel(message) {
    const topic = knownTopic(message);
    return topic ? `Topic: ${topic}` : 'Topic unknown';
}

export function messageName(message) {
    return message.messageType + (message.variant ? ` [${message.variant}]` : '');
}

export function messageLabel(message) {
    return messageName(message) + ` (${topicLabel(message)})`;
}

/** Search data excludes display-only wording, but preserves actual topic names. */
export function messageSearchText(message) {
    return [messageName(message), knownTopic(message)].filter(Boolean).join(' ');
}
