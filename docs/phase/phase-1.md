# Phase 1 — Minimum integration contract and one continuation workflow

Status: open
Updated: 2026-10-03
Owner: textus-enterprise-application-integration

## Purpose

Enterprise Event を CNCF の管理された実行へ接続し、外部 goal 委譲の返却結果で
同じ WorkflowInstance を再開できる最小 TEAI を成立させる。

## Reading and authority

- Direction: [Architecture journal](../journal/2026-09-21-teai-architecture-and-goals.md)
- Specification discussion: [Minimum TEAI contract](../notes/minimum-teai-integration-contract.md)
- Interaction vocabulary: [OpenClaw patterns](../notes/openclaw-interaction-patterns.md)
- Planning history: [2026-10-02 journal](../journal/2026-10-02-phase-1-contract-planning.md)
- Review follow-up: [採用方針と反映記録](../journal/2026-10-02-phase-1-review-follow-up.md)
- Normative contract: [teai.minimum-integration.v1](../spec/minimum-teai-integration-contract.md)
- Design boundaries: [Minimum integration boundaries](../design/minimum-teai-integration-boundaries.md)
- Canonical checklist reference: [Phase 1 checklist](phase-1-checklist.md)
- Contract freeze record: [P1-S1-D1 journal](../journal/2026-10-02-phase-1-contract-freeze.md)
- Event/Binding prework: [P1-S1-D2 journal](../journal/2026-10-02-phase-1-event-binding-prework.md)
- GoalOutcome prework: [P1-S1-D3 journal](../journal/2026-10-02-phase-1-goal-outcome-prework.md)
- GoalOutcome JSON prework: [P1-S1-D4 journal](../journal/2026-10-02-phase-1-goal-outcome-json-prework.md)
- EnterpriseEvent JSON prework: [P1-S1-D5 journal](../journal/2026-10-02-phase-1-event-json-prework.md)
- Generated entry prework: [P1-S1-D6 journal](../journal/2026-10-02-phase-1-generated-entry-prework.md)
- Workflow payload prework: [P1-S1-D7 journal](../journal/2026-10-03-phase-1-workflow-payload-prework.md)
- Artifact dependency binding: [P1-S1-D8 journal](../journal/2026-10-03-phase-1-artifact-dependency-binding.md)

仕様検討履歴は notes に保持し、P1-03 の最小契約を上記 design/spec に確定した。
この Phase は実装順序と唯一の inline checklist ledger を管理する。
文書確定だけで実装・テスト・生成 ABI・runtime 成功や Step closure を主張しない。

## Boundary

- TEAI が所有: Event、Binding、型付き mapping、外部 interaction adapter、受領対応、相関と integration audit。
- CNCF が所有: Job、WorkflowInstance、Continuation、claim、revision、UoW、実行状態と再開。
- Edge が所有: 委譲された範囲内の物理実行。初期実証では決定的な契約テスト用ドライバ。
- 変更対象: TEAI repository。CNCF/Cozy は依存契約の読取と利用。必要な上流変更は owning repository の別作業として扱う。

## Scope and acceptance profile

単一 runtime、逐次配送、一つの固定 Binding、一つの文書処理 Workflow。
四つの interaction を一つの実証に含め、CNCF の公開 Operation/生成 ABI を通す。
同じ event の再送、結果の重複、不正な相関、goal failure/cancellation を小さな
fixture で確認する。起動 Job の完了と Workflow の業務結果を区別する。

初期の ingress/completion/照会は、構成済み source/endpoint を持つ信頼された
専用テスト harness のみから呼び出し、network へ公開しない。照会・結果提出は
その source/委譲 work の範囲に限定する。「公開 Operation」は宣言済み component API
の意味である。外部公開に移る場合は既存 CNCF の主体・認可 policy と拒否試験を先に結び付ける。

実 OpenClaw 接続、LLM 品質、FTP/SFTP/Google Workspace adapter、multi-worker、
crash/restart を含む end-to-end exactly-once、汎用再送基盤、運用 dashboard は範囲外。
この Phase の成功は実 CNCF とテスト用 Edge 間の契約実証であり、実 OpenClaw や
本番配送保証の受入ではない。

## Stage 1 — Contract and dependency binding

Stage Status:
- Current status: IN_PROGRESS
- Owner: TEAI
- Update rule: 下記 checklist と参照証拠を更新する。全項目完了が closure basis。

