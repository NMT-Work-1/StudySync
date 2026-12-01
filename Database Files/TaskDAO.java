package com.studysync.dao;

import com.studysync.database.DatabaseConnection;
import com.studysync.model.Task;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.sql.Types;
import java.util.ArrayList;
import java.util.List;
import com.google.gson.JsonObject;

public class TaskDAO {

    // Retrieve all tasks belonging to a user
    public List<Task> getTasksByUserId(int userId) throws SQLException {
        List<Task> tasks = new ArrayList<>();

        String sql = "SELECT * FROM tasks WHERE user_id = ?";

        try (Connection connection = DatabaseConnection.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {

            statement.setInt(1, userId);

            try (ResultSet result = statement.executeQuery()) {
                while (result.next()) {

                    int duration = result.getInt("duration_estimate");
                    Integer durationEstimate = result.wasNull() ? null : duration;

                    int parentId = result.getInt("parent_task_id");
                    Integer parentTaskId = result.wasNull() ? null : parentId;

                    Task task = new Task(
                        result.getInt("task_id"),
                        result.getInt("user_id"),
                        result.getString("title"),
                        result.getString("description"),
                        result.getString("due_date"),
                        result.getString("status"),
                        result.getBoolean("is_immediate"),
                        durationEstimate,
                        parentTaskId
                    );

                    task.setPriority(result.getString("priority"));
                    
                    tasks.add(task);
                }
            }
        }

        return tasks;
    }

    // Insert a new task
    public int insertTask(Task task) throws SQLException {
        String sql = "INSERT INTO tasks "
                + "(user_id, title, description, due_date, status, "
                + "is_immediate, duration_estimate, parent_task_id, priority) "
                + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)";

        try (Connection connection = DatabaseConnection.getConnection();
             PreparedStatement statement = connection.prepareStatement(
                     sql, Statement.RETURN_GENERATED_KEYS)) {

            statement.setInt(1, task.getUserId());
            statement.setString(2, task.getTitle());
            statement.setString(3, task.getDescription());

            if (task.getDueDate() == null || task.getDueDate().isEmpty()) {
                statement.setNull(4, Types.TIMESTAMP);
            } else {
                String dueDate = task.getDueDate().replace("T", " ");

                if (dueDate.length() == 10) {
                    dueDate += " 00:00:00";
                }
                
                if (dueDate.length() == 16) {
                    dueDate += ":00";
                }

                statement.setTimestamp(4, Timestamp.valueOf(dueDate));
            }

            statement.setString(5, task.getStatus());
            statement.setBoolean(6, task.isImmediate());

            if (task.getDurationEstimate() == null) {
                statement.setNull(7, Types.INTEGER);
            } else {
                statement.setInt(7, task.getDurationEstimate());
            }

            if (task.getParentTaskId() == null) {
                statement.setNull(8, Types.INTEGER);
            } else {
                statement.setInt(8, task.getParentTaskId());
            }

            statement.setString(9, task.getPriority());

            statement.executeUpdate();

            try (ResultSet keys = statement.getGeneratedKeys()) {
                if (keys.next()) {
                    return keys.getInt(1);
                }
            }
        }

        return -1;
    }

