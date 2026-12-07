# Phase 1 Workflow payload prework

Date: 2026-10-03
Slice: PHASE-1 / P1-S1 / P1-S1-D7 revision 2
Status: authored; first focused validation failed by suite initialization; correction and independent review pending

logical application payload を採用済みの実 CNCF PayloadCodec API と native wire codecs に
接続する先行部分開発である。規範は [contract §15](../spec/minimum-teai-integration-contract.md#15-native-workflow-logical-payload-codecs)、
責務は [design seam](../design/minimum-teai-integration-boundaries.md#native-logical-payload-seam)、
進捗は [Phase 1](../phase/phase-1.md) に置く。

## Authored symbols and structural boundary

| Owned symbol | Native contract | Logical identity |
| --- | --- | --- |
| [FileArrivedPayloadCodec](../../src/main/scala/org/simplemodeling/textus/enterpriseapplicationintegration/integration/FileArrivedPayloadCodec.scala) | `WorkflowResultJsonV1.PayloadCodec[FileArrived]` | `teai.file-arrived.v1` |
| [GoalOutcomePayloadCodec](../../src/main/scala/org/simplemodeling/textus/enterpriseapplicationintegration/integration/GoalOutcomePayloadCodec.scala) | `WorkflowResultJsonV1.PayloadCodec[GoalOutcome]` | `teai.goal-outcome.v1` |

両 object は `typeIdentity: String`、`encode(value): io.circe.Json`、
`decode(value): Either[String, A]` を公開する。FileArrived は documentId/documentRevision の
closed object、shape before content の first diagnostic と全文字列保持を担当する。
GoalOutcome は unchanged GoalOutcomeJson に直接委譲し、既存 rejection enum の toString だけを
native diagnostic に対応付ける。native wire decoder の structured stateConflict を利用する。
business validation は独立した ConfiguredEventScope/期待文書による既存 validator に残し、
payload から構成、authority、truthful evidence、store/claim/progression を作らない。

## Authored executable specifications

[FileArrivedPayloadCodecSpec](../../src/test/scala/org/simplemodeling/textus/enterpriseapplicationintegration/integration/FileArrivedPayloadCodecSpec.scala)
は independent exact AST、empty/whitespace、二つの member order、closed rejection matrix、
実 native Start fixture と selected-profile/identity/schema/payload rejection を記述する。
finite string の AST と native Start roundtrip property は100成功試行以上を要求する。

[GoalOutcomePayloadCodecSpec](../../src/test/scala/org/simplemodeling/textus/enterpriseapplicationintegration/integration/GoalOutcomePayloadCodecSpec.scala)
は三 variant の independent exact AST、ordered duplicate payload references、既存 enum diagnostic、
empty structural values、実 native Terminal/ContinuationResult fixtures と structured rejection を記述する。
property は各試行で三 variant の AST/Terminal/Result roundtrip を検証し、100成功試行以上を要求する。
Terminal は explicit MinimalPresentation、Result は full correlation、ContextSnapshot の optional
revisions、resultReference、unique outer completionFacts/ExecutionEvidence と worker/model を保持する。

positive native fixture は Binding と同じ `DocumentSummary` / `document-summary-v1`、
Start operation `SummaryWorkflowService.startSummary` を固定する。Terminal/Result の component は
serialization fixture 用の `org.simplemodeling.textus.EnterpriseApplicationIntegration` とし、native ComponentId の
名前空間要件を満たす。Binding/CML の短い component 名の runtime 解決を成立したとは主張しない。
physical `FileArrivedCommand` / `GoalOutcomeResult` は logical wire identities と区別する。
fixture の instance/run/continuation/reference は serialization 専用の test identities である。
手作成 native Terminal 値は completed InstanceRecord の projection や実 completion の証拠ではない。

## Prior evidence and remaining acceptance

D6 revision 3 の二回の実 Cozy 生成は八出力の byte equality を満たし、六 generated Scala sources
を採用した。実 CNCF `0.5.3-SNAPSHOT` package と Runtime export、canonical Compile/Test の
module/artifact key と file alignment を使用する。native entry を含む8suites/247tests と独立
classpath re-review `teai-phase1-D6-classpath-rereview-20261003@1` PASS は ledger revision 11 で受理済み。
この prior evidence は新しい D7 codec behavior の validation/review を代替しない。

D7 は authored のみであり、既存八 suite と新二 suite の focused validation、独立 protected
focused review は pending。build、CML、六 generated sources、既存 domain code/spec は変更しない。
physical GoalOutcomeResult.outcomeJson の実 Operation mapping、managed Job、typed start、
provider/receipt/store、delegation、別呼出し completion、同一 WorkflowInstance resume と実 evidence
は後続 runtime 受入に残る。byte-canonical serialization や duplicate textual-member policy は追加しない。
P1-04..12、AC-01..10、P1-S1 closure/Step commit と Phase acceptance は開いたままである。

## First validation failure and limited fixture correction

実 Compile/Test compile は成功した。初回の focused execution は9suites/289tests が成功し、
GoalOutcomePayloadCodecSpec は namespace-qualified ComponentId が必要なため suite 初期化で abort した。
修正は型付き fixture と独立 JSON fixture の ID を同じ名前空間付き値にそろえる。
実 runtime component の選択や Binding/CML の変更には広げない。全10suite の再検証と
独立 focused review が成功するまで D7 acceptance は主張しない。
