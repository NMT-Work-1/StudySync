package com.studysync.servlet;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;
import com.studysync.dao.AgentLogDAO;
import com.studysync.dao.AgentMessageDAO;
import com.studysync.dao.TaskDAO;
import jakarta.servlet.ServletException;
import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.io.IOException;
import java.io.InterruptedIOException;
import java.io.Serializable;
import java.io.StringReader;
import java.net.SocketTimeoutException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;

@WebServlet(urlPatterns = {"/api/agent", "/api/agent/approvals/*"})
public class AgentServlet extends HttpServlet {

    private static final String GEMINI_URL = String.join("",
        "https://",
        "generativelanguage.googleapis.com",
        "/v1beta/models/gemini-3.5-flash-lite:generateContent?key="
);

    private static final String PENDING_APPROVAL_ATTR = "pendingAgentApproval";
    private static final int MAX_STEPS = 8;
    private static final long APPROVAL_TTL_MS = 10L * 60L * 1000L; // 10 minutes
    private static final int MAX_GEMINI_RETRIES = 2;
    
    private static final OkHttpClient CLIENT = new OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build();

    private static final String SYSTEM_INSTRUCTIONS =
        "You are the StudySync task management agent.\n" +
        "Your job is to help users manage their study goals, find free time, and schedule tasks.\n\n" +
        "Never schedule events in the past. Always interpret relative dates using today's date provided below.\n\n" +

        "You have three available tools:\n\n" +

        "1. CREATE_MICROTASK\n" +
        "Use this to break a study goal into smaller tasks.\n" +
        "Action: CREATE_MICROTASK\n" +
        "Action Input: {\"parentTitle\":\"Physics Midterm\",\"subtasks\":[{\"title\":\"Review notes\",\"durationEstimate\":30}]}\n\n" +

        "2. QUERY_AVAILABILITY\n" +
        "Use this to find available time blocks in the user's calendar.\n" +
        "Convert the requested duration into minutes.\n" +
        "Always use requiredMinutes for the duration.\n" +
        "The user's daily availability window is automatically retrieved from their saved Settings.\n" +
        "Do not provide availableFrom or availableUntil.\n" +
        "Action: QUERY_AVAILABILITY\n" +
        "Action Input: {\"startDate\":\"2026-11-14\",\"endDate\":\"2026-11-14\",\"requiredMinutes\":120}\n\n" +

        "3. SCHEDULE_EVENT\n" +
        "Use this tool to schedule multiple study sessions in one request.\n" +
        "Action: SCHEDULE_EVENT\n" +
        "Action Input: {\"events\":[...]}\n" +
        "Include an events array containing all sessions to schedule.\n" +
        "Each event requires title, startTime, and endTime.\n" +
        "Include taskId only when an existing task ID is known.\n" +
        "Use date-time format YYYY-MM-DDTHH:mm:ss.\n" +
        "Make one SCHEDULE_EVENT call for the entire approved schedule.\n" +
        "After successful scheduling, provide a Final Answer. Do not schedule again.\n\n" +

        "Choose the appropriate tool based on the user's request.\n" +
        "Return only one Action or one Final Answer per response.\n" +
        "Use the results from previous tool calls when deciding what to do next.\n" +
        "When a user asks to break down a goal, find available time, and schedule it, " +
        "create all subtasks in one call, check calendar availability in one call, " +
        "and schedule all approved sessions in one batch call.\n" +
        "Use actual task IDs and available time blocks returned by the tools. Do not invent values.\n" +
        "Call CREATE_MICROTASK only once per user goal, with all subtasks included.\n" +
        "Call QUERY_AVAILABILITY after creating the subtasks and query again only if scheduling returns a conflict.\n" +
        "Call SCHEDULE_EVENT once, including all approved sessions in the events array.\n" +
        "If any tool fails or returns an error observation, analyze the error, replan, and try an alternative valid call rather than repeating the failed input.\n" +
        "If scheduling returns a conflict, query availability again and propose a revised schedule. " +
        "Do not claim that unscheduled events were saved.\n" +
        "Do not repeat successful tool calls or actions.\n" +
        "If a tool fails and cannot be recovered, explain the issue instead of claiming the action succeeded.\n" +
        "When finished, use: Final Answer: [message to the user]\n";

    private final AgentLogDAO agentLogDAO = new AgentLogDAO();
    private final TaskDAO taskDAO = new TaskDAO();
    private final AgentMessageDAO agentMessageDAO = new AgentMessageDAO();

    // Retrieve conversation history (including any active pending approval card)
    @Override
    protected void doGet(HttpServletRequest request, HttpServletResponse response)
            throws ServletException, IOException {

        response.setContentType("application/json");
        response.setCharacterEncoding("UTF-8");

        if ("/api/agent/approvals".equals(request.getServletPath())) {
            writeError(response, HttpServletResponse.SC_METHOD_NOT_ALLOWED,
                    "Use POST to submit an approval decision.");
            return;
        }

        HttpSession session = request.getSession(false);
        if (session == null || session.getAttribute("userId") == null) {
            writeError(response, HttpServletResponse.SC_UNAUTHORIZED, "User not logged in");
            return;
        }

        int userId = (Integer) session.getAttribute("userId");

        try {
            var messages = agentMessageDAO.getMessages(userId);
            JsonArray messageArray = new JsonArray();

            for (Map<String, Object> message : messages) {
                JsonObject messageObject = new JsonObject();
                messageObject.addProperty("role", (String) message.get("role"));
                messageObject.addProperty("content", (String) message.get("content"));
                messageObject.addProperty("createdAt", String.valueOf(message.get("createdAt")));
                messageArray.add(messageObject);
            }

            // Inject active pending approval card so frontend polling keeps it visible
            Object attr = session.getAttribute(PENDING_APPROVAL_ATTR);
            if (attr instanceof PendingApproval) {
                PendingApproval pending = (PendingApproval) attr;
                if (System.currentTimeMillis() > pending.expiresAt) {
                    session.removeAttribute(PENDING_APPROVAL_ATTR);
                } else if (pending.userId == userId) {
                    JsonObject approvalMessage = new JsonObject();
                    approvalMessage.addProperty("role", "assistant");
                    approvalMessage.addProperty("approvalId", pending.approvalId);
                    approvalMessage.addProperty("status", "pending");
                    approvalMessage.addProperty("title", pending.title);
                    approvalMessage.addProperty("content", pending.content);

                    JsonArray actionsJson = new JsonArray();
                    for (String actionSummary : pending.actions) {
                        actionsJson.add(actionSummary);
                    }
                    approvalMessage.add("actions", actionsJson);
                    approvalMessage.addProperty("createdAt", pending.createdAt);

                    messageArray.add(approvalMessage);
                }
            }

            JsonObject result = new JsonObject();
            result.addProperty("success", true);
            result.add("messages", messageArray);

            response.getWriter().write(result.toString());

        } catch (SQLException e) {
            writeError(response, HttpServletResponse.SC_INTERNAL_SERVER_ERROR,
                    "Could not retrieve messages");
        }
    }

