<!-- 경로 지도 (이례상황 범위) — 프로토타입 V.routemap: 지도에 이례상황 범위(POINT 원/LINE 점선/POLYGON) + 경로 구간 + 출발·도착, 하단 카드(제목·영향 구간·시간·우회) (FR-11) -->
<script setup>
import { ref, computed, onMounted } from 'vue'
import { useRouter, useRoute } from 'vue-router'
import TmapContainer from '@/components/map/TmapContainer.vue'
import MapMarkers from '@/components/map/MapMarkers.vue'
import IncidentLayer from '@/components/map/IncidentLayer.vue'
import Icon from '@/components/common/Icon.vue'
import { useSearchStore } from '@/stores/search'
import { useMapStore } from '@/stores/map'
import { getIncident } from '@/api/incident'
import { isoToHHMM } from '@/utils/time'
import { itineraryPins, drawableLegs, itineraryPoints } from '@/composables/useItineraryDraw'

const router = useRouter()
const route = useRoute()
const search = useSearchStore()
const map = useMapStore()

const mapRef = ref(null)
const tmap = ref(null)
const mapEl = ref(null)
const incident = ref(null) // Incident + { impacts }
const center = ref({ ...map.center })

const o = computed(() => search.origin?.name || '출발')
const d = computed(() => search.dest?.name || '도착')
const legs = computed(() => search.selectedItinerary?.legs || [])
/** 이 경로의 버스 노선에 걸린 영향 (없으면 첫 impact) */
const impact = computed(() => {
  const imps = incident.value?.impacts || []
  const routeIds = legs.value.filter((l) => l.mode === 'BUS').map((l) => String(l.routeId))
  return imps.find((i) => routeIds.includes(String(i.routeId))) || imps[0] || null
})
const timeText = computed(() => {
  const i = incident.value
  if (!i) return ''
  return `오늘 ${isoToHHMM(i.startsAt)} ~ ${isoToHHMM(i.endsAt)}`
})
/** 출발·도착·탑승·하차 점 마커 — useItineraryDraw 공통 */
const pins = computed(() => itineraryPins(legs.value))
const legsForMap = computed(() => drawableLegs(legs.value))
const incidentsForMap = computed(() => (incident.value ? [incident.value] : []))

function onReady(m) {
  tmap.value = m
  mapEl.value = mapRef.value?.el || null
  fit()
}
function fit() {
  const pts = [...itineraryPoints(legs.value), ...(incident.value?.geometry?.points || [])]
  if (pts.length) mapRef.value?.fitBounds(pts)
}
onMounted(async () => {
  try {
    incident.value = await getIncident(route.params.id)
    const g = incident.value.geometry?.points?.[0]
    if (g) center.value = { lat: g.lat, lng: g.lng }
  } catch (e) {
    incident.value = null
  }
  fit()
})
</script>

<template>
  <div class="scr" style="padding:0;background:#EAF0F7">
    <TmapContainer ref="mapRef" :center="center" :zoom="14" @ready="onReady">
      <MapMarkers :map="tmap" :container="mapEl" :legs="legsForMap" :pin-point="pins" :incidents="incidentsForMap" />
      <IncidentLayer :map="tmap" :container="mapEl" :incidents="incidentsForMap" />
    </TmapContainer>
    <div class="hdrbar">
      <button class="iconbtn" aria-label="뒤로 가기" @click="router.push('/transit')"><Icon name="back" /></button>
      <span class="ellipsis" style="flex:1;font-size:15px;font-weight:700;text-align:center">{{ o }} → {{ d }}</span>
      <span style="width:44px"></span>
    </div>
    <div class="infocard">
      <template v-if="incident">
        <span class="row" style="gap:8px"><span style="width:12px;height:12px;border-radius:3px;background:#FF3B4E;opacity:.6;flex-shrink:0"></span><span style="font-size:15px;font-weight:800">{{ incident.title }}</span></span>
        <span v-if="impact" style="font-size:13px;color:var(--body)">{{ impact.number }}번 · {{ impact.fromStop?.name }} 정류장 → {{ impact.toStop?.name }} 정류장 사이 버스 구간</span>
        <span v-else style="font-size:13px;color:var(--body)">{{ incident.placeText }}</span>
        <span class="row" style="gap:12px;font-size:12px;color:var(--sub);flex-wrap:wrap">
          <span class="num">{{ timeText }}</span><span>·</span>
          <b style="color:#C8303C;font-size:14px">{{ incident.kindLabel }}</b><span>지연/우회 가능</span>
        </span>
        <span v-if="incident.detourText || impact?.detourText" style="font-size:12px;color:var(--navy);font-weight:500">우회 · {{ incident.detourText || impact?.detourText }}</span>
        <span style="font-size:11px;color:var(--cap)">출처 · {{ incident.sourceLabel }}</span>
      </template>
      <span v-else style="font-size:13px;color:var(--sub)">이례상황 정보를 불러오는 중…</span>
    </div>
  </div>
</template>

<style scoped>
.hdrbar { position: absolute; left: 0; right: 0; top: 0; padding: var(--safe-top) 8px 10px; background: #fff; border-bottom: 1px solid var(--line2); display: flex; align-items: center; gap: 4px; z-index: 5; }
.infocard { position: absolute; left: 12px; right: 12px; bottom: calc(24px + var(--safe-bottom)); padding: 14px 16px; border-radius: 18px; background: #fff; box-shadow: 0 10px 30px rgba(16,41,78,.2); display: flex; flex-direction: column; gap: 6px; z-index: 5; }
</style>
