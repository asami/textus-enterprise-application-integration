# Phase 1 GoalOutcome prework

Date: 2026-10-02
Slice: PHASE-1 / P1-S1 / P1-S1-D3
Status: focused validation and independent review accepted
Role: non-normative implementation prework record

本記録は [規範契約](../spec/minimum-teai-integration-contract.md#11-pure-goaloutcome-api-と検証順序)
と [設計境界](../design/minimum-teai-integration-boundaries.md#pure-goaloutcome-境界) に対応する。
進捗と closure basis は [Phase 1 ledger](../phase/phase-1.md) に従う。

## Authored scope

閉じた `GoalOutcome` enum の Succeeded/Failed/Cancelled と既存 `VersionedReference` を
使う facts/evidence を実装した。全 constructor field、参照の順序・重複を保持し、
common projections と申告された業務成功を表す。Failed/Cancelled を成功へ変換しない。

opaque `ValidatedGoalOutcome` と閉じた `GoalOutcomeRejection` を実装した。
独立した期待文書の構成、variant 必須文字列、facts 形式と期待文書、evidence 形式と
期待文書の順で最初の拒否を返す。非空性は lexical な `String.nonEmpty` のみとする。
参照の存在によって truthfulness、authority、CNCF admission を成立させない。
拒否後の正当値の検証は純粋関数の独立性だけを表し、consume/resume proof ではない。

[GoalOutcomeSpec](../../src/test/scala/org/simplemodeling/textus/enterpriseapplicationintegration/domain/GoalOutcomeSpec.scala)
は全 variant、field 等価性、reference projection、業務 non-success を記述する。
[GoalOutcomeValidationSpec](../../src/test/scala/org/simplemodeling/textus/enterpriseapplicationintegration/domain/GoalOutcomeValidationSpec.scala)
は全拒否、順序、独立した期待文書、追加参照・重複・順序保持を記述する。
各 scenario と property case に setup/action/expectation に隣接する Given/When/Then を
配置し、生成値の copy/projection、正当値と permutation、文書除去、near-miss の四 property
を各100 successful cases の設定で authored し、focused validation で成功した。

## Accepted validation and review

既存 D2 三 suite と D3 新規二 suite の focused validation は5suites/97tests
（既存41、新規56）で成功した。四つの新規 property はそれぞれ100 successful cases を
達成した。独立 `teai-phase1-D3-review-20261002@1` は PASS、Current Boundary Blocker は
ゼロであり、親が validation/review を受理した。

compilation repair は `GoalOutcomeSpec` 内で copy/field access を行う九 fixture val の
具体的 enum-case 型注釈に限定した。三つの private fixture `_succeeded` / `_failed` /
`_cancelled`、三 variant の scenario 内の各 `outcome`、生成 property 内の `succeeded` /
`failed` / `cancelled` の計九宣言に、それぞれ
`GoalOutcome.Succeeded` / `GoalOutcome.Failed` / `GoalOutcome.Cancelled` を明示した。
これは基底 `GoalOutcome` 推論による compilation failure の修正であり、domain behavior を変更しない。

## Pending dependencies and acceptance

実 CNCF/Cozy artifact と生成 ABI、TypedValue codec、declared completion integration、
truthful fixture facts/evidence、相関と CNCF admission、managed Job/typed Workflow の
同一 instance 再開は未証明である。framework の代替 engine/provider は追加していない。
本 Slice は AC-06/07 の application 値/参照検証の部分対応だけを扱う。

受理した focused validation/review は pure-domain 部分に限定する。
P1-04..12、P1-S1 closure と Phase acceptance は開いたままであり、codec/envelope、
実 ABI/provider と runtime の受入証明は引き続き必要である。
