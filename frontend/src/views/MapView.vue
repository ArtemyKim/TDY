<!-- 지도 메인 — 프로토타입 V.main: TMAP 전체화면, 메뉴·검색바, 내 위치/정류장 핀/지도 연하게 버튼, 하단 2단 시트(접힘: 정류장 이름·번호·노선 유형 칩 / 펼침: 대표 버스 카드 + 정류장 상세 보기), 루틴 노선 형상·실시간 버스, 이례상황 (FR-01, FR-04, FR-05, FR-11) -->
<script setup>
import { ref, computed, watch, onMounted, onBeforeUnmount } from 'vue'
import { useRouter, useRoute } from 'vue-router'
import TmapContainer from '@/components/map/TmapContainer.vue'
import MapMarkers from '@/components/map/MapMarkers.vue'
import IncidentLayer from '@/components/map/IncidentLayer.vue'
import FloatButton from '@/components/common/FloatButton.vue'
import Icon from '@/components/common/Icon.vue'
import Pill from '@/components/common/Pill.vue'
import RouteBadge from '@/components/common/RouteBadge.vue'
import IncidentChip from '@/components/incident/IncidentChip.vue'
import IncidentPopup from '@/components/incident/IncidentPopup.vue'
import ToiletPopup from '@/components/map/ToiletPopup.vue'
import { getIncident } from '@/api/incident'
import { useMapStore } from '@/stores/map'
import { useUiStore } from '@/stores/ui'
import { useAuthStore } from '@/stores/auth'
import { useRoutineStore, itineraryUsing } from '@/stores/routine'
import { useScheduleStore } from '@/stores/schedule'
import { drawableLegs, itineraryPins, itineraryEndPins } from '@/composables/useItineraryDraw'
import { useGeolocation } from '@/composables/useGeolocation'
import { useSse } from '@/composables/useSse'
import { useToast } from '@/composables/useToast'
import * as stopApi from '@/api/stop'
import * as routeApi from '@/api/route'
import * as toiletApi from '@/api/toilet'
import { etaText, whereText, typeLabel, crowdStyle, routeColor, arrivingOnly } from '@/utils/format'
import { distanceM } from '@/utils/geo'
import { INCIDENT_GROUPS, INCIDENT_TIMES, incidentColor, inIncidentTime, incidentTimeLabel } from '@/utils/incidents'

const router = useRouter()
const route = useRoute()
const map = useMapStore()
const ui = useUiStore()
const auth = useAuthStore()
const routines = useRoutineStore()
const schedules = useScheduleStore()
const geo = useGeolocation()
const { toast } = useToast()

const mapRef = ref(null)
const tmap = ref(null) // Tmapv2.Map
const mapEl = ref(null)
const arrivals = ref([]) // 선택 정류장 도착 정보 (노선당 1건, NO_BUS 포함)
/** 접근 중인 버스만 (status NO_BUS 제외) — 시트의 대표 버스는 여기서 고른다 */
const arriving = computed(() => arrivingOnly(arrivals.value))
const path = ref([]) // 대표 노선 형상 (루틴에 없는 노선일 때: 노선 전체)
const pathEnds = ref([]) // 루틴 경로의 출발·탑승·하차·도착 핀 [{lat,lng,html}]
const routineLegs = ref([]) // 루틴 경로 전체(도보 점선·버스·지하철) — 카카오 형상 스냅샷
const buses = ref([]) // 대표 노선 실시간 버스
const loadingArrivals = ref(false)

/* ---------- 대표 노선 선택 (프로토타입 mapRoute) ----------
   선택 정류장을 지나는(도착 정보가 있는) 노선 중: override → 내 루틴 노선(출발 정류장이 선택 정류장인 루틴 우선) → null
   루틴 노선은 **지도에 표시 중인 루틴**(showOnMap, 지도 루틴 버튼 켜짐)에서만 고른다 — 숨긴 루틴의 노선이 대표 노선으로 뽑혀
   노선 전체 형상·버스 마커로 다시 나타나는 일이 없게 */
const hereRouteIds = computed(() => arriving.value.map((a) => String(a.routeId)))
const mapRouteId = computed(() => {
  const here = hereRouteIds.value
  if (map.mapRouteOverride && here.includes(String(map.mapRouteOverride))) return String(map.mapRouteOverride)
  if (!ui.showRoutines) return null
  const sel = map.selected
  const visible = routines.shownOnMap
  const startsHere = (r) => sel && (r.itineraries || []).some((it) => String(it.firstStopId) === String(sel.stopId))
  const ordered = [...visible.filter(startsHere), ...visible.filter((r) => !startsHere(r))].flatMap((r) => [...routines.routeIds].filter((id) => itineraryUsing([r], id)))
  return ordered.find((id) => here.includes(id)) || null
})
/** 시트에 보여줄 버스: 대표 노선 → 좌석 있는 첫 버스 → 첫 ARRIVING 버스 */
const shown = computed(() => {
  const all = arriving.value
  const mr = mapRouteId.value
  return (mr && all.find((a) => String(a.routeId) === mr)) || all.find((a) => a.remainSeat != null) || all[0] || null
})
/** 내 루틴 노선 칩 (2개 이상일 때만 표시) */
const myRoutes = computed(() => arriving.value.filter((a) => routines.routeIds.has(String(a.routeId))))
const shownRouteObj = computed(() => shown.value)
const pathColor = computed(() => (shown.value ? routeColor(shown.value) : '#4472B8'))
const routeLabel = computed(() => {
  if (!mapRouteId.value || !shown.value) return null
  const busLeg = routineLegs.value.find((l) => l.mode === 'BUS' && String(l.routeId) === String(mapRouteId.value))
  const pts = busLeg ? busLeg.points : path.value
  if (!pts.length) return null
  const mid = pts[Math.floor(pts.length / 2)]
  return { lat: mid.lat, lng: mid.lng, text: `${shown.value.number} 노선 · ${shown.value.destination} 방면` }
})
/** 표시 중인 노선에 걸린 이례상황 (시트 칩) */
/* ---------- 이례상황: 끝난 것은 실시간으로 지도에서 뺀다 ----------
   1) 화면 시계: 15초마다 now 를 갱신 → 종료 시각(endsAt)이 지난 것은 서버를 기다리지 않고 바로 숨김
   2) 서버 확인: 1분마다 목록을 다시 받아 조기 해제(TOPIS 에서 사라진 돌발 → 서버가 종료 처리)·새 돌발을 반영
   3) 앱/탭으로 돌아오면 바로 한 번 확인 */
