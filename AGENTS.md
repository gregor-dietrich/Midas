# Midas Project

This project is a modern web application consisting of a REST API backend and a
Vaadin frontend, built using **Quarkus 3** and **Java 25**.

## Project Overview

- **Architecture**:
  - **`midas-api`**: Backend REST API service.
  - **`midas-gui`**: Frontend web application using Vaadin Flow.
- **Build System**: Maven (multi-module) with a root `Makefile` orchestrating
  the workflow. The quality gates and framework baselines come from devkit's
  parent POMs: the root `pom.xml` inherits `devkit-quarkus-parent` (which
  `midas-api` inherits through the root), and `midas-gui/pom.xml` inherits
  `devkit-vaadin-parent` directly.

## Building and Running

The project uses a `Makefile` at the root to simplify common tasks. Its shared
targets come from devkit (see Shared configuration below); `make <target>
ONLY=<module>` limits a target to one module, and `make help` lists every
target.

### Prerequisites

- **JDK 25**
- **Python 3.11+** (devkit's build scripts, the project's base-image check and
  the script tests)
- **Node.js 22.22.2+** with npm (devkit's Markdown gate in `make lint` and
  `make format`)
- **pnpm 10.5+**, only for `make audit` (see Security below); the frontend build
  fetches its own
- **curl**, **tar** and **sha256sum** or **shasum** (devkit downloads its
  pinned Maven on the first target that runs Maven, gitleaks and markdownlint on
  the first `make lint`, and osv-scanner and the OSV database for `make audit`,
  which needs network access)
- **ssh-keygen** (OpenSSH 8.1+; `devkitw` verifies the devkit release's
  signature)
- **Docker** (for tests and production deployment)
- **Maven 3.9.9+** only for an IDE import or a bare `mvn` build (`./mvnw`
  downloads its own); the `make` targets run devkit's pinned Maven

### Common Commands

- `make audit`: Check the dependencies against OSV and the NVD (see Security
  below for its needs).
- `make install`: Run `make check`, then `mvn clean install -DskipTests` for
  both modules and the frontend pin check.
- `make build`: Verify environment, package applications, and build Docker
  images.
- `make check-base-images`: Check the Temurin bases the Dockerfiles pin (see
  Docker images below; needs Docker with buildx, `keytool` and network access).
- `make clean`: Clean Maven artifacts, logs, `midas-gui/node_modules` and the
  generated frontend sources.
- `make format`: Fix what markdownlint can in Markdown, then run
  `spotless:apply` to auto-format code for both modules.
- `make gate`: Run the push gate (`make lint-repo test`) and, when it passes on
  a strictly clean tree, record HEAD, so `pre-push` skips it for that commit.
- `make hooks`: Install devkit's git hooks, once per clone and again after
  every devkit bump (`make check` warns while a copy is stale): `pre-commit`
  runs `make lint-repo`, `pre-push` runs `make lint-repo test` unless `make
  gate` passed the HEAD being pushed.
- `make lint`: Run the repository gates (`make lint-repo`), then the quality
  gate plugins (including `spotless:check`) for both modules, the frontend pin
  check and devkit's checks of the compiled classes.
- `make test`: Run the Python tests of the scripts (`make test-scripts`), then
  the full Maven test suite for both modules (requires Docker for API tests),
  the frontend pin check and devkit's checks of the compiled classes.
- `make dev-api`: Start the backend API in Quarkus Dev Mode (port 8080).
- `make dev-gui`: Start the frontend GUI in Quarkus Dev Mode (port 8081).
- `make kill`: Stop this project's Quarkus/Maven JVMs and remove its docker
  compose containers and network (`docker compose down`; volumes are kept).
- `make openapi`: Regenerate the committed OpenAPI contract snapshot
  (`midas-api/openapi.yaml`).
- `make password`: Print the bcrypt hash of a password, for the API demo data
  (`db/demo/R__demo_data.sql`) or the README's break-glass admin reset. It
  prompts, or reads the password from stdin, so it never appears on a command
  line.
