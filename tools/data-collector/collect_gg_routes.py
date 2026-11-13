"""
경기도 노선 기본정보 수집기 (탈때야 프로젝트와 독립된 1회성 도구)

  무엇을:  gg_route_ids.txt 의 노선 ID 하나당 공공데이터포털 '경기도_버스노선 조회' API 의
           getBusRouteInfoItemv2 를 1번 호출해 노선번호·유형·기점·종점·첫차/막차·배차간격을 받아
           data/gg_routes.csv 에 한 줄씩 추가한다.
  왜:      경기도 노선경유정류소 CSV 에는 노선 ID 만 있고 이름이 없어서.
  한도:    키 하나당 하루 1,000건. 이어서 실행하면 이미 받은 노선은 건너뛰므로
           키를 바꿔 가며 여러 번 돌리면 하루 만에 4,549개를 모두 받을 수 있다.

  사용법 (Python 3.9+ 표준 라이브러리만 사용, 설치할 것 없음):
      python collect_gg_routes.py --key 여기에_일반인증키_Decoding
      python collect_gg_routes.py --key 두번째키        ← 이어서 받음
      python collect_gg_routes.py --status              ← 진행 상황만 출력
      python collect_gg_routes.py --key 키 --sweep       ← (약 20건 호출) 현재 운행 중인 노선 목록을 받아
                                                           data/gg_route_list.csv 에 저장하고, "결과 없음" 노선이
                                                           정말 폐지된 것인지 대조해 준다
      python collect_gg_routes.py --key 키 --active      ← sweep 으로 받은 "운행 중" 노선 전체를 대상으로 노선 정보 수집
                                                           (gg_route_ids.txt 대신 gg_route_list.csv 를 입력으로 씀)
      python collect_gg_routes.py --key 키 --stations    ← 정류장 순서 수집: gg_routes.csv 에 있는데 gg_route_stops.csv 에
                                                           순서가 없는 노선에 대해 getBusRouteStationListv2 를 호출해
                                                           data/gg_route_stops_api.csv 에 저장 (이것도 키당 1,000건)

  옵션:
      --limit 1000     이 키로 최대 몇 건 호출할지 (기본 1000)
      --sleep 0.15     호출 간격(초). 너무 빠르면 서버가 거부할 수 있어 기본 0.15
      --retry-failed   이전에 실패(네트워크 오류 등)한 노선을 다시 시도
      --ids 파일경로    노선 ID 목록 파일 (기본 data/gg_route_ids.txt)
      --out 파일경로    결과 CSV (기본 data/gg_routes.csv)

  키는 공공데이터포털 마이페이지의 "일반 인증키(Decoding)" 를 쓴다. Encoding 키를 넣으면 % 가 이중 인코딩되어
  SERVICE_KEY_IS_NOT_REGISTERED 오류가 난다.
"""
import argparse
import csv
import json
import os
import sys
import time
import urllib.error
import urllib.parse
import urllib.request
import xml.etree.ElementTree as ET
from datetime import datetime
from pathlib import Path

HERE = Path(__file__).resolve().parent
API = "https://apis.data.go.kr/6410000/busrouteservice/v2/getBusRouteInfoItemv2"
LIST_API = "https://apis.data.go.kr/6410000/busrouteservice/v2/getBusRouteListv2"
STATION_API = "https://apis.data.go.kr/6410000/busrouteservice/v2/getBusRouteStationListv2"
STATION_COLUMNS = ["route_id", "seq", "stop_id", "stop_name", "stop_number", "lng", "lat", "region_name", "turn_yn", "center_yn", "collected_at"]
# 노선 목록 조회 키워드: 노선명에 이 글자가 포함된 노선을 돌려준다. 숫자 0~9 로 거의 전부 잡히고 나머지는 보완용
SWEEP_KEYWORDS = list("0123456789") + ["M", "G", "P", "A", "N", "마을", "순환", "셔틀", "땡큐"]

