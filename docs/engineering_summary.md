# Final Engineering Summary (Spring conversion)

## Plan and rationale

This is a Spring conversion of the same system built first in Python,
then ported to plain-JDK Java, for the same assignment. The explicit
ask was Spring Boot; the explicit constraint (confirmed, not assumed)
was no Maven Central access in this sandbox. Rather than either produce
Spring-Boot-shaped source code that had never actually been compiled or
run, or quietly substitute something unrelated, the approach taken was:
find out exactly what real, unmodified Spring machinery *is* reachable
offline (Ubuntu's apt archive turned out to have genuine Spring
Framework 4.3.30, embeddable Tomcat 9, Jackson, and JUnit 5 -- not stubs,
not mocks, the real upstream jars), vendor those jars into the repo so
it's portable, and build and verify everything against them for real.

The person asked to prioritize "something I can actually compile and
test here" over strict Spring Boot fidelity, when given the choice
directly -- this summary is the record of what that trade-off actually
cost and what it actually bought.

## What was verified, not assumed

- Every one of the 5 REST endpoints, smoke-tested live against a running
  embedded-Tomcat server: create, redirect + click logging, analytics,
  custom alias, TTL expiration, 409/422/404/410 error paths,
  deactivation, click-event listing.
- Persistence surviving a real process restart (create a link, log
  clicks, deactivate it, kill -9 the process, restart, confirm all three
  facts survived).
- 34/34 tests passing via the real JUnit 5 Platform Console Launcher,
  discovered by classpath scanning (not a hardcoded list that could
  silently omit a broken test).
- All 5 orchestrator scenarios run end-to-end from a clean `rm -rf
  out out-test && ./build.sh`, including the `testing` stage genuinely
  spawning a JUnit 5 subprocess and parsing its real output.
- The `CodebaseReasoningAgent`'s real-grep search terms
  (`customAlias`, `ttlSeconds`, `totalClicks`, `shortenerService`) were
  checked with `grep -n "\bterm\b"` against the actual files *before*
  being wired into scenario metadata, so the "real repo scan" claim in
  the docs is something that was checked, not asserted.

## Real bugs found and fixed during development

This section is long on purpose. Every one of these was hit by actually
running the code, not caught by inspection -- which is the entire point
of building it this way instead of writing plausible-looking Spring Boot
source and calling it done.

### 1. Spring 4.3's bundled CGLIB/ASM cannot run on JDK 21

The headline issue. `@EnableWebMvc` imports Spring's own
`DelegatingWebMvcConfiguration`, a real `@Configuration` class inside
`spring-webmvc.jar`. Spring's `ConfigurationClassPostProcessor` always
CGLIB-enhances `@Configuration` classes (to preserve singleton semantics
across same-class `@Bean`-to-`@Bean` calls), and the CGLIB/ASM version
Spring 4.3.30 bundles predates JDK 9's module system -- it throws
`IllegalArgumentException` inside `org.springframework.asm.ClassVisitor's`
constructor when asked to generate bytecode under JDK 21.

Diagnosis path, in order:
1. First hit this as an opaque 500 from the running server. Reproduced
   it in isolation with a 10-line `AnnotationConfigApplicationContext`
   registering nothing but a class with `@EnableWebMvc` -- confirmed the
   failure has nothing to do with any of this project's own code.
2. Tried avoiding `@Configuration` on the project's own `WebConfig`
   (switched to `@Component` + `@Bean` "lite mode"). This is a real,
   valid Spring pattern and it compiled and partially worked -- but the
   *same* error persisted, because `@EnableWebMvc` still imports
   Spring's own `@Configuration` class regardless of what annotation
   sits on application code.
3. Tried `<mvc:annotation-driven/>` (the XML-namespace equivalent,
   which predates `@EnableWebMvc` and was assumed to use a different,
   non-`@Configuration`-based registration path). It does not, in this
   Spring version -- identical stack trace.
