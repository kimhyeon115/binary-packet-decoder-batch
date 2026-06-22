package com.hyeon.decoder.service;

import com.hyeon.decoder.db.DatabaseConfig;
import com.hyeon.decoder.model.DecodedData;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.List;

/**
 * 🛡️ INSERT IGNORE를 도입한 배치 적재기 클래스입니다.
 * 중복 키 유입 시 충돌이 일어난 특정 행만 무시(Ignore)하고 
 * 나머지 데이터를 예외 폭발 없이 무중단 고속 적재하는 멱등성(Idempotency)을 구현합니다.
 */
public class IgnoreBatchProcessor {
    private static final int BATCH_SIZE = 1000;

    public static void process(List<DecodedData> dataList) {
        System.out.println("🛡️ 2. INSERT IGNORE Batch 프로세스 구동 시작");
        long startTime = System.currentTimeMillis();

        // MySQL의 INSERT IGNORE 문법을 활용하여 중복 제약 조건 충돌 시 예외 대신 경고(Warning)로 스킵합니다.
        String sql = "INSERT IGNORE INTO sensor_logs (sensor_id, measured_at, value) VALUES (?, ?, ?)";
        long count = 0;

        Connection conn = null;
        try {
            conn = DatabaseConfig.getConnection();
            conn.setAutoCommit(false); // 수동 커밋

            try (PreparedStatement pstmt = conn.prepareStatement(sql)) {
                for (DecodedData data : dataList) {
                    pstmt.setString(1, data.getSensorId());
                    pstmt.setTimestamp(2, Timestamp.valueOf(data.getMeasuredAt()));
                    pstmt.setDouble(3, data.getValue());

                    pstmt.addBatch();
                    count++;

                    if (count % BATCH_SIZE == 0) {
                        pstmt.executeBatch();
                        conn.commit();
                    }
                }

                if (count % BATCH_SIZE != 0) {
                    pstmt.executeBatch();
                    conn.commit();
                }
                
                long endTime = System.currentTimeMillis();
                System.out.println("✅ [Ignore Batch] 중복 자동 건너뛰기 완료! 총 " + count + "개 패킷 처리 완료 (" + (endTime - startTime) + "ms)");

            } catch (SQLException e) {
                System.err.println("❌ [Ignore Batch] SQL 치명적 실패: " + e.getMessage());
                if (conn != null) {
                    conn.rollback();
                }
                throw new RuntimeException(e);
            }
        } catch (Exception e) {
            System.err.println("❌ [Ignore Batch] 복구 실패: " + e.getMessage());
        } finally {
            if (conn != null) {
                try {
                    conn.close();
                } catch (SQLException e) {
                    System.err.println("연결 종료 실패: " + e.getMessage());
                }
            }
        }
    }
}
