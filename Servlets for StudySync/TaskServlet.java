package com.studysync.servlet;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonSyntaxException;
import com.studysync.dao.TaskDAO;
import com.studysync.model.Task;
import jakarta.servlet.ServletException;
import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.io.BufferedReader;
import java.io.IOException;
import java.sql.SQLException;
import java.util.List;

@WebServlet("/api/tasks/*")
public class TaskServlet extends HttpServlet {

    private final TaskDAO taskDAO = new TaskDAO();
    private final Gson gson = new Gson();

    private Integer getUserId(HttpServletRequest request,
                              HttpServletResponse response)
            throws IOException {

        HttpSession session = request.getSession(false);

        if (session == null || session.getAttribute("userId") == null) {
            writeJsonError(response, HttpServletResponse.SC_UNAUTHORIZED,
                    "You must be logged in.");
            return null;
        }

        return (Integer) session.getAttribute("userId");
    }

    private void writeJsonError(HttpServletResponse response, int status, String message)
            throws IOException {
        JsonObject err = new JsonObject();
        err.addProperty("success", false);
        err.addProperty("error", message);
        response.setStatus(status);
        response.getWriter().write(err.toString());
    }

    // Retrieve tasks
    @Override
    protected void doGet(HttpServletRequest request, HttpServletResponse response)
            throws ServletException, IOException {

        response.setContentType("application/json");
        response.setCharacterEncoding("UTF-8");

        Integer userId = getUserId(request, response);

        if (userId == null) {
            return;
        }

        try {
            List<Task> tasks = taskDAO.getTasksByUserId(userId);
            response.getWriter().write(gson.toJson(tasks));

        } catch (SQLException e) {
            throw new ServletException("Database error while retrieving tasks.", e);
        }
    }

    // Add a task
    @Override
    protected void doPost(HttpServletRequest request, HttpServletResponse response)
            throws ServletException, IOException {

        response.setContentType("application/json");
        response.setCharacterEncoding("UTF-8");

        Integer userId = getUserId(request, response);

        if (userId == null) {
            return;
        }

        try (BufferedReader reader = request.getReader()) {

            JsonElement parsed = JsonParser.parseReader(reader);
            if (parsed == null || !parsed.isJsonObject()) {
                writeJsonError(response, HttpServletResponse.SC_BAD_REQUEST,
                        "Invalid JSON format.");
                return;
            }

            JsonObject taskJson = parsed.getAsJsonObject();

            String title = (taskJson.has("title") && !taskJson.get("title").isJsonNull())
                    ? taskJson.get("title").getAsString()
                    : null;

            String dueDate = (taskJson.has("due") && !taskJson.get("due").isJsonNull())
                    ? taskJson.get("due").getAsString()
                    : null;

            Integer durationEstimate = null;
            if (taskJson.has("hours") && !taskJson.get("hours").isJsonNull()) {
                double hours = taskJson.get("hours").getAsDouble();
                durationEstimate = (int) Math.round(hours * 60.0);
            }

            String priority = (taskJson.has("priority") && !taskJson.get("priority").isJsonNull())
                    ? taskJson.get("priority").getAsString()
                    : "Medium";

            if (title == null || title.trim().isEmpty()) {
                writeJsonError(response, HttpServletResponse.SC_BAD_REQUEST,
                        "Task title is required.");
                return;
            }

            Task newTask = new Task(
                    0,
                    userId,
                    title.trim(),
                    null,
                    dueDate,
                    "Pending",
                    false,
                    durationEstimate,
                    null
            );

            newTask.setPriority(priority);

            int taskId = taskDAO.insertTask(newTask);

            if (taskId != -1) {
                response.setStatus(HttpServletResponse.SC_CREATED);
                response.getWriter().write(
                        "{\"message\":\"Task added successfully\","
                        + "\"taskId\":" + taskId + "}");
            } else {
                writeJsonError(response, HttpServletResponse.SC_INTERNAL_SERVER_ERROR,
                        "Failed to add task.");
            }

        } catch (JsonSyntaxException | NumberFormatException
                 | IllegalStateException | UnsupportedOperationException e) {
            writeJsonError(response, HttpServletResponse.SC_BAD_REQUEST,
                    "Invalid JSON format.");

        } catch (SQLException e) {
            throw new ServletException("Database error while adding task.", e);
        }
    }