# 결과 CSV 컬럼 (백엔드 routes 테이블 + 참고용 몇 개)
COLUMNS = [
    "route_id", "number", "type_cd", "type_name", "region_name", "district_cd",
    "origin", "destination", "up_first", "up_last", "down_first", "down_last",
    "peek_alloc", "npeek_alloc", "company", "collected_at",
]

# data.go.kr 공통 오류 코드 (XML 로 옴) — 이 중 일부는 "오늘은 더 못 함" 신호
PORTAL_STOP_CODES = {
    "22": "일일 트래픽 한도 초과 (LIMITED_NUMBER_OF_SERVICE_REQUESTS_EXCEEDS)",
    "30": "등록되지 않은 서비스키 (SERVICE_KEY_IS_NOT_REGISTERED)",
    "31": "기한 만료된 서비스키 (DEADLINE_HAS_EXPIRED)",
    "32": "등록되지 않은 IP (UNREGISTERED_IP)",
    "33": "서명되지 않은 호출 (UNSIGNED_CALL)",
}


def load_ids(path: Path) -> list[str]:
    return [l.strip() for l in path.read_text(encoding="utf-8").splitlines() if l.strip()]


def load_done(out: Path) -> set[str]:
    if not out.exists():
        return set()
    with out.open(encoding="utf-8-sig", newline="") as f:
        return {row["route_id"] for row in csv.DictReader(f)}


def load_failed(path: Path) -> dict[str, str]:
    if not path.exists():
        return {}
    out = {}
    for line in path.read_text(encoding="utf-8").splitlines():
        if "\t" in line:
            rid, reason = line.split("\t", 1)
            out[rid] = reason
    return out


def save_failed(path: Path, failed: dict[str, str]) -> None:
    path.write_text("".join(f"{k}\t{v}\n" for k, v in sorted(failed.items())), encoding="utf-8")


class StopNow(Exception):
    """오늘은 더 호출해도 소용없는 상황 (한도 초과, 키 오류)"""


def fetch(key: str, route_id: str, timeout: float = 15.0) -> dict | None:
    """노선 1건 조회. 정상이면 dict, 결과 없음이면 None, 계속 못 하면 StopNow."""
    url = f"{API}?serviceKey={urllib.parse.quote(key, safe='')}&routeId={route_id}&format=json"
    req = urllib.request.Request(url, headers={"User-Agent": "tdy-data-collector/1.0"})
    with urllib.request.urlopen(req, timeout=timeout) as res:
        body = res.read().decode("utf-8", errors="replace")

    # 포털 공통 오류는 JSON 이 아니라 XML 로 온다
    if body.lstrip().startswith("<"):
        try:
            root = ET.fromstring(body)
            code = (root.findtext(".//returnReasonCode") or root.findtext(".//resultCode") or "").strip()
            msg = (root.findtext(".//returnAuthMsg") or root.findtext(".//resultMsg") or "").strip()
        except ET.ParseError:
            code, msg = "", body[:120]
        if code in PORTAL_STOP_CODES:
            raise StopNow(f"{PORTAL_STOP_CODES[code]} [{code}] {msg}")
        raise RuntimeError(f"포털 오류 [{code}] {msg}")

    data = json.loads(body)
    resp = data.get("response", data)
    header = resp.get("msgHeader") or {}
    rc = str(header.get("resultCode", "0"))
    if rc == "4":          # 결과 없음 (폐지 노선 등)
        return None
    if rc not in ("0", "00"):
        raise RuntimeError(f"API 오류 resultCode={rc} {header.get('resultMessage', '')}")
    item = (resp.get("msgBody") or {}).get("busRouteInfoItem")
    if isinstance(item, list):
        item = item[0] if item else None
    return item


