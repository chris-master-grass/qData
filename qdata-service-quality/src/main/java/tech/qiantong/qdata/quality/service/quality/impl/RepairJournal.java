package tech.qiantong.qdata.quality.service.quality.impl;

import com.alibaba.fastjson2.JSONObject;
import com.alibaba.fastjson2.JSONWriter;
import java.sql.*;
import java.util.*;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.*;
import tech.qiantong.qdata.quality.dal.dataobject.quality.CheckErrorData;

import static tech.qiantong.qdata.quality.service.quality.impl.QualityTaskExecutorServiceImpl.quoteIdentifier;

/** The issue itself holds the durable intent. Only the JDBC writer changes the source.
 * Recovery locks and compares both row images and never replays an UPDATE. */
final class RepairJournal {
    private final MongoTemplate mongo;
    private final String report, issue, attempt, table, dialect;
    private final JSONObject before, after;
    private final String original, target;

    RepairJournal(MongoTemplate mongo, String report, String issue, String attempt,
                  String table, String dialect, String original, String target) {
        this.mongo = mongo;
        this.report = report;
        this.issue = issue;
        this.attempt = attempt;
        this.table = table;
        this.dialect = dialect;
        this.original = original;
        this.target = target;
        this.before = JSONObject.parseObject(original);
        this.after = JSONObject.parseObject(target);
        if (before.isEmpty() || !before.keySet().equals(after.keySet())) {
            throw new IllegalArgumentException("Invalid repair images");
        }
    }

    private Query issueQuery() {
        return Query.query(Criteria.where("id").is(issue).and("reportId").is(report)
                .and("data_json").is(original).and("repair").nin(1, 2));
    }

    private Query pending() {
        return issueQuery().addCriteria(Criteria.where("repair_attempt").is(attempt).and("repair_state").is("PENDING"));
    }

    private boolean change(Query query, Update update) {
        return mongo.updateFirst(query, update, CheckErrorData.class).getModifiedCount() == 1;
    }

    private boolean finish(String state) {
        Update update = new Update().set("repair_state", state).set("repair_checked", new java.util.Date());
        if (!"CONFLICT".equals(state)) update.unset("repair_target");
        if ("APPLIED".equals(state)) {
            update.set("data_json", target).set("json_data", after)
                  .set("data_json_old", original).set("json_data_old", before).set("repair", 1);
        }
        return change(pending(), update);
    }

    private String conditions(JSONObject image, List<Object> values) {
        StringJoiner sql = new StringJoiner(" AND ");
        image.forEach((key, value) -> {
            sql.add(quoteIdentifier(dialect, key) + (value == null ? " IS NULL" : " = ?"));
            if (value != null) values.add(value);
        });
        return sql.toString();
    }

    private PreparedStatement prepare(Connection connection, String sql, List<Object> values) throws SQLException {
        PreparedStatement statement = connection.prepareStatement(sql);
        try {
            statement.setQueryTimeout(30);
            for (int i = 0; i < values.size(); i++) statement.setObject(i + 1, values.get(i));
            return statement;
        } catch (SQLException e) {
            statement.close();
            throw e;
        }
    }

    private int matches(Connection connection, JSONObject image) throws SQLException {
        List<Object> values = new ArrayList<>();
        String sql = "SELECT 1 FROM " + table + " WHERE " + conditions(image, values) + " FOR UPDATE";
        try (PreparedStatement statement = prepare(connection, sql, values);
             ResultSet rows = statement.executeQuery()) {
            return !rows.next() ? 0 : rows.next() ? 2 : 1;
        }
    }

    boolean write(Connection connection, Map<String,Object> changes, Long source, String name) throws SQLException {
        connection.setAutoCommit(false);
        try {
            List<Object> values = new ArrayList<>();
            StringJoiner assignments = new StringJoiner(", ");
            changes.forEach((key, value) -> {
                assignments.add(quoteIdentifier(dialect, key) + " = ?");
                values.add(value);
            });
            String sql = "UPDATE " + table + " SET " + assignments + " WHERE " + conditions(before, values);
            try (PreparedStatement statement = prepare(connection, sql, values)) {
                if (statement.executeUpdate() != 1 || matches(connection, after) != 1 || matches(connection, before) != 0) {
                    connection.rollback();
                    return false;
                }
            }
            // Reserve while the row is locked. A concurrent ignore/repair winning the CAS forces rollback.
            Query free = issueQuery().addCriteria(Criteria.where("repair_state").nin("PENDING", "CONFLICT")
                    .and("ignore_batch").exists(false));
            if (!change(free, new Update().set("repair_state", "PENDING").set("repair_attempt", attempt)
                    .set("repair_checked", new java.util.Date()).set("repair_target", target)
                    .set("repair_source", source).set("repair_table", name))) {
                connection.rollback();
                return false;
            }
            connection.commit();
        } catch (SQLException | RuntimeException failure) {
            connection.rollback();
            throw failure;
        }
        return finish("APPLIED");
    }

    void reconcile(Connection connection) throws SQLException {
        connection.setAutoCommit(false);
        try {
            int oldRows = matches(connection, before);
            int newRows = matches(connection, after);
            if (oldRows == 0 && newRows == 1) finish("APPLIED");
            else if (oldRows == 1 && newRows == 0) finish("ROLLED_BACK");
            else finish("CONFLICT");
        } finally {
            connection.rollback();
        }
    }

    static String target(JSONObject original, Map<String,Object> changes) {
        JSONObject updated = new JSONObject(original);
        updated.putAll(changes);
        return updated.toJSONString(JSONWriter.Feature.WriteNulls);
    }
}
