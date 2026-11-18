<!-- 장소 선택 — 프로토타입 V.place: 지도 + 시트(장소 배지·주소·주변 정류장 칩·출발지로/도착지로·지도에서 직접 찍기), 핀 모드(중앙 핀, 역지오코딩 안내, 이 위치를 출발지/도착지로) (FR-02) -->
<script setup>
import { ref, computed, onMounted, watch } from 'vue'
import { useRouter, useRoute } from 'vue-router'
import TmapContainer from '@/components/map/TmapContainer.vue'
import MapMarkers from '@/components/map/MapMarkers.vue'
import FloatButton from '@/components/common/FloatButton.vue'
import Icon from '@/components/common/Icon.vue'
import { useSearchStore, MY_LOCATION } from '@/stores/search'
import { useMapStore } from '@/stores/map'
import { useFavoriteStore } from '@/stores/favorite'
import { useGeolocation } from '@/composables/useGeolocation'
import { useToast } from '@/composables/useToast'
import { useRequireLogin } from '@/composables/useRequireLogin'
import { reverseGeocode } from '@/api/search'
import { nearbyStops } from '@/api/stop'
import { distanceM } from '@/utils/geo'
import { walkMin } from '@/utils/format'

const router = useRouter()
const route = useRoute()
const search = useSearchStore()
const map = useMapStore()
const favorites = useFavoriteStore()
const geo = useGeolocation()
const { toast } = useToast()
const { requireLogin } = useRequireLogin()

const mapRef = ref(null)
const tmap = ref(null)
const mapEl = ref(null)

/** 기준 장소: query 로 받은 장소 또는 내 위치 */
const isMe = computed(() => !route.query.name)
const place = ref({ name: '내 위치', address: '현재 위치를 찾는 중…', lat: null, lng: null })
const center = ref({ ...map.center })
const near = ref([]) // 주변 정류장 (도보 분 포함)

/** 모드: normal | pin. pinFor: 'origin'|'dest'|null (검색의 "지도에서 직접 찍기"에서 왔을 때) */
const mode = ref(route.query.pin ? 'pin' : 'normal')
const pinFor = ref(route.query.pin || null)
const pinInfo = ref({ near: '위치를 읽는 중…', offset: '', lat: '', lng: '', nearestStop: null })
let pinCenter = null // 핀 모드에서 마지막으로 찍은 좌표
const pinMarker = ref([]) // 지도에 찍힌 핀 [{lat,lng,html}] (MapMarkers pinPoint)
// 물방울 핀 — 끝(data-anchor, 크기 0)이 찍은 좌표에 정확히 닿는다. 34px 정사각형(box-sizing:border-box)을 -45° 돌리면 끝점은 위에서 17+17√2 ≈ 41px
const PIN_HTML = '<div style="position:relative;width:34px;height:44px"><div style="position:absolute;left:0;top:0;width:34px;height:34px;border-radius:50% 50% 50% 0;transform:rotate(-45deg);background:#4472B8;border:3px solid #fff;box-shadow:0 6px 14px rgba(16,41,78,.35)"></div><div style="position:absolute;left:12px;top:39px;width:10px;height:4px;border-radius:50%;background:rgba(16,41,78,.3)"></div><span data-anchor style="position:absolute;left:17px;top:41px;width:0;height:0"></span></div>'

const badge = computed(() => (isMe.value ? { text: '내 위치', bg: '#DCE3F0', color: '#4472B8' } : { text: '장소', bg: '#FFDEB3', color: '#10294E' }))
const isFav = computed(() => place.value.lat != null && favorites.isFavPlace(place.value.lat, place.value.lng))
const markers = computed(() => near.value.map((s) => ({ ...s })))

async function loadNear(lat, lng) {
  try {
    const stops = await nearbyStops(lat, lng, 500)
    near.value = (stops || []).slice(0, 3).map((s) => ({ ...s, walk: walkMin(s.distanceM ?? distanceM({ lat, lng }, s)) }))
  } catch (e) {
    near.value = []
  }
}

