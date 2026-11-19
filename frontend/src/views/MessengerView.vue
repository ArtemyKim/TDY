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
const locating = ref(true) // 내 위치를 확인하는 중 — 아직 "주변에 정류장 없음" 이라고 단정하면 안 된다
const locateError = ref('') // 위치 권한 거부·실패 사유 — "정류장이 없다" 와 구분해서 알린다
const firstLoaded = ref(false) // 첫 조회가 끝나기 전에는 "글이 없어요" 라고 하지 않는다
/** 1분마다 올려 주는 시계 — 말풍선의 경과 시간("3분 전")과 "지난 정보" 표시가 같이 갱신되게 */
const now = ref(Date.now())
let nowTimer = null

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
/**
 * 같은 이름을 쓰는 정류장이 둘 이상인지 (예: "구로구청" 이 100m 안에 6개).
 * 주변 정류장과 지금 보고 있는 글들을 함께 본다.
 */
const dupNames = computed(() => {
  const idsByName = new Map()
  const dup = new Set()
  const mark = (name, id) => {
    if (!name || id == null) return
    const ids = idsByName.get(name) || new Set()
    ids.add(String(id))
    idsByName.set(name, ids)
    if (ids.size > 1) dup.add(name)
  }
  chat.nearStops.forEach((s) => mark(s.name, s.stopId))
  if (here.value) mark(here.value.name, here.value.stopId)
  chat.messages.forEach((m) => mark(m.stopName, m.stopId))
  return dup
})
/** 정류장 id → 방면 (서버가 준 "다음 정류장" 이름). 같은 이름 정류장을 가르는 기준 */
const dirByStop = computed(() => {
  const m = {}
  chat.nearStops.forEach((s) => { if (s.direction) m[String(s.stopId)] = s.direction })
  if (here.value?.direction) m[String(here.value.stopId)] = here.value.direction
  return m
})
/** 긴 정류장 이름은 칩이 너무 길어지므로 줄인다 */
function shorten(s, max = 9) {
  return s && s.length > max ? `${s.slice(0, max)}…` : s
}
/**
 * 화면에 보일 정류장 이름 — 이름이 겹칠 때만 구분을 덧붙인다.
 * 사람들은 번호가 아니라 방향으로 정류장을 가리므로 **방면("구로구청 → 구로고등학교")을 먼저** 쓰고,
 * 종점처럼 방면을 만들 수 없을 때만 기둥에 적힌 번호("구로구청 17111")로 떨어진다.
 */
function stopLabel(name, stopNumber, stopId) {
  if (!name) return ''
  if (!dupNames.value.has(name)) return name
  const dir = dirByStop.value[String(stopId)]
  if (dir) return `${name} → ${shorten(dir)}`
  return stopNumber ? `${name} ${stopNumber}` : name
}

/** 칩에 쓸 정류장들 — (정류장 모드면 그 정류장) + 100m 안 정류장. id 기준으로 중복 제거 */
const stopEntries = computed(() => {
  const out = []
  const seen = new Set()
  const add = (id, name, stopNumber, direction, distance) => {
    if (!id || seen.has(String(id))) return
    seen.add(String(id))
    out.push({ id: String(id), name: name || '이 정류장', stopNumber, direction, distance, count: chat.countOf(id) })
  }
  // 정류장 모드로 들어온 정류장을 먼저. 단 그 정류장이 주변 목록에도 있으면 그쪽 값을 쓴다 —
  // 방면은 주변 목록(GET /stops?withDirection=true)에만 담기고 정류장 상세(getStop)에는 없기 때문
  if (hereId.value) {
    const near = chat.nearStops.find((s) => String(s.stopId) === hereId.value)
    const h = here.value
    if (near || h) {
      add(hereId.value,
        near?.name || h?.name,
        near?.stopNumber || h?.stopNumber,
        near?.direction || h?.direction,
        near ? near.distance : hereDist.value)
    }
  }
  chat.nearStops.forEach((s) => add(s.stopId, s.name, s.stopNumber, s.direction, s.distance))
  return out
})
/**
 * 이름이 같은 정류장은 한 칩으로 묶는다 (구로구청 여러 개 → 칩 하나).
 * 묶인 칩을 누르면 아래에 방향 목록이 펼쳐지고, 고르면 그 **정류장 id** 로 필터가 바뀐다.
 * 이름은 화면 표시·묶기에만 쓰고 조회·작성은 언제나 id 기준이다.
 */