const nowMs = ref(Date.now())
const liveIncidents = computed(() =>
  !ui.showIncidents ? [] : map.incidents.filter((i) => {
    const end = i.endsAt ? new Date(i.endsAt).getTime() : NaN
    return (Number.isNaN(end) || end > nowMs.value) && inIncidentTime(i, ui.incidentTime, nowMs.value)
  }),
)
/* 시간대 필터: 칩마다 그 시간대에 걸리는 건수를 같이 보여 준다 (끝난 것은 제외) */
const incidentTimeCounts = computed(() => {
  const alive = map.incidents.filter((i) => { const e = i.endsAt ? new Date(i.endsAt).getTime() : NaN; return Number.isNaN(e) || e > nowMs.value })
  const out = {}
  for (const t of INCIDENT_TIMES) out[t.key] = alive.filter((i) => inIncidentTime(i, t.key, nowMs.value)).length
  return out
})
const incidentTimeActive = computed(() => ui.incidentTime !== 'all')
let clockTimer = null
let incidentTimer = null
function refreshIncidentsNow() {
  nowMs.value = Date.now()
  const c = mapRef.value?.getCenter?.() || map.center
  if (c?.lat != null) map.refreshIncidents(c.lat, c.lng)
}
function onVisible() {
  if (document.visibilityState === 'visible') refreshIncidentsNow()
}

/**
 * 지도에 그릴 스케줄러 일정: 아직 출발 시각이 지나지 않은(오늘 이후) 일정 중 경로를 골라 둔 것.
 * 일정은 브라우저(localStorage)에 저장되므로 로그인하지 않아도 그린다. 지난 일정은 그리지 않는다.
 */
const pad2 = (n) => String(n).padStart(2, '0')
const mapSchedules = computed(() => {
  const d = new Date(nowMs.value)
  const today = `${d.getFullYear()}-${pad2(d.getMonth() + 1)}-${pad2(d.getDate())}`
  return schedules.upcoming(today, `${pad2(d.getHours())}:${pad2(d.getMinutes())}`).filter((s) => s.itinerary?.legs?.length)
})
/* ---------- 오른쪽 버튼: + (표시 설정) · 내 위치 · 챗봇(App.vue 의 교통 도우미) ----------
   표시 토글 4개(화장실·이례상황·노선·정류장)는 + 를 눌렀을 때만 왼쪽에 펼쳐진다 */
const layersOpen = ref(false)
function toggleLayers() {
  layersOpen.value = !layersOpen.value
  // 이례상황 설정 패널과 자리가 겹치므로 한쪽을 열면 다른 쪽은 닫는다
  if (layersOpen.value && ui.incidentTimeOpen) ui.toggleIncidentTimeOpen()
}
/** 이례상황은 켜고 끄는 것 말고 종류별 색·시간대도 고를 수 있어 토글 대신 설정 패널을 연다 */
function openIncidentSettings() {
  layersOpen.value = false
  if (!ui.incidentTimeOpen) ui.toggleIncidentTimeOpen()
}
/** 이례상황 종류별 색 (토글이 켜져 있을 때만). 범위(IncidentLayer)와 마커(MapMarkers)가 같은 함수를 쓴다 */
const incidentColorFn =computed(() => (ui.incidentColors ? (inc) => incidentColor(inc.kind, true) : null))
/** 범례: 지금 화면에 있는 종류만 */
const legendGroups = computed(() => {
  if (!ui.incidentColors) return []
  const present = new Set(liveIncidents.value.map((i) => incidentColor(i.kind, true)))
  return INCIDENT_GROUPS.filter((g) => present.has(g.color))
})

const shownIncident = computed(() => {
  if (!shown.value) return null
  return liveIncidents.value.find((i) => (i.affectedRouteIds || []).map(String).includes(String(shown.value.routeId))) || null
})
const crowd = computed(() => crowdStyle(shown.value?.congestion))
/** 접힌 헤더의 ETA 문구 없이 — 펼친 카드에서만 "n분 후 도착" */
const shownEta = computed(() => {
  const t = etaText(shown.value?.arrivalSec)
  return t === '곧 도착' ? '곧 도착' : t === '정보 없음' ? '도착정보 없음' : `${t} 후 도착`
})

