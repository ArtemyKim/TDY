<!-- 노선·정류장 목록 — 프로토타입 V.routedetail: 배지+지역/유형/방면, 노선 지도 버튼(/routes/:id/map), 기점⇄종점·첫차·정류장 수·운행 대수, 탑승 정류장 요약(현재/예측), 정류장 타임라인(버스 위치·좌석), 정류장 탭 → 탑승 정류장 변경 (FR-03, FR-04, FR-05) -->
<script setup>
import { ref, computed, onMounted, onBeforeUnmount, nextTick, watch } from 'vue'
import { useRouter, useRoute } from 'vue-router'
import Icon from '@/components/common/Icon.vue'
import RouteBadge from '@/components/common/RouteBadge.vue'
import Pill from '@/components/common/Pill.vue'
import IncidentChip from '@/components/incident/IncidentChip.vue'
import { useMapStore } from '@/stores/map'
import { useFavoriteStore } from '@/stores/favorite'
import { useAuthStore } from '@/stores/auth'
import { useRequireLogin } from '@/composables/useRequireLogin'
import { useToast } from '@/composables/useToast'
import { useSse } from '@/composables/useSse'
import * as routeApi from '@/api/route'
import * as stopApi from '@/api/stop'
import { regionLabel, typeLabel, routeColor, etaText, crowdStyle, isArriving } from '@/utils/format'
import { icon } from '@/utils/icons'

const router = useRouter()
const route = useRoute()
const map = useMapStore()
const favorites = useFavoriteStore()
const auth = useAuthStore()
const { requireLogin } = useRequireLogin()
const { toast } = useToast()

const detail = ref(null) // Route + { stops, runningBuses }
const buses = ref([]) // Bus[]
const busStale = ref(false) // 버스 위치 조회가 실패했다 (60초 안의 옛 값이거나, 그보다 오래돼 빈 목록)
const incidents = ref([]) // IncidentImpact[]
const boardStopId = ref(route.query.stopId || map.selectedStopId || null)
const arrival = ref(null) // 탑승 정류장의 이 노선 도착 정보
const listEl = ref(null)
let sse = null
let arrivalTimer = null

const routeId = computed(() => route.params.id)
const stops = computed(() => detail.value?.stops || [])
const onRoute = computed(() => stops.value.some((s) => String(s.stopId) === String(boardStopId.value)))
const boardStop = computed(() => stops.value.find((s) => String(s.stopId) === String(boardStopId.value)) || null)
const isFav = computed(() => favorites.isFavRoute(routeId.value))
const color = computed(() => routeColor(detail.value))
const busIcon = icon('bus')
/** 정류장 순번(seq) → 그 정류장에 있는 버스 */
const busAt = computed(() => {
  const m = {}
  for (const b of buses.value) {
    const key = String(b.stopId ?? b.stopSeq)
    if (!m[key]) m[key] = b
  }
  return m
})
function busOf(s) {
  return busAt.value[String(s.stopId)] || busAt.value[String(s.seq)] || null
}
const crowd = computed(() => crowdStyle(arrival.value?.congestion))
/** 예측 좌석 글자색: 현재보다 줄면 빨강, 늘면 초록, 같거나 모르면 기본색 */
const predColor = computed(() => {
  const now = arrival.value?.remainSeat, pred = arrival.value?.predictedSeat
  if (now == null || pred == null || pred === now) return ''
  return pred < now ? 'color:var(--route-red)' : 'color:var(--route-green)'
})

