package com.studysync.servlet;

import com.google.gson.JsonObject;
import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.io.IOException;

@WebServlet("/api/session")
public class SessionServlet extends HttpServlet {

    @Override
    protected void doGet(HttpServletRequest request,
                         HttpServletResponse response)
            throws IOException {

        response.setContentType("application/json");
        response.setCharacterEncoding("UTF-8");

        JsonObject result = new JsonObject();

        HttpSession session = request.getSession(false);

        if (session == null || session.getAttribute("userId") == null) {

            result.addProperty("authenticated", false);

        } else {

            JsonObject user = new JsonObject();

            user.addProperty(
                    "userId",
                    session.getAttribute("userId").toString()
            );

            result.addProperty("authenticated", true);
            result.add("user", user);
        }

        response.getWriter().write(result.toString());
    }
}