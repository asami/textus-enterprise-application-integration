package org.simplemodeling.textus.enterpriseapplicationintegration.domain

import io.circe.Json
import java.time.Instant
import org.scalacheck.{Gen, Prop, Test}
import org.scalatest.GivenWhenThen
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec
import EnterpriseEventJsonRejection.*
import ValidatedEvent.*

/**
 * Exact Event AST values, temporal precision and ordered structural rejection.
 *
 * @since Oct.  2, 2026
 * @version Oct.  2, 2026
 */
class EnterpriseEventJsonSpec extends AnyWordSpec with Matchers with GivenWhenThen {
  private val _fixture = EnterpriseEvent(
    "teai.enterprise-event.v1", "fixture-source", "event-42", EventType.FileArrived,
    Instant.parse("2026-10-02T00:00:00.123456789Z"),
    FileArrived("fixture-document", "document-v1"), VersionedReference("観測\"\\\n", "revision\tβ")
  )
  private val _fixture_json = Json.obj(
    "schemaVersion" -> Json.fromString("teai.enterprise-event.v1"),
    "sourceIdentity" -> Json.fromString("fixture-source"),
    "eventId" -> Json.fromString("event-42"),
    "eventType" -> Json.fromString("FileArrived"),
    "occurredAt" -> Json.fromString("2026-10-02T00:00:00.123456789Z"),
    "payload" -> Json.obj("documentId" -> Json.fromString("fixture-document"),
      "documentRevision" -> Json.fromString("document-v1")),
    "provenance" -> Json.obj("identity" -> Json.fromString("観測\"\\\n"),
      "revision" -> Json.fromString("revision\tβ"))
  )
  private val _root_names = Vector("schemaVersion", "sourceIdentity", "eventId", "eventType",
    "occurredAt", "payload", "provenance")
  private val _nested_names = Vector("payload" -> Vector("documentId", "documentRevision"),
    "provenance" -> Vector("identity", "revision"))
  private val _wrong_strings = Vector(Json.Null, Json.fromInt(1), Json.True, Json.arr(), Json.obj())
  private val _nonobjects = Vector(Json.Null, Json.fromString("object"), Json.fromInt(1), Json.False, Json.arr())
  private val _scope = ConfiguredEventScope("fixture-source", VersionedReference("fixture-document", "document-v1"))
  private val _parameters = Test.Parameters.default.withMinSuccessfulTests(100)
  private val _text = Gen.frequency(
    2 -> Gen.const(""), 2 -> Gen.const(" \t\n"),
    3 -> Gen.oneOf("日本語λ🙂", "\"\\\n\r\t", "é漢字"),
    5 -> Gen.listOf(Gen.oneOf('a', 'Z', '0', '漢', 'λ', '\n', '\t', '\\', '"')).map(_.mkString)
  )
  private val _events = for {
    schema <- _text
    source <- _text
    eventid <- _text
    documentid <- _text
    documentrevision <- _text
    identity <- _text
    revision <- _text
    seconds <- Gen.choose(-2208988800L, 4102444800L)
    nanos <- Gen.choose(0, 999999999)
  } yield EnterpriseEvent(schema, source, eventid, EventType.FileArrived,
    Instant.ofEpochSecond(seconds, nanos.toLong), FileArrived(documentid, documentrevision),
    VersionedReference(identity, revision))

  private def _fields(event: EnterpriseEvent): Vector[(String, Json)] = {
    Vector(
      "schemaVersion" -> Json.fromString(event.schemaVersion),
      "sourceIdentity" -> Json.fromString(event.sourceIdentity),
      "eventId" -> Json.fromString(event.eventId),
      "eventType" -> Json.fromString("FileArrived"),
      "occurredAt" -> Json.fromString(event.occurredAt.toString),
      "payload" -> Json.obj("documentId" -> Json.fromString(event.payload.documentId),
        "documentRevision" -> Json.fromString(event.payload.documentRevision)),
      "provenance" -> Json.obj("identity" -> Json.fromString(event.provenance.identity),
        "revision" -> Json.fromString(event.provenance.revision))
    )
  }