const stopGroups = computed(() => {
  const groups = []
  const byName = new Map()
  stopEntries.value.forEach((s) => {
    let g = byName.get(s.name)
    if (!g) {
      g = { name: s.name, stops: [] }
      byName.set(s.name, g)
      groups.push(g)
    }
    g.stops.push(s)
  })
  return groups
})
/** 칩 툴팁 — 방면·번호·거리 한 줄 */
function hintOf(s) {
  return [s.direction ? `${s.direction} 방면` : '', s.stopNumber ? `정류장 번호 ${s.stopNumber}` : '', s.distance != null ? distanceText(s.distance) : '']
    .filter(Boolean).join(' · ')
}

/** 펼쳐 둔 그룹 이름 (null 이면 접힘) */
const openGroup = ref(null)
const openStops = computed(() => stopGroups.value.find((g) => g.name === openGroup.value)?.stops || [])
function toggleGroup(name) {
  openGroup.value = openGroup.value === name ? null : name
}
/** 그룹 안의 정류장이 지금 선택돼 있나 */
function groupOn(g) {
  return g.stops.some((s) => s.id === filter.value)
}
/** 그룹에서 지금 고른 정류장의 방면 (칩에 짧게 덧붙여 어느 쪽인지 보이게) */
function pickedDirOf(g) {
  const s = g.stops.find((x) => x.id === filter.value)
  return s ? shorten(s.direction || s.stopNumber || '', 7) : ''
}
function pickStop(id) {
  setFilter(id) // 고르면 목록은 닫힌다 (setFilter 안에서)
}

/** 현재 필터 — 정류장 모드는 그 정류장, 주변 모드는 전체가 기본 */
const filter = computed(() => chat.filter || hereId.value || 'ALL')
const filterName = computed(() => {
  if (filter.value === 'ALL') return '내 주변 정류장'
  const s = stopEntries.value.find((x) => x.id === filter.value)
  return s ? stopLabel(s.name, s.stopNumber, s.id) : here.value?.name || '이 정류장'
})
/**
 * 목록 맨 위 안내 줄에 쓸 이름.
 * 100m **밖**의 정류장(게시판 아이콘으로 열어 본 곳)은 칩을 눌러도 방면 목록이 열리지 않으므로
 * — 같은 이름 정류장이 여럿이어도 주변 목록에 없어서 구분이 안 된다 — 여기서 방면을 알려 준다.
 * 100m 안의 정류장은 지금처럼 칩 드롭다운으로 고르므로 건드리지 않는다.
 */
const farDirection = computed(() => {
  if (filter.value === 'ALL' || chat.isNear(filter.value)) return ''
  return dirByStop.value[String(filter.value)] || ''
})
const filterTitle = computed(() => {
  const dir = farDirection.value
  if (!dir) return filterName.value
  const s = stopEntries.value.find((x) => x.id === filter.value)
  const name = s?.name || here.value?.name
  // 방면 이름이 길면 줄인다 (전체 이름은 툴팁에)
  return name ? `${name} → ${shorten(dir, 10)}` : filterName.value
})
/** 안내 줄 툴팁 — 줄인 방면의 전체 이름 */
const filterHint = computed(() => (farDirection.value ? `${filterName.value} → ${farDirection.value} 방면` : ''))

/**
 * 글이 올라갈 정류장 — 필터로 고른 그 정류장.
 * "전체" 탭은 100m 안 정류장들의 글을 모아 보기만 하는 **읽기 전용**이라 대상이 없다
 * (어느 정류장에 올리는지 모호해지지 않게, 글은 반드시 고른 정류장에만 올라간다).
 */
const targetStop = computed(() => {
  if (filter.value === 'ALL') return null
  const near = chat.nearStops.find((s) => String(s.stopId) === String(filter.value))
  if (near) return near
  // 정류장 모드인데 100m 밖이면 대상 없음(읽기 전용)
  if (hereId.value && String(filter.value) === hereId.value && hereIsNear.value) return here.value
  return null
})
const canWrite = computed(() => auth.isLoggedIn && !!targetStop.value)