/* ---------- 하단 시트 접힘/펼침 (ui.sheetExpanded, 저장 안 함) ----------
   헤더 클릭으로 토글. 터치/마우스 드래그는 pointerdown→pointerup 세로 이동 30px 이상이면 방향대로 열고 닫는다 */
let dragY = null
let swiped = false
function onSheetDown(e) {
  dragY = e.clientY
  swiped = false
}
function onSheetUp(e) {
  if (dragY == null) return
  const dy = e.clientY - dragY
  dragY = null
  if (Math.abs(dy) > 30) {
    ui.setSheetExpanded(dy < 0) // 위로 끌면 펼침, 아래로 끌면 접힘
    swiped = true // 뒤따라오는 click 은 무시
  }
}
function onSheetCancel() {
  dragY = null
}
function onSheetClick() {
  if (swiped) {
    swiped = false
    return
  }
  ui.setSheetExpanded(!ui.sheetExpanded)
}

/* ---------- 실시간 버스 (SSE, 실패 시 30초 폴링) ---------- */
let sse = null
function applyBuses(data) {
  const color = pathColor.value
  buses.value = (data?.buses || []).map((b) => ({ ...b, number: shown.value?.number, typeGroup: shown.value?.typeGroup, color }))
}
function startBusStream(routeId) {
  stopBusStream()
  if (!routeId) return
  sse = useSse({
    url: routeApi.busStreamUrl(routeId),
    eventName: 'buses',
    onData: applyBuses,
    poll: () => routeApi.getBuses(routeId).then(applyBuses).catch(() => {}),
  })
  sse.start()
}
function stopBusStream() {
  if (sse) sse.stop()
  sse = null
  buses.value = []
}

/**
 * 지도에 그릴 루틴·일정 경로 (스케줄러 일정은 mapSchedules — 오늘 이후 일정의 경로 + "일정 제목 출발/도착" 핀):
 *  - "항상 표시" 루틴(routine.showOnMap, 지도의 루틴 경로 버튼 ui.showRoutines 가 켜져 있을 때)의 선택 경로 전부 + 출발·도착 핀(루틴 이름)
 *  - 선택 정류장의 대표 노선이 어떤 루틴 경로에 있으면 그 경로(탑승·하차 핀까지) — 위에 이미 있으면 핀만 보강
 * 루틴 경로는 카카오 형상 스냅샷이라 서버 호출이 없다. 대표 노선이 루틴에 없으면 노선 전체 형상(/routes/{id}/path)을 그린다.
 * 숨긴 루틴(showOnMap=false)이나 지도 루틴 버튼이 꺼진 상태에서는 대표 노선 규칙으로도 루틴 경로를 그리지 않는다 —
 * 그래야 "지도에서 숨기기"를 눌렀을 때 선이 실제로 사라진다 (대신 노선 전체 형상을 그린다).
 */
const alwaysShown = computed(() => (ui.showRoutines && auth.isLoggedIn ? routines.shownOnMap : []))
const activeHit = computed(() => (mapRouteId.value && ui.showRoutines ? itineraryUsing(routines.shownOnMap, mapRouteId.value) : null))
/** 같은 버튼(ui.showRoutines)으로 켜고 끄는 스케줄러 일정 경로 */
const shownSchedules = computed(() => (ui.showRoutines ? mapSchedules.value : []))
watch(
  [alwaysShown, activeHit, shownSchedules],
  ([always, hit, scheds]) => {
    const legs = []
    const pins = []
    const seen = new Set()
    for (const r of always) {
      for (const it of r.itineraries || []) {
        if (!it.itinerary?.legs || seen.has(it.id)) continue
        seen.add(it.id)
        legs.push(...drawableLegs(it.itinerary.legs))
        pins.push(...itineraryEndPins(it.itinerary.legs, `${r.name} 출발`, `${r.name} 도착`))
      }
    }
    for (const s of scheds) {
      const name = s.title || '일정'
      legs.push(...drawableLegs(s.itinerary.legs))
      pins.push(...itineraryEndPins(s.itinerary.legs, `${name} 출발`, `${name} 도착`))
    }
    if (hit?.it?.itinerary?.legs) {
      if (!seen.has(hit.it.id)) legs.push(...drawableLegs(hit.it.itinerary.legs))
      pins.push(...itineraryPins(hit.it.itinerary.legs).filter((p) => !seen.has(hit.it.id) || !/출발|도착/.test(p.html)))
    }
    routineLegs.value = legs
    pathEnds.value = pins
  },
  { immediate: true, deep: true },
)
/* 대표 노선이 바뀌거나, 루틴을 숨겨서 그 노선의 루틴 경로가 빠지면(hit 가 사라지면) 노선 전체 형상으로 바꿔 그린다 */
watch(
  [mapRouteId, () => activeHit.value?.it?.id || null],
  async ([id, hitId], [prevId] = []) => {
    path.value = []
    if (id !== prevId) startBusStream(id)
    if (!id || hitId) return
    try {
      const res = await routeApi.getPath(id)
      if (mapRouteId.value === id) path.value = res.points || []
    } catch (e) {
      path.value = []
    }
  },
)

/* ---------- 선택 정류장 → 도착 정보 ---------- */
let arrivalTimer = null
async function loadArrivals() {
  const sel = map.selected
  if (!sel) {
    arrivals.value = []
    return
  }
  loadingArrivals.value = true
  try {
    const res = await stopApi.getArrivals(sel.stopId, 'ALL')
    arrivals.value = res.arrivals || []
  } catch (e) {
    arrivals.value = []
  } finally {
    loadingArrivals.value = false
  }
}
watch(() => map.selectedStopId, loadArrivals)

