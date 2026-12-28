# 最小 TEAI Integration Contract

Date: 2026-10-02
Contract identity: `teai.minimum-integration.v1`
Status: Phase 1 契約確定。実装・生成 ABI・store/provider・実行証明は未完了。
Owner: textus-enterprise-application-integration

本書は Phase 1 の規範的な振舞い契約である。[RULE.md](../../RULE.md) と
[文書 lifecycle](../../ai/directive/core/document-lifecycle.md) に従い、
[設計境界](../design/minimum-teai-integration-boundaries.md) と対応する。
進捗は [canonical checklist](../phase/phase-1-checklist.md)、検討履歴と固定した
CNCF の13参照は [旧仕様検討案](../notes/minimum-teai-integration-contract.md) に置く。
本書の logical Operation identity は TEAI が要求する契約であり、利用可能な生成 API
や production provider の存在を宣言するものではない。

## 1. 実証範囲と型語彙

構成済みの trusted な非 network harness、一つの runtime、逐次配送、一つの固定文書
fixture と Binding を対象とする。実 CNCF managed Job と typed Workflow を開始し、
委譲後の別呼出しで同一 WorkflowInstance を再開する。

`EnterpriseEvent` の schema は `teai.enterprise-event.v1` とする。

| Field | 型・意味 |
| --- | --- |
| `schemaVersion` | `String`。正確に `teai.enterprise-event.v1` |
| `sourceIdentity` | 構成済みの空でない source identity |
| `eventId` | source が発行する空でない stable identity |
| `eventType` | `FileArrived` |
| `occurredAt` | `java.time.Instant` |
| `payload` | `FileArrived(documentId, documentRevision)` |
| `provenance` | `VersionedReference(identity, revision)` |

配送は `DeliveryAttempt(attemptId, receivedAt)` として Event と分離する。
配送試行は event 等価性にも重複排除キーにも含めない。
キーは `(sourceIdentity, eventId)`。受理した typed Event の全 field を直接比較する。
内容ハッシュ、generic JSON 正規化、trace identity による代替は行わない。

| 固定 fixture 項目 | 値 |
| --- | --- |
| `sourceIdentity` | `fixture-document-source` |
| `documentId` | `fixture-document` |
| `documentRevision` | `document-v1` |
| endpoint | `fixture-document-read` |
| `bindingId` | `fixture-document-summary` |
| `bindingVersion` | `1` |

`VersionedReference(identity, revision)` は版付き参照の語彙である。
completion の文書 fact と evidence は `fixture-document` / `document-v1` の
正確な参照を必要とする。fixture 文書の内容と executable fixture の実体は後続実装で
対応付け、ここで取得済み・実行済みとは扱わない。

## 2. IntegrationBinding と宣言済み Operation

`IntegrationBinding` は次の field を持つ。

| Field | 契約上の値・役割 |
| --- | --- |
| `bindingId` | `fixture-document-summary` |
| `bindingVersion` | `1`。受領後も固定 |
| `sourceIdentity` | `fixture-document-source` |
| `eventType` | `FileArrived` |
| `inputTypeIdentity` | `teai.file-arrived.v1` |
| `componentIdentity` | `EnterpriseApplicationIntegration` |
| `startOperation` | `SummaryWorkflowService.startSummary` |
| `workflowIdentity` | `DocumentSummary` |
| `workflowRevision` | `document-summary-v1` |
| `inputMappingRevision` | 選択した入力 mapping の版 |
| `deterministicEndpoint` | `fixture-document-read` |
| `delegationEndpoint` | harness 構成で固定した委譲 endpoint |
| `resultTypeIdentity` | `teai.goal-outcome.v1` |
| `resultContractRevision` | 選択した result contract の版 |

schema/source/input と構成済み scope をまず検証する。新規 admission は一致する
Binding が正確に一つでなければ Job/Workflow 作成前に拒否する。ゼロ一致と複数一致を
理由付きで区別する。既存 receipt を新しい Binding 選択より先に参照し、同じ Event
の再送は Binding 更新後も元の version と association を維持する。

| Logical Operation identity | 責務 |
| --- | --- |
| `IntegrationService.receiveEvent` | Event admission と既存対応の再返却 |
| `IntegrationService.inspectEvent` | 送信前から分かる source/event key による読取 |
| `SummaryWorkflowService.startSummary` | managed Command に結び付ける明示的 typed Start |
| `SummaryWorkflowService.completeSummary` | 既存 CNCF result envelope による別呼出し completion |
| `DocumentEndpoint.retrieveFixtureDocument` | 宣言済み capability による固定文書読取 |

照会入力は事前に分かる構成済み `sourceIdentity` と `eventId` のみで成立する。
既知の continuation 参照は結果照会を絞れる。Job ID/Handle を必須にせず、読取は
決して dispatch しない。Cozy の実宣言/生成 ABI と CNCF managed-command、typed-start、
completion/store の binding は P1-04/P1-05 で証明してから実行成立を主張する。
手作成の generated metadata、fake Job/Workflow を証拠にしない。

## 3. EventReceipt、記録順序と観測

`EventReceipt` の field は `sourceIdentity`, `eventId`, `admittedEvent`,
`bindingId`, `bindingVersion`, `startInvocationReference`, `idempotencyKey`,
`jobIds`, `workflowHandle`, `knownContinuationReferences`, `confirmedGoalOutcome`,
`observation` とする。未確認の値を確定値として埋めない。
TEAI は既存 CNCF Entity/store policy を通す最小 metadata のみを所有する。
独自 Workflow DB、receipt engine、scheduler、recovery 実装を追加しない。