    @Override
    protected void doPost(HttpServletRequest request, HttpServletResponse response)
            throws ServletException, IOException {

        response.setContentType("application/json");
        response.setCharacterEncoding("UTF-8");

        HttpSession session = request.getSession(false);
        if (session == null || session.getAttribute("userId") == null) {
            writeError(response, HttpServletResponse.SC_UNAUTHORIZED, "User not logged in");
            return;
        }

        int userId = (Integer) session.getAttribute("userId");

        // Route approval decisions to the dedicated handler
        if ("/api/agent/approvals".equals(request.getServletPath())) {
            handleApprovalDecision(request, response, session, userId);
            return;
        }

        // Safely parse the client's JSON request
        JsonObject requestData;
        try {
            JsonElement parsed = JsonParser.parseReader(request.getReader());
            if (parsed == null || !parsed.isJsonObject()) {
                writeError(response, HttpServletResponse.SC_BAD_REQUEST, "Invalid JSON request.");
                return;
            }
            requestData = parsed.getAsJsonObject();
        } catch (Exception e) {
            writeError(response, HttpServletResponse.SC_BAD_REQUEST, "Invalid JSON request.");
            return;
        }

        String userRequest = null;
        if (requestData.has("message") && !requestData.get("message").isJsonNull()
                && requestData.get("message").isJsonPrimitive()) {
            userRequest = requestData.get("message").getAsString();
        }

        if (userRequest == null || userRequest.trim().isEmpty()) {
            writeError(response, HttpServletResponse.SC_BAD_REQUEST, "Goal is required");
            return;
        }

        userRequest = userRequest.trim();

        // Clear any stale pending approval when the user starts a new goal
        session.removeAttribute(PENDING_APPROVAL_ATTR);

        try {
            agentMessageDAO.saveMessage(userId, "user", userRequest);
        } catch (SQLException e) {
            writeError(response, HttpServletResponse.SC_INTERNAL_SERVER_ERROR,
                    "Could not save message");
            return;
        }

        String apiKey = loadApiKey();
        if (apiKey == null) {
            writeError(response, HttpServletResponse.SC_INTERNAL_SERVER_ERROR,
                    "API Key missing or unavailable");
            return;
        }

        String appUrl = resolveAppUrl(request);

        // Initialize the ReAct transcript with today's live date
        StringBuilder transcript = new StringBuilder();
        transcript.append(SYSTEM_INSTRUCTIONS)
                  .append("\nToday's date is ")
                  .append(LocalDate.now())
                  .append(".\nUser Request: ")
                  .append(userRequest)
                  .append("\n");
        System.out.println("========== STARTING REACT LOOP ==========");
        runReActLoop(request, response, session, userId, apiKey, appUrl,
            transcript, 0, new ArrayList<>());
    }

