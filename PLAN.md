# Script-Driven Report Workflow Plan

- [ ] Capture current workflow requirements
  - [ ] Confirm `Test_folder/script.R` is the authoritative report generator
  - [ ] Note iframe usage of `Test_folder/Analysis_Report.html` in `index.html`
  - [ ] Record existing backend tooling limits (`AgentTools.ExecR`, etc.)

- [ ] Extend backend assistant context
  - [ ] Load `Test_folder/script.R` and embed it in the system prompt on startup/reset
  - [ ] Document expectations for scripted edits (e.g., use dedicated tools, avoid partial diffs)

- [ ] Implement guarded report-edit tools
  - [ ] Add read/write helpers scoped to `Test_folder/script.R`
  - [ ] Preserve backups or deltas for safety
  - [ ] Enforce UTF-8 text validation and directory whitelisting

- [ ] Support full report regeneration
  - [ ] Add a tool that runs `Rscript script.R` with timeout + stdout/stderr capture
  - [ ] Surface success/failure markers for the assistant (`[[refresh-report]]` sentinel)

- [ ] Keep frontend synchronized
  - [ ] Update `app.js` streaming handler to watch for the sentinel token
  - [ ] Force iframe reload with cache busting and reapply sizing observer

- [ ] Validation & safety
  - [ ] Manually exercise edit + run cycle end-to-end
  - [ ] Add lightweight logging around tool use for debugging
  - [ ] Define rollback path (restore backup script, disable new tools)


## Backend Design Notes
- During startup/reset, read `Test_folder/script.R` from disk and inject its contents into a `@SystemMessage` (or `.systemMessage(...)`) so the assistant has the canonical script body in context.
- Create helper constants for `REPORT_DIR` (`Paths.get("Test_folder")` relative to project root) and `REPORT_SCRIPT`/`REPORT_HTML` so tooling references stay consistent.
- Introduce a small utility (e.g., `ReportScriptManager`) responsible for:
  - Resolving absolute paths safely.
  - Loading current script text (UTF-8) and caching a backup before writes.
  - Writing updated script content atomically (temp file + replace) to guard against crashes mid-write.
- Register new LangChain4j tools that delegate to `ReportScriptManager`:
  - `read_report_script() -> String`
  - `write_report_script(new_content: String) -> String` with line-ending normalization and backup note.
  - `run_report_script(timeoutSec?: Int) -> String` executing `Rscript script.R` in `REPORT_DIR` and returning stdout/stderr plus success marker.
- After `run_report_script` succeeds, include a sentinel token (`[[refresh-report]]`) in the tool output so the assistant can echo it back to the user response without guessing timing.


## Frontend Integration Notes
- Enhance `handleStreamingResponse` to inspect the fully accumulated assistant text (and optionally incremental chunks) for directive tokens like `[[refresh-report]]`.
- On detection, call a new `reloadReportFrame()` helper that:
  - Appends a cache-busting query param (e.g., `?ts=${Date.now()}`) to the iframe `src` while preserving the base path.
  - Reapplies `adjustReportFrameHeight()` after the frame loads to avoid leftover whitespace.
- Ensure directives are removed or hidden from the rendered Markdown so users do not see the raw sentinel text.
- Guard against multiple detections in a single message to avoid redundant reloads (use a boolean flag per response).


## Validation & Rollback
- Dry-run new tools via unit-style manual calls (e.g., curl) to confirm permission checks and backup behavior before exposing to the assistant.
- After integrating frontend sentinel handling, verify report refresh by editing `script.R`, running the tool, and ensuring the iframe reloads without whitespace regression.
- Log key events (tool invocation, script write success/failure, report run outcome) to simplify debugging.
- Maintain `.bak` copies of the script for quick manual restoration; provide a README note describing recovery steps.