def to_row(route_id: str, item: dict) -> dict:
    g = lambda k: ("" if item.get(k) is None else str(item.get(k)).strip())
    return {
        "route_id": route_id,
        "number": g("routeName"),
        "type_cd": g("routeTypeCd"),
        "type_name": g("routeTypeName"),
        "region_name": g("regionName"),
        "district_cd": g("districtCd"),
        "origin": g("startStationName"),
        "destination": g("endStationName"),
        "up_first": g("upFirstTime"),
        "up_last": g("upLastTime"),
        "down_first": g("downFirstTime"),
        "down_last": g("downLastTime"),
        "peek_alloc": g("peekAlloc"),
        "npeek_alloc": g("nPeekAlloc"),
        "company": g("companyName"),
        "collected_at": datetime.now().strftime("%Y-%m-%d %H:%M:%S"),
    }


def get_json(url: str, timeout: float = 15.0) -> dict | None:
    """공통 GET. 포털 오류(XML)는 StopNow/RuntimeError, 결과 없음(4)은 None, 정상은 response dict"""
    req = urllib.request.Request(url, headers={"User-Agent": "tdy-data-collector/1.0"})
    with urllib.request.urlopen(req, timeout=timeout) as res:
        body = res.read().decode("utf-8", errors="replace")
    if body.lstrip().startswith("<"):
        try:
            root = ET.fromstring(body)
            code = (root.findtext(".//returnReasonCode") or root.findtext(".//resultCode") or "").strip()
            msg = (root.findtext(".//returnAuthMsg") or root.findtext(".//resultMsg") or "").strip()
        except ET.ParseError:
            code, msg = "", body[:120]
        if code in PORTAL_STOP_CODES:
            raise StopNow(f"{PORTAL_STOP_CODES[code]} [{code}] {msg}")
        raise RuntimeError(f"포털 오류 [{code}] {msg}")
    resp = json.loads(body)
    resp = resp.get("response", resp)
    rc = str((resp.get("msgHeader") or {}).get("resultCode", "0"))
    if rc == "4":
        return None
    if rc not in ("0", "00"):
        raise RuntimeError(f"API 오류 resultCode={rc} {(resp.get('msgHeader') or {}).get('resultMessage', '')}")
    return resp


def fetch_stations(key: str, route_id: str) -> list[dict] | None:
    """노선 경유 정류장 순서 (getBusRouteStationListv2). 결과 없음이면 None"""
    url = f"{STATION_API}?serviceKey={urllib.parse.quote(key, safe='')}&routeId={route_id}&format=json"
    resp = get_json(url)
    if resp is None:
        return None
    items = (resp.get("msgBody") or {}).get("busRouteStationList") or []
    return items if isinstance(items, list) else [items]


def station_rows(route_id: str, items: list[dict]) -> list[dict]:
    g = lambda it, k: ("" if it.get(k) is None else str(it.get(k)).strip())
    now = datetime.now().strftime("%Y-%m-%d %H:%M:%S")
    return [{
        "route_id": route_id, "seq": g(it, "stationSeq"), "stop_id": g(it, "stationId"),
        "stop_name": g(it, "stationName"), "stop_number": g(it, "mobileNo"),
        "lng": g(it, "x"), "lat": g(it, "y"), "region_name": g(it, "regionName"),
        "turn_yn": g(it, "turnYn"), "center_yn": g(it, "centerYn"), "collected_at": now,
    } for it in items]


