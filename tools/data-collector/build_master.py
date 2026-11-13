"""
수집 결과(data/)를 합쳐 백엔드가 적재하는 마스터 CSV 3개를 만든다.

  입력 (data/):
    stops.csv                 정류장 (서울·경기 정류소 현황)
    seoul_routes.csv          서울 노선 ID·번호
    seoul_route_stops.csv     서울 노선별 정류장 순서 (정류장 이름·좌표 포함)
    gg_route_list.csv         경기 운행 노선 목록 (--sweep)
    gg_routes.csv             경기 노선 상세 (--active)
    gg_route_stops_api.csv    경기 정류장 순서 — API (--stations), 우선 사용
    gg_route_stops.csv        경기 정류장 순서 — 경기데이터드림 CSV, API 에 없는 노선만 사용
  출력 (backend/src/main/resources/db/data/):
    stops.csv        stop_id,name,stop_number,region,lat,lng
    routes.csv       route_id,number,region,type,origin,destination,is_express,headway_min,first_bus,last_bus
    route_stops.csv  route_id,seq,stop_id,direction,dist_m

  실행:  python build_master.py
"""
import collections
import csv
import re
from pathlib import Path

HERE = Path(__file__).resolve().parent
DATA = HERE / "data"
OUT = HERE.parent.parent / "backend" / "src" / "main" / "resources" / "db" / "data"

GG_TYPE = {"11": "광역직행", "12": "광역좌석", "13": "일반", "14": "광역급행", "15": "따복", "16": "경기순환",
           "21": "농어촌", "22": "농어촌", "23": "농어촌", "30": "마을", "41": "시외", "42": "시외", "43": "시외",
           "51": "공항", "52": "공항", "53": "공항"}


def rd(name: str) -> list[dict]:
    p = DATA / name
    if not p.exists():
        print(f"  (없음) {name}")
        return []
    with p.open(encoding="utf-8-sig", newline="") as f:
        return list(csv.DictReader(f))


def gg_type(cd: str, name: str) -> str:
    if cd in GG_TYPE:
        return GG_TYPE[cd]
    for key, t in (("직행", "광역직행"), ("급행", "광역급행"), ("공항", "공항"), ("시외", "시외"), ("마을", "마을")):
        if key in name:
            return t
    return "일반"


def seoul_type(num: str) -> str:
    """서울은 유형 데이터가 없어 번호 규칙으로 추정: N=심야, 9xxx=광역, 3자리=간선, 4자리=지선, 1~2자리=순환, 한글=마을"""
    n = num.strip()
    if n.startswith("N"):
        return "심야"
    if n.startswith("A") or "공항" in n:
        return "공항"
    if re.fullmatch(r"\d+", n):
        if len(n) == 4 and n.startswith("9"):
            return "광역"
        if len(n) == 3:
            return "간선"
        if len(n) == 4:
            return "지선"
        return "순환"
    if re.search(r"[가-힣]", n):
        return "마을"
    return "간선"


def hhmm(s: str) -> str:
    s = (s or "").strip()
    if re.fullmatch(r"\d{2}:\d{2}", s):
        return s
    if re.fullmatch(r"\d{4}", s):
        return s[:2] + ":" + s[2:]
    return ""


def region_of(stop_id: str) -> str:
    return "SEOUL" if stop_id.startswith("1") else "GG"


