// Google 캘린더 연결 — 로그인(페이지 이동 방식)·토큰·Calendar API. 공통 동작(밀린 작업·저장/삭제 반영)은 calendarLink.js.
// 브라우저에서 구글에 직접 로그인하고 Calendar API 를 직접 부른다. OAuth 클라이언트 ID 는 서버 공개 설정(/config/public 의 googleClientId)에서 받는다.
import { useUiStore } from '@/stores/ui'
import { createCalendarLink, isHttp, REDIRECT_URI, authError } from '@/composables/calendarLink'

/** 일정 보기 + 만들기·수정·삭제 (예전에는 읽기 전용 calendar.events.readonly) */
const SCOPE = 'https://www.googleapis.com/auth/calendar.events'
const API = 'https://www.googleapis.com/calendar/v3/calendars/primary'

export const google = createCalendarLink({ key: 'gcal', src: 'google', idField: 'gcalId', label: '구글 캘린더' })

/** 서버에 구글 OAuth 클라이언트 ID 가 들어 있는지 (backend/application-local.yml 의 tdy.api.google-client-id) */
const clientId = () => useUiStore().config.googleClientId || ''
google.configured = () => !!clientId()

let token = null
let tokenExp = 0
google.hasToken = () => !!token && Date.now() < tokenExp

/* ---------- 구글 로그인 (페이지 이동 방식) ----------
   팝업 방식은 팝업 → 이 페이지로 토큰이 전달되지 않는 문제가 있어(2026-11-13), 구글 로그인 페이지로 이동했다가
   REDIRECT_URI(캘린더 연동 화면)로 돌아오면서 주소의 # 뒤에 붙어 오는 토큰을 읽는다 (Google "OAuth 2.0 for Client-side Web Applications").
   after: 로그인·밀린 작업 처리 뒤 돌아갈 화면. 오류면 안내 문구를, 이동을 시작했으면 '' 를 돌려준다 */
