package com.studysync.dao;

import com.studysync.database.DatabaseConnection;
import com.studysync.model.BrainDump;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;

public class BrainDumpDAO {

    // Create a new note
    public int createNote(int userId, String title, String content,
            String category, String tags, boolean favorite)
            throws SQLException {

        String sql = "INSERT INTO brain_dumps (user_id, title, content, category, tags, favorite) "
                + "VALUES (?, ?, ?, ?, ?, ?)";

        try (Connection connection = DatabaseConnection.getConnection();
             PreparedStatement statement = connection.prepareStatement(
                     sql, Statement.RETURN_GENERATED_KEYS)) {

            statement.setInt(1, userId);
            statement.setString(2, title);
            statement.setString(3, content);
            statement.setString(4, category);
            statement.setString(5, tags);
            statement.setBoolean(6, favorite);

            statement.executeUpdate();

            try (ResultSet keys = statement.getGeneratedKeys()) {
                if (keys.next()) {
                    return keys.getInt(1);
                }
            }
        }

        throw new SQLException("Creating note failed. No ID returned.");
    }

    // Retrieve all notes belonging to a user
    public List<BrainDump> getNotesByUserId(int userId)
            throws SQLException {

        List<BrainDump> notes = new ArrayList<>();

        String sql = "SELECT * FROM brain_dumps "
                + "WHERE user_id = ? ORDER BY updated_at DESC";

        try (Connection connection = DatabaseConnection.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {

            statement.setInt(1, userId);

            try (ResultSet result = statement.executeQuery()) {
                while (result.next()) {
                    BrainDump note = new BrainDump(
                            result.getInt("dump_id"),
                            result.getString("title"),
                            result.getString("content"),
                            result.getTimestamp("created_at"),
                            result.getTimestamp("updated_at")
                    );

                    note.setCategory(result.getString("category"));
                    note.setTags(result.getString("tags"));
                    note.setFavorite(result.getBoolean("favorite"));
                    notes.add(note);
                }
            }
        }

        return notes;
    }

    // Update an existing note
    public boolean updateNote(int userId, int dumpId,
            String title, String content, String category,
            String tags, boolean favorite) throws SQLException {

        String sql = "UPDATE brain_dumps "
                + "SET title = ?, content = ?, category = ?, "
                + "tags = ?, favorite = ? "
                + "WHERE dump_id = ? AND user_id = ?";

        try (Connection connection = DatabaseConnection.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {

            statement.setString(1, title);
            statement.setString(2, content);
            statement.setString(3, category);
            statement.setString(4, tags);
            statement.setBoolean(5, favorite);
            statement.setInt(6, dumpId);
            statement.setInt(7, userId);

            return statement.executeUpdate() > 0;
        }
    }

    // Delete an existing note
    public boolean deleteNote(int userId, int dumpId)
            throws SQLException {

        String sql = "DELETE FROM brain_dumps "
                + "WHERE dump_id = ? AND user_id = ?";

        try (Connection connection = DatabaseConnection.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {

            statement.setInt(1, dumpId);
            statement.setInt(2, userId);

            return statement.executeUpdate() > 0;
        }
    }
}
