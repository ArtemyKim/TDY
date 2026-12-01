<!-- 이례상황 영향 범위 레이어 — 캔버스 한 장에 모든 범위(원·행진 버퍼·폴리곤)를 **한 번의 fill** 로 그린다.
     TMAP 의 Circle/Polygon 은 도형마다 따로 그려져 겹치는 곳이 더 진해지므로, 겹쳐도 투명도가 같도록 직접 그린다 (FR-11).

     어긋남 방지 (2026-11 수정)
      - 좌표 → 화면: TMAP map.realToScreen 기반 (useTmap.screenProjector). 확대·축소 애니메이션 중에도 마커와 같은 값을 쓴다.
        예전엔 getZoom()·getCenter() 로 직접 계산했는데, getZoom() 이 애니메이션 도중 최종 줌으로 먼저 바뀌어 원이 "삑" 튀었다.
      - 다시 그리기: 이벤트를 기다리지 않고 매 프레임 화면 변환값만 비교해서, 바뀌었을 때만 그린다 (드래그·관성 이동·줌 애니메이션 모두 따라감).
      - 쌓는 순서: 캔버스를 TMAP 지도 안(타일 z1 · 선 z2 < 여기 z3 < 마커 z10)에 넣어 마커 아이콘이 붉은 범위에 덮이지 않게 한다.
     클릭은 통과(pointer-events:none) — 아이콘 마커는 MapMarkers 가 그린다. -->
<script setup>
import { onMounted, onBeforeUnmount, watch } from 'vue'
import { getZoom, getCenter, screenProjector, mountCanvas as mountInMap } from '@/composables/useMap'

const props = defineProps({
  map: { type: Object, default: null }, // Tmapv2.Map
  container: { type: Object, default: null }, // 지도 루트 DOM (.tmap-el)
  incidents: { type: Array, default: () => [] }, // Incident[] (geometry, buffer)
  color: { type: String, default: '#E8352B' },
  alpha: { type: Number, default: 0.22 },
  /** 종류별 색: (incident) => '#rrggbb'. 주면 color 대신 이 값으로, 같은 색끼리 묶어 한 번씩 채운다 (같은 종류끼리는 겹쳐도 투명도 동일) */
  colorFn: { type: Function, default: null },
  /** 지금 팝업으로 보고 있는 이례상황 id — 그 범위에만 진한 테두리선을 둘러 강조한다 */
  selectedId: { type: [String, Number], default: null },
})

let cv = null // 캔버스 (직접 만들어 지도 안에 넣는다)
let layer = null // 지도 안에 넣은 결과 { sync(), remove() } — 넣는 방법은 지도마다 다르다 (useMap.mountCanvas)
let raf = 0
let lastKey = ''
let dirty = true
let cleared = true

/* 예전 방식(줌·중심으로 직접 계산) — realToScreen 이 없는 SDK 일 때만 */
function toWorld(lat, lng, scale) {
  const x = ((lng + 180) / 360) * scale
  const s = Math.sin((lat * Math.PI) / 180)
  const y = (0.5 - Math.log((1 + s) / (1 - s)) / (4 * Math.PI)) * scale
  return [x, y]
}
function fallbackProjector(w, h) {
  const zoom = getZoom(props.map)
  const c = getCenter(props.map)
  if (zoom == null || !c) return null
  const scale = 256 * Math.pow(2, zoom)
  const [cx, cy] = toWorld(c.lat, c.lng, scale)
  return {
    key: `${zoom},${c.lat},${c.lng}`,
    toPx: (lat, lng) => {
      const [x, y] = toWorld(lat, lng, scale)
      return [x - cx + w / 2, y - cy + h / 2]
    },
    pxPerM: (lat) => scale / (40075016.686 * Math.cos((lat * Math.PI) / 180)),
  }
}

/** 캔버스를 지도 안(선 위·마커 아래)에 넣는다. TMAP: 지도 루트(.tmap-el 의 첫 자식) 안 / 카카오맵: 오버레이 층 */
function mountCanvas() {
  if (!props.container || !props.map) return
  if (!cv) {
    cv = document.createElement('canvas')
    cv.setAttribute('aria-hidden', 'true')
    cv.style.cssText = 'position:absolute;left:0;top:0;pointer-events:none;z-index:3;'
  }
  if (layer) layer.remove()
  layer = mountInMap(props.map, props.container, cv)
  dirty = true
}

function resizeCanvas(w, h) {
  const dpr = window.devicePixelRatio || 1
  const W = Math.round(w * dpr), H = Math.round(h * dpr)
  if (cv.width !== W || cv.height !== H) {
    cv.width = W
    cv.height = H
    cv.style.width = w + 'px'
    cv.style.height = h + 'px'
    return true
  }
  return false
}

