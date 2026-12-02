package com.ishanchhabra.loan_origination.dao;

import com.ishanchhabra.loan_origination.model.UtilityRun;
import com.ishanchhabra.loan_origination.utility.DbConnectionFactory;
import org.springframework.stereotype.Repository;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.List;

@Repository
public class UtilityRunDAO {

    private final DbConnectionFactory connectionFactory;

    public UtilityRunDAO(DbConnectionFactory connectionFactory) {
        this.connectionFactory = connectionFactory;
    }

    public UtilityRun save(UtilityRun run) throws SQLException {
        String sql = """
                INSERT INTO utility_run (utility_name, started_at, completed_at, result,
                                         applications_processed, alerts_created, error_message)
                VALUES (?, ?, ?, ?, ?, ?, ?)
                """;

        // Use a separate connection so an alert rollback cannot erase the run log.
        try (Connection connection = connectionFactory.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            statement.setString(1, run.utilityName());
            statement.setTimestamp(2, Timestamp.valueOf(run.startedAt()));
            statement.setTimestamp(3, Timestamp.valueOf(run.completedAt()));
            statement.setString(4, run.result());
            statement.setInt(5, run.applicationsProcessed());
            statement.setInt(6, run.alertsCreated());
            statement.setString(7, run.errorMessage());
            if (statement.executeUpdate() != 1) {
                throw new SQLException("Failed to save utility run");
            }

            try (ResultSet keys = statement.getGeneratedKeys()) {
                if (keys.next()) {
                    return new UtilityRun(keys.getLong(1), run.utilityName(), run.startedAt(),
                            run.completedAt(), run.result(), run.applicationsProcessed(),
                            run.alertsCreated(), run.errorMessage());
                }
            }
            throw new SQLException("Utility run ID was not generated");
        }
    }

    public List<UtilityRun> findByName(String utilityName) throws SQLException {
        String sql = """
                SELECT run_id, utility_name, started_at, completed_at, result,
                       applications_processed, alerts_created, error_message
                FROM utility_run
                WHERE utility_name = ?
                ORDER BY run_id DESC
                """;

        List<UtilityRun> runs = new ArrayList<>();
        try (Connection connection = connectionFactory.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, utilityName);
            try (ResultSet rows = statement.executeQuery()) {
                while (rows.next()) {
                    Timestamp completedAt = rows.getTimestamp("completed_at");
                    runs.add(new UtilityRun(rows.getLong("run_id"), rows.getString("utility_name"),
                            rows.getTimestamp("started_at").toLocalDateTime(),
                            completedAt == null ? null : completedAt.toLocalDateTime(), rows.getString("result"),
                            rows.getInt("applications_processed"), rows.getInt("alerts_created"),
                            rows.getString("error_message")));
                }
            }
        }
        return runs;
    }
}
