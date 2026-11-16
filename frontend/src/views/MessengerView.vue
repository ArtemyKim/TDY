<!-- 익명 메신저 — 정류장 반경 100m 안에서만 글쓰기, 읽기는 누구나 (API.md §12, DESIGN.md §4)
     두 가지 진입:
       /chat            내 주변 모드 — 100m 안의 정류장들이 칩으로, "전체" 는 그 정류장들의 글 모음
       /chat/:stopId    정류장 모드 — 검색·지도의 게시판 아이콘으로 들어온 경우. 100m 밖이면 읽기 전용
     실시간은 STOMP /topic/chat/all 을 구독하고 보고 있는 정류장만 걸러 보여 준다 -->
<script setup>
import { ref, computed, onMounted, onBeforeUnmount, watch, nextTick } from 'vue'
import { useRouter, useRoute } from 'vue-router'
import Icon from '@/components/common/Icon.vue'
import ChatBubble from '@/components/chat/ChatBubble.vue'
import ChatInput from '@/components/chat/ChatInput.vue'
import QuickMessages from '@/components/chat/QuickMessages.vue'
import { useChatStore } from '@/stores/chat'
import { useAuthStore } from '@/stores/auth'
import { useUiStore } from '@/stores/ui'
import { useStomp } from '@/composables/useStomp'
import { useGeolocation } from '@/composables/useGeolocation'
import { useToast } from '@/composables/useToast'
import { getStop } from '@/api/stop'
import { distanceM, distanceText } from '@/utils/geo'

const router = useRouter()
const route = useRoute()
const chat = useChatStore()
const auth = useAuthStore()
const ui = useUiStore()
const stomp = useStomp()
const geo = useGeolocation()
const { toast } = useToast()

/** 정류장 모드면 그 정류장 id, 주변 모드면 null */
const hereId = computed(() => (route.params.stopId ? String(route.params.stopId) : null))
const here = ref(null) // 정류장 모드에서 연 정류장 (Stop)
const listEl = ref(null)
const pos = ref(null) // 내 위치 { lat, lng }
const sending = ref(false)
const locating = ref(true) // 내 위치를 확인하는 중 (아직 "주변에 정류장 없음" 이라고 단정하면 안 된다)
const firstLoaded = ref(false) // 첫 조회가 끝나기 전에는 "글이 없어요" 라고 하지 않는다

const radius = computed(() => ui.config.chatRadiusM || 100)
const ttlHours = computed(() => ui.config.chatTtlHours || 24)

/** 내 위치에서 이 정류장까지 거리(m). 위치를 모르면 null */
function distTo(stop) {
  if (!pos.value || !stop || stop.lat == null) return null
  return distanceM(pos.value, { lat: stop.lat, lng: stop.lng })
}
const hereDist = computed(() => distTo(here.value))
const hereIsNear = computed(() => hereDist.value != null && hereDist.value <= radius.value)

/** 필터 칩: (정류장 모드면 그 정류장) + 100m 안 정류장들 + 전체 */
const chips = computed(() => {
  const out = []
  const seen = new Set()
  const add = (id, name, count, near) => {
    if (seen.has(String(id))) return
    seen.add(String(id))
    out.push({ id: String(id), name, count, near })
  }
  if (chat.nearStops.length) out.push({ id: 'ALL', name: '전체', count: null, near: true })
  if (hereId.value) add(hereId.value, here.value?.name || '이 정류장', chat.countOf(hereId.value), hereIsNear.value)
  chat.nearStops.forEach((s) => add(s.stopId, s.name, chat.countOf(s.stopId), true))
  return out
})
/** 현재 필터 — 정류장 모드는 그 정류장, 주변 모드는 전체가 기본 */
const filter = computed(() => chat.filter || hereId.value || 'ALL')
const filterName = computed(() => (filter.value === 'ALL' ? '내 주변 정류장' : chips.value.find((c) => c.id === filter.value)?.name || here.value?.name || '이 정류장'))

/** 글이 올라갈 정류장 — 필터가 정류장이면 그 정류장, "전체" 면 가장 가까운 정류장 */
const targetStop = computed(() => {
  if (filter.value === 'ALL') return chat.nearestStop
  const near = chat.nearStops.find((s) => String(s.stopId) === String(filter.value))
  if (near) return near
  // 정류장 모드인데 100m 밖이면 대상 없음(읽기 전용)
  if (hereId.value && String(filter.value) === hereId.value && hereIsNear.value) return here.value
  return null
})
const canWrite = computed(() => auth.isLoggedIn && !!targetStop.value)

