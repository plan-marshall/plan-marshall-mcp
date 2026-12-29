# AGENTS.md

Guidance for coding agents working in this repository.

## Project

plan-marshall-mcp (PM-MCP) is a local MCP server that takes over the process logic of plan-marshall
through a hypermedia-driven workflow: the server drives plans and epics, and harness processes are
supervised workers of configured roles (the harness as worker). This repository holds the daemon assembly
`pm-mcp-server` (the daemon `pm-mcpd`), the end-to-end tests `pm-e2e` and the conformance harness
`pm-conformance`. The client contract `pm-api` and the client binaries live in `plan-marshall/pm-mcp-clients`,
the plain-Java engine (`pm-core`, `pm-workflow`, `pm-runtime`, the provider modules) in `plan-marshall/pm-mcp-core`;
this repository resolves both from the organisation's registry.

The specifications are the target, and much of it is not built yet: the core MCP tools of `pm-mcp-server` still
answer as stubs (`CoreTools`). What is open is tracked in `doc/plans/README.adoc`.

Read `../plan-marshall-documentation/doc/developer/project-setup.adoc` before starting work. It is the reference for the
repositories and their checkouts, building, work packages, and the way of a change from a branch to `main`; this file
holds only what is specific to this repository.

## Documentation

Every document of the project lives in `plan-marshall/plan-marshall-documentation` (check it out beside this
repository), not here: requirements, specifications, implementation watch, roadmap, and the concept, developer and
user documentation. Its `AGENTS.md` states where a document goes and how links are written. This repository keeps
`README.md`, this file and the work packages in `doc/plans/`; every other `doc/…` path below is a path in the
documentation repository. The specifications of the engine live beside its code in `plan-marshall/pm-mcp-core`.

Every concrete implementation follows the project skill `traced-implementation`, which lives in the documentation
repository with `doc-review` (`.claude/skills/` there; the skills of the same name here only point to them). The plan
that implements a change updates the documents as part of its own work: beside the code pull request here it opens the
documentation pull request there, and merges it itself, without a separate approval, once the code is on `main` here.
Neither pull request has to name the other.

A reference from code or from this file to a document is its path in the documentation repository
(`doc/specification/…`) or an absolute link
`https://github.com/plan-marshall/plan-marshall-documentation/blob/main/doc/<path>`.

## Modules

The only listing of the modules, their dependencies and the specification each implements is
`doc/specification/module-structure.adoc`; name modules from there and never repeat the listing elsewhere.

- Every module gets minimal real code and tests, never an empty shell.
- A class that needs no Quarkus, CDI, Vert.x or MCP type does not belong in `pm-mcp-server`; model-facing content
  (workflow units, roles, skills, bundles) belongs nowhere else.

## Build

Build and test through Maven and JUnit with the wrapper `./mvnw`; never run `javac` directly or write ad-hoc verifier
classes.

- Compile: `./mvnw compile`
- Quality gate: `./mvnw verify -Ppre-commit` (rewrites files: licence headers, OpenRewrite recipes, import order;
  review every resulting diff and commit it, then run the full verify again)
- Full verify: `./mvnw verify`
- Coverage: `./mvnw verify -Pcoverage`
- Tests of one module: `./mvnw test -pl <module-path> -am`
- Integration tests: `./mvnw verify -Pintegration-tests`
- Native binaries and their integration tests: `./mvnw verify -Pnative,integration-tests` with `GRAALVM_HOME` and
  `JAVA_HOME` set to a GraalVM or Mandrel installation, 25.0.4 or later (Quarkus refuses older ones)
- `NativeCorpusIT` of `pm-e2e` (part of the native run; skipped with its reason when no native build exists) compares
  the resources the native build embeds with the files of the `pm-corpus` JAR and the item schema of `pm-core`; a file
  of the corpus that `quarkus.native.resources.includes` leaves out fails it.
