package com.studysync.servlet;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonSyntaxException;
import com.studysync.dao.UserDAO;
import com.studysync.model.User;
import java.io.BufferedReader;
import java.io.IOException;
import java.sql.SQLException;
import java.time.LocalTime;
import java.time.format.DateTimeParseException;
import jakarta.servlet.ServletException;
import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

@WebServlet("/api/settings")
public class SettingsServlet extends HttpServlet {

    private final UserDAO userDAO = new UserDAO();
    private final Gson gson = new Gson();

    // Retrieve the user's study window
    @Override
    protected void doGet(HttpServletRequest request,
                         HttpServletResponse response)
            throws ServletException, IOException {

        response.setContentType("application/json");
        response.setCharacterEncoding("UTF-8");

        HttpSession session = request.getSession(false);

        if (session == null || session.getAttribute("userId") == null) {
            response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
            response.getWriter().write(
                    "{\"message\":\"You must be logged in.\"}");
            return;
        }

        int userId = (Integer) session.getAttribute("userId");

        try {
            User user = userDAO.getUserById(userId);

            JsonObject settings = new JsonObject();
            settings.addProperty("start", user.getStudyStartTime().substring(0, 5));
            settings.addProperty("end", user.getStudyEndTime().substring(0, 5));

            response.getWriter().write(gson.toJson(settings));

        } catch (SQLException e) {
            throw new ServletException("Database error while retrieving settings.", e);
        }
    }

    // Update the user's study window
    @Override
    protected void doPut(HttpServletRequest request,
                         HttpServletResponse response)
            throws ServletException, IOException {

        response.setContentType("application/json");
        response.setCharacterEncoding("UTF-8");

        HttpSession session = request.getSession(false);

        if (session == null || session.getAttribute("userId") == null) {
            response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
            response.getWriter().write(
                    "{\"message\":\"You must be logged in.\"}");
            return;
        }

        int userId = (Integer) session.getAttribute("userId");

        try (BufferedReader reader = request.getReader()) {

            JsonObject settings = JsonParser.parseReader(reader).getAsJsonObject();

            String start = settings.has("start")
                    ? settings.get("start").getAsString()
                    : null;

            String end = settings.has("end")
                    ? settings.get("end").getAsString()
                    : null;

            if (start == null || end == null) {
                response.sendError(HttpServletResponse.SC_BAD_REQUEST,
                        "Study start and end times are required.");
                return;
            }

            LocalTime startTime = LocalTime.parse(start);
            LocalTime endTime = LocalTime.parse(end);

            if (!startTime.isBefore(endTime)) {
                response.sendError(HttpServletResponse.SC_BAD_REQUEST,
                        "End time must be after start time.");
                return;
            }

            boolean updated = userDAO.updateStudyWindow(userId, start, end);

            if (updated) {
                response.setStatus(HttpServletResponse.SC_OK);
                response.getWriter().write(
                        "{\"message\":\"Settings saved successfully.\"}");
            } else {
                response.sendError(HttpServletResponse.SC_NOT_FOUND,
                        "User settings could not be updated.");
            }

        } catch (JsonSyntaxException | DateTimeParseException e) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST,
                    "Invalid settings format.");
        } catch (SQLException e) {
            throw new ServletException("Database error while updating settings.", e);
        }
    }
}