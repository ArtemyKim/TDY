<!-- 익명 메신저 — 프로토타입 V.messenger: 정류장 필터 칩, 위치 범위 pill, "글은 24시간 뒤 사라져요", 말풍선, 입력(100m 밖/비회원 비활성) · STOMP 실시간 (API.md §12) -->
<script setup>
import { ref, computed, onMounted, onBeforeUnmount, watch, nextTick } from 'vue'
import { useRouter, useRoute } from 'vue-router'
import Icon from '@/components/common/Icon.vue'
import ChatBubble from '@/components/chat/ChatBubble.vue'
import ChatInput from '@/components/chat/ChatInput.vue'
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

const hereId = computed(() => String(route.params.stopId))
const here = ref(null) // Stop
const listEl = ref(null)
const dist = ref(null) // 내 위치 ↔ 이 정류장 거리(m)

const radius = computed(() => ui.config.chatRadiusM || 100)
const near = computed(() => dist.value != null && dist.value <= radius.value)
const canWrite = computed(() => auth.isLoggedIn && near.value)
const hereName = computed(() => here.value?.name || '이 정류장')
const filter = computed(() => chat.filter || hereId.value) // 'ALL' | stopId
/** 필터 칩: 전체 + 현재 정류장 + 글 있는 정류장 */
const chips = computed(() => {
  const out = [{ id: 'ALL', name: '전체', count: null }]
  const seen = new Set()
  const add = (id, name, count) => {
    if (seen.has(String(id))) return
    seen.add(String(id))
    out.push({ id: String(id), name, count })
  }
  add(hereId.value, hereName.value, chat.countOf(hereId.value))
  chat.activeStops.forEach((a) => add(a.stopId, a.name, a.count))
  return out
})
const filterName = computed(() => (filter.value === 'ALL' ? '모든 정류장' : chips.value.find((c) => c.id === filter.value)?.name || hereName.value))
const placeholder = computed(() => (!auth.isLoggedIn ? '로그인하면 글을 쓸 수 있어요' : !near.value ? `${hereName.value} 정류장 ${radius.value}m 안에서만 글을 쓸 수 있어요` : `${hereName.value}에 글 남기기`))
const note = computed(() =>
  near.value ? `글은 내가 있는 정류장(${hereName.value})에 올라가요. 익명 닉네임은 정류장마다 자동 생성돼요.` : `글은 어디서나 읽을 수 있고, 정류장 ${radius.value}m 안에 있을 때 그 정류장에 글쓰기가 열려요.`,
)

function scrollBottom() {
  nextTick(() => {
    if (listEl.value) listEl.value.scrollTop = listEl.value.scrollHeight
  })
}
function onError(err) {
  const msg = { CHAT_TOO_FAR: `정류장 ${radius.value}m 안에서만 글을 쓸 수 있어요`, UNAUTHORIZED: '로그인이 필요해요' }[err?.code] || err?.message || '전송에 실패했어요'
  toast(msg)
}
/** 필터에 맞는 과거 메시지 + STOMP 구독 */
async function subscribe() {
  const f = filter.value
  await chat.loadMessages(f === 'ALL' ? null : f)
  scrollBottom()
  stomp.connect(f === 'ALL' ? '/topic/chat/all' : `/topic/chat/stop/${f}`, (m) => { chat.push(m); scrollBottom() }, auth.token, onError)
}
function setFilter(id) {
  chat.filter = id === hereId.value ? null : id
}
watch(filter, subscribe)

function send(content) {
  if (!auth.isLoggedIn) return toast('로그인이 필요해요')
  if (!near.value) return toast(`정류장 ${radius.value}m 안에서만 글을 쓸 수 있어요`)
  const pos = geo.position.value
  const ok = stomp.send({ stopId: Number(hereId.value) || hereId.value, content, lat: pos?.lat, lng: pos?.lng })
  if (!ok) toast('서버와 연결되지 않았어요. 잠시 후 다시 시도해 주세요')
  // 다른 정류장 필터를 보고 있었다면 내 정류장으로
  if (chat.filter && chat.filter !== 'ALL' && chat.filter !== hereId.value) chat.filter = null
}
function updateDist(p) {
  if (!here.value || !p) return
  dist.value = distanceM(p, { lat: here.value.lat, lng: here.value.lng })
}

onMounted(async () => {
  chat.filter = null
  try {
    here.value = await getStop(hereId.value)
  } catch (e) {
    here.value = { name: '정류장', lat: null, lng: null }
  }
  chat.loadActiveStops()
  await subscribe()
  // 위치: 1회 조회 후 감시 (100m 판정)
  const p = await geo.locate()
  if (!p.fallback) updateDist(p)
  geo.watch(updateDist)
})
onBeforeUnmount(() => {
  stomp.disconnect()
  geo.stop()
})
</script>

<template>
  <div class="scr gray">
    <div class="col" style="background:#fff;padding:0 16px 10px;gap:10px;border-bottom:1px solid var(--line2)">
      <div class="row" style="gap:4px">
        <button class="iconbtn" aria-label="뒤로 가기" @click="router.push(`/stops/${hereId}`)"><Icon name="back" /></button>
        <div class="col" style="gap:1px;min-width:0">
          <h1 style="font-size:18px;font-weight:800;letter-spacing:-.4px">버스정류장 익명 메신저</h1>
          <span style="font-size:11px;color:var(--sub)">누구나 볼 수 있어요 · 글쓰기는 내가 있는 정류장 {{ radius }}m 안에서</span>
        </div>
        <span class="pill" style="margin-left:auto;padding:5px 9px;color:#10294E;flex-shrink:0" :style="`background:${near ? '#C0D4B6' : '#DCE3F0'}`" title="내 위치와 정류장 거리">
          <span class="dot6" :style="`background:${near ? '#7A8771' : '#4472B8'}`"></span>{{ hereName }} {{ dist != null ? distanceText(dist) : '위치 확인 중' }}
        </span>
      </div>
      <div style="display:flex;gap:6px;overflow-x:auto;padding-bottom:2px">
        <button
          v-for="c in chips"
          :key="c.id"
          type="button"
          class="pill"
          style="height:32px;padding:0 12px;font-size:12px;white-space:nowrap;flex-shrink:0"
          :style="filter === c.id ? 'background:#10294E;color:#fff' : 'background:#F7F7F7;color:#35496B'"
          @click="setFilter(c.id)"
        >{{ c.name }}<span v-if="c.count" style="font-size:10px;opacity:.75;margin-left:4px">{{ c.count }}</span></button>
      </div>
    </div>
    <div ref="listEl" class="scroll col" style="padding:14px 16px;gap:10px">
      <span style="align-self:center;padding:4px 10px;border-radius:999px;background:var(--surf2);font-size:11px;color:var(--sub)">{{ filterName }} · 글은 {{ ui.config.chatTtlHours || 24 }}시간 뒤 사라져요</span>
      <ChatBubble v-for="m in chat.messages" :key="m.id" :message="m" :here-stop-id="hereId" />
      <div v-if="!chat.messages.length" style="padding:40px 0;text-align:center;font-size:13px;color:var(--sub)">{{ chat.loading ? '불러오는 중…' : `아직 ${filterName}에 올라온 글이 없어요` }}</div>
    </div>
    <ChatInput :can-write="canWrite" :logged-in="auth.isLoggedIn" :placeholder="placeholder" :note="note" @send="send" @login="router.push({ path: '/login', query: { next: route.fullPath } })" />
  </div>
</template>
