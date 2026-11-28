package com.studysync.dao;

import com.studysync.database.DatabaseConnection;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.sql.Types;
import java.util.ArrayList;
import java.util.List;
import java.time.LocalDate;
import java.time.LocalDateTime;

public class CalendarEventDAO {

    // Save a calendar event
    public boolean insertEvent(int userId, Integer taskId, String title,
                               Timestamp startTime, Timestamp endTime)
            throws SQLException {

        String sql = "INSERT INTO calendar_events "
                + "(user_id, task_id, title, start_time, end_time) "
                + "VALUES (?, ?, ?, ?, ?)";

        Connection connection = null;
        PreparedStatement statement = null;

        try {
            connection = DatabaseConnection.getConnection();
            statement = connection.prepareStatement(sql);

            statement.setInt(1, userId);

            if (taskId == null) {
                statement.setNull(2, Types.INTEGER);
            } else {
                statement.setInt(2, taskId);
            }

            statement.setString(3, title);
            statement.setTimestamp(4, startTime);
            statement.setTimestamp(5, endTime);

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

    // Retrieve calendar events for a user
    public List<String> getEventsByUserId(int userId) throws SQLException {
        List<String> events = new ArrayList<>();

        String sql = "SELECT title, start_time, end_time "
                + "FROM calendar_events WHERE user_id = ? "
                + "ORDER BY start_time";

        try (Connection connection = DatabaseConnection.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {

            statement.setInt(1, userId);

            try (ResultSet result = statement.executeQuery()) {
                while (result.next()) {
                    String event = result.getString("title")
                            + " | " + result.getTimestamp("start_time")
                            + " | " + result.getTimestamp("end_time");

                    events.add(event);
                }
            }
        }

        return events;
    }
    
    // Check whether a task belongs to a user
    public boolean taskBelongsToUser(int taskId, int userId)
            throws SQLException {

        String sql = "SELECT task_id FROM tasks "
                + "WHERE task_id = ? AND user_id = ?";

        Connection connection = null;
        PreparedStatement statement = null;
        ResultSet result = null;

        try {
            connection = DatabaseConnection.getConnection();
            statement = connection.prepareStatement(sql);

            statement.setInt(1, taskId);
            statement.setInt(2, userId);

            result = statement.executeQuery();

            return result.next();

        } catch (SQLException e) {
            throw e;

        } finally {
            try {
                if (result != null) {
                    result.close();
                }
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
    
    // Retrieve events that overlap with the requested date range
    public List<LocalDateTime[]> getBusyTimeBlocks(
            int userId, LocalDate startDate, LocalDate endDate)
            throws SQLException {

        List<LocalDateTime[]> busyTimeBlocks = new ArrayList<>();

        String sql = "SELECT start_time, end_time FROM calendar_events "
                + "WHERE user_id = ? "
                + "AND start_time < ? "
                + "AND end_time > ? "
                + "ORDER BY start_time";

        Connection connection = null;
        PreparedStatement statement = null;
        ResultSet result = null;

        try {
            connection = DatabaseConnection.getConnection();
            statement = connection.prepareStatement(sql);

            statement.setInt(1, userId);

            // Include events up to the end of the requested end date
            statement.setTimestamp(
                    2, Timestamp.valueOf(endDate.plusDays(1).atStartOfDay()));

            // Include events that continue into the requested start date
            statement.setTimestamp(
                    3, Timestamp.valueOf(startDate.atStartOfDay()));

            result = statement.executeQuery();

            while (result.next()) {
                LocalDateTime busyStart = result.getTimestamp("start_time")
                        .toLocalDateTime();

                LocalDateTime busyEnd = result.getTimestamp("end_time")
                        .toLocalDateTime();

                busyTimeBlocks.add(new LocalDateTime[]{busyStart, busyEnd});
            }

        } catch (SQLException e) {
            throw e;

        } finally {
            if (result != null) {
                result.close();
            }

            if (statement != null) {
                statement.close();
            }

            if (connection != null) {
                connection.close();
            }
        }

        return busyTimeBlocks;
    }
}