初回の新規 admission は次の順序を守る。

1. 入力と固定 trusted scope を検証する。
2. 受領キー、全 Event、固定 Binding、明示的 start invocation/idempotency 参照を記録する。
3. CNCF managed start Command を dispatch する。
4. 実 Job identity、typed WorkflowHandle、確認できた観測を同じ対応へ追記する。
5. 照会で association を取得できる状態にしてから開始成功応答を返す。

| Observation | 確認できた意味と再送の扱い |
| --- | --- |
| `Absent` | 照会可能な receipt がない。送信後なら未実行の証明にはならない |
| `PendingStart` | 受領記録はあるが起動結果待ち。再送で新規 dispatch しない |
| `KnownStarted` | 実 Job/Workflow association が確認できる。既知 identity と現在状況を示す |
| `Unconfirmed` | timeout や追記失敗等で開始/完了が確定できない。既知参照と不足する確認を示す |
| `Unavailable` | 照会不能。記録なしとは区別する |

初回新規 admission と送信後の回復照会は区別する。receipt 欠落は同じキー/別キーでの
自動再起動を許可しない。pending/unconfirmed receipt の再送も再 dispatch しない。
receipt と CNCF start が同一 transaction であると主張しない。既存 CNCF 照会で確認した
事実だけを加え、解決できなければ未確認を維持する。試験中は対応 key を保持する。
利用 dependency の実 `WorkflowInstancePersistence`/provider、issued WorkOrder 保存、
順序を守る suspension の証明が必要であり、interface や test probe だけでは足りない。

## 4. 四つの interaction

| Interaction | Direction | 実行契約 |
| --- | --- | --- |
| `EVENT` | Edge → TEAI | Event を検証し、一つの実 Job/typed Workflow を開始 |
| `INVOCATION` | TEAI → Edge | TEAI が固定文書 Operation を選び、ORCHESTRATION で宣言済み capability を呼ぶ |
| `DELEGATION` | TEAI → Edge | CNCF が suspension と issued `WORK_ORDER` を commit してから返す。Edge は固定 scope 内で達成手段を選ぶ |
| `CONTINUATION` | Edge → TEAI | 後の別呼出しで既存 CNCF result envelope を declared completion に返す。CNCF admission と fresh UoW/closing Action で元の Handle を再開 |

fixture は `WORK_ORDER → TERMINAL` のみを扱う。四 interaction は CNCF continuation
kind と別分類である。`DECISION`/`WAIT` を自動実行指示として解釈しない。
未対応 kind は明示して停止する。Presentation の文章から次操作を推測しない。
単一関数の同期 callback や別 Workflow の start は同一 instance 再開の証明にならない。

## 5. GoalOutcome と completion payload

`GoalOutcome` は閉じた application 型とする。

| Variant | 必須の意味 |
| --- | --- |
| `Succeeded` | summary、文書 fact、evidence references |
| `Failed` | `errorCode`, `message`、文書 fact、evidence references |
| `Cancelled` | `reason`、文書 fact、evidence references |

summary は `Succeeded` のみ必須。全 variant に正確な `document-v1` 文書参照を
completion facts と evidence として要求する。失敗/中止も truthful な fixture evidence を
供給し、成功へ変換しない。application payload codec は既存 `WorkflowProtocolV1`
`TypedValue`/`typeIdentity` と Start/Result codec の内側で閉じる。
generic CNCF envelope に独自 status field を追加しない。
CNCF closing Action が typed GoalOutcome を伴う terminal を選択する。
Workflow terminal/Job 成功は `Failed`/`Cancelled` の業務成功を意味しない。
cancelled fixture は返却 outcome であり、worker の強制停止 API を示さない。

## 6. Correlation、重複、failure

保持する chain は source/event → pinned Binding → admitted start invocation →
実 Job/WorkflowHandle → `runId`/`continuationId`/`expectedRevision`/`contextSnapshot` →
受理した facts/evidence/result → 同じ instance の terminal とする。
定義 revision と実行 revision、Event と delivery/invocation/continuation identity を分ける。
result は発行された値を引き継ぎ、identity を置換しない。CNCF が相関、revision、snapshot、
type、facts、evidence を検証し、一度だけ consume する。
private claim は serialize、返却、log、payload からの再構築のいずれも禁止する。

| ケース | 要求する振舞い |
| --- | --- |
| 等価 Event | 元の association を返す。開始済み/完了済みとも追加 start なし |
| 同一キーの変更 Event | conflict 拒否。元の入力/Binding/Workflow を上書きしない |
| 同じ決定的 invocation/WorkOrder | 既知の work/result を実証セッション内で再利用。新 goal/continuation を発行しない |
| 同じ result | 二つ目の Workflow/closing Action なし。duplicate 拒否だけで前回成功と判断しない |
| 異なる result・stale・wrong identity | 拒否し有効な提出余地、正当な suspension と既存結果を維持 |
| schema/source/Binding 不正・明確な start 拒否 | 構造化した理由を返す。受領と start 成功を分ける |
| timeout/応答喪失/追記失敗 | 既知事実と未確認を返す。業務 failure/cancellation の成立とはみなさない |
| type/facts/evidence 不足 | admission 拒否。業務完了扱いにせず正当な result を後で提出可能 |

cross-process exactly-once、同時 admission、外部副作用の retry 保証は持たない。

## 7. Trusted harness の authority

