<!-- 지도 마커 레이어 — 정류장 핀(.pin/.sel), 지하철역(.stn), 버스(.busmk), 화장실(.wc-mk), 내 위치(.meloc), 노선 형상, 이례상황 범위를 TMAP iconHTML 로 올린다 (FR-01, FR-03, FR-11) -->
<script setup>
import { watch, computed, onBeforeUnmount } from 'vue'
import { createHtmlMarker, createPolyline, remove, fontsReady, latLng } from '@/composables/useMap'
import { icon } from '@/utils/icons'
import RouteFlowLayer from './RouteFlowLayer.vue'

const props = defineProps({
  map: { type: Object, default: null }, // Tmapv2.Map
  container: { type: Object, default: null }, // 지도 DOM (클릭 위임용)
  stops: { type: Array, default: () => [] }, // Stop[]
  stations: { type: Array, default: () => [] }, // Station[]
  selectedStopId: { type: [String, Number], default: null },
  stopLabels: { type: Boolean, default: true }, // false 면 정류장 이름 없이 핀만 (지도 메인: 최대 확대에서만 이름)
  buses: { type: Array, default: () => [] }, // Bus[] + number/color/typeGroup 보강
  me: { type: Object, default: null }, // { lat, lng }
  path: { type: Array, default: () => [] }, // 노선 형상 [{lat,lng}]
  pathColor: { type: String, default: '#4472B8' }, // 배지 색 (선 모양은 아래 LINE — 경로 구간 선과 같다)
  routeLabel: { type: Object, default: null }, // { lat, lng, text } "1004 노선 · 광화문 방면"
  incidents: { type: Array, default: () => [] }, // Incident[] (아이콘 마커. 범위는 IncidentLayer)
  selectedIncidentId: { type: [String, Number], default: null }, // 팝업으로 보고 있는 이례상황 (마커 강조)
  incidentColorFn: { type: Function, default: null }, // 종류별 마커 색 (없으면 CSS 기본 빨강)
  legs: { type: Array, default: () => [] }, // 경로 구간 [{ mode, color, points }] (경로 지도·노선 지도)
  pinPoint: { type: Array, default: () => [] }, // 출발/도착 등 단순 점 마커 [{lat,lng,html}]
  toilets: { type: Array, default: () => [] }, // Toilet[] — 같은 좌표(같은 건물 여러 층 등)는 마커 하나로 묶는다
})
const emit = defineEmits(['stop-click', 'station-click', 'incident-click', 'toilet-click'])

// 노선·경로 실선 공통 모양: 색 선(굵기 7, 80%) 아래에 조금 더 굵은 흰 선(테두리)을 깔아 도로와 구분되게 한다
const LINE = { weight: 7, opacity: 0.8 }
const CASING = { color: '#fff', weight: 10, opacity: 0.9 }
/** 방향 화살표(RouteFlowLayer)를 흘릴 선: 노선 형상 + 버스·지하철 구간 (도보 점선 제외) */
const flowLines = computed(() => [
  ...(props.path.length >= 2 ? [props.path] : []),
  ...props.legs.filter((l) => l.mode !== 'WALK' && l.points?.length >= 2).map((l) => l.points),
])

// TMAP 객체 보관소 — 그룹별로 전부 지우고 다시 그린다 (개수가 적어 단순한 쪽이 안전)
const layers = { me: [], path: [], label: [], incidents: [], legs: [] }
function clear(key) {
  layers[key].forEach(remove)
  layers[key] = []
}

/*
 * 정류장·지하철역·버스는 개수가 많고 자주 갱신되므로 "키별로 재사용" 한다.
 * 예전처럼 매번 전부 지우고 새로 만들면, 지도를 움직일 때마다(주변 정류장 다시 조회) 모든 핀이 한 번 깜빡였다.
 *  - 같은 키 + 같은 HTML → 그대로 둠 (좌표만 바뀌었으면 setPosition — 버스가 순간이동 대신 자리만 옮김)
 *  - HTML 이 바뀜(선택 상태·좌석 수 등) → 그 마커만 다시 만듦
 *  - 목록에서 빠짐 → 제거
 */
