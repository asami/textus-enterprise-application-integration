# Phase 1 generated entry prework

Date: 2026-10-02
Slice: PHASE-1 / P1-S1 / P1-S1-D6 revision 3
Status: revision 3 authored; actual generation, validation and review pending

固定契約の宣言だけを実 producer/consumer seam に結び付ける先行部分開発を authored した。
規範は [contract §14](../spec/minimum-teai-integration-contract.md#14-generated-documentsummary-entry-admission)、
責務は [design seam](../design/minimum-teai-integration-boundaries.md#real-producer-to-consumer-entry-seam)、
進捗は [Phase 1](../phase/phase-1.md) に置く。

## Revision 2 authored attempt — 2026-10-02

[DocumentSummary CML](../../src/main/cozy/document-summary.cml) は
`DocumentSummary` / `document-summary-v1`、唯一の `Pending`、
`SummaryWorkflowService.startSummary` と opaque input/result contract 参照を宣言する設計だった。
revision 2 は logical wire IDs を未宣言の CML type names に用いていた。
Action/Required SPI/terminal は宣言せず、runnable Workflow の成立を主張しなかった。
[typed adapter](../../src/main/scala/org/simplemodeling/textus/enterpriseapplicationintegration/integration/DocumentSummaryEntryBinding.scala)
は実 Cozy descriptors の pins、optional line/type extraction と native field/count mapping を
担当し、実 CNCF `WorkflowInstancePersistence.bindEntryDefinitionC` の Consequence を保持する。
[Executable Specification](../../src/test/scala/org/simplemodeling/textus/enterpriseapplicationintegration/integration/DocumentSummaryEntryBindingSpec.scala)
は actual generated input の native admission/validation と projection 等価性、malformed copies
の stateConflict と拒否後の genuine admission、100試行以上の identity/source properties を記述する。

[build](../../build.sbt) は実 Cozy の六 descriptor/bootstrap sources を Compile に採用し、
隣接 CNCF `0.5.3-SNAPSHOT` package と Runtime export の dependency jars を要求する。
既存 cats 2.9.0 と CNCF 宣言 2.10.0 の差異には cats-core/kernel 2.10.0 の限定整合を適用した。
欠落 prerequisite は明示して停止する。build の存在確認だけで fresh provenance を主張しない。

parent の native consumer admission 検証は、validation-only Cozy compile/Runtime export、
CNCF Compile/package/Runtime export、二回の実 Cozy CLI 生成と出力比較、既存七 domain suites
を含む八 suite accumulator の順で実施する。upstream source/index/HEAD の不変性、実 artifact と
generation source/output、使用 dependency 版を別々に記録する。未コミット source の成果を
clean HEAD とみなさず、generated outputs を手修正しない。

2026-10-02 の実 revision 2 試行では、Cozy compile/Runtime export と CNCF Compile/package/
Runtime export は成功した。続く実 Cozy 生成は未定義の INPUT TYPE を報告し、要求する八つの
生成 artifacts は得られなかった。CLI process exit は 0 だったが、producer の Error fault と
出力欠落があるため生成成功とは扱わない。TEAI focused suite は実行していない。
失敗した `target/teai/phase1/d6-generation/first` の試行証拠は保持し、review も未受理である。

## Revision 3 declared physical types — 2026-10-02

revision 3 は CML に `FileArrivedCommand` と `GoalOutcomeResult` を明示的に宣言した。
Binding の logical wire IDs `teai.file-arrived.v1` / `teai.goal-outcome.v1` は変更しない。
`FileArrivedCommand` は `input-kind :: COMMAND` と required `documentId` / `documentRevision`
strings を持ち、既存 FileArrived の同名 field に直接対応する。`GoalOutcomeResult` は native
`OperationResult` を継承し、required `outcomeJson` string で既存 GoalOutcome JSON payload の
全 variant/field/facts/evidence を保持する。実 managed Operation mapping、TypedValue codec、
serialization/deserialization と返却 payload 等価性は後続 runtime 受入に残す。
既存 AST codec 契約を変更せず、JSON byte-format や parser の保証を追加しない。

VALUE 宣言は SERVICE の後に追加し、root 9、definition 11、State 27、Provided Operation 42
を保持した。adapter は二つの physical type pins だけを変更し、実 producer names を wire IDs に
置換せず native Definition へ渡す。Executable Specification は positive admission に実 physical
names の期待を追加し、旧 logical input/result wire ID の二つの独立 GWT rejection → genuine
admission scenarios を追加した。既存54scenarios と二つの100-trial properties を保持し、
新 suite は56scenarios、既存191domain tests と合わせ247tests の実行を予定する。

build は六つの同じ実 descriptor sources と dependency binding を保ち、生成先を
`target/teai/phase1/d6-generation-r3/first` に変更した。二回目の実生成先は
`target/teai/phase1/d6-generation-r3/second` とする。revision 3 の authored changes に対する
source-bound prerequisite 確認、二回の実生成と八出力の byte equality、native consumer の
focused eight-suite validation、独立 review は全て pending である。

D5 focused validation の7suites/191tests と focused re-review PASS は ledger revision 9 で
受理済みで、`CPB-TEAI-P1-D5-001` は解消済み。この D6 authored record は追加の PASS を意味しない。
entry definition の成功は provider/InstanceRecord allocation、managed Job、typed start、
receipt、delegation、別呼出し completion や同一 instance resume の assurance ではない。
P1-04..12 と AC-01..10、full review/full validation、Step/Phase release は引き続き必要である。
