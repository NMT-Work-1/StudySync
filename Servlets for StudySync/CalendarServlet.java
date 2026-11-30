
package com.studysync.servlet;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.studysync.dao.CalendarEventDAO;

import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

import java.time.format.DateTimeFormatter;
import java.io.IOException;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.List;
import java.util.Map;

@WebServlet("/api/calendar")
public class CalendarServlet extends HttpServlet {

    private final CalendarEventDAO calendarEventDAO =
            new CalendarEventDAO();

    // Retrieve calendar events for the logged-in user
    @Override
    protected void doGet(HttpServletRequest request,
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
            // Retrieve the user's calendar events
            List<Map<String, Object>> events =
                    calendarEventDAO.getCalendarEventsByUserId(userId);

            JsonArray eventsArray = new JsonArray();

            // Convert database records into JSON
            for (Map<String, Object> event : events) {

                JsonObject eventJson = new JsonObject();

                Timestamp startTime = (Timestamp) event.get("startTime");
                Timestamp endTime = (Timestamp) event.get("endTime");

                eventJson.addProperty("id", (Integer) event.get("eventId"));
                eventJson.addProperty("taskId", (Integer) event.get("taskId"));
                eventJson.addProperty("title", (String) event.get("title"));

                eventJson.addProperty(
                        "date",
                        startTime.toLocalDateTime().toLocalDate().toString()
                );

                eventJson.addProperty(
                        "start",
                        startTime.toLocalDateTime().toLocalTime()
                                .format(DateTimeFormatter.ofPattern("HH:mm"))
                );

                eventJson.addProperty(
                        "end",
                        endTime.toLocalDateTime().toLocalTime()
                                .format(DateTimeFormatter.ofPattern("HH:mm"))
                );

                eventJson.addProperty("type", "booked");
                eventJson.addProperty("description", "");

                eventsArray.add(eventJson);
            }

            JsonObject result = new JsonObject();
            result.addProperty("success", true);
            result.add("events", eventsArray);

            response.getWriter().write(result.toString());

        } catch (SQLException e) {

            response.setStatus(
                    HttpServletResponse.SC_INTERNAL_SERVER_ERROR
            );

            response.getWriter().write(
                    "{\"success\":false,\"error\":\"Unable to retrieve calendar events.\"}"
            );
        }
    }
}
