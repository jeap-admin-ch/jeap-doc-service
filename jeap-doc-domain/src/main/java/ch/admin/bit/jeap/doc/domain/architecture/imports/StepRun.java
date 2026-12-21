package ch.admin.bit.jeap.doc.domain.architecture.imports;

/**
 * What one run of one import step did, and which documentation that changed.
 *
 * @param outcome what the run did, for the state row and the meter
 * @param scope   the documentation it changed. Nothing unless the outcome is {@link ImportOutcome#REPLACED}
 */
public record StepRun(ImportOutcome outcome, ImportScope scope) {

    public StepRun {
        scope = outcome == ImportOutcome.REPLACED && scope != null ? scope : ImportScope.nothing();
    }

    /** A run that cannot tell what it changed: everything, where it replaced anything. */
    public static StepRun of(ImportOutcome outcome) {
        return new StepRun(outcome, ImportScope.everything());
    }
}