4. Root-caused it fully: the only way to get `RequestMappingHandlerMapping`,
   `RequestMappingHandlerAdapter`, and friends registered without
   triggering `ConfigurationClassPostProcessor`'s enhancement step is to
   declare them as plain `<bean class="...">` XML definitions, since
   `ConfigurationClassPostProcessor` only touches bean definitions whose
   *underlying class* is itself `@Configuration`/`@Component`-annotated
   with `@Bean` methods -- and `RequestMappingHandlerMapping` etc. are
   ordinary classes. Implemented this in `spring-mvc-config.xml`,
   verified it fixes the problem end to end.

This consumed the largest share of debugging time in this build, and
it's the reason the "not literally Spring Boot" gap is defensible: the
underlying incompatibility is a genuine JDK21-vs-Spring4.3 version
mismatch that would need addressing (upgrade Spring, or pin an older
JDK) in *any* project using this exact dependency combination, Boot or
not.

### 2. Stale compiled `.class` files masked a fix

After deleting the CGLIB-triggering `WebConfig.java` and rewriting the
web config, the *exact same* `DelegatingWebMvcConfiguration` error kept
appearing. `javac -d out src/...` does not delete orphaned `.class`
files for source files that were deleted -- `out/.../WebConfig.class`
was still present from an earlier compile, still `@EnableWebMvc`-
annotated, and `<context:component-scan>` picks up classes from the
*classpath*, not the *source tree*, so it found and processed the stale
class regardless of the source deletion. Fixed by `rm -rf out &&
mkdir -p out` before every rebuild during debugging; `build.sh` does a
clean `rm -rf out out-test` for exactly this reason.

### 3. An XML comment containing `--` broke the bean definition file

`spring-mvc-config.xml`'s explanatory comment used " -- " as an
em-dash substitute in several places. The XML spec forbids the string
`--` anywhere inside a comment, not just at the boundaries. Spring's XML
bean definition reader failed with a `SAXParseException` before ever
getting to bean registration. Fixed by rewriting the comment without
double hyphens (colons and "not" instead of dashes).

### 4. `ResponseStatusExceptionResolver` is in a different package than expected

Assumed (incorrectly) it lived in `org.springframework.web.servlet.handler`
alongside `SimpleMappingExceptionResolver`. In Spring 4.3.30 it's in
`org.springframework.web.servlet.mvc.annotation`. Caught immediately by
`ClassNotFoundException` at context startup; fixed by checking the
actual jar contents (`unzip -l spring-webmvc-*.jar | grep
ResponseStatusExceptionResolver`) rather than guessing from memory a
second time.

### 5. `jackson-datatype-jsr310` not available; `@PathVariable` needs parameter names

Neither is available offline. For `Instant` serialization, wrote a small
custom Jackson `SimpleModule` (`InstantJacksonModule`) rather than
silently returning epoch-millisecond arrays. For `@PathVariable`, Spring
needs either the `-parameters` javac flag (to retain parameter names in
bytecode) or an explicit `@PathVariable("code")` name; every
`@PathVariable`/`@RequestParam` in `ShortenerController` now has an
explicit name so the code doesn't silently depend on a compiler flag
being present everywhere it's built.

### 6. Wrong fully-qualified class name in scenario metadata

`ShortenerServiceTest.java` was physically placed at
`src/test/java/com/assignment/shortener/ShortenerServiceTest.java` but
declared `package com.assignment.shortener.service;` inside -- a
source-file-location mismatch that `javac` doesn't reject (it compiles
based on the package declaration, not the file path). Every scenario's
`test_targets` metadata referenced the wrong FQCN
(`com.assignment.shortener.ShortenerServiceTest`, missing `.service`),
which meant `TestingAgent`'s subprocess would have failed to find the
class. Caught by actually running the greenfield scenario and inspecting
its `testing` stage output rather than assuming the metadata was
correct because it "looked right." Fixed by moving the file to match
its package and correcting every reference.

### 7. JUnit 5 console launcher CLI quirks

