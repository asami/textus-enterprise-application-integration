# Repository rules

These repository-specific rules supplement the shared RULE.md and do not change the Phase 1 acceptance contract.

## Artifact dependencies and checkout independence

- External project libraries MUST be declared by artifact coordinates and an explicit version in `libraryDependencies`, with transitive dependencies resolved by the normal SBT resolver.
- A consumer build MUST NOT depend on the physical placement of another checkout. Parent/sibling checkout paths, another project's `target`, classes, packaged jars, and runtime-classpath export files MUST NOT be imported into the consumer classpath.
- The same prohibition applies to absolute paths, relative paths, custom path resolvers, symlink aliases, and copying sibling outputs as a replacement dependency mechanism.
- Development SNAPSHOT artifacts MUST be supplied by the producer's normal `publishLocal` at its development coordinate and consumed through ordinary artifact resolution. Consumers MUST NOT synthesize POM/Ivy metadata or manually insert artifacts into dependency caches.
- A SNAPSHOT version label is mutable. Selected coordinates, actual resolved artifacts and dependency metadata, producer build/source evidence, and genuine generated ABI evidence MUST be recorded separately. A new artifact publication requires consumer revalidation; the label alone does not establish an unchanged or fully validated dependency.
- Repository-local genuine generated sources may remain under this repository's `target`. They do not permit reading another project's generated outputs at build time.
- These dependency rules do not waive executable specifications, managed Job/Workflow execution proof, independent reviews, or Phase closure requirements.

## EAI 1.0.0 lint toolchain exception

For this repository's 1.0.0 release only, the user approved retaining
Scalameta 4.9.3 and sbt-scalafix 0.12.1 to consume the published
`org.simplemodeling:scala-lint-rules_2.13:0.1.0` binary and host sources.
These two versions are the complete exception to the latest-stable dependency
requirement in CNCF Phase 127. The exception does not extend to later EAI
releases or other dependencies, projects, lint rules, tests or review gates.

The explicit decision was: 「今回のEAIに限り、互換性のため必要な2件まで例外を認めて公開する」.
Authority: `codex-message:01a0faac-328b-7830-931f-8c316b4e0904/01a2d0a4-68fa-7003-8d55-500ecb81c13a`,
answering question `call_ca56072526a849e1918acae1fc726552` on January 1, 2027.
Actual FixCheck, candidate validation, independent review, immutable publication
and public readback remain required.