    // Handle POST /api/agent/approvals/{approvalId}
    private void handleApprovalDecision(HttpServletRequest request,
                                        HttpServletResponse response,
                                        HttpSession session,
                                        int userId) throws IOException {

        String pathInfo = request.getPathInfo();
        String approvalId = (pathInfo != null && pathInfo.startsWith("/"))
                ? pathInfo.substring(1).trim()
                : "";

        if (approvalId.isEmpty() || approvalId.contains("/")) {
            writeError(response, HttpServletResponse.SC_BAD_REQUEST,
                    "A valid approval ID is required.");
            return;
        }

        JsonObject body;
        try {
            JsonElement parsed = JsonParser.parseReader(request.getReader());
            if (parsed == null || !parsed.isJsonObject()) {
                writeError(response, HttpServletResponse.SC_BAD_REQUEST, "Invalid JSON request.");
                return;
            }
            body = parsed.getAsJsonObject();
        } catch (Exception e) {
            writeError(response, HttpServletResponse.SC_BAD_REQUEST, "Invalid JSON request.");
            return;
        }

        String decision = (body.has("decision") && !body.get("decision").isJsonNull()
                && body.get("decision").isJsonPrimitive())
                ? body.get("decision").getAsString().trim().toLowerCase()
                : "";

        if (!"approve".equals(decision) && !"reject".equals(decision)) {
            writeError(response, HttpServletResponse.SC_BAD_REQUEST,
                    "Decision must be 'approve' or 'reject'.");
            return;
        }

        Object attr = session.getAttribute(PENDING_APPROVAL_ATTR);
        if (!(attr instanceof PendingApproval)) {
            writeError(response, HttpServletResponse.SC_BAD_REQUEST,
                    "No pending approval found.");
            return;
        }

        PendingApproval pending = (PendingApproval) attr;

        if (pending.userId != userId) {
            writeError(response, HttpServletResponse.SC_FORBIDDEN,
                    "Approval does not belong to the authenticated user.");
            return;
        }

        if (!pending.approvalId.equals(approvalId)) {
            writeError(response, HttpServletResponse.SC_FORBIDDEN,
                    "Invalid or mismatched approval token.");
            return;
        }

        if (System.currentTimeMillis() > pending.expiresAt) {
            session.removeAttribute(PENDING_APPROVAL_ATTR);
            writeError(response, HttpServletResponse.SC_BAD_REQUEST,
                    "Approval request has expired.");
            return;
        }

        // Single-use token: invalidate immediately before executing anything
        session.removeAttribute(PENDING_APPROVAL_ATTR);

        String apiKey = loadApiKey();
        if (apiKey == null) {
            writeError(response, HttpServletResponse.SC_INTERNAL_SERVER_ERROR,
                    "API Key missing or unavailable");
            return;
        }

        String appUrl = resolveAppUrl(request);
        StringBuilder transcript = new StringBuilder(pending.transcript);

        if ("approve".equals(decision)) {
            boolean logged = false;
            try {
                RequestBody toolBody = RequestBody.create(
                        pending.actionInputJson,
                        MediaType.get("application/json; charset=utf-8")
                );

                String cookie = request.getHeader("Cookie");
                String csrfToken = request.getHeader("X-CSRF-Token");
                if (csrfToken == null || csrfToken.trim().isEmpty()) {
                    Object sessionCsrf = session.getAttribute("csrfToken");
                    if (sessionCsrf instanceof String) {
                        csrfToken = (String) sessionCsrf;
                    }
                }

                Request.Builder toolRequest = new Request.Builder()
                        .url(appUrl + "/api/calendar/book-batch")
                        .post(toolBody);

                if (cookie != null) {
                    toolRequest.addHeader("Cookie", cookie);
                }
                if (csrfToken != null) {
                    toolRequest.addHeader("X-CSRF-Token", csrfToken);
                }

                try (Response toolResponse = CLIENT.newCall(toolRequest.build()).execute()) {
                    String result = toolResponse.body() != null
                            ? toolResponse.body().string()
                            : "";

                    logToolCall(userId, "SCHEDULE_EVENT", pending.actionInputJson, result);
                    logged = true;

                    transcript.append("Observation: Tool returned status ")
                              .append(toolResponse.code())
                              .append(". Response: ")
                              .append(result)
                              .append("\n");

                    if (toolResponse.isSuccessful()) {
                        boolean bookedOk = false;
                        try {
                            JsonElement parsedResult = JsonParser.parseString(result);
                            if (parsedResult != null && parsedResult.isJsonObject()) {
                                JsonObject toolResult = parsedResult.getAsJsonObject();
                                bookedOk = toolResult.has("success")
                                        && !toolResult.get("success").isJsonNull()
                                        && toolResult.get("success").getAsBoolean();
                            }
                        } catch (Exception ignored) {
                            bookedOk = false;
                        }

                        if (bookedOk) {
                            transcript.append(
                                    "All events were scheduled successfully. "
                                    + "Do not schedule them again. "
                                    + "Provide a Final Answer now.\n"
                            );
                        }
                    } else if (toolResponse.code() == 409) {
                        transcript.append(
                                "Scheduling conflict detected. "
                                + "Do not repeat the same schedule. "
                                + "Use QUERY_AVAILABILITY to find another time.\n"
                        );
                    }
                }
            } catch (Exception e) {
                e.printStackTrace();
                if (!logged) {
                    logToolCall(userId, "SCHEDULE_EVENT", pending.actionInputJson,
                            buildErrorJson("Error executing SCHEDULE_EVENT: " + e.getMessage()));
                }
                transcript.append("Observation: ")
                          .append(buildErrorJson("Error executing SCHEDULE_EVENT."))
                          .append("\n");
            }
        } else {
            // User rejected: roll back any tasks created during this run and do not book events
            JsonArray deletedIds = new JsonArray();
            if (pending.createdParentTaskIds != null) {
                for (Integer parentId : pending.createdParentTaskIds) {
                    if (parentId != null && parentId > 0) {
                        try {
                            if (taskDAO.deleteTask(parentId, userId)) {
                                deletedIds.add(parentId);
                            }
                        } catch (SQLException e) {
                            e.printStackTrace();
                        }
                    }
                }
            }

            JsonObject rejectionObj = new JsonObject();
            rejectionObj.addProperty("decision", "rejected");
            rejectionObj.addProperty("status", "cancelled_by_user");
            rejectionObj.add("deletedParentTaskIds", deletedIds);
            logToolCall(userId, "SCHEDULE_EVENT", pending.actionInputJson, rejectionObj.toString());

            transcript.append("Observation: ")
                    .append(buildErrorJson(
                            "User rejected this schedule proposal. Nothing was booked and any tasks created for this request were removed. Ask if they want a different plan or conclude."
                    ))
                    .append("\n");
        }

        List<Integer> carriedTaskIds = "approve".equals(decision) && pending.createdParentTaskIds != null
                ? new ArrayList<>(pending.createdParentTaskIds)
                : new ArrayList<>();

        System.out.println("========== RESUMING REACT LOOP (Step " + (pending.currentStep + 2) + ") ==========");
        runReActLoop(request, response, session, userId, apiKey, appUrl,
                transcript, pending.currentStep + 1, carriedTaskIds);
    }