/** 정류장별 경유 노선 (원탭 "만석이에요/줄이 길어요" 의 광역 노선 목록) — stopId → Route[] */
const routesByStop = ref({})
async function ensureRoutes(stopId) {
  if (!stopId || routesByStop.value[stopId]) return
  try {
    const s = await getStop(stopId)
    routesByStop.value = { ...routesByStop.value, [stopId]: s.routes || [] }
  } catch (e) {
    routesByStop.value = { ...routesByStop.value, [stopId]: [] }
  }
}
/** 지금 보고 있는 정류장 (글쓰기 대상이 없어도 원탭 구성·거리 표시는 이 정류장 기준) */
const shownStop = computed(() => targetStop.value || here.value || chat.nearestStop)
/** 그 정류장의 광역(EXPRESS) 노선. 비어 있으면 일반 정류장 → 원탭 2개만 */
const expressRoutes = computed(() => {
  const id = shownStop.value?.stopId
  if (!id) return []
  return (routesByStop.value[id] || []).filter((r) => r.typeGroup === 'EXPRESS' || r.isExpress)
})
watch(() => shownStop.value?.stopId, (id) => ensureRoutes(id), { immediate: true })
/** 헤더 오른쪽 거리 표시 */
const distPill = computed(() => {
  const s = targetStop.value || here.value || chat.nearestStop
  if (!s) return { name: '내 주변', text: '정류장 없음', near: false }
  const d = s.distance != null ? s.distance : distTo(s)
  // 거리를 모르면 정류장 이름 없이 "위치 확인 중"만 (칩이 길어져 제목이 밀리지 않게)
  if (d == null) return { name: '', text: '위치 확인 중', near: false }
  return { name: s.name, text: distanceText(d), near: d <= radius.value }
})

const placeholder = computed(() => {
  if (!auth.isLoggedIn) return '로그인하면 글을 쓸 수 있어요'
  if (locating.value && !targetStop.value) return '내 위치를 확인하는 중이에요…'
  if (!targetStop.value) return `정류장 ${radius.value}m 이내에서만 메시지를 작성할 수 있어요`
  return `${targetStop.value.name}에 글 남기기`
})
const note = computed(() => {
  if (!auth.isLoggedIn) return `글은 누구나 읽을 수 있어요. 쓰려면 로그인하고 정류장 ${radius.value}m 안에 있어야 해요.`
  if (!targetStop.value) return `정류장 ${radius.value}m 이내에서만 메시지를 작성할 수 있어요.`
  return `글은 내가 있는 정류장(${targetStop.value.name})에 올라가요. 익명 닉네임은 정류장마다 자동 생성돼요.`
})
/** 주변 모드인데 100m 안에 정류장이 하나도 없을 때 (위치를 아직 모르는 동안은 아니다) */
const noNearStop = computed(() => !hereId.value && !chat.nearStops.length && !chat.loading && !locating.value)

/** 목록이 거의 바닥에 있나 (위로 올려 과거 글을 읽는 중이면 따라 내려가지 않는다) */
function atBottom() {
  const el = listEl.value
  if (!el) return true
  return el.scrollHeight - el.scrollTop - el.clientHeight < 80
}
/** force=true 면 보던 위치와 상관없이 내린다 (첫 로딩, 내가 쓴 글) */
function scrollBottom(force = false) {
  if (!force && !atBottom()) return
  nextTick(() => {
    if (listEl.value) listEl.value.scrollTop = listEl.value.scrollHeight
  })
}

/**
 * 내 글 판단 — 추측하지 않는다.
 * 과거 글은 서버가 JWT 로 계산해 준 mine 을 그대로 쓰고, 지금 막 쓴 글은 서버가 작성자에게만 보내 주는
 * /user/queue/chat 사본(mine=true)으로 확인한다. 브로드캐스트(mine=false)만 오면 남의 글(왼쪽)이다.
 */
function onMineEcho(m) {
  chat.upsertMine(m, visibleIds.value)
  scrollBottom(true) // 내가 쓴 글은 항상 따라 내려간다
}

/** 현재 필터에 맞는 과거 메시지 */
async function loadForFilter(forceScroll = true) {
  if (filter.value === 'ALL') await chat.loadMessages({ stopIds: chat.nearIds })
  else await chat.loadMessages({ stopId: filter.value })
  firstLoaded.value = true
  scrollBottom(forceScroll)
}
/** 보고 있는 범위의 정류장 id 들 */
const visibleIds = computed(() => (filter.value === 'ALL' ? chat.nearIds : [String(filter.value)]))

function setFilter(id) {
  chat.filter = id
}
watch(filter, loadForFilter)

