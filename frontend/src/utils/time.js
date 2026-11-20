// 시간 유틸 — HH:mm 파싱/포맷, 알람 시각 계산, 도착 초 → 분 (FR-07)

/** "08:40" → 분 단위 숫자 (520). 잘못된 값은 null */
export function hhmmToMin(hhmm) {
  if (!hhmm || typeof hhmm !== 'string') return null
  const [h, m] = hhmm.split(':').map(Number)
  if (Number.isNaN(h) || Number.isNaN(m)) return null
  return h * 60 + m
}

/** 520 → "08:40" (하루를 넘거나 음수면 24시간 기준으로 돌린다) */
export function minToHHMM(min) {
  if (min == null || Number.isNaN(min)) return '--:--'
  let m = Math.round(min) % (24 * 60)
  if (m < 0) m += 24 * 60
  const h = Math.floor(m / 60)
  const mm = m % 60
  return `${String(h).padStart(2, '0')}:${String(mm).padStart(2, '0')}`
}

/** "08:40" → "8:40" (알림 화면 큰 숫자용, 앞 0 제거) */
export function shortTime(hhmm) {
  if (!hhmm) return ''
  return hhmm.replace(/^0/, '')
}

/** 시안의 "오전 09:00" 표기 */
export function koreanTime(hhmm) {
  const min = hhmmToMin(hhmm)
  if (min == null) return ''
  const h = Math.floor(min / 60)
  const ampm = h < 12 ? '오전' : '오후'
  return `${ampm} ${minToHHMM(min)}`
}

/**
 * 알람 시각 계산 (FR-07): 희망 탑승 시각 이전 마지막 버스 도착 시각 − 도보 − 알림 분
 * 백엔드와 같은 규칙. 버스 도착 시각은 첫차 + headway 배차로 추정한다 (1차 시간표).
 * @returns {{ lastBus: string, alarm: string } | null}
 */
export function estimateAlarm({ boardTime, walkMin = 0, notifyMin = 0, headwayMin, firstBus = '05:00' }) {
  const board = hhmmToMin(boardTime)
  if (board == null) return null
  let lastBus = board
  const first = hhmmToMin(firstBus) ?? 5 * 60
  const headway = Number(headwayMin)
  if (headway > 0 && board >= first) {
    // 첫차부터 headway 간격으로 출발 → board 이하의 가장 큰 값
    const n = Math.floor((board - first) / headway)
    lastBus = first + n * headway
  }
  const alarm = lastBus - Number(walkMin || 0) - Number(notifyMin || 0)
  return { lastBus: minToHHMM(lastBus), alarm: minToHHMM(alarm) }
}

/** 초 → "3분" / "곧" 표기용 분 */
export function secToMin(sec) {
  if (sec == null) return null
  return Math.max(0, Math.round(sec / 60))
}

/**
 * 실제 시각(Date) → 서울 시각이 getHours()·getDate()·getDay() 로 읽히는 Date.
 * 서버가 전부 Asia/Seoul 기준이라(API.md 상단 규칙) 화면도 기기 시간대와 무관하게 서울 시각으로 보여 준다
 * — 시간대가 GMT 인 기기에서 10:00 이 01:00 으로 보이던 문제. 한국은 서머타임이 없어 +9시간 고정.
 * 돌려준 Date 는 표시·비교용이다 (getTime() 은 실제 시각이 아님).
 */
export function seoulDate(d = new Date()) {
  const u = new Date(d.getTime() + 9 * 3600000)
  return new Date(u.getUTCFullYear(), u.getUTCMonth(), u.getUTCDate(), u.getUTCHours(), u.getUTCMinutes(), u.getUTCSeconds())
}

/** ISO 문자열 → "08:55" (서울 시각) */
export function isoToHHMM(iso) {
  if (!iso) return ''
  const t = new Date(iso)
  if (Number.isNaN(t.getTime())) return ''
  const d = seoulDate(t)
  return `${String(d.getHours()).padStart(2, '0')}:${String(d.getMinutes()).padStart(2, '0')}`
}

/** 현재 시각 Date → "10월 16일 금요일" (서울 시각) */
export function koreanDate(now = new Date()) {
  const d = seoulDate(now)
  const days = ['일요일', '월요일', '화요일', '수요일', '목요일', '금요일', '토요일']
  return `${d.getMonth() + 1}월 ${d.getDate()}일 ${days[d.getDay()]}`
}

/** Date → "8:40" (앞 0 없이, 알림 화면 큰 숫자. 서울 시각) */
export function clockText(now = new Date()) {
  const d = seoulDate(now)
  return `${d.getHours()}:${String(d.getMinutes()).padStart(2, '0')}`
}

/** updatedAt 과 지금의 차이 → "30초 전" / "2분 전" */
export function agoText(iso) {
  if (!iso) return ''
  const diff = Math.max(0, Math.round((Date.now() - new Date(iso).getTime()) / 1000))
  if (diff < 60) return `${diff}초 전`
  if (diff < 3600) return `${Math.floor(diff / 60)}분 전`
  return `${Math.floor(diff / 3600)}시간 전`
}

/**
 * 경과 시간 — 기준 시각을 밖에서 받는 agoText (메신저 말풍선이 1분마다 같이 갱신되도록).
 * 1분 미만은 "방금", 그 뒤로 "3분 전" / "2시간 전"
 */
export function agoFrom(nowMs, iso) {
  if (!iso) return ''
  const t = new Date(iso).getTime()
  if (Number.isNaN(t)) return ''
  const sec = Math.max(0, Math.round((nowMs - t) / 1000))
  if (sec < 60) return '방금'
  if (sec < 3600) return `${Math.floor(sec / 60)}분 전`
  return `${Math.floor(sec / 3600)}시간 전`
}

/** 소요 시간(분) → "45분" / "2시간 19분" — 60분이 넘으면 시간과 분으로 끊어 읽기 쉽게 */
export function minText(min) {
  const m = Math.max(0, Math.round(Number(min) || 0))
  if (m < 60) return `${m}분`
  const h = Math.floor(m / 60)
  const rest = m % 60
  return rest ? `${h}시간 ${rest}분` : `${h}시간`
}

/** 오늘 날짜 → "2026-10-20" (서울 기준). d 를 넘기면 그 Date 의 달력 날짜 그대로 (달력 칸처럼 날짜만 있는 값) */
export function todayISO(d = seoulDate()) {
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`
}
