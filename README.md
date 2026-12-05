# StudySync

**Team Members:** Benjamin Gong, Janelle Vilando, Quang Nguyen  
**Course:** CSCI 3021 — Internet and Web Programming (Fall 2026)  
**Deployed URL:** https://studysync-latest-tjnp.onrender.com/  
**GitHub Repository:** https://github.com/NMT-Work-1/StudySync

### Grader Test Account
* **Username:** `studysynctest`
* **Email:** `studysynctest@studysync.demo`
* **Password:** `StudySyncTest!2026`

*(Note: Because the app runs on Render's free tier, the first request after inactivity may take 30–50 seconds to wake the container.)*

---

## Overview

StudySync is an autonomous study planning web application built to help college students break down monolithic assignments into timed micro-tasks and fit them into their open calendar windows. Users enter study goals in the Agent chatbox, and the backend runs a server-side ReAct (Reason-Act-Observe) agent loop with strict argument validation, automatic `409` conflict replanning, and backend-enforced human approval before committing events to the calendar.

The application runs on a Java Jakarta EE Servlet backend (**Apache Tomcat 10.1 / 11**, containerized via `Dockerfile` on Render), a single-page HTML/CSS/JavaScript frontend (`index.html`, `style.css`, `script.js`), and a **MySQL** database (hosted on Clever Cloud free tier) connected via JDBC.

## Database and Schema

StudySync uses **MySQL** with **MySQL Connector/J (JDBC)**. All queries that include user input use `PreparedStatement`. The schema in `Database Files/studysync_database.sql` defines six relational tables:

* **`users`**: Account credentials and daily planning window (`user_id` PK, `username` unique, `email` unique, `password_hash` BCrypt hash, `study_start_time` default `'09:00:00'`, `study_end_time` default `'21:00:00'`).
* **`tasks`**: Parent tasks and nested micro-tasks (`task_id` PK, `user_id` FK, `title`, `description`, `due_date`, `status` default `'Pending'`, `is_immediate`, `duration_estimate` in minutes, `parent_task_id` self-referencing FK to `tasks(task_id)`, `priority` default `'Medium'`).
* **`brain_dumps`**: Multi-note Brain Dump workspace per user (`dump_id` PK, `user_id` FK, `title`, `content`, `category`, `tags` JSON array, `favorite`, `created_at`, `updated_at`).
* **`calendar_events`**: Scheduled study blocks and events (`event_id` PK, `user_id` FK, optional `task_id` FK, `title`, `start_time`, `end_time`, `created_at`) with a composite index on `(user_id, start_time, end_time)`.
* **`agent_messages`**: Persistent chat history between each user and the assistant (`message_id` PK, `user_id` FK with `ON DELETE CASCADE`, `role`, `content`, `created_at`).
* **`agent_logs`**: Audit log recording every AI tool call—including successes, validation errors, `409` conflicts, and rejected proposals—with `log_id` PK, `user_id` FK, `tool_name`, `input` (`JSON`), `output` (`JSON`), and `created_at`.

## Backend Configuration & Run Instructions

### 1. Environment Variables & API Key Locations
Configure the following environment variables in Render (or Apache Tomcat's `bin/setenv.sh` for local runs). Never commit credentials or API keys to version control:

* **`DB_URL`**: JDBC connection string read by `DatabaseConnection.java` (e.g., `jdbc:mysql://<host>:3306/<database>?sslMode=REQUIRED&connectionTimeZone=LOCAL`).
* **`DB_USER`**: MySQL database username read by `DatabaseConnection.java`.
* **`DB_PASSWORD`**: MySQL database password read by `DatabaseConnection.java`.
* **`GEMINI_API_KEY`**: Google Gemini API key read by `AgentServlet.java` via `System.getenv("GEMINI_API_KEY")`. For local Tomcat runs, `AgentServlet` also falls back to `~/.gemini_key` if the environment variable is unset.
* **`APP_URL`** *(optional)*: Base URL used by `AgentServlet` for internal tool servlet requests (e.g., `http://localhost:8080/StudySync`). If unset, `AgentServlet` derives it dynamically from the incoming `HttpServletRequest`.

Load the schema into MySQL (or run `Database Files/studysync_database.sql` in Clever Cloud phpMyAdmin):
```bash
mysql -u root -p < "Database Files/studysync_database.sql"
```

### 2. Building and Running
The project uses Maven (`pom.xml`) with Jakarta Servlet API 6, `Gson`, `OkHttp`, `jBCrypt`, and `mysql-connector-j`:
```bash
mvn clean package
```
* **Cloud (Render):** Built and deployed automatically via the root `Dockerfile` (Maven + `tomcat:10.1-jdk17-temurin` as `ROOT.war`).
* **Local (NetBeans / Tomcat 11):** Deploy the `.war` artifact from `/target` to Tomcat with `DB_URL`, `DB_USER`, `DB_PASSWORD`, and `GEMINI_API_KEY` (or `~/.gemini_key`) configured.

## API Endpoints & Agent Tools

| Servlet / Filter Class | URL Endpoint | HTTP Method(s) | Role / Agent Tool |
| :--- | :--- | :--- | :--- |
| `AgentServlet` | `/api/agent` | `GET`, `POST` | **ReAct Orchestrator**: Loads saved chat history (plus any active pending approval card) on `GET`; runs the Reason-Act-Observe loop against the Gemini API and dispatches validated tool calls on `POST`. |
| `AgentServlet` | `/api/agent/approvals/*` | `POST` | **Human Approval Endpoint**: Accepts `{"decision": "approve" \| "reject"}` for a single-use session-bound `approvalId`. Executes `/api/calendar/book-batch` on Approve, or rolls back temporary tasks and logs cancellation on Reject. |
| `CreateMicroTasksServlet` | `/api/tasks/create` | `POST` | **`CREATE_MICROTASK` Tool**: Accepts JSON (`parentTitle` and `subtasks[]` with `title` and `durationEstimate` in minutes) and persists parent + child tasks in `tasks`. |
| `QueryAvailabilityServlet` | `/api/calendar/free-time` | `GET` | **`QUERY_AVAILABILITY` Tool**: Accepts `startDate`, `endDate`, and `requiredMinutes`, automatically applying the user's saved study window from `users` (`study_start_time`–`study_end_time`) to return open blocks. |
| `ScheduleEventsBatchServlet` | `/api/calendar/book-batch` | `POST` | **`SCHEDULE_EVENT` Tool**: Atomically validates and books an array of study events; returns HTTP `409 Conflict` if any event overlaps an existing block. |
| `ScheduleEventServlet` | `/api/calendar/book` | `POST` | Single-event booking endpoint (`title`, `startTime`, `endTime`, optional `taskId`). |
| `CalendarServlet` | `/api/calendar` | `GET` | Retrieves scheduled calendar events for the authenticated user's Dashboard and Timeline views. |
| `TaskServlet` | `/api/tasks/*` | `GET`, `POST`, `PATCH`, `DELETE` | Full CRUD management for user tasks and nested microtasks (`PATCH /api/tasks/{parentId}/microtasks/{microtaskId}`). |
| `SettingsServlet` | `/api/settings` | `GET`, `PUT` | Reads and updates the authenticated user's daily study window (`start`, `end`). |
| `BrainDumpServlet` | `/api/notes/*` | `GET`, `POST`, `PUT`, `DELETE` | Manages the authenticated user's multi-note Brain Dump workspace (title, body, category, tags, favorite). |
| `SessionServlet` | `/api/session` | `GET` | Reports current authentication state and active user details. |
| `LoginServlet` | `/api/login` | `POST` | Verifies BCrypt credentials, rotates session ID, establishes `userId` in `HttpSession`, and rotates `X-CSRF-Token`. |
| `RegisterServlet` | `/api/register` | `POST` | Validates registration fields (15+ character password), hashes passwords with BCrypt, and creates a new user account. |
| `LogoutServlet` | `/api/logout` | `POST` | Invalidates the authenticated `HttpSession`. |
| `CsrfTokenServlet` | `/api/csrf-token` | `GET` | Returns the session's active `X-CSRF-Token` as JSON (`{"token": "..."}`) and response header. |

### Gemini Model Configuration
`AgentServlet` calls the free-tier Gemini Flash REST API (`gemini-3.5-flash-lite` / `gemini-3.6-flash` depending on free-tier latency and quota). No paid services are used anywhere in the stack.

## Agent Guardrails, Replanning & Security

* **Backend-Enforced Human Approval & Rollback:** `SCHEDULE_EVENT` never writes to `calendar_events` during the initial ReAct pass. After validating all event payloads server-side, `AgentServlet` pauses execution, generates a single-use random UUID `approvalId`, and stores the paused `PendingApproval` state (bound to `userId`, `HttpSession`, and a 10-minute expiration) in session memory. Submitting `POST /api/agent/approvals/{approvalId}` verifies session ownership, token match, and expiration, invalidates the token immediately (preventing replay attacks), and either commits `/api/calendar/book-batch` or—if rejected—deletes any temporary tasks created during that run and logs the rejection without modifying the calendar.
* **Automatic Conflict & Error Replanning:** When `/api/calendar/book-batch` returns HTTP `409 Conflict` (or any tool fails validation), `AgentServlet` logs the failure as valid JSON in `agent_logs`, appends the structured error observation to the transcript, and resumes the ReAct loop so Gemini calls `QUERY_AVAILABILITY` again and proposes a non-conflicting schedule.
* **Server-Side Validation & Execution Limits:** All tool inputs are strictly validated server-side. The ReAct loop is capped at **`MAX_STEPS = 8`** (returning HTTP `422` cleanly if reached), and Gemini calls use bounded backoff retries on HTTP `429`/`503`.
* **CSRF, Auth & XSS Protection:** `CsrfFilter` (`@WebFilter("/*")`) attaches `X-CSRF-Token` to safe requests and enforces it on all modifying requests (`POST`, `PUT`, `PATCH`, `DELETE`), returning JSON HTTP `403` on failure. `script.js` auto-fetches missing tokens via `/api/csrf-token` and retries once on `403`. All protected endpoints require an authenticated `HttpSession` (`401` otherwise), and all dynamic HTML is escaped via `escapeHTML`/`esc`.

## Team Contributions

* **Benjamin Gong:** Built and hardened `AgentServlet` (ReAct loop, Tomcat thread cleanup, `429`/`503` retries, server-side tool validation, JSON audit logging, human approval endpoint + task rollback on Reject), `CsrfFilter` JSON 403 handling, `TaskServlet` fractional-hour & JSON error fixes, and `script.js` CSRF auto-retry, microtask nesting, and live agent sync.
* **Janelle Vilando:** Designed the 6-table MySQL schema (`studysync_database.sql`), JDBC DAOs, authentication/CSRF servlets, `SettingsServlet`, agent tool servlets (`CreateMicroTasksServlet`, `QueryAvailabilityServlet`, `ScheduleEventServlet`, `ScheduleEventsBatchServlet`), multi-note `BrainDumpServlet` (`/api/notes/*`), microtask status `PATCH`, and `Dockerfile` + Render cloud deployment.
* **Quang Nguyen:** Built the foundational frontend workspace (`index.html`, `style.css`), global theme/layout styling, and the Login and Create Account authentication views.

## AI Tools Disclosure

Following course AI guidelines (Three Clear Tiers), **Google Gemini** and **ChatGPT** were used as learning, debugging, and documentation aids (no paid AI plans used):

* **Learning concepts & troubleshooting errors:** Used to understand Tomcat thread cleanup, OkHttp timeout/retry handling, Clever Cloud JDBC errors, CSRF token rotation, and ReAct loop structure across `AgentServlet.java`, `CsrfFilter.java`, `TaskServlet.java`, `script.js`, and `style.css`.
* **Syntax & edge-case review:** Used to check Gson JSON parsing patterns, SQL `PreparedStatement` constraints, and CSS Grid/Flexbox layout fixes.
* **Documentation:** Used to proofread and format this `README.md` file.
