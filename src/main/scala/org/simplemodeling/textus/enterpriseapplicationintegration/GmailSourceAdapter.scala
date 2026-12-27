package org.simplemodeling.textus.enterpriseapplicationintegration

import java.time.Instant
import java.util.Locale

/** Selection over parsed top-level Gmail metadata, before retrieving original bytes. */
/**
  * @since   Nov. 27, 2026
  * @version Nov. 27, 2026
  */
object GmailSourceAdapter {
  final case class Metadata(
    messageId: String,
    threadId: String,
    internalDate: Instant,
    from: Vector[String],
    to: Vector[String],
    cc: Vector[String]
  ) {
    override def toString: String = "GmailMetadata(<private>)"
  }

  final case class Selection(eligible: Vector[Metadata], partial: Boolean) {
    override def toString: String = "GmailSelection(<private>)"
  }

  enum Error {
    case InvalidThreadMetadata
  }

  def selectThread(
    threadId: String,
    messages: Vector[Metadata],
    completeInventory: Boolean,
    conditions: GmailConditions
  ): Either[Error, Selection] = {
    val messageids: Vector[String] = messages.map[String](_.messageId)
    if (threadId.isBlank || messages.exists(message => message.threadId != threadId || message.messageId.isBlank) ||
        messageids.distinct.size != messages.size)
      Left(Error.InvalidThreadMetadata)
    else {
      val eligible = messages.filter(message => _eligible(message, conditions))
      Right(Selection(eligible, !completeInventory || eligible.size != messages.size))
    }
  }

  private def _eligible(message: Metadata, conditions: GmailConditions): Boolean = {
    val time = message.internalDate
    !time.isBefore(conditions.startInclusive) && time.isBefore(conditions.endExclusive) &&
      time.isBefore(conditions.cutoffExclusive) &&
      (message.from.iterator ++ message.to.iterator ++ message.cc.iterator)
        .exists(address => _participant(address, conditions))
  }

  private def _participant(value: String, conditions: GmailConditions): Boolean = {
    val address: String = value.toLowerCase(Locale.ROOT)
    val separator = address.indexOf('@')
    val addresses: Set[String] = conditions.participantAddresses
    val domains: Set[String] = conditions.participantDomains
    val domain: String = address.substring(separator + 1)
    separator > 0 && separator == address.lastIndexOf('@') && !address.exists(_.isWhitespace) &&
      !address.exists((character: Char) => "<>,:;\"".contains(character)) &&
      (addresses.contains(address) ||
        domains.contains(domain))
  }
}
