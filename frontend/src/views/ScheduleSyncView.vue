<!-- 캘린더 연동 — Google 캘린더와 카카오 톡캘린더. 프로토타입(일정 스케줄러 · calsync)의 연결 방식을 따른다.
     로그인 페이지로 이동했다가 이 화면으로 돌아오며 토큰을 받는다(팝업 없음) → 앞으로 2주 일정 목록 → 고른 일정을 스케줄러 일정으로 가져온다
     (제목·날짜·시각·도착지; 출발지·경로는 수정 화면에서 채운다). 스케줄러에서 만든 일정을 캘린더에 등록·수정·삭제하는 것도 같은 로그인으로 한다.
     캘린더에서 가져온 일정의 원본은 고치거나 지우지 않는다. 로그인·API 는 composables/useGcal.js · useKcal.js, 공통 동작은 calendarLink.js.
     · Google: 클라이언트 ID 를 아래 입력칸에 넣는다(이 브라우저에 저장). 콘솔의 '승인된 리디렉션 URI'에 이 화면 주소, 범위 calendar.events.
     · 카카오: 키는 서버(backend/application-local.yml 의 kakao-login-rest-key / kakao-login-client-secret). 콘솔의 리다이렉트 URI 에 이 화면 주소,
       동의항목 talk_calendar. 권한 심사 전에는 카카오 앱 멤버 계정만 된다. 톡캘린더는 남의 서비스가 만든 일정의 제목·장소를 주지 않아 **시간만** 가져온다. -->
<script setup>
import { ref, reactive, computed, onMounted } from 'vue'
import { useRouter } from 'vue-router'
import Icon from '@/components/common/Icon.vue'
import Checkbox from '@/components/common/Checkbox.vue'
import Pill from '@/components/common/Pill.vue'
import { useScheduleStore, SCHEDULE_COLORS } from '@/stores/schedule'
import { useMapStore } from '@/stores/map'
import { useToast } from '@/composables/useToast'
import { search as searchApi } from '@/api/search'
import { todayISO } from '@/utils/time'
import { isHttp, REDIRECT_URI } from '@/composables/calendarLink'
import { google, clientId, setClientId } from '@/composables/useGcal'
import { kakao } from '@/composables/useKcal'
import { nextLoginNeeded } from '@/composables/calendars'

const router = useRouter()
const schedules = useScheduleStore()
const map = useMapStore()
const { toast } = useToast()

/** 화면에 그릴 캘린더 (순서대로 카드 하나씩) */
const cals = [
  { link: google, name: 'Google 캘린더', who: '구글', color: '#4472B8', hours: '1시간',
    desc: '구글 계정으로 로그인해 앞으로 2주 일정을 가져와요. 가져온 일정의 원본은 고치거나 지우지 않고, 스케줄러에서 직접 만든 일정만 구글 캘린더에 등록·수정·삭제해요.' },
  { link: kakao, name: '카카오 톡캘린더', who: '카카오', color: '#E79A2E', hours: '6시간',
    desc: '카카오계정으로 로그인해 스케줄러에서 만든 일정을 톡캘린더에 등록·수정·삭제해요. 톡캘린더는 카카오톡에서 만든 일정의 제목·장소를 알려 주지 않아서, 가져오기는 날짜·시각만 돼요.' },
]
/** 캘린더별 화면 상태. events: [{ id, title, date, time, loc, repeat, picked, note }] */
const st = reactive(Object.fromEntries(cals.map((c) => [c.link.key, { busy: false, error: '', syncedAt: null, events: [], allDaySkipped: 0, importing: false }])))
const S = (c) => st[c.link.key]

const imported = (c) => schedules.importedIds(c.link.idField)
const pickable = (c) => S(c).events.filter((e) => !imported(c).has(e.id))
const pickedCount = (c) => pickable(c).filter((e) => e.picked).length

/* ---------- Google 클라이언트 ID ---------- */
const clientDraft = ref('')
const editingId = ref(!clientId.value)
function saveClient() {
  const v = clientDraft.value.trim()
  if (!/\.apps\.googleusercontent\.com$/.test(v)) return toast('…apps.googleusercontent.com 으로 끝나는 클라이언트 ID를 넣어 주세요')
  setClientId(v)
  editingId.value = false
  toast('클라이언트 ID를 저장했어요 · 이제 연결을 눌러 주세요')
}
function changeClient() { clientDraft.value = clientId.value; editingId.value = true }

