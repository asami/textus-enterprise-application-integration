# 最小 TEAI Integration の設計境界

Date: 2026-10-02
Status: Phase 1 の責務・順序決定。dependency binding と実行証明は未完了。
Contract: [teai.minimum-integration.v1](../spec/minimum-teai-integration-contract.md)
Progress: [canonical checklist](../phase/phase-1-checklist.md)

[RULE.md](../../RULE.md) と [文書 lifecycle](../../ai/directive/core/document-lifecycle.md)
に従う安定した設計決定である。検討過程は [notes](../notes/minimum-teai-integration-contract.md)
に残し、本書を探索 diary にしない。

## 責務と所有者

| 所有者 | 所有する責務 |
| --- | --- |
| TEAI | EnterpriseEvent、IntegrationBinding、typed mapping/payload codec、interaction adapter、最小 receipt metadata、source/event 照会、相関と integration audit |
| CNCF | managed Command/Job、typed WorkflowInstance/Handle、Continuation、admission/private claim/revision、suspension、issued WorkOrder persistence、fresh UoW と closing Action、実行状態と再開 |
| Cozy | component/CML 宣言からの生成と実 ABI |
| Edge harness | 構成済み scope 内の物理実行 loop、固定文書 fixture、既知 work/result の実証セッション内再利用 |

TEAI は logical authority と Binding を持ち、Edge は委譲 scope 内の達成手段を選ぶ。
独自 Workflow DB、receipt 状態機械、claim 操作、scheduler、recovery framework に
置き換えない。receipt は既存 CNCF Entity/store policy 上の最小 metadata に限定する。
一つの Job が外部待機期間全体を保持する保証を追加しない。開始 Job と Workflow の
業務結果を分け、terminal の typed GoalOutcome で業務結果を示す。

## Interaction と順序

`EVENT` は admission、`INVOCATION` は TEAI が選択済みの deterministic Operation を
ORCHESTRATION で実行、`DELEGATION` は scope 内の goal 達成を委譲、`CONTINUATION` は
返却結果で同一 instance を再開する。これらを CNCF continuation kind と一対一対応させない。
最小実証は `WORK_ORDER → TERMINAL` とし、`DECISION`/`WAIT` 等の未対応 kind は停止する。

入力/scope 検証 → 全 Event・pinned Binding・start invocation/idempotency 参照を記録 →
managed CNCF start dispatch → 実 Job/Handle と観測を追記 → source/event 照会可能になって
から start 成功応答、という順序を固定する。既存 receipt を新 Binding 選択より先に見る。
receipt と start を一括 transaction とみなさない。pending/unconfirmed の再送と照会は
dispatch せず、送信後の Absent/Unavailable を未実行の証拠にしない。

固定文書の declared capability を呼び、CNCF が suspension/issued WorkOrder を commit
してから Edge に返す。Edge は後の別呼出しで既存 CNCF envelope を返す。
declared completion → CNCF admission → fresh UoW/closing Action → 元の WorkflowHandle
の terminal とする。同期 callback と新 Workflow start はこの境界を満たさない。
private claim は CNCF 内部に留め、payload、応答、log から生成・復元しない。
application codec は TypedValue/typeIdentity 内の GoalOutcome を扱い、generic envelope
に status を追加しない。Failed/Cancelled の正常な受理と業務成功は分ける。

## 依存の証拠を分ける