onMounted(async () => {
  if (isMe.value) {
    const p = await geo.locate()
    if (!p.fallback) map.setMe({ lat: p.lat, lng: p.lng })
    place.value = { name: '내 위치', address: p.fallback ? '위치를 가져오지 못했어요 · 지도 중심 기준' : '현재 위치', lat: p.lat, lng: p.lng }
    // 주소는 역지오코딩으로 보강
    reverseGeocode(p.lat, p.lng).then((r) => { if (r?.address) place.value.address = r.address }).catch(() => {})
  } else {
    place.value = { name: route.query.name, address: route.query.address || '', lat: Number(route.query.lat), lng: Number(route.query.lng) }
  }
  center.value = { lat: place.value.lat, lng: place.value.lng }
  mapRef.value?.setCenter(center.value.lat, center.value.lng, 16)
  loadNear(place.value.lat, place.value.lng)
  if (mode.value === 'pin') updatePin(center.value)
})

function onReady(m) {
  tmap.value = m
  mapEl.value = mapRef.value?.el || null
}

/* ---------- 핀 모드: 지도를 클릭한 자리에 핀 → 역지오코딩 (웹이므로 지도 이동 대신 클릭) ---------- */
function onMoveEnd(c) {
  map.setCenter(c)
}
function onMapClick(c) {
  if (mode.value !== 'pin') return
  updatePin(c)
}
/** 기준 장소에서의 방향·거리 문구 (프로토타입 "동쪽 120m · 북쪽 40m") */
function offsetText(c) {
  const base = place.value
  if (base.lat == null) return ''
  const ns = Math.round(distanceM({ lat: base.lat, lng: base.lng }, { lat: c.lat, lng: base.lng }))
  const ew = Math.round(distanceM({ lat: base.lat, lng: base.lng }, { lat: base.lat, lng: c.lng }))
  if (ns < 5 && ew < 5) return `${base.name} 바로 위`
  const parts = []
  if (ew >= 5) parts.push(`${c.lng > base.lng ? '동' : '서'}쪽 ${ew}m`)
  if (ns >= 5) parts.push(`${c.lat > base.lat ? '북' : '남'}쪽 ${ns}m`)
  return parts.join(' · ')
}
async function updatePin(c) {
  pinCenter = c
  pinMarker.value = [{ lat: c.lat, lng: c.lng, html: PIN_HTML }]
  pinInfo.value = { ...pinInfo.value, offset: offsetText(c), lat: c.lat.toFixed(5), lng: c.lng.toFixed(5) }
  try {
    const r = await reverseGeocode(c.lat, c.lng)
    pinInfo.value = { ...pinInfo.value, near: r.address || `${c.lat.toFixed(5)}, ${c.lng.toFixed(5)}`, nearestStop: r.nearestStop || null }
  } catch (e) {
    pinInfo.value = { ...pinInfo.value, near: `${c.lat.toFixed(5)}, ${c.lng.toFixed(5)}` }
  }
}
function enterPin() {
  mode.value = 'pin'
  pinFor.value = null
  updatePin(mapRef.value?.getCenter() || center.value)
}
function exitPin() {
  mode.value = 'normal'
  pinFor.value = null
  pinMarker.value = []
}
function mapReset() {
  mapRef.value?.setCenter(center.value.lat, center.value.lng, 16)
  if (mode.value === 'pin') updatePin(center.value)
}
function usePin(which) {
  const c = pinCenter || mapRef.value?.getCenter() || center.value
  const p = { name: '지도 위치 · ' + pinInfo.value.near, lat: c.lat, lng: c.lng, type: 'PIN' }
  if (which === 'origin') search.setOrigin(p)
  else search.setDest(p)
  toast((which === 'origin' ? '출발지' : '도착지') + '를 지도 위치로 설정했어요')
  router.replace('/directions')
}