/* ---------- 로그인 (페이지 이동 방식) ---------- */
function connect(c) {
  S(c).error = ''
  if (c.link === google && !clientId.value && isHttp) { editingId.value = true; return toast('먼저 OAuth 클라이언트 ID를 넣어 주세요') }
  const err = c.link.connect()
  if (err) S(c).error = err
  else S(c).busy = true
}
/** 화면을 열었을 때: 로그인에서 막 돌아왔으면 토큰을 받고, 로그인 전에 밀려 있던 등록·삭제를 먼저 캘린더에 반영한다.
    일정 저장 중에 로그인하러 갔던 경우(after)는 그 화면으로 돌려보내고(다른 캘린더도 로그인이 필요하면 거기 먼저), 아니면 일정 목록을 읽는다 */
async function onOpen() {
  for (const c of cals) {
    const r = await c.link.readRedirect()
    if (!r) continue
    if (r.error) { S(c).error = r.error; break }
    S(c).busy = true
    let res = { done: 0, failed: 0 }
    try { res = await c.link.flushPending() } catch (e) { res.failed = 1 }
    if (res.done) toast(`${c.link.label}에 반영했어요`)
    else if (res.failed) toast(`${c.link.label}에 반영하지 못했어요 · 일정을 다시 저장해 주세요`)
    if (r.after) {
      const next = nextLoginNeeded()
      if (next && !next.connect(r.after)) return // 다른 캘린더 로그인으로 이동 중
      return router.replace(r.after)
    }
    break
  }
  // 로그인이 살아 있는 캘린더는(방금 로그인했거나 다른 화면에 다녀온 경우) 바로 읽는다
  for (const c of cals) if (c.link.hasToken() && !S(c).syncedAt) fetchEvents(c)
}
function disconnect(c) {
  c.link.disconnect()
  Object.assign(S(c), { events: [], syncedAt: null, error: '' })
  toast('연결을 해제했어요 · 가져온 일정은 그대로 남아요')
}

/* ---------- 일정 읽기 (앞으로 2주, 시간이 있는 일정만) ---------- */
const pad = (n) => String(n).padStart(2, '0')
async function fetchEvents(c) {
  const s = S(c)
  s.busy = true
  s.error = ''
  try {
    const items = await c.link.listEvents()
    s.allDaySkipped = items.filter((it) => it.allDay).length
    s.events = items.filter((it) => !it.allDay && it.start).map((it) => ({
      id: it.id,
      title: it.title,
      date: todayISO(it.start),
      time: `${pad(it.start.getHours())}:${pad(it.start.getMinutes())}`,
      loc: it.loc,
      repeat: it.repeat,
      picked: !!it.loc, // 장소가 있는 일정만 기본 선택
      note: it.anonymous ? '톡캘린더가 제목·장소를 알려 주지 않아요 · 가져온 뒤 제목과 도착지를 채워 주세요'
        : it.loc ? '' : '캘린더에 장소가 비어 있어요 · 가져온 뒤 도착지를 골라 주세요',
    }))
    c.link.markConnected()
    s.syncedAt = new Date()
    toast(`${c.name}에서 일정 ${s.events.length}개를 찾았어요`)
  } catch (e) {
    s.error = e.message
  } finally {
    s.busy = false
  }
}
function refresh(c) { if (c.link.hasToken()) fetchEvents(c); else connect(c) }

/* ---------- 가져오기: 장소 글자 → 통합 검색 첫 결과를 도착지로 ----------
   구글 캘린더 장소는 지도에서 고르면 "서울역, 대한민국 서울특별시 용산구 한강대로 405" 처럼 "이름, 주소" 로 들어온다.
   이 글자 그대로는 검색 결과가 0건이라(2026-11-13 확인) 이름 → 주소 → 원문 순으로 나눠서 찾는다 */
