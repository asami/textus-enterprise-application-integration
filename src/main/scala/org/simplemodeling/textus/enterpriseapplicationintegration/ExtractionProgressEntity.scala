package org.simplemodeling.textus.enterpriseapplicationintegration

import java.nio.charset.StandardCharsets.UTF_8
import java.security.MessageDigest
import java.time.Instant
import java.util.HexFormat
import org.goldenport.Consequence
import org.goldenport.cncf.entity.{EntityRevisionBinding, EntityRevisionRepresentation, EntitySnapshot}
import org.simplemodeling.model.datatype.{EntityCollectionId, EntityId, EntityRevision}
import org.goldenport.record.Record

/**
  * @since   Nov. 27, 2026
  * @version Dec. 29, 2026
  */
private[enterpriseapplicationintegration] object ExtractionProgressEntity {
  type Draft = entity.create.EaiMailExtractionProgress
  type Row = entity.EaiMailExtractionProgress

  final case class Saved(snapshot: EntitySnapshot[Row], progress: ExtractionProgress) {
    def id: EntityId = snapshot.entity.id
    def revision: EntityRevision = snapshot.revision
    override def toString: String = "SavedExtractionProgress(<private>)"
  }

  val collectionId: EntityCollectionId = entity.EaiMailExtractionProgress.collectionId
  val revisionBinding: EntityRevisionBinding = EntityRevisionBinding(EntityRevisionRepresentation.Embedded)

  def identity(owner: String, selectionId: String): Consequence[EntityId] = {
    val key = s"${owner.length}:$owner:$selectionId"
    val hex = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(key.getBytes(UTF_8)))
    EntityId.bridgeFromParts(collectionId.major, collectionId.minor, collectionId, Instant.EPOCH, hex)
  }

  def draft(progress: ExtractionProgress): Consequence[Draft] = for {
    id <- identity(progress.owner, progress.selectionId)
    draft <- entity.create.EaiMailExtractionProgress.createC(Record.data("progress" -> ExtractionProgress._encode_json(progress)))
  } yield draft.withId(Some(id))

  def decode(snapshot: EntitySnapshot[Row]): Consequence[Saved] = for {
    progress <- ExtractionProgress._decode(snapshot.entity.progress.noSpaces)
    id <- identity(progress.owner, progress.selectionId)
    _ <- if (id == snapshot.entity.id) Consequence.unit
      else Consequence.stateConflict("Stored extraction identity does not match its progress")
  } yield Saved(snapshot, progress)
}