def collect_stations(key: str, ids: list[str], out_dir: Path, limit: int, sleep: float, retry_failed: bool) -> int:
    """정류장 순서 수집 본체. 결과: data/gg_route_stops_api.csv (노선 단위로 이어받기)"""
    out_path = out_dir / "gg_route_stops_api.csv"
    failed_path = out_dir / "gg_route_stops_api_failed.txt"
    done: set[str] = set()
    if out_path.exists():
        with out_path.open(encoding="utf-8-sig", newline="") as f:
            done = {r["route_id"] for r in csv.DictReader(f)}
    failed = load_failed(failed_path)
    targets = [i for i in ids if i not in done and (retry_failed or i not in failed)][:limit]
    print(f"정류장 순서: 대상 {len(ids)}개 노선 / 이미 받음 {len(done)} / 이번 실행 최대 {len(targets)}건")
    if not targets:
        return 0
    new_file = not out_path.exists()
    ok = none = err = 0
    with out_path.open("a", encoding="utf-8-sig", newline="") as f:
        w = csv.DictWriter(f, fieldnames=STATION_COLUMNS)
        if new_file:
            w.writeheader()
        try:
            for n, rid in enumerate(targets, 1):
                try:
                    items = fetch_stations(key, rid)
                except StopNow as e:
                    print(f"\n[중단] {e}\n→ 다른 키로 다시 실행하면 여기서부터 이어집니다.")
                    break
                except (urllib.error.URLError, TimeoutError, json.JSONDecodeError, RuntimeError, OSError) as e:
                    err += 1
                    failed[rid] = f"{type(e).__name__}: {e}"[:200]
                    print(f"  [{n:4d}] {rid} 실패: {failed[rid][:80]}")
                else:
                    if not items:
                        none += 1
                        failed[rid] = "결과 없음"
                    else:
                        for row in station_rows(rid, items):
                            w.writerow(row)
                        f.flush()
                        done.add(rid)
                        failed.pop(rid, None)
                        ok += 1
                        if n % 50 == 0 or n == len(targets):
                            print(f"  [{n:4d}/{len(targets)}] {rid} 정류장 {len(items)}개")
                time.sleep(sleep)
        except KeyboardInterrupt:
            print("\n사용자 중단 — 받은 것은 저장돼 있습니다.")
    save_failed(failed_path, failed)
    remaining = [i for i in ids if i not in done]
    print(f"\n이번 실행 결과: 성공 {ok} / 결과없음 {none} / 오류 {err}  →  남은 노선 {len(remaining)}개")
    return 0


def fetch_list(key: str, keyword: str, timeout: float = 15.0) -> list[dict]:
    """getBusRouteListv2 — 키워드가 포함된 운행 노선 목록 (routeId, routeName, routeTypeCd, regionName)"""
    url = f"{LIST_API}?serviceKey={urllib.parse.quote(key, safe='')}&keyword={urllib.parse.quote(keyword)}&format=json"
    req = urllib.request.Request(url, headers={"User-Agent": "tdy-data-collector/1.0"})
    with urllib.request.urlopen(req, timeout=timeout) as res:
        body = res.read().decode("utf-8", errors="replace")
    if body.lstrip().startswith("<"):
        root = ET.fromstring(body)
        code = (root.findtext(".//returnReasonCode") or "").strip()
        if code in PORTAL_STOP_CODES:
            raise StopNow(PORTAL_STOP_CODES[code])
        raise RuntimeError(f"포털 오류 [{code}]")
    resp = json.loads(body).get("response", {})
    rc = str((resp.get("msgHeader") or {}).get("resultCode", "0"))
    if rc == "4":
        return []
    items = (resp.get("msgBody") or {}).get("busRouteList") or []
    return items if isinstance(items, list) else [items]


