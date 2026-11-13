<!-- 경로 지도 — 경로 카드 "지도에서 보기": 선택 경로를 TMAP 에 그린다 (도보 회색 점선, 버스 노선색, 지하철 호선색, 출발/도착/환승 핀), 하단 시트에 구간 세로 목록 + "경로 목록으로" (FR-02) -->
<script setup>
import { ref, computed, onMounted } from 'vue'
import { useRouter, useRoute } from 'vue-router'
import TmapContainer from '@/components/map/TmapContainer.vue'
import MapMarkers from '@/components/map/MapMarkers.vue'
import Icon from '@/components/common/Icon.vue'
import TdyButton from '@/components/common/TdyButton.vue'
import LegList from '@/components/transit/LegList.vue'
import { useSearchStore } from '@/stores/search'
import { useMapStore } from '@/stores/map'
import { useToast } from '@/composables/useToast'
import { itineraryPins, drawableLegs, itineraryPoints } from '@/composables/useItineraryDraw'
import { isoToHHMM } from '@/utils/time'

const router = useRouter()
const route = useRoute()
const search = useSearchStore()
const map = useMapStore()
const { toast } = useToast()

const mapRef = ref(null)
const tmap = ref(null)
const mapEl = ref(null)

const index = computed(() => Number(route.params.index))
/** 스토어에 있는 경로만 쓴다 (재조회 없음). 없으면 경로 목록으로 돌려보낸다 */
const itinerary = computed(() => search.itineraries[index.value] || null)
const legs = computed(() => itinerary.value?.legs || [])
const legsForMap = computed(() => drawableLegs(legs.value))
const pins = computed(() => itineraryPins(legs.value))
const o = computed(() => search.origin?.name || '출발')
const d = computed(() => search.dest?.name || '도착')
/** 첫 좌표가 있으면 그곳을 초기 중심으로 (fitBounds 전 깜빡임 방지) */
const center = computed(() => itineraryPoints(legs.value)[0] || { ...map.center })
const hhmm = (v) => (!v ? '' : /^\d{2}:\d{2}$/.test(v) ? v : isoToHHMM(v))
const summary = computed(() => {
  const it = itinerary.value
  if (!it) return ''
  const t = it.totalMin >= 60 ? `${Math.floor(it.totalMin / 60)}시간${it.totalMin % 60 ? ' ' + (it.totalMin % 60) + '분' : ''}` : `${it.totalMin}분`
  return `${t} · ${hhmm(it.arriveAt)} 도착 · 환승 ${it.transfers ?? 0}회`
})

function onReady(m) {
  tmap.value = m
  mapEl.value = mapRef.value?.el || null
  fit()
}
function fit() {
  const pts = itineraryPoints(legs.value)
  if (pts.length) mapRef.value?.fitBounds(pts)
}
function openLeg(l) {
  if (l.mode === 'BUS' && l.routeId) router.push(`/routes/${l.routeId}`)
}
onMounted(() => {
  if (!itinerary.value) {
    toast('경로 정보가 없어요. 다시 검색해 주세요')
    router.replace('/transit')
    return
  }
  search.selectItinerary(index.value)
  if (!legsForMap.value.length) toast('이 경로는 지도에 그릴 좌표가 없어요')
})
</script>

<template>
  <div class="scr" style="padding:0;background:#EAF0F7">
    <TmapContainer ref="mapRef" :center="center" :zoom="14" @ready="onReady">
      <MapMarkers :map="tmap" :container="mapEl" :legs="legsForMap" :pin-point="pins" />
    </TmapContainer>
    <div class="hdrbar">
      <button class="iconbtn" aria-label="뒤로 가기" @click="router.push('/transit')"><Icon name="back" /></button>
      <span class="col" style="flex:1;min-width:0;align-items:center;gap:1px">
        <span class="ellipsis" style="max-width:100%;font-size:15px;font-weight:700">{{ o }} → {{ d }}</span>
        <span class="num" style="font-size:11px;color:var(--sub)">{{ summary }}</span>
      </span>
      <span style="width:44px"></span>
    </div>
    <!-- 하단 시트: 구간 세로 목록 + 경로 목록으로 -->
    <div class="sheet" style="gap:10px;max-height:52%">
      <span class="handle"></span>
      <div class="scroll" style="min-height:0;overflow:auto">
        <LegList :legs="legs" compact @leg-click="openLeg" />
      </div>
      <TdyButton variant="outline" style="height:44px;border-radius:12px;font-size:14px;flex-shrink:0" @click="router.push('/transit')">경로 목록으로</TdyButton>
    </div>
  </div>
</template>

<style scoped>
.hdrbar { position: absolute; left: 0; right: 0; top: 0; padding: var(--safe-top) 8px 10px; background: #fff; border-bottom: 1px solid var(--line2); display: flex; align-items: center; gap: 4px; z-index: 5; }
</style>
