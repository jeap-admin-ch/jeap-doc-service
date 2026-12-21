package ch.admin.bit.jeap.doc.markdown;

import java.util.List;
import java.util.function.Consumer;

/**
 * Writes one Markdown page, block by block.
 * <p>
 * A structure template says what a page contains. This says how it is written: the blank line between blocks,
 * the alignment row under a table header, the escaping of a pipe in a cell, the fence around a diagram.
 * <p>
 * <b>There is no {@code raw(String)} method on purpose.</b> It would let a caller hand over preformatted text
 * and end the guarantee that {@link Markdown} gives.
 * <p>
 * Not thread-safe. One instance writes one page.
 */
public final class MarkdownWriter {

    /** What a table cell shows when the value is missing. A blank cell reads as a defect. */
    public static final String NOT_KNOWN = "-";

    private final StringBuilder page = new StringBuilder(4096);

    /** Where the body starts, so {@link #hasContent()} can ignore the front matter. */
    private int bodyStartsAt;

    /**
     * The Docusaurus front matter, which has to be the very first thing on the page.
     */
    public MarkdownWriter frontMatter(FrontMatter frontMatter) {
        if (!page.isEmpty()) {
            throw new IllegalStateException(
                    "The front matter has to be the first thing on a page, and something is already written.");
        }
        page.append(frontMatter.render());
        bodyStartsAt = page.length();
        return this;
    }

    public MarkdownWriter heading(int level, String text) {
        return heading(level, Md.text(text));
    }

    /** A heading. Level 1 is the page title. The table of contents shows levels 2 and 3. */
    public MarkdownWriter heading(int level, Markdown text) {
        if (level < 1 || level > 4) {
            throw new IllegalArgumentException("A heading is between level 1 and level 4, not " + level + ".");
        }
        return block("#".repeat(level) + " " + text.value());
    }

    public MarkdownWriter paragraph(String text) {
        return paragraph(Md.text(text));
    }

    public MarkdownWriter paragraph(Markdown text) {
        return text.isEmpty() ? this : block(withoutOpeningABlock(text.value()));
    }

    /**
     * A backslash before what would turn the paragraph into something else.
     * <p>
     * {@link Md} escapes what means something <i>inside</i> a line, and deliberately not what means something
     * only as the first thing of one - a heading reading {@code 1. Introduction and Goals} is not an ordered
     * list, and a cell beginning with a dash is not a bullet. Here it is: a paragraph is exactly a fragment
     * standing at the start of a block, so an imported description beginning {@code - } would become a list and
     * one reading {@code ---} a thematic break - and where the page carries no front matter, a line the site
     * generator hands to a YAML parser.
     * <p>
     * The backslash goes before the punctuation, never before a digit: CommonMark escapes punctuation only, so
     * {@code \1.} would put a visible backslash on the page where {@code 1\.} puts nothing.
     */
    private static String withoutOpeningABlock(String paragraph) {
        if (paragraph.isEmpty()) {
            return paragraph;
        }
        char first = paragraph.charAt(0);
        if (first == '-' || first == '+') {
            return "\\" + paragraph;
        }
        int digits = 0;
        while (digits < paragraph.length() && Character.isDigit(paragraph.charAt(digits))) {
            digits++;
        }
        if (digits > 0 && digits < paragraph.length()
            && (paragraph.charAt(digits) == '.' || paragraph.charAt(digits) == ')')) {
            return paragraph.substring(0, digits) + "\\" + paragraph.substring(digits);
        }
        return paragraph;
    }

    /** A bullet list. An empty list writes nothing; use {@link #paragraphOrNothing} to say so instead. */
    public MarkdownWriter bulletList(List<Markdown> items) {
        if (items.isEmpty()) {
            return this;
        }
        StringBuilder list = new StringBuilder();
        for (Markdown item : items) {
            if (item.isEmpty()) {
                continue;
            }
            list.append("- ").append(oneLine(item.value())).append('\n');
        }
        return list.isEmpty() ? this : block(list.substring(0, list.length() - 1));
    }