    // Shared ReAct execution loop used by both initial goals and resumed approvals
    private void runReActLoop(HttpServletRequest request,
                           HttpServletResponse response,
                           HttpSession session,
                           int userId,
                           String apiKey,
                           String appUrl,
                           StringBuilder transcript,
                           int startStep,
                           List<Integer> createdParentTaskIds) throws IOException {

        int currentStep = startStep;

        while (currentStep < MAX_STEPS) {
            System.out.println("\n--- Step " + (currentStep + 1) + " ---");

            GeminiResult geminiResult = callGeminiApi(transcript.toString(), apiKey);
            if (!geminiResult.success) {
                writeError(response, geminiResult.httpStatus, geminiResult.errorMessage);
                return;
            }

            String llmResponse = geminiResult.text;
            System.out.println("GEMINI OUTPUT:\n" + llmResponse);
            transcript.append(llmResponse).append("\n");

            String actionName = extractActionName(llmResponse);
            String finalAnswer = extractFinalAnswer(llmResponse);

            if (actionName == null && finalAnswer != null) {
                try {
                    agentMessageDAO.saveMessage(userId, "assistant", finalAnswer);
                } catch (SQLException e) {
                    writeError(response, HttpServletResponse.SC_INTERNAL_SERVER_ERROR,
                            "Could not save agent response");
                    return;
                }

                JsonObject finalResult = new JsonObject();
                finalResult.addProperty("success", true);
                finalResult.addProperty("message", finalAnswer);
                response.getWriter().write(finalResult.toString());
                return;
            }

            if ("CREATE_MICROTASK".equals(actionName)) {
                String jsonInput = extractActionInputJson(llmResponse);
                boolean logged = false;

                try {
                    if (jsonInput == null || jsonInput.isEmpty()) {
                        String err = buildErrorJson("Missing Action Input JSON for CREATE_MICROTASK.");
                        logToolCall(userId, "CREATE_MICROTASK", llmResponse, err);
                        transcript.append("Observation: ").append(err).append("\n");
                        currentStep++;
                        continue;
                    }

                    JsonElement parsedEl = JsonParser.parseString(jsonInput);
                    if (parsedEl == null || !parsedEl.isJsonObject()) {
                        String err = buildErrorJson("Action Input for CREATE_MICROTASK must be a JSON object.");
                        logToolCall(userId, "CREATE_MICROTASK", jsonInput, err);
                        transcript.append("Observation: ").append(err).append("\n");
                        currentStep++;
                        continue;
                    }

                    JsonObject taskJson = parsedEl.getAsJsonObject();
                    String validationError = validateCreateMicrotask(taskJson);
                    if (validationError != null) {
                        String err = buildErrorJson(validationError);
                        logToolCall(userId, "CREATE_MICROTASK", taskJson.toString(), err);
                        transcript.append("Observation: ").append(err).append("\n");
                        currentStep++;
                        continue;
                    }

                    RequestBody body = RequestBody.create(
                            taskJson.toString(),
                            MediaType.get("application/json; charset=utf-8")
                    );

                    String cookie = request.getHeader("Cookie");
                    String csrfToken = request.getHeader("X-CSRF-Token");

                    Request.Builder toolRequest = new Request.Builder()
                            .url(appUrl + "/api/tasks/create")
                            .post(body);

                    if (cookie != null) {
                        toolRequest.addHeader("Cookie", cookie);
                    }
                    if (csrfToken != null) {
                        toolRequest.addHeader("X-CSRF-Token", csrfToken);
                    }

                    try (Response toolResponse = CLIENT.newCall(toolRequest.build()).execute()) {
                        String result = toolResponse.body() != null
                                ? toolResponse.body().string()
                                : "";

                        logToolCall(userId, "CREATE_MICROTASK", taskJson.toString(), result);
                        logged = true;

                        if (!toolResponse.isSuccessful()) {
                            transcript.append("Observation: Tool failed with status ")
                                      .append(toolResponse.code())
                                      .append(". Response: ")
                                      .append(result)
                                      .append("\n");
                        } else {
                         try {
                             JsonElement resEl = JsonParser.parseString(result);
                             if (resEl != null && resEl.isJsonObject()) {
                                 JsonObject resObj = resEl.getAsJsonObject();
                                 if (resObj.has("parentTaskId") && resObj.get("parentTaskId").isJsonPrimitive()) {
                                     int parentId = resObj.get("parentTaskId").getAsInt();
                                     if (parentId > 0 && !createdParentTaskIds.contains(parentId)) {
                                         createdParentTaskIds.add(parentId);
                                     }
                                 }
                             }
                         } catch (Exception ignored) {
                         }

                         transcript.append("Observation: ")
                                   .append(result)
                                   .append("\n");
                     }
                    }
                } catch (Exception e) {
                    e.printStackTrace();
                    String err = buildErrorJson("Invalid JSON or error executing CREATE_MICROTASK: " + e.getMessage());
                    if (!logged) {
                        logToolCall(userId, "CREATE_MICROTASK", jsonInput != null ? jsonInput : llmResponse, err);
                    }
                    transcript.append("Observation: ").append(err).append("\n");
                }
            } else if ("QUERY_AVAILABILITY".equals(actionName)) {
                String jsonInput = extractActionInputJson(llmResponse);
                boolean logged = false;

                try {
                    if (jsonInput == null || jsonInput.isEmpty()) {
                        String err = buildErrorJson("Missing Action Input JSON for QUERY_AVAILABILITY.");
                        logToolCall(userId, "QUERY_AVAILABILITY", llmResponse, err);
                        transcript.append("Observation: ").append(err).append("\n");
                        currentStep++;
                        continue;
                    }

                    JsonElement parsedEl = JsonParser.parseString(jsonInput);
                    if (parsedEl == null || !parsedEl.isJsonObject()) {
                        String err = buildErrorJson("Action Input for QUERY_AVAILABILITY must be a JSON object.");
                        logToolCall(userId, "QUERY_AVAILABILITY", jsonInput, err);
                        transcript.append("Observation: ").append(err).append("\n");
                        currentStep++;
                        continue;
                    }

                    JsonObject inputJson = parsedEl.getAsJsonObject();
                    String validationError = validateQueryAvailability(inputJson);
                    if (validationError != null) {
                        String err = buildErrorJson(validationError);
                        logToolCall(userId, "QUERY_AVAILABILITY", inputJson.toString(), err);
                        transcript.append("Observation: ").append(err).append("\n");
                        currentStep++;
                        continue;
                    }

                    String startDate = inputJson.get("startDate").getAsString().trim();
                    String endDate = inputJson.get("endDate").getAsString().trim();
                    String requiredMinutes = String.valueOf(getStrictInt(inputJson, "requiredMinutes"));

                    // QueryAvailabilityServlet reads the user's daily window from saved Settings
                    String url = appUrl + "/api/calendar/free-time"
                            + "?startDate=" + URLEncoder.encode(startDate, StandardCharsets.UTF_8)
                            + "&endDate=" + URLEncoder.encode(endDate, StandardCharsets.UTF_8)
                            + "&requiredMinutes=" + URLEncoder.encode(requiredMinutes, StandardCharsets.UTF_8);

                    String cookie = request.getHeader("Cookie");
                    String csrfToken = request.getHeader("X-CSRF-Token");

                    Request.Builder toolRequest = new Request.Builder()
                            .url(url)
                            .get();

                    if (cookie != null) {
                        toolRequest.addHeader("Cookie", cookie);
                    }
                    if (csrfToken != null) {
                        toolRequest.addHeader("X-CSRF-Token", csrfToken);
                    }

                    try (Response toolResponse = CLIENT.newCall(toolRequest.build()).execute()) {
                        String result = toolResponse.body() != null
                                ? toolResponse.body().string()
                                : "";

                        logToolCall(userId, "QUERY_AVAILABILITY", inputJson.toString(), result);
                        logged = true;

                        if (!toolResponse.isSuccessful()) {
                            transcript.append("Observation: Tool failed with status ")
                                      .append(toolResponse.code())
                                      .append(". Response: ")
                                      .append(result)
                                      .append("\n");
                        } else {
                            transcript.append("Observation: ")
                                      .append(result)
                                      .append("\n");
                        }
                    }
                } catch (Exception e) {
                    e.printStackTrace();
                    String err = buildErrorJson("Invalid JSON or error executing QUERY_AVAILABILITY: " + e.getMessage());
                    if (!logged) {
                        logToolCall(userId, "QUERY_AVAILABILITY", jsonInput != null ? jsonInput : llmResponse, err);
                    }
                    transcript.append("Observation: ").append(err).append("\n");
                }
            } else if ("SCHEDULE_EVENT".equals(actionName)) {
                String jsonInput = extractActionInputJson(llmResponse);

                try {
                    if (jsonInput == null || jsonInput.isEmpty()) {
                        String err = buildErrorJson("Missing Action Input JSON for SCHEDULE_EVENT.");
                        logToolCall(userId, "SCHEDULE_EVENT", llmResponse, err);
                        transcript.append("Observation: ").append(err).append("\n");
                        currentStep++;
                        continue;
                    }

                    JsonElement parsedEl = JsonParser.parseString(jsonInput);
                    if (parsedEl == null || !parsedEl.isJsonObject()) {
                        String err = buildErrorJson("Action Input for SCHEDULE_EVENT must be a JSON object.");
                        logToolCall(userId, "SCHEDULE_EVENT", jsonInput, err);
                        transcript.append("Observation: ").append(err).append("\n");
                        currentStep++;
                        continue;
                    }

                    JsonObject inputJson = parsedEl.getAsJsonObject();
                    String validationError = validateScheduleEvent(inputJson);
                    if (validationError != null) {
                        // Do not ask the user to approve invalid arguments; feed error back to Gemini
                        String err = buildErrorJson(validationError);
                        logToolCall(userId, "SCHEDULE_EVENT", inputJson.toString(), err);
                        transcript.append("Observation: ").append(err).append("\n");
                        currentStep++;
                        continue;
                    }

                    // Validated schedule proposal: pause and require explicit human approval
                    JsonArray events = inputJson.getAsJsonArray("events");
                    List<String> actionSummaries = new ArrayList<>();
                    for (int i = 0; i < events.size(); i++) {
                        JsonObject ev = events.get(i).getAsJsonObject();
                        String title = ev.get("title").getAsString().trim();
                        String startStr = ev.get("startTime").getAsString().trim();
                        String endStr = ev.get("endTime").getAsString().trim();
                        DateTimeFormatter formatter =
                                DateTimeFormatter.ofPattern("h:mm a");
                        
                        String readableStart = LocalDateTime.parse(startStr).format(formatter);
                        String readableEnd = LocalDateTime.parse(endStr).format(formatter);
                        
                        actionSummaries.add(readableStart + "–" + readableEnd + " — " + title);
                    }

                    String approvalId = UUID.randomUUID().toString();
                    String summaryContent = "Here's your proposed schedule. "
                        + "Would you like me to add these events to your calendar?";

                    PendingApproval pending = new PendingApproval(
                        approvalId,
                        userId,
                        inputJson.toString(),
                        transcript.toString(),
                        currentStep,
                        System.currentTimeMillis() + APPROVAL_TTL_MS,
                        "Confirm Calendar Schedule",
                        summaryContent,
                        actionSummaries,
                        Instant.now().toString(),
                        new ArrayList<>(createdParentTaskIds)
);

                    session.setAttribute(PENDING_APPROVAL_ATTR, pending);

                    JsonObject pauseResponse = new JsonObject();
                    pauseResponse.addProperty("success", true);
                    pauseResponse.addProperty("status", "confirmation_required");
                    pauseResponse.addProperty("approvalId", approvalId);
                    pauseResponse.addProperty("message", "Approval required before scheduling events.");

                    response.setStatus(HttpServletResponse.SC_OK);
                    response.getWriter().write(pauseResponse.toString());
                    return;

                } catch (Exception e) {
                    e.printStackTrace();
                    String err = buildErrorJson("Invalid JSON in SCHEDULE_EVENT input: " + e.getMessage());
                    logToolCall(userId, "SCHEDULE_EVENT", jsonInput != null ? jsonInput : llmResponse, err);
                    transcript.append("Observation: ").append(err).append("\n");
                }
            } else {
                // Unknown tool or malformed response lacking Action / Final Answer
                String loggedToolName = (actionName != null && !actionName.isEmpty())
                        ? (actionName.length() > 100 ? actionName.substring(0, 100) : actionName)
                        : "UNKNOWN_ACTION";
                String err = buildErrorJson(
                        "Unknown or invalid Action '" + loggedToolName
                        + "'. Allowed tools: CREATE_MICROTASK, QUERY_AVAILABILITY, SCHEDULE_EVENT, or respond with Final Answer."
                );
                logToolCall(userId, loggedToolName, llmResponse, err);
                transcript.append("Observation: ").append(err).append("\n");
            }

            currentStep++;
        }

        // Execution step limit reached cleanly
        String limitMsg = "I reached the maximum number of reasoning steps (" + MAX_STEPS
                + ") before completing your request. Please try rephrasing or narrowing your goal.";
        try {
            agentMessageDAO.saveMessage(userId, "assistant", limitMsg);
        } catch (SQLException e) {
            e.printStackTrace();
        }

        JsonObject limitResult = new JsonObject();
        limitResult.addProperty("success", false);
        limitResult.addProperty("limitReached", true);
        limitResult.addProperty("error", limitMsg);

        response.setStatus(422);
        response.getWriter().write(limitResult.toString());
    }

