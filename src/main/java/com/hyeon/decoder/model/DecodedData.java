package com.hyeon.decoder.model;

import java.time.LocalDateTime;

/**
 * 16진수 바이너리 패킷을 디코딩하여 사람이 읽고 DB에 적재할 수 있도록 정규화한 데이터 객체입니다.
 */
public class DecodedData {
    private final String sensorId;
    private final LocalDateTime measuredAt;
    private final double value;

    public DecodedData(String sensorId, LocalDateTime measuredAt, double value) {
        this.sensorId = sensorId;
        this.measuredAt = measuredAt;
        this.value = value;
    }

    public String getSensorId() {
        return sensorId;
    }

    public LocalDateTime getMeasuredAt() {
        return measuredAt;
    }

    public double getValue() {
        return value;
    }

    @Override
    public String toString() {
        return "DecodedData{" +
                "sensorId='" + sensorId + '\'' +
                ", measuredAt=" + measuredAt +
                ", value=" + value +
                '}';
    }
}
