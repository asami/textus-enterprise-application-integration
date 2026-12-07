# Phase 1 GoalOutcome JSON prework

Date: 2026-10-02
Slice: PHASE-1 / P1-S1 / P1-S1-D4
Status: authoring, focused validation and independent review accepted
Role: non-normative implementation prework record

本記録は [application AST 規範契約](../spec/minimum-teai-integration-contract.md#12-application-goaloutcome-json-ast-codec)
と [設計境界](../design/minimum-teai-integration-boundaries.md#application-json-ast-codec-境界)
に対応する。進捗と closure basis は [Phase 1 ledger](../phase/phase-1.md) に従う。

## Authored scope

`GoalOutcomeJson` の `typeIdentity`、`encode`、`decode` と閉じた六 case の
`GoalOutcomeJsonRejection` を実装した。Succeeded は outcome/summary/facts/evidence、
Failed は outcome/errorCode/message/facts/evidence、Cancelled は outcome/reason/facts/evidence
の exact schema を持ち、reference は identity/revision の閉じた object とする。
全 field は必須であり、未知 tag、追加 key、alias、coercion を受理しない。
object member order は admission に影響せず、文字列、参照の順序・重複を保持する。

最初の構造拒否は root object → discriminator → 必須 root field → root extras →
variant text → facts → evidence の順で返す。各 reference は object → missing identity →
missing revision → extras → identity string → revision string の順で、元の zero-based
index を path に保持する。extras は実際の key 名を lexicographic 順で返す。
Null は存在する不正な型として扱い、空文字列と空配列はそのまま構造変換する。

実 Circe core `0.14.6` だけを production dependency に追加した。既存 CNCF source build
との source-only alignment であり、CNCF artifact/trait の採用や compiled binding は主張しない。
text/bytes parser、generic derivation、framework/provider stand-in は追加していない。

[GoalOutcomeJsonSpec](../../src/test/scala/org/simplemodeling/textus/enterpriseapplicationintegration/domain/GoalOutcomeJsonSpec.scala)
に exact AST fixture、全 variant の完全等価 roundtrip、閉じた schema、全拒否語彙と
first-error order/path、独立 domain validation を authored した。生成 roundtrip、object member
permutation、未知 root key、不正 reference insertion の四 property はそれぞれ最低100
successful cases に設定した。各 scenario と inner property case の setup/action/expectation
に Given/When/Then を配置した。

D4 の focused validation は6suites/135tests（既存97 + 新規38）、zero failures で完了した。
新規四 property は各100 successful cases、main 1 file と test 1 file が compiled された。
独立 `teai-phase1-D4-review-20261002@1` は PASS、zero Current Boundary Blockers であり、
review ledger revision 7 で受理された。受理時の readback は accepted 34 paths と一致した。
この受理は application AST の部分検証であり、actual artifact/ABI/provider/runtime と
Phase/Step closure の証拠には拡張しない。

## Structural, domain and framework boundaries

`decode` は RULE が許可する encoded/schema conversion の `Either` とし、domain 検証を
行わない。後続で既存 `ValidatedGoalOutcome.validate` に独立して構成した期待文書を渡す。
提出された facts/evidence から期待構成を選ばない。wrong revision の正しい形は decode に
成功しても domain 検証で拒否される。framework/runtime failure は引き続き
`Consequence`/`Conclusion` に属する。

本 Slice は AC-06/07 の application AST 部分対応だけであり、参照の存在は truthfulness/
authority を証明しない。実 CNCF/Cozy artifact、trait/envelope と declared completion、
生成 ABI/store/provider、相関と admission/consume、同一 WorkflowInstance resume は未証明。
P1-04..12、P1-S1 closure と Phase acceptance は開いたままである。