- The native layout of `pm-e2e` takes `pm-mcp`, `pm-operator` and `pm-exec` as native binaries from a checkout of
  `pm-mcp-clients` beside this repository (`../pm-mcp-clients`, or `-Dpm.clients.checkout=<path>`), built there with
  `./mvnw verify -Pnative`. Without them the native layout is skipped and the build prints
  `pm-e2e: native layout skipped: …`; a native run that prints that line has not tested the release layout. The JVM
  layout needs no checkout, and the check `integration-tests` runs it on every pull request.
- Conformance harness: `./mvnw verify -Pconformance`. `pm-conformance` is a module of the build with the profile
  `conformance` only, so no other build or pull request check runs it. Never add it to the modules of the root POM,
  and never activate the profile by default or from another profile.
- The enforcer executions of the root POM keep `pm-e2e` and `pm-conformance` away from the classes of
  `pm-mcp-server`; `BuildGuardsIT` of `pm-mcp-server` proves each with a fixture project below `src/guard-controls`.
- `.mvn/settings.xml` lists the organisation registry before Maven Central, and `.mvn/maven.config` switches on
  Maven's group id filter (`.mvn/rrf/`), which lets the registry be asked for `de.planmarshall` only. The parent POM
  checks both in every build; never reorder the repositories or widen the filter.
- The registry token is the server `plan-marshall` of `~/.m2/settings.xml` (`../plan-marshall-documentation/doc/developer/registry-setup.adoc`).
- The Java level is set once, as the compiler release (25) in the parent POM `pm-mcp-parent`.
- The compiler runs with `failOnWarning`: fix deprecations and warnings, don't suppress them.

## Dependencies and Versions

- `pm-api`, `pm-exec`, `pm-relay`, `pm-operator` and `pm-web-app` come from `pm-mcp-clients`, and `pm-core`,
  `pm-runtime`, `pm-corpus` and the provider modules from `pm-mcp-core`, as `SNAPSHOT` versions, each repository named
  by one property in the root `pom.xml` (`version.pm-mcp-clients`, `version.pm-mcp-core`). A change to one of them is a
  pull request in its repository, and its merge deploys the `SNAPSHOT` this repository builds against; a local build
  takes the latest `SNAPSHOT` from the registry (or from `~/.m2` after `./mvnw install` in a checkout of that
  repository).
- The parent `de.planmarshall:pm-mcp-parent` inherits from `de.cuioss:cui-quarkus-parent`, which supplies Quarkus
  (`version.quarkus`), cui-http and cui-java-tools; never declare `version.quarkus` here. The managed third-party
  versions and the plugin management live in the parent, so a change there is a release of the parent. The root
  `pom.xml` manages the modules of this repository only.
- Never add a dependency or a plugin without asking the user first.
- Pre-1.0: no deprecation cycles, no backward-compatibility shims.

## Code Standards

- Java 25, Lombok (`@UtilityClass`, `@Value`, `@Builder`), prefer records, `var` for obvious types, final fields,
  package-private over public where possible.
- No `module-info.java` in Quarkus modules; set `maven.jar.plugin.automatic.module.name` instead.
- Every package has a `package-info.java` with Javadoc; every public type is documented.
- CDI: constructor injection, `@ApplicationScoped` by default.
- Never catch or throw generic `Exception`/`RuntimeException` in production code.

### Logging

- `private static final CuiLogger LOGGER = new CuiLogger(X.class);` (cui-java-tools). No slf4j, log4j,
  `System.out`/`System.err`.
- `%s` placeholders only; exception first.
- INFO/WARN/ERROR messages are `LogRecord` constants. The records `pm-mcp-server` logs live in `RuntimeLogMessages`
  of `pm-runtime` in `pm-mcp-core` (prefix `PM_RUNTIME`, ranges INFO 001-099, WARN 100-199, ERROR 200-299), each marked
  "Used by the assembly `pm-mcp-server`", until the assembly takes them over (pm-mcp-core ADR 005); they are listed in
  `doc/LogMessages.adoc` of `pm-mcp-core`.

### Testing

