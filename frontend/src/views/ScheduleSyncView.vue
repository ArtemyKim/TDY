<!-- Google 캘린더 연동 — 프로토타입(일정 스케줄러 · calsync)의 실제 연결 방식을 그대로 가져왔다.
     브라우저에서 Google Identity Services(토큰 방식)로 로그인 → Calendar API(events.list, 앞으로 2주, 읽기 전용) → 일정 목록 →
     고른 일정을 스케줄러 일정으로 가져온다(제목·날짜·시각·도착지; 출발지·경로는 수정 화면에서 채운다).
     준비: Google Cloud 콘솔 → Calendar API 사용 설정 → OAuth 동의 화면(테스트 사용자에 본인 Gmail) → OAuth 클라이언트 ID(웹 애플리케이션),
           '승인된 JavaScript 원본'에 이 사이트 주소(예: http://localhost:5173). 클라이언트 ID는 아래 입력칸에 넣으면 이 브라우저에 저장된다. -->
<script setup>
import { ref, computed, onMounted } from 'vue'
import { useRouter } from 'vue-router'
import Icon from '@/components/common/Icon.vue'
import Checkbox from '@/components/common/Checkbox.vue'
import Pill from '@/components/common/Pill.vue'
import { useScheduleStore, SCHEDULE_COLORS } from '@/stores/schedule'
import { useMapStore } from '@/stores/map'
import { useToast } from '@/composables/useToast'
import { search as searchApi } from '@/api/search'
import { todayISO } from '@/utils/time'

const router = useRouter()
const schedules = useScheduleStore()
const map = useMapStore()
const { toast } = useToast()

const SCOPE = 'https://www.googleapis.com/auth/calendar.events.readonly'
const LS_CLIENT = 'tdy.gcal.clientId'
const LS_CONNECTED = 'tdy.gcal.connected'
const lsGet = (k) => { try { return localStorage.getItem(k) || '' } catch (e) { return '' } }
const lsSet = (k, v) => { try { v ? localStorage.setItem(k, v) : localStorage.removeItem(k) } catch (e) { /* ignore */ } }

const clientId = ref(lsGet(LS_CLIENT))
const clientDraft = ref('')
const editingId = ref(!clientId.value)
const busy = ref(false)
const error = ref('')
const connected = ref(lsGet(LS_CONNECTED) === '1')
const syncedAt = ref(null)
const events = ref([]) // [{ id, title, date, time, loc, repeat, picked }]
const allDaySkipped = ref(0)
const importing = ref(false)
let token = null
let tokenClient = null
let gisLoading = null

const origin = typeof location !== 'undefined' ? location.origin : ''
const isHttp = /^https?:$/.test(typeof location !== 'undefined' ? location.protocol : '')
const imported = computed(() => schedules.importedGcalIds)
const pickable = computed(() => events.value.filter((e) => !imported.value.has(e.id)))
const pickedCount = computed(() => pickable.value.filter((e) => e.picked).length)

/* ---------- 클라이언트 ID ---------- */
function saveClient() {
  const v = clientDraft.value.trim()
  if (!/\.apps\.googleusercontent\.com$/.test(v)) return toast('…apps.googleusercontent.com 으로 끝나는 클라이언트 ID를 넣어 주세요')
  clientId.value = v
  lsSet(LS_CLIENT, v)
  editingId.value = false
  tokenClient = null
  toast('클라이언트 ID를 저장했어요 · 이제 연결을 눌러 주세요')
}
function changeClient() { clientDraft.value = clientId.value; editingId.value = true }

/* ---------- Google Identity Services ---------- */
function loadGis() {
  if (window.google?.accounts?.oauth2) return Promise.resolve()
  if (gisLoading) return gisLoading
  gisLoading = new Promise((resolve, reject) => {
    const s = document.createElement('script')
    s.src = 'https://accounts.google.com/gsi/client'
    s.async = true
    s.onload = () => resolve()
    s.onerror = () => { gisLoading = null; s.remove(); reject(new Error('script')) }
    document.head.appendChild(s)
  })
  return gisLoading
}
function getTokenClient() {
  if (tokenClient) return tokenClient
  tokenClient = window.google.accounts.oauth2.initTokenClient({
    client_id: clientId.value,
    scope: SCOPE,
    callback: (r) => {
      if (r.error) { busy.value = false; error.value = r.error === 'access_denied' ? '권한을 허용하지 않았어요' : '로그인 오류: ' + r.error; return }
      const g = window.google.accounts.oauth2
      if (g.hasGrantedAllScopes && !g.hasGrantedAllScopes(r, SCOPE)) { busy.value = false; error.value = '캘린더 보기 권한에 체크해 주셔야 해요'; return }
      token = r.access_token
      fetchEvents()
    },
    error_callback: (e) => {
      busy.value = false
      error.value = e?.type === 'popup_failed_to_open' ? '팝업이 차단됐어요 · 브라우저에서 팝업을 허용해 주세요' : e?.type === 'popup_closed' ? '로그인 창을 닫았어요' : '로그인 오류'
    },
  })
  return tokenClient
}
/** 연결(로그인) — 팝업 차단을 피하려면 클릭 핸들러 안에서 바로 토큰을 요청해야 한다 */
async function connect() {
  error.value = ''
  if (!isHttp) { error.value = 'http(s) 주소로 열어야 구글 로그인이 돼요 (예: http://localhost:5173)'; return }
  if (!clientId.value) { editingId.value = true; return toast('먼저 OAuth 클라이언트 ID를 넣어 주세요') }
  if (!window.google?.accounts?.oauth2) {
    toast('구글 로그인 준비 중이에요 · 잠시 후 다시 눌러 주세요')
    loadGis().catch(() => { error.value = '구글 로그인 스크립트를 불러오지 못했어요 · 인터넷 연결을 확인해 주세요' })
    return
  }
  busy.value = true
  getTokenClient().requestAccessToken({ prompt: token ? '' : 'consent' })
}
function disconnect() {
  try { if (token && window.google?.accounts?.oauth2) window.google.accounts.oauth2.revoke(token, () => {}) } catch (e) { /* ignore */ }
  token = null
  connected.value = false
  lsSet(LS_CONNECTED, '')
  events.value = []
  syncedAt.value = null
  toast('연결을 해제했어요 · 가져온 일정은 그대로 남아요')
}

/* ---------- 일정 읽기 (앞으로 2주, 시간이 있는 일정만) ---------- */
const pad = (n) => String(n).padStart(2, '0')
async function fetchEvents() {
  busy.value = true
  error.value = ''
  try {
    const now = new Date(), max = new Date(now.getTime() + 14 * 864e5)
    const q = new URLSearchParams({ singleEvents: 'true', orderBy: 'startTime', timeMin: now.toISOString(), timeMax: max.toISOString(), maxResults: '250' })
    const r = await fetch('https://www.googleapis.com/calendar/v3/calendars/primary/events?' + q, { headers: { Authorization: 'Bearer ' + token } })
    const j = await r.json().catch(() => ({}))
    if (!r.ok) {
      const msg = j.error?.message || 'HTTP ' + r.status
      if (r.status === 401) { token = null; throw new Error('로그인이 만료됐어요 · 다시 연결해 주세요') }
      if (r.status === 403 && /has not been used|is disabled|not enabled/i.test(msg)) throw new Error('Google Calendar API가 꺼져 있어요 · 콘솔에서 사용 설정해 주세요')
      throw new Error(msg)
    }
    let allDay = 0
    const out = []
    for (const it of j.items || []) {
      if (it.status === 'cancelled') continue
      if (!it.start?.dateTime) { if (it.start?.date) allDay++; continue }
      const d = new Date(it.start.dateTime)
      const loc = (it.location || '').trim()
      out.push({
        id: it.id,
        title: it.summary || '(제목 없음)',
        date: todayISO(d),
        time: `${pad(d.getHours())}:${pad(d.getMinutes())}`,
        loc,
        repeat: !!it.recurringEventId,
        picked: !!loc, // 장소가 있는 일정만 기본 선택
        note: loc ? '' : '캘린더에 장소가 비어 있어요 · 가져온 뒤 도착지를 골라 주세요',
      })
    }
    events.value = out
    allDaySkipped.value = allDay
    connected.value = true
    lsSet(LS_CONNECTED, '1')
    syncedAt.value = new Date()
    toast(`Google 캘린더에서 일정 ${out.length}개를 찾았어요`)
  } catch (e) {
    error.value = e.message === 'Failed to fetch' ? '구글 서버에 연결하지 못했어요' : e.message
  } finally {
    busy.value = false
  }
}
function refresh() { if (token) fetchEvents(); else connect() }

/* ---------- 가져오기: 장소 글자 → 통합 검색 첫 결과를 도착지로 ---------- */
async function resolvePlace(loc) {
  if (!loc) return null
  try {
    const r = await searchApi(loc, map.center.lat, map.center.lng)
    const p = (r.places || [])[0]
    if (p?.lat != null) return { name: p.name, lat: Number(p.lat), lng: Number(p.lng), type: 'PLACE' }
    const s = (r.stops || [])[0]
    if (s?.lat != null) return { name: `${s.name} 정류장`, lat: Number(s.lat), lng: Number(s.lng), type: 'STOP' }
    const st = (r.stations || [])[0]
    if (st?.lat != null) return { name: st.name, lat: Number(st.lat), lng: Number(st.lng), type: 'STATION' }
  } catch (e) { /* 못 찾으면 비워 둔다 */ }
  return null
}
async function importPicked() {
  const list = pickable.value.filter((e) => e.picked)
  if (!list.length) return toast('가져올 일정을 골라 주세요')
  importing.value = true
  let n = 0, noPlace = 0
  try {
    for (const [i, e] of list.entries()) {
      const to = await resolvePlace(e.loc)
      if (!to) noPlace++
      await schedules.save({
        title: e.title, color: SCHEDULE_COLORS[(i + 1) % SCHEDULE_COLORS.length], on: true,
        date: e.date, time: e.time, from: null, to, itinerary: null, source: '', pre: null, lead: 5, src: 'google', gcalId: e.id,
      })
      n++
    }
  } finally {
    importing.value = false
  }
  toast(`일정 ${n}개를 가져왔어요${noPlace ? ` · ${noPlace}개는 도착지를 못 찾아 비워 뒀어요` : ''} · 각 일정에서 출발지와 경로를 골라 주세요`)
  router.push(`/schedules?date=${list[0].date}`)
}
const toggleAll = (on) => pickable.value.forEach((e) => (e.picked = on))
const dateLabel = (iso) => { const d = new Date(iso + 'T00:00:00'); return `${d.getMonth() + 1}/${d.getDate()} ${['일', '월', '화', '수', '목', '금', '토'][d.getDay()]}` }
const statusText = computed(() => {
  if (busy.value) return '구글에서 불러오는 중…'
  if (connected.value) return `연결됨${syncedAt.value ? ` · ${pad(syncedAt.value.getHours())}:${pad(syncedAt.value.getMinutes())} 동기화` : ' · 다시 불러오려면 새로고침'}`
  return 'Google Calendar API · 읽기 전용'
})

onMounted(() => { if (isHttp && clientId.value) loadGis().catch(() => {}) }) // 클릭 즉시 팝업을 띄울 수 있게 미리 로드
onMounted(() => schedules.ensureLoaded()) // 이미 가져온 구글 일정(gcalId) 판별용 — 계정별 서버 저장 (API.md §11-1)
</script>

<template>
  <div class="scr gray">
    <div class="hdr" style="padding-bottom:8px">
      <button class="iconbtn" aria-label="뒤로 가기" @click="router.push('/schedules')"><Icon name="back" /></button>
      <h1>캘린더 연동</h1>
    </div>
    <div class="scroll col" style="gap:12px;padding:4px 16px 24px">
      <!-- Google 캘린더 카드 -->
      <div class="card" style="gap:10px">
        <div class="row" style="gap:12px">
          <span class="gicon"><Icon name="cal" color="#4472B8" :size="20" /></span>
          <span class="col" style="flex:1;min-width:0;gap:2px">
            <span style="font-size:15px;font-weight:800">Google 캘린더</span>
            <span style="font-size:12px" :style="connected ? 'color:#5C6A55;font-weight:700' : 'color:var(--sub)'">{{ statusText }}</span>
          </span>
          <span v-if="busy" style="font-size:12px;color:var(--sub);flex-shrink:0">잠시만요</span>
          <div v-else-if="connected" class="row" style="gap:6px;flex-shrink:0">
            <button type="button" class="iconbtn" aria-label="다시 불러오기" style="width:36px;height:36px;background:var(--surf)" @click="refresh"><Icon name="refresh" /></button>
            <button type="button" class="sbtn" @click="disconnect">연결 해제</button>
          </div>
          <button v-else type="button" class="pbtn" @click="connect">구글 로그인</button>
        </div>
        <span style="font-size:12px;color:var(--sub);line-height:1.5">구글 계정으로 로그인해 앞으로 2주 일정을 가져와요. 캘린더의 일정을 고치거나 지우지 않아요.</span>

        <!-- 클라이언트 ID 설정 -->
        <div v-if="!isHttp" class="note warn"><b>http 주소로 열어야 돼요.</b> 파일로 직접 연 상태에서는 구글 로그인이 막혀요. <code>http://localhost:5173</code> 으로 여세요.</div>
        <div v-else-if="editingId" class="note col" style="gap:8px">
          <label for="gcid" style="font-size:12px;font-weight:700;color:var(--body)">OAuth 클라이언트 ID</label>
          <div class="row" style="gap:6px">
            <input id="gcid" v-model="clientDraft" class="inp" placeholder="…apps.googleusercontent.com" autocomplete="off" spellcheck="false" @keydown.enter.prevent="saveClient" />
            <button type="button" class="pbtn" style="height:40px" @click="saveClient">저장</button>
            <button v-if="clientId" type="button" class="sbtn" style="height:40px" @click="editingId = false">취소</button>
          </div>
          <span style="font-size:11px;color:var(--sub);line-height:1.6">
            Google Cloud 콘솔 → API 및 서비스 → <b>Google Calendar API 사용 설정</b> → OAuth 동의 화면(테스트 사용자에 본인 Gmail 추가) → 사용자 인증 정보 → <b>OAuth 클라이언트 ID(웹 애플리케이션)</b>.<br />
            '승인된 JavaScript 원본'에 <b class="num" style="color:var(--navy)">{{ origin }}</b> 을 넣어 주세요. ID는 이 브라우저에만 저장돼요.
          </span>
        </div>
        <div v-else class="row note" style="gap:8px;font-size:11px;color:var(--sub)">
          <span class="ellipsis" style="flex:1;min-width:0">클라이언트 ID {{ clientId.slice(0, 14) }}… · 원본 {{ origin }}</span>
          <button type="button" style="color:var(--primary);font-weight:700;flex-shrink:0" @click="changeClient">변경</button>
        </div>
        <div v-if="error" class="row note warn" style="gap:8px;align-items:flex-start"><Icon name="warn" /><span style="flex:1">{{ error }}</span></div>
        <span v-if="connected && events.length" style="font-size:11px;color:var(--cap);line-height:1.5">앞으로 2주 일정을 읽었어요{{ allDaySkipped ? ` · 시간이 없는 종일 일정 ${allDaySkipped}개는 뺐어요` : '' }}. 로그인은 1시간 유지되고, 그 뒤 새로 불러올 때 구글 창이 잠깐 떠요.</span>
      </div>

      <!-- 가져올 일정 -->
      <template v-if="connected && events.length">
        <div class="row" style="justify-content:space-between;padding:4px 2px 0">
          <span style="font-size:13px;font-weight:800">가져올 일정 <span style="font-weight:400;color:var(--sub)">· {{ pickedCount }}/{{ pickable.length }}</span></span>
          <span class="row" style="gap:10px;font-size:12px;font-weight:700;color:var(--primary)">
            <button type="button" @click="toggleAll(true)">모두 선택</button><button type="button" style="color:var(--sub)" @click="toggleAll(false)">해제</button>
          </span>
        </div>
        <div class="card" style="padding:0;gap:0;overflow:hidden">
          <button v-for="e in events" :key="e.id" type="button" class="row evrow" :class="{ done: imported.has(e.id) }" :disabled="imported.has(e.id)" @click="e.picked = !e.picked">
            <Checkbox v-if="!imported.has(e.id)" :on="e.picked" />
            <span v-else class="donechk"><Icon name="check" color="#3CA370" /></span>
            <span class="col" style="flex:1;min-width:0;gap:2px">
              <span class="row" style="gap:6px"><span class="ellipsis" style="font-size:14px;font-weight:700">{{ e.title }}</span><Pill v-if="e.repeat" bg="#DCE3F0" color="#4472B8" pill-style="padding:1px 6px;font-size:10px">반복</Pill></span>
              <span class="num" style="font-size:12px;color:var(--sub)">{{ dateLabel(e.date) }} {{ e.time }}{{ e.loc ? ' · ' + e.loc : '' }}</span>
              <span v-if="imported.has(e.id)" style="font-size:11px;color:#3CA370">이미 가져온 일정이에요</span>
              <span v-else-if="e.note" style="font-size:11px;color:var(--cap)">{{ e.note }}</span>
            </span>
          </button>
        </div>
        <button type="button" class="btn p" style="height:50px;border-radius:14px" :disabled="!pickedCount || importing" @click="importPicked">
          {{ importing ? '장소를 찾는 중…' : `선택한 ${pickedCount}개 가져오기` }}
        </button>
        <p style="font-size:12px;color:var(--cap);line-height:1.5;margin:0 4px">가져온 일정은 캘린더의 시각을 <b>출발 시각</b>으로, 장소를 <b>도착지</b>로 둬요. 일정을 열어 출발지와 경로를 고르면 지도에 표시돼요.</p>
      </template>
      <div v-else-if="connected && !busy" class="card" style="font-size:13px;color:var(--sub);line-height:1.5">앞으로 2주 안에 시간이 정해진 일정이 없어요.</div>
    </div>
  </div>
</template>

<style scoped>
.scroll > * { flex-shrink: 0; }
.gicon { width: 40px; height: 40px; border-radius: 12px; background: var(--surf2); display: flex; align-items: center; justify-content: center; flex-shrink: 0; }
.pbtn { height: 36px; padding: 0 12px; border-radius: 10px; font-size: 13px; font-weight: 700; flex-shrink: 0; background: var(--primary); color: #fff; }
.sbtn { height: 36px; padding: 0 12px; border-radius: 10px; font-size: 13px; font-weight: 700; background: var(--surf); color: var(--sub); }
.note { padding: 10px 12px; border-radius: 10px; background: var(--surf); font-size: 12px; line-height: 1.55; color: var(--body); }
.note.warn { background: #FFF8DF; }
.note code { background: #fff; padding: 1px 4px; border-radius: 4px; }
.inp { height: 40px; padding: 0 12px; border: 1.5px solid var(--line); border-radius: 10px; font-size: 12px; flex: 1; min-width: 0; outline: none; font-family: inherit; }
.inp:focus { border-color: var(--primary); }
.evrow { flex-shrink: 0; height: auto; gap: 12px; padding: 12px 16px; border-top: 1px solid #F1F3F7; text-align: left; width: 100%; }
.evrow:first-child { border-top: 0; }
.evrow:hover:not(:disabled) { background: #FAFBFD; }
.evrow.done { opacity: .6; }
.donechk { width: 22px; height: 22px; display: flex; align-items: center; justify-content: center; flex-shrink: 0; }
</style>
