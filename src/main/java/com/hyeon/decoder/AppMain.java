package com.hyeon.decoder;

import com.hyeon.decoder.db.DatabaseConfig;
import com.hyeon.decoder.model.DecodedData;
import com.hyeon.decoder.model.HexPacket;
import com.hyeon.decoder.parser.PacketDecoder;
import com.hyeon.decoder.service.IgnoreBatchProcessor;
import com.hyeon.decoder.service.UnsafeBatchProcessor;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * 바이너리 패킷 파서 및 INSERT IGNORE 배치 적재 최적화 데모 어플리케이션 진입점입니다.
 * 10,000건의 16진수 바이너리 계측 데이터 수신과 1,000건의 중복 유입 패킷을 모방 생성하여,
 * 디코딩 후 DB 적재 시 멱등성을 지키는 아키텍처적 견고함을 벤치마크 테스트합니다.
 */
public class AppMain {
    private static final int MOCK_PACKET_COUNT = 10000;
    private static final int DUPLICATE_COUNT = 1000;

    public static void main(String[] args) {
        System.out.println("==================================================================");
        System.out.println("📟 High-Performance PLC Hex Packet Decoder & Batch Indestructible");
        System.out.println("==================================================================");

        // 1. 데이터베이스 스키마 초기화 (MySQL 모드 H2 및 Unique Constraint)
        DatabaseConfig.initializeDatabase();

        // 2. 가상의 PLC 16진수 raw 바이트 패킷 배열 대용량 생성
        System.out.println("\n📡 [PLC Simulator] 원천 16진수 바이너리 수신 패킷 생성을 시작합니다...");
        List<HexPacket> incomingPackets = generateMockHexPackets();
        System.out.println("✅ [PLC Simulator] " + incomingPackets.size() + "개 패킷 수신 완료. (고유 패킷: " 
                + MOCK_PACKET_COUNT + "개, 중복 패킷: " + DUPLICATE_COUNT + "개)");

        // 3. 디코딩 연산 벤치마크 (Hex Packet Byte -> 10진수 Decoded Java Object)
        System.out.println("\n⚙️ [Decoder] 패킷 디코딩 및 무결성(Checksum) 검증을 가동합니다...");
        long decodeStart = System.currentTimeMillis();
        List<DecodedData> decodedDataList = new ArrayList<>();
        for (HexPacket packet : incomingPackets) {
            try {
                DecodedData decoded = PacketDecoder.decode(packet);
                decodedDataList.add(decoded);
            } catch (IllegalArgumentException e) {
                System.err.println("패킷 유실 탐지: " + e.getMessage());
            }
        }
        long decodeEnd = System.currentTimeMillis();
        System.out.println("✅ [Decoder] 전체 패킷 디코딩 완료! (소요 시간: " + (decodeEnd - decodeStart) + "ms)");
        
        // 디코딩 정보 셈플 출력 (상위 2개)
        System.out.println("   -> [디코딩 샘플 1]: " + decodedDataList.get(0));
        System.out.println("   -> [디코딩 샘플 2]: " + decodedDataList.get(1));

        // 4. 일반 INSERT 배치 적재 (중복으로 인한 에러 및 롤백 유도)
        System.out.println("\n------------------------------------------------------------------");
        System.out.println("🧪 1단계 검증: 일반 INSERT Batch 적재 시도 (중복 유입 발생 시)");
        System.out.println("------------------------------------------------------------------");
        DatabaseConfig.truncateTable();
        try {
            // 중복 데이터가 섞여 있으므로 Unique 제약조건 위반으로 배치 전체가 롤백되고 실패함
            UnsafeBatchProcessor.process(decodedDataList);
        } catch (Exception e) {
            System.out.println("   -> 예상된 예외 처리 완료.");
        }
        System.out.println("👉 최종 적재 성공 건수: " + DatabaseConfig.getCount() + "건 (중복 실패로 0건 롤백됨)");

        // 5. INSERT IGNORE 배치 적재 (중복 자동 건너뛰기 및 정상 가동)
        System.out.println("\n------------------------------------------------------------------");
        System.out.println("🧪 2단계 검증: INSERT IGNORE Batch 적재 시도 (멱등성 확보)");
        System.out.println("------------------------------------------------------------------");
        DatabaseConfig.truncateTable();
        
        // 중복 데이터 유입 시에도 예외 없이 충돌된 특정 행만 무시하고 무중단 완료
        IgnoreBatchProcessor.process(decodedDataList);
        
        // 최종 DB 적재 건수는 중복 제거된 고유 패킷 10,000건만 들어가 있어야 정상
        System.out.println("👉 최종 적재 성공 건수: " + DatabaseConfig.getCount() + "건 (기대치: " + MOCK_PACKET_COUNT + "건)");

        System.out.println("\n==================================================================");
        System.out.println("👋 시뮬레이션이 종료되었습니다. 설계 문서 분석은 README.md를 참조하세요.");
        System.out.println("==================================================================");
    }