/**
 * 참여·신뢰도 규칙에서 오는 제한 (서버가 최종 판정하지만, 화면에서도 막고 이유를 알려 준다).
 * - 도배 제재 중이면 원탭·자유글 모두 불가
 * - 신뢰도 0~29 는 자유글 불가, 30~49 는 자유글 하루 3개 — 원탭 제보는 어느 구간에서도 막지 않는다
 *   (맞는 제보로 다시 올라올 길을 남겨 두기 위해)
 */
const blockedUntil = computed(() => {
  const t = chat.me?.writeBlockUntil
  if (!t) return null
  const ms = new Date(t).getTime()
  return !Number.isNaN(ms) && ms > now.value ? ms : null
})
const blockedMin = computed(() => (blockedUntil.value ? Math.max(1, Math.ceil((blockedUntil.value - now.value) / 60000)) : 0))
const canQuick = computed(() => canWrite.value && !blockedUntil.value)
const freeLeft = computed(() => (chat.me ? chat.me.freePostsLeft : null)) // null = 제한 없음
const canFree = computed(() => canQuick.value && (freeLeft.value == null || freeLeft.value > 0))

/** 참여 상태 한 줄 — 내 제보가 쓰였다는 걸 바로 알 수 있게 (👍·광고 제거권) */
const statusLine = computed(() => {
  const me = chat.me
  if (!auth.isLoggedIn || !me) return ''
  if (blockedUntil.value) return `같은 내용을 반복해서 올려 ${blockedMin.value}분 동안 글쓰기가 제한됐어요`
  const parts = []
  if (me.weekHelped) parts.push(`${me.weekHelped}명에게 도움`)
  if (me.adFree) parts.push('광고 제거 적용 중')
  else if (me.adFreeNeed > 0 && me.likes7d > 0) parts.push(`광고 제거까지 👍 ${me.adFreeNeed}개`)
  if (freeLeft.value === 0) parts.push('오늘은 원탭 제보만')
  else if (freeLeft.value != null) parts.push(`오늘 자유글 ${freeLeft.value}개 남음`)
  return parts.join(' · ')
})

/** 👍 도움됐어요 — 한 번 더 누르면 취소 */
async function onLike(m) {
  if (!auth.isLoggedIn) return toast('로그인이 필요해요')
  const err = await chat.toggleLike(m.id)
  if (err) return toast(err)
  chat.loadMe() // 받은 👍·광고 제거권 진행도 갱신
}

/** 내가 쓴 글 지우기 (말풍선에서 한 번 더 확인한 뒤 들어온다) */
async function onRemove(m) {
  const err = await chat.removeMessage(m.id)
  if (err) return toast(err)
  toast('글을 지웠어요')
}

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
  if (!s) return { name: '내 주변', text: '정류장 없음', near: false, hint: '' }
  const d = s.distance != null ? s.distance : distTo(s)
  // 거리를 모르면 정류장 이름 없이 "위치 확인 중"만 (칩이 길어져 제목이 밀리지 않게)
  if (d == null) return { name: '', text: '위치 확인 중', near: false, hint: '' }
  // 이름만 짧게 — 어느 쪽 정류장인지는 바로 아래 칩과 입력 안내가 방면으로 알려 준다 (제목이 밀리지 않게)
  return { name: s.name, text: distanceText(d), near: d <= radius.value, hint: stopLabel(s.name, s.stopNumber, s.stopId) }
})

/** "전체" 탭 — 100m 안 정류장들의 글 모아 보기 (읽기 전용) */
const isAllTab = computed(() => filter.value === 'ALL')

