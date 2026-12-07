package org.simplemodeling.textus.enterpriseapplicationintegration.domain

/**
 * Pure application input validation against an independent expected document.
 * Reference presence establishes neither truthfulness nor CNCF admission.
 *
 * @since Oct.  2, 2026
 * @version Oct.  2, 2026
 */
opaque type ValidatedGoalOutcome = GoalOutcome

object ValidatedGoalOutcome {
  def validate(
    outcome: GoalOutcome,
    document: VersionedReference
  ): Either[GoalOutcomeRejection, ValidatedGoalOutcome] = {
    for {
      _ <- _validate_configuration(document)
      _ <- _validate_variant(outcome)
      _ <- _validate_facts(outcome.documentFactReferences, document)
      _ <- _validate_evidence(outcome.evidenceReferences, document)
    } yield outcome
  }

  extension (validatedOutcome: ValidatedGoalOutcome) {
    def outcome: GoalOutcome = validatedOutcome
    def typeIdentity: String = GoalOutcome.TYPE_IDENTITY
    def isBusinessSuccess: Boolean = validatedOutcome.isBusinessSuccess
  }

  private def _validate_configuration(document: VersionedReference): Either[GoalOutcomeRejection, Unit] = {
    if (document.identity.isEmpty)
      Left(GoalOutcomeRejection.InvalidConfiguration("document.identity"))
    else if (document.revision.isEmpty)
      Left(GoalOutcomeRejection.InvalidConfiguration("document.revision"))
    else
      Right(())
  }

  private def _validate_variant(outcome: GoalOutcome): Either[GoalOutcomeRejection, Unit] = {
    outcome match {
      case GoalOutcome.Succeeded(summary, _, _) if summary.isEmpty =>
        Left(GoalOutcomeRejection.EmptySummary)
      case GoalOutcome.Failed(errorcode, _, _, _) if errorcode.isEmpty =>
        Left(GoalOutcomeRejection.EmptyErrorCode)
      case GoalOutcome.Failed(_, message, _, _) if message.isEmpty =>
        Left(GoalOutcomeRejection.EmptyFailureMessage)
      case GoalOutcome.Cancelled(reason, _, _) if reason.isEmpty =>
        Left(GoalOutcomeRejection.EmptyCancellationReason)
      case _ => Right(())
    }
  }

  private def _first_invalid_reference(references: Vector[VersionedReference]): Option[(Int, String)] = {
    references.zipWithIndex.collectFirst {
      case (reference, index) if reference.identity.isEmpty => (index, "identity")
      case (reference, index) if reference.revision.isEmpty => (index, "revision")
    }
  }

  private def _validate_facts(
    facts: Vector[VersionedReference], document: VersionedReference
  ): Either[GoalOutcomeRejection, Unit] = {
    _first_invalid_reference(facts) match {
      case Some((index, field)) => Left(GoalOutcomeRejection.InvalidFactReference(index, field))
      case None if !facts.contains(document) => Left(GoalOutcomeRejection.MissingDocumentFact(document))
      case None => Right(())
    }
  }

  private def _validate_evidence(
    evidence: Vector[VersionedReference], document: VersionedReference
  ): Either[GoalOutcomeRejection, Unit] = {
    _first_invalid_reference(evidence) match {
      case Some((index, field)) => Left(GoalOutcomeRejection.InvalidEvidenceReference(index, field))
      case None if !evidence.contains(document) => Left(GoalOutcomeRejection.MissingDocumentEvidence(document))
      case None => Right(())
    }
  }
}

enum GoalOutcomeRejection {
  case InvalidConfiguration(fieldName: String)
  case EmptySummary
  case EmptyErrorCode
  case EmptyFailureMessage
  case EmptyCancellationReason
  case InvalidFactReference(index: Int, fieldName: String)
  case MissingDocumentFact(expected: VersionedReference)
  case InvalidEvidenceReference(index: Int, fieldName: String)
  case MissingDocumentEvidence(expected: VersionedReference)
}