bootstrap 構成が source/endpoint/work scope を固定する。ingress、inspection、completion
は同じ制限された configured context を使う。payload source、Workflow selector、return URL
の自己申告は authority を成立させない。相関一致と claim 非公開は主体認可の代替ではない。
Phase 1 に network listener/live endpoint を設けない。構成と範囲外 misuse の拒否を証明する。
将来の外部公開には既存 CNCF identity/Operation 認可を結び、無権限の result/query の拒否後に
正当な completion が成立する追加証明を必要とする。harness の実績で network 認可を主張しない。

## 8. 受入と将来の Executable Specification 対応

下表は全て後続の Executable Specifications と実 dependency の観測で証明する。
対応先は P1 ledger の項目であり、契約確定の P1-S1-D1 では Scala spec は作成していない。
将来の spec は `AnyWordSpec`、各 `in` の setup/action/expectation に隣接する
Given/When/Then、`should` matcher、ScalaCheck を用いる。文書文字列や完了印を検査する
test を受入証拠にしない。

| ID | Given / When | Then（観測する性質） | 後続証拠 |
| --- | --- | --- | --- |
| AC-01 | 有効 Event/Binding / receive と事前 key 照会 | 実 managed Job と一つの typed Workflow に解決 | P1-04/05/06 |
| AC-02 | 受領済み / 等価再送と Binding 更新後再送 | identity/version と起動数を維持 | P1-07 |
| AC-03 | schema/source 不正、Binding ゼロ/複数、同一キー変更入力 / admission | 理由付き拒否、start/上書きなし | P1-07 |
| AC-04 | 開始 Workflow / deterministic invocation、delegation | 固定読取を経て suspension/issued WorkOrder commit 後だけ発行 | P1-08 |
| AC-05 | 確定 WorkOrder / 別呼出し completion | 同一 instance を再開し closing Action は一度 | P1-09 |
| AC-06 | 未完了/処理済 work / stale、wrong instance/revision/snapshot/type/facts/evidence、重複 | 不正 advance なし、private claim 非公開、拒否後の正当結果は成立 | P1-10 |
| AC-07 | Failed/Cancelled / completion | truthful evidence を保持し業務 non-success | P1-10 |
| AC-08 | 応答喪失/未確認 / 下記三例 | 三例全てを closure basis にする | P1-10 |
| AC-08a | start と association 記録後の初回応答を捨て driver に Job/Handle なし / source/event 照会と再送 | 元の実 Job/Workflow、実起動数不変 | P1-10 |
| AC-08b | closing 後の応答を捨てる / source/event・既知 continuation 照会と retry | 確認済み結果、Workflow/closing 数不変。duplicate 拒否のみでは不足 | P1-10 |
| AC-08c | 送信後 Absent/PendingStart/Unconfirmed/Unavailable を個別に用意 / 照会 | 観測を区別し自動 restart なし | P1-10 |
| AC-09 | start Job done、Workflow suspended / inspection | Job 成功を業務完了にせず現在の Workflow/work を示す | P1-06/10/11 |
| AC-10 | 固定 configured scope / scope misuse と別呼出し inspection/completion | payload 自己申告を拒否、構成上非 network、許可 scope のみ | P1-04/10 |

P1-11 は四 interaction の再現可能な一本の手順、P1-12 は全 AC と実行結果・依存版・
未検証保証の対応を要求する。P1-04..12 は未完了である。

## 9. Non-goals

実 OpenClaw/LLM/FTP/SFTP/Workspace、multiple workers/同時受領/crash recovery/
distributed exactly-once、独自 Workflow/claim/receipt/recovery engine、他 repository source
編集、新認証 service、push/publication/deployment、後続 Phase と split child は対象外。
dependency capability が不足すれば owning repository と不足 edge を示して停止し、
TEAI の代替 engine を実装しない。

## 10. Pure-domain API と Executable Specification 対応

P1-S1-D2 は非 null の typed Scala 入力を対象とする純粋な Event/Binding 境界を定義する。
application JSON AST の欠落 field、未知 EventType と構造 decode は第13節に定義する。
transport text/bytes parsing、runtime admission と authority は後続の責務である。
`EventType` は `FileArrived` のみの閉じた enum、Event と Binding は第1・2節の field を
その順序・型で保持する不変値とする。Event の `key` は `EventKey(sourceIdentity, eventId)`。
`EnterpriseEvent.SCHEMA_VERSION` は `teai.enterprise-event.v1` である。
Event 等価性は全 field の typed 等価性であり、同じ key だけでは等価とみなさない。

`ConfiguredEventScope(sourceIdentity, document: VersionedReference)` は payload とは独立に
後続 bootstrap から供給する構成値であり、authority の証明ではない。
opaque `ValidatedEvent` の成功構築境界は companion の
`validate(event: EnterpriseEvent, scope: ConfiguredEventScope): Either[EventRejection, ValidatedEvent]`
だけとする。検証は次の順序で最初の拒否を返す。

1. 構成 source、document identity、document revision の非空性。
   `InvalidConfiguration(fieldName)` の fieldName は順に `sourceIdentity`、
   `document.identity`、`document.revision`。
2. 正確な schema。一致しなければ `UnsupportedSchemaVersion(actual)`。
3. Event source の非空性 (`EmptySourceIdentity`) と構成 source との一致
   (`UnconfiguredSource(actual, expected)`)。
4. eventId の非空性 (`EmptyEventId`)。
5. payload 文書参照と構成文書参照の完全一致 (`DocumentOutsideScope(actual, expected)`)。
6. provenance identity、revision の非空性。`InvalidProvenanceReference(fieldName)` の
   fieldName は `identity` または `revision`。

