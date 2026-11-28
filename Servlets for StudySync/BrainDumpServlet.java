
package com.studysync.servlet;

import com.google.gson.Gson;
import com.studysync.dao.BrainDumpDAO;
import com.studysync.model.BrainDump;
import java.io.IOException;
import java.sql.SQLException;
import java.util.List;
import jakarta.servlet.ServletException;
import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

@WebServlet("/api/brain-dump")
public class BrainDumpServlet extends HttpServlet {

    private final BrainDumpDAO brainDumpDAO = new BrainDumpDAO();
    private final Gson gson = new Gson();

    // Retrieve all saved notes
    @Override
    protected void doGet(HttpServletRequest request,
                         HttpServletResponse response)
            throws ServletException, IOException {

        if (!checkSession(request, response)) {
            return;
        }

        int userId = (Integer) request.getSession(false)
                .getAttribute("userId");

        try {
            List<BrainDump> notes = brainDumpDAO.getNotesByUserId(userId);
            sendJson(response, HttpServletResponse.SC_OK, notes);

        } catch (SQLException e) {
            sendError(response, HttpServletResponse.SC_INTERNAL_SERVER_ERROR,
                    "Failed to retrieve notes.");
        }
    }

    // Create a new note
    @Override
    protected void doPost(HttpServletRequest request,
                          HttpServletResponse response)
            throws ServletException, IOException {

        if (!checkSession(request, response)) {
            return;
        }

        int userId = (Integer) request.getSession(false)
                .getAttribute("userId");

        BrainDumpRequest body = gson.fromJson(
                request.getReader(), BrainDumpRequest.class);

        if (body == null || body.title == null || body.content == null
                || body.title.trim().isEmpty()) {
            sendError(response, HttpServletResponse.SC_BAD_REQUEST,
                    "A title and content are required.");
            return;
        }

        try {
            int dumpId = brainDumpDAO.createNote(
                    userId, body.title.trim(), body.content);

            sendJson(response, HttpServletResponse.SC_CREATED,
                    new NoteResponse(true, dumpId, null));

        } catch (SQLException e) {
            sendError(response, HttpServletResponse.SC_INTERNAL_SERVER_ERROR,
                    "Failed to create note.");
        }
    }

    // Update an existing note
    @Override
    protected void doPut(HttpServletRequest request,
                         HttpServletResponse response)
            throws ServletException, IOException {

        if (!checkSession(request, response)) {
            return;
        }

        int userId = (Integer) request.getSession(false)
                .getAttribute("userId");

        BrainDumpRequest body = gson.fromJson(
                request.getReader(), BrainDumpRequest.class);

        if (body == null || body.dumpId <= 0
                || body.title == null || body.content == null
                || body.title.trim().isEmpty()) {
            sendError(response, HttpServletResponse.SC_BAD_REQUEST,
                    "A valid note ID, title, and content are required.");
            return;
        }

        try {
            boolean updated = brainDumpDAO.updateNote(
                    userId, body.dumpId, body.title.trim(), body.content);

            if (!updated) {
                sendError(response, HttpServletResponse.SC_NOT_FOUND,
                        "Note not found.");
                return;
            }

            sendJson(response, HttpServletResponse.SC_OK,
                    new NoteResponse(true, body.dumpId, null));

        } catch (SQLException e) {
            sendError(response, HttpServletResponse.SC_INTERNAL_SERVER_ERROR,
                    "Failed to update note.");
        }
    }

    // Delete an existing note
    @Override
    protected void doDelete(HttpServletRequest request,
                            HttpServletResponse response)
            throws ServletException, IOException {

        if (!checkSession(request, response)) {
            return;
        }

        int userId = (Integer) request.getSession(false)
                .getAttribute("userId");

        String id = request.getParameter("dumpId");

        try {
            int dumpId = Integer.parseInt(id);

            if (dumpId <= 0) {
                throw new NumberFormatException();
            }

            boolean deleted = brainDumpDAO.deleteNote(userId, dumpId);

            if (!deleted) {
                sendError(response, HttpServletResponse.SC_NOT_FOUND,
                        "Note not found.");
                return;
            }

            sendJson(response, HttpServletResponse.SC_OK,
                    new NoteResponse(true, dumpId, null));

        } catch (NumberFormatException e) {
            sendError(response, HttpServletResponse.SC_BAD_REQUEST,
                    "A valid note ID is required.");
        } catch (SQLException e) {
            sendError(response, HttpServletResponse.SC_INTERNAL_SERVER_ERROR,
                    "Failed to delete note.");
        }
    }

    private boolean checkSession(HttpServletRequest request,
                                 HttpServletResponse response)
            throws IOException {

        HttpSession session = request.getSession(false);

        if (session == null || session.getAttribute("userId") == null) {
            sendError(response, HttpServletResponse.SC_UNAUTHORIZED,
                    "You must be logged in.");
            return false;
        }

        return true;
    }

    private void sendJson(HttpServletResponse response, int status,
                          Object data) throws IOException {
        response.setStatus(status);
        response.setContentType("application/json");
        response.setCharacterEncoding("UTF-8");
        response.getWriter().write(gson.toJson(data));
    }

    private void sendError(HttpServletResponse response, int status,
                           String message) throws IOException {
        sendJson(response, status, new NoteResponse(false, null, message));
    }

    private static class BrainDumpRequest {
        int dumpId;
        String title;
        String content;
    }

    private static class NoteResponse {
        boolean success;
        Integer dumpId;
        String error;

        NoteResponse(boolean success, Integer dumpId, String error) {
            this.success = success;
            this.dumpId = dumpId;
            this.error = error;
        }
    }
}