def sweep(key: str, ids: list[str], done: set[str], out_dir: Path, sleep: float) -> int:
    """운행 중 노선 전체 목록을 모아 저장하고, 수집 실패 노선과 대조한다."""
    found: dict[str, dict] = {}
    for kw in SWEEP_KEYWORDS:
        try:
            items = fetch_list(key, kw)
        except StopNow as e:
            print(f"[중단] {e}")
            break
        except Exception as e:
            print(f"  키워드 '{kw}' 실패: {e}")
            continue
        for it in items:
            rid = str(it.get("routeId", "")).strip()
            if rid:
                found[rid] = it
        print(f"  키워드 '{kw}': {len(items)}건 (누적 운행 노선 {len(found)}개)")
        time.sleep(sleep)

    list_path = out_dir / "gg_route_list.csv"
    with list_path.open("w", encoding="utf-8-sig", newline="") as f:
        w = csv.writer(f)
        w.writerow(["route_id", "number", "type_cd", "type_name", "region_name", "district_cd", "admin_name"])
        for rid, it in sorted(found.items()):
            w.writerow([rid, it.get("routeName", ""), it.get("routeTypeCd", ""), it.get("routeTypeName", ""),
                        it.get("regionName", ""), it.get("districtCd", ""), it.get("adminName", "")])
    print(f"\n운행 노선 목록 {len(found)}개 → {list_path}")

    id_set = set(ids)
    active_missing = [r for r in found if r in id_set and r not in done]   # 운행 중인데 아직 못 받음 → 재시도 대상
    active_not_in_csv = [r for r in found if r not in id_set]              # 운행 중인데 경유정류소 CSV 에 없음
    inactive = [r for r in ids if r not in done and r not in found]        # CSV 엔 있는데 운행 목록에 없음 → 폐지/미운행
    print(f"  · 운행 중 + 아직 미수집 (재시도하면 됨)        : {len(active_missing)}개")
    print(f"  · 운행 중 + 경유정류소 CSV 에 없음 (API 로 보완): {len(active_not_in_csv)}개")
    print(f"  · CSV 에만 있고 운행 목록에 없음 (폐지로 간주)  : {len(inactive)}개")
    (out_dir / "gg_retry_ids.txt").write_text("\n".join(active_missing) + ("\n" if active_missing else ""), encoding="utf-8")
    (out_dir / "gg_active_not_in_csv.txt").write_text("\n".join(active_not_in_csv) + ("\n" if active_not_in_csv else ""), encoding="utf-8")
    (out_dir / "gg_inactive_ids.txt").write_text("\n".join(inactive) + ("\n" if inactive else ""), encoding="utf-8")
    if active_missing:
        print(f"→ 다음: python collect_gg_routes.py --key 키 --ids data/gg_retry_ids.txt --retry-failed")
    return 0