- `make regen-lockfile`: Recreate `midas-gui/package.json`, `pnpm-lock.yaml` and
  `pnpm-workspace.yaml` at the pinned Vaadin version, once the build's
  frozen-lockfile install rejects them (see Frontend installs).

## Development Conventions

### Code Quality & Standards

The project enforces very strict quality gates:

- **Repository gates** (devkit's `make lint-repo`, the first stage of `make
  lint`, over the whole repository): `lint-pins` requires every container image
  in workflows, composite actions, compose files and Dockerfiles as
  `<repository>:<tag>@sha256:<digest>` and every workflow action by full commit
  SHA with a `# vX.Y.Z` comment; the `gregordietrich/` namespace `make release`
  publishes to is exempt through `[pins] first-party` in `devkit.toml`, and its
  compose services carry `pull_policy: build`. It does not read `.properties`:
  the Dev Services image in `midas-api`'s `application.properties` is pinned by
  digest alone, since Testcontainers rejects `tag@sha256:`, with its tag in the
  `# renovate:` comment above it, and Renovate bumps it together with compose's
  `db`. Renovate keeps postgres on 18.x: a major is a person's PR, moving both
  pins, `quarkus.datasource.db-version` and the `db` volume's mount path, and
  the existing volume needs `pg_upgrade`. `lint-secrets` runs gitleaks over the
  full history and the staged and unstaged changes to tracked files (untracked
  files are not scanned); a triaged finding goes in `.gitleaksignore` by
  fingerprint. `lint-md` runs markdownlint with devkit's profile (80 columns;
  `LICENSE.md`, verbatim license text, is excluded in `.markdownlintignore`).
  `lint-decisions` skips: there is no `docs/decisions.md`.
- **Formatting**: Spotless with Eclipse Formatter (Google Java Style baseline).
  Use `make format` to auto-fix formatting.
- **Linting**: Spotless (`spotless:check`), Checkstyle (devkit's shared rules
  plus the project's own in `checkstyle-project.xml`; engine pinned via
  `${checkstyle.version}`), PMD (with CPD for duplicate detection).
- **Static Analysis**: SpotBugs (Max effort, Low threshold, with find-sec-bugs
  security detectors), ErrorProne, and NullAway (strict nullability checks).
  The compiler runs with `-Werror` and `-Xlint:all` (minus `classfile`;
  `devkit-vaadin-parent` appends `-Xlint:-serial` and `-Xlint:-this-escape` for
  `midas-gui`), so any javac or ErrorProne warning fails the build.
- **Testing**: JUnit 5, Mockito, AssertJ, and REST Assured; Python `unittest`
  for the scripts (`scripts/tests/`).
- **Coverage**: JaCoCo enforcement. The `report` goal is bound to
  `post-integration-test` so it includes `*IT` coverage; surefire and failsafe
  append to the same `target/jacoco.exec`, and a report generated at `test`
  would silently omit every integration test.
