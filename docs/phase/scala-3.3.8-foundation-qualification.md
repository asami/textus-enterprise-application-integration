# Scala 3.3.8 foundation qualification

status=in-progress
updated_at=2026-12-28
owner=textus-enterprise-application-integration

EAI has completed consumer qualification of the CNCF 0.5.11-SNAPSHOT candidate on Scala 3.3.8 before the Scala 3.9 migration. Qualification of the published CNCF 0.5.11 and Cozy 0.3.9 release set is in progress. The prior development qualification and its evidence remain below.

## Prior candidate build inputs

| Input | Declared version | Artifact evidence |
| --- | --- | --- |
| Scala | `3.3.8` | EAI build and CNCF POM |
| SBT | `1.12.6` | SBT version declared by the sbt-cozy release POM |
| Cozy | `org.simplemodeling:cozy_2.12:0.3.8` | Published release. Its POM selects `org.simplemodeling:simplemodeler_2.12:1.1.31`. |
| sbt-cozy | `org.goldenport:sbt-cozy_2.12_1.0:0.1.19` | Published release. |
| CNCF | `org.goldenport:goldenport-cncf_3:0.5.11-SNAPSHOT` | Producer `publishLocal` registered the candidate from base `0fdd44e0420ca6b26100604ca392ae1613278a0e` and the 28-file qualification delta. The receipt identifies the JAR by SHA-256 `2c1721aa5d3fe88cc823cdb3c63b3cf7efc87d63964cfacf8c415825238cba17`. |
| CNCF library dependencies | `org.goldenport:goldenport-core_3:0.4.3`, `org.simplemodeling:simplemodeling-model_3:0.2.3`, `org.goldenport:cncf-collaborator-api:0.2.0` | The candidate POM declares these exact versions. The producer compared the resolved Model JAR with the release and recorded SHA-256 `c99f25615115c84751a003f3fc0b83daf42c83885b97ebcfcff44c2c983e7651`. |