- [x] P1-01: 固定 gitlink `e25b94e42d3aa58a0af87d42049dae7a8463a26c` の ai/directive を初期化し、root directive links が読める。
- [x] P1-02: architecture と CNCF の現行 source/spec の対応・差異を仕様検討案に記録した。ソース読取であり実行検証ではない。
- [x] P1-03: Event/Binding、四つの interaction、呼出し主体と照会範囲、相関、逐次重複、source/event による応答喪失時の照会と起動前後の記録順序を design/spec に確定し、fixture の型を決めた。証拠: [規範契約・fixture 語彙](../spec/minimum-teai-integration-contract.md)、[責務と順序決定](../design/minimum-teai-integration-boundaries.md)。実装・依存/ABI/provider proof は未完了。
- [ ] P1-04: CNCF/Cozy の source commit・使用 artifact・生成 ABI を区別して記録し、managed Command → typed Start → completion と source/event 照会の宣言済み経路、trusted harness の境界、Job/Workflow 対応を focused proof で確認した。未コミット部分の観測だけを依存版の証拠にしない。

## Stage 2 — Component foundation and event admission

Stage Status:
- Current status: IN_PROGRESS
- Owner: TEAI
- Update rule: 下記 checklist と検証結果を更新する。全項目完了が closure basis。

P1-S1-D2 は依存実行証明に先行し、pure Event/Binding 型と入力検証・matching、対応する
Executable Specifications を実装した部分開発である。D2 の3specs/41tests の focused
validation と独立 review PASS は受理済み。Stage 1 は IN_PROGRESS のまま、
P1-04/P1-05 と P1-S1 closure は未完了であり、この部分検証で runtime 成立を主張しない。

P1-S1-D5 は application EnterpriseEvent JSON AST codec、exact Instant 変換と閉じた
構造拒否、対応する Executable Specification を authored した先行部分開発である。
[D5 prework record](../journal/2026-10-02-phase-1-event-json-prework.md) の focused validation
（7suites/191tests）と独立 focused re-review `teai-phase1-D5-permutation-rereview-20261002@1`
PASS は ledger revision 9 で受理済み。`CPB-TEAI-P1-D5-001` は解消した。
構造 decode の後で独立した ConfiguredEventScope による既存 domain validation
を適用する。実 dependency/生成 ABI/provider/runtime の受入要件は開いたままである。

P1-S1-D6 revision 2 は Cozy entry 宣言、typed native CNCF entry adapter、六つの
Compile descriptor sources と実 CNCF package/Runtime jar の build binding、対応する
Executable Specification を authored した先行部分開発である。
実 Cozy compile/Runtime export と CNCF Compile/package/Runtime export の準備は成功したが、
実生成は未定義の INPUT TYPE を報告し、生成 artifacts はなく TEAI suite は実行していない。
CLI process exit 0 だけでは生成成功にならない。

P1-S1-D6 revision 3 は unchanged logical wire IDs と区別した `FileArrivedCommand` /
`GoalOutcomeResult extends OperationResult` の宣言、required fields と lossless mapping、
physical type pins と二つの wire-ID rejection scenarios、revision 3 build destination を authored した。
[D6 prework record](../journal/2026-10-02-phase-1-generated-entry-prework.md) は authored 時点の記録を保持する。
その後の二回の実 Cozy 生成は八出力の byte equality を満たし、六つの実 generated sources を採用した。
Compile/Test の managed/imported module/artifact keys と canonical files を整合させる classpath
修正後、8suites/247tests の focused validation と独立 classpath re-review
`teai-phase1-D6-classpath-rereview-20261003@1` PASS は ledger revision 11 で受理済み。
entry definition admission に限定し、P1-04..12、実 managed Job/start/provider と同一 instance
resume の証明、P1-S1 closure と Step commit は未完了である。

P1-S1-D7 revision 2 は logical `FileArrivedPayloadCodec` / `GoalOutcomePayloadCodec` を
採用済み native PayloadCodec API に結び付け、実 Start/Result/Terminal wire fixtures と
各100成功試行以上を要求する二つの property を含む Executable Specifications を authored した。
[D7 prework record](../journal/2026-10-03-phase-1-workflow-payload-prework.md) の新10suite focused
validation の初回は Compile/Test compile が成功し、9suites/289tests が成功したが、
GoalOutcomePayloadCodecSpec が名前空間のない ComponentId の fixture により初期化で abort した。
D7 は未受理であり、fixture の限定修正後に新しい10suite validation と独立 protected focused review を要する。
D6 の247tests は新 D7 behavior の証拠にしない。
physical Command/OperationResult mapping と実 managed Job/start/delegation/completion/resume、
P1-04..12、P1-S1 closure と Step commit は引き続き未完了である。