    // Calls Gemini API with thinking-part skipping and bounded retry/backoff on 429/503
    private GeminiResult callGeminiApi(String prompt, String apiKey) {
        JsonObject textPart = new JsonObject();
        textPart.addProperty("text", prompt);
        JsonArray parts = new JsonArray();
        parts.add(textPart);
        JsonObject content = new JsonObject();
        content.add("parts", parts);
        JsonArray contents = new JsonArray();
        contents.add(content);
        JsonObject payload = new JsonObject();
        payload.add("contents", contents);

        RequestBody body = RequestBody.create(
                payload.toString(),
                MediaType.get("application/json; charset=utf-8")
        );

        long[] retryDelaysMs = {2000L, 4000L};

        for (int attempt = 0; attempt <= MAX_GEMINI_RETRIES; attempt++) {
            Request geminiRequest = new Request.Builder()
                    .url(GEMINI_URL + apiKey)
                    .post(body)
                    .build();

            try (Response geminiResponse = CLIENT.newCall(geminiRequest).execute()) {
                int status = geminiResponse.code();
                String respBody = geminiResponse.body() != null ? geminiResponse.body().string() : "";

                if (status == 429 || status == 503) {
                    if (attempt < MAX_GEMINI_RETRIES) {
                        try {
                            Thread.sleep(retryDelaysMs[attempt]);
                        } catch (InterruptedException ie) {
                            Thread.currentThread().interrupt();
                            return GeminiResult.error(503, "AI request was interrupted. Please try again.");
                        }
                        continue;
                    }
                    if (status == 429) {
                        return GeminiResult.error(429, "AI service rate limit reached. Please try again shortly.");
                    }
                    return GeminiResult.error(503, "AI service is temporarily unavailable. Please try again shortly.");
                }

                if (!geminiResponse.isSuccessful() || respBody.isEmpty()) {
                    return GeminiResult.error(HttpServletResponse.SC_BAD_GATEWAY,
                            "Error communicating with Gemini (HTTP " + status + ").");
                }

                JsonObject responseJson = JsonParser.parseString(respBody).getAsJsonObject();
                JsonArray candidates = responseJson.getAsJsonArray("candidates");
                if (candidates == null || candidates.size() == 0) {
                    return GeminiResult.error(HttpServletResponse.SC_BAD_GATEWAY,
                            "Gemini returned an empty response.");
                }

                JsonObject candidate = candidates.get(0).getAsJsonObject();
                if (!candidate.has("content") || !candidate.get("content").isJsonObject()) {
                    return GeminiResult.error(HttpServletResponse.SC_BAD_GATEWAY,
                            "Gemini response was missing content.");
                }

                JsonObject contentObj = candidate.getAsJsonObject("content");
                JsonArray responseParts = contentObj.getAsJsonArray("parts");
                if (responseParts == null || responseParts.size() == 0) {
                    return GeminiResult.error(HttpServletResponse.SC_BAD_GATEWAY,
                            "Gemini response contained no text parts.");
                }

                // Skip any Gemini 3.8 Flash thinking parts and extract actual text output
                StringBuilder textOutput = new StringBuilder();
                for (int i = 0; i < responseParts.size(); i++) {
                    JsonElement partEl = responseParts.get(i);
                    if (!partEl.isJsonObject()) {
                        continue;
                    }
                    JsonObject partObj = partEl.getAsJsonObject();
                    if (partObj.has("thought") && !partObj.get("thought").isJsonNull()
                            && partObj.get("thought").isJsonPrimitive()
                            && partObj.get("thought").getAsBoolean()) {
                        continue;
                    }
                    if (partObj.has("text") && !partObj.get("text").isJsonNull()
                            && partObj.get("text").isJsonPrimitive()) {
                        if (textOutput.length() > 0) {
                            textOutput.append("\n");
                        }
                        textOutput.append(partObj.get("text").getAsString());
                    }
                }

                if (textOutput.length() == 0) {
                    return GeminiResult.error(HttpServletResponse.SC_BAD_GATEWAY,
                            "Gemini returned no non-thought text output.");
                }

                return GeminiResult.ok(textOutput.toString().trim());

            } catch (InterruptedIOException e) {
                e.printStackTrace();
                return GeminiResult.error(HttpServletResponse.SC_GATEWAY_TIMEOUT,
                        "AI service timed out. Please try again.");
            } catch (Exception e) {
                e.printStackTrace();
                return GeminiResult.error(HttpServletResponse.SC_BAD_GATEWAY,
                        "Error communicating with Gemini.");
            }
        }

        return GeminiResult.error(HttpServletResponse.SC_SERVICE_UNAVAILABLE,
                "AI service did not respond after retries.");
    }

