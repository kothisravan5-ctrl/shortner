# Agentic SDLC Orchestration — URL Shortener (Spring)

A URL shortener running on **real Spring Framework 4.3.30** (embedded
Tomcat 9, Spring MVC, dependency injection, `@ControllerAdvice` exception
handling) plus the same agentic orchestration layer as the companion
plain-JDK and Python builds: requirements, design, implementation,
testing, documentation, release — with retries, rollback, fallback,
human approval checkpoints, policy guardrails, an audit trail,
reliability metrics, and dynamic re-planning.

## Read this before anything else: what "Spring" means in this repo

This was built in a sandbox with **no route to Maven Central** (verified:
`repo1.maven.org` and `repo.maven.apache.org` both return
`host_not_allowed`, no local `.m2` cache, Maven's own core plugins
aren't available offline either). That ruled out Spring Boot outright —
it's never been packaged for Ubuntu's apt archive, and Spring Boot 3
requires `jakarta.*` namespaces this environment can't provide.

What **was** available offline, via Ubuntu's apt archive (which still
publishes real, unmodified upstream jars): **Spring Framework 4.3.30**
(`javax.*`, pre-dates Spring Boot), embeddable **Tomcat 9.0.118**, real
**Jackson 2.14**, and real **JUnit 5.10.1**. All 23 jars are vendored
into `lib/` in this repo — copied from apt packages, not downloaded at
build time — so the repo is self-contained and buildable on any machine
with just a JDK, no network access required, no dependency on this
sandbox's specific state.

| This repo has... | A Spring Boot project would have... | Why the substitution |
|---|---|---|
| Spring Framework 4.3.30, `javax.*` | Spring Boot 3.x, `jakarta.*` | Spring Boot was never packaged for apt; Boot 3 needs Jakarta EE 9+ namespaces not available offline here |
| Hand-rolled embedded-Tomcat bootstrap (`Application.java`) | `SpringApplication.run(...)` | No starter POMs / auto-configuration available; wired the same underlying Tomcat + `DispatcherServlet` classes by hand |
| XML-based MVC wiring (`spring-mvc-config.xml`) | `@EnableWebMvc` | A real, reproduced bug, not a preference: Spring 4.3.30's bundled CGLIB/ASM cannot generate valid proxies on JDK 21. `@EnableWebMvc` imports a framework-internal `@Configuration` class that always gets CGLIB-enhanced. See `docs/engineering_summary.md` for the full incompatibility trail and the exact fix (hand-declaring the handler-mapping/adapter beans in plain XML, which never goes through `ConfigurationClassPostProcessor`) |
| Custom `InstantJacksonModule` | `jackson-datatype-jsr310` | That module artifact isn't available offline; wrote the ~30-line `Instant` serializer/deserializer pair by hand |
| `ShortenRequestValidator` (imperative) | `@Valid` + Bean Validation (JSR-380) annotations | `hibernate-validator` isn't available offline; same rules, enforced in code instead of annotations |
| In-memory + append-log `LinkStore` | Spring Data JPA + a real database | No JDBC driver reachable offline; durable via a replayed write-ahead log instead |

**A `pom.xml` is included** for environments with real Maven Central
access (its dependency versions match the vendored jars exactly), but it
has **not been run** in this sandbox; the verified, tested path is the
shell scripts below. If you have Maven Central access, `mvn test` should
reproduce the same 34 passing tests (39 after the orchestrator
controller was added), though the CGLIB/JDK21 XML workaround still
applies regardless of how the jars are obtained (it's a
version-compatibility issue, not an availability one).

**A Maven Wrapper (`mvnw`/`mvnw.cmd`) is also included**, so a machine
that has neither Maven nor this project pre-installed can still build it
with nothing but a JDK: `./mvnw test`. These are the genuine, official
Apache Maven Wrapper scripts (Apache 2.0 licensed, fetched from a public
Spring project's repository rather than hand-written, since the wrapper
protocol involves download/checksum logic worth getting exactly right).
Modern wrapper versions (3.2+, `distributionType=only-script` in
`.mvn/wrapper/maven-wrapper.properties`) need no bootstrap jar at all --
the script itself downloads and caches the pinned Maven distribution on
first run. This was verified as far as this sandbox allows: running
`./mvnw --version` here correctly parses the properties file and
attempts the download via `wget`, failing only at the same
`repo.maven.apache.org` network boundary every other Maven-based
approach in this repo hits. On a machine with normal internet access,
that download would succeed and `./mvnw` would work standalone, no
system-wide Maven install required.

## Requirements

JDK 17+ (project targets 17 in `pom.xml`; built and tested here on JDK
21). No Maven required for the verified path — plain `javac`/`java`.

## Repo layout

```
lib/                                23 vendored jars (Spring, Tomcat, Jackson, JUnit 5)
src/main/java/com/assignment/
  shortener/
    config/          Application.java (embedded Tomcat bootstrap),
                      InstantJacksonModule.java, JacksonConfig.java
    controller/       ShortenerController.java, GlobalExceptionHandler.java
    service/           ShortenerService.java, AnalyticsService.java
    repository/         LinkStore.java (in-memory + append-log persistence)
    dto/                  request/response DTOs (Jackson-bound POJOs)
    model/                 LinkRecord.java, ClickRecord.java
    exception/              domain exceptions
    validation/              ShortenRequestValidator.java
  orchestrator/
    (DependencyGraph, ExecutionContext, OrchestrationEngine, Policies,
     Metrics, approvals -- framework-agnostic, ported unchanged)
    agents/            one class per SDLC stage
    scenarios/         five scenarios (see below)
    controller/        OrchestratorController.java (trigger scenarios over HTTP)
src/main/resources/
  spring-mvc-config.xml    XML-based Spring MVC wiring (see table above)
src/test/java/com/assignment/
  shortener/           unit tests + a real MockMvc integration test
  orchestrator/         engine tests + CodebaseReasoningAgent tests
docs/                  architecture, scenarios, engineering summary
build.sh / test.sh / run.sh / run-scenario.sh    the verified build path (macOS/Linux)
build.bat / test.bat / run.bat / run-scenario.bat    Windows equivalents (see README)
pom.xml                for environments with Maven Central access
mvnw / mvnw.cmd / .mvn/    Maven Wrapper -- ./mvnw needs only a JDK, no system Maven
```

