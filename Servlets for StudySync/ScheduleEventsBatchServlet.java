
package com.studysync.servlet;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonSyntaxException;
import com.studysync.dao.CalendarEventDAO;

import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

import java.io.BufferedReader;
import java.io.IOException;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@WebServlet("/api/calendar/book-batch")
public class ScheduleEventsBatchServlet extends HttpServlet {

    private final CalendarEventDAO calendarEventDAO =
            new CalendarEventDAO();

    // Schedule multiple approved calendar events
    @Override
    protected void doPost(HttpServletRequest request,
                          HttpServletResponse response)
            throws IOException {

        response.setContentType("application/json");
        response.setCharacterEncoding("UTF-8");

        // Check whether the user is logged in
        HttpSession session = request.getSession(false);

        if (session == null || session.getAttribute("userId") == null) {
            response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
            response.getWriter().write(
                    "{\"success\":false,\"error\":\"Authentication required.\"}"
            );
            return;
        }

        int userId = (Integer) session.getAttribute("userId");

        try {
            // Read the JSON request
            StringBuilder requestBody = new StringBuilder();

            try (BufferedReader reader = request.getReader()) {
                String line;

                while ((line = reader.readLine()) != null) {
                    requestBody.append(line);
                }
            }

            JsonObject json = JsonParser.parseString(
                    requestBody.toString()
            ).getAsJsonObject();

            JsonArray eventsArray = json.getAsJsonArray("events");

            if (eventsArray == null || eventsArray.size() == 0) {
                response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
                response.getWriter().write(
                        "{\"success\":false,\"error\":\"No events provided.\"}"
                );
                return;
            }

            // Prepare events for the DAO
            List<Map<String, Object>> events = new ArrayList<>();

            for (int i = 0; i < eventsArray.size(); i++) {

                JsonObject event = eventsArray.get(i).getAsJsonObject();

                if (!event.has("title")
                        || !event.has("startTime")
                        || !event.has("endTime")) {

                    response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
                    response.getWriter().write(
                            "{\"success\":false,\"error\":\"Each event requires a title, start time, and end time.\"}"
                    );
                    return;
                }

                String title = event.get("title").getAsString().trim();
                String startValue = event.get("startTime").getAsString();
                String endValue = event.get("endTime").getAsString();

                if (title.isEmpty() || title.length() > 255) {
                    response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
                    response.getWriter().write(
                            "{\"success\":false,\"error\":\"Invalid event title.\"}"
                    );
                    return;
                }

                // Validate event date and time
                LocalDateTime startTime =
                        LocalDateTime.parse(startValue);

                LocalDateTime endTime =
                        LocalDateTime.parse(endValue);

                if (!endTime.isAfter(startTime)) {
                    response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
                    response.getWriter().write(
                            "{\"success\":false,\"error\":\"Event end time must be after start time.\"}"
                    );
                    return;
                }

                // Check whether the task belongs to this user
                Integer taskId = null;

                if (event.has("taskId") && !event.get("taskId").isJsonNull()) {

                    taskId = event.get("taskId").getAsInt();

                    if (taskId <= 0
                            || !calendarEventDAO.taskBelongsToUser(taskId, userId)) {

                        response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
                        response.getWriter().write(
                                "{\"success\":false,\"error\":\"Invalid task ID.\"}"
                        );
                        return;
                    }
                }

                Map<String, Object> eventData = new HashMap<>();

                eventData.put("title", title);
                eventData.put("taskId", taskId);
                eventData.put("startTime", Timestamp.valueOf(startTime));
                eventData.put("endTime", Timestamp.valueOf(endTime));

                events.add(eventData);
            }

            // Save all events together
            boolean saved = calendarEventDAO.insertEvents(userId, events);

            if (!saved) {
                response.setStatus(HttpServletResponse.SC_CONFLICT);
                response.getWriter().write(
                        "{\"success\":false,\"error\":\"A scheduling conflict was detected. Please check availability again.\"}"
                );
                return;
            }

            response.getWriter().write(
                    "{\"success\":true,\"message\":\"All approved events were scheduled.\",\"count\":"
                    + events.size() + "}"
            );

        } catch (DateTimeParseException | NumberFormatException
                 | JsonSyntaxException | IllegalStateException
                 | UnsupportedOperationException e) {

            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            response.getWriter().write(
                    "{\"success\":false,\"error\":\"Invalid request data.\"}"
            );

        } catch (SQLException e) {

            response.setStatus(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
            response.getWriter().write(
                    "{\"success\":false,\"error\":\"Database error while scheduling events.\"}"
            );
        }
    }
}
