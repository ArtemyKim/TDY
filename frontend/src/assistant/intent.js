// 챗봇 입력 해석 (1단계, 규칙 기반) — 키워드가 들어 있으면 기능 안내·대분류 후보로. 띄어쓰기는 무시, 외부 호출 없음
// 후보가 여럿이면 화면에서 버튼으로 모두 보여 주고 사용자가 고른다 (예: "루틴 브리핑" → 루틴·출발 알림 / 루틴 브리핑)
const RULES = [
  { words: ['루틴', '출발알림'], label: '루틴·출발 알림 (기능 안내)', screen: 'feature', id: 'routine' },
  { words: ['좌석', '잔여', '예측'], label: '광역버스 잔여좌석 예측 (기능 안내)', screen: 'feature', id: 'seat-prediction' },
  { words: ['돌발상황알림', '이례상황알림'], label: '이례상황 알림 (기능 안내)', screen: 'feature', id: 'incident' },
  { words: ['집회', '시위', '사고', '통제', '행진', '공사', '이례', '돌발'], label: '오늘 이례상황 보기', screen: 'incidents', id: 'incidents' },
  { words: ['스케줄', '일정', '캘린더'], label: '스케줄러 (기능 안내)', screen: 'feature', id: 'scheduler' },
  { words: ['메신저', '메시지'], label: '정류장 메신저 (기능 안내)', screen: 'feature', id: 'messenger' },
  { words: ['경로', '길찾기'], label: '경로 찾기', screen: 'routeStart', id: 'route' },
  { words: ['버스', '정류장', '도착'], label: '버스·정류장 조회', screen: 'busSearch', id: 'bus' },
  { words: ['브리핑', '출근', '퇴근'], label: '루틴 브리핑', screen: 'briefing', id: 'briefing' },
]

/** 입력 문장에 걸리는 후보 목록 (없으면 빈 배열) */
export function matchIntent(text) {
  const t = text.replace(/\s/g, '')
  return RULES.filter((r) => r.words.some((w) => t.includes(w)))
}

/** 인사 — 문장 전체가 인사말일 때만 (다른 말이 붙으면 인사로 보지 않음). 끝의 !?.~ ㅎㅎ ㅋㅋ 는 무시 */
const HELLO = /^(안녕(하세요)?|하이|헬로|반가워(요)?|반갑습니다|ㅎㅇ)$/
const THANKS = /^(고마워(요)?|고맙습니다|감사(해|해요|합니다)?|땡큐|ㄱㅅ)$/

/** 'hello' | 'thanks' | null */
export function greetingOf(text) {
  const t = text.replace(/\s/g, '').replace(/[?!.,~ㅎㅋ^]+$/, '')
  return HELLO.test(t) ? 'hello' : THANKS.test(t) ? 'thanks' : null
}

/** 장소로 보지 않을 말 (이 말이 들어간 단어는 뺀다) */
const NOT_PLACE = ['오늘', '지금', '내일', '집회', '시위', '사고', '통제', '행진', '공사', '이례', '돌발', '상황', '있', '났', '줘', '알려', '어디', '어때', '교통', '기능', '알림']
/** 단어 끝 조사 (한 번만 뗀다) */
const PARTICLE = /(에서|으로|에는|에|은|는|이|가|을|를|로|도|쪽)$/

/** 이례상황을 거를 장소 단어 — "오늘 광화문에 집회 있어?" → ["광화문"]. 조사를 떼고 2글자 이상만 */
export function placeWords(text) {
  return text
    .replace(/[?!.,~]/g, ' ')
    .split(/\s+/)
    .map((w) => w.replace(PARTICLE, ''))
    .filter((w) => w.length >= 2 && !NOT_PLACE.some((n) => w.includes(n)))
}
