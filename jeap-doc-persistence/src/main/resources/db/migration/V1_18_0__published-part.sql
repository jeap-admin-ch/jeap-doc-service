-- A part is served from the newest succeeded build of it. Finding that row meant reading every succeeded build of
-- the site that the history still holds, on every request the publication cache does not answer, so the cost of
-- serving grew with the history. This table holds one row per part instead: the build it is served from, with the
-- columns serving reads. A site's reads are a range of the primary key, whatever the length of the history.
--
-- The service writes a row in the transaction that records the build's success, and only when the build is newer
-- by id than the one the row names. A build whose lease was lost can still succeed after a newer build of the same
-- part, and it must not take that part's publication over. The conflict on the primary key makes two successes of
-- one part wait for each other, so the newer wins in either commit order.
--
-- The reference is checked at commit, not per statement. The removal of a part deletes its builds first and then
-- this row, in the order a success locks them, so the two cannot deadlock. And a published build cannot be deleted
-- without its row: the retention spares it, and a mistake there fails the transaction rather than leaving a part
-- without a publication.

create table documentation_published_part
(
    site           varchar                  not null,
    part           varchar                  not null,
    build_id       bigint                   not null,
    object_prefix  varchar,
    finished_at    timestamp with time zone,
    content_digest varchar,
    page_count     integer                  not null,
    size_in_bytes  bigint                   not null,
    constraint documentation_published_part_pkey primary key (site, part),
    -- What the retention's anti-join and the reference check on deleting a build look up.
    constraint documentation_published_part_build unique (build_id),
    constraint documentation_published_part_build_fkey foreign key (build_id)
        references documentation_build (id) deferrable initially deferred
);

-- What the removal of a superseded site's objects clears the copied prefix by, up to fifty times per build.
create index documentation_published_part_object_prefix on documentation_published_part (object_prefix);

insert into documentation_published_part (site, part, build_id, object_prefix, finished_at, content_digest,
                                          page_count, size_in_bytes)
select distinct on (site, part) site, part, id, object_prefix, finished_at, content_digest, page_count, size_in_bytes
from documentation_build
where state = 'SUCCEEDED'
order by site, part, id desc;
