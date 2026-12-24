# Concert K6 검증

이 디렉터리는 최대 TPS가 아니라 다음 비즈니스 보장을 재현한다.

- 활성 대기열은 동시에 최대 200개까지만 허용한다.
- 같은 좌석에 요청이 몰려도 예약은 한 건만 생성한다.
- 같은 사용자의 포인트 변경은 동시 요청의 합계와 일치한다.
- 같은 예약의 중복 결제는 결제·차감·상태 변경 한 번으로 수렴한다.
- 결제 대기 시간이 지난 예약은 좌석과 함께 만료 상태로 회수된다.
- 토큰은 발급 사용자만 보호 API와 대기열 상태 조회에 사용할 수 있다.

## 환경

- 애플리케이션: Java 17, Spring Boot 3.3.4, 포트 `18080`
- 저장소: MySQL 8.0.39(`13306`), Redis 7.2(`16379`), Kafka 3.7.0(`19092`)
- 부하 도구: k6 1.0.0
- 측정 장비: Apple M4 Pro 14-core, 24 GB RAM
- 애플리케이션과 k6가 한 로컬 장비에서 함께 실행된다.

따라서 지연시간과 처리량은 운영 용량이 아니라 로컬 재현 결과다.

## 실행

```bash
docker compose -f docker-compose.loadtest.yml up -d
docker compose -f docker-compose.loadtest.yml exec -T mysql \
  mysql -uconcert -pconcert123 concert < k6/fixtures.sql
docker compose -f docker-compose.loadtest.yml exec -T redis redis-cli FLUSHDB
```

```bash
./gradlew bootRun --args='\
--server.port=18080 \
--spring.datasource.url=jdbc:mysql://127.0.0.1:13306/concert \
--spring.datasource.username=concert \
--spring.datasource.password=concert123 \
--spring.data.redis.host=127.0.0.1 \
--spring.data.redis.port=16379 \
--spring.jpa.hibernate.ddl-auto=update \
--spring.sql.init.mode=never \
--spring.kafka.bootstrap-servers=127.0.0.1:19092'
```

대기열 검증 전 Redis를 비운 뒤 실행한다.

```bash
k6 run --summary-export k6/results/queue-capacity.json \
  k6/queue-capacity.js
docker compose -f docker-compose.loadtest.yml exec -T redis redis-cli FLUSHDB
k6 run --summary-export k6/results/token-owner-authorization.json \
  k6/token-owner-authorization.js
```

좌석 검증 전 Fixture와 Redis를 각각 초기화한다.

```bash
k6 run --summary-export k6/results/same-seat-integrity.json \
  k6/same-seat-integrity.js
```

포인트 충전과 중복 결제는 기본 Fixture를 매 실행 전 다시 적재한다.

```bash
k6 run --summary-export k6/results/point-charge-integrity.json \
  k6/point-charge-integrity.js
k6 run --summary-export k6/results/payment-idempotency.json \
  k6/payment-idempotency.js
```

Outbox 장애 복구는 전용 Kafka만 중단한 뒤 결제를 실행하고, DB의 `SEND_FAIL`과
미소비 상태를 확인한 다음 Kafka를 다시 시작한다. 10초 retry scheduler 이후
`SEND_SUCCESS`와 `processed_payment_event` 1건으로 바뀌어야 한다.

```bash
docker stop concert_loadtest_kafka
k6 run --summary-export k6/results/payment-outbox-kafka-down.json \
  k6/payment-idempotency.js
docker compose -f docker-compose.loadtest.yml up -d kafka
```

예약 만료 회수는 전용 Fixture를 적재한 뒤 실행한다. 1분 cron 위상 때문에
최대 70초 동안 좌석 조회 API를 폴링한다.

```bash
docker compose -f docker-compose.loadtest.yml exec -T mysql \
  mysql -uconcert -pconcert123 concert < k6/fixtures-expired-reservations.sql
docker compose -f docker-compose.loadtest.yml exec -T redis redis-cli FLUSHDB
k6 run --summary-export k6/results/seat-expiry-recovery.json \
  k6/seat-expiry-recovery.js
```

결제와 예약 만료가 같은 순간에 겹치는 상황은 스크립트가 Fixture 적재와 DB 확인까지 수행한다.
`paid_but_expired`와 `paid_but_seat_open`이 0이어야 한다.

```bash
k6/run-payment-expiry-race.sh
```

## 저장소 교차 검증

대기열 실행 후 Redis에 활성 200개와 대기 100개가 있어야 한다.

```bash
docker compose -f docker-compose.loadtest.yml exec -T redis redis-cli \
  EVAL "return {redis.call('zcard', 'activeTokenIndex'), redis.call('zcard', 'waitingToken')}" 0
```

좌석 실행 후 예약 한 건과 `UNAVAILABLE` 좌석이 있어야 한다.

```bash
docker compose -f docker-compose.loadtest.yml exec -T mysql \
  mysql -uconcert -pconcert123 -N -e \
  'SELECT COUNT(*) FROM reservation; SELECT status FROM seat WHERE id=1;' concert
```

동시 결제 후에는 결제 1건, 잔액 100,000, 예약 `COMPLETED`, Outbox
`SEND_SUCCESS` 1건, `processed_payment_event` 1건을 확인한다.
포인트 충전 후에는 사용자 1의 잔액이 10,000이어야 한다. 예약 만료 후에는
예약 `EXPIRED` 50건과 좌석 `AVAILABLE` 50건이어야 한다.

## 실측 결과

활성 정원 200명에 신규 사용자 300명이 동시에 토큰을 발급받는 조건을 3회 반복했다.

| 구현 | 활성/대기 | p95 (1회, 2회, 3회) |
|---|---|---|
| 전역 락 | 모두 200/100 | 810ms, 449ms, 458ms |
| Lua/ZSET | 모두 200/100 | 230ms, 132ms, 87ms |

- 원시 결과는 `results/` 아래 JSON 파일에 있다.
- 결제 이벤트 소비자는 중복 수신만 막으며, 실제 후속 업무는 아직 구현하지 않았다.
