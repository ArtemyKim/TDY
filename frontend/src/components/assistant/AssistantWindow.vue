<!-- 챗봇(TDY 교통 도우미) — 지도 스테이지 우측 하단 아이콘 + 떠 있는 창 (화면 구성안 Main·Guide 보드)
     · 버튼형 대화: 대분류 → 소분류/기능 안내 → 화면 이동. 머리줄 메뉴(지난 대화는 두고 첫 화면 메뉴를 다시 띄움), 창을 닫으면 대화 초기화
     · 입력창은 1단계에서 키워드 규칙(assistant/intent.js)으로 후보를 찾는다. 외부 API 호출 없음 (기능 안내만 /api/assistant/faq)
     · 버스·정류장 조회(2-1): 버스 번호·정류장 이름을 한 카드에서 입력(칸마다 자동완성, 하나만도 됨) → 둘 다면 바로 도착 카드
       (방면이 여럿이면 고르기), 하나만이면 정류장/노선 → 도착 카드.
       AI 가 정류장 이름과 노선 번호를 같이 뽑으면 그 정류장을 지나는 그 번호만 찾아 바로 도착 카드(방면이 여럿이면 고르기). 검색·목록은 DB, 도착은 고른 노선 1개만 실시간
     · 이례상황(2-2): 입력 키워드·기능 안내 버튼 → 오늘 이례상황(DB). 장소 단어가 있으면 관련된 것만
     · 경로 찾기(2-3): 출발·도착 칸에 입력하면 바로 아래 자동완성 → 고르고 [경로 찾기] → 챗봇 안에서만 요약.
       좌측 길찾기는 [경로 검색]을 눌렀을 때만 이 결과로 바뀐다. 비로그인도 가능
     · 루틴 브리핑(3단계): 로그인 필요. 루틴 고르기(1개면 바로) → 출발 시각·노선을 간단히 요약
     · AI(4단계): 문장은 AI(로컬 Ollama)가 먼저 기능·이름을 골라 위 흐름으로 보낸다(경로는 입력 카드에 채우기만). 한 낱말·AI 모름·실패는 키워드 규칙 -->
<script setup>
import { nextTick, ref, watch } from 'vue'
import { useRouter, useRoute } from 'vue-router'
import RouteBadge from '@/components/common/RouteBadge.vue'
import { useAssistantStore, routineOff, busNo } from '@/stores/assistant'
import { useAuthStore } from '@/stores/auth'
import { CATEGORIES, FEATURE_ACTIONS, EXAMPLES } from '@/assistant/flows'
import { matchIntent, greetingOf } from '@/assistant/intent'
import { etaText, nextText, whereText, isArriving } from '@/utils/format'
import { incidentColor } from '@/utils/incidents'

const store = useAssistantStore()
const auth = useAuthStore()
const router = useRouter()
const route = useRoute()
const text = ref('')
const body = ref(null)

/** 대분류 카드 아이콘 (화면 구성안 SVG 그대로) */
const CAT_ICONS = {
  route: '<circle cx="6" cy="18" r="2"/><circle cx="18" cy="6" r="2"/><path d="M8 18h6a3 3 0 0 0 0-6h-4a3 3 0 0 1 0-6h6"/>',
  bus: '<rect x="5" y="3" width="14" height="15" rx="3"/><path d="M5 11h14M8 21v-3M16 21v-3"/>',
  briefing: '<circle cx="12" cy="12" r="8"/><path d="M12 8v4l3 2"/>',
  guide: '<circle cx="12" cy="12" r="8"/><path d="M12 11v5M12 8h.01"/>',
}

const featureOf = (id) => store.features?.find((f) => f.id === id)

function pickCategory(c) {
  openTarget(c.title, c, '')
}

/** 노선의 정류장 목록 (전부, 이름을 입력하면 거름) — 길면 목록 칸 안에서 스크롤 */
function filteredStops(t) {
  const f = (t.filter || '').replace(/\s/g, '')
  return f ? t.stops.filter((s) => (s.name || '').replace(/\s/g, '').includes(f)) : t.stops
}

/** ISO 시각 → "16:58" */
function hhmm(iso) {
  return iso ? new Date(iso).toLocaleTimeString('ko-KR', { hour: '2-digit', minute: '2-digit', hour12: false }) : ''
}

/** 후보 하나로 이동. 이례상황은 불러와야 해서 따로 (원래 입력 text 에서 장소 단어를 뽑는다) */
function openTarget(user, target, text) {
  if (target.screen === 'incidents') store.showIncidents(user, text)
  else if (target.screen === 'routeStart') store.startRoute(user)
  else if (target.screen === 'briefing') store.startBriefing(user)
  else if (target.screen === 'busSearch') store.startBusSearch(user)
  else store.go(user, target.screen, { id: target.id })
}

/** 루틴 고르기 목록의 보조 문구: "탑승 08:10 · 꺼짐" */
const OFF_TEXT = { disabled: '꺼짐', rest: '오늘 쉬는 요일' }
function routineSub(r) {
  return [`탑승 ${(r.boardTime || '').slice(0, 5)}`, OFF_TEXT[routineOff(r)]].filter(Boolean).join(' · ')
}

/** 브리핑·도착 카드 [이례상황 n건] → 챗봇 안 이례상황 목록. 카드를 만들 때 받은 내용으로 보여 준다 (추가 호출 없음) */
function showImpactIncidents(t) {
  const items = t.incidents.map((i) => ({ id: i.incidentId, kind: i.kind, kindLabel: i.kindLabel, title: i.title }))
  store.go(`이례상황 ${items.length}건`, 'incidents', { words: [], items, all: items, direct: true })
}

// 로그인 안내에서 로그인하고 돌아오면 그 자리에서 바로 브리핑 (메뉴로 돌아가 다시 누르지 않게)
watch(() => auth.isLoggedIn, (on) => {
  const last = store.log[store.log.length - 1]
  if (!on || last?.screen !== 'briefingLogin') return
  store.back()
  store.startBriefing(last.user)
})

