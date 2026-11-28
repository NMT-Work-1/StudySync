package com.studysync.servlet;

import jakarta.servlet.ServletException;
import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.io.IOException;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;
import com.studysync.dao.CalendarEventDAO;

@WebServlet("/api/calendar/book")
public class ScheduleEventServlet extends HttpServlet {

    private final CalendarEventDAO calendarEventDAO = new CalendarEventDAO();

    @Override
    protected void doPost(HttpServletRequest request, HttpServletResponse response)
            throws ServletException, IOException {
        
        response.setContentType("application/json");
        response.setCharacterEncoding("UTF-8");
        
        // Check if the user is logged in
        HttpSession session = request.getSession(false);

        if (session == null || session.getAttribute("userId") == null) {
            response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
            response.getWriter().write("{\"success\": false, \"message\": \"Not logged in\"}");
            return;
        }
        // Retrieve the userId
        int userId = (Integer) session.getAttribute("userId");
        
        String title = request.getParameter("title");
        String startTime = request.getParameter("startTime");
        String endTime = request.getParameter("endTime");
        String taskIdParam = request.getParameter("taskId");

        // Check required fields
        if (title == null || title.trim().isEmpty() || title.trim().length() > 255
            || startTime == null || endTime == null) {
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            response.getWriter().write(
                    "{\"success\": false, \"message\": \"Missing required fields\"}"
            );
            return;
        }

        // Convert date/time values and validate them
        LocalDateTime start;
        LocalDateTime end;
        Integer taskId = null;

        try {
            start = LocalDateTime.parse(startTime);
            end = LocalDateTime.parse(endTime);

            if (taskIdParam != null && !taskIdParam.trim().isEmpty()) {
                taskId = Integer.parseInt(taskIdParam);

                if (taskId <= 0) {
                    throw new NumberFormatException();
                }
            }

            if (!end.isAfter(start)) {
                response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
                response.getWriter().write(
                        "{\"success\": false, \"message\": \"End time must be after start time\"}"
                );
                return;
            }

        } catch (DateTimeParseException | NumberFormatException e) {
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            response.getWriter().write(
                    "{\"success\": false, \"message\": \"Invalid date, time, or task ID\"}"
            );
            return;
        }

        try {
            // Check if the task belongs to the logged-in user
            if (taskId != null
                    && !calendarEventDAO.taskBelongsToUser(taskId, userId)) {

                response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
                response.getWriter().write(
                        "{\"success\": false, \"message\": \"Task not found\"}");
                return;
            }

            // Save the calendar event
            boolean inserted = calendarEventDAO.insertEvent(
                    userId,
                    taskId,
                    title.trim(),
                    Timestamp.valueOf(start),
                    Timestamp.valueOf(end)
            );

            if (inserted) {
                response.getWriter().write(
                        "{\"success\": true, \"message\": \"Event scheduled successfully\"}");
            } else {
                response.setStatus(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
                response.getWriter().write(
                        "{\"success\": false, \"message\": \"Event could not be scheduled\"}");
            }

        } catch (SQLException e) {
            response.setStatus(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
            response.getWriter().write(
                    "{\"success\": false, \"message\": \"Database error\"}");
            throw new ServletException("Database error while scheduling event.", e);
        }
    }
}