The development CAR declares `0.5.11-SNAPSHOT` as its exact CNCF compatibility and test target. EAI consumes the artifact through standard local Ivy resolution. The producer handoff and publication receipt are retained under `eai-cncf0511-model023-connection/producer-handoff.md` and `eai-cncf0511-model023-connection/producer-eai-local-publication-artifacts.json` in the task record. Each publication at that coordinate requires a new comparison of the resolved artifacts to the receipt. [Cozy Maven metadata](https://www.simplemodeling.org/repository/maven/org/simplemodeling/cozy_2.12/maven-metadata.xml) · [sbt-cozy Maven metadata](https://www.simplemodeling.org/repository/maven/org/goldenport/sbt-cozy_2.12_1.0/maven-metadata.xml)

## Stage 1 — Prior development qualification

Stage Status:
- Current status: `DONE`
- Owner: `textus-enterprise-application-integration`
- Update rule: Update the checklist against retained native results and independent review. Mark the stage done when all four items are complete.

Native compile invokes Cozy generation from the checked-in CML after clearing its managed Scala output and path manifest. The test build requests the CAR from `cozyBuildCar` for [CarLoadIntegrationSpec](../../src/test/scala/org/simplemodeling/textus/enterpriseapplicationintegration/CarLoadIntegrationSpec.scala), which checks the five MailExtraction operations through CNCF's local file repository. Existing specifications cover synthetic Gmail responses, controlled TKL MaterialDelivery and Workflow/Continuation.

The prior CAR's `tested` declaration for CNCF `0.5.6-SNAPSHOT` carried forward the baseline runtime qualification from tree `dbb0f20709d4d8e19cfe2b4a095c5983f4f374d4`. Tree `ba32c947f07d797528335a71da6d4992c42c0f3e` added Cozy 0.3.8 generation and ordinary CAR loading. [Baseline validation results](commons-delivery-plan.md#owner-status-ledger)

The native receipts report successful compile, full test, shared Scala lint FixCheck and focused test. Full test passed 338 tests in 16 suites, including CAR creation through the project build and ordinary local repository loading; focused testing passed 73 tests in six suites covering controlled Gmail extraction, MaterialDelivery and Workflow/Continuation. The resolved application dependencies include CNCF `0.5.6-SNAPSHOT`, core `0.4.3-SNAPSHOT`, model `0.2.2-SNAPSHOT`, collaborator API `0.2.0` and Scala library `3.3.8`. Generation provenance records CML input, Cozy `0.3.8`, SimpleModeler `1.1.31`, generator-side model `0.2.2` and 31 generated files. Lint uses sbt-scalafix `0.12.1`, Config `1.4.3`, Scalameta `4.9.3`, and both binary and sources of `org.simplemodeling:scala-lint-rules_2.13:0.1.0-SNAPSHOT`.

The full test proves packaging and loading by the project-declared path, but the exact digest of the bytes loaded was not retained. A later focused build recreated the CAR before its digest was observed; that observation does not identify the full-test bytes. Independent review found two documentation issues, which were corrected. All four native checks then passed on tree `a444326be7630c0e7242b54d8ec40a5f529343d8`, and independent re-review accepted that tree with no findings. Native Task `800734eb7eac8bfe7833b778988f58ba` completed validation, integrated review and local commit `402420b206b097d8f0a98f394fd480f37f6efacb`. This completes the four-item development checklist; formal-release prerequisites and connected CD-EAI acceptance remain open. Evidence is retained under `eai-scala338-foundation-qualification/qualification-evidence-01.json`, `review-02-result.json` and `advance-review-02/response.json` within the same task record.

- [x] Retain exact resolved dependencies, fresh generation provenance and successful native compile.
- [x] Retain full and focused test results covering the existing controlled Gmail extraction, TKL Material registration and Workflow/Continuation suites.
- [x] Retain mandatory Scala lint results, the generated CAR identity and its successful ordinary load result.
- [x] Obtain independent review against the validated source.

## Stage 2 — CNCF 0.5.11-SNAPSHOT consumer qualification

Stage Status:
- Current status: `DONE`
- Owner: `textus-enterprise-application-integration`
- Update rule: Close the stage after the candidate evidence, independent review and local integration commit cover the checklist.

The native Gmail specification composes the EAI acquisition pipeline with `GoogleGmailRead` in a CNCF unit of work and uses a synthetic HTTP driver. The CAR specification independently loads the packaged EAI component through the ordinary file repository and reports the archive and actual runtime JAR digests. The controlled TKL Material registration and Workflow/Continuation suites retain their own regression coverage. [Gmail specification](../../src/test/scala/org/simplemodeling/textus/enterpriseapplicationintegration/GmailMaterialAcquisitionSpec.scala) · [CAR specification](../../src/test/scala/org/simplemodeling/textus/enterpriseapplicationintegration/CarLoadIntegrationSpec.scala)

Cozy 0.3.8 generation internally uses Model 0.2.2; EAI compile, test and runtime resolve the published Model 0.2.3.

Native receipt 56 records successful compile, full test, Scala lint FixCheck and focused test on tree `bbc4d598d5a7e4d115cd3b51f68c91a138046979`. The focused check ran 76 tests in six suites. The retained XML contains 341 tests in 16 suites with no failures or errors; six reports were refreshed by focused testing, so this is a cumulative tally. Independent re-review accepted the fixture-isolation repair with no remaining findings. Native local commit `084ab43c46a66bdeabfb58b6bea3f555816dbff0` contains that tree. DeliveryAcceptance accepted all four adopted conditions, and the destination reached `ReturnReady`; requester adoption remains separate. Evidence is retained under `eai-cncf0511-model023-connection/qualification-evidence-02.json`, `review-02-result.json`, `delivery-01-result.json` and `advance-return-01/response.json` in the task record.

The exact loaded CAR is identified in `validation-attempt-04-observations/car-observations/car-load-2808965447196438043.txt` under that record. Synthetic Gmail covers eligible-original retrieval, foreign-mailbox rejection before content retrieval and provider 403 rejection. The new cases exercise native Gmail unit-of-work composition separately from CAR discovery; they do not execute the packaged MailExtraction action or its production factory account-admission branch. Real accounts, mail and connected delivery acceptance are outside this qualification.

- [x] Match the CNCF, Model and Core artifacts on the compile, test and runtime classpaths to the producer and release evidence.
- [x] Retain clean Cozy generation, compile, full and focused regression results, and Scala lint FixCheck results.
- [x] Identify the exact CAR at ordinary load and retain synthetic managed Gmail success and denial results.
- [x] Obtain independent review of the validated source and record the local commit.

## Stage 3 — Published foundation consumer qualification

Stage Status:
- Current status: `in-progress`
- Owner: `textus-enterprise-application-integration`
- Update rule: Close the stage only after the checklist is supported by retained results, independent review and the local commit.

The selected release set is Scala `3.3.8`, CNCF `0.5.11`, Cozy `0.3.9`, Model `0.2.3` and Core `0.4.3`. The published CNCF POM declares the selected Scala, Model and Core versions; the published Cozy POM selects SimpleModeler `1.1.32` for generation. EAI does not declare SimpleModeler as an application dependency. The CAR runtime metadata selects CNCF `0.5.11` as the intended test target; the declaration itself is not evidence of a successful test. Actual resolution, generation provenance and the loaded CAR identity still require observation.

The initial native compile attempt stopped at Cozy's `UnregisteredPairAfterCatalogRefresh` acceptance diagnostic, before Scala generation and compilation. Its refreshed catalog did not register the CNCF `0.5.11` and Cozy `0.3.9` generation pair. The retained diagnostic is `eai-scala338-published-foundation/failed-generation-01.out` in the task record.

An ordinary GET on 2026-12-28 subsequently observed the [official Cozy runtime catalog](https://www.simplemodeling.org/repository/cozy/runtime-catalog.yaml) registering the pair: Cozy `0.3.9` is active and stable, with module `org.simplemodeling:cozy_2.12:0.3.9`, Scala binary version `2.12`, and `0.5.11` in `cncfVersions`. The observation and catalog are retained under `eai-scala338-published-foundation/resume-01/` in the task record. This resolves the catalog registration prerequisite, but does not establish successful generation. Full and focused tests, lint, CAR generation and ordinary CAR loading remain pending for this release set. The local qualification commit and GitHub push remain held until the required validation, including the full test, passes on the candidate. Formal artifact publication and distribution remain Mini operations.

- [ ] Retain actual release artifact origins and identities, clean generation provenance and successful compile.
- [ ] Retain the full test results before focused reports overwrite them, and pass focused Gmail, TKL MaterialDelivery and Workflow regressions and Scala lint FixCheck.
- [ ] Identify the exact generated CAR at ordinary load and retain synthetic Gmail success, mailbox rejection and provider rejection results.
- [ ] Obtain independent review and record the validated local commit.

The producer full test of the earlier snapshot candidate recorded five failures in CAR discovery, storage initialization and AiRunner SPI selection; that historical observation does not establish the result for the published release. The lint rules binary and sources remain snapshot inputs, so reproducible lint inputs remain a formal-release concern. Normal GitHub synchronization requires a passing full test on the actual candidate; publication and distribution are reserved for the Mini host. Connected evidence and owner adoption continue under [CD-EAI](commons-delivery-plan.md#stage-2--connected-delivery-acceptance).