    // --- Validation Helpers ---

    private String validateCreateMicrotask(JsonObject json) {
        String parentTitle = getNonEmptyString(json, "parentTitle");
        if (parentTitle == null || parentTitle.length() > 150) {
            return "Invalid parentTitle: must be a non-empty string up to 150 characters.";
        }
        if (!json.has("subtasks") || json.get("subtasks").isJsonNull()
                || !json.get("subtasks").isJsonArray()) {
            return "Invalid subtasks: must be a non-empty JSON array.";
        }
        JsonArray subtasks = json.getAsJsonArray("subtasks");
        if (subtasks.size() == 0) {
            return "Invalid subtasks: array cannot be empty.";
        }
        for (int i = 0; i < subtasks.size(); i++) {
            JsonElement el = subtasks.get(i);
            if (!el.isJsonObject()) {
                return "Invalid subtask at index " + i + ": must be a JSON object.";
            }
            JsonObject sub = el.getAsJsonObject();
            String subTitle = getNonEmptyString(sub, "title");
            if (subTitle == null || subTitle.length() > 150) {
                return "Invalid subtask title at index " + i + ": must be 1-150 characters.";
            }
            Integer duration = getStrictInt(sub, "durationEstimate");
            if (duration == null || duration < 1 || duration > 480) {
                return "Invalid durationEstimate at index " + i + ": must be an integer between 1 and 480.";
            }
        }
        return null;
    }

