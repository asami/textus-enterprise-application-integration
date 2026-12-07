# Phase 1 Event/Binding prework

Date: 2026-10-02
Slice: PHASE-1 / P1-S1 / P1-S1-D2
Status: implementation authored; validation/review pending

本 journal は非規範的な作業記録である。ユーザーの先行開発の指示を受け、P1-04 の
依存実行証明より先に、確定済み [最小契約](../spec/minimum-teai-integration-contract.md) と
[設計境界](../design/minimum-teai-integration-boundaries.md) の純粋な Event/Binding 部分を
実装する順序を記録する。既存の Phase authority と受入要件を縮小しない。

対象は EnterpriseEvent と別の DeliveryAttempt、IntegrationBinding、独立した
ConfiguredEventScope、opaque ValidatedEvent、順序付き typed 拒否、fresh-admission
matching、および三つの同一 package の Executable Specifications である。
AnyWordSpec/Matchers/GivenWhenThen と ScalaCheck により、全 field 等価性、key、全拒否、
選択 metadata と順序独立性を記述する。receipt/start/completion や fake runtime は含めない。

build は name `textus-enterprise-application-integration`、organization `org.textus`、
version `0.1.0-SNAPSHOT`、Scala `3.3.8`、SBT `1.9.7` とする。
SBT 版の根拠は parent が読取済みの現行 Cozy scaffold default であり、framework artifact
版を推測しない。test dependency は ScalaTest `3.2.19` と ScalaCheck `1.17.1` のみ。
この plain domain build は後続の実 Cozy/CML CAR bootstrap へ統合する土台である。

残る gate は P1-04 の実 dependency artifact/生成 ABI/provider、P1-05 の実 CAR foundation、
実 managed Job/typed Workflow と source/event 照会、逐次再送、suspension 後の別呼出し
completion、failure/cancellation、応答喪失、trusted harness scope、および実証/受入記録である。
typed validation/matching は AC-03 の部分対応に留まる。全 checkbox と P1-S1 closure は
保持し、Stage 1/2 を IN_PROGRESS とする。検証結果と独立 review は parent が実記録を
受理するまで pending であり、本記録は成功や runtime/認可成立を主張しない。