- **Security**: `make audit` checks both modules' Maven dependencies against the
  OSV database, whose findings appear only in its output, then runs OWASP
  dependency-check, with one report in the root `target/`. It fails on every
  finding, whatever its CVSS score. An OSV finding is accepted with a
  `[[java.audit.accepted]]` entry in `devkit.toml` (`package`, `id`, `reason`);
  a false positive only dependency-check reports goes in the root
  `dependency-check-suppression.xml`, pinned to the exact package version. It is
  deliberately not bound to a lifecycle phase, so `make test` does not depend on
  the network, an NVD API key or a clean CVE feed; CI runs it as its own `audit`
  job, which fails on findings, and fails as well when the `NVD_API_KEY` secret
  is unset. It needs `NVD_API_KEY` from the environment or the gitignored
  `.env.build` (not `.env`, which docker-compose reads); without a key it fails
  rather than running slowly (gregor/devkit#11). It also needs pnpm 10.5 or
  later on `PATH`: dependency-check runs `pnpm audit` on `pnpm-lock.yaml`, and
  older releases reject this project's `pnpm-workspace.yaml`. Without network
  access to `github.com` (osv-scanner, on first use) and
  `osv-vulnerabilities.storage.googleapis.com` (the database, on every run) it
  fails before dependency-check runs.
  Accepted risk: CI's audit job installs no frontend package, so
  dependency-check matches none of them against the NVD; only `pnpm audit`
  checks them, against the npm registry's advisories (gregor/devkit#439). Reopen
  it if a vulnerability in a frontend package is found that `pnpm audit` missed,
  or once devkit's audit matches `pnpm-lock.yaml`'s packages.
  License enforcement reads Maven dependencies only, not npm packages. It allows
  only the license names devkit's parent lists, compared exactly; a dependency
  declaring another spelling of an allowed license fails the build until the
  root pom appends its name
  (`<includedLicenses combine.children="append">` in `license-maven-plugin`'s
  `add-third-party` execution).
- **Frontend pins**: devkit's `check_frontend_deps.py` verifies the `@vaadin/*`
  versions in `midas-gui/package.json`, `pnpm-lock.yaml` and
  `pnpm-workspace.yaml` against Vaadin's own version manifest for the pinned
  `${vaadin.version}`, plus any security minimums in `devkit.toml`'s
  `[frontend.min-pins]`, and fails on a `package-lock.json` and on a
  `packageManager` or `devEngines.packageManager` field in `package.json`. It
  checks no other package's version. Runs as part of `make lint`, `make test`
  and `make install`.
- **Minimum release age**: `midas-gui/pnpm-workspace.yaml` sets
  `minimumReleaseAge: 1440` (minutes) and excludes `@vaadin/*`
  (`minimumReleaseAgeExclude`): pnpm installs no version published less than a
  day ago, except `@vaadin/*`, whose versions Vaadin's `overrides` in the same
  file and devkit's frontend pin check hold to the Vaadin release. From a
  registry that sends no publish times, pnpm only warns and skips the check.
  `make regen-lockfile` writes both settings, and Vaadin keeps them instead of
  applying its own default age.
- **Frontend toolchain**: `vaadin.node.version` from `devkit-vaadin-parent`
  (Vaadin's default for the pinned `${vaadin.version}`) is the Node.js every
  frontend build uses: the production profile, the Quarkus build step behind
  `make install`/`make test`, and dev mode. Vaadin downloads it to `~/.vaadin`,
  ignores any `node` on `PATH`, and runs the exact pnpm version its release pins
  through that Node.js's `npx`, so every machine resolves with the same pnpm. A
  `packageManager` field in `midas-gui/package.json` would silently replace that
  version; the frontend pin check refuses one. Both `vaadin.version` and
  `vaadin.node.version` move with a devkit release.
  Accepted risk: nothing here records a checksum of that pnpm, or of the one
  CI's audit job installs. Each comes from the configured npm registry, and
  Vaadin's is the program that enforces the lockfile's hashes and the release
  age. Reopen it if Vaadin or devkit offers a way to verify one.
- **Vaadin's React integration stays off** (`vaadin.react.enable` at `false` in
  `midas-gui/pom.xml`): at its default, `true`, every install brings in React's
  packages and, once a commercial Vaadin component is on the classpath,
  commercially licensed `@vaadin` packages and Highcharts. Accepted risk: no
  gate refuses them; only the lockfile's diff shows one that returns. Add no
  React view and no `ReactAdapterComponent`: a client-side component is a web
  component, such as `balance-chart.ts`. `react` itself stays in
  `pnpm-lock.yaml`, as a peer dependency of two of Vaadin's dev dependencies.
  Set the property only in the pom, never on one command line: a build with the
  other value rewrites the frontend files.
- **Frontend installs use pnpm's frozen lockfile** (`vaadin.ci.build`,
  defaulting to `true` in `devkit-vaadin-parent`): an install takes exactly what
  `pnpm-lock.yaml` records and fails when `package.json` or the `overrides` in
  `pnpm-workspace.yaml` disagree with it, e.g. after a Vaadin bump or an
  `@NpmPackage` change. Vaadin skips the install while `package.json` is
  unchanged: after a change to the lockfile alone, run `make clean` and delete
  `midas-gui/src/main/bundles/*.bundle`, which it leaves. `make build` needs
  neither. To fix a mismatch, delete the `midas-gui/.npmrc` the failed build
  left (the script refuses to run over one, in case it is yours), run `make
  regen-lockfile` and `make lint`, review the diff and commit all three files.
  The script recreates them from scratch: pnpm does not read the npm lockfile
  Vaadin ships, so it resolves every range afresh under the release age, and any
  package can move. Its build already runs the new versions, before that review,
  and any `@vaadin/*` package that no override covers stays unchecked until
  `make lint`. A security minimum goes in an `@NpmPackage` pin plus
  `[frontend.min-pins]`. Dev mode's runtime dev server has no frozen option and
  runs a plain `pnpm install`, which leaves an in-sync lockfile unchanged.
  `pnpm-lock.yaml` records no registry URL, so it does not depend on the
  registries a machine configures.
