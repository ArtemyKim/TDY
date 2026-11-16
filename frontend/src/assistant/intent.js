// 챗봇 입력 해석 (1단계, 규칙 기반) — 키워드가 들어 있으면 기능 안내·대분류 후보로. 띄어쓰기는 무시, 외부 호출 없음
// 후보가 여럿이면 화면에서 버튼으로 모두 보여 주고 사용자가 고른다 (예: "루틴 브리핑" → 루틴·출발 알림 / 루틴 브리핑)
const RULES = [
  { words: ['루틴', '출발알림'], label: '루틴·출발 알림 (기능 안내)', screen: 'feature', id: 'routine' },
  { words: ['좌석', '잔여', '예측'], label: '광역버스 잔여좌석 예측 (기능 안내)', screen: 'feature', id: 'seat-prediction' },
  { words: ['돌발', '집회', '사고', '이례'], label: '돌발상황 알림 (기능 안내)', screen: 'feature', id: 'incident' },
  { words: ['스케줄', '일정', '캘린더'], label: '스케줄러 (기능 안내)', screen: 'feature', id: 'scheduler' },
  { words: ['메신저', '메시지'], label: '정류장 메신저 (기능 안내)', screen: 'feature', id: 'messenger' },
  { words: ['경로', '길찾기'], label: '경로 찾기', screen: 'category', id: 'route' },
  { words: ['버스', '정류장', '도착'], label: '버스·정류장 조회', screen: 'busSearch', id: 'bus' },
  { words: ['브리핑', '출근', '퇴근'], label: '루틴 브리핑', screen: 'category', id: 'briefing' },
]

/** 입력 문장에 걸리는 후보 목록 (없으면 빈 배열) */
export function matchIntent(text) {
  const t = text.replace(/\s/g, '')
  return RULES.filter((r) => r.words.some((w) => t.includes(w)))
}
