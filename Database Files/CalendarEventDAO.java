package com.studysync.dao;

import com.studysync.database.DatabaseConnection;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.sql.Types;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.HashMap;

public class CalendarEventDAO {

    // Save a single calendar event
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

    // Save multiple calendar events in one transaction
    public boolean insertEvents(int userId, List<Map<String, Object>> events)
            throws SQLException {

        if (events == null || events.isEmpty()) {
            return false;
        }

        String sql = "INSERT INTO calendar_events "
                + "(user_id, task_id, title, start_time, end_time) "
                + "VALUES (?, ?, ?, ?, ?)";

        Connection connection = null;
        PreparedStatement statement = null;

        try {
            connection = DatabaseConnection.getConnection();
            connection.setAutoCommit(false);

            statement = connection.prepareStatement(sql);

            try {
                // Check proposed events against existing events
                for (Map<String, Object> event : events) {

                    Timestamp startTime = (Timestamp) event.get("startTime");
                    Timestamp endTime = (Timestamp) event.get("endTime");

                    if (hasEventConflict(
                            connection, userId, startTime, endTime)) {

                        connection.rollback();
                        return false;
                    }
                }

                // Check proposed events against one another
                for (int i = 0; i < events.size(); i++) {

                    Timestamp firstStart =
                            (Timestamp) events.get(i).get("startTime");

                    Timestamp firstEnd =
                            (Timestamp) events.get(i).get("endTime");

                    for (int j = i + 1; j < events.size(); j++) {

                        Timestamp secondStart =
                                (Timestamp) events.get(j).get("startTime");

                        Timestamp secondEnd =
                                (Timestamp) events.get(j).get("endTime");

                        if (firstStart.before(secondEnd)
                                && firstEnd.after(secondStart)) {

                            connection.rollback();
                            return false;
                        }
                    }
                }

                // Prepare all events for batch insertion
                for (Map<String, Object> event : events) {

                    statement.setInt(1, userId);

                    Integer taskId = (Integer) event.get("taskId");

                    if (taskId == null) {
                        statement.setNull(2, Types.INTEGER);
                    } else {
                        statement.setInt(2, taskId);
                    }

                    statement.setString(3, (String) event.get("title"));
                    statement.setTimestamp(
                            4, (Timestamp) event.get("startTime"));
                    statement.setTimestamp(
                            5, (Timestamp) event.get("endTime"));

                    statement.addBatch();
                }

                // Execute and verify the batch
                int[] results = statement.executeBatch();

                if (results.length != events.size()) {
                    throw new SQLException("Not all events were inserted.");
                }

                for (int result : results) {
                    if (result == Statement.EXECUTE_FAILED) {
                        throw new SQLException(
                                "An event could not be inserted.");
                    }
                }

                connection.commit();
                return true;

            } catch (SQLException | RuntimeException e) {
                connection.rollback();
                throw e;
            }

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

    // Check whether an event overlaps an existing calendar event
    private boolean hasEventConflict(Connection connection, int userId,
                                     Timestamp startTime, Timestamp endTime)
            throws SQLException {

        String sql = "SELECT 1 FROM calendar_events "
                + "WHERE user_id = ? "
                + "AND start_time < ? "
                + "AND end_time > ? "
                + "LIMIT 1";

        try (PreparedStatement statement = connection.prepareStatement(sql)) {

            statement.setInt(1, userId);
            statement.setTimestamp(2, endTime);
            statement.setTimestamp(3, startTime);

            try (ResultSet result = statement.executeQuery()) {
                return result.next();
            }
        }
    }

    // Check whether a task belongs to a user
    public boolean taskBelongsToUser(int taskId, int userId)
            throws SQLException {

        String sql = "SELECT task_id FROM tasks "
                + "WHERE task_id = ? AND user_id = ?";

        try (Connection connection = DatabaseConnection.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {

            statement.setInt(1, taskId);
            statement.setInt(2, userId);

            try (ResultSet result = statement.executeQuery()) {
                return result.next();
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

        try (Connection connection = DatabaseConnection.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {

            statement.setInt(1, userId);

            // Include events up to the end of the requested end date
            statement.setTimestamp(
                    2, Timestamp.valueOf(endDate.plusDays(1).atStartOfDay()));

            // Include events that continue into the requested start date
            statement.setTimestamp(
                    3, Timestamp.valueOf(startDate.atStartOfDay()));

            try (ResultSet result = statement.executeQuery()) {

                while (result.next()) {

                    LocalDateTime busyStart = result.getTimestamp("start_time")
                            .toLocalDateTime();

                    LocalDateTime busyEnd = result.getTimestamp("end_time")
                            .toLocalDateTime();

                    busyTimeBlocks.add(
                            new LocalDateTime[]{busyStart, busyEnd});
                }
            }
        }

        return busyTimeBlocks;
    }
    
    
    // Retrieve structured calendar events for a user
    public List<Map<String, Object>> getCalendarEventsByUserId(int userId)
            throws SQLException {

        List<Map<String, Object>> events = new ArrayList<>();

        String sql = "SELECT event_id, task_id, title, start_time, end_time "
                   + "FROM calendar_events "
                   + "WHERE user_id = ? "
                   + "ORDER BY start_time";

        try (Connection connection = DatabaseConnection.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {

            statement.setInt(1, userId);

            try (ResultSet result = statement.executeQuery()) {

                while (result.next()) {

                    Map<String, Object> event = new HashMap<>();

                    event.put("eventId", result.getInt("event_id"));

                    int taskId = result.getInt("task_id");

                    event.put(
                            "taskId",
                            result.wasNull() ? null : taskId
                    );

                    event.put("title", result.getString("title"));
                    event.put("startTime", result.getTimestamp("start_time"));
                    event.put("endTime", result.getTimestamp("end_time"));

                    events.add(event);
                }
            }
        }

        return events;
    }

}
