<!-- 지하철역 상세 — 프로토타입 V.station: 호선 배지 카드(실시간 도착), "이 역에서 갈아타는 버스정류장" 카드(대표 버스 현재→예측) (FR-02) -->
<script setup>
import { ref, computed, onMounted, onBeforeUnmount } from 'vue'
import { useRouter, useRoute } from 'vue-router'
import TopBar from '@/components/common/TopBar.vue'
import Icon from '@/components/common/Icon.vue'
import RouteBadge from '@/components/common/RouteBadge.vue'
import EmptyNote from '@/components/common/EmptyNote.vue'
import * as stationApi from '@/api/station'
import * as stopApi from '@/api/stop'
import { useMapStore } from '@/stores/map'
import { etaText, arrivingOnly } from '@/utils/format'

const router = useRouter()
const route = useRoute()
const map = useMapStore()
const station = ref(null) // Station + { nearbyStops }
const arrivals = ref([])
const stale = ref(false)
const nearby = ref([]) // [{ stop, bus }]
let timer = null

const lineColor = computed(() => station.value?.lineColor || '#5A6B86')

async function loadArrivals() {
  try {
    const res = await stationApi.getStationArrivals(route.params.id)
    arrivals.value = res.arrivals || []
    stale.value = !!res.stale
  } catch (e) {
    arrivals.value = []
  }
}
/** 주변 정류장 최대 3곳의 대표 버스(좌석 있는 첫 버스 → 첫 버스) */
async function loadNearby() {
  const stops = (station.value?.nearbyStops || []).slice(0, 3)
  nearby.value = await Promise.all(
    stops.map(async (stop) => {
      try {
        const res = await stopApi.getArrivals(stop.stopId, 'ALL')
        const all = res.arrivals || []
        const live = arrivingOnly(all) // NO_BUS 행 제외
        return { stop, bus: live.find((a) => a.remainSeat != null) || live[0] || null }
      } catch (e) {
        return { stop, bus: null }
      }
    }),
  )
}
function goStop(stop) {
  map.setFocus({ lat: stop.lat, lng: stop.lng, stopId: stop.stopId })
  router.push(`/stops/${stop.stopId}`)
}
onMounted(async () => {
  try {
    station.value = await stationApi.getStation(route.params.id)
  } catch (e) {
    station.value = null
  }
  await Promise.all([loadArrivals(), loadNearby()])
  timer = setInterval(loadArrivals, 60000) // 지하철 도착은 1분 갱신
})
onBeforeUnmount(() => clearInterval(timer))
</script>

<template>
  <div class="scr gray">
    <TopBar :title="station?.name || '지하철역'" :sub="station ? `지하철역 · ${station.line}` : ''" center back="/map" />
    <div class="scroll col" style="gap:12px;padding:10px 16px 28px">
      <div class="card" style="gap:10px;padding:14px 16px" :style="`border-left:4px solid ${lineColor}`">
        <div class="row" style="justify-content:space-between">
          <span class="row" style="gap:8px">
            <span style="padding:3px 9px;border-radius:6px;color:#fff;font-size:12px;font-weight:800" :style="`background:${lineColor}`">{{ station?.line || '—' }}</span>
            <span style="font-size:14px;font-weight:700">실시간 도착</span>
          </span>
          <span style="font-size:11px;color:var(--cap)">서울열린데이터광장 · 1분 갱신{{ stale ? ' · 마지막 정상값' : '' }}</span>
        </div>
        <div v-for="(a, i) in arrivals" :key="i" class="row" style="justify-content:space-between;padding:10px 0;border-top:1px solid var(--surf)">
          <span style="font-size:14px;font-weight:500">{{ a.direction }}{{ a.destination ? ' · ' + a.destination + ' 방면' : '' }}{{ a.congestion ? ' · ' + a.congestion : '' }}</span>
          <b class="num" style="font-size:22px;font-weight:800;color:var(--primary)">{{ etaText(a.arrivalSec) }}</b>
        </div>
        <div v-if="!arrivals.length" style="padding:10px 0;border-top:1px solid var(--surf);font-size:13px;color:var(--sub)">도착 정보가 없어요</div>
      </div>
      <div class="col" style="gap:8px">
        <span style="font-size:13px;font-weight:700;color:var(--sub);padding:0 4px">이 역에서 갈아타는 버스정류장</span>
        <button v-for="n in nearby" :key="n.stop.stopId" type="button" class="card" style="gap:4px;padding:12px 16px" @click="goStop(n.stop)">
          <div class="row" style="justify-content:space-between">
            <span style="font-size:15px;font-weight:700">{{ n.stop.name }} 정류장 <span style="font-size:11px;font-weight:400;color:var(--sub)">버스정류장 · {{ n.stop.stopNumber }}</span></span>
            <Icon name="chev" />
          </div>
          <span v-if="n.bus" class="row" style="gap:8px;font-size:12px;color:var(--sub)">
            <RouteBadge :route="n.bus" badge-style="font-size:11px;padding:2px 7px" />
            <span>{{ etaText(n.bus.arrivalSec) }} · {{ n.bus.remainSeat != null ? `현재 ${n.bus.remainSeat}/${n.bus.capacity || 45}석 → 예측 ${n.bus.predictedSeat ?? '-'}석` : '혼잡도 ' + (n.bus.congestion || '보통') }}</span>
          </span>
        </button>
        <EmptyNote v-if="!nearby.length" padding="22px" :size="13">주변 버스정류장 정보가 없어요</EmptyNote>
      </div>
    </div>
  </div>
</template>
