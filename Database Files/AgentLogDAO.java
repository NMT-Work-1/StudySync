package com.studysync.dao;

import com.studysync.database.DatabaseConnection;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;

public class AgentLogDAO {

    // Save an agent tool call and its result
    public boolean insertLog(int userId, String toolName,
                             String inputJson, String outputJson)
            throws SQLException {

        String sql = "INSERT INTO agent_logs "
                + "(user_id, tool_name, `input`, `output`) VALUES (?, ?, ?, ?)";

        Connection connection = null;
        PreparedStatement statement = null;

        try {
            connection = DatabaseConnection.getConnection();
            statement = connection.prepareStatement(sql);

            statement.setInt(1, userId);
            statement.setString(2, toolName);
            statement.setString(3, inputJson);
            statement.setString(4, outputJson);

            return statement.executeUpdate() == 1;

        } catch (SQLException e) {
            throw e;

        } finally {
            try {
                if (statement != null) {
                    statement.close();
                }
            } finally {
                if (connection != null) {
                    connection.close();
                }
            }
        }
    }
}