import React from 'react';
import {flushSync} from 'react-dom';
import {createRoot} from 'react-dom/client';
import Legend from './Legend';
import {decodeImage} from './pngExport.mjs';

function symbolSource(symbol) {
    if (symbol instanceof HTMLImageElement) return symbol.src;
    const svg = symbol.cloneNode(true);
    svg.style.color = getComputedStyle(symbol).color;
    return 'data:image/svg+xml;charset=utf-8,' + encodeURIComponent(new XMLSerializer().serializeToString(svg));
}

export async function prepareLegend(elements, width) {
    const host = document.createElement('div');
    host.style.cssText = `position:fixed;top:0;left:0;width:${width}px;visibility:hidden;pointer-events:none`;
    host.setAttribute('aria-hidden', 'true');
    document.body.append(host);
    const root = createRoot(host);
    let legend;
    try {
        flushSync(() => root.render(<Legend dark={false} elements={elements} exported/>));
        const element = host.firstElementChild;
        const bounds = element.getBoundingClientRect();
        const style = getComputedStyle(element);
        const font = `${style.fontSize} ${style.fontFamily}`;
        const entries = Array.from(element.children, entry => {
            const rect = entry.getBoundingClientRect();
            const symbol = entry.firstElementChild;
            const label = document.createRange();
            label.selectNode(entry.lastChild);
            return {
                text: entry.textContent, x: label.getBoundingClientRect().left - bounds.left,
                center: (rect.top + rect.bottom) / 2 - bounds.top,
                symbol: symbol && {source: symbolSource(symbol), x: rect.left - bounds.left,
                    width: symbol.getBoundingClientRect().width, height: symbol.getBoundingClientRect().height},
            };
        });
        legend = {height: Math.ceil(bounds.height), font, color: style.color, border: style.borderTopColor, entries};
    } finally {
        root.unmount();
        host.remove();
    }
    const entries = await Promise.all(legend.entries.map(async entry => ({
        ...entry, image: entry.symbol && await decodeImage(entry.symbol.source),
    })));
    return {
        height: legend.height,
        draw(context, width) {
            context.fillStyle = legend.border;
            context.fillRect(0, 0, width, 1);
            context.font = legend.font;
            context.fillStyle = legend.color;
            context.textBaseline = 'middle';
            for (const {text, x, center, symbol, image} of entries) {
                if (image) context.drawImage(image, symbol.x, center - symbol.height / 2, symbol.width, symbol.height);
                context.fillText(text, x, center);
            }
        },
    };
}
