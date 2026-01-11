package com.bryanfriedman.rewrite.sql;

import lombok.EqualsAndHashCode;
import lombok.Value;
import org.apache.commons.text.StringEscapeUtils;
import org.openrewrite.ExecutionContext;
import org.openrewrite.Recipe;
import org.openrewrite.TreeVisitor;
import org.openrewrite.java.JavaIsoVisitor;
import org.openrewrite.java.tree.J;
import org.openrewrite.java.tree.JavaType;

@Value
@EqualsAndHashCode(callSuper = false)
public class MigrateMySqlToPostgresSqlLiterals extends Recipe {

    @Override
    public String getDisplayName() {
        return "Migrate MySQL SQL string literals to PostgreSQL";
    }

    @Override
    public String getDescription() {
        return "Rewrites common MySQL-specific SQL string literals to PostgreSQL equivalents.";
    }

    @Override
    public TreeVisitor<?, ExecutionContext> getVisitor() {
        return new JavaIsoVisitor<ExecutionContext>() {
            @Override
            public J.Literal visitLiteral(J.Literal literal, ExecutionContext ctx) {
                J.Literal l = super.visitLiteral(literal, ctx);
                if (l.getType() != JavaType.Primitive.String || !(l.getValue() instanceof String)) {
                    return l;
                }

                String original = (String) l.getValue();
                String updated = migrateSqlLiteral(original);
                if (original.equals(updated)) {
                    return l;
                }

                String valueSource = "\"" + StringEscapeUtils.escapeJava(updated) + "\"";
                return l.withValue(updated).withValueSource(valueSource);
            }
        };
    }

    private String migrateSqlLiteral(String sql) {
        String updated = sql;
        updated = updated.replace("DATE_FORMAT(start_date, '%m/%d/%Y')", "to_char(start_date, 'MM/DD/YYYY')");
        updated = updated.replace("SELECT LAST_INSERT_ID() AS id",
            "SELECT currval(pg_get_serial_sequence('schedules','schedule_id')) AS id");
        updated = updated.replace("VALUES (NULL,", "VALUES (DEFAULT,");
        return updated;
    }
}
