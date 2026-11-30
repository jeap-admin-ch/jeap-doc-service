import React, {useState} from 'react';
import {pngFilename} from './pngExport.mjs';

export default function PngDownload({renderer, entry, disabled, onFailure, children}) {
    const [busy, setBusy] = useState(false);
    const download = async () => {
        setBusy(true);
        onFailure('');
        try {
            const filename = pngFilename(entry);
            const blob = await renderer.png();
            const url = URL.createObjectURL(blob);
            const link = document.createElement('a');
            link.href = url;
            link.download = filename;
            document.body.append(link);
            try {
                link.click();
            } finally {
                link.remove();
                setTimeout(() => URL.revokeObjectURL(url), 1000);
            }
        } catch {
            onFailure('PNG konnte nicht erstellt werden');
        } finally {
            setBusy(false);
        }
    };
    return <button type="button" data-png-download disabled={disabled || !renderer || busy} aria-busy={busy}
        aria-label="Download PNG" title="Download PNG" onClick={download}>{children}</button>;
}
