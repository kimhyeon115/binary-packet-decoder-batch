# 고속 PLC 바이너리 패킷 디코더 및 일괄 적재 엔진 (`binary-packet-decoder-batch`)

이 프로젝트는 실무(세인티 재직 시절 현대자동차 생산라인 PLC 수집 솔루션 구축)에서 수행했던 **16진수 바이너리 신호 해석 및 안정적 DB 적재 모듈**을 자바 고성능 아키텍처로 모의 구현한 기술 데모 저장소입니다. 

네트워크에서 고속 유입되는 원천 바이트 배열(Byte Array/Hex) 패킷을 빠르게 디코딩(10진수 물리 수치 변환)하고, 네트워크 불안정으로 인한 **데이터 중복 유입 상황**에서도 시스템 예외 없이 안전하게 적재를 완수하는 **INSERT IGNORE 배치 파이프라인(멱등성 보장)** 성능을 증명합니다.

---

## 💡 현업 문제 해결 패러다임

```
[바이너리 원천 패킷 (12 Bytes)]
 ┌── 헤더 (2B) ──┬── 센서 ID (1B) ──┬── 타임스탬프 (4B) ──┬── 계측값 (4B) ──┬── 체크섬 (1B) ──┐
 │  0xAA  0x55   │      0x05       │   0x60B612C0     │   0x000003E8    │      0x3E       │
 └───────────────┴─────────────────┴──────────────────┴─────────────────┴─────────────────┘
                                           │
                              [비트 연산 / 디코딩 연산]
                                           ▼
                             "SENSOR_005 / 2026-06-22 13:20:00 / 1.000mm"

                                           │
                                  [적재 시나리오 검증]
                                           ▼
   - 시나리오 A: 일반 INSERT Batch ─────> ❌ 1건이라도 중복 키가 있으면 전체 배치 롤백 및 중단 (SQL Exception)
   - 시나리오 B: INSERT IGNORE Batch ──>  중복 패킷은 경고로 건너뛰고 새 데이터만 무중단 완수 (멱등성 확보)
```

### 1. 저수준 바이너리 디코딩 (Bitwise Operations)
* 가독성 높은 JSON이나 XML 텍스트가 아닌, 하드웨어 장치(PLC)가 쏟아내는 **12바이트 고정 규격 바이너리 패킷**을 직접 수집합니다.
* 자바의 `ByteBuffer`와 **비트 연산(Bitwise Operations, Shift & Masking)**을 활용하여 CPU 리소스를 최소화하며 초고속으로 데이터를 10진수 물리량으로 파싱합니다.
* 데이터 전송 중 소실이나 변형을 막기 위한 **배타적 논리합(XOR) 체크섬 검증 알고리즘**을 내장하여 완벽한 신뢰성을 가집니다.

### 2. INSERT IGNORE를 이용한 데이터 중복 제어 및 멱등성 확보
* **문제 배경**: 무선 LTE 게이트웨이나 PLC 네트워크 통신 불안정으로 인해 동일 데이터가 짧은 간격으로 중복 유입되는 것은 현업에서 매우 일상적입니다.
* **DB 유니크 제약**: 데이터 중복 적재를 막기 위해 테이블에 `sensor_id` + `measured_at` 복합 유니크 제약 조건을 설정합니다.
* **INSERT IGNORE 해결책**: 
  * 일반 배치 삽입 중 1건만 유니크 제약 위반이 발생해도 배치 전체가 실패하고 롤백됩니다.
  * 쿼리에 **`INSERT IGNORE`**를 적용하여 중복 키 충돌 시 해당 특정 행만 데이터베이스 내부에서 부드럽게 무시(Ignore)하게 만듭니다.
  * 이를 통해 어떠한 중복 위반 상황에서도 예외 처리를 위한 서버 스레드 정지나 롤백 낭비 없이 **무중단 대량 적재 및 멱등성(Idempotency)**을 완수합니다.

---

## 📂 프로젝트 주요 구성 요소

