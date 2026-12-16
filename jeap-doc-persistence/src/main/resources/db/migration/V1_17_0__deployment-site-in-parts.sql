-- The deployment site is published in parts: a shell, a part per system and a part per Jira project. The pages the
-- details read API links to are therefore stored per part, from the published build of each part, and a site's
-- lookup is that of its parts together.
--
-- A part's lookup hangs on the build that stored it and goes with that build's record: a part that departs from its
-- site, or that an operator removes, takes its lookup along, and so does the clean-up of old build records.
--
-- The lookups stored before this migration were each written by a build of a whole site, which was its shell. They
-- become the shell's, under the shell's published build, so that the details go on linking to the pages that
-- publication serves until the parts are built. The shell's next publication stores a lookup without pages, as it
-- has none a deployment links to. A lookup without a published shell build is dropped; the next build stores one.

alter table deploymentlog_link_lookup
    add column build_id bigint;

update deploymentlog_link_lookup l
set build_id = (select max(b.id)
                from documentation_build b
                where b.site = l.site_id
                  and b.part = 'shell'
                  and b.state = 'SUCCEEDED');

-- Its pages go with it, through the reference still in place.
delete from deploymentlog_link_lookup where build_id is null;

alter table deploymentlog_link_page
    drop constraint deploymentlog_link_page_site_id_fkey;
alter table deploymentlog_link_lookup
    drop constraint deploymentlog_link_lookup_pkey;

alter table deploymentlog_link_lookup
    add column part varchar not null default 'shell';
alter table deploymentlog_link_lookup
    alter column part drop default,
    alter column build_id set not null,
    add constraint deploymentlog_link_lookup_pkey primary key (site_id, part),
    -- One lookup per build. Also what the deletion of a build record finds its lookup by.
    add constraint deploymentlog_link_lookup_build unique (build_id),
    add constraint deploymentlog_link_lookup_build_fkey foreign key (build_id)
        references documentation_build (id) on delete cascade;

alter table deploymentlog_link_page
    add column part varchar not null default 'shell';
alter table deploymentlog_link_page
    alter column part drop default,
    add constraint deploymentlog_link_page_part_fkey foreign key (site_id, part)
        references deploymentlog_link_lookup (site_id, part) on delete cascade;

drop index deploymentlog_link_page_site;
create index deploymentlog_link_page_part on deploymentlog_link_page (site_id, part);