P1-S1-D8 は CNCF の座標依存と checkout 非依存の build を authored する部分開発である。
[D8 artifact dependency record](../journal/2026-10-03-phase-1-artifact-dependency-binding.md) に
依存方式の変更と artifact/source/生成ABI の区別を記録する。隣接 producer の target jar と
Runtime export の直接取込を撤去し、通常 artifact 解決へ切り替える。
必要な `0.5.3-SNAPSHOT` の通常 publication/解決、実 Compile/Test graph、修正後 D7 を含む
10suites/320tests、独立 protected focused review は未確認である。
元の D7 初回失敗と CNCF 現行ソースの package compile 失敗は保持する。
P1-04..12、全 runtime 受入、Step commit と Phase closure は未完了である。
- [ ] P1-05: 現行 Cozy/CML による最小 component、生成/build、公開 Operation、focused executable specification の実行が成立する。
- [ ] P1-06: 固定 Event/Binding fixture の受領が実 CNCF Job と一つの typed Workflow を開始し、source/event → binding/version → Job/Workflow の対応を照会できる。
- [ ] P1-07: 不正入力・Binding 不一致/曖昧性を拒否し、同じ event の逐次再送では既存対応を返す。異なる入力で同一キーを使った場合は上書きしない。

## Stage 3 — Delegation and same-instance resume

Stage Status:
- Current status: IN_PROGRESS
- Owner: TEAI
- Update rule: 下記 checklist と検証結果を更新する。全項目完了が closure basis。

P1-S1-D3 は pure GoalOutcome 型と独立した期待文書に対する入力/参照検証、対応する
Executable Specifications を実装した先行部分開発である。
[D3 prework record](../journal/2026-10-02-phase-1-goal-outcome-prework.md) の focused validation
（既存 D2 と合わせた5suites/97tests）と独立 D3 review PASS は受理済み。
Failed/Cancelled は申告された業務 non-success を保持する。参照の存在は
truthfulness、authority、CNCF admission や同一 instance 再開の実証ではなく、実 codec と
completion integration を待つ。P1-04..12、P1-S1 closure と全 runtime 受入は開いたままである。

P1-S1-D4 は実 Circe core による application GoalOutcome JSON AST codec と閉じた構造拒否、
対応する Executable Specification を authored した先行部分開発である。
[D4 prework record](../journal/2026-10-02-phase-1-goal-outcome-json-prework.md) の focused validation
（6suites/135tests）と独立 `teai-phase1-D4-review-20261002@1` PASS は ledger revision 7 で
受理済み。構造 decode と独立した期待文書による domain validation を分ける。
CNCF trait/envelope、parsing、生成 ABI、provider と runtime proof は後続で結び付ける。

- [ ] P1-08: 決定的な文書取得 INVOCATION を ORCHESTRATION で実行し、goal DELEGATION を CNCF WORK_ORDER として返す。
- [ ] P1-09: suspension/issued request が確定した後に driver が別呼出しで結果を返し、declared completion Operation が同じ WorkflowHandle の Workflow を再開して terminal outcome を返す。
- [ ] P1-10: 結果の重複、不正 identity/revision/snapshot/type/evidence、Failed/Cancelled outcome、開始応答/完了応答の喪失と未確認状態、初期 driver の利用範囲を focused specs で確認する。

## Stage 4 — Demonstration and acceptance evidence

Stage Status:
- Current status: OPEN
- Owner: TEAI
- Update rule: 下記 checklist と再現手順・結果を更新する。全項目完了が closure basis。

- [ ] P1-11: 一つの再現可能な起動手順で EVENT → Job/Workflow → INVOCATION → DELEGATION → CONTINUATION → 同一 Workflow の終端を示し、相関と業務結果を観測できる。
- [ ] P1-12: 下記受入例が実装と対応し、実施した検証・依存版・driver の性質・未検証保証を記録した。実装された CAR には CAR lint を適用する。

## Acceptance examples