def print_status(ids: list[str], done: set[str], failed: dict[str, str]) -> None:
    remaining = [i for i in ids if i not in done]
    print(f"전체 {len(ids)}개 노선 / 수집 완료 {len(done)}개 / 남음 {len(remaining)}개 / 실패 기록 {len(failed)}개")
    if remaining:
        keys_needed = -(-len(remaining) // 1000)
        print(f"→ 남은 양은 1,000건짜리 키 {keys_needed}개면 끝납니다.")


def main() -> int:
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("--key", help="공공데이터포털 일반 인증키(Decoding)")
    ap.add_argument("--limit", type=int, default=1000, help="이 키로 호출할 최대 건수 (기본 1000)")
    ap.add_argument("--sleep", type=float, default=0.15, help="호출 간격(초)")
    ap.add_argument("--retry-failed", action="store_true", help="이전 실패분 재시도")
    ap.add_argument("--ids", default=str(HERE / "data" / "gg_route_ids.txt"))
    ap.add_argument("--out", default=str(HERE / "data" / "gg_routes.csv"))
    ap.add_argument("--status", action="store_true", help="진행 상황만 보고 종료")
    ap.add_argument("--sweep", action="store_true", help="운행 노선 목록을 받아 미수집 노선이 폐지인지 대조 (약 20건 호출)")
    ap.add_argument("--active", action="store_true", help="입력을 gg_route_list.csv(운행 노선 전체)로 바꿔 노선 정보 수집")
    ap.add_argument("--stations", action="store_true", help="정류장 순서가 없는 운행 노선의 정류장 순서 수집")
    args = ap.parse_args()

    ids_path, out_path = Path(args.ids), Path(args.out)
    failed_path = out_path.with_name(out_path.stem + "_failed.txt")
    data_dir = out_path.parent
    list_path = data_dir / "gg_route_list.csv"

    if args.active or (args.stations and args.ids == ap.get_default("ids")):
        # 운행 노선 목록(sweep 결과)을 입력으로 쓴다
        if not list_path.exists():
            print(f"먼저 --sweep 으로 운행 노선 목록을 받아 주세요: {list_path}")
            return 2
        with list_path.open(encoding="utf-8-sig", newline="") as f:
            ids = [r["route_id"] for r in csv.DictReader(f)]
    else:
        if not ids_path.exists():
            print(f"노선 ID 파일이 없습니다: {ids_path}")
            return 2
        ids = load_ids(ids_path)

    if args.stations:
        if not args.key:
            print("--key 로 인증키를 넣어 주세요.")
            return 2
        ids_given = args.ids != ap.get_default("ids")
        if ids_given:
            # --ids 로 목록을 직접 준 경우: 그 노선들을 그대로 받는다 (예: gg_recheck_ids.txt — CSV 순서를 API 로 교체할 노선)
            need = load_ids(ids_path)
            print(f"지정한 목록 {len(need)}개 노선의 정류장 순서를 받습니다 ({ids_path.name})")
        else:
            # 기본: 운행 노선 중 경유정류소 CSV 에 순서가 없는 노선만
            have = set()
            csv_path = data_dir / "gg_route_stops.csv"
            if csv_path.exists():
                with csv_path.open(encoding="utf-8-sig", newline="") as f:
                    have = {r["route_id"] for r in csv.DictReader(f)}
            need = [i for i in ids if i not in have]
            print(f"운행 노선 {len(ids)}개 중 경유정류소 CSV 에 순서가 있는 노선 {len(ids) - len(need)}개 제외")
        return collect_stations(args.key, need, data_dir, args.limit, args.sleep, args.retry_failed)
    done = load_done(out_path)
    failed = load_failed(failed_path)
    print_status(ids, done, failed)
    if args.status:
        return 0
    if not args.key:
        print("--key 로 인증키를 넣어 주세요. (진행 상황만 보려면 --status)")
        return 2
    if args.sweep:
        return sweep(args.key, ids, done, out_path.parent, args.sleep)

    targets = [i for i in ids if i not in done and (args.retry_failed or i not in failed)]
    if not targets:
        print("받을 노선이 없습니다. 실패분을 다시 시도하려면 --retry-failed")
        return 0
    targets = targets[: args.limit]
    print(f"이번 실행: 최대 {len(targets)}건 호출 (간격 {args.sleep}s, 예상 {len(targets) * args.sleep / 60:.1f}분)")

    new_file = not out_path.exists()
    out_path.parent.mkdir(parents=True, exist_ok=True)
    ok = none = err = 0
    with out_path.open("a", encoding="utf-8-sig", newline="") as f:
        w = csv.DictWriter(f, fieldnames=COLUMNS)
        if new_file:
            w.writeheader()
        try:
            for n, rid in enumerate(targets, 1):
                try:
                    item = fetch(args.key, rid)
                except StopNow as e:
                    print(f"\n[중단] {e}\n→ 다른 키로 다시 실행하면 여기서부터 이어집니다.")
                    break
                except (urllib.error.URLError, TimeoutError, json.JSONDecodeError, RuntimeError, OSError) as e:
                    err += 1
                    failed[rid] = f"{type(e).__name__}: {e}"[:200]
                    print(f"  [{n:4d}] {rid} 실패: {failed[rid][:80]}")
                else:
                    if item is None:
                        none += 1
                        failed[rid] = "결과 없음(resultCode=4, 폐지 노선일 수 있음)"
                    else:
                        row = to_row(rid, item)
                        w.writerow(row)
                        f.flush()           # 중간에 끊겨도 받은 것은 남도록
                        done.add(rid)
                        failed.pop(rid, None)
                        ok += 1
                        if n % 50 == 0 or n == len(targets):
                            print(f"  [{n:4d}/{len(targets)}] {rid} {row['number']} ({row['origin']} → {row['destination']})")
                time.sleep(args.sleep)
        except KeyboardInterrupt:
            print("\n사용자 중단 — 받은 것은 저장돼 있습니다.")
    save_failed(failed_path, failed)

    print(f"\n이번 실행 결과: 성공 {ok} / 결과없음 {none} / 오류 {err}")
    print_status(ids, done, failed)
    return 0


if __name__ == "__main__":
    sys.exit(main())
