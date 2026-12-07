package org.simplemodeling.textus.enterpriseapplicationintegration.domain

import io.circe.Json
import org.scalacheck.{Gen, Prop, Test}
import org.scalatest.GivenWhenThen
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec
import GoalOutcomeJsonRejection.*
import ValidatedGoalOutcome.*

/**
 * Application AST schema, lossless conversion and deterministic structural rejection.
 *
 * @since Oct.  2, 2026
 * @version Oct.  2, 2026
 */
class GoalOutcomeJsonSpec extends AnyWordSpec with Matchers with GivenWhenThen {
  private val _document = VersionedReference("fixture-document", "document-v1")
  private val _other = VersionedReference("観測\"\\\n", "revision\tβ")
  private val _facts = Vector(_other, _document, _other)
  private val _evidence = Vector(_document, _document, _other)
  private val _parameters = Test.Parameters.default.withMinSuccessfulTests(100)
  private val _text = Gen.frequency(
    2 -> Gen.const(""), 2 -> Gen.const(" \t\n"),
    3 -> Gen.oneOf("日本語λ🙂", "\"\\\n\r\t", "é漢字"),
    5 -> Gen.listOf(Gen.oneOf('a', 'Z', '0', '漢', 'λ', '\n', '\t', '\\', '"')).map(_.mkString)
  )
  private val _reference = for {
    identity <- _text
    revision <- _text
  } yield VersionedReference(identity, revision)
  private val _references = for {
    size <- Gen.choose(0, 5)
    references <- Gen.listOfN(size, _reference)
  } yield references.toVector ++ references.headOption.toVector
  private val _values = for {
    text <- _text
    message <- _text
    facts <- _references
    evidence <- _references
  } yield _variants(text, message, facts, evidence)
  private val _wrong_strings = Vector(Json.Null, Json.fromInt(1), Json.True, Json.arr(), Json.obj())
  private val _wrong_arrays = Vector(Json.Null, Json.fromString("[]"), Json.fromInt(1), Json.False, Json.obj())
  private val _nonobjects = Vector(Json.arr(), Json.fromString("object"), Json.fromInt(1), Json.True, Json.Null)
  private val _fixtures = _variants("要約\"\\\n", "failure\tmessage", _facts, _evidence)
  private val _fixture_asts = Vector(
    Json.obj("outcome" -> Json.fromString("Succeeded"), "summary" -> Json.fromString("要約\"\\\n"),
      "facts" -> Json.arr(_reference_json(_other), _reference_json(_document), _reference_json(_other)),
      "evidence" -> Json.arr(_reference_json(_document), _reference_json(_document), _reference_json(_other))),
    Json.obj("outcome" -> Json.fromString("Failed"), "errorCode" -> Json.fromString("要約\"\\\n"),
      "message" -> Json.fromString("failure\tmessage"),
      "facts" -> Json.arr(_reference_json(_other), _reference_json(_document), _reference_json(_other)),
      "evidence" -> Json.arr(_reference_json(_document), _reference_json(_document), _reference_json(_other))),
    Json.obj("outcome" -> Json.fromString("Cancelled"), "reason" -> Json.fromString("要約\"\\\n"),
      "facts" -> Json.arr(_reference_json(_other), _reference_json(_document), _reference_json(_other)),
      "evidence" -> Json.arr(_reference_json(_document), _reference_json(_document), _reference_json(_other)))
  )

  private def _variants(
    text: String, message: String, facts: Vector[VersionedReference], evidence: Vector[VersionedReference]
  ): Vector[GoalOutcome] = {
    Vector(GoalOutcome.Succeeded(text, facts, evidence), GoalOutcome.Failed(text, message, facts, evidence),
      GoalOutcome.Cancelled(text, facts, evidence))
  }

  private def _reference_json(reference: VersionedReference): Json = {
    Json.obj("identity" -> Json.fromString(reference.identity), "revision" -> Json.fromString(reference.revision))
  }

