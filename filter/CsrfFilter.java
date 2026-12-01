package com.studysync.filter;

import java.io.IOException;
import java.security.SecureRandom;
import java.util.Base64;
import jakarta.servlet.Filter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.FilterConfig;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import jakarta.servlet.annotation.WebFilter;

@WebFilter("/*")
public class CsrfFilter implements Filter {

    private static final String CSRF_TOKEN = "csrfToken";
    private static final SecureRandom RANDOM = new SecureRandom();

    public static String generateToken() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    @Override
    public void doFilter(ServletRequest request, ServletResponse response,
            FilterChain chain) throws IOException, ServletException {

        HttpServletRequest httpRequest = (HttpServletRequest) request;
        HttpServletResponse httpResponse = (HttpServletResponse) response;

        HttpSession session = httpRequest.getSession(true);

        String token = (String) session.getAttribute(CSRF_TOKEN);

        if (token == null) {
            token = generateToken();
            session.setAttribute(CSRF_TOKEN, token);
        }

        String method = httpRequest.getMethod();

        // Allow safe requests
        if (method.equals("GET") || method.equals("HEAD") || method.equals("OPTIONS")) {
            httpResponse.setHeader("X-CSRF-Token", token);
            chain.doFilter(request, response);
            return;
        }

        // Validate the token for requests that modify data
        String requestToken = httpRequest.getHeader("X-CSRF-Token");

        if (requestToken == null || !token.equals(requestToken)) {
            httpResponse.setStatus(HttpServletResponse.SC_FORBIDDEN);
            httpResponse.setContentType("application/json");
            httpResponse.setCharacterEncoding("UTF-8");
            httpResponse.getWriter().write(
                    "{\"success\": false, \"error\": \"Invalid or missing CSRF token.\"}"
            );
            return;
        }

        chain.doFilter(request, response);
    }

    @Override
    public void init(FilterConfig filterConfig) throws ServletException {
    }

    @Override
    public void destroy() {
    }
}