/* ---------- 지도 준비·이동 ---------- */
function onReady(m) {
  tmap.value = m
  mapEl.value = mapRef.value?.el || null
}
let lastLoadCenter = null
let lastRadius = 500
const MIN_ZOOM_FOR_STOPS = 13 // 이보다 축소하면 정류장이 너무 많아 숨긴다 (TMAP 줌 13 ≈ 반경 3km)
const zoomedOut = ref(false)
const STOP_LABEL_ZOOM = 18 // 이 줌 이상(최대 확대)에서만 정류장 이름을 보여 준다. 그 밖에는 핀만 (추정: TMAP·카카오 최대 줌 19 기준으로 최대와 그 한 단계 아래)
const stopLabels = ref(false)
let zoomHintShown = false

/** 화면 범위에 맞춘 조회 반경: 모서리까지 거리의 70%, 300m~3000m 로 제한 */
function radiusFor(c) {
  const r = c.viewRadius ? Math.round(c.viewRadius * 0.7) : 500
  return Math.min(3000, Math.max(300, r))
}

async function onMoveEnd(c) {
  map.setCenter(c)
  const zoom = c.zoom ?? 15
  stopLabels.value = zoom >= STOP_LABEL_ZOOM
  // 너무 축소하면 정류장 조회를 멈추고 핀을 숨긴다 (확대하면 다시 표시)
  zoomedOut.value = zoom < MIN_ZOOM_FOR_STOPS
  if (zoomedOut.value) {
    if (!zoomHintShown) { toast('지도를 확대하면 정류장이 표시돼요'); zoomHintShown = true }
    return
  }
  const radius = radiusFor(c)
  // 반경의 1/3 이상 움직였거나 반경이 크게 바뀌었을 때만 다시 불러온다 (선택 정류장은 유지)
  const moved = !lastLoadCenter || distanceM(lastLoadCenter, c) >= radius / 3
  const rescaled = Math.abs(radius - lastRadius) > lastRadius * 0.4
  if (!moved && !rescaled) return
  lastLoadCenter = c
  lastRadius = radius
  await map.loadAround(c.lat, c.lng, { radius, selectNearest: !map.selected })
}

/** 핀 탭: 처음이면 선택, 이미 선택된 핀이면 상세로 */
function onStopClick(s) {
  // PC 웹: 지도 아래 시트 대신 왼쪽 패널에 정류장 상세를 연다 (네이버 지도 PC 처럼)
  map.selectStop(s)
  router.push(`/stops/${s.stopId}`)
}
function onStationClick(st) {
  router.push(`/stations/${st.stationId}`)
}
/* ---------- 정류장 근처 화장실 ----------
   정류장을 다시 불러올 때마다(map.lastLoadedAt) 같은 중심·반경으로 함께 불러온다. 토글이 꺼져 있으면 부르지 않는다 */
const toilets = ref([])
async function loadToilets() {
  if (!ui.showToilets) return
  const c = map.center
  toilets.value = await toiletApi.nearbyToilets(c.lat, c.lng, lastRadius).catch(() => toilets.value)
}
watch(() => map.lastLoadedAt, loadToilets)
watch(() => ui.showToilets, loadToilets)
/* ---------- 이례상황 팝업 ----------
   마커(또는 "이례상황 있음" 칩)를 누르면 다른 화면으로 가지 않고 지도 위 아래쪽에 팝업을 띄운다 (지도 줌·위치 그대로).
   상세(영향 노선)는 따로 불러와 도착하면 채운다. 지도 빈 곳을 누르면 닫힌다. */
const popupInc = ref(null)
const popupDetail = ref(null)
const popupLoading = ref(false)
let popupOpenedAt = 0
let popupReq = 0
async function onIncidentClick(inc) {
  if (!inc) return
  popupOpenedAt = Date.now()
  popupToilets.value = [] // 화장실 팝업과 같은 자리라 닫는다
  if (popupInc.value && String(popupInc.value.id) === String(inc.id)) return
  popupInc.value = inc
  popupDetail.value = null
  popupLoading.value = true
  const req = ++popupReq
  try {
    const d = await getIncident(inc.id)
    if (req === popupReq) popupDetail.value = d
  } catch (e) {
    /* 상세를 못 받아도 목록 정보로 팝업은 유지 */
  } finally {
    if (req === popupReq) popupLoading.value = false
  }
}
function closePopup() {
  popupReq++
  popupInc.value = null
  popupDetail.value = null
  popupLoading.value = false
}
/** 지도 빈 곳 클릭 → 팝업 닫기. 마커를 누를 때도 지도 click 이 같이 올 수 있어 방금 연 직후(350ms)는 무시 */
function onMapClick() {
  if (popupInc.value && Date.now() - popupOpenedAt > 350) closePopup()
  if (popupToilets.value.length && Date.now() - popupOpenedAt > 350) popupToilets.value = []
  layersOpen.value = false
}
/* 화장실 팝업 — WC 마커를 누르면 그 위치에 묶인 화장실 목록. 이례상황 팝업과 같은 자리라 한쪽을 열면 다른 쪽은 닫는다.
   토글을 끄면 같이 닫는다 */
