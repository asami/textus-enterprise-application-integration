# Phase 1 — Declared CNCF artifact dependency

Date: 2026-10-03
Status: authored; dependency resolution, focused validation and independent review pending

## Purpose and decision

TEAI の checkout 場所と他プロジェクトの物理配置を分離する。
CNCF を `org.goldenport:goldenport-cncf_3:0.5.3-SNAPSHOT` として宣言し、
SBT の通常 artifact と推移的依存解決を使用する。producer の通常 `publishLocal` が
開発 SNAPSHOT を供給し、consumer は producer target/classes/jar/export を直接読み込まない。

## Changed boundary

build は producer sibling path、unmanaged jar 取込、独自 managed/imported module reconciliation と
Test classpath の独自重複排除を撤去する。Circe/ScalaTest/ScalaCheck の既存宣言は保持し、
この repository 内の six genuine generated sources と全 domain/native specs は変更しない。
Repository rules、normative contract §16 と design の依存責務を同期する。

## Evidence and remaining work

D6 の実 Cozy 二回生成・八出力一致、当時の native entry と8suites/247tests、ledger11 の
独立 review は歴史的証拠として保持する。D7 初回は9suites/289testsが成功し、fixture の
namespace不足で1suiteが abortした。その限定修正は別枠1/3として保持し、新320tests は未確認である。
続く現行 CNCF package 準備は Job source の3コンパイルエラーで失敗した。
この上流の失敗を、既にビルドされた成果物の失敗や新 consumer 成功として扱わない。

現時点で確認した通常cacheには必要な0.5.3SNAPSHOTがなく、既存release0.5.2には
必要な GeneratedEntryWorkflowAbi / WorkflowInstancePersistence / PayloadCodec API がない。
producer の適合 SNAPSHOT供給とconsumer通常解決、その実artifact/dependency metadata、
Compile/Test graph、新10suites/320tests、独立 protected focused reviewを要する。
SNAPSHOT同座標の再公開で選択成果物が変われば consumerを再検証する。

## Acceptance retained

[Phase1 checklist](../phase/phase-1.md) と AC01..10、real managed Job/typed Workflow start、
goal delegation、別呼出しで同一instanceをresumeする証明は維持する。
実行証明・Step acceptance・Phase closure・commit・publication成功をこの authored記録から推論しない。