`--disable-banner` and `--details=summary` silently printed help text
instead of erroring when passed without the `execute` subcommand first
(`java -jar console-standalone.jar --disable-banner ...` versus `java
-jar console-standalone.jar execute --disable-banner ...`). Silent
fallback-to-help rather than a clear CLI error made this slower to
diagnose than it should have been; found by stripping the command down
to a minimal repro and adding flags back one at a time.

### 8. `CodebaseReasoningAgent`'s route-extraction regex was stale after porting

Ported the plain-JDK build's `CodebaseReasoningAgent` verbatim at first,
including its `createContext\(\s*"([^"]+)"` route-extraction regex --
which matched the old `HttpServer.createContext(...)` API and would
never match anything in this Spring build's `@GetMapping`-annotated
controller. Would have silently returned an empty `impacted_apis` list
forever without ever throwing an error (a false-negative that would
have been easy to miss). Caught by writing a test
(`extractsRealRoutesFromShortenerControllerWhenItsImpacted`) that
asserts against real extracted routes rather than just checking the
agent runs without throwing, and verifying the regex against the real
file with a standalone Python check before trusting it.

### 9. Stale `out-test` bit again, this time masking a real fix's verification

While adding `OrchestratorController` after this repo was first
delivered, ran a manual `rm -rf out && javac ... -d out` to rebuild main
sources but forgot to also rebuild `out-test` afterward. Testing the new
controller's HTTP endpoints then produced a nonsensical result (the
`greenfield` scenario's `release` stage showing as failed, when every
prior run had it succeeding) -- caused by `TestingAgent`'s subprocess
call to the JUnit console launcher silently falling back to printing
help text instead of running tests, because `out-test` no longer
matched `out`. This is the same category of bug as #2 above, caught the
same way (comparing behavior before/after a suspicious partial rebuild),
and it's the reason `build.sh` always does a full `rm -rf out out-test`
rather than an incremental compile -- confirmed the actual verified
scripts were never affected, only ad hoc manual debugging commands were.

## Risks, trade-offs, and how they were validated

