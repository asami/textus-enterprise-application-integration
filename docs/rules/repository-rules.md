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