google.connect = (after = '') => {
  if (!isHttp) return 'http(s) 주소로 열어야 구글 로그인이 돼요 (예: http://localhost:5173)'
  if (!clientId()) return '서버에 구글 클라이언트 ID가 없어요 · backend/application-local.yml 의 google-client-id 를 채우고 백엔드를 다시 켜 주세요'
  const state = google.beginLogin(after)
  const q = new URLSearchParams({ client_id: clientId(), redirect_uri: REDIRECT_URI, response_type: 'token', scope: SCOPE, include_granted_scopes: 'true', state })
  location.assign('https://accounts.google.com/o/oauth2/v2/auth?' + q)
  return ''
}
/** 구글에서 돌아왔을 때: 주소의 #access_token=… 을 읽고 주소에서 지운다. 돌아온 게 아니면 null, 아니면 { error } 또는 { ok, after } */
google.readRedirect = () => {
  const h = new URLSearchParams(location.hash.replace(/^#/, ''))
  if (!h.has('access_token') && !h.has('error')) return null
  history.replaceState(history.state, '', location.pathname) // 토큰이 주소창·방문 기록에 남지 않게
  const { ok, after } = google.endLogin(h.get('state'))
  if (h.get('error')) return { error: h.get('error') === 'access_denied' ? '권한을 허용하지 않았어요' : '로그인 오류: ' + h.get('error') }
  if (!ok) return { error: '로그인 응답을 확인하지 못했어요 · 다시 시도해 주세요' }
  if (!(h.get('scope') || '').split(' ').includes(SCOPE)) return { error: '캘린더 일정 보기·수정 권한에 체크해 주셔야 해요' }
  token = h.get('access_token')
  tokenExp = Date.now() + (Math.max(120, Number(h.get('expires_in')) || 3600) - 60) * 1000
  google.markConnected()
  return { ok: true, after }
}
google.disconnect = () => {
  // 토큰 폐기. 응답은 읽지 않는다 (폐기 주소는 다른 출처에서 응답을 읽을 수 없어 no-cors)
  if (token) fetch('https://oauth2.googleapis.com/revoke?token=' + encodeURIComponent(token), { method: 'POST', mode: 'no-cors', headers: { 'Content-Type': 'application/x-www-form-urlencoded' } }).catch(() => {})
  token = null
  google.clearConnected()
}

/* ---------- Calendar API ---------- */
async function api(method, path, body) {
  if (!google.hasToken()) throw authError('구글 로그인이 필요해요')
  let r
  try {
    r = await fetch(API + path, { method, headers: { Authorization: 'Bearer ' + token, ...(body ? { 'Content-Type': 'application/json' } : {}) }, body: body ? JSON.stringify(body) : undefined })
  } catch (e) {
    throw new Error('구글 서버에 연결하지 못했어요')
  }
  if (r.status === 204) return null
  const j = await r.json().catch(() => ({}))
  if (r.ok) return j
  const msg = j.error?.message || 'HTTP ' + r.status
  let e
  if (r.status === 401) { token = null; e = authError('로그인이 만료됐어요 · 다시 연결해 주세요') }
  else if (r.status === 403 && /has not been used|is disabled|not enabled/i.test(msg)) e = new Error('Google Calendar API가 꺼져 있어요 · 콘솔에서 사용 설정해 주세요')
  else if (r.status === 403 && /insufficient|scope/i.test(msg)) { token = null; e = authError('구글 캘린더 수정 권한이 없어요 · 다시 연결해 주세요') }
  else e = new Error(msg)
  e.status = r.status
  throw e
}
/** 앞으로 2주 일정 (반복 일정은 하나씩 펼쳐서) → [{ id, title, start: Date|null, allDay, loc, repeat }] */
google.listEvents = async () => {
  const now = new Date(), max = new Date(now.getTime() + 14 * 864e5)
  const q = new URLSearchParams({ singleEvents: 'true', orderBy: 'startTime', timeMin: now.toISOString(), timeMax: max.toISOString(), maxResults: '250' })
  const items = (await api('GET', '/events?' + q)).items || []
  return items.filter((it) => it.status !== 'cancelled').map((it) => ({
    id: it.id,
    title: it.summary || '(제목 없음)',
    start: it.start?.dateTime ? new Date(it.start.dateTime) : null,
    allDay: !it.start?.dateTime,
    loc: (it.location || '').trim(),
    repeat: !!it.recurringEventId,
  }))
}
/** 우리 일정 → 구글 일정. 시작 = 출발 시각, 끝 = 출발 + 경로 소요 시간(경로가 없으면 1시간), 장소 = 도착지 */
function eventBody(s) {
  const start = new Date(`${s.date}T${s.time}:00+09:00`)
  const end = new Date(start.getTime() + (Number(s.itinerary?.totalMin) || 60) * 60000)
  const way = [s.from?.name, s.to?.name].filter(Boolean).join(' → ')
  return {
    summary: s.title,
    location: s.to?.name || '',
    description: `${way ? way + '\n' : ''}탈때야(TDY) 스케줄러에서 등록한 일정`,
    start: { dateTime: start.toISOString(), timeZone: 'Asia/Seoul' },
    end: { dateTime: end.toISOString(), timeZone: 'Asia/Seoul' },
  }
}
/** 구글에 만들거나(처음) 고친다(gcalId 있음). 구글 쪽에서 이미 지워졌으면 새로 만든다. 구글 일정 id 를 돌려준다 */
google.upsertEvent = async (s) => {
  const body = eventBody(s)
  if (s.gcalId) {
    try {
      const j = await api('PATCH', '/events/' + encodeURIComponent(s.gcalId), body)
      if (j?.status !== 'cancelled') return j.id
    } catch (e) {
      if (e.status !== 404 && e.status !== 410) throw e
    }
  }
  return (await api('POST', '/events', body)).id
}
google.deleteEvent = async (eventId) => {
  try {
    await api('DELETE', '/events/' + encodeURIComponent(eventId))
  } catch (e) {
    if (e.status !== 404 && e.status !== 410) throw e // 이미 없으면 지운 것으로 본다
  }
}
