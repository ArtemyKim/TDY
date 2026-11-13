"""
서울 노선 도로 형상 수집기 (이례상황과 노선 겹침 판정 정밀도용, FR-11)

  무엇을: data/seoul_routes.csv 의 노선 718개에 대해 서울시 버스 API getRoutePath 를 1번씩 호출해
          노선의 도로 형상 좌표열을 data/seoul_route_paths.csv 에 저장한다.
  키:     공공데이터포털 "서울특별시_노선정보조회" 일반 인증키(Decoding). 하루 1,000건이면 한 번에 끝난다.
  사용법: python collect_seoul_paths.py --key 키
          python collect_seoul_paths.py --status
  경기도는 형상 API 가 없어서 정류장 좌표를 직선으로 잇는 근사를 쓴다 (백엔드 RouteService.getPath 가 처리).
"""
import argparse
import csv
import json
import sys
import time
import urllib.parse
import urllib.request
from pathlib import Path

HERE = Path(__file__).resolve().parent
DATA = HERE / "data"
API = "http://ws.bus.go.kr/api/rest/busRouteInfo/getRoutePath"


def main() -> int:
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("--key")
    ap.add_argument("--limit", type=int, default=1000)
    ap.add_argument("--sleep", type=float, default=0.15)
    ap.add_argument("--status", action="store_true")
    a = ap.parse_args()

    routes_path, out_path = DATA / "seoul_routes.csv", DATA / "seoul_route_paths.csv"
    with routes_path.open(encoding="utf-8-sig", newline="") as f:
        ids = [r["route_id"] for r in csv.DictReader(f)]
    done = set()
    if out_path.exists():
        with out_path.open(encoding="utf-8-sig", newline="") as f:
            done = {r["route_id"] for r in csv.DictReader(f)}
    print(f"서울 노선 {len(ids)}개 / 형상 받은 노선 {len(done)}개 / 남음 {len(ids) - len(done)}개")
    if a.status:
        return 0
    if not a.key:
        print("--key 를 넣어 주세요")
        return 2

    targets = [i for i in ids if i not in done][: a.limit]
    new = not out_path.exists()
    ok = fail = 0
    with out_path.open("a", encoding="utf-8-sig", newline="") as f:
        w = csv.writer(f)
        if new:
            w.writerow(["route_id", "seq", "lat", "lng"])
        for n, rid in enumerate(targets, 1):
            url = f"{API}?serviceKey={urllib.parse.quote(a.key, safe='')}&busRouteId={rid}&resultType=json"
            try:
                with urllib.request.urlopen(url, timeout=15) as res:
                    body = res.read().decode("utf-8", errors="replace")
                if body.lstrip().startswith("<"):
                    if "LIMITED_NUMBER" in body:
                        print("\n[중단] 일일 트래픽 한도 초과 — 다른 키로 이어서 실행하세요")
                        break
                    raise RuntimeError(body[:100])
                data = json.loads(body)
                code = str(data.get("msgHeader", {}).get("headerCd", "0"))
                items = (data.get("msgBody") or {}).get("itemList") or []
                if code not in ("0", "4"):
                    raise RuntimeError(data.get("msgHeader", {}).get("headerMsg", code))
                for i, it in enumerate(items, 1):
                    w.writerow([rid, i, it.get("gpsY"), it.get("gpsX")])
                f.flush()
                ok += 1
                if n % 50 == 0 or n == len(targets):
                    print(f"  [{n:4d}/{len(targets)}] {rid} 좌표 {len(items)}개")
            except Exception as e:  # noqa: BLE001
                fail += 1
                print(f"  [{n:4d}] {rid} 실패: {str(e)[:80]}")
            time.sleep(a.sleep)
    print(f"\n성공 {ok} / 실패 {fail}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
