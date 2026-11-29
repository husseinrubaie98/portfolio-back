---
name: spring-boot-sqlite
description: Connect a SQLite database to a Spring Boot 4 app (Gradle or Maven) with production-grade defaults - JPA + Hibernate SQLite dialect, Flyway migrations, ddl-auto=validate, per-profile database paths, and isolated test databases. Use when adding SQLite to a Spring Boot project or reviewing an existing SQLite setup.
---

# Connect SQLite to a Spring Boot 4 app

Sets up the database connection only. It creates no tables, entities or repositories; those are added later, one feature at a time, each with its own Flyway migration.

Every choice below is made as for a production app, whatever the project's size.

## Before starting

1. Confirm the build tool (`build.gradle`, `build.gradle.kts` or `pom.xml`) and the Spring Boot version (4.x).
2. Check `application.properties` / `application.yml` for an existing datasource config, and keep unrelated settings (actuator, security, ...) as they are.
3. Show the user the steps below and wait for approval before changing anything.

## Step 1 - Dependencies

Versions are managed by Spring Boot. Do not pin them.

| Dependency | Why |
|---|---|
| `spring-boot-starter-data-jpa` | Hibernate, Spring Data JPA, HikariCP pool |
| `org.hibernate.orm:hibernate-community-dialects` | `SQLiteDialect` (not in core Hibernate) |
| `spring-boot-starter-flyway` | Versioned schema migrations (Boot 4 has a separate Flyway starter) |
| `org.xerial:sqlite-jdbc` (runtime only) | JDBC driver, bundles SQLite itself. Runtime scope stops code from importing driver classes |

### Gradle (Groovy DSL, `build.gradle`)
```groovy
dependencies {
    implementation 'org.springframework.boot:spring-boot-starter-data-jpa'
    implementation 'org.hibernate.orm:hibernate-community-dialects'
    implementation 'org.springframework.boot:spring-boot-starter-flyway'
    runtimeOnly 'org.xerial:sqlite-jdbc'
}
```

### Gradle (Kotlin DSL, `build.gradle.kts`)
```kotlin
dependencies {
    implementation("org.springframework.boot:spring-boot-starter-data-jpa")
    implementation("org.hibernate.orm:hibernate-community-dialects")
    implementation("org.springframework.boot:spring-boot-starter-flyway")
    runtimeOnly("org.xerial:sqlite-jdbc")
}
```

### Maven (`pom.xml`)
```xml
<dependency>
    <groupId>org.springframework.boot</groupId>
    <artifactId>spring-boot-starter-data-jpa</artifactId>
</dependency>
<dependency>
    <groupId>org.hibernate.orm</groupId>
    <artifactId>hibernate-community-dialects</artifactId>
</dependency>
<dependency>
    <groupId>org.springframework.boot</groupId>
    <artifactId>spring-boot-starter-flyway</artifactId>
</dependency>
<dependency>
    <groupId>org.xerial</groupId>
    <artifactId>sqlite-jdbc</artifactId>
    <scope>runtime</scope>
</dependency>
```

If the build reports a missing version for any of these, check that the Spring Boot plugin / parent POM is applied before adding an explicit version.

## Step 2 - Shared configuration (`src/main/resources/application.properties`)

```properties
# Profiles: dev when nothing is set; production must set SPRING_PROFILES_ACTIVE=prod
spring.profiles.default=dev

# SQLite (app.sqlite.path is set per profile)
# Outside dev/test the database must already exist (created by scripts/setup.*)
app.sqlite.create-if-missing=false
spring.datasource.url=jdbc:sqlite:${app.sqlite.path}?foreign_keys=on&journal_mode=WAL&synchronous=FULL&busy_timeout=5000
spring.datasource.driver-class-name=org.sqlite.JDBC
# SQLite allows a single writer per file
spring.datasource.hikari.maximum-pool-size=1

# JPA: Flyway owns the schema, Hibernate only validates entities against it
spring.jpa.database-platform=org.hibernate.community.dialect.SQLiteDialect
spring.jpa.hibernate.ddl-auto=validate
spring.jpa.open-in-view=false
spring.sql.init.mode=never

# Flyway
spring.flyway.enabled=true
spring.flyway.locations=classpath:db/migration
spring.flyway.validate-on-migrate=true
spring.flyway.clean-disabled=true
```

Reasoning behind each setting:

