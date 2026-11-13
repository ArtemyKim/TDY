<!-- 정류장 상세 — 프로토타입 V.stopdetail: "{정류장} 정류장"+지역·번호·방면, 즐겨찾기 별, 필터 칩(전체/광역/일반), 갱신, 메신저 바로가기(새 글 n), 버스 행 카드(노선당 1행, 접근 버스 없으면 NO_BUS 행) (FR-03, FR-04, FR-05) -->
<script setup>
import { ref, computed, watch, onMounted, onBeforeUnmount } from 'vue'
import { useRouter, useRoute } from 'vue-router'
import TopBar from '@/components/common/TopBar.vue'
import Icon from '@/components/common/Icon.vue'
import BusRow from '@/components/bus/BusRow.vue'
import EmptyNote from '@/components/common/EmptyNote.vue'
import { useMapStore } from '@/stores/map'
import { useFavoriteStore } from '@/stores/favorite'
import { useChatStore } from '@/stores/chat'
import { useAuthStore } from '@/stores/auth'
import { useRequireLogin } from '@/composables/useRequireLogin'
import { useToast } from '@/composables/useToast'
import * as stopApi from '@/api/stop'
import { regionLabel } from '@/utils/format'
import { agoText } from '@/utils/time'

const router = useRouter()
const route = useRoute()
const map = useMapStore()
const favorites = useFavoriteStore()
const chat = useChatStore()
const auth = useAuthStore()
const { requireLogin } = useRequireLogin()
const { toast } = useToast()

const stop = ref(null) // Stop + { routes, subway }
const arrivals = ref([])
const updatedAt = ref(null)
const stale = ref(false)
const filter = ref('전체')
const FILTERS = ['전체', '광역버스', '일반버스']
const now = ref(Date.now())
let tick = null
let timer = null

const stopId = computed(() => route.params.id)
const subTitle = computed(() => (stop.value ? `버스정류장 · ${regionLabel(stop.value.region)} ${stop.value.stopNumber || ''}${stop.value.direction ? ' · ' + stop.value.direction : ''}` : ''))
const list = computed(() => arrivals.value.filter((a) => filter.value === '전체' || (filter.value === '광역버스' ? a.typeGroup === 'EXPRESS' : a.typeGroup !== 'EXPRESS')))
const isFav = computed(() => favorites.isFavStop(stopId.value))
const newCount = computed(() => chat.countOf(stopId.value))
// now 를 읽어 두어 1초마다 "30초 전" 문구가 다시 계산되게 한다
const refreshed = computed(() => {
  void now.value
  return updatedAt.value ? agoText(updatedAt.value) : '갱신 중'
})

async function load() {
  const id = stopId.value
  try {
    const s = await stopApi.getStop(id)
    if (id !== stopId.value) return // 그 사이 다른 정류장을 눌렀으면 버린다
    stop.value = s
    map.selectStop(stop.value) // 노선 상세의 탑승 정류장 기본값
  } catch (e) {
    toast(e?.message || '정류장 정보를 불러오지 못했어요')
  }
}
async function refresh(manual = false) {
  const id = stopId.value
  try {
    const res = await stopApi.getArrivals(id, 'ALL')
    if (id !== stopId.value) return
    arrivals.value = res.arrivals || []
    updatedAt.value = res.updatedAt || new Date().toISOString()
    stale.value = !!res.stale
    if (manual) toast('도착·좌석 정보를 새로 불러왔어요')
  } catch (e) {
    if (manual) toast('도착 정보를 불러오지 못했어요')
  }
}
async function toggleFav() {
  if (!requireLogin()) return
  try {
    const added = await favorites.toggleStop(stop.value)
    toast(added ? '즐겨찾기에 추가했어요' : '즐겨찾기에서 뺐어요')
  } catch (e) {
    toast(e?.message || '즐겨찾기 저장에 실패했어요')
  }
}
function openRoute(a) {
  router.push({ path: `/routes/${a.routeId}`, query: { stopId: stopId.value } })
}
onMounted(async () => {
  await load()
  await refresh()
  timer = setInterval(() => refresh(false), 30000) // NFR-01
  tick = setInterval(() => (now.value = Date.now()), 1000)
  chat.loadActiveStops()
  if (auth.isLoggedIn && !favorites.loaded) favorites.load().catch(() => {})
})
// 지도에서 다른 정류장을 누르면 주소(/stops/:id)만 바뀌고 이 화면은 재사용되므로, id 가 바뀔 때 다시 불러온다
watch(stopId, async (id) => {
  if (!id) return
  stop.value = null
  arrivals.value = []
  updatedAt.value = null
  await load()
  await refresh()
})
onBeforeUnmount(() => {
  clearInterval(timer)
  clearInterval(tick)
})
</script>

<template>
  <div class="scr gray">
    <TopBar :title="stop ? `${stop.name} 정류장` : '정류장'" :sub="subTitle" center back="/map">
      <template #right>
        <button class="iconbtn" :aria-pressed="isFav" aria-label="즐겨찾기" @click="toggleFav"><Icon name="star" :on="isFav" /></button>
      </template>
    </TopBar>
    <div class="row" style="justify-content:space-between;padding:6px 16px 12px">
      <div class="row" style="gap:6px">
        <button
          v-for="t in FILTERS"
          :key="t"
          type="button"
          class="pill"
          style="height:32px;padding:0 12px;font-size:12px"
          :style="filter === t ? 'background:#10294E;color:#fff;border:1px solid #10294E' : 'background:#fff;color:#35496B;border:1px solid #DCE3F0'"
          @click="filter = t"
        >{{ t }}</button>
      </div>
      <button type="button" class="row" style="gap:5px;font-size:11px;color:var(--sub)" @click="refresh(true)">
        <Icon name="refresh" /><span>{{ refreshed }}{{ stale ? ' · 마지막 정상값' : '' }}</span>
      </button>
    </div>
    <button type="button" class="row msgbtn" @click="router.push(`/chat/${stopId}`)">
      <span class="row" style="gap:10px;font-size:14px;font-weight:700"><Icon name="chat" color="#FFBE87" /><span>이 정류장 익명 메신저</span></span>
      <span class="row" style="gap:8px;font-size:12px;opacity:.85"><span>새 글 {{ newCount }}</span><Icon name="chev" color="#fff" /></span>
    </button>
    <div class="scroll col" style="gap:10px;padding:0 16px 28px">
      <BusRow v-for="a in list" :key="a.routeId + '-' + (a.vehicleId || '')" :arrival="a" @click="openRoute" />
      <EmptyNote v-if="!list.length">이 정류장을 지나는 {{ filter === '전체' ? '버스' : filter }} 정보가 없어요</EmptyNote>
    </div>
  </div>
</template>

<style scoped>
.msgbtn { margin: 0 16px 12px; justify-content: space-between; height: 48px; padding: 0 14px; border-radius: 14px; background: var(--navy); color: #fff; text-align: left; flex-shrink: 0; }
</style>