  private def _replace(fields: Vector[(String, Json)], name: String, value: Json): Json = {
    Json.fromFields(fields.map { case (key, original) =>
      key -> (if (key == name) value else original)
    })
  }

  private def _nested(container: String, fields: Vector[(String, Json)]): Json = {
    _replace(_fields(_fixture), container, Json.fromFields(fields))
  }

  private def _entries(json: Json): Vector[(String, Json)] = {
    json.asObject.fold(Vector.empty[(String, Json)])(_.toVector)
  }

  "EnterpriseEventJson" should {
    "preserve application values and time" which {
      "encodes and decodes the independent complete AST fixture" in {
        Given("a complete typed Event and an independently hand-authored seven-field AST")
        val event = _fixture
        val ast = _fixture_json
        When("the Event is encoded and the independent AST is decoded")
        val encoded = EnterpriseEventJson.encode(event)
        val decoded = EnterpriseEventJson.decode(ast)
        Then("all fields, the discriminator, nested names and insertion order are exact")
        encoded shouldBe ast
        encoded.asObject.map(_.keys.toVector) shouldBe Some(_root_names)
        encoded.hcursor.downField("payload").focus.flatMap(_.asObject).map(_.keys.toVector) shouldBe
          Some(Vector("documentId", "documentRevision"))
        encoded.hcursor.downField("provenance").focus.flatMap(_.asObject).map(_.keys.toVector) shouldBe
          Some(Vector("identity", "revision"))
        decoded shouldBe Right(event)
        decoded.map(_.key) shouldBe Right(EventKey("fixture-source", "event-42"))
        EnterpriseEventJson.typeIdentity shouldBe "teai.enterprise-event.v1"
        EnterpriseEventJson.typeIdentity shouldBe EnterpriseEvent.SCHEMA_VERSION
        encoded.asObject.map(_.keys.toSet.intersect(Set("attemptId", "receivedAt", "key", "jobIds",
          "workflowHandle", "runId", "claim", "typeIdentity", "envelope", "status"))) shouldBe Some(Set.empty)
      }

      "preserves empty, whitespace, Unicode and escaped non-temporal strings" in {
        Given("complete Events with lexical edge cases in every non-temporal string field")
        val texts = Vector("", " \t\n", "日本語λ🙂", "\"\\\n\r\t", "unknown.schema")
        val events = texts.map { text =>
          _fixture.copy(schemaVersion = text, sourceIdentity = text, eventId = text,
            payload = FileArrived(text, text), provenance = VersionedReference(text, text))
        }
        val inputs = events.map(event => Json.fromFields(_fields(event)))
        When("the independently formed Event ASTs are decoded")
        val results = inputs.map(EnterpriseEventJson.decode)
        Then("even empty identity and unknown schema text remain exact structural values")
        results shouldBe events.map(Right(_))
        results.map(_.map(_.key)) shouldBe events.map(event => Right(event.key))
      }

      "leaves schema, scope and provenance meaning to independent configured validation" in {
        Given("structurally valid Events and a scope configured independently of those submissions")
        val events = Vector(
          _fixture.copy(schemaVersion = "unknown.schema"), _fixture.copy(schemaVersion = ""),
          _fixture.copy(sourceIdentity = ""), _fixture.copy(sourceIdentity = "other-source"),
          _fixture.copy(eventId = ""), _fixture.copy(payload = FileArrived("fixture-document", "document-v2")),
          _fixture.copy(payload = FileArrived("", "")),
          _fixture.copy(provenance = VersionedReference("", "revision")),
          _fixture.copy(provenance = VersionedReference("identity", "")), _fixture
        )
        val inputs = events.map(event => Json.fromFields(_fields(event)))
        val scope = _scope
        When("structural decoding is followed by the existing independent scope validator")
        val decoded = inputs.map(EnterpriseEventJson.decode)
        val validated = decoded.map(_.flatMap(event => ValidatedEvent.validate(event, scope).map(_.event)))
        Then("decode preserves every submission while the domain validator supplies its own rejections")
        decoded shouldBe events.map(Right(_))
        validated shouldBe Vector(
          Left(EventRejection.UnsupportedSchemaVersion("unknown.schema")), Left(EventRejection.UnsupportedSchemaVersion("")),
          Left(EventRejection.EmptySourceIdentity), Left(EventRejection.UnconfiguredSource("other-source", "fixture-source")),
          Left(EventRejection.EmptyEventId),
          Left(EventRejection.DocumentOutsideScope(VersionedReference("fixture-document", "document-v2"), scope.document)),
          Left(EventRejection.DocumentOutsideScope(VersionedReference("", ""), scope.document)),
          Left(EventRejection.InvalidProvenanceReference("identity")), Left(EventRejection.InvalidProvenanceReference("revision")),
          Right(_fixture)
        )
      }

      "roundtrips fixed epoch, nanosecond and extreme Instant values" in {
        Given("fixed negative and positive epochs, zero and nonzero nanos, and Instant extrema")
        val occurrences = Vector(Instant.ofEpochSecond(-1), Instant.ofEpochSecond(-1, 1), Instant.EPOCH,
          Instant.ofEpochSecond(1), Instant.ofEpochSecond(1, 999999999), Instant.MIN, Instant.MAX)
        val events = occurrences.map(occurredat => _fixture.copy(occurredAt = occurredat))
        When("the typed values are encoded then decoded")
        val results = events.map(event => EnterpriseEventJson.decode(EnterpriseEventJson.encode(event)))
        Then("complete Events, keys and every nanosecond are preserved without clock input")
        results shouldBe events.map(Right(_))
        results.map(_.map(_.occurredAt)) shouldBe occurrences.map(Right(_))
        results.map(_.map(_.key)) shouldBe events.map(event => Right(event.key))
      }

      "accepts a noncanonical timestamp lexeme and re-encodes its exact Instant canonically" in {
        Given("a complete AST with an independently supplied zero-fraction timestamp")
        val input = _replace(_fields(_fixture), "occurredAt", Json.fromString("2026-10-02T00:00:00.000Z"))
        val expected = _fixture.copy(occurredAt = Instant.parse("2026-10-02T00:00:00Z"))
        When("the AST is decoded then its typed value is encoded")
        val decoded = EnterpriseEventJson.decode(input)
        val encoded = decoded.map(EnterpriseEventJson.encode)
        Then("the temporal value is retained and the input lexeme is replaced by Instant.toString")
        decoded shouldBe Right(expected)
        encoded.map(_.hcursor.downField("occurredAt").focus) shouldBe Right(Some(Json.fromString("2026-10-02T00:00:00Z")))
      }

      "decodes reversed root, payload and provenance members identically" in {
        Given("the complete independent fixture with all three object member orders reversed")
        val fields = _fields(_fixture).map { case (name, value) =>
          name -> (if (name == "payload" || name == "provenance") Json.fromFields(_entries(value).reverse) else value)
        }
        val input = Json.fromFields(fields.reverse)
        When("the reordered AST is decoded")
        val result = EnterpriseEventJson.decode(input)
        Then("all typed fields and the EventKey equal the original fixture")
        result shouldBe Right(_fixture)
        result.map(_.key) shouldBe Right(_fixture.key)
      }
    }

    "reject closed schema violations" which {
      "requires an object for every nonobject root" in {
        Given("null, string, number, boolean and array root inputs")
        val inputs = _nonobjects
        When("each root is decoded")
        val results = inputs.map(EnterpriseEventJson.decode)
        Then("each first error is ObjectRequired at the empty path")
        results shouldBe Vector.fill(inputs.size)(Left(ObjectRequired(Vector.empty)))
      }

      _root_names.foreach { name =>
        s"requires the root field $name" in {
          Given(s"a complete root with only $name omitted")
          val input = Json.fromFields(_fields(_fixture).filterNot(_._1 == name))
          When("the incomplete root is decoded")
          val result = EnterpriseEventJson.decode(input)
          Then("the missing field path identifies the exact absent key")
          result shouldBe Left(MissingField(Vector(name)))
        }
      }

      Vector("schemaVersion", "sourceIdentity", "eventId", "eventType", "occurredAt").foreach { name =>
        s"requires a string at root field $name including present null" in {
          Given(s"complete roots with each nonstring JSON type at $name")
          val inputs = _wrong_strings.map(value => _replace(_fields(_fixture), name, value))
          When("the roots are decoded")
          val results = inputs.map(EnterpriseEventJson.decode)
          Then("a present wrong type uses StringRequired rather than MissingField")
          results shouldBe Vector.fill(inputs.size)(Left(StringRequired(Vector(name))))
        }
      }

      "rejects unknown empty, case-changed and unrelated EventType tags exactly" in {
        Given("empty, lowercase, case-changed and unrelated discriminator strings")
        val tags = Vector("", "filearrived", "fileArrived", "FILEARRIVED", "Other", " FileArrived ")
        val inputs = tags.map(tag => _replace(_fields(_fixture), "eventType", Json.fromString(tag)))
        When("the discriminator-bearing roots are decoded")
        val results = inputs.map(EnterpriseEventJson.decode)
        Then("each unknown actual tag is preserved without defaults or normalization")
        results shouldBe tags.map(tag => Left(UnknownEventType(tag)))
      }

      "rejects invalid occurrence text with its exact submitted string" in {
        Given("empty, whitespace, nondate, invalid calendar and trailing-garbage timestamps")
        val texts = Vector("", " \t\n", "not-a-date", "2026-02-30T00:00:00Z", "2026-10-02T00:00:00Zgarbage")
        val inputs = texts.map(text => _replace(_fields(_fixture), "occurredAt", Json.fromString(text)))
        When("the roots are decoded across the temporal conversion boundary")
        val results = inputs.map(EnterpriseEventJson.decode)
        Then("every expected parse failure is a value containing only the exact path and actual input")
        results shouldBe texts.map(text => Left(InvalidOccurredAt(Vector("occurredAt"), text)))
      }

      _nested_names.foreach { case (container, names) =>
        s"requires an object at $container including present null" in {
          Given(s"complete roots containing each nonobject type at $container")
          val inputs = _nonobjects.map(value => _replace(_fields(_fixture), container, value))
          When("each root is decoded")
          val results = inputs.map(EnterpriseEventJson.decode)
          Then("the containing-object path is retained in ObjectRequired")
          results shouldBe Vector.fill(inputs.size)(Left(ObjectRequired(Vector(container))))
        }

        names.foreach { name =>
          s"requires nested field $container.$name" in {
            Given(s"a closed $container object with only $name missing")
            val fields = names.filterNot(_ == name).map(_ -> Json.fromString("valid"))
            val input = _nested(container, fields)
            When("the incomplete nested input is decoded")
            val result = EnterpriseEventJson.decode(input)
            Then("MissingField includes both the container and absent name")
            result shouldBe Left(MissingField(Vector(container, name)))
          }

          s"requires a string at nested field $container.$name including present null" in {
            Given(s"closed $container objects with each nonstring type at $name")
            val inputs = _wrong_strings.map { wrong =>
              _nested(container, names.map(key => key -> (if (key == name) wrong else Json.fromString("valid"))))
            }
            When("the malformed nested inputs are decoded")
            val results = inputs.map(EnterpriseEventJson.decode)
            Then("StringRequired preserves the exact nested field path")
            results shouldBe Vector.fill(inputs.size)(Left(StringRequired(Vector(container, name))))
          }
        }

        s"rejects sorted extras and near-miss aliases in $container" in {
          Given(s"all required $container keys plus reverse-ordered foreign and alias keys")
          val extras = Vector("z-extra", names.head + "Alias", "a-extra", names.last + "_")
          val fields = names.map(_ -> Json.fromString("valid")) ++ extras.map(_ -> Json.Null)
          val inputs = Vector(_nested(container, fields), _nested(container, fields.reverse))
          When("both nested member orders are decoded")
          val results = inputs.map(EnterpriseEventJson.decode)
          Then("all actual disallowed names are returned in sorted order at the containing path")
          results shouldBe Vector.fill(2)(Left(UnknownFields(Vector(container), extras.sorted)))
        }
      }

      "rejects every foreign root name with sorted actual names independent of member order" in {
        Given("a complete root with delivery, runtime, claim, envelope and near-miss alias keys")
        val extras = Vector("workflowHandle", "attemptId", "receivedAt", "key", "jobIds", "runId", "claim",
          "typeIdentity", "envelope", "payloadEnvelope", "status", "typedValue", "sourceidentity", "schema_version", "eventID")
        val fields = _fields(_fixture) ++ extras.map(_ -> Json.Null)
        val inputs = Vector(Json.fromFields(fields), Json.fromFields(fields.reverse))
        When("both root member orders are decoded")
        val results = inputs.map(EnterpriseEventJson.decode)
        Then("no foreign field is ignored or adopted and all actual names are sorted")
        results shouldBe Vector.fill(2)(Left(UnknownFields(Vector.empty, extras.sorted)))
      }
    }

    "choose the first structural failure deterministically" which {
      "checks every required root field before extras or malformed content" in {
        Given("each absent root field combined with extras and malformed values in all remaining fields")
        val inputs = _root_names.map { missing =>
          Json.fromFields(_root_names.filterNot(_ == missing).map(_ -> Json.Null) ++ Vector("z-extra" -> Json.Null))
        }
        When("the simultaneously malformed roots are decoded")
        val results = inputs.map(EnterpriseEventJson.decode)
        Then("the exact missing field wins over every extra and content defect")
        results shouldBe _root_names.map(name => Left(MissingField(Vector(name))))
      }

      "checks required root keys in constructor order when several are absent" in {
        Given("every suffix of the required key order is missing with an additional foreign key")
        val inputs = _root_names.indices.map { index =>
          Json.fromFields(_root_names.take(index).map(_ -> Json.Null) ++ Vector("foreign" -> Json.Null))
        }.toVector
        When("each incomplete root is decoded")
        val results = inputs.map(EnterpriseEventJson.decode)
        Then("the first missing key follows constructor order rather than object order")
        results shouldBe _root_names.map(name => Left(MissingField(Vector(name))))
      }

      "checks root extras before all malformed root and nested contents" in {
        Given("all required root keys with wrong types plus reversed foreign names")
        val input = Json.fromFields(_root_names.map(_ -> Json.Null) ++
          Vector("z-extra" -> Json.Null, "a-extra" -> Json.Null))
        When("the root is decoded")
        val result = EnterpriseEventJson.decode(input)
        Then("the sorted actual root extras precede every content defect")
        result shouldBe Left(UnknownFields(Vector.empty, Vector("a-extra", "z-extra")))
      }

      Vector("schemaVersion", "sourceIdentity", "eventId", "eventType", "occurredAt").zipWithIndex.foreach {
        case (name, index) =>
          s"checks root string $name before all later content" in {
            Given(s"valid earlier fields and nonstring values at $name and every later root field")
            val fields = _fields(_fixture).zipWithIndex.map { case ((key, value), position) =>
              key -> (if (position >= index) Json.Null else value)
            }
            val input = Json.fromFields(fields.reverse)
            When("the root with simultaneous content defects is decoded")
            val result = EnterpriseEventJson.decode(input)
            Then("constructor order determines the first string rejection")
            result shouldBe Left(StringRequired(Vector(name)))
          }
      }

      "checks the known discriminator before timestamp and nested failures" in {
        Given("an unknown tag, invalid timestamp and nonobject payload and provenance")
        val fields = _fields(_fixture).map { case (name, value) =>
          name -> (name match {
            case "eventType" => Json.fromString("fileArrived")
            case "occurredAt" => Json.fromString("invalid-time")
            case "payload" | "provenance" => Json.Null
            case _ => value
          })
        }
        val input = Json.fromFields(fields)
        When("the complete root is decoded")
        val result = EnterpriseEventJson.decode(input)
        Then("UnknownEventType precedes temporal parsing and nested object checks")
        result shouldBe Left(UnknownEventType("fileArrived"))
      }

      "checks occurrence parsing before payload and provenance" in {
        Given("a known tag, invalid timestamp and nonobject nested values")
        val input = Json.fromFields(_fields(_fixture).map { case (name, value) =>
          name -> (name match {
            case "occurredAt" => Json.fromString("invalid-time")
            case "payload" | "provenance" => Json.Null
            case _ => value
          })
        })
        When("the root is decoded")
        val result = EnterpriseEventJson.decode(input)
        Then("the exact temporal rejection precedes all nested failures")
        result shouldBe Left(InvalidOccurredAt(Vector("occurredAt"), "invalid-time"))
      }

      "checks the payload object before the provenance object" in {
        Given("valid root strings and two nonobject nested values")
        val input = Json.fromFields(_fields(_fixture).map { case (name, value) =>
          name -> (if (name == "payload" || name == "provenance") Json.Null else value)
        })
        When("the root is decoded")
        val result = EnterpriseEventJson.decode(input)
        Then("payload is the first required nested object")
        result shouldBe Left(ObjectRequired(Vector("payload")))
      }

      _nested_names.foreach { case (container, names) =>
        s"checks missing $container keys in order before extras and content" in {
          Given(s"missing first or second $container fields combined with foreign names and malformed retained content")
          val inputs = Vector(
            _nested(container, Vector("z-extra" -> Json.Null)),
            _nested(container, Vector(names.head -> Json.Null, "z-extra" -> Json.Null))
          )
          When("the incomplete nested objects are decoded")
          val results = inputs.map(EnterpriseEventJson.decode)
          Then("first then second required-field absence wins before extras and field types")
          results shouldBe names.map(name => Left(MissingField(Vector(container, name))))
        }

        s"checks $container extras before nested field types" in {
          Given(s"both required $container fields with wrong types and reverse-ordered extra keys")
          val input = _nested(container, names.map(_ -> Json.Null) ++
            Vector("z-extra" -> Json.Null, "a-extra" -> Json.Null))
          When("the malformed nested object is decoded")
          val result = EnterpriseEventJson.decode(input)
          Then("sorted actual nested extras precede the first field type failure")
          result shouldBe Left(UnknownFields(Vector(container), Vector("a-extra", "z-extra")))
        }

        s"checks the first $container string before the second" in {
          Given(s"both required $container fields with nonstring values and no extras")
          val input = _nested(container, names.reverse.map(_ -> Json.Null))
          When("the malformed nested object is decoded")
          val result = EnterpriseEventJson.decode(input)
          Then("the first field type wins despite reversed object member order")
          result shouldBe Left(StringRequired(Vector(container, names.head)))
        }
      }

      "completes every payload check before any provenance failure" in {
        Given("payload defects at each decoding stage paired with a nonobject provenance")
        val payloads = Vector(Json.Null, Json.obj(), Json.obj("documentId" -> Json.Null),
          Json.obj("documentId" -> Json.Null, "documentRevision" -> Json.Null, "extra" -> Json.Null),
          Json.obj("documentId" -> Json.Null, "documentRevision" -> Json.Null),
          Json.obj("documentId" -> Json.fromString("valid"), "documentRevision" -> Json.Null))
        val inputs = payloads.map { payload =>
          Json.fromFields(_fields(_fixture).map { case (name, value) =>
            name -> (name match {
              case "payload" => payload
              case "provenance" => Json.Null
              case _ => value
            })
          })
        }
        val expected: Vector[EnterpriseEventJsonRejection] = Vector(
          ObjectRequired(Vector("payload")), MissingField(Vector("payload", "documentId")),
          MissingField(Vector("payload", "documentRevision")), UnknownFields(Vector("payload"), Vector("extra")),
          StringRequired(Vector("payload", "documentId")), StringRequired(Vector("payload", "documentRevision")))
        When("the roots with simultaneous payload and provenance defects are decoded")
        val results = inputs.map(EnterpriseEventJson.decode)
        Then("each payload failure precedes even the provenance object check")
        results shouldBe expected.map(Left(_))
      }
    }

    "satisfy generated Event conversion laws" which {
      "roundtrips every generated field, key and nanosecond for at least 100 cases" in {
        Given("a generator varying all seven non-temporal strings, epoch seconds and nanoseconds")
        val property = Prop.forAll(_events) { event =>
          Given("one complete generated Event including lexical edge cases and a fixed generated Instant")
          val input = event
          When("the Event is encoded then decoded")
          val result = EnterpriseEventJson.decode(EnterpriseEventJson.encode(input))
          Then("the complete value, key, occurrence and nanosecond precision remain exact")
          result shouldBe Right(input)
          result.map(_.key) shouldBe Right(input.key)
          result.map(_.occurredAt) shouldBe Right(input.occurredAt)
          result.map(_.occurredAt.getNano) shouldBe Right(input.occurredAt.getNano)
          true
        }
        When("at least 100 complete generated Event trials are interpreted")
        val result = Test.check(_parameters, property)
        Then("every roundtrip trial satisfies exact Event equality")
        result.passed shouldBe true
        result.succeeded should be >= 100
      }

      "decodes independent root and nested permutations for at least 100 cases" in {
        Given("generated Events and independent permutations of all three object member orders")
        val permutations = for {
          root <- Gen.oneOf(_root_names.permutations.toVector)
          payload <- Gen.oneOf(Vector("documentId", "documentRevision").permutations.toVector)
          provenance <- Gen.oneOf(Vector("identity", "revision").permutations.toVector)
        } yield (root.toVector, payload.toVector, provenance.toVector)
        val property = Prop.forAll(_events, permutations) { (event, orders) =>
          Given("one generated Event with independently permuted root, payload and provenance members")
          val (rootorder, payloadorder, provenanceorder) = orders
          val fields = _fields(event).map { case (name, value) =>
            val ordered = name match {
              case "payload" => payloadorder.flatMap(key => _entries(value).filter(_._1 == key))
              case "provenance" => provenanceorder.flatMap(key => _entries(value).filter(_._1 == key))
              case _ => Vector.empty
            }
            name -> (if (name == "payload" || name == "provenance") Json.fromFields(ordered) else value)
          }
          val input = Json.fromFields(rootorder.flatMap(name => fields.filter(_._1 == name)))
          When("the independently formed permuted AST is decoded")
          val result = EnterpriseEventJson.decode(input)
          Then("object member order does not change any supplied Event field or key")
          result shouldBe Right(event)
          result.map(_.key) shouldBe Right(event.key)
          true
        }
        When("at least 100 generated three-object permutation trials are interpreted")
        val result = Test.check(_parameters, property)
        Then("every permuted input retains its full unchanged Event")
        result.passed shouldBe true
        result.succeeded should be >= 100
      }

      "contains generated guaranteed-invalid timestamp inputs for at least 100 cases" in {
        Given("complete generated Events and timestamp text with a guaranteed invalid prefix")
        val invalid = _text.map("not-an-instant:" + _)
        val property = Prop.forAll(_events, invalid) { (event, actual) =>
          Given("an otherwise structurally valid root with one generated invalid occurredAt string")
          val input = _replace(_fields(event), "occurredAt", Json.fromString(actual))
          When("the root crosses the temporal decode boundary")
          val result = EnterpriseEventJson.decode(input)
          Then("no expected parse exception escapes and the exact invalid input remains in the rejection")
          result shouldBe Left(InvalidOccurredAt(Vector("occurredAt"), actual))
          true
        }
        When("at least 100 generated invalid timestamp trials are interpreted")
        val result = Test.check(_parameters, property)
        Then("every invalid timestamp returns the exact structured rejection")
        result.passed shouldBe true
        result.succeeded should be >= 100
      }

      "reports generated wrong nested field types for at least 100 cases" in {
        Given("generated valid roots, all four nested fields and all five wrong string types")
        val targets = Gen.oneOf(Vector("payload" -> "documentId", "payload" -> "documentRevision",
          "provenance" -> "identity", "provenance" -> "revision"))
        val wrongtypes = Gen.oneOf(_wrong_strings)
        val property = Prop.forAll(_events, targets, wrongtypes) { (event, target, wrong) =>
          Given("one nested wrong-type field with every earlier structural field valid")
          val (container, field) = target
          val fields = _fields(event).map { case (name, value) =>
            name -> (if (name == container) _replace(_entries(value), field, wrong) else value)
          }
          val input = Json.fromFields(fields)
          When("the root containing the generated wrong type is decoded")
          val result = EnterpriseEventJson.decode(input)
          Then("StringRequired retains the exact selected container and field path")
          result shouldBe Left(StringRequired(Vector(container, field)))
          true
        }
        When("at least 100 generated nested wrong-type trials are interpreted")
        val result = Test.check(_parameters, property)
        Then("every malformed nested field retains its precise rejection path")
        result.passed shouldBe true
        result.succeeded should be >= 100
      }
    }
  }
}