    /**
     * A table. Every row has to have as many cells as the header, because a short row renders as a table with
     * a gap rather than as an error.
     * <p>
     * Cells are escaped once more here, for the two things that only mean something inside a table: a pipe
     * splits the cell, and a line break ends the row.
     */
    public MarkdownWriter table(List<String> headers, List<List<Markdown>> rows) {
        if (headers.isEmpty()) {
            throw new IllegalArgumentException("A table needs at least one column.");
        }
        StringBuilder table = new StringBuilder();
        // A table without column names is how a two-column list of properties is written; its header cells
        // stay empty rather than becoming the not-known dash, which is for a value that is missing.
        table.append(row(headers.stream().map(Md::text).toList(), ""));
        table.append("|").append(" --- |".repeat(headers.size())).append('\n');
        for (List<Markdown> cells : rows) {
            if (cells.size() != headers.size()) {
                throw new IllegalArgumentException(
                        "A table row has %d cells but the table has %d columns: %s"
                                .formatted(cells.size(), headers.size(), cells));
            }
            table.append(row(cells, NOT_KNOWN));
        }
        return block(table.substring(0, table.length() - 1));
    }

    /** A browser viewer entry, encoded as inert text rather than executable MDX. */
    public MarkdownWriter reactionViewer(ReactionEntry entry) {
        return fence("reaction-view", entry.encoded());
    }

    /**
     * The placeholder of the live excerpts, which the site template fills in the reader's browser - see
     * {@link ExcerptsEntry}.
     */
    public MarkdownWriter excerpts(ExcerptsEntry entry) {
        return fence(ExcerptsEntry.LANGUAGE, entry.encoded());
    }

    /**
     * The placeholder of a component's live "last seen" line, which the site template fills in the reader's
     * browser - see {@link LastSeenEntry}.
     */
    public MarkdownWriter lastSeen(LastSeenEntry entry) {
        return fence(LastSeenEntry.LANGUAGE, entry.encoded());
    }

    /**
     * A fenced block whose body is not Markdown: a diagram, or a snippet of JSON. The body is passed through
     * untouched. It has to be valid in its own language, which is the business of whoever produced it.
     */
    public MarkdownWriter fence(String language, String body) {
        if (language == null || !language.matches("[a-z0-9-]+")) {
            throw new IllegalArgumentException("A fence language is a plain lower-case word, not " + language);
        }
        String content = body == null ? "" : body.stripTrailing();
        // A body with a fence of its own would end the block early, so the outer fence is always longer.
        String fence = "`".repeat(Math.max(3, longestBacktickRun(content) + 1));
        return block(fence + language + "\n" + content + "\n" + fence);
    }

    /**
     * A Docusaurus admonition, {@code :::info[Title]}. It is a remark plugin and not a component, so it works
     * in CommonMark and needs nothing from the site template.
     */
    public MarkdownWriter admonition(String kind, String title, Markdown body) {
        if (kind == null || !kind.matches("[a-z]+")) {
            throw new IllegalArgumentException("An admonition kind is a plain lower-case word, not " + kind);
        }
        if (body.isEmpty()) {
            throw new IllegalArgumentException("An admonition with nothing in it is a box the reader has to "
                                               + "wonder about; write no admonition instead.");
        }
        String head = title == null || title.isBlank()
                ? ":::" + kind
                : ":::" + kind + "[" + Md.text(title).value() + "]";
        return block(head + "\n\n" + body.value() + "\n\n:::");
    }

    /**
     * A fold, closed until the reader opens it: {@code :::details[Summary]}. The site turns the directive into
     * the theme's collapsible, so the page stays CommonMark and no raw HTML is written.
     *
     * @param body writes what is folded, into a writer of its own
     */
    public MarkdownWriter details(String summary, Consumer<MarkdownWriter> body) {
        if (summary == null || summary.isBlank()) {
            throw new IllegalArgumentException("A fold needs a summary: it is all the reader sees of it.");
        }
        MarkdownWriter folded = new MarkdownWriter();
        body.accept(folded);
        if (!folded.hasContent()) {
            throw new IllegalArgumentException("A fold with nothing in it is a control that opens onto nothing; "
                                               + "write no fold instead.");
        }
        return block(container("details", Md.text(summary), folded.text().strip()));
    }

    /**
     * One labelled row of a {@link #groupedTable grouped table}.
     *
     * @param label what the row's first cell says
     * @param body  writes the row's last cell, which may hold any block - a fold, a paragraph, a fence
     */
    public record Row(Markdown label, Consumer<MarkdownWriter> body) {
    }

    /**
     * Rows that share their first cell, which spans them.
     *
     * @param label what the spanning cell says
     * @param rows  at least one
     */
    public record Group(Markdown label, List<Row> rows) {
    }