const popupToilets = ref([])
function onToiletClick(list) {
  closePopup()
  popupOpenedAt = Date.now()
  popupToilets.value = list
}
watch(() => ui.showToilets, (on) => { if (!on) popupToilets.value = [] })
function onPopupRoute(im) {
  if (im?.routeId) router.push(`/routes/${im.routeId}`)
}
/* 목록이 갱신돼 팝업의 이례상황이 사라지면(해제) 닫는다 */
watch(liveIncidents, (list) => {
  if (popupInc.value && !(list || []).some((i) => String(i.id) === String(popupInc.value.id))) closePopup()
})
function goStop() {
  if (map.selected) router.push(`/stops/${map.selected.stopId}`)
}
/** 정류장 시트의 익명 게시판 아이콘 — 이 아이콘을 눌렀을 때만 메신저로 간다 (정류장 선택 동작은 그대로) */
function goChat() {
  if (map.selected) router.push(`/chat/${map.selected.stopId}`)
}
function pickRoute(a) {
  map.mapRouteOverride = String(a.routeId)
}

/** 내 위치로 이동 (GPS → 중심 이동 → 주변 재조회 → 가장 가까운 정류장 선택) */
async function locate(selectNearest = true) {
  const p = await geo.locate()
  if (!p.fallback) map.setMe({ lat: p.lat, lng: p.lng })
  map.setCenter(p)
  mapRef.value?.setCenter(p.lat, p.lng, 15)
  lastLoadCenter = { lat: p.lat, lng: p.lng }
  await map.loadAround(p.lat, p.lng, { radius: 500, selectNearest })
  if (p.fallback && geo.error.value) toast(geo.error.value)
  else if (!selectNearest) toast('내 위치로 이동했어요')
}

/** 검색·장소 화면이 넘겨준 focus 지점으로 이동. PC 에서는 지도가 항상 떠 있어 마운트 뒤에도(watch) 불린다 */
async function applyFocus(f) {
  map.setFocus(null)
  map.setCenter(f)
  mapRef.value?.setCenter(f.lat, f.lng, 16)
  lastLoadCenter = { lat: f.lat, lng: f.lng }
  await map.loadAround(f.lat, f.lng, { radius: 500, selectNearest: !f.stopId })
  if (f.stopId) {
    const s = map.stops.find((x) => String(x.stopId) === String(f.stopId))
    if (s) map.selectStop(s)
  }
  // 내 위치 마커는 백그라운드로 갱신
  geo.locate().then((p) => !p.fallback && map.setMe({ lat: p.lat, lng: p.lng }))
}
watch(() => map.focus, (f) => { if (f && tmap.value) applyFocus(f) })

/* 루틴 불러오기 — 지도에 루틴 경로와 "루틴 경로 표시" 버튼을 그리려면 루틴 목록이 있어야 한다.
   PC 에서는 지도가 앱이 켜질 때 한 번만 마운트되므로, 마운트 때만 불러오면 그 뒤에 로그인한 사용자는
   내 루틴 화면에 들어가기 전까지 경로도 버튼도 안 보인다 → 로그인 상태가 바뀔 때마다 확인한다 */
watch(() => auth.isLoggedIn, (on) => {
  if (on && !routines.loaded) routines.load().catch(() => {})
  // 스케줄러 일정도 여기서 불러온다 — 일정이 계정별 서버 저장으로 바뀐 뒤로는, 안 불러오면 스케줄러 화면에 들어가기 전까지
  // 지도에 일정 경로가 안 그려진다 (로그아웃하면 ensureLoaded 가 목록을 비운다)
  schedules.ensureLoaded().catch(() => {})
}, { immediate: true })

onMounted(async () => {
  // 검색에서 돌아오는 경우: focus 지점으로 이동
  const f = map.focus || (route.query.lat && route.query.lng ? { lat: Number(route.query.lat), lng: Number(route.query.lng), stopId: route.query.stopId } : null)
  if (f) {
    await applyFocus(f)
  } else if (map.selected && map.stops.length) {
    // 다른 화면에서 돌아옴: 이전 상태 유지
    lastLoadCenter = { ...map.center }
    mapRef.value?.setCenter(map.center.lat, map.center.lng)
  } else {
    await locate(true)
  }
  await loadArrivals()
  arrivalTimer = setInterval(loadArrivals, 30000) // NFR-01: 30초 주기 갱신
  clockTimer = setInterval(() => { nowMs.value = Date.now() }, 15000)
  incidentTimer = setInterval(refreshIncidentsNow, 60000)
  document.addEventListener('visibilitychange', onVisible)
})
onBeforeUnmount(() => {
  clearInterval(arrivalTimer)
  clearInterval(clockTimer)
  clearInterval(incidentTimer)
  document.removeEventListener('visibilitychange', onVisible)
  stopBusStream()
})
</script>

