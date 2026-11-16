// 카카오 톡캘린더 연결 — 카카오 로그인(인가 코드 방식)·토큰·톡캘린더 API. 공통 동작(밀린 작업·저장/삭제 반영)은 calendarLink.js.
// · 카카오 로그인 앱의 REST API 키(client_id)는 서버 공개 설정(/config/public 의 kakaoLoginClientId)에서 받는다.
// · 인가 코드 → 토큰 교환은 클라이언트 시크릿이 필요해서 서버(POST /api/kakao/token)가 한다. 토큰은 메모리에만 둔다(약 6시간).
// · 톡캘린더 API(kapi.kakao.com)는 브라우저에서 직접 부른다. 권한 심사 전에는 카카오 앱의 **멤버 계정만** 쓸 수 있다.
// · 제약: 일정 목록에서 우리 서비스가 만들지 않은 일정은 **시간만** 온다(제목·장소·id 없음) → 가져오기는 시간만.
//   일정 시각은 5분 단위만 받는다 → 등록할 때 시작은 내림, 끝은 올림.
import http from '@/api/http'
import { useUiStore } from '@/stores/ui'
import { createCalendarLink, isHttp, REDIRECT_URI, authError } from '@/composables/calendarLink'

const API = 'https://kapi.kakao.com/v2/api/calendar'
const SCOPE = 'talk_calendar'

export const kakao = createCalendarLink({ key: 'kcal', src: 'kakao', idField: 'kcalId', label: '톡캘린더' })

/** 서버에 카카오 로그인 키가 들어 있는지 (backend/application-local.yml 의 tdy.api.kakao-login-rest-key) */
const clientId = () => useUiStore().config.kakaoLoginClientId || ''
kakao.configured = () => !!clientId()

let token = null
let tokenExp = 0
kakao.hasToken = () => !!token && Date.now() < tokenExp

/* ---------- 카카오 로그인 (페이지 이동, 인가 코드 방식) ----------
   카카오 로그인 페이지로 이동했다가 REDIRECT_URI(캘린더 연동 화면)로 ?code=…&state=… 를 달고 돌아온다 */
kakao.connect = (after = '') => {
  if (!isHttp) return 'http(s) 주소로 열어야 카카오 로그인이 돼요 (예: http://localhost:5173)'
  if (!clientId()) return '서버에 카카오 로그인 키가 없어요 · backend/application-local.yml 의 kakao-login-rest-key 를 채우고 백엔드를 다시 켜 주세요'
  const state = kakao.beginLogin(after)
  const q = new URLSearchParams({ client_id: clientId(), redirect_uri: REDIRECT_URI, response_type: 'code', scope: SCOPE, state })
  location.assign('https://kauth.kakao.com/oauth/authorize?' + q)
  return ''
}
/** 카카오에서 돌아왔을 때: 주소의 ?code=… 를 서버에서 토큰으로 바꾼다. 돌아온 게 아니면 null, 아니면 { error } 또는 { ok, after } */
kakao.readRedirect = async () => {
  const p = new URLSearchParams(location.search)
  if (!(p.get('state') || '').startsWith('kcal.') || (!p.has('code') && !p.has('error'))) return null
  history.replaceState(history.state, '', location.pathname) // 인가 코드가 주소창·방문 기록에 남지 않게
  const { ok, after } = kakao.endLogin(p.get('state'))
  if (p.get('error')) return { error: p.get('error') === 'access_denied' ? '권한을 허용하지 않았어요' : '카카오 로그인 오류: ' + (p.get('error_description') || p.get('error')) }
  if (!ok) return { error: '로그인 응답을 확인하지 못했어요 · 다시 시도해 주세요' }
  try {
    const { data } = await http.post('/kakao/token', { code: p.get('code'), redirectUri: REDIRECT_URI })
    token = data.accessToken
    tokenExp = Date.now() + (Math.max(120, Number(data.expiresIn) || 3600) - 60) * 1000
  } catch (e) {
    return { error: e?.message || '카카오 로그인에 실패했어요' }
  }
  kakao.markConnected()
  return { ok: true, after }
}
kakao.disconnect = () => {
  // 앱 연결 끊기(동의 철회). 응답은 기다리지 않는다
  if (token) fetch('https://kapi.kakao.com/v1/user/unlink', { method: 'POST', headers: { Authorization: 'Bearer ' + token } }).catch(() => {})
  token = null
  kakao.clearConnected()
}

