# Midas

A modern web application built with Quarkus, consisting of a REST API backend
and a Vaadin frontend.

## 🏗️ Project Structure

This is a single Git repository with two Maven modules:

- **midas-api**: Backend REST API service (Quarkus)
- **midas-gui**: Frontend web application (Quarkus + Vaadin)

```txt
midas/
├── midas-api/            # Backend REST API (Maven module)
├── midas-gui/            # Frontend web application (Maven module)
├── scripts/              # Project-only scripts (build, dev, openapi, password, lockfile, release, base-image check)
├── docker-compose.yml    # Full-stack Docker Compose
└── Makefile              # Orchestrates both subprojects
```

## ⚠️ Requirements

- JDK 25: [Download
  (Adoptium)](https://adoptium.net/temurin/releases/?os=any&arch=any&version=25)
- Python 3.11 (or later), for devkit's build scripts and the project's own
- Node.js 22.22.2 (or later) with npm, for `make lint`'s and `make format`'s
  Markdown gate
- pnpm 10.5 (or later), only for `make audit`; the frontend build fetches its
  own
- curl, tar and sha256sum or shasum: devkit downloads its pinned Maven on the
  first target that runs Maven, gitleaks and markdownlint on the first `make
  lint`, and osv-scanner and the OSV database for `make audit`, which needs
  network access
- ssh-keygen (OpenSSH 8.1 or later): `devkitw` verifies the signature of the
  devkit release it fetches
- Docker: [Download (Docker Engine)](https://docs.docker.com/engine/install/) or
  [Download (Docker Desktop)](https://docs.docker.com/desktop/)
- Maven 3.9.9 (or later), only for an IDE import or a bare `mvn` build
  (`./mvnw` downloads its own); the `make` targets run devkit's pinned Maven:
  [Download (Apache)](https://maven.apache.org/download.cgi)

## 🚀 Quick Start

### 1. Development Mode

Start both applications in development mode:

```shell
# Terminal 1 — Start the API (port 8080)
make dev-api

# Terminal 2 — Start the GUI (port 8081)
make dev-gui
```

The applications will be available at:

- **API**: <http://localhost:8080> (Dev UI at <http://localhost:8080/q/dev/>)
- **GUI**: <http://localhost:8081> (Dev UI at <http://localhost:8081/q/dev/>)

### 2. Production Mode with Docker Compose

Start the full stack (backend + frontend + PostgreSQL + pgAdmin):

```shell
docker compose up -d --build
```

Set `SQL_PASSWORD` and `APP_BOOTSTRAP_ADMIN_PASSWORD` (e.g. in `.env`, see
[Environment Variables](#environment-variables)) before the first `docker
compose up`. `SQL_PASSWORD` set later does not reach an existing database; see
[Changing the Database Password](#changing-the-database-password).

The frontend will be available at <http://localhost:8081>.
pgAdmin will be available at <http://localhost:42069>.

## 🔧 Development

### Makefile Targets

The root `Makefile` runs every target on both modules; `make <target>
ONLY=midas-api` (or `midas-gui`) limits it to one. The shared targets come from
devkit, pinned in `devkit.toml`; `make help` prints this list:

```shell
make audit           # Check the dependencies against OSV and the NVD (NVD_API_KEY or .env.build)
make branch          # create or reset a git branch from a source (prompts for names and pushes)
make build           # mvn package, docker buildx (ONLY=<module> limits it to one)
make check           # verify the local environment
make check-base-images # check the Temurin bases' JAVA_VERSION and trusted roots (needs Docker with buildx, keytool, network)
make check-devkit    # verify .devkit links to the pin
make check-java      # Verify checkstyle-project.xml, FRONTEND_DIR, Python >= 3.11, the devkit parent POM, then (the first run downloads devkit's pinned Maven) the JDK and Maven versions and the pom's version pins
make clean           # mvn clean, plus logs and frontend build output that git ignores
make coverage        # Run all tests incl. ITs with JaCoCo; write .coverage.md
make dev-api         # start Midas API in Quarkus dev mode (port 8080)
make dev-gui         # start Midas GUI in Quarkus dev mode (port 8081)
make format          # Run format-md, then format Java sources with spotless
make format-md       # fix what markdownlint can fix in Markdown
make gate            # run the push gate (lint-repo, test) and record a passing clean HEAD, which pre-push then skips
make help            # list the available targets
make hooks           # install the git hooks (pre-commit: lint-repo; pre-push: lint-repo and test) and configure blame.ignoreRevsFile when .git-blame-ignore-revs exists
make install         # make check, then mvn clean install -DskipTests and the frontend pin check
make kill            # Stop this project's Quarkus/Maven JVMs and its docker compose services
make lint            # Run lint-repo, then the quality-gate plugins, the frontend pin check and the checks of the class files
make lint-decisions  # check docs/decisions.md's entry format, when the project keeps one
make lint-devkitw    # check that ./devkitw is not older than the pinned devkit's
make lint-md         # check Markdown with markdownlint (needs node and npm)
make lint-pins       # check that workflow actions and container images are pinned
make lint-repo       # run the repository-wide gates (ONLY does not narrow them)
make lint-secrets    # scan git history and uncommitted changes for secrets (gitleaks)
make openapi         # regenerate the committed OpenAPI contract snapshot
make password        # bcrypt-hash a password, read from a prompt or stdin (demo data, break-glass reset)
make rebase          # interactive git rebase against a target (defaults to origin/main)
make regen-lockfile  # recreate the frontend package.json, pnpm-lock.yaml and pnpm-workspace.yaml at the pinned Vaadin version
make release         # pull from origin/main, test, make tag, and buildx-push multi-platform images
make tag             # sign and push a new release tag at the default branch tip (suggests the next version)
make test            # Run the Maven test suite (mvn verify), then the frontend pin check and the checks of the class files
make test-scripts     # run the Python tests of the scripts
make untag           # delete a release tag locally and on origin (prompts for the tag)
```

### Building the Projects

```shell
# Install both (compile without tests)
make install

# Or individually:
make install ONLY=midas-api
make install ONLY=midas-gui
```

### Running Tests

```shell
# Test both projects
make test

# Or individually:
make test ONLY=midas-api
make test ONLY=midas-gui
```

Docker must be running for API tests (Testcontainers starts a PostgreSQL
container automatically).

### Database Setup

The API uses PostgreSQL. In dev/test mode, Quarkus Dev Services automatically
starts a PostgreSQL container (port 55432) — no manual setup needed.

Flyway creates and upgrades the schema on startup in every profile
(`midas-api/src/main/resources/db/migration`); Hibernate only validates it. Dev
and test also load demo accounts from `db/demo/R__demo_data.sql`, whose password
is the username (e.g. `admin`/`admin`), but for two disabled accounts named in
the file's header.

Flyway refuses a database built from an earlier V1 (checksum mismatch) or from
the pre-Flyway `init.sql` (no schema history): recreate it with `docker compose
down -v`, and never enable `baselineOnMigrate`, which would keep its old seeded
accounts.

For production, the `docker-compose.yml` at the project root includes a
PostgreSQL service. Production seeds no account. On any start that finds the
`users` table empty, the API creates an admin from
`APP_BOOTSTRAP_ADMIN_USERNAME` (default `admin`; 3–50 ASCII letters, digits,
`.`, `_` and `-`) and `APP_BOOTSTRAP_ADMIN_PASSWORD`, which must meet the
regular password rules (8–72 characters and at most 72 bytes, with a digit, a
lowercase and an uppercase letter, and one of `@#$%^&+=!`). Without a password
it refuses to start. Usernames are stored in lower case, this one included, and
signing in ignores case. Once any account exists, both settings are ignored and
can be removed. To regain access later, see [Break-glass: Reset a Lost Admin
Password](#break-glass-reset-a-lost-admin-password).

A production build also refuses to start under the `dev` or `test` profile (e.g.
a stray `QUARKUS_PROFILE=dev`), before Flyway or Hibernate touch the database:
those profiles clean the schema at start and relax logging and rate limits.
Unset `QUARKUS_PROFILE` (and any `quarkus.config.profile.parent`) or set it to
`prod`. This guards against a wrong profile, not against the individual
settings: anyone who controls the environment can still set those directly.

A production start also refuses to run when Hibernate's schema management is set
to anything other than `validate` or `none` (e.g.
`QUARKUS_HIBERNATE_ORM_SCHEMA_MANAGEMENT_STRATEGY=drop-and-create`, or the
deprecated `QUARKUS_HIBERNATE_ORM_DATABASE_GENERATION`), since that would drop
or alter the tables Flyway owns.

## 📦 Building for Production

### Package Applications

```shell
# Package API
./mvnw package -pl midas-api

# Package GUI (with production profile)
./mvnw package -pl midas-gui -Pproduction
```

Or use `make build` (runs check + package + Docker buildx; `ONLY=<module>`
limits it to one).

### Create Docker Images

```shell
# Build API image
docker build midas-api -f midas-api/src/main/docker/Dockerfile.jvm-alpine -t midas-api:1.0.0-SNAPSHOT

# Build GUI image (requires -Pproduction package first)
docker build midas-gui -f midas-gui/src/main/docker/Dockerfile.jvm-alpine -t midas-gui:1.0.0-SNAPSHOT
```

### Publishing a Release

`make release` checks that the current buildx builder can build both
`linux/amd64` and `linux/arm64` (the default `docker` driver needs the
containerd image store for that; a `docker-container` builder works on either
store), then pulls `main`, runs `make clean install test`, packages the jars,
and runs `make tag`. `REVISION`, prompted for when unset, must be a release tag:
`X.Y.Z`, optionally followed by `rcN` or `-rcN`, without leading zeros or a `v`
prefix, since the tag is also the Maven version and the image tag. The release
refuses any other before it builds. After the build, `make tag` also refuses a
checkout with uncommitted or untracked files, or whose HEAD is no longer the tip
of `origin`'s `main`. Last, one `docker buildx build --platform
linux/amd64,linux/arm64 --push` per module pushes
`gregordietrich/<module>:<REVISION>` and, for a final release,
`gregordietrich/<module>:latest` together; a release candidate leaves `latest`
on the last final release. `ONLY=<module>` narrows the push to one module.

Unlike `make build`, a release pushes nothing from the local image store, and it
never falls back to a single-platform build: a failing build or push stops the
release with an error. Modules pushed before the failure stay published under
both tags, and the git tag stays in place (`make untag` removes it).

### Native Executables

```shell
# API
./mvnw package -pl midas-api -Dnative

# GUI
./mvnw package -pl midas-gui -Dnative -Pproduction
```

To build in a container (no GraalVM required):

```shell
./mvnw package -Dnative -Dquarkus.native.container-build=true
```

## 🐳 Docker Deployment

### Full Stack Deployment

Deploy the complete application stack with PostgreSQL:

```shell
docker compose up -d --build
```

`SQL_PASSWORD` and `APP_BOOTSTRAP_ADMIN_PASSWORD` must be set (e.g. in `.env`)
before the first `docker compose up`; see the table below.

Behind a proxy that terminates TLS, the GUI's session cookie is marked `Secure`
only if the proxy sends `X-Forwarded-Proto`.

### Trusted Certificates

The images reject TLS certificates issued by the compromised eMudhra
intermediates only through the built-in trusted certificates of their Java
runtime. A trust store of your own, such as one set with
`-Djavax.net.ssl.trustStore` in `JDK_JAVA_OPTIONS`, must be rebuilt from the
image's certificates, or have `emSign ECC Root CA - G3`,
`emSign ECC Root CA - C3`, `emSign Root CA - C1` and
`AAA Certificate Services` removed.

### Environment Variables

Customize the deployment using environment variables:

```shell
REVISION=1.0.0 docker compose up -d --build
```

Key variables (see `docker-compose.yml` for all):

| Variable                       | Default             | Description                                          |
| ------------------------------ | ------------------- | ---------------------------------------------------- |
| `REVISION`                     | `1.0.0-SNAPSHOT`    | Image tag                                            |
| `TIMEZONE`                     | `UTC`               | Container timezone                                   |
| `SQL_USERNAME`                 | `midas`             | PostgreSQL username                                  |
| `SQL_PASSWORD`                 | `changeit`          | PostgreSQL password                                  |
| `SQL_DATABASE`                 | `midas`             | PostgreSQL database                                  |
| `SQL_PORT`                     | `5432`              | PostgreSQL port                                      |
| `APP_BOOTSTRAP_ADMIN_USERNAME` | `admin`             | Initial admin username (used while `users` is empty) |
| `APP_BOOTSTRAP_ADMIN_PASSWORD` | none                | Initial admin password (needed if `users` is empty)  |
| `PGADMIN_EMAIL`                | `admin@example.com` | pgAdmin login email                                  |
| `PGADMIN_PASSWORD`             | `changeit`          | pgAdmin login password                               |

In `.env`, single-quote values containing `$`, since Compose interpolates
unquoted values.

### Changing the Database Password

The `db` service passes `SQL_PASSWORD` to PostgreSQL as `POSTGRES_PASSWORD`,
which takes effect only when the `postgres_data` volume is first initialised.
Changing it afterwards, for example after the API refused to start with the
default `changeit`, changes only the password the API sends, and it then fails
to authenticate against the database.

On a fresh install with nothing to keep, recreate the volumes, which also
removes the encryption key in `midas_keys` and the session key in
`midas_session_keys`:

```shell
docker compose down -v
docker compose up -d --build
```

Otherwise, set the new password in the database (with your `SQL_USERNAME` and
`SQL_DATABASE` if you changed them):

```shell
docker compose exec db psql -U midas -d midas
```

```sql
\password midas
```

It prompts for the new password twice and keeps it out of the `psql` history.

### Break-glass: Reset a Lost Admin Password

The API refuses to delete, ban, deactivate or demote the last active
administrator, but a forgotten password still locks everyone out. Hash a new
password with `make password` (it prompts and prints `Password: <hash>`). The
reset bypasses the regular password rules (see [Database
Setup](#database-setup)), so pick one that meets them. `make password` runs in a
checkout that meets Requirements and compiles `midas-api` first; the hash it
prints can be used on any host. Then open `psql` on the database (with your
`SQL_USERNAME` and `SQL_DATABASE` if you changed them):

```shell
docker compose exec db psql -U midas -d midas
```

List the active administrators, activated and unbanned users whose rank holds
every permission, to find the `<admin>` to reset:

```sql
SELECT u.username FROM users u JOIN user_ranks r ON r.id = u.rank_id
    WHERE u.activated AND NOT u.banned
    AND r.admin_view AND r.page_add AND r.page_delete AND r.page_edit AND r.post_add AND r.post_delete
    AND r.post_edit AND r.post_category_add AND r.post_category_delete AND r.post_category_edit
    AND r.post_comment_add AND r.post_comment_delete AND r.post_comment_edit AND r.user_add AND r.user_delete
    AND r.user_edit AND r.user_group_add AND r.user_group_delete AND r.user_group_edit AND r.user_account_add
    AND r.user_account_delete AND r.user_account_edit AND r.user_rank_add AND r.user_rank_delete
    AND r.user_rank_edit;
```

Let `\prompt` read the hash and paste it there: that keeps it out of the `psql`
history and has `psql` quote it (it contains `$` signs, which a shell would
expand in `psql -c "…"`):

```sql
\prompt 'Hash: ' hash
UPDATE users SET password = :'hash' WHERE username = '<admin>';
```

If the list is empty, no active administrator remains: restore every permission
of the Administrator rank seeded by the schema, then give a user that rank back
(write the username in lower case, as it is stored):

```sql
UPDATE user_ranks SET
    admin_view = TRUE, page_add = TRUE, page_delete = TRUE, page_edit = TRUE, post_add = TRUE,
    post_delete = TRUE, post_edit = TRUE, post_category_add = TRUE, post_category_delete = TRUE,
    post_category_edit = TRUE, post_comment_add = TRUE, post_comment_delete = TRUE, post_comment_edit = TRUE,
    user_add = TRUE, user_delete = TRUE, user_edit = TRUE, user_group_add = TRUE, user_group_delete = TRUE,
    user_group_edit = TRUE, user_account_add = TRUE, user_account_delete = TRUE, user_account_edit = TRUE,
    user_rank_add = TRUE, user_rank_delete = TRUE, user_rank_edit = TRUE
    WHERE public_id = '01AN4Z07BY79KA1307SR9X4MV3';
UPDATE users SET rank_id = (SELECT id FROM user_ranks WHERE public_id = '01AN4Z07BY79KA1307SR9X4MV3'),
    activated = TRUE, banned = FALSE WHERE username = '<admin>';
```

If the first statement reports `UPDATE 0`, that rank was deleted: recreate it as
the schema seeds it, then run the second one:

```sql
INSERT INTO user_ranks (public_id, name,
    admin_view, page_add, page_delete, page_edit, post_add, post_delete, post_edit, post_category_add,
    post_category_delete, post_category_edit, post_comment_add, post_comment_delete, post_comment_edit,
    user_add, user_delete, user_edit, user_group_add, user_group_delete, user_group_edit, user_account_add,
    user_account_delete, user_account_edit, user_rank_add, user_rank_delete, user_rank_edit)
VALUES ('01AN4Z07BY79KA1307SR9X4MV3', 'Administrator',
    TRUE, TRUE, TRUE, TRUE, TRUE, TRUE, TRUE, TRUE, TRUE, TRUE, TRUE, TRUE, TRUE, TRUE, TRUE, TRUE, TRUE,
    TRUE, TRUE, TRUE, TRUE, TRUE, TRUE, TRUE, TRUE);
```

## 📖 Architecture

### Backend (midas-api)

- **Framework**: Quarkus 3
- **Language**: Java 25
- **Database**: PostgreSQL
- **ORM**: Hibernate ORM with Panache (Active Record pattern)
- **Validation**: Hibernate Validator (Bean Validation)
- **API**: Jakarta REST (`@ApplicationPath("/api/v1")`) with Jackson
- **Security**: Basic Auth with BCrypt, role-based access control
- **Code Quality**: Checkstyle (Google Java Style) + SpotBugs + OWASP
  dependency-check

### Frontend (midas-gui)

- **Framework**: Quarkus 3 + Vaadin Flow 25
- **Language**: Java 25
- **UI Components**: Vaadin
- **API Communication**: MicroProfile REST Clients and response DTOs generated
  from `midas-api/openapi.yaml` at build time, with backend Basic Auth stored
  server-side behind opaque session IDs
- **Code Quality**: Checkstyle (Google Java Style) + SpotBugs + OWASP
  dependency-check

### Key Features

- Modern Java 25 development with Quarkus
- Cloud-native and container-ready
- Hot reload in development mode
- Automatic database setup with Dev Services
- Production-ready Docker images (Eclipse Temurin JRE on Alpine)
- Git hooks from devkit: `make hooks` installs a pre-commit hook that runs
  `make lint-repo` and a pre-push hook that runs `make lint-repo test`
- License enforcement (devkit's allowlist of license names)

## 🔐 Contracts & Specifications

### API — Authentication & Access

- Protected endpoints require Basic authentication.
- `GET /users/me` also returns the caller's own rank with its permissions.
  Reading ranks otherwise requires `user-rank:edit` or `user-rank:delete`.
- Ownership-sensitive operations (e.g. content mutations) enforce ownership or
  admin rights and return `403` on violations.
- An unpublished post and its comments are visible only to the post's author and
  to callers with `admin:view`. For anyone else, lists leave them out, and
  reading one by ID or changing a comment there returns `404`.
- Invalid credentials return `401`; excessive invalid attempts return `429` with
  a structured error payload.
- A caller cannot act above their own rank: deleting, updating or patching a
  user whose rank holds a permission the caller's rank lacks, updating, patching
  or deleting such a rank, or creating or editing a rank, or giving a user a
  rank, that grants one returns `403`. Equal ranks are allowed, a new account
  may always get the configured default rank, and `/users/me/password` is
  unaffected. A user or rank change also returns `403` when its caller was
  banned, deactivated or deleted while the request waited.
- Updating or patching a user returns `422` when it sets the caller's own
  password: callers change that through `POST /users/me/password`, which asks
  for the current one.
- Usernames consist of ASCII letters, digits, `.`, `_` and `-` and are stored in
  lower case; signing in and looking a user up by username ignore case.
- Fields the caller's rank may not set are ignored, not refused: without
  `user-rank:edit` a user's rank, without `admin:view` its `banned` and
  `activated` keep their current values, or on create the defaults (the default
  rank, not banned, not activated). The response shows the stored values.
- Deleting the configured default rank (`midas.default-rank-public-id`) returns
  `422`, for every caller.
- A user delete, update or patch, or a rank update or patch, that would leave no
  active administrator (an activated, unbanned user whose rank holds every
  permission) returns `422`.

### API — Error Payload

All exception mappers return a structured JSON payload:

```json
{
  "status": 422,
  "error": "Validation failed",
  "message": "Email invalid"
}
```

Server-side internals are not exposed for `5xx` responses.

### API — Pagination Normalization

List and recent endpoints normalize pagination inputs before service calls:

- `page < 0` → `0`
- `page > 21474836` → `21474836`
- `size <= 0` → `20`
- `size > 100` → `100`
- `limit <= 0` → `10`
- `limit > 100` → `100`

### GUI — Session Authorization

- `AuthService` validates credentials against the API, then stores the backend
  `Authorization` header only in `SessionAuthorizationStore`.
- Vaadin session stores an opaque `authenticated.session-id`, not the raw Basic
  header.
- The generated REST clients get the header from `MidasClientHeadersFactory`,
  which reads it through `AuthService` and throws `AuthenticationException`
  before a request is sent when the session has none. Only `AuthClient` passes
  credentials explicitly, at login.
- Logout revokes the session mapping.
- Changing one's own password keeps this browser signed in, in a new session.
  Every other browser has to sign in again with its next request.
- When the user's next action finds that the API refuses the stored credentials
  (`401`), or that they have not been used for 30 minutes, the login page opens
  as `/login?expired` and says that the session has expired.

### GUI — Backend Error Parsing

GUI services consume API error payloads via `ErrorMessageUtil`. It reads
structured JSON fields (`message`, `detail`, `error`, `title`) and falls back to
`HTTP <status>` when no safe message exists: any other body, such as a proxy's
plain-text or HTML error page, never reaches the user.

### GUI — Pagination Parameter Normalization

Before GUI services call paginated API endpoints, they normalize:

- `page < 0` or missing → `0`
- `size <= 0` or missing → `20`
- `size > 100` → `100`
- `recent limit <= 0` → `10`
- `recent limit > 100` → `100`

### Encryption at Rest & Key Management

The project implements transparent encryption for sensitive data (PII) at rest
and in transit.

#### API — Database Encryption (PII)

- **Master Key**: A 256-bit AES key used by `EncryptionService` to encrypt
  fields (e.g., `UserEntity.email`) before persisting to PostgreSQL.
- **Key Discovery Order**:
  1. System property or environment variable `midas.encryption.key.path`
  2. Default value `encryption.key` in the application's current working
     directory
- **Generation & Persistence**:
  - If the key file is absent, a new 256-bit key is automatically generated
    using `SecureRandom` on first start.
  - New keys are **Base64-encoded** for easier management and backup.
  - To prevent data corruption, the key is written using an **atomic move**
    operation.
  - On POSIX-compliant filesystems, the file is restricted to **0600
    permissions** (read/write only by the owner).
- **Backward Compatibility**: Existing 32-byte raw binary keys are automatically
  detected and supported.
- **Docker Deployment**: In production (Docker Compose), the key is stored in
  the `midas_keys` volume and mapped to `/etc/midas/keys/encryption.key`.
- **Warning**: Losing the master key makes all encrypted database content
  permanently unrecoverable. Ensure the key file is backed up securely.

#### GUI — Session Encryption

- **Key**: A 256-bit AES key, managed by `SessionKeyManager`.
- **Usage**: Used by `SessionAuthorizationStore` to encrypt the backend Basic
  Auth header before storing it in the Vaadin session.
- **Persistence**: Loaded from `midas.session.key.path` (default `session.key`
  in the working directory), or generated on first use and persisted there with
  0600 permissions, so sessions survive a restart.
- **Docker Deployment**: Stored in the `midas_session_keys` volume and mapped to
  `/etc/midas/keys/session.key`. Losing it only forces users to sign in again.

## 🚀 Getting Started

1. Clone the repository
2. Install everything listed under Requirements
3. Run `make hooks` once to install the git hooks
4. Run `make install` to compile both modules
5. Start the API: `make dev-api`
6. Start the GUI: `make dev-gui`
7. Access the frontend at <http://localhost:8081>
8. Access the API at <http://localhost:8080>

For production deployment, use `docker compose up -d --build`.

## 🔄 Development Workflow

1. Make your changes in the respective modules
   - Use `make dev-api` and `make dev-gui` for hot-reload development
2. `make test` — Run tests for both modules

### Repository Structure

This project is a single Git repository where:

- The root holds `docker-compose.yml`, the scripts, the root `Makefile` and the
  root `pom.xml`
- The root `pom.xml` aggregates `midas-api` and `midas-gui` as Maven modules
  and inherits `devkit-quarkus-parent` (`.devkit/java/quarkus/pom.xml`), while
  `midas-gui/pom.xml` inherits `devkit-vaadin-parent`
  (`.devkit/java/vaadin/pom.xml`) directly

## 📖 Related Guides

### General

- Quarkus ([guide](https://quarkus.io/guides/)): The main framework for building
  Java applications with a focus on cloud-native and microservices
  architectures.
- ArC (CDI) ([guide](https://quarkus.io/guides/cdi-reference)): A dependency
  injection framework that is part of Quarkus, providing support for CDI
  (Contexts and Dependency Injection).
- Maven Tooling ([guide](https://quarkus.io/guides/maven-tooling)): Build
  Tooling
- Vaadin Flow
  ([guide](https://vaadin.com/docs/latest/flow/integrations/quarkus)): Vaadin
  Flow is a unique framework that lets you build web apps without writing HTML
  or JavaScript

### Database

- Datasource ([guide](https://quarkus.io/guides/datasource)): A Quarkus
  extension for connecting to databases using JDBC, JPA, Hibernate ORM, and
  more.
- Flyway ([guide](https://quarkus.io/guides/flyway)): A Quarkus extension that
  runs versioned database schema migrations, here at application startup.
- Hibernate ORM with Panache
  ([guide](https://quarkus.io/guides/hibernate-orm-panache)): A Quarkus
  extension that simplifies the use of Hibernate ORM with a focus on ease of use
  and productivity.
- Hibernate Validator ([guide](https://quarkus.io/guides/hibernate-validator)):
  A Quarkus extension that integrates Hibernate Validator for bean validation,
  allowing you to validate your data models easily.

### REST

- REST ([guide](https://quarkus.io/guides/rest)): A Jakarta REST implementation
  utilizing build time processing and Vert.x. This extension is not compatible
  with the quarkus-resteasy extension, or any of the extensions that depend on
  it.
- REST Client ([guide](https://quarkus.io/guides/rest-client)): A client for
  making RESTful calls to other services.
- REST Jackson ([guide](https://quarkus.io/guides/rest#json-serialisation)): A
  Quarkus extension that provides support for JSON serialization and
  deserialization using Jackson, making it easy to work with JSON data in your
  RESTful APIs.