    private String validateQueryAvailability(JsonObject json) {
        String startStr = getNonEmptyString(json, "startDate");
        String endStr = getNonEmptyString(json, "endDate");
        if (startStr == null || endStr == null) {
            return "Missing startDate or endDate (expected YYYY-MM-DD).";
        }
        try {
            LocalDate startDate = LocalDate.parse(startStr);
            LocalDate endDate = LocalDate.parse(endStr);
            if (startDate.isAfter(endDate)) {
                return "Invalid date range: startDate cannot be after endDate.";
            }
        } catch (DateTimeParseException e) {
            return "Invalid date format for startDate/endDate: expected YYYY-MM-DD.";
        }
        Integer requiredMinutes = getStrictInt(json, "requiredMinutes");
        if (requiredMinutes == null || requiredMinutes <= 0) {
            return "Invalid requiredMinutes: must be a positive integer.";
        }
        return null;
    }

    private String validateScheduleEvent(JsonObject json) {
        if (!json.has("events") || json.get("events").isJsonNull()
                || !json.get("events").isJsonArray()) {
            return "Invalid SCHEDULE_EVENT input: 'events' must be a non-empty array.";
        }
        JsonArray events = json.getAsJsonArray("events");
        if (events.size() == 0) {
            return "Invalid SCHEDULE_EVENT input: 'events' array cannot be empty.";
        }
        for (int i = 0; i < events.size(); i++) {
            JsonElement el = events.get(i);
            if (!el.isJsonObject()) {
                return "Invalid event at index " + i + ": must be a JSON object.";
            }
            JsonObject ev = el.getAsJsonObject();
            String title = getNonEmptyString(ev, "title");
            if (title == null || title.length() > 255) {
                return "Invalid event title at index " + i + ": must be 1-255 characters.";
            }
            String startStr = getNonEmptyString(ev, "startTime");
            String endStr = getNonEmptyString(ev, "endTime");
            if (startStr == null || endStr == null) {
                return "Missing startTime or endTime at index " + i + " (expected YYYY-MM-DDTHH:mm:ss).";
            }
            try {
                LocalDateTime start = LocalDateTime.parse(startStr);
                LocalDateTime end = LocalDateTime.parse(endStr);
                if (!end.isAfter(start)) {
                    return "Invalid event window at index " + i + ": endTime must be after startTime.";
                }
            } catch (DateTimeParseException e) {
                return "Invalid ISO date-time at index " + i + ": expected YYYY-MM-DDTHH:mm:ss.";
            }
            if (ev.has("taskId") && !ev.get("taskId").isJsonNull()) {
                Integer taskId = getStrictInt(ev, "taskId");
                if (taskId == null || taskId <= 0) {
                    return "Invalid taskId at index " + i + ": must be a positive integer.";
                }
            }
        }
        return null;
    }

    private String getNonEmptyString(JsonObject obj, String key) {
        if (!obj.has(key) || obj.get(key).isJsonNull() || !obj.get(key).isJsonPrimitive()) {
            return null;
        }
        JsonPrimitive prim = obj.get(key).getAsJsonPrimitive();
        if (!prim.isString()) {
            return null;
        }
        String val = prim.getAsString().trim();
        return val.isEmpty() ? null : val;
    }