const keyed = { stops: new Map(), stations: new Map(), buses: new Map(), toilets: new Map() }
function sync(group, items) {
  const old = keyed[group]
  const next = new Map()
  for (const it of items) {
    if (it.lat == null || it.lng == null || next.has(it.key)) continue
    const prev = old.get(it.key)
    if (prev && prev.html === it.html) {
      if (prev.lat !== it.lat || prev.lng !== it.lng) {
        try { prev.marker.setPosition(latLng(it.lat, it.lng)) } catch (e) { /* ignore */ }
        prev.lat = it.lat
        prev.lng = it.lng
      }
      next.set(it.key, prev)
      old.delete(it.key)
      continue
    }
    if (prev) {
      remove(prev.marker)
      old.delete(it.key)
    }
    const marker = createHtmlMarker(props.map, { lat: it.lat, lng: it.lng, html: it.html, title: it.title, zIndex: it.zIndex })
    if (marker) next.set(it.key, { marker, html: it.html, lat: it.lat, lng: it.lng })
  }
  for (const v of old.values()) remove(v.marker)
  keyed[group] = next
}
function clearKeyed(group) {
  for (const v of keyed[group].values()) remove(v.marker)
  keyed[group] = new Map()
}
const esc = (s) => String(s ?? '').replace(/[&<>"]/g, (c) => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;' }[c]))

function drawStops() {
  if (!props.map) return clearKeyed('stops')
  sync('stops', props.stops.map((s) => {
    const sel = String(s.stopId) === String(props.selectedStopId)
    const html = `<div class="mk-anchor-bottom"><button type="button" class="pin ${sel ? 'sel' : ''}" data-stop-id="${esc(s.stopId)}" aria-label="${esc(s.name)} 정류장 상세 보기">${props.stopLabels ? `<span class="lbl">${esc(s.name)}</span>` : ''}<span class="dot" data-anchor></span></button></div>`
    return { key: String(s.stopId), lat: s.lat, lng: s.lng, html, title: s.name, zIndex: sel ? 120 : undefined }
  }))
}
function drawStations() {
  if (!props.map) return clearKeyed('stations')
  sync('stations', props.stations.map((st) => {
    const short = (st.line || '').replace(/호선.*/, '').slice(0, 2) || 'M'
    const html = `<div class="mk-anchor-center"><button type="button" class="stn" data-station-id="${esc(st.stationId)}" aria-label="${esc(st.name)} 지하철역"><span class="sq" data-anchor style="background:${esc(st.lineColor || '#5A6B86')}">${esc(/^\d+$/.test(short) ? short : 'M')}</span><span class="lbl">${esc(st.name)}</span></button></div>`
    return { key: String(st.stationId), lat: st.lat, lng: st.lng, html, title: st.name }
  }))
}
function drawBuses() {
  if (!props.map) return clearKeyed('buses')
  sync('buses', props.buses.map((b, idx) => {
    const seat = b.remainSeat != null && b.typeGroup !== 'LOCAL' ? `<span class="seat">${esc(b.remainSeat)}석</span>` : ''
    const html = `<div class="mk-anchor-center"><div class="busmk" style="background:${esc(b.color || '#4472B8')}">${icon('bus')}<span>${esc(b.number || '')}</span>${seat}</div></div>`
    return { key: String(b.vehicleId ?? b.plateNo ?? `${b.number}-${idx}`), lat: b.lat, lng: b.lng, html, title: b.plateNo || '', zIndex: 130 }
  }))
}
/** 화장실: 좌표가 같은 것끼리 묶어 "WC" 마커 하나 + 개수. 누르면 묶인 화장실 목록을 toilet-click 으로 올린다 */
let toiletGroups = new Map() // 마커 key(좌표) → Toilet[] — 클릭 때 찾는다
function drawToilets() {
  if (!props.map) return clearKeyed('toilets')
  const groups = new Map()
  for (const t of props.toilets) {
    const k = `${Number(t.lat).toFixed(6)},${Number(t.lng).toFixed(6)}`
    if (!groups.has(k)) groups.set(k, [])
    groups.get(k).push(t)
  }
  sync('toilets', [...groups].map(([k, list]) => {
    const count = list.length > 1 ? `<b>${list.length}</b>` : ''
    const label = list.length > 1 ? `화장실 ${list.length}곳 정보 보기` : `${list[0].name} 화장실 정보 보기`
    const html = `<div class="mk-anchor-center"><button type="button" class="wc-mk" data-anchor data-toilet-key="${k}" aria-label="${esc(label)}">WC${count}</button></div>`
    return { key: k, lat: list[0].lat, lng: list[0].lng, html }
  }))
  toiletGroups = groups
}
function drawMe() {
  clear('me')
  if (!props.map || !props.me) return
  const html = `<div class="mk-anchor-center"><div class="meloc"><span class="ring" data-anchor></span><span class="tag">내 위치</span></div></div>`
  const m = createHtmlMarker(props.map, { lat: props.me.lat, lng: props.me.lng, html, title: '내 위치' })
  if (m) layers.me.push(m)
}
function drawPath() {
  clear('path')
  clear('label')
  if (!props.map) return
  if (props.path.length) {
    for (const o of [CASING, { color: props.pathColor, ...LINE }]) {
      const p = createPolyline(props.map, props.path, o)
      if (p) layers.path.push(p)
    }
  }
  if (props.routeLabel) {
    const html = `<div class="mk-anchor-center"><span class="route-lbl">${esc(props.routeLabel.text)}</span></div>`
    const m = createHtmlMarker(props.map, { lat: props.routeLabel.lat, lng: props.routeLabel.lng, html })
    if (m) layers.label.push(m)
  }
}
/** 이례상황: POINT → 원, LINE → 빨간 점선, POLYGON → 반투명 다각형 + kind 아이콘 마커 */
function drawIncidents() {
  clear('incidents')
  if (!props.map) return
  for (const inc of props.incidents) {
    const g = inc.geometry
    if (!g || !g.points?.length) continue
    const first = g.points[0]
    // 영향 범위(원·버퍼)는 IncidentLayer(캔버스 한 장)가 그린다 — 여기서는 아이콘 마커만
    const sel = props.selectedIncidentId != null && String(inc.id) === String(props.selectedIncidentId)
    const c = props.incidentColorFn ? props.incidentColorFn(inc) : null
    const style = c ? ` style="background:${esc(c)};box-shadow:0 2px 8px ${esc(c)}66"` : ''
    const html = `<div class="mk-anchor-center"><button type="button" class="inc-mk${sel ? ' sel' : ''}"${style} data-anchor data-incident-id="${esc(inc.id)}" aria-label="${esc(inc.title)}" title="${esc(inc.kindLabel || '')}">${icon('warn', '#fff')}</button></div>`
    const m = createHtmlMarker(props.map, { lat: first.lat, lng: first.lng, html, zIndex: sel ? 160 : 150 }) // 정류장 핀보다 위
    if (m) layers.incidents.push(m)
  }
}
/** 경로 지도: 도보는 회색 점선, 버스·지하철은 구간 색 */
function drawLegs() {
  clear('legs')
  if (!props.map) return
  // 흰 테두리를 먼저 전부 깔고 그 위에 색 선을 그린다 — 한 구간의 테두리가 옆 구간의 색 선을 덮지 않게
  for (const leg of props.legs) {
    if (!leg.points?.length || leg.mode === 'WALK') continue
    const c = createPolyline(props.map, leg.points, CASING)
    if (c) layers.legs.push(c)
  }
  for (const leg of props.legs) {
    if (!leg.points?.length) continue
    const walk = leg.mode === 'WALK'
    const l = createPolyline(props.map, leg.points, walk ? { color: '#66769A', weight: 4, opacity: 0.9, dash: true } : { color: leg.color || '#4472B8', ...LINE })
    if (l) layers.legs.push(l)
  }
  for (const p of props.pinPoint || []) {
    const m = createHtmlMarker(props.map, { lat: p.lat, lng: p.lng, html: `<div class="mk-anchor-center">${p.html}</div>` })
    if (m) layers.legs.push(m)
  }
}

// 지도 DOM 에 클릭 위임 — iconHTML 안의 버튼 클릭을 Vue 이벤트로 바꾼다
// 마커를 잡고 지도를 끌면 마커가 커서를 따라와서, 놓는 순간 그 마커에 click 이 난다 → 누른 자리에서 6px 넘게 움직였으면 클릭으로 치지 않는다
let downX = 0, downY = 0
function onContainerDown(e) {
  downX = e.clientX
  downY = e.clientY
}
function onContainerClick(e) {
  const t = e.target.closest('[data-stop-id],[data-station-id],[data-incident-id],[data-toilet-key]')
  if (!t) return
  if (e.detail !== 0 && Math.hypot(e.clientX - downX, e.clientY - downY) > 6) return // detail 0 = 키보드로 누른 것
  e.preventDefault()
  e.stopPropagation()
  if (t.dataset.stopId) {
    const s = props.stops.find((x) => String(x.stopId) === t.dataset.stopId)
    if (s) emit('stop-click', s)
  } else if (t.dataset.stationId) {
    const s = props.stations.find((x) => String(x.stationId) === t.dataset.stationId)
    if (s) emit('station-click', s)
  } else if (t.dataset.incidentId) {
    const inc = props.incidents.find((x) => String(x.id) === t.dataset.incidentId)
    if (inc) emit('incident-click', inc)
  } else if (t.dataset.toiletKey) {
    const list = toiletGroups.get(t.dataset.toiletKey)
    if (list) emit('toilet-click', list)
  }
}
let boundEl = null
function bindClicks() {
  unbindClicks()
  boundEl = props.container || null
  if (boundEl) {
    boundEl.addEventListener('click', onContainerClick)
    boundEl.addEventListener('pointerdown', onContainerDown, true) // capture: 지도 SDK 가 이벤트를 막아도 받도록
  }
}
function unbindClicks() {
  if (!boundEl) return
  boundEl.removeEventListener('click', onContainerClick)
  boundEl.removeEventListener('pointerdown', onContainerDown, true)
}

function drawAll() {
  drawStops()
  drawStations()
  drawBuses()
  drawToilets()
  drawMe()
  drawPath()
  drawIncidents()
  drawLegs()
}

watch(() => props.map, () => {
  ;['stops', 'stations', 'buses', 'toilets'].forEach(clearKeyed) // 지도가 바뀌면 예전 지도의 마커는 버린다
  bindClicks()
  drawAll()
}, { immediate: true })
watch(() => props.container, bindClicks)
watch(() => [props.stops, props.selectedStopId, props.stopLabels], drawStops, { deep: true })
watch(() => props.stations, drawStations, { deep: true })
watch(() => props.buses, drawBuses, { deep: true })
watch(() => props.toilets, drawToilets, { deep: true })
watch(() => props.me, drawMe, { deep: true })
watch(() => [props.path, props.pathColor, props.routeLabel], drawPath, { deep: true })
watch(() => [props.incidents, props.selectedIncidentId, props.incidentColorFn], drawIncidents, { deep: true })
watch(() => [props.legs, props.pinPoint], drawLegs, { deep: true })
// 웹폰트가 늦게 로드되면 라벨 폭이 바뀌어 기준점이 어긋나므로 한 번 다시 그린다
watch(fontsReady, (v) => {
  if (!v) return
  ;['stops', 'stations', 'buses', 'toilets'].forEach(clearKeyed) // 폭이 바뀌었으니 재사용하지 말고 새로 측정
  drawAll()
})

onBeforeUnmount(() => {
  Object.keys(layers).forEach(clear)
  Object.keys(keyed).forEach(clearKeyed)
  unbindClicks()
})
</script>

<template>
  <!-- 렌더링은 전부 TMAP 객체로 하므로 DOM 은 비워 둔다. 방향 화살표만 캔버스 레이어가 그린다 -->
  <RouteFlowLayer :map="map" :container="container" :lines="flowLines" />
</template>
