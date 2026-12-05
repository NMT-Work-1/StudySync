# StudySync

StudySync is a web application built to help students break down study goals into smaller micro-tasks and fit them into their schedules. Users can enter study goals into the Agent chatbox, and the backend runs a ReAct (Reason-Act-Observe) agent loop with server-side validation, conflict replanning, and backend-enforced human approval before committing events to the calendar.

The application runs on a Java Jakarta EE Servlet backend (**Apache Tomcat 10.1**), an HTML/CSS/JavaScript frontend (`index.html`, `style.css`, `script.js`), and a TiDB Cloud database (MySQL-compatible) connected via JDBC.

## Database and Schema

StudySync uses **MySQL** with **MySQL Connector/J (JDBC)**. Because tasks, settings, conversations, events, and agent audit trails all belong to individual accounts, a relational schema enforces ownership and referential integrity across six tables defined in `Database Files/studysync_database.sql`:

* **`users`**: Stores account credentials and daily planning preferences (`user_id` PK, `username` unique, `email` unique, `password_hash` BCrypt hash, `study_start_time` default `'09:00:00'`, and `study_end_time` default `'21:00:00'`).
* **`tasks`**: Stores both parent tasks and nested micro-tasks (`task_id` PK, `user_id` FK, `title`, `description`, `due_date`, `status` default `'Pending'`, `is_immediate`, `duration_estimate` in minutes, `parent_task_id` self-referencing FK to `tasks(task_id)`, and `priority` default `'Medium'`).
* **`brain_dumps`**: Stores one autosaved scratchpad note per user (`dump_id` PK, `user_id` unique FK, `content`, `updated_at`).
* **`calendar_events`**: Stores scheduled calendar blocks (`event_id` PK, `user_id` FK, optional `task_id` FK, `title`, `start_time`, `end_time`, `created_at`) with a composite index on `(user_id, start_time, end_time)` for fast overlap detection.
* **`agent_messages`**: Persists chat history between each user and the assistant (`message_id` PK, `user_id` FK with `ON DELETE CASCADE`, `role`, `content`, `created_at`).
* **`agent_logs`**: Audit log recording every AI tool call—including successes, validation errors, `409` conflicts, and rejected proposals—with `log_id` PK, `user_id` FK, `tool_name`, `input` (`JSON`), `output` (`JSON`), and `created_at`.

## Backend Configuration & Run Instructions

### 1. Environment Variables & API Key Locations
Configure the following environment variables in Apache Tomcat's `bin/setenv.sh` (never commit `setenv.sh` or API keys to version control):

* **`DB_URL`**: JDBC connection string read by `DatabaseConnection.java` (e.g., `jdbc:mysql://<host>:3306/<database>?sslMode=REQUIRED&connectionTimeZone=LOCAL`).
* **`DB_USER`**: MySQL database username read by `DatabaseConnection.java`.
* **`DB_PASSWORD`**: MySQL database password read by `DatabaseConnection.java`.
* **`APP_URL`**: Base URL used by `AgentServlet` for internal tool servlet requests (e.g., `http://localhost:8080/StudySync`). If unset or blank, `AgentServlet` derives it dynamically from the incoming `HttpServletRequest`.
* **`GEMINI_API_KEY`**: Gemini API key supplied through an environment variable. If the environment variable is not set, `AgentServlet.java` falls back to a plaintext `.gemini_key` file in the server user's home directory, read via `Paths.get(System.getProperty("user.home"), ".gemini_key")`.

Example `bin/setenv.sh`:
```sh
export DB_URL="jdbc:mysql://<host>:3306/<database>?sslMode=REQUIRED&connectionTimeZone=LOCAL"
export DB_USER="your_db_user"
export DB_PASSWORD="your_db_password"
export APP_URL="http://localhost:8080/StudySync"
```

Create the Gemini key file before starting Tomcat:
```bash
echo -n "YOUR_GEMINI_API_KEY" > ~/.gemini_key
```

Load the schema into MySQL (or run `Database Files/studysync_database.sql` in TiDB Cloud database):
```bash
mysql -h <host> -P <port> -u <username> -p < "Database Files/studysync_database.sql"
```

