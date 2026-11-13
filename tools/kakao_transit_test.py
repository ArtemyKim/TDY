"""카카오 대중교통 경로 API 테스트 (프로젝트와 무관한 단독 스크립트)

  실행:  python kakao_transit_test.py
  준비:  아래 KEY 에 카카오 REST API 키를 넣는다. 추가 설치 없음(표준 라이브러리만 사용).

  데모 루틴 구간(고촌 → 충정로역)으로 호출해 경로 요약과 구간별 형상 점 개수를 출력하고,
  원본 응답을 같은 폴더의 kakao_result.json 에 저장한다.
"""
import json
import urllib.error
import urllib.parse
import urllib.request

KEY = "여기에_REST_API_키"

# 좌표는 (경도, 위도). backend/src/main/resources/db/data/stops.csv 의 값
START = (126.7708, 37.60045)        # 고촌 (232000356)
END = (126.9633122, 37.56085809)    # 충정로역 (112000430)

q = urllib.parse.urlencode({"start_x": START[0], "start_y": START[1], "end_x": END[0], "end_y": END[1]})
req = urllib.request.Request(f"https://dapi.kakao.com/v2/routing/publictraffic?{q}",
                             headers={"Authorization": f"KakaoAK {KEY}"})
try:
    with urllib.request.urlopen(req, timeout=15) as r:
        data = json.load(r)
except urllib.error.HTTPError as e:
    print("HTTP 오류", e.code, e.read().decode("utf-8", "replace"))
    raise SystemExit(1)

with open("kakao_result.json", "w", encoding="utf-8") as f:
    json.dump(data, f, ensure_ascii=False, indent=2)

print("status:", data.get("status"))
for i, route in enumerate(data.get("routes", []), 1):
    p = route["properties"]
    print(f"\n[{i}] {p['type']} 총 {p['totalTime'] // 60}분 {p['totalDistance']}m 환승 {p['transfers']}회 요금 {p.get('fare', {}).get('value')}")
    for s in route["steps"]:
        sp = s["properties"]
        veh = ", ".join(v["name"] for v in sp.get("vehicles", []))
        pts = len(s.get("path", {}).get("points", []))
        print(f"   - {sp['type']:8} {sp['time'] // 60:3}분 {veh:20} 정류장 {len(sp.get('stops', []))}개 형상점 {pts}개  {sp.get('guidance', '')}")
print("\n원본 응답 → kakao_result.json")