/** 내 위치에서 출발 */
const ME = { name: '내 위치', type: 'ME' }

/** 출발·도착 칸 입력: 고른 장소를 지우고, 입력을 0.3초 멈추면 바로 아래 자동완성 후보를 찾는다 */
const suggestTimers = {}
function onPlaceInput(t, side, v, input) {
  t[side === 'origin' ? 'oq' : 'dq'] = v
  t[side] = null
  t.poi[side] = false
  clearTimeout(suggestTimers[side])
  if (!v.trim()) {
    t.sugg[side] = []
    return
  }
  suggestTimers[side] = setTimeout(() => store.suggest(t, side, v).then(() => reveal(input, input.closest('form'))), 300)
}

/** [장소로 찾기] 버튼: 장소 검색 뒤 결과가 창 안에 들게 (버튼은 사라지므로 그 칸의 입력칸 기준) */
function onPoiClick(t, side, btn) {
  const form = btn.closest('form')
  const input = form.querySelector(`input[aria-label="${side === 'origin' ? '출발지' : '도착지'}"]`)
  store.searchPlaces(t, side).then(() => reveal(input, form))
}

/** 버스·정류장 조회 카드 칸 입력 (field = route | stop): 고른 것을 지우고, 0.3초 멈추면 바로 아래 자동완성 (DB 전용) */
const busTimers = {}
function onBusInput(t, field, v, input) {
  t[field === 'route' ? 'nq' : 'sq'] = v
  t[field] = null
  clearTimeout(busTimers[field])
  if (!v.trim()) {
    t.sugg[field] = []
    return
  }
  busTimers[field] = setTimeout(() => store.suggestBus(t, field, v).then(() => reveal(input, input.closest('form'))), 300)
}

/** 노선의 정류장 거르기 칸 입력: 걸러진 목록(말풍선 바로 아래)이 보이게 */
function onStopFilter(t, input) {
  t.filter = input.value
  reveal(input, input.closest('.bub-bot')?.nextElementSibling)
}

/** 입력 중 결과(자동완성·정류장 거르기)가 바뀌면 결과가 창 안에 보이게 아래로 내린다. 입력칸은 창 위로 넘어가지 않게 */
async function reveal(input, target) {
  await nextTick()
  const box = body.value
  if (!box || !input || !target) return
  const b = box.getBoundingClientRect()
  const over = target.getBoundingClientRect().bottom - b.bottom + 8
  if (over > 0) box.scrollTop += Math.min(over, input.getBoundingClientRect().top - b.top - 8)
}

/** 경로 찾기 입력 카드 제출: 출발(또는 내 위치)과 도착을 자동완성에서 골랐을 때만 찾는다 */
const routeReady = (t) => !!t.dest && (t.useMe || !!t.origin)
function submitRoute(t) {
  if (!routeReady(t)) return
  store.findRoute(t.useMe ? ME : t.origin, t.dest)
}

/** [경로 검색]: 이때만 좌측 길찾기에 챗봇 결과를 넘기고 결과 화면으로 */
function showInDirections(t) {
  store.showInDirections(t)
  router.push('/transit')
}

/** 분 → "45분" / "1시간 5분" */
function minText(m) {
  return m >= 60 ? `${Math.floor(m / 60)}시간${m % 60 ? ` ${m % 60}분` : ''}` : `${m}분`
}


/** AI 결과 → 기존 흐름. 경로는 입력 카드에 채워 사용자가 확인하고 누른다. 모름이면 false (키워드 규칙으로) */
function openIntent(user, ai) {
  if (ai.type === 'route') store.startRoute(user, ai.from || '', ai.to || '')
  else if (ai.type === 'bus') store.busIntent(ai, user)
  else if (ai.type === 'incident') store.showIncidents(user, ai.place || '')
  else if (ai.type === 'briefing') store.startBriefing(user)
  else if (ai.type === 'guide') store.go(user, 'guide')
  else return false
  return true
}

/** 입력·예시 질문: 인사는 바로 대답, 문장은 AI 먼저 (한 낱말은 키워드 규칙만). AI 가 모름·실패면 키워드 규칙:
 *  후보 0개 → 못 알아들음, 1개 → 바로 이동, 여러 개 → 버튼으로 고르게.
 *  AI 가 답했는데 모름이면 바로 옮기지 않고 "잘 이해하지 못했어요" + 후보 버튼만 (AI 가 꺼져 있을 때만 1개 바로 이동) */
async function ask(q) {
  const s = q.trim()
  if (!s || store.thinking) return
  text.value = ''
  const greet = greetingOf(s)
  if (greet) return store.go(s, greet) // hello | thanks
  const ai = /\s/.test(s) ? await store.understand(s) : null
  if (!store.open) return // 생각하는 동안 창을 닫았으면 버린다
  if (ai && openIntent(s, ai)) return
  const found = matchIntent(s)
  if (found.length === 0) store.go(s, 'unknown')
  else if (found.length === 1 && !ai) openTarget(s, found[0], s)
  else store.go(s, 'candidates', { candidates: found, unsure: !!ai })
}

/** 기능 안내 버튼: to 는 화면 이동, action 은 챗봇 안 동작 */
function runAction(a) {
  if (a.to) router.push(a.to)
  else if (a.action === 'incidents') store.showIncidents(a.label, '', true)
}

/** 이례상황 지도 화면으로. 그 화면(IncidentMapView)은 처음 열릴 때만 이례상황을 읽어서,
 *  이미 열려 있으면 다른 번호로 가도 화면이 재사용돼 바뀌지 않는다 → 검색 화면으로 한 번 빠져나갔다가 연다 (팀 화면은 수정하지 않음) */
async function openIncidentMap(id) {
  const to = `/transit/incident/${id}`
  if (route.path === to) return
  if (route.name === 'incident-map') await router.replace('/')
  router.push(to)
}

/** 이례상황 목록은 앞쪽 5개만 (나머지는 지도에서) */
const MAX_INCIDENTS = 5