### 2. Building and Running
The project uses Maven (`pom.xml`) targeting Java 11 with Jakarta Servlet API 6, `Gson`, `OkHttp`, `jBCrypt`, and `mysql-connector-j`, and deploys on **Apache Tomcat 10.1**:
```bash
mvn clean package
```
Deploy the `.war` artifact from `/target` to Tomcat 10.1 or run directly from NetBeans after restarting Tomcat so `setenv.sh` is loaded.

## API Endpoints & Agent Tools

| Servlet / Filter Class | URL Endpoint | HTTP Method(s) | Role / Agent Tool |
| :--- | :--- | :--- | :--- |
| `AgentServlet` | `/api/agent` | `GET`, `POST` | **ReAct Orchestrator**: Loads saved chat history (plus any active pending approval card) on `GET`; runs the Reason-Act-Observe loop against the Gemini API and dispatches validated tool calls on `POST`. |
| `AgentServlet` | `/api/agent/approvals/*` | `POST` | **Human Approval Endpoint**: Accepts `{"decision": "approve" \| "reject"}` for a single-use session-bound `approvalId`, either executing `/api/calendar/book-batch` or logging a cancellation and resuming the ReAct loop. |
| `CreateMicroTasksServlet` | `/api/tasks/create` | `POST` | **`CREATE_MICROTASK` Tool**: Accepts JSON (`parentTitle` and `subtasks[]` with `title` and `durationEstimate` in minutes) and persists parent + child tasks in `tasks`. |
| `QueryAvailabilityServlet` | `/api/calendar/free-time` | `GET` | **`QUERY_AVAILABILITY` Tool**: Accepts `startDate`, `endDate`, and `requiredMinutes`, automatically applying the user's saved study window from `users` (`study_start_time`–`study_end_time`) to return open blocks. |
| `ScheduleEventsBatchServlet` | `/api/calendar/book-batch` | `POST` | **`SCHEDULE_EVENT` Tool**: Atomically validates and books an array of study events; returns HTTP `409 Conflict` if any event overlaps an existing block. |
| `ScheduleEventServlet` | `/api/calendar/book` | `POST` | Single-event booking endpoint (`title`, `startTime`, `endTime`, optional `taskId`). |
| `CalendarServlet` | `/api/calendar` | `GET` | Retrieves scheduled calendar events for the authenticated user's Dashboard and Timeline views. |
| `TaskServlet` | `/api/tasks/*` | `GET`, `POST`, `PATCH`, `DELETE` | Full CRUD management for user tasks (supports fractional hour durations rounded to minutes and JSON error responses). |
| `SettingsServlet` | `/api/settings` | `GET`, `PUT` | Reads and updates the authenticated user's daily study window (`start`, `end`). |
| `BrainDumpServlet` | `/api/brain-dump` | `GET`, `POST`, `PUT`, `DELETE` | Manages the authenticated user's autosaved Brain Dump scratchpad. |
| `SessionServlet` | `/api/session` | `GET` | Reports current authentication state and active user details. |
| `LoginServlet` | `/api/login` | `POST` | Verifies BCrypt credentials, rotates session ID, establishes `userId` in `HttpSession`, and rotates `X-CSRF-Token`. |
| `RegisterServlet` | `/api/register` | `POST` | Validates registration fields, hashes passwords with BCrypt, and creates a new user account. |
| `LogoutServlet` | `/api/logout` | `POST` | Invalidates the authenticated `HttpSession`. |
| `CsrfTokenServlet` | `/api/csrf-token` | `GET` | Returns the session's active `X-CSRF-Token` as JSON (`{"token": "..."}`) and response header. |

### Gemini Model Configuration
`AgentServlet` calls the Gemini Flash REST API (`gemini-3.6-flash` by default; configurable to `gemini-3.5-flash-lite` or `gemini-3.8-flash` depending on free-tier latency and availability). The response parser safely skips `thought: true` parts when reasoning models are used.

## Agent Guardrails, Replanning & Security