既存の [13固定参照](../notes/minimum-teai-integration-contract.md#ソースと仕様の参照)
は CNCF source 読取の証拠である。source commit、使用 artifact coordinate、実 Cozy 宣言/
generated ABI、focused runtime proof を別々に記録する。
未コミット Job 観測や cache artifact の存在を採用 dependency の能力証明にしない。
既存 WorkflowEngine/JCL の経路と typed durable WorkflowProtocolV1 の経路を混同しない。

P1-04/P1-05 は `IntegrationService.receiveEvent`/`inspectEvent`、
`SummaryWorkflowService.startSummary`/`completeSummary`、
`DocumentEndpoint.retrieveFixtureDocument` を実 component/生成 ABI と provider に結び付ける。
実 managed Job、typed Start、WorkflowInstancePersistence/provider、issued WorkOrder 保存と
順序付き suspension、completion と receipt store の利用可能性を証明する。
bare SPI/interface、test probe、手作成 generated metadata、fake Workflow/Job は証明にしない。
不足 capability は具体的な owner/依存 edge として返し、TEAI の local substitute を作らない。
CNCF/Cozy/sbt-cozy はこの Slice では読取専用である。

## Authority と保証範囲

bootstrap が source/endpoint/work scope を固定し、ingress/inspection/completion は
同じ restricted configured context を使う。payload source/selector/return URL は authority
ではない。Phase 1 は非 network harness の構成と misuse 拒否を証明する。
将来外部公開するときは既存 CNCF identity/Operation 認可、無権限 result/query 拒否後の
正当な completion を要求し、新 authentication service は設けない。

固定 fixture、一 runtime、逐次配送、同一 demonstration session だけを保証範囲とする。
response loss の start/closing 数不変を証明しても、crash/restart、distributed transaction、
cross-process exactly-once を保証しない。実 OpenClaw/LLM/FTP/SFTP/Workspace、multi-worker、
他 repository source 編集、push/publication/deployment、successor/split child は範囲外。

## Pure-domain Event/Binding 境界

`ConfiguredEventScope` は payload から作る authority ではなく、独立した bootstrap
構成入力とする。純粋な validation が opaque `ValidatedEvent` を作り、閉じた
`EventRejection` を値で返す。matching は validated input だけを受け取り、閉じた
`BindingRejection` でゼロ/複数一致を区別し、一致した Binding 全体を保持する。
後続 adapter は既存 CNCF receipt を読んだ後、新規 admission にだけ matching を適用する。
この境界に receipt engine、provider、Workflow 制御や認可を加えない。

この入力/構成検証には [RULE.md の validation-specific allowance](../../RULE.md#method-naming-conventions-for-validation-and-verification)
の `Either` を適用する。runtime/resource failure や framework Operation の失敗には
この限定を広げず、後続 CNCF 境界で `Consequence`/`Conclusion` へ対応付ける。

Scala 3 の不変 case class、closed enum、opaque type による小さな domain build は、実
Cozy/CML CAR と bootstrap への統合を待つ土台である。framework dependency や generated
ABI を仮定せず、engine/provider の代替を用意しない。

## Pure GoalOutcome 境界

`GoalOutcome` は閉じた application 値として既存 `VersionedReference` を再利用する。
全 constructor field、facts/evidence の順序と重複を保持する。Succeeded の申告された
業務成功と Failed/Cancelled の業務 non-success を分け、Job/Workflow の実行成功や
CNCF admission と同一視しない。

opaque `ValidatedGoalOutcome` は独立した期待文書構成に対する純粋な入力/参照検証の
区別だけを表す。構成 → variant 必須文字列 → facts 形式/期待文書 → evidence 形式/期待文書
の順序を固定し、提出参照から構成や authority を作らない。参照の存在は truthfulness や
runtime proof を与えない。拒否後の正当値の純粋な検証も consume/resume の証拠ではない。

この検証に上記の限定した `Either` allowance を適用する。framework Operation と実
runtime failure は引き続き `Consequence`/`Conclusion` の責務である。実 dependency に
よる TypedValue codec と declared completion integration は後続で結び付ける。
本 application 値を envelope、provider、Job/Workflow の代替にしない。

## Application JSON AST codec 境界

`GoalOutcomeJson` は application payload 内の閉じた schema だけを扱う。
実 Circe core `0.14.6` を固定し、既存 CNCF source build の版と整合させる。
これは D4 時点の source-only alignment であり、その時点では CNCF artifact の採用や
compiled binding の証拠ではなかった。D6 の実 artifact binding と D7 の payload seam は後述する。
parser/generic derivation を追加せず、AST encode と構造 decode は文字列・参照・順序・重複を保持する。

構造 decode は [RULE.md の encoded/schema conversion allowance](../../RULE.md#decode)
に従う `Either[GoalOutcomeJsonRejection, GoalOutcome]` とする。business validation を
混ぜず、後続で既存 `ValidatedGoalOutcome.validate` に独立した期待文書を渡す。
domain 検証から構成や authority を payload に逆輸入しない。
framework Operation と runtime/resource failure は引き続き `Consequence`/`Conclusion` を用いる。

CNCF source の `PayloadCodec` interface は D4 時点では source-only evidence に留まった。
D4 はその trait を実装・採用せず、local stand-in も設けない。envelope、text/bytes parsing、
correlation、consume、declared completion と同一 instance resume はこの application codec
の責務にしない。実 trait/envelope integration は採用した実 artifact と生成 ABI/provider proof
に結び付ける後続作業である。

## Application EnterpriseEvent AST 境界

`EnterpriseEventJson` は第13節の閉じた application Event schema を扱う。
既存の実 Circe core `0.14.6` を再利用し、dependency/build/parser/generic derivation は追加しない。
文字列と EventKey を変更せず、Instant.toString/Instant.parse で正確な temporal value と
nanosecond precision を保持する。入力 timestamp lexeme の保持や独自 format/timezone policy
を追加せず、clock や環境 default に依存しない。

構造 decode は RULE の encoded/schema conversion allowance に従う
`Either[EnterpriseEventJsonRejection, EnterpriseEvent]` とする。期待される
DateTimeParseException だけを codec 境界で closed InvalidOccurredAt 値へ変換し、
提出文字列だけを保持する。exception message/cause/Throwable は domain を越えず、
無関係な defect は捕捉しない。framework/runtime failure は引き続き
`Consequence`/`Conclusion` の責務である。

schema/source/document/provenance の意味検証は後続の既存 `ValidatedEvent.validate` に
独立した `ConfiguredEventScope` を渡して行い、提出 Event から構成や authority を作らない。
後続の実 generated ingress が構造変換と構成検証を結び付ける。receipt/store、Binding
selection、managed Job/start、Workflow、inspection、authority の代替はこの codec に置かない。
CNCF/Cozy source alignment と application codec は actual artifact/provider/generated ABI と
runtime proof を与えず、それらの受入要件を維持する。

## Real producer-to-consumer entry seam

D6 は一つの固定 entry ABI seam を採用する。Cozy の実生成六 sources（Workflow と Provided API
の ABI、bootstrap、DocumentSummary descriptor）を Compile に結び、TEAI の typed adapter が
固定 contract pins と optional extraction を担当する。native field/source/count を保った実
`GeneratedEntryWorkflowAbi.Definition` を CNCF `bindEntryDefinitionC` に渡し、native failure
を recovery/coercion せず保持する。source line を読み直したり fake definition へ置換しない。

logical wire IDs `teai.file-arrived.v1` / `teai.goal-outcome.v1` と physical CML type names
`FileArrivedCommand` / `GoalOutcomeResult` の対応は TEAI が所有する。前者は Binding に保持し、
native binder には実 producer の後者をそのまま渡す。`FileArrivedCommand` は COMMAND input
kind と required `documentId` / `documentRevision` strings を宣言し、既存 FileArrived の同名
field に直接対応する。`GoalOutcomeResult` は native `OperationResult` を継承し、required
`outcomeJson` string に既存 GoalOutcome JSON payload の全 variant/field/facts/evidence を保持する。
実 managed Operation mapping と返却 payload 等価性は後続 runtime 受入の責務である。
logical TypedValue codec の serialization 境界は D7 に分けて結び付ける。

VALUE 宣言を SERVICE の後に追加して root 9、definition 11、State 27、Provided Operation 42
を保持する。revision 3 の二回の実生成は `target/teai/phase1/d6-generation-r3/first` と `second`
に保存し、Compile は `first/target/scala-3.3.8/src_managed/main/scala` の同じ六 sources を採用する。

実 CNCF `0.5.3-SNAPSHOT` package と実 Runtime export の dependency jars を使用する。
TEAI の既存 managed cats 2.9.0 と CNCF の宣言 2.10.0 の観測済み差異には
cats-core/kernel 2.10.0 の限定整合を適用した。D6 の classpath 修正は Compile/Test の
resolved module/artifact key（organization、module、classifier、extension）を基準として
managed と imported jars を canonical file に対応付け、Test fullClasspath の file 重複を除く。
古い imported version が managed artifact を shadow しない実 Compile/Test graph を確認した。
二回の実 Cozy 生成で八出力の byte equality と六 generated sources の採用を確認し、
既存七 domain suites と native entry suite の8suites/247tests、独立 classpath re-review PASS は
review ledger revision 11 で受理済みである。この証拠は新しい D7 behavior の validation を代替しない。
六 generated sources は変更しない。実 source と artifact/export、二回の実生成の対応を
immutable な実行証拠に記録し、未コミット source の成果を clean HEAD に帰属させない。

上流 Cozy compile/Runtime export と CNCF Compile/package/Runtime export は parent が別途
admit する validation-only 作業であり、外部 source/index 編集や publication を含まない。
build の存在確認は provenance の代替ではなく、fresh source-bound evidence を parent が確認する。
この seam は entry definition admission だけを所有する。provider、receipt、managed Job、typed
start、delegation、completion、同一 instance resume の engine/store 責務は従前通り CNCF に残る。

## Native logical payload seam

D7 は TEAI-owned の logical serialization seam を採用する。
`FileArrivedPayloadCodec` / `GoalOutcomePayloadCodec` が D6 の実 CNCF package にある
`WorkflowResultJsonV1.PayloadCodec[A]` を実装し、実 Start/Result/Terminal JSON codecs に渡す。
local trait、envelope copy、engine/provider substitute は設けない。
既存 CML/generated entry adapter は physical `FileArrivedCommand` / `GoalOutcomeResult` のまま、
wire payload は `teai.file-arrived.v1` / `teai.goal-outcome.v1` のままとする。
physical `GoalOutcomeResult.outcomeJson` と実 managed Operation の接続は後続 runtime 境界に残す。

FileArrived は二つの必須 string field だけを扱い、shape before content の最初の diagnostic を返す。
GoalOutcome は既存 AST codec に直接委譲し、既存 rejection enum の toString だけを native
String diagnostic へ対応付ける。native decoder が既存 structured stateConflict を返す。
AST conversion と独立した bootstrap/domain validation を混ぜず、codec から source/expected
document/authority、receipt、claim や progression を選ばない。

independent native fixtures は実 Binding pins の `DocumentSummary` / `document-summary-v1`、
Terminal/Result の component は serialization fixture 用の
`org.simplemodeling.textus.EnterpriseApplicationIntegration` を用い、native ComponentId の名前空間要件を満たす。
Binding/CML の `EnterpriseApplicationIntegration` から runtime ComponentId への解決は後続受入に残す。
Start の invocation/idempotency と
Terminal/Result の full handle/presentation/correlation/snapshot/evidence を保持する。
inner payload references の順序・重複と native outer unique references を分ける。
手作成 Terminal 値は serialization fixture であり、durable completed instance からの projection
や実 resume の証拠ではない。実 provider/store、managed Job、delegation と別呼出し completion の
責務・受入は変えない。D7 の新 codec/spec は authored prework で、fresh validation/review は pending。

## Declared artifact dependency boundary (D8)

D6 の source-bound package/Runtime export と canonical classpath 修正は、当時の検証履歴として保持する。
D8 の consumer build は `org.goldenport:goldenport-cncf_3:0.5.3-SNAPSHOT` を宣言し、
SBT 標準の artifact/dependency metadata による解決へ切り替える。producer の物理配置や
target/classpath export の直接取込、独自 module/file reconciliation は consumer の責務から除く。
SimpleModeling.org HTTPS Maven resolver と標準 local publication を使い、SNAPSHOT の供給は
producer の通常 `publishLocal` に属する。TEAI は producer source を修正せず、metadata を捏造しない。

SNAPSHOT の安定性は version 文字列だけから推論しない。選択 coordinate と実解決結果、
build 当時の source/provenance、genuine generated ABI を別々に記録し、再公開・再解決で
選択 artifact が変わったときに consumer を再検証する。最新 producer 作業ツリーの再ビルドを
毎回要求する方式は current consumer build の前提としない。
通常解決の実 Compile/Test graph と unchanged native codec/entry specs を新たに検証する。
既存 D6 の247tests は新しい依存方式や修正後 D7 の320testsの証拠にしない。
managed Job、provider、receipt、typed start、delegation、same-instance completion の責務と受入は維持する。

## MailExtraction component integration

Cozy は一つの component CML に対して生成来歴を記録する。統合候補の
`src/main/cozy/document-summary.cml` は既存 Workflow/Provided Operation 宣言の
source positions を維持し、MailExtraction Operations、出力型、進行状態 Entity を収める。
SBT の native source generator が両方の Scala ABI を生成する。
DocumentSummary の entry admission と logical payload codec は既存の contract を維持する。
手書きの EAI bundle factory が公開する運用サービスは MailExtraction である。

統合候補の解決座標は `org.goldenport:goldenport-cncf_3:0.5.6-SNAPSHOT` である。
実 artifact は Workflow/Continuation API と managed Gmail の `GoogleGmailRead` を備える必要がある。
両方の実仕様、生成来歴、独立レビューの状態は
[Commons delivery plan](../strategy/commons-delivery-plan.md#owner-status-ledger) に記録する。