def main() -> None:
    OUT.mkdir(parents=True, exist_ok=True)

    # ---------- 정류장 ----------
    stops: dict[str, dict] = {}
    for r in rd("stops.csv"):
        stops[r["stop_id"]] = {"stop_id": r["stop_id"], "name": r["name"], "stop_number": r.get("stop_number", "") or "",
                               "region": r.get("region") or region_of(r["stop_id"]), "lat": r["lat"], "lng": r["lng"]}
    api = rd("gg_route_stops_api.csv")
    srs = rd("seoul_route_stops.csv")
    added = 0
    for r in api + srs:  # 순서 파일에만 있는 정류장(좌표 있음)을 보충
        sid = r["stop_id"]
        if sid not in stops and r.get("lat") and r.get("lng"):
            stops[sid] = {"stop_id": sid, "name": r["stop_name"], "stop_number": r.get("stop_number", "") or "",
                          "region": region_of(sid), "lat": r["lat"], "lng": r["lng"]}
            added += 1
    print(f"정류장 {len(stops)}개 (순서 파일에서 보충 {added})")

    # ---------- 노선 ----------
    routes: dict[str, dict] = {}
    info = {r["route_id"]: r for r in rd("gg_routes.csv")}
    for a in rd("gg_route_list.csv"):
        rid = a["route_id"]
        i = info.get(rid, {})
        t = gg_type(a.get("type_cd") or i.get("type_cd", ""), a.get("type_name") or i.get("type_name", ""))
        hw = i.get("peek_alloc") or i.get("npeek_alloc") or ""
        routes[rid] = {"route_id": rid, "number": i.get("number") or a["number"], "region": "GG", "type": t,
                       "origin": i.get("origin", ""), "destination": i.get("destination", ""),
                       "is_express": "true" if ("광역" in t or t == "공항") else "false",
                       "headway_min": hw if hw.isdigit() and int(hw) > 0 else "",
                       "first_bus": hhmm(i.get("up_first", "")), "last_bus": hhmm(i.get("up_last", ""))}
    first, last = {}, {}
    for r in srs:
        rid, s = r["route_id"], int(r["seq"])
        if rid not in first or s < first[rid][0]:
            first[rid] = (s, r["stop_name"])
        if rid not in last or s > last[rid][0]:
            last[rid] = (s, r["stop_name"])
    for r in rd("seoul_routes.csv"):
        rid = r["route_id"]
        t = seoul_type(r["number"])
        routes[rid] = {"route_id": rid, "number": r["number"], "region": "SEOUL", "type": t,
                       "origin": first.get(rid, (0, ""))[1], "destination": last.get(rid, (0, ""))[1],
                       "is_express": "true" if t == "광역" else "false", "headway_min": "", "first_bus": "", "last_bus": ""}
    print(f"노선 {len(routes)}개", collections.Counter(r["type"] for r in routes.values()).most_common())

    # ---------- 정류장 순서 ----------
    rs: list[dict] = []
    api_routes = {r["route_id"] for r in api}
    skipped = 0
    for r in api:  # 경기: API 결과 우선
        if r["route_id"] in routes and r["stop_id"] in stops:
            rs.append({"route_id": r["route_id"], "seq": int(r["seq"]), "stop_id": r["stop_id"],
                       "direction": "회차" if r.get("turn_yn") == "Y" else "", "dist_m": ""})
        else:
            skipped += 1
    for r in rd("gg_route_stops.csv"):  # 경기: API 에 없는 노선만 CSV
        if r["route_id"] in routes and r["route_id"] not in api_routes:
            if r["stop_id"] in stops:
                rs.append({"route_id": r["route_id"], "seq": int(r["seq"]), "stop_id": r["stop_id"],
                           "direction": {"UP": "상행", "DOWN": "하행"}.get(r.get("direction", ""), ""), "dist_m": r.get("dist_m", "") or ""})
            else:
                skipped += 1
    for r in srs:  # 서울
        if r["route_id"] in routes and r["stop_id"] in stops:
            rs.append({"route_id": r["route_id"], "seq": int(r["seq"]), "stop_id": r["stop_id"], "direction": "", "dist_m": ""})
        else:
            skipped += 1
    # (노선, 순번) 유일 + 순번을 1부터 다시 매겨 구멍을 없앤다
    rs.sort(key=lambda x: (x["route_id"], x["seq"]))
    out, seen, cur, n = [], set(), None, 0
    for x in rs:
        if (x["route_id"], x["seq"]) in seen:
            continue
        seen.add((x["route_id"], x["seq"]))
        if x["route_id"] != cur:
            cur, n = x["route_id"], 0
        n += 1
        x["seq"] = n
        out.append(x)
    by_route: dict[str, list] = collections.defaultdict(list)
    for x in out:
        by_route[x["route_id"]].append(x)
    for rid, r in routes.items():  # 기점·종점 비면 정류장 이름으로
        if by_route.get(rid):
            r["origin"] = r["origin"] or stops[by_route[rid][0]["stop_id"]]["name"]
            r["destination"] = r["destination"] or stops[by_route[rid][-1]["stop_id"]]["name"]
    no_stops = [rid for rid in routes if rid not in by_route]
    print(f"정류장 순서 {len(out)}행 (건너뜀 {skipped}), 순서 없는 노선 {len(no_stops)}개")

    def write(name: str, cols: list[str], rows) -> None:
        with (OUT / name).open("w", encoding="utf-8", newline="") as f:
            w = csv.DictWriter(f, fieldnames=cols)
            w.writeheader()
            w.writerows(rows)
        print(f"  → {OUT / name}")

    write("stops.csv", ["stop_id", "name", "stop_number", "region", "lat", "lng"], sorted(stops.values(), key=lambda s: s["stop_id"]))
    write("routes.csv", ["route_id", "number", "region", "type", "origin", "destination", "is_express", "headway_min", "first_bus", "last_bus"],
          sorted(routes.values(), key=lambda r: r["route_id"]))
    write("route_stops.csv", ["route_id", "seq", "stop_id", "direction", "dist_m"], out)

    # ---------- (선택) 서울 도로 형상 ----------
    paths = rd("seoul_route_paths.csv")
    if paths:
        rows = [{"route_id": p["route_id"], "seq": int(p["seq"]), "lat": p["lat"], "lng": p["lng"]}
                for p in paths if p["route_id"] in routes and p["lat"] and p["lng"]]
        rows.sort(key=lambda x: (x["route_id"], x["seq"]))
        print(f"도로 형상 {len(rows)}점 ({len(set(r['route_id'] for r in rows))}개 노선)")
        write("route_paths.csv", ["route_id", "seq", "lat", "lng"], rows)


if __name__ == "__main__":
    main()