非空性は `String.nonEmpty` とし、trim・正規化・追加の長さ/形式 policy は適用しない。
成功時は Event を変更せず保持し、companion extensions の `event`、`key`、
`inputTypeIdentity` (`teai.file-arrived.v1`) から参照できる。

`BindingSelection.select(event: ValidatedEvent, bindings: Vector[IntegrationBinding])`
は `Either[BindingRejection, IntegrationBinding]` を返す。sourceIdentity、eventType、
inputTypeIdentity の正確な一致で全候補を調べ、ゼロは `NoMatch(key)`、一つは全 field を
変更せず返し、複数は同一候補の重複も含め `Ambiguous(key, matchCount)` とする。
候補順序で勝者を決めない。この関数は将来の既存 receipt 読取後の新規 admission にのみ
用いる。receipt、再送、start、recovery、副作用は本 API の対象外である。

| Executable Specification | 記述する性質 |
| --- | --- |
| [EnterpriseEventSpec](../../src/test/scala/org/simplemodeling/textus/enterpriseapplicationintegration/domain/EnterpriseEventSpec.scala) | 全 field 等価性と key の区別、配送試行からの独立、生成した identity の正確な分離 |
| [EventValidationSpec](../../src/test/scala/org/simplemodeling/textus/enterpriseapplicationintegration/domain/EventValidationSpec.scala) | 構成 scope、順序付き全拒否語彙、受理値の不変性 |
| [BindingSelectionSpec](../../src/test/scala/org/simplemodeling/textus/enterpriseapplicationintegration/domain/BindingSelectionSpec.scala) | ゼロ/一つ/複数一致、metadata 保持、候補順序からの独立 |

これらは AC-03 の typed 入力検証・matching に対する部分対応である。
実 Job/start 不発生、receipt 非上書き、認可、生成 ABI、provider や AC-01..10 全体の
成立を証明するものではない。後続の実 dependency による受入要件は維持する。

## 11. Pure GoalOutcome API と検証順序

P1-S1-D3 は非 null の typed Scala 入力に対する application 値と参照検証を定義する。
閉じた Scala 3 enum `GoalOutcome` の constructor は次の順序・型とする。

| Variant | Constructor fields |
| --- | --- |
| `Succeeded` | `summary: String, facts: Vector[VersionedReference], evidence: Vector[VersionedReference]` |
| `Failed` | `errorCode: String, message: String, facts: Vector[VersionedReference], evidence: Vector[VersionedReference]` |
| `Cancelled` | `reason: String, facts: Vector[VersionedReference], evidence: Vector[VersionedReference]` |

`documentFactReferences` と `evidenceReferences` は対応する Vector をそのまま返す。
全 field、参照 identity/revision、Vector の順序・重複を保持し、全 field が typed 等価性に
参加する。`isBusinessSuccess` は `Succeeded` だけ true で、実行成功ではなく申告された
業務結果を表す。`GoalOutcome.TYPE_IDENTITY` は正確に `teai.goal-outcome.v1` とする。

opaque `ValidatedGoalOutcome` の唯一の成功構築境界は companion の
`validate(outcome: GoalOutcome, document: VersionedReference): Either[GoalOutcomeRejection, ValidatedGoalOutcome]`
である。document は提出された facts/evidence から選ばず、独立した bootstrap/Event scope
構成から後続で供給する期待文書参照である。検証は次の順序で最初の拒否を返す。

1. 構成 document の identity、revision の非空性。
   `InvalidConfiguration("document.identity")` / `InvalidConfiguration("document.revision")`。
2. variant 必須文字列。Succeeded summary は `EmptySummary`、Failed errorCode、message は
   順に `EmptyErrorCode`、`EmptyFailureMessage`、Cancelled reason は `EmptyCancellationReason`。
3. facts の元の index 順で identity、revision の非空性。
   `InvalidFactReference(index, fieldName)`。index は zero-based、fieldName は `identity` / `revision`。
4. facts に期待 document が完全一致で含まれること。欠落は `MissingDocumentFact(document)`。
5. evidence に第3項と同じ検査を行い、`InvalidEvidenceReference(index, fieldName)`。
6. evidence に期待 document が完全一致で含まれること。欠落は `MissingDocumentEvidence(document)`。

非空性は `String.nonEmpty` であり whitespace を受理し、trim・正規化・形式/長さ制限を
加えない。空 Vector は文書欠落となる。追加の well-formed 参照、重複、順序を許容する。
成功時は outcome を変更せず、companion extensions の `outcome`、`typeIdentity`、
`isBusinessSuccess` で参照できる。純粋な拒否は consume、terminal 遷移、副作用を行わない。

| Executable Specification | 記述する性質 |
| --- | --- |
| [GoalOutcomeSpec](../../src/test/scala/org/simplemodeling/textus/enterpriseapplicationintegration/domain/GoalOutcomeSpec.scala) | 全 variant の field/projection/等価性と申告された業務 non-success |
| [GoalOutcomeValidationSpec](../../src/test/scala/org/simplemodeling/textus/enterpriseapplicationintegration/domain/GoalOutcomeValidationSpec.scala) | 順序付き拒否、独立した期待文書、正確な参照と受理値の保持 |

