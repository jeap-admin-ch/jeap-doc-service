const maxSide = 8192;
const maxPixels = 16 * 1024 * 1024;
const padding = 24;

export function pngFilename(entry, date = new Date()) {
    const slug = entry.normalize('NFKD').replace(/\p{Mark}/gu, '').toLowerCase()
        .replace(/[^a-z0-9]+/g, '-').replace(/^-|-$/g, '').slice(0, 100).replace(/-$/, '') || 'graph';
    const stamp = [date.getFullYear(), date.getMonth() + 1, date.getDate()]
        .map(value => String(value).padStart(2, '0')).join('-');
    return `reaction-chain-${slug}-${stamp}.png`;
}

export async function decodeImage(source) {
    const image = new Image();
    image.src = source;
    await image.decode();
    return image;
}

export function rasterSize(width, height) {
    const scale = Math.min(2, maxSide / width, maxSide / height, Math.sqrt(maxPixels / (width * height)));
    if (!Number.isFinite(scale) || scale < 0.8) throw new Error('Graph too large to export legibly');
    return {scale, width: Math.floor(width * scale), height: Math.floor(height * scale)};
}

export async function exportPng(cy, createGraph, prepareLegend) {
    // Take the snapshot before awaiting anything. Compound parents are sized from their children.
    const elements = cy.elements(':visible').map(element => ({
        data: {...element.data()},
        ...(element.isNode() && !element.isParent() ? {position: {...element.position()}} : {}),
    }));
    if (!elements.length) throw new Error('Empty graph');

    // The renderer needs a mounted canvas. Its container can stay small because full export uses model bounds.
    const container = document.createElement('div');
    container.style.cssText = 'position:fixed;left:0;top:0;width:1px;height:1px;visibility:hidden;pointer-events:none';
    container.setAttribute('aria-hidden', 'true');
    document.body.append(container);
    let graph;
    let graphic;
    let size;
    let legend;
    let width;
    try {
        graph = createGraph(container, elements);
        const bounds = graph.elements().boundingBox();
        width = Math.max(480, Math.ceil(bounds.w) + padding * 2);
        legend = await prepareLegend(elements, width);
        size = rasterSize(width, Math.ceil(bounds.h) + padding * 2 + legend.height);
        // The export graph uses pixelRatio 1, so scale is independent of the screen's pixel density.
        graphic = await graph.png({full: true, scale: size.scale, output: 'blob-promise'});
    } finally {
        graph?.destroy();
        container.remove();
    }

    const image = await createImageBitmap(graphic);
    const canvas = document.createElement('canvas');
    try {
        canvas.width = size.width;
        canvas.height = size.height;
        const context = canvas.getContext('2d');
        context.fillStyle = '#fff';
        context.fillRect(0, 0, canvas.width, canvas.height);
        const margin = Math.floor(padding * size.scale);
        context.drawImage(image, margin, margin);
        context.translate(0, image.height + margin * 2);
        context.scale(size.scale, size.scale);
        legend.draw(context, width);
        return await new Promise((resolve, reject) => {
            canvas.toBlob(blob => blob?.size ? resolve(blob) : reject(new Error('PNG encoding failed')), 'image/png');
        });
    } finally {
        image.close();
        canvas.width = canvas.height = 0;
    }
}