- JUnit 5 only (`@DisplayName`, `@Nested`, AAA, `@ParameterizedTest` for 3+ variants). Forbidden: Mockito,
  PowerMock, Hamcrest.
- MCP tools are tested with `@QuarkusTest` + `McpAssured`. The daemon listens only on its Unix socket; tests give it a
  short `PM_MCP_BASE` (the socket path must fit `sun_path`).
- OS-specific behaviour (Landlock, Secret Service, Keychain) is tested with `@EnabledOnOs`; verification ITs write
  their measured figures to `target/verification-results/<item>.json`.
- Test data: cui-test-generator; log assertions: cui-test-juli-logger (`@EnableTestLogger`).
- Minimum 80% instruction and branch coverage per module. A local `-Pcoverage` run enforces it through the JaCoCo
  `check` of the parent's profile. CI never runs that check: its bar is the SonarCloud quality gate on new code.
- Keep a `@QuarkusMain` entry point thin and unit-test its logic in separate classes.
- Behaviour of the packaged binaries belongs in `*IT` tests (run with `-Pintegration-tests`, natively with
  `-Pnative`), not in unit tests. A test that needs a job token, a device secret or a probe tool gets it from test
  scope (`TestRegistries`, `ProbeTools` in `pm-mcp-server`), never from production code.

## Publishing Only to the Organisation's Registry

The product is proprietary. Its artifacts go to the GitHub Packages registry of the organisation `plan-marshall` and
nowhere else, never to Maven Central or another public registry. The parent POM carries that target
(`https://maven.pkg.github.com/plan-marshall/${pm.repository}`), pins it against a target on the command line, keeps
the Maven Central publishing of the cui parent out of the build, and fails the build for any other target. This
repository deploys nothing yet: there is no release workflow, snapshot deploy is off (`.github/project.yml`), the CI
build receives no Sonatype or GPG credentials, and the root `pom.xml` skips `maven-deploy-plugin`. Never re-enable any
of these, never weaken the guards of the parent, and never add a deployment target other than the organisation's
registry, without the user's explicit decision.

## Work Packages

The work of this repository is planned as work packages in `doc/plans/` (index `doc/plans/README.adoc`). How work
packages are planned, when one is ready, what its file holds and what happens when it is done is stated only in
`../plan-marshall-documentation/doc/developer/project-setup.adoc` (_Planning the Work_).

## Git Workflow

The way from a branch to `main` is in `../plan-marshall-documentation/doc/developer/project-setup.adoc` (_From a Branch
to `main`_). The hard rules:

- `main` is protected by rulesets and the merge queue; nobody pushes to `main`.
- A run of `/plan-marshall` or of the runbook lane merges its own pull request once the process's gates hold (the
  reviews handled, the build and Sonar green); it needs no further word of the user. Outside those runs, do not
  merge without the user's word. Do not enable auto-merge unless explicitly instructed.
- Commits end with `Co-Authored-By: plan-marshall <noreply@cuioss.de>`.
- If you are uncertain whether a review comment is valid, ask the user before acting.

## CI

Reusable workflows from `cuioss/cuioss-organization`, pinned by full SHA with a version comment; configuration in
`.github/project.yml`, review bot configuration in `.coderabbit.yaml`. The required checks are those of the ruleset
`main-branch-protection`, their only authoritative list
(`gh api repos/plan-marshall/plan-marshall-mcp/rulesets`, then the ruleset's id).

The workflow `Native Build` (`.github/workflows/native-build.yml`) is the repository's own: it builds `pm-mcpd` with
`-Pnative` on Linux (Mandrel 25) and runs the integration tests of `pm-mcp-server` and `pm-e2e` on the binary. It runs
on every push to `main`, weekly and by hand (`gh workflow run native-build.yml`). It is not a required check and not
in the merge queue, because the build is long. Its result is the check `Native Build / native` on the commit it built,
and its reports are the artifact `native-build-reports`.

## Temporary Files

Use `.plan/temp/` for all temporary and generated files.
