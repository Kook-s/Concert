#!/bin/bash
# 결제와 예약 만료가 같은 순간에 겹치는 상황을 재현하고, 결제된 예약이 만료로 바뀌었는지 DB로 확인한다.
# 사용: k6/run-payment-expiry-race.sh [결과 파일]
set -euo pipefail
cd "$(dirname "$0")/.."
USERS=${USERS:-100}
COMPOSE="docker compose -f docker-compose.loadtest.yml"
db() { $COMPOSE exec -T mysql mysql -uconcert -pconcert123 -N concert 2>/dev/null; }

# 만료 스케줄러는 매분 0초에 실행된다. 준비 시간이 남도록 15초 이상 뒤의 0초를 고른다.
EXPIRE_AT_MS=$(python3 -c 'import time; n=time.time()+15; print(int((n//60+1)*60)*1000)')
RESERVED_AT=$(python3 -c "from datetime import datetime,timedelta as t; print(datetime.fromtimestamp($EXPIRE_AT_MS/1000)-t(minutes=5,milliseconds=1))")

python3 - "$USERS" "$RESERVED_AT" <<'P' | db
import sys
n, at = int(sys.argv[1]), sys.argv[2]
print("SET FOREIGN_KEY_CHECKS=0;")
for t in "processed_payment_event outbox_entity payment point reservation seat concert_schedule concert users".split():
    print(f"TRUNCATE TABLE {t};")
print("SET FOREIGN_KEY_CHECKS=1;")
print("INSERT INTO concert (id,title,description,status) VALUES (1,'race','race','AVAILABLE');")
print("INSERT INTO concert_schedule (id,concert_id,reservation_at,deadline,concert_at) VALUES (1,1,DATE_SUB(NOW(),INTERVAL 1 DAY),DATE_ADD(NOW(),INTERVAL 2 DAY),DATE_ADD(NOW(),INTERVAL 7 DAY));")
for i in range(1, n + 1):
    print(f"INSERT INTO users (id,username) VALUES ({i},'race-{i}');")
    print(f"INSERT INTO point (user_id,amount,last_update_at) VALUES ({i},100000,NOW());")
    print(f"INSERT INTO seat (id,concert_schedule_id,seat_no,status,reservation_at,seat_price) VALUES ({i},1,{i},'UNAVAILABLE','{at}',100000);")
    print(f"INSERT INTO reservation (id,concert_id,concert_schedule_id,seat_id,user_id,status,reservation_at) VALUES ({i},1,1,{i},{i},'PAYMENT_WAITING','{at}');")
P
$COMPOSE exec -T redis redis-cli FLUSHDB >/dev/null
k6 run -q -e USERS="$USERS" -e EXPIRE_AT_MS="$EXPIRE_AT_MS" -e LEAD_MS="${LEAD_MS:-150}" \
  --summary-export "${1:-/tmp/payment-expiry-race.json}" k6/payment-expiry-race.js 2>&1 | grep -E 'race_payment|level=error' || true
sleep 5
db <<'Q'
SELECT CONCAT('payments=', COUNT(p.id),
  ' paid_but_expired=', COALESCE(SUM(p.id IS NOT NULL AND r.status='EXPIRED'),0),
  ' paid_but_seat_open=', COALESCE(SUM(p.id IS NOT NULL AND s.status='AVAILABLE'),0),
  ' unpaid_not_expired=', COALESCE(SUM(p.id IS NULL AND r.status<>'EXPIRED'),0),
  ' point_mismatch=', COALESCE(SUM((p.id IS NOT NULL) <> (pt.amount=0)),0))
FROM reservation r JOIN seat s ON s.id=r.seat_id JOIN point pt ON pt.user_id=r.user_id
LEFT JOIN payment p ON p.reservation_id=r.id;
Q