/** 전송 (일반 입력·원탭 공통) */
async function send(content) {
  const text = String(content || '').trim()
  if (!text) return
  if (!auth.isLoggedIn) return toast('로그인이 필요해요')
  const target = targetStop.value
  if (!target) return toast(`정류장 ${radius.value}m 이내에서만 메시지를 작성할 수 있어요`)
  if (!pos.value) return toast('위치를 확인하는 중이에요. 잠시 후 다시 시도해 주세요')
  if (sending.value) return // 중복 클릭 방지
  sending.value = true
  const ok = stomp.send({ stopId: target.stopId, content: text, lat: pos.value.lat, lng: pos.value.lng })
  if (!ok) toast('서버와 연결되지 않았어요. 잠시 후 다시 시도해 주세요')
  // 연타 방지: 서버 최소 간격과 맞춰 잠깐 잠근다
  setTimeout(() => { sending.value = false }, 600)
}

/**
 * 실시간 연결.
 * · 전체 토픽(남의 글, mine=false)을 받아 보고 있는 정류장만 목록에 넣는다
 * · 내가 쓴 글은 서버가 작성자에게만 보내는 사본(onMineEcho)으로 오른쪽 말풍선이 된다
 * · 끊겼다 다시 붙으면 그사이 올라온 글이 비므로 목록을 다시 받아온다
 * · 토큰은 함수로 넘겨 재연결 때마다 최신 값을 쓴다 (로그인·재로그인 반영)
 */
function connectStomp() {
  stomp.connect('/topic/chat/all', {
    token: () => auth.token,
    onMessage: (m) => {
      const before = chat.messages.length
      chat.push(m, visibleIds.value)
      if (chat.messages.length !== before) scrollBottom()
      chat.bumpCount(m.stopId, m.stopName) // 칩의 "새 글 수"는 받은 글로 바로 올린다 (서버 재조회 없이)
    },
    onError: onStompError,
    onMine: onMineEcho,
    onReconnect: () => {
      const wasAtBottom = atBottom() // 과거 글을 읽는 중이었으면 복구 후에도 내리지 않는다
      chat.loadActiveStops()
      loadForFilter(wasAtBottom) // 끊긴 동안 놓친 글 복구
    },
  })
}

function onStompError(err) {
  const msg = {
    CHAT_TOO_FAR: `정류장 ${radius.value}m 이내에서만 메시지를 작성할 수 있어요`,
    CHAT_TOO_FAST: '메시지를 너무 자주 보내고 있어요. 잠시 후 다시 시도해 주세요',
    UNAUTHORIZED: '로그인이 필요해요',
  }[err?.code] || err?.message || '전송에 실패했어요'
  toast(msg)
}

/** 위치가 바뀌면 주변 정류장(=글쓰기 가능 대상)을 다시 계산 */
let lastFetchAt = null
async function onPosition(p) {
  if (!p || p.fallback) return
  pos.value = { lat: p.lat, lng: p.lng }
  const moved = !lastFetchAt || distanceM(lastFetchAt, pos.value) > 25
  if (!moved) return
  lastFetchAt = { ...pos.value }
  const before = chat.nearIds.join(',')
  await chat.loadNearStops(pos.value, radius.value)
  // 주변 정류장이 바뀌었고 "전체" 를 보고 있으면 목록을 다시 불러온다
  if (filter.value === 'ALL' && before !== chat.nearIds.join(',')) await loadForFilter()
}

onMounted(async () => {
  chat.filter = null
  if (hereId.value) {
    try {
      here.value = await getStop(hereId.value)
      routesByStop.value = { ...routesByStop.value, [hereId.value]: here.value.routes || [] } // 상세에 경유 노선이 함께 온다
    } catch (e) {
      here.value = { stopId: hereId.value, name: '정류장', lat: null, lng: null }
    }
  }
  chat.loadActiveStops()
  // 글 읽기는 위치와 상관없다 — 정류장 모드는 위치를 기다리지 않고 바로 불러온다 (GPS 가 느려도 글이 보이게)
  if (hereId.value) loadForFilter()
  connectStomp()
  // 위치: 1회 조회 → 주변 정류장 (글쓰기 권한·주변 모드 목록에 필요)
  try {
    const p = await geo.locate()
    if (!p.fallback) {
      pos.value = { lat: p.lat, lng: p.lng }
      lastFetchAt = { ...pos.value }
      await chat.loadNearStops(pos.value, radius.value)
    }
  } finally {
    locating.value = false
  }
  // 주변 모드는 주변 정류장을 알아야 목록을 만들 수 있다
  if (!hereId.value) await loadForFilter()
  geo.watch(onPosition)
})
// 로그인·로그아웃이 일어나면 그 토큰으로 다시 붙는다 (글쓰기 권한·내 글 판정이 토큰을 따른다)
watch(() => auth.token, () => connectStomp())

onBeforeUnmount(() => {
  stomp.disconnect()
  geo.stop()
  chat.clearView() // 다음에 들어왔을 때 이전 위치의 글·정류장이 잠깐 보이지 않게
})
</script>

