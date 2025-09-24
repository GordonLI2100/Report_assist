# GeminiAI Assistant

## Overview
GeminiAI is a Java-based assistant that coordinates Google Gemini-powered code generation with a lightweight HTTP server and a browser UI. Users describe desired R script changes, the backend invokes Gemini to produce updated scripts, and optional execution pipelines run those scripts locally to materialise analysis artifacts.

## Prerequisites
- Java 21 (matches the Maven `maven.compiler.release` setting)
- Maven 3.9+
- R (providing the `Rscript` CLI) available on the system `PATH`
- Google AI Studio API key exported as `GEMINI_API_KEY`

## Start From the Command Line
```bash
cd `YOUR DIRECTORY`
mvn clean package
export GEMINI_API_KEY="<your_api_key>"
java -jar target/geminiai-1.0-SNAPSHOT.jar
```

When the server reports `HTTP server started on port 8081`, open `http://localhost:8081` to reach the UI. Stop the application with `Ctrl+C`.

## Backend Architecture
- **Launcher & lifecycle**: `FrontEndLauncher` wires a `ChatAssistantFactory`, starts `FrontEndServer`, and installs shutdown hooks that stop the HTTP server, thread pool, and temporary artifacts cleanly.
- **HTTP server**: `FrontEndServer` wraps the JDK `HttpServer` on port 8081. It exposes static routes for the bundled assets (`/`, `/styles.css`, `/app.js`) and API endpoints such as `/api/chat`, `/api/run-script`, and `/api/generated-script`. Responses stream through a dedicated thread pool to keep latency low.
- **Assistant orchestration**: `LangchainAssistantFactory` loads a reference R script, instantiates Gemini chat services via LangChain4j, and routes each `ChatRequest` through a two-stage pipeline (summary then code generation). It persists sanitized scripts to `Test_folder/generated_ai_script.R` and records rich metadata with `SessionLogger`.
- **Plot metadata enrichment**: `PlotMetadataRegistry` centralises known plot configurations so that requests tagged with plot context can add helper functions and module hints before reaching the LLM.
- **R execution workflow**: `RScriptExecutor` sanitizes generated scripts, writes them to disk, executes them via `Rscript` with a five-minute timeout, and post-processes produced reports (ensuring `_ai` suffixed copies). Temporary files are cleaned on completion, and execution results return detailed diagnostics to the caller.
- **Session logging**: `SessionLogger` appends structured entries to `logs/session_logs.txt`, giving operators insight into prompts, responses, and runtime errors across environments.

## Frontend Architecture
- **Static bundle**: The UI is served from `src/main/resources/com/mycompany/resources`, consisting of `index.html`, `styles.css`, and a single-page controller in `app.js`.
- **Chat workflow**: `app.js` captures user prompts, streams incremental responses from `/api/chat`, and exposes buttons that trigger `/api/run-script` and fetch outputs from `/api/generated-script`.
- **Visualization support**: The frontend surfaces plot templates registered in the backend and presents execution results or errors inline, relying on the backend for state and file management.

Most of the business logic and integrations reside on the backend, keeping the browser layer thin and focused on interaction.