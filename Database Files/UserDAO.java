package com.studysync.dao;

import com.studysync.database.DatabaseConnection;
import com.studysync.model.User;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;

public class UserDAO {

    // Register a new user
    public boolean insertUser(User user) throws SQLException {

        String sql = "INSERT INTO users (username, email, password_hash) VALUES (?, ?, ?)";

        try (Connection connection = DatabaseConnection.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {

            statement.setString(1, user.getUsername());
            statement.setString(2, user.getEmail());
            statement.setString(3, user.getPasswordHash());

            return statement.executeUpdate() == 1;
        }
    }

    // Find a user by email
    public User getUserByEmail(String email) throws SQLException {

        String sql = "SELECT * FROM users WHERE email = ?";

        try (Connection connection = DatabaseConnection.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {

            statement.setString(1, email);

            try (ResultSet result = statement.executeQuery()) {

                if (result.next()) {

                    User user = new User();

                    user.setUserId(result.getInt("user_id"));
                    user.setUsername(result.getString("username"));
                    user.setEmail(result.getString("email"));
                    user.setPasswordHash(result.getString("password_hash"));

                    return user;
                }
            }
        }

        return null;
    }

    // Find a user by username
    public User getUserByUsername(String username) throws SQLException {

        String sql = "SELECT * FROM users WHERE username = ?";

        try (Connection connection = DatabaseConnection.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {

            statement.setString(1, username);

            try (ResultSet result = statement.executeQuery()) {

                if (result.next()) {
                    return mapUser(result);
                }
            }
        }

        return null;
    }

    // Find a user by ID
    public User getUserById(int userId) throws SQLException {

        String sql = "SELECT * FROM users WHERE user_id = ?";

        try (Connection connection = DatabaseConnection.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {

            statement.setInt(1, userId);

            try (ResultSet result = statement.executeQuery()) {

                if (result.next()) {
                    return mapUser(result);
                }
            }
        }

        return null;
    }

    // Update the user's daily study window
    public boolean updateStudyWindow(int userId, String start, String end)
            throws SQLException {

        String sql = "UPDATE users SET study_start_time = ?, study_end_time = ? "
                   + "WHERE user_id = ?";

        try (Connection connection = DatabaseConnection.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {

            statement.setString(1, start);
            statement.setString(2, end);
            statement.setInt(3, userId);

            return statement.executeUpdate() == 1;
        }
    }

    // Map database results to User object
    private User mapUser(ResultSet result) throws SQLException {

        User user = new User();

        user.setUserId(result.getInt("user_id"));
        user.setUsername(result.getString("username"));
        user.setEmail(result.getString("email"));
        user.setPasswordHash(result.getString("password_hash"));
        user.setStudyStartTime(result.getString("study_start_time"));
        user.setStudyEndTime(result.getString("study_end_time"));

        return user;
    }
}