const placeholder = computed(() => {
  if (!auth.isLoggedIn) return '로그인하면 글을 쓸 수 있어요'
  if (isAllTab.value) return '정류장을 고르면 글을 쓸 수 있어요 (전체는 모아 보기)'
  if (locating.value && !targetStop.value) return '내 위치를 확인하는 중이에요…'
  if (locateError.value && !targetStop.value) return `${locateError.value} — 위치를 켜야 글을 쓸 수 있어요`
  if (!targetStop.value) return `정류장 ${radius.value}m 이내에서만 메시지를 작성할 수 있어요`
  if (blockedUntil.value) return `글쓰기가 제한됐어요 · ${blockedMin.value}분 뒤에 다시 쓸 수 있어요`
  if (freeLeft.value === 0) return '지금은 위의 원탭 제보만 올릴 수 있어요'
  return `${stopLabel(targetStop.value.name, targetStop.value.stopNumber, targetStop.value.stopId)}에 글 남기기`
})
const note = computed(() => {
  if (!auth.isLoggedIn) return `글은 누구나 읽을 수 있어요. 쓰려면 로그인하고 정류장 ${radius.value}m 안에 있어야 해요.`
  if (isAllTab.value) return `"전체"는 ${radius.value}m 안 정류장들의 글을 모아 보는 탭이에요. 글은 위에서 정류장을 고른 뒤 그 정류장에 올릴 수 있어요.`
  if (locateError.value && !targetStop.value) return `${locateError.value} 글은 어디서나 읽을 수 있고, 쓰려면 위치 권한이 필요해요.`
  if (!targetStop.value) return `정류장 ${radius.value}m 이내에서만 메시지를 작성할 수 있어요.`
  if (blockedUntil.value) return `같은 내용을 반복해서 올려 ${blockedMin.value}분 동안 글쓰기가 제한됐어요. 제한이 풀리면 다시 쓸 수 있어요.`
  if (freeLeft.value === 0) return '지금은 위의 원탭 제보만 올릴 수 있어요. 맞는 제보가 쌓이면 자유글을 다시 쓸 수 있어요.'
  return `글은 내가 있는 정류장(${stopLabel(targetStop.value.name, targetStop.value.stopNumber, targetStop.value.stopId)})에 올라가요. 익명 닉네임은 정류장마다 자동 생성돼요.`
})
/** 주변 모드인데 100m 안에 정류장이 하나도 없을 때 (위치를 모르는 동안·위치를 못 받은 경우는 아니다) */
const noNearStop = computed(() => !hereId.value && !chat.nearStops.length && !chat.loading && !locating.value && !locateError.value)

/** 목록이 거의 바닥에 있나 — 위로 올려 과거 글을 읽는 중이면 따라 내려가지 않는다 */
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
 * 과거 글은 서버가 JWT 로 계산해 준 mine 을 그대로 쓰고, 방금 쓴 글은 서버가 작성자에게만 보내 주는
 * /user/queue/chat 사본(mine=true)으로 확인한다. 브로드캐스트(mine=false)만 온 글은 남의 글(왼쪽)이다.
 */
function onMineEcho(m) {
  chat.upsertMine(m, visibleIds.value)
  scrollBottom(true) // 내가 쓴 글은 항상 따라 내려간다
  chat.loadMe() // 자유글 남은 수·이번 주 제보 수 갱신
}

/**
 * 현재 필터에 맞는 과거 메시지. forceScroll=false 면 보던 위치를 지킨다 (재연결 복구).
 * 주소 변경과 필터 변경이 거의 동시에 일어나므로, 같은 조회가 이미 날아가 있으면 두 번 보내지 않는다
 * (늦게 온 응답이 먼저 온 것을 덮는 것도 함께 막는다).
 */
let loadingKey = null
async function loadForFilter(forceScroll = true) {
  const key = filter.value === 'ALL' ? `ALL:${chat.nearIds.join(',')}` : `S:${filter.value}`
  if (loadingKey === key) return
  loadingKey = key
  try {
    if (filter.value === 'ALL') await chat.loadMessages({ stopIds: chat.nearIds })
    else await chat.loadMessages({ stopId: filter.value })
  } finally {
    if (loadingKey === key) loadingKey = null
  }
  firstLoaded.value = true
  scrollBottom(forceScroll)
}
/** 보고 있는 범위의 정류장 id 들 */
const visibleIds = computed(() => (filter.value === 'ALL' ? chat.nearIds : [String(filter.value)]))

function setFilter(id) {
  chat.filter = id
  openGroup.value = null // 다른 탭을 고르면 펼쳐 둔 방향 목록은 닫는다
}
watch(filter, loadForFilter)

/**
 * 직접 쓸 때 고른 종류 — 유효시간을 정한다 (서버가 준 목록의 첫 번째가 기본값).
 * 원탭으로 보낸 글은 서버가 문구를 보고 종류를 정하므로 이 값은 쓰이지 않는다.
 */
const draftKind = ref('FREE')
watch(() => chat.kinds, (list) => { if (list.length && !list.some((k) => k.kind === draftKind.value)) draftKind.value = list[0].kind })

