package com.hyeon.decoder.db;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;

/**
 * MySQL 호환 모드를 활성화한 H2 인메모리 데이터베이스 설정 및 스키마 초기화 클래스입니다.
 * 유일성 제약 조건(Unique Key)을 적용하여 INSERT IGNORE의 멱등성 및 중복 회피 성능을 테스트합니다.
 */
public class DatabaseConfig {
    // INSERT IGNORE 문법 수행을 위해 H2의 MySQL 호환 모드(MODE=MySQL)를 설정합니다.
    private static final String JDBC_URL = "jdbc:h2:mem:decoder_demo;MODE=MySQL;DB_CLOSE_DELAY=-1";
    private static final String USER = "sa";
    private static final String PASSWORD = "";

    public static Connection getConnection() throws SQLException {
        return DriverManager.getConnection(JDBC_URL, USER, PASSWORD);
    }

    /**
     * 계측 장비 테이블을 초기화합니다.
     * 동일 시간대에 동일 센서 데이터가 중복 유입되는 것을 방지하기 위해 
     * sensor_id와 measured_at에 대해 복합 UNIQUE KEY 제약조건을 설정합니다.
     */
    public static void initializeDatabase() {
        String createTableSQL = "CREATE TABLE IF NOT EXISTS sensor_logs (" +
                "id IDENTITY PRIMARY KEY, " +
                "sensor_id VARCHAR(50) NOT NULL, " +
                "measured_at TIMESTAMP NOT NULL, " +
                "value DOUBLE NOT NULL, " +
                "CONSTRAINT uk_sensor_time UNIQUE (sensor_id, measured_at)" +
                ")";

        try (Connection conn = getConnection();
             Statement stmt = conn.createStatement()) {
            stmt.execute(createTableSQL);
            System.out.println("✅ [Database] H2 인메모리 테이블 'sensor_logs'가 생성되었습니다 (MySQL 호환 모드).");
        } catch (SQLException e) {
            System.err.println("❌ [Database] 데이터베이스 초기화 실패: " + e.getMessage());
            throw new RuntimeException(e);
        }
    }

    public static void truncateTable() {
        try (Connection conn = getConnection();
             Statement stmt = conn.createStatement()) {
            stmt.execute("TRUNCATE TABLE sensor_logs");
        } catch (SQLException e) {
            System.err.println("❌ [Database] 테이블 초기화 실패: " + e.getMessage());
        }
    }

    public static long getCount() {
        String query = "SELECT COUNT(*) FROM sensor_logs";
        try (Connection conn = getConnection();
             Statement stmt = conn.createStatement();
             var rs = stmt.executeQuery(query)) {
            if (rs.next()) {
                return rs.getLong(1);
            }
        } catch (SQLException e) {
            System.err.println("❌ [Database] 카운트 조회 중 오류: " + e.getMessage());
        }
        return 0;
    }
}