* **Backend-Enforced Human Approval:** `SCHEDULE_EVENT` never writes to the calendar directly during the initial ReAct pass. After validating all event payloads server-side, `AgentServlet` pauses execution, generates a single-use random UUID `approvalId`, and stores the paused `PendingApproval` state (bound to `userId`, `HttpSession`, and a 10-minute expiration) in session memory. `GET /api/agent` includes the active pending card so the frontend's 10-second poller keeps it visible. Submitting `POST /api/agent/approvals/{approvalId}` verifies session ownership, token match, and expiration, invalidates the token immediately (preventing replay attacks), and either forwards `Cookie` + `X-CSRF-Token` to `/api/calendar/book-batch` or logs the rejection without modifying the calendar.
* **Automatic Conflict & Error Replanning:** When `/api/calendar/book-batch` returns HTTP `409 Conflict` (or any tool fails validation or returns an error), `AgentServlet` records the failure as valid JSON in `agent_logs`, appends the structured error observation to the transcript, and resumes the ReAct loop so Gemini calls `QUERY_AVAILABILITY` again and proposes a non-conflicting schedule instead of crashing or fabricating success.
* **Server-Side Argument Validation & Execution Limits:** Every tool call (`CREATE_MICROTASK`, `QUERY_AVAILABILITY`, `SCHEDULE_EVENT`) is strictly validated before execution (non-empty bounded strings, valid ISO dates/times with `endTime > startTime`, positive durations). The ReAct loop is capped at **`MAX_STEPS = 8`** (returning HTTP `422` cleanly if reached without a `Final Answer`), and Gemini API calls use bounded retry/backoff (up to 2 retries on HTTP `429`/`503`) with explicit `429`/`503`/`504`/`502` JSON error responses.
* **CSRF & Session Protection:** `CsrfFilter` (`@WebFilter("/*")`) attaches an `X-CSRF-Token` header to safe requests and requires a matching `X-CSRF-Token` header on all state-changing requests (`POST`, `PUT`, `PATCH`, `DELETE`), returning structured JSON on HTTP `403`. In `script.js`, `ensureCsrfToken()` automatically fetches missing tokens via `/api/csrf-token` and performs a single token refresh + retry on `403`. All protected API endpoints require an authenticated `HttpSession` (`userId`) and return HTTP `401` JSON otherwise. All dynamic chat, approval, and task HTML is escaped through `escapeHTML`/`esc` to prevent XSS.

## Team Contributions

**[Benjamin Gong]**
Built and hardened `AgentServlet` with the Gemini API and ReAct (Plan-Act-Observe) loop, adding Tomcat 11 thread cleanup (`destroy()`), bounded timeout and `429`/`503` retry logic, server-side tool argument validation, safe MySQL JSON audit logging, and backend-enforced human approval (`POST /api/agent/approvals/*`). Also integrated frontend CSRF auto-fetching/retry, microtask nesting, and live UI refresh in `script.js`.

**[Janelle Vilando]**
Designed and evolved the MySQL database schema (`studysync_database.sql`) including `users` study-window settings, `tasks` parent-child relations and priorities, `agent_messages`, `agent_logs`, and `calendar_events`. Built `DatabaseConnection`, the DAO layer, authentication/CSRF servlets, `SettingsServlet`, and the agent tool servlets (`CreateMicroTasksServlet`, `QueryAvailabilityServlet`, `ScheduleEventServlet`, and `ScheduleEventsBatchServlet`).

**[Quang Nguyen]**
Built the StudySync frontend workspace (`index.html`, `style.css`, and `script.js`) including Dashboard, Tasks, Timeline, Brain Dump, Settings, and Agent Command views, interactive approval/result cards, background workspace polling, and end-to-end API testing.

## AI Tools Disclosure

Following course AI guidelines, **Google Gemini** and **ChatGPT** were used for debugging, design explanations, and documentation assistance:

* **Debugging & architecture:** Assisted with Tomcat 11 Jakarta EE migration, OkHttp thread/timeout tuning, Clever Cloud JDBC configuration, ReAct replanning, and session-backed human approval guardrails.
* **Code assistance:** Helped refine `Gson` JSON validation/parsing, CSRF filter JSON handling, and targeted `script.js` state synchronization fixes.
* **Documentation:** Assisted with structuring, proofreading, and syncing this `README.md` against the final servlet contracts.