- **Never set `cleanFrontendFiles` to `false`** in `midas-gui/pom.xml`: a
  production build would leave the `.npmrc` Vaadin writes for pnpm in
  `midas-gui/`, and `make tag` refuses the untracked file, so `make release`
  would fail after the whole build. A failed build leaves that file too, and no
  later build removes it. Delete it: until then `make gate` records no HEAD.

### Shared configuration from devkit

`checkstyle.xml`, `pmd-ruleset.xml`, `eclipse-formatter.xml`, the parent POMs
that configure and activate every Maven gate plugin and pin the gate tools' and
framework versions (`de.vptr.devkit:devkit-parent`, `devkit-quarkus-parent` and
`devkit-vaadin-parent`), the shared Make targets and the scripts behind them
come from devkit, pinned in `devkit.toml` and linked into the checkout as
`.devkit` by `./devkitw`. The root `pom.xml` inherits `devkit-quarkus-parent`
through the link (`<relativePath>.devkit/java/quarkus/pom.xml</relativePath>`),
and `midas-gui/pom.xml` inherits `devkit-vaadin-parent` directly
(`<relativePath>../.devkit/java/vaadin/pom.xml</relativePath>`), restating the
root's shared properties and dependencies it needs. Any `make` target creates
the link; a bare `./mvnw` or an IDE's Maven import fails on a fresh clone
("Non-resolvable parent POM") until it exists. They are not hand-kept copies: a
shared gate changes in devkit, is released there, and is adopted here by
bumping `version` and `commit` in `devkit.toml` together with both poms'
`<parent><version>` (the tag without the `v`); a release whose contract changes
lists its upgrade steps in devkit's README. A release that changed `devkitw`
also needs its copy committed (`cp .devkit/devkitw devkitw`), which
`lint-devkitw` asks for until it is there. `renovate.json` proposes the bump as
one PR covering `devkit.toml`, `pom.xml` and `midas-gui/pom.xml`, so such a PR
needs that commit added; after merging it, run `make hooks` in each clone,
since the hooks are copies a bump does not refresh. Never edit `.devkit/` or
`devkitw` by hand.

The poms keep only the project's own values, as devkit's contract
(`.devkit/docs/contract.md`, "Parent POM") defines them: overrides of the
parent's properties in the root pom (`pmd.extraAssertMethodNames` names the test
helpers PMD counts as assertions), `nullaway.annotated.packages` and JaCoCo's
`<excludes>` in each module, and midas-gui's `vaadin.react.enable` and its
`error-prone.extra.args`, Checkstyle `<sourceDirectories>` and PMD
`<excludeRoots>` that keep its generated sources out of those gates.
Never define one of the parent's `*.version` properties (pass
`-D<name>=<version>` on the command line to try another tool version), and never
redeclare `maven-compiler-plugin`'s `<compilerArgs>` or
`<annotationProcessorPaths>` without `combine.children="append"`: Maven merges a
redeclared list by position and silently drops the inherited `-Werror`, Error
Prone or NullAway. Every target that runs Maven fails on either.