/** 목록을 바로 보여 줄지: 버튼으로 연 경우(direct) 또는 장소 관련 이례상황이 있을 때. 그 밖에는 [오늘 전체 보기]를 먼저 */
function showIncidentList(t) {
  return t.direct || (t.words.length > 0 && t.items.length > 0)
}

// 새 답(턴)이 생기면 그 답을 부른 내 말풍선을 창 맨 위에 맞춘다 → 답의 시작과 선택 버튼이 최대한 보이게.
// (답이 짧으면 끝까지 내려가 맨 아래와 같다.) 기능 안내는 문구(faq)를 받은 뒤에 목록이 그려지므로, 받기가 끝났을 때 한 번 더 맞춘다.
// 불러오는 중·생각하는 중 표시만 뜰 때와 말풍선이 없는 턴은 맨 아래로
watch(() => [store.log.length, store.busy, store.thinking, store.faqLoading], async ([len, , , faqLoading], [prevLen, , , wasFaqLoading]) => {
  await nextTick()
  const el = body.value
  if (!el) return
  const start = len > prevLen || (wasFaqLoading && !faqLoading) ? el.querySelector(`[data-turn="${len - 1}"]`) : null
  el.scrollTop = start ? start.getBoundingClientRect().top - el.getBoundingClientRect().top + el.scrollTop - 8 : el.scrollHeight
})
</script>

