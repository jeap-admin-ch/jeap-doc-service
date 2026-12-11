package ch.admin.bit.jeap.doc.persistence;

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
 * One lookup per site, its pages one row each.
 * <p>
 * <b>In plain JDBC</b>, because a lookup is replaced whole and a site may have thousands of pages: they are
 * written as one batch rather than one statement each, and read with one query.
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
    public void store(String siteId, DeploymentLogLinkLookup lookup) {
        Timestamp generatedAt = Timestamp.from(lookup.generatedAt());
        // Inserted or moved forward, and locked either way until the pages are replaced. No row when the stored
        // lookup was written by a later build: it stays.
        int replaced = jdbc.update("""
                insert into deploymentlog_link_lookup (site_id, generated_at) values (?, ?)
                on conflict (site_id) do update set generated_at = excluded.generated_at
                where deploymentlog_link_lookup.generated_at <= excluded.generated_at""", siteId, generatedAt);
        if (replaced == 0) {
            return;
        }
        jdbc.update("delete from deploymentlog_link_page where site_id = ?", siteId);
        jdbc.batchUpdate("""
                insert into deploymentlog_link_page (site_id, kind, name_key, component_key, path)
                values (?, ?, ?, ?, ?)""", rowsOf(siteId, lookup));
    }

    private static List<Object[]> rowsOf(String siteId, DeploymentLogLinkLookup lookup) {
        List<Object[]> rows = new ArrayList<>();
        lookup.systems().forEach((system, path) -> rows.add(new Object[]{siteId, SYSTEM, system, NO_COMPONENT, path}));
        lookup.components().forEach((system, components) -> components.forEach((component, path) ->
                rows.add(new Object[]{siteId, COMPONENT, system, component, path})));
        lookup.issues().forEach((issue, path) -> rows.add(new Object[]{siteId, ISSUE, issue, NO_COMPONENT, path}));
        return rows;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<Instant> newestGeneratedAt() {
        return Optional.ofNullable(jdbc.queryForObject("select max(generated_at) from deploymentlog_link_lookup",
                Timestamp.class)).map(Timestamp::toInstant);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<DeploymentLogLinkLookup> newest() {
        return read("""
                select l.generated_at, p.kind, p.name_key, p.component_key, p.path
                from (select site_id, generated_at from deploymentlog_link_lookup
                      order by generated_at desc, site_id limit 1) l
                left join deploymentlog_link_page p on p.site_id = l.site_id""");
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<Instant> generatedAtOf(String siteId) {
        return jdbc.query("select generated_at from deploymentlog_link_lookup where site_id = ?",
                        (row, number) -> row.getTimestamp("generated_at").toInstant(), siteId)
                .stream().findFirst();
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<DeploymentLogLinkLookup> of(String siteId) {
        return read("""
                select l.generated_at, p.kind, p.name_key, p.component_key, p.path
                from deploymentlog_link_lookup l
                left join deploymentlog_link_page p on p.site_id = l.site_id
                where l.site_id = ?""", siteId);
    }

    /** One statement, so that the time and the pages are of the same lookup however a build replaces it. */
    private Optional<DeploymentLogLinkLookup> read(String sql, Object... arguments) {
        Instant[] generatedAt = new Instant[1];
        Map<String, String> systems = new HashMap<>();
        Map<String, Map<String, String>> components = new HashMap<>();
        Map<String, String> issues = new HashMap<>();
        jdbc.query(sql, row -> {
            generatedAt[0] = row.getTimestamp("generated_at").toInstant();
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
            // No page (a site without any), or a kind a later version writes: this one links to no such page.
        }, arguments);
        return generatedAt[0] == null ? Optional.empty()
                : Optional.of(new DeploymentLogLinkLookup(generatedAt[0], systems, components, issues));
    }
}
