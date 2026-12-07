package org.simplemodeling.textus.enterpriseapplicationintegration.domain

import ValidatedEvent.*

/**
 * Pure fresh-admission matching, used after the future existing-receipt read.
 *
 * @since Oct.  2, 2026
 * @version Oct.  2, 2026
 */
object BindingSelection {
  def select(
    event: ValidatedEvent,
    bindings: Vector[IntegrationBinding]
  ): Either[BindingRejection, IntegrationBinding] = {
    val matches = bindings.filter { binding =>
      binding.sourceIdentity == event.event.sourceIdentity &&
      binding.eventType == event.event.eventType &&
      binding.inputTypeIdentity == event.inputTypeIdentity
    }
    matches match {
      case Vector() => Left(BindingRejection.NoMatch(event.key))
      case Vector(binding) => Right(binding)
      case multiple => Left(BindingRejection.Ambiguous(event.key, multiple.size))
    }
  }
}

enum BindingRejection {
  case NoMatch(key: EventKey)
  case Ambiguous(key: EventKey, matchCount: Int)
}
