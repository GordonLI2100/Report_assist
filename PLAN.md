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

