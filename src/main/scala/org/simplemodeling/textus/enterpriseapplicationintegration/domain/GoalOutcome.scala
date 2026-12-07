package org.simplemodeling.textus.enterpriseapplicationintegration.domain

/**
 * Declared application outcome, independent of runtime success or admission.
 *
 * @since Oct.  2, 2026
 * @version Oct.  2, 2026
 */
enum GoalOutcome {
  case Succeeded(summary: String, facts: Vector[VersionedReference], evidence: Vector[VersionedReference])
  case Failed(errorCode: String, message: String, facts: Vector[VersionedReference], evidence: Vector[VersionedReference])
  case Cancelled(reason: String, facts: Vector[VersionedReference], evidence: Vector[VersionedReference])

  def documentFactReferences: Vector[VersionedReference] = this match {
    case Succeeded(_, facts, _) => facts
    case Failed(_, _, facts, _) => facts
    case Cancelled(_, facts, _) => facts
  }

  def evidenceReferences: Vector[VersionedReference] = this match {
    case Succeeded(_, _, evidence) => evidence
    case Failed(_, _, _, evidence) => evidence
    case Cancelled(_, _, evidence) => evidence
  }

  def isBusinessSuccess: Boolean = this match {
    case Succeeded(_, _, _) => true
    case Failed(_, _, _, _) => false
    case Cancelled(_, _, _) => false
  }
}

object GoalOutcome {
  val TYPE_IDENTITY: String = "teai.goal-outcome.v1"
}
