# Scala 3.3.8 foundation qualification

status=in-progress
updated_at=2026-12-28
owner=textus-enterprise-application-integration

EAI has completed development qualification of its Scala 3.3.8 candidate before the Scala 3.9 migration. The development build selects the Cozy and sbt-cozy releases and retains the existing CNCF candidate that supplies managed Gmail. Formal release qualification remains open and depends on a compatible immutable CNCF artifact with the same managed Gmail contract and the immutable dependencies listed below.

## Development build inputs

| Input | Declared version | Artifact evidence |
| --- | --- | --- |
| Scala | `3.3.8` | EAI build and CNCF POM |
| SBT | `1.12.6` | SBT version declared by the sbt-cozy release POM |
| Cozy | `org.simplemodeling:cozy_2.12:0.3.8` | Published release. Its POM selects `org.simplemodeling:simplemodeler_2.12:1.1.31`. |
| sbt-cozy | `org.goldenport:sbt-cozy_2.12_1.0:0.1.19` | Published release. |
| CNCF | `org.goldenport:goldenport-cncf_3:0.5.6-SNAPSHOT` | Local artifact supplied at the development coordinate from producer commit `7ecca90c143ccbccb548d5e62b3b6b34814db02d`. |
| CNCF library dependencies | `org.goldenport:goldenport-core_3:0.4.3-SNAPSHOT`, `org.simplemodeling:simplemodeling-model_3:0.2.2-SNAPSHOT`, `org.goldenport:cncf-collaborator-api:0.2.0` | Exact versions declared in the selected CNCF candidate's POM. |

The retained task evidence `eai-scala338-foundation-qualification/artifact-selection.json` identifies the files inspected during selection. The candidate validation evidence records resolved artifacts and generation provenance in `eai-scala338-foundation-qualification/qualification-evidence-01.json`. [Cozy Maven metadata](https://www.simplemodeling.org/repository/maven/org/simplemodeling/cozy_2.12/maven-metadata.xml) · [sbt-cozy Maven metadata](https://www.simplemodeling.org/repository/maven/org/goldenport/sbt-cozy_2.12_1.0/maven-metadata.xml)

The observed CNCF `0.5.10` release and local `0.5.10-SNAPSHOT` omit `org.goldenport.cncf.oauth.GoogleGmailRead`. The producer source at `af95c83dbc2815c5d2c474aa00aad3fdeeb6bce5` declares `0.5.11-SNAPSHOT` and also lacks the API. No normally resolved `0.5.11-SNAPSHOT` artifact was found. The managed Gmail program requires the CNCF read-only authorization and bounded Gmail operations supplied by the retained candidate. The development CAR declares only that exact runtime in its compatibility range. [CNCF Maven metadata](https://www.simplemodeling.org/repository/maven/org/goldenport/goldenport-cncf_3/maven-metadata.xml)

## Stage 1 — Development qualification

Stage Status:
- Current status: `DONE`
- Owner: `textus-enterprise-application-integration`
- Update rule: Update the checklist against retained native results and independent review. Mark the stage done when all four items are complete.

Native compile invokes Cozy generation from the checked-in CML after clearing its managed Scala output and path manifest. The test build requests the CAR from `cozyBuildCar` for [CarLoadIntegrationSpec](../../src/test/scala/org/simplemodeling/textus/enterpriseapplicationintegration/CarLoadIntegrationSpec.scala), which checks the five MailExtraction operations through CNCF's local file repository. Existing specifications cover synthetic Gmail responses, controlled TKL MaterialDelivery and Workflow/Continuation.

The CAR's `tested` declaration for CNCF `0.5.6-SNAPSHOT` carries forward the baseline runtime qualification from tree `dbb0f20709d4d8e19cfe2b4a095c5983f4f374d4`. The fresh checks below cover Cozy 0.3.8 generation, the new CAR and its ordinary load. They apply to candidate tree `ba32c947f07d797528335a71da6d4992c42c0f3e`, before this documentation repair. [Baseline validation results](commons-delivery-plan.md#owner-status-ledger)

The native receipts report successful compile, full test, shared Scala lint FixCheck and focused test. Full test passed 338 tests in 16 suites, including CAR creation through the project build and ordinary local repository loading; focused testing passed 73 tests in six suites covering controlled Gmail extraction, MaterialDelivery and Workflow/Continuation. The resolved application dependencies include CNCF `0.5.6-SNAPSHOT`, core `0.4.3-SNAPSHOT`, model `0.2.2-SNAPSHOT`, collaborator API `0.2.0` and Scala library `3.3.8`. Generation provenance records CML input, Cozy `0.3.8`, SimpleModeler `1.1.31`, generator-side model `0.2.2` and 31 generated files. Lint uses sbt-scalafix `0.12.1`, Config `1.4.3`, Scalameta `4.9.3`, and both binary and sources of `org.simplemodeling:scala-lint-rules_2.13:0.1.0-SNAPSHOT`.

The full test proves packaging and loading by the project-declared path, but the exact digest of the bytes loaded was not retained. A later focused build recreated the CAR before its digest was observed; that observation does not identify the full-test bytes. Independent review found two documentation issues, which were corrected. All four native checks then passed on tree `a444326be7630c0e7242b54d8ec40a5f529343d8`, and independent re-review accepted that tree with no findings. Native Task `800734eb7eac8bfe7833b778988f58ba` completed validation, integrated review and local commit `402420b206b097d8f0a98f394fd480f37f6efacb`. This completes the four-item development checklist; formal-release prerequisites and connected CD-EAI acceptance remain open. Evidence is retained under `eai-scala338-foundation-qualification/qualification-evidence-01.json`, `review-02-result.json` and `advance-review-02/response.json` within the same task record.

- [x] Retain exact resolved dependencies, fresh generation provenance and successful native compile.
- [x] Retain full and focused test results covering the existing controlled Gmail extraction, TKL Material registration and Workflow/Continuation suites.
- [x] Retain mandatory Scala lint results, the generated CAR identity and its successful ordinary load result.
- [x] Obtain independent review against the validated source.

## Formal-release prerequisites

CNCF needs to integrate the managed Gmail read operations and their OAuth authorization and execution support from `7ecca90c143ccbccb548d5e62b3b6b34814db02d` into the maintained Scala 3.3.8 producer line. The CNCF owner must verify the read-only scope, account authorization and bounded-response behavior and supply an immutable artifact that includes the API. Formal release also requires identifying and qualifying immutable, Scala 3.3.8-compatible coordinates for `org.goldenport:goldenport-core_3` and `org.simplemodeling:simplemodeling-model_3` to replace the resolved snapshots. Their compatible release versions are not yet established by this evidence. The lint rules binary and sources are also snapshot inputs; identify immutable reproducible lint inputs. Cozy release generation requires evidence for the exact immutable CNCF/Cozy and dependency set.

After the compatible releases are available, align SBT, project metadata, generation and CAR runtime coordinates with the resolved artifacts. Repeat clean generation, compile, full and focused tests, lint, CAR creation and ordinary loading against that release set. Connected evidence and owner adoption continue under [CD-EAI](commons-delivery-plan.md#stage-2--connected-delivery-acceptance).