function applyBuses(data) {
  buses.value = data?.buses || []
  busStale.value = !!data?.stale
}
async function loadArrival() {
  if (!onRoute.value) {
    arrival.value = null
    return
  }
  try {
    const res = await stopApi.getArrivals(boardStopId.value, 'ALL')
    // 노선당 1행이며 접근 버스가 없으면 status NO_BUS → 도착 정보 없음으로 취급
    const hit = (res.arrivals || []).find((a) => String(a.routeId) === String(routeId.value))
    arrival.value = isArriving(hit) ? hit : null
  } catch (e) {
    arrival.value = null
  }
}
/* 노선 상세가 열려 있는 동안 메인 지도에도 이 노선의 버스 위치를 그린다 (여기서 받은 값을 그대로 넘겨 조회를 한 번 더 하지 않는다). 화면을 떠나면 지운다 */
watch([buses, detail], () => {
  const d = detail.value
  map.setRouteBuses(d ? buses.value.map((b) => ({ ...b, number: d.number, typeGroup: d.typeGroup, color: color.value })) : null)
})
function selectStop(s) {
  boardStopId.value = s.stopId
  map.selectStop(s)
  if (s.lat != null && s.lng != null) map.panTo(s) // 메인 지도를 그 정류장으로 (줌 유지, 부드럽게)
  toast(`${s.name} 정류장을 선택했어요`)
  loadArrival()
}
async function toggleFav() {
  if (!requireLogin()) return
  try {
    const added = await favorites.toggleRoute(detail.value)
    toast(added ? '노선을 즐겨찾기에 추가했어요' : '즐겨찾기에서 뺐어요')
  } catch (e) {
    toast(e?.message || '즐겨찾기 저장에 실패했어요')
  }
}
/** 탑승 정류장이 화면 가운데쯤 오도록 스크롤 (프로토타입 render) */
function scrollToMine() {
  nextTick(() => {
    const el = listEl.value?.querySelector('[data-mine]')
    if (el && listEl.value) listEl.value.scrollTop = Math.max(0, el.offsetTop - listEl.value.offsetTop - 160)
  })
}
/** 노선 정보·실시간 버스·탑승 정류장 도착 정보를 처음부터 불러온다 (노선 id 가 바뀌면 다시) */
async function init() {
  sse && sse.stop()
  clearInterval(arrivalTimer)
  detail.value = null
  buses.value = []
  busStale.value = false
  incidents.value = []
  arrival.value = null
  boardStopId.value = route.query.stopId || map.selectedStopId || null
  try {
    detail.value = await routeApi.getRoute(routeId.value)
  } catch (e) {
    toast(e?.message || '노선 정보를 불러오지 못했어요')
    return
  }
  routeApi.getRouteIncidents(routeId.value).then((v) => (incidents.value = v || [])).catch(() => {})
  sse = useSse({ url: routeApi.busStreamUrl(routeId.value), eventName: 'buses', onData: applyBuses, poll: () => routeApi.getBuses(routeId.value).then(applyBuses).catch(() => {}) })
  sse.start()
  await loadArrival()
  arrivalTimer = setInterval(loadArrival, 30000)
  scrollToMine()
}
onMounted(() => {
  init()
  if (auth.isLoggedIn && !favorites.loaded) favorites.load().catch(() => {})
})
onBeforeUnmount(() => {
  sse && sse.stop()
  clearInterval(arrivalTimer)
  map.setRouteBuses(null)
})
watch(() => route.params.id, () => init())
</script>