これは AC-06/07 の application 参照検証と業務結果に対する部分対応に限定する。
参照の存在は facts/evidence の truthfulness、authority、CNCF admission の証明ではない。
実 result envelope/codec、相関、truthful fixture evidence、runtime acceptance と同一 instance
再開の要求は第1..10節のまま残る。application JSON AST decode と未知 variant の拒否は
第12節に定義する。実 envelope、text/bytes parsing、生成 ABI と runtime integration は後続の責務である。

## 12. Application GoalOutcome JSON AST codec

P1-S1-D4 の `GoalOutcomeJson` は実 `io.circe.Json` AST を用いる純粋な application codec
である。`typeIdentity: String` は `GoalOutcome.TYPE_IDENTITY`、
`encode(outcome: GoalOutcome): io.circe.Json`、
`decode(json: io.circe.Json): Either[GoalOutcomeJsonRejection, GoalOutcome]` を公開する。
非 null の typed 入力を対象とし、text/bytes parser や CNCF `PayloadCodec` の実装ではない。

| outcome tag | 必須 root fields（encode insertion order） |
| --- | --- |
| `Succeeded` | `outcome: String`, `summary: String`, `facts: Array[reference]`, `evidence: Array[reference]` |
| `Failed` | `outcome: String`, `errorCode: String`, `message: String`, `facts: Array[reference]`, `evidence: Array[reference]` |
| `Cancelled` | `outcome: String`, `reason: String`, `facts: Array[reference]`, `evidence: Array[reference]` |

reference は `identity: String`, `revision: String` の順で encode する閉じた object とする。
全 field は必須であり、tag は上表の case-sensitive な値だけを受理する。追加 key、alias、
default、coercion は許可しない。object member order は decode に影響しない。
全文字列（空、whitespace、Unicode、escaping を含む）、Vector の順序・重複は完全に保持する。
encode の順序は AST member insertion order であり、byte-level serialization や重複した
textual member の扱いを保証しない。`Json.Null` は存在する不正な型であり欠落ではない。

閉じた enum `GoalOutcomeJsonRejection` は次の六 case のみを持つ。

| Rejection | 意味 |
| --- | --- |
| `ObjectRequired(path: Vector[String])` | object が必要 |
| `MissingField(path: Vector[String])` | 必須 field の欠落 |
| `UnknownFields(path: Vector[String], fieldNames: Vector[String])` | containing object の追加 key。名前は実際の key を lexicographic 順で返す |
| `StringRequired(path: Vector[String])` | string が必要 |
| `ArrayRequired(path: Vector[String])` | array が必要 |
| `UnknownOutcome(actual: String)` | 未知 tag の文字列を変更せず保持 |

decode は次の順序で最初の拒否だけを返す。

1. root object、次に `outcome` の存在、string 型、既知 tag の順。
2. 既知 variant の必須 field の存在を上表の順で確認する（outcome を除く）。
   全必須 field が存在した後でのみ root の追加 key を拒否する。
3. variant の文字列を constructor 順に確認する。Failed は errorCode が message より先。
4. facts の array 型、元の zero-based index 順の reference を確認する。
   各 reference は object、identity の存在、revision の存在、追加 key、identity の
   string 型、revision の string 型の順。最初の不正 reference が優先する。
5. 全 facts が成功した後で evidence を同じ順序で確認する。
6. 変更していない文字列と参照から正確な GoalOutcome variant を構築する。

root path は `Vector.empty`、field は `Vector("summary")`、array item は
`Vector("facts", "0")`、reference field は `Vector("evidence", "2", "revision")`。
MissingField は欠落 field 名まで含み、UnknownFields は containing object の path を持つ。
discriminator は他の shape/content より先、必須 field 欠落は追加 key/content より先、
追加 key は content より先とする。

decode は構造変換のみであり、空文字列や空 Vector も保持する。後続の
`ValidatedGoalOutcome.validate` は独立して供給した期待文書構成を用いて第11節の
domain 検証を適用する。提出参照から期待文書を選ばない。正しい形の wrong revision は
decode に成功しても独立した期待文書との検証で拒否する。

[GoalOutcomeJsonSpec](../../src/test/scala/org/simplemodeling/textus/enterpriseapplicationintegration/domain/GoalOutcomeJsonSpec.scala)
は exact AST fixture、全 field roundtrip、閉じた拒否と順序・path、member permutation、
追加 key と不正 reference の生成性質を記述する。本節は AC-06/07 の部分対応のみであり、
参照は truthfulness/authority を証明しない。envelope、claim、correlation、CNCF admission、
consume と同一 instance resume は実 artifact/runtime の後続責務のまま維持する。

## 13. Application EnterpriseEvent JSON AST codec

P1-S1-D5 の `EnterpriseEventJson` は非 null の typed 入力と実 `io.circe.Json` AST を扱う。
公開 API は `typeIdentity: String = EnterpriseEvent.SCHEMA_VERSION`、
`encode(event: EnterpriseEvent): io.circe.Json`、
`decode(json: io.circe.Json): Either[EnterpriseEventJsonRejection, EnterpriseEvent]` とする。

| Object | 必須 fields（canonical encode insertion order） |
| --- | --- |
| root | `schemaVersion: String`, `sourceIdentity: String`, `eventId: String`, `eventType: String`, `occurredAt: String`, `payload: Object`, `provenance: Object` |
| payload | `documentId: String`, `documentRevision: String` |
| provenance | `identity: String`, `revision: String` |

