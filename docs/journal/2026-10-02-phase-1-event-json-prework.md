# Phase 1 EnterpriseEvent JSON prework

Date: 2026-10-02
Slice: PHASE-1 / P1-S1 / P1-S1-D5
Status: authoring complete; validation and independent review pending
Role: non-normative implementation prework record

本記録は [application Event AST 規範契約](../spec/minimum-teai-integration-contract.md#13-application-enterpriseevent-json-ast-codec)
と [設計境界](../design/minimum-teai-integration-boundaries.md#application-enterpriseevent-ast-境界)
に対応する。進捗と closure basis は [Phase 1 ledger](../phase/phase-1.md) に従う。

## Authored scope

`EnterpriseEventJson` の typeIdentity/encode/decode と閉じた六 case の
`EnterpriseEventJsonRejection` を authored した。root は schemaVersion/sourceIdentity/eventId/
eventType/occurredAt/payload/provenance の七 field、payload は documentId/documentRevision、
provenance は identity/revision の閉じた object とする。正確な FileArrived discriminator
だけを受理し、全 field を必須とし、追加 key、alias、default、coercion を拒否する。
AST encode は宣言した insertion order、decode は member permutation から独立する。
JSON bytes/text parser と重複 textual member の保証は追加していない。

全非 temporal string は空、whitespace、Unicode、escaping を含め変更しない。
occurredAt は Instant.toString/Instant.parse により正確な Instant と nanosecond precision を
保持し、入力 lexeme は保持しない。固定 epoch、Instant.MIN/MAX と非 canonical な
zero-fraction lexeme の authored scenario を持つ。clock/default timezone/独自 format policy は
使わず、DateTimeParseException だけを codec 境界で InvalidOccurredAt(path, actual) に変換する。
exact actual input を保持し、exception message/cause/Throwable を domain 値に含めない。

拒否順序は root object → 全必須 root key → sorted extras → schema/source/event strings →
既知 discriminator → timestamp string/parse → payload 全検査 → provenance 全検査とする。
各 nested object は object → 第一必須 key → 第二必須 key → sorted extras → 第一 string →
第二 string の順。Null は存在する不正な型であり MissingField にはしない。
ObjectRequired/MissingField/UnknownFields/StringRequired/UnknownEventType/InvalidOccurredAt
の path と実際の names/text を exact value として保持する。

[EnterpriseEventJsonSpec](../../src/test/scala/org/simplemodeling/textus/enterpriseapplicationintegration/domain/EnterpriseEventJsonSpec.scala)
に独立 complete AST fixture、full Event/key equality、全拒否語彙と同時 defect の first-error
order、独立 domain validation の scenario を authored した。full field/Instant roundtrip、
独立した root/payload/provenance permutation、guaranteed-invalid timestamp、四 nested field と
五 wrong type の四 property は各最低100 successful cases に設定した。
各 scenario と outer/inner property trial の setup/action/expectation に Given/When/Then を置いた。
validation と独立 review は pending であり、この記録は実行成功の証拠ではない。

## Structural, configured and runtime boundaries

既存 Circe core 0.14.6 を再利用し、build/dependency と既存 domain program は変更しない。
decode は RULE の encoded/schema conversion allowance に従う Either を返し、meaning を
検証しない。未知 schema と空 identity の構造値も保持し、後続で既存 ValidatedEvent.validate
に独立した ConfiguredEventScope を渡す。提出 source/document から期待構成や authority を
選ばない。framework/runtime failure は Consequence/Conclusion の責務のまま維持する。

本 Slice は AC-03 の application AST 部分対応だけである。Binding/DeliveryAttempt codec、
receipt、start、inspection、managed Job/Workflow/provider の stand-in は追加していない。
actual CNCF/Cozy artifact、generated ABI/provider、受領/store と runtime proof、authority、
同一 WorkflowInstance resume は未証明。P1-04..12、P1-S1 closure と Phase acceptance は開いたままである。
