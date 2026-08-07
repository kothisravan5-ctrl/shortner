# Architecture

Two layers, same design as the companion plain-JDK/Python builds: a real
product (`shortener/`, now on real Spring Framework + embedded Tomcat)
and a general-purpose orchestration engine (`orchestrator/`) that
happens to be demonstrated against it.

```
 shortener (the product)              orchestrator (the process)
 Spring MVC + embedded Tomcat   <----> DAG engine, agents, gates,
 shorten/redirect/analytics       reads/runs   approvals, policies, metrics
```

## The URL shortener (`com.assignment.shortener`)

Layered, Spring-idiomatic architecture:

- **`repository/LinkStore.java`** -- `@Repository` bean. In-memory
  `ConcurrentHashMap`s plus a durable append-only log, replayed on
  startup via `@PostConstruct`. See the substitution table in
  `README.md` for why this isn't Spring Data JPA.
- **`service/ShortenerService.java`, `service/AnalyticsService.java`**
  -- `@Service` beans, constructor-injected with `LinkStore`. Framework-
  free otherwise (no servlet types), so they're unit-testable without a
  Spring context at all -- see `ShortenerServiceTest`, which just calls
  `new ShortenerService(new LinkStore(null))` directly.
- **`validation/ShortenRequestValidator.java`** -- `@Component`,
  imperative validation (URL scheme, alias pattern, TTL positivity).
  Stands in for Bean Validation annotations; see README for why.
- **`controller/ShortenerController.java`** -- `@RestController`.
  Constructor-injected with the two services, the validator, and a
  `@Value`-resolved base URL. Every route matches the plain-JDK port's
  contract exactly (`POST /api/shorten`, `GET /{code}`,
  `GET /api/analytics/{code}[/events]`, `DELETE /api/links/{code}`,
  `GET /health`).
- **`controller/GlobalExceptionHandler.java`** -- `@ControllerAdvice`
  with one `@ExceptionHandler` per domain exception, mapping to the
  right HTTP status. This replaces the plain-JDK port's per-handler
  try/catch blocks entirely -- every controller method just lets a
  domain exception propagate.
- **`config/Application.java`** -- the entry point. Starts an embedded
  `org.apache.catalina.startup.Tomcat`, builds an `XmlWebApplicationContext`
  from `spring-mvc-config.xml`, registers Spring MVC's `DispatcherServlet`
  against it. This is the hand-rolled equivalent of
  `SpringApplication.run(...)`.
- **`config/InstantJacksonModule.java`** -- a small custom Jackson
  `SimpleModule` for ISO-8601 `Instant` (de)serialization, standing in
  for the unavailable `jackson-datatype-jsr310`.

## The CGLIB/JDK21 incompatibility, and why `spring-mvc-config.xml` exists

This is the single most important thing to understand about this repo's
web-layer wiring, so it's documented in three places (here, README, and
`engineering_summary.md`) rather than once.

**The bug:** Spring 4.3.30 ships its own shaded copy of CGLIB and ASM,
used to generate dynamic subclasses of `@Configuration`-annotated
classes (so that one `@Bean` method calling another on `this` still
returns the same singleton -- "full" `@Configuration` mode). That bundled
CGLIB/ASM version predates JDK 9's module system and cannot generate
valid bytecode against a JDK 21 runtime. The failure is deterministic
and 100% reproducible:

```
java.lang.IllegalArgumentException
    at org.springframework.asm.ClassVisitor.<init>(ClassVisitor.java:79)
    at org.springframework.cglib.core.DebuggingClassWriter.<init>(...)
    ...
    at org.springframework.context.annotation.ConfigurationClassEnhancer.enhance(...)
```

**Why this matters for a plain `@RestController` app with zero custom
`@Configuration` classes:** `@EnableWebMvc` itself triggers this. It's
`@Import(DelegatingWebMvcConfiguration.class)`, and
`DelegatingWebMvcConfiguration` is a real `@Configuration` class inside
`spring-webmvc.jar` -- Spring's own framework code. There is no way to
annotate your way around this from application code; the enhancement
attempt happens on a class you don't own. This was verified directly: an
isolated `AnnotationConfigApplicationContext` registering nothing but
`@EnableWebMvc` fails with the identical stack trace (see
`docs/engineering_summary.md` for the full reproduction).

Two things were tried and rejected before landing on the real fix:

1. Avoiding `@Configuration` on *my own* classes (using `@Component` +
   `@Bean` "lite mode" instead) -- this works for *my* beans, but doesn't
   help, because `@EnableWebMvc` still imports Spring's own
   `@Configuration` class regardless of anything in application code.
2. `<mvc:annotation-driven/>` (the pre-Java-config XML shorthand) -- in
   Spring 4.3.x this *also* routes through the same internal
   configuration class for consistency between the XML and
   Java-config paths, so it hits the identical failure.

**The actual fix:** hand-declare the beans `<mvc:annotation-driven/>`
would have auto-registered -- `RequestMappingHandlerMapping`,
`RequestMappingHandlerAdapter` (with the Jackson message converter
wired in), `ExceptionHandlerExceptionResolver`,
`ResponseStatusExceptionResolver`, `DefaultHandlerExceptionResolver` --
as plain `<bean class="...">` XML definitions in
`spring-mvc-config.xml`. None of these classes are themselves
`@Configuration`-annotated, so `ConfigurationClassPostProcessor` never
touches them, and no CGLIB enhancement is ever attempted. This is more
verbose than the one-line shorthand, but it's the *same underlying
machinery*, wired by hand instead of auto-registered -- verified working
end-to-end (all 5 API routes, all 34 tests, all 5 orchestrator
scenarios).

