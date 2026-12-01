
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
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Map;

@WebServlet("/api/notes/*")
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
            List<BrainDump> savedNotes = brainDumpDAO.getNotesByUserId(userId);

            List<Map<String, Object>> notes = new ArrayList<>();

            for (BrainDump note : savedNotes) {
                Map<String, Object> item = new LinkedHashMap<>();

                item.put("id", note.getDumpId());
                item.put("title", note.getTitle());
                item.put("body", note.getContent());
                item.put("category", note.getCategory());
                item.put("tags", gson.fromJson(note.getTags(),
                        new com.google.gson.reflect.TypeToken<List<String>>() {}.getType()));
                item.put("favorite", note.isFavorite());
                item.put("updatedAt", note.getUpdatedAt().toString());

                notes.add(item);
            }

            Map<String, Object> result = new LinkedHashMap<>();
            result.put("notes", notes);

            sendJson(response, HttpServletResponse.SC_OK, result);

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

        if (body == null || body.title == null || body.body == null
                || body.title.trim().isEmpty()) {
            sendError(response, HttpServletResponse.SC_BAD_REQUEST,
                    "A title and content are required.");
            return;
        }

        try {
            String tags = gson.toJson(body.tags == null
                    ? new ArrayList<>()
                    : body.tags);
            
            int dumpId = brainDumpDAO.createNote(
                    userId, body.title.trim(), body.body,
                    body.category, tags, body.favorite);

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

        int dumpId;

        try {
            dumpId = Integer.parseInt(
                    request.getPathInfo().substring(1));
        } catch (Exception e) {
            sendError(response, HttpServletResponse.SC_BAD_REQUEST,
                    "A valid note ID is required.");
            return;
        }

        BrainDumpRequest body = gson.fromJson(
                request.getReader(), BrainDumpRequest.class);

        if (body == null || body.title == null || body.body == null
                || body.title.trim().isEmpty()) {
            sendError(response, HttpServletResponse.SC_BAD_REQUEST,
                    "A title and content are required.");
            return;
        }

        try {
            String tags = gson.toJson(body.tags == null
                    ? new ArrayList<>()
                    : body.tags);
            
            boolean updated = brainDumpDAO.updateNote(
                    userId, dumpId, body.title.trim(), body.body, body.category,
                    tags, body.favorite);

            if (!updated) {
                sendError(response, HttpServletResponse.SC_NOT_FOUND,
                        "Note not found.");
                return;
            }

            sendJson(response, HttpServletResponse.SC_OK,
                    new NoteResponse(true, dumpId, null));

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

        int dumpId;

        try {
            dumpId = Integer.parseInt(
                    request.getPathInfo().substring(1));
        } catch (Exception e) {
            sendError(response, HttpServletResponse.SC_BAD_REQUEST,
                    "A valid note ID is required.");
            return;
        }

        try {
            boolean deleted = brainDumpDAO.deleteNote(userId, dumpId);

            if (!deleted) {
                sendError(response, HttpServletResponse.SC_NOT_FOUND,
                        "Note not found.");
                return;
            }

            sendJson(response, HttpServletResponse.SC_OK,
                    new NoteResponse(true, dumpId, null));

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
        String title;
        String body;
        String category;
        List<String> tags;
        boolean favorite;
    }

    private static class NoteResponse {
        boolean success;
        Integer id;
        String error;

        NoteResponse(boolean success, Integer id, String error) {
            this.success = success;
            this.id = id;
            this.error = error;
        }
    }
}