    // Update a task
    protected void doPatch(HttpServletRequest request, HttpServletResponse response)
            throws ServletException, IOException {

        response.setContentType("application/json");
        response.setCharacterEncoding("UTF-8");

        Integer userId = getUserId(request, response);

        if (userId == null) {
            return;
        }

        try {
            String pathInfo = request.getPathInfo();

            // Check for microtask update requests
            if (pathInfo != null && pathInfo.matches("/\\d+/microtasks/\\d+")) {
                String[] ids = pathInfo.split("/");
            
                int parentTaskId = Integer.parseInt(ids[1]);
                int microtaskId = Integer.parseInt(ids[3]);
            
                try (BufferedReader reader = request.getReader()) {

                    JsonElement parsed = JsonParser.parseReader(reader);
                
                    if (parsed == null || !parsed.isJsonObject()) {
                        writeJsonError(response, HttpServletResponse.SC_BAD_REQUEST,
                                "Invalid JSON format.");
                        return;
                    }
                
                    JsonObject updates = parsed.getAsJsonObject();
                
                    if (!updates.has("status") || updates.get("status").isJsonNull()) {
                        writeJsonError(response, HttpServletResponse.SC_BAD_REQUEST,
                                "Microtask status is required.");
                        return;
                    }
                
                    String status = updates.get("status").getAsString();
                
                    if (!status.equals("Completed") && !status.equals("Pending")) {
                        writeJsonError(response, HttpServletResponse.SC_BAD_REQUEST,
                                "Invalid microtask status.");
                        return;
                    }
                
                    boolean updated = taskDAO.updateMicrotaskStatus(
                            microtaskId, parentTaskId, userId, status);
                
                    if (updated) {
                        response.setStatus(HttpServletResponse.SC_OK);
                        response.getWriter().write(
                                "{\"message\":\"Microtask updated successfully\"}");
                    } else {
                        writeJsonError(response, HttpServletResponse.SC_NOT_FOUND,
                                "Microtask not found.");
                    }
                }
                return;
            }
            
            String id = (pathInfo != null && pathInfo.startsWith("/"))
                    ? pathInfo.substring(1)
                    : null;

            if (id == null || id.trim().isEmpty()) {
                writeJsonError(response, HttpServletResponse.SC_BAD_REQUEST,
                        "Task ID is required.");
                return;
            }

            int taskId = Integer.parseInt(id);

            if (taskId <= 0) {
                writeJsonError(response, HttpServletResponse.SC_BAD_REQUEST,
                        "Invalid task ID.");
                return;
            }

            try (BufferedReader reader = request.getReader()) {

                JsonElement parsed = JsonParser.parseReader(reader);
                if (parsed == null || !parsed.isJsonObject()) {
                    writeJsonError(response, HttpServletResponse.SC_BAD_REQUEST,
                            "Invalid JSON format.");
                    return;
                }

                JsonObject updates = parsed.getAsJsonObject();

                if (updates.has("due")) {
                    updates.add("dueDate", updates.remove("due"));
                }

                if (updates.has("hours")) {
                    JsonElement hoursEl = updates.remove("hours");
                    if (!hoursEl.isJsonNull()) {
                        double hours = hoursEl.getAsDouble();
                        updates.addProperty("durationEstimate", (int) Math.round(hours * 60.0));
                    }
                }

                if (updates.entrySet().isEmpty()) {
                    writeJsonError(response, HttpServletResponse.SC_BAD_REQUEST,
                            "No task fields provided.");
                    return;
                }

                if (updates.has("title")) {
                    if (updates.get("title").isJsonNull()) {
                        writeJsonError(response, HttpServletResponse.SC_BAD_REQUEST,
                                "Task title cannot be empty.");
                        return;
                    }
                    String title = updates.get("title").getAsString().trim();

                    if (title.isEmpty()) {
                        writeJsonError(response, HttpServletResponse.SC_BAD_REQUEST,
                                "Task title cannot be empty.");
                        return;
                    }

                    updates.addProperty("title", title);
                }

                boolean updated = taskDAO.updateTaskFields(updates, taskId, userId);

                if (updated) {
                    response.setStatus(HttpServletResponse.SC_OK);
                    response.getWriter().write(
                            "{\"message\":\"Task updated successfully\"}");
                } else {
                    writeJsonError(response, HttpServletResponse.SC_NOT_FOUND,
                            "Task not found.");
                }
            }

        } catch (NumberFormatException e) {
            writeJsonError(response, HttpServletResponse.SC_BAD_REQUEST,
                    "Invalid task ID.");
        } catch (JsonSyntaxException | IllegalStateException
                 | UnsupportedOperationException e) {
            writeJsonError(response, HttpServletResponse.SC_BAD_REQUEST,
                    "Invalid JSON format.");
        } catch (SQLException e) {
            throw new ServletException("Database error while updating tasks.", e);
        }
    }

    // Delete a task
    @Override
    protected void doDelete(HttpServletRequest request, HttpServletResponse response)
            throws ServletException, IOException {

        response.setContentType("application/json");
        response.setCharacterEncoding("UTF-8");

        Integer userId = getUserId(request, response);

        if (userId == null) {
            return;
        }

        try {
            String pathInfo = request.getPathInfo();
            String id = (pathInfo != null && pathInfo.startsWith("/"))
                    ? pathInfo.substring(1)
                    : null;

            if (id == null || id.trim().isEmpty()) {
                writeJsonError(response, HttpServletResponse.SC_BAD_REQUEST,
                        "Task ID is required.");
                return;
            }

            int taskId = Integer.parseInt(id);

            if (taskId <= 0) {
                writeJsonError(response, HttpServletResponse.SC_BAD_REQUEST,
                        "Invalid task ID.");
                return;
            }

            boolean deleted = taskDAO.deleteTask(taskId, userId);

            if (deleted) {
                response.setStatus(HttpServletResponse.SC_OK);
                response.getWriter().write(
                        "{\"message\":\"Task deleted successfully\"}");
            } else {
                writeJsonError(response, HttpServletResponse.SC_NOT_FOUND,
                        "Task not found.");
            }

        } catch (NumberFormatException e) {
            writeJsonError(response, HttpServletResponse.SC_BAD_REQUEST,
                    "Invalid task ID.");
        } catch (SQLException e) {
            throw new ServletException("Database error while deleting tasks.", e);
        }
    }

    // Route PATCH requests to doPatch()
    @Override
    protected void service(HttpServletRequest request, HttpServletResponse response)
            throws ServletException, IOException {

        if ("PATCH".equalsIgnoreCase(request.getMethod())) {
            doPatch(request, response);
        } else {
            super.service(request, response);
        }
    }
}
