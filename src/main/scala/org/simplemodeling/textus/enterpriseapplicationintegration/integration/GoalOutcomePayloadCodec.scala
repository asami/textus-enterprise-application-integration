package org.simplemodeling.textus.enterpriseapplicationintegration.integration

import io.circe.Json
import org.goldenport.cncf.workflow.WorkflowResultJsonV1.PayloadCodec
import org.simplemodeling.textus.enterpriseapplicationintegration.domain.{GoalOutcome, GoalOutcomeJson}

/**
 * Existing application AST conversion through the native Workflow payload contract.
 *
 * @since Oct.  3, 2026
 * @version Oct.  3, 2026
 */
object GoalOutcomePayloadCodec extends PayloadCodec[GoalOutcome] {
  val typeIdentity: String = GoalOutcome.TYPE_IDENTITY

  def encode(value: GoalOutcome): Json = GoalOutcomeJson.encode(value)

  def decode(value: Json): Either[String, GoalOutcome] = {
    GoalOutcomeJson.decode(value).left.map(_.toString)
  }
}
