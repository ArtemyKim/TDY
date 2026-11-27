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

/** ISO 문자열 → "08:55" */
export function isoToHHMM(iso) {
  if (!iso) return ''
  const d = new Date(iso)
  if (Number.isNaN(d.getTime())) return ''
  return `${String(d.getHours()).padStart(2, '0')}:${String(d.getMinutes()).padStart(2, '0')}`
}

/** 현재 시각 Date → "10월 16일 금요일" */
export function koreanDate(d = new Date()) {
  const days = ['일요일', '월요일', '화요일', '수요일', '목요일', '금요일', '토요일']
  return `${d.getMonth() + 1}월 ${d.getDate()}일 ${days[d.getDay()]}`
}

/** Date → "8:40" (앞 0 없이, 알림 화면 큰 숫자) */
export function clockText(d = new Date()) {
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

/** 오늘 날짜 → "2026-10-20" (로컬 기준) */
export function todayISO(d = new Date()) {
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`
}
