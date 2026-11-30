package com.studysync.servlet;

import com.google.gson.Gson;
import com.studysync.dao.UserDAO;
import com.studysync.model.User;
import java.io.IOException;
import java.sql.SQLException;
import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.mindrot.jbcrypt.BCrypt;

@WebServlet("/api/register")
public class RegisterServlet extends HttpServlet {

    private final UserDAO userDAO = new UserDAO();
    private final Gson gson = new Gson();

    @Override
    protected void doPost(HttpServletRequest request,
                          HttpServletResponse response)
            throws IOException {

        response.setContentType("application/json");
        response.setCharacterEncoding("UTF-8");

        RegisterRequest body;

        try {
            body = gson.fromJson(request.getReader(), RegisterRequest.class);
        } catch (Exception e) {
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            response.getWriter().write(
                    gson.toJson(new RegisterResponse(
                            false, "Invalid JSON."
                    ))
            );
            return;
        }

        if (body == null
                || body.username == null || body.username.trim().isEmpty()
                || body.email == null || body.email.trim().isEmpty()
                || body.password == null || body.password.isEmpty()) {

            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            response.getWriter().write(
                    gson.toJson(new RegisterResponse(
                            false, "All fields are required."
                    ))
            );
            return;
        }

        if (!body.email.matches("^[A-Za-z0-9+_.-]+@[A-Za-z0-9.-]+$")) {
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            response.getWriter().write(
                    gson.toJson(new RegisterResponse(
                            false, "Invalid email address."
                    ))
            );
            return;
        }

        if (body.password.length() < 15) {
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            response.getWriter().write(
                    gson.toJson(new RegisterResponse(
                            false, "Password must be at least 15 characters."
                    ))
            );
            return;
        }

        try {
            if (userDAO.getUserByEmail(body.email.trim()) != null) {
                response.setStatus(HttpServletResponse.SC_CONFLICT);
                response.getWriter().write(
                        gson.toJson(new RegisterResponse(
                                false, "Email is already registered."
                        ))
                );
                return;
            }

            String passwordHash = BCrypt.hashpw(
                    body.password, BCrypt.gensalt()
            );

            User user = new User(
                    0,
                    body.username.trim(),
                    body.email.trim(),
                    passwordHash
            );

            boolean saved = userDAO.insertUser(user);

            response.setStatus(saved
                    ? HttpServletResponse.SC_CREATED
                    : HttpServletResponse.SC_INTERNAL_SERVER_ERROR);

            response.getWriter().write(
                    gson.toJson(new RegisterResponse(
                            saved,
                            saved ? "Registration successful."
                                  : "Registration failed."
                    ))
            );

        } catch (SQLException e) {
            response.setStatus(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
            response.getWriter().write(
                    gson.toJson(new RegisterResponse(
                            false, "Database error."
                    ))
            );
        }
    }

    private static class RegisterRequest {
        String username;
        String email;
        String password;
    }

    private static class RegisterResponse {
        boolean success;
        String message;

        RegisterResponse(boolean success, String message) {
            this.success = success;
            this.message = message;
        }
    }
}