/* ---------- 톡캘린더 API ---------- */
/** form: x-www-form-urlencoded 본문(객체), url: 전체 주소를 그대로 쓸 때(다음 페이지) */
async function api(method, path, { query, form, url } = {}) {
  if (!kakao.hasToken()) throw authError('카카오 로그인이 필요해요')
  let r
  try {
    r = await fetch(url || API + path + (query ? '?' + new URLSearchParams(query) : ''), {
      method,
      headers: { Authorization: 'Bearer ' + token, ...(form ? { 'Content-Type': 'application/x-www-form-urlencoded;charset=utf-8' } : {}) },
      body: form ? new URLSearchParams(form).toString() : undefined,
    })
  } catch (e) {
    throw new Error('카카오 서버에 연결하지 못했어요')
  }
  const j = await r.json().catch(() => ({}))
  if (r.ok) return j
  const msg = j.msg || j.error_description || 'HTTP ' + r.status
  let e
  if (r.status === 401) { token = null; e = authError('카카오 로그인이 만료됐어요 · 다시 연결해 주세요') }
  else if (r.status === 403) e = new Error(`톡캘린더를 쓸 수 없어요 · 카카오 앱 멤버 계정인지, 톡캘린더 동의항목에 동의했는지 확인해 주세요 (${msg})`)
  else e = new Error(msg)
  e.status = r.status
  throw e
}
/**
 * 앞으로 2주 일정 → [{ id, title, start: Date, allDay, loc, repeat, anonymous }]
 * 우리 서비스가 만들지 않은 일정은 시간만 온다 → id 는 't_<시작 시각>'(중복 가져오기 방지용), 제목은 '톡캘린더 일정'
 */
kakao.listEvents = async () => {
  const now = new Date(), max = new Date(now.getTime() + 14 * 864e5)
  const out = []
  let res = await api('GET', '/events', { query: { from: iso(now), to: iso(max), limit: '1000' } })
  for (let page = 0; page < 10; page++) {
    for (const e of res.events || []) {
      if (!e.time?.start_at) continue
      out.push({
        id: e.id || 't_' + e.time.start_at,
        title: e.title || '톡캘린더 일정',
        start: new Date(e.time.start_at),
        allDay: !!e.time.all_day,
        loc: '',
        repeat: !!e.is_recur_event,
        anonymous: !e.id,
      })
    }
    if (!res.has_next || !res.after_url) break
    res = await api('GET', '', { url: res.after_url })
  }
  return out.sort((a, b) => a.start - b.start)
}
/** RFC3339 UTC, 초 단위까지 (카카오 예제 모양: 2022-10-27T03:00:00Z) */
const iso = (d) => d.toISOString().replace(/\.\d{3}Z$/, 'Z')
const FIVE = 5 * 60000
/** 우리 일정 → 톡캘린더 일정. 시작 = 출발 시각(5분 단위로 내림), 끝 = 출발 + 경로 소요 시간(5분 단위로 올림, 경로가 없으면 1시간), 장소 = 도착지 */
function eventBody(s) {
  const t0 = new Date(`${s.date}T${s.time}:00+09:00`).getTime()
  const start = Math.floor(t0 / FIVE) * FIVE
  const end = Math.max(start + FIVE, Math.ceil((t0 + (Number(s.itinerary?.totalMin) || 60) * 60000) / FIVE) * FIVE)
  const way = [s.from?.name, s.to?.name].filter(Boolean).join(' → ')
  const ev = {
    title: String(s.title || '일정').slice(0, 50),
    time: { start_at: iso(new Date(start)), end_at: iso(new Date(end)), time_zone: 'Asia/Seoul', all_day: false, lunar: false },
    description: `${way ? way + '\n' : ''}탈때야(TDY) 스케줄러에서 등록한 일정`,
  }
  if (s.to?.name) {
    ev.location = { name: String(s.to.name).slice(0, 100) }
    if (s.to.lat != null && s.to.lng != null) { ev.location.latitude = Number(s.to.lat); ev.location.longitude = Number(s.to.lng) }
  }
  return ev
}
/** 톡캘린더에 만들거나(처음) 고친다(kcalId 있음). 톡캘린더에서 이미 지워져 고칠 수 없으면 새로 만든다. 일정 id 를 돌려준다 */
kakao.upsertEvent = async (s) => {
  const event = JSON.stringify(eventBody(s))
  if (s.kcalId) {
    try {
      await api('POST', '/update/event/host', { form: { event_id: s.kcalId, event } })
      return s.kcalId
    } catch (e) {
      if (e.status !== 400 && e.status !== 404) throw e // 없는 일정(지워짐)이면 아래에서 새로 만든다
    }
  }
  return (await api('POST', '/create/event', { form: { event } })).event_id
}
kakao.deleteEvent = async (eventId) => {
  try {
    await api('DELETE', '/delete/event', { query: { event_id: eventId } })
  } catch (e) {
    if (e.status !== 400 && e.status !== 404) throw e // 이미 없으면 지운 것으로 본다
  }
}