<template>
  <div class="scr">
    <div class="hdr" style="justify-content:space-between;padding-bottom:6px">
      <button class="iconbtn" aria-label="뒤로 가기" @click="router.back()"><Icon name="back" /></button>
      <div v-if="detail" class="row" style="gap:8px;min-width:0">
        <RouteBadge :route="detail" badge-style="font-size:16px;padding:5px 12px" />
        <span class="ellipsis" style="font-size:13px;color:var(--sub)">{{ regionLabel(detail.region) }} {{ typeLabel(detail) }} · {{ detail.destination }} 방면</span>
      </div>
      <button class="iconbtn" aria-label="노선 지도" @click="router.push(`/routes/${routeId}/map`)"><Icon name="routeMap" /></button>
      <button class="iconbtn" :aria-pressed="isFav" aria-label="즐겨찾기" @click="toggleFav"><Icon name="star" :on="isFav" /></button>
    </div>
    <template v-if="detail">
      <div style="display:flex;flex-wrap:wrap;gap:6px 14px;padding:6px 20px 12px;font-size:12px;color:var(--sub)">
        <span>{{ detail.origin }} ⇄ {{ detail.destination }}</span><span>첫차 {{ detail.firstBus || '-' }}</span><span>운행 중 {{ buses.length || detail.runningBuses || 0 }}대</span><span v-if="busStale">{{ buses.length ? '최신 위치가 아닐 수 있어요' : '버스 위치 호출 실패' }}</span>
      </div>
      <IncidentChip v-if="incidents.length" :incident="incidents[0]" style="margin:0 16px 10px;width:auto" @click="router.push(`/transit/incident/${incidents[0].incidentId}`)" />
      <!-- 선택 정류장 요약 -->
      <div class="summary">
        <span class="col" style="gap:2px;min-width:0">
          <span class="ellipsis" style="font-size:12px;color:var(--sub)">선택 정류장 : {{ onRoute ? boardStop.name : '미선택' }}</span>
          <span style="font-size:16px;font-weight:700">{{ onRoute ? (arrival ? (etaText(arrival.arrivalSec) === '곧 도착' ? '곧 도착' : '다음 버스 ' + etaText(arrival.arrivalSec) + ' 후') : '접근 중인 버스 없음') : '목록에서 정류장을 골라 주세요' }}</span>
        </span>
        <span v-if="onRoute && arrival && arrival.remainSeat != null" class="row" style="gap:8px;flex-shrink:0">
          <span class="col seatbox" style="background:#fff"><small style="color:var(--sub)">현재</small><b class="num">{{ arrival.remainSeat }}</b></span>
          <Icon name="arrow" />
          <span class="col seatbox" style="background:var(--accent-soft)"><small>예측</small><b class="num" :style="predColor">{{ arrival.predictedSeat ?? '-' }}</b></span>
        </span>
        <Pill v-else-if="onRoute && arrival" :bg="crowd[0]" :dot="crowd[1]" pill-style="padding:6px 10px;flex-shrink:0">혼잡도 {{ arrival.congestion || '보통' }}</Pill>
      </div>
      <!-- 정류장 타임라인 -->
      <div ref="listEl" class="scroll" style="padding:4px 20px 28px">
        <div v-for="(s, i) in stops" :key="s.stopId + '-' + s.seq" style="display:flex;align-items:stretch;gap:14px;min-height:44px">
          <div style="width:36px;display:flex;flex-direction:column;align-items:center;position:relative;flex-shrink:0">
            <span style="width:4px;flex:1" :style="`background:${i ? '#C9D4E6' : 'transparent'}`"></span>
            <span
              style="border-radius:50%;flex-shrink:0"
              :style="String(s.stopId) === String(boardStopId) ? 'width:18px;height:18px;background:#FFBE87;border:3px solid #fff;box-shadow:0 0 0 2px #FFBE87' : 'width:12px;height:12px;background:#fff;border:3px solid #4472B8'"
            ></span>
            <span style="width:4px;flex:1" :style="`background:${i < stops.length - 1 ? '#C9D4E6' : 'transparent'}`"></span>
            <span v-if="busOf(s)" class="busbox" :style="`width:${busOf(s).remainSeat != null ? 40 : 30}px;background:${color}`">
              <span v-html="busIcon"></span><span v-if="busOf(s).remainSeat != null" style="font-size:11px;font-weight:800">{{ busOf(s).remainSeat }}</span>
            </span>
          </div>
          <button type="button" :data-mine="String(s.stopId) === String(boardStopId) ? '1' : null" class="stoprow" @click="selectStop(s)">
            <span class="col" style="gap:1px;min-width:0">
              <span class="ellipsis" :style="String(s.stopId) === String(boardStopId) ? 'font-size:16px;font-weight:800;color:#10294E' : 'font-size:14px;font-weight:500;color:#35496B'">{{ s.name }}</span>
              <span style="font-size:11px;color:var(--cap)">{{ s.stopNumber }}{{ s.direction ? ' · ' + s.direction : '' }}</span>
            </span>
            <Pill v-if="String(s.stopId) === String(boardStopId)" bg="#FFBE87" color="#fff" pill-style="padding:3px 8px">선택 정류장</Pill>
          </button>
        </div>
        <div style="padding:14px 0 0 50px;font-size:12px;color:var(--cap)">종점 · {{ detail.destination }} (정류장 {{ stops.length }}개)</div>
      </div>
    </template>
  </div>
</template>

<style scoped>
.summary { margin: 0 16px 10px; padding: 14px 16px; border-radius: 16px; background: var(--surf); display: flex; align-items: center; justify-content: space-between; gap: 12px; text-align: left; flex-shrink: 0; }
/* 현재·예측 좌석 칸 — 한눈에 들어오게 조금 크게 */
.seatbox { align-items: center; padding: 8px 14px; border-radius: 12px; min-width: 52px; }
.seatbox small { font-size: 11px; }
.seatbox b { font-size: 24px; font-weight: 800; line-height: 1.1; }
.busbox { position: absolute; left: -2px; top: 50%; transform: translateY(-50%); height: 26px; border-radius: 8px; color: #fff; display: flex; align-items: center; justify-content: center; gap: 3px; box-shadow: 0 2px 6px rgba(68,114,184,.35); }
.stoprow { flex: 1; display: flex; align-items: center; justify-content: space-between; padding: 5px 0; border-bottom: 1px solid var(--surf); min-width: 0; text-align: left; }
</style>