function draw(pr, w, h) {
  const ctx = cv.getContext('2d')
  const dpr = window.devicePixelRatio || 1
  ctx.setTransform(dpr, 0, 0, dpr, 0, 0)
  ctx.clearRect(0, 0, w, h)
  const { toPx, pxPerM } = pr

  // 색별로 묶는다 (종류별 색이 꺼져 있으면 한 묶음). 한 묶음 = 한 경로에 넣고 한 번만 채움 → 같은 색끼리는 겹쳐도 같은 투명도
  const groups = new Map()
  for (const inc of props.incidents) {
    const c = (props.colorFn && props.colorFn(inc)) || props.color
    if (!groups.has(c)) groups.set(c, [])
    groups.get(c).push(inc)
  }
  for (const [color, list] of groups) {
    // 1) 범위
    ctx.beginPath()
    const lines = []
    for (const inc of list) {
      const g = inc.geometry
      if (!g || !g.points?.length) continue
      if (g.type === 'POINT') {
        const p0 = g.points[0]
        const [x, y] = toPx(p0.lat, p0.lng)
        const r = (g.radiusM || 300) * pxPerM(p0.lat)
        ctx.moveTo(x + r, y)
        ctx.arc(x, y, r, 0, Math.PI * 2)
      } else if (inc.buffer?.length) {
        inc.buffer.forEach((p, i) => {
          const [x, y] = toPx(p.lat, p.lng)
          i === 0 ? ctx.moveTo(x, y) : ctx.lineTo(x, y)
        })
        ctx.closePath()
        if (g.type === 'LINE') lines.push(g.points)
      } else if (g.type === 'LINE') {
        lines.push(g.points)
      }
    }
    ctx.globalAlpha = props.alpha
    ctx.fillStyle = color
    ctx.fill('nonzero')

    // 2) 행진 경로 자체: 가는 점선
    ctx.globalAlpha = 0.8
    ctx.strokeStyle = color
    ctx.lineWidth = 3
    ctx.setLineDash([8, 6])
    for (const pts of lines) {
      ctx.beginPath()
      pts.forEach((p, i) => {
        const [x, y] = toPx(p.lat, p.lng)
        i === 0 ? ctx.moveTo(x, y) : ctx.lineTo(x, y)
      })
      ctx.stroke()
    }
    ctx.setLineDash([])
  }

  // 3) 선택한 이례상황: 범위 둘레에 진한 실선 (같은 종류 색, 불투명). 반경은 채울 때와 같은 geometry.radiusM 을 써서 범위가 달라져도 그대로 따라간다
  const sel = props.selectedId == null ? null : props.incidents.find((i) => String(i.id) === String(props.selectedId))
  const sg = sel?.geometry
  if (sg?.points?.length && (sg.type === 'POINT' || sel.buffer?.length)) {
    ctx.beginPath()
    if (sg.type === 'POINT') {
      const p0 = sg.points[0]
      const [x, y] = toPx(p0.lat, p0.lng)
      ctx.arc(x, y, (sg.radiusM || 300) * pxPerM(p0.lat), 0, Math.PI * 2)
    } else {
      sel.buffer.forEach((p, i) => {
        const [x, y] = toPx(p.lat, p.lng)
        i === 0 ? ctx.moveTo(x, y) : ctx.lineTo(x, y)
      })
      ctx.closePath()
    }
    ctx.globalAlpha = 1
    ctx.strokeStyle = (props.colorFn && props.colorFn(sel)) || props.color
    ctx.lineWidth = 3
    ctx.stroke()
  }
  ctx.globalAlpha = 1
}

/** 매 프레임: 화면 변환값(key)이 바뀌었거나 데이터가 바뀌었을 때만 다시 그린다 */
function frame() {
  raf = requestAnimationFrame(frame)
  if (!cv || !props.map || !props.container) return
  if (!props.incidents.length) {
    if (!cleared) {
      cv.getContext('2d').clearRect(0, 0, cv.width, cv.height)
      cleared = true
    }
    return
  }
  const w = props.container.clientWidth, h = props.container.clientHeight
  if (!w || !h) return
  const pr = screenProjector(props.map) || fallbackProjector(w, h)
  if (!pr) return
  const resized = resizeCanvas(w, h)
  if (!dirty && !resized && pr.key === lastKey) return
  lastKey = pr.key
  dirty = false
  cleared = false
  layer?.sync() // 카카오맵: 캔버스를 지금 화면 왼쪽 위에 다시 붙인다
  draw(pr, w, h)
}

function start() {
  stop()
  mountCanvas()
  raf = requestAnimationFrame(frame)
}
function stop() {
  if (raf) cancelAnimationFrame(raf)
  raf = 0
}

onMounted(start)
watch(() => [props.map, props.container], start)
watch(() => [props.incidents, props.color, props.alpha, props.colorFn, props.selectedId], () => { dirty = true }, { deep: true })
onBeforeUnmount(() => {
  stop()
  if (layer) layer.remove()
  layer = null
  if (cv && cv.parentNode) cv.parentNode.removeChild(cv)
  cv = null
})
</script>

<template>
  <!-- 캔버스는 스크립트에서 만들어 TMAP 지도 DOM 안(마커 아래)에 넣는다 -->
  <span hidden></span>
</template>