/* ---------- 일반 모드 ---------- */
function placePoint() {
  if (isMe.value) return { ...MY_LOCATION, lat: place.value.lat, lng: place.value.lng }
  return { name: place.value.name, lat: place.value.lat, lng: place.value.lng, type: 'PLACE' }
}
function setOrigin() {
  search.setOrigin(placePoint())
  toast('출발지: ' + placePoint().name)
  router.push('/directions')
}
async function setDest() {
  if (isMe.value) return toast('내 위치는 도착지로 지정할 수 없어요')
  search.setDest(placePoint())
  // 출발지가 내 위치면 GPS 로 채운 뒤 바로 경로 찾기 (프로토타입: 도착지로 → 경로 화면)
  if (search.origin.type === 'ME') {
    const p = await geo.locate()
    if (p.fallback) {
      toast(geo.error.value || '현재 위치를 가져오지 못했어요')
      return router.push('/directions')
    }
    search.setOrigin({ ...MY_LOCATION, lat: p.lat, lng: p.lng })
  }
  try {
    await search.findRoutes()
    router.push('/transit')
  } catch (e) {
    toast(e?.message || '경로를 찾지 못했어요')
    router.push('/directions')
  }
}
async function toggleFav() {
  if (!requireLogin()) return
  try {
    const added = await favorites.togglePlace(place.value)
    toast(added ? '장소를 즐겨찾기에 추가했어요' : '즐겨찾기에서 뺐어요')
  } catch (e) {
    toast(e?.message || '즐겨찾기 저장에 실패했어요')
  }
}
function goStop(s) {
  map.setFocus({ lat: s.lat, lng: s.lng, stopId: s.stopId })
  router.push(`/stops/${s.stopId}`)
}
function back() {
  exitPin()
  router.push('/')
}
watch(() => route.query.pin, (v) => { if (v) { mode.value = 'pin'; pinFor.value = v } })
</script>

