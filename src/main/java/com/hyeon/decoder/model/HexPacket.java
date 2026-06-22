package com.hyeon.decoder.model;

/**
 * 하드웨어 단말(PLC)에서 전송한 원천 16진수 바이너리 바이트 배열 데이터를 저장하는 객체입니다.
 */
public class HexPacket {
    private final byte[] rawData;

    public HexPacket(byte[] rawData) {
        this.rawData = rawData;
    }

    public byte[] getRawData() {
        return rawData;
    }

    /**
     * 콘솔 가독성을 위해 16진수 문자열 포맷으로 변환합니다.
     */
    public String toHexString() {
        StringBuilder sb = new StringBuilder();
        for (byte b : rawData) {
            sb.append(String.format("%02X ", b));
        }
        return sb.toString().trim();
    }
}