    private Integer getStrictInt(JsonObject obj, String key) {
        if (!obj.has(key) || obj.get(key).isJsonNull() || !obj.get(key).isJsonPrimitive()) {
            return null;
        }
        JsonPrimitive prim = obj.get(key).getAsJsonPrimitive();
        if (!prim.isNumber()) {
            return null;
        }
        try {
            double d = prim.getAsDouble();
            if (Double.isNaN(d) || Double.isInfinite(d) || d != Math.rint(d)
                    || d < Integer.MIN_VALUE || d > Integer.MAX_VALUE) {
                return null;
            }
            return (int) d;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    // --- Safe Parsing & Logging Helpers ---

    private String extractActionName(String source) {
        if (source == null) {
            return null;
        }
        String[] lines = source.split("\\r?\\n");
        for (String line : lines) {
            String trimmed = line.trim().replaceFirst("^\\*+", "");
            if (trimmed.startsWith("Action:")) {
                String value = trimmed.substring("Action:".length()).trim();
                value = value.replace("`", "").replace("*", "").trim();
                if (!value.isEmpty()) {
                    return value;
                }
            }
        }
        return null;
    }

    private String extractFinalAnswer(String source) {
        if (source == null) {
            return null;
        }
        int markerIdx = source.indexOf("Final Answer:");
        if (markerIdx == -1) {
            return null;
        }
        return source.substring(markerIdx + "Final Answer:".length()).trim();
    }

    private String extractActionInputJson(String source) {
        if (source == null) {
            return null;
        }
        int markerIdx = source.indexOf("Action Input:");
        if (markerIdx == -1) {
            return null;
        }
        String after = source.substring(markerIdx + "Action Input:".length()).trim();

        // Strip markdown code fences (```json ... ``` or ``` ... ```)
        if (after.startsWith("```")) {
            int firstNewline = after.indexOf('\n');
            if (firstNewline != -1) {
                after = after.substring(firstNewline + 1).trim();
            } else {
                after = after.replaceFirst("^```[a-zA-Z]*", "").trim();
            }
            int closingFence = after.indexOf("```");
            if (closingFence != -1) {
                after = after.substring(0, closingFence).trim();
            }
        }

        int startBrace = after.indexOf('{');
        if (startBrace == -1) {
            return after;
        }

        int depth = 0;
        boolean inString = false;
        boolean escaped = false;
        for (int i = startBrace; i < after.length(); i++) {
            char c = after.charAt(i);
            if (inString) {
                if (escaped) {
                    escaped = false;
                } else if (c == '\\') {
                    escaped = true;
                } else if (c == '"') {
                    inString = false;
                }
            } else {
                if (c == '"') {
                    inString = true;
                } else if (c == '{') {
                    depth++;
                } else if (c == '}') {
                    depth--;
                    if (depth == 0) {
                        return after.substring(startBrace, i + 1).trim();
                    }
                }
            }
        }
        return after.substring(startBrace).trim();
    }

    // Guarantees both input and output are valid MySQL JSON before inserting into agent_logs
    private void logToolCall(int userId, String toolName, String input, String output) {
        String safeInput = ensureValidJson(input, "raw");
        String safeOutput = ensureValidJson(output, "error");
        try {
            agentLogDAO.insertLog(userId, toolName, safeInput, safeOutput);
        } catch (SQLException e) {
            e.printStackTrace();
        }
    }

    private String ensureValidJson(String value, String fallbackKey) {
        if (value != null) {
            String trimmed = value.trim();
            if (trimmed.startsWith("{") || trimmed.startsWith("[")) {
                try (JsonReader reader = new JsonReader(new StringReader(trimmed))) {
                    JsonElement el = JsonParser.parseReader(reader);
                    if (el != null && (el.isJsonObject() || el.isJsonArray())
                            && reader.peek() == JsonToken.END_DOCUMENT) {
                        return el.toString();
                    }
                } catch (Exception ignored) {
                    // Wrap non-JSON payload below
                }
            }
        }
        JsonObject wrapper = new JsonObject();
        wrapper.addProperty(fallbackKey, value == null ? "" : value);
        return wrapper.toString();
    }

    private String buildErrorJson(String errorMessage) {
        JsonObject obj = new JsonObject();
        obj.addProperty("success", false);
        obj.addProperty("error", errorMessage);
        return obj.toString();
    }

    private void writeError(HttpServletResponse response, int status, String message)
            throws IOException {
        response.setStatus(status);
        response.getWriter().write(buildErrorJson(message));
    }

    // Load Gemini API key from environment variables
    private String loadApiKey() {
        String apiKey = System.getenv("GEMINI_API_KEY");
        if (apiKey != null && !apiKey.isBlank()) {
            return apiKey.trim();
        }
        try {
            Path keyPath = Paths.get(System.getProperty("user.home"), ".gemini_key");
            String fileKey = Files.readString(keyPath, StandardCharsets.UTF_8).trim();
            return fileKey.isEmpty() ? null : fileKey;
        } catch (Exception e) {
            return null;
        }
    }

    private String resolveAppUrl(HttpServletRequest request) {
        String envUrl = System.getenv("APP_URL");
        if (envUrl != null && !envUrl.trim().isEmpty()) {
            String trimmed = envUrl.trim();
            return trimmed.endsWith("/") ? trimmed.substring(0, trimmed.length() - 1) : trimmed;
        }
        return request.getScheme() + "://" + request.getServerName()
                + ":" + request.getServerPort() + request.getContextPath();
    }

    @Override
    public void destroy() {
        if (CLIENT != null) {
            CLIENT.dispatcher().executorService().shutdown();
            CLIENT.connectionPool().evictAll();
        }
        super.destroy();
    }

    // Holds paused ReAct state inside HttpSession until approved, rejected, or expired
    private static class PendingApproval implements Serializable {
        private static final long serialVersionUID = 1L;
        final String approvalId;
        final int userId;
        final String actionInputJson;
        final String transcript;
        final int currentStep;
        final long expiresAt;
        final String title;
        final String content;
        final List<String> actions;
        final String createdAt;
        final List<Integer> createdParentTaskIds;

        PendingApproval(String approvalId, int userId, String actionInputJson,
                        String transcript, int currentStep, long expiresAt,
                        String title, String content, List<String> actions,
                        String createdAt, List<Integer> createdParentTaskIds) {
            this.approvalId = approvalId;
            this.userId = userId;
            this.actionInputJson = actionInputJson;
            this.transcript = transcript;
            this.currentStep = currentStep;
            this.expiresAt = expiresAt;
            this.title = title;
            this.content = content;
            this.actions = actions;
            this.createdAt = createdAt;
            this.createdParentTaskIds = createdParentTaskIds;
        }
    }

    private static class GeminiResult {
        final boolean success;
        final String text;
        final int httpStatus;
        final String errorMessage;

        private GeminiResult(boolean success, String text, int httpStatus, String errorMessage) {
            this.success = success;
            this.text = text;
            this.httpStatus = httpStatus;
            this.errorMessage = errorMessage;
        }

        static GeminiResult ok(String text) {
            return new GeminiResult(true, text, HttpServletResponse.SC_OK, null);
        }

        static GeminiResult error(int httpStatus, String errorMessage) {
            return new GeminiResult(false, null, httpStatus, errorMessage);
        }
    }
}