| Setting | Why |
|---|---|
| SQLite options in the **URL**, not `hikari.connection-init-sql` | The driver applies URL options itself on every connection. A multi-statement `PRAGMA a; PRAGMA b;` init string may run only its first statement. |
| `foreign_keys=on` | SQLite ignores FK constraints on each connection unless this is on. |
| `journal_mode=WAL` | Readers don't block while a write is in progress. Creates `-wal` / `-shm` side files. |
| `synchronous=FULL` | A committed write survives power loss. Do not drop to `NORMAL` for speed. |
| `busy_timeout=5000` | Wait up to 5 s for a lock (for example when DB Browser has the file open) instead of failing straight away. |
| `maximum-pool-size=1` | SQLite allows one writer per file. A bigger pool causes `SQLITE_BUSY` / "database is locked" errors. |
| `ddl-auto=validate` | Startup fails if entities don't match the tables, so mismatches are caught at boot. Never use `update` / `create` / `create-drop`. |
| `open-in-view=false` | No lazy-loading queries during JSON serialization, and the only connection isn't held for the whole request. |
| `sql.init.mode=never` | Flyway is the only thing that creates or changes the schema (no `schema.sql` / `data.sql`). |
| `flyway.clean-disabled=true` | `flyway clean` (drop everything) can never run by accident. |
| No hard-coded path in the base file | Each environment sets its own path (Step 3). |
| `app.sqlite.create-if-missing=false` | Outside dev/test, a wrong path must not quietly start a new empty database. The database is created once by the setup script (Step 6). |

## Step 3 - Per-environment paths

`src/main/resources/application-dev.properties`
```properties
# Local development database (gitignored)
app.sqlite.path=./<app-name>-dev.db
app.sqlite.create-if-missing=true
```

`src/main/resources/application-prod.properties`
```properties
# No default on purpose: startup fails if SQLITE_DB_PATH is not set
app.sqlite.path=${SQLITE_DB_PATH}
```

`src/test/resources/application-test.properties`
```properties
# Fresh throwaway database per test run; never touches dev/prod data
app.sqlite.path=${java.io.tmpdir}/<app-name>-test-${random.uuid}.db
app.sqlite.create-if-missing=true
```

SQLite creates the database file but **not its parent directories**. Any directory in the path must already exist (create it in deployment for prod).

### Required: fail fast when the path or the database is missing

`${SQLITE_DB_PATH}` with no default does **not** stop startup on its own. When binding properties, Spring Boot leaves unresolvable placeholders as literal text, so SQLite quietly creates a file named `${SQLITE_DB_PATH}` in the working directory. (This was verified on Boot 4.1.2.) Add an `EnvironmentPostProcessor` that checks the path before the DataSource is created:

`src/main/java/<base-package>/config/SqlitePathEnvironmentPostProcessor.java`
```java
package <base-package>.config;

import java.nio.file.Files;
import java.nio.file.Path;

import org.springframework.boot.EnvironmentPostProcessor;
import org.springframework.boot.SpringApplication;
import org.springframework.core.Ordered;
import org.springframework.core.env.ConfigurableEnvironment;

public class SqlitePathEnvironmentPostProcessor implements EnvironmentPostProcessor, Ordered {

    static final String PATH_PROPERTY = "app.sqlite.path";
    static final String CREATE_IF_MISSING_PROPERTY = "app.sqlite.create-if-missing";

    @Override
    public void postProcessEnvironment(ConfigurableEnvironment environment, SpringApplication application) {
        String path;
        try {
            path = environment.getProperty(PATH_PROPERTY);
        } catch (IllegalArgumentException ex) {
            throw new IllegalStateException("'" + PATH_PROPERTY + "' could not be resolved: " + ex.getMessage(), ex);
        }
        if (path == null || path.isBlank() || path.contains("${")) {
            throw new IllegalStateException("'" + PATH_PROPERTY + "' is not set (got: " + path
                    + "). Set it for the active profile; for prod, set the SQLITE_DB_PATH environment variable.");
        }
        boolean createIfMissing = environment.getProperty(CREATE_IF_MISSING_PROPERTY, Boolean.class, false);
        if (!createIfMissing && !Files.exists(Path.of(path))) {
            throw new IllegalStateException("SQLite database not found at '" + path
                    + "'. Run scripts/setup.sh (or scripts/setup.ps1) on this environment first.");
        }
    }

    @Override
    public int getOrder() {
        // Run after application*.properties have been loaded
        return Ordered.LOWEST_PRECEDENCE;
    }
}
```