全 object は case-sensitive な上表の field だけを持つ閉じた schema とする。
eventType は正確に `FileArrived` だけを受理する。全 field は必須で、alias、default、
coercion、追加 key、delivery/claim/envelope field は認めない。`Json.Null` は存在する
不正な型であり欠落ではない。object member の全 permutation は同じ Event に decode する。
encode 順序は AST insertion order であり、JSON bytes/string formatting や重複 textual
member の保証ではない。IntegrationBinding、ConfiguredEventScope、DeliveryAttempt は扱わない。

非 temporal string は空、whitespace、Unicode、escaping を含め完全に保持する。
occurredAt は encode で `Instant.toString`、decode で標準 `java.time.Instant.parse` を用い、
typed temporal value と nanosecond precision を保持する。入力 timestamp lexeme は保持せず、
例えば `2026-10-02T00:00:00.000Z` は同じ Instant として受理し、canonical encode は
`2026-10-02T00:00:00Z` を返す。trim、修正、precision truncation、timezone/format policy、
clock/default time は加えない。既存 Event 全 field 等価性と EventKey は変更しない。

閉じた enum `EnterpriseEventJsonRejection` は次の六 case のみを持つ。

| Rejection | 意味 |
| --- | --- |
| `ObjectRequired(path: Vector[String])` | object が必要 |
| `MissingField(path: Vector[String])` | 必須 field の欠落 |
| `UnknownFields(path: Vector[String], fieldNames: Vector[String])` | containing object の実際の追加 key を lexicographic 順で返す |
| `StringRequired(path: Vector[String])` | string が必要 |
| `UnknownEventType(actual: String)` | 未知 tag を正確に保持 |
| `InvalidOccurredAt(path: Vector[String], actual: String)` | Instant.parse が拒否した提出文字列を正確に保持 |

decode は次の順序で最初の拒否だけを返す。

1. root object。全七必須 root key の存在を上表の順で確認してから root extras を拒否する。
2. schemaVersion、sourceIdentity、eventId の string 型、eventType の string 型と既知 tag。
3. occurredAt の string 型、次に Instant.parse。codec 境界で期待される
   `java.time.format.DateTimeParseException` だけを InvalidOccurredAt に変換する。
   exception message/cause/Throwable は domain 値に含めず、無関係な defect は捕捉しない。
4. payload object、documentId の存在、documentRevision の存在、extras、documentId の
   string 型、documentRevision の string 型。
5. provenance object、identity の存在、revision の存在、extras、identity の string 型、
   revision の string 型。payload の全拒否が provenance より先に適用される。
6. 変更していない field と `EventType.FileArrived` から EnterpriseEvent を構築する。

root path は `Vector.empty`、field path は `Vector("occurredAt")`、nested field は
`Vector("payload", "documentId")` 等とする。MissingField は欠落 field 名まで、
UnknownFields は containing object までの path を持つ。必須 key 欠落は extras/content より先、
extras は content より先、nested 第一 field は第二 field より先に評価する。

decode は未知/空 schemaVersion、空/whitespace source/event、空 document/provenance も
構造上受理する。後続の `ValidatedEvent.validate` は payload から作らない独立した
`ConfiguredEventScope` を用い、第10節の schema/source/document/provenance 検証を適用する。
構造変換は Binding selection、receipt、start、admission、inspection、副作用を行わない。

[EnterpriseEventJsonSpec](../../src/test/scala/org/simplemodeling/textus/enterpriseapplicationintegration/domain/EnterpriseEventJsonSpec.scala)
は独立 exact AST fixture、全 field/Instant/key 保持、closed rejection と順序/path、
member permutation、invalid timestamp と nested wrong type の生成性質を記述する。
本節は AC-03 の application 入力部分対応のみで、実 Job/start、receipt 非上書き、認可、
generated ABI/provider/runtime と Phase/Step closure の受入を証明しない。

## 14. Generated DocumentSummary entry admission

P1-S1-D6 は [document-summary.cml](../../src/main/cozy/document-summary.cml) の宣言だけを
実 Cozy producer と実 CNCF consumer に結び付ける。Workflow は `DocumentSummary` /
`document-summary-v1`、唯一の entry State は `Pending`、唯一の Provided Operation は
`SummaryWorkflowService.startSummary` とする。Binding の logical wire identities は第2節の
`teai.file-arrived.v1` / `teai.goal-outcome.v1` のまま保持し、CML の宣言済み physical type names
とは区別する。input は正確に `FileArrivedCommand`、result は正確に `GoalOutcomeResult` とする。

| Logical wire identity | Declared physical type | Lossless mapping |
| --- | --- | --- |
| `teai.file-arrived.v1` | `FileArrivedCommand`、`input-kind :: COMMAND` | required `documentId: string/1` と `documentRevision: string/1` に既存 FileArrived の同名 field を直接対応付ける |
| `teai.goal-outcome.v1` | `GoalOutcomeResult extends OperationResult` | required `outcomeJson: string/1` に既存 GoalOutcome JSON payload 全体を保持する |

result の全 variant、field、facts、evidence を落とさない。これは producer の型宣言と mapping
契約であり、実 managed Operation mapping、TypedValue codec、serialization/deserialization と
返却 payload の等価性は後続の実 runtime 受入で証明する。既存 application AST codec 契約を
変更せず、JSON bytes の形式、parser、payload/facts/evidence admission の成立を追加しない。
両 VALUE 宣言は SERVICE の後に追加し、root 9、definition 11、State 27、Provided Operation 42
の source positions を保持する。
Action、Required SPI、transition、terminal は宣言せず、runnable Workflow を主張しない。

