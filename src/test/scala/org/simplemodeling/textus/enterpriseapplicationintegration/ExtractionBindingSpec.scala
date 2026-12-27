package org.simplemodeling.textus.enterpriseapplicationintegration

import java.nio.file.{Files, Path}
import java.time.Instant
import org.scalacheck.{Gen, Prop, Test as PropertyTest}
import org.scalatest.{GivenWhenThen, OptionValues}
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

/**
  * @since   Nov. 27, 2026
  * @version Nov. 27, 2026
  */
final class ExtractionBindingSpec extends AnyWordSpec with Matchers with GivenWhenThen with OptionValues {
  private val _example = Path.of("config/eai-extraction.properties.example").toAbsolutePath
  private val _working_directory = Path.of(".").toAbsolutePath

  private def _with_properties[A](text: String)(run: Path => A): A = {
    val file = Files.createTempFile("eai-properties-", ".properties")
    try {
      Files.writeString(file, text)
      run(file)
    } finally Files.deleteIfExists(file)
  }

  "The Gmail-to-Lake binding" should {
    "load typed values from a private properties file and reject an in-tree file" in {
      Given("the synthetic values placed outside the checkout")
      _with_properties(Files.readString(_example)) { file =>
        When("the operator loads the binding")
        val binding = ExtractionConfiguration.load(file, _working_directory).toOption.value
        Then("the source, time boundary, batch bound and destination are distinct typed values")
        binding.source.accountRef shouldBe "synthetic-account"
        binding.conditions.startInclusive shouldBe Instant.parse("2025-12-31T15:00:00Z")
        binding.limits.messagesPerBatch shouldBe 5
        binding.retryCutoffExclusive shouldBe Instant.parse("2026-12-08T15:00:00Z")
        binding.destination.scopeRef shouldBe "synthetic-lake"
      }
      ExtractionConfiguration.load(_example, _working_directory) shouldBe
        Left(ExtractionConfiguration.Error.InvalidProperties)
    }

    "reject incomplete, ambiguous or overbroad inputs" in {
      Given("variants of valid synthetic properties")
      val text = Files.readString(_example)
      val invalid = Vector(
        text + "\nsource.kind=gmail\n",
        text.replace("gmail.participantDomains=team.example", "gmail.participantDomains="),
        text.replace("destination.kind=tkl-material", "destination.kind=other"),
        text.replace("limits.messagesPerBatch=5", "limits.messagesPerBatch=11"),
        text.replace("limits.retryCutoffExclusive=2026-12-09T00:00:00+09:00\n", ""),
        text.replace("limits.retryCutoffExclusive=2026-12-09", "limits.retryCutoffExclusive=2026-12-04"),
        text.replace("gmail.period.endExclusive=2027-01-01", "gmail.period.endExclusive=2028-01-01")
      )
      When("each invalid input is loaded")
      val results = invalid.map(value => _with_properties(value)(ExtractionConfiguration.load(_, _working_directory)))
      Then("every invalid binding yields the same private diagnostic")
      results should contain only Left(ExtractionConfiguration.Error.InvalidProperties)
    }
  }

  "Gmail metadata selection" should {
    "use the exact half-open interval and cutoff for every generated timestamp" in {
      Given("a retained cutoff and a Cc participant on an eligible domain")
      _with_properties(Files.readString(_example)) { file =>
        val conditions = ExtractionConfiguration.load(file, _working_directory).toOption.value.conditions
        val start = conditions.startInclusive.getEpochSecond
        val cutoff = conditions.cutoffExclusive.getEpochSecond
        val samples = Gen.frequency(
          2 -> Gen.oneOf(start - 1, start, cutoff - 1, cutoff, conditions.endExclusive.getEpochSecond),
          3 -> Gen.choose(start - 86400, cutoff + 86400)
        )
        When("each generated timestamp is tested as its own message")
        val property = Prop.forAll(samples) { second =>
          val message = GmailSourceAdapter.Metadata("message", "thread", Instant.ofEpochSecond(second),
            Vector.empty, Vector.empty, Vector("Person@TEAM.EXAMPLE"))
          val selected = GmailSourceAdapter.selectThread("thread", Vector(message), true, conditions).toOption.value
          selected.eligible.nonEmpty == (second >= start && second < cutoff)
        }
        Then("the matching decision follows the provider timestamp")
        PropertyTest.check(PropertyTest.Parameters.default, property).passed shouldBe true
      }
    }

    "keep only eligible siblings and mark incomplete coverage" in {
      Given("a thread with one matching recipient and two ineligible siblings")
      _with_properties(Files.readString(_example)) { file =>
        val conditions = ExtractionConfiguration.load(file, _working_directory).toOption.value.conditions
        val kept = GmailSourceAdapter.Metadata("kept", "thread", conditions.startInclusive,
          Vector.empty, Vector("person@team.example"), Vector.empty)
        val other = kept.copy(messageId = "other", to = Vector("person@sub.team.example"))
        val late = kept.copy(messageId = "late", internalDate = conditions.cutoffExclusive)
        When("metadata is selected without retrieving any original content")
        val result = GmailSourceAdapter.selectThread("thread", Vector(kept, other, late), true, conditions)
        Then("only the eligible message is retained and the thread remains partial")
        result shouldBe Right(GmailSourceAdapter.Selection(Vector(kept), true))
        GmailSourceAdapter.selectThread("thread", Vector(kept), false, conditions) shouldBe
          Right(GmailSourceAdapter.Selection(Vector(kept), true))
        GmailSourceAdapter.selectThread("thread", Vector(kept, kept), true, conditions) shouldBe
          Left(GmailSourceAdapter.Error.InvalidThreadMetadata)
      }
    }
  }
}
