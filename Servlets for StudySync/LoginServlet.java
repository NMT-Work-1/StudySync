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
import jakarta.servlet.http.HttpSession;
import org.mindrot.jbcrypt.BCrypt;
import com.studysync.filter.CsrfFilter;


@WebServlet("/api/login")
public class LoginServlet extends HttpServlet {

    private final UserDAO userDAO = new UserDAO();
    private final Gson gson = new Gson();

    @Override
    protected void doPost(HttpServletRequest request,
                          HttpServletResponse response)
            throws IOException {

        response.setContentType("application/json");
        response.setCharacterEncoding("UTF-8");

        LoginRequest body;

        try {
            body = gson.fromJson(request.getReader(), LoginRequest.class);
        } catch (Exception e) {
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            response.getWriter().write(
                    gson.toJson(new LoginResponse(
                            false, "Invalid JSON."
                    ))
            );
            return;
        }

        if (body == null
                || ((body.username == null || body.username.trim().isEmpty())
                && (body.email == null || body.email.trim().isEmpty()))
                || body.password == null || body.password.isEmpty()) {

            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            response.getWriter().write(
                    gson.toJson(new LoginResponse(
                            false, "Username/email and password are required."
                    ))
            );
            return;
        }

        try {
            // Find user by username or email
            String identifier = body.username != null && !body.username.trim().isEmpty()
                    ? body.username.trim()
                    : body.email.trim();

            User user = identifier.contains("@")
                    ? userDAO.getUserByEmail(identifier)
                    : userDAO.getUserByUsername(identifier);

            if (user == null || !BCrypt.checkpw(
                    body.password, user.getPasswordHash())) {

                response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
                response.getWriter().write(
                        gson.toJson(new LoginResponse(
                                false, "Invalid username/email or password."
                        ))
                );
                return;
            }

            HttpSession session = request.getSession(false);

            if (session != null) {
                request.changeSessionId();
            }

            session = request.getSession(true);
            session.setMaxInactiveInterval(30 * 60);
            session.setAttribute("userId", user.getUserId());
            String csrfToken = CsrfFilter.generateToken();
            session.setAttribute("csrfToken", csrfToken);
            response.setHeader("X-CSRF-Token", csrfToken);

            response.setStatus(HttpServletResponse.SC_OK);
            response.getWriter().write(
                    gson.toJson(new LoginResponse(
                            true, "Login successful."
                    ))
            );

        } catch (SQLException e) {
            response.setStatus(
                    HttpServletResponse.SC_INTERNAL_SERVER_ERROR
            );
            response.getWriter().write(
                    gson.toJson(new LoginResponse(
                            false, "Database error."
                    ))
            );
        }
    }

    private static class LoginRequest {
        String username;
        String email;
        String password;
    }

    private static class LoginResponse {
        boolean success;
        String message;

        LoginResponse(boolean success, String message) {
            this.success = success;
            this.message = message;
        }
    }
}