function placeQueries(loc) {
  const clean = (s) => s.replace(/대한민국|South Korea|Republic of Korea|\b\d{5}\b/gi, '').replace(/\s+/g, ' ').trim()
  const parts = loc.split(/[,\n]/).map(clean).filter(Boolean)
  return [...new Set([parts[0], parts.slice(1).join(' '), clean(loc.replace(/[,\n]/g, ' '))])].filter(Boolean)
}
async function resolvePlace(loc) {
  if (!loc) return null
  for (const q of placeQueries(loc)) {
    try {
      const r = await searchApi(q, map.center.lat, map.center.lng)
      const p = (r.places || [])[0]
      if (p?.lat != null) return { name: p.name, lat: Number(p.lat), lng: Number(p.lng), type: 'PLACE' }
      const s = (r.stops || [])[0]
      if (s?.lat != null) return { name: `${s.name} 정류장`, lat: Number(s.lat), lng: Number(s.lng), type: 'STOP' }
      const st2 = (r.stations || [])[0]
      if (st2?.lat != null) return { name: st2.name, lat: Number(st2.lat), lng: Number(st2.lng), type: 'STATION' }
    } catch (e) { /* 이 검색어로 못 찾으면 다음 검색어 */ }
  }
  return null
}
async function importPicked(c) {
  const list = pickable(c).filter((e) => e.picked)
  if (!list.length) return toast('가져올 일정을 골라 주세요')
  S(c).importing = true
  let n = 0, noPlace = 0, failed = 0
  try {
    for (const [i, e] of list.entries()) {
      const to = await resolvePlace(e.loc)
      try {
        await schedules.save({
          title: e.title, color: SCHEDULE_COLORS[(i + 1) % SCHEDULE_COLORS.length], on: true,
          date: e.date, time: e.time, from: null, to, itinerary: null, source: '', pre: null, lead: 5,
          src: c.link.src, [c.link.idField]: e.id, gcalLoc: e.loc || null,
        })
        n++
        if (!to) noPlace++
      } catch (err) { failed++ }
    }
  } finally {
    S(c).importing = false
  }
  if (!n) return toast('일정을 저장하지 못했어요 · 잠시 뒤 다시 시도해 주세요')
  toast(`일정 ${n}개를 가져왔어요${noPlace ? ` · ${noPlace}개는 도착지가 비어 있어요` : ''}${failed ? ` · ${failed}개는 저장 실패` : ''} · 각 일정에서 출발지와 경로를 골라 주세요`)
  router.push(`/schedules?date=${list[0].date}`)
}
const toggleAll = (c, on) => pickable(c).forEach((e) => (e.picked = on))
const dateLabel = (iso) => { const d = new Date(iso + 'T00:00:00'); return `${d.getMonth() + 1}/${d.getDate()} ${['일', '월', '화', '수', '목', '금', '토'][d.getDay()]}` }
function statusText(c) {
  const s = S(c)
  if (s.busy) return `${c.who}에서 불러오는 중…`
  // 로그인(토큰)은 새로고침하거나 시간이 지나면 사라진다 — 예전에 연결했어도 이번에 읽은 적이 없으면 다시 불러와야 한다
  if (c.link.connected.value) return s.syncedAt ? `연결됨 · ${pad(s.syncedAt.getHours())}:${pad(s.syncedAt.getMinutes())} 동기화` : '연결했던 계정 · 일정을 다시 불러와 주세요'
  return c.link === google ? 'Google Calendar API · 가져오기 + 내 일정 등록' : '톡캘린더 API · 내 일정 등록 + 시간만 가져오기'
}

// 이미 가져온 일정 표시(importedIds)를 위해 내 일정을 먼저 불러온다
onMounted(() => { schedules.ensureLoaded().catch(() => {}); onOpen() })
</script>

