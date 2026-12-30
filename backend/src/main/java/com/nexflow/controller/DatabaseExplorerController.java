package com.nexflow.controller;

import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.ResultSet;
import java.util.*;
import java.util.regex.Pattern;

@RestController
@RequestMapping("/api/v1/database")
@PreAuthorize("hasAnyRole('SUPER_ADMIN', 'ADMIN')")
public class DatabaseExplorerController {

    private static final Pattern FORBIDDEN_SQL = Pattern.compile(
            "\\b(insert|update|delete|drop|alter|truncate|create|grant|revoke|merge|call|exec|script)\\b",
            Pattern.CASE_INSENSITIVE
    );

    private final JdbcTemplate jdbcTemplate;
    private final DataSource dataSource;

    public DatabaseExplorerController(JdbcTemplate jdbcTemplate, DataSource dataSource) {
        this.jdbcTemplate = jdbcTemplate;
        this.dataSource = dataSource;
    }

    private List<String> listPublicTables() {
        List<String> tables = new ArrayList<>();
        try (Connection conn = dataSource.getConnection()) {
            DatabaseMetaData meta = conn.getMetaData();
            try (ResultSet rs = meta.getTables(null, "PUBLIC", "%", new String[]{"TABLE"})) {
                while (rs.next()) {
                    tables.add(rs.getString("TABLE_NAME").toLowerCase(Locale.ROOT));
                }
            }
            if (tables.isEmpty()) {
                try (ResultSet rs = meta.getTables(null, "public", "%", new String[]{"TABLE"})) {
                    while (rs.next()) {
                        tables.add(rs.getString("TABLE_NAME").toLowerCase(Locale.ROOT));
                    }
                }
            }
        } catch (Exception ignored) {
        }
        Collections.sort(tables);
        return tables;
    }

    @GetMapping("/info")
    public ResponseEntity<Map<String, Object>> info() {
        List<String> tables = listPublicTables();
        List<Map<String, Object>> stats = new ArrayList<>();
        long totalRows = 0;
        for (String tbl : tables) {
            Long cnt = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM " + tbl, Long.class);
            long rc = cnt == null ? 0L : cnt;
            totalRows += rc;
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("tableName", tbl);
            item.put("rowCount", rc);
            stats.add(item);
        }

        String dbProduct = "H2 Embedded";
        String dbVersion = "";
        try (Connection conn = dataSource.getConnection()) {
            DatabaseMetaData meta = conn.getMetaData();
            dbProduct = meta.getDatabaseProductName();
            dbVersion = meta.getDatabaseProductVersion();
        } catch (Exception ignored) {
        }

        Map<String, Object> resp = new LinkedHashMap<>();
        resp.put("databaseName", "nexflow-dev");
        resp.put("engine", dbProduct + " " + dbVersion);
        resp.put("location", "E:\\NexFlow\\backend\\data\\nexflow-dev.mv.db");
        resp.put("isLocal", true);
        resp.put("totalTables", stats.size());
        resp.put("totalRows", totalRows);
        resp.put("tables", stats);
        return ResponseEntity.ok(resp);
    }

    @GetMapping("/tables/{tableName}")
    public ResponseEntity<?> browseTable(
            @PathVariable String tableName,
            @RequestParam(defaultValue = "50") int limit) {
        String safeName = tableName.toLowerCase(Locale.ROOT);
        if (!listPublicTables().contains(safeName)) {
            return ResponseEntity.status(404).body(Map.of("message", "Table not found: " + tableName));
        }
        int safeLimit = Math.max(1, Math.min(limit, 200));
        Long total = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM " + safeName, Long.class);
        List<Map<String, Object>> rawRows = jdbcTemplate.queryForList("SELECT * FROM " + safeName + " LIMIT " + safeLimit);

        List<String> columns = new ArrayList<>();
        if (!rawRows.isEmpty()) {
            columns.addAll(rawRows.get(0).keySet());
        } else {
            try (Connection conn = dataSource.getConnection();
                 ResultSet rs = conn.getMetaData().getColumns(null, null, safeName.toUpperCase(Locale.ROOT), "%")) {
                while (rs.next()) {
                    columns.add(rs.getString("COLUMN_NAME").toLowerCase(Locale.ROOT));
                }
            } catch (Exception ignored) {
            }
        }

        List<Map<String, Object>> rows = sanitizeRows(rawRows);
        Map<String, Object> resp = new LinkedHashMap<>();
        resp.put("tableName", safeName);
        resp.put("columns", columns);
        resp.put("rows", rows);
        resp.put("totalRows", total == null ? 0L : total);
        return ResponseEntity.ok(resp);
    }

    @PostMapping("/query")
    public ResponseEntity<?> runQuery(@RequestBody Map<String, String> body) {
        String rawSql = body.getOrDefault("sql", "").trim();
        while (rawSql.endsWith(";")) {
            rawSql = rawSql.substring(0, rawSql.length() - 1).trim();
        }
        if (rawSql.isEmpty()) {
            return ResponseEntity.badRequest().body(Map.of("message", "SQL query cannot be empty."));
        }
        if (rawSql.contains(";")) {
            return ResponseEntity.badRequest().body(Map.of("message", "Only a single SELECT query is allowed."));
        }
        String lower = rawSql.toLowerCase(Locale.ROOT);
        if (!lower.startsWith("select") && !lower.startsWith("with")) {
            return ResponseEntity.badRequest().body(Map.of("message", "Only read-only SELECT/WITH queries are allowed."));
        }
        if (FORBIDDEN_SQL.matcher(rawSql).find()) {
            return ResponseEntity.badRequest().body(Map.of("message", "Write or DDL statements are blocked in Database Explorer."));
        }

        try {
            List<Map<String, Object>> rawRows = jdbcTemplate.queryForList(
                    "SELECT * FROM (" + rawSql + ") _nf_q LIMIT 100");
            List<String> columns = rawRows.isEmpty() ? List.of() : new ArrayList<>(rawRows.get(0).keySet());
            List<Map<String, Object>> rows = sanitizeRows(rawRows);
            return ResponseEntity.ok(Map.of(
                    "columns", columns,
                    "rows", rows,
                    "rowCount", rows.size()
            ));
        } catch (Exception ex) {
            return ResponseEntity.badRequest().body(Map.of("message", String.valueOf(ex.getMessage())));
        }
    }

    private List<Map<String, Object>> sanitizeRows(List<Map<String, Object>> rawRows) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (Map<String, Object> r : rawRows) {
            Map<String, Object> clean = new LinkedHashMap<>();
            for (Map.Entry<String, Object> e : r.entrySet()) {
                Object v = e.getValue();
                if (v == null || v instanceof Number || v instanceof Boolean || v instanceof String) {
                    clean.put(e.getKey(), v);
                } else {
                    clean.put(e.getKey(), v.toString());
                }
            }
            out.add(clean);
        }
        return out;
    }
}