## The orchestration engine (`com.assignment.orchestrator`)

Ported from the plain-JDK build essentially unchanged -- it's
deliberately framework-agnostic (no Spring annotations anywhere in
`DependencyGraph`, `ExecutionContext`, `OrchestrationEngine`,
`Policies`, `Metrics`, or the approval providers), which is itself a
design decision worth calling out: the orchestration logic doesn't know
or care that it's driving a Spring app versus a plain-JDK one versus a
Python FastAPI one. The only change of substance: `ExecutionContext.save()`
now serializes run logs via real Jackson (`ObjectMapper`) instead of the
plain-JDK port's hand-rolled JSON writer, since real Jackson is
available in this build.

See the companion plain-JDK build's `docs/architecture.md` for the full
engine design (dependency graph / wave-based parallel execution / gates
/ retries / rollback / fallback / approvals / policies / metrics /
re-planning) -- none of that changed here. What's new in this build:

### Real repo-scanning `CodebaseReasoningAgent`

Ported with one adaptation beyond the file-path updates: the route-
extraction logic. The plain-JDK port's `HttpServerApp.java` used the
JDK's `HttpServer.createContext("path", handler)` API, so the agent
grepped for `createContext(...)` calls. This Spring build's
`ShortenerController.java` uses `@GetMapping("/path")`-style annotations
instead, so the regex was updated to match
`@(Get|Post|Put|Delete|Patch|Request)Mapping(...)` and the "is this
the HTTP layer" file check changed from `HttpServerApp.java` to
`ShortenerController.java`. Verified against the real controller: the
new pattern correctly extracts all 6 real routes
(`/health`, `/api/shorten`, `/{code:...}`, `/api/analytics/{code}`,
`/api/analytics/{code}/events`, `/api/links/{code}`).

### `TestingAgent` shells out to real JUnit 5

Instead of the plain-JDK port's hand-rolled `TestRunner`, this agent
launches the vendored `junit-platform-console-standalone` jar as a
subprocess (`java -jar ... execute --class-path ... --select-class ...
--disable-banner --details=summary`) and parses its real
"N tests successful, M tests failed" summary line. Two CLI quirks were
found and fixed while wiring this up (see `engineering_summary.md`):
the `execute` subcommand is required (bare top-level flags silently
print help instead of erroring), and `--disable-banner` only works
after that subcommand.

### `OrchestratorController`: real Spring wiring around the engine

`orchestrator/controller/OrchestratorController.java` is a
`@RestController`, registered by the same `<context:component-scan>`
that finds the shortener's controllers, exposing the orchestrator on the
same running server:

- `POST /api/orchestrator/scenarios/{name}/run` — triggers one of the
  five scenarios and returns a summary (run id, completed stages,
  succeeded/failed-terminal event counts)
- `GET /api/orchestrator/runs` — every run this JVM has produced
  (reads `RunRegistry`)
- `GET /api/orchestrator/runs/{runId}/metrics` — `Metrics.compute()`
  for one run, serialized directly (Jackson has built-in support for
  Java records since 2.12, so `Metrics.RunMetrics` needs no DTO wrapper)
- `GET /api/orchestrator/metrics` — fleet-level aggregate across every
  run

The engine and scenarios stay exactly as framework-agnostic as
described above; this controller is a thin, genuinely-Spring-wired
layer on top, not a requirement the engine has any awareness of. Tested
directly (`OrchestratorControllerTest`, calling the controller's methods
without going through MockMvc, since the point under test is "does
triggering a scenario produce a correct summary," not Spring's
request-mapping machinery — that's already covered on the shortener
side).

## Testing strategy

- **Unit tests** (`ShortenerServiceTest`) instantiate the service
  directly with no Spring context -- fast, no container startup.
- **`MockMvc` integration test** (`ShortenerControllerMockMvcTest`) uses
  `MockMvcBuilders.standaloneSetup(controller)` -- the officially
  recommended pattern for controller-focused tests. Deliberately *not*
  a full `ApplicationContext`/XML-based test, so these tests don't
  depend on embedded Tomcat or the CGLIB-avoidance wiring at all; they
  build the handler-mapping/adapter machinery directly, the same way
  `spring-mvc-config.xml` does by hand, just via MockMvc's own builder.
- **Orchestrator engine tests** (`EngineTest`) -- ported from the
  plain-JDK build's hand-rolled test framework to real JUnit 5
  (`org.junit.jupiter.api.Test` / `Assertions`), same coverage: retries,
  rollback, fallback, gates, approval rejection/grant, operator-
  triggered safe-stop, re-planning, metrics correctness including the
  replan-double-counting regression guard.
- **`CodebaseReasoningAgentTest`** -- asserts against the *real*
  `src/main/java/com/assignment/shortener` tree on disk, including a
  test that deliberately supplies an incomplete `claimed_modules` list
  and verifies the agent catches the gap
  (`scanCatchesUndeclaredImpactAgainstAnIncompleteClaim`).

## Known limitations

See `docs/engineering_summary.md#limitations` for the full list. Short
version beyond what's in the README's substitution table: `pom.xml`
hasn't been run against real Maven Central (no access to verify it
here); the `tomcat-embed-core`/`tomcat-jasper` Maven coordinates in
`pom.xml` are the *standard* embeddable-Tomcat artifacts and should be
API-compatible with the apt-vendored `tomcat9-*` jars used here, but
that specific substitution is inferred, not verified end-to-end.
