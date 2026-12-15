/**
 * One search of the results page, apart from React: the results first, then what each chip would bring.
 *
 * <b>Counting is a second search, and its failure is not the index's.</b> The results are already on the page
 * by then, so a count that could not be had is chips without numbers rather than documentation that was never
 * indexed.
 *
 * @param pagefind     loads the index module; called once for each of the two searches
 * @param isCurrent    whether this is still the latest search, so a slower search of an earlier query cannot
 *                     overwrite a faster one of a later query
 * @param onResults    the results' data, once they are all loaded
 * @param onUnavailable the index could not be loaded or searched
 * @param onCounts     the counts per group and value, or null when counting failed
 */
export async function runSearch({pagefind, baseUrl, query, filters, countingFilters, isCurrent,
                                    onResults, onUnavailable, onCounts}) {
    try {
        const module = await pagefind();
        await module.options({baseUrl});
        const found = await module.search(query, {filters});
        if (!isCurrent()) {
            return;
        }
        const shown = await Promise.all(found.results.map((result) => result.data()));
        if (!isCurrent()) {
            return;
        }
        onResults(shown);
    } catch {
        if (isCurrent()) {
            onUnavailable();
        }
        return;
    }

    // A second search that narrows by nothing but the environment: the one before it counts only within what
    // it narrowed to, so a chip the reader has turned off would read zero - and the index answers no counts at
    // all for a group a query never names.
    try {
        const module = await pagefind();
        const counted = await module.search(query, {filters: countingFilters});
        if (isCurrent()) {
            onCounts(counted.filters);
        }
    } catch {
        if (isCurrent()) {
            onCounts(null);
        }
    }
}
