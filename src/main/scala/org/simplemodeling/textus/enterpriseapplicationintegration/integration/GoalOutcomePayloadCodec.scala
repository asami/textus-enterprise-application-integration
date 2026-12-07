package org.simplemodeling.textus.enterpriseapplicationintegration.integration

import io.circe.Json
import org.goldenport.Consequence
import org.goldenport.cncf.workflow.WorkflowProtocolV1.ContinuationResult
import org.goldenport.cncf.workflow.WorkflowResultJsonV1
import org.goldenport.cncf.workflow.WorkflowResultJsonV1.PayloadCodec
import org.simplemodeling.textus.enterpriseapplicationintegration.domain.{GoalOutcome, GoalOutcomeJson}

/**
 * Existing application AST conversion through the native Workflow payload contract.
 *
 * @since Oct.  3, 2026
 * @version Dec.  7, 2026
 */
object GoalOutcomePayloadCodec extends PayloadCodec[GoalOutcome] {
  val typeIdentity: String = GoalOutcome.TYPE_IDENTITY

  def encode(value: GoalOutcome): Json = GoalOutcomeJson.encode(value)

  def decode(value: Json): Either[String, GoalOutcome] = {
    GoalOutcomeJson.decode(value).left.map(_.toString)
  }

  def encodeContinuationResultC(value: ContinuationResult[GoalOutcome]): Consequence[String] =
    _validate_result_type(value).flatMap(result => WorkflowResultJsonV1.encodeC(result, this))

  def decodeContinuationResultC(text: String): Consequence[ContinuationResult[GoalOutcome]] =
    WorkflowResultJsonV1.decodeC(text, this).flatMap(_validate_result_type)

  private def _validate_result_type(value: ContinuationResult[GoalOutcome]): Consequence[ContinuationResult[GoalOutcome]] =
    if (value != null && value.result != null && value.result.typeIdentity == typeIdentity)
      Consequence.success(value)
    else
      Consequence.stateConflict("EAI continuation result requires the logical GoalOutcome type identity")
}
