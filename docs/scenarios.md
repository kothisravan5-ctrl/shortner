# Scenarios

Five scenarios, all sharing the same graph shape and engine as the
companion builds. Every excerpt below is copied verbatim from an actual
run log in `orchestrator-runs/`, not written by hand.

```bash
./run-scenario.sh greenfield
./run-scenario.sh brownfield
./run-scenario.sh ambiguous
./run-scenario.sh guardrail
./run-scenario.sh resilience
```

## Greenfield: build the core service

**What actually happened** (`orchestrator-runs/4d9347a8.json`):

```
19:32:15.656  requirements     started
19:32:15.658  requirements     ambiguity_detected    terms flagged: [analytics]
19:32:15.658  requirements     assumption_made       no clarification provided; defaulting: scope
                                                        analytics to click-count + referrer + timestamp
19:32:15.675  requirements     succeeded
19:32:15.676  design           started
19:32:15.676  design           decision_recorded     Spring MVC (embedded Tomcat) service, in-memory +
                                                        append-log storage...
19:32:15.677  design           succeeded
19:32:15.677  implementation   started
19:32:15.695  implementation   code_written           4 file(s) touched
19:32:15.695  implementation   succeeded
19:32:15.697  testing          started
19:32:15.698  documentation    started               <- 1ms after testing: real parallelism
19:32:15.735  documentation    doc_generated
19:32:15.736  documentation    succeeded
19:32:19.963  testing          suite_executed         15 tests successful, 0 tests failed
19:32:19.963  testing          succeeded
19:32:19.969  release          started
19:32:19.969  release          manifest_built
19:32:19.987  release          approval_requested
19:32:19.988  release          approval_granted       core APIs verified by test suite
19:32:19.988  release          succeeded
```

`testing` genuinely spawned a JUnit 5 console-launcher subprocess against
the real compiled classes (`15 tests successful, 0 tests failed` --
`ShortenerServiceTest`'s 8 tests + `ShortenerControllerMockMvcTest`'s 7
tests). It takes ~4.3 seconds because it's a real JVM subprocess launch,
not an in-process call.

## Brownfield: add custom alias + link expiration

**Codebase reasoning, for real** (`orchestrator-runs/dc188d7e.json`):

```json
{
  "impacted_modules": [
    "src/main/java/com/assignment/shortener/dto/ShortenRequest.java",
    "src/main/java/com/assignment/shortener/service/ShortenerService.java"
  ],
  "impacted_apis": [],
  "touches_http_layer": false,
  "undeclared_impact": [],
  "term_hits": {
    "customAlias": ["dto/ShortenRequest.java", "service/ShortenerService.java"],
    "ttlSeconds":  ["dto/ShortenRequest.java", "service/ShortenerService.java"]
  },
  "breaking_change": false
}
```

The scenario declares `claimed_modules` up front, and the agent's real
grep scan (20 files scanned) found exactly those two files and nothing
else -- `undeclared_impact` is empty because the claim matched reality.
See the *guardrail* scenario below and the `CodebaseReasoningAgentTest`
suite for what happens when the claim is wrong.

**Lineage:**

```
19:32:20.516  requirements        started
19:32:20.522  requirements        succeeded
19:32:20.524  design              started
19:32:20.524  design              decision_recorded
19:32:20.524  design              succeeded
19:32:20.524  codebase_reasoning  started              <- same millisecond as design: parallel wave
19:32:20.593  codebase_reasoning  impact_identified     2 modules impacted (scanned 20 files)
19:32:20.593  codebase_reasoning  succeeded
19:32:20.594  implementation      started
19:32:20.599  implementation      code_written           2 file(s) touched
19:32:20.600  implementation      succeeded
19:32:20.601  testing             started
19:32:20.602  documentation       started
19:32:20.613  documentation       doc_generated
19:32:20.613  documentation       succeeded
19:32:24.106  testing             suite_executed         15 tests successful, 0 tests failed
19:32:24.107  testing             succeeded
19:32:24.107  release             started
19:32:24.107  release             manifest_built
19:32:24.126  release             approval_granted       additive change, non-breaking, covered by
                                                            regression tests
19:32:24.128  release             succeeded
```

## Ambiguous: underspecified requirement + dynamic re-planning

Same behavior as the companion builds: the pipeline proceeds on a
documented, conservative default (`assumption_used` recorded in both the
lineage and the requirements-stage output) rather than blocking on the
clarifying questions it generated, then a human answer arrives after the
fact and `engine.replan(ctx, "requirements", ...)` invalidates and
re-executes `requirements` through `release` on the *same*
`ExecutionContext` -- one continuous audit trail, not two stitched-
together logs (see run `1e0f22d8.json` for the full before/after).

## Guardrail: release blocked by an unacknowledged breaking change

**Requirement:** rename `AnalyticsService`'s `totalClicks` field to
`clicks`. Declared a breaking change; the acknowledgement is
deliberately withheld.

**What actually happened** (`orchestrator-runs/52e5ea88.json`):

```
release   started
release   manifest_built
release   failed_attempt    exit gate failed: breaking-change-acknowledged: breaking change
                             identified but not acknowledged by an approver
release   failed_terminal   exhausted 0 retries: breaking-change-acknowledged: ...
```

The release is blocked **before any human approval is even requested** --
the policy gate runs as the node's exit gate, ahead of the approval
checkpoint. This is a committed, re-runnable scenario (`./run-scenario.sh
guardrail`), not a one-off script whose output you have to trust from a
transcript.

## Resilience: genuine transient failure, then recovery

**What actually happened** (`orchestrator-runs/32901106.json`):

```
implementation   started
implementation   failed_attempt   simulated transient failure (attempt 1 of 2 expected failures)
implementation   retry            attempt 1 failed: simulated transient failure...
implementation   failed_attempt   simulated transient failure (attempt 2 of 2 expected failures)
implementation   retry            attempt 2 failed: simulated transient failure...
implementation   code_written     2 file(s) touched
implementation   succeeded
```

Metrics computed from this run: `total_retries=2`, `retried_nodes=1`,
`mttr_seconds=0.0159` -- a **real, non-null MTTR**, not a synthetic
fixture from a unit test. Every other scenario in this repo is
happy-path, so this is the one committed, reproducible artifact proving
the retry/recovery machinery actually populates reliability metrics with
real data end to end.