The project-specific gate files stay here: `checkstyle-project.xml` at the root
(the project's own Checkstyle rules, which the parent runs as execution
`project`; its `SuppressionFilter` reuses each module's
`checkstyle-suppressions.xml`), `dependency-check-suppression.xml`,
`spotbugs-exclude.xml` and `checkstyle-suppressions.xml`. The last two share a
common baseline with the `aimathtutor` repository and carry per-module sections.
Deviations are allowed only where they are unavoidable (package names, Vaadin
present or absent, multi-module path resolution) or carry a written reason in
the file itself — never as a convenience. When changing one of these, point out
that `aimathtutor` needs the same change, but never edit that repository unless
explicitly asked to.

You MUST ALWAYS run ALL quality gates AND tests via `make gate` before claiming
you are done and before every push. It runs `make lint-repo test`, which
includes every check of `make lint`. The frontend pin check then reads the files
as the tests left them, and a test that starts Vaadin's dev mode can rewrite
them; CI's `make install` checks the committed ones.
Commit first, then run `make gate` on the clean tree, then push: only a
passing run on a strictly clean tree records HEAD, and `pre-push` skips its own
run of the same gate only for that HEAD, so a run over uncommitted edits is
repeated by the push. If any quality gates or tests fail, fix them in a new
commit and run it again, until a final pass succeeds.

### Design Patterns & Logic

- **API Response**: Standardized JSON error payloads with `status`, `error`, and
  `message`.
- **API Contract**: The API surface is described by OpenAPI, generated from the
  JAX-RS and `@APIResponse` annotations. `midas-api/openapi.yaml` is a committed
  snapshot of that contract and `OpenApiContractTest` fails the build when the
  two diverge. After any change to a resource signature, response status, or
  DTO, run `make openapi` and commit the diff. The contract is also served live
  at `/q/openapi`, with Swagger UI at `/q/swagger-ui` in dev mode. The GUI's
  REST clients and response DTOs are generated from that snapshot at build time
  (openapi-generator in `midas-gui/pom.xml`), so removing or renaming an
  operation, parameter or response field the GUI uses fails its compile. Adding
  a parameter to an operation that already has a path or query parameter does
  not: calls set these by name, on the operation's `XxxRequest`, and one left
  unset still compiles. The `*HttpContractTest`s fail when a call omits a
  parameter they expect, but not over a new query parameter: add it to the
  matching test together with the call. Request DTOs, `AuthClient` and
  `BackendHealthClient` stay hand-written; the generated clients use a request
  DTO by its schema name, so it must keep that name, and only tests that assert
  the sent body check its fields. Client-wide annotations (`@Timeout`,
  `@RegisterClientHeaders`) live in the template
  `midas-gui/src/main/openapi-templates/api.mustache`, and so does each method's
  `@Retry`: only connection failures and timeouts are retried, never an HTTP
  error status, and only for idempotent verbs (`UiConstants.RETRIES_<VERB>`;
  POST and PATCH get none, a verb without a constant fails the compile).