<template>
  <div class="scr gray">
    <div class="hdr" style="padding-bottom:8px">
      <button class="iconbtn" aria-label="뒤로 가기" @click="router.push('/schedules')"><Icon name="back" /></button>
      <h1>캘린더 연동</h1>
    </div>
    <div class="scroll col" style="gap:12px;padding:4px 16px 24px">
      <template v-for="c in cals" :key="c.link.key">
        <!-- 캘린더 카드 -->
        <div class="card" style="gap:10px">
          <div class="row" style="gap:12px">
            <span class="gicon"><Icon name="cal" :color="c.color" :size="20" /></span>
            <span class="col" style="flex:1;min-width:0;gap:2px">
              <span style="font-size:15px;font-weight:800">{{ c.name }}</span>
              <span style="font-size:12px" :style="c.link.connected.value ? 'color:#5C6A55;font-weight:700' : 'color:var(--sub)'">{{ statusText(c) }}</span>
            </span>
            <span v-if="S(c).busy" style="font-size:12px;color:var(--sub);flex-shrink:0">잠시만요</span>
            <div v-else-if="c.link.connected.value" class="row" style="gap:6px;flex-shrink:0">
              <button v-if="!S(c).syncedAt" type="button" class="pbtn" @click="refresh(c)">일정 불러오기</button>
              <button v-else type="button" class="iconbtn" aria-label="다시 불러오기" style="width:36px;height:36px;background:var(--surf)" @click="refresh(c)"><Icon name="refresh" /></button>
              <button type="button" class="sbtn" @click="disconnect(c)">연결 해제</button>
            </div>
            <button v-else type="button" class="pbtn" @click="connect(c)">{{ c.who }} 로그인</button>
          </div>
          <span style="font-size:12px;color:var(--sub);line-height:1.5">{{ c.desc }}</span>

          <div v-if="!isHttp" class="note warn"><b>http 주소로 열어야 돼요.</b> 파일로 직접 연 상태에서는 로그인이 막혀요. <code>http://localhost:5173</code> 으로 여세요.</div>
          <!-- Google: 클라이언트 ID 설정 -->
          <template v-else-if="c.link === google">
            <div v-if="editingId" class="note col" style="gap:8px">
              <label for="gcid" style="font-size:12px;font-weight:700;color:var(--body)">OAuth 클라이언트 ID</label>
              <div class="row" style="gap:6px">
                <input id="gcid" v-model="clientDraft" class="inp" placeholder="…apps.googleusercontent.com" autocomplete="off" spellcheck="false" @keydown.enter.prevent="saveClient" />
                <button type="button" class="pbtn" style="height:40px" @click="saveClient">저장</button>
                <button v-if="clientId" type="button" class="sbtn" style="height:40px" @click="editingId = false">취소</button>
              </div>
              <span style="font-size:11px;color:var(--sub);line-height:1.6">
                Google Cloud 콘솔 → API 및 서비스 → <b>Google Calendar API 사용 설정</b> → OAuth 동의 화면(테스트 사용자에 본인 Gmail 추가, 범위에 calendar.events) → 사용자 인증 정보 → <b>OAuth 클라이언트 ID(웹 애플리케이션)</b>.<br />
                <b>'승인된 리디렉션 URI'</b>에 <b class="num" style="color:var(--navy)">{{ REDIRECT_URI }}</b> 을 넣어 주세요. ID는 이 브라우저에만 저장돼요.
              </span>
            </div>
            <div v-else class="row note" style="gap:8px;font-size:11px;color:var(--sub)">
              <span class="ellipsis" style="flex:1;min-width:0">클라이언트 ID {{ clientId.slice(0, 14) }}… · 리디렉션 URI {{ REDIRECT_URI }}</span>
              <button type="button" style="color:var(--primary);font-weight:700;flex-shrink:0" @click="changeClient">변경</button>
            </div>
          </template>
          <!-- 카카오: 키는 서버 설정 -->
          <div v-else-if="!c.link.configured()" class="note warn">
            <b>서버에 카카오 로그인 키가 없어요.</b> <code>backend/application-local.yml</code> 의 <code>kakao-login-rest-key</code>(REST API 키)와 <code>kakao-login-client-secret</code>(클라이언트 시크릿 코드)를 채우고 백엔드를 다시 켜 주세요.
            카카오 디벨로퍼스의 리다이렉트 URI 는 <b class="num" style="color:var(--navy)">{{ REDIRECT_URI }}</b> 이에요.
          </div>
          <div v-else class="note" style="font-size:11px;color:var(--sub)">리다이렉트 URI {{ REDIRECT_URI }} · 권한 심사 전에는 카카오 앱 멤버 계정만 쓸 수 있어요</div>

          <div v-if="S(c).error" class="row note warn" style="gap:8px;align-items:flex-start"><Icon name="warn" /><span style="flex:1">{{ S(c).error }}</span></div>
          <span v-if="c.link.connected.value && S(c).events.length" style="font-size:11px;color:var(--cap);line-height:1.5">앞으로 2주 일정을 읽었어요{{ S(c).allDaySkipped ? ` · 시간이 없는 종일 일정 ${S(c).allDaySkipped}개는 뺐어요` : '' }}. 로그인은 {{ c.hours }} 유지되고, 그 뒤 새로 불러올 때 {{ c.who }} 창이 잠깐 떠요.</span>
        </div>

        <!-- 가져올 일정 -->
        <template v-if="c.link.connected.value && S(c).events.length">
          <div class="row" style="justify-content:space-between;padding:4px 2px 0">
            <span style="font-size:13px;font-weight:800">{{ c.name }}에서 가져올 일정 <span style="font-weight:400;color:var(--sub)">· {{ pickedCount(c) }}/{{ pickable(c).length }}</span></span>
            <span class="row" style="gap:10px;font-size:12px;font-weight:700;color:var(--primary)">
              <button type="button" @click="toggleAll(c, true)">모두 선택</button><button type="button" style="color:var(--sub)" @click="toggleAll(c, false)">해제</button>
            </span>
          </div>
          <div class="card" style="padding:0;gap:0;overflow:hidden">
            <button v-for="e in S(c).events" :key="e.id" type="button" class="row evrow" :class="{ done: imported(c).has(e.id) }" :disabled="imported(c).has(e.id)" @click="e.picked = !e.picked">
              <Checkbox v-if="!imported(c).has(e.id)" :on="e.picked" />
              <span v-else class="donechk"><Icon name="check" color="#3CA370" /></span>
              <span class="col" style="flex:1;min-width:0;gap:2px">
                <span class="row" style="gap:6px"><span class="ellipsis" style="font-size:14px;font-weight:700">{{ e.title }}</span><Pill v-if="e.repeat" bg="#DCE3F0" color="#4472B8" pill-style="padding:1px 6px;font-size:10px">반복</Pill></span>
                <span class="num" style="font-size:12px;color:var(--sub)">{{ dateLabel(e.date) }} {{ e.time }}{{ e.loc ? ' · ' + e.loc : '' }}</span>
                <span v-if="imported(c).has(e.id)" style="font-size:11px;color:#3CA370">이미 스케줄러에 있는 일정이에요</span>
                <span v-else-if="e.note" style="font-size:11px;color:var(--cap)">{{ e.note }}</span>
              </span>
            </button>
          </div>
          <button type="button" class="btn p" style="height:50px;border-radius:14px" :disabled="!pickedCount(c) || S(c).importing" @click="importPicked(c)">
            {{ S(c).importing ? '가져오는 중…' : `선택한 ${pickedCount(c)}개 가져오기` }}
          </button>
          <p style="font-size:12px;color:var(--cap);line-height:1.5;margin:0 4px">가져온 일정은 캘린더의 시각을 <b>출발 시각</b>으로, 장소를 <b>도착지</b>로 둬요. 일정을 열어 출발지와 경로를 고르면 지도에 표시돼요.</p>
        </template>
        <!-- 이번에 아직 읽지 않았으면 "일정 없음"이 아니라 다시 불러오라고 안내 (토큰은 새로고침하면 사라짐) -->
        <div v-else-if="c.link.connected.value && !S(c).syncedAt && !S(c).busy" class="card" style="font-size:13px;color:var(--sub);line-height:1.5">
          {{ c.who }} 로그인은 {{ c.hours }}이 지나거나 새로고침하면 끊겨요. 위의 <b>일정 불러오기</b>를 누르면 {{ c.who }} 로그인을 거쳐 앞으로 2주 일정을 다시 읽어 와요.
        </div>
        <div v-else-if="c.link.connected.value && !S(c).busy" class="card" style="font-size:13px;color:var(--sub);line-height:1.5">
          앞으로 2주 안에 시간이 정해진 일정이 없어요.{{ S(c).allDaySkipped ? ` 시간이 없는 종일 일정 ${S(c).allDaySkipped}개는 가져올 수 없어 뺐어요.` : '' }}{{ c.link === google ? ' 기본 캘린더의 일정만 읽어요.' : '' }}
        </div>
      </template>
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