<template>
  <button type="button" class="as-fab" :aria-label="store.open ? '교통 도우미 닫기' : '교통 도우미 열기'" :aria-expanded="store.open" @click="store.toggle()">
    <svg v-if="store.open" width="24" height="24" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round" aria-hidden="true"><path d="M6 6l12 12M18 6L6 18" /></svg>
    <img v-else src="/brand/assistant-bell.png" alt="" width="32" height="32" />
  </button>

  <section v-if="store.open" class="as-win" aria-label="교통 도우미">
    <header class="as-head">
      <img src="/brand/assistant-bell.png" alt="" width="34" height="34" />
      <div class="as-title">
        <b>TDY 교통 도우미</b>
        <span>정류장 메신저와는 다른 안내 도우미예요</span>
      </div>
      <!-- 머리줄 오른쪽: 메뉴 다시 띄우기 (대화 지우기는 창 닫기로) -->
      <div class="as-tools">
        <button type="button" class="as-tool" title="처음으로" aria-label="처음으로" @click="store.menu()">
          <svg width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M3.5 11.5L12 4l8.5 7.5" /><path d="M6 10v10h4.5v-5.5h3V20H18V10" /></svg>
        </button>
      </div>
    </header>

    <div ref="body" class="as-body">
      <template v-for="(t, i) in store.log" :key="i">
        <div v-if="t.user" class="bub-me" :data-turn="i">{{ t.user }}</div>

        <!-- 첫 화면 · 못 알아들었을 때 · 인사(안녕): 대분류 카드 -->
        <template v-if="t.screen === 'home' || t.screen === 'unknown' || t.screen === 'hello'">
          <div v-if="i > 0 && t.screen === 'home'" class="menu-div" role="separator"><span>메뉴</span></div>
          <div class="bub-bot">
            <template v-if="t.screen === 'home'">무엇을 도와드릴까요?<br />아래에서 고르거나 직접 물어보세요.</template>
            <template v-else-if="t.screen === 'hello'">안녕하세요! 무엇을 도와드릴까요?<br />아래에서 고르거나 직접 물어보세요.</template>
            <template v-else>아직 이해하지 못했어요.<br />아래에서 골라 주세요.</template>
          </div>
          <div class="cats">
            <button v-for="c in CATEGORIES" :key="c.id" type="button" class="cat" @click="pickCategory(c)">
              <svg width="22" height="22" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true" v-html="CAT_ICONS[c.id]"></svg>
              <b>{{ c.title }}</b><span>{{ c.desc }}</span>
            </button>
          </div>
        </template>

        <!-- 기능 목록 · 기능 상세 (문구는 서버 faq.json) -->
        <template v-else-if="t.screen === 'guide' || t.screen === 'feature'">
          <div v-if="store.faqLoading" class="bub-bot">불러오는 중…</div>
          <div v-else-if="store.faqError" class="bub-bot">
            기능 안내를 불러오지 못했어요.
            <button type="button" class="act ghost retry" @click="store.loadFaq()">다시 시도</button>
          </div>
          <template v-else-if="store.features && t.screen === 'guide'">
            <div class="bub-bot">어떤 기능이 궁금하세요?</div>
            <div class="list">
              <button v-for="f in store.features" :key="f.id" type="button" class="item" @click="store.go(f.title, 'feature', { id: f.id })">{{ f.title }}</button>
            </div>
          </template>
          <article v-else-if="featureOf(t.id)" class="card">
            <b>{{ featureOf(t.id).title }}</b>
            <p>{{ featureOf(t.id).description }}</p>
            <div v-if="featureOf(t.id).howTo" class="howto">
              <b>이용 방법</b>
              <ol><li v-for="h in featureOf(t.id).howTo" :key="h">{{ h }}</li></ol>
            </div>
            <div v-if="featureOf(t.id).status" class="status"><b>현재 상태</b><span>{{ featureOf(t.id).status }}</span></div>
          </article>
          <div v-if="featureOf(t.id) && FEATURE_ACTIONS[t.id]?.length" class="acts">
            <button v-for="(a, k) in FEATURE_ACTIONS[t.id]" :key="a.label" type="button" class="act" :class="{ ghost: k > 0 }" @click="runAction(a)">{{ a.label }}</button>
          </div>
        </template>

        <!-- 입력이 여러 후보에 걸림: 사용자가 고른다 -->
        <template v-else-if="t.screen === 'candidates'">
          <div class="bub-bot">{{ t.unsure ? '잘 이해하지 못했어요. 혹시 이걸 찾으셨나요?' : '어떤 걸 찾으세요?' }}</div>
          <div class="list">
            <button v-for="c in t.candidates" :key="c.label" type="button" class="item" @click="openTarget(c.label, c, t.user)">{{ c.label }}</button>
          </div>
        </template>

        <!-- 버스·정류장 조회: 말풍선 안 검색칸 (아래 입력창은 키워드 연결용이라 따로 둔다) -->
        <div v-else-if="t.screen === 'busSearch'" class="bub-bot wide">
          버스 번호와 정류장 이름을 입력해 주세요. 하나만 입력해도 돼요.
          <form class="route-form bus-form" @submit.prevent="(t.nq.trim() || t.sq.trim()) && store.findBus(t)">
            <template v-for="field in ['route', 'stop']" :key="field">
              <div class="rf-row">
                <span class="rf-label">{{ field === 'route' ? '버스' : '정류장' }}</span>
                <input :value="field === 'route' ? t.nq : t.sq" type="text" autocomplete="off" class="mini-input" :class="{ picked: t[field] }"
                  :placeholder="field === 'route' ? '예: 1004' : '예: 조리미입구'" :aria-label="field === 'route' ? '버스 번호' : '정류장 이름'"
                  @input="onBusInput(t, field, $event.target.value, $event.target)" />
              </div>
              <!-- 자동완성: 칸 바로 아래 (DB, 최대 5개). null = 못 찾음 -->
              <p v-if="t.sugg[field] === null" class="rf-none">찾지 못했어요. 다른 {{ field === 'route' ? '번호' : '이름' }}로 입력해 주세요.</p>
              <div v-else-if="t.sugg[field].length" class="list rf-sugg">
                <template v-if="field === 'route'">
                  <button v-for="r in t.sugg.route" :key="r.routeId" type="button" class="item row-item" @click="store.pickBusSuggestion(t, 'route', r)">
                    <RouteBadge :route="r" :size="12" /><span class="ellip">{{ r.origin }} → {{ r.destination }}</span>
                  </button>
                </template>
                <template v-else>
                  <button v-for="st in t.sugg.stop" :key="st.stopId" type="button" class="item" @click="store.pickBusSuggestion(t, 'stop', st)">
                    {{ st.name }}<small class="sub">{{ [st.stopNumber, st.direction && st.direction + ' 방면'].filter(Boolean).join(' · ') }}</small>
                  </button>
                </template>
              </div>
            </template>
            <button type="submit" class="act" :disabled="store.busy || !(t.nq.trim() || t.sq.trim())">도착 정보 보기</button>
          </form>
        </div>

        <!-- 검색 결과: 정류장·노선 각 최대 5개 -->
        <template v-else-if="t.screen === 'busResults'">
          <div v-if="!t.stops.length && !t.routes.length" class="bub-bot">
            찾지 못했어요. 다른 이름으로 다시 찾거나 검색 화면에서 찾아 주세요.
            <div class="acts gap"><button type="button" class="act ghost" @click="router.push('/')">검색 화면으로</button></div>
          </div>
          <template v-else>
            <div class="bub-bot">{{ t.missedAt ? `${t.missedAt.place}을(를) 지나는 ${busNo(t.missedAt.number)} 노선을 찾지 못했어요. ${busNo(t.missedAt.number)} 노선을 보여 드릴게요.` : t.retried ? `‘${t.retried}’(으)로 찾은 결과입니다.` : '어느 것을 볼까요?' }}</div>
            <div v-if="t.stops.length" class="list">
              <span class="label">정류장</span>
              <button v-for="s in t.stops" :key="s.stopId" type="button" class="item" @click="store.pickStop(s)">
                {{ s.name }}<small class="sub">{{ [s.stopNumber, s.direction && s.direction + ' 방면'].filter(Boolean).join(' · ') }}</small>
              </button>
            </div>
            <div v-if="t.routes.length" class="list">
              <span class="label">노선</span>
              <button v-for="r in t.routes" :key="r.routeId" type="button" class="item row-item" @click="store.pickRoute(r)">
                <RouteBadge :route="r" :size="12" /><span class="ellip">{{ r.origin }} → {{ r.destination }}</span>
              </button>
            </div>
          </template>
        </template>

        <!-- 정류장 이름 + 노선 번호: 그 정류장을 지나는 그 노선만. 같은 이름 정류장(방면)이 여럿이면 고르기 -->
        <template v-else-if="t.screen === 'busAt'">
          <div class="bub-bot">{{ t.place }}에서 타는 {{ busNo(t.number) }}이에요. 어느 쪽 정류장인가요?</div>
          <div class="list">
            <button v-for="(p, k) in t.pairs" :key="k" type="button" class="item row-item" @click="store.pickArrival(p.route, p.stop)">
              <RouteBadge :route="p.route" :size="12" /><span class="ellip">{{ p.stop.name }} · {{ p.stop.direction ? `${p.stop.direction} 방면` : p.stop.stopNumber }}</span>
            </button>
          </div>
        </template>

        <!-- 정류장을 지나는 노선 -->
        <template v-else-if="t.screen === 'stopRoutes'">
          <div class="bub-bot">{{ t.routes.length ? `${t.stop.name}에서 탈 노선을 골라 주세요.` : '이 정류장을 지나는 노선 정보가 없어요.' }}</div>
          <div v-if="t.routes.length" class="list">
            <button v-for="r in t.routes" :key="r.routeId" type="button" class="item row-item" @click="store.pickArrival(r, t.stop)">
              <RouteBadge :route="r" :size="12" /><span class="ellip">{{ r.destination }} 방면</span>
            </button>
          </div>
        </template>

        <!-- 노선의 정류장: 이름으로 걸러 고르기 -->
        <template v-else-if="t.screen === 'routeStops'">
          <div class="bub-bot wide">
            {{ busNo(t.route.number) }}, 어느 정류장에서 타세요?
            <input :value="t.filter" class="mini-input" @input="onStopFilter(t, $event.target)" type="text" placeholder="정류장 이름으로 찾기" aria-label="정류장 이름으로 찾기" />
          </div>
          <div class="list scroll-list">
            <button v-for="s in filteredStops(t)" :key="s.stopId + '-' + s.seq" type="button" class="item" @click="store.pickArrival(t.route, s)">
              {{ s.name }}<small class="sub">{{ [s.stopNumber, s.direction].filter(Boolean).join(' · ') }}</small>
            </button>
            <span v-if="!filteredStops(t).length" class="label">{{ (t.filter || '').trim() ? `${t.route.number}은(는) ‘${t.filter.trim()}’을(를) 지나지 않아요. 다른 이름으로 찾아 보세요.` : '정류장 정보가 없어요' }}</span>
          </div>
        </template>

        <!-- 도착 카드: 실시간과 AI 예측을 나눠 보여 준다. 자동 갱신 없음 (머리줄 ↻ 로만). 화면 이동 버튼은 카드 밖 -->
        <template v-else-if="t.screen === 'arrival'">
          <article class="card">
            <div class="row-item">
              <RouteBadge :route="t.data.arrival" :size="12" /><b>{{ t.data.stopName }}</b>
              <span class="sub head-time">
                {{ hhmm(t.data.updatedAt) }} 기준
                <button type="button" class="refresh" aria-label="새로고침" :disabled="store.busy" @click="store.refreshArrival(t)">
                  <svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M20 12a8 8 0 1 1-2.34-5.66M20 4v5h-5" /></svg>
                </button>
              </span>
            </div>
            <template v-if="isArriving(t.data.arrival)">
              <p class="eta">{{ etaText(t.data.arrival.arrivalSec) }}{{ t.data.arrival.arrivalSec >= 60 ? ' 후 도착' : '' }}<small class="sub">{{ whereText(t.data.arrival) }}</small></p>
              <p v-if="t.data.arrival.typeGroup === 'EXPRESS'" class="seat">
                <span>실시간 잔여 <b>{{ t.data.arrival.remainSeat ?? '–' }}</b>석</span>
                <span>AI 예측 <b>{{ t.data.arrival.predictedSeat ?? '–' }}</b>석</span>
                <em v-if="t.data.arrival.warn" class="warn">만석 임박</em>
              </p>
              <p v-else class="seat"><span>혼잡도 <b>{{ t.data.arrival.congestion || '정보 없음' }}</b></span></p>
              <p v-if="t.data.arrival.nextArrivalSec != null" class="sub">{{ nextText(t.data.arrival.nextArrivalSec) }}</p>
            </template>
            <p v-else>{{ t.data.arrival.status === 'DEPOT' ? '차고지에서 출발을 기다리고 있어요.' : t.data.arrival.status === 'CALL_FAILED' ? '도착 정보를 불러오지 못했어요 (호출 실패).' : t.data.arrival.status === 'NO_INFO' ? '이 노선의 도착 정보가 없어요.' : '지금 이 정류장으로 오는 차가 없어요.' }}</p>
            <div v-if="t.incidents?.length" class="acts"><button type="button" class="act ghost sm" @click="showImpactIncidents(t)">이례상황 {{ t.incidents.length }}건</button></div>
            <p v-if="t.data.stale || t.error" class="sub">{{ [t.data.stale && '최신 정보가 아닐 수 있어요', t.error].filter(Boolean).join(' · ') }}</p>
          </article>
          <div class="acts"><button type="button" class="act ghost" @click="router.push(`/stops/${t.data.stopId}`)">정류장 상세로</button></div>
        </template>

        <!-- 오늘 이례상황 (DB): 장소 관련 것이 있으면 그것만 바로, 그 밖에는 건수만 알리고 [오늘 전체 보기]를 먼저 (버튼으로 연 경우 direct 는 바로 목록) -->
        <template v-else-if="t.screen === 'incidents'">
          <div class="bub-bot">
            <template v-if="!t.all.length">오늘 등록된 이례상황이 없어요.</template>
            <template v-else-if="t.words.length && t.items.length">오늘 ‘{{ t.words.join(' ') }}’ 관련 이례상황 {{ t.items.length }}건이에요.</template>
            <template v-else-if="t.direct">오늘 이례상황 {{ t.items.length }}건이에요.</template>
            <template v-else-if="t.words.length">‘{{ t.words.join(' ') }}’ 관련 이례상황은 없어요.</template>
            <template v-else>오늘 이례상황이 {{ t.all.length }}건 있어요.</template>
            <div v-if="!showIncidentList(t) && t.all.length" class="acts gap">
              <button type="button" class="act ghost" @click="store.go('오늘 전체 보기', 'incidents', { words: [], items: t.all, all: t.all, direct: true })">오늘 전체 보기 ({{ t.all.length }}건)</button>
            </div>
          </div>
          <!-- 이례상황은 자세히 풀지 않고 버튼(종류 + 제목)으로. 누르면 이례상황 지도 -->
          <div v-if="showIncidentList(t) && t.items.length" class="list">
            <button v-for="i in t.items.slice(0, MAX_INCIDENTS)" :key="i.id" type="button" class="item row-item" @click="openIncidentMap(i.id)">
              <span class="kind" :style="{ background: incidentColor(i.kind) }">{{ i.kindLabel }}</span><span class="ellip">{{ i.title }}</span>
            </button>
            <span class="label">누르면 지도에서 볼 수 있어요.<template v-if="t.items.length > MAX_INCIDENTS"> 외 {{ t.items.length - MAX_INCIDENTS }}건은 지도에서 확인해 주세요.</template></span>
          </div>
        </template>

        <!-- 경로 찾기: 출발지·도착지를 한 카드에서 같이 입력 (출발지는 내 위치도) -->
        <div v-else-if="t.screen === 'routeInput'" class="bub-bot wide">
          출발지와 도착지를 입력하고 아래 목록에서 골라 주세요.
          <form class="route-form" @submit.prevent="submitRoute(t)">
            <template v-for="side in ['origin', 'dest']" :key="side">
              <div class="rf-row">
                <span class="rf-label">{{ side === 'origin' ? '출발' : '도착' }}</span>
                <span v-if="side === 'origin' && t.useMe" class="rf-me">내 위치</span>
                <input v-else :value="side === 'origin' ? t.oq : t.dq" type="text" autocomplete="off" class="mini-input" :class="{ picked: t[side] }"
                  :placeholder="side === 'origin' ? '예: 광화문' : '예: 강남역'" :aria-label="side === 'origin' ? '출발지' : '도착지'"
                  @input="onPlaceInput(t, side, $event.target.value, $event.target)" />
                <button v-if="side === 'origin'" type="button" class="act ghost sm" @click="t.useMe = !t.useMe">{{ t.useMe ? '직접 입력' : '내 위치' }}</button>
              </div>
              <!-- 자동완성: 칸 바로 아래 (역·정류장 DB). 건물·가게는 [장소로 찾기]를 누를 때만. null = 못 찾음 -->
              <template v-if="!(side === 'origin' && t.useMe)">
                <p v-if="t.sugg[side] === null" class="rf-none">{{ t.poi[side] ? '찾지 못했어요. 다른 이름으로 입력해 주세요.' : '역·정류장에서 찾지 못했어요.' }}</p>
                <div v-else-if="t.sugg[side].length" class="list rf-sugg">
                  <button v-for="(p, k) in t.sugg[side]" :key="k" type="button" class="item" @click="store.pickSuggestion(t, side, p)">
                    {{ p.name }}<small class="sub">{{ [p.badge, p.sub].filter(Boolean).join(' · ') }}</small>
                  </button>
                </div>
                <button v-if="!t[side] && !t.poi[side] && (t.sugg[side] === null || t.sugg[side].length)" type="button" class="act ghost sm rf-poi"
                  @click="onPoiClick(t, side, $event.currentTarget)">장소로 찾기</button>
              </template>
            </template>
            <button type="submit" class="act" :disabled="store.busy || !routeReady(t)">경로 찾기</button>
          </form>
        </div>

        <!-- 경로 요약: 소요 시간 먼저, 그다음 노선·호선 -->
        <template v-else-if="t.screen === 'routeSummary'">
          <article class="card rs">
            <div class="rs-head"><b>{{ t.from }} → {{ t.to }}</b><span class="sub">경로 {{ t.total }}개</span></div>
            <p v-if="!t.items.length" class="sub">찾은 경로가 없어요.</p>
            <div v-for="(it, k) in t.items.slice(0, t.shown)" :key="k" class="rs-row">
              <b class="rs-time">{{ minText(it.totalMin) }}</b>
              <span class="rs-steps">
                <template v-for="(s, j) in it.steps" :key="j"><span v-if="j" class="rs-arrow">→</span><span class="rs-chip">{{ s }}</span></template>
                <span v-if="!it.steps.length" class="sub">도보</span>
              </span>
            </div>
            <button v-if="t.items.length > t.shown" type="button" class="rs-more" @click="t.shown = t.items.length">더보기 ({{ t.items.length - t.shown }}개)</button>
          </article>
          <div class="acts"><button type="button" class="act" @click="showInDirections(t)">경로 검색</button></div>
        </template>

        <!-- 루틴 브리핑: 비로그인 안내 -->
        <div v-else-if="t.screen === 'briefingLogin'" class="bub-bot">
          로그인하면 내 루틴을 브리핑해 드려요.
          <div class="acts gap"><button type="button" class="act" @click="router.push({ path: '/login', query: { next: route.fullPath } })">로그인</button></div>
        </div>

        <!-- 루틴 브리핑: 루틴 고르기 -->
        <template v-else-if="t.screen === 'briefingPick'">
          <div class="bub-bot">
            {{ t.routines.length ? '어떤 루틴을 볼까요?' : '등록된 루틴이 없어요.' }}
            <div v-if="!t.routines.length" class="acts gap"><button type="button" class="act ghost" @click="router.push('/routines/new')">루틴 등록하기</button></div>
          </div>
          <div v-if="t.routines.length" class="list">
            <button v-for="r in t.routines" :key="r.id" type="button" class="item" @click="store.pickBriefing(r)">
              {{ r.name }}<small class="sub">{{ routineSub(r) }}</small>
            </button>
          </div>
        </template>

        <!-- 루틴 브리핑 카드: 머리줄 오른쪽에 조회 시각 + 새로고침, 본문은 출발 시각 → 노선·호선. 실시간일 때만 좌석·도착 문구.
             화면 이동 버튼은 카드 밖에 둔다 -->
        <template v-else-if="t.screen === 'briefing'">
          <article class="card rs br">
            <div class="rs-head">
              <b>{{ t.routine.name }}</b><span class="sub">탑승 {{ (t.routine.boardTime || '').slice(0, 5) }}</span>
              <span v-if="!t.off && !t.done" class="sub head-time">
                {{ hhmm(t.updatedAt) }} 기준
                <button type="button" class="refresh" aria-label="새로고침" :disabled="store.busy" @click="store.refreshBriefing(t)">
                  <svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M20 12a8 8 0 1 1-2.34-5.66M20 4v5h-5" /></svg>
                </button>
              </span>
            </div>
            <p v-if="t.off" class="br-line">{{ t.off === 'disabled' ? '꺼져 있는 루틴이에요.' : '오늘은 쉬는 요일이에요.' }}</p>
            <template v-else>
              <!-- 탑승 시간이 지났어도 아래 주요 정보(출발 시각·노선·이례상황)는 같이 보여 준다 -->
              <p v-if="t.done" class="br-line"><b>오늘 탑승 시간이 지났어요.</b></p>
              <div class="rs-row">
                <b class="rs-time">{{ t.departBy ? `${hhmm(t.departBy)} 출발` : '출발 시각 미정' }}</b>
                <span class="rs-steps">
                  <template v-for="(s, j) in t.steps" :key="j"><span v-if="j" class="rs-arrow">→</span><span class="rs-chip">{{ s }}</span></template>
                </span>
              </div>
              <p v-if="t.seat" class="sub">{{ t.seat }}</p>
              <p v-if="t.stale || t.error" class="sub">{{ [t.stale && '최신 정보가 아닐 수 있어요', t.error].filter(Boolean).join(' · ') }}</p>
              <div v-if="t.incidents.length" class="acts"><button type="button" class="act ghost sm" @click="showImpactIncidents(t)">이례상황 {{ t.incidents.length }}건</button></div>
            </template>
          </article>
          <div class="acts"><button type="button" class="act ghost" @click="router.push('/routines')">내 루틴에서 보기</button></div>
        </template>

        <div v-else-if="t.screen === 'thanks'" class="bub-bot">천만에요. 더 궁금한 게 있으면 언제든 물어보세요.</div>

        <div v-else-if="t.screen === 'error'" class="bub-bot">불러오지 못했어요. ({{ t.message }})<br />잠시 후 다시 시도해 주세요.</div>
      </template>
      <div v-if="store.busy" class="bub-bot">불러오는 중…</div>
      <template v-if="store.thinking">
        <div class="bub-me">{{ store.thinking }}</div>
        <div class="bub-bot">생각하는 중…</div>
      </template>
    </div>

    <footer class="as-foot">
      <template v-if="store.log.length === 1">
        <span class="hint">이렇게 물어볼 수도 있어요</span>
        <div class="chips">
          <button v-for="q in EXAMPLES" :key="q" type="button" class="chip" @click="ask(q)">{{ q }}</button>
        </div>
      </template>
      <form class="as-input" @submit.prevent="ask(text)">
        <input v-model="text" type="text" placeholder="궁금한 정보를 입력하세요." aria-label="궁금한 정보 입력" />
        <button type="submit" class="send" aria-label="보내기">
          <svg width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linejoin="round" aria-hidden="true"><path d="M4 12l16-8-6 16-2.5-5.5z" /></svg>
        </button>
      </form>
    </footer>
  </section>