## Setup

**macOS / Linux:**
```bash
./build.sh
```

**Windows:** three options, in order of how confident this repo's author
is in each (none of the Windows-specific paths could be executed and
verified in the Linux sandbox this was built in, unlike everything
above, which was run repeatedly end to end):

1. `mvnw.cmd test` — needs only a JDK, but pulls real dependencies from
   Maven Central, so it needs actual internet access (which a normal
   Windows machine has, unlike the sandbox this was built in).
   `pom.xml` itself was hand-written and never build-tested against
   real Maven Central, so a small dependency-resolution fix is possible.
2. `build.bat` / `test.bat` / `run.bat` / `run-scenario.bat` — native
   Windows batch equivalents of the shell scripts below, using the same
   vendored `lib\` jars, no internet required. Mirrors the shell
   scripts' logic exactly, but wasn't executable-verified here since
   this sandbox has no Windows environment to run `.bat` files in.
3. Git Bash or WSL, running the original `.sh` scripts unmodified —
   these have been run and verified repeatedly in this project's own
   development, so this is the highest-confidence Windows path if
   either is available.

If you hit an issue with any of the three, it's very likely something
that just needs a small fix rather than a sign the whole approach is
wrong — the underlying `javac`/`java` commands and vendored jars are
identical across all three.

Compiles `src/main/java` into `out/` (or `out\`) and `src/test/java`
into `out-test/`, against the vendored `lib/` classpath.

## Running the service

```bash
./run.sh
```

```bash
curl -X POST localhost:8080/api/shorten \
  -H "Content-Type: application/json" \
  -d '{"longUrl": "https://example.com/some/very/long/path"}'
# -> {"code":"aB3xY9z","shortUrl":"http://localhost:8080/aB3xY9z",...}

curl -i localhost:8080/aB3xY9z          # 302 redirect, click gets logged
curl localhost:8080/api/analytics/aB3xY9z
```

Custom alias and expiring links:

```bash
curl -X POST localhost:8080/api/shorten -H "Content-Type: application/json" \
  -d '{"longUrl": "https://example.com", "customAlias": "my-launch", "ttlSeconds": 3600}'
```

Data persists across restarts via `data/shortener.log` — verified by
creating a link, logging clicks, deactivating it, killing the process,
and confirming all three facts survived a restart.

## Running the tests

```bash
./test.sh
```

**34 tests**, run via the real JUnit 5 Platform Console Launcher:
- Unit tests for `ShortenerService` (no Spring context needed; it's
  constructor-injected and framework-agnostic)
- A real `MockMvc` integration test hitting the actual
  `ShortenerController` and `GlobalExceptionHandler`: genuine Spring MVC
  request dispatch, argument binding, and JSON serialization, not a
  hand-mocked HTTP layer
- Orchestrator engine tests (retries, rollback, fallback, gates,
  approvals, operator-triggered safe-stop, re-planning, metrics) against
  small synthetic graphs
- `CodebaseReasoningAgent` tests that assert against the real repo on
  disk; if the shortener package is restructured, these are the tripwire

## Running the five orchestrator scenarios

Two ways to run them: the command line (writes to `orchestrator-runs/`,
same as the companion builds) or HTTP (via `OrchestratorController`,
registered to the same running server as the shortener API — a real
Spring-wired integration point, not a bolt-on).

**Command line:**
```bash
./run-scenario.sh greenfield    # build the core service
./run-scenario.sh brownfield     # add custom alias + TTL, real codebase scan
./run-scenario.sh ambiguous       # underspecified ask + dynamic re-planning
./run-scenario.sh guardrail        # release blocked by an unacknowledged breaking change
./run-scenario.sh resilience         # genuine transient failure -> retry -> recovery
```

**HTTP** (with `./run.sh` running):
```bash
curl -X POST localhost:8080/api/orchestrator/scenarios/greenfield/run
curl localhost:8080/api/orchestrator/runs
curl localhost:8080/api/orchestrator/runs/<runId>/metrics
curl localhost:8080/api/orchestrator/metrics       # fleet-level, across every run this JVM has produced
```

Either way, each run writes a JSON audit log to
`orchestrator-runs/<run_id>.json`. The `testing` stage genuinely shells
out to the real JUnit 5 console launcher and parses its actual summary
line; nothing here is a canned result. See `docs/scenarios.md` for real
lineage excerpts from each.

## Documentation

- [`docs/architecture.md`](docs/architecture.md) — components,
  orchestration model, and the full CGLIB/JDK21 incompatibility story
- [`docs/scenarios.md`](docs/scenarios.md) — walkthrough of all five
  scenarios with real lineage excerpts
- [`docs/engineering_summary.md`](docs/engineering_summary.md) — plan,
  rationale, risks/trade-offs, assumptions, limitations, and every real
  bug hit and fixed during development
