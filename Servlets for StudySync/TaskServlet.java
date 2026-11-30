package com.studysync.servlet;

import com.google.gson.Gson;
import com.studysync.dao.TaskDAO;
import com.studysync.model.Task;
import java.io.BufferedReader;
import java.io.IOException;
import java.sql.SQLException;
import java.util.List;
import jakarta.servlet.ServletException;
import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonSyntaxException;

@WebServlet("/api/tasks/*")
public class TaskServlet extends HttpServlet {

    private final TaskDAO taskDAO = new TaskDAO();
    private final Gson gson = new Gson();
    
    private Integer getUserId(HttpServletRequest request,
                            HttpServletResponse response)
          throws IOException {

        HttpSession session = request.getSession(false);

        if (session == null || session.getAttribute("userId") == null) {
            response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
            response.getWriter().write(
                    "{\"message\":\"You must be logged in.\"}");
            return null;
        }

        return (Integer) session.getAttribute("userId");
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

            JsonObject taskJson = JsonParser.parseReader(reader).getAsJsonObject();

            String title = taskJson.has("title")
                    ? taskJson.get("title").getAsString()
                    : null;

            String dueDate = taskJson.has("due")
                    ? taskJson.get("due").getAsString()
                    : null;

            Integer durationEstimate = taskJson.has("hours")
                    ? taskJson.get("hours").getAsInt() * 60
                    : null;
            
            String priority = taskJson.has("priority")
                    ? taskJson.get("priority").getAsString()
                    : "Medium";

            if (title == null || title.trim().isEmpty()) {

                response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
                response.getWriter().write(
                        "{\"message\":\"Task title is required.\"}");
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
                response.setStatus(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
                response.getWriter().write(
                        "{\"message\":\"Failed to add task.\"}");
            }

        } catch (JsonSyntaxException e) {
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            response.getWriter().write(
                    "{\"message\":\"Invalid JSON format.\"}");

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
            String id = (pathInfo != null && pathInfo.startsWith("/"))
                    ? pathInfo.substring(1)
                    : null;

            if (id == null || id.trim().isEmpty()) {
                response.sendError(HttpServletResponse.SC_BAD_REQUEST,
                        "Task ID is required.");
                return;
            }

            int taskId = Integer.parseInt(id);

            if (taskId <= 0) {
                response.sendError(HttpServletResponse.SC_BAD_REQUEST,
                        "Invalid task ID.");
                return;
            }

            try (BufferedReader reader = request.getReader()) {

                JsonObject updates = JsonParser.parseReader(reader).getAsJsonObject();
                
                if (updates.has("due")) {
                    updates.add("dueDate", updates.remove("due"));
                }

                if (updates.has("hours")) {
                    double hours = updates.remove("hours").getAsDouble();
                    updates.addProperty("durationEstimate", (int) (hours * 60));
                }

                if (updates.entrySet().isEmpty()) {
                    response.sendError(HttpServletResponse.SC_BAD_REQUEST,
                            "No task fields provided.");
                    return;
                }

                if (updates.has("title")) {
                    String title = updates.get("title").getAsString().trim();

                    if (title.isEmpty()) {
                        response.sendError(HttpServletResponse.SC_BAD_REQUEST,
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
                    response.sendError(HttpServletResponse.SC_NOT_FOUND,
                            "Task not found.");
                }
            }

        } catch (NumberFormatException e) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST,
                    "Invalid task ID.");
        } catch (JsonSyntaxException e) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST,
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
                response.sendError(HttpServletResponse.SC_BAD_REQUEST,
                        "Task ID is required.");
                return;
            }

            int taskId = Integer.parseInt(id);

            if (taskId <= 0) {
                response.sendError(HttpServletResponse.SC_BAD_REQUEST,
                        "Invalid task ID.");
                return;
            }

            boolean deleted = taskDAO.deleteTask(taskId, userId);

            if (deleted) {
                response.setStatus(HttpServletResponse.SC_OK);
                response.getWriter().write(
                        "{\"message\":\"Task deleted successfully\"}");
            } else {
                response.sendError(HttpServletResponse.SC_NOT_FOUND,
                        "Task not found.");
            }

        } catch (NumberFormatException e) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST,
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