</template>

<style scoped>
/* 아이콘: 지도 버튼 열(right 16px, 48px)과 가운데를 맞춘 56px. 창: 버튼 열 왼쪽 */
.as-fab { position: absolute; right: 12px; bottom: 24px; z-index: 7; width: 56px; height: 56px; border: 0; border-radius: 18px; background: #fff; color: var(--navy); display: flex; align-items: center; justify-content: center; box-shadow: var(--shadow-float); }
.as-fab:hover { background: var(--surf); }
.as-win { position: absolute; right: 80px; bottom: 24px; z-index: 7; width: 380px; height: 600px; max-height: calc(100% - 48px); border-radius: 20px; background: #fff; box-shadow: 0 10px 30px rgba(16,41,78,.22), 0 0 0 1px rgba(16,41,78,.08); display: flex; flex-direction: column; overflow: hidden; color: var(--navy); }
.as-head { display: flex; align-items: center; gap: 10px; padding: 14px 12px 12px 16px; border-bottom: 1px solid var(--line2); }
.as-head img { flex-shrink: 0; }
.as-title { flex: 1; display: flex; flex-direction: column; line-height: 1.25; }
.as-title b { font-size: 15px; }
.as-title span { font-size: 11px; color: var(--sub); }
.as-tools { display: flex; gap: 4px; }
.as-tool { width: 36px; height: 36px; border: 0; border-radius: 10px; background: var(--surf); color: var(--navy); display: flex; align-items: center; justify-content: center; }
.as-tool:hover { color: var(--primary); }
.as-body { flex: 1; overflow: auto; padding: 16px; background: var(--surf); display: flex; flex-direction: column; gap: 10px; }
.bub-bot { align-self: flex-start; max-width: 85%; padding: 10px 12px; border-radius: 4px 14px 14px 14px; background: #fff; box-shadow: var(--shadow-card); font-size: 14px; line-height: 1.5; color: var(--body); }
.bub-me { align-self: flex-end; max-width: 85%; padding: 8px 12px; border-radius: 14px 4px 14px 14px; background: var(--primary); color: #fff; font-size: 13px; font-weight: 500; }
.cats { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 8px; }
.cat { text-align: left; border: 1px solid var(--line2); border-radius: 14px; background: #fff; padding: 12px; display: flex; flex-direction: column; gap: 6px; color: var(--navy); }
.cat svg { color: var(--primary); }
.cat b { font-size: 14px; }
.cat span { font-size: 12px; color: var(--sub); }
.list { display: flex; flex-direction: column; gap: 6px; }
.item { text-align: left; border: 1px solid var(--line2); border-radius: 12px; background: #fff; padding: 10px 12px; font-size: 14px; font-weight: 500; color: var(--navy); }
.cat:hover, .item:hover { border-color: var(--primary); }
.card { align-self: stretch; padding: 14px; border-radius: 4px 14px 14px 14px; background: #fff; box-shadow: var(--shadow-card); display: flex; flex-direction: column; gap: 10px; }
.card > b { font-size: 15px; }
.card p { margin: 0; font-size: 14px; line-height: 1.55; color: var(--body); }
.howto { display: flex; flex-direction: column; gap: 4px; font-size: 13px; color: var(--body); }
.howto ol { margin: 0; padding-left: 18px; display: flex; flex-direction: column; gap: 4px; line-height: 1.5; }
.status { display: flex; gap: 8px; align-items: flex-start; padding: 8px 10px; border-radius: 10px; background: var(--accent-soft); font-size: 12px; line-height: 1.45; color: var(--navy); }
.status b { flex-shrink: 0; }
.acts { display: flex; flex-wrap: wrap; gap: 6px; }
.act { border: 1px solid var(--primary); border-radius: 10px; background: var(--primary); color: #fff; padding: 7px 11px; font-size: 13px; font-weight: 700; }
.act.ghost { background: #fff; color: var(--primary); }
.retry { margin-top: 8px; display: block; }
/* 버스·정류장 조회 (2-1) */
.bub-bot.wide { align-self: stretch; max-width: none; display: flex; flex-direction: column; gap: 8px; }
.mini-form { display: flex; gap: 6px; }
.mini-form input, .mini-input { flex: 1; min-width: 0; height: 36px; padding: 0 10px; border: 1px solid var(--line); border-radius: 10px; font-size: 14px; outline: none; }
.mini-form input:focus, .mini-input:focus { border-color: var(--primary); }
/* 경로 찾기 입력 카드: 윗줄 출발, 아랫줄 도착 */
.route-form { display: flex; flex-direction: column; gap: 6px; }
.rf-row { display: flex; align-items: center; gap: 6px; }
.rf-label { flex-shrink: 0; width: 28px; font-size: 12px; font-weight: 700; color: var(--sub); }
.rf-sugg { margin-left: 34px; }
.bus-form .rf-label { width: 40px; }
.bus-form .rf-sugg, .bus-form .rf-none { margin-left: 46px; }
.scroll-list { flex-shrink: 0; max-height: 260px; overflow-y: auto; } /* flex-shrink: 0 — 대화 칸(세로 flex) 안에서 스크롤 목록이 0 높이로 줄어들지 않게 */
.rf-poi { align-self: flex-start; margin-left: 34px; }
.rf-none { margin-left: 34px; font-size: 12px; color: var(--sub); }
.mini-input.picked { border-color: var(--primary); background: var(--surf); }
.rf-me { flex: 1; height: 36px; display: flex; align-items: center; padding: 0 10px; border: 1px dashed var(--line); border-radius: 10px; font-size: 14px; font-weight: 600; color: var(--primary); }
.item.on { border-color: var(--primary); background: var(--surf); }
.label { font-size: 12px; font-weight: 700; color: var(--sub); }
.sub { display: block; font-size: 12px; font-weight: 400; color: var(--sub); }
.row-item { display: flex; align-items: center; gap: 8px; }
.ellip { min-width: 0; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.acts.gap { margin-top: 8px; }
.card .eta { font-size: 18px; font-weight: 700; color: var(--navy); }
.seat { display: flex; flex-wrap: wrap; align-items: center; gap: 10px; }
.warn { font-style: normal; font-size: 12px; font-weight: 700; padding: 2px 8px; border-radius: 999px; background: var(--warn-soft); color: var(--navy); }
.act:disabled { opacity: .5; }
/* 경로 요약 (2-3): 왼쪽 정렬, 소요 시간 → 노선·호선 칩 */
.rs { gap: 0; }
.rs-head { display: flex; align-items: baseline; gap: 6px; padding-bottom: 6px; }
.rs-head .sub { display: inline; }
.rs-row { display: flex; align-items: center; gap: 12px; padding: 10px 0; border-top: 1px solid var(--line2); }
.rs-time { flex-shrink: 0; min-width: 52px; font-size: 15px; color: var(--navy); }
.rs-steps { display: flex; flex-wrap: wrap; align-items: center; gap: 4px; min-width: 0; }
.rs-chip { padding: 2px 8px; border-radius: 999px; background: var(--surf); border: 1px solid var(--line2); font-size: 12px; color: var(--body); }
.rs-arrow { font-size: 11px; color: var(--sub); }
.rs-more { width: 100%; padding: 9px 0; border: 0; border-top: 1px solid var(--line2); background: none; font-size: 13px; color: var(--primary); text-align: center; cursor: pointer; }
.rs .acts { padding-top: 8px; }
/* 루틴 브리핑 (3단계): 경로 요약 카드 모양 그대로, 줄 사이만 띄운다 */
.rs .br-line { padding: 10px 0; border-top: 1px solid var(--line2); }
.rs > p.sub { padding-top: 4px; }
/* 카드 머리줄 오른쪽: 조회 시각 + ↻ 새로고침 (브리핑·도착 카드) */
.card .head-time { margin-left: auto; flex-shrink: 0; display: inline-flex; align-items: center; gap: 2px; }
.br .rs-chip { padding: 3px 10px; font-size: 13px; }
.act.sm { padding: 4px 9px; font-size: 12px; }
/* 질문·응답 한 세트 사이 간격: 세트는 사용자 말풍선(또는 [메뉴]로 다시 띄운 메뉴)에서 시작한다 */
.bub-me { margin-top: 22px; }
/* [메뉴]로 다시 띄운 메뉴 위 구분선 */
.menu-div { display: flex; align-items: center; gap: 8px; margin-top: 56px; font-size: 11px; color: var(--sub); }
.menu-div::before, .menu-div::after { content: ''; flex: 1; height: 1px; background: var(--line); }
.refresh { width: 24px; height: 24px; border: 0; border-radius: 6px; background: transparent; color: var(--sub); display: inline-flex; align-items: center; justify-content: center; }
.refresh:hover { background: var(--surf); color: var(--primary); }
.refresh:disabled { opacity: .4; }
.kind { flex-shrink: 0; padding: 2px 8px; border-radius: 999px; color: #fff; font-size: 12px; font-weight: 700; }
.as-foot { padding: 10px 12px 12px; border-top: 1px solid var(--line2); display: flex; flex-direction: column; gap: 8px; }
.hint { font-size: 11px; color: var(--sub); }
.chips { display: flex; flex-wrap: wrap; gap: 6px; }
.chip { border: 1px solid var(--line); border-radius: 999px; background: #fff; padding: 6px 10px; font-size: 12px; color: var(--body); }
.as-input { display: flex; align-items: center; gap: 8px; height: 44px; padding: 0 6px 0 12px; border: 1px solid var(--line); border-radius: 12px; }
.as-input input { flex: 1; min-width: 0; border: 0; outline: none; font-size: 14px; background: transparent; }
.send { width: 34px; height: 34px; border: 0; border-radius: 10px; background: var(--primary); color: #fff; display: flex; align-items: center; justify-content: center; }
</style>
