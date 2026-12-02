<!-- 노선 지도 — 검색에서 고른 버스 한 노선의 전체 경로와 실시간 버스 위치 (FR-03).
     /routes/{id}/path 의 전체 형상을 노선색 선 하나로 그리고 선 안에 흐르는 진행 방향 화살표(MapMarkers 의 RouteFlowLayer),
     정류장 핀, 버스 마커(SSE /stream/routes/{id}, 30초 폴링 폴백), 기점·종점 핀. 하단 시트에 정류장 수·운행 대수. -->
<script setup>
import { ref, computed, onMounted, onBeforeUnmount } from 'vue'
import { useRouter, useRoute } from 'vue-router'
import Icon from '@/components/common/Icon.vue'
import RouteBadge from '@/components/common/RouteBadge.vue'
import TmapContainer from '@/components/map/TmapContainer.vue'
import MapMarkers from '@/components/map/MapMarkers.vue'
import { useMapStore } from '@/stores/map'
import { useToast } from '@/composables/useToast'
import { useSse } from '@/composables/useSse'
import * as routeApi from '@/api/route'
import { routeColor } from '@/utils/format'

const router = useRouter()
const route = useRoute()
const map = useMapStore()
const { toast } = useToast()

const routeId = computed(() => route.params.id)
const detail = ref(null) // Route + { stops }
const points = ref([]) // 전체 형상 [{lat,lng}]
const buses = ref([])
const tmap = ref(null)
const mapRef = ref(null)
const mapEl = ref(null)
let sse = null

const color = computed(() => routeColor(detail.value))
/** MapMarkers.legs 형태: 노선색 선 하나 (진행 방향 화살표는 MapMarkers 가 버스 구간에 자동으로 넣는다) */
const legs = computed(() => (points.value.length ? [{ mode: 'BUS', color: color.value, points: points.value }] : []))
const stops = computed(() => detail.value?.stops || [])
/** 기점·회차·종점 핀 */
const pins = computed(() => {
  const out = []
  const st = stops.value
  if (!st.length) return out
  const pin = (label, bg) => `<span style="display:inline-block;padding:3px 8px;border-radius:999px;background:${bg};color:#fff;font-size:11px;font-weight:800;white-space:nowrap;box-shadow:0 2px 6px rgba(16,41,78,.3)">${label}</span>`
  out.push({ lat: st[0].lat, lng: st[0].lng, html: pin('기점 · ' + st[0].name, '#10294E') })
  const last = st[st.length - 1]
  out.push({ lat: last.lat, lng: last.lng, html: pin('종점 · ' + last.name, '#C8303C') })
  return out
})
const busesForMap = computed(() => buses.value.map((b) => ({ ...b, number: detail.value?.number, color: color.value, typeGroup: detail.value?.typeGroup })))
const center = computed(() => stops.value[0] ? { lat: stops.value[0].lat, lng: stops.value[0].lng } : { ...map.center })

function onReady(m) {
  tmap.value = m
  mapEl.value = mapRef.value?.el || null
  fit()
}
function fit() {
  if (points.value.length && tmap.value) mapRef.value?.fitBounds(points.value)
}
function onStopClick(s) {
  map.selectStop(s)
  router.push(`/stops/${s.stopId}`)
}
onMounted(async () => {
  try {
    const [d, p] = await Promise.all([routeApi.getRoute(routeId.value), routeApi.getPath(routeId.value)])
    detail.value = d
    points.value = p.points || []
    fit()
  } catch (e) {
    toast(e?.message || '노선을 불러오지 못했어요')
  }
  sse = useSse({ url: routeApi.busStreamUrl(routeId.value), eventName: 'buses', onData: (d) => (buses.value = d?.buses || []), poll: () => routeApi.getBuses(routeId.value).then((d) => (buses.value = d?.buses || [])).catch(() => {}) })
  sse.start?.()
})
onBeforeUnmount(() => sse?.stop?.())
</script>

<template>
  <div class="scr" style="padding:0;background:#EAF0F7">
    <TmapContainer ref="mapRef" :center="center" :zoom="13" @ready="onReady">
      <MapMarkers :map="tmap" :container="mapEl" :stops="stops" :buses="busesForMap" :legs="legs" :pin-point="pins" @stop-click="onStopClick" />
    </TmapContainer>
    <div class="hdrbar">
      <button class="iconbtn" aria-label="뒤로 가기" @click="router.back()"><Icon name="back" /></button>
      <span class="row" style="flex:1;min-width:0;gap:8px;justify-content:center">
        <RouteBadge v-if="detail" :route="detail" badge-style="font-size:14px;padding:4px 10px" />
        <span v-if="detail" class="ellipsis" style="font-size:13px;color:var(--sub)">{{ detail.origin }} ⇄ {{ detail.destination }}</span>
      </span>
      <span style="width:44px"></span>
    </div>
    <div class="sheet" style="gap:8px;max-height:40%">
      <span class="handle"></span>
      <div class="row" style="gap:10px;font-size:13px">
        <span style="width:34px;height:8px;border-radius:4px;flex-shrink:0" :style="`background:${color}`"></span>
        <span class="ellipsis" style="color:var(--body)">{{ detail ? `${detail.origin} → ${detail.destination} → ${detail.origin}` : '' }}</span>
      </div>
      <span style="font-size:11px;color:var(--cap)">선 안의 화살표가 버스 진행 방향 · 정류장 {{ stops.length }}개 · 운행 중 {{ buses.length }}대</span>
    </div>
  </div>
</template>

<style scoped>
.hdrbar { position: absolute; left: 0; right: 0; top: 0; padding: var(--safe-top) 8px 10px; background: #fff; border-bottom: 1px solid var(--line2); display: flex; align-items: center; gap: 4px; z-index: 5; }
</style>