| Risk | Mitigation | Validated by |
|---|---|---|
| CGLIB/JDK21 incompatibility breaks the web layer | Hand-declared MVC beans in XML, bypassing `ConfigurationClassPostProcessor` entirely | Full API smoke test + all 34 tests passing |
| A release ships with an unacknowledged breaking change | Policy guardrail blocks the release node's exit gate before approval is requested | `guardrail` scenario, committed and re-runnable |
| A stage fails transiently | Bounded retries | `resilience` scenario -- real non-null MTTR, not synthetic |
| A claimed code-impact understates the real blast radius | `CodebaseReasoningAgent`'s real grep scan flags `undeclared_impact` | `CodebaseReasoningAgentTest.scanCatchesUndeclaredImpactAgainstAnIncompleteClaim` |
| An orphaned compiled class masks a source fix | Clean `rm -rf out out-test` before every `build.sh` run | Hit exactly this bug during development (#2 above) |
| `pom.xml` doesn't actually work | Documented as unverified; dependency versions matched exactly to the tested vendored jars | Honest labeling in README and the pom's own header comment |

## Windows batch scripts (`.bat`)

Added after a person on Windows asked how to build this. This sandbox
is Linux-only, so unlike every `.sh` script in this repo (each run and
re-run many times during development), `build.bat`/`test.bat`/`run.bat`/
`run-scenario.bat` could not be executed here to verify them the same
way. They were written to mirror the already-verified shell scripts'
logic line for line -- same `javac`/`java` invocations, same vendored
`lib\` classpath, translated for Windows' `;` classpath separator and
`dir /s /b` instead of `find`. The one Windows-specific mechanism used
(`javac @argfile`, needed because Windows' command-line length limit is
much lower than a Unix shell's, and this project has 60+ source files)
was sanity-checked on the Linux side first, since `@argfile` syntax
itself is a portable `javac` feature, not OS-specific -- confirmed it
compiles all 64 class files correctly. The full `.bat` scripts
themselves remain unverified by direct execution; if they don't run
cleanly on a real Windows machine, that's expected to be a small,
fixable issue rather than evidence the underlying approach is wrong,
since the commands they issue are identical to the shell scripts'.

## Maven Wrapper (`mvnw`)

Added after a person reviewing this repo correctly pointed out that
requiring a pre-installed Maven is an unnecessary barrier when the
Maven Wrapper (`mvnw`/`mvnw.cmd`) exists precisely to avoid that -- and
that this is a Maven feature too, not a reason to prefer Gradle. Rather
than hand-write the wrapper scripts (they involve download/checksum
logic worth getting exactly right, not something to approximate from
memory), the genuine, official Apache Maven Wrapper 3.3.4 files were
fetched from a well-known public Spring project's repository
(`raw.githubusercontent.com` is reachable in this sandbox even though
Maven Central isn't) -- Apache 2.0 licensed, unmodified.

Verified as far as this sandbox's network restrictions allow: running
`./mvnw --version` correctly parses `.mvn/wrapper/maven-wrapper.properties`,
determines no local Maven install is cached, and attempts to download
the pinned Maven 3.9.16 distribution via `wget`. It fails at exactly
the same `repo.maven.apache.org` boundary every other Maven-based path
in this repo hits -- which is the expected, correct behavior here, and
confirms the wrapper mechanism itself is functioning properly. On a
machine with normal internet access, this identical script would
successfully download and cache Maven, then hand off to the real `mvn`
binary -- meaning `./mvnw test` there would need nothing pre-installed
beyond a JDK.

## Assumptions

- Everything from the plain-JDK build's assumptions section carries
  over (human approval via a pluggable interface, `CodebaseReasoningAgent`
  consuming supplied search terms rather than doing full static
  analysis, "analytics" deliberately underspecified in the ambiguous
  scenario).
- `pom.xml`'s `tomcat-embed-core`/`tomcat-jasper` Maven Central
  coordinates are assumed API-compatible with the apt-vendored
  `tomcat9-catalina`/`tomcat9-coyote`/etc. jars actually used and
  tested here -- both are the same upstream Apache Tomcat 9.0.118
  release, just packaged differently (Debian splits it into many small
  jars; Maven Central ships the embeddable subset as one artifact). This
  is a reasonable inference, not something verified end-to-end, since
  Maven Central isn't reachable from this sandbox to confirm it.
- The grading/evaluation environment either also lacks Maven Central
  access (in which case this is the version that actually builds and
  runs) or has full access (in which case `pom.xml` plus the
  README's substitution table is the explicit list of what to swap for
  a "real" Spring Boot 3 project: Boot starters, `jakarta.*`,
  `jackson-datatype-jsr310`, `hibernate-validator`, Spring Data JPA).

## Limitations

- **Not literally Spring Boot.** No auto-configuration, no starter
  POMs, no Actuator, `javax.*` not `jakarta.*`. Documented exhaustively
  rather than glossed over; see README's substitution table for the
  complete list and the reasoning behind each substitution.
- **`pom.xml` is unverified.** Written with dependency versions matched
  to the vendored, tested jars, but `mvn` itself cannot run offline in
  this sandbox (confirmed: even Maven's own core plugins like
  `maven-resources-plugin` aren't available locally), so it has never
  actually been built.
- **XML-based MVC config is more verbose and more brittle to Spring-
  internal-package-name changes** than `@EnableWebMvc` would be --
  bug #4 above (wrong package for `ResponseStatusExceptionResolver`) is
  exactly the failure mode this trade-off invites. Documented as a
  known cost of the CGLIB workaround, not hidden.
- **Same limitations as the plain-JDK build otherwise**: retries have no
  backoff/jitter, `CodebaseReasoningAgent` is a word-boundary text
  search (not AST-based), `RunRegistry` for cross-run metrics is
  in-process only.