Register it in `src/main/resources/META-INF/spring.factories`:
```properties
org.springframework.boot.EnvironmentPostProcessor=\
<base-package>.config.SqlitePathEnvironmentPostProcessor
```

In Boot 4 the interface is `org.springframework.boot.EnvironmentPostProcessor`. The old `org.springframework.boot.env.EnvironmentPostProcessor` is deprecated.

## Step 4 - Tests use the `test` profile

Add `@ActiveProfiles("test")` to every `@SpringBootTest` class (or to a shared base test class):

```java
@SpringBootTest
@ActiveProfiles("test")
class ApplicationTests { ... }
```

## Step 5 - Migration folder

Create `src/main/resources/db/migration/` with an empty `.gitkeep` so the folder is kept in git. Add no migrations at this point.

When a feature adds a table, it ships in the same branch as its entity:
- `V<n>__<description>.sql`, for example `V1__create_projects.sql`. Never edit a migration once it has been applied; add a new one instead.
- The `@Entity` class must match the migration exactly, or `validate` fails at startup. SQLite's types are loose, so if `validate` reports a mismatch that isn't real, fix it with `@Column(columnDefinition = ...)` on that column.

## Step 6 - First-time setup scripts

Run once per environment (server, CI, staging...) before the first start. They create the parent folders and an empty file at `SQLITE_DB_PATH`; SQLite treats an empty file as a valid empty database, and Flyway creates the tables on startup. Both are safe to re-run. Keep them minimal.

`scripts/setup.sh` (Linux / macOS / CI)
```sh
#!/bin/sh
# First-time setup: creates the SQLite database at $SQLITE_DB_PATH. Safe to re-run.
set -eu
: "${SQLITE_DB_PATH:?SQLITE_DB_PATH must be set}"
mkdir -p "$(dirname "$SQLITE_DB_PATH")"
[ -e "$SQLITE_DB_PATH" ] || : > "$SQLITE_DB_PATH"
echo "Database ready: $SQLITE_DB_PATH"
```

`scripts/setup.ps1` (Windows)
```powershell
# First-time setup: creates the SQLite database at $env:SQLITE_DB_PATH. Safe to re-run.
$ErrorActionPreference = 'Stop'
$path = $env:SQLITE_DB_PATH
if (-not $path) { throw 'SQLITE_DB_PATH must be set' }
$dir = Split-Path -Parent $path
if ($dir) { New-Item -ItemType Directory -Force $dir | Out-Null }
if (-not (Test-Path $path)) { New-Item -ItemType File $path | Out-Null }
"Database ready: $path"
```

Add to `.gitattributes` so line endings survive checkout on any OS:
```gitattributes
*.sh text eol=lf
*.ps1 text eol=crlf
```

## Step 7 - `.gitignore`

```gitignore
### SQLite ###
*.db
*.db-wal
*.db-shm
```

## What a new environment needs

After this setup, installing on a new environment requires only:
1. `SPRING_PROFILES_ACTIVE=prod` and `SQLITE_DB_PATH=<absolute path>`
2. Running `scripts/setup.sh` (or `scripts/setup.ps1`) once.

Anything else that becomes required later must be added to this list and to the project's configuration docs.

## Step 8 - Verify

- Gradle: `./gradlew test` then `./gradlew bootRun`
- Maven: `./mvnw test` then `./mvnw spring-boot:run`

Expected:
- Tests pass. The test log shows `The following 1 profile is active: "test"` and Flyway connecting to a `<tmpdir>/<app-name>-test-<uuid>.db` file. No database file appears in the project from the test run.
- `bootRun` creates `<app-name>-dev.db` (plus `-wal` / `-shm`) in the project root. Its only table is `flyway_schema_history`. Flyway logs `No migrations found` until the first migration is added, which is expected.
- Running with `SPRING_PROFILES_ACTIVE=prod` and no `SQLITE_DB_PATH` fails at startup with `'app.sqlite.path' could not be resolved`, and no `${SQLITE_DB_PATH}` file is created.
- Running with prod and a `SQLITE_DB_PATH` that doesn't exist fails with `SQLite database not found at ...`, and nothing is created.
- After running the setup script (twice, to check that a re-run is safe), prod starts and the database contains `flyway_schema_history`.
- The setup script without `SQLITE_DB_PATH` exits with an error.
- Stop the app afterwards (check that nothing is still listening on 8080).

Report results as they are. If a step could not be run, say so.