    /**
     * A table of three columns whose first cell spans the rows of its group, and whose last cell may hold blocks.
     * A Markdown table can do neither, so this is a {@code grouped-table} directive the site builds the table
     * from. The labels are escaped like any other text; the site copies nothing into an attribute.
     */
    public MarkdownWriter groupedTable(String groupHeader, String rowHeader, String bodyHeader, List<Group> groups) {
        if (groups.isEmpty()) {
            throw new IllegalArgumentException("A grouped table with no group is a header over nothing.");
        }
        StringBuilder table = new StringBuilder();
        for (String header : List.of(groupHeader, rowHeader, bodyHeader)) {
            table.append(":::column[").append(Md.text(header).value()).append("]\n:::\n\n");
        }
        for (Group group : groups) {
            if (group.rows().isEmpty()) {
                throw new IllegalArgumentException("A group needs a row: its label spans the rows it has.");
            }
            StringBuilder rows = new StringBuilder();
            for (Row row : group.rows()) {
                MarkdownWriter cell = new MarkdownWriter();
                row.body().accept(cell);
                if (!cell.hasContent()) {
                    throw new IllegalArgumentException("A row needs something in its last cell.");
                }
                rows.append(container("row", row.label(), cell.text().strip())).append("\n\n");
            }
            table.append(container("group", group.label(), rows.toString().strip())).append("\n\n");
        }
        return block(container("grouped-table", Markdown.EMPTY, table.toString().strip()));
    }

    /**
     * A container directive around content. A directive inside the content would close the outer one early,
     * so the outer marker is always longer than any the content opens a line with.
     */
    private static String container(String name, Markdown label, String content) {
        String marker = ":".repeat(Math.max(3, longestColonRunOpeningALine(content) + 1));
        String labelled = label.isEmpty() ? name : name + "[" + label.value() + "]";
        return marker + labelled + "\n\n" + content + "\n\n" + marker;
    }

    /** Writes the paragraph, or the alternative when there is nothing to say. */
    public MarkdownWriter paragraphOrNothing(Markdown text, String whenEmpty) {
        return text.isEmpty() ? paragraph(whenEmpty) : paragraph(text);
    }

    /**
     * A whole Markdown document written outside this service - a rule's explanation - with its own structure
     * rendered as such: a heading stays a heading - one level down, below the page's own - and a list stays a
     * list. Nothing in {@link Md} does this, because every one of its factories turns what it is given into one
     * escaped line; a multi-paragraph document would come out as one unreadable sentence.
     * <p>
     * This is not the {@code raw(String)} method the class comment forbids: that would accept any text with no
     * guarantee at all. Here the guarantee this writer exists to give still holds: nothing it writes becomes
     * HTML, and nothing it writes reaches past its own block. A {@code <} outside code is written as the
     * character rather than the tag it would open, a link that cannot leave the page as a link becomes its
     * text, and a fence or container the document leaves open is closed - see {@link ImportedDocument}.
     * Everything else is written as it arrived.
     * <p>
     * Reserved for a document the jEAP team authors and reviews together with what it explains - never for a
     * value this method's caller does not control.
     */
    public MarkdownWriter importedDocument(String markdown) {
        if (markdown == null || markdown.isBlank()) {
            return this;
        }
        return block(ImportedDocument.contained(markdown));
    }

    /** The page, ending in exactly one newline. */
    public String text() {
        return page.toString();
    }

    /** Whether anything but the front matter has been written. */
    public boolean hasContent() {
        return page.length() > bodyStartsAt;
    }

    private MarkdownWriter block(String content) {
        if (!page.isEmpty() && page.charAt(page.length() - 1) != '\n') {
            page.append('\n');
        }
        if (!page.isEmpty()) {
            page.append('\n');
        }
        page.append(content).append('\n');
        return this;
    }

    private static String row(List<Markdown> cells, String whenEmpty) {
        StringBuilder line = new StringBuilder("|");
        for (Markdown cell : cells) {
            line.append(' ').append(cellOf(cell, whenEmpty)).append(" |");
        }
        return line.append('\n').toString();
    }

    private static String cellOf(Markdown cell, String whenEmpty) {
        if (cell.isEmpty()) {
            return whenEmpty;
        }
        return oneLine(cell.value()).replace("|", "\\|");
    }

    private static String oneLine(String value) {
        return value.replace("\r\n", " ").replace('\n', ' ').replace('\r', ' ');
    }

    private static int longestColonRunOpeningALine(String value) {
        int longest = 0;
        for (String line : value.split("\n", -1)) {
            int run = 0;
            while (run < line.length() && line.charAt(run) == ':') {
                run++;
            }
            longest = Math.max(longest, run);
        }
        return longest;
    }

    private static int longestBacktickRun(String value) {
        int longest = 0;
        int run = 0;
        for (int i = 0; i < value.length(); i++) {
            run = value.charAt(i) == '`' ? run + 1 : 0;
            longest = Math.max(longest, run);
        }
        return longest;
    }
}