<template>
  <div class="scr chatscr">
    <!-- 헤더 -->
    <div class="chat-hd">
      <div class="row" style="gap:4px">
        <button class="iconbtn" aria-label="뒤로 가기" @click="router.back()"><Icon name="back" /></button>
        <div class="col" style="gap:1px;min-width:0">
          <h1>버스정류장 익명 메신저</h1>
          <span class="hd-sub">누구나 볼 수 있어요 · 글쓰기는 내가 있는 정류장 {{ radius }}m 안에서</span>
        </div>
        <span class="pill distpill" :class="{ near: distPill.near }" title="내 위치와 정류장 거리">
          <span class="dot6" :style="`background:${distPill.near ? '#7A8771' : '#4472B8'}`"></span>
          <span class="ellipsis">{{ distPill.name }}</span><span class="distnum">{{ distPill.text }}</span>
        </span>
      </div>
      <!-- 필터 칩: 100m 안의 정류장 (+ 들어온 정류장) -->
      <div v-if="chips.length" class="chips">
        <button
          v-for="c in chips"
          :key="c.id"
          type="button"
          class="chip"
          :class="{ on: filter === c.id }"
          @click="setFilter(c.id)"
        >{{ c.name }}<span v-if="c.count" class="n">{{ c.count }}</span></button>
      </div>
    </div>

    <!-- 메시지 -->
    <div ref="listEl" class="chat-list">
      <span class="daydiv">{{ filterName }} · 글은 {{ ttlHours }}시간 뒤 사라져요</span>
      <ChatBubble v-for="m in chat.messages" :key="m.id" :message="m" :here-stop-id="targetStop?.stopId || hereId" />
      <div v-if="!chat.messages.length" class="empty">
        {{ (!hereId && locating) ? '내 주변 정류장을 찾는 중이에요…'
          : (chat.loading || !firstLoaded) ? '불러오는 중…'
          : noNearStop ? '주변에 메시지를 작성할 수 있는 정류장이 없습니다'
          : `아직 ${filterName}에 올라온 글이 없어요` }}
      </div>
    </div>

    <!-- 원탭 메시지 + 입력 -->
    <div class="chat-form">
      <QuickMessages
        :can-write="canWrite"
        :sending="sending"
        :express-routes="expressRoutes"
        :stop-name="shownStop?.name || ''"
        @send="send"
      />
      <ChatInput
        :can-write="canWrite"
        :logged-in="auth.isLoggedIn"
        :sending="sending"
        :placeholder="placeholder"
        :note="note"
        @send="send"
        @login="router.push({ path: '/login', query: { next: route.fullPath } })"
      />
    </div>
  </div>
</template>

<style scoped>
/* 패널(PC 420px)과 폰 화면에서 같은 모양. 메시지 영역만 스크롤한다 */
.chatscr { display: flex; flex-direction: column; background: var(--surf); }
.chat-hd { flex-shrink: 0; background: #fff; padding: 10px 14px 10px; display: flex; flex-direction: column; gap: 10px; border-bottom: 1px solid var(--line2); }
.chat-hd h1 { font-size: 17px; font-weight: 800; letter-spacing: -.4px; white-space: nowrap; overflow: hidden; text-overflow: ellipsis; }
.hd-sub { font-size: 11px; color: var(--sub); line-height: 1.35; }
/* 거리 칩: 제목을 밀지 않도록 폭을 제한하고 긴 정류장 이름은 말줄임 */
.distpill { margin-left: auto; flex-shrink: 0; max-width: 45%; padding: 5px 9px; background: var(--surf2); color: var(--navy); }
.distpill .ellipsis { min-width: 0; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.distpill .distnum { flex-shrink: 0; }
.distpill.near { background: var(--ok-soft); }
.chips { display: flex; gap: 6px; overflow-x: auto; padding-bottom: 2px; scrollbar-width: none; }
.chips::-webkit-scrollbar { display: none; }
.chip { flex-shrink: 0; height: 32px; padding: 0 13px; border-radius: 999px; background: var(--surf); color: var(--body); font-size: 12.5px; font-weight: 700; white-space: nowrap; }
.chip.on { background: var(--primary); color: #fff; }
.chip .n { font-size: 10.5px; opacity: .8; margin-left: 4px; }
.chat-list { flex: 1; overflow-y: auto; display: flex; flex-direction: column; gap: 10px; padding: 14px 14px 18px; }
.daydiv { align-self: center; padding: 4px 10px; border-radius: 999px; background: var(--surf2); font-size: 11px; color: var(--sub); }
.empty { padding: 40px 0; text-align: center; font-size: 13px; color: var(--sub); line-height: 1.5; }
.chat-form { flex-shrink: 0; background: #fff; border-top: 1px solid var(--line2); padding: 8px 14px calc(10px + var(--safe-bottom)); display: flex; flex-direction: column; gap: 8px; }
</style>