| ID | Given | When | Then |
| --- | --- | --- | --- |
| AC-01 | 有効な FileArrived と固定 Binding | 公開 ingress を呼ぶ | CNCF Job ID と一つの WorkflowHandle が得られ、source/event から辿れる |
| AC-02 | 受領済み event | 同じ入力を逐次再送する | 新しい起動をせず同じ対応を返す。Binding 更新後も元の version を保持する |
| AC-03 | 不正 schema/source/Binding または同一キーの変更入力 | 受領する | 理由付き拒否。既存入力・Workflow を書き換えない |
| AC-04 | 起動した Workflow | 固定読取を実行し goal を委譲する | INVOCATION と DELEGATION が区別され、commit 前に claimable WorkOrder を外へ出さない |
| AC-05 | 確定した WORK_ORDER | driver が別呼出しで正当な結果を返す | 同じ instance identity を保持し、CNCF closing Action を一度実行して終端へ進む |
| AC-06 | 未完了または処理済み WorkOrder | stale/別 instance/不正型/不足 evidence、または重複結果を送る | 不正・重複処理で Workflow を進めず、claim token を外部へ出さない |
| AC-07 | 作業失敗または中止の typed result | completion を呼ぶ | 同じ Workflow が定義済み failure/cancel 結果を記録し、業務成功と表示しない |
| AC-08 | 応答喪失・未確認の共通要件 | 下記 AC-08a/08b/08c を検証する | 未確認と失敗を区別し、新規 goal/Workflow の自動作成をしない。AC-08 の具体化はこの三例を closure basis とする |
| AC-08a | 起動・対応記録後の最初の応答を意図的に捨て、driver は Job ID/Handle を持たない | source/event のみで照会し、同じ event を再送する | 元の Job/Workflow に解決し、起動 Job 数・Workflow 数は増えない |
| AC-08b | closing Action 後の完了応答を意図的に捨てる | source/event・既知の continuation 対応を照会し、結果を再送する | 同じ Workflow の確認済み結果を参照し、closing Action 実行数と Workflow 数は増えない。duplicate 拒否だけで成功と判断しない |
| AC-08c | 送信後の照会で記録なし・起動結果待ち・結果未確認、または照会不能を観測する | 同じ identity で確認する | 観測を区別して返し、対応の欠落を未実行の証拠として自動再起動しない |
| AC-09 | 起動 Job が終了し Workflow が中断中 | 状況を照会する | Job 成功を業務完了と表示せず、現在の WorkOrder/Workflow を示す |
| AC-10 | source/endpoint/work 範囲を固定した trusted harness | 別呼出しで completion と照会を行う | 構成で定めた範囲のみ利用し、payload の主体申告を権限にしない。network 非公開を構成で確認する |

初期範囲外へ公開する場合の追加受入: 無権限主体が正しい result fields を送っても
既存 CNCF 認可で拒否され、範囲外の照会も許可されない。その後の正当な提出は成功する。
この追加受入と公開構成の採用が揃うまで、trusted harness の実績を公開 API の認可実証にしない。

Executable specs では Given/When/Then を実際の setup/action/expectation の境界に置く。
文書文字列や Phase 完了印だけを検査する test は作らない。

## Completion and next action

全 checklist と受入例の証拠が揃った時点で Phase 1 の完了を判断する。
fake Workflow/Job だけの実証、単一呼出し内だけの callback、別 Workflow を起動する
「再開」は完了条件を満たさない。上流 capability が不足する場合は P1-04 など該当項目を
未完了として具体的な owner/不足契約を記録し、TEAI 内で代替 engine を実装しない。

pure Event/Binding の D2、pure GoalOutcome/参照検証の D3 と GoalOutcome JSON AST の D4 は
部分検証・独立 review を受理済みである。D5 も focused validation/re-review を ledger 9 で
受理済みである。D6 revision 2 の未定義 INPUT TYPE による生成失敗の履歴は保持する。
revision 3 の実生成八出力の二回一致、native entry を含む8suites/247tests と canonical
Compile/Test classpath 修正の独立 re-review PASS は ledger revision 11 で受理済み。
D7 native logical payload seam は authored であり、初回の9suites/289tests成功と1suite abort を保持する。
fixture 修正後の新10suite validation と独立 review を待つ。
次に P1-04/P1-05 で確定した最小契約を
実 dependency artifact と生成 ABI、公開起動・completion・照会/store/provider 経路へ
結び付けて証明する。先行開発だけでは checklist や P1-S1 を閉じない。
SBT は serialized runner、Cozy は対応 runner を使う。検証用 runtime
生成物は `target/` に置き、外部通信や実 OpenClaw 接続を成立したと推測しない。

## Follow-on development boundary (2026-11-02)

See [secure EAI development proposal](../journal/2026/2026-11-02-secure-eai-development-proposal.md). This is a journal proposal only; existing Phase acceptance and closure remain unchanged.