  private def _fields(outcome: GoalOutcome): Vector[(String, Json)] = {
    val textfields = outcome match {
      case GoalOutcome.Succeeded(summary, _, _) =>
        Vector("outcome" -> Json.fromString("Succeeded"), "summary" -> Json.fromString(summary))
      case GoalOutcome.Failed(errorcode, message, _, _) =>
        Vector("outcome" -> Json.fromString("Failed"), "errorCode" -> Json.fromString(errorcode), "message" -> Json.fromString(message))
      case GoalOutcome.Cancelled(reason, _, _) =>
        Vector("outcome" -> Json.fromString("Cancelled"), "reason" -> Json.fromString(reason))
    }
    textfields ++ Vector(
      "facts" -> Json.fromValues(outcome.documentFactReferences.map(_reference_json)),
      "evidence" -> Json.fromValues(outcome.evidenceReferences.map(_reference_json))
    )
  }

  private def _replace(fields: Vector[(String, Json)], name: String, value: Json): Json = {
    Json.fromFields(fields.map { case (key, original) => key -> (if (key == name) value else original) })
  }

  private def _reorder(json: Json, shift: Int, reverse: Boolean): Json = {
    json.asObject match {
      case Some(fields) =>
        val entries = fields.toVector.map { case (name, value) => name -> _reorder(value, shift, reverse) }
        val ordered = if (reverse) entries.reverse else entries
        val (first, last) = ordered.splitAt(if (ordered.isEmpty) 0 else shift % ordered.size)
        Json.fromFields(last ++ first)
      case None => json.asArray match {
        case Some(items) => Json.fromValues(items.map(_reorder(_, shift, reverse)))
        case None => json
      }
    }
  }