    // Update a task's status
    public boolean updateTaskStatus(int taskId, int userId, String status)
            throws SQLException {

        String sql = "UPDATE tasks SET status = ? "
                + "WHERE task_id = ? AND user_id = ?";

        try (Connection connection = DatabaseConnection.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {

            statement.setString(1, status);
            statement.setInt(2, taskId);
            statement.setInt(3, userId);

            return statement.executeUpdate() == 1;
        }
    }

    // Update a microtask's status
    public boolean updateMicrotaskStatus(
            int microtaskId, int parentTaskId, int userId, String status)
            throws SQLException {
    
        String sql = "UPDATE tasks SET status = ? "
                + "WHERE task_id = ? "
                + "AND parent_task_id = ? "
                + "AND user_id = ?";
    
        try (Connection connection = DatabaseConnection.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
    
            statement.setString(1, status);
            statement.setInt(2, microtaskId);
            statement.setInt(3, parentTaskId);
            statement.setInt(4, userId);
    
            return statement.executeUpdate() == 1;
        }
    }
    
    // Update only the fields provided in a PATCH request
    public boolean updateTaskFields(JsonObject updates, int taskId, int userId)
            throws SQLException {

        List<String> fields = new ArrayList<>();
        List<Object> values = new ArrayList<>();

        if (updates.has("title")) {
            fields.add("title = ?");
            values.add(updates.get("title").getAsString());
        }

        if (updates.has("description")) {
            fields.add("description = ?");
            values.add(updates.get("description").isJsonNull()
                    ? null : updates.get("description").getAsString());
        }

        if (updates.has("dueDate")) {
            fields.add("due_date = ?");

            String dueDate = updates.get("dueDate").isJsonNull()
                    ? null : updates.get("dueDate").getAsString();

            if (dueDate == null || dueDate.isEmpty()) {
                values.add(null);
            } else {
                dueDate = dueDate.replace("T", " ");

                if (dueDate.length() == 10) {
                    dueDate += " 00:00:00";
                } else if (dueDate.length() == 16) {
                    dueDate += ":00";
                }

                values.add(Timestamp.valueOf(dueDate));
            }
        }

        if (updates.has("status")) {
            fields.add("status = ?");
            values.add(updates.get("status").getAsString());
        }
        
        if (updates.has("priority")) {
            fields.add("priority = ?");
            values.add(updates.get("priority").getAsString());
        }

        if (updates.has("isImmediate")) {
            fields.add("is_immediate = ?");
            values.add(updates.get("isImmediate").getAsBoolean());
        }

        if (updates.has("durationEstimate")) {
            fields.add("duration_estimate = ?");
            values.add(updates.get("durationEstimate").isJsonNull()
                    ? null : updates.get("durationEstimate").getAsInt());
        }

        if (fields.isEmpty()) {
            return false;
        }

        String sql = "UPDATE tasks SET " + String.join(", ", fields)
                + " WHERE task_id = ? AND user_id = ?";

        try (Connection connection = DatabaseConnection.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {

            int index = 1;

            for (Object value : values) {
                if (value == null) {
                    statement.setNull(index++, Types.NULL);
                } else if (value instanceof String) {
                    statement.setString(index++, (String) value);
                } else if (value instanceof Integer) {
                    statement.setInt(index++, (Integer) value);
                } else if (value instanceof Boolean) {
                    statement.setBoolean(index++, (Boolean) value);
                } else if (value instanceof Timestamp) {
                    statement.setTimestamp(index++, (Timestamp) value);
                }
            }

            statement.setInt(index++, taskId);
            statement.setInt(index, userId);

            return statement.executeUpdate() == 1;
        }
    }

    // Delete a task and its associated microtasks and calendar events
    public boolean deleteTask(int taskId, int userId) throws SQLException {

        String checkSql = "SELECT parent_task_id FROM tasks "
                + "WHERE task_id = ? AND user_id = ? FOR UPDATE";

        String deleteSubtaskEventsSql =
                "DELETE FROM calendar_events WHERE user_id = ? "
                + "AND task_id IN (SELECT task_id FROM tasks "
                + "WHERE parent_task_id = ?)";

        String deleteEventsSql =
                "DELETE FROM calendar_events WHERE task_id = ? AND user_id = ?";

        String deleteSubtasksSql = "DELETE FROM tasks "
                + "WHERE parent_task_id = ? AND user_id = ?";

        String deleteTaskSql = "DELETE FROM tasks "
                + "WHERE task_id = ? AND user_id = ?";

        try (Connection connection = DatabaseConnection.getConnection()) {

            connection.setAutoCommit(false);

            try {
                Integer parentTaskId = null;

                // Check whether the task exists and belongs to the user
                try (PreparedStatement statement =
                        connection.prepareStatement(checkSql)) {

                    statement.setInt(1, taskId);
                    statement.setInt(2, userId);

                    try (ResultSet result = statement.executeQuery()) {
                        if (!result.next()) {
                            connection.rollback();
                            return false;
                        }

                        int parentId = result.getInt("parent_task_id");
                        parentTaskId = result.wasNull() ? null : parentId;
                    }
                }

                // If deleting a parent, delete its subtasks' calendar events
                if (parentTaskId == null) {
                    try (PreparedStatement statement =
                            connection.prepareStatement(deleteSubtaskEventsSql)) {

                        statement.setInt(1, userId);
                        statement.setInt(2, taskId);
                        statement.executeUpdate();
                    }
                }

                // Delete calendar events linked to the selected task
                try (PreparedStatement statement =
                        connection.prepareStatement(deleteEventsSql)) {

                    statement.setInt(1, taskId);
                    statement.setInt(2, userId);
                    statement.executeUpdate();
                }
                
                // If it is a parent task, delete its microtasks
                if (parentTaskId == null) {
                    try (PreparedStatement statement =
                            connection.prepareStatement(deleteSubtasksSql)) {

                        statement.setInt(1, taskId);
                        statement.setInt(2, userId);
                        statement.executeUpdate();
                    }
                }

                // Delete the selected task
                try (PreparedStatement statement =
                        connection.prepareStatement(deleteTaskSql)) {

                    statement.setInt(1, taskId);
                    statement.setInt(2, userId);

                    if (statement.executeUpdate() != 1) {
                        connection.rollback();
                        return false;
                    }
                }

                connection.commit();
                return true;

            } catch (SQLException e) {
                connection.rollback();
                throw e;
            }
        }
    }
    
    // Insert a parent task and all its subtasks in one transaction
    public int[] insertParentAndSubtasks(
            int userId, String parentTitle, List<Task> subtasks)
            throws SQLException {

        String sql = "INSERT INTO tasks "
                + "(user_id, title, duration_estimate, parent_task_id) "
                + "VALUES (?, ?, ?, ?)";

        Connection connection = null;
        PreparedStatement statement = null;

        try {
            connection = DatabaseConnection.getConnection();
            connection.setAutoCommit(false);

            statement = connection.prepareStatement(
                    sql, Statement.RETURN_GENERATED_KEYS);

            // Insert the parent task
            statement.setInt(1, userId);
            statement.setString(2, parentTitle);
            statement.setNull(3, Types.INTEGER);
            statement.setNull(4, Types.INTEGER);
            statement.executeUpdate();

            int parentTaskId;

            try (ResultSet keys = statement.getGeneratedKeys()) {
                if (!keys.next()) {
                    throw new SQLException("Parent task ID was not generated.");
                }
                parentTaskId = keys.getInt(1);
            }

            // Store the parent ID first, followed by the subtask IDs
            int[] taskIds = new int[subtasks.size() + 1];
            taskIds[0] = parentTaskId;

            // Insert each subtask
            for (int i = 0; i < subtasks.size(); i++) {
                Task subtask = subtasks.get(i);

                statement.setInt(1, userId);
                statement.setString(2, subtask.getTitle());
                statement.setInt(3, subtask.getDurationEstimate());
                statement.setInt(4, parentTaskId);
                statement.executeUpdate();

                try (ResultSet keys = statement.getGeneratedKeys()) {
                    if (!keys.next()) {
                        throw new SQLException("Subtask ID was not generated.");
                    }
                    taskIds[i + 1] = keys.getInt(1);
                }
            }

            connection.commit();
            return taskIds;

        } catch (SQLException e) {

            if (connection != null) {
                connection.rollback();
            }

            throw e;

        } finally {

            if (statement != null) {
                statement.close();
            }

            if (connection != null) {
                connection.close();
            }
        }
    }
}
