package com.asterion.writing

/** Owner-qualified autonomous drafting; never changes editorial acceptance or Nexus publication. */
enum class AuthoringCadence { CHAPTER_REVIEW, QUALIFIED_AUTOMATIC }
enum class ReviewVerdict { UNASSESSED, ACCEPTABLE, NEEDS_REVISION }
enum class ContinuationAction { REVIEW_CHAPTER, QUALIFY_WRITER, REVISE_DRAFT, CONTINUE_PROVISIONAL }

data class WritingQualification(
    val modelSha256: String,
    val authoringProfileRevision: String,
    val settingRevision: String,
    val ownerAcceptanceEvidenceId: String,
) {
    init {
        require(modelSha256.matches(Regex("[a-fA-F0-9]{64}")))
        require(listOf(authoringProfileRevision, settingRevision, ownerAcceptanceEvidenceId).all { it.isNotBlank() })
    }
}
data class DraftContinuationEvidence(
    val modelSha256: String,
    val authoringProfileRevision: String,
    val settingRevision: String,
    val draftId: String,
    val literaryVerdict: ReviewVerdict,
    val preferenceVerdict: ReviewVerdict,
    val findings: List<QualityFinding>,
) {
    init { require(draftId.isNotBlank()) }
}

/** Real literary/preferences evidence is required, not just structural tests.
 * Qualification can authorize many provisional chapters without forced chapter-by-chapter acceptance.
 */
object ContinuationGate {
    fun afterDraft(cadence: AuthoringCadence, qualification: WritingQualification?,
                   evidence: DraftContinuationEvidence): ContinuationAction {
        if (evidence.findings.any { it.severity.name == "BLOCK" } ||
            evidence.literaryVerdict == ReviewVerdict.NEEDS_REVISION ||
            evidence.preferenceVerdict == ReviewVerdict.NEEDS_REVISION) return ContinuationAction.REVISE_DRAFT
        if (cadence == AuthoringCadence.CHAPTER_REVIEW) return ContinuationAction.REVIEW_CHAPTER
        if (qualification == null ||
            !qualification.modelSha256.equals(evidence.modelSha256, ignoreCase = true) ||
            qualification.authoringProfileRevision != evidence.authoringProfileRevision ||
            qualification.settingRevision != evidence.settingRevision) return ContinuationAction.QUALIFY_WRITER
        if (evidence.literaryVerdict != ReviewVerdict.ACCEPTABLE ||
            evidence.preferenceVerdict != ReviewVerdict.ACCEPTABLE) return ContinuationAction.REVIEW_CHAPTER
        return ContinuationAction.CONTINUE_PROVISIONAL
    }
}
