package com.hyeon.decoder.service;

import com.hyeon.decoder.db.DatabaseConfig;
import com.hyeon.decoder.model.DecodedData;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.List;

/**
 * ❌ 일반 INSERT Batch 적재기 클래스입니다.
 * 중복 키 충돌 시 전체 배치가 실패하고 중단(Exception)되는 레거시 구조를 나타냅니다.
 */
public class UnsafeBatchProcessor {
    private static final int BATCH_SIZE = 1000;

    public static void process(List<DecodedData> dataList) {
        System.out.println("🚨 1. 일반 INSERT Batch 프로세스 구동 시작");
        long startTime = System.currentTimeMillis();

        String sql = "INSERT INTO sensor_logs (sensor_id, measured_at, value) VALUES (?, ?, ?)";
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
                System.out.println("✅ [Unsafe Batch] 무결성 장애 없이 " + count + "건 적재 성공 (" + (endTime - startTime) + "ms)");

            } catch (SQLException e) {
                // 중복 에러 유입 시 예외 발생 및 롤백
                System.err.println("🔥 [CRITICAL DB ERROR] 중복 키 유입으로 배치 트랜잭션이 중단 및 롤백되었습니다!");
                System.err.println("   -> 예외 메시지: " + e.getMessage());
                if (conn != null) {
                    conn.rollback();
                }
                throw new RuntimeException(e);
            }
        } catch (Exception e) {
            System.err.println("❌ [Unsafe Batch] 프로세스 오류로 프로그램이 중단되었습니다.");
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
