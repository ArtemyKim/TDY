"""
화장실 원본 CSV 2개를 합쳐, 버스 정류장 300m 안에 있는 화장실만 백엔드용 CSV 로 만든다.

  입력 (data/, 원본 그대로 · CP949):
    seoul_toilets.csv   서울시 공중화장실 위치정보 (서울 열린데이터광장 OA-22586) — 공공개방·민간개방
    gg_toilets.csv      전국공중화장실표준데이터 (공공데이터포털 15012892) 중 경기도분 — 공중·개방·간이·이동
  정류장: backend/src/main/resources/db/data/stops.csv (build_master.py 결과)
  출력 (backend/src/main/resources/db/data/):
    toilets.csv   name,kind,region,address,open_hours,lat,lng

  규칙 (2026-11-13 결정)
    - 이동화장실(행사용 임시 설치)은 뺀다. 간이화장실은 넣는다
    - 좌표가 없는 행은 뺀다 (경기 434행, 주소 → 좌표 변환은 하지 않음)
    - 가장 가까운 정류장까지 300m 이하인 화장실만 남긴다
    - 이름·좌표가 완전히 같은 중복 행은 하나만 남긴다 (경기는 데이터기준일자가 가장 최근인 행, 같으면 개방시간이 있는 행)

  실행:  python build_toilets.py
"""
import csv
import math
from pathlib import Path

HERE = Path(__file__).resolve().parent
DATA = HERE / "data"
OUT = HERE.parent.parent / "backend" / "src" / "main" / "resources" / "db" / "data"
RADIUS_M = 300
CELL = 0.005  # 격자 한 칸(도). 위도 약 550m 라 300m 반경은 주변 3x3 칸만 보면 된다


def rd(path: Path, enc: str) -> list:
    with path.open(encoding=enc, newline="") as f:
        return list(csv.DictReader(f))


def clean(v: str) -> str:
    """원본의 'a|b|' 다중값 표기를 'a, b' 로, 빈칸·의미 없는 값(':~:')은 '' 로."""
    parts = [p.strip() for p in (v or "").split("|") if p.strip()]
    s = ", ".join(parts)
    return "" if s in (":~:", "~") else s


def num(v: str):
    try:
        return float(v)
    except (TypeError, ValueError):
        return None


def seoul_rows() -> list:
    out = []
    for r in rd(DATA / "seoul_toilets.csv", "cp949"):
        hours = clean(r["개방시간"])
        closed = clean(r["소재지 용도"])  # 원본 열 이름이 어긋나 있음: '소재지 용도' 열에 휴무일이 들어 있다
        if closed:
            hours = f"{hours} (휴무: {closed})" if hours else f"휴무: {closed}"
        out.append({
            "name": r["건물명"].strip(),
            "kind": clean(r["유형"]),          # 공공개방 | 민간개방 | ''
            "region": "SEOUL",
            "address": (r["도로명주소"] or r["지번주소"]).strip(),
            "open_hours": hours,
            "lat": num(r["y 좌표"]),
            "lng": num(r["x 좌표"]),
        })
    return out


def gg_rows() -> list:
    out = []
    # 같은 화장실이 기준일만 다르게 여러 번 들어 있다 → 최신 기준일(같으면 개방시간이 있는 행)이 먼저 오게 해서 중복 제거 때 그 행이 남게 한다
    raw = sorted(rd(DATA / "gg_toilets.csv", "cp949"),
                 key=lambda r: (r["데이터기준일자"], clean(r["개방시간"]) != ""), reverse=True)
    for r in raw:
        if r["구분"] == "이동화장실":
            continue
        out.append({
            "name": r["화장실명"].strip(),
            "kind": r["구분"].strip(),        # 공중화장실 | 개방화장실 | 간이화장실
            "region": "GG",
            "address": (r["소재지도로명주소"] or r["소재지지번주소"]).strip(),
            "open_hours": clean(r["개방시간"]),
            "lat": num(r["위도"]),
            "lng": num(r["경도"]),
        })
    return out


def dist_m(lat1, lng1, lat2, lng2) -> float:
    """하버사인 거리(m)."""
    p1, p2 = math.radians(lat1), math.radians(lat2)
    dp, dl = p2 - p1, math.radians(lng2 - lng1)
    a = math.sin(dp / 2) ** 2 + math.cos(p1) * math.cos(p2) * math.sin(dl / 2) ** 2
    return 2 * 6371000 * math.asin(math.sqrt(a))


def main() -> None:
    grid = {}
    for s in rd(OUT / "stops.csv", "utf-8-sig"):
        la, lo = float(s["lat"]), float(s["lng"])
        grid.setdefault((int(la / CELL), int(lo / CELL)), []).append((la, lo))

    rows = seoul_rows() + gg_rows()
    no_coord = [r for r in rows if r["lat"] is None or r["lng"] is None]
    seen, kept, far = set(), [], 0
    for r in rows:
        if r["lat"] is None or r["lng"] is None:
            continue
        key = (r["name"], round(r["lat"], 6), round(r["lng"], 6))
        if key in seen:
            continue
        seen.add(key)
        gi, gj = int(r["lat"] / CELL), int(r["lng"] / CELL)
        near = any(dist_m(r["lat"], r["lng"], la, lo) <= RADIUS_M
                   for di in (-1, 0, 1) for dj in (-1, 0, 1)
                   for la, lo in grid.get((gi + di, gj + dj), []))
        if near:
            kept.append(r)
        else:
            far += 1

    cols = ["name", "kind", "region", "address", "open_hours", "lat", "lng"]
    with (OUT / "toilets.csv").open("w", encoding="utf-8", newline="") as f:
        w = csv.DictWriter(f, fieldnames=cols, lineterminator="\n")
        w.writeheader()
        for r in sorted(kept, key=lambda x: (x["region"], x["address"], x["name"])):
            w.writerow({**r, "lat": f"{r['lat']:.7f}", "lng": f"{r['lng']:.7f}"})

    print(f"원본 {len(rows)}행 (이동화장실 제외) → 좌표 없음 {len(no_coord)} · 중복 {len(rows) - len(no_coord) - len(seen)}"
          f" · 정류장 {RADIUS_M}m 밖 {far} → toilets.csv {len(kept)}행")


if __name__ == "__main__":
    main()