* [AppMain.java](file:///C:/MyWork/binary-packet-decoder-batch/src/main/java/com/hyeon/decoder/AppMain.java): 가상 Hex 패킷 대량 생성 및 디코딩, 중복 적재 벤치마크 테스트 총괄 구동기.
* [PacketDecoder.java](file:///C:/MyWork/binary-packet-decoder-batch/src/main/java/com/hyeon/decoder/parser/PacketDecoder.java): 바이트 배열 해석, XOR 체크섬 검증, 비트 연산 디코딩 핵심 알고리즘.
* [DatabaseConfig.java](file:///C:/MyWork/binary-packet-decoder-batch/src/main/java/com/hyeon/decoder/db/DatabaseConfig.java): `UNIQUE KEY` 인덱스가 적용된 H2 인메모리 DB 설정 클래스.
* [HexPacket.java](file:///C:/MyWork/binary-packet-decoder-batch/src/main/java/com/hyeon/decoder/model/HexPacket.java) / [DecodedData.java](file:///C:/MyWork/binary-packet-decoder-batch/src/main/java/com/hyeon/decoder/model/DecodedData.java): 패킷 및 가공 계측 정보 캡슐화 DTO.
* [UnsafeBatchProcessor.java](file:///C:/MyWork/binary-packet-decoder-batch/src/main/java/com/hyeon/decoder/service/UnsafeBatchProcessor.java): 중복 유입 시 SQL 에러로 예외 롤백이 일어나는 일반 배치 적재 서비스 (Before).
* [IgnoreBatchProcessor.java](file:///C:/MyWork/binary-packet-decoder-batch/src/main/java/com/hyeon/decoder/service/IgnoreBatchProcessor.java): INSERT IGNORE 배치를 통해 멱등성 적재를 안전하게 실행하는 최적화 서비스 (After).

---

## 🔬 시뮬레이션 및 벤치마크 검증 결과

고유 패킷 **10,000건**과 의도적인 중복 패킷 **1,000건**이 혼입된 총 **11,000건의 수신 큐**를 가동하여 적재를 시도한 검증 결과입니다.

| 적재 기법 시나리오 | 💀 1. 일반 INSERT Batch (Unsafe) | 🛡️ 2. INSERT IGNORE Batch (Optimized) |
| :--- | :--- | :--- |
| **중복 데이터 유입 시** | ❌ **DB 예외 폭발 & 작업 중단** (`SQLException`) |  **예외 없이 무중단 건너뛰기 스킵** |
| **트랜잭션 롤백 여부** |  **전체 롤백 발생** (이미 정상 적재된 데이터도 취소됨) | ❌ **롤백 없음** (새 데이터는 모두 커밋 완수) |
| **최종 적재 결과 카운트** | `0 건` 적재됨 (전체 복구 마비) | **`10,000 건`** 적재 성공 (1,000건 중복 자동 제외) |
| **적재 신뢰성 (멱등성)** | ❌ 불완전함 |  **완전 무결함** (반복 요청 시에도 동일 결과 보장) |

---

## 💻 빌드 및 실행 가이드

프로젝트는 JDK 17 및 Maven 빌드 툴을 기본 스펙으로 삼고 있습니다. H2 메모리 DB의 MySQL 호환성 지시어(`MODE=MySQL`)가 내장되어 있어 별도의 DB 없이 즉시 실행 가능합니다.

```bash
# 프로젝트 빌드
mvn clean package

# 벤치마크 테스트 어플리케이션 구동
mvn exec:java -Dexec.mainClass="com.hyeon.decoder.AppMain"
```

### 📋 실행 콘솔 로그 출력 결과

```text
==================================================================
📟 High-Performance PLC Hex Packet Decoder & Batch Indestructible
==================================================================
✅ [Database] H2 인메모리 테이블 'sensor_logs'가 생성되었습니다 (MySQL 호환 모드).

📡 [PLC Simulator] 원천 16진수 바이너리 수신 패킷 생성을 시작합니다...
✅ [PLC Simulator] 11000개 패킷 수신 완료. (고유 패킷: 10000개, 중복 패킷: 1000개)

⚙️ [Decoder] 패킷 디코딩 및 무결성(Checksum) 검증을 가동합니다...
✅ [Decoder] 전체 패킷 디코딩 완료! (소요 시간: 14ms)
   -> [디코딩 샘플 1]: DecodedData{sensorId='SENSOR_003', measuredAt=2026-06-21T13:25:52, value=-0.177}
   -> [디코딩 샘플 2]: DecodedData{sensorId='SENSOR_024', measuredAt=2026-06-21T13:25:53, value=0.482}

------------------------------------------------------------------
🧪 1단계 검증: 일반 INSERT Batch 적재 시도 (중복 유입 발생 시)
------------------------------------------------------------------
🚨 1. 일반 INSERT Batch 프로세스 구동 시작
🔥 [CRITICAL DB ERROR] 중복 키 유입으로 배치 트랜잭션이 중단 및 롤백되었습니다!
   -> 예외 메시지: Unique index or primary key violation: "CONSTRAINT_INDEX_C ON PUBLIC.SENSOR_LOGS(SENSOR_ID NULLS FIRST, MEASURED_AT NULLS FIRST) VALUES ( /* key:1002 */ 'SENSOR_037', TIMESTAMP '2026-06-21 13:26:07')" ...
   -> 예상된 예외 처리 완료.
👉 최종 적재 성공 건수: 0건 (중복 실패로 0건 롤백됨)

------------------------------------------------------------------
🧪 2단계 검증: INSERT IGNORE Batch 적재 시도 (멱등성 확보)
------------------------------------------------------------------
🛡️ 2. INSERT IGNORE Batch 프로세스 구동 시작
✅ [Ignore Batch] 중복 자동 건너뛰기 완료! 총 11000개 패킷 처리 완료 (46ms)
👉 최종 적재 성공 건수: 10000건 (기대치: 10000건)

==================================================================
👋 시뮬레이션이 종료되었습니다. 설계 문서 분석은 README.md를 참조하세요.
==================================================================
```