公開 `DocumentSummaryEntryBinding.bindC(workflowAbi, providedApiAbi)` は実 Cozy の
`StateMachineWorkflowAbi.WorkflowDescriptor` と `StateMachineProvidedApiAbi.WorkflowDescriptor`
を受け取り、実 CNCF `Consequence[WorkflowInstancePersistence.DefinitionBinding]` を返す。
`bindGeneratedC` は実生成された `DocumentSummaryStateMachineWorkflow1.workflow` と
`DocumentSummaryStateMachineProvidedApi1.workflow` を渡す。descriptor、Vector、source object
は非 null の typed 入力を要求する。optional line/type の `None` や空/不一致文字列は検証対象、
null は対象外の programming defect である。`bindC` は互換性を検証し、任意の descriptor の
authenticity を認証せず、source file を読まない。

両 descriptor の固定 identity/revision、正確に一つの Pending State と一つの固定 Operation、
正確な `Some("FileArrivedCommand")` / `Some("GoalOutcomeResult")` を要求する。
logical wire ID を physical type の代替として渡した場合も拒否する。
別名・別版・別型が両側で一致しても拒否する。
Provided generator は `GeneratedEntryWorkflowAbi.providedGeneratorIdentity` と一致させる。
root/definition、State、Operation の source line は全て `Some` から抽出する。
両 descriptor の root/definition の行番号は正で、それぞれ一致することを EAI で検証する。
欠落・固定契約不一致は `Consequence.stateConflict("generated DocumentSummary entry ABI does not match the TEAI contract")`
で返し、default、alias、prefix inference、複数候補からの選択を行わない。

native `GeneratedEntryWorkflowAbi.Definition` への mapping は次の通り lossless とする。

| Native field | Actual producer input |
| --- | --- |
| `workflowSchema`, `providedApiSchema`, `providedGenerator` | respective `schemaVersion` and Provided `generator` |
| Workflow/provided identity and revision | respective descriptor `identity` / `version` |
| `sourceResource` | authored identity `src/main/cozy/document-summary.cml` |
| root/definition and provided root/definition lines | respective source lines、正の提出値を保持 |
| `states` | actual State `name` / source line |
| `actionCount`, `requiredOperationCount`, `providedOperationCount` | actual Vector sizes、宣言を破棄しない |
| `startOperation` | actual `service`, `name`, extracted physical input/result type names and source line、wire ID へ置換しない |

native stage/terminal options は既存 default の None/empty のままとする。
実 `WorkflowInstancePersistence.bindEntryDefinitionC` を呼び、その Consequence を変更せず返す。
native validation が schema、Workflow/State/Operation の正の行番号、ゼロ Action/Required SPI
を検証し、不正値の structured stateConflict を保持する。成功 binding の既存 `validateC` が
identity/revision/source/provenance を保持した同じ binding を検証できることを要求する。

D6 では実 Cozy の六つの descriptor/bootstrap Scala sources と、当時の実 CNCF
`0.5.3-SNAPSHOT` package / Runtime export を用いて entry admission を検証した。
この package/export の直接取込は歴史的な D6 実証経路であり、D8 以降の build 依存方式は
§16 の通常 artifact 解決に置き換える。二回の実 Cozy CLI 生成と source/output 対応は保持する。
ファイル名・cache の存在や生成 metadata だけでは source authenticity の証拠にならない。
[DocumentSummaryEntryBindingSpec](../../src/test/scala/org/simplemodeling/textus/enterpriseapplicationintegration/integration/DocumentSummaryEntryBindingSpec.scala)
は physical type names を含む native admission/validation、反復の public projection 等価性、
logical wire ID の誤用を含む全拒否と拒否後の正当 admission、
identity/source の生成性質を記述する。InstanceRecord/provider/start/resume を行わず、
runtime idempotency、P1-04..12、AC-01..10、Phase/Step acceptance は引き続き未完了である。

## 15. Native Workflow logical payload codecs

P1-S1-D7 は採用済みの実 CNCF `0.5.3-SNAPSHOT` package にある
`WorkflowResultJsonV1.PayloadCodec[A]` を TEAI の二つの object で実装する。
公開 API は `typeIdentity: String`、`encode(value: A): io.circe.Json`、
`decode(value: io.circe.Json): Either[String, A]` とする。非 null の structurally typed value
と JSON AST を前提とし、text/bytes parser、alias、default、coercion は追加しない。

| TEAI object | A | Logical identity |
| --- | --- | --- |
| `FileArrivedPayloadCodec` | `FileArrived` | `teai.file-arrived.v1` |
| `GoalOutcomePayloadCodec` | `GoalOutcome` | `GoalOutcome.TYPE_IDENTITY`、正確に `teai.goal-outcome.v1` |

`FileArrivedPayloadCodec` は `documentId: String`、`documentRevision: String` の二つだけを
持つ閉じた object をこの insertion order で encode する。decode の member order は任意であり、
空、whitespace、Unicode、escaping を含む全 string を変更せず保持する。
EnterpriseEvent、delivery、physical Command や claim の wrapper は追加 field として拒否する。
`Json.Null` は存在する不正な型であり欠落ではない。decode は次の順序で最初の Left だけを返す。

| Order | Check | Exact diagnostic |
| --- | --- | --- |
| 1 | root object | `FileArrived payload must be an object` |
| 2 | documentId presence | `FileArrived payload requires documentId` |
| 3 | documentRevision presence | `FileArrived payload requires documentRevision` |
| 4 | no unknown fields | `FileArrived payload contains unknown fields` |
| 5 | documentId string | `FileArrived payload documentId must be a string` |
| 6 | documentRevision string | `FileArrived payload documentRevision must be a string` |

