package com.studysync.servlet;

import java.io.IOException;
import java.sql.SQLException;
import jakarta.servlet.ServletException;
import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import com.google.gson.JsonArray;
import com.google.gson.JsonParser;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.List;
import com.studysync.dao.TaskDAO;
import com.studysync.model.Task;

@WebServlet("/api/tasks/create")
public class CreateMicroTasksServlet extends HttpServlet {

    // Create a DAO instance to handle database operations
    private final TaskDAO taskDAO = new TaskDAO();
    
    @Override
    protected void doPost(HttpServletRequest request, HttpServletResponse response)
            throws ServletException, IOException {

        response.setContentType("application/json");
        response.setCharacterEncoding("UTF-8");

        // Check if the user is logged in
        HttpSession session = request.getSession(false);
        if (session == null || session.getAttribute("userId") == null) {
                response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
                response.getWriter().write("{\"success\": false, \"error\": \"User not logged in\"}");
                return;
        }
        // Retrieve the userId        
        int userId = (Integer) session.getAttribute("userId");
        
        JsonObject jsonObject;

        // Read the JSON request from the agent
        try {
            jsonObject = JsonParser.parseReader(request.getReader())
                    .getAsJsonObject();
        } catch (RuntimeException e) {
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            response.getWriter().write(
                    "{\"success\": false, \"error\": \"Invalid JSON input\"}");
            return;
        }
            
            //Validate the parent task title
            if (!jsonObject.has("parentTitle")
                || jsonObject.get("parentTitle").isJsonNull()
                || !jsonObject.get("parentTitle").isJsonPrimitive()
                || !jsonObject.get("parentTitle").getAsJsonPrimitive().isString()
                || jsonObject.get("parentTitle").getAsString().trim().isEmpty()
                || jsonObject.get("parentTitle").getAsString().trim().length() > 255) {

                response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
                response.getWriter().write("{\"success\": false, \"error\": \"Invalid parent task title\"}");
                return;
            }

            String parentTitle = jsonObject.get("parentTitle").getAsString().trim();
            
            //Validate the subtasks array
            if (!jsonObject.has("subtasks") || jsonObject.get("subtasks").isJsonNull() 
                || !jsonObject.get("subtasks").isJsonArray()) {
                
                response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
                response.getWriter().write("{\"success\": false, \"error\": \"Invalid subtasks array\"}");
                return;
            }
            //Retrieve subtasks array
            JsonArray jsonArray = jsonObject.getAsJsonArray("subtasks");
           
            if (jsonArray.isEmpty()) {

                response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
                response.getWriter().write("{\"success\": false, \"error\": \"No subtasks provided\"}");
                return;
            }

            // Store validated subtasks as Task objects
            List<Task> subtasks = new ArrayList<>();
            
            // Validate each subtask before saving
            try {
                for (JsonElement element: jsonArray) {
                    if(!element.isJsonObject()) {
                        throw new IllegalArgumentException();
                    }  
                    
                    JsonObject subtask = element.getAsJsonObject();
                    if (!subtask.has("title") || !subtask.has("durationEstimate")
                        || subtask.get("title").isJsonNull() || subtask.get("durationEstimate").isJsonNull()
                        || !subtask.get("title").isJsonPrimitive()
                        || !subtask.get("title").getAsJsonPrimitive().isString()
                        || subtask.get("title").getAsString().trim().isEmpty()
                        || subtask.get("title").getAsString().trim().length() > 255
                        || !subtask.get("durationEstimate").isJsonPrimitive()
                        || !subtask.get("durationEstimate").getAsJsonPrimitive().isNumber()) {

                        throw new IllegalArgumentException();
                    }
                    // Retrieve the validated subtask details
                    int durationEstimate = subtask.get("durationEstimate").getAsInt();

                    if (durationEstimate <= 0) {
                        throw new IllegalArgumentException();
                    }
    
                    String title = subtask.get("title").getAsString().trim();
    
                    Task newTask = new Task(
                            0, userId, title,
                            null, null, "Pending",
                            false, durationEstimate, null
                    );
    
                    subtasks.add(newTask);
                }
            } catch (RuntimeException e) {
                response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
                response.getWriter().write("{\"success\": false, \"error\": \"Invalid subtask data\"}");
                return;
            }
        
            try {
                // Insert the parent and subtasks through the DAO
                int[] taskIds = taskDAO.insertParentAndSubtasks(
                        userId, parentTitle, subtasks);
                
                // Build the JSON response 
                JsonObject result = new JsonObject();
                JsonArray subtaskIDs = new JsonArray();
                result.addProperty("success", true);
                result.addProperty("parentTaskId", taskIds[0]);

                for (int i = 1; i < taskIds.length; i++) {
                    subtaskIDs.add(taskIds[i]);
                }
                
                result.add("subtaskIds", subtaskIDs);
    
                response.getWriter().write(result.toString());
            } catch (SQLException e) {
                // Return an error if a database operation fails
                response.setStatus(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
                response.getWriter().write("{\"success\": false, \"error\": \"Database error\"}");
                throw new ServletException(
                        "Database error while creating microtasks.", e);
            } 
    }
}