<template>
  <div class="scr map" style="padding:0">
    <TmapContainer ref="mapRef" :center="map.center" :zoom="15" @ready="onReady" @moveend="onMoveEnd" @click="onMapClick">
      <MapMarkers
        :map="tmap"
        :container="mapEl"
        :stops="ui.showStops && !zoomedOut ? map.stops : []"
        :stations="map.stations"
        :selected-stop-id="map.selectedStopId"
        :stop-labels="stopLabels"
        :buses="buses"
        :me="map.me"
        :path="path"
        :path-color="pathColor"
        :legs="routineLegs"
        :pin-point="pathEnds"
        :route-label="routeLabel"
        :incidents="liveIncidents"
        :selected-incident-id="popupInc?.id ?? null"
        :incident-color-fn="incidentColorFn"
        :toilets="ui.showToilets && !zoomedOut ? toilets : []"
        @stop-click="onStopClick"
        @station-click="onStationClick"
        @incident-click="onIncidentClick"
        @toilet-click="onToiletClick"
      />
      <IncidentLayer :map="tmap" :container="mapEl" :incidents="liveIncidents" :color-fn="incidentColorFn" />
    </TmapContainer>

    <!-- 상단: 메뉴 + 검색바 -->
    <div class="topbar">
      <FloatButton class="menu-fab" label="메뉴 열기" @click="ui.openDrawer()"><Icon name="menu" /></FloatButton>
      <button type="button" class="searchbar" @click="router.push('/search')">
        <Icon name="search" /><span class="ellipsis">노선 번호 · 정류장 · 장소 검색</span>
      </button>
    </div>
    <!-- 오른쪽 버튼 3개: + (표시 설정) · 내 위치 · 챗봇(교통 도우미는 App.vue 의 AssistantWindow 가 그린다) -->
    <FloatButton class="plusfab" :class="{ open: layersOpen }" :label="layersOpen ? '지도 표시 설정 닫기' : '지도 표시 설정'" :btn-style="'position:absolute;right:16px;bottom:182px;z-index:6;' + (layersOpen ? 'background:var(--primary)' : '')" @click="toggleLayers()">
      <!-- 열면 + 를 45° 돌려 × 로 보이게 한다 -->
      <Icon name="plus" :color="layersOpen ? '#fff' : '#10294E'" />
    </FloatButton>
    <FloatButton label="내 위치로 이동" btn-style="position:absolute;right:16px;bottom:126px" @click="locate(false)"><Icon name="locate" /></FloatButton>

    <!-- + 를 누르면 왼쪽에 펼쳐지는 표시 토글 (위→아래: 화장실 · 이례상황 · 노선 · 정류장). 켜져 있으면 primary 배경 -->
    <div v-if="layersOpen" class="layerfabs" role="group" aria-label="지도 표시 설정">
      <button type="button" class="layerfab" :class="{ on: ui.showToilets }" :aria-pressed="ui.showToilets" @click="ui.toggleToilets()">
        <Icon name="toilet" :size="18" :color="ui.showToilets ? '#fff' : '#10294E'" /><span>화장실</span>
      </button>
      <!-- 이례상황은 켜고 끄기 말고 종류별 색·시간대도 고를 수 있어 토글 대신 설정 패널을 연다 -->
      <button type="button" class="layerfab" :class="{ on: ui.showIncidents }" aria-label="이례상황 표시 설정" @click="openIncidentSettings()">
        <Icon name="warn" :size="18" :color="ui.showIncidents ? '#fff' : '#10294E'" /><span>이례상황</span>
      </button>
      <button type="button" class="layerfab" :class="{ on: ui.showRoutines }" :aria-pressed="ui.showRoutines" @click="ui.toggleRoutines()">
        <Icon name="routeMap" :size="18" :color="ui.showRoutines ? '#fff' : '#10294E'" /><span>노선</span>
      </button>
      <button type="button" class="layerfab" :class="{ on: ui.showStops }" :aria-pressed="ui.showStops" @click="ui.toggleStops()">
        <Icon :name="ui.showStops ? 'pinOn' : 'pinOff'" :size="18" :color="ui.showStops ? '#fff' : '#10294E'" /><span>정류장</span>
      </button>
    </div>
    <!-- 종류별 색 범례 (설정 패널이 열려 있으면 자리가 겹쳐 숨긴다) -->
    <div v-if="legendGroups.length && !ui.incidentTimeOpen" class="inc-legend" aria-label="이례상황 종류별 색">
      <span v-for="g in legendGroups" :key="g.key" class="row" style="gap:6px"><span class="dot8" :style="`background:${g.color}`"></span>{{ g.label }}</span>
    </div>
    <!-- 이례상황 설정 패널 — + 안의 "이례상황" 을 누르면 열린다. 지도에 표시 on/off · 종류별 색 구분 · 시간대(전체/지금/오전/오후/저녁·밤) -->
    <span v-if="ui.showIncidents && incidentTimeActive && !ui.incidentTimeOpen && !layersOpen" class="inc-time-tag num">{{ incidentTimeLabel(ui.incidentTime) }}</span>
    <div v-if="ui.incidentTimeOpen" class="inc-time" role="group" aria-label="이례상황 표시 설정">
      <span class="inc-time-title">이례상황</span>
      <button type="button" class="inc-time-chip" :aria-pressed="ui.showIncidents" @click="ui.toggleIncidents()"><span>지도에 표시</span><b>{{ ui.showIncidents ? '켜짐' : '꺼짐' }}</b></button>
      <button v-if="ui.showIncidents" type="button" class="inc-time-chip" :aria-pressed="ui.incidentColors" @click="ui.toggleIncidentColors()"><span>종류별 색 구분</span><b>{{ ui.incidentColors ? '켜짐' : '꺼짐' }}</b></button>
      <span v-if="ui.showIncidents" class="inc-time-title">시간대</span>
      <button v-for="t in ui.showIncidents ? INCIDENT_TIMES : []" :key="t.key" type="button" class="inc-time-chip" :aria-pressed="ui.incidentTime === t.key" @click="ui.setIncidentTime(t.key); ui.toggleIncidentTimeOpen()">
        <span>{{ t.label }}<small v-if="t.hint"> {{ t.hint }}</small></span><b class="num">{{ incidentTimeCounts[t.key] }}</b>
      </button>
    </div>

    <!-- 하단 시트: 접힘 = 정류장 이름·번호·노선 유형 칩 / 펼침 = 대표 버스 카드 + 정류장 상세 보기 -->
    <div class="mainsheet" :class="{ open: ui.sheetExpanded }">
      <div v-if="!map.selected" class="card plain" style="margin-top:6px"><span style="font-size:14px;color:var(--sub)">{{ map.loading ? '주변 정류장을 찾는 중…' : '주변에 정류장이 없어요. 지도를 움직여 보세요' }}</span></div>
      <template v-else>
        <button type="button" class="sheethead" :aria-expanded="ui.sheetExpanded" aria-label="정류장 정보 펼치기/접기" @pointerdown="onSheetDown" @pointerup="onSheetUp" @pointercancel="onSheetCancel" @click="onSheetClick">
          <span class="handle"></span>
          <div class="row" style="gap:10px;width:100%">
            <span class="col" style="gap:6px;flex:1;min-width:0">
              <span class="row" style="gap:6px;min-width:0">
                <span class="ellipsis" style="font-size:16px;font-weight:700;letter-spacing:-.3px">{{ map.selected.name }}</span>
                <Pill v-if="map.selected.stopNumber" pill-style="flex-shrink:0;font-size:11px">{{ map.selected.stopNumber }}</Pill>
              </span>
              <span class="row typechips" style="gap:5px;flex-wrap:wrap">
                <Pill v-for="c in map.selectedTypeChips" :key="c.label" :bg="c.color" :color="c.cls === 'yellow' ? '#10294E' : '#fff'" pill-style="padding:3px 8px">{{ c.label }}</Pill>
                <span v-if="!map.selectedTypeChips.length" style="font-size:11px;color:var(--cap)">{{ map.selectedDetail ? '경유 노선 정보 없음' : '노선 정보 불러오는 중…' }}</span>
              </span>
            </span>
            <span class="chev" :class="{ open: ui.sheetExpanded }"><Icon name="up" color="#66769A" /></span>
          </div>
        </button>
        <div class="sheetbody">
          <div class="col" style="gap:10px;padding-top:10px">
            <div v-if="!shown" class="card plain"><span style="font-size:14px;color:var(--sub)">{{ loadingArrivals ? '도착 정보를 불러오는 중…' : '접근 중인 버스가 없어요' }}</span></div>
            <button v-else type="button" class="card plain" @click="goStop">
              <div v-if="myRoutes.length > 1" class="row" style="gap:6px;flex-wrap:wrap">
                <span style="font-size:11px;color:var(--cap)">내 루틴 노선</span>
                <RouteBadge v-for="a in myRoutes" :key="a.routeId" :route="a" :dim="String(a.routeId) !== String(shown.routeId)" badge-style="font-size:11px;padding:3px 8px;cursor:pointer" @click.stop="pickRoute(a)" />
              </div>
              <div class="row" style="justify-content:space-between">
                <span class="col" style="gap:2px;min-width:0">
                  <span class="ellipsis" style="font-size:12px;color:var(--sub)">{{ whereText(shown) }}{{ mapRouteId ? '' : ' · 루틴에 없는 노선이라 지도엔 표시 안 함' }}</span>
                  <span style="font-size:18px;font-weight:700;letter-spacing:-.3px">{{ shown.number }}번 · {{ shownEta }}</span>
                </span>
                <span class="row" style="gap:8px;flex-shrink:0">
                  <Pill bg="#DCE3F0" color="#4472B8" pill-style="font-size:12px;padding:6px 10px">{{ typeLabel(shownRouteObj) }}</Pill>
                  <Icon name="chev" color="#66769A" :size="18" />
                </span>
              </div>
              <div v-if="shown.remainSeat != null" style="display:grid;grid-template-columns:1fr 1fr;gap:10px">
                <span class="tile" style="background:#F7F7F7"><span style="font-size:11px;color:var(--sub)">현재 잔여 좌석</span><span class="num big">{{ shown.remainSeat }}<small>석</small></span></span>
                <span class="tile" style="background:#FFDEB3"><span style="font-size:11px">AI 예측 · 도착 시</span><span class="num big">{{ shown.predictedSeat ?? '-' }}<small>석</small></span></span>
              </div>
              <div v-else class="row" style="justify-content:space-between;padding:10px 14px;border-radius:14px;background:#F7F7F7">
                <span style="font-size:12px;color:var(--sub)">일반버스 · 혼잡도</span>
                <Pill :bg="crowd[0]" :dot="crowd[1]">{{ shown.congestion || '보통' }}</Pill>
              </div>
              <IncidentChip v-if="shownIncident" :incident="shownIncident" @click.stop="onIncidentClick(shownIncident)" />
            </button>
            <div class="row" style="gap:8px">
              <button type="button" class="detailbtn" style="flex:1" @click="goStop">정류장 상세 보기<Icon name="chev" color="#4472B8" :size="14" /></button>
              <button type="button" class="sheetchat" aria-label="이 정류장 익명 메신저" @click="goChat"><Icon name="chat" color="#4472B8" /><span>익명 메신저</span></button>
            </div>
          </div>
        </div>
      </template>
    </div>

    <!-- 이례상황 팝업 (지도 유지, 하단 시트 위에 덮음) -->
    <IncidentPopup :incident="popupInc" :detail="popupDetail" :loading="popupLoading" @close="closePopup" @route-click="onPopupRoute" />
    <ToiletPopup :toilets="popupToilets" @close="popupToilets = []" />
  </div>