/** 입력 중인 글 (원탭 문구를 눌러 넣을 수 있게 여기서 들고 있는다) */
const draft = ref('')
const inputRef = ref(null)
/**
 * 원탭 문구를 누르면 바로 보내지 않고 입력창에 넣는다 — 그대로 보내도 되고 덧붙여 써도 된다.
 * 종류는 정보글로 맞춰 둔다(그대로 보내면 서버가 문구를 보고 더 정확한 종류로 고치고,
 * 고쳐 쓰면 직접 쓴 정보글이 된다).
 */
function onQuickPick(text) {
  draft.value = text
  const info = chat.kinds.find((k) => k.kind !== 'FREE')
  if (info) draftKind.value = info.kind
  nextTick(() => inputRef.value?.focus())
}

/** 전송 (일반 입력·원탭 공통) */
async function send(content) {
  const text = String(content || '').trim()
  if (!text) return
  if (!auth.isLoggedIn) return toast('로그인이 필요해요')
  // "전체" 는 모아 보기 전용 — 어느 정류장에 올릴지 정해지지 않으므로 보내지 않는다
  if (isAllTab.value) return toast('정류장을 고르면 글을 쓸 수 있어요')
  const target = targetStop.value
  if (!target) return toast(`정류장 ${radius.value}m 이내에서만 메시지를 작성할 수 있어요`)
  if (!pos.value) return toast('위치를 확인하는 중이에요. 잠시 후 다시 시도해 주세요')
  if (sending.value) return // 중복 클릭 방지
  sending.value = true
  const ok = stomp.send({ stopId: target.stopId, content: text, kind: draftKind.value, lat: pos.value.lat, lng: pos.value.lng })
  if (!ok) toast('서버와 연결되지 않았어요. 잠시 후 다시 시도해 주세요')
  // 연타 방지: 서버 최소 간격과 맞춰 잠깐 잠근다
  setTimeout(() => { sending.value = false }, 600)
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

/** 정류장 모드로 연 정류장의 상세(이름·좌표·경유 노선)를 읽는다 */
async function fetchHere() {
  try {
    // withDirection: 100m 밖에서 열어 본 정류장은 칩 드롭다운으로 방면을 고를 수 없으므로, 안내 줄에서 알려 준다
    here.value = await getStop(hereId.value, true)
    routesByStop.value = { ...routesByStop.value, [hereId.value]: here.value.routes || [] } // 상세에 경유 노선이 함께 온다
  } catch (e) {
    here.value = { stopId: hereId.value, name: '정류장', lat: null, lng: null }
  }
}
/**
 * 주소(/chat ↔ /chat/:stopId)에 맞춰 화면을 맞춘다.
 * 메신저 화면끼리 이동하면 Vue 가 같은 컴포넌트를 재사용해 onMounted 가 다시 돌지 않으므로,
 * hereId 가 바뀔 때마다 이 함수로 정류장 정보와 목록을 새로 읽는다 (안 그러면 거리·100m 판정이 이전 정류장 기준으로 남는다).
 * 글 조회는 정류장 id 만 있으면 되므로 상세와 **동시에** 시작한다 (GPS·상세를 기다리지 않는다).
 */
async function initRoute() {
  chat.filter = null
  openGroup.value = null
  firstLoaded.value = false
  here.value = null
  const jobs = [loadForFilter()]
  if (hereId.value) jobs.push(fetchHere())
  await Promise.all(jobs)
}
watch(hereId, () => initRoute())

onMounted(async () => {
  chat.loadActiveStops()
  chat.loadTemplates() // 원탭 문구는 서버가 소유한다
  if (auth.isLoggedIn) chat.loadMe() // 신뢰도 구간·광고 제거권 진행도
  // 경과 시간("3분 전")과 유효시간이 지난 제보 표시를 1분마다 갱신
  nowTimer = setInterval(() => { now.value = Date.now() }, 60000)
  // 글 읽기는 위치와 상관없다 — 정류장 모드는 GPS 를 기다리지 않고 바로 불러온다
  if (hereId.value) initRoute()
  else chat.filter = null
  // 실시간: 전체 토픽(남의 글, mine=false)을 받아 보고 있는 정류장만 목록에 넣는다.
  // 내가 쓴 글은 서버가 작성자에게만 보내 주는 사본(onMineEcho)으로 오른쪽 말풍선이 된다
  stomp.connect('/topic/chat/all', (m) => {
    const before = chat.messages.length
    chat.push(m, visibleIds.value)
    if (chat.messages.length !== before) scrollBottom()
    chat.loadActiveStops()
  }, auth.token, onStompError, onMineEcho, () => {
    // 끊겼다 다시 붙음 — 그사이 놓친 글을 다시 받아온다 (읽던 위치는 지킨다)
    const wasAtBottom = atBottom()
    chat.loadActiveStops()
    loadForFilter(wasAtBottom)
  }, (like) => chat.applyLike(like), // 다른 사람이 누른 👍 수도 따라 바뀌게
  (del) => chat.applyDeleted(del)) // 글쓴이가 지운 글은 내 화면에서도 사라지게
  // 위치: 1회 조회 → 주변 정류장 (글쓰기 권한·주변 모드 목록에 필요)
  try {
    const p = await geo.locate()
    if (p.fallback) {
      // 권한 거부·실패 — "정류장이 없다" 가 아니라 "위치를 모른다" 라고 알려야 한다
      locateError.value = geo.error.value || '위치를 확인할 수 없어요'
    } else {
      locateError.value = ''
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
onBeforeUnmount(() => {
  stomp.disconnect()
  geo.stop()
  if (nowTimer) clearInterval(nowTimer)
  chat.clearView() // 다시 들어왔을 때 이전 위치의 글·정류장이 잠깐 보이지 않게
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
        <span class="pill distpill" :class="{ near: distPill.near }" :title="distPill.hint ? `${distPill.hint} · 내 위치와의 거리` : '내 위치와 정류장 거리'">
          <span class="dot6" :style="`background:${distPill.near ? '#7A8771' : '#4472B8'}`"></span>
          <span class="ellipsis">{{ distPill.name }}</span><span class="distnum">{{ distPill.text }}</span>
        </span>
      </div>
      <!-- 필터 칩: 100m 안의 정류장 (+ 들어온 정류장). 이름이 같은 정류장은 한 칩으로 묶는다 -->
      <div v-if="stopGroups.length" class="chips">
        <button v-if="chat.nearStops.length" type="button" class="chip" :class="{ on: filter === 'ALL' }" @click="setFilter('ALL')">전체</button>
        <template v-for="g in stopGroups" :key="g.name">
          <!-- 같은 이름이 하나뿐이면 예전처럼 바로 선택 -->
          <button
            v-if="g.stops.length === 1"
            type="button"
            class="chip"
            :class="{ on: filter === g.stops[0].id }"
            :title="hintOf(g.stops[0])"
            @click="setFilter(g.stops[0].id)"
          >{{ g.name }}<span v-if="g.stops[0].count" class="n">{{ g.stops[0].count }}</span></button>
          <!-- 여럿이면 눌러서 방향 목록 펼치기 -->
          <button
            v-else
            type="button"
            class="chip grouped"
            :class="{ on: groupOn(g), open: openGroup === g.name }"
            :aria-expanded="openGroup === g.name"
            :title="`${g.name} ${g.stops.length}곳 — 눌러서 방향 고르기`"
            @click="toggleGroup(g.name)"
          >
            <span class="caret"><Icon name="chev" :color="groupOn(g) ? '#fff' : '#5A6B86'" :size="13" /></span>
            {{ g.name }}
            <span v-if="pickedDirOf(g)" class="pick">· {{ pickedDirOf(g) }}</span>
          </button>
        </template>
      </div>
      <!-- 펼친 그룹: 같은 이름 정류장을 번호·방면으로 고른다 (글은 고른 정류장 id 에만 올라간다) -->
      <div v-if="openStops.length" class="stoplist">
        <button
          v-for="s in openStops"
          :key="s.id"
          type="button"
          class="stoprow"
          :class="{ on: filter === s.id }"
          :title="hintOf(s)"
          @click="pickStop(s.id)"
        >
          <span class="sid num">{{ s.stopNumber || '번호 없음' }}</span>
          <span class="sdir">{{ s.direction ? `${s.direction} 방면` : '방면 정보 없음' }}</span>
          <span class="smeta num">{{ s.distance != null ? distanceText(s.distance) : '' }}<template v-if="s.count"> · 글 {{ s.count }}</template></span>
        </button>
      </div>
    </div>

    <!-- 메시지 -->
    <div ref="listEl" class="chat-list">
      <span class="daydiv" :title="filterHint">{{ filterTitle }} · 글은 {{ ttlHours }}시간 뒤 사라져요</span>
      <ChatBubble
        v-for="m in chat.messages"
        :key="m.id"
        :message="m"
        :here-stop-id="targetStop?.stopId || hereId"
        :stop-label="stopLabel(m.stopName, m.stopNumber, m.stopId)"
        :show-stop="isAllTab"
        :now="now"
        @like="onLike"
        @remove="onRemove"
      />
      <div v-if="!chat.messages.length" class="empty">
        {{ (!hereId && locating) ? '내 주변 정류장을 찾는 중이에요…'
          : (chat.loading || !firstLoaded) ? '불러오는 중…'
          : (!hereId && locateError) ? `${locateError} · 위치를 켜면 주변 정류장의 글을 볼 수 있어요`
          : noNearStop ? '주변에 메시지를 작성할 수 있는 정류장이 없습니다'
          : `아직 ${filterName}에 올라온 글이 없어요` }}
      </div>
    </div>

    <!-- 원탭 메시지 + 입력 -->
    <div class="chat-form">
      <!-- 참여 상태: 내 제보가 쓰였다는 걸 바로 알 수 있게 (👍·광고 제거권·남은 자유글) -->
      <span v-if="statusLine" class="status" :class="{ warn: blockedUntil }">{{ statusLine }}</span>
      <QuickMessages
        :can-write="canQuick"
        :sending="sending"
        :express-routes="expressRoutes"
        :stop-name="shownStop?.name || ''"
        :templates="chat.templates"
        @pick="onQuickPick"
      />
      <ChatInput
        ref="inputRef"
        v-model:kind="draftKind"
        v-model:text="draft"
        :can-write="canFree"
        :logged-in="auth.isLoggedIn"
        :sending="sending"
        :placeholder="placeholder"
        :note="note"
        :kinds="chat.kinds"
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
/* 같은 이름 정류장 묶음 칩: 펼침 화살표 + 지금 고른 방면 */
.chip.grouped { display: inline-flex; align-items: center; gap: 3px; }
.chip .caret { display: inline-flex; align-items: center; transition: transform .15s ease; }
.chip.open .caret { transform: rotate(90deg); }
.chip .pick { font-weight: 500; opacity: .85; }
/* 펼친 목록 — 번호 · 방면 · 거리 한 줄씩 */
.stoplist { display: flex; flex-direction: column; border: 1px solid var(--line2); border-radius: 12px; overflow: hidden; background: #fff; }
.stoprow { display: flex; align-items: center; gap: 9px; min-height: 42px; padding: 7px 12px; text-align: left; background: #fff; }
.stoprow + .stoprow { border-top: 1px solid var(--line2); }
.stoprow:hover { background: var(--surf); }
.stoprow.on { background: var(--surf2); }
.stoprow .sid { flex-shrink: 0; font-size: 11.5px; font-weight: 800; color: var(--primary); }
.stoprow .sdir { flex: 1; min-width: 0; font-size: 13px; color: var(--navy); overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.stoprow .smeta { flex-shrink: 0; font-size: 11px; color: var(--cap); }
.chat-list { flex: 1; overflow-y: auto; display: flex; flex-direction: column; gap: 10px; padding: 14px 14px 18px; }
.daydiv { align-self: center; padding: 4px 10px; border-radius: 999px; background: var(--surf2); font-size: 11px; color: var(--sub); }
.empty { padding: 40px 0; text-align: center; font-size: 13px; color: var(--sub); line-height: 1.5; }
.chat-form { flex-shrink: 0; background: #fff; border-top: 1px solid var(--line2); padding: 8px 14px calc(10px + var(--safe-bottom)); display: flex; flex-direction: column; gap: 8px; }
/* 참여 상태 한 줄 — 제재 중일 때만 색을 바꾼다 */
.status { font-size: 11.5px; font-weight: 700; color: var(--primary); line-height: 1.4; }
.status.warn { color: var(--danger); }
</style>
