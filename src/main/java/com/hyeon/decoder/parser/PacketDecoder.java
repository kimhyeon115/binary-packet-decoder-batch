package com.hyeon.decoder.parser;

import com.hyeon.decoder.model.DecodedData;
import com.hyeon.decoder.model.HexPacket;

import java.nio.ByteBuffer;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;

/**
 * 16진수 바이너리 바이트 배열 패킷을 해석하여 DecodedData 객체로 변환하는 고성능 패킷 파서 클래스입니다.
 * 비트 마스킹, 바이트 쉬프트 연산, 체크섬 검증을 수행합니다.
 */
public class PacketDecoder {
    private static final byte HEADER_1 = (byte) 0xAA;
    private static final byte HEADER_2 = (byte) 0x55;
    private static final int PACKET_LEN = 12; // 헤더(2) + 센서ID(1) + 시간(4) + 값(4) + 체크섬(1) = 12 Bytes

    /**
     * 바이트 패킷을 디코딩합니다.
     * 패킷 헤더 불일치 또는 체크섬 검증 실패 시 IllegalArgumentException을 발생시킵니다.
     */
    public static DecodedData decode(HexPacket packet) {
        byte[] data = packet.getRawData();

        // 1. 길이 검증
        if (data == null || data.length != PACKET_LEN) {
            throw new IllegalArgumentException("❌ [Decoder] 패킷 데이터의 길이가 유효하지 않습니다. (요구: " + PACKET_LEN + " Bytes)");
        }

        // 2. 패킷 헤더 동기화 확인 (0xAA, 0x55)
        if (data[0] != HEADER_1 || data[1] != HEADER_2) {
            throw new IllegalArgumentException("❌ [Decoder] 올바르지 않은 패킷 헤더 동기화 코드입니다.");
        }

        // 3. 체크섬 검증 (마지막 바이트를 제외한 11바이트 XOR 연산결과가 12번째 바이트와 같아야 함)
        byte checksum = 0;
        for (int i = 0; i < PACKET_LEN - 1; i++) {
            checksum ^= data[i];
        }
        if (checksum != data[PACKET_LEN - 1]) {
            throw new IllegalArgumentException(String.format("❌ [Decoder] 체크섬 에러! (기대치: %02X, 실제값: %02X)", checksum, data[PACKET_LEN - 1]));
        }

        // 4. 센서 ID 파싱 (3번째 바이트, 부호 없는 정수 0~255 변환을 위해 비트 마스킹)
        int sensorNum = data[2] & 0xFF;
        String sensorId = "SENSOR_" + String.format("%03d", sensorNum);

        // 5. Unix Timestamp 4바이트 파싱 (비트 쉬프트 연산 처리)
        // 4바이트를 병합하여 32비트 정수(정수형 Epoch)를 획득합니다.
        long epochSecond = ((data[3] & 0xFFL) << 24) |
                           ((data[4] & 0xFFL) << 16) |
                           ((data[5] & 0xFFL) << 8)  |
                           (data[6] & 0xFFL);

        LocalDateTime measuredAt = LocalDateTime.ofInstant(
                Instant.ofEpochSecond(epochSecond), 
                ZoneId.systemDefault()
        );

        // 6. 계측 16진수 수치 데이터 4바이트 파싱 및 10진수 실수 환산 (Scale Factor 적용)
        // 예: 수집 신호 16진수 int 1000 -> 10진수 1000 -> Scale Factor 1000.0 나눔 -> 1.000 mm 변위로 환산
        int rawValue = ((data[7] & 0xFF) << 24) |
                      ((data[8] & 0xFF) << 16) |
                      ((data[9] & 0xFF) << 8)  |
                      (data[10] & 0xFF);

        // 부호가 있는 32비트 정수형으로 복구한 뒤 실값 변환 (예: 1000 -> 1.000)
        double value = rawValue / 1000.0;

        return new DecodedData(sensorId, measuredAt, value);
    }
}