</template>

<style scoped>
.topbar { position: absolute; left: 0; right: 0; top: 0; padding: var(--safe-top) 16px 0; display: flex; align-items: center; gap: 8px; z-index: 5; }
.searchbar { flex: 1; display: flex; align-items: center; gap: 12px; background: #fff; border-radius: 16px; padding: 0 16px; height: 56px; min-width: 0; box-shadow: 0 6px 24px rgba(16,41,78,.14); color: var(--sub); font-size: 15px; text-align: left; }
.mainsheet { position: absolute; left: 0; right: 0; bottom: 0; z-index: 5; padding: 0 16px calc(18px + var(--safe-bottom)); background: #fff; border-radius: 24px 24px 0 0; box-shadow: var(--shadow-sheet); display: flex; flex-direction: column; }
/* 접힌 헤더: 핸들 + 72px 정도의 한 줄(이름·번호·유형 칩). 전체가 토글 버튼 */
.sheethead { display: flex; flex-direction: column; align-items: stretch; gap: 8px; padding: 8px 0 6px; min-height: 72px; text-align: left; width: 100%; touch-action: pan-x; }
.sheethead .handle { align-self: center; }
.chev { display: flex; align-items: center; justify-content: center; width: 28px; height: 28px; border-radius: 50%; background: var(--surf); flex-shrink: 0; transition: transform .25s ease; }
.chev.open { transform: rotate(180deg); }
/* 펼침 영역: max-height 애니메이션 (접힘 0 → 펼침 최대 420px) */
.sheetbody { max-height: 0; overflow: hidden; transition: max-height .28s ease, opacity .2s ease; opacity: 0; }
.mainsheet.open .sheetbody { max-height: 420px; opacity: 1; }
.detailbtn { display: flex; align-items: center; justify-content: center; gap: 4px; height: 36px; font-size: 13px; font-weight: 700; color: var(--primary); }
/* 익명 게시판 바로가기 (정류장 선택 동작은 그대로 두고 아이콘만 추가) */
.sheetchat { display: flex; align-items: center; gap: 6px; height: 36px; padding: 0 12px; border-radius: 10px; background: var(--surf2); font-size: 12.5px; font-weight: 700; color: var(--primary); flex-shrink: 0; }
@media (prefers-reduced-motion: reduce) { .sheetbody, .chev { transition: none } }
.card.plain { border-radius: 20px; padding: 16px 18px; box-shadow: none; border: 1px solid var(--line2); }
.tile { border-radius: 14px; padding: 12px 14px; display: flex; flex-direction: column; gap: 2px; }
.big { font-size: 26px; font-weight: 800; line-height: 1.1; }
.big small { font-size: 13px; font-weight: 500; margin-left: 2px; }
.plusfab :deep(svg) { transition: transform .18s ease; }
.plusfab.open :deep(svg) { transform: rotate(45deg); }
@media (prefers-reduced-motion: reduce) { .plusfab :deep(svg) { transition: none } }
/* + 버튼 왼쪽에 펼쳐지는 표시 토글 4개 — 48px 사각형에 아이콘 + 작은 이름 */
.layerfabs { position: absolute; right: 72px; bottom: 182px; z-index: 6; display: flex; flex-direction: column; gap: 8px; }
.layerfab { width: 48px; height: 48px; border-radius: 14px; background: #fff; box-shadow: var(--shadow-float); display: flex; flex-direction: column; align-items: center; justify-content: center; gap: 1px; font-size: 9px; font-weight: 700; color: var(--navy); }
.layerfab.on { background: var(--primary); color: #fff; }
.inc-time { position: absolute; right: 72px; bottom: 182px; width: 190px; display: flex; flex-direction: column; gap: 4px; padding: 8px; border-radius: 14px; background: rgba(255,255,255,.96); box-shadow: var(--shadow-card), 0 0 0 1px var(--line2); z-index: 6; }
.inc-time-title { font-size: 11px; font-weight: 700; color: var(--cap); padding: 2px 6px 4px; }
.inc-time-chip { display: flex; align-items: center; justify-content: space-between; gap: 8px; height: 34px; padding: 0 10px; border-radius: 9px; font-size: 13px; font-weight: 600; color: var(--navy); text-align: left; }
.inc-time-chip small { font-size: 10px; font-weight: 500; color: var(--cap); }
.inc-time-chip b { font-size: 12px; font-weight: 700; color: var(--sub); }
.inc-time-chip:hover { background: var(--surf); }
.inc-time-chip[aria-pressed="true"] { background: var(--primary); color: #fff; }
.inc-time-chip[aria-pressed="true"] small, .inc-time-chip[aria-pressed="true"] b { color: rgba(255,255,255,.85); }
.inc-time-tag { position: absolute; right: 72px; bottom: 195px; padding: 4px 8px; border-radius: 999px; background: var(--navy); color: #fff; font-size: 11px; font-weight: 700; box-shadow: var(--shadow-card); pointer-events: none; }
.inc-legend { position: absolute; left: 16px; bottom: 126px; display: flex; flex-direction: column; gap: 5px; padding: 8px 10px; border-radius: 12px; background: rgba(255,255,255,.92); box-shadow: var(--shadow-card), 0 0 0 1px var(--line2); font-size: 12px; font-weight: 700; color: var(--navy); }
</style>
