# Project Architecture Overview

## System Summary
This application combines a lightweight Java HTTP service, a browser-based chat interface, and a collection of domain-specific datasets to deliver a local AI assistant experience. The backend mediates every conversation with the OpenAI Responses API, streams generated text back to the browser, and exposes curated tooling that can inspect static datasets or run short R snippets. Frontend assets render the chat experience, handle file uploads, and maintain session state via fetch calls to the backend.

## High-Level Components
- **Backend runtime (`src/main/java/com/mycompany/mavenproject1/`)**: The entry class initializes the OpenAI client (via SimpleOpenAI), registers the tool catalog, and starts the embedded HTTP server. Conversation state (response IDs) is cached so that follow-up calls maintain context. Shutdown hooks ensure remote sessions are cleaned up when the JVM exits.
- **HTTP interface (`FrontEndServer.java`)**: Wraps the JDK `HttpServer` to expose:
  - Root page plus CSS/JS assets (`/`, `/styles.css`, `/app.js`).
  - Read-only file serving under `/static/` rooted at `agent-static/`.
  - `/api/chat` for streaming assistant replies, including recursive handling when tool calls are triggered.
  - `/api/reset` to wipe prior conversation IDs and start fresh.
- **Tool implementations (`AgentTools.java`)**: Houses three capabilities exposed to the model:
  - Directory listing restricted to `agent-static/`.
  - Image access that returns base64 data URLs while enforcing path safety and allowed file types.
  - R execution through `Rscript`/`R`, scoped to the static directory and guarded by lightweight path checks plus timeouts. Temporary files are deleted once the subprocess completes.
- **Frontend bundle (`src/main/resources/`)**:
  - `index.html` defines the chat layout, templates for user/bot messages, attachment preview UI, and theme toggle.
  - `styles.css` manages dark/light themes and responsive layout within the chat container.
  - `app.js` wires up message submission, drag/drop uploads, reset handling, and incremental rendering of streamed responses using the Fetch streaming reader and Marked for Markdown support.
  - The inline script in `index.html` applies the saved theme before the page paints to avoid flicker.
- **Prompts & workflow guides (`src/main/resources/Other/`)**: Text and R reference files (system prompt, instructions, example R script) loaded at startup to seed the assistant’s instructions and provide workflow guidance to users.
- **Static datasets (`agent-static/`)**: Domain assets the tools read. The directory hosts CSV outputs, JSON config snippets, images, and R artifacts. Backend tooling treats this directory as read-only and normalizes any client paths that reference it.
- **Build & execution**: `pom.xml` targets Java 21, depends on `io.github.sashirestela:simple-openai`, and packages a shaded jar. `mvn exec:java` launches the local server at port 8081, while `mvn clean package` emits `target/mavenproject1-1.0-SNAPSHOT.jar`.

## Runtime Data Flow
1. **Initialization**: The entry class loads the system prompt from resources, enumerates available CSV files for contextual instructions, constructs the OpenAI client, and registers tool definitions before spinning up the HTTP server.
2. **Frontend load**: Browser hits `/` and receives `index.html`, `styles.css`, `app.js`. The UI immediately displays a welcome message, attaches handlers for submit/upload/reset, and remembers the default markup for future resets.
3. **User interaction**: Submitting a message (optionally with an image) sends a `text/plain` POST to `/api/chat`. Image uploads are converted client-side into data URLs so the backend receives either plain text or a prefixed `img ...` payload.
4. **Model request & streaming**: The backend composes a `ResponseRequest` with the current instructions, conversation history reference (response ID), and declared tools. It opens a streaming connection to the Responses API, relays text deltas back to the browser, and logs lifecycle events for debugging.
5. **Tool invocation loop**: When the model requests a tool, the backend executes the Java implementation, collects the outputs, and sends a follow-up call that includes the tool results. If an image was requested, the data URL is sent back as a subsequent user message to the model so that it can produce a description.
6. **Static content delivery**: Any user-initiated fetch to `/static/...` streams files from `agent-static/`, with mime-type sniffing and path normalization to prevent directory traversal.
7. **Reset flow**: The frontend reset button triggers `/api/reset`, which clears stored response IDs locally and remotely. The UI swaps back to the initial message template and clears any staged attachments.

## Replication Guide (Dependency-Agnostic)
To recreate this project with a different OpenAI client library or SDK, retain the logical structure while swapping the API integration tier:
1. **Project bootstrap**: Scaffold a Java 21 Maven (or Gradle) project. Mirror the package structure (`com.mycompany.mavenproject1`) so resource loading and static path resolution continue to work. Add your chosen AI SDK as a dependency.
2. **AI client wrapper**: Implement a thin adapter around the new SDK that can:
   - Initialize with `OPENAI_API_KEY` from the environment.
   - Submit streaming chat/response requests with tool metadata.
   - Delete or close response/conversation state on shutdown.
   Keep the interface surface aligned with what the HTTP handler expects (stream of events yielding text tokens plus tool-call notifications).
3. **Tool bridge**: Reuse the existing `AgentTools` structure but swap any SDK-specific functional interfaces with equivalents from the new dependency. Ensure each tool can be registered with the SDK’s tooling API and retains the same IO contract (inputs, outputs, security guards).
4. **HTTP server**: Copy the `FrontEndServer` patterns: route registration, streaming proxy logic, tool follow-up handling, and static file serving. If the new SDK exposes different event types, adapt the event loop that watches for output text vs. tool requests, but preserve the method of writing incremental bytes to the response stream.
5. **Frontend assets**: No changes are required unless the backend endpoints change. Ensure `/api/chat`, `/api/reset`, and `/static/` remain consistent so the JavaScript continues to work unchanged.
6. **Static assets & prompts**: Duplicate the `agent-static/` datasets and `Other/` prompt files. The system prompt loader relies on the classpath resource lookup; confirm the files are packaged under `src/main/resources/Other/` in the new project.
7. **Build scripts**: Update `pom.xml` (or Gradle build file) with the new dependency coordinates. Keep the exec plugin or equivalent run configuration targeting the entry class, and retain the shade or uber-jar packaging step if you need a self-contained jar.
8. **Environment & testing**: Require `OPENAI_API_KEY` before runtime. Add unit tests under `src/test/java/com/mycompany/mavenproject1/` for tool classes and HTTP handlers, mocking the new SDK. Execute `mvn test` then `mvn exec:java` to validate the clone.

Following this blueprint preserves the user-facing behavior—browser chat UI, streaming model replies, static dataset tooling—while enabling substitution of the underlying OpenAI client implementation.