`GoalOutcomePayloadCodec.encode` は既存 `GoalOutcomeJson.encode` に直接委譲する。
decode も既存 `GoalOutcomeJson.decode` に直接委譲し、Left の
`GoalOutcomeJsonRejection.toString` だけを native trait の String diagnostic に対応付ける。
第12節の closed shape、variant、拒否順序、actual tag/path と全 field/facts/evidence の
順序・重複を維持し、新しい拒否 taxonomy、throw/recovery や string-only Consequence を設けない。
native wire decoder がこの Left を既存の structured `stateConflict` に変換する。

構造 conversion と第10/11節の `ValidatedEvent` / `ValidatedGoalOutcome` による domain
validation は別の境界である。codec は構成済み source、期待文書、authority、evidence の
truthfulness を payload から推論せず、business admission を行わない。
Succeeded の申告された業務成功と Failed/Cancelled の業務 non-success も変更しない。

実 `WorkflowStartJsonV1` の `encodeC` / `decodeBoundC` は FileArrived を、実
`WorkflowTerminalJsonV1` の `encodeC` / `decodeC` は GoalOutcome を論理 payload として扱う。
継続結果は `GoalOutcomePayloadCodec.encodeContinuationResultC` / `decodeContinuationResultC` を使う。
これらは `WorkflowResultJsonV1` に変換を委譲し、論理型 `teai.goal-outcome.v1` との不一致を
エンコード前とデコード後に structured stateConflict として拒否する。正の Start fixture は
`SummaryWorkflowService.startSummary`、`DocumentSummary` / `document-summary-v1` と explicit
invocation/idempotency を固定する。Terminal/Result fixture は component
`org.simplemodeling.textus.EnterpriseApplicationIntegration` と同じ workflow pins、explicit instance と protocol を保持する。
この名前空間付き ID は native ComponentId の形式要件を満たす serialization fixture 用であり、
第3節の Binding/CML component `EnterpriseApplicationIntegration` の runtime 解決・接続は主張しない。
Result の run/continuation/expected revision、同じ workflow revision の ContextSnapshot と optional
model/workspace/evidence revisions、resultReference、completionFacts、ExecutionEvidence を全て保持する。
native outer reference arrays は unique、inner GoalOutcome reference arrays は ordered duplicate を許す。
physical `FileArrivedCommand` / `GoalOutcomeResult`、未知 logical identity、不正 schema/payload は
native structured stateConflict として拒否し、拒否後の正当な serialization は成立する。

| Executable Specification | Behavior surface |
| --- | --- |
| [FileArrivedPayloadCodecSpec](../../src/test/scala/org/simplemodeling/textus/enterpriseapplicationintegration/integration/FileArrivedPayloadCodecSpec.scala) | independent AST、全構造拒否と優先順位、二つの root order、actual native Start fixture/selected-profile rejection、100成功試行以上の AST/native Start property |
| [GoalOutcomePayloadCodecSpec](../../src/test/scala/org/simplemodeling/textus/enterpriseapplicationintegration/integration/GoalOutcomePayloadCodecSpec.scala) | 三 variant の independent AST、既存拒否 diagnostic、complete native Terminal/Result fixtures と拒否、各試行で三 variant を検証する100成功試行以上の AST/native wire property |

本節の fixture は serialization 用の native 値である。Terminal を手作成しても completed
InstanceRecord からの projection、実 completion や同一 instance resume の証拠にはならない。
physical `GoalOutcomeResult.outcomeJson` との実 Operation mapping、managed Job/start、provider、
store/receipt、claim/progression と truthful evidence の受入は未完了の runtime 要求として残す。
AST insertion order を byte-canonical serialization や duplicate textual-member policy へ広げない。
新 D7 specs の実 validation と独立 review は authored 時点では pending とする。

## 16. Declared CNCF artifact dependency

CNCF の履歴上の D8 依存は `org.goldenport:goldenport-cncf_3:0.5.3-SNAPSHOT` である。
MailExtraction 統合候補は `org.goldenport:goldenport-cncf_3:0.5.6-SNAPSHOT` を宣言し、
Workflow/Continuation API と managed Gmail の `GoogleGmailRead` API を同じ実 artifact に要求する。
SBT の通常 resolver と推移的依存解決を使用する。producer checkout の場所、target jar、
classes、Runtime classpath export は consumer build の入力にしない。
SimpleModeling.org の HTTPS Maven repository と SBT 標準の local publication 解決を使用する。
必要な SNAPSHOT は producer の通常 `publishLocal` により供給する。古い release、
独自 stand-in、手動の cache/POM 作成で required native API を代替しない。

依存の証拠は選択 coordinate、実際に解決した artifact/dependency metadata、producer の
build/source 記録、TEAI の実 Compile/Test classpath、実 generated ABI を区別する。
producer の後の作業ツリー変更だけでは、既に解決した artifact の来歴を上書きしない。
同じ SNAPSHOT coordinate への再公開で選択 artifact が変わった場合は consumer 検証を更新する。
統合候補では、同じ `src/main/cozy/document-summary.cml` から Cozy が
DocumentSummary の Workflow/Provided API ABI と MailExtraction component を生成する。
SBT 解決結果に必要な native API があることと、既存10suites/320tests を含む全 executable specs の
実行成功を確認する。
この確認は real managed Job/start/delegation/completion と同一 instance resume の証明を代替しない。