  "GoalOutcomeJson" should {
    "preserve complete application values" which {
      _fixtures.zip(_fixture_asts).zip(Vector("Succeeded", "Failed", "Cancelled")).foreach { case ((outcome, ast), tag) =>
        s"encodes and decodes the exact $tag AST fixture" in {
          Given(s"the complete $tag value and its independently authored closed AST fixture")
          val fixture = ast
          When("the value is encoded and the fixture is decoded")
          val encoded = GoalOutcomeJson.encode(outcome)
          val decoded = GoalOutcomeJson.decode(fixture)
          Then("all text and ordered duplicate references remain exact and business success stays variant-specific")
          encoded shouldBe fixture
          encoded.asObject.map(_.keys.toVector) shouldBe Some(_fields(outcome).map(_._1))
          Vector("facts", "evidence").map { name =>
            encoded.hcursor.downField(name).focus.flatMap(_.asArray).map(_.map(_.asObject.map(_.keys.toVector)))
          } shouldBe Vector.fill(2)(Some(Vector.fill(3)(Some(Vector("identity", "revision")))))
          decoded shouldBe Right(outcome)
          decoded.map(_.documentFactReferences) shouldBe Right(_facts)
          decoded.map(_.evidenceReferences) shouldBe Right(_evidence)
          decoded.map(_.isBusinessSuccess) shouldBe Right(tag == "Succeeded")
          GoalOutcomeJson.typeIdentity shouldBe "teai.goal-outcome.v1"
          GoalOutcomeJson.typeIdentity shouldBe GoalOutcome.TYPE_IDENTITY
        }
      }

      "accepts reordered root and reference members without reordering arrays" in {
        Given("independent fixtures with duplicate references and reversed object members")
        val fixtures = _fixture_asts.map(_reorder(_, 0, true))
        When("the reordered AST fixtures are decoded")
        val results = fixtures.map(GoalOutcomeJson.decode)
        Then("every supplied value, reference order and duplicate is retained")
        results shouldBe _fixtures.map(Right(_))
      }

      "decodes lexical empty values before independent domain rejection" in {
        Given("empty variant strings, empty vectors and a separately configured expected document")
        val outcomes = _variants("", "", Vector.empty, Vector.empty)
        val inputs = outcomes.map(outcome => Json.fromFields(_fields(outcome)))
        val document = _document
        When("the ASTs are decoded and independently domain-validated")
        val decoded = inputs.map(GoalOutcomeJson.decode)
        val validated = decoded.map(_.map(ValidatedGoalOutcome.validate(_, document)))
        Then("structural conversion preserves emptiness and domain validation rejects the required variant text")
        decoded shouldBe outcomes.map(Right(_))
        validated shouldBe Vector(Right(Left(GoalOutcomeRejection.EmptySummary)),
          Right(Left(GoalOutcomeRejection.EmptyErrorCode)), Right(Left(GoalOutcomeRejection.EmptyCancellationReason)))
      }

      "preserves whitespace, empty reference fields and empty collections for domain validation" in {
        Given("whitespace declarations with empty references or empty collections and an independent document")
        val emptyreference = VersionedReference("", "")
        val outcomes = Vector[GoalOutcome](
          GoalOutcome.Succeeded(" \t", Vector(emptyreference), _evidence),
          GoalOutcome.Failed(" ", "\n", _facts, Vector(emptyreference)),
          GoalOutcome.Cancelled("\t", Vector.empty, _evidence),
          GoalOutcome.Succeeded(" ", _facts, Vector.empty),
          GoalOutcome.Succeeded(" \t", _facts, _evidence)
        )
        val inputs = outcomes.map(outcome => Json.fromFields(_fields(outcome)))
        When("structural decoding is followed by the existing independent domain validator")
        val decoded = inputs.map(GoalOutcomeJson.decode)
        val validated = decoded.map(_.map(ValidatedGoalOutcome.validate(_, _document).map(_.outcome)))
        Then("the shape remains intact while domain errors retain their separate vocabulary")
        decoded shouldBe outcomes.map(Right(_))
        validated shouldBe Vector(
          Right(Left(GoalOutcomeRejection.InvalidFactReference(0, "identity"))),
          Right(Left(GoalOutcomeRejection.InvalidEvidenceReference(0, "identity"))),
          Right(Left(GoalOutcomeRejection.MissingDocumentFact(_document))),
          Right(Left(GoalOutcomeRejection.MissingDocumentEvidence(_document))), Right(Right(outcomes.last))
        )
      }

      "decodes a wrong revision without adopting it as expected configuration" in {
        Given("a structurally complete declaration of a different document revision and independent expected configuration")
        val submitted = VersionedReference("fixture-document", "document-v2")
        val outcome: GoalOutcome.Succeeded = GoalOutcome.Succeeded("summary", Vector(submitted), Vector(submitted))
        val input = Json.fromFields(_fields(outcome))
        val expected = _document
        When("the submitted AST is decoded and separately validated against the configured document")
        val decoded = GoalOutcomeJson.decode(input)
        val validated = decoded.map(ValidatedGoalOutcome.validate(_, expected))
        Then("decode retains the submitted revision and domain validation requires the independently expected document")
        decoded shouldBe Right(outcome)
        validated shouldBe Right(Left(GoalOutcomeRejection.MissingDocumentFact(expected)))
      }
    }

    "reject invalid roots and discriminators" which {
      "requires an object for every nonobject root" in {
        Given("array, string, number, boolean and null roots")
        val inputs = _nonobjects
        When("each root is decoded")
        val results = inputs.map(GoalOutcomeJson.decode)
        Then("the root object rejection uses the empty path")
        results shouldBe Vector.fill(inputs.size)(Left(ObjectRequired(Vector.empty)))
      }

      "requires a present string outcome before other fields" in {
        Given("a missing discriminator and every nonstring discriminator with additional malformed fields")
        val inputs = Vector(Json.obj("status" -> Json.Null)) ++
          _wrong_strings.map(value => Json.obj("outcome" -> value, "summary" -> Json.Null, "extra" -> Json.Null))
        When("the roots are decoded")
        val results = inputs.map(GoalOutcomeJson.decode)
        Then("missing and nonstring discriminator errors precede all other defects")
        results shouldBe Vector(Left(MissingField(Vector("outcome")))) ++
          Vector.fill(_wrong_strings.size)(Left(StringRequired(Vector("outcome"))))
      }

      "rejects every unknown tag without defaults or case normalization" in {
        Given("empty, case-changed and unrelated tags with simultaneously missing fields and extras")
        val tags = Vector("", "succeeded", "SUCCEEDED", "failed", "cancelled", "Unknown", " Succeeded ", "🙂")
        val inputs = tags.map(tag => Json.obj("outcome" -> Json.fromString(tag), "runId" -> Json.Null))
        When("each unknown discriminator is decoded")
        val results = inputs.map(GoalOutcomeJson.decode)
        Then("the exact submitted string is retained in UnknownOutcome")
        results shouldBe tags.map(tag => Left(UnknownOutcome(tag)))
      }
    }

    "enforce the closed variant schema" which {
      _fixtures.zip(Vector("Succeeded", "Failed", "Cancelled")).foreach { case (outcome, tag) =>
        s"requires every $tag field including both arrays" in {
          Given(s"the $tag fixture with each required key independently omitted")
          val fields = _fields(outcome)
          val inputs = fields.map { case (name, _) => name -> Json.fromFields(fields.filterNot(_._1 == name)) }
          When("each omitted-field AST is decoded")
          val results = inputs.map { case (name, input) => name -> GoalOutcomeJson.decode(input) }
          Then("the exact omitted field is reported without a default value")
          results shouldBe fields.map { case (name, _) => name -> Left(MissingField(Vector(name))) }
        }

        s"requires exact string types for $tag text" in {
          Given(s"every variant text field of $tag independently replaced by a nonstring or null")
          val fields = _fields(outcome)
          val inputs = fields.filterNot(entry => Set("outcome", "facts", "evidence").contains(entry._1)).flatMap {
            case (name, _) => _wrong_strings.map(value => name -> _replace(fields, name, value))
          }
          When("each malformed text AST is decoded")
          val results = inputs.map { case (name, input) => name -> GoalOutcomeJson.decode(input) }
          Then("the exact text path is returned without coercion")
          results shouldBe inputs.map { case (name, _) => name -> Left(StringRequired(Vector(name))) }
        }

        s"requires arrays for $tag facts and evidence" in {
          Given(s"each $tag array independently replaced by a nonarray or null")
          val fields = _fields(outcome)
          val inputs = Vector("facts", "evidence").flatMap(name => _wrong_arrays.map(value => name -> _replace(fields, name, value)))
          When("the malformed array ASTs are decoded")
          val results = inputs.map { case (name, input) => name -> GoalOutcomeJson.decode(input) }
          Then("each array type rejection carries its exact field path")
          results shouldBe inputs.map { case (name, _) => name -> Left(ArrayRequired(Vector(name))) }
        }

        s"rejects foreign variant and envelope fields in $tag" in {
          Given(s"a complete $tag root with foreign variant fields and envelope metadata")
          val fields = _fields(outcome)
          val foreign = Vector("summary", "errorCode", "message", "reason").filterNot(name => fields.exists(_._1 == name))
          val extras = foreign ++ Vector("status", "typeIdentity", "runId", "z-extra", "a-extra")
          val input = Json.fromFields(fields ++ extras.reverse.map(_ -> Json.Null))
          When("the extended root is decoded")
          val result = GoalOutcomeJson.decode(input)
          Then("all actual additional key names are sorted and rejected at the root")
          result shouldBe Left(UnknownFields(Vector.empty, extras.sorted))
        }
      }
    }

    "enforce reference shape and exact indexed paths" which {
      Vector("facts", "evidence").foreach { name =>
        s"requires objects at first and later $name indices" in {
          Given(s"nonobject and null $name items at index zero or two among valid siblings")
          val fields = _fields(_fixtures.head)
          val valid = _reference_json(_document)
          val inputs = Vector(0, 2).flatMap(index => _nonobjects.map { malformed =>
            index -> _replace(fields, name, Json.fromValues(Vector.fill(index)(valid) :+ malformed))
          })
          When("each malformed collection is decoded")
          val results = inputs.map { case (index, input) => index -> GoalOutcomeJson.decode(input) }
          Then("the array name and original zero-based index identify the object failure")
          results shouldBe inputs.map { case (index, _) => index -> Left(ObjectRequired(Vector(name, index.toString))) }
        }

        s"requires both reference fields in $name" in {
          Given(s"reference identity or revision omitted at the first and later $name index")
          val fields = _fields(_fixtures.head)
          val valid = _reference_json(_document)
          val inputs = Vector(0, 2).flatMap(index => Vector("identity", "revision").map { omitted =>
            val item = Json.fromFields(Vector("identity" -> Json.fromString("id"), "revision" -> Json.fromString("rev")).filterNot(_._1 == omitted))
            (index, omitted, _replace(fields, name, Json.fromValues(Vector.fill(index)(valid) :+ item)))
          })
          When("each incomplete reference collection is decoded")
          val results = inputs.map { case (index, omitted, input) => GoalOutcomeJson.decode(input) }
          Then("the missing field path includes the original array index")
          results shouldBe inputs.map { case (index, omitted, _) => Left(MissingField(Vector(name, index.toString, omitted))) }
        }

        s"requires reference strings without coercion in $name" in {
          Given(s"nonstring and null identity or revision at the first and later $name index")
          val fields = _fields(_fixtures.head)
          val valid = _reference_json(_document)
          val referencefields = Vector("identity" -> Json.fromString("id"), "revision" -> Json.fromString("rev"))
          val inputs = Vector(0, 2).flatMap(index => Vector("identity", "revision").flatMap(field => _wrong_strings.map { value =>
            val item = _replace(referencefields, field, value)
            (index, field, _replace(fields, name, Json.fromValues(Vector.fill(index)(valid) :+ item)))
          }))
          When("each malformed reference collection is decoded")
          val results = inputs.map { case (_, _, input) => GoalOutcomeJson.decode(input) }
          Then("the string rejection includes the exact indexed reference field")
          results shouldBe inputs.map { case (index, field, _) => Left(StringRequired(Vector(name, index.toString, field))) }
        }

        s"rejects extra reference keys and aliases in $name" in {
          Given(s"complete $name references with aliases or extra keys, and alias-only incomplete references")
          val fields = _fields(_fixtures.head)
          val valid = _reference_json(_document)
          val extras = Vector("version", "id", "z-extra", "a-extra")
          val extended = Json.obj("identity" -> Json.fromString("id"), "revision" -> Json.fromString("rev"),
            "version" -> Json.Null, "id" -> Json.Null, "z-extra" -> Json.Null, "a-extra" -> Json.Null)
          val alias = Json.obj("id" -> Json.fromString("id"), "version" -> Json.fromString("rev"))
          val inputs = Vector(extended, alias).map(item => _replace(fields, name, Json.arr(valid, valid, item)))
          When("both reference forms are decoded")
          val results = inputs.map(GoalOutcomeJson.decode)
          Then("extras are sorted at the containing object while aliases do not satisfy required identity")
          results shouldBe Vector(Left(UnknownFields(Vector(name, "2"), extras.sorted)),
            Left(MissingField(Vector(name, "2", "identity"))))
        }
      }
    }

    "report the first structural defect in contract order" which {
      "prioritizes variant missing fields before extras and malformed content" in {
        Given("known variants with successive required keys absent, earlier values malformed and unknown keys present")
        val inputs = _fixtures.flatMap { outcome =>
          val fields = _fields(outcome)
          val required = fields.filterNot(_._1 == "outcome").map(_._1)
          required.indices.map { index =>
            val remaining = required.drop(index).toSet
            val malformed = fields.filterNot(entry => remaining.contains(entry._1)).map {
              case (name, value) => name -> (if (name == "outcome") value else Json.Null)
            }
            required(index) -> Json.fromFields(malformed :+ ("unknown" -> Json.Null))
          }
        }
        When("every simultaneous-defect root is decoded")
        val results = inputs.map { case (_, input) => GoalOutcomeJson.decode(input) }
        Then("the earliest remaining schema field is the sole rejection")
        results shouldBe inputs.map { case (name, _) => Left(MissingField(Vector(name))) }
      }

      "prioritizes root extras before text and text before facts before evidence" in {
        Given("complete shapes with simultaneous text and array defects, plus a root-extra case")
        val succeeded = _fields(_fixtures.head)
        val failed = _fields(_fixtures(1))
        val cancelled = _fields(_fixtures(2))
        val inputs = Vector(
          Json.fromFields(succeeded.map { case (name, value) => name -> (if (name == "outcome") value else Json.Null) } :+ ("extra" -> Json.Null)),
          Json.obj("outcome" -> Json.fromString("Succeeded"), "summary" -> Json.Null, "facts" -> Json.Null, "evidence" -> Json.Null),
          Json.obj("outcome" -> Json.fromString("Failed"), "errorCode" -> Json.Null, "message" -> Json.Null, "facts" -> Json.Null, "evidence" -> Json.Null),
          _replace(failed, "message", Json.Null),
          _replace(cancelled, "reason", Json.Null),
          Json.obj("outcome" -> Json.fromString("Succeeded"), "summary" -> Json.fromString("text"), "facts" -> Json.Null, "evidence" -> Json.Null),
          Json.obj("outcome" -> Json.fromString("Succeeded"), "summary" -> Json.fromString("text"), "facts" -> Json.arr(Json.Null), "evidence" -> Json.Null),
          _replace(succeeded, "evidence", Json.Null)
        )
        When("the competing root defects are decoded")
        val results = inputs.map(GoalOutcomeJson.decode)
        Then("shape, constructor text order and the entire facts collection precede evidence")
        results shouldBe Vector(Left(UnknownFields(Vector.empty, Vector("extra"))), Left(StringRequired(Vector("summary"))),
          Left(StringRequired(Vector("errorCode"))), Left(StringRequired(Vector("message"))), Left(StringRequired(Vector("reason"))),
          Left(ArrayRequired(Vector("facts"))), Left(ObjectRequired(Vector("facts", "0"))), Left(ArrayRequired(Vector("evidence"))))
      }

      Vector("facts", "evidence").foreach { name =>
        s"prioritizes reference shape, fields and earliest index in $name" in {
          Given(s"simultaneous missing, extra and wrong-type reference fields and competing malformed $name indices")
          val fields = _fields(_fixtures.head)
          val valid = _reference_json(_document)
          val items = Vector(
            Json.obj("extra" -> Json.Null),
            Json.obj("identity" -> Json.Null, "extra" -> Json.Null),
            Json.obj("identity" -> Json.Null, "revision" -> Json.Null, "z" -> Json.Null, "a" -> Json.Null),
            Json.obj("identity" -> Json.Null, "revision" -> Json.Null),
            Json.obj("identity" -> Json.fromString("id"), "revision" -> Json.Null)
          )
          val inputs = items.map(item => _replace(fields, name, Json.arr(valid, item, Json.Null)))
          When("each collection with an earlier defective reference and later nonobject is decoded")
          val results = inputs.map(GoalOutcomeJson.decode)
          Then("reference missing keys precede extras, extras precede types, identity precedes revision and index one precedes two")
          results shouldBe Vector(Left(MissingField(Vector(name, "1", "identity"))), Left(MissingField(Vector(name, "1", "revision"))),
            Left(UnknownFields(Vector(name, "1"), Vector("a", "z"))), Left(StringRequired(Vector(name, "1", "identity"))),
            Left(StringRequired(Vector(name, "1", "revision"))))
        }
      }
    }

    "preserve generated schema semantics" which {
      "roundtrips all variants with varied strings and ordered duplicate references" in {
        Given("generated lexical strings and empty or nonempty ordered reference vectors for all three variants")
        val property = Prop.forAll(_values) { outcomes =>
          Given("three generated complete typed values including their exact reference sequences")
          val inputs = outcomes
          When("each value is encoded and decoded")
          val results = inputs.map(outcome => GoalOutcomeJson.decode(GoalOutcomeJson.encode(outcome)))
          Then("complete typed equality and declared business success are preserved for every variant")
          results shouldBe inputs.map(Right(_))
          results.map(_.map(_.isBusinessSuccess)) shouldBe Vector(Right(true), Right(false), Right(false))
          true
        }
        When("at least 100 generated cases are interpreted")
        val result = Test.check(_parameters, property)
        Then("every generated roundtrip satisfies the complete value contract")
        result.passed shouldBe true
        result.succeeded should be >= 100
      }

      "decodes generated object-member permutations without changing array order" in {
        Given("varied generated values and generated member rotations and reversals")
        val property = Prop.forAll(_values, Gen.choose(1, 100), Gen.oneOf(true, false)) { (outcomes, shift, reverse) =>
          Given("generated encoded ASTs with independently permuted root and reference object members")
          val inputs = outcomes.map(outcome => _reorder(GoalOutcomeJson.encode(outcome), shift, reverse))
          When("the permuted ASTs are decoded")
          val results = inputs.map(GoalOutcomeJson.decode)
          Then("full values, duplicate references and array ordering remain exact")
          results shouldBe outcomes.map(Right(_))
          results.map(_.map(_.documentFactReferences)) shouldBe outcomes.map(outcome => Right(outcome.documentFactReferences))
          results.map(_.map(_.evidenceReferences)) shouldBe outcomes.map(outcome => Right(outcome.evidenceReferences))
          true
        }
        When("at least 100 generated member-permutation cases are interpreted")
        val result = Test.check(_parameters, property)
        Then("object order never changes structural admission or retained values")
        result.passed shouldBe true
        result.succeeded should be >= 100
      }

      "rejects generated disallowed root names with sorted exact names" in {
        Given("generated valid values and noncolliding additional key names with a guaranteed disallowed prefix")
        val names = Gen.nonEmptyListOf(_text).map(_.map("extra:" + _).distinct.toVector)
        val property = Prop.forAll(_values, names) { (outcomes, extras) =>
          Given("otherwise valid roots extended with actual generated additional names")
          val inputs = outcomes.map(outcome => Json.fromFields(_fields(outcome) ++ extras.reverse.map(_ -> Json.Null)))
          When("the extended roots are decoded")
          val results = inputs.map(GoalOutcomeJson.decode)
          Then("all actual names remain unchanged in the sorted root rejection")
          results shouldBe Vector.fill(3)(Left(UnknownFields(Vector.empty, extras.sorted)))
          true
        }
        When("at least 100 generated additional-key cases are interpreted")
        val result = Test.check(_parameters, property)
        Then("unknown fields never disappear or become successful admission")
        result.passed shouldBe true
        result.succeeded should be >= 100
      }

      "reports an inserted generated malformed reference at its original field path" in {
        Given("generated values, either collection, a generated insertion index and a malformed identity or revision")
        val property = Prop.forAll(_values, Gen.oneOf("facts", "evidence"), Gen.choose(0, 5), Gen.oneOf(true, false)) {
          (outcomes, name, index, missing) =>
            Given("one malformed reference among valid siblings with all earlier root and collection fields structurally valid")
            val valid = _reference_json(_document)
            val malformed = if (missing) Json.obj("revision" -> Json.fromString("rev")) else
              Json.obj("identity" -> Json.fromString("id"), "revision" -> Json.Null)
            val siblings = Vector.fill(index)(valid) ++ Vector(malformed, valid, valid)
            val inputs = outcomes.map(outcome => _replace(_fields(outcome), name, Json.fromValues(siblings)))
            val expected = if (missing) MissingField(Vector(name, index.toString, "identity")) else
              StringRequired(Vector(name, index.toString, "revision"))
            When("the roots containing the inserted malformed reference are decoded")
            val results = inputs.map(GoalOutcomeJson.decode)
            Then("the exact original collection, zero-based index and field are the sole rejection")
            results shouldBe Vector.fill(3)(Left(expected))
            true
        }
        When("at least 100 generated malformed-reference cases are interpreted")
        val result = Test.check(_parameters, property)
        Then("every generated insertion retains its observable indexed failure path")
        result.passed shouldBe true
        result.succeeded should be >= 100
      }
    }
  }
}