- **Database**: Flyway owns the schema in every profile and Hibernate only
  validates it. A production launch never cleans and refuses a dev or test
  profile (`FlywayCleanGuard`, keyed on LaunchMode, #31), and refuses any
  Hibernate schema-management strategy but `validate` or `none`
  (`SchemaManagementGuard`, #48). Migrations live in
  `midas-api/src/main/resources/db/migration`; a released migration is never
  edited, a new one is added instead (V1 may still change until the first
  release). Flyway refuses a database built from an earlier V1 (checksum
  mismatch) or the pre-Flyway `init.sql` (no schema history): recreate it with
  `docker compose down -v` and never enable `baselineOnMigrate` (it would keep
  the old seeded accounts). Demo accounts live in `db/demo/R__demo_data.sql`,
  loaded in dev/test only; update it in the same change as a migration that
  alters a table it seeds. Production seeds no account: any start that finds the
  `users` table empty creates the admin from `APP_BOOTSTRAP_ADMIN_USERNAME` /
  `APP_BOOTSTRAP_ADMIN_PASSWORD`, or fails fast.
- **Last administrator**: an active administrator is an activated, unbanned user
  whose rank holds every permission (`AdministratorGuard.PERMISSIONS`). Any
  service method that deletes users or changes a user's `activated`, `banned` or
  rank, or a rank's permissions, runs its change inside
  `AdministratorGuard.guard(...)`, so the API answers 422 to a change that
  leaves no active administrator; recovery is the README's break-glass section.
  A user write outside the guard, such as the password change, never sets those
  fields and relies on `UserEntity`'s `@DynamicUpdate` to write only the columns
  it changes, so it never writes back a stale `activated`, `banned` or rank
  (#77).
- **Privilege ceiling**: `user:edit` is not administrator-equivalent.
  - Any service method that creates, changes or deletes a user or a rank takes
    the `currentUsername` and checks `PrivilegeCeiling`, a snapshot of the
    caller's rank, in the change's transaction (inside the guard where it runs
    one).
  - It refuses with 403 a target user or rank that holds a permission the
    caller's rank lacks, and a rank created, edited or given to a user that
    grants one; equal ranks pass. It refuses with 403 a caller it finds banned,
    not activated or gone, since authentication checks those only as a request
    starts (#78).
  - Two deliberate exceptions: self-service on one's own account
    (`/users/me/password`) is not checked, and creating a user at the configured
    default rank skips the grant check (so `user:add` alone can still create
    users). PUT and PATCH refuse the caller's own password with 422, so callers
    change it only through `/users/me/password`, which asks for the current one
    (#95). Another `user:edit` holder within the ceiling can still set it (#99).
  - The overloads without a caller apply no ceiling and are for bootstrap and
    tests only; resources always pass the caller.
  - The same snapshot decides a user change's role-gated fields: without
    `user-rank:edit` the rank, without `admin:view` `banned` and `activated`
    keep their current values (a new user's defaults on create: the default
    rank, not banned, not activated). The service decides them in the change's
    transaction (`PrivilegeCeiling.holds`, inside the guard where it runs one),
    never the resource from the SecurityContext, which would judge the caller by
    roles read outside the transaction and, on a change, write a value read
    there back over a concurrent change (#54).
- **Usernames**: only ASCII letters, digits, `.`, `_` and `-` (`UserDto`),
  stored in lower case (V1 checks it), so two names that differ only in case are
  the same user.
  Every username a client sends, to store it, look it up, sign in or key a
  throttle, goes through `UsernameUtil.normalize`; otherwise each spelling of a
  name would get its own set of password guesses (#82).
- **Pagination**: Normalization of `page`, `size`, and `limit` parameters at
  both GUI and API levels. A GUI lookup that needs the complete list loads it
  with `PaginationParamUtil.fetchAllPages`, whose Javadoc says what the endpoint
  must do, such as sort by a unique key (`created` alone ties).
- **Overlapping loads**: a GUI list, chart or detail page that can be loaded
  again while a load still runs uses `loadLatestAsync` or `searchLatestAsync`,
  so that a late answer never replaces a newer one. All loads of one list or
  chart share one `LoadOrder`. A view that the router reuses for another item
  calls `overtakeAll()` when it is entered. Views based on
  `AbstractAdminEntityView` fill their grid only through `loadGridAsync`,
  `executeAsyncSearch` and `setLazyItems`.
- **Security**: Basic Auth with BCrypt. The GUI stores backend credentials
  behind an opaque session ID.
- **Session at sign-in**: the click on Login ends the servlet session, starts a
  new one and closes the session's other pages, before the credential check
  starts (`AuthService.renewSession`; its Javadoc has the reasons).
  - Never use `changeSessionId()` for it, although Vaadin recommends that and
    marks `VaadinService.reinitializeSession` for removal: it only renames the
    session. Once Vaadin removes the method, whatever replaces it has to end the
    old servlet session as well.
  - Keep `@Push` on a transport that sends client requests over XHR (the
    default), or nobody can sign in.
  - The login page polls for the result of the check, with push switched off for
    good. Never let push deliver it: a dropped connection could then block the
    GUI for a minute.
  - A click in a session that is already signed in only loads the start page, so
    a wrong password never affects a signed-in user.
  - Leave the login page by loading a new page instead of navigating
    (`LoginView.loadPage`), since other views need push.
  - Changing one's own password renews the session the same way, which ends a
    copied one (`AuthService.replacePassword`), and its page is loaded anew for
    the same push reason.
- **Expired session**: a service call throws `AuthenticationException` when the
  API answers 401 or the GUI no longer holds the credentials. The answer is the
  login page with `LoginView.EXPIRED` (`LoginView.openAfterExpiry`), and that
  page shows the message: after a 401 a notification would be lost, since ending
  the session reloads the page. Never catch the exception to show a message of
  your own. A listener, a dialog that opens or a lazy grid can let it pass, and
  `SessionErrorHandler` takes it; a background load hands it to
  `MidasErrorHandler`.
- **Session cookie**: `SessionCookieHardening` sets `HttpOnly`, `SameSite=Lax`
  and, for a request that counts as HTTPS (TLS, or `X-Forwarded-Proto` from the
  proxy), `Secure` on `JSESSIONID`. `quarkus.http.same-site-cookie` does not
  reach that cookie.
- **Architecture**: Prefer composition and clear abstraction. Use MicroProfile
  Fault Tolerance in the GUI for resilient API communication.

### Docker images

- **One Temurin base:** the four `Dockerfile.jvm-*` (Alpine and Ubuntu in each
  module) pin the Temurin 25 JRE base by digest in a single `FROM`, their first
  instruction, at the same `<version>_<build>` in all four. Each module's
  `TemurinBasePinTest` requires its two to match and to be Java 25;
  `make check-base-images` requires all four to match. The files hold only
  tab, LF and printable ASCII after an optional BOM, and start with no `#!`
  line or parser directive. BuildKit trims other whitespace before an
  instruction and reads directives after a `#!` first line, and a directive
  (`syntax`, `escape`) changes how the file is read: each would let another
  base or frontend hide from the pin tests and the check, which both refuse
  them. One shape is left to devkit's `lint-pins` alone: a `FROM` keyword
  split by a line continuation after the pinned one (`FR\` + `OM <image>`),
  which BuildKit builds from and `lint-pins` refuses as a continued line.
  Renovate proposes a version bump in one PR for all four, and a new digest
  under the same tag (Temurin pushes its version tags again) in one PR per tag.
  It resolves each tag on its own: while only one distribution has the new
  version, the pin tests fail that PR; wait for the other tag, or set it by
  hand. The Alpine tag keeps its release number (`-jre-alpine-3.24`, see
  `renovate.json` below).
- **Trusted roots come from the Temurin base:** the images reject the
  compromised eMudhra intermediates only because the base's `cacerts` lacks
  `emSign ECC Root CA - G3`, `emSign ECC Root CA - C3`, `emSign Root CA - C1`
  and `AAA Certificate Services`; its `blocked.certs` lists none of them. A
  Temurin bump keeps all four out: `make check-base-images` fails on any of
  them. Another check, by hand: the eMudhra test hosts at
  `emudhra.we-have-a-problem.com` still fail certificate path validation from
  the image while a control host such as `repo.maven.apache.org` succeeds.
- **The check:** `scripts/check_base_images.py`, behind `make
  check-base-images`, compares each image's `JAVA_VERSION` in the registry's
  image config with its tag's `<version>_<build>` (not the digest) for every
  platform, and lists the base's `cacerts` with `keytool` for every platform in
  `PLATFORMS` (`scripts/lib/images.sh`). The `base-images` workflow runs it on
  pull requests that change a module's `src/main/docker/`, the script or the
  workflow. A change to a `FROM` line needs a passing run: the path filter
  keeps the workflow from being a required check, and a run that never started
  shows as nothing. Where none ran, run `make check-base-images`.
- **What the gates do not vouch for:** they vouch only for the base the
  `FROM` line names (an accepted risk). A later instruction that changes which
  JRE runs or which trust store it reads passes every gate: for example a
  pinned `COPY --from=`, an `ADD <url>`, a `RUN` that installs a JRE, a
  `cacerts` from the build context, or an `ENV JAVA_TOOL_OPTIONS`. So does a
  `BUILDKIT_SYNTAX` or `--build-context` argument in the build scripts, which
  swaps the frontend or the base without touching the Dockerfile (`lint-pins`
  refuses `BUILDKIT_SYNTAX` and `additional_contexts` in the YAML files it
  reads, Compose included). Review catches them; revisit this acceptance if a
  build ever takes arguments or instructions its diff does not show. Which
  Dockerfile and build context a build uses is not tied to the four checked
  files either (#141).

## Directory Structure

- `midas-api/`: Backend service source and configuration.
- `midas-gui/`: Frontend application source and configuration.
- `scripts/`: Project-only shell scripts (build, dev mode, OpenAPI snapshot,
  password, frontend lockfile, release), the Python base-image check and, in
  `scripts/tests/`, the script tests.
- `renovate.json`: the forge's weekly Renovate run proposes devkit bumps
  (`devkit.toml`, `pom.xml` and `midas-gui/pom.xml`, one PR, which lacks the
  `devkitw` copy a release that changed it needs), and bumps of the pinned
  images (compose, Dockerfiles, the Dev Services image) and workflow actions.
  The Java images and CI's Node.js stay on LTS releases. Renovate does not bump
  CI's JDK (see `ci.yml` below). Image tags stay exact, never floating
  (`18-alpine`, `25-jre`): its versioning rules count the Alpine version as part
  of the version, so a newer Alpine arrives as an ordinary update. Every update
  waits until its release is a day old, except a devkit bump, which is proposed
  at once.
- `devkitw`, `devkit.toml`: The devkit wrapper and its pin; `.devkit` is the
  gitignored link it creates.
- No tracked `.claude/settings.json`: the agent-kit plugin, which carries the
  generic agent method (delegation, review, debugging, design, planning) as
  skills and its guards as hooks, is installed once per machine at user scope,
  as its README describes, and deliberately not declared here. A project
  declaration makes Claude Code keep a separate project-scope install for
  every checkout and worktree that opens a session, and those lag behind the
  user-scope one.
- `docker-compose.yml`: Orchestration for local production-like environments.
- `.gitea/workflows/ci.yml`: Gitea Actions CI on pushes to `main` and on pull
  requests: `make lint-repo`, `make install` and `make test` in one job (full
  history, which `lint-secrets` needs), `make audit` in another.
  It reads two secrets: `DEVKIT_TOKEN`, a read-only deploy token on devkit that
  fetches it over HTTPS (the forge requires sign-in even for public repos), and
  `NVD_API_KEY`. Maven Central rate-limits the network, so every Maven download
  goes through its mirror (`DEVKIT_MAVEN_MIRROR` and a `~/.m2/settings.xml`
  mirror of `central`). The JDK, Vaadin's Node.js and `~/.m2/repository` are
  downloaded on every run: any pull request can write the forge's shared cache,
  and restoring an entry can write files anywhere in the job (the workflow's
  header says how). The JDK is one Temurin build, downloaded from GitHub and
  checked by SHA-256, so that CI does not depend on Adoptium's API; a bump is a
  change by hand, in every workflow step that downloads it. Accepted risk: CI
  can lack a JDK fix that the images, whose base Renovate bumps, already have.
  Reopen it if a CI job needs such a fix.
  No application image is built or published in CI; that stays `make release`.
- `.gitea/workflows/base-images.yml`: the base-image check (Docker images
  above), on the pull requests named there. It calls the script directly rather
  than through `make`, so it fetches no devkit and reads no secret.
- `Makefile`: Entry point for all development tasks.
- `README.md`: General project documentation.