<template>
  <div class="scr map" style="padding:0">
    <TmapContainer ref="mapRef" :center="center" :zoom="16" @ready="onReady" @moveend="onMoveEnd" @click="onMapClick">
      <MapMarkers :map="tmap" :container="mapEl" :stops="markers" :me="isMe ? map.me : null" :pin-point="pinMarker" @stop-click="goStop" />
    </TmapContainer>
    <!-- 핀 모드: 지도 클릭한 자리에 핀 (MapMarkers pinPoint) + 안내 -->
    <div v-if="mode === 'pin'" class="pin-hint">지도를 클릭(탭)해서 위치를 찍으세요</div>

    <div class="topbar">
      <FloatButton label="검색으로 돌아가기" @click="back"><Icon name="back" /></FloatButton>
      <button type="button" class="row searchbtn" :style="`color:${isMe && mode !== 'pin' ? '#5A6B86' : '#10294E'}`" @click="router.push('/search')">
        <Icon name="search" color="#4472B8" :size="18" /><span class="ellipsis">{{ mode === 'pin' ? '장소 검색으로 돌아가기' : isMe ? '장소나 정류장 검색' : place.name }}</span>
      </button>
      <FloatButton v-if="mode === 'pin'" :label="`${place.name}으로 지도 되돌리기`" @click="mapReset"><Icon name="locate" /></FloatButton>
    </div>

    <!-- 핀 모드 시트 -->
    <div v-if="mode === 'pin'" class="sheet" style="gap:12px">
      <span class="handle"></span>
      <div class="col" style="gap:4px">
        <div class="row" style="gap:6px">
          <span style="padding:2px 7px;border-radius:6px;background:#DCE3F0;color:#4472B8;font-size:11px;font-weight:700;flex-shrink:0">지도에서 찍음</span>
          <h1 class="ellipsis" style="font-size:18px;font-weight:800;letter-spacing:-.4px">{{ pinInfo.near }}</h1>
        </div>
        <div style="font-size:13px;color:var(--sub)">{{ pinInfo.offset }}{{ pinInfo.nearestStop ? ' · 가까운 정류장 ' + pinInfo.nearestStop.name : '' }}</div>
        <div class="num" style="font-size:12px;color:var(--cap)">{{ pinInfo.lat }}, {{ pinInfo.lng }} · 역지오코딩(TMAP)</div>
      </div>
      <button v-if="pinFor" type="button" class="btn p" @click="usePin(pinFor)"><span class="dot10" :style="`background:${pinFor === 'origin' ? '#fff' : '#FFBE87'}`"></span>이 위치를 {{ pinFor === 'origin' ? '출발지' : '도착지' }}로</button>
      <div v-else style="display:grid;grid-template-columns:1fr 1fr;gap:10px">
        <button type="button" class="btn o" @click="usePin('origin')"><span class="dot10" style="background:#4472B8"></span>출발지로</button>
        <button type="button" class="btn p" @click="usePin('dest')"><span class="dot10" style="background:#FFBE87"></span>도착지로</button>
      </div>
      <button type="button" style="font-size:13px;color:var(--sub);text-align:center;padding:4px" @click="exitPin">{{ place.name }} 상세로 돌아가기</button>
    </div>

    <!-- 일반 시트 -->
    <div v-else class="sheet">
      <span class="handle"></span>
      <div style="display:flex;align-items:flex-start;justify-content:space-between;gap:12px">
        <div class="col" style="gap:4px;min-width:0">
          <div class="row" style="gap:6px">
            <span style="padding:2px 7px;border-radius:6px;font-size:11px;font-weight:700;flex-shrink:0" :style="`background:${badge.bg};color:${badge.color}`">{{ badge.text }}</span>
            <h1 class="ellipsis" style="font-size:20px;font-weight:800;letter-spacing:-.4px">{{ place.name }}</h1>
          </div>
          <div style="font-size:13px;color:var(--sub)">{{ place.address }}</div>
          <div v-if="!isMe" style="font-size:12px;color:var(--cap)">도로명주소 · TMAP 장소 검색</div>
        </div>
        <button v-if="isMe" type="button" class="iconbtn" aria-label="내 위치로 지도 되돌리기" style="background:var(--surf)" @click="mapReset"><Icon name="locate" /></button>
        <button v-else type="button" class="iconbtn" :aria-pressed="isFav" aria-label="즐겨찾기" style="background:var(--surf)" @click="toggleFav"><Icon name="star" :on="isFav" /></button>
      </div>
      <div class="col" style="gap:6px">
        <span style="font-size:12px;font-weight:700;color:var(--sub)">주변 버스정류장</span>
        <div v-if="near.length" style="display:flex;gap:8px;overflow-x:auto">
          <button v-for="s in near" :key="s.stopId" type="button" class="chip" @click="goStop(s)"><b>{{ s.name }} 정류장</b><span style="color:var(--sub)">도보 {{ s.walk }}분</span></button>
        </div>
        <span v-else style="font-size:12px;color:var(--cap)">500m 안에 정류장이 없어요</span>
      </div>
      <div style="display:grid;grid-template-columns:1fr 1fr;gap:10px">
        <button type="button" class="btn o" @click="setOrigin"><span class="dot10" style="background:#4472B8"></span>출발지로</button>
        <button type="button" class="btn p" @click="setDest"><span class="dot10" style="background:#FFBE87"></span>도착지로</button>
      </div>
      <button type="button" class="row" style="gap:8px;justify-content:center;height:44px;border-radius:12px;border:1.5px dashed var(--chk-border);font-size:13px;font-weight:500;color:var(--primary)" @click="enterPin"><Icon name="pinI" /><span>지도에서 위치 직접 찍기</span></button>
    </div>
  </div>
</template>

<style scoped>
.topbar { position: absolute; left: 0; right: 0; top: 0; padding: var(--safe-top) 16px 0; display: flex; align-items: center; gap: 8px; z-index: 5; }
.searchbtn { flex: 1; gap: 10px; height: 48px; padding: 0 14px; border-radius: 14px; background: #fff; box-shadow: 0 2px 10px rgba(16,41,78,.12); font-size: 15px; font-weight: 500; text-align: left; min-width: 0; }
/* 중앙 핀: 지도 중심(화면 가운데)에 꼭짓점이 오도록 */
.pin-hint { position: absolute; left: 50%; top: 72px; transform: translateX(-50%); padding: 5px 10px; border-radius: 999px; background: var(--navy); color: #fff; font-size: 11px; font-weight: 700; white-space: nowrap; pointer-events: none; z-index: 4; }
</style>
