package com.asterion.writing
import org.junit.Assert.assertEquals
import org.junit.Test
class ContinuationGateTest {
    private val hash = "a".repeat(64)
    private val q = WritingQualification(hash, "profile-1", "setting-1", "review-1")
    private val e = DraftContinuationEvidence(hash, "profile-1", "setting-1", "draft-1",
        ReviewVerdict.ACCEPTABLE, ReviewVerdict.ACCEPTABLE, emptyList())
    @Test fun qualifiedWritingCanContinueWithoutChapterApproval() {
        assertEquals(ContinuationAction.CONTINUE_PROVISIONAL, ContinuationGate.afterDraft(AuthoringCadence.QUALIFIED_AUTOMATIC, q, e))
        assertEquals(ContinuationAction.REVIEW_CHAPTER, ContinuationGate.afterDraft(AuthoringCadence.CHAPTER_REVIEW, q, e))
    }
    @Test fun newModelOrSettingCannotInheritOldQualification() {
        assertEquals(ContinuationAction.QUALIFY_WRITER, ContinuationGate.afterDraft(AuthoringCadence.QUALIFIED_AUTOMATIC, null, e))
        assertEquals(ContinuationAction.QUALIFY_WRITER, ContinuationGate.afterDraft(AuthoringCadence.QUALIFIED_AUTOMATIC, q, e.copy(settingRevision = "setting-2")))
        assertEquals(ContinuationAction.QUALIFY_WRITER, ContinuationGate.afterDraft(AuthoringCadence.QUALIFIED_AUTOMATIC, q, e.copy(modelSha256 = "b".repeat(64))))
    }
    @Test fun missingOrBadLiteraryEvidenceDoesNotQualifyContinuation() {
        assertEquals(ContinuationAction.REVIEW_CHAPTER, ContinuationGate.afterDraft(AuthoringCadence.QUALIFIED_AUTOMATIC, q, e.copy(literaryVerdict = ReviewVerdict.UNASSESSED)))
        assertEquals(ContinuationAction.REVISE_DRAFT, ContinuationGate.afterDraft(AuthoringCadence.QUALIFIED_AUTOMATIC, q, e.copy(preferenceVerdict = ReviewVerdict.NEEDS_REVISION)))
    }
}
