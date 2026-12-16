package ch.admin.bit.jeap.doc.persistence;

import ch.admin.bit.jeap.doc.domain.PartKey;
import ch.admin.bit.jeap.doc.domain.SitePart;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogLinkLookup;
import ch.admin.bit.jeap.doc.domain.port.DeploymentLogLinkLookupRepository;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import javax.sql.DataSource;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * One lookup per part of a site, its pages one row each, and a site's lookup that of its parts together.
 * <p>
 * <b>In plain JDBC</b>, because a part's lookup is replaced whole and a part may have thousands of pages: they are
 * written as one batch rather than one statement each, and a site's are read with one query.
 * <p>
 * <b>A lookup references the build that stored it</b>, and the database removes it with that build's record.
 */
@Component
class DeploymentLogLinkLookupRepositoryAdapter implements DeploymentLogLinkLookupRepository {

    private static final String SYSTEM = "SYSTEM";
    private static final String COMPONENT = "COMPONENT";
    private static final String ISSUE = "ISSUE";
    private static final String NO_COMPONENT = "";

    private final JdbcTemplate jdbc;

    DeploymentLogLinkLookupRepositoryAdapter(DataSource dataSource) {
        this.jdbc = new JdbcTemplate(dataSource);
    }

    @Override
    @Transactional
    public void store(PartKey part, long buildId, DeploymentLogLinkLookup lookup) {
        // Inserted or moved forward, and locked either way until the pages are replaced. No row when the stored
        // lookup was written by a later build of the part: it stays. Build ids come from a sequence, so they order
        // the builds where the clocks of two instances would not.
        int replaced = jdbc.update("""
                insert into deploymentlog_link_lookup (site_id, part, build_id, generated_at) values (?, ?, ?, ?)
                on conflict (site_id, part) do update
                set build_id = excluded.build_id, generated_at = excluded.generated_at
                where deploymentlog_link_lookup.build_id <= excluded.build_id""",
                part.site(), part.part(), buildId, Timestamp.from(lookup.generatedAt()));
        if (replaced == 0) {
            return;
        }
        jdbc.update("delete from deploymentlog_link_page where site_id = ? and part = ?", part.site(), part.part());
        jdbc.batchUpdate("""
                insert into deploymentlog_link_page (site_id, part, kind, name_key, component_key, path)
                values (?, ?, ?, ?, ?, ?)""", rowsOf(part, lookup));
    }

    private static List<Object[]> rowsOf(PartKey part, DeploymentLogLinkLookup lookup) {
        String site = part.site();
        String id = part.part();
        List<Object[]> rows = new ArrayList<>();
        lookup.systems().forEach((system, path) ->
                rows.add(new Object[]{site, id, SYSTEM, system, NO_COMPONENT, path}));
        lookup.components().forEach((system, components) -> components.forEach((component, path) ->
                rows.add(new Object[]{site, id, COMPONENT, system, component, path})));
        lookup.issues().forEach((issue, path) -> rows.add(new Object[]{site, id, ISSUE, issue, NO_COMPONENT, path}));
        return rows;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<String> newestSite() {
        return jdbc.query("select site_id from deploymentlog_link_lookup order by build_id desc limit 1",
                (row, number) -> row.getString("site_id")).stream().findFirst();
    }

    /**
     * The parts and the builds their lookups are of. A part stored moves its build forward, and a part removed
     * leaves the list, so the list changes whenever the lookup does.
     */
    @Override
    @Transactional(readOnly = true)
    public Optional<String> versionOf(String siteId) {
        return Optional.ofNullable(jdbc.queryForObject("""
                select md5(string_agg(part || '@' || build_id, '/' order by part))
                from deploymentlog_link_lookup where site_id = ?""", String.class, siteId));
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<DeploymentLogLinkLookup> of(String siteId) {
        Instant[] generatedAt = new Instant[1];
        Map<String, String> systems = new HashMap<>();
        Map<String, Map<String, String>> components = new HashMap<>();
        Map<String, String> issues = new HashMap<>();
        // One statement, so that the parts are read as they stand at one moment however builds replace them. The
        // shell first and the other parts over it: what the shell still holds from a build of the whole site
        // gives way to the part that now publishes the page.
        jdbc.query("""
                select l.generated_at, p.kind, p.name_key, p.component_key, p.path
                from deploymentlog_link_lookup l
                left join deploymentlog_link_page p on p.site_id = l.site_id and p.part = l.part
                where l.site_id = ?
                order by l.part = ? desc""", row -> {
            Instant written = row.getTimestamp("generated_at").toInstant();
            if (generatedAt[0] == null || written.isAfter(generatedAt[0])) {
                generatedAt[0] = written;
            }
            String kind = row.getString("kind");
            String name = row.getString("name_key");
            String path = row.getString("path");
            if (SYSTEM.equals(kind)) {
                systems.put(name, path);
            } else if (COMPONENT.equals(kind)) {
                components.computeIfAbsent(name, system -> new HashMap<>()).put(row.getString("component_key"), path);
            } else if (ISSUE.equals(kind)) {
                issues.put(name, path);
            }
            // No page (a part without any), or a kind a later version writes: this one links to no such page.
        }, siteId, SitePart.SHELL);
        return generatedAt[0] == null ? Optional.empty()
                : Optional.of(new DeploymentLogLinkLookup(generatedAt[0], systems, components, issues));
    }
}
