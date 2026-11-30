package com.studysync.dao;

import com.studysync.database.DatabaseConnection;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class AgentMessageDAO {

    // Save a conversation message
    public boolean saveMessage(int userId, String role, String content)
            throws SQLException {

        String sql = "INSERT INTO agent_messages (user_id, role, content) VALUES (?, ?, ?)";

        try (Connection connection = DatabaseConnection.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {

            statement.setInt(1, userId);
            statement.setString(2, role);
            statement.setString(3, content);

            return statement.executeUpdate() == 1;
        }
    }

    // Retrieve conversation history for one user
    public List<Map<String, Object>> getMessages(int userId)
            throws SQLException {

        List<Map<String, Object>> messages = new ArrayList<>();

        String sql = "SELECT role, content, created_at FROM agent_messages "
                   + "WHERE user_id = ? ORDER BY created_at ASC, message_id ASC";

        try (Connection connection = DatabaseConnection.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {

            statement.setInt(1, userId);

            try (ResultSet result = statement.executeQuery()) {

                while (result.next()) {

                    Map<String, Object> message = new HashMap<>();

                    message.put("role", result.getString("role"));
                    message.put("content", result.getString("content"));
                    message.put("createdAt", result.getTimestamp("created_at"));

                    messages.add(message);
                }
            }
        }

        return messages;
    }
}