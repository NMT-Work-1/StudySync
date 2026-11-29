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
}
