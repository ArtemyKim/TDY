<!-- 일정 지도 — 저장된 경로(도보 점선·버스/지하철 색 선·핀)와 **그날의 이례상황**(/incidents?date=)을 함께 그린다.
     종류별 색 토글(ui.incidentColors)은 지도 메인과 같은 설정을 따른다. 이례상황 마커를 누르면 상세 지도로 (FR-02, FR-11) -->
<script setup>
import { ref, computed, onMounted } from 'vue'
import { useRouter, useRoute } from 'vue-router'
import TmapContainer from '@/components/map/TmapContainer.vue'
import MapMarkers from '@/components/map/MapMarkers.vue'
import IncidentLayer from '@/components/map/IncidentLayer.vue'
import Icon from '@/components/common/Icon.vue'
import TdyButton from '@/components/common/TdyButton.vue'
import LegList from '@/components/transit/LegList.vue'
import IncidentChip from '@/components/incident/IncidentChip.vue'
import { useScheduleStore } from '@/stores/schedule'
import { useMapStore } from '@/stores/map'
import { useUiStore } from '@/stores/ui'
import { useToast } from '@/composables/useToast'
import { itineraryPins, drawableLegs, itineraryPoints } from '@/composables/useItineraryDraw'
import { listIncidents } from '@/api/incident'
import { incidentColor } from '@/utils/incidents'

const router = useRouter()
const route = useRoute()
const schedules = useScheduleStore()
const map = useMapStore()
const ui = useUiStore()
const { toast } = useToast()

const mapRef = ref(null)
const tmap = ref(null)
const mapEl = ref(null)

const schedule = computed(() => schedules.get(route.params.id))
const legs = computed(() => schedule.value?.itinerary?.legs || [])
const legsForMap = computed(() => drawableLegs(legs.value))
const pins = computed(() => itineraryPins(legs.value))
const center = computed(() => itineraryPoints(legs.value)[0] || { ...map.center })
const dateLabel = computed(() => {
  if (!schedule.value) return ''
  const d = new Date(schedule.value.date + 'T00:00:00')
  return `${d.getMonth() + 1}/${d.getDate()} (${['일', '월', '화', '수', '목', '금', '토'][d.getDay()]}) ${schedule.value.time} 출발`
})

/* 그날 이례상황: 전체를 그리고, 일정 경로의 버스 노선에 걸린 것은 칩으로 */
const incidents = ref([])
const routeIds = computed(() => {
  const ids = new Set()
  for (const l of legs.value) for (const r of l.routes || []) if (r.routeId != null) ids.add(String(r.routeId))
  return ids
})
const onMyRoute = computed(() => incidents.value.filter((i) => (i.affectedRouteIds || []).some((r) => routeIds.value.has(String(r)))))
const incidentColorFn = computed(() => (ui.incidentColors ? (inc) => incidentColor(inc.kind, true) : null))
async function loadIncidents() {
  try {
    const res = await listIncidents({ date: schedule.value.date })
    incidents.value = Array.isArray(res) ? res : []
  } catch (e) {
    incidents.value = []
  }
}

function onReady(m) {
  tmap.value = m
  mapEl.value = mapRef.value?.el || null
  const pts = itineraryPoints(legs.value)
  if (pts.length) mapRef.value?.fitBounds(pts)
}
function openLeg(l) {
  if (l.mode === 'BUS' && l.routeId) router.push(`/routes/${l.routeId}`)
}
onMounted(async () => {
  try { await schedules.ensureLoaded() } catch (e) { /* 아래에서 "찾을 수 없어요" */ }
  if (!schedule.value) { toast('일정을 찾을 수 없어요'); return router.replace('/schedules') }
  if (!schedule.value.itinerary) { toast('이 일정에는 경로가 없어요. 수정에서 경로를 골라 주세요'); return router.replace(`/schedules/${schedule.value.id}`) }
  loadIncidents()
})
</script>

<template>
  <div v-if="schedule" class="scr" style="padding:0;background:#EAF0F7">
    <TmapContainer ref="mapRef" :center="center" :zoom="14" @ready="onReady">
      <MapMarkers :map="tmap" :container="mapEl" :legs="legsForMap" :pin-point="pins" :incidents="incidents" :incident-color-fn="incidentColorFn" @incident-click="(i) => router.push(`/transit/incident/${i.id}`)" />
      <IncidentLayer :map="tmap" :container="mapEl" :incidents="incidents" :color-fn="incidentColorFn" />
    </TmapContainer>
    <div class="hdrbar">
      <button class="iconbtn" aria-label="뒤로 가기" @click="router.push(`/schedules?date=${schedule.date}`)"><Icon name="back" /></button>
      <span class="col" style="flex:1;min-width:0;align-items:center;gap:1px">
        <span class="ellipsis" style="max-width:100%;font-size:15px;font-weight:700">{{ schedule.title }}</span>
        <span class="num" style="font-size:11px;color:var(--sub)">{{ dateLabel }} · {{ schedule.from?.name }} → {{ schedule.to?.name }}</span>
      </span>
      <button class="iconbtn" aria-label="일정 수정" @click="router.push(`/schedules/${schedule.id}`)"><Icon name="gear" /></button>
    </div>
    <div class="sheet" style="gap:10px;max-height:52%">
      <span class="handle"></span>
      <IncidentChip v-if="onMyRoute.length" :incident="onMyRoute[0]" prefix="이 일정 경로에 이례상황 있음" :count="onMyRoute.length" @click="router.push(`/transit/incident/${onMyRoute[0].id}`)" />
      <span v-else-if="incidents.length" style="font-size:12px;color:var(--sub)">이날 이례상황 {{ incidents.length }}건 · 이 경로의 노선에는 걸리지 않아요</span>
      <span v-else style="font-size:12px;color:var(--sub)">이날 등록된 이례상황이 아직 없어요 (집회 공지는 당일 아침에 올라와요)</span>
      <div class="scroll" style="min-height:0;overflow:auto">
        <LegList :legs="legs" compact @leg-click="openLeg" />
      </div>
      <TdyButton variant="outline" style="height:44px;border-radius:12px;font-size:14px;flex-shrink:0" @click="router.push(`/schedules?date=${schedule.date}`)">일정 목록으로</TdyButton>
    </div>
  </div>
</template>

<style scoped>
.hdrbar { position: absolute; left: 0; right: 0; top: 0; padding: var(--safe-top) 8px 10px; background: #fff; border-bottom: 1px solid var(--line2); display: flex; align-items: center; gap: 4px; z-index: 5; }
</style>