    /**
     * 모의 16진수 바이너리 바이트 패킷을 무작위 생성합니다.
     */
    private static List<HexPacket> generateMockHexPackets() {
        List<HexPacket> list = new ArrayList<>();
        Random random = new Random();
        
        long baseTimestamp = LocalDateTime.now().minusDays(1).toEpochSecond(ZoneOffset.UTC);

        // 1. 고유한 정상 패킷 10,000개 생성
        for (int i = 0; i < MOCK_PACKET_COUNT; i++) {
            int sensorId = random.nextInt(50); // 0 ~ 49 센서 ID
            long timestamp = baseTimestamp + i; // 초 단위로 유니크 타임스탬프 증가
            int rawValue = -1000 + random.nextInt(2001); // -1000 ~ 1000 사이의 Hex 값 (-1.000 ~ 1.000 mm 변위)

            list.add(createMockPacket(sensorId, timestamp, rawValue));
        }

        // 2. 의도적으로 중복 키를 가지는 패킷 1,000개 생성해서 리스트 중간에 무작위 삽입
        // 동일 센서 ID, 동일 타임스탬프를 가져 유니크 조건 충돌을 발생시킴
        for (int i = 0; i < DUPLICATE_COUNT; i++) {
            int sensorId = random.nextInt(50);
            long timestamp = baseTimestamp + random.nextInt(MOCK_PACKET_COUNT); // 기존 고유 범위 안의 랜덤 시간대
            int rawValue = 9999; // 다른 수치값 삽입

            HexPacket dupPacket = createMockPacket(sensorId, timestamp, rawValue);
            
            // 리스트 임의의 자리에 주입
            int insertIndex = random.nextInt(list.size() + 1);
            list.add(insertIndex, dupPacket);
        }

        return list;
    }

    /**
     * 바이너리 12바이트 모의 패킷 헬퍼 함수
     * 규격: [Header1: 0xAA] [Header2: 0x55] [SensorID: 1B] [Timestamp: 4B] [Value: 4B] [Checksum: 1B]
     */
    private static HexPacket createMockPacket(int sensorId, long timestamp, int rawValue) {
        byte[] data = new byte[12];
        data[0] = (byte) 0xAA;
        data[1] = (byte) 0x55;
        data[2] = (byte) (sensorId & 0xFF);
        
        // Unix Timestamp 32비트 정수 분할
        data[3] = (byte) ((timestamp >> 24) & 0xFF);
        data[4] = (byte) ((timestamp >> 16) & 0xFF);
        data[5] = (byte) ((timestamp >> 8) & 0xFF);
        data[6] = (byte) (timestamp & 0xFF);
        
        // 계측 수치 32비트 정수 분할
        data[7] = (byte) ((rawValue >> 24) & 0xFF);
        data[8] = (byte) ((rawValue >> 16) & 0xFF);
        data[9] = (byte) ((rawValue >> 8) & 0xFF);
        data[10] = (byte) (rawValue & 0xFF);

        // 배타적 논리합(XOR) 체크섬 연산 수행
        byte checksum = 0;
        for (int i = 0; i < 11; i++) {
            checksum ^= data[i];
        }
        data[11] = checksum;

        return new HexPacket(data);
    }
}
