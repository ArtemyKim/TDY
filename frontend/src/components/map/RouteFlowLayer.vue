<!-- 경로 방향선 레이어 — 노선·경로 선 위에 흰색 ››› 무늬를 진행 방향으로 흐르게 그린다 (캔버스 한 장) (FR-02, FR-03).
     TMAP Polyline 의 direction 옵션은 움직이지 않고 카카오맵에는 없어서, IncidentLayer 와 같은 방식(지도 안 캔버스 + screenProjector)으로 직접 그린다.
     클릭은 통과(pointer-events:none). OS "모션 줄이기" 설정이면 움직이지 않는 화살표만 그린다. -->
<script setup>
import { onMounted, onBeforeUnmount, watch } from 'vue'
import { screenProjector, mountCanvas as mountInMap } from '@/composables/useMap'

const props = defineProps({
  map: { type: Object, default: null },
  container: { type: Object, default: null }, // 지도 루트 DOM
  lines: { type: Array, default: () => [] }, // 선마다 [{lat,lng}] — 진행 방향 순서
})

const GAP = 22 // 화살표 간격(px) — 추정값 (굵기 7 선 기준으로 눈으로 맞출 값)
const SPEED = 18 // 흐르는 속도(px/초) — 추정값
const still = window.matchMedia?.('(prefers-reduced-motion: reduce)').matches

let cv = null
let layer = null // 지도 안에 넣은 결과 { sync(), remove() } (useMap.mountCanvas)
let raf = 0
let lastKey = ''
let dirty = true
let cleared = true
let px = [] // 화면 좌표로 바꿔 둔 선들 — 지도가 움직였을 때만 다시 계산한다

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
  if (cv.width === W && cv.height === H) return false
  cv.width = W
  cv.height = H
  cv.style.width = w + 'px'
  cv.style.height = h + 'px'
  return true
}

/** phase(px): 선 시작점에서 첫 화살표까지의 거리. 시간이 지나며 0 → GAP 으로 커져서 화살표가 앞으로 흐른다 */
function draw(w, h, phase) {
  const ctx = cv.getContext('2d')
  const dpr = window.devicePixelRatio || 1
  ctx.setTransform(dpr, 0, 0, dpr, 0, 0)
  ctx.clearRect(0, 0, w, h)
  ctx.beginPath()
  const M = 8 // 화면 밖 여유
  for (const pts of px) {
    let next = phase // 이 구간 시작점에서 다음 화살표까지 남은 거리
    for (let i = 1; i < pts.length; i++) {
      const [x0, y0] = pts[i - 1]
      const [x1, y1] = pts[i]
      const len = Math.hypot(x1 - x0, y1 - y0)
      if (len > 0 && next <= len) {
        const out = (x0 < -M && x1 < -M) || (x0 > w + M && x1 > w + M) || (y0 < -M && y1 < -M) || (y0 > h + M && y1 > h + M)
        if (!out) {
          const ux = (x1 - x0) / len, uy = (y1 - y0) / len
          for (let d = next; d <= len; d += GAP) {
            const x = x0 + ux * d, y = y0 + uy * d
            if (x < -M || x > w + M || y < -M || y > h + M) continue
            // › 모양: 진행 방향(ux,uy)으로 뾰족하게, 선 굵기(7) 안에 들어가는 크기
            ctx.moveTo(x - ux * 1.6 - uy * 2.4, y - uy * 1.6 + ux * 2.4)
            ctx.lineTo(x + ux * 1.6, y + uy * 1.6)
            ctx.lineTo(x - ux * 1.6 + uy * 2.4, y - uy * 1.6 - ux * 2.4)
          }
        }
        next += (Math.floor((len - next) / GAP) + 1) * GAP
      }
      next -= len
    }
  }
  ctx.globalAlpha = 0.9
  ctx.strokeStyle = '#fff'
  ctx.lineWidth = 1.6
  ctx.lineCap = 'round'
  ctx.lineJoin = 'round'
  ctx.stroke()
}

function frame(t) {
  raf = requestAnimationFrame(frame)
  if (!cv || !props.map || !props.container) return
  if (!props.lines.length) {
    if (!cleared) {
      cv.getContext('2d').clearRect(0, 0, cv.width, cv.height)
      cleared = true
    }
    return
  }
  const w = props.container.clientWidth, h = props.container.clientHeight
  if (!w || !h) return
  const pr = screenProjector(props.map)
  if (!pr) return
  const resized = resizeCanvas(w, h)
  if (dirty || resized || pr.key !== lastKey) {
    lastKey = pr.key
    dirty = false
    layer?.sync() // 카카오맵: 캔버스를 지금 화면 왼쪽 위에 다시 붙인다
    px = props.lines.map((pts) => pts.map((p) => pr.toPx(p.lat, p.lng)))
  } else if (still) {
    return // 모션 줄이기: 지도가 안 움직였으면 다시 그릴 것이 없다
  }
  cleared = false
  draw(w, h, still ? 0 : ((t / 1000) * SPEED) % GAP)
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
watch(() => props.lines, () => { dirty = true })
onBeforeUnmount(() => {
  stop()
  if (layer) layer.remove()
  layer = null
  if (cv && cv.parentNode) cv.parentNode.removeChild(cv)
  cv = null
})
</script>

<template>
  <!-- 캔버스는 스크립트에서 만들어 지도 DOM 안(선 위·마커 아래)에 넣는다 -->
  <span hidden></span>
</template>
